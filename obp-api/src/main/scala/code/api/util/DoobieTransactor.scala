/**
Open Bank Project - API
Copyright (C) 2011-2026, TESOBE GmbH.

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU Affero General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU Affero General Public License for more details.

You should have received a copy of the GNU Affero General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.

Email: contact@tesobe.com
TESOBE GmbH.
Osloer Strasse 16/17
Berlin 13359, Germany

This product includes software developed at
TESOBE (http://www.tesobe.com/)

  */

package code.api.util

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import code.util.Helper.MdcLoggable
import doobie._
import doobie.implicits._
import doobie.util.transactor.Strategy
import net.liftweb.common.Full
import net.liftweb.db.DB

import scala.concurrent.{ExecutionContext, Future}

/**
 * Doobie Transactor for OBP-API
 *
 * Provides a type-safe, functional JDBC layer for raw SQL queries.
 * This handles all JDBC types correctly, including SQL Server's NVARCHAR (type -9)
 * which Lift Mapper's DB.runQuery doesn't handle.
 *
 * TRANSACTION UNIFICATION:
 * When called within an http4s request scope, Doobie uses the SAME Connection that
 * RequestScopeConnection holds for the current request transaction (via
 * Transactor.fromConnection). This means Doobie queries participate in the request
 * transaction boundary:
 * - Same connection, same transaction, same commit/rollback
 * - Doobie can see uncommitted writes made earlier in the same request (same session)
 * - If the request transaction rolls back, Doobie's operations are also rolled back
 *
 * When called outside an http4s request scope (e.g., background tasks, schedulers),
 * falls back to the shared HikariCP connection pool via Transactor.fromDataSource.
 *
 * Benefits over DBUtil.runQuery:
 * - Type-safe query results via case classes
 * - Type-safe parameters (no SQL injection risk)
 * - Proper JDBC type handling for all databases
 * - Composable queries using cats-effect IO
 *
 * Usage:
 * {{{
 * import doobie._
 * import doobie.implicits._
 * import code.api.util.DoobieUtil._
 *
 * case class TopApi(count: Int, partialFunction: String, version: String)
 *
 * val query = sql"""
 *   SELECT count(*), implementedbypartialfunction, implementedinversion
 *   FROM metric
 *   WHERE date_c >= $fromDate
 *   GROUP BY implementedbypartialfunction, implementedinversion
 * """.query[TopApi].to[List]
 *
 * val result: List[TopApi] = DoobieUtil.runQuery(query)
 * }}}
 */
object DoobieUtil extends MdcLoggable {

  /**
   * Fallback transactor that shares the application HikariCP connection pool.
   * Used when no http4s request scope is available (background tasks, schedulers).
   * Strategy.void: Doobie will not call setAutoCommit/commit/rollback.
   */
  private lazy val fallbackTransactor: Transactor[IO] = {
    val sharedDataSource = APIUtil.vendor.HikariDatasource.ds
    logger.info("DoobieUtil: Initialized fallback transactor sharing the application HikariCP pool")
    val xa = Transactor.fromDataSource[IO].apply(
      sharedDataSource,
      BlockingIoExecutionContext.ec
    )
    xa.copy(strategy0 = Strategy.void)
  }

  /**
   * Create a transactor that wraps an existing JDBC Connection.
   * Strategy.void ensures Doobie does not interfere with the request-scoped transaction
   * management owned by RequestScopeConnection.withBusinessDBTransaction.
   */
  private def transactorFromConnection(conn: java.sql.Connection): Transactor[IO] = {
    val xa = Transactor.fromConnection[IO].apply(conn, None)
    xa.copy(strategy0 = Strategy.void)
  }

  /**
   * Try to get the current request's Connection.
   *
   * Primary path is the http4s RequestScopeConnection proxy (set per request via TTL).
   * As a secondary fallback it reads Lift Mapper's DB.currentConnection — this only
   * resolves when the call happens to run inside an open Mapper DB.use scope (the proxy
   * is also on Mapper's connection stack there); it peeks at the DynaVar without triggering
   * reference counting or creating a new connection.
   *
   * Returns Some(connection) when a request-scoped connection is available, None otherwise
   * (background tasks, schedulers, tests without a request scope).
   */
  /** True iff a request-scoped connection is available, i.e. runUpdate will share the request
   *  transaction rather than falling back to a standalone auto-commit transactor. Callers whose
   *  correctness depends on the request transaction (e.g. SELECT ... FOR UPDATE row locks that
   *  must be HELD after runUpdate returns) should check this and warn or fail when false —
   *  the fallback transactor commits at transact end, releasing any lock immediately. */
  def hasRequestScopeConnection: Boolean = currentRequestConnection.isDefined

  private def isOpen(conn: java.sql.Connection): Boolean =
    try !conn.isClosed catch { case _: java.sql.SQLException => false }

  private def currentRequestConnection: Option[java.sql.Connection] = {
    // 1. Primary: the http4s RequestScopeConnection proxy from Alibaba TTL. A proxy whose connection
    //    is closed belongs to a request that has ended (a Future it started outlived it); using it
    //    would fail with "Connection is closed", so such a proxy is skipped, as
    //    RequestAwareConnectionManager does for Lift Mapper.
    Option(code.api.util.http4s.RequestScopeConnection.currentProxy.get()).filter { proxy =>
      val open = isOpen(proxy)
      // Work that goes on without the request's connection commits on its own: say so, for tracing.
      if (!open) logger.debug("DoobieUtil: the request's connection is closed; this work runs outside its transaction")
      open
    }.orElse {
      // 2. Fallback: Lift Mapper's DB.currentConnection (only Full inside an open DB.use scope)
      DB.currentConnection match {
        case Full(superConn) =>
          val conn: java.sql.Connection = superConn.connection
          if (!conn.isClosed) Some(conn) else None
        case _ => None
      }
    }
  }

  /**
   * Run a Doobie query synchronously, sharing the request-scoped transaction when available.
   *
   * When called within an http4s request scope:
   * - Uses the SAME Connection that RequestScopeConnection holds for the current request
   * - Doobie query participates in the request transaction (same commit/rollback)
   * - Can see uncommitted writes made earlier in the same request (same database session)
   *
   * When called outside an http4s request scope (background tasks, schedulers):
   * - Falls back to the shared HikariCP pool (separate connection)
   *
   * @param query The Doobie ConnectionIO query to execute
   * @return The query result
   */
  def runQuery[A](query: ConnectionIO[A]): A = {
    currentRequestConnection match {
      case Some(conn) =>
        // Inside a request scope: use the same connection for transaction unification
        query.transact(transactorFromConnection(conn)).unsafeRunSync()
      case None =>
        // Outside a request scope: fallback to shared pool
        logger.debug("DoobieUtil.runQuery: No request scope, using fallback pool transactor")
        query.transact(fallbackTransactor).unsafeRunSync()
    }
  }

  /**
   * Run a Doobie query asynchronously, returning a Future.
   * Note: async queries always use the fallback pool transactor because
   * the request connection may not be available on a different thread.
   *
   * @param query The Doobie ConnectionIO query to execute
   * @param ec ExecutionContext for the Future
   * @return Future containing the query result
   */
  def runQueryAsync[A](query: ConnectionIO[A])(implicit ec: ExecutionContext): Future[A] = {
    query.transact(fallbackTransactor).unsafeToFuture()
  }

  /**
   * Run a Doobie query and return an IO.
   * Note: IO queries always use the fallback pool transactor because
   * the IO may be evaluated outside the http4s request scope.
   *
   * @param query The Doobie ConnectionIO query to execute
   * @return IO containing the query result
   */
  def runQueryIO[A](query: ConnectionIO[A]): IO[A] = {
    query.transact(fallbackTransactor)
  }

  /**
   * Fallback transactor that commits. Used for updates outside an http4s request scope
   * (background tasks, schedulers).
   */
  private lazy val fallbackUpdateTransactor: Transactor[IO] = {
    val sharedDataSource = APIUtil.vendor.HikariDatasource.ds
    Transactor.fromDataSource[IO].apply(
      sharedDataSource,
      BlockingIoExecutionContext.ec
    ) // Strategy.default includes commit/rollback
  }

  /**
   * Run a Doobie update synchronously, sharing the request-scoped transaction when available.
   * Outside an http4s request scope, uses a transactor that COMMITs the connection.
   */
  def runUpdate[A](query: ConnectionIO[A]): A = {
    currentRequestConnection match {
      case Some(conn) =>
        query.transact(transactorFromConnection(conn)).unsafeRunSync()
      case None =>
        logger.debug("DoobieUtil.runUpdate: No request scope, using fallback update transactor")
        query.transact(fallbackUpdateTransactor).unsafeRunSync()
    }
  }

  private lazy val ownTransactionTransactor: Transactor[IO] =
    Transactor.fromDataSource[IO].apply(APIUtil.vendor.HikariDatasource.ownTransactionDs, BlockingIoExecutionContext.ec)

  /**
   * Run a Doobie update in a transaction of its own, committed when the update returns, even inside an
   * http4s request scope. Use it only for a short write that has to outlast the request transaction: one
   * that records something done outside this database, which a rollback of the request would not undo.
   * Its connection comes from a small pool of its own (see CustomDBVendor.HikariDatasource.ownTransactionDs),
   * so it does not wait for the main pool while requests hold every connection there.
   */
  def runUpdateInOwnTransaction[A](query: ConnectionIO[A]): A =
    query.transact(ownTransactionTransactor).unsafeRunSync()

  /**
   * Check if the database is SQL Server (for syntax differences like TOP vs LIMIT)
   */
  def isSqlServer: Boolean = DBUtil.isSqlServer

  /**
   * The page clause in the form the database takes. SQL Server writes it as OFFSET ... FETCH and requires an
   * ORDER BY in front of it; the other databases take LIMIT ... OFFSET.
   */
  def pagination(limit: Int, offset: Int): Fragment =
    if (isSqlServer) fr"OFFSET $offset ROWS FETCH NEXT $limit ROWS ONLY"
    else fr"LIMIT $limit OFFSET $offset"

  /**
   * Row locking for a SELECT is a table hint on SQL Server, placed straight after the table name, and a
   * FOR UPDATE suffix elsewhere. Use `lockHint` after the table and `forUpdate` at the end of the statement;
   * exactly one of the two is empty on any database.
   */
  def lockHint: Fragment = if (isSqlServer) fr"WITH (UPDLOCK, ROWLOCK)" else Fragment.empty

  def forUpdate: Fragment = if (isSqlServer) Fragment.empty else fr"FOR UPDATE"

  /**
   * Runs a SELECT that locks the row it finds and waits at most `maxWaitSeconds` for it; after that it fails. The
   * transaction can go on after a failure.
   */
  def lockWithin[A: Read](select: Fragment, maxWaitSeconds: Int): ConnectionIO[Option[A]] =
    select.query[A].inspect { (sql, prepare) =>
      val limited = for {
        _ <- prepare
        _ <- HPS.setQueryTimeout(maxWaitSeconds)
        row <- HPS.executeQuery(HRS.getOption[A])
      } yield row
      // On H2 the limit would stay on the connection after the statement, so it is taken off again.
      val statement = HC.prepareStatement(sql)(FPS.WeakAsyncPreparedStatementIO.guarantee(limited, HPS.setQueryTimeout(0)))
      for {
        // The statement runs on the driver's own connection. The pool closes a connection of its own when a statement
        // on it times out, and the request could then not be answered as it should.
        driverConnection <- FC.unwrap(classOf[java.sql.Connection])
        autoCommit <- FC.getAutoCommit
        // On PostgreSQL a failed statement ends the transaction, unless it is rolled back to a savepoint.
        savepoint <- if (autoCommit) FC.pure(Option.empty[java.sql.Savepoint]) else FC.setSavepoint.map(Option(_))
        outcome <- FC.WeakAsyncConnectionIO.attempt(FC.embed(driverConnection, statement))
        row <- outcome match {
          case Right(found) => FC.pure(found)
          case Left(error) =>
            savepoint.fold(FC.unit)(sp => FC.WeakAsyncConnectionIO.attempt(FC.rollback(sp)).map(_ => ()))
              .flatMap(_ => FC.raiseError[Option[A]](error))
        }
      } yield row
    }

  /**
   * Get database URL for checking database type
   */
  def dbUrl: String = DBUtil.dbUrl
}

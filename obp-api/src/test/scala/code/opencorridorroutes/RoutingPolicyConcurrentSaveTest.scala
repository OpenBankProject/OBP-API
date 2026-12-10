package code.opencorridorroutes

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import code.api.util.liquibase.PostgresTestTarget
import doobie._
import doobie.implicits._
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import java.sql.{Connection, DriverManager}
import java.util.Date
import scala.concurrent.duration._
import scala.concurrent.{Await, Future}
import scala.concurrent.ExecutionContext.Implicits.global as futureEc

/**
 * Two first saves of one bank's routing policy, on Postgres.
 *
 * Both find no row, both insert, and the unique index on bank_id refuses the second, which then
 * replaces the row the first one wrote. Within a request the save runs on the request's own
 * connection, inside its transaction, and on Postgres a failed statement aborts that transaction:
 * every later statement fails with "current transaction is aborted" until it rolls back. So the
 * second save has to roll back to a savepoint taken before its insert, or its retry fails too.
 * H2 does not abort the transaction, which is why this needs a real Postgres.
 */
class RoutingPolicyConcurrentSaveTest extends AnyFlatSpec with Matchers {

  private val adminUrl = sys.env.getOrElse("OBP_TEST_POSTGRES_URL", "jdbc:postgresql://localhost:5432/postgres")
  private val user = sys.env.getOrElse("OBP_TEST_POSTGRES_USER", sys.props("user.name"))
  private val password = sys.env.getOrElse("OBP_TEST_POSTGRES_PASSWORD", "")
  private val databaseName = "obp_suite_routing_policy_race"
  private val databaseUrl = adminUrl.replaceAll("/[^/]+$", s"/$databaseName")

  private def connect(url: String): Connection = DriverManager.getConnection(url, user, password)

  private def execute(c: Connection, sql: String): Unit = {
    val st = c.createStatement()
    try st.execute(sql) finally st.close()
  }

  private def reachable: Boolean = try { connect(adminUrl).close(); true } catch { case _: Throwable => false }

  // Runs a program on a connection whose transaction the caller owns, as a request's connection is.
  private def runOn[A](c: Connection, program: ConnectionIO[A]): A =
    program.transact(Transactor.fromConnection[IO](c, None).copy(strategy0 = doobie.util.transactor.Strategy.void))
      .unsafeRunSync()

  "a second first save of a bank's policy" should "replace the first, inside an open transaction" in {
    PostgresTestTarget.requireReachable(reachable, adminUrl)
    code.setup.DisposableDatabaseGuard.isDisposable(databaseUrl) should equal(true)

    val admin = connect(adminUrl)
    try {
      execute(admin, s"DROP DATABASE IF EXISTS $databaseName")
      execute(admin, s"CREATE DATABASE $databaseName")
    } finally admin.close()

    try {
      val setup = connect(databaseUrl)
      try {
        execute(setup,
          """CREATE TABLE opencorridorroutingpolicy (id BIGSERIAL PRIMARY KEY, bank_id VARCHAR(255),
            |approved_hubs TEXT, excluded_countries TEXT, excluded_obp_hosts TEXT, updated_at TIMESTAMP,
            |updated_by_user_id VARCHAR(255))""".stripMargin)
        execute(setup, "CREATE UNIQUE INDEX opencorridorroutingpolicy_bank_id ON opencorridorroutingpolicy (bank_id)")
      } finally setup.close()

      val first = connect(databaseUrl)
      val second = connect(databaseUrl)
      try {
        first.setAutoCommit(false)
        second.setAutoCommit(false)

        // The first save inserts and has not committed yet.
        runOn(first, OpenCorridorRoutingPolicy.saveProgram("bank-a", "first", "", "", new Date(), "user-1"))

        // The second save finds no committed row, so it inserts, and waits on the first's key.
        val secondSave = Future(
          runOn(second, OpenCorridorRoutingPolicy.saveProgram("bank-a", "second", "", "", new Date(), "user-2")))
        Thread.sleep(500)
        first.commit()

        // The unique index refuses the second insert; the second save must still replace the row.
        Await.result(secondSave, 30.seconds)
        second.commit()

        val check = connect(databaseUrl)
        try {
          val rs = check.createStatement().executeQuery(
            "SELECT approved_hubs, updated_by_user_id FROM opencorridorroutingpolicy WHERE bank_id = 'bank-a'")
          rs.next() should equal(true)
          rs.getString(1) should equal("second")
          rs.getString(2) should equal("user-2")
          rs.next() should equal(false)
        } finally check.close()
      } finally {
        first.close()
        second.close()
      }
    } finally {
      val cleanup = connect(adminUrl)
      try execute(cleanup, s"DROP DATABASE IF EXISTS $databaseName") finally cleanup.close()
    }
  }
}

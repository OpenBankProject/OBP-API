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

package code.scheduler

import code.api.util.{APIUtil, DoobieUtil}
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import cats.syntax.applicativeError._
import net.liftweb.common.{Box, Empty, Failure, Full}

import java.util.Date
import scala.util.control.NonFatal

/**
 * A held scheduler lock.
 *
 * The name is kept from the Lift entity rather than becoming DoobieJobScheduler: the concrete
 * type appears in JSONFactory7.0.0's createSchedulerJobsJsonV700 signature, so renaming it would
 * ripple into the v7 API layer for no gain.
 *
 * `createdAt` is carried on the row (the Mapper got it from the CreatedUpdated mixin) because
 * both schedulers and the v7 diagnostics endpoint use it to tell a genuinely-running job from a
 * stale lock: seconds old is a real run, hours old is almost certainly abandoned.
 */
case class JobScheduler(
  primaryKey: Long,
  jobId: String,
  name: String,
  apiInstanceId: String,
  createdAt: Date
) extends JobSchedulerTrait

object JobScheduler {

  private val selectColumns =
    fr"SELECT id, jobid, name, apiinstanceid, createdat FROM jobscheduler"

  private type Row = (Long, Option[String], Option[String], Option[String],
    Option[java.sql.Timestamp])

  private def fromRow(row: Row): JobScheduler = row match {
    case (id, jobId, name, apiInstanceId, createdAt) =>
      JobScheduler(id, jobId.orNull, name.orNull, apiInstanceId.orNull, createdAt.orNull)
  }

  private def query(condition: Fragment): List[JobScheduler] =
    DoobieUtil.runQuery((selectColumns ++ condition).query[Row].to[List]).map(fromRow)

  /**
   * The most recent scheduler-lock rows, newest first, capped at `limit`.
   *
   * Note: `jobscheduler` is a lock table, not a job-history log — a row exists
   * only while a job holds the lock and is deleted when the job finishes. In
   * healthy operation this returns an empty list; any rows present are either
   * currently running or stale locks left by a dead JVM.
   */
  def mostRecent(limit: Int): List[JobScheduler] =
    query(DoobieUtil.limitOf(fr"ORDER BY createdat DESC", limit))

  def findAll(): List[JobScheduler] = query(Fragment.empty)

  def findAllByName(name: String): List[JobScheduler] =
    query(fr"WHERE name = $name")

  def findAllByApiInstanceId(apiInstanceId: String): List[JobScheduler] =
    query(fr"WHERE apiinstanceid = $apiInstanceId")

  def findAllCreatedOnOrBefore(cutoff: Date): List[JobScheduler] =
    query(fr"WHERE createdat <= ${new java.sql.Timestamp(cutoff.getTime)}")

  def findByName(name: String): Box[JobScheduler] =
    query(DoobieUtil.firstRowOf(fr"WHERE name = $name")).headOption match {
      case Some(job) => Full(job)
      case None => Empty
    }

  def findByJobId(jobId: String): Box[JobScheduler] =
    query(DoobieUtil.firstRowOf(fr"WHERE jobid = $jobId")).headOption match {
      case Some(job) => Full(job)
      case None => Empty
    }

  private def insertRow(jobId: String, name: String, apiInstanceId: String,
                        now: java.sql.Timestamp): ConnectionIO[Long] =
    for {
      _ <- sql"""INSERT INTO jobscheduler (jobid, name, apiinstanceid, createdat, updatedat)
            VALUES ($jobId, $name, $apiInstanceId, $now, $now)""".update.run
      id <- sql"SELECT id FROM jobscheduler WHERE jobid = $jobId".query[Long].unique
    } yield id

  /** Insert a lock row and return it. A scheduler takes its lock with `tryAcquire`, which never throws. */
  def createJob(jobId: String, name: String, apiInstanceId: String): JobScheduler = {
    val now = new java.sql.Timestamp(System.currentTimeMillis())
    JobScheduler(DoobieUtil.runUpdate(insertRow(jobId, name, apiInstanceId, now)), jobId, name, apiInstanceId, now)
  }

  def createJob(name: String, apiInstanceId: String): JobScheduler =
    createJob(APIUtil.generateUUID(), name, apiInstanceId)

  /**
   * Take the lock of `jobName` for this instance.
   *
   * Full(row) means the caller holds the lock and must delete the row when the job ends, in a
   * finally. A Failure means the lock was not taken, almost always because another instance, or
   * another thread of this one, holds it. Its message carries the database's reason. The caller must
   * not run the job. It never throws. The row is inserted without looking first: the unique index on
   * name decides who gets the lock, so a read followed by an insert cannot let two callers through.
   *
   * The insert runs under a savepoint, and a refused insert rolls back to it. On PostgreSQL a failed
   * statement would otherwise abort the whole transaction, and every later statement on that
   * connection would fail.
   *
   * Call it outside a request's transaction (see RequestScopeConnection.outsideRequestTransaction):
   * there the lock row stays invisible until the request commits, and another instance inserting the
   * same row waits for that commit instead of being refused.
   */
  def tryAcquire(jobName: String, apiInstanceId: String, jobId: String): Box[JobScheduler] = {
    val now = new java.sql.Timestamp(System.currentTimeMillis())
    val insert = insertRow(jobId, jobName, apiInstanceId, now)
    val insertUnderSavepoint: ConnectionIO[Either[Throwable, Long]] = FC.setSavepoint.flatMap { savepoint =>
      insert.attempt.flatMap {
        // Oracle's and SQL Server's drivers do not release savepoints; it then ends with the transaction.
        case Right(id) => FC.releaseSavepoint(savepoint).attempt.map(_ => Right(id))
        // A deadlock victim (MySQL, SQL Server) has its whole transaction rolled back, savepoint
        // included, so rolling back to the savepoint can fail. The insert was refused either way.
        case Left(e) => FC.rollback(savepoint).attempt.map(_ => Left(e))
      }
    }
    def reason(e: Throwable): String = Option(e.getMessage).getOrElse(e.toString)
    // A savepoint needs a transaction, and a connection in auto-commit mode is not in one.
    try DoobieUtil.runUpdate(FC.getAutoCommit.flatMap(auto => if (auto) insert.attempt else insertUnderSavepoint)) match {
      case Right(id) => Full(JobScheduler(id, jobId, jobName, apiInstanceId, now))
      // Usually the unique index refusing a second row; the cause says when it was something else.
      case Left(e) => Failure(
        s"Could not take the $jobName lock, most likely because another instance or thread holds it: ${reason(e)}",
        Full(e), Empty)
    } catch {
      // No connection, for example. A scheduler's timer stops repeating when its task throws, so
      // every failure is a result here.
      case NonFatal(e) => Failure(s"Could not take the $jobName lock: ${reason(e)}", Full(e), Empty)
    }
  }

  /**
   * Remove the lock rows no running job can be holding, when a scheduler starts: the rows of
   * `apiInstanceId`, since this instance has only just started and runs no job yet, and every row
   * created at or before `olderThan`, since no job runs that long. A row left behind by a killed
   * process would otherwise stop its job from running anywhere.
   *
   * Constant.ApiInstanceId ends in a new UUID at every start unless the configured api_instance_id
   * ends in "final", so the rows of an earlier run of this instance only match in that case. The
   * age cutoff removes the others.
   *
   * Returns how many rows each rule removed: (own rows, rows past the cutoff).
   */
  def clearStaleLocksAtStartup(apiInstanceId: String, olderThan: Date): (Int, Int) = {
    val ownLeftovers = DoobieUtil.runUpdate(
      sql"DELETE FROM jobscheduler WHERE apiinstanceid = $apiInstanceId".update.run)
    val agedOut = DoobieUtil.runUpdate(
      sql"DELETE FROM jobscheduler WHERE createdat <= ${new java.sql.Timestamp(olderThan.getTime)}".update.run)
    (ownLeftovers, agedOut)
  }

  /** Why a `tryAcquire` result is not a lock, for the caller's log line. */
  def whyNotAcquired(result: Box[JobScheduler]): String = result match {
    case Failure(reason, _, _) => reason
    case _ => "the lock was not taken"
  }

  /** Release the lock held by this row. */
  def delete(job: JobScheduler): Boolean = deleteByJobId(job.jobId)

  /** Delete the lock row with the given JobId; returns true if a row was removed. */
  def deleteByJobId(jobId: String): Boolean =
    DoobieUtil.runUpdate(sql"DELETE FROM jobscheduler WHERE jobid = $jobId".update.run) > 0

  def deleteAll(): Unit = {
    DoobieUtil.runUpdate(sql"DELETE FROM jobscheduler".update.run)
    ()
  }
}

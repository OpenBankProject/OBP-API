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
import code.api.util.http4s.RequestScopeConnection
import code.util.Helper.MdcLoggable
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import cats.syntax.applicativeError._
import net.liftweb.common.{Box, Empty, Failure, Full}

import java.util.Date
import java.util.concurrent.{Executors, ScheduledExecutorService, TimeUnit}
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

object JobScheduler extends MdcLoggable {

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
   * currently running or stale locks left by a dead JVM, which `currentHolder` removes.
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
   * Full(row) means the caller holds the lock and does its work in `whileHeld`, which keeps the lock
   * and gives it back when the work ends. A Failure means the lock was not taken, almost always because another instance, or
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
   * A running job writes to its lock row this often. A row nobody has written to for `AbandonedAfterMillis` belongs to
   * a process that was killed, and the next instance that wants the lock removes it.
   *
   * The instance id says nothing about this: several replicas may carry the same one. The limit is many times the
   * interval, so that a slow database or clocks that differ by a few minutes do not take the lock from a running job.
   */
  private val HeartbeatMillis = 60 * 1000L
  private[code] val AbandonedAfterMillis: Long = 15 * 60 * 1000L

  /** The row of the job that holds the lock of `jobName` now. Removes a row left behind by a killed process first. */
  def currentHolder(jobName: String): Box[JobScheduler] = {
    val abandonedBefore = new java.sql.Timestamp(System.currentTimeMillis() - AbandonedAfterMillis)
    val abandoned = DoobieUtil.runQuery(
      sql"""SELECT id, jobid, apiinstanceid, updatedat FROM jobscheduler
            WHERE name = $jobName AND updatedat < $abandonedBefore"""
        .query[(Long, Option[String], Option[String], Option[java.sql.Timestamp])].to[List])
    abandoned.foreach { case (id, jobId, apiInstanceId, updatedAt) =>
      logger.warn(s"Removing the lock of $jobName: job ${jobId.orNull} of instance ${apiInstanceId.orNull} last wrote to it at ${updatedAt.orNull}")
      // The row is named by its id, which is never null. The time is checked again by the DELETE, so a job
      // that has just written to its row keeps it.
      DoobieUtil.runUpdate(
        sql"DELETE FROM jobscheduler WHERE id = $id AND updatedat < $abandonedBefore".update.run)
    }
    findByName(jobName)
  }

  /** When the job `jobId` last wrote to its lock row. */
  private[code] def lastWrittenAt(jobId: String): Option[Date] =
    DoobieUtil.runQuery(
      sql"SELECT updatedat FROM jobscheduler WHERE jobid = $jobId".query[Option[java.sql.Timestamp]].to[List]
    ).headOption.flatten.map(t => new Date(t.getTime))

  private lazy val heartbeats: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { (task: Runnable) =>
    val thread = new Thread(task, "job-lock-heartbeat")
    thread.setDaemon(true)
    thread
  }

  /** Does the work of `job`, which holds its lock, and gives the lock back at the end. */
  def whileHeld[A](job: JobScheduler)(work: => A): A = whileHeld(job, HeartbeatMillis)(work)

  private[code] def whileHeld[A](job: JobScheduler, heartbeatMillis: Long)(work: => A): A = {
    val heartbeat = heartbeats.scheduleWithFixedDelay(() => writeHeartbeat(job.jobId), heartbeatMillis, heartbeatMillis, TimeUnit.MILLISECONDS)
    try work
    finally {
      heartbeat.cancel(false)
      delete(job)
    }
  }

  private def writeHeartbeat(jobId: String): Unit =
    // An error must not end the heartbeat: the next one may get through.
    try RequestScopeConnection.outsideRequestTransaction {
      val now = new java.sql.Timestamp(System.currentTimeMillis())
      val written = DoobieUtil.runUpdate(sql"UPDATE jobscheduler SET updatedat = $now WHERE jobid = $jobId".update.run)
      // Another instance removed the row as abandoned, and may run the job now as well.
      if (written == 0) logger.warn(s"The lock row of job $jobId is gone: another instance may now run the same job")
    }
    catch { case NonFatal(e) => logger.warn(s"The lock row of job $jobId could not be refreshed", e) }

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

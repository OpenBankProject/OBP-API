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

import code.api.util.http4s.RequestScopeConnection
import code.util.Helper.MdcLoggable
import code.util.MappedUUID
import net.liftweb.common.{Box, Failure, Full}
import net.liftweb.mapper._
import net.liftweb.util.DefaultConnectionIdentifier

import java.util.Date
import java.util.concurrent.{Executors, ScheduledExecutorService, TimeUnit}
import scala.util.control.NonFatal

class JobScheduler extends JobSchedulerTrait with LongKeyedMapper[JobScheduler] with IdPK with CreatedUpdated {

  def getSingleton: JobScheduler.type = JobScheduler

  object JobId extends MappedUUID(this)
  object Name extends MappedString(this, 100)
  object ApiInstanceId extends MappedString(this, 100)

  override def primaryKey: Long = id.get
  override def jobId: String = JobId.get
  override def name: String = Name.get
  override def apiInstanceId: String = ApiInstanceId.get
  
}

object JobScheduler extends JobScheduler with LongKeyedMetaMapper[JobScheduler] with MdcLoggable {
  /**
   * A job takes its lock by inserting a row named after itself, so UniqueIndex(Name) is what makes
   * the table a lock: of several inserts for the same job name the database accepts exactly one.
   * Every insert carries a new JobId, so UniqueIndex(JobId) alone never stops a second row.
   */
  override def dbIndexes: List[BaseIndex[JobScheduler]] = UniqueIndex(JobId) :: UniqueIndex(Name) :: super.dbIndexes

  /**
   * Take the lock of `jobName` for this instance.
   *
   * Full(row) means the caller holds the lock and does its work in `whileHeld`, which keeps the lock and
   * gives it back when the work ends. A Failure means the lock was not taken, almost always because another instance, or
   * another thread of this one, holds it; its message carries the database's reason. The caller must
   * not run the job. It never throws. The row is inserted without looking first: the unique index on Name
   * decides who gets the lock, so a read followed by an insert cannot let two callers through.
   *
   * When the connection is in a transaction, which Lift's connections always are, the insert runs
   * under a savepoint, and a refused insert rolls back to it. On PostgreSQL a failed statement would
   * otherwise abort the whole transaction, and every later statement on that connection would fail.
   *
   * Call it outside a request's transaction (see RequestScopeConnection.outsideRequestTransaction):
   * there the lock row stays invisible until the request commits, and another instance inserting the
   * same row waits for that commit instead of being refused.
   */
  def tryAcquire(jobName: String, apiInstanceId: String, jobId: String): Box[JobScheduler] =
    try DB.use(DefaultConnectionIdentifier) { conn =>
      val jdbc = conn.connection
      val savepoint = if (jdbc.getAutoCommit) None else Some(jdbc.setSavepoint())
      val inserted =
        try Right(JobScheduler.create.JobId(jobId).Name(jobName).ApiInstanceId(apiInstanceId).saveMe())
        catch { case NonFatal(e) => Left(e) }
      inserted match {
        case Right(row) =>
          // Oracle's driver does not release savepoints; the transaction's end releases it anyway.
          savepoint.foreach(sp => try jdbc.releaseSavepoint(sp) catch { case NonFatal(_) => () })
          Full(row)
        case Left(e) =>
          // A deadlock victim (MySQL, SQL Server) has its whole transaction rolled back, savepoint
          // included, so rolling back to the savepoint can throw; the insert was refused either way.
          savepoint.foreach(sp => try jdbc.rollback(sp) catch { case NonFatal(_) => () })
          // Usually the unique index refusing a second row; the cause says when it was something else.
          Failure(s"Could not take the $jobName lock, most likely because another instance or thread holds it: " +
            Option(e.getMessage).getOrElse(e.toString), Full(e), net.liftweb.common.Empty)
      }
    }
    catch {
      // No connection, for example. A scheduler's timer stops repeating when its task throws, so
      // every failure is a result here.
      case NonFatal(e) =>
        Failure(s"Could not take the $jobName lock: " + Option(e.getMessage).getOrElse(e.toString),
          Full(e), net.liftweb.common.Empty)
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
    val abandonedBefore = new Date(System.currentTimeMillis() - AbandonedAfterMillis)
    findAll(By(JobScheduler.Name, jobName), By_<(JobScheduler.updatedAt, abandonedBefore)).foreach { row =>
      logger.warn(s"Removing the lock of $jobName: job ${row.JobId.get} of instance ${row.ApiInstanceId.get} last wrote to it at ${row.updatedAt.get}")
      // The time is checked again by the DELETE, so a job that has just written to its row keeps it.
      bulkDelete_!!(By(JobScheduler.JobId, row.JobId.get), By_<(JobScheduler.updatedAt, abandonedBefore))
    }
    find(By(JobScheduler.Name, jobName))
  }

  private lazy val heartbeats: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { (task: Runnable) =>
    val thread = new Thread(task, "job-lock-heartbeat")
    thread.setDaemon(true)
    thread
  }

  /** Does the work of `job`, which holds its lock, and gives the lock back at the end. */
  def whileHeld[A](job: JobScheduler)(work: => A): A = whileHeld(job, HeartbeatMillis)(work)

  private[code] def whileHeld[A](job: JobScheduler, heartbeatMillis: Long)(work: => A): A = {
    val heartbeat = heartbeats.scheduleWithFixedDelay(() => writeHeartbeat(job.JobId.get), heartbeatMillis, heartbeatMillis, TimeUnit.MILLISECONDS)
    try work
    finally {
      heartbeat.cancel(false)
      delete_!(job)
    }
  }

  private def writeHeartbeat(jobId: String): Unit =
    // An error must not end the heartbeat: the next one may get through.
    try RequestScopeConnection.outsideRequestTransaction {
      find(By(JobScheduler.JobId, jobId)).foreach(_.updatedAt(new Date()).save)
    }
    catch { case NonFatal(e) => logger.warn(s"The lock row of job $jobId could not be refreshed", e) }

  /** Why a `tryAcquire` result is not a lock, for the caller's log line. */
  def whyNotAcquired(result: Box[JobScheduler]): String = result match {
    case Failure(reason, _, _) => reason
    case _ => "the lock was not taken"
  }

  /**
   * The most recent scheduler-lock rows, newest first, capped at `limit`.
   *
   * Note: `jobscheduler` is a lock table, not a job-history log — a row exists
   * only while a job holds the lock and is deleted when the job finishes. In
   * healthy operation this returns an empty list; any rows present are either
   * currently running or stale locks left by a dead JVM, which `currentHolder` removes.
   */
  def mostRecent(limit: Int): List[JobScheduler] =
    findAll(OrderBy(JobScheduler.createdAt, Descending), MaxRows(limit))

  /** Delete the lock row with the given JobId; returns true if a row was removed. */
  def deleteByJobId(jobId: String): Boolean =
    find(By(JobScheduler.JobId, jobId)) match {
      case net.liftweb.common.Full(job) => delete_!(job)
      case _                            => false
    }
}






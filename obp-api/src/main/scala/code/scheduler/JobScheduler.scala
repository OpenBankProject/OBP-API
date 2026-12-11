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

import code.util.MappedUUID
import net.liftweb.common.{Box, Failure, Full}
import net.liftweb.mapper._
import net.liftweb.util.DefaultConnectionIdentifier

import java.util.Date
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

object JobScheduler extends JobScheduler with LongKeyedMetaMapper[JobScheduler] {
  /**
   * A job takes its lock by inserting a row named after itself, so UniqueIndex(Name) is what makes
   * the table a lock: of several inserts for the same job name the database accepts exactly one.
   * Every insert carries a new JobId, so UniqueIndex(JobId) alone never stops a second row.
   */
  override def dbIndexes: List[BaseIndex[JobScheduler]] = UniqueIndex(JobId) :: UniqueIndex(Name) :: super.dbIndexes

  /**
   * Take the lock of `jobName` for this instance.
   *
   * Full(row) means the caller holds the lock and must delete the row when the job ends, in a
   * finally. A Failure means the lock was not taken, almost always because another instance, or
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
   * Remove the lock rows no running job can be holding, when a scheduler starts: the rows of
   * `apiInstanceId`, since this instance has only just started and runs no job yet, and every row
   * created at or before `olderThan`, since no job runs that long. A row left behind by a killed
   * process would otherwise stop its job from running anywhere.
   *
   * Constant.ApiInstanceId ends in a new UUID at every start unless the configured api_instance_id
   * ends in "final", so the rows of an earlier run of this instance only match in that case; the
   * age cutoff removes the others.
   *
   * Returns how many rows each rule removed: (own rows, rows past the cutoff).
   */
  def clearStaleLocksAtStartup(apiInstanceId: String, olderThan: Date): (Int, Int) = {
    val ownLeftovers = findAll(By(JobScheduler.ApiInstanceId, apiInstanceId))
    ownLeftovers.foreach(delete_!)
    val agedOut = findAll(By_<=(JobScheduler.createdAt, olderThan))
    agedOut.foreach(delete_!)
    (ownLeftovers.size, agedOut.size)
  }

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
   * currently running or stale locks left by a dead JVM.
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






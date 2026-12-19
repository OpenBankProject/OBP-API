/**
Open Bank Project - API
Copyright (C) 2011-2019, TESOBE GmbH.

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
package code.concurrency

import code.scheduler.JobScheduler
import code.api.util.DoobieUtil
import doobie.implicits._
import doobie.implicits.javasql._
import org.scalatest.concurrent.Eventually
import org.scalatest.time.{Millis, Seconds, Span}

import java.util.{Date, UUID}
import scala.util.Success

/**
 * The `jobscheduler` table is the leader lock that stops two OBP instances from running the
 * same scheduled job at once. It only works if the database refuses a second row for a job
 * name — the schedulers acquire by "find no row, then INSERT", which on its own is a plain
 * check-then-act race that both contenders can win.
 *
 * These scenarios pin the properties that make it a lock rather than a hint:
 *
 *  K1. A second acquire of a held lock is refused — deterministic, and the direct regression
 *      guard for the unique index on `name`. Without that index the second INSERT simply succeeds
 *      and both callers believe they hold the lock.
 *  K2. Under a barrier fan-out exactly one of N simultaneous acquirers wins, and the losers
 *      come back with a verdict rather than an escaped exception — the constraint violation
 *      has to read as "someone else got there first", not as a crashed scheduler tick.
 *  K3. The lock of a process that was killed is removed once nobody has written to it for a while,
 *      whatever instance id it carries, and a lock that is in use stays.
 *  K4. A running job writes to its lock row, so a long run is not taken for a killed process.
 */
class ConcurrentSchedulerLockRaceTest extends ConcurrentRaceSetup with Eventually {

  /** Makes the lock row of `jobName` look as if its job last wrote to it at `time`. */
  private def lastWrittenAt(jobName: String, time: Date): Unit = {
    val at = new java.sql.Timestamp(time.getTime)
    DoobieUtil.runUpdate(sql"UPDATE jobscheduler SET updatedat = $at WHERE name = $jobName".update.run) should equal(1)
  }

  /** A job name unique to one scenario, so suites sharing this JVM's H2 never collide. */
  private def freshJobName(prefix: String): String = s"$prefix-${UUID.randomUUID()}"

  private def lockRowCount(jobName: String): Long =
    JobScheduler.findAllByName(jobName).size.toLong

  Feature("JobScheduler leader lock under concurrent acquisition") {

    Scenario("K1: a lock that is already held cannot be taken a second time", ConcurrencyRace) {
      val jobName = freshJobName("LockTakenTwice")

      Given("one instance holds the lock")
      val first = JobScheduler.tryAcquire(jobName, "instance-a", UUID.randomUUID().toString)
      first.isDefined should equal(true)

      When("a second instance tries to take the same lock")
      val second = JobScheduler.tryAcquire(jobName, "instance-b", UUID.randomUUID().toString)

      Then("it is refused, and the table still holds exactly one row for that job")
      withClue(
        "JobScheduler.tryAcquire returned a lock to a second caller while the first still holds it. " +
        "Mutual exclusion here comes from the unique index on name on the jobscheduler table; without it " +
        "'find no row, then create' lets every contender insert its own row and every contender " +
        "then runs the job — "
      ) {
        second.isDefined should equal(false)
      }
      lockRowCount(jobName) should equal(1L)

      And("releasing it lets the next caller in")
      JobScheduler.delete(first.openOrThrowException("first acquire must have produced a row"))
      val third = JobScheduler.tryAcquire(jobName, "instance-b", UUID.randomUUID().toString)
      third.isDefined should equal(true)
      JobScheduler.delete(third.openOrThrowException("third acquire must have produced a row"))
    }

    Scenario("K2: exactly one of many simultaneous acquirers wins, and losers get a verdict not an exception", ConcurrencyRace) {
      val jobName = freshJobName("LockFanOut")
      val contenders = 12

      When(s"$contenders instances try to take the same lock at the same instant")
      val results = runConcurrentWithBarrier(contenders) { i =>
        JobScheduler.tryAcquire(jobName, s"instance-$i", UUID.randomUUID().toString)
      }

      Then("no contender saw an escaping exception — losing the race is a return value")
      val escaped = results.collect { case scala.util.Failure(e) => e }
      withClue(s"${escaped.size} of $contenders acquirers threw instead of returning: " +
               s"${escaped.map(_.toString).take(3).mkString(" | ")} — ") {
        escaped shouldBe empty
      }

      And("exactly one of them holds the lock")
      val winners = results.collect { case Success(box) if box.isDefined => box }
      withClue(s"winners=${winners.size} of $contenders, rows=${lockRowCount(jobName)}: more than one " +
               "acquirer holding the same lock means the job runs concurrently on every winner — ") {
        winners.size should equal(1)
      }
      lockRowCount(jobName) should equal(1L)

      winners.foreach(w => JobScheduler.delete(w.openOrThrowException("winner must have produced a row")))
    }

    Scenario("K3: the lock of a killed process is taken over, the lock of a running job is not", ConcurrencyRace) {
      val abandoned = freshJobName("LockAbandoned")
      val running = freshJobName("LockRunning")
      // Replicas may carry the same instance id, so it must not decide whose lock is removed.
      val sharedInstanceId = "obp_shared_final"
      List(abandoned, running).foreach(JobScheduler.tryAcquire(_, sharedInstanceId, UUID.randomUUID().toString).isDefined should equal(true))

      Given("a row nobody has written to for longer than the limit, and one written to just now")
      lastWrittenAt(abandoned, new Date(System.currentTimeMillis() - JobScheduler.AbandonedAfterMillis - 60000))

      Then("the first job has no holder any more and the second still has its own")
      JobScheduler.currentHolder(abandoned).isDefined should equal(false)
      lockRowCount(abandoned) should equal(0L)
      JobScheduler.currentHolder(running).isDefined should equal(true)

      JobScheduler.findAllByName(running).foreach(JobScheduler.delete)
    }

    Scenario("K3b: the lock of a killed process is removed even when its row has no job id", ConcurrencyRace) {
      val jobName = freshJobName("LockNoJobId")
      JobScheduler.tryAcquire(jobName, "obp_shared_final", UUID.randomUUID().toString).isDefined should equal(true)
      DoobieUtil.runUpdate(sql"UPDATE jobscheduler SET jobid = ${Option.empty[String]} WHERE name = $jobName".update.run) should equal(1)
      lastWrittenAt(jobName, new Date(System.currentTimeMillis() - JobScheduler.AbandonedAfterMillis - 60000))

      JobScheduler.currentHolder(jobName).isDefined should equal(false)
      lockRowCount(jobName) should equal(0L)
    }

    Scenario("K4: a job that runs longer than the limit keeps its lock, and gives it back at the end", ConcurrencyRace) {
      val jobName = freshJobName("LockLongJob")
      val lock = JobScheduler.tryAcquire(jobName, "obp_shared_final", UUID.randomUUID().toString)
        .openOrThrowException("the lock is free")
      JobScheduler.whileHeld(lock, heartbeatMillis = 100) {
        lastWrittenAt(jobName, new Date(System.currentTimeMillis() - JobScheduler.AbandonedAfterMillis - 60000))
        eventually(timeout(Span(10, Seconds)), interval(Span(50, Millis))) {
          JobScheduler.findByName(jobName).toOption.flatMap(job => JobScheduler.lastWrittenAt(job.jobId)).map(_.getTime).getOrElse(0L) should be >
            (System.currentTimeMillis() - 60000)
        }
        JobScheduler.currentHolder(jobName).isDefined should equal(true)
      }
      lockRowCount(jobName) should equal(0L)
    }
  }
}

package code.scheduler

import org.scalatest.concurrent.Eventually
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import org.scalatest.time.{Millis, Seconds, Span}

import java.util.concurrent.atomic.AtomicInteger

/** A timer stops for good when its task throws. One failed run must not end a scheduled job until the next restart. */
class SchedulerTickTest extends AnyFlatSpec with Matchers with Eventually {

  "a scheduled task" should "run again after a run that failed" in {
    val runs = new AtomicInteger(0)
    SchedulerUtil.startTask(interval = 1, () => {
      if (runs.incrementAndGet() == 1) throw new java.sql.SQLTransientConnectionException("the database did not answer")
    })
    eventually(timeout(Span(10, Seconds)), interval(Span(100, Millis))) { runs.get should be >= 3 }
  }

  it should "not throw when the work fails" in {
    noException should be thrownBy SchedulerUtil.tick("a job")(throw new RuntimeException("no connection")).run()
  }
}

package code.api.berlin.group.v1_3

import code.api.util.{APIUtil, DoobieUtil}
import code.api.util.APIUtil.OAuth._
import code.setup.DefaultUsers
import code.transactionrequests.MappedTransactionRequest
import doobie._
import doobie.implicits._
import org.scalatest.Tag

import scala.concurrent.{Await, Future}
import scala.concurrent.duration._

/**
 * Requests that wait for the lock of one payment must leave the threads free that the request holding the lock needs
 * to go on, and must not wait for ever.
 */
class BgLockWaitTest extends BerlinGroupServerSetupV1_3 with DefaultUsers {

  object BgLockWait extends Tag("BgLockWait")

  /** Runs `body` while another connection holds the lock of a stored payment. */
  private def whileLocked[A](paymentId: String)(body: => A): A = {
    MappedTransactionRequest.create.mTransactionRequestId(paymentId).mStatus("INITIATED").saveMe()
    val holder = APIUtil.vendor.HikariDatasource.ds.getConnection()
    try {
      holder.setAutoCommit(false)
      val lock = holder.prepareStatement("UPDATE mappedtransactionrequest SET mstatus = 'PENDING' WHERE mtransactionrequestid = ?")
      lock.setString(1, paymentId)
      lock.executeUpdate() should equal(1)
      lock.close()
      body
    } finally {
      holder.rollback()
      holder.close()
    }
  }

  Feature("waiting for the lock of a payment") {

    Scenario("the threads that requests run on stay free while many requests wait for one payment", BgLockWait) {
      import com.openbankproject.commons.ExecutionContext.Implicits.global
      val paymentId = APIUtil.generateUUID()
      whileLocked(paymentId) {
        val waiting = (1 to Runtime.getRuntime.availableProcessors()).map(_ => BgOpenAuthorisations.lockPayment(paymentId))
        withClue("the request that holds the lock could not go on: ")(Await.result(Future("went on"), 500.millis) should equal("went on"))
        Await.result(Future.sequence(waiting), 60.seconds).toSet should equal(Set(false))
      }
    }

    Scenario("only a few requests wait for one payment, the others are told at once to try again", BgLockWait) {
      import com.openbankproject.commons.ExecutionContext.Implicits.global
      val paymentId = APIUtil.generateUUID()
      whileLocked(paymentId) {
        val requests = (1 to 40).map(_ => BgOpenAuthorisations.lockPayment(paymentId))
        Thread.sleep(500)
        requests.count(!_.isCompleted) should equal(BgOpenAuthorisations.MaxWaitingPerResource)
        Await.result(Future.sequence(requests), 60.seconds).toSet should equal(Set(false))
      }
    }

    Scenario("requests waiting for other payments do not turn away the first request for a payment", BgLockWait) {
      val waiters = new LockWaiters(maxPerResource = 2, maxInTotal = 3)
      waiters.waitFor("a")(waiters.waitFor("a")(waiters.waitFor("a")(true))) should equal(false)
      waiters.waitFor("a")(waiters.waitFor("a")(waiters.waitFor("b") {
        withClue("the limit in total: ")(waiters.waitFor("b")(true) should equal(false))
        waiters.waitFor("c")(true)
      })) should equal(true)
      an[IllegalStateException] should be thrownBy waiters.waitFor("a")(throw new IllegalStateException("lock failed"))
      withClue("everyone has left again: ")(waiters.waitFor("a")(waiters.waitFor("a")(true)) should equal(true))
    }

    Scenario("a wait for a lock ends after the time given, and the transaction can go on", BgLockWait) {
      val paymentId = APIUtil.generateUUID()
      whileLocked(paymentId) {
        val select = fr"SELECT mstatus FROM mappedtransactionrequest" ++ DoobieUtil.lockHint ++
          fr"WHERE mtransactionrequestid = $paymentId" ++ DoobieUtil.forUpdate
        val startedAt = System.currentTimeMillis()
        val (outcome, limitAfterwards, banksOfNobody) = DoobieUtil.runUpdateInOwnTransaction(for {
          outcome <- FC.WeakAsyncConnectionIO.attempt(DoobieUtil.lockWithin[String](select, 3))
          limit <- FC.raw { c => val s = c.createStatement(); try s.getQueryTimeout finally s.close() }
          count <- sql"SELECT COUNT(*) FROM mappedbank WHERE permalink = 'nobody'".query[Long].unique
        } yield (outcome, limit, count))
        outcome.isLeft should equal(true)
        // H2 ends the wait by its own lock timeout, the other databases by the limit given here.
        (System.currentTimeMillis() - startedAt) should be < 8000L
        limitAfterwards should equal(0)
        banksOfNobody should equal(0L)
      }
    }
  }
}

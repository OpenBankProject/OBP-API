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

import java.util.{Date, UUID}

import code.api.util.APIUtil
import code.setup.ServerSetup
import code.transactionrequests.MappedTransactionRequest
import net.liftweb.mapper.{By, DB}

/**
 * The outdatedBerlinGroupTransactions task: a Berlin Group payment still RCVD after the time limit is rejected.
 * Seeds payment rows, backdates them with SQL and runs the task directly.
 */
class TransactionSchedulerTest extends ServerSetup {

  private val limitInSeconds = 300

  private def payment(status: String, minutesAgo: Long): String = {
    val paymentId = UUID.randomUUID.toString
    MappedTransactionRequest.create.mTransactionRequestId(paymentId).mStatus(status).saveMe()
    DB.runUpdate(
      s"UPDATE ${MappedTransactionRequest.dbTableName} SET ${MappedTransactionRequest.updatedAt.dbColumnName} = ? " +
        s"WHERE ${MappedTransactionRequest.mTransactionRequestId.dbColumnName} = ?",
      List(new Date(new Date().getTime - minutesAgo * 60000L), paymentId)
    )
    paymentId
  }

  private def statusOf(paymentId: String): String =
    MappedTransactionRequest.find(By(MappedTransactionRequest.mTransactionRequestId, paymentId)).map(_.mStatus.get).openOr("missing")

  Feature("Rejecting Berlin Group payments that stay RCVD") {

    Scenario("A payment RCVD for longer than the limit is rejected; a recent one and a booked one are left alone") {
      val outdated = payment("RCVD", minutesAgo = 10)
      val recent = payment("RCVD", minutesAgo = 1)
      val booked = payment("COMPLETED", minutesAgo = 10)
      TransactionScheduler.outdatedBerlinGroupTransactions(limitInSeconds)
      statusOf(outdated) shouldBe "RJCT"
      withClue("the payment says when it was rejected: ") {
        val changed = MappedTransactionRequest.find(By(MappedTransactionRequest.mTransactionRequestId, outdated)).map(_.updatedAt.get.getTime)
        changed.openOr(0L) should be > (new Date().getTime - 5 * 60000L)
      }
      statusOf(recent) shouldBe "RCVD"
      statusOf(booked) shouldBe "COMPLETED"
    }

    Scenario("A payment that is being booked while the task runs stays booked") {
      val paymentId = payment("RCVD", minutesAgo = 10)
      val booking = APIUtil.vendor.HikariDatasource.ds.getConnection()
      try {
        booking.setAutoCommit(false)
        val book = booking.prepareStatement("UPDATE mappedtransactionrequest SET mstatus = ? WHERE mtransactionrequestid = ?")
        book.setString(1, "COMPLETED")
        book.setString(2, paymentId)
        book.executeUpdate() shouldBe 1
        book.close()
        import scala.concurrent.ExecutionContext.Implicits.global
        val task = scala.concurrent.Future(TransactionScheduler.outdatedBerlinGroupTransactions(limitInSeconds))
        // Long enough for the task to have read the payment, short of H2's lock timeout.
        Thread.sleep(500)
        booking.commit()
        scala.concurrent.Await.result(task, scala.concurrent.duration.Duration(30, "s"))
      } finally {
        booking.rollback()
        booking.close()
      }
      statusOf(paymentId) shouldBe "COMPLETED"
    }
  }
}

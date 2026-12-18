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
package code.concurrency

import code.api.Constant.SYSTEM_OWNER_VIEW_ID
import code.api.util.APIUtil
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.CanUpdateTransactionRequestStatusAtAnyBank
import code.api.v4_0_0.{ChallengeAnswerJson400, V400ServerSetup}
import code.api.v5_1_0.PostTransactionRequestStatusJsonV510
import code.entitlement.Entitlement
import code.setup.APIResponse
import code.transactionrequests.MappedTransactionRequest
import org.json4s.native.Serialization.write

import scala.concurrent.{Await, Future}
import scala.concurrent.duration._

/**
 * Requests for a payment that another request has locked wait for a limited time, and only a few of them wait at once.
 * Each one that waits keeps a database connection, which the request that holds the lock may need.
 */
class PaymentLockWaitTest extends V400ServerSetup {

  import com.openbankproject.commons.ExecutionContext.Implicits.global

  /** Sends requests for a payment whose row another connection has locked, and checks how they are answered. */
  private def allButAFewAreToldToTryAgain(send: String => Future[APIResponse]): Unit = {
    // The first request loads the classes it needs, so it is not measured.
    Await.result(send(APIUtil.generateUUID()), 30.seconds)

    val paymentId = APIUtil.generateUUID()
    MappedTransactionRequest.insert(MappedTransactionRequest.empty.copy(transactionRequestId = paymentId, status = "INITIATED", transactionType = "SANDBOX_TAN"))
    val holder = APIUtil.vendor.HikariDatasource.ds.getConnection()
    try {
      holder.setAutoCommit(false)
      val lock = holder.prepareStatement("UPDATE mappedtransactionrequest SET mstatus = 'PENDING' WHERE mtransactionrequestid = ?")
      lock.setString(1, paymentId)
      lock.executeUpdate() should equal(1)
      lock.close()

      val mayWait = 4
      val answers = (1 to mayWait + 4).map(_ => send(paymentId))
      Thread.sleep(1000)
      val answered = answers.flatMap(_.value.flatMap(_.toOption)).map(answer => s"${answer.code} ${answer.body}")
      withClue(s"answered while the payment was locked: $answered, ")(answered should have size 4)
      Await.result(Future.sequence(answers), 30.seconds).map(_.code).toSet should equal(Set(400))
    } finally {
      holder.rollback()
      holder.close()
    }
  }

  Feature("a payment that another request has locked") {

    Scenario("only a few answers to its challenge wait in v4.0.0") {
      allButAFewAreToldToTryAgain { paymentId =>
        makePostRequestAsync(
          (v4_0_0_Request / "banks" / testBankId1.value / "accounts" / testAccountId1.value / SYSTEM_OWNER_VIEW_ID /
            "transaction-request-types" / "SANDBOX_TAN" / "transaction-requests" / paymentId / "challenge").POST <@ (user1),
          write(ChallengeAnswerJson400(id = "any", answer = "123")))
      }
    }

    Scenario("only a few updates of its status wait in v5.1.0") {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanUpdateTransactionRequestStatusAtAnyBank.toString)
      allButAFewAreToldToTryAgain { paymentId =>
        makePutRequestAsync(
          (v5_1_0_Request / "management" / "transaction-requests" / paymentId).PUT <@ (user1),
          write(PostTransactionRequestStatusJsonV510("COMPLETED")))
      }
    }
  }
}

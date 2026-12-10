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

package code.api.berlin.group.v1_3

import code.api.Constant.SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.InitiatePaymentResponseJson
import code.api.util.APIUtil.OAuth._
import code.model.dataAccess.BankAccountRouting
import code.setup.{APIResponse, DefaultUsers}
import code.transactionChallenge.Challenges
import code.views.Views
import com.openbankproject.commons.model.{ChallengeCommons, ViewId}
import com.openbankproject.commons.model.enums.{AccountRoutingScheme, PaymentServiceTypes, StrongCustomerAuthenticationStatus, TransactionRequestTypes}
import net.liftweb.common.Full
import net.liftweb.mapper.By
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic
import org.scalatest.Tag

/**
 * What answering a payment's cancellation authorisation does to the payment.
 *
 * The mapped challenge store refuses a wrong answer with an error instead of recording the authorisation as
 * failed, so the outcomes a core banking system reports through its own connector are simulated here by a
 * connector that wraps the mapped one.
 */
class BerlinGroupV13PaymentCancellationTest extends BerlinGroupServerSetupV1_3 with DefaultUsers {

  object BerlinGroupV13PaymentCancellation extends Tag("BerlinGroupV13PaymentCancellation")

  private val sepa = TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString
  private val payments = PaymentServiceTypes.payments.toString
  private val StartAuthorisationBody = """{"scaAuthenticationData":""}"""
  private val CorrectAnswerBody = """{"scaAuthenticationData":"123"}"""

  private def ibanAccounts = BankAccountRouting
    .findAll(By(BankAccountRouting.AccountRoutingScheme, AccountRoutingScheme.IBAN.toString))
    .filterNot(_.bankId.value == "DEFAULT_BANK_ID_NOT_SET")

  private def mayPayFrom(account: BankAccountRouting): Unit =
    Views.views.vend.systemView(ViewId(SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID))
      .flatMap(view => Views.views.vend.grantAccessToSystemView(account.bankId, account.accountId, view, resourceUser1))
      .openOrThrowException("could not grant the payment initiation view")

  private def paymentBody(from: BankAccountRouting, to: BankAccountRouting, amount: String) =
    s"""{
       | "debtorAccount": { "iban": "${from.accountRouting.address}" },
       | "instructedAmount": { "currency": "EUR", "amount": "$amount" },
       | "creditorAccount": { "iban": "${to.accountRouting.address}" },
       | "creditorName": "70charname"
       |}""".stripMargin

  private def payment(paymentId: String) = V1_3_BG / payments / sepa / paymentId

  private def statusOf(paymentId: String): String =
    (makeGetRequest((payment(paymentId) / "status").GET <@ (user1)).body \ "transactionStatus").extract[String]

  /** A payment that is booked (ACCP) and large enough for its cancellation to need an authorisation. */
  private def bookedPayment(): String = {
    val from = ibanAccounts.head
    mayPayFrom(from)
    val lodged = makePostRequest((V1_3_BG / payments / sepa).POST <@ (user1), paymentBody(from, ibanAccounts.last, "123"))
    lodged.code should equal(201)
    val paymentId = lodged.body.extract[InitiatePaymentResponseJson].paymentId
    statusOf(paymentId) should equal("ACCP")
    paymentId
  }

  /** Asks for the payment's cancellation and starts its cancellation authorisation; returns the authorisation's id. */
  private def cancellationAuthorisationOf(paymentId: String): String = {
    makeDeleteRequest(payment(paymentId).DELETE <@ (user1)).code should equal(202)
    val started = makePostRequest((payment(paymentId) / "cancellation-authorisations").POST <@ (user1), StartAuthorisationBody)
    started.code should equal(201)
    (started.body \ "authorisationId").extract[String]
  }

  private def answerCancellation(paymentId: String, authorisationId: String): APIResponse =
    makePutRequest((payment(paymentId) / "cancellation-authorisations" / authorisationId).PUT <@ (user1), CorrectAnswerBody)

  /**
   * Runs `body` with a connector that answers every challenge validation with the challenge marked as failed,
   * as a core banking system does when the PSU gives a wrong code.
   */
  private def withConnectorFailingChallenges[A](body: => A): A = {
    val original = code.bankconnectors.Connector.connector.vend
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef =
        if (method.getName == "validateChallengeAnswerC4") {
          val challenge = Challenges.ChallengeProvider.vend.getChallenge(args(2).asInstanceOf[String])
            .openOrThrowException("the challenge must exist")
          val failed = ChallengeCommons(challenge.challengeId, challenge.transactionRequestId, challenge.expectedAnswer,
            challenge.expectedUserId, challenge.salt, successful = false, challenge.challengeType, challenge.consentId,
            challenge.basketId, challenge.scaMethod, Some(StrongCustomerAuthenticationStatus.failed),
            challenge.authenticationMethodId, challenge.attemptCounter)
          scala.concurrent.Future.successful((Full(failed), args(5)))
        } else
          try method.invoke(original, Option(args).getOrElse(Array.empty[AnyRef]): _*)
          catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
    }
    val replacement = java.lang.reflect.Proxy
      .newProxyInstance(classOf[code.bankconnectors.Connector].getClassLoader, Array(classOf[code.bankconnectors.Connector]), handler)
      .asInstanceOf[code.bankconnectors.Connector]
    code.bankconnectors.Connector.connector.default.set(replacement)
    try body finally code.bankconnectors.Connector.connector.default.set(original)
  }

  feature("a failed cancellation authorisation leaves the payment as it was") {

    scenario("a booked payment whose cancellation authorisation failed is still booked, and can be cancelled again", BerlinGroupV13PaymentCancellation) {
      val paymentId = bookedPayment()
      val authorisationId = cancellationAuthorisationOf(paymentId)

      val answered = withConnectorFailingChallenges(answerCancellation(paymentId, authorisationId))

      answered.code should equal(200)
      (answered.body \ "scaStatus").extract[String] should equal("failed")
      withClue("the money had moved and was not given back, yet the payment was reported as rejected: ") {
        statusOf(paymentId) should equal("ACCP")
      }
      makeDeleteRequest(payment(paymentId).DELETE <@ (user1)).code should equal(202)
    }
  }

  feature("a payment that did not go through is reported with a Berlin Group status") {

    scenario("a rejected or failed payment is reported as RJCT", BerlinGroupV13PaymentCancellation) {
      List("REJECTED", "FAILED").foreach { stored =>
        val paymentId = bookedPayment()
        code.transactionrequests.MappedTransactionRequest
          .find(By(code.transactionrequests.MappedTransactionRequest.mTransactionRequestId, paymentId))
          .openOrThrowException("the payment must be stored").mStatus(stored).saveMe()
        withClue(s"a payment stored as $stored: ") {
          statusOf(paymentId) should equal("RJCT")
        }
      }
    }
  }
}

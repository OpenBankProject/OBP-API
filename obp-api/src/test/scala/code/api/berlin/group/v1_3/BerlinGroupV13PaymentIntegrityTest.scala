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
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{InitiatePaymentResponseJson, StartPaymentAuthorisationJson}
import code.api.util.APIUtil.OAuth._
import code.model.dataAccess.{BankAccountRouting, MappedBankAccount}
import code.setup.{APIResponse, DefaultUsers}
import code.views.Views
import com.openbankproject.commons.model.{TransactionRequestId, ViewId}
import com.openbankproject.commons.model.enums.{AccountRoutingScheme, PaymentServiceTypes, TransactionRequestTypes}
import net.liftweb.common.Full
import net.liftweb.mapper.By
import org.json4s.{jvalue2extractable, jvalue2monadic}
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._

/**
 * What a Berlin Group payment may reveal, accept and move.
 *
 *  - a TPP that acts as itself and has no PSU yet must not learn the balance of an arbitrary account,
 *  - an amount has to be a plain decimal of at most 14 digits and 3 decimals, as the standard says,
 *  - a product the server does not implement is refused with a 4xx, never a 500,
 *  - a payment that has been executed stays executed, whatever the balance does afterwards,
 *  - one answered challenge books one payment, however many requests carry the answer.
 */
class BerlinGroupV13PaymentIntegrityTest extends BerlinGroupServerSetupV1_3 with DefaultUsers {

  object BerlinGroupV13PaymentIntegrity extends Tag("BerlinGroupV13PaymentIntegrity")

  private val sepa = TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString
  private val payments = PaymentServiceTypes.payments.toString
  private val StartAuthorisationBody = """{"scaAuthenticationData":""}"""
  private val CorrectAnswerBody = """{"scaAuthenticationData":"123"}"""

  private def ibanAccounts = BankAccountRouting
    .findAll(By(BankAccountRouting.AccountRoutingScheme, AccountRoutingScheme.IBAN.toString))
    .filterNot(_.bankId.value == "DEFAULT_BANK_ID_NOT_SET")

  private def accountOf(routing: BankAccountRouting) = MappedBankAccount.find(
    By(MappedBankAccount.bank, routing.bankId.value),
    By(MappedBankAccount.theAccountId, routing.accountId.value)).openOrThrowException("account must exist")

  private def balanceOf(routing: BankAccountRouting) = accountOf(routing).balance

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

  private def initiateAsPsu(amount: String, product: String = sepa): APIResponse = {
    val from = ibanAccounts.head
    mayPayFrom(from)
    makePostRequest((V1_3_BG / payments / product).POST <@ (user1), paymentBody(from, ibanAccounts.last, amount))
  }

  private def statusAs(paymentId: String, as: Option[(Consumer, Token)]): APIResponse =
    makeGetRequest((V1_3_BG / payments / sepa / paymentId / "status").GET <@ (as))

  feature("a TPP without a PSU learns nothing about the payer's account") {

    scenario("the status of a payment lodged by the TPP alone does not say whether the account holds the amount", BerlinGroupV13PaymentIntegrity) {
      val from = ibanAccounts.head
      val to = ibanAccounts.last
      val lodge = makePostRequest((V1_3_BG / payments / sepa).POST <@ (application1), paymentBody(from, to, "2001"),
        List("TPP-Redirect-URI" -> "https://tpp.example.com/ok", "TPP-Nok-Redirect-URI" -> "https://tpp.example.com/nok"))
      lodge.code should equal(201)
      val paymentId = lodge.body.extract[InitiatePaymentResponseJson].paymentId

      val status = statusAs(paymentId, application1)

      status.code should equal(200)
      withClue("the TPP can binary-search any IBAN's balance with a series of payments: ") {
        (status.body \ "fundsAvailable").toOption shouldBe empty
      }
    }
  }

  feature("the amount of a payment is a plain decimal") {

    scenario("more than three decimals is refused", BerlinGroupV13PaymentIntegrity) {
      initiateAsPsu("10.12345").code should (be >= 400 and be < 500)
    }

    scenario("exponent notation is refused", BerlinGroupV13PaymentIntegrity) {
      initiateAsPsu("1e2").code should (be >= 400 and be < 500)
    }

    scenario("more than fourteen integer digits is refused", BerlinGroupV13PaymentIntegrity) {
      initiateAsPsu("123456789012345").code should (be >= 400 and be < 500)
    }
  }

  feature("a product that is not implemented is refused cleanly") {

    scenario("instant SEPA credit transfers answer with a 4xx", BerlinGroupV13PaymentIntegrity) {
      val response = initiateAsPsu("10", product = "instant-sepa-credit-transfers")
      withClue(s"body ${response.body}: ") {
        response.code should (be >= 400 and be < 500)
      }
    }
  }

  feature("an executed payment stays executed") {

    scenario("draining the account afterwards does not turn the payment back into received", BerlinGroupV13PaymentIntegrity) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val lodged = initiateAsPsu("10")
      lodged.code should equal(201)
      val paymentId = lodged.body.extract[InitiatePaymentResponseJson].paymentId
      val executedStatus = (statusAs(paymentId, user1).body \ "transactionStatus").extract[String]
      val from = ibanAccounts.head
      val drained = accountOf(from)
      drained.accountBalance.set(0L)
      drained.save

      val after = (statusAs(paymentId, user1).body \ "transactionStatus").extract[String]

      withClue(s"status before draining was $executedStatus: ") {
        after should equal(executedStatus)
      }
    }
  }

  feature("one answered challenge books one payment") {

    scenario("the same answer sent twice at once moves the money once", BerlinGroupV13PaymentIntegrity) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val lodged = initiateAsPsu("2001")
      lodged.code should equal(201)
      val paymentId = lodged.body.extract[InitiatePaymentResponseJson].paymentId
      val started = makePostRequest((V1_3_BG / payments / sepa / paymentId / "authorisations").POST <@ (user1),
        StartAuthorisationBody)
      started.code should equal(201)
      val authorisationId = started.body.extract[StartPaymentAuthorisationJson].authorisationId
      val debited = ibanAccounts.head
      val balanceBefore = balanceOf(debited)
      val request = (V1_3_BG / payments / sepa / paymentId / "authorisations" / authorisationId)

      val answers = (1 to 8).map(_ => makePutRequestAsync(request.PUT <@ (user1), CorrectAnswerBody))
      answers.foreach(Await.result(_, 60.seconds))

      withClue("every concurrent answer was accepted and booked: ") {
        balanceOf(debited) should equal(balanceBefore - BigDecimal(2001))
      }
    }

    scenario("two authorisations of one payment answered at once book it once", BerlinGroupV13PaymentIntegrity) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val debited = ibanAccounts.head
      (1 to 5).foreach { round =>
        val lodged = initiateAsPsu("2001")
        lodged.code should equal(201)
        val paymentId = lodged.body.extract[InitiatePaymentResponseJson].paymentId
        // Two open initiation authorisations on one payment is a normal state: a PSU may start a second
        // one when the first code did not arrive. Each is answered with its own, correct, code.
        val authorisationIds = (1 to 2).map { _ =>
          val started = makePostRequest((V1_3_BG / payments / sepa / paymentId / "authorisations").POST <@ (user1),
            StartAuthorisationBody)
          started.code should equal(201)
          started.body.extract[StartPaymentAuthorisationJson].authorisationId
        }
        val balanceBefore = balanceOf(debited)

        val answers = authorisationIds.map(id => makePutRequestAsync(
          (V1_3_BG / payments / sepa / paymentId / "authorisations" / id).PUT <@ (user1), CorrectAnswerBody))
        val codes = answers.map(Await.result(_, 60.seconds).code).sorted

        withClue(s"round $round, answers $codes: ") {
          balanceOf(debited) should equal(balanceBefore - BigDecimal(2001))
          // The second answer is refused: 409 when it lost the race, 400 when it arrived after the payment
          // had already left RCVD.
          codes should (equal(List(200, 400)) or equal(List(200, 409)))
        }
      }
    }
  }

  feature("a payment is claimed for booking where the mapped store holds it") {

    scenario("a payment in the mapped store is claimed once, and one held elsewhere is not mistaken for a claimed one", BerlinGroupV13PaymentIntegrity) {
      import Http4sBGv13PIS.BookingClaim
      val lodged = initiateAsPsu("2001")
      lodged.code should equal(201)
      val paymentId = lodged.body.extract[InitiatePaymentResponseJson].paymentId

      Http4sBGv13PIS.claimForBooking(paymentId, "RCVD") should equal(Full(BookingClaim.Claimed))
      Http4sBGv13PIS.claimForBooking(paymentId, "RCVD") should equal(Full(BookingClaim.TakenAlready))
      withClue("a payment a connector keeps outside the mapped store would be refused on every answer and never booked: ") {
        Http4sBGv13PIS.claimForBooking(java.util.UUID.randomUUID().toString, "RCVD") should equal(Full(BookingClaim.NotInMappedStore))
      }
    }
  }

  /** Runs `body` with a connector that fails every attempt to mark a transaction request COMPLETED. */
  private def withConnectorFailingCompletion[A](body: => A): A = {
    val original = code.bankconnectors.Connector.connector.vend
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef =
        if (method.getName == "saveTransactionRequestStatusImpl" && args(1) == "COMPLETED")
          scala.concurrent.Future.successful((net.liftweb.common.Failure("status store unavailable"), args(2)))
        else
          try method.invoke(original, Option(args).getOrElse(Array.empty[AnyRef]): _*)
          catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
    }
    val replacement = java.lang.reflect.Proxy
      .newProxyInstance(classOf[code.bankconnectors.Connector].getClassLoader, Array(classOf[code.bankconnectors.Connector]), handler)
      .asInstanceOf[code.bankconnectors.Connector]
    code.bankconnectors.Connector.connector.default.set(replacement)
    try body finally code.bankconnectors.Connector.connector.default.set(original)
  }

  feature("a payment whose booking failed part way is not booked again") {

    scenario("when marking the booked payment completed fails, it cannot be claimed and booked a second time", BerlinGroupV13PaymentIntegrity) {
      import Http4sBGv13PIS.BookingClaim
      val lodged = initiateAsPsu("2001")
      lodged.code should equal(201)
      val paymentId = lodged.body.extract[InitiatePaymentResponseJson].paymentId
      val payment = code.bankconnectors.Connector.connector.vend
        .getTransactionRequestImpl(TransactionRequestId(paymentId), None).map(_._1)
        .openOrThrowException("the payment must be stored")
      val debited = ibanAccounts.head
      val balanceBefore = balanceOf(debited)

      val attempt = withConnectorFailingCompletion {
        Await.ready(Http4sBGv13PIS.bookOnce(accountOf(debited), payment, "RCVD", None), 60.seconds).value
      }

      attempt.exists(_.isFailure) should equal(true)
      balanceOf(debited) should equal(balanceBefore - BigDecimal(2001))
      withClue("the money had moved, yet the payment went back to RCVD where it can be booked again: ") {
        Http4sBGv13PIS.claimForBooking(paymentId, "RCVD") should equal(Full(BookingClaim.TakenAlready))
      }
    }
  }

  /** Runs `body` with a connector that books slowly and counts its bookings, keeping no payment in the mapped store. */
  private def withConnectorKeepingPayments[A](bookings: java.util.concurrent.atomic.AtomicInteger)(body: => A): A = {
    val original = code.bankconnectors.Connector.connector.vend
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef =
        method.getName match {
          case "createTransactionAfterChallengeV210" =>
            bookings.incrementAndGet()
            Thread.sleep(500)
            scala.concurrent.Future.successful((Full(args(1)), args(2)))
          case "saveTransactionRequestStatusImpl" => scala.concurrent.Future.successful((Full(true), args(2)))
          case _ =>
            try method.invoke(original, Option(args).getOrElse(Array.empty[AnyRef]): _*)
            catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
        }
    }
    val replacement = java.lang.reflect.Proxy
      .newProxyInstance(classOf[code.bankconnectors.Connector].getClassLoader, Array(classOf[code.bankconnectors.Connector]), handler)
      .asInstanceOf[code.bankconnectors.Connector]
    code.bankconnectors.Connector.connector.default.set(replacement)
    try body finally code.bankconnectors.Connector.connector.default.set(original)
  }

  feature("a payment a connector keeps outside the mapped store is booked once") {

    scenario("two authorisations of such a payment answered at once book it once", BerlinGroupV13PaymentIntegrity) {
      val lodged = initiateAsPsu("2001")
      lodged.code should equal(201)
      val stored = code.bankconnectors.Connector.connector.vend
        .getTransactionRequestImpl(TransactionRequestId(lodged.body.extract[InitiatePaymentResponseJson].paymentId), None)
        .map(_._1).openOrThrowException("the payment must be stored")
      // the same payment under an id the mapped store does not hold, as a connector would keep it
      val payment = stored.copy(id = TransactionRequestId(java.util.UUID.randomUUID().toString))
      val bookings = new java.util.concurrent.atomic.AtomicInteger(0)

      val booked = withConnectorKeepingPayments(bookings) {
        val attempts = (1 to 2).map(_ => Http4sBGv13PIS.bookOnce(accountOf(ibanAccounts.head), payment, "RCVD", None))
        attempts.map(Await.result(_, 60.seconds)).sorted
      }

      withClue(s"both answers were booked by the connector, results $booked: ") {
        bookings.get should equal(1)
        booked should equal(List(false, true))
      }
    }

    scenario("a booking that times out keeps its claim, and one the connector refuses gives it up", BerlinGroupV13PaymentIntegrity) {
      import code.api.util.ErrorMessages.AdapterTimeOurError
      val lodged = initiateAsPsu("2001")
      lodged.code should equal(201)
      val stored = code.bankconnectors.Connector.connector.vend
        .getTransactionRequestImpl(TransactionRequestId(lodged.body.extract[InitiatePaymentResponseJson].paymentId), None)
        .map(_._1).openOrThrowException("the payment must be stored")
      def bookFailing(message: String) = {
        val payment = stored.copy(id = TransactionRequestId(java.util.UUID.randomUUID().toString))
        val attempt = withConnectorFailingBooking(message) {
          Await.ready(Http4sBGv13PIS.bookOnce(accountOf(ibanAccounts.head), payment, "RCVD", None), 60.seconds).value
        }
        attempt.exists(_.isFailure) should equal(true)
        payment.id.value
      }

      val timedOut = bookFailing(s"$AdapterTimeOurError The stored procedure did not answer in time.")
      val refused = bookFailing("OBP-50000: the core banking system refused the payment.")

      withClue("a payment whose booking timed out could be claimed and booked a second time: ") {
        code.bankconnectors.DoobieTransactionRequestQueries.claimTransactionRequest(timedOut) should equal(Full(false))
      }
      code.bankconnectors.DoobieTransactionRequestQueries.claimTransactionRequest(refused) should equal(Full(true))
    }
  }

  /** Runs `body` with a connector whose every booking fails with `message`. */
  private def withConnectorFailingBooking[A](message: String)(body: => A): A = {
    val original = code.bankconnectors.Connector.connector.vend
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef =
        if (method.getName == "createTransactionAfterChallengeV210")
          scala.concurrent.Future.successful((net.liftweb.common.Failure(message), args(2)))
        else
          try method.invoke(original, Option(args).getOrElse(Array.empty[AnyRef]): _*)
          catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
    }
    val replacement = java.lang.reflect.Proxy
      .newProxyInstance(classOf[code.bankconnectors.Connector].getClassLoader, Array(classOf[code.bankconnectors.Connector]), handler)
      .asInstanceOf[code.bankconnectors.Connector]
    code.bankconnectors.Connector.connector.default.set(replacement)
    try body finally code.bankconnectors.Connector.connector.default.set(original)
  }

  feature("the Embedded approach's steps are refused, not answered with an example") {

    scenario("an Embedded step on a real payment's authorisation is refused and changes nothing", BerlinGroupV13PaymentIntegrity) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val debited = ibanAccounts.head
      val lodged = initiateAsPsu("2001")
      lodged.code should equal(201)
      val paymentId = lodged.body.extract[InitiatePaymentResponseJson].paymentId
      val authorisations = V1_3_BG / payments / sepa / paymentId / "authorisations"
      def refused(response: APIResponse, what: String): Unit = withClue(s"$what: ${response.body}: ") {
        response.code should equal(400)
        response.body.toString should include("OBP-35068")
      }

      List("""{"psuData":{"password":"start12"}}""", """{"authenticationMethodId":"sms"}""").foreach { body =>
        refused(makePostRequest(authorisations.POST <@ (user1), body), s"starting an authorisation with $body")
      }
      val authorisationId = makePostRequest(authorisations.POST <@ (user1), StartAuthorisationBody)
        .body.extract[StartPaymentAuthorisationJson].authorisationId
      val balanceBefore = balanceOf(debited)
      List("""{"psuData":{"password":"start12"}}""", """{"authenticationMethodId":"sms"}""", """{"confirmationCode":"123"}""").foreach { body =>
        refused(makePutRequest((authorisations / authorisationId).PUT <@ (user1), body), s"answering the authorisation with $body")
      }

      withClue("nothing was booked and the payment still waits for its authorisation: ") {
        balanceOf(debited) should equal(balanceBefore)
        (statusAs(paymentId, user1).body \ "transactionStatus").extract[String] should equal("RCVD")
      }
      And("the authorisation can still be answered")
      makePutRequest((authorisations / authorisationId).PUT <@ (user1), CorrectAnswerBody).code should equal(200)
      balanceOf(debited) should equal(balanceBefore - BigDecimal(2001))
    }
  }
}

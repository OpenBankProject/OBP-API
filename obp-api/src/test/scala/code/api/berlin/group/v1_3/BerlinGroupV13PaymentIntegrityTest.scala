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

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.Constant.SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{InitiatePaymentResponseJson, StartPaymentAuthorisationJson}
import code.api.util.APIUtil.OAuth._
import code.bankconnectors.{BankAccountRoutingRow, DoobieBankAccountRoutingQueries}
import code.model.dataAccess.MappedBankAccount
import code.setup.{APIResponse, DefaultUsers}
import code.views.Views
import com.openbankproject.commons.model.{TransactionRequest, TransactionRequestId, ViewId}
import com.openbankproject.commons.model.enums.{AccountRoutingScheme, PaymentServiceTypes, TransactionRequestTypes}
import doobie.implicits._
import net.liftweb.common.Full
import org.json4s.{jvalue2extractable, jvalue2monadic}
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic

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

  private def ibanAccounts = DoobieBankAccountRoutingQueries
    .findAllByScheme(AccountRoutingScheme.IBAN.toString)
    .filterNot(_.bankId.value == "DEFAULT_BANK_ID_NOT_SET")

  private def accountOf(routing: BankAccountRoutingRow) = MappedBankAccount.find(
    routing.bankId.value, routing.accountId.value).openOrThrowException("account must exist")

  private def balanceOf(routing: BankAccountRoutingRow) = accountOf(routing).balance

  private def mayPayFrom(account: BankAccountRoutingRow): Unit =
    Views.views.vend.systemView(ViewId(SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID))
      .flatMap(view => Views.views.vend.grantAccessToSystemView(account.bankId, account.accountId, view, resourceUser1))
      .openOrThrowException("could not grant the payment initiation view")

  private def paymentBody(from: BankAccountRoutingRow, to: BankAccountRoutingRow, amount: String) =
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

  Feature("a TPP without a PSU learns nothing about the payer's account") {

    Scenario("the status of a payment lodged by the TPP alone does not say whether the account holds the amount", BerlinGroupV13PaymentIntegrity) {
      val from = ibanAccounts.head
      val to = ibanAccounts.last
      val lodge = makePostRequest((V1_3_BG / payments / sepa).POST <@ (application1), paymentBody(from, to, "2001"),
        List("TPP-Redirect-URI" -> "https://tpp.example.com/ok", "TPP-Nok-Redirect-URI" -> "https://tpp.example.com/nok"))
      lodge.code should equal(201)
      val paymentId = lodge.body.extractAs[InitiatePaymentResponseJson].paymentId

      val status = statusAs(paymentId, application1)

      status.code should equal(200)
      withClue("the TPP can binary-search any IBAN's balance with a series of payments: ") {
        (status.body \ "fundsAvailable").toOption shouldBe empty
      }
    }
  }

  Feature("the amount of a payment is a plain decimal") {

    Scenario("more than three decimals is refused", BerlinGroupV13PaymentIntegrity) {
      initiateAsPsu("10.12345").code should (be >= 400 and be < 500)
    }

    Scenario("exponent notation is refused", BerlinGroupV13PaymentIntegrity) {
      initiateAsPsu("1e2").code should (be >= 400 and be < 500)
    }

    Scenario("more than fourteen integer digits is refused", BerlinGroupV13PaymentIntegrity) {
      initiateAsPsu("123456789012345").code should (be >= 400 and be < 500)
    }
  }

  Feature("a product that is not implemented is refused cleanly") {

    Scenario("instant SEPA credit transfers answer with a 4xx", BerlinGroupV13PaymentIntegrity) {
      val response = initiateAsPsu("10", product = "instant-sepa-credit-transfers")
      withClue(s"body ${response.body}: ") {
        response.code should (be >= 400 and be < 500)
      }
    }
  }

  Feature("an executed payment stays executed") {

    Scenario("draining the account afterwards does not turn the payment back into received", BerlinGroupV13PaymentIntegrity) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val lodged = initiateAsPsu("10")
      lodged.code should equal(201)
      val paymentId = lodged.body.extractAs[InitiatePaymentResponseJson].paymentId
      val executedStatus = (statusAs(paymentId, user1).body \ "transactionStatus").extractAs[String]
      val from = ibanAccounts.head
      MappedBankAccount.setBalance(from.bankId.value, from.accountId.value, 0L).openOrThrowException("account must exist")

      val after = (statusAs(paymentId, user1).body \ "transactionStatus").extractAs[String]

      withClue(s"status before draining was $executedStatus: ") {
        after should equal(executedStatus)
      }
    }
  }

  Feature("one answered challenge books one payment") {

    Scenario("the same answer sent twice at once moves the money once", BerlinGroupV13PaymentIntegrity) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val lodged = initiateAsPsu("2001")
      lodged.code should equal(201)
      val paymentId = lodged.body.extractAs[InitiatePaymentResponseJson].paymentId
      val started = makePostRequest((V1_3_BG / payments / sepa / paymentId / "authorisations").POST <@ (user1),
        StartAuthorisationBody)
      started.code should equal(201)
      val authorisationId = started.body.extractAs[StartPaymentAuthorisationJson].authorisationId
      val debited = ibanAccounts.head
      val balanceBefore = balanceOf(debited)
      val request = (V1_3_BG / payments / sepa / paymentId / "authorisations" / authorisationId)

      val answers = (1 to 8).map(_ => makePutRequestAsync(request.PUT <@ (user1), CorrectAnswerBody))
      answers.foreach(Await.result(_, 60.seconds))

      withClue("every concurrent answer was accepted and booked: ") {
        balanceOf(debited) should equal(balanceBefore - BigDecimal(2001))
      }
    }

    Scenario("two authorisations of one payment answered at once book it once", BerlinGroupV13PaymentIntegrity) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val debited = ibanAccounts.head
      (1 to 5).foreach { round =>
        val lodged = initiateAsPsu("2001")
        lodged.code should equal(201)
        val paymentId = lodged.body.extractAs[InitiatePaymentResponseJson].paymentId
        // Two open initiation authorisations on one payment is a normal state: a PSU may start a second
        // one when the first code did not arrive. Each is answered with its own, correct, code.
        val authorisationIds = (1 to 2).map { _ =>
          val started = makePostRequest((V1_3_BG / payments / sepa / paymentId / "authorisations").POST <@ (user1),
            StartAuthorisationBody)
          started.code should equal(201)
          started.body.extractAs[StartPaymentAuthorisationJson].authorisationId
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

  Feature("a payment is claimed for booking where the mapped store holds it") {

    Scenario("a payment in the mapped store is claimed once, and one held elsewhere is not mistaken for a claimed one", BerlinGroupV13PaymentIntegrity) {
      import Http4sBGv13PIS.BookingClaim
      val lodged = initiateAsPsu("2001")
      lodged.code should equal(201)
      val paymentId = lodged.body.extractAs[InitiatePaymentResponseJson].paymentId

      Http4sBGv13PIS.claimForBooking(paymentId, "RCVD") should equal(Full(BookingClaim.Claimed))
      Http4sBGv13PIS.claimForBooking(paymentId, "RCVD") should equal(Full(BookingClaim.TakenAlready))
      val heldElsewhere = java.util.UUID.randomUUID().toString
      withClue("a payment a connector keeps outside the mapped store would be refused on every answer and never booked: ") {
        Http4sBGv13PIS.claimForBooking(heldElsewhere, "RCVD") should equal(Full(BookingClaim.ClaimedOutsideMappedStore))
      }
      withClue("a payment a connector keeps outside the mapped store could be claimed, and booked, twice: ") {
        Http4sBGv13PIS.claimForBooking(heldElsewhere, "RCVD") should equal(Full(BookingClaim.TakenAlready))
      }
    }
  }

  Feature("a payment being booked, or booked already, is not booked again") {

    Scenario("a payment read as PENDING or COMPLETED is not claimed or booked a second time", BerlinGroupV13PaymentIntegrity) {
      import Http4sBGv13PIS.BookingClaim
      val lodged = initiateAsPsu("2003")
      lodged.code should equal(201)
      val paymentId = lodged.body.extractAs[InitiatePaymentResponseJson].paymentId
      val payment = code.bankconnectors.Connector.connector.vend
        .getTransactionRequestImpl(TransactionRequestId(paymentId), None).map(_._1)
        .openOrThrowException("the payment must be stored")
      val debited = ibanAccounts.head
      val balanceBefore = balanceOf(debited)

      // Another request has claimed the payment and is booking it.
      Http4sBGv13PIS.claimForBooking(paymentId, "RCVD") should equal(Full(BookingClaim.Claimed))
      withClue("a caller that read the payment as PENDING booked it as well: ") {
        Await.result(Http4sBGv13PIS.bookOnce(accountOf(debited), payment, "PENDING", None), 60.seconds) should equal(false)
        balanceOf(debited) should equal(balanceBefore)
      }

      code.bankconnectors.DoobieTransactionRequestQueries.compareAndSetStatus(paymentId, "PENDING", "COMPLETED")
      withClue("a caller that read the payment as COMPLETED booked it again: ") {
        Await.result(Http4sBGv13PIS.bookOnce(accountOf(debited), payment, "COMPLETED", None), 60.seconds) should equal(false)
        balanceOf(debited) should equal(balanceBefore)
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

  Feature("a payment whose booking failed part way is not booked again") {

    Scenario("when marking the booked payment completed fails, it cannot be claimed and booked a second time", BerlinGroupV13PaymentIntegrity) {
      import Http4sBGv13PIS.BookingClaim
      val lodged = initiateAsPsu("2001")
      lodged.code should equal(201)
      val paymentId = lodged.body.extractAs[InitiatePaymentResponseJson].paymentId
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

  /**
   * Runs `body` with a connector that answers every request to move money (makePaymentv210) with an
   * error, as a core banking system outside OBP does when the connection drops or times out, whether or
   * not it has posted the payment. Everything else goes to the real connector.
   */
  private def withPaymentCallFailingOutsideObp[A](body: => A): A = {
    val original = code.bankconnectors.Connector.connector.vend
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef =
        if (method.getName == "makePaymentv210")
          scala.concurrent.Future.successful((net.liftweb.common.Failure("connection reset by the core banking system"), args.last))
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

  Feature("a payment in the mapped store whose money a system outside OBP moves") {

    Scenario("when booking it fails, it stays PENDING and is not booked again", BerlinGroupV13PaymentIntegrity) {
      import Http4sBGv13PIS.BookingClaim
      val lodged = initiateAsPsu("2002")
      lodged.code should equal(201)
      val paymentId = lodged.body.extractAs[InitiatePaymentResponseJson].paymentId
      val payment = code.bankconnectors.Connector.connector.vend
        .getTransactionRequestImpl(TransactionRequestId(paymentId), None).map(_._1)
        .openOrThrowException("the payment must be stored")
      val debited = ibanAccounts.head

      val attempt = withPaymentCallFailingOutsideObp {
        Await.ready(Http4sBGv13PIS.bookOnce(accountOf(debited), payment, "RCVD", None), 60.seconds).value
      }

      attempt.exists(_.isFailure) should equal(true)
      withClue("the system outside OBP may have posted the payment, yet it went back to RCVD where it can be booked again: ") {
        Http4sBGv13PIS.claimForBooking(paymentId, "RCVD") should equal(Full(BookingClaim.TakenAlready))
      }
    }

    Scenario("booking runs in OBP's database only when the connector, or the routing of both booking methods, is mapped", BerlinGroupV13PaymentIntegrity) {
      import code.methodrouting.{MethodRoutingCommons, MethodRoutingProvider}
      val bankId = ibanAccounts.head.bankId
      code.transactionrequests.PaymentBooking.runsInThisDatabase(bankId) should equal(true)
      withPaymentCallFailingOutsideObp {
        code.transactionrequests.PaymentBooking.runsInThisDatabase(bankId) should equal(false)
      }
      for (method <- List("makePaymentv210", "createTransactionAfterChallengeV210")) {
        val routing = MethodRoutingProvider.connectorMethodProvider.vend.createOrUpdate(
          MethodRoutingCommons(method, "stored_procedure_vDec2019", isBankIdExactMatch = false, Some(".*"))
        ).openOrThrowException("the method routing must be stored")
        try withClue(s"$method is routed to a stored procedure: ") {
          code.transactionrequests.PaymentBooking.runsInThisDatabase(bankId) should equal(false)
        } finally MethodRoutingProvider.connectorMethodProvider.vend.delete(routing.methodRoutingId.get)
      }
      code.transactionrequests.PaymentBooking.runsInThisDatabase(bankId) should equal(true)
    }

    Scenario("for a payment booked by another method, the routing of that method decides", BerlinGroupV13PaymentIntegrity) {
      import code.methodrouting.{MethodRoutingCommons, MethodRoutingProvider}
      val bankId = ibanAccounts.head.bankId
      val transferBooking = List("createTransactionAfterChallengev300")
      code.transactionrequests.PaymentBooking.runsInThisDatabase(bankId, transferBooking) should equal(true)
      val routing = MethodRoutingProvider.connectorMethodProvider.vend.createOrUpdate(
        MethodRoutingCommons("createTransactionAfterChallengev300", "stored_procedure_vDec2019", isBankIdExactMatch = false, Some(".*"))
      ).openOrThrowException("the method routing must be stored")
      try {
        code.transactionrequests.PaymentBooking.runsInThisDatabase(bankId, transferBooking) should equal(false)
        code.transactionrequests.PaymentBooking.runsInThisDatabase(bankId) should equal(true)
      } finally MethodRoutingProvider.connectorMethodProvider.vend.delete(routing.methodRoutingId.get)
    }
  }

  /** The outcome recorded on the booking claim of a payment held elsewhere, if it was claimed. */
  private def bookingOutcome(paymentId: String): Option[String] =
    code.api.util.DoobieUtil.runQuery(
      sql"SELECT outcome FROM payment_booking_claim WHERE transaction_request_id = $paymentId".query[String].option)

  Feature("a claim on a payment held elsewhere while every request holds a connection") {

    Scenario("the claim is written without waiting for the request connection pool", BerlinGroupV13PaymentIntegrity) {
      // Each request holds a connection of the main pool for its whole transaction. Take every connection
      // that is left, as many concurrent requests would, and claim a payment as one of them would.
      val pool = code.api.util.APIUtil.vendor.HikariDatasource.ds
      val held = scala.collection.mutable.ListBuffer.empty[java.sql.Connection]
      try {
        while (pool.getHikariPoolMXBean.getActiveConnections < pool.getMaximumPoolSize) held += pool.getConnection()
        val claim = scala.concurrent.Future(
          code.bankconnectors.DoobieTransactionRequestQueries.claimPaymentHeldElsewhere(java.util.UUID.randomUUID().toString)
        )(scala.concurrent.ExecutionContext.global)
        Await.result(claim, 10.seconds) should equal(Full(true))
      } finally held.foreach(_.close())
    }
  }

  Feature("a request cancelled while a system outside OBP books the payment") {

    Scenario("the payment stays claimed: the request transaction is not rolled back under the booking", BerlinGroupV13PaymentIntegrity) {
      import Http4sBGv13PIS.BookingClaim
      import cats.effect.IO
      import cats.effect.unsafe.implicits.global
      import code.api.util.http4s.RequestScopeConnection
      import org.http4s.{Response, Status}
      val lodged = initiateAsPsu("2003")
      lodged.code should equal(201)
      val paymentId = lodged.body.extractAs[InitiatePaymentResponseJson].paymentId
      val payment = code.bankconnectors.Connector.connector.vend
        .getTransactionRequestImpl(TransactionRequestId(paymentId), None).map(_._1)
        .openOrThrowException("the payment must be stored")
      val debited = accountOf(ibanAccounts.head)
      val bookings = new java.util.concurrent.atomic.AtomicInteger(0)

      withPaymentsMadeOverRest(bookings, answerAfter = 2.seconds, transactionId = None) {
        // As ResourceDocMiddleware runs an answer: in a request transaction, with the error turned into a
        // response as executeAndRespond does. The request is cancelled while the booking is still running,
        // as the endpoint timeout or a client that hangs up does. The claim (RCVD to PENDING) is written in
        // the request transaction, so a rollback would put the payment back to RCVD while it is booked.
        val request = RequestScopeConnection.withBusinessDBTransaction(
          RequestScopeConnection.fromFuture(Http4sBGv13PIS.bookOnce(debited, payment, "RCVD", None))
            .attempt.map(_ => Response[IO](Status.Ok))
        )
        val fiber = request.start.unsafeRunSync()
        val deadline = System.currentTimeMillis() + 30000
        while (bookings.get() == 0 && System.currentTimeMillis() < deadline) Thread.sleep(50)
        // Cancelling waits until the booking has ended, so it is bounded here: a booking that waits for the
        // lock its own request holds would never end.
        val ended = (fiber.cancel *> fiber.join).unsafeRunTimed(60.seconds)
        withClue("the booking never ended, because it waits on another connection for the row its own request has locked: ") {
          ended.isDefined should equal(true)
        }
        withClue("awaiting the booking could be cancelled, so the request transaction holding the claim was not committed: ") {
          ended.exists(_.isSuccess) should equal(true)
        }
        bookings.get() should equal(1)
      }

      withClue("the request was cancelled, and the payment went back to RCVD while it was being booked: ") {
        Http4sBGv13PIS.claimForBooking(paymentId, "RCVD") should equal(Full(BookingClaim.TakenAlready))
      }
    }
  }

  Feature("a payment in the mapped store that the REST connector books") {

    Scenario("the answer books it once and marks it COMPLETED", BerlinGroupV13PaymentIntegrity) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val lodged = initiateAsPsu("2004")
      lodged.code should equal(201)
      val paymentId = lodged.body.extractAs[InitiatePaymentResponseJson].paymentId
      val authorisations = V1_3_BG / payments / sepa / paymentId / "authorisations"
      val started = makePostRequest(authorisations.POST <@ (user1), StartAuthorisationBody)
      started.code should equal(201)
      val authorisationId = started.body.extractAs[StartPaymentAuthorisationJson].authorisationId
      val bookings = new java.util.concurrent.atomic.AtomicInteger(0)
      val transactionId = java.util.UUID.randomUUID().toString

      val answered = withPaymentsMadeOverRest(bookings, answerAfter = 100.millis, transactionId = Some(transactionId)) {
        makePutRequest((authorisations / authorisationId).PUT <@ (user1), CorrectAnswerBody)
      }

      bookings.get() should equal(1)
      withClue("the REST connector answers on a thread of its own, and the work after it left the request's connection: ") {
        withClue(s"${answered.body}: ")(answered.code should equal(200))
        val stored = code.transactionrequests.TransactionRequests.transactionRequestProvider.vend
          .getMappedTransactionRequest(TransactionRequestId(paymentId)).openOrThrowException("the payment must be stored")
        stored.status should equal("COMPLETED")
        stored.transactionIds should equal(transactionId)
      }
    }
  }

  Feature("a payment booked by a connector that answers on a thread outside the request") {

    /** Books a payment with `book` in a request transaction and gives the status the payment has afterwards. */
    def statusAfterBooking(amount: String, outside: PaymentsMadeOutside = OverGrpc)(book: (MappedBankAccount, TransactionRequest) => scala.concurrent.Future[Any]): String = {
      import cats.effect.IO
      import cats.effect.unsafe.implicits.global
      import code.api.util.http4s.RequestScopeConnection
      import org.http4s.{Response, Status}
      val lodged = initiateAsPsu(amount)
      lodged.code should equal(201)
      val paymentId = TransactionRequestId(lodged.body.extractAs[InitiatePaymentResponseJson].paymentId)
      def stored: TransactionRequest = code.bankconnectors.Connector.connector.vend
        .getTransactionRequestImpl(paymentId, None).map(_._1).openOrThrowException("the payment must be stored")
      val payment = stored
      val debited = accountOf(ibanAccounts.head)

      val answered = outside.around {
        RequestScopeConnection.withBusinessDBTransaction(
          RequestScopeConnection.fromFuture(book(debited, payment)).map(_ => Response[IO](Status.Ok))
        ).attempt.unsafeRunTimed(30.seconds)
      }

      withClue("the request waited for a lock that only it holds: ") { answered shouldBe defined }
      withClue(s"booking failed with ${answered.flatMap(_.left.toOption)}: ") { answered.exists(_.isRight) should equal(true) }
      stored.status
    }

    Scenario("a Berlin Group payment is booked and marked completed", BerlinGroupV13PaymentIntegrity) {
      statusAfterBooking("2004") { (debited, payment) =>
        Http4sBGv13PIS.bookOnce(debited, payment, "RCVD", None)
      } should equal("COMPLETED")
    }

    Scenario("the work after booking a Berlin Group payment stays in the request without the star connector", BerlinGroupV13PaymentIntegrity) {
      import code.api.util.http4s.RequestScopeConnection.currentProxy
      import com.openbankproject.commons.ExecutionContext.Implicits.global
      @volatile var connectionAfterBooking: Option[java.sql.Connection] = None
      // The connector keeps the final status itself, so OBP's own row stays as the claim left it.
      statusAfterBooking("2006", WithoutStar) { (debited, payment) =>
        Http4sBGv13PIS.bookOnce(debited, payment, "RCVD", None).map { booked =>
          connectionAfterBooking = Option(currentProxy.get())
          booked
        }
      } should equal("PENDING")
      withClue("the work after the booking lost the request's connection: ") {
        connectionAfterBooking.isDefined should equal(true)
      }
    }

    /** Books a payment the way v4.0.0 does, in a request that has locked the payment's row. */
    def bookWithRowLocked(debited: MappedBankAccount, payment: TransactionRequest): scala.concurrent.Future[Any] = {
      import code.api.util.NewStyle
      import code.api.util.RowLocks
      import code.transactionrequests.PaymentBooking
      import com.openbankproject.commons.ExecutionContext.Implicits.global
      RowLocks.lockTransactionRequest(payment.id.value).flatMap { _ =>
        PaymentBooking.bookPaymentInMappedStore(debited.bankId, payment.id, PaymentBooking.BookingMethodsV210) {
          NewStyle.function.createTransactionAfterChallengeV210(debited, payment, None)
        }
      }
    }

    Scenario("a payment whose row the request has locked is booked and marked completed", BerlinGroupV13PaymentIntegrity) {
      statusAfterBooking("2005")(bookWithRowLocked) should equal("COMPLETED")
    }

    Scenario("a payment whose row the request has locked is booked and marked completed without the star connector", BerlinGroupV13PaymentIntegrity) {
      statusAfterBooking("2007", WithoutStar)(bookWithRowLocked) should equal("COMPLETED")
    }
  }

  /**
   * Runs `body` with makePaymentv210 routed to the gRPC connector, and a gRPC server that accepts every
   * payment. The connector answers on a thread that knows nothing of the request, as RabbitMQ's does.
   */
  private def withPaymentCallRoutedToGrpc[A](body: => A): A = {
    import code.bankconnectors.grpc.GrpcUtils
    import code.bankconnectors.grpc.api.{ObpConnectorRequest, ObpConnectorResponse, ObpConnectorServiceGrpc}
    import code.methodrouting.{MethodRoutingCommons, MethodRoutingProvider}
    import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder

    val acceptEveryPayment = new ObpConnectorServiceGrpc.ObpConnectorService {
      override def processObpRequest(request: ObpConnectorRequest): scala.concurrent.Future[ObpConnectorResponse] =
        scala.concurrent.Future.successful(ObpConnectorResponse(
          s"""{"inboundAdapterCallContext":{"correlationId":""},"status":{"errorCode":"","backendMessages":[]},
             |"data":{"value":"${java.util.UUID.randomUUID()}"}}""".stripMargin))
    }
    val server = NettyServerBuilder.forPort(GrpcUtils.port)
      .addService(ObpConnectorServiceGrpc.bindService(acceptEveryPayment, scala.concurrent.ExecutionContext.global))
      .build().start()
    try {
      val routing = MethodRoutingProvider.connectorMethodProvider.vend.createOrUpdate(
        MethodRoutingCommons("makePaymentv210", "grpc_vFeb2026", isBankIdExactMatch = false, Some(".*"))
      ).openOrThrowException("the method routing must be stored")
      try body finally MethodRoutingProvider.connectorMethodProvider.vend.delete(routing.methodRoutingId.get)
    } finally server.shutdownNow()
  }

  /** Where requests to move money go while a test runs. */
  private sealed trait PaymentsMadeOutside { def around[A](body: => A): A }
  private case object OverGrpc extends PaymentsMadeOutside {
    def around[A](body: => A): A = withPaymentCallRoutedToGrpc(body)
  }
  private case object WithoutStar extends PaymentsMadeOutside {
    def around[A](body: => A): A = withPaymentsMadeWithoutStar(body)
  }

  /**
   * Runs `body` with a connector that is not the star connector, as when the `connector` prop names RabbitMQ
   * or gRPC. A system outside OBP then books the whole payment and keeps its status. It accepts every payment
   * and answers on a thread of its own.
   */
  private def withPaymentsMadeWithoutStar[A](body: => A): A = {
    val original = code.bankconnectors.Connector.connector.vend
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef =
        if (method.getName == "createTransactionAfterChallengeV210" || method.getName == "saveTransactionRequestStatusImpl") {
          val accepted = args(1) match {
            case payment: TransactionRequest => payment.copy(status = "COMPLETED")
            case _ => true
          }
          val answer = scala.concurrent.Promise[(Any, Any)]()
          val client = new Thread(() => {
            Thread.sleep(100)
            answer.success((Full(accepted), args.last))
            ()
          })
          client.start()
          answer.future
        }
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

  /**
   * Runs `body` while requests to move money (makePaymentv210) are routed to the REST connector, which calls
   * a core banking system outside OBP. That system answers after `answerAfter`: with `transactionId` when
   * there is one, otherwise with an error. `bookings` counts the requests it got.
   *
   * The REST connector answers on a thread of its HTTP client, which knows nothing of the OBP request, as
   * the RabbitMQ and gRPC connectors do on theirs.
   */
  private def withPaymentsMadeOverRest[A](bookings: java.util.concurrent.atomic.AtomicInteger, answerAfter: FiniteDuration,
                                          transactionId: Option[String])(body: => A): A = {
    import code.methodrouting.{MethodRoutingCommons, MethodRoutingParam, MethodRoutingProvider}
    val coreBankingSystem = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0)
    coreBankingSystem.createContext("/makePaymentv210", exchange => {
      exchange.getRequestBody.readAllBytes()
      bookings.incrementAndGet()
      Thread.sleep(answerAfter.toMillis)
      val (code, answer) = transactionId match {
        case Some(id) => (200,
          s"""{"inboundAdapterCallContext":{"correlationId":"1"},"status":{"errorCode":"","backendMessages":[]},"data":{"value":"$id"}}""")
        case None => (500, """{"code":500,"message":"the core banking system answered too late"}""")
      }
      val bytes = answer.getBytes("UTF-8")
      exchange.getResponseHeaders.add("Content-Type", "application/json")
      exchange.sendResponseHeaders(code, bytes.length)
      exchange.getResponseBody.write(bytes)
      exchange.close()
    })
    coreBankingSystem.start()
    try {
      val url = s"http://127.0.0.1:${coreBankingSystem.getAddress.getPort}/makePaymentv210"
      val routing = MethodRoutingProvider.connectorMethodProvider.vend.createOrUpdate(
        MethodRoutingCommons("makePaymentv210", "rest_vMar2019", isBankIdExactMatch = false, Some(".*"),
          List(MethodRoutingParam("url", url)))
      ).openOrThrowException("the method routing must be stored")
      try body finally MethodRoutingProvider.connectorMethodProvider.vend.delete(routing.methodRoutingId.get)
    } finally coreBankingSystem.stop(0)
  }

  /**
   * A payment that a connector keeps outside the mapped store, as a stored procedure, REST or RabbitMQ
   * connector does. `bookings` counts how often the connector was asked to book it; `failBooking` makes
   * that booking fail, and `failStatusChange` makes every change of its status fail.
   */
  private class PaymentHeldElsewhere(val payment: TransactionRequest, val failBooking: Boolean,
                                     val failStatusChange: Boolean = false) {
    val bookings = new java.util.concurrent.atomic.AtomicInteger(0)
    @volatile var status: String = payment.status
  }

  /**
   * Runs `body` with a connector that keeps `held.payment` itself and passes everything else to the
   * real connector. Booking the payment takes a moment, so that answers sent together overlap.
   */
  private def withPaymentHeldElsewhere[A](held: PaymentHeldElsewhere)(body: => A): A = {
    import scala.concurrent.ExecutionContext.Implicits.global
    val original = code.bankconnectors.Connector.connector.vend
    val heldId = held.payment.id
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef =
        (method.getName, Option(args).map(_.toList).getOrElse(Nil)) match {
          case ("getTransactionRequestImpl", (id: TransactionRequestId) :: cc :: Nil) if id == heldId =>
            Full((held.payment.copy(status = held.status), cc))
          case ("saveTransactionRequestStatusImpl", (id: TransactionRequestId) :: (status: String) :: cc :: Nil) if id == heldId =>
            if (held.failStatusChange)
              scala.concurrent.Future.successful((net.liftweb.common.Failure("status store unavailable"), cc))
            else {
              held.status = status
              scala.concurrent.Future.successful((Full(true), cc))
            }
          case ("createTransactionAfterChallengeV210", _ :: (payment: TransactionRequest) :: cc :: Nil) if payment.id == heldId =>
            held.bookings.incrementAndGet()
            scala.concurrent.Future {
              Thread.sleep(500)
              if (held.failBooking) (net.liftweb.common.Failure("core banking system unavailable"), cc)
              else (Full(payment), cc)
            }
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

  /** A lodged payment, copied under a new id that the mapped store does not hold. */
  private def lodgedPaymentHeldElsewhere(failBooking: Boolean = false, failStatusChange: Boolean = false): PaymentHeldElsewhere = {
    val lodged = initiateAsPsu("2001")
    lodged.code should equal(201)
    val stored = code.bankconnectors.Connector.connector.vend
      .getTransactionRequestImpl(TransactionRequestId(lodged.body.extractAs[InitiatePaymentResponseJson].paymentId), None)
      .map(_._1).openOrThrowException("the payment must be stored")
    new PaymentHeldElsewhere(stored.copy(id = TransactionRequestId(java.util.UUID.randomUUID().toString)), failBooking, failStatusChange)
  }

  Feature("a payment a connector keeps outside the mapped store is booked once") {

    Scenario("two answers that arrive together book it once", BerlinGroupV13PaymentIntegrity) {
      val held = lodgedPaymentHeldElsewhere()
      val debited = accountOf(ibanAccounts.head)

      val booked = withPaymentHeldElsewhere(held) {
        val answers = (1 to 2).map(_ => Http4sBGv13PIS.bookOnce(debited, held.payment, "RCVD", None))
        answers.map(Await.result(_, 60.seconds)).toList.sorted
      }

      withClue("the connector was asked to book the payment more than once, so the payer was debited twice: ") {
        held.bookings.get should equal(1)
      }
      booked should equal(List(false, true))
      held.status should equal("COMPLETED")
      bookingOutcome(held.payment.id.value) should equal(Some("BOOKED"))
    }

    Scenario("when booking it fails, it is marked PENDING and never booked again", BerlinGroupV13PaymentIntegrity) {
      val held = lodgedPaymentHeldElsewhere(failBooking = true)
      val debited = accountOf(ibanAccounts.head)

      val (first, second) = withPaymentHeldElsewhere(held) {
        val first = Await.ready(Http4sBGv13PIS.bookOnce(debited, held.payment, "RCVD", None), 60.seconds).value
        val second = Await.result(Http4sBGv13PIS.bookOnce(debited, held.payment, "RCVD", None), 60.seconds)
        (first, second)
      }

      withClue("the booking failure was not passed on: ") { first.exists(_.isFailure) should equal(true) }
      withClue("OBP cannot tell whether the money moved, yet the payment was booked again: ") {
        second should equal(false)
        held.bookings.get should equal(1)
      }
      held.status should equal("PENDING")
      bookingOutcome(held.payment.id.value) should equal(Some("FAILED"))
    }

    Scenario("when booking it fails and its status cannot be changed either, the booking failure is passed on", BerlinGroupV13PaymentIntegrity) {
      val held = lodgedPaymentHeldElsewhere(failBooking = true, failStatusChange = true)
      val debited = accountOf(ibanAccounts.head)

      val (first, second) = withPaymentHeldElsewhere(held) {
        val first = Await.ready(Http4sBGv13PIS.bookOnce(debited, held.payment, "RCVD", None), 60.seconds).value
        val second = Await.result(Http4sBGv13PIS.bookOnce(debited, held.payment, "RCVD", None), 60.seconds)
        (first, second)
      }

      withClue(s"the caller did not see the booking failure: $first: ") {
        first.exists(_.isFailure) should equal(true)
        first.flatMap(_.failed.toOption).map(_.getMessage).getOrElse("") should not include "status store unavailable"
      }
      second should equal(false)
      held.bookings.get should equal(1)
      bookingOutcome(held.payment.id.value) should equal(Some("FAILED"))
    }
  }

  Feature("the Embedded approach's steps are refused, not answered with an example") {

    Scenario("an Embedded step on a real payment's authorisation is refused and changes nothing", BerlinGroupV13PaymentIntegrity) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val debited = ibanAccounts.head
      val lodged = initiateAsPsu("2001")
      lodged.code should equal(201)
      val paymentId = lodged.body.extractAs[InitiatePaymentResponseJson].paymentId
      val authorisations = V1_3_BG / payments / sepa / paymentId / "authorisations"
      def refused(response: APIResponse, what: String): Unit = withClue(s"$what: ${response.body}: ") {
        response.code should equal(400)
        response.body.toString should include("OBP-35068")
      }

      List("""{"psuData":{"password":"start12"}}""", """{"authenticationMethodId":"sms"}""").foreach { body =>
        refused(makePostRequest(authorisations.POST <@ (user1), body), s"starting an authorisation with $body")
      }
      val authorisationId = makePostRequest(authorisations.POST <@ (user1), StartAuthorisationBody)
        .body.extractAs[StartPaymentAuthorisationJson].authorisationId
      val balanceBefore = balanceOf(debited)
      List("""{"psuData":{"password":"start12"}}""", """{"authenticationMethodId":"sms"}""", """{"confirmationCode":"123"}""").foreach { body =>
        refused(makePutRequest((authorisations / authorisationId).PUT <@ (user1), body), s"answering the authorisation with $body")
      }

      withClue("nothing was booked and the payment still waits for its authorisation: ") {
        balanceOf(debited) should equal(balanceBefore)
        (statusAs(paymentId, user1).body \ "transactionStatus").extractAs[String] should equal("RCVD")
      }
      And("the authorisation can still be answered")
      makePutRequest((authorisations / authorisationId).PUT <@ (user1), CorrectAnswerBody).code should equal(200)
      balanceOf(debited) should equal(balanceBefore - BigDecimal(2001))
    }
  }
}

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
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.InitiatePaymentResponseJson
import code.api.util.APIUtil.OAuth._
import code.bankconnectors.DoobieBankAccountRoutingQueries
import code.setup.{APIResponse, DefaultUsers}
import code.transactionChallenge.Challenges
import code.views.Views
import com.openbankproject.commons.model.{BankAccountRoutingTrait, ChallengeCommons, TransactionId, TransactionRequestId, ViewId}
import com.openbankproject.commons.model.enums.{AccountRoutingScheme, PaymentServiceTypes, StrongCustomerAuthenticationStatus, TransactionRequestTypes}
import net.liftweb.common.Full
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic
import org.scalatest.Tag

/**
 * What asking for a payment's cancellation, and answering an authorisation of the payment, does to the payment.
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

  private def ibanAccounts = DoobieBankAccountRoutingQueries
    .findAllByScheme(AccountRoutingScheme.IBAN.toString)
    .filterNot(_.bankId.value == "DEFAULT_BANK_ID_NOT_SET")

  private def mayPayFrom(account: BankAccountRoutingTrait): Unit =
    Views.views.vend.systemView(ViewId(SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID))
      .flatMap(view => Views.views.vend.grantAccessToSystemView(account.bankId, account.accountId, view, resourceUser1))
      .openOrThrowException("could not grant the payment initiation view")

  private def paymentBody(from: BankAccountRoutingTrait, to: BankAccountRoutingTrait, amount: String) =
    s"""{
       | "debtorAccount": { "iban": "${from.accountRouting.address}" },
       | "instructedAmount": { "currency": "EUR", "amount": "$amount" },
       | "creditorAccount": { "iban": "${to.accountRouting.address}" },
       | "creditorName": "70charname"
       |}""".stripMargin

  private def payment(paymentId: String) = V1_3_BG / payments / sepa / paymentId

  private def statusOf(paymentId: String): String =
    (makeGetRequest((payment(paymentId) / "status").GET <@ (user1)).body \ "transactionStatus").extractAs[String]

  /** Initiates a payment of `amount` euros that is then in `status`; returns its id. */
  private def paymentOf(amount: String, status: String): String = {
    val from = ibanAccounts.head
    mayPayFrom(from)
    val lodged = makePostRequest((V1_3_BG / payments / sepa).POST <@ (user1), paymentBody(from, ibanAccounts.last, amount))
    lodged.code should equal(201)
    val paymentId = lodged.body.extractAs[InitiatePaymentResponseJson].paymentId
    statusOf(paymentId) should equal(status)
    paymentId
  }

  /** A payment that is booked (ACCP) and large enough for its cancellation to need an authorisation. */
  private def bookedPayment(): String = paymentOf("123", "ACCP")

  /** A payment that waits for the PSU's authorisation (RCVD). */
  private def receivedPayment(): String = paymentOf("2001", "RCVD")

  /** Asks for the payment's cancellation and starts its cancellation authorisation; returns the authorisation's id. */
  private def cancellationAuthorisationOf(paymentId: String): String = {
    makeDeleteRequest(payment(paymentId).DELETE <@ (user1)).code should equal(202)
    val started = makePostRequest((payment(paymentId) / "cancellation-authorisations").POST <@ (user1), StartAuthorisationBody)
    started.code should equal(201)
    (started.body \ "authorisationId").extractAs[String]
  }

  private def answerCancellation(paymentId: String, authorisationId: String): APIResponse =
    makePutRequest((payment(paymentId) / "cancellation-authorisations" / authorisationId).PUT <@ (user1), CorrectAnswerBody)

  /**
   * Runs `body` with a connector that answers the calls `answers` covers itself, by method name and arguments,
   * and hands every other call to the connector that was in use.
   */
  private def withConnectorAnswering[A](answers: PartialFunction[(String, Array[AnyRef]), AnyRef])(body: => A): A = {
    val original = code.bankconnectors.Connector.connector.vend
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef = {
        val call = (method.getName, Option(args).getOrElse(Array.empty[AnyRef]))
        if (answers.isDefinedAt(call)) answers(call)
        else
          try method.invoke(original, call._2: _*)
          catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
      }
    }
    val replacement = java.lang.reflect.Proxy
      .newProxyInstance(classOf[code.bankconnectors.Connector].getClassLoader, Array(classOf[code.bankconnectors.Connector]), handler)
      .asInstanceOf[code.bankconnectors.Connector]
    code.bankconnectors.Connector.connector.default.set(replacement)
    try body finally code.bankconnectors.Connector.connector.default.set(original)
  }

  /**
   * Runs `body` with a connector that answers every challenge validation with the challenge marked as failed,
   * as a core banking system does when the PSU gives a wrong code.
   */
  private def withConnectorFailingChallenges[A](body: => A): A = withConnectorAnswering {
    case ("validateChallengeAnswerC4", args) => failedValidation(args)
  }(body)

  /** The answer to validateChallengeAnswerC4 (with arguments `args`) of a core banking system that found the code wrong. */
  private def failedValidation(args: Array[AnyRef]): AnyRef = {
    val challenge = Challenges.ChallengeProvider.vend.getChallenge(args(2).asInstanceOf[String])
      .openOrThrowException("the challenge must exist")
    val failed = ChallengeCommons(challenge.challengeId, challenge.transactionRequestId, challenge.expectedAnswer,
      challenge.expectedUserId, challenge.salt, successful = false, challenge.challengeType, challenge.consentId,
      challenge.basketId, challenge.scaMethod, Some(StrongCustomerAuthenticationStatus.failed),
      challenge.authenticationMethodId, challenge.attemptCounter)
    scala.concurrent.Future.successful((Full(failed), args(5)))
  }

  private def storedStatusOf(paymentId: String): String = code.transactionrequests.MappedTransactionRequest
    .findByTransactionRequestId(paymentId)
    .map(_.status).openOrThrowException("the payment must be stored")

  private def transactionIdsOf(paymentId: String): String =
    code.bankconnectors.Connector.connector.vend
      .getTransactionRequestImpl(TransactionRequestId(paymentId), None).map(_._1)
      .openOrThrowException("the payment must be stored").transaction_ids

  Feature("a payment that cannot be cancelled") {

    /** Berlin Group 1.3.12, chapter 14.11.2: "The addressed payment is not cancellable", with HTTP 405. */
    def saysNotCancellable(answered: APIResponse): Unit = withClue(s"body ${answered.body}: ") {
      answered.code should equal(405)
      val error = answered.body.extract[JSONFactory_BERLIN_GROUP_1_3.ErrorMessagesBG].tppMessages.head
      error.code should equal("CANCELLATION_INVALID")
      error.text should include("OBP-40023")
    }

    Scenario("the bank says that the payment can no longer be cancelled", BerlinGroupV13PaymentCancellation) {
      val paymentId = bookedPayment()
      saysNotCancellable(withConnectorAnswering {
        case ("cancelPaymentV400", args) => scala.concurrent.Future.successful(
          (Full(com.openbankproject.commons.model.CancelPayment(canBeCancelled = false, startSca = None)), args(1)))
      }(makeDeleteRequest(payment(paymentId).DELETE <@ (user1))))
      statusOf(paymentId) should equal("ACCP")
    }

    Scenario("the payment was rejected", BerlinGroupV13PaymentCancellation) {
      val paymentId = receivedPayment()
      code.transactionrequests.MappedTransactionRequest.setStatus(paymentId, "REJECTED")
      saysNotCancellable(makeDeleteRequest(payment(paymentId).DELETE <@ (user1)))
    }
  }

  Feature("an authorised cancellation is carried out by the core banking system") {

    Scenario("the connector is asked to cancel the payment once the PSU has authorised it, and the payment is then cancelled", BerlinGroupV13PaymentCancellation) {
      val paymentId = bookedPayment()
      val authorisationId = cancellationAuthorisationOf(paymentId)
      val confirmations = scala.collection.mutable.ListBuffer.empty[List[AnyRef]]

      val answered = withConnectorAnswering {
        case ("confirmPaymentCancellation", args) =>
          confirmations += args.toList
          scala.concurrent.Future.successful((Full(true), args(3)))
      }(answerCancellation(paymentId, authorisationId))

      answered.code should equal(200)
      (answered.body \ "scaStatus").extractAs[String] should equal("finalised")
      withClue("the payment was reported cancelled while the core banking system was never told: ") {
        confirmations.toList.map(_.take(3)) should equal(List(List(TransactionRequestId(paymentId),
          TransactionId(transactionIdsOf(paymentId)), authorisationId)))
      }
      statusOf(paymentId) should equal("CANC")
    }

    Scenario("a cancellation the core banking system refuses leaves the payment uncancelled", BerlinGroupV13PaymentCancellation) {
      val paymentId = bookedPayment()
      val authorisationId = cancellationAuthorisationOf(paymentId)

      val answered = withConnectorAnswering {
        case ("confirmPaymentCancellation", args) =>
          scala.concurrent.Future.successful((net.liftweb.common.Failure("the payment has already left the bank"), args(3)))
      }(answerCancellation(paymentId, authorisationId))

      withClue(s"body ${answered.body}: ") {
        answered.code should equal(400)
        answered.body.toString should include("OBP-50224")
      }
      withClue("the bank kept the payment, so it is booked again, not waiting for a cancellation: ") {
        statusOf(paymentId) should equal("ACCP")
      }
      makeDeleteRequest(payment(paymentId).DELETE <@ (user1)).code should equal(202)
    }

    Scenario("a refusal with an error code of the bank's own is a refusal, also when the code is above 599", BerlinGroupV13PaymentCancellation) {
      val paymentId = bookedPayment()
      val authorisationId = cancellationAuthorisationOf(paymentId)

      val answered = withConnectorAnswering {
        case ("confirmPaymentCancellation", args) => scala.concurrent.Future.successful(
          (net.liftweb.common.ParamFailure("CoreBank - Status.errorCode: 50001.", net.liftweb.common.Empty, net.liftweb.common.Empty,
            code.api.APIFailure("CoreBank - Status.errorCode: 50001.", 50001)), args(3)))
      }(answerCancellation(paymentId, authorisationId))

      withClue(s"body ${answered.body}: ") {
        answered.code should equal(400)
        answered.body.toString should include("OBP-50224")
        storedStatusOf(paymentId) should equal("COMPLETED")
      }
    }

    Scenario("an answer for a payment another request keeps locked is told to try again", BerlinGroupV13PaymentCancellation) {
      val paymentId = bookedPayment()
      val authorisationId = cancellationAuthorisationOf(paymentId)
      val holder = code.api.util.APIUtil.vendor.HikariDatasource.ds.getConnection()
      val whileLocked = try {
        holder.setAutoCommit(false)
        val lock = holder.prepareStatement("UPDATE mappedtransactionrequest SET mstatus = mstatus WHERE mtransactionrequestid = ?")
        lock.setString(1, paymentId)
        lock.executeUpdate() should equal(1)
        answerCancellation(paymentId, authorisationId)
      } finally { holder.rollback(); holder.close() }

      withClue(s"body ${whileLocked.body}: ") {
        whileLocked.code should equal(409)
        whileLocked.body.toString should include(code.api.util.ErrorMessages.ResourceInUseByAnotherRequest)
      }
      answerCancellation(paymentId, authorisationId).code should equal(200)
    }

    Scenario("an adapter that cannot carry out cancellations has refused it, because the bank was never asked", BerlinGroupV13PaymentCancellation) {
      val neverAsked: List[(String, net.liftweb.common.Box[Boolean])] = List(
        "the adapter's database has no such procedure" ->
          net.liftweb.common.Failure("OBP-60015: Adapter Function Not Implemented. The database has no stored procedure obp_confirm_payment_cancellation."),
        "the adapter answered 501" ->
          net.liftweb.common.ParamFailure("Not Implemented", code.api.APIFailureNewStyle("Not Implemented", 501)))

      neverAsked.foreach { case (what, answer) =>
        val paymentId = bookedPayment()
        val authorisationId = cancellationAuthorisationOf(paymentId)
        val answered = withConnectorAnswering {
          case ("confirmPaymentCancellation", args) => scala.concurrent.Future.successful((answer, args(3)))
        }(answerCancellation(paymentId, authorisationId))
        withClue(s"$what, body ${answered.body}: ") {
          answered.code should equal(400)
          answered.body.toString should include("OBP-50224")
          storedStatusOf(paymentId) should equal("COMPLETED")
        }
      }
    }

    Scenario("a cancellation the core banking system gave no answer to is not reported as refused", BerlinGroupV13PaymentCancellation) {
      val noAnswers: List[(String, Array[AnyRef] => AnyRef)] = List(
        "the connector says the adapter timed out" -> (args => scala.concurrent.Future.successful(
          (net.liftweb.common.Failure("OBP-60014: Adapter Timeout Error. No answer within 50 seconds."), args(3)))),
        "a gateway in front of the adapter answered 504" -> (args => scala.concurrent.Future.successful(
          (net.liftweb.common.ParamFailure("Gateway Timeout", code.api.APIFailureNewStyle("Gateway Timeout", 504)), args(3)))),
        "the adapter says the bank answered it with 504" -> (args => scala.concurrent.Future.successful(
          (net.liftweb.common.ParamFailure("CoreBank - Status.errorCode: 504.", net.liftweb.common.Empty, net.liftweb.common.Empty,
            code.api.APIFailure("CoreBank - Status.errorCode: 504.", 504)), args(3)))),
        "the adapter's answer cannot be read" -> (args => scala.concurrent.Future.successful(
          (code.bankconnectors.Connector.extractAdapterResponse[com.openbankproject.commons.dto.InBoundConfirmPaymentCancellation](
            "<html>", net.liftweb.common.Empty, "obp_confirm_payment_cancellation").map(_.data), args(3)))),
        "the connector gives an empty answer" -> (args => scala.concurrent.Future.successful((net.liftweb.common.Empty, args(3)))),
        "the connection to the adapter was lost" -> (_ => scala.concurrent.Future.failed(new Exception("connection reset"))),
        "the message could not be sent" -> (_ => throw new Exception("no broker")))

      noAnswers.foreach { case (what, noAnswer) =>
        val paymentId = bookedPayment()
        val authorisationId = cancellationAuthorisationOf(paymentId)

        val answered = withConnectorAnswering {
          case ("confirmPaymentCancellation", args) => noAnswer(args)
        }(answerCancellation(paymentId, authorisationId))

        withClue(s"$what, body ${answered.body}: ") {
          answered.code should equal(500)
          answered.body.toString should include("OBP-50225")
          storedStatusOf(paymentId) should equal("CANCELLATION_PENDING")
          // The cancellation can be authorised again, which asks the bank again.
          makePostRequest((payment(paymentId) / "cancellation-authorisations").POST <@ (user1), StartAuthorisationBody).code should equal(201)
        }
      }
    }

    Scenario("a cancellation the bank refused once and then gave no answer to keeps waiting", BerlinGroupV13PaymentCancellation) {
      val paymentId = bookedPayment()
      val first = cancellationAuthorisationOf(paymentId)
      val second = (makePostRequest((payment(paymentId) / "cancellation-authorisations").POST <@ (user1),
        StartAuthorisationBody).body \ "authorisationId").extractAs[String]

      withConnectorAnswering {
        case ("confirmPaymentCancellation", args) => scala.concurrent.Future.successful((Full(false), args(3)))
      }(answerCancellation(paymentId, first)).code should equal(400)
      storedStatusOf(paymentId) should equal("COMPLETED")

      withConnectorAnswering {
        case ("confirmPaymentCancellation", _) => scala.concurrent.Future.failed(new Exception("connection reset"))
      }(answerCancellation(paymentId, second)).code should equal(500)
      storedStatusOf(paymentId) should equal("CANCELLATION_PENDING")
    }

    Scenario("the answer says what the bank did, also when the payment's status cannot be saved", BerlinGroupV13PaymentCancellation) {
      val cannotSave: PartialFunction[(String, Array[AnyRef]), AnyRef] = {
        case ("saveTransactionRequestStatusImpl", _) => scala.concurrent.Future.failed(new Exception("the status cannot be saved"))
      }

      // Refused: the payment cannot be put back.
      val refusedPayment = bookedPayment()
      val refusedAuthorisation = cancellationAuthorisationOf(refusedPayment)
      val refused = withConnectorAnswering(cannotSave.orElse {
        case ("confirmPaymentCancellation", args) => scala.concurrent.Future.successful((Full(false), args(3)))
      })(answerCancellation(refusedPayment, refusedAuthorisation))
      withClue(s"refused, body ${refused.body}: ") {
        refused.code should equal(400)
        refused.body.toString should include("OBP-50224")
      }

      // Cancelled: the TPP is told so, not that the payment is unknown.
      val cancelledPayment = bookedPayment()
      val cancelledAuthorisation = cancellationAuthorisationOf(cancelledPayment)
      List[Array[AnyRef] => AnyRef](
        _ => scala.concurrent.Future.failed(new Exception("the status cannot be saved")),
        args => scala.concurrent.Future.successful((net.liftweb.common.Failure("the status cannot be saved"), args(2)))
      ).zip(List(cancelledPayment -> cancelledAuthorisation, { val id = bookedPayment(); id -> cancellationAuthorisationOf(id) }))
        .foreach { case (save, (id, authorisation)) =>
          val cancelled = withConnectorAnswering {
            case ("saveTransactionRequestStatusImpl", args) => save(args)
            case ("confirmPaymentCancellation", args) => scala.concurrent.Future.successful((Full(true), args(3)))
          }(answerCancellation(id, authorisation))
          withClue(s"cancelled, body ${cancelled.body}: ") {
            cancelled.code should equal(500)
            cancelled.body.toString should include("OBP-50226")
          }
        }

      // No answer, after an earlier refusal has put the payment back: it cannot be set to wait again.
      val paymentId = bookedPayment()
      val first = cancellationAuthorisationOf(paymentId)
      val second = (makePostRequest((payment(paymentId) / "cancellation-authorisations").POST <@ (user1),
        StartAuthorisationBody).body \ "authorisationId").extractAs[String]
      withConnectorAnswering {
        case ("confirmPaymentCancellation", args) => scala.concurrent.Future.successful((Full(false), args(3)))
      }(answerCancellation(paymentId, first)).code should equal(400)
      val unknown = withConnectorAnswering(cannotSave.orElse {
        case ("confirmPaymentCancellation", _) => scala.concurrent.Future.failed(new Exception("connection reset"))
      })(answerCancellation(paymentId, second))
      withClue(s"no answer, body ${unknown.body}: ") {
        unknown.code should equal(500)
        unknown.body.toString should include("OBP-50225")
      }
    }

    Scenario("an answer that comes in on a thread of the connector's own is stored", BerlinGroupV13PaymentCancellation) {
      List(true -> "CANCELLED", false -> "COMPLETED").foreach { case (cancelled, expectedStatus) =>
        val paymentId = bookedPayment()
        val authorisationId = cancellationAuthorisationOf(paymentId)
        val threads = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
          // Started before the request, so the thread carries nothing of it.
          threads.submit(new Runnable { override def run(): Unit = () }).get()
          val answered = withConnectorAnswering {
            case ("confirmPaymentCancellation", args) =>
              val answer = scala.concurrent.Promise[(net.liftweb.common.Box[Boolean], AnyRef)]()
              threads.submit(new Runnable {
                override def run(): Unit = { Thread.sleep(200); answer.success((Full(cancelled), args(3))) }
              })
              answer.future
          }(answerCancellation(paymentId, authorisationId))

          withClue(s"bank answered $cancelled, body ${answered.body}: ") {
            answered.code should equal(if (cancelled) 200 else 400)
            storedStatusOf(paymentId) should equal(expectedStatus)
          }
        } finally threads.shutdown()
      }
    }

    Scenario("two cancellation authorisations answered at the same moment reach the core banking system once", BerlinGroupV13PaymentCancellation) {
      val paymentId = bookedPayment()
      val first = cancellationAuthorisationOf(paymentId)
      val startedSecond = makePostRequest((payment(paymentId) / "cancellation-authorisations").POST <@ (user1), StartAuthorisationBody)
      startedSecond.code should equal(201)
      val second = (startedSecond.body \ "authorisationId").extractAs[String]
      val confirmations = new java.util.concurrent.atomic.AtomicInteger(0)

      val answers = withConnectorAnswering {
        case ("confirmPaymentCancellation", args) =>
          confirmations.incrementAndGet()
          // Long enough for the other answer to reach the same point if nothing keeps it out.
          Thread.sleep(500)
          scala.concurrent.Future.successful((Full(true), args(3)))
      } {
        import scala.concurrent.ExecutionContext.Implicits.global
        val both = List(first, second).map(id => scala.concurrent.Future(scala.concurrent.blocking(answerCancellation(paymentId, id))))
        scala.concurrent.Await.result(scala.concurrent.Future.sequence(both), scala.concurrent.duration.Duration(60, "s"))
      }

      withClue(s"answers ${answers.map(a => a.code -> a.body)}: ") {
        confirmations.get should equal(1)
        answers.map(_.code).sorted should equal(List(200, 400))
      }
      statusOf(paymentId) should equal("CANC")
    }

    Scenario("a wrong answer that comes in while the bank is cancelling the payment does not undo the cancellation", BerlinGroupV13PaymentCancellation) {
      val paymentId = bookedPayment()
      val right = cancellationAuthorisationOf(paymentId)
      val startedWrong = makePostRequest((payment(paymentId) / "cancellation-authorisations").POST <@ (user1), StartAuthorisationBody)
      startedWrong.code should equal(201)
      val wrong = (startedWrong.body \ "authorisationId").extractAs[String]

      val answers = withConnectorAnswering {
        case ("confirmPaymentCancellation", args) =>
          // The wrong answer arrives while the bank is still cancelling.
          Thread.sleep(800)
          scala.concurrent.Future.successful((Full(true), args(3)))
        case ("validateChallengeAnswerC4", args) if args(2) == wrong => failedValidation(args)
      } {
        import scala.concurrent.ExecutionContext.Implicits.global
        val cancelling = scala.concurrent.Future(scala.concurrent.blocking(answerCancellation(paymentId, right)))
        Thread.sleep(200)
        val failing = scala.concurrent.Future(scala.concurrent.blocking(answerCancellation(paymentId, wrong)))
        scala.concurrent.Await.result(scala.concurrent.Future.sequence(List(cancelling, failing)), scala.concurrent.duration.Duration(60, "s"))
      }

      withClue(s"answers ${answers.map(a => a.code -> a.body)}: the bank cancelled the payment, yet it was reported booked again: ") {
        answers.head.code should equal(200)
        statusOf(paymentId) should equal("CANC")
      }
    }
  }

  Feature("a cancellation asked for while another request is changing the payment") {

    Scenario("the cancellation waits for that change and then decides on the payment's new status", BerlinGroupV13PaymentCancellation) {
      val paymentId = receivedPayment()
      // Another request has changed the payment's status and not committed yet, as one that is booking it does.
      val other = code.api.util.APIUtil.vendor.HikariDatasource.ds.getConnection()
      val cancelling = try {
        other.setAutoCommit(false)
        val change = other.prepareStatement("UPDATE mappedtransactionrequest SET mstatus = ? WHERE mtransactionrequestid = ?")
        change.setString(1, "REJECTED")
        change.setString(2, paymentId)
        change.executeUpdate() should equal(1)
        change.close()
        import scala.concurrent.ExecutionContext.Implicits.global
        val asked = scala.concurrent.Future(scala.concurrent.blocking(makeDeleteRequest(payment(paymentId).DELETE <@ (user1))))
        // Long enough for the cancellation to have read the payment, short of H2's lock timeout.
        Thread.sleep(600)
        other.commit()
        scala.concurrent.Await.result(asked, scala.concurrent.duration.Duration(60, "s"))
      } finally {
        other.rollback()
        other.close()
      }

      withClue(s"answered ${cancelling.code} ${cancelling.body}: the cancellation overwrote the status another request had just written: ") {
        statusOf(paymentId) should equal("RJCT")
        cancelling.code should equal(405)
      }
    }
  }

  Feature("a failed authorisation of a payment that another authorisation has booked") {

    Scenario("the payment stays booked", BerlinGroupV13PaymentCancellation) {
      val paymentId = receivedPayment()
      val started = makePostRequest((payment(paymentId) / "authorisations").POST <@ (user1), StartAuthorisationBody)
      started.code should equal(201)
      val authorisationId = (started.body \ "authorisationId").extractAs[String]

      val answered = withConnectorAnswering {
        case ("validateChallengeAnswerC4", args) =>
          // Another authorisation is answered correctly, and the payment booked, while this one is being checked.
          withClue("the payment must be stored: ") {
            code.transactionrequests.MappedTransactionRequest.setStatus(paymentId, "COMPLETED") should equal(true)
          }
          failedValidation(args)
      }(makePutRequest((payment(paymentId) / "authorisations" / authorisationId).PUT <@ (user1), CorrectAnswerBody))

      answered.code should equal(200)
      (answered.body \ "scaStatus").extractAs[String] should equal("failed")
      withClue("the payment was booked, yet it was reported rejected: ") {
        statusOf(paymentId) should equal("ACCP")
      }
    }
  }

  Feature("a failed cancellation authorisation leaves the payment as it was") {

    Scenario("a booked payment whose cancellation authorisation failed is still booked, and can be cancelled again", BerlinGroupV13PaymentCancellation) {
      val paymentId = bookedPayment()
      val authorisationId = cancellationAuthorisationOf(paymentId)

      val answered = withConnectorFailingChallenges(answerCancellation(paymentId, authorisationId))

      answered.code should equal(200)
      (answered.body \ "scaStatus").extractAs[String] should equal("failed")
      withClue("the money had moved and was not given back, yet the payment was reported as rejected: ") {
        statusOf(paymentId) should equal("ACCP")
      }
      makeDeleteRequest(payment(paymentId).DELETE <@ (user1)).code should equal(202)
    }
  }

  Feature("a payment whose cancellation is waiting for its authorisation") {

    Scenario("a bank that says the payment can be cancelled, but not whether to authorise it, gets an authorisation", BerlinGroupV13PaymentCancellation) {
      val paymentId = bookedPayment()
      val answered = withConnectorAnswering {
        case ("cancelPaymentV400", args) => scala.concurrent.Future.successful(
          (Full(com.openbankproject.commons.model.CancelPayment(canBeCancelled = true, startSca = None)), args(1)))
      }(makeDeleteRequest(payment(paymentId).DELETE <@ (user1)))

      withClue(s"body ${answered.body}: ") {
        answered.code should equal(202)
        storedStatusOf(paymentId) should equal("CANCELLATION_PENDING")
      }
    }

    Scenario("is reported with the Berlin Group status it had before, not with an OBP status", BerlinGroupV13PaymentCancellation) {
      val paymentId = bookedPayment()
      cancellationAuthorisationOf(paymentId)

      withClue("CANCELLATION_PENDING is not a Berlin Group transaction status: ") {
        statusOf(paymentId) should equal("ACCP")
        (makeGetRequest(payment(paymentId).GET <@ (user1)).body \ "transactionStatus").extractAs[String] should equal("ACCP")
      }
    }
  }

  Feature("a payment that did not go through is reported with a Berlin Group status") {

    Scenario("a rejected or failed payment is reported as RJCT", BerlinGroupV13PaymentCancellation) {
      List("REJECTED", "FAILED").foreach { stored =>
        val paymentId = bookedPayment()
        withClue("the payment must be stored: ") {
          code.transactionrequests.MappedTransactionRequest.setStatus(paymentId, stored) should equal(true)
        }
        withClue(s"a payment stored as $stored: ") {
          statusOf(paymentId) should equal("RJCT")
        }
      }
    }
  }
}

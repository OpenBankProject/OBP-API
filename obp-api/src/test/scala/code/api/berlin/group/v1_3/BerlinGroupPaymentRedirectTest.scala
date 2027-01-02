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
import code.api.berlin.group.v1_3.Http4sBGv13PIS.PaymentCaller
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{ErrorMessagesBG, InitiatePaymentResponseJson, StartPaymentAuthorisationJson}
import code.api.berlin.group.v1_3.model.TransactionStatus
import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages._
import code.model.TokenType
import code.bankconnectors.{BankAccountRoutingRow, DoobieBankAccountRoutingQueries}
import code.model.dataAccess.MappedBankAccount
import code.setup.{APIResponse, DefaultUsers}
import code.token.Tokens
import code.views.Views
import com.openbankproject.commons.model.enums.{AccountRoutingScheme, PaymentServiceTypes, TransactionRequestTypes}
import code.transactionrequests.{MappedTransactionRequest, TransactionRequestProvider, TransactionRequests}
import com.openbankproject.commons.model.{AmountOfMoney, SepaCreditTransfers, TransactionRequestCharge, TransactionRequestId, User, ViewId}
import net.liftweb.util.Helpers.randomString
import net.liftweb.util.TimeHelpers.TimeSpan
import org.json4s._
import org.scalatest.Tag

/**
 * Berlin Group's Redirect approach for a payment: the TPP initiates it with its own client-credentials
 * token, no PSU involved; the PSU signs in at the ASPSP's own SCA front end, which shows them the
 * payment and starts its authorisation as the PSU; the payment is executed once the PSU answers the
 * challenge, and the TPP reads the outcome with its own token again.
 *
 * Here `application1` (testConsumer acting as itself) is the TPP, testConsumer2 is declared as the
 * ASPSP's SCA front end, resourceUser1 is the PSU who pays and resourceUser2 a PSU who may not.
 */
class BerlinGroupPaymentRedirectTest extends BerlinGroupServerSetupV1_3 with DefaultUsers {

  object PaymentRedirect extends Tag("BerlinGroupPaymentRedirect")

  private val tppRedirectUri = "https://tpp.example.com/bg-payment-return"
  private val tppNokRedirectUri = "https://tpp.example.com/bg-payment-refused"

  private def declareFrontEnd(): Unit = {
    setPropsValues(
      "sca_front_end_consumer_ids" -> testConsumer2.consumerId,
      "psu_make_payment_sca_redirect_url" -> "https://portal.example.com/confirm-bg-payment?paymentId=PLACEHOLDER")
  }

  // The PSU signed in at the SCA front end: resourceUser1's own token, issued to the front end's consumer.
  private lazy val psuAtFrontEnd = tokenOf(testConsumer2, resourceUser1.id, consumer2)
  // Another PSU at the same front end. user2 is exactly that: resourceUser2 under testConsumer2.
  private def otherPsuAtFrontEnd = user2

  private def tokenOf(application: code.model.Consumer, userPrimaryKey: Long, oauthConsumer: Consumer) = {
    val token = Tokens.tokens.vend.createToken(
      TokenType.Access,
      Some(application.id),
      Some(userPrimaryKey),
      Some(randomString(40).toLowerCase),
      Some(randomString(40).toLowerCase),
      Some(tokenDuration),
      Some(TimeSpan(tokenDuration + System.currentTimeMillis())),
      Some(new java.util.Date(System.currentTimeMillis())),
      None
    ).openOrThrowException("test token creation failed")
    Some(oauthConsumer, Token(token.key, token.secret))
  }

  private def ibanAccounts = DoobieBankAccountRoutingQueries
    .findAllByScheme(AccountRoutingScheme.IBAN.toString)
    .filterNot(_.bankId.value == "DEFAULT_BANK_ID_NOT_SET")

  private def balanceOf(routing: BankAccountRoutingRow) = MappedBankAccount.find(
    routing.bankId.value, routing.accountId.value)
    .map(_.balance).openOrThrowException("Can not be empty here")

  private def mayPayFrom(account: BankAccountRoutingRow, psu: User): Unit =
    Views.views.vend.systemView(ViewId(SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID)).flatMap(view =>
      Views.views.vend.grantAccessToSystemView(account.bankId, account.accountId, view, psu))
      .openOrThrowException("could not grant the payment initiation view")

  private def payments = V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString
  private def payment(paymentId: String) = payments / paymentId

  /** The TPP initiates a 2001 EUR payment from the first IBAN account to the last, as itself. */
  private def initiateAsTpp(withRedirects: Boolean = true): (String, BankAccountRoutingRow, BankAccountRoutingRow, APIResponse) = {
    val from = ibanAccounts.head
    val to = ibanAccounts.last
    val body =
      s"""{
         | "debtorAccount": { "iban": "${from.accountRouting.address}" },
         | "instructedAmount": { "currency": "EUR", "amount": "2001" },
         | "creditorAccount": { "iban": "${to.accountRouting.address}" },
         | "creditorName": "70charname"
         |}""".stripMargin
    val response = makePostRequest(payments.POST <@ (application1), body,
      if (withRedirects) List("TPP-Redirect-URI" -> tppRedirectUri, "TPP-Nok-Redirect-URI" -> tppNokRedirectUri) else Nil)
    response.code should equal(201)
    (response.body.extractAs[InitiatePaymentResponseJson].paymentId, from, to, response)
  }

  private def startAuthorisation(paymentId: String, as: Option[(Consumer, Token)]) =
    makePostRequest((payment(paymentId) / "authorisations").POST <@ (as), "{}")

  private def tppMessage(response: APIResponse) = response.body.extractAs[ErrorMessagesBG].tppMessages.head.text

  /** A payment the caller may not address answers as one that does not exist, so ids cannot be probed. */
  private def expectUnknownPayment(response: APIResponse, paymentId: String): Unit = {
    response.code should equal(404)
    response.body.extractAs[ErrorMessagesBG].tppMessages.head.code should equal("RESOURCE_UNKNOWN")
    tppMessage(response) should equal(s"$InvalidTransactionRequestId Payment id: $paymentId.")
  }

  Feature("Berlin Group payment initiation by a TPP acting as itself") {

    Scenario("the payment is recorded as received and waits for the PSU", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      Given("nobody holds the payment initiation view on the payer's account")
      val (paymentId, from, to, response) = initiateAsTpp()
      val fromBefore = balanceOf(from)

      Then("the payment is received, not executed, and the PSU is sent to the SCA front end")
      val initiated = response.body.extractAs[InitiatePaymentResponseJson]
      initiated.transactionStatus should equal(TransactionStatus.RCVD.code)
      (response.body \ "_links" \ "scaRedirect" \ "href").extractAs[String] should equal(
        s"https://portal.example.com/confirm-bg-payment?paymentId=$paymentId")
      balanceOf(from) should equal(fromBefore)

      And("the TPP reads its status with the same token")
      val status = makeGetRequest((payment(paymentId) / "status").GET <@ (application1))
      status.code should equal(200)
      (status.body \ "transactionStatus").extractAs[String] should equal(TransactionStatus.RCVD.code)
    }

    Scenario("the TPP cannot authorise the payment itself", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val (paymentId, _, _, _) = initiateAsTpp()

      val response = startAuthorisation(paymentId, application1)

      response.code should equal(403)
      tppMessage(response) should startWith(PaymentNeedsPsuAuthorisation)
    }

    Scenario("a payment waiting for its PSU cannot be put in a signing basket, by the TPP or at the front end", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      setPropsValues("signing_basket_authorisation_enabled" -> "true")
      val (paymentId, from, _, _) = initiateAsTpp()
      mayPayFrom(from, resourceUser1)
      val basket = s"""{"paymentIds":["$paymentId"]}"""

      val byTpp = makePostRequest((V1_3_BG / "signing-baskets").POST <@ (application1), basket)
      byTpp.code should equal(403)
      tppMessage(byTpp) should startWith(PaymentNeedsPsuAuthorisation)

      val atFrontEnd = makePostRequest((V1_3_BG / "signing-baskets").POST <@ (psuAtFrontEnd), basket)
      atFrontEnd.code should equal(403)
      tppMessage(atFrontEnd) should startWith(PaymentNeedsPsuAuthorisation)
    }

    Scenario("a payment in another currency than the debtor account's is refused without naming the account's currency", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val from = ibanAccounts.head
      val to = ibanAccounts.last
      val accountCurrency = MappedBankAccount.find(
        from.bankId.value, from.accountId.value)
        .map(_.currency).openOrThrowException("Can not be empty here")
      val other = if (accountCurrency == "GBP") "EUR" else "GBP"
      val body =
        s"""{
           | "debtorAccount": { "iban": "${from.accountRouting.address}" },
           | "instructedAmount": { "currency": "$other", "amount": "12" },
           | "creditorAccount": { "iban": "${to.accountRouting.address}" },
           | "creditorName": "70charname"
           |}""".stripMargin

      val response = makePostRequest(payments.POST <@ (application1), body, List("TPP-Redirect-URI" -> tppRedirectUri))

      response.code should equal(400)
      tppMessage(response) should startWith(InvalidTransactionRequestCurrency)
      tppMessage(response) should not include (accountCurrency)
    }

    Scenario("a periodic payment cannot be initiated without a PSU", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val from = ibanAccounts.head
      val to = ibanAccounts.last
      val body =
        s"""{
           | "debtorAccount": { "iban": "${from.accountRouting.address}" },
           | "instructedAmount": { "currency": "EUR", "amount": "12" },
           | "creditorAccount": { "iban": "${to.accountRouting.address}" },
           | "creditorName": "70charname",
           | "startDate": "2030-03-01",
           | "executionRule": "preceding",
           | "frequency": "Monthly",
           | "dayOfExecution": "01"
           |}""".stripMargin
      val periodicPayments = V1_3_BG / PaymentServiceTypes.periodic_payments.toString.replace("_", "-") /
        TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString

      val response = makePostRequest(periodicPayments.POST <@ (application1), body,
        List("TPP-Redirect-URI" -> tppRedirectUri))

      response.code should equal(400)
      tppMessage(response) should startWith(PaymentServiceNeedsPsu)
    }
  }

  Feature("Berlin Group payment authorisation by the PSU at the ASPSP's SCA front end") {

    Scenario("the front end shows the PSU the payment and where to send them back", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val (paymentId, from, to, _) = initiateAsTpp()
      mayPayFrom(from, resourceUser1)

      val response = makeGetRequest(payment(paymentId).GET <@ (psuAtFrontEnd))

      response.code should equal(200)
      val shown = response.body.extractAs[SepaCreditTransfers]
      shown.instructedAmount.amount should equal("2001")
      shown.debtorAccount.iban should equal(from.accountRouting.address)
      shown.creditorAccount.iban should equal(to.accountRouting.address)
      (response.body \ "transactionStatus").extractAs[String] should equal(TransactionStatus.RCVD.code)
      (response.body \ "_links" \ "tppRedirect" \ "href").extractAs[String] should equal(tppRedirectUri)
      (response.body \ "_links" \ "tppNokRedirect" \ "href").extractAs[String] should equal(tppNokRedirectUri)

      And("the TPP itself does not get those links: they are its own")
      (makeGetRequest(payment(paymentId).GET <@ (application1)).body \ "_links") should equal(JNothing)
    }

    Scenario("the front end is not given a kept address that breaks the redirect URL rules", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val (paymentId, from, _, _) = initiateAsTpp(withRedirects = false)
      mayPayFrom(from, resourceUser1)
      Given("an address with a fragment, which the rules refuse, is kept for the payment")
      scala.concurrent.Await.result(
        code.transactionRequestAttribute.TransactionRequestAttributeX.transactionRequestAttributeProvider.vend
          .createOrUpdateTransactionRequestAttribute(from.bankId, TransactionRequestId(paymentId), None, "TPP-Redirect-URI",
            com.openbankproject.commons.model.enums.TransactionRequestAttributeType.STRING, "https://tpp.example.com/back#elsewhere"),
        scala.concurrent.duration.Duration(10, "seconds"))

      val response = makeGetRequest(payment(paymentId).GET <@ (psuAtFrontEnd))

      response.code should equal(200)
      (response.body \ "_links") should equal(JNothing)
    }

    Scenario("the front end gets the payment's status even when the TPP gave no address to send the PSU back", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val (paymentId, from, _, _) = initiateAsTpp(withRedirects = false)
      mayPayFrom(from, resourceUser1)

      val response = makeGetRequest(payment(paymentId).GET <@ (psuAtFrontEnd))

      response.code should equal(200)
      (response.body \ "transactionStatus").extractAs[String] should equal(TransactionStatus.RCVD.code)
      (response.body \ "_links") should equal(JNothing)
    }

    Scenario("the PSU authorises the payment and it is executed", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val (paymentId, from, to, _) = initiateAsTpp()
      mayPayFrom(from, resourceUser1)
      val fromBefore = balanceOf(from)
      val toBefore = balanceOf(to)

      When("the PSU starts the authorisation at the front end")
      val started = startAuthorisation(paymentId, psuAtFrontEnd)
      started.code should equal(201)
      val authorisationId = started.body.extractAs[StartPaymentAuthorisationJson].authorisationId

      And("answers the challenge")
      val answered = makePutRequest((payment(paymentId) / "authorisations" / authorisationId).PUT <@ (psuAtFrontEnd),
        """{"scaAuthenticationData":"123"}""")
      answered.code should equal(200)
      (answered.body \ "scaStatus").extractAs[String] should equal("finalised")

      Then("the money moved")
      balanceOf(from) should equal(fromBefore - BigDecimal("2001"))
      balanceOf(to) should equal(toBefore + BigDecimal("2001"))

      And("the TPP reads the outcome with its own token")
      val status = makeGetRequest((payment(paymentId) / "status").GET <@ (application1))
      status.code should equal(200)
      (status.body \ "transactionStatus").extractAs[String] should equal(TransactionStatus.ACCP.code)
    }

    Scenario("a PSU who may not pay from the account is refused, and does not claim the payment", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val (paymentId, from, _, _) = initiateAsTpp()
      mayPayFrom(from, resourceUser1)

      val refused = startAuthorisation(paymentId, otherPsuAtFrontEnd)
      expectUnknownPayment(refused, paymentId)

      And("the PSU who may pay can still authorise it")
      startAuthorisation(paymentId, psuAtFrontEnd).code should equal(201)
    }

    Scenario("once a PSU has started the authorisation, no other PSU can address the payment", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val (paymentId, from, _, _) = initiateAsTpp()
      mayPayFrom(from, resourceUser1)
      mayPayFrom(from, resourceUser2)
      startAuthorisation(paymentId, psuAtFrontEnd).code should equal(201)

      List(
        makeGetRequest(payment(paymentId).GET <@ (otherPsuAtFrontEnd)),
        startAuthorisation(paymentId, otherPsuAtFrontEnd)
      ).foreach { response =>
        expectUnknownPayment(response, paymentId)
      }
    }

    Scenario("a payment over the PSU's payment limit is refused before a code is sent, and again before it is executed", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val (paymentId, from, _, _) = initiateAsTpp()
      mayPayFrom(from, resourceUser1)
      val fromBefore = balanceOf(from)

      Given("the PSU may pay at most 2000, and the payment is 2001")
      setPropsValues("transactionRequests_payment_limit" -> "2000")
      val refused = startAuthorisation(paymentId, psuAtFrontEnd)
      refused.code should equal(400)
      tppMessage(refused) should include("over the payment limit")

      When("the limit is raised, the authorisation starts, and the limit is lowered again before the code is answered")
      setPropsValues("transactionRequests_payment_limit" -> "100000")
      val started = startAuthorisation(paymentId, psuAtFrontEnd)
      started.code should equal(201)
      val authorisationId = started.body.extractAs[StartPaymentAuthorisationJson].authorisationId
      setPropsValues("transactionRequests_payment_limit" -> "2000")
      val answered = makePutRequest((payment(paymentId) / "authorisations" / authorisationId).PUT <@ (psuAtFrontEnd),
        """{"scaAuthenticationData":"123"}""")

      Then("nothing is executed")
      answered.code should equal(400)
      tppMessage(answered) should include("over the payment limit")
      balanceOf(from) should equal(fromBefore)
      val status = makeGetRequest((payment(paymentId) / "status").GET <@ (application1))
      (status.body \ "transactionStatus").extractAs[String] should equal(TransactionStatus.RCVD.code)
    }

    Scenario("a PSU at the front end who may not pay from the account can neither read nor cancel the payment", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val (paymentId, from, _, _) = initiateAsTpp()
      mayPayFrom(from, resourceUser1)

      List(
        makeGetRequest(payment(paymentId).GET <@ (otherPsuAtFrontEnd)),
        makeGetRequest((payment(paymentId) / "status").GET <@ (otherPsuAtFrontEnd)),
        makeGetRequest((payment(paymentId) / "authorisations").GET <@ (otherPsuAtFrontEnd)),
        makeDeleteRequest(payment(paymentId) <@ (otherPsuAtFrontEnd))
      ).foreach { response =>
        expectUnknownPayment(response, paymentId)
      }

      And("the payment still waits for its PSU")
      val status = makeGetRequest((payment(paymentId) / "status").GET <@ (application1))
      (status.body \ "transactionStatus").extractAs[String] should equal(TransactionStatus.RCVD.code)
    }

    Scenario("a payment is bound to one PSU only, even when a second one passed the check at the same time", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val (paymentId, _, _, _) = initiateAsTpp()
      def stored = TransactionRequests.transactionRequestProvider.vend.getTransactionRequest(TransactionRequestId(paymentId))
        .openOrThrowException("the initiated payment is stored")
      val noCharge = TransactionRequestCharge("Total charges for completed transaction", AmountOfMoney("EUR", "0"))

      Http4sBGv13PIS.bindPsu(stored, resourceUser1, noCharge) should be(true)
      Http4sBGv13PIS.bindPsu(stored, resourceUser2, noCharge) should be(false)
      Http4sBGv13PIS.bindPsu(stored, resourceUser1, noCharge) should be(true)
      stored.on_behalf_of_user_id should equal(Some(resourceUser1.userId))
    }

    Scenario("a consumer that is not declared as the SCA front end gets nothing, PSU or not", BerlinGroupV1_3, PaymentRedirect) {
      setPropsValues("sca_front_end_consumer_ids" -> "")
      val (paymentId, from, _, _) = initiateAsTpp()
      mayPayFrom(from, resourceUser1)

      List(
        makeGetRequest(payment(paymentId).GET <@ (psuAtFrontEnd)),
        startAuthorisation(paymentId, psuAtFrontEnd),
        makeGetRequest((payment(paymentId) / "status").GET <@ (user3))
      ).foreach { response =>
        expectUnknownPayment(response, paymentId)
      }
    }

    Scenario("a PSU who initiates a payment directly is unaffected", BerlinGroupV1_3, PaymentRedirect) {
      declareFrontEnd()
      val from = ibanAccounts.head
      val to = ibanAccounts.last
      mayPayFrom(from, resourceUser1)
      val body =
        s"""{
           | "debtorAccount": { "iban": "${from.accountRouting.address}" },
           | "instructedAmount": { "currency": "EUR", "amount": "12" },
           | "creditorAccount": { "iban": "${to.accountRouting.address}" },
           | "creditorName": "70charname"
           |}""".stripMargin
      val response = makePostRequest(payments.POST <@ (user1), body)
      response.code should equal(201)
      response.body.extractAs[InitiatePaymentResponseJson].transactionStatus should equal(TransactionStatus.ACCP.code)

      And("the front end cannot address it: it was not created for a PSU to authorise there")
      val paymentId = response.body.extractAs[InitiatePaymentResponseJson].paymentId
      expectUnknownPayment(makeGetRequest(payment(paymentId).GET <@ (psuAtFrontEnd)), paymentId)
    }
  }

  /** `original`, except that `methodName` gives `failure` once it has been called `callsBefore` times. */
  private def failingOn[T <: AnyRef](provider: Class[T], original: T, methodName: String, callsBefore: Int = 0,
                                     failure: () => AnyRef = () => net.liftweb.common.Failure("the database is away")): T = {
    val remaining = new java.util.concurrent.atomic.AtomicInteger(callsBefore)
    java.lang.reflect.Proxy.newProxyInstance(provider.getClassLoader, Array[Class[_]](provider),
      (_: Any, method: java.lang.reflect.Method, args: Array[AnyRef]) =>
        if (method.getName == methodName && remaining.getAndDecrement() <= 0) failure()
        else try method.invoke(original, (if (args == null) Array.empty[AnyRef] else args): _*)
        catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
    ).asInstanceOf[T]
  }

  Feature("A payment whose stored record cannot be read") {

    // Each request first reads the record to check that the caller may address the payment, then reads it
    // again to find out whether a PSU has to authorise it. This provider lets `reads` reads through and
    // then fails, so the second question is the one that gets no answer.
    def whenRecordFailsAfter[T](reads: Int, failure: () => AnyRef)(body: => T): T = {
      val original = TransactionRequests.transactionRequestProvider.vend
      val failing = failingOn(classOf[TransactionRequestProvider], original, "getMappedTransactionRequest", reads, failure)
      TransactionRequests.transactionRequestProvider.default.set(failing)
      try body finally TransactionRequests.transactionRequestProvider.default.set(original)
    }

    val failures: List[(String, () => AnyRef)] = List(
      "returns a Failure" -> (() => net.liftweb.common.Failure("the database is away")),
      "throws" -> (() => throw new RuntimeException("the database is away")))

    def expectUnreadable(response: APIResponse): Unit = {
      response.code should equal(500)
      tppMessage(response) should startWith(InvalidConnectorResponse)
      tppMessage(response) should not include "the database is away"
    }

    failures.foreach { case (how, failure) =>
      Scenario(s"the TPP is not told whether the payer has the funds, when the read $how", BerlinGroupV1_3, PaymentRedirect) {
        declareFrontEnd()
        val (paymentId, _, _, _) = initiateAsTpp()
        val response = whenRecordFailsAfter(1, failure)(makeGetRequest((payment(paymentId) / "status").GET <@ (application1)))
        expectUnreadable(response)
        (response.body \ "fundsAvailable") should equal(JNothing)
      }

      Scenario(s"the authorisation is not started, when the read $how", BerlinGroupV1_3, PaymentRedirect) {
        declareFrontEnd()
        val (paymentId, from, _, _) = initiateAsTpp()
        mayPayFrom(from, resourceUser1)
        expectUnreadable(whenRecordFailsAfter(1, failure)(startAuthorisation(paymentId, psuAtFrontEnd)))

        val authorisations = makeGetRequest((payment(paymentId) / "authorisations").GET <@ (psuAtFrontEnd))
        authorisations.code should equal(200)
        (authorisations.body \ "authorisationIds").extract[List[String]] should equal(Nil)
      }

      Scenario(s"the payment is not executed, when the read $how", BerlinGroupV1_3, PaymentRedirect) {
        declareFrontEnd()
        val (paymentId, from, _, _) = initiateAsTpp()
        mayPayFrom(from, resourceUser1)
        val fromBefore = balanceOf(from)
        val authorisationId = startAuthorisation(paymentId, psuAtFrontEnd).body.extractAs[StartPaymentAuthorisationJson].authorisationId
        expectUnreadable(whenRecordFailsAfter(1, failure)(makePutRequest(
          (payment(paymentId) / "authorisations" / authorisationId).PUT <@ (psuAtFrontEnd), """{"scaAuthenticationData":"123"}""")))
        balanceOf(from) should equal(fromBefore)
      }

      Scenario(s"the payment does not join a signing basket, when the read $how", BerlinGroupV1_3, PaymentRedirect) {
        declareFrontEnd()
        setPropsValues("signing_basket_authorisation_enabled" -> "true")
        val (paymentId, _, _, _) = initiateAsTpp()
        expectUnreadable(whenRecordFailsAfter(1, failure)(
          makePostRequest((V1_3_BG / "signing-baskets").POST <@ (application1), s"""{"paymentIds":["$paymentId"]}""")))
      }

      Scenario(s"the front end is not shown the payment, when the read $how", BerlinGroupV1_3, PaymentRedirect) {
        declareFrontEnd()
        val (paymentId, from, _, _) = initiateAsTpp()
        mayPayFrom(from, resourceUser1)
        expectUnreadable(whenRecordFailsAfter(1, failure)(makeGetRequest(payment(paymentId).GET <@ (psuAtFrontEnd))))
      }
    }
  }

  Feature("Http4sBGv13PIS.mayAddressPayment") {
    val tpp = Some("initiating-consumer")
    val frontEnd = Some("front-end-consumer")
    val tppUser = "tpp-own-user"
    val psu = "psu"
    val otherPsu = "other-psu"

    Scenario("the TPP that initiated it", PaymentRedirect) {
      Http4sBGv13PIS.mayAddressPayment(tpp, Set(tppUser), waitingForPsu = true, None, PaymentCaller(Set(tppUser), tpp, None, isScaFrontEnd = false), paymentRecordFound = true) should be(true)
    }
    Scenario("a second TPP", PaymentRedirect) {
      Http4sBGv13PIS.mayAddressPayment(tpp, Set(tppUser), waitingForPsu = true, None, PaymentCaller(Set(tppUser), Some("second"), None, isScaFrontEnd = false), paymentRecordFound = true) should be(false)
    }
    Scenario("the PSU at the declared front end, before and after binding", PaymentRedirect) {
      Http4sBGv13PIS.mayAddressPayment(tpp, Set(tppUser), waitingForPsu = true, None, PaymentCaller(Set(psu), frontEnd, Some(psu), isScaFrontEnd = true), paymentRecordFound = true) should be(true)
      Http4sBGv13PIS.mayAddressPayment(tpp, Set(tppUser, psu), waitingForPsu = true, Some(psu), PaymentCaller(Set(psu), frontEnd, Some(psu), isScaFrontEnd = true), paymentRecordFound = true) should be(true)
    }
    Scenario("another PSU at the front end once the payment is bound", PaymentRedirect) {
      Http4sBGv13PIS.mayAddressPayment(tpp, Set(tppUser, psu), waitingForPsu = true, Some(psu), PaymentCaller(Set(otherPsu), frontEnd, Some(otherPsu), isScaFrontEnd = true), paymentRecordFound = true) should be(false)
    }
    Scenario("the front end without a PSU, or for a payment a PSU initiated", PaymentRedirect) {
      Http4sBGv13PIS.mayAddressPayment(tpp, Set(tppUser), waitingForPsu = true, None, PaymentCaller(Set("front-end-own-user"), frontEnd, None, isScaFrontEnd = true), paymentRecordFound = true) should be(false)
      Http4sBGv13PIS.mayAddressPayment(tpp, Set(psu), waitingForPsu = false, None, PaymentCaller(Set(otherPsu), frontEnd, Some(otherPsu), isScaFrontEnd = true), paymentRecordFound = true) should be(false)
    }
    Scenario("an undeclared consumer with a PSU", PaymentRedirect) {
      Http4sBGv13PIS.mayAddressPayment(tpp, Set(tppUser), waitingForPsu = true, None, PaymentCaller(Set(psu), Some("second"), Some(psu), isScaFrontEnd = false), paymentRecordFound = true) should be(false)
    }
    Scenario("any TPP, when the payment's stored record cannot be read", PaymentRedirect) {
      // Which TPP initiated the payment is unknown, so no TPP can be told apart from the initiating one.
      Http4sBGv13PIS.mayAddressPayment(None, Set(tppUser), waitingForPsu = false, None, PaymentCaller(Set(tppUser), tpp, None, isScaFrontEnd = false), paymentRecordFound = false) should be(false)
      Http4sBGv13PIS.mayAddressPayment(None, Set(tppUser), waitingForPsu = false, None, PaymentCaller(Set(tppUser), Some("second"), None, isScaFrontEnd = false), paymentRecordFound = false) should be(false)
    }
    Scenario("a TPP acting for the same person, for a payment stored before the initiating consumer was recorded", PaymentRedirect) {
      Http4sBGv13PIS.mayAddressPayment(None, Set(psu), waitingForPsu = false, None, PaymentCaller(Set(psu), Some("second"), None, isScaFrontEnd = false), paymentRecordFound = true) should be(true)
    }
  }

  Feature("Http4sBGv13PIS.initiationOf") {
    Scenario("says whether the payment's stored record could be read", PaymentRedirect) {
      val stored = MappedTransactionRequest.insert(MappedTransactionRequest.empty.copy(
        transactionRequestId = code.api.util.APIUtil.generateUUID(),
        transactionType = "SEPA_CREDIT_TRANSFERS",
        status = "INITIATED"))
        .toTransactionRequest.get
      Http4sBGv13PIS.initiationOf(stored).paymentRecordFound should be(true)
      // A payment with no row of its own, as under a connector that keeps payments elsewhere, records no
      // initiating consumer: the person check alone applies, rather than every TPP being refused.
      val unknown = stored.copy(id = TransactionRequestId("unknown-" + randomString(8)))
      Http4sBGv13PIS.initiationOf(unknown).paymentRecordFound should be(true)
      Http4sBGv13PIS.initiationOf(unknown).consumerId should be(None)
    }

    Scenario("says the record could not be read when the lookup of its consumer or its user fails", PaymentRedirect) {
      val stored = MappedTransactionRequest.insert(MappedTransactionRequest.empty.copy(
        transactionRequestId = code.api.util.APIUtil.generateUUID(),
        transactionType = "SEPA_CREDIT_TRANSFERS",
        status = "RCVD",
        consumerId = testConsumer.consumerId))
        .toTransactionRequest.get.copy(user_id = Some(resourceUser1.userId))
      Http4sBGv13PIS.initiationOf(stored).paymentRecordFound should be(true)

      val consumers = code.consumer.Consumers.consumers
      val realConsumers = consumers.vend
      consumers.default.set(failingOn[code.consumer.ConsumersProvider](classOf[code.consumer.ConsumersProvider], realConsumers, "getConsumerByConsumerId"))
      try Http4sBGv13PIS.initiationOf(stored).paymentRecordFound should be(false)
      finally consumers.default.set(realConsumers)

      val users = code.users.Users.users
      val realUsers = users.vend
      users.default.set(failingOn[code.users.Users](classOf[code.users.Users], realUsers, "getUserByUserId"))
      try Http4sBGv13PIS.initiationOf(stored).paymentRecordFound should be(false)
      finally users.default.set(realUsers)
    }
  }
}

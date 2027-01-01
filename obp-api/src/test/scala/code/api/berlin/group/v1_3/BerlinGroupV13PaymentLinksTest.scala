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
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{AuthorisationJsonV13, InitiatePaymentResponseJson}
import code.api.util.APIUtil.OAuth._
import code.bankconnectors.DoobieBankAccountRoutingQueries
import code.setup.{APIResponse, DefaultUsers}
import code.views.Views
import com.openbankproject.commons.model.{BankAccountRoutingTrait, ViewId}
import com.openbankproject.commons.model.enums.{AccountRoutingScheme, PaymentServiceTypes, TransactionRequestTypes}
import org.json4s.{jvalue2extractable, jvalue2monadic, JValue}
import org.scalatest.Tag

/**
 * The shapes of the payment responses a TPP follows from one step to the next: the links it is given, the
 * list of a payment's authorisations, and the payment itself.
 */
class BerlinGroupV13PaymentLinksTest extends BerlinGroupServerSetupV1_3 with DefaultUsers {

  object BerlinGroupV13PaymentLinks extends Tag("BerlinGroupV13PaymentLinks")

  private val sepa = TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString
  private val payments = PaymentServiceTypes.payments.toString
  private val Prefix = "/v1.3/payments/sepa-credit-transfers"

  private def ibanAccounts = DoobieBankAccountRoutingQueries
    .findAllByScheme(AccountRoutingScheme.IBAN.toString)
    .filterNot(_.bankId.value == "DEFAULT_BANK_ID_NOT_SET")

  private def mayPayFrom(account: BankAccountRoutingTrait): Unit =
    Views.views.vend.systemView(ViewId(SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID))
      .flatMap(view => Views.views.vend.grantAccessToSystemView(account.bankId, account.accountId, view, resourceUser1))
      .openOrThrowException("could not grant the payment initiation view")

  private def payment(paymentId: String) = V1_3_BG / payments / sepa / paymentId

  /** Initiates a payment of `amount` euros. */
  private def lodgePayment(amount: String, paymentService: String = payments, moreFields: String = ""): APIResponse = {
    val from = ibanAccounts.head
    mayPayFrom(from)
    val lodged = makePostRequest((V1_3_BG / paymentService / sepa).POST <@ (user1),
      s"""{
         | "debtorAccount": { "iban": "${from.accountRouting.address}" },
         | "instructedAmount": { "currency": "EUR", "amount": "$amount" },
         | "creditorAccount": { "iban": "${ibanAccounts.last.accountRouting.address}" },
         | "creditorName": "70charname"$moreFields
         |}""".stripMargin)
    lodged.code should equal(201)
    lodged
  }

  /** Initiates a payment of `amount` euros; returns its id. */
  private def paymentOf(amount: String): String = lodgePayment(amount).body.extractAs[InitiatePaymentResponseJson].paymentId

  /** A payment that waits for the PSU's authorisation (RCVD). */
  private def receivedPayment(): String = paymentOf("2001")

  /** A payment that is booked (ACCP), whose cancellation needs an authorisation. */
  private def bookedPayment(): String = paymentOf("123")

  private def startAuthorisation(paymentId: String): APIResponse = {
    val started = makePostRequest((payment(paymentId) / "authorisations").POST <@ (user1), """{"scaAuthenticationData":""}""")
    started.code should equal(201)
    started
  }

  private def hrefOf(link: JValue): String = (link \ "href").extractAs[String]

  Feature("the links of an initiated payment") {

    Scenario("the status link is where the payment's status is read", BerlinGroupV13PaymentLinks) {
      val lodged = lodgePayment("2001")
      val paymentId = (lodged.body \ "paymentId").extractAs[String]

      hrefOf(lodged.body \ "_links" \ "self") should equal(s"$Prefix/$paymentId")
      hrefOf(lodged.body \ "_links" \ "status") should equal(s"$Prefix/$paymentId/status")
    }

    Scenario("there is no scaStatus link while no authorisation has been started", BerlinGroupV13PaymentLinks) {
      lodgePayment("2001").body \ "_links" \ "scaStatus" should equal(org.json4s.JNothing)
    }

    Scenario("the links name the payment service and the product the TPP has used", BerlinGroupV13PaymentLinks) {
      val lodged = lodgePayment("2001", "periodic-payments", """, "startDate": "2030-01-01", "frequency": "Monthly"""")
      val paymentId = (lodged.body \ "paymentId").extractAs[String]

      hrefOf(lodged.body \ "_links" \ "self") should equal(s"/v1.3/periodic-payments/sepa-credit-transfers/$paymentId")
      hrefOf(lodged.body \ "_links" \ "status") should equal(s"/v1.3/periodic-payments/sepa-credit-transfers/$paymentId/status")
    }
  }

  Feature("the links of a payment's authorisation") {

    Scenario("starting an authorisation links to its SCA status under the payment", BerlinGroupV13PaymentLinks) {
      val paymentId = receivedPayment()
      val started = startAuthorisation(paymentId)
      val authorisationId = (started.body \ "authorisationId").extractAs[String]

      hrefOf(started.body \ "_links" \ "scaStatus") should equal(s"$Prefix/$paymentId/authorisations/$authorisationId")
    }

    Scenario("answering an authorisation links to its SCA status under the payment", BerlinGroupV13PaymentLinks) {
      val paymentId = receivedPayment()
      val authorisationId = (startAuthorisation(paymentId).body \ "authorisationId").extractAs[String]

      val answered = makePutRequest((payment(paymentId) / "authorisations" / authorisationId).PUT <@ (user1),
        """{"scaAuthenticationData":"123"}""")

      answered.code should equal(200)
      hrefOf(answered.body \ "_links" \ "scaStatus") should equal(s"$Prefix/$paymentId/authorisations/$authorisationId")
    }

    Scenario("cancelling a payment that needs an authorisation links to where that authorisation is started", BerlinGroupV13PaymentLinks) {
      val paymentId = bookedPayment()

      val cancelled = makeDeleteRequest(payment(paymentId).DELETE <@ (user1))

      cancelled.code should equal(202)
      hrefOf(cancelled.body \ "_links" \ "startAuthorisation") should equal(s"$Prefix/$paymentId/cancellation-authorisations")
    }
  }

  Feature("the links of a payment addressed as another payment service than payments") {

    Scenario("they stay under that payment service", BerlinGroupV13PaymentLinks) {
      val periodic = "/v1.3/periodic-payments/sepa-credit-transfers"
      def periodicPayment(paymentId: String) = V1_3_BG / "periodic-payments" / sepa / paymentId
      def started(paymentId: String, kind: String) = {
        val response = makePostRequest((periodicPayment(paymentId) / kind).POST <@ (user1), """{"scaAuthenticationData":""}""")
        withClue(s"$kind, body ${response.body}: ")(response.code should equal(201))
        ((response.body \ "authorisationId").extractAs[String], hrefOf(response.body \ "_links" \ "scaStatus"))
      }

      val received = receivedPayment()
      val (authorisationId, href) = started(received, "authorisations")
      href should equal(s"$periodic/$received/authorisations/$authorisationId")

      val booked = bookedPayment()
      val cancelled = makeDeleteRequest(periodicPayment(booked).DELETE <@ (user1))
      cancelled.code should equal(202)
      hrefOf(cancelled.body \ "_links" \ "startAuthorisation") should equal(s"$periodic/$booked/cancellation-authorisations")
      val (cancellationId, cancellationHref) = started(booked, "cancellation-authorisations")
      cancellationHref should equal(s"$periodic/$booked/cancellation-authorisations/$cancellationId")
    }
  }

  Feature("reading a payment") {

    Scenario("the list of its authorisations holds their ids", BerlinGroupV13PaymentLinks) {
      val paymentId = receivedPayment()
      val first = (startAuthorisation(paymentId).body \ "authorisationId").extractAs[String]
      val second = (startAuthorisation(paymentId).body \ "authorisationId").extractAs[String]

      val listed = makeGetRequest((payment(paymentId) / "authorisations").GET <@ (user1))

      listed.code should equal(200)
      listed.body.extractAs[AuthorisationJsonV13].authorisationIds should contain theSameElementsAs List(first, second)
    }

    Scenario("the payment carries its transaction status", BerlinGroupV13PaymentLinks) {
      val paymentId = receivedPayment()

      val read = makeGetRequest(payment(paymentId).GET <@ (user1))

      read.code should equal(200)
      (read.body \ "transactionStatus").extractAs[String] should equal("RCVD")
      (read.body \ "instructedAmount" \ "amount").extractAs[String] should equal("2001")
    }
  }
}

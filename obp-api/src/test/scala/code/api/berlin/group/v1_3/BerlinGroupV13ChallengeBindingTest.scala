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
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{InitiatePaymentResponseJson, StartConsentAuthorisationJson, StartPaymentAuthorisationJson}
import code.api.util.APIUtil
import code.api.util.APIUtil.OAuth._
import code.api.util.DoobieUtil
import code.bankconnectors.{BankAccountRoutingRow, DoobieBankAccountRoutingQueries}
import code.model.dataAccess.MappedBankAccount
import code.setup.APIResponse
import code.transactionChallenge.{Challenges, MappedExpectedChallengeAnswer}
import code.views.Views
import com.openbankproject.commons.model.ViewId
import com.openbankproject.commons.model.enums.{AccountRoutingScheme, PaymentServiceTypes, TransactionRequestTypes}
import org.json4s.{jvalue2extractable, jvalue2monadic}
import org.scalatest.Tag

import java.util.Date
import scala.concurrent.Await
import scala.concurrent.duration._
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic

/**
 * A strong-customer-authentication challenge belongs to the one resource it was raised for.
 *
 * The connector's validateChallengeAnswerC4 matches on challengeId and the addressed user only and
 * ignores the payment or consent it is handed, so the endpoints have to check the binding
 * themselves. The consent authorisation PUT does (Challenge.consentId must equal the path's
 * consentId); the payment authorisation PUTs do not, which lets a challenge raised for one payment
 * -- or for a consent -- authorise a different payment of the same user.
 */
class BerlinGroupV13ChallengeBindingTest extends BerlinGroupConsentFixtures {

  object BerlinGroupV13ChallengeBinding extends Tag("BerlinGroupV13ChallengeBinding")

  private val sepa = TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString
  private val payments = PaymentServiceTypes.payments.toString
  private val CancellationAuthorisations = "cancellation-authorisations"
  /** Starts an authorisation: no SCA data yet. */
  private val StartAuthorisationBody = """{"scaAuthenticationData":""}"""
  /** Answers a challenge with the passcode the DUMMY SCA method issues. */
  private val DummyAnswerBody = """{"scaAuthenticationData":"123"}"""
  private val ChallengeLookup = "challenge lookup"

  private def ibanAccounts = DoobieBankAccountRoutingQueries
    .findAllByScheme(AccountRoutingScheme.IBAN.toString)
    .filterNot(_.bankId.value == "DEFAULT_BANK_ID_NOT_SET")

  private def balanceOf(routing: BankAccountRoutingRow) = MappedBankAccount.find(
    routing.bankId.value, routing.accountId.value)
    .map(_.balance).openOrThrowException("account must exist")

  /** One payment over the challenge threshold, lodged by user1, left waiting for SCA. */
  private def lodgePayment(): String = {
    val ibanFrom = ibanAccounts.head
    val ibanTo = ibanAccounts.last
    Views.views.vend.systemView(ViewId(SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID))
      .flatMap(view => Views.views.vend.grantAccessToSystemView(ibanFrom.bankId, ibanFrom.accountId, view, resourceUser1))
    val body =
      s"""{
         | "debtorAccount": { "iban": "${ibanFrom.accountRouting.address}" },
         | "instructedAmount": { "currency": "EUR", "amount": "2001" },
         | "creditorAccount": { "iban": "${ibanTo.accountRouting.address}" },
         | "creditorName": "70charname"
         |}""".stripMargin
    val response = makePostRequest((V1_3_BG / payments / sepa).POST <@ (user1), body)
    response.code should equal(201)
    response.body.extractAs[InitiatePaymentResponseJson].paymentId
  }

  private def startPaymentAuthorisation(paymentId: String): String = {
    val response = makePostRequest((V1_3_BG / payments / sepa / paymentId / "authorisations").POST <@ (user1),
      StartAuthorisationBody)
    response.code should equal(201)
    response.body.extractAs[StartPaymentAuthorisationJson].authorisationId
  }

  private def startConsentAuthorisation(consentId: String): APIResponse =
    makePostRequest((V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1),
      StartAuthorisationBody)

  private def paymentStatusOf(paymentId: String): String = {
    val response = makeGetRequest((V1_3_BG / payments / sepa / paymentId / "status").GET <@ (user1))
    response.code should equal(200)
    (response.body \ "transactionStatus").extractAs[String]
  }

  Feature("a challenge only answers for the resource it was raised for") {

    Scenario("a challenge raised for one payment cannot authorise another payment", BerlinGroupV13ChallengeBinding) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      Given("two payments of one PSU, each waiting for SCA, and a challenge raised only for the second")
      val paymentA = lodgePayment()
      val paymentB = lodgePayment()
      val authorisationOfB = startPaymentAuthorisation(paymentB)
      val debited = ibanAccounts.head
      val balanceBefore = balanceOf(debited)

      When("the first payment is authorised with the second payment's authorisation id")
      val response = makePutRequest(
        (V1_3_BG / payments / sepa / paymentA / "authorisations" / authorisationOfB).PUT <@ (user1),
        DummyAnswerBody)

      Then("the request is refused")
      response.code should (be >= 400 and be < 500)

      And("neither payment moved any money")
      balanceOf(debited) should equal(balanceBefore)
      paymentStatusOf(paymentA) should equal("RCVD")
    }

    Scenario("a challenge raised for a consent cannot authorise a payment", BerlinGroupV13ChallengeBinding) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      Given("a payment waiting for SCA and a challenge raised on one of the PSU's consents")
      val payment = lodgePayment()
      val consentId = createUnclaimedBerlinGroupConsent().consentId
      val consentAuthorisation = startConsentAuthorisation(consentId)
      consentAuthorisation.code should equal(201)
      val authorisationOfConsent = consentAuthorisation.body.extractAs[StartConsentAuthorisationJson].authorisationId
      val debited = ibanAccounts.head
      val balanceBefore = balanceOf(debited)

      When("the payment is authorised with the consent's authorisation id")
      val response = makePutRequest(
        (V1_3_BG / payments / sepa / payment / "authorisations" / authorisationOfConsent).PUT <@ (user1),
        DummyAnswerBody)

      Then("the request is refused and no money moved")
      response.code should (be >= 400 and be < 500)
      balanceOf(debited) should equal(balanceBefore)
      paymentStatusOf(payment) should equal("RCVD")
    }

    Scenario("the SCA status of one payment's authorisation is not readable through another payment", BerlinGroupV13ChallengeBinding) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val paymentA = lodgePayment()
      val paymentB = lodgePayment()
      val authorisationOfB = startPaymentAuthorisation(paymentB)

      val response = makeGetRequest((V1_3_BG / payments / sepa / paymentA / "authorisations" / authorisationOfB).GET <@ (user1))

      response.code should (be >= 400 and be < 500)
    }

    Scenario("the SCA status of one consent's authorisation is not readable through another consent", BerlinGroupV13ChallengeBinding) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val consentA = createUnclaimedBerlinGroupConsent().consentId
      val consentB = createUnclaimedBerlinGroupConsent().consentId
      val authorisationOfB = startConsentAuthorisation(consentB).body.extractAs[StartConsentAuthorisationJson].authorisationId

      val response = makeGetRequest((V1_3_BG / "consents" / consentA / "authorisations" / authorisationOfB).GET <@ (user1))

      response.code should (be >= 400 and be < 500)
    }

    Scenario("a consent cannot be given an unbounded number of challenges", BerlinGroupV13ChallengeBinding) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val consentId = createUnclaimedBerlinGroupConsent().consentId

      val codes = (1 to 25).map(_ => startConsentAuthorisation(consentId).code)

      withClue(s"every start was accepted: ${codes.groupBy(identity).map { case (c, l) => c -> l.size }}; ") {
        codes.count(_ == 201) should be <= 10
      }
      Challenges.ChallengeProvider.vend.getChallengesByConsentId(consentId)
        .openOrThrowException(ChallengeLookup).size should be <= 10
    }

    Scenario("authorisations started at the same moment do not go past the cap", BerlinGroupV13ChallengeBinding) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val consentId = createUnclaimedBerlinGroupConsent().consentId
      val payment = lodgePayment()

      val consentStarts = (1 to 40).map(_ => makePostRequestAsync(
        (V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1), StartAuthorisationBody))
      val paymentStarts = (1 to 40).map(_ => makePostRequestAsync(
        (V1_3_BG / payments / sepa / payment / "authorisations").POST <@ (user1), StartAuthorisationBody))
      (consentStarts ++ paymentStarts).foreach(Await.result(_, 2.minutes))

      withClue("concurrent starts each read fewer than 10 open authorisations and all went ahead: ") {
        Challenges.ChallengeProvider.vend.getChallengesByConsentId(consentId)
          .openOrThrowException(ChallengeLookup).size should be <= 10
        Challenges.ChallengeProvider.vend.getChallengesByTransactionRequestId(payment)
          .openOrThrowException(ChallengeLookup).size should be <= 10
      }
    }
  }

  Feature("authorising a payment and authorising its cancellation are different things") {

    Scenario("the code a PSU was sent to authorise a payment does not cancel it", BerlinGroupV13ChallengeBinding) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      Given("a payment executed through one authorisation, with a second one started and left unanswered")
      val payment = lodgePayment()
      val usedAuthorisation = startPaymentAuthorisation(payment)
      val leftOpen = startPaymentAuthorisation(payment)
      makePutRequest(
        (V1_3_BG / payments / sepa / payment / "authorisations" / usedAuthorisation).PUT <@ (user1),
        DummyAnswerBody).code should equal(200)
      val executedStatus = paymentStatusOf(payment)
      executedStatus should not equal "RCVD"

      When("the unanswered initiation authorisation is answered as a cancellation authorisation")
      val response = makePutRequest(
        (V1_3_BG / payments / sepa / payment / CancellationAuthorisations / leftOpen).PUT <@ (user1),
        DummyAnswerBody)

      Then("the request is refused and the payment stays executed")
      response.code should (be >= 400 and be < 500)
      paymentStatusOf(payment) should equal(executedStatus)
    }

    Scenario("the SCA status of an initiation authorisation is not readable as a cancellation authorisation", BerlinGroupV13ChallengeBinding) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val payment = lodgePayment()
      val initiationAuthorisation = startPaymentAuthorisation(payment)

      val response = makeGetRequest(
        (V1_3_BG / payments / sepa / payment / CancellationAuthorisations / initiationAuthorisation).GET <@ (user1))

      response.code should (be >= 400 and be < 500)
    }

    Scenario("the initiation authorisations of a payment do not list as cancellation authorisations", BerlinGroupV13ChallengeBinding) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val payment = lodgePayment()
      val initiationAuthorisation = startPaymentAuthorisation(payment)

      val response = makeGetRequest((V1_3_BG / payments / sepa / payment / CancellationAuthorisations).GET <@ (user1))

      response.code should equal(200)
      (response.body \ "cancellationIds").extract[List[String]] should not contain initiationAuthorisation
    }
  }

  Feature("authorisations nobody can answer any more do not hold the cap") {

    /** Moves every challenge given to before the challenge TTL, as if it had been abandoned. */
    def abandon(challenges: List[MappedExpectedChallengeAnswer]): Unit = {
      import doobie.implicits._
      import doobie.implicits.javasql._
      val longAgo = new java.sql.Timestamp(System.currentTimeMillis() - (APIUtil.transactionRequestChallengeTtl + 60) * 1000L)
      challenges.foreach(challenge => DoobieUtil.runUpdate(
        sql"UPDATE expectedchallengeanswer SET createdat = $longAgo WHERE challengeid = ${Option(challenge.challengeId)}".update.run))
    }

    Scenario("a consent whose earlier authorisations expired can be authorised again", BerlinGroupV13ChallengeBinding) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      Given("a consent on which the PSU started and abandoned ten authorisations")
      val consentId = createUnclaimedBerlinGroupConsent().consentId
      (1 to 10).foreach(_ => startConsentAuthorisation(consentId).code should equal(201))
      startConsentAuthorisation(consentId).code should equal(409)
      abandon(MappedExpectedChallengeAnswer.findAllByConsentId(consentId))

      When("an authorisation is started once their codes have expired")
      val response = startConsentAuthorisation(consentId)

      Then("it is accepted")
      response.code should equal(201)
    }

    Scenario("a payment whose earlier authorisations expired can be authorised again", BerlinGroupV13ChallengeBinding) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      Given("a payment on which the PSU started and abandoned ten authorisations")
      val payment = lodgePayment()
      (1 to 10).foreach(_ => startPaymentAuthorisation(payment))
      makePostRequest((V1_3_BG / payments / sepa / payment / "authorisations").POST <@ (user1),
        StartAuthorisationBody).code should equal(409)
      abandon(MappedExpectedChallengeAnswer.findAllByTransactionRequestId(payment))

      When("an authorisation is started once their codes have expired")
      val response = makePostRequest((V1_3_BG / payments / sepa / payment / "authorisations").POST <@ (user1),
        StartAuthorisationBody)

      Then("it is accepted")
      response.code should equal(201)
    }
  }
}

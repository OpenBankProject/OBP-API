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

package code.api.util

import code.api.berlin.group.v1_3.BerlinGroupServerSetupV1_3
import net.liftweb.common.Failure
import code.api.util.APIUtil.HTTPParam
import org.scalatest.Tag

import java.util.UUID
import scala.concurrent.Await
import scala.concurrent.duration._

/**
 * Unit tests for BerlinGroupCheck mandatory headers validation.
 *
 * Extends BerlinGroupServerSetupV1_3 so Lift is bootstrapped and Props is
 * available. BerlinGroupCheck.berlinGroupMandatoryHeaders is a def, so
 * setPropsValues in beforeEach correctly controls which headers are required.
 */
class BerlinGroupMandatoryHeadersTest extends BerlinGroupServerSetupV1_3 {

  object MandatoryHeaders extends Tag("BerlinGroupMandatoryHeaders")

  // A Berlin Group v1.3 URL that triggers the mandatory header check
  private val bgUrl = "/berlin-group/v1.3/accounts"
  private val bgConsentUrl = "/berlin-group/v1.3/consents"

  override def beforeEach(): Unit = {
    super.beforeEach()
    // Enable only X-Request-ID as mandatory header so tests stay focused
    setPropsValues(
      "berlin_group_mandatory_headers" -> "X-Request-ID",
      "berlin_group_mandatory_header_consent" -> ""
    )
  }

  // Helper: build HTTPParam list from a Map
  private def toParams(headers: Map[String, String]): List[HTTPParam] =
    headers.map { case (k, v) => HTTPParam(k, List(v)) }.toList

  // Helper: call BerlinGroupCheck.validate and block for result.
  // fullBoxOrException throws on validation errors, so we catch and wrap as Failure.
  private def callValidate(url: String, verb: String = "GET", headers: Map[String, String],
                           emptyContext: (net.liftweb.common.Box[com.openbankproject.commons.model.User], Option[CallContext]) =
                             (net.liftweb.common.Empty, None)): net.liftweb.common.Box[_] = {
    val params = toParams(headers)
    try {
      val future = BerlinGroupCheck.validate(
        body = net.liftweb.common.Full("{}"),
        verb = verb,
        url = url,
        reqHeaders = params,
        forwardResult = emptyContext
      )
      Await.result(future, 5.seconds)._1
    } catch {
      case e: Exception => net.liftweb.common.Failure(e.getMessage, net.liftweb.common.Full(e), net.liftweb.common.Empty)
    }
  }

  // ─── Missing header tests ────────────────────────────────────────────────

  Feature("BG mandatory headers - missing header") {

    Scenario("Request without X-Request-ID is rejected", MandatoryHeaders) {
      Given("A BG request with no headers at all")
      val result = callValidate(bgUrl, headers = Map.empty)

      Then("Result is a Failure with missing header error")
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("OBP-20251")
      result.asInstanceOf[Failure].msg should include("x-request-id")
    }

    Scenario("Non-BG URL skips the check", MandatoryHeaders) {
      Given("A non-BG URL with no headers")
      val result = callValidate("/obp/v4.0.0/banks", headers = Map.empty)

      Then("Validation is skipped — result is Empty")
      result shouldBe net.liftweb.common.Empty
    }
  }

  // ─── X-Request-ID format tests ───────────────────────────────────────────

  Feature("BG mandatory headers - X-Request-ID format") {

    Scenario("Valid UUID X-Request-ID is accepted", MandatoryHeaders) {
      val result = callValidate(bgUrl, headers = Map("X-Request-ID" -> UUID.randomUUID().toString))
      result shouldBe net.liftweb.common.Empty
    }

    Scenario("Non-UUID X-Request-ID is rejected", MandatoryHeaders) {
      val result = callValidate(bgUrl, headers = Map("X-Request-ID" -> "not-a-uuid"))
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("OBP-20253")
    }

    Scenario("Empty X-Request-ID is rejected", MandatoryHeaders) {
      val result = callValidate(bgUrl, headers = Map("X-Request-ID" -> ""))
      result shouldBe a[Failure]
    }
  }

  // ─── Date format tests ───────────────────────────────────────────────────

  Feature("BG mandatory headers - Date format") {

    Scenario("Valid RFC 7231 Date is accepted", MandatoryHeaders) {
      // Build a valid RFC 7231 date directly with the same format used by isValidRfc7231Date
      val fmt = new java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", java.util.Locale.ENGLISH)
      fmt.setTimeZone(java.util.TimeZone.getTimeZone("GMT"))
      val validDate = fmt.format(new java.util.Date())
      val result = callValidate(bgUrl, headers = Map(
        "X-Request-ID" -> UUID.randomUUID().toString,
        "Date" -> validDate
      ))
      result shouldBe net.liftweb.common.Empty
    }

    Scenario("ISO date format is rejected (not RFC 7231)", MandatoryHeaders) {
      val result = callValidate(bgUrl, headers = Map(
        "X-Request-ID" -> UUID.randomUUID().toString,
        "Date" -> "2026-03-17"
      ))
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("OBP-20257")
    }
  }

  // ─── Consent endpoint extra header tests ─────────────────────────────────

  Feature("BG mandatory headers - /consents TPP-Redirect-URI") {

    Scenario("Consent request missing TPP-Redirect-URI is rejected", MandatoryHeaders) {
      setPropsValues(
        "berlin_group_mandatory_headers" -> "X-Request-ID",
        "berlin_group_mandatory_header_consent" -> "TPP-Redirect-URI"
      )
      val result = callValidate(bgConsentUrl, headers = Map("X-Request-ID" -> UUID.randomUUID().toString))
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("OBP-20251")
      result.asInstanceOf[Failure].msg should include("tpp-redirect-uri")
    }

    Scenario("Consent request with TPP-Redirect-URI passes header check", MandatoryHeaders) {
      setPropsValues(
        "berlin_group_mandatory_headers" -> "X-Request-ID",
        "berlin_group_mandatory_header_consent" -> "TPP-Redirect-URI"
      )
      val result = callValidate(bgConsentUrl, headers = Map(
        "X-Request-ID" -> UUID.randomUUID().toString,
        "TPP-Redirect-URI" -> "https://example.com/callback"
      ))
      result should not be a[Failure]
    }
  }

  // ─── TPP redirect URI rules ──────────────────────────────────────────────

  Feature("BG TPP redirect URIs must meet the redirect URL rules") {

    Scenario("A javascript: TPP-Redirect-URI is rejected", MandatoryHeaders) {
      val result = callValidate(bgConsentUrl, verb = "POST", headers = Map(
        "X-Request-ID" -> UUID.randomUUID().toString,
        "TPP-Redirect-URI" -> "javascript:alert(1)"
      ))
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include(ErrorMessages.InvalidRedirectUrl)
      result.asInstanceOf[Failure].msg should include("TPP-Redirect-URI")
    }

    Scenario("A plain-http public TPP-Nok-Redirect-URI is rejected, on any Berlin Group request", MandatoryHeaders) {
      val result = callValidate(bgUrl, headers = Map(
        "X-Request-ID" -> UUID.randomUUID().toString,
        "TPP-Nok-Redirect-URI" -> "http://tpp.example.com/nok"
      ))
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include(ErrorMessages.InvalidRedirectUrl)
      result.asInstanceOf[Failure].msg should include("TPP-Nok-Redirect-URI")
    }

    Scenario("https and reverse-domain app scheme TPP redirect URIs are accepted", MandatoryHeaders) {
      val result = callValidate(bgConsentUrl, verb = "POST", headers = Map(
        "X-Request-ID" -> UUID.randomUUID().toString,
        "TPP-Redirect-URI" -> "com.example.tppapp://redirect",
        "TPP-Nok-Redirect-URI" -> "https://tpp.example.com/nok"
      ))
      result should not be a[Failure]
    }
  }

  // ─── Disabled check ───────────────────────────────────────────────────────

  Feature("BG mandatory headers - disabled when list is empty") {

    Scenario("All requests pass when mandatory headers list is empty", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "")
      val result = callValidate(bgUrl, headers = Map.empty)
      result shouldBe net.liftweb.common.Empty
    }
  }

  // ─── Multiple missing headers ─────────────────────────────────────────────

  Feature("BG mandatory headers - multiple missing headers") {

    Scenario("Multiple missing headers are all reported", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "X-Request-ID,Content-Type,Date")
      val result = callValidate(bgUrl, headers = Map.empty)
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("OBP-20251")
      // All three missing headers should appear in the error message
      result.asInstanceOf[Failure].msg should include("x-request-id")
      result.asInstanceOf[Failure].msg should include("content-type")
      result.asInstanceOf[Failure].msg should include("date")
    }

    Scenario("Providing one of two required headers still fails", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "X-Request-ID,Content-Type")
      val result = callValidate(bgUrl, headers = Map("X-Request-ID" -> UUID.randomUUID().toString))
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("content-type")
    }
  }

  // ─── Content-Type header ──────────────────────────────────────────────────

  Feature("BG mandatory headers - Content-Type") {

    Scenario("Missing Content-Type is rejected", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "Content-Type")
      val result = callValidate(bgUrl, headers = Map.empty)
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("content-type")
    }

    Scenario("Present Content-Type passes", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "Content-Type")
      val result = callValidate(bgUrl, headers = Map("Content-Type" -> "application/json"))
      result shouldBe net.liftweb.common.Empty
    }
  }

  // ─── Digest header ────────────────────────────────────────────────────────

  Feature("BG mandatory headers - Digest") {

    Scenario("Missing Digest is rejected", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "Digest")
      val result = callValidate(bgUrl, headers = Map.empty)
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("digest")
    }

    Scenario("Present Digest passes header presence check", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "Digest")
      val digest = "SHA-256=" + java.util.Base64.getEncoder.encodeToString(
        java.security.MessageDigest.getInstance("SHA-256").digest("{}".getBytes("UTF-8"))
      )
      val result = callValidate(bgUrl, headers = Map("Digest" -> digest))
      result shouldBe net.liftweb.common.Empty
    }
  }

  // ─── PSU headers ──────────────────────────────────────────────────────────

  Feature("BG mandatory headers - PSU device headers") {

    Scenario("Missing PSU-IP-Address is rejected", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "PSU-IP-Address")
      val result = callValidate(bgUrl, headers = Map.empty)
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("psu-ip-address")
    }

    Scenario("Missing PSU-Device-ID is rejected", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "PSU-Device-ID")
      val result = callValidate(bgUrl, headers = Map.empty)
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("psu-device-id")
    }

    Scenario("Missing PSU-Device-Name is rejected", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "PSU-Device-Name")
      val result = callValidate(bgUrl, headers = Map.empty)
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("psu-device-name")
    }

    Scenario("All PSU headers present passes", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "PSU-IP-Address,PSU-Device-ID,PSU-Device-Name")
      val result = callValidate(bgUrl, headers = Map(
        "PSU-IP-Address"  -> "192.168.1.1",
        "PSU-Device-ID"   -> UUID.randomUUID().toString,
        "PSU-Device-Name" -> "Chrome/120"
      ))
      result shouldBe net.liftweb.common.Empty
    }
  }

  // ─── Signature + TPP-Signature-Certificate headers ────────────────────────

  Feature("BG mandatory headers - Signature and TPP-Signature-Certificate") {

    Scenario("Missing Signature is rejected", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "Signature")
      val result = callValidate(bgUrl, headers = Map.empty)
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("signature")
    }

    Scenario("Missing TPP-Signature-Certificate is rejected", MandatoryHeaders) {
      setPropsValues("berlin_group_mandatory_headers" -> "TPP-Signature-Certificate")
      val result = callValidate(bgUrl, headers = Map.empty)
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("tpp-signature-certificate")
    }
  }

  // ─── Full default header set ──────────────────────────────────────────────

  Feature("BG mandatory headers - full default set") {

    Scenario("All 9 default headers missing are all reported", MandatoryHeaders) {
      setPropsValues(
        "berlin_group_mandatory_headers" ->
          "Content-Type,Date,Digest,PSU-Device-ID,PSU-Device-Name,PSU-IP-Address,Signature,TPP-Signature-Certificate,X-Request-ID"
      )
      val result = callValidate(bgUrl, headers = Map.empty)
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("OBP-20251")
    }
  }

  // ─── The ASPSP's own SCA front end ────────────────────────────────────────

  private val allDefaultHeaders =
    "Content-Type,Date,Digest,PSU-Device-ID,PSU-Device-Name,PSU-IP-Address,Signature,TPP-Signature-Certificate,X-Request-ID"
  private val consentId = UUID.randomUUID().toString
  private val authorisationId = UUID.randomUUID().toString
  private val paymentId = UUID.randomUUID().toString

  private def signedIn(consumer: code.model.Consumer): (net.liftweb.common.Box[com.openbankproject.commons.model.User], Option[CallContext]) =
    (net.liftweb.common.Full(resourceUser1), Some(CallContext(consumer = net.liftweb.common.Full(consumer))))

  private def frontEnd = signedIn(testConsumer)

  // The default headers, with testConsumer declared as the SCA front end. Each scenario sets them itself.
  private def frontEndProps: Seq[(String, String)] = Seq(
    "berlin_group_mandatory_headers" -> allDefaultHeaders,
    "berlin_group_mandatory_header_consent" -> "TPP-Redirect-URI",
    "sca_front_end_consumer_ids" -> testConsumer.consumerId.get
  )

  feature("BG TPP checks are not applied to the SCA front end's calls") {

    scenario("The front end starts and updates a consent authorisation without TPP headers", MandatoryHeaders) {
      setPropsValues(frontEndProps: _*)
      callValidate(s"$bgConsentUrl/$consentId/authorisations", "POST", Map.empty, frontEnd) shouldBe net.liftweb.common.Full(resourceUser1)
      callValidate(s"$bgConsentUrl/$consentId/authorisations/$authorisationId", "PUT", Map.empty, frontEnd) shouldBe net.liftweb.common.Full(resourceUser1)
    }

    scenario("The front end starts and updates a payment authorisation without TPP headers", MandatoryHeaders) {
      setPropsValues(frontEndProps: _*)
      val payment = s"/berlin-group/v1.3/payments/sepa-credit-transfers/$paymentId"
      callValidate(s"$payment/authorisations", "POST", Map.empty, frontEnd) shouldBe net.liftweb.common.Full(resourceUser1)
      callValidate(s"$payment/authorisations/$authorisationId", "PUT", Map.empty, frontEnd) shouldBe net.liftweb.common.Full(resourceUser1)
    }

    scenario("The front end reads and cancels the payment being authorised without TPP headers", MandatoryHeaders) {
      setPropsValues(frontEndProps: _*)
      val payment = s"/berlin-group/v1.3/payments/sepa-credit-transfers/$paymentId"
      callValidate(payment, "GET", Map.empty, frontEnd) shouldBe net.liftweb.common.Full(resourceUser1)
      callValidate(payment, "DELETE", Map.empty, frontEnd) shouldBe net.liftweb.common.Full(resourceUser1)
    }

    scenario("The front end's other Berlin Group requests are still checked", MandatoryHeaders) {
      setPropsValues(frontEndProps: _*)
      val created = callValidate(bgConsentUrl, "POST", Map.empty, frontEnd)
      created shouldBe a[Failure]
      created.asInstanceOf[Failure].msg should include("OBP-20251")
      val read = callValidate(s"$bgConsentUrl/$consentId/authorisations/$authorisationId", "GET", Map.empty, frontEnd)
      read shouldBe a[Failure]
      read.asInstanceOf[Failure].msg should include("OBP-20251")
      val initiated = callValidate("/berlin-group/v1.3/payments/sepa-credit-transfers", "POST", Map.empty, frontEnd)
      initiated shouldBe a[Failure]
      initiated.asInstanceOf[Failure].msg should include("OBP-20251")
      val accounts = callValidate(bgUrl, "GET", Map.empty, frontEnd)
      accounts shouldBe a[Failure]
      accounts.asInstanceOf[Failure].msg should include("OBP-20251")
    }

    scenario("An authorisation call without a signed-in user is still checked", MandatoryHeaders) {
      setPropsValues(frontEndProps: _*)
      val noUser = (net.liftweb.common.Empty, frontEnd._2)
      val result = callValidate(s"$bgConsentUrl/$consentId/authorisations", "POST", Map.empty, noUser)
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("OBP-20251")
    }

    scenario("An authorisation call from a Consumer that is not declared is still checked", MandatoryHeaders) {
      setPropsValues(frontEndProps: _*)
      val result = callValidate(s"$bgConsentUrl/$consentId/authorisations", "POST", Map.empty, signedIn(testConsumer2))
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("OBP-20251")
    }

    scenario("A front-end call made under the front end's own client identity, without a PSU, is still checked", MandatoryHeaders) {
      setPropsValues(frontEndProps: _*)
      // What a client-credentials token leaves on the call: a user named after the Consumer's key.
      val ownIdentity = code.model.UserX.createResourceUser(
        provider = defaultProvider,
        providerId = Some(testConsumer.key.get),
        createdByConsentId = None,
        name = Some(testConsumer.key.get),
        email = Some("front.end.own.identity@example.com"),
        userId = None,
        company = Some("Tesobe GmbH")
      ).openOrThrowException("test client identity creation failed")
      val withoutPsu = (net.liftweb.common.Full(ownIdentity), frontEnd._2)
      val payment = s"/berlin-group/v1.3/payments/sepa-credit-transfers/$paymentId"
      for ((url, verb) <- Seq(s"$bgConsentUrl/$consentId/authorisations" -> "POST", payment -> "GET")) {
        val result = callValidate(url, verb, Map.empty, withoutPsu)
        withClue(s"$verb $url: ") {
          result shouldBe a[Failure]
          result.asInstanceOf[Failure].msg should include("OBP-20251")
        }
      }
    }

    scenario("A front-end call that presents a consent is still checked", MandatoryHeaders) {
      // Under a consent OBP-API takes the Consumer from the certificate or Consumer-Key header, which
      // anyone can send, so only the signature would prove the caller is the front end.
      setPropsValues(frontEndProps: _*)
      val payment = s"/berlin-group/v1.3/payments/sepa-credit-transfers/$paymentId"
      for {
        (url, verb) <- Seq(payment -> "GET", payment -> "DELETE", s"$payment/authorisations" -> "POST",
          s"/berlin-group/v1.3/signing-baskets/$paymentId/authorisations/$authorisationId" -> "PUT")
        consentHeader <- Seq("Consent-ID", "consent-id", "Consent-JWT")
      } {
        val result = callValidate(url, verb, Map(consentHeader -> consentId), frontEnd)
        withClue(s"$verb $url with $consentHeader: ") {
          result shouldBe a[Failure]
          result.asInstanceOf[Failure].msg should include("OBP-20251")
        }
      }
    }

    scenario("With no front end declared, the authorisation calls are checked", MandatoryHeaders) {
      setPropsValues(
        "berlin_group_mandatory_headers" -> allDefaultHeaders,
        "sca_front_end_consumer_ids" -> ""
      )
      val result = callValidate(s"$bgConsentUrl/$consentId/authorisations", "POST", Map.empty, frontEnd)
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include("OBP-20251")
    }
  }

  feature("BG SCA front-end calls are recognised by path and verb") {

    scenario("Only authorisation calls and a GET or DELETE of a payment are SCA front-end calls", MandatoryHeaders) {
      val consent = s"$bgConsentUrl/$consentId"
      val payment = s"/berlin-group/v1.3/payments/sepa-credit-transfers/$paymentId"
      BerlinGroupCheck.isScaFrontEndRequest("POST", s"$consent/authorisations") shouldBe true
      BerlinGroupCheck.isScaFrontEndRequest("POST", s"$consent/authorisations/?x=1") shouldBe true
      BerlinGroupCheck.isScaFrontEndRequest("PUT", s"$consent/authorisations/$authorisationId") shouldBe true
      BerlinGroupCheck.isScaFrontEndRequest("POST", s"/berlin-group/v1.3/signing-baskets/$paymentId/authorisations") shouldBe true
      BerlinGroupCheck.isScaFrontEndRequest("PUT", s"/berlin-group/v1.3/periodic-payments/sepa-credit-transfers/$paymentId/authorisations/$authorisationId") shouldBe true
      BerlinGroupCheck.isScaFrontEndRequest("GET", payment) shouldBe true
      BerlinGroupCheck.isScaFrontEndRequest("DELETE", s"$payment/") shouldBe true

      BerlinGroupCheck.isScaFrontEndRequest("PUT", s"$consent/authorisations") shouldBe false
      BerlinGroupCheck.isScaFrontEndRequest("POST", s"$consent/authorisations/$authorisationId") shouldBe false
      BerlinGroupCheck.isScaFrontEndRequest("GET", s"$consent/authorisations/$authorisationId") shouldBe false
      BerlinGroupCheck.isScaFrontEndRequest("POST", s"$consent/authorisations/$authorisationId/extra") shouldBe false
      BerlinGroupCheck.isScaFrontEndRequest("POST", s"$payment/cancellation-authorisations") shouldBe false
      BerlinGroupCheck.isScaFrontEndRequest("POST", s"/berlin-group/v1.3/accounts/$paymentId/x/authorisations") shouldBe false
      BerlinGroupCheck.isScaFrontEndRequest("POST", s"/obp/v5.1.0/consents/$consentId/authorisations") shouldBe false
      BerlinGroupCheck.isScaFrontEndRequest("GET", consent) shouldBe false
      BerlinGroupCheck.isScaFrontEndRequest("DELETE", consent) shouldBe false
      BerlinGroupCheck.isScaFrontEndRequest("PUT", payment) shouldBe false
      BerlinGroupCheck.isScaFrontEndRequest("POST", "/berlin-group/v1.3/payments/sepa-credit-transfers") shouldBe false
      BerlinGroupCheck.isScaFrontEndRequest("GET", s"$payment/status") shouldBe false
      BerlinGroupCheck.isScaFrontEndRequest("GET", s"/berlin-group/v1.3/accounts/$paymentId/x") shouldBe false
    }
  }
}

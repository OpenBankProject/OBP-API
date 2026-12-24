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

import code.api.util.APIUtil.HTTPParam
import code.api.util.APIUtil.OAuth._
import code.api.util.{BerlinGroupCheck, CallContext}
import code.metrics.MappedMetric
import net.liftweb.common.{Box, Empty, Failure, Full}
import org.json4s.jvalue2extractable
import org.scalatest.Tag

import java.time.{ZoneOffset, ZonedDateTime}
import java.time.format.DateTimeFormatter
import java.util.{Date, Locale, UUID}
import scala.concurrent.Await
import scala.concurrent.duration._

/**
 * The header checks of BerlinGroupCheck must hold for every way a request can reach an endpoint.
 *
 * A mandatory header that is only enforced for the exact URL "/consents" is not enforced for the
 * same URL with a query string, and a Date header that is only parsed, never compared with the
 * clock, lets a captured request be replayed years later.
 */
class BerlinGroupV13HeaderChecksTest extends BerlinGroupServerSetupV1_3 {

  object BerlinGroupV13HeaderChecks extends Tag("BerlinGroupV13HeaderChecks")

  private val RequestIdHeader = "X-Request-ID"
  private val ConsentIdHeader = "Consent-ID"
  private val AccountsUrl = "/berlin-group/v1.3/accounts"
  private val ConsentsUrl = "/berlin-group/v1.3/consents"
  private val PsuIpAddress = "127.0.0.1"

  override def beforeEach(): Unit = {
    super.beforeEach()
    setPropsValues(
      "berlin_group_mandatory_headers" -> RequestIdHeader,
      "berlin_group_mandatory_header_consent" -> "TPP-Redirect-URI"
    )
  }

  private def validate(url: String, verb: String, headers: Map[String, String]): Box[_] = {
    val params = headers.map { case (k, v) => HTTPParam(k, List(v)) }.toList
    val noContext: (Box[com.openbankproject.commons.model.User], Option[CallContext]) = (Empty, None)
    try Await.result(BerlinGroupCheck.validate(Full("{}"), verb, url, params, noContext), 5.seconds)._1
    catch { case e: Exception => Failure(e.getMessage, Full(e), Empty) }
  }

  private def rfc7231(at: ZonedDateTime): String =
    DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.ENGLISH).format(at.withZoneSameInstant(ZoneOffset.UTC))

  Feature("mandatory headers do not depend on how the URL is spelled") {

    Scenario("a consent request without TPP-Redirect-URI is refused", BerlinGroupV13HeaderChecks) {
      val result = validate(ConsentsUrl, "POST", Map(RequestIdHeader -> UUID.randomUUID().toString))
      result shouldBe a[Failure]
    }

    Scenario("the same consent request with a query string is refused as well", BerlinGroupV13HeaderChecks) {
      val result = validate("/berlin-group/v1.3/consents?x=1", "POST", Map(RequestIdHeader -> UUID.randomUUID().toString))
      withClue("the TPP-Redirect-URI check is skipped when the URL ends in a query string: ") {
        result shouldBe a[Failure]
      }
    }
  }

  Feature("whether the header checks refuse a request can be asked without making it") {

    Scenario("a request is refused exactly when a mandatory header is missing or wrong", BerlinGroupV13HeaderChecks) {
      def refused(url: String, headers: (String, String)*): Boolean =
        BerlinGroupCheck.refusedByHeaderChecks("GET", url, headers.toList.map { case (k, v) => HTTPParam(k, List(v)) })

      refused(AccountsUrl) shouldBe true
      refused(AccountsUrl, RequestIdHeader -> "not-a-uuid") shouldBe true
      refused(AccountsUrl, RequestIdHeader -> UUID.randomUUID().toString) shouldBe false
      withClue("the checks are for Berlin Group requests only: ") {
        refused("/obp/v5.1.0/banks") shouldBe false
      }
    }
  }

  Feature("the Date header is compared with the clock") {

    Scenario("a Date of this minute is accepted", BerlinGroupV13HeaderChecks) {
      val result = validate(AccountsUrl, "GET",
        Map(RequestIdHeader -> UUID.randomUUID().toString, "Date" -> rfc7231(ZonedDateTime.now(ZoneOffset.UTC))))
      result shouldBe Empty
    }

    Scenario("a Date from a year ago is refused", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_date_header_max_skew_seconds" -> "3600")
      val result = validate(AccountsUrl, "GET",
        Map(RequestIdHeader -> UUID.randomUUID().toString, "Date" -> rfc7231(ZonedDateTime.now(ZoneOffset.UTC).minusYears(1))))
      withClue("only the format of Date is checked, so a captured request never goes stale: ") {
        result shouldBe a[Failure]
      }
    }

    Scenario("a stale Date is reported as stale, not as badly formatted", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_date_header_max_skew_seconds" -> "3600")
      val result = validate(AccountsUrl, "GET",
        Map(RequestIdHeader -> UUID.randomUUID().toString, "Date" -> rfc7231(ZonedDateTime.now(ZoneOffset.UTC).minusYears(1))))
      result match {
        case Failure(message, _, _) =>
          withClue("a well-formed Date outside the window is answered with the RFC 7231 format error: ") {
            message should include("OBP-20264")
            message should not include "OBP-20257"
          }
        case other => fail(s"a stale Date was accepted: $other")
      }
    }

    Scenario("without a configured window, a Date from a year ago is accepted as before", BerlinGroupV13HeaderChecks) {
      val result = validate(AccountsUrl, "GET",
        Map(RequestIdHeader -> UUID.randomUUID().toString, "Date" -> rfc7231(ZonedDateTime.now(ZoneOffset.UTC).minusYears(1))))
      withClue("the skew check is on by default, so existing TPPs with a skewed clock are refused after an upgrade: ") {
        result shouldBe Empty
      }
    }
  }

  Feature("an X-Request-ID that created a resource is not accepted again") {

    def recordCreatedBy(requestId: String): Unit =
      MappedMetric.insert(userId = "", url = ConsentsUrl, date = new Date(), duration = 0L, userName = "",
        appName = "", developerEmail = "", consumerId = "", implementedByPartialFunction = "",
        implementedInVersion = "", verb = "POST", httpCode = 201, correlationId = requestId, responseBody = "",
        sourceIp = "", targetIp = "", apiInstanceId = "", consentReferenceId = "", certificateTrust = "",
        certificateTrustDetail = "")

    Scenario("a POST reusing it is refused", BerlinGroupV13HeaderChecks) {
      val requestId = UUID.randomUUID().toString
      recordCreatedBy(requestId)
      val result = validate("/berlin-group/v1.3/payments/sepa-credit-transfers", "POST", Map(RequestIdHeader -> requestId))
      result shouldBe a[Failure]
    }

    Scenario("a GET, PUT or DELETE reusing it is refused as well", BerlinGroupV13HeaderChecks) {
      val requestId = UUID.randomUUID().toString
      recordCreatedBy(requestId)
      List("GET", "PUT", "DELETE").foreach { verb =>
        val result = validate("/berlin-group/v1.3/consents/" + UUID.randomUUID().toString, verb, Map(RequestIdHeader -> requestId))
        withClue(s"$verb with an X-Request-ID already used is let through: ") {
          result shouldBe a[Failure]
        }
      }
    }

    Scenario("a fresh X-Request-ID is accepted on a GET", BerlinGroupV13HeaderChecks) {
      val result = validate(AccountsUrl, "GET", Map(RequestIdHeader -> UUID.randomUUID().toString))
      result shouldBe Empty
    }
  }

  Feature("the AIS reads that 1.3.12 gives a mandatory Consent-ID header require it") {

    val consentIdReads = List(
      "/berlin-group/v1.3/accounts",
      "/berlin-group/v1.3/accounts/ACCOUNT_1",
      "/berlin-group/v1.3/accounts/ACCOUNT_1/balances",
      "/berlin-group/v1.3/accounts/ACCOUNT_1/transactions",
      "/berlin-group/v1.3/accounts/ACCOUNT_1/transactions/TRANSACTION_1",
      "/berlin-group/v1.3/card-accounts",
      "/berlin-group/v1.3/card-accounts/ACCOUNT_1",
      "/berlin-group/v1.3/card-accounts/ACCOUNT_1/balances",
      "/berlin-group/v1.3/card-accounts/ACCOUNT_1/transactions"
    )

    Scenario("each of them without Consent-ID is refused as a missing mandatory header", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_require_consent_id_for_ais" -> "true")
      (consentIdReads ++ consentIdReads.map(_ + "?withBalance=true")).foreach { url =>
        validate(url, "GET", Map(RequestIdHeader -> UUID.randomUUID().toString)) match {
          case Failure(message, _, _) =>
            withClue(s"GET $url: ") {
              message should include("OBP-20251")
              message should include(ConsentIdHeader)
            }
          case other => fail(s"GET $url without Consent-ID was accepted: $other")
        }
      }
    }

    Scenario("each of them with Consent-ID passes the header checks", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_require_consent_id_for_ais" -> "true")
      consentIdReads.foreach { url =>
        withClue(s"GET $url: ") {
          validate(url, "GET", Map(RequestIdHeader -> UUID.randomUUID().toString, ConsentIdHeader -> UUID.randomUUID().toString)) shouldBe Empty
        }
      }
    }

    Scenario("other Berlin Group endpoints do not need it", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_require_consent_id_for_ais" -> "true")
      List(
        "GET" -> "/berlin-group/v1.3/consents/CONSENT_1/status",
        "GET" -> "/berlin-group/v1.3/payments/sepa-credit-transfers/PAYMENT_1/status",
        "POST" -> "/berlin-group/v1.3/funds-confirmations",
        "GET" -> "/berlin-group/v1.3/accounts/ACCOUNT_1/transactions/TRANSACTION_1/extra"
      ).foreach { case (verb, url) =>
        withClue(s"$verb $url: ") {
          validate(url, verb, Map(RequestIdHeader -> UUID.randomUUID().toString)) shouldBe Empty
        }
      }
    }

    Scenario("an instance that turns the rule off accepts them without Consent-ID", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_require_consent_id_for_ais" -> "false")
      validate(AccountsUrl, "GET", Map(RequestIdHeader -> UUID.randomUUID().toString)) shouldBe Empty
    }

    Scenario("GET /accounts without Consent-ID answers 400 FORMAT_ERROR naming the header", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_require_consent_id_for_ais" -> "true")
      val response = makeGetRequest((V1_3_BG / "accounts").GET <@ (user1), List(RequestIdHeader -> UUID.randomUUID().toString))
      response.code should equal(400)
      val message = response.body.extract[JSONFactory_BERLIN_GROUP_1_3.ErrorMessagesBG].tppMessages.head
      message.code should equal("FORMAT_ERROR")
      message.text should include(ConsentIdHeader)
    }
  }

  Feature("the creating requests that 1.3.12 gives a mandatory PSU-IP-Address header require it") {

    val PsuIpAddressHeader = "PSU-IP-Address"
    val creatingRequests = List(
      ConsentsUrl,
      "/berlin-group/v1.3/payments/sepa-credit-transfers",
      "/berlin-group/v1.3/periodic-payments/sepa-credit-transfers",
      "/berlin-group/v1.3/bulk-payments/sepa-credit-transfers",
      "/berlin-group/v1.3/signing-baskets"
    )
    // This suite also requires TPP-Redirect-URI on consent creation; send it, so only PSU-IP-Address is at stake.
    def otherHeaders = Map(RequestIdHeader -> UUID.randomUUID().toString, "TPP-Redirect-URI" -> "https://tpp.example.com/ok")

    Scenario("each of them without PSU-IP-Address is refused as a missing mandatory header", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_require_psu_ip_address" -> "true")
      (creatingRequests ++ creatingRequests.map(_ + "?x=1")).foreach { url =>
        validate(url, "POST", otherHeaders) match {
          case Failure(message, _, _) =>
            withClue(s"POST $url: ") {
              message should include("OBP-20251")
              message should include(PsuIpAddressHeader)
            }
          case other => fail(s"POST $url without PSU-IP-Address was accepted: $other")
        }
      }
    }

    Scenario("each of them with PSU-IP-Address passes the header checks", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_require_psu_ip_address" -> "true")
      creatingRequests.foreach { url =>
        withClue(s"POST $url: ") {
          validate(url, "POST", otherHeaders + (PsuIpAddressHeader -> PsuIpAddress)) shouldBe Empty
        }
      }
    }

    Scenario("other requests do not need it", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_require_psu_ip_address" -> "true")
      List(
        "GET" -> "/berlin-group/v1.3/consents/CONSENT_1/status",
        "POST" -> "/berlin-group/v1.3/consents/CONSENT_1/authorisations",
        "POST" -> "/berlin-group/v1.3/payments/sepa-credit-transfers/PAYMENT_1/authorisations",
        "POST" -> "/berlin-group/v1.3/signing-baskets/BASKET_1/authorisations",
        "POST" -> "/berlin-group/v1.3/funds-confirmations"
      ).foreach { case (verb, url) =>
        withClue(s"$verb $url: ") {
          validate(url, verb, otherHeaders) shouldBe Empty
        }
      }
    }

    Scenario("an instance that turns the rule off accepts them without PSU-IP-Address", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_require_psu_ip_address" -> "false")
      creatingRequests.foreach { url =>
        withClue(s"POST $url: ") {
          validate(url, "POST", otherHeaders) shouldBe Empty
        }
      }
    }

    Scenario("POST /consents without PSU-IP-Address answers 400 FORMAT_ERROR naming the header", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_require_psu_ip_address" -> "true")
      val response = makePostRequest((V1_3_BG / "consents").POST <@ (user1), "{}", otherHeaders.toList)
      response.code should equal(400)
      val message = response.body.extract[JSONFactory_BERLIN_GROUP_1_3.ErrorMessagesBG].tppMessages.head
      message.code should equal("FORMAT_ERROR")
      message.text should include(PsuIpAddressHeader)
    }
  }
}

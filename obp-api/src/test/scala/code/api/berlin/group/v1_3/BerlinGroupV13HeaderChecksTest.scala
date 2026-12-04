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
import code.api.util.{BerlinGroupCheck, CallContext}
import code.metrics.MappedMetric
import net.liftweb.common.{Box, Empty, Failure, Full}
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

  feature("mandatory headers do not depend on how the URL is spelled") {

    scenario("a consent request without TPP-Redirect-URI is refused", BerlinGroupV13HeaderChecks) {
      val result = validate("/berlin-group/v1.3/consents", "POST", Map(RequestIdHeader -> UUID.randomUUID().toString))
      result shouldBe a[Failure]
    }

    scenario("the same consent request with a query string is refused as well", BerlinGroupV13HeaderChecks) {
      val result = validate("/berlin-group/v1.3/consents?x=1", "POST", Map(RequestIdHeader -> UUID.randomUUID().toString))
      withClue("the TPP-Redirect-URI check is skipped when the URL ends in a query string: ") {
        result shouldBe a[Failure]
      }
    }
  }

  feature("the Date header is compared with the clock") {

    scenario("a Date of this minute is accepted", BerlinGroupV13HeaderChecks) {
      val result = validate("/berlin-group/v1.3/accounts", "GET",
        Map(RequestIdHeader -> UUID.randomUUID().toString, "Date" -> rfc7231(ZonedDateTime.now(ZoneOffset.UTC))))
      result shouldBe Empty
    }

    scenario("a Date from a year ago is refused", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_date_header_max_skew_seconds" -> "3600")
      val result = validate("/berlin-group/v1.3/accounts", "GET",
        Map(RequestIdHeader -> UUID.randomUUID().toString, "Date" -> rfc7231(ZonedDateTime.now(ZoneOffset.UTC).minusYears(1))))
      withClue("only the format of Date is checked, so a captured request never goes stale: ") {
        result shouldBe a[Failure]
      }
    }

    scenario("a stale Date is reported as stale, not as badly formatted", BerlinGroupV13HeaderChecks) {
      setPropsValues("berlin_group_date_header_max_skew_seconds" -> "3600")
      val result = validate("/berlin-group/v1.3/accounts", "GET",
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

    scenario("without a configured window, a Date from a year ago is accepted as before", BerlinGroupV13HeaderChecks) {
      val result = validate("/berlin-group/v1.3/accounts", "GET",
        Map(RequestIdHeader -> UUID.randomUUID().toString, "Date" -> rfc7231(ZonedDateTime.now(ZoneOffset.UTC).minusYears(1))))
      withClue("the skew check is on by default, so existing TPPs with a skewed clock are refused after an upgrade: ") {
        result shouldBe Empty
      }
    }
  }

  feature("an X-Request-ID that created a resource is not accepted again") {

    def recordCreatedBy(requestId: String): Unit =
      MappedMetric.create
        .url("/berlin-group/v1.3/consents")
        .date(new Date())
        .verb("POST")
        .httpCode(201)
        .correlationId(requestId)
        .save

    scenario("a POST reusing it is refused", BerlinGroupV13HeaderChecks) {
      val requestId = UUID.randomUUID().toString
      recordCreatedBy(requestId)
      val result = validate("/berlin-group/v1.3/payments/sepa-credit-transfers", "POST", Map(RequestIdHeader -> requestId))
      result shouldBe a[Failure]
    }

    scenario("a GET, PUT or DELETE reusing it is refused as well", BerlinGroupV13HeaderChecks) {
      val requestId = UUID.randomUUID().toString
      recordCreatedBy(requestId)
      List("GET", "PUT", "DELETE").foreach { verb =>
        val result = validate("/berlin-group/v1.3/consents/" + UUID.randomUUID().toString, verb, Map(RequestIdHeader -> requestId))
        withClue(s"$verb with an X-Request-ID already used is let through: ") {
          result shouldBe a[Failure]
        }
      }
    }

    scenario("a fresh X-Request-ID is accepted on a GET", BerlinGroupV13HeaderChecks) {
      val result = validate("/berlin-group/v1.3/accounts", "GET", Map(RequestIdHeader -> UUID.randomUUID().toString))
      result shouldBe Empty
    }
  }
}

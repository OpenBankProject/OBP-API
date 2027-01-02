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

package code.api.v6_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.CanGetConsentCounts
import code.api.util.APIUtil
import code.api.util.ErrorMessages.{AggregateMetricsDateRangeTooLong, AuthenticatedUserIsRequired, UserHasMissingRoles}
import code.consent.{ConsentStatus, MappedConsent}
import code.entitlement.Entitlement
import code.metrics.MetricsProps
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag
import org.json4s.jvalue2extractable

/**
 * Tests GET /obp/v6.0.0/management/consents/counts: per Consumer, the Consents created, revoked
 * and expired in a date range.
 */
class ConsentCountsTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint1 extends Tag("getConsentCounts")

  private def endpoint = v6_0_0_Request / "management" / "consents" / "counts"

  private def createConsent(consumerId: String, status: String, statusUpdateDateTime: java.util.Date = null): String = {
    val consentId = APIUtil.generateUUID()
    MappedConsent.insertWithConsentId(consentId, userId = resourceUser1.userId, consumerId = consumerId,
      status = status, statusUpdateDateTime = statusUpdateDateTime)
    consentId
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      val response = makeGetRequest(endpoint.GET)
      Then("We should get a 401")
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Missing role") {
    Scenario("We will call the endpoint with user credentials but without a proper entitlement", ApiEndpoint1, VersionOfApi) {
      val response = makeGetRequest(endpoint.GET <@ (user1))
      Then("error should be " + UserHasMissingRoles + CanGetConsentCounts)
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should be(UserHasMissingRoles + CanGetConsentCounts)
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - One row per Consumer") {
    Scenario("Consents are created, revoked and expired for two Consumers", ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetConsentCounts.toString)
      // Consumer ids of this scenario's own, so Consents left by other suites do not count.
      val busyConsumer = APIUtil.generateUUID()
      val quietConsumer = APIUtil.generateUUID()
      createConsent(busyConsumer, ConsentStatus.ACCEPTED.toString)
      val revoked = createConsent(busyConsumer, ConsentStatus.ACCEPTED.toString)
      MappedConsent.setStatus(revoked, ConsentStatus.REVOKED.toString)
      createConsent(busyConsumer, ConsentStatus.EXPIRED.toString, statusUpdateDateTime = new java.util.Date())
      createConsent(quietConsumer, ConsentStatus.ACCEPTED.toString)

      When("We ask for the counts with no dates, which covers the days up to now")
      val response = makeGetRequest(endpoint.GET <@ (user1))
      Then("Each Consumer has a row with its own counts")
      response.code should equal(200)
      val rows = response.body.extractAs[ConsentCountsJsonV600].consent_counts
      rows.find(_.consumer_id == busyConsumer) should equal(
        Some(ConsentCountJsonV600(busyConsumer, consents_created = 3, consents_revoked = 1, consents_expired = 1)))
      rows.find(_.consumer_id == quietConsumer) should equal(
        Some(ConsentCountJsonV600(quietConsumer, consents_created = 1, consents_revoked = 0, consents_expired = 0)))

      When("We filter on one Consumer")
      val oneConsumer = makeGetRequest(endpoint.GET <@ (user1) <<? List(("consumer_id", quietConsumer)))
      Then("We get only that Consumer's row")
      oneConsumer.body.extractAs[ConsentCountsJsonV600].consent_counts.map(_.consumer_id) should equal(List(quietConsumer))

      When("We ask for a period before the Consents were created")
      val earlier = makeGetRequest(endpoint.GET <@ (user1) <<? List(
        ("from_date", dateOf(400 * oneDayInMillis)),
        ("to_date", dateOf(390 * oneDayInMillis)),
        ("consumer_id", busyConsumer)))
      Then("Nothing happened in that period, so there is no row")
      earlier.code should equal(200)
      earlier.body.extractAs[ConsentCountsJsonV600].consent_counts should equal(Nil)
    }
  }

  private def dateOf(millisecondsAgo: Long): String =
    APIUtil.DateWithMsFormat.format(new java.util.Date(System.currentTimeMillis() - millisecondsAgo))

  private val oneDayInMillis = 24L * 60 * 60 * 1000

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Date range limit") {
    Scenario("A range longer than the limit is refused, and one within it is answered", ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetConsentCounts.toString)
      val maxDays = MetricsProps.aggregateMetricsMaxDays

      When(s"We ask for ${maxDays + 1} days")
      val tooLongResponse = makeGetRequest(endpoint.GET <@ (user1) <<? List(
        ("from_date", dateOf((maxDays + 1) * oneDayInMillis))))
      Then("We get a 400 naming the limit")
      tooLongResponse.code should equal(400)
      tooLongResponse.body.extractAs[ErrorMessage].message should startWith(AggregateMetricsDateRangeTooLong)

      When(s"We ask for ${maxDays - 1} days")
      val withinLimit = endpoint.GET <@ (user1) <<? List(
        ("from_date", dateOf((maxDays - 1) * oneDayInMillis)))
      Then("We get an answer")
      makeGetRequest(withinLimit).code should equal(200)
    }
  }
}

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
import code.api.util.ApiRole.CanReadAggregateMetrics
import code.api.util.APIUtil
import code.api.util.ErrorMessages.{AggregateMetricsDateRangeTooLong, AuthenticatedUserIsRequired, UserHasMissingRoles}
import code.entitlement.Entitlement
import code.metrics.{APIMetrics, MetricBatchWriter, MetricsProps}
import code.scope.Scope
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag
import org.json4s.jvalue2extractable

/**
 * Tests GET /obp/v6.0.0/management/aggregate-metrics, in particular the fields added in v6.0.0:
 * distinct_user_count, distinct_consumer_count, consent_call_count, distinct_consent_count.
 * Also tests GET /obp/v6.0.0/management/aggregate-metrics/errors-and-response-times.
 *
 * distinct_user_count is on-behalf-of aware: consent-borne rows are attributed to the granting
 * human via the consent table (see MappedMetrics.getAllAggregateMetricsBox). The consent path is
 * not exercised here — spinning up a consent in this harness is disproportionate — so this suite
 * pins the plain-auth behaviour (consent_call_count == 0) and the consent attribution is verified
 * manually against a running instance (create a consent, call with it, and check the counts).
 */
class AggregateMetricsTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint1 extends Tag("getAggregateMetrics")
  object ApiEndpoint2 extends Tag("getAggregateMetricsErrorsAndResponseTimes")

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v6.0.0")
      val request = (v6_0_0_Request / "management" / "aggregate-metrics").GET
      val response = makeGetRequest(request)
      Then("We should get a 401")
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Missing role") {
    Scenario("We will call the endpoint with user credentials but without a proper entitlement", ApiEndpoint1, VersionOfApi) {
      When("We make a request v6.0.0")
      val request = (v6_0_0_Request / "management" / "aggregate-metrics").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("error should be " + UserHasMissingRoles + CanReadAggregateMetrics)
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should be(UserHasMissingRoles + CanReadAggregateMetrics)
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Aggregate counts including v6.0.0 distinct fields") {
    Scenario("We make traffic as two users and check count and the distinct/consent fields", ApiEndpoint1, VersionOfApi) {
      setPropsValues("write_metrics" -> "true")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanReadAggregateMetrics.toString)

      // Counts are asserted behind a url filter unique to this traffic (GET /obp/v5.1.0/banks):
      // write_metrics may already be true when this class runs (props are JVM-wide and an earlier
      // suite may have set it), so calls made by the scenarios above — and the aggregate-metrics
      // requests themselves — are also on the metric table. The url filter keeps them out.
      val trafficUrl = "/obp/v5.1.0/banks"

      // 5 calls as user1 (consumer: testConsumer), 3 as user2 (consumer: testConsumer2) —
      // asymmetric on purpose, so a swapped or ignored filter cannot produce the right numbers.
      val requestBanks1 = (v5_1_0_Request / "banks").GET <@ (user1)
      (1 to 5).foreach(_ => makeGetRequest(requestBanks1))
      val requestBanks2 = (v5_1_0_Request / "banks").GET <@ (user2)
      (1 to 3).foreach(_ => makeGetRequest(requestBanks2))

      MetricBatchWriter.flush()

      When("We query aggregate-metrics filtered to user1's consumer and the traffic url")
      val request = (v6_0_0_Request / "management" / "aggregate-metrics").GET <@ (user1) <<? List(
        ("include_app_names", testConsumer.name),
        ("url", trafficUrl))
      val response = makeGetRequest(request)
      Then("We get a successful response with the v6.0.0 fields")
      response.code should equal(200)
      val aggregateMetric = response.body.extract[List[AggregateMetricJsonV600]].head
      aggregateMetric.count shouldBe 5
      aggregateMetric.distinct_user_count shouldBe 1
      aggregateMetric.distinct_consumer_count shouldBe 1
      aggregateMetric.consent_call_count shouldBe 0
      aggregateMetric.distinct_consent_count shouldBe 0

      MetricBatchWriter.flush()

      When("We query aggregate-metrics across both consumers for the traffic url")
      val request2 = (v6_0_0_Request / "management" / "aggregate-metrics").GET <@ (user1) <<? List(
        ("include_app_names", s"${testConsumer.name},${testConsumer2.name}"),
        ("url", trafficUrl))
      val response2 = makeGetRequest(request2)
      Then("We get a successful response covering both users")
      response2.code should equal(200)
      val aggregateMetric2 = response2.body.extract[List[AggregateMetricJsonV600]].head
      aggregateMetric2.count shouldBe 8
      aggregateMetric2.distinct_user_count shouldBe 2
      aggregateMetric2.distinct_consumer_count shouldBe 2
      aggregateMetric2.consent_call_count shouldBe 0
      aggregateMetric2.distinct_consent_count shouldBe 0
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Application access with a Scope") {
    Scenario("A Consumer holding the Role as a Scope reads aggregate metrics as itself, but a person calling through it does not", ApiEndpoint1, VersionOfApi) {
      val aggregateMetrics = v6_0_0_Request / "management" / "aggregate-metrics"
      Given("testConsumer2 holds no CanReadAggregateMetrics Scope")
      makeGetRequest(aggregateMetrics.GET <@ (application2)).code should equal(403)

      When("testConsumer2 is granted CanReadAggregateMetrics as a Scope")
      val granted = Scope.scope.vend.addScope("", testConsumer2.id.toString, CanReadAggregateMetrics.toString)
      try {
        Then("the application acting as itself gets aggregate metrics")
        makeGetRequest(aggregateMetrics.GET <@ (application2)).code should equal(200)
        And("user2, a person signing with testConsumer2, still needs an Entitlement of their own")
        makeGetRequest(aggregateMetrics.GET <@ (user2)).code should equal(403)
      } finally Scope.scope.vend.deleteScope(granted)
    }
  }

  private def metricsDate(millisecondsAgo: Long): String =
    APIUtil.DateWithMsFormat.format(new java.util.Date(System.currentTimeMillis() - millisecondsAgo))

  private val oneDayInMillis = 24L * 60 * 60 * 1000

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Date range limit") {
    Scenario("A range longer than the limit is refused, and one within it is answered", ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanReadAggregateMetrics.toString)
      val maxDays = MetricsProps.aggregateMetricsMaxDays

      When(s"We ask for ${maxDays + 1} days")
      val tooLong = (v6_0_0_Request / "management" / "aggregate-metrics").GET <@ (user1) <<? List(
        ("from_date", metricsDate((maxDays + 1) * oneDayInMillis)))
      val tooLongResponse = makeGetRequest(tooLong)
      Then("We get a 400 naming the limit")
      tooLongResponse.code should equal(400)
      tooLongResponse.body.extractAs[ErrorMessage].message should startWith(AggregateMetricsDateRangeTooLong)

      When(s"We ask for ${maxDays - 1} days")
      val withinLimit = (v6_0_0_Request / "management" / "aggregate-metrics").GET <@ (user1) <<? List(
        ("from_date", metricsDate((maxDays - 1) * oneDayInMillis)))
      Then("We get an answer")
      makeGetRequest(withinLimit).code should equal(200)

      When("We ask for an old range that is short enough")
      val oldButShort = (v6_0_0_Request / "management" / "aggregate-metrics").GET <@ (user1) <<? List(
        ("from_date", metricsDate(400 * oneDayInMillis)),
        ("to_date", metricsDate(390 * oneDayInMillis)))
      Then("We get an answer, because only the length of the range is limited")
      makeGetRequest(oldButShort).code should equal(200)
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - Unauthorized access and missing role") {
    Scenario("We call the endpoint without user credentials, then without the Role", ApiEndpoint2, VersionOfApi) {
      val request = (v6_0_0_Request / "management" / "aggregate-metrics" / "errors-and-response-times").GET
      val anonymous = makeGetRequest(request)
      Then("We should get a 401")
      anonymous.code should equal(401)
      anonymous.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
      val withoutRole = makeGetRequest(request <@ (user1))
      Then("We should get a 403")
      withoutRole.code should equal(403)
      withoutRole.body.extractAs[ErrorMessage].message should be(UserHasMissingRoles + CanReadAggregateMetrics)
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - Error count and 95th percentile") {
    Scenario("Calls answered with 400 or above are counted, and the 95th percentile is a real duration", ApiEndpoint2, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanReadAggregateMetrics.toString)
      // 20 calls of 10 ms to 200 ms under a Consumer id of their own; the last 3 are errors.
      val consumerId = APIUtil.generateUUID()
      val errorCodes = Map(18 -> 400, 19 -> 404, 20 -> 500)
      (1 to 20).foreach { i =>
        APIMetrics.apiMetrics.vend.saveMetric(
          userId = resourceUser1.userId, url = "/obp/v6.0.0/sol22", date = new java.util.Date(), duration = i * 10L,
          userName = "", appName = "sol22", developerEmail = "", consumerId = consumerId,
          implementedByPartialFunction = "sol22", implementedInVersion = "v6.0.0", verb = "GET",
          httpCode = Some(errorCodes.getOrElse(i, 200)), correlationId = APIUtil.generateUUID(), responseBody = "",
          sourceIp = "", targetIp = "", forwardedFor = "", apiInstanceId = "", consentReferenceId = "",
          certificateTrust = "", certificateTrustDetail = "", authType = "")
      }
      MetricBatchWriter.flush()

      When("We query errors-and-response-times for that Consumer")
      val request = (v6_0_0_Request / "management" / "aggregate-metrics" / "errors-and-response-times").GET <@ (user1) <<? List(
        ("consumer_id", consumerId))
      val response = makeGetRequest(request)
      Then("We get the error count and the duration that 95 in every 100 calls were within")
      response.code should equal(200)
      val aggregateMetric = response.body.extractAs[AggregateMetricsErrorsAndResponseTimesJsonV600]
      aggregateMetric.error_count shouldBe 3
      aggregateMetric.percentile_95_response_time shouldBe 190.0

      When("We query errors-and-response-times for a Consumer that made no calls")
      val noCalls = (v6_0_0_Request / "management" / "aggregate-metrics" / "errors-and-response-times").GET <@ (user1) <<? List(
        ("consumer_id", APIUtil.generateUUID()))
      val noCallsMetric = makeGetRequest(noCalls).body.extractAs[AggregateMetricsErrorsAndResponseTimesJsonV600]
      Then("Both figures are 0")
      noCallsMetric.error_count shouldBe 0
      noCallsMetric.percentile_95_response_time shouldBe 0.0
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Filter values are matched exactly") {
    Scenario("A filter value containing a quote is matched as text", ApiEndpoint1, VersionOfApi) {
      setPropsValues("write_metrics" -> "true")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanReadAggregateMetrics.toString)
      makeGetRequest((v5_1_0_Request / "banks").GET <@ (user1))
      MetricBatchWriter.flush()

      When("We filter on a url containing a quote, which no metric has")
      val request = (v6_0_0_Request / "management" / "aggregate-metrics").GET <@ (user1) <<? List(
        ("from_date", metricsDate(oneDayInMillis)),
        ("url", "/obp/v5.1.0/banks' OR '1'='1"))
      val response = makeGetRequest(request)
      Then("No metric has that url, so the count is 0")
      response.code should equal(200)
      response.body.extract[List[AggregateMetricJsonV600]].head.count shouldBe 0
    }
  }
}

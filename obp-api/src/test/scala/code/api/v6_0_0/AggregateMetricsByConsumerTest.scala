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
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag
import org.json4s.jvalue2extractable

/**
 * Tests GET /obp/v6.0.0/management/aggregate-metrics/consumers: one row per Consumer that made
 * calls, with its call count, error count, average and 95th percentile response time.
 */
class AggregateMetricsByConsumerTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint1 extends Tag("getAggregateMetricsByConsumer")

  private def endpoint = v6_0_0_Request / "management" / "aggregate-metrics" / "consumers"

  // Writes one metric row per duration, so the test knows every figure it should get back.
  private def saveCalls(consumerId: String, url: String, durations: List[Long], errors: Int): Unit =
    durations.zipWithIndex.foreach { case (duration, index) =>
      APIMetrics.apiMetrics.vend.saveMetric(
        userId = resourceUser1.userId, url = url, date = new java.util.Date(), duration = duration,
        userName = "", appName = "sol22", developerEmail = "", consumerId = consumerId,
        implementedByPartialFunction = "sol22", implementedInVersion = "v6.0.0", verb = "GET",
        httpCode = Some(if (index < errors) 500 else 200), correlationId = APIUtil.generateUUID(), responseBody = "",
        sourceIp = "", targetIp = "", forwardedFor = "", apiInstanceId = "", consentReferenceId = "",
        certificateTrust = "", certificateTrustDetail = "", authType = "")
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
      Then("error should be " + UserHasMissingRoles + CanReadAggregateMetrics)
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should be(UserHasMissingRoles + CanReadAggregateMetrics)
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - One row per Consumer") {
    Scenario("Two Consumers made calls, and each gets a row with its own figures", ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanReadAggregateMetrics.toString)
      // A url of this scenario's own keeps every other call on the metric table out of the answer.
      val url = s"/obp/v6.0.0/sol22/${APIUtil.generateUUID()}"
      val busyConsumer = APIUtil.generateUUID()
      val quietConsumer = APIUtil.generateUUID()
      saveCalls(busyConsumer, url, (1 to 20).map(_ * 10L).toList, errors = 3)
      saveCalls(quietConsumer, url, List(100L, 200L, 300L, 400L), errors = 1)
      MetricBatchWriter.flush()

      When("We ask for the calls to that url")
      val response = makeGetRequest(endpoint.GET <@ (user1) <<? List(("url", url)))
      Then("We get one row for each Consumer, the busiest first")
      response.code should equal(200)
      val rows = response.body.extractAs[ConsumerAggregateMetricsJsonV600].consumer_aggregate_metrics
      rows.map(_.consumer_id) should equal(List(busyConsumer, quietConsumer))

      val busy = rows.head
      busy.count shouldBe 20
      busy.error_count shouldBe 3
      busy.average_response_time shouldBe 105.0
      busy.percentile_95_response_time shouldBe 190.0

      val quiet = rows(1)
      quiet.count shouldBe 4
      quiet.error_count shouldBe 1
      quiet.average_response_time shouldBe 250.0
      quiet.percentile_95_response_time shouldBe 400.0

      When("We also filter on one Consumer")
      val oneConsumer = makeGetRequest(endpoint.GET <@ (user1) <<? List(("url", url), ("consumer_id", quietConsumer)))
      Then("We get only that Consumer's row")
      oneConsumer.body.extractAs[ConsumerAggregateMetricsJsonV600].consumer_aggregate_metrics.map(_.consumer_id) should equal(List(quietConsumer))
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
      val tooLongResponse = makeGetRequest(endpoint.GET <@ (user1) <<? List(
        ("from_date", metricsDate((maxDays + 1) * oneDayInMillis))))
      Then("We get a 400 naming the limit")
      tooLongResponse.code should equal(400)
      tooLongResponse.body.extractAs[ErrorMessage].message should startWith(AggregateMetricsDateRangeTooLong)

      When(s"We ask for ${maxDays - 1} days")
      val withinLimit = endpoint.GET <@ (user1) <<? List(
        ("from_date", metricsDate((maxDays - 1) * oneDayInMillis)))
      Then("We get an answer")
      makeGetRequest(withinLimit).code should equal(200)
    }
  }
}

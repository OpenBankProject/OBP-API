/**
Open Bank Project - API
Copyright (C) 2011-2019, TESOBE GmbH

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
TESOBE GmbH
Osloer Strasse 16/17
Berlin 13359, Germany

This product includes software developed at
TESOBE (http://www.tesobe.com/)
*/
package code.api.v4_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.cache.Redis
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{CanUpdateRateLimits, canCreateDynamicEndpoint}
import code.api.util.ErrorMessages.{UserHasMissingRoles, AuthenticatedUserIsRequired}
import code.api.util.{ApiRole, ExampleValue, RateLimitingUtil}
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import code.setup.PropsReset
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import java.time.format.DateTimeFormatter
import java.time.{ZoneId, ZonedDateTime}
import java.util.Date

class RateLimitingTest extends V400ServerSetup with PropsReset {

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object ApiVersion400 extends Tag(ApiVersion.v4_0_0.toString)
  object ApiCallsLimit extends Tag(nameOf(Implementations4_0_0.callsLimit))
  object ApiCreateDynamicEndpoint extends Tag(nameOf(Implementations4_0_0.createDynamicEndpoint))
  
  override def beforeEach() = {
    super.beforeEach()
    setPropsValues("use_consumer_limits"->"true")
    setPropsValues("user_consumer_limit_anonymous_access"->"6000")
  }

  val yesterday = ZonedDateTime.now(ZoneId.of("UTC")).minusDays(1)
  val tomorrow = ZonedDateTime.now(ZoneId.of("UTC")).plusDays(10)
  val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm'Z'")
  
  val fromDate = Date.from(yesterday.toInstant())
  val toDate = Date.from(tomorrow.toInstant())

  val callLimitJsonInitial = CallLimitPostJsonV400(
    from_date = fromDate,
    to_date = toDate,
    api_version = None,
    api_name = None,
    bank_id = None,
    per_second_call_limit = "-1",
    per_minute_call_limit = "-1",
    per_hour_call_limit = "-1",
    per_day_call_limit ="-1",
    per_week_call_limit = "-1",
    per_month_call_limit = "-1"
  )
  val callLimitJsonSecond = callLimitJsonInitial.copy(per_second_call_limit = "1")
  val callLimitJsonMinute = callLimitJsonInitial.copy(per_minute_call_limit = "1")
  val callLimitJsonHour = callLimitJsonInitial.copy(per_hour_call_limit = "1")
  val callLimitJsonWeek = callLimitJsonInitial.copy(per_week_call_limit = "1")
  val callLimitJsonMonth = callLimitJsonInitial.copy(per_month_call_limit = "1")
    

  Feature("Rate Limit - " + ApiCallsLimit + " - " + ApiVersion400) {

    Scenario("We will try to set Rate Limiting per minute for a Consumer - unauthorized access", ApiCallsLimit, ApiVersion400) {
     
      When("We make a request v4.0.0")
      val response400 = setRateLimitingAnonymousAccess(callLimitJsonInitial)
      Then("We should get a 401")
      response400.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response400.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
    Scenario("We will try to set Rate Limiting per minute without a proper Role " + ApiRole.canUpdateRateLimits, ApiCallsLimit, ApiVersion400) {
     
      When("We make a request v4.0.0 without a Role " + ApiRole.canUpdateRateLimits)
      val response400 = setRateLimitingWithoutRole(user1, callLimitJsonInitial)
      Then("We should get a 403")
      response400.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanUpdateRateLimits)
      response400.body.extractAs[ErrorMessage].message should equal (UserHasMissingRoles + CanUpdateRateLimits)
    }
    Scenario("We will try to set Rate Limiting per minute with a proper Role " + ApiRole.canUpdateRateLimits, ApiCallsLimit, ApiVersion400) {
     
      When("We make a request v4.0.0 with a Role " + ApiRole.canUpdateRateLimits)
      val response400 = setRateLimiting(user1, callLimitJsonInitial)
      Then("We should get a 200")
      response400.code should equal(200)
      response400.body.extractAs[CallLimitJsonV400]
    }
    Scenario("We will set Rate Limiting per second for a Consumer", ApiCallsLimit, ApiVersion400) {
     
      When("We make a request v4.0.0 with a Role " + ApiRole.canUpdateRateLimits)
        // Set by another consumer, so this consumer starts the period with no calls made.
        val response01 = setRateLimiting2(user1, callLimitJsonSecond)
        Then("We should get a 200")
        response01.code should equal(200)
        println(s"response01 = $response01")

        When("We make the first call after update")
        val secondStarted = System.nanoTime()
        val response02 = getCurrentUserEndpoint(user1)
        Then("We should get a 200")
        response02.code should equal(200)

        When("We make the second call after update")
        // Redis rounds the counter's TTL to whole seconds, so the one-second window reads as expired about half a second
        // after the first call: a slower run cannot tell whether the limit was applied.
        assume((System.nanoTime() - secondStarted) / 1000000 < 400, "the first call took too long to test a per-second limit")
        val response03 = getCurrentUserEndpoint(user1)
        Then("We should get a 429, as the new limit applies at once")
        response03.code should equal(429)

        // Revert to initial state
        val response04 = setRateLimiting2(user1, callLimitJsonInitial)
        Then("We should get a 200")
        response04.code should equal(200)
    }
    Scenario("We will set Rate Limiting per minute for a Consumer", ApiCallsLimit, ApiVersion400) {
     
      When("We make a request v4.0.0 with a Role " + ApiRole.canUpdateRateLimits)
        // Set by another consumer, so this consumer starts the period with no calls made.
        val response01 = setRateLimiting2(user1, callLimitJsonMinute)
        Then("We should get a 200")
        response01.code should equal(200)

        When("We make the first call after update")
        val response02 = getCurrentUserEndpoint(user1)
        Then("We should get a 200")
        response02.code should equal(200)

        When("We make the second call after update")
        val response03 = getCurrentUserEndpoint(user1)
        Then("We should get a 429, as the new limit applies at once")
        response03.code should equal(429)

        // Revert to initial state
        val response04 = setRateLimiting2(user1, callLimitJsonInitial)
        Then("We should get a 200")
        response04.code should equal(200)
    }
    Scenario("We will set Rate Limiting per hour for a Consumer", ApiCallsLimit, ApiVersion400) {
     
      When("We make a request v4.0.0 with a Role " + ApiRole.canUpdateRateLimits)
        // Set by another consumer, so this consumer starts the period with no calls made.
        val response01 = setRateLimiting2(user1, callLimitJsonHour)
        Then("We should get a 200")
        response01.code should equal(200)

        When("We make the first call after update")
        val response02 = getCurrentUserEndpoint(user1)
        Then("We should get a 200")
        response02.code should equal(200)

        When("We make the second call after update")
        val response03 = getCurrentUserEndpoint(user1)
        Then("We should get a 429, as the new limit applies at once")
        response03.code should equal(429)

        // Revert to initial state
        val response04 = setRateLimiting2(user1, callLimitJsonInitial)
        Then("We should get a 200")
        response04.code should equal(200)
    }
    Scenario("We will set Rate Limiting per week for a Consumer", ApiCallsLimit, ApiVersion400) {
     
      When("We make a request v4.0.0 with a Role " + ApiRole.canUpdateRateLimits)
        // Set by another consumer, so this consumer starts the period with no calls made.
        val response01 = setRateLimiting2(user1, callLimitJsonWeek)
        Then("We should get a 200")
        response01.code should equal(200)

        When("We make the first call after update")
        val response02 = getCurrentUserEndpoint(user1)
        Then("We should get a 200")
        response02.code should equal(200)

        When("We make the second call after update")
        val response03 = getCurrentUserEndpoint(user1)
        Then("We should get a 429, as the new limit applies at once")
        response03.code should equal(429)

        // Revert to initial state
        val response04 = setRateLimiting2(user1, callLimitJsonInitial)
        Then("We should get a 200")
        response04.code should equal(200)
    }
    Scenario("We will set Rate Limiting per month for a Consumer", ApiCallsLimit, ApiVersion400) {
     
      When("We make a request v4.0.0 with a Role " + ApiRole.canUpdateRateLimits)
        // Set by another consumer, so this consumer starts the period with no calls made.
        val response01 = setRateLimiting2(user1, callLimitJsonMonth)
        Then("We should get a 200")
        response01.code should equal(200)

        When("We make the first call after update")
        val response02 = getCurrentUserEndpoint(user1)
        Then("We should get a 200")
        response02.code should equal(200)

        When("We make the second call after update")
        val response03 = getCurrentUserEndpoint(user1)
        Then("We should get a 429, as the new limit applies at once")
        response03.code should equal(429)

        // Revert to initial state
        val response04 = setRateLimiting2(user1, callLimitJsonInitial)
        Then("We should get a 200")
        response04.code should equal(200)
    }
  }

  Feature(s"Dynamic Endpoint: test $ApiCreateDynamicEndpoint version $ApiVersion400 - authorized access - with role - should be success!") {
    Scenario("We will call the endpoint with user credentials", ApiCreateDynamicEndpoint, ApiVersion400) {
     
      When("We make a request v4.0.0")
        val postDynamicEndpointRequestBodyExample = ExampleValue.dynamicEndpointRequestBodyExample
        When("We make a request v4.0.0")
        val request = (v4_0_0_Request / "management" / "dynamic-endpoints").POST<@ (user1)
        Then("We grant the role to the user1")
        Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateDynamicEndpoint.toString)
        val responseWithRole = makePostRequest(request, write(postDynamicEndpointRequestBodyExample))
        Then("We should get a 201")
        responseWithRole.code should equal(201)

        // Set Rate Limiting for the consumer, which a Dynamic Endpoint is held to like any other. Creating the endpoint
        // was this consumer's first call this hour, so two calls an hour leave room for one more.
        val response01 = setRateLimiting2(user1, callLimitJsonHour.copy(per_hour_call_limit = "2"))
        Then("We should get a 200")
        response01.code should equal(200)

        val requestDynamicEndpoint = dynamicEndpoint_Request / "accounts" / "accountId"
        // 1st call dos NOT exceed rate limit
        When("We make the first call after update")
        Then("We should get a 200")
        makeGetRequest(requestDynamicEndpoint.GET <@(user1)).code  should equal(200)
        // 2nd call exceeds rate limit
        When("We make the second call after update")
        Then("We should get a 429, as the new limit applies at once")
        makeGetRequest(requestDynamicEndpoint.GET <@(user1)).code  should equal(429)

        // Revert Rate Limiting to initial state
        val response02 = setRateLimiting2(user1, callLimitJsonInitial)
        Then("We should get a 200")
        response02.code should equal(200)

        // 1st call dos NOT exceed rate limit
        When("We make the first call after update")
        Then("We should get a 200")
        makeGetRequest(requestDynamicEndpoint.GET <@(user1)).code  should equal(200)
        // 2nd call dos NOT exceed rate limit
        When("We make the first call after update")
        Then("We should get a 200")
        makeGetRequest(requestDynamicEndpoint.GET <@(user1)).code  should equal(200)
    }
  }

}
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
package code.api.v7_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{canCreateRateLimits, canDeleteRateLimits, canReadCallLimits, canUpdateRateLimits, canUseGatey}
import code.api.util.ErrorMessages._
import code.api.v6_0_0.V600ServerSetup
import code.entitlement.Entitlement
import code.gatey.{GateyDocs, GateyLimit, GateyLimitValues, GateyLimits}
import com.openbankproject.commons.model.enums.BankAttributeType
import com.openbankproject.commons.model.{BankId, ErrorMessage}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.JsonAST._
import org.json4s.JsonDSL._
import org.json4s.native.JsonMethods.{compact, render}
import org.json4s.{jvalue2extractable, jvalue2monadic}
import org.scalatest.Tag

import java.util.Date
import scala.concurrent.Await
import scala.concurrent.duration._

/**
 * This suite checks the v7.0.0 endpoints OBP-API offers Gatey, the OBP AI Gateway: Get My Gatey Access, with the
 * Role CanUseGatey held at a bank or at SYS (which covers only requests that name no bank), the limits that apply to
 * a caller, and the currency of cost limits; and creating, listing, updating and deleting Gatey limits.
 */
class GateyTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v7_0_0.toString)
  object ApiEndpoint1 extends Tag("getMyGateyAccess")
  object ApiEndpoint2 extends Tag("createGateyLimit")
  object ApiEndpoint3 extends Tag("getGateyLimits")
  object ApiEndpoint4 extends Tag("updateGateyLimit")
  object ApiEndpoint5 extends Tag("deleteGateyLimit")
  object ApiEndpoint6 extends Tag("getScannedApiVersions")
  object ApiEndpoint7 extends Tag("getResourceDocsObp")
  object ApiEndpoint8 extends Tag("getGlossary")

  private val SYS = DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID
  private val day = 24L * 60 * 60 * 1000

  private def v7 = baseRequest / "obp" / "v7.0.0"
  private def access(bankId: String) = v7 / "banks" / bankId / "my" / "gatey-access"
  private def limits(consumerId: String) = v7 / "management" / "consumers" / consumerId / "gatey-limits"

  private def message(response: code.setup.APIResponse) = response.body.extractAs[ErrorMessage].message
  private def consumerId = testConsumer.consumerId
  private def bankId = testBankId1.value

  override def beforeEach(): Unit = {
    super.beforeEach()
    GateyLimit.deleteAllByConsumerId(consumerId)
    GateyDocs.useForTests(None)
  }

  override def afterAll(): Unit = {
    GateyDocs.useForTests(None)
    super.afterAll()
  }

  /** What Gatey publishes: two docs and two Glossary Items inside its namespace, and one of each outside it. */
  private val gateyResourceDocs: String = compact(render(
    ("served_at" -> "https://gatey.example.com/") ~
    ("resource_docs" -> List(
      ("implemented_by" -> ("version" -> "GATEYv1") ~ ("function" -> "getRoot")) ~ ("request_verb" -> "GET") ~
        ("request_url" -> "/gatey/v1/root") ~ ("summary" -> "Get Gatey Root") ~ ("description_markdown" -> "Gatey's name and version.") ~
        ("success_response_body" -> ("name" -> "Gatey")) ~ ("error_response_bodies" -> List("GATEY-10001: No token.")) ~ ("tags" -> List("Gatey")),
      ("implemented_by" -> ("version" -> "GATEYv1") ~ ("function" -> "getCaller")) ~ ("request_verb" -> "GET") ~
        ("request_url" -> "/gatey/v1/caller") ~ ("summary" -> "Get Caller") ~ ("description_markdown" -> "Who is calling."),
      ("implemented_by" -> ("version" -> "GATEYv1") ~ ("function" -> "getBanks")) ~ ("request_verb" -> "GET") ~
        ("request_url" -> "/obp/v7.0.0/banks") ~ ("summary" -> "Not Gatey's") ~ ("description_markdown" -> "Outside Gatey's path.")
    ))))

  private val gateyGlossary: String = compact(render(
    "glossary_items" -> List(
      ("title" -> "Gatey") ~ ("description" -> ("markdown" -> "Gatey, the OBP AI Gateway.")),
      ("title" -> "Gatey: Who Is Calling") ~ ("description" -> ("markdown" -> "From the OBP access token.")),
      ("title" -> "Gatey Access and Limits") ~ ("description" -> ("markdown" -> "Gatey's attempt to replace an OBP-API Item.")),
      ("title" -> "Account Access") ~ ("description" -> ("markdown" -> "Outside Gatey's titles."))
    )))

  /** OBP-API set up to use Gatey, with a copy of Gatey's docs already fetched. */
  private def withGateyDocs(): Unit = {
    setPropsValues("gatey_url" -> "http://127.0.0.1:1", "resource_docs_requires_role" -> "false")
    GateyDocs.useForTests(Some(GateyDocs.parse(gateyResourceDocs, gateyGlossary).fold(problem => fail(problem), copy => copy)))
  }

  private def versionsIn(response: code.setup.APIResponse): List[String] =
    (response.body \ "scanned_api_versions").children.map(version => (version \ "fully_qualified_version").extractAs[String])

  /** A limit made through the provider, current unless dates are given. */
  private def limit(bankId: Option[String], userId: Option[String] = None, from: Date = new Date(System.currentTimeMillis() - day),
                    to: Date = new Date(System.currentTimeMillis() + day)): String =
    GateyLimits.create(consumerId, GateyLimitValues(userId, bankId, GateyLimits.Tokens, None, 100, 1000, 10000, 100000, 2, from, to), "test")
      .openOrThrowException("limit").gateyLimitId

  private def limitBody(unit: String = "tokens", bankId: Option[String] = None, perMinute: Long = 100,
                        from: String = "2026-01-01T00:00:00Z", to: String = "2099-01-01T00:00:00Z"): String =
    compact(render(("bank_id" -> bankId) ~ ("unit" -> unit) ~ ("model_group" -> "cloud") ~ ("per_minute" -> perMinute) ~
      ("per_hour" -> 1000) ~ ("per_day" -> 10000) ~ ("per_month" -> -1) ~ ("max_concurrent_streams" -> 3) ~
      ("from_date" -> from) ~ ("to_date" -> to)))

  private def limitIdsIn(response: code.setup.APIResponse): Set[String] =
    (response.body \ "limits").children.map(item => (item \ "gatey_limit_id").extractAs[String]).toSet

  Feature("Get My Gatey Access") {

    Scenario("a call with no credentials is refused", ApiEndpoint1, VersionOfApi) {
      val response = makeGetRequest(access(bankId).GET)
      response.code should equal(401)
    }

    Scenario("CanUseGatey at a bank covers that bank, and at SYS only requests that name no bank", ApiEndpoint1, VersionOfApi) {
      When("user1 holds no CanUseGatey")
      val without = makeGetRequest(access(bankId).GET <@ (user1))
      without.code should equal(200)
      (without.body \ "can_use_gatey").extractAs[Boolean] should equal(false)
      (without.body \ "consumer_id").extractAs[String] should equal(consumerId)
      (without.body \ "user_id").extractAs[String] should equal(resourceUser1.userId)

      When("user1 holds CanUseGatey at SYS")
      Entitlement.entitlement.vend.addEntitlement(SYS, resourceUser1.userId, canUseGatey.toString)
      (makeGetRequest(access(SYS).GET <@ (user1)).body \ "can_use_gatey").extractAs[Boolean] should equal(true)
      Then("it does not cover a bank")
      (makeGetRequest(access(bankId).GET <@ (user1)).body \ "can_use_gatey").extractAs[Boolean] should equal(false)

      When("user1 also holds CanUseGatey at the bank")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canUseGatey.toString)
      (makeGetRequest(access(bankId).GET <@ (user1)).body \ "can_use_gatey").extractAs[Boolean] should equal(true)
    }

    Scenario("only the limits for this bank, this User and today are given", ApiEndpoint1, VersionOfApi) {
      val everywhere = limit(None)
      val atBank = limit(Some(bankId))
      val atSystem = limit(Some(SYS))
      limit(Some("some-other-bank"))
      limit(None, userId = Some("some-other-user"))
      val forUser1 = limit(None, userId = Some(resourceUser1.userId))
      limit(None, from = new Date(System.currentTimeMillis() - 3 * day), to = new Date(System.currentTimeMillis() - 2 * day))

      limitIdsIn(makeGetRequest(access(bankId).GET <@ (user1))) should equal(Set(everywhere, atBank, forUser1))
      limitIdsIn(makeGetRequest(access(SYS).GET <@ (user1))) should equal(Set(everywhere, atSystem, forUser1))
    }

    Scenario("cost limits are counted in the bank's currency, or EUR", ApiEndpoint1, VersionOfApi) {
      (makeGetRequest(access(SYS).GET <@ (user1)).body \ "cost_currency").extractAs[String] should equal("EUR")
      Await.result(code.bankattribute.BankAttributeX.bankAttributeProvider.vend.createOrUpdateBankAttribute(
        BankId(bankId), None, GateyLimits.CostCurrencyBankAttribute, BankAttributeType.STRING, "usd", Some(true)), 10.seconds)
      (makeGetRequest(access(bankId).GET <@ (user1)).body \ "cost_currency").extractAs[String] should equal("USD")
    }
  }

  Feature("Managing Gatey limits") {

    Scenario("create, list, update and delete a limit, with the rate limit Roles",
      ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, ApiEndpoint5, VersionOfApi) {
      makePostRequest(limits(consumerId).POST, limitBody()).code should equal(401)

      val refused = makePostRequest(limits(consumerId).POST <@ (user1), limitBody())
      refused.code should equal(403)
      message(refused) should include(canCreateRateLimits.toString)

      List(canCreateRateLimits, canReadCallLimits, canUpdateRateLimits, canDeleteRateLimits)
        .foreach(role => Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, role.toString))

      val created = makePostRequest(limits(consumerId).POST <@ (user1), limitBody(bankId = Some(bankId)))
      created.code should equal(201)
      val gateyLimitId = (created.body \ "gatey_limit_id").extractAs[String]
      (created.body \ "bank_id").extractAs[String] should equal(bankId)
      (created.body \ "per_month").extractAs[Long] should equal(-1)

      val listed = makeGetRequest(limits(consumerId).GET <@ (user1))
      listed.code should equal(200)
      (listed.body \ "gatey_limits").children.map(item => (item \ "gatey_limit_id").extractAs[String]) should equal(List(gateyLimitId))

      val updated = makePutRequest((limits(consumerId) / gateyLimitId).PUT <@ (user1), limitBody(unit = "cost", perMinute = 50))
      updated.code should equal(200)
      (updated.body \ "unit").extractAs[String] should equal("cost")
      (updated.body \ "per_minute").extractAs[Long] should equal(50)
      Then("a value left out of the update is removed")
      (updated.body \ "bank_id") should equal(JNothing)

      makeDeleteRequest((limits(consumerId) / gateyLimitId).DELETE <@ (user1)).code should equal(204)
      makeDeleteRequest((limits(consumerId) / gateyLimitId).DELETE <@ (user1)).code should equal(404)
      makePutRequest((limits(consumerId) / gateyLimitId).PUT <@ (user1), limitBody()).code should equal(404)
    }

    Scenario("bad values, an unknown bank and an unknown Consumer are refused", ApiEndpoint2, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateRateLimits.toString)
      def create(body: String) = makePostRequest(limits(consumerId).POST <@ (user1), body)

      val badUnit = create(limitBody(unit = "calls"))
      badUnit.code should equal(400)
      message(badUnit) should include(InvalidGateyLimit)

      val badNumber = create(limitBody(perMinute = -2))
      badNumber.code should equal(400)
      message(badNumber) should include(InvalidGateyLimit)

      val backwards = create(limitBody(from = "2026-02-01T00:00:00Z", to = "2026-01-01T00:00:00Z"))
      backwards.code should equal(400)
      message(backwards) should include(InvalidGateyLimit)

      val unknownBank = create(limitBody(bankId = Some("no-such-bank")))
      unknownBank.code should equal(400)
      message(unknownBank) should include(InvalidGateyLimitBankId)

      create(limitBody(bankId = Some(SYS))).code should equal(201)

      val unknownConsumer = makePostRequest(limits("no-such-consumer").POST <@ (user1), limitBody())
      unknownConsumer.code should equal(404)
    }
  }

  Feature("Gatey's documentation, served in v7.0.0") {

    Scenario("without gatey_url nothing about Gatey appears", ApiEndpoint6, ApiEndpoint7, VersionOfApi) {
      setPropsValues("gatey_url" -> "", "resource_docs_requires_role" -> "false")
      versionsIn(makeGetRequest((v7 / "api" / "versions").GET)) should not contain "GATEYv1"
      makeGetRequest((v7 / "resource-docs" / "GATEYv1" / "obp").GET).code should equal(400)
    }

    Scenario("Gatey's docs are the version GATEYv1, with served_at, and only inside Gatey's path", ApiEndpoint6, ApiEndpoint7, VersionOfApi) {
      withGateyDocs()

      val versions = makeGetRequest((v7 / "api" / "versions").GET)
      versions.code should equal(200)
      versionsIn(versions) should contain allOf ("OBPv7.0.0", "GATEYv1")
      val gatey = (versions.body \ "scanned_api_versions").children.find(version => (version \ "fully_qualified_version").extractAs[String] == "GATEYv1").get
      (gatey \ "served_at").extractAs[String] should equal("https://gatey.example.com")
      (gatey \ "url_prefix").extractAs[String] should equal("gatey")

      val docs = makeGetRequest((v7 / "resource-docs" / "GATEYv1" / "obp").GET)
      docs.code should equal(200)
      (docs.body \ "served_at").extractAs[String] should equal("https://gatey.example.com")
      val operationIds = (docs.body \ "resource_docs").children.map(doc => (doc \ "operation_id").extractAs[String])
      operationIds.toSet should equal(Set("GATEYv1-getRoot", "GATEYv1-getCaller"))
      Then("Gatey's errors are given as Gatey wrote them, without OBP-API's own")
      val root = (docs.body \ "resource_docs").children.find(doc => (doc \ "operation_id").extractAs[String] == "GATEYv1-getRoot").get
      (root \ "error_response_bodies").extract[List[String]] should equal(List("GATEY-10001: No token."))

      val openApi = makeGetRequest((v7 / "resource-docs" / "GATEYv1" / "openapi").GET)
      openApi.code should equal(200)
      ((openApi.body \ "servers")(0) \ "url").extractAs[String] should equal("https://gatey.example.com")
      (openApi.body \ "paths").asInstanceOf[JObject].obj.map(_._1).toSet should equal(Set("/gatey/v1/root", "/gatey/v1/caller"))
    }

    Scenario("other prefixes do not offer Gatey's docs", ApiEndpoint7, VersionOfApi) {
      withGateyDocs()
      makeGetRequest((baseRequest / "obp" / "v6.0.0" / "resource-docs" / "GATEYv1" / "obp").GET).code should equal(400)
      versionsIn(makeGetRequest((baseRequest / "obp" / "v6.0.0" / "api" / "versions").GET)) should not contain "GATEYv1"
    }

    Scenario("Gatey's Glossary Items join the v7.0.0 Glossary, but cannot replace OBP-API's", ApiEndpoint8, VersionOfApi) {
      withGateyDocs()
      val glossary = makeGetRequest((v7 / "api" / "glossary").GET)
      glossary.code should equal(200)
      val titles = (glossary.body \ "glossary_items").children.map(item => (item \ "title").extractAs[String])
      titles should contain allOf ("Gatey", "Gatey: Who Is Calling")
      titles.count(_ == "Gatey Access and Limits") should equal(1)
      titles.count(_ == "Account Access") should equal(1)
      val ours = (glossary.body \ "glossary_items").children.find(item => (item \ "title").extractAs[String] == "Gatey Access and Limits").get
      compact(render(ours)) should not include "attempt to replace"
    }
  }
}

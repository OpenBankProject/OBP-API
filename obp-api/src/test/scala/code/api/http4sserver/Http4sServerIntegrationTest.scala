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

package code.api.http4sserver

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.Http4sTestServer
import code.api.util.APIUtil
import code.setup.{DefaultUsers, OBPReq, ServerSetup, ServerSetupWithTestData}
import code.views.system.AccountAccess
import org.json4s.JsonAST.JObject
import com.openbankproject.commons.util.JsonAliases.parse
import org.scalatest.Tag

import scala.jdk.CollectionConverters._
import scala.concurrent.{ExecutionContext, Future, Await}
import scala.concurrent.duration._

/**
 * Real HTTP4S Server Integration Test
 *
 * This test uses Http4sTestServer (singleton). The HTTP4S server is started once
 * and shared across all test classes.
 *
 * Unlike Http4s700RoutesTest which mocks routes in-process, this test:
 * - Makes real HTTP requests over the network to a running HTTP4S server
 * - Tests the complete server stack including middleware, error handling, etc.
 * - Provides true end-to-end testing of the HTTP4S server implementation
 *
 * The server starts automatically when first accessed and stops on JVM shutdown.
 */

class Http4sServerIntegrationTest extends ServerSetup with DefaultUsers with ServerSetupWithTestData{

  object Http4sServerIntegrationTag extends Tag("Http4sServerIntegration")

  private val http4sServer = Http4sTestServer
  private val baseUrl = s"http://${http4sServer.host}:${http4sServer.port}"

  override def afterAll(): Unit = {
    super.afterAll()
    code.views.system.ViewDefinition.deleteAll()
    AccountAccess.deleteAll()
  }

  private def execOkHttp(req: OBPReq): (Int, String, Map[String, String]) = {
    val (code, body, hdrs) = req.executeRaw()
    (code, body, hdrs.toMultimap.asScala.flatMap { case (k, vs) => vs.asScala.map(v => k -> v) }.toMap)
  }

  private def buildHttp4sReq(path: String, method: String, body: String = "", hdrs: Map[String, String] = Map.empty): OBPReq = {
    val base = OBPReq.url(s"$baseUrl$path").setMethod(method).setBody(body).addHeader("Accept", "*/*")
    hdrs.foldLeft(base) { case (r, (k, v)) => r.addHeader(k, v) }
  }

  private def makeHttp4sRequest(path: String, method: String, body: String = "", hdrs: Map[String, String] = Map.empty): (Int, String) = {
    val (status, responseBody, _) = execOkHttp(buildHttp4sReq(path, method, body, hdrs))
    (status, responseBody)
  }

  private def makeHttp4sGetRequestFull(path: String, reqHeaders: Map[String, String] = Map.empty): (Int, String, Option[String]) = {
    val (status, body, respHdrs) = execOkHttp(buildHttp4sReq(path, "GET", hdrs = reqHeaders))
    val versionServed = respHdrs.find { case (k, _) => k.equalsIgnoreCase("X-OBP-Version-Served") }
      .map(_._2).filter(_.nonEmpty)
    (status, body, versionServed)
  }

  private def makeHttp4sGetRequest(path: String, headers: Map[String, String] = Map.empty): (Int, String) =
    makeHttp4sRequest(path, "GET", hdrs = headers)

  private def makeHttp4sOptionsRequest(path: String): (Int, Map[String, String]) = {
    val (status, _, hdrs) = execOkHttp(buildHttp4sReq(path, "OPTIONS"))
    (status, hdrs)
  }

  Feature("HTTP4S Server Integration - Real Server Tests") {

    Scenario("HTTP4S test server starts successfully", Http4sServerIntegrationTag) {
      Given("HTTP4S test server singleton is accessed")

      Then("Server should be running")
      http4sServer.isRunning should be(true)

      And("Server should be on correct host and port")
      http4sServer.host should equal("127.0.0.1")
      http4sServer.port should equal(APIUtil.getPropsAsIntValue("http4s.test.port", 8087))
    }

    // The point of /status is telling an operator which build is running. It reported the
    // wrong branch and a frozen build time for any build made from a git worktree, so pin
    // what it reports to the stamp the artifact actually carries (scripts/write_git_properties.sh
    // writes it; APIUtil.gitCommit reads the same file from the classpath).
    Scenario("GET /status reports the build stamp this artifact carries", Http4sServerIntegrationTag) {
      Given("HTTP4S test server is running")

      When("We request the status page as JSON")
      val (status, body) = makeHttp4sGetRequest("/status", Map("Accept" -> "application/json"))

      Then("We should get a status response")
      status should (equal(200) or equal(503))

      And("It should carry the commit the running classes were built from")
      val json = parse(body)
      (json \ "git_commit").extractAs[String] should equal(APIUtil.gitCommit)

      And("It should also name the branch, the dirty flag and the build time")
      (json \ "git_branch").extractAs[String] should not be empty
      (json \ "git_build_time").extractAs[String] should not be empty
      List(JBool(true), JBool(false)) should contain(json \ "git_dirty")
    }

    Scenario("Server handles 404 for unknown routes", Http4sServerIntegrationTag) {
      Given("HTTP4S test server is running")

      When("We make a GET request to a non-existent endpoint")
      val (status, _) = makeHttp4sGetRequest("/obp/v5.0.0/this-does-not-exist")

      Then("We should get a 404 response")
      status should equal(404)
    }

    Scenario("Server handles multiple concurrent requests", Http4sServerIntegrationTag) {
      Given("HTTP4S test server is running")

      When("We make multiple concurrent requests to native HTTP4S endpoints")
      implicit val ec: ExecutionContext = ExecutionContext.global
      val futures = (1 to 10).map { _ =>
        Future {
          scala.concurrent.blocking {
            makeHttp4sGetRequest("/obp/v5.1.0/root")
          }
        }
      }

      val results = Await.result(Future.sequence(futures), 60.seconds)

      Then("All requests should succeed")
      results.foreach { case (status, body) =>
        status should equal(200)
        val json = parse(body)
        json \ "version" should not equal JObject(Nil)
      }
    }
  }

  Feature("HTTP4S v7.0.0 Native Endpoints") {

    Scenario("GET /obp/v7.0.0/root returns API info", Http4sServerIntegrationTag) {
      When("We request the root endpoint")
      val (status, body) = makeHttp4sGetRequest("/obp/v7.0.0/root")

      Then("We should get a 200 response")
      status should equal(200)

      And("Response should contain version info")
      val json = parse(body)
      (json \ "version").extractAs[String] should equal("v7.0.0")
      (json \ "git_commit") should not equal JObject(Nil)
    }

    Scenario("GET /obp/v7.0.0/banks returns banks list", Http4sServerIntegrationTag) {
      When("We request banks list")
      val (status, body) = makeHttp4sGetRequest("/obp/v7.0.0/banks")

      Then("We should get a 200 response")
      status should equal(200)

      And("Response should contain banks array")
      val json = parse(body)
      json \ "banks" should not equal JObject(Nil)
    }

    Scenario("GET /obp/v7.0.0/resource-docs/v7.0.0/obp returns resource docs", Http4sServerIntegrationTag) {
      When("We request resource documentation")
      val (status, body) = makeHttp4sGetRequest("/obp/v7.0.0/resource-docs/v7.0.0/obp")

      Then("We should get a 200 response")
      status should equal(200)

      And("Response should contain resource docs array")
      val json = parse(body)
      json \ "resource_docs" should not equal JObject(Nil)
    }

    Scenario("v7.0.0 unmigrated path is served by v6.0.0 via the http4s v7→v6 cascade bridge", Http4sServerIntegrationTag) {
      When("We request an unmigrated v7.0.0 endpoint (/consumers/current exists in v6 but not v7)")
      val (status, body, versionServed) = makeHttp4sGetRequestFull("/obp/v7.0.0/consumers/current")

      Then("We get a proper OBP error response, not a version-not-found 404")
      status should (equal(401) or equal(200) or equal(403))

      And("X-OBP-Version-Served header indicates the cascade target version")
      versionServed should equal(Some("v6.0.0"))

      When("We request a native v7.0.0 endpoint (/root is native to v7; /banks was removed and now cascades to v6)")
      val (_, _, nativeVersionServed) = makeHttp4sGetRequestFull("/obp/v7.0.0/root")

      Then("Native v7 endpoints do not set X-OBP-Version-Served")
      nativeVersionServed should equal(None)
    }
  }

  Feature("HTTP4S v5.0.0 Native Endpoints") {

    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("GET /obp/v5.0.0/root returns API info", Http4sServerIntegrationTag) {
      // When("We request the root endpoint")
      // val (status, body) = makeHttp4sGetRequest("/obp/v5.0.0/root")

      // Then("We should get a 200 response")
      // status should equal(200)

      // And("Response should contain version info")
      // val json = parse(body)
      // (json \ "version").extract[String] should equal("v5.0.0")
      // (json \ "git_commit") should not equal JObject(Nil)
    // }

    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("GET /obp/v5.0.0/banks returns banks list", Http4sServerIntegrationTag) {
      // When("We request banks list")
      // val (status, body) = makeHttp4sGetRequest("/obp/v5.0.0/banks")

      // Then("We should get a 200 response")
      // status should equal(200)

      // And("Response should contain banks array")
      // val json = parse(body)
      // json \ "banks" should not equal JObject(Nil)
    // }

    Scenario("GET /obp/v5.0.0/banks/BANK_ID returns specific bank", Http4sServerIntegrationTag) {
      When("We request a specific bank")
      val (status, body) = makeHttp4sGetRequest(s"/obp/v5.0.0/banks/testBank0")

      Then("We should get a 200 response")
      status should equal(200)

      And("Response should contain bank info")
      val json = parse(body)
      (json \ "id").extractAs[String] should equal(s"testBank0")
    }

    Scenario("GET /obp/v5.0.0/banks/BANK_ID/products returns products", Http4sServerIntegrationTag) {
      When("We request products for a bank")
      val (status, body) = makeHttp4sGetRequest(s"/obp/v5.0.0/banks/testBank0/products")

      Then("We should get a 200 response")
      status should equal(200)

      And("Response should contain products array")
      val json = parse(body)
      json \ "products" should not equal JObject(Nil)
    }

    Scenario("GET /obp/v5.0.0/banks/BANK_ID/products/PRODUCT_CODE returns specific product", Http4sServerIntegrationTag) {
      When("We request a specific product")
      val (_, productsBody) = makeHttp4sGetRequest(s"/obp/v5.0.0/banks/testBank0/products")
      val productsJson = parse(productsBody)
      val products = (productsJson \ "products").children

      if (products.nonEmpty) {
        val productCode = (products.head \ "code").extractAs[String]
        val (status, body) = makeHttp4sGetRequest(s"/obp/v5.0.0/banks/testBank0/products/$productCode")

        Then("We should get a 200 response")
        status should equal(200)

        And("Response should contain product info")
        val json = parse(body)
        (json \ "code").extractAs[String] should equal(productCode)
      } else {
        pending
      }
    }

    // The v6.0.0 product list documents a tags field
    Scenario("GET /obp/v6.0.0/banks/BANK_ID/products returns each product's tags", Http4sServerIntegrationTag) {
      Given("A product of the bank carries tags")
      val productCode = "tagged-product-v600"
      val bankId = com.openbankproject.commons.model.BankId("testBank0")
      code.products.MappedProduct.createOrUpdate(bankId = "testBank0", code = productCode, parentProductCode = None,
        name = "Tagged Product", category = "", family = "", superFamily = "", moreInfoUrl = "",
        termsAndConditionsUrl = "", details = "", description = "",
        licenseId = "some-license", licenseName = "Some License")
      code.products.ProductTagsProvider.setTags(bankId, com.openbankproject.commons.model.ProductCode(productCode), List("savings", "green"))

      When("We request the products of the bank")
      val (status, body) = makeHttp4sGetRequest(s"/obp/v6.0.0/banks/testBank0/products")
      code.products.ProductTagsProvider.setTags(bankId, com.openbankproject.commons.model.ProductCode(productCode), Nil)
      code.products.MappedProduct.delete("testBank0", productCode)

      Then("We should get a 200 response")
      status should equal(200)

      And("That product should list its tags")
      val listed = (parse(body) \ "products").children.find(p => (p \ "product_code").extractAs[String] == productCode)
      listed.map(p => (p \ "tags").extract[List[String]]) should equal(Some(List("green", "savings")))
    }

    // public products show their tags to callers who are not logged in
    Scenario("GET /obp/v6.0.0/banks/BANK_ID/products/PRODUCT_CODE/tags works without a login", Http4sServerIntegrationTag) {
      Given("A product of the bank carries tags and products are public by default")
      val productCode = "tagged-product-anon-v600"
      val bankId = com.openbankproject.commons.model.BankId("testBank0")
      code.products.MappedProduct.createOrUpdate(bankId = "testBank0", code = productCode, parentProductCode = None,
        name = "Tagged Product", category = "", family = "", superFamily = "", moreInfoUrl = "",
        termsAndConditionsUrl = "", details = "", description = "",
        licenseId = "some-license", licenseName = "Some License")
      code.products.ProductTagsProvider.setTags(bankId, com.openbankproject.commons.model.ProductCode(productCode), List("savings"))

      When("An anonymous caller asks for the product's tags")
      val (status, body) = makeHttp4sGetRequest(s"/obp/v6.0.0/banks/testBank0/products/$productCode/tags")
      code.products.ProductTagsProvider.setTags(bankId, com.openbankproject.commons.model.ProductCode(productCode), Nil)
      code.products.MappedProduct.delete("testBank0", productCode)

      Then("We should get a 200 response with the tags")
      status should equal(200)
      body should include("savings")
    }
  }

  Feature("HTTP4S version-cascade fallback") {

    Scenario("v5.0.0 non-native endpoint is served via http4s cascade", Http4sServerIntegrationTag) {
      Given("HTTP4S test server is running")

      When("We make a GET request to a v5.0.0 endpoint not natively declared in Http4s500")
      val (status, _) = makeHttp4sGetRequest("/obp/v5.0.0/users/current")

      Then("We should get a 401 response (authentication required)")
      status should equal(401)
      info("This endpoint requires authentication - 401 is correct behavior")
    }

    Scenario("v3.1.0 /banks cascade chain handles the request without a server error", Http4sServerIntegrationTag) {
      Given("HTTP4S test server is running")

      When("We make a GET request to /obp/v3.1.0/banks")
      val (status, _) = makeHttp4sGetRequest("/obp/v3.1.0/banks")

      Then("We should not get a server error — the cascade chain is functional")
      // May return 200 (via v1.2.1 cascade) or 404 (if older version gates are disabled),
      // but the cascade chain itself must not produce a 5xx.
      status should be < 500
    }
  }

  // ─── CORS preflight ──────────────────────────────────────────────────────────

  Feature("HTTP4S CORS preflight") {

    Scenario("OPTIONS /obp/v7.0.0/banks returns 204 with CORS headers", Http4sServerIntegrationTag) {
      When("OPTIONS /obp/v7.0.0/banks — a browser preflight request")
      val (statusCode, headers) = makeHttp4sOptionsRequest("/obp/v7.0.0/banks")

      Then("Response is 204 No Content")
      statusCode should equal(204)

      And("All required CORS headers are present")
      headers.find { case (k, _) => k.equalsIgnoreCase("Access-Control-Allow-Origin") }
        .map(_._2) should equal(Some("*"))
      headers.exists { case (k, _) => k.equalsIgnoreCase("Access-Control-Allow-Methods") } should be(true)
      headers.exists { case (k, _) => k.equalsIgnoreCase("Access-Control-Allow-Headers") } should be(true)
      headers.exists { case (k, _) => k.equalsIgnoreCase("Access-Control-Allow-Credentials") } should be(true)
    }

  }

  // ─── Standard response headers ───────────────────────────────────────────────

  // Http4sApp.httpApp adds these to every response it sends. Http4s700RoutesTest applies
  // Http4sStandardHeaders itself, so only a request through the running server shows that
  // httpApp really does, whichever route or error path produced the response.
  private val standardResponseHeaders: List[(String, String)] = List(
    "X-Frame-Options" -> "DENY",
    "X-Content-Type-Options" -> "nosniff",
    "Cache-Control" -> "no-cache, private, no-store",
    "Pragma" -> "no-cache"
  )

  private def headerValue(headers: Map[String, String], name: String): Option[String] =
    headers.find { case (key, _) => key.equalsIgnoreCase(name) }.map(_._2)

  Feature("HTTP4S standard response headers") {

    val requests = List(
      ("an older API version", "/obp/v5.1.0/root", 200),
      ("a current API version", "/obp/v6.0.0/root", 200),
      ("an unknown path (JSON 404)", "/obp/v6.0.0/this-does-not-exist", 404),
      ("an unauthenticated call to an endpoint that needs a User (401)", "/obp/v6.0.0/users/current", 401),
      ("the Kubernetes probe /health", "/health", 200),
      ("the Kubernetes probe /alive", "/alive", 200)
    )

    requests.foreach { case (description, path, expectedStatus) =>
      Scenario(s"Every standard header is sent for $description", Http4sServerIntegrationTag) {
        When(s"GET $path")
        val (status, _, headers) = execOkHttp(buildHttp4sReq(path, "GET"))

        Then(s"The status is $expectedStatus")
        status should equal(expectedStatus)

        And("Every standard header is present with its value")
        standardResponseHeaders.foreach { case (name, value) =>
          withClue(s"$name on $path: ") { headerValue(headers, name) should equal(Some(value)) }
        }
        headerValue(headers, "Correlation-Id").getOrElse("") should not be empty
      }
    }

    // Kubernetes decides whether a pod is alive from these two responses, so pin them exactly.
    Scenario("The Kubernetes probes keep their status, body and content type", Http4sServerIntegrationTag) {
      When("GET /health")
      val (healthStatus, healthBody, healthHeaders) = execOkHttp(buildHttp4sReq("/health", "GET"))
      Then("It answers 200 {\"status\":\"ok\"} as JSON")
      healthStatus should equal(200)
      healthBody should equal("""{"status":"ok"}""")
      headerValue(healthHeaders, "Content-Type").getOrElse("") should startWith("application/json")

      When("GET /alive")
      val (aliveStatus, aliveBody, aliveHeaders) = execOkHttp(buildHttp4sReq("/alive", "GET"))
      Then("It answers 200 true as JSON")
      aliveStatus should equal(200)
      aliveBody should equal("true")
      headerValue(aliveHeaders, "Content-Type").getOrElse("") should startWith("application/json")
    }
  }
}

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

package code.bankconnectors

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.canGetConnectorEndpoint
import code.api.util.ErrorMessages.{AdapterUnknownError, AuthenticatedUserIsRequired, InvalidJsonFormat, InvalidUri, NotImplemented, UserHasMissingRoles}
import code.entitlement.Entitlement
import code.setup.{APIResponse, ServerSetupWithTestData}
import com.openbankproject.commons.model.ErrorMessage
import org.json4s._
import com.openbankproject.commons.util.JsonAliases.compactRender
import org.scalatest.Tag

import scala.util.Try

/**
 * `POST /connector/METHOD_NAME`, served while `connector.name.export.as.endpoints` is set. Most tests export
 * the mapped connector, the connector the test server runs on. The stored procedure tests run without a stored
 * procedure database: they check that every stored procedure method can be reached through the endpoint, and
 * that a failing stored procedure call comes back with the adapter's error.
 */
class ConnectorEndpointsTest extends ServerSetupWithTestData {

  object ConnectorEndpointsTag extends Tag("ConnectorEndpoints")

  private val outboundAdapterCallContext = """"outboundAdapterCallContext": {"correlationId": "connector-endpoints-test"}"""
  private val getBanksBody = s"""{$outboundAdapterCallContext}"""
  private def getBankBody(bankId: String) = s"""{$outboundAdapterCallContext, "bankId": {"value": "$bankId"}}"""

  private def exportMappedConnector(): Unit = {
    setPropsValues(ConnectorEndpoints.exportPropName -> "mapped")
  }

  private val storedProcedureConnectorName = "stored_procedure_vDec2019"

  private def exportStoredProcedureConnector(): Unit = {
    setPropsValues(ConnectorEndpoints.exportPropName -> storedProcedureConnectorName)
  }

  private def grantRole(): Unit =
    Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canGetConnectorEndpoint.toString)

  private def callAsUser1(methodName: String, body: String): APIResponse =
    makePostRequest((baseRequest / "connector" / methodName).POST <@ user1, body)

  private def message(response: APIResponse): String = response.body.extractAs[ErrorMessage].message

  Feature("POST /connector/METHOD_NAME") {

    Scenario("is not served when connector.name.export.as.endpoints is not set", ConnectorEndpointsTag) {
      Given("a logged-in user holding the role, and the prop not set")
      grantRole()

      When("the user calls getBanks")
      val response = callAsUser1("getBanks", getBanksBody)

      Then("the request is not found")
      response.code should equal(404)
      message(response) should startWith(InvalidUri)
    }

    Scenario("refuses a caller who is not logged in", ConnectorEndpointsTag) {
      exportMappedConnector()
      val response = makePostRequest((baseRequest / "connector" / "getBanks").POST, getBanksBody)
      response.code should equal(401)
      message(response) should equal(AuthenticatedUserIsRequired)
    }

    Scenario("refuses a caller without the CanGetConnectorEndpoint role", ConnectorEndpointsTag) {
      exportMappedConnector()
      val response = callAsUser1("getBanks", getBanksBody)
      response.code should equal(403)
      message(response) should equal(UserHasMissingRoles + canGetConnectorEndpoint)
    }

    Scenario("calls getBanks on the mapped connector", ConnectorEndpointsTag) {
      Given("the mapped connector exported and a user holding the role")
      exportMappedConnector()
      grantRole()

      When("the user calls getBanks")
      val response = callAsUser1("getBanks", getBanksBody)

      Then("the connector's banks come back under data")
      response.code should equal(200)
      (response.body \ "inboundAdapterCallContext") should not equal JNothing
      (response.body \ "status") should not equal JNothing
      val data = response.body \ "data"
      data shouldBe a[JArray]
      data.asInstanceOf[JArray].arr should not be empty
      compactRender(data) should include(testBankId1.value)
    }

    Scenario("passes the fields of the OutBound body to the connector method", ConnectorEndpointsTag) {
      exportMappedConnector()
      grantRole()
      val response = callAsUser1("getBank", getBankBody(testBankId1.value))
      response.code should equal(200)
      compactRender(response.body \ "data") should include(testBankId1.value)
    }

    Scenario("reports an empty connector result as an error, not as not found", ConnectorEndpointsTag) {
      exportMappedConnector()
      grantRole()
      val response = callAsUser1("getBank", getBankBody("no-such-bank-for-connector-endpoints"))
      response.code should equal(400)
    }

    Scenario("returns the connector's own failure message", ConnectorEndpointsTag) {
      Given("a method the mapped connector does not implement, which fails with OBP-10010")
      exportMappedConnector()
      grantRole()
      val body = s"""{$outboundAdapterCallContext, "customerId": "some-customer", "accountId": "some-account"}"""

      When("the user calls it")
      val response = callAsUser1("getCustomerAccountLink", body)

      Then("the connector's message comes back, not a 404")
      response.code should equal(400)
      message(response) should startWith(NotImplemented)
      message(response) should include("getCustomerAccountLink")
    }

    Scenario("does not serve a method the connector does not have", ConnectorEndpointsTag) {
      exportMappedConnector()
      grantRole()
      val response = callAsUser1("noSuchConnectorMethod", getBanksBody)
      response.code should equal(404)
      message(response) should startWith(InvalidUri)
    }

    Scenario("does not serve a method when the body lacks a field the method needs", ConnectorEndpointsTag) {
      exportMappedConnector()
      grantRole()
      val response = callAsUser1("getBank", getBanksBody)
      response.code should equal(404)
    }

    Scenario("serves POST only", ConnectorEndpointsTag) {
      Given("the mapped connector exported and a user holding the role")
      exportMappedConnector()
      grantRole()

      When("the user sends the getBanks body with PUT")
      val response = makePutRequest((baseRequest / "connector" / "getBanks").PUT <@ user1, getBanksBody)

      Then("the request is not found, and the connector is not called")
      response.code should equal(404)
      message(response) should startWith(InvalidUri)
    }

    Scenario("refuses a body that is not JSON", ConnectorEndpointsTag) {
      exportMappedConnector()
      grantRole()
      val response = callAsUser1("getBanks", "this is not json")
      response.code should equal(400)
      message(response) should startWith(InvalidJsonFormat)
    }
  }

  Feature("POST /connector/METHOD_NAME with the stored procedure connector exported") {

    Scenario("returns the adapter's error when the stored procedure call fails", ConnectorEndpointsTag) {
      Given("the stored procedure connector exported, with no stored procedure database configured, and internal errors displayed")
      exportStoredProcedureConnector()
      setPropsValues("display_internal_errors" -> "true")
      grantRole()

      When("the user calls getBanks")
      val response = callAsUser1("getBanks", getBanksBody)

      Then("the connector's OBP-60013 comes back with its details, not a 404")
      response.code should equal(400)
      // With internal errors displayed the whole failure chain is returned, so OBP-60013 is part of it.
      message(response) should include(AdapterUnknownError)
      message(response) should include("stored_procedure_connector")
    }

    Scenario("returns the adapter's error without the backend's message when internal errors are not displayed", ConnectorEndpointsTag) {
      Given("the stored procedure connector exported, with no stored procedure database configured")
      exportStoredProcedureConnector()
      setPropsValues("display_internal_errors" -> "false")
      grantRole()

      When("the user calls getBanks")
      val response = callAsUser1("getBanks", getBanksBody)

      Then("the connector's OBP-60013 comes back without the backend's message")
      response.code should equal(400)
      message(response) should startWith(AdapterUnknownError)
      message(response) should not include ("stored_procedure_connector")
    }

    Scenario("every stored procedure method can be called with its example OutBound message", ConnectorEndpointsTag) {
      Given("the message docs of the stored procedure connector")
      val connector = ConnectorEndpoints.exportedConnector(storedProcedureConnectorName)
      val allDocs = code.bankconnectors.storedprocedure.StoredProcedureConnector_vDec2019.messageDocs.toList
      // A few docs show a simplified example class (OutBound...Doc) instead of the message the connector reads.
      val (docOnlyExamples, docs) = allDocs.partition(_.exampleOutboundMessage.getClass.getSimpleName.endsWith("Doc"))
      docs should not be empty

      When("each example OutBound message is sent as the body for its method")
      val problems = docs.flatMap { doc =>
        val methodName = doc.process.stripPrefix("obp.")
        val json = Extraction.decompose(doc.exampleOutboundMessage)
        val outBoundType = doc.exampleOutboundMessage.getClass
        if (ConnectorEndpoints.outBoundClassName(methodName) != outBoundType.getName)
          Some(s"$methodName: the example is a ${outBoundType.getName}")
        else if (connector.getMethod(methodName, json).isEmpty)
          Some(s"$methodName: no connector method matches the example body")
        else Try(ConnectorEndpoints.extractOutBound(outBoundType, json)).failed.toOption
          .map(e => s"$methodName: the example body is not read as ${outBoundType.getSimpleName}: ${e.getMessage}")
      }

      Then("every one finds its connector method and is read as that method's OutBound message")
      info(s"${docs.size} stored procedure methods checked; skipped, their example is documentation only: " +
        docOnlyExamples.map(_.process).mkString(", "))
      problems shouldBe empty
    }
  }
}

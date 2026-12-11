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

package code.api.v4_0_0

import org.json4s._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole
import code.api.util.ErrorMessages.{AttributeNotFound, UserHasMissingRoles, AuthenticatedUserIsRequired}
import code.entitlement.Entitlement
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class AttributeDefinitionCardTest extends V400ServerSetup {
  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.createOrUpdateCardAttributeDefinition))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.getCardAttributeDefinition))
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.deleteCardAttributeDefinition))

  
  lazy val bankId = randomBankId
  lazy val putJson = SwaggerDefinitionsJSON.cardAttributeDefinitionJsonV400

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "attribute-definitions" / "card").PUT
      val response400 = makePutRequest(request400, write(putJson))
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extract[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint2 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "attribute-definitions" / "card").GET
      val response400 = makeGetRequest(request400)
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extract[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint3 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint3, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "attribute-definitions"
        / "ATTRIBUTE_DEFINITION_ID" / "card").DELETE
      val response400 = makeDeleteRequest(request400)
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extract[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - authorized access- missing role") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "attribute-definitions" / "card").PUT <@ (user1)
      val response400 = makePutRequest(request400, write(putJson))
      Then("We should get a 403")
      response400.code should equal(403)
      response400.body.extract[ErrorMessage].message.toString contains (UserHasMissingRoles) should be (true)
    }
  }
  Feature(s"test $ApiEndpoint2 version $VersionOfApi - authorized access- missing role") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint2, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "attribute-definitions" / "card").GET <@ (user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 403")
      response400.code should equal(403)
      response400.body.extract[ErrorMessage].message.toString contains (UserHasMissingRoles) should be (true)
    }
  }
  Feature(s"test $ApiEndpoint3 version $VersionOfApi - authorized access- missing role") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint3, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "attribute-definitions"
        / "ATTRIBUTE_DEFINITION_ID" / "card").DELETE <@ (user1)
      val response400 = makeDeleteRequest(request400)
      Then("We should get a 403")
      response400.code should equal(403)
      response400.body.extract[ErrorMessage].message.toString contains (UserHasMissingRoles) should be (true)
    }
  }

  Feature(s"test $ApiEndpoint2 and $ApiEndpoint3 version $VersionOfApi - another bank's definition") {
    Scenario("A definition of one bank can be neither seen nor deleted through another bank", ApiEndpoint2, ApiEndpoint3, VersionOfApi) {
      val ownBankId = testBankId1.value
      val otherBankId = testBankId2.value
      Entitlement.entitlement.vend.addEntitlement(ownBankId, resourceUser1.userId, ApiRole.canCreateCardAttributeDefinitionAtOneBank.toString)
      Entitlement.entitlement.vend.addEntitlement(otherBankId, resourceUser1.userId, ApiRole.canGetCardAttributeDefinitionAtOneBank.toString)
      Entitlement.entitlement.vend.addEntitlement(otherBankId, resourceUser1.userId, ApiRole.canDeleteCardAttributeDefinitionAtOneBank.toString)
      Given("A card attribute definition at one bank")
      val putRequest = (v4_0_0_Request / "banks" / ownBankId / "attribute-definitions" / "card").PUT <@ (user1)
      val putResponse = makePutRequest(putRequest, write(putJson))
      putResponse.code should equal(201)
      val definitionId = putResponse.body.extract[AttributeDefinitionResponseJsonV400].attribute_definition_id

      When("We list the card attribute definitions of another bank")
      val getRequest = (v4_0_0_Request / "banks" / otherBankId / "attribute-definitions" / "card").GET <@ (user1)
      val getResponse = makeGetRequest(getRequest)
      Then("The definition is not listed")
      getResponse.code should equal(200)
      getResponse.body.extract[AttributeDefinitionsResponseJsonV400].attributes.map(_.attribute_definition_id) should not contain (definitionId)

      When("We delete it through the other bank")
      val deleteRequest = (v4_0_0_Request / "banks" / otherBankId / "attribute-definitions" / definitionId / "card").DELETE <@ (user1)
      val deleteResponse = makeDeleteRequest(deleteRequest)
      Then("We should get a 404 and the definition is kept")
      deleteResponse.code should equal(404)
      deleteResponse.body.extract[ErrorMessage].message should equal(AttributeNotFound)
      code.api.attributedefinition.AttributeDefinition.find(
        net.liftweb.mapper.By(code.api.attributedefinition.AttributeDefinition.AttributeDefinitionId, definitionId)
      ).isDefined should be (true)
    }
  }

}

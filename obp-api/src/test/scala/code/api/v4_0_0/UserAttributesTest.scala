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

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.ErrorMessages._
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import code.users.UserAttribute
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag


class UserAttributesTest extends V400ServerSetup {
  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.createMyPersonalUserAttribute))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.getMyPersonalUserAttributes))
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.updateMyPersonalUserAttribute))


  lazy val bankId = testBankId1.value
  lazy val accountId = testAccountId1.value
  lazy val batteryLevel = "BATTERY_LEVEL"
  lazy val postUserAttributeJsonV400 = SwaggerDefinitionsJSON.userAttributeJsonV400.copy(name = batteryLevel)
  lazy val putUserAttributeJsonV400 = SwaggerDefinitionsJSON.userAttributeJsonV400.copy(name = "ROLE_2")

  

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "my" / "user" / "attributes").POST
      val response400 = makePostRequest(request400, write(postUserAttributeJsonV400))
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - authorized access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint2, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "my" / "user" / "attributes").POST <@ (user1)
      val response400 = makePostRequest(request400, write(postUserAttributeJsonV400))
      Then("We should get a 201")
      response400.code should equal(201)
      val jsonResponse = response400.body.extractAs[UserAttributeResponseJsonV400]
      jsonResponse.name should be (batteryLevel)
    }
  }


  Feature(s"test $ApiEndpoint2 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "my" / "user" / "attributes").GET
      val response400 = makePostRequest(request400, write(postUserAttributeJsonV400))
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint2 version $VersionOfApi - authorized access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint1, ApiEndpoint2, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "my" / "user" / "attributes").POST <@ (user1)
      val response400 = makePostRequest(request400, write(postUserAttributeJsonV400))
      Then("We should get a 201")
      response400.code should equal(201)
      When("We make a request v4.0.0")
      val getRequest400 = (v4_0_0_Request / "my" / "user" / "attributes").GET <@ (user1)
      val getResponse400 = makeGetRequest(getRequest400)
      Then("We should get a 200")
      getResponse400.code should equal(200)
      val jsonResponse = getResponse400.body.extractAs[UserAttributesResponseJson]
      jsonResponse.user_attributes.exists(_.name == batteryLevel) should be (true)
    }
  }



  Feature(s"test $ApiEndpoint3 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint3, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "my" / "user" / "attributes" / "USER_ATTRIBUTE_ID").PUT
      val response400 = makePutRequest(request400, write(putUserAttributeJsonV400))
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint3 version $VersionOfApi - authorized access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint1, ApiEndpoint2, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "my" / "user" / "attributes").POST <@ (user1)
      val response400 = makePostRequest(request400, write(postUserAttributeJsonV400))
      Then("We should get a 201")
      response400.code should equal(201)
      
      When("We make a request v4.0.0")
      val getRequest400 = (v4_0_0_Request / "my" / "user" / "attributes").GET <@ (user1)
      val getResponse400 = makeGetRequest(getRequest400)
      Then("We should get a 200")
      getResponse400.code should equal(200)
      val jsonResponse = getResponse400.body.extractAs[UserAttributesResponseJson]
      jsonResponse.user_attributes.exists(_.name == batteryLevel) should be (true)

      When("We make a request v4.0.0")
      val userAttributeId = response400.body.extractAs[UserAttributeResponseJsonV400].user_attribute_id
      val putRequest400 = (v4_0_0_Request / "my" / "user" / "attributes" / userAttributeId).PUT <@ (user1)
      val putResponse400 = makePutRequest(putRequest400, write(putUserAttributeJsonV400))
      Then("We should get a 200")
      putResponse400.code should equal(200)
      putResponse400.body.extractAs[UserAttributeResponseJsonV400].name equals  ("ROLE_2")
    }
  }
  // Another user's attribute id must be refused as not found, not updated and reassigned to the caller
  Feature(s"test $ApiEndpoint3 version $VersionOfApi - another user's attribute") {
    Scenario("We will update an attribute of another user", ApiEndpoint1, ApiEndpoint3, VersionOfApi) {
      When("user1 creates a personal attribute")
      val request400 = (v4_0_0_Request / "my" / "user" / "attributes").POST <@ (user1)
      val response400 = makePostRequest(request400, write(postUserAttributeJsonV400))
      response400.code should equal(201)
      val userAttributeId = response400.body.extractAs[UserAttributeResponseJsonV400].user_attribute_id

      When("user2 tries to update it")
      val putRequest400 = (v4_0_0_Request / "my" / "user" / "attributes" / userAttributeId).PUT <@ (user2)
      val putResponse400 = makePutRequest(putRequest400, write(putUserAttributeJsonV400))
      Then("We should get a 404")
      putResponse400.code should equal(404)
      putResponse400.body.extractAs[ErrorMessage].message should equal(UserAttributeNotFound)

      Then("user1 still has the attribute, unchanged")
      val getRequest400 = (v4_0_0_Request / "my" / "user" / "attributes").GET <@ (user1)
      val getResponse400 = makeGetRequest(getRequest400)
      getResponse400.body.extractAs[UserAttributesResponseJson].user_attributes
        .exists(a => a.user_attribute_id == userAttributeId && a.name == batteryLevel) should be (true)
    }
  }

}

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
import code.api.util.ApiRole.{CanCreateUserCustomerLink, CanDeleteUserCustomerLink, CanGetUserCustomerLink}
import code.api.util.ErrorMessages.{ApplicationNotIdentified, UserHasMissingRoles, AuthenticatedUserIsRequired, UserCustomerLinkNotFound, CustomerNotFoundByCustomerId}
import code.api.v2_0_0.UserCustomerLinksJson
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import code.usercustomerlinks.UserCustomerLink
import java.util.Date
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class UserCustomerLinkTest extends V400ServerSetup {
  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.getUserCustomerLinksByUserId))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.deleteUserCustomerLink))
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.getUserCustomerLinksByCustomerId))
  object ApiEndpoint4 extends Tag(nameOf(Implementations4_0_0.createUserCustomerLinks))

  lazy val bankId = randomBankId
  lazy val firstUserId = resourceUser1.userId



  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "user_customer_links" / "users" / firstUserId ).GET
      val response400 = makeGetRequest(request400)
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Authorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "user_customer_links" / "users" / firstUserId).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 403")
      response400.code should equal(403)
      val errorMessage = response400.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (CanGetUserCustomerLink.toString()) should be (true)
    }
  }

  Feature(s"test $ApiEndpoint3 version $VersionOfApi - Unauthorized access") {
    lazy val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "user_customer_links" / "customers" / customerId ).GET
      val response400 = makeGetRequest(request400)
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint3 version $VersionOfApi - Authorized access") {
    lazy val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "user_customer_links" / "customers" / customerId).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 403")
      response400.code should equal(403)
      val errorMessage = response400.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (CanGetUserCustomerLink.toString()) should be (true)
    }
  }


  Feature(s"test $ApiEndpoint2 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "user_customer_links" / "USER_CUSTOMER_LINK_ID").DELETE
      val response400 = makeDeleteRequest(request400)
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint2 version $VersionOfApi - Authorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "user_customer_links" / "USER_CUSTOMER_LINK_ID").DELETE <@(user1)
      val response400 = makeDeleteRequest(request400)
      Then("We should get a 403")
      response400.code should equal(403)
      val errorMessage = response400.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (CanDeleteUserCustomerLink.toString()) should be (true)
    }
  }


  Feature(s"test $ApiEndpoint4 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
      lazy val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
      lazy val postJson = SwaggerDefinitionsJSON.createUserCustomerLinkJson
        .copy(user_id = firstUserId, customer_id = customerId)
      When("We make a request v4.0.0")
      val createRequest = (v4_0_0_Request / "banks" / bankId / "user_customer_links" ).POST
      val createResponse = makePostRequest(createRequest, write(postJson))
      Then("We should get a 401")
      createResponse.code should equal(401)
      createResponse.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint4 version $VersionOfApi - Authorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
      lazy val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
      lazy val postJson = SwaggerDefinitionsJSON.createUserCustomerLinkJson
        .copy(user_id = firstUserId, customer_id = customerId)
      When("We make a request v4.0.0")
      val createRequest = (v4_0_0_Request / "banks" / bankId / "user_customer_links" ).POST <@(user1)
      val createResponse = makePostRequest(createRequest, write(postJson))
      Then("We should get a 403")
      createResponse.code should equal(403)
      val errorMessage = createResponse.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
    }
  }
  Feature(s"test $ApiEndpoint1, $ApiEndpoint2, $ApiEndpoint4 version $VersionOfApi - All good") {
    lazy val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
    lazy val postJson = SwaggerDefinitionsJSON.createUserCustomerLinkJson
      .copy(user_id = firstUserId, customer_id = customerId)

    Scenario("We will call the endpoints", ApiEndpoint1, ApiEndpoint2, ApiEndpoint4, VersionOfApi) {

      // 1st Get User Customer Link
      Entitlement.entitlement.vend.addEntitlement(bankId, firstUserId, CanGetUserCustomerLink.toString())
      val getRequest = (v4_0_0_Request / "banks" / bankId / "user_customer_links" / "users" / firstUserId).GET <@(user1)
      val getResponse = makeGetRequest(getRequest)
      Then("We should get a 200")
      getResponse.code should equal(200)
      val initialSize = getResponse.body.extractAs[UserCustomerLinksJson]
        .user_customer_links.size

      // Create User Customer Link
      Entitlement.entitlement.vend.addEntitlement(bankId, firstUserId, CanCreateUserCustomerLink.toString())
      val createRequest = (v4_0_0_Request / "banks" / bankId / "user_customer_links" ).POST <@(user1)
      val createResponse = makePostRequest(createRequest, write(postJson))
      Then("We should get a 201")
      createResponse.code should equal(201)

      // 2nd Get User Customer Link
      val user_customer_link_id = makeGetRequest(getRequest).body.extractAs[UserCustomerLinksJson]
        .user_customer_links.headOption.map(_.user_customer_link_id).getOrElse("")

      // Delete User Customer Link
      Entitlement.entitlement.vend.addEntitlement(bankId, firstUserId, CanDeleteUserCustomerLink.toString())
      val deleteRequest = (v4_0_0_Request / "banks" / bankId / "user_customer_links" / user_customer_link_id).DELETE <@(user1)
      val deleteResponse = makeDeleteRequest(deleteRequest)
      Then("We should get a 200")
      deleteResponse.code should equal(200)

      // 2nd Delete User Customer Link call should fail due to already deleted row in a table
      makeDeleteRequest(deleteRequest).code should equal(404)

      // 3rd Get User Customer Link
      makeGetRequest(getRequest).body.extractAs[UserCustomerLinksJson]
        .user_customer_links.size should equal(initialSize)

    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Only links at the bank in the path") {
    Scenario("A user linked to customers at two banks is looked up at one bank", ApiEndpoint1, VersionOfApi) {
      val targetUserId = resourceUser2.userId
      val customerAtBank1 = createAndGetCustomerIdViaEndpoint(testBankId1.value, resourceUser1.userId)
      val customerAtBank2 = createAndGetCustomerIdViaEndpoint(testBankId2.value, resourceUser1.userId)
      UserCustomerLink.userCustomerLink.vend.getOCreateUserCustomerLink(targetUserId, customerAtBank1, new Date(), true)
      UserCustomerLink.userCustomerLink.vend.getOCreateUserCustomerLink(targetUserId, customerAtBank2, new Date(), true)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, CanGetUserCustomerLink.toString())

      When("We ask bank 1 for the user's links")
      val request400 = (v4_0_0_Request / "banks" / testBankId1.value / "user_customer_links" / "users" / targetUserId).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 200 with only the link to bank 1's customer")
      response400.code should equal(200)
      val customerIds = response400.body.extractAs[UserCustomerLinksJson].user_customer_links.map(_.customer_id)
      customerIds should contain(customerAtBank1)
      customerIds should not contain customerAtBank2
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - Only links at the bank in the path") {
    Scenario("A link to bank 2's customer is deleted through bank 1", ApiEndpoint2, VersionOfApi) {
      val customerAtBank2 = createAndGetCustomerIdViaEndpoint(testBankId2.value, resourceUser1.userId)
      val link = UserCustomerLink.userCustomerLink.vend
        .getOCreateUserCustomerLink(resourceUser2.userId, customerAtBank2, new Date(), true).openOrThrowException("link")
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, CanDeleteUserCustomerLink.toString())

      When("We delete the link through bank 1")
      val request400 = (v4_0_0_Request / "banks" / testBankId1.value / "user_customer_links" / link.userCustomerLinkId).DELETE <@(user1)
      val response400 = makeDeleteRequest(request400)
      Then("We should get a 404 and the link should still exist")
      response400.code should equal(404)
      response400.body.extractAs[ErrorMessage].message should startWith(UserCustomerLinkNotFound)
      UserCustomerLink.userCustomerLink.vend.getUserCustomerLinkByUserCustomerLinkId(link.userCustomerLinkId).isDefined should be (true)
    }
  }

  feature(s"test $ApiEndpoint3 version $VersionOfApi - Only customers of the bank in the path") {
    scenario("Bank 2's customer is looked up through bank 1", ApiEndpoint3, VersionOfApi) {
      val customerAtBank2 = createAndGetCustomerIdViaEndpoint(testBankId2.value, resourceUser1.userId)
      UserCustomerLink.userCustomerLink.vend.getOCreateUserCustomerLink(resourceUser2.userId, customerAtBank2, new Date(), true)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, CanGetUserCustomerLink.toString())

      When("We ask bank 1 for the links of bank 2's customer")
      val request400 = (v4_0_0_Request / "banks" / testBankId1.value / "user_customer_links" / "customers" / customerAtBank2).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 404 and no links")
      response400.code should equal(404)
      response400.body.extractAs[ErrorMessage].message should startWith(CustomerNotFoundByCustomerId)
    }
  }

}

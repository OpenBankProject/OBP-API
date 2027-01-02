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

package code.api.v5_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.v5_0_0.Http4s500.Implementations5_0_0
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole
import code.api.util.ApiRole.{canCreateCustomerAccountLink, canDeleteCustomerAccountLink, canGetCustomerAccountLink, canGetCustomerAccountLinks, canUpdateCustomerAccountLink}
import code.api.util.ErrorMessages.{UserHasMissingRoles, AuthenticatedUserIsRequired, CustomerAccountLinkNotFoundById}
import code.entitlement.Entitlement
import com.openbankproject.commons.model.ErrorMessage
import org.json4s.native.Serialization.write

class CustomerAccountLinkTest extends V500ServerSetup with DefaultUsers {

  object VersionOfApi extends Tag(ApiVersion.v5_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations5_0_0.createCustomerAccountLink))
  object ApiEndpoint2 extends Tag(nameOf(Implementations5_0_0.getCustomerAccountLinkById))
  object ApiEndpoint3 extends Tag(nameOf(Implementations5_0_0.updateCustomerAccountLinkById))
  object ApiEndpoint4 extends Tag(nameOf(Implementations5_0_0.getCustomerAccountLinksByCustomerId))
  object ApiEndpoint5 extends Tag(nameOf(Implementations5_0_0.getCustomerAccountLinksByBankIdAccountId))
  object ApiEndpoint6 extends Tag(nameOf(Implementations5_0_0.deleteCustomerAccountLinkById))




  Feature(s"customer account link $VersionOfApi - Error cases ") {

    lazy val testBankId = randomBankId
    lazy val testAccountId = testAccountId1
    lazy val createCustomerAccountLinkJson = SwaggerDefinitionsJSON.createCustomerAccountLinkJson
    lazy val updateCustomerAccountLinkJson = SwaggerDefinitionsJSON.updateCustomerAccountLinkJson
    lazy val customerAccountLinkId1 = "wrongId"
    lazy val customerId1 = "wrongId"
    
    Scenario("We will call the endpoints without user credentials", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, ApiEndpoint5, ApiEndpoint6,  VersionOfApi) {
      val requestApiEndpoint1 =  (v5_0_0_Request / "banks" / testBankId / "customer-account-links" ).POST 
      val responseApiEndpoint1 = makePostRequest(requestApiEndpoint1, write(createCustomerAccountLinkJson))
      Then("We should get a 401")
      responseApiEndpoint1.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      responseApiEndpoint1.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)


      Then(s"We make a request $VersionOfApi $ApiEndpoint2")
      val requestApiEndpoint2 =  (v5_0_0_Request / "banks" / testBankId / "customer-account-links"/customerAccountLinkId1 ).GET 
      val responseApiEndpoint2 = makeGetRequest(requestApiEndpoint2)
      Then("We should get a 401")
      responseApiEndpoint2.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      responseApiEndpoint2.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)

      Then(s"We make a request $VersionOfApi $ApiEndpoint3")
      val requestApiEndpoint3 =  (v5_0_0_Request / "banks" / testBankId / "customer-account-links"/customerAccountLinkId1 ).PUT
      val responseApiEndpoint3 = makePutRequest(requestApiEndpoint3, write(updateCustomerAccountLinkJson))
      Then("We should get a 401")
      responseApiEndpoint2.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      responseApiEndpoint2.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)

      Then(s"We make a request $VersionOfApi $ApiEndpoint4")
      val requestApiEndpoint4 =  (v5_0_0_Request / "banks" / testBankId /"customers"/customerId1 / "customer-account-links" )
      val responseApiEndpoint4 = makeGetRequest(requestApiEndpoint4)
      Then("We should get a 401")
      responseApiEndpoint4.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      responseApiEndpoint4.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)


      Then(s"We make a request $VersionOfApi $ApiEndpoint5")
      val requestApiEndpoint5 =  (v5_0_0_Request / "banks" / testBankId /"accounts"/testAccountId.value / "customer-account-links")
      val responseApiEndpoint5 = makeGetRequest(requestApiEndpoint5)
      Then("We should get a 401")
      responseApiEndpoint5.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      responseApiEndpoint5.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)



      Then(s"We make a request $VersionOfApi $ApiEndpoint6")
      val requestApiEndpoint6 =  (v5_0_0_Request / "banks" / testBankId / "customer-account-links"/customerAccountLinkId1)
      val responseApiEndpoint6 = makeDeleteRequest(requestApiEndpoint6)
      Then("We should get a 401")
      responseApiEndpoint2.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      responseApiEndpoint2.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }    

    Scenario("We will call the endpoint without roles", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, ApiEndpoint5, ApiEndpoint6, VersionOfApi) {
      val requestApiEndpoint1 =  (v5_0_0_Request / "banks" / testBankId / "customer-account-links" ).POST <@(user1)
      val responseApiEndpoint1 = makePostRequest(requestApiEndpoint1, write(createCustomerAccountLinkJson))
      Then("We should get a 403")
      responseApiEndpoint1.code should equal(403)
      And("error should be " + UserHasMissingRoles)
      responseApiEndpoint1.body.extractAs[ErrorMessage].message contains (UserHasMissingRoles) should be (true)
      responseApiEndpoint1.body.extractAs[ErrorMessage].message contains (canCreateCustomerAccountLink.toString()) should be (true)


      Then(s"We make a request $VersionOfApi $ApiEndpoint2")
      val requestApiEndpoint2 =  (v5_0_0_Request / "banks" / testBankId / "customer-account-links"/customerAccountLinkId1 ).GET <@(user1)
      val responseApiEndpoint2 = makeGetRequest(requestApiEndpoint2)
      Then("We should get a 403")
      responseApiEndpoint2.code should equal(403)
      And("error should be " + UserHasMissingRoles)
      responseApiEndpoint2.body.extractAs[ErrorMessage].message contains (UserHasMissingRoles) should be (true)
      responseApiEndpoint2.body.extractAs[ErrorMessage].message contains (canGetCustomerAccountLink.toString()) should be (true)

      Then(s"We make a request $VersionOfApi $ApiEndpoint3")
      val requestApiEndpoint3 =  (v5_0_0_Request / "banks" / testBankId / "customer-account-links"/customerAccountLinkId1 ).PUT<@(user1)
      val responseApiEndpoint3 = makePutRequest(requestApiEndpoint3, write(updateCustomerAccountLinkJson))
      Then("We should get a 403")
      responseApiEndpoint3.code should equal(403)
      And("error should be " + UserHasMissingRoles)
      responseApiEndpoint3.body.extractAs[ErrorMessage].message contains (UserHasMissingRoles) should be (true)
      responseApiEndpoint3.body.extractAs[ErrorMessage].message contains (canUpdateCustomerAccountLink.toString()) should be (true)

      Then(s"We make a request $VersionOfApi $ApiEndpoint4")
      val requestApiEndpoint4 =  (v5_0_0_Request / "banks" / testBankId /"customers"/customerId1 / "customer-account-links" ).GET <@(user1)
      val responseApiEndpoint4 = makeGetRequest(requestApiEndpoint4)
      Then("We should get a 403")
      responseApiEndpoint4.code should equal(403)
      And("error should be " + UserHasMissingRoles)
      responseApiEndpoint4.body.extractAs[ErrorMessage].message contains (UserHasMissingRoles) should be (true)
      responseApiEndpoint4.body.extractAs[ErrorMessage].message contains (canGetCustomerAccountLinks.toString()) should be (true)


      Then(s"We make a request $VersionOfApi $ApiEndpoint5")
      val requestApiEndpoint5 =  (v5_0_0_Request / "banks" / testBankId /"accounts"/testAccountId.value / "customer-account-links").GET<@(user1)
      val responseApiEndpoint5 = makeGetRequest(requestApiEndpoint5)
      Then("We should get a 403")
      responseApiEndpoint5.code should equal(403)
      And("error should be " + UserHasMissingRoles)
      responseApiEndpoint5.body.extractAs[ErrorMessage].message contains (UserHasMissingRoles) should be (true)
      responseApiEndpoint5.body.extractAs[ErrorMessage].message contains (canGetCustomerAccountLink.toString()) should be (true)


      Then(s"We make a request $VersionOfApi $ApiEndpoint6")
      val requestApiEndpoint6 =  (v5_0_0_Request / "banks" / testBankId / "customer-account-links"/customerAccountLinkId1).DELETE <@(user1)
      val responseApiEndpoint6 = makeDeleteRequest(requestApiEndpoint6)
      Then("We should get a 403")
      responseApiEndpoint6.code should equal(403)
      And("error should be " + UserHasMissingRoles)
      responseApiEndpoint6.body.extractAs[ErrorMessage].message contains (UserHasMissingRoles) should be (true)
      responseApiEndpoint6.body.extractAs[ErrorMessage].message contains (canDeleteCustomerAccountLink.toString()) should be (true)
    }    

  }
  

  Feature(s"Create Account $VersionOfApi - Success access") {
    
    
    Scenario("We will call the endpoint with user credentials", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, ApiEndpoint5, ApiEndpoint6, VersionOfApi) {
      When(s"We make a request $VersionOfApi $ApiEndpoint1")
      
      lazy val testBankId = randomBankId
      lazy val testAccountId = testAccountId1
      val customerId = createAndGetCustomerIdViaEndpoint(testBankId, user1)
      lazy val createCustomerAccountLinkJson = SwaggerDefinitionsJSON.createCustomerAccountLinkJson.copy(customer_id = customerId, bank_id = testBankId, account_id= testAccountId.value)
      lazy val updateCustomerAccountLinkJson = SwaggerDefinitionsJSON.updateCustomerAccountLinkJson.copy(relationship_type ="test")
      
      
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, ApiRole.canCreateCustomerAccountLink.toString())
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, ApiRole.canUpdateCustomerAccountLink.toString())
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, ApiRole.canGetCustomerAccountLink.toString())
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, ApiRole.canGetCustomerAccountLinks.toString())
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, ApiRole.canDeleteCustomerAccountLink.toString())
      
      val requestApiEndpoint1 =  (v5_0_0_Request / "banks" / testBankId / "customer-account-links" ).POST <@(user1)
      val responseApiEndpoint1 = makePostRequest(requestApiEndpoint1, write(createCustomerAccountLinkJson))
      Then("We should get a 201")
      responseApiEndpoint1.code should equal(201)

      val customerAccountLinkJson1 = responseApiEndpoint1.body.extractAs[CustomerAccountLinkJson]
      val customerAccountLinkId1 = customerAccountLinkJson1.customer_account_link_id
      customerAccountLinkId1.nonEmpty should be (true)

      Then(s"We make a request $VersionOfApi $ApiEndpoint2")
      val requestApiEndpoint2 =  (v5_0_0_Request / "banks" / testBankId / "customer-account-links"/customerAccountLinkId1 ).GET <@(user1)
      val responseApiEndpoint2 = makeGetRequest(requestApiEndpoint2)
      Then("We should get a 200")
      responseApiEndpoint2.code should equal(200)
      val customerAccountLinkJson2 = responseApiEndpoint2.body.extractAs[CustomerAccountLinkJson]
      val customerAccountLinkId2 = customerAccountLinkJson2.customer_account_link_id
      customerAccountLinkId2 should be (customerAccountLinkId1)
      
      Then(s"We make a request $VersionOfApi $ApiEndpoint3")
      val requestApiEndpoint3 =  (v5_0_0_Request / "banks" / testBankId / "customer-account-links"/customerAccountLinkId1 ).PUT <@(user1)
      val responseApiEndpoint3 = makePutRequest(requestApiEndpoint3, write(updateCustomerAccountLinkJson))
      Then("We should get a 200")
      responseApiEndpoint3.code should equal(200)
      val customerAccountLinkJson3 = responseApiEndpoint3.body.extractAs[CustomerAccountLinkJson]
      val customerAccountLinkId3 = customerAccountLinkJson3.customer_account_link_id
      customerAccountLinkId3 should be (customerAccountLinkId1)
      
      Then(s"We make a request $VersionOfApi $ApiEndpoint4")
      val requestApiEndpoint4 =  (v5_0_0_Request / "banks" / testBankId /"customers"/customerId / "customer-account-links" ).GET <@(user1)
      val responseApiEndpoint4 = makeGetRequest(requestApiEndpoint4)
      Then("We should get a 200")
      responseApiEndpoint4.code should equal(200)
      val customerAccountLinkJson4 = responseApiEndpoint4.body.extractAs[CustomerAccountLinksJson]
      val customerAccountLinkId4 = customerAccountLinkJson4.links.head.customer_account_link_id
      customerAccountLinkId4 should be (customerAccountLinkId1)
      
      
      Then(s"We make a request $VersionOfApi $ApiEndpoint5")
      val requestApiEndpoint5 =  (v5_0_0_Request / "banks" / testBankId /"accounts"/testAccountId.value / "customer-account-links").GET <@(user1)
      val responseApiEndpoint5 = makeGetRequest(requestApiEndpoint5)
      Then("We should get a 200")
      responseApiEndpoint5.code should equal(200)
      val customerAccountLinkJson5 = responseApiEndpoint5.body.extractAs[CustomerAccountLinksJson]
      val customerAccountLinkId5 = customerAccountLinkJson5.links.head.customer_account_link_id
      customerAccountLinkId5 should be (customerAccountLinkId1)



      Then(s"We make a request $VersionOfApi $ApiEndpoint6")
      val requestApiEndpoint6 =  (v5_0_0_Request / "banks" / testBankId / "customer-account-links"/customerAccountLinkId1).DELETE <@(user1)
      val responseApiEndpoint6 = makeDeleteRequest(requestApiEndpoint6)
      Then("We should get a 204")
      responseApiEndpoint6.code should equal(204)
      Then(s"We call $ApiEndpoint5 should return empty list")
      val responseApiEndpoint5AfterDelete = makeGetRequest(requestApiEndpoint5)
      Then("We should get a 200")
      responseApiEndpoint5AfterDelete.code should equal(200)
      val customerAccountLinkJson5AfterDelete = responseApiEndpoint5AfterDelete.body.extractAs[CustomerAccountLinksJson]
      customerAccountLinkJson5AfterDelete.links.length should be (0)

    }

    // the link belongs to the bank in the URL, whatever bank_id the body names
    Scenario("We create a link with a different bank_id in the body", ApiEndpoint1, ApiEndpoint5, VersionOfApi) {
      val testBankId = randomBankId
      val testAccountId = testAccountId1
      val customerId = createAndGetCustomerIdViaEndpoint(testBankId, user1)
      val postJson = SwaggerDefinitionsJSON.createCustomerAccountLinkJson.copy(
        customer_id = customerId, bank_id = "some-other-bank", account_id = testAccountId.value)
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, ApiRole.canCreateCustomerAccountLink.toString())
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, ApiRole.canGetCustomerAccountLinks.toString())

      When(s"We make a request $VersionOfApi $ApiEndpoint1")
      val request1 = (v5_0_0_Request / "banks" / testBankId / "customer-account-links").POST <@(user1)
      val response1 = makePostRequest(request1, write(postJson))
      Then("We should get a 201 with the bank in the URL")
      response1.code should equal(201)
      val created = response1.body.extractAs[CustomerAccountLinkJson]
      created.bank_id should equal(testBankId)

      Then(s"We find the link with $ApiEndpoint5")
      val request5 = (v5_0_0_Request / "banks" / testBankId / "accounts" / testAccountId.value / "customer-account-links").GET <@(user1)
      val response5 = makeGetRequest(request5)
      response5.code should equal(200)
      response5.body.extractAs[CustomerAccountLinksJson].links.map(_.customer_account_link_id) should contain(created.customer_account_link_id)
    }

    // a link of one bank cannot be deleted through another bank's URL
    Scenario("We delete a link of another bank", ApiEndpoint1, ApiEndpoint5, ApiEndpoint6, VersionOfApi) {
      val linkBankId = testBankId1.value
      val otherBankId = testBankId2.value
      val testAccountId = testAccountId1
      val customerId = createAndGetCustomerIdViaEndpoint(linkBankId, user1)
      val postJson = SwaggerDefinitionsJSON.createCustomerAccountLinkJson.copy(
        customer_id = customerId, bank_id = linkBankId, account_id = testAccountId.value)
      Entitlement.entitlement.vend.addEntitlement(linkBankId, resourceUser1.userId, ApiRole.canCreateCustomerAccountLink.toString())
      Entitlement.entitlement.vend.addEntitlement(linkBankId, resourceUser1.userId, ApiRole.canGetCustomerAccountLinks.toString())
      Entitlement.entitlement.vend.addEntitlement(otherBankId, resourceUser1.userId, ApiRole.canDeleteCustomerAccountLink.toString())

      val response1 = makePostRequest((v5_0_0_Request / "banks" / linkBankId / "customer-account-links").POST <@(user1), write(postJson))
      response1.code should equal(201)
      val linkId = response1.body.extractAs[CustomerAccountLinkJson].customer_account_link_id

      When(s"We make a request $VersionOfApi $ApiEndpoint6 at the other bank")
      val request6 = (v5_0_0_Request / "banks" / otherBankId / "customer-account-links" / linkId).DELETE <@(user1)
      val response6 = makeDeleteRequest(request6)
      Then("We should get a 404")
      response6.code should equal(404)
      response6.body.extractAs[ErrorMessage].message should equal(CustomerAccountLinkNotFoundById)

      Then("The link is still there")
      val request5 = (v5_0_0_Request / "banks" / linkBankId / "accounts" / testAccountId.value / "customer-account-links").GET <@(user1)
      makeGetRequest(request5).body.extractAs[CustomerAccountLinksJson].links.map(_.customer_account_link_id) should contain(linkId)
    }

    // a link of one bank cannot be read or updated through another bank's URL
    Scenario("We get and update a link of another bank", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, VersionOfApi) {
      val linkBankId = testBankId1.value
      val otherBankId = testBankId2.value
      val customerId = createAndGetCustomerIdViaEndpoint(linkBankId, user1)
      val postJson = SwaggerDefinitionsJSON.createCustomerAccountLinkJson.copy(
        customer_id = customerId, bank_id = linkBankId, account_id = testAccountId1.value)
      Entitlement.entitlement.vend.addEntitlement(linkBankId, resourceUser1.userId, ApiRole.canCreateCustomerAccountLink.toString())
      Entitlement.entitlement.vend.addEntitlement(linkBankId, resourceUser1.userId, ApiRole.canGetCustomerAccountLink.toString())
      Entitlement.entitlement.vend.addEntitlement(otherBankId, resourceUser1.userId, ApiRole.canGetCustomerAccountLink.toString())
      Entitlement.entitlement.vend.addEntitlement(otherBankId, resourceUser1.userId, ApiRole.canUpdateCustomerAccountLink.toString())

      val response1 = makePostRequest((v5_0_0_Request / "banks" / linkBankId / "customer-account-links").POST <@(user1), write(postJson))
      response1.code should equal(201)
      val created = response1.body.extractAs[CustomerAccountLinkJson]
      val linkId = created.customer_account_link_id

      When(s"We make a request $VersionOfApi $ApiEndpoint2 at the other bank")
      val response2 = makeGetRequest((v5_0_0_Request / "banks" / otherBankId / "customer-account-links" / linkId).GET <@(user1))
      Then("We should get a 404")
      response2.code should equal(404)
      response2.body.extractAs[ErrorMessage].message should equal(CustomerAccountLinkNotFoundById)

      When(s"We make a request $VersionOfApi $ApiEndpoint3 at the other bank")
      val putJson = SwaggerDefinitionsJSON.updateCustomerAccountLinkJson.copy(relationship_type = "changed-elsewhere")
      val response3 = makePutRequest((v5_0_0_Request / "banks" / otherBankId / "customer-account-links" / linkId).PUT <@(user1), write(putJson))
      Then("We should get a 404")
      response3.code should equal(404)
      response3.body.extractAs[ErrorMessage].message should equal(CustomerAccountLinkNotFoundById)

      Then("The link is unchanged at its own bank")
      val response4 = makeGetRequest((v5_0_0_Request / "banks" / linkBankId / "customer-account-links" / linkId).GET <@(user1))
      response4.code should equal(200)
      response4.body.extractAs[CustomerAccountLinkJson].relationship_type should equal(created.relationship_type)
    }

  }

}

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
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole
import code.api.util.ErrorMessages.EndpointTagNotFoundByEndpointTagId
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class EndpointTagTest extends V400ServerSetup {

  /**
   * Test tags
   * Example: To run tests with tag "getPermissions":
   * 	mvn test -D tagsToInclude
   *
   *  This is made possible by the scalatest maven plugin
   */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.createSystemLevelEndpointTag))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.updateSystemLevelEndpointTag))
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.getSystemLevelEndpointTags))
  object ApiEndpoint4 extends Tag(nameOf(Implementations4_0_0.deleteSystemLevelEndpointTag))
  object ApiEndpoint5 extends Tag(nameOf(Implementations4_0_0.createBankLevelEndpointTag))
  object ApiEndpoint6 extends Tag(nameOf(Implementations4_0_0.updateBankLevelEndpointTag))
  object ApiEndpoint7 extends Tag(nameOf(Implementations4_0_0.getBankLevelEndpointTags))
  object ApiEndpoint8 extends Tag(nameOf(Implementations4_0_0.deleteBankLevelEndpointTag))

  val operationIdInUrl = "OBPv4.0.0-getBanks"
  
  Feature("Test System Level Endpoint Tag Endpoints ") {
    Scenario("We test CURD the Endpoint Tag Endpoints", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateSystemLevelEndpointTag.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanUpdateSystemLevelEndpointTag.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanGetSystemLevelEndpointTag.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanDeleteSystemLevelEndpointTag.toString)
      
      When(s"First we test the $ApiEndpoint1")
      val request = (v4_0_0_Request / "management" / "endpoints" / operationIdInUrl /"tags").POST <@ (user1)
      lazy val endpointTagJson= SwaggerDefinitionsJSON.endpointTagJson400

      val response = makePostRequest(request, write(endpointTagJson))
      Then("We should get a 201")
      response.code should equal(201)

      val endpointTagResponseJson400 = response.body.extractAs[SystemLevelEndpointTagResponseJson400]

      val endpointTagId = endpointTagResponseJson400.endpoint_tag_id
      val tagName = endpointTagResponseJson400.tag_name
      tagName should equal(endpointTagJson.tag_name)  
      
      Then(s"we test the $ApiEndpoint2")
      val updateRequestEndpointTag = (v4_0_0_Request / "management" / "endpoints" / operationIdInUrl /"tags"/ endpointTagId).PUT <@ (user1)

      lazy val endpointTagUpdatedJson = endpointTagJson.copy(tag_name = "update1")

      val updateResponseEndpointTagJson = makePutRequest(updateRequestEndpointTag, write(endpointTagUpdatedJson))
      Then("We should get a 201")
      updateResponseEndpointTagJson.code should equal(201)
      val updatedEndpointTag = updateResponseEndpointTagJson.body.extractAs[SystemLevelEndpointTagResponseJson400]

      val  updatedTagName = updatedEndpointTag.tag_name
      updatedTagName should equal(endpointTagUpdatedJson.tag_name)

      
      Then(s"we test the $ApiEndpoint3")
      val requestGet = (v4_0_0_Request  / "management" / "endpoints" / operationIdInUrl /"tags").GET <@ (user1)

      val responseGet = makeGetRequest(requestGet)
      Then("We should get a 200")
      responseGet.code should equal(200)

      val getEndpointTags = responseGet.body.extract[List[SystemLevelEndpointTagResponseJson400]]

      getEndpointTags.length should be (1)
      getEndpointTags.head should be (updatedEndpointTag)

      Then(s"we test the $ApiEndpoint4")
      val requestDelete = (v4_0_0_Request  / "management" / "endpoints" / operationIdInUrl /"tags"/ endpointTagId).DELETE <@ (user1)

      val responseDelete = makeDeleteRequest(requestDelete)
      Then("We should get a 204")
      responseDelete.code should equal(204)

      val responseGetAfterDelete = makeGetRequest(requestGet)
      Then("We should get a 200")
      responseGetAfterDelete.code should equal(200)

      val endpointTagsJsonGetAfterDelete = responseGetAfterDelete.body.extract[List[SystemLevelEndpointTagResponseJson400]]

      endpointTagsJsonGetAfterDelete.length should be (0)
    }

    Scenario("We test roles the Endpoint Tag Endpoints", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, VersionOfApi) {
      When(s"First we test the $ApiEndpoint1")
      val request = (v4_0_0_Request / "management" / "endpoints" / operationIdInUrl /"tags").POST <@ (user1)
      lazy val endpointTagJson= SwaggerDefinitionsJSON.endpointTagJson400

      val response = makePostRequest(request, write(endpointTagJson))
      Then("We should get a 403")
      response.code should equal(403)
      response.body.toString contains(s"${ApiRole.CanCreateSystemLevelEndpointTag.toString}") should be (true)
      
      
      Then(s"we test the $ApiEndpoint2")
      val updateRequestEndpointTag = (v4_0_0_Request / "management" / "endpoints" / operationIdInUrl /"tags"/ "1").PUT <@ (user1)

      lazy val endpointTagUpdatedJson = endpointTagJson.copy(tag_name = "update1")

      val updateResponseEndpointTagJson = makePutRequest(updateRequestEndpointTag, write(endpointTagUpdatedJson))
      Then("We should get a 403")
      updateResponseEndpointTagJson.code should equal(403)
      updateResponseEndpointTagJson.body.toString contains(s"${ApiRole.CanUpdateSystemLevelEndpointTag.toString}") should be (true)


      Then(s"we test the $ApiEndpoint3")
      val requestGet = (v4_0_0_Request  / "management" / "endpoints" / operationIdInUrl /"tags").GET <@ (user1)

      val responseGet = makeGetRequest(requestGet)
      Then("We should get a 403")
      responseGet.code should equal(403)

     responseGet.body.toString contains(s"${ApiRole.CanGetSystemLevelEndpointTag.toString}") should be (true)



      Then(s"we test the $ApiEndpoint4")
      val requestDelete = (v4_0_0_Request  / "management" / "endpoints" / operationIdInUrl /"tags"/ "1").DELETE <@ (user1)

      val responseDelete = makeDeleteRequest(requestDelete)
      Then("We should get a 403")
      responseDelete.code should equal(403)
      responseDelete.body.toString contains(s"${ApiRole.CanDeleteSystemLevelEndpointTag.toString}") should be (true)
     
    }
  }
  
  Feature("Test Bank Level Endpoint Tag Endpoints ") {
    Scenario("We test CURD the Endpoint Tag Endpoints", ApiEndpoint5, ApiEndpoint6, ApiEndpoint7, ApiEndpoint8, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.CanCreateBankLevelEndpointTag.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.CanUpdateBankLevelEndpointTag.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.CanGetBankLevelEndpointTag.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.CanDeleteBankLevelEndpointTag.toString)
      
      When(s"First we test the $ApiEndpoint5")
      val request = (v4_0_0_Request / "management" /"banks"/testBankId1.value / "endpoints" / operationIdInUrl /"tags").POST <@ (user1)
      lazy val endpointTagJson= SwaggerDefinitionsJSON.endpointTagJson400

      val response = makePostRequest(request, write(endpointTagJson))
      Then("We should get a 201")
      response.code should equal(201)

      val endpointTagResponseJson400 = response.body.extractAs[BankLevelEndpointTagResponseJson400]

      val endpointTagId = endpointTagResponseJson400.endpoint_tag_id
      val tagName = endpointTagResponseJson400.tag_name
      tagName should equal(endpointTagJson.tag_name)  
      
      Then(s"we test the $ApiEndpoint6")
      val updateRequestEndpointTag = (v4_0_0_Request / "management" /"banks"/testBankId1.value / "endpoints" / operationIdInUrl /"tags"/ endpointTagId).PUT <@ (user1)

      lazy val endpointTagUpdatedJson = endpointTagJson.copy(tag_name = "update1")

      val updateResponseEndpointTagJson = makePutRequest(updateRequestEndpointTag, write(endpointTagUpdatedJson))
      Then("We should get a 201")
      updateResponseEndpointTagJson.code should equal(201)
      val updatedEndpointTag = updateResponseEndpointTagJson.body.extractAs[BankLevelEndpointTagResponseJson400]

      val  updatedTagName = updatedEndpointTag.tag_name
      updatedTagName should equal(endpointTagUpdatedJson.tag_name)

      
      Then(s"we test the $ApiEndpoint7")
      val requestGet = (v4_0_0_Request  / "management" /"banks"/testBankId1.value / "endpoints" / operationIdInUrl /"tags").GET <@ (user1)

      val responseGet = makeGetRequest(requestGet)
      Then("We should get a 200")
      responseGet.code should equal(200)

      val getEndpointTags = responseGet.body.extract[List[BankLevelEndpointTagResponseJson400]]

      getEndpointTags.length should be (1)
      getEndpointTags.head should be (updatedEndpointTag)
      

      Then(s"we test the $ApiEndpoint8")
      val requestDelete = (v4_0_0_Request  / "management" /"banks"/testBankId1.value / "endpoints" / operationIdInUrl /"tags"/ endpointTagId).DELETE <@ (user1)

      val responseDelete = makeDeleteRequest(requestDelete)
      Then("We should get a 204")
      responseDelete.code should equal(204)

      val responseGetAfterDelete = makeGetRequest(requestGet)
      Then("We should get a 200")
      responseGetAfterDelete.code should equal(200)

      val endpointTagsJsonGetAfterDelete = responseGetAfterDelete.body.extract[List[BankLevelEndpointTagResponseJson400]]

      endpointTagsJsonGetAfterDelete.length should be (0)
    }
    
    Scenario("We test roles the Endpoint Tag Endpoints", ApiEndpoint5, ApiEndpoint6, ApiEndpoint7, ApiEndpoint8, VersionOfApi) {
      When(s"First we test the $ApiEndpoint5")
      val request = (v4_0_0_Request / "management" /"banks"/testBankId1.value / "endpoints" / operationIdInUrl /"tags").POST <@ (user1)
      lazy val endpointTagJson= SwaggerDefinitionsJSON.endpointTagJson400

      val response = makePostRequest(request, write(endpointTagJson))
      Then("We should get a 403")
      response.code should equal(403)

      response.body.toString contains(s"${ApiRole.CanCreateBankLevelEndpointTag.toString}") should be (true)
      
      Then(s"we test the $ApiEndpoint6")
      val updateRequestEndpointTag = (v4_0_0_Request / "management" /"banks"/testBankId1.value / "endpoints" / operationIdInUrl /"tags"/ "1").PUT <@ (user1)

      lazy val endpointTagUpdatedJson = endpointTagJson.copy(tag_name = "update1")

      val updateResponseEndpointTagJson = makePutRequest(updateRequestEndpointTag, write(endpointTagUpdatedJson))
      Then("We should get a 403")
      updateResponseEndpointTagJson.code should equal(403)
      updateResponseEndpointTagJson.body.toString contains(s"${ApiRole.CanUpdateBankLevelEndpointTag.toString}") should be (true)

      
      Then(s"we test the $ApiEndpoint7")
      val requestGet = (v4_0_0_Request  / "management" /"banks"/testBankId1.value / "endpoints" / operationIdInUrl /"tags").GET <@ (user1)

      val responseGet = makeGetRequest(requestGet)
      Then("We should get a 403")
      responseGet.code should equal(403)
      responseGet.body.toString contains(s"${ApiRole.CanGetBankLevelEndpointTag.toString}") should be (true)
      

      Then(s"we test the $ApiEndpoint8")
      val requestDelete = (v4_0_0_Request  / "management" /"banks"/testBankId1.value / "endpoints" / operationIdInUrl /"tags"/ "1").DELETE <@ (user1)

      val responseDelete = makeDeleteRequest(requestDelete)
      Then("We should get a 403")
      responseDelete.code should equal(403)
      responseDelete.body.toString contains(s"${ApiRole.CanDeleteBankLevelEndpointTag.toString}") should be (true)

    }

    Scenario("We cannot update a tag of another bank, another operation or the system level", ApiEndpoint6, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.CanCreateBankLevelEndpointTag.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateSystemLevelEndpointTag.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.CanUpdateBankLevelEndpointTag.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId2.value, resourceUser1.userId, ApiRole.CanUpdateBankLevelEndpointTag.toString)
      lazy val endpointTagJson = SwaggerDefinitionsJSON.endpointTagJson400.copy(tag_name = "scoped-tag")
      lazy val endpointTagUpdatedJson = endpointTagJson.copy(tag_name = "taken-over")

      Given("A tag of bank 1 and a system level tag")
      val bankTagRequest = (v4_0_0_Request / "management" / "banks" / testBankId1.value / "endpoints" / operationIdInUrl / "tags").POST <@ (user1)
      val bankTagResponse = makePostRequest(bankTagRequest, write(endpointTagJson))
      bankTagResponse.code should equal(201)
      val bankTagId = bankTagResponse.body.extractAs[BankLevelEndpointTagResponseJson400].endpoint_tag_id
      val systemTagRequest = (v4_0_0_Request / "management" / "endpoints" / operationIdInUrl / "tags").POST <@ (user1)
      val systemTagResponse = makePostRequest(systemTagRequest, write(endpointTagJson))
      systemTagResponse.code should equal(201)
      val systemTagId = systemTagResponse.body.extractAs[SystemLevelEndpointTagResponseJson400].endpoint_tag_id

      When("We update the tag of bank 1 through bank 2")
      val otherBankRequest = (v4_0_0_Request / "management" / "banks" / testBankId2.value / "endpoints" / operationIdInUrl / "tags" / bankTagId).PUT <@ (user1)
      val otherBankResponse = makePutRequest(otherBankRequest, write(endpointTagUpdatedJson))
      Then("We should get a 404")
      otherBankResponse.code should equal(404)
      otherBankResponse.body.toString contains(EndpointTagNotFoundByEndpointTagId) should be (true)

      When("We update the tag of bank 1 under another operation")
      val otherOperationRequest = (v4_0_0_Request / "management" / "banks" / testBankId1.value / "endpoints" / "OBPv4.0.0-getBank" / "tags" / bankTagId).PUT <@ (user1)
      val otherOperationResponse = makePutRequest(otherOperationRequest, write(endpointTagUpdatedJson))
      Then("We should get a 404")
      otherOperationResponse.code should equal(404)
      otherOperationResponse.body.toString contains(EndpointTagNotFoundByEndpointTagId) should be (true)

      When("We update the system level tag through bank 2")
      val systemTagUpdateRequest = (v4_0_0_Request / "management" / "banks" / testBankId2.value / "endpoints" / operationIdInUrl / "tags" / systemTagId).PUT <@ (user1)
      val systemTagUpdateResponse = makePutRequest(systemTagUpdateRequest, write(endpointTagUpdatedJson))
      Then("We should get a 404")
      systemTagUpdateResponse.code should equal(404)
      systemTagUpdateResponse.body.toString contains(EndpointTagNotFoundByEndpointTagId) should be (true)

      Then("The tag of bank 1 is unchanged")
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.CanGetBankLevelEndpointTag.toString)
      val requestGet = (v4_0_0_Request / "management" / "banks" / testBankId1.value / "endpoints" / operationIdInUrl / "tags").GET <@ (user1)
      val bankTags = makeGetRequest(requestGet).body.extract[List[BankLevelEndpointTagResponseJson400]]
      bankTags.map(_.tag_name) should equal(List(endpointTagJson.tag_name))
    }

    Scenario("We cannot delete a tag of another bank, another operation or the system level", ApiEndpoint8, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.CanCreateBankLevelEndpointTag.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateSystemLevelEndpointTag.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.CanDeleteBankLevelEndpointTag.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId2.value, resourceUser1.userId, ApiRole.CanDeleteBankLevelEndpointTag.toString)
      lazy val endpointTagJson = SwaggerDefinitionsJSON.endpointTagJson400.copy(tag_name = "delete-scoped-tag")

      Given("A tag of bank 1 and a system level tag")
      val bankTagRequest = (v4_0_0_Request / "management" / "banks" / testBankId1.value / "endpoints" / operationIdInUrl / "tags").POST <@ (user1)
      val bankTagResponse = makePostRequest(bankTagRequest, write(endpointTagJson))
      bankTagResponse.code should equal(201)
      val bankTagId = bankTagResponse.body.extractAs[BankLevelEndpointTagResponseJson400].endpoint_tag_id
      val systemTagRequest = (v4_0_0_Request / "management" / "endpoints" / operationIdInUrl / "tags").POST <@ (user1)
      val systemTagResponse = makePostRequest(systemTagRequest, write(endpointTagJson))
      systemTagResponse.code should equal(201)
      val systemTagId = systemTagResponse.body.extractAs[SystemLevelEndpointTagResponseJson400].endpoint_tag_id

      When("We delete the tag of bank 1 through bank 2")
      val otherBankRequest = (v4_0_0_Request / "management" / "banks" / testBankId2.value / "endpoints" / operationIdInUrl / "tags" / bankTagId).DELETE <@ (user1)
      val otherBankResponse = makeDeleteRequest(otherBankRequest)
      Then("We should get a 404")
      otherBankResponse.code should equal(404)
      otherBankResponse.body.toString contains(EndpointTagNotFoundByEndpointTagId) should be (true)

      When("We delete the tag of bank 1 under another operation")
      val otherOperationRequest = (v4_0_0_Request / "management" / "banks" / testBankId1.value / "endpoints" / "OBPv4.0.0-getBank" / "tags" / bankTagId).DELETE <@ (user1)
      val otherOperationResponse = makeDeleteRequest(otherOperationRequest)
      Then("We should get a 404")
      otherOperationResponse.code should equal(404)
      otherOperationResponse.body.toString contains(EndpointTagNotFoundByEndpointTagId) should be (true)

      When("We delete the system level tag through bank 2")
      val systemTagDeleteRequest = (v4_0_0_Request / "management" / "banks" / testBankId2.value / "endpoints" / operationIdInUrl / "tags" / systemTagId).DELETE <@ (user1)
      val systemTagDeleteResponse = makeDeleteRequest(systemTagDeleteRequest)
      Then("We should get a 404")
      systemTagDeleteResponse.code should equal(404)
      systemTagDeleteResponse.body.toString contains(EndpointTagNotFoundByEndpointTagId) should be (true)

      Then("The tag of bank 1 can still be deleted through bank 1")
      val ownBankRequest = (v4_0_0_Request / "management" / "banks" / testBankId1.value / "endpoints" / operationIdInUrl / "tags" / bankTagId).DELETE <@ (user1)
      makeDeleteRequest(ownBankRequest).code should equal(204)
    }
  }

}

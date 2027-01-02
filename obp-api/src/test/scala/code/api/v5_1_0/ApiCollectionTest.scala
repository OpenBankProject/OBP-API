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
package code.api.v5_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole
import code.api.util.ErrorMessages.{ApiCollectionNotFound, UserHasMissingRoles, AuthenticatedUserIsRequired}
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.api.v4_0_0.{ApiCollectionJson400, ApiCollectionsJson400}
import code.api.v5_1_0.Http4s510.Implementations5_1_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class ApiCollectionTest extends V510ServerSetup {

  /**
   * Test tags
   * Example: To run tests with tag "getPermissions":
   * 	mvn test -D tagsToInclude
   *
   *  This is made possible by the scalatest maven plugin
   */
  object VersionOfApi extends Tag(ApiVersion.v5_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.createMyApiCollection))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.getMyApiCollectionById))
  object ApiEndpoint3 extends Tag(nameOf(Implementations5_1_0.updateMyApiCollection))
  object ApiEndpoint8 extends Tag(nameOf(Implementations5_1_0.getAllApiCollections))

  Feature("Test the apiCollection endpoints") {
    Scenario("We create the apiCollection get All API collections back", ApiEndpoint8,  VersionOfApi) {
      When("We make a request v4.0.0")

      val request = (v5_1_0_Request / "my" / "api-collections").POST <@ (user1)

      lazy val postApiCollectionJson = SwaggerDefinitionsJSON.postApiCollectionJson400
      val response = makePostRequest(request, write(postApiCollectionJson))
      Then("We should get a 201")
      response.code should equal(201)
      val apiCollectionJson400 = response.body.extractAs[ApiCollectionJson400]


      val requestUser2 = (v5_1_0_Request / "my" / "api-collections").POST <@ (user2)
      val responseUser2 = makePostRequest(requestUser2, write(postApiCollectionJson))
      Then("We should get a 201")
      responseUser2.code should equal(201)

      Then(s"we test the $ApiEndpoint8")
      val requestApiEndpoint = (v5_1_0_Request / "management" / "api-collections").GET
      val requestApiEndpoint8 = (v5_1_0_Request /"management" / "api-collections").GET <@ (user1)

      val responseApiEndpoint8 = makeGetRequest(requestApiEndpoint)
      Then(s"we should get the error messages")
      responseApiEndpoint8.code should equal(401)
      responseApiEndpoint8.body.toString contains(s"$AuthenticatedUserIsRequired") should be (true)

      {
        Then(s"we test the $ApiEndpoint8")
        val responseApiEndpoint8 = makeGetRequest(requestApiEndpoint8)
        Then(s"we should get the error messages")
        responseApiEndpoint8.code should equal(403)
        responseApiEndpoint8.body.toString contains(s"$UserHasMissingRoles") should be (true)
      }
      Then("grant the role and test it again")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canGetAllApiCollections.toString)
      val responseApiEndpoint8WithRole = makeGetRequest(requestApiEndpoint8)

      Then("We should get a 200")
      responseApiEndpoint8WithRole.code should equal(200)
      val apiCollectionsResponseApiEndpoint8 = responseApiEndpoint8WithRole.body.extractAs[ApiCollectionsJson400]
      apiCollectionsResponseApiEndpoint8.api_collections.head should be (apiCollectionJson400)

    }
  }
  
  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When(s"We make a request $ApiEndpoint1")
      val request510 = (v5_1_0_Request / "my" / "api-collections").POST
      val response510 = makePostRequest(request510, write(SwaggerDefinitionsJSON.postApiCollectionJson400))
      Then("We should get a 401")
      response510.code should equal(401)
      response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint1 and $ApiEndpoint3 version $VersionOfApi - Authorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, ApiEndpoint2, VersionOfApi) {
      
      // Create an API Collection
      When(s"We make a request $ApiEndpoint1")
      val requestPost510 = (v5_1_0_Request / "my" / "api-collections").POST <@ (user1)
      val postApiCollectionJson = SwaggerDefinitionsJSON.postApiCollectionJson400
      val responsePost510 = makePostRequest(requestPost510, write(postApiCollectionJson))
      Then("We should get a 201")
      responsePost510.code should equal(201)
      val apiCollectionJson400 = responsePost510.body.extractAs[ApiCollectionJson400]
      apiCollectionJson400.is_sharable should be (postApiCollectionJson.is_sharable)
      apiCollectionJson400.api_collection_name should be (postApiCollectionJson.api_collection_name)
      apiCollectionJson400.user_id should be (resourceUser1.userId)
      apiCollectionJson400.api_collection_id shouldNot be (null)

      // Get the API Collection by API_COLLECTION_ID and compare the responses createMyApiCollection and getMyApiCollectionById
      Then(s"we test the $ApiEndpoint2")
      val requestGetSingle = (v5_1_0_Request / "my" / "api-collections" / apiCollectionJson400.api_collection_id).GET <@ (user1)
      val responseGetSingle = makeGetRequest(requestGetSingle)
      Then("We should get a 200")
      responseGetSingle.code should equal(200)
      val apiCollectionsJsonGetSingle400 = responseGetSingle.body.extractAs[ApiCollectionJson400]
      apiCollectionsJsonGetSingle400 should be (apiCollectionJson400)

      // Update the API Collection's name and description
      When(s"We make a request $ApiEndpoint3")
      val requestPut510 = (v5_1_0_Request / "my" / "api-collections" / apiCollectionsJsonGetSingle400.api_collection_id).PUT <@ (user1)
      val putApiCollectionJson = SwaggerDefinitionsJSON.postApiCollectionJson400
        .copy(api_collection_name = "whatever")
        .copy(description = Some("whatever"))
      val responsePut510 = makePutRequest(requestPut510, write(putApiCollectionJson))
      Then("We should get a 200")
      responsePut510.code should equal(200)
      val apiCollectionPutJson400 = responsePut510.body.extractAs[ApiCollectionJson400]
      apiCollectionPutJson400.is_sharable should be (putApiCollectionJson.is_sharable)
      apiCollectionPutJson400.api_collection_name should be (putApiCollectionJson.api_collection_name)

      // Get the API Collection by API_COLLECTION_ID and compare the responses updateMyApiCollection and getMyApiCollectionById
      Then(s"we test the $ApiEndpoint2")
      val responseGetSingleSecond = makeGetRequest(requestGetSingle)
      Then("We should get a 200")
      responseGetSingleSecond.code should equal(200)
      val apiCollectionsJsonGetSingleSecond400 = responseGetSingleSecond.body.extractAs[ApiCollectionJson400]
      apiCollectionsJsonGetSingleSecond400.api_collection_name should be (apiCollectionPutJson400.api_collection_name)
      apiCollectionsJsonGetSingleSecond400.description should be (apiCollectionPutJson400.description)
    }
  }

  Feature(s"test $ApiEndpoint3 version $VersionOfApi - another user's collection") {
    Scenario("We will try to update the API Collection of another user", ApiEndpoint3, VersionOfApi) {
      // user1 owns the collection
      val requestPost510 = (v5_1_0_Request / "my" / "api-collections").POST <@ (user1)
      val postApiCollectionJson = SwaggerDefinitionsJSON.postApiCollectionJson400.copy(api_collection_name = "owned-by-user1")
      val responsePost510 = makePostRequest(requestPost510, write(postApiCollectionJson))
      responsePost510.code should equal(201)
      val apiCollectionId = responsePost510.body.extractAs[ApiCollectionJson400].api_collection_id

      // user2 must not rename or share it: answered as not found
      When(s"user2 makes a request $ApiEndpoint3 on user1's collection")
      val requestPut510 = (v5_1_0_Request / "my" / "api-collections" / apiCollectionId).PUT <@ (user2)
      val putApiCollectionJson = postApiCollectionJson.copy(api_collection_name = "renamed-by-user2", is_sharable = true)
      val responsePut510 = makePutRequest(requestPut510, write(putApiCollectionJson))
      Then("We should get a 404")
      responsePut510.code should equal(404)
      responsePut510.body.extractAs[ErrorMessage].message should startWith(ApiCollectionNotFound)

      // the collection is unchanged
      val responseGet = makeGetRequest((v5_1_0_Request / "my" / "api-collections" / apiCollectionId).GET <@ (user1))
      responseGet.code should equal(200)
      responseGet.body.extractAs[ApiCollectionJson400].api_collection_name should be ("owned-by-user1")
    }
  }

}

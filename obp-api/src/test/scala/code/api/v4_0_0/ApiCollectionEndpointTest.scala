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
import code.api.berlin.group.v1_3.Http4sBGv13Alias
import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages.{ApiCollectionEndpointNotFound, ApiCollectionNotFound}
import com.openbankproject.commons.model.ErrorMessage
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class ApiCollectionEndpointTest extends V400ServerSetup {

  /**
   * Test tags
   * Example: To run tests with tag "getPermissions":
   * 	mvn test -D tagsToInclude
   *
   *  This is made possible by the scalatest maven plugin
   */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.createMyApiCollectionEndpoint))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.getMyApiCollectionEndpoints))
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.getMyApiCollectionEndpoint))
  object ApiEndpoint4 extends Tag(nameOf(Implementations4_0_0.deleteMyApiCollectionEndpoint))
  object ApiEndpoint5 extends Tag(nameOf(Implementations4_0_0.getApiCollectionEndpoints))
  object ApiEndpoint6 extends Tag(nameOf(Implementations4_0_0.createMyApiCollectionEndpointById))
  object ApiEndpoint7 extends Tag(nameOf(Implementations4_0_0.getMyApiCollectionEndpointsById))
  object ApiEndpoint8 extends Tag(nameOf(Implementations4_0_0.deleteMyApiCollectionEndpointByOperationId))
  object ApiEndpoint9 extends Tag(nameOf(Implementations4_0_0.deleteMyApiCollectionEndpointById))

  Feature("Test the apiCollection endpoints") {
    Scenario("We create the apiCollection Endpoint", ApiEndpoint1,ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, VersionOfApi) {
      
      When("First we need to prepare the apiCollection and then test the select endpoints")
      val request = (v4_0_0_Request / "my" / "api-collections").POST <@ (user1)

      lazy val postApiCollectionJson = SwaggerDefinitionsJSON.postApiCollectionJson400

      val response = makePostRequest(request, write(postApiCollectionJson))
      Then("We should get a 201")
      response.code should equal(201)

      val apiCollectionJson400 = response.body.extractAs[ApiCollectionJson400]

      val apiCollectionName = apiCollectionJson400.api_collection_name
      val apiCollectionId = apiCollectionJson400.api_collection_id

      Then(s"we test the $ApiEndpoint1")
      val requestApiCollectionEndpoint = (v4_0_0_Request / "my" / "api-collections" / apiCollectionName / "api-collection-endpoints").POST <@ (user1)

      lazy val postApiCollectionEndpointJson = SwaggerDefinitionsJSON.postApiCollectionEndpointJson400

      val responseApiCollectionEndpointJson = makePostRequest(requestApiCollectionEndpoint, write(postApiCollectionEndpointJson))
      Then("We should get a 201")
      responseApiCollectionEndpointJson.code should equal(201)
      val apiCollectionEndpoint = responseApiCollectionEndpointJson.body.extractAs[ApiCollectionEndpointJson400]

      apiCollectionEndpoint.operation_id should be (postApiCollectionEndpointJson.operation_id)
      apiCollectionEndpoint.api_collection_endpoint_id shouldNot be (null)
      
      val  operationId= apiCollectionEndpoint.operation_id      
      Then(s"we test the $ApiEndpoint2")
      val requestGet = (v4_0_0_Request / "my" / "api-collections" / apiCollectionName / "api-collection-endpoints").GET <@ (user1)

      val responseGet = makeGetRequest(requestGet)
      Then("We should get a 200")
      responseGet.code should equal(200)

      val apiCollectionsJsonGet400 = responseGet.body.extractAs[ApiCollectionEndpointsJson400]

      apiCollectionsJsonGet400.api_collection_endpoints.length should be (1)
      apiCollectionsJsonGet400.api_collection_endpoints.head should be (apiCollectionEndpoint)


      Then(s"we test the $ApiEndpoint3")
      val requestGetSingle = (v4_0_0_Request / "my" / "api-collections" / apiCollectionName / "api-collection-endpoints" /operationId).GET <@ (user1)


      val responseGetSingle = makeGetRequest(requestGetSingle)
      Then("We should get a 200")
      responseGetSingle.code should equal(200)

      val apiCollectionsJsonGetSingle400 = responseGetSingle.body.extractAs[ApiCollectionEndpointJson400]

      apiCollectionsJsonGetSingle400 should be (apiCollectionEndpoint)


      Then(s"we test the $ApiEndpoint5")
      val request5 = (v4_0_0_Request / "my" / "api-collections" / apiCollectionName / "api-collection-endpoints").GET <@ (user1)


      val response5= makeGetRequest(request5)
      Then("We should get a 200")
      response5.code should equal(200)

      val apiCollectionsJson5 = response5.body.extractAs[ApiCollectionEndpointsJson400]

      apiCollectionsJson5.api_collection_endpoints.head should be (apiCollectionEndpoint)

      Then(s"we test the $ApiEndpoint4")
      val requestDelete = (v4_0_0_Request / "my" / "api-collections" / apiCollectionName / "api-collection-endpoints" / operationId).DELETE <@ (user1)

      val responseDelete = makeDeleteRequest(requestDelete)
      Then("We should get a 204")
      responseDelete.code should equal(204)

      val responseGetAfterDelete = makeGetRequest(requestGet)
      Then("We should get a 200")
      responseGetAfterDelete.code should equal(200)

      val apiCollectionEndpointsJsonGetAfterDelete = responseGetAfterDelete.body.extractAs[ApiCollectionEndpointsJson400]

      apiCollectionEndpointsJsonGetAfterDelete.api_collection_endpoints.length should be (0)

      {
        Then(s"we test the $ApiEndpoint6- OBPv400")
        val requestApiCollectionEndpoint = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").POST <@ (user1)
  
        lazy val postApiCollectionEndpointJson = SwaggerDefinitionsJSON.postApiCollectionEndpointJson400.copy(operation_id="OBPv6.0.0-getBanks")
  
        val responseApiCollectionEndpointJson = makePostRequest(requestApiCollectionEndpoint, write(postApiCollectionEndpointJson))
        Then("We should get a 201")
        responseApiCollectionEndpointJson.code should equal(201)
        val apiCollectionEndpoint = responseApiCollectionEndpointJson.body.extractAs[ApiCollectionEndpointJson400]
  
        apiCollectionEndpoint.operation_id should be (postApiCollectionEndpointJson.operation_id)
        apiCollectionEndpoint.api_collection_endpoint_id shouldNot be (null)
  
        val  operationId= apiCollectionEndpoint.operation_id
      }

      {
        Then(s"we test the $ApiEndpoint6- OBPv500")
        val requestApiCollectionEndpoint = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").POST <@ (user1)

        lazy val postApiCollectionEndpointJson = SwaggerDefinitionsJSON.postApiCollectionEndpointJson400.copy(operation_id="OBPv6.0.0-createCustomer")

        val responseApiCollectionEndpointJson = makePostRequest(requestApiCollectionEndpoint, write(postApiCollectionEndpointJson))
        Then("We should get a 201")
        responseApiCollectionEndpointJson.code should equal(201)
        val apiCollectionEndpoint = responseApiCollectionEndpointJson.body.extractAs[ApiCollectionEndpointJson400]

        apiCollectionEndpoint.operation_id should be (postApiCollectionEndpointJson.operation_id)
        apiCollectionEndpoint.api_collection_endpoint_id shouldNot be (null)

        val  operationId= apiCollectionEndpoint.operation_id
      }
      
      {
        Then(s"we test the $ApiEndpoint6- UKv3.1-createAccountAccessConsents")
        val requestApiCollectionEndpoint = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").POST <@ (user1)

        lazy val postApiCollectionEndpointJson = SwaggerDefinitionsJSON.postApiCollectionEndpointJson400.copy(operation_id="UKv3.1-createAccountAccessConsents")

        val responseApiCollectionEndpointJson = makePostRequest(requestApiCollectionEndpoint, write(postApiCollectionEndpointJson))
        Then("We should get a 201")
        responseApiCollectionEndpointJson.code should equal(201)
        val apiCollectionEndpoint = responseApiCollectionEndpointJson.body.extractAs[ApiCollectionEndpointJson400]

        apiCollectionEndpoint.operation_id should be (postApiCollectionEndpointJson.operation_id)
        apiCollectionEndpoint.api_collection_endpoint_id shouldNot be (null)

        val  operationId= apiCollectionEndpoint.operation_id
      }
      {
        Then(s"we test the $ApiEndpoint6- BGv1.3-getConsentStatus")
        val requestApiCollectionEndpoint = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").POST <@ (user1)

        lazy val postApiCollectionEndpointJson = SwaggerDefinitionsJSON.postApiCollectionEndpointJson400.copy(operation_id="BGv1.3-getConsentStatus")

        val responseApiCollectionEndpointJson = makePostRequest(requestApiCollectionEndpoint, write(postApiCollectionEndpointJson))
        Then("We should get a 201")
        responseApiCollectionEndpointJson.code should equal(201)
        val apiCollectionEndpoint = responseApiCollectionEndpointJson.body.extractAs[ApiCollectionEndpointJson400]

        apiCollectionEndpoint.operation_id should be (postApiCollectionEndpointJson.operation_id)
        apiCollectionEndpoint.api_collection_endpoint_id shouldNot be (null)

        val  operationId= apiCollectionEndpoint.operation_id
      }

      {
        // Regression pin for the sandbox bug report: BGv2-getAccountDetails was served by the
        // resource-docs dispatcher (/resource-docs/BGv2/obp) but missing from the global
        // operation-id union getAllResourceDocs relies on, so this exact request used to fail
        // with OBP-40048 Invalid operation_id.
        Then(s"we test the $ApiEndpoint6- BGv2-getAccountDetails")
        val requestApiCollectionEndpoint = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").POST <@ (user1)

        lazy val postApiCollectionEndpointJson = SwaggerDefinitionsJSON.postApiCollectionEndpointJson400.copy(operation_id="BGv2-getAccountDetails")

        val responseApiCollectionEndpointJson = makePostRequest(requestApiCollectionEndpoint, write(postApiCollectionEndpointJson))
        Then("We should get a 201")
        responseApiCollectionEndpointJson.code should equal(201)
        val apiCollectionEndpoint = responseApiCollectionEndpointJson.body.extractAs[ApiCollectionEndpointJson400]

        apiCollectionEndpoint.operation_id should be (postApiCollectionEndpointJson.operation_id)
        apiCollectionEndpoint.api_collection_endpoint_id shouldNot be (null)

        val  operationId= apiCollectionEndpoint.operation_id
      }

      // Regression pin for the Berlin Group v1.3 alias gap: when berlin_group_v1_3_alias_path is
      // set (0.6/v1 in test.default.props and in both CI workflows) Http4sBGv13Alias publishes
      // re-stamped copies of the canonical BG v1.3 docs under their own operation ids -- served by
      // the resource-docs dispatcher via ScannedApis discovery, but formerly missing from the
      // global operation-id union, the same class of gap as BGv2 above.
      //
      // Guarded on the alias actually being configured, and the expected id is read back from its
      // own docs rather than hard-coded: test.default.props is gitignored (.gitignore:21), so a
      // fresh clone or an IDE runner may not carry that prop, and a deployment may configure a
      // different path (which changes the id's prefix).
      val aliasOperationId: Option[String] = Http4sBGv13Alias.resourceDocs
        .find(_.partialFunctionName == "getPaymentInitiationStatus").map(_.operationId)

      aliasOperationId.foreach { opId =>
        Then(s"we test the $ApiEndpoint6- $opId (Berlin Group v1.3 alias)")
        val requestApiCollectionEndpoint = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").POST <@ (user1)

        lazy val postApiCollectionEndpointJson = SwaggerDefinitionsJSON.postApiCollectionEndpointJson400.copy(operation_id = opId)

        val responseApiCollectionEndpointJson = makePostRequest(requestApiCollectionEndpoint, write(postApiCollectionEndpointJson))
        Then("We should get a 201")
        responseApiCollectionEndpointJson.code should equal(201)
        val apiCollectionEndpoint = responseApiCollectionEndpointJson.body.extractAs[ApiCollectionEndpointJson400]

        apiCollectionEndpoint.operation_id should be (postApiCollectionEndpointJson.operation_id)
        apiCollectionEndpoint.api_collection_endpoint_id shouldNot be (null)
      }

      {
        // Regression pin for the third drift instance: the global operation-id union used to be
        // built from the v6.0.0 aggregation, so operation ids belonging to endpoints that exist
        // ONLY in v7.0.0 (getMyMetrics, getTopUsers, getTopConsumers) were absent from it and
        // could not be added to an API collection either. getMyMetrics is v7-only -- it is not
        // part of Http4sResourceDocAggregation.v600 -- so this pins the v7 base specifically,
        // unlike the OBPv6.0.0-* cases above which passed even under the old v6-based union.
        Then(s"we test the $ApiEndpoint6- OBPv7.0.0-getMyMetrics (v7-only endpoint)")
        val requestApiCollectionEndpoint = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").POST <@ (user1)

        lazy val postApiCollectionEndpointJson = SwaggerDefinitionsJSON.postApiCollectionEndpointJson400.copy(operation_id="OBPv7.0.0-getMyMetrics")

        val responseApiCollectionEndpointJson = makePostRequest(requestApiCollectionEndpoint, write(postApiCollectionEndpointJson))
        Then("We should get a 201")
        responseApiCollectionEndpointJson.code should equal(201)
        val apiCollectionEndpoint = responseApiCollectionEndpointJson.body.extractAs[ApiCollectionEndpointJson400]

        apiCollectionEndpoint.operation_id should be (postApiCollectionEndpointJson.operation_id)
        apiCollectionEndpoint.api_collection_endpoint_id shouldNot be (null)

        val  operationId= apiCollectionEndpoint.operation_id
      }

      {
        Then(s"we test the $ApiEndpoint7")
        val requestGet = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").GET <@ (user1)

        val responseGet = makeGetRequest(requestGet)
        Then("We should get a 200")
        responseGet.code should equal(200)

        val apiCollectionsJsonGet400 = responseGet.body.extractAs[ApiCollectionEndpointsJson400]

        // Six unconditional cases above, plus the Berlin Group v1.3 alias one when that alias is
        // configured for this run.
        val expected = if (aliasOperationId.isDefined) 7 else 6
        apiCollectionsJsonGet400.api_collection_endpoints.length should be (expected)
      }
    }

    // another user must not add endpoints to user1's collection by its id
    Scenario(s"We try $ApiEndpoint6 on another user's collection", ApiEndpoint6, VersionOfApi) {
      When("user1 creates an apiCollection")
      val request = (v4_0_0_Request / "my" / "api-collections").POST <@ (user1)
      val response = makePostRequest(request, write(SwaggerDefinitionsJSON.postApiCollectionJson400.copy(api_collection_name = "collection-of-user1")))
      response.code should equal(201)
      val apiCollectionId = response.body.extractAs[ApiCollectionJson400].api_collection_id

      Then("user2 adds an endpoint to it by id")
      val requestApiCollectionEndpoint = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").POST <@ (user2)
      val responseApiCollectionEndpoint = makePostRequest(requestApiCollectionEndpoint, write(SwaggerDefinitionsJSON.postApiCollectionEndpointJson400))
      Then("We should get a 404")
      responseApiCollectionEndpoint.code should equal(404)
      responseApiCollectionEndpoint.body.extractAs[ErrorMessage].message should startWith(ApiCollectionNotFound)
    }

    // another user must not remove endpoints from user1's collection by its id and the operation id
    Scenario(s"We try $ApiEndpoint8 on another user's collection", ApiEndpoint8, VersionOfApi) {
      When("user1 creates an apiCollection with one endpoint")
      val request = (v4_0_0_Request / "my" / "api-collections").POST <@ (user1)
      val response = makePostRequest(request, write(SwaggerDefinitionsJSON.postApiCollectionJson400.copy(api_collection_name = "collection-of-user1-to-delete-from")))
      response.code should equal(201)
      val apiCollectionId = response.body.extractAs[ApiCollectionJson400].api_collection_id
      val requestAdd = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").POST <@ (user1)
      val responseAdd = makePostRequest(requestAdd, write(SwaggerDefinitionsJSON.postApiCollectionEndpointJson400))
      responseAdd.code should equal(201)
      val operationId = responseAdd.body.extractAs[ApiCollectionEndpointJson400].operation_id

      Then("user2 deletes that endpoint from it")
      val requestDelete = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints" / operationId).DELETE <@ (user2)
      val responseDelete = makeDeleteRequest(requestDelete)
      Then("We should get a 404")
      responseDelete.code should equal(404)
      responseDelete.body.extractAs[ErrorMessage].message should startWith(ApiCollectionNotFound)

      And("the endpoint is still in user1's collection")
      val requestGet = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").GET <@ (user1)
      makeGetRequest(requestGet).body.extractAs[ApiCollectionEndpointsJson400].api_collection_endpoints.length should be (1)
    }

    // another user must not remove endpoints from user1's collection by the collection endpoint id
    Scenario(s"We try $ApiEndpoint9 on another user's collection", ApiEndpoint9, VersionOfApi) {
      When("user1 creates an apiCollection with one endpoint")
      val request = (v4_0_0_Request / "my" / "api-collections").POST <@ (user1)
      val response = makePostRequest(request, write(SwaggerDefinitionsJSON.postApiCollectionJson400.copy(api_collection_name = "collection-of-user1-to-delete-from-by-id")))
      response.code should equal(201)
      val apiCollectionId = response.body.extractAs[ApiCollectionJson400].api_collection_id
      val requestAdd = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").POST <@ (user1)
      val responseAdd = makePostRequest(requestAdd, write(SwaggerDefinitionsJSON.postApiCollectionEndpointJson400))
      responseAdd.code should equal(201)
      val apiCollectionEndpointId = responseAdd.body.extractAs[ApiCollectionEndpointJson400].api_collection_endpoint_id

      Then("user2 deletes that endpoint from it")
      val requestDelete = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoint-ids" / apiCollectionEndpointId).DELETE <@ (user2)
      val responseDelete = makeDeleteRequest(requestDelete)
      Then("We should get a 404")
      responseDelete.code should equal(404)
      responseDelete.body.extractAs[ErrorMessage].message should startWith(ApiCollectionNotFound)

      And("the endpoint is still in user1's collection")
      val requestGet = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").GET <@ (user1)
      makeGetRequest(requestGet).body.extractAs[ApiCollectionEndpointsJson400].api_collection_endpoints.length should be (1)
    }

    // a user must not remove an endpoint of user1's collection by naming their own collection in the path
    Scenario(s"We try $ApiEndpoint9 with an endpoint of another collection", ApiEndpoint9, VersionOfApi) {
      When("user1 creates an apiCollection with one endpoint")
      val request = (v4_0_0_Request / "my" / "api-collections").POST <@ (user1)
      val response = makePostRequest(request, write(SwaggerDefinitionsJSON.postApiCollectionJson400.copy(api_collection_name = "collection-of-user1-endpoint-elsewhere")))
      response.code should equal(201)
      val apiCollectionId = response.body.extractAs[ApiCollectionJson400].api_collection_id
      val requestAdd = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").POST <@ (user1)
      val responseAdd = makePostRequest(requestAdd, write(SwaggerDefinitionsJSON.postApiCollectionEndpointJson400))
      responseAdd.code should equal(201)
      val apiCollectionEndpointId = responseAdd.body.extractAs[ApiCollectionEndpointJson400].api_collection_endpoint_id

      And("user2 creates a collection of their own")
      val request2 = (v4_0_0_Request / "my" / "api-collections").POST <@ (user2)
      val response2 = makePostRequest(request2, write(SwaggerDefinitionsJSON.postApiCollectionJson400.copy(api_collection_name = "collection-of-user2")))
      response2.code should equal(201)
      val otherApiCollectionId = response2.body.extractAs[ApiCollectionJson400].api_collection_id

      Then("user2 deletes user1's endpoint through their own collection")
      val requestDelete = (v4_0_0_Request / "my" / "api-collection-ids" / otherApiCollectionId / "api-collection-endpoint-ids" / apiCollectionEndpointId).DELETE <@ (user2)
      val responseDelete = makeDeleteRequest(requestDelete)
      Then("We should get a 404")
      responseDelete.code should equal(404)
      responseDelete.body.extractAs[ErrorMessage].message should startWith(ApiCollectionEndpointNotFound)

      And("the endpoint is still in user1's collection")
      val requestGet = (v4_0_0_Request / "my" / "api-collection-ids" / apiCollectionId / "api-collection-endpoints").GET <@ (user1)
      makeGetRequest(requestGet).body.extractAs[ApiCollectionEndpointsJson400].api_collection_endpoints.length should be (1)
    }
  }

}

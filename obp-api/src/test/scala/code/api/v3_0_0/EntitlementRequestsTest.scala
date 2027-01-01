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

package code.api.v3_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.util.APIUtil.OAuth._
import org.json4s.jvalue2extractable
import code.api.util.ApiRole.{CanGetEntitlementRequestsAtAnyBank}
import code.api.util.ErrorMessages._
import code.api.util.{ApiRole}
import code.api.v3_0_0.Http4s300.Implementations3_0_0
import code.entitlement.Entitlement
import code.entitlementrequest.EntitlementRequest
import code.messageoutbox.MessageOutbox
import code.scheduler.EntitlementRequestExpiryScheduler
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag
import org.json4s.jvalue2extractable

/*
Note This does not test retrieval from a backend.
We mock the backend so get test the API
 */
class EntitlementRequestsTest extends V300ServerSetup with DefaultUsers {

  /**
   * Test tags
   * Example: To run tests with tag "getPermissions":
   * 	mvn test -D tagsToInclude
   *
   *  This is made possible by the scalatest maven plugin
   */
  object VersionOfApi extends Tag(ApiVersion.v3_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations3_0_0.addEntitlementRequest))
  object ApiEndpoint2 extends Tag(nameOf(Implementations3_0_0.deleteEntitlementRequest))
  object ApiEndpoint3 extends Tag(nameOf(Implementations3_0_0.getAllEntitlementRequests))
  object ApiEndpoint4 extends Tag(nameOf(Implementations3_0_0.getEntitlementRequests))
  object ApiEndpoint5 extends Tag(nameOf(Implementations3_0_0.getEntitlementRequestsForCurrentUser))

  Feature(s"The CURD endpoints") {

    // No test previously covered GET /my/entitlements at all under this version - added while
    // investigating a peer-reported 401 (attributed to a ResourceDocMatcher no-match) from a
    // real-process OIDC end-to-end script; this suite gets 200 for both this OAuth1 path and
    // the DirectLogin-token path (see DirectLoginTest), so the 401 was not reproduced here.
    Scenario("get my entitlements - authenticated user", VersionOfApi) {
      val request = (v3_0Request / "my" / "entitlements").GET <@ (user1)
      val response = makeGetRequest(request)
      response.code should equal(200)
    }

    Scenario("create entitlement request - anonymous user.", VersionOfApi, ApiEndpoint1) {

      When("We make a request v3.0.0")
      val postJson = """{"bank_id":"xxx", "role_name":"CanCreateBankLevelEndpointTag"}"""
      val request300 = (v3_0Request / "entitlement-requests").POST
      val response300 = makePostRequest(request300, postJson)
      Then("We should get a 401 and error message")
      response300.code should equal(401)
      response300.body.toString contains AuthenticatedUserIsRequired should be (true)
    }

    Scenario("create entitlement request - non existing bank", VersionOfApi, ApiEndpoint1) {

      When("We make a request v3.0.0")
      val postJson = """{"bank_id":"xxx", "role_name":"CanCreateBankLevelEndpointTag"}"""
      val request300 = (v3_0Request / "entitlement-requests").POST <@(user1)
      val response300 = makePostRequest(request300, postJson)
      Then("We should get a 404 and error message")
      response300.code should equal(404)
       response300.body.toString contains BankNotFound should be (true)
    }
    
    Scenario("create entitlement request- non existing role name", VersionOfApi, ApiEndpoint1) {
      When("We make a request v3.0.0")
      val postJson = s"""{"bank_id":"${testBankId1.value}", "role_name":"CanCreateBankLevelEndpointTagXXXX"}"""
      val request300 = (v3_0Request / "entitlement-requests").POST <@(user1)
      val response300 = makePostRequest(request300, postJson)
      Then("We should get a 400 and error message")
      response300.code should equal(400)
      response300.body.toString contains IncorrectRoleName should be (true)
    }
    
    
    Scenario("create entitlement request- bank level role- but not bank_id", VersionOfApi, ApiEndpoint1) {
      When("We make a request v3.0.0")
      val postJson = s"""{"bank_id":"", "role_name":"CanCreateBankLevelEndpointTag"}"""
      val request300 = (v3_0Request / "entitlement-requests").POST <@(user1)
      val response300 = makePostRequest(request300, postJson)
      Then("We should get a 400 and error message")
      response300.code should equal(400)
      response300.body.toString contains EntitlementIsBankRole should be (true)
    }
    
    
    Scenario("create entitlement request- system level role- but has bank_id", VersionOfApi, ApiEndpoint1) {
      When("We make a request v3.0.0")
      val postJson = s"""{"bank_id":"${testBankId1.value}", "role_name":"CanGetSystemLevelEndpointTag"}"""
      val request300 = (v3_0Request / "entitlement-requests").POST <@(user1)
      val response300 = makePostRequest(request300, postJson)
      Then("We should get a 400 and error message")
      response300.code should equal(400)
      response300.body.toString contains EntitlementIsSystemRole should be (true)
    }
    
    Scenario("create entitlement request at SYS, the system space of Dynamic Entities", VersionOfApi, ApiEndpoint1) {
      When("We request a Dynamic Entity Role at SYS, where such Roles are granted although no Bank has that id")
      val postJson = s"""{"bank_id":"${code.api.Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID}", "role_name":"CanGetDynamicEntityDefinitions"}"""
      val request300 = (v3_0Request / "entitlement-requests").POST <@(user1)
      val response300 = makePostRequest(request300, postJson)
      Then("We should get a 201, not a 404 for an unknown bank")
      response300.code should equal(201)
    }

    Scenario("create entitlement request- successfully", VersionOfApi, ApiEndpoint1) {
      When("We make a request v3.0.0")
      val postJson = s"""{"bank_id":"${testBankId1.value}", "role_name":"CanCreateBankLevelEndpointTag"}"""
      val request300 = (v3_0Request / "entitlement-requests").POST <@(user1)
      val response300 = makePostRequest(request300, postJson)
      Then("We should get a 201 and correct response json format")
      response300.code should equal(201)
      val result = response300.body.extractAs[EntitlementRequestJSON]
      result.bank_id should be (testBankId1.value)
    }

    Scenario("create entitlement request- create same entity twice", VersionOfApi, ApiEndpoint1) {
      When("We make a request v3.0.0")
      val postJson = s"""{"bank_id":"${testBankId1.value}", "role_name":"CanCreateBankLevelEndpointTag"}"""
      val request300 = (v3_0Request / "entitlement-requests").POST <@(user1)
      val response300 = makePostRequest(request300, postJson)
      Then("We should get a 201 and correct response json format")
      response300.code should equal(201)


      val response3002rd = makePostRequest(request300, postJson)
      Then("We should get a 200 and correct response json format")
      response3002rd.code should equal(400)
      response3002rd.body.toString contains EntitlementRequestAlreadyExists should be (true)
    }
    
    Scenario("CUR entitlement request- ", VersionOfApi, 
      ApiEndpoint1, ApiEndpoint3, ApiEndpoint4, ApiEndpoint5) {
      When("We make a request v3.0.0")
      val postJson = s"""{"bank_id":"${testBankId1.value}", "role_name":"CanCreateBankLevelEndpointTag"}"""
      val request300 = (v3_0Request / "entitlement-requests").POST <@(user1)
      val response300 = makePostRequest(request300, postJson)
      Then("We should get a 201 and correct response json format")
      response300.code should equal(201)
      val result = response300.body.extractAs[EntitlementRequestJSON]
      result.bank_id should be (testBankId1.value)
      
      val postJson2 = s"""{"bank_id":"", "role_name":"CanGetSystemLevelEndpointTag"}"""
      val response2rd300 = makePostRequest(request300, postJson2)
      Then("We should get a 201 and correct response json format")
      response2rd300.code should equal(201)
      val result2rd = response2rd300.body.extractAs[EntitlementRequestJSON]
      result2rd.bank_id should be ("")


      val getALl = (v3_0Request / "entitlement-requests").GET <@(user1)
      val responseGetAll300 = makeGetRequest(getALl)
      Then("We should get a 200 and correct response json format")
      responseGetAll300.code should equal(403)
      responseGetAll300.body.toString contains CanGetEntitlementRequestsAtAnyBank.toString should be (true)
      
      val getOneUserALl = (v3_0Request /"users"/resourceUser1.userId/ "entitlement-requests").GET <@(user1)
      val responseGetOneUserALl = makeGetRequest(getOneUserALl)
      Then("We should get a 200 and correct response json format")
      responseGetOneUserALl.code should equal(403)
      responseGetAll300.body.toString contains CanGetEntitlementRequestsAtAnyBank.toString should be (true)
      
      val getMyUserALl = (v3_0Request /"my"/ "entitlement-requests").GET <@(user1)
      val responseGetMyUserALl = makeGetRequest(getMyUserALl)
      Then("We should get a 200 and correct response json format")
      responseGetMyUserALl.code should equal(200)
      val resultGetMyUserALl = responseGetMyUserALl.body.extractAs[EntitlementRequestsJSON]
      resultGetMyUserALl.entitlement_requests.length should be (2)
      
      {
        Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanGetEntitlementRequestsAtAnyBank.toString)
        val getALl = (v3_0Request / "entitlement-requests").GET <@(user1)
        val responseGetAll300 = makeGetRequest(getALl)
        Then("We should get a 200 and correct response json format")
        responseGetAll300.code should equal(200)
        val resultGetAll = responseGetAll300.body.extractAs[EntitlementRequestsJSON]
        resultGetAll.entitlement_requests.length should be (2)

        val getOneUserALl = (v3_0Request /"users"/resourceUser1.userId/ "entitlement-requests").GET <@(user1)
        val responseGetOneUserALl = makeGetRequest(getOneUserALl)
        Then("We should get a 200 and correct response json format")
        responseGetOneUserALl.code should equal(200)
        val resultGetOneUserALl = responseGetOneUserALl.body.extractAs[EntitlementRequestsJSON]
        resultGetOneUserALl.entitlement_requests.length should be (2)

        val getMyUserALl = (v3_0Request /"my"/ "entitlement-requests").GET <@(user1)
        val responseGetMyUserALl = makeGetRequest(getMyUserALl)
        Then("We should get a 200 and correct response json format")
        responseGetMyUserALl.code should equal(200)
        val resultGetMyUserALl = responseGetMyUserALl.body.extractAs[EntitlementRequestsJSON]
        resultGetMyUserALl.entitlement_requests.length should be (2)
      }
     
    }
    

    Scenario("create entitlement request- delete entity -missing role ", VersionOfApi, ApiEndpoint1, ApiEndpoint2) {
      When("We make a request v3.0.0")
      val postJson = s"""{"bank_id":"${testBankId1.value}", "role_name":"CanCreateBankLevelEndpointTag"}"""
      val request300 = (v3_0Request / "entitlement-requests").POST <@(user1)
      val response300 = makePostRequest(request300, postJson)
      Then("We should get a 201 and correct response json format")
      response300.code should equal(201)
      val result = response300.body.extractAs[EntitlementRequestJSON]
      result.bank_id should be (testBankId1.value)
      
      val entitlementRequestId = result.entitlement_request_id
      val deleteRequest300 = (v3_0Request / "entitlement-requests"/ entitlementRequestId ).DELETE <@(user1)
      val deleteResponse = makeDeleteRequest(deleteRequest300)
      Then("We should get a 200 and correct response json format")
      deleteResponse.code should equal(403)
      deleteResponse.body.toString contains UserHasMissingRoles should be (true)
    }

    Scenario("create entitlement request- delete entity -with role ", VersionOfApi, ApiEndpoint1, ApiEndpoint2) {

      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanDeleteEntitlementRequestsAtAnyBank.toString)

      When("We make a request v3.0.0")
      val postJson = s"""{"bank_id":"${testBankId1.value}", "role_name":"CanCreateBankLevelEndpointTag"}"""
      val request300 = (v3_0Request / "entitlement-requests").POST <@(user1)
      val response300 = makePostRequest(request300, postJson)
      Then("We should get a 201 and correct response json format")
      response300.code should equal(201)
      val result = response300.body.extractAs[EntitlementRequestJSON]
      result.bank_id should be (testBankId1.value)

      {
        val getMyUserALl = (v3_0Request /"my"/ "entitlement-requests").GET <@(user1)
        val responseGetMyUserALl = makeGetRequest(getMyUserALl)
        Then("We should get a 200 and correct response json format")
        responseGetMyUserALl.code should equal(200)
        val resultGetMyUserALl = responseGetMyUserALl.body.extractAs[EntitlementRequestsJSON]
        resultGetMyUserALl.entitlement_requests.length should be (1)
      }

      val entitlementRequestId = result.entitlement_request_id
      val deleteRequest300 = (v3_0Request / "entitlement-requests"/ entitlementRequestId ).DELETE <@(user1)
      val deleteResponse = makeDeleteRequest(deleteRequest300)
      Then("We should get a 200 and correct response json format")
      deleteResponse.code should equal(200)

      val getMyUserALl = (v3_0Request /"my"/ "entitlement-requests").GET <@(user1)
      val responseGetMyUserALl = makeGetRequest(getMyUserALl)
      Then("We should get a 200 and correct response json format")
      responseGetMyUserALl.code should equal(200)
      val resultGetMyUserALl = responseGetMyUserALl.body.extractAs[EntitlementRequestsJSON]
      resultGetMyUserALl.entitlement_requests.length should be (0)
    }

    Scenario("a super admin sees and deletes entitlement requests without stored Entitlements", VersionOfApi,
      ApiEndpoint1, ApiEndpoint2, ApiEndpoint3) {
      Given("user1 is listed in super_admin_user_ids and holds no Entitlements")
      setPropsValues("super_admin_user_ids" -> resourceUser1.userId)
      Entitlement.entitlement.vend.getEntitlementsByUserId(resourceUser1.userId).map(_.size).openOr(0) should equal(0)

      val postJson = s"""{"bank_id":"${testBankId1.value}", "role_name":"CanCreateBankLevelEndpointTag"}"""
      val response300 = makePostRequest((v3_0Request / "entitlement-requests").POST <@(user1), postJson)
      response300.code should equal(201)
      val entitlementRequestId = response300.body.extractAs[EntitlementRequestJSON].entitlement_request_id

      When("they list every entitlement request")
      val responseGetAll = makeGetRequest((v3_0Request / "entitlement-requests").GET <@(user1))
      Then("the virtual CanGetEntitlementRequestsAtAnyBank lets them")
      responseGetAll.code should equal(200)
      responseGetAll.body.extractAs[EntitlementRequestsJSON].entitlement_requests.map(_.entitlement_request_id) should contain (entitlementRequestId)

      When("they delete the request, as accepting one does")
      val deleteResponse = makeDeleteRequest((v3_0Request / "entitlement-requests" / entitlementRequestId).DELETE <@(user1))
      Then("the virtual CanDeleteEntitlementRequestsAtAnyBank lets them")
      deleteResponse.code should equal(200)
    }

  }

  private def notGrantedEmailsTo(userId: String): List[MessageOutbox] =
    MessageOutbox.bySubjectId(userId).filter(_.operationName == MessageOutbox.OPERATION_ENTITLEMENT_REQUEST_NOT_GRANTED_EMAIL)

  private def requestStillExists(entitlementRequestId: String): Boolean =
    code.entitlementrequest.MappedEntitlementRequest.findById(entitlementRequestId).isDefined

  private def addRequest(bankId: String, userId: String, roleName: String): String =
    EntitlementRequest.entitlementRequest.vend.addEntitlementRequest(bankId, userId, roleName)
      .openOrThrowException("add entitlement request").entitlementRequestId

  private val fifteenDaysInMillis = 15L * 24L * 60L * 60L * 1000L

  Feature("Entitlement requests that nobody grants are closed and the user is emailed") {

    Scenario("requests older than entitlement_requests.expire_after_days are deleted, and a validated user gets one email", VersionOfApi) {
      setPropsValues("mail.api.consumer.registered.sender.address" -> "noreply@example.com")
      Given("two requests by a user whose identity provider vouches for their email, and one by a local user who never validated theirs")
      val validatedUserId = resourceUser4.userId
      val firstRequestId = addRequest(testBankId1.value, validatedUserId, ApiRole.CanCreateCustomer.toString)
      val secondRequestId = addRequest("", validatedUserId, ApiRole.CanGetAnyUser.toString)
      val notValidatedRequestId = addRequest(testBankId1.value, resourceUser2.userId, ApiRole.CanCreateCustomer.toString)
      val emailsBefore = notGrantedEmailsTo(validatedUserId).size

      When("the expiry runs before the requests are 14 days old")
      EntitlementRequestExpiryScheduler.runOnce(new java.util.Date())
      Then("nothing is deleted")
      List(firstRequestId, secondRequestId, notValidatedRequestId).forall(requestStillExists) should equal(true)

      When("the expiry runs 15 days later")
      EntitlementRequestExpiryScheduler.runOnce(new java.util.Date(System.currentTimeMillis() + fifteenDaysInMillis))
      Then("all three requests are deleted")
      List(firstRequestId, secondRequestId, notValidatedRequestId).exists(requestStillExists) should equal(false)
      And("the validated user gets one email naming both Roles")
      val emails = notGrantedEmailsTo(validatedUserId)
      emails.size should equal(emailsBefore + 1)
      val payload = MessageOutbox.emailPayload(emails.last)
      payload.to should equal(List(resourceUser4.emailAddress))
      payload.text_content.getOrElse("") should include(ApiRole.CanCreateCustomer.toString)
      payload.text_content.getOrElse("") should include(ApiRole.CanGetAnyUser.toString)
      And("the user who has not validated their email address gets none")
      notGrantedEmailsTo(resourceUser2.userId) should equal(Nil)
    }

    Scenario("an expired request for a Role the user already holds is deleted without an email", VersionOfApi) {
      setPropsValues("mail.api.consumer.registered.sender.address" -> "noreply@example.com")
      val validatedUserId = resourceUser4.userId
      val requestId = addRequest(testBankId1.value, validatedUserId, ApiRole.CanCreateAccount.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, validatedUserId, ApiRole.CanCreateAccount.toString)
      val emailsBefore = notGrantedEmailsTo(validatedUserId).size

      EntitlementRequestExpiryScheduler.runOnce(new java.util.Date(System.currentTimeMillis() + fifteenDaysInMillis))

      requestStillExists(requestId) should equal(false)
      notGrantedEmailsTo(validatedUserId).size should equal(emailsBefore)
    }

    Scenario("deleting a request emails the user, unless the request was granted first", VersionOfApi, ApiEndpoint2) {
      setPropsValues("mail.api.consumer.registered.sender.address" -> "noreply@example.com")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanDeleteEntitlementRequestsAtAnyBank.toString)
      val validatedUserId = resourceUser4.userId
      val emailsBefore = notGrantedEmailsTo(validatedUserId).size

      When("an admin declines a request")
      val declinedRequestId = addRequest(testBankId1.value, validatedUserId, ApiRole.CanGetCustomersAtOneBank.toString)
      makeDeleteRequest((v3_0Request / "entitlement-requests" / declinedRequestId).DELETE <@(user1)).code should equal(200)
      Then("the user is emailed that it was declined")
      val emails = notGrantedEmailsTo(validatedUserId)
      emails.size should equal(emailsBefore + 1)
      MessageOutbox.emailPayload(emails.last).text_content.getOrElse("") should include(ApiRole.CanGetCustomersAtOneBank.toString)

      When("an admin accepts a request, which grants the Role and then deletes the request")
      val acceptedRequestId = addRequest(testBankId1.value, validatedUserId, ApiRole.CanUpdateCustomerEmail.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, validatedUserId, ApiRole.CanUpdateCustomerEmail.toString)
      makeDeleteRequest((v3_0Request / "entitlement-requests" / acceptedRequestId).DELETE <@(user1)).code should equal(200)
      Then("no \"not granted\" email is sent")
      notGrantedEmailsTo(validatedUserId).size should equal(emailsBefore + 1)
    }
  }

  Feature(s"Pagination and sorting for entitlement request endpoints") {

    Scenario("Get my entitlement requests with limit parameter", VersionOfApi, ApiEndpoint5) {
      // Create 3 entitlement requests
      val roles = List("CanCreateBankLevelEndpointTag", "CanGetSystemLevelEndpointTag", "CanCreateBankLevelDynamicEndpoint")
      val bankIds = List(testBankId1.value, "", testBankId1.value)
      roles.zip(bankIds).foreach { case (role, bankId) =>
        val postJson = s"""{"bank_id":"$bankId", "role_name":"$role"}"""
        val request = (v3_0Request / "entitlement-requests").POST <@(user1)
        val response = makePostRequest(request, postJson)
        response.code should equal(201)
      }

      When("We request with limit=2")
      val requestWithLimit = (v3_0Request / "my" / "entitlement-requests").GET <@(user1) <<? List(("limit", "2"))
      val responseWithLimit = makeGetRequest(requestWithLimit)
      Then("We should get a 200 and at most 2 results")
      responseWithLimit.code should equal(200)
      val resultWithLimit = responseWithLimit.body.extractAs[EntitlementRequestsJSON]
      resultWithLimit.entitlement_requests.length should be (2)

      When("We request with limit=1")
      val requestWithLimit1 = (v3_0Request / "my" / "entitlement-requests").GET <@(user1) <<? List(("limit", "1"))
      val responseWithLimit1 = makeGetRequest(requestWithLimit1)
      Then("We should get a 200 and at most 1 result")
      responseWithLimit1.code should equal(200)
      val resultWithLimit1 = responseWithLimit1.body.extractAs[EntitlementRequestsJSON]
      resultWithLimit1.entitlement_requests.length should be (1)
    }

    Scenario("Get my entitlement requests with offset parameter", VersionOfApi, ApiEndpoint5) {
      // Create 3 entitlement requests
      val roles = List("CanCreateBankLevelEndpointTag", "CanGetSystemLevelEndpointTag", "CanCreateBankLevelDynamicEndpoint")
      val bankIds = List(testBankId1.value, "", testBankId1.value)
      roles.zip(bankIds).foreach { case (role, bankId) =>
        val postJson = s"""{"bank_id":"$bankId", "role_name":"$role"}"""
        val request = (v3_0Request / "entitlement-requests").POST <@(user1)
        val response = makePostRequest(request, postJson)
        response.code should equal(201)
      }

      When("We request with offset=1")
      val requestWithOffset = (v3_0Request / "my" / "entitlement-requests").GET <@(user1) <<? List(("offset", "1"))
      val responseWithOffset = makeGetRequest(requestWithOffset)
      Then("We should get a 200 and 2 results (3 total minus 1 offset)")
      responseWithOffset.code should equal(200)
      val resultWithOffset = responseWithOffset.body.extractAs[EntitlementRequestsJSON]
      resultWithOffset.entitlement_requests.length should be (2)

      When("We request with offset=2")
      val requestWithOffset2 = (v3_0Request / "my" / "entitlement-requests").GET <@(user1) <<? List(("offset", "2"))
      val responseWithOffset2 = makeGetRequest(requestWithOffset2)
      Then("We should get a 200 and 1 result")
      responseWithOffset2.code should equal(200)
      val resultWithOffset2 = responseWithOffset2.body.extractAs[EntitlementRequestsJSON]
      resultWithOffset2.entitlement_requests.length should be (1)
    }

    Scenario("Get my entitlement requests with sort_direction parameter", VersionOfApi, ApiEndpoint5) {
      // Create 2 entitlement requests
      val postJson1 = s"""{"bank_id":"${testBankId1.value}", "role_name":"CanCreateBankLevelEndpointTag"}"""
      val request1 = (v3_0Request / "entitlement-requests").POST <@(user1)
      val response1 = makePostRequest(request1, postJson1)
      response1.code should equal(201)
      val result1 = response1.body.extractAs[EntitlementRequestJSON]

      val postJson2 = s"""{"bank_id":"", "role_name":"CanGetSystemLevelEndpointTag"}"""
      val response2 = makePostRequest(request1, postJson2)
      response2.code should equal(201)
      val result2 = response2.body.extractAs[EntitlementRequestJSON]

      When("We request with sort_direction=ASC")
      val requestAsc = (v3_0Request / "my" / "entitlement-requests").GET <@(user1) <<? List(("sort_direction", "ASC"))
      val responseAsc = makeGetRequest(requestAsc)
      Then("We should get a 200")
      responseAsc.code should equal(200)
      val resultAsc = responseAsc.body.extractAs[EntitlementRequestsJSON]
      resultAsc.entitlement_requests.length should be (2)

      When("We request with sort_direction=DESC")
      val requestDesc = (v3_0Request / "my" / "entitlement-requests").GET <@(user1) <<? List(("sort_direction", "DESC"))
      val responseDesc = makeGetRequest(requestDesc)
      Then("We should get a 200")
      responseDesc.code should equal(200)
      val resultDesc = responseDesc.body.extractAs[EntitlementRequestsJSON]
      resultDesc.entitlement_requests.length should be (2)
    }

    Scenario("Get all entitlement requests with pagination - default behavior still works", VersionOfApi, ApiEndpoint3) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanGetEntitlementRequestsAtAnyBank.toString)

      // Create 2 entitlement requests
      val postJson1 = s"""{"bank_id":"${testBankId1.value}", "role_name":"CanCreateBankLevelEndpointTag"}"""
      val request = (v3_0Request / "entitlement-requests").POST <@(user1)
      makePostRequest(request, postJson1).code should equal(201)

      val postJson2 = s"""{"bank_id":"", "role_name":"CanGetSystemLevelEndpointTag"}"""
      makePostRequest(request, postJson2).code should equal(201)

      When("We request without any pagination params")
      val getAll = (v3_0Request / "entitlement-requests").GET <@(user1)
      val responseGetAll = makeGetRequest(getAll)
      Then("We should get a 200 and all results")
      responseGetAll.code should equal(200)
      val resultGetAll = responseGetAll.body.extractAs[EntitlementRequestsJSON]
      resultGetAll.entitlement_requests.length should be (2)

      When("We request with limit=1")
      val getAllWithLimit = (v3_0Request / "entitlement-requests").GET <@(user1) <<? List(("limit", "1"))
      val responseGetAllWithLimit = makeGetRequest(getAllWithLimit)
      Then("We should get a 200 and 1 result")
      responseGetAllWithLimit.code should equal(200)
      val resultGetAllWithLimit = responseGetAllWithLimit.body.extractAs[EntitlementRequestsJSON]
      resultGetAllWithLimit.entitlement_requests.length should be (1)
    }

  }

}

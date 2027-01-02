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
import code.api.util.ApiRole
import code.api.util.ApiRole.{CanCreateAnyTransactionRequest, CanCreateScopeAtAnyBank, CanDeleteScopeAtAnyBank, CanGetAnyUser, CanGetEntitlementsForAnyUserAtAnyBank}
import code.api.util.ErrorMessages._
import code.api.v3_0_0.{CreateScopeJson, ScopeJsons}
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import code.scope.Scope
import code.setup.APIResponse
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class ScopesTest extends V400ServerSetup {
  override def beforeEach() = {
    // Default props values
    setPropsValues("require_scopes_for_all_roles"-> "false")
    setPropsValues("require_scopes_for_listed_roles"-> "")
  }
  
  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.getUsers))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.addScope))
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.getScopes))

  def addScope(consumerId: String, json: CreateScopeJson): APIResponse = {
    // When("We try to add a scope v4.0.0")
    val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanCreateScopeAtAnyBank.toString)
    val request400 = (v4_0_0_Request / "consumers" / consumerId / "scopes").POST <@ (user1)
    val response400 = makePostRequest(request400, write(json))
    Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    response400
    //Then("We should get a 201")
    //response400.code should equal(201)
    //val scope = response400.body.extract[ScopeJson]
    //scope
  }  
  def getScopes(consumerId: String): APIResponse = {
    // When("We try to add a scope v4.0.0")
    val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetEntitlementsForAnyUserAtAnyBank.toString)
    val request400 = (v4_0_0_Request / "consumers" / consumerId / "scopes").GET <@ (user1)
    val response400 = makeGetRequest(request400)
    Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    response400
  }
  

  /**
   * Those tests needs to check the app behaviour regarding next properties:
   * - require_scopes_for_all_roles=false
   * - require_scopes_for_listed_roles=CanCreateUserAuthContext,CanGetCustomersAtOneBank
   *
   */
  Feature(s"test $ApiEndpoint1 version $VersionOfApi") {

    // Consumer AND User has the Role
    // require_scopes_for_all_roles=true
    Scenario("We will call the endpoint with require_scopes_for_all_roles=true", ApiEndpoint1, VersionOfApi) {
      setPropsValues("require_scopes_for_all_roles"-> "true")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      Scope.scope.vend.addScope("", testConsumer.id.toString, CanGetAnyUser.toString)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "users" / "user_id" / resourceUser3.userId).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We get successful response")
      response400.code should equal(200)
      response400.body.extractAs[UserJsonV400].user_id should equal(resourceUser3.userId)
    }
    Scenario("We will call the endpoint with require_scopes_for_all_roles=true but without user entitlement", ApiEndpoint1, VersionOfApi) {
      setPropsValues("require_scopes_for_all_roles"-> "true")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      Scope.scope.vend.addScope("", testConsumer.id.toString, CanGetAnyUser.toString)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "users" / "user_id" / resourceUser3.userId).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We get successful response")
      response400.code should equal(403)
    }
    Scenario("We will call the endpoint with require_scopes_for_all_roles=true but without scope", ApiEndpoint1, VersionOfApi) {
      setPropsValues("require_scopes_for_all_roles"-> "true")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      // Scope.scope.vend.addScope("", testConsumer.id.toString, CanGetAnyUser.toString)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "users" / "user_id" / resourceUser3.userId).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We get successful response")
      response400.code should equal(403)
    }
    Scenario("We will call the endpoint with require_scopes_for_all_roles=true but without entitlement and scope", ApiEndpoint1, VersionOfApi) {
      setPropsValues("require_scopes_for_all_roles"-> "true")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      // Scope.scope.vend.addScope("", testConsumer.id.toString, CanGetAnyUser.toString)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "users" / "user_id" / resourceUser3.userId).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We get successful response")
      response400.code should equal(403)
    }
    
    
    // Consumer AND User has the Role
    // require_scopes_for_listed_roles=CanGetAnyUser
    Scenario("We will call the endpoint with require_scopes_for_listed_roles=CanGetAnyUser", ApiEndpoint1, VersionOfApi) {
      setPropsValues("require_scopes_for_listed_roles"-> "CanGetAnyUser")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      Scope.scope.vend.addScope("", testConsumer.id.toString, CanGetAnyUser.toString)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "users" / "user_id" / resourceUser3.userId).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We get successful response")
      response400.code should equal(200)
      response400.body.extractAs[UserJsonV400].user_id should equal(resourceUser3.userId)
    }
    Scenario("We will call the endpoint with require_scopes_for_listed_roles=CanGetAnyUser but without user entitlement", ApiEndpoint1, VersionOfApi) {
      setPropsValues("require_scopes_for_listed_roles"-> "CanGetAnyUser")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      Scope.scope.vend.addScope("", testConsumer.id.toString, CanGetAnyUser.toString)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "users" / "user_id" / resourceUser3.userId).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We get successful response")
      response400.code should equal(403)
    }
    Scenario("We will call the endpoint with require_scopes_for_listed_roles=CanGetAnyUser but without scope", ApiEndpoint1, VersionOfApi) {
      setPropsValues("require_scopes_for_listed_roles"-> "CanGetAnyUser")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      // Scope.scope.vend.addScope("", testConsumer.id.toString, CanGetAnyUser.toString)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "users" / "user_id" / resourceUser3.userId).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We get successful response")
      response400.code should equal(403)
    }
    Scenario("We will call the endpoint with require_scopes_for_listed_roles=CanGetAnyUser but without entitlement and scope", ApiEndpoint1, VersionOfApi) {
      setPropsValues("require_scopes_for_listed_roles"-> "CanGetAnyUser")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      // Scope.scope.vend.addScope("", testConsumer.id.toString, CanGetAnyUser.toString)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "users" / "user_id" / resourceUser3.userId).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We get successful response")
      response400.code should equal(403)
    }


    // Consumer has the Scope but this is not enough
    Scenario("We will call the endpoint without user entitlement but with scope", ApiEndpoint1, VersionOfApi) {
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      Scope.scope.vend.addScope("", testConsumer.id.toString, ApiRole.CanGetAnyUser.toString)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "users" / "user_id" / resourceUser3.userId).GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We get successful response")
      response400.code should equal(403)
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi") {
    Scenario("We will try to add scope to a consumer which does not exist", ApiEndpoint2, VersionOfApi) {
      val result = addScope("testConsumer.consumerId", SwaggerDefinitionsJSON.createScopeJson)
      result.code should equal(404)
    }
    Scenario("We will try to add scope to a consumer which exists", ApiEndpoint2, VersionOfApi) {
      val result = addScope(
        testConsumer.consumerId, 
        SwaggerDefinitionsJSON.createScopeJson.copy(bank_id = "", role_name = CanDeleteScopeAtAnyBank.toString())
      )
      result.code should equal(201)
      
      val scopes = getScopes(testConsumer.consumerId)
      scopes.code should equal(200)
      scopes.body.extractAs[ScopeJsons].list.exists(_.role_name == CanDeleteScopeAtAnyBank.toString())
    }
    Scenario("We will try to add scope to a consumer which exists but with incorrect role name", ApiEndpoint2, VersionOfApi) {
      val result = addScope(
        testConsumer.consumerId, 
        SwaggerDefinitionsJSON.createScopeJson.copy(bank_id = "", role_name = "IncorrectRoleName")
      )
      result.code should equal(400)
      val errorMessage = result.body.extractAs[ErrorMessage].message
      errorMessage contains IncorrectRoleName should be (true)
    }
    Scenario("We will try to add scope to a consumer which exists but with incorrect bank id", ApiEndpoint2, VersionOfApi) {
      val result = addScope(
        testConsumer.consumerId, 
        SwaggerDefinitionsJSON.createScopeJson.copy(bank_id = "InvalidBankId", role_name = CanCreateAnyTransactionRequest.toString())
      )
      result.code should equal(400)
      val errorMessage = result.body.extractAs[ErrorMessage].message
      errorMessage contains BankNotFound should be (true)
    }
    Scenario("We will try to add the same scope twice to a consumer", ApiEndpoint2, VersionOfApi) {
      // a Role no other scenario grants to this Consumer
      val json = SwaggerDefinitionsJSON.createScopeJson.copy(bank_id = "", role_name = ApiRole.canGetConfig.toString)
      try {
        addScope(testConsumer.consumerId, json).code should equal(201)
        val result = addScope(testConsumer.consumerId, json)
        result.code should equal(400)
        result.body.extractAs[ErrorMessage].message contains EntitlementAlreadyExists should be (true)
        Scope.scope.vend.getScopesByConsumerId(testConsumer.id.toString).openOrThrowException("scopes")
          .count(_.roleName == ApiRole.canGetConfig.toString) should equal(1)
      } finally {
        Scope.scope.vend.getScopesByConsumerId(testConsumer.id.toString).openOrThrowException("scopes")
          .filter(_.roleName == ApiRole.canGetConfig.toString)
          .foreach(s => Scope.scope.vend.deleteScope(net.liftweb.common.Full(s)))
      }
    }
  }
  
}

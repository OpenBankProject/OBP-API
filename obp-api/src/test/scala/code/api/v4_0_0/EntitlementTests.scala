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
import com.openbankproject.commons.model.ErrorMessage
import code.api.util.ApiRole.{CanCreateBranch, CanGetEntitlementsForAnyBank, CanGetEntitlementsForAnyUserAtAnyBank, CanGetEntitlementsForOneBank, CanUpdateBranch}
import code.api.util.ErrorMessages.{UserHasMissingRoles, _}
import code.api.util.{ApiRole, ErrorMessages}
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import code.api.util.APIUtil.OAuth._
import code.api.util.ExampleValue.bankIdExample
import code.api.v2_0_0.CreateEntitlementJSON
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class EntitlementTests extends V400ServerSetup with DefaultUsers {

   override def beforeAll(): Unit = {
     super.beforeAll()
   }

   override def afterAll(): Unit = {
     super.afterAll()
   }

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.getEntitlements))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.getEntitlementsForBank))
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.createUserWithRoles))

  Feature("Assuring that endpoint getEntitlements works as expected - v4.0.0") {

    Scenario("We try to get entitlements without login - getEntitlements", ApiEndpoint1, VersionOfApi) {
      When("We make the request")
      val requestGet = (v4_0_0_Request / "users" / resourceUser1.userId / "entitlements").GET
      val responseGet = makeGetRequest(requestGet)
      Then("We should get a 401")
      And("We should get a message: " + ErrorMessages.AuthenticatedUserIsRequired)
      val r = responseGet
      r.code should equal(401)
      r.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }

    Scenario("We try to get entitlements without credentials - getEntitlements", ApiEndpoint1, VersionOfApi) {
      When("We make the request")
      val requestGet = (v4_0_0_Request / "users" / resourceUser1.userId / "entitlements").GET <@ (user1)
      val responseGet = makeGetRequest(requestGet)
      Then("We should get a 403")
      And("We should get a message: " + s"$CanGetEntitlementsForAnyUserAtAnyBank entitlement required")
      val r = responseGet
      r.code should equal(403)
      r.body.extractAs[ErrorMessage].message should equal(UserHasMissingRoles + CanGetEntitlementsForAnyUserAtAnyBank)
    }

    Scenario("We try to get entitlements with credentials - getEntitlements", ApiEndpoint1, VersionOfApi) {
      When("We add required entitlement")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanGetEntitlementsForAnyUserAtAnyBank.toString)
      And("We make the request")
      val requestGet = (v4_0_0_Request / "users" / resourceUser1.userId / "entitlements").GET <@ (user1)
      val responseGet = makeGetRequest(requestGet)
      Then("We should get a 200")
      val r = responseGet
      r.code should equal(200)
    }

    Scenario("We try to get entitlements without roles - getEntitlementsForBank", ApiEndpoint2, VersionOfApi) {
      When("We make the request")
      val requestGet = (v4_0_0_Request / "banks" / testBankId1.value / "entitlements").GET <@ (user1)
      val responseGet = makeGetRequest(requestGet)
      Then("We should get a 403")

      val r = responseGet
    r.code should equal(403)
    r.body.extractAs[ErrorMessage].message contains(CanGetEntitlementsForOneBank.toString()) should be (true)
    r.body.extractAs[ErrorMessage].message contains(CanGetEntitlementsForAnyBank.toString) should be (true)
    }

    Scenario("We try to get entitlements with CanGetEntitlementsForOneBank role - getEntitlementsForBank", ApiEndpoint2, VersionOfApi) {
      When("We add required entitlement")
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.CanGetEntitlementsForOneBank.toString)
      And("We make the request")
      val requestGet = (v4_0_0_Request / "banks" / testBankId1.value / "entitlements").GET <@ (user1)
      val responseGet = makeGetRequest(requestGet)
      Then("We should get a 200")
      val r = responseGet
    r.body.extractAs[EntitlementsJsonV400]
    r.code should equal(200)
    }

    Scenario("We try to get entitlements with CanGetEntitlementsForAnyBank role - getEntitlementsForBank", ApiEndpoint2, VersionOfApi) {
      When("We add required entitlement")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanGetEntitlementsForAnyBank.toString)
      And("We make the request")
      val requestGet = (v4_0_0_Request / "banks" / testBankId1.value / "entitlements").GET <@ (user1)
      val responseGet = makeGetRequest(requestGet)
      Then("We should get a 200")
      val r = responseGet
    r.body.extractAs[EntitlementsJsonV400]
    r.code should equal(200)
    }

    Scenario("We try to - createUserWithRoles - not roles, only grant the roles the login user has ", ApiEndpoint3, VersionOfApi) {
      And("We make the request")
      val createEntitlements = List(CreateEntitlementJSON(
        bank_id = testBankId1.value,
        role_name = CanCreateBranch.toString()
      ), CreateEntitlementJSON(
        bank_id = testBankId1.value,
        role_name = CanUpdateBranch.toString()
      ))
      val postJson = SwaggerDefinitionsJSON.postCreateUserWithRolesJsonV400.copy(roles= createEntitlements)
      val requestGet = (v4_0_0_Request / "user-entitlements").GET <@ (user1)
      val responseGet = makePostRequest(requestGet, write(postJson))
      Then("We should get a 200")
      val r = responseGet
    r.code should equal(400)
    r.body.toString contains (EntitlementCannotBeGranted) shouldBe(true)
    }

    Scenario("We try to - createUserWithRoles - wrong user provider ", ApiEndpoint3, VersionOfApi) {
      And("We make the request")
      val createEntitlements = List(CreateEntitlementJSON(
        bank_id = testBankId1.value,
        role_name = CanCreateBranch.toString()
      ), CreateEntitlementJSON(
        bank_id = testBankId1.value,
        role_name = CanUpdateBranch.toString()
      ))
      val postJson = SwaggerDefinitionsJSON.postCreateUserWithRolesJsonV400.copy(provider ="xx", roles= createEntitlements)
      val requestGet = (v4_0_0_Request / "user-entitlements").GET <@ (user1)
      val responseGet = makePostRequest(requestGet, write(postJson))
      Then("We should get a 200")
      val r = responseGet
    r.code should equal(400)
    r.body.toString contains (InvalidUserProvider) shouldBe(true)
    }
    
    Scenario("We try to - createUserWithRoles", ApiEndpoint3, VersionOfApi) {
      When("We add required entitlement")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateEntitlementAtAnyBank.toString)
      And("We make the request")
      val createEntitlements = List(CreateEntitlementJSON(
        bank_id = testBankId1.value,
        role_name = CanCreateBranch.toString()
      ), CreateEntitlementJSON(
        bank_id = testBankId1.value,
        role_name = CanUpdateBranch.toString()
      ))
      val postJson = SwaggerDefinitionsJSON.postCreateUserWithRolesJsonV400.copy(roles= createEntitlements)
      val requestGet = (v4_0_0_Request / "user-entitlements").GET <@ (user1)
      val responseGet = makePostRequest(requestGet, write(postJson))
      Then("We should get a 200")
      val r = responseGet
    val entitlements = r.body.extractAs[EntitlementsJsonV400]
    r.code should equal(201)
    entitlements.list.length should be (2)
    }
  }


 }
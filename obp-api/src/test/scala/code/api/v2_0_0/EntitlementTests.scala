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

package code.api.v2_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import com.openbankproject.commons.model.ErrorMessage
import code.api.util.APIUtil.OAuth._
import code.api.util.APIUtil.extractErrorMessageCode
import code.api.util.ApiRole.CanGetEntitlementsForAnyUserAtAnyBank
import code.api.util.ErrorMessages.{UserHasMissingRoles, _}
import code.api.util.{ApiRole, ErrorMessages}
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import org.json4s.native.Serialization.write

class EntitlementTests extends V200ServerSetup with DefaultUsers {
  private val weMakeTheRequest = "We make the request"

   override def beforeAll(): Unit = {
     super.beforeAll()
   }

   override def afterAll(): Unit = {
     super.afterAll()
   }

  Feature("Assuring that endpoint getEntitlements works as expected - v2.0.0") {

    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("We try to get entitlements without login - getEntitlements") {
      // When("We make the request")
      // val requestGet = (v2_0Request / "users" / resourceUser1.userId / "entitlements").GET
      // val responseGet = makeGetRequest(requestGet)
      // Then("We should get a 401")
      // responseGet.code should equal(401)
      // And("We should get a message: " + ErrorMessages.AuthenticatedUserIsRequired)
      // responseGet.body.extract[ErrorMessage].message should equal (ErrorMessages.AuthenticatedUserIsRequired)

    // }

    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("We try to get entitlements without roles - getEntitlements") {
      // When("We make the request")
      // val requestGet = (v2_0Request / "users" / resourceUser1.userId / "entitlements").GET <@ (user1)
      // val responseGet = makeGetRequest(requestGet)
      // Then("We should get a 403")
      // responseGet.code should equal(403)
      // And("We should get a message: " + s"$CanGetEntitlementsForAnyUserAtAnyBank entitlement required")
      // responseGet.body.extract[ErrorMessage].message should equal (UserHasMissingRoles + CanGetEntitlementsForAnyUserAtAnyBank)
    // }

    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("We try to get entitlements with roles - getEntitlements") {
      // When("We add required entitlement")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanGetEntitlementsForAnyUserAtAnyBank.toString)
      // And("We make the request")
      // val requestGet = (v2_0Request / "users" / resourceUser1.userId / "entitlements").GET <@ (user1)
      // val responseGet = makeGetRequest(requestGet)
      // Then("We should get a 200")
      // responseGet.code should equal(200)
    // }

    Scenario("We try to delete some entitlement - deleteEntitlement") {
      When("We add required entitlement")
      val ent = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanGetAnyUser.toString).openOrThrowException(attemptedToOpenAnEmptyBox)
      And(weMakeTheRequest)
      val requestDelete = (v2_0Request / "users" / resourceUser1.userId / "entitlement" / ent.entitlementId).DELETE <@ (user1)
      And("We grant the role to the user")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canDeleteEntitlementAtAnyBank.toString)
      val responseDelete = makeDeleteRequest(requestDelete)
      Then("We should get a 204")
      responseDelete.code should equal(204)
    }

    Scenario("We try to create entitlement - addEntitlement-canCreateEntitlementAtOneBank") {
      val requestBody = SwaggerDefinitionsJSON.createEntitlementJSON
      And(weMakeTheRequest)
      val requestPost = (v2_0Request / "users" / resourceUser1.userId / "entitlements").POST <@ (user1)
      And("We grant the role to the user")
      val responsePost = makePostRequest(requestPost , write(requestBody))

      Then("We should get a 403")
      responsePost.code should equal(403)
      responsePost.body.toString contains (extractErrorMessageCode(UserHasMissingRoles)) should be (true)

      Then("We grant the canCreateEntitlementAtOneBank role")
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canCreateEntitlementAtOneBank.toString)
      
      Then("We call addEntitlement with canCreateEntitlementAtOneBank, but wrong bankId .")
      val responsePost2 = makePostRequest(requestPost , write(requestBody))
      responsePost2.code should equal(403)

      Then("We call addEntitlement with canCreateEntitlementAtOneBank.")
      val requestBody2 = SwaggerDefinitionsJSON.createEntitlementJSON.copy(bank_id = testBankId1.value)
      val responsePost3 = makePostRequest(requestPost , write(requestBody2))
      
      Then("We should get a 201")
      responsePost3.code should equal(201)
      responsePost3.body.extractAs[EntitlementJSON].bank_id should equal(testBankId1.value) 
    }

    Scenario("We try to create entitlement - addEntitlement-canCreateEntitlementAtAnyBank") {
      val requestBody = SwaggerDefinitionsJSON.createEntitlementJSON.copy(bank_id = testBankId1.value)
      And(weMakeTheRequest)
      val requestPost = (v2_0Request / "users" / resourceUser1.userId / "entitlements").POST <@ (user1)
      And("We grant the role to the user")
      val responsePost = makePostRequest(requestPost , write(requestBody))

      Then("We should get a 403")
      responsePost.code should equal(403)
      responsePost.body.toString contains (extractErrorMessageCode(UserHasMissingRoles)) should be (true)

      Then("We grant the canCreateEntitlementAtOneBank role")
      Entitlement.entitlement.vend.addEntitlement("wrongbankId", resourceUser1.userId, ApiRole.canCreateEntitlementAtOneBank.toString)

      Then("We call addEntitlement with canCreateEntitlementAtOneBank, but wrong bankId .")
      val responsePost2 = makePostRequest(requestPost , write(requestBody))
      responsePost2.code should equal(403)

      Then("We call addEntitlement with canCreateEntitlementAtOneBank, but correct bankId .")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canCreateEntitlementAtAnyBank.toString)
      val responsePost3 = makePostRequest(requestPost , write(requestBody))

      Then("We should get a 201")
      responsePost3.code should equal(201)
      responsePost3.body.extractAs[EntitlementJSON].bank_id should equal(testBankId1.value)
    }

    // SYS is the system space of Dynamic Entities, where their Roles are granted although no Bank has
    // that id. API Manager accepts an Entitlement Request by calling this endpoint at v6.0.0, which
    // cascades to this v2.0.0 handler, so it has to accept SYS as v7.0.0 does.
    Scenario("We try to create entitlement - addEntitlement at SYS, the system space of Dynamic Entities") {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canCreateEntitlementAtAnyBank.toString)
      val requestBody = SwaggerDefinitionsJSON.createEntitlementJSON.copy(
        bank_id = code.api.Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, role_name = ApiRole.canGetDynamicEntityDefinitions.toString)

      When("the Role is granted at SYS through the v6.0.0 URL, as API Manager does")
      val requestPost = (baseRequest / "obp" / "v6.0.0" / "users" / resourceUser2.userId / "entitlements").POST <@ (user1)
      val responsePost = makePostRequest(requestPost, write(requestBody))

      Then("it is granted, not refused as an unknown bank")
      responsePost.code should equal(201)
      responsePost.body.extractAs[EntitlementJSON].bank_id should equal(code.api.Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID)

      And("a bank id that is neither SYS nor a Bank is still refused")
      val unknownBank = makePostRequest(requestPost, write(requestBody.copy(bank_id = "no-such-bank")))
      unknownBank.code should equal(400)
      unknownBank.body.toString contains (extractErrorMessageCode(BankNotFound)) should be (true)
    }
  }


 }
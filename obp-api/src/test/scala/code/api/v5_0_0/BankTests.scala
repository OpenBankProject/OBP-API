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
import code.api.Constant.{INCOMING_SETTLEMENT_ACCOUNT_ID, OUTGOING_SETTLEMENT_ACCOUNT_ID}
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.postBankJson500
import code.api.util.ApiRole.CanCreateBank
import code.api.util.ErrorMessages.UserHasMissingRoles
import code.api.util.{APIUtil, ApiRole, ErrorMessages, NewStyle}
import code.api.util.APIUtil.OAuth._
import code.api.v1_2_1.BankRoutingJsonV121
import code.api.v5_0_0.Http4s500.Implementations5_0_0
import code.entitlement.Entitlement
import code.setup.{APIResponse, DefaultUsers}
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{AccountId, BankId, ErrorMessage}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._

class BankTests extends V500ServerSetup with DefaultUsers {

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
  object VersionOfApi extends Tag(ApiVersion.v5_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations5_0_0.createBank))
  object ApiEndpoint2 extends Tag(nameOf(Implementations5_0_0.getBank))
  object ApiEndpoint3 extends Tag(nameOf(Implementations5_0_0.updateBank))

  Feature(s"Assuring that endpoint createBank works as expected - $VersionOfApi") {

    Scenario("We try to consume endpoint createBank - Anonymous access", ApiEndpoint1, VersionOfApi) {
      When("We make the request")
      val request = (v5_0_0_Request / "banks").POST
      val response = makePostRequest(request, write(postBankJson500))
      Then("We should get a 401")
      And("We should get a message: " + ErrorMessages.AuthenticatedUserIsRequired)
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }

    Scenario("We try to consume endpoint createBank without proper role - Authorized access", ApiEndpoint1, VersionOfApi) {
      When("We make the request")
      val request = (v5_0_0_Request / "banks").POST <@ (user1)
      val response = makePostRequest(request, write(postBankJson500))
      Then("We should get a 403")
      And("We should get a message: " + s"$CanCreateBank entitlement required")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should equal(UserHasMissingRoles + CanCreateBank)
    }

    Scenario("We try to consume endpoint createBank with proper role - Authorized access", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, VersionOfApi) {
      When("We add required entitlement")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateBank.toString)
      And("We make the request")
      val firstFullName = "A new full name"
      val secondFullName = "A second new full name"
      val postBank = postBankJson500.copy(id = Some(APIUtil.generateUUID().substring(25)))
      val bankId = postBank.id.getOrElse("some_bank_id")
      val request = (v5_0_0_Request / "banks").POST <@ (user1)
      val requestPut = (v5_0_0_Request / "banks").PUT <@ (user1)
      val before = Await.result(
        NewStyle.function.getEntitlementsByUserId(resourceUser1.userId, None), 10.seconds
      ).exists(e => e.roleName == ApiRole.CanCreateEntitlementAtOneBank.toString && e.bankId == bankId)
      val response = makePostRequest(request, write(postBank))
      val after = Await.result(
        NewStyle.function.getEntitlementsByUserId(resourceUser1.userId, None), 10.seconds
      ).exists(e => e.roleName == ApiRole.CanCreateEntitlementAtOneBank.toString && e.bankId == bankId)
      val requestGet = (v5_0_0_Request / "banks" / bankId).GET <@ (user1)
      val responseGet = makeGetRequest(requestGet)
      val secondResponse = makePostRequest(request, write(postBank))
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.CanUpdateBankAtOneBank.toString)
      val putResponse = makePutRequest(requestPut, write(postBank.copy(full_name = Some(firstFullName))))
      val secondPutResponse = makePutRequest(requestPut, write(postBank.copy(full_name = Some(secondFullName))))
      Then("We should get a 201")
      before should equal(false) // Before we create a bank there is no role CanCreateEntitlementAtOneBank
      after should equal(true) // After we create a bank there is a role CanCreateEntitlementAtOneBank
      response.code should equal(201)
      Then("Default settlement accounts should be created")
      val defaultOutgoingAccount = Await.result(
        NewStyle.function.checkBankAccountExists(BankId(postBank.id.getOrElse("")), AccountId(OUTGOING_SETTLEMENT_ACCOUNT_ID), None), 10.seconds)
      val defaultIncomingAccount = Await.result(
        NewStyle.function.checkBankAccountExists(BankId(postBank.id.getOrElse("")), AccountId(INCOMING_SETTLEMENT_ACCOUNT_ID), None), 10.seconds)
      defaultOutgoingAccount._1.accountId.value should equal(OUTGOING_SETTLEMENT_ACCOUNT_ID)
      defaultIncomingAccount._1.accountId.value should equal(INCOMING_SETTLEMENT_ACCOUNT_ID)
      Then("We should get a 200")
      responseGet.code should equal(200)
      responseGet.body.extractAs[BankJson500].bank_code should equal(postBank.bank_code)
      secondResponse.code should equal(400)
      secondResponse.body.extractAs[ErrorMessage].message should equal(ErrorMessages.bankIdAlreadyExists)
      putResponse.code should equal(200)
      putResponse.body.extractAs[BankJson500].full_name should equal(firstFullName)
      secondPutResponse.code should equal(200)
      secondPutResponse.body.extractAs[BankJson500].full_name should equal(secondFullName)
    }

    Scenario("We create a bank without an id - creator Roles are held at the new bank id", ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateBank.toString)
      When("We POST a bank with no id")
      val request = (v5_0_0_Request / "banks").POST <@ (user1)
      val response = makePostRequest(request, write(postBankJson500.copy(id = None, bank_routings = None)))
      Then("We should get a 201 and the Roles at the generated bank id, none at the empty one")
      response.code should equal(201)
      val createdBankId = response.body.extractAs[BankJson500].id
      createdBankId should not be empty
      val entitlements = Await.result(
        NewStyle.function.getEntitlementsByUserId(resourceUser1.userId, None), 10.seconds)
      entitlements.exists(e => e.roleName == ApiRole.CanCreateEntitlementAtOneBank.toString && e.bankId == createdBankId) should equal(true)
      entitlements.exists(e => e.roleName == ApiRole.CanCreateEntitlementAtOneBank.toString && e.bankId == "") should equal(false)
      entitlements.exists(e => e.roleName == ApiRole.CanReadDynamicResourceDocsAtOneBank.toString && e.bankId == "") should equal(false)
    }

    Scenario("Update Bank refuses a user who may only create banks", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateBank.toString)
      val bankId = APIUtil.generateUUID().substring(25)
      val bic = ("T" + APIUtil.generateUUID().substring(0, 3) + "ZZ22").toUpperCase
      val created = makePostRequest((v5_0_0_Request / "banks").POST <@ (user1),
        write(postBankJson500.copy(id = Some(bankId), bank_routings = Some(List(BankRoutingJsonV121("BIC", bic))))))
      created.code should equal(201)
      When("user2, who holds only CanCreateBank, updates that bank")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser2.userId, ApiRole.CanCreateBank.toString)
      val response = makePutRequest((v5_0_0_Request / "banks").PUT <@ (user2),
        write(postBankJson500.copy(id = Some(bankId), full_name = Some("Taken over"), bank_routings = Some(Nil))))
      Then("We should get a 403 naming the Update Bank Roles")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should equal(
        s"$UserHasMissingRoles ${ApiRole.canUpdateBank} or ${ApiRole.canUpdateBankAtOneBank}")
      And("the bank keeps its BIC")
      val read = makeGetRequest((v5_0_0_Request / "banks" / bankId).GET <@ (user1))
      read.body.extractAs[BankJson500].bank_routings should contain(BankRoutingJsonV121("BIC", bic))
    }

    Scenario("Update Bank without bank_routings keeps the bank's routings", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateBank.toString)
      val bankId = APIUtil.generateUUID().substring(25)
      val bic = ("T" + APIUtil.generateUUID().substring(0, 3) + "ZZ22").toUpperCase
      makePostRequest((v5_0_0_Request / "banks").POST <@ (user1),
        write(postBankJson500.copy(id = Some(bankId), bank_routings = Some(List(BankRoutingJsonV121("BIC", bic)))))).code should equal(201)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.CanUpdateBankAtOneBank.toString)
      When("the bank is updated with no bank_routings in the body")
      val response = makePutRequest((v5_0_0_Request / "banks").PUT <@ (user1),
        write(postBankJson500.copy(id = Some(bankId), full_name = Some("Renamed"), bank_routings = None)))
      Then("We should get a 200 and the BIC is still there")
      response.code should equal(200)
      response.body.extractAs[BankJson500].full_name should equal("Renamed")
      response.body.extractAs[BankJson500].bank_routings should contain(BankRoutingJsonV121("BIC", bic))
    }

    Scenario("A bank Role held at the empty bank id does not count", ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser2.userId, ApiRole.CanCreateEntitlementAtOneBank.toString)
      APIUtil.hasEntitlement("", resourceUser2.userId, ApiRole.canCreateEntitlementAtOneBank) should equal(false)
    }
  }

 }
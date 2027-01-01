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

package code.api.v5_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON._
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.{ApiRole, ErrorMessages}
import code.api.util.ErrorMessages.{AtmAttributeNotFound, AtmNotFoundByAtmId, UserHasMissingRoles}
import code.api.v5_1_0.Http4s510.Implementations5_1_0
import code.atmattribute.DoobieAtmAttributeProvider
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.enums.AtmAttributeType
import com.openbankproject.commons.model.{AtmId, BankId, ErrorMessage}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration.Duration

class AtmAttributeTest extends V510ServerSetup with DefaultUsers {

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
  object VersionOfApi extends Tag(ApiVersion.v5_1_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations5_1_0.createAtmAttribute))
  object ApiEndpoint2 extends Tag(nameOf(Implementations5_1_0.updateAtmAttribute))
  object ApiEndpoint3 extends Tag(nameOf(Implementations5_1_0.deleteAtmAttribute))
  object ApiEndpoint4 extends Tag(nameOf(Implementations5_1_0.getAtmAttributes))
  object ApiEndpoint5 extends Tag(nameOf(Implementations5_1_0.getAtmAttribute))

  lazy val bankId = randomBankId
  lazy val atmId = createAtmAtBank(bankId).id.getOrElse("")

  Feature(s"Assuring that endpoint $ApiEndpoint1 works as expected - $VersionOfApi") {
    Scenario(s"We try to consume endpoint $ApiEndpoint1 - Anonymous access", ApiEndpoint1, VersionOfApi) {
      When("We make the request")
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms" / atmId / "attributes").POST
      val responseGet = makePostRequest(requestGet, write(atmAttributeJsonV510))
      Then("We should get a 401")
      And("We should get a message: " + ErrorMessages.AuthenticatedUserIsRequired)
      responseGet.code should equal(401)
      responseGet.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint1 without proper role - Authorized access", ApiEndpoint1, VersionOfApi) {
      When("We make the request")
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms" / atmId / "attributes").POST <@ (user1)
      val responseGet = makePostRequest(requestGet, write(atmAttributeJsonV510))
      Then("We should get a 403")
      And("We should get a message: " + s"$CanCreateAtmAttribute entitlement required")
      responseGet.code should equal(403)
      responseGet.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles + CanCreateAtmAttribute)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint1 with proper role but invalid ATM - Authorized access", ApiEndpoint1, VersionOfApi) {
      When("We make the request")
      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.CanCreateAtmAttribute.toString)
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId-invalid" / "attributes").POST <@ (user1)
      val responseGet = makePostRequest(requestGet, write(atmAttributeJsonV510))
      Then("We should get a 404")
      And("We should get a message: " + s"$AtmNotFoundByAtmId")
      responseGet.code should equal(404)
      responseGet.body.extractAs[ErrorMessage].message should startWith(AtmNotFoundByAtmId)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint1 with proper systemm role but invalid ATM - Authorized access", ApiEndpoint1, VersionOfApi) {
      When("We make the request")
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAttributeAtAnyBank.toString)
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId-invalid" / "attributes").POST <@ (user1)
      val responseGet = makePostRequest(requestGet, write(atmAttributeJsonV510))
      Then("We should get a 404")
      And("We should get a message: " + s"$AtmNotFoundByAtmId")
      responseGet.code should equal(404)
      responseGet.body.extractAs[ErrorMessage].message should startWith(AtmNotFoundByAtmId)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }


  Feature(s"Assuring that endpoint $ApiEndpoint2 works as expected - $VersionOfApi") {
    Scenario(s"We try to consume endpoint $ApiEndpoint2 - Anonymous access", ApiEndpoint2, VersionOfApi) {
      When("We make the request")
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms" / atmId / "attributes" / "DOES_NOT_MATTER").PUT
      val responseGet = makePutRequest(requestGet, write(atmAttributeJsonV510))
      Then("We should get a 401")
      And("We should get a message: " + ErrorMessages.AuthenticatedUserIsRequired)
      responseGet.code should equal(401)
      responseGet.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint2 without proper role - Authorized access", ApiEndpoint2, VersionOfApi) {
      When("We make the request")
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms" / atmId / "attributes" / "DOES_NOT_MATTER").PUT <@ (user1)
      val responseGet = makePutRequest(requestGet, write(atmAttributeJsonV510))
      Then("We should get a 403")
      And("We should get a message: " + s"$CanUpdateAtmAttribute entitlement required")
      responseGet.code should equal(403)
      responseGet.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles + CanUpdateAtmAttribute)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint2 with proper role but invalid ATM - Authorized access", ApiEndpoint2, VersionOfApi) {
      When("We make the request")
      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.CanUpdateAtmAttribute.toString)
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId-invalid" / "attributes" / "DOES_NOT_MATTER").PUT <@ (user1)
      val responseGet = makePutRequest(requestGet, write(atmAttributeJsonV510))
      Then("We should get a 404")
      And("We should get a message: " + s"$AtmNotFoundByAtmId")
      responseGet.code should equal(404)
      responseGet.body.extractAs[ErrorMessage].message should startWith(AtmNotFoundByAtmId)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint2 with proper system role but invalid ATM - Authorized access", ApiEndpoint2, VersionOfApi) {
      When("We make the request")
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanUpdateAtmAttributeAtAnyBank.toString)
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId-invalid" / "attributes" / "DOES_NOT_MATTER").PUT <@ (user1)
      val responseGet = makePutRequest(requestGet, write(atmAttributeJsonV510))
      Then("We should get a 404")
      And("We should get a message: " + s"$AtmNotFoundByAtmId")
      responseGet.code should equal(404)
      responseGet.body.extractAs[ErrorMessage].message should startWith(AtmNotFoundByAtmId)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
    Scenario(s"We try to update an ATM attribute of another bank via $ApiEndpoint2 - Authorized access", ApiEndpoint2, VersionOfApi) {
      Given("An ATM attribute that belongs to another bank's ATM")
      val otherBankId = BankId("other-" + java.util.UUID.randomUUID().toString)
      val otherAtmId = AtmId("other-" + java.util.UUID.randomUUID().toString)
      val otherAttribute = Await.result(
        DoobieAtmAttributeProvider.createOrUpdateAtmAttribute(
          otherBankId, otherAtmId, None, "other-name", AtmAttributeType.STRING, "other-value", Some(true)),
        Duration(30, "seconds")).openOrThrowException("the test attribute could not be created")
      val ownAtmId = createAtmAtBank(bankId).id.getOrElse("")
      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.CanUpdateAtmAttribute.toString)
      When("We update it through the bank and ATM in the path")
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / ownAtmId / "attributes" / otherAttribute.atmAttributeId).PUT <@ (user1)
      val response = makePutRequest(request, write(atmAttributeJsonV510))
      Then("We should get a 404 and the attribute should be unchanged")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(AtmAttributeNotFound)
      val stored = Await.result(DoobieAtmAttributeProvider.getAtmAttributeById(otherAttribute.atmAttributeId), Duration(30, "seconds"))
        .openOrThrowException("the test attribute should still exist")
      stored.bankId should equal(otherBankId)
      stored.atmId should equal(otherAtmId)
      stored.value should equal("other-value")
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }



  Feature(s"Assuring that endpoint $ApiEndpoint3 works as expected - $VersionOfApi") {
    Scenario(s"We try to consume endpoint $ApiEndpoint3 - Anonymous access", ApiEndpoint3, VersionOfApi) {
      When("We make the request")
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / atmId / "attributes" / "DOES_NOT_MATTER").DELETE
      val response = makeDeleteRequest(request)
      Then("We should get a 401")
      And("We should get a message: " + ErrorMessages.AuthenticatedUserIsRequired)
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint3 without proper role - Authorized access", ApiEndpoint3, VersionOfApi) {
      When("We make the request")
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / atmId / "attributes" / "DOES_NOT_MATTER").DELETE <@ (user1)
      val response = makeDeleteRequest(request)
      Then("We should get a 403")
      And("We should get a message: " + s"$CanDeleteAtmAttribute entitlement required")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles + CanDeleteAtmAttribute)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint3 with proper role but invalid ATM - Authorized access", ApiEndpoint3, VersionOfApi) {
      When("We make the request")
      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.CanDeleteAtmAttribute.toString)
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId-invalid" / "attributes" / "DOES_NOT_MATTER").DELETE <@ (user1)
      val response = makeDeleteRequest(request)
      Then("We should get a 404")
      And("We should get a message: " + s"$AtmNotFoundByAtmId")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(AtmNotFoundByAtmId)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint3 with proper system role but invalid ATM - Authorized access", ApiEndpoint3, VersionOfApi) {
      When("We make the request")
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanDeleteAtmAttributeAtAnyBank.toString)
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId-invalid" / "attributes" / "DOES_NOT_MATTER").DELETE <@ (user1)
      val response = makeDeleteRequest(request)
      Then("We should get a 404")
      And("We should get a message: " + s"$AtmNotFoundByAtmId")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(AtmNotFoundByAtmId)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
    Scenario(s"We try to delete an ATM attribute of another bank or ATM via $ApiEndpoint3 - Authorized access", ApiEndpoint3, VersionOfApi) {
      def createAttribute(attributeBankId: BankId, attributeAtmId: AtmId) = Await.result(
        DoobieAtmAttributeProvider.createOrUpdateAtmAttribute(
          attributeBankId, attributeAtmId, None, "a-name", AtmAttributeType.STRING, "a-value", Some(true)),
        Duration(30, "seconds")).openOrThrowException("the test attribute could not be created")
      def isStored(attributeId: String) =
        Await.result(DoobieAtmAttributeProvider.getAtmAttributeById(attributeId), Duration(30, "seconds")).isDefined

      Given("An attribute of the ATM in the path, one of another ATM of the bank, and one of another bank")
      val ownAtmId = createAtmAtBank(bankId).id.getOrElse("")
      val ownAttribute = createAttribute(BankId(bankId), AtmId(ownAtmId))
      val otherAtmAttribute = createAttribute(BankId(bankId), AtmId("other-" + java.util.UUID.randomUUID().toString))
      val otherBankAttribute = createAttribute(BankId("other-" + java.util.UUID.randomUUID().toString), AtmId(ownAtmId))
      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.CanDeleteAtmAttribute.toString)
      def deleteAttribute(attributeId: String) = makeDeleteRequest(
        (v5_1_0_Request / "banks" / bankId / "atms" / ownAtmId / "attributes" / attributeId).DELETE <@ (user1))

      for (otherAttribute <- List(otherAtmAttribute, otherBankAttribute)) {
        When("We delete an attribute that the ATM in the path does not have")
        val response = deleteAttribute(otherAttribute.atmAttributeId)
        Then("We should get a 404 and the attribute should still exist")
        response.code should equal(404)
        response.body.extractAs[ErrorMessage].message should startWith(AtmAttributeNotFound)
        isStored(otherAttribute.atmAttributeId) should equal(true)
      }

      When("We delete an attribute id that does not exist")
      val unknownResponse = deleteAttribute("DOES_NOT_EXIST")
      Then("We should get the same 404")
      unknownResponse.code should equal(404)
      unknownResponse.body.extractAs[ErrorMessage].message should startWith(AtmAttributeNotFound)

      When("We delete the attribute of the ATM in the path")
      val ownResponse = deleteAttribute(ownAttribute.atmAttributeId)
      Then("We should get a 204 and the attribute should be gone")
      ownResponse.code should equal(204)
      isStored(ownAttribute.atmAttributeId) should equal(false)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }


  Feature(s"Assuring that endpoint $ApiEndpoint4 works as expected - $VersionOfApi") {
    Scenario(s"We try to consume endpoint $ApiEndpoint4 - Anonymous access", ApiEndpoint4, VersionOfApi) {
      When("We make the request")
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / atmId / "attributes").GET
      val response = makeGetRequest(request)
      Then("We should get a 401")
      And("We should get a message: " + ErrorMessages.AuthenticatedUserIsRequired)
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint4 without proper role - Authorized access", ApiEndpoint4, VersionOfApi) {
      When("We make the request")
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / atmId / "attributes").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 403")
      And("We should get a message: " + s"$CanGetAtmAttribute entitlement required")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles + CanGetAtmAttribute)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint4 with proper role but invalid ATM - Authorized access", ApiEndpoint4, VersionOfApi) {
      When("We make the request")
      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.CanGetAtmAttribute.toString)
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId-invalid" / "attributes").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 404")
      And("We should get a message: " + s"$AtmNotFoundByAtmId")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(AtmNotFoundByAtmId)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint4 with proper system role but invalid ATM - Authorized access", ApiEndpoint4, VersionOfApi) {
      When("We make the request")
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanGetAtmAttributeAtAnyBank.toString)
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId-invalid" / "attributes").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 404")
      And("We should get a message: " + s"$AtmNotFoundByAtmId")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(AtmNotFoundByAtmId)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }
  
  Feature(s"Assuring that endpoint $ApiEndpoint5 works as expected - $VersionOfApi") {
    Scenario(s"We try to consume endpoint $ApiEndpoint4 - Anonymous access", ApiEndpoint5, VersionOfApi) {
      When("We make the request")
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / atmId / "attributes" / "DOES_NOT_MATTER").GET
      val response = makeGetRequest(request)
      Then("We should get a 401")
      And("We should get a message: " + ErrorMessages.AuthenticatedUserIsRequired)
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint5 without proper role - Authorized access", ApiEndpoint5, VersionOfApi) {
      When("We make the request")
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / atmId / "attributes" / "DOES_NOT_MATTER").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 403")
      And("We should get a message: " + s"$CanGetAtmAttribute entitlement required")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles + CanGetAtmAttribute)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint5 with proper role but invalid ATM - Authorized access", ApiEndpoint5, VersionOfApi) {
      When("We make the request")
      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.CanGetAtmAttribute.toString)
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId-invalid" / "attributes" / "DOES_NOT_MATTER").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 404")
      And("We should get a message: " + s"$AtmNotFoundByAtmId")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(AtmNotFoundByAtmId)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint5 with proper system role but invalid ATM - Authorized access", ApiEndpoint5, VersionOfApi) {
      When("We make the request")
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanGetAtmAttributeAtAnyBank.toString)
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId-invalid" / "attributes" / "DOES_NOT_MATTER").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 404")
      And("We should get a message: " + s"$AtmNotFoundByAtmId")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(AtmNotFoundByAtmId)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
    Scenario(s"We try to get an ATM attribute of another bank via $ApiEndpoint5 - Authorized access", ApiEndpoint5, VersionOfApi) {
      Given("An ATM attribute that belongs to another bank's ATM")
      val otherBankId = BankId("other-" + java.util.UUID.randomUUID().toString)
      val otherAtmId = AtmId("other-" + java.util.UUID.randomUUID().toString)
      val otherAttribute = Await.result(
        DoobieAtmAttributeProvider.createOrUpdateAtmAttribute(
          otherBankId, otherAtmId, None, "other-name", AtmAttributeType.STRING, "other-value", Some(true)),
        Duration(30, "seconds")).openOrThrowException("the test attribute could not be created")
      val ownAtmId = createAtmAtBank(bankId).id.getOrElse("")
      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.CanGetAtmAttribute.toString)
      When("We get it through the bank and ATM in the path")
      val request = (v5_1_0_Request / "banks" / bankId / "atms" / ownAtmId / "attributes" / otherAttribute.atmAttributeId).GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 404")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(AtmAttributeNotFound)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }


 }
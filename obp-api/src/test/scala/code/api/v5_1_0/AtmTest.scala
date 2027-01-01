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
import code.api.util.ErrorMessages.{AtmNotFoundByAtmId, UserHasMissingRoles}
import code.api.util.ExampleValue.atmTypeExample
import code.api.util.{ApiRole, ErrorMessages}
import code.api.v5_1_0.Http4s510.Implementations5_1_0
import code.api.util.DoobieUtil
import code.atmattribute.AtmAttributeX
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import doobie._
import doobie.implicits._
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class AtmTest extends V510ServerSetup with DefaultUsers {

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
  object ApiEndpoint1 extends Tag(nameOf(Implementations5_1_0.createAtm))
  object ApiEndpoint2 extends Tag(nameOf(Implementations5_1_0.updateAtm))
  object ApiEndpoint3 extends Tag(nameOf(Implementations5_1_0.getAtms))
  object ApiEndpoint4 extends Tag(nameOf(Implementations5_1_0.getAtm))
  object ApiEndpoint5 extends Tag(nameOf(Implementations5_1_0.deleteAtm))

  lazy val bankId = randomBankId

  Feature(s"Test$ApiEndpoint1 test the error cases - $VersionOfApi") {
    Scenario(s"We try to consume endpoint $ApiEndpoint1 - Anonymous access", ApiEndpoint1, VersionOfApi) {
      When("We make the request")
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms").POST
      val responseGet = makePostRequest(requestGet, write(atmJsonV510))
      Then("We should get a 401")
      And("We should get a message: " + ErrorMessages.AuthenticatedUserIsRequired)
      responseGet.code should equal(401)
      responseGet.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }

    Scenario(s"We try to consume endpoint $ApiEndpoint1 without proper role - Authorized access", ApiEndpoint1, VersionOfApi) {
      When("We make the request")
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms").POST <@ (user1)
      val responseGet = makePostRequest(requestGet, write(atmJsonV510))
      Then("We should get a 403")
      And("We should get a message: " + s"$canCreateAtmAtAnyBank or $canCreateAtm entitlement required")
      responseGet.code should equal(403)
      responseGet.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles)
      responseGet.body.extractAs[ErrorMessage].message contains (canCreateAtmAtAnyBank.toString()) shouldBe (true)
      responseGet.body.extractAs[ErrorMessage].message contains (canCreateAtm.toString()) shouldBe (true)
    }

    Scenario(s"We try to create an ATM with the id of an existing ATM via $ApiEndpoint1 - Authorized access", ApiEndpoint1, VersionOfApi) {
      Given("An ATM that already exists at the bank")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAtAnyBank.toString)
      val requestCreate = (v5_1_0_Request / "banks" / bankId / "atms").POST <@ (user1)
      val responseFirst = makePostRequest(requestCreate, write(atmJsonV510.copy(bank_id = bankId, atm_type = "original")))
      responseFirst.code should equal(201)
      val atmId = responseFirst.body.extractAs[AtmJsonV510].id.getOrElse("")
      When("We create an ATM with the same id again")
      val responseSecond = makePostRequest(requestCreate, write(atmJsonV510.copy(bank_id = bankId, id = Some(atmId), atm_type = "replaced")))
      Then("We should get a 409 and the existing ATM should be unchanged")
      responseSecond.code should equal(409)
      responseSecond.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AtmIdAlreadyExists)
      val responseGet = makeGetRequest((v5_1_0_Request / "banks" / bankId / "atms" / atmId).GET)
      responseGet.code should equal(200)
      responseGet.body.extractAs[AtmJsonV510].atm_type shouldBe ("original")
    }
  }


  Feature(s"Test$ApiEndpoint2 test the error cases - $VersionOfApi") {
    Scenario(s"We try to consume endpoint $ApiEndpoint2 - Anonymous access", ApiEndpoint2, VersionOfApi) {
      When("We make the request")
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId" ).PUT
      val responseGet = makePutRequest(requestGet, write(atmJsonV510))
      Then("We should get a 401")
      And("We should get a message: " + ErrorMessages.AuthenticatedUserIsRequired)
      responseGet.code should equal(401)
      responseGet.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint2 without proper role - Authorized access", ApiEndpoint2, VersionOfApi) {
      When("We make the request")
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId" ).PUT <@ (user1)
      val responseGet = makePutRequest(requestGet, write(atmJsonV510))
      Then("We should get a 403")
      And("We should get a message: " + s"$canCreateAtmAtAnyBank or $canCreateAtm entitlement required")
      responseGet.code should equal(403)
      responseGet.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles)
      responseGet.body.extractAs[ErrorMessage].message contains (canUpdateAtmAtAnyBank.toString()) shouldBe (true)
      responseGet.body.extractAs[ErrorMessage].message contains (canUpdateAtm.toString()) shouldBe (true)
    }
    Scenario(s"We try to consume endpoint $ApiEndpoint2 with proper role but invalid ATM - Authorized access", ApiEndpoint2, VersionOfApi) {
      When("We make the request")
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanUpdateAtmAtAnyBank.toString)
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms" / "atmId-invalid" ).PUT <@ (user1)
      val responseGet = makePutRequest(requestGet, write(atmJsonV510))
      Then("We should get a 404")
      And("We should get a message: " + s"$AtmNotFoundByAtmId")
      responseGet.code should equal(404)
      responseGet.body.extractAs[ErrorMessage].message should startWith(AtmNotFoundByAtmId)
      responseGet.body.extractAs[ErrorMessage].message contains (AtmNotFoundByAtmId) shouldBe (true)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }

  Feature(s"Test$ApiEndpoint3 test the error cases - $VersionOfApi") {
    Scenario(s"We try to consume endpoint $ApiEndpoint3 - Anonymous access", ApiEndpoint3, VersionOfApi) {
      When("We make the request")
      val request = (v5_1_0_Request / "banks" / bankId / "atms").GET
      val response = makeGetRequest(request)
      Then("We should get a 200")
      response.code should equal(200)
    }
  }

  Feature(s"Test$ApiEndpoint5 test the error cases - $VersionOfApi") {
    Scenario(s"We try to consume endpoint $ApiEndpoint5 - Anonymous access", ApiEndpoint5, VersionOfApi) {
      When("We make the request")
      val requestDelete = (v5_1_0_Request / "banks" / bankId / "atms"/ "amtId").DELETE
      val responseDelete = makeDeleteRequest(requestDelete)
      Then("We should get a 401")
      And("We should get a message: " + ErrorMessages.AuthenticatedUserIsRequired)
      responseDelete.code should equal(401)
      responseDelete.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }

    Scenario(s"We try to consume endpoint $ApiEndpoint5 without proper role - Authorized access", ApiEndpoint5, VersionOfApi) {
      When("We make the request")
      val requestDelete = (v5_1_0_Request / "banks" / bankId / "atms"/"atm1").DELETE <@ (user1)
      val responseDelete = makeDeleteRequest(requestDelete)
      Then("We should get a 403")
      And("We should get a message: " + s"$canDeleteAtmAtAnyBank or $canDeleteAtm entitlement required")
      responseDelete.code should equal(403)
      responseDelete.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles)
      responseDelete.body.extractAs[ErrorMessage].message contains (canDeleteAtmAtAnyBank.toString()) shouldBe (true)
      responseDelete.body.extractAs[ErrorMessage].message contains (canDeleteAtm.toString()) shouldBe (true)
    }
  }
  
  Feature(s"Test$ApiEndpoint1 $ApiEndpoint2  $ApiEndpoint3  $ApiEndpoint4 $ApiEndpoint5 - $VersionOfApi") {
    Scenario(s"Test the CUR methods", ApiEndpoint1, VersionOfApi) {
      When("We make the CREATE ATMs")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAtAnyBank.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanDeleteAtmAtAnyBank.toString)
      val requestCreate = (v5_1_0_Request / "banks" / bankId / "atms").POST <@ (user1)
      val responseCreate = makePostRequest(requestCreate, write(atmJsonV510.copy(
        bank_id = bankId,
        atm_type = "atm_type1",
        phone = "12345")))
      Then("We should get a 201")
      responseCreate.code should equal(201)
      responseCreate.body.extractAs[AtmJsonV510].atm_type shouldBe("atm_type1")
      responseCreate.body.extractAs[AtmJsonV510].phone shouldBe("12345")
      val atmId = responseCreate.body.extractAs[AtmJsonV510].id.getOrElse("")

      Then("We create three ATM attributes")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.CanCreateAtmAttribute.toString)
      val requestGet = (v5_1_0_Request / "banks" / bankId / "atms" / atmId / "attributes").POST <@ (user1)
      makePostRequest(requestGet, write(atmAttributeJsonV510.copy(name = "1")))
      makePostRequest(requestGet, write(atmAttributeJsonV510.copy(name = "2")))
      makePostRequest(requestGet, write(atmAttributeJsonV510.copy(name = "3")))
      
      
      Then("We Update the ATMs")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanUpdateAtmAtAnyBank.toString)
      val requestUpdate = (v5_1_0_Request / "banks" / bankId / "atms" / atmId).PUT <@ (user1)
      val responseUpdate = makePutRequest(requestUpdate, write(atmJsonV510.copy(
        bank_id = bankId,
        atm_type = "atm_type_111",
        phone = "123456")))
      Then("We should get a 201")
      responseUpdate.code should equal(201)
      responseUpdate.body.extractAs[AtmJsonV510].atm_type shouldBe ("atm_type_111")
      responseUpdate.body.extractAs[AtmJsonV510].phone shouldBe ("123456")
      
      Then("We create 2 more ATMs")
      makePostRequest(requestCreate, write(atmJsonV510.copy(
        bank_id = bankId,
        id = Some("id2"),
        atm_type = "atm_type2",
        phone = "12345-2")))
      makePostRequest(requestCreate, write(atmJsonV510.copy(
        bank_id = bankId,
        id = Some("id3"),
        atm_type = "atm_type3",
        phone = "12345-3")))
      
      Then("We Get the ATMs")
      val request = (v5_1_0_Request / "banks" / bankId / "atms").GET
      Then("We should get a 200")
      val responseGet = makeGetRequest(request)
      responseGet.code should equal(200)
      val atms = responseGet.body.extractAs[AtmsJsonV510].atms
      atms.length should be (3)
      atms(0).atm_type equals ("atm_type_111")
      atms(1).atm_type equals ("atm_type2")
      atms(2).atm_type equals ("atm_type3")
      val attibutes = atms.find(_.id == Some(atmId)).get.attributes.get
      attibutes.length shouldBe(3)
      attibutes(0).name equals ("1")
      attibutes(1).name equals ("2")
      attibutes(2).name equals ("3")


      Then("We Get the ATM")
      val requestOne = (v5_1_0_Request / "banks" / bankId / "atms" /atmId ).GET
      Then("We should get a 200")
      val responseOne = makeGetRequest(requestOne)
      
      responseOne.code should equal(200)
      val atm = responseOne.body.extractAs[AtmJsonV510]
      atm.atm_type shouldBe ("atm_type_111")
      val atmAttributes = atm.attributes.get
      atmAttributes.length shouldBe(3)
      atmAttributes(0).name equals ("1")
      atmAttributes(1).name equals ("2")
      atmAttributes(2).name equals ("3")


      Then("We Delete the ATM")
      val requestOneDelete = (v5_1_0_Request / "banks" / bankId / "atms" / atmId).DELETE<@ (user1)
      Then("We should get a 204")
      val responseOneDelete = makeDeleteRequest(requestOneDelete)
      responseOneDelete.code should equal(204)
      
      {
        Then("We Get the ATM again")
        val requestOne = (v5_1_0_Request / "banks" / bankId / "atms" / atmId).GET
        Then("We should get a 200")
        val responseOne = makeGetRequest(requestOne)

        responseOne.code should equal(404)
      }

      {
        Then("We check the atmAttributes")
        val count = DoobieUtil.runQuery(sql"SELECT COUNT(*) FROM atmattribute".query[Int].unique)
        count shouldBe(0)
      }

    }
  }

  Feature(s"Test $ApiEndpoint5 only deletes the ATM of the bank in the path - $VersionOfApi") {
    Scenario(s"Two banks have an ATM with the same id", ApiEndpoint5, VersionOfApi) {
      val sharedAtmId = "shared-atm-id"
      val bank1 = testBankId1.value
      val bank2 = testBankId2.value
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAtAnyBank.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanDeleteAtmAtAnyBank.toString)
      Entitlement.entitlement.vend.addEntitlement(bank1, resourceUser1.userId, ApiRole.CanCreateAtmAttribute.toString)
      Entitlement.entitlement.vend.addEntitlement(bank2, resourceUser1.userId, ApiRole.CanCreateAtmAttribute.toString)

      When("Both banks create an ATM with the same id, each with an attribute")
      for (bank <- List(bank1, bank2)) {
        val responseCreate = makePostRequest((v5_1_0_Request / "banks" / bank / "atms").POST <@ (user1),
          write(atmJsonV510.copy(bank_id = bank, id = Some(sharedAtmId))))
        responseCreate.code should equal(201)
        val responseAttribute = makePostRequest((v5_1_0_Request / "banks" / bank / "atms" / sharedAtmId / "attributes").POST <@ (user1),
          write(atmAttributeJsonV510.copy(name = s"attribute-of-$bank")))
        responseAttribute.code should equal(201)
      }

      When("We delete the ATM of the second bank")
      val responseDelete = makeDeleteRequest((v5_1_0_Request / "banks" / bank2 / "atms" / sharedAtmId).DELETE <@ (user1))
      responseDelete.code should equal(204)

      Then("The second bank's ATM is gone")
      makeGetRequest((v5_1_0_Request / "banks" / bank2 / "atms" / sharedAtmId).GET <@ (user1)).code should equal(404)

      And("The first bank's ATM and its attribute are still there")
      val responseGet = makeGetRequest((v5_1_0_Request / "banks" / bank1 / "atms" / sharedAtmId).GET <@ (user1))
      responseGet.code should equal(200)
      responseGet.body.extractAs[AtmJsonV510].attributes.get.map(_.name) shouldBe List(s"attribute-of-$bank1")

      makeDeleteRequest((v5_1_0_Request / "banks" / bank1 / "atms" / sharedAtmId).DELETE <@ (user1)).code should equal(204)
      locally {
        import doobie.implicits._
        code.api.util.DoobieUtil.runQuery(sql"SELECT COUNT(*) FROM atmattribute".query[Long].unique) shouldBe 0L
      }
    }
  }
}
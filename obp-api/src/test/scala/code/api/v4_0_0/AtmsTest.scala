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
import code.api.util.ApiRole.{canCreateAtm, canUpdateAtm, canUpdateAtmAtAnyBank}
import code.api.util.ErrorMessages.{$AuthenticatedUserIsRequired, UserHasMissingRoles}
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class AtmsTest extends V400ServerSetup {
  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.updateAtmSupportedCurrencies))
  object ApiEndpoint2 extends Tag("createAtm")
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.updateAtmSupportedLanguages))
  object ApiEndpoint4 extends Tag(nameOf(Implementations4_0_0.updateAtmAccessibilityFeatures))
  object ApiEndpoint5 extends Tag(nameOf(Implementations4_0_0.updateAtmServices))
  object ApiEndpoint6 extends Tag(nameOf(Implementations4_0_0.updateAtmNotes))
  object ApiEndpoint7 extends Tag(nameOf(Implementations4_0_0.updateAtmLocationCategories))
  object ApiEndpoint8 extends Tag("updateAtm")
  object ApiEndpoint9 extends Tag("getAtm")
  object ApiEndpoint10 extends Tag("getAtms")
  object ApiEndpoint11 extends Tag("deleteAtm")

  val bankId = testBankId1;
  val postAtmJson = SwaggerDefinitionsJSON.atmJsonV400.copy(bank_id= testBankId1.value)

  Feature("Test Create/Update -- error cases ") {
    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("Create-error cases", ApiEndpoint1,ApiEndpoint8, VersionOfApi) {

      // When(" no authentications")
      // val requestCreateAtmNoAuth = (v4_0_0_Request / "banks" /bankId.value / "atms").POST
      // val responseCreateAtmNoAuth = makePostRequest(requestCreateAtmNoAuth, write(postAtmJson))
      // responseCreateAtmNoAuth.code should be (401)
      // responseCreateAtmNoAuth.body.extract[ErrorMessage].message should equal($AuthenticatedUserIsRequired)
      
      // When(" missing roles")
      // val requestCreateAtmNoRole = (v4_0_0_Request / "banks" /bankId.value / "atms").POST <@ (user1)
      // val responseCreateAtmNoRole = makePostRequest(requestCreateAtmNoRole, write(postAtmJson))
      // responseCreateAtmNoRole.code should be (403)
      // responseCreateAtmNoRole.body.extract[ErrorMessage].message should include (UserHasMissingRoles)
      // responseCreateAtmNoRole.body.extract[ErrorMessage].message should include (canCreateAtm.toString)
    // }

    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("Put - error cases", ApiEndpoint1,ApiEndpoint8, VersionOfApi) {
      // When(" Put - no authentications")
      // val requestUpdateAtmNoAuth = (v4_0_0_Request / "banks" /bankId.value / "atms"/ "xxx").PUT
      // val responseCreateAtmNoAuth = makePutRequest(requestUpdateAtmNoAuth, write(postAtmJson))
      // responseCreateAtmNoAuth.code should be (401)
      // responseCreateAtmNoAuth.body.extract[ErrorMessage].message should equal($AuthenticatedUserIsRequired)

      // When(" Put - missing roles")
      // val requestUpdateAtmNoRole = (v4_0_0_Request / "banks" /bankId.value / "atms"/ "xxx").PUT <@ (user1)
      // val responseUpdateAtmNoRole = makePutRequest(requestUpdateAtmNoRole, write(postAtmJson))
      // responseUpdateAtmNoRole.code should be (403)
      // responseUpdateAtmNoRole.body.extract[ErrorMessage].message should equal (UserHasMissingRoles + canUpdateAtm)
    // }

    // the six ATM field updates require canUpdateAtm or canUpdateAtmAtAnyBank, else any logged-in user changes any bank's ATM
    Scenario("Put ATM fields - missing roles", ApiEndpoint1, ApiEndpoint3, ApiEndpoint4, ApiEndpoint5, ApiEndpoint6, ApiEndpoint7, VersionOfApi) {
      val bodies = List(
        "supported-currencies" -> write(SwaggerDefinitionsJSON.supportedCurrenciesJson),
        "supported-languages" -> write(SwaggerDefinitionsJSON.supportedLanguagesJson),
        "accessibility-features" -> write(SwaggerDefinitionsJSON.accessibilityFeaturesJson),
        "services" -> write(SwaggerDefinitionsJSON.atmServicesJson),
        "notes" -> write(SwaggerDefinitionsJSON.atmNotesJson),
        "location-categories" -> write(SwaggerDefinitionsJSON.atmLocationCategoriesJsonV400)
      )
      bodies.foreach { case (field, body) =>
        When(s" Put $field - user1 has no ATM role")
        val request = (v4_0_0_Request / "banks" / bankId.value / "atms" / "xxx" / field).PUT <@ (user1)
        val response = makePutRequest(request, body)
        response.code should be (403)
        response.body.extractAs[ErrorMessage].message should equal (UserHasMissingRoles + List(canUpdateAtm, canUpdateAtmAtAnyBank).mkString(" or "))
      }
    }

    // with apiOptions.getAtmsIsPublic=false the ATM list refuses anonymous callers with 401; the prop is read once at startup, so this JVM sees only one branch
    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("Get Atms - no authentication", ApiEndpoint10, VersionOfApi) {
      // When(" Get Atms - no authentication")
      // val requestGetAtmsNoAuth = (v4_0_0_Request / "banks" / bankId.value / "atms").GET
      // val responseGetAtmsNoAuth = makeGetRequest(requestGetAtmsNoAuth)
      // if (code.api.util.APIUtil.getAtmsIsPublic) {
        // responseGetAtmsNoAuth.code should be (200)
      // } else {
        // responseGetAtmsNoAuth.code should be (401)
        // responseGetAtmsNoAuth.body.extract[ErrorMessage].message should equal ($AuthenticatedUserIsRequired)
      // }
    // }
  }
  
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Test Create/Update/Get -- successful cases") {
    // Scenario("We will call the endpoint with user credentials", ApiEndpoint1,ApiEndpoint8, ApiEndpoint9, ApiEndpoint10, VersionOfApi) {
      // When("We need to grant role and create atm")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAtAnyBank.toString)
      // val requestCreateAtm = (v4_0_0_Request / "banks" /bankId.value / "atms").POST <@ (user1)
      // val responseCreateAtm = makePostRequest(requestCreateAtm, write(postAtmJson))

      // val responseBodyCreateAtm = responseCreateAtm.body.extract[AtmJsonV400]
      
      // responseBodyCreateAtm should be (postAtmJson)
      
      // responseCreateAtm.code should be (201)
      // val atmId = responseBodyCreateAtm.id.getOrElse("")

      // Then("We test the Update Atm")
      // Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      // val update = (v4_0_0_Request / "banks" /bankId.value / "atms" / atmId ).PUT <@ (user1)
      // val postAtmJsonUpdate = SwaggerDefinitionsJSON.atmJsonV400.copy(bank_id= testBankId1.value, name="TestATM")
      
      // val responseUpdate  = makePutRequest(update, write(postAtmJsonUpdate))
      // responseUpdate.code should equal(201)
      // responseUpdate.body.extract[AtmJsonV400] should be (postAtmJsonUpdate)
      
      // Then("We test the Get Atms")
      // val getOne = (v4_0_0_Request / "banks" /bankId.value / "atms" / atmId ).GET <@ (user1)
      // val responseGetOne  = makeGetRequest(getOne)
      // responseGetOne.code should equal(200)
      // responseGetOne.body.extract[AtmJsonV400] should be (postAtmJsonUpdate)
      
      // Then("We test the Get Atm")
      // val getAll = (v4_0_0_Request / "banks" /bankId.value / "atms").GET <@ (user1)
      // val responseGetAll  = makeGetRequest(getAll)
      // responseGetAll.code should equal(200)
      // responseGetAll.body.extract[AtmsJsonV400].atms.head should be (postAtmJsonUpdate)
      
      // Then("We test the Delete Atm")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanDeleteAtmAtAnyBank.toString)
      // val deleteOne = (v4_0_0_Request / "banks" / bankId.value / "atms" / atmId ).DELETE <@ (user1)
      // val responseDeleteOne = makeDeleteRequest(deleteOne)
      // responseDeleteOne.code should equal(204)

      // Then("We test the Get Atm")
      // val responseGetOneSecondTime  = makeGetRequest(getOne)
      // responseGetOneSecondTime.code should equal(404)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("We need to first create Atm and update the supported-currencies") {
    // Scenario("We will call the endpoint with user credentials", ApiEndpoint1,ApiEndpoint2, VersionOfApi) {
      
      // val postSupportedCurrenciesJson = SwaggerDefinitionsJSON.supportedCurrenciesJson
      // When("We need to grant role and create atm")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAtAnyBank.toString)
      // val requestCreateAtm = (v4_0_0_Request / "banks" /bankId.value / "atms").POST <@ (user1)
      // val responseCreateAtm = makePostRequest(requestCreateAtm, write(postAtmJson))

      
      // responseCreateAtm.code should be (201)
      // val atmId = responseCreateAtm.body.extract[AtmJsonV400].id.getOrElse("")
      
      // // updating an ATM field now requires the update role
      // Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      // val update = (v4_0_0_Request / "banks" /bankId.value / "atms" / atmId / "supported-currencies").PUT <@ (user1)
      
      // val responseUpdate  = makePutRequest(update, write(postSupportedCurrenciesJson))
      // responseUpdate.code should equal(201)
      // responseUpdate.body.extract[AtmSupportedCurrenciesJson].supported_currencies should be (postSupportedCurrenciesJson.supported_currencies)
    // }
  // }
 
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("We need to first create Atm and update the accessibility features") {
    // Scenario("We will call the endpoint with user credentials", ApiEndpoint4,ApiEndpoint2, VersionOfApi) {
      // val postAccessibilityFeaturesJson = SwaggerDefinitionsJSON.accessibilityFeaturesJson

      // When("We need to grant role and create atm")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAtAnyBank.toString)
      // val requestCreateAtm = (v4_0_0_Request / "banks" /bankId.value / "atms").POST <@ (user1)
      // val responseCreateAtm = makePostRequest(requestCreateAtm, write(postAtmJson))


      // responseCreateAtm.code should be (201)
      // val atmId = responseCreateAtm.body.extract[AtmJsonV400].id.getOrElse("")

      // // updating an ATM field now requires the update role
      // Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      // val update = (v4_0_0_Request / "banks" /bankId.value / "atms" / atmId / "accessibility-features").PUT <@ (user1)

      // val responseUpdate  = makePutRequest(update, write(postAccessibilityFeaturesJson))
      // responseUpdate.code should equal(201)
      // responseUpdate.body.extract[AtmAccessibilityFeaturesJson].accessibility_features should be (postAccessibilityFeaturesJson.accessibility_features)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("We need to first create Atm and update the supported-languages") {
    // Scenario("We will call the endpoint with user credentials", ApiEndpoint5, ApiEndpoint2, VersionOfApi) {
      // val postSupportedLanguagesJson = SwaggerDefinitionsJSON.supportedLanguagesJson

      // When("We need to grant role and create atm")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAtAnyBank.toString)
      // val requestCreateAtm = (v4_0_0_Request / "banks" /bankId.value / "atms").POST <@ (user1)
      // val responseCreateAtm = makePostRequest(requestCreateAtm, write(postAtmJson))


      // responseCreateAtm.code should be (201)
      // val atmId = responseCreateAtm.body.extract[AtmJsonV400].id.getOrElse("")

      // // updating an ATM field now requires the update role
      // Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      // val update = (v4_0_0_Request / "banks" /bankId.value / "atms" / atmId / "supported-languages").PUT <@ (user1)

      // val responseUpdate  = makePutRequest(update, write(postSupportedLanguagesJson))
      // responseUpdate.code should equal(201)
      // responseUpdate.body.extract[AtmSupportedLanguagesJson].supported_languages should be (postSupportedLanguagesJson.supported_languages)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("We need to first create Atm and update the services") {
    // Scenario("We will call the endpoint with user credentials", ApiEndpoint2,ApiEndpoint3, VersionOfApi) {
      // val postAtmServicesJson = SwaggerDefinitionsJSON.atmServicesJson

      // When("We need to grant role and create atm")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAtAnyBank.toString)
      // val requestCreateAtm = (v4_0_0_Request / "banks" /bankId.value / "atms").POST <@ (user1)
      // val responseCreateAtm = makePostRequest(requestCreateAtm, write(postAtmJson))


      // responseCreateAtm.code should be (201)
      // val atmId = responseCreateAtm.body.extract[AtmJsonV400].id.getOrElse("")

      // // updating an ATM field now requires the update role
      // Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      // val update = (v4_0_0_Request / "banks" /bankId.value / "atms" / atmId / "services").PUT <@ (user1)

      // val responseUpdate  = makePutRequest(update, write(postAtmServicesJson))
      // responseUpdate.code should equal(201)
      // responseUpdate.body.extract[AtmServicesJsonV400].services should be (postAtmServicesJson.services)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("We need to first create Atm and update the notes") {
    // Scenario("We will call the endpoint with user credentials", ApiEndpoint2,ApiEndpoint6, VersionOfApi) {
      // val postAtmNotesJson = SwaggerDefinitionsJSON.atmNotesJson

      // When("We need to grant role and create atm")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAtAnyBank.toString)
      // val requestCreateAtm = (v4_0_0_Request / "banks" /bankId.value / "atms").POST <@ (user1)
      // val responseCreateAtm = makePostRequest(requestCreateAtm, write(postAtmJson))


      // responseCreateAtm.code should be (201)
      // val atmId = responseCreateAtm.body.extract[AtmJsonV400].id.getOrElse("")

      // // updating an ATM field now requires the update role
      // Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      // val update = (v4_0_0_Request / "banks" /bankId.value / "atms" / atmId / "notes").PUT <@ (user1)

      // val responseUpdate  = makePutRequest(update, write(postAtmNotesJson))
      // responseUpdate.code should equal(201)
      // responseUpdate.body.extract[AtmServicesResponseJsonV400].services should be (postAtmNotesJson.notes)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("We need to first create Atm and update the location-categories") {
    // Scenario("We will call the endpoint with user credentials", ApiEndpoint2,ApiEndpoint7, VersionOfApi) {
      // val postAtmLocationCategoriesJson = SwaggerDefinitionsJSON.atmLocationCategoriesJsonV400

      // When("We need to grant role and create atm")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAtAnyBank.toString)
      // val requestCreateAtm = (v4_0_0_Request / "banks" /bankId.value / "atms").POST <@ (user1)
      // val responseCreateAtm = makePostRequest(requestCreateAtm, write(postAtmJson))


      // responseCreateAtm.code should be (201)
      // val atmId = responseCreateAtm.body.extract[AtmJsonV400].id.getOrElse("")

      // // updating an ATM field now requires the update role
      // Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      // val update = (v4_0_0_Request / "banks" /bankId.value / "atms" / atmId / "location-categories").PUT <@ (user1)

      // val responseUpdate  = makePutRequest(update, write(postAtmLocationCategoriesJson))
      // responseUpdate.code should equal(201)
      // responseUpdate.body.extract[AtmLocationCategoriesResponseJsonV400].location_categories should be (postAtmLocationCategoriesJson.location_categories)
    // }
  // }

  // v4.0.0 createAtm is commented out (see docs/OLD_VERSION_ONLY_CODE.md), so the ATM is created
  // with v5.1.0 createAtm; the six field updates below are still v4.0.0 endpoints.
  private def createAtmViaKeptVersion(): String = {
    Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAtAnyBank.toString)
    val response = makePostRequest((baseRequest / "obp" / "v5.1.0" / "banks" / bankId.value / "atms").POST <@ (user1),
      write(SwaggerDefinitionsJSON.postAtmJsonV510.copy(bank_id = bankId.value)))
    response.code should be (201)
    (response.body \ "id").extractAs[String]
  }

  Feature("Update the fields of an ATM") {
    Scenario("We update the supported currencies", ApiEndpoint1, VersionOfApi) {
      val json = SwaggerDefinitionsJSON.supportedCurrenciesJson
      val atmId = createAtmViaKeptVersion()
      Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      val response = makePutRequest((v4_0_0_Request / "banks" / bankId.value / "atms" / atmId / "supported-currencies").PUT <@ (user1), write(json))
      response.code should equal(201)
      response.body.extractAs[AtmSupportedCurrenciesJson].supported_currencies should be (json.supported_currencies)
    }

    Scenario("We update the accessibility features", ApiEndpoint4, VersionOfApi) {
      val json = SwaggerDefinitionsJSON.accessibilityFeaturesJson
      val atmId = createAtmViaKeptVersion()
      Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      val response = makePutRequest((v4_0_0_Request / "banks" / bankId.value / "atms" / atmId / "accessibility-features").PUT <@ (user1), write(json))
      response.code should equal(201)
      response.body.extractAs[AtmAccessibilityFeaturesJson].accessibility_features should be (json.accessibility_features)
    }

    Scenario("We update the supported languages", ApiEndpoint3, VersionOfApi) {
      val json = SwaggerDefinitionsJSON.supportedLanguagesJson
      val atmId = createAtmViaKeptVersion()
      Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      val response = makePutRequest((v4_0_0_Request / "banks" / bankId.value / "atms" / atmId / "supported-languages").PUT <@ (user1), write(json))
      response.code should equal(201)
      response.body.extractAs[AtmSupportedLanguagesJson].supported_languages should be (json.supported_languages)
    }

    Scenario("We update the services", ApiEndpoint5, VersionOfApi) {
      val json = SwaggerDefinitionsJSON.atmServicesJson
      val atmId = createAtmViaKeptVersion()
      Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      val response = makePutRequest((v4_0_0_Request / "banks" / bankId.value / "atms" / atmId / "services").PUT <@ (user1), write(json))
      response.code should equal(201)
      response.body.extractAs[AtmServicesJsonV400].services should be (json.services)
    }

    Scenario("We update the notes", ApiEndpoint6, VersionOfApi) {
      val json = SwaggerDefinitionsJSON.atmNotesJson
      val atmId = createAtmViaKeptVersion()
      Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      val response = makePutRequest((v4_0_0_Request / "banks" / bankId.value / "atms" / atmId / "notes").PUT <@ (user1), write(json))
      response.code should equal(201)
      // v4.0.0 is stable: the notes come back under "services", and there is no "notes" field
      response.body.extractAs[AtmServicesResponseJsonV400].services should be (json.notes)
      (response.body \ "notes") should be (JNothing)
    }

    Scenario("We update the location categories", ApiEndpoint7, VersionOfApi) {
      val json = SwaggerDefinitionsJSON.atmLocationCategoriesJsonV400
      val atmId = createAtmViaKeptVersion()
      Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, ApiRole.CanUpdateAtm.toString)
      val response = makePutRequest((v4_0_0_Request / "banks" / bankId.value / "atms" / atmId / "location-categories").PUT <@ (user1), write(json))
      response.code should equal(201)
      response.body.extractAs[AtmLocationCategoriesResponseJsonV400].location_categories should be (json.location_categories)
    }
  }
}

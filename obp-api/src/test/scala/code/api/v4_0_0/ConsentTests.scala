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
import org.json4s.jvalue2monadic
import code.api.util.APIUtil.OAuth._
import code.api.util.APIUtil.OAuth.{Consumer, Token}
import org.json4s.jvalue2extractable
import code.api.util.ErrorMessages
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.api.berlin.group.ConstantsBG
import code.api.v3_1_0.ConsentJsonV310
import code.consent.{ConsentStatus, Consents}
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.JNothing
import org.json4s.native.Serialization.write
import org.scalatest.Tag
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic

class ConsentTests extends V400ServerSetup with DefaultUsers {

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
  object ApiEndpoint1 extends Tag("getConsents")
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.updateConsentStatus))
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.addConsentUser))

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Assuring that endpoint createBank works as expected - v4.0.0") {

    // Scenario(s"We try to consume endpoint $ApiEndpoint1 - Anonymous access", ApiEndpoint1, VersionOfApi) {
      // When("We make the request")
      // val requestGet = (v4_0_0_Request / "banks" / "SOME_BANK" / "my" / "consents").GET
      // val responseGet = makeGetRequest(requestGet)
      // Then("We should get a 401")
      // And("We should get a message: " + ErrorMessages.AuthenticatedUserIsRequired)
      // responseGet.code should equal(401)
      // responseGet.body.extract[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    // }

    // Scenario(s"We try to consume endpoint $ApiEndpoint1 - Authorized access", ApiEndpoint1, VersionOfApi) {
      // When("We make the request")
      // val requestGet = (v4_0_0_Request / "banks" / "SOME_BANK_WHICH_SHOULD_NOT_EXIST" / "my" / "consents").GET <@ (user1)
      // val responseGet = makeGetRequest(requestGet)
      // Then("We should get a 404")
      // And("We should get a message: " + ErrorMessages.BankNotFound)
      // responseGet.code should equal(404)
      // responseGet.body.extract[ErrorMessage].message should startWith(ErrorMessages.BankNotFound)
    // }

  // }

  Feature(s"Assuring that endpoint $ApiEndpoint2 only serves the caller's own consent - v4.0.0") {

    Scenario(s"We try to update the status of another user's consent - $ApiEndpoint2", ApiEndpoint2, VersionOfApi) {
      Given("A consent owned by user1")
      val consent = Consents.consentProvider.vend.createObpConsent(resourceUser1, "12345678", None).openOrThrowException("consent")
      When("user2 updates its status")
      val request = (v4_0_0_Request / "banks" / testBankId1.value / "consents" / consent.consentId).PUT <@ (user2)
      val response = makePutRequest(request, write(PutConsentStatusJsonV400(status = "REJECTED")))
      Then("We should get a 404, as if the consent did not exist")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.ConsentNotFound)
      And("The consent's JWT is not returned")
      (response.body \ "jwt") should equal(JNothing)
    }

  }

  Feature(s"Assuring that endpoint $ApiEndpoint2 lets the PSU refuse a consent it has not authorised - v4.0.0") {

    def reject(consentId: String) = makePutRequest(
      (v4_0_0_Request / "banks" / testBankId1.value / "consents" / consentId).PUT <@ (user1),
      write(PutConsentStatusJsonV400(status = "REJECTED")))

    def storedStatus(consentId: String) =
      Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("consent").status

    Scenario(s"We refuse an OBP consent awaiting its challenge, with SCA enabled - $ApiEndpoint2", ApiEndpoint2, VersionOfApi) {
      setPropsValues("consents.sca.enabled" -> "true")
      Given("An OBP consent of user1 that is still INITIATED")
      val consent = Consents.consentProvider.vend.createObpConsent(resourceUser1, "12345678", None, None)
        .openOrThrowException("consent")
      When("user1 sets it to REJECTED")
      val response = reject(consent.consentId)
      Then("The consent is rejected, and the answer says so")
      response.code should equal(200)
      response.body.extractAs[ConsentJsonV310].status should equal(ConsentStatus.REJECTED.toString)
      storedStatus(consent.consentId) should equal(ConsentStatus.REJECTED.toString)
    }

    Scenario(s"We refuse a Berlin Group consent awaiting authorisation, with SCA enabled - $ApiEndpoint2", ApiEndpoint2, VersionOfApi) {
      setPropsValues("consents.sca.enabled" -> "true")
      Given("A Berlin Group consent of user1 that is still received")
      val consent = Consents.consentProvider.vend.createBerlinGroupConsent(
        user = Some(resourceUser1), consumer = None, recurringIndicator = false,
        validUntil = new java.util.Date(System.currentTimeMillis() + 86400000L), frequencyPerDay = 1,
        combinedServiceIndicator = false, apiStandard = Some(ConstantsBG.berlinGroupVersion1.apiStandard),
        apiVersion = Some(ConstantsBG.berlinGroupVersion1.apiShortVersion)
      ).openOrThrowException("consent")
      When("user1 sets it to REJECTED, as Portal's Deny does")
      val response = reject(consent.consentId)
      Then("The consent carries Berlin Group's rejected status")
      response.code should equal(200)
      storedStatus(consent.consentId) should equal(ConsentStatus.rejected.toString)
    }

    Scenario(s"An authorised consent keeps its status, with SCA enabled - $ApiEndpoint2", ApiEndpoint2, VersionOfApi) {
      setPropsValues("consents.sca.enabled" -> "true")
      Given("An OBP consent of user1 that is ACCEPTED")
      val consent = Consents.consentProvider.vend.createObpConsent(resourceUser1, "12345678", None, None)
        .openOrThrowException("consent")
      Consents.consentProvider.vend.updateConsentStatus(consent.consentId, ConsentStatus.ACCEPTED)
      When("user1 sets it to REJECTED")
      reject(consent.consentId).code should equal(200)
      Then("Its status is unchanged: ending an authorised consent is a revocation, not a refusal")
      storedStatus(consent.consentId) should equal(ConsentStatus.ACCEPTED.toString)
    }

    // A consent a TPP created with its own client token belongs to no PSU until one authorises it.
    def unboundBerlinGroupConsent() = Consents.consentProvider.vend.createBerlinGroupConsent(
      user = None, consumer = Some(testConsumer2), recurringIndicator = false,
      validUntil = new java.util.Date(System.currentTimeMillis() + 86400000L), frequencyPerDay = 1,
      combinedServiceIndicator = false, apiStandard = Some(ConstantsBG.berlinGroupVersion1.apiStandard),
      apiVersion = Some(ConstantsBG.berlinGroupVersion1.apiShortVersion)
    ).openOrThrowException("consent")

    Scenario(s"A PSU at the ASPSP's SCA front end refuses a consent no PSU has authorised yet - $ApiEndpoint2", ApiEndpoint2, VersionOfApi) {
      setPropsValues("consents.sca.enabled" -> "true", "sca_front_end_consumer_ids" -> testConsumer.consumerId)
      Given("A Berlin Group consent a TPP created with its client token, still received and bound to nobody")
      val consent = unboundBerlinGroupConsent()
      When("user1, signed in at the declared SCA front end, refuses it, as Portal's Deny does")
      val response = reject(consent.consentId)
      Then("The consent is rejected")
      response.code should equal(200)
      storedStatus(consent.consentId) should equal(ConsentStatus.rejected.toString)
    }

    Scenario(s"A consent no PSU has authorised can only be refused, and only at the SCA front end - $ApiEndpoint2", ApiEndpoint2, VersionOfApi) {
      setPropsValues("consents.sca.enabled" -> "false", "sca_front_end_consumer_ids" -> testConsumer.consumerId)
      val consent = unboundBerlinGroupConsent()
      When("user1 tries to set it to valid")
      val toValid = makePutRequest(
        (v4_0_0_Request / "banks" / testBankId1.value / "consents" / consent.consentId).PUT <@ (user1),
        write(PutConsentStatusJsonV400(status = ConsentStatus.valid.toString)))
      Then("It is not theirs to change: 404, as if it did not exist")
      toValid.code should equal(404)
      storedStatus(consent.consentId) should equal(ConsentStatus.received.toString)

      When("the front end is not declared, a refusal is not accepted either")
      setPropsValues("sca_front_end_consumer_ids" -> "")
      reject(consent.consentId).code should equal(404)
      storedStatus(consent.consentId) should equal(ConsentStatus.received.toString)
    }
  }

  Feature(s"Assuring that endpoint $ApiEndpoint3 lets a person add only themselves, at the consent's own app - v4.0.0") {

    // A consent that testConsumer created with its client token, bound to nobody yet.
    def unboundConsent() = Consents.consentProvider.vend.createBerlinGroupConsent(
      user = None, consumer = Some(testConsumer), recurringIndicator = false,
      validUntil = new java.util.Date(System.currentTimeMillis() + 86400000L), frequencyPerDay = 1,
      combinedServiceIndicator = false, apiStandard = Some(ConstantsBG.berlinGroupVersion1.apiStandard),
      apiVersion = Some(ConstantsBG.berlinGroupVersion1.apiShortVersion)
    ).openOrThrowException("consent")

    def addUser(consentId: String, caller: Option[(Consumer, Token)], userId: String) = makePutRequest(
      (v4_0_0_Request / "banks" / testBankId1.value / "consents" / consentId / "user-update-request").PUT <@ (caller),
      write(PutConsentUserJsonV400(user_id = userId)))

    def storedUserId(consentId: String) =
      Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("consent").userId

    Scenario(s"We try to add a user to a consent that is not ours to claim - $ApiEndpoint3", ApiEndpoint3, VersionOfApi) {
      setPropsValues("sca_front_end_consumer_ids" -> "")
      Given("A consent created by user1's app, bound to nobody")
      val consent = unboundConsent()

      When("user2, signed in at another app, adds themselves")
      val fromAnotherApp = addUser(consent.consentId, user2, resourceUser2.userId)
      Then("We should get a 404, as if the consent did not exist, and no JWT")
      fromAnotherApp.code should equal(404)
      fromAnotherApp.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.ConsentNotFound)
      (fromAnotherApp.body \ "jwt") should equal(JNothing)

      When("user1, signed in at the consent's own app, adds user2")
      val someoneElse = addUser(consent.consentId, user1, resourceUser2.userId)
      Then("We should get a 404 as well")
      someoneElse.code should equal(404)
      someoneElse.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.ConsentNotFound)

      And("The consent still belongs to nobody")
      Option(storedUserId(consent.consentId)).forall(_.trim.isEmpty) should equal(true)
    }

    Scenario(s"We add ourselves to a consent at the app that created it - $ApiEndpoint3", ApiEndpoint3, VersionOfApi) {
      setPropsValues("sca_front_end_consumer_ids" -> "")
      val consent = unboundConsent()
      When("user1, signed in at the consent's own app, adds themselves")
      val response = addUser(consent.consentId, user1, resourceUser1.userId)
      Then("The consent is theirs")
      response.code should equal(200)
      storedUserId(consent.consentId) should equal(resourceUser1.userId)
    }
  }
 }
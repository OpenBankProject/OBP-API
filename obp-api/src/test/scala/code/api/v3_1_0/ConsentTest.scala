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
package code.api.v3_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.Constant
import code.api.RequestHeader
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.{APIUtil, Consent}
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.ErrorMessages._
import code.api.v3_0_0.{Http4s300, UserJsonV300}
import code.api.v3_1_0.Http4s310.Implementations3_1_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import java.util.Date

class ConsentTest extends V310ServerSetup {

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
  object VersionOfApi extends Tag(ApiVersion.v3_1_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations3_1_0.createConsent))
  object ApiEndpoint2 extends Tag(nameOf(Implementations3_1_0.answerConsentChallenge))

  object VersionOfApi2 extends Tag(ApiVersion.v3_0_0.toString)
  object ApiEndpoint3 extends Tag("getUserByUserId")

  val validHeaderConsumerKey = List((RequestHeader.`Consumer-Key`, user1.map(_._1.key).getOrElse("SHOULD_NOT_HAPPEN")))

  lazy val bankId = randomBankId
  lazy val bankAccount = randomPrivateAccount(bankId)
  lazy val entitlements = List(PostConsentEntitlementJsonV310("", CanGetAnyUser.toString()))
  lazy val forbiddenEntitlementAnyBank = List(PostConsentEntitlementJsonV310("", CanCreateEntitlementAtAnyBank.toString()))
  lazy val views = List(PostConsentViewJsonV310(bankId, bankAccount.id, Constant.SYSTEM_OWNER_VIEW_ID))
  def postConsentEmailJsonV310 = SwaggerDefinitionsJSON.postConsentEmailJsonV310
    .copy(consumer_id=Some(testConsumer.consumerId))
    .copy(valid_from = Some(new Date()))
    .copy(views=views)
    .copy(entitlements=entitlements)
    .copy(email = resourceUser1.emailAddress)

  def postConsentImplicitJsonV310 = SwaggerDefinitionsJSON.postConsentImplicitJsonV310
    .copy(consumer_id=Some(testConsumer.consumerId))
    .copy(entitlements=entitlements)
    .copy(valid_from = Some(new Date()))
    .copy(views=views)

  val maxTimeToLive = APIUtil.getPropsAsIntValue(nameOfProperty="consents.max_time_to_live", defaultValue=Constant.DEFAULT_CONSENT_TTL)
  val timeToLive: Option[Long] = Some(maxTimeToLive + 10)
  
  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request")
      val request400 = (v3_1_0_Request / "banks" / bankId / "my" / "consents" / "EMAIL" ).POST
      val response400 = makePostRequest(request400, write(postConsentEmailJsonV310))
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
    
    Scenario("We will call the endpoint without user credentials-IMPLICIT", ApiEndpoint1, VersionOfApi) {
      When("We make a request")
      val request400 = (v3_1_0_Request / "banks" / bankId / "my" / "consents" / "IMPLICIT" ).POST
      val response400 = makePostRequest(request400, write(postConsentImplicitJsonV310))
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }

    Scenario("We will call the endpoint with user credentials but wrong SCA method", ApiEndpoint1, VersionOfApi) {
      When("We make a request")
      val request400 = (v3_1_0_Request / "banks" / bankId / "my" / "consents" / "NOT_EMAIL_NEITHER_SMS" ).POST <@(user1)
      val response400 = makePostRequest(request400, write(postConsentEmailJsonV310))
      Then("We should get a 400")
      response400.code should equal(400)
      response400.body.extractAs[ErrorMessage].message should equal(ConsentAllowedScaMethods)
    }

    Scenario("We will call the endpoint with user credentials", ApiEndpoint1, ApiEndpoint3, VersionOfApi, VersionOfApi2) {
      setPropsValues("consumer_validation_method_for_consent"-> "CONSUMER_KEY_VALUE")
      wholeFunctionality(RequestHeader.`Consent-JWT`)
      setPropsValues("consumer_validation_method_for_consent"-> "CONSUMER_CERTIFICATE")
    }

    Scenario("We will call the endpoint with user credentials and deprecated header name", ApiEndpoint1, ApiEndpoint3, VersionOfApi, VersionOfApi2) {
      setPropsValues("consumer_validation_method_for_consent"-> "CONSUMER_KEY_VALUE")
      wholeFunctionality(RequestHeader.`Consent-Id`)
      setPropsValues("consumer_validation_method_for_consent"-> "CONSUMER_CERTIFICATE")
    }

    Scenario("We will call the endpoint with user credentials-Implicit", ApiEndpoint1, ApiEndpoint3, VersionOfApi, VersionOfApi2) {
      setPropsValues("consumer_validation_method_for_consent"-> "CONSUMER_KEY_VALUE")
      wholeFunctionalityImplicit(RequestHeader.`Consent-JWT`)
      setPropsValues("consumer_validation_method_for_consent"-> "CONSUMER_CERTIFICATE")
    }

    Scenario("We will call the endpoint with user credentials and deprecated header name-Implicit", ApiEndpoint1, ApiEndpoint3, VersionOfApi, VersionOfApi2) {
      setPropsValues("consumer_validation_method_for_consent"-> "CONSUMER_KEY_VALUE")
      wholeFunctionalityImplicit(RequestHeader.`Consent-Id`)
      setPropsValues("consumer_validation_method_for_consent"-> "CONSUMER_CERTIFICATE")
    }
  }

  feature(s"test $ApiEndpoint2 version $VersionOfApi - another user's consent")
  {
    scenario("We answer the challenge of a consent that belongs to another user", ApiEndpoint2, VersionOfApi) {
      // user1's consent, still waiting for its challenge to be answered
      val consent = code.consent.Consents.consentProvider.vend
        .createObpConsent(resourceUser1, Consent.challengeAnswerAtTestEnvironment, None, None)
        .openOrThrowException("the test consent could not be created")
      When("user2 answers user1's challenge")
      val request = (v3_1_0_Request / "banks" / bankId / "consents" / consent.consentId / "challenge").POST <@ (user2)
      val response = makePostRequest(request, write(PostConsentChallengeJsonV310(answer = "wrong answer")))
      Then("We should get a 404 and the consent is left as it was")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should include(ConsentNotFound)
      code.consent.Consents.consentProvider.vend.getConsentByConsentId(consent.consentId)
        .map(_.status) should equal(net.liftweb.common.Full(consent.status))
    }
  }

  feature(s"test $ApiEndpoint1 version $VersionOfApi - where the challenge goes")
  {
    def consentsOfUser1 = code.consent.Consents.consentProvider.vend.getConsentsByUser(resourceUser1.userId).size

    scenario("An EMAIL consent naming an address that is not the user's is refused", ApiEndpoint1, VersionOfApi) {
      setPropsValues("consents.allowed" -> "true")
      val before = consentsOfUser1
      When("user1 asks for the challenge to go to someone else's address")
      val request = (v3_1_0_Request / "banks" / bankId / "my" / "consents" / "EMAIL").POST <@ (user1)
      val body = postConsentEmailJsonV310.copy(entitlements = Nil, email = "someone.else@example.com")
      val response = makePostRequest(request, write(body), validHeaderConsumerKey)
      Then("We should get a 400 and no consent is stored")
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should equal(ChallengeRecipientNotHeldForUser)
      consentsOfUser1 should equal(before)
    }

    scenario("An SMS consent naming a phone number that is not the user's is refused", ApiEndpoint1, VersionOfApi) {
      setPropsValues("consents.allowed" -> "true")
      val before = consentsOfUser1
      When("user1 asks for the challenge to go to a number OBP does not hold for them")
      val request = (v3_1_0_Request / "banks" / bankId / "my" / "consents" / "SMS").POST <@ (user1)
      val body = SwaggerDefinitionsJSON.postConsentPhoneJsonV310
        .copy(consumer_id = Some(testConsumer.consumerId), views = views, entitlements = Nil, phone_number = "+49 170 0000000")
      val response = makePostRequest(request, write(body), validHeaderConsumerKey)
      Then("We should get a 400 and no consent is stored")
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should equal(ChallengeRecipientNotHeldForUser)
      consentsOfUser1 should equal(before)
    }

    scenario("An EMAIL consent naming the user's own address is created", ApiEndpoint1, VersionOfApi) {
      setPropsValues("consents.allowed" -> "true")
      When("user1 names their own address, in capitals")
      val request = (v3_1_0_Request / "banks" / bankId / "my" / "consents" / "EMAIL").POST <@ (user1)
      val body = postConsentEmailJsonV310.copy(entitlements = Nil, email = resourceUser1.emailAddress.toUpperCase)
      val response = makePostRequest(request, write(body), validHeaderConsumerKey)
      Then("We should get a 201")
      response.code should equal(201)
    }
  }

  feature(s"test $ApiEndpoint1 version $VersionOfApi - the SMS sender")
  {
    scenario("An SMS consent challenge needs the bank's own sender number", ApiEndpoint1, VersionOfApi) {
      setPropsValues("sca_phone_api_key" -> "test-key", "sca_phone_api_secret" -> "test-secret")
      When("We send an SMS without sca_phone_api_id set")
      val sent = code.bankconnectors.LocalMappedConnector.sendCustomerNotification(
        com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS,
        "+49123456789", None, "Your consent challenge", None)
      Then("Sending fails before Twilio is called, naming the missing sender prop")
      val failure = intercept[Exception](
        scala.concurrent.Await.result(sent, scala.concurrent.duration.Duration(30, "seconds")))
      failure.getMessage should include(s"$MissingPropsValueAtThisInstance sca_phone_api_id")
    }
  }

  private def wholeFunctionality(nameOfRequestHeader: String) = {
    When("We make a request")
    // Create a consent as the user1.
    // Must fail because we try to set time_to_live=4500
    val requestWrongTimeToLive400 = (v3_1_0_Request / "banks" / bankId / "my" / "consents" / "EMAIL").POST <@ (user1)
    val responseWrongTimeToLive400 = makePostRequest(requestWrongTimeToLive400, write(postConsentEmailJsonV310.copy(time_to_live = timeToLive)))
    Then("We should get a 400")
    responseWrongTimeToLive400.code should equal(400)
    responseWrongTimeToLive400.body.extractAs[ErrorMessage].message should include(ConsentMaxTTL)

    // Create a consent as the user1.
    // Must fail because we try to assign a role other that user already have access to the request 
    val request400 = (v3_1_0_Request / "banks" / bankId / "my" / "consents" / "EMAIL").POST <@ (user1)

    // Must fail loudly, never silently drop the role: CanCreateEntitlementAtAnyBank is forbidden in consents
    List(forbiddenEntitlementAnyBank).foreach { forbidden =>
      val responseForbidden = makePostRequest(request400, write(postConsentEmailJsonV310.copy(entitlements = forbidden)), validHeaderConsumerKey)
      Then("We should get a 400")
      responseForbidden.code should equal(400)
      responseForbidden.body.extractAs[ErrorMessage].message should equal(RolesForbiddenInConsent)
    }

    val response400 = makePostRequest(request400, write(postConsentEmailJsonV310), validHeaderConsumerKey)
    Then("We should get a 400")
    response400.code should equal(400)
    response400.body.extractAs[ErrorMessage].message should equal(RolesAllowedInConsent)

    Then("We grant the role and test it again")
    Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
    // Create a consent as the user1. The consent is in status INITIATED
    val secondResponse400 = makePostRequest(request400, write(postConsentEmailJsonV310), validHeaderConsumerKey)
    Then("We should get a 201")
    secondResponse400.code should equal(201)

    val consentId = secondResponse400.body.extractAs[ConsentJsonV310].consent_id
    val jwt = secondResponse400.body.extractAs[ConsentJsonV310].jwt
    val header = List((nameOfRequestHeader, jwt))

    // Make a request with the consent which is NOT in status ACCEPTED
    val requestGetUserByUserId400 = (v3_1_0_Request / "users" / "current").GET
    val responseGetUserByUserId400 = makeGetRequest(requestGetUserByUserId400, header ::: validHeaderConsumerKey)
    APIUtil.getPropsAsBoolValue(nameOfProperty = "consents.allowed", defaultValue = false) match {
      case true =>
        // Due to the wrong status of the consent the request must fail
        responseGetUserByUserId400.body.extractAs[ErrorMessage].message should include(ConsentStatusIssue)

        // Answer security challenge i.e. SCA
        val answerConsentChallengeRequest = (v3_1_0_Request / "banks" / bankId / "consents" / consentId / "challenge").POST <@ (user1)
        val challenge = Consent.challengeAnswerAtTestEnvironment
        val post = PostConsentChallengeJsonV310(answer = challenge)
        val response400 = makePostRequest(answerConsentChallengeRequest, write(post))
        Then("We should get a 201")
        response400.code should equal(201)

        // Make a request WITHOUT the request header "Consumer-Key: SOME_VALUE"
        // Due to missing value the request must fail
        makeGetRequest(requestGetUserByUserId400, header)
          .body.extractAs[ErrorMessage].message should include(ConsentNotFound)

        // Make a request WITH the request header "Consumer-Key: NON_EXISTING_VALUE"
        // Due to non existing value the request must fail
        val headerConsumerKey = List((RequestHeader.`Consumer-Key`, "NON_EXISTING_VALUE"))
        makeGetRequest(requestGetUserByUserId400, header ::: headerConsumerKey)
          .body.extractAs[ErrorMessage].message should include(ConsentNotFound)

        // Make a request WITH the request header "Consumer-Key: EXISTING_VALUE"
        val response = makeGetRequest((v3_1_0_Request / "users" / "current").GET, header ::: validHeaderConsumerKey)
        val user =   response.body.extractAs[UserJsonV300]
        val assignedEntitlements: Seq[PostConsentEntitlementJsonV310] = user.entitlements.list.flatMap(
          e => entitlements.find(_ == PostConsentEntitlementJsonV310(e.bank_id, e.role_name))
        )
        // Check we have all entitlements from the consent
        assignedEntitlements should equal(entitlements)

        // Every consent implies a brand new user is created
        user.user_id should not equal (resourceUser1.userId)

        // Check we have all views from the consent
        val assignedViews = user.views.map(_.list).toSeq.flatten
        assignedViews.map(e => PostConsentViewJsonV310(e.bank_id, e.account_id, e.view_id)).distinct should equal(views)

      case false =>
        // Due to missing props at the instance the request must fail
        responseGetUserByUserId400.body.extractAs[ErrorMessage].message should include(ConsentDisabled)
    }
  }
  
  private def wholeFunctionalityImplicit(nameOfRequestHeader: String) = {
    When("We make a request")
    // Create a consent as the user1.
    // Must fail because we try to set time_to_live=4500
    val requestWrongTimeToLive400 = (v3_1_0_Request / "banks" / bankId / "my" / "consents" / "IMPLICIT").POST <@ (user1)
    val responseWrongTimeToLive400 = makePostRequest(requestWrongTimeToLive400, write(postConsentImplicitJsonV310.copy(time_to_live = timeToLive)))
    Then("We should get a 400")
    responseWrongTimeToLive400.code should equal(400)
    responseWrongTimeToLive400.body.extractAs[ErrorMessage].message should include(ConsentMaxTTL)

    // Create a consent as the user1.
    // Must fail because we try to assign a role other that user already have access to the request 
    val request400 = (v3_1_0_Request / "banks" / bankId / "my" / "consents" / "IMPLICIT").POST <@ (user1)

    // Must fail loudly, never silently drop the role: CanCreateEntitlementAtAnyBank is forbidden in consents
    List(forbiddenEntitlementAnyBank).foreach { forbidden =>
      val responseForbidden = makePostRequest(request400, write(postConsentImplicitJsonV310.copy(entitlements = forbidden)))
      Then("We should get a 400")
      responseForbidden.code should equal(400)
      responseForbidden.body.extractAs[ErrorMessage].message should equal(RolesForbiddenInConsent)
    }

    val response400 = makePostRequest(request400, write(postConsentImplicitJsonV310))
    Then("We should get a 400")
    response400.code should equal(400)
    response400.body.extractAs[ErrorMessage].message should equal(RolesAllowedInConsent)

    Then("We grant the role and test it again")
    Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
    // Create a consent as the user1. The consent is in status INITIATED
    val secondResponse400 = makePostRequest(request400, write(postConsentImplicitJsonV310))
    Then("We should get a 201")
    secondResponse400.code should equal(201)

    val consentId = secondResponse400.body.extractAs[ConsentJsonV310].consent_id
    val jwt = secondResponse400.body.extractAs[ConsentJsonV310].jwt
    val header = List((nameOfRequestHeader, jwt))

    // Make a request with the consent which is NOT in status ACCEPTED
    val requestGetUserByUserId400 = (v3_1_0_Request / "users" / "current").GET
    val responseGetUserByUserId400 = makeGetRequest(requestGetUserByUserId400, header ::: validHeaderConsumerKey)
    APIUtil.getPropsAsBoolValue(nameOfProperty = "consents.allowed", defaultValue = false) match {
      case true =>
        // Due to the wrong status of the consent the request must fail
        responseGetUserByUserId400.body.extractAs[ErrorMessage].message should include(ConsentStatusIssue)

        // Answer security challenge i.e. SCA
        val answerConsentChallengeRequest = (v3_1_0_Request / "banks" / bankId / "consents" / consentId / "challenge").POST <@ (user1)
        val challenge = Consent.challengeAnswerAtTestEnvironment
        val post = PostConsentChallengeJsonV310(answer = challenge)
        val response400 = makePostRequest(answerConsentChallengeRequest, write(post))
        Then("We should get a 201")
        response400.code should equal(201)

        // Make a request WITHOUT the request header "Consumer-Key: SOME_VALUE"
        // Due to missing value the request must fail
        makeGetRequest(requestGetUserByUserId400, header)
          .body.extractAs[ErrorMessage].message should include(ConsentNotFound)

        // Make a request WITH the request header "Consumer-Key: NON_EXISTING_VALUE"
        // Due to non existing value the request must fail
        val headerConsumerKey = List((RequestHeader.`Consumer-Key`, "NON_EXISTING_VALUE"))
        makeGetRequest(requestGetUserByUserId400, header ::: headerConsumerKey)
          .body.extractAs[ErrorMessage].message should include(ConsentNotFound)

        // Make a request WITH the request header "Consumer-Key: EXISTING_VALUE"
        val validHeaderConsumerKey = List((RequestHeader.`Consumer-Key`, user1.map(_._1.key).getOrElse("SHOULD_NOT_HAPPEN")))
        val response = makeGetRequest((v3_1_0_Request / "users" / "current").GET, header ::: validHeaderConsumerKey)
        val user =   response.body.extractAs[UserJsonV300]
        val assignedEntitlements: Seq[PostConsentEntitlementJsonV310] = user.entitlements.list.flatMap(
          e => entitlements.find(_ == PostConsentEntitlementJsonV310(e.bank_id, e.role_name))
        )
        // Check we have all entitlements from the consent
        assignedEntitlements should equal(entitlements)

        // Every consent implies a brand new user is created
        user.user_id should not equal (resourceUser1.userId)

        // Check we have all views from the consent
        val assignedViews = user.views.map(_.list).toSeq.flatten
        assignedViews.map(e => PostConsentViewJsonV310(e.bank_id, e.account_id, e.view_id)).distinct should equal(views)

      case false =>
        // Due to missing props at the instance the request must fail
        responseGetUserByUserId400.body.extractAs[ErrorMessage].message should include(ConsentDisabled)
    }
  }
}

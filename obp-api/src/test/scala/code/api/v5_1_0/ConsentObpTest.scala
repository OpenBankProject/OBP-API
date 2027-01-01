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
package code.api.v5_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.{Constant, RequestHeader}
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.ApiRole._
import code.api.util.ErrorMessages._
import code.api.util.{APIUtil, Consent}
import code.api.util.APIUtil.OAuth._
import code.api.v3_0_0.{Http4s300, UserJsonV300}
import code.api.v3_1_0.{ConsentJsonV310, PostConsentChallengeJsonV310, PostConsentEntitlementJsonV310, PostConsentViewJsonV310}
import code.api.v3_1_0.Http4s310.Implementations3_1_0
import code.api.v5_1_0.Http4s510.Implementations5_1_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class ConsentObpTest extends V510ServerSetup {

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v5_1_0.toString)
  object CreateConsent extends Tag(nameOf(Implementations5_1_0.createConsent))
  object AnswerConsentChallenge extends Tag(nameOf(Implementations3_1_0.answerConsentChallenge))
  object SelfRevokeConsent extends Tag(nameOf(Implementations5_1_0.selfRevokeConsent))

  object VersionOfApi2 extends Tag(ApiVersion.v3_0_0.toString)
  object GetUserByUserId extends Tag("getUserByUserId")

  val validHeaderConsumerKey = List((RequestHeader.`Consumer-Key`, user1.map(_._1.key).getOrElse("SHOULD_NOT_HAPPEN")))

  lazy val bankId = randomBankId
  lazy val bankAccount = randomPrivateAccount(bankId)
  lazy val entitlements = List(PostConsentEntitlementJsonV310("", CanGetAnyUser.toString()))
  lazy val entitlementOneBank = List(PostConsentEntitlementJsonV310(bankId, CanCreateEntitlementAtOneBank.toString()))
  lazy val forbiddenEntitlementAnyBank = List(PostConsentEntitlementJsonV310("", CanCreateEntitlementAtAnyBank.toString()))
  lazy val views = List(PostConsentViewJsonV310(bankId, bankAccount.id, Constant.SYSTEM_OWNER_VIEW_ID))
  lazy val postConsentEmailJsonV310 = SwaggerDefinitionsJSON.postConsentEmailJsonV310
    .copy(entitlements=entitlements)
    .copy(consumer_id=Some(testConsumer.consumerId))
    .copy(views=views)
  lazy val postConsentImplicitJsonV310 = SwaggerDefinitionsJSON.postConsentImplicitJsonV310
    .copy(entitlements=entitlements)
    .copy(consumer_id=Some(testConsumer.consumerId))
    .copy(views=views)

  val maxTimeToLive = APIUtil.getPropsAsIntValue(nameOfProperty="consents.max_time_to_live", defaultValue=Constant.DEFAULT_CONSENT_TTL)
  val timeToLive: Option[Long] = Some(maxTimeToLive + 10)
  
  Feature(s"test $CreateConsent version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials-IMPLICIT", CreateConsent, VersionOfApi) {
      When("We make a request")
      val request = (v5_1_0_Request / "my" / "consents" / "IMPLICIT" ).POST
      val response = makePostRequest(request, write(postConsentImplicitJsonV310))
      Then("We should get a 401")
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }

    Scenario("We will call the endpoint with user credentials-Implicit", CreateConsent, GetUserByUserId, VersionOfApi, VersionOfApi2) {
      setPropsValues("consumer_validation_method_for_consent"-> "CONSUMER_KEY_VALUE")
      wholeFunctionalityImplicit(RequestHeader.`Consent-JWT`)
      setPropsValues("consumer_validation_method_for_consent"-> "CONSUMER_CERTIFICATE")
    }

    Scenario("We will call the endpoint with user credentials and deprecated header name-Implicit", CreateConsent, GetUserByUserId, VersionOfApi, VersionOfApi2) {
      setPropsValues("consumer_validation_method_for_consent"-> "CONSUMER_KEY_VALUE")
      wholeFunctionalityImplicit(RequestHeader.`Consent-Id`)
      setPropsValues("consumer_validation_method_for_consent"-> "CONSUMER_CERTIFICATE")
    }
  }

  private def wholeFunctionalityImplicit(nameOfRequestHeader: String) = {
    When("We make a request")
    // Create a consent as the user1.
    // Must fail because we try to set time_to_live=4500
    val requestWrongTimeToLive = (v5_1_0_Request / "my" / "consents" / "IMPLICIT").POST <@ (user1)
    val responseWrongTimeToLive = makePostRequest(requestWrongTimeToLive, write(postConsentImplicitJsonV310.copy(time_to_live = timeToLive)))
    Then("We should get a 400")
    responseWrongTimeToLive.code should equal(400)
    responseWrongTimeToLive.body.extractAs[ErrorMessage].message should include(ConsentMaxTTL)

    // Create a consent as the user1.
    // Must fail because we try to assign a role other that user already have access to the request 
    val request = (v5_1_0_Request / "my" / "consents" / "IMPLICIT").POST <@ (user1)

    // Must fail loudly, never silently drop the role: CanCreateEntitlementAtAnyBank is forbidden in consents
    List(forbiddenEntitlementAnyBank).foreach { forbidden =>
      val responseForbidden = makePostRequest(request, write(postConsentImplicitJsonV310.copy(entitlements = forbidden)), validHeaderConsumerKey)
      Then("We should get a 400")
      responseForbidden.code should equal(400)
      responseForbidden.body.extractAs[ErrorMessage].message should equal(RolesForbiddenInConsent)
    }

    val response = makePostRequest(request, write(postConsentImplicitJsonV310), validHeaderConsumerKey)
    Then("We should get a 400")
    response.code should equal(400)
    response.body.extractAs[ErrorMessage].message should equal(RolesAllowedInConsent)

    Then("We grant the role and test it again")
    Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
    // Create a consent as the user1. The consent is in status INITIATED
    val secondResponse = makePostRequest(request, write(postConsentImplicitJsonV310), validHeaderConsumerKey)
    Then("We should get a 201")
    secondResponse.code should equal(201)

    val consentId = secondResponse.body.extractAs[ConsentJsonV310].consent_id
    val jwt = secondResponse.body.extractAs[ConsentJsonV310].jwt
    val header = List((nameOfRequestHeader, jwt))

    // Make a request with the consent which is NOT in status ACCEPTED
    val requestGetUserByUserId = (v5_1_0_Request / "users" / "current").GET
    val responseGetUserByUserId = makeGetRequest(requestGetUserByUserId, header ::: validHeaderConsumerKey)
    APIUtil.getPropsAsBoolValue(nameOfProperty = "consents.allowed", defaultValue = false) match {
      case true =>
        // Due to the wrong status of the consent the request must fail
        responseGetUserByUserId.body.extractAs[ErrorMessage].message should include(ConsentStatusIssue)

        // Answer security challenge i.e. SCA
        val answerConsentChallengeRequest = (v5_1_0_Request / "banks" / bankId / "consents" / consentId / "challenge").POST <@ (user1)
        val challenge = Consent.challengeAnswerAtTestEnvironment
        val post = PostConsentChallengeJsonV310(answer = challenge)
        val response = makePostRequest(answerConsentChallengeRequest, write(post))
        Then("We should get a 201")
        response.code should equal(201)

        // Make a request WITHOUT the request header "Consumer-Key: SOME_VALUE"
        // Due to missing value the request must fail
        makeGetRequest(requestGetUserByUserId, header)
          .body.extractAs[ErrorMessage].message should include(ConsentNotFound)

        // Make a request WITH the request header "Consumer-Key: NON_EXISTING_VALUE"
        // Due to non existing value the request must fail
        val headerConsumerKey = List((RequestHeader.`Consumer-Key`, "NON_EXISTING_VALUE"))
        makeGetRequest(requestGetUserByUserId, header ::: headerConsumerKey)
          .body.extractAs[ErrorMessage].message should include(ConsentNotFound)

        // Make a request WITH the request header "Consumer-Key: EXISTING_VALUE"
        val response2 = makeGetRequest((v5_1_0_Request / "users" / "current").GET, header ::: validHeaderConsumerKey)
        val user =   response2.body.extractAs[UserJsonV300]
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
        responseGetUserByUserId.body.extractAs[ErrorMessage].message should include(ConsentDisabled)
    }
  }

  Feature(s"$CreateConsent version $VersionOfApi - a consent may carry CanCreateEntitlementAtOneBank, and Just in Time Entitlements never widen it") {
    Scenario("A consent user holding CanCreateEntitlementAtOneBank gets no just-in-time roles", CreateConsent, AnswerConsentChallenge, VersionOfApi) {
      setPropsValues("consents.allowed" -> "true", "consumer_validation_method_for_consent" -> "CONSUMER_KEY_VALUE", "create_just_in_time_entitlements" -> "true")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateEntitlementAtOneBank.toString)

      When("We create a consent that carries CanCreateEntitlementAtOneBank")
      val request = (v5_1_0_Request / "my" / "consents" / "IMPLICIT").POST <@ (user1)
      val created = makePostRequest(request, write(postConsentImplicitJsonV310.copy(entitlements = entitlementOneBank)), validHeaderConsumerKey)
      Then("We should get a 201")
      created.code should equal(201)
      val consentId = created.body.extractAs[ConsentJsonV310].consent_id
      val jwt = created.body.extractAs[ConsentJsonV310].jwt

      And("We answer the SCA challenge")
      val answerConsentChallengeRequest = (v5_1_0_Request / "banks" / bankId / "consents" / consentId / "challenge").POST <@ (user1)
      val answered = makePostRequest(answerConsentChallengeRequest, write(PostConsentChallengeJsonV310(answer = Consent.challengeAnswerAtTestEnvironment)))
      answered.code should equal(201)
      val header = List((RequestHeader.`Consent-JWT`, jwt)) ::: validHeaderConsumerKey

      Then("The consent user holds the role the consent names")
      val current = makeGetRequest((v5_1_0_Request / "users" / "current").GET, header)
      current.code should equal(200)
      val user = current.body.extractAs[UserJsonV300]
      user.user_id should not equal (resourceUser1.userId)
      user.entitlements.list.map(e => PostConsentEntitlementJsonV310(e.bank_id, e.role_name)) should contain (entitlementOneBank.head)

      And("A role the consent does not name is refused even though the user could grant it: JIT is off for consent users")
      val metrics = makeGetRequest((v5_1_0_Request / "management" / "metrics" / "banks" / bankId).GET, header)
      metrics.code should equal(403)
      metrics.body.extractAs[ErrorMessage].message should include (UserHasMissingRoles)
    }
  }

  Feature(s"$CreateConsent version $VersionOfApi - a system role held at a bank never becomes a system role through a consent") {
    Scenario("A consent naming a system role at a bank gives the consent user no system role", CreateConsent, AnswerConsentChallenge, VersionOfApi) {
      setPropsValues("consents.allowed" -> "true", "consumer_validation_method_for_consent" -> "CONSUMER_KEY_VALUE")
      val systemRoleAtBank = List(PostConsentEntitlementJsonV310(bankId, CanGetAnyUser.toString()))
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetAnyUser.toString)

      When("We create a consent that carries the system role CanGetAnyUser at a bank")
      val request = (v5_1_0_Request / "my" / "consents" / "IMPLICIT").POST <@ (user1)
      val created = makePostRequest(request, write(postConsentImplicitJsonV310.copy(entitlements = systemRoleAtBank)), validHeaderConsumerKey)
      created.code should equal(201)
      val consentId = created.body.extractAs[ConsentJsonV310].consent_id
      val jwt = created.body.extractAs[ConsentJsonV310].jwt
      val answerConsentChallengeRequest = (v5_1_0_Request / "banks" / bankId / "consents" / consentId / "challenge").POST <@ (user1)
      makePostRequest(answerConsentChallengeRequest, write(PostConsentChallengeJsonV310(answer = Consent.challengeAnswerAtTestEnvironment))).code should equal(201)
      val header = List((RequestHeader.`Consent-JWT`, jwt)) ::: validHeaderConsumerKey

      Then("The consent user does not hold CanGetAnyUser at all")
      val current = makeGetRequest((v5_1_0_Request / "users" / "current").GET, header)
      current.code should equal(200)
      val user = current.body.extractAs[UserJsonV300]
      user.user_id should not equal (resourceUser1.userId)
      user.entitlements.list.map(_.role_name) should not contain (CanGetAnyUser.toString)

      And("An endpoint that needs CanGetAnyUser refuses the consent user with 403")
      val getUser = makeGetRequest((v5_1_0_Request / "users" / "user_id" / resourceUser3.userId).GET, header)
      getUser.code should equal(403)
      getUser.body.extractAs[ErrorMessage].message should be (UserHasMissingRoles + CanGetAnyUser)
    }
  }

  Feature(s"$CreateConsent version $VersionOfApi - where the challenge goes") {
    Scenario("An EMAIL consent naming an address that is not the user's is refused", CreateConsent, VersionOfApi) {
      setPropsValues("consents.allowed" -> "true")
      When("user1 asks for the challenge to go to someone else's address")
      val request = (v5_1_0_Request / "my" / "consents" / "EMAIL").POST <@ (user1)
      val body = postConsentEmailJsonV310.copy(entitlements = Nil, email = "someone.else@example.com")
      val response = makePostRequest(request, write(body), validHeaderConsumerKey)
      Then("We should get a 400")
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should equal(ChallengeRecipientNotHeldForUser)

      When("user1 names their own address")
      val created = makePostRequest(request, write(body.copy(email = resourceUser1.emailAddress)), validHeaderConsumerKey)
      Then("We should get a 201")
      created.code should equal(201)
    }
  }

  // creates a consent as user1 and answers its challenge, so it can be used to log in
  private def createAcceptedConsent(): ConsentJsonV310 = {
    val request = (v5_1_0_Request / "my" / "consents" / "IMPLICIT").POST <@ (user1)
    val created = makePostRequest(request, write(postConsentImplicitJsonV310.copy(entitlements = entitlementOneBank)), validHeaderConsumerKey)
    created.code should equal(201)
    val consent = created.body.extractAs[ConsentJsonV310]
    val answerConsentChallengeRequest = (v5_1_0_Request / "banks" / bankId / "consents" / consent.consent_id / "challenge").POST <@ (user1)
    makePostRequest(answerConsentChallengeRequest, write(PostConsentChallengeJsonV310(answer = Consent.challengeAnswerAtTestEnvironment))).code should equal(201)
    consent
  }

  Feature(s"$SelfRevokeConsent version $VersionOfApi - only the consent the caller logged in with is revoked") {
    Scenario("Consent-JWT alone revokes its own consent, and a second consent header naming another consent is refused", SelfRevokeConsent, VersionOfApi) {
      setPropsValues("consents.allowed" -> "true", "consumer_validation_method_for_consent" -> "CONSUMER_KEY_VALUE")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateEntitlementAtOneBank.toString)
      val loggedInWith = createAcceptedConsent()
      val other = createAcceptedConsent()
      val revokeRequest = (v5_1_0_Request / "my" / "consent" / "current").DELETE

      When("We send one consent in Consent-JWT and name the other in Consent-Id")
      val bothHeaders = Map(RequestHeader.`Consent-JWT` -> loggedInWith.jwt, RequestHeader.`Consent-Id` -> other.consent_id) ++ validHeaderConsumerKey
      val refused = makeDeleteRequest(revokeRequest <:< bothHeaders)
      Then("We should get a 401")
      refused.code should equal(401)
      refused.body.extractAs[ErrorMessage].message should include(AuthorizationHeaderAmbiguity)

      And("The other consent still works")
      val otherHeader = List((RequestHeader.`Consent-JWT`, other.jwt)) ::: validHeaderConsumerKey
      makeGetRequest((v5_1_0_Request / "users" / "current").GET, otherHeader).code should equal(200)

      When("We send Consent-JWT alone")
      val revoked = makeDeleteRequest(revokeRequest <:< (Map(RequestHeader.`Consent-JWT` -> loggedInWith.jwt) ++ validHeaderConsumerKey))
      Then("The consent we logged in with is revoked")
      revoked.code should equal(200)
      revoked.body.extractAs[ConsentJsonV310].consent_id should equal(loggedInWith.consent_id)
      revoked.body.extractAs[ConsentJsonV310].status should equal("REVOKED")

      And("The other consent still works")
      makeGetRequest((v5_1_0_Request / "users" / "current").GET, otherHeader).code should equal(200)
    }
  }
}

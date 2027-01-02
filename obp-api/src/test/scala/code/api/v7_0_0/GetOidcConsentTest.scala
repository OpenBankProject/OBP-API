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

package code.api.v7_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s.jvalue2extractable
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.CanGetOidcConsent
import code.api.util.ErrorMessages
import code.api.util.ErrorMessages.{ConsentNotFound, UserHasMissingRoles}
import code.api.v6_0_0.V600ServerSetup
import code.consent.Consents
import code.entitlement.Entitlement
import code.model.Consumer
import net.liftweb.util.Helpers.randomString
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag
import org.json4s.jvalue2extractable

/**
 * This suite covers GET /obp/v7.0.0/oidc/consents/CONSENT_ID, which an OIDC provider calls to
 * finish a consent flow from OBP-API's own record of the Consent rather than from the
 * user, status and consumer carried on the browser's callback URL.
 */
class GetOidcConsentTest extends V600ServerSetup {

  def v7_0_0_Request = baseRequest / "obp" / "v7.0.0"

  object VersionOfApi extends Tag(ApiVersion.v7_0_0.toString)
  object ApiEndpoint extends Tag(nameOf(Http4s700OpenIdConnect.getOidcConsent))

  private def withRole[T](block: => T): T = {
    val addedEntitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetOidcConsent.toString)
    try block finally Entitlement.entitlement.vend.deleteEntitlement(addedEntitlement)
  }

  Feature(s"Get OIDC Consent - GET /obp/v7.0.0/oidc/consents/CONSENT_ID - $VersionOfApi") {

    Scenario("Anonymous access should fail with 401", ApiEndpoint, VersionOfApi) {
      When("We make the request without authentication")
      val request = (v7_0_0_Request / "oidc" / "consents" / "nonexistent_consent_id").GET
      val response = makeGetRequest(request)

      Then("We should get a 401")
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }

    Scenario("Authenticated user without role should fail with 403", ApiEndpoint, VersionOfApi) {
      When("We make the request as an authenticated user without the required role")
      val request = (v7_0_0_Request / "oidc" / "consents" / "nonexistent_consent_id").GET <@ (user1)
      val response = makeGetRequest(request)

      Then("We should get a 403")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should equal(UserHasMissingRoles + CanGetOidcConsent)
    }

    Scenario("An unknown CONSENT_ID should fail with 404", ApiEndpoint, VersionOfApi) {
      When("We request a consent that does not exist")
      val request = (v7_0_0_Request / "oidc" / "consents" / "nonexistent_consent_id").GET <@ (user1)
      val response = withRole(makeGetRequest(request))

      Then("We should get a 404")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(ConsentNotFound)
    }

    Scenario("An existing consent returns its own user, consumer and consent request", ApiEndpoint, VersionOfApi) {
      Given("A consent created by user2 for testConsumer2 from a consent request")
      val consentRequestId = java.util.UUID.randomUUID().toString
      val consent = Consents.consentProvider.vend
        .createObpConsent(resourceUser2, "12345678", Some(consentRequestId), Some(testConsumer2))
        .openOrThrowException("test consent could not be created")

      When("A caller holding CanGetOidcConsent reads it")
      val request = (v7_0_0_Request / "oidc" / "consents" / consent.consentId).GET <@ (user1)
      val response = withRole(makeGetRequest(request))

      Then("We get the facts from the stored consent, not from the caller")
      response.code should equal(200)
      val body = response.body.extractAs[OpenIdConnectConsentJsonV700]
      body.consent_id should equal(consent.consentId)
      body.status should equal(consent.status)
      body.consent_request_id should equal(Some(consentRequestId))
      body.consumer_id should equal(testConsumer2.consumerId)
      body.client_id should equal(Some(testConsumer2.key))
      body.user_id should equal(resourceUser2.userId)
      body.username should equal(resourceUser2.name)
      body.provider should equal(resourceUser2.provider)
      And("no consumer_azp or consumer_iss, because testConsumer2 was not created from a token and has no iss")
      body.consumer_azp should equal(None)
      body.consumer_iss should equal(None)
    }

    Scenario("A consent of a Consumer matched to an OIDC client returns the Consumer's azp and iss", ApiEndpoint, VersionOfApi) {
      Given("A Consumer whose key is its own and whose azp and iss name an OIDC client and its issuer")
      val azp = "dcr-" + java.util.UUID.randomUUID().toString
      val iss = "https://oidc.example.com/obp-oidc"
      val consumer = code.consumer.Consumers.consumers.vend.getOrCreateConsumer(
        consumerId = None,
        key = Some(randomString(40).toLowerCase),
        secret = Some(randomString(40).toLowerCase),
        aud = None, azp = Some(azp), iss = Some(iss), sub = None,
        isActive = Some(true),
        name = Some("oidc-client-" + randomString(8)),
        appType = None,
        description = Some("oidc client"),
        developerEmail = None, redirectURL = None, createdByUserId = None
      ).openOrThrowException("test consumer creation failed")
      val consent = Consents.consentProvider.vend
        .createObpConsent(resourceUser2, "12345678", None, Some(consumer))
        .openOrThrowException("test consent could not be created")

      When("A caller holding CanGetOidcConsent reads it")
      val request = (v7_0_0_Request / "oidc" / "consents" / consent.consentId).GET <@ (user1)
      val response = withRole(makeGetRequest(request))

      Then("client_id is the Consumer Key, and consumer_azp and consumer_iss are the client and its issuer")
      response.code should equal(200)
      val body = response.body.extractAs[OpenIdConnectConsentJsonV700]
      body.consumer_id should equal(consumer.consumerId)
      body.client_id should equal(Some(consumer.key))
      body.consumer_azp should equal(Some(azp))
      body.consumer_iss should equal(Some(iss))
    }
  }
}

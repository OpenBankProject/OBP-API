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

package code.api

import code.api.util.APIUtil
import code.consumer.Consumers
import code.model.Consumer
import code.setup.ServerSetup
import com.nimbusds.jose.crypto.MACSigner
import com.nimbusds.jose.{JWSAlgorithm, JWSHeader}
import com.nimbusds.jwt.{JWTClaimsSet, SignedJWT}
import code.api.util.CallContext
import net.liftweb.common.{Empty, Failure, Full}
import org.scalatest.Tag
import net.liftweb.mapper.By

import java.net.URI

/**
 * Executable specification of how OAuth2/OIDC id_tokens are resolved to Consumers
 * (OAuth2Login.OAuth2Util.getOrCreateConsumer -> MappedConsumersProvider.getOrCreateConsumer).
 *
 * The contract under test (see docs/IdP/OAUTH2_IDENTITY_PROVIDERS.md, "Google client ID policy"):
 *  - granularity is one Consumer per (azp, iss) — per OAuth client per issuer, NOT per user;
 *    the sub claim is stored on the Consumer but is not part of the lookup key
 *  - a pre-registered Consumer whose key equals the OAuth2 client ID takes priority over
 *    auto-creation, and displaces a stale auto-created Consumer holding the same (azp, iss)
 *  - auto-created Consumers are named from the token's name claim (the first user who logged
 *    in with that client), falling back to the description; their consumerId derives from azp
 */
class OAuth2ConsumerResolutionTest extends ServerSetup {

  object OAuth2ConsumerResolution extends Tag("OAuth2ConsumerResolution")

  private val googleIssuer = "https://accounts.google.com"

  private object oidcProvider extends OAuth2Login.OAuth2Util {
    override def wellKnownOpenidConfiguration: URI = new URI("https://accounts.google.com/.well-known/openid-configuration")
  }

  // getOrCreateConsumer only parses claims (no signature verification), so an
  // HMAC-signed token is enough to exercise it — same trick as OAuth2AudienceValidationTest.
  private def idToken(azp: String, iss: String, sub: String, name: Option[String] = None): String = {
    val builder = new JWTClaimsSet.Builder().issuer(iss).subject(sub).audience(azp).claim("azp", azp)
    name.foreach(builder.claim("name", _))
    val jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), builder.build())
    jwt.sign(new MACSigner("0123456789abcdef0123456789abcdef"))
    jwt.serialize()
  }

  private def freshClientId() = s"${APIUtil.generateUUID().takeWhile(_ != '-')}-test.apps.googleusercontent.com"

  private def resolve(token: String, description: String = "OpenID Connect"): Consumer =
    oidcProvider.getOrCreateConsumer(token, Empty, Some(description))
      .openOrThrowException("getOrCreateConsumer must return a consumer")

  Feature("consumer resolution is per (azp, iss) — one Consumer per OAuth client per issuer") {

    Scenario("two different users of the same client resolve to the same consumer") {
      val clientId = freshClientId()
      When("two users with different sub claims log in with the same client and issuer")
      val first = resolve(idToken(clientId, googleIssuer, sub = "user-one", name = Some(s"Alice ${APIUtil.generateUUID()}")))
      val second = resolve(idToken(clientId, googleIssuer, sub = "user-two", name = Some(s"Bob ${APIUtil.generateUUID()}")))
      Then("both resolve to the same consumer and no duplicate is created")
      second.consumerId.get should equal(first.consumerId.get)
      Consumer.findAll(By(Consumer.azp, clientId)).size should equal(1)
      And("the sub claim is stored from the first login but does not key the lookup")
      second.sub.get should equal("user-one")
    }

    Scenario("the same client ID under a different issuer resolves to a different consumer") {
      val clientId = freshClientId()
      When("the same client ID is presented by two different issuers")
      val googleConsumer = resolve(idToken(clientId, googleIssuer, sub = "user-one"))
      val otherConsumer = resolve(idToken(clientId, "https://keycloak.example.com/realms/obp", sub = "user-two"))
      Then("each issuer gets its own consumer for that client ID")
      otherConsumer.consumerId.get should not equal googleConsumer.consumerId.get
      Consumer.findAll(By(Consumer.azp, clientId)).size should equal(2)
    }
  }

  // A client_credentials-style token: no azp, optionally a client_id claim, sub = the client.
  private def clientCredentialsToken(clientId: Option[String], iss: String): String = {
    val builder = new JWTClaimsSet.Builder().issuer(iss).subject(clientId.getOrElse(APIUtil.generateUUID())).audience(iss)
    clientId.foreach(builder.claim("client_id", _))
    val jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), builder.build())
    jwt.sign(new MACSigner("0123456789abcdef0123456789abcdef"))
    jwt.serialize()
  }

  Feature("tokens without an azp claim") {

    Scenario("the client_id claim stands in for azp, so repeated calls reuse one consumer") {
      val clientId = APIUtil.generateUUID()
      When("the same client presents two tokens carrying client_id but no azp")
      val first = resolve(clientCredentialsToken(Some(clientId), googleIssuer))
      val second = resolve(clientCredentialsToken(Some(clientId), googleIssuer))
      Then("both resolve to one consumer keyed by the client_id")
      second.consumerId.get should equal(first.consumerId.get)
      first.azp.get should equal(clientId)
      Consumer.findAll(By(Consumer.azp, clientId)).size should equal(1)
    }

    Scenario("a token with neither azp nor client_id does not auto-create a consumer") {
      val before = Consumer.count()
      When("a token identifies no client")
      val result = oidcProvider.getOrCreateConsumer(clientCredentialsToken(None, googleIssuer), Empty, Some("OpenID Connect"))
      Then("resolution fails and no consumer is created")
      result shouldBe a[Failure]
      Consumer.count() should equal(before)
    }

    Scenario("a token with neither azp nor client_id does not log in", OAuth2ConsumerResolution) {
      // The access-token and the ID-token path both end in userWithConsumer.
      val consumer = oidcProvider.getOrCreateConsumer(clientCredentialsToken(None, googleIssuer), Empty, Some("OpenID Connect"))
      val (user, _) = oidcProvider.userWithConsumer(Empty, consumer, CallContext())
      user shouldBe a[Failure]
    }

    Scenario("a token that names its client logs in with that client's consumer", OAuth2ConsumerResolution) {
      val clientId = freshClientId()
      val consumer = oidcProvider.getOrCreateConsumer(idToken(clientId, googleIssuer, sub = "user-one"), Empty, Some("OpenID Connect"))
      val (user, cc) = oidcProvider.userWithConsumer(Empty, consumer, CallContext())
      user should not be a[Failure]
      cc.get.consumer.map(_.azp.get) should equal(Full(clientId))
    }
  }

  /**
   * A provider whose ID-token signature check always passes, so that applyIdTokenRules runs its
   * own rules on a test token. The audience, provider and token-binding checks keep their defaults.
   */
  private object idTokenProvider extends OAuth2Login.OAuth2Util {
    override def wellKnownOpenidConfiguration: URI = new URI("https://accounts.google.com/.well-known/openid-configuration")
    override def validateIdToken(idToken: String): net.liftweb.common.Box[com.nimbusds.openid.connect.sdk.claims.IDTokenClaimsSet] = {
      val claims = SignedJWT.parse(idToken).getJWTClaimsSet
      val now = System.currentTimeMillis()
      Full(new com.nimbusds.openid.connect.sdk.claims.IDTokenClaimsSet(new JWTClaimsSet.Builder(claims)
        .audience(java.util.Arrays.asList("test-audience"))
        .issueTime(new java.util.Date(now)).expirationTime(new java.util.Date(now + 60000)).build()))
    }
  }

  Feature("logging in with an ID token") {

    Scenario("an ID token with neither azp nor client_id is refused", OAuth2ConsumerResolution) {
      val (user, _) = idTokenProvider.applyIdTokenRules(clientCredentialsToken(None, googleIssuer), CallContext())
      user shouldBe a[Failure]
    }

    Scenario("an ID token that names its client logs in with that client's consumer", OAuth2ConsumerResolution) {
      val clientId = freshClientId()
      val (user, cc) = idTokenProvider.applyIdTokenRules(idToken(clientId, googleIssuer, sub = "user-" + APIUtil.generateUUID()), CallContext())
      user should not be a[Failure]
      cc.get.consumer.map(_.azp.get) should equal(Full(clientId))
    }
  }

  Feature("ID tokens that name their client only in the audience") {

    def tokenFor(audiences: String*): String = {
      val jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder().issuer(googleIssuer)
        .subject("user-" + APIUtil.generateUUID()).audience(java.util.Arrays.asList(audiences: _*)).build())
      jwt.sign(new MACSigner("0123456789abcdef0123456789abcdef"))
      jwt.serialize()
    }

    Scenario("one audience stands in for azp, and later logins reuse its consumer", OAuth2ConsumerResolution) {
      val clientId = freshClientId()
      List(1, 2).foreach { _ =>
        val (user, cc) = idTokenProvider.applyIdTokenRules(tokenFor(clientId), CallContext())
        user should not be a[Failure]
        cc.get.consumer.map(_.azp.get) should equal(Full(clientId))
      }
      Consumer.findAll(By(Consumer.azp, clientId)).size should equal(1)
    }

    Scenario("several audiences do not say which one is the client", OAuth2ConsumerResolution) {
      idTokenProvider.applyIdTokenRules(tokenFor(freshClientId(), freshClientId()), CallContext())._1 shouldBe a[Failure]
    }

    Scenario("the audience of an access token is not its client", OAuth2ConsumerResolution) {
      oidcProvider.getOrCreateConsumer(tokenFor("https://api.example.com"), Empty, Some("OpenID Connect")) shouldBe a[Failure]
    }
  }

  Feature("auto-created consumer metadata") {

    Scenario("the consumer is named from the token's name claim, falling back to the description") {
      val namedUser = s"Alice ${APIUtil.generateUUID()}"
      When("the token carries a name claim")
      val named = resolve(idToken(freshClientId(), googleIssuer, sub = "user-one", name = Some(namedUser)))
      Then("the consumer is named after the first user who logged in with that client")
      named.name.get should equal(namedUser)
      When("the token carries no name claim")
      val unnamed = resolve(idToken(freshClientId(), googleIssuer, sub = "user-one"))
      Then("the consumer name falls back to the description")
      unnamed.name.get should startWith("OpenID Connect")
    }

    Scenario("the consumerId is derived from the client ID") {
      Given("a google-style (non-UUID) client ID")
      val clientId = freshClientId()
      resolve(idToken(clientId, googleIssuer, sub = "user-one")).consumerId.get should startWith(s"${clientId}_")
      Given("a UUID client ID")
      val uuidClientId = APIUtil.generateUUID()
      resolve(idToken(uuidClientId, googleIssuer, sub = "user-one")).consumerId.get should equal(uuidClientId)
    }
  }

  Feature("a pre-registered consumer whose key is the OAuth2 client ID takes priority") {

    Scenario("the token resolves to the pre-registered consumer instead of auto-creating one") {
      val clientId = freshClientId()
      Given("an operator pre-registered a consumer with key = the Google client ID")
      val registered = Consumers.consumers.vend.createConsumer(
        key = Some(clientId), secret = Some(APIUtil.generateUUID()), isActive = Some(true),
        name = Some(s"API Explorer ${APIUtil.generateUUID()}"), appType = None,
        description = Some("pre-registered"), developerEmail = Some("operator@example.com"), redirectURL = None,
        createdByUserId = None, clientCertificate = None, company = None, logoURL = None
      ).openOrThrowException("test consumer must be created")
      When("a token minted for that client ID arrives")
      val resolved = resolve(idToken(clientId, googleIssuer, sub = "user-one"))
      Then("the pre-registered consumer is used and its azp/iss are populated")
      resolved.consumerId.get should equal(registered.consumerId.get)
      resolved.azp.get should equal(clientId)
      resolved.iss.get should equal(googleIssuer)
      Consumer.findAll(By(Consumer.azp, clientId)).size should equal(1)
    }

    Scenario("a stale auto-created consumer is displaced by the pre-registered one") {
      val clientId = freshClientId()
      Given("a consumer was auto-created before the operator registered the client ID")
      val stale = resolve(idToken(clientId, googleIssuer, sub = "user-one"))
      val registered = Consumers.consumers.vend.createConsumer(
        key = Some(clientId), secret = Some(APIUtil.generateUUID()), isActive = Some(true),
        name = Some(s"API Manager ${APIUtil.generateUUID()}"), appType = None,
        description = Some("pre-registered"), developerEmail = Some("operator@example.com"), redirectURL = None,
        createdByUserId = None, clientCertificate = None, company = None, logoURL = None
      ).openOrThrowException("test consumer must be created")
      When("the next token for that client ID arrives")
      val resolved = resolve(idToken(clientId, googleIssuer, sub = "user-two"))
      Then("it resolves to the pre-registered consumer, not the stale auto-created one")
      resolved.consumerId.get should equal(registered.consumerId.get)
      And("the stale consumer no longer holds the (azp, iss) pair")
      val staleReloaded = Consumer.find(By(Consumer.consumerId, stale.consumerId.get))
        .openOrThrowException("stale consumer must still exist")
      staleReloaded.azp.get should not equal clientId
      Consumer.findAll(By(Consumer.azp, clientId)).size should equal(1)
    }
  }
}

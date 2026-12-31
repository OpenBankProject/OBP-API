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

import code.api.util.{CallContext, OAuth2IssuerJwks}
import code.setup.{DefaultUsers, ServerSetup}
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jose.jwk.{JWKSet, RSAKey}
import com.nimbusds.jose.{JWSAlgorithm, JWSHeader}
import com.nimbusds.jwt.{JWTClaimsSet, SignedJWT}
import com.openbankproject.commons.model.User
import com.sun.net.httpserver.HttpServer
import net.liftweb.common.{Box, Full}

import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.Date
import scala.concurrent.Await
import scala.concurrent.duration._
import scala.util.Try

/**
 * A token is checked only against the JWKS bound to the issuer it names (OAuth2IssuerJwks), and only the exact
 * OBP-OIDC issuer is treated as OBP-OIDC. Before, a token signed by ANY trusted identity provider could name
 * OBP-OIDC as its issuer (or merely contain "obp-oidc" in it) and log in as any local user.
 *
 * Real tokens: two identity providers served by one local JWKS server, each with its own key.
 *  - OBP-OIDC:  <base>/obp-oidc, keys at <base>/obp-oidc/jwks
 *  - another IdP the operator also trusts (a Keycloak realm that happens to be called "obp-oidc"):
 *               <base>/realms/obp-oidc, keys at <base>/realms/obp-oidc/protocol/openid-connect/certs
 */
class OAuth2IssuerJwksBindingTest extends ServerSetup with DefaultUsers {

  private val obpOidcKey: RSAKey = new RSAKeyGenerator(2048).keyID("obp-oidc-key").generate()
  private val otherIdpKey: RSAKey = new RSAKeyGenerator(2048).keyID("other-idp-key").generate()

  private lazy val jwks: HttpServer = {
    val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    def serve(path: String, key: RSAKey): Unit = server.createContext(path, exchange => {
      val body = new JWKSet(key.toPublicJWK).toString.getBytes(StandardCharsets.UTF_8)
      exchange.getResponseHeaders.add("Content-Type", "application/json")
      exchange.sendResponseHeaders(200, body.length.toLong)
      exchange.getResponseBody.write(body)
      exchange.close()
    })
    serve("/obp-oidc/jwks", obpOidcKey)
    serve("/realms/obp-oidc/protocol/openid-connect/certs", otherIdpKey)
    server.start()
    server
  }

  private def base = s"http://127.0.0.1:${jwks.getAddress.getPort}"
  private def obpOidcIssuer = s"$base/obp-oidc"
  private def otherIdpIssuer = s"$base/realms/obp-oidc"

  override def afterAll(): Unit = {
    Try(jwks.stop(0))
    super.afterAll()
  }

  // PropsReset's afterEach puts the props back after each scenario. The braces let
  // check_test_isolation.py see that this call is inside a method, not at class level.
  private def trustBothIdentityProviders(): Unit = {
    setPropsValues(
      "oauth2.jwk_set.url" -> s"$base/obp-oidc/jwks,$base/realms/obp-oidc/protocol/openid-connect/certs",
      "oauth2.obp_oidc.issuer" -> obpOidcIssuer,
      "allow_oauth2_login" -> "true"
    )
  }

  private def idToken(issuer: String, sub: String, key: RSAKey, extra: (String, String)*): String = {
    val now = System.currentTimeMillis()
    val builder = new JWTClaimsSet.Builder()
      .issuer(issuer)
      .subject(sub)
      .audience("some-app")
      .claim("azp", "some-app")
      .issueTime(new Date(now - 1000))
      .expirationTime(new Date(now + 300 * 1000))
    extra.foreach { case (k, v) => builder.claim(k, v) }
    val jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID).build(), builder.build())
    jwt.sign(new RSASSASigner(key))
    jwt.serialize()
  }

  private def login(token: String): Box[User] =
    Await.result(OAuth2Login.getUserFuture(CallContext(authReqHeaderField = Full(s"Bearer $token"))), 30.seconds)._1

  private def victim = resourceUser1

  Feature("a trusted identity provider cannot speak for another") {

    Scenario("control: OBP-OIDC's own token for a local user logs in as that user") {
      trustBothIdentityProviders()
      val user = login(idToken(obpOidcIssuer, victim.idGivenByProvider, obpOidcKey))
      user.map(_.userId) shouldBe Full(victim.userId)
    }

    Scenario("a token naming OBP-OIDC as its issuer but signed by the other IdP's key is refused") {
      trustBothIdentityProviders()
      val forged = idToken(obpOidcIssuer, victim.idGivenByProvider, otherIdpKey)
      login(forged).map(_.userId) should not equal Full(victim.userId)
      login(forged).isDefined shouldBe false
      OAuth2Login.OBPOIDC.validateIdToken(forged).isDefined shouldBe false
    }

    Scenario("an issuer that merely contains 'obp-oidc' is not OBP-OIDC and never logs in as a local user") {
      trustBothIdentityProviders()
      val token = idToken(otherIdpIssuer, victim.idGivenByProvider, otherIdpKey, "provider" -> victim.provider)
      OAuth2Login.OBPOIDC.isIssuer(token) shouldBe false
      val user = login(token)
      user.map(_.userId) should not equal Full(victim.userId)
      user.foreach(_.provider should equal(otherIdpIssuer))
    }

    // The variants in GHSA-v76q-5474-v3r2, each signed with the other IdP's key.
    Scenario("advisory: an issuer elsewhere containing 'obp-oidc' does not log in as a local user") {
      trustBothIdentityProviders()
      login(idToken("https://partner-idp.example/realms/obp-oidc", victim.idGivenByProvider, otherIdpKey))
        .isDefined shouldBe false
    }

    Scenario("advisory: an issuer on the Keycloak host with a provider claim does not log in as a local user") {
      trustBothIdentityProviders()
      val token = idToken("http://localhost:7070/realms/partner", victim.idGivenByProvider, otherIdpKey,
        "typ" -> "Bearer", "provider" -> victim.provider)
      login(token).map(_.userId) should not equal Full(victim.userId)
      login(token).isDefined shouldBe false
    }

    Scenario("advisory: an issuer that is this instance's own provider name is refused, even with keys bound to it") {
      trustBothIdentityProviders()
      setPropsValues(OAuth2IssuerJwks.issuerMapPropsName ->
        s"${Constant.localIdentityProvider}=>$base/realms/obp-oidc/protocol/openid-connect/certs")
      val token = idToken(Constant.localIdentityProvider, victim.idGivenByProvider, otherIdpKey)
      login(token).isDefined shouldBe false
      OAuth2Login.UnknownProvider.getOrCreateResourceUser(token).isDefined shouldBe false
    }

    Scenario("a token naming an issuer no JWKS is bound to is refused even if a trusted key signed it") {
      trustBothIdentityProviders()
      val token = idToken("https://idp.elsewhere.example.com", victim.idGivenByProvider, obpOidcKey)
      login(token).isDefined shouldBe false
    }
  }

  Feature("which JWKS URLs an issuer is bound to") {
    val obpOidcJwks = "http://localhost:9000/obp-oidc/jwks"
    val keycloakJwks = "http://localhost:7070/realms/obp/protocol/openid-connect/certs"
    val googleJwks = "https://www.googleapis.com/oauth2/v3/certs"
    val azureJwks = "https://login.microsoftonline.com/common/discovery/v2.0/keys"
    val configured = List(obpOidcJwks, keycloakJwks, googleJwks, azureJwks)
    def bound(iss: String, explicit: List[(String, String)] = Nil) = OAuth2IssuerJwks.jwksUrlsFor(iss, configured, explicit)

    Scenario("an issuer gets the JWKS published under it, and only that") {
      bound("http://localhost:9000/obp-oidc") shouldBe List(obpOidcJwks)
      bound("http://localhost:9000/obp-oidc/") shouldBe List(obpOidcJwks)
      bound("HTTP://LOCALHOST:9000/obp-oidc") shouldBe List(obpOidcJwks)
      bound("http://localhost:7070/realms/obp") shouldBe List(keycloakJwks)
    }

    Scenario("look-alike issuers get nothing") {
      bound("obp-oidc") shouldBe Nil
      bound("http://localhost:7070/realms/obp-oidc") shouldBe Nil
      bound("http://localhost:9000/obp-oidc-evil") shouldBe Nil
      bound("http://localhost:9000/obp") shouldBe Nil
      bound("http://localhost:9000/x/../obp-oidc") shouldBe Nil
      bound("http://localhost:9000/obp-oidc?x=1") shouldBe Nil
      bound("http://localhost:7070/realms/other") shouldBe Nil
      bound("https://accounts.google.com.evil.example") shouldBe Nil
      bound("http:") shouldBe Nil
      bound("") shouldBe Nil
    }

    Scenario("Google and Microsoft issuers get their providers' key hosts") {
      bound("https://accounts.google.com") shouldBe List(googleJwks)
      bound("accounts.google.com") shouldBe List(googleJwks)
      bound("https://login.microsoftonline.com/97d6317d-60a0-413c-b50c-d799f60bfdd2/v2.0") shouldBe List(azureJwks)
      bound("https://sts.windows.net/97d6317d-60a0-413c-b50c-d799f60bfdd2/") shouldBe List(azureJwks)
    }

    Scenario("an explicit binding is the issuer's only binding, and its URL belongs to no other issuer") {
      val internal = "http://keycloak:8080/realms/obp/protocol/openid-connect/certs"
      val explicit = OAuth2IssuerJwks.parseIssuerMap(s"https://auth.example.com/realms/obp=>$internal, broken-entry")
      explicit shouldBe List("https://auth.example.com/realms/obp" -> internal)
      bound("https://auth.example.com/realms/obp", explicit) shouldBe List(internal)
      bound("https://auth.example.com/realms/obp/", explicit) shouldBe List(internal)
      bound("http://localhost:9000/obp-oidc", List("http://localhost:9000/obp-oidc/other" -> obpOidcJwks)) shouldBe Nil
    }
  }
}

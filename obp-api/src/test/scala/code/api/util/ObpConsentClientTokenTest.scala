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

package code.api.util

import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.{Date, UUID}

import code.api.RequestHeader
import code.api.util.APIUtil.HTTPParam
import code.api.v3_1_0.PostConsentBodyCommonJson
import code.consent.{ConsentStatus, Consents}
import code.consumer.Consumers
import code.model.{Consumer => ModelConsumer}
import code.setup.{DefaultUsers, ServerSetup}
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jose.jwk.{JWKSet, RSAKey}
import com.nimbusds.jose.{JWSAlgorithm, JWSHeader}
import com.nimbusds.jwt.{JWTClaimsSet, SignedJWT}
import com.sun.net.httpserver.HttpServer
import net.liftweb.common.{Box, Failure, Full}
import net.liftweb.util.Helpers.randomString
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._
import scala.util.Try

/**
 * An OBP consent presented in the Consent-Id header by a TPP that proves who it is with its own
 * client-credentials token in the Authorization header.
 *
 * The tokens are real: signed with a key generated here, whose public half a JWKS endpoint started by this
 * suite serves. Their issuer is under the default Keycloak host, so they take Keycloak's path.
 */
class ObpConsentClientTokenTest extends ServerSetup with DefaultUsers {

  object ObpConsentClientToken extends Tag("ObpConsentClientToken")

  private val realm = "http://localhost:7070/realms/obp"
  private val otherRealm = "http://localhost:7070/realms/other"
  private val obpPath = "/obp/v5.1.0/users/current"

  private val signingKey: RSAKey = new RSAKeyGenerator(2048).keyID("test-key").generate()

  private lazy val jwks: HttpServer = {
    val server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/certs", exchange => {
      val body = new JWKSet(signingKey.toPublicJWK).toString.getBytes(StandardCharsets.UTF_8)
      exchange.getResponseHeaders.add("Content-Type", "application/json")
      exchange.sendResponseHeaders(200, body.length.toLong)
      exchange.getResponseBody.write(body)
      exchange.close()
    })
    server.start()
    server
  }

  override def afterAll(): Unit = {
    Try(jwks.stop(0))
    super.afterAll()
  }

  // Called at the start of each scenario. PropsReset's afterEach puts the props back afterwards.
  private def useTestIdentityProvider(): Unit = {
    setPropsValues(
      "oauth2.jwk_set.url" -> s"http://127.0.0.1:${jwks.getAddress.getPort}/certs",
      // The keys are served from 127.0.0.1 while the tokens name the realms' public URLs: bind them explicitly.
      "oauth2.jwk_set.issuer_map" ->
        List(realm, otherRealm).map(r => s"$r=>http://127.0.0.1:${jwks.getAddress.getPort}/certs").mkString(","),
      "consents.allowed" -> "true",
      "consumer_validation_method_for_consent" -> "CONSUMER_KEY_VALUE"
    )
  }

  private def token(issuer: String, clientId: String, person: Option[String] = None, expiresInSeconds: Long = 300): String = {
    val now = System.currentTimeMillis()
    val claims = new JWTClaimsSet.Builder()
      .issuer(issuer)
      .subject(UUID.randomUUID().toString)
      .claim("azp", clientId)
      .claim("typ", "Bearer")
      .claim("preferred_username", person.getOrElse(s"service-account-$clientId"))
      .issueTime(new Date(now - 1000))
      .expirationTime(new Date(now + expiresInSeconds * 1000))
      .build()
    val jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signingKey.getKeyID).build(), claims)
    jwt.sign(new RSASSASigner(signingKey))
    jwt.serialize()
  }

  /** A Consumer as OBP-API creates it on first sight of a token: a generated key, the client id in azp. */
  private def consumerFor(clientId: String, issuer: String): ModelConsumer =
    Consumers.consumers.vend.getOrCreateConsumer(
      consumerId = None,
      key = Some(randomString(40).toLowerCase),
      secret = Some(randomString(40).toLowerCase),
      aud = None,
      azp = Some(clientId),
      iss = Some(issuer),
      sub = None,
      isActive = Some(true),
      name = Some(s"client $clientId"),
      appType = None,
      description = Some("consumer created on first sight of a token"),
      developerEmail = Some("eveline@example.com"),
      redirectURL = None,
      createdByUserId = Some(resourceUser1.userId)
    ).openOrThrowException("test consumer creation failed")

  /** An OBP consent for `createdBy`, created and signed as the consent endpoints do, and accepted. */
  private def acceptedConsentOf(createdBy: ModelConsumer): String = {
    val consumerId = createdBy.consumerId
    val consent = Consents.consentProvider.vend
      .createObpConsent(resourceUser1, Consent.challengeAnswerAtTestEnvironment, None, Some(createdBy))
      .openOrThrowException("test consent creation failed")
    val body = PostConsentBodyCommonJson(everything = false, bank_id = None, views = Nil, entitlements = Nil,
      consumer_id = Some(consumerId), consent_request_id = None, valid_from = None, time_to_live = Some(3600L))
    val jwt = Consent.createConsentJWT(resourceUser1, body, consent.secret, consent.consentId, Some(consumerId),
      None, 3600L, None)
    Consents.consentProvider.vend.setJsonWebToken(consent.consentId, jwt)
    Consents.consentProvider.vend.updateConsentStatus(consent.consentId, ConsentStatus.ACCEPTED)
    consent.consentId
  }

  /** Authentication of an OBP read with these credentials: the call context, or the refusal. */
  private def read(consentId: String, bearer: Option[String], consumerKeyHeader: Option[String])
  : Either[String, Box[CallContext]] = {
    val headers = List(HTTPParam(RequestHeader.`Consent-Id`, List(consentId))) ++
      consumerKeyHeader.map(k => HTTPParam(RequestHeader.`Consumer-Key`, List(k)))
    val cc = CallContext(url = obpPath, verb = "GET", requestHeaders = headers,
      authReqHeaderField = Box(bearer.map(t => s"Bearer $t")))
    Try(Await.result(APIUtil.getUserAndSessionContextFuture(cc), 30.seconds)) match {
      case scala.util.Success((Full(_), callContext)) => Right(Box(callContext))
      case scala.util.Success((Failure(message, _, _), _)) => Left(message)
      case scala.util.Success((other, _)) => Left(s"no user: $other")
      case scala.util.Failure(exception) => Left(exception.getMessage)
    }
  }

  private def refusal(result: Either[String, Any]): String =
    result.fold(identity, accepted => fail(s"expected a refusal, got $accepted"))

  Feature("An OBP consent read with the TPP's own client-credentials token") {

    Scenario("the consent's own client is accepted even though its Consumer key is not its client id", ObpConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val tpp = consumerFor(clientId, realm)
      val consentId = acceptedConsentOf(tpp)

      val callContext = read(consentId, Some(token(realm, clientId)), Some(clientId))
        .fold(message => fail(s"expected acceptance, got $message"), identity)

      callContext.flatMap(_.consumer).map(_.consumerId) shouldBe Full(tpp.consumerId)
    }

    Scenario("another TPP's client token is refused for this consent", ObpConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val otherClientId = "tpp-" + randomString(10).toLowerCase
      val consentId = acceptedConsentOf(consumerFor(clientId, realm))
      consumerFor(otherClientId, realm)

      And("naming the right client in Consumer-Key does not help: the token decides who the TPP is")
      refusal(read(consentId, Some(token(realm, otherClientId)), Some(clientId))) should include(ErrorMessages.ConsentNotFound)
    }

    Scenario("the same client id at another issuer is a different TPP", ObpConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = acceptedConsentOf(consumerFor(clientId, realm))
      consumerFor(clientId, otherRealm)

      refusal(read(consentId, Some(token(otherRealm, clientId)), None)) should include(ErrorMessages.ConsentNotFound)
      read(consentId, Some(token(realm, clientId)), None).isRight shouldBe true
    }

    Scenario("a token issued to a person proves no TPP: it is ignored, as before, and Consumer-Key decides", ObpConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val tpp = consumerFor(clientId, realm)
      val consentId = acceptedConsentOf(tpp)
      val persons = token(realm, clientId, person = Some(resourceUser1Name))

      read(consentId, Some(persons), Some(tpp.key)).isRight shouldBe true
      And("and it does not stand in for a wrong key")
      read(consentId, Some(persons), Some("not-a-key")).isLeft shouldBe true
    }

    Scenario("a client token does not stand in for the certificate this instance checks a consent's TPP by", ObpConsentClientToken) {
      useTestIdentityProvider()
      setPropsValues("consumer_validation_method_for_consent" -> "CONSUMER_CERTIFICATE")
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = acceptedConsentOf(consumerFor(clientId, realm))

      read(consentId, Some(token(realm, clientId)), None).isLeft shouldBe true
    }

    Scenario("an expired token is refused", ObpConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = acceptedConsentOf(consumerFor(clientId, realm))

      read(consentId, Some(token(realm, clientId, expiresInSeconds = -120)), Some(clientId)).isLeft shouldBe true
    }

    Scenario("without a token, Consumer-Key still decides as before", ObpConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val tpp = consumerFor(clientId, realm)
      val consentId = acceptedConsentOf(tpp)

      And("a client id is not a Consumer key")
      refusal(read(consentId, None, Some(clientId))) should include(ErrorMessages.ConsentNotFound)

      And("the Consumer's real key is accepted")
      read(consentId, None, Some(tpp.key)).isRight shouldBe true
    }
  }

  Feature("A OBP consent where consumer_validation_method_for_consent is CLIENT_CREDENTIALS_TOKEN") {

    def onlyClientCredentialsTokens(): Unit = {
      useTestIdentityProvider()
      setPropsValues("consumer_validation_method_for_consent" -> "CLIENT_CREDENTIALS_TOKEN")
    }

    Scenario("the consent's own client-credentials token is accepted", ObpConsentClientToken) {
      onlyClientCredentialsTokens()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = acceptedConsentOf(consumerFor(clientId, realm))

      read(consentId, Some(token(realm, clientId)), None).isRight shouldBe true
    }

    Scenario("the Consumer's real key without a token is refused: the consent id and key are not enough", ObpConsentClientToken) {
      onlyClientCredentialsTokens()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val tpp = consumerFor(clientId, realm)
      val consentId = acceptedConsentOf(tpp)

      refusal(read(consentId, None, Some(tpp.key))) should include(ErrorMessages.ConsentNeedsClientCredentialsToken)
    }

    Scenario("a token issued to a person does not count, even with the Consumer's real key", ObpConsentClientToken) {
      onlyClientCredentialsTokens()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val tpp = consumerFor(clientId, realm)
      val consentId = acceptedConsentOf(tpp)
      val persons = token(realm, clientId, person = Some(resourceUser1Name))

      refusal(read(consentId, Some(persons), Some(tpp.key))) should include(ErrorMessages.ConsentNeedsClientCredentialsToken)
    }

    Scenario("another TPP's client-credentials token is refused", ObpConsentClientToken) {
      onlyClientCredentialsTokens()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val otherClientId = "tpp-" + randomString(10).toLowerCase
      val consentId = acceptedConsentOf(consumerFor(clientId, realm))
      consumerFor(otherClientId, realm)

      refusal(read(consentId, Some(token(realm, otherClientId)), None)) should include(ErrorMessages.ConsentNotFound)
    }

    Scenario("without a token the answer is the same whether the consent exists or not", ObpConsentClientToken) {
      onlyClientCredentialsTokens()
      refusal(read(UUID.randomUUID().toString, None, None)) should include(ErrorMessages.ConsentNeedsClientCredentialsToken)
    }
  }
}

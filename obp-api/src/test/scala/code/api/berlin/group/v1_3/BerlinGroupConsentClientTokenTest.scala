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

package code.api.berlin.group.v1_3

import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.{Date, UUID}

import code.api.OAuth2Login
import code.api.RequestHeader
import code.api.berlin.group.ConstantsBG
import code.api.berlin.group.signing.TestCertificateGenerator
import code.api.util.APIUtil.HTTPParam
import code.api.util.{APIUtil, CallContext, Consent, ErrorMessages}
import code.consent.{ConsentProvider, ConsentStatus, Consents, MappedConsentProvider}
import code.consumer.Consumers
import code.model.{Consumer => ModelConsumer, UserX}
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
 * A Berlin Group consent read on which the TPP proves who it is with its own client-credentials token, sent
 * in the Authorization header beside Consent-ID.
 *
 * The tokens are real: signed with a key generated here, whose public half a JWKS endpoint started by this
 * suite serves, so signature and lifetime are checked as they are for any other token. Their issuer is under
 * the default Keycloak host, so they take Keycloak's path.
 */
class BerlinGroupConsentClientTokenTest extends BerlinGroupConsentFixtures {

  object ConsentClientToken extends Tag("BerlinGroupConsentClientToken")

  private val realm = "http://localhost:7070/realms/obp"
  private val otherRealm = "http://localhost:7070/realms/other"

  private val signingKey: RSAKey = new RSAKeyGenerator(2048).keyID("test-key").generate()
  private val strangerKey: RSAKey = new RSAKeyGenerator(2048).keyID("test-key").generate()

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

  private def token(issuer: String, clientId: String, person: Option[String] = None,
                    expiresInSeconds: Long = 300, key: RSAKey = signingKey): String = {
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
    val jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID).build(), claims)
    jwt.sign(new RSASSASigner(key))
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

  /** A valid Berlin Group consent created by `createdBy` and authorised by user1. */
  private def validConsentOf(createdBy: ModelConsumer): String = {
    val body = bgConsentPostBody()
    val validUntil = BgSpecValidation.getDate(body.validUntil)
    val created = Consents.consentProvider.vend.createBerlinGroupConsent(
      user = Some(resourceUser1),
      consumer = Some(createdBy),
      recurringIndicator = body.recurringIndicator,
      validUntil = validUntil,
      frequencyPerDay = body.frequencyPerDay,
      combinedServiceIndicator = false,
      apiStandard = Some(ConstantsBG.berlinGroupVersion1.apiStandard),
      apiVersion = Some(ConstantsBG.berlinGroupVersion1.apiShortVersion)
    ).openOrThrowException("test consent creation failed")
    val jwt = Await.result(
      Consent.createBerlinGroupConsentJWT(Some(resourceUser1), body, created.secret, created.consentId,
        Some(createdBy.consumerId), Some(validUntil), None),
      10.seconds
    ).openOrThrowException("test consent JWT creation failed")
    Consents.consentProvider.vend.setJsonWebToken(created.consentId, jwt)
    Consents.consentProvider.vend.updateConsentStatus(created.consentId, ConsentStatus.valid)
    created.consentId
  }

  /** Authentication of a Berlin Group account read with these credentials: the user and call context, or the refusal. */
  private def read(consentId: String, bearer: Option[String], consumerKeyHeader: Option[String], served: Boolean = false,
                   requestId: Option[String] = None, signingHeaders: List[(String, String)] = Nil)
  : Either[String, (Box[code.api.util.CallContext], Box[com.openbankproject.commons.model.User])] = {
    val headers = List(HTTPParam(RequestHeader.`Consent-ID`, List(consentId))) ++
      consumerKeyHeader.map(k => HTTPParam(RequestHeader.`Consumer-Key`, List(k))) ++
      requestId.map(id => HTTPParam(RequestHeader.`X-Request-ID`, List(id))) ++
      signingHeaders.map { case (name, value) => HTTPParam(name, List(value)) }
    // A served request carries the ResourceDoc of the endpoint that serves it; only then is a use counted.
    val cc = CallContext(url = "/berlin-group/v1.3/accounts",
      verb = "GET", requestHeaders = headers, authReqHeaderField = Box(bearer.map(t => s"Bearer $t")),
      resourceDocument = if (served) Http4sBGv13AIS.resourceDocs.headOption else None)
    Try(Await.result(APIUtil.getUserAndSessionContextFuture(cc), 30.seconds)) match {
      case scala.util.Success((Full(user), callContext)) => Right((Box(callContext), Full(user)))
      case scala.util.Success((Failure(message, _, _), _)) => Left(message)
      case scala.util.Success((other, _)) => Left(s"no user: $other")
      case scala.util.Failure(exception) => Left(exception.getMessage)
    }
  }

  private def refusal(result: Either[String, Any]): String =
    result.fold(identity, accepted => fail(s"expected a refusal, got $accepted"))

  Feature("A Berlin Group consent read with the TPP's own client-credentials token") {

    Scenario("the consent's own client is accepted, and its token's user takes no part", ConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val tpp = consumerFor(clientId, realm)
      val consentId = validConsentOf(tpp)

      val result = read(consentId, Some(token(realm, clientId)), Some(clientId))

      result.isRight shouldBe true
      val (callContext, _) = result.fold(message => fail(s"expected acceptance, got $message"), identity)
      callContext.flatMap(_.consumer).map(_.consumerId) shouldBe Full(tpp.consumerId)
      callContext.flatMap(_.consenter).map(_.userId) shouldBe Full(resourceUser1.userId)
      And("no user was created or looked up for the client's token")
      UserX.findByProviderId(provider = OAuth2Login.Keycloak.clientCredentialsProvider, idGivenByProvider = clientId) shouldBe empty
    }

    Scenario("another TPP's client token is refused for this consent", ConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val otherClientId = "tpp-" + randomString(10).toLowerCase
      val consentId = validConsentOf(consumerFor(clientId, realm))
      consumerFor(otherClientId, realm)

      And("naming the right client in Consumer-Key does not help: the token decides who the TPP is")
      val result = read(consentId, Some(token(realm, otherClientId)), Some(clientId))

      refusal(result) should include(ErrorMessages.ConsentNotFound)
    }

    Scenario("the same client id at another issuer is a different TPP", ConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = validConsentOf(consumerFor(clientId, realm))
      consumerFor(clientId, otherRealm)

      refusal(read(consentId, Some(token(otherRealm, clientId)), Some(clientId))) should include(ErrorMessages.ConsentNotFound)
      read(consentId, Some(token(realm, clientId)), Some(clientId)).isRight shouldBe true
    }

    Scenario("a token issued to a person proves no TPP: it is ignored, as before, and Consumer-Key decides", ConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val tpp = consumerFor(clientId, realm)
      val consentId = validConsentOf(tpp)
      val persons = token(realm, clientId, person = Some(resourceUser1Name))

      read(consentId, Some(persons), Some(tpp.key)).isRight shouldBe true
      And("and it does not stand in for a wrong key")
      read(consentId, Some(persons), Some("not-a-key")).isLeft shouldBe true
    }

    Scenario("a client token does not stand in for the certificate this instance checks a consent's TPP by", ConsentClientToken) {
      useTestIdentityProvider()
      setPropsValues("consumer_validation_method_for_consent" -> "CONSUMER_CERTIFICATE")
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = validConsentOf(consumerFor(clientId, realm))

      refusal(read(consentId, Some(token(realm, clientId)), None)) should include(ErrorMessages.ConsentDoesNotMatchConsumer)
    }

    Scenario("an expired token is refused", ConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = validConsentOf(consumerFor(clientId, realm))

      read(consentId, Some(token(realm, clientId, expiresInSeconds = -120)), Some(clientId)).isLeft shouldBe true
    }

    Scenario("a token signed by a key the identity provider does not publish is refused", ConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = validConsentOf(consumerFor(clientId, realm))

      read(consentId, Some(token(realm, clientId, key = strangerKey)), Some(clientId)).isLeft shouldBe true
    }

    Scenario("a token from an issuer OBP-API does not know is ignored, as before, and Consumer-Key decides", ConsentClientToken) {
      useTestIdentityProvider()
      val consentId = validConsentOf(testConsumer)
      val foreign = token("https://idp.elsewhere.example.com/realms/x", testConsumer.key, key = strangerKey)

      read(consentId, Some(foreign), Some(testConsumer.key)).isRight shouldBe true
      And("and it does not stand in for a wrong key")
      read(consentId, Some(foreign), Some("not-a-key")).isLeft shouldBe true
    }

    Scenario("without a token, a Consumer whose key is the client id is still found by Consumer-Key", ConsentClientToken) {
      useTestIdentityProvider()
      val consentId = validConsentOf(testConsumer)

      read(consentId, None, Some(testConsumer.key)).isRight shouldBe true
      And("and a wrong key is still refused")
      read(consentId, None, Some("not-a-key")).isLeft shouldBe true
    }

    Scenario("without a token, a client id in Consumer-Key is still not enough for a Consumer whose key differs", ConsentClientToken) {
      useTestIdentityProvider()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = validConsentOf(consumerFor(clientId, realm))

      read(consentId, None, Some(clientId)).isLeft shouldBe true
    }
  }

  /** The stored consents as they are, except that recording a use of a consent today fails. */
  private val consentsThatCannotCountUses: ConsentProvider =
    java.lang.reflect.Proxy.newProxyInstance(
      classOf[ConsentProvider].getClassLoader,
      Array[Class[_]](classOf[ConsentProvider]),
      (_: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]) =>
        if (method.getName == "compareAndSetBerlinGroupUsesSoFarToday") Failure("The database did not answer")
        else try method.invoke(MappedConsentProvider, (if (args == null) Array.empty[AnyRef] else args): _*)
        catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
    ).asInstanceOf[ConsentProvider]

  // Only X-Request-ID is mandatory here, so a read passes the Berlin Group header checks exactly when it sends one.
  private def onlyRequestIdIsMandatory(): Unit = {
    setPropsValues("berlin_group_mandatory_headers" -> RequestHeader.`X-Request-ID`)
  }

  private def usesSoFarToday(consentId: String) =
    Consents.consentProvider.vend.getConsentByConsentId(consentId).map(_.usesSoFarTodayCounter)

  Feature("Counting a Berlin Group consent's uses without the PSU") {

    Scenario("a use without the PSU is counted", ConsentClientToken) {
      useTestIdentityProvider()
      onlyRequestIdIsMandatory()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = validConsentOf(consumerFor(clientId, realm))

      read(consentId, Some(token(realm, clientId)), Some(clientId), served = true,
        requestId = Some(UUID.randomUUID().toString)).isRight shouldBe true

      usesSoFarToday(consentId) shouldBe Full(1)
    }

    Scenario("a read the header checks refuse is not counted", ConsentClientToken) {
      useTestIdentityProvider()
      onlyRequestIdIsMandatory()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = validConsentOf(consumerFor(clientId, realm))

      // Without X-Request-ID the request is answered 400, but by the header checks that follow authentication,
      // so authentication itself accepts it.
      (1 to 3).foreach(_ => read(consentId, Some(token(realm, clientId)), Some(clientId), served = true).isRight shouldBe true)
      usesSoFarToday(consentId) shouldBe Full(0)

      read(consentId, Some(token(realm, clientId)), Some(clientId), served = true,
        requestId = Some(UUID.randomUUID().toString)).isRight shouldBe true
      usesSoFarToday(consentId) shouldBe Full(1)
    }

    Scenario("a read whose signature does not verify is not counted", ConsentClientToken) {
      useTestIdentityProvider()
      onlyRequestIdIsMandatory()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = validConsentOf(consumerFor(clientId, realm))
      val (tpp, trustStore) = TestCertificateGenerator.generateTestCertificateWithTempFiles().get
      val stranger = TestCertificateGenerator.generateTestCertificate().get
      setPropsValues(
        "truststore.path.tpp_signature" -> trustStore.toString,
        "truststore.password.tpp_signature" -> "testpassword123",
        "truststore.alias.tpp_signature" -> "test-tpp-alias",
        "use_tpp_signature_revocation_list" -> "false"
      )

      // The headers of a signed read that shows the TPP's certificate, signed with the given private key.
      def signedWith(key: java.security.PrivateKey, requestId: String): List[(String, String)] = {
        val base64 = java.util.Base64.getEncoder
        val digest = "SHA-256=" + base64.encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(Array.empty[Byte]))
        val signer = java.security.Signature.getInstance("SHA256withRSA")
        signer.initSign(key)
        signer.update(s"digest: $digest\nx-request-id: $requestId".getBytes(StandardCharsets.UTF_8))
        List(
          RequestHeader.Digest -> digest,
          RequestHeader.Signature -> (s"""keyId="SN=${tpp.serialNumber}, CA=CN=Test Berlin Group TPP, O=Test Bank", algorithm="rsa-sha256", """ +
            s"""headers="digest x-request-id", signature="${base64.encodeToString(signer.sign())}""""),
          RequestHeader.`TPP-Signature-Certificate` -> base64.encodeToString(tpp.certificatePem.getBytes(StandardCharsets.UTF_8))
        )
      }
      def signedRead(key: java.security.PrivateKey) = {
        val requestId = UUID.randomUUID().toString
        read(consentId, Some(token(realm, clientId)), Some(clientId), served = true,
          requestId = Some(requestId), signingHeaders = signedWith(key, requestId))
      }

      // Authentication accepts the read; the signature check that follows it answers 401.
      (1 to 3).foreach(_ => signedRead(stranger.privateKey))
      usesSoFarToday(consentId) shouldBe Full(0)

      signedRead(tpp.privateKey).isRight shouldBe true
      usesSoFarToday(consentId) shouldBe Full(1)
    }

    Scenario("a use without the PSU is refused when it cannot be recorded", ConsentClientToken) {
      useTestIdentityProvider()
      onlyRequestIdIsMandatory()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = validConsentOf(consumerFor(clientId, realm))

      val result = Consents.consentProvider.doWith(consentsThatCannotCountUses) {
        read(consentId, Some(token(realm, clientId)), Some(clientId), served = true,
          requestId = Some(UUID.randomUUID().toString))
      }

      refusal(result) should include(ErrorMessages.ConsentAccessNotRecorded.trim)
    }
  }

  Feature("A Berlin Group consent where consumer_validation_method_for_consent is CLIENT_CREDENTIALS_TOKEN") {

    def onlyClientCredentialsTokens(): Unit = {
      useTestIdentityProvider()
      setPropsValues("consumer_validation_method_for_consent" -> "CLIENT_CREDENTIALS_TOKEN")
    }

    Scenario("the consent's own client-credentials token is accepted", ConsentClientToken) {
      onlyClientCredentialsTokens()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val consentId = validConsentOf(consumerFor(clientId, realm))

      read(consentId, Some(token(realm, clientId)), None).isRight shouldBe true
    }

    Scenario("the Consumer's real key without a token is refused: the consent id and key are not enough", ConsentClientToken) {
      onlyClientCredentialsTokens()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val tpp = consumerFor(clientId, realm)
      val consentId = validConsentOf(tpp)

      refusal(read(consentId, None, Some(tpp.key))) should include(ErrorMessages.ConsentNeedsClientCredentialsToken)
    }

    Scenario("a token issued to a person does not count, even with the Consumer's real key", ConsentClientToken) {
      onlyClientCredentialsTokens()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val tpp = consumerFor(clientId, realm)
      val consentId = validConsentOf(tpp)
      val persons = token(realm, clientId, person = Some(resourceUser1Name))

      refusal(read(consentId, Some(persons), Some(tpp.key))) should include(ErrorMessages.ConsentNeedsClientCredentialsToken)
    }

    Scenario("another TPP's client-credentials token is refused", ConsentClientToken) {
      onlyClientCredentialsTokens()
      val clientId = "tpp-" + randomString(10).toLowerCase
      val otherClientId = "tpp-" + randomString(10).toLowerCase
      val consentId = validConsentOf(consumerFor(clientId, realm))
      consumerFor(otherClientId, realm)

      refusal(read(consentId, Some(token(realm, otherClientId)), None)) should include(ErrorMessages.ConsentNotFound)
    }

    Scenario("without a token the answer is the same whether the consent exists or not", ConsentClientToken) {
      onlyClientCredentialsTokens()
      refusal(read(UUID.randomUUID().toString, None, None)) should include(ErrorMessages.ConsentNeedsClientCredentialsToken)
    }
  }
}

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

package code.api.berlin.group.signing

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.berlin.group.v1_3.BerlinGroupServerSetupV1_3
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.ErrorMessagesBG
import code.api.util.APIUtil.HTTPParam
import code.api.util.BerlinGroupSigning
import code.api.util.ErrorMessages.X509PublicKeyCannotVerify
import org.json4s.{jvalue2extractable, jvalue2monadic}

import java.nio.charset.StandardCharsets
import java.security.{KeyPairGenerator, MessageDigest, Signature}
import java.util.{Base64, UUID}
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic

/**
 * The rules NextGenPSD2 IG 1.3.12, section 12.2, puts on the Signature header of a signed request: which
 * headers it signs, and which algorithm it names. A request that breaks them is 401 SIGNATURE_INVALID.
 */
class BerlinGroupSignatureRulesTest extends BerlinGroupServerSetupV1_3 with PSD2SigningTestSupport {

  override def beforeEach(): Unit = {
    super.beforeEach()
    setPropsValues(
      "use_consumer_limits" -> "false",
      "allow_anonymous_access" -> "true",
      "berlin_group_psd2_signing_enabled" -> "true"
    )
    validateTestSetup()
  }

  private val ConsentBody = """{
    "access": {"accounts": [], "balances": [], "transactions": []},
    "recurringIndicator": true,
    "validUntil": "2027-12-31",
    "frequencyPerDay": 4
  }"""

  private val RedirectUri = "https://tpp.example.com/redirect"
  private val XRequestIdHeader = "X-Request-ID"
  private val TppRedirectUriHeader = "TPP-Redirect-URI"
  private val SignedXRequestId = "x-request-id"
  private val SignedTppRedirectUri = "tpp-redirect-uri"
  private val Sha256 = "SHA-256"
  private val Sha512 = "SHA-512"
  private val DateNotAllowed = "may not include date"
  private val HmacSha256 = "hmac-sha256"
  private val PsuIpAddress = "127.0.0.1"

  private def sha(algorithm: String, body: String): String =
    Base64.getEncoder.encodeToString(MessageDigest.getInstance(algorithm).digest(body.getBytes(StandardCharsets.UTF_8)))

  /**
   * A consent request signed with the generated test certificate. `signed` is the Signature header's headers
   * list; `sent` are further request headers. Nothing is checked here, so a test can break any rule.
   */
  private def signedConsentRequest(signed: List[String],
                                   sent: Map[String, String] = Map.empty,
                                   algorithm: String = "rsa-sha256",
                                   jcaAlgorithm: String = "SHA256withRSA",
                                   digest: Option[String] = None): List[(String, String)] = {
    val certificateData = getCertificateData.get
    val requestHeaders = Map(
      "Content-Type" -> "application/json",
      XRequestIdHeader -> UUID.randomUUID().toString,
      "Digest" -> digest.getOrElse(s"SHA-256=${sha(Sha256, ConsentBody)}"),
      "PSU-IP-Address" -> PsuIpAddress
    ) ++ sent
    val values = requestHeaders.map { case (name, value) => name.toLowerCase -> value }
    val signingString = signed.map(name => s"$name: ${values.getOrElse(name.toLowerCase, "")}").mkString("\n")
    val signer = Signature.getInstance(jcaAlgorithm)
    signer.initSign(certificateData.privateKey)
    signer.update(signingString.getBytes(StandardCharsets.UTF_8))
    val signature = Base64.getEncoder.encodeToString(signer.sign())
    (requestHeaders ++ Map(
      "Signature" -> s"""keyId="$berlinGroupKeyId", algorithm="$algorithm", headers="${signed.mkString(" ")}", signature="$signature"""",
      "TPP-Signature-Certificate" -> Base64.getEncoder.encodeToString(certificateData.certificatePem.getBytes(StandardCharsets.UTF_8))
    )).toList
  }

  private def post(headers: List[(String, String)], body: String = ConsentBody) =
    makePostRequestAdditionalHeader((V1_3_BG / "consents").POST, body, headers)

  /** The request got past the signature: the test certificate's TPP is not a regulated entity, so it stops there. */
  private def passesTheSignatureCheck(headers: List[(String, String)]): Unit = {
    val response = post(headers)
    response.code should equal(401)
    response.body.extractAs[ErrorMessagesBG].tppMessages.head.code should equal("CERTIFICATE_BLOCKED")
  }

  private def isSignatureInvalid(headers: List[(String, String)], textIncludes: String): Unit = {
    val response = post(headers)
    response.code should equal(401)
    val message = response.body.extractAs[ErrorMessagesBG].tppMessages.head
    message.code should equal("SIGNATURE_INVALID")
    message.text should include(X509PublicKeyCannotVerify)
    message.text should include(textIncludes)
  }

  private def params(headers: (String, String)*): List[HTTPParam] =
    headers.toList.map { case (name, value) => HTTPParam(name, List(value)) }

  Feature("the Signature header's headers list (IG 1.3.12, 12.2)") {

    Scenario("the list check names what is missing and what is not allowed") {
      val problem = BerlinGroupSigning.signedHeadersProblem _
      problem(List("digest", SignedXRequestId), Nil) shouldBe None
      problem(List("Digest", XRequestIdHeader, SignedTppRedirectUri), params(TppRedirectUriHeader -> RedirectUri)) shouldBe None
      problem(List("digest"), Nil).get should include("must include x-request-id")
      problem(List("digest", SignedXRequestId), params("PSU-ID" -> "PSU-1234")).get should include("must include psu-id")
      problem(List("digest", SignedXRequestId, "date"), Nil).get should include(DateNotAllowed)
      problem(List("digest", SignedXRequestId, "psu-corporate-id"), Nil).get should include("may not include psu-corporate-id")
    }

    Scenario("a sent conditional header may be left out when berlin_group_signature_require_conditional_headers is false") {
      setPropsValues("berlin_group_signature_require_conditional_headers" -> "false")
      BerlinGroupSigning.signedHeadersProblem(List("digest", SignedXRequestId), params(TppRedirectUriHeader -> RedirectUri)) shouldBe None
      BerlinGroupSigning.signedHeadersProblem(List("digest", SignedXRequestId, "date"), Nil).get should include(DateNotAllowed)
    }

    Scenario("a request that signs digest and x-request-id gets past the signature check") {
      passesTheSignatureCheck(signedConsentRequest(List("digest", SignedXRequestId)))
    }

    Scenario("a request that sends TPP-Redirect-URI and signs it gets past the signature check") {
      passesTheSignatureCheck(signedConsentRequest(List("digest", SignedXRequestId, SignedTppRedirectUri), Map(TppRedirectUriHeader -> RedirectUri)))
    }

    Scenario("a signature without x-request-id is SIGNATURE_INVALID") {
      isSignatureInvalid(signedConsentRequest(List("digest", SignedTppRedirectUri), Map(TppRedirectUriHeader -> RedirectUri)),
        "must include x-request-id")
    }

    Scenario("a signature that leaves out a TPP-Redirect-URI the request sends is SIGNATURE_INVALID") {
      isSignatureInvalid(signedConsentRequest(List("digest", SignedXRequestId), Map(TppRedirectUriHeader -> RedirectUri)),
        "must include tpp-redirect-uri")
    }

    Scenario("a signature that also covers psu-ip-address or date is SIGNATURE_INVALID") {
      isSignatureInvalid(signedConsentRequest(List("digest", SignedXRequestId, "psu-ip-address")), "may not include psu-ip-address")
      val now = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC)
        .format(java.time.format.DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", java.util.Locale.US))
      isSignatureInvalid(signedConsentRequest(List("digest", SignedXRequestId, "date"), Map("Date" -> now)), DateNotAllowed)
    }
  }

  Feature("the Digest of a signed request (IG 1.3.12, 12.1)") {

    Scenario("a Signature and a certificate without a Digest is 400 FORMAT_ERROR naming Digest") {
      val response = post(signedConsentRequest(List("digest", SignedXRequestId)).filterNot(_._1 == "Digest"))
      response.code should equal(400)
      val message = response.body.extractAs[ErrorMessagesBG].tppMessages.head
      message.code should equal("FORMAT_ERROR")
      message.text should include("Digest")
    }

    Scenario("a Digest without a Signature is not a signed request") {
      val response = post(List(
        "Content-Type" -> "application/json",
        XRequestIdHeader -> UUID.randomUUID().toString,
        "PSU-IP-Address" -> PsuIpAddress,
        "Digest" -> s"SHA-256=${sha(Sha256, ConsentBody)}"
      ))
      val codes = (response.body \ "tppMessages" \\ "code").values.toString
      codes should not include "FORMAT_ERROR"
      codes should not include "SIGNATURE_INVALID"
    }

    Scenario("the Digest check takes SHA-256 and SHA-512 and refuses any other algorithm") {
      val body = "{}"
      BerlinGroupSigning.digestMatchesBody(s"SHA-256=${sha(Sha256, body)}", body) shouldBe Right(true)
      BerlinGroupSigning.digestMatchesBody(s"sha-512=${sha(Sha512, body)}", body) shouldBe Right(true)
      BerlinGroupSigning.digestMatchesBody(s"SHA-512=${sha(Sha256, body)}", body) shouldBe Right(false)
      BerlinGroupSigning.digestMatchesBody("MD5=1B2M2Y8AsgTpgAmY7PhCfg==", body) shouldBe a[Left[_, _]]
      BerlinGroupSigning.digestMatchesBody(Sha256, body) shouldBe a[Left[_, _]]
    }

    Scenario("a request whose SHA-512 Digest is right gets past the signature check") {
      passesTheSignatureCheck(signedConsentRequest(List("digest", SignedXRequestId), digest = Some(s"SHA-512=${sha(Sha512, ConsentBody)}")))
    }

    Scenario("a SHA-512 Digest that does not match the body is SIGNATURE_INVALID") {
      isSignatureInvalid(signedConsentRequest(List("digest", SignedXRequestId), digest = Some(s"SHA-512=${sha(Sha512, "{}")}")),
        X509PublicKeyCannotVerify)
    }

    Scenario("a Digest with another algorithm is 400 FORMAT_ERROR") {
      val response = post(signedConsentRequest(List("digest", SignedXRequestId), digest = Some("MD5=1B2M2Y8AsgTpgAmY7PhCfg==")))
      response.code should equal(400)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.code should equal("FORMAT_ERROR")
    }
  }

  Feature("the Signature header's algorithm (IG 1.3.12, 12.2)") {

    Scenario("the algorithm must suit the key and hash with SHA-256 or SHA-512") {
      val generator = KeyPairGenerator.getInstance("RSA")
      generator.initialize(2048)
      val rsaKey = generator.generateKeyPair().getPublic
      BerlinGroupSigning.jcaSignatureAlgorithm("rsa-sha256", rsaKey) shouldBe Some("SHA256withRSA")
      BerlinGroupSigning.jcaSignatureAlgorithm("RSA-SHA512", rsaKey) shouldBe Some("SHA512withRSA")
      BerlinGroupSigning.jcaSignatureAlgorithm(HmacSha256, rsaKey) shouldBe None
      BerlinGroupSigning.jcaSignatureAlgorithm("rsa-sha1", rsaKey) shouldBe None
      BerlinGroupSigning.jcaSignatureAlgorithm("ecdsa-sha256", rsaKey) shouldBe None
    }

    Scenario("a request signed with rsa-sha512 gets past the signature check") {
      passesTheSignatureCheck(signedConsentRequest(List("digest", SignedXRequestId), algorithm = "rsa-sha512", jcaAlgorithm = "SHA512withRSA"))
    }

    Scenario("algorithm hmac-sha256 with an RSA certificate is SIGNATURE_INVALID") {
      isSignatureInvalid(signedConsentRequest(List("digest", SignedXRequestId), algorithm = HmacSha256), HmacSha256)
    }

    Scenario("a signature made with SHA-256 but named rsa-sha512 does not verify") {
      isSignatureInvalid(signedConsentRequest(List("digest", SignedXRequestId), algorithm = "rsa-sha512"), X509PublicKeyCannotVerify)
    }
  }
}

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
import code.api.util.BerlinGroupSigning
import code.api.util.ErrorMessages.X509PublicKeyCannotVerify
import org.json4s.jvalue2extractable

import java.nio.charset.StandardCharsets
import java.security.{KeyPairGenerator, Signature}
import java.util.Base64

/**
 * A Signature header whose value cannot be an RSA signature of the certificate's key (wrong length,
 * not Base64, empty) is a signature that does not verify, and is answered like one: 401 SIGNATURE_INVALID.
 */
class BerlinGroupSignatureFormatTest extends BerlinGroupServerSetupV1_3 with PSD2SigningTestSupport {

  override def beforeEach(): Unit = {
    super.beforeEach()
    setPropsValues(
      "use_consumer_limits" -> "false",
      "allow_anonymous_access" -> "true",
      "berlin_group_psd2_signing_enabled" -> "true"
    )
    validateTestSetup()
  }

  private val SigningString = "digest: SHA-256=abc\ndate: Thu, 04 Dec 2026 12:00:00 GMT\nx-request-id: 1"

  private val ConsentBody = """{
    "access": {"accounts": [], "balances": [], "transactions": []},
    "recurringIndicator": true,
    "validUntil": "2027-12-31",
    "frequencyPerDay": 4
  }"""

  private val SignatureValue = """signature="[^"]*"""".r

  private def randomBase64(bytes: Int): String = {
    val buffer = new Array[Byte](bytes)
    new java.security.SecureRandom().nextBytes(buffer)
    Base64.getEncoder.encodeToString(buffer)
  }

  /** The signed headers of a consent request, with the signature value replaced by `signatureValue`. */
  private def headersWithSignature(signatureValue: String): List[(String, String)] =
    signPSD2Request(ConsentBody).map {
      case ("Signature", header) => "Signature" -> SignatureValue.replaceFirstIn(header, s"""signature="$signatureValue"""")
      case other => other
    }.toList

  Feature("verifySignature answers false for a value that cannot be a signature") {
    val keyPair = {
      val generator = KeyPairGenerator.getInstance("RSA")
      generator.initialize(2048)
      generator.generateKeyPair()
    }

    Scenario("a correct signature verifies") {
      val signer = Signature.getInstance("SHA256withRSA")
      signer.initSign(keyPair.getPrivate)
      signer.update(SigningString.getBytes(StandardCharsets.UTF_8))
      val signature = Base64.getEncoder.encodeToString(signer.sign())
      BerlinGroupSigning.verifySignature(SigningString, signature, keyPair.getPublic) should equal(true)
    }

    Scenario("a signature of the wrong length, text that is not Base64 and an empty value do not verify") {
      List(randomBase64(256), randomBase64(252), randomBase64(64), "!!!notbase64!!!", "").foreach { signature =>
        BerlinGroupSigning.verifySignature(SigningString, signature, keyPair.getPublic) should equal(false)
      }
    }
  }

  Feature("a malformed signature on a Berlin Group request is SIGNATURE_INVALID") {
    Scenario("a wrong signature of the right length, one of the wrong length, one that is not Base64 and an empty one") {
      List(randomBase64(256), randomBase64(64), "!!!notbase64!!!", "").foreach { signatureValue =>
        When(s"the consent request is signed with signature value '${signatureValue.take(20)}'")
        val response = makePostRequestAdditionalHeader(
          (V1_3_BG / "consents").POST, ConsentBody, headersWithSignature(signatureValue))

        Then("it is refused as a signature that does not verify")
        response.code should equal(401)
        val message = response.body.extractAs[ErrorMessagesBG].tppMessages.head
        message.code should equal("SIGNATURE_INVALID")
        message.text should include(X509PublicKeyCannotVerify)
      }
    }
  }
}

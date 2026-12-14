package code.util

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

class SecureLoggingTest extends AnyFlatSpec with Matchers {

  private val payloadAndSignature = "eyJzdWIiOiJ1c2VyLTEifQ.c2lnbmF0dXJlLXBhcnQ"
  private val jwt = s"eyJhbGciOiJIUzI1NiJ9.$payloadAndSignature"

  "SecureLogging.maskSensitive" should "mask a JWT that follows no name it knows" in {
    val masked = SecureLogging.maskSensitive(s"validateJwtToken says: jwt is verified $jwt")
    masked should not include payloadAndSignature
    masked shouldBe "validateJwtToken says: jwt is verified eyJhbGciOiJIUzI1NiJ9.***"
  }

  it should "mask a JWT inside brackets" in {
    SecureLogging.maskSensitive(s"jwtToken($jwt)") should not include payloadAndSignature
  }
}

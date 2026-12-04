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

import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages.ScaMethodNotDefined
import code.setup.APIResponse
import code.transactionChallenge.Challenges
import org.scalatest.Tag

/**
 * The passcode of a challenge is either sent to the PSU or, for the DUMMY method, fixed. A fixed
 * passcode is only for test and sandbox instances, so it has to be switched on explicitly; and a
 * method this instance has no sender for must not fall back to a fixed passcode either.
 */
class BerlinGroupV13ScaMethodTest extends BerlinGroupConsentFixtures {

  object BerlinGroupV13ScaMethod extends Tag("BerlinGroupV13ScaMethod")

  private val StartAuthorisationBody = """{"scaAuthenticationData":""}"""
  private val ScaMethodNotDefinedCode = ScaMethodNotDefined.takeWhile(_ != ':')

  private def startConsentAuthorisation(consentId: String): APIResponse =
    makePostRequest((V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1), StartAuthorisationBody)

  private def storedChallengeCount(consentId: String): Int =
    Challenges.ChallengeProvider.vend.getChallengesByConsentId(consentId).map(_.size).openOr(0)

  feature("which SCA methods may issue a fixed passcode") {

    scenario("DUMMY issues its fixed passcode only when sca_allow_dummy is on", BerlinGroupV13ScaMethod) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY", "sca_allow_dummy" -> "true")
      val consentId = createUnclaimedBerlinGroupConsent().consentId
      startConsentAuthorisation(consentId).code should equal(201)
      storedChallengeCount(consentId) should equal(1)
    }

    scenario("DUMMY is refused when sca_allow_dummy is off, and no challenge is stored", BerlinGroupV13ScaMethod) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY", "sca_allow_dummy" -> "false")
      val consentId = createUnclaimedBerlinGroupConsent().consentId
      val response = startConsentAuthorisation(consentId)
      withClue("a production instance left on DUMMY accepts 123 as every PSU's passcode: ") {
        response.code should equal(400)
        response.body.toString should include(ScaMethodNotDefinedCode)
        storedChallengeCount(consentId) should equal(0)
      }
    }

    scenario("a method this instance has no sender for is refused, not answered with a fixed passcode", BerlinGroupV13ScaMethod) {
      Seq("CHIP_OTP", "PHOTO_OTP", "PUSH_OTP") foreach { method =>
        setPropsValues("suggested_default_sca_method" -> method, "sca_allow_dummy" -> "true")
        val consentId = createUnclaimedBerlinGroupConsent().consentId
        val response = startConsentAuthorisation(consentId)
        withClue(s"$method fell back to the fixed passcode 123: ") {
          response.code should equal(400)
          response.body.toString should include(ScaMethodNotDefinedCode)
          storedChallengeCount(consentId) should equal(0)
        }
      }
    }
  }
}

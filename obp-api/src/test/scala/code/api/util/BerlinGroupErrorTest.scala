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

import code.api.util.BerlinGroupError.translateToBerlinGroupError
import code.api.util.ErrorMessages._
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/**
 * Every refusal a Berlin Group endpoint gives has to carry a code from the NextGenPSD2 list in its
 * tppMessages, not the bare HTTP status.
 */
class BerlinGroupErrorTest extends AnyFlatSpec with Matchers {

  "translateToBerlinGroupError" should "give a finished consent's new authorisation STATUS_INVALID" in {
    translateToBerlinGroupError("409", ConsentNotAwaitingAuthorisation) shouldBe "STATUS_INVALID"
  }

  it should "give an authorisation started past the open-authorisation cap STATUS_INVALID" in {
    translateToBerlinGroupError("409", TooManyOpenAuthorisations) shouldBe "STATUS_INVALID"
  }

  it should "give an authorisation id that does not belong to the addressed resource RESOURCE_UNKNOWN" in {
    translateToBerlinGroupError("404", InvalidChallengeChallengeId) shouldBe "RESOURCE_UNKNOWN"
    translateToBerlinGroupError("400", InvalidChallengeChallengeId) shouldBe "RESOURCE_UNKNOWN"
  }

  it should "give an Embedded approach step SERVICE_INVALID" in {
    translateToBerlinGroupError("400", EmbeddedScaStepNotSupported) shouldBe "SERVICE_INVALID"
  }

  it should "give a Date header outside the allowed skew TIMESTAMP_INVALID" in {
    translateToBerlinGroupError("400", DateHeaderOutsideAllowedSkew) shouldBe "TIMESTAMP_INVALID"
  }

  it should "not call a refused cancellation a FORMAT_ERROR" in {
    translateToBerlinGroupError("400", InvalidConnectorResponseForConfirmPaymentCancellation) shouldBe "SERVICE_INVALID"
  }

  it should "give a payment that cannot be cancelled CANCELLATION_INVALID" in {
    translateToBerlinGroupError("405", TransactionRequestCannotBeCancelled) shouldBe "CANCELLATION_INVALID"
  }
}

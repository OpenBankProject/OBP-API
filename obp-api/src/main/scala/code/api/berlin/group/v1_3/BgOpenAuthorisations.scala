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

import code.api.util.APIUtil
import code.bankconnectors.DoobieTransactionRequestQueries
import code.consent.DoobieConsentQueries
import code.signingbaskets.DoobieSigningBasketQueries
import code.transactionChallenge.MappedExpectedChallengeAnswer
import com.openbankproject.commons.model.ChallengeTrait
import com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus

/**
 * The cap on how many authorisations a consent, a payment or a signing basket may have open at once.
 *
 * Every authorisation started sends the PSU a code out of band, so the number open at a time is
 * capped. An authorisation stops counting once nobody can complete it any more: it was answered
 * (finalised or failed), SCA was exempted, its code expired, or its answer attempts are used up.
 * Otherwise a PSU who abandons enough of them locks the resource out for good.
 *
 * Counting and starting are one step only if no other request starts an authorisation on the same
 * resource in between, and a challenge started by another request is not visible until that request
 * commits. So the resource's row is locked before counting, and held until the request ends.
 */
object BgOpenAuthorisations {

  /** Most authorisations a consent, a payment or a signing basket may have open at once. */
  val MaxOpenPerResource = 10

  private val settledScaStatuses = Set(
    StrongCustomerAuthenticationStatus.finalised,
    StrongCustomerAuthenticationStatus.failed,
    StrongCustomerAuthenticationStatus.exempted
  )

  /**
   * When the challenge was raised, where the implementation records it. ChallengeTrait carries no
   * creation time, so a challenge from another connector is treated as never expiring here and
   * stops counting only once it is settled or its attempts are used up.
   */
  private def raisedAtMillis(challenge: ChallengeTrait): Option[Long] = challenge match {
    case mapped: MappedExpectedChallengeAnswer => Option(mapped.createdAt.get).map(_.getTime)
    case _ => None
  }

  def isOpen(challenge: ChallengeTrait, nowMillis: Long): Boolean = {
    val ttlMillis = APIUtil.transactionRequestChallengeTtl * 1000L
    !challenge.scaStatus.exists(settledScaStatuses.contains) &&
      challenge.attemptCounter < APIUtil.allowedAnswerTransactionRequestChallengeAttempts &&
      raisedAtMillis(challenge).forall(_ + ttlMillis > nowMillis)
  }

  /** Whether one more authorisation may be started next to these. */
  def roomForAnother(challenges: List[ChallengeTrait]): Boolean = {
    val now = System.currentTimeMillis()
    challenges.count(isOpen(_, now)) < MaxOpenPerResource
  }

  /** Locks the consent's row for the rest of the request; false only when the lock could not be taken. */
  def lockConsent(consentId: String): Boolean =
    DoobieConsentQueries.lockConsent(consentId).isDefined

  /** Locks the payment's row for the rest of the request; false only when the lock could not be taken. */
  def lockPayment(paymentId: String): Boolean =
    DoobieTransactionRequestQueries.lockTransactionRequest(paymentId).isDefined

  /** Locks the signing basket's row for the rest of the request; false only when the lock could not be taken. */
  def lockSigningBasket(basketId: String): Boolean =
    DoobieSigningBasketQueries.lockSigningBasket(basketId).isDefined

  val LockFailed = "Another request is using the same payment, consent or signing basket. Try the request again."
}

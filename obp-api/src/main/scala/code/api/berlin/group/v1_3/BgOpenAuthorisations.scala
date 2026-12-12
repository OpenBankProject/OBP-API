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

import code.api.util.{APIUtil, BlockingIoExecutionContext}
import code.bankconnectors.DoobieTransactionRequestQueries
import code.consent.DoobieConsentQueries
import code.signingbaskets.DoobieSigningBasketQueries
import code.transactionChallenge.MappedExpectedChallengeAnswer
import com.openbankproject.commons.model.ChallengeTrait
import com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus

import scala.concurrent.Future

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

  /**
   * How long a request waits for a row that another request has locked. The other request can hold it while it waits
   * for the bank, so this is well below the endpoint timeout: the caller is told to try again instead.
   */
  val MaxLockWaitSeconds = 10

  /**
   * Most requests of this instance that may wait for the lock of one resource at the same time.
   *
   * A waiting request keeps its database connection. With no limit, enough of them take every connection, and the
   * request that holds the lock cannot go on. A request over the limit is told at once to try again.
   */
  val MaxWaitingPerResource = 4

  /** The same limit over all resources: half of the connections stay free for the requests that hold a lock. */
  private lazy val waiters =
    new LockWaiters(MaxWaitingPerResource, APIUtil.vendor.HikariDatasource.maximumPoolSize / 2)

  /**
   * Waiting for a lock blocks its thread. It must not be a thread of the pool the request holding the lock needs to
   * go on, or enough waiters stop that request and none of them ever gets the lock.
   */
  private def waitForLocks(resourceIds: List[String])(lock: String => Boolean): Future[Boolean] =
    Future(resourceIds.forall(id => waiters.waitFor(id)(lock(id))))(BlockingIoExecutionContext.requestEc)

  /** Locks the consent's row for the rest of the request; false only when the lock could not be taken. */
  def lockConsent(consentId: String): Future[Boolean] =
    waitForLocks(List(consentId))(DoobieConsentQueries.lockConsent(_, MaxLockWaitSeconds).isDefined)

  /** Locks the payment's row for the rest of the request; false only when the lock could not be taken. */
  def lockPayment(paymentId: String): Future[Boolean] = lockPayments(List(paymentId))

  /** Locks these payments' rows one after another, always in the same order; false when one could not be locked. */
  def lockPayments(paymentIds: List[String]): Future[Boolean] =
    waitForLocks(paymentIds.sorted)(DoobieTransactionRequestQueries.lockTransactionRequest(_, Some(MaxLockWaitSeconds)).isDefined)

  /** Locks the signing basket's row for the rest of the request; false only when the lock could not be taken. */
  def lockSigningBasket(basketId: String): Future[Boolean] =
    waitForLocks(List(basketId))(DoobieSigningBasketQueries.lockSigningBasket(_, MaxLockWaitSeconds).isDefined)

  val LockFailed = "Another request is using the same payment, consent or signing basket. Try the request again."
}

/**
 * Limits how many requests of this instance wait for a lock at the same time, for one resource and in total.
 *
 * The first request for a resource is always let through: most often nobody holds the lock, and requests that wait for
 * other resources must not turn it away.
 */
private[v1_3] class LockWaiters(maxPerResource: Int, maxInTotal: Int) {

  private var waiting = Map.empty[String, Int]

  private def enter(resourceId: String): Boolean = synchronized {
    val sameResource = waiting.getOrElse(resourceId, 0)
    val allowed = sameResource == 0 || (sameResource < maxPerResource && waiting.values.sum < maxInTotal)
    if (allowed) waiting += resourceId -> (sameResource + 1)
    allowed
  }

  private def leave(resourceId: String): Unit = synchronized {
    waiting(resourceId) match {
      case 1 => waiting -= resourceId
      case several => waiting += resourceId -> (several - 1)
    }
  }

  /** Runs `lock`, which may wait, or answers false at once when too many requests wait already. */
  def waitFor(resourceId: String)(lock: => Boolean): Boolean =
    enter(resourceId) && (try lock finally leave(resourceId))
}

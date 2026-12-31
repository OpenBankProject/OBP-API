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

package code.scheduler

import java.util.Date

import code.api.util.{APIUtil, NotificationUtil}
import code.entitlementrequest.EntitlementRequest
import code.util.Helper.MdcLoggable

/**
 * Deletes Entitlement Requests that nobody granted within entitlement_requests.expire_after_days
 * (14 by default; 0 switches expiry off) and emails each User once about theirs.
 *
 * Several OBP-API instances may run this at once without a lock: only the instance whose delete
 * removed a request emails about it.
 */
object EntitlementRequestExpiryScheduler extends MdcLoggable {
  private val jobName = "EntitlementRequestExpiryScheduler"
  private val intervalInSeconds = 60L * 60L

  def expireAfterDays: Int = APIUtil.getPropsAsIntValue("entitlement_requests.expire_after_days", 14)

  /** Start the scheduler unless entitlement_requests.expire_after_days is 0 or less. */
  def startIfEnabled(): Unit =
    if (expireAfterDays > 0) {
      logger.info(s"$jobName: expiring entitlement requests after $expireAfterDays days, checking every $intervalInSeconds seconds")
      SchedulerUtil.startTask(interval = intervalInSeconds, task = () => runOnce(new Date()), initialDelay = intervalInSeconds)
    } else {
      logger.info(s"$jobName not started: entitlement_requests.expire_after_days is $expireAfterDays")
    }

  /** Expire the requests older than expireAfterDays at now. Returns how many this call deleted. */
  def runOnce(now: Date): Int = {
    val days = expireAfterDays
    val cutoff = new Date(now.getTime - days * 24L * 60L * 60L * 1000L)
    val deleted = EntitlementRequest.entitlementRequest.vend.getEntitlementRequestsCreatedBefore(cutoff)
      .filter(entitlementRequest => EntitlementRequest.entitlementRequest.vend.deleteEntitlementRequest(entitlementRequest.entitlementRequestId))
    deleted.groupBy(_.user.map(_.userId).getOrElse("")).foreach {
      case ("", _) => ()
      case (userId, entitlementRequests) =>
        NotificationUtil.sendEmailRegardingEntitlementRequestsNotGranted(userId, entitlementRequests,
          s"Requests are closed when they are not granted within $days days.")
    }
    if (deleted.nonEmpty) logger.info(s"$jobName: deleted ${deleted.size} entitlement requests older than $days days")
    deleted.size
  }
}

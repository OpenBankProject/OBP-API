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

package code.signingbaskets

import code.api.util.DoobieUtil
import doobie.implicits._
import net.liftweb.common.Box
import net.liftweb.util.Helpers.tryo

object DoobieSigningBasketQueries extends code.util.Helper.MdcLoggable {

  /**
   * Locks a signing basket's row until the request-scoped transaction ends. Requests that each want to
   * start an authorisation on the same basket take this lock first, so they count the open
   * authorisations one after another instead of all seeing room for one more.
   *
   * Full(true) = row locked; Full(false) = no such basket (the caller's own lookup reports that);
   * Failure = the lock could not be taken within `maxWaitSeconds`.
   */
  def lockSigningBasket(basketId: String, maxWaitSeconds: Int): Box[Boolean] = {
    if (!DoobieUtil.hasRequestScopeConnection) {
      logger.warn(s"lockSigningBasket($basketId) called without a request-scoped connection: " +
        "the FOR UPDATE lock is released immediately and provides NO mutual exclusion.")
    }
    tryo {
      DoobieUtil.runUpdate(DoobieUtil.lockWithin[String](
        fr"SELECT basketid FROM signingbasket" ++ DoobieUtil.lockHint ++
          fr"WHERE basketid = $basketId" ++ DoobieUtil.forUpdate, maxWaitSeconds)
      ).isDefined
    }
  }
}

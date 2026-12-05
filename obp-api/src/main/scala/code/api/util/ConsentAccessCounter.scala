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

import net.liftweb.common.{Box, Full}

import scala.annotation.tailrec

/**
 * Spends one access of a consent's daily allowance (Berlin Group frequencyPerDay).
 *
 * The counter is written with a compare-and-set, so a request that read it before another request
 * spent an access re-reads and tries again. Running out of attempts, or failing to write or re-read
 * the counter, is a different outcome from the allowance being used up: the first is the server's
 * problem and worth retrying, the second is the TPP's and is not.
 */
object ConsentAccessCounter {

  sealed trait Outcome
  /** One access was recorded; the request may go ahead. */
  case object Spent extends Outcome
  /** The consent has no access left today. */
  case object AllowanceUsedUp extends Outcome
  /** The access could not be recorded: the counter kept changing underneath, or could not be written or re-read. */
  case object NotRecorded extends Outcome

  val MaxAttempts = 6

  /**
   * @param observed   the consent as read at the start of the request
   * @param allowance  whether the consent may be used once more, and the counter value to build on
   * @param counterOf  the counter value held in a consent as read
   * @param casCounter write `newValue` only if the stored counter still equals `expected`
   * @param reload     read the consent again
   */
  def spend[C](observed: C,
               allowance: C => (Boolean, Int),
               counterOf: C => Int,
               casCounter: (Int, Int) => Box[Boolean],
               reload: () => Box[C]): Outcome = {
    @tailrec
    def attempt(current: C, attemptsLeft: Int): Outcome = {
      val (allowed, counterState) = allowance(current)
      if (!allowed) AllowanceUsedUp
      else casCounter(counterOf(current), counterState + 1) match {
        case Full(true) => Spent
        case _ if attemptsLeft > 1 =>
          reload() match {
            case Full(fresh) => attempt(fresh, attemptsLeft - 1)
            case _ => NotRecorded
          }
        case _ => NotRecorded
      }
    }
    attempt(observed, MaxAttempts)
  }
}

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

import net.liftweb.common.{Box, Empty, Failure, Full}
import org.scalatest.Tag
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

/**
 * Spending a consent access tells "the allowance is used up" apart from "the access could not be
 * recorded". Only the first is the TPP's limit; the second is the server failing to write the counter.
 */
class ConsentAccessCounterTest extends AnyFeatureSpec with Matchers {

  object ConsentAccessCounterTag extends Tag("ConsentAccessCounter")

  private val limit = 4

  /** A consent stands for its counter here; the allowance is `limit` accesses. */
  private def allowance(counter: Int): (Boolean, Int) = (counter < limit, counter)

  private def spend(start: Int, cas: (Int, Int) => Box[Boolean], reload: () => Box[Int]) =
    ConsentAccessCounter.spend[Int](start, allowance, identity, cas, reload)

  feature("spending one access of a consent's daily allowance") {

    scenario("an access with room in the allowance is spent", ConsentAccessCounterTag) {
      var stored = 1
      val outcome = spend(stored, (expected, next) => { if (stored == expected) { stored = next; Full(true) } else Full(false) }, () => Full(stored))
      outcome shouldBe ConsentAccessCounter.Spent
      stored shouldBe 2
    }

    scenario("an access with the allowance used up is refused as such", ConsentAccessCounterTag) {
      spend(limit, (_, _) => Full(true), () => Full(limit)) shouldBe ConsentAccessCounter.AllowanceUsedUp
    }

    scenario("a counter that moved underneath is re-read and the access spent on the fresh value", ConsentAccessCounterTag) {
      var stored = 2
      val outcome = spend(1, (expected, next) => { if (stored == expected) { stored = next; Full(true) } else Full(false) }, () => Full(stored))
      outcome shouldBe ConsentAccessCounter.Spent
      stored shouldBe 3
    }

    scenario("another request using up the allowance in between is reported as the allowance being used up", ConsentAccessCounterTag) {
      spend(limit - 1, (_, _) => Full(false), () => Full(limit)) shouldBe ConsentAccessCounter.AllowanceUsedUp
    }

    scenario("a counter that keeps moving until the attempts run out is reported as not recorded, not as the allowance used up", ConsentAccessCounterTag) {
      var calls = 0
      val outcome = spend(0, (_, _) => { calls += 1; Full(false) }, () => Full(0))
      outcome shouldBe ConsentAccessCounter.NotRecorded
      calls shouldBe ConsentAccessCounter.MaxAttempts
    }

    scenario("a counter that cannot be written is reported as not recorded", ConsentAccessCounterTag) {
      spend(0, (_, _) => Failure("database unavailable"), () => Empty) shouldBe ConsentAccessCounter.NotRecorded
    }

    scenario("a consent that cannot be re-read is reported as not recorded", ConsentAccessCounterTag) {
      spend(0, (_, _) => Full(false), () => Empty) shouldBe ConsentAccessCounter.NotRecorded
    }
  }
}

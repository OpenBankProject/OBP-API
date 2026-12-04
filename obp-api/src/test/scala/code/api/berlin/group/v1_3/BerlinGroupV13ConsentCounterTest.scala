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

import code.consent.Consents
import org.scalatest.Tag

import java.util.concurrent.{CountDownLatch, Executors}
import java.util.concurrent.atomic.AtomicInteger

/**
 * The daily access counter of a Berlin Group consent is spent with a compare-and-set, so requests that
 * race each other cannot both be granted the same access.
 */
class BerlinGroupV13ConsentCounterTest extends BerlinGroupConsentFixtures {

  object BerlinGroupV13ConsentCounter extends Tag("BerlinGroupV13ConsentCounter")

  private def counterOf(consentId: String): Int =
    Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("consent must exist").usesSoFarTodayCounter

  feature("spending the daily access counter") {

    scenario("a write only succeeds from the value that was read", BerlinGroupV13ConsentCounter) {
      val consentId = createUnclaimedBerlinGroupConsent().consentId
      val provider = Consents.consentProvider.vend
      val start = counterOf(consentId)

      provider.compareAndSetBerlinGroupUsesSoFarToday(consentId, start, start + 1).openOrThrowException("update") should equal(true)
      provider.compareAndSetBerlinGroupUsesSoFarToday(consentId, start, start + 1).openOrThrowException("update") should equal(false)
      provider.compareAndSetBerlinGroupUsesSoFarToday(consentId, start + 1, start + 2).openOrThrowException("update") should equal(true)

      counterOf(consentId) should equal(start + 2)
    }

    scenario("of many requests that read the same value only one wins", BerlinGroupV13ConsentCounter) {
      val consentId = createUnclaimedBerlinGroupConsent().consentId
      val provider = Consents.consentProvider.vend
      val start = counterOf(consentId)
      val racers = 12
      val pool = Executors.newFixedThreadPool(racers)
      val gate = new CountDownLatch(1)
      val winners = new AtomicInteger(0)
      val done = new CountDownLatch(racers)
      (1 to racers).foreach { _ =>
        pool.execute(() => {
          gate.await()
          if (provider.compareAndSetBerlinGroupUsesSoFarToday(consentId, start, start + 1).openOr(false)) winners.incrementAndGet()
          done.countDown()
        })
      }
      gate.countDown()
      done.await()
      pool.shutdown()

      winners.get should equal(1)
      counterOf(consentId) should equal(start + 1)
    }
  }
}

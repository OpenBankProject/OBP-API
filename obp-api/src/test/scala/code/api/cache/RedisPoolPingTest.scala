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
package code.api.cache

import code.setup.RedisTestTarget
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/**
 * Every Redis command OBP-API sends leases a connection from the pool. The pool checks a connection
 * with a PING when it is leased; a second PING when it is given back would only add a round trip.
 */
class RedisPoolPingTest extends AnyFlatSpec with Matchers {

  /** The number of PING commands Redis has served, read on a connection of its own. */
  private def pingsServed(): Long = {
    val jedis = Redis.newSubscriberConnection()
    try {
      val calls = """cmdstat_ping:calls=(\d+)""".r
      calls.findFirstMatchIn(jedis.info("commandstats")).map(_.group(1).toLong).getOrElse(0L)
    } finally jedis.close()
  }

  "A pooled Redis connection" should "be checked with one PING per lease, not a second one when it is given back" in {
    RedisTestTarget.requireReachable(Redis.isRedisReady, "the Redis pool check")
    val leases = 40
    val key = s"redis-pool-ping-test-${java.util.UUID.randomUUID()}"
    def pingsForAllLeases(): Long = {
      val before = pingsServed()
      (1 to leases).foreach { _ =>
        val jedis = Redis.jedisPool.getResource
        try jedis.get(key) finally jedis.close()
      }
      pingsServed() - before
    }
    // Redis counts the PINGs of all its clients, so others can only add to a round: the lowest round is the closest.
    val pings = (1 to 5).map(_ => pingsForAllLeases()).min
    withClue(s"$leases leases led to $pings PINGs: ") {
      pings should be >= leases.toLong
      pings should be < (leases * 3 / 2).toLong
    }
  }
}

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

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/**
 * Guards the cache self-healing contract of Redis.deserialize.
 *
 * The Kryo codec used for Redis-backed memoization must REPORT A FAILURE when the cached bytes
 * cannot be decoded (corrupt entry, class-shape change across a redeploy, Kryo registration
 * drift), and Redis.memoizeSyncWithRedis / memoizeWithRedis must turn that into a MISS:
 * recompute from the source block, repopulate the key, self-heal on the next call.
 *
 * The codec reports the failure as a Left from decode, and readCached logs it and answers None.
 *
 * The old behaviour returned the sentinel "NONE".asInstanceOf[T] instead, which
 * the cache treated as a valid HIT — every caller expecting the real type got a
 * ClassCastException for the whole TTL. These tests fail if that sentinel ever
 * comes back.
 */
class RedisDeserializeMissTest extends AnyFlatSpec with Matchers {

  private def codec[T](implicit m: Manifest[T]) = Redis.anyToByte[T]

  "Redis codec decode" should "report a failure on undecodable bytes instead of returning a sentinel value" in {
    val garbage: Array[Byte] = Array[Byte](0x7f, 0x00, 0x33, -1, 42, 9, 88, 0x11)
    codec[List[String]].decode(garbage).isLeft shouldBe true
  }

  it should "never yield the legacy \"NONE\" sentinel for corrupt bytes" in {
    val garbage: Array[Byte] = Array[Byte](-128, -1, -2, -3, 0, 1, 2, 3)
    val outcome = codec[String].decode(garbage)
    outcome.isLeft shouldBe true
    // Named explicitly, and asserted on the Either rather than through a projection: after the
    // line above, `outcome.right.toOption` is None whatever decode did, so that form held for
    // every possible implementation - including the sentinel this suite exists to rule out.
    outcome should not be Right("NONE")
  }

  it should "round-trip a value encoded by the same codec" in {
    val value = List("mapped", "rest_vMar2019", "rabbitmq_vOct2024")
    val bytes = codec[List[String]].encode(value)
    codec[List[String]].decode(bytes) shouldBe Right(value)
  }
}

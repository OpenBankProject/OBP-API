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

import scala.concurrent.duration._
import scala.concurrent.{Await, Future}

/**
 * The keys InMemory and Redis store memoized values under, and how Redis memoization behaves.
 *
 * The keys keep the shape scalacache's memoize macro derived before OBP did its own memoization,
 * so entries written before the change stay addressable and every invalidation pattern still
 * matches. CacheKeyFormatTest pins the in-memory synchronous key through a real call; this pins
 * the other three, which differ from it only in their parameter lists.
 */
class MemoizeKeyAndTtlTest extends AnyFlatSpec with Matchers {

  // Named by the code under test, because it differs between a Scala 2.13 and a Scala 3 build.
  // CacheSerializationNamespaceTest checks how it is derived.
  private val namespace = Redis.serializationNamespace

  "CacheKey" should "render the shape the CacheKeyFromArguments macro produced" in {
    // Keys already in Redis and the invalidation patterns depend on this exact string.
    CacheKey("code.api.util.NewStyle.function", "getMethodRoutings", Some("m"), None, Some("b.*")) shouldBe
      "(code.api.util.NewStyle.function,getMethodRoutings,Some(m)_None_Some(b.*))"
    CacheKey("code.metrics.MappedMetrics", "getAllAggregateMetricsBox", List(1, 2), true) shouldBe
      "(code.metrics.MappedMetrics,getAllAggregateMetricsBox,List(1, 2)_true)"
    CacheKey("code.model.dataAccess.ResourceUser", "getDistinctProviders") shouldBe
      "(code.model.dataAccess.ResourceUser,getDistinctProviders,)"
  }

  "the in-memory asynchronous key" should "keep the shape scalacache derived" in {
    InMemory.asyncKey(Some("k")) shouldBe "code.api.cache.InMemory.memoizeWithInMemory(Some(k))()()()"
  }

  "the Redis keys" should "keep the shape scalacache derived, under the serialization namespace" in {
    Redis.syncKey(Some("k")) shouldBe s"$namespace:code.api.cache.Redis.memoizeSyncWithRedis(Some(k))()()()"
    Redis.asyncKey(Some("k")) shouldBe s"$namespace:code.api.cache.Redis.memoizeWithRedis(Some(k))()()()"
  }

  "In-memory memoization" should "keep nothing when the TTL is negative" in {
    // scalacache's Guava cache stored such an entry already expired, so every call computed again.
    val marker = s"MemoizeKeyAndTtlTest-${java.util.UUID.randomUUID()}"
    var computed = 0
    def call(): String = InMemory.memoizeSyncWithInMemory(Some(marker))(-1.seconds) { computed += 1; marker }
    call() shouldBe marker
    call() shouldBe marker
    computed shouldBe 2
    InMemory.underlyingGuavaCache.getIfPresent(InMemory.syncKey(Some(marker))) shouldBe null
  }

  it should "keep nothing when the TTL is minus infinity" in {
    val marker = s"MemoizeKeyAndTtlTest-${java.util.UUID.randomUUID()}"
    var computed = 0
    def call(): String = InMemory.memoizeSyncWithInMemory(Some(marker))(Duration.MinusInf) { computed += 1; marker }
    call() shouldBe marker
    call() shouldBe marker
    computed shouldBe 2
  }

  "Redis memoization" should "compute once, then serve the stored value until it expires" in {
    RedisTestTarget.requireReachable(Redis.isRedisReady, "the Redis memoization check")
    val marker = s"MemoizeKeyAndTtlTest-${java.util.UUID.randomUUID()}"
    var computed = 0
    def call(): List[String] = Redis.memoizeSyncWithRedis(Some(marker))(30.seconds) { computed += 1; List(marker) }
    try {
      call() shouldBe List(marker)
      call() shouldBe List(marker)
      computed shouldBe 1

      val jedis = Redis.jedisPool.getResource
      try {
        val ttl = jedis.ttl(Redis.syncKey(Some(marker)))
        ttl.longValue should (be > 0L and be <= 30L)
      } finally jedis.close()
    } finally Redis.deleteKeysByPattern(s"*$marker*")
  }

  it should "not store a failed Future, so the next call computes again" in {
    RedisTestTarget.requireReachable(Redis.isRedisReady, "the Redis memoization check")
    import com.openbankproject.commons.ExecutionContext.Implicits.global
    val marker = s"MemoizeKeyAndTtlTest-${java.util.UUID.randomUUID()}"
    var computed = 0
    def call(fail: Boolean): Future[String] = Redis.memoizeWithRedis(Some(marker))(30.seconds) {
      computed += 1
      if (fail) Future.failed(new RuntimeException("boom")) else Future.successful(marker)
    }
    try {
      an[RuntimeException] should be thrownBy Await.result(call(fail = true), 10.seconds)
      Await.result(call(fail = false), 10.seconds) shouldBe marker
      Await.result(call(fail = false), 10.seconds) shouldBe marker
      computed shouldBe 2
    } finally Redis.deleteKeysByPattern(s"*$marker*")
  }
}

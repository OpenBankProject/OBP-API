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

import code.util.Helper.MdcLoggable
import com.google.common.cache.{CacheBuilder, Cache => GuavaUnderlying}

import scala.concurrent.Future
import scala.concurrent.duration.Duration
import scala.language.postfixOps
import scala.util.control.NonFatal
import com.openbankproject.commons.ExecutionContext.Implicits.global

object InMemory extends MdcLoggable {

  /** A cached value and the time (epoch milliseconds) after which it is no longer served. */
  final case class Entry(value: Any, expiresAtMillis: Option[Long]) {
    def isExpired: Boolean = expiresAtMillis.exists(_ <= System.currentTimeMillis())
  }

  // One Guava store serves every value type. A key always holds the type its own call site wrote,
  // so the cast on the way out is safe.
  val underlyingGuavaCache: GuavaUnderlying[String, Entry] = code.telemetry.Telemetry.monitorCache(
    CacheBuilder.newBuilder().maximumSize(100000L).recordStats().build[String, Entry](), "in_memory")

  /**
   * The key a value is stored under. It keeps the shape the scalacache memoize macro used to
   * derive, the wrapper method's full name followed by its parameter lists, so the invalidation
   * patterns (CacheKeyFormatTest) keep matching.
   */
  private[cache] def syncKey(cacheKey: Option[String]): String =
    s"code.api.cache.InMemory.memoizeSyncWithInMemory($cacheKey)()()"
  private[cache] def asyncKey(cacheKey: Option[String]): String =
    s"code.api.cache.InMemory.memoizeWithInMemory($cacheKey)()()()"

  private def read[A](key: String): Option[A] =
    try {
      Option(underlyingGuavaCache.getIfPresent(key)).filterNot(_.isExpired).map(_.value.asInstanceOf[A])
    } catch {
      case NonFatal(e) =>
        logger.warn(s"Failed to read from the in-memory cache. Key = $key", e)
        None
    }

  // A negative TTL, minus infinity included, means the value has already expired, so it is not
  // stored: every call computes it again, as it did with scalacache. A zero TTL never gets here
  // (Caching does not memoize it), and an infinite one keeps the value until Guava evicts it.
  private def write(key: String, value: Any, ttl: Duration): Unit =
    if (ttl < Duration.Zero) ()
    else try {
      val expiresAt = if (ttl.isFinite && ttl > Duration.Zero) Some(System.currentTimeMillis() + ttl.toMillis) else None
      underlyingGuavaCache.put(key, Entry(value, expiresAt))
    } catch {
      case NonFatal(e) => logger.warn(s"Failed to write to the in-memory cache. Key = $key", e)
    }

  def memoizeSyncWithInMemory[A](cacheKey: Option[String])(ttl: Duration)(f: => A): A = {
    logger.trace(s"InMemory.memoizeSyncWithInMemory.underlyingGuavaCache size ${underlyingGuavaCache.size()}, current cache key is $cacheKey")
    val key = syncKey(cacheKey)
    read[A](key) match {
      case Some(cached) => cached
      case None =>
        val value = f
        write(key, value, ttl)
        value
    }
  }

  def memoizeWithInMemory[A](cacheKey: Option[String])(ttl: Duration)(f: => Future[A])(implicit m: Manifest[A]): Future[A] = {
    logger.trace(s"InMemory.memoizeWithInMemory.underlyingGuavaCache size ${underlyingGuavaCache.size()}, current cache key is $cacheKey")
    val key = asyncKey(cacheKey)
    read[A](key) match {
      case Some(cached) => Future.successful(cached)
      case None => f.map { value => write(key, value, ttl); value }
    }
  }

  /**
   * Count keys matching a pattern in the in-memory cache
   * @param pattern Pattern to match (supports * wildcard)
   * @return Number of matching keys
   */
  def countKeys(pattern: String): Int = {
    try {
      val regex = pattern.replace("*", ".*").r
      val allKeys = underlyingGuavaCache.asMap().keySet()
      import scala.jdk.CollectionConverters._
      allKeys.asScala.count(key => regex.pattern.matcher(key).matches())
    } catch {
      case e: Throwable =>
        logger.error(s"Error counting in-memory cache keys for pattern $pattern: ${e.getMessage}")
        0
    }
  }
}

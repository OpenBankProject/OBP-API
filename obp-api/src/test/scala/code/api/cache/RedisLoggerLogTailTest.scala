package code.api.cache

import java.util.UUID

import org.scalatest.{FlatSpec, Matchers}

import code.setup.RedisTestTarget

/**
 * Reads the aggregate log queue (GET /system/log-cache/all) against a real Redis;
 * cancelled when no Redis is reachable.
 */
class RedisLoggerLogTailTest extends FlatSpec with Matchers {

  "RedisLogger.getLogTail(ALL)" should "return an entry whose message runs over several lines" in {
    RedisTestTarget.requireReachable(Redis.isRedisReady, "the log cache checks")
    val marker = s"tail-${UUID.randomUUID().toString}"
    val message = s"[ts] [thread] [class] $marker\njava.lang.RuntimeException: boom"
    val raw = s"[ERROR] $message"
    val queue = RedisLogger.configs(RedisLogger.LogLevel.ALL).queueName
    val jedis = Redis.jedisPool.getResource
    try {
      jedis.lpush(queue, raw)
      val entries = RedisLogger.getLogTail(RedisLogger.LogLevel.ALL).entries
      entries should contain(RedisLogger.LogTailEntry("ERROR", message))
    } finally {
      jedis.lrem(queue, 0, raw)
      jedis.close()
    }
  }
}

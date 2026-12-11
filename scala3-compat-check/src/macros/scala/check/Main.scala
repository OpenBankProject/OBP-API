package check

import com.tesobe.CacheKeyFromArguments

object Main {
  // The way OBP-API used the macro until December 2026: a placeholder `cacheKey` var that the
  // macro overwrites, at compile time, with a key built from the enclosing method's arguments.
  def lookup(bankId: String, limit: Int): String = {
    var cacheKey = (java.util.UUID.randomUUID().toString, "", "")
    CacheKeyFromArguments.buildCacheKey {
      s"key=$cacheKey"
    }
  }

  def main(args: Array[String]): Unit = {
    val a = lookup("bank-1", 10)
    val b = lookup("bank-2", 10)
    if (a != b && a.contains("bank-1")) println(s"MACROS OK: $a")
    else sys.error(s"MACROS FAILED: $a / $b")
  }
}

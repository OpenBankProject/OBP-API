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

import java.util.Base64
import scala.io.Source

/**
 * Entries written by the old encoder must never reach the new one.
 *
 * The Redis cache used to encode values with chill (Kryo 4). The Scala 3 build encodes them with
 * scala-kryo-serialization (Kryo 5), and Kryo 5 does not reliably reject Kryo 4 bytes: it reads
 * some of them as a DIFFERENT value and reports success. Measured on the two fixtures below,
 * written by chill 0.9.3 on the 2.12 classpath:
 *
 *   double 3.25          reads back as 1.2964E-320
 *   List(a, b, c)        reads back as List(a, b)
 *   an empty ArrayList   reads back as null
 *   Map(k1 -> v1)        reads back as an empty map
 *
 * A wrong value served from a cache is worse than a miss, because nothing fails and nothing is
 * logged. So the protection is not the decoder but the key: `Redis.serializationNamespace` names
 * the encoder on the Scala 3 build (`-kryo5`), and no key this build composes can equal a key
 * written under a namespace chill used. This file asserts that, and keeps the fixtures to show
 * why it matters.
 *
 *   kryo_golden_chill_0_9_3.txt          ten Java values      name<TAB>base64
 *   kryo_scala_golden_chill_0_9_3.tsv    eleven Scala values  name<TAB>base64<TAB>runtime class
 *
 * The second fixture records the runtime class each value was written as. A round trip must keep
 * that class, not just an equal value: under `==` an empty `List` equals an empty `Queue`, while a
 * call site whose signature says `List` fails with a ClassCastException on the Queue. That
 * happened once, between chill 0.9.3 and 0.9.5.
 */
class KryoGoldenCompatTest extends AnyFlatSpec with Matchers {

  private val JAVA_FIXTURE  = "/kryo_golden_chill_0_9_3.txt"
  private val SCALA_FIXTURE = "/kryo_scala_golden_chill_0_9_3.tsv"

  private def readFixture(path: String): List[Array[String]] = {
    val stream = getClass.getResourceAsStream(path)
    stream should not be null
    val src = Source.fromInputStream(stream, "UTF-8")
    try src.getLines()
          .filterNot(l => l.trim.isEmpty || l.startsWith("#"))
          .map(_.split("\t"))
          .toList
    finally src.close()
  }

  /** name -> the bytes chill 0.9.3 produced for it. */
  private lazy val javaGolden: List[(String, Array[Byte])] =
    readFixture(JAVA_FIXTURE).map(f => f(0) -> Base64.getDecoder.decode(f(1)))

  /** name -> the runtime class the value had when chill wrote it. */
  private lazy val scalaWrittenAs: Map[String, String] =
    readFixture(SCALA_FIXTURE).map(f => f(0) -> f(2)).toMap

  /** The values the Java bytes are supposed to mean. Written out here, not derived. */
  private val expectedJava: Map[String, Any] = Map(
    "string"       -> "a-cached-string",
    "int"          -> 42,
    "long"         -> 1234567890123L,
    "boolean"      -> true,
    "double"       -> 3.25d,
    "jlist-string" -> java.util.Arrays.asList("a", "b", "c"),
    "jlist-empty"  -> new java.util.ArrayList[String](),
    "jmap"         -> { val m = new java.util.LinkedHashMap[String, String](); m.put("k1", "v1"); m },
    "nested"       -> java.util.Arrays.asList(
                        java.util.Arrays.asList("x"),
                        java.util.Arrays.asList("y", "z")),
    "byte-array"   -> Array[Byte](1, 2, 3, 4)
  )

  /** The Scala values the second fixture holds, by the same names. */
  private val expectedScala: Map[String, Any] = Map(
    "scala-list-string" -> List("a", "b", "c"),
    "scala-list-empty"  -> List.empty[String],
    "scala-list-int"    -> List(1, 2, 3),
    "scala-vector"      -> Vector(1, 2, 3),
    "scala-map"         -> Map("k1" -> "v1", "k2" -> "v2"),
    "scala-set"         -> Set("a", "b"),
    "scala-seq"         -> Seq("a", "b"),
    "scala-option-some" -> Some("x"),
    "scala-option-none" -> None,
    "scala-tuple"       -> ("a", 1),
    "scala-nested-list" -> List(List("x"), List("y", "z"))
  )

  private def sameValue(a: Any, b: Any): Boolean = (a, b) match {
    case (x: Array[_], y: Array[_]) => x.sameElements(y)
    case (x, y)                     => x == y
  }

  private def className(v: Any): String = if (v == null) "null" else v.getClass.getName

  "both fixtures" should "be present and non-trivial" in {
    withClue("kryo_golden_chill_0_9_3.txt is missing or empty. It cannot be regenerated; recover " +
             "it from git. ") {
      javaGolden.size should be >= 8
    }
    withClue("kryo_scala_golden_chill_0_9_3.tsv is missing or empty. ") {
      scalaWrittenAs.size should be >= 8
    }
    scalaWrittenAs.keySet shouldBe expectedScala.keySet
  }

  "a key this build composes" should "never equal a key chill wrote" in {
    val manual = Redis.serializationNamespace.stripPrefix("obpser").takeWhile(_ != '-')
    // Every namespace an instance that encoded with chill could have used: develop on 2.12 and
    // 2.13, and the Scala 3 builds of this branch before the encoder changed.
    val chillNamespaces = Seq("2.12", "2.13", "3-lib2.13").map(b => s"obpser$manual-scala$b")
    val callerKey = "code.api.cache.Redis.memoizeSyncWithRedis(Some(probe))"
    val current = Redis.composeMemoKey(Redis.serializationNamespace, callerKey)

    if (Redis.isScala3Runtime) {
      Redis.serializationNamespace should endWith("-kryo5")
      chillNamespaces.foreach { ns =>
        withClue(s"namespace <${Redis.serializationNamespace}> reaches entries chill wrote under <$ns> ") {
          Redis.composeMemoKey(ns, callerKey) should not equal current
        }
      }
    }
  }

  "the current encoder" should "keep every Scala value and its runtime class through a round trip" in {
    val broken = expectedScala.toList.sortBy(_._1).flatMap { case (name, value) =>
      val writtenAs = scalaWrittenAs(name)
      Redis.decode[Any](Redis.encode(value)) match {
        case None =>
          Some(s"$name: did not decode")
        case Some(v) if !sameValue(v, value) =>
          Some(s"$name: <$value> came back as <$v>")
        case Some(v) if !(try Class.forName(writtenAs).isInstance(v) catch { case _: Throwable => false }) =>
          Some(s"$name: written as <$writtenAs>, came back as <${className(v)}>")
        case _ => None
      }
    }
    withClue(s"a round trip through Redis.encode / decode changed these values:\n${broken.mkString("\n")}\n") {
      broken shouldBe empty
    }
  }

  it should "keep every Java value through a round trip" in {
    val broken = expectedJava.toList.sortBy(_._1).flatMap { case (name, value) =>
      Redis.decode[Any](Redis.encode(value)) match {
        case Some(v) if sameValue(v, value) => None
        case other => Some(s"$name: <$value> came back as <${other.map(String.valueOf).getOrElse("nothing")}>")
      }
    }
    withClue(s"${broken.mkString("\n")}\n") {
      broken shouldBe empty
    }
  }

  "bytes chill wrote" should "be reported when the current decoder misreads them" in {
    // Informational: this is why the key carries the encoder. Old entries are unreachable, so
    // what the decoder does with them is a fact about two libraries, not a defect here.
    val (ok, rest) = javaGolden.partition { case (name, bytes) =>
      Redis.decode[Any](bytes).exists(sameValue(_, expectedJava(name)))
    }
    val misread = rest.flatMap { case (name, bytes) =>
      Redis.decode[Any](bytes).map(v => s"$name -> <$v> (${className(v)})")
    }
    info(s"${ok.size}/${javaGolden.size} values chill wrote decode correctly; " +
         s"${misread.size} decode into a different value")
    misread.foreach(m => info(s"misread: $m"))
    succeed
  }
}

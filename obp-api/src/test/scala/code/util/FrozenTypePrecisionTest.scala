package code.util

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths}

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/**
 * The frozen type contract must record what a field is, not what erasure left of it.
 *
 * FrozenClassTest exists to fail when a STABLE API's shape changes. A class file cannot hold a
 * value type as a type argument: `Option[Long]` is emitted as `scala.Option<java.lang.Object>`. A
 * reader that goes by the class file records the field as `Option[Object]`, and a contract that says
 * `Option[Object]` cannot fail when `Option[Long]` becomes `Option[Int]`, which is exactly the change
 * it is there to catch. That happened once, to seventeen fields, when the classes were first
 * compiled by Scala 3 and read by scala-reflect.
 *
 * FrozenClassUtil now reads the field types from TASTy, which keeps the type argument. This fails if
 * any field in the fixture is recorded in the erased form.
 */
class FrozenTypePrecisionTest extends AnyFlatSpec with Matchers {

  "the frozen type fixture" should "record no field at an erased Object type" in {
    val textPath = Paths.get(FrozenMetaDataText.textPathOf(FrozenClassUtil.persistFilePath))
    assume(Files.exists(textPath), s"fixture not rendered yet: $textPath")

    val erased = new String(Files.readAllBytes(textPath), StandardCharsets.UTF_8)
      .linesIterator
      .filter(_.startsWith("field\t"))
      // `Object` anywhere in the recorded type, not only as `Option[Object]`: a value type erases
      // the same way inside any generic, so `List[Long]` is read off a Scala 3 class file as
      // `List[Object]` and would slip past a filter that only names the Option shape. There is no
      // such field today - which is exactly when a guard is cheap to widen.
      .filter(l => {
        val recorded = l.substring(l.lastIndexOf('\t') + 1)
        recorded == "Object" || recorded.contains("[Object]") || recorded.contains("[Object,") ||
          recorded.contains(", Object]")
      })
      .toList

    withClue(
      s"${erased.size} field(s) are recorded at their erased type, so a change to what they " +
      "actually hold cannot fail FrozenClassTest. Each is an Option of a value type whose example " +
      "value FrozenClassUtil refines from - an offender here means that example is missing, or the " +
      s"refinement is gone:\n${erased.mkString("\n")}\n") {
      erased shouldBe empty
    }
  }
}

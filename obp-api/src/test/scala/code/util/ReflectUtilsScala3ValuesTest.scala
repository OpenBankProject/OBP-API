package code.util

import com.openbankproject.commons.util.JavaReflectUtils
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/**
 * `JavaReflectUtils.fieldValues` has to see the members of a Scala-3-compiled object.
 *
 * It is the collector behind the `allFields` of SwaggerDefinitionsJSON, and the Swagger
 * definitions are built from what it finds. When it found nothing, each `allFields` was an empty
 * list, silently, because nothing asserted on their size.
 */
object ReflectUtilsScala3ValuesSample {
  lazy val lazyOne: String = "one"
  lazy val lazyTwo: Int = 2
  val plainThree: String = "three"
  var mutableFour: Int = 4
  lazy val excluded: String = "skip me"
  def notAField: String = "method, not a value"
}

class ReflectUtilsScala3ValuesTest extends AnyFlatSpec with Matchers {

  private val sample = ReflectUtilsScala3ValuesSample

  "fieldValues on a Scala 3 object" should "return its vals, lazy vals and vars" in {
    val values = JavaReflectUtils.fieldValues(sample, except = Set("excluded")).values

    withClue("fieldValues returned nothing at all - the Scala 3 members were not recognised: ") {
      values should not be empty
    }
    values should contain allOf ("one", 2, "three", 4)
  }

  it should "honour the excludes list" in {
    val values = JavaReflectUtils.fieldValues(sample, except = Set("excluded")).values
    values should not contain "skip me"
  }

  it should "not report a plain zero-arg def as a value" in {
    val values = JavaReflectUtils.fieldValues(sample, except = Set("excluded")).values
    withClue("a method with no backing field must not be collected as a field: ") {
      values should not contain "method, not a value"
    }
  }
}

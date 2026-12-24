package code.bankconnectors

import java.lang.management.ManagementFactory
import javax.management.ObjectName

import code.api.util.OptionalFieldSerializer
import com.openbankproject.commons.dto.InBoundGetBanks
import org.json4s.{DefaultFormats, Formats, JArray, JString}
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

/**
 * A successful `<:<` against a type with wildcards, e.g. `tp <:< typeOf[Box[_]]`, records its
 * type variables in the undo log of the runtime universe, and nothing ever clears that log. Code
 * that runs on every request must not leave anything there.
 */
class ReflectionTypeCheckLeakTest extends AnyFeatureSpec with Matchers {

  private val Repetitions = 1000

  /** Live undo log entries in this JVM. The class histogram runs a full GC first. */
  private def liveUndoEntries(): Long = {
    val histogram = ManagementFactory.getPlatformMBeanServer.invoke(
      new ObjectName("com.sun.management:type=DiagnosticCommand"),
      "gcClassHistogram",
      Array[AnyRef](Array.empty[String]),
      Array(classOf[Array[String]].getName)
    ).asInstanceOf[String]

    histogram.split("\n").collect {
      case line if line.contains("TypeConstraints$UndoPair") => line.trim.split("\\s+")(1).toLong
    }.sum
  }

  private def entriesLeftBehindBy(body: => Any): Long = {
    (1 to 10).foreach(_ => body) // fill caches and lazy vals first
    val before = liveUndoEntries()
    (1 to Repetitions).foreach(_ => body)
    liveUndoEntries() - before
  }

  Feature("Checks that run on every request leave nothing in the reflection undo log") {

    Scenario("serialising an InBound message") {
      implicit val formats: Formats = DefaultFormats

      entriesLeftBehindBy {
        OptionalFieldSerializer.toIgnoreFieldJson(Map("status" -> "ok"), classOf[InBoundGetBanks])
      } should be < Repetitions.toLong
    }

    Scenario("describing the shape of an adapter answer") {
      entriesLeftBehindBy {
        AdapterAnswerShape.deviations[List[String]](JArray(List(JString("a"))))
      } should be < Repetitions.toLong
    }
  }
}

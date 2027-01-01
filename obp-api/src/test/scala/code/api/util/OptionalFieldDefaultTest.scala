package code.api.util

import com.openbankproject.commons.util.ClassTagExtraction.*
import com.openbankproject.commons.model.JsonFieldReName
import com.openbankproject.commons.util.optional
import org.json4s._
import org.json4s.native.JsonMethods.parse
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

case class OptionalFieldProbe(@optional count: Int, @optional label: String, fullName: String) extends JsonFieldReName

/**
 * A JsonFieldReName class read from JSON with snake_case names gets a default for each @optional
 * field the JSON leaves out: zero, false or null. A field the JSON does carry keeps its value, and gets no second, default entry.
 */
class OptionalFieldDefaultTest extends AnyFlatSpec with Matchers {

  private implicit val formats: Formats = JsonSerializers.commonFormats

  "an @optional field the JSON carries" should "keep its value" in {
    val probe = parse("""{"count": 5, "label": "set", "full_name": "x"}""").extractAs[OptionalFieldProbe]
    probe.count should equal(5)
    probe.label should equal("set")
  }

  it should "not be given a second, default entry" in {
    val fields = FiledRenameSerializer.withDefaultsForMissing(
      List(JField("count", JInt(5)), JField("full_name", JString("x"))),
      Map("count" -> JInt(0), "label" -> JNull))
    fields.count(_._1 == "count") should equal(1)
    fields.find(_._1 == "count").map(_._2) should equal(Some(JInt(5)))
    fields.find(_._1 == "label").map(_._2) should equal(Some(JNull))
  }

  "an @optional field the JSON leaves out" should "get its default" in {
    val probe = parse("""{"full_name": "x"}""").extractAs[OptionalFieldProbe]
    probe.count should equal(0)
    probe.label should equal(null)
  }

  "an @optional Option field of an OBP commons class that the JSON leaves out" should "be None, not null" in {
    val body = parse("""{"value": {"currency": "EUR", "amount": "1"}, "description": "d"}""")
      .extractAs[com.openbankproject.commons.model.TransactionRequestBodyAllTypes]
    body.to_sandbox_tan should equal(None)
    body.to_simple should equal(None)
    body.description should equal("d")
  }
}

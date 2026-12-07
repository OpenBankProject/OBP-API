package check

import org.json4s._
import org.json4s.native.JsonMethods._

// Field types that OBP-API's JSON case classes use: nested case classes, lists of them,
// options of value types (Int, Long, Double, Boolean), BigDecimal and a default value.
case class Address(city: String, postcode: Option[String])
case class Amount(currency: String, value: BigDecimal)
case class Person(
  name: String,
  age: Int,
  tags: List[String],
  address: Address,
  balances: List[Amount],
  score: Option[Int],
  limit: Option[Long],
  rate: Option[Double],
  active: Option[Boolean],
  note: String = "none"
)

object Main {
  implicit val formats: Formats = DefaultFormats

  private def check(label: String)(body: => Unit): Boolean =
    try { body; println(s"JSON $label OK"); true }
    catch { case e: Throwable => println(s"JSON $label FAILED: $e"); false }

  def main(args: Array[String]): Unit = {
    val text =
      """{"name":"Ann","age":41,"tags":["a","b"],"address":{"city":"Berlin"},
        |"balances":[{"currency":"EUR","value":10.50}],
        |"score":7,"limit":9000000000,"rate":0.5,"active":true}""".stripMargin
    val json = parse(text)
    println(s"JSON parse OK: ${compact(render(json))}")

    var person: Person = null
    val results = List(
      check("extract") { person = json.extract[Person] },
      // Using the values forces the real runtime type: if Scala 3 erased Option[Int] to
      // Option[Object], json4s puts a BigInt there and the arithmetic below throws.
      check("Option[Int] value") { require(person.score.get + 1 == 8, person.score) },
      check("Option[Long] value") { require(person.limit.get + 1L == 9000000001L, person.limit) },
      check("Option[Double] value") { require(person.rate.get * 2 == 1.0, person.rate) },
      check("Option[Boolean] value") { require(person.active.get, person.active) },
      check("List[Amount] value") { require(person.balances.head.value == BigDecimal("10.50"), person.balances) },
      check("default value") { require(person.note == "none", person.note) },
      check("decompose") { println(compact(render(Extraction.decompose(person)))) }
    )
    if (results.forall(identity)) println("JSON ALL OK") else sys.error("JSON FAILED")
  }
}

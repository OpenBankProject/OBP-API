package check

import org.json4s._
import org.json4s.native.JsonMethods._

// One field type per case class, to find which ones json4s 3.6 can extract under Scala 3.
case class Inner(x: Int)
case class PString(name: String)
case class PInt(n: Int)
case class PBigDecimal(n: BigDecimal)
case class PInner(a: Inner)
case class PListString(a: List[String])
case class PListInner(a: List[Inner])
case class POptString(a: Option[String])
case class POptInt(a: Option[Int])
case class POptLong(a: Option[Long])
case class POptDouble(a: Option[Double])
case class POptBoolean(a: Option[Boolean])
case class PDefault(name: String, a: String = "dflt")

// Some of OBP-API's case classes are defined inside an object, which json4s reads differently.
object Holder {
  case class PNested(a: String)
  case class PNestedOptInt(a: Option[Int])
}

object Main {
  implicit val formats: Formats = DefaultFormats
  // The first line of the message only: a MappingException carries the whole JSON after it.
  // Some exceptions have no message, so that case must not throw from inside the catch.
  private def firstLine(e: Throwable): String =
    Option(e.getMessage).flatMap(_.linesIterator.toList.headOption).getOrElse("")

  private def t[A](label: String, text: String)(f: JValue => A): Unit =
    try println(s"PROBE $label -> ${f(parse(text))}")
    catch { case e: Throwable => println(s"PROBE $label FAILED: ${e.getClass.getSimpleName}: ${firstLine(e)}") }

  def main(args: Array[String]): Unit = {
    t("String", """{"name":"n"}""")(_.extract[PString])
    t("Int", """{"n":1}""")(_.extract[PInt])
    t("BigDecimal", """{"n":1.5}""")(_.extract[PBigDecimal])
    t("nested case class", """{"a":{"x":1}}""")(_.extract[PInner])
    t("List[String]", """{"a":["s"]}""")(_.extract[PListString])
    t("List[case class]", """{"a":[{"x":1}]}""")(_.extract[PListInner].a.head.x + 1)
    t("Option[String]", """{"a":"s"}""")(_.extract[POptString])
    t("Option[Int] used as Int", """{"a":7}""")(_.extract[POptInt].a.get + 1)
    t("Option[Long] used as Long", """{"a":9000000000}""")(_.extract[POptLong].a.get + 1L)
    t("Option[Double] used as Double", """{"a":0.5}""")(_.extract[POptDouble].a.get * 2)
    t("Option[Boolean] used as Boolean", """{"a":true}""")(!_.extract[POptBoolean].a.get)
    t("String, class inside an object", """{"a":"s"}""")(_.extract[Holder.PNested])
    t("Option[Int], class inside an object", """{"a":7}""")(_.extract[Holder.PNestedOptInt].a.get + 1)
    t("default value, field missing", """{"name":"n"}""")(_.extract[PDefault])
  }
}

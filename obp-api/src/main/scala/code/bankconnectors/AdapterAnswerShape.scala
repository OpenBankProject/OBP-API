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

package code.bankconnectors

import code.api.util.CustomJsonFormats
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.model.JsonFieldReName
import com.openbankproject.commons.model.enums.SimpleEnum
import com.openbankproject.commons.util.{EnumValue, ReflectUtils, optional}
import net.liftweb.common.Box
import net.liftweb.util.StringHelpers
import org.json4s._

import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import scala.reflect.runtime.{universe => ru}

/**
 * Compares an adapter's answer with the InBound class it should be, and names what differs by JSON path and
 * type. Reading an answer tolerates much of this: a field can be lost while the endpoint answers normally.
 *
 * A deviation never holds a value from the answer, because answers are customer data.
 *
 * Not a deviation: null, a missing `Option`, `@optional` or defaulted field, a field the class does not have, a
 * number or boolean where a string belongs (it is read as its text), and `data` in an answer that reports an error.
 */
object AdapterAnswerShape extends MdcLoggable {

  case class Deviation(path: String, expected: String, actual: String) {
    override def toString: String = {
      val place = if (path.isEmpty) "the answer" else path
      if (actual == missing) s"$place: $expected expected, missing" else s"$place: $expected expected, got $actual"
    }
  }

  private val missing = "missing"
  private val maxDescribed = 10

  /** At most ten of the deviations, on one line. */
  def describe(deviations: List[Deviation]): String = {
    val rest = deviations.size - maxDescribed
    deviations.take(maxDescribed).mkString("; ") + (if (rest > 0) s"; and $rest more" else "")
  }

  def warn(messageName: String, deviations: List[Deviation]): Unit =
    logger.warn(s"The answer of $messageName deviates from its message: ${describe(deviations)}")

  def deviations[T](answer: JValue)(implicit m: Manifest[T]): List[Deviation] =
    deviations(answer, ReflectUtils.classToType(m.runtimeClass))

  def deviations(answer: JValue, inBound: ru.Type): List[Deviation] = {
    val errorCode = answer \ "status" \ "errorCode"
    val reportsError = errorCode match {
      case JString(code) => code.trim.nonEmpty
      case _ => false
    }
    // the elements of a list usually share their deviations, so each is named once
    compare(answer, shapeOf(inBound), "")
      .filterNot(d => reportsError && (d.path == "data" || d.path.startsWith("data.") || d.path.startsWith("data[")))
      .distinct
  }

  private sealed trait Shape
  private case object Anything extends Shape
  private case class Scalar(name: String, accepts: JValue => Boolean) extends Shape
  private case class Elements(element: Shape) extends Shape
  private case class Entries(value: Shape) extends Shape
  private case class Record(tp: ru.Type) extends Shape {
    // read from the class when first needed, because a class can contain itself
    lazy val fields: List[Field] = fieldsOf(tp)
    // these classes are read from snake_case names too
    lazy val camelizes: Boolean = tp <:< ru.typeOf[JsonFieldReName]
  }
  private case class Field(name: String, shape: Shape, needed: Boolean)

  private val text = Scalar("string", {
    case _: JObject | _: JArray => false
    case _ => true
  })
  private val textOnly = Scalar("string", _.isInstanceOf[JString])
  private val number = Scalar("number", {
    case _: JInt | _: JLong | _: JDouble | _: JDecimal => true
    case _ => false
  })
  private val boolean = Scalar("boolean", _.isInstanceOf[JBool])
  private val date = Scalar("date like 2026-01-31T00:00:00Z", {
    case JString(s) => CustomJsonFormats.nullTolerateFormats.dateFormat.parse(s).isDefined
    case _ => false
  })

  private def compare(value: JValue, shape: Shape, path: String): List[Deviation] = (value, shape) match {
    case (JNull, _) | (_, Anything) => Nil
    case (_, Scalar(name, accepts)) => if (accepts(value)) Nil else List(Deviation(path, name, nameOf(value)))
    case (JArray(values), Elements(element)) => values.flatMap(compare(_, element, s"$path[]"))
    case (_, _: Elements) => List(Deviation(path, "array", nameOf(value)))
    case (JObject(fields), Entries(entry)) => fields.flatMap { case (_, v) => compare(v, entry, s"$path.*") }
    case (JObject(fields), record: Record) =>
      val values = (if (record.camelizes) fields.map { case (name, v) => StringHelpers.camelifyMethod(name) -> v } else Nil).toMap ++ fields
      record.fields.flatMap { field =>
        val fieldPath = if (path.isEmpty) field.name else s"$path.${field.name}"
        values.get(field.name) match {
          case Some(JNothing) | None =>
            if (field.needed) List(Deviation(fieldPath, nameOf(field.shape), missing)) else Nil
          case Some(v) => compare(v, field.shape, fieldPath)
        }
      }
    case _ => List(Deviation(path, "object", nameOf(value)))
  }

  private def nameOf(value: JValue): String = value match {
    case _: JObject => "object"
    case _: JArray => "array"
    case _: JString => "string"
    case _: JBool => "boolean"
    case JNothing => missing
    case JNull => "null"
    case _ => "number"
  }

  private def nameOf(shape: Shape): String = shape match {
    case Scalar(name, _) => name
    case _: Elements => "array"
    case Anything => "value"
    case _ => "object"
  }

  // reflection is slow, so a class is looked at once
  private val records = new ConcurrentHashMap[String, Record]()

  private def shapeOf(declared: ru.Type): Shape = {
    val tp = declared.dealias
    def argument = tp.typeArgs.lastOption.map(shapeOf).getOrElse(Anything)
    if (tp <:< ru.typeOf[Null]) Anything
    else if (ReflectUtils.isSubtype(tp, ru.typeOf[Option[_]]) || ReflectUtils.isSubtype(tp, ru.typeOf[Box[_]])) argument
    else if (tp <:< ru.typeOf[String]) text
    else if (tp <:< ru.typeOf[BigDecimal] || tp <:< ru.typeOf[java.math.BigDecimal]) textOnly
    else if (tp <:< ru.typeOf[Date]) date
    else if (tp <:< ru.typeOf[Boolean] || tp <:< ru.typeOf[java.lang.Boolean]) boolean
    else if (tp <:< ru.typeOf[AnyVal] || tp <:< ru.typeOf[java.lang.Number] || tp <:< ru.typeOf[BigInt]) number
    else if (tp <:< ru.typeOf[EnumValue] || tp <:< ru.typeOf[SimpleEnum]) textOnly
    else if (tp <:< ru.typeOf[JValue]) Anything
    else if (ReflectUtils.isSubtype(tp, ru.typeOf[scala.collection.Map[_, _]])) Entries(argument)
    else if (ReflectUtils.isSubtype(tp, ru.typeOf[Iterable[_]]) || ReflectUtils.isSubtype(tp, ru.typeOf[Array[_]])) Elements(argument)
    else if (!ReflectUtils.isObpType(tp)) Anything
    else if (tp.typeSymbol.isAbstract)
      ReflectUtils.findImplementedClass(tp.typeSymbol.fullName).map(c => record(ReflectUtils.classToType(c))).getOrElse(Anything)
    else if (ReflectUtils.isCaseClass(tp.typeSymbol)) record(tp)
    else Anything
  }

  private def record(tp: ru.Type): Record = records.computeIfAbsent(tp.toString, _ => Record(tp))

  private def fieldsOf(tp: ru.Type): List[Field] =
    ReflectUtils.getPrimaryConstructor(tp).paramLists.headOption.getOrElse(Nil).map { param =>
      val paramType = param.typeSignatureIn(tp).dealias
      val optionalField = paramType <:< ru.typeOf[Option[_]] || paramType <:< ru.typeOf[Box[_]] ||
        param.asTerm.isParamWithDefault || param.annotations.exists(_.tree.tpe <:< ru.typeOf[optional])
      Field(param.name.decodedName.toString, shapeOf(paramType), needed = !optionalField)
    }
}

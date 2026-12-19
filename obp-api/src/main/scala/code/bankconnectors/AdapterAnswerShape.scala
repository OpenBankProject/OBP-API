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
import com.openbankproject.commons.util.{EnumValue, JavaReflectUtils, ReflectUtils, ScalaPickle, ScalaSource, optional}
import net.liftweb.common.Box
import net.liftweb.util.StringHelpers
import org.json4s._

import java.lang.reflect.Modifier
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import scala.jdk.CollectionConverters._
import scala.reflect.NameTransformer

/**
 * Compares an adapter's answer with the InBound class it should be, and names what differs by JSON path and
 * type. Reading an answer tolerates much of this: a field can be lost while the endpoint answers normally.
 *
 * A deviation never holds a value from the answer, because answers are customer data.
 *
 * Not a deviation: null, a missing `Option`, `@optional` or defaulted field, a field the class does not have, a
 * number or boolean where a string belongs (it is read as its text), and `data` in an answer that reports an error.
 *
 * The fields of a class and their types come from its Scala signature (ScalaSource). A type that cannot be told
 * is taken to accept anything, so a class the signature does not describe gives no deviations rather than false ones.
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
    deviations(answer, typeOf(m))

  def deviations(answer: JValue, inBound: Class[_]): List[Deviation] =
    deviations(answer, TypeOf(inBound.getName, Some(inBound), Nil))

  private def deviations(answer: JValue, inBound: TypeOf): List[Deviation] = {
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

  /** A type as far as it can be told: the name the signature gives, its class if that can be loaded, and its arguments. */
  private case class TypeOf(name: String, clazz: Option[Class[_]], args: List[TypeOf])

  private def typeOf(m: Manifest[_]): TypeOf =
    TypeOf(m.runtimeClass.getName, Some(m.runtimeClass), m.typeArguments.map(typeOf))

  private def typeOf(scalaType: ScalaPickle.ScalaType): TypeOf =
    if (scalaType.isTypeParameter) TypeOf("", None, Nil)
    else TypeOf(scalaType.symbol, classNamed(scalaType.symbol), scalaType.args.asScala.toList.map(typeOf))

  // the names the signature gives to the aliases in scala.package and scala.Predef
  private val aliases = Map(
    "String" -> "java.lang.String", "List" -> "scala.collection.immutable.List", "Seq" -> "scala.collection.immutable.Seq",
    "Vector" -> "scala.collection.immutable.Vector", "Iterable" -> "scala.collection.Iterable",
    "Map" -> "scala.collection.immutable.Map", "Set" -> "scala.collection.immutable.Set",
    "BigDecimal" -> "scala.math.BigDecimal", "BigInt" -> "scala.math.BigInt")

  private val numbers = Set("scala.Int", "scala.Long", "scala.Short", "scala.Byte", "scala.Double", "scala.Float", "scala.Char")

  /** The class of a symbol, such as a.b.Outer.Inner for the class a.b.Outer$Inner. */
  private def classNamed(symbol: String): Option[Class[_]] = {
    val name =
      if (symbol.startsWith("scala.package.") || symbol.startsWith("scala.Predef."))
        aliases.getOrElse(symbol.substring(symbol.lastIndexOf('.') + 1), symbol)
      else symbol
    val parts = name.split('.').toList
    // a.b.C.D may be the class a.b.C$D, so the dots from the right are tried as $ one after the other
    (parts.length to 1 by -1).iterator
      .map(i => (parts.take(i) :+ parts.drop(i).mkString("$")).filter(_.nonEmpty) match {
        case prefix if i == parts.length => prefix.mkString(".")
        case prefix => prefix.init.mkString(".") + "$" + prefix.last
      })
      .flatMap(candidate => try ReflectUtils.forClassOption(candidate) catch { case _: LinkageError => None })
      .nextOption()
  }

  private sealed trait Shape
  private case object Anything extends Shape
  private case class Scalar(name: String, accepts: JValue => Boolean) extends Shape
  private case class Elements(element: Shape) extends Shape
  private case class Entries(value: Shape) extends Shape
  private case class Record(clazz: Class[_]) extends Shape {
    // read from the class when first needed, because a class can contain itself
    lazy val fields: List[Field] = fieldsOf(clazz)
    // these classes are read from snake_case names too
    lazy val camelizes: Boolean = classOf[JsonFieldReName].isAssignableFrom(clazz)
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

  // reading a signature is slow, so a class is looked at once
  private val records = new ConcurrentHashMap[Class[_], Record]()

  private def isA(tp: TypeOf, classes: Class[_]*): Boolean = tp.clazz.exists(c => classes.exists(_.isAssignableFrom(c)))

  private def isOptional(tp: TypeOf): Boolean = isA(tp, classOf[Option[_]], classOf[Box[_]])

  private def shapeOf(tp: TypeOf): Shape = {
    def argument = tp.args.lastOption.map(shapeOf).getOrElse(Anything)
    if (isOptional(tp)) argument
    else if (tp.name == "scala.Boolean" || isA(tp, classOf[java.lang.Boolean])) boolean
    else if (numbers.contains(tp.name)) number
    else if (isA(tp, classOf[String])) text
    else if (isA(tp, classOf[BigDecimal], classOf[java.math.BigDecimal])) textOnly
    else if (isA(tp, classOf[Date])) date
    else if (isA(tp, classOf[java.lang.Number], classOf[BigInt], classOf[java.lang.Character])) number
    else if (isA(tp, classOf[EnumValue], classOf[SimpleEnum])) textOnly
    else if (isA(tp, classOf[JValue])) Anything
    else if (isA(tp, classOf[scala.collection.Map[_, _]])) Entries(argument)
    else if (tp.name == "scala.Array" || tp.clazz.exists(_.isArray) || isA(tp, classOf[Iterable[_]])) Elements(argument)
    else tp.clazz match {
      case Some(c) if !ReflectUtils.isObpClass(c) => Anything
      case Some(c) if c.isInterface || Modifier.isAbstract(c.getModifiers) =>
        ReflectUtils.findImplementedClass(c).map(record).getOrElse(Anything)
      case Some(c) if ReflectUtils.isCaseClass(c) => record(c)
      case _ => Anything
    }
  }

  // A Record is kept only once ScalaSource has a settled answer for the class: a read that failed gives no
  // fields, and the next answer should try again rather than be held to that for the life of the process.
  private def record(clazz: Class[_]): Record = Option(records.get(clazz)).getOrElse {
    val settledBefore = ScalaSource.isSettled(clazz)
    val read = Record(clazz)
    if (settledBefore) records.putIfAbsent(clazz, read)
    read
  }

  private def fieldsOf(clazz: Class[_]): List[Field] = {
    val parameters = ScalaSource.constructors(clazz).flatMap(_.headOption).flatMap(_.headOption).getOrElse(Nil)
    val javaParameters = JavaReflectUtils.primaryConstructorParameters(clazz)
    val companion = ReflectUtils.forClassOption(clazz.getName + "$")
    val defaults = companion.toList.flatMap(_.getDeclaredMethods.toList).map(_.getName)
      .filter(_.startsWith("$lessinit$greater$default$")).toSet
    val annotatedFields = clazz.getDeclaredFields.toList.filter(_.isAnnotationPresent(classOf[optional])).map(_.getName).toSet
    parameters.zipWithIndex.map { case (parameter, index) =>
      val paramType = typeOf(parameter.`type`)
      val optionalField = isOptional(paramType) ||
        defaults.contains(s"$$lessinit$$greater$$default$$${index + 1}") ||
        annotatedFields.contains(parameter.name) ||
        javaParameters.lift(index).exists(_.isAnnotationPresent(classOf[optional]))
      Field(NameTransformer.decode(parameter.name), shapeOf(paramType), needed = !optionalField)
    }
  }
}

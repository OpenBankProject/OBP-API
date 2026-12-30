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

package code.api.util

import java.util.Date

import com.openbankproject.commons.dto.CustomerAndAttribute
import com.openbankproject.commons.model.enums.TransactionRequestStatus
import com.openbankproject.commons.model.enums.StrongCustomerAuthentication
import com.openbankproject.commons.model.{CardAction, CardReplacementReason, InboundAdapterCallContext, OutboundAdapterCallContext, PinResetReason, Status}
import com.openbankproject.commons.util.{EnumValue, JavaReflectUtils, ReflectUtils, ScalaSource, TypeShape}
import com.openbankproject.commons.util.ScalaSource.SourceType
import net.liftweb.util.StringHelpers
import org.apache.commons.lang3.StringUtils

import scala.collection.immutable.List
import scala.language.postfixOps
import java.lang.reflect.Modifier
import scala.util.Try

object CodeGenerateUtils {

  /** The type of a class with no type arguments, as a generator sees it. */
  def sourceTypeOf(clazz: Class[_]): SourceType =
    SourceType(TypeShape.fullName(clazz), TypeShape.simpleName(clazz), clazz.getName, Nil)

  // The class a type stands for, when it is one: not for a type parameter.
  private def runtimeClass(tp: SourceType): Option[Class[_]] =
    Try(Class.forName(tp.className, false, getClass.getClassLoader)).toOption

  // Whether a value of `clazz` can be given where `tp` is expected.
  private def accepts(tp: SourceType, clazz: Class[_]): Boolean = runtimeClass(tp).exists(_.isAssignableFrom(clazz))

  private def isA(tp: SourceType, clazz: Class[_]): Boolean = runtimeClass(tp).exists(clazz.isAssignableFrom)

  private def is(tp: SourceType, classNames: String*): Boolean = classNames.contains(tp.className)

  // The name of the class a type stands for, without its package or enclosing classes.
  private def className(tp: SourceType): String = tp.className.split('.').last.split('$').filter(_.nonEmpty).last

  // Its full Scala name: a.b.Outer.Inner for a.b.Outer$Inner.
  private def fullClassName(tp: SourceType): String = tp.className.replace('$', '.').stripSuffix(".")

  private def isObpType(tp: SourceType): Boolean = fullClassName(tp).matches("""com\.openbankproject\.commons\..+|code\..+""")

  private def constructorParameters(tp: SourceType): List[(String, SourceType)] =
    runtimeClass(tp).flatMap(ScalaSource.sourceConstructorParameters).getOrElse(Nil)

  private val StringClass = "java.lang.String"

  /**
   * when create example, if fieldName and|or fieldType match, the example is fixed value
   * @param fieldName fieldName, this value can be null, but should not together with matchesType are both null
   * @param matchesType whether the example can be given for a field of the type, can be null
   * @param example example string
   */
  private case class NameTypeExample(fieldName: String, matchesType: SourceType => Boolean, example: String) {
    assert(StringUtils.isNotBlank(fieldName) || matchesType != null, s"fieldName and matchesType should not both empty")

    def isFieldMatch(fieldName: String, tp: SourceType): Boolean =
      if(matchesType != null && StringUtils.isNotBlank(this.fieldName)) {
        matchesType(tp) && fieldName == this.fieldName
      } else if(matchesType != null) {
        matchesType(tp)
      } else {
        fieldName == this.fieldName
      }
  }
  // fixed example for given field or type
  private val fixedExamples: List[NameTypeExample] = List(
    NameTypeExample(null, accepts(_, classOf[OutboundAdapterCallContext]), "MessageDocsSwaggerDefinitions.outboundAdapterCallContext"),
    NameTypeExample(null, accepts(_, classOf[InboundAdapterCallContext]), "MessageDocsSwaggerDefinitions.inboundAdapterCallContext"),
    NameTypeExample("status", accepts(_, classOf[Status]), "MessageDocsSwaggerDefinitions.inboundStatus"),
    NameTypeExample("statusValue", accepts(_, classOf[String]), s""""${TransactionRequestStatus.COMPLETED}""""),
    NameTypeExample(null, tp => accepts(tp, classOf[List[_]]) && tp.args.headOption.exists(accepts(_, classOf[CustomerAndAttribute])),
      """ List(
        |         CustomerAndAttribute(
        |             MessageDocsSwaggerDefinitions.customerCommons,
        |             List(MessageDocsSwaggerDefinitions.customerAttribute)
        |          )
        |         )
        |""".stripMargin),
  )


  private def getFixedExample(fieldName: String, tp: SourceType): Option[String] =
    fixedExamples.find(_.isFieldMatch(fieldName, tp)).map(_.example)

  /**
    * create messageDocs example object string, for example exampleOutboundMessage and exampleInboundMessage,
    * this is just return a string for code generation
    * @param tp to generate type of object
    * @param fieldName field name
    * @param parentFieldName current field belongs parent field name
    * @param parentType current field belongs type
    * @return initialize object string
    */
  def createDocExample(tp: SourceType, fieldName: Option[String] = None, parentFieldName: Option[String] = None, parentType: Option[SourceType] = None): String = {
    // if given fieldName and tp have fixed example, just return fixed example
    val fixedExample = getFixedExample(fieldName.orNull, tp)
    if(fixedExample.isDefined) {
      return fixedExample.get
    } else if(runtimeClass(tp).contains(classOf[CardAction])) {
      return "com.openbankproject.commons.model.CardAction.DEBIT"
    } else if(runtimeClass(tp).contains(classOf[CardReplacementReason])) {
      return "com.openbankproject.commons.model.CardReplacementReason.FIRST"
    } else if(runtimeClass(tp).contains(classOf[PinResetReason])) {
      return "com.openbankproject.commons.model.PinResetReason.FORGOT"
    } else if(runtimeClass(tp).contains(classOf[StrongCustomerAuthentication])) {
      // StrongCustomerAuthentication.SCA, its Value
      return "com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS"
    } else if(isA(tp, classOf[EnumValue])) {
      return s"${fullClassName(tp)}.example"
    }

    val typeName = className(tp)
    val uncapitalizedTypeName = StringUtils.uncapitalize(typeName)
    // try to get example value from ExampleValue
    val example: Option[String] = {
      var result =  for {
        pName <- parentFieldName
        fName <- fieldName
        example <- getExampleValue(s"$pName${fName.capitalize}")
      } yield example

      if(result.isEmpty) {
        result = for {
          pType <- parentType
          pName = StringUtils.uncapitalize(className(pType)).replaceFirst("(Commons|Trait|T)$", "")
          fName <- fieldName
          example <- getExampleValue(s"$pName${fName.capitalize}", s"$pName${StringHelpers.camelify(fName)}")
        } yield example
      }
      // special logic for InternalBasicUser kind naming, example: usenameExample
      if(result.isEmpty && parentType.exists(className(_).endsWith("User"))) {
        result = fieldName.flatMap(it => getExampleValue(s"user${it.capitalize}", s"user$it"))
      }
      // some class name start with Core, should ignore "Core"
      if(result.isEmpty && parentType.exists(className(_).startsWith("Core"))) {
        val composedName = parentType.map(className)
          .map(_.replaceFirst("^Core|Commons$", ""))
          .map(StringUtils.uncapitalize)
          .flatMap(it => fieldName.map(it + _.capitalize))
        result = composedName.flatMap(getExampleValue(_))
      }
      if(result.isEmpty) {
        result = fieldName.flatMap(getExampleValue(_))
      }
      if(result.isEmpty) { // emailAdress -> email
        result = fieldName.map(_.replaceFirst("Address$", "")).flatMap(getExampleValue(_))
      }

      //some example name is just type name: TransactionId(value: String) ---> transactionIdExample
      if(result.isEmpty && parentType.exists(className(_).endsWith("Id"))) {
        result = getExampleValue(className(parentType.get))
      }
      //some field name start with other, example otherBankId, then find with bankId
      if(result.isEmpty && fieldName.exists(_.startsWith("other"))) {
        val removedOtherFieldName = fieldName.map(_.substring("other".size)).map(StringUtils.uncapitalize).get
        result = getExampleValue(removedOtherFieldName)
      }
      if(result.isEmpty && fieldName.isDefined && isA(tp, classOf[Date])) {
        val field = fieldName.get // checked just above
        result = getExampleValue(s"${field}Date",s"date${field.capitalize}")
      }
      // without a field name there is no name to look an amount up by
      if(result.isEmpty && fieldName.isDefined && is(tp, "scala.math.BigDecimal", "scala.math.BigInt")) {
        result = getExampleValue(s"${fieldName.get}Amount")
      }
      if(result.isEmpty) {
        result = getExampleValue(uncapitalizedTypeName)
      }
      result
    }

    val isAbstractType = runtimeClass(tp).exists(it => Modifier.isAbstract(it.getModifiers))

    // if type is OBP project defined, get the concrete type, or get None
    val concreteObpType: Option[SourceType] = (isObpType(tp), isAbstractType) match {
      case (false, _) => None
      case (true, false) => Some(tp)
      case _ =>
        ReflectUtils.findImplementedClass(fullClassName(tp))
        .map(sourceTypeOf)
    }

    //is OBP project defined type, and have single constructor parameter, return single parameter type, or return None
    def getSingleConstructorType: Option[SourceType] = concreteObpType.map(constructorParameters) match {
      case Some((_, single) :: Nil) => Some(single)
      case _ => None
    }

    if (is(tp, StringClass)) {
      example
        .getOrElse(""""string"""")
    } else if (is(tp, "scala.Int", "java.lang.Integer")) {
      example.map(it => s"$it.toInt").getOrElse("123")
    } else if (is(tp, "scala.Long", "java.lang.Long")) {
      example.map(it => s"$it.toLong").getOrElse("123")
    } else if (is(tp, "scala.Float", "java.lang.Float")) {
      example.map(it => s"$it.toFloat").getOrElse("123.123")
    } else if (is(tp, "scala.Double", "java.lang.Double")) {
      example.map(it => s"$it.toDouble").getOrElse("123.123")
    } else if (is(tp, "scala.math.BigDecimal")) {
      val numberValue = example.getOrElse(""""123.321"""")
      s"""BigDecimal($numberValue)"""
    } else if (is(tp, "java.util.Date")) {
      example.orElse(Some("dateExample.value"))
        .map(date => {
            val exampleName = StringUtils.substringBeforeLast(date, ".value")
            s"toDate($exampleName)"
          }
        )
        .get
    } else if (is(tp, "scala.Boolean", "java.lang.Boolean")) {
      example.map(it => s"$it.toBoolean").getOrElse("true")
    } else if(getSingleConstructorType.isDefined) {
      example match {
        case Some(v) if is(getSingleConstructorType.get, StringClass) => s"""${className(concreteObpType.get)}($v)"""
        case _ => {
          val value = createDocExample(getSingleConstructorType.get, fieldName, parentFieldName, parentType)
          s"""${className(concreteObpType.get)}($value)"""
        }
      }
    } else if(isA(tp, classOf[Option[_]]) && tp.args.nonEmpty) {
      val optionValue = createDocExample(tp.args.head, fieldName, parentFieldName, parentType)
      s"""Some($optionValue)"""
    } else if(isA(tp, classOf[Map[_, _]]) && tp.args.size == 2 && is(tp.args.head, StringClass) &&
      is(tp.args(1), "scala.collection.immutable.List") && tp.args(1).args.headOption.exists(is(_, StringClass))) {
      s"""Map("some_name" -> List("name1", "name2"))"""
    } else if(typeName.matches("""Array|List|Seq""") && tp.args.nonEmpty) {
      val args = tp.args
      (example, typeName) match {
        case (Some(v), "Array") if is(args.head, StringClass) => s"""$v.replace("[","").replace("]","").split(",")"""
        case (Some(v), "List")  if is(args.head, StringClass) => s"""$v.replace("[","").replace("]","").split(",").toList"""
        case (Some(v), "Seq")   if is(args.head, StringClass) => s"""$v.replace("[","").replace("]","").split(",").toSeq"""
        case (Some(v), "Array") if is(args.head, "java.util.Date") => s"""$v.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq)"""
        case (Some(v), "List")  if is(args.head, "java.util.Date") => s"""$v.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toList"""
        case (Some(v), "Seq")   if is(args.head, "java.util.Date") => s"""$v.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toSeq"""
        case (_, collName) if isObpType(args.head) =>
          val itemExpression = createDocExample(args.head, fieldName, parentFieldName, parentType)
          s"$collName($itemExpression)"
        case (None, _) => {
          val singleValue = createDocExample(args.head, fieldName.map(_.replaceFirst("s$", "")))// if fieldName endsWith s, remove s
          s"""$typeName($singleValue)"""
        }
        case _ =>
          throw new IllegalStateException(s"type ${fieldName.map(_+": ").getOrElse("")}${tp.fullName} is not supported, please add this type to here.")
      }
    } else if(typeName.matches("""Tuple\d+""")) {
       tp.args.map(createDocExample(_)).mkString("(", ", ", ")")
    } else if (isObpType(tp) && concreteObpType.isDefined) {
      val fields = constructorParameters(concreteObpType.get).foldLeft("")((str, param) => {
        val (valName, valType) = param
        val value = createDocExample(valType, Some(valName), fieldName, Some(tp))
        val valueName = valName.replaceFirst("^type$", "`type`")
        s"""$str,
           |${valueName}=${value}""".stripMargin
      }).replaceFirst("""^\s*,\s*""", "")
      val withNew = if(!runtimeClass(concreteObpType.get).exists(JavaReflectUtils.isCaseClass)) "new" else ""
      s"$withNew ${className(concreteObpType.get)}($fields)"
    } else {
      throw new IllegalStateException(s"type ${fieldName.map(_+": ").getOrElse("")}${tp.fullName} is not supported, please add this type to here.")
    }
  }

  private def getExampleValue(name: String, otherNames: String*): Option[String] =
    (name +: otherNames).collectFirst {
    case x if exampleNameToValue.contains(x + "Example") => exampleNameToValue(x + "Example")
    case x if exampleNameToValue.contains(x) => exampleNameToValue(x)
  }

  /**
    * extract ExampleValues, to map, key is removed Example val name, value is ConnectorField#value
    */
  private lazy val exampleNameToValue: Map[String, String] = {
    ExampleValue.exampleNameToValue.keys.map(exampleName => {
      (exampleName, s"$exampleName.value")
    }).toMap

  }
}

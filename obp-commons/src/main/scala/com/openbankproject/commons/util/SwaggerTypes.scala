package com.openbankproject.commons.util

import java.math.{BigDecimal => JBigDecimal}
import java.util.Date
import java.lang.{Boolean => XBoolean, Double => XDouble, Float => XFloat, Integer => XInt, Long => XLong, String => XString}

import scala.reflect.runtime.universe._
import com.openbankproject.commons.util.RuntimeTypes._

/**
 * The `Type` constants `SwaggerJSONFactory.buildSwaggerSchema` dispatches on, computed here rather
 * than at their call sites.
 *
 * Each one is built with `RuntimeTypes` rather than `typeOf[T]`, because `typeOf` needs the
 * Scala 2 compiler to synthesise a `TypeTag`, and Scala 3 does not. `RuntimeTypes` builds the same
 * `Type` from a class or a name, so this file compiles under both compilers.
 *
 * Names are generated mechanically from the type they hold - `tOptionCollBoolean` is
 * `Option[Coll[Boolean]]` - so a mismatch between a name and its value is visible on sight
 * rather than needing the definition looked up. `Coll[T]` mirrors the alias `SwaggerJSONFactory`
 * used to define locally (`IterableOnce[T]`, since 2.13's `Option` implements it and 2.12's did
 * not - see `SwaggerOptionFieldTypeTest` for what went wrong before that was accounted for).
 *
 * The json4s AST types (JObject/JArray/JValue/JBool/JString/JInt/JDouble) are found by class name
 * with `ReflectUtils.forType`. The json4s on obp-api's classpath is compiled by Scala 3, so
 * scala-reflect cannot read its Scala signatures; looking a class up by name needs only the class
 * to be loadable. The generic composites built from a json4s leaf type (`Option[JValue]`,
 * `Coll[JBool]`, ...) are then assembled with `appliedType`.
 */
object SwaggerTypes {

  type Coll[T] = IterableOnce[T]

  private def optionOf(t: Type): Type = applied(classOf[Option[_]], t)
  private def collOf(t: Type): Type = applied(classOf[IterableOnce[_]], t)

  // org.json4s.JsonAST is a legacy compatibility object re-exporting these as type aliases; the
  // classes themselves live directly under org.json4s (confirmed against the json4s-ast_3 jar),
  // and forType needs the class's own binary location, not the alias's.
  private val jObjectT: Type = ReflectUtils.forType("org.json4s.JObject")
  private val jArrayT: Type = ReflectUtils.forType("org.json4s.JArray")
  private val jValueT: Type = ReflectUtils.forType("org.json4s.JValue")
  private val jBoolT: Type = ReflectUtils.forType("org.json4s.JBool")
  private val jStringT: Type = ReflectUtils.forType("org.json4s.JString")
  private val jIntT: Type = ReflectUtils.forType("org.json4s.JInt")
  private val jDoubleT: Type = ReflectUtils.forType("org.json4s.JDouble")

  val tJObject: Type = jObjectT
  val tJArray: Type = jArrayT
  val tOptionWildcard: Type = wildcard(classOf[Option[_]])
  val tJValue: Type = jValueT
  val tOptionJValue: Type = optionOf(jValueT)
  val tCollJValue: Type = collOf(jValueT)
  val tOptionCollJValue: Type = optionOf(tCollJValue)
  val tBoolean: Type = BooleanTpe
  val tJBool: Type = jBoolT
  val tXBoolean: Type = of(classOf[XBoolean])
  val tOptionBoolean: Type = applied(classOf[Option[_]], BooleanTpe)
  val tOptionJBool: Type = optionOf(jBoolT)
  val tOptionXBoolean: Type = applied(classOf[Option[_]], of(classOf[XBoolean]))
  val tCollBoolean: Type = applied(classOf[IterableOnce[_]], BooleanTpe)
  val tCollJBool: Type = collOf(jBoolT)
  val tCollXBoolean: Type = applied(classOf[IterableOnce[_]], of(classOf[XBoolean]))
  val tOptionCollBoolean: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], BooleanTpe))
  val tOptionCollJBool: Type = optionOf(tCollJBool)
  val tOptionCollXBoolean: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], of(classOf[XBoolean])))
  val tString: Type = StringTpe
  val tJString: Type = jStringT
  val tXString: Type = of(classOf[XString])
  val tOptionString: Type = applied(classOf[Option[_]], StringTpe)
  val tOptionJString: Type = optionOf(jStringT)
  val tOptionXString: Type = applied(classOf[Option[_]], of(classOf[XString]))
  val tCollString: Type = applied(classOf[IterableOnce[_]], StringTpe)
  val tCollJString: Type = collOf(jStringT)
  val tCollXString: Type = applied(classOf[IterableOnce[_]], of(classOf[XString]))
  val tOptionCollString: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], StringTpe))
  val tOptionCollJString: Type = optionOf(tCollJString)
  val tOptionCollXString: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], of(classOf[XString])))
  val tInt: Type = IntTpe
  val tJInt: Type = jIntT
  val tXInt: Type = of(classOf[XInt])
  val tOptionInt: Type = applied(classOf[Option[_]], IntTpe)
  val tOptionJInt: Type = optionOf(jIntT)
  val tOptionXInt: Type = applied(classOf[Option[_]], of(classOf[XInt]))
  val tCollInt: Type = applied(classOf[IterableOnce[_]], IntTpe)
  val tCollJInt: Type = collOf(jIntT)
  val tCollXInt: Type = applied(classOf[IterableOnce[_]], of(classOf[XInt]))
  val tOptionCollInt: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], IntTpe))
  val tOptionCollJInt: Type = optionOf(tCollJInt)
  val tOptionCollXInt: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], of(classOf[XInt])))
  val tLong: Type = LongTpe
  val tXLong: Type = of(classOf[XLong])
  val tOptionLong: Type = applied(classOf[Option[_]], LongTpe)
  val tOptionXLong: Type = applied(classOf[Option[_]], of(classOf[XLong]))
  val tCollLong: Type = applied(classOf[IterableOnce[_]], LongTpe)
  val tCollXLong: Type = applied(classOf[IterableOnce[_]], of(classOf[XLong]))
  val tOptionCollLong: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], LongTpe))
  val tOptionCollXLong: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], of(classOf[XLong])))
  val tFloat: Type = FloatTpe
  val tXFloat: Type = of(classOf[XFloat])
  val tOptionFloat: Type = applied(classOf[Option[_]], FloatTpe)
  val tOptionXFloat: Type = applied(classOf[Option[_]], of(classOf[XFloat]))
  val tCollFloat: Type = applied(classOf[IterableOnce[_]], FloatTpe)
  val tCollXFloat: Type = applied(classOf[IterableOnce[_]], of(classOf[XFloat]))
  val tOptionCollFloat: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], FloatTpe))
  val tOptionCollXFloat: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], of(classOf[XFloat])))
  val tDouble: Type = DoubleTpe
  val tJDouble: Type = jDoubleT
  val tXDouble: Type = of(classOf[XDouble])
  val tOptionDouble: Type = applied(classOf[Option[_]], DoubleTpe)
  val tOptionJDouble: Type = optionOf(jDoubleT)
  val tOptionXDouble: Type = applied(classOf[Option[_]], of(classOf[XDouble]))
  val tCollDouble: Type = applied(classOf[IterableOnce[_]], DoubleTpe)
  val tCollJDouble: Type = collOf(jDoubleT)
  val tCollXDouble: Type = applied(classOf[IterableOnce[_]], of(classOf[XDouble]))
  val tOptionCollDouble: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], DoubleTpe))
  val tOptionCollJDouble: Type = optionOf(tCollJDouble)
  val tOptionCollXDouble: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], of(classOf[XDouble])))
  val tBigDecimal: Type = BigDecimalTpe
  val tJBigDecimal: Type = of(classOf[JBigDecimal])
  val tOptionBigDecimal: Type = applied(classOf[Option[_]], BigDecimalTpe)
  val tOptionJBigDecimal: Type = applied(classOf[Option[_]], of(classOf[JBigDecimal]))
  val tCollBigDecimal: Type = applied(classOf[IterableOnce[_]], BigDecimalTpe)
  val tCollJBigDecimal: Type = applied(classOf[IterableOnce[_]], of(classOf[JBigDecimal]))
  val tOptionCollBigDecimal: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], BigDecimalTpe))
  val tOptionCollJBigDecimal: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], of(classOf[JBigDecimal])))
  val tDate: Type = of(classOf[Date])
  val tOptionDate: Type = applied(classOf[Option[_]], of(classOf[Date]))
  val tCollDate: Type = applied(classOf[IterableOnce[_]], of(classOf[Date]))
  val tOptionCollDate: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], of(classOf[Date])))
  val tEnumValue: Type = of(classOf[EnumValue])
  val tOptionEnumValue: Type = applied(classOf[Option[_]], of(classOf[EnumValue]))
  val tCollEnumValue: Type = applied(classOf[IterableOnce[_]], of(classOf[EnumValue]))
  val tOptionCollEnumValue: Type = applied(classOf[Option[_]], applied(classOf[IterableOnce[_]], of(classOf[EnumValue])))
  val tCollOptionWildcard: Type = applied(classOf[IterableOnce[_]], wildcard(classOf[Option[_]]))
  val tArrayOptionWildcard: Type = arrayOf(wildcard(classOf[Option[_]]))
  val tOptionCollWildcard: Type = applied(classOf[Option[_]], wildcard(classOf[IterableOnce[_]]))
  val tOptionArrayWildcard: Type = applied(classOf[Option[_]], ArrayWildcardTpe)
  val tCollWildcard: Type = wildcard(classOf[IterableOnce[_]])
  val tArrayWildcard: Type = ArrayWildcardTpe
  val tOptionListWildcard: Type = applied(classOf[Option[_]], wildcardAlias("scala.package", "List"))
  val tListWildcard: Type = wildcardAlias("scala.package", "List")
}

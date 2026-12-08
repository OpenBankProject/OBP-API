package com.openbankproject.commons.util

import scala.reflect.runtime.universe._
import com.openbankproject.commons.util.RuntimeTypes._

/**
 * The `Type` constants `code.api.util.JsonSchemaGenerator` (obp-api) dispatches on.
 *
 * Each one is built with `RuntimeTypes` rather than `typeOf[T]`, because `typeOf` needs the
 * Scala 2 compiler to synthesise a `TypeTag`, and Scala 3 does not. `RuntimeTypes` builds the same
 * `Type` from a class or a name, so this file compiles under both compilers.
 */
object JsonSchemaGeneratorTypes {

  val tString: Type = StringTpe
  val tInt: Type = IntTpe
  val tLong: Type = LongTpe
  val tDouble: Type = DoubleTpe
  val tFloat: Type = FloatTpe
  val tBigDecimal: Type = BigDecimalTpe
  val tBoolean: Type = BooleanTpe
  val tJavaUtilDate: Type = of(classOf[java.util.Date])
  val tOptionWildcard: Type = wildcard(classOf[Option[_]])
  val tListWildcard: Type = wildcardAlias("scala.package", "List")
  val tSeqWildcard: Type = wildcardAlias("scala.package", "Seq")
  val tMapWildcardWildcard: Type = wildcardAlias("scala.Predef", "Map")
  val tAny: Type = AnyTpe
}

package com.openbankproject.commons.util

import scala.reflect.runtime.universe._
import com.openbankproject.commons.util.RuntimeTypes._

/**
 * The `Type` constants `code.bankconnectors.ConnectorEndpoints` (obp-api) dispatches on.
 *
 * Each one is built with `RuntimeTypes` rather than `typeOf[T]`, because `typeOf` needs the
 * Scala 2 compiler to synthesise a `TypeTag`, and Scala 3 does not. `RuntimeTypes` builds the same
 * `Type` from a class or a name, so this file compiles under both compilers.
 */
object ConnectorEndpointsTypes {

  val tString: Type = StringTpe
  val tInt: Type = IntTpe
  val tBigDecimal: Type = BigDecimalTpe
  val tBoolean: Type = BooleanTpe
  val tListWildcard: Type = wildcardAlias("scala.package", "List")
  val tSetWildcard: Type = wildcardAlias("scala.Predef", "Set")
  val tArrayWildcard: Type = ArrayWildcardTpe
  val tOptionWildcard: Type = wildcard(classOf[Option[_]])
}

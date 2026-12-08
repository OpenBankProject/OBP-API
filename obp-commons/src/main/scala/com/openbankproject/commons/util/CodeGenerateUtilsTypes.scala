package com.openbankproject.commons.util

import com.openbankproject.commons.dto.CustomerAndAttribute
import com.openbankproject.commons.model.enums.StrongCustomerAuthentication
import com.openbankproject.commons.model.{CardAction, CardReplacementReason, InboundAdapterCallContext, OutboundAdapterCallContext, PinResetReason, Status}

import java.util.Date
import scala.reflect.runtime.universe._
import com.openbankproject.commons.util.RuntimeTypes._

/**
 * The `Type` constants `code.api.util.CodeGenerateUtils` (obp-api) dispatches on.
 *
 * Each one is built with `RuntimeTypes` rather than `typeOf[T]`, because `typeOf` needs the
 * Scala 2 compiler to synthesise a `TypeTag`, and Scala 3 does not. `RuntimeTypes` builds the same
 * `Type` from a class or a name, so this file compiles under both compilers.
 */
object CodeGenerateUtilsTypes {

  val tOutboundAdapterCallContext: Type = of(classOf[OutboundAdapterCallContext])
  val tInboundAdapterCallContext: Type = of(classOf[InboundAdapterCallContext])
  val tStatus: Type = of(classOf[Status])
  val tString: Type = StringTpe
  val tListCustomerAndAttribute: Type = appliedAlias("scala.package", "List", of(classOf[CustomerAndAttribute]))
  val tCardAction: Type = of(classOf[CardAction])
  val tCardReplacementReason: Type = of(classOf[CardReplacementReason])
  val tPinResetReason: Type = of(classOf[PinResetReason])
  val tStrongCustomerAuthenticationValue: Type = memberOf(StrongCustomerAuthentication, "Value")
  val tEnumValue: Type = of(classOf[EnumValue])
  val tDate: Type = of(classOf[Date])
  val tBigDecimal: Type = BigDecimalTpe
  val tBigInt: Type = BigIntTpe
  val tInt: Type = IntTpe
  val tJavaInteger: Type = of(classOf[java.lang.Integer])
  val tLong: Type = LongTpe
  val tJavaLong: Type = of(classOf[java.lang.Long])
  val tFloat: Type = FloatTpe
  val tJavaFloat: Type = of(classOf[java.lang.Float])
  val tDouble: Type = DoubleTpe
  val tJavaDouble: Type = of(classOf[java.lang.Double])
  val tBoolean: Type = BooleanTpe
  val tJavaBoolean: Type = of(classOf[java.lang.Boolean])
  val tOptionWildcard: Type = wildcard(classOf[Option[_]])
  val tMapStringListString: Type = appliedAlias("scala.Predef", "Map", StringTpe, appliedAlias("scala.package", "List", StringTpe))
}

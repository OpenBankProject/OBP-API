package com.openbankproject.commons.util

import com.openbankproject.commons.model._

import scala.reflect.runtime.universe._
import com.openbankproject.commons.util.RuntimeTypes._

/**
 * The `Type` constants `code.bankconnectors.rest.RestConnector_vMar2019.convertId` dispatches on.
 *
 * Each one is built with `RuntimeTypes` rather than `typeOf[T]`, because `typeOf` needs the
 * Scala 2 compiler to synthesise a `TypeTag`, and Scala 3 does not. `RuntimeTypes` builds the same
 * `Type` from a class or a name, so this file compiles under both compilers.
 */
object RestConnectorTypes {

  val tString: Type = StringTpe
  val tCustomerId: Type = of(classOf[CustomerId])
  val tCustomer: Type = of(classOf[Customer])
  val tAccountId: Type = of(classOf[AccountId])
  val tCoreAccount: Type = of(classOf[CoreAccount])
  val tAccountBalance: Type = of(classOf[AccountBalance])
  val tAccountHeld: Type = of(classOf[AccountHeld])
}

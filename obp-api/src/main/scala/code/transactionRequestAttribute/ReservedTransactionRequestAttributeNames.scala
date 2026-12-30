package code.transactionRequestAttribute

import code.api.RequestHeader
import code.api.util.CallContext
import code.api.util.ErrorMessages.TransactionRequestAttributeNameReserved
import code.util.Helper
import net.liftweb.common.Box

import scala.concurrent.Future

/**
 * The Transaction Request Attribute names that only OBP itself writes, because OBP later trusts their values.
 * Every endpoint that stores a name chosen by its caller calls `refuse` first, in any API version.
 * Add a name here when OBP starts to write an attribute it will trust.
 */
object ReservedTransactionRequestAttributeNames {

  // the return addresses of a Berlin Group payment
  val names: List[String] = List(RequestHeader.`TPP-Redirect-URI`, RequestHeader.`TPP-Nok-Redirect-URI`)

  // what Open Corridor records about a payment
  val prefixes: List[String] = List("open_corridor_")

  // capitals and spaces around a name make no difference
  def isReserved(name: String): Boolean = {
    val plain = Option(name).getOrElse("").trim.toLowerCase
    names.exists(_.toLowerCase == plain) || prefixes.exists(plain.startsWith)
  }

  // fails the request when a caller chose one of these names
  def refuse(chosenNames: List[String], callContext: Option[CallContext]): Future[Box[Unit]] =
    Helper.booleanToFuture(TransactionRequestAttributeNameReserved, 400, callContext) {
      !chosenNames.exists(isReserved)
    }
}

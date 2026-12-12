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

import code.api.util.NewStyle
import code.methodrouting.MethodRoutingCommons
import code.setup.{DefaultUsers, ServerSetupWithTestData}
import com.openbankproject.commons.model.{TransactionId, TransactionRequestId}
import net.liftweb.common.{Empty, Failure}
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._

/**
 * With connector=star, the connector that begins the cancellation of a payment is the one asked to carry it out.
 */
class ConfirmPaymentCancellationRoutingTest extends ServerSetupWithTestData with DefaultUsers {

  object ConfirmRouting extends Tag("ConfirmPaymentCancellationRouting")

  private val arguments: Array[(String, AnyRef)] = Array(
    "transactionRequestId" -> TransactionRequestId("payment"), "transactionId" -> TransactionId("transaction"),
    "challengeId" -> "challenge", "callContext" -> None)

  /** Stores a method routing; returns its id. */
  private def routed(methodName: String, connectorName: String): String =
    Await.result(NewStyle.function.createOrUpdateMethodRouting(
      MethodRoutingCommons(methodName, connectorName, isBankIdExactMatch = false, bankIdPattern = None)), 20.seconds)
      .flatMap(_.methodRoutingId).openOrThrowException("could not store the method routing")

  Feature("the connector that confirmPaymentCancellation goes to") {

    Scenario("it is the one of cancelPaymentV400, unless the method has a routing of its own", ConfirmRouting) {
      val ofCancel = routed("cancelPaymentV400", "rest_vMar2019")
      val (routing, connectorName) = getConnectorNameAndMethodRouting("confirmPaymentCancellation", arguments)
      connectorName should equal("rest_vMar2019")
      // the URL and mappings of a routing belong to its own method
      routing should equal(Empty)

      val ofConfirm = routed("confirmPaymentCancellation", "stored_procedure_vDec2019")
      val (ownRouting, ownConnectorName) = getConnectorNameAndMethodRouting("confirmPaymentCancellation", arguments)
      ownConnectorName should equal("stored_procedure_vDec2019")
      ownRouting.map(_.methodName).openOr("none") should equal("confirmPaymentCancellation")

      // also takes them out of the cache, for the suites after this one
      List(ofCancel, ofConfirm).foreach(id => Await.result(NewStyle.function.deleteMethodRouting(id), 20.seconds))
    }

    Scenario("the mapped connector refuses a payment it does not have", ConfirmRouting) {
      val (answer, _) = Await.result(LocalMappedConnector.confirmPaymentCancellation(
        TransactionRequestId("no-such-payment"), TransactionId("none"), "challenge", None), 20.seconds)
      answer shouldBe a[Failure]
    }
  }
}

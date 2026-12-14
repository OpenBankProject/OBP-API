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

import code.api.util.CallContext
import code.bankconnectors.akka.AkkaConnector_vDec2018
import code.bankconnectors.grpc.GrpcConnector_vFeb2026
import code.bankconnectors.rest.RestConnector_vMar2019
import code.setup.ServerSetup
import com.alibaba.ttl.TransmittableThreadLocal
import com.openbankproject.commons.ExecutionContext.Implicits.global

import scala.concurrent.Await
import scala.concurrent.duration._
import scala.util.Success

/**
 * A request finds its database connection in a TransmittableThreadLocal. A connector used directly, not through the
 * star connector, is answered on a thread of its own client, so it has to bring those values back for the work that
 * follows. Otherwise that work uses another connection and waits for the rows the request itself has locked.
 *
 * No server listens for these connectors here. A failed call comes back the same way as an answer.
 */
class RemoteConnectorThreadLocalsTest extends ServerSetup {

  private val carried = new TransmittableThreadLocal[String]()

  // The REST connector needs a logged-in user when it is given a CallContext, and the Akka connector needs a CallContext.
  private val connectors: List[(String, Connector, Option[CallContext])] = List(
    ("rest_vMar2019", RestConnector_vMar2019, None),
    ("grpc_vFeb2026", GrpcConnector_vFeb2026, None),
    ("akka_vDec2018", AkkaConnector_vDec2018, Some(CallContext())))

  Feature("The thread-local values of a request after a call to a remote connector") {
    connectors.foreach { case (name, connector, callContext) =>
      Scenario(s"$name gives them back to the work that follows the call") {
        // The first call starts the client's threads. Started later, they would inherit the value set below.
        Await.ready(connector.getBanks(callContext), 90.seconds)
        carried.set("request")
        try {
          val seenAfterwards = connector.getBanks(callContext).transform(_ => Success(carried.get()))
          Await.result(seenAfterwards, 90.seconds) shouldBe "request"
        } finally carried.remove()
      }
    }
  }
}

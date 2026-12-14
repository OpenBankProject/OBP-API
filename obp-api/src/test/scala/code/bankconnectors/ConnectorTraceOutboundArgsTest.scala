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

import code.setup.ServerSetupWithTestData
import org.scalatest.Tag

/**
 * Checks what a connector trace records of a call's outbound arguments: everything except the
 * CallContext, but nothing at all for calls that carry passwords or one-time passcodes.
 */
class ConnectorTraceOutboundArgsTest extends ServerSetupWithTestData {

  object ConnectorTraceOutboundArgs extends Tag("ConnectorTraceOutboundArgs")

  private def connectorMethod(name: String) =
    classOf[Connector].getMethods.find(_.getName == name).get

  Feature("Connector traces leave out secrets") {

    Scenario("a password given to checkExternalUserCredentials is not recorded", ConnectorTraceOutboundArgs) {
      val outbound = serializeOutboundArgs(connectorMethod("checkExternalUserCredentials"),
        Array[AnyRef]("alice", "secret-password", None))
      outbound should equal("(not recorded)")
    }

    Scenario("a consent passcode sent by sendCustomerNotification is not recorded", ConnectorTraceOutboundArgs) {
      val method = connectorMethod("sendCustomerNotification")
      val args = Array.fill[AnyRef](method.getParameterCount)("Your consent challenge : 123456")
      serializeOutboundArgs(method, args) should equal("(not recorded)")
    }

    Scenario("an answer given to validateChallengeAnswerV2 is not recorded", ConnectorTraceOutboundArgs) {
      val method = connectorMethod("validateChallengeAnswerV2")
      val args = Array.fill[AnyRef](method.getParameterCount)("123456")
      serializeOutboundArgs(method, args) should equal("(not recorded)")
    }

    Scenario("the arguments of other calls are still recorded", ConnectorTraceOutboundArgs) {
      val outbound = serializeOutboundArgs(connectorMethod("checkExternalUserExists"),
        Array[AnyRef]("alice", None))
      outbound should include("alice")
    }
  }
}

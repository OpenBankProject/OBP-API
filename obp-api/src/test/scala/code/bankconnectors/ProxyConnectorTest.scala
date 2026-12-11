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
import com.openbankproject.commons.model.Bank
import net.liftweb.common.{Box, Full}
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._

/**
 * Covers `ConnectorUtils.proxyConnector`, registered as the "proxy" connector.
 *
 * Its own comment says it exists for unit tests, yet nothing referenced it: neither the string
 * "proxy" nor `proxyConnector` appeared anywhere under src/test, and no props file selects it. It
 * is a generated proxy over the `Connector` trait, so a change of proxy library rewrites it
 * wholesale with nothing to catch a mistake. These scenarios pin the four behaviours that a
 * rewrite can silently get wrong.
 *
 * The no-argument scenarios matter because of how the argument array arrives. cglib passed an
 * empty array for a method that declares no parameters; byte-buddy's InvocationHandlerAdapter
 * passes null, following `java.lang.reflect.Proxy`. This interceptor forwards with
 * `method.invoke(LocalMappedConnector, args: _*)`, which survives that - it compiles to Java
 * varargs and Method.invoke reads a null array as no arguments - so what these scenarios pin is
 * that the forwarding keeps working, not that the array is non-null. A handler that instead treats
 * `args` as a collection does not survive it; see ConnectorProxy for the one that did not.
 */
class ProxyConnectorTest extends ServerSetupWithTestData {

  object ProxyConnectorTag extends Tag("ProxyConnector")

  private lazy val proxy: Connector = Connector.getConnectorInstance("proxy")

  private def bankIdsOf(result: Box[(List[Bank], Option[code.api.util.CallContext])]): List[String] =
    result.map(_._1.map(_.bankId.value).sorted).getOrElse(Nil)

  feature("The proxy connector delegates to LocalMappedConnector") {

    scenario("it is registered under the name proxy and is a distinct instance", ProxyConnectorTag) {
      proxy shouldBe a[Connector]
      // A proxy, not the delegate handed back under another name.
      proxy should not be theSameInstanceAs(LocalMappedConnector)
    }

    scenario("a method that takes no arguments reaches the delegate", ProxyConnectorTag) {
      // callableMethods has an empty parameter list, so this is the call that receives null args.
      proxy.callableMethods should equal(LocalMappedConnector.callableMethods)
    }

    scenario("a $default$ accessor returns the delegate's default value", ProxyConnectorTag) {
      // Synthetic default-argument accessors are also no-argument methods, and the interceptor
      // gives them a branch of their own: their results must be passed through untouched rather
      // than run through the InBound field stripping.
      val accessor = classOf[Connector].getMethod("checkBankAccountExists$default$3")
      accessor.invoke(proxy) should equal(None)
    }

    scenario("a method whose result has an InBound DTO is delegated and its payload survives", ProxyConnectorTag) {
      // getBanks returns Future[Box[(List[Bank], Option[CallContext])]], so this walks the whole
      // result-unwrapping chain in deleteIgnoreFieldValue: Future, then Full of a tuple. An
      // InBoundGetBanks class exists, so the stripping branch runs rather than the pass-through.
      val viaProxy = Await.result(proxy.getBanks(None), 30.seconds)
      val direct = Await.result(LocalMappedConnector.getBanks(None), 30.seconds)

      viaProxy shouldBe a[Full[_]]
      // The point of the proxy is to drop fields the InBound DTO marks as ignored, so the two
      // results are not required to be equal - but the banks themselves must all still be there.
      bankIdsOf(viaProxy) should equal(bankIdsOf(direct))
      bankIdsOf(viaProxy) should not be empty
    }

    scenario("its methods keep the generic return types of Connector", ProxyConnectorTag) {
      // The star connector reads the return type of the method the routed connector declares, to
      // know which required fields to check. For a generated proxy that is the proxy's own method,
      // so it must keep the type arguments: a bare Future would leave nothing to check.
      val method = proxy.getClass.getMethod("getBanks", classOf[Option[_]])
      method.getGenericReturnType.getTypeName should equal(classOf[Connector].getMethod("getBanks", classOf[Option[_]]).getGenericReturnType.getTypeName)
    }
  }
}

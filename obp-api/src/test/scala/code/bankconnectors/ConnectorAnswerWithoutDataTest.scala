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

import code.api.util.ErrorMessages.ProductNotFoundByProductCode
import code.api.util.{CallContext, Consent}
import code.api.v5_1_0.V510ServerSetup
import com.openbankproject.commons.dto.{InBoundGetProduct, InBoundGetProducts, InBoundTrait}
import com.openbankproject.commons.model.ProductCommons
import net.liftweb.common.{Box, Empty, Full, ParamFailure}

import java.lang.reflect.{InvocationHandler, InvocationTargetException, Method, Proxy}
import scala.concurrent.Future

/**
 * An adapter that has nothing for a request can answer without an error and with `"data": null`. That is
 * "nothing found", so the endpoint gives its own not-found error.
 */
class ConnectorAnswerWithoutDataTest extends V510ServerSetup {

  private object Reader extends Connector {
    def read[T](inBound: Box[InBoundTrait[T]]): Box[T] = convertToTuple[T](None)(inBound)._1
  }

  private val product =
    """{"bankId": {"value": "bank-1"}, "code": {"value": "P1"}, "parentProductCode": {"value": ""}, "name": "Loan",
      | "category": "", "family": "", "superFamily": "", "moreInfoUrl": "", "termsAndConditionsUrl": "", "details": "",
      | "description": "", "meta": {"license": {"id": "1", "name": "L"}}}""".stripMargin
  private def answer(data: String, errorCode: String = "") =
    s"""{"inboundAdapterCallContext": {"correlationId": "c1"},
       | "status": {"errorCode": "$errorCode", "backendMessages": []}, "data": $data}""".stripMargin
  private def readProduct(json: String): Box[ProductCommons] =
    Reader.read(Connector.extractAdapterResponse[InBoundGetProduct](json, Empty, "obp_get_product"))

  Feature("Reading an adapter's answer without an error") {

    Scenario("no data for one object is an empty result") {
      readProduct(answer("null")) should equal(Empty)
    }

    Scenario("no data for a list is an empty list") {
      Reader.read(Connector.extractAdapterResponse[InBoundGetProducts](answer("null"), Empty, "obp_get_products")) should equal(Full(Nil))
    }

    Scenario("data is passed on") {
      readProduct(answer(product)).map(_.code.value) should equal(Full("P1"))
    }

    Scenario("an error status is a failure with its code") {
      readProduct(answer("null", "404")) match {
        case ParamFailure(message, _, _, failure: code.api.APIFailure) =>
          message should include("Status.errorCode: 404")
          failure.responseCode should equal(404)
        case other => fail(s"expected a failure, got $other")
      }
    }

    Scenario("no answer at all stays empty") {
      Reader.read[ProductCommons](Empty) should equal(Empty)
    }
  }

  Feature("An endpoint whose adapter has nothing for the request") {

    Scenario("answers its own not-found error") {
      val original = Connector.connector.vend
      val handler = new InvocationHandler {
        override def invoke(proxy: AnyRef, method: Method, args: Array[AnyRef]): AnyRef =
          if (method.getName == "getProduct")
            Future.successful((readProduct(answer("null")), args.last.asInstanceOf[Option[CallContext]]))
          else try method.invoke(original, Option(args).getOrElse(Array.empty[AnyRef]): _*)
          catch { case e: InvocationTargetException => throw e.getCause }
      }
      Connector.connector.default.set(Proxy
        .newProxyInstance(classOf[Connector].getClassLoader, Array(classOf[Connector]), handler).asInstanceOf[Connector])
      try {
        val response = makeGetRequest((baseRequest / "obp" / "v6.0.0" / "banks" / testBankId1.value / "products" / "P404").GET)
        response.code should equal(404)
        response.body.toString should include(ProductNotFoundByProductCode)
      } finally Connector.connector.default.set(original)
    }
  }

  Feature("The text of a failed connector call") {

    Scenario("holds the adapter's message and nothing about OBP-API's classes") {
      val text = Consent.handleBox(readProduct(answer("null", "404")))
      text should include("Status.errorCode: 404")
      text should not include "APIFailure"
    }
  }
}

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

package code.connector

import code.api.util.{CallContext, OBPQueryParam}
import code.api.v5_1_0.V510ServerSetup
import code.bankconnectors.Connector
import com.github.dwickern.macros.NameOf
import com.openbankproject.commons.model.OutboundAdapterCallContext
import com.openbankproject.commons.util.{ReflectUtils, ScalaSource}
import com.openbankproject.commons.util.ScalaSource.{SourceMember, SourceType}
import org.scalatest.Tag

import scala.collection.immutable.List
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

class ConnectorTest extends V510ServerSetup {
  object ConnectorTestTag extends Tag(NameOf.nameOfType[ConnectorTest])

  object WrongOutBoundType {
    // A type as the class it stands for and the classes of its type arguments. Read from TASTy, so
    // Option[Int] keeps its Int, and an alias such as StrongCustomerAuthentication.SCA stands for its class.
    private def shape(tp: SourceType): String =
      if (tp.args.isEmpty) tp.className else tp.args.map(shape).mkString(s"${tp.className}[", ",", "]")

    private val ccShape = "scala.Option[code.api.util.CallContext]"
    private val queryParamsShape = "scala.collection.immutable.List[code.api.util.OBPQueryParam]"
    private val outBoundAdapterCcShape = "com.openbankproject.commons.model.OutboundAdapterCallContext"

    /** The OutBound class of a connector method whose parameters it does not match. */
    def unapply(method: SourceMember): Option[Class[_]] =
      ReflectUtils.forClassOption(s"com.openbankproject.commons.dto.OutBound${method.name.capitalize}").filter { outBoundClass =>
        val methodParams = method.parameterLists.headOption.getOrElse(Nil).map { case (name, tp) => name -> shape(tp) }
        val expected = methodParams.flatMap {
          case (_, `ccShape`) => List("outboundAdapterCallContext" -> outBoundAdapterCcShape)
          case (_, `queryParamsShape`) =>
            List("limit" -> "scala.Int", "offset" -> "scala.Int", "fromDate" -> "java.lang.String", "toDate" -> "java.lang.String")
          case other => List(other)
        }.toMap
        val outBoundParams = ScalaSource.sourceConstructorParameters(outBoundClass).getOrElse(Nil)
          .map { case (name, tp) => name -> shape(tp) }.toMap
        outBoundParams != expected
      }
  }

  Feature("Make sure connector follow the obp general rules ") {
    Scenario("OutBound case class should have the same param name with connector method", ConnectorTestTag) {
      val connectorMethods = ScalaSource.sourceMembers(classOf[Connector], expandAliases = true).getOrElse(Nil).filter(_.isDef)
      connectorMethods should not be empty
      val wrongOutboundTypes = connectorMethods collect {
        case WrongOutBoundType(outBoundClass) => outBoundClass.getName
      }

      wrongOutboundTypes shouldBe empty
    }
    
    Scenario("all connector methods should have the callContext parameter", ConnectorTestTag){
      val mappedConnectorObject = Connector.nameToConnector.get("mapped")

      val allConnectorMethods = mappedConnectorObject.map(_.callableMethods)
      val noCallcontextMethods: Option[Map[String, java.lang.reflect.Method]] = allConnectorMethods.map(_.filterNot(_._2.getParameters.exists(_.getName.contains("callContext"))))
      val noCallcontextMethodsNames = noCallcontextMethods.map(_.keys.toList).getOrElse(Nil)
        .filterNot(_=="equals")
        .filterNot(_=="==")
        .filterNot(_=="!=")
      println(noCallcontextMethodsNames.mkString("\n"))
      noCallcontextMethodsNames.size should be(0)
    }
    
    Scenario("all connector methods should return Future ", ConnectorTestTag){
      val mappedConnectorObject = Connector.nameToConnector.get("mapped")

      val allConnectorMethods = mappedConnectorObject.map(_.callableMethods)
      val wrongReturnTypeMethods= allConnectorMethods.map(_.map(_._2.getGenericReturnType.getTypeName)).toList.flatten
        .filterNot(_.contains("OBPReturnType"))
        .filterNot(_.contains("Future"))
      println(wrongReturnTypeMethods.mkString("\n"))
//      wrongReturnTypeMethods.size should be(0)
    }
    
  }
}

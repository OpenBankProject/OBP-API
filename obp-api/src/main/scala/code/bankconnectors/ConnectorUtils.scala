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

import org.json4s._
import code.api.util.{CallContext, CustomJsonFormats, OBPQueryParam, OptionalFieldSerializer}
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.dto.{InBoundTrait, OutInBoundTransfer}
import com.openbankproject.commons.model.TopicTrait
import com.openbankproject.commons.util.ReflectUtils
import net.liftweb.common.Full
import com.openbankproject.commons.util.json
import org.json4s.JsonDSL._
import org.json4s.{Formats, JObject, JValue}
import org.apache.commons.lang3.StringUtils
import java.lang.reflect.{InvocationHandler, Method}
import scala.concurrent.Future
import scala.reflect.ManifestFactory
import scala.reflect.runtime.universe

object ConnectorUtils {
  
  lazy val proxyConnector: Connector = {
    val excludeProxyMethods = Set("getDynamicEndpoints", "dynamicEntityProcess", "setAccountHolder", "updateUserAccountViewsOld")

    val intercept: InvocationHandler = new InvocationHandler {
      override def invoke(proxy: AnyRef, method: Method, args: Array[AnyRef]): AnyRef = {
        val originResult: AnyRef = method.invoke(LocalMappedConnector, args: _*)

        val methodName = method.getName
        val inBoundType: Option[Class[_]] = ReflectUtils.forClassOption(s"com.openbankproject.commons.dto.InBound${methodName.capitalize}")
        if (!methodName.contains("$default$") && inBoundType.isDefined && !excludeProxyMethods.contains(methodName)) {
          deleteIgnoreFieldValue(originResult, inBoundType.orNull).asInstanceOf[AnyRef]
        } else {
          originResult
        }
      }
    }
    ConnectorProxy.create(intercept)
  }

  private def deleteIgnoreFieldValue(obj: Any, inBoundClass: Class[_]): Any = obj match {
    case x: Future[_] => x.map(deleteIgnoreFieldValue(_, inBoundClass))
    case x @(Full(v), _: Option[CallContext]) => x.copy(_1 = Full(deleteIgnoreFields(v, inBoundClass)))
    case x @(v, _: Option[CallContext]) => x.copy(_1 = deleteIgnoreFields(v, inBoundClass))
    case Full((v, cc: Option[CallContext])) => Full(deleteIgnoreFields(v, inBoundClass) -> cc)
    case Full(v) => Full(deleteIgnoreFields(v, inBoundClass))
    case v => deleteIgnoreFields(v, inBoundClass)
  }

  private def deleteIgnoreFields(obj: Any, inBoundClass:  Class[_]): Any = {
    implicit val formats: Formats = LocalMappedConnector.formats
    def processIgnoreFields(fields: List[String]): List[String] = fields.collect {
      case x if x.startsWith("data.") => StringUtils.substringAfter(x, "data.")
    }
    val zson = OptionalFieldSerializer.toIgnoreFieldJson(obj, ReflectUtils.classToType(inBoundClass), processIgnoreFields)

    val jObj: JValue = "data" -> zson

    val mainFest = ManifestFactory.classType[InBoundTrait[Any]](inBoundClass)
    jObj.extract[InBoundTrait[Any]](formats, mainFest).data
  }

}

object LocalMappedOutInBoundTransfer extends OutInBoundTransfer {
  private val ConnectorMethodRegex = "(?i)OutBound(.)(.+)".r
  private lazy val connector: Connector = LocalMappedConnector
  private val queryParamType = universe.typeOf[List[OBPQueryParam]]
  private val callContextType = universe.typeOf[Option[CallContext]]
  private implicit val formats: org.json4s.Formats = CustomJsonFormats.nullTolerateFormats

  override def transfer(outbound: TopicTrait): Future[InBoundTrait[_]] = {
    val connectorMethod: String = outbound.getClass.getSimpleName match {
      case ConnectorMethodRegex(x, y) => s"${x.toLowerCase()}$y"
      case x => x
    }
    val clazz = Class.forName(s"com.openbankproject.commons.dto.InBound${connectorMethod.capitalize}")
    implicit val inboundMainFest: Manifest[InBoundTrait[_]] = ManifestFactory.classType[InBoundTrait[_]](clazz)

    connector.callableMethods.get(connectorMethod) match {
      case None => Future.failed(new IllegalArgumentException(s"Outbound instance $outbound have no corresponding method in the ${connector.getClass.getSimpleName}"))
      case Some(method) =>
        val nameToValue = outbound.nameToValue.toMap
        val argNameToType: List[(String, universe.Type)] = method.paramLists.head.map(it => it.name.decodedName.toString.trim -> it.info)
        val connectorMethodArgs: List[Any] = argNameToType collect {
          case (_, tp) if tp <:< callContextType => None // For connector method parameter `callContext: Option[CallContext]`, just pass None
          case (_, tp) if tp <:< queryParamType =>
            val limit = nameToValue("limit").asInstanceOf[Int]
            val offset = nameToValue("offset").asInstanceOf[Int]
            val fromDate = nameToValue("fromDate").asInstanceOf[String]
            val toDate = nameToValue("toDate").asInstanceOf[String]
            val queryParams: List[OBPQueryParam] = OBPQueryParam.toOBPQueryParams(limit, offset, fromDate, toDate)
            queryParams
          case (name, _) => nameToValue(name)
        }

        val connectorResult = ReflectUtils.invokeMethod(connector, method, connectorMethodArgs: _*)
        val futureResult: Future[InBoundTrait[_]] = transferConnectorResult(connectorResult)
        futureResult
    }
  }

  private def transferConnectorResult(any: Any)(implicit inboundMainFest: Manifest[InBoundTrait[_]]): Future[InBoundTrait[_]] = any match {
    case x: Future[_] => x.map { it =>
      val dataJson = json.Extraction.decompose(getData(it))
      val inboundJson: JObject = "data" -> dataJson
      inboundJson.extract[InBoundTrait[_]](formats, inboundMainFest)
    }
    case x =>
      Future{
        val dataJson = json.Extraction.decompose(getData(x))
        val inboundJson: JObject = "data" -> dataJson
        inboundJson.extract[InBoundTrait[_]](formats, inboundMainFest)
      }
  }
  // connector methods return different type value, this method just extract value for InboundXX#data
  private def getData(any: Any): Any = any match {
    case (Full(v), _: Option[CallContext]) => v
    case (v, _: Option[CallContext]) => v
    case Full((v, _: Option[CallContext])) => v
    case Full(v) => v
    case v => v
  }
}

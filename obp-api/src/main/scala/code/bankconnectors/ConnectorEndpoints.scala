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

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.APIFailureNewStyle
import code.api.util.APIUtil._
import code.api.util.NewStyle.HttpCode
import code.api.util.{APIUtil, ApiRole, CallContext, CustomJsonFormats, NewStyle, OBPQueryParam}
import code.bankconnectors.rest.RestConnector_vMar2019
import code.util.Helper
import com.openbankproject.commons.model._
import com.openbankproject.commons.util.{JavaReflectUtils, JavaTypes}
import net.liftweb.common.{Box, Empty, Failure, Full}
import com.github.dwickern.macros.NameOf.nameOf
import org.json4s.JValue
import org.json4s.JsonAST.JNothing
import org.apache.commons.lang3.StringUtils

import cats.data.OptionT
import cats.effect.IO
import code.api.util.ErrorMessages.{InvalidConnectorMethodName, InvalidJsonFormat}
import code.api.util.http4s.Http4sRequestAttributes.EndpointHelpers
import code.api.util.http4s.{ErrorResponseConverter, Http4sCallContextBuilder, Http4sRequestAttributes, RequestScopeConnection}
import org.http4s.{HttpRoutes, Method, Request, Response}

import java.lang.reflect.InvocationTargetException
import scala.annotation.tailrec
import com.openbankproject.commons.ExecutionContext.Implicits.global
import scala.concurrent.Future
import scala.language.postfixOps
import scala.reflect.{ManifestFactory, NameTransformer}
import scala.util.Try

/**
 * `POST /connector/METHOD_NAME` calls one method of a connector directly.
 *
 * The body is the OutBound message of that method (for example `OutBoundGetBank` for `getBank`), and the
 * response holds what the connector returned, under `data`. Adapter developers use it to test one connector
 * method at a time, without going through an API endpoint.
 *
 * The route exists only while the `connector.name.export.as.endpoints` prop names a connector. The caller
 * must be logged in and hold the `CanGetConnectorEndpoint` role. A request for a method the connector does
 * not have, or a body that lacks a field the method needs, is not answered here and gets the usual 404.
 * Only POST is served.
 *
 * Every method of the connector can be called, including the ones that write data or move money, and the
 * call skips the checks the API endpoints make. Set the prop only on a development or test instance.
 */
object ConnectorEndpoints {

  val exportPropName = "connector.name.export.as.endpoints"

  /** The connector whose methods are exported, when the prop is set. */
  def exportedConnectorName: Box[String] = APIUtil.getPropsValue(exportPropName)

  /**
   * Checked once at startup. With `connector=star` the exported connector must be one of the types in
   * `starConnector_supported_types`; with any other connector it must be that connector (or `mapped`).
   */
  def validateExportedConnectorName(): Unit = exportedConnectorName.foreach { connectorName =>
    code.api.Constant.CONNECTOR match {
      case Full("star") =>
        val starConnectorTypes = APIUtil.getPropsValue("starConnector_supported_types", "mapped")
          .trim
          .split("""\s*,\s*""")
        val allSupportedConnectors: List[String] = Connector.nameToConnector.keys.toList
          .filter(it => starConnectorTypes.exists(it.startsWith(_)))
        assert(allSupportedConnectors.contains(connectorName),
          s"$exportPropName=$connectorName, this value should be one of ${allSupportedConnectors.mkString(",")}")
      case _ if connectorName == "mapped" =>
        ()
      case connector =>
        assert(connector == Full(connectorName),
          s"When 'connector=${connector.openOr("")}', this props must be: $exportPropName=${connector.openOr("")}, but current it is $connectorName")
    }
  }

  /** Wired into `Http4sApp.baseServices`. The prop is read on each request, so tests can switch it. */
  lazy val routes: HttpRoutes[IO] = HttpRoutes[IO] { req =>
    req.uri.path.segments.map(_.decoded()).toList match {
      case "connector" :: methodName :: Nil
        if req.method == Method.POST && exportedConnectorName.isDefined && methodName.nonEmpty =>
        OptionT(Http4sCallContextBuilder.fromRequest(req, apiVersion = "").flatMap { cc =>
          cc.httpBody.filter(_.trim.nonEmpty) match {
            // No body: the route does not apply, as before.
            case None => IO.pure(Option.empty[Response[IO]])
            case Some(rawBody) =>
              Try(com.openbankproject.commons.util.JsonAliases.parse(rawBody)).toOption match {
                case None =>
                  ErrorResponseConverter.createErrorResponse(400, s"$InvalidJsonFormat The request body is not valid JSON.", cc).map(Some(_))
                case Some(json) =>
                  val connector = exportedConnector(exportedConnectorName.openOr("mapped"))
                  connector.getMethod(methodName, json) match {
                    case None => IO.pure(Option.empty[Response[IO]])
                    case Some(connectorMethod) =>
                      val reqWithCc = req.withAttribute(Http4sRequestAttributes.callContextKey, cc)
                      val io = EndpointHelpers.executeAndRespond(reqWithCc) { callContext =>
                        callConnectorMethod(connector, methodName, connectorMethod, json, callContext)
                      }
                      (resolveCallerOutsideTheTransaction(cc) *> RequestScopeConnection.withBusinessDBTransaction(io)).map(Some(_))
                  }
              }
          }
        })
      case _ => OptionT.none[IO, Response[IO]]
    }
  }

  /**
   * Authenticating a consent request writes the consent's user and Roles. Done before the write
   * transaction opens, those writes are committed when the Role check reads them. Same as
   * Http4sDynamicEntity and ResourceDocMiddleware; the outcome is not used here.
   */
  private def resolveCallerOutsideTheTransaction(cc: CallContext): IO[Unit] =
    IO.fromFuture(IO(APIUtil.resolveCallerWithoutRateLimiting(cc))).attempt.void

  private def callConnectorMethod(connector: ExportedConnector, methodName: String, method: java.lang.reflect.Method, json: JValue, cc: CallContext): Future[Map[String, Any]] = {
    val className = outBoundClassName(methodName)
    for {
      case (Full(user), callContext) <- authenticatedAccess(cc)
      _ <- NewStyle.function.hasEntitlement("", user.userId, ApiRole.canGetConnectorEndpoint, callContext)
      outBoundType <- NewStyle.function.tryons(s"$InvalidConnectorMethodName There is no $className for the method $methodName.", 400, callContext) {
        Class.forName(className)
      }
      outBound <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the ${outBoundType.getSimpleName}.", 400, callContext) {
        extractOutBound(outBoundType, json)
      }
      paramValues: Seq[Any] = connector.getParamValues(outBound, method, callContext)
      // A connector that throws reports through the exception it threw, not the reflection wrapper.
      value = try connector.invokeMethod(method, paramValues: _*) catch {
        case e: InvocationTargetException if e.getCause != null => throw e.getCause
      }
      (boxedData, _) <- toStandardFuture(value)
      data = APIUtil.fullBoxOrException(boxedData ~> APIFailureNewStyle("", 400, callContext.map(_.toLight)))
    } yield {
      val inboundAdapterCallContextKey = StringUtils.uncapitalize(nameOf(InboundAdapterCallContext))
      val inboundAdapterCallContextValue = InboundAdapterCallContext(callContext.map(_.correlationId).getOrElse(""))
      Map(
        inboundAdapterCallContextKey -> inboundAdapterCallContextValue,
        "status" -> Status("", List(InboundStatusMessage("", "", "", ""))),
        "data" -> JavaReflectUtils.toValueObject(data)
      )
    }
  }

  def extractOBPQueryParams(outBound: AnyRef): Seq[OBPQueryParam] = {
    def member(name: String): Option[Any] =
      Try(outBound.getClass.getMethod(name)).toOption.filter(_.getParameterCount == 0).map(_.invoke(outBound))
    val limit = member(OBPQueryParam.LIMIT).map(_.toString)
    val offset = member(OBPQueryParam.OFFSET).map(_.toString)
    val fromDate = member(OBPQueryParam.FROM_DATE).map(_.asInstanceOf[String])
    val toDate = member(OBPQueryParam.TO_DATE).map(_.asInstanceOf[String])
    List(
      OBPQueryParam.toLimit(limit),
      OBPQueryParam.toOffset(offset),
      OBPQueryParam.toFromDate(fromDate),
      OBPQueryParam.toToDate(toDate)
    ).filter(_.isDefined).map(_.openOrThrowException("Impossible exception!"))
  }

  /**
   * The methods of one connector, found by Java reflection. Built once per connector name and cached, so the
   * exported connector follows the prop.
   *
   * Parameter names and generic types are read from the class file (the compiler records both), not from
   * Scala runtime reflection: that cannot read the Scala 3 pickles, reports every parameter as `x$1`, and
   * fails with a cyclic reference when it lists the members of a connector.
   */
  final class ExportedConnector(connector: Connector) {

    // Scala 3 forwards the methods a connector inherits from a trait through methods the compiler marks
    // bridge and synthetic, and erases their generic types, so a parameter is told apart by its name and its
    // erased class. The connectors name them the same everywhere, and getParamValues relies on that too.
    private def isCallContext(parameter: java.lang.reflect.Parameter): Boolean =
      parameter.getName == "callContext" && parameter.getType == classOf[Option[_]]

    private def isQueryParams(parameter: java.lang.reflect.Parameter): Boolean =
      parameter.getName == "queryParams" && classOf[scala.collection.Seq[_]].isAssignableFrom(parameter.getType)

    // (methodName, paramNames, method, allParamNames, fn: paramName => isOption)
    val allMethods: List[(String, List[String], java.lang.reflect.Method, List[String], String => Boolean)] =
      connector.getClass.getMethods.toList
        .filterNot(_.getName.contains("$"))
        // a method and its bridge have the same parameters: keep the method
        .groupBy(method => (method.getName, method.getParameterTypes.toList.map(_.getName)))
        .toList
        // in a stable order, so getMethod picks the same overload on every start
        .sortBy { case ((name, parameterTypes), _) => (name, parameterTypes.size, parameterTypes.mkString(",")) }
        .map { case (_, sameSignature) => sameSignature.find(!_.isBridge).getOrElse(sameSignature.head) }
        .map { method =>
          val allParams = method.getParameters.toList
          val allNames = allParams.map(_.getName)
          // names exclude callContext and queryParams
          val names = allParams.filterNot(p => isCallContext(p) || isQueryParams(p)).map(_.getName)
          val optionNames = allParams.filter(_.getType == classOf[Option[_]]).map(_.getName).toSet
          (method.getName, names, method, allNames, optionNames.contains _)
        }

    /** The method of that name whose parameters the body supplies; with overloads, the one with the most. */
    def getMethod(methodName: String, json: JValue): Option[java.lang.reflect.Method] = {
      allMethods.filter { quadruple =>
        val (mName, paramNames, _, _, isParamOption) = quadruple
        mName == methodName && paramNames.forall(paramName => isParamOption(paramName) || (json \ paramName) != JNothing)
      }
        .sortBy(_._2.size)
        .lastOption
        .map(_._3)
    }

    def getParamValues(outBound: AnyRef, method: java.lang.reflect.Method, optionCC: Option[CallContext]): Seq[Any] = {
      Helper.convertToId(outBound) // convert reference to customerId and accountId
      val paramNameToValue: Map[String, Any] = JavaReflectUtils.constructorArgs(outBound).toMap

      allMethods.find(_._3 == method)
        .map(_._4).get
        .map {
          case "queryParams" => extractOBPQueryParams(outBound)
          case "callContext" => optionCC
          case name => paramNameToValue(name)
        }
    }

    def invokeMethod(method: java.lang.reflect.Method, args: Any*): Any = {
      method.setAccessible(true)
      method.invoke(connector, args.map(_.asInstanceOf[AnyRef]): _*)
    }
  }

  private val exportedConnectors = scala.collection.concurrent.TrieMap.empty[String, ExportedConnector]

  def exportedConnector(connectorName: String): ExportedConnector =
    exportedConnectors.getOrElseUpdate(connectorName, new ExportedConnector(Connector.getConnectorInstance(connectorName)))

  def outBoundClassName(methodName: String): String = s"com.openbankproject.commons.dto.OutBound${methodName.capitalize}"

  /** Reads the body as the OutBound message of the method, the way the endpoint does. */
  def extractOutBound(outBoundType: Class[_], json: JValue): TopicTrait =
    json.extractAs[TopicTrait](CustomJsonFormats.nullTolerateFormats, ManifestFactory.classType[TopicTrait](outBoundType))

  @tailrec
  def toStandardFuture(obj: Any): Future[(Box[_], Option[CallContext])] = {
    obj match {
      case null => Future((Empty, None))
      case future: Future[_] => {
        future.map {value =>
          value match {
            case (_, _) => value.asInstanceOf[(Box[_], Option[CallContext])]
            case _ : Box[_] => {
              val boxedValue = value.asInstanceOf[Box[(_, Option[CallContext])]]
              (boxedValue.map(_._1), boxedValue.map(_._2).orElse(None).flatten)
            }
            case _ => throw new IllegalArgumentException(s"not supported type ${if (value == null) "null" else value.getClass.getName}")
          }
        }
        .map(Helper.convertToReference(_)) //convert customerId and AccountId to reference
      }
      case Full(data) => {
        data match {
          case _: (_, _) => toStandardFuture(Future(obj))
          case _ => {
            val fillCallContext = obj.asInstanceOf[Box[_]].map((_, None))
            toStandardFuture(Future(fillCallContext))
          }
        }
      }
      case failure: Failure => {
        Future((failure.asInstanceOf[Failure], None))
      }
      case Empty => {
        Future((Full(null), None))
      }
      case _ => Future((Full(obj), None))
    }
  }
}

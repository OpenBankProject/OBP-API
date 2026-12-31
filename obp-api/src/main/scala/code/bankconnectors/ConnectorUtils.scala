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
import code.api.util.{CallContext, OptionalFieldSerializer}
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.dto.InBoundTrait
import com.openbankproject.commons.util.{JavaReflectUtils, ReflectUtils, TypeShape}
import net.liftweb.common.{Box, Full}
import com.openbankproject.commons.util.json
import org.json4s.JsonDSL._
import org.json4s.{Formats, JValue}
import org.apache.commons.lang3.StringUtils
import java.lang.reflect.{InvocationHandler, Method}
import scala.concurrent.Future
import scala.reflect.ManifestFactory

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

  // A connector method returns (result, Option[CallContext]); the Option is not checked to hold a CallContext.
  private def deleteIgnoreFieldValue(obj: Any, inBoundClass: Class[_]): Any = obj match {
    case x: Future[_] => x.map(deleteIgnoreFieldValue(_, inBoundClass))
    case x @(Full(v), _: Option[CallContext] @unchecked) => x.copy(_1 = Full(deleteIgnoreFields(v, inBoundClass)))
    // An Empty or a Failure carries no payload to strip fields from. Sending it through
    // deleteIgnoreFields serializes the box itself and then tries to read it back as the DTO's
    // data type, which throws MappingException("Expected collection but got JObject(box_failure...")
    // - so a connector method that simply did not find the account raised an exception instead of
    // returning the box the caller was ready to handle.
    case x @(box: Box[_], _: Option[CallContext] @unchecked) => x.copy(_1 = box)
    case x @(v, _: Option[CallContext] @unchecked) => x.copy(_1 = deleteIgnoreFields(v, inBoundClass))
    case Full((v, cc: Option[CallContext] @unchecked)) => Full(deleteIgnoreFields(v, inBoundClass) -> cc)
    case Full(v) => Full(deleteIgnoreFields(v, inBoundClass))
    case box: Box[_] => box
    case v => deleteIgnoreFields(v, inBoundClass)
  }

  /**
   * Reshapes a connector result into the payload type its InBound DTO declares.
   *
   * The serialization below is json4s decompose, which writes a case class's CONSTRUCTOR
   * PARAMETERS and ignores its trait accessors. A row named after its columns - MappedBankAccount's
   * accountBalance / theAccountId, say - therefore produces JSON that BankAccountCommons cannot
   * read, and extraction fails with "No usable value for balance" rather than returning a partly
   * filled object. Converting first, through the same reflective sibling conversion the Converter
   * companions use, makes the JSON match by construction: toOther reads the trait accessors by the
   * target's parameter names.
   *
   * Anything without a usable sibling - a primitive, a type that is already the DTO's, an abstract
   * target - is passed through untouched, which is what happened to everything before.
   */
  private def toDeclaredPayloadType(obj: Any, inBoundClass: Class[_]): Any = {
    val dataType: Option[TypeShape] =
      TypeShape.constructorParameters(inBoundClass).collectFirst { case ("data", tp) => tp }

    // The collection cases come first on purpose: List and Option are themselves abstract classes,
    // so an isAbstract check placed above them would decline to convert every list payload - which
    // is most of them - and the whole thing would quietly do nothing.
    def convert(value: Any, tp: TypeShape): Any = value match {
      case null => null
      case list: List[_] if tp.args.nonEmpty =>
        list.map(item => convert(item, tp.arg(0)))
      case option: Option[_] if tp.args.nonEmpty =>
        option.map(item => convert(item, tp.arg(0)))
      case _ if !tp.known || tp.isAbstract => value
      case single =>
        scala.util.Try(JavaReflectUtils.toOther[Any](single, tp.clazz.asInstanceOf[Class[Any]])).getOrElse(single)
    }

    dataType.map(tp => convert(obj, tp)).getOrElse(obj)
  }

  private def deleteIgnoreFields(obj: Any, inBoundClass:  Class[_]): Any = {
    implicit val formats: Formats = LocalMappedConnector.formats
    def processIgnoreFields(fields: List[String]): List[String] = fields.collect {
      case x if x.startsWith("data.") => StringUtils.substringAfter(x, "data.")
    }
    val payload = toDeclaredPayloadType(obj, inBoundClass)
    val zson = OptionalFieldSerializer.toIgnoreFieldJson(payload, inBoundClass, processIgnoreFields)

    val jObj: JValue = "data" -> zson

    val mainFest = ManifestFactory.classType[InBoundTrait[Any]](inBoundClass)
    jObj.extract[InBoundTrait[Any]](formats, mainFest).data
  }

}

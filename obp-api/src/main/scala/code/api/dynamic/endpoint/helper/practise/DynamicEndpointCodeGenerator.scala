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

package code.api.dynamic.endpoint.helper.practise

import org.json4s._
import code.api.util.APIUtil.ResourceDoc
import code.api.v4_0_0.ResourceDocFragment
import com.google.common.base.CaseFormat
import com.openbankproject.commons.util.JsonUtils
import com.openbankproject.commons.util.json
import org.json4s.JsonAST.{JBool, JDouble, JInt, JString}
import org.json4s.{JArray, JObject, JValue}
import org.apache.commons.lang3.{ArrayUtils, StringUtils}

object DynamicEndpointCodeGenerator {

  def buildTemplate(fragment: ResourceDocFragment) = {
    val pathParamNames = ResourceDoc.findPathVariableNames(fragment.requestUrl)

    val pathVariables = if(ArrayUtils.isNotEmpty(pathParamNames)) {
      val variables = pathParamNames.map(it => s"""val ${CaseFormat.LOWER_UNDERSCORE.to(CaseFormat.LOWER_CAMEL, it)} = pathParams("$it")""")
        .mkString("\n    ")
      s"""    // get Path Parameters, example:
        |    // if the requestUrl of resourceDoc is /hello/banks/BANK_ID/world
        |    // the request path is /hello/banks/bank_x/world
        |    //pathParams.get("BANK_ID") will get Option("bank_x") value
        |    $variables
        |""".stripMargin
    } else ""

    val (requestBodyCaseClasses, responseBodyCaseClasses) = buildCaseClasses(fragment.exampleRequestBody, fragment.successResponseBody)

    def requestEntityExp(str:String) =
      s"""    val requestEntity = callContext.httpBody.filter(_.nonEmpty) match {
      |      case Some(rawBody) =>
      |        try {
      |          com.openbankproject.commons.util.JsonAliases.parse(rawBody).extract[$str]
      |        } catch {
      |          case e: MappingException =>
      |            return errorResponse(s"$$InvalidJsonFormat $${e.msg}")
      |        }
      |      case None =>
      |        return errorResponse(s"$$InvalidRequestPayload Current request has no payload")
      |    }
      |""".stripMargin

    val requestEntity = fragment.exampleRequestBody match {
      case Some(JBool(_)) => requestEntityExp("Boolean")
      case Some(JInt(_)) => requestEntityExp("Long")
      case Some(JDouble(_)) => requestEntityExp("Double")
      case Some(JString(s)) if StringUtils.isNotBlank(s) => requestEntityExp("String")
      case Some(JObject(_)) | Some(JArray(_)) => requestEntityExp("RequestRootJsonClass")
      case _ => ""
    }

    val responseEntity = fragment.successResponseBody match {
      case Some(JBool(_)) => "val responseBody: Boolean = null"
      case Some(JInt(_)) => "val responseBody: Long = null"
      case Some(JDouble(_)) => "val responseBody: Double = null"
      case Some(JString(_)) => "val responseBody: String = null"
      case Some(JObject(_)) | Some(JArray(_)) => "val responseBody:ResponseRootJsonClass = null"
      case _ => "val responseBody = null"
    }

    s"""
      |$requestBodyCaseClasses
      |
      |$responseBodyCaseClasses
      |
      |  // request method
      |  val requestMethod = "${fragment.requestVerb}"
      |  val requestUrl = "${fragment.requestUrl}"
      |
      |  // copy the whole method body as "dynamicResourceDoc" method body
      |  override protected def process(callContext: CallContext, request: Request[IO], pathParams: Map[String, String]): IO[Response[IO]] = {
      |    // please add import sentences here, those used by this method
      |
      |    val Some(resourceDoc) = callContext.resourceDocument
      |    // the request body is available as a String on the CallContext (read by Http4sCallContextBuilder)
      |    val hasRequestBody = callContext.httpBody.exists(_.nonEmpty)
      |
      |$pathVariables
      |
      |$requestEntity
      |
      |    // please add business logic here
      |    $responseEntity
      |    Future.successful {
      |      (responseBody, HttpCode.`200`(callContext.callContext))
      |    }
      |  }
      |""".stripMargin
  }

  def buildTemplate(requestVerb: String,
                    requestUrl: String,
                    exampleRequestBody: Option[String],
                    successResponseBody: Option[String]): String = {

    buildTemplate(
      ResourceDocFragment(requestVerb, requestUrl,
        exampleRequestBody.map(json.parse(_)),
        successResponseBody.map(json.parse(_))
      )
    )
  }

  /**
   *  also see @com.openbankproject.commons.util.JsonUtils#toCaseClasses 
   *  it will generate the following case class strings:
   *  
   * // all request case classes
   * // case class RequestRootJsonClass(name: String, age: Long)
   * // all response case classes
   * // case class ResponseRootJsonClass(person_id: String, name: String, age: Long)
   *
   * @param exampleRequestBody : Option[JValue]
   * @param successResponseBody: Option[JValue]
   * @return
   */
  def buildCaseClasses(exampleRequestBody: Option[JValue], successResponseBody: Option[JValue]): (String, String) = {
    val requestBodyCaseClasses = if(exampleRequestBody.exists(it => it.isInstanceOf[JObject] || it.isInstanceOf[JArray])) {
      val requestBody = exampleRequestBody.get // checked just above
      s"""  // all request case classes
         |  ${JsonUtils.toCaseClasses(requestBody, "Request")}
         |""".stripMargin
    } else ""

    val responseBodyCaseClasses = if(successResponseBody.exists(it => it.isInstanceOf[JObject] || it.isInstanceOf[JArray])) {
      val responseBody = successResponseBody.get // checked just above
      s"""  // all response case classes
         |  ${JsonUtils.toCaseClasses(responseBody, "Response")}
         |""".stripMargin
    } else ""

    (requestBodyCaseClasses, responseBodyCaseClasses)
  }

  /**
   *  by call this main method, you can create dynamic resource doc method body
   * @param args
   */
  def main(args: Array[String]): Unit = {

    val requestVerb = "POST"
    val requestUrl = "/person/PERSON_ID"

    val requestBody =
      """
        |{
        | "name": "Jhon",
        | "age": 11
        |}
        |""".stripMargin
    val responseBoy =
      """
        |{
        | "person_id": "person_id_value",
        | "name": "Jhon",
        | "age": 11
        |}
        |""".stripMargin

    val generatedCode = buildTemplate(requestVerb, requestUrl, Option(requestBody), Option(responseBoy))
    println(generatedCode)
  }
}

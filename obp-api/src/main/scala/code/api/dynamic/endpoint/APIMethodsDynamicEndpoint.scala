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

package code.api.dynamic.endpoint

import code.DynamicData.{DynamicData, DynamicDataProvider}
import code.api.dynamic.endpoint.helper.{DynamicEndpointHelper, MockResponseHolder}
import code.api.dynamic.endpoint.helper.MockResponseHolder
import code.api.dynamic.entity.helper.{DynamicEntityHelper, DynamicEntityInfo, EntityName}
import code.api.util.APIUtil._
import code.api.util.ErrorMessages._
import code.api.util.NewStyle.HttpCode
import code.api.util._
import code.endpointMapping.EndpointMappingCommons
import com.openbankproject.commons.model.enums.TransactionRequestTypes._
import code.util.Helper
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model._
import com.openbankproject.commons.model.enums.DynamicEntityOperation._
import com.openbankproject.commons.model.enums._
import com.openbankproject.commons.util.{ApiVersion, JsonUtils}
import net.liftweb.common._
import org.json4s.JsonAST.JValue
import org.json4s.JsonDSL._
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._
import net.liftweb.util.StringHelpers
import org.apache.commons.lang3.StringUtils

import scala.collection.immutable.List
import scala.collection.mutable.ArrayBuffer
import scala.concurrent.Future

trait APIMethodsDynamicEndpoint {

  val ImplementationsDynamicEndpoint = new ImplementationsDynamicEndpoint()

  class ImplementationsDynamicEndpoint {

    val implementedInApiVersion = ApiVersion.`dynamic-endpoint`

    private val staticResourceDocs = ArrayBuffer[ResourceDoc]()

    // createDynamicEntityDoc and updateDynamicEntityDoc are dynamic, So here dynamic create resourceDocs
    def resourceDocs = staticResourceDocs

    val apiRelations = ArrayBuffer[ApiRelation]()
    val codeContext = CodeContext(staticResourceDocs, apiRelations)

    private def unboxResult[T: Manifest](box: Box[T], entityName: String): T = {
      if (box.isInstanceOf[Failure]) {
        val failure = box.asInstanceOf[Failure]
        // change the internal db column name 'dynamicdataid' to entity's id name
        val msg = failure.msg.replace(DynamicData.idColumnName, StringUtils.uncapitalize(entityName) + "Id")
        val changedMsgFailure = failure.copy(msg = s"$InternalServerError $msg")
        fullBoxOrException[T](changedMsgFailure)
      }

      box.openOrThrowException("impossible error")
    }

    /**
     * Framework-neutral proxy logic for a matched dynamic-endpoint, shared by the Lift
     * `dynamicEndpoint` handler (below) and the native http4s dispatcher
     * (code.api.dynamic.endpoint.Http4sDynamicEndpoint). Runs the before/after authenticate
     * interceptors, authentication, the entitlement check, and either the dynamic-entity mapping
     * branch or the proxy/mock connector call. Returns the response body JValue paired with the
     * HTTP status code carried by the connector/mock result (the Lift handler re-wraps it into a
     * CallContext.httpCode; the http4s handler renders the status directly).
     *
     * The before-authenticate interceptor (which the Lift handler used to short-circuit by
     * returning its JsonResponse directly) is reduced here to (message, code) via
     * JsonResponseExtractor and re-raised through booleanToFuture, mirroring the after-interceptor
     * handling below and Http4sDynamicEntity — same code/message, no Lift JsonResponse rendering.
     */
    def proxyHandle(
      url: String,
      json: JValue,
      method: org.apache.pekko.http.scaladsl.model.HttpMethod,
      params: Map[String, List[String]],
      pathParams: Map[String, String],
      role: ApiRole,
      operationId: String,
      mockResponse: Option[(Int, JValue)],
      bankId: Option[String],
      cc: CallContext
    ): Future[(JValue, Int)] = {
        val resourceDoc = DynamicEndpointHelper.doc.find(_.operationId == operationId)
        val callContext = cc.copy(operationId = Some(operationId), resourceDocument = resourceDoc)
        // process before authentication interceptor; a non-empty result short-circuits (rendered with its own code).
        // Computed before the for-comprehension (a for-comprehension cannot begin with an `=` assignment).
        val beforeJsonResponse: Box[ErrorMessage] = beforeAuthenticateInterceptResult(Option(callContext), operationId).collect({
          case JsonResponseExtractor(message, code) => ErrorMessage(code, message)
        })
        for {
          _ <- Helper.booleanToFuture(failMsg = beforeJsonResponse.map(_.message).orNull, failCode = beforeJsonResponse.map(_.code).openOr(400), cc = Option(callContext)) {
            beforeJsonResponse.isEmpty
          }
          case (Full(u), callContext) <- authenticatedAccess(callContext) // Inject operationId into Call Context. It's used by Rate Limiting.
          _ <- NewStyle.function.hasEntitlement(bankId.getOrElse(""), u.userId, role, callContext)

          // process after authentication interceptor, get intercept result
          jsonResponse: Box[ErrorMessage] = afterAuthenticateInterceptResult(callContext, operationId).collect({
            case JsonResponseExtractor(message, code) => ErrorMessage(code, message)
          })
          _ <- Helper.booleanToFuture(failMsg = jsonResponse.map(_.message).orNull, failCode = jsonResponse.map(_.code).openOr(400), cc = callContext) {
            jsonResponse.isEmpty
          }
          // checked on each call; only a mock answer actually chosen skips it
          _ <- Helper.booleanToFuture(InvalidBankLevelDynamicEndpointHost, 400, callContext) {
            !bankId.exists(_.nonEmpty) || mockResponse.isDefined ||
              DynamicEndpointHelper.isDynamicEntityResponse(url) ||
              code.messageoutbox.WebhookUrlCheck.problem(url, requireResolvable = true).isEmpty ||
              code.bankconnectors.getConnectorNameAndMethodRouting("dynamicEndpointProcess",
                Array[(String, AnyRef)]("url" -> url, "jValue" -> json, "method" -> method))._1.isDefined
          }
          (box, callContext) <- if (DynamicEndpointHelper.isDynamicEntityResponse(url)) {
            for {
              (endpointMapping, callContext) <- if (DynamicEndpointHelper.isDynamicEntityResponse(url)) {
                NewStyle.function.getEndpointMappingByOperationId(bankId, operationId, cc.callContext)
              } else {
                Future.successful((EndpointMappingCommons(None, "", "", "", None), callContext))
              }
              requestMappingString = endpointMapping.requestMapping
              requestMappingJvalue = com.openbankproject.commons.util.JsonAliases.parse(requestMappingString)
              responseMappingString = endpointMapping.responseMapping
              responseMappingJvalue = com.openbankproject.commons.util.JsonAliases.parse(responseMappingString)

              responseBody <- if (method.value.equalsIgnoreCase("get")) {
                for {
                  (entityName, entityIdKey, entityIdValueFromUrl) <- NewStyle.function.tryons(s"$InvalidEndpointMapping `response_mapping` must be linked to at least one valid dynamic entity!", 400, cc.callContext) {
                    DynamicEndpointHelper.getEntityNameKeyAndValue(responseMappingString, pathParams)
                  }
                  dynamicData <- Future {
                    DynamicDataProvider.connectorMethodProvider.vend.getAll(bankId, entityName, None, false)
                  }
                  dynamicJsonData = JArray(dynamicData.map(it => com.openbankproject.commons.util.JsonAliases.parse(it.dataJson)).map(_.asInstanceOf[JObject]))
                  //                //We only get the value, but not sure the field name of it.
                  //                // we can get the field name from the mapping: `primary_query_key`
                  //                //requestBodyMapping --> Convert `RequestJson` --> `DynamicEntity Model.`  
                  //                targetRequestBody = JsonUtils.buildJson(json, requestBodySchemeJvalue)
                  //                requestBody = targetRequestBody match {
                  //                  case j@JObject(_) => Some(j)
                  //                  case _ => None
                  //                }
                  result = if (method.value.equalsIgnoreCase("get") && entityIdValueFromUrl.isDefined) {
                    DynamicEndpointHelper.getObjectByKeyValuePair(dynamicJsonData, entityIdKey, entityIdValueFromUrl.get)
                  } else {
                    val newParams = DynamicEndpointHelper.convertToMappingQueryParams(responseMappingJvalue, params)
                    DynamicEndpointHelper.getObjectsByParams(dynamicJsonData, newParams)
                  }
                  responseBodyScheme = DynamicEndpointHelper.prepareMappingFields(responseMappingJvalue)
                  responseBody = JsonUtils.buildJson(result, responseBodyScheme)
                } yield {
                  responseBody
                }
              } else if (method.value.equalsIgnoreCase("post")) {
                for {
                  (entityName, entityIdKey, entityIdValueFromUrl) <- NewStyle.function.tryons(s"$InvalidEndpointMapping `response_mapping` must be linked to at least one valid dynamic entity!", 400, cc.callContext) {
                    DynamicEndpointHelper.getEntityNameKeyAndValue(responseMappingString, pathParams)
                  }
                  //build the entity body according to the request json and mapping
                  // without the fields only a holder of their write role may set
                  writeRestricted = DynamicEntityHelper.definitionOf(bankId, entityName).map(_.writeRestrictedFields).getOrElse(Nil)
                  entityBody = JsonUtils.buildJson(json, requestMappingJvalue) match {
                    case body: JObject => JObject(body.obj.filterNot(f => writeRestricted.contains(f.name)))
                    case other => other
                  }
                  // the record goes to the endpoint's bank
                  (box, _) <- NewStyle.function.invokeDynamicConnector(CREATE, entityName, Some(entityBody.asInstanceOf[JObject]), None, bankId, None, None, false, Some(cc))
                  singleObject: JValue = unboxResult(box.asInstanceOf[Box[JValue]], entityName)
                  responseBodyScheme = DynamicEndpointHelper.prepareMappingFields(responseMappingJvalue)
                  responseBody = JsonUtils.buildJson(singleObject, responseBodyScheme)
                } yield {
                  responseBody
                }
              } else if (method.value.equalsIgnoreCase("delete")) {
                for {
                  (entityName, entityIdKey, entityIdValueFromUrl) <- NewStyle.function.tryons(s"$InvalidEndpointMapping `response_mapping` must be linked to at least one valid dynamic entity!", 400, cc.callContext) {
                    DynamicEndpointHelper.getEntityNameKeyAndValue(responseMappingString, pathParams)
                  }
                  dynamicData = DynamicDataProvider.connectorMethodProvider.vend.getAll(bankId, entityName, None,false)
                  dynamicJsonData = JArray(dynamicData.map(it => com.openbankproject.commons.util.JsonAliases.parse(it.dataJson)).map(_.asInstanceOf[JObject]))
                  entityObject = DynamicEndpointHelper.getObjectByKeyValuePair(dynamicJsonData, entityIdKey, entityIdValueFromUrl.get)
                  isDeleted <- NewStyle.function.tryons(s"$InvalidEndpointMapping `response_mapping` must be linked to at least one valid dynamic entity!", 400, cc.callContext) {
                    val entityIdName = DynamicEntityHelper.createEntityId(entityName)
                    val entityIdValue = (entityObject \ entityIdName).asInstanceOf[JString].s
                    DynamicDataProvider.connectorMethodProvider.vend.delete(bankId, entityName, entityIdValue, None, false).head
                  }
                } yield {
                  JBool(isDeleted)
                }
              } else if (method.value.equalsIgnoreCase("put")) {
                for {
                  (entityName, entityIdKey, entityIdValueFromUrl) <- NewStyle.function.tryons(s"$InvalidEndpointMapping `response_mapping` must be linked to at least one valid dynamic entity!", 400, cc.callContext) {
                    DynamicEndpointHelper.getEntityNameKeyAndValue(responseMappingString, pathParams)
                  }
                  dynamicData = DynamicDataProvider.connectorMethodProvider.vend.getAll(bankId, entityName, None, false)
                  dynamicJsonData = JArray(dynamicData.map(it => com.openbankproject.commons.util.JsonAliases.parse(it.dataJson)).map(_.asInstanceOf[JObject]))
                  entityObject = DynamicEndpointHelper.getObjectByKeyValuePair(dynamicJsonData, entityIdKey, entityIdValueFromUrl.get)
                  entityIdName = DynamicEntityHelper.createEntityId(entityName)
                  entityIdValue <- NewStyle.function.tryons(s"$InvalidEndpointMapping `response_mapping` must be linked to at least one valid dynamic entity!", 400, cc.callContext) {
                    (entityObject \ entityIdName).asInstanceOf[JString].s
                  }
                  // The record keeps its id: a PUT changes the record the URL names, and it is an update, so
                  // Dynamic Entity webhooks see UPDATED and can compare old and new values. The id field of the
                  // body is set to the record's id, so the stored values can never name a different record.
                  entityBody = JsonUtils.buildJson(json, requestMappingJvalue) match {
                    case body: JObject => JObject(body.obj.filterNot(_.name == entityIdName) :+ JField(entityIdName, JString(entityIdValue)))
                    case other => other
                  }
                  (box, _) <- NewStyle.function.invokeDynamicConnector(UPDATE, entityName, Some(entityBody.asInstanceOf[JObject]), Some(entityIdValue), bankId, None, None, false, Some(cc))
                  singleObject: JValue = unboxResult(box.asInstanceOf[Box[JValue]], entityName)
                  responseBodyScheme = DynamicEndpointHelper.prepareMappingFields(responseMappingJvalue)
                  responseBody = JsonUtils.buildJson(singleObject, responseBodyScheme)
                } yield {
                  responseBody
                }
              } else {
                NewStyle.function.tryons(s"$InvalidEndpointMapping `request_mapping` must  be linked to at least one valid dynamic entity!", 400, cc.callContext) {
                  DynamicEndpointHelper.getEntityNameKeyAndValue(responseMappingString, pathParams)
                }
                throw new RuntimeException(s"$NotImplemented We only support the Http Methods GET and POST . The current method is: ${method.value}")
              }
            } yield {
              (Full(("code", 200) ~ ("value", responseBody)), callContext)
            }
          } else {
            MockResponseHolder.init(mockResponse) { // if target url domain is `obp_mock`, set mock response to current thread
              NewStyle.function.dynamicEndpointProcess(url, json, method, params, pathParams, callContext)
            }
          }
        } yield {
          box match {
            case Full(v) =>
              val code = (v \ "code").asInstanceOf[JInt].num.toInt
              (v \ "value", code)

            case e: Failure =>
              val changedMsgFailure = e.copy(msg = s"$InternalServerError ${e.msg}")
              fullBoxOrException[JValue](changedMsgFailure)
              ??? // will not execute to here, Because the failure message is thrown by upper line.

            case _ =>
              fullBoxOrException[JValue](Failure(s"$InternalServerError The dynamic endpoint gave no result"))
              ??? // will not execute to here, Because the failure message is thrown by upper line.
          }

        }
    }
    // The Lift `dynamicEndpoint: OBPEndpoint` (matched by DynamicReq.unapply, returning Box[JsonResponse])
    // has been removed: dynamic-endpoint dispatch is fully native (Http4sDynamicEndpoint.proxy calls
    // proxyHandle directly), and the resource-doc aggregation no longer filters by Lift route class
    // (ResourceDocsAPIMethods now returns the dynamic-endpoint resourceDocs unfiltered, like dynamic-entity).
  }
}

object APIMethodsDynamicEndpoint extends APIMethodsDynamicEndpoint {
  lazy val newStyleEndpoints: List[(String, String)] = ImplementationsDynamicEndpoint.resourceDocs.map {
    rd => (rd.partialFunctionName, rd.implementedInApiVersion.toString())
  }.toList
}


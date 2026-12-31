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

package code.api.ResourceDocs1_4_0

import java.util.{Date, Objects}

import code.api.util.APIUtil.{HTTPParam, EmptyBody, JArrayBody, PrimaryDataBody, ResourceDoc}
import code.api.util.ErrorMessages._
import code.api.util._
import com.openbankproject.commons.util.{ApiVersion, EnumValue, JavaReflectUtils, JsonAble, JsonUtils, OBPEnumeration, ScannedApiVersion, TypeShape}
import org.json4s.JsonAST.JValue
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._

import scala.collection.immutable.ListMap
import java.lang.{Boolean => XBoolean, Double => XDouble, Float => XFloat, Integer => XInt, Long => XLong, String => XString}
import java.math.{BigDecimal => JBigDecimal}

// Commented out: Lift endpoints removed (AUOpenBanking, Polish, STET)
//import code.api.AUOpenBanking.v1_0_0.ApiCollector
import code.api.Constant
//import code.api.Polish.v2_1_1_1.OBP_PAPI_2_1_1_1
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.{NotSupportedYet, notSupportedYet}
//import code.api.STET.v1_4.OBP_STET_1_4
import code.api.UKOpenBanking.v2_0_0.OBP_UKOpenBanking_200
import code.api.UKOpenBanking.v3_1_0.OBP_UKOpenBanking_310
import code.api.UKOpenBanking.v4_0_1.OBP_UKOpenBanking_401
import code.api.berlin.group.v1_3.{OBP_BERLIN_GROUP_1_3, OBP_BERLIN_GROUP_1_3_Alias}
import code.api.v1_4_0.JSONFactory1_4_0
import com.openbankproject.commons.model.JsonFieldReName
import net.liftweb.util.StringHelpers

import scala.collection.mutable.ListBuffer
import com.openbankproject.commons.model.ListResult
import code.util.Helper.MdcLoggable
import net.liftweb.common.Box.tryo
import net.liftweb.common.{EmptyBox, Full}
import com.openbankproject.commons.util.json

object SwaggerJSONFactory extends MdcLoggable {
  // The collections a field type is tested against: List[X], Seq[X], Set[X] and Map[K, V]. Option[X]
  // is one too, as it is an IterableOnce in 2.13. elementType gives X, or (K, V) for a Map.
  // Runtime pattern matches that go on to call head or nonEmpty match Iterable directly rather
  // than going through this alias, since IterableOnce has neither.
  type Coll[T] = IterableOnce[T]

  /**
   * Escapes a string value to be safely included in JSON.
   * Handles quotes, backslashes, newlines, and other special characters.
   */
  private def escapeJsonString(value: String): String = {
    if (value == null) return ""
    value
      .replace("\\", "\\\\")
      .replace("\"", "\\\"")
      .replace("\n", "\\n")
      .replace("\r", "\\r")
      .replace("\t", "\\t")
      .replace("\b", "\\b")
      .replace("\f", "\\f")
  }

  /**
   * Safely converts any value to a JSON example string.
   * Handles JValue, String, and other types with proper escaping.
   */
  private def safeExampleValue(value: Any): String = {
    value match {
      case null | None => ""
      case v: JValue => try { escapeJsonString(JsonUtils.toString(v)) } catch { case e: Exception => logger.warn(s"Failed to convert JValue to string for example: ${e.getMessage}"); "" }
      case v: String => escapeJsonString(v)
      case v => escapeJsonString(v.toString)
    }
  }
  //Info Object
  //link ->https://github.com/OAI/OpenAPI-Specification/blob/master/versions/2.0.md#infoObject
  case class InfoJson(
    title: String,
    description: String,
    contact: InfoContactJson,
    version: String
  )
  //Contact Object
  //https://github.com/OAI/OpenAPI-Specification/blob/master/versions/2.0.md#contactObject
  case class InfoContactJson(
    name: String,
    url: String,
    email: String
  )
  
  // Security Definitions Object
  // link->https://github.com/OAI/OpenAPI-Specification/blob/master/versions/2.0.md#securityDefinitionsObject
  case class SecurityDefinitionsJson(
    directLogin: DirectLoginJson ,
    gatewayLogin: GatewayLoginJson
  )
  // NOTE: For full authentication documentation, see the securitySchemes in OpenAPI31JSONFactory.scala
  // which is the source of truth. These Swagger 2.0 definitions are kept for backward compatibility.
  case class DirectLoginJson(
    `type`: String = "apiKey",
    description: String = "Direct Login authentication. POST to /obp/v6.0.0/my/logins/direct with header 'DirectLogin: username=YOUR_USERNAME, password=YOUR_PASSWORD, consumer_key=YOUR_CONSUMER_KEY' to obtain a token. Then use header 'DirectLogin: token=YOUR_TOKEN' on subsequent requests. See the OpenAPI 3.1 spec for full details.",
    in: String = "header",
    name: String = "DirectLogin"
  )

  case class GatewayLoginJson(
    `type`: String = "apiKey",
    description: String = "Gateway Login authentication. The gateway sends a JWT in the Authorization header signed with a pre-shared secret. See the OpenAPI 3.1 spec for full details.",
    in: String = "header",
    name: String = "Authorization"
  )
  
  //Security Requirement Object
  //link -> https://github.com/OAI/OpenAPI-Specification/blob/master/versions/2.0.md#securityRequirementObject
  case class SecurityJson(
    directLogin: List[String] = Nil,
    gatewayLogin: List[String] = Nil
  )
  
  sealed trait ResponseObjectSchemaJson

  case class RefSchemaJson(`$ref`: String) extends ResponseObjectSchemaJson
  case class BasicTypeSchemaJson(`type`: String) extends ResponseObjectSchemaJson
  case class ListResultSchemaJson(listResult: ListResult[List[_]]) extends ResponseObjectSchemaJson with JsonAble {

    override def toJValue(implicit format: Formats): json.JValue = {
      val name = listResult.name
      // an empty example list says nothing about its items, so they can be anything ({})
      val schema = listResult.results.headOption
        .map(head => buildSwaggerSchema(TypeShape.of(head.getClass), head))
        .getOrElse("{}")
      val definition =
          s"""
            |{
            |     "type": "object",
            |     "required": [
            |          "$name"
            |     ],
            |     "properties": {
            |          "$name": {
            |               "type": "array",
            |               "items": $schema
            |          }
            |     }
            |}
            |""".stripMargin
      try {
        json.parse(definition)
      } catch {
        case e: Exception =>
          logger.error(s"Failed to parse ListResult schema JSON: ${e.getMessage}\nJSON was: $definition")
          throw new RuntimeException(s"Invalid JSON in ListResult schema generation: ${e.getMessage}", e)
      }
    }
  }
  case class JObjectSchemaJson(jObject: JObject) extends ResponseObjectSchemaJson with JsonAble {

    override def toJValue(implicit format: Formats): json.JValue = {
      val schema = buildSwaggerSchema(TypeShape.of(classOf[JObject]), jObject)
      try {
        json.parse(schema)
      } catch {
        case e: Exception =>
          logger.error(s"Failed to parse JObject schema JSON: ${e.getMessage}\nSchema was: $schema")
          throw new RuntimeException(s"Invalid JSON in JObject schema generation: ${e.getMessage}", e)
      }
    }

  }
  case class JArraySchemaJson(jArray: JArray) extends ResponseObjectSchemaJson with JsonAble {

    override def toJValue(implicit format: Formats): json.JValue = {
      val schema = buildSwaggerSchema(TypeShape.of(classOf[JArray]), jArray)
      try {
        json.parse(schema)
      } catch {
        case e: Exception =>
          logger.error(s"Failed to parse JArray schema JSON: ${e.getMessage}\nSchema was: $schema")
          throw new RuntimeException(s"Invalid JSON in JArray schema generation: ${e.getMessage}", e)
      }
    }

  }

  object ResponseObjectSchemaJson {
    def apply(`$ref`: String): ResponseObjectSchemaJson =
      RefSchemaJson(`$ref`)

    def apply(listResult: ListResult[List[_]]): ResponseObjectSchemaJson =
      ListResultSchemaJson(listResult)

    def apply(bodyExample: PrimaryDataBody[_]) : ResponseObjectSchemaJson = bodyExample match {
      case JArrayBody(v) => JArraySchemaJson(v)
      case _ => BasicTypeSchemaJson(bodyExample.swaggerDataTypeName)
    }

    def apply(jObject:JObject) = JObjectSchemaJson(jObject)

    def getRequestBodySchema(value: Any): Option[ResponseObjectSchemaJson] =
      getSchema(value)

    def getResponseBodySchema(value: Any): Option[ResponseObjectSchemaJson] =
      getSchema(value)

    private def getSchema(value: Any): Option[ResponseObjectSchemaJson] = {
      value match {
        case JNothing => None
        case EmptyBody => None
        case example: PrimaryDataBody[_] => Some(ResponseObjectSchemaJson(example))
        case example: JObject => Some(JObjectSchemaJson(example))
        case example: ListResult[_] =>
          val listResult = example.asInstanceOf[ListResult[List[_]]]
          Some(ResponseObjectSchemaJson(listResult))
          //TODO if value is List, need to be modified to Array later.
        case s:scala.Product if(!value.isInstanceOf[List[scala.Product]])  => Some(ResponseObjectSchemaJson(s"#/definitions/${s.getClass.getSimpleName}"))
        case _ => Some(ResponseObjectSchemaJson(s"#/definitions/NotSupportedYet"))
      }
    }
  }

  //Response Object 
  // links -> https://github.com/OAI/OpenAPI-Specification/blob/master/versions/2.0.md#responsesObject
  abstract class ResponseBaseObjectJson(
    optionalFields: String*
  ) {
    def description: Option[String]
  }
  
  case class ResponseObjectJson(
    description: Option[String],
    schema: Option[ResponseObjectSchemaJson]
  ) extends  ResponseBaseObjectJson
  
  case class ResponseNoContentObjectJson(
    description: Option[String]
  ) extends  ResponseBaseObjectJson
  
  // Operation Object 
  // links -> https://github.com/OAI/OpenAPI-Specification/blob/master/versions/2.0.md#operation-object
  case class OperationObjectJson(
    tags: List[String],
    summary: String,
    security: List[SecurityJson] = SecurityJson()::Nil,
    description: String,
    operationId: String,
    parameters: List[OperationParameter],
    responses: Map[String, ResponseBaseObjectJson]
  )
  //Parameter Object
  //link -> https://github.com/OAI/OpenAPI-Specification/blob/master/versions/2.0.md#parameterObject
  
  trait OperationParameter {
    def in: String
    def name: String
    def description: String
    def required: Boolean
  }
  case class OperationParameterPathJson (
    in: String = "path",
    name: String = "BANK_ID",
    description: String = "BANK_ID",
    required: Boolean = true,
    `type`: String ="string"
  )extends OperationParameter
  
  case class OperationParameterBodyJson (
    in: String = "body",
    name: String = "body",
    description: String = "BANK_BODY",
    required: Boolean = true,
    schema: ResponseObjectSchemaJson = ResponseObjectSchemaJson("#/definitions/BasicViewJSON")
  )extends OperationParameter
  
  case class SwaggerResourceDoc(
    swagger: String,
    info: InfoJson,
    host: String,
    basePath: String,
    schemes: List[String],
    securityDefinitions: SecurityDefinitionsJson,
    security: List[SecurityJson],
    paths: Map[String, Map[String, OperationObjectJson]]
  )
  
  /**
    *Package the SwaggerResourceDoc with the ResourceDoc.
    * Note: the definitions of SwaggerResourceDoc only contains Error part,
    *       other specific OBP JSON part is filled by def "loadDefinitions(resourceDocList: List[ResourceDoc])"
    * case class ResourceDoc(
    *   partialFunction : PartialFunction[Req, Box[User] => Box[JsonResponse]],
    *   apiVersion: String, 
    *   apiFunction: String, 
    *   requestVerb: String, 
    *   requestUrl: String, 
    *   summary: String, 
    *   description: String, 
    *   exampleRequestBody: JValue, 
    *   successResponseBody: JValue, 
    *   errorResponseBodies: List[JValue], 
    *   tags: List[ResourceDocTag]
    * )
    * 
    * -->
    * case class SwaggerResourceDoc(
    *   swagger: String,
    *   info: InfoJson,
    *   host: String,
    *   basePath: String,
    *   schemes: List[String],
    *   securityDefinitions: SecurityDefinitionsJson,
    *   security: List[SecurityJson],
    *   paths: Map[String, Map[String, OperationObjectJson]],
    * )
    *
    * @param resourceDocList     list of ResourceDoc
    * @param requestedApiVersion eg: 2_2_0
    * @return
    */
  def createSwaggerResourceDoc(resourceDocList: List[JSONFactory1_4_0.ResourceDocJson], requestedApiVersion: ApiVersion): SwaggerResourceDoc = {
    
    //reference to referenceObject: https://github.com/OAI/OpenAPI-Specification/blob/master/versions/2.0.md#referenceObject  
    //according to the apiFunction name, prepare the reference 
    // eg: set the following "$ref" field: 
    //    "path": "/banks/BANK_ID": {
    //      "get": {
    //      "responses": {
    //      "200": {
    //      "schema": {
    //         "$ref": "#/definitions/BankJSON"

    implicit val formats = CustomJsonFormats.formats

    val (infoTitle, infoDescription) = 
      requestedApiVersion match {
          case obpStandardVersion if(ApiVersion.standardVersions.contains(obpStandardVersion)) =>("Open Bank Project API", s"An Open Source API for Banks. (c) TESOBE GmbH. 2011 - ${APIUtil.currentYear}. Licensed under the AGPL and commercial licences.")
          case otherStandardVersion  =>
            val apiVersion = otherStandardVersion.asInstanceOf[ScannedApiVersion]
            val standard= apiVersion.apiStandard
            val urlPrefix= apiVersion.urlPrefix
            (
              s"${standard} ${urlPrefix.split("-").map(_.capitalize).mkString(" ")}",
              // Commented out: STET / Polish / AUOpenBanking Lift endpoints removed
              if (apiVersion == OBP_UKOpenBanking_200.apiVersion
                || OBP_UKOpenBanking_310.apiVersion == OBP_UKOpenBanking_200.apiVersion
                || apiVersion == OBP_UKOpenBanking_401.apiVersion
              )  s"custom, proprietary license: personal use is allowed and free, modifications or re-publishing is not allowed"
              else if (apiVersion == OBP_BERLIN_GROUP_1_3.apiVersion
                || apiVersion == OBP_BERLIN_GROUP_1_3_Alias.apiVersion
              ) "Creative Commons Attribution-NoDerivatives 4.0 International (CC BY-ND)"
              else 
                s"License: Unknown"
            )
      }
    
    val infoContact = InfoContactJson("TESOBE GmbH. / Open Bank Project", "https://openbankproject.com" ,"contact@tesobe.com")
    val infoApiVersion = requestedApiVersion
    val info = InfoJson(infoTitle, infoDescription, infoContact, infoApiVersion.toString)
    val host = Constant.HostName.replaceFirst("http://", "").replaceFirst("https://", "")
    val basePath = "/"
    val schemas = List("http", "https")
    // Paths Object
    // link ->https://github.com/OAI/OpenAPI-Specification/blob/master/versions/2.0.md#paths-object
    // setting up the following fields of swagger json,eg apiFunction = bankById
    //  "paths": {
    //    "/banks/BANK_ID": --> mrd._1
    //      "get": {        --> all following from mrd._2
    //      "tags": [ "1_2_1"],
    //      "summary": "Get Bank",
    //      "description": "<p>Get the bank specified by BANK_ID....
    //      "operationId": "1_2_1-bankById",
    //      "responses": {
    //        "200": {
    //          "description": "Success",
    //          "schema": { "$ref": "#/definitions/BankJSON" }
    //        },
    //        "400": {
    //          "description": "Error",
    //          "schema": {"$ref": "#/definitions/Error"
    val pathPairs = resourceDocList.groupBy(x => x.specified_url).toSeq.sortBy(x => x._1).map { mrd =>
      
      //`/banks/BANK_ID` --> `/obp/v3.0.0/banks/BANK_ID` 
      val pathAddedObpandVersion = mrd._1
      //`/obp/v3.0.0/banks/BANK_ID` --> `/obp/v3.0.0/banks/{BANK_ID}`
      val path =
        pathAddedObpandVersion
        .replaceAll("/BANK_ID", "/{BANK_ID}")
        .replaceAll("/ACCOUNT_ID", "/{ACCOUNT_ID}")
        .replaceAll("/VIEW_ID", "/{VIEW_ID}")
        .replaceAll("/USER_ID", "/{USER_ID}")
        .replaceAll("/TRANSACTION_ID", "/{TRANSACTION_ID}")
        .replaceAll("/TRANSACTION_REQUEST_TYPE", "/{TRANSACTION_REQUEST_TYPE}")
        .replaceAll("/TRANSACTION_REQUEST_ID", "/{TRANSACTION_REQUEST_ID}")
        .replaceAll("/PROVIDER_ID", "/{PROVIDER_ID}")
        .replaceAll("/OTHER_ACCOUNT_ID", "/{OTHER_ACCOUNT_ID}")
        .replaceAll("/FROM_CURRENCY_CODE", "/{FROM_CURRENCY_CODE}")
        .replaceAll("/TO_CURRENCY_CODE", "/{TO_CURRENCY_CODE}")
        .replaceAll("/COMMENT_ID", "/{COMMENT_ID}")
        .replaceAll("/TAG_ID", "/{TAG_ID}")
        .replaceAll("/IMAGE_ID", "/{IMAGE_ID}")
        .replaceAll("/CUSTOMER_ID", "/{CUSTOMER_ID}")
        .replaceAll("/BRANCH_ID", "/{BRANCH_ID}")
        .replaceAll("/NEW_ACCOUNT_ID", "/{NEW_ACCOUNT_ID}")
        .replaceAll("/CONSUMER_ID", "/{CONSUMER_ID}")
        .replaceAll("/USER_EMAIL", "/{USER_EMAIL}")
        .replaceAll("/ENTITLEMENT_ID", "/{ENTITLEMENT_ID}")
        .replaceAll("/KYC_CHECK_ID", "/{KYC_CHECK_ID}")
        .replaceAll("/KYC_DOCUMENT_ID", "/{KYC_DOCUMENT_ID}")
        .replaceAll("/KYC_MEDIA_ID", "/{KYC_MEDIA_ID}")
        .replaceAll("/AMT_ID", "/{AMT_ID}")
        .replaceAll("/API_VERSION", "/{API_VERSION}")
        .replaceAll("/CUSTOMER_ADDRESS_ID", "/{CUSTOMER_ADDRESS_ID}")
        .replaceAll("/TAX_RESIDENCE_ID", "/{TAX_RESIDENCE_ID}")
        .replaceAll("/CARD_ID", "/{CARD_ID}")
        .replaceAll("/CARD_ATTRIBUTE_ID", "/{CARD_ATTRIBUTE_ID}")
        .replaceAll("/PRODUCT_CODE", "/{PRODUCT_CODE}")
        .replaceAll("/ACCOUNT_ATTRIBUTE_ID", "/{ACCOUNT_ATTRIBUTE_ID}")
        .replaceAll("/ACCOUNT_APPLICATION_ID", "/{ACCOUNT_APPLICATION_ID}")
        .replaceAll("/DYNAMIC_ENTITY_ID", "/{DYNAMIC_ENTITY_ID}")
        .replaceAll("/METHOD_ROUTING_ID", "/{METHOD_ROUTING_ID}")
        .replaceAll("/WEB_UI_PROPS_ID", "/{WEB_UI_PROPS_ID}")
        .replaceAll("/ATM_ID", "/{ATM_ID}")
        .replaceAll("/ATM_ATTRIBUTE_ID", "/{ATM_ATTRIBUTE_ID}")
        .replaceAll("/CONSENT_ID", "/{CONSENT_ID}")
        .replaceAll("/PRODUCT_ATTRIBUTE_ID", "/{PRODUCT_ATTRIBUTE_ID}")
        .replaceAll("/SCA_METHOD", "/{SCA_METHOD}")
        .replaceAll("/SCOPE_ID", "/{SCOPE_ID}")
        .replaceAll("/ENTITLEMENT_REQUEST_ID", "/{ENTITLEMENT_REQUEST_ID}")
        .replaceAll("/INDEX", "/{INDEX}")
        .replaceAll("/FIELD", "/{FIELD}")
        .replaceAll("/USER_AUTH_CONTEXT_ID", "/{USER_AUTH_CONTEXT_ID}")
        .replaceAll("/AUTH_CONTEXT_UPDATE_ID", "/{AUTH_CONTEXT_UPDATE_ID}")
        .replaceAll("/Email", "/{Email}")
        .replaceAll("/USERNAME", "/{USERNAME}")
        .replaceAll("/PROVIDER", "/{PROVIDER}")
        .replaceAll("/REQUEST_ID", "/{REQUEST_ID}")
        .replaceAll("/MEETING_ID", "/{MEETING_ID}")
        .replaceAll("/COLLECTION_CODE", "/{COLLECTION_CODE}")
        .replaceAll("/COUNTERPARTY_ID", "/{COUNTERPARTY_ID}")
        .replaceAll("/COUNTERPARTY_NAME", "/{COUNTERPARTY_NAME}")
      
      var pathParameters = List.empty[OperationParameter]
      if(path.contains("/{BANK_ID}"))
        pathParameters = OperationParameterPathJson(name="BANK_ID", description="The bank id") :: pathParameters
      if(path.contains("/{ACCOUNT_ID}"))
        pathParameters = OperationParameterPathJson(name="ACCOUNT_ID", description="The account id") :: pathParameters
      if(path.contains("/{VIEW_ID}"))
        pathParameters = OperationParameterPathJson(name="VIEW_ID", description="The view id") :: pathParameters
      if(path.contains("/{USER_ID}"))
        pathParameters = OperationParameterPathJson(name="USER_ID", description="The user id") :: pathParameters
      if(path.contains("/{TRANSACTION_ID}"))
        pathParameters = OperationParameterPathJson(name="TRANSACTION_ID", description="The transaction id") :: pathParameters
      if(path.contains("/{TRANSACTION_REQUEST_TYPE}"))
        pathParameters = OperationParameterPathJson(name="TRANSACTION_REQUEST_TYPE", description="The transaction request type") :: pathParameters
      if(path.contains("/{TRANSACTION_REQUEST_ID}"))
        pathParameters = OperationParameterPathJson(name="TRANSACTION_REQUEST_ID", description="The transaction request id") :: pathParameters
      if(path.contains("/{PROVIDER_ID}"))
        pathParameters = OperationParameterPathJson(name="PROVIDER_ID", description="The provider id") :: pathParameters
      if(path.contains("/{OTHER_ACCOUNT_ID}"))
        pathParameters = OperationParameterPathJson(name="OTHER_ACCOUNT_ID", description="The other account id") :: pathParameters
      if(path.contains("/{FROM_CURRENCY_CODE}"))
        pathParameters = OperationParameterPathJson(name="FROM_CURRENCY_CODE", description="The from currency code") :: pathParameters
      if(path.contains("/{TO_CURRENCY_CODE}"))
        pathParameters = OperationParameterPathJson(name="TO_CURRENCY_CODE", description="The to currency code") :: pathParameters
      if(path.contains("/{COMMENT_ID}"))
        pathParameters = OperationParameterPathJson(name="COMMENT_ID", description="The comment id") :: pathParameters
      if(path.contains("/{TAG_ID}"))
        pathParameters = OperationParameterPathJson(name="TAG_ID", description="The tag id") :: pathParameters
      if(path.contains("/{IMAGE_ID}"))
        pathParameters = OperationParameterPathJson(name="IMAGE_ID", description="The image id") :: pathParameters
      if(path.contains("/{CUSTOMER_ID}"))
        pathParameters = OperationParameterPathJson(name="CUSTOMER_ID", description="The customer id") :: pathParameters
      if(path.contains("/{BRANCH_ID}"))
        pathParameters = OperationParameterPathJson(name="BRANCH_ID", description="The branch id") :: pathParameters
      if(path.contains("/{NEW_ACCOUNT_ID}"))
        pathParameters = OperationParameterPathJson(name="NEW_ACCOUNT_ID", description="new account id") :: pathParameters
      if(path.contains("/{CONSUMER_ID}"))
        pathParameters = OperationParameterPathJson(name="CONSUMER_ID", description="new consumer id") :: pathParameters
      if(path.contains("/{USER_EMAIL}"))
        pathParameters = OperationParameterPathJson(name="USER_EMAIL", description="The user email id") :: pathParameters
      if(path.contains("/{ENTITLEMENT_ID}"))
        pathParameters = OperationParameterPathJson(name="ENTITLEMENT_ID", description="The entitblement id") :: pathParameters
      if(path.contains("/{KYC_CHECK_ID}"))
        pathParameters = OperationParameterPathJson(name="KYC_CHECK_ID", description="The kyc check id") :: pathParameters
      if(path.contains("/{KYC_DOCUMENT_ID}"))
        pathParameters = OperationParameterPathJson(name="KYC_DOCUMENT_ID", description="The kyc document id") :: pathParameters
      if(path.contains("/{KYC_MEDIA_ID}"))
        pathParameters = OperationParameterPathJson(name="KYC_MEDIA_ID", description="The kyc media id") :: pathParameters
      if(path.contains("/{AMT_ID}"))
        pathParameters = OperationParameterPathJson(name="AMT_ID", description="The kyc media id") :: pathParameters
      if(path.contains("/{CUSTOMER_ADDRESS_ID}"))
        pathParameters = OperationParameterPathJson(name="CUSTOMER_ADDRESS_ID", description= "the customer address id") :: pathParameters
      if(path.contains("/{TAX_RESIDENCE_ID}"))
        pathParameters = OperationParameterPathJson(name="TAX_RESIDENCE_ID", description= "the tax residence id") :: pathParameters
      if(path.contains("/{CARD_ID}"))
        pathParameters = OperationParameterPathJson(name="CARD_ID", description= "the card id") :: pathParameters
      if(path.contains("/{CARD_ATTRIBUTE_ID}"))
        pathParameters = OperationParameterPathJson(name="CARD_ATTRIBUTE_ID", description= "the card attribute id") :: pathParameters
      if(path.contains("/{PRODUCT_CODE}"))
        pathParameters = OperationParameterPathJson(name="PRODUCT_CODE", description= "the product code") :: pathParameters
      if(path.contains("/{ACCOUNT_ATTRIBUTE_ID}"))
        pathParameters = OperationParameterPathJson(name="ACCOUNT_ATTRIBUTE_ID", description= "the account attribute id ") :: pathParameters
      if(path.contains("/{ACCOUNT_APPLICATION_ID}"))
        pathParameters = OperationParameterPathJson(name="ACCOUNT_APPLICATION_ID", description= "the account application id ") :: pathParameters
      if(path.contains("/{DYNAMIC_ENTITY_ID}"))
        pathParameters = OperationParameterPathJson(name="DYNAMIC_ENTITY_ID", description= "the dynamic entity id ") :: pathParameters
      if(path.contains("/{METHOD_ROUTING_ID}"))
        pathParameters = OperationParameterPathJson(name="METHOD_ROUTING_ID", description= "the method routing id ") :: pathParameters
      if(path.contains("/{WEB_UI_PROPS_ID}"))
        pathParameters = OperationParameterPathJson(name="WEB_UI_PROPS_ID", description= "the web ui props id") :: pathParameters
      if(path.contains("/{ATM_ID}"))
        pathParameters = OperationParameterPathJson(name="ATM_ID", description= "the atm id") :: pathParameters
      if(path.contains("/{ATM_ATTRIBUTE_ID}"))
        pathParameters = OperationParameterPathJson(name="ATM_ATTRIBUTE_ID", description= "the atm attribute id") :: pathParameters
      if(path.contains("/{CONSENT_ID}"))
        pathParameters = OperationParameterPathJson(name="CONSENT_ID", description= "the consent id") :: pathParameters
      if(path.contains("/{PRODUCT_ATTRIBUTE_ID}"))
        pathParameters = OperationParameterPathJson(name="PRODUCT_ATTRIBUTE_ID", description= "the product attribute id") :: pathParameters
      if(path.contains("/{SCA_METHOD}"))
        pathParameters = OperationParameterPathJson(name="SCA_METHOD", description= "the sca method") :: pathParameters
      if(path.contains("/{SCOPE_ID}"))
        pathParameters = OperationParameterPathJson(name="SCOPE_ID", description= "the scope id") :: pathParameters
      if(path.contains("/{ENTITLEMENT_REQUEST_ID}"))
        pathParameters = OperationParameterPathJson(name="ENTITLEMENT_REQUEST_ID", description= "the entitlement request id") :: pathParameters
      if(path.contains("/{INDEX}"))
        pathParameters = OperationParameterPathJson(name="INDEX", description= "the elastic search index") :: pathParameters
      if(path.contains("/{FIELD}"))
        pathParameters = OperationParameterPathJson(name="FIELD", description= "the elastic search field") :: pathParameters
      if(path.contains("/{USER_AUTH_CONTEXT_ID}"))
        pathParameters = OperationParameterPathJson(name="USER_AUTH_CONTEXT_ID", description= "the user auth context id") :: pathParameters
      if(path.contains("/{AUTH_CONTEXT_UPDATE_ID}"))
        pathParameters = OperationParameterPathJson(name="AUTH_CONTEXT_UPDATE_ID", description= "the auth context update id") :: pathParameters
      if(path.contains("/{Email}"))
        pathParameters = OperationParameterPathJson(name="Email", description= "the user email address") :: pathParameters
      if(path.contains("/{USERNAME}"))
        pathParameters = OperationParameterPathJson(name="USERNAME", description= "the user name") :: pathParameters
      if(path.contains("/{PROVIDER}"))
        pathParameters = OperationParameterPathJson(name="PROVIDER", description= "the user PROVIDER") :: pathParameters
      if(path.contains("/{REQUEST_ID}"))
        pathParameters = OperationParameterPathJson(name="REQUEST_ID", description= "the request id") :: pathParameters
      if(path.contains("/{MEETING_ID}"))
        pathParameters = OperationParameterPathJson(name="MEETING_ID", description= "the meeting id") :: pathParameters
      if(path.contains("/{COLLECTION_CODE}"))
        pathParameters = OperationParameterPathJson(name="COLLECTION_CODE", description= "the collection code") :: pathParameters
      if(path.contains("/{COUNTERPARTY_ID}"))
        pathParameters = OperationParameterPathJson(name="COUNTERPARTY_ID", description= "the counterparty id") :: pathParameters
      if(path.contains("/{COUNTERPARTY_NAME}"))
        pathParameters = OperationParameterPathJson(name="COUNTERPARTY_NAME", description= "the counterparty name") :: pathParameters
      if(path.contains("/{API_VERSION}"))
        pathParameters = OperationParameterPathJson(name="API_VERSION", description="eg:v2.2.0, v3.0.0") :: pathParameters
  
      val operationObjects: Map[String, OperationObjectJson] = mrd._2.map(rd =>
        (rd.request_verb.toLowerCase,
          OperationObjectJson(
            tags = rd.tags,
            summary = rd.summary,
            description = PegdownOptions.convertPegdownToHtmlTweaked(Glossary.expandGlossaryPlaceholders(rd.description.stripMargin)).replaceAll("\n", ""),
            operationId = s"${rd.operation_id}",
            parameters ={
              val description = rd.example_request_body match {
                case JNothing => ""
                case EmptyBody => ""
                case example: PrimaryDataBody[_] => s"${example.swaggerDataTypeName} type value."
                case s:scala.Product => s"${s.getClass.getSimpleName} object that needs to be added."
                case _ => "NotSupportedYet type that needs to be added."
              }
              ResponseObjectSchemaJson.getRequestBodySchema(rd.example_request_body) match {
                case Some(schema) =>
                  OperationParameterBodyJson(
                    description = description,
                    schema = schema) :: pathParameters
                case None => pathParameters
              }
            },
            responses = {
              val successKey = rd.request_verb.toLowerCase match {
                case "post" => "201"
                case "delete" => "204"
                case _ => "200"
              }

              Map(
                successKey -> ResponseObjectJson(Some("Success"), ResponseObjectSchemaJson.getResponseBodySchema(rd.success_response_body)),
                "400"-> ResponseObjectJson(Some("Error"), Some(ResponseObjectSchemaJson(s"#/definitions/Error${getFieldNameByValue(rd.error_response_bodies.head)}")))
              )
            }

          )
        )
      ).toMap
      (path, operationObjects.toSeq.sortBy(m => m._1).toMap)
    // breakOut is removed in 2.13. Collecting the pairs and handing them to ListMap builds the
    // same value on both versions, at the cost of one intermediate sequence that breakOut avoided.
    // Order is unaffected: the sortBy above fixes it and ListMap preserves insertion order.
    }
    val paths: ListMap[String, Map[String, OperationObjectJson]] = ListMap(pathPairs: _*)

    SwaggerResourceDoc(
      swagger = "2.0",
      info = info,
      host = host,
      basePath = basePath,
      schemes = schemas,
      securityDefinitions = SecurityDefinitionsJson(DirectLoginJson(),GatewayLoginJson()), //default value
      security = SecurityJson()::Nil, //default value
      paths = paths
    )
  }
  
  /**
    * @param entity - Any, maybe a case class, maybe a list ,maybe a string
    *               ExampleJSON (
    *               id = 5,
    *               name = "Tesobe",
    *               bank = Bank("gh.29.uk")
    *               banks = List(Bank("gh.29.uk"))
    *               )
    * @return - String, with Swagger format  
    *         "ExampleJSON":
    *         { 
    *           "required": ["id","name","bank","banks"],    
    *           "properties":
    *           { 
    *             "id": {"type":"integer", "format":"int32"}, 
    *             "Tesobe": {"type":"string"},
    *             "bank": {"$ref": "#/definitions/BankJSON"},
    *             "banks": {"type": "array", "items":{"$ref": "#/definitions/BanksJSON"}}
    *         }
    */
  def translateEntity(entity: Any): String = {

    val entityName = TypeShape.simpleName(entity.getClass)

    // The constructor parameters in their declared order, with the names the bytecode gives them.
    // Both maps are built the same way from that order, so they list the parameters in the same order.
    val parameters: List[(String, TypeShape, Any)] = entity match {
      case ListResult(name, results) =>
        val itemType = results.headOption.filter(_ != null).map(it => TypeShape.of(it.getClass)).getOrElse(TypeShape.unknown)
        List((name, TypeShape(classOf[List[_]], List(itemType)), results))
      case _ =>
        TypeShape.constructorParameters(entity.getClass).map { case (name, tpe) => (name, tpe, parameterValue(entity, name)) }
    }

    val nameToValue: Map[String, Any] = parameters.map(it => it._1 -> it._3).toMap

    val nameToType: Map[String, TypeShape] = parameters.map(it => it._1 -> it._2).toMap


    val convertParamName = (name: String) =>  entity match {
      case _ : JsonFieldReName => StringHelpers.snakify(name)
      case _ => name
    }

    //Collect all mandatory fields and make an appropriate string
    // eg return :  "required": ["id","name","bank","banks"],
    val required = nameToType
      .filterNot(_._2.isA(classOf[Option[_]]))
      .map(_._1)
      .map(convertParamName)
      .map(it => s""" "$it" """)

    //Make part of mandatory fields
    val requiredFieldsPart = if (required.isEmpty) "" else  required.mkString(""" "required": [""", ",", """], """)



    val paramNameToType: Iterable[String] = nameToValue.map(it => {
      //TODO, what does this `invokeMethod` return?
      val paramName = convertParamName(it._1)

      val paramType = nameToType(it._1)
      val paramValue = it._2

      val exampleValue = paramValue match {
        case Some(v) => v // Here it will get the value from Option/Box,
        case _ => paramValue
      }

      // Name the entity and field, so an unusable example can be found from the message alone.
      val definition =
        try buildSwaggerSchema(paramType, exampleValue)
        catch {
          case e: RuntimeException =>
            throw new RuntimeException(s"$entityName.$paramName: ${e.getMessage}", e)
        }

      s""" "$paramName": $definition """
    })

    //Exclude all unrecognised fields and make part of fields definition
    // add comment
    // fields --> "id" : {"type":"integer", "format":"int32"} ,"name" : {"type":"string"} ,"bank": {"$ref":"#/definitions/Bank"} ,"banks": {"type": "array", "items":{"$ref": "#/definitions/Bank"}}  
    val fields: String = paramNameToType mkString (",")
    val definition = s""""$entityName":{$requiredFieldsPart "properties": {$fields}}"""
    definition
  }

  private def buildSwaggerSchema(declaredType: TypeShape, exampleValue: Any): String = {
    val paramType = withExampleTypes(declaredType, exampleValue)

    // Each test is Scala's paramType <:< X, for X of the form C, Option[C], Coll[C] or Option[Coll[C]].
    def is(classes: Class[_]*): Boolean = isOneOf(paramType, classes)
    def isOption(classes: Class[_]*): Boolean = isOptionOf(paramType, classes)
    def isColl(classes: Class[_]*): Boolean = isCollOf(paramType, classes)
    def isOptionColl(classes: Class[_]*): Boolean = isOptionOf(paramType, Nil) && isCollOf(paramType.arg(0), classes)

    // enum all values to Array structure string: ["red", "green", "other"]
    def enumsToString(enumTp: TypeShape) = {
      val enumClass = enumTp.leaves.head.clazz.asInstanceOf[Class[EnumValue]]
      OBPEnumeration.getValuesByClass(enumClass).map(it => s""""$it"""").mkString(",")
    }
    def example = exampleValue match {
        case null | None => ""
        case v => s""", "example": "${safeExampleValue(v)}" """
      }

    paramType match {
      case _ if is(classOf[EnumValue])                 => s""" {"type":"string","enum": [${enumsToString(paramType)}]}"""
      case _ if isOption(classOf[EnumValue])           => s""" {"type":"string","enum": [${enumsToString(paramType)}]}"""
      case _ if isColl(classOf[EnumValue])             => s""" {"type":"array", "items":{"type":"string","enum": [${enumsToString(paramType)}]}}"""
      case _ if isOptionColl(classOf[EnumValue])       => s""" {"type":"array", "items":{"type":"string","enum": [${enumsToString(paramType)}]}}"""

      //Boolean - 4 kinds
      case _ if is(classOf[Boolean], classOf[JBool], classOf[XBoolean])                       => s""" {"type":"boolean" $example}"""
      case _ if exampleValue.isInstanceOf[Boolean]                                            => s""" {"type":"boolean" $example}""" //TODO. Here need to be enhanced.
      case _ if isOption(classOf[Boolean], classOf[JBool], classOf[XBoolean])                 => s""" {"type":"boolean" $example}"""
      case _ if isColl(classOf[Boolean], classOf[JBool], classOf[XBoolean])                   => s""" {"type":"array", "items":{"type": "boolean"}}"""
      case _ if isOptionColl(classOf[Boolean], classOf[JBool], classOf[XBoolean])             => s""" {"type":"array", "items":{"type": "boolean"}}"""

      //String
      case t if is(classOf[String], classOf[JString], classOf[XString]) || isEnumeration(t)                                        => s""" {"type":"string" $example}"""
      // Option before Coll, as every other scalar block here already has it. Coll is IterableOnce,
      // which 2.13's Option implements and 2.12's did not, so Coll[String] answers true for
      // Option[String] and this was the one block whose order let that through - publishing every
      // optional string as an array of strings.
      //
      // Only the type test moves. These cases each carry a second, independent clause testing for
      // an enumeration, and those are ordered among themselves: isNestEnumeration digs to the
      // innermost type argument, so Option[List[Colour]] satisfies isNestEnumeration for Option[_]
      // exactly as well as for Option[List[_]], and only the latter is right for it.
      // Carrying the Option[_] enumeration clause up here with the type test made every optional
      // list of enumerations a string. It stays below, after the list forms have had their turn.
      case t if isOption(classOf[String], classOf[JString], classOf[XString])                                                  => s""" {"type":"string" $example}"""
      case t if isColl(classOf[String], classOf[JString], classOf[XString]) || isNestEnumeration(t, isListType)                  => s""" {"type":"array", "items":{"type": "string"}}"""
      case t if isOptionColl(classOf[String], classOf[JString], classOf[XString]) || isNestEnumeration(t, isOptionListType) => s""" {"type":"array", "items":{"type": "string"}}"""
      case t if isNestEnumeration(t, isOptionType)                                                                        => s""" {"type":"string" $example}"""

      //Int
      case _ if is(classOf[Int], classOf[JInt], classOf[XInt])                         => s""" {"type":"integer", "format":"int32" $example}"""
      case _ if isOption(classOf[Int], classOf[JInt], classOf[XInt])                   => s""" {"type":"integer", "format":"int32" $example}"""
      case _ if isColl(classOf[Int], classOf[JInt], classOf[XInt])                     => s""" {"type":"array", "items":{"type":"integer", "format":"int32"}}"""
      case _ if isOptionColl(classOf[Int], classOf[JInt], classOf[XInt])               => s""" {"type":"array", "items":{"type":"integer", "format":"int32"}}"""
      //Long
      case _ if is(classOf[Long], classOf[XLong])                   => s""" {"type":"integer", "format":"int64" $example}"""
      case _ if isOption(classOf[Long], classOf[XLong])             => s""" {"type":"integer", "format":"int64" $example}"""
      case _ if isColl(classOf[Long], classOf[XLong])               => s""" {"type":"array", "items":{"type":"integer", "format":"int32"}}"""
      case _ if isOptionColl(classOf[Long], classOf[XLong])         => s""" {"type":"array", "items":{"type":"integer", "format":"int32"}}"""
      //Float
      case _ if is(classOf[Float], classOf[XFloat])                   => s""" {"type":"number", "format":"float" $example}"""
      case _ if isOption(classOf[Float], classOf[XFloat])             => s""" {"type":"number", "format":"float" $example}"""
      case _ if isColl(classOf[Float], classOf[XFloat])               => s""" {"type":"array", "items":{"type": "float"}}"""
      case _ if isOptionColl(classOf[Float], classOf[XFloat])         => s""" {"type":"array", "items":{"type": "float"}}"""
      //Double
      case _ if is(classOf[Double], classOf[JDouble], classOf[XDouble])                       => s""" {"type":"number", "format":"double" $example}"""
      case _ if isOption(classOf[Double], classOf[JDouble], classOf[XDouble])                 => s""" {"type":"number", "format":"double" $example}"""
      case _ if isColl(classOf[Double], classOf[JDouble], classOf[XDouble])                   => s""" {"type":"array", "items":{"type": "double"}}"""
      case _ if isOptionColl(classOf[Double], classOf[JDouble], classOf[XDouble])             => s""" {"type":"array", "items":{"type": "double"}}"""
      //BigDecimal
      case _ if is(classOf[BigDecimal], classOf[JBigDecimal])                   => s""" {"type":"string", "format":"double" $example}"""
      case _ if isOption(classOf[BigDecimal], classOf[JBigDecimal])             => s""" {"type":"string", "format":"double" $example}"""
      case _ if isColl(classOf[BigDecimal], classOf[JBigDecimal])               => s""" {"type":"array", "items":{"type": "string", "format":"double","example":"123.321"}}"""
      case _ if isOptionColl(classOf[BigDecimal], classOf[JBigDecimal])         => s""" {"type":"array", "items":{"type": "string", "format":"double","example":"123.321"}}"""
      //Date
      case _ if is(classOf[Date]) || isOption(classOf[Date])      => {
        val valueBox = tryo {s"""${APIUtil.DateWithSecondsFormat.format(exampleValue)}"""}
        if(valueBox.isEmpty) logger.debug(s"Date or Option[Date]- Current Example Value is: $paramType - $exampleValue")
        val value = valueBox.getOrElse(APIUtil.DateWithSecondsExampleString)
        s""" {"type":"string", "format":"date","example":"$value"}"""
      }
      case _ if isColl(classOf[Date]) || isOptionColl(classOf[Date]) => s""" {"type":"array", "items":{"type":"string", "format":"date"}}"""

      //List Option data. Scala's Array is invariant. So the Array[Option[_]] this case also named
      // never matched an array of a concrete Option type. Arrays go to the List or Array case below.
      case t if isColl(classOf[Option[_]])  =>
        val tp = t.arg(0, 0)
        val value = exampleValue match {
          case v: Array[_] => v.headOption.flatMap(_.asInstanceOf[Option[_]]).orNull
          case coll: Iterable[_]  => coll.headOption.flatMap(_.asInstanceOf[Option[_]]).orNull
          case _ => null
        }
        s""" {"type": "array", "items":${buildSwaggerSchema(tp, value)}}"""

      // Option List or Array data
      case t if isOption(classOf[IterableOnce[_]]) || (isOption() && t.arg(0).clazz.isArray) =>
        val tp = t.arg(0, 0)
        val value = exampleValue match {
          case Some(v: Array[_]) if v.nonEmpty => v.head
          case Some(coll: Iterable[_]) if coll.nonEmpty  => coll.head
          case (v: Array[_]) if v.nonEmpty => v.head
          case (coll: Iterable[_]) if coll.nonEmpty => coll.head
          case _ => null
        }
        s""" {"type": "array", "items":${buildSwaggerSchema(tp, value)}}"""

      // List or Array data. Not an Option: Coll is IterableOnce, which 2.13's Option implements, so
      // without this guard every Option the cases above did not name by type - an Option of a case
      // class, of a JValue - is published as an array of it. Option[Coll[_]] is already handled
      // above, so what this excludes falls to the Option case below, which unwraps and recurses.
      case t if (is(classOf[IterableOnce[_]]) || t.clazz.isArray) && !is(classOf[Option[_]])  =>
        val tp = t.arg(0)
        val value = exampleValue match {
          case v: Array[_] => v.head
          case coll: Iterable[_] if coll.nonEmpty => coll.head
          case _ => null
        }
        s""" {"type": "array", "items":${buildSwaggerSchema(tp, value)}}"""

      //Option data
      case t if is(classOf[Option[_]])            =>
        val tp = t.arg(0)
        val value = exampleValue match {
          case Some(v) => v
          case None => null
          case v =>  v
        }
        buildSwaggerSchema(tp, value)

      //JValue type
      // A field declared as a bare JValue whose example is empty is not a documentation bug: the
      // value is genuinely absent from some responses. DynamicChangeRequestJsonV700.current_payload
      // is JNothing for a CREATE - there is no current payload to show - and json4s omits the field
      // from the body entirely. No type can be recovered, and "object" is exactly what the null
      // branch further down already answers for the same field. The guard below still fails every
      // other declared type whose example is empty, which is where it earns its keep.
      case _ if is(classOf[JValue]) &&
                (exampleValue == null || exampleValue == JNull || exampleValue == JNothing) =>
        """ {"type":"object"}"""

      case _ if exampleValue == JNull || exampleValue == JNothing => throw new RuntimeException("Example should neither be JNothing nor JNull")

      case _ if is(classOf[JArray])                =>
        exampleValue match {
          case JArray(v ::_) => s""" {"type": "array", "items":${buildSwaggerSchema(jsonType(v), v)} }"""
          case _ => s""" {"type": "array","items": {}}""" //if array is empty, we can not know the type here.
//          case _ =>
//            logger.error(s"Empty JArray is not allowed in request body and response body example.")
//            throw new RuntimeException("JArray type should not be empty.")
        }

      case _ if is(classOf[JObject])      =>
        val jFields = exampleValue.asInstanceOf[JObject].obj // the case above checked it is a JObject
        val allFields = for {
          JField(name, v) <- jFields
        } yield s""" "$name": ${buildSwaggerSchema(jsonType(v), v)} """

        val requiredFields = if (jFields.isEmpty) "[]" else  jFields.map(_.name).map(name => s""" "$name" """).mkString("[", ",", "]")

        if(requiredFields.equals("[]")) {
          s""" {"type":"object", "properties": { ${allFields.mkString(",")} } }"""
        } else{
          s""" {"type":"object", "properties": { ${allFields.mkString(",")} }, "required": $requiredFields }"""
        }

      case _ if is(classOf[JValue]) =>
        // The guard here used to be `Objects.nonNull(exampleValue)`, which returns a Boolean and
        // discards it - it never stopped anything, and a null example reached jsonType,
        // whose own requireNonNull then threw. The collection branches above hand null down
        // whenever the example collection is empty, so this was always reachable; it surfaces now
        // because the array-shaped bodies reworked for 2.13 take that path more often. An unknown
        // example describes the field as a plain object rather than failing the whole document.
        if (exampleValue == null) """ {"type":"object"}"""
        else buildSwaggerSchema(jsonType(exampleValue.asInstanceOf[JValue]), exampleValue)

      //Single object
      case t                                                    => s""" {"$$ref":"#/definitions/${getRefEntityName(t, exampleValue)}"}"""
    }
  }

  /**
    * The classes whose fields are not swagger ref types. A field of one of these classes is
    * described in place, not by a reference. So is an Option, Coll or Option[Coll] of one.
    */
  private[this] val noneRefClasses: Seq[Class[_]] = Seq(
    classOf[JValue],
    classOf[Boolean], classOf[JBool], classOf[XBoolean],
    classOf[String], classOf[JString], classOf[XString],
    classOf[Int], classOf[JInt], classOf[XInt],
    classOf[Long], classOf[XLong],
    classOf[Float], classOf[XFloat],
    classOf[Double], classOf[JDouble], classOf[XDouble],
    classOf[BigDecimal], classOf[JBigDecimal],
    classOf[Date]
  )

  /**
    * check whether given type is a swagger ref type in definitions
     * @param tp
    * @return
    */
  private[this] def isSwaggerRefType(tp: TypeShape): Boolean =
    !(isOneOf(tp, noneRefClasses) || isOptionOf(tp, noneRefClasses) || isCollOf(tp, noneRefClasses) ||
      (isOptionOf(tp, Nil) && isCollOf(tp.arg(0), noneRefClasses)))

  // Scala's tp <:< C, for a class C.
  private def isOneOf(tp: TypeShape, classes: Seq[Class[_]]): Boolean = classes.exists(tp.isA)

  // Scala's tp <:< Option[C]; with no classes, tp <:< Option[_].
  private def isOptionOf(tp: TypeShape, classes: Seq[Class[_]]): Boolean =
    tp.isA(classOf[Option[_]]) && (classes.isEmpty || isOneOf(tp.arg(0), classes))

  // Scala's tp <:< Coll[C], which is IterableOnce[C].
  private def isCollOf(tp: TypeShape, classes: Seq[Class[_]]): Boolean = elementType(tp).exists(isOneOf(_, classes))

  // The element type of a collection, as IterableOnce sees it: (K, V) for a Map.
  private def elementType(tp: TypeShape): Option[TypeShape] =
    if (!tp.isA(classOf[IterableOnce[_]])) None
    else if (tp.isA(classOf[scala.collection.Map[_, _]])) Some(TypeShape(classOf[(_, _)], List(tp.arg(0), tp.arg(1))))
    else Some(tp.args match {
      case List(element) => element
      case _ => TypeShape.of(classOf[Object])
    })

  // The type of a JValue, as JsonUtils.getType gave it: a JLong or a JSet is not one of them.
  private def jsonType(value: JValue): TypeShape = {
    Objects.requireNonNull(value)
    TypeShape.of(value.getClass)
  }

  /**
    * The type with each type argument that is unknown taken from the example value. A type argument
    * is unknown only where a class has no Scala 2 signature, such as a class compiled by Scala 3.
    */
  private def withExampleTypes(tp: TypeShape, example: Any): TypeShape = example match {
    case null | None => tp
    case _ if !tp.known => TypeShape.of(example.getClass)
    case _ if isFullyKnown(tp) => tp
    case Some(value) if tp.isA(classOf[Option[_]]) => tp.copy(args = List(withExampleTypes(tp.arg(0), value)))
    case values: Iterable[_] if values.nonEmpty && tp.args.size == 1 => tp.copy(args = List(withExampleTypes(tp.arg(0), values.head)))
    case values: Array[_] if values.nonEmpty && tp.args.size == 1 => tp.copy(args = List(withExampleTypes(tp.arg(0), values.head)))
    case _ => tp
  }

  private def isFullyKnown(tp: TypeShape): Boolean = tp.known && tp.args.forall(isFullyKnown)

  // The value of a constructor parameter, from the method of that name that takes no arguments.
  private def parameterValue(obj: Any, name: String): Any = {
    val method = Iterator.iterate[Class[_]](obj.getClass)(_.getSuperclass).takeWhile(_ != null)
      .flatMap(_.getDeclaredMethods.find(it => it.getName == name && it.getParameterCount == 0 && !it.isBridge))
      .nextOption()
      .getOrElse(throw new IllegalArgumentException(s"there is no call by name method or val of name $name in Object $obj"))
    method.setAccessible(true)
    try method.invoke(obj)
    catch { case e: java.lang.reflect.InvocationTargetException if e.getCause != null => throw e.getCause }
  }

  /**
    * get all nested swagger ref type objects
    * @param entities to do extract objects list
    * @return  a list of include original list and nested objects
    */
  private def getAllEntities(entities: List[AnyRef]) = {
    val notNullEntities = entities.filter(null.!=)
    val notSupportYetEntity = entities.filter(_.getClass.getSimpleName.equals(NotSupportedYet.getClass.getSimpleName.replace("$","")))
    val existsEntityTypes: Set[Class[_]] = notNullEntities.map(_.getClass).toSet

    (notSupportYetEntity ::: notNullEntities ::: notNullEntities.flatMap(getNestedRefEntities(_, existsEntityTypes)))
      .distinctBy(_.getClass)
  }

  /**
    * extract all nested swagger ref type objects, exclude given types,
    * swagger ref type is this ref type in swagger definitions, for example : "$ref": "#/definitions/AccountId"
    * @param obj to do extract
    * @param excludeTypes exclude these types
    * @return all nested swagger ref type object, include all deep nested ref object
    */
  private[this] def getNestedRefEntities(obj: Any, excludeTypes: Set[Class[_]]): List[Any] = {

    obj match {
      case (Nil  | None | null) => Nil
      case v if(v.getClass.getName == "scala.Enumeration$Val") => Nil // there is no way to check an object is a Enumeration by call method, so here use ugly way
      case _: EmptyBox => Nil
      case seq: Seq[_] if(seq.isEmpty) => Nil
      case Some(v) => getNestedRefEntities(v, excludeTypes)
      case Full(v) => getNestedRefEntities(v, excludeTypes)
      case coll: Coll[_] => coll.toList.flatMap(getNestedRefEntities(_, excludeTypes))
      case v if(! JavaReflectUtils.isObpObject(v) && !obj.isInstanceOf[HTTPParam]) => Nil
      case _ => {
        val constructorParamList = TypeShape.constructorParameters(obj.getClass)
        // if exclude current obj, the result list tail will be Nil
        val resultTail = if(excludeTypes.contains(obj.getClass)) Nil else List(obj)

        // An excluded class stood for the type of an object, with its own type parameters as type
        // arguments. So a parameter's type equals it only for a class without type parameters.
        def isExcluded(tp: TypeShape) =
          excludeTypes.contains(tp.clazz) && tp.args.isEmpty && tp.clazz.getTypeParameters.isEmpty

        val refValues: List[Any] = constructorParamList
          .filter { case (_, tp) => isSwaggerRefType(tp) && !isExcluded(tp) }
          .map { case (paramName, tp) =>
            val value = parameterValue(obj, paramName)
            if(Objects.isNull(value) && isSwaggerRefType(tp)) {
              throw new IllegalStateException(s"object ${obj} field $paramName should not be null.")
            }
            value
          }.filterNot(it => it == null || it == Nil || it == None || it.isInstanceOf[EmptyBox])

          refValues.flatMap(getNestedRefEntities(_, excludeTypes)) ::: resultTail
      }
    }

  }

  /**
    * exclude duplicate items for a list, if found duplicate items, previous will be kept
    * @param list to do distinct list
    * @tparam T element type
    * @return no duplicated items
    */
  private[this] implicit class DistinctList[T](list: List[T]) {
    def distinctBy[D](f: T=>D): List[T] = {
      val existsElements = ListBuffer.empty[D]
      val collectElements = ListBuffer.empty[T]
      list.foreach{ it=>
        val checkValue = f(it)
        if(!existsElements.contains(checkValue)) {
          existsElements += checkValue
          collectElements += it
        }
      }
      collectElements.toList
    }
  }

  /**
    * @param resourceDocList 
    * @return - JValue, with Swagger format, many following Strings
    *         {
    *         "definitions":{
    *           "ExampleJSON":
    *           { 
    *             "required": ["id","name","bank","banks"],    
    *             "properties":
    *             { 
    *               "id": {"type":"integer", "format":"int32"}, 
    *               "Tesobe": {"type":"string"},
    *               "bank": {"$ref": "#/definitions/BankJSON"},
    *               "banks": {"type": "array", "items":{"$ref": "#/definitions/BanksJSON"}
    *             }
    *           }
    *         } ...
    */
  // link ->https://github.com/OAI/OpenAPI-Specification/blob/master/versions/2.0.md#definitionsObject
  def loadDefinitions(resourceDocList: List[JSONFactory1_4_0.ResourceDocJson], allSwaggerDefinitionCaseClasses: Seq[AnyRef]): org.json4s.JValue = {

    // filter function: not null and not type of EnumValue, PrimaryDataBody, JObject, JArray.
    val predicate: Any => Boolean = {
      val excludeTypes: Set[Class[_]] = Set(classOf[EnumValue], classOf[ListResult[_]], classOf[PrimaryDataBody[_]], classOf[JValue])
      any => any != null && !excludeTypes.exists(_.isInstance(any))
    }

    val docEntityExamples: List[AnyRef] = (List(notSupportedYet):::
                                           resourceDocList.map(_.example_request_body.asInstanceOf[AnyRef]) :::
                                           resourceDocList.map(_.success_response_body.asInstanceOf[AnyRef])
                                          ).filter(predicate)

    val allDocExamples = getAllEntities(docEntityExamples)
    val allDocExamplesClazz = allDocExamples.map(_.getClass)

    val definitionExamples = getAllEntities(allSwaggerDefinitionCaseClasses.toList)
    val definitionExamplesClazz = definitionExamples.map(_.getClass)

    val examples = definitionExamples.filter(it => allDocExamplesClazz.contains(it.getClass)) :::
      allDocExamples.filterNot(it => definitionExamplesClazz.contains(it.getClass))


    val translatedEntities = examples
                              .distinctBy(_.getClass)
                              .filter(predicate)
                              .map(translateEntity)

    val errorMessages: Set[AnyRef] = resourceDocList.flatMap(_.error_response_bodies).toSet

    val errorDefinitions = ErrorMessages.allFields
      .filterNot(null.==)
      .filter(it => errorMessages.contains(it._2))
      .toList
      .map(it => {
        val (errorName, errorMessage) = it
        val escapedMessage = escapeJsonString(errorMessage.toString)
        s""""Error$errorName": {
        |  "properties": {
        |    "message": {
        |       "type": "string",
        |       "example": "$escapedMessage"
        |    }
        |  }
         }""".stripMargin
      })



    //Add a comma between elements of a list and make a string 
    val particularDefinitionsPart = (
        errorDefinitions :::
        translatedEntities
      ) mkString (",")
  
    //Make a final string
    val definitions = "{\"definitions\":{" + particularDefinitionsPart + "}}"
    //Make a jsonAST from a string
    try {
      parse(definitions)
    } catch {
      case e: Exception =>
        logger.error(s"Failed to parse Swagger definitions JSON: ${e.getMessage}")
        logger.error(s"JSON was: ${definitions.take(500)}...")
        throw new RuntimeException(s"Invalid JSON in Swagger definitions generation. This may be due to unescaped special characters in examples or field names. Error: ${e.getMessage}", e)
    }
  }


  /**
    * get entity type by type and value,
    * if tp is not generic, extract entity type from value
    * else if tp is generic but the nested type parameter is abstract, extract entity type from value
    * else get the nested type argument from tp
    * @param tp  type of to do extract entity type
    * @param value the value of type tp
    * @return entity type name
    */
  private def getRefEntityName(tp: TypeShape, value: Any): String = {
    val nestTypeArg = tp.innermostFirstArg

    // Object stands for a type parameter or Any here, both of which Scala counts as abstract.
    def isEntityAbstract = nestTypeArg.isAbstract || nestTypeArg.clazz == classOf[Object]

    // if tp is not generic type or tp is generic type but it's nested type argument is abstract, then get the nested type by value
    val entityClass = tp.args match {
      case args if value != null && (args.isEmpty || isEntityAbstract) => {
        val nestValue = value match {
          case Some(head::_) => head
          case Some(v) => v
          case Some(head)::_ => head
          case head::_ => head
          case other => other
        }
        nestValue.getClass
      }
      case _ => nestTypeArg.clazz
    }

    TypeShape.simpleName(entityClass)
  }

  private def isEnumeration(tp: TypeShape) = tp.clazz == classOf[Enumeration#Value]

  private val isListType: TypeShape => Boolean = _.isA(classOf[List[_]])
  private val isOptionType: TypeShape => Boolean = _.isA(classOf[Option[_]])
  private val isOptionListType: TypeShape => Boolean = tp => isOptionType(tp) && isListType(tp.arg(0))

  private def isNestEnumeration(tp: TypeShape, isOfType: TypeShape => Boolean) =
    isOfType(tp) && isEnumeration(tp.innermostFirstArg)
}

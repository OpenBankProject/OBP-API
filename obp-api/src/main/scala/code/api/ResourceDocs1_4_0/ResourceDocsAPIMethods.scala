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

import code.api.Constant.{DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, GET_DYNAMIC_RESOURCE_DOCS_TTL, GET_STATIC_RESOURCE_DOCS_TTL, HostName, PARAM_LOCALE}
import code.api.OBPRestHelper
import code.api.cache.Caching
import code.api.util.APIUtil._
import code.api.util.ApiRole.{canReadDynamicResourceDocsAtOneBank, canReadResourceDoc}
import code.api.util.ApiTag._
import code.api.util.ExampleValue.endpointMappingRequestBodyExample
import code.api.util.FutureUtil.EndpointContext
import code.api.util.NewStyle.HttpCode
import code.api.util._
import code.api.util.YAMLUtils
import code.api.v1_4_0.JSONFactory1_4_0.ResourceDocsJson
import code.api.v1_4_0.JSONFactory1_4_0
import code.api.v4_0_0.Http4s400
import code.apicollectionendpoint.DoobieApiCollectionEndpointsProvider
import code.util.Helper
import code.util.Helper.{MdcLoggable, ObpS, SILENCE_IS_GOLDEN}
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.enums.ContentParam
import com.openbankproject.commons.model.enums.ContentParam.{ALL, DYNAMIC, STATIC}
import com.openbankproject.commons.model.{BankId, ListResult, User}
import com.openbankproject.commons.util.ApiStandards._
import com.openbankproject.commons.util.{ApiVersion, ScannedApiVersion}
import net.liftweb.common.{Box, Empty, Full}
import com.openbankproject.commons.util.json
import org.json4s.JsonAST.{JField, JString, JValue}
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._

import java.util.concurrent.ConcurrentHashMap
import scala.collection.immutable
import scala.collection.immutable.{List, Nil}
import scala.concurrent.Future

// JObject creation

import scala.collection.mutable.ArrayBuffer

// So we can include resource docs from future versions
import code.api.util.ErrorMessages._
import code.util.Helper.booleanToBox
import com.openbankproject.commons.ExecutionContext.Implicits.global





trait ResourceDocsAPIMethods extends MdcLoggable {
  //needs to be a RestHelper to get access to JsonGet, JsonPost, etc.
  // We add previous APIMethods so we have access to the Resource Docs
  self: OBPRestHelper =>

  def includeTechnologyInResponse: Boolean = false

  // A named inner class rather than `new Object() { ... }`: the anonymous form gave the
  // val an inferred structural type, so every external member access went through
  // reflection (and Scala 3 refuses to infer structural types at all). Same members,
  // same behaviour, ordinary virtual dispatch.
  class ImplementationsResourceDocsImpl {

    val localResourceDocs = ArrayBuffer[ResourceDoc]()

    val implementedInApiVersion = ApiVersion.v1_4_0

    // The resource-docs / swagger / openapi endpoints are served natively by
    // `code.api.util.http4s.Http4sResourceDocs` (wired into `Http4sApp.baseServices` ahead of the
    // per-version routes). Their Lift `lazy val` handlers below are commented-out dead code, but the
    // self-documenting ResourceDoc entries must still be published so they appear in the resource-docs
    // listing (API Explorer reads this list). `getResourceDocsList` appends `localResourceDocs` to the
    // aggregated docs for the `obp` standard, so registering them here is all that is required —
    // `partialFunction` is null and no `http4sPartialFunction` is set because the routing is external.
    def getResourceDocsDescription(isBankLevelResourceDoc: Boolean) = {

      val endpointBankIdPath = if (isBankLevelResourceDoc) "/banks/BANK_ID" else ""

      s"""Get documentation about the RESTful resources on this server including example bodies for POST and PUT requests.
         |
         |This is the native data format used to document OBP endpoints. Each endpoint has a Resource Doc (a Scala case class) defined in the source code.
         |
         | This endpoint is used by OBP API Explorer to display and work with the API documentation.
         |
         | Most (but not all) fields are also available in swagger format. (The Swagger endpoint is built from Resource Docs.)
         |
         | API_VERSION is the version you want documentation about e.g. v3.0.0
         |
         | You may filter this endpoint with tags parameter e.g. ?tags=Account,Bank
         |
         | You may filter this endpoint with functions parameter e.g. ?functions=enableDisableConsumers,getConnectorMetrics
         |
         | For possible function values, see implemented_by.function in the JSON returned by this endpoint or the OBP source code or the footer of the API Explorer which produces a comma separated list of functions that reflect the server or filtering by API Explorer based on tags etc.
         |
         | You may filter this endpoint using the 'content' url parameter, e.g. ?content=dynamic
         | if set content=dynamic, only show dynamic endpoints, if content=static, only show the static endpoints. if omit this parameter, we will show all the endpoints.
         |
         | You may need some other language resource docs, now we support en_GB and es_ES at the moment.
         |
         | You can filter with api-collection-id, but api-collection-id can not be used with others together. If api-collection-id is used in URL, it will ignore all other parameters.
         |
         |See the Resource Doc endpoint for more information.
         |
         |Note: Dynamic Resource Docs are cached, TTL is ${GET_DYNAMIC_RESOURCE_DOCS_TTL} seconds
         |      Static Resource Docs are cached, TTL is ${GET_STATIC_RESOURCE_DOCS_TTL} seconds
         |
         |
         |Following are more examples:
         |${getObpApiRoot}/v4.0.0$endpointBankIdPath/resource-docs/v4.0.0/obp
         |${getObpApiRoot}/v4.0.0$endpointBankIdPath/resource-docs/v4.0.0/obp?tags=Account,Bank
         |${getObpApiRoot}/v4.0.0$endpointBankIdPath/resource-docs/v4.0.0/obp?functions=getBanks,bankById
         |${getObpApiRoot}/v4.0.0$endpointBankIdPath/resource-docs/v4.0.0/obp?locale=es_ES
         |${getObpApiRoot}/v4.0.0$endpointBankIdPath/resource-docs/v4.0.0/obp?content=static,dynamic,all
         |${getObpApiRoot}/v4.0.0$endpointBankIdPath/resource-docs/v4.0.0/obp?api-collection-id=4e866c86-60c3-4268-a221-cb0bbf1ad221
         |
         |<ul>
         |<li> operation_id is concatenation of "v", version and function and should be unique (used for DOM element IDs etc. maybe used to link to source code) </li>
         |<li> version references the version that the API call is defined in.</li>
         |<li> function is the (scala) partial function that implements this endpoint. It is unique per version of the API.</li>
         |<li> request_url is empty for the root call, else the path. It contains the standard prefix (e.g. /obp) and the implemented version (the version where this endpoint was defined) e.g. /obp/v1.2.0/resource</li>
         |<li> specified_url (recommended to use) is empty for the root call, else the path. It contains the standard prefix (e.g. /obp) and the version specified in the call e.g. /obp/v3.1.0/resource. In OBP, endpoints are first made available at the request_url, but the same resource (function call) is often made available under later versions (specified_url). To access the latest version of all endpoints use the latest version available on your OBP instance e.g. /obp/v3.1.0 - To get the original version use the request_url. We recommend to use the specified_url since non semantic improvements are more likely to be applied to later implementations of the call.</li>
         |<li> summary is a short description inline with the swagger terminology. </li>
         |<li> description may contain html markup (generated from markdown on the server).</li>
         |</ul>
      """
    }

    localResourceDocs += ResourceDoc(
      implementedInApiVersion,
      "getResourceDocsObp",
      "GET",
      "/resource-docs/API_VERSION/obp",
      "Get Resource Docs.",
      getResourceDocsDescription(false),
      EmptyBody,
      EmptyBody,
      UnknownError :: Nil,
      List(apiTagDocumentation, apiTagApi),
      Some(List(canReadResourceDoc))
    )

    localResourceDocs += ResourceDoc(
      implementedInApiVersion,
      "getBankLevelDynamicResourceDocsObp",
      "GET",
      "/banks/BANK_ID/resource-docs/API_VERSION/obp",
      "Get Bank Level Dynamic Resource Docs.",
      getResourceDocsDescription(true),
      EmptyBody,
      EmptyBody,
      UnknownError :: Nil,
      List(apiTagDocumentation, apiTagApi),
      Some(List(canReadDynamicResourceDocsAtOneBank))
    )

    localResourceDocs += ResourceDoc(
      implementedInApiVersion,
      "getResourceDocsSwagger",
      "GET",
      "/resource-docs/API_VERSION/swagger",
      "Get Swagger documentation",
      s"""Returns documentation about the RESTful resources on this server in Swagger format.
         |
         |API_VERSION is the version you want documentation about e.g. v3.0.0
         |
         |You may filter this endpoint using the 'tags' url parameter e.g. ?tags=Account,Bank
         |
         |(All endpoints are given one or more tags which for used in grouping)
         |
         |You may filter this endpoint using the 'functions' url parameter e.g. ?functions=getBanks,bankById
         |
         |(Each endpoint is implemented in the OBP Scala code by a 'function')
         |
         |See the Resource Doc endpoint for more information.
         |
         | Note: Resource Docs are cached, TTL is ${GET_DYNAMIC_RESOURCE_DOCS_TTL} seconds
         |
         |Following are more examples:
         |${getObpApiRoot}/v3.1.0/resource-docs/v3.1.0/swagger
         |${getObpApiRoot}/v3.1.0/resource-docs/v3.1.0/swagger?tags=Account,Bank
         |${getObpApiRoot}/v3.1.0/resource-docs/v3.1.0/swagger?functions=getBanks,bankById
         |${getObpApiRoot}/v3.1.0/resource-docs/v3.1.0/swagger?tags=Account,Bank,PSD2&functions=getBanks,bankById
         |
      """,
      EmptyBody,
      EmptyBody,
      UnknownError :: Nil,
      List(apiTagDocumentation, apiTagApi)
    )

    localResourceDocs += ResourceDoc(
      implementedInApiVersion,
      "getResourceDocsOpenAPI31",
      "GET",
      "/resource-docs/API_VERSION/openapi",
      "Get OpenAPI 3.1 documentation",
      s"""Returns documentation about the RESTful resources on this server in OpenAPI 3.1 format.
         |
         |API_VERSION is the version you want documentation about e.g. v6.0.0
         |
         |## Query Parameters
         |
         |You may filter this endpoint using the following optional query parameters:
         |
         |**tags** - Filter by endpoint tags (comma-separated list)
         |  • Example: ?tags=Account,Bank or ?tags=Account-Firehose
         |  • All endpoints are given one or more tags which are used for grouping
         |  • Empty values will return error OBP-10053
         |
         |**functions** - Filter by function names (comma-separated list)
         |  • Example: ?functions=getBanks,bankById
         |  • Each endpoint is implemented in the OBP Scala code by a 'function'
         |  • Empty values will return error OBP-10054
         |
         |**content** - Filter by endpoint type
         |  • Values: static, dynamic, all (case-insensitive)
         |  • static: Only show static/core API endpoints
         |  • dynamic: Only show dynamic/custom endpoints
         |  • all: Show both static and dynamic endpoints (default)
         |  • Invalid values will return error OBP-10052
         |
         |**locale** - Language for localized documentation
         |  • Example: ?locale=en_GB or ?locale=es_ES
         |  • Supported locales: en_GB, es_ES, ro_RO
         |  • Invalid locales will return error OBP-10041
         |
         |**api-collection-id** - Filter by API collection UUID
         |  • Example: ?api-collection-id=4e866c86-60c3-4268-a221-cb0bbf1ad221
         |  • Returns only endpoints belonging to the specified collection
         |  • Empty values will return error OBP-10055
         |
         |This endpoint generates OpenAPI 3.1 compliant documentation with modern JSON Schema support.
         |
         |For YAML format, use the corresponding endpoint: /resource-docs/API_VERSION/openapi.yaml
         |
         |See the Resource Doc endpoint for more information.
         |
         |Note: Resource Docs are cached, TTL is ${GET_DYNAMIC_RESOURCE_DOCS_TTL} seconds
         |
         |## Examples
         |
         |Basic usage:
         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi
         |
         |Filter by tags:
         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?tags=Account,Bank
         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?tags=Account-Firehose
         |
         |Filter by content type:
         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?content=static
         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?content=dynamic
         |
         |Filter by functions:
         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?functions=getBanks,bankById
         |
         |Combine multiple parameters:
         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?content=static&tags=Account-Firehose
         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?tags=Account,Bank,PSD2&functions=getBanks,bankById
         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?content=static&locale=en_GB&tags=Account
         |
         |Filter by API collection:
         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?api-collection-id=4e866c86-60c3-4268-a221-cb0bbf1ad221
         |
      """,
      EmptyBody,
      EmptyBody,
      InvalidApiVersionString ::
      ApiVersionNotSupported ::
      InvalidLocale ::
      InvalidContentParameter ::
      InvalidTagsParameter ::
      InvalidFunctionsParameter ::
      InvalidApiCollectionIdParameter ::
      UnknownError :: Nil,
      List(apiTagDocumentation, apiTagApi)
    )

    localResourceDocs += ResourceDoc(
      implementedInApiVersion,
      "getBankLevelDynamicResourceDocsOpenAPI31",
      "GET",
      "/banks/BANK_ID/resource-docs/API_VERSION/openapi",
      "Get Bank Level Dynamic OpenAPI 3.1 documentation",
      s"""Returns OpenAPI 3.1 documentation for the dynamic resources of one bank: its Dynamic Entities,
         |Dynamic Endpoints and Dynamic Resource Docs.
         |
         |BANK_ID is the bank whose dynamic resources you want. Use ${DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID} for the
         |system level dynamic resources, the ones that belong to no bank.
         |
         |API_VERSION is the version you want documentation about e.g. v7.0.0
         |
         |Static endpoints belong to no bank, so this document only ever contains dynamic resources. To
         |document every bank's dynamic resources at once, use /resource-docs/API_VERSION/openapi?content=dynamic
         |
         |## Query Parameters
         |
         |**tags** - Filter by endpoint tags (comma-separated list). Empty values will return error OBP-10053
         |
         |**functions** - Filter by function names (comma-separated list). Empty values will return error OBP-10054
         |
         |**locale** - Language for localized documentation, e.g. ?locale=en_GB. Invalid locales will return error OBP-10041
         |
         |For YAML format, use the corresponding endpoint: /banks/BANK_ID/resource-docs/API_VERSION/openapi.yaml
         |
         |Note: Resource Docs are cached, TTL is ${GET_DYNAMIC_RESOURCE_DOCS_TTL} seconds
         |
         |## Examples
         |
         |${getObpApiRoot}/v7.0.0/banks/${DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID}/resource-docs/v7.0.0/openapi
         |${getObpApiRoot}/v7.0.0/banks/BANK_ID/resource-docs/v7.0.0/openapi.yaml
         |
      """,
      EmptyBody,
      EmptyBody,
      BankNotFound ::
      InvalidApiVersionString ::
      ApiVersionNotSupported ::
      InvalidLocale ::
      InvalidTagsParameter ::
      InvalidFunctionsParameter ::
      UnknownError :: Nil,
      List(apiTagDocumentation, apiTagApi),
      Some(List(canReadDynamicResourceDocsAtOneBank))
    )

    implicit val formats: org.json4s.Formats = CustomJsonFormats.rolesMappedToClassesFormats

    // avoid repeat execute method getSpecialInstructions, here save the calculate results.
    private val specialInstructionMap = new ConcurrentHashMap[String, Option[String]]()
    // Find any special instructions for partialFunctionName
    def getSpecialInstructions(partialFunctionName: String):  Option[String] = {
      logger.trace(s"ResourceDocsAPIMethods.getSpecialInstructions.specialInstructionMap.size is ${specialInstructionMap.size()}")
      specialInstructionMap.computeIfAbsent(partialFunctionName, _ => {
        // The files should be placed in a folder called special_instructions_for_resources folder inside the src resources folder
        // Each file should match a partial function name or it will be ignored.
        // The format of the file should be mark down.
        val filename = s"/special_instructions_for_resources/${partialFunctionName}.md"
        logger.trace(s"getSpecialInstructions getting $filename")
        val source = Option(getClass.getResourceAsStream(filename))
          .map(is => scala.io.Source.fromInputStream(is, "UTF-8").mkString)
        logger.trace(s"getSpecialInstructions source is $source")
        source match {
          case Some(payload) =>
            logger.trace(s"getSpecialInstructions payload is $payload")
            Some(payload)
          case None =>
            logger.trace(s"getSpecialInstructions Could not find / load $filename")
            None
        }
      })
    }

    def getResourceDocsList(requestedApiVersion : ApiVersion) : Option[List[ResourceDoc]] =
    {

      // Determine if the partialFunctionName is due to be "featured" in API Explorer etc.
      // "Featured" means shown at the top of the list or so.
      def getIsFeaturedApi(partialFunctionName: String) : Boolean = {
        val partialFunctionNames = APIUtil.getPropsValue("featured_apis") match {
          case Full(v) =>
            v.split(",").map(_.trim).toList
          case _ =>
            List()
        }
        partialFunctionNames.filter(_ == partialFunctionName).length > 0
      }


      // Return a different list of resource docs depending on the version being called.
      // For instance 1_3_0 will have the docs for 1_3_0 and 1_2_1 (when we started adding resource docs) etc.

      logger.debug(s"getResourceDocsList says requestedApiVersion is $requestedApiVersion")

      // ResourceDocRegistry is the single source of truth for both this per-version dispatch and
      // APIUtil.allStaticResourceDocs' global operation-id union -- see that object's doc comment.
      val resourceDocs = ResourceDocRegistry.docsFor(requestedApiVersion)

      logger.debug(s"There are ${resourceDocs.length} resource docs available to $requestedApiVersion")

      val activePlusLocalResourceDocs = ArrayBuffer[ResourceDoc]()

      activePlusLocalResourceDocs ++= resourceDocs
      requestedApiVersion match
      {
        // only `obp` standard show the `localResourceDocs`
        case version: ScannedApiVersion 
          if(version.apiStandard == obp.toString) => 
            activePlusLocalResourceDocs ++= localResourceDocs
        case _ => ; // all other standards only show their own apis.
      }


      // Add any featured status and special instructions from Props

      val theResourceDocs = for {
        x <- activePlusLocalResourceDocs

        y = x.copy(
          isFeatured = getIsFeaturedApi(x.partialFunctionName),
          specialInstructions = getSpecialInstructions(x.partialFunctionName),
          requestUrl =  s"/${x.implementedInApiVersion.urlPrefix}/${x.implementedInApiVersion.vDottedApiVersion}${x.requestUrl}", // This is the "implemented" in url
          specifiedUrl = Some(s"/${x.implementedInApiVersion.urlPrefix}/${requestedApiVersion.vDottedApiVersion}${x.requestUrl}"), // This is the "specified" in url when we call the resourceDoc api
        )
      } yield {
        y.connectorMethods = x.connectorMethods // scala language bug, var field can't be kept when do copy, it must reset itself manually.
        y
      }


      logger.debug(s"There are ${theResourceDocs.length} resource docs (including local) available to $requestedApiVersion")

      // Sort by endpoint, verb. Thus / is shown first then /accounts and /banks etc. Seems to read quite well like that.
      Some(theResourceDocs.toList.sortBy(rd => (rd.requestUrl, rd.requestVerb)))
    }





//    // TODO constrain version?
//    // strip the leading v
//    def cleanApiVersionString (version: String) : String = {
//      version.stripPrefix("v").stripPrefix("V")
//    }


    /**
     * 
     * @param requestedApiVersion
     * @param resourceDocTags
     * @param partialFunctionNames
     * @param contentParam if this is Some(`true`), only show dynamic endpoints, if Some(`false`), only show static. If it is None,  we will show all.  default is None
     * @return
     */
    def getStaticResourceDocsObpCached(
      requestedApiVersionString: String,
      resourceDocTags: Option[List[ResourceDocTag]],
      partialFunctionNames: Option[List[String]],
      locale: Option[String],
      isVersion4OrHigher: Boolean
    ) = {
      logger.debug(s"Generating OBP-getStaticResourceDocsObpCached requestedApiVersion is $requestedApiVersionString")
      val requestedApiVersion  = ApiVersionUtils.valueOf(requestedApiVersionString)
      resourceDocsToResourceDocJson(getResourceDocsList(requestedApiVersion), resourceDocTags, partialFunctionNames, isVersion4OrHigher, locale)
  }

    /**
     *
     * @param requestedApiVersion
     * @param resourceDocTags
     * @param partialFunctionNames
     * @param contentParam if this is Some(`true`), only show dynamic endpoints, if Some(`false`), only show static. If it is None,  we will show all.  default is None
     * @return
     */
    def getAllResourceDocsObpCached(
      requestedApiVersionString: String,
      resourceDocTags: Option[List[ResourceDocTag]],
      partialFunctionNames: Option[List[String]],
      locale: Option[String],
      contentParam: Option[ContentParam],
      isVersion4OrHigher: Boolean
    ) = {
      logger.debug(s"Generating getAllResourceDocsObpCached-Docs requestedApiVersion is $requestedApiVersionString")
      val requestedApiVersion = ApiVersionUtils.valueOf(requestedApiVersionString)

      // Always recompute specifiedUrl per-request. specifiedUrl is a var on a shared
      // ResourceDoc instance; if we kept the existing value (the prior `case Some(_) => it`
      // shortcut), a request for /obp/v7.0.0/resource-docs would inherit a stale value set
      // by an earlier request and return the wrong URL.
      //
      // Dynamic-entity / dynamic-endpoint docs are served ONLY under their own prefix
      // (/obp/dynamic-entity/... , /obp/dynamic-endpoint/...) by Http4sDynamicEntity /
      // Http4sDynamicEndpoint — they are NOT reachable at the requested version, unlike
      // normal versioned docs which the bridge cascade makes reachable at /obp/${version}/...
      // So they must keep their dynamic-* prefix here, matching getResourceDocsObpDynamicCached.
      // (Commit efb97531e over-corrected this branch to always use the requested version,
      // which made API Explorer render dynamic-entity CRUD URLs as /obp/v7.0.0/<entity> — a 404.)
      //
      // The exception is v7.0.0, which serves Dynamic Entity records at its own URLs,
      // /obp/v7.0.0/banks/BANK_ID/dynamic-entities/... (BANK_ID a bank's id or SYS). Its listing
      // documents those, with v7.0.0 operation ids, in place of the unversioned ones.
      val dynamicDocs = allDynamicResourceDocsIn(requestedApiVersion)
        .map { it =>
          it.specifiedUrl =
            if (it.partialFunctionName.startsWith("dynamicEntity") && it.implementedInApiVersion == ApiVersion.v7_0_0)
              Some(s"/${it.implementedInApiVersion.urlPrefix}/${ApiVersion.v7_0_0}${it.requestUrl}")
            else if (it.partialFunctionName.startsWith("dynamicEntity"))
              Some(s"/${it.implementedInApiVersion.urlPrefix}/${ApiVersion.`dynamic-entity`}${it.requestUrl}")
            else
              Some(s"/${it.implementedInApiVersion.urlPrefix}/${ApiVersion.`dynamic-endpoint`}${it.requestUrl}")
          it
        }

      val filteredDocs = resourceDocTags match {
        // We have tags
        case Some(tags) => {
          // This can create duplicates to use toSet below
          for {
            r <- dynamicDocs
            t <- tags
            if r.tags.contains(t)
          } yield {
            r
          }
        }
        // tags param was not mentioned in url or was empty, so return all
        case None => dynamicDocs
      }

      val staticDocs = getResourceDocsList(requestedApiVersion)

      // Only the `obp` standard shows dynamic docs (they are served under /obp/dynamic-entity/...
      // and /obp/dynamic-endpoint/...). Other standards (BG, UK, ...) only show their own apis,
      // mirroring the localResourceDocs guard in getResourceDocsList.
      val allDocs = requestedApiVersion match {
        case version: ScannedApiVersion if version.apiStandard == obp.toString =>
          staticDocs.map(_ ++ filteredDocs)
        case _ => staticDocs
      }

      resourceDocsToResourceDocJson(allDocs, resourceDocTags, partialFunctionNames, isVersion4OrHigher, locale)
  
    }
    
    def getResourceDocsObpDynamicCached(
      resourceDocTags: Option[List[ResourceDocTag]],
      partialFunctionNames: Option[List[String]],
      locale: Option[String],
      bankId: Option[String],
      isVersion4OrHigher: Boolean
    ) = {
      // Always reset specifiedUrl to the dynamic-* prefix for the dynamic-content endpoint
      // (don't keep a stale value left over from a different aggregated request that may have
      // overwritten this var on the shared ResourceDoc).
      val dynamicDocs = allDynamicResourceDocs
        .filter(rd => bankId.forall(space => APIUtil.dynamicResourceDocBelongsToSpace(rd, space)))
        .map { it =>
          it.specifiedUrl = if (it.partialFunctionName.startsWith("dynamicEntity")) Some(s"/${it.implementedInApiVersion.urlPrefix}/${ApiVersion.`dynamic-entity`}${it.requestUrl}") else Some(s"/${it.implementedInApiVersion.urlPrefix}/${ApiVersion.`dynamic-endpoint`}${it.requestUrl}")
          it
        }
        .toList

      val filteredDocs = resourceDocTags match {
        // We have tags
        case Some(tags) => {
          // This can create duplicates to use toSet below
          for {
            r <- dynamicDocs
            t <- tags
            if r.tags.contains(t)
          } yield {
            r
          }
        }
        // tags param was not mentioned in url or was empty, so return all
        case None => dynamicDocs
      }

      resourceDocsToResourceDocJson(Some(filteredDocs), resourceDocTags, partialFunctionNames, isVersion4OrHigher, locale)
      
    }



    private def resourceDocsToResourceDocJson(
      rd: Option[List[ResourceDoc]],
      resourceDocTags: Option[List[ResourceDocTag]],
      partialFunctionNames: Option[List[String]],
      isVersion4OrHigher: Boolean,
      locale: Option[String]
    ): Option[ResourceDocsJson] = {
      for {
        resourceDocs <- rd
      } yield {
        // Filter
        val rdFiltered = ResourceDocsAPIMethodsUtil.filterResourceDocs(resourceDocs, resourceDocTags, partialFunctionNames)
        // Format the data as json
        JSONFactory1_4_0.createResourceDocsJson(rdFiltered, isVersion4OrHigher, locale, includeTechnology = includeTechnologyInResponse)
      }
    }

//    def getResourceDocsDescription(isBankLevelResourceDoc: Boolean) = {
//
//      val endpointBankIdPath = if (isBankLevelResourceDoc) "/banks/BANK_ID" else ""
//
//      s"""Get documentation about the RESTful resources on this server including example bodies for POST and PUT requests.
//         |
//         |This is the native data format used to document OBP endpoints. Each endpoint has a Resource Doc (a Scala case class) defined in the source code.
//         |
//         | This endpoint is used by OBP API Explorer to display and work with the API documentation.
//         |
//         | Most (but not all) fields are also available in swagger format. (The Swagger endpoint is built from Resource Docs.)
//         |
//         | API_VERSION is the version you want documentation about e.g. v3.0.0
//         |
//         | You may filter this endpoint with tags parameter e.g. ?tags=Account,Bank
//         |
//         | You may filter this endpoint with functions parameter e.g. ?functions=enableDisableConsumers,getConnectorMetrics
//         |
//         | For possible function values, see implemented_by.function in the JSON returned by this endpoint or the OBP source code or the footer of the API Explorer which produces a comma separated list of functions that reflect the server or filtering by API Explorer based on tags etc.
//         |
//         | You may filter this endpoint using the 'content' url parameter, e.g. ?content=dynamic
//         | if set content=dynamic, only show dynamic endpoints, if content=static, only show the static endpoints. if omit this parameter, we will show all the endpoints.
//         |
//         | You may need some other language resource docs, now we support en_GB and es_ES at the moment.
//         |
//         | You can filter with api-collection-id, but api-collection-id can not be used with others together. If api-collection-id is used in URL, it will ignore all other parameters.
//         |
//         |See the Resource Doc endpoint for more information.
//         |
//         |Note: Dynamic Resource Docs are cached, TTL is ${GET_DYNAMIC_RESOURCE_DOCS_TTL} seconds
//         |      Static Resource Docs are cached, TTL is ${GET_STATIC_RESOURCE_DOCS_TTL} seconds
//         |
//         |
//         |Following are more examples:
//         |${getObpApiRoot}/v4.0.0$endpointBankIdPath/resource-docs/v4.0.0/obp
//         |${getObpApiRoot}/v4.0.0$endpointBankIdPath/resource-docs/v4.0.0/obp?tags=Account,Bank
//         |${getObpApiRoot}/v4.0.0$endpointBankIdPath/resource-docs/v4.0.0/obp?functions=getBanks,bankById
//         |${getObpApiRoot}/v4.0.0$endpointBankIdPath/resource-docs/v4.0.0/obp?locale=es_ES
//         |${getObpApiRoot}/v4.0.0$endpointBankIdPath/resource-docs/v4.0.0/obp?content=static,dynamic,all
//         |${getObpApiRoot}/v4.0.0$endpointBankIdPath/resource-docs/v4.0.0/obp?api-collection-id=4e866c86-60c3-4268-a221-cb0bbf1ad221
//         |
//         |<ul>
//         |<li> operation_id is concatenation of "v", version and function and should be unique (used for DOM element IDs etc. maybe used to link to source code) </li>
//         |<li> version references the version that the API call is defined in.</li>
//         |<li> function is the (scala) partial function that implements this endpoint. It is unique per version of the API.</li>
//         |<li> request_url is empty for the root call, else the path. It contains the standard prefix (e.g. /obp) and the implemented version (the version where this endpoint was defined) e.g. /obp/v1.2.0/resource</li>
//         |<li> specified_url (recommended to use) is empty for the root call, else the path. It contains the standard prefix (e.g. /obp) and the version specified in the call e.g. /obp/v3.1.0/resource. In OBP, endpoints are first made available at the request_url, but the same resource (function call) is often made available under later versions (specified_url). To access the latest version of all endpoints use the latest version available on your OBP instance e.g. /obp/v3.1.0 - To get the original version use the request_url. We recommend to use the specified_url since non semantic improvements are more likely to be applied to later implementations of the call.</li>
//         |<li> summary is a short description inline with the swagger terminology. </li>
//         |<li> description may contain html markup (generated from markdown on the server).</li>
//         |</ul>
//      """
//    }
//
//
//    localResourceDocs += ResourceDoc(
//      getResourceDocsObp,
//      implementedInApiVersion,
//      "getResourceDocsObp",
//      "GET",
//      "/resource-docs/API_VERSION/obp",
//      "Get Resource Docs.",
//      getResourceDocsDescription(false),
//      EmptyBody,
//      EmptyBody,
//      UnknownError :: Nil,
//      List(apiTagDocumentation, apiTagApi),
//      Some(List(canReadResourceDoc))
//    )
//
//    def resourceDocsRequireRole = APIUtil.getPropsAsBoolValue("resource_docs_requires_role", false)
//    // Provides resource documents so that API Explorer (or other apps) can display API documentation
//    // Note: description uses html markup because original markdown doesn't easily support "_" and there are multiple versions of markdown.
//    lazy val getResourceDocsObp : OBPEndpoint = {
//      case "resource-docs" :: requestedApiVersionString :: "obp" :: Nil JsonGet _ => {
//        val (tags, partialFunctions, locale, contentParam, apiCollectionIdParam) = ResourceDocsAPIMethodsUtil.getParams()
//        cc =>
//          implicit val ec = EndpointContext(Some(cc))
//          getApiLevelResourceDocs(cc,requestedApiVersionString, tags, partialFunctions, locale, contentParam, apiCollectionIdParam,false)
//      }
//    }
//
//    // Note: getResourceDocsObpV400 intentionally has NO ResourceDoc registration.
//    // It shares the URL "/resource-docs/API_VERSION/obp" + GET with getResourceDocsObp
//    // (registered above). One ResourceDoc entry per (URL, verb) is enough; registering
//    // both produced a duplicate that broke the v7 aggregation dedup.
//    lazy val getResourceDocsObpV400 : OBPEndpoint = {
//      case "resource-docs" :: requestedApiVersionString :: "obp" :: Nil JsonGet _ => {
//        val (tags, partialFunctions, locale, contentParam, apiCollectionIdParam) = ResourceDocsAPIMethodsUtil.getParams()
//        cc =>
//          implicit val ec = EndpointContext(Some(cc))
//          getApiLevelResourceDocs(cc,requestedApiVersionString, tags, partialFunctions, locale, contentParam, apiCollectionIdParam,true)
//      }
//    }
//
//    //API level just mean, this response will be forward to liftweb directly.
//    private def getApiLevelResourceDocs(
//      cc: CallContext,
//      requestedApiVersionString: String,
//      tags: Option[List[ResourceDocTag]],
//      partialFunctions: Option[List[String]],
//      locale: Option[String],
//      contentParam: Option[ContentParam],
//      apiCollectionIdParam: Option[String],
//      isVersion4OrHigher: Boolean,
//    ) = {
//        for {
//          (u: Box[User], callContext: Option[CallContext]) <- resourceDocsRequireRole match {
//            case false => anonymousAccess(cc)
//            case true => authenticatedAccess(cc) // If set resource_docs_requires_role=true, we need check the authentication
//          }
//          _ <- resourceDocsRequireRole match {
//            case false => Future(())
//            case true => // If set resource_docs_requires_role=true, we need check the roles as well
//                NewStyle.function.hasAtLeastOneEntitlement(failMsg = UserHasMissingRoles + canReadResourceDoc.toString)("", u.map(_.userId).getOrElse(""), ApiRole.canReadResourceDoc :: Nil, cc.callContext)
//          }
//          requestedApiVersion <- NewStyle.function.tryons(s"$InvalidApiVersionString $requestedApiVersionString", 400, callContext) {ApiVersionUtils.valueOf(requestedApiVersionString)}
//          _ <- Helper.booleanToFuture(s"$ApiVersionNotSupported $requestedApiVersionString", 400, callContext)(versionIsAllowed(requestedApiVersion))
//          _ <- if (locale.isDefined) {
//            Helper.booleanToFuture(failMsg = s"$InvalidLocale Current Locale is ${locale.get}" intern(), cc = cc.callContext) {
//              APIUtil.obpLocaleValidation(locale.get) == SILENCE_IS_GOLDEN
//            }
//          } else {
//            Future.successful(true)
//          }
//          cacheKey = APIUtil.createResourceDocCacheKey(
//            None,
//            requestedApiVersionString,
//            tags,
//            partialFunctions,
//            locale,
//            contentParam,
//            apiCollectionIdParam,
//            Some(isVersion4OrHigher)
//          )
//          json <- locale match {
//            case _ if (apiCollectionIdParam.isDefined) =>
//              NewStyle.function.tryons(s"$UnknownError Can not prepare OBP resource docs.", 500, callContext) {
//                val operationIds = DoobieApiCollectionEndpointsProvider.getApiCollectionEndpoints(apiCollectionIdParam.getOrElse("")).map(_.operationId).map(getObpFormatOperationId)
//                val resourceDocs = ResourceDoc.getResourceDocs(operationIds)
//                val resourceDocsJson = JSONFactory1_4_0.createResourceDocsJson(resourceDocs, isVersion4OrHigher, locale, includeTechnology = includeTechnologyInResponse)
//                val resourceDocsJsonJValue = Full(resourceDocsJsonToJsonResponse(resourceDocsJson))
//                resourceDocsJsonJValue.map(successJsonResponse(_))
//              }
//            case _ =>
//              contentParam match {
//                case Some(DYNAMIC) =>{
//                  NewStyle.function.tryons(s"$UnknownError Can not prepare OBP resource docs.", 500, callContext) {
//                    val cacheValueFromRedis = Caching.getDynamicResourceDocCache(cacheKey)
//                    val dynamicDocs: Box[JValue] =
//                      if (cacheValueFromRedis.isDefined) {
//                        Full(json.parse(cacheValueFromRedis.get))
//                      } else {
//                        val resourceDocJson = getResourceDocsObpDynamicCached(tags, partialFunctions, locale, None, false)
//                        val resourceDocJsonJValue = resourceDocJson.map(resourceDocsJsonToJsonResponse).head
//                        val jsonString = json.compactRender(resourceDocJsonJValue)
//                        Caching.setDynamicResourceDocCache(cacheKey, jsonString)
//                        Full(resourceDocJsonJValue)
//                      }
//                    dynamicDocs.map(successJsonResponse(_))
//                  }
//                }
//                case Some(STATIC) => {
//                  NewStyle.function.tryons(s"$UnknownError Can not prepare OBP resource docs.", 500, callContext) {
//                    val cacheValueFromRedis = Caching.getStaticResourceDocCache(cacheKey)
//                    val staticDocs: Box[JValue] =
//                      if (cacheValueFromRedis.isDefined) {
//                        Full(json.parse(cacheValueFromRedis.get))
//                      } else {
//                        val resourceDocJson = getStaticResourceDocsObpCached(requestedApiVersionString, tags, partialFunctions, locale, isVersion4OrHigher)
//                        val resourceDocJsonJValue = resourceDocJson.map(resourceDocsJsonToJsonResponse).head
//                        val jsonString = json.compactRender(resourceDocJsonJValue)
//                        Caching.setStaticResourceDocCache(cacheKey, jsonString)
//                        Full(resourceDocJsonJValue)
//                      }
//                    staticDocs.map(successJsonResponse(_))
//                  }
//                }
//                case _ => {
//                  NewStyle.function.tryons(s"$UnknownError Can not prepare OBP resource docs.", 500, callContext) {
//                    val cacheValueFromRedis = Caching.getAllResourceDocCache(cacheKey)
//                    val bothStaticAndDyamicDocs: Box[JValue] =
//                      if (cacheValueFromRedis.isDefined) {
//                        Full(json.parse(cacheValueFromRedis.get))
//                      } else {
//                        val resourceDocJson = getAllResourceDocsObpCached(requestedApiVersionString, tags, partialFunctions, locale, contentParam, isVersion4OrHigher)
//                        val resourceDocJsonJValue = resourceDocJson.map(resourceDocsJsonToJsonResponse).head
//                        val jsonString = json.compactRender(resourceDocJsonJValue)
//                        Caching.setAllResourceDocCache(cacheKey, jsonString)
//                        Full(resourceDocJsonJValue)
//                      }
//                    bothStaticAndDyamicDocs.map(successJsonResponse(_))
//                  }
//                }
//              }
//          }
//        } yield {
//          (json, HttpCode.`200`(callContext))
//        }
//    }

//    localResourceDocs += ResourceDoc(
//      getBankLevelDynamicResourceDocsObp,
//      implementedInApiVersion,
//      nameOf(getBankLevelDynamicResourceDocsObp),
//      "GET",
//      "/banks/BANK_ID/resource-docs/API_VERSION/obp",
//      "Get Bank Level Dynamic Resource Docs.",
//      getResourceDocsDescription(true),
//      EmptyBody,
//      EmptyBody,
//      UnknownError :: Nil,
//      List(apiTagDocumentation, apiTagApi),
//      Some(List(canReadDynamicResourceDocsAtOneBank))
//    )
//
//    // Provides resource documents so that API Explorer (or other apps) can display API documentation
//    // Note: description uses html markup because original markdown doesn't easily support "_" and there are multiple versions of markdown.
//    def getBankLevelDynamicResourceDocsObp : OBPEndpoint = {
//      case "banks" :: bankId :: "resource-docs" :: requestedApiVersionString :: "obp" :: Nil JsonGet _ => {
//        val (tags, partialFunctions, locale, contentParam, apiCollectionIdParam) = ResourceDocsAPIMethodsUtil.getParams()
//        cc =>
//          for {
//            (u: Box[User], callContext: Option[CallContext]) <- resourceDocsRequireRole match {
//              case false => anonymousAccess(cc)
//              case true => authenticatedAccess(cc) // If set resource_docs_requires_role=true, we need check the authentication
//            }
//            _ <- if (locale.isDefined) {
//              Helper.booleanToFuture(failMsg = s"$InvalidLocale Current Locale is ${locale.get}" intern(), cc = cc.callContext) {
//                APIUtil.obpLocaleValidation(locale.get) == SILENCE_IS_GOLDEN
//              }
//            } else {
//              Future.successful(true)
//            }
//            (_, callContext) <- NewStyle.function.getBank(BankId(bankId), Option(cc))
//            _ <- resourceDocsRequireRole match {
//              case false => Future(())
//              case true => // If set resource_docs_requires_role=true, we need check the the roles as well
//                NewStyle.function.hasAtLeastOneEntitlement(failMsg = UserHasMissingRoles + ApiRole.canReadDynamicResourceDocsAtOneBank.toString)(
//                  bankId, u.map(_.userId).getOrElse(""), ApiRole.canReadDynamicResourceDocsAtOneBank::Nil, cc.callContext
//                )
//            }
//            requestedApiVersion <- NewStyle.function.tryons(s"$InvalidApiVersionString $requestedApiVersionString", 400, callContext) {ApiVersionUtils.valueOf(requestedApiVersionString)}
//            cacheKey = APIUtil.createResourceDocCacheKey(
//              Some(bankId),
//              requestedApiVersionString,
//              tags,
//              partialFunctions,
//              locale,
//              contentParam,
//              apiCollectionIdParam,
//              None)
//            json <- NewStyle.function.tryons(s"$UnknownError Can not create dynamic resource docs.", 400, callContext) {
//              val cacheValueFromRedis = Caching.getDynamicResourceDocCache(cacheKey)
//              if (cacheValueFromRedis.isDefined) {
//                json.parse(cacheValueFromRedis.get)
//              } else {
//                val resourceDocJson = getResourceDocsObpDynamicCached(tags, partialFunctions, locale, None, false)
//                val resourceDocJsonJValue = resourceDocJson.map(resourceDocsJsonToJsonResponse).head
//                val jsonString = json.compactRender(resourceDocJsonJValue)
//                Caching.setDynamicResourceDocCache(cacheKey, jsonString)
//                resourceDocJsonJValue
//              }
//            }
//          } yield {
//            (Full(json), HttpCode.`200`(callContext))
//          }
//      }
//    }


//    localResourceDocs += ResourceDoc(
//      getResourceDocsSwagger,
//      implementedInApiVersion,
//      "getResourceDocsSwagger",
//      "GET",
//      "/resource-docs/API_VERSION/swagger",
//      "Get Swagger documentation",
//      s"""Returns documentation about the RESTful resources on this server in Swagger format.
//         |
//         |API_VERSION is the version you want documentation about e.g. v3.0.0
//         |
//         |You may filter this endpoint using the 'tags' url parameter e.g. ?tags=Account,Bank
//         |
//         |(All endpoints are given one or more tags which for used in grouping)
//         |
//         |You may filter this endpoint using the 'functions' url parameter e.g. ?functions=getBanks,bankById
//         |
//         |(Each endpoint is implemented in the OBP Scala code by a 'function')
//         |
//         |See the Resource Doc endpoint for more information.
//         |
//         | Note: Resource Docs are cached, TTL is ${GET_DYNAMIC_RESOURCE_DOCS_TTL} seconds
//         |
//         |Following are more examples:
//         |${getObpApiRoot}/v3.1.0/resource-docs/v3.1.0/swagger
//         |${getObpApiRoot}/v3.1.0/resource-docs/v3.1.0/swagger?tags=Account,Bank
//         |${getObpApiRoot}/v3.1.0/resource-docs/v3.1.0/swagger?functions=getBanks,bankById
//         |${getObpApiRoot}/v3.1.0/resource-docs/v3.1.0/swagger?tags=Account,Bank,PSD2&functions=getBanks,bankById
//         |
//      """,
//      EmptyBody,
//      EmptyBody,
//      UnknownError :: Nil,
//      List(apiTagDocumentation, apiTagApi)
//    )
//
//    // Note: Swagger format requires special character escaping because it builds JSON via string concatenation (unlike OBP/OpenAPI formats which use case class serialization)
//
//    def getResourceDocsSwagger : OBPEndpoint = {
//      case "resource-docs" :: requestedApiVersionString :: "swagger" :: Nil JsonGet _ => {
//        cc => {
//          implicit val ec = EndpointContext(Some(cc))
//          val (resourceDocTags, partialFunctions, locale, contentParam,  apiCollectionIdParam) = ResourceDocsAPIMethodsUtil.getParams()
//          for {
//            (u: Box[User], callContext: Option[CallContext]) <- if (resourceDocsRequireRole) {
//              authenticatedAccess(cc)
//            } else {
//              anonymousAccess(cc)
//            }
//            _ <- if (resourceDocsRequireRole) {
//              NewStyle.function.hasAtLeastOneEntitlement(failMsg = UserHasMissingRoles + canReadResourceDoc.toString)("", u.map(_.userId).getOrElse(""), ApiRole.canReadResourceDoc :: Nil, cc.callContext)
//            } else {
//              Future(())
//            }
//            requestedApiVersion <- NewStyle.function.tryons(s"$InvalidApiVersionString Current Version is $requestedApiVersionString", 400, cc.callContext) {
//              ApiVersionUtils.valueOf(requestedApiVersionString)
//            }
//            _ <- Helper.booleanToFuture(failMsg = s"$ApiVersionNotSupported Current Version is $requestedApiVersionString", cc=cc.callContext) {
//              versionIsAllowed(requestedApiVersion)
//            }
//            _ <- if (locale.isDefined) {
//              Helper.booleanToFuture(failMsg = s"$InvalidLocale Current Locale is ${locale.get}" intern(), cc = cc.callContext) {
//                APIUtil.obpLocaleValidation(locale.get) == SILENCE_IS_GOLDEN
//              }
//            } else {
//              Future.successful(true)
//            }
//            isVersion4OrHigher = true
//            cacheKey = APIUtil.createResourceDocCacheKey(
//              None,
//              requestedApiVersionString,
//              resourceDocTags,
//              partialFunctions,
//              locale,
//              contentParam,
//              apiCollectionIdParam,
//              Some(isVersion4OrHigher)
//            )
//            cacheValueFromRedis = Caching.getStaticSwaggerDocCache(cacheKey)
//
//            swaggerJValue <- if (cacheValueFromRedis.isDefined) {
//              NewStyle.function.tryons(s"$UnknownError Can not convert internal swagger file from cache.", 400, cc.callContext) {json.parse(cacheValueFromRedis.get)}
//            } else {
//              NewStyle.function.tryons(s"$UnknownError Can not convert internal swagger file.", 400, cc.callContext) {
//                val resourceDocsJsonFiltered = locale match {
//                  case _ if (apiCollectionIdParam.isDefined) =>
//                    val operationIds = DoobieApiCollectionEndpointsProvider.getApiCollectionEndpoints(apiCollectionIdParam.getOrElse("")).map(_.operationId).map(getObpFormatOperationId)
//                    val resourceDocs = ResourceDoc.getResourceDocs(operationIds)
//                    val resourceDocsJson = JSONFactory1_4_0.createResourceDocsJson(resourceDocs, isVersion4OrHigher, locale, includeTechnology = includeTechnologyInResponse)
//                    resourceDocsJson.resource_docs
//                  case _ =>
//                    contentParam match {
//                      case Some(DYNAMIC) =>
//                        getResourceDocsObpDynamicCached(resourceDocTags, partialFunctions, locale, None, isVersion4OrHigher).head.resource_docs
//                      case Some(STATIC) => {
//                        getStaticResourceDocsObpCached(requestedApiVersionString, resourceDocTags, partialFunctions, locale, isVersion4OrHigher).head.resource_docs
//                      }
//                      case _ => {
//                        getAllResourceDocsObpCached(requestedApiVersionString, resourceDocTags, partialFunctions, locale, contentParam, isVersion4OrHigher).head.resource_docs
//                      }
//                    }
//                }
//                convertResourceDocsToSwaggerJvalueAndSetCache(cacheKey, requestedApiVersionString, resourceDocsJsonFiltered)
//              }
//            }
//          } yield {
//            (swaggerJValue, HttpCode.`200`(cc.callContext))
//          }
//        }
//      }
//    }

//    localResourceDocs += ResourceDoc(
//      getResourceDocsOpenAPI31,
//      implementedInApiVersion,
//      "getResourceDocsOpenAPI31",
//      "GET",
//      "/resource-docs/API_VERSION/openapi",
//      "Get OpenAPI 3.1 documentation",
//      s"""Returns documentation about the RESTful resources on this server in OpenAPI 3.1 format.
//         |
//         |API_VERSION is the version you want documentation about e.g. v6.0.0
//         |
//         |## Query Parameters
//         |
//         |You may filter this endpoint using the following optional query parameters:
//         |
//         |**tags** - Filter by endpoint tags (comma-separated list)
//         |  • Example: ?tags=Account,Bank or ?tags=Account-Firehose
//         |  • All endpoints are given one or more tags which are used for grouping
//         |  • Empty values will return error OBP-10053
//         |
//         |**functions** - Filter by function names (comma-separated list)
//         |  • Example: ?functions=getBanks,bankById
//         |  • Each endpoint is implemented in the OBP Scala code by a 'function'
//         |  • Empty values will return error OBP-10054
//         |
//         |**content** - Filter by endpoint type
//         |  • Values: static, dynamic, all (case-insensitive)
//         |  • static: Only show static/core API endpoints
//         |  • dynamic: Only show dynamic/custom endpoints
//         |  • all: Show both static and dynamic endpoints (default)
//         |  • Invalid values will return error OBP-10052
//         |
//         |**locale** - Language for localized documentation
//         |  • Example: ?locale=en_GB or ?locale=es_ES
//         |  • Supported locales: en_GB, es_ES, ro_RO
//         |  • Invalid locales will return error OBP-10041
//         |
//         |**api-collection-id** - Filter by API collection UUID
//         |  • Example: ?api-collection-id=4e866c86-60c3-4268-a221-cb0bbf1ad221
//         |  • Returns only endpoints belonging to the specified collection
//         |  • Empty values will return error OBP-10055
//         |
//         |This endpoint generates OpenAPI 3.1 compliant documentation with modern JSON Schema support.
//         |
//         |For YAML format, use the corresponding endpoint: /resource-docs/API_VERSION/openapi.yaml
//         |
//         |See the Resource Doc endpoint for more information.
//         |
//         |Note: Resource Docs are cached, TTL is ${GET_DYNAMIC_RESOURCE_DOCS_TTL} seconds
//         |
//         |## Examples
//         |
//         |Basic usage:
//         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi
//         |
//         |Filter by tags:
//         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?tags=Account,Bank
//         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?tags=Account-Firehose
//         |
//         |Filter by content type:
//         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?content=static
//         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?content=dynamic
//         |
//         |Filter by functions:
//         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?functions=getBanks,bankById
//         |
//         |Combine multiple parameters:
//         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?content=static&tags=Account-Firehose
//         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?tags=Account,Bank,PSD2&functions=getBanks,bankById
//         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?content=static&locale=en_GB&tags=Account
//         |
//         |Filter by API collection:
//         |${getObpApiRoot}/v6.0.0/resource-docs/v6.0.0/openapi?api-collection-id=4e866c86-60c3-4268-a221-cb0bbf1ad221
//         |
//      """,
//      EmptyBody,
//      EmptyBody,
//      InvalidApiVersionString ::
//      ApiVersionNotSupported ::
//      InvalidLocale ::
//      InvalidContentParameter ::
//      InvalidTagsParameter ::
//      InvalidFunctionsParameter ::
//      InvalidApiCollectionIdParameter ::
//      UnknownError :: Nil,
//      List(apiTagDocumentation, apiTagApi)
//    )
//
//    // Note: OpenAPI 3.1 YAML endpoint (/resource-docs/API_VERSION/openapi.yaml)
//    // is implemented using Lift's serve mechanism in ResourceDocs140.scala to properly
//    // handle YAML content type. It provides the same functionality as the JSON endpoint
//    // but returns OpenAPI documentation in YAML format instead of JSON.
//
//    /**
//     * OpenAPI 3.1 endpoint with comprehensive parameter validation.
//     *
//     * This endpoint generates OpenAPI 3.1 documentation with the following validated query parameters:
//     * - tags: Comma-separated list of tags to filter endpoints (e.g., ?tags=Account,Bank)
//     * - functions: Comma-separated list of function names to filter endpoints
//     * - content: Filter type - "static", "dynamic", or "all"
//     * - locale: Language code for localization (e.g., "en_GB", "es_ES")
//     * - api-collection-id: UUID to filter by specific API collection
//     *
//     * Parameter validation guards ensure:
//     * - Empty parameters (e.g., ?tags=) return 400 error
//     * - Invalid content values return 400 error with valid options
//     * - All parameters are properly trimmed and sanitized
//     *
//     * Examples:
//     * - ?content=static&tags=Account-Firehose
//     * - ?tags=Account,Bank&functions=getBanks,bankById
//     * - ?content=dynamic&locale=en_GB
//     */
//    def getResourceDocsOpenAPI31 : OBPEndpoint = {
//      case "resource-docs" :: requestedApiVersionString :: "openapi" :: Nil JsonGet _ => {
//        cc => {
//          implicit val ec = EndpointContext(Some(cc))
//
//          // Early validation for empty parameters using underlying S to bypass ObpS filtering
//          if (S.param("tags").exists(_.trim.isEmpty)) {
//            Full(errorJsonResponse(InvalidTagsParameter, 400))
//          } else if (S.param("functions").exists(_.trim.isEmpty)) {
//            Full(errorJsonResponse(InvalidFunctionsParameter, 400))
//          } else if (S.param("api-collection-id").exists(_.trim.isEmpty)) {
//            Full(errorJsonResponse(InvalidApiCollectionIdParameter, 400))
//          } else {
//            val (resourceDocTags, partialFunctions, locale, contentParam, apiCollectionIdParam) = ResourceDocsAPIMethodsUtil.getParams()
//          for {
//            // Validate content parameter if provided
//            _ <- if (S.param("content").isDefined && contentParam.isEmpty) {
//              Helper.booleanToFuture(failMsg = InvalidContentParameter, cc = cc.callContext) {
//                false
//              }
//            } else {
//              Future.successful(true)
//            }
//            (u: Box[User], callContext: Option[CallContext]) <- if (resourceDocsRequireRole) {
//              authenticatedAccess(cc)
//            } else {
//              anonymousAccess(cc)
//            }
//            _ <- if (resourceDocsRequireRole) {
//              NewStyle.function.hasAtLeastOneEntitlement(failMsg = UserHasMissingRoles + canReadResourceDoc.toString)("", u.map(_.userId).getOrElse(""), ApiRole.canReadResourceDoc :: Nil, cc.callContext)
//            } else {
//              Future(())
//            }
//            requestedApiVersion <- NewStyle.function.tryons(s"$InvalidApiVersionString Current Version is $requestedApiVersionString", 400, cc.callContext) {
//              ApiVersionUtils.valueOf(requestedApiVersionString)
//            }
//            _ <- Helper.booleanToFuture(failMsg = s"$ApiVersionNotSupported Current Version is $requestedApiVersionString", cc=cc.callContext) {
//              versionIsAllowed(requestedApiVersion)
//            }
//            _ <- if (locale.isDefined) {
//              Helper.booleanToFuture(failMsg = s"$InvalidLocale Current Locale is ${locale.get}" intern(), cc = cc.callContext) {
//                APIUtil.obpLocaleValidation(locale.get) == SILENCE_IS_GOLDEN
//              }
//            } else {
//              Future.successful(true)
//            }
//            isVersion4OrHigher = true
//            cacheKey = APIUtil.createResourceDocCacheKey(
//              Some("openapi31"),
//              requestedApiVersionString,
//              resourceDocTags,
//              partialFunctions,
//              locale,
//              contentParam,
//              apiCollectionIdParam,
//              Some(isVersion4OrHigher)
//            )
//            cacheValueFromRedis = Caching.getStaticSwaggerDocCache(cacheKey)
//
//            openApiJValue <- if (cacheValueFromRedis.isDefined) {
//              NewStyle.function.tryons(s"$UnknownError Can not convert internal openapi file from cache.", 400, cc.callContext) {json.parse(cacheValueFromRedis.get)}
//            } else {
//              NewStyle.function.tryons(s"$UnknownError Can not convert internal openapi file.", 400, cc.callContext) {
//                val resourceDocsJsonFiltered = locale match {
//                  case _ if (apiCollectionIdParam.isDefined) =>
//                    val operationIds = DoobieApiCollectionEndpointsProvider.getApiCollectionEndpoints(apiCollectionIdParam.getOrElse("")).map(_.operationId).map(getObpFormatOperationId)
//                    val resourceDocs = ResourceDoc.getResourceDocs(operationIds)
//                    val resourceDocsJson = JSONFactory1_4_0.createResourceDocsJson(resourceDocs, isVersion4OrHigher, locale, includeTechnology = includeTechnologyInResponse)
//                    resourceDocsJson.resource_docs
//                  case _ =>
//                    contentParam match {
//                      case Some(DYNAMIC) =>
//                        getResourceDocsObpDynamicCached(resourceDocTags, partialFunctions, locale, None, isVersion4OrHigher).head.resource_docs
//                      case Some(STATIC) => {
//                        getStaticResourceDocsObpCached(requestedApiVersionString, resourceDocTags, partialFunctions, locale, isVersion4OrHigher).head.resource_docs
//                      }
//                      case _ => {
//                        getAllResourceDocsObpCached(requestedApiVersionString, resourceDocTags, partialFunctions, locale, contentParam, isVersion4OrHigher).head.resource_docs
//                      }
//                    }
//                }
//                convertResourceDocsToOpenAPI31JvalueAndSetCache(cacheKey, requestedApiVersionString, resourceDocsJsonFiltered)
//              }
//            }
//            } yield {
//              (openApiJValue, HttpCode.`200`(cc.callContext))
//            }
//          }
//        }
//      }
//    }

    // Note: The OpenAPI 3.1 YAML endpoint (/resource-docs/API_VERSION/openapi.yaml) 
    // is implemented using Lift's serve mechanism in ResourceDocs140.scala to properly 
    // handle YAML content type and response format, rather than as a standard OBPEndpoint.




    def convertResourceDocsToOpenAPI31YAMLAndSetCache(cacheKey: String, requestedApiVersionString: String, resourceDocsJson: List[JSONFactory1_4_0.ResourceDocJson], setCache: (String, String) => Unit = Caching.setStaticSwaggerDocCache) : String = {
      logger.debug(s"Generating OpenAPI 3.1 YAML-convertResourceDocsToOpenAPI31YAMLAndSetCache requestedApiVersion is $requestedApiVersionString")
      val hostname = HostName
      val openApiDoc = code.api.ResourceDocs1_4_0.OpenAPI31JSONFactory.createOpenAPI31Json(resourceDocsJson, requestedApiVersionString, hostname)
      val openApiJValue = code.api.ResourceDocs1_4_0.OpenAPI31JSONFactory.OpenAPI31JsonFormats.toJValue(openApiDoc)

      val yamlString = YAMLUtils.jValueToYAMLSafe(openApiJValue, "# Error converting to YAML")
      setCache(cacheKey, yamlString)

      yamlString
    }

    def convertResourceDocsToOpenAPI31JsonStringAndSetCache(cacheKey: String, requestedApiVersionString: String, resourceDocsJson: List[JSONFactory1_4_0.ResourceDocJson], setCache: (String, String) => Unit = Caching.setStaticSwaggerDocCache) : String = {
      logger.debug(s"Generating OpenAPI 3.1-convertResourceDocsToOpenAPI31JsonStringAndSetCache requestedApiVersion is $requestedApiVersionString")
      val hostname = HostName
      val openApiDoc = code.api.ResourceDocs1_4_0.OpenAPI31JSONFactory.createOpenAPI31Json(resourceDocsJson, requestedApiVersionString, hostname)
      val openApiJValue = code.api.ResourceDocs1_4_0.OpenAPI31JSONFactory.OpenAPI31JsonFormats.toJValue(openApiDoc)

      val jsonString = json.compactRender(openApiJValue)
      setCache(cacheKey, jsonString)

      jsonString
    }

    def convertResourceDocsToSwaggerJsonStringAndSetCache(cacheKey: String, requestedApiVersionString: String,  resourceDocsJson: List[JSONFactory1_4_0.ResourceDocJson], setCache: (String, String) => Unit = Caching.setStaticSwaggerDocCache) : String = {
      logger.debug(s"Generating Swagger-convertResourceDocsToSwaggerJsonStringAndSetCache requestedApiVersion is $requestedApiVersionString")
      val swaggerDocJsonJValue = getResourceDocsSwagger(requestedApiVersionString, resourceDocsJson).head

      val jsonString = json.compactRender(swaggerDocJsonJValue)
      setCache(cacheKey, jsonString)

      jsonString
    }

    // if not supply resourceDocs parameter, just get dynamic ResourceDocs swagger
    private def getResourceDocsSwagger(
      requestedApiVersionString : String,
      resourceDocsJson: List[JSONFactory1_4_0.ResourceDocJson]
    ) : Box[JValue] = {

      // build swagger and remove not used definitions
      def buildSwagger(resourceDoc: SwaggerJSONFactory.SwaggerResourceDoc, definitions: json.JValue) = {
        val jValue = Extraction.decompose(resourceDoc)
        val RefRegx = "#/definitions/([^/]+)".r

        // Walk every field rather than use `\\ "$ref"`: json4s returns a JObject only when there are
        // several matches, a bare JString for exactly one and JNothing for none, so a pattern match on
        // its result fails when the selected docs hold a single reference.
        def referencedTypeNames(value: JValue): Set[String] =
          value.foldField(Set.empty[String]) {
            case (typeNames, JField("$ref", JString(RefRegx(typeName)))) => typeNames + typeName
            case (typeNames, _) => typeNames
          }

        val allRefTypeName: Set[String] = referencedTypeNames(definitions) ++ referencedTypeNames(jValue)
        // filter out all not used definitions
        val usedDefinitions = {
          val fields = definitions \ "definitions" match {
            case JObject(definitionFields) => definitionFields
            case _ => Nil
          }
           JObject(
              JField("definitions",
                JObject(
                  fields.collect {
                    case jf @JField(name, _) if allRefTypeName.contains(name) => jf
                  }
                )
              ) :: Nil
           )
        }

        jValue merge usedDefinitions
      }

      def resourceDocsToJValue(resourceDocs: List[JSONFactory1_4_0.ResourceDocJson]): Box[JValue] = {
        for {
          requestedApiVersion <- Box.tryo(ApiVersionUtils.valueOf(requestedApiVersionString)) ?~! InvalidApiVersionString
          _ <- booleanToBox(versionIsAllowed(requestedApiVersion), ApiVersionNotSupported)
        } yield {
          // Filter
          val rdFiltered = resourceDocsJson
            .map {
              /**
               * dynamic endpoints related structure is not STABLE structure, no need be parsed to a static structure.
               * So here filter out them.
               */
              case doc if (doc.operation_id == buildOperationId(Http4s400.Implementations4_0_0.implementedInApiVersion, nameOf(Http4s400.Implementations4_0_0.createDynamicEndpoint))  ||
                doc.operation_id == buildOperationId(Http4s400.Implementations4_0_0.implementedInApiVersion, nameOf(Http4s400.Implementations4_0_0.createBankLevelDynamicEndpoint))) =>
                doc.copy(example_request_body =  ExampleValue.dynamicEndpointRequestBodyEmptyExample,
                  success_response_body = ExampleValue.dynamicEndpointResponseBodyEmptyExample
                )

              case doc if (doc.operation_id == buildOperationId(Http4s400.Implementations4_0_0.implementedInApiVersion, nameOf(Http4s400.Implementations4_0_0.createEndpointMapping)) ||
                doc.operation_id == buildOperationId(Http4s400.Implementations4_0_0.implementedInApiVersion, nameOf(Http4s400.Implementations4_0_0.createBankLevelEndpointMapping))) =>
                doc.copy(
                  example_request_body = endpointMappingRequestBodyExample,
                  success_response_body = endpointMappingRequestBodyExample
                )
                
              case doc if ( doc.operation_id == buildOperationId(Http4s400.Implementations4_0_0.implementedInApiVersion, nameOf(Http4s400.Implementations4_0_0.getDynamicEndpoint)) ||
                doc.operation_id == buildOperationId(Http4s400.Implementations4_0_0.implementedInApiVersion, nameOf(Http4s400.Implementations4_0_0.getBankLevelDynamicEndpoint))) =>
                doc.copy(success_response_body = ExampleValue.dynamicEndpointResponseBodyEmptyExample)

              case doc if (doc.operation_id == buildOperationId(Http4s400.Implementations4_0_0.implementedInApiVersion, nameOf(Http4s400.Implementations4_0_0.getDynamicEndpoints)) ||
                doc.operation_id == buildOperationId(Http4s400.Implementations4_0_0.implementedInApiVersion, nameOf(Http4s400.Implementations4_0_0.getMyDynamicEndpoints)) ||
                doc.operation_id == buildOperationId(Http4s400.Implementations4_0_0.implementedInApiVersion, nameOf(Http4s400.Implementations4_0_0.getBankLevelDynamicEndpoints)))=>
                doc.copy(success_response_body = ListResult(
                  "dynamic_endpoints",
                  List(ExampleValue.dynamicEndpointResponseBodyEmptyExample)
                ))

              case doc =>
                doc
            }
          // Format the data as json
          val json = SwaggerJSONFactory.createSwaggerResourceDoc(rdFiltered, requestedApiVersion)
          // Definitions come from the Resource Docs' own examples. SwaggerDefinitionsJSON.allFields
          // is not passed: on Scala 2.13 the reflective collector finds none of its lazy vals, so
          // the published definitions have always been built from the examples alone, and passing
          // the collected values would make one arbitrary example per class replace them.
          val jsonAST = SwaggerJSONFactory.loadDefinitions(rdFiltered, Nil)
          // Merge both results and return
          buildSwagger(json, jsonAST)
        }
      }

      resourceDocsToJValue(resourceDocsJson)
    }

  }

  val ImplementationsResourceDocs = new ImplementationsResourceDocsImpl

  private def resourceDocsJsonToJsonResponse(resourceDocsJson: ResourceDocsJson): JValue = {
    /**
     * replace JValue key: jsonClass --> api_role
     */
    def replaceJsonKey(json: JValue): JValue = json transformField {
      case JField("jsonClass", x) => JField("role", x)
      case JField("requiresBankId", x) => JField("requires_bank_id", x)
    }

    /**
     * This is only used for remove `JvalueCaseClass` in JValue.
     *
     * @`implicit def JvalueToSuper(what: JValue): JvalueCaseClass = JvalueCaseClass(what)`
     *            For SwaggerCodeGen-obp, need to change String --> JValue implicitly.
     *            There will introduce the new key `JvalueCaseClass` in JValue.
     *            So in GetResourceDoc API, we need remove it.
     */
    def removeJsonKeyAndKeepChildObject(json: JValue): JValue = json transform {
      case JObject(List(JField("jvalueToCaseclass", JObject(x)))) => JObject(x)
    }

    /**
     * replace JValue value: ApiRole$CanCreateUser --> CanCreateUser
     */
    def replaceJsonValue(json: JValue): JValue = json transformField {
      case JField("role", JString(x)) => JField("role", JString(x.replace("ApiRole$", "")))
    }

    replaceJsonValue(replaceJsonKey(removeJsonKeyAndKeepChildObject(Extraction.decompose(resourceDocsJson)(CustomJsonFormats.formats))))
  }
}

object ResourceDocsAPIMethodsUtil extends MdcLoggable{



  def stringToOptBoolean (x: String) : Option[Boolean] = x.toLowerCase match {
    case "true" | "yes" | "1" | "-1" => Some(true)
    case "false" | "no" | "0" => Some(false)
    case _ => Empty
  }

  def stringToContentParam (x: String) : Option[ContentParam] = x.toLowerCase.trim match {
    case "dynamic"  => Some(DYNAMIC)
    case "static"  => Some(STATIC)
    case "all"  => Some(ALL)
    case _ => None
  }

  def getParams() : (Option[List[ResourceDocTag]], Option[List[String]], Option[String], Option[ContentParam], Option[String]) = {

    val rawTagsParam = ObpS.param("tags")


    val tags: Option[List[ResourceDocTag]] =
      rawTagsParam match {
        // if tags= is supplied in the url, we want to ignore it
        case Full("") => None
        // if tags is not mentioned at all, we want to ignore it
        case Empty => None
        case _  => {
          val commaSeparatedList : String = rawTagsParam.getOrElse("")
          val tagList : List[String] = commaSeparatedList.trim().split(",").toList.filter(_.nonEmpty)
          if (tagList.nonEmpty) {
            val resourceDocTags =
              for {
                y <- tagList
              } yield {
                ResourceDocTag(y.trim())
              }
            Some(resourceDocTags)
          } else {
            None
          }
        }
      }
    logger.debug(s"tagsOption is $tags")

    // So we can produce a reduced list of resource docs to prevent manual editing of swagger files.
    val rawPartialFunctionNames = ObpS.param("functions")

    val partialFunctionNames: Option[List[String]] =
      rawPartialFunctionNames match {
        // if functions= is supplied in the url, we want to ignore it
        case Full("") => None
        // if functions is not mentioned at all, we want to ignore it
        case Empty => None
        case _  => {
          val commaSeparatedList : String = rawPartialFunctionNames.getOrElse("")
          val stringList : List[String] = commaSeparatedList.trim().split(",").toList.filter(_.nonEmpty)
          if (stringList.nonEmpty) {
            val pfns =
              for {
                y <- stringList
              } yield {
                y.trim()
              }
            Some(pfns)
          } else {
            None
          }
        }
      }
    logger.debug(s"partialFunctionNames is $partialFunctionNames")

    val locale = ObpS.param(PARAM_LOCALE).or(ObpS.param("language")) // we used language before, so keep it there. 
    logger.debug(s"locale is $locale")

    // So we can produce a reduced list of resource docs to prevent manual editing of swagger files.
    val contentParam = for {
      x <- ObpS.param("content")
      y <- stringToContentParam(x)
    } yield y
    logger.debug(s"content is $contentParam")

    val apiCollectionIdParam = for {
      x <- ObpS.param("api-collection-id")
      if x.trim.nonEmpty
    } yield x.trim
    logger.debug(s"apiCollectionIdParam is $apiCollectionIdParam")
    
  

    (tags, partialFunctionNames, locale, contentParam, apiCollectionIdParam)
  }


  /*
Filter Resource Docs based on the query parameters, else return the full list.
We don't assume a default catalog (as API Explorer does)
so the caller must specify any required filtering by catalog explicitly.
 */
  def filterResourceDocs(
    allResources: List[ResourceDoc], 
    resourceDocTags: Option[List[ResourceDocTag]], 
    partialFunctionNames: Option[List[String]]
  ) : List[ResourceDoc] = {

    // Filter (include, exclude or ignore)
    val filteredResources1 : List[ResourceDoc] =  allResources

    // Check if we have partialFunctionNames as the parameters, and if so filter by them
    val filteredResources2 : List[ResourceDoc] = partialFunctionNames match {
      case Some(pfNames) => {
        // This can create duplicates, which distinct removes below
        for {
          rd <- filteredResources1
          partialFunctionName <- pfNames
          if rd.partialFunctionName.equals(partialFunctionName)
        } yield {
          rd
        }
      }
      // tags param was not mentioned in url or was empty, so return all
      case None => filteredResources1
    }

    val filteredResources3 : List[ResourceDoc] = filteredResources2


    // Check if we have tags, and if so filter by them
    val filteredResources4: List[ResourceDoc] = resourceDocTags match {
      // We have tags
      case Some(tags) => {
        // This can create duplicates, which distinct removes below
        for {
          r <- filteredResources3
          t <- tags
          if r.tags.contains(t)
        } yield {
          r
        }
      }
      // tags param was not mentioned in url or was empty, so return all
      case None => filteredResources3
    }
    

    // distinct, not toSet: it keeps the order of allResources. The hash of a ResourceDoc changes from one
    // run of the server to the next, so a set would serve the docs in a different order after each restart.
    val resourcesToUse = filteredResources4.distinct


    logger.debug(s"allResources count is ${allResources.length}")
    logger.debug(s"filteredResources1 count is ${filteredResources1.length}")
    logger.debug(s"filteredResources2 count is ${filteredResources2.length}")
    logger.debug(s"filteredResources3 count is ${filteredResources3.length}")
    logger.debug(s"filteredResources4 count is ${filteredResources4.length}")
    logger.debug(s"resourcesToUse count is ${resourcesToUse.length}")


    if (filteredResources4.length > 0 && resourcesToUse.length == 0) {
      logger.debug("tags filter reduced the list of resource docs to zero")
    }

    resourcesToUse
  }


}

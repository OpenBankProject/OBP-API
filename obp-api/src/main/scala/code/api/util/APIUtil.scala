/**
Open Bank Project - API
Copyright (C) 2011-2019, TESOBE GmbH.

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

package code.api.util

import bootstrap.liftweb.CustomDBVendor
import cats.effect.IO
import code.abacrule.AbacRuleEngine
import code.accountholders.AccountHolders
import code.api.Constant._
import code.api._
import code.api.berlin.group.ConstantsBG
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{ErrorMessageBG, ErrorMessagesBG}
import code.api.cache.Caching
import code.api.dynamic.endpoint.OBPAPIDynamicEndpoint
import code.api.dynamic.endpoint.helper.{DynamicEndpointHelper, DynamicEndpoints}
import code.api.dynamic.entity.OBPAPIDynamicEntity
import code.api.dynamic.entity.helper.DynamicEntityHelper
import code.api.util.APIUtil.ResourceDoc.{findPathVariableNames, isPathVariable}
import code.api.util.ApiRole._
import code.api.util.ApiTag.{ResourceDocTag, apiTagBank}
import code.api.util.Consent.getConsumerKey
import code.api.util.FutureUtil.{EndpointContext, EndpointTimeout}
import code.api.util.Glossary.GlossaryItem
import code.api.util.newstyle.ViewNewStyle
import code.api.v1_2.ErrorMessage
import code.api.v2_0_0.CreateEntitlementJSON
import code.api.v2_2_0.Http4s220.Implementations2_2_0
import code.authtypevalidation.AuthenticationTypeValidationProvider
import code.bankconnectors.Connector
import code.consumer.Consumers
import code.customer.CustomerX
import code.entitlement.Entitlement
import code.etag.ETagStore
import code.metrics._
import code.model._
import code.model.dataAccess.AuthUser
import code.scope.Scope
import code.usercustomerlinks.UserCustomerLink
import code.users.Users
import code.util.Helper.{MdcLoggable, ObpS, SILENCE_IS_GOLDEN}
import code.util.{Helper, JsonSchemaUtil}
import code.views.{MapperViews, Views}
import code.webuiprops.MappedWebUiPropsProvider.getWebUiPropsValue
import com.github.dwickern.macros.NameOf.{nameOf, nameOfType}
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model._
import com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SCA
import com.openbankproject.commons.model.enums.{ContentParam, PemCertificateRole, StrongCustomerAuthentication, TransactionRequestTypes}
import com.openbankproject.commons.util.Functions.Implicits._
import com.openbankproject.commons.util._
import javassist.expr.{ExprEditor, MethodCall}
import javassist.{CannotCompileException, ClassPool, LoaderClassPath}
import net.liftweb.common._
import code.api.JsonResponse
import com.openbankproject.commons.util.json
import org.json4s.JsonAST.{JField, JNothing, JObject, JString, JValue}
import org.json4s.ParserUtil.ParseException
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._
import net.liftweb.util.Helpers._
import net.liftweb.util._
import org.apache.commons.io.IOUtils
import org.apache.commons.lang3.StringUtils
import org.http4s.HttpRoutes

import java.io.InputStream
import java.net.URLDecoder
import java.security.AccessControlException
import java.text.{ParsePosition, SimpleDateFormat}
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern
import java.util.{Calendar, Date, Locale, UUID}
import scala.collection.immutable.{List, Nil}
import scala.collection.mutable
import scala.collection.mutable.{ArrayBuffer, ListBuffer}
import scala.concurrent.{Await, Future}
import scala.concurrent.duration.Duration
import scala.io.BufferedSource
import scala.language.{implicitConversions, reflectiveCalls}
import scala.util.control.Breaks.{break, breakable}
import scala.xml.{Elem, XML}

object APIUtil extends MdcLoggable with CustomJsonFormats{

  /** HTTP query/form parameter (name + values) — same shape as the former Lift HTTPParam, no Lift-Web dep. */
  case class HTTPParam(name: String, values: List[String])
  object HTTPParam {
    def apply(name: String, value: String): HTTPParam = new HTTPParam(name, List(value))
  }

  /**
   * Deobfuscate a Jetty-style OBF: password string.
   * Replaces org.eclipse.jetty.util.security.Password.deobfuscate
   * to eliminate the Jetty dependency.
   */
  def deobfuscateJettyPassword(s: String): String = {
    val stripped = if (s.startsWith("OBF:")) s.substring(4) else s
    val b = new Array[Byte](stripped.length / 2)
    var l = 0
    var i = 0
    while (i < stripped.length) {
      val x = stripped.substring(i, i + 4)
      val i0 = Integer.parseInt(x, 36)
      val i1 = i0 / 256
      val i2 = i0 % 256
      b(l) = ((i1 + i2 - 254) / 2).toByte
      l += 1
      i += 4
    }
    new String(b, 0, l)
  }

  val DateWithYear = "yyyy"
  val DateWithMonth = "yyyy-MM"
  val DateWithDay = "yyyy-MM-dd"
  val DateWithDay2 = "yyyyMMdd"
  val DateWithDay3 = "dd/MM/yyyy"
  val DateWithMinutes = "yyyy-MM-dd'T'HH:mm'Z'"
  val DateWithSeconds = "yyyy-MM-dd'T'HH:mm:ss'Z'"
  val DateWithMs = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
  val DateWithMsAndTimeZoneOffset = "yyyy-MM-dd'T'HH:mm:ss.SSSZ"

  // SimpleDateFormat is not thread-safe (parse and format both mutate the internal Calendar).
  // Give every thread its own instance so shared use across concurrent requests is safe,
  // while avoiding a fresh allocation on the hot from_date/to_date parse path.
  private val DateWithYearFormatTL       = ThreadLocal.withInitial(() => new SimpleDateFormat(DateWithYear))
  private val DateWithMonthFormatTL      = ThreadLocal.withInitial(() => new SimpleDateFormat(DateWithMonth))
  private val DateWithDayFormatTL        = ThreadLocal.withInitial(() => new SimpleDateFormat(DateWithDay))
  private val DateWithSecondsFormatTL    = ThreadLocal.withInitial(() => new SimpleDateFormat(DateWithSeconds))
  private val DateWithMsFormatTL         = ThreadLocal.withInitial(() => new SimpleDateFormat(DateWithMs))
  private val DateWithMsRollbackFormatTL = ThreadLocal.withInitial(() => new SimpleDateFormat(DateWithMsAndTimeZoneOffset))
  private val rfc7231DateTL              = ThreadLocal.withInitial(() => new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.ENGLISH))

  // SimpleDateFormat captures the JVM default time zone at CONSTRUCTION, and these instances are
  // cached per thread. Boot.scala sets the default zone to UTC during startup, so an instance
  // constructed on a thread that ran earlier (a test class's field initializers, an early boot
  // thread on a non-UTC machine) would keep the machine's zone forever — while Calendar.getInstance
  // elsewhere follows the new default, skewing parsed dates by the zone offset. Re-pin on every
  // access so the cached instance always follows the current default; setTimeZone is a field write.
  private def withCurrentZone(format: SimpleDateFormat): SimpleDateFormat = {
    format.setTimeZone(java.util.TimeZone.getDefault)
    format
  }

  def DateWithYearFormat: SimpleDateFormat    = withCurrentZone(DateWithYearFormatTL.get())
  def DateWithMonthFormat: SimpleDateFormat   = withCurrentZone(DateWithMonthFormatTL.get())
  def DateWithDayFormat: SimpleDateFormat     = withCurrentZone(DateWithDayFormatTL.get())
  def DateWithSecondsFormat: SimpleDateFormat = withCurrentZone(DateWithSecondsFormatTL.get())
  // If you need UTC Z format, please continue to use DateWithMsFormat. eg: 2025-01-01T01:01:01.000Z
  def DateWithMsFormat: SimpleDateFormat = withCurrentZone(DateWithMsFormatTL.get())
  // If you need a format with timezone offset (+0000), please use DateWithMsRollbackFormat, eg: 2025-01-01T01:01:01.000+0000
  def DateWithMsRollbackFormat: SimpleDateFormat = withCurrentZone(DateWithMsRollbackFormatTL.get())

  def rfc7231Date: SimpleDateFormat = rfc7231DateTL.get()

  /**
   * Parses a full ISO-8601 datetime with offset (e.g. "2020-01-01T00:00:00+00:00") or, failing
   * that, a bare "yyyy-MM-dd" date (midnight UTC). Unlike DateWithDayFormat (a SimpleDateFormat
   * with "yyyy-MM-dd"), this does not silently truncate a full datetime's time/offset — it parses
   * the whole value or throws java.time.format.DateTimeParseException on genuinely malformed input.
   */
  def parseIso8601OrDayDate(s: String): Date = {
    try {
      Date.from(java.time.OffsetDateTime.parse(s).toInstant)
    } catch {
      case _: java.time.format.DateTimeParseException =>
        Date.from(java.time.LocalDate.parse(s).atStartOfDay(java.time.ZoneOffset.UTC).toInstant)
    }
  }

  val DateWithYearExampleString: String = "1100"
  val DateWithMonthExampleString: String = "1100-01"
  val DateWithDayExampleString: String = "1100-01-01"
  val DateWithSecondsExampleString: String = "1100-01-01T01:01:01Z"
  val DateWithMsExampleString: String = "1100-01-01T01:01:01.000Z"
  val DateWithMsRollbackExampleString: String = "1100-01-01T01:01:01.000+0000"

  // Use a fixed date far into the future (rather than current date/time so that cache keys are more static)
  // (Else caching is invalidated by constantly changing date)

  val DateWithDayExampleObject = DateWithDayFormat.parse(DateWithDayExampleString)
  val DateWithSecondsExampleObject = DateWithSecondsFormat.parse(DateWithSecondsExampleString)
  val DateWithMsExampleObject = DateWithMsFormat.parse(DateWithMsExampleString)
  val DateWithMsRollbackExampleObject = DateWithMsRollbackFormat.parse(DateWithMsRollbackExampleString)

  private def oneYearAgo(toDate: Date): Date = {
    val oneYearAgo = Calendar.getInstance
    oneYearAgo.setTime(toDate)
    oneYearAgo.add(Calendar.YEAR, -1)
    oneYearAgo.getTime()
  }
  def ToDateInFuture = new Date(2100, 0, 1) //Sat Jan 01 00:00:00 CET 4000
  def DefaultToDate = new Date()
  def oneYearAgoDate = oneYearAgo(DefaultToDate)
  val theEpochTime: Date = new Date(0) // Set epoch time. The Unix epoch is 00:00:00 UTC on 1 January 1970.

  def formatDate(date : Date) : String = {
    CustomJsonFormats.losslessFormats.dateFormat.format(date)
  }
  def epochTimeString = formatDate(theEpochTime)
  def DefaultToDateString = formatDate(DefaultToDate)

  implicit def errorToJson(error: ErrorMessage): JValue = Extraction.decompose(error)
  val headers = ("Access-Control-Allow-Origin","*") :: Nil
  val defaultJValue = Extraction.decompose(EmptyClassJson())


  lazy val initPasswd = try {System.getenv("UNLOCK")} catch {case  _:Throwable => ""}
  import code.api.util.ErrorMessages._

  def httpMethod : String = "GET"

  def hasDirectLoginHeader(authorization: Box[String]): Boolean = hasHeader("DirectLogin", authorization)

  def has2021DirectLoginHeader(requestHeaders: List[HTTPParam]): Boolean = RequestHeadersUtil.exists(requestHeaders, "DirectLogin")

  def hasAuthorizationHeader(requestHeaders: List[HTTPParam]): Boolean = RequestHeadersUtil.exists(requestHeaders, "Authorization")

  /*
     The OAuth 2.0 Authorization Framework: Bearer Token
     For example, the "bearer" token type defined in [RFC6750] is utilized
     by simply including the access token string in the request:
       GET /resource/1 HTTP/1.1
       Host: example.com
       Authorization: Bearer mF_9.B5f-4.1JqM
   */
  def hasAnOAuth2Header(authorization: Box[String]): Boolean = hasHeader("Bearer", authorization)

  def hasGatewayHeader(authorization: Box[String]) = hasHeader("GatewayLogin", authorization)

  /**
   * The value `DAuth` is in the KEY
   * DAuth:xxxxx
   *
   * Other types: the `GatewayLogin` is in the VALUE
   * Authorization:GatewayLogin token=xxxx
   */
  def hasDAuthHeader(requestHeaders: List[HTTPParam]) = RequestHeadersUtil.exists(requestHeaders, DAuthHeaderKey)

  /**
   * Helper function which tells us does an "Authorization" request header field has the Type of an authentication scheme
   * @param `type` Type of an authentication scheme
   * @param authorization "Authorization" request header field defined by HTTP/1.1 [RFC2617]
   * @return True or False i.e. does the "Authorization" request header field has the Type of the authentication scheme
   */
  def hasHeader(`type`: String, authorization: Box[String]) : Boolean = {
    authorization match {
      case Full(a) if a.contains(`type`) => true
      case _ => false
    }
  }

  /**
   * Purpose of this helper function is to get the Consent-JWT value from a Request Headers.
   * @return the Consent-JWT value from a Request Header as a String
   */
  def getConsentJWT(requestHeaders: List[HTTPParam]): Option[String] = {
    RequestHeadersUtil.findSingle(requestHeaders, RequestHeader.`Consent-JWT`)
      .orElse(RequestHeadersUtil.findSingle(requestHeaders, RequestHeader.`Consent-Id`))
      .map(_.values.mkString(", "))
  }

  /**
   * Purpose of this helper function is to get the Consent-JWT value from a Request Headers.
   * @return the Consent-JWT value from a Request Header as a String
   */
  def getConsentIdRequestHeaderValue(requestHeaders: List[HTTPParam]): Option[String] = {
    RequestHeadersUtil.findSingle(requestHeaders, RequestHeader.`Consent-Id`).map(_.values.mkString(", "))
  }
  /**
   * Purpose of this helper function is to get the PSD2-CERT value from a Request Headers.
   * @return the PSD2-CERT value from a Request Header as a String
   */
  def `getPSD2-CERT`(requestHeaders: List[HTTPParam]): Option[String] = {
    RequestHeadersUtil.findSingle(requestHeaders, RequestHeader.`PSD2-CERT`).map(_.values.mkString(", "))
  }

  def getRequestHeader(name: String, requestHeaders: List[HTTPParam]): String = {
    RequestHeadersUtil.findSingle(requestHeaders, name).map(_.values.mkString(";")).getOrElse("")
  }

  def hasConsentJWT(requestHeaders: List[HTTPParam]): Boolean = {
    getConsentJWT(requestHeaders).isDefined
  }

  /**
   * Purpose of this helper function is to get the Consent-ID value from a Request Headers.
   * This Request Header is related to Berlin Group.
   * @return the Consent-ID value from a Request Header as a String
   */
  def `getConsent-ID`(requestHeaders: List[HTTPParam]): Option[String] = {
    RequestHeadersUtil.findSingle(requestHeaders, RequestHeader.`Consent-ID`).map(_.values.mkString(", "))
  }
  def `hasConsent-ID`(requestHeaders: List[HTTPParam]): Boolean = {
    `getConsent-ID`(requestHeaders).isDefined
  }

  def registeredApplication(consumerKey: String): Boolean = {
    Consumers.consumers.vend.getConsumerByConsumerKey(consumerKey) match {
      case Full(application) => application.isActive
      case _ => false
    }
  }

  def registeredApplicationFuture(consumerKey: String): Future[Boolean] = {
    Consumers.consumers.vend.getConsumerByConsumerKeyFuture(consumerKey) map {
      case Full(c) => c.isActive
      case _ => false
    }
  }





  /*
  Return the git commit. If we can't for some reason (not a git root etc) then log and return ""
   */
  lazy val gitCommit : String = {
    val commit = try {
      val properties = new java.util.Properties()
      logger.debug("Before getResourceAsStream git.properties")
      val stream = getClass().getClassLoader().getResourceAsStream("git.properties")
      try {
        properties.load(stream)
        logger.debug("Before get Property git.commit.id")
        properties.getProperty("git.commit.id", "")
      } finally {
        stream.close()
      }
    } catch {
      case e : Throwable => {
        logger.warn("gitCommit says: Could not return git commit. Does resources/git.properties exist?")
        logger.error(s"Exception in gitCommit: $e")
        "" // Return empty string
      }
    }
    commit
  }

  // API info props helpers (keep values centralized)
  lazy val hostedByOrganisation: String = getPropsValue("hosted_by.organisation", "TESOBE")
  lazy val hostedByEmail: String = getPropsValue("hosted_by.email", "contact@tesobe.com")
  lazy val hostedByPhone: String = getPropsValue("hosted_by.phone", "+49 (0)30 8145 3994")
  lazy val organisationWebsite: String = getPropsValue("organisation_website", "https://www.tesobe.com")
  lazy val hostedAtOrganisation: String = getPropsValue("hosted_at.organisation", "")
  lazy val hostedAtOrganisationWebsite: String = getPropsValue("hosted_at.organisation_website", "")
  lazy val energySourceOrganisation: String = getPropsValue("energy_source.organisation", "")
  lazy val energySourceOrganisationWebsite: String = getPropsValue("energy_source.organisation_website", "")
  lazy val resourceDocsRequiresRole: Boolean = getPropsAsBoolValue("resource_docs_requires_role", false)


  /**
   * Caching of unchanged resources
   *
   * Another typical use of the ETag header is to cache resources that are unchanged.
   * If a user visits a given URL again (that has an ETag set), and it is stale (too old to be considered usable),
   * the client will send the value of its ETag along in an If-None-Match header field:
   *
   * If-None-Match: "33a64df551425fcc55e4d42a148795d9f25f89d4"
   *
   * The server compares the client's ETag (sent with If-None-Match) with the ETag for its current version of the resource,
   * and if both values match (that is, the resource has not changed), the server sends back a 304 Not Modified status,
   * without a body, which tells the client that the cached version of the response is still good to use (fresh).
   */
  private def checkIfNotMatchHeader(cc: Option[CallContext], httpCode: Int, httpBody: Box[String], headerValue: String): Int = {
    val url = cc.map(_.url).getOrElse("")
    val hash = HashUtil.calculateETag(url, httpBody)
    if (httpCode == 200 && hash == headerValue) 304 else httpCode
  }


  // The If-Modified-Since request HTTP header makes the request conditional: the server sends back the requested resource,
  // with a 200 status, only if it has been last modified after the given date.
  // If the resource has not been modified since, the response is a 304 without any body;
  // the Last-Modified response header of a previous request contains the date of last modification
  private def checkIfModifiedSinceHeader(cc: Option[CallContext], httpVerb: String, httpCode: Int, httpBody: Box[String], headerValue: String): Int = {
    def headerValueToMillis(): Long = {
      var epochTime = 0L
      // Create a DateFormat and set the timezone to GMT.
      val df: SimpleDateFormat = new SimpleDateFormat(DateWithSeconds)
      // df.setTimeZone(TimeZone.getTimeZone("GMT"))
      try { // Convert string into Date, for instance: "2023-05-19T02:31:05Z"
        epochTime = df.parse(headerValue).getTime()
      } catch {
        case e: ParseException => e.printStackTrace
      }
      epochTime
    }

    // Keyed by the cache key rather than by a row object: the Mapper version saved back the row
    // it had just read, and the read was by this same unique column.
    def asyncUpdate(cacheKey: String, hash: String): Future[Boolean] = {
      Future { // Async update
        ETagStore.updateValue(cacheKey, hash, System.currentTimeMillis)
      }
    }

    def asyncCreate(cacheKey: String, hash: String): Future[Boolean] = {
      Future { // Async create
        tryo(ETagStore.create(cacheKey, hash, System.currentTimeMillis)) match {
          case Full(value) => value
          case other =>
            logger.debug(s"checkIfModifiedSinceHeader.asyncCreate($cacheKey, $hash)")
            logger.debug(other)
            false
        }
      }
    }

    val url = cc.map(_.url).getOrElse("")
    val requestHeaders: List[HTTPParam] =
      cc.map(_.requestHeaders.filter(i => RequestHeadersUtil.isNamed(i, "limit") || RequestHeadersUtil.isNamed(i, "offset")).sortBy(_.name)).getOrElse(Nil)
    val hashedRequestPayload = HashUtil.Sha256Hash(url + requestHeaders)
    val consumerId = cc.map(i => i.consumer.map(_.consumerId).getOrElse("None")).getOrElse("None")
    val userId = tryo(cc.map(i => i.userId).toBox).flatten.getOrElse("None")
    val correlationId: String = tryo(cc.map(i => i.correlationId).toBox).flatten.getOrElse("None")
    val compositeKey =
      if(consumerId == "None" && userId == "None") {
        "anonymous"
      } else {
        s"""consumerId${consumerId}::userId${userId}"""
      }
    val cacheKey = s"""$compositeKey::${hashedRequestPayload}"""
    val eTag = HashUtil.calculateETag(url, httpBody)

    if(httpVerb.toUpperCase() == "GET" || httpVerb.toUpperCase() == "HEAD") { // If-Modified-Since can only be used with a GET or HEAD
      val validETag = ETagStore.find(cacheKey) match {
        case Some(row) if row.lastUpdatedMSSinceEpoch < headerValueToMillis() =>
          val modified = row.eTagValue != eTag
          if(modified) {
            asyncUpdate(cacheKey, eTag)
            false // ETAg is outdated
          } else {
            true // ETAg is up to date
          }
        case None =>
          asyncCreate(cacheKey, eTag)
          false // There is no ETAg at all
        case _ =>
          false // In case of any issue we consider ETAg as outdated
      }
      if (validETag) // Response has not been changed since our previous call
        304
      else
        httpCode
    } else {
      httpCode
    }
  }

  private def checkConditionalRequest(cc: Option[CallContext], httpVerb: String, httpCode: Int, httpBody: Box[String]) = {
    val requestHeaders: List[HTTPParam] = cc.map(_.requestHeaders).getOrElse(Nil)
    RequestHeadersUtil.find(requestHeaders, RequestHeader.`If-None-Match`) match {
      case Some(value) => // Handle the If-None-Match HTTP request header
        checkIfNotMatchHeader(cc, httpCode, httpBody, value.values.mkString(""))
      case None =>
        // When used in combination with If-None-Match, it is ignored, unless the server doesn't support If-None-Match.
        // The most common use case is to update a cached entity that has no associated ETag
        RequestHeadersUtil.find(requestHeaders, RequestHeader.`If-Modified-Since`) match {
          case Some(value) => // Handle the If-Modified-Since HTTP request header
            checkIfModifiedSinceHeader(cc, httpVerb, httpCode, httpBody, value.values.mkString(""))
          case None =>
            httpCode
        }
    }
  }

  /**
   * Response headers derived from the CallContext: GatewayLogin, ASPSP-SCA-Approach (Berlin Group
   * consents), X-Rate-Limit-Limit / -Remaining / -Reset, the pagination Range header, request
   * headers mirrored back (`mirror_request_headers_to_response`) and echoed back
   * (`echo_request_headers`). Lift's futureToResponse added these to every response; on http4s
   * EndpointHelpers (success) and ErrorResponseConverter (errors) do.
   */
  def getHeadersNewStyle(cc: Option[CallContextLight]): CustomResponseHeaders = {
    CustomResponseHeaders(
      getGatewayLoginHeader(cc).list :::
        getRequestHeadersBerlinGroup(cc).list :::
        getRateLimitHeadersNewStyle(cc).list :::
        getPaginationHeadersNewStyle(cc).list :::
        getRequestHeadersToMirror(cc).list :::
        getRequestHeadersToEcho(cc).list
    )
  }

  private def getRateLimitHeadersNewStyle(cc: Option[CallContextLight]) = {
    (cc, RateLimitingUtil.useConsumerLimits) match {
      case (Some(x), true) =>
        CustomResponseHeaders(
          List(
            ("X-Rate-Limit-Reset", x.xRateLimitReset.toString),
            ("X-Rate-Limit-Remaining", x.xRateLimitRemaining.toString),
            ("X-Rate-Limit-Limit", x.xRateLimitLimit.toString)
          )
        )
      case _ =>
        CustomResponseHeaders((Nil))
    }
  }
  private def getPaginationHeadersNewStyle(cc: Option[CallContextLight]) = {
    cc match {
      case Some(x) if x.paginationLimit.isDefined && x.paginationOffset.isDefined =>
        CustomResponseHeaders(
          List(("Range", s"items=${x.paginationOffset.getOrElse("")}-${x.paginationLimit.getOrElse("")}"))
        )
      case _ =>
        CustomResponseHeaders(Nil)
    }
  }
  private def getSignRequestHeadersNewStyle(cc: Option[CallContext], httpBody: Box[String]): CustomResponseHeaders = {
    cc.map { i =>
      if(JwsUtil.forceVerifyRequestSignResponse(i.url)) {
        val headers = JwsUtil.signResponse(httpBody, i.verb, i.url, "application/json;charset=utf-8")
        CustomResponseHeaders(headers.map(h => (h.name, h.values.mkString(", "))))
      } else {
        CustomResponseHeaders(Nil)
      }
    }.getOrElse(CustomResponseHeaders(Nil))
  }
  private def getRequestHeadersNewStyle(cc: Option[CallContext], httpBody: Box[String]): CustomResponseHeaders = {
    cc.map { i =>
      val hash = HashUtil.calculateETag(i.url, httpBody)
      CustomResponseHeaders(
        List(
          (ResponseHeader.ETag, hash)
          // Cache-Control is set per-endpoint via implicit CustomResponseHeaders where appropriate
          // (e.g. getApiGlossary sets max-age=3600 for static content)
        )
      )
    }.getOrElse(CustomResponseHeaders(Nil))
  }
  private def getSignRequestHeadersError(cc: Option[CallContextLight], httpBody: String): CustomResponseHeaders = {
    cc.map { i =>
      if(JwsUtil.forceVerifyRequestSignResponse(i.url)) {
        val headers = JwsUtil.signResponse(Full(httpBody), i.verb, i.url, "application/json;charset=utf-8")
        CustomResponseHeaders(headers.map(h => (h.name, h.values.mkString(", "))))
      } else {
        CustomResponseHeaders(Nil)
      }
    }.getOrElse(CustomResponseHeaders(Nil))
  }

  /**
   *
   */
  def getRequestHeadersToMirror(callContext: Option[CallContextLight]): CustomResponseHeaders = {
    val mirrorByProperties = getPropsValue("mirror_request_headers_to_response", "").split(",").toList.map(_.trim)

    val mirrorRequestHeadersToResponse: List[String] =
      if (callContext.exists(_.url.contains(ConstantsBG.berlinGroupVersion1.urlPrefix))) {
        // Berlin Group Specification
        RequestHeader.`X-Request-ID` :: mirrorByProperties
      } else {
        mirrorByProperties
      }

    callContext match {
      case Some(cc) =>
        cc.requestHeaders match {
          case Nil => CustomResponseHeaders(Nil)
          case _   =>
            val headers = cc.requestHeaders
              .filter(item => mirrorRequestHeadersToResponse.contains(item.name))
              .map(item => (item.name, item.values.headOption.getOrElse(""))) // Safe extraction
            CustomResponseHeaders(headers)
        }
      case None =>
        CustomResponseHeaders(Nil)
    }
  }

  /**
   *
   */
  def getRequestHeadersToEcho(callContext: Option[CallContextLight]): CustomResponseHeaders = {
    val echoRequestHeaders: Boolean =
      getPropsAsBoolValue("echo_request_headers", defaultValue = false)
    (callContext, echoRequestHeaders) match {
      case (Some(cc), true) =>
        CustomResponseHeaders(cc.requestHeaders.map(item => (s"echo_${item.name}", item.values.head)))
      case _ =>
        CustomResponseHeaders(Nil)
    }
  }

  def getRequestHeadersBerlinGroup(callContext: Option[CallContextLight]): CustomResponseHeaders = {
    val aspspScaApproach = getPropsValue("berlin_group_aspsp_sca_approach", defaultValue = "redirect")
    logger.debug(s"ConstantsBG.berlinGroupVersion1.urlPrefix: ${ConstantsBG.berlinGroupVersion1.urlPrefix}")
    logger.debug(s"callContext.map(_.url): ${callContext.map(_.url)}")
    callContext match {
      case Some(cc) if cc.url.contains(ConstantsBG.berlinGroupVersion1.urlPrefix) && cc.url.endsWith("/consents") =>
        CustomResponseHeaders(List(
          (ResponseHeader.`ASPSP-SCA-Approach`, aspspScaApproach)
        ))
      case _ =>
        CustomResponseHeaders(Nil)
    }
  }
  /**
   *
   * @param jwt is a JWT value extracted from GatewayLogin Authorization Header.
   *            Value None implies that Authorization Header is NOT GatewayLogin
   * @return GatewayLogin Custom Response Header
   * Example of the Header in Response generated by this function:
   * GatewayLogin: eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJsb2dpbl91c2VyX25hbWUiOiJON2p1dDhkIiwiaXNfZmlyc3QiOmZhbHNlLCJhcHBfaWQiOiIxMjMiLCJhcHBfbmFtZSI6Ik5hbWUgb2YgQ29uc3VtZXIiLCJ0aW1lc3RhbXAiOiIiLCJjYnNfdG9rZW4iOiI-LD8gICAgICAgICAgODE0MzMwMjAxMDI2MTIiLCJ0ZW1lbm9zX2lkIjoiIn0.saE7W-ydZcwbjxfWx7q6HeQ1q4LMLYZiuYSx7qdP0k8
   */
  def getGatewayLoginHeader(jwt: Option[CallContextLight]) = {
    jwt match {
      case Some(v) =>
        v.gatewayLoginResponseHeader match {
          case Some(h) =>
            val header = (gatewayResponseHeaderName, h)
            CustomResponseHeaders(List(header))
          case None =>
            CustomResponseHeaders(Nil)
        }
      case None =>
        CustomResponseHeaders(Nil)
    }
  }

  /** This function provide a name of parameter used to define different spelling of some words
   * E.g. if we provide an URL obp/v2.1.0/users/current/customers?format=ISO20022
   * JSON response is changed from "currency":"EUR" to "ccy":"EUR"
   *
   * @return A name of the parameter
   */
  def nameOfSpellingParam(): String = "spelling"

  def getSpellingParam(): Box[String] = ObpS.param(nameOfSpellingParam())

  def getHeadersCommonPart() = headers ::: List((ResponseHeader.`Correlation-Id`, getCorrelationId()))

  def getHeaders() = getHeadersCommonPart() ::: getGatewayResponseHeader()
  case class CustomResponseHeaders(list: List[(String, String)])
  //This is used for get the value from props `email_domain_to_space_mappings`
  case class EmailDomainToSpaceMapping(
    domain: String,
    bank_ids: List[String]
  )
  //This is used for get the value from props `skip_consent_sca_for_consumer_id_pairs`
  case class ConsumerIdPair(
    grantor_consumer_id: String,
    grantee_consumer_id: String
  )

  case class EmailDomainToEntitlementMapping(
    domain: String,
    entitlements: List[CreateEntitlementJSON]
  )

  //Note: changed noContent--> defaultSuccess, because of the Swagger format. (Not support empty in DataType, maybe fix it latter.)
  def noContentJsonResponse(implicit headers: CustomResponseHeaders = CustomResponseHeaders(Nil)) : JsonResponse =
    JsonResponse(JNull, getHeaders() ::: headers.list, Nil, 204)

  def successJsonResponse(json: JsonAST.JValue, httpCode : Int = 200)(implicit headers: CustomResponseHeaders = CustomResponseHeaders(Nil)) : JsonResponse = {
    val cc = ApiSession.updateCallContext(Spelling(getSpellingParam()), None)
    val jsonAst = ApiSession.processJson(json, cc)
    JsonResponse(jsonAst, getHeaders() ::: headers.list, Nil, httpCode)
  }

  def createdJsonResponse(json: JsonAST.JValue, httpCode : Int = 201)(implicit headers: CustomResponseHeaders = CustomResponseHeaders(Nil)) : JsonResponse = {
    val cc = ApiSession.updateCallContext(Spelling(getSpellingParam()), None)
    val jsonAst = ApiSession.processJson(json, cc)
    JsonResponse(jsonAst, getHeaders() ::: headers.list, Nil, httpCode)
  }

  // exclude all values that defined in props "excluded.response.field.values"
  val excludedFieldValues = APIUtil.getPropsValue("excluded.response.field.values").map[JArray](it => json.parse(it).asInstanceOf[JArray])

  def successJsonResponseNewStyle(cc: Any, callContext: Option[CallContext], httpCode : Int = 200)(implicit headers: CustomResponseHeaders = CustomResponseHeaders(Nil)) : JsonResponse = {
    val jsonAst: JValue = {
      val partialFunctionName = callContext.map(_.resourceDocument.map(_.partialFunctionName)).flatten.getOrElse("")
      if (
        nameOf(code.api.v5_1_0.Http4s510.Implementations5_1_0.getMetrics).equals(partialFunctionName) ||
        nameOf(code.api.v5_0_0.Http4s500.Implementations5_0_0.getMetricsAtBank).equals(partialFunctionName) ||
        nameOf(Implementations2_2_0.getConnectorMetrics).equals(partialFunctionName)
      ) {
        ApiSession.processJson(Extraction.decompose(cc)(CustomJsonFormats.losslessFormats), callContext)
      } else {
        ApiSession.processJson((Extraction.decompose(cc)), callContext)
      }
    }
    val excludeOptionalFieldsParam = getHttpRequestUrlParam(callContext.map(_.url).getOrElse(""),"exclude-optional-fields")
    val excludedResponseBehaviour = APIUtil.getPropsAsBoolValue("excluded.response.behaviour", false)
    //excludeOptionalFieldsParamValue has top priority, then the excludedResponseBehaviour props.
    val jsonValue = excludedFieldValues match {
      case Full(JArray(arr:List[JValue])) if (excludeOptionalFieldsParam.equalsIgnoreCase("true") || (excludeOptionalFieldsParam.equalsIgnoreCase("") && excludedResponseBehaviour))=>
        JsonUtils.deleteFieldRec(jsonAst)(v => arr.contains(v.value))
      case _ => jsonAst
    }

    callContext match {
      case Some(c) if c.httpCode.isDefined && c.httpCode.get == 204 =>
        val httpBody = None
        val jwsHeaders = getSignRequestHeadersNewStyle(callContext,httpBody).list
        val responseHeaders = getRequestHeadersNewStyle(callContext,httpBody).list
        JsonResponse(JNull, getHeaders() ::: headers.list ::: jwsHeaders ::: responseHeaders, Nil, 204)
      case Some(c) if c.httpCode.isDefined =>
        val httpBody = Full(com.openbankproject.commons.util.JsonAliases.compactRender(jsonValue))
        val jwsHeaders = getSignRequestHeadersNewStyle(callContext,httpBody).list
        val responseHeaders = getRequestHeadersNewStyle(callContext,httpBody).list
        val code = checkConditionalRequest(callContext, c.verb, c.httpCode.get, httpBody)
        if(code == 304)
          JsonResponse(JNull, getHeaders() ::: headers.list ::: jwsHeaders ::: responseHeaders, Nil, code)
        else
          JsonResponse(jsonValue, getHeaders() ::: headers.list ::: jwsHeaders ::: responseHeaders, Nil, code)
      case Some(c) if c.verb.toUpperCase() == "DELETE" =>
        val httpBody = None
        val jwsHeaders = getSignRequestHeadersNewStyle(callContext,httpBody).list
        val responseHeaders = getRequestHeadersNewStyle(callContext,httpBody).list
        JsonResponse(JNull, getHeaders() ::: headers.list ::: jwsHeaders ::: responseHeaders, Nil, 204)
      case _ =>
        val httpBody = Full(com.openbankproject.commons.util.JsonAliases.compactRender(jsonValue))
        val jwsHeaders = getSignRequestHeadersNewStyle(callContext,httpBody).list
        val responseHeaders = getRequestHeadersNewStyle(callContext,httpBody).list
        JsonResponse(jsonValue, getHeaders() ::: headers.list ::: jwsHeaders ::: responseHeaders, Nil, httpCode)
    }
  }

  def acceptedJsonResponse(json: JsonAST.JValue, httpCode : Int = 202)(implicit headers: CustomResponseHeaders = CustomResponseHeaders(Nil)) : JsonResponse = {
    val cc = ApiSession.updateCallContext(Spelling(getSpellingParam()), None)
    val jsonAst = ApiSession.processJson(json, cc)
    JsonResponse(jsonAst, getHeaders() ::: headers.list, Nil, httpCode)
  }

  def errorJsonResponse(message : String = "error", httpCode : Int = 400, callContextLight: Option[CallContextLight] = None)(implicit headers: CustomResponseHeaders = CustomResponseHeaders(Nil)) : JsonResponse = {
    def check403(message: String): Boolean = {
      message.contains(extractErrorMessageCode(UserHasMissingRoles)) ||
        message.contains(extractErrorMessageCode(UserNoPermissionAccessView)) ||
        message.contains(extractErrorMessageCode(UserHasMissingRoles)) ||
        message.contains(extractErrorMessageCode(UserNotSuperAdminOrMissRole)) ||
        message.contains(extractErrorMessageCode(ConsumerHasMissingRoles))
    }
    def check401(message: String): Boolean = {
      message.contains(extractErrorMessageCode(AuthenticatedUserIsRequired))
    }
    def check408(message: String): Boolean = {
      message.contains(extractErrorMessageCode(requestTimeout))
    }
    def check429(message: String): Boolean = {
      List(TooManyRequests, TooManyRequestsSelfService, TooManyRequestsAuth)
        .exists(m => message.contains(extractErrorMessageCode(m)))
    }
    val (code, responseHeaders) =
      message match {
        case msg if check401(msg) =>
          val host = Constant.HostName
          val headerValue = s"""OAuth realm="$host", Bearer realm="$host", DirectLogin realm="$host""""
          val addHeader = List((ResponseHeader.`WWW-Authenticate`, headerValue))
          (401, getHeaders() ::: headers.list ::: addHeader)
        case msg if check403(msg) =>
          (403, getHeaders() ::: headers.list)
        case msg if check408(msg) =>
          (408, getHeaders() ::: headers.list ::: List((ResponseHeader.Connection, "close")))
        case msg if check429(msg) =>
          (429, getHeaders() ::: headers.list)
        case _ =>
          (httpCode, getHeaders() ::: headers.list)
      }
    def composeErrorMessage() = {
      val path = callContextLight.map(_.url).getOrElse("")
      if (path.contains(ConstantsBG.berlinGroupVersion1.urlPrefix)) {
        val path =
          if(APIUtil.getPropsAsBoolValue("berlin_group_error_message_show_path", defaultValue = true))
            callContextLight.map(_.url)
          else
            None
        val codeText = BerlinGroupError.translateToBerlinGroupError(code.toString, message)
        val errorMessagesBG = ErrorMessagesBG(tppMessages = List(ErrorMessageBG(category = "ERROR", code = codeText, path = path,
          text = BerlinGroupError.withoutBackendDetails(message))))
        Extraction.decompose(errorMessagesBG)
      } else {
        Extraction.decompose(ErrorMessage(message = message, code = code))
      }
    }
    val errorMessageAst: json.JValue = composeErrorMessage()
    val httpBody = com.openbankproject.commons.util.JsonAliases.compactRender(errorMessageAst)
    val jwsHeaders: CustomResponseHeaders = getSignRequestHeadersError(callContextLight, httpBody)
    JsonResponse(errorMessageAst, responseHeaders ::: jwsHeaders.list, Nil, code)
  }

  def notImplementedJsonResponse(message : String = ErrorMessages.NotImplemented, httpCode : Int = 501)(implicit headers: CustomResponseHeaders = CustomResponseHeaders(Nil)) : JsonResponse =
    JsonResponse(Extraction.decompose(ErrorMessage(message = message, code = httpCode)), getHeaders() ::: headers.list, Nil, httpCode)


  def oauthHeaderRequiredJsonResponse(implicit headers: CustomResponseHeaders = CustomResponseHeaders(Nil)) : JsonResponse =
    JsonResponse(Extraction.decompose(ErrorMessage(message = "Authentication via OAuth is required", code = 400)), getHeaders() ::: headers.list, Nil, 400)

  lazy val CurrencyIsoCodeFromXmlFile: Elem = {
    val is = getClass.getResourceAsStream("/media/xml/ISOCurrencyCodes.xml")
    if (is == null) throw new RuntimeException(s"$UnknownError,ISOCurrencyCodes.xml is missing in OBP server.  ")
    val xml = XML.load(is)
    is.close()
    xml
  }

  /** Checks that OBP knows the currency code. The answer comes from the asset registry; see code.asset.AssetLookup. */
  def isValidCurrencyISOCode(currencyCode: String): Boolean = code.asset.AssetLookup.isKnownCode(currencyCode)

  /**
   * These are the currency codes OBP accepted before the asset registry existed: every code in the
   * ISOCurrencyCodes.xml file, plus XBT (bitcoin under its ISO-style code). AssetLookup falls back to
   * them when the registry cannot be read. Use isValidCurrencyISOCode everywhere else.
   */
  lazy val builtInCurrencyCodes: Set[String] =
    ((CurrencyIsoCodeFromXmlFile \"CcyTbl" \ "CcyNtry" \ "Ccy").map(_.text).mkString(" ").split("\\s+") :+ "XBT").toSet

  /** Check the id values from GUI, such as ACCOUNT_ID, BANK_ID ...  */
  def isValidID(id :String):Boolean= {
    val regex = """^([A-Za-z0-9\-_.]+)$""".r
    id match {
      case regex(e) if(e.length<256) => true
      case _ => false
    }
  }





  /** Password policy pattern strings, published verbatim via GET /public/password-config (v7.0.0)
   * and enforced by fullPasswordValidation below. Written in the portable regex subset only
   * (no Java nested character classes, no \d), so the identical string gives the same verdicts
   * in Java, JavaScript and Python.
   *
   * Composition branch — 10 to 16 printable ASCII characters (space excluded):
   *   (?=.*[0-9])                                   at least one digit
   *   (?=.*[a-z])                                   at least one lower case
   *   (?=.*[A-Z])                                   at least one upper case
   *   (?=.*[\x21-\x2f\x3a-\x40\x5b-\x60\x7b-\x7e])  at least one special character (the four ASCII punctuation blocks)
   * Passphrase branch — 17 to 512 printable ASCII characters (space excluded), no composition rules.
   */
  val passwordCompositionPolicyRegex = // NOSONAR — a validation regex, not a hard-coded credential
    """^(?=.*[0-9])(?=.*[a-z])(?=.*[A-Z])(?=.*[\x21-\x2f\x3a-\x40\x5b-\x60\x7b-\x7e])[\x21-\x7e]{10,16}$"""
  val passwordPassphrasePolicyRegex = // NOSONAR — a validation regex, not a hard-coded credential
    """^[\x21-\x7e]{17,512}$"""
  private lazy val passwordCompositionPolicyPattern = passwordCompositionPolicyRegex.r.pattern
  private lazy val passwordPassphrasePolicyPattern = passwordPassphrasePolicyRegex.r.pattern

  /** enforce the password when it is being SET (user creation, password reset).
   * The rules :
   * 1) length is >16 characters without composition rules but max length <= 512
   * 2) or Min 10 characters with mixed numbers + letters + upper+lower case + at least one special character.
   * No branch accepts spaces. This is never applied to already-stored passwords —
   * login paths use basicPasswordValidation, which still accepts space because passwords
   * saved under the pre-2026 policy may legitimately contain one.
   * */
  def fullPasswordValidation(password: String): Boolean = {
    // the two published policy branches fully constrain characters and length
    passwordPassphrasePolicyPattern.matcher(password).matches() ||
      passwordCompositionPolicyPattern.matcher(password).matches()
  }

  /** only  A-Z, a-z, 0-9,-,_,. =, & and max length <= 2048  */
  def basicUriAndQueryStringValidation(urlString: String): Boolean = {
    val regex =
      """^(([^:/?#]+):)?(//([^/?#]*))?([^?#]*)(\?([^#]*))?(#(.*))?""".r
    val decodeUrlValue = URLDecoder.decode(urlString, "UTF-8").trim()
    decodeUrlValue match {
      case regex(_*) if (decodeUrlValue.length <= 2048) => true
      case _ => false
    }
  }



  /** These three functions check rather than assert. I.e. they are silent if OK and return an error message if not.
   * They do not throw an exception on failure thus they are not assertions
   */

  /** only  A-Z, a-z and max length <= 512  */
  def checkMediumAlpha(value:String): String ={
    val valueLength = value.length
    val regex = """^([A-Za-z]+)$""".r
    value match {
      case regex(e) if(valueLength <= 512) => SILENCE_IS_GOLDEN
      case regex(e) if(valueLength > 512) => ErrorMessages.InvalidValueLength
      case _ => ErrorMessages.InvalidValueCharacters
    }
  }

  /** only  A-Z, a-z, 0-9 and max length <= 512  */
  def basicConsumerKeyValidation(value:String): String ={
    val valueLength = value.length
    val regex = """^([A-Za-z0-9-]+)$""".r
    value match {
      case regex(e) if(valueLength <= 512) => SILENCE_IS_GOLDEN
      case regex(e) if(valueLength > 512) => ErrorMessages.ConsumerKeyIsToLong
      case _ => ErrorMessages.ConsumerKeyIsInvalid
    }
  }

  /** only support en_GB, es_ES at the moment, will support more later*/
  def obpLocaleValidation(value:String): String ={
    if(value.equalsIgnoreCase("es_Es") || value.equalsIgnoreCase("ro_RO") || value.equalsIgnoreCase("en_GB"))
      SILENCE_IS_GOLDEN
    else
      ErrorMessages.InvalidLocale
  }

  /** printable ASCII only (0x20-0x7E: letters, digits, all ASCII punctuation and space), max length <= 512 */
  def basicPasswordValidation(value:String): String ={
    val valueLength = value.length
    // portable regex subset only (no Java nested character classes) — see fullPasswordValidation
    val regex = """^[\x20-\x7e]+$""".r

    if (!regex.pattern.matcher(value).matches()) {
      return ErrorMessages.InvalidValueCharacters
    }

    if (valueLength > 512) {
      return ErrorMessages.InvalidValueLength
    }

    SILENCE_IS_GOLDEN
  }

  /** only  A-Z, a-z, 0-9, -, _, ., @, and max length <= 512  */
  def checkMediumString(value:String): String ={
    val valueLength = value.length
    val regex = """^([A-Za-z0-9\-._@]+)$""".r
    value match {
      case regex(e) if(valueLength <= 512) => SILENCE_IS_GOLDEN
      case regex(e) if(valueLength > 512) => ErrorMessages.InvalidValueLength
      case _ => ErrorMessages.InvalidValueCharacters
    }
  }

  /** only  A-Z, a-z, 0-9, -, _, ., and max length <= 16. NOTE: This function requires at least ONE character (+ in the regx). If you want to accept zero characters use checkOptionalShortString.  */
  def checkShortString(value:String): String ={
    val valueLength = value.length
    val regex = """^([A-Za-z0-9\-._]+)$""".r
    value match {
      case regex(e) if(valueLength <= 16) => SILENCE_IS_GOLDEN
      case regex(e) if(valueLength > 16) => ErrorMessages.InvalidValueLength
      case _ => ErrorMessages.InvalidValueCharacters
    }
  }

  /** only  A-Z, a-z, 0-9, -, _, ., and max length <= 16, allows empty string  */
  def checkOptionalShortString(value:String): String ={
    val valueLength = value.length
    val regex = """^([A-Za-z0-9\-._]*)$""".r
    value match {
      case regex(e) if(valueLength <= 16) => SILENCE_IS_GOLDEN
      case regex(e) if(valueLength > 16) => ErrorMessages.InvalidValueLength
      case _ => ErrorMessages.InvalidValueCharacters
    }
  }



  /** only  A-Z, a-z, 0-9, -, _, ., and max length <= 36
   * OBP APIUtil.generateUUID() length is 36 here.*/
  def checkObpId(value:String): String ={
    val valueLength = value.length
    val regex = """^([A-Za-z0-9\-._]+)$""".r
    value match {
      case _ if value.isEmpty => SILENCE_IS_GOLDEN
      case regex(e) if(valueLength <= 36) => SILENCE_IS_GOLDEN
      case regex(e) if(valueLength > 36) => ErrorMessages.InvalidValueLength+" The maximum  OBP id length is 36. "
      case _ => ErrorMessages.InvalidValueCharacters + " only  A-Z, a-z, 0-9, -, _, ., and max length <= 36 "
    }
  }

  /** only  A-Z, a-z, 0-9, -, _, ., @, space and max length <= 512  */
  def checkUsernameString(value:String): String ={
    val valueLength = value.length
    val regex = """^([A-Za-z0-9\-._@ ]+)$""".r
    value match {
      case regex(e) if(valueLength <= 512) => SILENCE_IS_GOLDEN
      case regex(e) if(valueLength > 512) => ErrorMessages.InvalidValueLength
      case _ => ErrorMessages.InvalidValueCharacters
    }
  }


  def ValueOrOBP(text : String) =
    text match {
      case t if t == null => "OBP"
      case t if t.length > 0 => t
      case _ => "OBP"
    }

  def ValueOrOBPId(text : String, OBPId: String) =
    text match {
      case t if t == null => OBPId
      case t if t.length > 0 => t
      case _ => OBPId
    }

  def dateOrNone(date : Date): Option[String] =
    if(date == null)
      None
    else
      Some(APIUtil.DateWithMsRollbackFormat.format(date))
  
  def stringOrNull(text : String) =
    if(text == null || text.isEmpty)
      null
    else
      text
  
  def stringOrNone(text : String) =
    if(text == null || text.isEmpty)
      None
    else
      Some(text)
  
  def listOrNone(text : String) =
    if(text == null || text.isEmpty)
      None
    else
      Some(List(text))
  
  def nullToString(text : String) =
    if(text == null)
      null
    else
      text

  def stringOptionOrNull(text : Option[String]) =
    text match {
      case Some(t) => stringOrNull(t)
      case _ => null
    }

  //started -- Filtering and Paging relevant methods////////////////////////////
  def parseObpStandardDate(date: String): Box[Date] =
  {
    val parsedDate = tryo{DateWithMsFormat.parse(date)}

    //This is for V1.0 V1.1 and V1.2.0 and V1.2.1 
    lazy val fallBackParsedDate = tryo{DateWithMsRollbackFormat.parse(date)}

    if (parsedDate.isDefined)
    {
      Full(parsedDate.openOrThrowException(attemptedToOpenAnEmptyBox))
    }
    else if (fallBackParsedDate.isDefined)
    {
      Full(fallBackParsedDate.openOrThrowException(attemptedToOpenAnEmptyBox))
    }
    else
    {
      logger.warn(s"Failed to parse date string: '$date'. Expected format: ${DateWithMsFormat.toPattern}")
      Failure(FilterDateFormatError)
    }
  }




  /**
   * Extract the `values` from HTTPParam by the `name`.
   * In HTTPParam, the values is a List[String], It supports many values for one name
   * So this method returns a Box[List[String]. If there is no values, we return Empty instead of Full(List())
   */
  def getHttpValues(httpParams: List[HTTPParam], name: String): Box[List[String]] ={
    for{
      httpParams <- Full(httpParams)
      valueList <- Full(httpParams.filter(_.name.equalsIgnoreCase(name)).map(_.values).flatten)
      values <- Full(valueList) if(valueList.length > 0)//return Empty instead of Full(List())
    } yield values
  }

  def getSortDirection(httpParams: List[HTTPParam]): Box[OBPOrder] = {

    def validate(v: String) = {
      if (v.toLowerCase == "desc" || v.toLowerCase == "asc") {
        Full(OBPOrder(Some(v.toLowerCase)))
      }
      else {
        Failure(FilterSortDirectionError)
      }
    }

    (getHttpValues(httpParams, "sort_direction"), getHttpValues(httpParams, "obp_sort_direction")) match {
      case (Full(left), _) =>
        validate(left.head)
      case (_, Full(r)) =>
        validate(r.head)
      case _ => Full(OBPOrder(None))
    }

  }

  def getFromDate(httpParams: List[HTTPParam]): Box[OBPFromDate] = {
    val date: Box[Date] = (getHttpValues(httpParams, "from_date"), getHttpValues(httpParams, "obp_from_date")) match {
      case (Full(left),_) =>
        parseObpStandardDate(left.head)
      case (_, Full(right)) =>
        parseObpStandardDate(right.head)
      case _ =>
        Full(theEpochTime) // Set epoch time. The Unix epoch is 00:00:00 UTC on 1 January 1970.
    }
    date.map(OBPFromDate(_))
  }

  def getToDate(httpParams: List[HTTPParam]): Box[OBPToDate] = {
    val date: Box[Date] = (getHttpValues(httpParams, "to_date"), getHttpValues(httpParams, "obp_to_date")) match {
      case (Full(left),_) =>
        parseObpStandardDate(left.head)
      case (_, Full(right)) =>
        parseObpStandardDate(right.head)
      case _ => {
        Full(APIUtil.ToDateInFuture)
      }
    }

    date.map(OBPToDate(_))
  }

  def getOffset(httpParams: List[HTTPParam]): Box[OBPOffset] = {
    (getPaginationParam(httpParams, "offset", None, 0, FilterOffersetError), getPaginationParam(httpParams, "obp_offset", Some(Constant.Pagination.offset), 0, FilterOffersetError)) match {
      case (Full(left), _) =>
        Full(OBPOffset(left))
      case (Failure(m, e, c), _) =>
        Failure(m, e, c)
      case (_, Full(right)) =>
        Full(OBPOffset(right))
      case (_, Failure(m, e, c)) =>
        Failure(m, e, c)
      case _ => Full(OBPOffset(Constant.Pagination.offset))
    }
  }

  def getLimit(httpParams: List[HTTPParam]): Box[OBPLimit] = {
    (getPaginationParam(httpParams, "limit", None, 1, FilterLimitError), getPaginationParam(httpParams, "obp_limit", Some(Constant.Pagination.limit), 1, FilterLimitError)) match {
      case (Full(left), _) =>
        Full(OBPLimit(left))
      case (Failure(m, e, c), _) =>
        Failure(m, e, c)
      case (_, Full(right)) =>
        Full(OBPLimit(right))
      case (_, Failure(m, e, c)) =>
        Failure(m, e, c)
      case _ => Full(OBPLimit(Constant.Pagination.limit))
    }
  }

  private def getPaginationParam(httpParams: List[HTTPParam], paramName: String, defaultValue: Option[Int], minimumValue: Int, errorMsg: String): Box[Int]= {
    getHttpValues(httpParams, paramName) match {
      case Full(v) => {
        tryo{
          v.head.toInt
        } match {
          case Full(value) => {
            if(value >= minimumValue){
              Full(value)
            }
            else{
              Failure(errorMsg)
            }
          }
          case _ => Failure(errorMsg)
        }
      }
      case _ =>
        defaultValue match {
          case Some(default) => Full(default)
          case _ => Empty
        }
    }
  }

  def getHttpParamValuesByName(httpParams: List[HTTPParam], name: String): Box[OBPQueryParam] = {
    val obpQueryParam = for {
      values <- getHttpValues(httpParams, name)
      obpQueryParam <- name match {
        case "anon" =>
          for{
            value <- tryo(values.head.toBoolean)?~! FilterAnonFormatError
            anon = OBPAnon(value)
          }yield anon
        case "is_deleted" =>
          for {
            value <- tryo(values.head.toBoolean) ?~! FilterIsDeletedFormatError
            deleted = OBPIsDeleted(value)
          } yield deleted
        case "sort_by" =>
          if (SortFields.All.contains(values.head)) Full(OBPSortBy(values.head))
          else Failure(FilterSortByError)
        case "status" => Full(OBPStatus(values.head))
        case "consumer_id" => Full(OBPConsumerId(values.head))
        case "azp" => Full(OBPAzp(values.head))
        case "iss" => Full(OBPIss(values.head))
        case "consent_id" => Full(OBPConsentId(values.head))
        case "consent_reference_id" => Full(OBPConsentReferenceId(values.head))
        case "certificate_trust" => Full(OBPCertificateTrust(values.head))
        case "domain_api_url" => Full(OBPDomainApiUrl(values.head))
        case "user_id" => Full(OBPUserId(values.head))
        case "provider_provider_id" => Full(ProviderProviderId(values.head))
        case "bank_id" => Full(OBPBankId(values.head))
        case "account_id" => Full(OBPAccountId(values.head))
        case "url" => Full(OBPUrl(values.head))
        case "app_name" => Full(OBPAppName(values.head))
        case "implemented_by_partial_function" => Full(OBPImplementedByPartialFunction(values.head))
        case "implemented_in_version" => Full(OBPImplementedInVersion(values.head))
        case "verb" => Full(OBPVerb(values.head))
        case "correlation_id" => Full(OBPCorrelationId(values.head))
        case "duration" =>
          for{
            value <- tryo(values.head.toLong )?~! FilterDurationFormatError
            anon = OBPDuration(value)
          }yield anon
        case "exclude_app_names" => Full(OBPExcludeAppNames(values)) //This will return a string list.
        case "exclude_url_patterns" => Full(OBPExcludeUrlPatterns(values))//This will return a string list.
        case "exclude_implemented_by_partial_functions" => Full(OBPExcludeImplementedByPartialFunctions(values)) //This will return a string list.
        case "include_app_names" => Full(OBPIncludeAppNames(values)) //This will return a string list.
        case "include_url_patterns" => Full(OBPIncludeUrlPatterns(values))//This will return a string list.
        case "include_implemented_by_partial_functions" => Full(OBPIncludeImplementedByPartialFunctions(values)) //This will return a string list.
        case "function_name" => Full(OBPFunctionName(values.head))
        case "connector_name" => Full(OBPConnectorName(values.head))
        case "customer_id" => Full(OBPCustomerId(values.head))
        case "locked_status" => Full(OBPLockedStatus(values.head))
        case "role_name" => Full(OBPRoleName(values.head))
        case "provider" => Full(OBPProvider(values.head))
        case "username" => Full(OBPUsername(values.head))
        case "email" => Full(OBPEmail(values.head))
        case _ => Full(OBPEmpty())
      }
    } yield
      obpQueryParam

    obpQueryParam match {
      case Empty => Full(OBPEmpty()) //Only Map Empty to Full(OBPEmpty())
      case others => others
    }
  }

  def createQueriesByHttpParams(httpParams: List[HTTPParam]): Box[List[OBPQueryParam]] = {
    for{
      sortBy <- getHttpParamValuesByName(httpParams, "sort_by")
      sortDirection <- getSortDirection(httpParams)
      fromDate <- getFromDate(httpParams)
      toDate <- getToDate(httpParams)
      limit <- getLimit(httpParams)
      offset <- getOffset(httpParams)
      //all optional fields
      status <- getHttpParamValuesByName(httpParams,"status")
      anon <- getHttpParamValuesByName(httpParams,"anon")
      deletedStatus <- getHttpParamValuesByName(httpParams,"is_deleted")
      consumerId <- getHttpParamValuesByName(httpParams,"consumer_id")
      azp <- getHttpParamValuesByName(httpParams,"azp")
      iss <- getHttpParamValuesByName(httpParams,"iss")
      consentId <- getHttpParamValuesByName(httpParams,"consent_id")
      userId <- getHttpParamValuesByName(httpParams, "user_id")
      providerProviderId <- getHttpParamValuesByName(httpParams, "provider_provider_id")
      bankId <- getHttpParamValuesByName(httpParams, "bank_id")
      accountId <- getHttpParamValuesByName(httpParams, "account_id")
      url <- getHttpParamValuesByName(httpParams, "url")
      appName <- getHttpParamValuesByName(httpParams, "app_name")
      implementedByPartialFunction <- getHttpParamValuesByName(httpParams, "implemented_by_partial_function")
      implementedInVersion <- getHttpParamValuesByName(httpParams, "implemented_in_version")
      verb <- getHttpParamValuesByName(httpParams, "verb")
      correlationId <- getHttpParamValuesByName(httpParams, "correlation_id")
      duration <- getHttpParamValuesByName(httpParams, "duration")
      excludeAppNames <- getHttpParamValuesByName(httpParams, "exclude_app_names")
      includeAppNames <- getHttpParamValuesByName(httpParams, "include_app_names")
      excludeUrlPattern <- getHttpParamValuesByName(httpParams, "exclude_url_patterns")
      includeUrlPattern <- getHttpParamValuesByName(httpParams, "include_url_patterns")
      excludeImplementedByPartialfunctions <- getHttpParamValuesByName(httpParams, "exclude_implemented_by_partial_functions")
      includeImplementedByPartialfunctions <- getHttpParamValuesByName(httpParams, "include_implemented_by_partial_functions")
      connectorName <- getHttpParamValuesByName(httpParams, "connector_name")
      functionName <- getHttpParamValuesByName(httpParams, "function_name")
      customerId <- getHttpParamValuesByName(httpParams, "customer_id")
      lockedStatus <- getHttpParamValuesByName(httpParams, "locked_status")
      roleName <- getHttpParamValuesByName(httpParams, "role_name")
      provider <- getHttpParamValuesByName(httpParams, "provider")
      username <- getHttpParamValuesByName(httpParams, "username")
      email <- getHttpParamValuesByName(httpParams, "email")
      httpStatusCode <- getHttpParamValuesByName(httpParams, "http_status_code")
      // Read here so that the metrics endpoints actually apply these filters: getHttpParamValuesByName maps
      // each name to its query param, but a name not read in this list never reaches a query.
      consentReferenceId <- getHttpParamValuesByName(httpParams, "consent_reference_id")
      certificateTrust <- getHttpParamValuesByName(httpParams, "certificate_trust")
      domainApiUrl <- getHttpParamValuesByName(httpParams, "domain_api_url")
    }yield{
      // Extract the sort field name from the sort_by query param (e.g. "url", "date").
      // OBPOrdering expects Option[String], but sortBy is an OBPQueryParam.
      val sortField = sortBy match {
        case OBPSortBy(v) => Some(v)
        case _ => None
      }
      val ordering = OBPOrdering(sortField, sortDirection)
      //This guarantee the order
      List(limit, offset, ordering, sortBy, fromDate, toDate,
        anon, status, consumerId, azp, iss, consentId, userId, providerProviderId, url, appName, implementedByPartialFunction, implementedInVersion,
        verb, correlationId, duration, httpStatusCode, excludeAppNames, excludeUrlPattern, excludeImplementedByPartialfunctions,
        includeAppNames, includeUrlPattern, includeImplementedByPartialfunctions,
        connectorName,functionName, bankId, accountId, customerId, lockedStatus, roleName, provider, username, email, deletedStatus,
        consentReferenceId, certificateTrust, domainApiUrl
      ).filter(_ != OBPEmpty())
    }
  }

  def createQueriesByHttpParamsFuture(httpParams: List[HTTPParam], callContext: Option[CallContext]): OBPReturnType[List[OBPQueryParam]] = {
    Future(createQueriesByHttpParams(httpParams: List[HTTPParam])) map { i =>
      (i, callContext) 
    } map { x => 
      fullBoxOrException(x._1 ~> APIFailureNewStyle(InvalidFilterParameterFormat, 400, callContext.map(_.toLight)))
    } map { unboxFull(_) } map { i => 
      val limit: Option[String] = i.collectFirst { case OBPLimit(value) => value.toString }
      val offset: Option[String] = i.collectFirst { case OBPOffset(value) => value.toString }
      (i, callContext.map(_.copy(paginationOffset = offset, paginationLimit = limit))) 
    }
  }

  /**
   * Here we use the HTTPParam case class from liftweb.
   * We try to keep it the same as `S.request.openOrThrowException(attemptedToOpenAnEmptyBox).request.headers`, so we unite the URLs and headers.
   *
   * @param httpRequestUrl  = eg: /obp/v3.1.0/management/metrics/top-consumers?from_date=$DateWithMsExampleString&to_date=$DateWithMsExampleString
   * @return List(HTTPParam("from_date","$DateWithMsExampleString"),HTTPParam("to_date","$DateWithMsExampleString"))
   */
  def createHttpParamsByUrl(httpRequestUrl: String): Box[List[HTTPParam]] = {
    val sleep = getHttpRequestUrlParam(httpRequestUrl,"sleep")
    val sortBy = getHttpRequestUrlParam(httpRequestUrl,"sort_by")
    val sortDirection = getHttpRequestUrlParam(httpRequestUrl,"sort_direction")
    val fromDate =  getHttpRequestUrlParam(httpRequestUrl,"from_date")
    val toDate =  getHttpRequestUrlParam(httpRequestUrl,"to_date")
    val limit =  getHttpRequestUrlParam(httpRequestUrl,"limit")
    val offset =  getHttpRequestUrlParam(httpRequestUrl,"offset")
    val anon =  getHttpRequestUrlParam(httpRequestUrl,"anon")
    val status =  getHttpRequestUrlParam(httpRequestUrl,"status")
    val isDeleted = getHttpRequestUrlParam(httpRequestUrl, "is_deleted")
    val consumerId =  getHttpRequestUrlParam(httpRequestUrl,"consumer_id")
    val iss =  getHttpRequestUrlParam(httpRequestUrl,"iss")
    val azp =  getHttpRequestUrlParam(httpRequestUrl,"azp")
    val consentId =  getHttpRequestUrlParam(httpRequestUrl,"consent_id")
    val consentReferenceId =  getHttpRequestUrlParam(httpRequestUrl,"consent_reference_id")
    val certificateTrust =  getHttpRequestUrlParam(httpRequestUrl,"certificate_trust")
    val domainApiUrl =  getHttpRequestUrlParam(httpRequestUrl,"domain_api_url")
    val userId =  getHttpRequestUrlParam(httpRequestUrl, "user_id")
    val providerProviderId =  getHttpRequestUrlParam(httpRequestUrl, "provider_provider_id")
    val bankId =  getHttpRequestUrlParam(httpRequestUrl, "bank_id")
    val accountId =  getHttpRequestUrlParam(httpRequestUrl, "account_id")
    val url =  getHttpRequestUrlParam(httpRequestUrl, "url")
    val appName =  getHttpRequestUrlParam(httpRequestUrl, "app_name")
    val implementedByPartialFunction =  getHttpRequestUrlParam(httpRequestUrl, "implemented_by_partial_function")
    val implementedInVersion =  getHttpRequestUrlParam(httpRequestUrl, "implemented_in_version")
    val verb =  getHttpRequestUrlParam(httpRequestUrl, "verb")
    val correlationId =  getHttpRequestUrlParam(httpRequestUrl, "correlation_id")
    val duration =  getHttpRequestUrlParam(httpRequestUrl, "duration")
    val currency =  getHttpRequestUrlParam(httpRequestUrl, "currency")
    val amount =  getHttpRequestUrlParam(httpRequestUrl, "amount")
    val customerId =  getHttpRequestUrlParam(httpRequestUrl, "customer_id")
    val lockedStatus =  getHttpRequestUrlParam(httpRequestUrl, "locked_status")
    val roleName =  getHttpRequestUrlParam(httpRequestUrl, "role_name")
    val provider =  getHttpRequestUrlParam(httpRequestUrl, "provider")
    val username =  getHttpRequestUrlParam(httpRequestUrl, "username")
    val email =  getHttpRequestUrlParam(httpRequestUrl, "email")

    //The following three are not a string, it should be List of String
    //eg: exclude_app_names=A,B,C --> List(A,B,C)
    val excludeAppNames =  getHttpRequestUrlParam(httpRequestUrl, "exclude_app_names").split(",").toList
    val excludeUrlPattern =  getHttpRequestUrlParam(httpRequestUrl, "exclude_url_patterns").split(",").toList
    val excludeImplementedByPartialfunctions =  getHttpRequestUrlParam(httpRequestUrl, "exclude_implemented_by_partial_functions").split(",").toList
    
    val includeAppNames =  getHttpRequestUrlParam(httpRequestUrl, "include_app_names").split(",").toList
    val includeUrlPattern =  getHttpRequestUrlParam(httpRequestUrl, "include_url_patterns").split(",").toList
    val includeImplementedByPartialfunctions = getHttpRequestUrlParam(httpRequestUrl, "include_implemented_by_partial_functions").split(",").toList

    val functionName =  getHttpRequestUrlParam(httpRequestUrl, "function_name")
    val connectorName =  getHttpRequestUrlParam(httpRequestUrl, "connector_name")

    Full(List(
      HTTPParam("sort_by",sortBy), HTTPParam("sort_direction",sortDirection), HTTPParam("from_date",fromDate), HTTPParam("to_date", toDate), HTTPParam("limit",limit), HTTPParam("offset",offset),
      HTTPParam("anon", anon), HTTPParam("status", status), HTTPParam("consumer_id", consumerId), HTTPParam("azp", azp), HTTPParam("iss", iss), HTTPParam("consent_id", consentId), HTTPParam("consent_reference_id", consentReferenceId), HTTPParam("certificate_trust", certificateTrust), HTTPParam("domain_api_url", domainApiUrl), HTTPParam("user_id", userId), HTTPParam("provider_provider_id", providerProviderId), HTTPParam("url", url), HTTPParam("app_name", appName),
      HTTPParam("implemented_by_partial_function",implementedByPartialFunction), HTTPParam("implemented_in_version",implementedInVersion), HTTPParam("verb", verb),
      HTTPParam("correlation_id", correlationId), HTTPParam("duration", duration), HTTPParam("exclude_app_names", excludeAppNames),
      HTTPParam("exclude_url_patterns", excludeUrlPattern),HTTPParam("exclude_implemented_by_partial_functions", excludeImplementedByPartialfunctions), 
      HTTPParam("include_app_names", includeAppNames),
      HTTPParam("include_url_patterns", includeUrlPattern),
      HTTPParam("include_implemented_by_partial_functions", includeImplementedByPartialfunctions),
      HTTPParam("function_name", functionName),
      HTTPParam("sleep", sleep),
      HTTPParam("currency", currency),
      HTTPParam("amount", amount),
      HTTPParam("bank_id", bankId),
      HTTPParam("account_id", accountId),
      HTTPParam("connector_name", connectorName),
      HTTPParam("customer_id", customerId),
      HTTPParam("is_deleted", isDeleted),
      HTTPParam("locked_status", lockedStatus),
      HTTPParam("role_name", roleName),
      HTTPParam("provider", provider),
      HTTPParam("username", username),
      HTTPParam("email", email)
    ).filter(_.values.head != ""))//Here filter the field when value = "".
  }

  def createHttpParamsByUrlFuture(httpRequestUrl: String) = Future {
    createHttpParamsByUrl(httpRequestUrl: String)
  }

  /**
   *
   * @param httpRequestUrl eg:  /obp/v3.1.0/management/metrics/top-consumers?from_date=$DateWithMsExampleString&to_date=$DateWithMsExampleString
   * @param name eg: from_date
   * @return the $DateWithMsExampleString for the from_date.
   *         There is no error handling here, just extract whatever it got from the Url string. If not value for that name, just return ""
   */
  def getHttpRequestUrlParam(httpRequestUrl: String, name: String): String = {
    val urlAndQueryString =  if (httpRequestUrl.contains("?")) httpRequestUrl.split("\\?",2)(1) else "" // Full(from_date=$DateWithMsExampleString&to_date=$DateWithMsExampleString)
    // Parse each `k=v` pair individually. The previous implementation flattened everything into a single
    // array and then used indexOf(name), which collided when a param VALUE happened to equal another
    // param's NAME (e.g. `?sort_by=email` would cause lookups for `email` to return the next element).
    val pairs: Map[String, String] = urlAndQueryString.split("&").iterator.flatMap { pair =>
      pair.split("=", 2) match {
        case Array(k, v) if k.nonEmpty => Some(k -> v)
        case Array(k)    if k.nonEmpty => Some(k -> "")
        case _                         => None
      }
    }.toMap
    val raw = pairs.getOrElse(name, "")
    // URL-decode percent-escaped values (e.g. %40 → @, %20 → space). Without this, ?email=simon%40tesobe.com
    // reached filter code as the literal 18-char string containing `%40`, which never matched any DB row.
    // Fall back to raw on malformed escapes so SQL-LIKE wildcard values (e.g. `%users%`) still work.
    if (raw.isEmpty) raw
    else try java.net.URLDecoder.decode(raw, "UTF-8")
         catch { case _: IllegalArgumentException => raw }
  }
  //ended -- Filtering and Paging relevant methods  ////////////////////////////


  object OAuth {
    case class Consumer(key: String, secret: String)
    case class Token(value: String, secret: String)

    /** Out-of-band callback code */
    val oob = "oob"
  }

  /*
  Used to document API calls / resources.

  TODO Can we extract apiVersion, apiFunction, requestVerb and requestUrl from partialFunction?

   */

  case class BaseErrorResponseBody(
                                    //code: String,//maybe used, for now, 400,204,200...are handled in RestHelper class
                                    //TODO, this should be a case class name, but for now, the InvalidNumber are just String, not the case class.
                                    name: String,
                                    detail: String
                                  )

  //check #511, https://github.com/OpenBankProject/OBP-API/issues/511
  // get rid of JValue, but in API-EXPLORER or other places, it need the Empty JValue "{}"
  // So create the EmptyClassJson to set the empty JValue "{}"
  case class EmptyClassJson(jsonString: String ="{}")

  /**
   *  PrimaryDataBody is used to make the following ResourceDoc.exampleRequestBody and ResourceDoc.successResponseBody to
   *  support the primitive types(String, Int, Boolean....)
   *  also see@ case class ResourceDoc -> exampleRequestBody: scala.Product and successResponseBody: scala.Product
   *  It is `product` type, not support the primitive scala types.
   *  
   *  following are some usages eg: 
   *  1st: we support empty string for `Create Dynamic Resource Doc` endpoint, json body.example_request_body = "",
   *  2rd: Swagger file use Boolean as response body. 
   *  .....
   *  
   *  
   * Here are the sub-classes of PrimaryDataBody, they can be used for scala.Product type.
   * JArrayBody in APIUtil$ (code.api.util)
   * FloatBody in APIUtil$ (code.api.util)
   * IntBody in APIUtil$ (code.api.util)
   * DoubleBody in APIUtil$ (code.api.util)
   * BigDecimalBody in APIUtil$ (code.api.util)
   * BooleanBody in APIUtil$ (code.api.util)
   * StringBody in APIUtil$ (code.api.util)
   * LongBody in APIUtil$ (code.api.util)
   * BigIntBody in APIUtil$ (code.api.util)
   * EmptyBody$ in APIUtil$ (code.api.util)
   *
   * @tparam T
   */
  sealed abstract class PrimaryDataBody[T] extends JsonAble {
    def value: T

    def swaggerDataTypeName: String = this.asInstanceOf[PrimaryDataBody[_]] match {
      case _: StringBody => "string"
      case _: BooleanBody => "boolean"
      case _: IntBody | _: LongBody | _: BigIntBody => "integer"
      case _: FloatBody | _: DoubleBody | _: BigDecimalBody => "number"
      case _: JArrayBody => "array"
      case EmptyBody => throw new IllegalArgumentException(s"$EmptyBody have no type name.")
    }

    override def toJValue(implicit format: Formats): json.JValue = {
      this.asInstanceOf[PrimaryDataBody[_]] match {
        case EmptyBody => JNothing
        case StringBody(v) => JString(v)
        case BooleanBody(v) => JBool(v)
        case IntBody(v) => JInt(v)
        case LongBody(v) => JInt(v)
        case BigIntBody(v) => JInt(v)
        case FloatBody(v) => JDouble(v)
        case DoubleBody(v) => JDouble(v)
        case BigDecimalBody(v) => JDouble(v.doubleValue)
        case JArrayBody(v) => v
        case _ => throw new RuntimeException(s"$value is not supported, please add a case for it.")
      }
    }
  }

  case object EmptyBody extends PrimaryDataBody[Any] {
    val value: Null = null

    /**
     * @return "EmptyBody"
     */
    override def toString: String = nameOfType[APIUtil.EmptyBody.type]
  }

  case class StringBody(value: String) extends PrimaryDataBody[String]
  case class BooleanBody(value: Boolean) extends PrimaryDataBody[Boolean]
  case class IntBody(value: Int) extends PrimaryDataBody[Int]
  case class LongBody(value: Long) extends PrimaryDataBody[Long]
  case class DoubleBody(value: Double) extends PrimaryDataBody[Double]
  case class FloatBody(value: Float) extends PrimaryDataBody[Float]
  case class BigDecimalBody(value: BigDecimal) extends PrimaryDataBody[BigDecimal]
  case class BigIntBody(value: BigInt) extends PrimaryDataBody[BigInt]
  case class JArrayBody(value: JArray) extends PrimaryDataBody[JArray]

  object ResourceDoc{
    private val operationIdToResourceDoc: ConcurrentHashMap[String, ResourceDoc] = new ConcurrentHashMap[String, ResourceDoc]

    def getResourceDocs(operationIds: List[String]): List[ResourceDoc] = {
      logger.trace(s"ResourceDoc operationIdToResourceDoc.size is ${operationIdToResourceDoc.size()}")
      val dynamicDocs = DynamicEntityHelper.doc ++ DynamicEndpointHelper.doc ++ DynamicEndpoints.dynamicResourceDocs
      operationIds.collect {
        case operationId if operationIdToResourceDoc.containsKey(operationId) =>
          operationIdToResourceDoc.get(operationId)
        case operationId if dynamicDocs.exists(_.operationId == operationId) =>
          dynamicDocs.find(_.operationId == operationId).orNull
      }
    }

    /**
     * check whether url part is path variable
     * @param urlFragment
     * @return e.g: the url is /abc/ABC_ID/hello, ABC_ID is path variable
     */
    def isPathVariable(urlFragment: String) = urlFragment == urlFragment.toUpperCase()

    def findPathVariableNames(url: String) = StringUtils.split(url, '/')
      .filter(isPathVariable(_))
  }
  
  // Used to document the API calls
  case class ResourceDoc(
                          implementedInApiVersion: ScannedApiVersion, // TODO: Use ApiVersion enumeration instead of string
                          partialFunctionName: String, // The string name of the partial function that implements this resource. Could use it to link to the source code that implements the call
                          requestVerb: String, // GET, POST etc. TODO: Constrain to GET, POST etc.
                          requestUrl: String, // The URL. THIS GETS MODIFIED TO include the implemented in prefix e.g. /obp/vX.X). Starts with / No trailing slash.
                          summary: String, // A summary of the call (originally taken from code comment) SHOULD be under 120 chars to be inline with Swagger
                          var description: String, // Longer description (originally taken from github wiki)
                          // Any rather than scala.Product: 2.12's List was a Product and 2.13's is
                          // not, and a list is a legitimate body here - getAllFields has always had
                          // a branch for one. The bound did do something, which is why widening it
                          // is not free: getAllFields reads these values as products, and the bound
                          // rejected a non-Product body at compile time across every ResourceDoc.
                          // Nothing replaces that check. Making getAllFields throw on a body it
                          // cannot describe was tried and reverted - it recurses into scalars, so
                          // the throw fired on legitimate input and took out five suites. A body of
                          // the wrong type now yields an empty field table, silently, and the place
                          // to catch it is a check here rather than in the field walker.
                          exampleRequestBody: Any, // An example of the request body, any type of: case class, List, JObject, EmptyBody or sub type of PrimaryDataBody, PrimaryDataBody is for primary type
                          successResponseBody: Any, // A successful response body, any type of: case class, List, JObject, EmptyBody or sub type of PrimaryDataBody, PrimaryDataBody is for primary type
                          var errorResponseBodies: List[String], // Possible error responses
                          tags: List[ResourceDocTag],
                          var roles: Option[List[ApiRole]] = None,
                          // IMPORTANT: Roles declared here are AUTOMATICALLY CHECKED at runtime!
                          // When roles specified, framework automatically: 1) Validates user authentication,
                          // 2) Checks user has at least one of specified roles, 3) Performs checks in wrappedWithAuthCheck()
                          // No manual hasEntitlement() call needed in endpoint body - handled automatically!
                          // To disable: call .disableAutoValidateRoles() on ResourceDoc
                          isFeatured: Boolean = false,
                          specialInstructions: Option[String] = None,
                          var specifiedUrl: Option[String] = None, // A derived value: Contains the called version (added at run time). See the resource doc for resource doc!
                          createdByBankId: Option[String] = None, //we need to filter the resource Doc by BankId
                          http4sPartialFunction: Http4sEndpoint = None, // http4s endpoint handler
                          // Native http4s handler for runtime-compiled dynamic endpoints (Piece C). Defaulted to None so
                          // no existing construction site changes. Set by DynamicResourceDocsEndpointGroup / practise group
                          // run by code.api.dynamic.endpoint.Http4sDynamicEndpoint.
                          dynamicHttp4sFunction: Option[Http4sEndpointIO] = None
                        ) {
    // this code block will be merged to constructor.
    {
      val authenticationIsRequired = userAuthenticationMessage(true)
      val authenticationIsOptional = userAuthenticationMessage(false)

      val rolesIsEmpty = roles.map(_.isEmpty).getOrElse(true)
      // if required roles not empty, add UserHasMissingRoles to errorResponseBodies
      if (rolesIsEmpty) {
        errorResponseBodies ?-= UserHasMissingRoles
      } else {
        errorResponseBodies ?+= AuthenticatedUserIsRequired
        errorResponseBodies ?+= UserHasMissingRoles
      }
      // if authentication is required, add AuthenticatedUserIsRequired to errorResponseBodies
      if (description.contains(authenticationIsRequired)) {
        errorResponseBodies ?+= AuthenticatedUserIsRequired
      } else if (description.contains(authenticationIsOptional) && rolesIsEmpty) {
        errorResponseBodies ?-= AuthenticatedUserIsRequired
      } else if (errorResponseBodies.contains(AuthenticatedUserIsRequired)) {
        description +=
          s"""
             |
             |$authenticationIsRequired
             |"""
      } else if (!errorResponseBodies.contains(AuthenticatedUserIsRequired)) {
        description +=
          s"""
             |
             |$authenticationIsOptional
             |"""
      }
      // A user is optional but the application must be identified: say so (see requiresApplicationButNotUser)
      val applicationIsRequired = applicationAccessMessage(true)
      if (errorResponseBodies.contains(ApplicationNotIdentified) && !errorResponseBodies.contains(AuthenticatedUserIsRequired)
          && !description.contains(applicationIsRequired)) {
        description +=
          s"""
             |
             |$applicationIsRequired
             |"""
      }
    }

    val operationId = buildOperationId(implementedInApiVersion, partialFunctionName)
    
    // all static ResourceDocs add to ResourceDoc.operationIdToResourceDoc
    if(!this.tags.contains(ApiTag.apiTagDynamic)) {
      ResourceDoc.operationIdToResourceDoc.put(operationId, this)
    }

    private var _isEndpointAuthCheck = false

    def isNotEndpointAuthCheck = !_isEndpointAuthCheck
    var connectorMethods: List[String] = Nil

    // add connector method to endpoint info
    addEndpointInfos(connectorMethods, partialFunctionName, implementedInApiVersion)

    private val rolesForCheck = roles match {
      case Some(list) => list
      case _ => Nil
    }
    // un-wrapper roles
    roles = roles.map(_.flatMap({
      case RoleCombination(rs) => rs
      case r => r :: Nil
    }))

    /**
     * 0 is notset
     * 1 is enabled manually
     * -1 is disabled manually
     */
    private var _isAutoValidate = 0

    /**
     * enable auto validate instead of default manner
     */
    def enableAutoValidate(): ResourceDoc = {
      _isAutoValidate = 1
      this
    }

    /**
     * whether set auto validate manually
     */
    def isValidateEnabled = _isAutoValidate == 1

    /**
     * disable auto validate instead of default manner
     */
    def disableAutoValidate(): ResourceDoc = {
      _isAutoValidate = -1
      this
    }

    /**
     * whether disable auto validate manually
     */
    def isValidateDisabled = _isAutoValidate == -1


    private var _autoValidateRoles = true

    /**
     * disable roles auto validation, that means you want do validation by yourself.
     */
    def disableAutoValidateRoles(): ResourceDoc = {
      _autoValidateRoles = false
      this
    }

    /**
     * Whether the declared roles are enforced automatically (Lift wrappedWithAuthCheck /
     * http4s ResourceDocMiddleware). False when the endpoint declared
     * disableAutoValidateRoles() because enforcement is conditional and done in the
     * handler — the roles stay in the doc for the catalog / API Explorer / entitlement
     * requests.
     */
    def isAutoValidateRoles: Boolean = _autoValidateRoles

    private var _allowsSystemSpace = false

    /**
     * Let the system space's bank id, DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID (SYS), stand in for BANK_ID.
     *
     * The middleware looks every BANK_ID up as a real bank and answers 404 when there is none, and no
     * bank is called SYS. A Dynamic Entity lives in a space, which is either a bank or the system space,
     * so its endpoints need SYS to get through; every other endpoint needs a real bank and must keep
     * the 404. This is the opt-in that tells them apart. With it, a request naming SYS reaches the
     * handler with no bank resolved, and the declared Roles are checked at SYS.
     */
    def allowSystemSpace(): ResourceDoc = {
      _allowsSystemSpace = true
      this
    }

    def allowsSystemSpace: Boolean = _allowsSystemSpace
    private var _autoValidateAuthenticate = true
    def disableAutoValidateAuthenticate(): ResourceDoc = {
      _autoValidateAuthenticate = false
      this
    }

    private val requestUrlPartPath: Array[String] = StringUtils.split(requestUrl, '/')

    private val AuthCheckIsRequired = errorResponseBodies.contains($AuthenticatedUserIsRequired)

    /** The error list says who may call. "User not logged in" or Roles: a user is required.
     *  "The application cannot be identified" without those: an identified application is required, and a user is
     *  optional, as for a payment provider creating a consent. Neither: anyone may call. */
    def requiresApplicationButNotUser: Boolean =
      errorResponseBodies.contains(ApplicationNotIdentified) &&
        !errorResponseBodies.contains($AuthenticatedUserIsRequired) && roles.forall(_.isEmpty)
    private val isNeedCheckRoles = _autoValidateRoles && rolesForCheck.nonEmpty
    private val isNeedCheckBank = errorResponseBodies.contains($BankNotFound) && requestUrlPartPath.contains("BANK_ID")
    private val isNeedCheckAccount = errorResponseBodies.contains($BankAccountNotFound) &&
      requestUrlPartPath.contains("BANK_ID") && requestUrlPartPath.contains("ACCOUNT_ID")
    private val isNeedCheckView = errorResponseBodies.contains($UserNoPermissionAccessView) &&
      requestUrlPartPath.contains("BANK_ID") && requestUrlPartPath.contains("ACCOUNT_ID") && requestUrlPartPath.contains("VIEW_ID")

    private val isNeedCheckCounterparty = errorResponseBodies.contains($CounterpartyNotFoundByCounterpartyId) && requestUrlPartPath.contains("COUNTERPARTY_ID")
    
    private val reversedRequestUrl = requestUrlPartPath.reverse
    def getPathParams(url: List[String]): Map[String, String] =
      reversedRequestUrl.zip(url.reverse).collect {
        case pair @(k, _) if isPathVariable(k) => pair
      }.toMap

    /**
     * Whether the given request path segments (after the version prefix) match this doc's
     * requestUrl template — the public, framework-neutral form of the `isUrlMatchesResourceDocUrl`
     * closure inside [[wrappedWithAuthCheck]]. Used by the native runtime-compiled dynamic-endpoint
     * dispatcher (code.api.dynamic.endpoint.Http4sDynamicEndpoint) to locate the matching doc.
     */
    def matchesPartPath(partPath: List[String]): Boolean = {
      val urlInDoc = requestUrlPartPath.toList
      if (partPath == urlInDoc) true
      else {
        val pathVariableNames = findPathVariableNames(this.requestUrl)
        (partPath.size == urlInDoc.size) &&
          urlInDoc.zip(partPath).forall { case (k, v) => k == v || pathVariableNames.contains(k) }
      }
    }

    /**
     * Native (http4s) analogue of [[wrappedWithAuthCheck]]'s auth/validation chain, for the
     * runtime-compiled dynamic-endpoint dispatch. Runs the SAME ordered checks — authentication,
     * obp-id format, bank, roles, account, view, counterparty — with the same predicates and *Fun
     * helpers, returning the enriched CallContext (user set) for a native handler instead of
     * wrapping a Lift OBPEndpoint. No S.init / Box[JsonResponse]; the compiled native body
     * looks up bank/account/view itself, so the entities validated here serve only 404/403 gating,
     * exactly as the Lift checks did. Auth/role/lookup failures fail the Future (the dispatcher
     * converts them to a response via ErrorResponseConverter).
     */
    def authCheckIO(partPath: List[String], requestJsonBody: Box[JValue], cc: CallContext): Future[Option[CallContext]] = {
      import com.openbankproject.commons.ExecutionContext.Implicits.global
      val pathParams = getPathParams(partPath)
      val allObpKeyValuePairs =
        if (cc.verb == "POST" && requestJsonBody.isDefined) getAllObpIdKeyValuePairs(requestJsonBody.getOrElse(JString(""))) else Nil
      val bankId = pathParams.get("BANK_ID").map(BankId(_))
      val accountId = pathParams.get("ACCOUNT_ID").map(AccountId(_))
      val viewId = pathParams.get("VIEW_ID").map(ViewId(_))
      val counterpartyId = pathParams.get("COUNTERPARTY_ID").map(CounterpartyId(_))

      def checkAuth(cc: CallContext): Future[(Box[User], Option[CallContext])] =
        if (requiresApplicationButNotUser) applicationAccessFun(cc)
        else if (AuthCheckIsRequired) authenticatedAccessFun(cc)
        else anonymousAccessFun(cc)
      def checkObpIds(pairs: List[(String, String)], callContext: Option[CallContext]): Future[Option[CallContext]] = Future {
        val invalid = pairs.filter(p => !checkObpId(p._2).equals(SILENCE_IS_GOLDEN))
        if (invalid.nonEmpty) throw new RuntimeException(s"$InvalidJsonFormat Here are all invalid values: $invalid") else callContext
      }
      def checkBank(bankId: Option[BankId], callContext: Option[CallContext]): Future[(Bank, Option[CallContext])] =
        if (isNeedCheckBank && bankId.isDefined) checkBankFun(bankId.get)(callContext) else Future.successful(null.asInstanceOf[Bank] -> callContext)
      def checkRoles(bankId: Option[BankId], user: Box[User], callContext: Option[CallContext]): Future[Box[Unit]] =
        if (isNeedCheckRoles) {
          val bankIdStr = bankId.map(_.value).getOrElse("")
          val userIdStr = user.map(_.userId).openOr("")
          val consumerId = APIUtil.getConsumerPrimaryKey(callContext)
          val errorMessage = if (rolesForCheck.filter(_.requiresBankId).isEmpty) UserHasMissingRoles + rolesForCheck.mkString(" or ")
                             else UserHasMissingRoles + rolesForCheck.mkString(" or ") + s" for BankId($bankIdStr)."
          Helper.booleanToFuture(errorMessage, cc = callContext) { APIUtil.handleAccessControlRegardingEntitlementsAndScopes(bankIdStr, userIdStr, consumerId, rolesForCheck) }
        } else Future.successful(Full(()))
      def checkAccount(bankId: Option[BankId], accountId: Option[AccountId], callContext: Option[CallContext]): Future[(BankAccount, Option[CallContext])] =
        if (isNeedCheckAccount && bankId.isDefined && accountId.isDefined) checkAccountFun(bankId.get)(accountId.get, callContext) else Future.successful(null.asInstanceOf[BankAccount] -> callContext)
      def checkView(viewId: Option[ViewId], bankId: Option[BankId], accountId: Option[AccountId], boxUser: Box[User], callContext: Option[CallContext]): Future[View] =
        if (isNeedCheckView && bankId.isDefined && accountId.isDefined && viewId.isDefined) checkViewFun(viewId.get)(BankIdAccountId(bankId.get, accountId.get), boxUser, callContext) else Future.successful(null.asInstanceOf[View])
      def checkCounterparty(counterpartyId: Option[CounterpartyId], callContext: Option[CallContext]): OBPReturnType[CounterpartyTrait] =
        if (isNeedCheckCounterparty && counterpartyId.isDefined) checkCounterpartyFun(counterpartyId.get)(callContext) else Future.successful(null.asInstanceOf[CounterpartyTrait] -> callContext)

      for {
        (boxUser, callContext) <- checkAuth(cc)
        _ <- checkObpIds(allObpKeyValuePairs, callContext)
        (bank, callContext) <- checkBank(bankId, callContext)
        _ <- checkRoles(bankId, boxUser, callContext)
        (account, callContext) <- checkAccount(bankId, accountId, callContext)
        view <- checkView(viewId, bankId, accountId, boxUser, callContext)
        counterparty <- checkCounterparty(counterpartyId, callContext)
      } yield {
        if (boxUser.isDefined) callContext.map(_.copy(user = boxUser)) else callContext
      }
    }

  }

  def buildOperationId(apiVersion: ScannedApiVersion, partialFunctionName: String) =
    s"${apiVersion.fullyQualifiedVersion}-$partialFunctionName".trim

  //This is correct: OBPv3.0.0-getCoreAccountById
  //This is OBPv4_0_0-dynamicEntity_deleteFooBar33
  def getObpFormatOperationId(operationId: String) = {
    val operationElements = operationId.split("-")
    if(operationElements.length>1){
      s"${operationElements(0).replaceAll("_",".")}-${operationElements(1)}"
    }else operationId
  }

  /**
   * The Glossary as served by GET /api/glossary: the static Glossary Items compiled into
   * Glossary.scala, unioned with the Dynamic Glossary Items held in the database. A Dynamic Item
   * replaces a static one of the same title.
   */
  def getGlossaryItems : List[GlossaryItem] = {
    Glossary.allGlossaryItems.sortBy(_.title)
  }

  case class MessageDoc(
                         process: String,
                         messageFormat: String,
                         description: String,
                         outboundTopic: Option[String] = None,
                         inboundTopic: Option[String] = None,
                         exampleOutboundMessage: scala.Product,
                         exampleInboundMessage: scala.Product,
                         outboundAvroSchema: Option[JValue] = None,
                         inboundAvroSchema: Option[JValue] = None,
                         adapterImplementation : Option[AdapterImplementation] = None
                       )

  case class AdapterImplementation(
                                    group: String,
                                    suggestedOrder : Integer
                                  )

  // Define relations between API end points. Used to create _links in the JSON and maybe later for API Explorer browsing
  case class ApiRelation(rel: String)

  // Populated from Resource Doc and ApiRelation
  case class InternalApiLink(rel: String, requestUrl: String)

  // Used to pass context of current API call to the function that generates links for related Api calls.
  case class DataContext(
                          user : Box[User],
                          bankId :  Option[BankId],
                          accountId: Option[AccountId],
                          viewId: Option[ViewId],
                          counterpartyId: Option[CounterpartyId],
                          transactionId: Option[TransactionId]
                        )

  case class CallerContext(caller: String)

  case class CodeContext(
                          resourceDocsArrayBuffer : ArrayBuffer[ResourceDoc],
                          relationsArrayBuffer : ArrayBuffer[ApiRelation]
                        )



  case class ApiLink(
                      rel: String,
                      href: String
                    )

  case class LinksJSON(
                        _links: List[ApiLink]
                      )

  case class ResultAndLinksJSON(
                                 result : JValue,
                                 _links: List[ApiLink]
                               )


  def createResultAndLinksJSON(result : JValue, links : List[ApiLink] ) : ResultAndLinksJSON = {
    new ResultAndLinksJSON(
      result,
      links
    )
  }





  /*
  Returns a string showed to the developer
   */
  def urlParametersDocument(containsSortDirection:Boolean, containsDate:Boolean) = {

    val commonParameters =
      s"""
         |
         |Possible custom url parameters for pagination:
         |
         |* limit=NUMBER ==> default value: ${Constant.Pagination.limit}
         |* offset=NUMBER ==> default value: 0
         |
         |eg1:?limit=100&offset=0
         |
         |**URL encoding:** query parameter values containing `&`, `=`, `+`, `#`, `%`, or spaces must be URL-encoded (e.g. `+` → `%2B`, space → `%20`). Most other characters (including `@` in emails) are safe unencoded, but encoding is always permitted.
         |""". stripMargin

    val sortDirectionParameters = if (containsSortDirection) {
      s"""
         |
         |* sort_direction=ASC/DESC ==> default value: DESC.
         |
         |eg2:?limit=100&offset=0&sort_direction=ASC
         |
         |""". stripMargin
    }else{
      ""
    }

    val dateParameter = if(containsDate){
      s"""
         |
         |* from_date=DATE => example value: $epochTimeString. NOTE! The default value is one year ago ($epochTimeString).
         |* to_date=DATE => example value: $DefaultToDateString. NOTE! The default value is now ($DefaultToDateString).
         |
         |Date format parameter: $DateWithMs($DateWithMsExampleString) ==> time zone is UTC.
         |
         |eg3:?sort_direction=ASC&limit=100&offset=0&from_date=$DateWithMsExampleString&to_date=$DateWithMsExampleString
         |
         |""".stripMargin
    } else {""}


    s"$commonParameters" +
      s"$sortDirectionParameters"+
      s"$dateParameter"

  }

  def userAuthenticationMessage(userAuthRequired: Boolean) : String =
    userAuthRequired match {
      case true => "User Authentication is Required. The User must be logged in. The Application must also be authenticated."
      case false => "User Authentication is Optional. The User need not be logged in."
    }

  def applicationAccessMessage(applicationAccessRequired: Boolean) : String =
    applicationAccessRequired match {
      case true => "Application Access is Required. The Application must be authenticated."
      case false => "Application Access is Optional."
    }



  def fullBaseUrl(callContext: Option[CallContext]) : String = {
    // callContext.map(_.url).getOrElse("") --> eg: /obp/v2.0.0/banks/gh.29.uk/accounts/202309071568
    val urlFromRequestArray = callContext.map(_.url).getOrElse("").split("/") //eg: Array("", obp, v2.0.0, banks, gh.29.uk, accounts, 202309071568)
    
    val apiPathZeroFromRequest = if( urlFromRequestArray.length>1) urlFromRequestArray.apply(1) else urlFromRequestArray.head
    
    if (apiPathZeroFromRequest != ApiPathZero) throw new Exception("Configured ApiPathZero is not the same as the actual.")

    val path = s"$HostName/$ApiPathZero"
    path
  }


  // Modify URL replacing placeholders for Ids
  def contextModifiedUrl(url: String, context: DataContext, callContext: Option[CallContext]) = {

    // Potentially replace BANK_ID
    val url2: String = context.bankId match {
      case Some(x) => url.replaceAll("BANK_ID", x.value)
      case _ => url
    }

    val url3: String = context.accountId match {
      // Take care *not* to change OTHER_ACCOUNT_ID HERE
      case Some(x) => url2.replaceAll("/ACCOUNT_ID", s"/${x.value}").replaceAll("COUNTERPARTY_ID", x.value)
      case _ => url2
    }

    val url4: String = context.viewId match {
      case Some(x) => url3.replaceAll("VIEW_ID", {x.value})
      case _ => url3
    }

    val url5: String = context.counterpartyId match {
      // Change OTHER_ACCOUNT_ID or COUNTERPARTY_ID
      case Some(x) => url4.replaceAll("OTHER_ACCOUNT_ID", x.value).replaceAll("COUNTERPARTY_ID", x.value)
      case _ => url4
    }

    val url6: String = context.transactionId match {
      case Some(x) => url5.replaceAll("TRANSACTION_ID", x.value)
      case _ => url5
    }

    // Add host, port, prefix, version.

    // not correct because call could be in other version
    val fullUrl = s"${fullBaseUrl(callContext)}$url6"

    fullUrl
  }


  def getApiLinkTemplates(callerContext: CallerContext,
                          codeContext: CodeContext
                         ) : List[InternalApiLink] = Nil



  // This is not currently including "templated" attribute
  def halLinkFragment (link: ApiLink) : String = {
    "\"" + link.rel +"\": { \"href\": \"" +link.href + "\" }"
  }


  // Since HAL links can't be represented via a case class, (they have dynamic attributes rather than a list) we need to generate them here.
  def buildHalLinks(links: List[ApiLink]): JValue = {

    val halLinksString = links match {
      case head :: tail => tail.foldLeft("{"){(r: String, c: ApiLink) => ( r + " " + halLinkFragment(c) + " ,"  ) } + halLinkFragment(head) + "}"
      case Nil => "{}"
    }
    parse(halLinksString)
  }


  // Returns API links (a list of them) that have placeholders (e.g. BANK_ID) replaced by values (e.g. ulster-bank)
  def getApiLinks(callerContext: CallerContext, codeContext: CodeContext, dataContext: DataContext, callContext: Option[CallContext]) : List[ApiLink]  = {
    val templates = getApiLinkTemplates(callerContext, codeContext)
    // Replace place holders in the urls like BANK_ID with the current value e.g. 'ulster-bank' and return as ApiLinks for external consumption
    val links = templates.map(i => ApiLink(i.rel,
      contextModifiedUrl(i.requestUrl, dataContext, callContext))
    )
    links
  }


  // Returns links formatted at objects.
  def getHalLinks(callerContext: CallerContext, codeContext: CodeContext, dataContext: DataContext, callContext: Option[CallContext]) : JValue  = {
    val links = getApiLinks(callerContext, codeContext, dataContext, callContext: Option[CallContext])
    getHalLinksFromApiLinks(links)
  }



  def getHalLinksFromApiLinks(links: List[ApiLink]) : JValue = {
    val halLinksJson = buildHalLinks(links)
    halLinksJson
  }

  def isSuperAdmin(user_id: String) : Boolean = {
    val user_ids = APIUtil.getPropsValue("super_admin_user_ids") match {
      case Full(v) =>
        v.split(",").map(_.trim).toList
      case _ =>
        List()
    }
    user_ids.filter(_ == user_id).length > 0
  }

  def isOidcOperator(user_id: String): Boolean = {
    val user_ids = APIUtil.getPropsValue("oidc_operator_user_ids") match {
      case Full(v) =>
        v.split(",").map(_.trim).toList
      case _ =>
        List()
    }
    user_ids.filter(_ == user_id).length > 0
  }

  // Virtual roles granted by super_admin_user_ids prop. The entitlement request Roles let a super admin see
  // and accept requests (accepting deletes the request) on a fresh instance, where nobody holds them yet;
  // they add no power, since a super admin can grant themselves any Role.
  val superAdminVirtualRoles: List[String] = List("CanCreateEntitlementAtOneBank", "CanCreateEntitlementAtAnyBank", "CanGetAnyUser",
    "CanGetEntitlementRequestsAtAnyBank", "CanDeleteEntitlementRequestsAtAnyBank")
  // Virtual roles granted by oidc_operator_user_ids prop
  val oidcOperatorVirtualRoles: List[String] = List("CanGetAnyUser", "CanVerifyUserCredentials", "CanVerifyOidcClient", "CanGetOidcClient", "CanGetOidcConsent", "CanGetConsumers", "CanCreateConsumer")

  def hasScope(bankId: String, consumerId: String, role: ApiRole): Boolean = {
    !Scope.scope.vend.getScope(bankId, consumerId, role.toString).isEmpty
  }
  /** True when the application is acting as itself, so its Consumer's Scopes count instead of a person's
   *  Entitlements. Its Consumer must be a Platform App, and the call must come with no user or as the application's
   *  own user. consumerId is the Consumer's primary key, as from getConsumerPrimaryKey. */
  def isApplicationActingAsItself(userId: String, consumerId: String): Boolean =
    (for {
      primaryKey <- tryo(consumerId.toLong)
      consumer <- Consumers.consumers.vend.getConsumerByPrimaryId(primaryKey)
      if isPlatformApp(consumer)
    } yield userId.isEmpty || Users.users.vend.getUserByUserId(userId).exists(isApplicationsOwnUser(_, consumer))).openOr(false)

  /** Only a Platform App may use its Consumer's Scopes by itself. Marking grants no Scopes: an administrator
   *  grants them, after the application has declared what it needs. See the Glossary item "Platform Apps". */
  def isPlatformApp(consumer: code.model.Consumer): Boolean =
    code.platformapp.PlatformApps.platformAppProvider.vend.getPlatformApp(consumer.consumerId).isDefined

  /** The application's own user: the one its client-credentials token resolves to, at OBP-OIDC
   *  (provider obp-oidc#client) or at Keycloak (provider keycloak#client), named after its client id. */
  def isApplicationsOwnUser(user: User, consumer: code.model.Consumer): Boolean =
    Set(code.api.OAuth2Login.OBPOIDC.clientCredentialsProvider, code.api.OAuth2Login.Keycloak.clientCredentialsProvider).contains(user.provider) &&
      Set(Option(consumer.key), Option(consumer.azp)).flatten.filter(_.nonEmpty).contains(user.idGivenByProvider)

  def getConsumerPrimaryKey(callContext: Option[CallContext]): String = {
    callContext match {
      case Some(cc) =>
        cc.consumer.map(_.id.toString).getOrElse("")
      case _ =>
        ""
    }
  }
  def checkScope(bankId: String, consumerId: String, role: ApiRole): Boolean = {
    requireScopes(role) match {
      case false => true // if the props require_scopes == false, we do not need to check the Scope stuff..
      case true => !Scope.scope.vend.getScope(bankId, consumerId, role.toString).isEmpty
    }
  }

  @deprecated("Use handleAccessControlRegardingEntitlementsAndScopes instead. It checks virtual roles (super_admin, oidc_operator), Scopes, and just-in-time entitlements in addition to Entitlements.", "OBP v6.0.0")
  /**
   * A consent user (the per-consent principal a Consent-JWT authenticates as) never gets
   * just-in-time entitlements. Its roles come from the consent alone: a consent may carry
   * CanCreateEntitlementAtOneBank so the agent can grant bank roles to humans, and
   * addEntitlement redirects any grant aimed at a consent user to its granting human. Without
   * this guard the JIT path would call addEntitlement, see the redirected row as a success,
   * and let the consent user through with a role the consent never named.
   */
  def isConsentUser(userId: String): Boolean =
    Users.users.vend.getUserByUserId(userId).exists(_.isConsentUser)

  /**
   * This says whether an Entitlement or a Scope may be written at `bankId`.
   *
   * Three values are allowed: the empty bank id, where a system Role is held; SYS, the system space
   * of Dynamic Entities, whose Roles are granted there although no Bank has that id; and the id of a
   * Bank that exists, matched exactly, case included. A row at any other bank id would be one that no
   * check ever reads. Every endpoint that grants a Role or a Scope, or records a request for one, asks
   * this, so that SYS is accepted in all of them and not only in the versions written after it.
   */
  def isBankIdWhereRolesCanBeHeld(bankId: String, callContext: Option[CallContext]): Boolean =
    bankId.isEmpty || bankId == DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID || BankX(BankId(bankId), callContext).map(_._1).exists(_.bankId.value == bankId)

  def hasEntitlement(bankId: String, userId: String, apiRole: ApiRole): Boolean = apiRole match {
    case RoleCombination(roles) => roles.forall(hasEntitlement(bankId, userId, _))
    // a bank Role only counts when it is held at a real bank id
    case role if role.requiresBankId && bankId.isEmpty => false
    case role =>
      Entitlement.entitlement.vend.getEntitlement(if (role.requiresBankId) bankId else "", userId, role.toString).isDefined
  }

  case class EntitlementAndScopeStatus(
                                        hasBoth: Boolean,
                                        reason: Option[String] = None, //for Later
                                        errorMessage: String,
                                      )

  def requireScopes(role: ApiRole) = {
    ApiPropsWithAlias.requireScopesForAllRoles match {
      case false =>
        getPropsValue("require_scopes_for_listed_roles").toList.map(_.split(",")).flatten.exists(_ == role.toString())
      case true =>
        true
    }
  }

  @deprecated("Use handleAccessControlRegardingEntitlementsAndScopes instead. It checks virtual roles (super_admin, oidc_operator), Scopes, and just-in-time entitlements in addition to Entitlements.", "OBP v6.0.0")
  def hasEntitlementAndScope(bankId: String, userId: String, consumerId: String, role: ApiRole): Box[EntitlementAndScopeStatus]= {
    for{
      hasEntitlement <- tryo{ !Entitlement.entitlement.vend.getEntitlement(bankId, userId, role.toString).isEmpty} ?~! s"$UnknownError"
      hasScope <- requireScopes(role) match {
        case false => Full(true) // if the props require_scopes == false, we need not check the Scope stuff..
        case true => tryo{ !Scope.scope.vend.getScope(bankId, consumerId, role.toString).isEmpty} ?~! s"$UnknownError "
      }

      hasBoth = hasEntitlement && hasScope
      differentErrorMessages = if (!hasScope && !hasEntitlement ) "User and Customer both are "  else if (!hasEntitlement) "User is "  else if (!hasScope) "Customer is " else ""
      errorMessage = s"${UserHasMissingRoles.replace("User is ",differentErrorMessages)}$role"

      _ <- Helper.booleanToBox(hasBoth, errorMessage)

    } yield{
      EntitlementAndScopeStatus(hasBoth=hasBoth, errorMessage = errorMessage)
    }
  }

  // Function checks does a user specified by a parameter userId has at least one role provided by a parameter roles at a bank specified by a parameter bankId
  // i.e. does user has assigned at least one role from the list
  // when roles is empty, that means no access control, treat as pass auth check
  @deprecated("Use handleAccessControlRegardingEntitlementsAndScopes instead. It checks virtual roles (super_admin, oidc_operator), Scopes, and just-in-time entitlements in addition to Entitlements.", "OBP v6.0.0")
  def hasAtLeastOneEntitlement(bankId: String, userId: String, roles: List[ApiRole]): Boolean =
    roles.isEmpty || roles.exists(role => holdsVirtualRole(userId, role) || hasEntitlement(bankId, userId, role))

  /** True when the User holds `role` virtually, through super_admin_user_ids or oidc_operator_user_ids. The
   *  inline checks (hasAtLeastOneEntitlement, hasAllEntitlements) honour these as the middleware's check does,
   *  so an endpoint that checks its Roles again in its handler doesn't refuse what its ResourceDoc allowed. */
  def holdsVirtualRole(userId: String, role: ApiRole): Boolean = {
    val virtualRoles = if (isSuperAdmin(userId)) superAdminVirtualRoles
                       else if (isOidcOperator(userId)) oidcOperatorVirtualRoles
                       else List.empty
    virtualRoles.contains(role.toString)
  }
  
  /**
   * Grant a caller the Roles they are missing, at the moment they first need them.
   *
   * This is the "just in time" entitlement described in the Glossary and switched on with the
   * create_just_in_time_entitlements prop. The idea is that a caller who could have granted
   * themselves a Role by hand, because they hold one of the granting Roles, should not have to make
   * that second call: OBP writes the Entitlement for them and lets the request through. The row is
   * an ordinary Entitlement, marked with created_by_process = "create_just_in_time_entitlements" so
   * that an operator reading the table later can tell it apart from a hand granted one.
   *
   * Two callers are never granted anything this way. A consent user is refused because a Role held
   * by a per-consent identity would be stranded there rather than belonging to the human. And the
   * system space is refused because reaching it is meant to be a deliberate act: a Dynamic Entity
   * at the bank id DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID is the instance wide space, and granting
   * anything in it requires the system space granting Role rather than the ordinary per bank one.
   * Without this second exclusion, holding the per bank granting Role at that one bank id would be
   * enough to collect system space Roles silently, one endpoint call at a time.
   *
   * Returns true only when every missing Role was granted, which is what lets the caller through.
   */
  /**
   * The two Roles that hand out Roles are never granted automatically. Granting one of them to a
   * caller who is already using this automation would let a caller widen their own granting reach
   * without anybody deciding to let them, which is the one thing the manual process is there for.
   * The Glossary Item Entitlement and sample.props.template both state this exclusion.
   */
  private val rolesNeverGrantedJustInTime: Set[String] =
    Set(ApiRole.canCreateEntitlementAtOneBank.toString, ApiRole.canCreateEntitlementAtAnyBank.toString)

  /**
   * Grant a caller the Roles they are missing, at the moment they first need them.
   *
   * This is the "just in time" entitlement described in the Glossary and switched on with the
   * create_just_in_time_entitlements prop. The idea is that a caller who could have granted
   * themselves a Role by hand, because they hold one of the granting Roles, should not have to make
   * that second call: OBP writes the Entitlement for them and lets the request through. The row is
   * an ordinary Entitlement, marked with created_by_process = "create_just_in_time_entitlements" so
   * that an operator reading the table later can tell it apart from a hand granted one.
   *
   * "Could have granted it by hand" is meant literally, and is what the checks below reproduce.
   * Add Entitlement writes a Role at the scope the Role itself declares: a Role with
   * requiresBankId = false lives at the system scope and is refused if a bank id is supplied, and a
   * Role with requiresBankId = true is refused without one. The granting Role needed differs the
   * same way, because only a holder of CanCreateEntitlementAtAnyBank can write at the system scope.
   * So a caller who may grant Entitlements at one bank gets bank Roles at that bank and nothing
   * else, and in particular gets no system scoped Role, however the endpoint they called was
   * addressed. Whether the caller may then proceed is decided by reading the Entitlements back at
   * the scope the check uses, never by the write having succeeded: a row written at the wrong scope
   * is a row no check will ever read, so treating the write as the answer would let a caller past a
   * Role they do not hold and cannot obtain.
   *
   * Two callers are never granted anything this way. A consent user is refused because a Role held
   * by a per-consent identity would be stranded there rather than belonging to the human. And the
   * system space is refused because reaching it is meant to be a deliberate act: a Dynamic Entity
   * at the bank id DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID is the instance wide space, and granting
   * anything in it requires the system space granting Role rather than the ordinary per bank one.
   * Without this second exclusion, holding the per bank granting Role at that one bank id would be
   * enough to collect system space Roles silently, one endpoint call at a time.
   */
  private def grantJustInTimeEntitlements(bankId: String, userId: String, roles: List[ApiRole]): Boolean = {
    if (!getPropsAsBoolValue("create_just_in_time_entitlements", false) ||
      isConsentUser(userId) ||
      bankId == DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID) {
      false
    } else {
      val mayGrantAtThisBank = hasEntitlement(bankId, userId, ApiRole.canCreateEntitlementAtOneBank)
      val mayGrantAtEveryBankAndAtTheSystemScope = hasEntitlement("", userId, ApiRole.canCreateEntitlementAtAnyBank)

      roles.foreach { role =>
        val scopeAddEntitlementWouldUse = if (role.requiresBankId) bankId else ""
        val couldHaveBeenGrantedByHand = role match {
          // A combination is a way of writing "all of these at once" for a check; it is not a Role
          // anybody can hold, so there is no row to write for it.
          case _: RoleCombination => false
          case _ if rolesNeverGrantedJustInTime.contains(role.toString) => false
          case _ if role.requiresBankId => bankId.nonEmpty && (mayGrantAtThisBank || mayGrantAtEveryBankAndAtTheSystemScope)
          case _ => mayGrantAtEveryBankAndAtTheSystemScope
        }
        if (couldHaveBeenGrantedByHand && !hasEntitlement(bankId, userId, role)) {
          val addedEntitlement = Entitlement.entitlement.vend.addEntitlement(
            scopeAddEntitlementWouldUse,
            userId,
            role.toString,
            "create_just_in_time_entitlements",
            grantedByUserId = Some(userId)
          )
          logger.info(s"Just in Time Entitlements: $addedEntitlement")
        }
      }

      roles.exists(hasEntitlement(bankId, userId, _))
    }
  }

  /**
   * Whether the caller holds at least one of the Roles. An empty list means no Role is needed.
   *
   * Who is acting decides where the Role comes from:
   * - Virtual Roles from config (super_admin_user_ids, oidc_operator_user_ids) always count.
   * - An application acting as itself (see isApplicationActingAsItself) needs the Role as a Scope on its Consumer.
   * - Anyone else is a person, who needs the Role as an Entitlement (just-in-time Entitlements count). If
   *   require_scopes_for_all_roles is set, or require_scopes_for_listed_roles lists the Role, the Consumer they
   *   call through must also hold it as a Scope.
   */
  def handleAccessControlRegardingEntitlementsAndScopes(bankId: String, userId: String, consumerId: String, roles: List[ApiRole]): Boolean = {
    if (roles.isEmpty) {
      true
    } else {
      val virtualRoles = if (isSuperAdmin(userId)) superAdminVirtualRoles
                         else if (isOidcOperator(userId)) oidcOperatorVirtualRoles
                         else List.empty
      def consumerHasTheScopes: Boolean =
        roles.exists(role => hasScope(if (role.requiresBankId) bankId else "", consumerId, role))
      def userHasTheRoles: Boolean =
        roles.exists(hasEntitlement(bankId, userId, _)) || grantJustInTimeEntitlements(bankId, userId, roles)
      def scopesAreRequiredForPeople: Boolean = {
        val listed = getPropsValue("require_scopes_for_listed_roles", "").split(",").map(_.trim).filter(_.nonEmpty).toSet
        ApiPropsWithAlias.requireScopesForAllRoles || roles.exists(role => listed.contains(role.toString))
      }
      if (roles.exists(role => virtualRoles.contains(role.toString))) true
      else if (isApplicationActingAsItself(userId, consumerId)) consumerHasTheScopes
      else if (scopesAreRequiredForPeople) userHasTheRoles && consumerHasTheScopes
      else userHasTheRoles
    }
  }

  // Function checks does a user specified by a parameter userId has all roles provided by a parameter roles at a bank specified by a parameter bankId
  // i.e. does user has assigned all roles from the list
  // when roles is empty, that means no access control, treat as pass auth check
  // TODO Should we accept Option[BankId] for bankId  instead of String ?
  @deprecated("Use handleAccessControlRegardingEntitlementsAndScopes instead. It checks virtual roles (super_admin, oidc_operator), Scopes, and just-in-time entitlements in addition to Entitlements.", "OBP v6.0.0")
  def hasAllEntitlements(bankId: String, userId: String, roles: List[ApiRole]): Boolean =
    roles.forall(role => holdsVirtualRole(userId, role) || hasEntitlement(bankId, userId, role))

  def getCustomers(ids: List[String]): List[Customer] = {
    val customers = {
      for {id <- ids
           c = CustomerX.customerProvider.vend.getCustomerByCustomerId(id)
           u <- c
           } yield {
        u
      }
    }
    customers
  }

  def getAutocompleteValue: String = {
    APIUtil.getPropsValue("autocomplete_at_login_form_enabled", "false") match {
      case "true"  => "on"
      case "false" => "off"
      case _       => "off"
    }
  }

  // check is there a "$" in the input value.
  // eg: MODULE$ is not the useful input.
  // eg2: allFieldsAndValues is just for SwaggerJSONsV220.allFieldsAndValues,it is not useful.
  def notExstingBaseClass(input: String): Boolean = {
    !input.contains("$") && !input.equalsIgnoreCase("allFieldsAndValues")
  }


  def writeMetricEndpointTiming[R](blockOfCode: => R)(nameOfFunction: String = "")(implicit nameOfConnector: String): R = {
    val t0 = System.currentTimeMillis()
    // call-by-name
    val result = blockOfCode
    val t1 = System.currentTimeMillis()

    if (getPropsAsBoolValue("write_connector_metrics", false)){
      val correlationId = getCorrelationId()
      Future {
        ConnectorMetricsProvider.metrics.vend.saveConnectorMetric(nameOfConnector, nameOfFunction, correlationId, now, t1 - t0)
      }
    }
    result
  }

  def writeMetricEndpointTiming[R](responseBody: Any, callContext: Option[CallContextLight])(blockOfCode: => R): R = {
    val result = blockOfCode
    // call-by-name
    val endTime = Helpers.now
    callContext match {
      case Some(cc) =>
        val time = endTime.getTime() - cc.startTime.get.getTime()
        logger.info("Endpoint (" + cc.verb + ") " + cc.url + " returned " + cc.httpCode.getOrElse("xyz") + ", took " + time + " Milliseconds")
      case _ =>
      // There are no enough information for logging
    }
    callContext.foreach(cc => WriteMetricUtil.recordConsumerLastCall(cc.consumerId, cc.startTime))
    WriteMetricUtil.writeEndpointMetric(responseBody, callContext.map(_.copy(endTime = Some(endTime))))
    result
  }

  /**
   * @return - the HTTP session ID
   */
  def getCorrelationId(): String = ""
  /**
   * @return - the trusted client IP address.
   *
   * By default returns the immediate TCP peer (proxy IP if behind a proxy, real client if direct).
   * When `trust.proxy.enabled = true`, consults `trust.proxy.header` (default "X-Real-IP").
   * See [[RemoteIpUtil]] for configuration details and proxy-trust caveats.
   */
  def getRemoteIpAddress(): String = "Unknown"

  /**
   * @return - the fully qualified name of the client host or last seen proxy
   */
  def getRemoteHost(): String = "Unknown"
  /**
   * @return - the source port of the client or last seen proxy.
   */
  def getRemotePort(): Int = 0
  /**
   * @return - the server port
   */
  def getServerPort(): Int = 0
  /**
   * @return - the host name of the server
   */
  def getServerName(): String = "Unknown"

  /**
   * Defines Gateway Custom Response Header.
   */
  val gatewayResponseHeaderName = "GatewayLogin"
  /**
   * Set value of Gateway Custom Response Header.
   */
  /**
   * @return - Gateway Custom Response Header.
   */
  def getGatewayResponseHeader(): List[(String, String)] = Nil
  def getGatewayLoginJwt(): Option[String] = {
    getGatewayResponseHeader() match {
      case x :: Nil =>
        Some(x._2)
      case _ =>
        None
    }
  }
  /**
   * Defines DAuth Custom Response Header.
   */
  val DAuthHeaderKey = "DAuth"
  /**
   * Turn a string of format "FooBar" into snake case "foo_bar"
   *
   * Note: snakify is not reversible, ie. in general the following will _not_ be true:
   *
   * s == camelify(snakify(s))
   *
   * @return the underscored JValue
   */
  def snakify(json: JValue): JValue = json mapField {
    //IBAN is a speical value in bank, should not be convert to iban
    case JField("IBAN", x) => JField("IBAN", x)
    case JField(name, x) => JField(StringHelpers.snakify(name), x)
  }


  /**
   * Turns a string of format "foo_bar" into camel case "FooBar"
   *
   * Functional code courtesy of Jamie Webb (j@jmawebb.cjb.net) 2006/11/28
   * @param json the JValue to CamelCase
   *
   * @return the CamelCased JValue
   */
  def camelify(json: JValue): JValue = json mapField {
    case JField(name, x) => JField(StringHelpers.camelify(name), x)
  }

  /**
   * Turn a string of format "foo_bar" into camel case with the first letter in lower case: "fooBar"
   * This function is especially used to camelCase method names.
   *
   * @param json the JValue to CamelCase
   *
   * @return the CamelCased JValue
   */
  def camelifyMethod(json: JValue): JValue = json mapField {
    case JField(name, x) => JField(StringHelpers.camelifyMethod(name), x)
  }

  /**
   * Turn a string which is in OBP format into ISO20022 formatting
   *
   * @param json the JValue
   *
   * @return the JValue
   */
  def useISO20022Spelling(json: JValue): JValue = json transformField {
    case JField("currency", x) => JField("ccy", x)
  }

  /**
   * Turn a string which is in ISO20022 format into OBP formatting
   *
   * @param json the JValue
   *
   * @return the JValue
   */
  def useOBPSpelling(json: JValue): JValue = json transformField {
    case JField("ccy", x) => JField("currency", x)
  }

  def getDisabledVersions() : List[String] = {
    val disabledVersions = APIUtil.getPropsValue("api_disabled_versions").getOrElse("").replace("[", "").replace("]", "").split(",").toList.filter(_.nonEmpty)
    if (disabledVersions.nonEmpty) {
      logger.info(s"Disabled API versions: ${disabledVersions.mkString(", ")}")
    }
    disabledVersions
  }

  def getDisabledEndpointOperationIds() : List[String] = APIUtil.getPropsValue("api_disabled_endpoints").getOrElse("").replace("[", "").replace("]", "").split(",").toList.filter(_.nonEmpty)

  /**
   * allow_cascade_delete (default false). The v4.0.0 /management/cascading/... endpoints are
   * routed and documented only when this is true. It is read when the API version objects are
   * initialised, so a change takes effect on restart. The Dynamic Entity cascade deletes, which
   * back up to a ZZ_BAK_ entity first, are not affected.
   */
  def cascadeDeleteEnabled: Boolean = getPropsAsBoolValue("allow_cascade_delete", false)


  def getEnabledVersions() : List[String] = APIUtil.getPropsValue("api_enabled_versions").getOrElse("").replace("[", "").replace("]", "").split(",").toList.filter(_.nonEmpty).map(_.trim)

  def getEnabledEndpointOperationIds() : List[String] = APIUtil.getPropsValue("api_enabled_endpoints").getOrElse("").replace("[", "").replace("]", "").split(",").toList.filter(_.nonEmpty).map(_.trim)

  def stringToDate(value: String, dateFormat: String): Date = {
    import java.text.SimpleDateFormat
    val format = new SimpleDateFormat(dateFormat)
    format.setLenient(false)
    format.parse(value)
  }
  def validatePhoneNumber(number: String): Boolean = {
    number.toList match {
      case x :: _ if x != '+' => false // First char has to be +
      case _ :: xs if xs.size > 15 => false // Number of digits has to be up to 15
      case _ :: xs if xs.size < 5  => false // Minimal number of digits is 5
      case _ :: xs if xs.exists(c => Character.isDigit(c) == false) => false // Ony digits are allowed
      case _ => true

    }
  }

  def isFirst(isFirst: String): Boolean = {
    isFirst.equalsIgnoreCase("true")
  }
  /*
  Determine if a version should be allowed.

    For a VERSION to be allowed it must be:

    1) Absent from Props api_disabled_versions
    2) Present here (api_enabled_versions=[v2_2_0,v3_0_0]) -OR- api_enabled_versions must be empty.

    Note we use "v" and "." in the name to match the ApiVersions enumeration in ApiUtil.scala
   */
  def versionIsAllowed(version: ScannedApiVersion) : Boolean = {
    def checkVersion: Boolean = {
      val disabledVersions: List[String] = getDisabledVersions()
      val enabledVersions: List[String] = getEnabledVersions()
      if (//                                     this is the short version: v4.0.0             this is for fullyQualifiedVersion: OBPv4.0.0
        (disabledVersions.find(disableVersion => (disableVersion == version.apiShortVersion || disableVersion == version.fullyQualifiedVersion )).isEmpty) &&
          // Enabled versions or all
          (enabledVersions.find(enableVersion => (enableVersion ==version.apiShortVersion || enableVersion == version.fullyQualifiedVersion)).isDefined || enabledVersions.isEmpty)
      ) true
      else
        false
    }
    // Portal mode removed - always check version for API-only mode
    checkVersion
  }


  /*
  If a version is allowed, enable its endpoints.
  Note a version such as v3.0.0 may well include routes from other earlier versions.
   */

  def enableVersionIfAllowed(version: ScannedApiVersion) : Boolean = {
    val allowed: Boolean = if (versionIsAllowed(version)
    ) {
      // All endpoint dispatch is served natively by http4s (Http4sApp.baseServices). The Lift
      // `statelessDispatch.append(...)` registrations for v1.2.1–v6.0.0 and the ScannedApis
      // standards were retired in the Lift-Web teardown — every aggregator/standard was already a
      // `routes = Nil` empty shell, so the bridge never served them. This method now only gates and
      // logs version enablement (consumed via `versionIsAllowed` / version discovery).

      logger.info(s"${version.fullyQualifiedVersion} was ENABLED")

      true
    } else {
      logger.info(s"${version.fullyQualifiedVersion} was NOT enabled")
      false
    }
    allowed
  }


  type OBPReturnType[T] = Future[(T, Option[CallContext])]
  /** The pattern match of one http4s endpoint, before `HttpRoutes.of` hides it. */
  type Http4sRoutePF = PartialFunction[org.http4s.Request[IO], IO[org.http4s.Response[IO]]]

  /**
   * What a ResourceDoc runs. A [[Http4sRoute]] exposes its pattern match, so ResourceDocMiddleware
   * can ask it whether it serves a request and take the doc of the route that does. Plain
   * `HttpRoutes[IO]` (a [[LegacyRoutes]]) cannot be asked without running it, so the middleware
   * still finds the doc of such an endpoint by matching the URL against the doc's template.
   * Endpoints are converted to [[Http4sRoute]] one version at a time; the implicit conversion in
   * the companion keeps the unconverted `http4sPartialFunction = Some(routes)` sites compiling.
   */
  sealed trait Http4sHandler {
    def routes: HttpRoutes[IO]
    def route: Option[Http4sRoutePF]
  }

  object Http4sHandler {
    import scala.language.implicitConversions
    implicit def fromHttpRoutes(routes: HttpRoutes[IO]): Http4sHandler = LegacyRoutes(routes)
  }

  final case class LegacyRoutes(routes: HttpRoutes[IO]) extends Http4sHandler {
    def route: Option[Http4sRoutePF] = None
  }

  /** An endpoint whose pattern match is available: `Http4sRoute { case req @ GET -> ... => ... }`. */
  final class Http4sRoute(val pf: Http4sRoutePF) extends Http4sHandler {
    lazy val routes: HttpRoutes[IO] = HttpRoutes.of[IO](pf)
    def route: Option[Http4sRoutePF] = Some(pf)
    def run(req: org.http4s.Request[IO]): cats.data.OptionT[IO, org.http4s.Response[IO]] = routes.run(req)
  }

  object Http4sRoute {
    def apply(pf: Http4sRoutePF): Http4sRoute = new Http4sRoute(pf)

    /** Try the handlers in the order given; the first that serves a request answers it. */
    def chain(handlers: Seq[Http4sHandler]): HttpRoutes[IO] =
      handlers.map(_.routes).foldLeft(HttpRoutes.empty[IO]) { (acc, next) =>
        HttpRoutes[IO](req => acc.run(req).orElse(next.run(req)))
      }
  }

  type Http4sEndpoint = Option[Http4sHandler]
  // Native http4s endpoint type for runtime-compiled dynamic endpoints (Piece C).
  // The dynamic-code template compiles to this, and Http4sDynamicEndpoint runs it directly.
  type Http4sEndpointIO = PartialFunction[org.http4s.Request[IO], CallContext => IO[org.http4s.Response[IO]]]


  def extractToCaseClass[T](in: String)(implicit ev: Manifest[T]): Box[T] = {
    try {
      val parseJValue: JValue = parse(in)
      val t: T = parseJValue.extract[T]
      Full(t)
    } catch {
      case m: ParseException =>
        logger.error("String --> JValue parse error"+in,m)
        Failure("String --> JValue parse error"+in+m.getMessage)
      case m: MappingException =>
        logger.error("JValue --> CaseClass extract error"+in,m)
        Failure("JValue --> CaseClass extract error"+in+m.getMessage)
      case m: Throwable =>
        logger.error("extractToCaseClass unknown error"+in,m)
        Failure("extractToCaseClass unknown error"+in+m.getMessage)
    }
  }

  def extractAPIFailureNewStyle(msg: String): Option[APIFailureNewStyle] = {
    try {
      parse(msg).extractOpt[APIFailureNewStyle] match {
        case Some(af) =>
          Some(af)
        case _ =>
          None
      }
    } catch {
      case _: Exception =>
        None
    }
  }

  /**
   * TODO: Update this Doc string:
   * This function is planed to be used at an endpoint in order to get a User based on Authorization Header data
   * It has to do the same thing as function OBPRestHelper.failIfBadAuthorizationHeader does
   * The only difference is that this function use Akka's Future in non-blocking way i.e. without using Await.result
   * @return A Tuple of an User wrapped into a Future and optional session context data
   */
  def getUserAndSessionContextFuture(cc: CallContext): OBPReturnType[Box[User]] = {
    val spelling = getSpellingParam()

    // In the http4s path, cc.* fields are always populated by Http4sSupport.
    val body: Box[String] = cc.httpBody match {
      case Some(b) => Full(b)
      case None => Empty
    }

    val implementedInVersion = if (cc.implementedInVersion.nonEmpty)
      cc.implementedInVersion
    else
      ""

    val verb = if (cc.verb.nonEmpty)
      cc.verb
    else
      "GET"
      
    val url = if (cc.url.nonEmpty) 
      cc.url 
    else 
      URLDecoder.decode(ObpS.uriAndQueryString.getOrElse(""),"UTF-8")
      
    val correlationId = if (cc.correlationId.nonEmpty) 
      cc.correlationId 
    else 
      getCorrelationId()
      
    val reqHeaders = cc.requestHeaders
      
    val remoteIpAddress = if (cc.ipAddress.nonEmpty) 
      cc.ipAddress 
    else 
      getRemoteIpAddress()
    
    val xRequestId: Option[String] =
      RequestHeadersUtil.find(reqHeaders, RequestHeader.`X-Request-ID`)
        .map(_.values.mkString(","))
    logger.debug(s"Request Headers for verb: $verb, URL: $url")
    logger.debug(reqHeaders.map(h => h.name + ": " + h.values.mkString(",")).mkString)

    val authHeaders = AuthorisationUtil.getAuthorisationHeaders(reqHeaders)
    val authHeadersWithEmptyValues = RequestHeadersUtil.checkEmptyRequestHeaderValues(reqHeaders)
    val authHeadersWithEmptyNames = RequestHeadersUtil.checkEmptyRequestHeaderNames(reqHeaders)

    // CONSUMER VALIDATION LOGIC
    // OBP-API supports two methods for identifying/validating API consumers (applications):
    // 1. CONSUMER_CERTIFICATE - Uses mTLS certificates or certificate headers (more secure, PSD2 compliant)
    // 2. CONSUMER_KEY_VALUE - Uses traditional API keys in request headers (simpler for dev/test)
    // 3. CLIENT_CREDENTIALS_TOKEN - Only the Consumer's own client-credentials token (no secret on each request)
    
    // Step 1: Always attempt to identify consumer via certificate/mTLS
    // This looks for TPP-Signature-Certificate or PSD2-CERT headers, or mTLS client certificates
    val consumerByCertificate = Consent.getCurrentConsumerViaTppSignatureCertOrMtls(callContext = cc)
    logger.debug(s"getUserAndSessionContextFuture says consumerByCertificate is: $consumerByCertificate")
    
    // Step 2: Check which validation method is configured for consent requests
    // Default is CONSUMER_CERTIFICATE (certificate-based validation)
    // Alternative is CONSUMER_KEY_VALUE (consumer key-based validation)
    val method = APIUtil.getPropsValue(nameOfProperty = "consumer_validation_method_for_consent", defaultValue = "CONSUMER_CERTIFICATE")
    
    // Step 3: Conditionally attempt to identify consumer via consumer key (only if method allows it)
    val consumerByConsumerKey = getConsumerKey(reqHeaders) match {
      case Some(consumerKey) if method == "CONSUMER_KEY_VALUE" =>
        // Consumer key found AND system is configured to use consumer key validation
        // Look up the consumer by their API key
        Consumers.consumers.vend.getConsumerByConsumerKey(consumerKey)
        
      case Some(_) =>
        // Consumer key found BUT system is configured for certificate validation
        // Ignore the consumer key and return Empty (will rely on certificate validation instead)
        // This prevents MatchError when consumer key is present but method != "CONSUMER_KEY_VALUE"
        // Normal for an app that sends its Consumer-Key on every call, so not a warning
        logger.debug(s"Consumer key provided in request but consumer_validation_method_for_consent is $method, so the key does not identify the Consumer of a consent. Ignoring it.")
        Empty
        
      case None =>
        // No consumer key found in request headers
        // This is normal for certificate-based validation or anonymous requests
        Empty
    }
    //logger.debug(s"getUserAndSessionContextFuture says consumerByConsumerKey is: $consumerByConsumerKey")

    // The consent in the Consent-Id or Consent-JWT header, checked for the Consumer already in ccWithConsumer.
    def applyObpOrUkConsentRules(ccWithConsumer: CallContext): Future[(Box[User], Option[CallContext])] = {
      val consentValue = APIUtil.getConsentJWT(reqHeaders)
      Consent.getConsentByHeaderValue(consentValue.getOrElse("")) match {
        // A UK consent normally travels as a consent_id claim inside an OAuth2 access token. It may
        // also be presented on its own here -- the same shape Berlin Group and OBP-native clients use.
        // applyUKRules applies every gate checkUKConsent does.
        case Some(consent) if consent.apiStandard == Consent.ConsentStandardUK =>
          Consent.applyUKRules(consent, consentValue.getOrElse(""), ccWithConsumer)
        case Some(consent) => // JWT value obtained via "Consent-Id" request header
          Consent.applyRules(Some(consent.jsonWebToken), ccWithConsumer)
        case _ =>
          JwtUtil.checkIfStringIsJWTValue(consentValue.getOrElse("")).isDefined match {
            case true => // It's JWT obtained via "Consent-JWT" request header
              Consent.applyRules(APIUtil.getConsentJWT(reqHeaders), ccWithConsumer)
            case false => // Unrecognised consent value
              Future { (Failure(ErrorMessages.ConsentHeaderValueInvalid), None) }
          }
      }
    }

    // A consent presented without a TPP token of a known identity provider: the Consumer comes from the
    // certificate or the Consumer-Key header, as configured.
    // Where consumer_validation_method_for_consent is CLIENT_CREDENTIALS_TOKEN, a consent with no client-credentials
    // token of its Consumer is refused before it is looked up, so the answer is the same whether the consent exists or not.
    val consentNeedsClientCredentialsToken = method == "CLIENT_CREDENTIALS_TOKEN"
    def refuseConsentWithoutClientCredentialsToken: Future[(Box[User], Option[CallContext])] =
      Future((fullBoxOrException(Empty ~> APIFailureNewStyle(ErrorMessages.ConsentNeedsClientCredentialsToken, 401, Some(cc.toLight))), Some(cc)))

    def berlinGroupConsentWithoutToken = if (consentNeedsClientCredentialsToken) refuseConsentWithoutClientCredentialsToken else {
      // Choose consumer based on validation method configuration
      val consumerForConsent = if (method == "CONSUMER_KEY_VALUE" && consumerByConsumerKey.isDefined) {
        consumerByConsumerKey
      } else {
        consumerByCertificate
      }
      Consent.applyBerlinGroupRules(APIUtil.`getConsent-ID`(reqHeaders), cc.copy(consumer = consumerForConsent))
    }
    // Note: At this point we are getting the Consumer from the Consumer in the Consent.
    // This may later be cross checked via the value in consumer_validation_method_for_consent.
    // Get the source of truth for Consumer (e.g. CONSUMER_CERTIFICATE) as early as possible.
    def obpOrUkConsentWithoutToken =
      if (consentNeedsClientCredentialsToken) refuseConsentWithoutClientCredentialsToken
      else applyObpOrUkConsentRules(cc.copy(consumer = consumerByCertificate.orElse(consumerByConsumerKey)))
    // A token that proves no TPP: one of an identity provider this instance does not know, one sent while
    // OAuth2 is off, or one issued to a person. It is ignored, and the consent is read as without a token.
    def tokenProvesNoTpp(message: String): Boolean =
      message == ErrorMessages.Oauth2IsNotRecognized || message == ErrorMessages.Oauth2IsNotAllowed ||
        message == ErrorMessages.ConsentReadTokenIsNotAClients

    val res =
      if (authHeadersWithEmptyValues.nonEmpty) { // Check Authorization Headers Empty Values
        val message = ErrorMessages.EmptyRequestHeaders + s"Header names: ${authHeadersWithEmptyValues.mkString(", ")}"
        Future { (fullBoxOrException(Empty ~> APIFailureNewStyle(message, 400, Some(cc.toLight))), Some(cc)) }
      } else if (authHeadersWithEmptyNames.nonEmpty) { // Check Authorization Headers Empty Names
        val message = ErrorMessages.EmptyRequestHeaders + s"Header values: ${authHeadersWithEmptyNames.mkString(", ")}"
        Future { (fullBoxOrException(Empty ~> APIFailureNewStyle(message, 400, Some(cc.toLight))), Some(cc)) }
      } else if (authHeaders.size > 1) { // Check Authorization Headers ambiguity
        Future { (Failure(ErrorMessages.AuthorizationHeaderAmbiguity + s"${authHeaders}"), Some(cc)) }
      } else if (BerlinGroupCheck.hasUnwantedConsentIdHeaderForBGEndpoint(url, reqHeaders)) {
        val message = ErrorMessages.InvalidConsentIdUsage
        Future { (fullBoxOrException(Empty ~> APIFailureNewStyle(message, 400, Some(cc.toLight))), Some(cc)) }
      } else if (url.contains(ConstantsBG.berlinGroupVersion1.urlPrefix) && APIUtil.`hasConsent-ID`(reqHeaders) &&
        hasAnOAuth2Header(cc.authReqHeaderField)) { // Berlin Group's Consent, read by a TPP that proves itself with its own token
        // The TPP is the Consumer of its client-credentials token, found by the token's azp and iss, never one
        // named in a header. The token's own user takes no part: under a consent, the consent says who the PSU
        // is. A token issued to a person names no TPP, so it is ignored like one of an unknown issuer.
        OAuth2Login.consumerOfClientCredentialsToken(cc) match {
          case Full(consumer) =>
            Consent.applyBerlinGroupRules(APIUtil.`getConsent-ID`(reqHeaders),
              cc.copy(consumer = Full(consumer), consumerAuthenticatedByToken = true))
          // Not a client token of an identity provider this instance knows, or OAuth2 is off here: it
          // proves nothing about the TPP, and the consent is read as it is without a token.
          case Failure(msg, _, _) if tokenProvesNoTpp(msg) => berlinGroupConsentWithoutToken
          case failure: Failure => Future((fullBoxOrException(failure ~> APIFailureNewStyle(failure.msg, 401, Some(cc.toLight))), Some(cc)))
          case _ => Future((fullBoxOrException(Empty ~> APIFailureNewStyle(ErrorMessages.Oauth2IJwtCannotBeVerified, 401, Some(cc.toLight))), Some(cc)))
        }
      } else if (url.contains(ConstantsBG.berlinGroupVersion1.urlPrefix) && APIUtil.`hasConsent-ID`(reqHeaders)) { // Berlin Group's Consent
        berlinGroupConsentWithoutToken
      } else if (APIUtil.hasConsentJWT(reqHeaders) && hasAnOAuth2Header(cc.authReqHeaderField)) { // Open Bank Project's or UK Open Banking's Consent, read by a TPP that proves itself with its own token
        // As for Berlin Group above: the TPP is the Consumer of its client-credentials token, found by the
        // token's azp and iss, so a client whose Consumer key is not its client id can still present its
        // consent. The consent says who the PSU is; a token issued to a person is ignored.
        OAuth2Login.consumerOfClientCredentialsToken(cc) match {
          case Full(consumer) =>
            applyObpOrUkConsentRules(cc.copy(consumer = Full(consumer), consumerAuthenticatedByToken = true))
          // As for Berlin Group above.
          case Failure(msg, _, _) if tokenProvesNoTpp(msg) => obpOrUkConsentWithoutToken
          case failure: Failure => Future((fullBoxOrException(failure ~> APIFailureNewStyle(failure.msg, 401, Some(cc.toLight))), Some(cc)))
          case _ => Future((fullBoxOrException(Empty ~> APIFailureNewStyle(ErrorMessages.Oauth2IJwtCannotBeVerified, 401, Some(cc.toLight))), Some(cc)))
        }
      } else if (APIUtil.hasConsentJWT(reqHeaders)) { // Open Bank Project's or UK Open Banking's Consent
        obpOrUkConsentWithoutToken
      } else if (hasAnOAuth2Header(cc.authReqHeaderField)) { // OAuth 2
        for {
          (user, callContext) <- OAuth2Login.getUserFuture(cc.copy(consumer = consumerByCertificate))
        } yield {
          (user, callContext)
        }
      } // Direct Login i.e DirectLogin: token=eyJhbGciOiJIUzI1NiJ9.eyIiOiIifQ.Y0jk1EQGB4XgdqmYZUHT6potmH3mKj5mEaA9qrIXXWQ
      else if (getPropsAsBoolValue("allow_direct_login", true) && has2021DirectLoginHeader(cc.requestHeaders) && !url.contains("/my/logins/direct")) {
        DirectLogin.getUserFromDirectLoginHeaderFuture(cc)
      } // Direct Login Deprecated i.e Authorization: DirectLogin token=eyJhbGciOiJIUzI1NiJ9.eyIiOiIifQ.Y0jk1EQGB4XgdqmYZUHT6potmH3mKj5mEaA9qrIXXWQ
      else if (getPropsAsBoolValue("allow_direct_login", true) && hasDirectLoginHeader(cc.authReqHeaderField) && !url.contains("/my/logins/direct")) {
        DirectLogin.getUserFromDirectLoginHeaderFuture(cc)
      }
      // Endpoint /my/logins/direct is onboarding endpoint for Direct Login Flow authentication
      // You POST your credentials (username, password, and consumer key) to the DirectLogin endpoint and receive a token in return.
      else if (getPropsAsBoolValue("allow_direct_login", true) &&
        (has2021DirectLoginHeader(cc.requestHeaders) || hasDirectLoginHeader(cc.authReqHeaderField)) &&
        url.contains("/my/logins/direct")) {
        Future{(Empty, Some(cc))}
      } // Gateway Login
      else if (getPropsAsBoolValue("allow_gateway_login", false) && hasGatewayHeader(cc.authReqHeaderField)) {
        APIUtil.getPropsValue("gateway.host") match {
          case Full(h) if h.split(",").toList.exists(_.equalsIgnoreCase(remoteIpAddress) == true) => // Only addresses from white list can use this feature
            val (httpCode, message, parameters) = GatewayLogin.validator(cc.authReqHeaderField)
            httpCode match {
              case 200 =>
                val payload = GatewayLogin.parseJwt(parameters)
                payload match {
                  case Full(payload) =>
                    GatewayLogin.getOrCreateResourceUserFuture(payload: String, Some(cc)) map {
                      case Full((u, cbsToken, callContext)) => // Authentication is successful
                        val consumer = GatewayLogin.getOrCreateConsumer(payload, u)
                        val jwt = GatewayLogin.createJwt(payload, cbsToken)
                        val callContextUpdated = ApiSession.updateCallContext(GatewayLoginResponseHeader(Some(jwt)), callContext)
                        (Full(u), callContextUpdated.map(_.copy(consumer=consumer, user = Full(u))))
                      case Failure(msg, t, c) =>
                        (Failure(msg, t, c), None)
                      case _ =>
                        (Failure(payload), None)
                    }
                  case Failure(msg, t, c) =>
                    Future { (Failure(msg, t, c), None) }
                  case _ =>
                    Future { (Failure(ErrorMessages.GatewayLoginUnknownError), None) }
                }
              case _ =>
                Future { (Failure(message), None) }
            }
          case Full(h) if h.split(",").toList.exists(_.equalsIgnoreCase(remoteIpAddress) == false) => // All other addresses will be rejected
            Future { (Failure(ErrorMessages.GatewayLoginWhiteListAddresses), None) }
          case Empty =>
            Future { (Failure(ErrorMessages.GatewayLoginHostPropertyMissing), None) } // There is no gateway.host in props file
          case Failure(msg, t, c) =>
            Future { (Failure(msg, t, c), None) }
          case _ =>
            Future { (Failure(ErrorMessages.GatewayLoginUnknownError), None) }
        }
      }  // DAuth Login
      else if (getPropsAsBoolValue("allow_dauth", false) && hasDAuthHeader(cc.requestHeaders)) {
        logger.info("allow_dauth-getRemoteIpAddress: " + remoteIpAddress )
        APIUtil.getPropsValue("dauth.host") match {
          case Full(h) if h.split(",").toList.exists(_.equalsIgnoreCase(remoteIpAddress) == true) => // Only addresses from white list can use this feature
            val dauthToken = DAuth.getDAuthToken(cc.requestHeaders)
            dauthToken match {
              case Some(token :: _) =>
                val payload = DAuth.parseJwt(token)
                payload match {
                  case Full(payload) =>
                    DAuth.getOrCreateResourceUserFuture(payload: String, Some(cc)) map {
                      case Full((u,callContext)) => // Authentication is successful
                        val consumer = DAuth.getConsumerByConsumerKey(payload)//TODO, need to verify the key later.
                        val jwt = DAuth.createJwt(payload)
                        val callContextUpdated = ApiSession.updateCallContext(DAuthResponseHeader(Some(jwt)), callContext)
                        (Full(u), callContextUpdated.map(_.copy(consumer=consumer, user = Full(u))))
                      case Failure(msg, t, c) =>
                        (Failure(msg, t, c), None)
                      case _ =>
                        (Failure(payload), None)
                    }
                  case Failure(msg, t, c) =>
                    Future { (Failure(msg, t, c), None) }
                  case _ =>
                    Future { (Failure(ErrorMessages.DAuthUnknownError), None) }
                }
              case _ =>
                Future { (Failure(InvalidDAuthHeaderToken), None) }
            }
          case Full(h) if h.split(",").toList.exists(_.equalsIgnoreCase(remoteIpAddress) == false) => // All other addresses will be rejected
            Future { (Failure(ErrorMessages.DAuthWhiteListAddresses), None) }
          case Empty =>
            Future { (Failure(ErrorMessages.DAuthHostPropertyMissing), None) } // There is no dauth.host in props file
          case Failure(msg, t, c) =>
            Future { (Failure(msg, t, c), None) }
          case _ =>
            Future { (Failure(ErrorMessages.DAuthUnknownError), None) }
        }
      }  // SIWE (Sign-In With Ethereum). Token minted at POST /my/logins/siwe; carried as `SIWE: token=...`.
      else if (getPropsAsBoolValue("allow_siwe", false) && code.api.SIWE.hasSiweHeader(cc.requestHeaders) && !url.contains("/my/logins/siwe")) {
        code.api.SIWE.getUserFromSiweHeaderFuture(cc)
      }
      else if(Option(cc).flatMap(_.user).isDefined) {
        Future{(cc.user, Some(cc))}
      } else {
        if(hasAuthorizationHeader(reqHeaders)) {
          // We want to throw error in case of wrong or unsupported header. For instance:
          // - Authorization: mF_9.B5f-4.1JqM
          // - Authorization: Basic mF_9.B5f-4.1JqM
          Future { (Failure(ErrorMessages.InvalidAuthorizationHeader), Some(cc)) }
        } else {
          Future { (Empty, Some(cc.copy(consumer = consumerByCertificate))) }
        }
      }

    // COMMON POST AUTHENTICATION CODE GOES BELOW

    // Check is it Consumer disabled
    val consumerIsDisabled: Future[(Box[User], Option[CallContext])] = AfterApiAuth.checkConsumerIsDisabled(res)
    // Check the Consumer allows this way of calling (its grant types, when it sets them)
    val consumerGrantTypes: Future[(Box[User], Option[CallContext])] = AfterApiAuth.checkConsumerGrantTypes(consumerIsDisabled)
    // Check is it a user deleted or locked
    val userIsLockedOrDeleted: Future[(Box[User], Option[CallContext])] = AfterApiAuth.checkUserIsDeletedOrLocked(consumerGrantTypes)
    // Check Rate Limiting
    val resultWithRateLimiting: Future[(Box[User], Option[CallContext])] = AfterApiAuth.checkRateLimiting(userIsLockedOrDeleted)
    // User init actions
    val resultWithUserInitActions: Future[(Box[User], Option[CallContext])] = AfterApiAuth.outerLoginUserInitAction(resultWithRateLimiting)

    // Update Call Context
    resultWithUserInitActions map {
      x => (x._1, ApiSession.updateCallContext(Spelling(spelling), x._2))
    } map {
      x => (x._1, x._2.map(_.copy(implementedInVersion = implementedInVersion)))
    } map {
      x => (x._1, x._2.map(_.copy(verb = verb)))
    } map {
      x => (x._1, x._2.map(_.copy(url = url)))
    } map {
      x => (x._1, x._2.map(_.copy(correlationId = xRequestId.getOrElse(correlationId))))
    } map {
      x => (x._1, x._2.map(_.copy(requestHeaders = reqHeaders)))
    } map {
      x => (x._1, x._2.map(_.copy(ipAddress = remoteIpAddress)))
    }  map {
      x => (x._1, x._2.map(_.copy(httpBody = body.toOption)))
    } map { // Inject logged in user into CallContext data
      x => (x._1, x._2.map(_.copy(user = x._1)))
    } map { // A UK Open Banking consent presented as a token claim runs as that consent's shadow user
      x => Consent.applyUKConsentPrincipalFromToken(x._1, x._2)
    }

  }




  /**
   * This Function is used to terminate a Future used in for-comprehension with specific message and code in case that value of Box is not Full.
   * For example:
   *  - Future(Full("Some value")    -> Does NOT terminate
   *  - Future(Empty)                -> Terminates
   *  - Future(Failure/ParamFailure) -> Terminates
 *
   * @param box Boxed Payload
   * @param cc Call Context
   * @param emptyBoxErrorMsg Error message in case of Empty Box
   * @param emptyBoxErrorCode Error code in case of Empty Box
   * @return
   */
  def getFullBoxOrFail[T](box: Box[T], cc: Option[CallContext], emptyBoxErrorMsg: String = "", emptyBoxErrorCode: Int = 400): Box[T] = {
    fullBoxOrException(box ~> APIFailureNewStyle(emptyBoxErrorMsg, emptyBoxErrorCode, cc.map(_.toLight)))
  }

  def unboxFullOrFail[T](box: Box[T], cc: Option[CallContext], emptyBoxErrorMsg: String = "", emptyBoxErrorCode: Int = 400): T = {
    unboxFull {
      fullBoxOrException(box ~> APIFailureNewStyle(emptyBoxErrorMsg, emptyBoxErrorCode, cc.map(_.toLight)))
    }
  }

  def connectorEmptyResponse[T](box: Box[T], cc: Option[CallContext]): T = {
    unboxFullOrFail(box, cc, s"$InvalidConnectorResponse ${nameOf(connectorEmptyResponse _)}" , 400)
  }

  def unboxFuture[T](box: Box[Future[T]]): Future[Box[T]] = box match {
    case Full(v) => v.map(Box !! _)
    case other => Future(other.asInstanceOf[Box[T]])
  }

  def unboxOBPReturnType[T](box: Box[OBPReturnType[T]]): Future[Box[T]] = box match {
    case Full(v) => v.map(Box !! _._1)
    case other => Future(other.asInstanceOf[Box[T]])
  }

  def unboxOptionFuture[T](option: Option[Future[T]]): Future[Box[T]] = unboxFuture(Box(option))

  def unboxOptionOBPReturnType[T](option: Option[OBPReturnType[T]]): Future[Box[T]] = unboxOBPReturnType(Box(option))

  /**
   * This function is used to factor out common code at endpoints regarding Authorized access
   * @param emptyUserErrorMsg is a message which will be provided as a response in case that Box[User] = Empty
   */
  def authenticatedAccess(cc: CallContext, emptyUserErrorMsg: String = AuthenticatedUserIsRequired): OBPReturnType[Box[User]] = {
    anonymousAccess(cc) map{
      x => (
        fullBoxOrException(x._1 ~> APIFailureNewStyle(emptyUserErrorMsg, 401, Some(cc.toLight))),
        x._2
      )
    } map {
      x =>
        //TODO due to performance issue, first comment this out,
        // val authUser = AuthUser.findUserByUsernameLocally(x._1.head.name).openOrThrowException("")
        // tryo{AuthUser.grantEntitlementsToUseDynamicEndpointsInSpaces(authUser, x._2)}.openOr(logger.error(s"${x._1} authenticatedAccess.grantEntitlementsToUseDynamicEndpointsInSpaces throw exception! "))

        // make sure, if `refreshUserIfRequired` throw exception, do not break the `authenticatedAccess`,
        // TODO better move `refreshUserIfRequired` to other place.
        // 2022-02-18 from now, we will put this method after user create UserAuthContext successfully.
//        tryo{refreshUserIfRequired(x._1,x._2)}.openOr(logger.error(s"${x._1} authenticatedAccess.refreshUserIfRequired throw exception! "))
        x
    }
  }

  /**
   * The parts of a request that both [[JwsUtil.verifySignedRequest]] and
   * [[BerlinGroupCheck.validate]] take, in the order they take them.
   */
  private def requestPartsOf(result: (Box[User], Option[CallContext])) = {
    val callContext = result._2
    (
      callContext.flatMap(_.httpBody),
      callContext.map(_.verb).getOrElse("None"),
      callContext.map(_.url).getOrElse("None"),
      callContext.map(_.requestHeaders).getOrElse(Nil)
    )
  }

  /**
   * The pre-processing shared by [[anonymousAccess]] and [[applicationAccess]]: resolve the
   * user and session, verify the signed request, run the Berlin Group checks and apply rate
   * limiting. Each caller decides on its own what to make of the outcome.
   * @param cc The call context of an request
   * @param applyRateLimiting false skips the rate-limit step (the call is neither refused nor
   *                          counted). Only [[resolveCallerWithoutRateLimiting]] passes false.
   */
  private def accessPipeline(cc: CallContext, applyRateLimiting: Boolean = true): OBPReturnType[Box[User]] = {
    getUserAndSessionContextFuture(cc) map { result =>
      val (body, verb, url, reqHeaders) = requestPartsOf(result)
      // Verify signed request
      JwsUtil.verifySignedRequest(body, verb, url, reqHeaders, result)
    } flatMap { result =>
      val (body, verb, url, reqHeaders) = requestPartsOf(result)
      // Berlin Group checks
      BerlinGroupCheck.validate(body, verb, url, reqHeaders, result)
    } map {
      result =>
        if (!applyRateLimiting) result
        else {
          val excludeFunctions = getPropsValue("rate_limiting.exclude_endpoints", "root,getOAuth2ServerWellKnown").split(",").toList
          cc.resourceDocument.map(_.partialFunctionName) match {
            case Some(functionName) if excludeFunctions.exists(_ == functionName) => result
            case _ => RateLimitingUtil.underCallLimits(result)
          }
        }
    }
  }

  /**
   * Resolve the caller (user and Consumer) from the request credentials WITHOUT applying rate
   * limiting: the call is neither refused for exceeding a limit nor counted against one.
   *
   * For a service that opens its own write transaction and so cannot leave the authentication to
   * ResourceDocMiddleware (which validates before it opens one): authenticating a consent request
   * writes (the consent's user and Roles), and those writes must be committed before the transaction
   * opens. Not counting the call against a rate limit is deliberate: the handler authenticates again
   * and applies the limit through [[anonymousAccess]] / [[applicationAccess]], so counting here too
   * would charge the call twice.
   *
   * A Failure is returned in the Box, never thrown; the caller decides what to do with it.
   */
  def resolveCallerWithoutRateLimiting(cc: CallContext): OBPReturnType[Box[User]] =
    accessPipeline(cc, applyRateLimiting = false)

  /**
   * This function is used to introduce Rate Limit at an unauthorized endpoint
   * @param cc The call context of an request
   * @return Failure in case we exceeded rate limit
   */
  def anonymousAccess(cc: CallContext): OBPReturnType[Box[User]] = {
    accessPipeline(cc) map {
      it =>
        val callContext = it._2

        val interceptResult: Option[JsonResponse] = callContext.flatMap(_.resourceDocument)
          .filter(v => v.isNotEndpointAuthCheck)                           // endpoint not do auth check automatic
          .filter(v => !v.roles.exists(_.nonEmpty))                        // no roles required, this endpoint only do authentication
          .flatMap(v => afterAuthenticateInterceptResult(callContext, v.operationId)) // request payload validation error message

        interceptResult match {
          case Some(jsonResponse) =>
            throw JsonResponseException(jsonResponse)
          case _ => it
        }
    } map { result =>
      result._1 match {
        case Failure(msg, t, c) =>
          (
            fullBoxOrException(result._1 ~> APIFailureNewStyle(msg, 401, Some(cc.toLight))),
            result._2
          )
        case _ => result
      }
    }
  }

  /**
   * This function is used to guard endpoints(APIs) which require at least Client Authentication.
   * I.e you don't need to be logged in in order to make an request but the endpoint must know which client makes call.
   * Client Authentication => we know which application.
   * User Authentication => we know which user is logged in and via which application.
   * @param cc Call Context of te current call
   * @return Tuple (User, Call Context)
   */
  def applicationAccess(cc: CallContext): Future[(Box[User], Option[CallContext])] =
    accessPipeline(cc) map { result =>
      result._1 match {
        case Full(_) => // The user is known, so the application is too
          result
        case Empty if result._2.flatMap(_.consumer).isDefined => // There is no error and Consumer is defined
          result
        case _ => // No Consumer, or a Failure whose reason we deliberately do not disclose here
          (
            fullBoxOrException(result._1 ~> APIFailureNewStyle(ApplicationNotIdentified, 401, Some(cc.toLight))),
            result._2
          )
      }
    }

  def filterMessage(obj: Failure): String = {
    logger.debug("Failure: " + obj)

    def messageIsNotNull(x: Failure, obj: Failure) = {
      if (x.msg != null) true else { logger.info("Failure: " + obj); false }
    }

    // Remove duplicated content, because in the process of box, the FailBox will be wrapped may multiple times, and message is same.
    getPropsAsBoolValue("display_internal_errors", false) match {
      case true => // Show all error in a chain
        obj.rootExceptionCause match {
          case Full(cause) => obj.messageChain.split(" <- ").distinct.mkString(" <- ") + " <- " + cause
          case _ => obj.messageChain.split(" <- ").distinct.mkString(" <- ")
        }
      case false => // Do not display internal errors
        val obpFailures = obj.failureChain.filter(x => messageIsNotNull(x, obj) && x.msg.startsWith("OBP-"))
        obpFailures match {
          case Nil => ErrorMessages.AnUnspecifiedOrInternalErrorOccurred
          case _ => obpFailures.map(_.msg).distinct.mkString(" <- ")
        }
    }

  }

  /**
   * This Function is used to terminate a Future used in for-comprehension with specific message
   * Please note that boxToFailed(Empty ?~ ("Some failure message")) will be transformed to Failure("Some failure message", Empty, Empty)
   * @param box Some boxed type
   * @return Boxed value or throw some exception
   */
  def fullBoxOrException[T](box: Box[T]) : Box[T]= {
    box match {
      case Full(v) => // Just forwarding
        Full(v)
      case Empty => // Just forwarding
        throw new Exception("Empty Box not allowed")
      case obj1@ParamFailure(m,e,c,af: APIFailureNewStyle) =>
        val obj = (m,e, c) match {
          case ("", Empty, Empty) =>
            Empty ?~! af.translatedErrorMessage
          case _ =>
            Failure (m, e, c) ?~! af.translatedErrorMessage
        }
        val failuresMsg = filterMessage(obj)
        val callContext = af.callContextLight.map(_.copy(httpCode = Some(af.failCode)))
        val apiFailure = af.copy(failMsg = failuresMsg).copy(callContextLight = callContext)
        throw new Exception(com.openbankproject.commons.util.JsonAliases.compactRender(Extraction.decompose(apiFailure)))
      case ParamFailure(_, _, _, failure : APIFailure) =>
        val callContext = CallContextLight()
        val apiFailure = APIFailureNewStyle(failMsg = failure.msg, failCode = failure.responseCode, callContextLight = Some(callContext))
        throw new Exception(com.openbankproject.commons.util.JsonAliases.compactRender(Extraction.decompose(apiFailure)))
      case ParamFailure(msg,_,_,_) =>
        throw new Exception(msg)
      case obj@Failure(_, _, _) =>
        val failuresMsg = filterMessage(obj)
        throw new Exception(failuresMsg)
      case _ =>
        throw new Exception(UnknownError)
    }
  }

  def unboxFullAndWrapIntoFuture[T](box: Box[T]) : Future[T] = {
    Future {
      unboxFull(fullBoxOrException(box))
    }
  }

  // None of unboxFull / unboxFullAndWrapIntoFuture / unboxFullOrFail / connectorEmptyResponse /
  // getFullBoxOrFail ever used their implicit Manifest[T] - unboxFull's body is a plain pattern
  // match, and the others only existed to hand their own Manifest[T] down to unboxFull's implicit
  // scope. That mattered under Scala 2, where Empty (typed Box[Nothing]) makes T resolve to
  // Nothing and the compiler still synthesises a Manifest[Nothing]; Scala 3 refuses to, which
  // surfaces as "No Manifest available for Nothing" at every unboxFullOrFail(Empty, ...) call
  // site. Dropping the unused parameter removes the requirement rather than the type it failed on.
  def unboxFull[T](box: Box[T]) : T = {
    box match {
      case Full(value) =>
        value
      case _ =>
        throw new Exception("Only Full Box is allowed at function unboxFull")
    }
  }

  /**
   * This method is used for cache in connector level.
   * The default cache time unit is second.
   */
  def getSecondsCache(cacheType: String) : Int = {
    if(cacheType =="getOrCreateMetadata")
      APIUtil.getPropsValue(s"MapperCounterparties.cache.ttl.seconds.getOrCreateMetadata", "3600").toInt  // 3600s --> 1h
    else
      APIUtil.getPropsValue(s"connector.cache.ttl.seconds.$cacheType", "0").toInt
  }

  /**
   * Normally, we create the AccountId, BankId automatically in database. Because they are the UUIDString in the table.
   * We also can create the Id manually.
   * eg: CounterpartyId, because we use this Id both for Counterparty and counterpartyMetaData by some input fields.
   */
  def createOBPId(in:String)= {
    import net.liftweb.util.SecurityHelpers._

    import java.security.MessageDigest
    def base64EncodedSha256(in: String) = base64EncodeURLSafe(MessageDigest.getInstance("SHA-256").digest(in.getBytes("UTF-8"))).stripSuffix("=")

    base64EncodedSha256(in)
  }

  /**
   * Lower-case hex SHA-256 of the given string (UTF-8). Used to fingerprint the source of
   * runtime-compiled dynamic code (e.g. a Dynamic Resource Doc's method body) so that a stored
   * record carries an integrity hash: it lets an operator answer "has this code changed since it
   * was created?" without diffing the raw body, and is the value a future code-signing / approval
   * step signs over.
   */
  def sha256Hex(in: String): String = {
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(in.getBytes("UTF-8"))
    digest.map(b => f"$b%02x").mkString
  }

  /**
   * This is the hash stored as `MethodBodyHash` on runtime-compiled code (Dynamic Resource Docs,
   * Dynamic Message Docs, Connector Methods), and therefore the value a maker/checker approval binds
   * to (`ApprovedHash`).
   *
   * It covers the programming language as well as the body. The same text can be stored as Scala,
   * Java or Javascript, and the runtime picks a compiler from the language, so an approval of a body
   * as one language must not carry over when only the language is changed. The language is
   * normalised (trimmed, lower case, blank meaning `scala`, the default every one of these types
   * applies), because the runtime treats `Java` and `java` as the same language.
   *
   * The language version is deliberately not included: it is a property of the deployed runtime, not
   * of the row, and including it would withdraw every approval at each compiler upgrade.
   *
   * Until 2026-10 the hash covered the body only; `MakerChecker.rehashDynamicCodeWithLanguage` moves
   * existing rows to this form once.
   */
  def dynamicCodeHash(programmingLang: String, decodedMethodBody: String): String =
    sha256Hex(normaliseDynamicCodeLanguage(programmingLang) + "\n" + Option(decodedMethodBody).getOrElse(""))

  def normaliseDynamicCodeLanguage(programmingLang: String): String =
    Option(programmingLang).map(_.trim.toLowerCase).filter(_.nonEmpty).getOrElse("scala")

  /**
   *  Create the explicit CounterpartyId, (Used in `Create counterparty for an account` endpoint ).
   *  This is just a UUID, use both in Counterparty.counterpartyId and CounterpartyMetadata.counterpartyId
   */
  def createExplicitCounterpartyId()= generateUUID()

  /**
   * Create the implicit CounterpartyId, we can only get limit data from Adapter. (Used in `getTransactions` endpoint, we create the counterparty implicitly.)
   * Note: The caller should take care of the `counterpartyName`,it depends how you get the data from transaction. and can generate the `counterpartyName`
   * 2018-07-18: We need more fields to identify the implicitCounterpartyId, only counterpartyName is not enough.
   *             If some connectors only return limit data, the caller, need decide what kind of data to map here.
   *
   */
  def createImplicitCounterpartyId(
                                    thisBankId: String,
                                    thisAccountId : String,
                                    counterpartyName: String,
                                    otherAccountRoutingScheme: String,
                                    otherAccountRoutingAddress: String
                                  )= createOBPId(s"$thisBankId$thisAccountId$counterpartyName$otherAccountRoutingScheme$otherAccountRoutingAddress")

  def isDataFromOBPSide (methodName: String, argNameToValue: Array[(String, AnyRef)] = Array.empty): Boolean = {
    val connectorNameInProps = code.api.Constant.CONNECTOR.openOrThrowException(attemptedToOpenAnEmptyBox)
    //if the connector == mapped, then the data is always over obp database
    if(connectorNameInProps == "mapped") {
      true
    } else if(connectorNameInProps == "star") {
      val (_, connectorName) = code.bankconnectors.getConnectorNameAndMethodRouting(methodName, argNameToValue)
      connectorName == "mapped"
    } else {
      false
    }
  }
  // match expression:
  //example: abc${def}hij, abc${de${fgh}ij}kl
  private[this] val interpolateRegex = """(.*?)\Q${\E([^{}]+?)\Q}\E(.*)""".r
  /**
   * This function is implemented in order to support encrypted values in props file.
   * Please note that some value is considered as encrypted if has an encryption mark property in addition to regular props value in props file e.g
   *  db.url=Helpers.base64Encode(SOME_ENCRYPTED_VALUE)
   *  db.url.is_encrypted=true
   *  getDecryptedPropsValue("db.url") = jdbc:postgresql://localhost:5432/han_obp_api_9?user=han_obp_api&password=mypassword
   *  Encrypt/Decrypt workflow:
   *  Encrypt: Array[Byte] -> Helpers.base64Encode(encrypted) -> Props file: String -> Helpers.base64Decode(encryptedValue) -> Decrypt: Array[Byte]
   * @param nameOfProperty Name of property which value should be decrypted
   * @return Decrypted value of a property
   */
  def getPropsValue(nameOfProperty: String): Box[String] = {

    val brandSpecificPropertyName = getBrandSpecificPropertyName(nameOfProperty)

    //Note: this property name prefix is only used for system environment, not for Liftweb props.
    val sysEnvironmentPropertyNamePrefix = Props.get("system_environment_property_name_prefix").openOr("OBP_")
    //All the property will first check from system environment, if not find then from the liftweb props file
    //Replace "." with "_" (environment vars cannot include ".") and convert to upper case
    // Append "OBP_" because all Open Bank Project environment vars are namespaced with OBP
    val sysEnvironmentPropertyName = sysEnvironmentPropertyNamePrefix.concat(brandSpecificPropertyName.replace('.', '_').toUpperCase())
    val sysEnvironmentPropertyValue: Box[String] =  sys.env.get(sysEnvironmentPropertyName)
    val directPropsValue = sysEnvironmentPropertyValue match {
      case Full(_) =>
        logger.debug(s"System environment property value found for $sysEnvironmentPropertyName : $sysEnvironmentPropertyValue")
        sysEnvironmentPropertyValue
      case _ =>
        (Props.get(brandSpecificPropertyName), Props.get(brandSpecificPropertyName + ".is_encrypted"), Props.get(brandSpecificPropertyName + ".is_obfuscated")) match {
          case (Full(base64PropsValue), Full(isEncrypted), Empty) if isEncrypted == "true" =>
            val decryptedValueAsString = RSAUtil.decrypt(base64PropsValue)
            Full(decryptedValueAsString)
          case (Full(property), Full(isEncrypted), Empty) if isEncrypted == "false" =>
            Full(property)
          case (Full(property), Empty, Full(isObfuscated)) if isObfuscated == "true" =>
            Full(deobfuscateJettyPassword(property))
          case (Full(property), Empty, Full(isObfuscated)) if isObfuscated == "false" =>
            Full(property)
          case (Full(property), Empty, Empty) =>
            Full(property)
          case (Empty, Empty, Empty) =>
            Empty
          case _ =>
            logger.error(cannotDecryptValueOfProperty + brandSpecificPropertyName)
            Failure(cannotDecryptValueOfProperty + brandSpecificPropertyName)
        }
    }

    def parsExp(exp: String): String = exp match {
      case interpolateRegex(prefix, key, suffix) =>
        val expressionValue = getPropsValue(key).openOrThrowException(s"Props key '$nameOfProperty' have expression value, but the expression contains not exists key '$key'")
        prefix + expressionValue + suffix
      case _ => exp
    }

    // if value contains expression: abc${def}hij, abc${de${fgh}ij}kl
    // parse def to exists Props value in the first expression. parse fgh to exists Props value, after that parse outer expression def___
    directPropsValue.map { it =>
      val expressionCount = StringUtils.countMatches(it, "${")
      if(expressionCount == 0) {
        it
      } else {
        val parseFuncs: List[String => String] = List.fill(expressionCount)(parsExp)
        val composedFunc: String => String = parseFuncs.reduce(_.andThen(_))
        composedFunc(it)
      }
    }
  }.map(_.trim) // Remove trailing or leading spaces in the end
  def getPropsValue(nameOfProperty: String, defaultValue: String): String = {
    registerDefault(nameOfProperty, defaultValue)
    getPropsValue(nameOfProperty) openOr(defaultValue)
  }

  def getPropsAsBoolValue(nameOfProperty: String, defaultValue: Boolean): Boolean = {
    registerDefault(nameOfProperty, defaultValue.toString)
    getPropsValue(nameOfProperty) map(toBoolean) openOr(defaultValue)
  }
  /**
   * The Transaction Request types this instance advertises: `transactionRequests_supported_types`, with
   * OPEN_CORRIDOR_PROMISE present exactly when `open_corridor_enabled` is true. Open Corridor has its own
   * switch rather than a place in the list, and this keeps what is advertised in line with what is served.
   */
  def advertisedTransactionRequestTypes: List[String] = {
    val openCorridor = com.openbankproject.commons.model.enums.TransactionRequestTypes.OPEN_CORRIDOR_PROMISE.toString
    val listed = getPropsValue("transactionRequests_supported_types", "")
      .split(",").map(_.trim).filter(_.nonEmpty).toList.filterNot(_ == openCorridor)
    if (getPropsAsBoolValue("open_corridor_enabled", false)) listed :+ openCorridor else listed
  }

  def getPropsAsIntValue(nameOfProperty: String): Box[Int] = {
    getPropsValue(nameOfProperty) map(toInt)
  }
  def getPropsAsIntValue(nameOfProperty: String, defaultValue: Int): Int = {
    registerDefault(nameOfProperty, defaultValue.toString)
    getPropsAsIntValue(nameOfProperty) openOr(defaultValue)
  }
  def getPropsAsLongValue(nameOfProperty: String): Box[Long] = {
    getPropsValue(nameOfProperty) flatMap(asLong)
  }
  def getPropsAsLongValue(nameOfProperty: String, defaultValue: Long): Long = {
    registerDefault(nameOfProperty, defaultValue.toString)
    getPropsAsLongValue(nameOfProperty) openOr(defaultValue)
  }

  /*
    Get any brand specified in url parameter or form field, validate it, and if all good, set the session
    Else just return the session
    Note there are Read and Write side effects here!
  */
  // getPropsAsBoolValue cannot be called directly inside the function activeBrand due to java.lang.StackOverflowError
  val brandsEnabled = APIUtil.getPropsAsBoolValue("brands_enabled", false)
  def activeBrand() : Option[String] = {
    brandsEnabled match {
      case true =>
        getActiveBrand()
      case false =>
        None
    }
  }

  // TODO This function needs testing in a cluster environment
  private def getActiveBrand(): Option[String] = {
    val brandParameter = "brand"

    // Use brand in parameter (query or form)
    val brand: Option[String] = ObpS.param(brandParameter) match {
      case Full(value) => {
        // If found, and has a valid format, return it.
        if (isValidID(value)) {
          logger.debug(s"activeBrand says: I found a $brandParameter param with value: $value")
          Some(value)
        } else {
          logger.warn(s"activeBrand says: ${ErrorMessages.InvalidBankIdFormat}")
          None
        }
      }
      case _ =>
        // No brand in session (Lift sessions not available in http4s path)
        None
    }
    brand
  }


  /*
  For bank specific branding and possibly other customisations, if we have an active brand (in url param, form field, session),
  we will look for property_FOR_BRAND_<BANK_ID>
  We also check that the property exists, else return the standard property name.
  */
  def getBrandSpecificPropertyName(nameOfProperty: String) : String = {
    // If we have an active brand, construct a target property name to look for.
    val brandSpecificPropertyName = activeBrand() match {
      case Some(brand) => s"${nameOfProperty}_FOR_BRAND_${brand}"
      case _ => nameOfProperty
    }

    // Check if the property actually exits, if not, return the default / standard property name
    val propertyToUse = Props.get(brandSpecificPropertyName) match {
      case Full(value) => brandSpecificPropertyName
      case _ => nameOfProperty
    }

    propertyToUse
  }



  def allowPublicViews: Boolean = getPropsAsBoolValue("allow_public_views", false)
  def allowAbacAccountAccess: Boolean = getPropsAsBoolValue("allow_abac_account_access", false)
  def allowAccountFirehose: Boolean = ApiPropsWithAlias.allowAccountFirehose
  def allowCustomerFirehose: Boolean = ApiPropsWithAlias.allowCustomerFirehose
  def canUseAccountFirehose(user: User): Boolean = {
    allowAccountFirehose && hasEntitlement("", user.userId, ApiRole.canUseAccountFirehoseAtAnyBank)
  }
  def canUseAccountFirehoseAtBank(user: User, bankId: BankId): Boolean = {
    allowAccountFirehose && hasEntitlement(bankId.value, user.userId, ApiRole.canUseAccountFirehose)
  }
  def canUseCustomerFirehose(user: User): Boolean = {
    allowCustomerFirehose && hasEntitlement("", user.userId, ApiRole.canUseCustomerFirehoseAtAnyBank)
  }
  /**
   * This will accept all kinds of view and user.
   * Depends on the public, private and firehose, check the different view access.

   * @param view view object,
   * @param user Option User, can be Empty(No Authentication), or Login user.
   *
   */
  def hasAccountAccess(view: View, bankIdAccountId: BankIdAccountId, user: Option[User], callContext: Option[CallContext]) : Box[Boolean] = {
    if(isPublicView(view: View))// No need for the Login user and public access
      Full(true)
    else
      user match {
        case Some(u) if hasAccountFirehoseAccessAtBank(view,u, bankIdAccountId.bankId)  => Full(true) //Login User and Firehose access
        case Some(u) if hasAccountFirehoseAccess(view,u)  => Full(true)//Login User and Firehose access
        case Some(u) if u.hasAccountAccess(view, bankIdAccountId, callContext)=> Full(true)     // Login User and check view access
        case Some(u) if hasConsumerAccountAccess(view, bankIdAccountId, u, callContext) => Full(true) // An application acting as itself, on its own grant
        case Some(u) =>
          // Normal checks failed — try ABAC as fallback
          checkAbacAccountAccess(u, view, bankIdAccountId, callContext)
        case _ =>
          Full(false)
      }
  }

  /**
   * Account access granted to a Consumer (code.consumeraccountaccess): true when the caller is an application
   * acting as itself and its Consumer holds a grant for this view of this account.
   *
   * - Acting as itself means the caller is the Consumer's own client-credentials User (provider obp-oidc#client,
   *   named after the Consumer's key). A person calling through the same Consumer never picks up its grants,
   *   and neither does a caller identified by a Consumer Key alone: the token proves the client secret.
   * - The Consumer must be a Platform App. The grant then works like a person's access to the view, on every
   *   endpoint that uses the view.
   */
  def hasConsumerAccountAccess(view: View, bankIdAccountId: BankIdAccountId, user: User, callContext: Option[CallContext]): Boolean =
    (for {
      cc <- callContext
      consumer <- cc.consumer.toOption
      if isPlatformApp(consumer) && isApplicationsOwnUser(user, consumer)
    } yield code.consumeraccountaccess.ConsumerAccountAccesses.consumerAccountAccessProvider.vend
      .find(consumer.consumerId, bankIdAccountId.bankId, bankIdAccountId.accountId, view.viewId)
      .isDefined
    ).getOrElse(false)

  private def checkAbacAccountAccess(
    user: User,
    view: View,
    bankIdAccountId: BankIdAccountId,
    callContext: Option[CallContext]
  ): Box[Boolean] = {
    if (!allowAbacAccountAccess) return Full(false)
    if (!hasEntitlement("", user.userId, ApiRole.canExecuteAbacRule)) return Full(false)

    callContext match {
      case Some(cc) =>
        try {
          val futureResult = AbacRuleEngine.executeRulesByPolicyDetailed(
            policy = ABAC_POLICY_ACCOUNT_ACCESS,
            authenticatedUserId = user.userId,
            callContext = cc,
            bankId = Some(bankIdAccountId.bankId.value),
            accountId = Some(bankIdAccountId.accountId.value),
            viewId = Some(view.viewId.value)
          )
          Await.result(futureResult, Duration(10, java.util.concurrent.TimeUnit.SECONDS)) match {
            case Full((true, _)) => Full(true)  // ABAC granted
            case Full((false, ruleIds)) if ruleIds.nonEmpty =>
              Failure(s"ABAC rules denied access. Failing rule IDs: ${ruleIds.mkString(", ")}")
            case _ => Full(false)  // No rules or other issue
          }
        } catch {
          case _: Exception => Full(false)
        }
      case None => Full(false)
    }
  }
  /**
   * This function check does the user(anonymous or authenticated) have account access
   * to the account specified by parameter bankIdAccountId over the view specified by parameter viewId
   * Note: The public views means you can use anonymous access which implies that the user is an optional value
   */
  final def checkViewAccessAndReturnView(viewId : ViewId, bankIdAccountId: BankIdAccountId, user: Option[User], callContext: Option[CallContext]): Box[View] = {

    val customView = MapperViews.customView(viewId, bankIdAccountId)
    customView match { // CHECK CUSTOM VIEWS
      // 1st: View is Pubic and Public views are NOT allowed on this instance.
      case Full(v) if(v.isPublic && !allowPublicViews) => Failure(PublicViewsNotAllowedOnThisInstance)
      // 2nd: View is Pubic and Public views are allowed on this instance.
      case Full(v) if(isPublicView(v)) => customView
      // 3rd: The user has account access to this custom view (including ABAC fallback)
      case Full(v) if user.isDefined =>
        hasAccountAccess(v, bankIdAccountId, user, callContext) match {
          case Full(true) => customView
          case f@Failure(_, _, _) => f  // Propagate ABAC denial with rule IDs
          case _ => // fall through to system view check
            checkSystemView(viewId, bankIdAccountId, user, callContext)
        }
      // The user has NO account access via custom view
      case _ =>
        checkSystemView(viewId, bankIdAccountId, user, callContext)
    }
  }

  private def checkSystemView(viewId: ViewId, bankIdAccountId: BankIdAccountId, user: Option[User], callContext: Option[CallContext]): Box[View] = {
    val systemView = MapperViews.systemView(viewId)
    systemView match { // CHECK SYSTEM VIEWS
      // 1st: View is Pubic and Public views are NOT allowed on this instance.
      case Full(v) if(v.isPublic && !allowPublicViews) => Failure(PublicViewsNotAllowedOnThisInstance)
      // 2nd: View is Pubic and Public views are allowed on this instance.
      case Full(v) if(isPublicView(v)) => systemView
      // 3rd: The user has account access to this system view (including ABAC fallback)
      case Full(v) if user.isDefined =>
        hasAccountAccess(v, bankIdAccountId, user, callContext) match {
          case Full(true) => systemView
          case f@Failure(_, _, _) => f  // Propagate ABAC denial with rule IDs
          case _ =>
            // 4th: The user has firehose access to this system view
            if (hasAccountFirehoseAccess(v, user.get)) systemView
            // 5th: The user has firehose access at a bank to this system view
            else if (hasAccountFirehoseAccessAtBank(v, user.get, bankIdAccountId.bankId)) systemView
            // The user has NO account access at all
            else Empty
        }
      // The user has NO account access at all
      case _ => Empty
    }
  }

  final def checkAuthorisationToCreateTransactionRequest(viewId: ViewId, bankAccountId: BankIdAccountId, user: User, callContext: Option[CallContext]): Box[Boolean] = {
    lazy val hasCanCreateAnyTransactionRequestRole = APIUtil.handleAccessControlRegardingEntitlementsAndScopes(
      bankAccountId.bankId.value,
      user.userId,
      APIUtil.getConsumerPrimaryKey(callContext),
      List(canCreateAnyTransactionRequest)
    )

    lazy val view = APIUtil.checkViewAccessAndReturnView(viewId, bankAccountId, Some(user), callContext)

    lazy val canAddTransactionRequestToAnyAccount = view.map(_.allowed_actions.exists(_ == CAN_ADD_TRANSACTION_REQUEST_TO_ANY_ACCOUNT)).getOrElse(false)

    lazy val canAddTransactionRequestToBeneficiary = view.map(_.allowed_actions.exists( _ == CAN_ADD_TRANSACTION_REQUEST_TO_BENEFICIARY )).getOrElse(false)
    //1st check the admin level role/entitlement `canCreateAnyTransactionRequest`
    if (hasCanCreateAnyTransactionRequestRole) {
      Full(true)
    } else if (canAddTransactionRequestToAnyAccount) { //2rd: check if the user have the view access and the view has the `canAddTransactionRequestToAnyAccount` permission
      Full(true)
    } else if (canAddTransactionRequestToBeneficiary) { //3erd: check if the user have the view access and the view has the `canAddTransactionRequestToBeneficiary` permission
      Full(true)
    } else {
      Empty
    }
  }

  // true when the caller may pay only the beneficiaries saved on this view
  final def canOnlyPayBeneficiaries(viewId: ViewId, bankAccountId: BankIdAccountId, user: User, callContext: Option[CallContext]): Boolean = {
    val view = APIUtil.checkViewAccessAndReturnView(viewId, bankAccountId, Some(user), callContext)
    val actions = view.map(_.allowed_actions).getOrElse(Nil)
    actions.contains(CAN_ADD_TRANSACTION_REQUEST_TO_BENEFICIARY) &&
      !actions.contains(CAN_ADD_TRANSACTION_REQUEST_TO_ANY_ACCOUNT) &&
      !APIUtil.handleAccessControlRegardingEntitlementsAndScopes(
        bankAccountId.bankId.value, user.userId, APIUtil.getConsumerPrimaryKey(callContext), List(canCreateAnyTransactionRequest))
  }

  // TODO Use this in code as a single point of entry whenever we need to check owner view
  def isOwnerView(viewId: ViewId): Boolean = {
    viewId.value == SYSTEM_OWNER_VIEW_ID ||
      viewId.value == "_" + SYSTEM_OWNER_VIEW_ID || // New views named like this are forbidden from this commit
      viewId.value == SYSTEM_OWNER_VIEW_ID // New views named like this are forbidden from this commit
  }

  /**
   * This view public is true and set `allow_public_views=true` in props
   */
  def isPublicView(view: View) : Boolean = {
    isOwnerView(view.viewId) match {
      case true if view.isPublic => // Sanity check. We don't want a public owner view.
        logger.warn(s"Public owner encountered. Primary view id: ${view.id}")
        false
      case _ => view.isPublic && APIUtil.allowPublicViews
    }
  }
  /**
   * This view Firehose is true and set `allow_account_firehose = true` and the user has  `CanUseAccountFirehoseAtAnyBank` role
   */
  def hasAccountFirehoseAccess(view: View, user: User) : Boolean = {
    if(view.isFirehose && canUseAccountFirehose(user)) true
    else false
  }
  /**
   * This view Firehose is true and set `allow_account_firehose = true` and the user has  `CanUseAccountFirehoseAtAnyBank` role
   */
  def hasAccountFirehoseAccessAtBank(view: View, user: User, bankId: BankId) : Boolean = {
    if(view.isFirehose && canUseAccountFirehoseAtBank(user, bankId)) true
    else false
  }

  /**
   *  This value is used to construct some urls in Resource Docs
   *  Its the root of the server as opposed to the root of the api
   */
  def getServerUrl: String =
    getPropsValue("documented_server_url").filter(_.trim.nonEmpty)
      .openOr(getPropsValue("public_obp_api_url").filter(_.trim.nonEmpty)
        .openOr(getPropsValue("hostname").filter(_.trim.nonEmpty)
          .openOr(MissingPropsValueAtThisInstance + "documented_server_url")))

  // All OBP REST end points start with /obp
  def getObpApiRoot: String = s"$getServerUrl/obp"
  
  lazy val defaultBankId =
    if (Props.mode == Props.RunModes.Test)
      APIUtil.getPropsValue("defaultBank.bank_id", "DEFAULT_BANK_ID_NOT_SET_Test")
    else {
      //Note: now if the bank_id is not existing, we will create it during `boot`.
      APIUtil.getPropsValue("defaultBank.bank_id", "obp1")
    }
  //This method will read sample.props.template file, and get all the fields which start with the webui_
  //it will return the webui_ props paris: 
  //eg: List(("webui_get_started_text","Get started building your application using this sandbox now"),
  // ("webui_post_consumer_registration_more_info_text"," Please tell us more your Application and / or Startup using this link"))
  def getWebUIPropsPairs: List[(String, String)] = {
    val stream = this.getClass.getResourceAsStream("/props/sample.props.template")
    val bufferedSource: BufferedSource = scala.io.Source.fromInputStream(stream, "utf-8")
    try {
      val proPairs: List[(String, String)] = for{
        line <- bufferedSource.getLines().toList if(line.startsWith("webui_") || line.startsWith("#webui_"))
        webuiProps = line.toString.split("=", 2)
      } yield {
        val webuiPropsKey = webuiProps(0).trim.replaceAll("#","") //Remove the whitespace
        val webuiPropsValue = if (webuiProps.length > 1) webuiProps(1).trim else ""
        (webuiPropsKey, webuiPropsValue)
      }
      proPairs
    } finally {
      bufferedSource.close()
      stream.close()
    }
  }

  // Returns only props that code has actually accessed via getPropsValue/getPropsAsBoolValue/etc.
  // with a default. Shows the actual runtime value for each registered key.
  def getConfigPropsPairs: List[(String, String)] = {
    getRegisteredDefaults.toList.sortBy(_._1).map { case (key, registeredDefault) =>
      (key, getPropsValue(key).openOr(registeredDefault))
    }
  }

  // Single source of truth for sensitive keyword patterns.
  // Used by:
  //   - APIUtil: to mask config prop values and exclude sensitive entries from the registered defaults map
  //   - SecureLogging: to build regex patterns for masking sensitive data in log messages
  val sensitiveKeywords = List("password", "secret", "passphrase", "credential", "token", "key", "authorization", "jdbc")

  private val sensitivePropsPatterns = sensitiveKeywords

  // Self-registering map of prop keys to their code-defined defaults.
  // Populated automatically as getPropsValue/getPropsAsBoolValue/etc. are called with defaults.
  // Sensitive keys and values are excluded.
  private val registeredDefaults = new scala.collection.concurrent.TrieMap[String, String]()

  private def isSensitive(key: String, value: String): Boolean = {
    sensitivePropsPatterns.exists(p => key.toLowerCase.contains(p)) ||
    sensitivePropsPatterns.exists(p => value.toLowerCase.contains(p))
  }

  private def registerDefault(key: String, value: String): Unit = {
    // Guard against calls during initialization before sensitivePropsPatterns is set
    if (sensitivePropsPatterns != null && !isSensitive(key, value)) {
      registeredDefaults.get(key) match {
        case Some(existing) if existing != value =>
          logger.warn(s"Props key '$key' has conflicting defaults: '$existing' vs '$value'")
        case _ =>
          registeredDefaults.putIfAbsent(key, value)
      }
    }
  }

  def getRegisteredDefaults: Map[String, String] = registeredDefaults.toMap

  def maskSensitivePropValue(key: String, value: String): String = {
    if (sensitivePropsPatterns.exists(p => key.toLowerCase.contains(p)) && value.nonEmpty) "****"
    else if (sensitivePropsPatterns.exists(p => value.toLowerCase.contains(p)) && value.nonEmpty) "****"
    else value
  }

  // A consumer key is a credential. Response formats that carry a consumer_key field from before
  // this rule keep the field and return this value; newer versions leave the field out.
  // Create responses still return the real key: that is how the creator learns it.
  val RedactedConsumerKey = "**redacted**"

  def redactConsumerKey(consumerKey: String): String = RedactedConsumerKey

  // Convention-based public app URL props.
  // Every key registered here appears in getConfigPropsPairs and so in the App Directory, with its default.
  // The App Directory also lists any other public_*_url prop the operator sets (see
  // operatorPublicAppUrlPropNames), so a project's own app can be listed without naming it in this code.
  // Note: public_obp_api_url falls back to hostname prop if not explicitly set.
  // Note: public_obp_portal_url falls back to portal_external_url if not explicitly set.
  val publicAppUrlDefaults: Map[String, String] = Map(
    "public_obp_api_url" -> getPropsValue("public_obp_api_url").openOr(getPropsValue("hostname").openOr("http://localhost:8080")),
    "public_obp_portal_url" -> getPropsValue("public_obp_portal_url").openOr(getPropsValue("portal_external_url").openOr("http://localhost:5174")),
    "public_obp_api_explorer_url" -> getPropsValue("public_obp_api_explorer_url").openOr("http://localhost:5173"),
    "public_obp_api_manager_url" -> getPropsValue("public_obp_api_manager_url").openOr("http://localhost:3003"),
    "public_obp_cohort_url" -> getPropsValue("public_obp_cohort_url").openOr("http://localhost:5183"),
    "public_obp_sandbox_populator_url" -> getPropsValue("public_obp_sandbox_populator_url").openOr("http://localhost:5178"),
    "public_obp_conformator_url" -> getPropsValue("public_obp_conformator_url").openOr("http://localhost:5185"),
    "public_obp_hub_url" -> getPropsValue("public_obp_hub_url").openOr("http://localhost:5186"),
    "public_obp_oidc_url" -> getPropsValue("public_obp_oidc_url").openOr("http://localhost:9000"),
    "public_keycloak_url" -> getPropsValue("public_keycloak_url").openOr("http://localhost:7787"),
    "public_obp_hola_url" -> getPropsValue("public_obp_hola_url").openOr("http://localhost:48123"),
    "public_obp_mcp_url" -> getPropsValue("public_obp_mcp_url").openOr("http://localhost:9101"),
    "public_obp_mcp_internal_url" -> getPropsValue("public_obp_mcp_internal_url").openOr("http://localhost:9100"),
    "public_obp_opey_url" -> getPropsValue("public_obp_opey_url").openOr("http://localhost:5000"),
    "public_obp_stripe_url" -> getPropsValue("public_obp_stripe_url").openOr("http://localhost:4242"),
    "public_rabbit_cats_adapter_url" -> getPropsValue("public_rabbit_cats_adapter_url").openOr("http://localhost:8089")
  )
  val publicAppUrlPropNames: List[String] = publicAppUrlDefaults.keys.toList.sorted
  // Register defaults so they appear in getConfigPropsPairs
  publicAppUrlDefaults.foreach { case (key, default) => getPropsValue(key, default) }

  // Canonical portal URL. Prefer the new public_*_url convention; fall back to the legacy
  // portal_external_url. An empty-string prop is treated as unset so the fallback fires.
  def getPortalUrl: Box[String] =
    getPropsValue("public_obp_portal_url").filter(_.trim.nonEmpty)
      .or(getPropsValue("portal_external_url").filter(_.trim.nonEmpty))
      .or(getPropsValue("portal_hostname").filter(_.trim.nonEmpty))

  // Returns config props matching the public_*_url convention.
  // Empty values are excluded (prop not configured).
  /** Whether a prop name is a public app URL: public_<something>_url, in lower case letters, digits and underscores. */
  def isPublicAppUrlPropName(name: String): Boolean =
    name.matches("public_[a-z0-9_]+_url")

  /**
   * The public_*_url props the operator set, whether or not this code knows them: the props file's keys, and the
   * environment variables written the usual way (OBP_PUBLIC_OGCR_APP_URL for public_ogcr_app_url, with
   * system_environment_property_name_prefix in place of OBP_ when it is set).
   */
  def operatorPublicAppUrlPropNames(propsFileNames: Iterable[String], environmentNames: Iterable[String], environmentPrefix: String): Set[String] = {
    val fromPropsFile = propsFileNames.filter(isPublicAppUrlPropName)
    val fromEnvironment = environmentNames.filter(_.startsWith(environmentPrefix))
      .map(_.stripPrefix(environmentPrefix).toLowerCase)
      .filter(isPublicAppUrlPropName)
    (fromPropsFile ++ fromEnvironment).toSet
  }

  /**
   * The App Directory: the public app URL props this code knows (with their defaults), and every other public_*_url
   * prop the operator set. Unset or empty values are left out, and a value that looks sensitive is masked.
   */
  def getAppDiscoveryPairs: List[(String, String)] = {
    val known = getConfigPropsPairs.filter { case (key, _) => isPublicAppUrlPropName(key) }
    val knownNames = known.map(_._1).toSet
    val environmentPrefix = Props.get("system_environment_property_name_prefix").openOr("OBP_")
    val operatorSet = operatorPublicAppUrlPropNames(Props.props.keys, sys.env.keys, environmentPrefix)
      .filterNot(knownNames.contains)
      .toList
      .map(name => (name, getPropsValue(name).openOr("")))
    (known ++ operatorSet)
      .filter { case (_, value) => value.nonEmpty }
      .sortBy(_._1)
      .map { case (key, value) => (key, maskSensitivePropValue(key, value)) }
  }

  /**
   * This function is used to centralize generation of UUID values
   * @return UUID as a String value
   */
  def generateUUID(): String = UUID.randomUUID().toString

  /**
   * This function validates UUID (Universally Unique Identifier) strings 
   * @param value a string we're trying to validate
   * @return false in case the string doesn't represent a UUID, true in case the string represents a UUID
   *         
   *A Version 1 UUID is a universally unique identifier that is generated using 
   * a timestamp and the MAC address of the computer on which it was generated.
   */
  def checkIfStringIsUUID(value: String): Boolean = {
    Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
      .matcher(value).matches()
  }
  

  def mockedDataText(isMockedData: Boolean) =
    if (isMockedData)
      """**NOTE: This endpoint currently only returns example data.**
        |
      """.stripMargin
    else
      """
        |
      """.stripMargin

  //This is used to change connector level Message Doc to api level ResouceDoc.
  //Because we already have the code from resouceDocs --> Swagger File.
  //Here we use the same code for MessageDoc, so we transfer them first.
  def toResourceDoc(messageDoc: MessageDoc): ResourceDoc = {
    val connectorMethodName = {messageDoc.process.replaceAll("obp.","").replace(".","")}
    ResourceDoc(
      ApiVersion.v3_1_0,
      connectorMethodName,
      requestVerb = {
        getRequestTypeByMethodName(connectorMethodName)
      },
      s"/obp-adapter/$connectorMethodName",
      messageDoc.description,
      messageDoc.description,
      messageDoc.exampleOutboundMessage,
      messageDoc.exampleInboundMessage,
      errorResponseBodies = List(InvalidJsonFormat),
      List(apiTagBank),
      specifiedUrl = Some(s"/obp-adapter/$connectorMethodName")
    )
  }

  def getRequestTypeByMethodName(connectorMethodName: String) = {
    connectorMethodName match {
      //TODO, liftweb do not support json body for get request. Here we used `post` first.
      case v if (v.matches("(get.+|check.+|.+Exists)") && !v.matches("(getOrCreate.+)")) => "post"
      case v if (v.matches("(getOrCreate|create|save|make|answer).+")) => "post"
      case v if (v.matches("(?i)(update|set).+")) => "post"
      case v if (v.matches("(delete|remove).+")) => "delete"
      case _ => "post"
    }
  }

  def createBasicUserAuthContext(userAuthContest : UserAuthContext) : BasicUserAuthContext = {
    BasicUserAuthContext(
      key = userAuthContest.key,
      value = userAuthContest.value
    )
  }

  def createBasicUserAuthContextJson(userAuthContexts : List[UserAuthContext]) : List[BasicUserAuthContext] = {
    userAuthContexts.map(createBasicUserAuthContext)
  }

  def createBasicConsentAuthContext(userAuthContest : ConsentAuthContext) : BasicUserAuthContext = {
    BasicUserAuthContext(
      key = userAuthContest.key,
      value = userAuthContest.value
    )
  }
  def createBasicConsentAuthContextJson(userAuthContexts : List[ConsentAuthContext]) : List[BasicUserAuthContext] = {
    userAuthContexts.map(createBasicConsentAuthContext)
  }

  def createBasicUserAuthContextJsonFromCallContext(callContext : CallContext) : List[BasicGeneralContext] = {
    val requestHeaders: List[HTTPParam] = callContext.requestHeaders

    //Only these Pass-Through headers can be propagated to Adapter side. 
    val passThroughHeaders: List[HTTPParam] = requestHeaders
      .filter(requestHeader => requestHeader.name.startsWith("Pass-Through"))

    passThroughHeaders.map(header => BasicGeneralContext(
      key = header.name,
      value = if (header.values.isEmpty) "" else header.values.head))
  }

  def createAuthInfoCustomerJson(customer : Customer) : InternalBasicCustomer = {
    InternalBasicCustomer(
      bankId=customer.bankId,
      customerId = customer.customerId,
      customerNumber = customer.number,
      legalName = customer.legalName,
      dateOfBirth = customer.dateOfBirth
    )
  }

  def createAuthInfoCustomersJson(customers : List[Customer]) : InternalBasicCustomers = {
    InternalBasicCustomers(customers.map(createAuthInfoCustomerJson))
  }

  def createAuthInfoUserJson(user : User) : InternalBasicUser = {
    InternalBasicUser(
      user.userId,
      user.emailAddress,
      user.name,
    )
  }

  def createInternalLinkedBasicCustomerJson(customer : Customer) : BasicLinkedCustomer = {
    BasicLinkedCustomer(
      customerId = customer.customerId,
      customerNumber = customer.number,
      legalName = customer.legalName,
    )
  }

  def createAuthInfoUsersJson(users : List[User]) : InternalBasicUsers = {
    InternalBasicUsers(users.map(createAuthInfoUserJson))
  }

  def createInternalLinkedBasicCustomersJson(customers : List[Customer]) : List[BasicLinkedCustomer] = {
    customers.map(createInternalLinkedBasicCustomerJson)
  }

  /**
   * parse string to Date object, use the follow Format object to do parse:
   *   DateWithDayFormat, DateWithSecondsFormat, DateWithMsFormat, DateWithMsRollbackFormat
   * return the first parse success object
   * @param date date string to do parse
   * @return Some(Date) or None
   */
  def parseDate(date: String): Option[Date] = {
    val currentSupportFormats = List(DateWithDayFormat, DateWithSecondsFormat, DateWithMsFormat, DateWithMsRollbackFormat)
    val parsePosition = new ParsePosition(0)
    currentSupportFormats.toStream.map(_.parse(date, parsePosition)).find(null.!=)
  }

  /**
   * The certificate identifying the TPP, taken from the channel the request's API standard
   * actually uses.
   *
   * TPP-Signature-Certificate is a Berlin Group NextGenPSD2 header: the TPP signs each request and
   * carries the signing certificate (its QSEAL) in it. It belongs to that standard alone. Neither
   * UK Open Banking nor OBP's own endpoints use it -- both identify the TPP by the mTLS transport
   * certificate (the QWAC), which reaches us as PSD2-CERT (set by the reverse proxy that terminates
   * mTLS, or by bootstrap.http4s.Http4sMtls in development). Reading the Berlin Group header on a
   * UK or OBP endpoint rejects a correctly-behaving client for omitting a header its specification
   * never mentions.
   *
   * So the split is by whether the request is Berlin Group, not by whether it is UK:
   *   - Berlin Group URLs (/berlin-group/) -> TPP-Signature-Certificate
   *   - everything else, UK and OBP-native alike -> PSD2-CERT
   *
   * BerlinGroupCheck.validate already scopes every OTHER piece of Berlin Group machinery -- the
   * mandatory headers, the request-signature verification, the on-the-fly consumer creation -- to
   * Berlin Group URLs. This keeps the PSD2 gate on the same boundary.
   *
   * Note this changes only WHERE the certificate comes from, not what is then done with it: both
   * paths feed the same regulated-entity lookup, which matches on issuer CN + serial number and so
   * works with any X509 certificate.
   */
  private def tppCertificateForStandard(cc: Option[CallContext]): Box[java.security.cert.X509Certificate] = {
    val requestHeaders = cc.map(_.requestHeaders).getOrElse(Nil)
    val url = cc.map(_.url).getOrElse("")
    val isBerlinGroup = url.contains(s"/${ApiVersion.berlinGroupV13.urlPrefix}/")
    if (isBerlinGroup) {
      BerlinGroupSigning.getCertificateFromTppSignatureCertificate(requestHeaders)
    } else {
      `getPSD2-CERT`(requestHeaders) match {
        case Some(pem) =>
          tryo(BerlinGroupSigning.parseCertificate(pem)) ?~ X509GeneralError
        case None =>
          logger.debug(s"tppCertificateForStandard: non-Berlin-Group request ($url) with no ${RequestHeader.`PSD2-CERT`} header")
          Failure(X509CannotGetCertificate)
      }
    }
  }

  private def passesPsd2ServiceProviderCommon(cc: Option[CallContext], serviceProvider: String) = {
    val result = getPropsValue("requirePsd2Certificates", "NONE") match {
      case value if value.toUpperCase == "ONLINE" =>
        val requestHeaders = cc.map(_.requestHeaders).getOrElse(Nil)
        val consumerName = cc.flatMap(_.consumer.map(_.name)).getOrElse("")
        tppCertificateForStandard(cc) match {
          // No usable certificate: fail closed. passesPsd2ServiceProvider maps a Failure to a 401
          // -- this used to throw out of the base64 decode and become a 500.
          case failure: Failure =>
            logger.debug(s"passesPsd2ServiceProvider: no usable TPP certificate: $failure")
            Future(failure)
          case Empty =>
            logger.debug("passesPsd2ServiceProvider: no TPP certificate header")
            Future(Failure(X509CannotGetCertificate))
          case Full(certificate) =>
            for {
              tpps <- BerlinGroupSigning.getRegulatedEntityByCertificate(certificate, cc)
            } yield {
              tpps match {
                case Nil =>
                  ObpApiFailure(BerlinGroupSigning.noEntityByCertificateMessage(certificate), 401, cc)
                case single :: Nil =>
                  logger.debug(s"Regulated entity by certificate: $single")
                  // Only one match, proceed to role check
                  val statusRefusal = code.regulatedentities.RegulatedEntityStatus.refusal(single)
                  // With regulated_entities.check_status on, only an active entity may call
                  if (statusRefusal.isDefined) {
                    ObpApiFailure(statusRefusal.get, 403, cc)
                  } else if (single.services.contains(serviceProvider)) {
                    logger.debug(s"Regulated entity by certificate (single.services: ${single.services}, serviceProvider: $serviceProvider): ")
                    Full(true)
                  } else {
                    ObpApiFailure(X509ActionIsNotAllowed, 403, cc)
                  }
                case multiple =>
                  // Ambiguity detected: more than one TPP matches the certificate
                  val names = multiple.map(e => s"'${e.entityName}' (Code: ${e.entityCode})").mkString(", ")
                  ObpApiFailure(s"$RegulatedEntityAmbiguityByCertificate: multiple TPPs found: $names", 401, cc)
              }
            }
        }
      case value if value.toUpperCase == "CERTIFICATE" => Future {
        `getPSD2-CERT`(cc.map(_.requestHeaders).getOrElse(Nil)) match {
          case Some(pem) =>
            logger.debug("PSD2-CERT pem: " + pem)
            val validatedPem = X509.validate(pem)
            logger.debug("validatedPem: " + validatedPem)
            validatedPem match {
              case Full(true) =>
                val hasServiceProvider = X509.extractPsd2Roles(pem).map(_.exists(_ == serviceProvider))
                logger.debug("hasServiceProvider: " + hasServiceProvider)
                hasServiceProvider match {
                  case Full(true) => Full(true)
                  case Full(false) => Failure(X509ActionIsNotAllowed)
                  case _ => hasServiceProvider
                }
              case _ =>
                validatedPem
            }
          case None => Failure(X509CannotGetCertificate)
        }
      }
      case _ =>
        Future(Full(true))
    }
    result
  }

  def passesPsd2ServiceProvider(cc: Option[CallContext], serviceProvider: String): OBPReturnType[Box[Boolean]] = {
    val result = passesPsd2ServiceProviderCommon(cc, serviceProvider)
    result map {
      x => (fullBoxOrException(x ~> APIFailureNewStyle(X509GeneralError, 401, cc.map(_.toLight))), cc)
    }
  }
  def passesPsd2Aisp(cc: Option[CallContext]): OBPReturnType[Box[Boolean]] = {
    passesPsd2ServiceProvider(cc, PemCertificateRole.PSP_AI.toString())
  }
  def passesPsd2Pisp(cc: Option[CallContext]): OBPReturnType[Box[Boolean]] = {
    passesPsd2ServiceProvider(cc, PemCertificateRole.PSP_PI.toString())
  }
  def passesPsd2Icsp(cc: Option[CallContext]): OBPReturnType[Box[Boolean]] = {
    passesPsd2ServiceProvider(cc, PemCertificateRole.PSP_IC.toString())
  }
  def passesPsd2Assp(cc: Option[CallContext]): OBPReturnType[Box[Boolean]] = {
    passesPsd2ServiceProvider(cc, PemCertificateRole.PSP_AS.toString())
  }



  def getMaskedPrimaryAccountNumber(accountNumber: String): String = {
    // written out rather than accountNumber.splitAt(n): one of the wildcard-imported Lift/
    // commons.util helper objects provides a same-named extension whose argument type Scala 3
    // now prefers over the stdlib String#splitAt(Int) this line actually wants.
    val splitPoint = accountNumber.size / 2
    val (first, second) = (accountNumber.substring(0, splitPoint), accountNumber.substring(splitPoint))
    if(first.length >=3 && second.length>=3)
      first.substring(0, first.size - 3) + "***" + "***" + second.substring(3)
    else if (first.length >=3 && second.length< 3)
      first.substring(0, first.size - 3) + "***" + "***" + second
    else if (first.length <3 && second.length>= 3)
      first + "***" + "***" + second.substring(3)
    else
      first+ "***" + "***" + second
  }

  /**
   * The BIC of the bank, as RoutingRules.bicOf finds it: from its bank routings, or else from the
   * deprecated swift_bic field. Empty when the bank is not found, has no BIC, or holds two
   * different BICs.
   * @param bankId The BANK_ID specified at an endpoint's path
   * @return BIC of the Bank
   */
  def getBicFromBankId(bankId: String)= {
    Connector.connector.vend.getBankLegacy(BankId(bankId), None) match {
      case Full((bank, _)) => RoutingRules.bicOf(bank).toOption.flatten.getOrElse("")
      case _ => ""
    }
  }

  /**
   * This function finds accounts of a Customer
   * @param customerId The CUSTOMER_ID
   * @return The list of Accounts
   */
  def getAccountsByCustomer(customerId: CustomerId): List[BankIdAccountId] = {
    for {
      userCustomerLink <- UserCustomerLink.userCustomerLink.vend.getUserCustomerLinksByCustomerId(customerId.value)
      user <- Users.users.vend.getUserByUserId(userCustomerLink.userId).toList
      availablePrivateAccounts <- Views.views.vend.getPrivateBankAccounts(user)
    } yield {
      availablePrivateAccounts
    }
  }
  /**
   * This function finds a phone number of an Customer in accordance to next rule:
   * - account -> holders -> User -> User Customer Links -> Customer.phone_number
   * @param bankId The BANK_ID
   * @param accountId The ACCOUNT_ID
   * @return The phone number of a Customer
   */
  def getPhoneNumbersForAccount(bankId: BankId, accountId: AccountId): List[(String, String)] = {
    for{
      holder <- AccountHolders.accountHolders.vend.getAccountHolders(bankId, accountId).toList
      userCustomerLink <- UserCustomerLink.userCustomerLink.vend.getUserCustomerLinksByUserId(holder.userId)
      customer <- CustomerX.customerProvider.vend.getCustomerByCustomerId(userCustomerLink.customerId)
    } yield {
      (customer.legalName, customer.mobileNumber)
    }
  }

  /**
   * This function finds the phone numbers of an Customer in accordance to next rule:
   * - User -> User Customer Links -> Customer.phone_number
   * @param userId The USER_ID
   * @return The phone numbers of a Customer
   */
  def getPhoneNumbersByUserId(userId: String): List[(String, String)] = {
    for{
      userCustomerLink <- UserCustomerLink.userCustomerLink.vend.getUserCustomerLinksByUserId(userId)
      customer <- CustomerX.customerProvider.vend.getCustomerByCustomerId(userCustomerLink.customerId)
    } yield {
      (customer.legalName, customer.mobileNumber)
    }
  }
  /**
   * This function finds the emails of an Customer in accordance to next rule:
   * - User -> User Customer Links -> Customer.email
   * @return The phone numbers of a Customer
   */
  def getEmailsByUserId(userId: String): List[(String, String)] = {
    for{
      userCustomerLink <- UserCustomerLink.userCustomerLink.vend.getUserCustomerLinksByUserId(userId)
      customer <- CustomerX.customerProvider.vend.getCustomerByCustomerId(userCustomerLink.customerId)
    } yield {
      (customer.legalName, customer.email)
    }
  }

  def getScaMethodAtInstance(transactionRequestType: String): Full[SCA] = {
    val propsName = transactionRequestType + "_OTP_INSTRUCTION_TRANSPORT"
    APIUtil.getPropsValue(propsName).map(_.toUpperCase()) match {
      case Full(sca) if sca == StrongCustomerAuthentication.DUMMY.toString() => Full(StrongCustomerAuthentication.DUMMY)
      case Full(sca) if sca == StrongCustomerAuthentication.SMS.toString() => Full(StrongCustomerAuthentication.SMS)
      case Full(sca) if sca == StrongCustomerAuthentication.EMAIL.toString() => Full(StrongCustomerAuthentication.EMAIL)
      case Full(sca) if sca == StrongCustomerAuthentication.SMS_OTP.toString() => Full(StrongCustomerAuthentication.SMS_OTP)
      case Full(sca) if sca == StrongCustomerAuthentication.CHIP_OTP.toString() => Full(StrongCustomerAuthentication.CHIP_OTP)
      case Full(sca) if sca == StrongCustomerAuthentication.PHOTO_OTP.toString() => Full(StrongCustomerAuthentication.PHOTO_OTP)
      case Full(sca) if sca == StrongCustomerAuthentication.PUSH_OTP.toString() => Full(StrongCustomerAuthentication.PUSH_OTP)
      case _ => Full(StrongCustomerAuthentication.SMS)
    }
  }
  
  /**
   * The SCA props that resolve to DUMMY, whose passcode is the fixed "123": suggested_default_sca_method
   * and the <TYPE>_OTP_INSTRUCTION_TRANSPORT prop of each known transaction request type.
   */
  def propsSelectingDummySca(): List[String] = {
    val defaultMethod =
      if (getSuggestedDefaultScaMethod() == Full(StrongCustomerAuthentication.DUMMY)) List("suggested_default_sca_method")
      else Nil
    val transports = TransactionRequestTypes.values.map(_.toString)
      .filter(requestType => getScaMethodAtInstance(requestType) == Full(StrongCustomerAuthentication.DUMMY))
      .map(requestType => s"${requestType}_OTP_INSTRUCTION_TRANSPORT")
    defaultMethod ++ transports
  }

  def getSuggestedDefaultScaMethod(): Full[SCA] = {
    val propsName = "suggested_default_sca_method"
    APIUtil.getPropsValue(propsName).map(_.toUpperCase()) match {
      case Full(sca) if sca == StrongCustomerAuthentication.DUMMY.toString() => Full(StrongCustomerAuthentication.DUMMY)
      case Full(sca) if sca == StrongCustomerAuthentication.SMS.toString() => Full(StrongCustomerAuthentication.SMS)
      case Full(sca) if sca == StrongCustomerAuthentication.EMAIL.toString() => Full(StrongCustomerAuthentication.EMAIL)
      case Full(sca) if sca == StrongCustomerAuthentication.SMS_OTP.toString() => Full(StrongCustomerAuthentication.SMS_OTP)
      case Full(sca) if sca == StrongCustomerAuthentication.CHIP_OTP.toString() => Full(StrongCustomerAuthentication.CHIP_OTP)
      case Full(sca) if sca == StrongCustomerAuthentication.PHOTO_OTP.toString() => Full(StrongCustomerAuthentication.PHOTO_OTP)
      case Full(sca) if sca == StrongCustomerAuthentication.PUSH_OTP.toString() => Full(StrongCustomerAuthentication.PUSH_OTP)
      case _ => Full(StrongCustomerAuthentication.SMS)
    }
  }

  /**
   * Given two ranges(like date ranges), do they overlap and if so, how much?
   *
   *         A +-----------------+ B
   *                      C +-------------------+ D
   *
   * if NOT ( B <= C or A >= D) then they overlap
   * Next, do 4 calculations:
   * B-A, B-C, D-A, D-C
   * The actual overlap will be the least of these.
   *
   */
  case class DateInterval(start: Date, end: Date)
  def dateRangesOverlap(range1: DateInterval, range2: DateInterval): Boolean = {
    if(range1.end.before(range2.start) || range1.start.after(range2.end)) false else true
  }

  //we need set guard to easily distinguish the system view and custom view,
  // customer view must start with '_', system can not 
  // viewId is created by viewName, please check method : createViewIdByName(view.name)
  // so here we can use isSystemViewName method to check viewId
  def isValidSystemViewId(viewId: String): Boolean = isValidSystemViewName(viewId: String)

  def isValidSystemViewName(viewName: String): Boolean = !isValidCustomViewName(viewName: String)

  // viewId is created by viewName, please check method : createViewIdByName(view.name)
  // so here we can use isCustomViewName method to check viewId
  def isValidCustomViewId(viewId: String): Boolean = isValidCustomViewName(viewId)
  
  //customer views are started ith `_`,eg _life, _work, and System views startWith letter, eg: owner
  def isValidCustomViewName(name: String): Boolean = name match {
    case x if x.startsWith("_") => true // Allowed case
    case _ => false
  }

  @deprecated("now need bankIdAccountIdViewId and targetViewId explicitly, please check the other `canGrantAccessToView` method","02-04-2024")
  def canGrantAccessToView(bankId: BankId, accountId: AccountId, targetViewId : ViewId, user: User, callContext: Option[CallContext]): Boolean = {
    //all the permission this user have for the bankAccount 
    val permission: Box[Permission] = Views.views.vend.permission(BankIdAccountId(bankId, accountId), user)

    //1. If targetViewId is systemView. just compare all the permissions
    if(isValidSystemViewId(targetViewId.value)){
      val allCanGrantAccessToViewsPermissions: List[String] = permission
        .map(_.views.map(_.canGrantAccessToViews.getOrElse(Nil)).flatten).getOrElse(Nil).distinct

      allCanGrantAccessToViewsPermissions.contains(targetViewId.value)
    } else{
      //2. if targetViewId is customView, we only need to check the `canGrantAccessToCustomViews`. 
      val allCanGrantAccessToCustomViewsPermissions: List[Boolean] = permission.map(_.views.map(_.allowed_actions.exists(_ == CAN_GRANT_ACCESS_TO_CUSTOM_VIEWS))).getOrElse(Nil)
      allCanGrantAccessToCustomViewsPermissions.contains(true)
    }
  }
  
  def canGrantAccessToView(bankIdAccountIdViewId: BankIdAccountIdViewId, targetViewId : ViewId, user: User, callContext: Option[CallContext]): Boolean = {
    
    //1st: get the view 
    val view: Box[View] = Views.views.vend.getViewByBankIdAccountIdViewIdUserPrimaryKey(bankIdAccountIdViewId, user.userPrimaryKey)

    //2nd: If targetViewId is systemView. we need to check `view.canGrantAccessToViews` field.
    if(isValidSystemViewId(targetViewId.value)){
      val canGrantAccessToSystemViews: Box[List[String]] = view.map(_.canGrantAccessToViews.getOrElse(Nil))
      canGrantAccessToSystemViews.getOrElse(Nil).contains(targetViewId.value)
    } else{ 
      //3rd. if targetViewId is customView, we need to check `view.canGrantAccessToCustomViews` field. 
      view.map(_.allowed_actions.exists(_ == CAN_GRANT_ACCESS_TO_CUSTOM_VIEWS)).getOrElse(false)
    }
  }

  @deprecated("now need bankIdAccountIdViewId and targetViewId explicitly","02-04-2024")
  def canGrantAccessToMultipleViews(bankId: BankId, accountId: AccountId, targetViewIds : List[ViewId], user: User, callContext: Option[CallContext]): Boolean = {
    //all the permission this user have for the bankAccount 
    val permissionBox = Views.views.vend.permission(BankIdAccountId(bankId, accountId), user)

    //Retrieve all views from the 'canRevokeAccessToViews' list within each view from the permission views.
    val allCanGrantAccessToSystemViews: List[String] = permissionBox.map(_.views.map(_.canGrantAccessToViews.getOrElse(Nil)).flatten).getOrElse(Nil).distinct
    
    val allSystemViewsIdsTobeGranted: List[String] = targetViewIds.map(_.value).distinct.filter(isValidSystemViewId)
    
    val canGrantAllSystemViewsIdsTobeGranted = allSystemViewsIdsTobeGranted.forall(allCanGrantAccessToSystemViews.contains)

    //if the targetViewIds contains custom view ids, we need to check the both canGrantAccessToCustomViews and canGrantAccessToSystemViews
    if (targetViewIds.map(_.value).distinct.find(isValidCustomViewId).isDefined){
      //check if we can grant all customViews Access.
      val allCanGrantAccessToCustomViewsPermissions: List[Boolean] = permissionBox.map(_.views.map(_.allowed_actions.exists(_ ==CAN_GRANT_ACCESS_TO_CUSTOM_VIEWS))).getOrElse(Nil)
      val canGrantAccessToAllCustomViews = allCanGrantAccessToCustomViewsPermissions.contains(true)
      //we need merge both system and custom access
      canGrantAllSystemViewsIdsTobeGranted && canGrantAccessToAllCustomViews
    } else {// if targetViewIds only contains system view ids, we only need to check `canGrantAccessToSystemViews`
      canGrantAllSystemViewsIdsTobeGranted
    }
  }

  def canRevokeAccessToView(bankIdAccountIdViewId: BankIdAccountIdViewId, targetViewId : ViewId, user: User, callContext: Option[CallContext]): Boolean = {
    //1st: get the view 
    val view: Box[View] = Views.views.vend.getViewByBankIdAccountIdViewIdUserPrimaryKey(bankIdAccountIdViewId, user.userPrimaryKey)

    //2rd: If targetViewId is systemView. we need to check `view.canGrantAccessToViews` field.
    if (isValidSystemViewId(targetViewId.value)) {
      val canRevokeAccessToSystemViews: Box[List[String]] = view.map(_.canRevokeAccessToViews.getOrElse(Nil))
      canRevokeAccessToSystemViews.getOrElse(Nil).contains(targetViewId.value)
    } else {
      //3rd. if targetViewId is customView, we need to check `view.canGrantAccessToCustomViews` field. 
      view.map(_.allowed_actions.exists(_ == CAN_REVOKE_ACCESS_TO_CUSTOM_VIEWS)).getOrElse(false)
    }
  }
  
  @deprecated("now need bankIdAccountIdViewId and targetViewId explicitly","02-04-2024")
  def canRevokeAccessToView(bankId: BankId, accountId: AccountId, targetViewId : ViewId, user: User, callContext: Option[CallContext]): Boolean = {
    //all the permission this user have for the bankAccount 
    val permission: Box[Permission] = Views.views.vend.permission(BankIdAccountId(bankId, accountId), user)

    //1. If targetViewId is systemView. just compare all the permissions
    if (isValidSystemViewId(targetViewId.value)) {
      val allCanRevokeAccessToSystemViews: List[String] = permission
        .map(_.views.map(_.canRevokeAccessToViews.getOrElse(Nil)).flatten).getOrElse(Nil).distinct

      allCanRevokeAccessToSystemViews.contains(targetViewId.value)
    } else {
      //2. if targetViewId is customView, we only need to check the `canRevokeAccessToCustomViews`. 
      val allCanRevokeAccessToCustomViewsPermissions: List[Boolean] = permission.map(_.views.map(_.allowed_actions.exists( _ ==CAN_REVOKE_ACCESS_TO_CUSTOM_VIEWS))).getOrElse(Nil)

      allCanRevokeAccessToCustomViewsPermissions.contains(true)
    }
  }

  @deprecated("now need bankIdAccountIdViewId and targetViewId explicitly","02-04-2024")
  def canRevokeAccessToAllViews(bankId: BankId, accountId: AccountId, user: User, callContext: Option[CallContext]): Boolean = {

    val permissionBox = Views.views.vend.permission(BankIdAccountId(bankId, accountId), user)

    //Retrieve all views from the 'canRevokeAccessToViews' list within each view from the permission views.
    val allCanRevokeAccessToViews: List[String] = permissionBox.map(_.views.map(_.canRevokeAccessToViews.getOrElse(Nil)).flatten).getOrElse(Nil).distinct

    //All targetViewIds:
    val allTargetViewIds: List[String] = permissionBox.map(_.views.map(_.viewId.value)).getOrElse(Nil).distinct

    val allSystemTargetViewIs: List[String] = allTargetViewIds.filter(isValidSystemViewId)

    val canRevokeAccessToAllSystemTargetViews = allSystemTargetViewIs.forall(allCanRevokeAccessToViews.contains)

    //if allTargetViewIds contains customViewId,we need to check both `canRevokeAccessToCustomViews` and `canRevokeAccessToSystemViews` fields
    if (allTargetViewIds.find(isValidCustomViewId).isDefined) {
      //check if we can revoke all customViews Access
      val allCanRevokeAccessToCustomViewsPermissions: List[Boolean] = permissionBox.map(_.views.map(_.allowed_actions.exists( _ ==CAN_REVOKE_ACCESS_TO_CUSTOM_VIEWS))).getOrElse(Nil)
        
      val canRevokeAccessToAllCustomViews = allCanRevokeAccessToCustomViewsPermissions.contains(true)
      //we need merge both system and custom access
      canRevokeAccessToAllSystemTargetViews && canRevokeAccessToAllCustomViews
    } else if (allTargetViewIds.find(isValidSystemViewId).isDefined) {
      canRevokeAccessToAllSystemTargetViews
    } else {//if both allCanRevokeAccessToViews and allSystemTargetViewIs are empty,
      false
    }
  }

  lazy val loginButtonText = getWebUiPropsValue("webui_login_button_text", "Log In")

  // the follow PartialFunction just delegate one method, in this way will be compiled to a class, in order to trace call whitch connector methods
  private val authenticatedAccessFun: PartialFunction[CallContext, OBPReturnType[Box[User]]] = {
    case x => authenticatedAccess(x)
  }
  private val anonymousAccessFun: PartialFunction[CallContext, OBPReturnType[Box[User]]] = {
    case x => anonymousAccess(x)
  }
  private val applicationAccessFun: PartialFunction[CallContext, Future[(Box[User], Option[CallContext])]] = {
    case x => applicationAccess(x)
  }
  private val checkRolesFun: PartialFunction[String, (String, List[ApiRole], Option[CallContext]) => Future[Box[Unit]]] = {
    case x => NewStyle.function.handleEntitlementsAndScopes(x, _, _, _)
  }
  private val checkBankFun: PartialFunction[BankId, Option[CallContext] => OBPReturnType[Bank]] = {
    case x => NewStyle.function.getBank(x, _)
  }
  private val checkAccountFun: PartialFunction[BankId, (AccountId, Option[CallContext]) => OBPReturnType[BankAccount]] = {
    case x => NewStyle.function.getBankAccount(x, _, _)
  }
  private val checkViewFun: PartialFunction[ViewId, (BankIdAccountId, Option[User], Option[CallContext]) => Future[View]] = {
    case x => ViewNewStyle.checkViewAccessAndReturnView(x, _, _, _)
  }
  private val checkCounterpartyFun: PartialFunction[CounterpartyId, Option[CallContext] => OBPReturnType[CounterpartyTrait]] = {
    case x => NewStyle.function.getCounterpartyByCounterpartyId(x, _)
  }

  // Not ClassPool.getDefault: see DynamicUtil.getClassPool for why the process-wide pool must not
  // be the one the dependency scan appends to.
  private val classPool = {
    val pool = new ClassPool(true)
    // avoid error when call with JDK 1.8:
    // javassist.NotFoundException: code.api.UKOpenBanking.v3_1_0.APIMethods_AccountAccessApi$$anonfun$createAccountAccessConsents$lzycompute$1
    pool.appendClassPath(new LoaderClassPath(Thread.currentThread.getContextClassLoader))
    pool
  }

  private def getClassPool(classLoader: ClassLoader) = {
    import scala.concurrent.duration._
    Caching.memoizeSyncWithImMemory(Some(classLoader.toString()))(DurationInt(30).days) {
      val classPool: ClassPool = new ClassPool(true)
      classPool.appendClassPath(new LoaderClassPath(classLoader))
      classPool
    }
  }

  /**
   * NOTE: MEMORY_USER this ctClass will be cached in ClassPool, it may load too many classes into heap. 
   * according class name, method name and method's signature to get all dependent methods
   * 
   * DependentMethods mean, the method used in the body, eg the following example, 
   * method0's dependentMethods are method1 and method2. 
   * please read `method.instrument(new ExprEditor()`, which will help us to get the dependent methods.
   * 
   * def method0 = {
   *   method1
   *   method2
   * }
   * 
   * def method1 = {}
   * def method2 = {}
   *  eg: the partial function `lazy val createAccountAccessConsents : OBPEndpoint` first method `applicationAccess`, 
   *  please check the applicationAccess method body, here is just first two lines of it:
   * def applicationAccess(cc: CallContext): Future[(Box[User], Option[CallContext])] =
   * getUserAndSessionContextFuture(cc) map { result =>
   *    val url = result._2.map(_.url).getOrElse("None")
   *    .....
   *    
   * 
   * the className is `APIMethods_AccountAccessApi$$anonfun$createAccountAccessConsents$lzycompute$1`
   * methodName is `applicationAccess()`, here is just example, in real compile code it may be mapped to different method
   * signature is `Ljava/lang/Object;)`
   * 
   * than the return value may be (getUserAndSessionContextFuture, ***,***),(map,***,***), (getOrElse,***,***) ......
   *
   * Not gated on SHOW_USED_CONNECTOR_METHODS, deliberately.
   *
   * This reads a method's bytecode and reports what it calls. Of its three callers, two are in
   * DynamicUtil.getDynamicCodeDependentMethods and feed Validation.validateDependency - the gate
   * that refuses user-supplied Scala calling a restricted type - and only the third,
   * getDependentConnectorMethods, is the diagnostic that `show_used_connector_methods` exists for.
   * That one carries the flag itself.
   *
   * With the flag here as well, the security validation was handed an empty list on any deployment
   * that had not turned the diagnostic on - i.e. the default, since the prop defaults to false and
   * SHOW_USED_CONNECTOR_METHODS is a `final val` frozen at class initialisation. The operator
   * switched validation on, it ran, and it passed everything. DynamicCodeDependencyScanTest covers
   * it. `force` is accepted from callers written for the gated version; it changes nothing.
   *
   * `pool` is where the class is looked up. A class compiled at run time lives only in the pool its
   * caller added the bytes to, not in the shared one, so the caller passes that pool.
   */
  def getDependentMethods(className: String, methodName:String, signature: String, force: Boolean = false,
                          pool: ClassPool = classPool): List[(String, String, String)] = {
    val methods = ListBuffer[(String, String, String)]()
    //NOTE: MEMORY_USER this ctClass will be cached in ClassPool, it may load too many classes into heap. 
    //eg:  className == code.api.UKOpenBanking.v3_1_0.APIMethods_AccountAccessApi$$anonfun$createAccountAccessConsents$lzycompute$1
    //     ctClass == javassist.CtClassType@77e1b84c[public final class code.api.UKOpenBanking.v3_1_0.APIMethods_AccountAccessApi$$..........
    val ctClass = pool.get(className)
    //eg:methodName = isDefinedAt, sinature =(Lnet/liftweb/http/Req;)Z
    // method => javassist.CtMethod@c40c7953[public final isDefinedAt (Lnet/liftweb/http/Req;)Z]
    // Constructors and the class initialiser are behaviours too: a field initialiser runs in them.
    val method: javassist.CtBehavior = methodName match {
      case "<init>" => ctClass.getDeclaredConstructors.find(c => !c.isClassInitializer && c.getSignature == signature)
        .getOrElse(throw new javassist.NotFoundException(s"constructor $signature of $className"))
      case "<clinit>" => ctClass.getClassInitializer
      case _ => ctClass.getMethod(methodName, signature)
    }

    //this exprEditor will read the method body line by, if it is a methodCall, we will add it into ListBuffer
    // eg, the following 3 methods all call the `isDefinedAt`, then add all of them into the ListBuffer
    //1 = {Tuple3@11566} (scala.Option,isEmpty,()Z)
    //2 = {Tuple3@11567} (scala.Option,get,()Ljava/lang/Object;)
    //3 = {Tuple3@11568} (scala.Tuple2,_1,()Ljava/lang/Object;)
     // The ExprEditor allows you to define how the method's bytecode should be modified. 
    // You can use methods like insertBefore, insertAfter, replace, etc., to add, modify, 
    // or replace instructions within the method.
    val exprEditor = new ExprEditor() {
      @throws[CannotCompileException]
      override def edit(m: MethodCall): Unit = { //it will be called whenever this method is used..
        val tuple = (m.getClassName, m.getMethodName, m.getSignature)
        methods += tuple
      }
      // `new X(...)` runs X's constructor: recorded so the caller can follow it into classes it scans.
      override def edit(c: javassist.expr.NewExpr): Unit = {
        methods += ((c.getClassName, "<init>", c.getSignature))
      }
    }

    // The instrument method in Javassist is used to instrument or modify the bytecode of a method. 
    // This means you can dynamically insert, replace, or modify instructions in a method during runtime.
    // just need to define your own expreEditor class
    method.instrument(exprEditor)
    
    methods.toList.distinct
  }

  /**
   * NOTE: MEMORY_USER this ctClass will be cached in ClassPool, it may load too many classes into heap. 
   * get all dependent connector method names for an object
   * @param endpoint can be OBPEndpoint or other PartialFunction
   * @return a list of connector method name
   * eg: one endpoint:    
   *         
   */
  private def getDependentConnectorMethods(endpoint: PartialFunction[_, _]): List[String] = 
  if (SHOW_USED_CONNECTOR_METHODS && endpoint != null) {
    val connectorTypeName = classOf[Connector].getName
    val endpointClassName = endpoint.getClass.getName
    // not analyze dynamic code
    //    if(endpointClassName.startsWith("__wrapper$")) {
    //      return Nil
    //    }
    val classPool = this.getClassPool(endpoint.getClass.getClassLoader)

    /**
     * this is a recursive funtion, it will get sub levels obp dependent methods. Please also read @getOneLevelDependentMethods
     * inside the method body, we filter by `ReflectUtils.isObpClass` to find only OBP methods.
     * The comment will take "className = code.api.UKOpenBanking.v3_1_0.APIMethods_AccountAccessApi$$anonfun$createAccountAccessConsents$lzycompute$1" 
     * as an example to explain the whole code.  
     */
    def getObpTrace(clazzName: String, methodName: String, signature: String, exclude: List[(String, String, String)] = Nil): List[(String, String, String)] = {
      import scala.concurrent.duration._
      Caching.memoizeSyncWithImMemory(Some(clazzName + methodName + signature))(DurationInt(30).days) {
        // List:: className->methodName->signature, find all the dependent methods for one 
        val methods = getDependentMethods(clazzName, methodName, signature)

        //this is just filter all the OBP classes.
        val list = methods.distinct.filter(it => ReflectUtils.isObpClass(it._1)).filterNot(exclude.contains)

        list.collect {
          case x@(clazzName, _, _) if clazzName == connectorTypeName => x :: Nil
          case (clazzName, mName, mSignature) if !clazzName.startsWith("__wrapper$") =>
            getObpTrace(clazzName, mName, mSignature, list ::: exclude)
        }.flatten.distinct
      }
    }
    //NOTE: MEMORY_USER this ctClass will be cached in ClassPool, it may load too many classes into heap. 
    //in scala the partialFunction is also treat as a class, we can get it from classPool
    val endpointCtClass = classPool.get(endpointClassName)

    // list of connector method name
    val connectorMethods: Array[String] = for {
      
      // we loop all the declared methods for this endpoint.
      // in scala PartialFunction is also a class, not a method.  it will implicitly convert all method body code to class methods and fields.
      // eg: the following methods are from "className = code.api.UKOpenBanking.v3_1_0.APIMethods_AccountAccessApi$$anonfun$createAccountAccessConsents$lzycompute$1" 
      // you can check the `lazy val createAccountAccessConsents : OBPEndpoint ` PartialFunction method body, the following are the converted methods:
      // then for each method, need to analyse the code line by line, to find the methods it used, this is done by `getObpTrace` 
      //  0 = {CtMethod@11476} "javassist.CtMethod@13d04090[public final applyOrElse (Lnet/liftweb/http/Req;Lscala/Function1;)Ljava/lang/Object;]"
      //  1 = {CtMethod@11477} "javassist.CtMethod@c40c7953[public final isDefinedAt (Lnet/liftweb/http/Req;)Z]"
      //  2 = {CtMethod@11478} "javassist.CtMethod@481fb1f7[public final volatile isDefinedAt (Ljava/lang/Object;)Z]"
      //  3 = {CtMethod@11479} "javassist.CtMethod@f1cb486c[public final volatile applyOrElse (Ljava/lang/Object;Lscala/Function1;)Ljava/lang/Object;]"
      //  4 = {CtMethod@11480} "javassist.CtMethod@e38bb0a8[public static final $anonfun$applyOrElse$2 (Lscala/Tuple2;)Z]"
      //  5 = {CtMethod@11481} "javassist.CtMethod@985bd81f[public static final $anonfun$applyOrElse$5 (Lcode/api/util/CallContext;)Lnet/liftweb/common/Box;]"
      //  6 = {CtMethod@11482} "javassist.CtMethod@dbc18ec8[public static final $anonfun$applyOrElse$6 ()Lnet/liftweb/common/Empty$;]"
      //  7 = {CtMethod@11483} "javassist.CtMethod@584acf1c[public static final $anonfun$applyOrElse$7 (Lcom/openbankproject/commons/model/User;)Lscala/Some;]"
      //  8 = {CtMethod@11484} "javassist.CtMethod@dbc1964a[public static final $anonfun$applyOrElse$8 ()Lscala/None$;]"
      //  9 = {CtMethod@11485} "javassist.CtMethod@efa42fa[public static final $anonfun$applyOrElse$9 (Lscala/Option;)Z]"
      //  10 = {CtMethod@11486} "javassist.CtMethod@dcce4c5e[public static final $anonfun$applyOrElse$10 (Lscala/Option;)Lscala/Tuple2;]"
      //  11 = {CtMethod@11487} "javassist.CtMethod@cec8127a[public static final $anonfun$applyOrElse$12 (Lnet/liftweb/json/JsonAST$JValue;)Lcode/api/UKOpenBanking/v3_1_0/JSONFactory_UKOpenBanking_310$ConsentPostBodyUKV310;]"
      //  12 = {CtMethod@11488} "javassist.CtMethod@d072a654[public static final $anonfun$applyOrElse$16 (Lcode/model/Consumer;)Ljava/lang/String;]"
      //  13 = {CtMethod@11489} "javassist.CtMethod@efd339d2[public static final $anonfun$applyOrElse$15 (Lcode/api/util/CallContext;)Lscala/Option;]"
      //  14 = {CtMethod@11490} "javassist.CtMethod@4f13c6d1[public static final $anonfun$applyOrElse$14 (Lscala/Option;Lscala/Option;Lcode/api/UKOpenBanking/v3_1_0/JSONFactory_UKOpenBanking_310$ConsentPostBodyUKV310;)Lnet/liftweb/common/Box;]"
      //  15 = {CtMethod@11491} "javassist.CtMethod@b9c14cb5[public static final $anonfun$applyOrElse$17 (Lscala/Option;Lnet/liftweb/common/Box;)Lcode/consent/ConsentTrait;]"
      //  16 = {CtMethod@11492} "javassist.CtMethod@1f3dc9c[public static final $anonfun$applyOrElse$18 (Lcode/api/UKOpenBanking/v3_1_0/JSONFactory_UKOpenBanking_310$ConsentPostBodyUKV310;Lscala/Option;Lcode/consent/ConsentTrait;)Lscala/Tuple2;]"
      //  17 = {CtMethod@11493} "javassist.CtMethod@936a98b2[public static final $anonfun$applyOrElse$13 (Lscala/Option;Lscala/Option;Lcode/api/UKOpenBanking/v3_1_0/JSONFactory_UKOpenBanking_310$ConsentPostBodyUKV310;)Lscala/concurrent/Future;]"
      //  18 = {CtMethod@11494} "javassist.CtMethod@8f6fdab0[public static final $anonfun$applyOrElse$11 (Lscala/Option;Lnet/liftweb/json/JsonAST$JValue;Lscala/Tuple2;)Lscala/concurrent/Future;]"
      //  19 = {CtMethod@11495} "javassist.CtMethod@46a5b15a[public static final $anonfun$applyOrElse$4 (Lscala/Option;Lnet/liftweb/json/JsonAST$JValue;Lscala/Tuple2;)Lscala/concurrent/Future;]"
      //  20 = {CtMethod@11496} "javassist.CtMethod@506168ca[public static final $anonfun$applyOrElse$3 (Lnet/liftweb/json/JsonAST$JValue;Lscala/Tuple2;)Lscala/concurrent/Future;]"
      //  21 = {CtMethod@11497} "javassist.CtMethod@ece0dbde[public static final $anonfun$applyOrElse$1 (Lnet/liftweb/json/JsonAST$JValue;Lcode/api/util/CallContext;)Lnet/liftweb/common/Box;]"
      //  22 = {CtMethod@11498} "javassist.CtMethod@81d33197[public static final $anonfun$applyOrElse$9$adapted (Lscala/Option;)Ljava/lang/Object;]"
      //  23 = {CtMethod@11499} "javassist.CtMethod@edb79645[public static final $anonfun$applyOrElse$2$adapted (Lscala/Tuple2;)Ljava/lang/Object;]"
      //  24 = {CtMethod@11500} "javassist.CtMethod@d9d8e876[private static $deserializeLambda$ (Ljava/lang/invoke/SerializedLambda;)Ljava/lang/Object;]"
      endpointDeclaredMethod <- endpointCtClass.getDeclaredMethods
      //for each method, we will try to loop all the sub level methods it used. getObpTrace will return a list, 
      (dependentClazzName, dependentMethodName, _) <- getObpTrace(endpointClassName, endpointDeclaredMethod.getName, endpointDeclaredMethod.getSignature)
      //for the 2rd loop, we will check if it is the connector method,
      if dependentClazzName == connectorTypeName && !dependentMethodName.contains("$default$")
    } yield dependentMethodName

    connectorMethods.toList.distinct
  }
  else{
    Nil
  }

  case class EndpointInfo(name: String, version: String)

  /**
   * key: connector method name, prefix with "obp."
   * value: dependent endpoint information list.
   * this is used by MessageDoc
   */
  // Thread-safe concurrent map: populated during startup scanning and read on the resource-docs
  // path. TrieMap keeps the mutable.Map API (getOrElse/put) while being safe under concurrent access.
  val connectorToEndpoint = scala.collection.concurrent.TrieMap[String, List[EndpointInfo]]()

  private def addEndpointInfos(connectorMethods: List[String], partialFunctionName: String, apiVersion: ScannedApiVersion) = {
    val endpointInfo = EndpointInfo(partialFunctionName, apiVersion.fullyQualifiedVersion)
    connectorMethods.foreach(method => {
      val infos = connectorToEndpoint.getOrElse(method, Nil)
      val newInfos: List[EndpointInfo] = infos ?+ endpointInfo
      connectorToEndpoint.put(method, newInfos)
    })
  }

  val glossaryDocsRequireRole = APIUtil.getPropsAsBoolValue("glossary_requires_role", false)

  def grantDefaultEntitlementsToNewUser(userId: String) ={
    /**
     *
     * The props are following:
     * entitlement_list_1=[CanGetConfig, CanCreateAccount]
     * new_user_entitlement_list=entitlement_list_1
     *
     * defaultEntitlements will get the role from new_user_entitlement_list--> entitlement_list_1--> [CanGetConfig, CanCreateAccount]
     */
    val defaultEntitlements = APIUtil.getPropsValue(APIUtil.getPropsValue("new_user_entitlement_list","")).getOrElse("").replace("[", "").replace("]", "").split(",").toList.filter(_.nonEmpty).map(_.trim)

    try{
      defaultEntitlements.map(ApiRole.valueOf(_).toString()).map(Entitlement.entitlement.vend.addEntitlement("", userId, _))
    } catch {
      case e: Throwable => logger.error(s"Please check props `new_user_entitlement_list`, ${e.getMessage}. your props value is ($defaultEntitlements)")
    }

  }

  def firstCharToLowerCase(str: String): String = {
    if (str == null || str.length == 0) return ""
    if (str.length == 1) return str.toLowerCase
    str.substring(0, 1).toLowerCase + str.substring(1)
  }

  val currentYear = Calendar.getInstance.get(Calendar.YEAR).toString

  /**
   * validate whether current request's auth type is legal
   * @param operationId
   * @param callContext
   * @return Full(errorResponse) if validate fail
   */
  def validateAuthType(operationId: String, callContext: CallContext): Box[JsonResponse] = {
    val authType = callContext.authType
    if (authType == AuthenticationType.Anonymous) {
      Empty
    } else {
      AuthenticationTypeValidationProvider.validationProvider.vend.getByOperationId(operationId) match {
        case Full(v) if !v.authTypes.contains(callContext.authType)=>
          import org.json4s.JsonDSL._
          val errorMsg = s"""$AuthenticationTypeIllegal allowed authentication types: ${v.authTypes.mkString("[", ", ", "]")}, current request auth type: $authType"""
          val errorCode = 400
          val errorResponse = ("code", errorCode) ~ ("message", errorMsg)
          val jsonResponse = JsonResponse(errorResponse, errorCode)
          // add correlatedId to header
          val newHeader = (ResponseHeader.`Correlation-Id` -> callContext.correlationId) :: jsonResponse.headers
          Some(jsonResponse.copy(headers = newHeader))
        case _ => Empty
      }
    }
  }
  /**
   * validate whether current request's query parameters
   * @param operationId
   * @param callContext
   * @return Full(errorResponse) if validate fail
   */
  def validateQueryParams(operationId: String, callContext: CallContext): Box[JsonResponse] = {
    val queryString: String =  if (callContext.url.contains("?")) callContext.url.split("\\?",2)(1) else "" 
    val queryParams: Array[String] = queryString.split("&").map(_.split("=")(0))
    val queryParamsGrouped: Map[String, Array[String]] = queryParams.groupBy(x => x)
    queryParamsGrouped.toList.forall(_._2.size == 1) match {
      case true => Empty
      case false => 
        Box.tryo(
          createErrorJsonResponse(s"${ErrorMessages.DuplicateQueryParameters}", 400, callContext.correlationId)
        )
    }
  }
  /**
   * validate whether current request's header keys
   * @param operationId
   * @param callContext
   * @return Full(errorResponse) if validate fail
   */
  def validateRequestHeadersKeys(operationId: String, callContext: CallContext): Box[JsonResponse] = {
    val headerKeysGrouped: Map[String, List[HTTPParam]] = RequestHeadersUtil.groupByName(callContext.requestHeaders)
    headerKeysGrouped.toList.forall(_._2.size == 1) match {
      case true => Empty
      case false => 
        Box.tryo(
          createErrorJsonResponse(s"${ErrorMessages.DuplicateHeaderKeys}", 400, callContext.correlationId)
        )
    }
  }

  def createErrorJsonResponse(errorMsg: String, errorCode: Int, correlationId: String): JsonResponse = {
    import org.json4s.JsonDSL._
    val errorResponse = ("code", errorCode) ~ ("message", errorMsg)
    val jsonResponse = JsonResponse(errorResponse, errorCode).asInstanceOf[JsonResponse]
    // add correlatedId to header
    val newHeader = (ResponseHeader.`Correlation-Id` -> correlationId) :: jsonResponse.headers
    jsonResponse.copy(headers = newHeader)
  }

  object JsonResponseExtractor {
    def unapply(jsonResponse: JsonResponse): Option[(String, Int)] = jsonResponse match {
      case JsonResponse(bodyJson, _, _, code) =>
        val responseBody = com.openbankproject.commons.util.JsonAliases.compactRender(bodyJson)
        (parse(responseBody) \ "message") match {
          case JString(message) =>
            Some(message -> code)
          case _ => Some(responseBody -> code)
        }
    }
  }



  val afterAuthenticateInterceptResult: (Option[CallContext], String) => Box[JsonResponse] = getInterceptResult(afterAuthenticateInterceptors)

  val beforeAuthenticateInterceptResult: (Option[CallContext], String) => Box[JsonResponse] = getInterceptResult(beforeAuthenticateInterceptors)

  private def getInterceptResult(interceptors: List[PartialFunction[(Option[CallContext], String), Box[JsonResponse]]])
                                (callContext: Option[CallContext], operationId: String): Box[JsonResponse] = {
    var jsonResponse:Box[JsonResponse] = Empty
    // why not use collectFirst method? because the parameter is PartialFunction, it will calculate twice
    breakable {
      interceptors.foreach(fun => {
        if(fun.isDefinedAt(callContext, operationId)) {
          val maybeResponse = fun(callContext, operationId)
          if(maybeResponse.isDefined) {
            jsonResponse = maybeResponse
            break()
          }
        }
      })
    }
    jsonResponse
  }

  private val isEnabledForceError = APIUtil.getPropsAsBoolValue("enable.force_error", false)

  /**
   * is Force-Error enabled or not, because test mode need modify this props, the Test mode read from Props every time
   * @return
   */
  private def enableForceError = Props.mode match {
    case Props.RunModes.Test =>
      APIUtil.getPropsAsBoolValue("enable.force_error", false)
    case _ => isEnabledForceError
  }

  val beforeAuthenticateInterceptors: List[PartialFunction[(Option[CallContext], String), Box[JsonResponse]]] = List(
    // add interceptor functions one by one.
    // validate auth type
    {
      case (Some(callContext), operationId) => validateAuthType(operationId, callContext)
    },
    // validate query params
    {
      case (Some(callContext), operationId) => validateQueryParams(operationId, callContext)
    },
    // validate request header keys
    {
      case (Some(callContext), operationId) => validateRequestHeadersKeys(operationId, callContext)
    }
  )

  private val afterAuthenticateInterceptors: List[PartialFunction[(Option[CallContext], String), Box[JsonResponse]]] = List(
    // add interceptor functions one by one.
    {// process force error
      case (Some(callContext), operationId) if enableForceError =>
        val requestHeaders = callContext.requestHeaders

        val forceError = requestHeaders.collectFirst {
          case header @ HTTPParam(_, value::_) if RequestHeadersUtil.isNamed(header, "Force-Error") => value
        }
        val responseCode = requestHeaders.collectFirst {
          case header @ HTTPParam(_, value::_) if RequestHeadersUtil.isNamed(header, "Response-Code") => value
        }

        if(forceError.isEmpty) {
          Empty
        } else {

          val errorName = forceError.get // not empty: checked above
          val errorNamePrefix = if(errorName.endsWith(":")) errorName else errorName + ":"
          val correlationId = callContext.correlationId
          val resourceDoc = callContext.resourceDocument
          Box tryo {
            if(!ErrorMessages.isValidName(errorName)) {
              createErrorJsonResponse(s"$ForceErrorInvalid Force-Error value not correct: $errorName", 400, correlationId)
            } else if (responseCode.exists(it => !StringUtils.isNumeric(it))){ // Response-Code is not number
              createErrorJsonResponse(s"$ForceErrorInvalid Response-Code value not correct: ${responseCode.orNull}", 400, correlationId)
            } else if(resourceDoc.isDefined && !resourceDoc.exists(_.errorResponseBodies.exists(_.startsWith(errorNamePrefix)))) {
              createErrorJsonResponse(s"$ForceErrorInvalid Invalid Force Error Code: $errorName", 400, correlationId)
            } else {
              ErrorMessages.getValueMatches(_.startsWith(errorNamePrefix)) match {
                case Some(errorValue) =>
                  val statusCode = responseCode.map(_.toInt).getOrElse(ErrorMessages.getCode(errorValue))
                  createErrorJsonResponse(errorValue, statusCode, correlationId)
                case None =>
                  createErrorJsonResponse(s"$ForceErrorInvalid Invalid Force Error Code: $errorName", 400, correlationId)
              }
            }
          }
        }
    },
    { // validate with json-schema
      case (cc@Some(callContext), operationId) =>
        // validate request payload with json-schema
        JsonSchemaUtil.validateRequest(cc)(operationId) match {
          case Some(errorMsg) =>
            Box tryo (
              createErrorJsonResponse(s"${ErrorMessages.InvalidRequestPayload} $errorMsg", 400, callContext.correlationId)
              )
          case _ => Empty
        }
    }
  )

  // Empty segments are dropped so that "unset" really means "no alias". Without the filter an
  // absent prop yields List("") -- "".split("/") returns Array(""), not an empty array -- which is
  // nonEmpty, so every `if (berlinGroupV13AliasPath.nonEmpty)` guard downstream took its ACTIVE
  // branch on a default instance: Http4sBGv13Alias published 55 docs stamped with the degenerate
  // version ScannedApiVersion("", "", ""), whose operation ids came out as `BG-<name>`, and its
  // route bridge matched on the prefix "/" (every path) only to fall through again.
  val berlinGroupV13AliasPath =
    APIUtil.getPropsValue("berlin_group_v1_3_alias_path","").split("/").toList.map(_.trim).filter(_.nonEmpty)

  val getAtmsIsPublic = APIUtil.getPropsAsBoolValue("apiOptions.getAtmsIsPublic", true)

  val emailDomainToSpaceMappings: List[EmailDomainToSpaceMapping] = {
    def extractor(str: String) = try {
      val emailToSpaceMappings =  json.parse(str).extract[List[EmailDomainToSpaceMapping]]
      //The props value can be parse to JNothing.
      if(str.nonEmpty && emailToSpaceMappings == Nil) 
        throw new RuntimeException("props [email_domain_to_space_mappings] parse -> extract to Nil!")
      else
        emailToSpaceMappings
    } catch {
      case e: Throwable => // error handling, found wrong props value as early as possible.
        this.logger.error(s"props [email_domain_to_space_mappings] value is invalid, it should be the class($EmailDomainToSpaceMapping) json format, current value is $str ." );
        throw e;
    }

    APIUtil.getPropsValue("email_domain_to_space_mappings").map(extractor).getOrElse(Nil)
  }

  /**
   * The Consumers the ASPSP declares to be its own SCA front end.
   *
   * Read from `sca_front_end_consumer_ids`. The Berlin-Group-specific key this started life as is
   * still honoured, so an instance already configured for the Berlin Group redirect flow keeps
   * working without being edited.
   *
   * Empty by default, which is what makes every use of it a no-op unless an ASPSP opts in.
   * Read on each use, like the other props, so a change to them is seen without a restart.
   */
  def scaFrontEndConsumerIds: List[String] = {
    def read(key: String) = APIUtil.getPropsValue(key)
      .map(_.split(",").toList.map(_.trim).filter(_.nonEmpty))
      .getOrElse(Nil)
    (read("sca_front_end_consumer_ids") ++ read("berlin_group_sca_front_end_consumer_ids")).distinct
  }

  val skipConsentScaForConsumerIdPairs: List[ConsumerIdPair] = {
    def extractor(str: String) = try {
      val consumerIdPair =  json.parse(str).extract[List[ConsumerIdPair]]
      //The props value can be parsed to JNothing.
      if(str.nonEmpty && consumerIdPair == Nil) 
        throw new RuntimeException("props [skip_consent_sca_for_consumer_id_pairs] parse -> extract to Nil!")
      else
        consumerIdPair
    } catch {
      case e: Throwable => // error handling, found wrong props value as early as possible.
        this.logger.error(s"props [skip_consent_sca_for_consumer_id_pairs] value is invalid, it should be the class($ConsumerIdPair) json format, current value is $str ." );
        throw e;
    }

    APIUtil.getPropsValue("skip_consent_sca_for_consumer_id_pairs").map(extractor).getOrElse(Nil)
  }

  val emailDomainToEntitlementMappings: List[EmailDomainToEntitlementMapping] = {
    def extractor(str: String) = try {
      val emailDomainToEntitlementMappings =  json.parse(str).extract[List[EmailDomainToEntitlementMapping]]
      //The props value can be parse to JNothing.
      if(str.nonEmpty && emailDomainToEntitlementMappings == Nil)
        throw new RuntimeException("props [email_domain_to_entitlement_mappings] parse -> extract to Nil!")
      else
        emailDomainToEntitlementMappings
    } catch {
      case e: Throwable => // error handling, found wrong props value as early as possible.
        this.logger.error(s"props [email_domain_to_entitlement_mappings] value is invalid, it should be the class($EmailDomainToEntitlementMapping) json format, current value is $str ." );
        throw e;
    }

    APIUtil.getPropsValue("email_domain_to_entitlement_mappings").map(extractor).getOrElse(Nil)
  }

  val getProductsIsPublic = APIUtil.getPropsAsBoolValue("apiOptions.getProductsIsPublic", true)
  val getApiProductsIsPublic = APIUtil.getPropsAsBoolValue("apiOptions.getApiProductsIsPublic", true)

  val createProductEntitlements = canCreateProduct :: canCreateProductAtAnyBank ::  Nil
  
  val createProductEntitlementsRequiredText = UserHasMissingRoles + createProductEntitlements.mkString(" or ")
  
  val createAtmEntitlements = canCreateAtm :: canCreateAtmAtAnyBank ::  Nil
  
  val createAtmEntitlementsRequiredText = UserHasMissingRoles + createAtmEntitlements.mkString(" or ")

  val productHiearchyAndCollectionNote =
    """
      |
      |Product hiearchy vs Product Collections:
      |
      |* You can define a hierarchy of products - so that a child Product inherits attributes of its parent Product -  using the parent_product_code in Product.
      |
      |* You can define a collection (also known as baskets or buckets) of products using Product Collections.
      |
      """.stripMargin

  val transactionRequestChallengeTtl = APIUtil.getPropsAsLongValue("transactionRequest.challenge.ttl.seconds", 600)
  val userAuthContextUpdateRequestChallengeTtl = APIUtil.getPropsAsLongValue("userAuthContextUpdateRequest.challenge.ttl.seconds", 600)
  
  val obpErrorMessageCodeRegex = "^(OBP-\\d+)"
  
  //eg: UserHasMissingRoles = "OBP-20006: User is missing one or more roles:" -->
  //  errorCode = "OBP-20006:"
  // So far we support the i180n, we need to separate the errorCode and errorBody 
  def extractErrorMessageCode (errorMessage: String) = {
    val regex = obpErrorMessageCodeRegex.r
    regex.findFirstIn(errorMessage).mkString
  }
  //eg: UserHasMissingRoles = "OBP-20006: User is missing one or more roles:" -->
  //  errorBody = " User is missing one or more roles:"
  // So far we support the i180n, we need to separate the errorCode and errorBody 
  def extractErrorMessageBody(errorMessage: String) = {
    
    errorMessage.replaceFirst(obpErrorMessageCodeRegex,"")
  }
  
  val allowedAnswerTransactionRequestChallengeAttempts = APIUtil.getPropsAsIntValue("answer_transactionRequest_challenge_allowed_attempts").openOr(3)
  
  // Delegates to ResourceDocRegistry, the single source of truth shared with the per-version
  // resource-docs dispatcher (ResourceDocsAPIMethods.getResourceDocsList) -- see that object's
  // doc comment for why the two used to drift and how deriving both from one registry fixes it.
  // Kept under this name so existing call sites (Http4s400, Http4s600, JSONFactory6.0.0, ...)
  // don't need to move.
  lazy val allStaticResourceDocs: List[ResourceDoc] = ResourceDocRegistry.allStaticResourceDocs

  def allDynamicResourceDocs= (DynamicEntityHelper.doc ++ DynamicEndpointHelper.doc ++ DynamicEndpoints.dynamicResourceDocs).toList

  /**
   * This function says whether a dynamic ResourceDoc belongs to one space, which is what the bank
   * level resource-docs endpoints (/banks/BANK_ID/resource-docs/...) list.
   *
   * A space is a bank id, or Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID ("SYS") for the system
   * space. Dynamic docs record the system space as belonging to no bank at all (createdByBankId is
   * None), so SYS matches those docs as well as any doc that names SYS explicitly.
   */
  def dynamicResourceDocBelongsToSpace(doc: ResourceDoc, space: String): Boolean =
    doc.createdByBankId.filter(_.nonEmpty) match {
      case None         => space == DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID
      case Some(bankId) => bankId == space
    }

  /**
   * The dynamic docs a versioned resource-docs listing shows. v7.0.0 documents Dynamic Entity records at
   * their v7.0.0 URLs (/obp/v7.0.0/banks/BANK_ID/dynamic-entities/...); every other version at the
   * unversioned /obp/dynamic-entity/... URLs, as [[allDynamicResourceDocs]] does.
   */
  def allDynamicResourceDocsIn(requestedApiVersion: ScannedApiVersion): List[ResourceDoc] =
    if (requestedApiVersion == ApiVersion.v7_0_0)
      (DynamicEntityHelper.v700Doc ++ DynamicEndpointHelper.doc ++ DynamicEndpoints.dynamicResourceDocs).toList
    else allDynamicResourceDocs
  
  def getAllResourceDocs = allStaticResourceDocs ++ allDynamicResourceDocs

  /**
   * @param userAuthContexts
   * {
      "key": "BANK_ID::::CUSTOMER_NUMBER",
      "value": "gh.29.uk::::1907911253"
      }
  
      {
        "key": "BANK_ID::::CUSTOMER_NUMBER",
        "value": "gh.28.uk::::1907911252"
      }
   * @return
   * 
   * ==> Set(("gh.29.uk","1907911253"),("gh.28.uk","1907911252"))
   */
  def getBankIdAccountIdPairsFromUserAuthContexts(userAuthContexts: List[UserAuthContext]): Set[(String, String)] = userAuthContexts
    .filter(_.key.trim.equalsIgnoreCase("BANK_ID::::CUSTOMER_NUMBER"))
    .map(_.value)
    .map(_.split("::::"))
    .filter(_.length == 2)
    .map(a =>(a.apply(0),a.apply(1))).toSet

  /**
   * We support the `::::` as the delimiter in UserAuthContext, so we need a guard for it.
   * @param value
   * @return
   */
  def `checkIfContains::::` (value: String) = value.contains("::::")

  val expectedOpenFuturesPerService = APIUtil.getPropsAsIntValue("expectedOpenFuturesPerService", 100)
  def getBackOffFactor (openFutures: Int) = openFutures match {
    case x if x < expectedOpenFuturesPerService*1 => 1 // i.e. every call will get passed through
    case x if x < expectedOpenFuturesPerService*2  => 2
    case x if x < expectedOpenFuturesPerService*3  => 4
    case x if x < expectedOpenFuturesPerService*4  => 8
    case x if x < expectedOpenFuturesPerService*5  => 16
    case x if x < expectedOpenFuturesPerService*6  => 32
    case x if x < expectedOpenFuturesPerService*7  => 64
    case x if x < expectedOpenFuturesPerService*8  => 128
    case x if x < expectedOpenFuturesPerService*9  => 256
    case _ => 1024 // the default, catch-all
  }
  
  type serviceNameOpenCallsCounterInt = Int
  type serviceNameCounterInt = Int
  val serviceNameCountersMap = new ConcurrentHashMap[String, (serviceNameCounterInt, serviceNameOpenCallsCounterInt)]
  
  def canOpenFuture(serviceName :String) = {
    val (serviceNameCounter, serviceNameOpenFuturesCounter) = serviceNameCountersMap.getOrDefault(serviceName,(0,0))
    //eg: 
    //1%1 == 0
    //2%1 == 0
    //3%1 == 0
    //
    //1%2 == 1
    //2%2 == 0
    //3%2 == 1
    //4%2 == 0
    //
    //1%4 == 1
    //2%4 == 2
    //3%4 == 3
    //4%4 == 0
    
    serviceNameCounter % getBackOffFactor(serviceNameOpenFuturesCounter) == 0
  }

  def incrementFutureCounter(serviceName:String) = {
    // Atomically increment both the total-call counter and the open-futures counter for this
    // service. ConcurrentHashMap.compute holds the segment lock for the entire lambda, so the
    // read-modify-write is a single atomic step — no lost updates under concurrent callers.
    // totalCallCount  : ever-increasing; used by canOpenFuture for back-off modulo arithmetic.
    // openFuturesCount: tracks how many futures are currently in-flight for this service.
    val (serviceNameCounterLatest, serviceNameOpenFuturesCounterLatest) =
      serviceNameCountersMap.compute(serviceName, (_, old) => {
        val (totalCallCount, openFuturesCount) = if (old == null) (0, 0) else old
        (totalCallCount + 1, openFuturesCount + 1)
      })

    if(serviceNameOpenFuturesCounterLatest>=expectedOpenFuturesPerService) {
      logger.warn(s"WARNING! incrementFutureCounter says: serviceName is $serviceName, serviceNameOpenFuturesCounterLatest is ${serviceNameOpenFuturesCounterLatest}, which is over expectedOpenFuturesPerService($expectedOpenFuturesPerService)")
    }
    logger.debug(s"For your information: incrementFutureCounter says: serviceName is $serviceName, serviceNameCounterLatest is ${serviceNameCounterLatest}, serviceNameOpenFuturesCounterLatest is ${serviceNameOpenFuturesCounterLatest}")
  }

  def decrementFutureCounter(serviceName:String) = {
    // Atomically decrement only the open-futures counter; totalCallCount is left unchanged
    // because it reflects the cumulative number of calls ever started, not the current load.
    // The null-guard initialises to (0, 1) and subtracts 1 → (0, 0), which is the safe
    // no-op fallback if decrement is somehow called before any increment.
    // An entry with no open futures is removed. The name can contain a bank id that a caller sent, so
    // keeping every name ever seen would let the map grow without limit.
    val latest = serviceNameCountersMap.compute(serviceName, (_, old) => {
        val (totalCallCount, openFuturesCount) = if (old == null) (0, 1) else old
        if (openFuturesCount <= 1) null else (totalCallCount, openFuturesCount - 1)
      })
    val (serviceNameCounterLatest, serviceNameOpenFuturesCounterLatest) = if (latest == null) (0, 0) else latest
    logger.debug(s"decrementFutureCounter says: serviceName is $serviceName, serviceNameCounterLatest is $serviceNameCounterLatest, serviceNameOpenFuturesCounterLatest is ${serviceNameOpenFuturesCounterLatest}")
  }

  val driver =
    Props.mode match {
      case Props.RunModes.Production | Props.RunModes.Staging | Props.RunModes.Development => APIUtil.getPropsValue("db.driver") openOr "org.h2.Driver"
      case Props.RunModes.Test => APIUtil.getPropsValue("db.driver") openOr "org.h2.Driver"
      case _ => "org.h2.Driver"
    }
    
  val vendor =
    Props.mode match {
      case Props.RunModes.Production | Props.RunModes.Staging | Props.RunModes.Development =>
        new CustomDBVendor(driver,
          APIUtil.getPropsValue("db.url") openOr h2DatabaseDefaultUrlValue,
          APIUtil.getPropsValue("db.user"), APIUtil.getPropsValue("db.password"))
      case Props.RunModes.Test =>
        new CustomDBVendor(
          driver,
          APIUtil.getPropsValue("db.url") openOr Constant.h2DatabaseDefaultUrlValue,
          APIUtil.getPropsValue("db.user").orElse(Empty),
          APIUtil.getPropsValue("db.password").orElse(Empty)
        )
      case _ =>
        new CustomDBVendor(
          driver,
          h2DatabaseDefaultUrlValue,
          Empty, Empty)
    }
    
  def getAllObpIdKeyValuePairs(json: JValue): List[(String, String)] = {
    //    all the OBP ids:
    json
      .filterField {
        case JField(n, v) =>
          (n == "id" || n == "user_id" || n == "bank_id" || n == "account_id" || n == "customer_id"
            || n == "branch_id" || n == "atm_id" || n == "transaction_id" || n == "transaction_request_id"
            || n == "card_id"|| n == "view_id")&&v.isInstanceOf[JString]}
      .map(
        jField => (jField.name, jField.value.asInstanceOf[JString].s)
      )
  }

  /**
   * The cache key of a rendered documentation response. The filters are a [[ResourceDocFilters]],
   * never raw request values: that type can only be built sorted, de-duplicated and (for ResourceDoc
   * listings) limited to values some ResourceDoc carries, so a caller cannot multiply cache entries
   * by varying the filters. The key text keeps its earlier shape.
   */
  def createResourceDocCacheKey(
    bankId : Option[String],
    requestedApiVersionString: String,
    filters: ResourceDocFilters,
    locale: Option[String],
    contentParam: Option[ContentParam],
    apiCollectionIdParam: Option[String],
    isVersion4OrHigher: Option[Boolean]
  ) = s"requestedApiVersionString:$requestedApiVersionString-bankId:$bankId-tags:${filters.tags}-partialFunctions:${filters.functions}-locale:${locale.toString}" +
    // The Glossary version belongs in the key: endpoint descriptions embed Glossary text, so a
    // Dynamic Glossary Item that overrides a static one must not stay masked by a cached document
    // for the rest of the resource-doc / swagger TTL. Reading it is an in-memory lookup that
    // re-checks the Dynamic Glossary Items every ten minutes and the glossary cache namespace every ten seconds.
    s"-contentParam:$contentParam-apiCollectionIdParam:$apiCollectionIdParam-isVersion4OrHigher:$isVersion4OrHigher-glossary:${Glossary.glossaryVersionForCacheKey}".intern()

  def getUserLacksRevokePermissionErrorMessage(sourceViewId: ViewId, targetViewId: ViewId) = 
    if (isValidSystemViewId(targetViewId.value))
      UserLacksPermissionCanRevokeAccessToSystemViewForTargetAccount + s"Current source viewId(${sourceViewId.value}) and target viewId (${targetViewId.value})"
    else
      UserLacksPermissionCanRevokeAccessToCustomViewForTargetAccount + s"Current source viewId(${sourceViewId.value}) and target viewId (${targetViewId.value})"

  def getUserLacksGrantPermissionErrorMessage(sourceViewId: ViewId, targetViewId: ViewId) = 
    if (isValidSystemViewId(targetViewId.value))
      UserLacksPermissionCanGrantAccessToSystemViewForTargetAccount + s"Current source viewId(${sourceViewId.value}) and target viewId (${targetViewId.value})"
    else
      UserLacksPermissionCanGrantAccessToCustomViewForTargetAccount + s"Current source viewId(${sourceViewId.value}) and target viewId (${targetViewId.value})"


  
}

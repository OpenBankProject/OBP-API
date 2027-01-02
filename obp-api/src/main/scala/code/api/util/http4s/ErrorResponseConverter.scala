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

package code.api.util.http4s

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import cats.effect._
import code.api.APIFailureNewStyle
import code.api.JsonResponseException
import code.api.berlin.group.ConstantsBG
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{ErrorMessageBG, ErrorMessagesBG}
import code.api.util.APIUtil.JsonResponseExtractor
import code.api.util.BerlinGroupError
import code.api.util.ErrorMessages._
import code.api.util.{CallContext, CallContextLight}
import net.liftweb.common.{Failure => LiftFailure}
import com.openbankproject.commons.util.JsonAliases.parse
import org.json4s.Extraction
import com.openbankproject.commons.util.JsonAliases.compactRender
import org.json4s.JsonDSL._
import org.http4s._
import org.http4s.headers.`Content-Type`
import org.typelevel.ci.CIString
import org.slf4j.LoggerFactory

/**
 * Converts OBP errors to http4s Response[IO].
 * 
 * Handles:
 * - APIFailureNewStyle (structured errors with code and message)
 * - Box Failure (Lift framework errors)
 * - Unknown exceptions
 * 
 * All responses include:
 * - JSON body with code and message
 * - Correlation-Id header for request tracing
 * - Appropriate HTTP status code
 */
object ErrorResponseConverter {
  import org.json4s.Formats
  import code.api.util.CustomJsonFormats

  private val logger = LoggerFactory.getLogger(getClass)
  implicit val formats: Formats = CustomJsonFormats.formats
  private val jsonContentType: `Content-Type` = `Content-Type`(MediaType.application.json)

  /**
   * Correlation-Id plus the CallContext-derived headers of APIUtil.getHeadersNewStyle
   * (X-Rate-Limit-*, GatewayLogin, mirrored and echoed request headers, ...). The failure's own
   * CallContextLight is preferred when it carries one: a 429 from RateLimitingUtil.underCallLimits
   * stamps the exhausted limit and its reset time there, while the CallContext the middleware still
   * holds predates the rate-limit check.
   */
  private def withResponseHeaders(response: Response[IO], callContext: CallContext, callContextLight: Option[CallContextLight]): Response[IO] = {
    val withCorrelationId = response.putHeaders(Header.Raw(CIString("Correlation-Id"), callContext.correlationId))
    code.api.util.APIUtil.getHeadersNewStyle(Some(callContextLight.getOrElse(callContext.toLight))).list.foldLeft(withCorrelationId) {
      case (r, (name, value)) => r.putHeaders(Header.Raw(CIString(name), value))
    }
  }

  private val obpErrorCodePrefix = "^OBP-\\d{5}: ".r

  private def tryExtractApiFailureFromExceptionMessage(error: Throwable): Option[APIFailureNewStyle] = {
    val msg = Option(error.getMessage).getOrElse("").trim
    if (msg.startsWith("{") && msg.contains("\"failCode\"") && msg.contains("\"failMsg\"")) {
      try {
        val jsonValue = parse(msg)
        val failCode  = (jsonValue \ "failCode").extractAs[Int]
        val failMsg   = (jsonValue \ "failMsg").extractAs[String]
        Some(APIFailureNewStyle(failMsg, failCode, (jsonValue \ "callContextLight").extractOptAs[CallContextLight]))
      } catch {
        case _: Throwable => None
      }
    } else if (obpErrorCodePrefix.findFirstIn(msg).isDefined) {
      // Plain Exception("OBP-XXXXX: ...") thrown by fullBoxOrException(Failure(msg)) — Lift treats these as 400.
      Some(APIFailureNewStyle(msg, 400))
    } else {
      None
    }
  }

  /**
   * The message of the OBP failure an exception carries (the JSON of an APIFailureNewStyle or an
   * "OBP-XXXXX: ..." message, as thrown by APIUtil.fullBoxOrException), or None when it carries none.
   */
  def apiFailureMessage(error: Throwable): Option[String] =
    tryExtractApiFailureFromExceptionMessage(error).map(_.failMsg)

  /**
   * OBP standard error response format.
   */
  case class OBPErrorResponse(
    code: Int,
    message: String
  )

  /**
   * Convert error response to JSON string using Lift JSON.
   */
  private def toJsonString(error: OBPErrorResponse): String = {
    val json = ("code" -> error.code) ~ ("message" -> error.message)
    compactRender(json)
  }

  private def isBerlinGroupRequest(callContext: CallContext): Boolean =
    callContext.url.contains(ConstantsBG.berlinGroupVersion1.urlPrefix)

  /** Mirror the BG error body from APIUtil.failedJsonResponse for http4s paths. */
  private def toBgErrorBody(statusCode: Int, message: String, callContext: CallContext): String = {
    val pathOpt = Some(callContext.url)
    val codeText = BerlinGroupError.translateToBerlinGroupError(statusCode.toString, message)
    val errBg = ErrorMessagesBG(tppMessages = List(ErrorMessageBG(category = "ERROR", code = codeText, path = pathOpt,
      text = BerlinGroupError.withoutBackendDetails(message))))
    compactRender(Extraction.decompose(errBg))
  }
  
  /**
   * Convert any error to http4s Response[IO].
   */
  def toHttp4sResponse(error: Throwable, callContext: CallContext): IO[Response[IO]] = {
    error match {
      // APIFailureNewStyle is a plain case class (not a Throwable subtype) - callers never throw
      // it directly, they throw new Exception(<its JSON encoding>) (see
      // APIUtil.fullBoxOrException), which the case _ branch below recovers via
      // tryExtractApiFailureFromExceptionMessage. This case could never match; Scala 3's stricter
      // reachability checking (unlike Scala 2's) treats that as a hard error rather than a warning.
      case JsonResponseException(jsonResponse) =>
        // Force-Error / JSON-schema validation (APIUtil.afterAuthenticateInterceptResult, applied
        // inside the auth/session-context chain) and dynamic-resource-doc permission errors
        // (NewStyle) are raised as JsonResponseException carrying a Lift JsonResponse. Lift's
        // OBPRestHelper catches these and returns the embedded response; mirror that here using
        // the JsonResponse's own status code (no OBP-prefix remapping).
        jsonResponse match {
          case JsonResponseExtractor(message, code) => jsonErrorResponse(code, message, callContext)
          case _                                    => unknownErrorToResponse(error, callContext)
        }
      case _ =>
        tryExtractApiFailureFromExceptionMessage(error) match {
          case Some(apiFailure) => apiFailureToResponse(apiFailure, callContext)
          case None => unknownErrorToResponse(error, callContext)
        }
    }
  }

  /** Build a JSON error response using the supplied status code verbatim (used for
   *  JsonResponseException, whose embedded JsonResponse already carries the final code). */
  private def jsonErrorResponse(code: Int, message: String, callContext: CallContext): IO[Response[IO]] = {
    val body = if (isBerlinGroupRequest(callContext)) toBgErrorBody(code, message, callContext)
               else toJsonString(OBPErrorResponse(code, message))
    val status = org.http4s.Status.fromInt(code).getOrElse(org.http4s.Status.BadRequest)
    IO.pure(withResponseHeaders(Response[IO](status).withEntity(body).withContentType(jsonContentType), callContext, None))
  }
  
  /** Old-style versions keep raw 400 codes — they never promote to 403/401/etc.
   *  Mirrors the same set used in ResourceDocMiddleware.authenticate.
   */
  private val oldStyleShortVersions = Set("v1.2.1", "v1.3.0", "v1.4.0", "v2.0.0")

  /**
   * Translate a 400 default with an OBP-prefixed message to the canonical status
   * Lift assigns (403 for role/view-access codes, 401 for auth codes, etc.) via
   * ErrorMessages.getCodeByOBPPrefix. Leaves non-400 failCodes (caller set
   * status explicitly) untouched. Old-style versions (v1.x, v2.0.0) keep the
   * 400 — they return 400 for every error per the long-standing OBP convention.
   */
  private def resolveStatusCode(failCode: Int, failMsg: String, callContext: CallContext): Int =
    if (failCode == 400 && !oldStyleShortVersions.contains(callContext.implementedInVersion))
      code.api.util.ErrorMessages.getCodeByOBPPrefix(failMsg)
    else failCode

  /**
   * Convert APIFailureNewStyle to http4s Response.
   * Uses failCode as HTTP status and failMsg as error message.
   */
  def apiFailureToResponse(failure: APIFailureNewStyle, callContext: CallContext): IO[Response[IO]] = {
    val resolvedCode = resolveStatusCode(failure.failCode, failure.failMsg, callContext)
    val body = if (isBerlinGroupRequest(callContext)) toBgErrorBody(resolvedCode, failure.failMsg, callContext)
               else toJsonString(OBPErrorResponse(resolvedCode, failure.failMsg))
    val status = org.http4s.Status.fromInt(resolvedCode).getOrElse(org.http4s.Status.BadRequest)
    IO.pure(withResponseHeaders(Response[IO](status).withEntity(body).withContentType(jsonContentType), callContext, failure.callContextLight))
  }
  
  /**
   * Convert Lift Box Failure to http4s Response.
   * Returns 400 Bad Request with failure message.
   */
  def boxFailureToResponse(failure: LiftFailure, callContext: CallContext): IO[Response[IO]] = {
    val body = if (isBerlinGroupRequest(callContext)) toBgErrorBody(400, failure.msg, callContext)
               else toJsonString(OBPErrorResponse(400, failure.msg))
    IO.pure(withResponseHeaders(Response[IO](org.http4s.Status.BadRequest).withEntity(body).withContentType(jsonContentType), callContext, None))
  }
  
  /**
   * Convert unknown error to http4s Response.
   * Returns 500 Internal Server Error.
   */
  def unknownErrorToResponse(e: Throwable, callContext: CallContext): IO[Response[IO]] = {
    logger.error(s"unknownErrorToResponse says: 500 returned (correlationId=${callContext.correlationId})", e)
    val message = s"$UnknownError: ${e.getMessage}"
    val body = if (isBerlinGroupRequest(callContext)) toBgErrorBody(500, message, callContext)
               else toJsonString(OBPErrorResponse(500, message))
    IO.pure(withResponseHeaders(Response[IO](org.http4s.Status.InternalServerError).withEntity(body).withContentType(jsonContentType), callContext, None))
  }

  /**
   * Create error response with specific status code and message.
   */
  def createErrorResponse(statusCode: Int, message: String, callContext: CallContext, callContextLight: Option[CallContextLight] = None): IO[Response[IO]] = {
    val body = if (isBerlinGroupRequest(callContext)) toBgErrorBody(statusCode, message, callContext)
               else toJsonString(OBPErrorResponse(statusCode, message))
    val status = org.http4s.Status.fromInt(statusCode).getOrElse(org.http4s.Status.BadRequest)
    IO.pure(withResponseHeaders(Response[IO](status).withEntity(body).withContentType(jsonContentType), callContext, callContextLight))
  }
}

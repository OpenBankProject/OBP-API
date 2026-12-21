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

package code.api.util

object BerlinGroupError {

  /*
  +---------------------------+---------------------------------------------+------------------------------------------------------------------------------------------------+---------------------------------+
  | Code                      | HTTP Code                                   | Description                                                                                    | Endpoint Method                 |
  +---------------------------+---------------------------------------------+------------------------------------------------------------------------------------------------+---------------------------------+
  | FORMAT_ERROR              | 400                                         | The format of certain fields in the request does not meet the requirements.                    | /consents, /accounts, /payments |
  | PARAMETER_NOT_CONSISTENT  | 400                                         | The parameters sent by TPP are inconsistent (only for query parameters).                       | /consents, /accounts, /payments |
  | PARAMETER_NOT_SUPPORTED   | 400                                         | The parameter is not supported by the ASPSP API.                                               | /consents, /accounts            |
  | SERVICE_INVALID           | 400 (if payload) / 405 (if HTTP method)     | The requested service is not valid for the requested resources.                                | /consents, /accounts, /payments |
  | RESOURCE_UNKNOWN          | 400 (if payload) / 403 / 404                | The requested resource cannot be found with respect to the TPP.                                | /consents, /accounts, /payments |
  | RESOURCE_EXPIRED          | 400 (if payload) / 403                      | The requested resource has expired and is no longer accessible.                                | /consents, /accounts, /payments |
  | RESOURCE_BLOCKED          | 400                                         | The requested resource cannot be accessed because it is blocked.                               | /consents, /accounts, /payments |
  | TIMESTAMP_INVALID         | 400                                         | The time is not within an accepted period.                                                     | /consents, /accounts, /payments |
  | PERIOD_INVALID            | 400                                         | The requested time period is out of range.                                                     | /consents, /accounts, /payments |
  | SCA_METHOD_UNKNOWN        | 400                                         | The SCA method selected is unknown or cannot be compared by ASPSP with PSU.                    | /consents, /accounts, /payments |
  | CONSENT_UNKNOWN           | 400 (if header) / 403 (if path)             | Consent-ID cannot be found by ASPSP with respect to TPP.                                       | /consents, /accounts, /payments |
  | SESSIONS_NOT_SUPPORTED    | 400                                         | The combined service indicator cannot be used with this ASPSP.                                 | /consents, /accounts, /payments |
  | PAYMENT_FAILED            | 400                                         | The POST request for initiating the payment failed.                                            | /payments                       |
  | EXECUTION_DATE_INVALID    | 400                                         | The requested execution date is invalid for ASPSP.                                             | /payments                       |
  | CERTIFICATE_INVALID       | 401                                         | The signature certificate content is invalid.                                                  | /consents, /accounts, /payments |
  | ROLE_INVALID              | 403                                         | The TPP does not have the necessary role.                                                      | /consents, /accounts            |
  | CERTIFICATE_EXPIRED       | 401                                         | The signature certificate has expired.                                                         | /consents, /accounts, /payments |
  | CERTIFICATE_BLOCKED       | 401                                         | The signature certificate has been blocked.                                                    | /consents, /accounts, /payments |
  | CERTIFICATE_REVOKED       | 401                                         | The signature certificate has been revoked.                                                    | /consents, /accounts, /payments |
  | CERTIFICATE_MISSING       | 401                                         | The signature certificate was not available in the request but is required.                    | /consents, /accounts, /payments |
  | SIGNATURE_INVALID         | 401                                         | The signature applied for TPP authentication is invalid.                                       | /consents, /accounts, /payments |
  | SIGNATURE_MISSING         | 401                                         | The signature applied for TPP authentication is missing.                                       | /consents, /accounts, /payments |
  | CORPORATE_ID_INVALID      | 401                                         | PSU-Corporate-ID cannot be found by ASPSP.                                                     | /consents, /accounts, /payments |
  | PSU_CREDENTIALS_INVALID   | 401                                         | PSU-ID cannot be found by ASPSP, or it is blocked, or the password/OTP is incorrect.           | /consents, /accounts, /payments |
  | CONSENT_INVALID           | 401                                         | The consent created by TPP is not valid for the requested service/resource.                    | /consents, /accounts, /payments |
  | CONSENT_EXPIRED           | 401                                         | The consent created by TPP has expired and needs to be renewed.                                | /consents, /accounts, /payments |
  | TOKEN_UNKNOWN             | 401                                         | The OAuth2 token cannot be found by ASPSP with respect to TPP.                                 | /consents, /accounts, /payments |
  | TOKEN_INVALID             | 401                                         | The OAuth2 token is associated with the TPP but is not valid for the requested service.        | /consents, /accounts, /payments |
  | TOKEN_EXPIRED             | 401                                         | The OAuth2 token has expired and needs to be renewed.                                          | /consents, /accounts, /payments |
  | SERVICE_BLOCKED           | 403                                         | The service is not accessible to PSU due to a block by ASPSP.                                  | /consents, /accounts, /payments |
  | PRODUCT_INVALID           | 403                                         | The requested payment product is not available for PSU.                                        | /payments                       |
  | PRODUCT_UNKNOWN           | 404                                         | The requested payment product is not supported by ASPSP.                                       | /payments                       |
  | CANCELLATION_INVALID      | 405                                         | Payments cannot be cancelled due to a time limit or legal restrictions.                        | /payments                       |
  | REQUESTED_FORMATS_INVALID | 406                                         | The formats requested in the Accept header do not match the formats offered by ASPSP.          | /consents, /accounts            |
  | STATUS_INVALID            | 409                                         | The requested resource does not allow additional authorizations.                               | /consents, /accounts, /payments |
  | ACCESS_EXCEEDED           | 429                                         | Access to the account has exceeded the consented frequency per day.                            | /consents, /accounts            |
  +---------------------------+---------------------------------------------+------------------------------------------------------------------------------------------------+---------------------------------+
   */
  def translateToBerlinGroupError(code: String, message: String): String = {
    code match {
      // If this error occurs it implies that its error handling MUST be refined in OBP code
      case "400" if message.contains("OBP-50005") => "INTERNAL_ERROR"

      case "401" if message.contains("OBP-20001") => "PSU_CREDENTIALS_INVALID"
      case "401" if message.contains("OBP-20201") => "PSU_CREDENTIALS_INVALID"
      case "401" if message.contains("OBP-20214") => "PSU_CREDENTIALS_INVALID"
      case "401" if message.contains("OBP-20013") => "PSU_CREDENTIALS_INVALID"
      case "401" if message.contains("OBP-20202") => "PSU_CREDENTIALS_INVALID"
      case "401" if message.contains("OBP-20203") => "PSU_CREDENTIALS_INVALID"
      case "401" if message.contains("OBP-20206") => "PSU_CREDENTIALS_INVALID"
      case "401" if message.contains("OBP-20207") => "PSU_CREDENTIALS_INVALID"
      // The table above defines this code as "PSU-ID cannot be found by ASPSP", which is both of
      // these: a PSU-ID naming nobody (OBP-20027), and an authorisation with no PSU identifiable at
      // all (OBP-35039).
      case "401" if message.contains("OBP-20027") => "PSU_CREDENTIALS_INVALID"
      case "401" if message.contains("OBP-35039") => "PSU_CREDENTIALS_INVALID"

      case "401" if message.contains("OBP-20204") => "TOKEN_EXPIRED"
      case "401" if message.contains("OBP-20215") => "TOKEN_INVALID"
      case "401" if message.contains("OBP-20205") => "TOKEN_INVALID"

      case "401" if message.contains("OBP-35003") => "CONSENT_EXPIRED"

      case "401" if message.contains("OBP-35004") => "CONSENT_INVALID"
      case "401" if message.contains("OBP-35015") => "CONSENT_INVALID"
      case "401" if message.contains("OBP-35017") => "CONSENT_INVALID"
      case "401" if message.contains("OBP-35019") => "CONSENT_INVALID"
      case "401" if message.contains("OBP-35018") => "CONSENT_INVALID"
      case "401" if message.contains("OBP-35005") => "CONSENT_INVALID"

      case "401" if message.contains("OBP-20300") => "CERTIFICATE_BLOCKED"
      case "401" if message.contains("OBP-34102") => "CERTIFICATE_BLOCKED"
      case "401" if message.contains("OBP-34103") => "CERTIFICATE_BLOCKED"
      case "401" if message.contains("OBP-34105") => "CERTIFICATE_EXPIRED"

      case "401" if message.contains("OBP-20312") => "CERTIFICATE_INVALID"
      case "401" if message.contains("OBP-20310") => "SIGNATURE_INVALID"

      case "403" if message.contains("OBP-20307") => "ROLE_INVALID"
      case "403" if message.contains("OBP-20060") => "ROLE_INVALID"

      case "400" if message.contains("OBP-10034") => "PARAMETER_NOT_CONSISTENT"
      case "400" if message.contains("OBP-35050") => "SERVICE_INVALID"
      // One answer for a signing basket that does not exist and one the caller may not address, so the
      // endpoint is not a way to learn which basket ids exist.
      case "403" if message.contains("OBP-35051") => "RESOURCE_UNKNOWN"
      case "404" if message.contains("OBP-35052") => "RESOURCE_UNKNOWN"
      case "409" if message.contains("OBP-35053") => "STATUS_INVALID"
      case "403" if message.contains("OBP-35054") => "SERVICE_BLOCKED"
      case "400" if message.contains("OBP-35056") => "RESOURCE_UNKNOWN"
      case "409" if message.contains("OBP-35057") => "REFERENCE_STATUS_INVALID"
      // A consent that is finished, or a resource with too many authorisations open, cannot be given another.
      case "409" if message.contains("OBP-35065") => "STATUS_INVALID"
      case "409" if message.contains("OBP-35066") => "STATUS_INVALID"
      // Steps of the Embedded approach, which this instance does not offer.
      case "400" if message.contains("OBP-35068") => "SERVICE_INVALID"
      case "400" if message.contains("OBP-35058") => "SERVICE_INVALID"
      // A wrong or expired one-time password on a signing basket. The standard's code for "the
      // password/OTP is incorrect" is a 401 one; the basket answers these at 401 so it can use it.
      case "401" if message.contains("OBP-40016") => "PSU_CREDENTIALS_INVALID"
      case "401" if message.contains("OBP-20211") => "PSU_CREDENTIALS_INVALID"
      case "401" if message.contains("OBP-40014") => "PSU_CREDENTIALS_INVALID"

      case "400" if message.contains("OBP-35018") => "CONSENT_UNKNOWN"
      case "400" if message.contains("OBP-35001") => "CONSENT_UNKNOWN"
      case "403" if message.contains("OBP-35001") => "CONSENT_UNKNOWN"

      case "400" if message.contains("OBP-50200") => "RESOURCE_UNKNOWN"
      case "404" if message.contains("OBP-30076") => "RESOURCE_UNKNOWN"
      // The payment product in the URL is not one OBP offers. A payment service it does not offer has no code of its own.
      case "404" if message.contains("OBP-40001") && message.contains("PAYMENT_PRODUCT in the URL") => "PRODUCT_UNKNOWN"
      case "404" if message.contains("OBP-40001") => "RESOURCE_UNKNOWN"
      case "404" if message.contains("OBP-40004") => "RESOURCE_UNKNOWN"
      // An authorisation id that is not one of the addressed payment's or consent's authorisations.
      case "404" if message.contains("OBP-40022") => "RESOURCE_UNKNOWN"
      case "400" if message.contains("OBP-40022") => "RESOURCE_UNKNOWN"

      case "400" if message.contains("OBP-10005") => "TIMESTAMP_INVALID"
      case "400" if message.contains("OBP-20264") => "TIMESTAMP_INVALID"

      case "400" if message.contains("OBP-10001") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-10002") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-10003") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-10006") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20062") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20063") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20252") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20253") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20254") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20255") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20256") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20257") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20251") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20265") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20088") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20089") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20090") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20091") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-20411") => "FORMAT_ERROR"
      case "400" if message.contains("OBP-40008") => "FORMAT_ERROR"

      case "400" if message.contains("OBP-50221") => "PAYMENT_FAILED"
      // The bank did not cancel the payment, for whatever reason. The request itself was well formed.
      case "400" if message.contains("OBP-50224") => "SERVICE_INVALID"

      case "405" if message.contains("OBP-40023") => "CANCELLATION_INVALID"
      case "405" if message.contains("OBP-10404") => "SERVICE_INVALID"

      case "429" if message.contains("OBP-10018") => "ACCESS_EXCEEDED"

      // An error with no code of its own above is given the code its HTTP status stands for in the table,
      // so a TPP never receives a bare status number as a code.
      case "400" => "FORMAT_ERROR"
      case "403" | "404" => "RESOURCE_UNKNOWN"
      case "405" => "SERVICE_INVALID"
      case "406" => "REQUESTED_FORMATS_INVALID"
      case "409" => "STATUS_INVALID"
      case "429" => "ACCESS_EXCEEDED"

      case _ => code
    }
  }

  private val BackendDetailsMarker = "CoreBank - Status.errorCode:"

  /**
   * The text of a Berlin Group error without what a core banking system put into it. An instance that shows
   * internal errors chains the connector's failure, "CoreBank - Status.errorCode: ... Error.details: ...", onto
   * the OBP message; that part is for the bank's operators, not for a TPP.
   */
  def withoutBackendDetails(message: String): String =
    Option(message).map(_.indexOf(BackendDetailsMarker)).filter(_ >= 0) match {
      case None => message
      case Some(at) =>
        val kept = message.substring(0, at).trim.stripSuffix("<-").trim
        if (kept.nonEmpty) kept else ErrorMessages.AnUnspecifiedOrInternalErrorOccurred
    }

  /**
   * What a connector found by a lookup, or the error to answer with. Nothing found (Empty, or a failure with
   * status 404, which is how a remote connector passes on its core banking system's "not found") is answered
   * with `notFoundMessage` and `notFoundCode`. Any other failure keeps its own message, and its own status when
   * it carries one, else 500: a connector that could not answer has not said the resource is unknown.
   */
  def foundOrFail[T](box: net.liftweb.common.Box[T], callContext: Option[CallContext], notFoundMessage: String,
                     notFoundCode: Int)(implicit m: Manifest[T]): T = {
    import net.liftweb.common.{Empty, ParamFailure}
    val status = box match {
      case ParamFailure(_, _, _, failure: code.api.APIFailure) => Some(failure.responseCode)
      case ParamFailure(_, _, _, failure: code.api.APIFailureNewStyle) => Some(failure.failCode)
      case _ => None
    }
    box match {
      case net.liftweb.common.Full(_) => APIUtil.unboxFullOrFail(box, callContext)
      case Empty => APIUtil.unboxFullOrFail(box, callContext, notFoundMessage, notFoundCode)
      case _ if status.contains(404) => APIUtil.unboxFullOrFail(Empty, callContext, notFoundMessage, notFoundCode)
      case _ => APIUtil.unboxFullOrFail(box, callContext, emptyBoxErrorCode = status.getOrElse(500))
    }
  }

}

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
package code.api.v7_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import java.util.Date

import code.api.Constant.ApiPathZero
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{ConsentAccessAccountsJson, ConsentAccessJson}
import code.api.util.APIUtil.{EmptyBody, Http4sRoute, ResourceDoc, connectorEmptyResponse, createQueriesByHttpParamsFuture, unboxFullOrFail, userAuthenticationMessage}
import code.api.util.ApiRole._
import code.api.util.ApiTag._
import code.api.util.ErrorMessages._
import code.api.util.http4s.Http4sRequestAttributes.EndpointHelpers
import code.api.util.{CallContext, Consent, ConsentJWT, CustomJsonFormats, ExampleValue, JwtUtil, NewStyle}
import code.consent.{ConsentStatus, Consents, MappedConsent}
import code.util.Helper
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.util.ApiVersion
import org.http4s._
import org.http4s.dsl.io._
import org.json4s.Formats

import scala.collection.mutable.ArrayBuffer
import scala.concurrent.Future
import scala.util.Try
import org.json4s.jvalue2extractable

/** One account a consent opens, through one view. */
case class ManagementConsentViewJsonV700(bank_id: String, account_id: String, view_id: String)

/** One role a consent gives. bank_id is empty for a system role. */
case class ManagementConsentRoleJsonV700(role_name: String, bank_id: String)

/**
 * A consent as the management endpoints show it. It names the consent by its consent reference id only.
 * The consent id and the JWT are credentials (a consent id is accepted as the Consent-ID header), so
 * neither is here, nor the JWT claims that carry them (jti is the consent id) or that name the Consumer
 * by its client id (aud).
 */
case class ManagementConsentJsonV700(
  consent_reference_id: String,
  consumer_id: String,
  created_by_user_id: String,
  status: String,
  api_standard: String,
  api_version: String,
  created: Option[Date],
  last_action_date: Option[Date],
  last_usage_date: Option[Date],
  valid_from: Option[Date],
  expires: Option[Date],
  views: List[ManagementConsentViewJsonV700],
  entitlements: List[ManagementConsentRoleJsonV700],
  access: Option[ConsentAccessJson]
)

case class ManagementConsentsJsonV700(number_of_rows: Long, consents: List[ManagementConsentJsonV700])

/**
 * Management of consents by their consent reference id: list them, read one, revoke one.
 *
 * The v5.1.0 management endpoints name a consent by its consent id, in the URL, and answer with the JWT. Both
 * are credentials: a URL ends up in access logs, and a response ends up in the caller's logs and pages. These
 * endpoints take and return the consent reference id instead, and never return the consent id or the JWT.
 *
 * Declared in its own object to keep Http4s700's initialiser under the JVM's 64KB method limit.
 */
object Http4s700ManagementConsents {

  implicit val formats: Formats = CustomJsonFormats.formats

  private val implementedInApiVersion = ApiVersion.v7_0_0
  private val prefixPath = Root / ApiPathZero.toString / implementedInApiVersion.toString

  val resourceDocs = ArrayBuffer[ResourceDoc]()

  private val tags = List(apiTagConsent, apiTagPSD2AIS, apiTagPsd2)

  /** The claims of the consent's JWT, or None when the JWT cannot be read. */
  private def claimsOf(consent: MappedConsent): Option[ConsentJWT] =
    JwtUtil.getSignedPayloadAsJson(consent.jsonWebToken).toOption
      .flatMap(payload => Try(com.openbankproject.commons.util.JsonAliases.parse(payload).extractAs[ConsentJWT]).toOption)

  /** Seconds since 1970, as a JWT holds them, as a date. A zero is a claim that was not set. */
  private def jwtDate(seconds: Long): Option[Date] =
    if (seconds > 0) Some(new Date(seconds * 1000)) else None

  def createManagementConsentJson(consent: MappedConsent): ManagementConsentJsonV700 = {
    val claims = claimsOf(consent)
    ManagementConsentJsonV700(
      consent_reference_id = consent.consentReferenceId,
      consumer_id = consent.consumerId,
      created_by_user_id = consent.userId,
      status = consent.status,
      api_standard = consent.apiStandard,
      api_version = consent.apiVersion,
      created = Option(consent.creationDateTime),
      last_action_date = Option(consent.lastActionDate),
      last_usage_date = Option(consent.usesSoFarTodayCounterUpdatedAt),
      valid_from = claims.flatMap(c => jwtDate(c.nbf)),
      expires = claims.flatMap(c => jwtDate(c.exp)),
      views = claims.toList.flatMap(_.views).map(v => ManagementConsentViewJsonV700(v.bank_id, v.account_id, v.view_id)),
      entitlements = claims.toList.flatMap(_.entitlements).map(r => ManagementConsentRoleJsonV700(r.role_name, r.bank_id)),
      access = claims.flatMap(_.access)
    )
  }

  /** The consent with this consent reference id that has a view or a role at this bank, or a 404. */
  private def consentAtBank(bankId: String, consentReferenceId: String, cc: CallContext): Future[MappedConsent] =
    for {
      consent <- Future(Consents.consentProvider.vend.getConsentByConsentReferenceId(consentReferenceId))
        .map(unboxFullOrFail(_, Some(cc), ConsentNotFoundByConsentReferenceId, 404))
      // A consent of another bank gets the same answer as one that does not exist.
      _ <- Helper.booleanToFuture(ConsentNotFoundByConsentReferenceId, 404, Some(cc)) {
        Consent.filterStrictlyByBank(List(consent), bankId).nonEmpty
      }
    } yield consent

  private val consentJsonExample = ManagementConsentJsonV700(
    consent_reference_id = ExampleValue.consentReferenceIdExample.value,
    consumer_id = ExampleValue.consumerIdExample.value,
    created_by_user_id = ExampleValue.userIdExample.value,
    status = ConsentStatus.valid.toString,
    api_standard = "BG",
    api_version = "v1.3",
    created = Some(APIUtilDates.exampleDate),
    last_action_date = Some(APIUtilDates.exampleDate),
    last_usage_date = Some(APIUtilDates.exampleDate),
    valid_from = Some(APIUtilDates.exampleDate),
    expires = Some(APIUtilDates.exampleDate),
    views = List(ManagementConsentViewJsonV700(ExampleValue.bankIdExample.value, ExampleValue.accountIdExample.value, "owner")),
    entitlements = Nil,
    access = Some(ConsentAccessJson(accounts = Some(List(ConsentAccessAccountsJson(
      iban = Some(ExampleValue.ibanExample.value), bban = None, pan = None, maskedPan = None, msisdn = None, currency = None)))))
  )

  private object APIUtilDates {
    val exampleDate: Date = new Date(1767225600000L) // 2026-01-01T00:00:00Z
  }

  // Route: GET /obp/v7.0.0/management/consents
  lazy val getConsents: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "management" / "consents" =>
      EndpointHelpers.withUser(req) { (_, cc) =>
        for {
          httpParams <- NewStyle.function.extractHttpParamsFromUrl(req.uri.renderString)
          // A consent id is a credential and does not belong in a URL. Find one consent by its consent
          // reference id with Get Consent at Bank instead.
          _ <- Helper.booleanToFuture(s"$InvalidUrlParameters consent_id is not accepted here: a consent id is a credential. Use the consent reference id with Get Consent at Bank.", 400, Some(cc)) {
            !httpParams.exists(_.name == "consent_id")
          }
          (obpQueryParams, _) <- createQueriesByHttpParamsFuture(httpParams, Some(cc))
          (consents, numberOfRows) <- Future(Consents.consentProvider.vend.getConsents(obpQueryParams))
        } yield ManagementConsentsJsonV700(numberOfRows, consents.map(createManagementConsentJson))
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getConsents),
    "GET",
    "/management/consents",
    "Get Consents",
    s"""Lists the consents of every bank, newest last unless `sort_by` says otherwise.
       |
       |Each consent is named by its consent reference id. The consent id and the JWT are never returned: they are
       |credentials. Read one consent with Get Consent at Bank and revoke it with Revoke Consent at Bank, both by its
       |consent reference id.
       |
       |URL parameters, each optional:
       |
       |* `limit`: the most consents to return (default 50).
       |* `offset`: how many to skip (default 0).
       |* `consumer_id`: only the consents of this Consumer.
       |* `user_id`: only the consents of this User.
       |* `status`: only consents with this status; several may be given, separated by commas.
       |* `provider_provider_id`: only the consents of the User with this provider and provider id, separated by a pipe (`|`).
       |* `sort_by`: `created_date`, `status` or `consumer_id`, optionally followed by `:asc` or `:desc`.
       |
       |`consent_id` is refused, because a consent id is a credential and must not be in a URL.
       |
       |`number_of_rows` is the number of consents that match the filters, on every page.
       |
       |${userAuthenticationMessage(true)}
       |""".stripMargin,
    EmptyBody,
    ManagementConsentsJsonV700(1, List(consentJsonExample)),
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidUrlParameters, UnknownError),
    tags,
    Some(List(canGetConsentsAtAnyBank)),
    http4sPartialFunction = Some(getConsents)
  )

  // Route: GET /obp/v7.0.0/management/banks/BANK_ID/consents/CONSENT_REFERENCE_ID
  lazy val getConsentAtBank: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "management" / "banks" / bankId / "consents" / consentReferenceId =>
      EndpointHelpers.withUser(req) { (_, cc) =>
        consentAtBank(bankId, consentReferenceId, cc).map(createManagementConsentJson)
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getConsentAtBank),
    "GET",
    "/management/banks/BANK_ID/consents/CONSENT_REFERENCE_ID",
    "Get Consent at Bank",
    s"""Reads one consent by its consent reference id: its status, Consumer, User, dates, and the accounts and
       |roles it gives.
       |
       |The consent must give a view or a role at BANK_ID. A consent of another bank is not found, the same as one
       |that does not exist.
       |
       |The consent id and the JWT are never returned: they are credentials.
       |
       |${userAuthenticationMessage(true)}
       |""".stripMargin,
    EmptyBody,
    consentJsonExample,
    List($AuthenticatedUserIsRequired, $BankNotFound, UserHasMissingRoles, ConsentNotFoundByConsentReferenceId, UnknownError),
    tags,
    Some(List(canGetConsentsAtOneBank, canGetConsentsAtAnyBank)),
    http4sPartialFunction = Some(getConsentAtBank)
  )

  // Route: DELETE /obp/v7.0.0/management/banks/BANK_ID/consents/CONSENT_REFERENCE_ID
  lazy val revokeConsentAtBank: Http4sRoute = Http4sRoute {
    case req @ DELETE -> `prefixPath` / "management" / "banks" / bankId / "consents" / consentReferenceId =>
      EndpointHelpers.withUser(req) { (_, cc) =>
        for {
          consent <- consentAtBank(bankId, consentReferenceId, cc)
          _ <- Helper.booleanToFuture(ConsentAlreadyRevoked, 400, Some(cc)) {
            consent.status != ConsentStatus.REVOKED.toString
          }
          revoked <- Future(Consents.consentProvider.vend.revoke(consent.consentId))
            .map(i => connectorEmptyResponse(i, Some(cc)))
        } yield createManagementConsentJson(revoked)
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(revokeConsentAtBank),
    "DELETE",
    "/management/banks/BANK_ID/consents/CONSENT_REFERENCE_ID",
    "Revoke Consent at Bank",
    s"""Revokes one consent by its consent reference id, whoever gave it. Its Consumer can no longer use it, and the
       |account access it granted is taken back.
       |
       |This is for the bank's staff: for example when an application is found to be compromised. A User revokes
       |their own consent with Revoke My Consent.
       |
       |The consent must give a view or a role at BANK_ID. A consent of another bank is not found, the same as one
       |that does not exist. A consent that is already revoked is refused.
       |
       |The answer is the consent, now with status `${ConsentStatus.REVOKED}`. The consent id and the JWT are never
       |returned: they are credentials.
       |
       |${userAuthenticationMessage(true)}
       |""".stripMargin,
    EmptyBody,
    consentJsonExample.copy(status = ConsentStatus.REVOKED.toString),
    List($AuthenticatedUserIsRequired, $BankNotFound, UserHasMissingRoles, ConsentNotFoundByConsentReferenceId, ConsentAlreadyRevoked, InvalidConnectorResponse, UnknownError),
    tags,
    Some(List(canRevokeConsentAtBank)),
    http4sPartialFunction = Some(revokeConsentAtBank)
  )
}

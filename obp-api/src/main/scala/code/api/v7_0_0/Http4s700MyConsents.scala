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
import code.accountholders.AccountHolders
import code.api.Constant.ApiPathZero
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{ConsentAccessAccountsJson, ConsentAccessJson}
import code.api.util.APIUtil.{Http4sRoute, _}
import code.api.util.ApiTag._
import code.api.util.ErrorMessages._
import code.api.util.http4s.Http4sRequestAttributes.EndpointHelpers
import code.api.util.{Consent, ConsentJWT, CustomJsonFormats, ExampleValue, JwtUtil}
import code.api.v3_1_0.ConsentJsonV310
import code.api.v5_1_0.PutConsentPayloadJsonV510
import code.bankconnectors.Connector
import code.consent.{ConsentStatus, Consents}
import code.util.Helper
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.util.Helpers.tryo
import org.http4s._
import org.http4s.dsl.io._
import org.json4s.Formats
import org.json4s.jvalue2extractable

import scala.collection.mutable.ArrayBuffer
import scala.concurrent.Future
import org.json4s.jvalue2extractable

/**
 * The PSU's own side of a bank-offered Berlin Group consent: recording which of their accounts it covers.
 *
 * A TPP that leaves the choice of accounts to the PSU creates the consent with empty accounts, balances or
 * transactions lists. Until now the only way to fill them was PUT /management/banks/BANK_ID/consents/CONSENT_ID/account-access,
 * which needs a bank role, so the PSU's own front end could not complete the journey on the PSU's token.
 *
 * Declared in its own object to keep Http4s700's initialiser under the JVM's 64KB method limit.
 */
object Http4s700MyConsents {

  implicit val formats: Formats = CustomJsonFormats.formats

  private val implementedInApiVersion = ApiVersion.v7_0_0
  private val prefixPath = Root / ApiPathZero.toString / implementedInApiVersion.toString

  val resourceDocs = ArrayBuffer[ResourceDoc]()

  private def listsOf(access: ConsentAccessJson): List[Option[List[ConsentAccessAccountsJson]]] =
    List(access.accounts, access.balances, access.transactions)

  /**
   * Bank offered: no global scope, no account named in any list, and at least one list present (empty).
   * Anything else already says which accounts it covers, and the PSU's front end must not rewrite what
   * the TPP asked for.
   */
  def isBankOffered(access: ConsentAccessJson): Boolean =
    access.availableAccounts.forall(_.trim.isEmpty) && access.allPsd2.forall(_.trim.isEmpty) &&
      listsOf(access).flatten.nonEmpty && listsOf(access).flatten.forall(_.isEmpty)

  /**
   * The request fills only lists the consent has, names every account by IBAN, and names at least one.
   * A list the consent does not have would widen it: balances on a consent that asked for the account
   * list only is a different consent.
   */
  def fitsBankOfferedConsent(requested: ConsentAccessJson, stored: ConsentAccessJson): Boolean = {
    val pairs = listsOf(requested).zip(listsOf(stored))
    val named = listsOf(requested).flatten.flatten
    requested.availableAccounts.forall(_.trim.isEmpty) && requested.allPsd2.forall(_.trim.isEmpty) &&
      named.nonEmpty &&
      named.forall(_.iban.exists(_.trim.nonEmpty)) &&
      pairs.forall { case (req, sto) => req.forall(_.isEmpty) || sto.isDefined }
  }

  // Route: PUT /obp/v7.0.0/my/consents/CONSENT_ID/account-access
  lazy val updateMyConsentAccountAccess: Http4sRoute = Http4sRoute {
    case req @ PUT -> `prefixPath` / "my" / "consents" / consentId / "account-access" =>
      EndpointHelpers.withUserAndBody[PutConsentPayloadJsonV510, ConsentJsonV310](req) { (user, putJson, cc) =>
        for {
          // The caller must be a person. A client-credentials token also resolves to a user -- the
          // application's own -- and an application choosing a PSU's accounts is the TPP doing the
          // PSU's part.
          _ <- Helper.booleanToFuture(s"$AuthenticatedUserIsRequired A client-credentials token is not a PSU.", 401, Some(cc)) {
            Consent.genuinePsu(cc).exists(_.userId == user.userId)
          }
          consent <- Future(Consents.consentProvider.vend.getConsentByConsentId(consentId))
            .map(unboxFullOrFail(_, Some(cc), s"$ConsentNotFound ($consentId)", 404))
          _ <- Helper.booleanToFuture(s"$ConsentDoesNotMatchStandard Required: ${Consent.ConsentStandardBG}.", 403, Some(cc)) {
            Consent.assertConsentStandard(consent, Consent.ConsentStandardBG).isEmpty
          }
          // Before authorisation only. Once SCA has run, the accounts are what the PSU authorised, and
          // changing them would change a consent the PSU has already given.
          // 401: ErrorMessages maps ConsentStatusIssue to it for every endpoint.
          _ <- Helper.booleanToFuture(s"$ConsentStatusIssue${ConsentStatus.received} (current: ${consent.status}).", 401, Some(cc)) {
            consent.status == ConsentStatus.received.toString
          }
          // Unbound, or bound to this PSU. A consent bound to someone else is theirs to complete.
          _ <- Helper.booleanToFuture(ConsentDoesNotMatchUser, 403, Some(cc)) {
            Option(consent.userId).forall(_.isBlank) || consent.userId == user.userId
          }
          // A consent that exists but cannot be read is a broken record, not a missing consent.
          storedJwt <- Future(tryo {
            JwtUtil.getSignedPayloadAsJson(consent.jsonWebToken)
              .map(com.openbankproject.commons.util.JsonAliases.parse(_).extractAs[ConsentJWT])
          }.flatMap(box => box))
            .map(unboxFullOrFail(_, Some(cc), ConsentJwtUnreadable, 500))
          // What the TPP offered. Once a choice is made the access holds that choice, and the offer is
          // kept beside it, so the choice can be made again until the consent is authorised: whoever
          // chooses first cannot lock out the PSU the consent is for, and SCA binds only a PSU who holds
          // every chosen account.
          offered = storedJwt.bank_offered_access.orElse(storedJwt.access).getOrElse(ConsentAccessJson(accounts = None))
          _ <- Helper.booleanToFuture(ConsentAccountsAlreadyNamed, 400, Some(cc)) {
            isBankOffered(offered)
          }
          _ <- Helper.booleanToFuture(ConsentAccountAccessDoesNotFit, 400, Some(cc)) {
            fitsBankOfferedConsent(putJson.access, offered)
          }
          ibans = listsOf(putJson.access).flatten.flatten.flatMap(_.iban).map(_.trim).distinct
          found <- Future.sequence(ibans.map(iban => Connector.connector.vend.getBankAccountByIban(iban, Some(cc)).map(_._1)))
          // An IBAN no account has and an account someone else holds get one answer, naming no account,
          // so the endpoint tells the caller nothing about accounts that are not theirs.
          held = found.flatMap(_.toList).filter(account =>
            AccountHolders.accountHolders.vend.getAccountsHeld(account.bankId, user).exists(_.accountId == account.accountId))
          _ <- Helper.booleanToFuture(ConsentAccountNotHeldByUser, 403, Some(cc)) {
            held.size == ibans.size
          }
          // A consent is given to one ASPSP.
          _ <- Helper.booleanToFuture(s"$ConsentAccountAccessDoesNotFit The accounts are at more than one bank.", 400, Some(cc)) {
            held.map(_.bankId.value).distinct.size == 1
          }
          knownAccounts = ibans.zip(found).flatMap { case (iban, account) => account.toList.map(iban -> _) }.toMap
          consentJWT <- Consent.updateAccountAccessOfBerlinGroupConsentJWT(putJson.access, consent, Some(cc), Some(offered), knownAccounts)
            .map(i => connectorEmptyResponse(i, Some(cc)))
          // The consent is not bound to the caller here. Binding happens where it always does, when the
          // PSU answers the SCA challenge, and that step checks again that the PSU holds every account.
          updatedConsent <- Future(Consents.consentProvider.vend.setJsonWebToken(consent.consentId, consentJWT))
            .map(i => connectorEmptyResponse(i, Some(cc)))
        } yield ConsentJsonV310(updatedConsent.consentId, updatedConsent.jsonWebToken, updatedConsent.status)
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(updateMyConsentAccountAccess),
    "PUT",
    "/my/consents/CONSENT_ID/account-access",
    "Choose the Accounts of My Berlin Group Consent",
    s"""Records which of your own accounts a bank-offered Berlin Group consent covers, before you authorise it.
       |
       |A TPP can leave the choice of accounts to you: it creates the consent with empty `accounts`, `balances` or
       |`transactions` lists. Your bank's consent page calls this endpoint with your choice, and then starts the
       |authorisation (SCA) of the consent.
       |
       |The consent must:
       |
       |* be a Berlin Group consent with status `${ConsentStatus.received}`,
       |* not be bound to another user,
       |* be bank offered: no account named in any list, and no `availableAccounts` or `allPsd2`, as the TPP
       |  created it.
       |
       |The request must fill only lists the TPP's consent has, name every account by `iban`, and name at least
       |one. Every account must be one you hold, and all of them must be at the same bank. The bank is taken from
       |the accounts. An IBAN that is not one of your accounts is refused the same way whether or not an account
       |has it.
       |
       |Until the consent is authorised the accounts can be chosen again; each choice replaces the one before.
       |
       |The consent is not bound to you here; it is bound when you answer the SCA challenge, which checks again
       |that you hold every account.
       |
       |You call this as yourself: a client-credentials token is refused. No role is needed.
       |
       |${userAuthenticationMessage(true)}
       |""".stripMargin,
    PutConsentPayloadJsonV510(
      access = ConsentAccessJson(
        accounts = Some(List(ConsentAccessAccountsJson(
          iban = Some(ExampleValue.ibanExample.value), bban = None, pan = None, maskedPan = None, msisdn = None,
          currency = None))),
        balances = Some(List(ConsentAccessAccountsJson(
          iban = Some(ExampleValue.ibanExample.value), bban = None, pan = None, maskedPan = None, msisdn = None,
          currency = None)))
      )
    ),
    ConsentJsonV310(
      consent_id = "9d429899-24f5-42c8-8565-943ffa6a7945",
      jwt = "eyJhbGciOiJIUzI1NiJ9.eyJlbnRpdGxlbWVudHMiOltdfQ.signature",
      status = ConsentStatus.received.toString
    ),
    List($AuthenticatedUserIsRequired, InvalidJsonFormat, ConsentNotFound, ConsentDoesNotMatchStandard,
      ConsentStatusIssue, ConsentDoesNotMatchUser, ConsentJwtUnreadable, ConsentAccountsAlreadyNamed,
      ConsentAccountAccessDoesNotFit, ConsentAccountNotHeldByUser, InvalidConnectorResponse, UnknownError),
    List(apiTagConsent, apiTagPSD2AIS),
    None,
    http4sPartialFunction = Some(updateMyConsentAccountAccess)
  )
}

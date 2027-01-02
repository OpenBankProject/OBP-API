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

package code.api.berlin.group.v1_3

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import cats.data.{Kleisli, OptionT}
import cats.effect._
import code.api.Constant.SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID // view checked before funds are confirmed
import code.api.berlin.group.ConstantsBG
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3._
import code.api.util.APIUtil._
import code.api.util.ApiTag._
import code.api.util.ErrorMessages._
import code.api.util.CustomJsonFormats
import code.api.util.{ApiTag, NewStyle}
import code.api.util.http4s.Http4sRequestAttributes.{EndpointHelpers, RequestOps}
import code.fx.fx
import code.model.toUserExtended // gives User.hasViewAccess, used by the account access check
import code.util.Helper
import code.util.Helper.MdcLoggable
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model.{BankIdAccountId, ViewId} // for the account access check
import com.openbankproject.commons.util.json
import org.json4s.Formats
import org.http4s._
import org.http4s.dsl.io._

import scala.collection.mutable.ArrayBuffer

object Http4sBGv13PIIS extends MdcLoggable {

  type HttpF[A] = OptionT[IO, A]

  implicit val formats: Formats = CustomJsonFormats.formats

  // ResourceDoc example bodies are written as `json.parse(...)` (JValue). Since the json4s
  // migration, JValue itself extends scala.Product, so an implicit JValue => JvalueCaseClass
  // conversion never fires. Each example body is therefore wrapped explicitly in
  // JvalueCaseClass(...) so resource-docs serialization takes its special-case path (no field
  // reflection; the jvalueToCaseclass wrapper key is stripped) instead of reflecting on a raw JObject.

  val implementedInApiVersion = ConstantsBG.berlinGroupVersion1
  val resourceDocs = ArrayBuffer[ResourceDoc]()

  val bgV13Prefix = Root / ConstantsBG.berlinGroupVersion1.urlPrefix / ConstantsBG.berlinGroupVersion1.apiShortVersion

  // ── POST /funds-confirmations ─────────────────────────────────────
  // Lift source: code.api.builder.ConfirmationOfFundsServicePIISApi.checkAvailabilityOfFunds
  // Auth: authenticatedAccess → AuthenticatedUserIsRequired in the error list; user resolved by ResourceDocMiddleware.
  val checkAvailabilityOfFunds: Http4sRoute = Http4sRoute {
    case req @ POST -> `bgV13Prefix` / "funds-confirmations" =>
      EndpointHelpers.executeAndRespond(req) { cc =>
        val callContext = Some(cc)
        // The caller, for the account access check below (middleware has already required a login).
        val u = cc.user.openOrThrowException(AuthenticatedUserIsRequired)
        for {
          _ <- passesPsd2Aisp(callContext)
          checkAvailabilityOfFundsJson <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the $CheckAvailabilityOfFundsJson ", 400, callContext) {
            json.parse(cc.httpBody.getOrElse("")).extractAs[CheckAvailabilityOfFundsJson]
          }

          requestAccountAmount <- NewStyle.function.tryons(s"$InvalidNumber Current input is  ${checkAvailabilityOfFundsJson.instructedAmount.amount} ", 400, callContext) {
            // only a plain decimal is taken, so the amount is cheap to work with
            val amount = checkAvailabilityOfFundsJson.instructedAmount.amount
            require(Http4sBGv13PIS.PlainDecimalAmount.pattern.matcher(amount).matches(), s"not a plain decimal: $amount")
            BigDecimal(amount)
          }
          // funds are only confirmed for an amount above zero
          _ <- Helper.booleanToFuture(s"${NotPositiveAmount} Current input is: '${requestAccountAmount}'", cc = callContext) {
            requestAccountAmount > BigDecimal("0")
          }

          requestAccountCurrency = checkAvailabilityOfFundsJson.instructedAmount.currency

          _ <- Helper.booleanToFuture(s"${InvalidISOCurrencyCode} Current input is: '${requestAccountCurrency}'", cc = callContext) {
            isValidCurrencyISOCode(requestAccountCurrency)
          }

          requestAccountIban = checkAvailabilityOfFundsJson.account.iban
          (bankAccount, callContext) <- NewStyle.function.getBankAccountByIban(requestAccountIban, callContext)
          // The caller must have the ReadBalancesBerlinGroup view on the account (granted directly or by a consent).
            // TODO Note: here we are checking the view access by name of the ID (rather than checking the view has access to the fields)
          _ <- Helper.booleanToFuture(s"$NoViewReadAccountsBerlinGroup ${SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID}. account : ${bankAccount.accountId}", 403, callContext) {
            u.hasViewAccess(BankIdAccountId(bankAccount.bankId, bankAccount.accountId), ViewId(SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID), callContext)
          }
          currentAccountCurrency = bankAccount.currency
          currentAccountBalance = bankAccount.balance

          // From change from requestAccount Currency to currentBankAccount Currency
          rate = fx.exchangeRate(requestAccountCurrency, currentAccountCurrency, Some(bankAccount.bankId.value), callContext)

          _ <- Helper.booleanToFuture(s"$InvalidCurrency The requested currency conversion (${requestAccountCurrency} to ${currentAccountCurrency}) is not supported.", cc = callContext) {
            rate.isDefined
          }

          requestChangedCurrencyAmount = fx.convert(requestAccountAmount, rate, currentAccountCurrency)

          fundsAvailable = (currentAccountBalance >= requestChangedCurrencyAmount)

        } yield {
          com.openbankproject.commons.util.JsonAliases.parse(s"""{
               "fundsAvailable" : $fundsAvailable
             }""")
        }
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(checkAvailabilityOfFunds),
    "POST",
    "/funds-confirmations",
    "Confirmation of Funds Request",
    s"""  ${mockedDataText(false)}
Creates a confirmation of funds request at the ASPSP. Checks whether a specific amount is available at point
of time of the request on an account linked to a given tuple card issuer(TPP)/card number, or addressed by
IBAN and TPP respectively. If the related extended services are used a conditional Consent-ID is contained
in the header. This field is contained but commented out in this specification.     """,
    JvalueCaseClass(json.parse(
      """{
       "instructedAmount" : {
         "amount" : "123",
         "currency" : "EUR"
       },
       "account" : {
         "iban" : "GR12 1234 5123 4511 3981 4475 477",
       }
      }""")),
    JvalueCaseClass(json.parse(
      """{
       "fundsAvailable" : true
      }""")),
    // 403 NoViewReadAccountsBerlinGroup when the caller has no ReadBalancesBerlinGroup view on the account
    // 400 InvalidNumber or NotPositiveAmount when the amount is not a plain decimal above zero
    List(AuthenticatedUserIsRequired, InvalidNumber, NotPositiveAmount, NoViewReadAccountsBerlinGroup, UnknownError),
    ApiTag("Confirmation of Funds Service (PIIS)") :: apiTagBerlinGroupM :: Nil,
    http4sPartialFunction = Some(checkAvailabilityOfFunds)
  )

  lazy val routesInOrder: List[Http4sHandler] = List(
    checkAvailabilityOfFunds
  )

  lazy val routes: HttpRoutes[IO] = Http4sRoute.chain(routesInOrder)
}

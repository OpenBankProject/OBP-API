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

package code.api.UKOpenBanking

import java.util.Date

import code.api.util.{APIUtil, CallContext, JwtUtil, OBPFromDate, OBPQueryParam, OBPToDate, OBPTransactionDirection}
import code.consent.Consents
import code.model.ModeratedTransaction
import com.openbankproject.commons.model.{AccountId, BankId, BankIdAccountId, User, ViewId}

/**
 * How UK Open Banking writes a signed amount.
 *
 * The standard splits sign from magnitude: `Amount` is unsigned — `OBActiveCurrencyAndAmount_SimpleType`
 * is `^\d{1,13}$|^\d{1,13}\.\d{1,5}$`, which no negative string matches — and the direction is carried
 * beside it in `CreditDebitIndicator` (`OBCreditDebitCode`, `Credit` | `Debit`). OBP holds the same fact
 * the other way round, as one signed BigDecimal, so every UK response has to split it.
 *
 * Shared by the v3.1 and v4.0.1 factories: the two used to hardcode `"Credit"` next to a signed amount,
 * which reported a debit of 25 as a credit of -25 — wrong in both fields at once. One copy so they
 * cannot drift back apart.
 */
object UKAmounts {

  /** `Credit` or `Debit` for a signed amount. Zero is a credit, as the standard says explicitly. */
  def creditDebitIndicator(amount: BigDecimal): String =
    if (amount < 0) "Debit" else "Credit"

  def creditDebitIndicator(amount: Option[BigDecimal]): String =
    creditDebitIndicator(amount.getOrElse(BigDecimal(0)))

  /**
   * The magnitude, as the unsigned decimal string the `Amount` field's pattern allows.
   *
   * toPlainString, not toString: BigDecimal renders a negative scale in scientific notation, so
   * BigDecimal("1E+3").toString is "1E+3" -- which the pattern this exists to satisfy rejects.
   */
  def unsignedAmount(amount: BigDecimal): String = amount.abs.bigDecimal.toPlainString

  def unsignedAmount(amount: Option[BigDecimal]): String =
    unsignedAmount(amount.getOrElse(BigDecimal(0)))

  /**
   * The same split for an amount OBP already holds as a string (balances come through that way).
   * An unparseable value is passed through untouched rather than turned into a fabricated zero.
   */
  def unsignedAmountString(amount: String): String =
    scala.util.Try(BigDecimal(amount)).map(unsignedAmount).getOrElse(amount)

  def creditDebitIndicatorOfString(amount: String): String =
    scala.util.Try(BigDecimal(amount)).map(creditDebitIndicator).getOrElse("Credit")

  /**
   * Whether a transaction of this amount is inside the directions a consent granted.
   *
   * `ReadTransactionsCredits` and `ReadTransactionsDebits` are independently selectable Permissions,
   * and they restrict which rows come back rather than which fields are visible -- a PSU who grants
   * only Credits sees the same fields, on credit rows alone. Granting both, or neither, places no
   * direction restriction: neither is the plain `ReadTransactionsBasic`/`Detail` case, both is the
   * TPP asking for everything.
   *
   * Reads the direction through creditDebitIndicator rather than testing the sign again here, so the
   * row a response labels `Debit` is exactly the row this admits under Debits.
   *
   * A missing amount admits nothing. The input is already moderated, so None means the view withheld
   * `CAN_SEE_TRANSACTION_AMOUNT` rather than that the amount is zero -- and creditDebitIndicator maps
   * None to `Credit` for labelling, which as a permission test would hand every debit to a
   * Credits-only consent. There is no direction to check without the amount, so refuse instead:
   * a short response is recoverable, a leaked one is not.
   */
  def admitsDirection(amount: Option[BigDecimal], grantsCredits: Boolean, grantsDebits: Boolean): Boolean =
    if (grantsCredits == grantsDebits) true
    else amount.exists(a => creditDebitIndicator(a) == (if (grantsCredits) "Credit" else "Debit"))

  /**
   * Whether the caller holds a given direction view on this account.
   *
   * A soft check: the answer is a fact about the consent's scope, not a refusal. The endpoints
   * already resolved a Detail-or-Basic view to read with, so a caller holding neither direction view
   * is not an error -- it simply has no direction restriction.
   */
  def grantsView(
    viewId: String,
    bankId: BankId,
    accountId: AccountId,
    user: User,
    callContext: CallContext
  ): Boolean =
    APIUtil.checkViewAccessAndReturnView(
      ViewId(viewId), BankIdAccountId(bankId, accountId), Some(user), Some(callContext)).isDefined

  /**
   * The query restriction matching the directions a consent granted, if any.
   *
   * Pushed into the query so the database applies the direction and the page limit together.
   * Filtering an already-limited page instead would hand the TPP a short page it cannot tell from
   * the end of the data, and with an offset would make rows unreachable entirely: a Credits-only
   * consent on an account whose first page is all debits would see nothing at all.
   *
   * None when both directions are granted or neither, which is no restriction.
   */
  def directionQueryParam(grantsCredits: Boolean, grantsDebits: Boolean): List[OBPQueryParam] =
    if (grantsCredits == grantsDebits) Nil
    else List(OBPTransactionDirection(credits = grantsCredits))

  /**
   * admitsDirection over a transaction list, shared by the v3.1 and v4.0.1 endpoints.
   *
   * Still applied after directionQueryParam has narrowed the query, and deliberately so: a
   * connector other than the mapped one may ignore the query param, and this is what enforces the
   * consent's scope regardless of what the connector chose to return.
   */
  def filterByGrantedDirections(
    transactions: List[ModeratedTransaction],
    grantsCredits: Boolean,
    grantsDebits: Boolean
  ): List[ModeratedTransaction] =
    if (grantsCredits == grantsDebits) transactions
    else transactions.filter(t => admitsDirection(t.amount, grantsCredits, grantsDebits))

  /** The transaction dates the request's consent allows; None means no limit. */
  def consentDateWindow(cc: CallContext): (Option[Date], Option[Date]) = {
    val consentId = cc.ukConsentId.orElse(
      cc.authReqHeaderField.map(_.replaceFirst("Bearer\\s+", ""))
        .flatMap(JwtUtil.getOptionalClaim("consent_id", _)))
    consentId.flatMap(Consents.consentProvider.vend.getConsentByConsentId(_).toOption) match {
      case Some(c) => (Option(c.transactionFromDateTime), Option(c.transactionToDateTime))
      case None => (None, None)
    }
  }

  /** The request's date params, narrowed to the consent's dates. */
  def dateWindowQueryParams(
    params: List[OBPQueryParam],
    window: (Option[Date], Option[Date])
  ): List[OBPQueryParam] = {
    val (from, to) = window
    val requestedFrom = params.collectFirst { case OBPFromDate(d) => d }
    val requestedTo = params.collectFirst { case OBPToDate(d) => d }
    val narrowedFrom = (requestedFrom.toList ++ from).sortBy(_.getTime).lastOption
    val narrowedTo = (requestedTo.toList ++ to).sortBy(_.getTime).headOption
    params.filter {
      case _: OBPFromDate | _: OBPToDate => false
      case _ => true
    } ++ narrowedFrom.map(OBPFromDate.apply) ++ narrowedTo.map(OBPToDate.apply)
  }

  // keeps only rows inside the consent's dates, whatever the connector returned
  def filterByConsentDates(
    transactions: List[ModeratedTransaction],
    window: (Option[Date], Option[Date])
  ): List[ModeratedTransaction] = window match {
    case (None, None) => transactions
    case (from, to) => transactions.filter(t => t.finishDate.exists(d =>
      from.forall(!d.before(_)) && to.forall(!d.after(_))))
  }
}

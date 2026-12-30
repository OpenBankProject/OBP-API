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

package code.bankconnectors.opencorridor

import org.json4s._
import code.api.ChargePolicy
import code.api.util.APIUtil.getScaMethodAtInstance
import code.api.util.ErrorMessages._
import code.api.util.{APIUtil, CallContext, NewStyle, RowLocks}
import code.api.v1_2_1.BankRoutingJsonV121
import code.api.v7_0_0.Http4s700RoutingPolicy
import code.api.v7_0_0.JSONFactory700.{OpenCorridorBeneficiaryBankJsonV700, OpenCorridorPromiseJsonV700, OpenCorridorRouteJsonV700, PostOpenCorridorPromiseJsonV700, TransactionRequestBodyOpenCorridorJsonV700}
import code.opencorridorroutes.{HubChoice, HubChoiceOutcome, OnwardRoutes, RoutingPolicies}
import code.util.Helper
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.dto.{OpenCorridorAccountRouting, OpenCorridorBankRouting, OpenCorridorBeneficiary, OpenCorridorMoneyValue, OpenCorridorOnward, OpenCorridorOriginator, OutBoundOpenCorridorCreditNotification}
import com.openbankproject.commons.model._
import com.openbankproject.commons.model.enums.ChallengeType.OBP_TRANSACTION_REQUEST_CHALLENGE
import com.openbankproject.commons.model.enums.{TransactionRequestAttributeType, TransactionRequestStatus, TransactionRequestTypes}
import code.messageoutbox.MessageOutbox
import code.transactionrequests.MappedTransactionRequest
import net.liftweb.common.{Box, Empty, Failure, Full}

import java.util.Date
import org.json4s.native.Serialization.write
import org.json4s.NoTypeHints
import org.json4s.native.Serialization
import net.liftweb.util.StringHelpers

import scala.concurrent.Future

// OPEN_CORRIDOR_PROMISE Transaction Request — Travel-Rule-friendly payment.
//
// Money-movement is identical to SIMPLE today (same beneficiary routing shape).
// What's distinct is the mandatory `originator` block, persisted alongside the TR
// and surfaced on v7 responses. Lives in its own package so future Open Corridor
// extensions (Cardano Promise, netting, settlement) have a home that does not bloat
// `LocalMappedConnector`.
object OpenCorridorProcessor {

  /** The Transaction Request attribute that holds the onward leg of a payment through a hub, as OpenCorridorOnward JSON. */
  val OnwardAttributeName = "open_corridor_onward"

  // Create an OPEN_CORRIDOR_PROMISE Transaction Request: validate the originator block,
  // resolve the destination counterparty (via the same getOrCreateCounterparty
  // path SIMPLE uses), persist the TR with the originator side-car, and return it
  // with the route the payment takes.
  def create(
    user: User,
    bankId: BankId,
    accountId: AccountId,
    viewId: ViewId,
    fromAccount: BankAccount,
    body: TransactionRequestBodyOpenCorridorJsonV700,
    callContext: Option[CallContext]
  ): Future[(TransactionRequest, OpenCorridorRouteJsonV700, Option[CallContext])] = {

    val transactionRequestType = TransactionRequestType("OPEN_CORRIDOR_PROMISE")

    for {
      _ <- Helper.booleanToFuture(s"$InvalidJsonValue originator.name must be non-empty", cc = callContext) {
        body.originator.name.trim.nonEmpty
      }
      _ <- Helper.booleanToFuture(s"$InvalidJsonValue originator.address must be non-empty", cc = callContext) {
        body.originator.address.trim.nonEmpty
      }
      _ <- Helper.booleanToFuture(s"$InvalidJsonValue originator.account_routing.scheme must be non-empty", cc = callContext) {
        body.originator.account_routing.scheme.trim.nonEmpty
      }
      _ <- Helper.booleanToFuture(s"$InvalidJsonValue originator.account_routing.address must be non-empty", cc = callContext) {
        body.originator.account_routing.address.trim.nonEmpty
      }

      (toCounterparty, callContext) <- NewStyle.function.getOrCreateCounterparty(
        name = body.to.name,
        description = body.to.description,
        currency = body.value.currency,
        createdByUserId = user.userId,
        thisBankId = bankId.value,
        thisAccountId = accountId.value,
        thisViewId = viewId.value,
        otherBankRoutingScheme = StringHelpers.snakify(body.to.other_bank_routing_scheme).toUpperCase,
        otherBankRoutingAddress = body.to.other_bank_routing_address,
        otherBranchRoutingScheme = StringHelpers.snakify(body.to.other_branch_routing_scheme).toUpperCase,
        otherBranchRoutingAddress = body.to.other_branch_routing_address,
        otherAccountRoutingScheme = StringHelpers.snakify(body.to.other_account_routing_scheme).toUpperCase,
        otherAccountRoutingAddress = body.to.other_account_routing_address,
        otherAccountSecondaryRoutingScheme = StringHelpers.snakify(body.to.other_account_secondary_routing_scheme).toUpperCase,
        otherAccountSecondaryRoutingAddress = body.to.other_account_secondary_routing_address,
        callContext
      )
      // Resolve the far BANK only — it must be registered here (the corridor
      // registry is what OBP-API authoritatively knows), and its id is stamped
      // on the TR as mTo_BankId, which the settle-pair netting selects by. The
      // beneficiary ACCOUNT is deliberately NOT resolved: it lives in the far
      // bank's CBS and is validated by the beneficiary Bank Node at credit
      // time — requiring it to exist in OBP-API would demand an integration to
      // the far bank's account list.
      //
      // When the bank `to` names is not a member, the payment goes through a
      // hub: a member with an onward route to it, which the sending bank's
      // routing policy allows. The hub is then the bank this payment is made
      // to, and the beneficiary bank is recorded separately (onward).
      _ <- Helper.booleanToFuture(s"$InvalidJsonValue beneficiary_currency: ${body.beneficiary_currency.getOrElse("")} is not a known currency code", cc = callContext) {
        body.beneficiary_currency.forall(currency => APIUtil.isValidCurrencyISOCode(currency.trim.toUpperCase))
      }
      (toBank, onward, callContext) <- resolveRoute(
        bankId,
        StringHelpers.snakify(body.to.other_bank_routing_scheme).toUpperCase,
        body.to.other_bank_routing_address,
        body,
        callContext
      )
      // A corridor is inter-bank by definition: a same-bank "promise" needs no
      // Travel-Rule relay and can never be settled (settlement is pairwise).
      _ <- Helper.booleanToFuture(s"$OpenCorridorSameBankNotAllowed", cc = callContext) {
        toBank.bankId.value != bankId.value
      }
      // Routing-only carrier for the TR row and charge plumbing. No Transaction
      // ever posts against it: promises are held at PENDING (getStatus) and the
      // net later moves between the settlement accounts, which the settle-pair
      // step resolves separately.
      toAccount = BankAccountCommons(
        accountId = AccountId(body.to.other_account_routing_address),
        accountType = "",
        balance = 0,
        currency = body.value.currency,
        name = body.to.name,
        label = "",
        number = "",
        bankId = toBank.bankId,
        lastUpdate = new Date(),
        branchId = "",
        accountRoutings = List(
          AccountRouting(
            StringHelpers.snakify(body.to.other_account_routing_scheme).toUpperCase,
            body.to.other_account_routing_address)) ++
          (if (body.to.other_account_secondary_routing_scheme.trim.nonEmpty)
            List(AccountRouting(
              StringHelpers.snakify(body.to.other_account_secondary_routing_scheme).toUpperCase,
              body.to.other_account_secondary_routing_address))
          else Nil),
        accountRules = List.empty,
        accountHolder = body.to.name
      )
      _ <- Helper.booleanToFuture(s"$CounterpartyBeneficiaryPermit", cc = callContext) {
        toCounterparty.isBeneficiary
      }
      _ <- Helper.booleanToFuture(s"$InvalidChargePolicy", cc = callContext) {
        ChargePolicy.values.contains(ChargePolicy.withName(body.charge_policy))
      }

      transDetailsSerialized <- NewStyle.function.tryons(UnknownError, 400, callContext) {
        write(body)(Serialization.formats(NoTypeHints))
      }

      (createdTransactionRequest, callContext) <- NewStyle.function.createTransactionRequestv400(
        user,
        viewId,
        fromAccount,
        toAccount,
        transactionRequestType,
        body,
        transDetailsSerialized,
        body.charge_policy,
        Some(OBP_TRANSACTION_REQUEST_CHALLENGE),
        getScaMethodAtInstance(transactionRequestType.value).toOption,
        None,
        callContext
      )
      _ <- code.bankconnectors.LocalMappedConnectorInternal.recordTransactionRequestCounterparty(createdTransactionRequest.id, toCounterparty)
      // The onward leg is kept with the Transaction Request, so the hub's credit notification can carry it later.
      callContext <- onward match {
        case Some(onwardLeg) =>
          NewStyle.function.createTransactionRequestAttributes(
            bankId, createdTransactionRequest.id,
            List(TransactionRequestAttributeJsonV400(OnwardAttributeName, TransactionRequestAttributeType.STRING.toString,
              Serialization.write(onwardLeg))),
            isPersonal = false, callContext
          ).map(_._2)
        case None => Future.successful(callContext)
      }
    } yield (createdTransactionRequest, routeJson(toBank, onward, body), callContext)
  }

  /** The route a payment takes, as the v7.0.0 response shows it. */
  private def routeJson(toBank: Bank, onward: Option[OpenCorridorOnward], body: TransactionRequestBodyOpenCorridorJsonV700): OpenCorridorRouteJsonV700 =
    onward match {
      case Some(onwardLeg) =>
        OpenCorridorRouteJsonV700(
          via_hub = true,
          next_bank_id = toBank.bankId.value,
          beneficiary_bank = Some(OpenCorridorBeneficiaryBankJsonV700(
            full_name = onwardLeg.beneficiary_bank_full_name,
            bank_routings = onwardLeg.beneficiary_bank_routings.map(routing => BankRoutingJsonV121(routing.scheme, routing.address)),
            obp_host = onwardLeg.obp_host,
            country = onwardLeg.country
          )),
          beneficiary_value = AmountOfMoneyJsonV121(onwardLeg.beneficiary_value.currency, onwardLeg.beneficiary_value.amount),
          rate = onwardLeg.rate
        )
      case None =>
        OpenCorridorRouteJsonV700(
          via_hub = false,
          next_bank_id = toBank.bankId.value,
          beneficiary_bank = None,
          beneficiary_value = body.value,
          rate = None
        )
    }

  // The bank a payment is made to, and its onward leg when that bank is a hub.
  //
  // A member that `to` names is paid directly. OBP-scheme routing names a
  // bank_id, which only means something on this OBP instance, so it can only
  // name a member. Any other scheme, such as BIC, is looked up among the
  // banks' bank routings by RoutingRules, which also reports a bank that
  // holds two different BICs and a routing that more than one bank has. A
  // routing no member has is looked up among the onward routes (HubChoice).
  private def resolveRoute(
    sendingBankId: BankId,
    scheme: String,
    address: String,
    body: TransactionRequestBodyOpenCorridorJsonV700,
    callContext: Option[CallContext]
  ): Future[(Bank, Option[OpenCorridorOnward], Option[CallContext])] = {
    val beneficiaryCurrency = body.beneficiary_currency.map(_.trim.toUpperCase).filter(_.nonEmpty)
    val convertsCurrency = beneficiaryCurrency.exists(_ != body.value.currency.trim.toUpperCase)
    // A member is paid directly, in the currency sent: only a hub converts.
    def direct(member: Bank, cc: Option[CallContext]): Future[(Bank, Option[OpenCorridorOnward], Option[CallContext])] =
      Helper.booleanToFuture(s"$OpenCorridorDirectPaymentCannotConvert", cc = cc)(!convertsCurrency)
        .map(_ => (member, None, cc))
    if (code.api.Constant.isImplicitOBPBankScheme(scheme))
      NewStyle.function.getBank(BankId(address), callContext).flatMap { case (member, cc) => direct(member, cc) }
    else
      NewStyle.function.getBanks(callContext).flatMap { case (banks, cc) =>
        code.api.util.RoutingRules.findBank(banks, scheme, address) match {
          case Full(member) => direct(member, cc)
          case failure: Failure =>
            Future((APIUtil.unboxFullOrFail[Bank](failure, cc, s"$BankNotFound bank_routing: $scheme $address", 404), Option.empty[OpenCorridorOnward], cc))
          case Empty => throughHub(sendingBankId, scheme, address, body, beneficiaryCurrency, banks, cc)
        }
      }
  }

  // The hub for a payment to a bank that is not a member, chosen from the
  // valid onward routes within the sending bank's routing policy.
  private def throughHub(
    sendingBankId: BankId,
    scheme: String,
    address: String,
    body: TransactionRequestBodyOpenCorridorJsonV700,
    beneficiaryCurrency: Option[String],
    banks: List[Bank],
    callContext: Option[CallContext]
  ): Future[(Bank, Option[OpenCorridorOnward], Option[CallContext])] =
    for {
      amount <- NewStyle.function.tryons(s"$InvalidJsonValue value.amount must be a decimal number", 400, callContext) {
        BigDecimal(body.value.amount.trim)
      }
      // an amount such as 1E999 is refused here, before it is written out in full
      _ <- Helper.booleanToFuture(s"$InvalidJsonValue value.amount must have at most 30 digits before the decimal point and 30 after it", cc = callContext) {
        amount.scale <= 30 && amount.precision.toLong - amount.scale <= 30
      }
      policy =RoutingPolicies.forBank(sendingBankId.value)
      outcome = HubChoice.choose(
        sendingBankId = sendingBankId.value,
        scheme = scheme,
        address = address,
        currency = body.value.currency,
        amount = amount,
        beneficiaryCurrency = beneficiaryCurrency,
        validRoutes = OnwardRoutes.allValid(),
        policy = policy,
        approvedHubBankIds = Http4s700RoutingPolicy.approvedHubBankIds(policy, banks),
        decimalPlaces = currency => code.util.Helper.currencyDecimalPlaces(currency)
      )
      chosen <- outcome match {
        case HubChoiceOutcome.Chosen(chosenHub) => Future.successful(chosenHub)
        case HubChoiceOutcome.NoRoute(reason) =>
          Future(APIUtil.unboxFullOrFail[code.opencorridorroutes.ChosenHub](Empty, callContext, s"$OpenCorridorNoOnwardRoute Reason: $reason.", 404))
        case HubChoiceOutcome.ConflictingRoutes(reason) =>
          Future(APIUtil.unboxFullOrFail[code.opencorridorroutes.ChosenHub](Empty, callContext, s"$OpenCorridorConflictingOnwardRoutes Reason: $reason.", 400))
        case HubChoiceOutcome.NotAllowedByPolicy(reason) =>
          Future(APIUtil.unboxFullOrFail[code.opencorridorroutes.ChosenHub](Empty, callContext, s"$OpenCorridorRouteNotAllowedByPolicy Reason: $reason.", 400))
      }
      hub = banks.find(_.bankId.value == chosen.hubBankId)
      hubBank <- Future(APIUtil.unboxFullOrFail[Bank](Box(hub), callContext, s"$BankNotFound bank_id: ${chosen.hubBankId}", 404))
    } yield {
      val onwardLeg = OpenCorridorOnward(
        beneficiary_bank_full_name = chosen.route.fullName,
        beneficiary_bank_routings = chosen.route.bankRoutings.map(routing => OpenCorridorBankRouting(routing.scheme, routing.address)),
        obp_host = chosen.route.obpHost,
        country = chosen.route.country,
        beneficiary_value = OpenCorridorMoneyValue(chosen.beneficiaryCurrency, chosen.beneficiaryAmount.bigDecimal.toPlainString),
        rate = chosen.rate.map(_.bigDecimal.toPlainString)
      )
      (hubBank, Some(onwardLeg), callContext)
    }

  // ─── Promise report-back (salt relay intake) ────────────────────────────────
  //
  // Transaction Request attribute names carrying the on-chain promise evidence.
  // The evidence triplet (commitment, salt, preimage) is opaque to OBP-API: it is
  // stored verbatim and relayed to the beneficiary bank in obp_credit_notification,
  // where the receiving Bank Node recomputes SHA-256(salt ‖ preimage) against the
  // on-chain commitment and refuses to credit on a mismatch.
  val PromiseAttributeTxHash     = "open_corridor_tx_hash"
  val PromiseAttributeBlockchain = "open_corridor_blockchain"
  val PromiseAttributeCommitment = "open_corridor_commitment"
  val PromiseAttributeSalt       = "open_corridor_salt"
  val PromiseAttributePreimage   = "open_corridor_preimage"
  // Audit side-car: who attached the evidence, and when.
  val PromiseAttributeReportedBy = "open_corridor_promise_reported_by"
  val PromiseAttributeReportedAt = "open_corridor_promise_reported_at"

  private val promiseEvidenceAttributeNames = Set(
    PromiseAttributeTxHash, PromiseAttributeBlockchain,
    PromiseAttributeCommitment, PromiseAttributeSalt, PromiseAttributePreimage
  )

  // Attach the Bank Node's on-chain promise evidence to a PENDING OPEN_CORRIDOR_PROMISE
  // Transaction Request. Idempotent: re-reporting identical evidence returns the stored
  // record; differing evidence is refused (OBP-40053) — evidence is append-once, so a
  // recorded commitment can never be silently replaced after the fact.
  def attachPromiseEvidence(
    user: User,
    bankId: BankId,
    accountId: AccountId,
    transactionRequestId: TransactionRequestId,
    body: PostOpenCorridorPromiseJsonV700,
    callContext: Option[CallContext]
  ): Future[(OpenCorridorPromiseJsonV700, Option[CallContext])] = {
    val submittedEvidence = Map(
      PromiseAttributeTxHash     -> body.tx_hash,
      PromiseAttributeBlockchain -> body.blockchain,
      PromiseAttributeCommitment -> body.commitment,
      PromiseAttributeSalt       -> body.salt,
      PromiseAttributePreimage   -> body.preimage
    )
    for {
      _ <- Helper.booleanToFuture(
        s"$InvalidJsonValue tx_hash, blockchain, commitment, salt and preimage must all be non-empty",
        cc = callContext) {
        submittedEvidence.values.forall(_.trim.nonEmpty)
      }
      (tr, callContext) <- NewStyle.function.getTransactionRequestImpl(transactionRequestId, callContext)
      // Row lock for the rest of the request transaction: closes the race where two
      // concurrent report-backs both see "no evidence yet" and both write.
      hasLock <- RowLocks.lockTransactionRequest(transactionRequestId.value)
      _ <- Helper.booleanToFuture(TransactionRequestLockFailed, cc = callContext)(hasLock)
      _ <- Helper.booleanToFuture(
        s"$InvalidTransactionRequestId Transaction Request ${transactionRequestId.value} does not belong to BANK_ID ${bankId.value} and ACCOUNT_ID ${accountId.value}.",
        cc = callContext) {
        tr.from.bank_id == bankId.value && tr.from.account_id == accountId.value
      }
      _ <- Helper.booleanToFuture(s"$OpenCorridorPromiseTypeMismatch Current type: ${tr.`type`}.", cc = callContext) {
        tr.`type` == TransactionRequestTypes.OPEN_CORRIDOR_PROMISE.toString
      }
      _ <- Helper.booleanToFuture(s"$OpenCorridorPromiseNotPending Current status: ${tr.status}.", cc = callContext) {
        tr.status == TransactionRequestStatus.PENDING.toString
      }
      // The receiving bank checks who signed the promise against the wallet this bank published, so a bank with none cannot report a promise.
      signerAddress = publishedWalletOf(bankId.value).getOrElse("")
      _ <- Helper.booleanToFuture(s"$OpenCorridorSignerWalletMissing BANK_ID: ${bankId.value}", cc = callContext) {
        signerAddress.nonEmpty
      }
      (existingAttributes, callContext) <- NewStyle.function.getTransactionRequestAttributes(bankId, transactionRequestId, callContext)
      existingEvidence = existingAttributes
        .filter(attribute => promiseEvidenceAttributeNames.contains(attribute.name))
        .map(attribute => attribute.name -> attribute.value).toMap
      _ <- Helper.booleanToFuture(OpenCorridorPromiseEvidenceConflict, cc = callContext) {
        existingEvidence.isEmpty || existingEvidence == submittedEvidence
      }
      (promiseJson, callContext) <-
        if (existingEvidence.isEmpty) {
          val reportedAt = APIUtil.DateWithMsFormat.format(new Date())
          val attributes = (submittedEvidence
            + (PromiseAttributeReportedBy -> user.userId)
            + (PromiseAttributeReportedAt -> reportedAt))
            .toList.map { case (name, value) =>
              TransactionRequestAttributeJsonV400(name, TransactionRequestAttributeType.STRING.toString, value)
            }
          NewStyle.function.createTransactionRequestAttributes(
            bankId, transactionRequestId, attributes, isPersonal = false, callContext
          ) map { case (_, callContext) =>
            // First attach only (idempotent redeliveries skip this branch): the
            // promise now exists on-chain, so the beneficiary bank gets its
            // evidence-bearing credit notification immediately — the promise is
            // what gives it the confidence to pay out ahead of settlement.
            enqueueCreditNotification(transactionRequestId, submittedEvidence, onwardOf(existingAttributes), bankId.value, signerAddress)
            (buildPromiseJson(tr, submittedEvidence, user.userId, reportedAt), callContext)
          }
        } else {
          // Idempotent redelivery: identical evidence already attached — return the stored record.
          val reportedBy = existingAttributes.find(_.name == PromiseAttributeReportedBy).map(_.value).getOrElse("")
          val reportedAt = existingAttributes.find(_.name == PromiseAttributeReportedAt).map(_.value).getOrElse("")
          Future.successful((buildPromiseJson(tr, existingEvidence, reportedBy, reportedAt), callContext))
        }
    } yield (promiseJson, callContext)
  }

  private implicit val wireFormats: Formats = Serialization.formats(NoTypeHints)

  /** Build and enqueue the `obp_credit_notification` for a promise whose evidence
    * was just attached. The outbox row's correlation id is the promise TR id
    * (settlement-scoped messages use the settlement id there instead). */
  private def enqueueCreditNotification(
    transactionRequestId: TransactionRequestId,
    evidence: Map[String, String],
    onward: Option[OpenCorridorOnward],
    signerBankId: String,
    signerAddress: String
  ): Unit =
    MappedTransactionRequest
      .findByTransactionRequestId(transactionRequestId.value)
      .foreach { row =>
        // The CBS is asked to credit a specific customer: name + account
        // routing, read back from the promise TR's stored create body
        // (`mDetails`). Absent only when a legacy row predates the field.
        val beneficiary = scala.util.Try(org.json4s.native.JsonMethods.parse(row.details))
          .toOption.flatMap { details =>
            def str(field: JValue): Option[String] = field match {
              case JString(s) if s.trim.nonEmpty => Some(s)
              case _ => None
            }
            str(details \ "to" \ "other_account_routing_address").map { address =>
              OpenCorridorBeneficiary(
                name = str(details \ "to" \ "name").getOrElse(""),
                account_routing = OpenCorridorAccountRouting(
                  scheme = str(details \ "to" \ "other_account_routing_scheme").getOrElse(""),
                  address = address
                )
              )
            }
          }
        val wireBody = OutBoundOpenCorridorCreditNotification(
          transaction_request_id = transactionRequestId.value,
          value = OpenCorridorMoneyValue(row.bodyValueCurrency, row.bodyValueAmount),
          description = Option(row.bodyDescription).filter(_.nonEmpty),
          originator = Option(row.originatorName).filter(_.nonEmpty).map(name =>
            OpenCorridorOriginator(name, Option(row.originatorAddress).filter(_.nonEmpty))),
          beneficiary = beneficiary,
          return_of = scala.util.Try(org.json4s.native.JsonMethods.parse(row.details))
            .toOption.flatMap(_ \ "return_of" match {
              case JString(s) if s.trim.nonEmpty => Some(s)
              case _ => None
            }),
          netting_snapshot_id = None,
          promise_id = evidence.get(PromiseAttributeTxHash),
          promise_blockchain = evidence.get(PromiseAttributeBlockchain),
          promise_commitment = evidence.get(PromiseAttributeCommitment),
          promise_salt = evidence.get(PromiseAttributeSalt),
          promise_preimage = evidence.get(PromiseAttributePreimage),
          // The bank that wrote the promise, and the wallet it published, so the receiving node can check who signed the promise on the chain.
          promise_signer_bank_id = signerBankId,
          promise_signer_address = signerAddress,
          onward = onward
        )
        MessageOutbox.enqueue(
          MessageOutbox.TYPE_OPEN_CORRIDOR, transactionRequestId.value,
          MessageOutbox.SUBJECT_TYPE_TRANSACTION_REQUEST_ID,
          "obp_credit_notification", row.toBankId,
          Serialization.write(wireBody))
      }

  /** A bank's published wallet address: the CARDANO routing on its incoming settlement account. None when it has not published one. */
  private def publishedWalletOf(bankId: String): Option[String] =
    code.bankconnectors.DoobieBankAccountRoutingQueries
      .findAllByBankAccount(BankId(bankId), AccountId(code.api.Constant.INCOMING_SETTLEMENT_ACCOUNT_ID))
      .map(_.accountRouting)
      .find(r => Option(r.scheme).exists(_.equalsIgnoreCase("CARDANO"))).flatMap(r => Option(r.address)).filter(_.trim.nonEmpty)

  /** The onward leg stored on a payment through a hub. None for a direct payment. */
  private def onwardOf(attributes: List[TransactionRequestAttributeTrait]): Option[OpenCorridorOnward] =
    attributes.find(_.name == OnwardAttributeName)
      .flatMap(attribute => scala.util.Try(Serialization.read[OpenCorridorOnward](attribute.value)).toOption)

  private def buildPromiseJson(
    tr: TransactionRequest,
    evidence: Map[String, String],
    reportedByUserId: String,
    reportedAt: String
  ): OpenCorridorPromiseJsonV700 =
    OpenCorridorPromiseJsonV700(
      transaction_request_id = tr.id.value,
      transaction_request_status = tr.status,
      tx_hash = evidence.getOrElse(PromiseAttributeTxHash, ""),
      blockchain = evidence.getOrElse(PromiseAttributeBlockchain, ""),
      commitment = evidence.getOrElse(PromiseAttributeCommitment, ""),
      salt = evidence.getOrElse(PromiseAttributeSalt, ""),
      preimage = evidence.getOrElse(PromiseAttributePreimage, ""),
      reported_by_user_id = reportedByUserId,
      reported_at = reportedAt
    )
}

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

package com.openbankproject.commons.dto

import com.github.plokhotnyuk.jsoniter_scala.core.JsonValueCodec
import com.openbankproject.commons.util.JsonCodecs
import com.openbankproject.commons.util.JsonCodecs.given

import org.json4s.JValue

/**
 * Open Corridor — Interface C wire DTOs (OBP-API → Bank Node over RabbitMQ).
 *
 * LOCKED WIRE CONTRACT. The consuming side is already implemented and
 * transport-integration-tested in the OBP Bank Node
 * (`OBP-Bank-Node/crates/obp-bank-node/src/interface_c/types.rs` + `router.rs`);
 * these classes must serialize to exactly that shape.
 *
 * Unlike the stock connector DTOs, these bodies carry NO
 * `outboundAdapterCallContext` wrapper and the field names ARE the wire format
 * (lower_snake_case): OBP-API publishes one AMQP message per operation to the
 * bank's vhost queue `obp_bank_node_queue` with the AMQP properties carrying the
 * routing metadata (`messageId` = operation, `correlationId`, `replyTo`), and
 * the Bank Node parses the body directly into its own snake_case types.
 *
 * The reply travels as the OBP inbound envelope (`InBoundOpenCorridorReply`):
 * camelCase envelope keys, `status.errorCode == ""` meaning success, and a
 * message-specific snake_case `data` object.
 */

case class OpenCorridorMoneyValue(
  currency: String,
  amount: String
)

object OpenCorridorMoneyValue {
  given jsonCodec: JsonValueCodec[OpenCorridorMoneyValue] = JsonCodecs.derived
}

case class OpenCorridorOriginator(
  name: String,
  address: Option[String]
)

object OpenCorridorOriginator {
  given jsonCodec: JsonValueCodec[OpenCorridorOriginator] = JsonCodecs.derived
}

case class OpenCorridorAccountRouting(
  scheme: String,
  address: String
)

object OpenCorridorAccountRouting {
  given jsonCodec: JsonValueCodec[OpenCorridorAccountRouting] = JsonCodecs.derived
}

/** The customer the beneficiary bank's CBS is asked to credit. */
case class OpenCorridorBeneficiary(
  name: String,
  account_routing: OpenCorridorAccountRouting
)

object OpenCorridorBeneficiary {
  given jsonCodec: JsonValueCodec[OpenCorridorBeneficiary] = JsonCodecs.derived
}

/**
 * `obp_credit_notification` — published to the CREDITOR (beneficiary) bank's
 * vhost: "credit your customer". `beneficiary` names the customer and account
 * to credit — the CBS cannot act (or refuse) without it. The three `promise_*`
 * evidence fields are the point of the salt relay: they carry the commit–reveal
 * data (commitment, salt, preimage) so the beneficiary bank can open the
 * originating bank's on-chain commitment without its cooperation. They are
 * opaque to OBP-API — relayed verbatim from what the originating Bank Node
 * reported back (§5.1 report-back endpoint), never parsed.
 */
case class OutBoundOpenCorridorCreditNotification(
  transaction_request_id: String,
  value: OpenCorridorMoneyValue,
  description: Option[String],
  originator: Option[OpenCorridorOriginator],
  beneficiary: Option[OpenCorridorBeneficiary],
  /// Set when this credit is a RETURN: the transaction_request_id of the
  /// original promise whose credit was refused. The receiving node must not
  /// return a return — a refused return parks for an operator instead.
  return_of: Option[String],
  netting_snapshot_id: Option[String],
  promise_id: Option[String],
  promise_blockchain: Option[String],
  promise_commitment: Option[String],
  promise_salt: Option[String],
  promise_preimage: Option[String],
  /// The bank that wrote the promise: the sending bank of this leg.
  promise_signer_bank_id: String,
  /// That bank's published wallet address: the CARDANO routing on its incoming settlement account.
  /// The receiving node checks that the promise on the chain was signed by this wallet before it credits anyone.
  /// OBP-API refuses a promise report from a bank with no published wallet (OBP-40078), so this is never empty.
  promise_signer_address: String,
  /// Set when the receiving bank is a hub: the bank on another OBP instance
  /// it is to carry the payment on to, and what the beneficiary receives.
  /// Absent when the receiving bank is the beneficiary's own bank.
  onward: Option[OpenCorridorOnward] = None
)

object OutBoundOpenCorridorCreditNotification {
  given jsonCodec: JsonValueCodec[OutBoundOpenCorridorCreditNotification] = JsonCodecs.derived
}

/** One routing of a bank, for example BIC DEMCZZ22. */
case class OpenCorridorBankRouting(
  scheme: String,
  address: String
)

object OpenCorridorBankRouting {
  given jsonCodec: JsonValueCodec[OpenCorridorBankRouting] = JsonCodecs.derived
}

/**
 * The onward leg a hub is asked to make: the beneficiary bank, which is a
 * member of `obp_host` and not of the OBP instance that sent the
 * notification, and the value the beneficiary receives. `rate` is the hub's
 * own rate from its onward route when it converts, as a decimal string.
 */
case class OpenCorridorOnward(
  beneficiary_bank_full_name: String,
  beneficiary_bank_routings: List[OpenCorridorBankRouting],
  obp_host: String,
  country: String,
  beneficiary_value: OpenCorridorMoneyValue,
  rate: Option[String]
)

object OpenCorridorOnward {
  given jsonCodec: JsonValueCodec[OpenCorridorOnward] = JsonCodecs.derived
}

/**
 * Reply `data` for `obp_credit_notification`: the bank verified the evidence
 * (recomputed SHA-256(salt ‖ preimage) against the commitment) and delivered
 * the credit to its CBS.
 */
case class InBoundOpenCorridorCreditNotificationData(
  transaction_request_id: String,
  verified: Boolean,
  cbs_reference: Option[String]
)

object InBoundOpenCorridorCreditNotificationData {
  given jsonCodec: JsonValueCodec[InBoundOpenCorridorCreditNotificationData] = JsonCodecs.derived
}

/**
 * `obp_settlement_instruction` — published to the DEBTOR bank's vhost: "settle
 * the net now on your rail". `amount` is in MAJOR units (the Bank Node parses
 * to minor units itself, assuming 2 decimals — documented limitation for
 * non-2-exponent currencies). `idempotency_key` is REQUIRED by the consumer:
 * it keeps a durable settlement record per key and will never pay twice for
 * the same key; re-publishing the same instruction returns the recorded state
 * (redelivery doubles as status polling for the SUBMITTED → FINAL transition).
 */
case class OutBoundOpenCorridorSettlementInstruction(
  snapshot_id: Option[String],
  settlement_id: String,
  settlement_system: String,
  currency: String,
  amount: String,
  creditor_bank_id: String,
  creditor_address: String,
  idempotency_key: String,
  /// What the transfer is for: absent = a corridor net settlement;
  /// "PLATFORM_FEE" = the periodic platform fee sweep (creditor = the
  /// platform's settlement account). Same execution semantics either way.
  purpose: Option[String] = None
)

object OutBoundOpenCorridorSettlementInstruction {
  given jsonCodec: JsonValueCodec[OutBoundOpenCorridorSettlementInstruction] = JsonCodecs.derived
}

/**
 * `obp_settlement_advice` — published to BOTH party banks' vhosts after a
 * netted settle: "these promises are now covered". Purely reconciliatory — no
 * money moves on this message (the debtor's `obp_settlement_instruction` does
 * that, and at net zero no instruction exists at all — this advice is then the
 * only settle-time message either bank receives).
 * `covered_transaction_request_ids` is the FULL covered list of the pair, both
 * directions: each node stamps whatever matches its own records (credits it
 * paid out AND its own outbound promises); ids of the counterparty's records
 * match nothing there and are ignored.
 * Credit notifications themselves travel at promise-report-back time, not here.
 */
case class OutBoundOpenCorridorSettlementAdvice(
  settlement_id: String,
  currency: String,
  net_amount: String,
  debtor_bank_id: String,
  creditor_bank_id: String,
  covered_transaction_request_ids: List[String],
  idempotency_key: String
)

object OutBoundOpenCorridorSettlementAdvice {
  given jsonCodec: JsonValueCodec[OutBoundOpenCorridorSettlementAdvice] = JsonCodecs.derived
}

/** Reply `data` for `obp_settlement_advice`: the bank marked the listed credits settled. */
case class InBoundOpenCorridorSettlementAdviceData(
  settlement_id: String,
  acknowledged: Boolean
)

object InBoundOpenCorridorSettlementAdviceData {
  given jsonCodec: JsonValueCodec[InBoundOpenCorridorSettlementAdviceData] = JsonCodecs.derived
}

/**
 * Reply `data` for `obp_settlement_instruction`. `status` is one of:
 *  - SETTLING  — an attempt is in flight (or crashed mid-flight; the node will
 *                not auto-retry an ambiguous attempt)
 *  - SUBMITTED — broadcast to the chain, NOT yet final
 *  - FINAL     — confirmed at >= finality_depth; treat as settled only now
 */
case class InBoundOpenCorridorSettlementData(
  settlement_id: String,
  status: String,
  tx_id: Option[String],
  blockchain: Option[String],
  asset: Option[String],
  asset_amount: Option[String],
  depth: Option[Long],
  finality_depth: Option[Long]
)

object InBoundOpenCorridorSettlementData {
  given jsonCodec: JsonValueCodec[InBoundOpenCorridorSettlementData] = JsonCodecs.derived
}

/** Envelope keys are camelCase on the wire — matches the Bank Node's `ReplyEnvelope`. */
case class OpenCorridorInboundCallContext(
  correlationId: String
)

object OpenCorridorInboundCallContext {
  given jsonCodec: JsonValueCodec[OpenCorridorInboundCallContext] = JsonCodecs.derived
}

/** `errorCode == ""` means success. Non-empty codes are the Bank Node's
  * `OBP-BANK-NODE-*` failures (COMMITMENT-MISMATCH, CBS-DELIVERY-FAILED,
  * SETTLEMENT-FAILED, SETTLEMENT-NOT-CONFIGURED, BAD-MESSAGE, NOT-IMPLEMENTED)
  * and must never be swallowed by the caller. */
case class OpenCorridorReplyStatus(
  errorCode: String,
  backendMessages: List[String]
)

object OpenCorridorReplyStatus {
  given jsonCodec: JsonValueCodec[OpenCorridorReplyStatus] = JsonCodecs.derived
}

/**
 * The reply envelope the Bank Node sends on `replyTo`, matched by
 * `correlationId`. `data` stays a raw JValue here because its shape depends on
 * the messageId; parse it into `InBoundOpenCorridorCreditNotificationData` /
 * `InBoundOpenCorridorSettlementData` at the call site.
 */
case class InBoundOpenCorridorReply(
  inboundAdapterCallContext: OpenCorridorInboundCallContext,
  status: OpenCorridorReplyStatus,
  data: JValue
)

object InBoundOpenCorridorReply {
  given jsonCodec: JsonValueCodec[InBoundOpenCorridorReply] = JsonCodecs.derived
}

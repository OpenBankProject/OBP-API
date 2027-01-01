/**
 * Open Bank Project - API
 * Copyright (C) 2011-2025, TESOBE GmbH.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 *
 * Email: contact@tesobe.com
 * TESOBE GmbH.
 * Osloer Strasse 16/17
 * Berlin 13359, Germany
 *
 * This product includes software developed at
 * TESOBE (http://www.tesobe.com/)
 */

package com.openbankproject.commons.dto

import com.github.plokhotnyuk.jsoniter_scala.core.JsonValueCodec
import com.openbankproject.commons.util.JsonCodecs
import com.openbankproject.commons.util.JsonCodecs.given

import org.json4s._
import com.openbankproject.commons.model._
import com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SCA
import com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.SCAStatus
import com.openbankproject.commons.model.enums.{TransactionRequestStatus, _}
import org.json4s.{JObject, JValue}

import java.util.Date

trait InBoundTrait[T] {
  val inboundAdapterCallContext: InboundAdapterCallContext
  val status: Status
  val data: T
}

//--------generated


case class OutBoundGetBankAccountBalancesByAccountId (outboundAdapterCallContext: OutboundAdapterCallContext,
  accountId: AccountId) extends TopicTrait

object OutBoundGetBankAccountBalancesByAccountId {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountBalancesByAccountId] = JsonCodecs.derived
}
case class InBoundGetBankAccountBalancesByAccountId (inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[BankAccountBalanceTraitCommons]) extends InBoundTrait[List[BankAccountBalanceTraitCommons]]

object InBoundGetBankAccountBalancesByAccountId {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountBalancesByAccountId] = JsonCodecs.derived
}


case class OutBoundGetBankAccountBalanceById (outboundAdapterCallContext: OutboundAdapterCallContext,
  balanceId: BalanceId) extends TopicTrait

object OutBoundGetBankAccountBalanceById {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountBalanceById] = JsonCodecs.derived
}
case class InBoundGetBankAccountBalanceById (inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountBalanceTraitCommons) extends InBoundTrait[BankAccountBalanceTraitCommons]

object InBoundGetBankAccountBalanceById {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountBalanceById] = JsonCodecs.derived
}


case class OutBoundCreateOrUpdateBankAccountBalance (outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  balanceId: Option[BalanceId],
  balanceType: String,
  balanceAmount: BigDecimal) extends TopicTrait

object OutBoundCreateOrUpdateBankAccountBalance {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateBankAccountBalance] = JsonCodecs.derived
}
case class InBoundCreateOrUpdateBankAccountBalance (inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountBalanceTraitCommons) extends InBoundTrait[BankAccountBalanceTraitCommons]

object InBoundCreateOrUpdateBankAccountBalance {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateBankAccountBalance] = JsonCodecs.derived
}


case class OutBoundDeleteBankAccountBalance (outboundAdapterCallContext: OutboundAdapterCallContext,
  balanceId: BalanceId) extends TopicTrait

object OutBoundDeleteBankAccountBalance {
  given jsonCodec: JsonValueCodec[OutBoundDeleteBankAccountBalance] = JsonCodecs.derived
}
case class InBoundDeleteBankAccountBalance (inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteBankAccountBalance {
  given jsonCodec: JsonValueCodec[InBoundDeleteBankAccountBalance] = JsonCodecs.derived
}

case class OutBoundGetRegulatedEntities (outboundAdapterCallContext: OutboundAdapterCallContext) extends TopicTrait

object OutBoundGetRegulatedEntities {
  given jsonCodec: JsonValueCodec[OutBoundGetRegulatedEntities] = JsonCodecs.derived
}
case class InBoundGetRegulatedEntities (inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[RegulatedEntityTraitCommons]) extends InBoundTrait[List[RegulatedEntityTraitCommons]]

object InBoundGetRegulatedEntities {
  given jsonCodec: JsonValueCodec[InBoundGetRegulatedEntities] = JsonCodecs.derived
}


case class OutBoundGetRegulatedEntityByEntityId (outboundAdapterCallContext: OutboundAdapterCallContext,
  regulatedEntityId: String) extends TopicTrait

object OutBoundGetRegulatedEntityByEntityId {
  given jsonCodec: JsonValueCodec[OutBoundGetRegulatedEntityByEntityId] = JsonCodecs.derived
}
case class InBoundGetRegulatedEntityByEntityId (inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: RegulatedEntityTraitCommons) extends InBoundTrait[RegulatedEntityTraitCommons]

object InBoundGetRegulatedEntityByEntityId {
  given jsonCodec: JsonValueCodec[InBoundGetRegulatedEntityByEntityId] = JsonCodecs.derived
}

case class OutBoundGetObpConnectorLoopback(outboundAdapterCallContext: OutboundAdapterCallContext) extends TopicTrait

object OutBoundGetObpConnectorLoopback {
  given jsonCodec: JsonValueCodec[OutBoundGetObpConnectorLoopback] = JsonCodecs.derived
}

case class InBoundGetObpConnectorLoopback(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: ObpApiLoopback) extends InBoundTrait[ObpApiLoopback]

object InBoundGetObpConnectorLoopback {
  given jsonCodec: JsonValueCodec[InBoundGetObpConnectorLoopback] = JsonCodecs.derived
}

case class OutBoundGetChallengeThreshold(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  accountId: String,
  viewId: String,
  transactionRequestType: String,
  currency: String,
  userId: String,
  username: String) extends TopicTrait

object OutBoundGetChallengeThreshold {
  given jsonCodec: JsonValueCodec[OutBoundGetChallengeThreshold] = JsonCodecs.derived
}

case class InBoundGetChallengeThreshold(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AmountOfMoney) extends InBoundTrait[AmountOfMoney]

object InBoundGetChallengeThreshold {
  given jsonCodec: JsonValueCodec[InBoundGetChallengeThreshold] = JsonCodecs.derived
}


case class OutBoundGetChargeLevel(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  viewId: ViewId,
  userId: String,
  username: String,
  transactionRequestType: String,
  currency: String) extends TopicTrait

object OutBoundGetChargeLevel {
  given jsonCodec: JsonValueCodec[OutBoundGetChargeLevel] = JsonCodecs.derived
}

case class InBoundGetChargeLevel(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AmountOfMoney) extends InBoundTrait[AmountOfMoney]

object InBoundGetChargeLevel {
  given jsonCodec: JsonValueCodec[InBoundGetChargeLevel] = JsonCodecs.derived
}

case class OutBoundGetChargeLevelC2(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  viewId: ViewId,
  userId: String,
  username: String,
  transactionRequestType: String,
  currency: String,
  amount: String,
  toAccountRoutings: List[AccountRouting],
  customAttributes: List[CustomAttribute]) extends TopicTrait

object OutBoundGetChargeLevelC2 {
  given jsonCodec: JsonValueCodec[OutBoundGetChargeLevelC2] = JsonCodecs.derived
}

case class InBoundGetChargeLevelC2(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AmountOfMoney) extends InBoundTrait[AmountOfMoney]

object InBoundGetChargeLevelC2 {
  given jsonCodec: JsonValueCodec[InBoundGetChargeLevelC2] = JsonCodecs.derived
}


case class OutBoundGetBank(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId) extends TopicTrait

object OutBoundGetBank {
  given jsonCodec: JsonValueCodec[OutBoundGetBank] = JsonCodecs.derived
}

case class InBoundGetBank(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankCommons) extends InBoundTrait[BankCommons]

object InBoundGetBank {
  given jsonCodec: JsonValueCodec[InBoundGetBank] = JsonCodecs.derived
}

case class OutBoundGetBankAccountsForUser(outboundAdapterCallContext: OutboundAdapterCallContext,
  provider: String, username: String) extends TopicTrait

object OutBoundGetBankAccountsForUser {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountsForUser] = JsonCodecs.derived
}

case class InBoundGetBankAccountsForUser(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[InboundAccountCommons]) extends InBoundTrait[List[InboundAccountCommons]]

object InBoundGetBankAccountsForUser {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountsForUser] = JsonCodecs.derived
}


case class OutBoundGetBankAccount(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId) extends TopicTrait

object OutBoundGetBankAccount {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccount] = JsonCodecs.derived
}

case class InBoundGetBankAccount(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundGetBankAccount {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccount] = JsonCodecs.derived
}


case class OutBoundGetCoreBankAccounts(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankIdAccountIds: List[BankIdAccountId]) extends TopicTrait

object OutBoundGetCoreBankAccounts {
  given jsonCodec: JsonValueCodec[OutBoundGetCoreBankAccounts] = JsonCodecs.derived
}

case class InBoundGetCoreBankAccounts(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CoreAccount]) extends InBoundTrait[List[CoreAccount]]

object InBoundGetCoreBankAccounts {
  given jsonCodec: JsonValueCodec[InBoundGetCoreBankAccounts] = JsonCodecs.derived
}

case class OutBoundGetBankAccountsBalances(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankIdAccountIds: List[BankIdAccountId]) extends TopicTrait

object OutBoundGetBankAccountsBalances {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountsBalances] = JsonCodecs.derived
}

case class InBoundGetBankAccountsBalances(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AccountsBalances) extends InBoundTrait[AccountsBalances]

object InBoundGetBankAccountsBalances {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountsBalances] = JsonCodecs.derived
}

case class OutBoundGetBankAccountBalances(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankIdAccountId: BankIdAccountId) extends TopicTrait

object OutBoundGetBankAccountBalances {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountBalances] = JsonCodecs.derived
}

case class InBoundGetBankAccountBalances(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AccountBalances) extends InBoundTrait[AccountBalances]

object InBoundGetBankAccountBalances {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountBalances] = JsonCodecs.derived
}

case class OutBoundGetCoreBankAccountsHeld(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankIdAccountIds: List[BankIdAccountId]) extends TopicTrait

object OutBoundGetCoreBankAccountsHeld {
  given jsonCodec: JsonValueCodec[OutBoundGetCoreBankAccountsHeld] = JsonCodecs.derived
}

case class InBoundGetCoreBankAccountsHeld(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[AccountHeld]) extends InBoundTrait[List[AccountHeld]]

object InBoundGetCoreBankAccountsHeld {
  given jsonCodec: JsonValueCodec[InBoundGetCoreBankAccountsHeld] = JsonCodecs.derived
}


case class OutBoundCheckBankAccountExists(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId) extends TopicTrait

object OutBoundCheckBankAccountExists {
  given jsonCodec: JsonValueCodec[OutBoundCheckBankAccountExists] = JsonCodecs.derived
}

case class InBoundCheckBankAccountExists(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundCheckBankAccountExists {
  given jsonCodec: JsonValueCodec[InBoundCheckBankAccountExists] = JsonCodecs.derived
}


case class OutBoundGetCounterpartyTrait(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  couterpartyId: String) extends TopicTrait

object OutBoundGetCounterpartyTrait {
  given jsonCodec: JsonValueCodec[OutBoundGetCounterpartyTrait] = JsonCodecs.derived
}

case class InBoundGetCounterpartyTrait(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CounterpartyTraitCommons) extends InBoundTrait[CounterpartyTraitCommons]

object InBoundGetCounterpartyTrait {
  given jsonCodec: JsonValueCodec[InBoundGetCounterpartyTrait] = JsonCodecs.derived
}


case class OutBoundGetCounterpartyByCounterpartyId(outboundAdapterCallContext: OutboundAdapterCallContext,
  counterpartyId: CounterpartyId) extends TopicTrait

object OutBoundGetCounterpartyByCounterpartyId {
  given jsonCodec: JsonValueCodec[OutBoundGetCounterpartyByCounterpartyId] = JsonCodecs.derived
}

case class InBoundGetCounterpartyByCounterpartyId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CounterpartyTraitCommons) extends InBoundTrait[CounterpartyTraitCommons]

object InBoundGetCounterpartyByCounterpartyId {
  given jsonCodec: JsonValueCodec[InBoundGetCounterpartyByCounterpartyId] = JsonCodecs.derived
}


case class OutBoundGetCounterpartyByIban(outboundAdapterCallContext: OutboundAdapterCallContext,
  iban: String) extends TopicTrait

object OutBoundGetCounterpartyByIban {
  given jsonCodec: JsonValueCodec[OutBoundGetCounterpartyByIban] = JsonCodecs.derived
}

case class InBoundGetCounterpartyByIban(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CounterpartyTraitCommons) extends InBoundTrait[CounterpartyTraitCommons]

object InBoundGetCounterpartyByIban {
  given jsonCodec: JsonValueCodec[InBoundGetCounterpartyByIban] = JsonCodecs.derived
}


case class OutBoundGetTransactions(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  limit: Int,
  offset: Int,
  fromDate: String,
  toDate: String) extends TopicTrait

object OutBoundGetTransactions {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactions] = JsonCodecs.derived
}

case class InBoundGetTransactions(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[Transaction]) extends InBoundTrait[List[Transaction]]

object InBoundGetTransactions {
  given jsonCodec: JsonValueCodec[InBoundGetTransactions] = JsonCodecs.derived
}


case class OutBoundGetTransaction(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  transactionId: TransactionId) extends TopicTrait

object OutBoundGetTransaction {
  given jsonCodec: JsonValueCodec[OutBoundGetTransaction] = JsonCodecs.derived
}

case class InBoundGetTransaction(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Transaction) extends InBoundTrait[Transaction]

object InBoundGetTransaction {
  given jsonCodec: JsonValueCodec[InBoundGetTransaction] = JsonCodecs.derived
}

case class OutBoundMakePaymentv210(outboundAdapterCallContext: OutboundAdapterCallContext,
  fromAccount: BankAccount,
  toAccount: BankAccount,
  transactionRequestId: TransactionRequestId,
  transactionRequestCommonBody: TransactionRequestCommonBodyJSON,
  amount: BigDecimal,
  description: String,
  transactionRequestType: TransactionRequestType,
  chargePolicy: String) extends TopicTrait

object OutBoundMakePaymentv210 {
  given jsonCodec: JsonValueCodec[OutBoundMakePaymentv210] = JsonCodecs.derived
}

case class InBoundMakePaymentv210(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionId) extends InBoundTrait[TransactionId]

object InBoundMakePaymentv210 {
  given jsonCodec: JsonValueCodec[InBoundMakePaymentv210] = JsonCodecs.derived
}

case class OutBoundNotifyTransactionRequest(outboundAdapterCallContext: OutboundAdapterCallContext,
  fromAccount: BankAccount, toAccount: BankAccount,
  transactionRequest: TransactionRequest) extends TopicTrait

object OutBoundNotifyTransactionRequest {
  given jsonCodec: JsonValueCodec[OutBoundNotifyTransactionRequest] = JsonCodecs.derived
}

case class InBoundNotifyTransactionRequest(inboundAdapterCallContext: InboundAdapterCallContext,
  status: Status, data: TransactionRequestStatusValue) extends InBoundTrait[TransactionRequestStatusValue]

object InBoundNotifyTransactionRequest {
  given jsonCodec: JsonValueCodec[InBoundNotifyTransactionRequest] = JsonCodecs.derived
}

case class OutBoundMakePaymentV400(outboundAdapterCallContext: OutboundAdapterCallContext,
  transactionRequest: TransactionRequest,
  reasons: Option[List[TransactionRequestReason]]) extends TopicTrait

object OutBoundMakePaymentV400 {
  given jsonCodec: JsonValueCodec[OutBoundMakePaymentV400] = JsonCodecs.derived
}

case class InBoundMakePaymentV400(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionId) extends InBoundTrait[TransactionId]

object InBoundMakePaymentV400 {
  given jsonCodec: JsonValueCodec[InBoundMakePaymentV400] = JsonCodecs.derived
}

case class OutBoundCancelPaymentV400(outboundAdapterCallContext: OutboundAdapterCallContext,
  transactionId: TransactionId) extends TopicTrait

object OutBoundCancelPaymentV400 {
  given jsonCodec: JsonValueCodec[OutBoundCancelPaymentV400] = JsonCodecs.derived
}

case class InBoundCancelPaymentV400(inboundAdapterCallContext:
InboundAdapterCallContext,
  status: Status, data: CancelPayment) extends InBoundTrait[CancelPayment]

object InBoundCancelPaymentV400 {
  given jsonCodec: JsonValueCodec[InBoundCancelPaymentV400] = JsonCodecs.derived
}

case class OutBoundConfirmPaymentCancellation(outboundAdapterCallContext: OutboundAdapterCallContext,
  transactionRequestId: TransactionRequestId,
  transactionId: TransactionId,
  challengeId: String) extends TopicTrait

object OutBoundConfirmPaymentCancellation {
  given jsonCodec: JsonValueCodec[OutBoundConfirmPaymentCancellation] = JsonCodecs.derived
}

case class InBoundConfirmPaymentCancellation(inboundAdapterCallContext: InboundAdapterCallContext,
  status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundConfirmPaymentCancellation {
  given jsonCodec: JsonValueCodec[InBoundConfirmPaymentCancellation] = JsonCodecs.derived
}


case class OutBoundCreateTransactionRequestv210(outboundAdapterCallContext: OutboundAdapterCallContext,
  initiator: User, //TODO FIXME
  viewId: ViewId,
  fromAccount: BankAccount,
  toAccount: BankAccount,
  transactionRequestType: TransactionRequestType,
  transactionRequestCommonBody: TransactionRequestCommonBodyJSON,
  detailsPlain: String,
  chargePolicy: String, challengeType: Option[String], scaMethod: Option[SCA]) extends TopicTrait

object OutBoundCreateTransactionRequestv210 {
  given jsonCodec: JsonValueCodec[OutBoundCreateTransactionRequestv210] = JsonCodecs.derived
}

case class InBoundCreateTransactionRequestv210(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequest) extends InBoundTrait[TransactionRequest]

object InBoundCreateTransactionRequestv210 {
  given jsonCodec: JsonValueCodec[InBoundCreateTransactionRequestv210] = JsonCodecs.derived
}


case class OutBoundCreateTransactionAfterChallengeV210(outboundAdapterCallContext: OutboundAdapterCallContext,
  fromAccount: BankAccount,
  transactionRequest: TransactionRequest) extends TopicTrait

object OutBoundCreateTransactionAfterChallengeV210 {
  given jsonCodec: JsonValueCodec[OutBoundCreateTransactionAfterChallengeV210] = JsonCodecs.derived
}

case class InBoundCreateTransactionAfterChallengeV210(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequest) extends InBoundTrait[TransactionRequest]

object InBoundCreateTransactionAfterChallengeV210 {
  given jsonCodec: JsonValueCodec[InBoundCreateTransactionAfterChallengeV210] = JsonCodecs.derived
}


case class OutBoundGetBranch(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  branchId: BranchId) extends TopicTrait

object OutBoundGetBranch {
  given jsonCodec: JsonValueCodec[OutBoundGetBranch] = JsonCodecs.derived
}

case class InBoundGetBranch(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BranchTCommons) extends InBoundTrait[BranchTCommons]

object InBoundGetBranch {
  given jsonCodec: JsonValueCodec[InBoundGetBranch] = JsonCodecs.derived
}


case class OutBoundGetBranches(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId, limit: Int, offset: Int, fromDate: String, toDate: String) extends TopicTrait

object OutBoundGetBranches {
  given jsonCodec: JsonValueCodec[OutBoundGetBranches] = JsonCodecs.derived
}

case class InBoundGetBranches(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[BranchTCommons]) extends InBoundTrait[List[BranchTCommons]]

object InBoundGetBranches {
  given jsonCodec: JsonValueCodec[InBoundGetBranches] = JsonCodecs.derived
}


case class OutBoundGetAtm(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  atmId: AtmId) extends TopicTrait

object OutBoundGetAtm {
  given jsonCodec: JsonValueCodec[OutBoundGetAtm] = JsonCodecs.derived
}

case class InBoundGetAtm(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AtmTCommons) extends InBoundTrait[AtmTCommons]

object InBoundGetAtm {
  given jsonCodec: JsonValueCodec[InBoundGetAtm] = JsonCodecs.derived
}


case class OutBoundGetAtms(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId, limit: Int, offset: Int, fromDate: String, toDate: String) extends TopicTrait

object OutBoundGetAtms {
  given jsonCodec: JsonValueCodec[OutBoundGetAtms] = JsonCodecs.derived
}

case class InBoundGetAtms(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[AtmTCommons]) extends InBoundTrait[List[AtmTCommons]]

object InBoundGetAtms {
  given jsonCodec: JsonValueCodec[InBoundGetAtms] = JsonCodecs.derived
}


case class OutBoundCreateTransactionAfterChallengev300(outboundAdapterCallContext: OutboundAdapterCallContext,
  initiator: User, //TODO fixme
  fromAccount: BankAccount,
  transReqId: TransactionRequestId,
  transactionRequestType: TransactionRequestType) extends TopicTrait

object OutBoundCreateTransactionAfterChallengev300 {
  given jsonCodec: JsonValueCodec[OutBoundCreateTransactionAfterChallengev300] = JsonCodecs.derived
}

case class InBoundCreateTransactionAfterChallengev300(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequest) extends InBoundTrait[TransactionRequest]

object InBoundCreateTransactionAfterChallengev300 {
  given jsonCodec: JsonValueCodec[InBoundCreateTransactionAfterChallengev300] = JsonCodecs.derived
}


case class OutBoundMakePaymentv300(outboundAdapterCallContext: OutboundAdapterCallContext,
  initiator: User, //TODO fixme
  fromAccount: BankAccount,
  toAccount: BankAccount,
  toCounterparty: CounterpartyTrait,
  transactionRequestCommonBody: TransactionRequestCommonBodyJSON, //TODO FIXME
  transactionRequestType: TransactionRequestType,
  chargePolicy: String) extends TopicTrait

object OutBoundMakePaymentv300 {
  given jsonCodec: JsonValueCodec[OutBoundMakePaymentv300] = JsonCodecs.derived
}

case class InBoundMakePaymentv300(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionId) extends InBoundTrait[TransactionId]

object InBoundMakePaymentv300 {
  given jsonCodec: JsonValueCodec[InBoundMakePaymentv300] = JsonCodecs.derived
}


case class OutBoundCreateTransactionRequestv300(outboundAdapterCallContext: OutboundAdapterCallContext,
  initiator: User, //TODO fixme
  viewId: ViewId,
  fromAccount: BankAccount,
  toAccount: BankAccount,
  toCounterparty: CounterpartyTrait,
  transactionRequestType: TransactionRequestType,
  transactionRequestCommonBody: TransactionRequestCommonBodyJSON, //TODO FIXME
  detailsPlain: String,
  chargePolicy: String) extends TopicTrait

object OutBoundCreateTransactionRequestv300 {
  given jsonCodec: JsonValueCodec[OutBoundCreateTransactionRequestv300] = JsonCodecs.derived
}

case class InBoundCreateTransactionRequestv300(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequest) extends InBoundTrait[TransactionRequest]

object InBoundCreateTransactionRequestv300 {
  given jsonCodec: JsonValueCodec[InBoundCreateTransactionRequestv300] = JsonCodecs.derived
}

case class OutBoundCreateCustomer(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  legalName: String,
  mobileNumber: String,
  email: String,
  faceImage: CustomerFaceImageTrait,
  dateOfBirth: Date,
  relationshipStatus: String,
  dependents: Int,
  dobOfDependents: List[Date],
  highestEducationAttained: String,
  employmentStatus: String,
  kycStatus: Boolean,
  lastOkDate: Date,
  creditRating: Option[CreditRatingTrait],
  creditLimit: Option[AmountOfMoneyTrait],
  title: String,
  branchId: String,
  nameSuffix: String) extends TopicTrait

object OutBoundCreateCustomer {
  given jsonCodec: JsonValueCodec[OutBoundCreateCustomer] = JsonCodecs.derived
}

case class InBoundCreateCustomer(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerCommons) extends InBoundTrait[CustomerCommons]

object InBoundCreateCustomer {
  given jsonCodec: JsonValueCodec[InBoundCreateCustomer] = JsonCodecs.derived
}

case class OutBoundGetCustomersByUserId(outboundAdapterCallContext: OutboundAdapterCallContext,
  userId: String) extends TopicTrait

object OutBoundGetCustomersByUserId {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomersByUserId] = JsonCodecs.derived
}

case class InBoundGetCustomersByUserId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CustomerCommons]) extends InBoundTrait[List[CustomerCommons]]

object InBoundGetCustomersByUserId {
  given jsonCodec: JsonValueCodec[InBoundGetCustomersByUserId] = JsonCodecs.derived
}

case class OutBoundGetCustomerByCustomerNumber(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerNumber: String,
  bankId: BankId) extends TopicTrait

object OutBoundGetCustomerByCustomerNumber {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerByCustomerNumber] = JsonCodecs.derived
}

case class InBoundGetCustomerByCustomerNumber(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerCommons) extends InBoundTrait[CustomerCommons]

object InBoundGetCustomerByCustomerNumber {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerByCustomerNumber] = JsonCodecs.derived
}


case class OutBoundGetCustomerAddress(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String) extends TopicTrait

object OutBoundGetCustomerAddress {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerAddress] = JsonCodecs.derived
}

case class InBoundGetCustomerAddress(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CustomerAddressCommons]) extends InBoundTrait[List[CustomerAddressCommons]]

object InBoundGetCustomerAddress {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerAddress] = JsonCodecs.derived
}


case class OutBoundCreateCustomerAddress(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String,
  line1: String,
  line2: String,
  line3: String,
  city: String,
  county: String,
  state: String,
  postcode: String,
  countryCode: String,
  tags: String,
  status: String) extends TopicTrait

object OutBoundCreateCustomerAddress {
  given jsonCodec: JsonValueCodec[OutBoundCreateCustomerAddress] = JsonCodecs.derived
}

case class InBoundCreateCustomerAddress(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerAddressCommons) extends InBoundTrait[CustomerAddressCommons]

object InBoundCreateCustomerAddress {
  given jsonCodec: JsonValueCodec[InBoundCreateCustomerAddress] = JsonCodecs.derived
}


case class OutBoundUpdateCustomerAddress(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerAddressId: String,
  line1: String,
  line2: String,
  line3: String,
  city: String,
  county: String,
  state: String,
  postcode: String,
  countryCode: String,
  tags: String,
  status: String) extends TopicTrait

object OutBoundUpdateCustomerAddress {
  given jsonCodec: JsonValueCodec[OutBoundUpdateCustomerAddress] = JsonCodecs.derived
}

case class InBoundUpdateCustomerAddress(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerAddressCommons) extends InBoundTrait[CustomerAddressCommons]

object InBoundUpdateCustomerAddress {
  given jsonCodec: JsonValueCodec[InBoundUpdateCustomerAddress] = JsonCodecs.derived
}


case class OutBoundCreateTaxResidence(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String,
  domain: String,
  taxNumber: String) extends TopicTrait

object OutBoundCreateTaxResidence {
  given jsonCodec: JsonValueCodec[OutBoundCreateTaxResidence] = JsonCodecs.derived
}

case class InBoundCreateTaxResidence(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TaxResidenceCommons) extends InBoundTrait[TaxResidenceCommons]

object InBoundCreateTaxResidence {
  given jsonCodec: JsonValueCodec[InBoundCreateTaxResidence] = JsonCodecs.derived
}

case class OutBoundGetBankAccountsBalancesByAccountIds (outboundAdapterCallContext: OutboundAdapterCallContext,
  accountIds: List[AccountId]) extends TopicTrait

object OutBoundGetBankAccountsBalancesByAccountIds {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountsBalancesByAccountIds] = JsonCodecs.derived
}
case class InBoundGetBankAccountsBalancesByAccountIds (inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[BankAccountBalanceTraitCommons]) extends InBoundTrait[List[BankAccountBalanceTraitCommons]]

object InBoundGetBankAccountsBalancesByAccountIds {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountsBalancesByAccountIds] = JsonCodecs.derived
}


case class OutBoundGetTaxResidence(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String) extends TopicTrait

object OutBoundGetTaxResidence {
  given jsonCodec: JsonValueCodec[OutBoundGetTaxResidence] = JsonCodecs.derived
}

case class InBoundGetTaxResidence(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TaxResidenceCommons]) extends InBoundTrait[List[TaxResidenceCommons]]

object InBoundGetTaxResidence {
  given jsonCodec: JsonValueCodec[InBoundGetTaxResidence] = JsonCodecs.derived
}


case class OutBoundGetCustomers(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  limit: Int,
  offset: Int,
  fromDate: String,
  toDate: String) extends TopicTrait

object OutBoundGetCustomers {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomers] = JsonCodecs.derived
}

case class InBoundGetCustomers(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CustomerCommons]) extends InBoundTrait[List[CustomerCommons]]

object InBoundGetCustomers {
  given jsonCodec: JsonValueCodec[InBoundGetCustomers] = JsonCodecs.derived
}


case class OutBoundGetCheckbookOrders(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  accountId: String) extends TopicTrait

object OutBoundGetCheckbookOrders {
  given jsonCodec: JsonValueCodec[OutBoundGetCheckbookOrders] = JsonCodecs.derived
}

case class InBoundGetCheckbookOrders(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CheckbookOrdersJson) extends InBoundTrait[CheckbookOrdersJson]

object InBoundGetCheckbookOrders {
  given jsonCodec: JsonValueCodec[InBoundGetCheckbookOrders] = JsonCodecs.derived
}


case class OutBoundGetStatusOfCreditCardOrder(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  accountId: String) extends TopicTrait

object OutBoundGetStatusOfCreditCardOrder {
  given jsonCodec: JsonValueCodec[OutBoundGetStatusOfCreditCardOrder] = JsonCodecs.derived
}

case class InBoundGetStatusOfCreditCardOrder(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CardObjectJson]) extends InBoundTrait[List[CardObjectJson]]

object InBoundGetStatusOfCreditCardOrder {
  given jsonCodec: JsonValueCodec[InBoundGetStatusOfCreditCardOrder] = JsonCodecs.derived
}


case class OutBoundCreateUserAuthContext(outboundAdapterCallContext: OutboundAdapterCallContext,
  userId: String,
  key: String,
  value: String) extends TopicTrait

object OutBoundCreateUserAuthContext {
  given jsonCodec: JsonValueCodec[OutBoundCreateUserAuthContext] = JsonCodecs.derived
}

case class InBoundCreateUserAuthContext(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: UserAuthContextCommons) extends InBoundTrait[UserAuthContextCommons]

object InBoundCreateUserAuthContext {
  given jsonCodec: JsonValueCodec[InBoundCreateUserAuthContext] = JsonCodecs.derived
}


case class OutBoundGetUserAuthContexts(outboundAdapterCallContext: OutboundAdapterCallContext,
  userId: String) extends TopicTrait

object OutBoundGetUserAuthContexts {
  given jsonCodec: JsonValueCodec[OutBoundGetUserAuthContexts] = JsonCodecs.derived
}

case class InBoundGetUserAuthContexts(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[UserAuthContextCommons]) extends InBoundTrait[List[UserAuthContextCommons]]

object InBoundGetUserAuthContexts {
  given jsonCodec: JsonValueCodec[InBoundGetUserAuthContexts] = JsonCodecs.derived
}


case class OutBoundCreateOrUpdateProductAttribute(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  productCode: ProductCode,
  productAttributeId: Option[String],
  name: String,
  productAttributeType: enums.ProductAttributeType.Value,
  value: String,
  isActive: Option[Boolean]) extends TopicTrait

object OutBoundCreateOrUpdateProductAttribute {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateProductAttribute] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateProductAttribute(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: ProductAttributeCommons) extends InBoundTrait[ProductAttributeCommons]

object InBoundCreateOrUpdateProductAttribute {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateProductAttribute] = JsonCodecs.derived
}


case class OutBoundGetProductAttributeById(outboundAdapterCallContext: OutboundAdapterCallContext,
  productAttributeId: String) extends TopicTrait

object OutBoundGetProductAttributeById {
  given jsonCodec: JsonValueCodec[OutBoundGetProductAttributeById] = JsonCodecs.derived
}

case class InBoundGetProductAttributeById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: ProductAttributeCommons) extends InBoundTrait[ProductAttributeCommons]

object InBoundGetProductAttributeById {
  given jsonCodec: JsonValueCodec[InBoundGetProductAttributeById] = JsonCodecs.derived
}


case class OutBoundGetProductAttributesByBankAndCode(outboundAdapterCallContext: OutboundAdapterCallContext,
  bank: BankId,
  productCode: ProductCode) extends TopicTrait

object OutBoundGetProductAttributesByBankAndCode {
  given jsonCodec: JsonValueCodec[OutBoundGetProductAttributesByBankAndCode] = JsonCodecs.derived
}

case class InBoundGetProductAttributesByBankAndCode(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ProductAttributeCommons]) extends InBoundTrait[List[ProductAttributeCommons]]

object InBoundGetProductAttributesByBankAndCode {
  given jsonCodec: JsonValueCodec[InBoundGetProductAttributesByBankAndCode] = JsonCodecs.derived
}


case class OutBoundCreateOrUpdateAccountAttribute(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  productCode: ProductCode,
  productAttributeId: Option[String],
  name: String,
  accountAttributeType: enums.AccountAttributeType.Value,
  value: String,
  productInstanceCode: Option[String] = None) extends TopicTrait

object OutBoundCreateOrUpdateAccountAttribute {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateAccountAttribute] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateAccountAttribute(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AccountAttributeCommons) extends InBoundTrait[AccountAttributeCommons]

object InBoundCreateOrUpdateAccountAttribute {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateAccountAttribute] = JsonCodecs.derived
}


case class OutBoundCreateAccountApplication(outboundAdapterCallContext: OutboundAdapterCallContext,
  productCode: ProductCode,
  userId: Option[String],
  customerId: Option[String]) extends TopicTrait

object OutBoundCreateAccountApplication {
  given jsonCodec: JsonValueCodec[OutBoundCreateAccountApplication] = JsonCodecs.derived
}

case class InBoundCreateAccountApplication(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AccountApplicationCommons) extends InBoundTrait[AccountApplicationCommons]

object InBoundCreateAccountApplication {
  given jsonCodec: JsonValueCodec[InBoundCreateAccountApplication] = JsonCodecs.derived
}


case class OutBoundGetAllAccountApplication(outboundAdapterCallContext: OutboundAdapterCallContext) extends TopicTrait

object OutBoundGetAllAccountApplication {
  given jsonCodec: JsonValueCodec[OutBoundGetAllAccountApplication] = JsonCodecs.derived
}

case class InBoundGetAllAccountApplication(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[AccountApplicationCommons]) extends InBoundTrait[List[AccountApplicationCommons]]

object InBoundGetAllAccountApplication {
  given jsonCodec: JsonValueCodec[InBoundGetAllAccountApplication] = JsonCodecs.derived
}


case class OutBoundGetAccountApplicationById(outboundAdapterCallContext: OutboundAdapterCallContext,
  accountApplicationId: String) extends TopicTrait

object OutBoundGetAccountApplicationById {
  given jsonCodec: JsonValueCodec[OutBoundGetAccountApplicationById] = JsonCodecs.derived
}

case class InBoundGetAccountApplicationById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AccountApplicationCommons) extends InBoundTrait[AccountApplicationCommons]

object InBoundGetAccountApplicationById {
  given jsonCodec: JsonValueCodec[InBoundGetAccountApplicationById] = JsonCodecs.derived
}


case class OutBoundUpdateAccountApplicationStatus(outboundAdapterCallContext: OutboundAdapterCallContext,
  accountApplicationId: String,
  status: String) extends TopicTrait

object OutBoundUpdateAccountApplicationStatus {
  given jsonCodec: JsonValueCodec[OutBoundUpdateAccountApplicationStatus] = JsonCodecs.derived
}

case class InBoundUpdateAccountApplicationStatus(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AccountApplicationCommons) extends InBoundTrait[AccountApplicationCommons]

object InBoundUpdateAccountApplicationStatus {
  given jsonCodec: JsonValueCodec[InBoundUpdateAccountApplicationStatus] = JsonCodecs.derived
}


case class OutBoundGetOrCreateProductCollection(outboundAdapterCallContext: OutboundAdapterCallContext,
  collectionCode: String,
  productCodes: List[String]) extends TopicTrait

object OutBoundGetOrCreateProductCollection {
  given jsonCodec: JsonValueCodec[OutBoundGetOrCreateProductCollection] = JsonCodecs.derived
}

case class InBoundGetOrCreateProductCollection(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ProductCollectionCommons]) extends InBoundTrait[List[ProductCollectionCommons]]

object InBoundGetOrCreateProductCollection {
  given jsonCodec: JsonValueCodec[InBoundGetOrCreateProductCollection] = JsonCodecs.derived
}


case class OutBoundGetProductCollection(outboundAdapterCallContext: OutboundAdapterCallContext,
  collectionCode: String) extends TopicTrait

object OutBoundGetProductCollection {
  given jsonCodec: JsonValueCodec[OutBoundGetProductCollection] = JsonCodecs.derived
}

case class InBoundGetProductCollection(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ProductCollectionCommons]) extends InBoundTrait[List[ProductCollectionCommons]]

object InBoundGetProductCollection {
  given jsonCodec: JsonValueCodec[InBoundGetProductCollection] = JsonCodecs.derived
}


case class OutBoundGetOrCreateProductCollectionItem(outboundAdapterCallContext: OutboundAdapterCallContext,
  collectionCode: String,
  memberProductCodes: List[String]) extends TopicTrait

object OutBoundGetOrCreateProductCollectionItem {
  given jsonCodec: JsonValueCodec[OutBoundGetOrCreateProductCollectionItem] = JsonCodecs.derived
}

case class InBoundGetOrCreateProductCollectionItem(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ProductCollectionItemCommons]) extends InBoundTrait[List[ProductCollectionItemCommons]]

object InBoundGetOrCreateProductCollectionItem {
  given jsonCodec: JsonValueCodec[InBoundGetOrCreateProductCollectionItem] = JsonCodecs.derived
}


case class OutBoundGetProductCollectionItem(outboundAdapterCallContext: OutboundAdapterCallContext,
  collectionCode: String) extends TopicTrait

object OutBoundGetProductCollectionItem {
  given jsonCodec: JsonValueCodec[OutBoundGetProductCollectionItem] = JsonCodecs.derived
}

case class InBoundGetProductCollectionItem(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ProductCollectionItemCommons]) extends InBoundTrait[List[ProductCollectionItemCommons]]

object InBoundGetProductCollectionItem {
  given jsonCodec: JsonValueCodec[InBoundGetProductCollectionItem] = JsonCodecs.derived
}


case class OutBoundGetProductCollectionItemsTree(outboundAdapterCallContext: OutboundAdapterCallContext,
  collectionCode: String,
  bankId: String) extends TopicTrait

object OutBoundGetProductCollectionItemsTree {
  given jsonCodec: JsonValueCodec[OutBoundGetProductCollectionItemsTree] = JsonCodecs.derived
}

case class ProductCollectionItemsTree(productCollectionItem: ProductCollectionItemCommons, product: ProductCommons, attributes: List[ProductAttributeCommons])

object ProductCollectionItemsTree {
  given jsonCodec: JsonValueCodec[ProductCollectionItemsTree] = JsonCodecs.derived
}

case class InBoundGetProductCollectionItemsTree(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ProductCollectionItemsTree])
  extends InBoundTrait[List[ProductCollectionItemsTree]]

object InBoundGetProductCollectionItemsTree {
  given jsonCodec: JsonValueCodec[InBoundGetProductCollectionItemsTree] = JsonCodecs.derived
}


case class OutBoundCreateMeeting(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  staffUser: User, //TODO fixme
  customerUser: User, //TODO fixme
  providerId: String,
  purposeId: String,
  when: Date,
  sessionId: String,
  customerToken: String,
  staffToken: String,
  creator: ContactDetails,
  invitees: List[Invitee]) extends TopicTrait

object OutBoundCreateMeeting {
  given jsonCodec: JsonValueCodec[OutBoundCreateMeeting] = JsonCodecs.derived
}

case class InBoundCreateMeeting(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: MeetingCommons) extends InBoundTrait[MeetingCommons]

object InBoundCreateMeeting {
  given jsonCodec: JsonValueCodec[InBoundCreateMeeting] = JsonCodecs.derived
}


case class OutBoundGetMeetings(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  user: User) extends TopicTrait //TODO fixme

object OutBoundGetMeetings {
  given jsonCodec: JsonValueCodec[OutBoundGetMeetings] = JsonCodecs.derived
}

case class InBoundGetMeetings(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[MeetingCommons]) extends InBoundTrait[List[MeetingCommons]]

object InBoundGetMeetings {
  given jsonCodec: JsonValueCodec[InBoundGetMeetings] = JsonCodecs.derived
}


case class OutBoundGetMeeting(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  user: User, //TODO fixme
  meetingId: String) extends TopicTrait

object OutBoundGetMeeting {
  given jsonCodec: JsonValueCodec[OutBoundGetMeeting] = JsonCodecs.derived
}

case class InBoundGetMeeting(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: MeetingCommons) extends InBoundTrait[MeetingCommons]

object InBoundGetMeeting {
  given jsonCodec: JsonValueCodec[InBoundGetMeeting] = JsonCodecs.derived
}

//create bound case classes
case class OutBoundCreateChallenge(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  userId: String,
  transactionRequestType: TransactionRequestType,
  transactionRequestId: String,
  scaMethod: Option[SCA]) extends TopicTrait

object OutBoundCreateChallenge {
  given jsonCodec: JsonValueCodec[OutBoundCreateChallenge] = JsonCodecs.derived
}

case class InBoundCreateChallenge(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: String) extends InBoundTrait[String]

object InBoundCreateChallenge {
  given jsonCodec: JsonValueCodec[InBoundCreateChallenge] = JsonCodecs.derived
}

case class OutBoundCreateCounterparty(outboundAdapterCallContext: OutboundAdapterCallContext, name: String, description: String, currency: String, createdByUserId: String, thisBankId: String, thisAccountId: String, thisViewId: String, otherAccountRoutingScheme: String, otherAccountRoutingAddress: String,
  otherAccountSecondaryRoutingScheme: String, otherAccountSecondaryRoutingAddress: String,
  otherBankRoutingScheme: String, otherBankRoutingAddress: String,
  otherBranchRoutingScheme: String, otherBranchRoutingAddress: String, isBeneficiary: Boolean,
  bespoke: List[CounterpartyBespoke]) extends TopicTrait

object OutBoundCreateCounterparty {
  given jsonCodec: JsonValueCodec[OutBoundCreateCounterparty] = JsonCodecs.derived
}

case class InBoundCreateCounterparty(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CounterpartyTraitCommons) extends InBoundTrait[CounterpartyTraitCommons]

object InBoundCreateCounterparty {
  given jsonCodec: JsonValueCodec[InBoundCreateCounterparty] = JsonCodecs.derived
}

case class OutBoundGetTransactionRequests210(outboundAdapterCallContext: OutboundAdapterCallContext, initiator: User, fromAccount: BankAccount) extends TopicTrait

object OutBoundGetTransactionRequests210 {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionRequests210] = JsonCodecs.derived
}

case class InBoundGetTransactionRequests210(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionRequest]) extends InBoundTrait[List[TransactionRequest]]

object InBoundGetTransactionRequests210 {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionRequests210] = JsonCodecs.derived
}

case class OutBoundGetTransactionsCore(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, accountId: AccountId, limit: Int, offset: Int, fromDate: String, toDate: String) extends TopicTrait

object OutBoundGetTransactionsCore {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionsCore] = JsonCodecs.derived
}

case class InBoundGetTransactionsCore(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionCore]) extends InBoundTrait[List[TransactionCore]]

object InBoundGetTransactionsCore {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionsCore] = JsonCodecs.derived
}

//-------- return type are not Future--------------------------------------------------------------------------------------------------

case class OutBoundGetAdapterInfo(outboundAdapterCallContext: OutboundAdapterCallContext) extends TopicTrait

object OutBoundGetAdapterInfo {
  given jsonCodec: JsonValueCodec[OutBoundGetAdapterInfo] = JsonCodecs.derived
}

case class InBoundGetAdapterInfo(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: InboundAdapterInfoInternal) extends InBoundTrait[InboundAdapterInfoInternal]

object InBoundGetAdapterInfo {
  given jsonCodec: JsonValueCodec[InBoundGetAdapterInfo] = JsonCodecs.derived
}


case class OutBoundGetBanks(outboundAdapterCallContext: OutboundAdapterCallContext) extends TopicTrait

object OutBoundGetBanks {
  given jsonCodec: JsonValueCodec[OutBoundGetBanks] = JsonCodecs.derived
}

case class InBoundGetBanks(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[BankCommons]) extends InBoundTrait[List[BankCommons]]

object InBoundGetBanks {
  given jsonCodec: JsonValueCodec[InBoundGetBanks] = JsonCodecs.derived
}


case class OutBoundGetBankAccountsHeld(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankIdAccountIds: List[BankIdAccountId]) extends TopicTrait

object OutBoundGetBankAccountsHeld {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountsHeld] = JsonCodecs.derived
}

case class InBoundGetBankAccountsHeld(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[AccountHeld]) extends InBoundTrait[List[AccountHeld]]

object InBoundGetBankAccountsHeld {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountsHeld] = JsonCodecs.derived
}


case class OutBoundGetCounterparties(outboundAdapterCallContext: OutboundAdapterCallContext,
  thisBankId: BankId,
  thisAccountId: AccountId,
  viewId: ViewId) extends TopicTrait

object OutBoundGetCounterparties {
  given jsonCodec: JsonValueCodec[OutBoundGetCounterparties] = JsonCodecs.derived
}

case class InBoundGetCounterparties(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CounterpartyTraitCommons]) extends InBoundTrait[List[CounterpartyTraitCommons]]

object InBoundGetCounterparties {
  given jsonCodec: JsonValueCodec[InBoundGetCounterparties] = JsonCodecs.derived
}


case class OutBoundMakeHistoricalPayment(outboundAdapterCallContext: OutboundAdapterCallContext,
  fromAccount: BankAccount,
  toAccount: BankAccount,
  posted: Date,
  completed: Date,
  amount: BigDecimal,
  currency: String,
  description: String,
  transactionRequestType: String,
  chargePolicy: String
) extends TopicTrait

object OutBoundMakeHistoricalPayment {
  given jsonCodec: JsonValueCodec[OutBoundMakeHistoricalPayment] = JsonCodecs.derived
}

case class InBoundMakeHistoricalPayment(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionId) extends InBoundTrait[TransactionId]

object InBoundMakeHistoricalPayment {
  given jsonCodec: JsonValueCodec[InBoundMakeHistoricalPayment] = JsonCodecs.derived
}

case class OutBoundGetCardAttributesFromProvider(outboundAdapterCallContext: OutboundAdapterCallContext,
  cardId: String
) extends TopicTrait

object OutBoundGetCardAttributesFromProvider {
  given jsonCodec: JsonValueCodec[OutBoundGetCardAttributesFromProvider] = JsonCodecs.derived
}

case class InBoundGetCardAttributesFromProvider(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CardAttributeCommons]) extends InBoundTrait[List[CardAttributeCommons]]

object InBoundGetCardAttributesFromProvider {
  given jsonCodec: JsonValueCodec[InBoundGetCardAttributesFromProvider] = JsonCodecs.derived
}

case class OutBoundGetCardAttributeById(outboundAdapterCallContext: OutboundAdapterCallContext,
  cardAttributeId: String
) extends TopicTrait

object OutBoundGetCardAttributeById {
  given jsonCodec: JsonValueCodec[OutBoundGetCardAttributeById] = JsonCodecs.derived
}

case class InBoundGetCardAttributeById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CardAttributeCommons) extends InBoundTrait[CardAttributeCommons]

object InBoundGetCardAttributeById {
  given jsonCodec: JsonValueCodec[InBoundGetCardAttributeById] = JsonCodecs.derived
}

case class OutBoundCreateOrUpdateCardAttribute(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: Option[BankId],
  cardId: Option[String],
  cardAttributeId: Option[String],
  name: String,
  cardAttributeType: CardAttributeType,
  value: String
) extends TopicTrait

object OutBoundCreateOrUpdateCardAttribute {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateCardAttribute] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateCardAttribute(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CardAttributeCommons) extends InBoundTrait[CardAttributeCommons]

object InBoundCreateOrUpdateCardAttribute {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateCardAttribute] = JsonCodecs.derived
}

case class OutBoundGetAccountAttributesByAccount(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId
) extends TopicTrait

object OutBoundGetAccountAttributesByAccount {
  given jsonCodec: JsonValueCodec[OutBoundGetAccountAttributesByAccount] = JsonCodecs.derived
}

case class InBoundGetAccountAttributesByAccount(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[AccountAttributeCommons]) extends InBoundTrait[List[AccountAttributeCommons]]

object InBoundGetAccountAttributesByAccount {
  given jsonCodec: JsonValueCodec[InBoundGetAccountAttributesByAccount] = JsonCodecs.derived
}

case class OutBoundCreateAccountAttributes(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  productCode: ProductCode,
  accountAttributes: List[ProductAttribute],
  productInstanceCode: Option[String] = None,
) extends TopicTrait

object OutBoundCreateAccountAttributes {
  given jsonCodec: JsonValueCodec[OutBoundCreateAccountAttributes] = JsonCodecs.derived
}

case class InBoundCreateAccountAttributes(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[AccountAttributeCommons]) extends InBoundTrait[List[AccountAttributeCommons]]

object InBoundCreateAccountAttributes {
  given jsonCodec: JsonValueCodec[InBoundCreateAccountAttributes] = JsonCodecs.derived
}


case class OutBoundGetAccountAttributeById(outboundAdapterCallContext: OutboundAdapterCallContext,
  accountAttributeId: String
) extends TopicTrait

object OutBoundGetAccountAttributeById {
  given jsonCodec: JsonValueCodec[OutBoundGetAccountAttributeById] = JsonCodecs.derived
}

case class InBoundGetAccountAttributeById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AccountAttributeCommons) extends InBoundTrait[AccountAttributeCommons]

object InBoundGetAccountAttributeById {
  given jsonCodec: JsonValueCodec[InBoundGetAccountAttributeById] = JsonCodecs.derived
}

case class OutBoundDeleteProductAttribute(outboundAdapterCallContext: OutboundAdapterCallContext,
  productAttributeId: String
) extends TopicTrait

object OutBoundDeleteProductAttribute {
  given jsonCodec: JsonValueCodec[OutBoundDeleteProductAttribute] = JsonCodecs.derived
}

case class InBoundDeleteProductAttribute(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteProductAttribute {
  given jsonCodec: JsonValueCodec[InBoundDeleteProductAttribute] = JsonCodecs.derived
}

case class OutBoundDeleteUserAuthContexts(outboundAdapterCallContext: OutboundAdapterCallContext,
  userId: String
) extends TopicTrait

object OutBoundDeleteUserAuthContexts {
  given jsonCodec: JsonValueCodec[OutBoundDeleteUserAuthContexts] = JsonCodecs.derived
}

case class InBoundDeleteUserAuthContexts(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteUserAuthContexts {
  given jsonCodec: JsonValueCodec[InBoundDeleteUserAuthContexts] = JsonCodecs.derived
}

case class OutBoundDeleteUserAuthContextById(outboundAdapterCallContext: OutboundAdapterCallContext,
  userAuthContextId: String
) extends TopicTrait

object OutBoundDeleteUserAuthContextById {
  given jsonCodec: JsonValueCodec[OutBoundDeleteUserAuthContextById] = JsonCodecs.derived
}

case class InBoundDeleteUserAuthContextById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteUserAuthContextById {
  given jsonCodec: JsonValueCodec[InBoundDeleteUserAuthContextById] = JsonCodecs.derived
}

case class OutBoundDeleteCustomerAddress(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerAddressId: String) extends TopicTrait

object OutBoundDeleteCustomerAddress {
  given jsonCodec: JsonValueCodec[OutBoundDeleteCustomerAddress] = JsonCodecs.derived
}

case class InBoundDeleteCustomerAddress(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteCustomerAddress {
  given jsonCodec: JsonValueCodec[InBoundDeleteCustomerAddress] = JsonCodecs.derived
}

case class OutBoundCreateUserAuthContextUpdate(outboundAdapterCallContext: OutboundAdapterCallContext,
  userId: String,
  key: String,
  value: String) extends TopicTrait

object OutBoundCreateUserAuthContextUpdate {
  given jsonCodec: JsonValueCodec[OutBoundCreateUserAuthContextUpdate] = JsonCodecs.derived
}

case class InBoundCreateUserAuthContextUpdate(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: UserAuthContextUpdateCommons) extends InBoundTrait[UserAuthContextUpdateCommons]

object InBoundCreateUserAuthContextUpdate {
  given jsonCodec: JsonValueCodec[InBoundCreateUserAuthContextUpdate] = JsonCodecs.derived
}

case class OutBoundDeleteTaxResidence(outboundAdapterCallContext: OutboundAdapterCallContext,
  taxResourceId: String) extends TopicTrait

object OutBoundDeleteTaxResidence {
  given jsonCodec: JsonValueCodec[OutBoundDeleteTaxResidence] = JsonCodecs.derived
}

case class InBoundDeleteTaxResidence(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteTaxResidence {
  given jsonCodec: JsonValueCodec[InBoundDeleteTaxResidence] = JsonCodecs.derived
}

case class OutBoundUpdateCustomerGeneralData(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String,
  legalName: Option[String],
  faceImage: Option[CustomerFaceImageTrait],
  dateOfBirth: Option[Date],
  relationshipStatus: Option[String],
  dependents: Option[Int],
  highestEducationAttained: Option[String],
  employmentStatus: Option[String],
  title: Option[String],
  branchId: Option[String],
  nameSuffix: Option[String],
  customerType: Option[String],
  parentCustomerId: Option[String]
) extends TopicTrait

object OutBoundUpdateCustomerGeneralData {
  given jsonCodec: JsonValueCodec[OutBoundUpdateCustomerGeneralData] = JsonCodecs.derived
}

case class InBoundUpdateCustomerGeneralData(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerCommons) extends InBoundTrait[CustomerCommons]

object InBoundUpdateCustomerGeneralData {
  given jsonCodec: JsonValueCodec[InBoundUpdateCustomerGeneralData] = JsonCodecs.derived
}

case class OutBoundUpdateCustomerCreditData(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String,
  creditRating: Option[String],
  creditSource: Option[String],
  creditLimit: Option[AmountOfMoney]) extends TopicTrait

object OutBoundUpdateCustomerCreditData {
  given jsonCodec: JsonValueCodec[OutBoundUpdateCustomerCreditData] = JsonCodecs.derived
}

case class InBoundUpdateCustomerCreditData(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerCommons) extends InBoundTrait[CustomerCommons]

object InBoundUpdateCustomerCreditData {
  given jsonCodec: JsonValueCodec[InBoundUpdateCustomerCreditData] = JsonCodecs.derived
}

case class OutBoundUpdateCustomerScaData(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String,
  mobileNumber: Option[String],
  email: Option[String],
  customerNumber: Option[String]) extends TopicTrait

object OutBoundUpdateCustomerScaData {
  given jsonCodec: JsonValueCodec[OutBoundUpdateCustomerScaData] = JsonCodecs.derived
}

case class InBoundUpdateCustomerScaData(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerCommons) extends InBoundTrait[CustomerCommons]

object InBoundUpdateCustomerScaData {
  given jsonCodec: JsonValueCodec[InBoundUpdateCustomerScaData] = JsonCodecs.derived
}

case class OutBoundCheckCustomerNumberAvailable(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  customerNumber: String) extends TopicTrait

object OutBoundCheckCustomerNumberAvailable {
  given jsonCodec: JsonValueCodec[OutBoundCheckCustomerNumberAvailable] = JsonCodecs.derived
}

case class InBoundCheckCustomerNumberAvailable(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundCheckCustomerNumberAvailable {
  given jsonCodec: JsonValueCodec[InBoundCheckCustomerNumberAvailable] = JsonCodecs.derived
}

case class OutBoundUpdateBankAccount(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  accountType: String,
  accountLabel: String,
  branchId: String,
  accountRoutings: List[AccountRouting]
) extends TopicTrait

object OutBoundUpdateBankAccount {
  given jsonCodec: JsonValueCodec[OutBoundUpdateBankAccount] = JsonCodecs.derived
}

case class InBoundUpdateBankAccount(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundUpdateBankAccount {
  given jsonCodec: JsonValueCodec[InBoundUpdateBankAccount] = JsonCodecs.derived
}

case class OutBoundUpdatePhysicalCard(outboundAdapterCallContext: OutboundAdapterCallContext,
  cardId: String,
  bankCardNumber: String,
  nameOnCard: String,
  cardType: String,
  issueNumber: String,
  serialNumber: String,
  validFrom: Date,
  expires: Date,
  enabled: Boolean,
  cancelled: Boolean,
  onHotList: Boolean,
  technology: String,
  networks: List[String],
  allows: List[String],
  accountId: String,
  bankId: String,
  replacement: Option[CardReplacementInfo],
  pinResets: List[PinResetInfo],
  collected: Option[CardCollectionInfo],
  posted: Option[CardPostedInfo],
  customerId: String
) extends TopicTrait

object OutBoundUpdatePhysicalCard {
  given jsonCodec: JsonValueCodec[OutBoundUpdatePhysicalCard] = JsonCodecs.derived
}

case class InBoundUpdatePhysicalCard(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: PhysicalCard) extends InBoundTrait[PhysicalCard]

object InBoundUpdatePhysicalCard {
  given jsonCodec: JsonValueCodec[InBoundUpdatePhysicalCard] = JsonCodecs.derived
}

case class OutBoundDeletePhysicalCardForBank(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  cardId: String) extends TopicTrait

object OutBoundDeletePhysicalCardForBank {
  given jsonCodec: JsonValueCodec[OutBoundDeletePhysicalCardForBank] = JsonCodecs.derived
}

case class InBoundDeletePhysicalCardForBank(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeletePhysicalCardForBank {
  given jsonCodec: JsonValueCodec[InBoundDeletePhysicalCardForBank] = JsonCodecs.derived
}

case class OutBoundGetPhysicalCardForBank(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  cardId: String) extends TopicTrait

object OutBoundGetPhysicalCardForBank {
  given jsonCodec: JsonValueCodec[OutBoundGetPhysicalCardForBank] = JsonCodecs.derived
}

case class InBoundGetPhysicalCardForBank(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: PhysicalCard) extends InBoundTrait[PhysicalCard]

object InBoundGetPhysicalCardForBank {
  given jsonCodec: JsonValueCodec[InBoundGetPhysicalCardForBank] = JsonCodecs.derived
}

case class OutBoundGetPhysicalCardsForBank(outboundAdapterCallContext: OutboundAdapterCallContext,
  bank: Bank,
  user: User,
  limit: Int,
  offset: Int,
  fromDate: String,
  toDate: String) extends TopicTrait

object OutBoundGetPhysicalCardsForBank {
  given jsonCodec: JsonValueCodec[OutBoundGetPhysicalCardsForBank] = JsonCodecs.derived
}

case class InBoundGetPhysicalCardsForBank(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[PhysicalCard]) extends InBoundTrait[List[PhysicalCard]]

object InBoundGetPhysicalCardsForBank {
  given jsonCodec: JsonValueCodec[InBoundGetPhysicalCardsForBank] = JsonCodecs.derived
}

//bankCardNumber, nameOnCard, cardType, issueNumber, serialNumber, validFrom, expires, enabled, cancelled, onHotList, technology, networks, allows, accountId, bankId, replacement, pinResets, collected, posted, customerId
case class OutBoundCreatePhysicalCard(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankCardNumber: String,
  nameOnCard: String,
  cardType: String,
  issueNumber: String,
  serialNumber: String,
  validFrom: Date,
  expires: Date,
  enabled: Boolean,
  cancelled: Boolean,
  onHotList: Boolean,
  technology: String,
  networks: List[String],
  allows: List[String],
  accountId: String,
  bankId: String,
  replacement: Option[CardReplacementInfo],
  pinResets: List[PinResetInfo],
  collected: Option[CardCollectionInfo],
  posted: Option[CardPostedInfo],
  customerId: String,
  cvv: String,
  brand: String
) extends TopicTrait

object OutBoundCreatePhysicalCard {
  given jsonCodec: JsonValueCodec[OutBoundCreatePhysicalCard] = JsonCodecs.derived
}

case class InBoundCreatePhysicalCard(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: PhysicalCard) extends InBoundTrait[PhysicalCard]

object InBoundCreatePhysicalCard {
  given jsonCodec: JsonValueCodec[InBoundCreatePhysicalCard] = JsonCodecs.derived
}


case class OutBoundGetTransactionRequestImpl(outboundAdapterCallContext: OutboundAdapterCallContext,
  transactionRequestId: TransactionRequestId) extends TopicTrait

object OutBoundGetTransactionRequestImpl {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionRequestImpl] = JsonCodecs.derived
}

case class InBoundGetTransactionRequestImpl(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequest) extends InBoundTrait[TransactionRequest]

object InBoundGetTransactionRequestImpl {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionRequestImpl] = JsonCodecs.derived
}


case class OutBoundGetCustomerByCustomerId(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String) extends TopicTrait

object OutBoundGetCustomerByCustomerId {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerByCustomerId] = JsonCodecs.derived
}

case class InBoundGetCustomerByCustomerId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerCommons) extends InBoundTrait[CustomerCommons]

object InBoundGetCustomerByCustomerId {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerByCustomerId] = JsonCodecs.derived
}

case class OutBoundCreateOrUpdateKycCheck(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  customerId: String,
  id: String,
  customerNumber: String,
  date: Date,
  how: String,
  staffUserId: String,
  mStaffName: String,
  mSatisfied: Boolean,
  comments: String) extends TopicTrait

object OutBoundCreateOrUpdateKycCheck {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateKycCheck] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateKycCheck(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: KycCheckCommons) extends InBoundTrait[KycCheckCommons]

object InBoundCreateOrUpdateKycCheck {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateKycCheck] = JsonCodecs.derived
}

case class OutBoundCreateOrUpdateKycDocument(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  customerId: String,
  id: String,
  customerNumber: String,
  `type`: String,
  number: String,
  issueDate: Date,
  issuePlace: String,
  expiryDate: Date) extends TopicTrait

object OutBoundCreateOrUpdateKycDocument {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateKycDocument] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateKycDocument(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: KycDocument) extends InBoundTrait[KycDocument]

object InBoundCreateOrUpdateKycDocument {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateKycDocument] = JsonCodecs.derived
}

case class OutBoundCreateOrUpdateKycMedia(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  customerId: String,
  id: String,
  customerNumber: String,
  `type`: String,
  url: String,
  date: Date,
  relatesToKycDocumentId: String,
  relatesToKycCheckId: String) extends TopicTrait

object OutBoundCreateOrUpdateKycMedia {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateKycMedia] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateKycMedia(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: KycMediaCommons) extends InBoundTrait[KycMediaCommons]

object InBoundCreateOrUpdateKycMedia {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateKycMedia] = JsonCodecs.derived
}

case class OutBoundCreateOrUpdateKycStatus(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  customerId: String,
  customerNumber: String,
  ok: Boolean,
  date: Date) extends TopicTrait

object OutBoundCreateOrUpdateKycStatus {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateKycStatus] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateKycStatus(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: KycStatusCommons) extends InBoundTrait[KycStatusCommons]

object InBoundCreateOrUpdateKycStatus {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateKycStatus] = JsonCodecs.derived
}

case class OutBoundGetKycChecks(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String) extends TopicTrait

object OutBoundGetKycChecks {
  given jsonCodec: JsonValueCodec[OutBoundGetKycChecks] = JsonCodecs.derived
}

case class InBoundGetKycChecks(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[KycCheckCommons]) extends InBoundTrait[List[KycCheckCommons]]

object InBoundGetKycChecks {
  given jsonCodec: JsonValueCodec[InBoundGetKycChecks] = JsonCodecs.derived
}

case class OutBoundGetKycDocuments(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String) extends TopicTrait

object OutBoundGetKycDocuments {
  given jsonCodec: JsonValueCodec[OutBoundGetKycDocuments] = JsonCodecs.derived
}

case class InBoundGetKycDocuments(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[KycDocumentCommons]) extends InBoundTrait[List[KycDocumentCommons]]

object InBoundGetKycDocuments {
  given jsonCodec: JsonValueCodec[InBoundGetKycDocuments] = JsonCodecs.derived
}

case class OutBoundGetKycMedias(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String) extends TopicTrait

object OutBoundGetKycMedias {
  given jsonCodec: JsonValueCodec[OutBoundGetKycMedias] = JsonCodecs.derived
}

case class InBoundGetKycMedias(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[KycMediaCommons]) extends InBoundTrait[List[KycMediaCommons]]

object InBoundGetKycMedias {
  given jsonCodec: JsonValueCodec[InBoundGetKycMedias] = JsonCodecs.derived
}

case class OutBoundGetKycStatuses(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String) extends TopicTrait

object OutBoundGetKycStatuses {
  given jsonCodec: JsonValueCodec[OutBoundGetKycStatuses] = JsonCodecs.derived
}

case class InBoundGetKycStatuses(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[KycStatusCommons]) extends InBoundTrait[List[KycStatusCommons]]

object InBoundGetKycStatuses {
  given jsonCodec: JsonValueCodec[InBoundGetKycStatuses] = JsonCodecs.derived
}


case class OutBoundCreateBankAccount(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  accountType: String,
  accountLabel: String,
  currency: String,
  initialBalance: BigDecimal,
  accountHolderName: String,
  branchId: String,
  accountRoutings: List[AccountRouting]) extends TopicTrait

object OutBoundCreateBankAccount {
  given jsonCodec: JsonValueCodec[OutBoundCreateBankAccount] = JsonCodecs.derived
}

case class InBoundCreateBankAccount(inboundAdapterCallContext: InboundAdapterCallContext,
  status: Status,
  data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundCreateBankAccount {
  given jsonCodec: JsonValueCodec[InBoundCreateBankAccount] = JsonCodecs.derived
}

case class OutBoundCreateMessage(outboundAdapterCallContext: OutboundAdapterCallContext,
  user: User,
  bankId: BankId,
  message: String,
  fromDepartment: String,
  fromPerson: String) extends TopicTrait

object OutBoundCreateMessage {
  given jsonCodec: JsonValueCodec[OutBoundCreateMessage] = JsonCodecs.derived
}

case class InBoundCreateMessage(inboundAdapterCallContext: InboundAdapterCallContext,
  status: Status,
  data: CustomerMessageCommons) extends InBoundTrait[CustomerMessageCommons]

object InBoundCreateMessage {
  given jsonCodec: JsonValueCodec[InBoundCreateMessage] = JsonCodecs.derived
}

case class OutBoundValidateChallengeAnswer(outboundAdapterCallContext: OutboundAdapterCallContext,
  challengeId: String,
  hashOfSuppliedAnswer: String) extends TopicTrait

object OutBoundValidateChallengeAnswer {
  given jsonCodec: JsonValueCodec[OutBoundValidateChallengeAnswer] = JsonCodecs.derived
}

case class InBoundValidateChallengeAnswer(inboundAdapterCallContext: InboundAdapterCallContext,
  status: Status,
  data: Boolean) extends InBoundTrait[Boolean]

object InBoundValidateChallengeAnswer {
  given jsonCodec: JsonValueCodec[InBoundValidateChallengeAnswer] = JsonCodecs.derived
}


case class OutBoundValidateChallengeAnswerV2(outboundAdapterCallContext: OutboundAdapterCallContext,
  challengeId: String,
  suppliedAnswer: String,
  suppliedAnswerType: SuppliedAnswerType) extends TopicTrait

object OutBoundValidateChallengeAnswerV2 {
  given jsonCodec: JsonValueCodec[OutBoundValidateChallengeAnswerV2] = JsonCodecs.derived
}

case class InBoundValidateChallengeAnswerV2(inboundAdapterCallContext: InboundAdapterCallContext,
  status: Status,
  data: Boolean) extends InBoundTrait[Boolean]

object InBoundValidateChallengeAnswerV2 {
  given jsonCodec: JsonValueCodec[InBoundValidateChallengeAnswerV2] = JsonCodecs.derived
}

//---------------------


case class OutBoundGetBankLegacy(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId) extends TopicTrait

object OutBoundGetBankLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetBankLegacy] = JsonCodecs.derived
}

case class InBoundGetBankLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankCommons) extends InBoundTrait[BankCommons]

object InBoundGetBankLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetBankLegacy] = JsonCodecs.derived
}


case class OutBoundGetBanksLegacy(outboundAdapterCallContext: OutboundAdapterCallContext) extends TopicTrait

object OutBoundGetBanksLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetBanksLegacy] = JsonCodecs.derived
}

case class InBoundGetBanksLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[BankCommons]) extends InBoundTrait[List[BankCommons]]

object InBoundGetBanksLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetBanksLegacy] = JsonCodecs.derived
}


case class OutBoundGetBankAccountsForUserLegacy(outboundAdapterCallContext: OutboundAdapterCallContext,
  provider: String, username: String) extends TopicTrait

object OutBoundGetBankAccountsForUserLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountsForUserLegacy] = JsonCodecs.derived
}

case class InBoundGetBankAccountsForUserLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[InboundAccountCommons]) extends InBoundTrait[List[InboundAccountCommons]]

object InBoundGetBankAccountsForUserLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountsForUserLegacy] = JsonCodecs.derived
}


case class OutBoundGetBankAccountLegacy(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId) extends TopicTrait

object OutBoundGetBankAccountLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountLegacy] = JsonCodecs.derived
}

case class InBoundGetBankAccountLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundGetBankAccountLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountLegacy] = JsonCodecs.derived
}


case class OutBoundGetBankAccountByRouting(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: Option[BankId],
  scheme: String,
  address: String) extends TopicTrait

object OutBoundGetBankAccountByRouting {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountByRouting] = JsonCodecs.derived
}

case class InBoundGetBankAccountByRouting(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundGetBankAccountByRouting {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountByRouting] = JsonCodecs.derived
}


case class OutBoundGetCoreBankAccountsLegacy(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankIdAccountIds: List[BankIdAccountId]) extends TopicTrait

object OutBoundGetCoreBankAccountsLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetCoreBankAccountsLegacy] = JsonCodecs.derived
}

case class InBoundGetCoreBankAccountsLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CoreAccount]) extends InBoundTrait[List[CoreAccount]]

object InBoundGetCoreBankAccountsLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetCoreBankAccountsLegacy] = JsonCodecs.derived
}


case class OutBoundGetBankAccountsHeldLegacy(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankIdAccountIds: List[BankIdAccountId]) extends TopicTrait

object OutBoundGetBankAccountsHeldLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountsHeldLegacy] = JsonCodecs.derived
}

case class InBoundGetBankAccountsHeldLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[AccountHeld]) extends InBoundTrait[List[AccountHeld]]

object InBoundGetBankAccountsHeldLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountsHeldLegacy] = JsonCodecs.derived
}


case class OutBoundCheckBankAccountExistsLegacy(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId) extends TopicTrait

object OutBoundCheckBankAccountExistsLegacy {
  given jsonCodec: JsonValueCodec[OutBoundCheckBankAccountExistsLegacy] = JsonCodecs.derived
}

case class InBoundCheckBankAccountExistsLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundCheckBankAccountExistsLegacy {
  given jsonCodec: JsonValueCodec[InBoundCheckBankAccountExistsLegacy] = JsonCodecs.derived
}


case class OutBoundGetCounterpartyByCounterpartyIdLegacy(outboundAdapterCallContext: OutboundAdapterCallContext,
  counterpartyId: CounterpartyId) extends TopicTrait

object OutBoundGetCounterpartyByCounterpartyIdLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetCounterpartyByCounterpartyIdLegacy] = JsonCodecs.derived
}

case class InBoundGetCounterpartyByCounterpartyIdLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CounterpartyTraitCommons) extends InBoundTrait[CounterpartyTraitCommons]

object InBoundGetCounterpartyByCounterpartyIdLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetCounterpartyByCounterpartyIdLegacy] = JsonCodecs.derived
}


case class OutBoundGetCounterpartiesLegacy(outboundAdapterCallContext: OutboundAdapterCallContext,
  thisBankId: BankId,
  thisAccountId: AccountId,
  viewId: ViewId) extends TopicTrait

object OutBoundGetCounterpartiesLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetCounterpartiesLegacy] = JsonCodecs.derived
}

case class InBoundGetCounterpartiesLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CounterpartyTraitCommons]) extends InBoundTrait[List[CounterpartyTraitCommons]]

object InBoundGetCounterpartiesLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetCounterpartiesLegacy] = JsonCodecs.derived
}


case class OutBoundGetTransactionsLegacy(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  limit: Int,
  offset: Int,
  fromDate: String,
  toDate: String) extends TopicTrait

object OutBoundGetTransactionsLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionsLegacy] = JsonCodecs.derived
}

case class InBoundGetTransactionsLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[Transaction]) extends InBoundTrait[List[Transaction]]

object InBoundGetTransactionsLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionsLegacy] = JsonCodecs.derived
}


case class OutBoundGetTransactionLegacy(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  transactionId: TransactionId) extends TopicTrait

object OutBoundGetTransactionLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionLegacy] = JsonCodecs.derived
}

case class InBoundGetTransactionLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Transaction) extends InBoundTrait[Transaction]

object InBoundGetTransactionLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionLegacy] = JsonCodecs.derived
}


case class OutBoundCreatePhysicalCardLegacy(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankCardNumber: String,
  nameOnCard: String,
  cardType: String,
  issueNumber: String,
  serialNumber: String,
  validFrom: Date,
  expires: Date,
  enabled: Boolean,
  cancelled: Boolean,
  onHotList: Boolean,
  technology: String,
  networks: List[String],
  allows: List[String],
  accountId: String,
  bankId: String,
  replacement: Option[CardReplacementInfo],
  pinResets: List[PinResetInfo],
  collected: Option[CardCollectionInfo],
  posted: Option[CardPostedInfo],
  customerId: String,
  cvv: String = "",
  brand: String = "") extends TopicTrait

object OutBoundCreatePhysicalCardLegacy {
  given jsonCodec: JsonValueCodec[OutBoundCreatePhysicalCardLegacy] = JsonCodecs.derived
}

case class InBoundCreatePhysicalCardLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: PhysicalCard) extends InBoundTrait[PhysicalCard]

object InBoundCreatePhysicalCardLegacy {
  given jsonCodec: JsonValueCodec[InBoundCreatePhysicalCardLegacy] = JsonCodecs.derived
}


case class OutBoundCreateBankAccountLegacy(bankId: BankId,
  accountId: AccountId,
  accountType: String,
  accountLabel: String,
  currency: String,
  initialBalance: BigDecimal,
  accountHolderName: String,
  branchId: String,
  accountRoutings: List[AccountRouting]) extends TopicTrait

object OutBoundCreateBankAccountLegacy {
  given jsonCodec: JsonValueCodec[OutBoundCreateBankAccountLegacy] = JsonCodecs.derived
}

case class InBoundCreateBankAccountLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundCreateBankAccountLegacy {
  given jsonCodec: JsonValueCodec[InBoundCreateBankAccountLegacy] = JsonCodecs.derived
}


case class OutBoundGetCustomerByCustomerIdLegacy(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String) extends TopicTrait

object OutBoundGetCustomerByCustomerIdLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerByCustomerIdLegacy] = JsonCodecs.derived
}

case class InBoundGetCustomerByCustomerIdLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerCommons) extends InBoundTrait[CustomerCommons]

object InBoundGetCustomerByCustomerIdLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerByCustomerIdLegacy] = JsonCodecs.derived
}

case class OutBoundGetBankAccountByIban(outboundAdapterCallContext: OutboundAdapterCallContext,
  iban: String) extends TopicTrait

object OutBoundGetBankAccountByIban {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountByIban] = JsonCodecs.derived
}

case class InBoundGetBankAccountByIban(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundGetBankAccountByIban {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountByIban] = JsonCodecs.derived
}

case class OutBoundGetBankAccounts(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankIdAccountIds: List[BankIdAccountId]) extends TopicTrait

object OutBoundGetBankAccounts {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccounts] = JsonCodecs.derived
}

case class InBoundGetBankAccounts(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[BankAccountCommons]) extends InBoundTrait[List[BankAccountCommons]]

object InBoundGetBankAccounts {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccounts] = JsonCodecs.derived
}

case class OutBoundDynamicEntityProcess(outboundAdapterCallContext: OutboundAdapterCallContext,
  operation: DynamicEntityOperation,
  entityName: String,
  requestBody: Option[JObject],
  entityId: Option[String],
  bankId: Option[String],
  queryParameters: Option[Map[String, List[String]]],
  userId: Option[String],
  isPersonalEntity: Boolean) extends TopicTrait

object OutBoundDynamicEntityProcess {
  given jsonCodec: JsonValueCodec[OutBoundDynamicEntityProcess] = JsonCodecs.derived
}

case class InBoundDynamicEntityProcess(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: JValue) extends InBoundTrait[JValue]

object InBoundDynamicEntityProcess {
  given jsonCodec: JsonValueCodec[InBoundDynamicEntityProcess] = JsonCodecs.derived
}

// because swagger generate not support JValue type, so here supply too xxxDoc TO generate correct request and response body example
case class FooBar(name: String, number: Int, fooBarId: Option[String] = None)

object FooBar {
  given jsonCodec: JsonValueCodec[FooBar] = JsonCodecs.derived
}

case class OutBoundDynamicEntityProcessDoc(outboundAdapterCallContext: OutboundAdapterCallContext,
  operation: DynamicEntityOperation,
  entityName: String,
  requestBody: Option[FooBar],
  entityId: Option[String]) extends TopicTrait

object OutBoundDynamicEntityProcessDoc {
  given jsonCodec: JsonValueCodec[OutBoundDynamicEntityProcessDoc] = JsonCodecs.derived
}

case class InBoundDynamicEntityProcessDoc(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: FooBar) extends InBoundTrait[FooBar]

object InBoundDynamicEntityProcessDoc {
  given jsonCodec: JsonValueCodec[InBoundDynamicEntityProcessDoc] = JsonCodecs.derived
}


// --------------------- some special connector methods corresponding InBound and OutBound
case class OutBoundCreateChallenges(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, accountId: AccountId, userIds: List[String], transactionRequestType: TransactionRequestType, transactionRequestId: String, scaMethod: Option[StrongCustomerAuthentication.SCA]) extends TopicTrait

object OutBoundCreateChallenges {
  given jsonCodec: JsonValueCodec[OutBoundCreateChallenges] = JsonCodecs.derived
}

case class InBoundCreateChallenges(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[String]) extends InBoundTrait[List[String]]

object InBoundCreateChallenges {
  given jsonCodec: JsonValueCodec[InBoundCreateChallenges] = JsonCodecs.derived
}


case class OutBoundGetCounterpartyFromTransaction(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, accountId: AccountId, counterpartyId: String) extends TopicTrait

object OutBoundGetCounterpartyFromTransaction {
  given jsonCodec: JsonValueCodec[OutBoundGetCounterpartyFromTransaction] = JsonCodecs.derived
}

case class InBoundGetCounterpartyFromTransaction(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Counterparty) extends InBoundTrait[Counterparty]

object InBoundGetCounterpartyFromTransaction {
  given jsonCodec: JsonValueCodec[InBoundGetCounterpartyFromTransaction] = JsonCodecs.derived
}

case class OutBoundGetCounterpartiesFromTransaction(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, accountId: AccountId) extends TopicTrait

object OutBoundGetCounterpartiesFromTransaction {
  given jsonCodec: JsonValueCodec[OutBoundGetCounterpartiesFromTransaction] = JsonCodecs.derived
}

case class InBoundGetCounterpartiesFromTransaction(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[Counterparty]) extends InBoundTrait[List[Counterparty]]

object InBoundGetCounterpartiesFromTransaction {
  given jsonCodec: JsonValueCodec[InBoundGetCounterpartiesFromTransaction] = JsonCodecs.derived
}

case class OutBoundGetCounterparty(outboundAdapterCallContext: OutboundAdapterCallContext, thisBankId: BankId, thisAccountId: AccountId, couterpartyId: String) extends TopicTrait

object OutBoundGetCounterparty {
  given jsonCodec: JsonValueCodec[OutBoundGetCounterparty] = JsonCodecs.derived
}

case class InBoundGetCounterparty(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Counterparty) extends InBoundTrait[Counterparty]

object InBoundGetCounterparty {
  given jsonCodec: JsonValueCodec[InBoundGetCounterparty] = JsonCodecs.derived
}

case class OutBoundGetPhysicalCardsForUser(outboundAdapterCallContext: OutboundAdapterCallContext, user: User) extends TopicTrait

object OutBoundGetPhysicalCardsForUser {
  given jsonCodec: JsonValueCodec[OutBoundGetPhysicalCardsForUser] = JsonCodecs.derived
}

case class InBoundGetPhysicalCardsForUser(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[PhysicalCard]) extends InBoundTrait[List[PhysicalCard]]

object InBoundGetPhysicalCardsForUser {
  given jsonCodec: JsonValueCodec[InBoundGetPhysicalCardsForUser] = JsonCodecs.derived
}


case class OutBoundCreateTransactionRequest(outboundAdapterCallContext: OutboundAdapterCallContext, initiator: User, fromAccount: BankAccount, toAccount: BankAccount, transactionRequestType: TransactionRequestType, body: TransactionRequestBody) extends TopicTrait

object OutBoundCreateTransactionRequest {
  given jsonCodec: JsonValueCodec[OutBoundCreateTransactionRequest] = JsonCodecs.derived
}

case class InBoundCreateTransactionRequest(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequest) extends InBoundTrait[TransactionRequest]

object InBoundCreateTransactionRequest {
  given jsonCodec: JsonValueCodec[InBoundCreateTransactionRequest] = JsonCodecs.derived
}

case class OutBoundGetStatus(outboundAdapterCallContext: OutboundAdapterCallContext, challengeThresholdAmount: BigDecimal, transactionRequestCommonBodyAmount: BigDecimal, transactionRequestType: TransactionRequestType) extends TopicTrait

object OutBoundGetStatus {
  given jsonCodec: JsonValueCodec[OutBoundGetStatus] = JsonCodecs.derived
}

case class InBoundGetStatus(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, statusValue: String, data: TransactionRequestStatus.Value) extends InBoundTrait[TransactionRequestStatus.Value]

object InBoundGetStatus {
  given jsonCodec: JsonValueCodec[InBoundGetStatus] = JsonCodecs.derived
}


case class OutBoundGetChargeValue(outboundAdapterCallContext: OutboundAdapterCallContext, chargeLevelAmount: BigDecimal, transactionRequestCommonBodyAmount: BigDecimal) extends TopicTrait

object OutBoundGetChargeValue {
  given jsonCodec: JsonValueCodec[OutBoundGetChargeValue] = JsonCodecs.derived
}

case class InBoundGetChargeValue(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: String) extends InBoundTrait[String]

object InBoundGetChargeValue {
  given jsonCodec: JsonValueCodec[InBoundGetChargeValue] = JsonCodecs.derived
}

case class OutBoundCreateTransactionRequestv400(outboundAdapterCallContext: OutboundAdapterCallContext, initiator: User, viewId: ViewId, fromAccount: BankAccount, toAccount: BankAccount, transactionRequestType: TransactionRequestType,
  transactionRequestCommonBody: TransactionRequestCommonBodyJSON,
  detailsPlain: String,
  chargePolicy: String,
  challengeType: Option[String],
  scaMethod: Option[StrongCustomerAuthentication.SCA],
  reasons: Option[List[TransactionRequestReason]],
) extends TopicTrait

object OutBoundCreateTransactionRequestv400 {
  given jsonCodec: JsonValueCodec[OutBoundCreateTransactionRequestv400] = JsonCodecs.derived
}

case class InBoundCreateTransactionRequestv400(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequest) extends InBoundTrait[TransactionRequest]

object InBoundCreateTransactionRequestv400 {
  given jsonCodec: JsonValueCodec[InBoundCreateTransactionRequestv400] = JsonCodecs.derived
}

case class OutBoundCreateTransactionRequestSepaCreditTransfersBGV1(
  outboundAdapterCallContext: OutboundAdapterCallContext, 
  initiator: Option[User],
  paymentServiceType: PaymentServiceTypes.Value,
  transactionRequestType: TransactionRequestTypes.Value,
  transactionRequestBody: SepaCreditTransfersBerlinGroupV13,
) extends TopicTrait

object OutBoundCreateTransactionRequestSepaCreditTransfersBGV1 {
  given jsonCodec: JsonValueCodec[OutBoundCreateTransactionRequestSepaCreditTransfersBGV1] = JsonCodecs.derived
}

case class InBoundCreateTransactionRequestSepaCreditTransfersBGV1(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequestBGV1) extends InBoundTrait[TransactionRequestBGV1]

object InBoundCreateTransactionRequestSepaCreditTransfersBGV1 {
  given jsonCodec: JsonValueCodec[InBoundCreateTransactionRequestSepaCreditTransfersBGV1] = JsonCodecs.derived
}

case class OutBoundCreateTransactionRequestPeriodicSepaCreditTransfersBGV1(
  outboundAdapterCallContext: OutboundAdapterCallContext, initiator: Option[User],
  paymentServiceType: PaymentServiceTypes.Value,
  transactionRequestType: TransactionRequestTypes.Value,
  transactionRequestBody: PeriodicSepaCreditTransfersBerlinGroupV13,
) extends TopicTrait

object OutBoundCreateTransactionRequestPeriodicSepaCreditTransfersBGV1 {
  given jsonCodec: JsonValueCodec[OutBoundCreateTransactionRequestPeriodicSepaCreditTransfersBGV1] = JsonCodecs.derived
}

case class InBoundCreateTransactionRequestPeriodicSepaCreditTransfersBGV1(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequestBGV1) extends InBoundTrait[TransactionRequestBGV1]

object InBoundCreateTransactionRequestPeriodicSepaCreditTransfersBGV1 {
  given jsonCodec: JsonValueCodec[InBoundCreateTransactionRequestPeriodicSepaCreditTransfersBGV1] = JsonCodecs.derived
}

case class OutBoundCreateTransactionRequestImpl(outboundAdapterCallContext: OutboundAdapterCallContext, transactionRequestId: TransactionRequestId, transactionRequestType: TransactionRequestType, fromAccount: BankAccount, counterparty: BankAccount, body: TransactionRequestBody, status: String, charge: TransactionRequestCharge) extends TopicTrait

object OutBoundCreateTransactionRequestImpl {
  given jsonCodec: JsonValueCodec[OutBoundCreateTransactionRequestImpl] = JsonCodecs.derived
}

case class InBoundCreateTransactionRequestImpl(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequest) extends InBoundTrait[TransactionRequest]

object InBoundCreateTransactionRequestImpl {
  given jsonCodec: JsonValueCodec[InBoundCreateTransactionRequestImpl] = JsonCodecs.derived
}

case class OutBoundSaveTransactionRequestTransaction(outboundAdapterCallContext: OutboundAdapterCallContext, transactionRequestId: TransactionRequestId, transactionId: TransactionId) extends TopicTrait

object OutBoundSaveTransactionRequestTransaction {
  given jsonCodec: JsonValueCodec[OutBoundSaveTransactionRequestTransaction] = JsonCodecs.derived
}

case class InBoundSaveTransactionRequestTransaction(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundSaveTransactionRequestTransaction {
  given jsonCodec: JsonValueCodec[InBoundSaveTransactionRequestTransaction] = JsonCodecs.derived
}

case class OutBoundSaveTransactionRequestTransactionImpl(outboundAdapterCallContext: OutboundAdapterCallContext, transactionRequestId: TransactionRequestId, transactionId: TransactionId) extends TopicTrait

object OutBoundSaveTransactionRequestTransactionImpl {
  given jsonCodec: JsonValueCodec[OutBoundSaveTransactionRequestTransactionImpl] = JsonCodecs.derived
}

case class InBoundSaveTransactionRequestTransactionImpl(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundSaveTransactionRequestTransactionImpl {
  given jsonCodec: JsonValueCodec[InBoundSaveTransactionRequestTransactionImpl] = JsonCodecs.derived
}

case class OutBoundSaveTransactionRequestChallenge(outboundAdapterCallContext: OutboundAdapterCallContext, transactionRequestId: TransactionRequestId, challenge: TransactionRequestChallenge) extends TopicTrait

object OutBoundSaveTransactionRequestChallenge {
  given jsonCodec: JsonValueCodec[OutBoundSaveTransactionRequestChallenge] = JsonCodecs.derived
}

case class InBoundSaveTransactionRequestChallenge(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundSaveTransactionRequestChallenge {
  given jsonCodec: JsonValueCodec[InBoundSaveTransactionRequestChallenge] = JsonCodecs.derived
}

case class OutBoundSaveTransactionRequestChallengeImpl(outboundAdapterCallContext: OutboundAdapterCallContext, transactionRequestId: TransactionRequestId, challenge: TransactionRequestChallenge) extends TopicTrait

object OutBoundSaveTransactionRequestChallengeImpl {
  given jsonCodec: JsonValueCodec[OutBoundSaveTransactionRequestChallengeImpl] = JsonCodecs.derived
}

case class InBoundSaveTransactionRequestChallengeImpl(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundSaveTransactionRequestChallengeImpl {
  given jsonCodec: JsonValueCodec[InBoundSaveTransactionRequestChallengeImpl] = JsonCodecs.derived
}

case class OutBoundSaveTransactionRequestStatusImpl(outboundAdapterCallContext: OutboundAdapterCallContext, transactionRequestId: TransactionRequestId, status: String) extends TopicTrait

object OutBoundSaveTransactionRequestStatusImpl {
  given jsonCodec: JsonValueCodec[OutBoundSaveTransactionRequestStatusImpl] = JsonCodecs.derived
}

case class InBoundSaveTransactionRequestStatusImpl(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundSaveTransactionRequestStatusImpl {
  given jsonCodec: JsonValueCodec[InBoundSaveTransactionRequestStatusImpl] = JsonCodecs.derived
}

case class OutBoundGetTransactionRequests(outboundAdapterCallContext: OutboundAdapterCallContext, initiator: User, fromAccount: BankAccount) extends TopicTrait

object OutBoundGetTransactionRequests {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionRequests] = JsonCodecs.derived
}

case class InBoundGetTransactionRequests(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionRequest]) extends InBoundTrait[List[TransactionRequest]]

object InBoundGetTransactionRequests {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionRequests] = JsonCodecs.derived
}

case class OutBoundGetTransactionRequestTypes(outboundAdapterCallContext: OutboundAdapterCallContext, initiator: User, fromAccount: BankAccount) extends TopicTrait

object OutBoundGetTransactionRequestTypes {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionRequestTypes] = JsonCodecs.derived
}

case class InBoundGetTransactionRequestTypes(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionRequestType]) extends InBoundTrait[List[TransactionRequestType]]

object InBoundGetTransactionRequestTypes {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionRequestTypes] = JsonCodecs.derived
}

case class OutBoundCreateTransactionAfterChallenge(outboundAdapterCallContext: OutboundAdapterCallContext, initiator: User, transReqId: TransactionRequestId) extends TopicTrait

object OutBoundCreateTransactionAfterChallenge {
  given jsonCodec: JsonValueCodec[OutBoundCreateTransactionAfterChallenge] = JsonCodecs.derived
}

case class InBoundCreateTransactionAfterChallenge(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequest) extends InBoundTrait[TransactionRequest]

object InBoundCreateTransactionAfterChallenge {
  given jsonCodec: JsonValueCodec[InBoundCreateTransactionAfterChallenge] = JsonCodecs.derived
}


case class OutBoundCreateSandboxBankAccount(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, accountId: AccountId, accountNumber: String, accountType: String, accountLabel: String, currency: String, initialBalance: BigDecimal, accountHolderName: String, branchId: String, accountRoutings: List[AccountRouting]) extends TopicTrait

object OutBoundCreateSandboxBankAccount {
  given jsonCodec: JsonValueCodec[OutBoundCreateSandboxBankAccount] = JsonCodecs.derived
}

case class InBoundCreateSandboxBankAccount(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundCreateSandboxBankAccount {
  given jsonCodec: JsonValueCodec[InBoundCreateSandboxBankAccount] = JsonCodecs.derived
}


case class OutBoundUpdateAccountLabel(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, accountId: AccountId, label: String) extends TopicTrait

object OutBoundUpdateAccountLabel {
  given jsonCodec: JsonValueCodec[OutBoundUpdateAccountLabel] = JsonCodecs.derived
}

case class InBoundUpdateAccountLabel(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundUpdateAccountLabel {
  given jsonCodec: JsonValueCodec[InBoundUpdateAccountLabel] = JsonCodecs.derived
}

case class GetProductsParam(name: String, value: List[String])

object GetProductsParam {
  given jsonCodec: JsonValueCodec[GetProductsParam] = JsonCodecs.derived
}

case class OutBoundGetProducts(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, params: List[GetProductsParam]) extends TopicTrait

object OutBoundGetProducts {
  given jsonCodec: JsonValueCodec[OutBoundGetProducts] = JsonCodecs.derived
}

case class InBoundGetProducts(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ProductCommons]) extends InBoundTrait[List[ProductCommons]]

object InBoundGetProducts {
  given jsonCodec: JsonValueCodec[InBoundGetProducts] = JsonCodecs.derived
}

case class OutBoundGetProduct(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, productCode: ProductCode) extends TopicTrait

object OutBoundGetProduct {
  given jsonCodec: JsonValueCodec[OutBoundGetProduct] = JsonCodecs.derived
}

case class InBoundGetProduct(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: ProductCommons) extends InBoundTrait[ProductCommons]

object InBoundGetProduct {
  given jsonCodec: JsonValueCodec[InBoundGetProduct] = JsonCodecs.derived
}

case class OutBoundGetCurrentFxRate(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, fromCurrencyCode: String, toCurrencyCode: String) extends TopicTrait

object OutBoundGetCurrentFxRate {
  given jsonCodec: JsonValueCodec[OutBoundGetCurrentFxRate] = JsonCodecs.derived
}

case class InBoundGetCurrentFxRate(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: FXRateCommons) extends InBoundTrait[FXRateCommons]

object InBoundGetCurrentFxRate {
  given jsonCodec: JsonValueCodec[InBoundGetCurrentFxRate] = JsonCodecs.derived
}

case class OutBoundCreateOrUpdateFXRate(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: String, fromCurrencyCode: String, toCurrencyCode: String, conversionValue: Double, inverseConversionValue: Double, effectiveDate: Date) extends TopicTrait

object OutBoundCreateOrUpdateFXRate {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateFXRate] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateFXRate(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: FXRateCommons) extends InBoundTrait[FXRateCommons]

object InBoundCreateOrUpdateFXRate {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateFXRate] = JsonCodecs.derived
}


case class OutBoundGetBranchLegacy(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, branchId: BranchId) extends TopicTrait

object OutBoundGetBranchLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetBranchLegacy] = JsonCodecs.derived
}

case class InBoundGetBranchLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BranchTCommons) extends InBoundTrait[BranchTCommons]

object InBoundGetBranchLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetBranchLegacy] = JsonCodecs.derived
}

case class OutBoundGetAtmLegacy(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, atmId: AtmId) extends TopicTrait

object OutBoundGetAtmLegacy {
  given jsonCodec: JsonValueCodec[OutBoundGetAtmLegacy] = JsonCodecs.derived
}

case class InBoundGetAtmLegacy(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AtmTCommons) extends InBoundTrait[AtmTCommons]

object InBoundGetAtmLegacy {
  given jsonCodec: JsonValueCodec[InBoundGetAtmLegacy] = JsonCodecs.derived
}

case class OutBoundGetTransactionRequestTypeCharges(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, accountId: AccountId, viewId: ViewId, transactionRequestTypes: List[TransactionRequestType]) extends TopicTrait

object OutBoundGetTransactionRequestTypeCharges {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionRequestTypeCharges] = JsonCodecs.derived
}

case class InBoundGetTransactionRequestTypeCharges(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionRequestTypeChargeCommons]) extends InBoundTrait[List[TransactionRequestTypeChargeCommons]]

object InBoundGetTransactionRequestTypeCharges {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionRequestTypeCharges] = JsonCodecs.derived
}

case class OutBoundGetCustomersByCustomerPhoneNumber(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, phoneNumber: String) extends TopicTrait

object OutBoundGetCustomersByCustomerPhoneNumber {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomersByCustomerPhoneNumber] = JsonCodecs.derived
}

case class InBoundGetCustomersByCustomerPhoneNumber(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CustomerCommons]) extends InBoundTrait[List[CustomerCommons]]

object InBoundGetCustomersByCustomerPhoneNumber {
  given jsonCodec: JsonValueCodec[InBoundGetCustomersByCustomerPhoneNumber] = JsonCodecs.derived
}

case class OutBoundGetTransactionAttributeById(outboundAdapterCallContext: OutboundAdapterCallContext, transactionAttributeId: String) extends TopicTrait

object OutBoundGetTransactionAttributeById {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionAttributeById] = JsonCodecs.derived
}

case class InBoundGetTransactionAttributeById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionAttributeCommons) extends InBoundTrait[TransactionAttributeCommons]

object InBoundGetTransactionAttributeById {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionAttributeById] = JsonCodecs.derived
}

case class OutBoundCreateOrUpdateCustomerAttribute(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, customerId: CustomerId, customerAttributeId: Option[String], name: String, attributeType: CustomerAttributeType.Value, value: String) extends TopicTrait

object OutBoundCreateOrUpdateCustomerAttribute {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateCustomerAttribute] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateCustomerAttribute(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerAttributeCommons) extends InBoundTrait[CustomerAttributeCommons]

object InBoundCreateOrUpdateCustomerAttribute {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateCustomerAttribute] = JsonCodecs.derived
}


case class OutBoundCreateOrUpdateTransactionAttribute(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, transactionId: TransactionId, transactionAttributeId: Option[String], name: String, attributeType: TransactionAttributeType.Value, value: String) extends TopicTrait

object OutBoundCreateOrUpdateTransactionAttribute {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateTransactionAttribute] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateTransactionAttribute(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionAttributeCommons) extends InBoundTrait[TransactionAttributeCommons]

object InBoundCreateOrUpdateTransactionAttribute {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateTransactionAttribute] = JsonCodecs.derived
}

case class OutBoundGetCustomerAttributes(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, customerId: CustomerId) extends TopicTrait

object OutBoundGetCustomerAttributes {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerAttributes] = JsonCodecs.derived
}

case class InBoundGetCustomerAttributes(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CustomerAttributeCommons]) extends InBoundTrait[List[CustomerAttributeCommons]]

object InBoundGetCustomerAttributes {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerAttributes] = JsonCodecs.derived
}

case class OutBoundGetCustomerIdsByAttributeNameValues(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, nameValues: Map[String, List[String]]) extends TopicTrait

object OutBoundGetCustomerIdsByAttributeNameValues {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerIdsByAttributeNameValues] = JsonCodecs.derived
}

case class InBoundGetCustomerIdsByAttributeNameValues(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[String]) extends InBoundTrait[List[String]]

object InBoundGetCustomerIdsByAttributeNameValues {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerIdsByAttributeNameValues] = JsonCodecs.derived
}

case class CustomerAndAttribute(customer: Customer, attributes: List[CustomerAttribute])

object CustomerAndAttribute {
  given jsonCodec: JsonValueCodec[CustomerAndAttribute] = JsonCodecs.derived
}

case class OutBoundGetCustomerAttributesForCustomers(outboundAdapterCallContext: OutboundAdapterCallContext, customers: List[Customer]) extends TopicTrait

object OutBoundGetCustomerAttributesForCustomers {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerAttributesForCustomers] = JsonCodecs.derived
}

case class InBoundGetCustomerAttributesForCustomers(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CustomerAndAttribute]) extends InBoundTrait[List[CustomerAndAttribute]]

object InBoundGetCustomerAttributesForCustomers {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerAttributesForCustomers] = JsonCodecs.derived
}

case class OutBoundGetTransactionIdsByAttributeNameValues(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, nameValues: Map[String, List[String]]) extends TopicTrait

object OutBoundGetTransactionIdsByAttributeNameValues {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionIdsByAttributeNameValues] = JsonCodecs.derived
}

case class InBoundGetTransactionIdsByAttributeNameValues(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[String]) extends InBoundTrait[List[String]]

object InBoundGetTransactionIdsByAttributeNameValues {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionIdsByAttributeNameValues] = JsonCodecs.derived
}

case class OutBoundGetTransactionAttributes(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId, transactionId: TransactionId) extends TopicTrait

object OutBoundGetTransactionAttributes {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionAttributes] = JsonCodecs.derived
}

case class InBoundGetTransactionAttributes(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionAttributeCommons]) extends InBoundTrait[List[TransactionAttributeCommons]]

object InBoundGetTransactionAttributes {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionAttributes] = JsonCodecs.derived
}

case class OutBoundGetBankAttributesByBank(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: BankId) extends TopicTrait

object OutBoundGetBankAttributesByBank {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAttributesByBank] = JsonCodecs.derived
}

case class InBoundGetBankAttributesByBank(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[BankAttributeTraitCommons]) extends InBoundTrait[List[BankAttributeTraitCommons]]

object InBoundGetBankAttributesByBank {
  given jsonCodec: JsonValueCodec[InBoundGetBankAttributesByBank] = JsonCodecs.derived
}

case class OutBoundGetCustomerAttributeById(outboundAdapterCallContext: OutboundAdapterCallContext, customerAttributeId: String) extends TopicTrait

object OutBoundGetCustomerAttributeById {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerAttributeById] = JsonCodecs.derived
}

case class InBoundGetCustomerAttributeById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerAttributeCommons) extends InBoundTrait[CustomerAttributeCommons]

object InBoundGetCustomerAttributeById {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerAttributeById] = JsonCodecs.derived
}

case class OutBoundCreateDirectDebit(outboundAdapterCallContext: OutboundAdapterCallContext, bankId: String, accountId: String, customerId: String, userId: String, counterpartyId: String, dateSigned: Date, dateStarts: Date, dateExpires: Option[Date]) extends TopicTrait

object OutBoundCreateDirectDebit {
  given jsonCodec: JsonValueCodec[OutBoundCreateDirectDebit] = JsonCodecs.derived
}

case class InBoundCreateDirectDebit(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: DirectDebitTraitCommons) extends InBoundTrait[DirectDebitTraitCommons]

object InBoundCreateDirectDebit {
  given jsonCodec: JsonValueCodec[InBoundCreateDirectDebit] = JsonCodecs.derived
}

case class OutBoundDeleteCustomerAttribute(outboundAdapterCallContext: OutboundAdapterCallContext, customerAttributeId: String) extends TopicTrait

object OutBoundDeleteCustomerAttribute {
  given jsonCodec: JsonValueCodec[OutBoundDeleteCustomerAttribute] = JsonCodecs.derived
}

case class InBoundDeleteCustomerAttribute(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteCustomerAttribute {
  given jsonCodec: JsonValueCodec[InBoundDeleteCustomerAttribute] = JsonCodecs.derived
}

case class OutBoundCheckExternalUserCredentials(outboundAdapterCallContext: OutboundAdapterCallContext, username: String, password: String) extends TopicTrait

object OutBoundCheckExternalUserCredentials {
  given jsonCodec: JsonValueCodec[OutBoundCheckExternalUserCredentials] = JsonCodecs.derived
}

case class InBoundCheckExternalUserCredentials(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: InboundExternalUser) extends InBoundTrait[InboundExternalUser]

object InBoundCheckExternalUserCredentials {
  given jsonCodec: JsonValueCodec[InBoundCheckExternalUserCredentials] = JsonCodecs.derived
}

case class OutBoundCheckExternalUserExists(outboundAdapterCallContext: OutboundAdapterCallContext, username: String) extends TopicTrait

object OutBoundCheckExternalUserExists {
  given jsonCodec: JsonValueCodec[OutBoundCheckExternalUserExists] = JsonCodecs.derived
}

case class InBoundCheckExternalUserExists(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: InboundExternalUser) extends InBoundTrait[InboundExternalUser]

object InBoundCheckExternalUserExists {
  given jsonCodec: JsonValueCodec[InBoundCheckExternalUserExists] = JsonCodecs.derived
}

case class OutBoundCreateChallengesC2(
  outboundAdapterCallContext: OutboundAdapterCallContext,
  userIds: List[String],
  challengeType: ChallengeType.Value,
  transactionRequestId: Option[String],
  scaMethod: Option[SCA],
  scaStatus: Option[SCAStatus],
  consentId: Option[String],
  authenticationMethodId: Option[String]) extends TopicTrait

object OutBoundCreateChallengesC2 {
  given jsonCodec: JsonValueCodec[OutBoundCreateChallengesC2] = JsonCodecs.derived
}

case class OutBoundCreateChallengesC3(
  outboundAdapterCallContext: OutboundAdapterCallContext,
  userIds: List[String],
  challengeType: ChallengeType.Value,
  transactionRequestId: Option[String],
  scaMethod: Option[SCA],
  scaStatus: Option[SCAStatus],
  consentId: Option[String],
  basketId: Option[String],
  authenticationMethodId: Option[String]) extends TopicTrait

object OutBoundCreateChallengesC3 {
  given jsonCodec: JsonValueCodec[OutBoundCreateChallengesC3] = JsonCodecs.derived
}

case class InBoundCreateChallengesC2(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ChallengeCommons]) extends InBoundTrait[List[ChallengeCommons]]

object InBoundCreateChallengesC2 {
  given jsonCodec: JsonValueCodec[InBoundCreateChallengesC2] = JsonCodecs.derived
}

case class InBoundCreateChallengesC3(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ChallengeCommons]) extends InBoundTrait[List[ChallengeCommons]]

object InBoundCreateChallengesC3 {
  given jsonCodec: JsonValueCodec[InBoundCreateChallengesC3] = JsonCodecs.derived
}

case class OutBoundValidateChallengeAnswerC2(
  outboundAdapterCallContext: OutboundAdapterCallContext,
  transactionRequestId: Option[String],
  consentId: Option[String],
  challengeId: String,
  hashOfSuppliedAnswer: String
) extends TopicTrait

object OutBoundValidateChallengeAnswerC2 {
  given jsonCodec: JsonValueCodec[OutBoundValidateChallengeAnswerC2] = JsonCodecs.derived
}

case class OutBoundValidateChallengeAnswerC3(
  outboundAdapterCallContext: OutboundAdapterCallContext,
  transactionRequestId: Option[String],
  consentId: Option[String],
  basketId: Option[String],
  challengeId: String,
  hashOfSuppliedAnswer: String
) extends TopicTrait

object OutBoundValidateChallengeAnswerC3 {
  given jsonCodec: JsonValueCodec[OutBoundValidateChallengeAnswerC3] = JsonCodecs.derived
}

case class OutBoundValidateChallengeAnswerC4(
  outboundAdapterCallContext: OutboundAdapterCallContext,
  transactionRequestId: Option[String],
  consentId: Option[String],
  challengeId: String,
  suppliedAnswer: String,
  suppliedAnswerType: SuppliedAnswerType
) extends TopicTrait

object OutBoundValidateChallengeAnswerC4 {
  given jsonCodec: JsonValueCodec[OutBoundValidateChallengeAnswerC4] = JsonCodecs.derived
}

case class OutBoundValidateChallengeAnswerC5(
  outboundAdapterCallContext: OutboundAdapterCallContext,
  transactionRequestId: Option[String],
  consentId: Option[String],
  basketId: Option[String],
  challengeId: String,
  suppliedAnswer: String,
  suppliedAnswerType: SuppliedAnswerType,
) extends TopicTrait

object OutBoundValidateChallengeAnswerC5 {
  given jsonCodec: JsonValueCodec[OutBoundValidateChallengeAnswerC5] = JsonCodecs.derived
}

case class InBoundValidateChallengeAnswerC4(
  inboundAdapterCallContext: InboundAdapterCallContext,
  status: Status,
  data: ChallengeCommons
) extends InBoundTrait[ChallengeCommons]

object InBoundValidateChallengeAnswerC4 {
  given jsonCodec: JsonValueCodec[InBoundValidateChallengeAnswerC4] = JsonCodecs.derived
}

case class InBoundValidateChallengeAnswerC5(
  inboundAdapterCallContext: InboundAdapterCallContext,
  status: Status,
  data: ChallengeCommons
) extends InBoundTrait[ChallengeCommons]

object InBoundValidateChallengeAnswerC5 {
  given jsonCodec: JsonValueCodec[InBoundValidateChallengeAnswerC5] = JsonCodecs.derived
}

case class InBoundValidateChallengeAnswerC2(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: ChallengeCommons) extends InBoundTrait[ChallengeCommons]

object InBoundValidateChallengeAnswerC2 {
  given jsonCodec: JsonValueCodec[InBoundValidateChallengeAnswerC2] = JsonCodecs.derived
}

case class InBoundValidateChallengeAnswerC3(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: ChallengeCommons) extends InBoundTrait[ChallengeCommons]

object InBoundValidateChallengeAnswerC3 {
  given jsonCodec: JsonValueCodec[InBoundValidateChallengeAnswerC3] = JsonCodecs.derived
}

case class OutBoundValidateAndCheckIbanNumber(
  outboundAdapterCallContext: OutboundAdapterCallContext,
  iban: String
) extends TopicTrait

object OutBoundValidateAndCheckIbanNumber {
  given jsonCodec: JsonValueCodec[OutBoundValidateAndCheckIbanNumber] = JsonCodecs.derived
}

case class InBoundValidateAndCheckIbanNumber(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: IbanChecker) extends InBoundTrait[IbanChecker]

object InBoundValidateAndCheckIbanNumber {
  given jsonCodec: JsonValueCodec[InBoundValidateAndCheckIbanNumber] = JsonCodecs.derived
}


case class OutBoundGetChallenge(outboundAdapterCallContext: OutboundAdapterCallContext, challengeId: String) extends TopicTrait

object OutBoundGetChallenge {
  given jsonCodec: JsonValueCodec[OutBoundGetChallenge] = JsonCodecs.derived
}

case class InBoundGetChallenge(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: ChallengeCommons) extends InBoundTrait[ChallengeCommons]

object InBoundGetChallenge {
  given jsonCodec: JsonValueCodec[InBoundGetChallenge] = JsonCodecs.derived
}

case class OutBoundGetChallengesByTransactionRequestId(outboundAdapterCallContext: OutboundAdapterCallContext, transactionRequestId: String) extends TopicTrait

object OutBoundGetChallengesByTransactionRequestId {
  given jsonCodec: JsonValueCodec[OutBoundGetChallengesByTransactionRequestId] = JsonCodecs.derived
}

case class InBoundGetChallengesByTransactionRequestId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ChallengeCommons]) extends InBoundTrait[List[ChallengeCommons]]

object InBoundGetChallengesByTransactionRequestId {
  given jsonCodec: JsonValueCodec[InBoundGetChallengesByTransactionRequestId] = JsonCodecs.derived
}

case class OutBoundGetChallengesByConsentId(outboundAdapterCallContext: OutboundAdapterCallContext, consentId: String) extends TopicTrait

object OutBoundGetChallengesByConsentId {
  given jsonCodec: JsonValueCodec[OutBoundGetChallengesByConsentId] = JsonCodecs.derived
}

case class InBoundGetChallengesByConsentId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ChallengeCommons]) extends InBoundTrait[List[ChallengeCommons]]

object InBoundGetChallengesByConsentId {
  given jsonCodec: JsonValueCodec[InBoundGetChallengesByConsentId] = JsonCodecs.derived
}

case class OutBoundGetChallengesByBasketId(outboundAdapterCallContext: OutboundAdapterCallContext, basketId: String) extends TopicTrait

object OutBoundGetChallengesByBasketId {
  given jsonCodec: JsonValueCodec[OutBoundGetChallengesByBasketId] = JsonCodecs.derived
}

case class InBoundGetChallengesByBasketId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ChallengeCommons]) extends InBoundTrait[List[ChallengeCommons]]

object InBoundGetChallengesByBasketId {
  given jsonCodec: JsonValueCodec[InBoundGetChallengesByBasketId] = JsonCodecs.derived
}

case class OutBoundGetCounterpartyByIbanAndBankAccountId(outboundAdapterCallContext: OutboundAdapterCallContext, iban: String, bankId: BankId, accountId: AccountId) extends TopicTrait

object OutBoundGetCounterpartyByIbanAndBankAccountId {
  given jsonCodec: JsonValueCodec[OutBoundGetCounterpartyByIbanAndBankAccountId] = JsonCodecs.derived
}

case class InBoundGetCounterpartyByIbanAndBankAccountId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CounterpartyTraitCommons) extends InBoundTrait[CounterpartyTraitCommons]

object InBoundGetCounterpartyByIbanAndBankAccountId {
  given jsonCodec: JsonValueCodec[InBoundGetCounterpartyByIbanAndBankAccountId] = JsonCodecs.derived
}
  
case class OutBoundGetPaymentLimit(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  accountId: String,
  viewId: String,
  transactionRequestType: String,
  currency: String,
  userId: String,
  username: String) extends TopicTrait

object OutBoundGetPaymentLimit {
  given jsonCodec: JsonValueCodec[OutBoundGetPaymentLimit] = JsonCodecs.derived
}

case class InBoundGetPaymentLimit(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AmountOfMoney) extends InBoundTrait[AmountOfMoney]

object InBoundGetPaymentLimit {
  given jsonCodec: JsonValueCodec[InBoundGetPaymentLimit] = JsonCodecs.derived
}


case class OutBoundAllChallengesSuccessfullyAnswered(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  transReqId: TransactionRequestId) extends TopicTrait

object OutBoundAllChallengesSuccessfullyAnswered {
  given jsonCodec: JsonValueCodec[OutBoundAllChallengesSuccessfullyAnswered] = JsonCodecs.derived
}

case class InBoundAllChallengesSuccessfullyAnswered(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundAllChallengesSuccessfullyAnswered {
  given jsonCodec: JsonValueCodec[InBoundAllChallengesSuccessfullyAnswered] = JsonCodecs.derived
}

case class OutBoundGetAccountRoutingsByScheme(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: Option[BankId],
  scheme: String) extends TopicTrait

object OutBoundGetAccountRoutingsByScheme {
  given jsonCodec: JsonValueCodec[OutBoundGetAccountRoutingsByScheme] = JsonCodecs.derived
}

case class InBoundGetBankSettlementAccounts(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[BankAccountCommons]) extends InBoundTrait[List[BankAccountCommons]]

object InBoundGetBankSettlementAccounts {
  given jsonCodec: JsonValueCodec[InBoundGetBankSettlementAccounts] = JsonCodecs.derived
}


case class OutBoundGetAccountsHeld(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  user: User) extends TopicTrait

object OutBoundGetAccountsHeld {
  given jsonCodec: JsonValueCodec[OutBoundGetAccountsHeld] = JsonCodecs.derived
}

case class InBoundGetAccountsHeld(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[BankIdAccountId]) extends InBoundTrait[List[BankIdAccountId]]

object InBoundGetAccountsHeld {
  given jsonCodec: JsonValueCodec[InBoundGetAccountsHeld] = JsonCodecs.derived
}


case class OutBoundGetAccountsHeldByUser(outboundAdapterCallContext: OutboundAdapterCallContext,
  user: User) extends TopicTrait

object OutBoundGetAccountsHeldByUser {
  given jsonCodec: JsonValueCodec[OutBoundGetAccountsHeldByUser] = JsonCodecs.derived
}

case class InBoundGetAccountsHeldByUser(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[BankIdAccountId]) extends InBoundTrait[List[BankIdAccountId]]

object InBoundGetAccountsHeldByUser {
  given jsonCodec: JsonValueCodec[InBoundGetAccountsHeldByUser] = JsonCodecs.derived
}

case class OutBoundGetBankAccountFromCounterparty(outboundAdapterCallContext: OutboundAdapterCallContext,
  counterparty: CounterpartyTrait,
  isOutgoingAccount: Boolean) extends TopicTrait

object OutBoundGetBankAccountFromCounterparty {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountFromCounterparty] = JsonCodecs.derived
}

case class InBoundGetBankAccountFromCounterparty(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundGetBankAccountFromCounterparty {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountFromCounterparty] = JsonCodecs.derived
}


case class OutBoundGetBankAccountByNumber(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: Option[BankId],
  accountNumber: String) extends TopicTrait

object OutBoundGetBankAccountByNumber {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountByNumber] = JsonCodecs.derived
}

case class InBoundGetBankAccountByNumber(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundGetBankAccountByNumber {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountByNumber] = JsonCodecs.derived
}


case class OutBoundGetBankAccountByRoutings(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankAccountRoutings: BankAccountRoutings) extends TopicTrait

object OutBoundGetBankAccountByRoutings {
  given jsonCodec: JsonValueCodec[OutBoundGetBankAccountByRoutings] = JsonCodecs.derived
}

case class InBoundGetBankAccountByRoutings(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BankAccountCommons) extends InBoundTrait[BankAccountCommons]

object InBoundGetBankAccountByRoutings {
  given jsonCodec: JsonValueCodec[InBoundGetBankAccountByRoutings] = JsonCodecs.derived
}


case class OutBoundDeleteCounterpartyByCounterpartyId(outboundAdapterCallContext: OutboundAdapterCallContext,
  counterpartyId: CounterpartyId) extends TopicTrait

object OutBoundDeleteCounterpartyByCounterpartyId {
  given jsonCodec: JsonValueCodec[OutBoundDeleteCounterpartyByCounterpartyId] = JsonCodecs.derived
}

case class InBoundDeleteCounterpartyByCounterpartyId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteCounterpartyByCounterpartyId {
  given jsonCodec: JsonValueCodec[InBoundDeleteCounterpartyByCounterpartyId] = JsonCodecs.derived
}


case class OutBoundGetOrCreateCounterparty(outboundAdapterCallContext: OutboundAdapterCallContext,
  name: String,
  description: String,
  currency: String,
  createdByUserId: String,
  thisBankId: String,
  thisAccountId: String,
  thisViewId: String,
  other_bank_routing_scheme: String,
  other_bank_routing_address: String,
  other_branch_routing_scheme: String,
  other_branch_routing_address: String,
  other_account_routing_scheme: String,
  other_account_routing_address: String,
  other_account_secondary_routing_scheme: String,
  other_account_secondary_routing_address: String) extends TopicTrait

object OutBoundGetOrCreateCounterparty {
  given jsonCodec: JsonValueCodec[OutBoundGetOrCreateCounterparty] = JsonCodecs.derived
}

case class InBoundGetOrCreateCounterparty(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CounterpartyTraitCommons) extends InBoundTrait[CounterpartyTraitCommons]

object InBoundGetOrCreateCounterparty {
  given jsonCodec: JsonValueCodec[InBoundGetOrCreateCounterparty] = JsonCodecs.derived
}


case class OutBoundGetCounterpartyByRoutings(outboundAdapterCallContext: OutboundAdapterCallContext,
  otherBankRoutingScheme: String,
  otherBankRoutingAddress: String,
  otherBranchRoutingScheme: String,
  otherBranchRoutingAddress: String,
  otherAccountRoutingScheme: String,
  otherAccountRoutingAddress: String,
  otherAccountSecondaryRoutingScheme: String,
  otherAccountSecondaryRoutingAddress: String) extends TopicTrait

object OutBoundGetCounterpartyByRoutings {
  given jsonCodec: JsonValueCodec[OutBoundGetCounterpartyByRoutings] = JsonCodecs.derived
}

case class InBoundGetCounterpartyByRoutings(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CounterpartyTraitCommons) extends InBoundTrait[CounterpartyTraitCommons]

object InBoundGetCounterpartyByRoutings {
  given jsonCodec: JsonValueCodec[InBoundGetCounterpartyByRoutings] = JsonCodecs.derived
}


case class OutBoundGetSumOfTransactionsFromAccountToCounterparty(outboundAdapterCallContext: OutboundAdapterCallContext,
  fromBankId: BankId,
  fromAccountId: AccountId,
  counterpartyId: CounterpartyId,
  fromDate: Date,
  toDate: Date) extends TopicTrait

object OutBoundGetSumOfTransactionsFromAccountToCounterparty {
  given jsonCodec: JsonValueCodec[OutBoundGetSumOfTransactionsFromAccountToCounterparty] = JsonCodecs.derived
}

case class InBoundGetSumOfTransactionsFromAccountToCounterparty(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AmountOfMoney) extends InBoundTrait[AmountOfMoney]

object InBoundGetSumOfTransactionsFromAccountToCounterparty {
  given jsonCodec: JsonValueCodec[InBoundGetSumOfTransactionsFromAccountToCounterparty] = JsonCodecs.derived
}

case class OutBoundGetPhysicalCardByCardNumber(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankCardNumber: String) extends TopicTrait

object OutBoundGetPhysicalCardByCardNumber {
  given jsonCodec: JsonValueCodec[OutBoundGetPhysicalCardByCardNumber] = JsonCodecs.derived
}

case class InBoundGetPhysicalCardByCardNumber(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: PhysicalCardTraitCommons) extends InBoundTrait[PhysicalCardTraitCommons]

object InBoundGetPhysicalCardByCardNumber {
  given jsonCodec: JsonValueCodec[InBoundGetPhysicalCardByCardNumber] = JsonCodecs.derived
}


case class OutBoundSaveDoubleEntryBookTransaction(outboundAdapterCallContext: OutboundAdapterCallContext,
  doubleEntryTransaction: DoubleEntryTransaction) extends TopicTrait

object OutBoundSaveDoubleEntryBookTransaction {
  given jsonCodec: JsonValueCodec[OutBoundSaveDoubleEntryBookTransaction] = JsonCodecs.derived
}

case class InBoundSaveDoubleEntryBookTransaction(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: DoubleEntryTransaction) extends InBoundTrait[DoubleEntryTransaction]

object InBoundSaveDoubleEntryBookTransaction {
  given jsonCodec: JsonValueCodec[InBoundSaveDoubleEntryBookTransaction] = JsonCodecs.derived
}


case class OutBoundGetDoubleEntryBookTransaction(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  transactionId: TransactionId) extends TopicTrait

object OutBoundGetDoubleEntryBookTransaction {
  given jsonCodec: JsonValueCodec[OutBoundGetDoubleEntryBookTransaction] = JsonCodecs.derived
}

case class InBoundGetDoubleEntryBookTransaction(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: DoubleEntryTransaction) extends InBoundTrait[DoubleEntryTransaction]

object InBoundGetDoubleEntryBookTransaction {
  given jsonCodec: JsonValueCodec[InBoundGetDoubleEntryBookTransaction] = JsonCodecs.derived
}


case class OutBoundGetBalancingTransaction(outboundAdapterCallContext: OutboundAdapterCallContext,
  transactionId: TransactionId) extends TopicTrait

object OutBoundGetBalancingTransaction {
  given jsonCodec: JsonValueCodec[OutBoundGetBalancingTransaction] = JsonCodecs.derived
}

case class InBoundGetBalancingTransaction(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: DoubleEntryTransaction) extends InBoundTrait[DoubleEntryTransaction]

object InBoundGetBalancingTransaction {
  given jsonCodec: JsonValueCodec[InBoundGetBalancingTransaction] = JsonCodecs.derived
}


case class OutBoundGetProductTree(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  productCode: ProductCode) extends TopicTrait

object OutBoundGetProductTree {
  given jsonCodec: JsonValueCodec[OutBoundGetProductTree] = JsonCodecs.derived
}

case class InBoundGetProductTree(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ProductCommons]) extends InBoundTrait[List[ProductCommons]]

object InBoundGetProductTree {
  given jsonCodec: JsonValueCodec[InBoundGetProductTree] = JsonCodecs.derived
}


case class OutBoundCreateOrUpdateBranch(outboundAdapterCallContext: OutboundAdapterCallContext,
  branch: BranchT) extends TopicTrait

object OutBoundCreateOrUpdateBranch {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateBranch] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateBranch(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: BranchTCommons) extends InBoundTrait[BranchTCommons]

object InBoundCreateOrUpdateBranch {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateBranch] = JsonCodecs.derived
}


case class OutBoundCreateOrUpdateAtm(outboundAdapterCallContext: OutboundAdapterCallContext,
  atm: AtmT) extends TopicTrait

object OutBoundCreateOrUpdateAtm {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateAtm] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateAtm(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AtmTCommons) extends InBoundTrait[AtmTCommons]

object InBoundCreateOrUpdateAtm {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateAtm] = JsonCodecs.derived
}


case class OutBoundDeleteAtm(outboundAdapterCallContext: OutboundAdapterCallContext,
  atm: AtmT) extends TopicTrait

object OutBoundDeleteAtm {
  given jsonCodec: JsonValueCodec[OutBoundDeleteAtm] = JsonCodecs.derived
}

case class InBoundDeleteAtm(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteAtm {
  given jsonCodec: JsonValueCodec[InBoundDeleteAtm] = JsonCodecs.derived
}


case class OutBoundCreateSystemLevelEndpointTag(outboundAdapterCallContext: OutboundAdapterCallContext,
  operationId: String,
  tagName: String) extends TopicTrait

object OutBoundCreateSystemLevelEndpointTag {
  given jsonCodec: JsonValueCodec[OutBoundCreateSystemLevelEndpointTag] = JsonCodecs.derived
}

case class InBoundCreateSystemLevelEndpointTag(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: EndpointTagTCommons) extends InBoundTrait[EndpointTagTCommons]

object InBoundCreateSystemLevelEndpointTag {
  given jsonCodec: JsonValueCodec[InBoundCreateSystemLevelEndpointTag] = JsonCodecs.derived
}


case class OutBoundUpdateSystemLevelEndpointTag(outboundAdapterCallContext: OutboundAdapterCallContext,
  endpointTagId: String,
  operationId: String,
  tagName: String) extends TopicTrait

object OutBoundUpdateSystemLevelEndpointTag {
  given jsonCodec: JsonValueCodec[OutBoundUpdateSystemLevelEndpointTag] = JsonCodecs.derived
}

case class InBoundUpdateSystemLevelEndpointTag(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: EndpointTagTCommons) extends InBoundTrait[EndpointTagTCommons]

object InBoundUpdateSystemLevelEndpointTag {
  given jsonCodec: JsonValueCodec[InBoundUpdateSystemLevelEndpointTag] = JsonCodecs.derived
}


case class OutBoundCreateBankLevelEndpointTag(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  operationId: String,
  tagName: String) extends TopicTrait

object OutBoundCreateBankLevelEndpointTag {
  given jsonCodec: JsonValueCodec[OutBoundCreateBankLevelEndpointTag] = JsonCodecs.derived
}

case class InBoundCreateBankLevelEndpointTag(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: EndpointTagTCommons) extends InBoundTrait[EndpointTagTCommons]

object InBoundCreateBankLevelEndpointTag {
  given jsonCodec: JsonValueCodec[InBoundCreateBankLevelEndpointTag] = JsonCodecs.derived
}


case class OutBoundUpdateBankLevelEndpointTag(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  endpointTagId: String,
  operationId: String,
  tagName: String) extends TopicTrait

object OutBoundUpdateBankLevelEndpointTag {
  given jsonCodec: JsonValueCodec[OutBoundUpdateBankLevelEndpointTag] = JsonCodecs.derived
}

case class InBoundUpdateBankLevelEndpointTag(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: EndpointTagTCommons) extends InBoundTrait[EndpointTagTCommons]

object InBoundUpdateBankLevelEndpointTag {
  given jsonCodec: JsonValueCodec[InBoundUpdateBankLevelEndpointTag] = JsonCodecs.derived
}


case class OutBoundGetSystemLevelEndpointTag(outboundAdapterCallContext: OutboundAdapterCallContext,
  operationId: String,
  tagName: String) extends TopicTrait

object OutBoundGetSystemLevelEndpointTag {
  given jsonCodec: JsonValueCodec[OutBoundGetSystemLevelEndpointTag] = JsonCodecs.derived
}

case class InBoundGetSystemLevelEndpointTag(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: EndpointTagTCommons) extends InBoundTrait[EndpointTagTCommons]

object InBoundGetSystemLevelEndpointTag {
  given jsonCodec: JsonValueCodec[InBoundGetSystemLevelEndpointTag] = JsonCodecs.derived
}


case class OutBoundGetBankLevelEndpointTag(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  operationId: String,
  tagName: String) extends TopicTrait

object OutBoundGetBankLevelEndpointTag {
  given jsonCodec: JsonValueCodec[OutBoundGetBankLevelEndpointTag] = JsonCodecs.derived
}

case class InBoundGetBankLevelEndpointTag(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: EndpointTagTCommons) extends InBoundTrait[EndpointTagTCommons]

object InBoundGetBankLevelEndpointTag {
  given jsonCodec: JsonValueCodec[InBoundGetBankLevelEndpointTag] = JsonCodecs.derived
}


case class OutBoundGetEndpointTagById(outboundAdapterCallContext: OutboundAdapterCallContext,
  endpointTagId: String) extends TopicTrait

object OutBoundGetEndpointTagById {
  given jsonCodec: JsonValueCodec[OutBoundGetEndpointTagById] = JsonCodecs.derived
}

case class InBoundGetEndpointTagById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: EndpointTagTCommons) extends InBoundTrait[EndpointTagTCommons]

object InBoundGetEndpointTagById {
  given jsonCodec: JsonValueCodec[InBoundGetEndpointTagById] = JsonCodecs.derived
}


case class OutBoundDeleteEndpointTag(outboundAdapterCallContext: OutboundAdapterCallContext,
  endpointTagId: String) extends TopicTrait

object OutBoundDeleteEndpointTag {
  given jsonCodec: JsonValueCodec[OutBoundDeleteEndpointTag] = JsonCodecs.derived
}

case class InBoundDeleteEndpointTag(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteEndpointTag {
  given jsonCodec: JsonValueCodec[InBoundDeleteEndpointTag] = JsonCodecs.derived
}


case class OutBoundGetSystemLevelEndpointTags(outboundAdapterCallContext: OutboundAdapterCallContext,
  operationId: String) extends TopicTrait

object OutBoundGetSystemLevelEndpointTags {
  given jsonCodec: JsonValueCodec[OutBoundGetSystemLevelEndpointTags] = JsonCodecs.derived
}

case class InBoundGetSystemLevelEndpointTags(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[EndpointTagTCommons]) extends InBoundTrait[List[EndpointTagTCommons]]

object InBoundGetSystemLevelEndpointTags {
  given jsonCodec: JsonValueCodec[InBoundGetSystemLevelEndpointTags] = JsonCodecs.derived
}


case class OutBoundGetBankLevelEndpointTags(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  operationId: String) extends TopicTrait

object OutBoundGetBankLevelEndpointTags {
  given jsonCodec: JsonValueCodec[OutBoundGetBankLevelEndpointTags] = JsonCodecs.derived
}

case class InBoundGetBankLevelEndpointTags(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[EndpointTagTCommons]) extends InBoundTrait[List[EndpointTagTCommons]]

object InBoundGetBankLevelEndpointTags {
  given jsonCodec: JsonValueCodec[InBoundGetBankLevelEndpointTags] = JsonCodecs.derived
}


case class OutBoundCreateOrUpdateProductFee(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  productCode: ProductCode,
  productFeeId: Option[String],
  name: String,
  isActive: Boolean,
  moreInfo: String,
  currency: String,
  amount: BigDecimal,
  frequency: String,
  `type`: String) extends TopicTrait

object OutBoundCreateOrUpdateProductFee {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateProductFee] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateProductFee(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: ProductFeeTraitCommons) extends InBoundTrait[ProductFeeTraitCommons]

object InBoundCreateOrUpdateProductFee {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateProductFee] = JsonCodecs.derived
}


case class OutBoundGetProductFeesFromProvider(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  productCode: ProductCode) extends TopicTrait

object OutBoundGetProductFeesFromProvider {
  given jsonCodec: JsonValueCodec[OutBoundGetProductFeesFromProvider] = JsonCodecs.derived
}

case class InBoundGetProductFeesFromProvider(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[ProductFeeTraitCommons]) extends InBoundTrait[List[ProductFeeTraitCommons]]

object InBoundGetProductFeesFromProvider {
  given jsonCodec: JsonValueCodec[InBoundGetProductFeesFromProvider] = JsonCodecs.derived
}


case class OutBoundGetProductFeeById(outboundAdapterCallContext: OutboundAdapterCallContext,
  productFeeId: String) extends TopicTrait

object OutBoundGetProductFeeById {
  given jsonCodec: JsonValueCodec[OutBoundGetProductFeeById] = JsonCodecs.derived
}

case class InBoundGetProductFeeById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: ProductFeeTraitCommons) extends InBoundTrait[ProductFeeTraitCommons]

object InBoundGetProductFeeById {
  given jsonCodec: JsonValueCodec[InBoundGetProductFeeById] = JsonCodecs.derived
}


case class OutBoundDeleteProductFee(outboundAdapterCallContext: OutboundAdapterCallContext,
  productFeeId: String) extends TopicTrait

object OutBoundDeleteProductFee {
  given jsonCodec: JsonValueCodec[OutBoundDeleteProductFee] = JsonCodecs.derived
}

case class InBoundDeleteProductFee(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteProductFee {
  given jsonCodec: JsonValueCodec[InBoundDeleteProductFee] = JsonCodecs.derived
}


case class OutBoundUpdateAtmSupportedLanguages(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  atmId: AtmId,
  supportedLanguages: List[String]) extends TopicTrait

object OutBoundUpdateAtmSupportedLanguages {
  given jsonCodec: JsonValueCodec[OutBoundUpdateAtmSupportedLanguages] = JsonCodecs.derived
}

case class InBoundUpdateAtmSupportedLanguages(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AtmTCommons) extends InBoundTrait[AtmTCommons]

object InBoundUpdateAtmSupportedLanguages {
  given jsonCodec: JsonValueCodec[InBoundUpdateAtmSupportedLanguages] = JsonCodecs.derived
}


case class OutBoundUpdateAtmSupportedCurrencies(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  atmId: AtmId,
  supportedCurrencies: List[String]) extends TopicTrait

object OutBoundUpdateAtmSupportedCurrencies {
  given jsonCodec: JsonValueCodec[OutBoundUpdateAtmSupportedCurrencies] = JsonCodecs.derived
}

case class InBoundUpdateAtmSupportedCurrencies(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AtmTCommons) extends InBoundTrait[AtmTCommons]

object InBoundUpdateAtmSupportedCurrencies {
  given jsonCodec: JsonValueCodec[InBoundUpdateAtmSupportedCurrencies] = JsonCodecs.derived
}


case class OutBoundUpdateAtmAccessibilityFeatures(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  atmId: AtmId,
  accessibilityFeatures: List[String]) extends TopicTrait

object OutBoundUpdateAtmAccessibilityFeatures {
  given jsonCodec: JsonValueCodec[OutBoundUpdateAtmAccessibilityFeatures] = JsonCodecs.derived
}

case class InBoundUpdateAtmAccessibilityFeatures(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AtmTCommons) extends InBoundTrait[AtmTCommons]

object InBoundUpdateAtmAccessibilityFeatures {
  given jsonCodec: JsonValueCodec[InBoundUpdateAtmAccessibilityFeatures] = JsonCodecs.derived
}


case class OutBoundUpdateAtmServices(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  atmId: AtmId,
  supportedCurrencies: List[String]) extends TopicTrait

object OutBoundUpdateAtmServices {
  given jsonCodec: JsonValueCodec[OutBoundUpdateAtmServices] = JsonCodecs.derived
}

case class InBoundUpdateAtmServices(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AtmTCommons) extends InBoundTrait[AtmTCommons]

object InBoundUpdateAtmServices {
  given jsonCodec: JsonValueCodec[InBoundUpdateAtmServices] = JsonCodecs.derived
}


case class OutBoundUpdateAtmNotes(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  atmId: AtmId,
  notes: List[String]) extends TopicTrait

object OutBoundUpdateAtmNotes {
  given jsonCodec: JsonValueCodec[OutBoundUpdateAtmNotes] = JsonCodecs.derived
}

case class InBoundUpdateAtmNotes(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AtmTCommons) extends InBoundTrait[AtmTCommons]

object InBoundUpdateAtmNotes {
  given jsonCodec: JsonValueCodec[InBoundUpdateAtmNotes] = JsonCodecs.derived
}


case class OutBoundUpdateAtmLocationCategories(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  atmId: AtmId,
  locationCategories: List[String]) extends TopicTrait

object OutBoundUpdateAtmLocationCategories {
  given jsonCodec: JsonValueCodec[OutBoundUpdateAtmLocationCategories] = JsonCodecs.derived
}

case class InBoundUpdateAtmLocationCategories(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AtmTCommons) extends InBoundTrait[AtmTCommons]

object InBoundUpdateAtmLocationCategories {
  given jsonCodec: JsonValueCodec[InBoundUpdateAtmLocationCategories] = JsonCodecs.derived
}



case class OutBoundCheckCounterpartyExists(outboundAdapterCallContext: OutboundAdapterCallContext,
  name: String,
  thisBankId: String,
  thisAccountId: String,
  thisViewId: String) extends TopicTrait

object OutBoundCheckCounterpartyExists {
  given jsonCodec: JsonValueCodec[OutBoundCheckCounterpartyExists] = JsonCodecs.derived
}

case class InBoundCheckCounterpartyExists(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CounterpartyTraitCommons) extends InBoundTrait[CounterpartyTraitCommons]

object InBoundCheckCounterpartyExists {
  given jsonCodec: JsonValueCodec[InBoundCheckCounterpartyExists] = JsonCodecs.derived
}


case class OutBoundCheckAgentNumberAvailable(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  agentNumber: String) extends TopicTrait

object OutBoundCheckAgentNumberAvailable {
  given jsonCodec: JsonValueCodec[OutBoundCheckAgentNumberAvailable] = JsonCodecs.derived
}

case class InBoundCheckAgentNumberAvailable(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundCheckAgentNumberAvailable {
  given jsonCodec: JsonValueCodec[InBoundCheckAgentNumberAvailable] = JsonCodecs.derived
}


case class OutBoundCreateCustomerC2(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  legalName: String,
  customerNumber: String,
  mobileNumber: String,
  email: String,
  faceImage: CustomerFaceImageTrait,
  dateOfBirth: Date,
  relationshipStatus: String,
  dependents: Int,
  dobOfDependents: List[Date],
  highestEducationAttained: String,
  employmentStatus: String,
  kycStatus: Boolean,
  lastOkDate: Date,
  creditRating: Option[CreditRatingTrait],
  creditLimit: Option[AmountOfMoneyTrait],
  title: String,
  branchId: String,
  nameSuffix: String,
  customerType: String,
  parentCustomerId: String) extends TopicTrait

object OutBoundCreateCustomerC2 {
  given jsonCodec: JsonValueCodec[OutBoundCreateCustomerC2] = JsonCodecs.derived
}

case class InBoundCreateCustomerC2(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerCommons) extends InBoundTrait[CustomerCommons]

object InBoundCreateCustomerC2 {
  given jsonCodec: JsonValueCodec[InBoundCreateCustomerC2] = JsonCodecs.derived
}


case class OutBoundGetAgentByAgentId(outboundAdapterCallContext: OutboundAdapterCallContext,
  agentId: String) extends TopicTrait

object OutBoundGetAgentByAgentId {
  given jsonCodec: JsonValueCodec[OutBoundGetAgentByAgentId] = JsonCodecs.derived
}

case class InBoundGetAgentByAgentId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AgentCommons) extends InBoundTrait[AgentCommons]

object InBoundGetAgentByAgentId {
  given jsonCodec: JsonValueCodec[InBoundGetAgentByAgentId] = JsonCodecs.derived
}


case class OutBoundGetAgentByAgentNumber(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  agentNumber: String) extends TopicTrait

object OutBoundGetAgentByAgentNumber {
  given jsonCodec: JsonValueCodec[OutBoundGetAgentByAgentNumber] = JsonCodecs.derived
}

case class InBoundGetAgentByAgentNumber(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AgentCommons) extends InBoundTrait[AgentCommons]

object InBoundGetAgentByAgentNumber {
  given jsonCodec: JsonValueCodec[InBoundGetAgentByAgentNumber] = JsonCodecs.derived
}


case class OutBoundUpdateAgentStatus(outboundAdapterCallContext: OutboundAdapterCallContext,
  agentId: String,
  isPendingAgent: Boolean,
  isConfirmedAgent: Boolean) extends TopicTrait

object OutBoundUpdateAgentStatus {
  given jsonCodec: JsonValueCodec[OutBoundUpdateAgentStatus] = JsonCodecs.derived
}

case class InBoundUpdateAgentStatus(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AgentCommons) extends InBoundTrait[AgentCommons]

object InBoundUpdateAgentStatus {
  given jsonCodec: JsonValueCodec[InBoundUpdateAgentStatus] = JsonCodecs.derived
}


case class OutBoundCreateAgent(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  legalName: String,
  mobileNumber: String,
  agentNumber: String) extends TopicTrait

object OutBoundCreateAgent {
  given jsonCodec: JsonValueCodec[OutBoundCreateAgent] = JsonCodecs.derived
}

case class InBoundCreateAgent(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AgentCommons) extends InBoundTrait[AgentCommons]

object InBoundCreateAgent {
  given jsonCodec: JsonValueCodec[InBoundCreateAgent] = JsonCodecs.derived
}

case class OutBoundGetCustomersByCustomerLegalName(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  legalName: String) extends TopicTrait

object OutBoundGetCustomersByCustomerLegalName {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomersByCustomerLegalName] = JsonCodecs.derived
}

case class InBoundGetCustomersByCustomerLegalName(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CustomerCommons]) extends InBoundTrait[List[CustomerCommons]]

object InBoundGetCustomersByCustomerLegalName {
  given jsonCodec: JsonValueCodec[InBoundGetCustomersByCustomerLegalName] = JsonCodecs.derived
}

case class OutBoundDeleteBankAttribute(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankAttributeId: String) extends TopicTrait

object OutBoundDeleteBankAttribute {
  given jsonCodec: JsonValueCodec[OutBoundDeleteBankAttribute] = JsonCodecs.derived
}

case class InBoundDeleteBankAttribute(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteBankAttribute {
  given jsonCodec: JsonValueCodec[InBoundDeleteBankAttribute] = JsonCodecs.derived
}


case class OutBoundDeleteAtmAttribute(outboundAdapterCallContext: OutboundAdapterCallContext,
  atmAttributeId: String) extends TopicTrait

object OutBoundDeleteAtmAttribute {
  given jsonCodec: JsonValueCodec[OutBoundDeleteAtmAttribute] = JsonCodecs.derived
}

case class InBoundDeleteAtmAttribute(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteAtmAttribute {
  given jsonCodec: JsonValueCodec[InBoundDeleteAtmAttribute] = JsonCodecs.derived
}

// the bank is sent too, so only that bank's ATM attributes are deleted
case class OutBoundDeleteAtmAttributesByAtmId(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  atmId: AtmId) extends TopicTrait

object OutBoundDeleteAtmAttributesByAtmId {
  given jsonCodec: JsonValueCodec[OutBoundDeleteAtmAttributesByAtmId] = JsonCodecs.derived
}

case class InBoundDeleteAtmAttributesByAtmId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteAtmAttributesByAtmId {
  given jsonCodec: JsonValueCodec[InBoundDeleteAtmAttributesByAtmId] = JsonCodecs.derived
}


case class OutBoundCreateOrUpdateAttributeDefinition(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  name: String,
  category: AttributeCategory.Value,
  `type`: AttributeType.Value,
  description: String,
  alias: String,
  canBeSeenOnViews: List[String],
  isActive: Boolean
  ) extends TopicTrait

object OutBoundCreateOrUpdateAttributeDefinition {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateAttributeDefinition] = JsonCodecs.derived
}


case class InBoundDeleteUserAttribute(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteUserAttribute {
  given jsonCodec: JsonValueCodec[InBoundDeleteUserAttribute] = JsonCodecs.derived
}


case class OutBoundGetAccountAttributesByAccountCanBeSeenOnView(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  accountId: AccountId,
  viewId: ViewId) extends TopicTrait

object OutBoundGetAccountAttributesByAccountCanBeSeenOnView {
  given jsonCodec: JsonValueCodec[OutBoundGetAccountAttributesByAccountCanBeSeenOnView] = JsonCodecs.derived
}

case class InBoundGetAccountAttributesByAccountCanBeSeenOnView(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[AccountAttributeCommons]) extends InBoundTrait[List[AccountAttributeCommons]]

object InBoundGetAccountAttributesByAccountCanBeSeenOnView {
  given jsonCodec: JsonValueCodec[InBoundGetAccountAttributesByAccountCanBeSeenOnView] = JsonCodecs.derived
}


case class OutBoundGetAccountAttributesByAccountsCanBeSeenOnView(outboundAdapterCallContext: OutboundAdapterCallContext,
  accounts: List[BankIdAccountId],
  viewId: ViewId) extends TopicTrait

object OutBoundGetAccountAttributesByAccountsCanBeSeenOnView {
  given jsonCodec: JsonValueCodec[OutBoundGetAccountAttributesByAccountsCanBeSeenOnView] = JsonCodecs.derived
}

case class InBoundGetAccountAttributesByAccountsCanBeSeenOnView(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[AccountAttributeCommons]) extends InBoundTrait[List[AccountAttributeCommons]]

object InBoundGetAccountAttributesByAccountsCanBeSeenOnView {
  given jsonCodec: JsonValueCodec[InBoundGetAccountAttributesByAccountsCanBeSeenOnView] = JsonCodecs.derived
}


case class OutBoundGetTransactionAttributesByTransactionsCanBeSeenOnView(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  transactionIds: List[TransactionId],
  viewId: ViewId) extends TopicTrait

object OutBoundGetTransactionAttributesByTransactionsCanBeSeenOnView {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionAttributesByTransactionsCanBeSeenOnView] = JsonCodecs.derived
}

case class InBoundGetTransactionAttributesByTransactionsCanBeSeenOnView(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionAttributeCommons]) extends InBoundTrait[List[TransactionAttributeCommons]]

object InBoundGetTransactionAttributesByTransactionsCanBeSeenOnView {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionAttributesByTransactionsCanBeSeenOnView] = JsonCodecs.derived
}


case class OutBoundGetTransactionAttributesCanBeSeenOnView(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  transactionId: TransactionId,
  viewId: ViewId) extends TopicTrait

object OutBoundGetTransactionAttributesCanBeSeenOnView {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionAttributesCanBeSeenOnView] = JsonCodecs.derived
}

case class InBoundGetTransactionAttributesCanBeSeenOnView(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionAttributeCommons]) extends InBoundTrait[List[TransactionAttributeCommons]]

object InBoundGetTransactionAttributesCanBeSeenOnView {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionAttributesCanBeSeenOnView] = JsonCodecs.derived
}


case class OutBoundGetTransactionRequestAttributesFromProvider(outboundAdapterCallContext: OutboundAdapterCallContext,
  transactionRequestId: TransactionRequestId) extends TopicTrait

object OutBoundGetTransactionRequestAttributesFromProvider {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionRequestAttributesFromProvider] = JsonCodecs.derived
}

case class InBoundGetTransactionRequestAttributesFromProvider(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionRequestAttributeTraitCommons]) extends InBoundTrait[List[TransactionRequestAttributeTraitCommons]]

object InBoundGetTransactionRequestAttributesFromProvider {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionRequestAttributesFromProvider] = JsonCodecs.derived
}


case class OutBoundGetTransactionRequestAttributes(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  transactionRequestId: TransactionRequestId) extends TopicTrait

object OutBoundGetTransactionRequestAttributes {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionRequestAttributes] = JsonCodecs.derived
}

case class InBoundGetTransactionRequestAttributes(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionRequestAttributeTraitCommons]) extends InBoundTrait[List[TransactionRequestAttributeTraitCommons]]

object InBoundGetTransactionRequestAttributes {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionRequestAttributes] = JsonCodecs.derived
}


case class OutBoundGetTransactionRequestAttributesCanBeSeenOnView(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  transactionRequestId: TransactionRequestId,
  viewId: ViewId) extends TopicTrait

object OutBoundGetTransactionRequestAttributesCanBeSeenOnView {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionRequestAttributesCanBeSeenOnView] = JsonCodecs.derived
}

case class InBoundGetTransactionRequestAttributesCanBeSeenOnView(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionRequestAttributeTraitCommons]) extends InBoundTrait[List[TransactionRequestAttributeTraitCommons]]

object InBoundGetTransactionRequestAttributesCanBeSeenOnView {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionRequestAttributesCanBeSeenOnView] = JsonCodecs.derived
}


case class OutBoundGetTransactionRequestAttributeById(outboundAdapterCallContext: OutboundAdapterCallContext,
  transactionRequestAttributeId: String) extends TopicTrait

object OutBoundGetTransactionRequestAttributeById {
  given jsonCodec: JsonValueCodec[OutBoundGetTransactionRequestAttributeById] = JsonCodecs.derived
}

case class InBoundGetTransactionRequestAttributeById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequestAttributeTraitCommons) extends InBoundTrait[TransactionRequestAttributeTraitCommons]

object InBoundGetTransactionRequestAttributeById {
  given jsonCodec: JsonValueCodec[InBoundGetTransactionRequestAttributeById] = JsonCodecs.derived
}


case class OutBoundGetByAttributeNameValues(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  params: Map[String,
    List[String]],
  isPersonal: Boolean) extends TopicTrait

object OutBoundGetByAttributeNameValues {
  given jsonCodec: JsonValueCodec[OutBoundGetByAttributeNameValues] = JsonCodecs.derived
}

case class InBoundGetByAttributeNameValues(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionRequestAttributeTraitCommons]) extends InBoundTrait[List[TransactionRequestAttributeTraitCommons]]

object InBoundGetByAttributeNameValues {
  given jsonCodec: JsonValueCodec[InBoundGetByAttributeNameValues] = JsonCodecs.derived
}

case class OutBoundCreateOrUpdateTransactionRequestAttribute(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  transactionRequestId: TransactionRequestId,
  transactionRequestAttributeId: Option[String],
  name: String,
  attributeType: TransactionRequestAttributeType.Value,
  value: String) extends TopicTrait

object OutBoundCreateOrUpdateTransactionRequestAttribute {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateTransactionRequestAttribute] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateTransactionRequestAttribute(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: TransactionRequestAttributeTraitCommons) extends InBoundTrait[TransactionRequestAttributeTraitCommons]

object InBoundCreateOrUpdateTransactionRequestAttribute {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateTransactionRequestAttribute] = JsonCodecs.derived
}


case class OutBoundCreateTransactionRequestAttributes(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: BankId,
  transactionRequestId: TransactionRequestId,
  transactionRequestAttributes: List[TransactionRequestAttributeJsonV400],
  isPersonal: Boolean) extends TopicTrait

object OutBoundCreateTransactionRequestAttributes {
  given jsonCodec: JsonValueCodec[OutBoundCreateTransactionRequestAttributes] = JsonCodecs.derived
}

case class InBoundCreateTransactionRequestAttributes(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[TransactionRequestAttributeTraitCommons]) extends InBoundTrait[List[TransactionRequestAttributeTraitCommons]]

object InBoundCreateTransactionRequestAttributes {
  given jsonCodec: JsonValueCodec[InBoundCreateTransactionRequestAttributes] = JsonCodecs.derived
}


case class OutBoundDeleteTransactionRequestAttribute(outboundAdapterCallContext: OutboundAdapterCallContext,
  transactionRequestAttributeId: String) extends TopicTrait

object OutBoundDeleteTransactionRequestAttribute {
  given jsonCodec: JsonValueCodec[OutBoundDeleteTransactionRequestAttribute] = JsonCodecs.derived
}

case class InBoundDeleteTransactionRequestAttribute(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteTransactionRequestAttribute {
  given jsonCodec: JsonValueCodec[InBoundDeleteTransactionRequestAttribute] = JsonCodecs.derived
}


case class OutBoundCreateCustomerMessage(outboundAdapterCallContext: OutboundAdapterCallContext,
  customer: Customer,
  bankId: BankId,
  transport: String,
  message: String,
  fromDepartment: String,
  fromPerson: String) extends TopicTrait

object OutBoundCreateCustomerMessage {
  given jsonCodec: JsonValueCodec[OutBoundCreateCustomerMessage] = JsonCodecs.derived
}

case class InBoundCreateCustomerMessage(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerMessageCommons) extends InBoundTrait[CustomerMessageCommons]

object InBoundCreateCustomerMessage {
  given jsonCodec: JsonValueCodec[InBoundCreateCustomerMessage] = JsonCodecs.derived
}


case class OutBoundGetCustomerMessages(outboundAdapterCallContext: OutboundAdapterCallContext,
  customer: Customer,
  bankId: BankId) extends TopicTrait

object OutBoundGetCustomerMessages {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerMessages] = JsonCodecs.derived
}

case class InBoundGetCustomerMessages(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CustomerMessageCommons]) extends InBoundTrait[List[CustomerMessageCommons]]

object InBoundGetCustomerMessages {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerMessages] = JsonCodecs.derived
}


case class OutBoundCreateStandingOrder(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  accountId: String,
  customerId: String,
  userId: String,
  counterpartyId: String,
  amountValue: BigDecimal,
  amountCurrency: String,
  whenFrequency: String,
  whenDetail: String,
  dateSigned: Date,
  dateStarts: Date,
  dateExpires: Option[Date]) extends TopicTrait

object OutBoundCreateStandingOrder {
  given jsonCodec: JsonValueCodec[OutBoundCreateStandingOrder] = JsonCodecs.derived
}

case class InBoundCreateStandingOrder(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: StandingOrderTraitCommons) extends InBoundTrait[StandingOrderTraitCommons]

object InBoundCreateStandingOrder {
  given jsonCodec: JsonValueCodec[InBoundCreateStandingOrder] = JsonCodecs.derived
}


case class OutBoundValidateUserAuthContextUpdateRequest(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  userId: String,
  key: String,
  value: String,
  scaMethod: String) extends TopicTrait

object OutBoundValidateUserAuthContextUpdateRequest {
  given jsonCodec: JsonValueCodec[OutBoundValidateUserAuthContextUpdateRequest] = JsonCodecs.derived
}

case class InBoundValidateUserAuthContextUpdateRequest(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: UserAuthContextUpdateCommons) extends InBoundTrait[UserAuthContextUpdateCommons]

object InBoundValidateUserAuthContextUpdateRequest {
  given jsonCodec: JsonValueCodec[InBoundValidateUserAuthContextUpdateRequest] = JsonCodecs.derived
}


case class OutBoundCheckAnswer(outboundAdapterCallContext: OutboundAdapterCallContext,
  authContextUpdateId: String,
  challenge: String) extends TopicTrait

object OutBoundCheckAnswer {
  given jsonCodec: JsonValueCodec[OutBoundCheckAnswer] = JsonCodecs.derived
}

case class InBoundCheckAnswer(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: UserAuthContextUpdateCommons) extends InBoundTrait[UserAuthContextUpdateCommons]

object InBoundCheckAnswer {
  given jsonCodec: JsonValueCodec[InBoundCheckAnswer] = JsonCodecs.derived
}


case class OutBoundGetCustomerAccountLink(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String,
  accountId: String) extends TopicTrait

object OutBoundGetCustomerAccountLink {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerAccountLink] = JsonCodecs.derived
}

case class InBoundGetCustomerAccountLink(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerAccountLinkTraitCommons) extends InBoundTrait[CustomerAccountLinkTraitCommons]

object InBoundGetCustomerAccountLink {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerAccountLink] = JsonCodecs.derived
}


case class OutBoundGetCustomerAccountLinksByCustomerId(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String) extends TopicTrait

object OutBoundGetCustomerAccountLinksByCustomerId {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerAccountLinksByCustomerId] = JsonCodecs.derived
}

case class InBoundGetCustomerAccountLinksByCustomerId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CustomerAccountLinkTraitCommons]) extends InBoundTrait[List[CustomerAccountLinkTraitCommons]]

object InBoundGetCustomerAccountLinksByCustomerId {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerAccountLinksByCustomerId] = JsonCodecs.derived
}


case class OutBoundGetAgentAccountLinksByAgentId(outboundAdapterCallContext: OutboundAdapterCallContext,
  agnetId: String) extends TopicTrait

object OutBoundGetAgentAccountLinksByAgentId {
  given jsonCodec: JsonValueCodec[OutBoundGetAgentAccountLinksByAgentId] = JsonCodecs.derived
}

case class InBoundGetAgentAccountLinksByAgentId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CustomerAccountLinkTraitCommons]) extends InBoundTrait[List[CustomerAccountLinkTraitCommons]]

object InBoundGetAgentAccountLinksByAgentId {
  given jsonCodec: JsonValueCodec[InBoundGetAgentAccountLinksByAgentId] = JsonCodecs.derived
}


case class OutBoundGetCustomerAccountLinksByBankIdAccountId(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  accountId: String) extends TopicTrait

object OutBoundGetCustomerAccountLinksByBankIdAccountId {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerAccountLinksByBankIdAccountId] = JsonCodecs.derived
}

case class InBoundGetCustomerAccountLinksByBankIdAccountId(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: List[CustomerAccountLinkTraitCommons]) extends InBoundTrait[List[CustomerAccountLinkTraitCommons]]

object InBoundGetCustomerAccountLinksByBankIdAccountId {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerAccountLinksByBankIdAccountId] = JsonCodecs.derived
}


case class OutBoundGetCustomerAccountLinkById(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerAccountLinkId: String) extends TopicTrait

object OutBoundGetCustomerAccountLinkById {
  given jsonCodec: JsonValueCodec[OutBoundGetCustomerAccountLinkById] = JsonCodecs.derived
}

case class InBoundGetCustomerAccountLinkById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerAccountLinkTraitCommons) extends InBoundTrait[CustomerAccountLinkTraitCommons]

object InBoundGetCustomerAccountLinkById {
  given jsonCodec: JsonValueCodec[InBoundGetCustomerAccountLinkById] = JsonCodecs.derived
}


case class OutBoundDeleteCustomerAccountLinkById(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerAccountLinkId: String) extends TopicTrait

object OutBoundDeleteCustomerAccountLinkById {
  given jsonCodec: JsonValueCodec[OutBoundDeleteCustomerAccountLinkById] = JsonCodecs.derived
}

case class InBoundDeleteCustomerAccountLinkById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteCustomerAccountLinkById {
  given jsonCodec: JsonValueCodec[InBoundDeleteCustomerAccountLinkById] = JsonCodecs.derived
}


case class OutBoundCreateCustomerAccountLink(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerId: String,
  bankId: String,
  accountId: String,
  relationshipType: String) extends TopicTrait

object OutBoundCreateCustomerAccountLink {
  given jsonCodec: JsonValueCodec[OutBoundCreateCustomerAccountLink] = JsonCodecs.derived
}

case class InBoundCreateCustomerAccountLink(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerAccountLinkTraitCommons) extends InBoundTrait[CustomerAccountLinkTraitCommons]

object InBoundCreateCustomerAccountLink {
  given jsonCodec: JsonValueCodec[InBoundCreateCustomerAccountLink] = JsonCodecs.derived
}


case class OutBoundCreateAgentAccountLink(outboundAdapterCallContext: OutboundAdapterCallContext,
  agentId: String,
  bankId: String,
  accountId: String) extends TopicTrait

object OutBoundCreateAgentAccountLink {
  given jsonCodec: JsonValueCodec[OutBoundCreateAgentAccountLink] = JsonCodecs.derived
}

case class InBoundCreateAgentAccountLink(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: AgentAccountLinkTraitCommons) extends InBoundTrait[AgentAccountLinkTraitCommons]

object InBoundCreateAgentAccountLink {
  given jsonCodec: JsonValueCodec[InBoundCreateAgentAccountLink] = JsonCodecs.derived
}


case class OutBoundUpdateCustomerAccountLinkById(outboundAdapterCallContext: OutboundAdapterCallContext,
  customerAccountLinkId: String,
  relationshipType: String) extends TopicTrait

object OutBoundUpdateCustomerAccountLinkById {
  given jsonCodec: JsonValueCodec[OutBoundUpdateCustomerAccountLinkById] = JsonCodecs.derived
}

case class InBoundUpdateCustomerAccountLinkById(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CustomerAccountLinkTraitCommons) extends InBoundTrait[CustomerAccountLinkTraitCommons]

object InBoundUpdateCustomerAccountLinkById {
  given jsonCodec: JsonValueCodec[InBoundUpdateCustomerAccountLinkById] = JsonCodecs.derived
}


case class OutBoundGetConsentImplicitSCA(outboundAdapterCallContext: OutboundAdapterCallContext,
  user: User) extends TopicTrait

object OutBoundGetConsentImplicitSCA {
  given jsonCodec: JsonValueCodec[OutBoundGetConsentImplicitSCA] = JsonCodecs.derived
}

case class InBoundGetConsentImplicitSCA(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: ConsentImplicitSCATCommons) extends InBoundTrait[ConsentImplicitSCATCommons]

object InBoundGetConsentImplicitSCA {
  given jsonCodec: JsonValueCodec[InBoundGetConsentImplicitSCA] = JsonCodecs.derived
}


case class OutBoundCreateOrUpdateCounterpartyLimit(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  accountId: String,
  viewId: String,
  counterpartyId: String,
  currency: String,
  maxSingleAmount: BigDecimal,
  maxMonthlyAmount: BigDecimal,
  maxNumberOfMonthlyTransactions: Int,
  maxYearlyAmount: BigDecimal,
  maxNumberOfYearlyTransactions: Int,
  maxTotalAmount: BigDecimal,
  maxNumberOfTransactions: Int) extends TopicTrait

object OutBoundCreateOrUpdateCounterpartyLimit {
  given jsonCodec: JsonValueCodec[OutBoundCreateOrUpdateCounterpartyLimit] = JsonCodecs.derived
}

case class InBoundCreateOrUpdateCounterpartyLimit(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CounterpartyLimitTraitCommons) extends InBoundTrait[CounterpartyLimitTraitCommons]

object InBoundCreateOrUpdateCounterpartyLimit {
  given jsonCodec: JsonValueCodec[InBoundCreateOrUpdateCounterpartyLimit] = JsonCodecs.derived
}


case class OutBoundGetCounterpartyLimit(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  accountId: String,
  viewId: String,
  counterpartyId: String) extends TopicTrait

object OutBoundGetCounterpartyLimit {
  given jsonCodec: JsonValueCodec[OutBoundGetCounterpartyLimit] = JsonCodecs.derived
}

case class InBoundGetCounterpartyLimit(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: CounterpartyLimitTraitCommons) extends InBoundTrait[CounterpartyLimitTraitCommons]

object InBoundGetCounterpartyLimit {
  given jsonCodec: JsonValueCodec[InBoundGetCounterpartyLimit] = JsonCodecs.derived
}


case class OutBoundDeleteCounterpartyLimit(outboundAdapterCallContext: OutboundAdapterCallContext,
  bankId: String,
  accountId: String,
  viewId: String,
  counterpartyId: String) extends TopicTrait

object OutBoundDeleteCounterpartyLimit {
  given jsonCodec: JsonValueCodec[OutBoundDeleteCounterpartyLimit] = JsonCodecs.derived
}

case class InBoundDeleteCounterpartyLimit(inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: Boolean) extends InBoundTrait[Boolean]

object InBoundDeleteCounterpartyLimit {
  given jsonCodec: JsonValueCodec[InBoundDeleteCounterpartyLimit] = JsonCodecs.derived
}




// --------------------- some special connector methods corresponding InBound and OutBound -- end --

//---------------- dynamic start -------------------please don't modify this line

//---------------- dynamic end ---------------------please don't modify this line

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

package code.transactionrequests

import org.json4s._
import code.api.util.APIUtil.DateWithMsFormat
import code.api.util.ErrorMessages._
import code.api.util.{APIUtil, CallContext, CustomJsonFormats}
import code.api.v2_1_0.TransactionRequestBodyCounterpartyJSON
import code.api.v7_0_0.JSONFactory700.TransactionRequestBodyOpenCorridorJsonV700
import code.bankconnectors.LocalMappedConnectorInternal
import code.consent.Consents
import code.model._
import code.util.{AccountIdString, UUIDString}
import com.openbankproject.commons.model._
import com.openbankproject.commons.model.enums.TransactionRequestTypes.{COUNTERPARTY, SEPA}
import com.openbankproject.commons.model.enums.{AccountRoutingScheme, TransactionRequestStatus, TransactionRequestTypes}
import net.liftweb.common.{Box, Failure, Full, Logger}
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.util.json
import org.json4s.JsonAST.{JField, JObject, JString}
import net.liftweb.mapper._
import net.liftweb.util.Helpers._

object MappedTransactionRequestProvider extends TransactionRequestProvider with MdcLoggable {

  override def getMappedTransactionRequest(transactionRequestId: TransactionRequestId): Box[MappedTransactionRequest] =
    MappedTransactionRequest.find(By(MappedTransactionRequest.mTransactionRequestId, transactionRequestId.value))

  override def getTransactionRequestFromProvider(transactionRequestId: TransactionRequestId): Box[TransactionRequest] =
    MappedTransactionRequest.find(By(MappedTransactionRequest.mTransactionRequestId, transactionRequestId.value)).flatMap(_.toTransactionRequest)

  override def getTransactionRequestsFromProvider(bankId: BankId, accountId: AccountId): Box[List[TransactionRequest]] = {
    Full(MappedTransactionRequest.findAll(By(MappedTransactionRequest.mFrom_BankId, bankId.value), By(MappedTransactionRequest.mFrom_AccountId, accountId.value)).flatMap(_.toTransactionRequest))
  }

  override def updateAllPendingTransactionRequests: Box[Option[Unit]] = {
    val transactionRequests = MappedTransactionRequest.find(By(MappedTransactionRequest.mStatus, TransactionRequestStatus.PENDING.toString))
    logger.debug("Updating status of all pending transactions: ")
    val statuses = LocalMappedConnectorInternal.getTransactionRequestStatuses()
    transactionRequests.map{ tr =>
      for {
        transactionRequest <- tr.toTransactionRequest
        // Open Corridor TRs are held at PENDING by design (promises awaiting the settle-pair
        // netting step) — the external bulk-status feed must never flip them to COMPLETED.
        if !transactionRequest.`type`.startsWith("OPEN_CORRIDOR")
        if (statuses.exists(i => i.transactionRequestId -> i.bulkTransactionsStatus == transactionRequest.id -> List("APVD")))
      } yield {
        tr.updateStatus(TransactionRequestStatus.COMPLETED.toString)
        logger.debug(s"updated ${transactionRequest.id} status: ${TransactionRequestStatus.COMPLETED}")
      }
    }
  }

  override def bulkDeleteTransactionRequestsByTransactionId(transactionId: TransactionId): Boolean = {
    MappedTransactionRequest.bulkDelete_!!(
      By(MappedTransactionRequest.mTransactionIDs, transactionId.value)
    )
  }

  override def bulkDeleteTransactionRequests(): Boolean = {
    MappedTransactionRequest.bulkDelete_!!()
  }

  override def createTransactionRequestImpl210(transactionRequestId: TransactionRequestId,
                                               transactionRequestType: TransactionRequestType,
                                               fromAccount: BankAccount,
                                               toAccount: BankAccount,
                                               transactionRequestCommonBody: TransactionRequestCommonBodyJSON,
                                               details: String,
                                               status: String,
                                               charge: TransactionRequestCharge,
                                               chargePolicy: String,
                                               paymentService: Option[String],
                                               berlinGroupPayments: Option[BerlinGroupTransactionRequestCommonBodyJson],
                                               apiStandard: Option[String],
                                               apiVersion: Option[String],
                                               callContext: Option[CallContext],
                                              ): Box[TransactionRequest] = {

    val toAccountRouting = TransactionRequestTypes.withName(transactionRequestType.value) match {
      case SEPA =>
        toAccount.accountRoutings.find(_.scheme == AccountRoutingScheme.IBAN.toString)
          .orElse(toAccount.accountRoutings.headOption)
      case _ => toAccount.accountRoutings.headOption
    }

    val counterpartyIdOption = TransactionRequestTypes.withName(transactionRequestType.value) match {
      case COUNTERPARTY  => Some(transactionRequestCommonBody.asInstanceOf[TransactionRequestBodyCounterpartyJSON].to.counterparty_id)
      case _ => None
    }

    val (paymentStartDate, paymentEndDate, executionRule, frequency, dayOfExecution) = if(paymentService == Some("periodic-payments")){
      val paymentFields = berlinGroupPayments.asInstanceOf[Option[PeriodicSepaCreditTransfersBerlinGroupV13]]

      val paymentStartDate = paymentFields.map(_.startDate).map(DateWithMsFormat.parse).orNull
      val paymentEndDate = paymentFields.flatMap(_.endDate).map(DateWithMsFormat.parse).orNull

      val executionRule = paymentFields.flatMap(_.executionRule).orNull
      val frequency = paymentFields.map(_.frequency).orNull
      val dayOfExecution = paymentFields.flatMap(_.dayOfExecution).orNull

      (paymentStartDate, paymentEndDate, executionRule, frequency, dayOfExecution)
    } else{
      (null, null, null, null, null)
    }

    val consentIdOption = callContext.map(_.requestHeaders).map(APIUtil.getConsentIdRequestHeaderValue).flatten
    val consentOption = consentIdOption.map(consentId =>Consents.consentProvider.vend.getConsentByConsentId(consentId).toOption).flatten
    val consentReferenceIdOption = consentOption.map(_.consentReferenceId)

    // Explicit originator (FATF Rec 16). Only the OPEN_CORRIDOR_PROMISE body carries this today;
    // other TR types leave the columns null.
    val explicitOriginator: Option[TransactionRequestOriginator] = transactionRequestCommonBody match {
      case openCorridorBody: TransactionRequestBodyOpenCorridorJsonV700 => Some(openCorridorBody.originator)
      case _ => None
    }

     // Note: We don't save transaction_ids, status and challenge here.
    // Record both: mUserId = the authenticated user, mOnBehalfOfUserId = who the payment is for.
    // The attribution call (UserReference.TransactionRequest_UserId) answers the second; the request
    // layer's consentCreator / consenter take precedence over its DB chain, as in
    // CallContext.onBehalfOfUserId. The call is made even when they already name the
    // on-behalf-of user, because it is the one place a delegated write is logged.
    //
    // mUserId is read straight from the call context and never from the attribution: when the
    // resolver refuses (a consent naming a consent user -- a broken chain it will not resolve),
    // this audit row must still say who made the payment.
    val authenticatedUserId: Option[String] =
      callContext.flatMap(_.user.toOption).map(_.userId).filter(_.nonEmpty)
    val transactionRequestAttribution: Option[code.users.Attribution] = authenticatedUserId.flatMap(userId =>
      code.users.Users.users.vend.attributionOf(userId, code.users.UserReference.TransactionRequest_UserId).toOption)
    val onBehalfOfUserIdOption: Option[String] =
      callContext.flatMap(cc => cc.consentCreator.or(cc.consenter).toOption).map(_.userId).filter(_.nonEmpty)
        .orElse(transactionRequestAttribution.map(_.onBehalfOfUserId))
    val mappedTransactionRequest = MappedTransactionRequest.create

      //transaction request fields:
      .mTransactionRequestId(transactionRequestId.value)
      .mType(transactionRequestType.value)
      //transaction fields:
      .mStatus(status)
      .mStartDate(now)
      .mEndDate(now)
      .mCharge_Summary(charge.summary)
      .mCharge_Amount(charge.value.amount)
      .mCharge_Currency(charge.value.currency)
      .mcharge_Policy(chargePolicy)

      //fromAccount fields
      .mFrom_BankId(fromAccount.bankId.value)
      .mFrom_AccountId(fromAccount.accountId.value)

      //toAccount fields
      .mTo_BankId(toAccount.bankId.value)
      .mTo_AccountId(toAccount.accountId.value)

      //toCounterparty fields
      .mName(toAccount.name)
      .mOtherAccountRoutingScheme(toAccountRouting.map(_.scheme).getOrElse(""))
      .mOtherAccountRoutingAddress(toAccountRouting.map(_.address).getOrElse(""))
      .mOtherBankRoutingScheme(toAccount.attributes.flatMap(_.find(_.name == "BANK_ROUTING_SCHEME")
        .map(_.value)).getOrElse(toAccount.bankRoutingScheme))
      .mOtherBankRoutingAddress(toAccount.attributes.flatMap(_.find(_.name == "BANK_ROUTING_ADDRESS")
        .map(_.value)).getOrElse(toAccount.bankRoutingScheme))
      // We need transfer CounterpartyTrait to BankAccount, so We lost some data. can not fill the following fields .
      //.mThisBankId(toAccount.bankId.value)
      //.mThisAccountId(toAccount.accountId.value)
      //.mThisViewId(toAccount.v)
      .mCounterpartyId(counterpartyIdOption.getOrElse(null))
      //.mIsBeneficiary(toAccount.isBeneficiary)

      //Body from http request: SANDBOX_TAN, FREE_FORM, SEPA and COUNTERPARTY should have the same following fields:
      .mBody_Value_Currency(transactionRequestCommonBody.value.currency)
      .mBody_Value_Amount(transactionRequestCommonBody.value.amount)
      .mBody_Description(transactionRequestCommonBody.description)
      .mDetails(details) // This is the details / body of the request (contains all fields in the body)

      .mDetails(details) // This is the details / body of the request (contains all fields in the body)

      .mPaymentStartDate(paymentStartDate)
      .mPaymentEndDate(paymentEndDate)
      .mPaymentExecutionRule(executionRule)
      .mPaymentFrequency(frequency)
      .mPaymentDayOfExecution(dayOfExecution)
      .mConsentReferenceId(consentReferenceIdOption.getOrElse(null))
      .mApiVersion(apiVersion.getOrElse(null))
      .mApiStandard(apiStandard.getOrElse(null))
      .mUserId(authenticatedUserId.getOrElse(null))
      .mOnBehalfOfUserId(onBehalfOfUserIdOption.getOrElse(null))
      .mConsumerId(callContext.flatMap(_.consumer.map(_.consumerId.get)).getOrElse(null))

      // Explicit originator fields (FATF Rec 16, OPEN_CORRIDOR_PROMISE type only — null otherwise).
      .mOriginator_Name(explicitOriginator.map(_.name).getOrElse(null))
      .mOriginator_Address(explicitOriginator.map(_.address).getOrElse(null))
      .mOriginator_AccountRoutingScheme(explicitOriginator.map(_.account_routing.scheme).getOrElse(null))
      .mOriginator_AccountRoutingAddress(explicitOriginator.map(_.account_routing.address).getOrElse(null))

      .saveMe()
    Full(mappedTransactionRequest).flatMap(_.toTransactionRequest)
  }

  override def saveTransactionRequestTransactionImpl(transactionRequestId: TransactionRequestId, transactionId: TransactionId): Box[Boolean] = {
    // This saves transaction_ids
    val mappedTransactionRequest = MappedTransactionRequest.find(By(MappedTransactionRequest.mTransactionRequestId, transactionRequestId.value))
    mappedTransactionRequest match {
      case Full(tr: MappedTransactionRequest) => Full(tr.mTransactionIDs(transactionId.value).save)
      case _ => Failure(s"$SaveTransactionRequestTransactionException Couldn't find transaction request ${transactionRequestId}")
    }
  }

  override def saveTransactionRequestChallengeImpl(transactionRequestId: TransactionRequestId, challenge: TransactionRequestChallenge): Box[Boolean] = {
    //this saves challenge
    val mappedTransactionRequest = MappedTransactionRequest.find(By(MappedTransactionRequest.mTransactionRequestId, transactionRequestId.value))
    mappedTransactionRequest match {
      case Full(tr: MappedTransactionRequest) => Full{
        tr.mChallenge_Id(challenge.id)
        tr.mChallenge_AllowedAttempts(challenge.allowed_attempts)
        tr.mChallenge_ChallengeType(challenge.challenge_type).save
      }
      case _ => Failure(s"$SaveTransactionRequestChallengeException Couldn't find transaction request ${transactionRequestId} to set transactionId")
    }
  }

  override def saveTransactionRequestStatusImpl(transactionRequestId: TransactionRequestId, status: String): Box[Boolean] = {
    //this saves status
    val mappedTransactionRequest = MappedTransactionRequest.find(By(MappedTransactionRequest.mTransactionRequestId, transactionRequestId.value))
    mappedTransactionRequest match {
      case Full(tr: MappedTransactionRequest) => Full(tr.mStatus(status).save)
      case _ => Failure(s"$SaveTransactionRequestStatusException Couldn't find transaction request ${transactionRequestId} to set status")
    }
  }

  override def saveTransactionRequestCounterpartyIdImpl(transactionRequestId: TransactionRequestId, counterpartyId: CounterpartyId): Box[Boolean] = {
    val mappedTransactionRequest = MappedTransactionRequest.find(By(MappedTransactionRequest.mTransactionRequestId, transactionRequestId.value))
    mappedTransactionRequest match {
      case Full(tr: MappedTransactionRequest) => Full(tr.mCounterpartyId(counterpartyId.value).save)
      case _ => Failure(s"Couldn't find transaction request ${transactionRequestId} to set its counterparty id")
    }
  }

  override def saveTransactionRequestDescriptionImpl(transactionRequestId: TransactionRequestId, description: String): Box[Boolean] = {
    val mappedTransactionRequest = MappedTransactionRequest.find(By(MappedTransactionRequest.mTransactionRequestId, transactionRequestId.value))
    mappedTransactionRequest match {
      case Full(tr: MappedTransactionRequest) => Full(tr.mBody_Description(description).save)
      case _ => Failure(s"$SaveTransactionRequestDescriptionException Couldn't find transaction request ${transactionRequestId} to set description")
    }
  }

}

class MappedTransactionRequest extends LongKeyedMapper[MappedTransactionRequest] with IdPK with CreatedUpdated with CustomJsonFormats with MdcLoggable {

  override def getSingleton: MappedTransactionRequest.type = MappedTransactionRequest

  //transaction request fields:
  object mTransactionRequestId extends UUIDString(this)
  object mType extends MappedString(this, 32)

  //transaction fields:
  object mTransactionIDs extends MappedString(this, 2000)
  object mStatus extends MappedString(this, 32)
  object mStartDate extends MappedDate(this)
  object mEndDate extends MappedDate(this)
  object mChallenge_Id extends MappedString(this, 64)
  object mChallenge_AllowedAttempts extends MappedInt(this)
  object mChallenge_ChallengeType extends MappedString(this, 100)
  object mCharge_Summary  extends MappedString(this, 64)
  object mCharge_Amount  extends MappedString(this, 32)
  object mCharge_Currency  extends MappedString(this, 16)
  object mcharge_Policy  extends MappedString(this, 32)

  //Body from http request: SANDBOX_TAN, FREE_FORM, SEPA and COUNTERPARTY should have the same following fields:
  object mBody_Value_Currency extends MappedString(this, 16)
  object mBody_Value_Amount extends MappedString(this, 32)
  object mBody_Description extends MappedString(this, 2000)
  // This is the details / body of the request (contains all fields in the body)
  // Note:this need to be a longer string, defaults is 2000, maybe not enough
  object mDetails extends MappedText(this)

  //fromAccount fields
  object mFrom_BankId extends UUIDString(this)
  object mFrom_AccountId extends AccountIdString(this)

  //toAccount fields
  @deprecated("use mOtherBankRoutingAddress instead","2017-12-25")
  object mTo_BankId extends UUIDString(this)
  @deprecated("use mOtherAccountRoutingAddress instead","2017-12-25")
  object mTo_AccountId extends MappedString(this, 128)

  //toCounterparty fields
  // mName widened from 64 → 140 to match ISO 20022 `Nm` element. Lift auto-migrates VARCHAR widening.
  object mName extends MappedString(this, 140)
  object mThisBankId extends UUIDString(this)
  object mThisAccountId extends AccountIdString(this)
  object mThisViewId extends UUIDString(this)
  object mCounterpartyId extends UUIDString(this)
  object mOtherAccountRoutingScheme extends MappedString(this, 32) // TODO Add class for Scheme and Address
  object mOtherAccountRoutingAddress extends MappedString(this, 128)
  object mOtherBankRoutingScheme extends MappedString(this, 32)
  object mOtherBankRoutingAddress extends MappedString(this, 64)
  object mIsBeneficiary extends MappedBoolean(this)

  // Originator fields (FATF Recommendation 16 "Travel Rule" — who the payment is from).
  // Populated only for OPEN_CORRIDOR_PROMISE Transaction Requests. For other TR types these are null
  // and the v7 JSON response layer can virtually fill from customer_account_link.
  object mOriginator_Name extends MappedString(this, 140)
  object mOriginator_Address extends MappedString(this, 2000)
  object mOriginator_AccountRoutingScheme extends MappedString(this, 32)
  object mOriginator_AccountRoutingAddress extends MappedString(this, 128)

  //Here are for Berlin Group V1.3
  object mPaymentStartDate extends MappedDate(this)           //BGv1.3 Open API Document example value: "startDate":"2024-08-12"
  object mPaymentEndDate	 extends MappedDate(this)           //BGv1.3 Open API Document example value: "startDate":"2025-08-01"
  object mPaymentExecutionRule extends MappedString(this, 64) //BGv1.3 Open API Document example value: "executionRule":"preceding"
  object mPaymentFrequency extends MappedString(this, 64)     //BGv1.3 Open API Document example value: "frequency":"Monthly",
  object mPaymentDayOfExecution extends MappedString(this, 64)//BGv1.3 Open API Document example value: "dayOfExecution":"01"

  object mConsentReferenceId extends MappedString(this, 64)

  object mApiStandard extends MappedString(this, 50)
  object mApiVersion extends MappedString(this, 50)

  object mUserId extends MappedString(this, 100)
  object mOnBehalfOfUserId extends MappedString(this, 100)
  object mConsumerId extends MappedString(this, 100)

  def updateStatus(newStatus: String) = {
    mStatus.set(newStatus)
  }

  def toTransactionRequest : Option[TransactionRequest] = {

    val details = mDetails.toString

    val parsedDetails = json.parse(details)

    val transactionType = mType.get

    val t_amount = AmountOfMoney (
      currency = mBody_Value_Currency.get,
      amount = mBody_Value_Amount.get
    )

    val t_to_sandbox_tan = if (
      TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.SANDBOX_TAN ||
      TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.ACCOUNT_OTP ||
      TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.ACCOUNT)
      Some(TransactionRequestAccount (bank_id = mTo_BankId.get, account_id = mTo_AccountId.get))
    else
      None

    val t_to_sepa = if (TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.SEPA){
      val ibanList: List[String] = for {
        JObject(child) <- parsedDetails
        JField("iban", JString(iban)) <- child
      } yield
        iban
      val ibanValue = if (ibanList.isEmpty) "" else ibanList.head
      Some(TransactionRequestIban(iban = ibanValue))
    }
    else
      None

    val t_to_counterparty = if (TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.COUNTERPARTY ||
      TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.CARD){
      val counterpartyIdList: List[String] = for {
        JObject(child) <- parsedDetails
        JField("counterparty_id", JString(counterpartyId)) <- child
      } yield
        counterpartyId
      val counterpartyIdValue = if (counterpartyIdList.isEmpty) "" else counterpartyIdList.head
      Some(TransactionRequestCounterpartyId (counterparty_id = counterpartyIdValue.toString))
    }
    else
      None

    // OPEN_CORRIDOR_PROMISE's persisted body has the same `to: PostSimpleCounterpartyJson400` shape
    // as SIMPLE, so we reuse this SIMPLE branch's JSON-field extraction.
    val t_to_simple = if ((TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.SIMPLE ||
      TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.OPEN_CORRIDOR_PROMISE) && details.nonEmpty){
      val transactionRequestSimples = for {
        JObject(child) <- parsedDetails
        JField("other_bank_routing_scheme", JString(otherBankRoutingScheme)) <- child
        JField("other_bank_routing_address", JString(otherBankRoutingAddress)) <- child
        JField("other_branch_routing_scheme", JString(otherBranchRoutingScheme)) <- child
        JField("other_branch_routing_address", JString(otherBranchRoutingAddress)) <- child
        JField("other_account_routing_scheme", JString(otherAccountRoutingScheme)) <- child
        JField("other_account_routing_address", JString(otherAccountRoutingAddress)) <- child
        JField("other_account_secondary_routing_scheme", JString(otherAccountSecondaryRoutingScheme)) <- child
        JField("other_account_secondary_routing_address", JString(otherAccountSecondaryRoutingAddress)) <- child
      } yield
      TransactionRequestSimple (
        otherBankRoutingScheme,
        otherBankRoutingAddress,
        otherBranchRoutingScheme,
        otherBranchRoutingAddress,
        otherAccountRoutingScheme,
        otherAccountRoutingAddress,
        otherAccountSecondaryRoutingScheme,
        otherAccountSecondaryRoutingAddress
      )
      if(transactionRequestSimples.isEmpty)
        Some(TransactionRequestSimple("","","","","","","",""))
      else
        Some(transactionRequestSimples.head)
    }
    else
      None

    val t_to_transfer_to_phone = if (TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.TRANSFER_TO_PHONE && details.nonEmpty)
      Some(parsedDetails.extract[TransactionRequestTransferToPhone])
    else
      None

    val t_to_transfer_to_atm = if (TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.TRANSFER_TO_ATM && details.nonEmpty)
      Some(parsedDetails.extract[TransactionRequestTransferToAtm])
    else
      None

    val t_to_transfer_to_account = if (TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.TRANSFER_TO_ACCOUNT && details.nonEmpty)
      Some(parsedDetails.extract[TransactionRequestTransferToAccount])
    else
      None

    val t_to_agent = if (TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.AGENT_CASH_WITHDRAWAL && details.nonEmpty) {
      val agentNumberList: List[String] = for {
        JObject(child) <- parsedDetails
        JField("agent_number", JString(agentNumber)) <- child
      } yield
        agentNumber
     val bankIdList: List[String] = for {
        JObject(child) <- parsedDetails
        JField("bank_id", JString(agentNumber)) <- child
      } yield
        agentNumber
      val agentNumberValue = if (agentNumberList.isEmpty) "" else agentNumberList.head
      val bankIdValue = if (bankIdList.isEmpty) "" else bankIdList.head
      Some(TransactionRequestAgentCashWithdrawal(
        bank_id = bankIdValue,
        agent_number = agentNumberValue
      ))
    }
    else
      None


    //This is Berlin Group Types:
    val t_to_sepa_credit_transfers = if (TransactionRequestTypes.withName(transactionType) == TransactionRequestTypes.SEPA_CREDIT_TRANSFERS && details.nonEmpty)
      Some(parsedDetails.extract[SepaCreditTransfers]) //TODO, here may need a internal case class, but for now, we used it from request json body.
    else
      None

    val t_body = TransactionRequestBodyAllTypes(
      to_sandbox_tan = t_to_sandbox_tan,
      to_sepa = t_to_sepa,
      to_counterparty = t_to_counterparty,
      to_simple = t_to_simple,
      to_transfer_to_phone = t_to_transfer_to_phone,
      to_transfer_to_atm = t_to_transfer_to_atm,
      to_transfer_to_account = t_to_transfer_to_account,
      to_sepa_credit_transfers = t_to_sepa_credit_transfers,
      to_agent = t_to_agent,
      value = t_amount,
      description = mBody_Description.get
    )
    val t_from = TransactionRequestAccount (
      bank_id = mFrom_BankId.get,
      account_id = mFrom_AccountId.get
    )

    val t_challenge = TransactionRequestChallenge (
      id = mChallenge_Id.get,
      allowed_attempts = mChallenge_AllowedAttempts.get,
      challenge_type = mChallenge_ChallengeType.get
    )

    val t_charge = TransactionRequestCharge (
    summary = mCharge_Summary.get,
    value = AmountOfMoney(currency = mCharge_Currency.get, amount = mCharge_Amount.get)
    )

    // Explicit originator (FATF Rec 16) — populated only when stored explicitly on the TR.
    // Virtually filling from customer_account_link happens in the v7 JSON factory layer,
    // which has async access (this sync method does not).
    val t_originator: Option[TransactionRequestOriginator] =
      if (mOriginator_Name.get != null && mOriginator_Name.get.nonEmpty)
        Some(TransactionRequestOriginator(
          name = mOriginator_Name.get,
          address = mOriginator_Address.get,
          account_routing = TransactionRequestOriginatorAccountRouting(
            scheme  = mOriginator_AccountRoutingScheme.get,
            address = mOriginator_AccountRoutingAddress.get
          )
        ))
      else
        None

    Some(
      TransactionRequest(
        id = TransactionRequestId(mTransactionRequestId.get),
        `type`= mType.get,
        from = t_from,
        body = t_body,
        status = mStatus.get,
        transaction_ids = mTransactionIDs.get,
        start_date = mStartDate.get,
        end_date = mEndDate.get,
        challenge = t_challenge,
        charge = t_charge,
        charge_policy =mcharge_Policy.get,
        counterparty_id =  CounterpartyId(mCounterpartyId.get),
        name = mName.get,
        this_bank_id = BankId(mThisBankId.get),
        this_account_id = AccountId(mThisAccountId.get),
        this_view_id = ViewId(mThisViewId.get),
        other_account_routing_scheme = mOtherAccountRoutingScheme.get,
        other_account_routing_address = mOtherAccountRoutingAddress.get,
        other_bank_routing_scheme = mOtherBankRoutingScheme.get,
        other_bank_routing_address = mOtherBankRoutingAddress.get,
        is_beneficiary = mIsBeneficiary.get,
        user_id = Option(mUserId.get).filter(_.nonEmpty),
        on_behalf_of_user_id = Option(mOnBehalfOfUserId.get).filter(_.nonEmpty),
        originator = t_originator
      )
    )
  }
}

object MappedTransactionRequest extends MappedTransactionRequest with LongKeyedMetaMapper[MappedTransactionRequest] {
  override def dbIndexes = UniqueIndex(mTransactionRequestId) :: super.dbIndexes
}

/**
Open Bank Project - API
Copyright (C) 2011-2019, TESOBE GmbH.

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

package com.openbankproject.commons.model

import com.github.plokhotnyuk.jsoniter_scala.core.JsonValueCodec
import com.openbankproject.commons.util.JsonCodecs
import com.openbankproject.commons.util.JsonCodecs.given

import java.util.Date
import com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SCA
import com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.SCAStatus
import com.openbankproject.commons.model.enums._
import com.openbankproject.commons.util.{JavaReflectUtils, JsonAble}

import scala.collection.immutable.List
import scala.math.BigDecimal

/**
  * a mark trait, any type that extends this trait will rename field from Camel-Case to snakify naming
  */
trait JsonFieldReName

/**
*
* This is the base class for all CBS outbound case class
* action and messageFormat are mandatory
* The optionalFields can be any other new fields .
*/
abstract class OutboundMessageBase(
  optionalFields: String*
) {
  def action: String
  def messageFormat: String
}

abstract class InboundMessageBase(
  optionalFields: String*
) {
  def errorCode: String
}

case class InboundStatusMessage(
  source: String,
  status: String,
  errorCode: String,
  text: String,
  duration: Option[BigDecimal] = None //added from V500
)

object InboundStatusMessage {
  given jsonCodec: JsonValueCodec[InboundStatusMessage] = JsonCodecs.derived
}

case class Status(
                   errorCode: String,
                   backendMessages: List[InboundStatusMessage]
                 ) {
  def hasError = this.errorCode != null && errorCode.trim != ""
  def hasNoError = !hasError
}

object Status {
  given jsonCodec: JsonValueCodec[Status] = JsonCodecs.derived
}

case class InboundAdapterInfoInternal(
  errorCode: String,
  backendMessages: List[InboundStatusMessage],
  name: String,
  version: String,
  git_commit: String,
  date: String
) extends InboundMessageBase

object InboundAdapterInfoInternal {
  given jsonCodec: JsonValueCodec[InboundAdapterInfoInternal] = JsonCodecs.derived
}


trait AccountApplication {
  def accountApplicationId: String
  def productCode: ProductCode
  def userId: String
  def customerId: String
  def dateOfApplication: Date
  def status: String
}

trait SigningBasketTrait {
  def basketId: String
  def status: String
  /** The consumer (TPP) that created the basket. None on a basket created before ownership was recorded. */
  def consumerId: Option[String] = None
  /** The PSU (user) who created the basket. None on a basket created before this was recorded. */
  def userId: Option[String] = None
}
case class SigningBasketContent(
                                basket: SigningBasketTrait,
                                payments: Option[List[String]],
                                consents: Option[List[String]]
                              )

object SigningBasketContent {
  given jsonCodec: JsonValueCodec[SigningBasketContent] = JsonCodecs.derived
}
trait SigningBasketPaymentTrait {
  def basketId: String
  def paymentId: String
}
trait SigningBasketConsentTrait {
  def basketId: String
  def consentId: String
}

//TODO, this is only from CBS yet, not use mapped mode, may need to be refactor.
case class RegulatedEntityAttributeSimple(
  attributeType: String,
  name: String,
  value: String,
)

object RegulatedEntityAttributeSimple {
  given jsonCodec: JsonValueCodec[RegulatedEntityAttributeSimple] = JsonCodecs.derived
}


trait RegulatedEntityTrait {
  def entityId: String
  def certificateAuthorityCaOwnerId: String
  def entityName: String
  def entityCode: String
  def entityCertificatePublicKey: String
  def entityType: String
  def entityAddress: String
  def entityTownCity: String
  def entityPostCode: String
  def entityCountry: String
  def entityWebSite: String
  def services: String
  def attributes: Option[List[RegulatedEntityAttributeSimple]]
}

trait UserAttributeTrait {
  def userAttributeId: String
  def userId: String
  def name: String
  def attributeType: UserAttributeType.Value
  def value: String
  def insertDate: Date
  def isPersonal: Boolean
}

trait AccountAttribute {
  def bankId: BankId
  def accountId: AccountId
  def productCode: ProductCode
  def accountAttributeId: String
  def name: String
  def attributeType: AccountAttributeType.Value
  def value: String
  def productInstanceCode: Option[String]
}

trait CardAttribute {
  def bankId: Option[BankId]
  def cardId: Option[String]
  def cardAttributeId: Option[String]
  def name: String
  def attributeType: CardAttributeType.Value
  def value: String
}

case class CustomAttribute(
  name: String,
  attributeType: AttributeType.Value,
  value: String
)

object CustomAttribute {
  given jsonCodec: JsonValueCodec[CustomAttribute] = JsonCodecs.derived
}

trait AtmT {
  def atmId: AtmId
  def bankId: BankId
  def name: String
  def address: AddressT
  def location: LocationT
  def meta: MetaT
  def OpeningTimeOnMonday: Option[String]
  def ClosingTimeOnMonday: Option[String]
  def OpeningTimeOnTuesday: Option[String]
  def ClosingTimeOnTuesday: Option[String]
  def OpeningTimeOnWednesday: Option[String]
  def ClosingTimeOnWednesday: Option[String]
  def OpeningTimeOnThursday: Option[String]
  def ClosingTimeOnThursday: Option[String]
  def OpeningTimeOnFriday: Option[String]
  def ClosingTimeOnFriday: Option[String]
  def OpeningTimeOnSaturday: Option[String]
  def ClosingTimeOnSaturday: Option[String]
  def OpeningTimeOnSunday: Option[String]
  def ClosingTimeOnSunday: Option[String]
  def isAccessible: Option[Boolean]
  def locatedAt: Option[String]
  def moreInfo: Option[String]
  def hasDepositCapability: Option[Boolean]
  
  //These are not OBP Standard yet, only used for MXV100 now.
  def supportedLanguages: Option[List[String]]
  def services: Option[List[String]]
  def accessibilityFeatures: Option[List[String]]
  def supportedCurrencies: Option[List[String]]
  def notes: Option[List[String]]
  def locationCategories: Option[List[String]]
  
  def minimumWithdrawal: Option[String]
  def branchIdentification: Option[String]
  def siteIdentification: Option[String]
  def siteName: Option[String]
  def cashWithdrawalNationalFee: Option[String]
  def cashWithdrawalInternationalFee: Option[String]
  def balanceInquiryFee: Option[String]
  def atmType: Option[String]
  def phone: Option[String]
}

// MappedBranch will implement this.
// The trait defines the fields the API will interact with.

trait BranchT {
  def branchId: BranchId
  def bankId: BankId
  def name: String
  def address: Address
  def location: Location
  def lobbyString: Option[LobbyStringT]
  def driveUpString: Option[DriveUpStringT]
  def meta: Meta
  def branchRouting: Option[RoutingT]
  def lobby: Option[Lobby]
  def driveUp: Option[DriveUp]
  // Easy access for people who use wheelchairs etc. "Y"=true "N"=false ""=Unknown
  def isAccessible : Option[Boolean]
  def accessibleFeatures: Option[String]
  def branchType : Option[String]
  def moreInfo : Option[String]
  def phoneNumber : Option[String]
  // marks whether this branch is deleted
  def isDeleted : Option[Boolean]
}

trait CustomerAddress {
  def customerId: String
  def customerAddressId: String
  def line1: String
  def line2: String
  def line3: String
  def city: String
  def county: String
  def state: String
  def postcode: String
  def countryCode: String
  def status: String
  def tags: String
  def insertDate: Date
}

// This is the common InboundAccount from all CBS/remote, not finished yet.
trait InboundAccount{
  def bankId: String
  def branchId: String
  def accountId: String
  def accountNumber: String
  def accountType: String
  def balanceAmount: String
  def balanceCurrency: String
  def owners: List[String]
  def viewsToGenerate: List[String]
  def bankRoutingScheme:String
  def bankRoutingAddress:String
  def branchRoutingScheme:String
  def branchRoutingAddress:String
  def accountRoutingScheme:String
  def accountRoutingAddress:String
}

trait Meeting {
  def meetingId: String
  def providerId: String
  def purposeId: String
  def bankId: String
  def present: MeetingPresent
  def keys: MeetingKeys
  def when: Date
  def creator: ContactDetails
  def invitees: List[Invitee]
}

trait ProductAttribute {
  def bankId: BankId

  def productCode: ProductCode

  def productAttributeId: String

  def name: String

  def attributeType: ProductAttributeType.Value

  def value: String

  def isActive: Option[Boolean]
}

trait ProductFeeTrait {
  def bankId: BankId
  def productCode: ProductCode
  def productFeeId: String
  def name: String
  def isActive: Boolean
  def moreInfo: String
  def currency: String
  def amount: BigDecimal
  def frequency: String
  def `type`: String
}


trait ProductCollection {
  def collectionCode: String
  def productCode: String
}


trait ProductCollectionItem {
  def collectionCode: String
  def memberProductCode: String
}

trait TaxResidence {
  def customerId: String
  def taxResidenceId: String
  def domain: String
  def taxNumber: String
}

trait UserAuthContext {
  def userAuthContextId : String
  def userId : String
  def key : String
  def value : String
  def timeStamp : Date
  def consumerId : String
}

trait ConsentAuthContext {
  def consentAuthContextId : String
  def consentId : String
  def key : String
  def value : String
  def timeStamp : Date
}


trait AddressT {
  def line1 : String
  def line2 : String
  def line3 : String
  def city : String
  def county : Option[String]
  def state : String
  def postCode : String
  //ISO_3166-1_alpha-2
  def countryCode : String
}

trait LocationT {
  def latitude: Double
  def longitude: Double
}

trait MetaT {
  def license : LicenseT
}


trait LicenseT {
  def id : String
  def name : String
}

@deprecated("Use Lobby instead which contains detailed fields, not this string","24 July 2017")
trait LobbyStringT {
  def hours : String
}


@deprecated("Use DriveUp instead which contains detailed fields now, not this string","24 July 2017")
trait DriveUpStringT {
  def hours : String
}


trait RoutingT {
  def scheme: String
  def address: String
}

// In OBP-API, these topics will be created automatically.
trait TopicTrait {

  // return constructor parameter value list, the order is just the same as constructor
  lazy val nameToValue: List[(String, Any)] = JavaReflectUtils.constructorArgs(this)
}

//high level of four different kinds of transaction request types: FREE_FROM, SANDBOXTAN, COUNTERPATY and SEPA.
//They share the same AmountOfMoney and description fields
//Note : in scala case-to-case inheritance is prohibited, so used trait instead
trait TransactionRequestCommonBodyJSON {
  val value : AmountOfMoneyJsonV121
  val description: String
}

trait BerlinGroupTransactionRequestCommonBodyJson {
  val endToEndIdentification:  Option[String]
  val instructionIdentification:  Option[String]
  val debtorName:  Option[String]
  val debtorAccount: PaymentAccount
  val debtorId: Option[String]
  val ultimateDebtor: Option[String]
  val instructedAmount: AmountOfMoneyJsonV121
  val currencyOfTransfer: Option[String]
  val exchangeRateInformation: Option[String]
  val creditorAccount: PaymentAccount
  val creditorAgent: Option[String]
  val creditorAgentName: Option[String]
  val creditorName: String
  val creditorId: Option[String]
  val creditorAddress: Option[String]
  val creditorNameAndAddress: Option[String]
  val ultimateCreditor: Option[String]
  val purposeCode: Option[String]
  val chargeBearer: Option[String]
  val serviceLevel: Option[String]
  val remittanceInformationUnstructured: Option[String]
  val remittanceInformationUnstructuredArray: Option[String]
  val remittanceInformationStructured: Option[String]
  val remittanceInformationStructuredArray: Option[String]
  val requestedExecutionDate: Option[String]
  val requestedExecutionTime: Option[String]
}

trait Product {
  def code : ProductCode
  def parentProductCode : ProductCode
  def bankId : BankId
  def name : String
  def category: String
  def family : String
  def superFamily : String
  def moreInfoUrl: String
  def termsAndConditionsUrl: String
  def details :String
  def description: String
  def meta : Meta
}

trait KycCheck {
  def bankId: String
  def customerId: String
  def idKycCheck : String
  def customerNumber : String
  def date : Date
  def how : String
  def staffUserId : String
  def staffName : String
  def satisfied: Boolean
  def comments : String
}


trait KycDocument {
  def bankId: String
  def customerId: String
  def idKycDocument : String
  def customerNumber : String
  def `type` : String
  def number : String
  def issueDate : Date
  def issuePlace : String
  def expiryDate : Date
}

trait KycMedia {
  def bankId: String
  def customerId: String
  def idKycMedia : String
  def customerNumber : String
  def `type` : String
  def url : String
  def date : Date
  def relatesToKycDocumentId : String
  def relatesToKycCheckId : String
}

trait KycStatus {
  def bankId: String
  def customerId: String
  def customerNumber : String
  def ok : Boolean
  def date : Date
}

trait CustomerMessage {
  //TODO: message language?
  def messageId : String
  def date : Date
  def message : String
  def fromDepartment : String
  def fromPerson : String
  def transport : Option[String] = None //TODO, introduced from V400, may set mandatory later, need to check V140.
}

trait AtmAttributeTrait {
  def bankId: BankId
  def atmId: AtmId
  def atmAttributeId: String
  def attributeType: AtmAttributeType.Value
  def name: String
  def value: String
  def isActive: Option[Boolean]
}

trait RegulatedEntityAttributeTrait {
  def regulatedEntityId: RegulatedEntityId
  def regulatedEntityAttributeId: String
  def attributeType: RegulatedEntityAttributeType.Value
  def name: String
  def value: String
  def isActive: Option[Boolean]
}

trait CounterpartyAttributeTrait {
  def counterpartyId: CounterpartyId
  def counterpartyAttributeId: String
  def attributeType: CounterpartyAttributeType.Value
  def name: String
  def value: String
  def isActive: Option[Boolean]
}

trait BankAttributeTrait {
  def bankId: BankId
  def bankAttributeId: String
  def attributeType: BankAttributeType.Value
  def name: String
  def value: String
  def isActive: Option[Boolean]
}

trait CustomerAttribute {
  def bankId: BankId
  def customerId: CustomerId
  def customerAttributeId: String
  def attributeType: CustomerAttributeType.Value
  def name: String
  def value: String
}

trait TransactionAttribute {
  def bankId: BankId
  def transactionId: TransactionId
  def transactionAttributeId: String
  def attributeType: TransactionAttributeType.Value
  def name: String
  def value: String
}

trait FXRate {
  def bankId : BankId
  def fromCurrencyCode: String
  def toCurrencyCode: String
  def conversionValue: Double
  def inverseConversionValue: Double
  def effectiveDate: Date
}

trait TransactionRequestTypeCharge {
  def transactionRequestTypeId: String
  def bankId: String
  def chargeCurrency: String
  def chargeAmount: String
  def chargeSummary: String
}

trait TransactionRequestReasonsTrait {
  def transactionRequestReasonId: String
  def transactionRequestId: String
  def code: String
  def documentNumber: String
  def amount: String
  def currency: String
  def description: String
}

trait TransactionRequestAttributeTrait {
  def bankId: BankId
  def transactionRequestId: TransactionRequestId
  def transactionRequestAttributeId: String
  def attributeType: TransactionRequestAttributeType.Value
  def name: String
  def value: String
  def isPersonal: Boolean
}

trait DirectDebitTrait {
  def directDebitId: String
  def bankId: String
  def accountId: String
  def customerId: String
  def userId: String
  def counterpartyId: String
  def dateSigned: Date
  def dateCancelled: Date
  def dateStarts: Date
  def dateExpires: Date
  def active: Boolean
}

trait ChallengeTrait {
  def challengeId : String
  def transactionRequestId : String
  def expectedAnswer : String
  def expectedUserId : String
  def salt : String
  def successful : Boolean

  //OBP will support many different challenge types:
  //OBP_Payment, OBP_Consent, OBP_General, BerlinGroup_Payment, BerlinGroup_Consent,
  def challengeType: String

  //NOTE: following are from BerlinGroup, we try to share the same challenges for different standard.
  //for OBP standard, all the following can be Optional: 
  def consentId: Option[String] // Note: consentId and transactionRequestId are exclusive here.
  def basketId: Option[String] // Note: consentId and transactionRequestId are exclusive here.
  def scaMethod: Option[SCA]
  def scaStatus: Option[SCAStatus]
  def authenticationMethodId: Option[String]

  def attemptCounter: Int

  // PSD2 Dynamic Linking support - these fields ensure the authentication is linked to the transaction details
  // challenge_purpose: Human-readable description of what is being authorized (shown to user in SMS/email)
  def challengePurpose: Option[String]
  // challenge_context_hash: SHA-256 hash of critical transaction fields for tamper detection
  def challengeContextHash: Option[String]
  // challenge_context_structure: Comma-separated list of field names included in the hash
  def challengeContextStructure: Option[String]
}


trait ConsentImplicitSCAT {
  def scaMethod: SCA
  def recipient: String
}

trait CustomerAccountLinkTrait {
  def customerAccountLinkId: String
  def customerId: String
  def bankId: String
  def accountId: String
  def relationshipType: String
}

trait AgentAccountLinkTrait {
  def agentAccountLinkId: String
  def agentId: String
  def bankId: String
  def accountId: String
}

trait CounterpartyLimitTrait extends JsonAble{
  def counterpartyLimitId: String
  def bankId: String
  def accountId: String
  def viewId: String
  def counterpartyId: String

  def currency: String
  def maxSingleAmount: BigDecimal
  def maxMonthlyAmount: BigDecimal
  def maxNumberOfMonthlyTransactions: Int
  def maxYearlyAmount: BigDecimal
  def maxNumberOfYearlyTransactions: Int
  def maxTotalAmount: BigDecimal
  def maxNumberOfTransactions: Int
}

trait EndpointTagT {
  def endpointTagId: Option[String]
  def operationId: String
  def tagName: String
  def bankId: Option[String]
}

trait StandingOrderTrait {
  def standingOrderId: String
  def bankId: String
  def accountId: String
  def customerId: String
  def userId: String
  def counterpartyId: String
  def amountValue : BigDecimal
  def amountCurrency: String
  def whenFrequency: String
  def whenDetail: String
  def dateSigned: Date
  def dateCancelled: Date
  def dateStarts: Date
  def dateExpires: Date
  def active: Boolean
}
//---------------------------------------- trait dependents of case class
case class ConsentImplicitSCA(
  scaMethod: SCA,
  recipient: String
) extends ConsentImplicitSCAT

object ConsentImplicitSCA {
  given jsonCodec: JsonValueCodec[ConsentImplicitSCA] = JsonCodecs.derived
}

@deprecated("Use Lobby instead which contains detailed fields, not this string","24 July 2017")
case class LobbyString (hours : String) extends LobbyStringT

@deprecated("Use Lobby instead which contains detailed fields, not this string","24 July 2017")
object LobbyString {
  given jsonCodec: JsonValueCodec[LobbyString] = JsonCodecs.derived
}


@deprecated("Use DriveUp instead which contains detailed fields now, not this string","24 July 2017")
case class  DriveUpString (hours : String ) extends DriveUpStringT

@deprecated("Use DriveUp instead which contains detailed fields now, not this string","24 July 2017")
object DriveUpString {
  given jsonCodec: JsonValueCodec[DriveUpString] = JsonCodecs.derived
}


case class  Routing (
   scheme: String,
   address: String
) extends RoutingT

object Routing {
  given jsonCodec: JsonValueCodec[Routing] = JsonCodecs.derived
}

case class BranchId(value : String) {
  override def toString = value
}

object BranchId {
  given jsonCodec: JsonValueCodec[BranchId] = JsonCodecs.derived
  def unapply(id : String) = Some(BranchId(id))
}

case class Address(
                    line1 : String,
                    line2 : String,
                    line3 : String,
                    city : String,
                    county : Option[String],
                    state : String,
                    postCode : String,
                    //ISO_3166-1_alpha-2
                    countryCode : String) extends AddressT

object Address {
  given jsonCodec: JsonValueCodec[Address] = JsonCodecs.derived
}


case class MeetingPresent(
                           staffUserId: String,
                           customerUserId: String
                         )

object MeetingPresent {
  given jsonCodec: JsonValueCodec[MeetingPresent] = JsonCodecs.derived
}


case class Location(
                     latitude: Double,
                     longitude: Double,
                     date : Option[Date],
                     user: Option[BasicResourceUser]
                   ) extends LocationT

object Location {
  given jsonCodec: JsonValueCodec[Location] = JsonCodecs.derived
}

/*
Basic User data
 */
case class BasicResourceUser(
                              userId: String, // Should come from Resource User Id
                              provider: String,
                              username: String
                            )

object BasicResourceUser {
  given jsonCodec: JsonValueCodec[BasicResourceUser] = JsonCodecs.derived
}


case class Meta (
                  license : License
                ) extends MetaT

object Meta {
  given jsonCodec: JsonValueCodec[Meta] = JsonCodecs.derived
}



case class License (
                     id : String,
                     name : String
                   ) extends LicenseT

object License {
  given jsonCodec: JsonValueCodec[License] = JsonCodecs.derived
}

case class Lobby(
                  monday: List[OpeningTimes],
                  tuesday: List[OpeningTimes],
                  wednesday: List[OpeningTimes],
                  thursday: List[OpeningTimes],
                  friday: List[OpeningTimes],
                  saturday: List[OpeningTimes],
                  sunday: List[OpeningTimes]
                )

object Lobby {
  given jsonCodec: JsonValueCodec[Lobby] = JsonCodecs.derived
}

case class OpeningTimes(
                         openingTime: String,
                         closingTime: String
                       )

object OpeningTimes {
  given jsonCodec: JsonValueCodec[OpeningTimes] = JsonCodecs.derived
}

case class DriveUp(
                    monday: OpeningTimes,
                    tuesday: OpeningTimes,
                    wednesday: OpeningTimes,
                    thursday: OpeningTimes,
                    friday: OpeningTimes,
                    saturday: OpeningTimes,
                    sunday: OpeningTimes
                  )

object DriveUp {
  given jsonCodec: JsonValueCodec[DriveUp] = JsonCodecs.derived
}

case class MeetingKeys (
                         sessionId: String,
                         customerToken: String,
                         staffToken: String
                       )

object MeetingKeys {
  given jsonCodec: JsonValueCodec[MeetingKeys] = JsonCodecs.derived
}

case class ContactDetails(
                           name: String,
                           phone: String,
                           email: String
                         )

object ContactDetails {
  given jsonCodec: JsonValueCodec[ContactDetails] = JsonCodecs.derived
}

case class Invitee(
                    contactDetails: ContactDetails,
                    status: String
                  )

object Invitee {
  given jsonCodec: JsonValueCodec[Invitee] = JsonCodecs.derived
}
// Good to have this as a class because when passing as argument, we get compiler error if passing the wrong type.

case class ProductCode(value : String)

object ProductCode {
  given jsonCodec: JsonValueCodec[ProductCode] = JsonCodecs.derived
  def unapply(code : String) = Some(ProductCode(code))
}

case class AtmId(value : String){
  override def toString() = value
}

object AtmId {
  given jsonCodec: JsonValueCodec[AtmId] = JsonCodecs.derived
  def unapply(id : String) = Some(AtmId(id))
}

case class ApiRoleCommons(
  role:String,
  requires_bank_id: Boolean
)

object ApiRoleCommons {
  given jsonCodec: JsonValueCodec[ApiRoleCommons] = JsonCodecs.derived
}
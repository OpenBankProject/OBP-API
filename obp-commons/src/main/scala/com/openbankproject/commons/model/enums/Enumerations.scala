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

package com.openbankproject.commons.model.enums

import com.openbankproject.commons.util.{EnumValue, JsonAble, OBPEnumeration, json}
import net.liftweb.common.Box
import org.json4s.JsonAST.{JNothing, JString}
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._

import java.time.format.DateTimeFormatter


sealed trait UserAttributeType extends EnumValue
object UserAttributeType extends OBPEnumeration[UserAttributeType]{
  object STRING         extends Value
  object INTEGER        extends Value
  object DOUBLE         extends Value
  object DATE_WITH_DAY  extends Value
  object DECIMAL        extends Value
  object BOOLEAN        extends Value
  override val values: List[UserAttributeType] = List(STRING, INTEGER, DOUBLE, DATE_WITH_DAY, DECIMAL, BOOLEAN)
}
sealed trait AtmAttributeType extends EnumValue
object AtmAttributeType extends OBPEnumeration[AtmAttributeType]{
  object STRING         extends Value
  object INTEGER        extends Value
  object DOUBLE         extends Value
  object DATE_WITH_DAY  extends Value
  object DECIMAL        extends Value
  object BOOLEAN        extends Value
  override val values: List[AtmAttributeType] = List(STRING, INTEGER, DOUBLE, DATE_WITH_DAY, DECIMAL, BOOLEAN)
}
sealed trait RegulatedEntityAttributeType extends EnumValue
object RegulatedEntityAttributeType extends OBPEnumeration[RegulatedEntityAttributeType]{
  object STRING         extends Value
  object INTEGER        extends Value
  object DOUBLE         extends Value
  object DATE_WITH_DAY  extends Value
  object DECIMAL        extends Value
  object BOOLEAN        extends Value
  override val values: List[RegulatedEntityAttributeType] = List(STRING, INTEGER, DOUBLE, DATE_WITH_DAY, DECIMAL, BOOLEAN)
}
sealed trait CounterpartyAttributeType extends EnumValue
object CounterpartyAttributeType extends OBPEnumeration[CounterpartyAttributeType]{
  object STRING         extends Value
  object INTEGER        extends Value
  object DOUBLE         extends Value
  object DATE_WITH_DAY  extends Value
  object DECIMAL        extends Value
  object BOOLEAN        extends Value
  override val values: List[CounterpartyAttributeType] = List(STRING, INTEGER, DOUBLE, DATE_WITH_DAY, DECIMAL, BOOLEAN)
}
sealed trait BankAttributeType extends EnumValue
object BankAttributeType extends OBPEnumeration[BankAttributeType]{
  object STRING         extends Value
  object INTEGER        extends Value
  object DOUBLE         extends Value
  object DATE_WITH_DAY  extends Value
  object DECIMAL        extends Value
  object BOOLEAN        extends Value
  override val values: List[BankAttributeType] = List(STRING, INTEGER, DOUBLE, DATE_WITH_DAY, DECIMAL, BOOLEAN)
}

sealed trait AccountAttributeType extends EnumValue
object AccountAttributeType extends OBPEnumeration[AccountAttributeType]{
  object STRING         extends Value
  object INTEGER        extends Value
  object DOUBLE         extends Value
  object DATE_WITH_DAY  extends Value
  object DECIMAL        extends Value
  object BOOLEAN        extends Value
  override val values: List[AccountAttributeType] = List(STRING, INTEGER, DOUBLE, DATE_WITH_DAY, DECIMAL, BOOLEAN)
}

sealed trait ProductAttributeType extends EnumValue
object ProductAttributeType extends OBPEnumeration[ProductAttributeType]{
  object STRING        extends Value
  object INTEGER       extends Value
  object DOUBLE        extends Value
  object DATE_WITH_DAY extends Value
  object DECIMAL       extends Value
  object BOOLEAN       extends Value
  override val values: List[ProductAttributeType] = List(STRING, INTEGER, DOUBLE, DATE_WITH_DAY, DECIMAL, BOOLEAN)
}

sealed trait CardAttributeType extends EnumValue
object CardAttributeType extends  OBPEnumeration[CardAttributeType]{
  object STRING        extends Value
  object INTEGER       extends Value
  object DOUBLE        extends Value
  object DATE_WITH_DAY extends Value
  object DECIMAL       extends Value
  object BOOLEAN       extends Value
  override val values: List[CardAttributeType] = List(STRING, INTEGER, DOUBLE, DATE_WITH_DAY, DECIMAL, BOOLEAN)
}

sealed trait CustomerAttributeType extends EnumValue
object CustomerAttributeType extends  OBPEnumeration[CustomerAttributeType]{
  object STRING        extends Value
  object INTEGER       extends Value
  object DOUBLE        extends Value
  object DATE_WITH_DAY extends Value
  object DECIMAL       extends Value
  object BOOLEAN       extends Value
  override val values: List[CustomerAttributeType] = List(STRING, INTEGER, DOUBLE, DATE_WITH_DAY, DECIMAL, BOOLEAN)
}

sealed trait TransactionAttributeType extends EnumValue
object TransactionAttributeType extends  OBPEnumeration[TransactionAttributeType]{
  object STRING        extends Value
  object INTEGER       extends Value
  object DOUBLE        extends Value
  object DATE_WITH_DAY extends Value
  object DECIMAL       extends Value
  object BOOLEAN       extends Value
  override val values: List[TransactionAttributeType] = List(STRING, INTEGER, DOUBLE, DATE_WITH_DAY, DECIMAL, BOOLEAN)
}

sealed trait TransactionRequestAttributeType extends EnumValue
object TransactionRequestAttributeType extends  OBPEnumeration[TransactionRequestAttributeType]{
  object STRING        extends Value
  object INTEGER       extends Value
  object DOUBLE        extends Value
  object DATE_WITH_DAY extends Value
  object DECIMAL       extends Value
  object BOOLEAN       extends Value
  override val values: List[TransactionRequestAttributeType] = List(STRING, INTEGER, DOUBLE, DATE_WITH_DAY, DECIMAL, BOOLEAN)
}

//------api enumerations ----
sealed trait PaymentServiceTypes extends EnumValue
object PaymentServiceTypes extends  OBPEnumeration[PaymentServiceTypes]{
  object payments        extends Value
  object bulk_payments       extends Value
  object periodic_payments        extends Value
  override val values: List[PaymentServiceTypes] = List(payments, bulk_payments, periodic_payments)
}

sealed trait TransactionRequestTypes extends EnumValue
object TransactionRequestTypes extends  OBPEnumeration[TransactionRequestTypes]{
  object SANDBOX_TAN extends Value
  object ACCOUNT extends Value
  object ACCOUNT_OTP extends Value
  object COUNTERPARTY extends Value
  object SEPA extends Value
  object FREE_FORM extends Value
  object SIMPLE extends Value
  object HOLD extends Value
  object CARD extends Value
  object TRANSFER_TO_PHONE extends Value
  object TRANSFER_TO_ATM extends Value
  object TRANSFER_TO_ACCOUNT extends Value
  object TRANSFER_TO_REFERENCE_ACCOUNT extends Value
  object SEPA_CREDIT_TRANSFERS extends Value
  object INSTANT_SEPA_CREDIT_TRANSFERS extends Value
  object TARGET_2_PAYMENTS extends Value
  object CROSS_BORDER_CREDIT_TRANSFERS extends Value
  object REFUND extends Value
  object AGENT_CASH_WITHDRAWAL extends Value
  object CARDANO extends Value
  object ETH_SEND_TRANSACTION extends Value
  object ETH_SEND_RAW_TRANSACTION extends Value
  object MOBILE_WALLET extends Value
  object BULK extends Value
  object OPEN_CORRIDOR_PROMISE extends Value
  object OPEN_CORRIDOR_SETTLEMENT extends Value
  object UTILITY extends Value
  override val values: List[TransactionRequestTypes] = List(SANDBOX_TAN, ACCOUNT, ACCOUNT_OTP, COUNTERPARTY, SEPA, FREE_FORM, SIMPLE, HOLD, CARD, TRANSFER_TO_PHONE, TRANSFER_TO_ATM, TRANSFER_TO_ACCOUNT, TRANSFER_TO_REFERENCE_ACCOUNT, SEPA_CREDIT_TRANSFERS, INSTANT_SEPA_CREDIT_TRANSFERS, TARGET_2_PAYMENTS, CROSS_BORDER_CREDIT_TRANSFERS, REFUND, AGENT_CASH_WITHDRAWAL, CARDANO, ETH_SEND_TRANSACTION, ETH_SEND_RAW_TRANSACTION, MOBILE_WALLET, BULK, OPEN_CORRIDOR_PROMISE, OPEN_CORRIDOR_SETTLEMENT, UTILITY)
}

sealed trait StrongCustomerAuthentication extends EnumValue
object StrongCustomerAuthentication extends OBPEnumeration[StrongCustomerAuthentication] {
  type SCA = Value
  object SMS extends Value
  object EMAIL extends Value
  object IMPLICIT extends Value
  object DUMMY extends Value
  object UNDEFINED extends Value

  //Berlin Group Standard:
//  - 'SMS_OTP': An SCA method, where an OTP linked to the transaction to be authorised is sent to the PSU through a SMS channel.
//    - 'CHIP_OTP': An SCA method, where an OTP is generated by a chip card, e.g. a TOP derived from an EMV cryptogram.
//    To contact the card, the PSU normally needs a (handheld) device.
//  With this device, the PSU either reads the challenging data through a visual interface like flickering or
//    the PSU types in the challenge through the device key pad.
//    The device then derives an OTP from the challenge data and displays the OTP to the PSU.
//    - 'PHOTO_OTP': An SCA method, where the challenge is a QR code or similar encoded visual data
//    which can be read in by a consumer device or specific mobile app.
//    The device resp. the specific app than derives an OTP from the visual challenge data and displays
//    the OTP to the PSU.
//    - 'PUSH_OTP': An OTP is pushed to a dedicated authentication APP and displayed to the PSU.
  object SMS_OTP extends Value
  object CHIP_OTP extends Value
  object PHOTO_OTP extends Value
  object PUSH_OTP extends Value
  override val values: List[StrongCustomerAuthentication] = List(SMS, EMAIL, IMPLICIT, DUMMY, UNDEFINED, SMS_OTP, CHIP_OTP, PHOTO_OTP, PUSH_OTP)
}

sealed trait StrongCustomerAuthenticationStatus extends EnumValue
object StrongCustomerAuthenticationStatus extends OBPEnumeration[StrongCustomerAuthenticationStatus] {
  type SCAStatus = Value
  
  //Berlin Group Standard:
  object received extends Value
  object psuIdentified extends Value
  object psuAuthenticated extends Value
  object scaMethodSelected extends Value
  object started extends Value
  object finalised extends Value
  object failed extends Value
  object exempted extends Value
  override val values: List[StrongCustomerAuthenticationStatus] = List(received, psuIdentified, psuAuthenticated, scaMethodSelected, started, finalised, failed, exempted)
}

sealed trait ChallengeType extends EnumValue
object ChallengeType extends OBPEnumeration[ChallengeType] {
  object OBP_TRANSACTION_REQUEST_CHALLENGE extends Value
  object OBP_CONSENT_CHALLENGE extends Value
  object BERLIN_GROUP_PAYMENT_CHALLENGE extends Value
  object BERLIN_GROUP_CONSENT_CHALLENGE extends Value
  object BERLIN_GROUP_SIGNING_BASKETS_CHALLENGE extends Value
  // Raised to authorise cancelling a payment. Kept apart from BERLIN_GROUP_PAYMENT_CHALLENGE, which
  // authorises executing it, so that a code the PSU was sent for one cannot be used for the other.
  object BERLIN_GROUP_PAYMENT_CANCELLATION_CHALLENGE extends Value
  override val values: List[ChallengeType] = List(OBP_TRANSACTION_REQUEST_CHALLENGE, OBP_CONSENT_CHALLENGE, BERLIN_GROUP_PAYMENT_CHALLENGE, BERLIN_GROUP_CONSENT_CHALLENGE, BERLIN_GROUP_SIGNING_BASKETS_CHALLENGE, BERLIN_GROUP_PAYMENT_CANCELLATION_CHALLENGE)
}

sealed trait PemCertificateRole extends EnumValue
object PemCertificateRole extends OBPEnumeration[PemCertificateRole] {
  type ROLE = Value
  object PSP_AS extends Value
  object PSP_IC extends Value
  object PSP_AI extends Value
  object PSP_PI extends Value
  override val values: List[PemCertificateRole] = List(PSP_AS, PSP_IC, PSP_AI, PSP_PI)
}

sealed trait UserInvitationPurpose extends EnumValue
object UserInvitationPurpose extends OBPEnumeration[UserInvitationPurpose] {
  object DEVELOPER extends Value
  object CUSTOMER extends Value
  override val values: List[UserInvitationPurpose] = List(DEVELOPER, CUSTOMER)
}
//------api enumerations end ----

sealed trait DynamicEntityFieldType extends EnumValue {
  val jValueType: Class[_]
  def isJValueValid(jValue: JValue): Boolean = jValueType.isInstance(jValue)
  def wrongTypeMsg = s"the value's type should be $this."
}
object DynamicEntityFieldType extends OBPEnumeration[DynamicEntityFieldType]{
  object number  extends Value{
    val jValueType: Class[org.json4s.JDouble] = classOf[JDouble]
    override def isJValueValid(jValue: JValue): Boolean = {
      jValue match {
        case _: JDouble => true
        case _: JInt => true
        case _ => false
      }
    }
    override def wrongTypeMsg: String = s"""the value's type should be number (decimal or integer)."""
  }
  object integer extends Value{val jValueType: Class[org.json4s.JInt] = classOf[JInt]}
  object boolean extends Value {
    val jValueType: Class[org.json4s.JValue] = classOf[JValue]
    override def isJValueValid(jValue: JValue): Boolean = {
      jValue match {
        case JBool(_) => true
        case JString(s) => 
          val lowerValue = s.toLowerCase
          lowerValue == "true" || lowerValue == "false"
        case _ => false
      }
    }
    override def wrongTypeMsg: String = s"""the value's type should be boolean (true/false) or string ("true"/"false")."""
  }
  object string  extends Value{
    val jValueType: Class[org.json4s.JsonAST.JString] = classOf[JString]

    def isLengthValid(jValue: JValue, minLength: JValue, maxLength: JValue) = {
      if(minLength == JNothing && maxLength == JNothing) {
        true
      } else if(jValue == JNothing) {
        true
      } else {
        val value = jValue.asInstanceOf[JString].s
        val minLengthValue = if(minLength != JNothing) minLength.asInstanceOf[JInt].num.intValue else 0
        val maxLengthValue = if(minLength != JNothing) maxLength.asInstanceOf[JInt].num.intValue else Int.MaxValue
        minLengthValue <= value.size && value.size <= maxLengthValue
      }

    }
  }

  object DATE_WITH_DAY extends Value {
    val jValueType: Class[org.json4s.JsonAST.JString] = classOf[JString]
    val dateFormat = "yyyy-MM-dd"
    override def isJValueValid(jValue: JValue): Boolean = {
      super.isJValueValid(jValue) && {
        val value = jValue.asInstanceOf[JString].s
        Box.tryo{
          DateTimeFormatter.ofPattern(dateFormat).parse(value)
        }.isDefined
      }
    }

    override def wrongTypeMsg: String = s"the value's type should be $this, format is $dateFormat."
  }
  object json extends Value {
    val jValueType: Class[org.json4s.JValue] = classOf[JValue]
    override def isJValueValid(jValue: JValue): Boolean = {
      jValue match {
        case _: JObject => true
        case _: JArray => true
        case _ => false
      }
    }
    override def wrongTypeMsg: String = "the value's type should be a JSON object or array."
  }
  // A field declared `reference:<Target>` (validated elsewhere via the "reference:" prefix). Its stored
  // value is an id String, so it behaves like `string` for indexing/projection/query. This enum value is
  // the internal type the query layer carries for such fields; the concrete target entity is tracked
  // separately (DynamicEntityInfo.referenceFields). It is deliberately excluded from the declarable
  // field-type allow-list (DynamicEntityProvider.allowedFieldType) — callers still declare `reference:X`.
  object reference extends Value {
    val jValueType: Class[org.json4s.JsonAST.JString] = classOf[JString]
  }
  //object array extends Value{val jValueType = classOf[JArray]}
  //object `object` extends Value{val jValueType = classOf[JObject]} //TODO in the future, we consider support nested type
  override val values: List[DynamicEntityFieldType] = List(number, integer, boolean, string, DATE_WITH_DAY, json, reference)
}

/**
 * connector support operation type for DynamicEntity
 */
sealed trait DynamicEntityOperation extends EnumValue
object DynamicEntityOperation extends OBPEnumeration[DynamicEntityOperation] {
  object GET_ALL extends Value
  object GET_ONE extends Value
  object CREATE extends Value
  object UPDATE extends Value
  object DELETE extends Value
  // PATCH is used only as a resource-doc key for the field-level partial-update endpoint;
  // it is never sent to connectors (PATCH requests are served via UPDATE internally).
  object PATCH extends Value
  override val values: List[DynamicEntityOperation] = List(GET_ALL, GET_ONE, CREATE, UPDATE, DELETE, PATCH)
}

sealed trait ContentParam extends EnumValue
object ContentParam extends OBPEnumeration[ContentParam] {
  object DYNAMIC extends Value
  object STATIC extends Value
  object ALL extends Value
  override val values: List[ContentParam] = List(DYNAMIC, STATIC, ALL)
}

sealed trait AttributeType extends EnumValue
object AttributeType extends OBPEnumeration[AttributeType]{
  object STRING extends Value
  object INTEGER extends Value
  object DOUBLE extends Value
  object DATE_WITH_DAY extends Value
  object DECIMAL extends Value
  object BOOLEAN extends Value
  override val values: List[AttributeType] = List(STRING, INTEGER, DOUBLE, DATE_WITH_DAY, DECIMAL, BOOLEAN)
}

sealed trait ConsentType extends EnumValue
object ConsentType extends OBPEnumeration[ConsentType]{
  object VRP extends Value
  override val values: List[ConsentType] = List(VRP)
}

sealed trait AttributeCategory extends EnumValue
object AttributeCategory extends OBPEnumeration[AttributeCategory]{
  object Bank extends Value
  object Customer extends Value
  object Product extends Value
  object Account extends Value
  object Transaction extends Value
  object Card extends Value
  object TransactionRequest extends Value
  override val values: List[AttributeCategory] = List(Bank, Customer, Product, Account, Transaction, Card, TransactionRequest)
}

sealed trait SuppliedAnswerType extends EnumValue
object SuppliedAnswerType extends OBPEnumeration[SuppliedAnswerType]{
  object PLAIN_TEXT_VALUE extends Value
  object HASH_VALUE extends Value
  override val values: List[SuppliedAnswerType] = List(PLAIN_TEXT_VALUE, HASH_VALUE)
}


object TransactionRequestStatus extends Enumeration {
  type TransactionRequestStatus = Value
  val INITIATED, PENDING, NEXT_CHALLENGE_PENDING, FAILED, COMPLETED, FORWARDED, REJECTED, CANCELLED, CANCELLATION_PENDING = Value
}

object AccountAccessRequestStatus extends Enumeration {
  type AccountAccessRequestStatus = Value
  val INITIATED, PENDING, APPROVED, REJECTED = Value
}

/** Maker/checker for runtime-supplied code and configuration (dynamic resource docs, connector
  * methods, dynamic message docs, ABAC rules ...). A request leaves INITIATED exactly once. FAILED
  * means the checker approved but re-validation or apply failed, so the target was not changed. */
object DynamicChangeRequestStatus extends Enumeration {
  type DynamicChangeRequestStatus = Value
  val INITIATED, APPROVED, REJECTED, WITHDRAWN, EXPIRED, FAILED = Value
}

object DynamicChangeRequestOperation extends Enumeration {
  type DynamicChangeRequestOperation = Value
  val CREATE, UPDATE, DELETE, ACTIVATE, DEACTIVATE = Value
}

object DynamicChangeRequestTargetType extends Enumeration {
  type DynamicChangeRequestTargetType = Value
  val DYNAMIC_RESOURCE_DOC, DYNAMIC_MESSAGE_DOC, CONNECTOR_METHOD, ABAC_RULE,
      DYNAMIC_ENDPOINT, DYNAMIC_ENTITY, METHOD_ROUTING, ENDPOINT_MAPPING,
      WEBUI_PROPS, JSON_SCHEMA_VALIDATION, AUTHENTICATION_TYPE_VALIDATION = Value
}

object AccountRoutingScheme extends Enumeration {
  type AccountRoutingScheme = Value
  val IBAN = Value
  val OBP = Value
}


object I18NResourceDocField extends Enumeration {
  type I18NResourceDocsField = Value
  val SUMMARY, DESCRIPTION, URL_PARAMETERS, JSON_REQUEST_BODY_FIELDS, JSON_RESPONSE_BODY_FIELDS = Value
}

//-------------------simple enum definition, just some sealed trait way, start-------------
trait SimpleEnum extends JsonAble {
  // Signature uses the json.* aliases, not org.json4s directly - see ApiVersion.scala's toJValue
  // override for why (a ScalaSig-pickled signature naming org.json4s.JsonAST.JValue directly
  // becomes unreadable once json4s-native_2.13 is off obp-api's classpath).
  override def toJValue(implicit format: json.Formats): json.JValue = {
    val simpleName = this.getClass.getSimpleName.replaceFirst("\\$$", "")
    JString(simpleName)
  }
}

trait SimpleEnumCollection[+T] {
  def nameToValue: Map[String, T]

  def valueOf(value: String): T = nameToValue.collectFirst {
    case (name, enumValue) if name.equalsIgnoreCase(value) => enumValue
  }.getOrElse(throw new IllegalArgumentException ("Incorrect CardAction value: " + value))


  val availableValues = nameToValue.keys.toList
}
//-------------------simple enum definition, just some sealed trait way,   end-------------
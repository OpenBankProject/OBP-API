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

package com.openbankproject.commons.util

import com.github.plokhotnyuk.jsoniter_scala.core._
import com.github.plokhotnyuk.jsoniter_scala.macros._
import com.openbankproject.commons.model
import com.openbankproject.commons.model.enums
import com.openbankproject.commons.model.enums.SimpleEnumCollection
import org.json4s.{JObject, JValue}
import org.json4s.native.JsonMethods

import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.ConcurrentHashMap
import scala.reflect.ClassTag

/**
 * The jsoniter-scala codecs of the connector messages. They write the JSON that json4s writes with CustomJsonFormats, and read what it reads. The one difference is that a field the JSON leaves out must have a default or be an Option, a list or a map. The connector falls back to json4s for an answer that leaves out any other field, unless connector.is_strict is true.
 *
 * Each InBound and OutBound class has `given jsonCodec: JsonValueCodec[X] = JsonCodecs.derived` in its companion object, and so does each class they contain. The file must import JsonCodecs.given. The givens here are for the types that cannot have a companion codec: text, numbers, dates, collections, enumerations and traits.
 */
object JsonCodecs {

  /** The codec of a case class. As json4s does, it writes null as null and reads null as null. It writes every field, empty or not. */
  inline def derived[T >: Null]: JsonValueCodec[T] =
    nullSafe(JsonCodecMaker.make[T](CodecMakerConfig.withTransientEmpty(false).withTransientDefault(false)))

  /** As derived, with the field names in snake_case, as FiledRenameSerializer writes a JsonFieldReName class. */
  inline def derivedInSnakeCase[T >: Null]: JsonValueCodec[T] =
    nullSafe(JsonCodecMaker.make[T](CodecMakerConfig.withTransientEmpty(false).withTransientDefault(false).withFieldNameMapper(JsonCodecMaker.enforce_snake_case)))

  def nullSafe[T >: Null](codec: JsonValueCodec[T]): JsonValueCodec[T] = new JsonValueCodec[T] {
    def decodeValue(in: JsonReader, default: T): T =
      if (in.isNextToken('n')) in.readNullOrError(default, "expected an object or null") else { in.rollbackToken(); codec.decodeValue(in, default) }
    def encodeValue(x: T, out: JsonWriter): Unit = if (x == null) out.writeNull() else codec.encodeValue(x, out)
    def nullValue: T = null
  }

  private val codecOfClass = new ConcurrentHashMap[Class[_], Option[JsonValueCodec[AnyRef]]]()

  /** The codec in the companion object of clazz, if it has one. */
  def forClass(clazz: Class[_]): Option[JsonValueCodec[AnyRef]] =
    codecOfClass.computeIfAbsent(clazz, _ =>
      scala.util.Try {
        val companion = Class.forName(clazz.getName + "$", true, clazz.getClassLoader).getField("MODULE$").get(null)
        companion.getClass.getMethod("jsonCodec").invoke(companion).asInstanceOf[JsonValueCodec[AnyRef]]
      }.toOption)

  // Text: null is written as null and read as null.
  given stringCodec: JsonValueCodec[String] = new JsonValueCodec[String] {
    def decodeValue(in: JsonReader, default: String): String =
      if (in.isNextToken('n')) in.readNullOrError(default, "expected text or null") else { in.rollbackToken(); in.readString(null) }
    def encodeValue(x: String, out: JsonWriter): Unit = if (x == null) out.writeNull() else out.writeVal(x)
    def nullValue: String = null
  }

  // A null collection is written as null. A missing, empty or null one is read as empty, as json4s reads it.
  private def nullSafeCollection[T <: AnyRef](codec: JsonValueCodec[T], empty: T): JsonValueCodec[T] = new JsonValueCodec[T] {
    def decodeValue(in: JsonReader, default: T): T =
      if (in.isNextToken('n')) in.readNullOrError(empty, "expected a collection or null") else { in.rollbackToken(); codec.decodeValue(in, empty) }
    def encodeValue(x: T, out: JsonWriter): Unit = if (x == null) out.writeNull() else codec.encodeValue(x, out)
    def nullValue: T = empty
  }
  given listCodec[A](using JsonValueCodec[A]): JsonValueCodec[List[A]] =
    nullSafeCollection(JsonCodecMaker.make[List[A]](CodecMakerConfig.withTransientEmpty(false).withTransientDefault(false)), Nil)
  given mapCodec[V](using JsonValueCodec[V]): JsonValueCodec[Map[String, V]] =
    nullSafeCollection(JsonCodecMaker.make[Map[String, V]](CodecMakerConfig.withTransientEmpty(false).withTransientDefault(false)), Map.empty[String, V])

  // BigDecimalSerializer: a decimal is written as text, and only text is read.
  given bigDecimalCodec: JsonValueCodec[BigDecimal] = new JsonValueCodec[BigDecimal] {
    def decodeValue(in: JsonReader, default: BigDecimal): BigDecimal = BigDecimal(in.readString(null))
    def encodeValue(x: BigDecimal, out: JsonWriter): Unit = if (x == null) out.writeNull() else out.writeVal(x.toString)
    def nullValue: BigDecimal = null
  }

  // json4s's date format: seconds, no milliseconds, in UTC. SimpleDateFormat, as json4s uses, keeps the Julian calendar before 1582.
  private val dateFormat = new ThreadLocal[java.text.SimpleDateFormat] {
    override def initialValue(): java.text.SimpleDateFormat = {
      val format = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
      format.setTimeZone(java.util.TimeZone.getTimeZone("UTC"))
      format
    }
  }
  given dateCodec: JsonValueCodec[java.util.Date] = new JsonValueCodec[java.util.Date] {
    def decodeValue(in: JsonReader, default: java.util.Date): java.util.Date =
      if (in.isNextToken('n')) in.readNullOrError(default, "expected a date or null") else {
        in.rollbackToken()
        val text = in.readString(null)
        try dateFormat.get.parse(text) catch { case _: java.text.ParseException => in.decodeError(s"expected a date, not $text") }
      }
    def encodeValue(x: java.util.Date, out: JsonWriter): Unit = if (x == null) out.writeNull() else out.writeVal(dateFormat.get.format(x))
    def nullValue: java.util.Date = null
  }

  // A json4s tree is written and read as it is.
  given jValueCodec: JsonValueCodec[JValue] = new JsonValueCodec[JValue] {
    def decodeValue(in: JsonReader, default: JValue): JValue = JsonMethods.parse(new String(in.readRawValAsBytes(), UTF_8))
    def encodeValue(x: JValue, out: JsonWriter): Unit = if (x == null) out.writeNull() else out.writeRawVal(JsonMethods.compact(JsonMethods.render(x)).getBytes(UTF_8))
    def nullValue: JValue = null
  }
  given jObjectCodec: JsonValueCodec[JObject] = new JsonValueCodec[JObject] {
    def decodeValue(in: JsonReader, default: JObject): JObject = jValueCodec.decodeValue(in, null) match {
      case jObject: JObject => jObject
      case _ => in.decodeError("expected a JSON object")
    }
    def encodeValue(x: JObject, out: JsonWriter): Unit = jValueCodec.encodeValue(x, out)
    def nullValue: JObject = null
  }

  // EnumValueSerializer: an OBP enumeration value is written as its name, and null is read as null.
  private def enumCodec[T <: EnumValue](clazz: Class[T]): JsonValueCodec[T] = new JsonValueCodec[T] {
    def decodeValue(in: JsonReader, default: T): T =
      if (in.isNextToken('n')) in.readNullOrError(default, "expected an enumeration value or null") else { in.rollbackToken(); OBPEnumeration.withName(clazz, in.readString(null)) }
    def encodeValue(x: T, out: JsonWriter): Unit = if (x == null) out.writeNull() else out.writeVal(x.toString)
    def nullValue: T = null.asInstanceOf[T]
  }
  given suppliedAnswerTypeCodec: JsonValueCodec[enums.SuppliedAnswerType] = enumCodec(classOf[enums.SuppliedAnswerType])
  given transactionRequestAttributeTypeCodec: JsonValueCodec[enums.TransactionRequestAttributeType] = enumCodec(classOf[enums.TransactionRequestAttributeType])
  given transactionAttributeTypeCodec: JsonValueCodec[enums.TransactionAttributeType] = enumCodec(classOf[enums.TransactionAttributeType])
  given strongCustomerAuthenticationCodec: JsonValueCodec[enums.StrongCustomerAuthentication] = enumCodec(classOf[enums.StrongCustomerAuthentication])
  given productAttributeTypeCodec: JsonValueCodec[enums.ProductAttributeType] = enumCodec(classOf[enums.ProductAttributeType])
  given dynamicEntityOperationCodec: JsonValueCodec[enums.DynamicEntityOperation] = enumCodec(classOf[enums.DynamicEntityOperation])
  given customerAttributeTypeCodec: JsonValueCodec[enums.CustomerAttributeType] = enumCodec(classOf[enums.CustomerAttributeType])
  given challengeTypeCodec: JsonValueCodec[enums.ChallengeType] = enumCodec(classOf[enums.ChallengeType])
  given cardAttributeTypeCodec: JsonValueCodec[enums.CardAttributeType] = enumCodec(classOf[enums.CardAttributeType])
  given accountAttributeTypeCodec: JsonValueCodec[enums.AccountAttributeType] = enumCodec(classOf[enums.AccountAttributeType])
  given bankAttributeTypeCodec: JsonValueCodec[enums.BankAttributeType] = enumCodec(classOf[enums.BankAttributeType])
  given attributeTypeCodec: JsonValueCodec[enums.AttributeType] = enumCodec(classOf[enums.AttributeType])
  given attributeCategoryCodec: JsonValueCodec[enums.AttributeCategory] = enumCodec(classOf[enums.AttributeCategory])
  given paymentServiceTypesCodec: JsonValueCodec[enums.PaymentServiceTypes] = enumCodec(classOf[enums.PaymentServiceTypes])
  given transactionRequestTypesCodec: JsonValueCodec[enums.TransactionRequestTypes] = enumCodec(classOf[enums.TransactionRequestTypes])
  given strongCustomerAuthenticationStatusCodec: JsonValueCodec[enums.StrongCustomerAuthenticationStatus] = enumCodec(classOf[enums.StrongCustomerAuthenticationStatus])

  // A Scala Enumeration value is written as its name.
  given transactionRequestStatusCodec: JsonValueCodec[enums.TransactionRequestStatus.Value] = new JsonValueCodec[enums.TransactionRequestStatus.Value] {
    def decodeValue(in: JsonReader, default: enums.TransactionRequestStatus.Value): enums.TransactionRequestStatus.Value = enums.TransactionRequestStatus.withName(in.readString(null))
    def encodeValue(x: enums.TransactionRequestStatus.Value, out: JsonWriter): Unit = if (x == null) out.writeNull() else out.writeVal(x.toString)
    def nullValue: enums.TransactionRequestStatus.Value = null
  }

  // A SimpleEnum is written as its name (JsonAble), and SimpleEnumDeserializer reads it through the companion, ignoring case.
  private def simpleEnumCodec[T <: AnyRef](collection: SimpleEnumCollection[T]): JsonValueCodec[T] = new JsonValueCodec[T] {
    def decodeValue(in: JsonReader, default: T): T = collection.valueOf(in.readString(null))
    def encodeValue(x: T, out: JsonWriter): Unit = if (x == null) out.writeNull() else out.writeVal(x.getClass.getSimpleName.replaceFirst("\\$$", ""))
    def nullValue: T = null.asInstanceOf[T]
  }
  given cardActionCodec: JsonValueCodec[model.CardAction] = simpleEnumCodec(model.CardAction)
  given cardReplacementReasonCodec: JsonValueCodec[model.CardReplacementReason] = simpleEnumCodec(model.CardReplacementReason)
  given pinResetReasonCodec: JsonValueCodec[model.PinResetReason] = simpleEnumCodec(model.PinResetReason)

  // A field typed as a trait is written from, and read as, the trait's Commons class, as AbstractTypeDeserializer reads it.
  private def viaCommons[T, C <: T](commonsCodec: => JsonValueCodec[C])(using tag: ClassTag[C]): JsonValueCodec[T] = new JsonValueCodec[T] {
    private lazy val codec = commonsCodec
    private val toCommons: T => C = JavaReflectUtils.toSibling[T, C](using (commons: C) => commons, tag)
    def decodeValue(in: JsonReader, default: T): T = codec.decodeValue(in, codec.nullValue)
    def encodeValue(x: T, out: JsonWriter): Unit = x match {
      case null => out.writeNull()
      case tag(commons) => codec.encodeValue(commons, out)
      case other => codec.encodeValue(toCommons(other), out)
    }
    def nullValue: T = null.asInstanceOf[T]
  }
  given userCodec: JsonValueCodec[model.User] = viaCommons[model.User, model.UserCommons](model.UserCommons.jsonCodec)
  given transactionStatusCodec: JsonValueCodec[model.TransactionStatus] = viaCommons[model.TransactionStatus, model.TransactionStatusCommons](model.TransactionStatusCommons.jsonCodec)
  given productAttributeCodec: JsonValueCodec[model.ProductAttribute] = viaCommons[model.ProductAttribute, model.ProductAttributeCommons](model.ProductAttributeCommons.jsonCodec)
  given customerCodec: JsonValueCodec[model.Customer] = viaCommons[model.Customer, model.CustomerCommons](model.CustomerCommons.jsonCodec)
  given customerFaceImageTraitCodec: JsonValueCodec[model.CustomerFaceImageTrait] = viaCommons[model.CustomerFaceImageTrait, model.CustomerFaceImage](model.CustomerFaceImage.jsonCodec)
  given kycDocumentCodec: JsonValueCodec[model.KycDocument] = viaCommons[model.KycDocument, model.KycDocumentCommons](model.KycDocumentCommons.jsonCodec)
  given creditRatingTraitCodec: JsonValueCodec[model.CreditRatingTrait] = viaCommons[model.CreditRatingTrait, model.CreditRating](model.CreditRating.jsonCodec)
  given customerAttributeCodec: JsonValueCodec[model.CustomerAttribute] = viaCommons[model.CustomerAttribute, model.CustomerAttributeCommons](model.CustomerAttributeCommons.jsonCodec)
  given amountOfMoneyTraitCodec: JsonValueCodec[model.AmountOfMoneyTrait] = viaCommons[model.AmountOfMoneyTrait, model.AmountOfMoney](model.AmountOfMoney.jsonCodec)
  given atmTCodec: JsonValueCodec[model.AtmT] = viaCommons[model.AtmT, model.AtmTCommons](model.AtmTCommons.jsonCodec)
  given bankAccountCodec: JsonValueCodec[model.BankAccount] = viaCommons[model.BankAccount, model.BankAccountCommons](model.BankAccountCommons.jsonCodec)
  given branchTCodec: JsonValueCodec[model.BranchT] = viaCommons[model.BranchT, model.BranchTCommons](model.BranchTCommons.jsonCodec)
  given counterpartyTraitCodec: JsonValueCodec[model.CounterpartyTrait] = viaCommons[model.CounterpartyTrait, model.CounterpartyTraitCommons](model.CounterpartyTraitCommons.jsonCodec)
  given transactionRequestCommonBodyJSONCodec: JsonValueCodec[model.TransactionRequestCommonBodyJSON] = viaCommons[model.TransactionRequestCommonBodyJSON, model.TransactionRequestCommonBodyJSONCommons](model.TransactionRequestCommonBodyJSONCommons.jsonCodec)
  given bankCodec: JsonValueCodec[model.Bank] = viaCommons[model.Bank, model.BankCommons](model.BankCommons.jsonCodec)

  // These have no Commons class, so json4s cannot read them either.
  private def unsupported[T](name: String): JsonValueCodec[T] = new JsonValueCodec[T] {
    def decodeValue(in: JsonReader, default: T): T = in.decodeError(s"$name has no Commons class to read")
    def encodeValue(x: T, out: JsonWriter): Unit = throw new UnsupportedOperationException(s"$name has no Commons class to write")
    def nullValue: T = null.asInstanceOf[T]
  }
  given viewCodec: JsonValueCodec[model.View] = unsupported("View")
  given signingBasketTraitCodec: JsonValueCodec[model.SigningBasketTrait] = unsupported("SigningBasketTrait")
  given aliasTypeCodec: JsonValueCodec[model.AliasType] = unsupported("AliasType")
}

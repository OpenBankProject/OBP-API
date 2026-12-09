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

package code.api.util

import org.json4s._
import code.api.util.APIUtil.{BooleanBody, DoubleBody, EmptyBody, JArrayBody, LongBody, PrimaryDataBody, StringBody}
import code.api.util.ApiRole.rolesMappedToClasses
import com.openbankproject.commons.dto.InBoundTrait
import com.openbankproject.commons.model.TopicTrait
import com.openbankproject.commons.util.Functions.Memo
import com.openbankproject.commons.util.{JsonUtils, _}
import com.openbankproject.commons.util.json
import org.json4s.JsonAST.JValue
import org.json4s.{TypeInfo, _}
import com.openbankproject.commons.util.JsonAliases._
import org.apache.commons.lang3.StringUtils

import java.text.SimpleDateFormat
import scala.collection.immutable.List
import scala.reflect.runtime.universe
import scala.reflect.runtime.universe._

trait CustomJsonFormats {
  implicit val formats: Formats = CustomJsonFormats.formats
}

object CustomJsonFormats {

  val formats: Formats = JsonSerializers.commonFormats + PrimaryDataBodySerializer + ToStringDeSerializer + TupleSerializer


  val losslessFormats: Formats =  org.json4s.DefaultFormats.lossless ++ JsonSerializers.serializers

  val emptyHintFormats = DefaultFormats.withHints(ShortTypeHints(List())) ++ JsonSerializers.serializers

  implicit val nullTolerateFormats: org.json4s.Formats = JsonSerializers.nullTolerateFormats

  lazy val rolesMappedToClassesFormats: Formats = new Formats {
    val dateFormat = org.json4s.DefaultFormats.dateFormat

    override val typeHints: org.json4s.ShortTypeHints = ShortTypeHints(rolesMappedToClasses)
  } ++ JsonSerializers.serializers
}


object OptionalFieldSerializer extends ObpSerializer[AnyRef] {
  private val typedOptionalPathRegx = "(.+?):(.+)".r
  private val memo = new Memo[universe.Type, List[String]]()
  private lazy val propsOutboundOptionalFields =
      APIUtil.getPropsValue("outbound.optional.fields", "")
        .split("""\s*,\s*""").filterNot(StringUtils.isBlank).toList

  private lazy val propsInboundOptionalFields =
    APIUtil.getPropsValue("inbound.optional.fields", "")
      .split("""\s*,\s*""").filterNot(StringUtils.isBlank).toList

  // typeOf[TopicTrait]/typeOf[InBoundTrait[_]] need the Scala 2 compiler to synthesise a
  // TypeTag; Scala 3 cannot, so obp-commons builds the constants from class names instead -
  // see CustomJsonFormatsTypes' docstring.
  private val outboundType = CustomJsonFormatsTypes.tTopicTrait
  private val inboundType = CustomJsonFormatsTypes.tInBoundTraitWildcard

  // keep current process InBound or OutBound instance, avoid dead loop.
  private val threadLocal = new java.lang.ThreadLocal[Any]

  override def serialize(implicit format: Formats): PartialFunction[Any, json.JValue] = {
    case x if isOutInboundType(x) && threadLocal.get() == null =>
      threadLocal.set(x)
      try{
        toIgnoreFieldJson(x)
      } finally {
        threadLocal.remove()
      }
  }

  def toIgnoreFieldJson(any: Any)(implicit formats: Formats): JValue = toIgnoreFieldJson(any, ReflectUtils.getType(any))

  def toIgnoreFieldJson(any: Any, tp: universe.Type, ignoreFunc: List[String] => List[String] = Functions.unary)(implicit formats: Formats): JValue = {
    val TYPE_NAME = tp.typeSymbol.name.decodedName.toString
    // if props value like this InBoundGetBanks:data.logoUrl, the type name must match current process object type.
    val filterPropsIgnoreFields: List[String] = {
      val optionalProps = if (tp <:< outboundType) {
        this.propsOutboundOptionalFields
      } else if (tp <:< inboundType) {
        this.propsInboundOptionalFields
      } else {
        Nil
      }

      optionalProps collect {
        case typedOptionalPathRegx(TYPE_NAME, ignorePath) => ignorePath
        case x if !x.contains(':') => x
      }
    }

    val ignoreFieldNames: List[String] = getOptionals(tp) ::: filterPropsIgnoreFields
    val zson = json.Extraction.decompose(any)
    ignoreFieldNames match {
      case Nil => zson
      case ignores => JsonUtils.deleteFields(zson, ignoreFunc(ignores))
    }
  }

  private def isOutInboundType(any: Any) = {
    val typeName = any.getClass.getSimpleName
    ReflectUtils.isObpObject(any) && (typeName.startsWith("OutBound") || typeName.startsWith("InBound"))
  }

  def getOptionals(tp: universe.Type): List[String] = {
    if(!ReflectUtils.isObpType(tp)) {
      return Nil
    }
    memo.memoize(tp){
      val fields: List[universe.Symbol] = tp.decls.filter(decl => decl.isTerm && (decl.asTerm.isVal || decl.asTerm.isVar)).toList
      // @optional is a Java annotation, read through Java reflection (see
      // ReflectUtils.getMemberAnnotations); on a case class it sits on the constructor parameter.
      val optionalNames = ReflectUtils.getMemberAnnotations(ReflectUtils.runtimeClass(tp), classOf[optional], inherited = false).map(_._1).toSet
      val (optionalFields, notIgnoreFields) = fields.partition(field => optionalNames.contains(field.name.decodedName.toString.trim))
      val annotedFieldNames = optionalFields.map(_.name.decodedName.toString.trim)
      val subAnnotedFieldNames = notIgnoreFields.flatMap(it => {
        val fieldName = it.name.decodedName.toString.trim
        val fieldType: universe.Type = it.info match {
          case x if x <:< CustomJsonFormatsTypes.tIterableWildcard &&  !(x <:< CustomJsonFormatsTypes.tMapWildcardWildcard) =>
            x.typeArgs.head
          case x if x <:< CustomJsonFormatsTypes.tArrayWildcard =>
            x.typeArgs.head
          case x => x
        }

        getOptionals(fieldType)
          .map(it =>  s"$fieldName.$it")
      })
      annotedFieldNames ++ subAnnotedFieldNames
    }
  }
}


object PrimaryDataBodySerializer extends ObpDeSerializer[PrimaryDataBody[_]] {
  private val IntervalClass = classOf[Product]

  override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, json.JValue), PrimaryDataBody[_]] = {
    case (TypeInfo(IntervalClass, _), json) if !json.isInstanceOf[JObject] => json match {
      case JNothing => EmptyBody
      case JString(v) => StringBody(v)
      case JBool(v) => BooleanBody(v)
      case JInt(v) => LongBody(v.toLong)
      case JDouble(v) => DoubleBody(v)
      case v: JArray => JArrayBody(v)
      case x => throw new MappingException("Can't convert " + x + " to PrimaryDataBody")
    }
  }
}

/**
 * deserialize jvalue to string, even if jvalue is not JString type, it can deserialize successfully.
 */
object ToStringDeSerializer extends ObpDeSerializer[String] {
  private val IntervalClass = classOf[String]

  override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, json.JValue), String] = {
    case (TypeInfo(IntervalClass, _), json) if !json.isInstanceOf[JString] && json != JNothing && json != JNull =>
      compactRender(json)
  }
}

/**
 * deserialize jvalue to string, even if jvalue is not JString type, it can deserialize successfully.
 */
object TupleSerializer extends ObpSerializer[(String, Any)] {
  import org.json4s.JsonDSL._
  override def serialize(implicit format: Formats): PartialFunction[Any, json.JValue] = {
    case (name: String, value: Any) =>
      name -> json.Extraction.decompose(value)
  }
}
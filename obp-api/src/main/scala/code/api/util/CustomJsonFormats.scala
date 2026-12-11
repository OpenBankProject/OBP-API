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
import java.lang.reflect.{Field, GenericArrayType, ParameterizedType, Type => JavaType}
import scala.reflect.NameTransformer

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
  private val memo = new Memo[Class[_], List[String]]()
  private lazy val propsOutboundOptionalFields =
      APIUtil.getPropsValue("outbound.optional.fields", "")
        .split("""\s*,\s*""").filterNot(StringUtils.isBlank).toList

  private lazy val propsInboundOptionalFields =
    APIUtil.getPropsValue("inbound.optional.fields", "")
      .split("""\s*,\s*""").filterNot(StringUtils.isBlank).toList

  private val outboundType = classOf[TopicTrait]
  private val inboundType = classOf[InBoundTrait[_]]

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

  def toIgnoreFieldJson(any: Any)(implicit formats: Formats): JValue = toIgnoreFieldJson(any, any.getClass)

  def toIgnoreFieldJson(any: Any, clazz: Class[_], ignoreFunc: List[String] => List[String] = Functions.unary)(implicit formats: Formats): JValue = {
    val TYPE_NAME = NameTransformer.decode(clazz.getSimpleName)
    // if props value like this InBoundGetBanks:data.logoUrl, the type name must match current process object type.
    val filterPropsIgnoreFields: List[String] = {
      val optionalProps = if (outboundType.isAssignableFrom(clazz)) {
        this.propsOutboundOptionalFields
      } else if (inboundType.isAssignableFrom(clazz)) {
        this.propsInboundOptionalFields
      } else {
        Nil
      }

      optionalProps collect {
        case typedOptionalPathRegx(TYPE_NAME, ignorePath) => ignorePath
        case x if !x.contains(':') => x
      }
    }

    val ignoreFieldNames: List[String] = getOptionals(clazz) ::: filterPropsIgnoreFields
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

  /**
   * The paths of the fields marked @optional in a class. The classes nested in it, through the declared
   * types of its other fields, are searched too. A path is "label", or "data.label" for the field label
   * of the field data.
   * A field is marked when its constructor parameter or the field itself carries the annotation.
   */
  def getOptionals(clazz: Class[_]): List[String] = memo.memoize(clazz)(optionals(clazz, Set.empty))

  // `path` holds the classes already being walked above this one, so a class that holds a value of
  // its own class is not walked again. Only the result for a class asked about directly is
  // memoized: a nested result may have been cut short where it met one of the classes in `path`.
  private def optionals(clazz: Class[_], path: Set[Class[_]]): List[String] = {
    if(!ReflectUtils.isObpClass(clazz) || path.contains(clazz)) {
      return Nil
    }
    {
      val optionalParameterNames = JavaReflectUtils.primaryConstructorParameters(clazz)
        .filter(_.isAnnotationPresent(classOf[optional])).map(_.getName).toSet
      val fields: List[Field] = clazz.getDeclaredFields.toList
        .filterNot(it => java.lang.reflect.Modifier.isStatic(it.getModifiers) || it.isSynthetic || it.getName.contains('$'))
      val (optionalFields, notIgnoreFields) =
        fields.partition(it => it.isAnnotationPresent(classOf[optional]) || optionalParameterNames.contains(it.getName))
      val annotedFieldNames = optionalFields.map(it => NameTransformer.decode(it.getName).trim)
      val subAnnotedFieldNames = notIgnoreFields.flatMap(it => {
        val fieldName = NameTransformer.decode(it.getName).trim
        optionals(elementClass(it.getGenericType), path + clazz)
          .map(it =>  s"$fieldName.$it")
      })
      annotedFieldNames ++ subAnnotedFieldNames
    }
  }

  // the class of a field's value, or of its elements when it is a collection other than a Map, or an array
  private def elementClass(tp: JavaType): Class[_] = {
    def rawClass(it: JavaType): Class[_] = it match {
      case clazz: Class[_] => clazz
      case parameterized: ParameterizedType => rawClass(parameterized.getRawType)
      case _ => classOf[Object]
    }
    tp match {
      case parameterized: ParameterizedType
        if classOf[Iterable[_]].isAssignableFrom(rawClass(parameterized)) && !classOf[Map[_, _]].isAssignableFrom(rawClass(parameterized)) =>
        parameterized.getActualTypeArguments.headOption.map(rawClass).getOrElse(classOf[Object])
      case array: GenericArrayType => rawClass(array.getGenericComponentType)
      case clazz: Class[_] if clazz.isArray => clazz.getComponentType
      case other => rawClass(other)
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
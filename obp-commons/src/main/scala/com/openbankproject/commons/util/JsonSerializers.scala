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

import com.openbankproject.commons.model.enums.{SimpleEnum, SimpleEnumCollection}
import com.openbankproject.commons.model.{JsonFieldReName, ListResult}
import com.openbankproject.commons.util.Functions.Implicits._
import com.openbankproject.commons.util.Functions.Memo
import net.liftweb.common.Box
import com.openbankproject.commons.util.json
import org.json4s.JsonAST.JValue
import org.json4s.JsonDSL._
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._
import net.liftweb.mapper.Mapper
import net.liftweb.util.StringHelpers

import java.lang.reflect.{Constructor, Modifier, Parameter}
import scala.jdk.CollectionConverters._
import scala.reflect.{ManifestFactory, NameTransformer}

object JsonSerializers {

  object CustomFormats extends DefaultFormats {
    private val defaultFormats =  org.json4s.DefaultFormats
    val losslessDate = defaultFormats.losslessDate
    val UTC = defaultFormats.UTC

    /**
     * DefaultFormats#parameterNameReader has bug, when execute fail, cause return Nil, this is not reasonable,
     * Here override it to: when execute fail, try to call constructor.getParamters
     */
    override val parameterNameReader: ParameterNameReader = new ParameterNameReader {
      override def lookupParameterNames(constructor: org.json4s.reflect.Executable): Seq[String] = try {
        defaultFormats.parameterNameReader.lookupParameterNames(constructor)
      } catch {
        case _: Throwable =>
          val underlying: java.lang.reflect.Executable =
            if (constructor.constructor != null) constructor.constructor else constructor.method
          underlying.getParameters.map(_.getName).toIndexedSeq
      }
    }
  }

  val BoxSerializer: JsonBoxSerializer = new JsonBoxSerializer

  val serializers: List[Serializer[_]] =
    BoxSerializer :: AbstractTypeDeserializer :: SimpleEnumDeserializer :: ScalaProductDeserializer ::
      BigDecimalSerializer :: StringDeserializer ::
      FiledRenameSerializer :: EnumValueSerializer ::
      JsonAbleSerializer :: ListResultSerializer.asInstanceOf[Serializer[_]] :: // here must do class cast, or it cause compile error, looks like a bug of scala.
      MapperSerializer :: JavaMathBigDecimalSerializer :: Nil

  implicit val commonFormats: org.json4s.Formats =  CustomFormats ++ serializers

  val nullTolerateFormats = commonFormats + JNothingSerializer

}

trait JsonAble {
  def toJValue(implicit format: Formats): JValue
}
object JsonAble {
  def unapply(jsonAble: JsonAble)(implicit format: Formats): Option[JValue] = Option(jsonAble).map(_.toJValue)
}

trait ObpSerializer[T] extends Serializer[T] {
  override final def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), T] = Functions.doNothing
}

trait ObpDeSerializer[T] extends Serializer[T] {
  override final def serialize(implicit format: Formats): PartialFunction[Any, json.JValue] = Functions.doNothing
}

object JsonAbleSerializer extends ObpSerializer[JsonAble] {

  override def serialize(implicit format: Formats): PartialFunction[Any, JValue] = {
    case JsonAble(jValue) => jValue
  }
}

object EnumValueSerializer extends Serializer[EnumValue] {
  private val IntervalClass = classOf[EnumValue]

  override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), EnumValue] = {
    case (TypeInfo(clazz, _), json) if(IntervalClass.isAssignableFrom(clazz)) => json match {
      case JString(s) =>
        OBPEnumeration.withName(clazz.asInstanceOf[Class[EnumValue]], s)
      case JNull | JNothing => null
      case x => throw new MappingException(s"Can't convert $x to $clazz")
    }
  }

  override def serialize(implicit format: Formats): PartialFunction[Any, JValue] = {
    case x: EnumValue => JString(x.toString())
  }
}

/**
 * deSerialize trait or abstract type json, this Serializer should always put at formats chain first, e.g:
 * DefaultFormats + AbstractTypeDeserializer + ...others
 */
object AbstractTypeDeserializer extends ObpDeSerializer[AnyRef] {

  private val enumValueClass = classOf[EnumValue]

  override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), AnyRef] = {
    case (TypeInfo(clazz, _), json)
        if Modifier.isAbstract(clazz.getModifiers) && ReflectUtils.isObpClass(clazz)
        && !enumValueClass.isAssignableFrom(clazz)
        && ReflectUtils.findImplementedClass(clazz).isDefined =>
      val commonClass = ReflectUtils.findImplementedClass(clazz).get

      implicit val manifest = ManifestFactory.classType[AnyRef](commonClass)
      json.extract[AnyRef](format, manifest)
  }
}

object SimpleEnumDeserializer extends ObpDeSerializer[SimpleEnum] {
  private val simpleEnumClazz = classOf[SimpleEnum]
  override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), SimpleEnum] = {
    case (TypeInfo(clazz, _), json) if simpleEnumClazz.isAssignableFrom(clazz) =>
      val JString(enumValue) = json.asInstanceOf[JString]

      ReflectUtils.getObject(clazz.getName) // get Companion instance
        .asInstanceOf[SimpleEnumCollection[SimpleEnum]]
        .valueOf(enumValue)
  }
}

object ScalaProductDeserializer extends ObpDeSerializer[JValue] {
  private val ScalaProductClazz = classOf[scala.Product]

  override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), JValue]= {
    case (TypeInfo(ScalaProductClazz, _), json) => json match {
      case x => json // if it is ScalaProduct, we just return the JValue back. 
    }
  }
}

object ScalaOptionDeserializer extends ObpDeSerializer[JValue] {
  private val ScalaOptionClazz = classOf[scala.Option[_]]

  override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), JValue]= {
    case (TypeInfo(ScalaOptionClazz, _), json) => json match {
      case x => null // if it is ScalaProduct, we just return the JValue back. 
    }
//    case (TypeInfo(ScalaProductClazz, _), json) => json match {
//      case x => json
//    }
  }
}

object BigDecimalSerializer extends Serializer[BigDecimal] {
  private val IntervalClass = classOf[BigDecimal]

  override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), BigDecimal] = {
    case (TypeInfo(IntervalClass, _), json) => json match {
      case JString(s) => BigDecimal(s)
//      case JDouble(s) => BigDecimal(s)// not safe,from JInt to BigDecimal, it may lose precision
//      case JInt(s) => BigDecimal(s) // not safe,from JInt to BigDecimal, it may lose precision
      case x => throw new MappingException("Can't convert " + x + " to BigDecimal")
    }
  }

  override def serialize(implicit format: Formats): PartialFunction[Any, JValue] = {
    case x: BigDecimal => JString(x.toString())
  }
}
object JavaMathBigDecimalSerializer extends Serializer[java.math.BigDecimal] {
  private val IntervalClass = classOf[java.math.BigDecimal]

  override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), java.math.BigDecimal] = {
    case (TypeInfo(IntervalClass, _), json) => json match {
      case JString(s) => BigDecimal(s).bigDecimal
      case x => throw new MappingException("Can't convert " + x + " to BigDecimal")
    }
  }

  override def serialize(implicit format: Formats): PartialFunction[Any, JValue] = {
    case x: java.math.BigDecimal => JString(x.toString())
  }
}

object StringDeserializer extends ObpDeSerializer[String] {
  private val IntervalClass = classOf[String]

  override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), String] = {
    case (TypeInfo(IntervalClass, _), json) if !json.isInstanceOf[JString] && json != JNull && json != JNothing =>
      compactRender(json)
  }
}

/**
 * when do serialize, fields name to snakify,
 * when do deserialize, fields name to camelify
 */
object FiledRenameSerializer extends Serializer[JsonFieldReName] {
  private val clazz = classOf[JsonFieldReName]
  // This field is just a tag to declare current JSON already set field name to camelize, to avoid check field repeatedly
  val resetCamelizeFieldNames = "resetCamelizeFieldNamesIsJustBeTag"

  def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), JsonFieldReName] = {
    case (typeInfo @ TypeInfo(entityType, _), json) if isNeedRenameFieldNames(entityType, json) => json match {
      case JObject(fieldList) => {
        // add camelize name fields, if exists camelize name field and value is JNull, replace it, e.g:
        // {"full_name": "hello", "fullName": null, "age": 123} -> {"full_name": "hello", "fullName": "hello", "age": 123}
        val renamedJObject = {
          val camelizeFields: List[JField] = for {
            JField(name, value) <- fieldList
            camelizeName = StringHelpers.camelifyMethod(name)
            if name != camelizeName
          } yield JField(camelizeName, value)

          // combine camelize fields and origin fields, and remove duplicated name fields from origin fields.
          val newFields = (JField(resetCamelizeFieldNames, JNull) :: camelizeFields ::: fieldList).distinctBy(_.name)
          JObject(newFields)
        }

        val optionalFields: Map[String, JValue] = optionalParameters(entityType)
          .map(it => it.getName -> defaultValue(it.getType))
          .toMap

        val addedNullValues: JValue = if(optionalFields.isEmpty) {
          renamedJObject
        } else {
          val children = renamedJObject.asInstanceOf[JObject].obj
          val nullFields = optionalFields.filter(pair => !children.contains(pair._1)).map(pair => JField(pair._1, pair._2)).toList
          JObject(children ++: nullFields)
        }

        val idFieldToIdValueName: Map[String, String] = getSomeIdFieldInfo(entityType)
        val processedIdJObject = if(idFieldToIdValueName.isEmpty) {
          addedNullValues
        } else {
          addedNullValues.mapField {
            case JField(name, jValue: JString) if idFieldToIdValueName.contains(name) =>
              JField(name, idFieldToIdValueName(name) -> jValue)
            case jField => jField
          }
        }
        Extraction.extract(processedIdJObject,typeInfo).asInstanceOf[JsonFieldReName]
      }
      case x => throw new MappingException("Can't convert " + x + " to JsonFieldReName")
    }
  }

  def serialize(implicit format: Formats): PartialFunction[Any, JValue] = {
    case x: JsonFieldReName => {
      val ignoreFieldNames = optionalParameters(x.getClass).map(_.getName).toSet
      val renamedJFields = JavaReflectUtils.constructorArgs(x).toMap
        .filter(pair => !ignoreFieldNames.contains(pair._1))
        .map(pair => {
          val paramName = StringHelpers.snakify(pair._1)
          val paramValue = pair._2
          isSomeId(paramValue) match {
            case false => JField(paramName, Extraction.decompose(paramValue))
            case true => {
              val idValue = JavaReflectUtils.constructorArgs(paramValue.asInstanceOf[AnyRef]).head._2
              JField(paramName, Extraction.decompose(idValue))
            }
          }
        }) .toList
      JObject(renamedJFields)
    }
  }

  private[this] def isNeedRenameFieldNames(entityType: Class[_], jValue: JValue): Boolean = {
    val isJsonFieldRename = clazz.isAssignableFrom(entityType)

    if(isJsonFieldRename && jValue.isInstanceOf[JObject] && (jValue \ resetCamelizeFieldNames) == JNothing) {
      val JObject(obj) = jValue
      val fieldNames = obj.map(_.name)
      fieldNames.map(StringHelpers.camelifyMethod(_)).exists(fieldName => !fieldNames.contains(fieldName))
    } else {
      false
    }
  }

  // check given object is some Id, only type name ends with "Id" and have a single param constructor
  private def isSomeId(obj: Any) = obj match {
    case null => false
    case _ => obj.getClass.getSimpleName.endsWith("Id") && JavaReflectUtils.primaryConstructor(obj.getClass).exists(_.getParameterCount == 1)
  }
  private def isSomeIdType(clazz: Class[_]) =
    clazz.getSimpleName.endsWith("Id") && !clazz.isInterface && JavaReflectUtils.primaryConstructorParameters(clazz).size == 1

  /**
   * extract constructor params those type is some id, and return the field name to the id constructor value name
   * for example:
   * case class Foo(name: String, bankId: BankId(value:String))
   * getSomeIdFieldInfo(classOf[Foo]) == Map(("bankId" -> "value"))
   * @param clazz to do extract class
   * @return field name to id type single value name
   */
  private def getSomeIdFieldInfo(clazz: Class[_]): Map[String, String] =
    JavaReflectUtils.primaryConstructorParameters(clazz)
      .filter(param => isSomeIdType(param.getType))
      .map(param => param.getName -> JavaReflectUtils.primaryConstructorParameters(param.getType).head.getName)
      .toMap

  // the primary constructor parameters marked @optional
  private def optionalParameters(clazz: Class[_]): List[Parameter] =
    JavaReflectUtils.primaryConstructorParameters(clazz).filter(_.isAnnotationPresent(classOf[optional]))

  // the value a missing @optional field gets: zero for a number, false for a Boolean, null otherwise
  private def defaultValue(paramType: Class[_]): JValue = paramType match {
    case java.lang.Long.TYPE | java.lang.Integer.TYPE | java.lang.Short.TYPE | java.lang.Byte.TYPE => JInt(0)
    case java.lang.Double.TYPE | java.lang.Float.TYPE => JDouble(0)
    case java.lang.Boolean.TYPE => JBool(false)
    case _ => JNull
  }
}


/**
 * make tolerate for missing required constructor parameters
 */
object JNothingSerializer extends ObpDeSerializer[Any] {

  // This field is just a tag to declare all the missing fields are added, to avoid check missing field repeatedly
  val addedMissingFields = "addedMissingFieldsThisFieldIsJustBeTag"

  val defaultValue: Map[Class[_ ], JValue] = Map(
    classOf[Boolean] -> JBool(null.asInstanceOf[Boolean]),
    classOf[Byte] -> JInt(null.asInstanceOf[Byte].intValue()),
    classOf[Short] -> JInt(null.asInstanceOf[Short].intValue()),
    classOf[Int] -> JInt(null.asInstanceOf[Int]),
    classOf[Long] -> JInt(null.asInstanceOf[Long].intValue()),
    classOf[Float] -> JDouble(null.asInstanceOf[Float]),
    classOf[Double] -> JDouble(null.asInstanceOf[Double])
  )

  private def addMissingFields(jObject: JObject, missingFieldNames: Map[String, Class[_]]): JObject = {
    val JObject(obj) = jObject
    val missingJFields = missingFieldNames.toList collect {
      case (name, clazz) if defaultValue.contains(clazz) => JField(name, defaultValue(clazz))
      case (name, _)  => JField(name, JNull)
    }
    val newFields: List[JField] = JField(addedMissingFields, JNull) :: obj ::: missingJFields
    JObject(newFields)
  }

  private def isNoMissingFields(jValue: JValue): Boolean = (jValue \ addedMissingFields) != JNothing

  override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), Any] = {
    case JNothingSerializer(typeInfo, jValue: JObject, missingFields) => {
      val newJValue =  addMissingFields(jValue, missingFields)
      Extraction.extract(newJValue, typeInfo)
    }
  }

  private[this] def unapply(arg: (TypeInfo, JValue))(implicit formats: Formats): Option[(TypeInfo, JValue, Map[String, Class[_]])] =  {
    val (TypeInfo(clazz, _), jValue) = arg
    if (! ReflectUtils.isObpClass(clazz) || !jValue.isInstanceOf[JObject] || jValue == JNothing || jValue == JNull || isNoMissingFields(jValue)) {
      None
    } else {
      val jsonFieldNames: Set[String] = jValue.asInstanceOf[JObject].obj.toSet[JField].collect {
        case JField(name, v) if v != JNothing => name
      }

      val missingFields:Map[String, Class[_]] = getMissingFields(clazz, jsonFieldNames)
      missingFields match {
        case x if x.isEmpty  => None
        case x => Some((arg._1, arg._2, x))
      }
    }
  }

  private val memo = new Memo[(Class[_], Set[String]), Map[String, Class[_]]]

  private[this] def getMissingFields(clazz: Class[_], jsonFieldNames: Set[String]): Map[String, Class[_]] =
    memo.memoize(clazz -> jsonFieldNames) {
      val constructors: Array[Constructor[_]] = clazz.getDeclaredConstructors()
      bestMatching(constructors, jsonFieldNames) match {
        case None => Map.empty
        case Some(array: Array[Arg]) =>
          val missingNameToClass = array collect {
            case arg if arg.required && !jsonFieldNames.contains(arg.path) => (arg.path, arg.paramType)
          }
          missingNameToClass.toMap
      }
    }

  /**
   * absolutely simulate org.json4s.Meta.Constructor#bestMatching,
   * to find beast matching constructor parameters
   * @param constructors
   * @param names json object Field Names
   * @return beast matching constructor parameters according json field names.
   */
  private[this] def bestMatching(constructors: Array[Constructor[_]], names: Set[String]): Option[Array[Arg]] = {

    def countOptionals(args: Array[Arg]) =
      args.foldLeft(0)((n, x) => if (x.optional) n+1 else n)
    def score(args: Array[Arg]) =
      args.foldLeft(0)((s, arg) => if (names.contains(arg.path)) s+1 else -100)


    val maybeObject: Option[Array[Arg]] = if (constructors.isEmpty) {
      None
    } else if(constructors.size == 1) {
      constructors.headOption.map(_.getParameters.map(Arg(_)))
    } else {
      val choices: Array[Array[Arg]] = constructors.map(_.getParameters())
        .map(_.map(Arg(_)))

      val best: (Array[Arg], Int) = choices.tail.foldLeft((choices.head, score(choices.head))) { (best, c) =>
        val newScore = score(c)
        if (newScore == best._2) {
          if (countOptionals(c) < countOptionals(best._1))
            (c, newScore) else best
        } else if (newScore > best._2) (c, newScore) else best
      }
      Some(best._1)
    }

    maybeObject
  }

  private case class Arg(private val parameter: Parameter) {
    if (!parameter.isNamePresent) {
      throw new IllegalArgumentException(
        s"""Parameter names are not present!
           |The constructor [${parameter.getDeclaringExecutable.toGenericString}] parameter names are missing.
           |Please check the compiler parameter '-parameters'.
           |""".stripMargin
      )
    }
    val path: String = parameter.getName()
    val paramType: Class[_] = parameter.getType

    val optional: Boolean = {
      val optionClass: Class[Option[_]] = classOf[Option[_]]
      val boxClass: Class[Box[_]] = classOf[Box[_]]
      optionClass.isAssignableFrom(paramType) || boxClass.isAssignableFrom(paramType)
    }
    val required: Boolean = !optional
  }
}


object ListResultSerializer extends Serializer[ListResult[_]] {
  private val clazz = classOf[ListResult[_]]

  def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), ListResult[_]] = {
    case (typeInfoFull @ TypeInfo(entityType, Some(_)), json) if clazz.isAssignableFrom(entityType) => json match {
      case JObject(singleField::Nil) => {
        // json4s passes a package-private SourceType subclass carrying the full ScalaType.
        // Access it via Java reflection to recover non-erased type args without a compile-time
        // dependency on the package-private SourceType trait.
        val resultsItemType: Class[_] = {
          import scala.util.Try
          def invoke(obj: AnyRef, m: String): AnyRef = obj.getClass.getMethod(m).invoke(obj)
          Try {
            val scalaType = invoke(typeInfoFull, "scalaType")
            val listSt    = invoke(scalaType, "typeArgs").asInstanceOf[Seq[_]].head.asInstanceOf[AnyRef]
            val itemSt    = invoke(listSt,    "typeArgs").asInstanceOf[Seq[_]].head.asInstanceOf[AnyRef]
            invoke(itemSt, "erasure").asInstanceOf[Class[_]]
          }.getOrElse(
            throw new MappingException(
              "when do deserialize to type ListResult, should supply exactly type parameter, " +
              "should not give wildcard like this: jValue.extract[ListResult[List[_]]]"
            )
          )
        }
        assume(resultsItemType != classOf[Object], "when do deserialize to type ListResult, should supply exactly type parameter, should not give wildcard like this: jValue.extract[ListResult[List[_]]]")

        val name = singleField.name
        val manifest: Manifest[Any] = ManifestFactory.classType(resultsItemType.asInstanceOf[Class[Any]])
        val results: List[Any] = singleField.value.asInstanceOf[JArray].children.map(_.extract(format, manifest))
        ListResult(name, results)
      }
      case x => throw new MappingException("Can't convert " + x + " to ListResult")
    }
  }

  def serialize(implicit format: Formats): PartialFunction[Any, JValue] = {
    case x: ListResult[_] => {
      val singleField = JField(x.name, Extraction.decompose(x.results))
      JObject(singleField)
    }
  }

}


/**
 * serialize DB Mapped object to JValue
 */
object MapperSerializer extends ObpSerializer[Mapper[_]] {
  /**
   * `call by name` method names those defined in Mapper trait.
   */
  val mapperMethods: Set[String] = classOf[Mapper[_]].getDeclaredMethods
    .filter(it => it.getParameterCount == 0 && !Modifier.isStatic(it.getModifiers))
    .map(it => NameTransformer.decode(it.getName))
    .toSet

  private val memo = new Memo[Class[_], List[java.lang.reflect.Method]]

  // the superclasses, Object included, and every interface of a class
  private def ancestors(clazz: Class[_]): List[Class[_]] = {
    val direct = Option(clazz.getSuperclass).toList ++ clazz.getInterfaces.toList
    (direct ++ direct.flatMap(ancestors)).distinct
  }

  // The methods without a parameter list that a Mapper class writes to override a member of a superclass or trait.
  // The vals and lazy vals that the class gets from a trait are not written in it, though the class holds them.
  private def callByNameMethods(clazz: Class[_]): List[java.lang.reflect.Method] = {
    val inherited = ancestors(clazz).flatMap(_.getDeclaredMethods.toList).filter(_.getParameterCount == 0).map(_.getName).toSet
    val traitVals = clazz.getDeclaredMethods.map(_.getName).collect {
      case name if name.contains("$_setter_$") && name.endsWith("_$eq") =>
        name.substring(name.indexOf("$_setter_$") + "$_setter_$".length, name.length - "_$eq".length)
    }.toSet ++ MixinForwarders.mixedInLazyVals(clazz).asScala
    // a method declared with an empty parameter list, `def isActive(): Boolean`, is not a field
    val emptyParen = EmptyParenMethods.of(clazz).asScala
    JavaReflectUtils.sourceMethods(clazz, keepValAccessors = true)
      .filter(it => it.getParameterCount == 0 && inherited.contains(it.getName) && !traitVals.contains(it.getName) &&
        !emptyParen.contains(NameTransformer.decode(it.getName)) &&
        !mapperMethods.contains(NameTransformer.decode(it.getName)))
  }

  override def serialize(implicit format: Formats): PartialFunction[Any, json.JValue] = {
    case x: Mapper[_] =>
      val methods = memo.memoize(x.getClass)(callByNameMethods(x.getClass))
      // mapper object to Map[String, _]
      val map: Map[String, Any] = methods.map(method => {
        method.setAccessible(true)
        NameTransformer.decode(method.getName) -> method.invoke(x)
      }).toMap
      json.Extraction.decompose(map)
  }
}

// The optional annotation is in optional.java.
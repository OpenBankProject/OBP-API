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

import com.openbankproject.commons.model.enums.{SimpleEnum, SimpleEnumCollection}
import com.openbankproject.commons.model.{JsonFieldReName, ListResult}
import com.openbankproject.commons.util.Functions.Implicits._
import com.openbankproject.commons.util.Functions.Memo
import com.openbankproject.commons.util.{EnumValue, Functions, JsonAble, OBPEnumeration, ReflectUtils, optional}
import net.liftweb.common.Box
import com.openbankproject.commons.util.json
import org.json4s.JsonAST.JValue
import org.json4s.JsonDSL._
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._
import net.liftweb.util.StringHelpers

import java.lang.reflect.{Constructor, Modifier, Parameter}
import scala.reflect.ManifestFactory
import scala.reflect.runtime.{universe => ru}

object JsonSerializers {

  object CustomFormats extends DefaultFormats {
    private val defaultFormats =  org.json4s.DefaultFormats
    // losslessDate/UTC re-exports removed on the json4s 4.x bump: they had no
    // consumers, and 4.x no longer exposes losslessDate on the companion.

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
      JavaMathBigDecimalSerializer ::
      ObpCommonsProductSerializer :: ObpCommonsProductDeserializer :: Nil

  implicit val commonFormats: Formats =  CustomFormats ++ serializers

  val nullTolerateFormats = commonFormats + JNothingSerializer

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

  // ru.typeOf[Long]/[Double]/[Boolean]/... also needs TypeTag synthesis at the call site, which
  // Scala 3 does not implement even for these standard-library types; forType sidesteps it.
  private val longType: ru.Type = ReflectUtils.forType("scala.Long")
  private val intType: ru.Type = ReflectUtils.forType("scala.Int")
  private val shortType: ru.Type = ReflectUtils.forType("scala.Short")
  private val byteType: ru.Type = ReflectUtils.forType("scala.Byte")
  private val doubleType: ru.Type = ReflectUtils.forType("scala.Double")
  private val floatType: ru.Type = ReflectUtils.forType("scala.Float")
  private val booleanType: ru.Type = ReflectUtils.forType("scala.Boolean")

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

        val optionalFields: Map[String, JValue] = getOptionalFields(entityType)
          .map{
            case (name, tp) if(tp <:< longType || tp <:< intType || tp <:< shortType || tp <:< byteType) => (name, JInt(0))
            case (name, tp) if(tp <:< doubleType || tp <:< floatType) => (name, JDouble(0))
            case (name, tp) if(tp <:< booleanType) => (name, JBool(false))
            case (name, _) => (name, JNull)
          }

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
      val ignoreFieldNames = getOptionalFields(x.getClass)
      val renamedJFields = ReflectUtils.getConstructorArgs(x)
        .filter(pair => !ignoreFieldNames.contains(pair._1))
        .map(pair => {
          val paramName = StringHelpers.snakify(pair._1)
          val paramValue = pair._2
          isSomeId(paramValue) match {
            case false => JField(paramName, Extraction.decompose(paramValue))
            case true => {
              val idValue = ReflectUtils.getConstructorArgs(paramValue).head._2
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
    case _ => obj.getClass.getSimpleName.endsWith("Id") && ReflectUtils.getPrimaryConstructor(obj).asMethod.paramLists.headOption.exists(_.size == 1)
  }
  private def isSomeIdType(tp: ru.Type) = tp.typeSymbol.name.toString.endsWith("Id") && ReflectUtils.getConstructorParamInfo(tp).size == 1

  /**
   * extract constructor params those type is some id, and return the field name to the id constructor value name
   * for example:
   * case class Foo(name: String, bankId: BankId(value:String))
   * getSomeIdFieldInfo(typeOf[Foo]) == Map(("bankId" -> "value"))
   * @param clazz to do extract class
   * @return field name to id type single value name
   */
  private def getSomeIdFieldInfo(clazz: Class[_]) = {
    val paramNameToType: Map[String, ru.Type] = ReflectUtils.getConstructorInfo(clazz)
    paramNameToType
      .filter(nameToType => isSomeIdType(nameToType._2))
      .map(nameToType => {
        val (name, paramType) = nameToType
        val singleParamName = ReflectUtils.getConstructorParamInfo(paramType).head._1
        (name, singleParamName)
      }
      )
  }
  // The primary constructor's parameters marked @optional, with their types. The annotation is
  // read through Java reflection (see ReflectUtils.getMemberAnnotations for why), which walks every
  // member of the class, so the answer is kept per class: it runs for every value written or read.
  private val optionalFieldsMemo = new java.util.concurrent.ConcurrentHashMap[Class[_], Map[String, ru.Type]]()

  private def getOptionalFields(clazz: Class[_]): Map[String, ru.Type] =
    optionalFieldsMemo.computeIfAbsent(clazz, readOptionalFields(_))

  private def readOptionalFields(clazz: Class[_]): Map[String, ru.Type] = {
    val optionalNames = ReflectUtils.getMemberAnnotations(clazz, classOf[com.openbankproject.commons.util.optional], inherited = false).map(_._1).toSet
    ReflectUtils.getPrimaryConstructor(ReflectUtils.classToSymbol(clazz).toType)
      .paramLists.headOption.getOrElse(Nil)
      .filter(param => optionalNames.contains(param.name.decodedName.toString.trim))
      .map(it => (it.name.toString, it.info))
      .toMap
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
 * Serializes an obp-commons case class from the values of its primary constructor's parameters.
 *
 * The parameters come from ReflectUtils.getPrimaryConstructor, which picks the constructor whose
 * parameters are the class's own fields. A case class with an auxiliary constructor, such as
 * BankCommons, therefore always serializes the same set of fields, whichever constructor the JVM
 * happens to list first. ObpCommonsProductDeserializer below reads the same constructor back.
 *
 * Scoped to the com.openbankproject.commons package, where the case classes that cross the
 * connector boundary live.
 */
object ObpCommonsProductSerializer extends ObpSerializer[Product] {
  private val ObpCommonsPackagePrefix = "com.openbankproject.commons."

  // A class's constructor parameter names are fixed once the class is, so they are read once per
  // class rather than on every value serialized.
  private val paramNamesMemo = new Memo[Class[_], List[String]]

  override def serialize(implicit format: Formats): PartialFunction[Any, json.JValue] = {
    case x: Product if x.getClass.getName.startsWith(ObpCommonsPackagePrefix) =>
      val paramNames = paramNamesMemo.memoize(x.getClass) {
        // getPrimaryConstructorParams gives an object no parameters, so it is written as {}.
        ReflectUtils.getPrimaryConstructorParams(ReflectUtils.classToType(x.getClass)).map(_.name.toString)
      }
      json.Extraction.decompose(ReflectUtils.getCallByNameValues(x, paramNames: _*))
  }
}

/**
 * Builds an obp-commons case class from JSON, allowing for the parameters marked @optional.
 *
 * A few obp-commons fields may be missing from the JSON although their type is not an Option, for
 * example BankCommons.swiftBic: String. They are marked @optional
 * (com.openbankproject.commons.util.optional), and get null when they are missing. Every other
 * parameter is extracted by json4s itself, through the same Formats, with the type json4s reads
 * from the class's TASTy. So a type argument that the class file erases, as in Option[Boolean] or
 * Option[Int], keeps its real type, and a parameter missing from the JSON fails extraction exactly
 * as json4s would fail it: an incoming request body that leaves out a required field must be
 * rejected with 400 InvalidJsonFormat rather than build an instance holding null.
 *
 * The constructor used is the primary one, the one ObpCommonsProductSerializer writes.
 */
object ObpCommonsProductDeserializer extends ObpDeSerializer[AnyRef] {
  import org.json4s.reflect.{ClassDescriptor, ConstructorDescriptor, Reflector, SingletonDescriptor}

  private val ObpCommonsPackagePrefix = "com.openbankproject.commons."
  private val enumValueClass = classOf[EnumValue]

  override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), AnyRef] = {
    case (TypeInfo(clazz, _), jObject: JObject)
        if !Modifier.isAbstract(clazz.getModifiers)
        && clazz.getName.startsWith(ObpCommonsPackagePrefix)
        && classOf[Product].isAssignableFrom(clazz)
        && !enumValueClass.isAssignableFrom(clazz)
        // A case object has no constructor to call; json4s's own extraction handles it.
        && !classOf[scala.deriving.Mirror.Singleton].isAssignableFrom(clazz)
        && ReflectUtils.isCaseClass(clazz) =>
      buildInstance(clazz, jObject)
  }

  private case class ConstructorInfo(constructor: ConstructorDescriptor,
                                     companion: Option[SingletonDescriptor],
                                     optionalNames: Set[String])

  // The constructor and the names of its @optional parameters are fixed once the class is, so they
  // are worked out once per class.
  private val constructorInfoMemo = new Memo[Class[_], ConstructorInfo]

  private def constructorInfo(clazz: Class[_])(implicit format: Formats): ConstructorInfo =
    constructorInfoMemo.memoize(clazz) {
      val descriptor = Reflector.describeWithFormats(org.json4s.reflect.scalaTypeDescribable(Reflector.scalaTypeOf(clazz)))
        .asInstanceOf[ClassDescriptor]
      val primaryNames = ReflectUtils.getPrimaryConstructor(ReflectUtils.classToType(clazz))
        .paramLists.headOption.getOrElse(Nil).map(_.name.decodedName.toString.trim)
      val constructor = descriptor.constructors.find(_.params.map(_.name) == primaryNames)
        .getOrElse(descriptor.constructors.maxBy(_.params.size))
      // Read through Java reflection: see ReflectUtils.getMemberAnnotations for why.
      val optionalNames = ReflectUtils.getMemberAnnotations(clazz, classOf[optional], inherited = false).map(_._1).toSet
      ConstructorInfo(constructor, descriptor.companion, optionalNames)
    }

  private def buildInstance(clazz: Class[_], jObject: JObject)(implicit format: Formats): AnyRef = {
    val info = constructorInfo(clazz)
    val args: Seq[AnyRef] = info.constructor.params.map { param =>
      val jv = jObject \ param.name
      val value =
        if (jv == JNothing && info.optionalNames.contains(param.name)) null
        else json.Extraction.extract(jv, param.argType)
      value.asInstanceOf[AnyRef]
    }
    info.constructor.constructor.invoke(info.companion, args).asInstanceOf[AnyRef]
  }
}

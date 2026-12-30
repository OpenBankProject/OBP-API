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

import org.json4s._
import java.util.Objects
import scala.jdk.CollectionConverters._

import com.openbankproject.commons.util.ApiVersion.allVersion
import org.json4s.JsonAST.{JArray, JField, JNothing, JNull, JObject, JString}

import java.lang.reflect.{GenericArrayType, ParameterizedType, TypeVariable, WildcardType, Type => JavaType}

import scala.jdk.CollectionConverters._
import scala.reflect.NameTransformer
import Functions.Implicits._
import org.json4s.{Formats, JValue}
import org.json4s.JsonDSL._

// The OBPRequired annotation is in OBPRequired.java.


sealed class RequiredFields
/**
 * cooperate with RequiredInfo to deal with generate swagger doc and json serialization problem (show wrong structure of json)
 * field `data.bankId`: it is special identifier name that just for ResourceDoc definitions
 */
object FieldNameApiVersions extends RequiredFields with JsonAble {
  val `data.bankId`: List[String] = List(ApiVersion.v2_2_0.toString, ApiVersion.v3_1_0.toString)

  // Signature uses the json.* aliases, not org.json4s directly - see ApiVersion.scala's toJValue
  // override for why (a ScalaSig-pickled signature naming org.json4s.JsonAST.JValue directly
  // becomes unreadable once json4s-native_2.13 is off obp-api's classpath).
  override def toJValue(implicit format: json.Formats): json.JObject = "data.bankId" -> JArray(this.`data.bankId`.map(JString(_)))
}

/**
 * cooperate with RequiredInfo to deal with generate swagger doc and json serialization problem (show wrong structure of json)
 * @param requiredArgs
 */
case class RequiredInfo(requiredArgs: Seq[RequiredArgs]) extends RequiredFields with JsonAble {

  override def toJValue(implicit format: json.Formats): json.JObject = {
    val jFields = requiredArgs
        .toList
        .map(info => JField(
                      info.fieldPath,
                      JArray(info.apiVersions.map(JString(_)))
                    )
        )
    JObject(jFields)
  }

  /**
   * extract given type instance from JValue, and do validation according the ApiVersion.
   * if all required fields fulfill, return extracted value, or return missing field names.
   * @param jValue
   * @param apiVersion
   * @param formats
   * @param mf
   * @tparam T
   * @return Right if validation passed, Left if validation fail
   */
  def validateAndExtract[T](jValue: JValue, apiVersion: ApiVersion)(implicit formats: Formats, mf: scala.reflect.Manifest[T]): Either[List[String], T] = {
    def isEmpty(jv: JValue) = jv == null || jv == JNothing || jv == JNull

    val noValuePath = scala.collection.mutable.ListBuffer[String]()
    val map = scala.collection.mutable.Map[String, JValue]()
    for {
        arg <- this.requiredArgs
        if arg.isNeedValidate(apiVersion)
        fieldPath = arg.fieldPath
        fieldPathParts = fieldPath.split('.')
        scannedPath <- fieldPathParts.tail.scan(fieldPathParts.head)((pre, cur) => s"$pre.$cur") //e.g: Array("data", "data.user", "data.user.name")
    } {
      val (prePathOption, currentPath) = splitPath(scannedPath)
      val prePathValue = prePathOption match {
        case Some(prePath) => map(prePath)
        case None => jValue
      }

      val scannedPathValue: JValue = prePathValue match {
          case JArray(arr) => {
            val (jArrayList, jValueList) = arr.classify(_.isInstanceOf[JArray])
            val newArr: List[JValue] = jArrayList.flatMap(_.asInstanceOf[JArray].arr) :: jValueList

            val noEmpties = newArr.filterNot(isEmpty)
            JArray(noEmpties) \ currentPath
          }
          case any => any \ currentPath // JObject | JNothing | JNull | JString...  all can't navigate sub path
        }

      map(scannedPath) = scannedPathValue

      // if fieldPath corresponding value is empty, add to result.
      if(scannedPath == fieldPath) {
        if(prePathValue != JNothing && prePathValue != JNull) {
          (prePathValue, scannedPathValue) match {
            case (_: JObject, JNothing | JNull) => noValuePath += fieldPath
            case (JArray(arr), JNothing | JNull) if arr.exists(it => it != JNothing && it != JNull) => noValuePath += fieldPath
            case (JArray(_), JArray(arr)) if arr.filter(isEmpty).nonEmpty  => noValuePath += fieldPath
            case _ =>  () // do nothing
          }
        }
      }

    }

    if(noValuePath.isEmpty) {
      Right(jValue.extract[T])
    } else {
      Left(noValuePath.toList)
    }
  }

  def validate[T](entity: T, apiVersion: ApiVersion): Either[List[String], T] = {

    val noValuePath = scala.collection.mutable.ListBuffer[String]()
    val map = scala.collection.mutable.Map[String, Any]()
    for {
        arg <- this.requiredArgs
        if arg.isNeedValidate(apiVersion)
        fieldPath = arg.fieldPath
        fieldPathParts = fieldPath.split('.')
        scannedPath <- fieldPathParts.tail.scan(fieldPathParts.head)((pre, cur) => s"$pre.$cur") //e.g: Array("data", "data.user", "data.user.name")
    } {
      val (prePathOption, currentPath) = splitPath(scannedPath)
      val prePathValue = prePathOption match {
        case Some(prePath) => map(prePath)
        case None => flatten(entity)
      }

      val scannedPathValue: Any = prePathValue match {
          case null => null
          case arr: Array[_] => arr.filterNot(null == _)
            .map(ele => JavaReflectUtils.getFieldValue(ele.asInstanceOf[AnyRef], currentPath))
          case any: AnyRef => JavaReflectUtils.getFieldValue(any, currentPath)
        }

      map(scannedPath) = flatten(scannedPathValue)

      // if fieldPath corresponding value is empty, add to result.
      if(scannedPath == fieldPath) {
        if(prePathValue != JNull) {
          (prePathValue, scannedPathValue) match {
            case (_: Array[_], arr: Array[_]) if arr.exists(null == _) => noValuePath += fieldPath
            case (_: AnyRef, null) => noValuePath += fieldPath
            case _ =>  () // do nothing
          }
        }
      }

    }

    if(noValuePath.isEmpty) {
      Right(entity)
    } else {
      Left(noValuePath.toList)
    }
  }

  /**
   * when parameter is Array or collection, do deep flatten; when it is other type, return itself
   * @param any
   * @return
   */
  private def flatten(any: Any): Any = any match {
    case a:Array[_] => Functions.deepFlatten(a)
    // Iterable in place of GenTraversableOnce, which 2.13 removes; every collection reached here
    // is one. It also absorbed the ArrayBuffer arm that used to sit above: ArrayBuffer is an
    // Iterable, and the two arms had the same body, so only this one could ever run.
    case coll: Iterable[_] => Functions.deepFlatten(coll.toArray[Any])
    case _ => any
  }

  /**
   * "data.user.name" => ("data.user", "name")
   * @param str full path
   * @return previous path and last path
   */
  private def splitPath(str: String): (Option[String], String) = {
    val lastPointIndex = str.lastIndexOf('.')
    if(lastPointIndex != -1)
      (Some(str.substring(0, lastPointIndex)), str.substring(lastPointIndex + 1))
    else (None, str)
  }
}

case class RequiredArgs(fieldPath:String, include: Array[ApiVersion],
                        exclude: Array[ApiVersion] = Array.empty) extends JsonAble {
  {
    val includeAll = include.contains(allVersion)
    val excludeAll = exclude.contains(allVersion)
    val excludeSome = exclude.filterNot(allVersion == _).nonEmpty

    def assertNot(assertion: Boolean, message: => Any) = assert(!assertion, message)

    assertNot(includeAll && include.size > 1, s"OBPRequired's include have $allVersion, it should not have other ApiVersion values.")
    assertNot(excludeAll, s"OBPRequired's should not exclude $allVersion.")

    assertNot(!includeAll && excludeSome, s"OBPRequired's when exclude have values, include must be $allVersion.")
    assertNot(include.isEmpty && exclude.isEmpty, s"OBPRequired's should not both include and exclude are empty.")
  }

  def isNeedValidate(version: ApiVersion): Boolean = {
    if(include.contains(allVersion)) {
      !exclude.contains(version)
    } else {
      include.contains(version)
    }
  }

  // only the follow pattern are valid: [allVersion], [v3_0_0, v4_1_0], [-v3_0_0, -v4_1_0]
  override def toString: String = (include, exclude) match {
    case (_, Array()) => fieldPath + ": "+ include.mkString("[", ", ", "]")
    case (_, ex) if ex.nonEmpty => fieldPath + ": "+ exclude.mkString("[-", ", -", "]")
  }

  override def equals(obj: Any): Boolean = obj match {
    case RequiredArgs(path, inc, exc) => Objects.equals(fieldPath, path) && include.sameElements(inc) && exclude.sameElements(exc)
    case _ => false
  }
  override def toJValue(implicit format: json.Formats): json.JArray = toJson

  private val toJson: JArray = (include, exclude) match {
    case (_, Array()) =>
      val includeList = include.toList.map(_.toString).map(JString(_))
      JArray(includeList)
    case _ =>
      val excludeList = include.toList.map("-" + _.toString).map(JString(_))
      JArray(excludeList)
  }
  val apiVersions: List[String] = (include, exclude) match {
    case (_, Array()) => include.toList.map(_.toString)
    case _ => exclude.toList.map("-" + _.toString)
  }
}

object RequiredFieldValidation {
  val OBP_REQUIRED_NAME = classOf[OBPRequired].getSimpleName()

  // A version as OBPRequired names it: "allVersion", or a fully qualified version such as
  // "OBPv3.0.0". Reading allVersion has initialised ApiVersion, so its versions are registered.
  private def toApiVersions(names: Array[String]): Array[ApiVersion] = names.map { name =>
    if (name == allVersion.toString) allVersion
    else ApiVersion.allScannedApiVersion.asScala.find(_.fullyQualifiedVersion == name).getOrElse(
      throw new IllegalArgumentException(
        s"$OBP_REQUIRED_NAME names an unknown API version: $name. Give a fully qualified version, such as OBPv3.0.0, or allVersion."))
  }

  private def sourceName(name: String): String = NameTransformer.decode(name).trim

  // The superclasses and interfaces of a class, nearest first, without Object.
  private def ancestors(clazz: Class[_]): List[Class[_]] = {
    val direct = (Option(clazz.getSuperclass).toList ++ clazz.getInterfaces.toList).filterNot(_ == classOf[Object])
    (direct ++ direct.flatMap(ancestors)).distinct
  }

  // The constructors of a class, the primary one first.
  private def constructors(clazz: Class[_]): List[java.lang.reflect.Constructor[_]] = {
    val primary = JavaReflectUtils.primaryConstructor(clazz)
    // Java gives constructors in no fixed order, so the others are sorted, those with most parameters first.
    primary.toList ++ clazz.getDeclaredConstructors.toList.filterNot(it => primary.contains(it)).sortBy(-_.getParameterCount)
  }

  /**
   * The members of a class that carry OBPRequired. These are the parameters of its constructors,
   * its fields and its methods without parameters. Then come those of its superclasses and interfaces.
   * When a member is annotated more than once, the annotation nearest the class is used.
   * @param clazz the class to read
   * @return the field name and versions of each annotated member
   */
  def getAnnotations(clazz: Class[_]): Iterable[RequiredArgs] = {
    def annotated(name: String, element: java.lang.reflect.AnnotatedElement): Option[(String, OBPRequired)] =
      Option(element.getAnnotation(classOf[OBPRequired])).map(sourceName(name) -> _)

    def declaredMembers(c: Class[_]): List[(String, OBPRequired)] =
      c.getDeclaredFields.toList.flatMap(field => annotated(field.getName, field)) ++
        c.getDeclaredMethods.toList.filter(_.getParameterCount == 0).flatMap(method => annotated(method.getName, method))

    val constructorParameters = constructors(clazz)
      .flatMap(_.getParameters.toList)
      .flatMap(parameter => annotated(parameter.getName, parameter))

    (constructorParameters ++ declaredMembers(clazz) ++ ancestors(clazz).flatMap(declaredMembers))
      .distinctBy(_._1)
      .map { case (fieldName, required) =>
        RequiredArgs(fieldName, toApiVersions(required.value), toApiVersions(required.exclude))
      }
  }

  // The class a value of this type holds, taking the first type argument at each level, so
  // List[Option[Bank]] gives Bank and Array[Bank] gives Bank.
  // `seen` holds the type variables already looked through: the bound of T in `T <: Comparable[T]` is T again.
  private def nestFirstTypeArg(tp: JavaType, seen: Set[JavaType] = Set.empty): Option[Class[_]] = tp match {
    case parameterized: ParameterizedType => parameterized.getActualTypeArguments.headOption.flatMap(nestFirstTypeArg(_, seen))
    case array: GenericArrayType => nestFirstTypeArg(array.getGenericComponentType, seen)
    case clazz: Class[_] if clazz.isArray => nestFirstTypeArg(clazz.getComponentType, seen)
    case clazz: Class[_] => Some(clazz)
    case wildcard: WildcardType => wildcard.getUpperBounds.headOption.flatMap(nestFirstTypeArg(_, seen))
    case variable: TypeVariable[_] if seen.contains(variable) => None
    case variable: TypeVariable[_] => variable.getBounds.headOption.flatMap(nestFirstTypeArg(_, seen + variable))
    case _ => None
  }

  // The name and type of each value a class holds: its fields and those of its superclasses,
  // and the parameters of its primary constructor. A constructor parameter the class body never
  // uses compiles to no field, but it is still part of the class.
  private def memberTypes(clazz: Class[_]): List[(String, Class[_])] = {
    val fields = (clazz :: ancestors(clazz)).flatMap(_.getDeclaredFields.toList)
      .filterNot(field => java.lang.reflect.Modifier.isStatic(field.getModifiers) || field.isSynthetic)
      .map(field => sourceName(field.getName) -> field.getGenericType)
    val parameters = constructors(clazz).headOption.toList
      .flatMap(_.getParameters.toList)
      .filter(_.isNamePresent)
      .map(parameter => sourceName(parameter.getName) -> parameter.getParameterizedType)
    (fields ++ parameters)
      .filterNot(_._1.contains('$'))
      .flatMap { case (name, tp) => nestFirstTypeArg(tp).map(name -> _) }
  }

  def getAllNestedRequiredInfo(clazz: Class[_],
                               predicate: Class[_] => Boolean = Functions.isOBPClass,
                               fieldName: String = null
  ): Seq[RequiredArgs] = nestedRequiredInfo(clazz, predicate, fieldName, Set.empty)

  // `path` holds the classes already being walked above this one. A class that holds a value of
  // its own class, such as a Lift Mapper field typed MappedDateTime[Owner], is not walked again.
  private def nestedRequiredInfo(clazz: Class[_],
                                 predicate: Class[_] => Boolean,
                                 fieldName: String,
                                 path: Set[Class[_]]
  ): Seq[RequiredArgs] = {

    if(!predicate(clazz) || path.contains(clazz)) {
      return Nil
    }

    val fieldToRequiredInfo: Iterable[RequiredArgs] = getAnnotations(clazz)

    // current type's fields full path to RequiredInfo
    val currentPathToRequiredInfo = fieldName match {
      case null => fieldToRequiredInfo
      case _ => fieldToRequiredInfo.map(it=> it.copy(fieldPath = s"$fieldName.${it.fieldPath}"))
    }

    // find all sub fields RequiredInfo
    val subPathToRequiredInfo: Iterable[RequiredArgs] = memberTypes(clazz)
      .collect({case tuple @(_, fieldType) if predicate(fieldType) => tuple})
      .distinctBy(_._1)
      .flatMap(pair => {
        val (memberName, memberType) = pair
        val subFieldName = if(fieldName == null) memberName else s"$fieldName.$memberName"
        nestedRequiredInfo(memberType, predicate, subFieldName, path + clazz)
      })

    (currentPathToRequiredInfo ++ subPathToRequiredInfo).toSeq.sortBy(_.fieldPath)
  }

  def getRequiredInfo(clazz: Class[_], predicate: Class[_] => Boolean = Functions.isOBPClass): RequiredInfo = {
    val requiredArgs = RequiredFieldValidation.getAllNestedRequiredInfo(clazz, predicate)
    RequiredInfo(requiredArgs)
  }
}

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

import java.lang.invoke.MethodType
import java.lang.reflect.{Constructor, Field, Method, Modifier, Parameter}

import net.liftweb.common.{Box, Empty, Full}

import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.Future
import scala.jdk.CollectionConverters._
import scala.reflect.{ClassTag, NameTransformer, classTag}
import scala.util.Success

/**
 * Reflection helpers that use only Java reflection and the JDK class-file API.
 *
 * They do the work of some ReflectUtils methods that use scala-reflect, which
 * Scala 3 does not have. They rely on how scalac lays out a class. A val, lazy
 * val or var is a field with an accessor method of the same name. The names
 * the compiler adds itself contain a '$'.
 */
object JavaReflectUtils {

  private val OBP_TYPE_REGEX = """^(com\.openbankproject\.commons\.|code\.).+""".r

  /** Whether the class of `any` is an OBP class, by its package. */
  def isObpObject(any: Any): Boolean = any != null && OBP_TYPE_REGEX.findFirstIn(any.getClass.getName).isDefined

  /** The class and its superclasses, up to but not including Object. */
  private def classChain(clazz: Class[_]): List[Class[_]] =
    Iterator.iterate[Class[_]](clazz)(_.getSuperclass)
      .takeWhile(it => it != null && it != classOf[Object])
      .toList

  /**
   * The fields that hold the vals and vars declared in the source, and the lazy vals of Scala 2.
   * scalac makes the fields of a top-level object static, so static fields count when the class is
   * an object's class, the one with a MODULE$ field. Scala 3 keeps a nested object of an object in a
   * field of its own, which is not a val. A lazy val of Scala 3 is a field "name$lzy1" that holds a
   * marker until the value is computed; lazyAccessors finds those.
   */
  private def sourceFields(clazz: Class[_]): List[Field] = {
    val fields = clazz.getDeclaredFields.toList
    val isObject = isObjectClass(clazz)
    fields.filterNot { field =>
      (Modifier.isStatic(field.getModifiers) && !isObject) || field.isSynthetic || isGeneratedName(sourceName(field.getName)) ||
        isObjectClass(field.getType)
    }
  }

  /** Whether a class is the class of an object: it has a static MODULE$ field. */
  private def isObjectClass(clazz: Class[_]): Boolean =
    !clazz.isPrimitive && !clazz.isArray &&
      clazz.getDeclaredFields.exists(it => it.getName == "MODULE$" && Modifier.isStatic(it.getModifiers))

  // Scala 2 computes a lazy val in a method "name$lzycompute", Scala 3 in "name$lzyINIT1".
  private val LazyInitializer = """(.+)\$(?:lzycompute|lzyINIT\d+)""".r

  /**
   * The lazy vals declared in a class, with the accessors that compute them, by source name.
   * Nested objects, which Scala 3 also computes lazily in a class, are left out.
   */
  private def lazyAccessors(clazz: Class[_]): List[(String, Method)] = {
    val methods = accessors(clazz)
    clazz.getDeclaredMethods.toList.map(_.getName).collect { case LazyInitializer(name) => name }.distinct
      .flatMap(name => methods.get(name))
      .filterNot(method => isObjectClass(method.getReturnType))
      .map(method => sourceName(method.getName) -> method)
  }

  // The names scalac makes up, such as bitmap$0, MODULE$ and $outer. A val written as `$schema` keeps its name.
  private def isGeneratedName(name: String): Boolean = name == "$outer" || name.indexOf('$', 1) >= 0

  /**
   * The name as written in the source. scalac encodes characters that are not
   * allowed in a JVM name, so `data.bankIdExample` becomes data$u002EbankIdExample.
   */
  private def sourceName(name: String): String = NameTransformer.decode(name)

  /**
   * The fields of the class and its superclasses by name. Where a subclass and
   * a superclass both have a field of the same name, the subclass's is kept.
   */
  private def sourceFieldsByName(clazz: Class[_]): Map[String, Field] =
    classChain(clazz).reverse.flatMap(sourceFields).map(it => sourceName(it.getName) -> it).toMap

  /** The methods of a class that take no arguments, by name. */
  private def accessors(clazz: Class[_]): Map[String, Method] =
    clazz.getDeclaredMethods.toList
      .filter(method => method.getParameterCount == 0 && !method.isBridge)
      .map(method => method.getName -> method)
      .toMap

  /**
   * The value of a val, lazy val or var. A lazy val's field is empty until its
   * accessor has run, so the accessor is called when there is one.
   */
  private def readValue(obj: AnyRef, field: Field, accessorsOfClass: Class[_] => Map[String, Method]): Any = {
    accessorsOfClass(field.getDeclaringClass).get(field.getName) match {
      case Some(method) =>
        method.setAccessible(true)
        method.invoke(obj)
      case None =>
        field.setAccessible(true)
        field.get(obj)
    }
  }

  /**
   * The vals, lazy vals and vars of `obj` whose declared type is T or a subtype of T,
   * by name. They may be declared in its class or inherited. Lazy vals are evaluated.
   */
  def valuesOfType[T: ClassTag](obj: AnyRef): Map[String, T] = {
    val wanted = classTag[T].runtimeClass
    val accessorsOfClass = scala.collection.mutable.Map.empty[Class[_], Map[String, Method]]
    val fromFields = sourceFieldsByName(obj.getClass).collect {
      case (name, field) if wanted.isAssignableFrom(field.getType) =>
        name -> readValue(obj, field, clazz => accessorsOfClass.getOrElseUpdate(clazz, accessors(clazz))).asInstanceOf[T]
    }
    // a Scala 3 lazy val has no field of its own type; its accessor tells the type
    val fromLazyAccessors = lazyAccessorsByName(obj.getClass).collect {
      case (name, method) if !fromFields.contains(name) && wanted.isAssignableFrom(method.getReturnType) =>
        method.setAccessible(true)
        name -> method.invoke(obj).asInstanceOf[T]
    }
    fromFields ++ fromLazyAccessors
  }

  /** The lazy vals of a class and its superclasses, by name; a subclass's are kept over a superclass's. */
  private def lazyAccessorsByName(clazz: Class[_]): Map[String, Method] =
    classChain(clazz).reverse.flatMap(lazyAccessors).toMap

  /**
   * The vals and vars declared in the class of `obj` itself, by name. Lazy vals
   * and anything inherited are left out, and lazy vals are not evaluated.
   */
  def declaredValValues(obj: AnyRef): Map[String, Any] = {
    val clazz = obj.getClass
    val methodNames = clazz.getDeclaredMethods.map(_.getName)
    val lazyNames = methodNames.collect {
      case name if name.endsWith("$lzycompute") => name.stripSuffix("$lzycompute")
    }.toSet
    // A val or var of a trait is a field of the class too. The Scala signature tells which ones the class writes
    // itself. Without a signature, a trait's val is known by the "...$_setter_$name_$eq" method scalac gives it.
    val declared = ScalaSource.declaredMembers(clazz)
    def isFromTrait(field: Field) = declared match {
      case Some(names) => !names.contains(field.getName) && !names.contains(sourceName(field.getName))
      case None => methodNames.exists(_.endsWith("$_setter_$" + field.getName + "_$eq"))
    }
    sourceFields(clazz)
      .filterNot(field => lazyNames.contains(field.getName) || isFromTrait(field))
      .map { field =>
        field.setAccessible(true)
        sourceName(field.getName) -> field.get(obj)
      }
      .toMap
  }

  /**
   * The vals and vars declared in the class of `obj`, as declaredValValues gives them, and the
   * lazy vals of the class, its superclasses and its traits, evaluated. The vals and vars of a
   * superclass or a trait are private to it, so they are left out. The members named in `except`
   * are neither read nor evaluated: a lazy val that calls this on its own object must name itself.
   */
  def fieldValues(obj: AnyRef, except: Set[String] = Set.empty): Map[String, Any] = {
    val lazyVals = classChain(obj.getClass).flatMap(lazyAccessors).filterNot(it => except.contains(it._1)).map { case (name, accessor) =>
      accessor.setAccessible(true)
      name -> accessor.invoke(obj)
    }
    declaredValValues(obj).filterNot(it => except.contains(it._1)) ++ lazyVals
  }

  /**
   * The value `obj` holds under a name. It is a val, lazy val or var of its class or
   * a superclass. Failing that, it is a method without parameters, such as a def of a trait.
   */
  def getFieldValue(obj: AnyRef, fieldName: String): Any =
    sourceFieldsByName(obj.getClass).get(fieldName) match {
      case Some(field) => readValue(obj, field, accessors)
      case None =>
        val method = obj.getClass.getMethods.find(it => it.getParameterCount == 0 && sourceName(it.getName) == fieldName)
          .getOrElse(throw new IllegalArgumentException(s"${obj.getClass.getName} has no field '$fieldName'"))
        method.setAccessible(true)
        method.invoke(obj)
    }

  /** Sets the field `fieldName` of `obj`, even if it holds a val. */
  def setField(obj: AnyRef, fieldName: String, fieldValue: Any): Unit = {
    val field = sourceFieldsByName(obj.getClass)
      .getOrElse(fieldName, throw new IllegalArgumentException(s"${obj.getClass.getName} has no field '$fieldName'"))
    field.setAccessible(true)
    field.set(obj, fieldValue)
  }

  /**
   * The methods written in the source of `clazz`, as sourceMethods gives them, with the accessors
   * of the vals, lazy vals and vars written in it. The class also holds those it gets from a
   * trait, but they are not written in it, so they are left out. The Scala signature of the class
   * tells the two apart. Without a signature, a trait val is known by its "..$_setter_$name_$eq"
   * method, and a trait lazy val by being computed by the trait (see MixinForwarders.mixedInLazyVals).
   */
  def sourceMethodsAndVals(clazz: Class[_]): List[Method] = {
    val methods = sourceMethods(clazz, keepValAccessors = true)
    ScalaSource.declaredMembers(clazz) match {
      case Some(declared) => methods.filter(it => declared.contains(it.getName) || declared.contains(sourceName(it.getName)))
      case None =>
        val setterMarker = "$_setter_$"
        val traitVals = clazz.getDeclaredMethods.map(_.getName).collect {
          case name if name.contains(setterMarker) && name.endsWith("_$eq") =>
            name.substring(name.indexOf(setterMarker) + setterMarker.length, name.length - "_$eq".length)
        }.toSet ++ ScalaSource.mixedInLazyVals(clazz)
        methods.filterNot(it => traitVals.contains(it.getName))
    }
  }

  /** Whether a class is a case class or a case object: scalac writes productArity in its class. */
  def isCaseClass(clazz: Class[_]): Boolean =
    classOf[Product].isAssignableFrom(clazz) &&
      clazz.getDeclaredMethods.exists(it => it.getName == "productArity" && it.getParameterCount == 0)

  /**
   * Turns a value into plain data. Some, Full and Success give their content, and None and Empty
   * give null. Collections are turned item by item. An object of an OBP class that is not a case
   * class gives a map from its public members without parameters to their values. For example:
   * {{{
   * class Foo { def foo: String = "hello" }
   * toValueObject(List(new Foo)) == List(Map("foo" -> "hello"))
   * }}}
   */
  def toValueObject(t: Any): Any = {
    t match {
      case null => null
      case v: org.json4s.JValue => v
      case Some(v) => toValueObject(v)
      case Full(v) => toValueObject(v)
      case None | Empty => null
      case v: net.liftweb.common.Failure => v
      case Left(v) => Left(toValueObject(v))
      case v: Right[_, _] => v.map(toValueObject)
      case v: Success[_] => v.map(toValueObject)
      case scala.util.Failure(v) => v
      case it: Iterable[_] => it.map(toValueObject)
      case array: Array[_] => array.map(toValueObject)
      case v if isCaseClass(v.getClass) => v
      case obpObj: AnyRef if ReflectUtils.isObpObject(obpObj) =>
        val clazz = obpObj.getClass
        sourceMethodsAndVals(clazz)
          .filter(it => it.getParameterCount == 0 && Modifier.isPublic(it.getModifiers) &&
            it.getName != "getSingleton" && !ScalaSource.isNonPublicMethod(clazz, sourceName(it.getName), 0))
          .map { method =>
            method.setAccessible(true)
            var value = method.invoke(obpObj)
            if (value != null && value.getClass.getName.matches("(com.openbankproject.commons|code).*") && !isCaseClass(value.getClass)) {
              value = toValueObject(value)
            }
            sourceName(method.getName) -> value
          }
          .toMap
      case x => x
    }
  }

  /**
   * Builds an instance of `clazz` from `t`, an instance of a sibling class. Each constructor
   * parameter of `clazz` takes the value of the member of the same name in t's class.
   * When t's class has no such member, the parameter takes the value of t's `attributes`.
   * If `t` already is an instance of `clazz`, it is returned as it is, and so is null. For example:
   * {{{
   * trait Base { def value: String }
   * class SomeImp extends Base { override def value: String = "some value" }
   * case class BaseCommons(value: String) extends Base
   * toOther(new SomeImp(), classOf[BaseCommons]) == BaseCommons("some value")
   * }}}
   */
  def toOther[T](t: Any, clazz: Class[T]): T = {
    if (t == null || clazz.isInstance(t)) {
      return t.asInstanceOf[T]
    }
    if (clazz.isInterface || Modifier.isAbstract(clazz.getModifiers)) {
      throw new IllegalArgumentException(s"expected type is abstract: ${clazz.getName}")
    }
    val members = sourceMethodsAndVals(t.getClass).filter(_.getParameterCount == 0)
    val values = primaryConstructorParameters(clazz).map { param =>
      val member = members.find(it => sourceName(it.getName) == param.getName)
        .getOrElse(t.getClass.getMethod("attributes"))
      member.setAccessible(true)
      member.invoke(t)
    }
    val constructor = primaryConstructor(clazz).get
    constructor.setAccessible(true)
    constructor.newInstance(values.map(_.asInstanceOf[AnyRef]): _*).asInstanceOf[T]
  }

  // the conversions the Converter of a commons class makes implicit
  def toSibling[T, D](implicit ev: D => T, tag: ClassTag[D]): T => D = (t: T) => toOther(t, classOfTag(tag))
  def toSiblings[T, D](implicit ev: D => T, tag: ClassTag[D]): List[T] => List[D] = _.map(toSibling[T, D])
  def toSiblingBox[T, D](implicit ev: D => T, tag: ClassTag[D]): Box[T] => Box[D] = _.map(toSibling[T, D])
  def toSiblingsBox[T, D](implicit ev: D => T, tag: ClassTag[D]): Box[List[T]] => Box[List[D]] = _.map(toSiblings[T, D])
  def toSiblingOption[T, D](implicit ev: D => T, tag: ClassTag[D]): Option[T] => Option[D] = _.map(toSibling[T, D])
  def toSiblingsOption[T, D](implicit ev: D => T, tag: ClassTag[D]): Option[List[T]] => Option[List[D]] = _.map(toSiblings[T, D])

  private def classOfTag[D](tag: ClassTag[D]): Class[D] = tag.runtimeClass.asInstanceOf[Class[D]]

  /**
   * The primary constructor of a class: the first constructor its source declares, as ScalaSource
   * reads it. A class without Scala information, such as a Java class, gives the constructor with
   * the most parameters. A trait has none.
   */
  def primaryConstructor(clazz: Class[_]): Option[Constructor[_]] = clazz.getDeclaredConstructors.toList match {
    case constructors @ (_ :: _ :: _) =>
      ScalaSource.constructors(clazz).flatMap(_.headOption)
        .flatMap(lists => constructorWithParameters(constructors, lists.flatten.map(_.name)))
        .orElse(constructors.sortBy(-_.getParameterCount).headOption)
    // Most classes have one constructor, and then there is nothing to look up.
    case constructors => constructors.headOption
  }

  /**
   * The constructor whose parameters have these names, as the bytecode writes them. The reference to the enclosing
   * instance that the constructor of an inner class takes first is not counted. When no constructor has these names,
   * for example because the names are not in the bytecode, the first one with as many parameters is taken.
   */
  def constructorWithParameters(constructors: List[Constructor[_]], names: List[String]): Option[Constructor[_]] = {
    def parameters(constructor: Constructor[_]) = constructor.getParameters.toList.filterNot(_.getName == "$outer")
    val sameSize = constructors.filter(parameters(_).size == names.size)
    sameSize.find(it => parameters(it).forall(_.isNamePresent) && parameters(it).map(_.getName) == names)
      .orElse(sameSize.headOption)
  }

  /**
   * The parameters of the primary constructor, without the reference to the
   * enclosing instance that the constructor of an inner class takes first.
   */
  def primaryConstructorParameters(clazz: Class[_]): List[Parameter] =
    primaryConstructor(clazz).toList.flatMap(_.getParameters.toList).filterNot(_.getName == "$outer")

  /**
   * The constructor parameter names of `obj` with their values, in constructor
   * order. A case class gives them directly; for any other class the
   * constructor with the most parameters that all have a field is used.
   */
  def constructorArgs(obj: AnyRef): List[(String, Any)] = obj match {
    case product: Product =>
      product.productElementNames.zip(product.productIterator).toList
    case _ =>
      val clazz = obj.getClass
      val fields = sourceFieldsByName(clazz)
      primaryConstructorParamNames(clazz, fields.keySet)
        .map(name => name -> readValue(obj, fields(name), accessors))
  }

  private def primaryConstructorParamNames(clazz: Class[_], fieldNames: Set[String]): List[String] = {
    val candidates = clazz.getDeclaredConstructors.toList.map { constructor =>
      constructor.getParameters.toList.filter(_.isNamePresent).map(it => sourceName(it.getName)) -> constructor.getParameterCount
    }.collect {
      case (names, count) if names.size == count && names.forall(fieldNames.contains) => names
    }
    if (candidates.isEmpty) Nil else candidates.maxBy(_.size)
  }

  // Read once for each class. A ClassValue lets a class that is no longer used be unloaded, such as one compiled
  // for a dynamic endpoint.
  private val forwarderCache = new ClassValue[Set[String]] {
    override protected def computeValue(clazz: Class[_]): Set[String] = MixinForwarders.of(clazz).asScala.toSet
  }

  /** The name and descriptor of each mixin forwarder of `clazz`; see MixinForwarders. */
  private def mixinForwarders(clazz: Class[_]): Set[String] =
    forwarderCache.get(clazz)

  /** Whether a method of a class is a mixin forwarder: one scalac adds to call a trait's method; see MixinForwarders. */
  def isMixinForwarder(method: Method): Boolean =
    mixinForwarders(method.getDeclaringClass).contains(method.getName + " " + descriptor(method))

  private val methodOrderCache = new ClassValue[Map[String, Int]] {
    override protected def computeValue(clazz: Class[_]): Map[String, Int] = MixinForwarders.methodOrder(clazz).asScala.zipWithIndex.toMap
  }

  /** The declared methods of `clazz` in the order they are written in. */
  private def declaredMethodsInOrder(clazz: Class[_]): List[Method] = {
    val position = methodOrderCache.get(clazz)
    clazz.getDeclaredMethods.toList.sortBy(method => position.getOrElse(method.getName + " " + descriptor(method), Int.MaxValue))
  }

  private def descriptor(method: Method): String =
    MethodType.methodType(method.getReturnType, method.getParameterTypes).toMethodDescriptorString

  /**
   * The methods written in the source of `clazz`. Constructors and static
   * methods are left out. So are the accessors of vals, lazy vals, vars and
   * nested objects. So are the methods the compiler adds: bridges, mixin
   * forwarders, and those with '$' in the name. Overloads are each in the list. Java reflection cannot see Scala's
   * `protected` and `private[x]`, which compile to public methods, so callers
   * that care about visibility must narrow the list themselves. The methods
   * are in the order they are written in.
   * @param keepValAccessors keep the accessors of vals, lazy vals and vars,
   *                         but still not those of nested objects
   */
  def sourceMethods(clazz: Class[_], keepValAccessors: Boolean = false): List[Method] = {
    // a Scala 3 lazy val is held in a field "name$lzy1"
    val fieldNames = clazz.getDeclaredFields.map(_.getName).map(name => name.replaceFirst("\\$lzy\\d+$", "")).toSet
    val forwarders = mixinForwarders(clazz)
    def isAccessor(method: Method) =
      method.getParameterCount == 0 &&
        ((!keepValAccessors && fieldNames.contains(method.getName)) || fieldNames.contains(method.getName + "$module") ||
          isObjectClass(method.getReturnType))
    // Scala 3 gives the class of an object a private writeReplace method
    def isWriteReplace(method: Method) =
      method.getName == "writeReplace" && method.getParameterCount == 0 && Modifier.isPrivate(method.getModifiers)
    declaredMethodsInOrder(clazz).filterNot { method =>
      Modifier.isStatic(method.getModifiers) ||
        method.isSynthetic ||
        method.isBridge ||
        method.getName.contains('$') ||
        isAccessor(method) ||
        isWriteReplace(method) ||
        forwarders.contains(method.getName + " " + descriptor(method))
    }
  }

  /**
   * Walks an object graph and replaces field values in place.
   * @param obj the object to change
   * @param predicate whether an object's own fields should be visited
   * @param fn called with (field name, field class, field value, class that declares the field);
   *           where it is defined, its result replaces the field value
   * @return obj
   *
   * @note this changes fields of immutable objects. Only use it where that is safe.
   */
  def resetNestedFields(obj: Any, predicate: Any => Boolean = isObpObject)(fn: PartialFunction[(String, Class[_], Any, Class[_]), Any]): Any = {
    val recurseCallback = resetNestedFields(_: Any, predicate)(fn)
    obj match {
      case null | None | Empty | Nil => obj
      case _: Unit => obj
      case _: Boolean => obj
      case _: Byte => obj
      case _: Char => obj
      case _: Short => obj
      case _: Int => obj
      case _: Long => obj
      case _: Float => obj
      case _: Double => obj
      case it: Iterable[_] if it.isEmpty => obj
      case v: Some[_] => v.map(recurseCallback)
      case v: Full[_] => v.map(recurseCallback)
      case (k, v) => (recurseCallback(k), recurseCallback(v))
      case v: Future[_] => v.map(recurseCallback)
      case v: Right[_, _] => v.map(recurseCallback)
      case v: Success[_] => v.map(recurseCallback)
      case v: Array[_] => v.map(recurseCallback)
      case v: Map[_, _] => v.values.map(recurseCallback)
      case v: Iterable[_] => v.map(recurseCallback)
      case v if !predicate(v) => v
      case _ =>
        val anyRef = obj.asInstanceOf[AnyRef]
        val clazz = anyRef.getClass
        val fields = sourceFieldsByName(clazz)
        val constructorFieldNames = anyRef match {
          case product: Product => product.productElementNames.toList
          case _ => primaryConstructorParamNames(clazz, fields.keySet)
        }
        constructorFieldNames.flatMap(fields.get).foreach { field =>
          field.setAccessible(true)
          val fieldValue = field.get(anyRef)
          recurseCallback(fieldValue)
          val args = (sourceName(field.getName), field.getType, fieldValue, field.getDeclaringClass)
          if (fn.isDefinedAt(args)) {
            field.set(anyRef, fn(args))
          }
        }
        obj
    }
  }
}

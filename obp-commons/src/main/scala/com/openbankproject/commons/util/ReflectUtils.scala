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

import java.lang.reflect.{Field, Modifier}

import org.apache.commons.lang3.StringUtils

import scala.collection.mutable

/**
 * Reflection helpers that need only Java reflection. The code that dynamic endpoints and dynamic
 * connector methods compile at runtime imports this object by name, so it keeps its name and the
 * helpers that code may call; JavaReflectUtils has the rest.
 */
object ReflectUtils {

  private[this] val symbolTable = ru.asInstanceOf[scala.reflect.internal.SymbolTable]

  /**
   * `tp <:< of` that leaves nothing behind.
   *
   * When `of` has wildcards, e.g. `typeOf[Box[_]]`, a successful `<:<` records its type variables
   * in the undo log of the runtime universe. Only a compiler run empties that log, so a plain
   * `<:<` made on every request keeps them until the heap is full. Use this for any such check
   * that is not cached.
   */
  def isSubtype(tp: ru.Type, of: ru.Type): Boolean = symbolTable.undoLog.undo(tp <:< of)

  private val OBP_TYPE_REGEX = """^(com\.openbankproject\.commons\.|code\.).+""".r

  def isObpObject(any: Any): Boolean = any != null && OBP_TYPE_REGEX.findFirstIn(any.getClass.getName).isDefined

  def isObpClass(clazz: Class[_]): Boolean = clazz != null && OBP_TYPE_REGEX.findFirstIn(clazz.getName).isDefined

  def isObpClass(clazzName: String): Boolean = clazzName != null && OBP_TYPE_REGEX.findFirstIn(clazzName).isDefined

  /**
   * The value `obj` holds under a name: a val, lazy val or var, or else a method without parameters.
   */
  def getField(obj: AnyRef, fieldName: String): Any = JavaReflectUtils.getFieldValue(obj, fieldName)

  /** The value at the end of a path of names, read one name after the other from `obj`. */
  def getNestedField(obj: AnyRef, rootField: String, nestedFields: String*): Any = {
    nestedFields.foldLeft(getField(obj, rootField)) { (parentObject, field) =>
      assert(parentObject != null, s"Can't read `$field` value from null.")
      assert(parentObject.isInstanceOf[AnyRef], s"Value $parentObject must be AnyRef type.")

      getField(parentObject.asInstanceOf[AnyRef], field)
    }
  }

  /** The value of a field of the object with the full name `objName`. */
  def getField(objName: String, fieldName: String): Any = getField(getObject(objName), fieldName)

  def getFieldByType[T](obj: AnyRef, fieldName: String): T = getField(obj, fieldName).asInstanceOf[T]

  def getFieldByType[T](objName: String, fieldName: String): T = getField(objName, fieldName).asInstanceOf[T]

  /**
   * get given instance by full name.
   * example:
   * {{{
   *  package com.foo.bar
   *  object Hello {}
   *  getObject("com.foo.bar.Hello") == Hello
   * }}}
   * @param fullName full name of object
   * @return object value
   */
  def getObject(fullName: String): AnyRef = {
    val regex = "(.+?)(\\.type)?".r
    val regex(typeName, _) = fullName
    val objClazz = Class.forName(typeName + "$")
    val instanceField: Field = objClazz.getDeclaredField("MODULE$")
    instanceField.get(null)
  }

  /**
   * Sets a field of `obj` to a new value, even if it holds a val, and returns the value it held.
   */
  def setField[T](obj: AnyRef, fieldName: String, fieldValue: T): T = {
    val originalValue = getField(obj, fieldName).asInstanceOf[T]
    JavaReflectUtils.setField(obj, fieldName, fieldValue)
    originalValue
  }

  /**
   * Whether clazz is a case class or a case object, read from what Scala 3 gives every one of them:
   * a case object is a `Mirror.Singleton`, and the companion of a case class is a `Mirror.Product`.
   * Scala 3 gives no `Mirror.Product` to a case class with more than one parameter list or to one
   * declared inside a method, so for those this is false.
   */
  def isCaseClass(clazz: Class[_]): Boolean =
    classOf[Product].isAssignableFrom(clazz) && (
      classOf[scala.deriving.Mirror.Singleton].isAssignableFrom(clazz) || {
        // LinkageError too: a name that differs only in case from another class's, on a file
        // system that ignores case, gives NoClassDefFoundError rather than ClassNotFoundException.
        val companion = try Class.forName(clazz.getName + "$", false, clazz.getClassLoader) catch { case _: ClassNotFoundException | _: LinkageError => null }
        companion != null && classOf[scala.deriving.Mirror.Product].isAssignableFrom(companion)
      })

  /**
   * The values of the parameters of the primary constructor of `obj`, by name; for a case class,
   * its fields. Like an unapply method:
   * {{{
   *   getConstructorArgs(Foo(name = "ken", age = 12)) == Map("name" -> "ken", "age" -> 12)
   * }}}
   */
  def getConstructorArgs(obj: Any): Map[String, Any] = JavaReflectUtils.constructorArgs(obj.asInstanceOf[AnyRef]).toMap

  def forClassOption(className: String): Option[Class[_]] = try {
      Some(Class.forName(className, false, getClass().getClassLoader))
    } catch {
      case _: ClassNotFoundException => None
    }

  private object ClassExtractor {
    // extract concrete class by class name
    def unapply(className: String): Option[Class[_]] = forClassOption(className).filterNot(clazz => Modifier.isAbstract(clazz.getModifiers))
  }

  /**
   * find one implement class in the package com.openbankproject.commons.model
   * @param clazz an abstract class
   * @return
   */
  def findImplementedClass(clazz: Class[_]): Option[Class[_]] = {
    if(clazz == null || !Modifier.isAbstract(clazz.getModifiers)) {
      None
    } else {
      val className = clazz.getSimpleName
      val fullClassName = clazz.getName

      val maybeImplementedClassNames = mutable.ListBuffer[String](s"com.openbankproject.commons.model.${className}Commons", s"${fullClassName}Commons")

      if(className.endsWith("Trait")) {
        val deletedSuffixName = StringUtils.substringBeforeLast(className, "Trait")
        maybeImplementedClassNames += s"com.openbankproject.commons.model.$deletedSuffixName"
        maybeImplementedClassNames += s"com.openbankproject.commons.model.${deletedSuffixName}Commons"

        val deleteSuffixFullName = StringUtils.substringBeforeLast(fullClassName, "Trait")
        maybeImplementedClassNames += deleteSuffixFullName
        maybeImplementedClassNames += s"${deleteSuffixFullName}Commons"
      }
      if(className.endsWith("T")) {
        val deletedSuffixName = StringUtils.substringBeforeLast(className, "T")
        maybeImplementedClassNames += s"com.openbankproject.commons.model.$deletedSuffixName"
        maybeImplementedClassNames += s"com.openbankproject.commons.model.${deletedSuffixName}Commons"

        val deleteSuffixFullName = StringUtils.substringBeforeLast(fullClassName, "T")
        maybeImplementedClassNames += deleteSuffixFullName
        maybeImplementedClassNames += s"${deleteSuffixFullName}Commons"
      }

      maybeImplementedClassNames collectFirst {
        case ClassExtractor(x) => x
      }

    }
  }
  /**
   * find one implement class in the package com.openbankproject.commons.model
   * @param className an abstract class
   * @return
   */
  def findImplementedClass(className: String): Option[Class[_]] = {
    if(StringUtils.isBlank(className)) {
      None
    } else {
      val clazz = forClassOption(className)
      clazz.flatMap(findImplementedClass(_))
    }
  }

  /**
   * The given Java annotation on the members of clazz, by member name. A member is a constructor
   * parameter, a field or a method that takes no parameters.
   *
   * Java reflection reads these annotations the same way whichever Scala version compiled clazz,
   * so annotations meant to be read at run time (OBPRequired, optional) are Java annotations.
   * Scala's own runtime reflection sees no annotation at all on a class compiled by Scala 3.
   *
   * Where two members share a name, the first one found wins, in this order: the parameters of
   * clazz's constructors, the constructor with the most parameters first (that is the primary
   * one); then the fields and methods clazz declares; then, if inherited is true, those of its
   * superclasses and interfaces, in the order of Scala's linearization. So an annotation on an
   * overriding member replaces the one on the member it overrides.
   */
  def getMemberAnnotations[A <: java.lang.annotation.Annotation](clazz: Class[_], annotation: Class[A], inherited: Boolean = true): List[(String, A)] = {
    // A lazy val's backing field is named `x$lzy1`; the member is x.
    def annotated(name: String, element: java.lang.reflect.AnnotatedElement): Option[(String, A)] =
      Option(element.getAnnotation(annotation)).map(scala.reflect.NameTransformer.decode(name.replaceFirst("\\$lzy\\d+$", "")) -> _)

    def declaredMembers(c: Class[_]): List[(String, A)] =
      c.getDeclaredFields.toList.flatMap(field => annotated(field.getName, field)) ++
        c.getDeclaredMethods.toList.filter(_.getParameterCount == 0).flatMap(method => annotated(method.getName, method))

    // Scala's linearization of c: c, then its parents' linearizations, the last parent first, where
    // a class that comes again later keeps only its later place. So in `class C extends A with B`,
    // B comes before A, and B's member overrides A's.
    def linearization(c: Class[_]): List[Class[_]] = {
      val parents = (Option(c.getSuperclass).toList ++ c.getInterfaces.toList).filterNot(_ == classOf[Object])
      val all = parents.reverse.flatMap(linearization)
      c :: all.zipWithIndex.collect { case (p, i) if all.lastIndexOf(p) == i => p }
    }
    def ancestors(c: Class[_]): List[Class[_]] = linearization(c).tail

    val constructorParameters = clazz.getDeclaredConstructors.toList
      .sortBy(-_.getParameterCount)
      .flatMap(_.getParameters.toList)
      .flatMap(parameter => annotated(parameter.getName, parameter))
    val inheritedMembers = if (inherited) ancestors(clazz).flatMap(declaredMembers) else Nil

    (constructorParameters ++ declaredMembers(clazz) ++ inheritedMembers).distinctBy(_._1)
  }

  /**
   * Builds an object of the class named `typeName` from the members of `t` that have the names of
   * its constructor's parameters. See JavaReflectUtils.toOther.
   */
  def toOther[T](t: Any, typeName: String): T =
    JavaReflectUtils.toOther[Any](t, Class.forName(typeName).asInstanceOf[Class[Any]]).asInstanceOf[T]

  /** See JavaReflectUtils.toValueObject. */
  def toValueObject(t: Any): Any = JavaReflectUtils.toValueObject(t)
}

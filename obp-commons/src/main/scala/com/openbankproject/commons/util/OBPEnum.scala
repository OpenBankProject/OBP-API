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

import scala.deriving.Mirror
import scala.reflect.{ClassTag, classTag}
import scala.reflect.runtime.universe._
import scala.reflect.runtime.{universe => ru}
import Functions.Implicits._

/**
 * OBP enumeration
 * For example:
 * {{{
 *  sealed trait EnumShape extends EnumValue
 *
 *  object EnumShape extends OBPEnumeration[EnumShape]{
 *    object Circle extends EnumShape
 *    object Square extends EnumShape
 *    object Other extends EnumShape
 *  }
 * }}}
 */
trait EnumValue{
  override def toString: String = this.getClass.getSimpleName.replaceFirst("\\$$", "")
}

// Shared by OBPEnumeration and OBPEnumerationWithType: everything about walking the enclosing
// object's nested modules only needs tpe as a plain value, never the TypeTag itself.
abstract class OBPEnumerationBase[T <: EnumValue](tpe: ru.Type) {
  type Value = T // just keep the same usage with scala enumeration

  private val mirror: ru.Mirror = ru.runtimeMirror(this.getClass.getClassLoader) // classloader

  private val clazz: Class[_] = mirror.runtimeClass(tpe)

  // Deliberately lazy, not eager: an eager val here runs during OBPEnumerationBase's own
  // constructor, i.e. while the concrete companion object (e.g. AuthenticationType$) is still in
  // the middle of its own <clinit> - the JVM has not yet marked the class "initialized". Scala's
  // runtime reflection, asked to inspect that same not-yet-initialized class from inside its own
  // construction, silently returns member symbols with every declaration flag - isModule
  // included - false, so decls.filter(_.isModule) found nothing and the assertion below threw at
  // <clinit> time for AuthenticationType (obp-api, Scala 3) and reproduced identically for
  // AttributeType (obp-commons, Scala 2) once isolated, so this is a self-reflection-during-own-
  // <clinit> problem, not a Scala-3/TASTy one. Deferring to first external access - after the
  // class is fully initialized - gets decls.filter(_.isModule) back to finding the right symbols.
  // Order is a separate caveat: for a Scala-3-compiled companion, decls comes back in
  // alphabetical order rather than in the order the values are declared. `values` puts them back
  // in declaration order (see there).
  //
  // The symbol -> runtime instance step still can't go through mirror.reflectModule(sym).instance
  // though: for a Scala-3-compiled nested module, ModuleMirror's own name resolution reconstructs
  // the wrong binary name and reflectModule throws ClassNotFoundException. Do that step by hand
  // instead - the binary name of a nested object is always "<outer's binary name><simple name>$"
  // regardless of which Scala version compiled it, and loading it plus reading its MODULE$ field
  // is the same reliable, version-agnostic mechanism used elsewhere in this class.
  private lazy val modules: List[Class[_]] = {
    val instanceMirror = mirror.reflect(this)
    val outerBinaryName = this.getClass.getName // e.g. "code.api.util.AuthenticationType$"
    instanceMirror.symbol.toType.decls.filter(_.isPublic).filter(_.isModule)
      .map(_.asModule)
      .flatMap { sym =>
        // A ModuleSymbol's decodedName already carries the trailing "$" (unlike a val/def's), so
        // strip it before rebuilding the binary name rather than appending a second one.
        val simpleName = sym.name.decodedName.toString.trim.stripSuffix("$")
        try Some(Class.forName(s"$outerBinaryName$simpleName$$", false, mirror.classLoader)) catch { case _: Throwable => None }
      }
      .toList
  }

  /**
   * The values in the order they are declared, for a subclass that is not the companion of a
   * sealed T and so cannot be sorted by `Mirror.Sum.ordinal` (see `values`). Empty means no
   * order is given here.
   */
  protected def declarationOrder: List[T] = Nil

  lazy val values: List[T] = {
    val found = modules.flatMap { nestedClass =>
      try {
        val instance = nestedClass.getField("MODULE$").get(null)
        if (clazz.isInstance(instance)) Some(instance.asInstanceOf[T]) else None
      } catch {
        case _: NoSuchFieldException => None
      }
    }
    assert(found.nonEmpty, s"enumeration must at least have one value, please check ${tpe}")
    // Reorder rather than replace: the reflective lookup above also loads the nested objects'
    // symbols into the mirror, and code that later reflects on a value relies on that.
    // Scala 3 makes the companion object of a sealed trait a `Mirror.Sum`, whose `ordinal` is the
    // position at which each value is declared. That is the order `values` must have: `example`
    // is the first value, and the index lookups count from it.
    val order = declarationOrder
    if (order.nonEmpty) found.sortBy(v => order.indexOf(v) match { case -1 => Int.MaxValue; case i => i })
    else (this: Any) match {
      case sum: Mirror.Sum => found.sortBy(v => sum.ordinal(v.asInstanceOf[sum.MirroredMonoType]))
      case _ =>
        // Without either source the values would stay in the alphabetical order Java reflection
        // gives, and example and the index lookups would quietly change.
        assert(found.size == 1, s"$tpe gives no order for its values: make it the companion of its sealed trait, or override declarationOrder")
        found
    }
  }

  lazy val nameToValue: Map[String, T] = values.toMapByKey(_.toString)

  def withNameOption(name: String): Option[T] = nameToValue.get(name)
  def withIndexOption(index: Int): Option[T] = values.lift(index)

  def withName(name: String): T = nameToValue.get(name).get
  def withIndex(index: Int): T = values.lift(index).get
  def example: T = values.head
}

// T's type is built from its ClassTag, not taken from a TypeTag: every enumeration's T is a trait
// with no type parameters, so the class alone gives its full type, and only Scala 2 can
// synthesise a TypeTag.
abstract class OBPEnumeration[T <: EnumValue: ClassTag] extends OBPEnumerationBase[T](RuntimeTypes.of(classTag[T].runtimeClass)) // trait not support context bounded type

// Same as OBPEnumeration, but T's Type is passed in rather than built from a ClassTag. obp-api's
// subclass (AuthenticationType) passes ReflectUtils.forType("fully.qualified.T").
abstract class OBPEnumerationWithType[T <: EnumValue](tpe: ru.Type) extends OBPEnumerationBase[T](tpe)

object OBPEnumeration {
  private lazy val enumValueType: Type = RuntimeTypes.of(classOf[EnumValue])

  private def getEnumContainer(tp: Type): OBPEnumerationBase[_] = {
    require(tp <:< enumValueType, s"parameter must be sub-type of $enumValueType")
    val mirror = ru.runtimeMirror(this.getClass.getClassLoader)
    getEnumContainer(mirror.runtimeClass(tp).asInstanceOf[Class[EnumValue]])
  }

  // knownDirectSubclasses.head - walking from any one known subclass (an enum value object) back
  // up to its owner (the companion object holding it) - is another knownDirectSubclasses call
  // reading Scala's own declaration metadata (see OBPEnumerationBase's values, which hit the
  // identical gap): scala.reflect.runtime.universe has no TASTy reader, so a Scala-3-compiled
  // sealed trait (e.g. TransactionRequestStatus) reports zero known subclasses and .head throws
  // NoSuchElementException. This function doesn't actually need any subclass, only the companion
  // itself - and a companion object's binary name is always "<trait's binary name>$", regardless
  // of which Scala version compiled it (same technique OBPEnumerationBase.modules uses).
  //
  // Returns OBPEnumerationBase[T], not OBPEnumeration[T]: OBPEnumerationWithType[T] (obp-api's
  // AuthenticationType, Scala 3) is a sibling of OBPEnumeration[T], not a subtype of it - both
  // just extend OBPEnumerationBase - so a hardcoded OBPEnumeration[T] return type here made the
  // final .asInstanceOf throw ClassCastException for AuthenticationType specifically. Every
  // caller below only ever uses values/withNameOption/withIndexOption/example, all declared on
  // the shared base, so nothing downstream needed the narrower type in the first place.
  private def getEnumContainer[T <: EnumValue](clazz: Class[T]): OBPEnumerationBase[T] = {
    require(clazz != classOf[EnumValue], s"parameter must be sub-class of ${classOf[EnumValue]}")
    val companionClass = Class.forName(clazz.getName + "$", false, clazz.getClassLoader)
    companionClass.getField("MODULE$").get(null).asInstanceOf[OBPEnumerationBase[T]]
  }

  def getValuesByType(tp: Type): List[EnumValue] = getEnumContainer(tp).values.map(_.asInstanceOf[EnumValue])

  def getValuesByClass[T <: EnumValue](clazz: Class[T]): List[T] = getEnumContainer(clazz).values

  def getValuesByInstance[T <: EnumValue](instance: T): List[T] = {
    val clazz = instance.getClass
    // Not just clazz.getInterfaces.headOption: for a Scala-3-compiled enum value, EnumValue
    // itself can be the first interface JVM-side (interface linearization order isn't the same
    // between Scala 2 and Scala 3), so blindly taking index 0 sometimes returns EnumValue rather
    // than the intermediate sealed trait (e.g. TransactionRequestStatus) - getEnumContainer then
    // rejects it outright ("parameter must be sub-class of interface EnumValue", since it
    // literally *is* EnumValue). Find the interface that extends EnumValue without being it.
    val enumValueClass = classOf[EnumValue]
    val enumType = clazz.getInterfaces
      .find(i => i != enumValueClass && enumValueClass.isAssignableFrom(i))
      .orElse(clazz.getInterfaces.headOption)
      .getOrElse(clazz.getSuperclass)
    getValuesByClass(enumType.asInstanceOf[Class[T]])
  }

  def withNameOption(tp: Type, name: String): Option[EnumValue] = getEnumContainer(tp).withNameOption(name).map(_.asInstanceOf[EnumValue])

  def withNameOption[T <: EnumValue](clazz: Class[T], name: String): Option[T] = getEnumContainer(clazz).withNameOption(name)

  def withName(tp: Type, name: String): EnumValue = withNameOption(tp, name).get

  def withName[T <: EnumValue](clazz: Class[T], name: String): T = withNameOption[T](clazz, name).get

  def withIndexOption(tp: Type, index: Int): Option[EnumValue] = getEnumContainer(tp).withIndexOption(index).map(_.asInstanceOf[EnumValue])

  def withIndexOption[T <: EnumValue](clazz: Class[T], index: Int): Option[T] = getEnumContainer(clazz).withIndexOption(index)

  def withIndex(tp: Type, index: Int): EnumValue = withIndexOption(tp, index).get

  def withIndex[T <: EnumValue](clazz: Class[T], index: Int): T = withIndexOption[T](clazz, index).get

  def getExampleByType(tp: Type): EnumValue = getEnumContainer(tp).example.asInstanceOf[EnumValue]

  def getExampleByClass[T <: EnumValue](clazz: Class[T]): T = getEnumContainer(clazz).example
}

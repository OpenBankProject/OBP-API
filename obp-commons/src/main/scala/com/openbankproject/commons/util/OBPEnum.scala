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
 *    override val values: List[EnumShape] = List(Circle, Square, Other)
 *  }
 * }}}
 * An enumeration must be the companion object of its value type, and must list its values
 * itself, in the order they are written in. OBPEnumerationValuesTest checks every list.
 */
trait EnumValue{
  override def toString: String = this.getClass.getSimpleName.replaceFirst("\\$$", "")
}

abstract class OBPEnumeration[T <: EnumValue] { // trait not support context bounded type
  type Value = T // just keep the same usage with scala enumeration

  /** All the values, in the order they are written in. */
  def values: List[T]

  lazy val nameToValue: Map[String, T] = values.toMapByKey(_.toString)

  def withNameOption(name: String): Option[T] = nameToValue.get(name)
  def withIndexOption(index: Int): Option[T] = values.lift(index)

  def withName(name: String): T = nameToValue.get(name).get
  def withIndex(index: Int): T = values.lift(index).get
  def example: T = values.head
}

object OBPEnumeration {
  @deprecated("use the Class variants; this one needs scala-reflect", "1.10.1")
  private def getEnumContainer(tp: Type): OBPEnumeration[_] = {
    require(tp <:< typeOf[EnumValue], s"parameter must be sub-type of ${typeOf[EnumValue]}")
    getEnumContainer(ru.runtimeMirror(this.getClass.getClassLoader).runtimeClass(tp).asInstanceOf[Class[EnumValue]])
  }

  // the enumeration is the companion object of the value type
  private def getEnumContainer[T <: EnumValue](clazz: Class[T]): OBPEnumeration[T] = {
    require(clazz != classOf[EnumValue], s"parameter must be sub-class of ${classOf[EnumValue]}")
    Class.forName(clazz.getName + "$", true, clazz.getClassLoader).getField("MODULE$").get(null).asInstanceOf[OBPEnumeration[T]]
  }

  @deprecated("needs scala-reflect, which Scala 3 does not have; use the Class variant", "1.10.1")
  def getValuesByType(tp: Type): List[EnumValue] = getEnumContainer(tp).values.map(_.asInstanceOf[EnumValue])

  def getValuesByClass[T <: EnumValue](clazz: Class[T]): List[T] = getEnumContainer(clazz).values

  def getValuesByInstance[T <: EnumValue](instance: T): List[T] = {
    val clazz = instance.getClass
    val enumType = clazz.getInterfaces.headOption.getOrElse(clazz.getSuperclass)
    getValuesByClass(enumType.asInstanceOf[Class[T]])
  }

  @deprecated("needs scala-reflect, which Scala 3 does not have; use the Class variant", "1.10.1")
  def withNameOption(tp: Type, name: String): Option[EnumValue] = getEnumContainer(tp).withNameOption(name).map(_.asInstanceOf[EnumValue])

  def withNameOption[T <: EnumValue](clazz: Class[T], name: String): Option[T] = getEnumContainer(clazz).withNameOption(name)

  @deprecated("needs scala-reflect, which Scala 3 does not have; use the Class variant", "1.10.1")
  def withName(tp: Type, name: String): EnumValue = withNameOption(tp, name).get

  def withName[T <: EnumValue](clazz: Class[T], name: String): T = withNameOption[T](clazz, name).get

  @deprecated("needs scala-reflect, which Scala 3 does not have; use the Class variant", "1.10.1")
  def withIndexOption(tp: Type, index: Int): Option[EnumValue] = getEnumContainer(tp).withIndexOption(index).map(_.asInstanceOf[EnumValue])

  def withIndexOption[T <: EnumValue](clazz: Class[T], index: Int): Option[T] = getEnumContainer(clazz).withIndexOption(index)

  @deprecated("needs scala-reflect, which Scala 3 does not have; use the Class variant", "1.10.1")
  def withIndex(tp: Type, index: Int): EnumValue = withIndexOption(tp, index).get

  def withIndex[T <: EnumValue](clazz: Class[T], index: Int): T = withIndexOption[T](clazz, index).get

  @deprecated("needs scala-reflect, which Scala 3 does not have; use the Class variant", "1.10.1")
  def getExampleByType(tp: Type): EnumValue = getEnumContainer(tp).example.asInstanceOf[EnumValue]

  def getExampleByClass[T <: EnumValue](clazz: Class[T]): T = getEnumContainer(clazz).example
}

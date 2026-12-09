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

import org.scalatest.{FlatSpec, Matchers}

trait JavaReflectUtilsTestNamed {
  val inheritedName: String = "inherited"
  def greet(name: String): String = s"hello $name"
  def wave(name: String): String = s"wave $name"
}

object JavaReflectUtilsTestObject extends JavaReflectUtilsTestNamed {
  val plainName: String = "plain"
  lazy val lazyName: String = "lazy"
  var variableName: String = "variable"
  val `dotted.name`: String = "dotted"
  val number: Int = 1
  override def greet(name: String): String = s"hi $name"
  def ownMethod(count: Int): Int = count + 1
  object Nested
}

case class JavaReflectUtilsTestPerson(id: String, age: Int)
case class JavaReflectUtilsTestGroup(manager: JavaReflectUtilsTestPerson, id: Int, members: List[JavaReflectUtilsTestPerson])
class JavaReflectUtilsTestPlain(val first: String, val second: Int)

class JavaReflectUtilsTest extends FlatSpec with Matchers {

  private val testObject = JavaReflectUtilsTestObject

  "valuesOfType" should "find vals, lazy vals, vars and inherited vals of an object by their source names" in {
    JavaReflectUtils.valuesOfType[String](testObject) shouldBe Map(
      "plainName" -> "plain",
      "lazyName" -> "lazy",
      "variableName" -> "variable",
      "dotted.name" -> "dotted",
      "inheritedName" -> "inherited"
    )
    JavaReflectUtils.valuesOfType[Integer](testObject) shouldBe empty
  }

  "declaredValValues" should "leave out lazy vals and inherited vals" in {
    JavaReflectUtils.declaredValValues(testObject).keySet shouldBe
      Set("plainName", "variableName", "dotted.name", "number")
  }

  "constructorArgs" should "give the constructor parameters in order, for case classes and plain classes" in {
    JavaReflectUtils.constructorArgs(JavaReflectUtilsTestPerson("p1", 3)) shouldBe List("id" -> "p1", "age" -> 3)
    JavaReflectUtils.constructorArgs(new JavaReflectUtilsTestPlain("a", 2)) shouldBe List("first" -> "a", "second" -> 2)
  }

  "setField" should "change the value of a val" in {
    val person = JavaReflectUtilsTestPerson("p1", 3)
    JavaReflectUtils.setField(person, "id", "p2")
    person.id shouldBe "p2"
    an[IllegalArgumentException] should be thrownBy JavaReflectUtils.setField(person, "missing", "x")
  }

  "sourceMethods" should "list the methods written in the class, without accessors and mixin forwarders" in {
    val names = JavaReflectUtils.sourceMethods(testObject.getClass).map(_.getName).toSet
    names shouldBe Set("greet", "ownMethod")
  }

  "resetNestedFields" should "replace nested field values that the function accepts" in {
    val members = List(JavaReflectUtilsTestPerson(null, 10), JavaReflectUtilsTestPerson("p1-id", 20))
    val group = JavaReflectUtilsTestGroup(JavaReflectUtilsTestPerson("m-id", 11), 3, members)
    val visited = scala.collection.mutable.ListBuffer.empty[(String, Class[_], Class[_])]

    JavaReflectUtils.resetNestedFields(Some(group)) {
      case (name, fieldClass, value: String, owner) if { visited += ((name, fieldClass, owner)); owner == classOf[JavaReflectUtilsTestPerson] && name == "id" } =>
        value + "-end"
    }

    group.manager.id shouldBe "m-id-end"
    group.members.map(_.id) shouldBe List(null, "p1-id-end")
    group.id shouldBe 3
    visited should contain(("id", classOf[String], classOf[JavaReflectUtilsTestPerson]))
  }
}

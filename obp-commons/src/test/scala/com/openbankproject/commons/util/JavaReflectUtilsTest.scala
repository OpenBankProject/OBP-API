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

import com.openbankproject.commons.model.enums
import net.liftweb.common.Full
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import scala.jdk.CollectionConverters._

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
// The auxiliary constructor has more parameters than the primary one.
case class JavaReflectUtilsTestAuxiliary(first: String, second: String) {
  def this(first: String, second: String, third: String) = this(first, second + third)
}

trait JavaReflectUtilsTestTimestamps {
  lazy val createdAt: String = "created"
  val updatedAt: String = "updated"
  def label: String
  def isActive(): Boolean
}

class JavaReflectUtilsTestRecord extends JavaReflectUtilsTestTimestamps {
  lazy val ownLazy: String = "own"
  override def label: String = "label"
  override def isActive(): Boolean = true
  def parenless: Int = 1
  def withParens(): Int = 2
  def withParameter(x: Int): Int = x
}

trait JavaReflectUtilsTestBase {
  def value: String
  def size: Long
}

class JavaReflectUtilsTestImpl extends JavaReflectUtilsTestBase {
  override def value: String = "some value"
  override val size: Long = 123L
}

class JavaReflectUtilsTestWithAttributes extends JavaReflectUtilsTestBase {
  override def value: String = "v"
  override def size: Long = 1L
  def attributes: List[String] = List("a1")
}

case class JavaReflectUtilsTestBaseCommons(value: String, size: Long) extends JavaReflectUtilsTestBase

case class JavaReflectUtilsTestAttributesCommons(value: String, productAttributes: List[String])

trait JavaReflectUtilsTestLazyBase {
  lazy val fromTrait: String = "trait"
  val hiddenTraitVal: String = "hidden"
}

case class JavaReflectUtilsTestSchema(`$schema`: String, title: String) extends JavaReflectUtilsTestLazyBase {
  lazy val size: Int = title.length
}

trait JavaReflectUtilsTestAccess {
  def open(x: Int): Int = x
  protected def guarded(x: Int): Int = x
  private[util] def packaged(x: Int): Int = x
}

object JavaReflectUtilsTestAccessObject {
  def open(x: Int): Int = x
  protected def guarded(x: Int): Int = x
}

trait JavaReflectUtilsTestMembersTrait {
  var mixedIn: Boolean = false
}

class JavaReflectUtilsTestMembers extends JavaReflectUtilsTestMembersTrait {
  val name: String = "plain"
  def size: Int = 2
  def twice(x: Int): Int = x * 2
  protected def hidden: String = "hidden"
}

object JavaReflectUtilsTestTypes {
  type Result[T] = Option[List[T]]
}

class JavaReflectUtilsTestSignatures(val id: String, val sca: Option[enums.StrongCustomerAuthentication.SCA]) {
  def find(name: String, limit: Int = 10): JavaReflectUtilsTestTypes.Result[(String, Int)] = None
  protected def hidden(): Int = 1
  val size: Int = 2
}

class JavaReflectUtilsTestGeneric[+T <: List[_]](val results: T) {
  def first[A](items: List[A]): A = items.head
}

class JavaReflectUtilsTestOuter {
  class Inner(val inClass: Int)
}
object JavaReflectUtilsTestOuter {
  class InObject(val inObject: String)
  object Deeper {
    class Deepest(val deepest: Long)
  }
}

trait JavaReflectUtilsTestOverridden {
  val kind: String = "trait"
  var count: Int = 0
}

class JavaReflectUtilsTestOverriding extends JavaReflectUtilsTestOverridden {
  override val kind: String = "own"
  val `dotted.id`: String = "dotted"
}

case class JavaReflectUtilsTestOverridingCommons(kind: String)

class JavaReflectUtilsTestOverloads {
  def find(id: String): String = id
  protected def find(id: String, limit: Int): String = id * limit
  protected def convert[A](value: A): A = value
  def all[A](): List[A] = Nil
}

class JavaReflectUtilsTest extends AnyFlatSpec with Matchers {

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

  "primaryConstructorParameters" should "give the parameters of the primary constructor, not of the longest one" in {
    JavaReflectUtils.primaryConstructorParameters(classOf[JavaReflectUtilsTestAuxiliary]).map(_.getName) shouldBe List("first", "second")
  }

  it should "take the constructor with the most parameters for a class without a Scala signature" in {
    JavaReflectUtils.primaryConstructorParameters(classOf[java.lang.StringBuilder]).size shouldBe 1
  }

  "ScalaSource.mixedInLazyVals" should "find the lazy vals a class gets from its traits, not its own" in {
    ScalaSource.mixedInLazyVals(classOf[JavaReflectUtilsTestRecord]) shouldBe Set("createdAt")
  }

  "MixinForwarders.methodOrder" should "give the methods in the order they are written in" in {
    val names = MixinForwarders.methodOrder(classOf[JavaReflectUtilsTestRecord]).asScala.map(_.takeWhile(_ != ' '))
      .filter(Set("label", "isActive", "parenless", "withParens"))
    names shouldBe List("label", "isActive", "parenless", "withParens")
  }

  "ScalaSource" should "find the methods declared with an empty parameter list" in {
    ScalaSource.emptyParenMethods(classOf[JavaReflectUtilsTestRecord]) shouldBe Set("isActive", "withParens")
    ScalaSource.emptyParenMethods(classOf[String]) shouldBe empty
  }

  it should "read the signature of a class once and give the same result on each call" in {
    val clazz = classOf[JavaReflectUtilsTestRecord]
    ScalaSource.of(clazz).get should be theSameInstanceAs ScalaSource.of(clazz).get
    ScalaSource.of(classOf[String]) shouldBe None
  }

  "ScalaPickle" should "read the signature of a Scala 2 class once and give the same unmodifiable result on each call" in {
    val clazz = classOf[scala.collection.immutable.ListMap[_, _]]
    ScalaPickle.declaredMembers(clazz) should not be empty
    ScalaPickle.emptyParenMethods(clazz) should be theSameInstanceAs ScalaPickle.emptyParenMethods(clazz)
    ScalaPickle.declaredMembers(clazz) should be theSameInstanceAs ScalaPickle.declaredMembers(clazz)
    ScalaPickle.nonPublicMembers(clazz) should be theSameInstanceAs ScalaPickle.nonPublicMembers(clazz)
    ScalaPickle.constructors(clazz) should be theSameInstanceAs ScalaPickle.constructors(clazz)
    an[UnsupportedOperationException] should be thrownBy ScalaPickle.declaredMembers(clazz).add("changed")
    an[UnsupportedOperationException] should be thrownBy ScalaPickle.nonPublicMembers(clazz).clear()
    ScalaPickle.declaredMembers(classOf[String]) shouldBe null
  }

  "MixinForwarders.mixedInLazyVals" should "read the class file once and give the same unmodifiable result on each call" in {
    val clazz = classOf[JavaReflectUtilsTestRecord]
    MixinForwarders.mixedInLazyVals(clazz) should be theSameInstanceAs MixinForwarders.mixedInLazyVals(clazz)
    an[UnsupportedOperationException] should be thrownBy MixinForwarders.mixedInLazyVals(clazz).add("changed")
  }

  "toOther" should "build the sibling class from the members of the same name" in {
    JavaReflectUtils.toOther(new JavaReflectUtilsTestImpl, classOf[JavaReflectUtilsTestBaseCommons]) shouldBe
      JavaReflectUtilsTestBaseCommons("some value", 123L)
  }

  it should "take the value of attributes for a parameter with no member of its name" in {
    JavaReflectUtils.toOther(new JavaReflectUtilsTestWithAttributes, classOf[JavaReflectUtilsTestAttributesCommons]) shouldBe
      JavaReflectUtilsTestAttributesCommons("v", List("a1"))
  }

  it should "return an instance of the expected class as it is" in {
    val commons = JavaReflectUtilsTestBaseCommons("x", 2L)
    JavaReflectUtils.toOther(commons, classOf[JavaReflectUtilsTestBaseCommons]) should be theSameInstanceAs commons
  }

  "fieldValues" should "give the vals of the class and every lazy val, evaluated" in {
    JavaReflectUtils.fieldValues(JavaReflectUtilsTestSchema("http://schema", "abc")) shouldBe
      Map("$schema" -> "http://schema", "title" -> "abc", "size" -> 3, "fromTrait" -> "trait")
  }

  it should "find the members that are not public in Scala" in {
    ScalaSource.nonPublicMembers(classOf[JavaReflectUtilsTestAccess]) shouldBe Set("guarded", "packaged")
    ScalaSource.nonPublicMembers(JavaReflectUtilsTestAccessObject.getClass) shouldBe Set("guarded")
  }

  "toValueObject" should "turn an object of an OBP class into a map of its public members" in {
    JavaReflectUtils.toValueObject(Some(List(new JavaReflectUtilsTestMembers))) shouldBe List(Map("name" -> "plain", "size" -> 2))
  }

  it should "keep a case class as it is" in {
    val commons = JavaReflectUtilsTestBaseCommons("x", 2L)
    JavaReflectUtils.toValueObject(Full(commons)).asInstanceOf[AnyRef] should be theSameInstanceAs commons
  }

  "ScalaSource.sourceMembers" should "give the members as the source declares them, aliases kept" in {
    val members = ScalaSource.sourceMembers(classOf[JavaReflectUtilsTestSignatures]).get
    // the vals of the constructor are members too; the getter of the default argument of find is not in the source
    members.map(_.name) shouldBe List("id", "sca", "find", "hidden", "size")

    val find = members(2)
    find.isDef shouldBe true
    find.isNonPublic shouldBe false
    find.parameterLists.map(_.map(_._1)) shouldBe List(List("name", "limit"))
    find.parameterLists.head.map(_._2.className) shouldBe List("java.lang.String", "scala.Int")

    val result = find.resultType
    result.fullName shouldBe "com.openbankproject.commons.util.JavaReflectUtilsTestTypes.Result"
    result.simpleName shouldBe "JavaReflectUtilsTestTypes.Result"
    result.className shouldBe "scala.Option"
    result.args.map(_.fullName) shouldBe List("scala.Tuple2")
    // String is a member of the object Predef
    result.args.head.args.map(_.simpleName) shouldBe List("Predef.String", "Int")

    members(3).isNonPublic shouldBe true
    members(4).isDef shouldBe false
  }

  "ScalaSource.sourceConstructorParameters" should "keep the object a type member belongs to" in {
    val parameters = ScalaSource.sourceConstructorParameters(classOf[JavaReflectUtilsTestSignatures]).get
    parameters.map(_._1) shouldBe List("id", "sca")
    val sca = parameters(1)._2.args.head
    sca.simpleName shouldBe "StrongCustomerAuthentication.SCA"
    sca.fullName shouldBe "com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SCA"
    sca.className shouldBe "com.openbankproject.commons.model.enums.StrongCustomerAuthentication"
  }

  it should "give a type parameter by its name, not by its upper bound" in {
    val results = ScalaSource.sourceConstructorParameters(classOf[JavaReflectUtilsTestGeneric[_]]).get.head._2
    results shouldBe ScalaSource.SourceType("T", "T", "T", Nil)
    val first = ScalaSource.sourceMembers(classOf[JavaReflectUtilsTestGeneric[_]]).get.find(_.name == "first").get
    first.typeParameters shouldBe List("A")
    first.parameterLists.head.head._2.args shouldBe List(ScalaSource.SourceType("A", "A", "A", Nil))
    first.resultType shouldBe ScalaSource.SourceType("A", "A", "A", Nil)
  }

  it should "read a type parameter of the class, where a member uses it, by its name" in {
    val results = ScalaSource.sourceMembers(classOf[JavaReflectUtilsTestGeneric[_]]).get.find(_.name == "results").get
    results.resultType shouldBe ScalaSource.SourceType("T", "T", "T", Nil)
  }

  it should "not keep a failed read, so that the next call reads again" in {
    val clazz = classOf[JavaReflectUtilsTestGeneric[_]]
    ScalaSource.onTastyThread(clazz)(throw new IllegalStateException("read failed")) shouldBe None
    ScalaSource.onTastyThread(clazz)(Some(1)) shouldBe Some(Some(1))
    ScalaSource.onTastyThread(classOf[java.lang.StringBuilder])(Some(1)) shouldBe Some(None)

    val cache = new java.util.concurrent.ConcurrentHashMap[String, Option[Int]]()
    val reads = new java.util.concurrent.atomic.AtomicInteger()
    def read(key: String): Option[Option[Int]] = if (reads.incrementAndGet() == 1) None else Some(Some(7))
    ScalaSource.cached(cache, "key")(read) shouldBe None
    ScalaSource.cached(cache, "key")(read) shouldBe Some(7)
    ScalaSource.cached(cache, "key")(read) shouldBe Some(7)
    reads.get shouldBe 2
  }

  it should "give up on a read that does not finish, so that the caller is not held, and run the next one" in {
    val clazz = classOf[JavaReflectUtilsTestGeneric[_]]
    val started = System.nanoTime()
    ScalaSource.onTastyThread(clazz, timeoutMillis = 300)({ Thread.sleep(10000); Some(1) }) shouldBe None
    (System.nanoTime() - started) should be < 5000000000L
    ScalaSource.onTastyThread(clazz)(Some(2)) shouldBe Some(Some(2))
  }

  it should "say whether the answer for a class is settled" in {
    val clazz = classOf[JavaReflectUtilsTestGeneric[_]]
    ScalaSource.of(clazz)
    ScalaSource.isSettled(clazz) shouldBe true
    class NeverAskedAbout
    ScalaSource.isSettled(classOf[NeverAskedAbout]) shouldBe false
  }

  "a value kept when settled" should "be worked out again until the answer it was worked out from is settled" in {
    val settled = new java.util.concurrent.atomic.AtomicBoolean(false)
    val computes = new java.util.concurrent.atomic.AtomicInteger()
    val value = new ScalaSource.KeptWhenSettled(settled.get)(computes.incrementAndGet())
    value.get shouldBe 1
    value.get shouldBe 2
    settled.set(true)
    value.get shouldBe 3
    value.get shouldBe 3
  }

  it should "not keep a value worked out while its answer was still unsettled, even if it settled meanwhile" in {
    // Another caller can settle the answer while this one is still working from a failed read.
    val settled = new java.util.concurrent.atomic.AtomicBoolean(false)
    val computes = new java.util.concurrent.atomic.AtomicInteger()
    val value = new ScalaSource.KeptWhenSettled(settled.get)({ val n = computes.incrementAndGet(); settled.set(true); n })
    value.get shouldBe 1
    value.get shouldBe 2
    value.get shouldBe 2
  }

  "ScalaSource.sourceConstructorParameters" should "find a class nested in a class, and one nested in an object, by where they are declared" in {
    def params(clazz: Class[_]) = ScalaSource.sourceConstructorParameters(clazz).map(_.map(_._1))
    params(classOf[JavaReflectUtilsTestOuter#Inner]) shouldBe Some(List("inClass"))
    params(classOf[JavaReflectUtilsTestOuter.InObject]) shouldBe Some(List("inObject"))
    params(classOf[JavaReflectUtilsTestOuter.Deeper.Deepest]) shouldBe Some(List("deepest"))
    ScalaSource.sourceMembers(JavaReflectUtilsTestOuter.Deeper.getClass).map(_.map(_.name)) shouldBe Some(Nil)
  }

  it should "give nothing for a class without TASTy" in {
    ScalaSource.sourceConstructorParameters(classOf[java.lang.StringBuilder]) shouldBe None
  }

  "a val the class overrides from its trait" should "count as the class's own, and a var of the trait not" in {
    val clazz = classOf[JavaReflectUtilsTestOverriding]
    JavaReflectUtils.sourceMethodsAndVals(clazz).map(_.getName).toSet shouldBe Set("kind")
    JavaReflectUtils.declaredValValues(new JavaReflectUtilsTestOverriding) shouldBe Map("kind" -> "own", "dotted.id" -> "dotted")
    JavaReflectUtils.toOther(new JavaReflectUtilsTestOverriding, classOf[JavaReflectUtilsTestOverridingCommons]) shouldBe
      JavaReflectUtilsTestOverridingCommons("own")
  }

  "toOther" should "give null for null" in {
    JavaReflectUtils.toOther(null, classOf[JavaReflectUtilsTestBaseCommons]) shouldBe null
  }

  "ScalaSource" should "tell a public method from a protected overload and look through type parameters" in {
    val clazz = classOf[JavaReflectUtilsTestOverloads]
    ScalaSource.isNonPublicMethod(clazz, "find", 1) shouldBe false
    ScalaSource.isNonPublicMethod(clazz, "find", 2) shouldBe true
    ScalaSource.isNonPublicMethod(clazz, "convert", 1) shouldBe true
    ScalaSource.emptyParenMethods(clazz) shouldBe Set("all")
  }
}

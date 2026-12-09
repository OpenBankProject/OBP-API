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

import org.scalatest.Tag
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import com.openbankproject.commons.model.{BankCommons, BankId, BankRoutingJson}

// B overrides A's annotated member; in `extends A with B`, B comes first in the linearization.
trait ReflectUtilsTestAnnotatedA {
  @OBPRequired(Array("fromA")) def label: String = "a"
}
trait ReflectUtilsTestAnnotatedB extends ReflectUtilsTestAnnotatedA {
  @OBPRequired(Array("fromB")) override def label: String = "b"
}
class ReflectUtilsTestAnnotatedC extends ReflectUtilsTestAnnotatedA with ReflectUtilsTestAnnotatedB

class ReflectUtilsTestLazyAnnotated {
  @optional lazy val note: String = "note"
}

class FieldsAndHelpers {
  val realField: String = "field-value"
  lazy val lazyField: String = "lazy-value"
  def helperMethod: String = "not-a-field"
}

// Values nested in an object, the shape of OBP's enumerations (CardReplacementReason.FIRST,
// StrongCustomerAuthentication.SMS). Used by nothing else, so the tests below are the first to
// reflect on them in this JVM.
sealed trait ReflectUtilsTestLetter
object ReflectUtilsTestLetter {
  case object Alpha extends ReflectUtilsTestLetter
  case object Beta extends ReflectUtilsTestLetter
  object NotACase extends ReflectUtilsTestLetter
}

// A Product that is not a case class, with an ordinary companion object: isCaseClass has to get
// past its Product check and reject it on the Mirror checks.
// Has the members of BankCommons but is no BankCommons, so toOther has to build one.
class ReflectUtilsTestBankLike {
  val bankId = BankId("bank-id")
  val shortName = "short"
  val fullName = "full"
  val logoUrl = "logo"
  val websiteUrl = "website"
  val bankRoutingScheme = "scheme"
  val bankRoutingAddress = "address"
  val swiftBic = "SWIFTBIC"
  val nationalIdentifier = "NATID"
  val bankRoutings: List[BankRoutingJson] = List(BankRoutingJson("BIC", "SWIFTBIC"))
}

class ReflectUtilsTestPlainProduct(val value: String) extends Product {
  def productArity: Int = 1
  def productElement(n: Int): Any = value
  def canEqual(that: Any): Boolean = that.isInstanceOf[ReflectUtilsTestPlainProduct]
}
object ReflectUtilsTestPlainProduct {
  def of(value: String): ReflectUtilsTestPlainProduct = new ReflectUtilsTestPlainProduct(value)
}

class ReflectUtilsTest extends AnyFlatSpec with Matchers {
  object ReflectUtilsTag extends Tag("ReflectUtils")

  case class Aperson(id: String, age: Int)
  case class Agroup(manager: Aperson, id: Int, members: List[Aperson])

  "getField" should "read a val, a lazy val and a method without parameters" taggedAs(ReflectUtilsTag) in {
    val obj = new FieldsAndHelpers
    ReflectUtils.getField(obj, "realField") shouldBe "field-value"
    ReflectUtils.getField(obj, "lazyField") shouldBe "lazy-value"
    ReflectUtils.getField(obj, "helperMethod") shouldBe "not-a-field"
  }

  "getNestedField" should "follow a path of names" taggedAs(ReflectUtilsTag) in {
    val group = Agroup(Aperson("m-id", 11), 3, Nil)
    ReflectUtils.getNestedField(group, "manager", "id") shouldBe "m-id"
  }

  "setField" should "set a val and give the value it held" taggedAs(ReflectUtilsTag) in {
    val person = Aperson("before", 1)
    ReflectUtils.setField(person, "id", "after") shouldBe "before"
    person.id shouldBe "after"
  }

  "getObject" should "find an object by its full name" taggedAs(ReflectUtilsTag) in {
    ReflectUtils.getObject("com.openbankproject.commons.util.ReflectUtilsTestLetter") should be theSameInstanceAs ReflectUtilsTestLetter
  }

  /**
   * BankCommons has a 10-field primary constructor and a 7-field auxiliary constructor
   * (bankId..bankRoutingAddress) whose parameter names are all real declared fields too.
   * Regression for building it with the auxiliary one.
   */
  "toOther" should "build a BankCommons using the 10-field primary constructor, not the 7-field auxiliary one" taggedAs(ReflectUtilsTag) in {
    val converted = ReflectUtils.toOther[BankCommons](new ReflectUtilsTestBankLike, classOf[BankCommons].getName)
    converted shouldBe BankCommons(BankId("bank-id"), "short", "full", "logo", "website", "scheme", "address",
      "SWIFTBIC", "NATID", List(BankRoutingJson("BIC", "SWIFTBIC")))
  }

  it should "give null for null, as before" taggedAs(ReflectUtilsTag) in {
    ReflectUtils.toOther[BankCommons](null, classOf[BankCommons].getName) shouldBe null
  }

  "isCaseClass" should "recognise a Scala 3 case class and case object, and nothing else" taggedAs(ReflectUtilsTag) in {
    ReflectUtils.isCaseClass(classOf[BankCommons]) shouldBe true // has its own companion
    ReflectUtils.isCaseClass(classOf[BankId]) shouldBe true
    ReflectUtils.isCaseClass(ReflectUtilsTestLetter.Alpha.getClass) shouldBe true
    ReflectUtils.isCaseClass(ReflectUtilsTestLetter.NotACase.getClass) shouldBe false
    ReflectUtils.isCaseClass(classOf[FieldsAndHelpers]) shouldBe false
    ReflectUtils.isCaseClass(classOf[ReflectUtilsTestPlainProduct]) shouldBe false
  }

  "getConstructorArgs" should "give the fields of a case class, and nothing for an object" taggedAs(ReflectUtilsTag) in {
    ReflectUtils.getConstructorArgs(Aperson("p", 2)) shouldBe Map("id" -> "p", "age" -> 2)
    ReflectUtils.getConstructorArgs(FieldNameApiVersions) shouldBe Map.empty
  }

  "getMemberAnnotations" should "take an inherited annotation from the parent that comes first in the linearization" taggedAs(ReflectUtilsTag) in {
    val annotations = ReflectUtils.getMemberAnnotations(classOf[ReflectUtilsTestAnnotatedC], classOf[OBPRequired]).toMap
    annotations("label").value.toList shouldBe List("fromB")
  }

  "getMemberAnnotations" should "find an annotation on a lazy val by the val's name" taggedAs(ReflectUtilsTag) in {
    ReflectUtils.getMemberAnnotations(classOf[ReflectUtilsTestLazyAnnotated], classOf[optional]).map(_._1) should contain ("note")
  }

  "JavaReflectUtils.fieldValues" should "include real vals/lazy vals but exclude an ordinary zero-arg def" taggedAs(ReflectUtilsTag) in {
    val values = JavaReflectUtils.fieldValues(new FieldsAndHelpers)
    values.get("realField") shouldBe Some("field-value")
    values.get("lazyField") shouldBe Some("lazy-value")
    values.get("helperMethod") shouldBe None
  }

  // The class file stores `data.bankId` as `data$u002EbankId`.
  it should "read a val whose name has a character Scala encodes" taggedAs(ReflectUtilsTag) in {
    JavaReflectUtils.fieldValues(FieldNameApiVersions).keySet shouldBe Set("data.bankId")
  }
}

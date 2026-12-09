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
import org.scalatest.Tag
import org.scalatest.matchers.Matcher
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers
import com.openbankproject.commons.model.{BankCommons, BankId, ProductAttributeCommons}

// Top-level, not a member of ReflectUtilsTest: an inner (path-dependent) class' reflected Type
// resolves to a refinement runtimeClass can't turn back into a java.lang.Class, which is exactly
// the failure getFieldValues's own fallback below is now defended against - keeping this class
// top-level here means the "should exclude a def" test below is actually exercising the field
// vs. method distinction, not that unrelated refinement-type failure mode.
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

class ReflectUtilsTest extends AnyFlatSpec with Matchers {
  object ReflectUtilsTag extends Tag("ReflectUtils")

  case class Aperson(id: String, age: Int)
  case class Agroup(manager: Aperson, id: Int, members: List[Aperson])

  "when modify Apersion#id to append suffix" should "all the not null id be end with suffix" taggedAs(ReflectUtilsTag) in {
    val members = List(Aperson(null, 10), Aperson("p1-id", 20), Aperson("p2-id", 3))
    val group = Agroup(Aperson("m-id", 11), 3, members)
    val someGroup = Some(group)

    val idSuffix = "---END"

    ReflectUtils.resetNestedFields(someGroup){
      case (fieldName, fieldType, fieldValue: String, ownerType) if(fieldName == "id" && ownerType =:= RuntimeTypes.of(classOf[Aperson])) =>
        fieldValue + idSuffix
    }

    group.manager.id should endWith (idSuffix)
    group.id shouldBe(3)
    group.members.head.id shouldBe null

    val endWithSuffix: Matcher[Aperson] = endWith(idSuffix).compose(_.id)
    every(members.tail) should endWithSuffix
  }

  /**
   * BankCommons has a 10-field primary constructor and a 7-field auxiliary constructor
   * (bankId..bankRoutingAddress) whose parameter names are all real declared fields too, so both
   * pass getPrimaryConstructor's "params are a subset of declared fields" filter. Regression for
   * picking the wrong one when the JVM's `alternatives` happens to return the auxiliary
   * constructor first.
   */
  "getPrimaryConstructor" should "resolve the 10-field primary constructor for BankCommons, not the 7-field auxiliary one" taggedAs(ReflectUtilsTag) in {
    val ctor = ReflectUtils.getPrimaryConstructor(RuntimeTypes.of(classOf[BankCommons]))
    ctor.paramLists.headOption.getOrElse(Nil).size shouldBe 10
  }

  /**
   * The zero-arg-method recovery clause added for Scala 3-compiled val/lazy-val members can't
   * tell a val-accessor from an ordinary def by shape alone - both are a zero-arg method declared
   * directly on the class. Regression for misreporting a genuine helper method as a field.
   */
  "getFieldValues" should "include real vals/lazy vals but exclude an ordinary zero-arg def" taggedAs(ReflectUtilsTag) in {
    val values = ReflectUtils.getFieldValues(new FieldsAndHelpers)()
    values.get("realField") shouldBe Some("field-value")
    values.get("lazyField") shouldBe Some("lazy-value")
    values.get("helperMethod") shouldBe None
  }

  "toOther" should "build a BankCommons using the 10-field primary constructor, not the 7-field auxiliary one" taggedAs(ReflectUtilsTag) in {
    val bank = BankCommons(
      bankId = BankId("bank-id"),
      shortName = "short",
      fullName = "full",
      logoUrl = "logo",
      websiteUrl = "website",
      bankRoutingScheme = "scheme",
      bankRoutingAddress = "address",
      swiftBic = "SWIFTBIC",
      nationalIdentifier = "NATID"
    )
    val converted = ReflectUtils.toOther[BankCommons](bank, RuntimeTypes.of(classOf[BankCommons]))
    converted.swiftBic shouldBe "SWIFTBIC"
    converted.nationalIdentifier shouldBe "NATID"
  }

  // scala-reflect builds a Scala 3 class from Java reflection, and the first lookup of a class
  // nested in an object used to fail with "no symbol could be loaded from class ...".
  "getType" should "load a case object nested in an object on the first call" taggedAs(ReflectUtilsTag) in {
    ReflectUtils.typeName(ReflectUtils.getType(ReflectUtilsTestLetter.Alpha)) shouldBe "Alpha"
    ReflectUtils.getFieldValues(ReflectUtilsTestLetter.Beta)() shouldBe Map.empty
  }

  "isCaseClass" should "recognise a Scala 3 case class and case object, and nothing else" taggedAs(ReflectUtilsTag) in {
    ReflectUtils.isCaseClass(RuntimeTypes.of(classOf[BankCommons])) shouldBe true // has its own companion
    ReflectUtils.isCaseClass(RuntimeTypes.of(classOf[BankId])) shouldBe true
    ReflectUtils.isCaseClass(ReflectUtils.getType(ReflectUtilsTestLetter.Alpha)) shouldBe true
    ReflectUtils.isCaseClass(ReflectUtils.getType(ReflectUtilsTestLetter.NotACase)) shouldBe false
    ReflectUtils.isCaseClass(RuntimeTypes.of(classOf[FieldsAndHelpers])) shouldBe false
  }

  // The class file stores `data.bankId` as `data$u002EbankId`.
  "getFieldValues" should "read a val whose name has a character Scala encodes" taggedAs(ReflectUtilsTag) in {
    ReflectUtils.getFieldValues(FieldNameApiVersions)().keySet shouldBe Set("data.bankId")
  }

  "getPrimaryConstructorParams" should "be empty for an object, which scala-reflect gives no constructor" taggedAs(ReflectUtilsTag) in {
    ReflectUtils.getPrimaryConstructorParams(ReflectUtils.getType(FieldNameApiVersions)) shouldBe Nil
    ReflectUtils.getConstructorArgs(FieldNameApiVersions) shouldBe Map.empty
  }

  // The class file erases Option[Boolean] to Option[Object]; the real argument is in the TASTy.
  "constructorParamType" should "recover a value type used as a type argument" taggedAs(ReflectUtilsTag) in {
    val tp = RuntimeTypes.of(classOf[ProductAttributeCommons])
    val isActive = ReflectUtils.getPrimaryConstructorParams(tp).find(_.name.toString == "isActive").get
    val recovered = ReflectUtils.constructorParamType(tp, isActive)
    recovered.typeArgs.map(_.typeSymbol.fullName) shouldBe List("scala.Boolean")
    recovered.typeConstructor.typeSymbol.fullName shouldBe "scala.Option"
  }

  "constructorParamType" should "read the class file once per parameter" taggedAs(ReflectUtilsTag) in {
    val tp = RuntimeTypes.of(classOf[ProductAttributeCommons])
    val isActive = ReflectUtils.getPrimaryConstructorParams(tp).find(_.name.toString == "isActive").get
    ReflectUtils.constructorParamType(tp, isActive) should be theSameInstanceAs ReflectUtils.constructorParamType(tp, isActive)
  }

  "getMemberAnnotations" should "take an inherited annotation from the parent that comes first in the linearization" taggedAs(ReflectUtilsTag) in {
    val annotations = ReflectUtils.getMemberAnnotations(classOf[ReflectUtilsTestAnnotatedC], classOf[OBPRequired]).toMap
    annotations("label").value.toList shouldBe List("fromB")
  }

  "getMemberAnnotations" should "find an annotation on a lazy val by the val's name" taggedAs(ReflectUtilsTag) in {
    ReflectUtils.getMemberAnnotations(classOf[ReflectUtilsTestLazyAnnotated], classOf[optional]).map(_._1) should contain ("note")
  }

  "getConstructorArgTypes" should "give the declared type argument, not the erased one" taggedAs(ReflectUtilsTag) in {
    import com.openbankproject.commons.model.ProductCode
    import com.openbankproject.commons.model.enums.ProductAttributeType
    val attribute = ProductAttributeCommons(BankId("b"), ProductCode("p"), "id", "n", ProductAttributeType.STRING, "v", Some(true))
    ReflectUtils.getConstructorArgTypes(attribute)("isActive").typeArgs.map(_.typeSymbol.fullName) shouldBe List("scala.Boolean")
  }
}

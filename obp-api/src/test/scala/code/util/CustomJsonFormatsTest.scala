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

package code.util

import com.openbankproject.commons.util.ClassTagExtraction.*
import scala.annotation.meta.getter
import org.json4s._
import com.openbankproject.commons.util.ApiVersion
import code.api.util.{ CustomJsonFormats}
import com.openbankproject.commons.util.OBPRequired
import com.openbankproject.commons.util.json
import org.json4s.JsonDSL._
import org.json4s.{Formats, JObject}
import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

case class FirstTypeForTest(val name: String, age: Option[Int])

case class WrappedFirstType(val oneField: String, firstType: FirstTypeForTest)

case class SecondTypeForTest(val name: String, age: Int) {
  def this(name: String) = this(name, 0)
}

class CustomJsonFormatsTest extends AnyFeatureSpec with Matchers with GivenWhenThen {
  implicit val formats: Formats = CustomJsonFormats.nullTolerateFormats

  Feature("test null value in JValue") {
    Scenario("json have all constructor param values") {
      val jsonStr =
        """
          |{
          |  "name": "zhangsan",
          |  "age": 12,
          |}
          |""".stripMargin
      val jValue = json.parse(jsonStr)
      val obj1 = jValue.extractAs[FirstTypeForTest]
      val obj2 = jValue.extractAs[SecondTypeForTest]

      val expectedFirst = FirstTypeForTest("zhangsan", Some(12))
      obj1 should  equal (expectedFirst)
      obj2 should  equal (SecondTypeForTest("zhangsan",12))

      val jObj: JObject = "firstType" -> jValue
      val wrappedFirstType = jObj.extractAs[WrappedFirstType]
      wrappedFirstType should  equal (WrappedFirstType(null, expectedFirst))
    }

    Scenario("json have missing required constructor param value") {
      val jsonStr =
        """
          |{
          |  "name": "zhangsan",
          |}
          |""".stripMargin
      val obj1 = json.parse(jsonStr).extractAs[FirstTypeForTest]
      val obj2 = json.parse(jsonStr).extractAs[SecondTypeForTest]

      obj1 should  equal (FirstTypeForTest("zhangsan", None))
      obj2 should  equal (SecondTypeForTest("zhangsan", 0))
    }


    Scenario("json have required constructor param value") {
      val jsonStr =
        """
          |{
          |  "age": 12,
          |}
          |""".stripMargin

      val j = json.parse(jsonStr)

      val obj1 = j.extractAs[FirstTypeForTest]
      j.extractAs[FirstTypeForTest]
      val obj2 = j.extractAs[SecondTypeForTest]

      obj1 should  equal (FirstTypeForTest(null, Some(12)))
      obj2 should  equal (SecondTypeForTest(null, 12))
    }
  }

  Feature("an obp-commons object that is not JsonAble") {
    Scenario("it is written as an empty object") {
      implicit val formats: Formats = CustomJsonFormats.formats
      json.Extraction.decompose(com.openbankproject.commons.model.CardAction) should equal (JObject(Nil))
    }
  }
}


// A Java annotation on an abstract val needs the getter target, or Scala 2 drops it.
trait Foo {
  @OBPRequired(value = Array("allVersion"))
  def name:String
  @(OBPRequired @getter)(value = Array("UKv2.0", "OBPv1.2.1", "OBPv1.4.0"))
  val age: Int
  @(OBPRequired @getter)(value = Array[String]())
  val email: String
}

case class Bar(@OBPRequired(value = Array("allVersion"), exclude = Array("OBPv3.0.0")) name: String, age: Int, email: String) extends Foo {
  def this(@OBPRequired name: String, @OBPRequired email: String) = this(name, 0, email)
}

package code.util

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

class FrozenTypeNamesTest extends AnyFlatSpec with Matchers {
  private val enums = "com.openbankproject.commons.model.enums"

  "FrozenTypeNames.normalize" should "spell an alias and the type it stands for the same way" in {
    FrozenTypeNames.normalize("scala.math.BigDecimal") shouldBe FrozenTypeNames.normalize("BigDecimal")
    FrozenTypeNames.normalize("scala.collection.immutable.Map[String,Int]") shouldBe "Map[String,Int]"
    FrozenTypeNames.normalize(s"$enums.CardAttributeType.Value") shouldBe s"$enums.CardAttributeType"
    FrozenTypeNames.normalize(s"Option[$enums.StrongCustomerAuthentication.SCA]") shouldBe s"Option[$enums.StrongCustomerAuthentication]"
  }

  it should "leave a different type different" in {
    FrozenTypeNames.normalize("scala.collection.immutable.ListMap") shouldBe "scala.collection.immutable.ListMap"
    FrozenTypeNames.normalize(s"$enums.Foo.Bar") should not be FrozenTypeNames.normalize(s"$enums.Foo.Baz")
  }
}

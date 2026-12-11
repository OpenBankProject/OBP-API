package com.openbankproject.commons.util

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

case class TypeShapeTestFields(
  count: Option[Int],
  amounts: List[Long],
  name: Option[String],
  rates: Map[String, Double],
  anything: Option[Any],
  size: Int,
  flags: Array[Option[Boolean]]
)(implicit val tag: String)

case class TypeShapeTestGeneric[T](value: Option[T])

// The auxiliary constructor has as many parameters as the primary one, with other types.
case class TypeShapeTestTwoConstructors(count: Option[Int], name: String) {
  def this(name: String, count: Int) = this(Some(count), name)
}

// Two classes C, each in an object B, inside one top-level object.
object TypeShapeTestDeep {
  object A { object B { case class C(first: Option[Int]) } }
  object D { object B { case class C(second: Option[Long]) } }
}

object TypeShapeTestHolder {
  case class Nested(id: Option[Long])
}

class TypeShapeTest extends AnyFlatSpec with Matchers {

  private def shapes(clazz: Class[_], all: Boolean = false) = TypeShape.constructorParameters(clazz, all).toMap

  "constructorParameters" should "read value-type arguments from the Scala signature" in {
    val params = shapes(classOf[TypeShapeTestFields])
    params("count") shouldBe TypeShape(classOf[Option[_]], List(TypeShape.of(classOf[Int])))
    params("amounts") shouldBe TypeShape(classOf[List[_]], List(TypeShape.of(classOf[Long])))
    params("name") shouldBe TypeShape(classOf[Option[_]], List(TypeShape.of(classOf[String])))
    params("rates") shouldBe TypeShape(classOf[Map[_, _]], List(TypeShape.of(classOf[String]), TypeShape.of(classOf[Double])))
    params("anything") shouldBe TypeShape(classOf[Option[_]], List(TypeShape.of(classOf[Object])))
    params("size") shouldBe TypeShape.of(classOf[Int])
    params("flags") shouldBe TypeShape(classOf[Array[Option[_]]], List(TypeShape(classOf[Option[_]], List(TypeShape.of(classOf[Boolean])))))
  }

  it should "keep the order of the first parameter list, or of all of them" in {
    TypeShape.constructorParameters(classOf[TypeShapeTestFields]).map(_._1) shouldBe
      List("count", "amounts", "name", "rates", "anything", "size", "flags")
    TypeShape.constructorParameters(classOf[TypeShapeTestFields], allParameterLists = true).map(_._1).last shouldBe "tag"
  }

  it should "read a class nested in an object" in {
    shapes(classOf[TypeShapeTestHolder.Nested])("id") shouldBe TypeShape(classOf[Option[_]], List(TypeShape.of(classOf[Long])))
  }

  it should "read a class nested deeper, told apart by every enclosing class" in {
    shapes(classOf[TypeShapeTestDeep.D.B.C]) shouldBe Map("second" -> TypeShape(classOf[Option[_]], List(TypeShape.of(classOf[Long]))))
    shapes(classOf[TypeShapeTestDeep.A.B.C]) shouldBe Map("first" -> TypeShape(classOf[Option[_]], List(TypeShape.of(classOf[Int]))))
  }

  it should "take a type parameter as Object, not as unknown" in {
    shapes(classOf[TypeShapeTestGeneric[_]])("value") shouldBe TypeShape(classOf[Option[_]], List(TypeShape.of(classOf[Object])))
  }

  it should "take the types from the Java constructor that has the parameters of the primary one" in {
    val constructors = classOf[TypeShapeTestTwoConstructors].getDeclaredConstructors.toList
    val names = List("count", "name")
    // Java gives the constructors in no fixed order, so try both.
    List(constructors, constructors.reverse).foreach { order =>
      JavaReflectUtils.constructorWithParameters(order, names).map(_.getParameterTypes.toList) shouldBe
        Some(List(classOf[Option[_]], classOf[String]))
    }
    shapes(classOf[TypeShapeTestTwoConstructors])("count") shouldBe TypeShape(classOf[Option[_]], List(TypeShape.of(classOf[Int])))
  }

  "of" should "leave a type argument that is Object in the Java signature unknown" in {
    val javaType = classOf[TypeShapeTestFields].getDeclaredConstructors.head.getGenericParameterTypes.head
    TypeShape.of(javaType) shouldBe TypeShape(classOf[Option[_]], List(TypeShape.unknown))
  }

  "simpleName" should "name objects and nested classes as Scala does" in {
    TypeShape.simpleName(TypeShapeTestHolder.getClass) shouldBe "TypeShapeTestHolder"
    TypeShape.simpleName(classOf[TypeShapeTestHolder.Nested]) shouldBe "Nested"
    TypeShape.fullName(classOf[TypeShapeTestHolder.Nested]) shouldBe "com.openbankproject.commons.util.TypeShapeTestHolder.Nested"
  }
}

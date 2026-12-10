package com.openbankproject.commons.util

import java.lang.reflect.{Modifier, Type => JavaType}

import scala.jdk.CollectionConverters._

/**
 * A type as the Swagger and JSON schema code needs it: its class and its type arguments.
 *
 * It is read from the Java generic signature, which scalac 2 and 3 both write. There a type argument that is a
 * Scala value type, such as the Int of Option[Int], is Object. Where the class has a Scala 2 signature, such a
 * type argument is read from it instead. A class compiled by Scala 3 has no such signature. There the type
 * argument is unknown (`known` is false), and the caller can take the type from an example value.
 */
final case class TypeShape(clazz: Class[_], args: List[TypeShape], known: Boolean = true) {

  /** Whether the class is the given class or a subclass of it. */
  def isA(other: Class[_]): Boolean = other.isAssignableFrom(clazz)

  /** A type argument; an unknown type when there is none at that index. */
  def arg(index: Int): TypeShape = args.lift(index).getOrElse(TypeShape.unknown)

  /** A type argument nested in this type, by its index at each level. */
  def arg(index: Int, more: Int*): TypeShape = more.foldLeft(arg(index))((current, i) => current.arg(i))

  /** The innermost first type argument, such as Foo for List[Option[Foo]]; the type itself when it has none. */
  def innermostFirstArg: TypeShape = args.headOption.map(_.innermostFirstArg).getOrElse(this)

  /** The types without type arguments at the bottom of this type, such as Foo and Bar for Map[Foo, List[Bar]]. */
  def leaves: List[TypeShape] = if (args.isEmpty) List(this) else args.flatMap(_.leaves)

  /** Whether the class is abstract: a trait, an abstract class, or a Scala value type such as Int. */
  def isAbstract: Boolean = Modifier.isAbstract(clazz.getModifiers)

  /** The name Scala gives the class, without its package or enclosing classes, such as Foo for object Foo. */
  def simpleName: String = TypeShape.simpleName(clazz)

  override def toString: String = {
    val name = if (known) clazz.getName else "?"
    if (args.isEmpty) name else args.mkString(s"$name[", ",", "]")
  }
}

object TypeShape {

  /** A type argument that the Java signature erased to Object and nothing else tells. */
  val unknown: TypeShape = TypeShape(classOf[Object], Nil, known = false)

  def of(clazz: Class[_]): TypeShape = TypeShape(clazz, Nil)

  /** The type from its Java generic type alone. */
  def of(tpe: JavaType): TypeShape = of(tpe, None)

  /** The class of a value, with a boxed number or boolean as its Scala value type: Int for java.lang.Integer. */
  def ofValue(value: Any): TypeShape = {
    val clazz = value.getClass
    of(boxedToValueType.getOrElse(clazz, clazz))
  }

  /**
   * The parameters of the primary constructor of the class, with their names as the bytecode writes them and their
   * types. Only the first parameter list, unless `allParameterLists`. The primary constructor is the first one the
   * class declares in its Scala signature; without a signature, the one with the most parameters.
   */
  def constructorParameters(clazz: Class[_], allParameterLists: Boolean = false): List[(String, TypeShape)] = {
    val javaConstructors = clazz.getDeclaredConstructors.toList
    def javaParameters(constructor: java.lang.reflect.Constructor[_]) =
      constructor.getParameters.toList.filterNot(_.getName == "$outer")
    Option(ScalaPickle.constructors(clazz)).flatMap(_.asScala.headOption) match {
      case Some(scalaConstructor) =>
        val lists = scalaConstructor.asScala.toList.map(_.asScala.toList)
        val all = lists.flatten
        val parameters = if (allParameterLists) all else lists.headOption.getOrElse(Nil)
        val javaTypes: List[JavaType] = JavaReflectUtils.constructorWithParameters(javaConstructors, all.map(_.name)) match {
          case Some(constructor) => javaParameters(constructor).map(_.getParameterizedType)
          case None => all.map(_ => classOf[Object])
        }
        parameters.zip(javaTypes).map { case (parameter, javaType) =>
          parameter.name -> of(javaType, Some(parameter.`type`))
        }
      case None =>
        javaConstructors.sortBy(-_.getParameterCount).headOption.toList.flatMap(javaParameters)
          .map(parameter => parameter.getName -> of(parameter.getParameterizedType, None))
    }
  }

  private def of(tpe: JavaType, scalaType: Option[ScalaPickle.ScalaType]): TypeShape = {
    val javaArgs = JavaTypes.typeArgs(tpe)
    val scalaArgs = scalaType.map(_.args.asScala.toList).filter(_.size == javaArgs.size)
    val args = javaArgs.zipWithIndex.map { case (arg, index) =>
      argument(arg, scalaArgs.map(_(index)))
    }
    TypeShape(JavaTypes.rawClass(tpe), args)
  }

  // Object in a Java signature may stand for a Scala value type, which only the Scala signature tells.
  private def argument(tpe: JavaType, scalaType: Option[ScalaPickle.ScalaType]): TypeShape =
    if (tpe != classOf[Object]) of(tpe, scalaType)
    else scalaType match {
      case Some(it) if valueTypes.contains(it.symbol) => of(valueTypes(it.symbol))
      case Some(it) if it.isTypeParameter || anyTypes.contains(it.symbol) => of(classOf[Object])
      case _ => unknown
    }

  private val valueTypes: Map[String, Class[_]] = Map(
    "scala.Int" -> classOf[Int], "scala.Long" -> classOf[Long], "scala.Boolean" -> classOf[Boolean],
    "scala.Double" -> classOf[Double], "scala.Float" -> classOf[Float], "scala.Short" -> classOf[Short],
    "scala.Byte" -> classOf[Byte], "scala.Char" -> classOf[Char], "scala.Unit" -> classOf[Unit])

  private val anyTypes = Set("scala.Any", "scala.AnyRef", "scala.AnyVal", "java.lang.Object")

  private val boxedToValueType: Map[Class[_], Class[_]] = Map(
    classOf[java.lang.Integer] -> classOf[Int], classOf[java.lang.Long] -> classOf[Long],
    classOf[java.lang.Boolean] -> classOf[Boolean], classOf[java.lang.Double] -> classOf[Double],
    classOf[java.lang.Float] -> classOf[Float], classOf[java.lang.Short] -> classOf[Short],
    classOf[java.lang.Byte] -> classOf[Byte], classOf[java.lang.Character] -> classOf[Char])

  /**
   * The name Scala gives a class, without its package or enclosing classes: Foo for object Foo, $anon for an
   * anonymous class. Like the name scala-reflect gave, it is the encoded name, as the bytecode writes it.
   */
  def simpleName(clazz: Class[_]): String =
    if (clazz.isAnonymousClass) "$anon"
    else {
      val javaName = try clazz.getSimpleName catch { case _: InternalError => clazz.getName.split('$').filter(_.nonEmpty).last }
      if (javaName.endsWith("$") && javaName.length > 1) javaName.dropRight(1) else javaName
    }

  /**
   * The full name Scala gives a class, with dots between the enclosing classes: a.b.Outer.Inner for a.b.Outer$Inner.
   * Like the name scala-reflect gave, it is the encoded name.
   */
  def fullName(clazz: Class[_]): String = Option(clazz.getEnclosingClass) match {
    case Some(outer) => s"${fullName(outer)}.${simpleName(clazz)}"
    case None => Option(clazz.getPackage).map(_.getName).filter(_.nonEmpty).map(_ + ".").getOrElse("") + simpleName(clazz)
  }
}

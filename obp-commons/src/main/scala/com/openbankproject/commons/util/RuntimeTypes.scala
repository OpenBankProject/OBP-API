package com.openbankproject.commons.util

import scala.reflect.runtime.{universe => ru}
import scala.reflect.runtime.universe._

/**
 * Builds scala-reflect `Type` values from classes and names at run time.
 *
 * `typeOf[T]` needs a `TypeTag` for `T`, and only the Scala 2 compiler can make one: Scala 3 does
 * not implement TypeTag synthesis. These helpers build the same `Type` from a `Class` or a
 * fully qualified name instead. They are ordinary method calls, so code that uses them compiles
 * under both Scala 2.13 and Scala 3. A type built here is equal (`=:=`) to the `typeOf[T]` it
 * replaces.
 *
 * {{{
 *   typeOf[Int]                       RuntimeTypes.IntTpe
 *   typeOf[String]                    RuntimeTypes.StringTpe
 *   typeOf[Customer]                  RuntimeTypes.of(classOf[Customer])
 *   typeOf[Option[Int]]               RuntimeTypes.applied(classOf[Option[_]], IntTpe)
 *   typeOf[Option[_]]                 RuntimeTypes.wildcard(classOf[Option[_]])
 *   typeOf[List[_]]                   RuntimeTypes.wildcardAlias("scala.package", "List")
 *   typeOf[JNull.type]                RuntimeTypes.singleton(JNull)
 * }}}
 */
object RuntimeTypes {

  // scala.reflect.internal.Flags.DEFERRED | EXISTENTIAL, the flags of the `_` in `Option[_]`.
  private final val ExistentialFlags = (1L << 4) | (1L << 35)

  private val mirror: ru.Mirror = ru.runtimeMirror(getClass.getClassLoader)

  val AnyTpe: Type = definitions.AnyTpe
  val BooleanTpe: Type = definitions.BooleanTpe
  val ByteTpe: Type = definitions.ByteTpe
  val ShortTpe: Type = definitions.ShortTpe
  val CharTpe: Type = definitions.CharTpe
  val IntTpe: Type = definitions.IntTpe
  val LongTpe: Type = definitions.LongTpe
  val FloatTpe: Type = definitions.FloatTpe
  val DoubleTpe: Type = definitions.DoubleTpe

  /** `scala.Predef.String`, the type that `typeOf[String]` gives. */
  lazy val StringTpe: Type = alias("scala.Predef", "String")
  /** `scala.BigDecimal`, an alias of `scala.math.BigDecimal`. */
  lazy val BigDecimalTpe: Type = alias("scala.package", "BigDecimal")
  /** `scala.BigInt`, an alias of `scala.math.BigInt`. */
  lazy val BigIntTpe: Type = alias("scala.package", "BigInt")

  /** The type of a class or trait that has no type parameters. */
  def of(clazz: Class[_]): Type = mirror.classSymbol(clazz).toType

  /** The type of a class or trait that has no type parameters, found by its fully qualified name. */
  def of(className: String): Type = mirror.staticClass(className).toType

  /** A generic class applied to type arguments, such as `Option[Int]`. */
  def applied(clazz: Class[_], args: Type*): Type =
    appliedType(mirror.classSymbol(clazz).toTypeConstructor, args.toList)

  /** A generic class with a wildcard for each type parameter, such as `Option[_]` or `Map[_, _]`. */
  def wildcard(clazz: Class[_]): Type = wildcardOf(mirror.classSymbol(clazz))

  // Arrays have their own helpers: `classOf[Array[_]]` erases to `classOf[Object]`, so the
  // class-based helpers above cannot see that an array was meant.

  /** `Array[_]`. */
  lazy val ArrayWildcardTpe: Type = wildcardOf(definitions.ArrayClass)

  /** An array of the given element type, such as `Array[Option[_]]`. */
  def arrayOf(element: Type): Type = appliedType(definitions.ArrayClass.toTypeConstructor, List(element))

  /** A type alias declared in an object, such as `scala.Predef.String`. */
  def alias(owner: String, name: String): Type = aliasSymbol(owner, name).toType

  /** A generic type alias applied to type arguments, such as `scala.package.List[String]`. */
  def appliedAlias(owner: String, name: String, args: Type*): Type =
    appliedType(aliasSymbol(owner, name).toTypeConstructor, args.toList)

  /** A generic type alias with a wildcard for each type parameter, such as `scala.package.List[_]`. */
  def wildcardAlias(owner: String, name: String): Type = wildcardOf(aliasSymbol(owner, name))

  /** The singleton type of an object, such as `JNull.type`. */
  def singleton(obj: AnyRef): Type = singletonOf(mirror.moduleSymbol(obj.getClass))

  /** The type of a member type declared in an object, such as `StrongCustomerAuthentication.Value`. */
  def memberOf(obj: AnyRef, name: String): Type = {
    val module = mirror.moduleSymbol(obj.getClass)
    val member = module.moduleClass.asClass.toType.member(TypeName(name))
    internal.typeRef(singletonOf(module), member, Nil)
  }

  private def aliasSymbol(owner: String, name: String): TypeSymbol = {
    val decl = mirror.staticModule(owner).moduleClass.asClass.toType.decl(TypeName(name))
    if (decl == NoSymbol) throw new ScalaReflectionException(s"type $name not found in $owner")
    decl.asType
  }

  // Built the way the Scala 2 compiler reifies `typeOf[Option[_]]`: one existentially bound type
  // per type parameter. `internal.existentialAbstraction` would be shorter, but it simplifies a
  // covariant wildcard to its bound, so `Option[_]` would become `Option[Any]`.
  private def wildcardOf(symbol: TypeSymbol): Type = {
    val quantified = symbol.typeParams.indices.toList.map { i =>
      val q = internal.reificationSupport.newNestedSymbol(symbol, TypeName("_" + "$" + (i + 1)),
        NoPosition, internal.reificationSupport.FlagsRepr(ExistentialFlags), false)
      internal.reificationSupport.setInfo(q, internal.typeBounds(definitions.NothingTpe, definitions.AnyTpe))
    }
    internal.existentialType(quantified, appliedType(symbol.toTypeConstructor, quantified.map(_.asType.toType)))
  }

  private def singletonOf(module: ModuleSymbol): Type =
    internal.singleType(internal.thisType(module.owner), module)
}

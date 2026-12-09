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

import java.util.concurrent.ConcurrentHashMap

import scala.jdk.CollectionConverters._
import scala.quoted.{Quotes, staging}
import scala.reflect.NameTransformer
import scala.util.control.NonFatal

/**
 * What the source of a class says that its class file does not: which members are protected or
 * private to a package, which methods have an empty parameter list, which members the class
 * declares itself rather than gets from a trait, and the Scala types of its constructor parameters,
 * including the value types a Java signature erases (Option[Int] is Option<Object> there).
 *
 * A class compiled by Scala 2 carries this in its Scala signature, which ScalaPickle reads. A class
 * compiled by Scala 3 carries it in its TASTy instead, which is read here through the quotes API of
 * the staging compiler: the same way json4s reads the field types of Scala 3 case classes. A class
 * with neither, such as a Java class, gets the answers Java reflection alone allows.
 *
 * Member names are encoded, as the bytecode writes them, like those ScalaPickle gives.
 */
object ScalaSource {

  /** What the source of one class declares. */
  final case class Info(
    /** The members the class declares itself, without those it gets from its traits. */
    declaredMembers: Set[String],
    /** The methods declared with an empty parameter list, `def f(): Int`. */
    emptyParenMethods: Set[String],
    /** The members that are private, protected or private to a package or class. */
    nonPublicMembers: Set[String],
    /** The lazy vals of the traits of the class that the class does not declare itself. */
    mixedInLazyVals: Set[String],
    /** The constructors, primary first, each as its parameter lists. */
    constructors: List[List[List[ScalaPickle.Parameter]]]
  )

  private val cache = new ConcurrentHashMap[Class[_], Option[Info]]()

  /** What the Scala 2 signature or the TASTy of the class says, or None when it has neither. */
  def of(clazz: Class[_]): Option[Info] = cache.computeIfAbsent(clazz, (it: Class[_]) => read(it))

  def declaredMembers(clazz: Class[_]): Option[Set[String]] = of(clazz).map(_.declaredMembers)
  def emptyParenMethods(clazz: Class[_]): Set[String] = of(clazz).map(_.emptyParenMethods).getOrElse(Set.empty)
  def nonPublicMembers(clazz: Class[_]): Set[String] = of(clazz).map(_.nonPublicMembers).getOrElse(Set.empty)
  def constructors(clazz: Class[_]): Option[List[List[List[ScalaPickle.Parameter]]]] = of(clazz).map(_.constructors)

  /** The lazy vals the class gets from its traits, for a Scala 2 class as its bytecode shows them. */
  def mixedInLazyVals(clazz: Class[_]): Set[String] =
    of(clazz).map(_.mixedInLazyVals).filter(_.nonEmpty)
      .getOrElse(MixinForwarders.mixedInLazyVals(clazz).asScala.toSet)

  private def read(clazz: Class[_]): Option[Info] =
    fromPickle(clazz).orElse(if (hasTasty(clazz)) fromTasty(clazz) else None)

  private def fromPickle(clazz: Class[_]): Option[Info] =
    Option(ScalaPickle.constructors(clazz)).map { constructors =>
      Info(
        declaredMembers = Option(ScalaPickle.declaredMembers(clazz)).map(_.asScala.toSet).getOrElse(Set.empty),
        emptyParenMethods = ScalaPickle.emptyParenMethods(clazz).asScala.toSet,
        nonPublicMembers = ScalaPickle.nonPublicMembers(clazz).asScala.toSet,
        mixedInLazyVals = MixinForwarders.mixedInLazyVals(clazz).asScala.toSet,
        constructors = constructors.asScala.toList.map(_.asScala.toList.map(_.asScala.toList))
      )
    }

  // The class written at the top of a source file: for a nested class, the outermost enclosing one.
  private def topLevel(clazz: Class[_]): Option[Class[_]] =
    try Option(clazz.getEnclosingClass) match {
      case Some(_) if clazz.isAnonymousClass || clazz.isLocalClass => None
      case Some(outer) => topLevel(outer)
      case None => Some(clazz)
    } catch { case _: LinkageError | _: SecurityException => None }

  // Scala 3 writes Foo.tasty beside Foo.class for a top-level class or object Foo; a nested class is in its file.
  private def hasTasty(clazz: Class[_]): Boolean = topLevel(clazz).exists { top =>
    val loader = Option(top.getClassLoader).getOrElse(ClassLoader.getSystemClassLoader)
    loader.getResource(top.getName.stripSuffix("$").replace('.', '/') + ".tasty") != null
  }

  // The compiler keeps the classpath it has opened, so the first class costs a few hundred
  // milliseconds and the next ones a few each. It may only ever be used from the thread that first
  // used it ("illegal multithreaded access to ContextBase"), so every read runs on this one thread.
  private given staging.Compiler = staging.Compiler.make(getClass.getClassLoader)

  private val tastyThread = java.util.concurrent.Executors.newSingleThreadExecutor { (task: Runnable) =>
    val thread = new Thread(task, "obp-tasty-reader")
    thread.setDaemon(true)
    thread
  }

  // A staging run compiles nothing; it only opens the TASTy of the classpath.
  private def fromTasty(clazz: Class[_]): Option[Info] =
    try tastyThread.submit(() => staging.withQuotes(readTasty(clazz))).get()
    catch { case NonFatal(_) => None }

  private def readTasty(clazz: Class[_])(using quotes: Quotes): Option[Info] = {
    import quotes.reflect._

    // The Scala path of a class: a.b.Outer.Inner for a.b.Outer$Inner, a.b.Holder.Nested for a.b.Holder$Nested. The
    // enclosing class Java reports for a class nested in an object is the companion class, without the final $.
    def scalaPath(c: Class[_]): String = Option(c.getEnclosingClass) match {
      case None => c.getName.stripSuffix("$")
      case Some(outer) => scalaPath(outer) + "." + c.getName.stripPrefix(outer.getName).stripPrefix("$").stripSuffix("$")
    }

    // The symbol of a class, or of the class of an object, found by its path.
    def classSymbol(c: Class[_]): Option[Symbol] = {
      val path = scalaPath(c)
      val symbol =
        if (c.getName.endsWith("$")) scala.util.Try(Symbol.requiredModule(path).moduleClass)
        else scala.util.Try(Symbol.classSymbol(path))
      symbol.toOption.filter(_.exists)
    }

    def encoded(name: String): String = NameTransformer.encode(name)

    def scalaType(tpe: TypeRepr): ScalaPickle.ScalaType = tpe.dealias match {
      case AnnotatedType(underlying, _) => scalaType(underlying)
      case ByNameType(underlying) => scalaType(underlying)
      case AppliedType(constructor, args) =>
        new ScalaPickle.ScalaType(constructor.typeSymbol.fullName, false, args.map(scalaType).asJava)
      case other =>
        val symbol = other.typeSymbol
        new ScalaPickle.ScalaType(symbol.fullName, symbol.isTypeParam || symbol.isAbstractType, java.util.Collections.emptyList())
    }

    def parameterLists(tpe: TypeRepr): List[List[ScalaPickle.Parameter]] = tpe match {
      case PolyType(_, _, result) => parameterLists(result)
      case MethodType(names, types, result) =>
        names.zip(types).map { case (name, paramType) => new ScalaPickle.Parameter(encoded(name), scalaType(paramType)) } ::
          parameterLists(result)
      case _ => Nil
    }

    classSymbol(clazz).map { cls =>
      val self = This(cls).tpe
      val declarations = cls.declarations
      def isNonPublic(symbol: Symbol) = !symbol.flags.is(Flags.Synthetic) && (
        symbol.flags.is(Flags.Private) || symbol.flags.is(Flags.Protected) ||
          symbol.privateWithin.isDefined || symbol.protectedWithin.isDefined)
      def isLazyVal(symbol: Symbol) = symbol.flags.is(Flags.Lazy) && !symbol.flags.is(Flags.Module)
      val declaredNames = declarations.map(it => encoded(it.name)).toSet
      val constructors = (cls.primaryConstructor :: declarations.filter(_.isClassConstructor))
        .filter(_.exists).distinct
        .map(constructor => parameterLists(self.memberType(constructor)))
      val traitLazyVals = self.baseClasses.drop(1).filter(_.flags.is(Flags.Trait))
        .flatMap(_.declarations).filter(isLazyVal).map(it => encoded(it.name)).toSet
      Info(
        declaredMembers = declaredNames,
        emptyParenMethods = declarations.filter(it => it.isDefDef && !it.isClassConstructor && it.paramSymss == List(Nil))
          .map(it => encoded(it.name)).toSet,
        nonPublicMembers = declarations.filter(isNonPublic).map(it => encoded(it.name)).toSet,
        mixedInLazyVals = traitLazyVals -- declaredNames,
        constructors = constructors
      )
    }
  }
}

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
    /** The same members, each with the number of its parameters, so that a public overload is told apart. */
    nonPublicMethods: Set[(String, Int)],
    /** The lazy vals of the traits of the class that the class does not declare itself. */
    mixedInLazyVals: Set[String],
    /** The constructors, primary first, each as its parameter lists. */
    constructors: List[List[List[ScalaPickle.Parameter]]]
  )

  private val cache = new ConcurrentHashMap[Class[_], Option[Info]]()

  /** What the Scala 2 signature or the TASTy of the class says, or None when it has neither. */
  def of(clazz: Class[_]): Option[Info] = cached(cache, clazz)(read)

  def declaredMembers(clazz: Class[_]): Option[Set[String]] = of(clazz).map(_.declaredMembers)
  def emptyParenMethods(clazz: Class[_]): Set[String] = of(clazz).map(_.emptyParenMethods).getOrElse(Set.empty)
  def nonPublicMembers(clazz: Class[_]): Set[String] = of(clazz).map(_.nonPublicMembers).getOrElse(Set.empty)

  /**
   * Whether the class declares a member of this name, with this many parameters in all its parameter lists, that is
   * private, protected or private to a package or class. An overload that is public and takes another number of
   * parameters is told apart. `name` may be given as the source writes it or as the class file does.
   */
  def isNonPublicMethod(clazz: Class[_], name: String, parameterCount: Int): Boolean =
    of(clazz).exists { info =>
      Set(name, NameTransformer.encode(name), NameTransformer.decode(name)).exists(it => info.nonPublicMethods.contains(it -> parameterCount))
    }
  def constructors(clazz: Class[_]): Option[List[List[List[ScalaPickle.Parameter]]]] = of(clazz).map(_.constructors)

  /**
   * A type as the source writes it, for tools that write Scala source, such as the connector
   * generators. Nothing is expanded: OBPReturnType[Box[Bank]] stays that, not the Future it stands for.
   *
   * @param fullName   the full name of the type the source names, aliases included
   * @param simpleName its name as it is written where its package is imported: the bare name, or
   *                   Owner.Name for a type that is a member of an object, such as
   *                   StrongCustomerAuthentication.SCA or ChallengeType.Value
   * @param className  the full name of the class it stands for once aliases are expanded, as the
   *                   JVM names it (a.b.Outer$Inner), or the name of a type parameter
   */
  final case class SourceType(fullName: String, simpleName: String, className: String, args: List[SourceType])

  /** A def, val or var a class declares, as the source writes it, with the names of its type parameters. */
  final case class SourceMember(name: String, parameterLists: List[List[(String, SourceType)]],
                                resultType: SourceType, isDef: Boolean, isNonPublic: Boolean, isAbstract: Boolean,
                                typeParameters: List[String] = Nil)

  private val sourceMemberCache = new ConcurrentHashMap[(Class[_], Boolean), Option[List[SourceMember]]]()
  private val sourceConstructorCache = new ConcurrentHashMap[Class[_], Option[List[(String, SourceType)]]]()

  /**
   * The defs, vals and vars a Scala 3 class declares, in the order of its source, with their
   * names as the source writes them. None for a class without TASTy.
   *
   * @param expandAliases whether to give each type with its aliases expanded, at every level:
   *                      OBPReturnType[Box[Bank]] as Future[(Box[Bank], Option[CallContext])], and a
   *                      type member such as StrongCustomerAuthentication.SCA as the class it stands for
   */
  def sourceMembers(clazz: Class[_], expandAliases: Boolean = false): Option[List[SourceMember]] =
    cached(sourceMemberCache, (clazz, expandAliases))(key => onTastyThread(key._1)(readSourceMembers(key._1, key._2)))

  /** The parameters of the first parameter list of the primary constructor of a Scala 3 class. */
  def sourceConstructorParameters(clazz: Class[_]): Option[List[(String, SourceType)]] =
    cached(sourceConstructorCache, clazz)(it => onTastyThread(it)(readSourceConstructor(it)))

  /** The lazy vals the class gets from its traits, for a Scala 2 class as its bytecode shows them. */
  def mixedInLazyVals(clazz: Class[_]): Set[String] =
    of(clazz).map(_.mixedInLazyVals).filter(_.nonEmpty)
      .getOrElse(MixinForwarders.mixedInLazyVals(clazz).asScala.toSet)

  private def read(clazz: Class[_]): Option[Option[Info]] = fromPickle(clazz) match {
    case found @ Some(_) => Some(found)
    case None => fromTasty(clazz)
  }

  // The answer for a key, read once. A read that failed (None) is not cached, so the next call tries
  // again: computeIfAbsent records nothing when the function gives null.
  private[util] def cached[K, T](cache: ConcurrentHashMap[K, Option[T]], key: K)(read: K => Option[Option[T]]): Option[T] =
    Option(cache.computeIfAbsent(key, (it: K) => read(it).orNull)).flatten

  private def fromPickle(clazz: Class[_]): Option[Info] =
    Option(ScalaPickle.constructors(clazz)).map { constructors =>
      Info(
        declaredMembers = Option(ScalaPickle.declaredMembers(clazz)).map(_.asScala.toSet).getOrElse(Set.empty),
        emptyParenMethods = ScalaPickle.emptyParenMethods(clazz).asScala.toSet,
        nonPublicMembers = ScalaPickle.nonPublicMembers(clazz).asScala.toSet,
        nonPublicMethods = ScalaPickle.nonPublicMethods(clazz).asScala.toSet.map { (key: String) =>
          val slash = key.lastIndexOf('/')
          key.substring(0, slash) -> key.substring(slash + 1).toInt
        },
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
  private def fromTasty(clazz: Class[_]): Option[Option[Info]] = onTastyThread(clazz)(readTasty(clazz))

  // Some(answer) when the TASTy was read or the class has none, None when the read failed or took longer than
  // timeoutMillis. A read given up is cancelled, so that it does not hold the thread every read runs on; the first
  // read opens the classpath and takes a few hundred milliseconds, the others a few each.
  private[util] def onTastyThread[T](clazz: Class[_], timeoutMillis: Long = 60000L)(read: Quotes ?=> Option[T]): Option[Option[T]] =
    if (!hasTasty(clazz)) Some(None)
    else {
      val task = tastyThread.submit(() => staging.withQuotes(read))
      try Some(task.get(timeoutMillis, java.util.concurrent.TimeUnit.MILLISECONDS))
      catch { case NonFatal(_) => task.cancel(true); None }
    }

  /**
   * Whether `of` has an answer for the class that will not change: false before the class is asked about,
   * and after a read that failed, which the next call tries again.
   */
  def isSettled(clazz: Class[_]): Boolean = cache.containsKey(clazz)

  /**
   * A value worked out from what ScalaSource reads, kept once `settled` holds and worked out again while it
   * does not. Keeping it unconditionally, in a lazy val, would keep the answer of a read that failed for the
   * life of the process. `settled` is asked before the value is worked out: another caller can settle the
   * answer while this one is still working from a failed read, and that value must not be kept.
   */
  final class KeptWhenSettled[T](settled: => Boolean)(compute: => T) {
    @volatile private var kept: Option[T] = None
    def get: T = kept.getOrElse {
      val settledBefore = settled
      val value = compute
      if (settledBefore) kept = Some(value)
      value
    }
  }

  // The symbol of a class, or of the class of an object. A top-level one is found by its name, a
  // nested one among the declarations of the class it is nested in, one level at a time: a.b.Outer
  // is not a prefix the compiler can resolve to a class nested in the class Outer. Java reports the
  // class without the final $ as the enclosing class of a class nested in an object: the companion
  // class, or for an object without one the class that only forwards to it. So every level keeps
  // both the class and the object of its name, and the search goes on in each of them.
  private def classSymbol(c: Class[_])(using quotes: Quotes): Option[quotes.reflect.Symbol] = {
    import quotes.reflect._
    def isObject(k: Class[_]) = k.getName.endsWith("$")
    def existing(symbol: => Symbol): Option[Symbol] = scala.util.Try(symbol).toOption.filter(_.exists)
    // The symbols of the class and the object of this name, the one the class file is for first.
    def find(k: Class[_]): List[Symbol] = {
      val (classes, objects) = Option(k.getEnclosingClass) match {
        case None =>
          val name = k.getName.stripSuffix("$")
          (existing(Symbol.classSymbol(name)).toList, existing(Symbol.requiredModule(name).moduleClass).toList)
        case Some(outer) =>
          val name = NameTransformer.decode(k.getName.stripPrefix(outer.getName).stripPrefix("$").stripSuffix("$"))
          val declarations = find(outer).flatMap(_.declarations).filter(_.name == name)
          (declarations.filter(it => it.isClassDef && !it.flags.is(Flags.Module)),
            declarations.filter(it => it.isTerm && it.flags.is(Flags.Module)).map(_.moduleClass).filter(_.exists))
      }
      if (isObject(k)) objects ++ classes else classes ++ objects
    }
    find(c).headOption
  }

  private def readSourceMembers(clazz: Class[_], expand: Boolean)(using quotes: Quotes): Option[List[SourceMember]] = {
    import quotes.reflect._
    classSymbol(clazz).map { cls =>
      val self = This(cls).tpe
      cls.declarations
        // a default argument's getter, such as getTransactions$default$4, is not written in the source
        .filter(it => (it.isDefDef || it.isValDef) && !it.isClassConstructor && !it.name.contains("$default$") &&
          !it.flags.is(Flags.Synthetic) && !it.flags.is(Flags.Module))
        .map { member =>
          val memberType = self.memberType(member)
          val typeParameters = memberType match {
            case PolyType(names, _, _) => names
            case _ => Nil
          }
          val (lists, result) = sourceParameterLists(memberType, expand)
          SourceMember(member.name, lists, sourceType(result, expand), member.isDefDef,
            member.flags.is(Flags.Private) || member.flags.is(Flags.Protected) ||
              member.privateWithin.isDefined || member.protectedWithin.isDefined,
            member.flags.is(Flags.Deferred), typeParameters)
        }
    }
  }

  private def readSourceConstructor(clazz: Class[_])(using quotes: Quotes): Option[List[(String, SourceType)]] = {
    import quotes.reflect._
    classSymbol(clazz).filter(_.primaryConstructor.exists).map { cls =>
      sourceParameterLists(This(cls).tpe.memberType(cls.primaryConstructor), expand = false)._1.headOption.getOrElse(Nil)
    }
  }

  private def sourceParameterLists(using quotes: Quotes)(tpe: quotes.reflect.TypeRepr, expand: Boolean)
      : (List[List[(String, SourceType)]], quotes.reflect.TypeRepr) = {
    import quotes.reflect._
    tpe match {
      case PolyType(_, _, result) => sourceParameterLists(result, expand)
      case MethodType(names, types, result) =>
        val (rest, finalResult) = sourceParameterLists(result, expand)
        (names.zip(types.map(sourceType(_, expand))) :: rest, finalResult)
      case ByNameType(result) => (Nil, result)
      case other => (Nil, other)
    }
  }

  // scalac's names for the class of an object and for members of objects carry a $: a.b.Obj$.Inner.
  private def scalaName(fullName: String): String = fullName.replace("$.", ".").stripSuffix("$")

  private def sourceType(using quotes: Quotes)(tpe: quotes.reflect.TypeRepr, expand: Boolean = false): SourceType = {
    import quotes.reflect._

    // The JVM name of a class: its package with dots, then its enclosing classes joined with $.
    def jvmName(symbol: Symbol): String =
      if (symbol.isTypeParam || symbol.isAbstractType || !symbol.isClassDef) symbol.name
      else if (symbol.owner.isPackageDef) {
        val pkg = symbol.owner.fullName
        if (pkg == "<root>" || pkg == "<empty>") symbol.name else s"$pkg.${symbol.name}"
      }
      else {
        val owner = jvmName(symbol.owner)
        if (owner.endsWith("$")) owner + symbol.name else s"$owner$$${symbol.name}"
      }

    // Owner.Name for a type that is a member of an object, the bare name otherwise.
    def simpleName(t: TypeRepr): String = t match {
      case TypeRef(prefix: TermRef, name) if prefix.termSymbol.flags.is(Flags.Module) && !prefix.termSymbol.isPackageDef =>
        s"${prefix.termSymbol.name}.$name"
      case other => other.typeSymbol.name
    }

    def fullName(t: TypeRepr): String = t match {
      case TypeRef(prefix: TermRef, name) if prefix.termSymbol.flags.is(Flags.Module) && !prefix.termSymbol.isPackageDef =>
        s"${scalaName(prefix.termSymbol.fullName)}.$name"
      case other => scalaName(other.typeSymbol.fullName)
    }

    (if (expand) tpe.dealias else tpe) match {
      case AnnotatedType(underlying, _) => sourceType(underlying, expand)
      case ByNameType(underlying) => sourceType(underlying, expand)
      case AppliedType(constructor, args) =>
        SourceType(fullName(constructor), simpleName(constructor), jvmName(tpe.dealias.typeSymbol), args.map(sourceType(_, expand)))
      // A type parameter of the constructor or method whose type this is: the type refers to the
      // parameter by its place, and typeSymbol would give the class of its upper bound.
      case ref: ParamRef =>
        val name = ref.binder match {
          case PolyType(names, _, _) => names(ref.paramNum)
          case TypeLambda(names, _, _) => names(ref.paramNum)
          case _ => ref.show
        }
        SourceType(name, name, name, Nil)
      // A type parameter of the class, where a member uses it
      case other if other.typeSymbol.isTypeParam =>
        val name = other.typeSymbol.name
        SourceType(name, name, name, Nil)
      case other =>
        SourceType(fullName(other), simpleName(other), jvmName(other.dealias.typeSymbol), Nil)
    }
  }

  private def readTasty(clazz: Class[_])(using quotes: Quotes): Option[Info] = {
    import quotes.reflect._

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
        // a type parameter list such as the [A] of `def all[A](): List[A]` does not count as a parameter list
        emptyParenMethods = declarations.filter(it => it.isDefDef && !it.isClassConstructor &&
            it.paramSymss.filterNot(list => list.nonEmpty && list.forall(_.isTypeParam)) == List(Nil))
          .map(it => encoded(it.name)).toSet,
        nonPublicMembers = declarations.filter(isNonPublic).map(it => encoded(it.name)).toSet,
        // The parameters of all term parameter lists, as the method in the class file takes them.
        nonPublicMethods = declarations.filter(isNonPublic).map { it =>
          encoded(it.name) -> it.paramSymss.filterNot(_.exists(_.isTypeParam)).map(_.size).sum
        }.toSet,
        mixedInLazyVals = traitLazyVals -- declaredNames,
        constructors = constructors
      )
    }
  }
}

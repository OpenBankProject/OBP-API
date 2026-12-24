package code.bankconnectors

import com.openbankproject.commons.util.{JavaReflectUtils, ScalaSource}

import java.lang.reflect.{Method, Modifier}
import scala.reflect.NameTransformer

/**
 * The methods of Connector and of its implementations that can be called as connector methods,
 * found with Java reflection. A connector method is public in Scala, takes parameters in its first
 * parameter list and is not the accessor of a default argument.
 */
private[bankconnectors] object ConnectorMethods {

  private def sourceName(method: Method): String = NameTransformer.decode(method.getName)

  // The classes and interfaces a class or interface extends, directly or not.
  private def supertypes(clazz: Class[_]): List[Class[_]] = {
    val direct = Option(clazz.getSuperclass).toList ++ clazz.getInterfaces
    (direct ++ direct.flatMap(supertypes)).distinct
  }

  private def overridesAMember(method: Method, owner: Class[_]): Boolean =
    supertypes(owner).exists { it =>
      try { it.getDeclaredMethod(method.getName, method.getParameterTypes: _*); true }
      catch { case _: NoSuchMethodException => false }
    }

  // `definedIn` is the class or trait the method is written in: its Scala signature tells which methods are public.
  private def isCallable(method: Method, definedIn: Class[_]): Boolean = {
    val name = sourceName(method)
    Modifier.isPublic(method.getModifiers) && !Modifier.isStatic(method.getModifiers) && !method.isBridge &&
      !method.isSynthetic && method.getParameterCount > 0 && !name.contains("$default$") && !ScalaSource.isNonPublicMethod(definedIn, name, method.getParameterCount) &&
      !method.getName.contains("$_setter_$") // the setter scalac adds for a val of a trait is not a member in Scala
  }

  private val declared = new ScalaSource.KeptWhenSettled(ScalaSource.isSettled(classOf[Connector]))({
    classOf[Connector].getDeclaredMethods.toList
      .filter(it => isCallable(it, classOf[Connector]) && !overridesAMember(it, classOf[Connector]))
      .map(it => sourceName(it) -> it)
      .toMap
  })

  /** The methods Connector declares itself, rather than overrides, by name. */
  def declaredByConnector: Map[String, Method] = declared.get

  /**
   * The methods that override a member of a supertype, by name. They may be written in a connector
   * class, its superclasses or the traits it mixes in. The methods of Connector itself are left out.
   * scalac gives the class a forwarder for each method of a trait it does not write itself. A
   * forwarder counts as the trait's method.
   */
  def overriddenIn(clazz: Class[_]): Map[String, Method] = {
    // Every Scala object has equals, == and !=, which override the members of Any, so they have always been
    // listed, for example by GET /system/connector-method-names. Only equals is a method in the bytecode.
    val equals = classOf[Object].getMethod("equals", classOf[Object])
    val membersOfAny = Map("equals" -> equals, "==" -> equals, "!=" -> equals)
    val methods = declaredIn(clazz)
    // Read every class the methods are defined in, even one with no method isCallable gets as far as asking
    // ScalaSource about, so that isSettledFor holds once this has run.
    methods.flatMap(_._2).distinct.filter(_ != classOf[Connector]).foreach(ScalaSource.nonPublicMembers)
    methods.flatMap { case (method, definedIn) =>
      definedIn
        .filter(it => it != classOf[Connector] && isCallable(method, it) && overridesAMember(method, it))
        .map(_ => sourceName(method) -> method)
    }.toMap ++ membersOfAny
  }

  /**
   * Whether what Connector declares and what overriddenIn(clazz) works out will no longer change: every class
   * whose ScalaSource answer they read has a settled one.
   */
  def isSettledFor(clazz: Class[_]): Boolean =
    ScalaSource.isSettled(classOf[Connector]) &&
      declaredIn(clazz).flatMap(_._2).filter(_ != classOf[Connector]).distinct.forall(ScalaSource.isSettled)

  // The methods of the class and its superclasses, the most general class first, each with the class or trait
  // that defines it: a forwarder counts as the method of its trait.
  private def declaredIn(clazz: Class[_]): List[(Method, Option[Class[_]])] = {
    val classes = Iterator.iterate[Class[_]](clazz)(_.getSuperclass).takeWhile(it => it != null && it != classOf[Object]).toList
    classes.reverse.flatMap { owner =>
      owner.getDeclaredMethods.toList.map { method =>
        method -> (if (JavaReflectUtils.isMixinForwarder(method)) traitOfForwarder(owner, method) else Some(owner))
      }
    }
  }

  // The trait whose method a forwarder calls: the most specific one that implements it.
  private def traitOfForwarder(owner: Class[_], forwarder: Method): Option[Class[_]] = {
    val implementing = supertypes(owner).filter(_.isInterface).filter { it =>
      try { !Modifier.isAbstract(it.getDeclaredMethod(forwarder.getName, forwarder.getParameterTypes: _*).getModifiers) }
      catch { case _: NoSuchMethodException => false }
    }
    implementing.find(it => implementing.forall(other => other == it || !it.isAssignableFrom(other)))
  }
}

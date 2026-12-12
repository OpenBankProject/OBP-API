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

import com.openbankproject.commons.util.{ReflectUtils, ScalaSource}
import com.openbankproject.commons.util.ScalaSource.SourceType

/**
 * The field types of OBP classes, read from their TASTy, for the frozen-structure tests.
 *
 * The frozen snapshots were written with scala-reflect, so `text` spells a type the way its
 * Type.toString did: without the `scala.`, `scala.Predef.` and `java.lang.` prefixes, type
 * arguments joined by "," and tuples as `(A, B)`. A type parameter is written as its name.
 */
object FrozenSourceTypes {

  def text(tp: SourceType): String = {
    // org.json4s.JsonAST holds aliases of the classes in org.json4s, such as JsonAST.JValue.
    val fullName = tp.fullName.replace(".package.", ".").replace("org.json4s.JsonAST.", "org.json4s.")
    val name = List("scala.Predef.", "scala.", "java.lang.")
      .collectFirst { case prefix if fullName.startsWith(prefix) && !fullName.stripPrefix(prefix).contains('.') => fullName.stripPrefix(prefix) }
      .getOrElse(fullName)
    if (tp.args.isEmpty) name
    else if (name.matches("Tuple\\d+")) tp.args.map(text).mkString("(", ", ", ")")
    else tp.args.map(text).mkString(s"$name[", ",", "]")
  }

  /** The name of a class as Scala source writes it: a.b.Outer.Inner, not a.b.Outer$Inner. */
  def typeName(clazz: Class[_]): String = clazz.getName.replace('$', '.').stripSuffix(".")

  /** The parameters of the primary constructor of a Scala 3 class, with their declared types. */
  def fields(clazz: Class[_]): List[(String, SourceType)] = ScalaSource.sourceConstructorParameters(clazz).getOrElse(Nil)

  def fieldTypeNames(clazz: Class[_]): Map[String, String] = fields(clazz).map { case (name, tp) => name -> text(tp) }.toMap

  /** The class a type stands for, or None for a type parameter or a class that cannot be loaded. */
  def classOf(tp: SourceType): Option[Class[_]] =
    if (tp.className.contains('.')) ReflectUtils.forClassOption(tp.className) else None

  /** The innermost type argument, following the first argument at each level: Option[List[A]] gives A. */
  @annotation.tailrec
  def deepestArgument(tp: SourceType): SourceType = if (tp.args.isEmpty) tp else deepestArgument(tp.args.head)

  /** `clazz` and the OBP classes its fields hold, at any depth. */
  def withNestedObpClasses(clazz: Class[_]): Set[Class[_]] = {
    def walk(current: Class[_], seen: Set[Class[_]]): Set[Class[_]] =
      if (seen.contains(current)) seen
      else fields(current).flatMap(it => classOf(deepestArgument(it._2))).filter(ReflectUtils.isObpClass)
        .foldLeft(seen + current)((acc, nested) => walk(nested, acc))
    walk(clazz, Set.empty)
  }
}

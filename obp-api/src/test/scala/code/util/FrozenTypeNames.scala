package code.util

import java.util.regex.Matcher

/**
 * Spells a frozen field type without its aliases, so that a structure frozen from a Scala 2 class
 * and the same structure read from a Scala 3 class compare equal.
 *
 * A Scala 3 class has no Scala 2 signature, so scala-reflect reads its fields through Java
 * reflection, where every type alias has already been replaced by the type it stands for:
 * BigDecimal is scala.math.BigDecimal, Map is scala.collection.immutable.Map, and the value
 * alias of an enumeration (CardAttributeType.Value, StrongCustomerAuthentication.SCA) is the
 * enumeration's own type. The type itself has not changed, only its spelling.
 */
object FrozenTypeNames {
  private val scalaAliases = List(
    "scala.math.BigDecimal" -> "BigDecimal",
    "scala.math.BigInt" -> "BigInt",
    "scala.collection.immutable.Map" -> "Map",
    "scala.collection.immutable.Set" -> "Set",
    "scala.collection.immutable.List" -> "List",
    "scala.collection.immutable.Seq" -> "Seq"
  )

  // A type named after an enumeration object's member is the alias of that enumeration's values.
  private val enumerationValueAlias = """(com\.openbankproject\.commons\.model\.enums\.\w+)\.\w+""".r

  def normalize(typeName: String): String = {
    val withoutScalaAliases = scalaAliases.foldLeft(typeName) { case (name, (full, alias)) => name.replace(full, alias) }
    enumerationValueAlias.replaceAllIn(withoutScalaAliases, m => Matcher.quoteReplacement(m.group(1)))
  }

  def normalize(fields: Map[String, String]): Map[String, String] =
    fields.map { case (name, typeName) => name -> normalize(typeName) }
}

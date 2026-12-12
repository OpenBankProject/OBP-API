package code.util

import java.util.regex.{Matcher, Pattern}

/**
 * Spells a frozen field type without its aliases, so that a structure frozen from a Scala 2 class
 * and the same structure read from a Scala 3 class compare equal.
 *
 * The snapshots were written over time, partly from Scala 2 classes and partly through Java
 * reflection, where every type alias has already been replaced by the type it stands for:
 * BigDecimal as scala.math.BigDecimal, Map as scala.collection.immutable.Map, and the value alias
 * of an enumeration (CardAttributeType.Value, StrongCustomerAuthentication.SCA) as the
 * enumeration's own type. The current side, read from TASTy by FrozenSourceTypes, keeps the
 * aliases. The type itself is the same in either spelling; only its spelling differs.
 */
object FrozenTypeNames {
  private val scalaAliases = List(
    "scala.math.BigDecimal" -> "BigDecimal",
    "scala.math.BigInt" -> "BigInt",
    "scala.collection.immutable.Map" -> "Map",
    "scala.collection.immutable.Set" -> "Set",
    "scala.collection.immutable.List" -> "List",
    "scala.collection.immutable.Seq" -> "Seq"
  ).map { case (full, alias) => ("\\b" + Pattern.quote(full) + "\\b(?!\\.)").r -> alias }

  // The value aliases the enumerations in model.enums declare: OBPEnumeration's Value, and the
  // `type X = Value` of each scala.Enumeration there.
  private val enumerationValueAliases = List("Value", "SCA", "SCAStatus", "ROLE", "TransactionRequestStatus",
    "AccountAccessRequestStatus", "DynamicChangeRequestStatus", "DynamicChangeRequestOperation",
    "DynamicChangeRequestTargetType", "AccountRoutingScheme")
  private val enumerationValueAlias =
    ("""(com\.openbankproject\.commons\.model\.enums\.\w+)\.(""" + enumerationValueAliases.mkString("|") + """)\b""").r

  def normalize(typeName: String): String = {
    val withoutScalaAliases = scalaAliases.foldLeft(typeName) { case (name, (full, alias)) => full.replaceAllIn(name, alias) }
    enumerationValueAlias.replaceAllIn(withoutScalaAliases, m => Matcher.quoteReplacement(m.group(1)))
  }

  def normalize(fields: Map[String, String]): Map[String, String] =
    fields.map { case (name, typeName) => name -> normalize(typeName) }
}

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

package code.abacrule

import code.api.util.{APIUtil, DoobieUtil}
import com.openbankproject.commons.model._
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import net.liftweb.common.{Box, Empty, Full}
import net.liftweb.util.Helpers.tryo

import java.util.Date

/**
 * The languages an ABAC rule can be written in.
 *
 * Scala rules are compiled into the running server, so they are allowed only when allow_user_generated_scala_code=true.
 * CEL (Common Expression Language) rules cannot run loops, call out or change anything, so they are allowed on every instance.
 * A rule saved before rule languages existed has no language stored, and is a Scala rule.
 */
object AbacRuleLanguage {
  val Scala = "scala"
  val Cel = "cel"
  val all: List[String] = List(Scala, Cel)

  /** The language as stored and compared: trimmed and lower case, with a missing or blank value meaning Scala. */
  def normalise(ruleLanguage: String): String =
    Option(ruleLanguage).map(_.trim.toLowerCase).filter(_.nonEmpty).getOrElse(Scala)

  /** The language a request asks for (Scala when it does not say), or Empty when it names a language that does not exist. */
  def fromRequest(ruleLanguage: Option[String]): Box[String] = {
    val language = normalise(ruleLanguage.orNull)
    if (all.contains(language)) Full(language) else Empty
  }

  /**
   * The hash a maker/checker approval is bound to. It covers the language as well as the code, so changing only the
   * language of an approved rule needs a new approval.
   *
   * A Scala rule keeps the hash of its code alone, the form every approval was made in before rule languages existed,
   * so those approvals stay valid. Every other language uses APIUtil.dynamicCodeHash, which starts with the language name.
   */
  def codeHash(ruleLanguage: String, ruleCode: String): String = {
    val code = Option(ruleCode).getOrElse("")
    normalise(ruleLanguage) match {
      case Scala => APIUtil.sha256Hex(code)
      case language => APIUtil.dynamicCodeHash(language, code)
    }
  }
}

trait AbacRuleTrait {
  def abacRuleId: String
  def ruleName: String
  def ruleCode: String
  /** See AbacRuleLanguage: "scala" or "cel". */
  def ruleLanguage: String
  def isActive: Boolean
  def description: String
  def policy: String
  def createdByUserId: String
  def updatedByUserId: String
}

/**
 * One ABAC rule.
 *
 * `policy` is a comma-joined tag list in a single column, which is why the by-policy queries filter
 * in memory rather than in SQL — a LIKE would match a policy name that is a substring of another.
 *
 * The table has three plain indexes and no unique one, though abacRuleId is the handle the update
 * and delete key off and getAbacRuleByName reads by rulename, so two rules may share a name.
 * Pre-existing; the lookups pin id ASC so which row wins is deterministic.
 */
case class AbacRule(
  abacRuleId: String,
  ruleName: String,
  ruleCode: String,
  // Empty on rows saved before rule languages existed; ruleLanguage reads those as Scala.
  storedRuleLanguage: Option[String],
  isActive: Boolean,
  description: String,
  policy: String,
  createdByUserId: String,
  updatedByUserId: String,
  // Maker/checker: AbacRuleLanguage.codeHash of the language and code a checker approved. When
  // maker/checker is enabled for ABAC_RULE the engine refuses to compile a rule whose current
  // hash differs from this. isActive above already existed on this entity.
  approvedHash: Option[String] = None
) extends AbacRuleTrait {
  override def ruleLanguage: String = AbacRuleLanguage.normalise(storedRuleLanguage.orNull)
  /** The hash of the rule's language and code as they are now (see AbacRuleLanguage.codeHash). */
  def currentCodeHash: String = AbacRuleLanguage.codeHash(storedRuleLanguage.orNull, ruleCode)
}

object AbacRule {

  private val selectColumns =
    fr"""SELECT abacruleid, rulename, rulecode, rulelanguage, isactive, description, policy, createdbyuserid,
                updatedbyuserid, approvedhash
         FROM abacrule"""

  private type Row = (Option[String], Option[String], Option[String], Option[String], Option[Boolean],
    Option[String], Option[String], Option[String], Option[String], Option[String])

  private def fromRow(row: Row): AbacRule = row match {
    case (abacRuleId, ruleName, ruleCode, ruleLanguage, isActive, description, policy, createdByUserId,
          updatedByUserId, approvedHash) =>
        // MappedBoolean read a NULL column as false - `data openOr false`, with a NULL
        // setting `data = Empty` - so it never failed the read and never returned the
        // field's declared defaultValue. Binding the column as Option keeps both halves.
      AbacRule(abacRuleId.orNull, ruleName.orNull, ruleCode.orNull, ruleLanguage, isActive.getOrElse(false),
        description.orNull, policy.orNull, createdByUserId.orNull, updatedByUserId.orNull,
        approvedHash)
  }

  private def query(condition: Fragment): List[AbacRule] =
    DoobieUtil.runQuery((selectColumns ++ condition).query[Row].to[List]).map(fromRow)

  private def one(condition: Fragment): Box[AbacRule] =
    query(condition ++ DoobieUtil.firstRowOf(fr"ORDER BY id ASC")).headOption match {
      case Some(row) => Full(row)
      case None => Empty
    }

  def insert(ruleName: String, ruleCode: String, ruleLanguage: String, description: String, policy: String,
             isActive: Boolean, createdBy: String): AbacRule = {
    val language = AbacRuleLanguage.normalise(ruleLanguage)
    val abacRuleId = APIUtil.generateUUID()
    val now = new java.sql.Timestamp(System.currentTimeMillis())
    DoobieUtil.runUpdate(
      sql"""INSERT INTO abacrule
            (abacruleid, rulename, rulecode, rulelanguage, isactive, description, policy, createdbyuserid,
             updatedbyuserid, createdat, updatedat)
            VALUES ($abacRuleId, $ruleName, $ruleCode, $language, $isActive, $description, $policy,
             $createdBy, $createdBy, $now, $now)"""
        .update.run)
    AbacRule(abacRuleId, ruleName, ruleCode, Some(language), isActive, description, policy, createdBy, createdBy)
  }

  /** createdByUserId is deliberately left alone — only updatedByUserId moves on an edit. */
  def update(abacRuleId: String, ruleName: String, ruleCode: String, ruleLanguage: String, description: String,
             policy: String, isActive: Boolean, updatedBy: String): Box[AbacRule] = {
    val language = AbacRuleLanguage.normalise(ruleLanguage)
    DoobieUtil.runUpdate(
      sql"""UPDATE abacrule SET rulename = $ruleName, rulecode = $ruleCode, rulelanguage = $language,
              description = $description, policy = $policy, isactive = $isActive,
              updatedbyuserid = $updatedBy,
              updatedat = ${new java.sql.Timestamp(System.currentTimeMillis())}
            WHERE abacruleid = $abacRuleId""".update.run)
    findById(abacRuleId)
  }

  def findById(abacRuleId: String): Box[AbacRule] = one(fr"WHERE abacruleid = $abacRuleId")

  def findByName(ruleName: String): Box[AbacRule] = one(fr"WHERE rulename = $ruleName")

  def findAll(): List[AbacRule] = query(fr"ORDER BY id ASC")

  def findAllActive(): List[AbacRule] = query(fr"WHERE isactive = ${true} ORDER BY id ASC")

  // ── Maker/checker write helpers (upstream commit 5d4af81c3) ────────────────────────────────
  // An ABAC rule's approved hash covers its RuleCode, not a method body: the engine refuses to
  // compile a rule whose current code hash differs from the one a checker approved.

  def setApproved(abacRuleId: String, hash: String, makeActive: Boolean = true): Boolean =
    DoobieUtil.runUpdate(
      sql"""UPDATE abacrule SET approvedhash = ${Option(hash)}, isactive = CASE WHEN $makeActive = ${true} THEN ${true} ELSE isactive END
            WHERE abacruleid = $abacRuleId""".update.run) == 1

  def setActive(abacRuleId: String, active: Boolean): Boolean =
    DoobieUtil.runUpdate(
      sql"""UPDATE abacrule SET isactive = $active WHERE abacruleid = $abacRuleId""".update.run) == 1

  def findAllWithoutApprovedHash(): List[AbacRule] =
    query(fr"WHERE approvedhash IS NULL OR approvedhash = '' ORDER BY id ASC")

  def delete(abacRuleId: String): Boolean =
    DoobieUtil.runUpdate(sql"DELETE FROM abacrule WHERE abacruleid = $abacRuleId".update.run) > 0

  def deleteAll(): Unit = {
    DoobieUtil.runUpdate(sql"DELETE FROM abacrule".update.run)
    ()
  }
}

trait AbacRuleProvider {
  def getAbacRuleById(ruleId: String): Box[AbacRuleTrait]
  def getAbacRuleByName(ruleName: String): Box[AbacRuleTrait]
  def getAllAbacRules(): List[AbacRuleTrait]
  def getActiveAbacRules(): List[AbacRuleTrait]
  def getAbacRulesByPolicy(policy: String): List[AbacRuleTrait]
  def getActiveAbacRulesByPolicy(policy: String): List[AbacRuleTrait]
  def createAbacRule(
    ruleName: String,
    ruleCode: String,
    ruleLanguage: String,
    description: String,
    policy: String,
    isActive: Boolean,
    createdBy: String
  ): Box[AbacRuleTrait]
  def updateAbacRule(
    ruleId: String,
    ruleName: String,
    ruleCode: String,
    ruleLanguage: String,
    description: String,
    policy: String,
    isActive: Boolean,
    updatedBy: String
  ): Box[AbacRuleTrait]
  def deleteAbacRule(ruleId: String): Box[Boolean]
}

object MappedAbacRuleProvider extends AbacRuleProvider {

  override def getAbacRuleById(ruleId: String): Box[AbacRuleTrait] = AbacRule.findById(ruleId)

  override def getAbacRuleByName(ruleName: String): Box[AbacRuleTrait] = AbacRule.findByName(ruleName)

  override def getAllAbacRules(): List[AbacRuleTrait] = AbacRule.findAll()

  override def getActiveAbacRules(): List[AbacRuleTrait] = AbacRule.findAllActive()

  // policy is a comma-joined tag list in one column, so membership is decided in memory: a SQL LIKE
  // would also match a policy name that is a substring of another.
  override def getAbacRulesByPolicy(policy: String): List[AbacRuleTrait] =
    AbacRule.findAll().filter { rule =>
      Option(rule.policy).exists(_.split(",").map(_.trim).contains(policy))
    }

  override def getActiveAbacRulesByPolicy(policy: String): List[AbacRuleTrait] =
    AbacRule.findAllActive().filter { rule =>
      Option(rule.policy).exists(_.split(",").map(_.trim).contains(policy))
    }

  override def createAbacRule(
    ruleName: String,
    ruleCode: String,
    ruleLanguage: String,
    description: String,
    policy: String,
    isActive: Boolean,
    createdBy: String
  ): Box[AbacRuleTrait] =
    tryo(AbacRule.insert(ruleName, ruleCode, ruleLanguage, description, policy, isActive, createdBy))

  override def updateAbacRule(
    ruleId: String,
    ruleName: String,
    ruleCode: String,
    ruleLanguage: String,
    description: String,
    policy: String,
    isActive: Boolean,
    updatedBy: String
  ): Box[AbacRuleTrait] =
    for {
      _ <- AbacRule.findById(ruleId)
      updatedRule <- tryo(AbacRule.update(ruleId, ruleName, ruleCode, ruleLanguage, description, policy, isActive,
        updatedBy)).flatMap(identity)
    } yield updatedRule

  override def deleteAbacRule(ruleId: String): Box[Boolean] =
    for {
      _ <- AbacRule.findById(ruleId)
      deleted <- tryo(AbacRule.delete(ruleId))
    } yield deleted
}

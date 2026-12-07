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

import code.api.util.APIUtil
import com.openbankproject.commons.model._
import net.liftweb.common.{Box, Empty, Full}
import net.liftweb.mapper._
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

class AbacRule extends AbacRuleTrait with LongKeyedMapper[AbacRule] with IdPK with CreatedUpdated {
  def getSingleton: AbacRule.type = AbacRule

  object AbacRuleId extends MappedString(this, 255) {
    override def defaultValue = APIUtil.generateUUID()
  }
  object RuleName extends MappedString(this, 255) 
  object RuleCode extends MappedText(this) 
  // Empty on rows saved before rule languages existed; ruleLanguage reads those as Scala
  object RuleLanguage extends MappedString(this, 16) {
    override def defaultValue = AbacRuleLanguage.Scala
  }
  object IsActive extends MappedBoolean(this) {
    override def defaultValue = true
  }
  object Description extends MappedText(this) 
  object Policy extends MappedText(this)
  object CreatedByUserId extends MappedString(this, 255) 
  object UpdatedByUserId extends MappedString(this, 255)
  // Maker/checker: AbacRuleLanguage.codeHash of the RuleLanguage and RuleCode that a checker approved. When
  // maker/checker is enabled for ABAC_RULE the engine refuses to compile a rule whose current hash differs from this.
  object ApprovedHash extends MappedString(this, 64)

  override def abacRuleId: String = AbacRuleId.get
  override def ruleName: String = RuleName.get
  override def ruleCode: String = RuleCode.get
  override def ruleLanguage: String = AbacRuleLanguage.normalise(RuleLanguage.get)
  /** The hash of the rule's language and code as they are now (see AbacRuleLanguage.codeHash). */
  def currentCodeHash: String = AbacRuleLanguage.codeHash(RuleLanguage.get, RuleCode.get)
  override def isActive: Boolean = IsActive.get
  override def description: String = Description.get
  override def policy: String = Policy.get
  override def createdByUserId: String = CreatedByUserId.get
  override def updatedByUserId: String = UpdatedByUserId.get
}

object AbacRule extends AbacRule with LongKeyedMetaMapper[AbacRule] {
  override def dbIndexes: List[BaseIndex[AbacRule]] = Index(AbacRuleId) :: Index(RuleName) :: Index(CreatedByUserId) :: super.dbIndexes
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
  
  override def getAbacRuleById(ruleId: String): Box[AbacRuleTrait] = {
    AbacRule.find(By(AbacRule.AbacRuleId, ruleId))
  }

  override def getAbacRuleByName(ruleName: String): Box[AbacRuleTrait] = {
    AbacRule.find(By(AbacRule.RuleName, ruleName))
  }

  override def getAllAbacRules(): List[AbacRuleTrait] = {
    AbacRule.findAll()
  }

  override def getActiveAbacRules(): List[AbacRuleTrait] = {
    AbacRule.findAll(By(AbacRule.IsActive, true))
  }

  override def getAbacRulesByPolicy(policy: String): List[AbacRuleTrait] = {
    AbacRule.findAll().filter { rule =>
      Option(rule.policy).exists(_.split(",").map(_.trim).contains(policy))
    }
  }

  override def getActiveAbacRulesByPolicy(policy: String): List[AbacRuleTrait] = {
    AbacRule.findAll(By(AbacRule.IsActive, true)).filter { rule =>
      Option(rule.policy).exists(_.split(",").map(_.trim).contains(policy))
    }
  }

  override def createAbacRule(
    ruleName: String,
    ruleCode: String,
    ruleLanguage: String,
    description: String,
    policy: String,
    isActive: Boolean,
    createdBy: String
  ): Box[AbacRuleTrait] = {
    tryo {
      AbacRule.create
        .RuleName(ruleName)
        .RuleCode(ruleCode)
        .RuleLanguage(AbacRuleLanguage.normalise(ruleLanguage))
        .Description(description)
        .Policy(policy)
        .IsActive(isActive)
        .CreatedByUserId(createdBy)
        .UpdatedByUserId(createdBy)
        .saveMe()
    }
  }

  override def updateAbacRule(
    ruleId: String,
    ruleName: String,
    ruleCode: String,
    ruleLanguage: String,
    description: String,
    policy: String,
    isActive: Boolean,
    updatedBy: String
  ): Box[AbacRuleTrait] = {
    for {
      rule <- AbacRule.find(By(AbacRule.AbacRuleId, ruleId))
      updatedRule <- tryo {
        rule
          .RuleName(ruleName)
          .RuleCode(ruleCode)
          .RuleLanguage(AbacRuleLanguage.normalise(ruleLanguage))
          .Description(description)
          .Policy(policy)
          .IsActive(isActive)
          .UpdatedByUserId(updatedBy)
          .saveMe()
      }
    } yield updatedRule
  }

  override def deleteAbacRule(ruleId: String): Box[Boolean] = {
    for {
      rule <- AbacRule.find(By(AbacRule.AbacRuleId, ruleId))
      deleted <- tryo(rule.delete_!)
    } yield deleted
  }
}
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

import code.entitlement.Entitlement
import com.openbankproject.commons.model._
import com.openbankproject.commons.model.enums.AccountAttributeType
import net.liftweb.common.{Failure, Full}
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

import java.util.Date

/** Checks the CEL rule language on its own: no server, no database. */
class AbacCelTest extends AnyFeatureSpec with Matchers {

  private val authenticatedUser: User = UserCommons(UserPrimaryKey(1L), "user-id-1", "alice", "obp", "alice@example.com", "Alice")

  private def entitlement(role: String): Entitlement = new Entitlement {
    override def entitlementId: String = s"entitlement-$role"
    override def bankId: String = ""
    override def userId: String = "user-id-1"
    override def roleName: String = role
    override def createdByProcess: String = "test"
    override def entitlementRequestId: Option[String] = None
    override def groupId: Option[String] = None
    override def grantedByUserId: Option[String] = None
  }

  private def account(balance: BigDecimal): BankAccount = BankAccountCommons(
    AccountId("account-id-1"), "CURRENT", balance, "EUR", "Main account", "Main", "123", BankId("bank-id-1"),
    new Date(), "branch-1", List(AccountRouting("IBAN", "DE89370400440532013000")), Nil, "Alice")

  private def accountAttribute(name: String, value: String): AccountAttribute = AccountAttributeCommons(
    BankId("bank-id-1"), AccountId("account-id-1"), ProductCode("product"), s"attribute-$name", name, AccountAttributeType.STRING, value)

  /** Compile a rule and run it with the given account, account attributes and roles; Left holds a compile or run error. */
  private def run(ruleCode: String, accountOpt: Option[BankAccount] = None, accountAttributes: List[AccountAttribute] = Nil,
                  roles: List[String] = Nil): Either[String, Boolean] =
    AbacCel.compile(ruleCode) match {
      case Full(rule) =>
        try Right(rule(authenticatedUser, Nil, Nil, roles.map(entitlement),
          None, Nil, Nil, Nil, None, Nil, None, Nil,
          accountOpt, accountAttributes, None, Nil, None, Nil, None, Nil, None))
        catch { case e: Exception => Left(s"run error: ${e.getMessage}") }
      case Failure(message, _, _) => Left(message)
      case other => Left(s"unexpected: $other")
    }

  Feature("CEL rules are checked when they are compiled") {

    Scenario("a misspelt field is refused") {
      val result = run("account != null && account.balanse < 0")
      result.isLeft should be(true)
      result.left.get should include("Field reference not found")
    }

    Scenario("an unknown variable is refused") {
      run("accountOpt != null").left.get should include("Field reference not found")
    }

    Scenario("a rule that does not give true or false is refused") {
      run("account.balance").left.get should include("Type mismatch")
    }

    Scenario("comparing text with a number is refused") {
      run("account.accountType == 5").left.get should include("Type mismatch")
    }

    Scenario("a syntax error is refused with its position") {
      val message = run("account.balance < 0 &&").left.get
      message should include("Syntax error")
      message should include("1:")
    }
  }

  Feature("CEL rules see a view of the data") {

    Scenario("a rule reads the account and compares a decimal balance with a whole number") {
      run("account != null && account.balance < 0", accountOpt = Some(account(BigDecimal("-5.25")))) should be(Right(true))
      run("account != null && account.balance < 0", accountOpt = Some(account(BigDecimal("10")))) should be(Right(false))
    }

    Scenario("a missing account is null, so a rule that checks for null first denies") {
      run("account != null && account.balance < 0") should be(Right(false))
    }

    Scenario("reading a field of a missing account is an error, which denies") {
      run("account.balance < 0").isLeft should be(true)
    }

    Scenario("lists of attributes and roles are checked with exists") {
      val rule = """authenticatedUserEntitlements.exists(e, e.roleName == "CanReadAccountsAtOneBank") && accountAttributes.exists(a, a.name == "tier" && a.value in ["gold", "platinum"])"""
      run(rule, accountAttributes = List(accountAttribute("tier", "gold")), roles = List("CanReadAccountsAtOneBank")) should be(Right(true))
      run(rule, accountAttributes = List(accountAttribute("tier", "bronze")), roles = List("CanReadAccountsAtOneBank")) should be(Right(false))
      run(rule, accountAttributes = List(accountAttribute("tier", "gold"))) should be(Right(false))
    }

    Scenario("account routings and the authenticated user can be read") {
      run("""account != null && account.accountRoutings.exists(r, r.scheme == "IBAN" && r.address.startsWith("DE")) && authenticatedUser.emailAddress.endsWith("@example.com")""",
        accountOpt = Some(account(BigDecimal("1")))) should be(Right(true))
    }

    Scenario("an optional field with no value is left out, so has() reports it missing") {
      run("has(authenticatedUser.createdByConsentId)") should be(Right(false))
      run("!authenticatedUser.isConsentUser") should be(Right(true))
    }
  }

  Feature("CEL rules that always give true are found") {

    Scenario("constant and tautological rules are always true") {
      List("true", "1 == 1", "\"a\" == \"a\"", "!false", "account.balance < 0 || true", "account.balance < 0 || 2 > 1").foreach { ruleCode =>
        withClue(ruleCode) { AbacCel.check(ruleCode).exists(AbacCel.isAlwaysTrue) should be(true) }
      }
    }

    Scenario("rules that depend on the data are not") {
      List("false", "account != null && account.balance < 0", "account.balance < 0 && true", "authenticatedUser.userId == \"user-id-1\"").foreach { ruleCode =>
        withClue(ruleCode) { AbacCel.check(ruleCode).exists(AbacCel.isAlwaysTrue) should be(false) }
      }
    }
  }

  Feature("The documented CEL examples are valid") {

    Scenario("every example in AbacCel.examples compiles and is not always true") {
      AbacCel.examples.foreach { case (ruleName, _, ruleCode, _) =>
        withClue(ruleName) {
          AbacCel.check(ruleCode).isDefined should be(true)
          AbacCel.check(ruleCode).exists(AbacCel.isAlwaysTrue) should be(false)
        }
      }
    }
  }

  Feature("The rule language and its approval hash") {

    Scenario("a missing or blank language means Scala, and an unknown one is refused") {
      AbacRuleLanguage.fromRequest(None) should be(Full(AbacRuleLanguage.Scala))
      AbacRuleLanguage.fromRequest(Some(" CEL ")) should be(Full(AbacRuleLanguage.Cel))
      AbacRuleLanguage.fromRequest(Some("javascript")).isDefined should be(false)
      AbacRuleLanguage.normalise(null) should be(AbacRuleLanguage.Scala)
    }

    Scenario("a Scala rule keeps the hash of its code alone, and the same code in CEL has a different hash") {
      val ruleCode = "authenticatedUser.userId == \"user-id-1\""
      AbacRuleLanguage.codeHash(AbacRuleLanguage.Scala, ruleCode) should be(code.api.util.APIUtil.sha256Hex(ruleCode))
      AbacRuleLanguage.codeHash(null, ruleCode) should be(code.api.util.APIUtil.sha256Hex(ruleCode))
      AbacRuleLanguage.codeHash(AbacRuleLanguage.Cel, ruleCode) should not be AbacRuleLanguage.codeHash(AbacRuleLanguage.Scala, ruleCode)
    }
  }
}

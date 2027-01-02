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

package code.api.v6_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{canCreateAbacRule, canExecuteAbacRule, canUpdateAbacRule}
import code.api.util.ErrorMessages
import code.api.util.ErrorMessages.UserHasMissingRoles
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class AbacRuleTests extends V600ServerSetup with DefaultUsers {

  override def beforeAll(): Unit = {
    super.beforeAll()
    // Force creation of multiple users so the statistical permissiveness check
    // has a meaningful sample (>1 user). Without this, a rule matching only
    // resourceUser1's email looks "100% permissive" in an otherwise empty DB.
    val _ = (resourceUser1, resourceUser2, resourceUser3, resourceUser4)
  }

  override def afterAll(): Unit = {
    super.afterAll()
  }

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations6_0_0.executeAbacRule))
  object ApiEndpoint2 extends Tag(nameOf(Implementations6_0_0.executeAbacPolicy))
  object ApiEndpoint3 extends Tag(nameOf(Implementations6_0_0.createAbacRule))
  object ApiEndpoint4 extends Tag(nameOf(Implementations6_0_0.updateAbacRule))

  /**
   * Helper to create an ABAC rule via the API and return its ID.
   */
  private def createAbacRuleViaApi(
    ruleName: String,
    ruleCode: String,
    policy: String = "account-access",
    isActive: Boolean = true,
    description: String = "Test rule",
    ruleLanguage: Option[String] = None
  ): String = {
    Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
    val createJson = CreateAbacRuleJsonV600(
      rule_name = ruleName,
      rule_code = ruleCode,
      description = description,
      policy = policy,
      is_active = isActive,
      rule_language = ruleLanguage
    )
    val request = (v6_0_0_Request / "management" / "abac-rules").POST <@ (user1)
    val response = makePostRequest(request, write(createJson))
    response.code should equal(201)
    (response.body \ "abac_rule_id").extractAs[String]
  }

  // ==================== executeAbacRule Tests ====================

  Feature(s"Assuring that endpoint executeAbacRule works as expected - $VersionOfApi") {

    Scenario("Anonymous access should be rejected", ApiEndpoint1, VersionOfApi) {
      When("We make the request without authentication")
      val request = (v6_0_0_Request / "management" / "abac-rules" / "some-rule-id" / "execute").POST
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))
      Then("We should get a 401")
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }

    Scenario("Authenticated user without CanExecuteAbacRule role should be rejected", ApiEndpoint1, VersionOfApi) {
      When("We make the request without the required role")
      val request = (v6_0_0_Request / "management" / "abac-rules" / "some-rule-id" / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))
      Then("We should get a 403")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should equal(UserHasMissingRoles + canExecuteAbacRule)
    }

    Scenario("Execute a non-existent rule should return error", ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canExecuteAbacRule.toString)
      When("We execute a rule that does not exist")
      val request = (v6_0_0_Request / "management" / "abac-rules" / "non-existent-id" / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))
      Then("We should get a 404")
      response.code should equal(404)
    }

    Scenario("Execute an allow-all rule should return true", ApiEndpoint1, VersionOfApi) {
      val ruleId = createAbacRuleViaApi("allow-all-test", s"""authenticatedUser.emailAddress == "${resourceUser1.emailAddress}"""")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canExecuteAbacRule.toString)

      When("We execute the allow-all rule")
      val request = (v6_0_0_Request / "management" / "abac-rules" / ruleId / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))

      Then("We should get a 200 with result = true")
      response.code should equal(200)
      val result = response.body.extractAs[AbacRuleResultJsonV600]
      result.result should equal(true)
    }

    Scenario("Execute a deny-all rule should return false", ApiEndpoint1, VersionOfApi) {
      val ruleId = createAbacRuleViaApi("deny-all-test", "false")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canExecuteAbacRule.toString)

      When("We execute the deny-all rule")
      val request = (v6_0_0_Request / "management" / "abac-rules" / ruleId / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))

      Then("We should get a 200 with result = false")
      response.code should equal(200)
      val result = response.body.extractAs[AbacRuleResultJsonV600]
      result.result should equal(false)
    }

    Scenario("Execute rule with explicit authenticated_user_id", ApiEndpoint1, VersionOfApi) {
      val ruleId = createAbacRuleViaApi("auth-user-test", s"""authenticatedUser.emailAddress == "${resourceUser1.emailAddress}"""")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canExecuteAbacRule.toString)

      When("We execute the rule providing an explicit authenticated_user_id")
      val request = (v6_0_0_Request / "management" / "abac-rules" / ruleId / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(
        authenticated_user_id = Some(resourceUser1.userId),
        on_behalf_of_user_id = None,
        user_id = None,
        bank_id = None,
        account_id = None,
        view_id = None,
        transaction_request_id = None,
        transaction_id = None,
        customer_id = None
      )
      val response = makePostRequest(request, write(execJson))

      Then("We should get a 200 with result = true")
      response.code should equal(200)
      val result = response.body.extractAs[AbacRuleResultJsonV600]
      result.result should equal(true)
    }

    Scenario("Execute an inactive rule should return error", ApiEndpoint1, VersionOfApi) {
      val ruleId = createAbacRuleViaApi("inactive-test", s"""authenticatedUser.emailAddress == "${resourceUser1.emailAddress}"""", isActive = false)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canExecuteAbacRule.toString)

      When("We execute the inactive rule")
      val request = (v6_0_0_Request / "management" / "abac-rules" / ruleId / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))

      Then("We should get result = false (inactive rule fails)")
      response.code should equal(200)
      val result = response.body.extractAs[AbacRuleResultJsonV600]
      result.result should equal(false)
    }

    Scenario("A rule changed in the database by another node runs its new code here", ApiEndpoint1, VersionOfApi) {
      val ruleId = createAbacRuleViaApi("changed-elsewhere-test", s"""authenticatedUser.emailAddress == "${resourceUser1.emailAddress}"""")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canExecuteAbacRule.toString)
      val request = (v6_0_0_Request / "management" / "abac-rules" / ruleId / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      makePostRequest(request, write(execJson)).body.extractAs[AbacRuleResultJsonV600].result should equal(true)

      When("The rule's code is changed in the database without clearing this node's cache")
      code.abacrule.AbacRule.findById(ruleId).foreach(r =>
        code.abacrule.AbacRule.update(ruleId, r.ruleName, "false", r.ruleLanguage, r.description, r.policy,
          r.isActive, r.updatedByUserId))
      val response = makePostRequest(request, write(execJson))

      Then("The new code is the one that runs")
      response.code should equal(200)
      response.body.extractAs[AbacRuleResultJsonV600].result should equal(false)
    }
  }

  // ==================== executeAbacPolicy Tests ====================

  Feature(s"Assuring that endpoint executeAbacPolicy works as expected - $VersionOfApi") {

    Scenario("Anonymous access should be rejected", ApiEndpoint2, VersionOfApi) {
      When("We make the request without authentication")
      val request = (v6_0_0_Request / "management" / "abac-policies" / "account-access" / "execute").POST
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))
      Then("We should get a 401")
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }

    Scenario("Authenticated user without CanExecuteAbacRule role should be rejected", ApiEndpoint2, VersionOfApi) {
      When("We make the request without the required role")
      val request = (v6_0_0_Request / "management" / "abac-policies" / "account-access" / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))
      Then("We should get a 403")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should equal(UserHasMissingRoles + canExecuteAbacRule)
    }

    Scenario("Execute policy with invalid policy name should return error", ApiEndpoint2, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canExecuteAbacRule.toString)
      When("We execute a non-existent policy")
      val request = (v6_0_0_Request / "management" / "abac-policies" / "non-existent-policy" / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))
      Then("We should get a 404")
      response.code should equal(404)
    }

    Scenario("Execute policy with no rules should default to deny (false)", ApiEndpoint2, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canExecuteAbacRule.toString)

      When("We execute the account-access policy with no rules configured")
      val request = (v6_0_0_Request / "management" / "abac-policies" / "account-access" / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))

      Then("We should get a 200 with result = false (default deny when no rules)")
      response.code should equal(200)
      val result = response.body.extractAs[AbacRuleResultJsonV600]
      result.result should equal(false)
    }

    Scenario("Execute policy with one allow-all rule should return true", ApiEndpoint2, VersionOfApi) {
      createAbacRuleViaApi("policy-allow-test", s"""authenticatedUser.emailAddress == "${resourceUser1.emailAddress}"""", policy = "account-access")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canExecuteAbacRule.toString)

      When("We execute the account-access policy")
      val request = (v6_0_0_Request / "management" / "abac-policies" / "account-access" / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))

      Then("We should get a 200 with result = true")
      response.code should equal(200)
      val result = response.body.extractAs[AbacRuleResultJsonV600]
      result.result should equal(true)
    }

    Scenario("Execute policy with only deny-all rules should return false", ApiEndpoint2, VersionOfApi) {
      createAbacRuleViaApi("policy-deny-test", "false", policy = "account-access")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canExecuteAbacRule.toString)

      When("We execute the account-access policy with only deny rules")
      val request = (v6_0_0_Request / "management" / "abac-policies" / "account-access" / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))

      Then("We should get a 200 with result = false")
      response.code should equal(200)
      val result = response.body.extractAs[AbacRuleResultJsonV600]
      result.result should equal(false)
    }

    Scenario("Execute policy with mixed rules - OR logic means at least one must pass", ApiEndpoint2, VersionOfApi) {
      // Create one allow rule and one deny rule for the same policy
      createAbacRuleViaApi("policy-mixed-allow", s"""authenticatedUser.emailAddress == "${resourceUser1.emailAddress}"""", policy = "account-access")
      createAbacRuleViaApi("policy-mixed-deny", "false", policy = "account-access")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canExecuteAbacRule.toString)

      When("We execute the account-access policy with mixed rules")
      val request = (v6_0_0_Request / "management" / "abac-policies" / "account-access" / "execute").POST <@ (user1)
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val response = makePostRequest(request, write(execJson))

      Then("We should get a 200 with result = true (OR logic - at least one rule passes)")
      response.code should equal(200)
      val result = response.body.extractAs[AbacRuleResultJsonV600]
      result.result should equal(true)
    }
  }

  // ==================== Tautology Detection Tests ====================

  Feature(s"Assuring that tautological ABAC rules are rejected - $VersionOfApi") {

    Scenario("Creating a rule with bare 'true' should be rejected", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
      val createJson = CreateAbacRuleJsonV600(
        rule_name = "tautology-true",
        rule_code = "true",
        description = "Should be rejected",
        policy = "account-access",
        is_active = true
      )
      val request = (v6_0_0_Request / "management" / "abac-rules").POST <@ (user1)
      val response = makePostRequest(request, write(createJson))
      Then("We should get a 400")
      response.code should equal(400)
    }

    Scenario("Creating a rule with '1==1' should be rejected", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
      val createJson = CreateAbacRuleJsonV600(
        rule_name = "tautology-numeric",
        rule_code = "1==1",
        description = "Should be rejected",
        policy = "account-access",
        is_active = true
      )
      val request = (v6_0_0_Request / "management" / "abac-rules").POST <@ (user1)
      val response = makePostRequest(request, write(createJson))
      Then("We should get a 400")
      response.code should equal(400)
    }

    Scenario("Creating a rule with 'false' should be allowed (deny-all is fine)", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
      val createJson = CreateAbacRuleJsonV600(
        rule_name = "deny-all-ok",
        rule_code = "false",
        description = "Deny all is allowed",
        policy = "account-access",
        is_active = true
      )
      val request = (v6_0_0_Request / "management" / "abac-rules").POST <@ (user1)
      val response = makePostRequest(request, write(createJson))
      Then("We should get a 201")
      response.code should equal(201)
    }

    Scenario("Validating a rule with 'true' should return PermissivenessError", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
      val validateJson = ValidateAbacRuleJsonV600(rule_code = "true")
      val request = (v6_0_0_Request / "management" / "abac-rules" / "validate").POST <@ (user1)
      val response = makePostRequest(request, write(validateJson))
      Then("We should get a 200 with valid=false and PermissivenessError type")
      response.code should equal(200)
      (response.body \ "valid").extractAs[Boolean] should equal(false)
      (response.body \ "details" \ "error_type").extractAs[String] should equal("PermissivenessError")
    }

    Scenario("Validating a rule while a checker must approve rules never runs its code", ApiEndpoint3, VersionOfApi) {
      setPropsValues("allow_user_generated_scala_code" -> "true", "dynamic_code_requires_approval" -> "true")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
      System.clearProperty("abac.ran")
      val validateJson = ValidateAbacRuleJsonV600(rule_code = """false }; System.setProperty("abac.ran", "yes"); { false""")
      val request = (v6_0_0_Request / "management" / "abac-rules" / "validate").POST <@ (user1)
      val response = makePostRequest(request, write(validateJson))
      Then("The code is only type-checked: it is valid, and the statement in it did not run")
      response.code should equal(200)
      withClue(write(response.body)) { (response.body \ "valid").extractAs[Boolean] should equal(true) }
      System.getProperty("abac.ran") should equal(null)
    }
  }

  // ==================== Statistical Permissiveness Detection Tests ====================

  Feature(s"Assuring that statistically too permissive ABAC rules are rejected - $VersionOfApi") {

    Scenario("Creating a rule with 'emailAddress.length >= 0' should be rejected as statistically too permissive", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
      val createJson = CreateAbacRuleJsonV600(
        rule_name = "statistical-tautology",
        rule_code = "authenticatedUser.emailAddress.length >= 0",
        description = "Should be rejected - statistically too permissive",
        policy = "account-access",
        is_active = true
      )
      val request = (v6_0_0_Request / "management" / "abac-rules").POST <@ (user1)
      val response = makePostRequest(request, write(createJson))
      Then("We should get a 400")
      response.code should equal(400)
    }

    Scenario("Validating a statistically too permissive rule should return PermissivenessError", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
      val validateJson = ValidateAbacRuleJsonV600(rule_code = "authenticatedUser.emailAddress.length >= 0")
      val request = (v6_0_0_Request / "management" / "abac-rules" / "validate").POST <@ (user1)
      val response = makePostRequest(request, write(validateJson))
      Then("We should get a 200 with valid=false and PermissivenessError type")
      response.code should equal(200)
      (response.body \ "valid").extractAs[Boolean] should equal(false)
      (response.body \ "details" \ "error_type").extractAs[String] should equal("PermissivenessError")
    }

    Scenario("Creating a selective attribute-checking rule should succeed", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
      val createJson = CreateAbacRuleJsonV600(
        rule_name = "selective-rule",
        rule_code = s"""authenticatedUser.emailAddress == "${resourceUser1.emailAddress}"""",
        description = "Selective rule that only matches one specific user",
        policy = "account-access",
        is_active = true
      )
      val request = (v6_0_0_Request / "management" / "abac-rules").POST <@ (user1)
      val response = makePostRequest(request, write(createJson))
      Then("We should get a 201")
      response.code should equal(201)
    }
  }

  // ==================== Error Codes of Rejected Rule Code ====================

  Feature(s"Creating or updating a rule with invalid code answers the error validate reports - $VersionOfApi") {

    // Each kind of invalid rule code, with the error the validate endpoint must classify it as.
    val invalidRuleCodes = List(
      ("field reference", "authenticatedUser.noSuchField == \"x\"", ErrorMessages.AbacRuleFieldReferenceError),
      // The compiler reports an incomplete expression as a failed compilation, not by the word "syntax".
      ("compilation", "authenticatedUser.emailAddress ==", ErrorMessages.AbacRuleCompilationFailed),
      ("tautology", "true", ErrorMessages.AbacRuleTooPermissive)
    )

    def obpCode(message: String): String = "OBP-\\d+".r.findFirstIn(message).getOrElse(message)

    def validatedCode(ruleCode: String): String = {
      val response = makePostRequest(
        (v6_0_0_Request / "management" / "abac-rules" / "validate").POST <@ (user1),
        write(ValidateAbacRuleJsonV600(rule_code = ruleCode)))
      response.code should equal(200)
      (response.body \ "valid").extractAs[Boolean] should equal(false)
      obpCode((response.body \ "message").extractAs[String])
    }

    invalidRuleCodes.foreach { case (kind, ruleCode, expectedError) =>
      Scenario(s"Creating a rule with a $kind error", ApiEndpoint3, VersionOfApi) {
        Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
        val expectedCode = validatedCode(ruleCode)
        withClue(s"validate classifies the $kind error: ") { expectedCode should equal(obpCode(expectedError)) }
        val response = makePostRequest(
          (v6_0_0_Request / "management" / "abac-rules").POST <@ (user1),
          write(CreateAbacRuleJsonV600(s"invalid-$kind", ruleCode, "Should be rejected", "account-access", is_active = true)))
        Then(s"We should get a 400 with $expectedCode")
        response.code should equal(400)
        response.body.extractAs[ErrorMessage].message should startWith(expectedCode)
      }

      Scenario(s"Updating a rule with a $kind error", ApiEndpoint4, VersionOfApi) {
        Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateAbacRule.toString)
        val ruleId = createAbacRuleViaApi(s"to-update-$kind", "false")
        val expectedCode = validatedCode(ruleCode)
        withClue(s"validate classifies the $kind error: ") { expectedCode should equal(obpCode(expectedError)) }
        val response = makePutRequest(
          (v6_0_0_Request / "management" / "abac-rules" / ruleId).PUT <@ (user1),
          write(UpdateAbacRuleJsonV600(s"to-update-$kind", ruleCode, "Should be rejected", "account-access", is_active = true)))
        Then(s"We should get a 400 with $expectedCode")
        response.code should equal(400)
        response.body.extractAs[ErrorMessage].message should startWith(expectedCode)
      }
    }
  }

  // ==================== Rules Written in CEL ====================

  Feature(s"ABAC rules can be written in CEL - $VersionOfApi") {

    def obpCode(message: String): String = "OBP-\\d+".r.findFirstIn(message).getOrElse(message)

    Scenario("A CEL rule is created, reported as CEL and executed", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canExecuteAbacRule.toString)
      val createJson = CreateAbacRuleJsonV600(
        rule_name = "cel-allow-user1",
        rule_code = s"""authenticatedUser.emailAddress == "${resourceUser1.emailAddress}" && account == null""",
        description = "Allow user1 only", policy = "account-access", is_active = true, rule_language = Some("cel"))
      val createResponse = makePostRequest((v6_0_0_Request / "management" / "abac-rules").POST <@ (user1), write(createJson))
      Then("We should get a 201 with rule_language cel")
      createResponse.code should equal(201)
      (createResponse.body \ "rule_language").extractAs[String] should equal("cel")
      val ruleId = (createResponse.body \ "abac_rule_id").extractAs[String]

      When("We execute it as user1")
      val execJson = ExecuteAbacRuleJsonV600(None, None, None, None, None, None, None, None, None)
      val executeResponse = makePostRequest((v6_0_0_Request / "management" / "abac-rules" / ruleId / "execute").POST <@ (user1), write(execJson))
      Then("It should allow access")
      executeResponse.code should equal(200)
      executeResponse.body.extractAs[AbacRuleResultJsonV600].result should equal(true)

      When("We execute it for user2")
      val asUser2 = execJson.copy(authenticated_user_id = Some(resourceUser2.userId))
      val user2Response = makePostRequest((v6_0_0_Request / "management" / "abac-rules" / ruleId / "execute").POST <@ (user1), write(asUser2))
      Then("It should deny access")
      user2Response.body.extractAs[AbacRuleResultJsonV600].result should equal(false)
    }

    Scenario("A rule saved without rule_language is reported as Scala", ApiEndpoint3, VersionOfApi) {
      val ruleId = createAbacRuleViaApi("scala-by-default", "false")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, code.api.util.ApiRole.canGetAbacRule.toString)
      val response = makeGetRequest((v6_0_0_Request / "management" / "abac-rules" / ruleId).GET <@ (user1))
      response.code should equal(200)
      (response.body \ "rule_language").extractAs[String] should equal("scala")
    }

    Scenario("Updating a CEL rule without rule_language keeps it a CEL rule", ApiEndpoint4, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateAbacRule.toString)
      val ruleId = createAbacRuleViaApi("cel-to-update", "account != null && account.balance < 0", ruleLanguage = Some("cel"))
      val response = makePutRequest((v6_0_0_Request / "management" / "abac-rules" / ruleId).PUT <@ (user1),
        write(UpdateAbacRuleJsonV600("cel-to-update", "account != null && account.balance < -100", "Updated", "account-access", is_active = true)))
      Then("We should get a 200 and the rule should still be CEL")
      response.code should equal(200)
      (response.body \ "rule_language").extractAs[String] should equal("cel")
    }

    Scenario("An unknown rule language is refused", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
      val createJson = CreateAbacRuleJsonV600("unknown-language", "false", "Should be rejected", "account-access", is_active = true, rule_language = Some("javascript"))
      val response = makePostRequest((v6_0_0_Request / "management" / "abac-rules").POST <@ (user1), write(createJson))
      Then("We should get a 400 with the invalid language error")
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should equal(ErrorMessages.InvalidAbacRuleLanguage)
    }

    // Each kind of invalid CEL rule code, with the error the validate endpoint must classify it as
    val invalidCelRuleCodes = List(
      ("field reference", "authenticatedUser.noSuchField == \"x\"", ErrorMessages.AbacRuleFieldReferenceError),
      ("syntax", "authenticatedUser.emailAddress ==", ErrorMessages.AbacRuleSyntaxError),
      ("type", "authenticatedUser.emailAddress", ErrorMessages.AbacRuleTypeMismatch),
      ("tautology", "account.balance < 0 || 1 == 1", ErrorMessages.AbacRuleTooPermissive)
    )

    invalidCelRuleCodes.foreach { case (kind, ruleCode, expectedError) =>
      Scenario(s"Validating and creating a CEL rule with a $kind error", ApiEndpoint3, VersionOfApi) {
        Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
        val validateResponse = makePostRequest((v6_0_0_Request / "management" / "abac-rules" / "validate").POST <@ (user1),
          write(ValidateAbacRuleJsonV600(rule_code = ruleCode, rule_language = Some("cel"))))
        validateResponse.code should equal(200)
        (validateResponse.body \ "valid").extractAs[Boolean] should equal(false)
        obpCode((validateResponse.body \ "message").extractAs[String]) should equal(obpCode(expectedError))

        val createResponse = makePostRequest((v6_0_0_Request / "management" / "abac-rules").POST <@ (user1),
          write(CreateAbacRuleJsonV600(s"invalid-cel-$kind", ruleCode, "Should be rejected", "account-access", is_active = true, rule_language = Some("cel"))))
        Then(s"We should get a 400 with ${obpCode(expectedError)}")
        createResponse.code should equal(400)
        createResponse.body.extractAs[ErrorMessage].message should startWith(obpCode(expectedError))
      }
    }

    Scenario("A valid CEL rule validates", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateAbacRule.toString)
      val response = makePostRequest((v6_0_0_Request / "management" / "abac-rules" / "validate").POST <@ (user1),
        write(ValidateAbacRuleJsonV600(rule_code = "account != null && account.balance < 0", rule_language = Some("cel"))))
      response.code should equal(200)
      (response.body \ "valid").extractAs[Boolean] should equal(true)
    }
  }
}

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

package code.api.v7_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import cats.effect.unsafe.IORuntime
import code.api.{Constant, RequestHeader}
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.sweep.SweepFixtures
import code.api.util.{APIUtil, Consent}
import code.api.util.ErrorMessages.UserNoOwnerView
import code.api.v3_1_0.{ConsentJsonV310, PostConsentChallengeJsonV310, PostConsentViewJsonV310}
import code.setup.{DefaultUsers, ServerSetupWithTestData}
import code.views.Views
import com.openbankproject.commons.model._
import org.json4s.{Extraction, JValue, jvalue2extractable, jvalue2monadic}
import org.json4s.native.JsonMethods.{compact, render}
import org.scalatest.Tag

/**
 * The "my accounts" endpoints show the caller only the accounts and views that are theirs.
 *
 * User U (resourceUser3) holds the owner view on account A, and on account B only a custom view
 * that sees neither the balance nor any attribute. Account C belongs to resourceUser1 alone. All
 * three are new for each scenario, and their AccountId routings share one prefix, so a routing
 * pattern can match all three.
 *
 * - GET /obp/v7.0.0/my/accounts lists A and B, never C, and on each account only U's own views.
 * - POST /obp/v7.0.0/my/accounts/account-routing-regex-query finds only A: it searches the accounts
 *   U reaches through the owner view, even when the pattern matches B and C as well.
 * - GET /obp/v6.0.0/my/banks/BANK_ID/accounts/ACCOUNT_ID/account answers 200 on A and 403 on B,
 *   which U can see but not through the owner view.
 * - Through a consent that names only A, GET /obp/v7.0.0/my/accounts lists only A.
 */
class MyAccountsViewAccessTest extends ServerSetupWithTestData with DefaultUsers with SweepFixtures {

  object MyAccountsViewAccess extends Tag("MyAccountsViewAccess")

  implicit val runtime: IORuntime = IORuntime.global

  private def userU: Map[String, String] = Map("DirectLogin" -> s"token=${token3.value}")

  private case class Accounts(bankId: String, prefix: String, a: String, b: String, c: String, customViewId: String)

  /** Accounts A, B and C as described above, with ids that start with a prefix unique to the scenario. */
  private def setUpAccounts(): Accounts = {
    val bankId = realBankId.getOrElse(fail("the test fixtures created no bank"))
    val prefix = "myview" + APIUtil.generateUUID().replace("-", "").take(12).toLowerCase
    val (a, b, c) = (s"$prefix-a", s"$prefix-b", s"$prefix-c")
    createAccountRelevantResource(Some(resourceUser3), BankId(bankId), AccountId(a), "EUR")
    createAccountRelevantResource(Some(resourceUser1), BankId(bankId), AccountId(b), "EUR")
    createAccountRelevantResource(Some(resourceUser1), BankId(bankId), AccountId(c), "EUR")
    // On B, U sees only the label and the transactions: no balance and no attributes
    val viewName = s"_label$prefix"
    val view = Views.views.vend.createCustomView(BankIdAccountId(BankId(bankId), AccountId(b)), CreateViewJson(
      name = viewName, description = "Used by MyAccountsViewAccessTest", metadata_view = viewName,
      is_public = false, which_alias_to_use = "", hide_metadata_if_alias_used = false,
      allowed_actions = List(Constant.CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT, Constant.CAN_SEE_BANK_ACCOUNT_LABEL)
    )).openOrThrowException("Could not create the custom view")
    Views.views.vend.grantAccessToCustomView(BankIdAccountIdViewId(BankId(bankId), AccountId(b), view.viewId), resourceUser3)
      .openOrThrowException("Could not grant the custom view")
    Accounts(bankId, prefix, a, b, c, view.viewId.value)
  }

  /** The account ids in a list answer, read from the given field of each account. */
  private def accountIds(json: JValue, field: String): List[String] =
    (json \ "accounts").children.map(account => (account \ field).extractAs[String])

  /** Headers for a user acting through an accepted consent, given by U, with the owner view on A only. */
  private def consentHeaders(bankId: String, accountA: String): Map[String, String] = {
    setPropsValues("consents.allowed" -> "true", "consumer_validation_method_for_consent" -> "CONSUMER_KEY_VALUE")
    val consumerKey = Map(RequestHeader.`Consumer-Key` -> testConsumer3.key)
    val body = SwaggerDefinitionsJSON.postConsentImplicitJsonV310.copy(
      views = List(PostConsentViewJsonV310(bankId, accountA, Constant.SYSTEM_OWNER_VIEW_ID)),
      entitlements = Nil,
      consumer_id = Some(testConsumer3.consumerId))
    val (created, json) = callApi("POST", "/obp/v5.1.0/my/consents/IMPLICIT",
      userU ++ consumerKey, compact(render(Extraction.decompose(body))))
    withClue(s"U could not create the consent: ${compact(render(json))} ") {
      created shouldBe 201
    }
    val consent = json.extractAs[ConsentJsonV310]
    // A consent is used only once its challenge is answered, which makes it ACCEPTED
    val (answered, answer) = callApi("POST", s"/obp/v5.1.0/banks/$bankId/consents/${consent.consent_id}/challenge",
      userU, compact(render(Extraction.decompose(PostConsentChallengeJsonV310(Consent.challengeAnswerAtTestEnvironment)))))
    withClue(s"U could not answer the consent's challenge: ${compact(render(answer))} ") {
      answered shouldBe 201
    }
    Map(RequestHeader.`Consent-JWT` -> consent.jwt) ++ consumerKey
  }

  Feature("The my accounts endpoints follow the caller's views") {

    Scenario("GET /my/accounts lists only the caller's accounts, each with only the caller's views", MyAccountsViewAccess) {
      val accounts = setUpAccounts()

      When("U asks for their accounts")
      val (status, json) = callApi("GET", "/obp/v7.0.0/my/accounts", userU)
      status shouldBe 200

      Then("A and B are listed, and C is not")
      val listed = accountIds(json, "account_id")
      listed should contain allOf (accounts.a, accounts.b)
      listed should not contain accounts.c

      And("each account lists only U's views on it, not resourceUser1's owner view on B")
      def viewsOn(accountId: String): Set[String] =
        (json \ "accounts").children.filter(a => (a \ "account_id").extractAs[String] == accountId)
          .flatMap(a => (a \ "views").children.map(v => (v \ "view_id").extractAs[String])).toSet
      viewsOn(accounts.a) shouldBe Set(Constant.SYSTEM_OWNER_VIEW_ID)
      viewsOn(accounts.b) shouldBe Set(accounts.customViewId)
    }

    Scenario("The routing regex query finds only accounts the caller reaches through the owner view", MyAccountsViewAccess) {
      val accounts = setUpAccounts()

      When("U searches with a pattern that matches the routings of A, B and C")
      val body = s"""{"bank_id": null, "account_routing": {"scheme": "AccountId", "address": "^${accounts.prefix}-"}}"""
      val (status, json) = callApi("POST", "/obp/v7.0.0/my/accounts/account-routing-regex-query", userU, body)
      status shouldBe 200

      Then("only A is found, and nothing about B or C is in the answer")
      accountIds(json, "id") shouldBe List(accounts.a)
      compact(render(json)) should not include accounts.b
      compact(render(json)) should not include accounts.c
    }

    Scenario("GET /obp/v6.0.0/my/banks/BANK_ID/accounts/ACCOUNT_ID/account needs the owner view", MyAccountsViewAccess) {
      val accounts = setUpAccounts()
      def myAccount(accountId: String) =
        callApi("GET", s"/obp/v6.0.0/my/banks/${accounts.bankId}/accounts/$accountId/account", userU)

      When("U reads account A, which they hold the owner view on")
      val (statusA, jsonA) = myAccount(accounts.a)
      Then("the account is returned")
      withClue(compact(render(jsonA))) { statusA shouldBe 200 }

      When("U reads account B, which they see only through a custom view")
      val (statusB, jsonB) = myAccount(accounts.b)
      Then("U is refused with 403, and nothing of B comes back")
      withClue(compact(render(jsonB))) { statusB shouldBe 403 }
      (jsonB \ "message").extractAs[String] should include(UserNoOwnerView)
      (jsonB \ "balance") shouldBe org.json4s.JNothing
    }

    Scenario("Through a consent that names only A, GET /my/accounts lists only A", MyAccountsViewAccess) {
      val accounts = setUpAccounts()
      val headers = consentHeaders(accounts.bankId, accounts.a)

      When("the consent's user asks for their accounts")
      val (status, json) = callApi("GET", "/obp/v7.0.0/my/accounts", headers)
      withClue(compact(render(json))) { status shouldBe 200 }

      Then("only A is listed, although U can also see B")
      accountIds(json, "account_id") shouldBe List(accounts.a)
    }
  }
}

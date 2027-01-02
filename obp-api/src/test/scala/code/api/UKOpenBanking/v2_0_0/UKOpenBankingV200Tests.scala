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

package code.api.UKOpenBanking.v2_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.UKOpenBanking.v2_0_0.JSONFactory_UKOpenBanking_200.{AccountBalancesUKV200, Accounts, TransactionsJsonUKV200}
import org.json4s.jvalue2extractable
import code.api.Constant.{CAN_SEE_BANK_ACCOUNT_BALANCE, CAN_SEE_BANK_ACCOUNT_LABEL, CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT}
import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages.BankAccountNotFound
import code.setup.{APIResponse, DefaultUsers}
import code.views.Views
import com.openbankproject.commons.model.{AccountId, BankAccount, BankIdAccountId, BankIdAccountIdViewId, CreateViewJson}
import org.json4s.JString
import net.liftweb.util.Helpers.randomString
import org.scalatest.Tag
import org.json4s.{jvalue2extractable, jvalue2monadic}

import scala.util.Random
import org.json4s.jvalue2monadic

class UKOpenBankingV200Tests extends UKOpenBankingV200ServerSetup with DefaultUsers {

  object UKOpenBankingV200 extends Tag("UKOpenBankingV200")

  Feature("test the UKOpenBankingV200 GET Account List") {
    Scenario("Successful Case", UKOpenBankingV200) {
      val requestGetAll = (UKOpenBankingV200Request / "accounts" ).GET <@(user1)
      val response: APIResponse = makeGetRequest(requestGetAll)

      Then("We should get a 200 ")
      response.code should equal(200)
      val accounts = response.body.extractAs[Accounts]
      accounts.Links.Self contains ("open-banking/v2.0/accounts") should be (true)
    }

    Scenario("Unauthenticated access is rejected", UKOpenBankingV200) {
      val requestGetAll = (UKOpenBankingV200Request / "accounts" ).GET
      val response: APIResponse = makeGetRequest(requestGetAll)

      Then("We should get a 401 ")
      response.code should equal(401)
    }
  }

  Feature("test the UKOpenBankingV200 GET Account") {
    Scenario("Successful Case", UKOpenBankingV200) {
      val requestGetAll = (UKOpenBankingV200Request / "accounts" / testAccountId1.value ).GET <@(user1)
      val response: APIResponse = makeGetRequest(requestGetAll)

      Then("We should get a 200 ")
      response.code should equal(200)
      val accounts = response.body.extractAs[Accounts]
      accounts.Links.Self contains ("open-banking/v2.0/accounts") should be (true)
    }

    Scenario("Unauthenticated access is rejected", UKOpenBankingV200) {
      val requestGetAll = (UKOpenBankingV200Request / "accounts" / testAccountId1.value ).GET
      val response: APIResponse = makeGetRequest(requestGetAll)

      Then("We should get a 401 ")
      response.code should equal(401)
    }

    // an account the user cannot see is answered as not found
    Scenario("An account that is not one of the user's gives 404", UKOpenBankingV200) {
      val requestGetAll = (UKOpenBankingV200Request / "accounts" / "not-an-account-of-user1" ).GET <@(user1)
      val response: APIResponse = makeGetRequest(requestGetAll)

      Then("We should get a 404 ")
      response.code should equal(404)
      (response.body \ "message").extractAs[String] should startWith(BankAccountNotFound)
    }
  }

  Feature("test the UKOpenBankingV200 Get Account Balances") {
    Scenario("Successful Case", UKOpenBankingV200) {
      val requestGetAll = (UKOpenBankingV200Request / "accounts"/ testAccountId1.value /"balances" ).GET <@(user1)
      val response = makeGetRequest(requestGetAll)

      Then("We should get a 200 ")
      response.code should equal(200)
      val accountBalancesUKV200 = response.body.extractAs[AccountBalancesUKV200]
      accountBalancesUKV200.Links.Self contains("balances")

    }

    Scenario("Unauthenticated access is rejected", UKOpenBankingV200) {
      val requestGetAll = (UKOpenBankingV200Request / "accounts"/ testAccountId1.value /"balances" ).GET
      val response = makeGetRequest(requestGetAll)

      Then("We should get a 401 ")
      response.code should equal(401)
    }
  }

  Feature("test the UKOpenBankingV200 Get Balances") {
    Scenario("Successful Case", UKOpenBankingV200) {
      val requestGetAll = (UKOpenBankingV200Request / "balances" ).GET <@(user1)
      val response = makeGetRequest(requestGetAll)

      Then("We should get a 200 ")
      response.code should equal(200)
      val accountBalancesUKV200 = response.body.extractAs[AccountBalancesUKV200]
      accountBalancesUKV200.Links.Self contains("balances")

    }

    Scenario("Unauthenticated access is rejected", UKOpenBankingV200) {
      val requestGetAll = (UKOpenBankingV200Request / "balances" ).GET
      val response = makeGetRequest(requestGetAll)

      Then("We should get a 401 ")
      response.code should equal(401)
    }

    // An account seen only through a view without the balance permission is left out
    Scenario("Only accounts whose view may see the balance are listed", UKOpenBankingV200) {
      Given("user3 can see the balance of one account and only the label of another")
      val viewName = s"_balance${Random.alphanumeric.take(8).mkString.toLowerCase}"
      grantCustomViewToUser3(testAccountId0, viewName, List(CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT, CAN_SEE_BANK_ACCOUNT_BALANCE))
      grantCustomViewToUser3(testAccountId1, viewName, List(CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT, CAN_SEE_BANK_ACCOUNT_LABEL))

      val response = makeGetRequest((UKOpenBankingV200Request / "balances").GET <@ (user3))

      Then("We should get a 200 with only the first account")
      response.code should equal(200)
      response.body.extractAs[AccountBalancesUKV200].Data.Balance.map(_.AccountId) should equal(List(testAccountId0.value))
    }
  }

  // Creates a custom view on an account with the given permissions and gives user3 access to it
  private def grantCustomViewToUser3(accountId: AccountId, viewName: String, allowedActions: List[String]): Unit = {
    val createViewJson = CreateViewJson(
      name = viewName,
      description = "Used by UKOpenBankingV200Tests",
      metadata_view = viewName,
      is_public = false,
      which_alias_to_use = "",
      hide_metadata_if_alias_used = false,
      allowed_actions = allowedActions
    )
    val view = Views.views.vend.createCustomView(BankIdAccountId(testBankId1, accountId), createViewJson).openOrThrowException("Could not create the custom view")
    Views.views.vend.grantAccessToCustomView(
      BankIdAccountIdViewId(testBankId1, accountId, view.viewId), resourceUser3
    ).openOrThrowException("Could not grant the custom view")
  }

  Feature("test the UKOpenBankingV200 GET Account Transactions") {
    Scenario("Successful Case", UKOpenBankingV200) {
      val requestGetAll = (UKOpenBankingV200Request / "accounts"/ testAccountId1.value /"transactions" ).GET <@(user1)
      val response = makeGetRequest(requestGetAll)

      Then("We should get a 200 ")
      response.code should equal(200)

      val transactionsJsonUKV200 = response.body.extractAs[TransactionsJsonUKV200]
      transactionsJsonUKV200.Links.Self contains("Transactions")
    }

    // A date window that matches no transaction must give 200 with an empty list and the account id from the path in the link.
    Scenario("No transactions in the date window gives an empty list", UKOpenBankingV200) {
      val requestGetAll = (UKOpenBankingV200Request / "accounts"/ testAccountId1.value /"transactions" ).GET <@(user1)
      val params = ("obp_from_date", "2100-01-01T00:00:00.000Z") :: ("obp_to_date", "2100-01-02T00:00:00.000Z") :: Nil
      val response = makeGetRequest(requestGetAll, params)

      Then("We should get a 200 with no transactions")
      response.code should equal(200)
      val transactionsJsonUKV200 = response.body.extractAs[TransactionsJsonUKV200]
      transactionsJsonUKV200.Data.Transaction should equal(Nil)
      transactionsJsonUKV200.Links.Self contains (s"/accounts/${testAccountId1.value}/transactions") should be (true)
    }

    Scenario("Unauthenticated access is rejected", UKOpenBankingV200) {
      val requestGetAll = (UKOpenBankingV200Request / "accounts"/ testAccountId1.value /"transactions" ).GET
      val response = makeGetRequest(requestGetAll)

      Then("We should get a 401 ")
      response.code should equal(401)
    }
  }

  /** Runs `body` with a connector whose getBankAccounts also returns `extra`, as a core banking system that answers with every account of the customer would. */
  private def withConnectorAlsoReturning[A](extra: BankAccount)(body: => A): A = {
    import scala.concurrent.ExecutionContext.Implicits.global
    type Answer = scala.concurrent.Future[(net.liftweb.common.Box[List[BankAccount]], Option[code.api.util.CallContext])]
    val original = code.bankconnectors.Connector.connector.vend
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef = {
        val result = try method.invoke(original, Option(args).getOrElse(Array.empty[AnyRef]): _*)
          catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
        if (method.getName == "getBankAccounts")
          result.asInstanceOf[Answer].map { case (accounts, cc) => (accounts.map(_ :+ extra), cc) }
        else result
      }
    }
    val replacement = java.lang.reflect.Proxy
      .newProxyInstance(classOf[code.bankconnectors.Connector].getClassLoader, Array(classOf[code.bankconnectors.Connector]), handler)
      .asInstanceOf[code.bankconnectors.Connector]
    code.bankconnectors.Connector.connector.default.set(replacement)
    try body finally code.bankconnectors.Connector.connector.default.set(original)
  }

  Feature("the UKOpenBankingV200 account lists hold only the accounts the user may see") {
    Scenario("an account the connector adds to its answer is not listed", UKOpenBankingV200) {
      val unreadable = createAccountRelevantResource(None, testBankId1, AccountId("uk-unreadable-" + randomString(8)), "EUR")
      withConnectorAlsoReturning(unreadable) {
        List("accounts", "balances").foreach { path =>
          val response = makeGetRequest((UKOpenBankingV200Request / path).GET <@(user1))
          withClue(s"GET /$path: ") {
            response.code should equal(200)
            val listed = response.body.filterField { case (name, _) => name == "AccountId" }.collect { case (_, JString(id)) => id }
            listed should not be empty
            listed should not contain unreadable.accountId.value
          }
        }
      }
    }
  }

}

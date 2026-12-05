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

import code.api.UKOpenBanking.v2_0_0.JSONFactory_UKOpenBanking_200.{AccountBalancesUKV200, Accounts, TransactionsJsonUKV200}
import code.api.util.APIUtil.OAuth._
import code.setup.{APIResponse, DefaultUsers}
import org.scalatest.Tag
import org.json4s.jvalue2extractable

class UKOpenBankingV200Tests extends UKOpenBankingV200ServerSetup with DefaultUsers {

  object UKOpenBankingV200 extends Tag("UKOpenBankingV200")

  feature("test the UKOpenBankingV200 GET Account List")
  {
    scenario("Successful Case", UKOpenBankingV200)
    {
      val requestGetAll = (UKOpenBankingV200Request / "accounts" ).GET <@(user1)
      val response: APIResponse = makeGetRequest(requestGetAll)

      Then("We should get a 200 ")
      response.code should equal(200)
      val accounts = response.body.extract[Accounts]
      accounts.Links.Self contains ("open-banking/v2.0/accounts") should be (true)
    }

    scenario("Unauthenticated access is rejected", UKOpenBankingV200)
    {
      val requestGetAll = (UKOpenBankingV200Request / "accounts" ).GET
      val response: APIResponse = makeGetRequest(requestGetAll)

      Then("We should get a 401 ")
      response.code should equal(401)
    }
  }

  feature("test the UKOpenBankingV200 GET Account")
  {
    scenario("Successful Case", UKOpenBankingV200)
    {
      val requestGetAll = (UKOpenBankingV200Request / "accounts" / testAccountId1.value ).GET <@(user1)
      val response: APIResponse = makeGetRequest(requestGetAll)

      Then("We should get a 200 ")
      response.code should equal(200)
      val accounts = response.body.extract[Accounts]
      accounts.Links.Self contains ("open-banking/v2.0/accounts") should be (true)
    }

    scenario("Unauthenticated access is rejected", UKOpenBankingV200)
    {
      val requestGetAll = (UKOpenBankingV200Request / "accounts" / testAccountId1.value ).GET
      val response: APIResponse = makeGetRequest(requestGetAll)

      Then("We should get a 401 ")
      response.code should equal(401)
    }
  }

  feature("test the UKOpenBankingV200 Get Account Balances")
  {
    scenario("Successful Case", UKOpenBankingV200)
    {
      val requestGetAll = (UKOpenBankingV200Request / "accounts"/ testAccountId1.value /"balances" ).GET <@(user1)
      val response = makeGetRequest(requestGetAll)

      Then("We should get a 200 ")
      response.code should equal(200)
      val accountBalancesUKV200 = response.body.extract[AccountBalancesUKV200]
      accountBalancesUKV200.Links.Self contains("balances")

    }

    scenario("Unauthenticated access is rejected", UKOpenBankingV200)
    {
      val requestGetAll = (UKOpenBankingV200Request / "accounts"/ testAccountId1.value /"balances" ).GET
      val response = makeGetRequest(requestGetAll)

      Then("We should get a 401 ")
      response.code should equal(401)
    }
  }

  feature("test the UKOpenBankingV200 Get Balances")
  {
    scenario("Successful Case", UKOpenBankingV200)
    {
      val requestGetAll = (UKOpenBankingV200Request / "balances" ).GET <@(user1)
      val response = makeGetRequest(requestGetAll)

      Then("We should get a 200 ")
      response.code should equal(200)
      val accountBalancesUKV200 = response.body.extract[AccountBalancesUKV200]
      accountBalancesUKV200.Links.Self contains("balances")

    }

    scenario("Unauthenticated access is rejected", UKOpenBankingV200)
    {
      val requestGetAll = (UKOpenBankingV200Request / "balances" ).GET
      val response = makeGetRequest(requestGetAll)

      Then("We should get a 401 ")
      response.code should equal(401)
    }
  }

  feature("test the UKOpenBankingV200 GET Account Transactions")
  {
    scenario("Successful Case", UKOpenBankingV200)
    {
      val requestGetAll = (UKOpenBankingV200Request / "accounts"/ testAccountId1.value /"transactions" ).GET <@(user1)
      val response = makeGetRequest(requestGetAll)

      Then("We should get a 200 ")
      response.code should equal(200)

      val transactionsJsonUKV200 = response.body.extract[TransactionsJsonUKV200]
      transactionsJsonUKV200.Links.Self contains("Transactions")
    }

    // A date window that matches no transaction must give 200 with an empty list and the account id from the path in the link.
    scenario("No transactions in the date window gives an empty list", UKOpenBankingV200)
    {
      val requestGetAll = (UKOpenBankingV200Request / "accounts"/ testAccountId1.value /"transactions" ).GET <@(user1)
      val params = ("obp_from_date", "2100-01-01T00:00:00.000Z") :: ("obp_to_date", "2100-01-02T00:00:00.000Z") :: Nil
      val response = makeGetRequest(requestGetAll, params)

      Then("We should get a 200 with no transactions")
      response.code should equal(200)
      val transactionsJsonUKV200 = response.body.extract[TransactionsJsonUKV200]
      transactionsJsonUKV200.Data.Transaction should equal(Nil)
      transactionsJsonUKV200.Links.Self contains (s"/accounts/${testAccountId1.value}/transactions") should be (true)
    }

    scenario("Unauthenticated access is rejected", UKOpenBankingV200)
    {
      val requestGetAll = (UKOpenBankingV200Request / "accounts"/ testAccountId1.value /"transactions" ).GET
      val response = makeGetRequest(requestGetAll)

      Then("We should get a 401 ")
      response.code should equal(401)
    }
  }

}

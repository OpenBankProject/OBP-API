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

package code.api.v3_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s.jvalue2monadic
import code.api.Constant._
import org.json4s.jvalue2extractable
import code.api.util.APIUtil.OAuth.{Consumer, Token, _}
import code.api.v1_2_1.{AccountJSON, AccountsJSON, BanksJSON, ViewsJSONV121}
import code.api.v2_0_0.BasicAccountsJSON
import code.setup.{APIResponse, DefaultUsers, ServerSetupWithTestData}
import code.setup.OBPReq

import scala.util.Random.nextInt
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic

/**
 * Created by Hongwei Zhang on 05/05/17.
 */
trait V300ServerSetup extends ServerSetupWithTestData with DefaultUsers {

  def v3_0Request: OBPReq = baseRequest / "obp" / "v3.0.0"
  
  
  //When new version, this would be the first endpoint to test, to make sure it works well. 
  def getAPIInfo : APIResponse = {
    val request = v3_0Request
    makeGetRequest(request)
  }
  // When Test the endpoints, we need some Ids and some roles to test it.
  //1 roles: we used the super users: <@(consumerAndToken)
  //2 Ids: we random get it by helper Methods.
  
  
  //If you want to test the apis, you always need some ids first: Such as the BankId, AccountId, Transactionid....
  //Here is the helper method to get these Ids ....
  //TODO, maybe these can be moved to top level 
  def randomBankId : String = {
  
    def getBanksInfo : APIResponse  = {
      // getBanks of v5.0.0 and below is commented out, so the bank list comes from v5.1.0.
      val request = baseRequest / "obp" / "v5.1.0" / "banks"
      makeGetRequest(request)
    }
    
    val banksJson = getBanksInfo.body.extractAs[code.api.v4_0_0.BanksJson400]
    val randomPosition = nextInt(banksJson.banks.size)
    val bank = banksJson.banks(randomPosition)
    bank.id
  }

  def getPrivateAccounts(bankId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v3_0Request / "banks" / bankId / "accounts" / "private" <@(consumerAndToken) //TODO, how can we know which endpoint it called? Although it is V300, but this endpoint called V200-privateAccountsAtOneBank
    makeGetRequest(request)
  }

  def randomPrivateAccountId(bankId : String) : String = {
    val accountsJson = getPrivateAccounts(bankId, user1).body.extractAs[BasicAccountsJSON].accounts //TODO, how to make this map automatically.
    val randomPosition = nextInt(accountsJson.size)
    accountsJson(randomPosition).id
  }

  def randomPrivateAccount(bankId : String): AccountJSON = {
    val accountsJson = getPrivateAccounts(bankId, user1).body.extractAs[AccountsJSON].accounts //TODO, how to make this map automatically.
    val randomPosition = nextInt(accountsJson.size)
    accountsJson(randomPosition)
  }

  def randomViewPermalink(bankId: String, account: AccountJSON) : String = {
    // getViewsForBankAccount of v4.0.0 and below is commented out; v5.1.0 serves the path with the
    // v5.0.0 handler, whose views have another shape, so only id and is_public are read.
    val request = baseRequest / "obp" / "v5.1.0" / "banks" / bankId / "accounts" / account.id / "views" <@(consumer, token1)
    val reply = makeGetRequest(request)
    val possibleViewsPermalinks = (reply.body \ "views").children
      .filterNot(v => (v \ "is_public").extractOptAs[Boolean].contains(true))
      .map(v => (v \ "id").extractAs[String])
    val randomPosition = nextInt(possibleViewsPermalinks.size)
    possibleViewsPermalinks(randomPosition)
  }

  def getTransactions(bankId : String, accountId : String, viewId : String, consumerAndToken: Option[(Consumer, Token)], params: List[(String, String)] = Nil): APIResponse = {
    val request = v3_0Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" <@(consumerAndToken)
    makeGetRequest(request, params)
  }
  
  /**
    * Get Transactions for Account (Full)-- V300
    */
  def getTransactionsForAccountFull(bankId:String, accountId:String, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val request = (v3_0Request / "banks" / bankId / "accounts" / accountId / SYSTEM_OWNER_VIEW_ID / "transactions").GET <@ (user1)
    makeGetRequest(request)
  }
  
  /**
    * Get Transactions for Account (Core) -- V300
    */
  def getTransactionsForAccountCore(bankId:String, accountId:String, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val request = (v3_0Request / "my"/"banks" / bankId / "accounts" / accountId / "transactions").GET <@ (user1)
    makeGetRequest(request)
  }
  
  
  //"getOtherAccountsForBankAccount",
  //"GET",
  //"/banks/BANK_ID/accounts/ACCOUNT_ID/VIEW_ID/other_accounts",
  //"Get Other Accounts of one Account.",
  def getOtherAccountsForBankAccount(bankId:String, accountId:String, viewId:String, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val request = v3_0Request / "banks" /bankId/"accounts"/accountId/viewId/"other_accounts" <@ (consumerAndToken)
    makeGetRequest(request)
  }
  
  //"getOtherAccountByIdForBankAccount",
  //"GET",
  //"/banks/BANK_ID/accounts/ACCOUNT_ID/VIEW_ID/other_accounts/OTHER_ACCOUNT_ID",
  //"Get Other Account by Id.",
  def getOtherAccountByIdForBankAccount(bankId:String, accountId:String, viewId:String, otherAccountId:String, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val request = v3_0Request / "banks" /bankId/"accounts"/accountId/viewId/"other_accounts"/otherAccountId <@ (consumerAndToken)
    makeGetRequest(request)
  }
  
}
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

package code.api.v2_2_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.util.APIUtil.OAuth._
import org.json4s.jvalue2extractable
import code.api.v1_2_1.BanksJSON
import code.api.v2_0_0.BasicAccountsJSON
import code.setup.{APIResponse, DefaultUsers, ServerSetupWithTestData}

import scala.util.Random.nextInt
import org.json4s.jvalue2extractable

trait V220ServerSetup extends ServerSetupWithTestData with  DefaultUsers{

  def v1_2_1Request = baseRequest / "obp" / "v1.2.1"
  def v1_4Request = baseRequest / "obp" / "v1.4.0"
  def v2_0Request = baseRequest / "obp" / "v2.0.0"
  def v2_1Request = baseRequest / "obp" / "v2.1.0"
  def v2_2Request = baseRequest / "obp" / "v2.2.0"
  
  //When new version, this would be the first endpoint to test, to make sure it works well. 
  def getAPIInfo : APIResponse = {
    val request = v2_2Request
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
  
  
  def randomPrivateAccountId(bankId : String) : String = {
    
    def getPrivateAccounts(bankId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
      // privateAccountsAtOneBank of v2.2.0 and below is commented out; v5.1.0 serves the path with the v3.0.0 handler.
      val request = baseRequest / "obp" / "v5.1.0" / "banks" / bankId / "accounts" / "private" <@(consumerAndToken)
      makeGetRequest(request)
    }
    
    val accountsJson = getPrivateAccounts(bankId, user1).body.extractAs[BasicAccountsJSON].accounts //TODO, how to make this map automatically. 
    val randomPosition = nextInt(accountsJson.size)
    accountsJson(randomPosition).id
    
  }
}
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

package code.api.v5_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.createViewJsonV300
import code.api.util.APIUtil.OAuth.{Consumer, Token, _}
import code.api.util.ApiRole
import code.api.util.ApiRole.CanCreateCustomer
import code.api.v1_2_1.{AccountJSON, AccountsJSON}
import code.api.v1_4_0.JSONFactory1_4_0.TransactionRequestAccountJsonV140
import code.api.v2_0_0.{BasicAccountsJSON, TransactionRequestBodyJsonV200}
import code.api.v3_0_0.ViewJsonV300
import code.api.v3_1_0.{CreateAccountRequestJsonV310, CreateAccountResponseJsonV310, CustomerJsonV310}
import code.api.v4_0_0._
import code.api.v5_0_0.PostCustomerJsonV500
import code.consumer.Consumers
import code.entitlement.Entitlement
import code.setup.{APIResponse, DefaultUsers, ServerSetupWithTestData}
import com.openbankproject.commons.model.{AccountRoutingJsonV121, AmountOfMoneyJsonV121, CreateViewJson}
import com.openbankproject.commons.util.ApiShortVersions
import code.setup.OBPReq
import org.json4s.native.Serialization.write

import scala.util.Random
import scala.util.Random.nextInt

trait V510ServerSetup extends ServerSetupWithTestData with DefaultUsers {

  def v4_0_0_Request: OBPReq = baseRequest / "obp" / "v4.0.0"
  def v5_0_0_Request: OBPReq = baseRequest / "obp" / "v5.0.0"
  def v5_1_0_Request: OBPReq = baseRequest / "obp" / "v5.1.0"
  def dynamicEndpoint_Request: OBPReq = baseRequest / "obp" / ApiShortVersions.`dynamic-endpoint`.toString
  def dynamicEntity_Request: OBPReq = baseRequest / "obp" / ApiShortVersions.`dynamic-entity`.toString


  def setRateLimiting(consumerAndToken: Option[(Consumer, Token)], putJson: CallLimitPostJsonV400): APIResponse = {
    val Some((c, _)) = consumerAndToken
    val consumerId = Consumers.consumers.vend.getConsumerByConsumerKey(c.key).map(_.consumerId).getOrElse("")
    Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanUpdateRateLimits.toString)
    val request400 = (v4_0_0_Request / "management" / "consumers" / consumerId / "consumer" / "call-limits").PUT <@ (consumerAndToken)
    makePutRequest(request400, write(putJson))
  }

  def randomBankId : String = {
    def getBanksInfo : APIResponse  = {
      val request = v5_1_0_Request / "banks"
      makeGetRequest(request)
    }
    val banksJson = getBanksInfo.body.extractAs[BanksJson400]
    if (banksJson.banks.isEmpty) {
      // Return a default test bank ID when no banks exist
      "DEFAULT_BANK_ID_NOT_SET_Test"
    } else {
      val randomPosition = nextInt(banksJson.banks.size)
      val bank = banksJson.banks(randomPosition)
      bank.id
    }
  }

  def randomPrivateAccount(bankId: String): AccountJSON = {
    val accountsJson = getPrivateAccounts(bankId, user1).body.extractAs[AccountsJSON].accounts
    if (accountsJson.isEmpty) throw new IllegalStateException(s"No private accounts found for bank $bankId")
    val randomPosition = nextInt(accountsJson.size)
    accountsJson(randomPosition)
  }

  def getPrivateAccountsViaEndpoint(bankId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v5_1_0_Request / "banks" / bankId / "accounts" / "private" <@(consumerAndToken)
    makeGetRequest(request)
  }

  def randomPrivateAccountViaEndpoint(bankId : String): AccountJSON = {
    val accountsJson = getPrivateAccountsViaEndpoint(bankId, user1).body.extractAs[AccountsJSON].accounts
    if (accountsJson.isEmpty) throw new IllegalStateException(s"No private accounts found via endpoint for bank $bankId")
    val randomPosition = nextInt(accountsJson.size)
    accountsJson(randomPosition)
  }

  def createViewViaEndpoint(bankId: String, accountId: String, createViewJson: CreateViewJson, consumerAndToken: Option[(Consumer, Token)]): ViewJsonV300 = {
    def postView(bankId: String, accountId: String, view: CreateViewJson, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
      val request = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "views").POST <@(consumerAndToken)
      makePostRequest(request, write(view))
    }
    val reply = postView(bankId, accountId, createViewJson, consumerAndToken)
    reply.body.extractAs[ViewJsonV300]
  }
  
  // v4.0.0 createAtm is commented out, so the ATM is created with v5.1.0 createAtm.
  def createAtmAtBank(bankId: String): code.api.v5_1_0.AtmJsonV510 = {
    val postAtmJson = SwaggerDefinitionsJSON.postAtmJsonV510.copy(bank_id = bankId)
    val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateAtmAtAnyBank.toString)
    val requestCreateAtm = (v5_1_0_Request / "banks" / bankId / "atms").POST <@ (user1)
    val responseCreateAtm = makePostRequest(requestCreateAtm, write(postAtmJson))
    responseCreateAtm.code should be (201)
    val responseBodyCreateAtm = responseCreateAtm.body.extractAs[code.api.v5_1_0.AtmJsonV510]
    responseBodyCreateAtm.bank_id should be (bankId)
    responseBodyCreateAtm.name should be (postAtmJson.name)
    responseBodyCreateAtm.address should be (postAtmJson.address)
    responseBodyCreateAtm.location should be (postAtmJson.location)
    responseBodyCreateAtm.meta should be (postAtmJson.meta)
    List(responseBodyCreateAtm.monday, responseBodyCreateAtm.tuesday, responseBodyCreateAtm.wednesday,
      responseBodyCreateAtm.thursday, responseBodyCreateAtm.friday, responseBodyCreateAtm.saturday,
      responseBodyCreateAtm.sunday) should be (List(postAtmJson.monday, postAtmJson.tuesday,
      postAtmJson.wednesday, postAtmJson.thursday, postAtmJson.friday, postAtmJson.saturday, postAtmJson.sunday))
    responseBodyCreateAtm.is_accessible should be (postAtmJson.is_accessible)
    responseBodyCreateAtm.located_at should be (postAtmJson.located_at)
    responseBodyCreateAtm.more_info should be (postAtmJson.more_info)
    responseBodyCreateAtm.has_deposit_capability should be (postAtmJson.has_deposit_capability)
    responseBodyCreateAtm.supported_languages should be (postAtmJson.supported_languages)
    responseBodyCreateAtm.services should be (postAtmJson.services)
    responseBodyCreateAtm.accessibility_features should be (postAtmJson.accessibility_features)
    responseBodyCreateAtm.supported_currencies should be (postAtmJson.supported_currencies)
    responseBodyCreateAtm.notes should be (postAtmJson.notes)
    responseBodyCreateAtm.location_categories should be (postAtmJson.location_categories)
    responseBodyCreateAtm.minimum_withdrawal should be (postAtmJson.minimum_withdrawal)
    responseBodyCreateAtm.branch_identification should be (postAtmJson.branch_identification)
    responseBodyCreateAtm.site_identification should be (postAtmJson.site_identification)
    responseBodyCreateAtm.site_name should be (postAtmJson.site_name)
    responseBodyCreateAtm.cash_withdrawal_national_fee should be (postAtmJson.cash_withdrawal_national_fee)
    responseBodyCreateAtm.cash_withdrawal_international_fee should be (postAtmJson.cash_withdrawal_international_fee)
    Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    responseBodyCreateAtm
  }

  def getPrivateAccounts(bankId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v5_1_0_Request / "banks" / bankId / "accounts" / "private" <@(consumerAndToken) //TODO, how can we know which endpoint it called? Although it is V300, but this endpoint called V200-privateAccountsAtOneBank
    makeGetRequest(request)
  }
  def randomPrivateAccountId(bankId : String) : String = {
    val accountsJson = getPrivateAccounts(bankId, user1).body.extractAs[BasicAccountsJSON].accounts //TODO, how to make this map automatically.
    val randomPosition = nextInt(accountsJson.size)
    accountsJson(randomPosition).id
  }

  def createCustomerEndpointV510(bankId: String, legalName: String, mobilePhoneNumber: String): CustomerJsonV310 = {
    Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
    val request = (v5_0_0_Request / "banks" / bankId / "customers").POST <@(user1)
    val response = makePostRequest(request, write(PostCustomerJsonV500(legal_name = legalName,mobile_phone_number = mobilePhoneNumber)))
    Then("We should get a 201")
    response.code should equal(201)
    response.body.extractAs[CustomerJsonV310]
  }

  def createTransactionRequestViaEndpoint(fromBankId: String,
                                          fromAccountId: String,
                                          fromCurrency: String,
                                          fromViewId: String,
                                          amount: String,
                                          toBankId: String,
                                          toAccountId: String,
                                          consumerAndToken: Option[(Consumer, Token)]): TransactionRequestWithChargeJSON400 = {
    val toAccountJson = TransactionRequestAccountJsonV140(toBankId, toAccountId)
    val bodyValue = AmountOfMoneyJsonV121(fromCurrency, amount)
    val description = "Just test it!"
    val transactionRequestBody = TransactionRequestBodyJsonV200(toAccountJson, bodyValue, description)
    val createTransReqRequest = (v5_1_0_Request / "banks" / fromBankId / "accounts" / fromAccountId /
      fromViewId / "transaction-request-types" / "SANDBOX_TAN" / "transaction-requests").POST <@ (consumerAndToken)

    makePostRequest(createTransReqRequest, write(transactionRequestBody)).body.extractAs[TransactionRequestWithChargeJSON400]
  }
  def createAccountViaEndpoint(bankId : String, json: CreateAccountRequestJsonV310, consumerAndToken: Option[(Consumer, Token)]) = {
    val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.canCreateAccount.toString)
    And("We make a request v4.0.0")
    val request400 = (v5_1_0_Request / "banks" / bankId / "accounts" ).POST <@(consumerAndToken)
    val response400 = makePostRequest(request400, write(json))


    Then("We should get a 201")
    response400.code should equal(201)
    val account = response400.body.extractAs[CreateAccountResponseJsonV310]
    account.account_id should not be empty
    Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    account
  }
  def grantUserAccessToViewViaEndpoint(bankId: String,
                                       accountId: String,
                                       userId: String,
                                       consumerAndToken: Option[(Consumer, Token)],
                                       postBody: PostViewJsonV400
                                      ): ViewJsonV300 = {
    val postJson = PostAccountAccessJsonV400(userId, postBody)
    val request = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "account-access" / "grant").POST <@ (consumerAndToken)
    val response = makePostRequest(request, write(postJson))
    Then("We should get a 201 and check the response body")
    response.code should equal(201)
    response.body.extractAs[ViewJsonV300]
  }
  def createTransactionRequest(bankId: String, amountOnMoney: String): (String, String, String) = {
    // Create a Bank
    val bank = createBank(bankId)
    val addAccountJson1 = SwaggerDefinitionsJSON.createAccountRequestJsonV310
      .copy(user_id = resourceUser1.userId, balance = AmountOfMoneyJsonV121("EUR","0"),
        account_routings = List(AccountRoutingJsonV121(Random.nextString(10), Random.nextString(10))))
    val addAccountJson2 = SwaggerDefinitionsJSON.createAccountRequestJsonV310
      .copy(user_id = resourceUser1.userId, balance = AmountOfMoneyJsonV121("EUR","0"),
        account_routings = List(AccountRoutingJsonV121(Random.nextString(10), Random.nextString(10))))
    // Create from account
    val fromAccount = createAccountViaEndpoint(bank.bankId.value, addAccountJson1, user1)
    // Create to account
    val toAccount = createAccountViaEndpoint(bank.bankId.value, addAccountJson2, user1)
    // Create a custom view
    val customViewJson = createViewJsonV300.copy(name = "_cascade_delete", metadata_view = "_cascade_delete", is_public = false).toCreateViewJson
    val customView = createViewViaEndpoint(bank.bankId.value, fromAccount.account_id, customViewJson, user1)
    // Grant access to the view
    grantUserAccessToViewViaEndpoint(
      bank.bankId.value,
      fromAccount.account_id,
      resourceUser1.userId,
      user1,
      PostViewJsonV400(view_id = customView.id, is_system = false)
    )
    // Create a Transaction Request
    val transactionRequest = createTransactionRequestViaEndpoint(
      fromBankId = bank.bankId.value,
      fromAccountId = fromAccount.account_id,
      fromCurrency = fromAccount.balance.currency,
      fromViewId = customView.id,
      amount = amountOnMoney,
      toBankId = bank.bankId.value,
      toAccountId = toAccount.account_id,
      user1
    )
    val transactionId = transactionRequest.transaction_ids.headOption.getOrElse("")
    (fromAccount.account_id, toAccount.account_id, transactionId)
  }
  
}
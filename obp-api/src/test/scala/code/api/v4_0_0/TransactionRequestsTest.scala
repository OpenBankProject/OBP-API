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

package code.api.v4_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.Constant

import java.util.{Date, UUID}
import code.api.ChargePolicy
import code.api.Constant._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.{createPhysicalCardJsonV500, postAgentJsonV510}
import code.api.util.APIUtil.OAuth._
import code.api.util.APIUtil.extractErrorMessageCode
import code.api.util.ApiRole.{CanCreateAnyTransactionRequest, CanCreateCardsForBank, canUpdateAgentStatusAtAnyBank}
import code.api.util.ErrorMessages._
import code.api.util.{APIUtil, ErrorMessages}
import code.api.v1_4_0.JSONFactory1_4_0.{ChallengeAnswerJSON, TransactionRequestAccountJsonV140}
import code.api.v2_0_0.TransactionRequestBodyJsonV200
import code.api.v2_1_0._
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.api.v5_0_0.PhysicalCardJsonV500
import code.api.v5_1_0.{AgentJsonV510, PutAgentJsonV510}
import code.bankconnectors.Connector
import code.customer.CustomerX
import code.usercustomerlinks.UserCustomerLink
import code.entitlement.Entitlement
import code.fx.fx
import code.model.BankAccountX
import code.setup.{APIResponse, DefaultUsers}
import com.openbankproject.commons.model.enums.TransactionRequestStatus
import com.openbankproject.commons.model.enums.TransactionRequestTypes._
import com.openbankproject.commons.model.enums.TransactionRequestTypes
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model._
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import scala.collection.immutable.List

class TransactionRequestsTest extends V400ServerSetup with DefaultUsers {

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.createTransactionRequestAccount))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.createTransactionRequestAccountOtp))
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.getTransactionRequest))
  object ApiEndpoint4 extends Tag(nameOf(Implementations4_0_0.createTransactionRequestSepa))
  object ApiEndpoint5 extends Tag(nameOf(Implementations4_0_0.createTransactionRequestCounterparty))
  object ApiEndpoint6 extends Tag(nameOf(Implementations4_0_0.createTransactionRequestRefund))
  object ApiEndpoint7 extends Tag(nameOf(Implementations4_0_0.createTransactionRequestFreeForm))
  object ApiEndpoint8 extends Tag(nameOf(Implementations4_0_0.answerTransactionRequestChallenge))
  object ApiEndpoint9 extends Tag(nameOf(Implementations4_0_0.createTransactionRequestSimple))
  object ApiEndpoint10 extends Tag(nameOf(Implementations4_0_0.createTransactionRequestCard))
  object ApiEndpoint11 extends Tag(nameOf(Implementations4_0_0.createTransactionRequestAgentCashWithDrawal))

  def transactionCount(accounts: BankAccount*): Int = {
    accounts.foldLeft(0)((accumulator, account) => {
      accumulator + Connector.connector.vend.getTransactionsLegacy(account.bankId, account.accountId, None).map(_._1).openOrThrowException(attemptedToOpenAnEmptyBox).size
    })
  }

  private def balanceOf(bankId: BankId, accountId: AccountId): BigDecimal =
    BankAccountX(bankId, accountId).map(_.balance).getOrElse(fail("couldn't get the account"))

  def defaultSetup(transactionRequestTypeInput : String) = new DefaultSetup(transactionRequestTypeInput)
  
  class DefaultSetup(transactionRequestTypeInput : String) {

      val sharedChargePolicy = ChargePolicy.withName("SHARED").toString
      var transactionRequestType: String = transactionRequestTypeInput
      val testBank = createBank("__transactions-test-bank2")
      val bankId = testBank.bankId
      val accountId1 = AccountId("__acc1__")
      val accountId2 = AccountId("__acc2__")

      var amt = BigDecimal("12.50")
      var fromCurrency = if(transactionRequestTypeInput == SEPA.toString) "EUR" else "AED"
      var toCurrency = if(transactionRequestTypeInput == SEPA.toString) "EUR" else "AED"

      def setCurrencyAndAmt(fromCurrency: String, toCurrency: String, amt: String) = {
        this.fromCurrency = fromCurrency
        this.toCurrency = toCurrency
        this.amt = BigDecimal(amt)
        updateAccountCurrency(bankId, accountId2, toCurrency)
      }

      createAccountRelevantResource(Some(resourceUser1), bankId, accountId1, fromCurrency)
      createAccountRelevantResource(Some(resourceUser1), bankId, accountId2, toCurrency)

      def getFromAccount: BankAccount = {
        BankAccountX(bankId, accountId1).getOrElse(fail("couldn't get from account"))
      }

      def getToAccount: BankAccount = {
        BankAccountX(bankId, accountId2).getOrElse(fail("couldn't get to account"))
      }

      val fromAccount = getFromAccount
      val toAccount = getToAccount

      var totalTransactionsBefore = transactionCount(fromAccount, toAccount)

      var beforeFromBalance = fromAccount.balance
      var beforeToBalance = toAccount.balance

      //we expected transfer amount
      val zero: BigDecimal = BigDecimal(0)
      var expectedAmtTo = fx.exchangeRate(fromCurrency, toCurrency, Some(fromAccount.bankId.value), None) match {
        case Some(exchangeRate) => amt * exchangeRate
        case _ => amt * BigDecimal("0")
      }
      // We debit the From
      var expectedFromNewBalance = beforeFromBalance - amt
      // We credit the To
      var expectedToNewBalance = beforeToBalance + expectedAmtTo

      var transactionRequestId = TransactionRequestId("__trans1")
      var toAccountJson = TransactionRequestAccountJsonV140(toAccount.bankId.value, toAccount.accountId.value)

      var bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
      val description = "Just test it!"
      var transactionRequestBody = TransactionRequestBodyJsonV200(toAccountJson, bodyValue, description)

      // prepare for Answer Transaction Request Challenge endpoint
      var challengeId = ""
      var transRequestId = ""
      var answerJson = ChallengeAnswerJson400(id = challengeId, answer = "123")

      //prepare for counterparty and SEPA stuff
      //For SEPA, otherAccountRoutingScheme must be 'IBAN'
      val counterpartySEPA = createCounterparty(bankId.value, accountId1.value, accountId2.value, true, UUID.randomUUID.toString);
      //For Counterpart local mapper, the  mOtherAccountRoutingScheme='OBP' and  mOtherBankRoutingScheme = 'OBP'
      val counterpartyCounterparty = createCounterparty(bankId.value, accountId1.value, accountId2.value, true, UUID.randomUUID.toString);

      val request = (v5_1_0_Request / "banks" / bankId.value / "agents").POST  <@ (user1)
      val response = makePostRequest(request, write(postAgentJsonV510.copy(currency=fromAccount.currency)))
      val agentCashWithdrawalAgent = response.body.extractAs[AgentJsonV510]

    {
      val putAgentJsonV510  = PutAgentJsonV510(
        is_pending_agent = false,
        is_confirmed_agent = true
      )
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateAgentStatusAtAnyBank.toString)
      val request = (v5_1_0_Request / "banks" / bankId.value / "agents"/ agentCashWithdrawalAgent.agent_id).PUT <@ user1
      val response = makePutRequest(request, write(putAgentJsonV510))
      response.code should equal(200)
      response.body.extractAs[AgentJsonV510].is_pending_agent should equal(putAgentJsonV510.is_pending_agent)
      response.body.extractAs[AgentJsonV510].is_confirmed_agent should equal(putAgentJsonV510.is_confirmed_agent)
    }
    
      var transactionRequestBodySEPA = TransactionRequestBodySEPAJSON(bodyValue, IbanJson(counterpartySEPA.otherAccountSecondaryRoutingAddress), description, sharedChargePolicy)

      var transactionRequestBodyAgentCashWithdrawal = TransactionRequestBodyAgentJsonV400(AgentCashWithdrawalJson(agentCashWithdrawalAgent.bank_id,agentCashWithdrawalAgent.agent_number), bodyValue, description, sharedChargePolicy)
      var transactionRequestBodyCounterparty = TransactionRequestBodyCounterpartyJSON(CounterpartyIdJson(counterpartyCounterparty.counterpartyId), bodyValue, description,sharedChargePolicy)
      var transactionRequestBodySimple = TransactionRequestBodySimpleJsonV400(SwaggerDefinitionsJSON.postSimpleCounterpartyJson400.copy(
        other_account_routing_address = counterpartyCounterparty.otherAccountRoutingAddress,
        other_bank_routing_address= counterpartyCounterparty.otherBankRoutingAddress,
        other_branch_routing_address= counterpartyCounterparty.otherBranchRoutingAddress,
        other_account_secondary_routing_address= counterpartyCounterparty.otherAccountSecondaryRoutingAddress
      ), bodyValue, description, sharedChargePolicy)

      val customerId = createAndGetCustomerIdViaEndpoint(bankId.value, resourceUser1.userId)
      val requestWithAuthUser = (v5_0_0_Request / "management" /"banks" / bankId.value / "cards" ).POST <@ (user1)
      val properCardJson = createPhysicalCardJsonV500.copy(
        account_id = fromAccount.accountId.value,
        issue_number = "123",
        customer_id = customerId,
        expires_date = org.apache.commons.lang3.time.DateUtils.addMonths(new Date(), 3)
      )
      Entitlement.entitlement.vend.addEntitlement(bankId.value, resourceUser1.userId, CanCreateCardsForBank.toString)
      val responseProper = makePostRequest(requestWithAuthUser, write(properCardJson))
      val cardJsonV500 = responseProper.body.extractAs[PhysicalCardJsonV500]
      
      var transactionRequestBodyCard = TransactionRequestBodyCardJsonV400(
        card  = CardJsonV400(
          card_type = cardJsonV500.card_type,
          brand = cardJsonV500.brand,
          cvv = cardJsonV500.cvv,
          card_number = cardJsonV500.card_number,
          name_on_card = cardJsonV500.name_on_card,
          expiry_year = (cardJsonV500.expires_date.getYear+1900).toString,
          expiry_month = (cardJsonV500.expires_date.getMonth+1).toString
        ),
        CounterpartyIdJson(counterpartyCounterparty.counterpartyId), 
        bodyValue, 
        description
    )

      def setAnswerTransactionRequest(challengeId: String = this.challengeId, transRequestId: String = this.transRequestId, consumerAndToken: Option[(Consumer, Token)] = user1 , challengeAnswer:String = "123") = {
        this.challengeId = challengeId
        this.transRequestId = transRequestId
        answerJson = ChallengeAnswerJson400(id = challengeId, answer = challengeAnswer)
        val answerRequestNew = (v4_0_0_Request / "banks" / testBank.bankId.value / "accounts" / fromAccount.accountId.value /
          SYSTEM_OWNER_VIEW_ID / "transaction-request-types" / transactionRequestType / "transaction-requests" / transRequestId / "challenge").POST <@ (consumerAndToken)
        answerRequest = answerRequestNew
      }

      def setCreateTransactionRequestType(transactionRequestType: String) = {
        this.transactionRequestType = transactionRequestType
        val createTransReqRequestNew = (v4_0_0_Request / "banks" / testBank.bankId.value / "accounts" / fromAccount.accountId.value /
          SYSTEM_OWNER_VIEW_ID / "transaction-request-types" / transactionRequestType / "transaction-requests").POST <@ (user1)
        createTransReqRequest = createTransReqRequestNew
      }

      /**
        * Create Transaction Request. -- V400
        */
      var createTransReqRequest = (v4_0_0_Request / "banks" / testBank.bankId.value / "accounts" / fromAccount.accountId.value /
        SYSTEM_OWNER_VIEW_ID / "transaction-request-types" / transactionRequestType / "transaction-requests").POST <@ (user1)
    
      var createTransReqRequestCard = (v4_0_0_Request / "transaction-request-types" / "CARD" / "transaction-requests").POST <@ (user1)
    
      def makeCreateTransReqRequest: APIResponse = makePostRequest(createTransReqRequest, write(transactionRequestBody))
      def makeCreateTransReqRequestSEPA: APIResponse = makePostRequest(createTransReqRequest, write(transactionRequestBodySEPA))
      def makeCreateTransReqRequestCounterparty: APIResponse = makePostRequest(createTransReqRequest, write(transactionRequestBodyCounterparty))
      def makeCreateTransReqRequestAgentCashWithdrawal: APIResponse = makePostRequest(createTransReqRequest, write(transactionRequestBodyAgentCashWithdrawal))
      def makeCreateTransReqRequestSimple: APIResponse = makePostRequest(createTransReqRequest, write(transactionRequestBodySimple))
      def makeCreateTransReqRequestCard: APIResponse = makePostRequest(createTransReqRequestCard, write(transactionRequestBodyCard))

      def checkAllCreateTransReqResBodyField(createTransactionRequestResponse: APIResponse, withChallenge: Boolean): Unit = {
        Then("we should get a 201 created code")
        (createTransactionRequestResponse.code) should equal(201)

        Then("We should have a new transaction id in response body")
        transRequestId = (createTransactionRequestResponse.body \ "id").values.toString
        transRequestId should not equal ("")

        if (withChallenge) {
          Then("We should have the INITIATED status in response body")
          (createTransactionRequestResponse.body \ "status").values.toString should equal(TransactionRequestStatus.INITIATED.toString)
          Then("The transaction_ids filed should be empty")
          (createTransactionRequestResponse.body \ "transaction_ids").values.toString should equal("List()")
          Then("Challenge should have body, this is the with challenge scenario")
          (createTransactionRequestResponse.body \ "challenges").children.size should not equal (0)
          challengeId = (createTransactionRequestResponse.body \ "challenges" \ "id").children.headOption.map(_.values.toString).getOrElse("")
          challengeId should not equal ("")
        } else {
          Then("We should have the COMPLETED status in response body")
          (createTransactionRequestResponse.body \ "status").values.toString should equal(TransactionRequestStatus.COMPLETED.toString)
          Then("The transaction_ids filed should be not empty")
          (createTransactionRequestResponse.body \ "transaction_ids").values.toString should not equal ("List()")
          Then("Challenge should be null, this is the no challenge scenario")
          (createTransactionRequestResponse.body \ "challenge").children.size should equal(0)
        }

        Then("We should have a new TransactionIds value")
        (createTransactionRequestResponse.body \ "transaction_ids").values.toString should not equal ("")

      }

      /**
        * Get all Transaction Requests. - V400
        */
      // getTransactionRequests of v4.0.0 and below is commented out, so the requests are listed
      // through v5.1.0, which names the list transaction_requests and the id transaction_request_id.
      var getTransReqRequest = (v5_1_0_Request / "banks" / testBank.bankId.value / "accounts" / fromAccount.accountId.value /
        SYSTEM_OWNER_VIEW_ID / "transaction-requests").GET <@ (user1)

      def makeGetTransReqRequest = makeGetRequest(getTransReqRequest, List(("from_date", APIUtil.epochTimeString),("to_date", APIUtil.DefaultToDateString)))

      def checkAllGetTransReqResBodyField(getTransactionRequestResponse: APIResponse, withChellenge: Boolean): Unit = {
        Then("we should get a 200 created code")
        (getTransactionRequestResponse.code) should equal(200)

        And("We should have a new transaction id in response body")
        (getTransactionRequestResponse.body \ "transaction_requests" \ "transaction_request_id").values.toString should not equal ("")

        if (withChellenge) {
          And("We should have the INITIATED status in response body")
          (getTransactionRequestResponse.body \ "transaction_requests" \ "status").extract[List[String]] should equal(List(TransactionRequestStatus.INITIATED.toString))

          And("Challenge should be not null, this is the no challenge scenario")
          (getTransactionRequestResponse.body \ "transaction_requests" \ "challenge").children.size should not equal (0)

          And("We should have be null value for TransactionIds")
          (getTransactionRequestResponse.body \ "transaction_requests" \ "transaction_ids").children.headOption.map(_.values.toString).getOrElse("List()") should equal("List()")
        } else {
          And("We should have the COMPLETED status in response body")
          (getTransactionRequestResponse.body \ "transaction_requests" \ "status").extract[List[String]] should equal(List(TransactionRequestStatus.COMPLETED.toString))

          And("Challenge should be null, this is the no challenge scenario")
          (getTransactionRequestResponse.body \ "transaction_requests" \ "challenge").children.headOption.map(_.children.size).getOrElse(0) should equal(0)

          And("We should have a new TransactionIds value")
          (getTransactionRequestResponse.body \ "transaction_requests" \ "transaction_ids").values.toString should not equal ("")
        }

      }

      /**
        * Get Transactions for Account (Full) -- V400
        */
      var getTransactionRequest = (v4_0_0_Request / "banks" / testBank.bankId.value / "accounts" / fromAccount.accountId.value / SYSTEM_OWNER_VIEW_ID / "transactions").GET <@ (user1)

      def makeGetTransRequest = makeGetRequest(getTransactionRequest, List(("from_date", APIUtil.epochTimeString),("to_date", APIUtil.DefaultToDateString)))

      def checkAllGetTransResBodyField(getTransactionResponse: APIResponse, withChellenge: Boolean): Unit = {
        Then("we should get a 200 created code")
        (getTransactionResponse.code) should equal(200)
        And("we should get the body size is one")
        (getTransactionResponse.body.children.size) should equal(1)
        if (withChellenge) {
          And("we should get None, there is no transaction yet")
          ((getTransactionResponse.body \ "transactions"\"details").toString contains (description)) should not equal(true)
        } else {
          And("we should get the body description value is as we set before")
          ((getTransactionResponse.body \ "transactions"\"details").toString contains (description)) should equal(true)
        }
      }

      /**
        * check the balance, after the transactions.
        *
        * @param finishedTransaction : finished the transaction or not ? If finished it is true, if it is not it is false.
        */
      def checkBankAccountBalance(finishedTransaction: Boolean): Unit = {
        val toAccount = getToAccount
        val fromAccount = getFromAccount
        val rate = fx.exchangeRate(fromAccount.currency, toAccount.currency, Some(fromAccount.bankId.value), None)
        val convertedAmount = fx.convert(amt, rate, toAccount.currency)
        val fromAccountBalance = fromAccount.balance
        val toAccountBalance = toAccount.balance


        if (finishedTransaction ) {
          if(transactionRequestTypeInput.equals(FREE_FORM.toString)){
            Then("FREE_FORM just transfer money to itself, the money should be the same as before ")
            fromAccountBalance should equal((beforeFromBalance))
            And("there should now be 2 new transactions in the database")
            transactionCount(fromAccount, toAccount) should equal(totalTransactionsBefore+2)
          } else if(transactionRequestTypeInput.equals(AGENT_CASH_WITHDRAWAL.toString)){
            Then(s"$AGENT_CASH_WITHDRAWAL can only check fromAccount, agent account can not be checked here.")
            fromAccountBalance should equal((beforeFromBalance - amt))
            And("there should now be 1 new transactions in the database")
            transactionCount(fromAccount) should equal(totalTransactionsBefore+1)
          } else {
            Then("check that the balances have been properly decreased/increased (since we handle that logic for sandbox accounts at least) ")
            fromAccountBalance should equal((beforeFromBalance - amt))
            And("the account receiving the payment should have a new balance plus the amount paid")
            toAccountBalance should equal(beforeToBalance + convertedAmount)
            And("there should now be 2 new transactions in the database (one for the sender, one for the receiver")
            transactionCount(fromAccount, toAccount) should equal(totalTransactionsBefore + 2)
          }
        } else {
          Then("No transaction, it should be the same as before ")
          fromAccountBalance should equal((beforeFromBalance))
          And("No transaction, it should be the same as before ")
          toAccountBalance should equal(beforeToBalance)
          And("No transaction, it should be the same as before ")
          transactionCount(fromAccount, toAccount) should equal(totalTransactionsBefore)
        }
      }

      /**
        * Answer Transaction Request Challenge - V400
        */

      var answerRequest = (v4_0_0_Request / "banks" / testBank.bankId.value / "accounts" / fromAccount.accountId.value /
        SYSTEM_OWNER_VIEW_ID / "transaction-request-types" / transactionRequestType / "transaction-requests" / transRequestId / "challenge").POST <@ (user1)

      def makeAnswerRequest = makePostRequest(answerRequest, write(answerJson))

      def checkAllAnsTransReqBodyFields(ansTransReqResponse: APIResponse, withChallenge: Boolean): Unit = {
        Then("we should get a 202 created code")
        (ansTransReqResponse.code) should equal(202)

        And("we should get the body sie is 10, the response Json body have 10 Attributes")
        (ansTransReqResponse.body.children.size) should equal(10)

        Then("We should have a new TransactionIds value")
        (ansTransReqResponse.body \ "transaction_ids").values.toString should not equal ("")

        Then("We should have the COMPLETED status in response body")
        (ansTransReqResponse.body \ "status").values.toString should equal(TransactionRequestStatus.COMPLETED.toString)
      }
    }

  Feature("Security Tests: permissions, roles, views...") {


    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No login user", ApiEndpoint1) {}
    } else {
      Scenario("No login user", ApiEndpoint1) {

        val helper = defaultSetup(ACCOUNT.toString)

        Then("We call the 'Create Transaction Request.' without the login user")
        var request = (v4_0_0_Request / "banks" / helper.fromAccount.bankId.value / "accounts" / helper.fromAccount.accountId.value /
          SYSTEM_OWNER_VIEW_ID / "transaction-request-types" / helper.transactionRequestType / "transaction-requests").POST
        var response = makePostRequest(request, write(helper.transactionRequestBody))


        Then("we should get a 401 created code")
        response.code should equal(401)

        Then("We should have the error message")
        response.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.AuthenticatedUserIsRequired)

      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No owner view , No CanCreateAnyTransactionRequest role", ApiEndpoint1) {}
    } else {
      Scenario("No owner view, No CanCreateAnyTransactionRequest role", ApiEndpoint1) {

        val helper = defaultSetup(ACCOUNT.toString)

        Then("We used the login user2, but it does not have the owner view and CreateTransactionRequest role ")
        val request = (v4_0_0_Request / "banks" / helper.testBank.bankId.value / "accounts" / helper.fromAccount.accountId.value /
          SYSTEM_OWNER_VIEW_ID / "transaction-request-types" / helper.transactionRequestType / "transaction-requests").POST <@ (user2)
        val response = makePostRequest(request, write(helper.transactionRequestBody))

        Then("we should get a 400 created code")
        response.code should equal(400)

        Then("We should have the error: " + ErrorMessages.InsufficientAuthorisationToCreateTransactionRequest)
        val error: String = (response.body \ "message").values.toString
        error contains(ErrorMessages.InsufficientAuthorisationToCreateTransactionRequest) should be (true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No owner view, With CanCreateAnyTransactionRequest role", ApiEndpoint1) {}
    } else {
      Scenario("No owner view, With CanCreateAnyTransactionRequest role", ApiEndpoint1) {

        val helper = defaultSetup(ACCOUNT.toString)

        Then("We grant the CanCreateAnyTransactionRequest role to user3")
        addEntitlement(helper.bankId.value, resourceUser3.userId, CanCreateAnyTransactionRequest.toString)

        Then("We used the login user3, it does not have the owner view ,but has the  CreateTransactionRequest role ")
        var request = (v4_0_0_Request / "banks" / helper.testBank.bankId.value / "accounts" / helper.fromAccount.accountId.value /
          SYSTEM_OWNER_VIEW_ID / "transaction-request-types" / helper.transactionRequestType / "transaction-requests").POST <@ (user3)
        var response = makePostRequest(request, write(helper.transactionRequestBody))

        Then("we should get a 201 created code")
        response.code should equal(201)

      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("Invalid transactionRequestType", ApiEndpoint1) {}
    } else {
      Scenario("Invalid transactionRequestType", ApiEndpoint1) {

        val helper = defaultSetup(ACCOUNT.toString)

        Then("We grant the CanCreateAnyTransactionRequest role to user3")
        addEntitlement(helper.bankId.value, resourceUser3.userId, CanCreateAnyTransactionRequest.toString)

        Then("We call createTransactionRequest with invalid transactionRequestType - V400")
        val invalidTransactionRequestType = "invalidTransactionRequestType"
        var request = (v4_0_0_Request / "banks" / helper.fromAccount.bankId.value / "accounts" / helper.fromAccount.accountId.value /
          SYSTEM_OWNER_VIEW_ID / "transaction-request-types" / invalidTransactionRequestType / "transaction-requests").POST <@ (user3)
        var response = makePostRequest(request, write(helper.transactionRequestBody))

        Then("we should get a 400 created code")
        response.code should equal(400)

        response.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.InvalidTransactionRequestType)

      }
    }

  }

  Feature("we can create transaction requests -- ACCOUNT") {

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, No FX (same currencies)", ApiEndpoint1) {}
    } else {
      Scenario("No challenge, No FX (same currencies)", ApiEndpoint1) {

        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(ACCOUNT.toString)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequest

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, false)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, false)

        When("We checked all the data in database, we need check the account amout info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, With FX ", ApiEndpoint1) {}
    } else {
      Scenario("No challenge, With FX ", ApiEndpoint1) {

        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(ACCOUNT.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "10"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBody = helper.transactionRequestBody.copy(value= helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequest

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, false)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, false)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(true)

      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, No FX", ApiEndpoint1, ApiEndpoint2) {}
    } else {
      Scenario("With challenge, No FX ", ApiEndpoint1, ApiEndpoint2) {
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(ACCOUNT.toString)
        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "AED"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBody = helper.transactionRequestBody.copy(value= helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequest
        And("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        Then("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest
        And("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        Then("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        And("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest()
        And("we call the endpoint")
        val ansReqResponse = helper.makeAnswerRequest
        And("We check the all the fields of getAnsReqResponse body ")
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }

      Scenario("With challenge, No FX, test the allowed_attempts times ", ApiEndpoint1, ApiEndpoint2) {
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(ACCOUNT.toString)
        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "AED"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBody = helper.transactionRequestBody.copy(value= helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequest
        And("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)


        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest(challengeAnswer ="1234")
        And("we call the endpoint")
        val ansReqResponse1 = helper.makeAnswerRequest
        val ansReqResponse2 = helper.makeAnswerRequest
        val ansReqResponse3 = helper.makeAnswerRequest
        ansReqResponse3.code should be (400)
        ansReqResponse3.body.toString contains("OBP-40016: Invalid Challenge Answer") should be (true)

        Then("We use the proper answer `123` and check the response. ")
        helper.setAnswerTransactionRequest(challengeAnswer ="123")
        val ansReqResponse4 = helper.makeAnswerRequest
        ansReqResponse4.code should be (400)
        ansReqResponse4.body.toString contains("you've used up your allowed attempts (3 times).") should be (true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, With FX ", ApiEndpoint1, ApiEndpoint2) {}
    } else {
      Scenario("With challenge, With FX ", ApiEndpoint1, ApiEndpoint2) {
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(ACCOUNT.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)

        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBody = helper.transactionRequestBody.copy(value= helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequest

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest()
        And("we call the endpoint")
        val ansReqResponse = helper.makeAnswerRequest
        And("We check the all the fields of getAnsReqResponse body ")
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }
  }

  Feature("a transaction request whose challenge cannot be sent") {

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("is not left waiting for an answer", ApiEndpoint1) {}
    } else {
      Scenario("is not left waiting for an answer", ApiEndpoint1) {
        When("the challenge goes by SMS and no SMS provider is configured")
        setPropsValues("ACCOUNT_OTP_INSTRUCTION_TRANSPORT" -> "SMS")
        val helper = defaultSetup(ACCOUNT.toString)
        val amt = "30000.00"
        helper.setCurrencyAndAmt("AED", "AED", amt)
        helper.bodyValue = AmountOfMoneyJsonV121("AED", amt)
        helper.transactionRequestBody = helper.transactionRequestBody.copy(value = helper.bodyValue)

        Then("creating the transaction request answers 400")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequest
        createTransactionRequestResponse.code should equal(400)

        And("the transaction request it saved is marked FAILED, not INITIATED")
        val getTransReqResponse = helper.makeGetTransReqRequest
        getTransReqResponse.code should equal(200)
        (getTransReqResponse.body \ "transaction_requests" \ "status").extract[List[String]] should equal(
          List(TransactionRequestStatus.FAILED.toString))

        And("the account balance is unchanged")
        helper.checkBankAccountBalance(false)
      }

      Scenario("still goes to the signers who can be reached, when there are enough of them", ApiEndpoint1) {
        When("two of three signers have an address and two answers are required")
        val helper = setUpSignersByEmail(signers = List(resourceUser2, resourceUser3), reachable = List(resourceUser1, resourceUser2))

        Then("the transaction request waits for the answers of the two who were sent a challenge")
        val response = helper.makeCreateTransReqRequestCounterparty
        response.code should equal(201)
        val created = response.body.extractAs[TransactionRequestWithChargeJSON400]
        created.status should equal(TransactionRequestStatus.INITIATED.toString)
        created.challenges.map(_.user_id).toSet should equal(Set(resourceUser1.userId, resourceUser2.userId))
      }

      Scenario("is marked FAILED when fewer signers than the answers required can be reached", ApiEndpoint1) {
        When("one of three signers has an address and two answers are required")
        val helper = setUpSignersByEmail(signers = List(resourceUser2, resourceUser3), reachable = List(resourceUser1))

        Then("creating the transaction request answers 400 and the request is FAILED")
        val response = helper.makeCreateTransReqRequestCounterparty
        response.code should equal(400)
        response.body.extractAs[ErrorMessage].message should include(extractErrorMessageCode(ChallengeRecipientNotFound))
        (helper.makeGetTransReqRequest.body \ "transaction_requests" \ "status").extract[List[String]] should equal(
          List(TransactionRequestStatus.FAILED.toString))
      }
    }
  }

  Feature("a transaction request on an account that needs more answers than it has signers") {
    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("is marked FAILED with the reason", ApiEndpoint1) {}
    } else {
      Scenario("is marked FAILED with the reason", ApiEndpoint1) {
        When("only the owner may answer, can be reached, and two answers are required")
        val helper = setUpSignersByEmail(signers = Nil, reachable = List(resourceUser1))

        Then("the answer says there are too few users who may answer, not that an address is missing")
        val response = helper.makeCreateTransReqRequestCounterparty
        response.code should equal(400)
        response.body.extractAs[ErrorMessage].message should include("OBP-35060")
        (helper.makeGetTransReqRequest.body \ "transaction_requests" \ "status").extract[List[String]] should equal(
          List(TransactionRequestStatus.FAILED.toString))
      }
    }
  }

  Feature("a payment above the challenge threshold whose number of required answers cannot be read") {

    Scenario("it is refused and stored as failed, not left waiting for a challenge nobody gets", ApiEndpoint1) {
      val helper = defaultSetup(COUNTERPARTY.toString)
      val amt = "30000.00"
      helper.setCurrencyAndAmt("AED", "INR", amt)
      helper.bodyValue = AmountOfMoneyJsonV121("AED", amt)
      helper.transactionRequestBodyCounterparty = helper.transactionRequestBodyCounterparty.copy(value = helper.bodyValue)
      createAccountAttributeViaEndpoint(helper.bankId.value, helper.accountId1.value, "REQUIRED_CHALLENGE_ANSWERS", "0",
        "INTEGER", Some(UUID.randomUUID().toString))

      val refused = helper.makeCreateTransReqRequestCounterparty

      withClue(s"body ${refused.body}: ") { refused.code should equal(400) }
      (helper.makeGetTransReqRequest.body \ "transaction_requests" \ "status").extract[List[String]] should equal(
        List(TransactionRequestStatus.FAILED.toString))
    }
  }

  /** A COUNTERPARTY payment above the challenge threshold on an account whose owner and `signers` may answer, two
   * answers required and challenges sent by e-mail; only the `reachable` users are linked to a customer with an
   * e-mail address. */
  private def setUpSignersByEmail(signers: List[User], reachable: List[User]) = {
    setPropsValues("COUNTERPARTY_OTP_INSTRUCTION_TRANSPORT" -> "EMAIL", "mail.test.mode" -> "true")
    val helper = defaultSetup(COUNTERPARTY.toString)
    val amt = "30000.00"
    helper.setCurrencyAndAmt("AED", "INR", amt)
    helper.bodyValue = AmountOfMoneyJsonV121("AED", amt)
    helper.transactionRequestBodyCounterparty = helper.transactionRequestBodyCounterparty.copy(value = helper.bodyValue)
    createAccountAttributeViaEndpoint(helper.bankId.value, helper.accountId1.value, "REQUIRED_CHALLENGE_ANSWERS", "2", "INTEGER", Some(UUID.randomUUID().toString))
    signers.foreach { signer =>
      grantUserAccessToViewViaEndpoint(helper.bankId.value, helper.accountId1.value, signer.userId, user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_OWNER_VIEW_ID, is_system = true))
    }
    reachable.foreach { user =>
      val customer = CustomerX.customerProvider.vend.addCustomer(
        helper.bankId, APIUtil.generateUUID(), "Signer", "", s"${user.userId}@example.com",
        CustomerFaceImage(new Date(), "http://example.com/face.png"),
        new Date(), "single", 0, Nil, "Bachelor", "employed", true, new Date(), None, None, "", "", ""
      ).openOrThrowException("expected the customer to be created")
      UserCustomerLink.userCustomerLink.vend.getOCreateUserCustomerLink(user.userId, customer.customerId, new Date(), true)
    }
    helper
  }

  Feature("we can create transaction requests -- FREE_FORM") {

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, No FX ", ApiEndpoint7) {}
    } else {
      Scenario("No challenge, No FX ", ApiEndpoint7) {

        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(FREE_FORM.toString)
        addEntitlement(helper.bankId.value, resourceUser1.userId, CanCreateAnyTransactionRequest.toString)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequest

        Then("We checked all the fields of createTransact dionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, false)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, false)

        When("We checked all the data in database, we need check the account amout info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, With FX ", ApiEndpoint7) {}
    } else {
      Scenario("No challenge, With FX ", ApiEndpoint7) {

        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(FREE_FORM.toString)
        addEntitlement(helper.bankId.value, resourceUser1.userId, CanCreateAnyTransactionRequest.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "10"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBody = helper.transactionRequestBody.copy(value= helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequest

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, false)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, false)

        When("We checked all the data in database, we need check the account amout info")
        helper.checkBankAccountBalance(true)

      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, No FX", ApiEndpoint7, ApiEndpoint2) {}
    } else {
      Scenario("With challenge, No FX ", ApiEndpoint7, ApiEndpoint2) {
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(FREE_FORM.toString)
        addEntitlement(helper.bankId.value, resourceUser1.userId, CanCreateAnyTransactionRequest.toString)
        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "AED"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBody = helper.transactionRequestBody.copy(value= helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequest
        And("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        Then("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest
        And("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        Then("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        And("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest()
        And("we call the endpoint")
        val ansReqResponse = helper.makeAnswerRequest
        And("We check the all the fields of getAnsReqResponse body ")
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, With FX ", ApiEndpoint7, ApiEndpoint2) {}
    } else {
      Scenario("With challenge, With FX ", ApiEndpoint7, ApiEndpoint2) {
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(FREE_FORM.toString)
        addEntitlement(helper.bankId.value, resourceUser1.userId, CanCreateAnyTransactionRequest.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)

        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBody = helper.transactionRequestBody.copy(value= helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequest

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest()
        And("we call the endpoint")
        val ansReqResponse = helper.makeAnswerRequest
        And("We check the all the fields of getAnsReqResponse body ")
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }
  }

  Feature("we can create transaction requests -- SEPA") {

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, No FX ", ApiEndpoint1) {}
    } else {
      Scenario("No challenge, No FX ", ApiEndpoint1) {

        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(SEPA.toString)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestSEPA

        Then("We checked all the fields of createTransact dionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, false)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, false)

        When("We checked all the data in database, we need check the account amout info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, With FX ", ApiEndpoint1) {}
    } else {
      Scenario("No challenge, With FX ", ApiEndpoint1) {

        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(SEPA.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "EUR"
        val toCurrency = "EUR"
        val amt = "10"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodySEPA = helper.transactionRequestBodySEPA.copy(helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestSEPA

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, false)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, false)

        When("We checked all the data in database, we need check the account amout info")
        helper.checkBankAccountBalance(true)

      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, No FX ", ApiEndpoint1, ApiEndpoint2) {}
    } else {
      Scenario("With challenge, No FX ", ApiEndpoint1, ApiEndpoint2) {
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(SEPA.toString)
        And("We set the special conditions for different currencies")
        val fromCurrency = "EUR"
        val toCurrency = "EUR"
        val amt = "9000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodySEPA = helper.transactionRequestBodySEPA.copy(helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestSEPA
        And("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        Then("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest
        And("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        Then("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        And("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest()
        And("we call the endpoint")
        val ansReqResponse = helper.makeAnswerRequest
        And("We check the all the fields of getAnsReqResponse body ")
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }

    // Ported from the v2.1.0 scenario of the same name, which is commented out with that version.
    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("The maker answers their own challenge on a view without the maker-checker bypass", ApiEndpoint1, ApiEndpoint2) {}
    } else {
      Scenario("The maker answers their own challenge on a view without the maker-checker bypass", ApiEndpoint1, ApiEndpoint2) {
        val helper = defaultSetup(SEPA.toString)
        helper.setCurrencyAndAmt("EUR", "EUR", "9000.00")
        helper.bodyValue = AmountOfMoneyJsonV121("EUR", "9000.00")
        helper.transactionRequestBodySEPA = helper.transactionRequestBodySEPA.copy(helper.bodyValue)
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestSEPA
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        Given("a custom view that may add transaction requests but not bypass maker-checker, granted to user1")
        val fromAccountId = helper.getFromAccount.accountId
        val view = createCustomRandomView(helper.bankId, fromAccountId)
        code.views.system.ViewPermission.resetViewPermissions(view, List(CAN_ADD_TRANSACTION_REQUEST_TO_ANY_ACCOUNT))
        code.views.Views.views.vend.grantAccessToCustomView(
          BankIdAccountIdViewId(helper.bankId, fromAccountId, view.viewId), resourceUser1)

        When("user1, who made the request, answers the challenge through that view")
        val answerThroughView = (v4_0_0_Request / "banks" / helper.bankId.value / "accounts" / fromAccountId.value /
          view.viewId.value / "transaction-request-types" / SEPA.toString / "transaction-requests" / helper.transRequestId / "challenge").POST <@ (user1)
        val response = makePostRequest(answerThroughView, write(ChallengeAnswerJson400(id = helper.challengeId, answer = "123")))

        Then("the answer is refused with MakerCheckerSameUser and the request is not paid")
        response.code should equal(400)
        (response.body \ "message").extractAs[String] should include(MakerCheckerSameUser)
        helper.checkBankAccountBalance(false)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, With FX ", ApiEndpoint1) {}
    } else {
      Scenario("With challenge, With FX ", ApiEndpoint1) {
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(SEPA.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "EUR"
        val toCurrency = "EUR"
        val amt = "9000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)

        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodySEPA = helper.transactionRequestBodySEPA.copy(helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestSEPA

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest()
        And("we call the endpoint")
        val ansReqResponse = helper.makeAnswerRequest
        And("We check the all the fields of getAnsReqResponse body ")
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, another account has a newer counterparty with the same IBAN", ApiEndpoint4, ApiEndpoint8) {}
    } else {
      Scenario("With challenge, another account has a newer counterparty with the same IBAN", ApiEndpoint4, ApiEndpoint8) {
        val helper = defaultSetup(SEPA.toString)
        helper.setCurrencyAndAmt("EUR", "EUR", "9000.00")
        helper.bodyValue = AmountOfMoneyJsonV121("EUR", "9000.00")
        helper.transactionRequestBodySEPA = helper.transactionRequestBodySEPA.copy(helper.bodyValue)

        Given("a newer counterparty with the payee's IBAN, saved on another account and leading to a third account")
        val thirdAccountId = AccountId("__acc3__")
        createAccountRelevantResource(Some(resourceUser2), helper.bankId, thirdAccountId, "EUR")
        val thirdAccountBalanceBefore = balanceOf(helper.bankId, thirdAccountId)
        createCounterparty(helper.bankId.value, helper.accountId2.value, thirdAccountId.value, true, resourceUser2.userId)

        When("the payer creates the SEPA payment and answers the challenge")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestSEPA
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)
        helper.setAnswerTransactionRequest()
        val ansReqResponse = helper.makeAnswerRequest
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("the money goes to the payer's own counterparty, and the third account gets nothing")
        helper.checkBankAccountBalance(true)
        balanceOf(helper.bankId, thirdAccountId) should equal(thirdAccountBalanceBefore)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, another account has a newer counterparty with the same IBAN", ApiEndpoint4) {}
    } else {
      Scenario("No challenge, another account has a newer counterparty with the same IBAN", ApiEndpoint4) {
        val helper = defaultSetup(SEPA.toString)
        // Money to another bank is booked against the paying bank's settlement account.
        if (code.model.dataAccess.MappedBankAccount.find(helper.bankId.value, OUTGOING_SETTLEMENT_ACCOUNT_ID).isEmpty)
          code.model.dataAccess.MappedBankAccount.insert(helper.bankId.value, OUTGOING_SETTLEMENT_ACCOUNT_ID, accountCurrency = "EUR")

        Given("a beneficiary counterparty of the paying account, for an IBAN at another bank")
        val externalIban = org.iban4j.Iban.random().toString
        def saveCounterparty(thisAccountId: AccountId, createdBy: User, accountScheme: String, accountAddress: String, bankScheme: String, bankAddress: String) =
          code.metadata.counterparties.Counterparties.counterparties.vend.createCounterparty(
            createdByUserId = createdBy.userId,
            thisBankId = helper.bankId.value,
            thisAccountId = thisAccountId.value,
            thisViewId = "",
            name = UUID.randomUUID.toString,
            otherAccountRoutingScheme = accountScheme,
            otherAccountRoutingAddress = accountAddress,
            otherBankRoutingScheme = bankScheme,
            otherBankRoutingAddress = bankAddress,
            otherBranchRoutingScheme = "",
            otherBranchRoutingAddress = "",
            isBeneficiary = true,
            otherAccountSecondaryRoutingScheme = "IBAN",
            otherAccountSecondaryRoutingAddress = externalIban,
            description = "",
            currency = "EUR",
            bespoke = Nil
          ).openOrThrowException("The counterparty could not be created")
        saveCounterparty(helper.accountId1, resourceUser1, "BBAN", "EXTERNAL-" + UUID.randomUUID.toString.take(8), "BIC", "EXTERNALXXX")

        And("a newer counterparty with the same IBAN, saved on another account and leading to a third account")
        val thirdAccountId = AccountId("__acc3__")
        createAccountRelevantResource(Some(resourceUser2), helper.bankId, thirdAccountId, "EUR")
        val thirdAccountBalanceBefore = balanceOf(helper.bankId, thirdAccountId)
        saveCounterparty(helper.accountId2, resourceUser2, "OBP", thirdAccountId.value, "OBP", helper.bankId.value)

        When("the payer creates a SEPA payment to that IBAN, below the challenge threshold")
        helper.transactionRequestBodySEPA = helper.transactionRequestBodySEPA.copy(to = IbanJson(externalIban))
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestSEPA
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        Then("the payer is debited, and the third account gets nothing")
        helper.getFromAccount.balance should equal(helper.beforeFromBalance - helper.amt)
        balanceOf(helper.bankId, thirdAccountId) should equal(thirdAccountBalanceBefore)
      }
    }
  }

  Feature("we can create transaction requests -- COUNTERPARTY") {

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, No FX ", ApiEndpoint1) {}
    } else {
      Scenario("No challenge, No FX ", ApiEndpoint1) {

        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(COUNTERPARTY.toString)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestCounterparty

        Then("We checked all the fields of createTransact dionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, false)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, false)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, With FX ", ApiEndpoint1) {}
    } else {
      Scenario("No challenge, With FX ", ApiEndpoint1) {

        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(COUNTERPARTY.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "10"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodyCounterparty = helper.transactionRequestBodyCounterparty.copy(value=helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestCounterparty

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, false)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, false)

        When("We checked all the data in database, we need check the account amout info")
        helper.checkBankAccountBalance(true)

      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, No FX ", ApiEndpoint1) {}
    } else {
      Scenario("With challenge, No FX ", ApiEndpoint1) {
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(COUNTERPARTY.toString)
        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "AED"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodyCounterparty = helper.transactionRequestBodyCounterparty.copy(value=helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestCounterparty
        And("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        Then("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest
        And("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        Then("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        And("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest()
        And("we call the endpoint")
        val ansReqResponse = helper.makeAnswerRequest
        And("We check the all the fields of getAnsReqResponse body ")
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, With FX", ApiEndpoint1) {}
    } else {
      Scenario("With challenge, With FX", ApiEndpoint1) {
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(COUNTERPARTY.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)

        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodyCounterparty = helper.transactionRequestBodyCounterparty.copy(value=helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestCounterparty

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest()
        And("we call the endpoint")
        val ansReqResponse = helper.makeAnswerRequest
        And("We check the all the fields of getAnsReqResponse body ")
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With N challenges, With FX", ApiEndpoint1) {}
    } else {
      Scenario("With N challenges, With FX", ApiEndpoint1) {
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(COUNTERPARTY.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)

        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodyCounterparty = helper.transactionRequestBodyCounterparty.copy(value=helper.bodyValue)

        createAccountAttributeViaEndpoint(
          helper.bankId.value, 
          helper.accountId1.value, 
          "REQUIRED_CHALLENGE_ANSWERS", 
          "2", 
          "INTEGER",
          Some("LKJL98769F")
        )

        val grantedView = grantUserAccessToViewViaEndpoint(
          helper.bankId.value,
          helper.accountId1.value,
          resourceUser2.userId,
          user1,
          PostViewJsonV400(view_id = Constant.SYSTEM_OWNER_VIEW_ID, is_system = true)
        )

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestCounterparty
        val createTransactionRequestJsonResponse = createTransactionRequestResponse.body.extractAs[TransactionRequestWithChargeJSON400]
        createTransactionRequestJsonResponse.status should equal(TransactionRequestStatus.INITIATED.toString)

        val challengeOfUser1: Option[ChallengeJsonV400] = createTransactionRequestJsonResponse.challenges.find(_.user_id == resourceUser1.userId)
        val challengeOfUser2: Option[ChallengeJsonV400] = createTransactionRequestJsonResponse.challenges.find(_.user_id == resourceUser2.userId)

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest(challengeId = challengeOfUser1.map(_.id).getOrElse(""))
        And("we call the endpoint")
        val ansReqResponseUser1 = helper.makeAnswerRequest
        ansReqResponseUser1.body.extractAs[ErrorMessage].message contains extractErrorMessageCode(NextChallengePending) should be (true)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest(
          challengeId = challengeOfUser2.map(_.id).getOrElse(""),
          consumerAndToken = user2
        )
        And("we call the endpoint")
        val ansReqResponseUser2 = helper.makeAnswerRequest
        ansReqResponseUser2.body.extractAs[TransactionRequestWithChargeJSON400].status should equal(TransactionRequestStatus.COMPLETED.toString)
      }
    }

  }
  
  
  Feature(s"we can create transaction requests -- $AGENT_CASH_WITHDRAWAL") {


    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, No FX ", ApiEndpoint11) {}
    } else {
      Scenario("No challenge, No FX ", ApiEndpoint11) {

        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD,AGENT_CASH_WITHDRAWAL")
        setPropsValues("AGENT_CASH_WITHDRAWAL_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")

        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(AGENT_CASH_WITHDRAWAL.toString)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestAgentCashWithdrawal

        Then("We checked all the fields of createTransact dionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, false)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, false)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, With FX ", ApiEndpoint11) {}
    } else {
      Scenario("No challenge, With FX ", ApiEndpoint11) {

        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD,AGENT_CASH_WITHDRAWAL")
        setPropsValues("AGENT_CASH_WITHDRAWAL_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(AGENT_CASH_WITHDRAWAL.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "10"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodyAgentCashWithdrawal = helper.transactionRequestBodyAgentCashWithdrawal.copy(value=helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestAgentCashWithdrawal

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, false)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, false)

        When("We checked all the data in database, we need check the account amout info")
        helper.checkBankAccountBalance(true)

      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, No FX ", ApiEndpoint11) {}
    } else {
      Scenario("With challenge, No FX ", ApiEndpoint11) {

        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD,AGENT_CASH_WITHDRAWAL")
        setPropsValues("AGENT_CASH_WITHDRAWAL_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(AGENT_CASH_WITHDRAWAL.toString)
        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "AED"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodyAgentCashWithdrawal = helper.transactionRequestBodyAgentCashWithdrawal.copy(value=helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestAgentCashWithdrawal
        And("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        Then("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest
        And("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        Then("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        And("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest()
        And("we call the endpoint")
        val ansReqResponse = helper.makeAnswerRequest
        And("We check the all the fields of getAnsReqResponse body ")
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, With FX", ApiEndpoint11) {}
    } else {
      Scenario("With challenge, With FX", ApiEndpoint11) {

        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD,AGENT_CASH_WITHDRAWAL")
        setPropsValues("AGENT_CASH_WITHDRAWAL_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(AGENT_CASH_WITHDRAWAL.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)

        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodyAgentCashWithdrawal = helper.transactionRequestBodyAgentCashWithdrawal.copy(value=helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestAgentCashWithdrawal

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest()
        And("we call the endpoint")
        val ansReqResponse = helper.makeAnswerRequest
        And("We check the all the fields of getAnsReqResponse body ")
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With N challenges, With FX", ApiEndpoint11) {}
    } else {
      Scenario("With N challenges, With FX", ApiEndpoint1) {

        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD,AGENT_CASH_WITHDRAWAL")
        setPropsValues("AGENT_CASH_WITHDRAWAL_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(AGENT_CASH_WITHDRAWAL.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)

        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodyAgentCashWithdrawal = helper.transactionRequestBodyAgentCashWithdrawal.copy(value=helper.bodyValue)

        createAccountAttributeViaEndpoint(
          helper.bankId.value, 
          helper.accountId1.value, 
          "REQUIRED_CHALLENGE_ANSWERS", 
          "2", 
          "INTEGER",
          Some("LKJL98769F")
        )

        val grantedView = grantUserAccessToViewViaEndpoint(
          helper.bankId.value,
          helper.accountId1.value,
          resourceUser2.userId,
          user1,
          PostViewJsonV400(view_id = Constant.SYSTEM_OWNER_VIEW_ID, is_system = true)
        )

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestAgentCashWithdrawal
        val createTransactionRequestJsonResponse = createTransactionRequestResponse.body.extractAs[TransactionRequestWithChargeJSON400]
        createTransactionRequestJsonResponse.status should equal(TransactionRequestStatus.INITIATED.toString)

        val challengeOfUser1: Option[ChallengeJsonV400] = createTransactionRequestJsonResponse.challenges.find(_.user_id == resourceUser1.userId)
        val challengeOfUser2: Option[ChallengeJsonV400] = createTransactionRequestJsonResponse.challenges.find(_.user_id == resourceUser2.userId)

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest(challengeId = challengeOfUser1.map(_.id).getOrElse(""))
        And("we call the endpoint")
        val ansReqResponseUser1 = helper.makeAnswerRequest
        ansReqResponseUser1.body.extractAs[ErrorMessage].message contains extractErrorMessageCode(NextChallengePending) should be (true)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest(
          challengeId = challengeOfUser2.map(_.id).getOrElse(""),
          consumerAndToken = user2
        )
        And("we call the endpoint")
        val ansReqResponseUser2 = helper.makeAnswerRequest
        ansReqResponseUser2.body.extractAs[TransactionRequestWithChargeJSON400].status should equal(TransactionRequestStatus.COMPLETED.toString)
      }
    }

  }

  Feature("we can create transaction requests -- CARD") {

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("A CARD payee must be a counterparty of the card's account", ApiEndpoint10) {}
    } else {
      Scenario("A CARD payee must be a counterparty of the card's account", ApiEndpoint10) {
        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD")
        setPropsValues("CARD_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        val helper = defaultSetup(CARD.toString)

        Given("a beneficiary counterparty that belongs to another account, not the card's")
        val counterpartyOfAnotherAccount = createCounterparty(
          helper.bankId.value, helper.accountId2.value, helper.accountId1.value, true, UUID.randomUUID.toString)
        helper.transactionRequestBodyCard = helper.transactionRequestBodyCard.copy(
          to = CounterpartyIdJson(counterpartyOfAnotherAccount.counterpartyId))

        When("the card is charged with that payee")
        val response = helper.makeCreateTransReqRequestCard

        Then("it is refused as not found and no money moves")
        response.code should equal(400)
        (response.body \ "message").extractAs[String] should include(CounterpartyNotFoundByCounterpartyId)
        helper.checkBankAccountBalance(false)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("Charging a card needs access to the card's account", ApiEndpoint10) {}
    } else {
      Scenario("Charging a card needs access to the card's account", ApiEndpoint10) {
        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD")
        setPropsValues("CARD_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        val helper = defaultSetup(CARD.toString)

        When("a User with no view on the card's account presents the right card details")
        val requestByUser2 = (v4_0_0_Request / "transaction-request-types" / "CARD" / "transaction-requests").POST <@ (user2)
        val response = makePostRequest(requestByUser2, write(helper.transactionRequestBodyCard))

        Then("it is refused and no money moves")
        response.code should equal(403)
        (response.body \ "message").extractAs[String] should include(InsufficientAuthorisationToCreateTransactionRequest)
        helper.checkBankAccountBalance(false)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("A User with no access to the card's account learns nothing from a wrong card field", ApiEndpoint10) {}
    } else {
      Scenario("A User with no access to the card's account learns nothing from a wrong card field", ApiEndpoint10) {
        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD")
        setPropsValues("CARD_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        val helper = defaultSetup(CARD.toString)

        When("a User with no view on the card's account presents the right card number with a wrong cvv")
        val requestByUser2 = (v4_0_0_Request / "transaction-request-types" / "CARD" / "transaction-requests").POST <@ (user2)
        val wrongCvv = helper.transactionRequestBodyCard.copy(card = helper.transactionRequestBodyCard.card.copy(cvv = "000x"))
        val response = makePostRequest(requestByUser2, write(wrongCvv))

        Then("it is refused for the missing access, not for the cvv, and no money moves")
        response.code should equal(403)
        (response.body \ "message").extractAs[String] should include(InsufficientAuthorisationToCreateTransactionRequest)
        helper.checkBankAccountBalance(false)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("An unknown card number is refused like a card of another User", ApiEndpoint10) {}
    } else {
      Scenario("An unknown card number is refused like a card of another User", ApiEndpoint10) {
        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD")
        setPropsValues("CARD_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        val helper = defaultSetup(CARD.toString)

        When("a card number that no card has is presented")
        val unknownCard = helper.transactionRequestBodyCard.copy(card = helper.transactionRequestBodyCard.card.copy(card_number = UUID.randomUUID.toString))
        val response = makePostRequest(helper.createTransReqRequestCard, write(unknownCard))

        Then("it is refused with the same error as a card of another User, and no money moves")
        response.code should equal(403)
        (response.body \ "message").extractAs[String] should include(InsufficientAuthorisationToCreateTransactionRequest)
        helper.checkBankAccountBalance(false)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("A card's CVV is stored only as a keyed hash, and still lets the card pay", ApiEndpoint10) {}
    } else {
      Scenario("A card's CVV is stored only as a keyed hash, and still lets the card pay", ApiEndpoint10) {
        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD")
        setPropsValues("CARD_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        val helper = defaultSetup(CARD.toString)
        val cardJson = helper.transactionRequestBodyCard.card

        Then("the stored CVV is not the plain hash of the three digits")
        val card = code.cards.MappedPhysicalCard.findByCardNumber(cardJson.card_number)
          .openOrThrowException("the test card was not created")
        cardJson.cvv should fullyMatch regex "[0-9]{3}"
        card.cvv should not equal Some(code.api.util.HashUtil.Sha256Hash(cardJson.cvv))
        card.cvv should equal (Some(code.api.util.HashUtil.cardCvvHash(cardJson.card_number, cardJson.cvv)))

        When("the owner presents the right card details")
        val response = helper.makeCreateTransReqRequestCard

        Then("the payment goes through")
        response.code should equal(201)
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("A blocked card cannot pay", ApiEndpoint10) {}
    } else {
      Scenario("A blocked card cannot pay", ApiEndpoint10) {
        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD")
        setPropsValues("CARD_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        val helper = defaultSetup(CARD.toString)

        Given("the card is put on the hot list")
        val cardNumber = helper.transactionRequestBodyCard.card.card_number
        code.api.util.DoobieUtil.runUpdate {
          import doobie.implicits._
          sql"UPDATE mappedphysicalcard SET monhotlist = ${true} WHERE mbankcardnumber = $cardNumber".update.run
        }

        When("the owner of the card's account presents the right card details")
        val response = helper.makeCreateTransReqRequestCard

        Then("it is refused and no money moves")
        response.code should equal(400)
        (response.body \ "message").extractAs[String] should include(CardNotUsable)
        helper.checkBankAccountBalance(false)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, No FX ", ApiEndpoint10) {}
    } else {
      Scenario("No challenge, No FX ", ApiEndpoint10) {
        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD")
        setPropsValues("CARD_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")

        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(CARD.toString)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestCard

        Then("We checked all the fields of createTransact dionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, false)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, false)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("No challenge, With FX ", ApiEndpoint10) {}
    } else {
      Scenario("No challenge, With FX ", ApiEndpoint10) {

        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD")
        setPropsValues("CARD_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(CARD.toString)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "10"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodyCard = helper.transactionRequestBodyCard.copy(value=helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestCard

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, false)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, false)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, false)

        When("We checked all the data in database, we need check the account amout info")
        helper.checkBankAccountBalance(true)

      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, No FX ", ApiEndpoint10) {}
    } else {
      Scenario("With challenge, No FX ", ApiEndpoint10) {
        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD")
        setPropsValues("CARD_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(CARD.toString)
        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "AED"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)
        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodyCard = helper.transactionRequestBodyCard.copy(value=helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestCard
        And("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        Then("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest
        And("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        Then("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        And("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest()
        And("we call the endpoint")
        val ansReqResponse = helper.makeAnswerRequest
        And("We check the all the fields of getAnsReqResponse body ")
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With challenge, With FX", ApiEndpoint10) {}
    } else {
      Scenario("With challenge, With FX", ApiEndpoint10) {
        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD")
        setPropsValues("CARD_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(CARD.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)

        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodyCard = helper.transactionRequestBodyCard.copy(value=helper.bodyValue)

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestCard

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest()
        And("we call the endpoint")
        val ansReqResponse = helper.makeAnswerRequest
        And("We check the all the fields of getAnsReqResponse body ")
        helper.checkAllAnsTransReqBodyFields(ansReqResponse, true)

        Then("we need check the account amount info")
        helper.checkBankAccountBalance(true)
      }
    }

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("With N challenges, With FX", ApiEndpoint10) {}
    } else {
      Scenario("With N challenges, With FX", ApiEndpoint10) {
        setPropsValues("transactionRequests_supported_types" -> "SEPA,SANDBOX_TAN,FREE_FORM,COUNTERPARTY,ACCOUNT,ACCOUNT_OTP,SIMPLE,CARD")
        setPropsValues("CARD_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
        
        When("we prepare all the conditions for a normal success -- V400 Create Transaction Request")
        val helper = defaultSetup(CARD.toString)

        And("We set the special conditions for different currencies")
        val fromCurrency = "AED"
        val toCurrency = "INR"
        val amt = "30000.00"
        helper.setCurrencyAndAmt(fromCurrency, toCurrency, amt)

        And("We set the special input JSON values for 'V400 Create Transaction Request' endpoint")
        helper.bodyValue = AmountOfMoneyJsonV121(fromCurrency, amt.toString())
        helper.transactionRequestBodyCard = helper.transactionRequestBodyCard.copy(value=helper.bodyValue)

        createAccountAttributeViaEndpoint(
          helper.bankId.value,
          helper.accountId1.value,
          "REQUIRED_CHALLENGE_ANSWERS",
          "2",
          "INTEGER",
          Some("LKJL98769F")
        )

        val grantedView = grantUserAccessToViewViaEndpoint(
          helper.bankId.value,
          helper.accountId1.value,
          resourceUser2.userId,
          user1,
          PostViewJsonV400(view_id = Constant.SYSTEM_OWNER_VIEW_ID, is_system = true)
        )

        Then("we call the 'V400 Create Transaction Request' endpoint")
        val createTransactionRequestResponse = helper.makeCreateTransReqRequestCard
        val createTransactionRequestJsonResponse = createTransactionRequestResponse.body.extractAs[TransactionRequestWithChargeJSON400]
        createTransactionRequestJsonResponse.status should equal(TransactionRequestStatus.INITIATED.toString)

        val challengeOfUser1: Option[ChallengeJsonV400] = createTransactionRequestJsonResponse.challenges.find(_.user_id == resourceUser1.userId)
        val challengeOfUser2: Option[ChallengeJsonV400] = createTransactionRequestJsonResponse.challenges.find(_.user_id == resourceUser2.userId)

        Then("We checked all the fields of createTransactionRequestResponse body ")
        helper.checkAllCreateTransReqResBodyField(createTransactionRequestResponse, true)

        When("we need check the 'Get all Transaction Requests. - V400' to double check it in database")
        val getTransReqResponse = helper.makeGetTransReqRequest

        Then("We checked all the fields of getTransReqResponse body")
        helper.checkAllGetTransReqResBodyField(getTransReqResponse, true)

        When("we need to check the 'Get Transactions for Account (Full) -V400' to check the transaction info ")
        val getTransResponse = helper.makeGetTransRequest
        Then("We checked all the fields of getTransResponse body")
        helper.checkAllGetTransResBodyField(getTransResponse, true)

        When("We checked all the data in database, we need check the account amount info")
        helper.checkBankAccountBalance(false)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest(challengeId = challengeOfUser1.map(_.id).getOrElse(""))
        And("we call the endpoint")
        val ansReqResponseUser1 = helper.makeAnswerRequest
        ansReqResponseUser1.body.extractAs[ErrorMessage].message contains extractErrorMessageCode(NextChallengePending) should be (true)

        Then("We call 'Answer Transaction Request Challenge - V400' to finish the request")
        And("we prepare the parameters for it")
        helper.setAnswerTransactionRequest(
          challengeId = challengeOfUser2.map(_.id).getOrElse(""),
          consumerAndToken = user2
        )
        And("we call the endpoint")
        val ansReqResponseUser2 = helper.makeAnswerRequest
        ansReqResponseUser2.body.extractAs[TransactionRequestWithChargeJSON400].status should equal(TransactionRequestStatus.COMPLETED.toString)
      }
    }

  }

  Feature(s"test $ApiEndpoint3 version $VersionOfApi - Unauthorized access") {

    lazy val bankId = testBankId1.value
    lazy val accountId = testAccountId1.value
    lazy val view = Constant.SYSTEM_OWNER_VIEW_ID

    Scenario("We will call the endpoint WITHOUT user credentials", ApiEndpoint1, VersionOfApi) {

      val transactionRequestId = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1).transaction_request_id

      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId / view / "transaction-requests" / transactionRequestId).GET
      val response400 = makeGetRequest(request400)
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }

    Scenario("We will call the endpoint WITH user credentials", ApiEndpoint1, VersionOfApi) {

      val transactionRequestId = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1).transaction_request_id

      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId / view / "transaction-requests" / transactionRequestId).GET <@ (user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 200")
      response400.code should equal(200)
      response400.body.extractAs[TransactionRequestWithChargeJSON210].id should equal(transactionRequestId)
    }

    Scenario("We will call the endpoint with the owner view of another account", ApiEndpoint3, VersionOfApi) {

      val transactionRequestId = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1).transaction_request_id

      When("We ask for the transaction request through an account it does not involve")
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ testAccountId0.value / view / "transaction-requests" / transactionRequestId).GET <@ (user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 404")
      response400.code should equal(404)
      response400.body.extractAs[ErrorMessage].message should startWith(InvalidTransactionRequestId)
    }

    Scenario("We will call the endpoint with a view that may not show transaction requests", ApiEndpoint3, VersionOfApi) {

      val transactionRequestId = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1).transaction_request_id
      val customViewJson = SwaggerDefinitionsJSON.createViewJsonV300.copy(name = "_no_tr", metadata_view = "_no_tr", is_public = false,
        allowed_actions = List(CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT)).toCreateViewJson
      val customView = createViewViaEndpoint(bankId, accountId, customViewJson, user1)
      grantUserAccessToViewViaEndpoint(bankId, accountId, resourceUser1.userId, user1,
        PostViewJsonV400(view_id = customView.id, is_system = false))

      When("We ask for the transaction request through that view")
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId / customView.id / "transaction-requests" / transactionRequestId).GET <@ (user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 403")
      response400.code should equal(403)
      response400.body.extractAs[ErrorMessage].message should startWith(ViewDoesNotPermitAccess)
    }

  }

  Feature("a payment a connector keeps outside the mapped store, answered by two people at once") {

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("the last two of the answers it needs, sent together, book it once", ApiEndpoint1) {}
    } else {
      Scenario("the last two of the answers it needs, sent together, book it once", ApiEndpoint1) {
        val (helper, created, challengeOfUser1, challengeOfUser2, challengeOfUser3) = paymentNeedingTwoOfThreeAnswers()

        // Hand the payment to a connector that keeps it outside the mapped store: the mapped row goes, and
        // the connector answers for it from here on.
        val requestId = com.openbankproject.commons.model.TransactionRequestId(created.id)
        val payment = code.bankconnectors.Connector.connector.vend
          .getTransactionRequestImpl(requestId, None).map(_._1).openOrThrowException("the payment must be stored")
        locally {
          import doobie.implicits._
          code.api.util.DoobieUtil.runUpdate(
            sql"DELETE FROM mappedtransactionrequest WHERE mtransactionrequestid = ${created.id}".update.run)
        }
        val bookings = new java.util.concurrent.atomic.AtomicInteger(0)

        val responses = withPaymentHeldOutsideMappedStore(payment, bookings) {
          def answer(challengeId: String, consumerAndToken: Option[(Consumer, Token)]) = scala.concurrent.Future {
            answerChallenge(helper, created.id, challengeId, consumerAndToken)
          }(scala.concurrent.ExecutionContext.global)
          val first = scala.concurrent.Await.result(answer(challengeOfUser1, user1), scala.concurrent.duration.Duration(60, "seconds"))
          first.body.extractAs[ErrorMessage].message should include(extractErrorMessageCode(NextChallengePending))
          val both = List(answer(challengeOfUser2, user2), answer(challengeOfUser3, user3))
          both.map(scala.concurrent.Await.result(_, scala.concurrent.duration.Duration(60, "seconds")))
        }

        withClue(s"answers: ${responses.map(r => r.code -> r.body)}: ") {
          bookings.get() should equal(1)
          responses.count(_.code == 202) should equal(1)
        }
      }
    }
  }

  Feature("a payment in the mapped store whose money a system outside OBP moves") {

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("when booking it fails, it is marked PENDING and a later answer does not book it again", ApiEndpoint1) {}
    } else {
      Scenario("when booking it fails, it is marked PENDING and a later answer does not book it again", ApiEndpoint1) {
        val (helper, created, challengeOfUser1, challengeOfUser2, challengeOfUser3) = paymentNeedingTwoOfThreeAnswers()
        val bookings = new java.util.concurrent.atomic.AtomicInteger(0)

        val (completing, later) = withBookingOutsideObp(TransactionRequestId(created.id), bookings, succeeds = false) {
          answerChallenge(helper, created.id, challengeOfUser1, user1).body.extractAs[ErrorMessage].message should
            include(extractErrorMessageCode(NextChallengePending))
          (answerChallenge(helper, created.id, challengeOfUser2, user2), answerChallenge(helper, created.id, challengeOfUser3, user3))
        }

        withClue(s"answers: ${List(completing, later).map(r => r.code -> r.body)}: ") {
          completing.code should equal(400)
          later.code should equal(400)
          bookings.get() should equal(1)
          code.transactionrequests.TransactionRequests.transactionRequestProvider.vend
            .getTransactionRequest(TransactionRequestId(created.id)).map(_.status) should equal(
            net.liftweb.common.Full(TransactionRequestStatus.PENDING.toString))
        }
      }
    }
  }

  Feature("a payment in the mapped store that a system outside OBP books") {

    if (APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false) == false) {
      ignore("once booked, it is COMPLETED and a later answer does not book it again", ApiEndpoint1) {}
    } else {
      Scenario("once booked, it is COMPLETED and a later answer does not book it again", ApiEndpoint1) {
        val (helper, created, challengeOfUser1, challengeOfUser2, challengeOfUser3) = paymentNeedingTwoOfThreeAnswers()
        val bookings = new java.util.concurrent.atomic.AtomicInteger(0)

        val (completing, later) = withBookingOutsideObp(TransactionRequestId(created.id), bookings, succeeds = true) {
          answerChallenge(helper, created.id, challengeOfUser1, user1).body.extractAs[ErrorMessage].message should
            include(extractErrorMessageCode(NextChallengePending))
          (answerChallenge(helper, created.id, challengeOfUser2, user2), answerChallenge(helper, created.id, challengeOfUser3, user3))
        }

        withClue(s"answers: ${List(completing, later).map(r => r.code -> r.body)}: ") {
          completing.code should equal(202)
          later.code should equal(400)
          bookings.get() should equal(1)
          code.transactionrequests.TransactionRequests.transactionRequestProvider.vend
            .getTransactionRequest(TransactionRequestId(created.id)).map(_.status) should equal(
            net.liftweb.common.Full(TransactionRequestStatus.COMPLETED.toString))
        }
      }
    }
  }

  /**
   * A COUNTERPARTY payment above the challenge threshold on an account that three people may answer for,
   * two answers required: once one has answered, either of the other two answers completes it. Gives the
   * setup, the created payment and the challenges of users 1, 2 and 3.
   */
  private def paymentNeedingTwoOfThreeAnswers() = {
    val helper = defaultSetup(COUNTERPARTY.toString)
    val amt = "30000.00"
    helper.setCurrencyAndAmt("AED", "INR", amt)
    helper.bodyValue = AmountOfMoneyJsonV121("AED", amt)
    helper.transactionRequestBodyCounterparty = helper.transactionRequestBodyCounterparty.copy(value = helper.bodyValue)
    createAccountAttributeViaEndpoint(helper.bankId.value, helper.accountId1.value, "REQUIRED_CHALLENGE_ANSWERS", "2",
      "INTEGER", Some(UUID.randomUUID().toString))
    List(resourceUser2, resourceUser3).foreach { user =>
      grantUserAccessToViewViaEndpoint(helper.bankId.value, helper.accountId1.value, user.userId, user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_OWNER_VIEW_ID, is_system = true))
    }
    val created = helper.makeCreateTransReqRequestCounterparty.body.extractAs[TransactionRequestWithChargeJSON400]
    created.status should equal(TransactionRequestStatus.INITIATED.toString)
    def challengeOf(user: User) = created.challenges.find(_.user_id == user.userId).map(_.id)
      .getOrElse(fail(s"no challenge for ${user.name}"))
    (helper, created, challengeOf(resourceUser1), challengeOf(resourceUser2), challengeOf(resourceUser3))
  }

  private def answerChallenge(helper: DefaultSetup, paymentId: String, challengeId: String,
                              consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val request = (v4_0_0_Request / "banks" / helper.bankId.value / "accounts" / helper.accountId1.value /
      SYSTEM_OWNER_VIEW_ID / "transaction-request-types" / COUNTERPARTY.toString / "transaction-requests" /
      paymentId / "challenge").POST <@ (consumerAndToken)
    makePostRequest(request, write(ChallengeAnswerJson400(id = challengeId, answer = "123")))
  }

  /**
   * Runs `body` with a connector that books `paymentId` in a system outside OBP, leaving the mapped store
   * as it is, and passes everything else to the real connector. The booking succeeds, or fails as it can
   * after the money has moved. `bookings` counts how often the payment was booked.
   */
  private def withBookingOutsideObp[A](paymentId: TransactionRequestId, bookings: java.util.concurrent.atomic.AtomicInteger,
                                      succeeds: Boolean)(body: => A): A = {
    val original = code.bankconnectors.Connector.connector.vend
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef =
        (method.getName, Option(args).map(_.toList).getOrElse(Nil)) match {
          case ("createTransactionAfterChallengeV210", _ :: (request: TransactionRequest) :: cc :: Nil) if request.id == paymentId =>
            bookings.incrementAndGet()
            val result: net.liftweb.common.Box[TransactionRequest] =
              if (succeeds) net.liftweb.common.Full(request.copy(status = TransactionRequestStatus.COMPLETED.toString))
              else net.liftweb.common.Failure("the core banking system did not answer")
            scala.concurrent.Future.successful((result, cc))
          case _ =>
            try method.invoke(original, Option(args).getOrElse(Array.empty[AnyRef]): _*)
            catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
        }
    }
    val replacement = java.lang.reflect.Proxy
      .newProxyInstance(classOf[code.bankconnectors.Connector].getClassLoader, Array(classOf[code.bankconnectors.Connector]), handler)
      .asInstanceOf[code.bankconnectors.Connector]
    code.bankconnectors.Connector.connector.default.set(replacement)
    try body finally code.bankconnectors.Connector.connector.default.set(original)
  }

  /**
   * Runs `body` with a connector that keeps `payment` itself, as a stored procedure, REST or RabbitMQ
   * connector does, and passes everything else to the real connector. Booking the payment takes a
   * moment, so that answers sent together overlap; `bookings` counts how often it was booked.
   */
  private def withPaymentHeldOutsideMappedStore[A](payment: TransactionRequest,
                                                   bookings: java.util.concurrent.atomic.AtomicInteger)(body: => A): A = {
    import scala.concurrent.ExecutionContext.Implicits.global
    val original = code.bankconnectors.Connector.connector.vend
    val status = new java.util.concurrent.atomic.AtomicReference[String](payment.status)
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef =
        (method.getName, Option(args).map(_.toList).getOrElse(Nil)) match {
          case ("getTransactionRequestImpl", (id: com.openbankproject.commons.model.TransactionRequestId) :: cc :: Nil) if id == payment.id =>
            net.liftweb.common.Full((payment.copy(status = status.get), cc))
          case ("saveTransactionRequestStatusImpl", (id: com.openbankproject.commons.model.TransactionRequestId) :: (newStatus: String) :: cc :: Nil) if id == payment.id =>
            status.set(newStatus)
            scala.concurrent.Future.successful((net.liftweb.common.Full(true), cc))
          case ("createTransactionAfterChallengeV210", _ :: (request: TransactionRequest) :: cc :: Nil) if request.id == payment.id =>
            scala.concurrent.Future {
              bookings.incrementAndGet()
              Thread.sleep(1000)
              status.set(TransactionRequestStatus.COMPLETED.toString)
              (net.liftweb.common.Full(payment.copy(status = status.get)), cc)
            }
          case _ =>
            try method.invoke(original, Option(args).getOrElse(Array.empty[AnyRef]): _*)
            catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
        }
    }
    val replacement = java.lang.reflect.Proxy
      .newProxyInstance(classOf[code.bankconnectors.Connector].getClassLoader, Array(classOf[code.bankconnectors.Connector]), handler)
      .asInstanceOf[code.bankconnectors.Connector]
    code.bankconnectors.Connector.connector.default.set(replacement)
    try body finally code.bankconnectors.Connector.connector.default.set(original)
  }

}

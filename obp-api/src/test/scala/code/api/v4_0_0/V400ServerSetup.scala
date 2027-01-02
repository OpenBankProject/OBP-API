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
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import code.api.Constant._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.createViewJsonV300
import code.api.util.APIUtil.OAuth.{Consumer, Token, _}
import code.api.util.ApiRole.{CanCreateAccountAttributeAtOneBank, CanCreateCustomer, CanCreateProduct, _}
import code.api.util.{APIUtil, ApiRole}
import code.api.v1_2_1._
import code.api.v1_4_0.JSONFactory1_4_0.TransactionRequestAccountJsonV140
import code.api.v2_0_0.{BasicAccountsJSON, TransactionRequestBodyJsonV200, UserCustomerLinkJson}
import code.api.v2_1_0.{TransactionRequestWithChargeJSON210, TransactionRequestWithChargeJSONs210}
import code.api.v3_0_0.{CustomerAttributeResponseJsonV300, TransactionJsonV300, TransactionsJsonV300, UserJsonV300, ViewJsonV300}
import code.api.v3_1_0._
import code.consumer.Consumers
import code.entitlement.Entitlement
import code.api.util.ErrorMessages.{AuthenticatedUserIsRequired, UserHasMissingRoles}
import code.setup.{APIResponse, DefaultUsers, ServerSetupWithTestData}
import code.model.dataAccess.DoubleEntryBookTransaction
import code.transactionChallenge.MappedExpectedChallengeAnswer
import code.transactionrequests.MappedTransactionRequest
import com.openbankproject.commons.model.enums.TransactionRequestStatus
import com.openbankproject.commons.model.{AccountId, AccountRoutingJsonV121, AmountOfMoneyJsonV121, BankId, CreateViewJson, ErrorMessage, TransactionId, UpdateViewJSON, ViewId}
import com.openbankproject.commons.util.ApiShortVersions
import code.setup.OBPReq
import org.json4s.native.Serialization.write
import code.transactionattribute.DoobieTransactionAttributeProvider
import net.liftweb.util.Helpers.randomString

import java.util.concurrent.TimeUnit
import scala.util.Random
import scala.util.Random.nextInt

trait V400ServerSetup extends ServerSetupWithTestData with DefaultUsers {
  private val transactionRequestsPath = "transaction-requests"

  def v4_0_0_Request: OBPReq = baseRequest / "obp" / "v4.0.0"
  def v5_0_0_Request: OBPReq = baseRequest / "obp" / "v5.0.0"
  def v5_1_0_Request: OBPReq = baseRequest / "obp" / "v5.1.0"
  def dynamicEndpoint_Request: OBPReq = baseRequest / "obp" / ApiShortVersions.`dynamic-endpoint`.toString
  def dynamicEntity_Request: OBPReq = baseRequest / "obp" / ApiShortVersions.`dynamic-entity`.toString

  /**
   * Shared by DynamicResourceDocTest and DynamicResourceDocJavaTest: exercises
   * ResourceDoc.authCheckIO's role-gated path against a runtime-compiled dynamic-resource-doc --
   * calling without auth returns 401, authenticated without the role returns 403, and granting the
   * role makes the call succeed (200), handed to `assertSuccess` for endpoint-specific checks.
   */
  def assertRoleGated401Then403Then200(callUrl: OBPReq, body: String, dynamicRole: String)(assertSuccess: APIResponse => Unit): Unit = {
    Then("calling without authentication returns 401")
    val resp401 = makePostRequest(callUrl.POST, body)
    resp401.code should equal(401)
    resp401.body.extractAs[ErrorMessage].message should include(AuthenticatedUserIsRequired)

    Then("calling authenticated but without the role returns 403")
    val resp403 = makePostRequest(callUrl.POST <@ (user1), body)
    resp403.code should equal(403)
    resp403.body.extractAs[ErrorMessage].message should include(UserHasMissingRoles)

    Then("granting the role makes the call succeed (200)")
    Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, dynamicRole)
    val resp200 = makePostRequest(callUrl.POST <@ (user1), body)
    resp200.code should equal(200)
    assertSuccess(resp200)
  }

  def randomBankId : String = {
    def getBanksInfo : APIResponse  = {
      // getBanks of v5.0.0 and below is commented out, so the bank list comes from v5.1.0.
      val request = v5_1_0_Request / "banks"
      makeGetRequest(request)
    }
    val banksJson = getBanksInfo.body.extractAs[BanksJson400]
    val randomPosition = nextInt(banksJson.banks.size)
    val bank = banksJson.banks(randomPosition)
    bank.id
  }
  def getPrivateAccountsViaEndpoint(bankId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v4_0_0_Request / "banks" / bankId / "accounts" / "private" <@(consumerAndToken)
    makeGetRequest(request)
  }

  def randomPrivateAccountIdViaEndpoint(bankId : String) : String = {
    val accountsJson = getPrivateAccountsViaEndpoint(bankId, user1).body.extractAs[BasicAccountsJSON].accounts
    val randomPosition = nextInt(accountsJson.size)
    accountsJson(randomPosition).id
  }

  def randomPrivateAccountViaEndpoint(bankId : String): AccountJSON = {
    val accountsJson = getPrivateAccountsViaEndpoint(bankId, user1).body.extractAs[AccountsJSON].accounts
    val randomPosition = nextInt(accountsJson.size)
    accountsJson(randomPosition)
  }

  def randomOwnerViewPermalinkViaEndpoint(bankId: String, account: AccountJSON) : String = {
    // getViewsForBankAccount of v4.0.0 and below is commented out; v5.1.0 serves the path with the
    // v5.0.0 handler, whose views have another shape, so only id and is_public are read.
    val request = v5_1_0_Request / "banks" / bankId / "accounts" / account.id / "views" <@(consumer, token1)
    val reply = makeGetRequest(request)
    val possibleViewsPermalinks = (reply.body \ "views").children
      .filterNot(v => (v \ "is_public").extractOptAs[Boolean].contains(true))
      .flatMap(v => (v \ "id").extractOptAs[String])
      .filter(_ == SYSTEM_OWNER_VIEW_ID)
    val randomPosition = nextInt(possibleViewsPermalinks.size)
    possibleViewsPermalinks(randomPosition)
  }

  def getTransactionsViaEndpoint(bankId : String, accountId : String, viewId : String, consumerAndToken: Option[(Consumer, Token)], params: List[(String, String)] = Nil): APIResponse = {
    val request = v4_0_0_Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" <@(consumerAndToken)
    makeGetRequest(request, params)
  }

  def randomTransactionViaEndpoint(bankId : String, accountId : String, viewId: String) : TransactionJsonV300 = {
    val transactionsJson = getTransactionsViaEndpoint(bankId, accountId, viewId, user1).body.extractAs[TransactionsJsonV300].transactions
    val randomPosition = nextInt(transactionsJson.size)
    transactionsJson(randomPosition)
  }
  
  def randomTransactionRequestViaEndpoint(bankId : String, accountId : String, viewId: String, consumerAndToken: Option[(Consumer, Token)]) : code.api.v5_1_0.TransactionRequestJsonV510 = {
    // getTransactionRequests of v4.0.0 and below is commented out, so v5.1.0 lists them, in its own shape.
    val request310 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / viewId / transactionRequestsPath).GET <@(consumerAndToken)
    val response310 = makeGetRequest(request310)
    response310.code should equal(200)
    val transactionRequests = response310.body.extractAs[code.api.v5_1_0.TransactionRequestsJsonV510].transaction_requests
    val randomPosition = nextInt(transactionRequests.size)
    transactionRequests(randomPosition)
  }
  
  def getCurrentUserEndpoint(consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val requestCurrentUserNewStyle = baseRequest / "obp" / "v4.0.0" / "users" / "current"
    makeGetRequest(requestCurrentUserNewStyle.GET <@(consumerAndToken))
  }
  
  def setRateLimiting(consumerAndToken: Option[(Consumer, Token)], putJson: CallLimitPostJsonV400): APIResponse = {
    val Some((c, _)) = consumerAndToken
    val consumerId = Consumers.consumers.vend.getConsumerByConsumerKey(c.key).map(_.consumerId).getOrElse("")
    Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanUpdateRateLimits.toString)
    val request400 = (v4_0_0_Request / "management" / "consumers" / consumerId / "consumer" / "call-limits").PUT <@(consumerAndToken)
    makePutRequest(request400, write(putJson))
  }
  def setRateLimiting2(consumerAndToken: Option[(Consumer, Token)], putJson: CallLimitPostJsonV400): APIResponse = {
    val Some((c, _)) = consumerAndToken
    val consumerId = Consumers.consumers.vend.getConsumerByConsumerKey(c.key).map(_.consumerId).getOrElse("")
    Entitlement.entitlement.vend.addEntitlement("", resourceUser2.userId, ApiRole.CanUpdateRateLimits.toString)
    val request400 = (v4_0_0_Request / "management" / "consumers" / consumerId / "consumer" / "call-limits").PUT <@ user2
    makePutRequest(request400, write(putJson))
  }
  def setRateLimitingWithoutRole(consumerAndToken: Option[(Consumer, Token)], putJson: CallLimitPostJsonV400): APIResponse = {
    val Some((c, _)) = consumerAndToken
    val consumerId = Consumers.consumers.vend.getConsumerByConsumerKey(c.key).map(_.consumerId).getOrElse("")
    val request400 = (v4_0_0_Request / "management" / "consumers" / consumerId / "consumer" / "call-limits").PUT <@(consumerAndToken)
    makePutRequest(request400, write(putJson))
  }  
  def setRateLimitingAnonymousAccess(putJson: CallLimitPostJsonV400): APIResponse = {
    val request400 = (v4_0_0_Request / "management" / "consumers" / "some_consumer_id" / "consumer" / "call-limits").PUT
    makePutRequest(request400, write(putJson))
  }
  
  def updateViewViaEndpoint(bankId: String, accountId: String, viewId: String, updateViewJson: UpdateViewJSON, consumerAndToken: Option[(Consumer, Token)]): ViewJsonV300 = {
    def putView(bankId: String, accountId: String, viewId : String, view: UpdateViewJSON, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
      val request = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "views" / viewId).PUT <@(consumerAndToken)
      makePutRequest(request, write(view))
    }
    val reply = putView(bankId, accountId, viewId, updateViewJson, consumerAndToken)
    reply.body.extractAs[ViewJsonV300]
  }
  
  def createViewViaEndpoint(bankId: String, accountId: String, createViewJson: CreateViewJson, consumerAndToken: Option[(Consumer, Token)]): ViewJsonV300 = {
    def postView(bankId: String, accountId: String, view: CreateViewJson, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
      val request = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "views").POST <@(consumerAndToken)
      makePostRequest(request, write(view))
    }
    val reply = postView(bankId, accountId, createViewJson, consumerAndToken)
    reply.body.extractAs[ViewJsonV300]
  }

  def createProductViaEndpoint(bankId: String, code: String, json: PutProductJsonV400): ProductJsonV400 = {
    val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateProduct.toString)
    // v4.0.0 createProduct is commented out; v5.1.0 serves this path with the v5.0.0 handler.
    val request400 = (v5_1_0_Request / "banks" / bankId / "products" / code).PUT <@ (user1)
    val response400 = makePutRequest(request400, write(json))
    response400.code should equal(201)
    val product = response400.body.extractAs[ProductJsonV400]
    product.product_code shouldBe code
    product.parent_product_code shouldBe json.parent_product_code
    product.bank_id shouldBe bankId
    product.name shouldBe json.name
    product.more_info_url shouldBe json.more_info_url
    product.terms_and_conditions_url shouldBe json.terms_and_conditions_url
    Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    product
  }

  def createAccountAttributeViaEndpoint(bankId: String, accountId: String, name: String, value: String, `type`: String, productInstanceCode: Option[String]): AccountAttributeResponseJson = {
    val putProductJsonV400 = PutProductJsonV400(
      name = "product name",
      parent_product_code = "",
      more_info_url = "www.example.com/prod1/more-info.html",
      terms_and_conditions_url = "www.example.com/prod1/terms_and_conditions_url.html",
      description = "Description",
      meta = SwaggerDefinitionsJSON.metaJson,
    )
    val product: ProductJsonV400 =
      createProductViaEndpoint(
        bankId=bankId,
        code=APIUtil.generateUUID(),
        json=putProductJsonV400
      )
    val accountAttributeJson = AccountAttributeJson(
      name = name,
      `type` = `type`,
      value = value,
      productInstanceCode
    )
    val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateAccountAttributeAtOneBank.toString)
    val requestCreate310 = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId /
      "products" / product.product_code / "attribute").POST <@(user1)
    val responseCreate310 = makePostRequest(requestCreate310, write(accountAttributeJson))
    Then("We should get a 201")
    responseCreate310.code should equal(201)
    Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    responseCreate310.body.extractAs[AccountAttributeResponseJson]
  }
  
  private def createCustomer(bankId:String, userId: String) = {
    val postCustomerJson = SwaggerDefinitionsJSON.postCustomerJsonV310
    Entitlement.entitlement.vend.addEntitlement(bankId, userId, CanCreateCustomer.toString)
    When("We make a request v3.1.0")
    // v4.0.0 createCustomer is commented out; v5.1.0 serves this path with the v5.0.0 handler.
    val request310 = (v5_1_0_Request / "banks" / bankId / "customers").POST <@(user1)
    val response310 = makePostRequest(request310, write(postCustomerJson))
    Then("We should get a 201")
    response310.code should equal(201)
    response310.body.extractAs[CustomerJsonV310]
  }
  
  // This will call create customer ,then return the customerId
  def createAndGetCustomerIdViaEndpoint(bankId:String, userId: String = resourceUser1.userId) = {
    createCustomer(bankId, userId).customer_id
  }
  // This will call create customer ,then return the customerId
  def createCustomerViaEndpointAndGetNumber(bankId:String, userId: String) = {
    createCustomer(bankId, userId).customer_number
  } 
  
  //This will call create user customer link
  def createUserCustomerLink(bankId:String, userId:String, customerId:String ) = {
    val postJson = SwaggerDefinitionsJSON.createUserCustomerLinkJson
      .copy(user_id = userId, customer_id = customerId)
    Entitlement.entitlement.vend.addEntitlement(bankId, userId, CanCreateUserCustomerLink.toString())
    val createRequest = (v4_0_0_Request / "banks" / bankId / "user_customer_links" ).POST <@(user1)
    val response = makePostRequest(createRequest, write(postJson)).body.extractAs[UserCustomerLinkJson]
    response
  }
  
  def createAndGetCustomerAttributeIdViaEndpoint(bankId:String, customerId:String, consumerAndToken: Option[(Consumer, Token)], postCustomerAttributeJson: Option[CustomerAttributeJsonV400] = None) = {
    lazy val postCustomerAttributeJsonV400 = postCustomerAttributeJson.getOrElse(SwaggerDefinitionsJSON.customerAttributeJsonV400)
    val request400 = (v4_0_0_Request / "banks" / bankId / "customers" / customerId / "attribute").POST <@ (user1)
    Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canCreateCustomerAttributeAtOneBank.toString)
    val responseWithRole = makePostRequest(request400, write(postCustomerAttributeJsonV400))
    responseWithRole.body.extractAs[CustomerAttributeResponseJsonV300].customer_attribute_id
  }

  def createTransactionAttributeEndpoint(bankId:String, accountId:String, transactionId:String, consumerAndToken: Option[(Consumer, Token)]) = {
    lazy val postTransactionAttributeJsonV400 = SwaggerDefinitionsJSON.transactionAttributeJsonV400
    val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attribute").POST <@ (user1)
    Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canCreateTransactionAttributeAtOneBank.toString)
    val responseWithRole = makePostRequest(request400, write(postTransactionAttributeJsonV400))
    responseWithRole.code should equal(201)
    responseWithRole.body.extractAs[TransactionAttributeResponseJson].transaction_attribute_id
  }

  def createTransactionRequestAttributeEndpoint(bankId:String, accountId:String, transactionRequestId:String, consumerAndToken: Option[(Consumer, Token)]) = {
    lazy val postTransactionRequestAttributeJsonV400 = SwaggerDefinitionsJSON.transactionRequestAttributeJsonV400
    val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /transactionRequestsPath / transactionRequestId / "attribute").POST <@ (user1)
    Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canCreateTransactionRequestAttributeAtOneBank.toString())
    val responseWithRole = makePostRequest(request400, write(postTransactionRequestAttributeJsonV400))
    responseWithRole.code should equal(201)
    responseWithRole.body.extractAs[TransactionRequestAttributeResponseJson].transaction_request_attribute_id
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
  
  def createWebhookViaEndpoint(bankId: String,
                               accountId: String,
                               userId: String,
                               consumerAndToken: Option[(Consumer, Token)]): AccountWebhookJson = {
    val postJson = SwaggerDefinitionsJSON.accountWebhookPostJson
    val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, userId, CanCreateWebhook.toString)
    When("We make a request v3.1.0 with a Role " + canCreateWebhook)
    val request310 = (v4_0_0_Request / "banks" / bankId / "account-web-hooks").POST <@(consumerAndToken)
    val response310 = makePostRequest(request310, write(postJson.copy(account_id = accountId)))
    Then("We should get a 201")
    response310.code should equal(201)
    Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    response310.body.extractAs[AccountWebhookJson]
  }

  def postCommentForOneTransactionViaEndpoint(bankId : String, accountId : String, viewId : String, transactionId : String, comment: PostTransactionCommentJSON, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "comments").POST <@(consumerAndToken)
    makePostRequest(request, write(comment))
  }
  def createAccountViaEndpoint(bankId : String, json: CreateAccountRequestJsonV310, consumerAndToken: Option[(Consumer, Token)]) = {
    val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.canCreateAccount.toString)
    And("We make a request v4.0.0")
    val request400 = (v4_0_0_Request / "banks" / bankId / "accounts" ).POST <@(consumerAndToken)
    val response400 = makePostRequest(request400, write(json))

    
    Then("We should get a 201")
    response400.code should equal(201)
    val account = response400.body.extractAs[CreateAccountResponseJsonV310]
    account.account_id should not be empty
    Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    account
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
    val createTransReqRequest = (v4_0_0_Request / "banks" / fromBankId / "accounts" / fromAccountId /
      fromViewId / "transaction-request-types" / "SANDBOX_TAN" / transactionRequestsPath).POST <@ (consumerAndToken)

    makePostRequest(createTransReqRequest, write(transactionRequestBody)).body.extractAs[TransactionRequestWithChargeJSON400]
  }
  def getTransactionAttributesViaEndpoint(bankId: String,
                                          accountId: String,
                                          transactionId: String,
                                          userId: String,
                                          consumerAndToken: Option[(Consumer, Token)]): TransactionAttributesResponseJson = {
    // We grant the role to the user
    Entitlement.entitlement.vend.addEntitlement(bankId, userId, CanGetTransactionAttributesAtOneBank.toString)
    val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attributes" ).GET <@ (consumerAndToken)
    val response400 = makeGetRequest(request400)
    // We should get a 200
    response400.code should equal(200)
    response400.body.extractAs[TransactionAttributesResponseJson]
  }

  def checkAllTransactionRelatedData(bankId: String,
                                     accountId: String,
                                     transactionId: String): Boolean = {
    val attributes = DoobieTransactionAttributeProvider.countAttributesSync(bankId, transactionId) == 0
    // Comments are Doobie-backed now; ask the provider the same question. getComments is scoped
    // by view, so this checks the views the cascade test posts on.
    val comments = List("owner", "auditor", "accountant").forall(v =>
      code.metadata.comments.Comments.comments.vend
        .getComments(BankId(bankId), AccountId(accountId), TransactionId(transactionId))(ViewId(v)).isEmpty)
    // Narrative is Doobie-backed now, so this asks the provider instead of the entity. Same
    // question: is there no narrative left for this transaction after the cascade.
    val narrative = code.metadata.narrative.Narrative.narrative.vend
      .getNarrative(BankId(bankId), AccountId(accountId), TransactionId(transactionId))().isEmpty
    // Images are Doobie-backed now; ask the provider per view, as with comments and where tags.
    val images = List("owner", "auditor", "accountant").forall(v =>
      code.metadata.transactionimages.TransactionImages.transactionImages.vend
        .getImagesForTransaction(BankId(bankId), AccountId(accountId), TransactionId(transactionId))(ViewId(v)).isEmpty)
    // Where tags are Doobie-backed now; ask the provider per view, as with comments above.
    val whereTag = List("owner", "auditor", "accountant").forall(v =>
      code.metadata.wheretags.WhereTags.whereTags.vend
        .getWhereTagForTransaction(BankId(bankId), AccountId(accountId), TransactionId(transactionId))(ViewId(v)).isEmpty)
    List(attributes, comments, narrative, images, whereTag).forall(_ == true)
  }
  
  def createTransactionRequestForDeleteCascade(bankId: String) = {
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
      amount = "10",
      toBankId = bank.bankId.value,
      toAccountId = toAccount.account_id,
      user1
    )
    val transactionId = transactionRequest.transaction_ids.headOption.getOrElse("")
    val transactionAttributeId = createTransactionAttributeEndpoint(bank.bankId.value, fromAccount.account_id, transactionId, user1)
    val comment = postCommentForOneTransactionViaEndpoint(
      bank.bankId.value,
      fromAccount.account_id,
      customView.id,
      transactionId,
      PostTransactionCommentJSON(randomString(5)),
      user1
    )
    (bank.bankId.value, fromAccount.account_id, transactionId)
  }

  /**
   * Creates two accounts at the bank and two SANDBOX_TAN transaction requests from the first to the second:
   * one below the challenge threshold, which is paid at once and booked in the double-entry book,
   * and one above it, which stays INITIATED with an expected challenge answer and no transaction.
   * Returns (fromAccountId, toAccountId, transactionRequestIds).
   */
  def createPaymentsForDeleteCascade(bankId: String): (String, String, List[String]) = {
    // The challenge of the second payment is sent by a method the user can be reached by; with the default SMS
    // and no linked customer there is no one to send it to.
    setPropsValues("SANDBOX_TAN_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
    def addAccountJson = SwaggerDefinitionsJSON.createAccountRequestJsonV310
      .copy(user_id = resourceUser1.userId, balance = AmountOfMoneyJsonV121("EUR","0"),
        account_routings = List(AccountRoutingJsonV121(Random.nextString(10), Random.nextString(10))))
    val fromAccount = createAccountViaEndpoint(bankId, addAccountJson, user1)
    val toAccount = createAccountViaEndpoint(bankId, addAccountJson, user1)
    val customViewJson = createViewJsonV300.copy(name = "_cascade_delete", metadata_view = "_cascade_delete", is_public = false).toCreateViewJson
    val customView = createViewViaEndpoint(bankId, fromAccount.account_id, customViewJson, user1)
    grantUserAccessToViewViaEndpoint(
      bankId,
      fromAccount.account_id,
      resourceUser1.userId,
      user1,
      PostViewJsonV400(view_id = customView.id, is_system = false)
    )
    def pay(amount: String) = createTransactionRequestViaEndpoint(
      fromBankId = bankId,
      fromAccountId = fromAccount.account_id,
      fromCurrency = fromAccount.balance.currency,
      fromViewId = customView.id,
      amount = amount,
      toBankId = bankId,
      toAccountId = toAccount.account_id,
      user1
    )
    val completed = pay("10")
    completed.status should equal(TransactionRequestStatus.COMPLETED.toString)
    val initiated = pay("5000")
    initiated.status should equal(TransactionRequestStatus.INITIATED.toString)
    (fromAccount.account_id, toAccount.account_id, List(completed.id, initiated.id))
  }

  /** The double-entry book rows with a debit leg, then those with a credit leg, on the account. The store looks
    * bookings up by transaction only, so the rows are read off the table here. */
  def doubleEntryBookTransactionsOfAccount(bankId: String, accountId: String): List[DoubleEntryBookTransaction] = {
    import doobie._
    import doobie.implicits._
    def legs(bankColumn: String, accountColumn: String): List[DoubleEntryBookTransaction] =
      code.api.util.DoobieUtil.runQuery(
        (fr"""SELECT transactionrequestbankid, transactionrequestaccountid, transactionrequestid,
                     debittransactionbankid, debittransactionaccountid, debittransactionid,
                     credittransactionbankid, credittransactionaccountid, credittransactionid
              FROM doubleentrybooktransaction WHERE""" ++ Fragment.const(bankColumn) ++ fr"= $bankId AND" ++
          Fragment.const(accountColumn) ++ fr"= $accountId ORDER BY id ASC")
          .query[(Option[String], Option[String], Option[String], Option[String], Option[String],
            Option[String], Option[String], Option[String], Option[String])].to[List]
      ).map { case (a, b, c, d, e, f, g, h, i) =>
        DoubleEntryBookTransaction(a.orNull, b.orNull, c.orNull, d.orNull, e.orNull, f.orNull, g.orNull, h.orNull, i.orNull)
      }
    legs("debittransactionbankid", "debittransactionaccountid") ++
      legs("credittransactionbankid", "credittransactionaccountid")
  }

  def transactionRequestsAndChallenges(transactionRequestIds: List[String]): (List[MappedTransactionRequest], List[MappedExpectedChallengeAnswer]) = {
    (
      transactionRequestIds.distinct.flatMap(id => MappedTransactionRequest.findByTransactionRequestId(id).toList),
      transactionRequestIds.distinct.flatMap(MappedExpectedChallengeAnswer.findAllByTransactionRequestId)
    )
  }

  def saveHistoricalTransactionViaEndpoint(fromBankId: BankId,
                                          fromAccountId: AccountId,
                                          toBankId: BankId,
                                          toAccountId: AccountId,
                                          amount: BigDecimal,
                                          description: String,
                                          consumerAndToken: Option[(Consumer, Token)]): PostHistoricalTransactionResponseJson = {
    val dateTimeNow = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'"))
    val historicalTransactionJson = PostHistoricalTransactionJson(
      from = HistoricalTransactionAccountJsonV310(
        bank_id = Some(fromBankId.value),
        account_id = Some(fromAccountId.value),
        counterparty_id = None
      ),
      to = HistoricalTransactionAccountJsonV310(
        bank_id = Some(toBankId.value),
        account_id = Some(toAccountId.value),
        counterparty_id = None
      ),
      value = AmountOfMoneyJsonV121(
        currency = "EUR",
        amount = amount.toString()
      ),
      description = description,
      posted = dateTimeNow,
      completed = dateTimeNow,
      `type` = "SEPA",
      charge_policy = "SHARED"
    )
    val saveHistoricalTransactionRequest = (v4_0_0_Request / "management" / "historical" / "transactions").POST <@ (consumerAndToken)

    makePostRequest(saveHistoricalTransactionRequest, write(historicalTransactionJson)).body.extractAs[PostHistoricalTransactionResponseJson]
  }
  
}
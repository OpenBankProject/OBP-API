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
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.accountAttributeJson
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{CanCreateAccountAttributeAtOneBank, CanCreateUserCustomerLink, CanGetAccountsMinimalForCustomerAtAnyBank, canGetCustomersMinimalAtAllBanks}
import code.api.util.ErrorMessages.{AccountRoutingGivenByBank, BankAccountNotFoundByAccountRouting, UserHasMissingRoles, AuthenticatedUserIsRequired, InvalidAccountRoutingAddressRegex}
import code.api.util.{APIUtil, ApiRole}
import code.api.v2_0_0.BasicAccountJSON
import code.api.v3_1_0.{CreateAccountResponseJsonV310, CustomerJsonV310, PostCustomerNumberJsonV310, PostPutProductJsonV310, ProductJsonV310}
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.enums.AccountRoutingScheme
import com.openbankproject.commons.model.{AccountId, AccountRoutingJsonV121, AmountOfMoneyJsonV121, BankId, ErrorMessage, ViewId}
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.common.Box
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import java.util.concurrent.TimeUnit
import scala.collection.immutable.List
import scala.util.Random

class AccountTest extends V400ServerSetup {
  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.getCoreAccountById))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.getPrivateAccountByIdFull))
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.addAccount))
  object ApiEndpoint4 extends Tag(nameOf(Implementations4_0_0.getPrivateAccountsAtOneBank))
  object ApiEndpoint5 extends Tag(nameOf(Implementations4_0_0.getAccountByAccountRouting))
  object ApiEndpoint6 extends Tag(nameOf(Implementations4_0_0.getAccountsByAccountRoutingRegex))
  object ApiEndpoint7 extends Tag(nameOf(Implementations4_0_0.getAccountsMinimalByCustomerId))

  lazy val testBankId = testBankId1
  lazy val addAccountJson = SwaggerDefinitionsJSON.createAccountRequestJsonV310.copy(user_id = resourceUser1.userId, balance = AmountOfMoneyJsonV121("EUR","0"))
  lazy val addAccountJsonOtherUser = SwaggerDefinitionsJSON.createAccountRequestJsonV310
    .copy(user_id = resourceUser2.userId, balance = AmountOfMoneyJsonV121("EUR","0"),
      account_routings = List(AccountRoutingJsonV121(Random.nextString(10), Random.nextString(10))))
  lazy val getAccountByRoutingJson = SwaggerDefinitionsJSON.bankAccountRoutingJson
  
  
  Feature(s"test $ApiEndpoint1") {
    Scenario("prepare all the need parameters", VersionOfApi, ApiEndpoint1) {
      Given("We prepare the accounts in V300ServerSetup, just check the response")

      When("We send the request")
      val request = (v4_0_0_Request /"my" / "banks" / testBankId1.value/ "accounts" / testAccountId1.value / "account").GET <@ (user1)
      val response = makeGetRequest(request)

      Then("We should get a 200 and check the response body")
      response.code should equal(200)
      val moderatedCoreAccountJsonV400 = response.body.extractAs[ModeratedCoreAccountJsonV400]
      moderatedCoreAccountJsonV400.views_basic.length >= 1 should be (true)

    }
  }
  Feature(s"test $ApiEndpoint2") {
    Scenario("prepare all the need parameters", VersionOfApi, ApiEndpoint2) {
      Given("We prepare the accounts in V300ServerSetup, just check the response")

      lazy val bankId = randomBankId
      lazy val bankAccount = randomPrivateAccountViaEndpoint(bankId)
      lazy val view = randomOwnerViewPermalinkViaEndpoint(bankId, bankAccount)

      When("We send the request")
      val request = (v4_0_0_Request / "banks" / bankId / "accounts" / bankAccount.id / view / "account").GET <@ (user1)
      val response = makeGetRequest(request)

      Then("We should get a 200 and check the response body")
      response.code should equal(200)
      val moderatedAccountJSON400 = response.body.extractAs[ModeratedAccountJSON400]
      moderatedAccountJSON400.account_attributes.length == 0 should be (true)
      moderatedAccountJSON400.views_available.length >= 1 should be (true)
    }

    Scenario("A view without can_see_tags gets no account tags, even when it shares the owner's metadata", VersionOfApi, ApiEndpoint2) {
      val bankId = randomBankId
      val bankAccount = randomPrivateAccountViaEndpoint(bankId)
      val tagText = "tag-only-for-the-owner"
      code.metadata.tags.Tags.tags.vend.addTagOnAccount(BankId(bankId), AccountId(bankAccount.id))(
        resourceUser1.userPrimaryKey, ViewId(Constant.SYSTEM_OWNER_VIEW_ID), tagText, new java.util.Date())

      Given("A custom view that reads the owner's metadata but may not see tags")
      val noTagsView = createViewViaEndpoint(bankId, bankAccount.id,
        SwaggerDefinitionsJSON.createViewJsonV300.copy(
          name = "_no_tags", metadata_view = Constant.SYSTEM_OWNER_VIEW_ID, is_public = false,
          allowed_actions = SwaggerDefinitionsJSON.createViewJsonV300.allowed_actions.filterNot(_ == Constant.CAN_SEE_TAGS)
        ).toCreateViewJson, user1)
      grantUserAccessToViewViaEndpoint(bankId, bankAccount.id, resourceUser2.userId, user1,
        PostViewJsonV400(view_id = noTagsView.id, is_system = false))

      When("The owner asks through the owner view")
      val ownerResponse = makeGetRequest(
        (v4_0_0_Request / "banks" / bankId / "accounts" / bankAccount.id / Constant.SYSTEM_OWNER_VIEW_ID / "account").GET <@ (user1))
      Then("The tag is there")
      ownerResponse.code should equal(200)
      ownerResponse.body.extractAs[ModeratedAccountJSON400].tags.map(_.value) should contain(tagText)

      When("Another user asks through the custom view")
      val response = makeGetRequest(
        (v4_0_0_Request / "banks" / bankId / "accounts" / bankAccount.id / noTagsView.id / "account").GET <@ (user2))
      Then("We get a 200 with no tags")
      response.code should equal(200)
      response.body.extractAs[ModeratedAccountJSON400].tags shouldBe empty
    }
  }

  Feature(s"test $ApiEndpoint3 - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint3, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / testBankId.value / "accounts"  ).POST
      val response400 = makePostRequest(request400, write(addAccountJson))
      Then("We should get a 401")
      response400.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response400.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint3 - Authorized access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint3, VersionOfApi) {
      When("We make a request v4.0.0")
      val addedEntitlement: Box[Entitlement] = Entitlement.entitlement.vend.addEntitlement(testBankId.value, resourceUser1.userId, ApiRole.CanCreateAccount.toString)
      val response400 = try {
        val request400 = (v4_0_0_Request / "banks" / testBankId.value / "accounts" ).POST <@(user1)
        makePostRequest(request400, write(addAccountJson))
      } finally {
        Entitlement.entitlement.vend.deleteEntitlement(addedEntitlement)
      }

      Then("We should get a 201")
      response400.code should equal(201)
   
      val account = response400.body.extractAs[CreateAccountResponseJsonV310]
      account.account_id should not be empty
      account.product_code should be (addAccountJson.product_code)
      account.`label` should be (addAccountJson.`label`)
      account.balance.amount.toDouble should be (addAccountJson.balance.amount.toDouble)
      account.balance.currency should be (addAccountJson.balance.currency)
      account.branch_id should be (addAccountJson.branch_id)
      account.user_id should be (addAccountJson.user_id)
      account.label should be (addAccountJson.label)
      account.account_routings should be (addAccountJson.account_routings)

      Then(s"We call $ApiEndpoint1 to get the account back")
      val request = (v4_0_0_Request /"my" / "banks" / testBankId.value/ "accounts" / account.account_id / "account").GET <@ (user1)
      val response = makeGetRequest(request)

      Then("We should get a 200 and check the response body")
      response.code should equal(200)
      val moderatedCoreAccountJsonV400 = response.body.extractAs[ModeratedCoreAccountJsonV400]
      moderatedCoreAccountJsonV400.views_basic.length >= 1 should be (true)




      Then("We make a request v4.0.0 but with other user")
      val requestWithNewAccountId = (v4_0_0_Request / "banks" / testBankId.value / "accounts" ).POST <@(user1)
      val responseWithNoRole = makePostRequest(requestWithNewAccountId, write(addAccountJsonOtherUser))
      Then("We should get a 403 and some error message")
      responseWithNoRole.code should equal(403)
      responseWithNoRole.body.toString contains(s"$UserHasMissingRoles") should be (true)


      Then("We grant the roles and test it again")
      Entitlement.entitlement.vend.addEntitlement(testBankId.value, resourceUser1.userId, ApiRole.canCreateAccount.toString)
      val responseWithOtherUser = makePostRequest(requestWithNewAccountId, write(addAccountJsonOtherUser))

      val account2 = responseWithOtherUser.body.extractAs[CreateAccountResponseJsonV310]
      account2.account_id should not be empty
      account2.product_code should be (addAccountJsonOtherUser.product_code)
      account2.`label` should be (addAccountJsonOtherUser.`label`)
      account2.balance.amount.toDouble should be (addAccountJsonOtherUser.balance.amount.toDouble)
      account2.balance.currency should be (addAccountJsonOtherUser.balance.currency)
      account2.branch_id should be (addAccountJsonOtherUser.branch_id)
      account2.user_id should be (addAccountJsonOtherUser.user_id)
      account2.label should be (addAccountJsonOtherUser.label)
      account2.account_routings should be (addAccountJsonOtherUser.account_routings)
    }

    Scenario("Create new account with an already existing routing scheme/address should not create the account", ApiEndpoint3, VersionOfApi) {
      When("We make a request v4.0.0 to create the first account")
      Entitlement.entitlement.vend.addEntitlement(testBankId.value, resourceUser1.userId, ApiRole.CanCreateAccount.toString)
      val request400_1 = (v4_0_0_Request / "banks" / testBankId.value / "accounts").POST <@(user1)
      val response400_1 = makePostRequest(request400_1, write(addAccountJson))
      Then("We should get a 201")
      response400_1.code should equal(201)

      val account = response400_1.body.extractAs[CreateAccountResponseJsonV310]
      account.account_id should not be empty
      account.product_code should be (addAccountJson.product_code)
      account.`label` should be (addAccountJson.`label`)
      account.balance.amount.toDouble should be (addAccountJson.balance.amount.toDouble)
      account.balance.currency should be (addAccountJson.balance.currency)
      account.branch_id should be (addAccountJson.branch_id)
      account.user_id should be (addAccountJson.user_id)
      account.label should be (addAccountJson.label)
      account.account_routings should be (addAccountJson.account_routings)

      When("We make a request v4.0.0 to create the second account with an already existing scheme/address")
      val request400_2 = (v4_0_0_Request / "banks" / testBankId.value / "accounts").POST <@(user1)
      val response400_2 = makePostRequest(request400_2, write(addAccountJson))
      Then("We should get a 400 in the createAccount response")
      response400_2.code should equal(400)
      response400_2.body.toString should include("OBP-30115: Account Routing already exist.")
    }

    Scenario("Create new account with a duplication in routing scheme should not create the account", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId.value, resourceUser1.userId, ApiRole.CanCreateAccount.toString)
      When("We make a request v4.0.0 to create the account")
      val request400 = (v4_0_0_Request / "banks" / testBankId.value / "accounts").POST <@(user1)
      val postCreateAccountJsonWithRoutingSchemeDuplication = addAccountJson.copy(account_routings =
        List(AccountRoutingJsonV121(AccountRoutingScheme.IBAN.toString, Random.nextString(10)),
          AccountRoutingJsonV121(AccountRoutingScheme.IBAN.toString, Random.nextString(10))))
      val response400 = makePostRequest(request400, write(postCreateAccountJsonWithRoutingSchemeDuplication))
      Then("We should get a 400 in the createAccount response")
      response400.code should equal(400)
      response400.body.toString should include ("OBP-30114: Invalid Account Routings. Duplication detected in account routings, please specify only one value per routing scheme")
    }

    Scenario("Not on a sandbox, a user without CanCreateAccount cannot give their own account an IBAN", ApiEndpoint3, VersionOfApi) {
      setPropsValues("allow_sandbox_account_creation" -> "false")
      val request400 = (v4_0_0_Request / "banks" / testBankId.value / "accounts").POST <@(user3)
      val selfServiceJson = addAccountJson.copy(user_id = resourceUser3.userId)
      val iban = AccountRoutingJsonV121(AccountRoutingScheme.IBAN.toString, "GB29NWBK601613" + Random.alphanumeric.take(8).mkString)
      When("We give an IBAN")
      val response400 = makePostRequest(request400, write(selfServiceJson.copy(account_routings = List(iban))))
      Then("We should get a 403")
      response400.code should equal(403)
      response400.body.extractAs[ErrorMessage].message should equal(AccountRoutingGivenByBank)

      When("We give no routing")
      val responseNoRouting = makePostRequest(request400, write(selfServiceJson.copy(account_routings = Nil)))
      Then("We should get a 201")
      responseNoRouting.code should equal(201)

      When("We give the IBAN with CanCreateAccount at the bank")
      val canCreate = Entitlement.entitlement.vend.addEntitlement(testBankId.value, resourceUser3.userId, ApiRole.canCreateAccount.toString)
      val responseWithRole = try makePostRequest(request400, write(selfServiceJson.copy(account_routings = List(iban))))
        finally Entitlement.entitlement.vend.deleteEntitlement(canCreate)
      Then("We should get a 201")
      responseWithRole.code should equal(201)
    }
  }

  Feature(s"test $ApiEndpoint4 - Authorized access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint3, VersionOfApi) {

      val testBankId = randomBankId
      val putProductJsonV400: PutProductJsonV400 = SwaggerDefinitionsJSON.putProductJsonV400.copy(parent_product_code ="")
      val postAccountAttributeJson = accountAttributeJson
      
      When("We will first prepare the product")
      val product: ProductJsonV400 =
        createProductViaEndpoint(
          bankId=testBankId,
          code=APIUtil.generateUUID(),
          json=putProductJsonV400
        )
      
      Then("We will prepare the account attribute")
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateAccountAttributeAtOneBank.toString)
      When(s"We make a request $VersionOfApi")
      val requestCreate310 = (v4_0_0_Request / "banks" / testBankId / "accounts" / testAccountId0.value / "products" / product.product_code / "attribute").POST <@(user1)
      val responseCreate310 = makePostRequest(requestCreate310, write(postAccountAttributeJson))
      Then("We should get a 201")
      responseCreate310.code should equal(201)
      
      
      Then(s"We call $ApiEndpoint1 to get the account back")
      val request = (v4_0_0_Request /"banks" / testBankId/ "accounts").GET <@ (user1) 
      val response = makeGetRequest(request)

      Then("We should get a 200 and check the response body")
      response.code should equal(200)
      response.body.extract[List[BasicAccountJSON]].length should be (2)

      Then(s"We call $ApiEndpoint1 to get the account back with correct parameters")
      val request1 = (v4_0_0_Request /"banks" / testBankId/ "accounts").GET <@ (user1) <<? (List(("OVERDRAFT_START_DATE","2012-04-23")))
      val response1 = makeGetRequest(request1)

      Then("We should get a 200 and check the response body")
      response1.code should equal(200)
      response1.body.extract[List[BasicAccountJSON]].length should be (1)

      Then(s"We call $ApiEndpoint1 to get the account back with wrong parameters")
      val request2 = (v4_0_0_Request /"banks" / testBankId/ "accounts").GET <@ (user1) <<? (List(("OVERDRAFT_START_DATE1","2012-04-23")))
      val response2 = makeGetRequest(request2)

      Then("We should get a 200 and check the response body")
      response2.code should equal(200)
      response2.body.extract[List[BasicAccountJSON]].length should be (0)

    }
  }

  Feature(s"test $ApiEndpoint5 - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint5, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "management" / "accounts" / "account-routing-query").POST
      val response400 = makePostRequest(request400, write(getAccountByRoutingJson))
      Then("We should get a 401")
      response400.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response400.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
  }

  Feature(s"test $ApiEndpoint5 - Authorized access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint5, VersionOfApi) {
      Given("We create an account with account routings")

      val accountRoutingSchemeTest = "AccountNumber"
      val accountRoutingAddressTest = "1567564589535564"

      val createdAccountJson = SwaggerDefinitionsJSON.createAccountRequestJsonV310
        .copy(user_id = resourceUser1.userId, balance = AmountOfMoneyJsonV121("EUR", "0"),
          account_routings = List(
            AccountRoutingJsonV121(accountRoutingSchemeTest, accountRoutingAddressTest)
          ))

      createAccountViaEndpoint(testBankId.value, createdAccountJson, user1)


      When("We make a request to get the account with an existing account routing without specifying bankId")
      val getAccountByRoutingWithNoBankJson = getAccountByRoutingJson.copy(bank_id = None, AccountRoutingJsonV121(accountRoutingSchemeTest, accountRoutingAddressTest))

      val requestNoBank = (v4_0_0_Request / "management" / "accounts" / "account-routing-query").POST <@ (user1)
      val responseNoBank = makePostRequest(requestNoBank, write(getAccountByRoutingWithNoBankJson))

      Then("We should get a 200 and check the response body")
      responseNoBank.code should equal(200)
      val account1 = responseNoBank.body.extractAs[ModeratedAccountJSON400]
      account1.account_routings.find(_.scheme == getAccountByRoutingWithNoBankJson.account_routing.scheme)
        .map(_.address) shouldBe Some(getAccountByRoutingWithNoBankJson.account_routing.address)


      When("We make a request to get the account with an existing account routing with specifying correct bankId")
      val getAccountByRoutingWithBankJson = getAccountByRoutingJson.copy(Some(testBankId.value), AccountRoutingJsonV121(accountRoutingSchemeTest, accountRoutingAddressTest))

      val requestWithBank = (v4_0_0_Request / "management" / "accounts" / "account-routing-query").POST <@ (user1)
      val responseWithBank = makePostRequest(requestWithBank, write(getAccountByRoutingWithBankJson))

      Then("We should get a 200 and check the response body")
      responseWithBank.code should equal(200)
      val account2 = responseWithBank.body.extractAs[ModeratedAccountJSON400]
      account2.account_routings.find(_.scheme == getAccountByRoutingWithNoBankJson.account_routing.scheme)
        .map(_.address) shouldBe Some(getAccountByRoutingWithNoBankJson.account_routing.address)


      When("We make a request to get the account with an existing account routing with specifying incorrect bankId")
      val getAccountByRoutingIncorrectBankJson = getAccountByRoutingJson.copy(Some(testBankId2.value), AccountRoutingJsonV121(accountRoutingSchemeTest, accountRoutingAddressTest))

      val requestIncorrectBank = (v4_0_0_Request / "management" / "accounts" / "account-routing-query").POST <@ (user1)
      val responseIncorrectBank = makePostRequest(requestIncorrectBank, write(getAccountByRoutingIncorrectBankJson))

      Then("We should get a 404 with an error message")
      responseIncorrectBank.code should equal(404)
      responseIncorrectBank.body.extractAs[ErrorMessage].message contains BankAccountNotFoundByAccountRouting should be (true)


      When("We make a request to get the account with an non-existing account routing")
      val getAccountByRoutingIncorrectRouting = getAccountByRoutingJson.copy(bank_id = None, account_routing = AccountRoutingJsonV121("UnknownScheme", "UnknownAddress"))

      val requestIncorrectRouting = (v4_0_0_Request / "management" / "accounts" / "account-routing-query").POST <@ (user1)
      val responseIncorrectRouting = makePostRequest(requestIncorrectRouting, write(getAccountByRoutingIncorrectRouting))

      Then("We should get a 404 with an error message")
      responseIncorrectBank.code should equal(404)
      responseIncorrectBank.body.extractAs[ErrorMessage].message contains BankAccountNotFoundByAccountRouting should be (true)

    }
  }

  Feature(s"test $ApiEndpoint6 - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint6, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "management" / "accounts" / "account-routing-regex-query").POST
      val postBody = getAccountByRoutingJson.copy(account_routing = AccountRoutingJsonV121("AccountNumber", "123456789-[A-Z]{3}"))
      val response400 = makePostRequest(request400, write(postBody))
      Then("We should get a 401")
      response400.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response400.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
  }

  Feature(s"test $ApiEndpoint6 - Authorized access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint6, VersionOfApi) {
      Given("We create an account with account routings")

      val accountRoutingSchemeTest = "AccountNumber"
      val accountRoutingAddressTest = "123456789-EUR"

      val accountRoutingAddressRegex = "123456789-[A-Z]{3}".r

      val createdAccountJson = SwaggerDefinitionsJSON.createAccountRequestJsonV310
        .copy(user_id = resourceUser1.userId, balance = AmountOfMoneyJsonV121("EUR", "0"),
          account_routings = List(
            AccountRoutingJsonV121(accountRoutingSchemeTest, accountRoutingAddressTest)
          ))

      createAccountViaEndpoint(testBankId.value, createdAccountJson, user1)


      When("We make a request to get the account with a matching routing address regex without specifying bankId")
      val getAccountByRoutingWithNoBankJson = getAccountByRoutingJson.copy(bank_id = None, AccountRoutingJsonV121(accountRoutingSchemeTest, accountRoutingAddressRegex.regex))

      val requestNoBank = (v4_0_0_Request / "management" / "accounts" / "account-routing-regex-query").POST <@ (user1)
      val responseNoBank = makePostRequest(requestNoBank, write(getAccountByRoutingWithNoBankJson))

      Then("We should get a 200 and check the response body")
      responseNoBank.code should equal(200)
      val accounts = responseNoBank.body.extractAs[ModeratedAccountsJSON400]
      accounts.accounts.length should be (1)
      accounts.accounts.head.account_routings.find(_.scheme == "AccountNumber").map(_.address)
        .map(accountRoutingAddressRegex.findFirstIn(_).isDefined) should be(Some(true))

      When("We make a request to get the account with a matching routing address regex with specifying correct bankId")
      val getAccountByRoutingWithBankJson = getAccountByRoutingJson.copy(Some(testBankId.value), AccountRoutingJsonV121(accountRoutingSchemeTest, accountRoutingAddressRegex.regex))

      val requestWithBank = (v4_0_0_Request / "management" / "accounts" / "account-routing-regex-query").POST <@ (user1)
      val responseWithBank = makePostRequest(requestWithBank, write(getAccountByRoutingWithBankJson))

      Then("We should get a 200 and check the response body")
      responseWithBank.code should equal(200)
      val accounts2 = responseWithBank.body.extractAs[ModeratedAccountsJSON400]
      accounts2.accounts.head.account_routings.find(_.scheme == "AccountNumber").map(_.address)
        .map(accountRoutingAddressRegex.findFirstIn(_).isDefined) should be(Some(true))


      When("We make a request to get the account a matching routing address regex with specifying incorrect bankId")
      val getAccountByRoutingIncorrectBankJson = getAccountByRoutingJson.copy(Some(testBankId2.value), AccountRoutingJsonV121(accountRoutingSchemeTest, accountRoutingAddressRegex.regex))

      val requestIncorrectBank = (v4_0_0_Request / "management" / "accounts" / "account-routing-regex-query").POST <@ (user1)
      val responseIncorrectBank = makePostRequest(requestIncorrectBank, write(getAccountByRoutingIncorrectBankJson))

      Then("We should get a 200 with an empty response")
      responseIncorrectBank.code should equal(200)
      responseIncorrectBank.body.extractAs[ModeratedAccountsJSON400].accounts should be(List.empty)


      When("We make a request to get the account with an non-matching routing address regex")
      val getAccountByRoutingIncorrectRouting = getAccountByRoutingJson.copy(bank_id = None, account_routing = AccountRoutingJsonV121("AccountNumber", "123456789-[A-Z]{4}"))

      val requestIncorrectRouting = (v4_0_0_Request / "management" / "accounts" / "account-routing-regex-query").POST <@ (user1)
      val responseIncorrectRouting = makePostRequest(requestIncorrectRouting, write(getAccountByRoutingIncorrectRouting))

      Then("We should get a 200 with an empty response")
      responseIncorrectBank.code should equal(200)
      responseIncorrectBank.body.extractAs[ModeratedAccountsJSON400].accounts should be(List.empty)

    }

    // A user without the owner view of an account must not find it, nor learn its ids, through the regex.
    Scenario("Another user's account is not matched and its ids are not returned", ApiEndpoint6, VersionOfApi) {
      Given("user1 creates an account with a routing address that only it can see")
      val accountRoutingSchemeTest = "AccountNumber"
      val uniquePrefix = "SENTINEL" + APIUtil.generateUUID().replace("-", "").take(12).toUpperCase
      val createdAccountJson = SwaggerDefinitionsJSON.createAccountRequestJsonV310
        .copy(user_id = resourceUser1.userId, balance = AmountOfMoneyJsonV121("EUR", "0"),
          account_routings = List(AccountRoutingJsonV121(accountRoutingSchemeTest, uniquePrefix + "-EUR")))
      val createdAccount = createAccountViaEndpoint(testBankId.value, createdAccountJson, user1)
      val queryJson = getAccountByRoutingJson.copy(bank_id = None,
        account_routing = AccountRoutingJsonV121(accountRoutingSchemeTest, "^" + uniquePrefix))

      When("user2, who has no view on that account, queries with a regex that matches its address")
      val request = (v4_0_0_Request / "management" / "accounts" / "account-routing-regex-query").POST <@ (user2)
      val response = makePostRequest(request, write(queryJson))

      Then("We should get a 200 with no accounts, and nothing about user1's account")
      response.code should equal(200)
      response.body.extractAs[ModeratedAccountsJSON400].accounts should be(List.empty)
      response.body.toString.contains(createdAccount.account_id) should be(false)

      When("user1, who owns the account, makes the same query")
      val requestOwner = (v4_0_0_Request / "management" / "accounts" / "account-routing-regex-query").POST <@ (user1)
      val responseOwner = makePostRequest(requestOwner, write(queryJson))

      Then("We should get a 200 with that account")
      responseOwner.code should equal(200)
      responseOwner.body.extractAs[ModeratedAccountsJSON400].accounts.map(_.id) should be(List(createdAccount.account_id))
    }

    Scenario("An invalid, too long or too slow pattern gets 400", ApiEndpoint6, VersionOfApi) {
      Given("user1 has an account with a routing address")
      val uniquePrefix = "SLOWREGEX" + APIUtil.generateUUID().replace("-", "").take(12).toUpperCase
      val createdAccountJson = SwaggerDefinitionsJSON.createAccountRequestJsonV310
        .copy(user_id = resourceUser1.userId, balance = AmountOfMoneyJsonV121("EUR", "0"),
          account_routings = List(AccountRoutingJsonV121("AccountNumber", uniquePrefix + "-EUR")))
      createAccountViaEndpoint(testBankId.value, createdAccountJson, user1)
      val request = (v4_0_0_Request / "management" / "accounts" / "account-routing-regex-query").POST <@ (user1)
      def query(address: String) = makePostRequest(request, write(getAccountByRoutingJson.copy(
        bank_id = None, account_routing = AccountRoutingJsonV121("AccountNumber", address))))

      List("123456789-[A-Z", "A" * 101, ".*" * 20 + "!").foreach { address =>
        When(s"user1 queries with a pattern of ${address.length} characters")
        val response = query(address)
        Then("We should get a 400")
        response.code should equal(400)
        response.body.extractAs[ErrorMessage].message should include(InvalidAccountRoutingAddressRegex)
      }
    }
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature(s"test ${ApiEndpoint3.name}") {
    // Scenario("We will test ${ApiEndpoint3.name}", ApiEndpoint3, VersionOfApi) {
      // Given("The test bank and test accounts")
      // val requestGet = (v4_0_0_Request / "banks" / testBankId.value / "balances").GET <@ (user1)

      // val responseGet = makeGetRequest(requestGet)
      // responseGet.code should equal(200)
      // responseGet.body.extract[AccountsBalancesJsonV400].accounts.size > 0 should be (true)
    // }
  // }
  
  Feature(s"test ${ApiEndpoint7.name}") {
    Scenario(s"We will test ${ApiEndpoint7.name}", ApiEndpoint7, VersionOfApi) {
      // Create customer
      val bankId = randomBankId
      val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
      
      // Link Customer to a User
      val postJson = SwaggerDefinitionsJSON.createUserCustomerLinkJson
        .copy(user_id = resourceUser1.userId, customer_id = customerId)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateUserCustomerLink.toString())
      val createRequest = (v4_0_0_Request / "banks" / bankId / "user_customer_links" ).POST <@(user1)
      val createResponse = makePostRequest(createRequest, write(postJson))
      Then("We should get a 201")
      createResponse.code should equal(201)
      
      // Call endpoint without the entitlement
      val requestGet = (v4_0_0_Request / "customers" / customerId / "accounts-minimal").GET <@ (user1)
      val badResponseGet = makeGetRequest(requestGet)
      badResponseGet.code should equal(403)
      val errorMessage = badResponseGet.body.extractAs[ErrorMessage].message
      errorMessage contains UserHasMissingRoles should be (true)
      errorMessage contains CanGetAccountsMinimalForCustomerAtAnyBank.toString() should be (true)

      // All good
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAccountsMinimalForCustomerAtAnyBank.toString())
      val goodResponseGet = makeGetRequest(requestGet)
      goodResponseGet.code should equal(200)
      goodResponseGet.body.extractAs[AccountsMinimalJson400]
      
    }
  }
  
}

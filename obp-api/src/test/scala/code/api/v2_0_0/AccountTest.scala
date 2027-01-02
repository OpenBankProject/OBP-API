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

package code.api.v2_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.accountholders.AccountHolders
import com.openbankproject.commons.model.AccountId
import org.json4s._
import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages
import code.setup.{DefaultUsers, PrivateUser2AccountsAndSetUpWithTestData}
import com.openbankproject.commons.model.{AmountOfMoneyJsonV121 => AmountOfMoneyJSON121}
import org.json4s.native.Serialization.write

class AccountTest extends V200ServerSetup with DefaultUsers with PrivateUser2AccountsAndSetUpWithTestData {
  val mockAccountId1 = "NEW_ACCOUNT_ID_01"
  val mockAccountLabel1 = "NEW_ACCOUNT_LABEL_01"
  
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Assuring that Get all accounts at all banks works as expected - v2.0.0") {

    // Scenario("We create an account and get accounts as anonymous and then as authenticated user - allAccountsAllBanks") {
      // Given("The bank")
      // val testBank = testBankId1
      // val accountPutJSON = CreateAccountJSON(resourceUser1.userId, "CURRENT", mockAccountLabel1, AmountOfMoneyJSON121("EUR", "0"))
      // val requestPut = (v2_0Request / "banks" / testBank.value / "accounts" / mockAccountId1).PUT <@ (user1)
      // val responsePut = makePutRequest(requestPut, write(accountPutJSON))

      // And("We should get a 200")
      // responsePut.code should equal(200)
// // Open point: make this work
// //      When("We make the anonymous access request")
// //      val requestGet = (v2_0Request / "accounts").GET
// //      val responseGet = makeGetRequest(requestGet)
// //
// //      Then("We should get a 200")
// //      responseGet.code should equal(200)
// //
// //      val isPublic: List[Boolean] =
// //        for {
// //          JObject(o) <- responseGet.body
// //          JField("is_public", JBool(isPublic)) <- o
// //        } yield {
// //          isPublic
// //        }
// //      And("All received accounts have to be public")
// //      isPublic.forall(_ == true) should equal(true)

      // When("We make the authenticated access request")
      // val requestGetAll = (v2_0Request / "accounts").GET <@ (user1)
      // val responseGetAll = makeGetRequest(requestGetAll)

      // Then("We should get a 200")
      // responseGetAll.code should equal(200)

      // val isPublicAll =
        // for {
          // obj@JObject(o) <- responseGetAll.body
          // if (o contains JField("id", JString(mockAccountId1)))
          // JBool(isPublic) <- obj \\ "is_public"
        // } yield {
          // isPublic
        // }
      // And("The new created account has to be private")
      // isPublicAll.forall(_ == false) should equal(true)
    // }

    // Scenario("We create an account and get accounts as anonymous and then as authenticated user - allAccountsAtOneBank") {
      // Given("The bank")
      // val testBank = testBankId1

      // Then("We create an private account at the bank")
      // val accountPutJSON = CreateAccountJSON(resourceUser1.userId,"CURRENT", mockAccountLabel1, AmountOfMoneyJSON121("EUR", "0"))
      // val requestPut = (v2_0Request / "banks" / testBank.value / "accounts" / mockAccountId1).PUT <@ (user1)
      // val responsePut = makePutRequest(requestPut, write(accountPutJSON))

      // And("We should get a 200")
      // responsePut.code should equal(200)
// //      Open point: make this work
// //      When("We make the anonymous access request")
// //      val requestGet = (v2_0Request / "banks" / testBank.value / "accounts").GET
// //      val responseGet = makeGetRequest(requestGet)
// //
// //      Then("We should get a 200")
// //      responseGet.code should equal(200)
// //
// //      val isPublic: List[Boolean] =
// //        for {
// //          JObject(o) <- responseGet.body
// //          JField("is_public", JBool(isPublic)) <- o
// //        } yield {
// //          isPublic
// //        }
// //      And("All received accounts have to be public")
// //      isPublic.forall(_ == true) should equal(true)

      // When("We make the authenticated access request")
      // val requestGetAll = (v2_0Request / "banks" / testBank.value / "accounts").GET <@ (user1)
      // val responseGetAll = makeGetRequest(requestGetAll)

      // Then("We should get a 200")
      // responseGetAll.code should equal(200)

      // val isPublicAll =
        // for {
          // obj@JObject(o) <- responseGetAll.body
          // if (o contains JField("id", JString(testAccountId1.value)))
          // JBool(isPublic) <- obj \\ "is_public"
        // } yield {
          // isPublic
        // }
      // And("The new created account has to be private")
      // isPublicAll.forall(_ == false) should equal(true)
    // }

    // Scenario("We create an account, but with wrong format of account_id ") {
      // Given("The bank")
      // val testBank = testBankId1
      // val newAccountIdWithSpaces = "account%20with%20spaces"

      // Then("We create an private account at the bank")
      // val accountPutJSON = CreateAccountJSON(resourceUser1.userId, "CURRENT", mockAccountLabel1, AmountOfMoneyJSON121("EUR", "0"))
      // val requestPut = (v2_0Request / "banks" / testBank.value / "accounts" / newAccountIdWithSpaces).PUT <@ (user1)
      // val responsePut = makePutRequest(requestPut, write(accountPutJSON))

      // And("We should get a 400")
      // responsePut.code should equal(400)
      // And("We should have the error massage")
      // val error: String = (responsePut.body \ "message") match {
        // case JString(i) => i
        // case _ => ""
      // }
      // Then("We should have the error: " + ErrorMessages.InvalidAccountIdFormat)
      // error.toString contains (ErrorMessages.InvalidAccountIdFormat) should be (true)
    // }
  // }

  // v2.0.0 createAccount is commented out, so this scenario reads the private accounts the test
  // setup already gives user1 instead of creating one first.
  Feature("Get all accounts at all banks - v2.0.0") {
    Scenario("we get the private accounts of the authenticated user") {
      When("We make the authenticated access request")
      val responseGetAll = makeGetRequest((v2_0Request / "accounts").GET <@ (user1))

      Then("We should get a 200 with the user's private accounts")
      responseGetAll.code should equal(200)
      val accounts = responseGetAll.body.extractAs[BasicAccountsJSON].accounts
      accounts.map(_.id) should contain (testAccountId1.value)
      accounts.foreach { a =>
        a.views_available.nonEmpty should equal (true)
        And("only private views are listed")
        a.views_available.foreach(_.is_public should equal (false))
      }
    }
  }

  Feature("Information about the public bank accounts for all banks"){
    Scenario("we get the public bank accounts"){
      accountTestsSpecificDBSetup()
      Given("We will not use an access token")
      When("the request is sent")
      val reply = getPublicAccountsForAllBanks()
      Then("we should get a 200 ok code")
      reply.code should equal (200)
      val publicAccountsInfo = reply.body.extractAs[BasicAccountsJSON]
      And("some fields should not be empty")
      publicAccountsInfo.accounts.foreach(a => {
        a.id.nonEmpty should equal (true)
        a.views_available.nonEmpty should equal (true)
        a.views_available.foreach(
          //check that all the views are public
          v => v.is_public should equal (true)
        )
      })
    }
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only commented-out scenarios used this helper. See docs/OLD_VERSION_ONLY_CODE.md.
  // private def createAccountBodyFor(userId: String) =
  //   CreateAccountJSON(userId, "CURRENT", mockAccountLabel1, AmountOfMoneyJSON121("EUR", "0"))

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Create Account refuses an ACCOUNT_ID that already exists - v2.0.0") {

    // Scenario("a second User PUTting an existing ACCOUNT_ID gets 409 AccountIdAlreadyExists and does not become a holder") {
      // val existingAccountId = "EXISTING_ACCOUNT_ID_V200"
      // val createdByUser1 = makePutRequest(
        // (v2_0Request / "banks" / testBankId1.value / "accounts" / existingAccountId).PUT <@ (user1),
        // write(createAccountBodyFor(resourceUser1.userId)))
      // createdByUser1.code should equal(200)

      // val attemptByUser2 = makePutRequest(
        // (v2_0Request / "banks" / testBankId1.value / "accounts" / existingAccountId).PUT <@ (user2),
        // write(createAccountBodyFor(resourceUser2.userId)))
      // attemptByUser2.code should equal(409)
      // (attemptByUser2.body \ "message").extract[String] should include(ErrorMessages.AccountIdAlreadyExists)

      // val holderUserIds = AccountHolders.accountHolders.vend
        // .getAccountHolders(testBankId1, AccountId(existingAccountId)).map(_.userId)
      // holderUserIds should contain(resourceUser1.userId)
      // holderUserIds should not contain(resourceUser2.userId)
    // }
  // }
}

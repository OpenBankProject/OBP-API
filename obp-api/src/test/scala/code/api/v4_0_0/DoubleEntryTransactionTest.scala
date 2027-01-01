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
import code.api.Constant
import org.json4s.jvalue2extractable
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole
import code.api.util.ErrorMessages.{UserHasMissingRoles, UserNoPermissionAccessView, AuthenticatedUserIsRequired}
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{AccountId, BankId, ErrorMessage}
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.common.Box
import org.scalatest.Tag
import org.json4s.jvalue2extractable

class DoubleEntryTransactionTest extends V400ServerSetup {

  lazy val testBankId: BankId = testBankId1
  lazy val testAccountId: AccountId = testAccountId1
  lazy val view = Constant.SYSTEM_OWNER_VIEW_ID

  /**
   * Test tags
   * Example: To run tests with tag "getPermissions":
   * mvn test -D tagsToInclude
   *
   * This is made possible by the scalatest maven plugin
   */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString())

  object GetDoubleEntryTransactionEndpoint extends Tag(nameOf(Implementations4_0_0.getDoubleEntryTransaction))
  object GetBalancingTransactionEndpoint extends Tag(nameOf(Implementations4_0_0.getBalancingTransaction))

  Feature(s"test $GetDoubleEntryTransactionEndpoint - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", GetDoubleEntryTransactionEndpoint, VersionOfApi) {
      Given("a random transaction")
      lazy val transaction = randomTransactionViaEndpoint(testBankId.value, testAccountId.value, view)

      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / testBankId.value / "accounts" / testAccountId.value / view / "transactions" / transaction.id / "double-entry-transaction").GET
      val response400 = makeGetRequest(request400)
      Then("We should get a 401")
      response400.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $GetDoubleEntryTransactionEndpoint - Authorized access") {
    Scenario("We will call the endpoint with user credentials", GetDoubleEntryTransactionEndpoint, VersionOfApi) {
      Given("a created transaction ")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateHistoricalTransaction.toString)
      val transaction = saveHistoricalTransactionViaEndpoint(testBankId, testAccountId, testBankId2, testAccountId0, BigDecimal(156.96), "a transaction", user1)

      When("We make a request v4.0.0")
      val addedEntitlement: Box[Entitlement] = Entitlement.entitlement.vend.addEntitlement(testBankId.value, resourceUser1.userId, ApiRole.CanGetDoubleEntryTransactionAtOneBank.toString)
      val response400 = try {
        val request400 = (v4_0_0_Request / "banks" / testBankId.value / "accounts" / testAccountId.value / view / "transactions" / transaction.transaction_id / "double-entry-transaction").GET <@ (user1)
        makeGetRequest(request400)
      } finally {
        Entitlement.entitlement.vend.deleteEntitlement(addedEntitlement)
      }


      Then("We should get a 200")
      response400.code should equal(200)
      val doubleEntryTransaction = response400.body.extractAs[DoubleEntryTransactionJson]
      doubleEntryTransaction.transaction_request should be(null)
      doubleEntryTransaction.debit_transaction.bank_id should be(testBankId.value)
      doubleEntryTransaction.debit_transaction.account_id should be(testAccountId.value)
      doubleEntryTransaction.debit_transaction.transaction_id should be(transaction.transaction_id)
      doubleEntryTransaction.credit_transaction.bank_id should be(testBankId2.value)
      doubleEntryTransaction.credit_transaction.account_id should be(testAccountId0.value)
      doubleEntryTransaction.credit_transaction.transaction_id should not be empty


      Then("We make a request v4.0.0 but with other user")
      val requestWithNewAccountId = (v4_0_0_Request / "banks" / testBankId.value / "accounts" / testAccountId.value / view / "transactions" / transaction.transaction_id / "double-entry-transaction").GET <@ (user1)
      val responseWithNoRole = makeGetRequest(requestWithNewAccountId)
      Then("We should get a 403 and some error message")
      responseWithNoRole.code should equal(403)
      responseWithNoRole.body.toString contains (s"$UserHasMissingRoles") should be(true)


      Then("We grant the roles and test it again")
      Entitlement.entitlement.vend.addEntitlement(testBankId.value, resourceUser1.userId, ApiRole.CanGetDoubleEntryTransactionAtOneBank.toString)
      val responseWithOtherUser = makeGetRequest(requestWithNewAccountId)

      val doubleEntryTransaction2 = responseWithOtherUser.body.extractAs[DoubleEntryTransactionJson]
      doubleEntryTransaction2.transaction_request should be(null)
      doubleEntryTransaction2.debit_transaction.bank_id should be(testBankId.value)
      doubleEntryTransaction2.debit_transaction.account_id should be(testAccountId.value)
      doubleEntryTransaction2.debit_transaction.transaction_id should be(transaction.transaction_id)
      doubleEntryTransaction2.credit_transaction.bank_id should be(testBankId2.value)
      doubleEntryTransaction2.credit_transaction.account_id should be(testAccountId0.value)
      doubleEntryTransaction2.credit_transaction.transaction_id should not be empty
    }
  }


  Feature(s"test $GetBalancingTransactionEndpoint - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", GetBalancingTransactionEndpoint, VersionOfApi) {
      Given("a random transaction")
      lazy val transaction = randomTransactionViaEndpoint(testBankId.value, testAccountId.value, view)

      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "transactions" / transaction.id / "balancing-transaction").GET
      val response400 = makeGetRequest(request400)
      Then("We should get a 401")
      response400.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $GetBalancingTransactionEndpoint - Authorized access") {
    Scenario("We will call the endpoint with user credentials", GetBalancingTransactionEndpoint, VersionOfApi) {
      Given("a created transaction ")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.CanCreateHistoricalTransaction.toString)
      val transaction = saveHistoricalTransactionViaEndpoint(testBankId, testAccountId, testBankId2, testAccountId0, BigDecimal(156.96), "a transaction", user1)

      When("We make a request v4.0.0")
      val addedEntitlement: Box[Entitlement] = Entitlement.entitlement.vend.addEntitlement(testBankId.value, resourceUser1.userId, ApiRole.CanGetDoubleEntryTransactionAtOneBank.toString)
      val response400 = try {
        val request400 = (v4_0_0_Request / "transactions" / transaction.transaction_id / "balancing-transaction").GET <@ (user1)
        makeGetRequest(request400)
      } finally {
        Entitlement.entitlement.vend.deleteEntitlement(addedEntitlement)
      }


      Then("We should get a 200")
      response400.code should equal(200)
      val doubleEntryTransaction = response400.body.extractAs[DoubleEntryTransactionJson]
      doubleEntryTransaction.transaction_request should be(null)
      doubleEntryTransaction.debit_transaction.bank_id should be(testBankId.value)
      doubleEntryTransaction.debit_transaction.account_id should be(testAccountId.value)
      doubleEntryTransaction.debit_transaction.transaction_id should be(transaction.transaction_id)
      doubleEntryTransaction.credit_transaction.bank_id should be(testBankId2.value)
      doubleEntryTransaction.credit_transaction.account_id should be(testAccountId0.value)
      doubleEntryTransaction.credit_transaction.transaction_id should not be empty


      Then("We make a request v4.0.0 but with other user")
      val requestWithNewUser = (v4_0_0_Request / "transactions" / transaction.transaction_id / "balancing-transaction").GET <@ (user2)
      val responseWithNoAccess = makeGetRequest(requestWithNewUser)
      Then("We should get a 403 and some error message")
      responseWithNoAccess.code should equal(403)
      responseWithNoAccess.body.toString contains (s"$UserNoPermissionAccessView") should be(true)
    }
  }
  
}

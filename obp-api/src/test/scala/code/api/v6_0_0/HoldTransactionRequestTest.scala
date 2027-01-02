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
package code.api.v6_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.accountattribute.AccountAttributeX
import code.accountholders.AccountHolders
import code.api.Constant
import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages._
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import code.views.Views
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{AccountId, AmountOfMoneyJsonV121, BankIdAccountId, ErrorMessage, User}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._

/**
  * This suite checks who holds the Holding Account that the v6.0.0 HOLD transaction request creates.
  *
  * The Holding Account keeps money aside for the account it was taken from, the releaser account.
  * So it belongs to the holders of the releaser account, whoever sends the first HOLD request.
  */
class HoldTransactionRequestTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object CreateTransactionRequestHold extends Tag(nameOf(Implementations6_0_0.createTransactionRequestHold))

  private val holdBody = write(TransactionRequestBodyHoldJsonV600(AmountOfMoneyJsonV121("EUR", "1"), "Hold for a test"))

  private def holdRequest(accountId: AccountId) = (v6_0_0_Request / "banks" / testBankId1.value / "accounts" / accountId.value /
    Constant.SYSTEM_OWNER_VIEW_ID / "transaction-request-types" / "HOLD" / "transaction-requests").POST

  // Test data is wiped before every scenario, so each scenario creates its releaser account here.
  // The delegate gets the owner view on it, but is not made a holder of it.
  private def createReleaserAccount(accountId: AccountId, holder: Option[User], delegate: User): Unit = {
    setPropsValues("transactionRequests_enabled" -> "true")
    setPropsValues("transactionRequests_supported_types" -> "HOLD")
    createAccountRelevantResource(holder, testBankId1, accountId, "EUR")
    val ownerView = Views.views.vend.getOrCreateSystemView(Constant.SYSTEM_OWNER_VIEW_ID).openOrThrowException("The owner view is missing")
    Views.views.vend.grantAccessToSystemView(testBankId1, accountId, ownerView, delegate)
  }

  private def holdingAccountIdsOf(releaserAccountId: AccountId): List[AccountId] =
    Await.result(
      AccountAttributeX.accountAttributeProvider.vend.getAccountIdsByParams(testBankId1, Map("RELEASER_ACCOUNT_ID" -> List(releaserAccountId.value))),
      10.seconds
    ).getOrElse(Nil).map(AccountId(_))

  Feature("Create Transaction Request (HOLD) - v6.0.0") {

    Scenario("A delegate sends the first HOLD request, and the Holding Account goes to the holder of the releaser account", CreateTransactionRequestHold, VersionOfApi) {
      Given("An account held by user1, on which user2 has the owner view")
      val releaserAccountId = AccountId("holdReleaserAccount")
      createReleaserAccount(releaserAccountId, Some(resourceUser1), resourceUser2)

      When("user2 sends the first HOLD request for it")
      val response = makePostRequest(holdRequest(releaserAccountId) <@ (user2), holdBody)
      Then("We should get a 201")
      response.code should equal(201)

      And("One Holding Account is created for the account")
      val holdingAccountIds = holdingAccountIdsOf(releaserAccountId)
      holdingAccountIds.size should equal(1)
      val holdingAccountId = holdingAccountIds.head

      And("user1 holds it, and user2 does not")
      val holderUserIds = AccountHolders.accountHolders.vend.getAccountHolders(testBankId1, holdingAccountId).map(_.userId)
      holderUserIds should equal(Set(resourceUser1.userId))

      And("user1 has access to it, and user2 has none")
      val holdingAccount = BankIdAccountId(testBankId1, holdingAccountId)
      Views.views.vend.privateViewsUserCanAccessForAccount(resourceUser1, holdingAccount) should not be empty
      Views.views.vend.privateViewsUserCanAccessForAccount(resourceUser2, holdingAccount) should be(empty)
    }

    Scenario("A HOLD request for an account that has no holder is refused, and no Holding Account is created", CreateTransactionRequestHold, VersionOfApi) {
      Given("An account without a holder, on which user2 has the owner view")
      val releaserAccountId = AccountId("holdReleaserNoHolder")
      createReleaserAccount(releaserAccountId, None, resourceUser2)

      When("user2 sends a HOLD request for it")
      val response = makePostRequest(holdRequest(releaserAccountId) <@ (user2), holdBody)
      Then("We should get a 404")
      response.code should equal(404)
      And("error should be " + NoExistingAccountHolders)
      response.body.extractAs[ErrorMessage].message should include(NoExistingAccountHolders)

      And("No Holding Account is created for the account")
      holdingAccountIdsOf(releaserAccountId) should be(empty)
    }
  }
}

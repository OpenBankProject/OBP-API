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

package code.api.util.newstyle

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.Constant._
import code.api.util.ErrorMessages._
import code.api.v5_1_0.V510ServerSetup
import code.views.Views
import com.openbankproject.commons.model._
import org.json4s._
import org.json4s.native.JsonMethods.parse

import scala.concurrent.Await
import scala.concurrent.duration._
import scala.util.{Random, Try}

class ViewNewStyleCheckAccountPermissionTest extends V510ServerSetup {

  // An account resourceUser1 owns, so the owner view (which sees balances) is theirs
  private lazy val account: BankIdAccountId = Views.views.vend.getPrivateBankAccounts(resourceUser1).head

  private def check(user: User): Try[View] = Try(Await.result(
    ViewNewStyle.checkAccountPermission(user, account, CAN_SEE_BANK_ACCOUNT_BALANCE, None), 30.seconds))

  // The helper fails with the API failure as JSON: read back its code and message
  private def failureOf(result: Try[View]): (Int, String) = {
    val json = parse(result.failed.get.getMessage)
    ((json \ "failCode").extractAs[Int], (json \ "failMsg").extractAs[String])
  }

  Feature("ViewNewStyle.checkAccountPermission") {

    Scenario("the owner gets a view that has the permission") {
      val view = check(resourceUser1).get
      view.allowed_actions should contain(CAN_SEE_BANK_ACCOUNT_BALANCE)
    }

    Scenario("a user whose only view lacks the permission is refused with 403") {
      val viewName = s"_nobalance${Random.alphanumeric.take(8).mkString.toLowerCase}"
      val view = Views.views.vend.createCustomView(account, CreateViewJson(
        name = viewName, description = "Used by ViewNewStyleCheckAccountPermissionTest", metadata_view = viewName,
        is_public = false, which_alias_to_use = "", hide_metadata_if_alias_used = false,
        allowed_actions = List(CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT, CAN_SEE_BANK_ACCOUNT_LABEL)
      )).openOrThrowException("Could not create the custom view")
      Views.views.vend.grantAccessToCustomView(BankIdAccountIdViewId(account.bankId, account.accountId, view.viewId), resourceUser2)
        .openOrThrowException("Could not grant the custom view")

      val (code, message) = failureOf(check(resourceUser2))
      code should equal(403)
      message should include(ViewDoesNotPermitAccess)
      message should include(CAN_SEE_BANK_ACCOUNT_BALANCE)
    }

    Scenario("a user with no view on the account is refused with 403") {
      Views.views.vend.privateViewsUserCanAccessForAccount(resourceUser3, account) should be(empty)
      val (code, message) = failureOf(check(resourceUser3))
      code should equal(403)
      message should include(ViewDoesNotPermitAccess)
    }
  }
}

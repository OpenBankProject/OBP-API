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
import code.api.Constant.SYSTEM_OWNER_VIEW_ID
import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages.{AdapterUnknownError, BankAccountNotFound, BankNotFound, UserNoPermissionAccessView}
import code.methodrouting.{MethodRoutingCommons, MethodRoutingProvider}
import com.openbankproject.commons.util.ApiVersion
import org.json4s._
import org.scalatest.Tag

/**
 * The bank, account and view named in the path are looked up before the endpoint runs. When one
 * of those lookups fails, the request is answered with the lookup's own status code and message,
 * which names the id that was asked for.
 *
 * When the lookup fails inside a connector, the connector's OBP error is returned, and what the
 * backend said (driver, broker or adapter message) is only added when display_internal_errors=true.
 */
class PathLookupErrorsTest extends V510ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v5_1_0.toString)

  private val bankId = testBankId1.value
  private val accountId = testAccountId1.value

  private def messageOf(body: JValue): String = (body \ "message").extractAs[String]

  Feature("A bank, account or view in the path that cannot be found") {

    Scenario("an unknown BANK_ID answers 404 with the bank lookup's message", VersionOfApi) {
      val response = makeGetRequest((v5_1_0_Request / "banks" / "wrongId").GET <@ (user1))
      response.code should equal(404)
      messageOf(response.body) should startWith(BankNotFound)
      messageOf(response.body) should include("Current BankId is wrongId")
    }

    Scenario("an unknown ACCOUNT_ID answers 404 with the account lookup's message", VersionOfApi) {
      val response = makeGetRequest(
        (v5_1_0_Request / "banks" / bankId / "accounts" / "wrongAccountId" / SYSTEM_OWNER_VIEW_ID / "account").GET <@ (user1))
      response.code should equal(404)
      messageOf(response.body) should startWith(BankAccountNotFound)
      messageOf(response.body) should include(s"Current BankId is $bankId and Current AccountId is wrongAccountId")
    }

    Scenario("an unknown VIEW_ID answers 403 with the view lookup's message", VersionOfApi) {
      val response = makeGetRequest(
        (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "wrongViewId" / "account").GET <@ (user1))
      response.code should equal(403)
      messageOf(response.body) should startWith(UserNoPermissionAccessView)
      messageOf(response.body) should include("Current ViewId is wrongViewId")
    }
  }

  Feature("A bank lookup that fails inside the connector") {

    // getBank for this bank id goes to the stored procedure connector, which has no database in the
    // test setup: every call fails with an exception that names the missing stored_procedure_connector props.
    val failingBankId = "bank-behind-failing-adapter"
    val backendDetail = "stored_procedure_connector"

    def withGetBankOnFailingAdapter[T](block: => T): T = {
      val routing = MethodRoutingProvider.connectorMethodProvider.vend.createOrUpdate(MethodRoutingCommons(
        "getBank", "stored_procedure_vDec2019", isBankIdExactMatch = true, bankIdPattern = Some(failingBankId)
      )).openOrThrowException("expected the method routing to be created")
      try block
      finally MethodRoutingProvider.connectorMethodProvider.vend.delete(routing.methodRoutingId.get)
    }

    Scenario("with display_internal_errors=false the adapter's error is named without the backend's message", VersionOfApi) {
      setPropsValues("display_internal_errors" -> "false")
      val response = withGetBankOnFailingAdapter {
        makeGetRequest((v5_1_0_Request / "banks" / failingBankId).GET <@ (user1))
      }
      response.code should equal(404)
      messageOf(response.body) should include(s"Current BankId is $failingBankId")
      messageOf(response.body) should include(AdapterUnknownError)
      messageOf(response.body) should not include (backendDetail)
    }

    Scenario("with display_internal_errors=true the backend's message is added", VersionOfApi) {
      setPropsValues("display_internal_errors" -> "true")
      val response = withGetBankOnFailingAdapter {
        makeGetRequest((v5_1_0_Request / "banks" / failingBankId).GET <@ (user1))
      }
      response.code should equal(404)
      messageOf(response.body) should include(AdapterUnknownError)
      messageOf(response.body) should include(backendDetail)
    }
  }
}

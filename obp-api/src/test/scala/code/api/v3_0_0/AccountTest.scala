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

package code.api.v3_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import com.openbankproject.commons.model.ErrorMessage
import org.json4s.jvalue2extractable
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.CanUseAccountFirehoseAtAnyBank
import com.openbankproject.commons.util.ApiVersion
import code.api.util.ErrorMessages.{AccountFirehoseNotAllowedOnThisInstance, UserHasMissingRoles}
import code.api.v3_0_0.Http4s300.Implementations3_0_0
import code.setup.APIResponse
import com.github.dwickern.macros.NameOf.nameOf
import org.scalatest.Tag
import org.json4s.jvalue2extractable

class AccountTest extends V300ServerSetup {
  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v3_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations3_0_0.corePrivateAccountsAllBanks))
  object ApiEndpoint2 extends Tag("getFirehoseAccountsAtOneBank")
  object ApiEndpoint3 extends Tag("getCoreAccountById")
  
  // Need test endpoints -- /my/accounts - corePrivateAccountsAllBanks - V300
  def getCorePrivateAccountsAllBanksV300(consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val request = v3_0Request / "my" / "accounts"  <@(consumerAndToken)
    makeGetRequest(request)
  }
  
  Feature("/my/accounts - corePrivateAccountsAllBanks -V300") {
    Scenario("prepare all the need parameters", VersionOfApi, ApiEndpoint1) {
      Given("We prepare the accounts in V300ServerSetup, just check the response")
      
      When("We send the request")
      val httpResponse = getCorePrivateAccountsAllBanksV300(user1)

      Then("We should get a 200 and check the response body")
      httpResponse.code should equal(200)
      httpResponse.body.extractAs[CoreAccountsJsonV300]

    }
  
  }
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Assuring that entitlement requirements are checked for account(s) related endpoints") {

    // Scenario("We try to get firehose accounts without required role " + CanUseAccountFirehoseAtAnyBank, VersionOfApi, ApiEndpoint2){

      // When("We have to find it by endpoint getFirehoseAccountsAtOneBank")
      // val requestGet = (v3_0Request / "banks" / "BANK_ID" / "firehose" / "accounts" / "views" / "VIEW_ID").GET <@ (user1)
      // val responseGet = makeGetRequest(requestGet)

      // And("We should get a 400")
      // responseGet.code should equal(400)
      // responseGet.body.extract[ErrorMessage].message contains AccountFirehoseNotAllowedOnThisInstance should be (true)
    // }}


  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature(s"test $ApiEndpoint3") {
    // Scenario("prepare all the need parameters", VersionOfApi, ApiEndpoint1) {
      // Given("We prepare the accounts in V300ServerSetup, just check the response")

      // When("We send the request")
      // val requestGet = (v3_0Request /"my" / "banks" / testBankId1.value/ "accounts" / testAccountId1.value / "account").GET <@ (user1)
      // val httpResponse = makeGetRequest(requestGet)

      // Then("We should get a 200 and check the response body")
      // httpResponse.code should equal(200)
      // val newModeratedCoreAccountJsonV300 = httpResponse.body.extract[NewModeratedCoreAccountJsonV300]
      // newModeratedCoreAccountJsonV300.views_basic.length >= 1 should be (true)

    // }
  // }
  
  }

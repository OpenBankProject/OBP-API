/**
Open Bank Project - API
Copyright (C) 2011-2019, TESOBE GmbH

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
TESOBE GmbH
Osloer Strasse 16/17
Berlin 13359, Germany

This product includes software developed at
TESOBE (http://www.tesobe.com/)
*/
package code.api.v3_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import com.openbankproject.commons.model.ErrorMessage
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.accountWebhookPutJson
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.ErrorMessages._
import code.api.util.ApiTrigger
import code.api.v3_1_0.Http4s310.Implementations3_1_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class WebhooksTest extends V310ServerSetup {

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v3_1_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations3_1_0.getAccountWebhooks))
  object ApiEndpoint2 extends Tag(nameOf(Implementations3_1_0.createAccountWebhook))
  object ApiEndpoint3 extends Tag(nameOf(Implementations3_1_0.enableDisableAccountWebhook))

  val postJson = SwaggerDefinitionsJSON.accountWebhookPostJson
  val postJsonIncorrectTriggerName = SwaggerDefinitionsJSON.accountWebhookPostJson.copy(trigger_name = "I am not a valid trigger name")

  Feature("Create an Account Web Hook v3.1.0 - Unauthorized access") {
    Scenario("We will try to create the web hook without user credentials", ApiEndpoint2, VersionOfApi) {
      val bankId = randomBankId
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "banks" / bankId / "account-web-hooks").POST
      val response310 = makePostRequest(request310, write(postJson))
      Then("We should get a 401")
      response310.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response310.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
  }

  Feature("Create an Account Web Hook v3.1.0 - Authorized access") {
    Scenario("We will try to create the web hook without a proper Role " + canCreateWebhook, ApiEndpoint2, VersionOfApi) {
      val bankId = randomBankId
      When("We make a request v3.1.0 without a Role " + canCreateWebhook)
      val request310 = (v3_1_0_Request / "banks" / bankId / "account-web-hooks").POST <@(user1)
      val response310 = makePostRequest(request310, write(postJson))
      Then("We should get a 403")
      response310.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanCreateWebhook)
      val errorMessage = response310.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (CanCreateWebhook.toString()) should be (true)
    }

    Scenario("We will try to create the web hook with a proper Role " + canCreateWebhook + " but without proper trigger name", ApiEndpoint2, VersionOfApi) {
      val bankId = randomBankId
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateWebhook.toString)
      When("We make a request v3.1.0 with a Role " + canCreateWebhook)
      val request310 = (v3_1_0_Request / "banks" / bankId / "account-web-hooks").POST <@(user1)
      val response310 = makePostRequest(request310, write(postJsonIncorrectTriggerName))
      Then("We should get a 400")
      response310.code should equal(400)
      val failMsg = IncorrectTriggerName + postJsonIncorrectTriggerName.trigger_name + ". Possible values are " + ApiTrigger.availableTriggers.sorted.mkString(", ")
      And("error should be " + failMsg)
      response310.body.extractAs[ErrorMessage].message should include (failMsg)
    }

    Scenario("We will try to create the web hook with a proper Role " + canCreateWebhook, ApiEndpoint2, VersionOfApi) {
      val bankId = randomBankId
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateWebhook.toString)
      When("We make a request v3.1.0 with a Role " + canCreateWebhook)
      val request310 = (v3_1_0_Request / "banks" / bankId / "account-web-hooks").POST <@(user1)
      val response310 = makePostRequest(request310, write(postJson))
      Then("We should get a 201")
      response310.code should equal(201)
      response310.body.extractAs[AccountWebhookJson]
    }

    scenario("We will try to create the web hook with a url on the cloud metadata address", ApiEndpoint2, VersionOfApi) {
      val bankId = randomBankId
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateWebhook.toString)
      When("We make a request v3.1.0 with a link-local url")
      val request310 = (v3_1_0_Request / "banks" / bankId / "account-web-hooks").POST <@(user1)
      val response310 = makePostRequest(request310, write(postJson.copy(url = "https://169.254.169.254/latest/meta-data")))
      Then("We should get a 400")
      response310.code should equal(400)
      And("error should be " + InvalidDynamicEntityWebhookUrl)
      response310.body.extractAs[ErrorMessage].message should startWith (InvalidDynamicEntityWebhookUrl)
    }

  }

  Feature("Get Account Web Hooks v3.1.0 - Unauthorized access") {
    Scenario("We will try to get web hooks without user credentials", ApiEndpoint1, VersionOfApi) {
      val bankId = randomBankId
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "management" / "banks" / bankId / "account-web-hooks").GET
      val response310 = makeGetRequest(request310)
      Then("We should get a 401")
      response310.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response310.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
  }

  Feature("Get Account Web Hooks v3.1.0 - Authorized access") {
    Scenario("We will try to get web hooks without a proper Role " + canGetWebhooks, ApiEndpoint1, VersionOfApi) {
      val bankId = randomBankId
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "management" / "banks" / bankId / "account-web-hooks").GET <@(user1)
      val response310 = makeGetRequest(request310)
      Then("We should get a 403")
      response310.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanGetWebhooks)
      val errorMessage = response310.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (CanGetWebhooks.toString()) should be (true)
    }
    Scenario("We will try to get web hooks with a proper Role " + canGetWebhooks, ApiEndpoint1, VersionOfApi) {
      val bankId = randomBankId
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetWebhooks.toString)
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "management" / "banks" / bankId / "account-web-hooks").GET <@(user1)
      val response310 = makeGetRequest(request310)
      Then("We should get a 200")
      response310.code should equal(200)
      response310.body.extractAs[AccountWebhooksJson]
    }
  }


  Feature("Update an Account Web Hook v3.1.0 - Authorized access") {
    Scenario("We will try to Update an Account Web Hook without a proper Role " + canUpdateWebhook, ApiEndpoint3, VersionOfApi) {
      val bankId = randomBankId
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "banks" / bankId / "account-web-hooks").PUT <@(user1)
      val response310 = makePutRequest(request310, write(accountWebhookPutJson))
      Then("We should get a 403")
      response310.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanUpdateWebhook)
      val errorMessage = response310.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (CanUpdateWebhook.toString()) should be (true)
    }
    Scenario("We will try to Update an Account Web Hook with a proper Role " + canUpdateWebhook, ApiEndpoint3, VersionOfApi) {
      val bankId = randomBankId
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateWebhook.toString)
      When("We create a web hook with a Role " + canCreateWebhook)
      val createRequest310 = (v3_1_0_Request / "banks" / bankId / "account-web-hooks").POST <@(user1)
      val createResponse310 = makePostRequest(createRequest310, write(postJson))
      Then("We should get a 201")
      createResponse310.code should equal(201)
      val id = createResponse310.body.extractAs[AccountWebhookJson].account_webhook_id
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanUpdateWebhook.toString)
      When("We update the web hook")
      val request310 = (v3_1_0_Request / "banks" / bankId / "account-web-hooks").PUT <@(user1)
      val response310 = makePutRequest(request310, write(accountWebhookPutJson.copy(account_webhook_id = id)))
      Then("We should get a 200")
      response310.code should equal(200)
      response310.body.extractAs[AccountWebhooksJson]
    }
    Scenario("We will try to Update an Account Web Hook of another bank with a Role " + canUpdateWebhook, ApiEndpoint3, VersionOfApi) {
      val otherBankId = testBankId2.value
      Entitlement.entitlement.vend.addEntitlement(otherBankId, resourceUser1.userId, CanCreateWebhook.toString)
      When("We create a web hook at the other bank")
      val createRequest310 = (v3_1_0_Request / "banks" / otherBankId / "account-web-hooks").POST <@(user1)
      val createResponse310 = makePostRequest(createRequest310, write(postJson))
      createResponse310.code should equal(201)
      val id = createResponse310.body.extractAs[AccountWebhookJson].account_webhook_id
      val bankId = testBankId1.value
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanUpdateWebhook.toString)
      When("We update it through a bank where we hold the Role")
      val request310 = (v3_1_0_Request / "banks" / bankId / "account-web-hooks").PUT <@(user1)
      val response310 = makePutRequest(request310, write(accountWebhookPutJson.copy(account_webhook_id = id)))
      Then("We should get a 404")
      response310.code should equal(404)
      response310.body.extractAs[ErrorMessage].message should startWith (WebhookNotFound)
    }
  }


}

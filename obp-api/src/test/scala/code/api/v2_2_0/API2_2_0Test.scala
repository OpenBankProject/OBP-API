/**
Open Bank Project - API
Copyright (C) 2011-2019, TESOBE GmbH.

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
package code.api.v2_2_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.Constant._
import _root_.org.json4s.native.Serialization.write
import com.openbankproject.commons.model.ErrorMessage
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.createViewJsonV300
import code.api.util.APIUtil.OAuth._
import code.api.v1_2._
import code.api.v1_2_1.UpdateViewJsonV121
import code.setup.{APIResponse, DefaultUsers}
import com.openbankproject.commons.model.CreateViewJson
import net.liftweb.util.Helpers._
import org.scalatest._
import code.api.v2_2_0.Http4s220.Implementations2_2_0
import com.github.dwickern.macros.NameOf.nameOf

import scala.util.Random._


class API2_2_0Test extends V220ServerSetup with DefaultUsers {

  /************************* test tags ************************/

  /**
   * Example: To run tests with tag "getPermissions":
   * 	mvn test -D tagsToInclude
   *
   *  This is made possible by the scalatest maven plugin
   */

  object API2_2 extends Tag("api2.2.0")
  object APIInfo extends Tag("apiInfo")
  object GetHostedBanks extends Tag("hostedBanks")
  object GetHostedBank extends Tag("getHostedBank")
  
  object ApiEndpoint1 extends Tag("getViewsForBankAccount")
  object ApiEndpoint2 extends Tag("createViewForBankAccount")
  object ApiEndpoint3 extends Tag("updateViewForBankAccount")


  /********************* API test methods ********************/

  //System view, owner
  val postBodySystemViewJson = createViewJsonV300.copy(name=SYSTEM_OWNER_VIEW_ID).toCreateViewJson
  
  def randomBank : String = {
    // getBanks of v5.0.0 and below is commented out, so the bank list comes from v5.1.0.
    val banksJson = makeGetRequest(baseRequest / "obp" / "v5.1.0" / "banks").body.extractAs[code.api.v4_0_0.BanksJson400]
    val randomPosition = nextInt(banksJson.banks.size)
    val bank = banksJson.banks(randomPosition)
    bank.id
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def randomPrivateAccount(bankId : String) : code.api.v1_2.AccountJSON = {
    // val accountsJson = getPrivateAccounts(bankId, user1).body.extract[code.api.v1_2.AccountsJSON].accounts
    // val randomPosition = nextInt(accountsJson.size)
    // accountsJson(randomPosition)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def randomViewsIdsToGrant(bankId : String, accountId : String) : List[String]= {
    // //get the view ids of the available views on the bank accounts
    // val viewsIds = getAccountViews(bankId, accountId, user1).body.extract[ViewsJSONV220].views.map(_.id)
    // //choose randomly some view ids to grant
    // val (viewsIdsToGrant, _) = viewsIds.splitAt(nextInt(viewsIds.size) + 1)
    // viewsIdsToGrant
  // }

  // only the actions of the owner view user1 holds, as Create View refuses actions none of the caller's views has
  def randomView(isPublic: Boolean, alias: String) = {
    val view = createViewJsonV300.toCreateViewJson
    val ownerActions = (SYSTEM_OWNER_VIEW_PERMISSION_ADMIN ++ SYSTEM_VIEW_PERMISSION_COMMON).toSet
    view.copy(allowed_actions = view.allowed_actions.filter(ownerActions.contains))
  }


  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getBanksInfo : APIResponse  = {
    // val request = v2_2Request / "banks"
    // makeGetRequest(request)
  // }

  def getBankInfo(bankId : String) : APIResponse  = {
    val request = v2_2Request / "banks" / bankId
    makeGetRequest(request)
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getPrivateAccounts(bankId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    // val request = v1_2_1Request / "banks" / bankId / "accounts" / "private" <@(consumerAndToken)
    // makeGetRequest(request)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getAccountViews(bankId : String, accountId : String, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    // val request = v2_2Request / "banks" / bankId / "accounts" / accountId / "views" <@(consumerAndToken)
    // makeGetRequest(request)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def postView(bankId: String, accountId: String, view: CreateViewJson, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    // val request = (v2_2Request / "banks" / bankId / "accounts" / accountId / "views").POST <@(consumerAndToken)
    // makePostRequest(request, write(view))
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def putView(bankId: String, accountId: String, viewId : String, view: UpdateViewJsonV121, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    // val request = (v2_2Request / "banks" / bankId / "accounts" / accountId / "views" / viewId).PUT <@(consumerAndToken)
    // makePutRequest(request, write(view))
  // }



/************************ the tests ************************/
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("base line URL works"){
    // Scenario("we get the api information", API2_2, APIInfo) {
      // Given("We will not use an access token")
      // When("the request is sent")
      // val reply = getAPIInfo
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val apiInfo = reply.body.extract[APIInfoJSON]
      // apiInfo.version should equal ("v2.2.0")
// /*      apiInfo.git_commit.nonEmpty should equal (true)*/
    // }
  // }

  def assertViewExistsWithCondition(accJson: AccountsJSONV220, cond: ViewJSONV220 => Boolean): Unit = {
    val exists = accJson.accounts.exists(acc => acc.views_available.exists(cond))
    exists should equal(true)
  }

  def assertAllAccountsHaveAViewWithCondition(accJson: AccountsJSONV220, cond: ViewJSONV220 => Boolean): Unit = {
    val forAll = accJson.accounts.forall(acc => acc.views_available.exists(cond))
    forAll should equal(true)
  }

  def assertAccountsFromOneBank(accJson : AccountsJSONV220) : Unit = {
    accJson.accounts.size should be > 0
    val theBankId = accJson.accounts.head.bank_id
    theBankId should not be ("")

    accJson.accounts.foreach(acc => acc.bank_id should equal (theBankId))
  }

  def assertNoDuplicateAccounts(accJson : AccountsJSONV220) : Unit = {
    //bankId : String, accountId: String
    type AccountIdentifier = (String, String)
    //unique accounts have unique bankId + accountId
    val accountIdentifiers : Set[AccountIdentifier] = {
      accJson.accounts.map(acc => (acc.bank_id, acc.id)).toSet
    }
    //if they are all unique, the set will contain the same number of elements as the list
    accJson.accounts.size should equal(accountIdentifiers.size)
  }


  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature(s"$ApiEndpoint1 -Get Views for Account. - v2.2.0"){
    // Scenario("We will get the list of the available views on a bank account", API2_2, ApiEndpoint1) {
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)
      // When("the request is sent")
      // val reply = getAccountViews(bankId, bankAccountId, user1)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // reply.body.extract[ViewsJSONV220]
    // }

    // Scenario("We will not get the list of the available views on a bank account due to missing token", API2_2, ApiEndpoint1) {
      // Given("We will not use an access token")
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)
      // When("the request is sent")
      // val reply = getAccountViews(bankId, bankAccountId, None)
      // Then("we should get a 401 code")
      // reply.code should equal (401)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("We will not get the list of the available views on a bank account due to insufficient privileges", API2_2, ApiEndpoint1) {
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)
      // When("the request is sent")
      // val reply = getAccountViews(bankId, bankAccountId, user3)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature(s"$ApiEndpoint2 -Create a view on a bank account - v2.2.0"){
    // Scenario("we will create a view on a bank account", API2_2, ApiEndpoint2) {
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)
      // val viewsBefore = getAccountViews(bankId, bankAccountId, user1).body.extract[ViewsJSONV220].views
      // val view = randomView(true, "")
      // When("the request is sent")
      // val reply = postView(bankId, bankAccountId, view, user1)
      // Then("we should get a 201 code")
      // reply.code should equal (201)
      // reply.body.extract[ViewJSONV220]
      // And("we should get a new view")
      // val viewsAfter = getAccountViews(bankId, bankAccountId, user1).body.extract[ViewsJSONV220].views
      // viewsBefore.size should equal (viewsAfter.size -1)
    // }

    // Scenario("We will not create a view on a bank account due to missing token", API2_2, ApiEndpoint2) {
      // Given("We will not use an access token")
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)
      // val view = randomView(true, "")
      // When("the request is sent")
      // val reply = postView(bankId, bankAccountId, view, None)
      // Then("we should get a 401 code")
      // reply.code should equal (401)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("We will not create a view on a bank account due to insufficient privileges", API2_2, ApiEndpoint2) {
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)
      // val view = randomView(true, "")
      // When("the request is sent")
      // val reply = postView(bankId, bankAccountId, view, user3)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("We will not create a view because the bank account does not exist", API2_2, ApiEndpoint2) {
      // Given("We will use an access token")
      // val bankId = randomBank
      // val view = randomView(true, "")
      // When("the request is sent")
      // val reply = postView(bankId, randomString(3), view, user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("We will not create a view because the view already exists", API2_2, ApiEndpoint2) {
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)
      // val view = randomView(true, "")
      // postView(bankId, bankAccountId, view, user1)
      // When("the request is sent")
      // val reply = postView(bankId, bankAccountId, view, user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // // the new view may only get actions the caller already has on one of their views of the account
    // Scenario("We will not create a view with an action that none of the caller's views has", API2_2, ApiEndpoint2) {
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)
      // val view = randomView(true, "")
      // When("we ask for an action that no view of the caller has")
      // val reply = postView(bankId, bankAccountId,
        // view.copy(allowed_actions = view.allowed_actions :+ "can_do_what_no_view_of_the_caller_can"), user1)
      // Then("we should get a 403 and the SourceViewHasLessPermission message")
      // reply.code should equal (403)
      // reply.body.extract[ErrorMessage].message should startWith (code.api.util.ErrorMessages.SourceViewHasLessPermission)
    // }

    // Scenario("can not create the System View") {
      // Given("The BANK_ID, ACCOUNT_ID, Login user, views")
      // val bankId = randomBankId
      // val bankAccountId = randomPrivateAccountId(bankId)
      // When("the request is sent")
      // val reply = postView(bankId, bankAccountId, postBodySystemViewJson, user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature(s"$ApiEndpoint3 -Update a view on a bank account - v2.2.0") {

    // val updatedViewDescription = "aloha"
    // val updatedAliasToUse = "public"
    // val allowedActions = List("can_see_images", "can_delete_comment")

    // def viewUpdateJson(originalView : ViewJSONV220) = {
      // //it's not perfect, assumes too much about originalView (i.e. randomView(true, ""))
      // UpdateViewJsonV121(
        // description = updatedViewDescription,
        // is_public = !originalView.is_public,
        // which_alias_to_use = updatedAliasToUse,
        // hide_metadata_if_alias_used = !originalView.hide_metadata_if_alias_used,
        // allowed_actions = allowedActions
      // )
    // }

    // def someViewUpdateJson() = {
      // UpdateViewJsonV121(
        // description = updatedViewDescription,
        // is_public = true,
        // which_alias_to_use = updatedAliasToUse,
        // hide_metadata_if_alias_used = true,
        // allowed_actions = allowedActions
      // )
    // }

    // Scenario("we will update a view on a bank account", API2_2, ApiEndpoint3) {
      // Given("A view exists")
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)
      // val view = randomView(true, "")
      // val creationReply = postView(bankId, bankAccountId, view, user1)
      // creationReply.code should equal (201)
      // val createdView : ViewJSONV220 = creationReply.body.extract[ViewJSONV220]
      // createdView.can_see_images should equal(true)
      // createdView.can_delete_comment should equal(true)
      // createdView.can_delete_physical_location should equal(true)
      // createdView.can_edit_owner_comment should equal(true)
      // createdView.description should not equal(updatedViewDescription)
      // createdView.is_public should equal(true)
      // createdView.hide_metadata_if_alias_used should equal(false)

      // When("We use a valid access token and valid put json")
      // val reply = putView(bankId, bankAccountId, createdView.id, viewUpdateJson(createdView), user1)
      // Then("We should get back the updated view")
      // reply.code should equal (200)
      // val updatedView = reply.body.extract[ViewJSONV220]
      // updatedView.can_see_images should equal(true)
      // updatedView.can_delete_comment should equal(true)
      // updatedView.can_delete_physical_location should equal(false)
      // updatedView.can_edit_owner_comment should equal(false)
      // updatedView.description should equal(updatedViewDescription)
      // updatedView.is_public should equal(false)
      // updatedView.hide_metadata_if_alias_used should equal(true)
    // }

    // Scenario("we will not update a view that doesn't exist", API2_2, ApiEndpoint3) {
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)

      // Given("a view does not exist")
      // val nonExistantViewId = "asdfasdfasdfasdfasdf"
      // val getReply = getAccountViews(bankId, bankAccountId, user1)
      // getReply.code should equal (200)
      // val views : ViewsJSONV220 = getReply.body.extract[ViewsJSONV220]
      // views.views.foreach(v => v.id should not equal(nonExistantViewId))

      // When("we try to update that view")
      // val reply = putView(bankId, bankAccountId, nonExistantViewId, someViewUpdateJson(), user1)
      // Then("We should get a 400")
      // reply.code should equal(400)
    // }

    // Scenario("We will not update a view on a bank account due to missing token", API2_2, ApiEndpoint3) {
      // Given("A view exists")
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)
      // val view = randomView(true, "")
      // val creationReply = postView(bankId, bankAccountId, view, user1)
      // creationReply.code should equal (201)
      // val createdView : ViewJSONV220 = creationReply.body.extract[ViewJSONV220]

      // When("we don't use an access token")
      // val reply = putView(bankId, bankAccountId, createdView.id, viewUpdateJson(createdView), None)
      // Then("we should get a 401")
      // reply.code should equal(401)

      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("we will not update a view on a bank account due to insufficient privileges", API2_2, ApiEndpoint3) {
      // Given("A view exists")
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)
      // val view = randomView(true, "")
      // val creationReply = postView(bankId, bankAccountId, view, user1)
      // creationReply.code should equal (201)
      // val createdView : ViewJSONV220 = creationReply.body.extract[ViewJSONV220]

      // When("we try to update a view without having sufficient privileges to do so")
      // val reply = putView(bankId, bankAccountId, createdView.id, viewUpdateJson(createdView), user3)
      // Then("we should get a 400")
      // reply.code should equal(400)

      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // // the view may only get actions the caller already has on one of their views of the account
    // Scenario("we will not give a view an action that none of the caller's views has", API2_2, ApiEndpoint3) {
      // Given("A view exists")
      // val bankId = randomBank
      // val bankAccountId = randomPrivateAccountId(bankId)
      // val view = randomView(true, "")
      // val creationReply = postView(bankId, bankAccountId, view, user1)
      // creationReply.code should equal (201)
      // val createdView : ViewJSONV220 = creationReply.body.extract[ViewJSONV220]

      // When("we ask for an action that no view of the caller has")
      // val reply = putView(bankId, bankAccountId, createdView.id,
        // viewUpdateJson(createdView).copy(allowed_actions = allowedActions :+ "can_do_what_no_view_of_the_caller_can"), user1)
      // Then("we should get a 403 and the SourceViewHasLessPermission message")
      // reply.code should equal (403)
      // reply.body.extract[ErrorMessage].message should startWith (code.api.util.ErrorMessages.SourceViewHasLessPermission)
    // }

    // Scenario("we can not update a System view on a bank account") {
      // val bankId = randomBankId
      // val bankAccountId = randomPrivateAccountId(bankId)
    
      // val updateViewJSON = UpdateViewJsonV121(
        // description = "good",
        // is_public =false,
        // which_alias_to_use ="",
        // hide_metadata_if_alias_used= false,
        // allowed_actions= Nil
      // )
    
      // When("We use a valid access token and valid put json")
      // val reply = putView(bankId, bankAccountId, SYSTEM_OWNER_VIEW_ID, updateViewJSON, user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }
  
  Feature("Get Message Docs - v2.2.0"){
    Scenario("Get Message Docs - akka_vDec2018") {
      val request = (v2_2Request / "message-docs" / "akka_vDec2018" )
      val response: APIResponse = makeGetRequest(request)
  
      response.code should be (200)
    }      
    Scenario("Get Message Docs - stored_procedure_vDec2019") {
      val request = (v2_2Request / "message-docs" / "stored_procedure_vDec2019" )
      val response: APIResponse = makeGetRequest(request)
  
      response.code should be (200)
    }
  }
  
}

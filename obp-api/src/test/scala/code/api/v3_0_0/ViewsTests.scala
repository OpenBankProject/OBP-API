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
package code.api.v3_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.Constant._
import _root_.org.json4s.native.Serialization.write
import com.openbankproject.commons.model.ErrorMessage
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON._
import code.api.util.APIUtil.OAuth._
import com.openbankproject.commons.util.ApiVersion
import code.api.v1_2_1.{APIInfoJSON, PermissionJSON, PermissionsJSON}
import code.api.v2_2_0.{ViewJSONV220, ViewsJSONV220}
import code.api.v3_0_0.Http4s300.Implementations3_0_0
import code.setup.APIResponse
import code.views.Views
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{AccountId, BankId, BankIdAccountId, CreateViewJson, UpdateViewJSON, ViewId}
import net.liftweb.util.Helpers._
import org.scalatest.Tag

import scala.util.Random.nextInt

class ViewsTests extends V300ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v3_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations3_0_0.getPermissionForUserForBankAccount))
  object ApiEndpoint2 extends Tag("getViewsForBankAccount")
  object ApiEndpoint3 extends Tag(nameOf(Implementations3_0_0.createViewForBankAccount))
  object ApiEndpoint4 extends Tag(nameOf(Implementations3_0_0.updateViewForBankAccount))
  
  
  //Custom view, name starts from `_`
  val postBodyViewJson = createViewJsonV300.toCreateViewJson
  //System view, owner
  val postBodySystemViewJson = createViewJsonV300.copy(name=SYSTEM_OWNER_VIEW_ID).copy(metadata_view = SYSTEM_OWNER_VIEW_ID).toCreateViewJson
  
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getAccountViews(bankId : String, accountId : String, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    // val request = v3_0Request / "banks" / bankId / "accounts" / accountId / "views" <@(consumerAndToken)
    // makeGetRequest(request)
  // }

  def postView(bankId: String, accountId: String, view: CreateViewJson, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val request = (v3_0Request / "banks" / bankId / "accounts" / accountId / "views").POST <@(consumerAndToken)
    makePostRequest(request, write(view))
  }

  def putView(bankId: String, accountId: String, viewId : String, view: UpdateViewJSON, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val request = (v3_0Request / "banks" / bankId / "accounts" / accountId / "views" / viewId).PUT <@(consumerAndToken)
    makePutRequest(request, write(view))
  }

  def getAccountAccessForUser(bankId: String, accountId: String, provider : String, providerId : String, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val request = (v3_0Request / "banks" / bankId / "accounts" / accountId / "permissions" / provider / providerId).GET <@(consumerAndToken)
    makeGetRequest(request)
  }
  
  //This will call v1_2_1Request and we need it here to prepare the data for further tests
  //BK need to check this endpoint....
  def getAccountPermissions(bankId : String, accountId : String, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val request = v3_0Request / "banks" / bankId / "accounts" / accountId / "permissions" <@(consumerAndToken)
    makeGetRequest(request)
  }
  //This is a helper method, used to prepare the test parameters
  def randomAccountPermission(bankId : String, accountId : String) : PermissionJSON = {
    val persmissionsInfo = getAccountPermissions(bankId, accountId, user1).body.extractAs[PermissionsJSON]
    val randomPermission = nextInt(persmissionsInfo.permissions.size)
    persmissionsInfo.permissions(randomPermission)
  }
  
/************************ the tests ************************/
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("/root"){
    // Scenario("The root of the API") {
      // Given("Nothing, this one always is working ")
      // val httpResponse = getAPIInfo
      // Then("we should get a 200 ok code")
      // httpResponse.code should equal (200)
      // val apiInfo = httpResponse.body.extract[APIInfoJSON]
      // apiInfo.version should equal ("v3.0.0")
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature(s"$ApiEndpoint2 -getViewsForBankAccount - V300"){
    // Scenario("All requirements") {
      // Given("The BANK_ID, ACCOUNT_ID and Login User")
      // val bankId = randomBankId
      // val bankAccountId = randomPrivateAccountId(bankId)
      // val loginedUser= user1
      
      // When("The request is sent")
      // val httpResponse = getAccountViews(bankId, bankAccountId, loginedUser)
      
      // Then("we should get a 200 ok code and the right json body")
      // httpResponse.code should equal (200)
      // val viewJsonV300 = httpResponse.body.extract[ViewsJsonV300]
      // //Note: as to new system view stuff, now the default account should both have some system view accesses and custom view accesses.
      // viewJsonV300.views.filter(_.is_system).length >0  should be (true)
      // viewJsonV300.views.filter(!_.is_system).length >0  should be (true)
    // }

    // Scenario("no Auth") {
      // Given("BANK_ID, ACCOUNT_ID, but no Login User")
      // val bankId = randomBankId
      // val bankAccountId = randomPrivateAccountId(bankId)
      // When("the request is sent")
      // val reply = getAccountViews(bankId, bankAccountId, None)
      // Then("we should get a 401 code")
      // reply.code should equal (401)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("No Views") {
      // Given("BANK_ID, ACCOUNT_ID, Login User but no views")
      // val bankId = randomBankId
      // val bankAccountId = randomPrivateAccountId(bankId)
      // val loginUserNoRoles = user3
      // When("the request is sent")
      // val reply = getAccountViews(bankId, bankAccountId, user3)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }
  
  Feature(s"$ApiEndpoint3 -createViewForBankAccount - V300"){
    Scenario("all requirements") {
      Given("The BANK_ID, ACCOUNT_ID, Login User and postViewBody")
      val bankId = randomBankId
      val bankAccountId = randomPrivateAccountId(bankId)
      val postViewBody = postBodyViewJson
      val loginedUser = user1
      // The views are counted through the provider: the v3.0.0 list-views endpoint is commented out.
      def customViewCount = Views.views.vend.availableViewsForAccount(
        BankIdAccountId(BankId(bankId), AccountId(bankAccountId))).size
      val viewsBefore = customViewCount

      When("the request is sent")
      val reply = postView(bankId, bankAccountId, postViewBody, loginedUser)
      Then("we should get a 201 code")
      reply.code should equal (201)
      reply.body.extractAs[ViewJsonV300]
      And("we should get a new view")
      customViewCount should equal (viewsBefore + 1)
    }

    Scenario("no Auth") {
      Given("The BANK_ID, ACCOUNT_ID, No Login user")
      val bankId = randomBankId
      val bankAccountId = randomPrivateAccountId(bankId)
      When("the request is sent")
      val reply = postView(bankId, bankAccountId, postBodyViewJson, None)
      Then("we should get a 401 code")
      reply.code should equal (401)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("no views") {
      Given("The BANK_ID, ACCOUNT_ID, Login user, no views")
      val bankId = randomBankId
      val bankAccountId = randomPrivateAccountId(bankId)
      When("the request is sent")
      val reply = postView(bankId, bankAccountId, postBodyViewJson, user3)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("no existing account") {
      Given("The BANK_ID, wrong ACCOUNT_ID, Login user, views")
      val bankId = randomBankId
      When("the request is sent")
      val reply = postView(bankId, randomString(3), postBodyViewJson, user1)
      Then("we should get a 404 code")
      reply.code should equal (404)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("view already exists") {
      Given("The BANK_ID, ACCOUNT_ID, Login user, views")
      val bankId = randomBankId
      val bankAccountId = randomPrivateAccountId(bankId)
      postView(bankId, bankAccountId, postBodyViewJson, user1)
      When("the request is sent")
      val reply = postView(bankId, bankAccountId, postBodyViewJson, user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  
    Scenario("can not create the System View") {
      Given("The BANK_ID, ACCOUNT_ID, Login user, views")
      val bankId = randomBankId
      val bankAccountId = randomPrivateAccountId(bankId)
      When("the request is sent")
      val reply = postView(bankId, bankAccountId, postBodySystemViewJson, user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature(s"$ApiEndpoint4 -updateViewForBankAccount - v3.0.0") {

    val updatedViewDescription = "aloha"
    val updatedAliasToUse = "public"
    val allowedActions = List("can_see_images", "can_delete_comment")

    def viewUpdateJson(originalView : ViewJsonV300) = {
      //it's not perfect, assumes too much about originalView (i.e. randomView(true, ""))
      UpdateViewJSON(
        description = updatedViewDescription,
        metadata_view = originalView.metadata_view,
        is_public = !originalView.is_public,
        which_alias_to_use = updatedAliasToUse,
        hide_metadata_if_alias_used = !originalView.hide_metadata_if_alias_used,
        allowed_actions = allowedActions
      )
    }

    def someViewUpdateJson() = {
      UpdateViewJSON(
        description = updatedViewDescription,
        metadata_view = SYSTEM_OWNER_VIEW_ID,
        is_public = true,
        which_alias_to_use = updatedAliasToUse,
        hide_metadata_if_alias_used = true,
        allowed_actions = allowedActions
      )
    }

    Scenario("we will update a view on a bank account") {
      Given("A view exists")
      val bankId = randomBankId
      val bankAccountId = randomPrivateAccountId(bankId)
      val creationReply = postView(bankId, bankAccountId, postBodyViewJson, user1)
      creationReply.code should equal (201)
      val createdView : ViewJsonV300 = creationReply.body.extractAs[ViewJsonV300]
      createdView.can_see_images should equal(true)
      createdView.can_delete_comment should equal(true)
      createdView.can_delete_physical_location should equal(true)
      createdView.can_edit_owner_comment should equal(true)
      createdView.description should not equal(updatedViewDescription)
      createdView.is_public should equal(true)
      createdView.hide_metadata_if_alias_used should equal(false)

      When("We use a valid access token and valid put json")
      val reply = putView(bankId, bankAccountId, createdView.id, viewUpdateJson(createdView), user1)
      Then("We should get back the updated view")
      reply.code should equal (200)
      val updatedView = reply.body.extractAs[ViewJsonV300]
      updatedView.can_see_images should equal(true)
      updatedView.can_delete_comment should equal(true)
      updatedView.can_delete_physical_location should equal(false)
      updatedView.can_edit_owner_comment should equal(false)
      updatedView.description should equal(updatedViewDescription)
      updatedView.is_public should equal(false)
      updatedView.hide_metadata_if_alias_used should equal(true)
    }

    Scenario("we will not update a view that doesn't exist") {
      val bankId = randomBankId
      val bankAccountId = randomPrivateAccountId(bankId)

      Given("a view does not exist")
      val nonExistantViewId = "asdfasdfasdfasdfasdf"
      Views.views.vend.customView(ViewId(nonExistantViewId), BankIdAccountId(BankId(bankId), AccountId(bankAccountId))).isDefined should equal (false)

      When("we try to update that view")
      val reply = putView(bankId, bankAccountId, nonExistantViewId, someViewUpdateJson(), user1)
      Then("We should get a 400")
      reply.code should equal(400)
    }

    Scenario("We will not update a view on a bank account due to missing token") {
      Given("A view exists")
      val bankId = randomBankId
      val bankAccountId = randomPrivateAccountId(bankId)
      val creationReply = postView(bankId, bankAccountId, postBodyViewJson, user1)
      creationReply.code should equal (201)
      val createdView : ViewJsonV300 = creationReply.body.extractAs[ViewJsonV300]

      When("we don't use an access token")
      val reply = putView(bankId, bankAccountId, createdView.id, viewUpdateJson(createdView), None)
      Then("we should get a 401")
      reply.code should equal(401)

      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update a view on a bank account due to insufficient privileges") {
      Given("A view exists")
      val bankId = randomBankId
      val bankAccountId = randomPrivateAccountId(bankId)
      val creationReply = postView(bankId, bankAccountId, postBodyViewJson, user1)
      creationReply.code should equal (201)
      val createdView : ViewJsonV300 = creationReply.body.extractAs[ViewJsonV300]

      When("we try to update a view without having sufficient privileges to do so")
      val reply = putView(bankId, bankAccountId, createdView.id, viewUpdateJson(createdView), user3)
      Then("we should get a 400")
      reply.code should equal(400)

      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    // the view may only get actions the caller already has on one of their views of the account
    Scenario("we will not give a view an action that none of the caller's views has") {
      Given("A view exists")
      val bankId = randomBankId
      val bankAccountId = randomPrivateAccountId(bankId)
      val creationReply = postView(bankId, bankAccountId, postBodyViewJson, user1)
      creationReply.code should equal (201)
      val createdView : ViewJsonV300 = creationReply.body.extractAs[ViewJsonV300]

      When("we ask for an action that no view of the caller has")
      val reply = putView(bankId, bankAccountId, createdView.id,
        viewUpdateJson(createdView).copy(allowed_actions = allowedActions :+ "can_do_what_no_view_of_the_caller_can"), user1)
      Then("we should get a 403 and the SourceViewHasLessPermission message")
      reply.code should equal (403)
      reply.body.extractAs[ErrorMessage].message should startWith (code.api.util.ErrorMessages.SourceViewHasLessPermission)
    }

    Scenario("we can not update a System view on a bank account") {
      val bankId = randomBankId
      val bankAccountId = randomPrivateAccountId(bankId)
  
      val updateViewJSON = UpdateViewJSON(
        description = "good",
        metadata_view = SYSTEM_OWNER_VIEW_ID,
        is_public =false,
        which_alias_to_use ="",
        hide_metadata_if_alias_used= false,
        allowed_actions= Nil
      )
      
      When("We use a valid access token and valid put json")
      val reply = putView(bankId, bankAccountId, SYSTEM_OWNER_VIEW_ID, updateViewJSON, user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }
  
  Feature(s"$ApiEndpoint1 - Get Account access for User. - v3.0.0") {
    Scenario("we will Get Account access for User.") {
      Given("Prepare all the parameters:")
      val bankId = randomBankId
      val bankAccountId = randomPrivateAccountId(bankId)
      val provider = defaultProvider
      val permission = randomAccountPermission(bankId, bankAccountId)
      val providerId = permission.user.id
  
      When("We use a valid access token and valid put json")
      val reply = getAccountAccessForUser(bankId, bankAccountId, provider,
                                         providerId, user1
      )
      Then("We should get back the updated view")
      reply.code should equal(200)
      val response = reply.body.extractAs[ViewsJsonV300]
      response.views.length should not equal (0)

      //Note: as to new system view stuff, now the default account should both have some system view accesses and custom view accesses.
      response.views.filter(_.is_system).length >0  should be (true)
      response.views.filter(!_.is_system).length >0  should be (true)
    }

  }

}

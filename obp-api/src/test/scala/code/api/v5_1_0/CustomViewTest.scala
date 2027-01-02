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
import org.json4s._
import code.api.Constant.{CAN_CREATE_CUSTOM_VIEW, SYSTEM_AUDITOR_VIEW_ID, SYSTEM_MANAGE_CUSTOM_VIEWS_VIEW_ID, SYSTEM_OWNER_VIEW_ID, SYSTEM_STAGE_ONE_VIEW_ID}
import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages._
import code.api.v5_1_0.Http4s510.Implementations5_1_0
import com.github.dwickern.macros.NameOf.nameOf
import code.views.Views
import com.openbankproject.commons.model.{AccountId, BankId, BankIdAccountId, CreateViewJson, ErrorMessage}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import net.liftweb.util.StringHelpers
import org.scalatest.Tag

import java.util.UUID

class CustomViewTest extends V510ServerSetup {
  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v5_1_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations5_1_0.createCustomView))
  object ApiEndpoint2 extends Tag(nameOf(Implementations5_1_0.updateCustomView))
  object ApiEndpoint3 extends Tag(nameOf(Implementations5_1_0.getCustomView))
  object ApiEndpoint4 extends Tag(nameOf(Implementations5_1_0.deleteCustomView))

  
  val bankId = testBankId1.value
  val accountId = testAccountId1.value
  val ownerView = SYSTEM_OWNER_VIEW_ID
  val manageCustomView = SYSTEM_MANAGE_CUSTOM_VIEWS_VIEW_ID
  val targetViewId = "_test"
  
  val postCustomViewJsonWithFullPermissinos = code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.createCustomViewJson.copy(name=targetViewId)
  val postCustomViewJson = code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.createCustomViewJson.copy(
    name=targetViewId,
    metadata_view=targetViewId,
    allowed_permissions = List("can_see_transaction_start_date", "can_add_url")
  )
  val putCustomViewJsonWithFullPermissinos = code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.updateCustomViewJson
  val putCustomViewJson = code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.updateCustomViewJson.copy(
    description = "1",
    metadata_view = "2",
    is_public = false,
    which_alias_to_use = "",//TODO please check this field later.
    hide_metadata_if_alias_used = false,
    allowed_permissions = List("can_see_transaction_this_bank_account", "can_see_bank_account_owners")
  )
  
  Feature(s"test Authorized access") {
    
    Scenario(s"We will call the endpoint, $AuthenticatedUserIsRequired", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, VersionOfApi) {
      When("We make a request v5.1.0")
      val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / ownerView /"target-views").POST
      val response510 = makePostRequest(request510, write(postCustomViewJson))
      Then("We should get a 401")
      response510.code should equal(401)
      response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)

      {

        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"target-views" / targetViewId ).PUT
        val response510 = makePutRequest(request510, write(putCustomViewJson))
        Then("We should get a 401")
        response510.code should equal(401)
        response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)

      }
      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"target-views" / targetViewId ).GET
        val response510 = makeGetRequest(request510)
        Then("We should get a 401")
        response510.code should equal(401)
        response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)

      }
      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"target-views" / targetViewId ).DELETE
        val response510 = makeDeleteRequest(request510)
        Then("We should get a 401")
        response510.code should equal(401)
        response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)

      }
    }
    
    Scenario(s"We will call the endpoint, $SourceViewHasLessPermission", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, VersionOfApi) {
      
      When("We make a request v5.1.0")
      val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / ownerView /"target-views").POST <@ (user1)
      val response510 = makePostRequest(request510, write(postCustomViewJsonWithFullPermissinos))
      Then("We should get a 400")
      response510.code should equal(400)
      response510.body.extractAs[ErrorMessage].message contains(SourceViewHasLessPermission) shouldBe(true)

      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"target-views" / targetViewId ).PUT <@ (user1)
        val response510 = makePutRequest(request510, write(putCustomViewJsonWithFullPermissinos))
        Then("We should get a 400")
        response510.code should equal(400)
        response510.body.extractAs[ErrorMessage].message contains(SourceViewHasLessPermission) shouldBe(true)
      }
    }
    
    Scenario(s"We will call the endpoint, $ViewDoesNotPermitAccess ", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, VersionOfApi) {
      
      When("We make a request v5.1.0")
      val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / ownerView /"target-views").POST <@ (user1)
      val response510 = makePostRequest(request510, write(postCustomViewJson))
      Then("We should get a 400")
      response510.code should equal(400)
      response510.body.extractAs[ErrorMessage].message contains (ViewDoesNotPermitAccess) shouldBe (true)
      response510.body.extractAs[ErrorMessage].message contains ("can_create_custom_view") shouldBe (true)
      
      {

        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"target-views" / targetViewId ).PUT <@ (user1)
        val response510 = makePutRequest(request510, write(putCustomViewJson))
        Then("We should get a 400")
        response510.code should equal(400)
        response510.body.extractAs[ErrorMessage].message contains (ViewDoesNotPermitAccess) shouldBe (true)
        response510.body.extractAs[ErrorMessage].message contains ("can_update_custom_view") shouldBe (true)
      }
      
      {
        When("we need to prepare the custom view for get and delete")
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / manageCustomView / "target-views").POST <@ (user1)
        val response510 = makePostRequest(request510, write(postCustomViewJson))
        Then("We should get a 201")
        response510.code should equal(201)
      }
      {
        
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"target-views" / targetViewId ).GET <@ (user1)
        val response510 = makeGetRequest(request510)
        Then("We should get a 400")
        response510.code should equal(400)
        response510.body.extractAs[ErrorMessage].message contains (ViewDoesNotPermitAccess) shouldBe (true)
        response510.body.extractAs[ErrorMessage].message contains ("can_get_custom_view") shouldBe (true)

      }
      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / ownerView / "target-views" / targetViewId).DELETE <@ (user1)
        val response510 = makeDeleteRequest(request510)
        Then("We should get a 400")
        response510.code should equal(400)
        response510.body.extractAs[ErrorMessage].message contains (ViewDoesNotPermitAccess) shouldBe (true)
        response510.body.extractAs[ErrorMessage].message contains ("can_delete_custom_view") shouldBe (true)

      }
    }
    
    // a source view that may create custom views but not update them must not be able to update one
    Scenario(s"We will call the update endpoint from a view with only can_create_custom_view, $ViewDoesNotPermitAccess", ApiEndpoint2, VersionOfApi) {
      Given("a custom source view holding can_create_custom_view and the target permissions, but not can_update_custom_view")
      val createOnlyViewName = "_create_only"
      val createOnlyView = Views.views.vend.createCustomView(
        BankIdAccountId(BankId(bankId), AccountId(accountId)),
        CreateViewJson(
          name = createOnlyViewName,
          description = "create only",
          metadata_view = createOnlyViewName,
          is_public = false,
          which_alias_to_use = "",
          hide_metadata_if_alias_used = false,
          allowed_actions = CAN_CREATE_CUSTOM_VIEW :: putCustomViewJson.allowed_permissions
        )
      ).openOrThrowException(attemptedToOpenAnEmptyBox)
      Views.views.vend.grantAccessToCustomView(createOnlyView.uid, resourceUser1)

      When("We update a custom view through it")
      val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / createOnlyView.viewId.value / "target-views" / targetViewId).PUT <@ (user1)
      val response510 = makePutRequest(request510, write(putCustomViewJson))
      Then("We should get a 400 naming can_update_custom_view")
      response510.code should equal(400)
      response510.body.extractAs[ErrorMessage].message contains (ViewDoesNotPermitAccess) shouldBe (true)
      response510.body.extractAs[ErrorMessage].message contains ("can_update_custom_view") shouldBe (true)
    }

    Scenario("We will call the endpoint with user credentials", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, VersionOfApi) {
      
      When("We make a request v5.1.0")
      val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / manageCustomView /"target-views").POST <@ (user1)
      val response510 = makePostRequest(request510, write(postCustomViewJson))
      Then("We should get a 201")
      response510.code should equal(201)
      response510.body.extractAs[CustomViewJsonV510].name should equal(postCustomViewJson.name)
      response510.body.extractAs[CustomViewJsonV510].description should equal(postCustomViewJson.description)
      response510.body.extractAs[CustomViewJsonV510].metadata_view should equal(postCustomViewJson.metadata_view)
      response510.body.extractAs[CustomViewJsonV510].is_public should equal(postCustomViewJson.is_public)
      response510.body.extractAs[CustomViewJsonV510].alias should equal(postCustomViewJson.which_alias_to_use)
      response510.body.extractAs[CustomViewJsonV510].hide_metadata_if_alias_used should equal(postCustomViewJson.hide_metadata_if_alias_used)
      response510.body.extractAs[CustomViewJsonV510].allowed_permissions.sorted should equal(postCustomViewJson.allowed_permissions.sorted)

      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / manageCustomView / "target-views" / targetViewId).GET <@ (user1)
        val response510 = makeGetRequest(request510)
        Then("We should get a 200")
        response510.code should equal(200)
        response510.body.extractAs[CustomViewJsonV510].name should equal(postCustomViewJson.name)
        response510.body.extractAs[CustomViewJsonV510].description should equal(postCustomViewJson.description)
        response510.body.extractAs[CustomViewJsonV510].metadata_view should equal(postCustomViewJson.metadata_view)
        response510.body.extractAs[CustomViewJsonV510].is_public should equal(postCustomViewJson.is_public)
        response510.body.extractAs[CustomViewJsonV510].alias should equal(postCustomViewJson.which_alias_to_use)
        response510.body.extractAs[CustomViewJsonV510].hide_metadata_if_alias_used should equal(postCustomViewJson.hide_metadata_if_alias_used)
        response510.body.extractAs[CustomViewJsonV510].allowed_permissions.sorted should equal(postCustomViewJson.allowed_permissions.sorted)

      }
      
      {

        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / manageCustomView /"target-views" / targetViewId ).PUT <@ (user1)
        val response510 = makePutRequest(request510, write(putCustomViewJson))
        Then("We should get a 200")
        response510.code should equal(200)
        response510.body.extractAs[CustomViewJsonV510].description should equal(putCustomViewJson.description)
        response510.body.extractAs[CustomViewJsonV510].metadata_view should equal(putCustomViewJson.metadata_view)
        response510.body.extractAs[CustomViewJsonV510].is_public should equal(putCustomViewJson.is_public)
        response510.body.extractAs[CustomViewJsonV510].alias should equal(putCustomViewJson.which_alias_to_use)
        response510.body.extractAs[CustomViewJsonV510].hide_metadata_if_alias_used should equal(putCustomViewJson.hide_metadata_if_alias_used)
        response510.body.extractAs[CustomViewJsonV510].allowed_permissions.sorted should equal(putCustomViewJson.allowed_permissions.sorted)

      }
      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / manageCustomView /"target-views" / targetViewId ).GET <@ (user1)
        val response510 = makeGetRequest(request510)
        Then("We should get a 200")
        response510.code should equal(200)
        response510.body.extractAs[CustomViewJsonV510].description should equal(putCustomViewJson.description)
        response510.body.extractAs[CustomViewJsonV510].metadata_view should equal(putCustomViewJson.metadata_view)
        response510.body.extractAs[CustomViewJsonV510].is_public should equal(putCustomViewJson.is_public)
        response510.body.extractAs[CustomViewJsonV510].alias should equal(putCustomViewJson.which_alias_to_use)
        response510.body.extractAs[CustomViewJsonV510].hide_metadata_if_alias_used should equal(putCustomViewJson.hide_metadata_if_alias_used)
        response510.body.extractAs[CustomViewJsonV510].allowed_permissions.sorted should equal(putCustomViewJson.allowed_permissions.sorted)

      }
      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / manageCustomView /"target-views" / targetViewId ).DELETE <@ (user1)
        val response510 = makeDeleteRequest(request510)
        Then("We should get a 204")
        response510.code should equal(204)
      }
      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / manageCustomView / "target-views" / targetViewId).GET <@ (user1)
        val response510 = makeGetRequest(request510)
        Then("We should get a 400")
        response510.code should equal(400)
        response510.body.extractAs[ErrorMessage].message contains (ViewNotFound) shouldBe(true)

      }
    }
    
  }
  
}

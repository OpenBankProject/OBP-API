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
package code.api.v7_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s.jvalue2monadic
import org.json4s.jvalue2extractable
import code.api.Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID
import code.api.util.APIUtil
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole
import code.api.util.ApiRole._
import code.api.util.ErrorMessages._
import code.api.v6_0_0.V600ServerSetup
import code.entitlement.Entitlement
import code.group.{GroupMembershipRequests, GroupMemberships, GroupTrait}
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.JsonDSL._
import org.json4s.native.JsonMethods.{compact, render}
import org.scalatest.Tag
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic

/**
 * A user asks to join a Group, and someone who may add users to it approves or rejects the request. Approving adds
 * the user to the Group, with its Roles. Answered requests stay on record; a waiting one can be withdrawn.
 */
class GroupMembershipRequestTest extends V600ServerSetup {

  def v7 = baseRequest / "obp" / "v7.0.0"

  object VersionOfApi extends Tag(ApiVersion.v7_0_0.toString)
  object CreateRequest extends Tag("createGroupMembershipRequest")
  object AnswerRequest extends Tag("approveGroupMembershipRequest")

  private def bankId = testBankId1.value
  private def grant(role: ApiRole, bank: String = "", userId: String = resourceUser1.userId) =
    Entitlement.entitlement.vend.addEntitlement(bank, userId, role.toString)
  private def message(r: code.setup.APIResponse) = r.body.extractAs[ErrorMessage].message
  private def mine = v7 / "my" / "group-membership-requests"
  private def management = v7 / "management" / "group-membership-requests"
  private def ask(groupId: String) = compact(render(("group_id" -> groupId) ~ ("business_justification" -> "I joined the team.")))
  private def comment(text: String) = compact(render("comment" -> text))
  private def group(name: String, roles: List[String], enabled: Boolean = true) =
    GroupTrait.group.vend.createGroup(Some(bankId), name, "", roles, isEnabled = enabled).openOrThrowException(name)
  private def user2Roles =
    Entitlement.entitlement.vend.getEntitlementsByUserId(resourceUser2.userId).toList.flatten.filter(_.bankId == bankId).map(_.roleName)

  Feature("Get Groups") {
    Scenario("a logged in user sees the enabled Groups, so they can ask to join one", CreateRequest, VersionOfApi) {
      val enabled = group("groups-enabled", List("CanGetCustomer"))
      val disabled = group("groups-disabled", Nil, enabled = false)
      makeGetRequest((v7 / "groups").GET).code should equal(401)
      val listed = makeGetRequest((v7 / "groups").GET <<? List("bank_id" -> bankId) <@ (user2))
      listed.code should equal(200)
      val ids = (listed.body \ "groups").children.map(g => (g \ "group_id").extractAs[String])
      ids should contain(enabled.groupId)
      ids should not contain disabled.groupId
    }
  }

  Feature("Create Group Membership Request") {
    Scenario("a user asks once, sees the request, and cannot ask again while it waits", CreateRequest, VersionOfApi) {
      val g = group("request-ask", List("CanGetCustomersAtOneBank"))
      val anonymous = makePostRequest(mine.POST, ask(g.groupId))
      anonymous.code should equal(401)
      message(anonymous) should equal(AuthenticatedUserIsRequired)

      val asked = makePostRequest(mine.POST <@ (user2), ask(g.groupId))
      asked.code should equal(201)
      (asked.body \ "status").extractAs[String] should equal("INITIATED")
      (asked.body \ "group_name").extractAs[String] should equal("request-ask")
      (asked.body \ "user_id").extractAs[String] should equal(resourceUser2.userId)
      (asked.body \ "business_justification").extractAs[String] should equal("I joined the team.")

      val again = makePostRequest(mine.POST <@ (user2), ask(g.groupId))
      again.code should equal(409)
      message(again) should equal(GroupMembershipRequestAlreadyExists)

      val listed = makeGetRequest(mine.GET <@ (user2))
      listed.code should equal(200)
      (listed.body \ "group_membership_requests").children.map(r => (r \ "group_id").extractAs[String]) should contain(g.groupId)
    }

    Scenario("an unknown Group, a disabled Group, and a Group the user is already in", CreateRequest, VersionOfApi) {
      makePostRequest(mine.POST <@ (user2), ask("no-such-group")).code should equal(404)
      val disabled = makePostRequest(mine.POST <@ (user2), ask(group("request-disabled", Nil, enabled = false).groupId))
      disabled.code should equal(400)
      message(disabled) should equal(GroupNotEnabled)
      val joined = group("request-joined", Nil)
      GroupMemberships.addMembership(joined.groupId, resourceUser2.userId, None)
      val already = makePostRequest(mine.POST <@ (user2), ask(joined.groupId))
      already.code should equal(409)
      message(already) should equal(UserAlreadyInGroup)
    }

    Scenario("a waiting request can be withdrawn, but only by the user who made it", CreateRequest, VersionOfApi) {
      val requestId = (makePostRequest(mine.POST <@ (user2), ask(group("request-withdraw", Nil).groupId)).body \ "group_membership_request_id").extractAs[String]
      makeDeleteRequest((mine / requestId).DELETE <@ (user1)).code should equal(404)
      makeDeleteRequest((mine / requestId).DELETE <@ (user2)).code should equal(204)
      makeDeleteRequest((mine / requestId).DELETE <@ (user2)).code should equal(404)
    }
  }

  Feature("Answer a Group Membership Request") {
    Scenario("only someone who may add users to the Group sees and answers it", AnswerRequest, VersionOfApi) {
      val g = group("request-roles", List("CanGetCustomersAtOneBank"))
      val requestId = (makePostRequest(mine.POST <@ (user2), ask(g.groupId)).body \ "group_membership_request_id").extractAs[String]

      val list = makeGetRequest(management.GET <@ (user3))
      list.code should equal(403)
      message(list) should startWith(UserHasMissingRoles)
      val approve = makePostRequest((management / requestId / "approval").POST <@ (user3), comment(""))
      approve.code should equal(403)
      message(approve) should startWith(UserHasMissingRoles)

      makeGetRequest(management.GET <<? List("status" -> "WAITING") <@ (user1)).code should equal(403)
      grant(canAddUserToGroupAtOneBank, bankId)
      makeGetRequest(management.GET <<? List("status" -> "WAITING") <@ (user1)).code should equal(400)
      val waiting = makeGetRequest(management.GET <<? List("status" -> "INITIATED", "group_id" -> g.groupId) <@ (user1))
      waiting.code should equal(200)
      (waiting.body \ "group_membership_requests").children.map(r => (r \ "group_membership_request_id").extractAs[String]) should equal(List(requestId))
    }

    Scenario("approving adds the user to the Group with its Roles, and is done once", AnswerRequest, VersionOfApi) {
      grant(canAddUserToGroupAtOneBank, bankId)
      val g = group("request-approve", List("CanCreateCustomer", "CanGetCustomer"))
      val requestId = (makePostRequest(mine.POST <@ (user2), ask(g.groupId)).body \ "group_membership_request_id").extractAs[String]

      val approved = makePostRequest((management / requestId / "approval").POST <@ (user1), comment("Welcome."))
      approved.code should equal(201)
      (approved.body \ "status").extractAs[String] should equal("APPROVED")
      (approved.body \ "checker_user_id").extractAs[String] should equal(resourceUser1.userId)
      (approved.body \ "checker_comment").extractAs[String] should equal("Welcome.")
      GroupMemberships.groupIdsOfUser(resourceUser2.userId) should contain(g.groupId)
      user2Roles should contain allOf ("CanCreateCustomer", "CanGetCustomer")

      val twice = makePostRequest((management / requestId / "approval").POST <@ (user1), comment(""))
      twice.code should equal(400)
      message(twice) should equal(GroupMembershipRequestNotInitiated)
      makeDeleteRequest((mine / requestId).DELETE <@ (user2)).code should equal(400)
    }

    Scenario("rejecting needs a comment, and nobody answers their own request", AnswerRequest, VersionOfApi) {
      grant(canAddUserToGroupAtOneBank, bankId)
      grant(canAddUserToGroupAtOneBank, bankId, resourceUser2.userId)
      val g = group("request-reject", List("CanGetCustomersAtOneBank"))
      val requestId = (makePostRequest(mine.POST <@ (user2), ask(g.groupId)).body \ "group_membership_request_id").extractAs[String]

      val own = makePostRequest((management / requestId / "approval").POST <@ (user2), comment(""))
      own.code should equal(400)
      message(own) should equal(MakerCheckerSameUser)
      val noComment = makePostRequest((management / requestId / "rejection").POST <@ (user1), comment("  "))
      noComment.code should equal(400)
      message(noComment) should equal(GroupMembershipRequestCommentRequired)

      val rejected = makePostRequest((management / requestId / "rejection").POST <@ (user1), comment("Staff only."))
      rejected.code should equal(201)
      (rejected.body \ "status").extractAs[String] should equal("REJECTED")
      GroupMemberships.groupIdsOfUser(resourceUser2.userId) should not contain g.groupId
      val mineNow = makeGetRequest(mine.GET <@ (user2)).body \ "group_membership_requests"
      mineNow.children.find(r => (r \ "group_membership_request_id").extractAs[String] == requestId)
        .map(r => (r \ "checker_comment").extractAs[String]) should equal(Some("Staff only."))
    }

    Scenario("adding the user to the Group directly approves their waiting request", AnswerRequest, VersionOfApi) {
      val g = group("request-direct", List("CanGetCustomer"))
      val requestId = (makePostRequest(mine.POST <@ (user2), ask(g.groupId)).body \ "group_membership_request_id").extractAs[String]
      GroupMemberships.addUser(g, resourceUser2.userId, resourceUser1.userId)
      val mineNow = makeGetRequest(mine.GET <@ (user2)).body \ "group_membership_requests"
      mineNow.children.find(r => (r \ "group_membership_request_id").extractAs[String] == requestId)
        .map(r => (r \ "status").extractAs[String]) should equal(Some("APPROVED"))
    }

    Scenario("Approve adds the user before it answers, so the approver's comment is the answer", AnswerRequest, VersionOfApi) {
      val g = group("request-approve-order", List("CanGetCustomer"))
      val requestId = (makePostRequest(mine.POST <@ (user2), ask(g.groupId)).body \ "group_membership_request_id").extractAs[String]
      // Adding the user for Approve leaves the waiting request to Approve to answer
      GroupMemberships.addUser(g, resourceUser2.userId, resourceUser1.userId, approveWaitingRequest = false)
      GroupMembershipRequests.get(requestId).map(_.status).toOption should equal(Some("INITIATED"))
      GroupMemberships.groupIdsOfUser(resourceUser2.userId) should contain(g.groupId)
    }
  }

  Feature("Delete Group (v6.0.0) removes the Group's memberships and requests") {
    Scenario("after the delete, nobody is a member of the Group and none of its requests is left", AnswerRequest, VersionOfApi) {
      grant(canDeleteGroupAtOneBank, bankId)
      val g = group("request-delete-group", List("CanGetSocialMediaHandles"))
      GroupMemberships.addUser(g, resourceUser2.userId, resourceUser1.userId)
      makePostRequest(mine.POST <@ (user3), ask(g.groupId)).code should equal(201)
      GroupMembershipRequests.all(None, Some(g.groupId)) should not be empty

      val deleted = makeDeleteRequest((v6_0_0_Request / "management" / "groups" / g.groupId).DELETE <@ (user1))
      deleted.code should equal(204)
      GroupMemberships.groupIdsOfUser(resourceUser2.userId) should not contain g.groupId
      GroupMembershipRequests.all(None, Some(g.groupId)) should be(empty)
      user2Roles should not contain "CanGetSocialMediaHandles"
    }
  }

  Feature("Groups in SYS, the system space") {
    Scenario("CanAddUserToGroupAtOneBank at SYS answers requests for a SYS Group, and its system Roles work", AnswerRequest, VersionOfApi) {
      val sys = DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID
      ApiRole.availableRoles should not contain "CanAddUserToGroupAtAllBanks"
      val g = GroupTrait.group.vend.createGroup(Some(sys), "sys-group", "", List(canGetAnyUser.toString, "CanGetCustomer"), isEnabled = true)
        .openOrThrowException("sys-group")
      val requestId = (makePostRequest(mine.POST <@ (user2), ask(g.groupId)).body \ "group_membership_request_id").extractAs[String]

      grant(canAddUserToGroupAtOneBank, bankId)
      val atABank = makePostRequest((management / requestId / "approval").POST <@ (user1), comment(""))
      atABank.code should equal(403)
      message(atABank) should equal(s"$UserHasMissingRoles$canAddUserToGroupAtOneBank at $sys")

      grant(canAddUserToGroupAtOneBank, sys)
      makePostRequest((management / requestId / "approval").POST <@ (user1), comment("")).code should equal(201)

      Then("the system Role is granted at the empty bank id, where it is read, and the other Role at SYS")
      APIUtil.hasEntitlement("", resourceUser2.userId, canGetAnyUser) should be(true)
      Entitlement.entitlement.vend.getEntitlement(sys, resourceUser2.userId, "CanGetCustomer").isDefined should be(true)
      Entitlement.entitlement.vend.getEntitlement(sys, resourceUser2.userId, canGetAnyUser.toString).isDefined should be(false)
    }

    Scenario("v6.0.0 Add User to Group needs CanAddUserToGroupAtOneBank at SYS for a system level Group", AnswerRequest, VersionOfApi) {
      val v6Add = (baseRequest / "obp" / "v6.0.0" / "users" / resourceUser2.userId / "group-entitlements").POST <@ (user3)
      val noBank = GroupTrait.group.vend.createGroup(None, "no-bank-group", "", List("CanGetCustomer"), isEnabled = true)
        .openOrThrowException("no-bank-group")
      val refused = makePostRequest(v6Add, compact(render("group_id" -> noBank.groupId)))
      refused.code should equal(403)
      message(refused) should equal(s"$UserHasMissingRoles$canAddUserToGroupAtOneBank at $DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID")

      grant(canAddUserToGroupAtOneBank, DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, resourceUser3.userId)
      makePostRequest(v6Add, compact(render("group_id" -> noBank.groupId))).code should equal(201)
      GroupMemberships.groupIdsOfUser(resourceUser2.userId) should contain(noBank.groupId)
    }

    Scenario("v6.0.0 Group management needs each Group Role at SYS for a SYS Group, and there are no AllBanks Roles", AnswerRequest, VersionOfApi) {
      val sys = DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID
      val v6 = baseRequest / "obp" / "v6.0.0"
      val groups = v6 / "management" / "groups"
      val retired = List("CanCreateGroupAtAllBanks", "CanGetGroupsAtAllBanks", "CanUpdateGroupAtAllBanks",
        "CanDeleteGroupAtAllBanks", "CanRemoveUserFromGroupAtAllBanks", "CanGetUserGroupMembershipsAtAllBanks")
      retired.foreach(role => ApiRole.availableRoles should not contain role)
      def holder(role: ApiRole, bank: String) = grant(role, bank, resourceUser3.userId)
      val body = compact(render(("bank_id" -> sys) ~ ("group_name" -> "sys-managed") ~ ("group_description" -> "")
        ~ ("list_of_roles" -> List("CanGetCustomer")) ~ ("is_enabled" -> true)))

      When("the Role to create Groups is held only at a bank")
      holder(canCreateGroupAtOneBank, bankId)
      val refused = makePostRequest(groups.POST <@ (user3), body)
      refused.code should equal(403)
      message(refused) should equal(s"$UserHasMissingRoles$canCreateGroupAtOneBank at $sys")
      Then("holding it at SYS creates the SYS Group")
      holder(canCreateGroupAtOneBank, sys)
      val created = makePostRequest(groups.POST <@ (user3), body)
      created.code should equal(201)
      val groupId = (created.body \ "group_id").extractAs[String]
      val atBank = group("bank-managed", List("CanGetCustomer"))

      When("the Role to see Groups is held only at the bank")
      holder(canGetGroupsAtOneBank, bankId)
      makeGetRequest((groups / groupId).GET <@ (user3)).code should equal(403)
      def listed = (makeGetRequest(groups.GET <@ (user3)).body \ "groups").children.map(g => (g \ "group_id").extractAs[String])
      Then("the list with no bank_id shows the bank's Groups but not the SYS Group")
      listed should contain(atBank.groupId)
      listed should not contain groupId
      Then("holding it at SYS shows the SYS Group too")
      holder(canGetGroupsAtOneBank, sys)
      makeGetRequest((groups / groupId).GET <@ (user3)).code should equal(200)
      listed should contain(groupId)
      makeGetRequest(groups.GET <@ (user2)).code should equal(403)

      Then("updating needs the Role at SYS")
      val update = compact(render("group_description" -> "Changed."))
      makePutRequest((groups / groupId).PUT <@ (user3), update).code should equal(403)
      holder(canUpdateGroupAtOneBank, sys)
      makePutRequest((groups / groupId).PUT <@ (user3), update).code should equal(200)

      Then("seeing and removing a member needs the Roles at SYS")
      holder(canAddUserToGroupAtOneBank, sys)
      makePostRequest((v6 / "users" / resourceUser2.userId / "group-entitlements").POST <@ (user3),
        compact(render("group_id" -> groupId))).code should equal(201)
      val memberships = (v6 / "users" / resourceUser2.userId / "group-entitlements").GET <@ (user3)
      makeGetRequest(memberships).code should equal(403)
      holder(canGetUserGroupMembershipsAtOneBank, sys)
      holder(canGetUserGroupMembershipsAtOneBank, bankId)
      makeGetRequest(memberships).code should equal(200)
      val remove = (v6 / "users" / resourceUser2.userId / "group-entitlements" / groupId).DELETE <@ (user3)
      makeDeleteRequest(remove).code should equal(403)
      holder(canRemoveUserFromGroupAtOneBank, sys)
      makeDeleteRequest(remove).code should (equal(200) or equal(204))

      Then("deleting needs the Role at SYS")
      makeDeleteRequest((groups / groupId).DELETE <@ (user3)).code should equal(403)
      holder(canDeleteGroupAtOneBank, sys)
      makeDeleteRequest((groups / groupId).DELETE <@ (user3)).code should (equal(200) or equal(204))
    }
  }
}

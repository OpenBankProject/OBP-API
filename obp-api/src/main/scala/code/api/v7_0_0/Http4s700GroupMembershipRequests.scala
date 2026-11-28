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

import java.util.Date

import code.api.Constant.ApiPathZero
import code.api.util.APIUtil.{EmptyBody, Http4sRoute, ResourceDoc}
import code.api.util.ApiRole._
import code.api.util.ApiTag._
import code.api.util.ErrorMessages._
import code.api.util.http4s.Http4sRequestAttributes.EndpointHelpers
import code.api.util.{APIUtil, ApiRole, CallContext, CustomJsonFormats}
import code.api.v6_0_0.JSONFactory600.{GroupJsonV600, GroupsJsonV600}
import code.entitlement.Entitlement
import code.group.{GroupMembershipRequest, GroupMembershipRequestStatus, GroupMembershipRequests, GroupMemberships, GroupTrait}
import code.users.{Users => UserVend}
import code.util.Helper
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.common.Box
import org.http4s._
import org.http4s.dsl.io._
import org.json4s.Formats

import scala.collection.mutable.ArrayBuffer
import scala.concurrent.Future

case class PostGroupMembershipRequestJsonV700(group_id: String, business_justification: Option[String])
case class PostGroupMembershipRequestAnswerJsonV700(comment: Option[String])
case class GroupMembershipRequestJsonV700(
  group_membership_request_id: String,
  group_id: String,
  group_name: String,
  bank_id: Option[String],
  user_id: String,
  username: String,
  business_justification: String,
  status: String,
  checker_user_id: String,
  checker_comment: String,
  created: Date,
  updated: Date
)
case class GroupMembershipRequestsJsonV700(group_membership_requests: List[GroupMembershipRequestJsonV700])

/**
 * Group Membership Requests: a user asks to join a Group, and someone who may add users to that Group approves or
 * rejects the request. Approving it adds the user to the Group, which grants them the Group's Roles.
 */
object Http4s700GroupMembershipRequests {
  implicit val formats: Formats = CustomJsonFormats.formats
  private val implementedInApiVersion = ApiVersion.v7_0_0
  private val prefixPath = Root / ApiPathZero.toString / implementedInApiVersion.toString
  val resourceDocs = ArrayBuffer[ResourceDoc]()

  private val addRoles: List[ApiRole] = canAddUserToGroupAtOneBank :: canAddUserToGroupAtAllBanks :: Nil
  private val missingAddRoles = UserHasMissingRoles + addRoles.mkString(" or ")

  /** The caller may add users to a Group at `bankId` (None: a system level Group, which needs the AllBanks Role). */
  private def mayAdd(bankId: Option[String], userId: String): Boolean = bankId.filter(_.nonEmpty) match {
    case Some(b) => APIUtil.hasAtLeastOneEntitlement(b, userId, addRoles)
    case None => APIUtil.hasAtLeastOneEntitlement("", userId, canAddUserToGroupAtAllBanks :: Nil)
  }

  /** The caller may add users to at least one Group somewhere, so may see requests at all. */
  private def mayAddAnywhere(userId: String): Boolean =
    mayAdd(None, userId) ||
      Entitlement.entitlement.vend.getEntitlementsByUserId(userId).toList.flatten
        .exists(e => e.roleName == canAddUserToGroupAtOneBank.toString && e.bankId.nonEmpty)

  private def groupOf(groupId: String): Option[GroupTrait] = GroupTrait.group.vend.getGroup(groupId).toOption

  private def toJson(r: GroupMembershipRequest): GroupMembershipRequestJsonV700 = {
    val g = groupOf(r.groupId)
    GroupMembershipRequestJsonV700(
      group_membership_request_id = r.groupMembershipRequestId,
      group_id = r.groupId,
      group_name = g.map(_.groupName).getOrElse(""),
      bank_id = g.flatMap(_.bankId),
      user_id = r.userId,
      username = UserVend.users.vend.getUserByUserId(r.userId).map(_.name).getOrElse(""),
      business_justification = r.businessJustification,
      status = r.status,
      checker_user_id = r.checkerUserId,
      checker_comment = r.checkerComment,
      created = r.created,
      updated = r.updated
    )
  }

  private def found[T: Manifest](box: Box[T], message: String, failCode: Int, cc: CallContext): T =
    APIUtil.unboxFullOrFail(box, Some(cc), message, failCode)

  private val exampleRequest = GroupMembershipRequestJsonV700(
    group_membership_request_id = "b4e0352a-9a0f-4bfa-b30b-9003aa467f51",
    group_id = "group-id-123",
    group_name = "Conformator Staff",
    bank_id = Some("gh.29.uk"),
    user_id = "user-id-123",
    username = "felixsmith",
    business_justification = "I have joined the conformance team.",
    status = "INITIATED",
    checker_user_id = "",
    checker_comment = "",
    created = APIUtil.DateWithMsExampleObject,
    updated = APIUtil.DateWithMsExampleObject
  )
  private val exampleApproved = exampleRequest.copy(status = "APPROVED", checker_user_id = "user-id-456",
    checker_comment = "Welcome to the team.")
  private val exampleRejected = exampleRequest.copy(status = "REJECTED", checker_user_id = "user-id-456",
    checker_comment = "This Group is for the regulator's staff only.")

  // Route: GET /obp/v7.0.0/groups
  lazy val getGroupsToJoin: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "groups" =>
      EndpointHelpers.withUser(req) { (_, _) =>
        val bankId = req.uri.query.params.get("bank_id").map(_.trim).filter(_.nonEmpty)
        GroupTrait.group.vend.getAllGroups().map { groups =>
          val enabled = groups.toList.flatten.filter(g => g.isEnabled && bankId.forall(b => g.bankId.contains(b)))
          GroupsJsonV600(enabled.sortBy(g => (g.bankId.getOrElse(""), g.groupName)).map(g => GroupJsonV600(
            group_id = g.groupId, bank_id = g.bankId, group_name = g.groupName, group_description = g.groupDescription,
            list_of_roles = g.listOfRoles, is_enabled = g.isEnabled)))
        }
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getGroupsToJoin),
    "GET",
    "/groups",
    "Get Groups",
    s"""Get the Groups you can ask to join: every Group that is enabled, with its Roles.
       |
       |Use the group_id of a Group to ask to join it, with Create Group Membership Request. A Group with no bank_id
       |is a system level Group.
       |
       |The URL parameter bank_id is optional. With it, you get only the Groups at that bank.
       |
       |To see Groups that are not enabled, and to manage Groups, use the endpoints under /management/groups.
       |
       |${APIUtil.userAuthenticationMessage(true)}
       |""".stripMargin,
    EmptyBody,
    GroupsJsonV600(List(GroupJsonV600(
      group_id = "group-id-123", bank_id = Some("gh.29.uk"), group_name = "Conformator Staff",
      group_description = "The regulator's staff who run conformance testing.",
      list_of_roles = List("CanGetCustomer", "CanGetAccount"), is_enabled = true))),
    List($AuthenticatedUserIsRequired, UnknownError),
    List(apiTagGroup, apiTagUser),
    None,
    http4sPartialFunction = Some(getGroupsToJoin)
  )

  // Route: POST /obp/v7.0.0/my/group-membership-requests
  lazy val createGroupMembershipRequest: Http4sRoute = Http4sRoute {
    case req @ POST -> `prefixPath` / "my" / "group-membership-requests" =>
      EndpointHelpers.withUserAndBodyCreated[PostGroupMembershipRequestJsonV700, GroupMembershipRequestJsonV700](req) { (_, body, cc) =>
        // A request to join is made by the person: under a Consent, it is made for the person who gave the Consent.
        val requesterUserId = cc.onBehalfOfUserId
        for {
          g <- Future(found(GroupTrait.group.vend.getGroup(body.group_id), GroupNotFound, 404, cc))
          _ <- Helper.booleanToFuture(GroupNotEnabled, 400, Some(cc))(g.isEnabled)
          _ <- Helper.booleanToFuture(UserAlreadyInGroup, 409, Some(cc)) {
            !GroupMemberships.groupIdsOfUser(requesterUserId).contains(g.groupId)
          }
          _ <- Helper.booleanToFuture(GroupMembershipRequestAlreadyExists, 409, Some(cc)) {
            GroupMembershipRequests.initiated(g.groupId, requesterUserId).isEmpty
          }
          created <- Future(found(
            GroupMembershipRequests.create(g.groupId, requesterUserId, body.business_justification.map(_.trim).getOrElse("")),
            s"$UnknownError The Group Membership Request could not be saved.", 400, cc))
        } yield toJson(created)
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(createGroupMembershipRequest),
    "POST",
    "/my/group-membership-requests",
    "Create Group Membership Request",
    s"""Ask to join a Group.
       |
       |A Group is a named set of Roles at one bank, or at system level. When someone adds you to it, you get all of
       |its Roles. Use this endpoint to ask for that, rather than asking for each Role with an Entitlement Request.
       |
       |The request has the status INITIATED until someone who may add users to the Group answers it. They need
       |CanAddUserToGroupAtOneBank at the Group's bank, or CanAddUserToGroupAtAllBanks. If they approve it, you are
       |added to the Group. If they reject it, the request says why.
       |
       |business_justification is optional. Say why you need the Group, so whoever answers knows.
       |
       |You cannot ask to join a Group you are already in, or a Group that is not enabled. You can have only one
       |request for each Group waiting at a time.
       |
       |${APIUtil.userAuthenticationMessage(true)}
       |""".stripMargin,
    PostGroupMembershipRequestJsonV700(group_id = "group-id-123", business_justification = Some("I have joined the conformance team.")),
    exampleRequest,
    List($AuthenticatedUserIsRequired, InvalidJsonFormat, GroupNotFound, GroupNotEnabled, UserAlreadyInGroup,
      GroupMembershipRequestAlreadyExists, UnknownError),
    List(apiTagGroup, apiTagUser, apiTagEntitlement),
    None,
    http4sPartialFunction = Some(createGroupMembershipRequest)
  )

  // Route: GET /obp/v7.0.0/my/group-membership-requests
  lazy val getMyGroupMembershipRequests: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "my" / "group-membership-requests" =>
      EndpointHelpers.withUser(req) { (_, cc) =>
        Future(GroupMembershipRequestsJsonV700(GroupMembershipRequests.ofUser(cc.onBehalfOfUserId).map(toJson)))
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getMyGroupMembershipRequests),
    "GET",
    "/my/group-membership-requests",
    "Get My Group Membership Requests",
    s"""Get the requests you have made to join Groups, newest first.
       |
       |Each request has the status INITIATED while it waits for an answer, then APPROVED or REJECTED.
       |
       |checker_user_id says who answered it, and checker_comment what they said.
       |
       |${APIUtil.userAuthenticationMessage(true)}
       |""".stripMargin,
    EmptyBody,
    GroupMembershipRequestsJsonV700(List(exampleRequest)),
    List($AuthenticatedUserIsRequired, UnknownError),
    List(apiTagGroup, apiTagUser, apiTagEntitlement),
    None,
    http4sPartialFunction = Some(getMyGroupMembershipRequests)
  )

  // Route: DELETE /obp/v7.0.0/my/group-membership-requests/GROUP_MEMBERSHIP_REQUEST_ID
  lazy val deleteMyGroupMembershipRequest: Http4sRoute = Http4sRoute {
    case req @ DELETE -> `prefixPath` / "my" / "group-membership-requests" / requestId =>
      EndpointHelpers.withUserDelete(req) { (_, cc) =>
        for {
          request <- Future(found(GroupMembershipRequests.get(requestId).filter(_.userId == cc.onBehalfOfUserId),
            GroupMembershipRequestNotFound, 404, cc))
          _ <- Helper.booleanToFuture(GroupMembershipRequestNotInitiated, 400, Some(cc))(
            request.status == GroupMembershipRequestStatus.INITIATED.toString)
          _ <- Future(found(GroupMembershipRequests.withdraw(requestId), GroupMembershipRequestNotInitiated, 400, cc))
        } yield ()
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(deleteMyGroupMembershipRequest),
    "DELETE",
    "/my/group-membership-requests/GROUP_MEMBERSHIP_REQUEST_ID",
    "Delete My Group Membership Request",
    s"""Withdraw one of your requests to join a Group, while it is still waiting for an answer.
       |
       |A request that has been approved or rejected stays on record and cannot be deleted.
       |
       |${APIUtil.userAuthenticationMessage(true)}
       |""".stripMargin,
    EmptyBody,
    EmptyBody,
    List($AuthenticatedUserIsRequired, GroupMembershipRequestNotFound, GroupMembershipRequestNotInitiated, UnknownError),
    List(apiTagGroup, apiTagUser, apiTagEntitlement),
    None,
    http4sPartialFunction = Some(deleteMyGroupMembershipRequest)
  )

  private val statuses = GroupMembershipRequestStatus.values.toList.map(_.toString)

  // Route: GET /obp/v7.0.0/management/group-membership-requests
  lazy val getGroupMembershipRequests: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "management" / "group-membership-requests" =>
      EndpointHelpers.withUser(req) { (user, cc) =>
        val status = req.uri.query.params.get("status").map(_.trim.toUpperCase).filter(_.nonEmpty)
        val groupId = req.uri.query.params.get("group_id").map(_.trim).filter(_.nonEmpty)
        for {
          _ <- Helper.booleanToFuture(missingAddRoles, 403, Some(cc))(mayAddAnywhere(user.userId))
          _ <- Helper.booleanToFuture(s"$InvalidUrlParameters status must be one of ${statuses.mkString(", ")}.", 400, Some(cc))(
            status.forall(statuses.contains))
          requests <- Future(GroupMembershipRequests.all(status, groupId))
        } yield GroupMembershipRequestsJsonV700(requests.map(toJson).filter(r => mayAdd(r.bank_id, user.userId)))
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getGroupMembershipRequests),
    "GET",
    "/management/group-membership-requests",
    "Get Group Membership Requests",
    s"""Get the requests to join the Groups you may add users to, newest first.
       |
       |You see the requests for Groups at each bank where you hold CanAddUserToGroupAtOneBank. With
       |CanAddUserToGroupAtAllBanks, you see the requests for every Group.
       |
       |Both URL parameters are optional:
       |
       |* status: only the requests with this status. INITIATED means waiting for an answer, the others are APPROVED and REJECTED.
       |* group_id: only the requests for this Group.
       |
       |${APIUtil.userAuthenticationMessage(true)}
       |""".stripMargin,
    EmptyBody,
    GroupMembershipRequestsJsonV700(List(exampleRequest)),
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidUrlParameters, UnknownError),
    List(apiTagGroup, apiTagUser, apiTagEntitlement),
    None,
    http4sPartialFunction = Some(getGroupMembershipRequests)
  )

  /** The request, if the caller may answer it: it exists, its Group exists and the caller may add users to it. */
  private def answerable(requestId: String, userId: String, cc: CallContext): Future[(GroupMembershipRequest, GroupTrait)] =
    for {
      request <- Future(found(GroupMembershipRequests.get(requestId), GroupMembershipRequestNotFound, 404, cc))
      g <- Future(found(GroupTrait.group.vend.getGroup(request.groupId), GroupNotFound, 404, cc))
      _ <- Helper.booleanToFuture(missingAddRoles, 403, Some(cc))(mayAdd(g.bankId, userId))
      _ <- Helper.booleanToFuture(GroupMembershipRequestNotInitiated, 400, Some(cc))(
        request.status == GroupMembershipRequestStatus.INITIATED.toString)
      _ <- Helper.booleanToFuture(MakerCheckerSameUser, 400, Some(cc))(request.userId != userId)
    } yield (request, g)

  // Route: POST /obp/v7.0.0/management/group-membership-requests/GROUP_MEMBERSHIP_REQUEST_ID/approval
  lazy val approveGroupMembershipRequest: Http4sRoute = Http4sRoute {
    case req @ POST -> `prefixPath` / "management" / "group-membership-requests" / requestId / "approval" =>
      EndpointHelpers.withUserAndBodyCreated[PostGroupMembershipRequestAnswerJsonV700, GroupMembershipRequestJsonV700](req) { (user, body, cc) =>
        for {
          (request, g) <- answerable(requestId, user.userId, cc)
          _ <- Helper.booleanToFuture(GroupNotEnabled, 400, Some(cc))(g.isEnabled)
          // The user is added first, so a request is never recorded as approved for a user who is not in the Group.
          _ <- Future(found(GroupMemberships.addUser(g, request.userId, user.userId, approveWaitingRequest = false),
            s"$UnknownError The user could not be added to the Group.", 400, cc))
          approved <- Future(found(
            GroupMembershipRequests.answer(requestId, GroupMembershipRequestStatus.APPROVED, user.userId, body.comment.map(_.trim).getOrElse("")),
            GroupMembershipRequestNotInitiated, 400, cc))
        } yield toJson(approved)
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(approveGroupMembershipRequest),
    "POST",
    "/management/group-membership-requests/GROUP_MEMBERSHIP_REQUEST_ID/approval",
    "Approve Group Membership Request",
    s"""Approve a request to join a Group. The user who asked is added to the Group. They get each of the Group's
       |Roles that they do not hold yet, as with Grant User Membership to Group Entitlements.
       |
       |You need CanAddUserToGroupAtOneBank at the Group's bank, or CanAddUserToGroupAtAllBanks. A system level Group
       |needs CanAddUserToGroupAtAllBanks.
       |
       |Only a request with the status INITIATED can be approved, and you cannot approve your own request. The Group
       |must be enabled. comment is optional.
       |
       |${APIUtil.userAuthenticationMessage(true)}
       |""".stripMargin,
    PostGroupMembershipRequestAnswerJsonV700(comment = Some("Welcome to the team.")),
    exampleApproved,
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat, GroupMembershipRequestNotFound, GroupNotFound,
      GroupMembershipRequestNotInitiated, MakerCheckerSameUser, GroupNotEnabled, UnknownError),
    List(apiTagGroup, apiTagUser, apiTagEntitlement),
    None,
    http4sPartialFunction = Some(approveGroupMembershipRequest)
  )

  // Route: POST /obp/v7.0.0/management/group-membership-requests/GROUP_MEMBERSHIP_REQUEST_ID/rejection
  lazy val rejectGroupMembershipRequest: Http4sRoute = Http4sRoute {
    case req @ POST -> `prefixPath` / "management" / "group-membership-requests" / requestId / "rejection" =>
      EndpointHelpers.withUserAndBodyCreated[PostGroupMembershipRequestAnswerJsonV700, GroupMembershipRequestJsonV700](req) { (user, body, cc) =>
        val comment = body.comment.map(_.trim).getOrElse("")
        for {
          _ <- answerable(requestId, user.userId, cc)
          _ <- Helper.booleanToFuture(GroupMembershipRequestCommentRequired, 400, Some(cc))(comment.nonEmpty)
          rejected <- Future(found(
            GroupMembershipRequests.answer(requestId, GroupMembershipRequestStatus.REJECTED, user.userId, comment),
            GroupMembershipRequestNotInitiated, 400, cc))
        } yield toJson(rejected)
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(rejectGroupMembershipRequest),
    "POST",
    "/management/group-membership-requests/GROUP_MEMBERSHIP_REQUEST_ID/rejection",
    "Reject Group Membership Request",
    s"""Reject a request to join a Group. The user who asked is not added to it.
       |
       |You need the same Roles as to approve it: CanAddUserToGroupAtOneBank at the Group's bank, or
       |CanAddUserToGroupAtAllBanks.
       |
       |Only a request with the status INITIATED can be rejected, and you cannot reject your own request. Say why in
       |comment, because the user sees it in their requests.
       |
       |${APIUtil.userAuthenticationMessage(true)}
       |""".stripMargin,
    PostGroupMembershipRequestAnswerJsonV700(comment = Some("This Group is for the regulator's staff only.")),
    exampleRejected,
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat, GroupMembershipRequestNotFound, GroupNotFound,
      GroupMembershipRequestNotInitiated, MakerCheckerSameUser, GroupMembershipRequestCommentRequired, UnknownError),
    List(apiTagGroup, apiTagUser, apiTagEntitlement),
    None,
    http4sPartialFunction = Some(rejectGroupMembershipRequest)
  )
}

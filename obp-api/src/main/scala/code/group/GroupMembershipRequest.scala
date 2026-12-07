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
package code.group

import java.util.Date

import code.util.{MappedUUID, UUIDString}
import net.liftweb.common.{Box, Failure}
import net.liftweb.mapper._
import net.liftweb.util.Helpers.tryo

/** Where a Group Membership Request is: waiting for an answer, or answered. */
object GroupMembershipRequestStatus extends Enumeration {
  val INITIATED, APPROVED, REJECTED = Value
}

/**
 * Requests from users to join a Group.
 *
 * A user asks for a Group, and someone who may add users to that Group approves or rejects the request.
 * Answered requests are kept, so it stays on record who asked, who answered and when.
 */
object GroupMembershipRequests {

  def create(groupId: String, userId: String, businessJustification: String): Box[GroupMembershipRequest] =
    tryo {
      GroupMembershipRequest.create
        .GroupId(groupId)
        .UserId(userId)
        .BusinessJustification(businessJustification)
        .Status(GroupMembershipRequestStatus.INITIATED.toString)
        .saveMe()
    }

  def get(groupMembershipRequestId: String): Box[GroupMembershipRequest] =
    GroupMembershipRequest.find(By(GroupMembershipRequest.GroupMembershipRequestId, groupMembershipRequestId))

  /** The user's request for the Group that is still waiting for an answer, if there is one. */
  def initiated(groupId: String, userId: String): Box[GroupMembershipRequest] =
    GroupMembershipRequest.find(
      By(GroupMembershipRequest.GroupId, groupId),
      By(GroupMembershipRequest.UserId, userId),
      By(GroupMembershipRequest.Status, GroupMembershipRequestStatus.INITIATED.toString))

  /** The user's requests, newest first. */
  def ofUser(userId: String): List[GroupMembershipRequest] =
    GroupMembershipRequest.findAll(By(GroupMembershipRequest.UserId, userId), OrderBy(GroupMembershipRequest.createdAt, Descending))

  /** All requests, newest first, optionally only those with one status or for one Group. */
  def all(status: Option[String], groupId: Option[String]): List[GroupMembershipRequest] = {
    val filters: List[QueryParam[GroupMembershipRequest]] =
      status.toList.map(s => By(GroupMembershipRequest.Status, s)) ++ groupId.toList.map(g => By(GroupMembershipRequest.GroupId, g))
    GroupMembershipRequest.findAll(filters :+ OrderBy(GroupMembershipRequest.createdAt, Descending): _*)
  }

  /**
   * Answer a request that is waiting. The change is made only while the request is still INITIATED, so when two
   * people answer it at the same time, only the first answer counts and the second gets a Failure.
   */
  def answer(groupMembershipRequestId: String, status: GroupMembershipRequestStatus.Value, checkerUserId: String,
             checkerComment: String): Box[GroupMembershipRequest] =
    get(groupMembershipRequestId).flatMap { request =>
      val rows = code.bankconnectors.DoobieBusinessStatusQueries.conditionalGroupMembershipRequestStatus(
        request.id.get, GroupMembershipRequestStatus.INITIATED.toString, status.toString, checkerUserId, checkerComment)
      if (rows == 1) get(groupMembershipRequestId)
      else Failure(code.api.util.ErrorMessages.GroupMembershipRequestNotInitiated)
    }

  /** Approve the user's waiting request for the Group, if there is one: they were added to it another way. */
  def approveInitiated(groupId: String, userId: String, checkerUserId: String): Unit =
    initiated(groupId, userId).foreach(request =>
      answer(request.groupMembershipRequestId, GroupMembershipRequestStatus.APPROVED, checkerUserId, "Added to the Group."))

  /** Withdraw a waiting request. Only a request that is still INITIATED is deleted. */
  def withdraw(groupMembershipRequestId: String): Box[Boolean] =
    get(groupMembershipRequestId).flatMap { request =>
      if (request.status == GroupMembershipRequestStatus.INITIATED.toString) tryo(request.delete_!)
      else Failure(code.api.util.ErrorMessages.GroupMembershipRequestNotInitiated)
    }

  /** Delete every request for a Group, when the Group itself is deleted. */
  def deleteOfGroup(groupId: String): Box[Boolean] =
    tryo(GroupMembershipRequest.findAll(By(GroupMembershipRequest.GroupId, groupId)).forall(_.delete_!))
}

class GroupMembershipRequest extends LongKeyedMapper[GroupMembershipRequest] with IdPK with CreatedUpdated {

  def getSingleton: GroupMembershipRequest.type = GroupMembershipRequest

  object GroupMembershipRequestId extends MappedUUID(this)
  object GroupId extends UUIDString(this)
  object UserId extends UUIDString(this)
  object BusinessJustification extends MappedText(this)
  object Status extends MappedString(this, 64)
  object CheckerUserId extends MappedString(this, 255)
  object CheckerComment extends MappedText(this)

  def groupMembershipRequestId: String = GroupMembershipRequestId.get
  def groupId: String = GroupId.get
  def userId: String = UserId.get
  def businessJustification: String = Option(BusinessJustification.get).getOrElse("")
  def status: String = Status.get
  def checkerUserId: String = Option(CheckerUserId.get).getOrElse("")
  def checkerComment: String = Option(CheckerComment.get).getOrElse("")
  def created: Date = createdAt.get
  def updated: Date = updatedAt.get
}

object GroupMembershipRequest extends GroupMembershipRequest with LongKeyedMetaMapper[GroupMembershipRequest] {
  override def dbTableName = "GroupMembershipRequest"
  override def dbIndexes =
    UniqueIndex(GroupMembershipRequestId) :: Index(GroupId, UserId) :: Index(UserId) :: Index(Status) :: super.dbIndexes
}

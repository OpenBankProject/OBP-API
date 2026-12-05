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

import code.api.util.DoobieUtil
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import net.liftweb.common.{Box, Empty, Failure, Full}
import net.liftweb.util.Helpers.tryo

import java.util.Date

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
      GroupMembershipRequest.insert(groupId, userId, businessJustification,
        GroupMembershipRequestStatus.INITIATED.toString)
    }

  def get(groupMembershipRequestId: String): Box[GroupMembershipRequest] =
    GroupMembershipRequest.find(fr"WHERE groupmembershiprequestid = ${Option(groupMembershipRequestId)}")

  /** The user's request for the Group that is still waiting for an answer, if there is one. */
  def initiated(groupId: String, userId: String): Box[GroupMembershipRequest] =
    GroupMembershipRequest.find(
      fr"""WHERE groupid = ${Option(groupId)} AND userid = ${Option(userId)}
           AND status = ${Option(GroupMembershipRequestStatus.INITIATED.toString)}""")

  /** The user's requests, newest first. */
  def ofUser(userId: String): List[GroupMembershipRequest] =
    GroupMembershipRequest.findAll(fr"WHERE userid = ${Option(userId)}")

  /** All requests, newest first, optionally only those with one status or for one Group. */
  def all(status: Option[String], groupId: Option[String]): List[GroupMembershipRequest] = {
    val filters: List[Fragment] =
      status.toList.map(s => fr"status = ${Option(s)}") ++ groupId.toList.map(g => fr"groupid = ${Option(g)}")
    val where = if (filters.isEmpty) Fragment.empty else fr"WHERE" ++ filters.reduce((a, b) => a ++ fr"AND" ++ b)
    GroupMembershipRequest.findAll(where)
  }

  /**
   * Answer a request that is waiting. The change is made only while the request is still INITIATED, so when two
   * people answer it at the same time, only the first answer counts and the second gets a Failure.
   */
  def answer(groupMembershipRequestId: String, status: GroupMembershipRequestStatus.Value, checkerUserId: String,
             checkerComment: String): Box[GroupMembershipRequest] =
    get(groupMembershipRequestId).flatMap { request =>
      val rows = code.bankconnectors.DoobieBusinessStatusQueries.conditionalGroupMembershipRequestStatus(
        request.id, GroupMembershipRequestStatus.INITIATED.toString, status.toString, checkerUserId, checkerComment)
      if (rows == 1) get(groupMembershipRequestId)
      else Failure(code.api.util.ErrorMessages.GroupMembershipRequestNotInitiated)
    }

  /** Approve the user's waiting request for the Group, if there is one: they were added to it another way. */
  def approveInitiated(groupId: String, userId: String, checkerUserId: String): Unit =
    initiated(groupId, userId).foreach(request =>
      answer(request.groupMembershipRequestId, GroupMembershipRequestStatus.APPROVED, checkerUserId, "Added to the Group."))

  /**
   * Withdraw a waiting request. Only a request that is still INITIATED is deleted: the status is checked by the
   * DELETE itself, so a request answered at the same moment stays on record and the withdrawal gets a Failure.
   */
  def withdraw(groupMembershipRequestId: String): Box[Boolean] =
    get(groupMembershipRequestId).flatMap { request =>
      tryo(GroupMembershipRequest.deleteIfStatus(request.id, GroupMembershipRequestStatus.INITIATED.toString)).flatMap {
        case true => Full(true)
        case false => Failure(code.api.util.ErrorMessages.GroupMembershipRequestNotInitiated)
      }
    }

  /** Delete every request for a Group, when the Group itself is deleted. */
  def deleteOfGroup(groupId: String): Box[Boolean] =
    tryo {
      DoobieUtil.runUpdate(sql"DELETE FROM groupmembershiprequest WHERE groupid = ${Option(groupId)}".update.run)
      true
    }
}

/**
 * One row of groupmembershiprequest. Upstream declares this as a Lift Mapper entity; here it is a Doobie store
 * over the table the changelog creates (db.changelog-develop-merge-5.yaml), unique on groupmembershiprequestid.
 * The text columns read as "" when they hold nothing, as the entity's accessors did.
 */
case class GroupMembershipRequest(
  id: Long,
  groupMembershipRequestId: String,
  groupId: String,
  userId: String,
  businessJustification: String,
  status: String,
  checkerUserId: String,
  checkerComment: String,
  created: Date,
  updated: Date
)

object GroupMembershipRequest {

  private val selectColumns =
    fr"""SELECT id, groupmembershiprequestid, groupid, userid, businessjustification, status,
                checkeruserid, checkercomment, createdat, updatedat
         FROM groupmembershiprequest"""

  private type Row = (Long, Option[String], Option[String], Option[String], Option[String], Option[String],
    Option[String], Option[String], Option[java.sql.Timestamp], Option[java.sql.Timestamp])

  private def readDate(t: Option[java.sql.Timestamp]): Date = t.map(ts => new Date(ts.getTime)).orNull

  private def fromRow(r: Row): GroupMembershipRequest =
    GroupMembershipRequest(r._1, r._2.orNull, r._3.orNull, r._4.orNull, r._5.getOrElse(""), r._6.orNull,
      r._7.getOrElse(""), r._8.getOrElse(""), readDate(r._9), readDate(r._10))

  /** The rows that match, newest first (the id breaks a tie between two created in the same millisecond). */
  private[group] def findAll(condition: Fragment): List[GroupMembershipRequest] =
    DoobieUtil.runQuery((selectColumns ++ condition ++ fr"ORDER BY createdat DESC, id DESC").query[Row].to[List])
      .map(fromRow)

  private[group] def find(condition: Fragment): Box[GroupMembershipRequest] =
    findAll(condition).headOption match {
      case Some(row) => Full(row)
      case None => Empty
    }

  /** Writes a request; both dates are set to now, as Mapper's CreatedUpdated did. */
  def insert(groupId: String, userId: String, businessJustification: String, status: String): GroupMembershipRequest = {
    val requestId = java.util.UUID.randomUUID().toString
    val now = new java.sql.Timestamp(System.currentTimeMillis())
    DoobieUtil.runUpdate(
      sql"""INSERT INTO groupmembershiprequest
            (groupmembershiprequestid, groupid, userid, businessjustification, status, createdat, updatedat)
            VALUES ($requestId, ${Option(groupId)}, ${Option(userId)}, ${Option(businessJustification)},
                    ${Option(status)}, $now, $now)""".update.run)
    find(fr"WHERE groupmembershiprequestid = $requestId").openOrThrowException("the request was just inserted")
  }

  def delete(id: Long): Boolean =
    DoobieUtil.runUpdate(sql"DELETE FROM groupmembershiprequest WHERE id = $id".update.run) > 0

  /** Deletes the request only while it has this status. */
  def deleteIfStatus(id: Long, status: String): Boolean =
    DoobieUtil.runUpdate(sql"DELETE FROM groupmembershiprequest WHERE id = $id AND status = $status".update.run) > 0

  def deleteAll(): Unit = {
    DoobieUtil.runUpdate(sql"DELETE FROM groupmembershiprequest".update.run)
    ()
  }
}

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

import code.api.Constant
import code.api.Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID
import code.api.util.{APIUtil, ApiRole}
import code.entitlement.{Entitlement, EntitlementProvider}
import code.util.UUIDString
import net.liftweb.common.{Box, Full}
import net.liftweb.mapper._
import net.liftweb.util.Helpers.tryo

/**
 * Who is in which Group.
 *
 * A Group grants its Roles as ordinary Entitlements, each tagged with the Group's id, and an
 * Entitlement is unique per (bank id, user, Role). So when two Groups share a Role, the user holds
 * it once, tagged with whichever Group granted it first, and a Group whose Roles the user already
 * held leaves no Entitlement behind at all. The Entitlements therefore cannot say reliably who is in
 * a Group. This table does: a row is written when a user is added to a Group and removed when they
 * are taken out of it. Entitlements stay the only thing a Role check reads.
 *
 * Rows only exist for users added since the table was introduced, so every question here also
 * counts the Group ids found on the user's Entitlements (the way membership was worked out before).
 */
object GroupMemberships {

  private def entitlements: EntitlementProvider = Entitlement.entitlement.vend

  def addMembership(groupId: String, userId: String, createdByUserId: Option[String]): Box[GroupMembership] =
    GroupMembership.find(By(GroupMembership.GroupId, groupId), By(GroupMembership.UserId, userId)) match {
      case Full(existing) => Full(existing)
      case _ =>
        tryo {
          GroupMembership.create
            .GroupId(groupId)
            .UserId(userId)
            .CreatedByUserId(createdByUserId.getOrElse(""))
            .saveMe()
        }
    }

  /** The space a Group belongs to: its bank, or SYS, the system space, for a Group with no bank id. */
  def spaceOf(groupBankId: Option[String]): String = groupBankId.filter(_.nonEmpty).getOrElse(DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID)

  /**
   * Whether the user holds one of the Group Roles, such as CanGetGroupsAtOneBank, at a Group's space. For a system
   * level Group, that is SYS. There are deliberately no Group Roles that cover the Groups at every bank.
   */
  def holdsAtSpace(groupBankId: Option[String], userId: String, role: ApiRole): Boolean =
    APIUtil.hasAtLeastOneEntitlement(spaceOf(groupBankId), userId, role :: Nil)

  /** Whether the user holds one of the Group Roles at some space, so may see the Groups of at least one. */
  def holdsAtSomeSpace(userId: String, role: ApiRole): Boolean =
    APIUtil.holdsVirtualRole(userId, role) ||
      code.entitlement.Entitlement.entitlement.vend.getEntitlementsByUserId(userId).toList.flatten
        .exists(e => e.roleName == role.toString && e.bankId.nonEmpty)

  /** What a user who does not hold a Group Role at a Group's space is told. */
  def missingRoleAtSpace(groupBankId: Option[String], role: ApiRole): String =
    s"${code.api.util.ErrorMessages.UserHasMissingRoles}$role at ${spaceOf(groupBankId)}"

  /** Whether the user may add users to a Group: they hold CanAddUserToGroupAtOneBank at the Group's space. */
  def mayAddUsers(groupBankId: Option[String], userId: String): Boolean =
    holdsAtSpace(groupBankId, userId, ApiRole.canAddUserToGroupAtOneBank)

  /** What a user who may not add users to a Group is told. */
  def missingAddRole(groupBankId: Option[String]): String =
    missingRoleAtSpace(groupBankId, ApiRole.canAddUserToGroupAtOneBank)

  /**
   * The bank id a Group grants one of its Roles at. That is the Group's bank id, with one exception: a Group in SYS
   * grants a system Role, such as CanGetAnyUser, at the empty bank id, because that is where a system Role is read.
   * Its other Roles, such as those of the system space's Dynamic Entities, are granted at SYS.
   */
  def grantBankId(group: GroupTrait, roleName: String): String = group.bankId.filter(_.nonEmpty) match {
    case Some(DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID) if !requiresBankId(roleName) => ""
    case Some(bankId) => bankId
    case None => ""
  }

  /** Whether a Role is held at a bank id. A name that is no longer a Role is treated as one that is. */
  private def requiresBankId(roleName: String): Boolean = tryo(ApiRole.valueOf(roleName).requiresBankId).openOr(true)

  /**
   * Add a user to a Group. This records the membership, and grants each of the Group's Roles that the user does not
   * hold yet at the Group's bank id. If the user asked to join the Group and is still waiting, the request is
   * approved, unless `approveWaitingRequest` is false: Approve Group Membership Request answers it itself, with the
   * approver's comment. Returns the Roles granted, and the Roles skipped because the user held them already.
   */
  def addUser(group: GroupTrait, userId: String, grantedByUserId: String,
              approveWaitingRequest: Boolean = true): Box[(List[String], List[String])] =
    addMembership(group.groupId, userId, Some(grantedByUserId)).map { _ =>
      val held = entitlements.getEntitlementsByUserId(userId).toList.flatten.map(e => (e.bankId, e.roleName)).toSet
      val (skipped, granted) = group.listOfRoles.distinct.partition(role => held.contains((grantBankId(group, role), role)))
      granted.foreach(role => entitlements.addEntitlement(
        grantBankId(group, role), userId, role, Constant.group_membership, Some(grantedByUserId), Some(group.groupId)))
      if (approveWaitingRequest) GroupMembershipRequests.approveInitiated(group.groupId, userId, grantedByUserId)
      (granted, skipped)
    }

  def removeMembership(groupId: String, userId: String): Box[Boolean] =
    tryo {
      GroupMembership.findAll(By(GroupMembership.GroupId, groupId), By(GroupMembership.UserId, userId))
        .forall(_.delete_!)
    }

  def removeMembershipsOfGroup(groupId: String): Box[Boolean] =
    tryo {
      GroupMembership.findAll(By(GroupMembership.GroupId, groupId)).forall(_.delete_!)
    }

  /** The ids of the Groups the user is in: membership rows, plus the Group ids on their Entitlements. */
  def groupIdsOfUser(userId: String): List[String] = {
    val rows = GroupMembership.findAll(By(GroupMembership.UserId, userId)).map(_.GroupId.get)
    val tagged = entitlements.getEntitlementsByUserId(userId).toList.flatten.flatMap(_.groupId)
    (rows ++ tagged).distinct
  }

  /** The user ids of a Group's members: membership rows, plus the users holding an Entitlement it granted. */
  def userIdsOfGroup(groupId: String, groupEntitlements: List[Entitlement]): List[String] = {
    val rows = GroupMembership.findAll(By(GroupMembership.GroupId, groupId)).map(_.UserId.get)
    (rows ++ groupEntitlements.map(_.userId)).distinct
  }

  /**
   * Another Group the user is in that grants `roleName` at `bankId`, other than `excludeGroupId`.
   * An Entitlement a Group granted is moved to such a Group, rather than deleted, when the first
   * Group stops granting the Role to this user.
   */
  def otherGroupGranting(userId: String, bankId: String, roleName: String, excludeGroupId: String): Option[GroupTrait] =
    groupIdsOfUser(userId).iterator
      .filterNot(_ == excludeGroupId)
      .flatMap(gid => GroupTrait.group.vend.getGroup(gid).toOption)
      // a disabled Group grants nothing
      .find(g => g.isEnabled && g.listOfRoles.contains(roleName) && grantBankId(g, roleName) == bankId)
}

class GroupMembership extends LongKeyedMapper[GroupMembership] with IdPK with CreatedUpdated {

  def getSingleton: GroupMembership.type = GroupMembership

  object GroupId extends UUIDString(this)
  object UserId extends UUIDString(this)
  object CreatedByUserId extends UUIDString(this) {
    override def defaultValue = ""
  }
}

object GroupMembership extends GroupMembership with LongKeyedMetaMapper[GroupMembership] {
  override def dbTableName = "GroupMembership"
  override def dbIndexes = UniqueIndex(GroupId, UserId) :: Index(UserId) :: super.dbIndexes
}

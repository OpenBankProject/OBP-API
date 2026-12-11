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

package code.entitlement

import code.api.Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID
import code.api.dynamic.entity.helper.{DynamicEntityInfo, DynamicEntitySpace}
import code.api.util.ApiRole.{
  CanCreateEntitlementAtAnyBank,
  CanCreateEntitlementAtOneBank
}
import code.api.util.{ErrorMessages, NotificationUtil}
import code.util.Helper.MdcLoggable
import code.util.{MappedUUID, UUIDString}
import net.liftweb.common.{Box, Failure, Full}
import net.liftweb.mapper._
import net.liftweb.util.Helpers.tryo

import scala.concurrent.Future
import com.openbankproject.commons.ExecutionContext.Implicits.global
import net.liftweb.common

object MappedEntitlementsProvider extends EntitlementProvider with MdcLoggable {
  override def getEntitlement(
      bankId: String,
      userId: String,
      roleName: String
  ): Box[MappedEntitlement] = {
    // Return a Box so we can handle errors later.
    MappedEntitlement.find(
      By(MappedEntitlement.mBankId, bankId),
      By(MappedEntitlement.mUserId, userId),
      By(MappedEntitlement.mRoleName, roleName)
    )
  }

  override def getEntitlementById(entitlementId: String): Box[Entitlement] = {
    // Return a Box so we can handle errors later.
    MappedEntitlement.find(
      By(MappedEntitlement.mEntitlementId, entitlementId)
    )
  }

  override def getEntitlementsByUserId(
      userId: String
  ): Box[List[Entitlement]] = {
    // Return a Box so we can handle errors later.
    Some(
      MappedEntitlement.findAll(
        By(MappedEntitlement.mUserId, userId),
        OrderBy(MappedEntitlement.updatedAt, Descending)
      )
    )
  }
  override def getEntitlementsByUserIdFuture(
      userId: String
  ): Future[Box[List[Entitlement]]] = {
    // Return a Box so we can handle errors later.
    Future {
      getEntitlementsByUserId(userId)
    }
  }

  override def getEntitlementsByBankId(
      bankId: String
  ): Future[Box[List[Entitlement]]] = {
    // Return a Box so we can handle errors later.
    Future {
      Some(
        MappedEntitlement.findAll(
          By(MappedEntitlement.mBankId, bankId),
          OrderBy(MappedEntitlement.mUserId, Descending)
        )
      )
    }
  }

  override def getEntitlements(): Box[List[MappedEntitlement]] = {
    // Return a Box so we can handle errors later.
    Some(
      MappedEntitlement.findAll(
        OrderBy(MappedEntitlement.updatedAt, Descending)
      )
    )
  }

  override def getEntitlementsByRole(
      roleName: String
  ): Box[List[MappedEntitlement]] = {
    // Return a Box so we can handle errors later.
    Some(
      MappedEntitlement.findAll(
        By(MappedEntitlement.mRoleName, roleName),
        OrderBy(MappedEntitlement.updatedAt, Descending)
      )
    )
  }

  override def getEntitlementsFuture(): Future[Box[List[Entitlement]]] = {
    Future {
      getEntitlements()
    }
  }

  override def getEntitlementsByRoleFuture(
      roleName: String
  ): Future[Box[List[Entitlement]]] = {
    Future {
      if (roleName == null || roleName.isEmpty) {
        getEntitlements()
      } else {
        getEntitlementsByRole(roleName)
      }
    }
  }

  override def getEntitlementsByGroupId(
      groupId: String
  ): Future[Box[List[Entitlement]]] = {
    Future {
      Some(
        MappedEntitlement.findAll(
          By(MappedEntitlement.mGroupId, groupId),
          OrderBy(MappedEntitlement.updatedAt, Descending)
        )
      )
    }
  }

  override def deleteEntitlement(
      entitlement: Box[Entitlement]
  ): Box[Boolean] = {
    // Return a Box so we can handle errors later.
    for {
      findEntitlement <- entitlement
      bankId <- Some(findEntitlement.bankId)
      userId <- Some(findEntitlement.userId)
      roleName <- Some(findEntitlement.roleName)
      foundEntitlement <- MappedEntitlement.find(
        By(MappedEntitlement.mBankId, bankId),
        By(MappedEntitlement.mUserId, userId),
        By(MappedEntitlement.mRoleName, roleName)
      )
    } yield {
      MappedEntitlement.delete_!(foundEntitlement)
    }
  }

  override def setEntitlementGroupId(entitlementId: String, groupId: String): Box[Entitlement] =
    MappedEntitlement.find(By(MappedEntitlement.mEntitlementId, entitlementId)).flatMap { e =>
      tryo(e.mGroupId(groupId).saveMe())
    }

  override def deleteDynamicEntityEntitlement(
      entityName: String,
      bankId: Option[String],
      fieldRoleNames: List[String]
  ): Box[Boolean] = {
    // the entity's own field Roles go with its record Roles
    val roleNames = DynamicEntityInfo.roleNames(entityName, bankId) ++ fieldRoleNames
    // A Role name carries no bank (CanGetDynamicEntityRecord_country), so the same names serve an
    // entity of this name in every space: deleting by name alone would take every bank's grants with
    // it. Only the grants of the deleted entity's space go: its bank id, or for the system space SYS
    // and the empty bank id older grants were written at.
    val bankIds = DynamicEntitySpace.bankIdOrNoneForSystem(bankId.getOrElse("")) match {
      case Some(bank) => List(bank)
      case None => List(DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, "")
    }
    Box.tryo {
      MappedEntitlement.bulkDelete_!!(
        ByList(MappedEntitlement.mRoleName, roleNames),
        ByList(MappedEntitlement.mBankId, bankIds)
      )
    }
  }

  override def deleteEntitlements(entityNames: List[String], bankId: String): Box[Boolean] = {
    // only the grants at this bank, "" being the system level
    Box.tryo {
      MappedEntitlement.bulkDelete_!!(
        ByList(MappedEntitlement.mRoleName, entityNames),
        By(MappedEntitlement.mBankId, bankId)
      )
    }
  }

  override def addEntitlement(
      bankId: String,
      userId: String,
      roleName: String,
      createdByProcess: String = "manual",
      grantedByUserId: Option[String] = None,
      groupId: Option[String] = None
  ): Box[Entitlement] = {
    // grantedByUserId is audit metadata, stored as-is: authorization is the
    // calling endpoint's responsibility. (Until 2026-08-09 an unused
    // grantorUserId parameter gated on the grantor's granting roles here —
    // no caller ever passed it, and the check ignored super admins, whose
    // granting rights are virtual and have no rows to find.)

    // On-behalf-of guard: a consent user (its ResourceUser row carries CreatedByConsentId) must
    // not accumulate durable roles — they strand when the consent dies, invisible to the
    // on-behalf-of user's next consent (see the simon.bank creator-grant incident, 2026-08-31).
    // The attribution policy (code.users.UserReference) decides: the consent engine copying the
    // consent's own scope tags itself Constant.consent_user and keeps the consent user
    // (ConsentEntitlementUser); every other grant is written to the on-behalf-of user
    // (EntitlementUser). The resolver logs the redirect. ON_BEHALF_OF_USER_ID_PLAN.md.
    val ref =
      if (createdByProcess == code.api.Constant.consent_user) code.users.UserReference.Entitlement_UserId_ConsentScope
      else code.users.UserReference.Entitlement_UserId
    val targetUserId = code.users.Users.users.vend.attributedUserId(userId, ref) match {
      case Full(id) => id
      case f: Failure => return f
      case _ => return Failure(s"addEntitlement: could not attribute user $userId")
    }
    if (targetUserId != userId)
      logger.warn(s"addEntitlement: role '$roleName' (bankId '$bankId', createdByProcess '$createdByProcess') requested for consent user $userId is granted to its on-behalf-of user $targetUserId")

    // If the user already holds this Role at this bank id, return that grant. Look first rather
    // than insert and catch the error: on PostgreSQL a failed INSERT aborts the whole request
    // transaction, so nothing after it (not even a SELECT) can run. Creating a dynamic entity
    // whose Record Roles the creator still held from an earlier grant failed that way with
    // "current transaction is aborted" (2026-11-11).
    val existing = MappedEntitlement.find(
      By(MappedEntitlement.mBankId, bankId),
      By(MappedEntitlement.mUserId, targetUserId),
      By(MappedEntitlement.mRoleName, roleName)
    )
    if (existing.isDefined) {
      logger.info(s"addEntitlement: user $targetUserId already holds role '$roleName' at bankId '$bankId', so the existing grant is kept")
      return existing
    }

    val entitlement = MappedEntitlement.create
      .mBankId(bankId)
      .mUserId(targetUserId)
      .mRoleName(roleName)
      .mCreatedByProcess(createdByProcess)
    grantedByUserId.foreach(g => entitlement.mGrantedByUserId(g))
    groupId.foreach(gid => entitlement.mGroupId(gid))
    tryo(entitlement.saveMe()) match {
      case Full(saved) =>
        NotificationUtil.sendEmailRegardingAssignedRole(targetUserId, saved)
        Full(saved)
      case f: Failure =>
        // Most likely the same grant was made at the same moment by another request
        // (UniqueIndex(mBankId, mUserId, mRoleName)). Log it and return the failure: on
        // PostgreSQL this request's transaction is now aborted, so it can't look the row up.
        logger.error(s"addEntitlement: could not grant role '$roleName' at bankId '$bankId' to user $targetUserId: ${f.messageChain}", f.exception.openOr(null))
        f
      case other => other
    }
  }
}

class MappedEntitlement
    extends Entitlement
    with LongKeyedMapper[MappedEntitlement]
    with IdPK
    with CreatedUpdated {

  def getSingleton: MappedEntitlement.type = MappedEntitlement

  object mEntitlementId extends MappedUUID(this)
  object mBankId extends UUIDString(this)
  object mUserId extends UUIDString(this)
  object mRoleName extends MappedString(this, 255)
  object mCreatedByProcess extends MappedString(this, 255)

  object mGroupId extends MappedString(this, 255) {
    override def dbColumnName = "group_id"
    override def defaultValue = ""
  }

  // The legacy "process" DB column (a duplicate of createdByProcess written only by the
  // Groups feature) is no longer mapped: group rows are identified by group_id, and
  // provenance lives in createdByProcess. The column itself can be dropped from the DB
  // whenever convenient.

  object entitlement_request_id extends MappedUUID(this) {
    override def dbColumnName = "entitlement_request_id"
    override def defaultValue: Null = null
  }

  object mGrantedByUserId extends UUIDString(this) {
    override def dbColumnName = "granted_by_user_id"
    override def defaultValue = ""
  }

  override def entitlementId: String = mEntitlementId.get.toString
  override def bankId: String = mBankId.get
  override def userId: String = mUserId.get
  override def roleName: String = mRoleName.get
  override def createdByProcess: String =
    if (mCreatedByProcess.get == null || mCreatedByProcess.get.isEmpty) "manual"
    else mCreatedByProcess.get
  override def groupId: Option[String] = {
    val gid = mGroupId.get
    if (gid == null || gid.isEmpty) None else Some(gid)
  }
  override def grantedByUserId: Option[String] = {
    val g = mGrantedByUserId.get
    if (g == null || g.isEmpty) None else Some(g)
  }
  override def entitlementRequestId: Option[String] = {
    // The column defaults to null (only request-born grants set it).
    Option(entitlement_request_id.get)
      .map(_.toString)
      .filter(uuid => uuid.nonEmpty && uuid != "00000000-0000-0000-0000-000000000000")
  }
}

object MappedEntitlement
    extends MappedEntitlement
    with LongKeyedMetaMapper[MappedEntitlement] {
  override def dbIndexes = UniqueIndex(mEntitlementId) :: UniqueIndex(mBankId, mUserId, mRoleName) :: super.dbIndexes
}

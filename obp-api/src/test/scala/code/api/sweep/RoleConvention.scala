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

package code.api.sweep

import code.api.util.APIUtil.ResourceDoc
import code.api.util.ApiRole

/**
 * The rule that each management endpoint asks for its own kind of Role, written once so that
 * RoleConventionTest only applies it to the catalog.
 *
 * The roles in a ResourceDoc are alternatives: holding any one of them lets the caller in. So a
 * DELETE endpoint is only as strict as the weakest role in its list, and every role in that list
 * has to be a delete Role, not just one of them.
 *
 * The convention is that each management endpoint needs its own Role for each action, and a read
 * Role never lets a caller change data. So POST, PUT and PATCH endpoints must not accept a read
 * Role either. The exception lists must stay short because every entry is an endpoint this check
 * no longer protects, where the same careless edit could reach a release unnoticed.
 */
object RoleConvention {

  /** The role's simple class name, e.g. CanDeleteIpPenalty (ApiRole.toString gives exactly this). */
  def roleName(role: ApiRole): String = role.toString

  private val readPrefixes = List("CanGet", "CanRead", "CanSearch", "CanSee")
  private val deletePrefixes = List("CanDelete", "CanRemove", "CanRevoke")

  def isReadRole(name: String): Boolean = readPrefixes.exists(name.startsWith)

  def isDeleteRole(name: String): Boolean = deletePrefixes.exists(name.startsWith)

  /** One sentence per role on a DELETE endpoint that would let a non-deleter delete. */
  def deleteViolations(doc: ResourceDoc): List[String] =
    if (doc.requestVerb != "DELETE") Nil
    else doc.roles.getOrElse(Nil).map(roleName).filterNot(isDeleteRole).map { name =>
      s"${doc.operationId} (DELETE ${doc.requestUrl}) accepts $name, which is not a delete Role, " +
        s"so a user who holds only $name could delete."
    }

  private val writeVerbs = Set("POST", "PUT", "PATCH")

  /** One sentence per read Role on a POST, PUT or PATCH endpoint, which would let a reader write. */
  def writeViolations(doc: ResourceDoc): List[String] =
    if (!writeVerbs.contains(doc.requestVerb)) Nil
    else doc.roles.getOrElse(Nil).map(roleName).filter(isReadRole).map { name =>
      s"${doc.operationId} (${doc.requestVerb} ${doc.requestUrl}) accepts $name, which is a read " +
        s"Role, so a user who may only read could change data through this endpoint."
    }

  /**
   * Delete endpoints allowed to accept a Role that is not a delete Role, from operationId to the
   * reason. Keep this short: each entry is a place the rule does not protect.
   */
  val allowedExceptions: Map[String, String] = Map(
    "OBPv7.0.0-deleteAmqpBankBroker" ->
      "CanConfigureAmqpBankBroker is the one Role for setting up and removing a bank's broker.",
    "OBPv7.0.0-deleteRetentionPolicy" ->
      "CanManageRetentionPolicy is the one Role for creating, changing and deleting policies.",
    "OBPv7.0.0-deleteRetentionHold" ->
      "CanManageRetentionHold is the one Role for placing and lifting a retention hold.",
    "OBPv6.0.0-cleanupOrphanedDynamicEntityRecords" ->
      "CanCleanupOrphanedDynamicEntityRecords exists only for this clean-up, so it is the delete Role.",
    "OBPv6.0.0-deleteFeaturedApiCollection" ->
      "CanManageFeaturedApiCollections is the one Role for adding and removing featured collections."
  )

  /**
   * POST, PUT and PATCH endpoints allowed to accept a read Role, from operationId to the reason.
   * Meant for endpoints that only read, such as a search sent as a body. Name each one, never a
   * URL pattern, so that a new endpoint is checked by default.
   */
  val allowedReadRolesOnWrite: Map[String, String] = Map(
    "OBPv6.0.0-getCustomerByCustomerNumber" ->
      "It only looks up a customer, and takes the customer number in the body to keep it out of URLs.",
    "OBPv6.0.0-getCustomersByLegalName" ->
      "It only looks up customers, and takes the legal name in the body to keep it out of URLs.",
    "OBPv5.0.0-getCustomerOverview" ->
      "It only reads a customer's overview, and takes the customer number in the body.",
    "OBPv5.0.0-getCustomerOverviewFlat" ->
      "It only reads a customer's flat overview, and takes the customer number in the body.",
    "OBPv4.0.0-getCustomersByCustomerPhoneNumber" ->
      "It only searches customers, and takes the phone number in the body to keep it out of URLs.",
    "OBPv3.0.0-dataWarehouseSearch" ->
      "It only runs a search on the data warehouse, sent as a query in the body.",
    "OBPv3.0.0-dataWarehouseStatistics" ->
      "It only reads statistics from the data warehouse, sent as a query in the body."
  )
}

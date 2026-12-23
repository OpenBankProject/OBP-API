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

package code.regulatedentities

import code.api.util.APIUtil
import code.api.util.ErrorMessages.RegulatedEntityIsNotActive
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.model.RegulatedEntityTrait

/**
 * The status of a Regulated Entity, held in its ENTITY_STATUS attribute.
 *
 * A regulator can suspend or revoke a participant without deleting it, so its history is kept.
 * The status is an ordinary attribute, so an Adapter-fed register can supply it through the
 * getRegulatedEntities connector message with no change to the connector contract.
 *
 * The status is only checked when the prop regulated_entities.check_status is true. It is false by
 * default, and then nothing is refused. An entity with no ENTITY_STATUS attribute counts as active.
 */
object RegulatedEntityStatus extends MdcLoggable {

  val AttributeName = "ENTITY_STATUS"

  val Applicant = "applicant"
  val Active = "active"
  val Suspended = "suspended"
  val Revoked = "revoked"

  val knownStatuses: List[String] = List(Applicant, Active, Suspended, Revoked)

  // Read on each call so that switching the prop needs no restart of this object
  def checkStatusEnabled: Boolean =
    APIUtil.getPropsAsBoolValue("regulated_entities.check_status", defaultValue = false)

  def statusOf(entity: RegulatedEntityTrait): Option[String] =
    entity.attributes.getOrElse(Nil).collectFirst {
      case a if a.name.trim.equalsIgnoreCase(AttributeName) => a.value.trim
    }

  /**
   * Says why an entity must be refused, or None when it may be used.
   *
   * @param checkStatus whether the status is checked; the prop regulated_entities.check_status by default
   * @return the error message, which names the status, or None
   */
  def refusal(entity: RegulatedEntityTrait, checkStatus: Boolean = checkStatusEnabled): Option[String] = {
    if (!checkStatus) None
    else statusOf(entity) match {
      // An entity with no status was registered before statuses existed, so it stays usable
      case None => None
      case Some(status) if status.equalsIgnoreCase(Active) => None
      case Some(status) =>
        // A value outside the four is a register error, so it is refused and logged
        if (!knownStatuses.contains(status.toLowerCase)) {
          logger.error(s"Regulated entity '${entity.entityName}' (Code: ${entity.entityCode}) has the $AttributeName '$status', " +
            s"which is not one of ${knownStatuses.mkString(", ")}. It is treated as not active.")
        }
        Some(s"$RegulatedEntityIsNotActive The entity '${entity.entityName}' (Code: ${entity.entityCode}) has the status '$status'.")
    }
  }
}

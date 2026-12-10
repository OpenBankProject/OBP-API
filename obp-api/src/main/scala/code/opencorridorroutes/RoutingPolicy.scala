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

package code.opencorridorroutes

import net.liftweb.mapper._
import org.json4s._
import org.json4s.native.Serialization

import java.util.Date

/**
 * A sending bank's routing policy: which hubs it lets OBP-API send its Open Corridor payments through, and which
 * countries and OBP instances those payments must not go to.
 *
 * A payment to a bank that is not a member of this OBP instance goes through a member that has an onward route to
 * it: a hub. OBP-API chooses the hub, but only among those the sending bank has approved here, so a new hub cannot
 * carry a bank's payments until the bank approves it. A bank with no policy, or with no approved hubs, cannot pay
 * through hubs at all. Each bank has at most one policy, and each update replaces it whole.
 */
class OpenCorridorRoutingPolicy extends LongKeyedMapper[OpenCorridorRoutingPolicy] with IdPK {
  def getSingleton: OpenCorridorRoutingPolicy.type = OpenCorridorRoutingPolicy

  /** The sending bank the policy belongs to. */
  object BankId extends MappedString(this, 255) {
    override def dbColumnName = "bank_id"
  }
  /** The approved hubs, in the bank's order of preference, as a JSON list of scheme and address pairs. */
  object ApprovedHubs extends MappedText(this) {
    override def dbColumnName = "approved_hubs"
  }
  /** The ISO 3166 alpha-2 countries payments must not go to, comma separated. */
  object ExcludedCountries extends MappedText(this) {
    override def dbColumnName = "excluded_countries"
  }
  /** The OBP instances payments must not go to, named by host, comma separated. */
  object ExcludedObpHosts extends MappedText(this) {
    override def dbColumnName = "excluded_obp_hosts"
  }
  /** When the policy was last replaced. */
  object UpdatedAt extends MappedDateTime(this) {
    override def dbColumnName = "updated_at"
  }
  /** The user who last replaced the policy. */
  object UpdatedByUserId extends MappedString(this, 255) {
    override def dbColumnName = "updated_by_user_id"
  }
}

object OpenCorridorRoutingPolicy extends OpenCorridorRoutingPolicy with LongKeyedMetaMapper[OpenCorridorRoutingPolicy] {
  override def dbTableName = "OpenCorridorRoutingPolicy"
  override def dbIndexes = UniqueIndex(BankId) :: super.dbIndexes
}

/** One hub a bank approves, named by one of its routings, for example BIC BANKBGB2. */
case class ApprovedHubRouting(scheme: String, address: String)

/** A bank's routing policy as it is read. */
case class RoutingPolicyView(
  bankId: String,
  approvedHubs: List[ApprovedHubRouting],
  excludedCountries: List[String],
  excludedObpHosts: List[String],
  updatedAt: Option[Date],
  updatedByUserId: String
)

object RoutingPolicies {

  private implicit val formats: Formats = Serialization.formats(NoTypeHints)

  /** The policy of a bank that has never set one: no hubs approved, so it cannot pay through hubs. */
  def emptyFor(bankId: String): RoutingPolicyView =
    RoutingPolicyView(bankId, Nil, Nil, Nil, None, "")

  /** The bank's policy, or the empty policy when it has none. */
  def forBank(bankId: String): RoutingPolicyView =
    OpenCorridorRoutingPolicy.find(By(OpenCorridorRoutingPolicy.BankId, bankId)).map(toView).openOr(emptyFor(bankId))

  /** Replace the bank's whole policy. */
  def replaceForBank(
    bankId: String,
    approvedHubs: List[ApprovedHubRouting],
    excludedCountries: List[String],
    excludedObpHosts: List[String],
    updatedByUserId: String
  ): RoutingPolicyView = {
    // The bank's row is updated in place when it has one, so the unique index on bank_id is never broken.
    val row = OpenCorridorRoutingPolicy.find(By(OpenCorridorRoutingPolicy.BankId, bankId))
      .openOr(OpenCorridorRoutingPolicy.create.BankId(bankId))
    row
      .ApprovedHubs(Serialization.write(approvedHubs))
      .ExcludedCountries(excludedCountries.mkString(","))
      .ExcludedObpHosts(excludedObpHosts.mkString(","))
      .UpdatedAt(new Date())
      .UpdatedByUserId(updatedByUserId)
      .saveMe()
    forBank(bankId)
  }

  private def commaList(stored: String): List[String] =
    Option(stored).map(_.split(",").toList.map(_.trim).filter(_.nonEmpty)).getOrElse(Nil)

  private def toView(row: OpenCorridorRoutingPolicy): RoutingPolicyView =
    RoutingPolicyView(
      bankId = row.BankId.get,
      approvedHubs = scala.util.Try(Serialization.read[List[ApprovedHubRouting]](row.ApprovedHubs.get)).getOrElse(Nil),
      excludedCountries = commaList(row.ExcludedCountries.get),
      excludedObpHosts = commaList(row.ExcludedObpHosts.get),
      updatedAt = Option(row.UpdatedAt.get),
      updatedByUserId = row.UpdatedByUserId.get
    )
}

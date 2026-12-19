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

import code.api.util.DoobieUtil
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import cats.syntax.all._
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
 *
 * One row of opencorridorroutingpolicy. Upstream declares this as a Lift Mapper entity; here it is a Doobie store
 * over the table the changelog creates (db.changelog-develop-merge-5.yaml), unique on bank_id. The hubs are a JSON
 * list of scheme and address pairs, and the countries and hosts are comma separated.
 */
case class OpenCorridorRoutingPolicy(
  id: Long,
  bankId: String,
  approvedHubs: String,
  excludedCountries: String,
  excludedObpHosts: String,
  updatedAt: Option[Date],
  updatedByUserId: String
)

object OpenCorridorRoutingPolicy {

  private val selectColumns =
    fr"""SELECT id, bank_id, approved_hubs, excluded_countries, excluded_obp_hosts, updated_at, updated_by_user_id
         FROM opencorridorroutingpolicy"""

  private type Row = (Long, Option[String], Option[String], Option[String], Option[String],
    Option[java.sql.Timestamp], Option[String])

  private def fromRow(r: Row): OpenCorridorRoutingPolicy =
    OpenCorridorRoutingPolicy(r._1, r._2.orNull, r._3.orNull, r._4.orNull, r._5.orNull,
      r._6.map(t => new Date(t.getTime)), r._7.orNull)

  def find(bankId: String): Option[OpenCorridorRoutingPolicy] =
    DoobieUtil.runQuery((selectColumns ++ fr"WHERE bank_id = ${Option(bankId)}").query[Row].to[List])
      .map(fromRow).headOption

  /**
   * Replace the bank's policy. The bank's row is updated in place when it has one, so the unique index on bank_id
   * is never broken.
   */
  def save(bankId: String, approvedHubs: String, excludedCountries: String, excludedObpHosts: String,
           updatedAt: Date, updatedByUserId: String): Unit =
    DoobieUtil.runUpdate(saveProgram(bankId, approvedHubs, excludedCountries, excludedObpHosts, updatedAt,
      updatedByUserId))

  private[opencorridorroutes] def saveProgram(bankId: String, approvedHubs: String, excludedCountries: String,
                                              excludedObpHosts: String, updatedAt: Date,
                                              updatedByUserId: String,
                                              mySql: Boolean = code.api.util.DBUtil.isMySql): ConnectionIO[Unit] = {
    val at = new java.sql.Timestamp(updatedAt.getTime)
    val update: ConnectionIO[Int] =
      sql"""UPDATE opencorridorroutingpolicy
            SET approved_hubs = ${Option(approvedHubs)}, excluded_countries = ${Option(excludedCountries)},
                excluded_obp_hosts = ${Option(excludedObpHosts)}, updated_at = $at,
                updated_by_user_id = ${Option(updatedByUserId)}
            WHERE bank_id = ${Option(bankId)}""".update.run
    val insert: ConnectionIO[Int] =
      sql"""INSERT INTO opencorridorroutingpolicy
            (bank_id, approved_hubs, excluded_countries, excluded_obp_hosts, updated_at, updated_by_user_id)
            VALUES (${Option(bankId)}, ${Option(approvedHubs)}, ${Option(excludedCountries)},
                    ${Option(excludedObpHosts)}, $at, ${Option(updatedByUserId)})""".update.run
    // Two first saves for one bank can both find no row; the unique index on bank_id refuses the second
    // insert, and that save then replaces the row the first one wrote. Any other insert error is rethrown.
    // The insert runs after a savepoint: within a request this is the request's transaction, and on
    // Postgres a failed statement aborts it, so the retry would fail too unless it rolls back to that
    // point first.
    // On MySQL and MariaDB an UPDATE that finds no row takes a gap lock, so two first saves that have both
    // run it then wait for each other to insert: InnoDB rolls one back as a deadlock, savepoint and all.
    // One statement that inserts or replaces takes no such lock first.
    val upsert: ConnectionIO[Int] =
      sql"""INSERT INTO opencorridorroutingpolicy
            (bank_id, approved_hubs, excluded_countries, excluded_obp_hosts, updated_at, updated_by_user_id)
            VALUES (${Option(bankId)}, ${Option(approvedHubs)}, ${Option(excludedCountries)},
                    ${Option(excludedObpHosts)}, $at, ${Option(updatedByUserId)})
            ON DUPLICATE KEY UPDATE approved_hubs = VALUES(approved_hubs),
                excluded_countries = VALUES(excluded_countries), excluded_obp_hosts = VALUES(excluded_obp_hosts),
                updated_at = VALUES(updated_at), updated_by_user_id = VALUES(updated_by_user_id)""".update.run
    if (mySql) upsert.void
    else update.flatMap { updated =>
      if (updated > 0) FC.pure(())
      else FC.setSavepoint.flatMap { savepoint =>
        insert.attempt.flatMap {
          // Oracle's and SQL Server's drivers do not release savepoints; it then ends with the transaction.
          case Right(_) => FC.releaseSavepoint(savepoint).attempt.void
          case Left(insertError) =>
            FC.rollback(savepoint) *>
              update.flatMap(replaced => if (replaced > 0) FC.pure(()) else FC.raiseError[Unit](insertError))
        }
      }
    }
  }

  def deleteAll(): Unit = {
    DoobieUtil.runUpdate(sql"DELETE FROM opencorridorroutingpolicy".update.run)
    ()
  }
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
    OpenCorridorRoutingPolicy.find(bankId).map(toView).getOrElse(emptyFor(bankId))

  /** Replace the bank's whole policy. */
  def replaceForBank(
    bankId: String,
    approvedHubs: List[ApprovedHubRouting],
    excludedCountries: List[String],
    excludedObpHosts: List[String],
    updatedByUserId: String
  ): RoutingPolicyView = {
    OpenCorridorRoutingPolicy.save(
      bankId,
      Serialization.write(approvedHubs),
      excludedCountries.mkString(","),
      excludedObpHosts.mkString(","),
      new Date(),
      updatedByUserId)
    forBank(bankId)
  }

  private def commaList(stored: String): List[String] =
    Option(stored).map(_.split(",").toList.map(_.trim).filter(_.nonEmpty)).getOrElse(Nil)

  private def toView(row: OpenCorridorRoutingPolicy): RoutingPolicyView =
    RoutingPolicyView(
      bankId = row.bankId,
      approvedHubs = scala.util.Try(Serialization.read[List[ApprovedHubRouting]](row.approvedHubs)).getOrElse(Nil),
      excludedCountries = commaList(row.excludedCountries),
      excludedObpHosts = commaList(row.excludedObpHosts),
      updatedAt = row.updatedAt,
      updatedByUserId = row.updatedByUserId
    )
}

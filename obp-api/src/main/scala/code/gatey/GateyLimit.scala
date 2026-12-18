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

package code.gatey

import code.api.util.{APIUtil, DoobieUtil}
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import net.liftweb.common.{Box, Empty, Full}
import net.liftweb.util.Helpers.tryo

import java.sql.Timestamp
import java.util.Date

/**
 * One Gatey limit of a Consumer, as the gateylimit table holds it. Empty user, bank and model group columns mean
 * the limit holds for every User, bank or model.
 */
case class GateyLimit(
  id: Long,
  gateyLimitId: String,
  consumerId: String,
  userId: Option[String],
  bankId: Option[String],
  unit: String,
  modelGroup: Option[String],
  perMinute: Long,
  perHour: Long,
  perDay: Long,
  perMonth: Long,
  maxConcurrentStreams: Long,
  fromDate: Date,
  toDate: Date,
  createdByUserId: String,
  createdAtDate: Date,
  updatedAtDate: Date
) extends GateyLimitTrait

object GateyLimit {

  private val selectColumns =
    fr"""SELECT id, gateylimitid, consumerid, userid, bankid, unit, modelgroup, perminute, perhour, perday, permonth,
                maxconcurrentstreams, fromdate, todate, createdbyuserid, createdat, updatedat
         FROM gateylimit"""

  private type Row = (Long, Option[String], Option[String], Option[String], Option[String], Option[String],
    Option[String], Option[Long], Option[Long], Option[Long], Option[Long], Option[Long], Option[Timestamp],
    Option[Timestamp], Option[String], Option[Timestamp], Option[Timestamp])

  private def optional(value: Option[String]): Option[String] = value.map(_.trim).filter(_.nonEmpty)
  // A java.sql.Timestamp is written by json4s as an empty object, so the dates are handed out as java.util.Date.
  private def date(value: Option[Timestamp]): Date = value.map(t => new Date(t.getTime)).orNull

  private def fromRow(row: Row): GateyLimit = row match {
    case (id, gateyLimitId, consumerId, userId, bankId, unit, modelGroup, perMinute, perHour, perDay, perMonth,
          maxConcurrentStreams, fromDate, toDate, createdByUserId, createdAt, updatedAt) =>
      GateyLimit(id, gateyLimitId.orNull, consumerId.orNull, optional(userId), optional(bankId), unit.orNull,
        optional(modelGroup), perMinute.getOrElse(0L), perHour.getOrElse(0L), perDay.getOrElse(0L),
        perMonth.getOrElse(0L), maxConcurrentStreams.getOrElse(0L), date(fromDate), date(toDate),
        createdByUserId.orNull, date(createdAt), date(updatedAt))
  }

  private def query(condition: Fragment): List[GateyLimit] =
    DoobieUtil.runQuery((selectColumns ++ condition).query[Row].to[List]).map(fromRow)

  private def timestamp(value: Date): Timestamp = new Timestamp(value.getTime)

  def findByIdOfConsumer(consumerId: String, gateyLimitId: String): Box[GateyLimit] =
    query(fr"WHERE gateylimitid = $gateyLimitId AND consumerid = $consumerId").headOption match {
      case Some(limit) => Full(limit)
      case None => Empty
    }

  /** Every limit of the Consumer, whatever its dates, oldest first. */
  def findAllByConsumerId(consumerId: String): List[GateyLimit] =
    query(fr"WHERE consumerid = $consumerId ORDER BY id ASC")

  def insert(consumerId: String, values: GateyLimitValues, createdByUserId: String): GateyLimit = {
    val gateyLimitId = APIUtil.generateUUID()
    val now = new Timestamp(System.currentTimeMillis())
    DoobieUtil.runUpdate(
      sql"""INSERT INTO gateylimit (gateylimitid, consumerid, userid, bankid, unit, modelgroup, perminute, perhour,
              perday, permonth, maxconcurrentstreams, fromdate, todate, createdbyuserid, createdat, updatedat)
            VALUES ($gateyLimitId, ${Option(consumerId)}, ${values.userId.getOrElse("")}, ${values.bankId.getOrElse("")},
              ${Option(values.unit)}, ${values.modelGroup.getOrElse("")}, ${values.perMinute}, ${values.perHour},
              ${values.perDay}, ${values.perMonth}, ${values.maxConcurrentStreams}, ${timestamp(values.fromDate)},
              ${timestamp(values.toDate)}, ${Option(createdByUserId)}, $now, $now)""".update.run)
    findByIdOfConsumer(consumerId, gateyLimitId).openOrThrowException("the Gatey limit was just inserted")
  }

  def update(consumerId: String, gateyLimitId: String, values: GateyLimitValues): Int = {
    val now = new Timestamp(System.currentTimeMillis())
    DoobieUtil.runUpdate(
      sql"""UPDATE gateylimit SET userid = ${values.userId.getOrElse("")}, bankid = ${values.bankId.getOrElse("")},
              unit = ${Option(values.unit)}, modelgroup = ${values.modelGroup.getOrElse("")},
              perminute = ${values.perMinute}, perhour = ${values.perHour}, perday = ${values.perDay},
              permonth = ${values.perMonth}, maxconcurrentstreams = ${values.maxConcurrentStreams},
              fromdate = ${timestamp(values.fromDate)}, todate = ${timestamp(values.toDate)}, updatedat = $now
            WHERE gateylimitid = $gateyLimitId AND consumerid = $consumerId""".update.run)
  }

  def delete(consumerId: String, gateyLimitId: String): Boolean =
    DoobieUtil.runUpdate(
      sql"DELETE FROM gateylimit WHERE gateylimitid = $gateyLimitId AND consumerid = $consumerId".update.run) > 0

  def deleteAllByConsumerId(consumerId: String): Int =
    DoobieUtil.runUpdate(sql"DELETE FROM gateylimit WHERE consumerid = $consumerId".update.run)
}

trait GateyLimitTrait {
  def gateyLimitId: String
  def consumerId: String
  def userId: Option[String]
  def bankId: Option[String]
  def unit: String
  def modelGroup: Option[String]
  def perMinute: Long
  def perHour: Long
  def perDay: Long
  def perMonth: Long
  def maxConcurrentStreams: Long
  def fromDate: Date
  def toDate: Date
  def createdByUserId: String
  def createdAtDate: Date
  def updatedAtDate: Date
}

/** The values of a limit, as given on create and on update. -1 means no limit for that period or for streams. */
case class GateyLimitValues(
  userId: Option[String],
  bankId: Option[String],
  unit: String,
  modelGroup: Option[String],
  perMinute: Long,
  perHour: Long,
  perDay: Long,
  perMonth: Long,
  maxConcurrentStreams: Long,
  fromDate: Date,
  toDate: Date
)

object GateyLimits {
  /** A limit counts tokens (input and output together) or cost (in minor units of the bank's currency, such as cents). */
  val Tokens = "tokens"
  val Cost = "cost"
  val units: List[String] = List(Tokens, Cost)

  /** The bank attribute that names the currency cost limits are counted in at that bank. */
  val CostCurrencyBankAttribute = "gatey_cost_currency"
  /** The currency of cost limits for calls that name no bank, and at a bank without the attribute. */
  val DefaultCostCurrency = "EUR"

  /** What is wrong with these values, if anything. */
  def problem(values: GateyLimitValues): Option[String] = {
    val periods = List("per_minute" -> values.perMinute, "per_hour" -> values.perHour, "per_day" -> values.perDay,
      "per_month" -> values.perMonth, "max_concurrent_streams" -> values.maxConcurrentStreams)
    if (!units.contains(values.unit)) Some(s"unit must be one of ${units.mkString(", ")}.")
    else periods.collectFirst { case (name, value) if value < -1 => s"$name must be -1 (no limit) or 0 or more." }
      .orElse(if (values.fromDate == null || values.toDate == null) Some("from_date and to_date are required.")
              else if (values.toDate.before(values.fromDate)) Some("to_date must not be before from_date.")
              else None)
  }

  def create(consumerId: String, values: GateyLimitValues, createdByUserId: String): Box[GateyLimitTrait] =
    tryo(GateyLimit.insert(consumerId, values, createdByUserId))

  /** The limit GATEY_LIMIT_ID of this Consumer; a limit of another Consumer is not found. */
  def get(consumerId: String, gateyLimitId: String): Box[GateyLimitTrait] =
    GateyLimit.findByIdOfConsumer(consumerId, gateyLimitId)

  def update(consumerId: String, gateyLimitId: String, values: GateyLimitValues): Box[GateyLimitTrait] =
    GateyLimit.findByIdOfConsumer(consumerId, gateyLimitId) match {
      case Full(_) => tryo(GateyLimit.update(consumerId, gateyLimitId, values)).flatMap(_ => GateyLimit.findByIdOfConsumer(consumerId, gateyLimitId))
      case other => other
    }

  def delete(consumerId: String, gateyLimitId: String): Box[Boolean] =
    GateyLimit.findByIdOfConsumer(consumerId, gateyLimitId) match {
      case Full(_) => tryo(GateyLimit.delete(consumerId, gateyLimitId))
      case _ => Empty
    }

  /** Every limit of the Consumer, whatever its dates, oldest first. */
  def getByConsumer(consumerId: String): List[GateyLimitTrait] =
    GateyLimit.findAllByConsumerId(consumerId)

  /**
   * The limits that apply now to a call from this Consumer, for this User (None when the application acts as
   * itself), at this bank id (a bank's id, or SYS for a call that names no bank). A limit applies when its dates
   * enclose `at`, its bank id is empty or this one, and its User is empty or this one.
   */
  def applying(consumerId: String, userId: Option[String], bankId: String, at: Date): List[GateyLimitTrait] =
    getByConsumer(consumerId).filter { limit =>
      !limit.fromDate.after(at) && !limit.toDate.before(at) &&
        limit.bankId.forall(_ == bankId) &&
        limit.userId.forall(limitUserId => userId.contains(limitUserId))
    }
}

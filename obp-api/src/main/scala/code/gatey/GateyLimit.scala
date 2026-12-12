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

import code.util.MappedUUID
import net.liftweb.common.{Box, Empty, Full}
import net.liftweb.mapper._
import net.liftweb.util.Helpers.tryo

import java.util.Date

/**
 * One limit on how much a Consumer may use Gatey, the OBP AI Gateway, in tokens or in cost.
 *
 * Gatey enforces these limits itself, with its own counters; OBP-API only holds them and tells Gatey which apply
 * (GET /obp/v7.0.0/banks/BANK_ID/my/gatey-access). They are kept apart from RateLimiting on purpose: those rows
 * are call limits, read by OBP-API's own rate limiter, with defaults from the rate_limiting_per_* props. A Gatey
 * limit never affects ordinary API calls, and has no defaults: every value is given when it is made.
 *
 * See the Glossary item "Gatey".
 */
class GateyLimit extends GateyLimitTrait with LongKeyedMapper[GateyLimit] with IdPK with CreatedUpdated {
  def getSingleton: GateyLimit.type = GateyLimit

  object GateyLimitId extends MappedUUID(this)
  // Consumer.consumerId is a MappedString(250); mirror it.
  object ConsumerId extends MappedString(this, 250)
  // Empty: every User of the Consumer, and the Consumer acting as itself.
  object UserId extends MappedString(this, 250)
  // Empty: every call. SYS: calls that name no bank. Otherwise one bank.
  object BankId extends MappedString(this, 255)
  object Unit extends MappedString(this, 20)
  // Empty: every model.
  object ModelGroup extends MappedString(this, 100)
  object PerMinute extends MappedLong(this)
  object PerHour extends MappedLong(this)
  object PerDay extends MappedLong(this)
  object PerMonth extends MappedLong(this)
  object MaxConcurrentStreams extends MappedLong(this)
  object FromDate extends MappedDateTime(this)
  object ToDate extends MappedDateTime(this)
  object CreatedByUserId extends MappedString(this, 250)

  private def optional(value: String): Option[String] = Option(value).map(_.trim).filter(_.nonEmpty)

  override def gateyLimitId: String = GateyLimitId.get
  override def consumerId: String = ConsumerId.get
  override def userId: Option[String] = optional(UserId.get)
  override def bankId: Option[String] = optional(BankId.get)
  override def unit: String = Unit.get
  override def modelGroup: Option[String] = optional(ModelGroup.get)
  override def perMinute: Long = PerMinute.get
  override def perHour: Long = PerHour.get
  override def perDay: Long = PerDay.get
  override def perMonth: Long = PerMonth.get
  override def maxConcurrentStreams: Long = MaxConcurrentStreams.get
  override def fromDate: Date = FromDate.get
  override def toDate: Date = ToDate.get
  override def createdByUserId: String = CreatedByUserId.get
  override def createdAtDate: Date = createdAt.get
  override def updatedAtDate: Date = updatedAt.get
}

object GateyLimit extends GateyLimit with LongKeyedMetaMapper[GateyLimit] {
  override def dbIndexes = UniqueIndex(GateyLimitId) :: Index(ConsumerId) :: super.dbIndexes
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

  private def write(row: GateyLimit, values: GateyLimitValues): GateyLimit =
    row.UserId(values.userId.getOrElse(""))
      .BankId(values.bankId.getOrElse(""))
      .Unit(values.unit)
      .ModelGroup(values.modelGroup.getOrElse(""))
      .PerMinute(values.perMinute)
      .PerHour(values.perHour)
      .PerDay(values.perDay)
      .PerMonth(values.perMonth)
      .MaxConcurrentStreams(values.maxConcurrentStreams)
      .FromDate(values.fromDate)
      .ToDate(values.toDate)

  def create(consumerId: String, values: GateyLimitValues, createdByUserId: String): Box[GateyLimitTrait] =
    tryo(write(GateyLimit.create.ConsumerId(consumerId).CreatedByUserId(createdByUserId), values).saveMe())

  /** The limit GATEY_LIMIT_ID of this Consumer; a limit of another Consumer is not found. */
  def get(consumerId: String, gateyLimitId: String): Box[GateyLimitTrait] =
    GateyLimit.find(By(GateyLimit.GateyLimitId, gateyLimitId), By(GateyLimit.ConsumerId, consumerId))

  def update(consumerId: String, gateyLimitId: String, values: GateyLimitValues): Box[GateyLimitTrait] =
    GateyLimit.find(By(GateyLimit.GateyLimitId, gateyLimitId), By(GateyLimit.ConsumerId, consumerId)) match {
      case Full(row) => tryo(write(row, values).saveMe())
      case other => other
    }

  def delete(consumerId: String, gateyLimitId: String): Box[Boolean] =
    GateyLimit.find(By(GateyLimit.GateyLimitId, gateyLimitId), By(GateyLimit.ConsumerId, consumerId)) match {
      case Full(row) => tryo(row.delete_!)
      case _ => Empty
    }

  /** Every limit of the Consumer, whatever its dates, oldest first. */
  def getByConsumer(consumerId: String): List[GateyLimitTrait] =
    GateyLimit.findAll(By(GateyLimit.ConsumerId, consumerId), OrderBy(GateyLimit.id, Ascending))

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

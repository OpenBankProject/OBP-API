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

package code.consent

import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import code.api.util.DoobieUtil

import java.sql.Timestamp
import scala.concurrent.{ExecutionContext, Future}

/**
 * Doobie-based query implementations for consents.
 *
 * Reads from the v_consent SQL view which maps mappedconsent column names
 * to JSON-friendly names matching ConsentInfoJsonV510.
 *
 * The jwt_payload field is pre-computed and stored in the DB when the JWT is set,
 * avoiding expensive JWT decoding on every read.
 */
object DoobieConsentQueries {

  /**
   * Row type matching the v_consent view columns.
   * Fields align with ConsentInfoJsonV510.
   */
  case class ConsentRow(
    consentReferenceId: String,
    consentId: String,
    createdByUserId: String,
    consumerId: Option[String],
    status: String,
    jwt: Option[String],
    consentRequestId: Option[String],
    apiStandard: Option[String],
    apiVersion: Option[String],
    lastActionDate: Option[Timestamp],
    lastUsageDate: Option[Timestamp],
    createdDate: Option[Timestamp],
    note: Option[String],
    frequencyPerDay: Option[Int],
    usesSoFarTodayCounter: Option[Int],
    jwtPayload: Option[String],
    jwtExpiresAt: Option[Timestamp]
  )

  /**
   * Get consents for a user with DB-level pagination, filtering, and sorting.
   *
   * @param userId The user ID to filter by
   * @param status Optional status filter (comma-separated values)
   * @param limit Max rows to return
   * @param offset Rows to skip
   * @param sortField Column to sort by (created_date, status, consumer_id)
   * @param sortDirection "asc" or "desc"
   * @return (list of consent rows, total count)
   */
  def getConsentsByUser(
    userId: String,
    status: Option[String],
    limit: Int,
    offset: Int,
    sortField: String,
    sortDirection: String
  ): List[ConsentRow] = {
    val query = buildGetConsentsQuery(userId, status, limit, offset, sortField, sortDirection)
    DoobieUtil.runQuery(query)
  }

  /**
   * Get all consents for a user, ordered by created_date desc.
   * Used by simpler endpoints that don't need pagination params.
   */
  def getAllConsentsByUser(userId: String): List[ConsentRow] = {
    val query =
      fr"""SELECT consent_reference_id, consent_id, created_by_user_id, consumer_id,
           status, jwt, consent_request_id, api_standard, api_version,
           last_action_date, last_usage_date, created_date,
           note, frequency_per_day, uses_so_far_today_counter, jwt_payload, jwt_expires_at
           FROM v_consent
           WHERE created_by_user_id = $userId
           ORDER BY created_date DESC, api_standard DESC"""
        .query[ConsentRow].to[List]
    DoobieUtil.runQuery(query)
  }

  /**
   * Get consents with full filtering for management endpoints.
   *
   * @param userId Optional user ID filter
   * @param consumerId Optional consumer ID filter
   * @param consentId Optional consent ID filter
   * @param status Optional status filter (comma-separated)
   * @param limit Max rows
   * @param offset Rows to skip
   * @param sortField Sort column
   * @param sortDirection "asc" or "desc"
   * @return (list of consent rows, total count)
   */
  def getConsentsFiltered(
    userId: Option[String] = None,
    consumerId: Option[String] = None,
    consentId: Option[String] = None,
    status: Option[String] = None,
    limit: Int = 50,
    offset: Int = 0,
    sortField: String = "created_date",
    sortDirection: String = "desc"
  ): List[ConsentRow] = {
    val query = buildFilteredQuery(userId, consumerId, consentId, status, limit, offset, sortField, sortDirection)
    DoobieUtil.runQuery(query)
  }

  private val selectColumns =
    fr"""SELECT consent_reference_id, consent_id, created_by_user_id, consumer_id,
         status, jwt, consent_request_id, api_standard, api_version,
         last_action_date, last_usage_date, created_date,
         note, frequency_per_day, uses_so_far_today_counter, jwt_payload, jwt_expires_at
         FROM v_consent"""

  private def buildStatusCondition(status: Option[String]): Fragment = status match {
    case Some(s) =>
      val statuses = s.split(",").toList.map(_.trim)
      val distinctStatuses = statuses.distinct.flatMap(v => List(v.toLowerCase, v.toUpperCase)).distinct
      val placeholders = distinctStatuses.map(v => fr"$v").reduce((a, b) => a ++ fr"," ++ b)
      fr"AND status IN (" ++ placeholders ++ fr")"
    case None => fr""
  }

  private def buildOrderBy(sortField: String, sortDirection: String): Fragment =
    (sortField, sortDirection.toLowerCase) match {
      case ("status", "asc")        => fr"ORDER BY status ASC"
      case ("status", _)            => fr"ORDER BY status DESC"
      case ("consumer_id", "asc")   => fr"ORDER BY consumer_id ASC"
      case ("consumer_id", _)       => fr"ORDER BY consumer_id DESC"
      case ("created_date", "asc")  => fr"ORDER BY created_date ASC"
      case (_, _)                   => fr"ORDER BY created_date DESC"
    }

  private def buildGetConsentsQuery(
    userId: String,
    status: Option[String],
    limit: Int,
    offset: Int,
    sortField: String,
    sortDirection: String
  ): ConnectionIO[List[ConsentRow]] = {
    val statusCond = buildStatusCondition(status)
    val orderBy = buildOrderBy(sortField, sortDirection)

    val whereClause = fr"WHERE created_by_user_id = $userId " ++ statusCond
    val dataQuery = selectColumns ++ fr" " ++ whereClause ++ fr" " ++ orderBy ++ fr" " ++ DoobieUtil.pagination(limit, offset)

    dataQuery.query[ConsentRow].to[List]
  }

  private def buildFilteredQuery(
    userId: Option[String],
    consumerId: Option[String],
    consentId: Option[String],
    status: Option[String],
    limit: Int,
    offset: Int,
    sortField: String,
    sortDirection: String
  ): ConnectionIO[List[ConsentRow]] = {
    val userCond = userId.map(v => fr"AND created_by_user_id = $v").getOrElse(fr"")
    val consumerCond = consumerId.map(v => fr"AND consumer_id = $v").getOrElse(fr"")
    val consentCond = consentId.map(v => fr"AND consent_id = $v").getOrElse(fr"")
    val statusCond = buildStatusCondition(status)
    val orderBy = buildOrderBy(sortField, sortDirection)

    val whereClause = fr"WHERE 1=1 " ++ userCond ++ consumerCond ++ consentCond ++ statusCond
    val dataQuery = selectColumns ++ fr" " ++ whereClause ++ fr" " ++ orderBy ++ fr" " ++ DoobieUtil.pagination(limit, offset)

    dataQuery.query[ConsentRow].to[List]
  }

  case class ConsentCountsRow(consumerId: String, created: Long, revoked: Long, expired: Long)

  /** Per Consumer, the consents created, revoked and expired in a period, for reports. */
  def getConsentCountsByConsumer(from: java.util.Date, to: java.util.Date,
                                 consumerId: Option[String]): List[ConsentCountsRow] = {
    val fromTs = new Timestamp(from.getTime)
    val toTs = new Timestamp(to.getTime)
    // A revoke stamps updatedat; the expiry sweeps stamp mstatusupdatedatetime only.
    val expiredAt = fr"COALESCE(mstatusupdatedatetime, updatedat)"
    val consumerCond = consumerId.map(v => fr"AND mconsumerid = $v").getOrElse(Fragment.empty)
    val query =
      fr"""SELECT mconsumerid,
             count(CASE WHEN createdat >= $fromTs AND createdat <= $toTs THEN 1 END),
             count(CASE WHEN UPPER(mstatus) IN ('REVOKED', 'REVOKEDBYPSU', 'TERMINATEDBYTPP')
                         AND updatedat >= $fromTs AND updatedat <= $toTs THEN 1 END),
             count(CASE WHEN UPPER(mstatus) = 'EXPIRED'
                         AND """ ++ expiredAt ++ fr""">= $fromTs AND """ ++ expiredAt ++ fr"""<= $toTs THEN 1 END)
           FROM mappedconsent
           WHERE mconsumerid IS NOT NULL AND mconsumerid <> ''
             AND ((createdat >= $fromTs AND createdat <= $toTs)
               OR (updatedat >= $fromTs AND updatedat <= $toTs)
               OR (mstatusupdatedatetime >= $fromTs AND mstatusupdatedatetime <= $toTs)) """ ++
        consumerCond ++ fr"""
           GROUP BY mconsumerid
           ORDER BY mconsumerid"""
    DoobieUtil.runQuery(query.query[ConsentCountsRow].to[List])
      .filter(row => row.created + row.revoked + row.expired > 0)
  }

  /** UK Open Banking keeps a consent's permissions as views without a bank (null); a System Role has an empty bank id. */
  private def namesABank(bankId: String): Boolean = bankId != null && bankId.nonEmpty

  /**
   * Insert consent items from the consent's views and entitlements.
   * Called at consent creation time after the JWT is set.
   */
  def insertConsentItems(consentReferenceId: String, consentJWT: code.api.util.ConsentJWT): Unit = {
    val viewInserts = consentJWT.views.filter(x => namesABank(x.bank_id)).map { view =>
      val consentItemId = java.util.UUID.randomUUID().toString
      val itemType = "VIEW"
      val bankId = view.bank_id
      val accountId: Option[String] = Option(view.account_id).filter(_.nonEmpty)
      val viewId: Option[String] = Option(view.view_id).filter(_.nonEmpty)
      fr"""INSERT INTO consent_item (consent_item_id, consent_reference_id, item_type, bank_id, account_id, view_id)
           VALUES ($consentItemId, $consentReferenceId, $itemType, $bankId, $accountId, $viewId)""".update.run
    }
    val entitlementInserts = consentJWT.entitlements.filter(x => namesABank(x.bank_id)).map { role =>
      val consentItemId = java.util.UUID.randomUUID().toString
      val itemType = "ENTITLEMENT"
      val bankId = role.bank_id
      val roleName: Option[String] = Option(role.role_name).filter(_.nonEmpty)
      fr"""INSERT INTO consent_item (consent_item_id, consent_reference_id, item_type, bank_id, role_name)
           VALUES ($consentItemId, $consentReferenceId, $itemType, $bankId, $roleName)""".update.run
    }
    val allInserts = viewInserts ++ entitlementInserts
    if (allInserts.nonEmpty) {
      val combined = allInserts.reduce((a, b) => a.flatMap(_ => b))
      // These are writes: outside a request only runUpdate commits them (runQuery never commits).
      DoobieUtil.runUpdate(combined)
    }
  }

  /**
   * Get consents for a user filtered by bank_id, with pagination.
   * Uses the consent_item join table for efficient bank-scoped queries.
   */
  def getConsentsByUserAndBank(
    userId: String,
    bankId: String,
    status: Option[String],
    limit: Int,
    offset: Int,
    sortField: String,
    sortDirection: String
  ): List[ConsentRow] = {
    val query = buildGetConsentsByBankQuery(userId, bankId, status, limit, offset, sortField, sortDirection)
    DoobieUtil.runQuery(query)
  }

  private def buildGetConsentsByBankQuery(
    userId: String,
    bankId: String,
    status: Option[String],
    limit: Int,
    offset: Int,
    sortField: String,
    sortDirection: String
  ): ConnectionIO[List[ConsentRow]] = {
    val statusCond = buildStatusCondition(status)
    val orderBy = buildOrderBy(sortField, sortDirection)

    val dataQuery =
      fr"""SELECT v.consent_reference_id, v.consent_id, v.created_by_user_id, v.consumer_id,
           v.status, v.jwt, v.consent_request_id, v.api_standard, v.api_version,
           v.last_action_date, v.last_usage_date, v.created_date,
           v.note, v.frequency_per_day, v.uses_so_far_today_counter, v.jwt_payload, v.jwt_expires_at
           FROM v_consent v
           WHERE v.created_by_user_id = $userId
           AND EXISTS (
             SELECT 1 FROM consent_item cb
             WHERE cb.consent_reference_id = v.consent_reference_id
             AND cb.bank_id = $bankId
           )""" ++ statusCond ++ fr" " ++ orderBy ++ fr" " ++ DoobieUtil.pagination(limit, offset)

    dataQuery.query[ConsentRow].to[List]
  }

  /**
   * Sets a Berlin Group consent's daily access counter to `newValue` only if it still holds `expected`.
   * Answers whether the row was changed, i.e. whether this caller's read of the counter was still current.
   *
   * With `startsNewDay` the counter must also still be from an earlier day. Starting a day's count can write
   * the same value it replaces (yesterday's 1 becomes today's 1), so without this every request that read
   * yesterday's counter would match; every write stamps today, so only the first of them does. The day is
   * the server's local day, as checkFrequencyPerDay counts it.
   */
  def compareAndSetUsesSoFarToday(consentId: String, expected: Int, newValue: Int, startsNewDay: Boolean): Boolean = {
    val now = new Timestamp(System.currentTimeMillis())
    val startOfToday = Timestamp.from(java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant)
    val fromEarlierDay =
      if (startsNewDay) fr"AND (musessofartodaycounterupdatedat IS NULL OR musessofartodaycounterupdatedat < $startOfToday)"
      else Fragment.empty
    DoobieUtil.runUpdate(
      (fr"""UPDATE mappedconsent
            SET musessofartodaycounter = $newValue, musessofartodaycounterupdatedat = $now
            WHERE mconsentid = $consentId AND musessofartodaycounter = $expected""" ++ fromEarlierDay).update.run
    ) == 1
  }

  /**
   * Locks a consent's row until the request-scoped transaction ends. Requests that each want to
   * start an authorisation on the same consent take this lock first, so they count the open
   * authorisations one after another instead of all seeing room for one more.
   *
   * Full(true) = row locked; Full(false) = no such consent (the caller's own lookup reports that);
   * Failure = the lock could not be taken within `maxWaitSeconds`.
   */
  def lockConsent(consentId: String, maxWaitSeconds: Int): net.liftweb.common.Box[Boolean] =
    net.liftweb.util.Helpers.tryo {
      DoobieUtil.runUpdate(DoobieUtil.lockWithin[String](
        fr"SELECT mconsentid FROM mappedconsent" ++ DoobieUtil.lockHint ++
          fr"WHERE mconsentid = $consentId" ++ DoobieUtil.forUpdate, maxWaitSeconds)
      ).isDefined
    }
}

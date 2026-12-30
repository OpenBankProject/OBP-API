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

package code.metrics

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._  // Provides Meta instances for java.sql.Timestamp
import code.api.util.{DBUtil, DoobieUtil}

import java.util.Date
import scala.concurrent.{ExecutionContext, Future}

/**
 * Doobie-based query implementations for metrics.
 *
 * These queries replace the raw SQL queries in MappedMetrics that were using
 * Lift's DB.runQuery (via DBUtil.runQuery). Doobie provides:
 * - Type-safe query results
 * - Type-safe parameters (no SQL injection risk)
 * - Proper JDBC type handling for all databases (including SQL Server NVARCHAR)
 *
 * Usage:
 * {{{
 * val result: List[TopApi] = DoobieMetricsQueries.getTopApis(fromDate, toDate, limit, filters)
 * }}}
 */
object DoobieMetricsQueries {

  /**
   * Runs a query and collects its rows, with a JDBC query timeout equal to the endpoint timeout.
   * When a metrics query outlives its endpoint the caller has already been answered with a 504,
   * but without a timeout the database carries on and the query keeps its pool connection for as
   * long as it takes. Metrics queries only read, so cancelling one never interrupts a write.
   */
  private def listWithTimeout[A: Read](query: Fragment): ConnectionIO[List[A]] =
    query.execWith(
      HPS.setQueryTimeout(DBUtil.queryTimeoutSeconds).flatMap(_ => HPS.executeQuery(HRS.list[A]))
    )

  /**
   * Get aggregate metrics (count, avg, min, max duration) for the given time range and filters.
   *
   * @param fromDate Start date for the query
   * @param toDate End date for the query
   * @param filters Filter options (consumerId, userId, appName, verb, etc.)
   * @param isNewVersion Whether to use include patterns (true) or exclude patterns (false)
   * @return List of AggregateMetrics (typically a single element)
   */
  def getAggregateMetrics(
    fromDate: Date,
    toDate: Date,
    filters: MetricsQueryFilters,
    isNewVersion: Boolean
  ): List[AggregateMetrics] = {
    val query = buildAggregateMetricsQuery(fromDate, toDate, filters, isNewVersion)
    DoobieUtil.runQuery(query)
  }

  def getAggregateMetricsFuture(
    fromDate: Date,
    toDate: Date,
    filters: MetricsQueryFilters,
    isNewVersion: Boolean
  )(implicit ec: ExecutionContext): Future[List[AggregateMetrics]] = {
    Future {
      getAggregateMetrics(fromDate, toDate, filters, isNewVersion)
    }
  }

  private def buildAggregateMetricsQuery(
    fromDate: Date,
    toDate: Date,
    filters: MetricsQueryFilters,
    isNewVersion: Boolean
  ): ConnectionIO[List[AggregateMetrics]] = {
    // Convert dates to SQL timestamps
    val fromTs = new java.sql.Timestamp(fromDate.getTime)
    val toTs = new java.sql.Timestamp(toDate.getTime)

    // Build dynamic WHERE conditions
    // Consent-borne calls are attributed to the granting (on-behalf-of) human via the consent
    // table (COALESCE below) — see MappedMetrics.getAllAggregateMetricsBox for the rationale.
    // The consent side of the join is unique-indexed on consent_reference_id (no row fan-out) --
    // but that index does not stop a NON-consent row from joining. `opt()` in MappedConsent.scala
    // stores the empty string as-is rather than NULL, so a legacy row created before the column
    // existed (or a bare setConsentReferenceId(pk, "")) can sit in mappedconsent with
    // consent_reference_id = ''. Every non-consent metric row ALSO has consent_reference_id = ''
    // (its default), so an unguarded `ON m.consent_reference_id = c.consent_reference_id` would
    // join ALL of them to that one row and COALESCE(c.muserid, ...) would attribute the entire
    // estate's non-consent traffic to a single unrelated user. The `<> ''` guard is why the two
    // NULLIF(..., '') calls below exist at all -- they are the same fix applied on the read side.
    val baseQuery = fr"""
      SELECT count(*), avg(duration), min(duration), max(duration),
        count(DISTINCT CASE WHEN COALESCE(c.muserid, m.userid) <> 'null' THEN COALESCE(c.muserid, m.userid) END),
        count(DISTINCT CASE WHEN m.consumerid <> '' AND m.consumerid <> 'null' THEN m.consumerid END),
        count(NULLIF(m.consent_reference_id, '')),
        count(DISTINCT NULLIF(m.consent_reference_id, ''))
      FROM metric m
      LEFT JOIN mappedconsent c ON m.consent_reference_id = c.consent_reference_id AND m.consent_reference_id <> ''
      WHERE date_c >= $fromTs
        AND date_c <= $toTs
    """

    val conditions = buildFilterConditions(filters, isNewVersion, resolvedUserIdExpr = fr"COALESCE(c.muserid, m.userid)")
    val fullQuery = baseQuery ++ conditions

    listWithTimeout[(Long, Option[Double], Option[Double], Option[Double], Long, Long, Long, Long)](fullQuery).map { rows =>
      rows.map { case (count, avgOpt, minOpt, maxOpt, distinctUsers, distinctConsumers, consentCalls, distinctConsents) =>
        AggregateMetrics(
          count.toInt,
          avgOpt.map(d => BigDecimal(d).setScale(2, BigDecimal.RoundingMode.HALF_UP).toDouble).getOrElse(0.0),
          minOpt.getOrElse(0.0),
          maxOpt.getOrElse(0.0),
          distinctUsers.toInt,
          distinctConsumers.toInt,
          consentCalls.toInt,
          distinctConsents.toInt
        )
      }
    }
  }

  // Ranks rows by duration: every database has this, not a shared percentile function.
  private def rankedMetrics(
    fromDate: Date,
    toDate: Date,
    filters: MetricsQueryFilters,
    isNewVersion: Boolean,
    perConsumer: Boolean
  ): Fragment = {
    val fromTs = new java.sql.Timestamp(fromDate.getTime)
    val toTs = new java.sql.Timestamp(toDate.getTime)
    // Rows with no duration are ranked apart, wherever the database sorts NULL.
    val noDuration = fr"CASE WHEN m.duration IS NULL THEN 1 ELSE 0 END"
    val (rankedAmong, countedAmong, hasConsumer) =
      if (perConsumer) (
        fr"PARTITION BY m.consumerid," ++ noDuration,
        fr"PARTITION BY m.consumerid",
        fr"AND m.consumerid IS NOT NULL AND m.consumerid <> '' AND m.consumerid <> 'null'"
      )
      else (fr"PARTITION BY" ++ noDuration, Fragment.empty, Fragment.empty)
    fr"""
      SELECT m.consumerid AS consumerid, m.httpcode AS httpcode, m.duration AS duration,
        ROW_NUMBER() OVER (""" ++ rankedAmong ++ fr"""ORDER BY m.duration) AS rn,
        COUNT(m.duration) OVER (""" ++ countedAmong ++ fr""") AS cnt
      FROM metric m
      LEFT JOIN mappedconsent c ON m.consent_reference_id = c.consent_reference_id AND m.consent_reference_id <> ''
      WHERE m.date_c >= $fromTs
        AND m.date_c <= $toTs
    """ ++ hasConsumer ++ buildFilterConditions(
      filters, isNewVersion,
      resolvedUserIdExpr = fr"COALESCE(c.muserid, m.userid)",
      consumerIdExpr = fr"m.consumerid")
  }

  private def roundedMs(value: Option[Double]): Double =
    value.map(d => BigDecimal(d).setScale(2, BigDecimal.RoundingMode.HALF_UP).toDouble).getOrElse(0.0)

  // Errors and 95th percentile (nearest rank) of the calls getAggregateMetrics counts.
  def getAggregateMetricsErrors(
    fromDate: Date,
    toDate: Date,
    filters: MetricsQueryFilters,
    isNewVersion: Boolean
  ): List[AggregateMetricsErrors] = {
    val query = fr"""
      SELECT count(CASE WHEN httpcode >= 400 THEN 1 END),
        min(CASE WHEN rn >= cnt * 0.95 THEN duration END)
      FROM (""" ++ rankedMetrics(fromDate, toDate, filters, isNewVersion, perConsumer = false) ++ fr""") ranked"""
    DoobieUtil.runQuery(listWithTimeout[(Long, Option[Double])](query)).map {
      case (errorCount, percentile95) => AggregateMetricsErrors(errorCount.toInt, percentile95.getOrElse(0.0))
    }
  }

  // One row per Consumer that made calls, busiest first, for reports on participants.
  def getAggregateMetricsByConsumer(
    fromDate: Date,
    toDate: Date,
    filters: MetricsQueryFilters
  ): List[ConsumerAggregateMetrics] = {
    val query = fr"""
      SELECT consumerid, count(*), count(CASE WHEN httpcode >= 400 THEN 1 END), avg(duration),
        min(CASE WHEN rn >= cnt * 0.95 THEN duration END)
      FROM (""" ++ rankedMetrics(fromDate, toDate, filters, isNewVersion = true, perConsumer = true) ++ fr""") ranked
      GROUP BY consumerid
      ORDER BY count(*) DESC, consumerid
    """
    DoobieUtil.runQuery(listWithTimeout[(String, Long, Long, Option[Double], Option[Double])](query)).map {
      case (consumerId, count, errorCount, average, percentile95) =>
        ConsumerAggregateMetrics(consumerId, count.toInt, errorCount.toInt, roundedMs(average), percentile95.getOrElse(0.0))
    }
  }

  /**
   * Get top APIs by call count for the given time range.
   *
   * @param fromDate Start date for the query
   * @param toDate End date for the query
   * @param limit Maximum number of results
   * @param filters Filter options
   * @return List of TopApi sorted by count descending
   */
  def getTopApis(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  ): List[TopApi] = {
    val query = buildTopApisQuery(fromDate, toDate, limit, filters)
    DoobieUtil.runQuery(query)
  }

  def getTopApisFuture(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  )(implicit ec: ExecutionContext): Future[List[TopApi]] = {
    Future {
      getTopApis(fromDate, toDate, limit, filters)
    }
  }

  private def buildTopApisQuery(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  ): ConnectionIO[List[TopApi]] = {
    val fromTs = new java.sql.Timestamp(fromDate.getTime)
    val toTs = new java.sql.Timestamp(toDate.getTime)

    val isSqlServer = DBUtil.isSqlServer

    // SQL Server uses TOP, others use LIMIT
    val baseQuery = if (isSqlServer) {
      fr"""
        SELECT TOP($limit) count(*), metric.implementedbypartialfunction, metric.implementedinversion
        FROM metric
        WHERE date_c >= $fromTs
          AND date_c <= $toTs
      """
    } else {
      fr"""
        SELECT count(*), metric.implementedbypartialfunction, metric.implementedinversion
        FROM metric
        WHERE date_c >= $fromTs
          AND date_c <= $toTs
      """
    }

    val conditions = buildFilterConditions(filters, isNewVersion = false)

    val groupAndOrder = fr"""
      GROUP BY metric.implementedbypartialfunction, metric.implementedinversion
      ORDER BY count(*) DESC
    """

    val limitClause = if (isSqlServer) fr"" else DoobieUtil.limitOf(Fragment.empty, limit)

    val fullQuery = baseQuery ++ conditions ++ groupAndOrder ++ limitClause

    listWithTimeout[(Long, String, String)](fullQuery).map { rows =>
      rows.map { case (count, partialFunction, version) =>
        TopApi(count.toInt, partialFunction, version)
      }
    }
  }

  /**
   * Get top consumers by API call count for the given time range.
   *
   * @param fromDate Start date for the query
   * @param toDate End date for the query
   * @param limit Maximum number of results
   * @param filters Filter options
   * @return List of TopConsumer sorted by count descending
   */
  /**
   * Get the top consumers by API call count, matching a metric row to its consumer by the
   * consumer's name (metric.appname = consumer.name). This is the grouping v3.1.0's
   * GET /management/metrics/top-consumers has always used; later versions group by
   * metric.consumerid instead (see getTopConsumersByConsumerId).
   *
   * Only the exclude_* list filters apply here, as they always have for this endpoint.
   *
   * @return List of TopConsumer sorted by count descending
   */
  def getTopConsumersByAppName(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  ): List[TopConsumer] =
    DoobieUtil.runQuery(buildTopConsumersByAppNameQuery(fromDate, toDate, limit, filters))

  private def buildTopConsumersByAppNameQuery(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  ): ConnectionIO[List[TopConsumer]] = {
    val fromTs = new java.sql.Timestamp(fromDate.getTime)
    val toTs = new java.sql.Timestamp(toDate.getTime)

    val isSqlServer = DBUtil.isSqlServer
    val top = if (isSqlServer) fr"TOP($limit)" else fr""

    val baseQuery = fr"SELECT" ++ top ++ fr"""count(*), con.consumerid, m.appname, con.developeremail
        FROM metric m
        JOIN consumer con ON m.appname = con.name
        WHERE m.date_c >= $fromTs
          AND m.date_c <= $toTs
      """

    val conditions = List(
      filters.consumerId.map(v => fr"AND con.consumerid = $v"),
      filters.userId.map(v => fr"AND m.userid = $v"),
      filters.implementedByPartialFunction.map(v => fr"AND m.implementedbypartialfunction = $v"),
      filters.implementedInVersion.map(v => fr"AND m.implementedinversion = $v"),
      filters.url.map(v => fr"AND m.url = $v"),
      filters.appName.map(v => fr"AND m.appname = $v"),
      filters.verb.map(v => fr"AND m.verb = $v"),
      filters.httpStatusCode.map(v => fr"AND m.httpcode = $v"),
      filters.anon.map {
        case true => fr"AND m.userid = 'null'"
        case false => fr"AND m.userid != 'null'"
      },
      filters.excludeAppNames.filter(_.nonEmpty).map(names => buildNotInClause("m.appname", names)),
      filters.excludeImplementedByPartialFunctions.filter(_.nonEmpty).map(names => buildNotInClause("m.implementedbypartialfunction", names)),
      filters.excludeUrlPatterns.filter(_.nonEmpty).map(patterns => buildNotLikeClause("m.url", patterns))
    ).flatten.foldLeft(fr"")(_ ++ _)

    val groupAndOrder = fr"""
      GROUP BY m.appname, con.developeremail, con.id, con.consumerid
      ORDER BY count(*) DESC
    """

    val limitClause = if (isSqlServer) fr"" else DoobieUtil.limitOf(Fragment.empty, limit)

    listWithTimeout[(Long, String, String, String)](baseQuery ++ conditions ++ groupAndOrder ++ limitClause).map { rows =>
      rows.map { case (count, consumerId, appName, developerEmail) =>
        TopConsumer(count.toInt, consumerId, appName, developerEmail)
      }
    }
  }

  /**
   * Get top consumers by API call count, grouped by metric.consumerid.
   *
   * Unlike getTopConsumers (v3.1.0 semantics), which joins on metric.appname = consumer.name
   * — dropping rows whose app name no longer matches a consumer and fanning out on duplicate
   * names — this groups on the consumer id stored on the metric row itself, so for a window
   * the row count matches AggregateMetrics.distinctConsumerCount by construction. Rows
   * without a consumer id ('' / 'null' / NULL) are excluded, mirroring that count. App name
   * and developer email are decoration via LEFT JOIN and empty when the consumer row is gone.
   *
   * buildFilterConditions is NOT reused here: its unqualified `consumerid` fragment would be
   * ambiguous against the joined consumer table, so the supported filters are inlined with
   * the metric alias. (exclude_* filters are not supported, as everywhere v6+.)
   *
   * @return List of TopConsumer sorted by count descending
   */
  def getTopConsumersByConsumerId(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  ): List[TopConsumer] = {
    val query = buildTopConsumersByConsumerIdQuery(fromDate, toDate, limit, filters)
    DoobieUtil.runQuery(query)
  }

  private def buildTopConsumersByConsumerIdQuery(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  ): ConnectionIO[List[TopConsumer]] = {
    val fromTs = new java.sql.Timestamp(fromDate.getTime)
    val toTs = new java.sql.Timestamp(toDate.getTime)

    val isSqlServer = DBUtil.isSqlServer

    val baseQuery = if (isSqlServer) {
      fr"""
        SELECT TOP($limit) count(*), m.consumerid, COALESCE(con.name, ''), COALESCE(con.developeremail, '')
        FROM metric m
        LEFT JOIN consumer con ON con.consumerid = m.consumerid
        WHERE m.date_c >= $fromTs
          AND m.date_c <= $toTs
          AND m.consumerid IS NOT NULL
          AND m.consumerid <> ''
          AND m.consumerid <> 'null'
      """
    } else {
      fr"""
        SELECT count(*), m.consumerid, COALESCE(con.name, ''), COALESCE(con.developeremail, '')
        FROM metric m
        LEFT JOIN consumer con ON con.consumerid = m.consumerid
        WHERE m.date_c >= $fromTs
          AND m.date_c <= $toTs
          AND m.consumerid IS NOT NULL
          AND m.consumerid <> ''
          AND m.consumerid <> 'null'
      """
    }

    val conditions = List(
      filters.consumerId.map(v => fr"AND m.consumerid = $v"),
      filters.userId.map(v => fr"AND m.userid = $v"),
      filters.implementedByPartialFunction.map(v => fr"AND m.implementedbypartialfunction = $v"),
      filters.implementedInVersion.map(v => fr"AND m.implementedinversion = $v"),
      filters.url.map(v => fr"AND m.url = $v"),
      filters.appName.map(v => fr"AND m.appname = $v"),
      filters.verb.map(v => fr"AND m.verb = $v"),
      filters.correlationId.map(v => fr"AND m.correlationid = $v"),
      filters.httpStatusCode.map(v => fr"AND m.httpcode = $v"),
      filters.anon.flatMap {
        case true => Some(fr"AND m.userid = 'null'")
        case false => Some(fr"AND m.userid != 'null'")
      }
    ).flatten.foldLeft(fr"")(_ ++ _)

    val groupAndOrder = fr"""
      GROUP BY m.consumerid, con.name, con.developeremail
      ORDER BY count(*) DESC
    """

    val limitClause = if (isSqlServer) fr"" else DoobieUtil.limitOf(Fragment.empty, limit)

    val fullQuery = baseQuery ++ conditions ++ groupAndOrder ++ limitClause

    listWithTimeout[(Long, String, String, String)](fullQuery).map { rows =>
      rows.map { case (count, consumerId, appName, developerEmail) =>
        TopConsumer(count.toInt, consumerId, appName, developerEmail)
      }
    }
  }

  /**
   * Get top users by API call count for the given time range — WHO is behind the traffic.
   *
   * On-behalf-of aware: consent-borne rows are attributed to the granting human via the
   * consent table (COALESCE(consent.muserid, metric.userid)), mirroring the
   * distinct_user_count of the aggregate-metrics query, so the row count for a window
   * matches that field. The display name comes from resourceuser — the metric row's own
   * username is empty for consent shadow users. Anonymous rows are excluded.
   *
   * @return List of TopUser sorted by count descending
   */
  def getTopUsers(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  ): List[TopUser] = {
    val query = buildTopUsersQuery(fromDate, toDate, limit, filters)
    DoobieUtil.runQuery(query)
  }

  def getTopUsersFuture(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  )(implicit ec: ExecutionContext): Future[List[TopUser]] = {
    Future {
      getTopUsers(fromDate, toDate, limit, filters)
    }
  }

  private def buildTopUsersQuery(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  ): ConnectionIO[List[TopUser]] = {
    val fromTs = new java.sql.Timestamp(fromDate.getTime)
    val toTs = new java.sql.Timestamp(toDate.getTime)

    val isSqlServer = DBUtil.isSqlServer

    // The consent side of the join is unique-indexed on consent_reference_id (no fan-out);
    // resourceuser is joined on the RESOLVED id, so a consent's calls surface under the
    // granting human's id and name. buildFilterConditions' unqualified columns stay
    // unambiguous: the joined tables have no column names in common with metric. The
    // `AND m.consent_reference_id <> ''` guard is required, not defensive -- see the comment on
    // buildAggregateMetricsQuery's identical join above.
    val baseQuery = if (isSqlServer) {
      fr"""
        SELECT TOP($limit) count(*), COALESCE(c.muserid, m.userid), COALESCE(ru.name_, '')
        FROM metric m
        LEFT JOIN mappedconsent c ON m.consent_reference_id = c.consent_reference_id AND m.consent_reference_id <> ''
        LEFT JOIN resourceuser ru ON ru.userid_ = COALESCE(c.muserid, m.userid)
        WHERE m.date_c >= $fromTs
          AND m.date_c <= $toTs
          AND COALESCE(c.muserid, m.userid) IS NOT NULL
          AND COALESCE(c.muserid, m.userid) <> 'null'
      """
    } else {
      fr"""
        SELECT count(*), COALESCE(c.muserid, m.userid), COALESCE(ru.name_, '')
        FROM metric m
        LEFT JOIN mappedconsent c ON m.consent_reference_id = c.consent_reference_id AND m.consent_reference_id <> ''
        LEFT JOIN resourceuser ru ON ru.userid_ = COALESCE(c.muserid, m.userid)
        WHERE m.date_c >= $fromTs
          AND m.date_c <= $toTs
          AND COALESCE(c.muserid, m.userid) IS NOT NULL
          AND COALESCE(c.muserid, m.userid) <> 'null'
      """
    }

    val conditions = buildFilterConditions(filters, isNewVersion = false, resolvedUserIdExpr = fr"COALESCE(c.muserid, m.userid)")

    val groupAndOrder = fr"""
      GROUP BY COALESCE(c.muserid, m.userid), COALESCE(ru.name_, '')
      ORDER BY count(*) DESC
    """

    val limitClause = if (isSqlServer) fr"" else DoobieUtil.limitOf(Fragment.empty, limit)

    val fullQuery = baseQuery ++ conditions ++ groupAndOrder ++ limitClause

    listWithTimeout[(Long, String, String)](fullQuery).map { rows =>
      rows.map { case (count, userId, userName) =>
        TopUser(count.toInt, userId, userName)
      }
    }
  }

  def getTopConsumers(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  ): List[TopConsumer] = {
    val query = buildTopConsumersQuery(fromDate, toDate, limit, filters)
    DoobieUtil.runQuery(query)
  }

  def getTopConsumersFuture(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  )(implicit ec: ExecutionContext): Future[List[TopConsumer]] = {
    Future {
      getTopConsumers(fromDate, toDate, limit, filters)
    }
  }

  private def buildTopConsumersQuery(
    fromDate: Date,
    toDate: Date,
    limit: Int,
    filters: MetricsQueryFilters
  ): ConnectionIO[List[TopConsumer]] = {
    val fromTs = new java.sql.Timestamp(fromDate.getTime)
    val toTs = new java.sql.Timestamp(toDate.getTime)

    val isSqlServer = DBUtil.isSqlServer

    // SQL Server uses TOP, others use LIMIT
    val baseQuery = if (isSqlServer) {
      fr"""
        SELECT TOP($limit) count(*) as count, consumer.id as consumerprimaryid, metric.appname as appname,
               consumer.developeremail as email, consumer.consumerid as consumerid
        FROM metric, consumer
        WHERE metric.appname = consumer.name
          AND date_c >= $fromTs
          AND date_c <= $toTs
      """
    } else {
      fr"""
        SELECT count(*) as count, consumer.id as consumerprimaryid, metric.appname as appname,
               consumer.developeremail as email, consumer.consumerid as consumerid
        FROM metric, consumer
        WHERE metric.appname = consumer.name
          AND date_c >= $fromTs
          AND date_c <= $toTs
      """
    }

    // metric.consumerid, not the bare name: this query's FROM is `metric, consumer` and both
    // tables carry that column, so the unqualified fragment is ambiguous. buildTopApisQuery
    // selects FROM metric alone and needs no qualification.
    val conditions =
      buildFilterConditions(filters, isNewVersion = false, consumerIdExpr = fr"metric.consumerid")

    val groupAndOrder = fr"""
      GROUP BY appname, consumer.developeremail, consumer.id, consumer.consumerid
      ORDER BY count DESC
    """

    val limitClause = if (isSqlServer) fr"" else DoobieUtil.limitOf(Fragment.empty, limit)

    val fullQuery = baseQuery ++ conditions ++ groupAndOrder ++ limitClause

    listWithTimeout[(Long, Long, Option[String], String, Option[String])](fullQuery).map { rows =>
      rows.map { case (count, _, appName, email, consumerId) =>
        TopConsumer(count.toInt, consumerId.orNull, appName.orNull, email)
      }
    }
  }

  /**
   * Build WHERE clause conditions from filter options.
   *
   * `resolvedUserIdExpr`: the SQL expression a `user_id` filter should compare against. Left at
   * its default (bare `userid`, i.e. the raw authenticated principal on `metric`) for callers
   * with no consent resolution in play. `buildAggregateMetricsQuery` and `buildTopUsersQuery`
   * pass `COALESCE(c.muserid, m.userid)` instead: both already SELECT/GROUP BY that expression
   * to attribute a consent-borne call to the granting human, and filtering on the raw column
   * while displaying the resolved one is not just inconsistent, it inverts the endpoint's
   * headline feature -- `?user_id=<human>` excluded exactly the consent-borne calls it claims to
   * attribute to that human (their `metric.userid` is the consent's own shadow user), while
   * `?user_id=<shadow>` returned rows displayed under a different (the human's) id.
   */
  private def buildFilterConditions(
    filters: MetricsQueryFilters,
    isNewVersion: Boolean,
    resolvedUserIdExpr: Fragment = fr"userid",
    // Qualified by the caller when the FROM is a join. `consumerid` exists on both `metric` and
    // `consumer`, so the bare name is ambiguous the moment those two appear together - which is
    // exactly what buildTopConsumersQuery does. getTopConsumersByConsumerId avoided the reuse
    // entirely for this reason; passing the qualified expression is the same fix without the
    // duplicated query.
    consumerIdExpr: Fragment = fr"consumerid"
  ): Fragment = {
    val simpleConditions = List(
      filters.consumerId.map(v => consumerIdExpr ++ fr" = $v").map(fr"AND " ++ _),
      filters.userId.map(v => fr"AND " ++ resolvedUserIdExpr ++ fr" = $v"),
      filters.implementedByPartialFunction.map(v => fr"AND implementedbypartialfunction = $v"),
      filters.implementedInVersion.map(v => fr"AND implementedinversion = $v"),
      filters.url.map(v => fr"AND url = $v"),
      filters.appName.map(v => fr"AND appname = $v"),
      filters.verb.map(v => fr"AND verb = $v"),
      filters.correlationId.map(v => fr"AND correlationid = $v"),
      filters.httpStatusCode.map(v => fr"AND httpcode = $v"),
      filters.anon.flatMap {
        case true => Some(fr"AND userid = 'null'")
        case false => Some(fr"AND userid != 'null'")
      }
    ).flatten

    // Handle exclude/include app names
    val appNameCondition = if (isNewVersion) {
      filters.includeAppNames.filter(_.nonEmpty).map { names =>
        buildInClause("appname", names)
      }
    } else {
      filters.excludeAppNames.filter(_.nonEmpty).map { names =>
        buildNotInClause("appname", names)
      }
    }

    // Handle exclude/include implemented by partial functions
    val partialFunctionCondition = if (isNewVersion) {
      filters.includeImplementedByPartialFunctions.filter(_.nonEmpty).map { names =>
        buildInClause("implementedbypartialfunction", names)
      }
    } else {
      filters.excludeImplementedByPartialFunctions.filter(_.nonEmpty).map { names =>
        buildNotInClause("implementedbypartialfunction", names)
      }
    }

    // Handle exclude/include URL patterns
    val urlPatternCondition = if (isNewVersion) {
      filters.includeUrlPatterns.filter(_.nonEmpty).map { patterns =>
        buildLikeClause("url", patterns)
      }
    } else {
      filters.excludeUrlPatterns.filter(_.nonEmpty).map { patterns =>
        buildNotLikeClause("url", patterns)
      }
    }

    val allConditions = simpleConditions ++
      appNameCondition.toList ++
      partialFunctionCondition.toList ++
      urlPatternCondition.toList

    allConditions.foldLeft(fr"")(_ ++ _)
  }

  /**
   * Build a NOT IN clause for excluding values.
   */
  private def buildNotInClause(column: String, values: List[String]): Fragment = {
    if (values.isEmpty) {
      fr""
    } else {
      val columnFr = Fragment.const(column)
      val valueFragments = values.map(v => fr"$v")
      val inList = valueFragments.reduceLeft((a, b) => a ++ fr"," ++ b)
      fr"AND" ++ columnFr ++ fr"NOT IN (" ++ inList ++ fr")"
    }
  }

  /**
   * Build an IN clause for including values.
   */
  private def buildInClause(column: String, values: List[String]): Fragment = {
    if (values.isEmpty) {
      fr""
    } else {
      val columnFr = Fragment.const(column)
      val valueFragments = values.map(v => fr"$v")
      val inList = valueFragments.reduceLeft((a, b) => a ++ fr"," ++ b)
      fr"AND" ++ columnFr ++ fr"IN (" ++ inList ++ fr")"
    }
  }

  /**
   * Build a NOT LIKE clause for excluding URL patterns.
   */
  private def buildNotLikeClause(column: String, patterns: List[String]): Fragment = {
    if (patterns.isEmpty || (patterns.size == 1 && patterns.head.isEmpty)) {
      fr""
    } else {
      val columnFr = Fragment.const(column)
      val notLikeConditions = patterns.filter(_.nonEmpty).map { pattern =>
        columnFr ++ fr"NOT LIKE $pattern"
      }
      if (notLikeConditions.isEmpty) {
        fr""
      } else {
        fr"AND (" ++ notLikeConditions.reduceLeft((a, b) => a ++ fr"AND" ++ b) ++ fr")"
      }
    }
  }

  /**
   * Build a LIKE clause for including URL patterns.
   */
  private def buildLikeClause(column: String, patterns: List[String]): Fragment = {
    if (patterns.isEmpty || (patterns.size == 1 && patterns.head.isEmpty)) {
      fr""
    } else {
      val columnFr = Fragment.const(column)
      val likeConditions = patterns.filter(_.nonEmpty).map { pattern =>
        columnFr ++ fr"LIKE $pattern"
      }
      if (likeConditions.isEmpty) {
        fr""
      } else {
        fr"AND (" ++ likeConditions.reduceLeft((a, b) => a ++ fr"OR" ++ b) ++ fr")"
      }
    }
  }
}

/**
 * Filter options for metrics queries.
 */
case class MetricsQueryFilters(
  consumerId: Option[String] = None,
  userId: Option[String] = None,
  url: Option[String] = None,
  appName: Option[String] = None,
  implementedByPartialFunction: Option[String] = None,
  implementedInVersion: Option[String] = None,
  verb: Option[String] = None,
  anon: Option[Boolean] = None,
  correlationId: Option[String] = None,
  httpStatusCode: Option[Int] = None,
  excludeAppNames: Option[List[String]] = None,
  includeAppNames: Option[List[String]] = None,
  excludeUrlPatterns: Option[List[String]] = None,
  includeUrlPatterns: Option[List[String]] = None,
  excludeImplementedByPartialFunctions: Option[List[String]] = None,
  includeImplementedByPartialFunctions: Option[List[String]] = None
)

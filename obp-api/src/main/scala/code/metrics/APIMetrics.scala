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

import java.util.{Calendar, Date}
import code.api.util.{APIUtil, CallContext, OBPQueryParam}
import code.api.util.APIUtil.{HTTPParam, createQueriesByHttpParamsFuture}
import code.api.util.ErrorMessages.AggregateMetricsDateRangeTooLong
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.common.Box
import net.liftweb.util.SimpleInjector

import scala.concurrent.Future

object APIMetrics extends SimpleInjector {

  val apiMetrics = new Inject(() => buildOne) {}

  def buildOne: APIMetrics =
    APIUtil.getPropsAsBoolValue("allow_elasticsearch", false) &&
      APIUtil.getPropsAsBoolValue("allow_elasticsearch_metrics", false) match {
        case false => MappedMetrics
        case true => ElasticsearchMetrics
    }

  /**
   * Returns a Date which is at the start of the day of the date
   * of the metric. Useful for implementing getAllGroupedByDay
   * @param metric
   * @return
   */
  def getMetricDay(metric : APIMetric) : Date = {
    val cal = Calendar.getInstance()
    cal.setTime(metric.getDate())
    cal.set(Calendar.HOUR_OF_DAY,0)
    cal.set(Calendar.MINUTE,0)
    cal.set(Calendar.SECOND,0)
    cal.set(Calendar.MILLISECOND,0)
    cal.getTime
  }

  // Inject default from_date so metrics queries don't hit all rows since epoch.
  // Shared by every endpoint that reads metrics (GET /management/metrics,
  // GET /management/aggregate-metrics, GET /my/metrics, ...).
  def applyMetricsFromDateDefault(httpParams: List[HTTPParam]): List[HTTPParam] = {
    val hasFromDate = httpParams.exists(p => p.name == "from_date" || p.name == "obp_from_date")
    if (hasFromDate) httpParams
    else {
      val stableBoundary = APIUtil.getPropsAsIntValue("MappedMetrics.stable.boundary.seconds", 600)
      val defaultFromDate = new Date(System.currentTimeMillis() - ((stableBoundary - 1) * 1000L))
      HTTPParam("from_date", List(APIUtil.DateWithMsFormat.format(defaultFromDate))) :: httpParams
    }
  }

  /**
   * This keeps one aggregate-metrics call to at most MetricsProps.aggregateMetricsMaxDays days of
   * metrics. An aggregate reads every metric row in its range, so a call covering months of
   * metrics ran past the endpoint timeout and held a database connection the whole time.
   *
   * A request without from_date gets one that many days before its end: to_date, or now when
   * to_date is absent. It is rounded down to the minute so repeated calls share a cache key. A
   * request whose range is longer than the limit fails with 400. The end of the range counts as
   * now at the latest, because there are no metrics after now. A date that cannot be parsed is
   * left alone here, so the usual date format error reports it.
   */
  def limitAggregateMetricsWindow(httpParams: List[HTTPParam], callContext: Option[CallContext]): Future[List[HTTPParam]] = {
    val maxDays = MetricsProps.aggregateMetricsMaxDays
    val maxMillis = maxDays * 24L * 60 * 60 * 1000
    val now = System.currentTimeMillis()
    val hasFromDate = httpParams.exists(p => p.name == "from_date" || p.name == "obp_from_date")
    val hasToDate = httpParams.exists(p => p.name == "to_date" || p.name == "obp_to_date")
    val endMillis: Option[Long] =
      if (hasToDate) APIUtil.getToDate(httpParams).toOption.map(to => math.min(to.value.getTime, now))
      else Some(now)
    if (!hasFromDate) {
      val withFromDate = endMillis.map { end =>
        val fromMillis = end - maxMillis
        val fromDate = new Date(fromMillis - fromMillis % 60000L)
        HTTPParam("from_date", List(APIUtil.DateWithMsFormat.format(fromDate))) :: httpParams
      }.getOrElse(httpParams)
      Future.successful(withFromDate)
    } else {
      val fromMillis = APIUtil.getFromDate(httpParams).toOption.map(_.value.getTime)
      val tooLong = (fromMillis, endMillis) match {
        case (Some(from), Some(end)) => end - from > maxMillis
        case _ => false
      }
      code.util.Helper.booleanToFuture(
        s"$AggregateMetricsDateRangeTooLong The longest range allowed is $maxDays days.", 400, callContext
      )(!tooLong).map(_ => httpParams)
    }
  }

  // One shared fetch path for metrics-reading endpoints: builds OBPQueryParams
  // from the http params (with the from_date default applied) and runs the query.
  // lockedUserIds pins the user filter server-side (for self-service endpoints
  // like GET /my/metrics); when set it overrides anything in httpParams.
  def getMetricsFromHttpParams(
      httpParams: List[HTTPParam],
      callContext: Option[CallContext],
      lockedUserIds: Option[List[String]] = None
  ): Future[(List[APIMetric], Option[CallContext])] = {
    // The lock replaces any caller-supplied user filter outright: the ids are
    // server-resolved (e.g. the human plus their consent-agents for /my/metrics)
    // and nothing from the request may widen or narrow them.
    val effectiveParams = lockedUserIds match {
      case Some(_) => httpParams.filterNot(_.name == "user_id")
      case None => httpParams
    }
    for {
      (obpQueryParams, cc) <- createQueriesByHttpParamsFuture(
        applyMetricsFromDateDefault(effectiveParams), callContext)
      lockedParams = lockedUserIds match {
        case Some(userIds) =>
          code.api.util.OBPUserIds(userIds) :: obpQueryParams.filterNot(_.isInstanceOf[code.api.util.OBPUserId])
        case None => obpQueryParams
      }
      metrics <- Future(apiMetrics.vend.getAllMetrics(lockedParams))
    } yield (metrics, cc)
  }

}

trait APIMetrics {

  def saveMetric(userId: String,
                 url: String,
                 date: Date,
                 duration: Long,
                 userName: String,
                 appName: String,
                 developerEmail: String,
                 consumerId: String,
                 implementedByPartialFunction: String,
                 implementedInVersion: String,
                 verb: String,
                 httpCode: Option[Int],
                 correlationId: String,
                 responseBody: String,
                 sourceIp: String,
                 targetIp: String,
                 forwardedFor: String,
                 apiInstanceId: String,
                 consentReferenceId: String,
                 certificateTrust: String,
                 certificateTrustDetail: String,
                 authType: String,
                 // The URL called under a Domain API (CallContext.domainApiUrl); null for every other call.
                 domainApiUrl: String = null): Unit

  def saveMetricsArchive(primaryKey: Long,
                         userId: String,
                         url: String,
                         date: Date,
                         duration: Long,
                         userName: String,
                         appName: String,
                         developerEmail: String,
                         consumerId: String,
                         implementedByPartialFunction: String,
                         implementedInVersion: String,
                         verb: String,
                         httpCode: Option[Int],
                         correlationId: String,
                         responseBody: String,
                         sourceIp: String,
                         targetIp: String,
                         forwardedFor: String,
                         apiInstanceId: String,
                         consentReferenceId: String,
                         certificateTrust: String,
                         certificateTrustDetail: String,
                         authType: String,
                         domainApiUrl: String = null
                        ): Boolean

//  //TODO: ordering of list? should this be by date? currently not enforced
//  def getAllGroupedByUrl() : Map[String, List[APIMetric]]
//
//  //TODO: ordering of list? should this be alphabetically by url? currently not enforced
//  def getAllGroupedByDay() : Map[Date, List[APIMetric]]
//
//  //TODO: ordering of list? should this be alphabetically by url? currently not enforced
//  def getAllGroupedByUserId() : Map[String, List[APIMetric]]

  def getAllMetrics(queryParams: List[OBPQueryParam]): List[APIMetric]

  /**
   * 
   * @param queryParams
   * @param isNewVersion from V510, we change the queryParams, use includeXxx instead of excludeXxxx, so add this flag 
   * @return
   */
  def getAllAggregateMetricsFuture(queryParams: List[OBPQueryParam], isNewVersion: Boolean): Future[Box[List[AggregateMetrics]]]
  
  def getTopApisFuture(queryParams: List[OBPQueryParam]): Future[Box[List[TopApi]]]
  
  def getTopConsumersFuture(queryParams: List[OBPQueryParam]): Future[Box[List[TopConsumer]]]

  def getTopUsersFuture(queryParams: List[OBPQueryParam]): Future[Box[List[TopUser]]]

  // Like getTopConsumersFuture but grouped by metric.consumerid (v3.1.0's version joins on
  // app NAME, which drops unmatched rows and fans out on duplicate names). Row count for a
  // window matches AggregateMetrics.distinctConsumerCount by construction.
  def getTopConsumersByConsumerIdFuture(queryParams: List[OBPQueryParam]): Future[Box[List[TopConsumer]]]

  // The error count and 95th percentile of the calls getAllAggregateMetricsFuture counts.
  def getAggregateMetricsErrorsFuture(queryParams: List[OBPQueryParam], isNewVersion: Boolean): Future[Box[List[AggregateMetricsErrors]]]

  // One row per Consumer that made calls, for reports on each participant.
  def getAggregateMetricsByConsumerFuture(queryParams: List[OBPQueryParam]): Future[Box[List[ConsumerAggregateMetrics]]]

  def bulkDeleteMetrics(): Boolean

}

trait APIMetric {

  def getMetricId() : Long
  def getUrl() : String
  def getDate() : Date
  def getDuration(): Long
  def getUserId() : String
  def getUserName() : String
  def getAppName() : String
  def getDeveloperEmail() : String
  def getConsumerId() : String
  def getImplementedByPartialFunction() : String
  def getImplementedInVersion() : String
  def getVerb() : String
  def getHttpCode() : Int
  def getCorrelationId(): String
  def getResponseBody(): String
  def getSourceIp(): String
  def getTargetIp(): String
  def getForwardedFor(): String
  // The path and query string called under a Domain API, before it was rewritten to the OBP URL in
  // getUrl. Null for every call that did not come through a Domain API.
  def getDomainApiUrl(): String
  def getApiInstanceId(): String
  def getConsentReferenceId(): String
  def getCertificateTrust(): String
  def getCertificateTrustDetail(): String
  // Authentication scheme of the call — "Consent", "OAuth2", "OAuth1", "DirectLogin",
  // "GatewayLogin", "DAuth", "Anonymous" or "Other". Scheme only, never credentials.
  def getAuthType(): String

}

case class OBPUrlQueryParams(
  startDate: Date,
  endDate: Date,
  consumerId: String,
  userId: String,
  url: String,
  appName: String,
  implementedByPartialFunction: String,
  implementedInVersion: String,
  verb: String,
  anon: String,
  correlationId: String,
  duration: String,
  excludeAppNames: String,
  excludeUrlPattern: String,
  excludeImplementedByPartialfunctions: String
)

case class AggregateMetrics(
  totalCount: Int,
  avgResponseTime: Double,
  minResponseTime: Double,
  maxResponseTime: Double,
  // Distinct humans behind the calls: consent-borne rows are attributed to the granting
  // (on-behalf-of) user via the consent table, mirroring CallContext.onBehalfOfUserId.
  distinctUserCount: Int,
  distinctConsumerCount: Int,
  // Calls that arrived under a consent (metric.consent_reference_id not null), and how many
  // distinct consents were exercised in the window.
  consentCallCount: Int,
  distinctConsentCount: Int
)

// Calls answered with HTTP status 400 or above, and the 95th percentile duration in ms.
case class AggregateMetricsErrors(
  errorCount: Int,
  percentile95ResponseTime: Double
)

// The calls one Consumer made in a period.
case class ConsumerAggregateMetrics(
  consumerId: String,
  totalCount: Int,
  errorCount: Int,
  avgResponseTime: Double,
  percentile95ResponseTime: Double
)

case class TopApi(
  count: Int,
  ImplementedByPartialFunction: String,
  implementedInVersion: String
)


case class TopConsumer(
  count: Int,
  consumerId: String,
  appName: String,
  developerEmail: String
)

// One distinct user and their call count. On-behalf-of aware: consent-borne calls are
// attributed to the granting human via the consent table (see buildTopUsersQuery), so the
// row count for a window matches AggregateMetrics.distinctUserCount.
case class TopUser(
  count: Int,
  userId: String,
  userName: String
)
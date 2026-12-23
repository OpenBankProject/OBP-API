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
package code.api.v7_0_0

import code.api.Constant.ApiPathZero
import code.api.util.APIUtil.{EmptyBody, ResourceDoc, Http4sRoute}
import code.api.util.ApiRole._
import code.api.util.ApiTag._
import code.api.util.ErrorMessages._
import code.api.util.http4s.Http4sRequestAttributes.EndpointHelpers
import code.api.util.newstyle.RegulatedEntityNewStyle.getRegulatedEntitiesNewStyle
import code.api.util.{APIUtil, CustomJsonFormats}
import code.metrics.PolicyStatistics
import code.util.Helper
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.util.ApiVersion
import org.http4s._
import org.http4s.dsl.io._
import org.json4s.Formats

import java.time.{YearMonth, ZoneOffset}
import java.time.temporal.ChronoUnit
import scala.collection.mutable.ArrayBuffer
import scala.concurrent.Future
import scala.util.Try

/** One group of the policy statistics: a month, a participant type, a use case and a count. */
case class PolicyStatisticsGroupJsonV700(month: String, participant_type: String, use_case: String, count: Long)

/** Anonymised usage statistics for policy work, with the groups that were too small left out. */
case class PolicyStatisticsJsonV700(
  from_month: String,
  to_month: String,
  minimum_group_size: Int,
  api_calls: List[PolicyStatisticsGroupJsonV700],
  suppressed_api_call_groups: Int,
  consents: List[PolicyStatisticsGroupJsonV700],
  suppressed_consent_groups: Int
)

/**
 * This object holds the v7.0.0 endpoint that gives anonymised usage statistics for policy work: API
 * calls and consents by participant type, use case and month (see [[code.metrics.PolicyStatistics]]).
 *
 * It is declared in its own object to keep Http4s700's initialiser under the JVM's 64KB method limit.
 */
object Http4s700PolicyStatistics {

  implicit val formats: Formats = CustomJsonFormats.formats

  private val implementedInApiVersion = ApiVersion.v7_0_0
  private val prefixPath = Root / ApiPathZero.toString / implementedInApiVersion.toString

  val resourceDocs = ArrayBuffer[ResourceDoc]()

  private val MaxMonthsApart = 24

  // The use case of an endpoint is its first API tag; static docs do not change after start-up
  private lazy val useCaseByFunction: Map[String, String] =
    APIUtil.allStaticResourceDocs
      .groupBy(_.partialFunctionName)
      .flatMap { case (name, docs) => docs.flatMap(_.tags.headOption).headOption.map(tag => name -> tag.tag) }

  private def useCaseOf(function: String): String = useCaseByFunction.getOrElse(function, PolicyStatistics.OtherUseCase)

  private def toJson(groups: List[PolicyStatistics.Group]): List[PolicyStatisticsGroupJsonV700] =
    groups.map(g => PolicyStatisticsGroupJsonV700(g.month, g.participantType, g.useCase, g.count))

  private val policyStatisticsExample = PolicyStatisticsJsonV700(
    from_month = "2026-01",
    to_month = "2026-03",
    minimum_group_size = 10,
    api_calls = List(PolicyStatisticsGroupJsonV700("2026-01", "PSD_AISP", "Account", 1250)),
    suppressed_api_call_groups = 3,
    consents = List(PolicyStatisticsGroupJsonV700("2026-01", "PSD_AISP", "ReadAccountsBerlinGroup", 42)),
    suppressed_consent_groups = 1
  )

  // Route: GET /obp/v7.0.0/management/policy-statistics
  lazy val getPolicyStatistics: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "management" / "policy-statistics" =>
      EndpointHelpers.withUser(req) { (_, cc) =>
        val params = req.uri.query.params
        val thisMonth = YearMonth.now(ZoneOffset.UTC)
        // A missing month defaults to the last twelve months, up to and including this one
        val toMonth = params.get("to_month").map(m => Try(YearMonth.parse(m.trim)).toOption).getOrElse(Some(thisMonth))
        val fromMonth = params.get("from_month").map(m => Try(YearMonth.parse(m.trim)).toOption)
          .getOrElse(toMonth.map(_.minusMonths(11)))
        val minimum = PolicyStatistics.minimumGroupSize
        for {
          _ <- Helper.booleanToFuture(InvalidPolicyStatisticsMonths, failCode = 400, cc = Some(cc)) {
            (fromMonth, toMonth) match {
              case (Some(from), Some(to)) => !from.isAfter(to) && ChronoUnit.MONTHS.between(from, to) < MaxMonthsApart
              case _ => false
            }
          }
          (from, to) = PolicyStatistics.monthRange(fromMonth.get, toMonth.get)
          (entities, _) <- getRegulatedEntitiesNewStyle(Some(cc))
          (callRows, consents) <- Future((PolicyStatistics.apiCallRows(from, to), PolicyStatistics.consentsCreated(from, to)))
          consumerIds = callRows.flatMap(_._1).toSet ++ consents.flatMap(c => Option(c.consumerId))
          participantTypes <- Future(PolicyStatistics.participantTypes(consumerIds, entities))
        } yield {
          val typeOf = (id: String) => participantTypes.getOrElse(id, PolicyStatistics.NotARegulatedEntity)
          val calls = PolicyStatistics.suppress(PolicyStatistics.apiCallGroups(callRows, typeOf, useCaseOf), minimum)
          val consentGroups = PolicyStatistics.suppress(PolicyStatistics.consentGroups(consents, typeOf), minimum)
          PolicyStatisticsJsonV700(
            from_month = fromMonth.get.toString,
            to_month = toMonth.get.toString,
            minimum_group_size = minimum,
            api_calls = toJson(calls.groups),
            suppressed_api_call_groups = calls.suppressedGroups,
            consents = toJson(consentGroups.groups),
            suppressed_consent_groups = consentGroups.suppressedGroups
          )
        }
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getPolicyStatistics),
    "GET",
    "/management/policy-statistics",
    "Get Policy Statistics",
    s"""Get anonymised usage statistics for policy work, such as a regulator's or a central bank's reports.
       |
       |The response counts API calls and consents by month, by participant type and by use case. It holds
       |no Customer, User or Consumer identifiers.
       |
       |- `participant_type` is the licence type (`entity_type`) of the Regulated Entity whose certificate
       |  the calling Consumer presents. A Consumer that matches no Regulated Entity is counted as
       |  `${PolicyStatistics.NotARegulatedEntity}`, and an entity with no type as `${PolicyStatistics.UnknownLicenceType}`.
       |- `use_case` of an API call is the first API tag of the endpoint called. `use_case` of a consent is each
       |  permission it grants: a view, a Role or a Berlin Group access kind. A consent that grants several
       |  permissions is counted once under each of them. `${PolicyStatistics.OtherUseCase}` is used when there is none.
       |- `month` is the month the call was made or the consent was created, as YYYY-MM.
       |
       |A group counted fewer times than `minimum_group_size` is left out, so that a small group cannot point to
       |one person or one firm. `suppressed_api_call_groups` and `suppressed_consent_groups` say how many groups
       |were left out, but not their counts. The property `policy_statistics.minimum_group_size` sets the
       |minimum. It is ${PolicyStatistics.DefaultMinimumGroupSize} by default.
       |
       |Query parameters:
       |
       |- `from_month`: the first month counted, as YYYY-MM. It defaults to eleven months before `to_month`.
       |- `to_month`: the last month counted, as YYYY-MM. It defaults to this month.
       |
       |The two months may be at most $MaxMonthsApart months apart.
       |""".stripMargin,
    EmptyBody,
    policyStatisticsExample,
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidPolicyStatisticsMonths, InvalidConnectorResponse, UnknownError),
    List(apiTagMetric, apiTagConsent),
    Some(List(canGetPolicyStatistics)),
    http4sPartialFunction = Some(getPolicyStatistics)
  )
}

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

import java.util.Date

import code.api.Constant.ApiPathZero
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.{customerWithAttributesJsonV600, metricJsonV600, userAttributeResponseJsonV510}
import code.api.cache.Caching
import code.api.util.APIUtil.{EmptyBody, Http4sRoute, ResourceDoc, getPropsAsIntValue}
import code.api.util.ApiTag._
import code.api.util.ErrorMessages._
import code.api.util.http4s.Http4sRequestAttributes.EndpointHelpers
import code.api.util.{CallContext, CustomJsonFormats, NewStyle}
import code.api.v5_1_0.{JSONFactory510, UserAttributeResponseJsonV510}
import code.api.v6_0_0.{CustomerWithAttributesJsonV600, JSONFactory600, MetricJsonV600, UserV600}
import code.api.v7_0_0.JSONFactory700.UserJsonV700
import code.bankconnectors.Connector
import code.consent.{Consents, MappedConsent}
import code.dynamicentityauditchain.DynamicEntityAuditEntry
import code.metrics.MappedMetric
import code.util.Helper
import code.util.Helper.MdcLoggable
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model.User
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.mapper.{By, Descending, MaxRows, OrderBy}
import org.http4s._
import org.http4s.dsl.io._
import org.json4s.Formats

import scala.collection.mutable.ArrayBuffer
import scala.concurrent.Future
import scala.concurrent.duration._

/** One Consent the User gave, without its token: the export is not a way to use the Consent. */
case class PersonalDataConsentJsonV700(
  consent_id: String,
  consent_reference_id: String,
  consumer_id: String,
  status: String,
  api_standard: String,
  api_version: String,
  created_date: Option[Date],
  valid_until: Option[Date],
  last_action_date: Option[Date]
)

/** One Dynamic Entity audit entry about the User, with the chain it belongs to. */
case class PersonalDataAuditEntryJsonV700(chain_id: String, entry: DynamicEntityAuditEntryJsonV700)

case class PersonalDataJsonV700(
  user: UserJsonV700,
  user_attributes: List[UserAttributeResponseJsonV510],
  personal_data_fields: List[UserAttributeResponseJsonV510],
  consents: List[PersonalDataConsentJsonV700],
  customers: List[CustomerWithAttributesJsonV600],
  metrics: List[MetricJsonV600],
  audit_entries: List[PersonalDataAuditEntryJsonV700],
  limit: Int,
  offset: Int,
  exported_at: Date
)

/**
 * GET /my/personal-data: everything OBP-API holds about the calling User, in one answer, so that a person
 * can exercise their right of access under data protection law (for example Ghana's Data Protection Act 843).
 *
 * Declared in its own object to keep Http4s700's initialiser under the JVM's 64KB method limit.
 */
object Http4s700MyPersonalData extends MdcLoggable {

  implicit val formats: Formats = CustomJsonFormats.formats

  private val implementedInApiVersion = ApiVersion.v7_0_0
  private val prefixPath = Root / ApiPathZero.toString / implementedInApiVersion.toString

  val resourceDocs = ArrayBuffer[ResourceDoc]()

  val defaultLimit = 50
  val maximumLimit = 500

  // How long one User's export is kept in memory, so repeated calls are cheap; 0 turns it off.
  private def cacheTtlSeconds: Int = getPropsAsIntValue("my_personal_data.cache.ttl.seconds", 60)

  /** The limit and offset from the URL, or None when either is not a whole number in range. */
  private[v7_0_0] def paging(params: Map[String, collection.Seq[String]]): Option[(Int, Int)] = {
    def intParam(name: String, default: Int): Option[Int] =
      params.get(name).flatMap(_.headOption) match {
        case None => Some(default)
        case Some(text) => scala.util.Try(text.trim.toInt).toOption
      }
    for {
      limit <- intParam("limit", defaultLimit) if limit >= 1 && limit <= maximumLimit
      offset <- intParam("offset", 0) if offset >= 0
    } yield (limit, offset)
  }

  private def consentJson(c: MappedConsent): PersonalDataConsentJsonV700 =
    PersonalDataConsentJsonV700(
      consent_id = c.consentId,
      consent_reference_id = c.consentReferenceId,
      consumer_id = c.consumerId,
      status = c.status,
      api_standard = c.apiStandard,
      api_version = c.apiVersion,
      created_date = Option(c.creationDateTime),
      valid_until = Option(c.validUntil),
      last_action_date = Option(c.lastActionDate)
    )

  // Entries the User made, and entries about records that belong to them, newest first.
  private def auditEntries(userId: String, limit: Int, offset: Int): List[PersonalDataAuditEntryJsonV700] = {
    val rows = offset + limit
    val madeByUser = DynamicEntityAuditEntry.findAll(
      By(DynamicEntityAuditEntry.UserId, userId), OrderBy(DynamicEntityAuditEntry.RecordedAtMillis, Descending), MaxRows(rows))
    val ownedByUser = DynamicEntityAuditEntry.findAll(
      By(DynamicEntityAuditEntry.OwnerUserId, userId), OrderBy(DynamicEntityAuditEntry.RecordedAtMillis, Descending), MaxRows(rows))
    (madeByUser ++ ownedByUser)
      .distinctBy(_.id.get)
      .sortBy(e => -e.RecordedAtMillis.get)
      .slice(offset, offset + limit)
      // A record's content is given only when it is the User's own, never another person's.
      .map(e => PersonalDataAuditEntryJsonV700(e.ChainId.get,
        JSONFactory700DynamicEntityAuditChains.createEntryJson(e, withData = e.OwnerUserId.get == userId)))
  }

  private def export(user: User, limit: Int, offset: Int, cc: CallContext): Future[PersonalDataJsonV700] =
    for {
      entitlements <- NewStyle.function.getEntitlementsByUserId(user.userId, Some(cc))
      (attributes, _) <- NewStyle.function.getUserAttributes(user.userId, Some(cc))
      consents <- Future(Consents.consentProvider.vend.getConsentsByUser(user.userId))
      customers <- Connector.connector.vend.getCustomersByUserId(user.userId, Some(cc)).map(_.map(_._1).openOr(Nil))
      (withAttributes, _) <-
        if (customers.isEmpty) Future.successful((Nil, Some(cc)))
        else NewStyle.function.getCustomerAttributesForCustomers(customers, Some(cc))
      metrics <- Future(MappedMetric.findAll(
        By(MappedMetric.userId, user.userId), OrderBy(MappedMetric.date, Descending), MaxRows(offset + limit)).drop(offset))
      audit <- Future(auditEntries(user.userId, limit, offset))
    } yield {
      val (personal, other) = attributes.partition(_.isPersonal)
      PersonalDataJsonV700(
        user = JSONFactory700.createUserJsonV700(UserV600(user, entitlements, None), None),
        user_attributes = other.map(JSONFactory510.createUserAttributeJson),
        personal_data_fields = personal.map(JSONFactory510.createUserAttributeJson),
        consents = consents.map(consentJson),
        customers = withAttributes.map(ca => JSONFactory600.createCustomerWithAttributesJson(ca.customer, ca.attributes)),
        metrics = JSONFactory600.createMetricsJsonV600(metrics).metrics,
        audit_entries = audit,
        limit = limit,
        offset = offset,
        exported_at = new Date()
      )
    }

  // Route: GET /obp/v7.0.0/my/personal-data
  lazy val getMyPersonalData: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "my" / "personal-data" =>
      EndpointHelpers.withUser(req) { (user, cc) =>
        val pageOption = paging(req.uri.query.multiParams)
        for {
          // An agent acting under a Consent never gets the whole record of the person it acts for.
          _ <- Helper.booleanToFuture(
            s"$ConsentMyResourcesMissing A Consent cannot grant the export of personal data.", 403, Some(cc)) {
            !user.isConsentUser
          }
          _ <- Helper.booleanToFuture(
            s"$InvalidUrlParameters limit must be a whole number from 1 to $maximumLimit, and offset a whole number from 0.",
            400, Some(cc)) { pageOption.isDefined }
          (limit, offset) = pageOption.get
          cacheKey = s"code.api.v7_0_0.Http4s700MyPersonalData.export:${user.userId}:$limit:$offset"
          result <- Caching.memoizeWithImMemory(Some(cacheKey))(cacheTtlSeconds.seconds) { export(user, limit, offset, cc) }
        } yield {
          // The request itself is also kept as a metric row, OBP-API's record of every call.
          logger.info(s"Personal data export: user_id ${user.userId}, correlation_id ${cc.correlationId}, " +
            s"limit $limit, offset $offset")
          result
        }
      }
  }

  private val example = PersonalDataJsonV700(
    user = JSONFactory700.userJsonV700Example,
    user_attributes = List(userAttributeResponseJsonV510.copy(is_personal = false)),
    personal_data_fields = List(userAttributeResponseJsonV510),
    consents = List(PersonalDataConsentJsonV700(
      consent_id = "9d429899-24f5-42c8-8565-943ffa6a7947",
      consent_reference_id = "1234",
      consumer_id = "7uy8a7e4-6d02-40e3-a129-0b2bf89de8uh",
      status = "ACCEPTED",
      api_standard = "obp",
      api_version = "v7.0.0",
      created_date = Some(code.api.util.APIUtil.DateWithSecondsExampleObject),
      valid_until = Some(code.api.util.APIUtil.DateWithSecondsExampleObject),
      last_action_date = Some(code.api.util.APIUtil.DateWithSecondsExampleObject)
    )),
    customers = List(customerWithAttributesJsonV600),
    metrics = List(metricJsonV600),
    audit_entries = List(PersonalDataAuditEntryJsonV700("5e1b0b3e-6a2f-4b4f-9a43-2f1d3c4b5a69",
      JSONFactory700DynamicEntityAuditChains.dynamicEntityAuditEntryJsonV700Example)),
    limit = defaultLimit,
    offset = 0,
    exported_at = code.api.util.APIUtil.DateWithSecondsExampleObject
  )

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getMyPersonalData),
    "GET",
    "/my/personal-data",
    "Get My Personal Data",
    s"""Returns everything OBP-API holds about the calling User, in one answer. A person can use it to exercise their
       |right of access under data protection law, for example Ghana's Data Protection Act, 2012 (Act 843).
       |
       |The answer holds:
       |
       |* `user`: the User record, with the Entitlements (Roles) the User holds.
       |* `user_attributes` and `personal_data_fields`: the User's attributes. The personal data fields are the
       |  ones the User manages at `/my/personal-data-fields`.
       |* `consents`: the Consents the User gave. Their tokens are left out, so the export cannot be used to call
       |  OBP-API as the Consent.
       |* `customers`: the Customers linked to the User, at every Bank, each with its Customer Attributes.
       |* `metrics`: the User's own API calls, newest first.
       |* `audit_entries`: the Dynamic Entity audit entries made by the User or about records that belong to the
       |  User, newest first. A record's content is given only when the record belongs to the User.
       |
       |Metrics and audit entries can be many, so they are paged: `limit` (from 1 to $maximumLimit, $defaultLimit by
       |default) and `offset` (from 0, 0 by default) apply to each of them. Ask for the next page with a larger
       |`offset`. Any other value of `limit` or `offset` gets 400.
       |
       |No Role is needed: a User can only ever see their own data here. A consent user (an agent acting under a
       |Consent) gets 403, because a Consent cannot grant the export of the whole record of the person it acts for.
       |
       |OBP-API keeps the answer for a short time (`my_personal_data.cache.ttl.seconds`, 60 seconds by default),
       |so a change made just before may show only after that time. Each export is recorded, like every call, as a
       |metric row with the User and the correlation id, and is also written to the log.
       |
       |To correct personal data, use the `/my` endpoints, for example `PUT /my/personal-data-fields/USER_ATTRIBUTE_ID`.
       |To erase it, see the Glossary item Data Subject Requests.
       |
       |Authentication is required.""".stripMargin,
    EmptyBody,
    example,
    List($AuthenticatedUserIsRequired, ConsentMyResourcesMissing, InvalidUrlParameters, UnknownError),
    List(apiTagUser),
    None,
    http4sPartialFunction = Some(getMyPersonalData)
  )
}

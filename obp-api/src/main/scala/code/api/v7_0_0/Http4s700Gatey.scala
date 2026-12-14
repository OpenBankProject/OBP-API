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

import code.api.Constant.{ApiPathZero, DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID}
import code.api.util.APIUtil.{EmptyBody, Http4sRoute, ResourceDoc, isBankIdWhereRolesCanBeHeld, unboxFullOrFail}
import code.api.util.ApiRole._
import code.api.util.ApiTag._
import code.api.util.ErrorMessages._
import code.api.util.http4s.Http4sRequestAttributes.{EndpointHelpers, RequestOps}
import code.api.util.{APIUtil, ApiVersionUtils, CallContext, CustomJsonFormats, Glossary, NewStyle}
import code.gatey.{GateyDocs, GateyLimitTrait, GateyLimitValues, GateyLimits}
import code.util.Helper
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model.BankId
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.common.{Empty, Full}
import org.http4s._
import org.http4s.dsl.io._
import org.json4s.Formats

import java.util.Date
import scala.collection.mutable.ArrayBuffer
import scala.concurrent.Future

case class PostGateyLimitJsonV700(
  user_id: Option[String],
  bank_id: Option[String],
  unit: String,
  model_group: Option[String],
  per_minute: Long,
  per_hour: Long,
  per_day: Long,
  per_month: Long,
  max_concurrent_streams: Long,
  from_date: Date,
  to_date: Date
)

case class GateyLimitJsonV700(
  gatey_limit_id: String,
  consumer_id: String,
  user_id: Option[String],
  bank_id: Option[String],
  unit: String,
  model_group: Option[String],
  per_minute: Long,
  per_hour: Long,
  per_day: Long,
  per_month: Long,
  max_concurrent_streams: Long,
  from_date: Date,
  to_date: Date,
  created_by_user_id: String,
  created_at: Date,
  updated_at: Date
)

case class GateyLimitsJsonV700(gatey_limits: List[GateyLimitJsonV700])

case class GateyAccessJsonV700(
  consumer_id: String,
  consumer_name: String,
  user_id: Option[String],
  application_only: Boolean,
  bank_id: String,
  can_use_gatey: Boolean,
  held_by: MyRoleHeldByJsonV700,
  scopes_required: Boolean,
  cost_currency: String,
  limits: List[GateyLimitJsonV700]
)

case class ScannedApiVersionJsonV700(
  url_prefix: String,
  api_standard: String,
  api_short_version: String,
  fully_qualified_version: String,
  is_active: Boolean,
  served_at: Option[String]
)

case class ScannedApiVersionsJsonV700(scanned_api_versions: List[ScannedApiVersionJsonV700])

/**
 * The v7.0.0 endpoints OBP-API offers for Gatey, the OBP AI Gateway, a separate service that carries requests to AI
 * models. OBP-API decides who may use Gatey and how much: Gatey asks Get My Gatey Access with the caller's own
 * token, and enforces the answer itself. Operators manage the limits with the Gatey limit endpoints.
 *
 * Declared in its own object to keep Http4s700's initialiser under the JVM's 64KB method limit.
 */
object Http4s700Gatey {

  implicit val formats: Formats = CustomJsonFormats.formats

  private val implementedInApiVersion = ApiVersion.v7_0_0
  private val prefixPath = Root / ApiPathZero.toString / implementedInApiVersion.toString

  val resourceDocs = ArrayBuffer[ResourceDoc]()

  private val glossaryLink = Glossary.getGlossaryItemLink("Gatey Access and Limits")

  def createGateyLimitJson(limit: GateyLimitTrait): GateyLimitJsonV700 = GateyLimitJsonV700(
    gatey_limit_id = limit.gateyLimitId,
    consumer_id = limit.consumerId,
    user_id = limit.userId,
    bank_id = limit.bankId,
    unit = limit.unit,
    model_group = limit.modelGroup,
    per_minute = limit.perMinute,
    per_hour = limit.perHour,
    per_day = limit.perDay,
    per_month = limit.perMonth,
    max_concurrent_streams = limit.maxConcurrentStreams,
    from_date = limit.fromDate,
    to_date = limit.toDate,
    created_by_user_id = limit.createdByUserId,
    created_at = limit.createdAtDate,
    updated_at = limit.updatedAtDate
  )

  /** The currency cost limits are counted in at this bank id: the bank's gatey_cost_currency attribute, or EUR. */
  private def costCurrency(bankId: String, cc: CallContext): Future[String] =
    if (bankId == DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID) Future.successful(GateyLimits.DefaultCostCurrency)
    else NewStyle.function.getBankAttributesByBank(BankId(bankId), Some(cc)).map { case (attributes, _) =>
      attributes.find(attribute => attribute.name == GateyLimits.CostCurrencyBankAttribute && !attribute.isActive.contains(false))
        .map(_.value.trim.toUpperCase).filter(_.nonEmpty).getOrElse(GateyLimits.DefaultCostCurrency)
    }

  /** The body checked: the bank id where it may be, the User if one is named, and the values themselves. */
  private def checked(body: PostGateyLimitJsonV700, cc: CallContext): Future[GateyLimitValues] = {
    val values = GateyLimitValues(
      userId = body.user_id.map(_.trim).filter(_.nonEmpty),
      bankId = body.bank_id.map(_.trim).filter(_.nonEmpty),
      unit = Option(body.unit).map(_.trim).getOrElse(""),
      modelGroup = body.model_group.map(_.trim).filter(_.nonEmpty),
      perMinute = body.per_minute,
      perHour = body.per_hour,
      perDay = body.per_day,
      perMonth = body.per_month,
      maxConcurrentStreams = body.max_concurrent_streams,
      fromDate = body.from_date,
      toDate = body.to_date
    )
    val problem = GateyLimits.problem(values)
    for {
      _ <- Helper.booleanToFuture(s"$InvalidGateyLimit${problem.getOrElse("")}", 400, Some(cc))(problem.isEmpty)
      _ <- Helper.booleanToFuture(InvalidGateyLimitBankId, 400, Some(cc)) {
        values.bankId.forall(bankId => bankId.nonEmpty && isBankIdWhereRolesCanBeHeld(bankId, Some(cc)))
      }
      _ <- values.userId match {
        case Some(userId) => NewStyle.function.getUserByUserId(userId, Some(cc)).map(_ => ())
        case None => Future.successful(())
      }
    } yield values
  }

  private val limitsDescription =
    s"""A Gatey limit says how much a Consumer may use Gatey, the OBP AI Gateway. Gatey counts and enforces it; OBP-API holds it.
       |Gatey limits are kept apart from rate limits, so they never affect ordinary API calls.
       |
       |* `unit` is `tokens` (input and output tokens together) or `cost`. Cost is counted in minor units of the bank's currency, such as cents. The currency is the bank attribute `${GateyLimits.CostCurrencyBankAttribute}`, or EUR when the bank has none or the request names no bank.
       |* `per_minute`, `per_hour`, `per_day` and `per_month` are the most the Consumer may use in each period. `-1` means no limit for that period and `0` allows nothing.
       |* `max_concurrent_streams` is the most answers Gatey streams to the Consumer at the same time. `-1` means no limit.
       |* `bank_id` narrows the limit to requests about one bank. `$DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID` narrows it to requests that name no bank. Left out, it applies to every request.
       |* `user_id` narrows the limit to one User of the Consumer. Left out, it applies to every User and to the application acting as itself.
       |* `model_group` narrows the limit to one group of models, such as `local` or `cloud`. Left out, it applies to every model.
       |* The limit applies between `from_date` and `to_date`.
       |
       |Every value is required except `bank_id`, `user_id` and `model_group`. No value is taken from props.
       |
       |For more information see $glossaryLink""".stripMargin

  private val exampleDate = APIUtil.DateWithDayExampleObject

  private val postExample = PostGateyLimitJsonV700(
    user_id = None,
    bank_id = Some("gh.29.uk"),
    unit = GateyLimits.Tokens,
    model_group = Some("cloud"),
    per_minute = 20000,
    per_hour = 200000,
    per_day = 1000000,
    per_month = 20000000,
    max_concurrent_streams = 3,
    from_date = exampleDate,
    to_date = exampleDate
  )

  private val limitExample = GateyLimitJsonV700(
    gatey_limit_id = "b4e0352a-9a0f-4bfa-b30b-9003aa467f51",
    consumer_id = "7uy8a7e4-6d02-40e3-a129-0b2bf89de8uh",
    user_id = None,
    bank_id = Some("gh.29.uk"),
    unit = GateyLimits.Tokens,
    model_group = Some("cloud"),
    per_minute = 20000,
    per_hour = 200000,
    per_day = 1000000,
    per_month = 20000000,
    max_concurrent_streams = 3,
    from_date = exampleDate,
    to_date = exampleDate,
    created_by_user_id = "9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1",
    created_at = exampleDate,
    updated_at = exampleDate
  )

  private val accessExample = GateyAccessJsonV700(
    consumer_id = "7uy8a7e4-6d02-40e3-a129-0b2bf89de8uh",
    consumer_name = "Opey",
    user_id = Some("9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1"),
    application_only = false,
    bank_id = "gh.29.uk",
    can_use_gatey = true,
    held_by = MyRoleHeldByJsonV700(user = true, consumer = false),
    scopes_required = false,
    cost_currency = "EUR",
    limits = List(limitExample)
  )

  // Route: GET /obp/v7.0.0/banks/BANK_ID/my/gatey-access (BANK_ID SYS for requests that name no bank)
  lazy val getMyGateyAccess: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "banks" / bankId / "my" / "gatey-access" =>
      EndpointHelpers.executeFuture(req) {
        val cc = req.callContext
        for {
          role <- Http4s700MyRoles.myRole(canUseGatey.toString, bankId, cc)
          currency <- costCurrency(bankId, cc)
        } yield {
          val userId = if (role.caller.application_only) None else Some(role.caller.user_id).filter(_.nonEmpty)
          val consumerName = cc.consumer.map(_.name.get).openOr("")
          val limits = GateyLimits.applying(role.caller.consumer_id, userId, bankId, new Date())
          GateyAccessJsonV700(role.caller.consumer_id, consumerName, userId, role.caller.application_only, bankId,
            role.allowed, role.held_by, role.scopes_required, currency, limits.map(createGateyLimitJson))
        }
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getMyGateyAccess),
    "GET",
    "/banks/BANK_ID/my/gatey-access",
    "Get My Gatey Access",
    s"""Returns whether the caller may use Gatey, the OBP AI Gateway, for requests about this bank, and the limits Gatey must hold the caller to.
       |
       |Gatey calls this with the caller's own token, so it needs no credentials of its own and asks nothing that the caller could not ask.
       |
       |BANK_ID is the bank the request to Gatey is about, or `$DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID` for a request that names no bank.
       |
       |* `can_use_gatey` is true when the caller holds the Role CanUseGatey at BANK_ID, by OBP's usual rule. A person needs the Entitlement, and also the Scope on the Consumer when `scopes_required` is true. An application acting as itself needs the Scope. CanUseGatey held at `$DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID` covers only requests that name no bank: it does not cover any bank.
       |* `user_id` is absent when the application acts as itself.
       |* `limits` are the Gatey limits of the caller's Consumer that apply now, for this User and this bank. Gatey must keep every one of them.
       |* `cost_currency` is the currency of the `cost` limits.
       |
       |No Role is required. The caller must be identifiable as a Consumer.
       |
       |For more information see $glossaryLink""".stripMargin,
    EmptyBody,
    accessExample,
    List(ApplicationNotIdentified, BankNotFound, UnknownError),
    List(apiTagRole, apiTagRateLimits, apiTagConsumer),
    None,
    http4sPartialFunction = Some(getMyGateyAccess)
  ).allowSystemSpace()

  // Route: POST /obp/v7.0.0/management/consumers/CONSUMER_ID/gatey-limits (201)
  lazy val createGateyLimit: Http4sRoute = Http4sRoute {
    case req @ POST -> `prefixPath` / "management" / "consumers" / consumerId / "gatey-limits" =>
      EndpointHelpers.withUserAndBodyCreated[PostGateyLimitJsonV700, GateyLimitJsonV700](req) { (user, body, cc) =>
        for {
          _ <- NewStyle.function.getConsumerByConsumerId(consumerId, Some(cc))
          values <- checked(body, cc)
          created <- Future(GateyLimits.create(consumerId, values, user.userId)).map(unboxFullOrFail(_, Some(cc), UnknownError, 400))
        } yield createGateyLimitJson(created)
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(createGateyLimit),
    "POST",
    "/management/consumers/CONSUMER_ID/gatey-limits",
    "Create Gatey Limit",
    s"""Create a limit on how much a Consumer may use Gatey, the OBP AI Gateway.
       |
       |$limitsDescription""".stripMargin,
    postExample,
    limitExample,
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat, ConsumerNotFoundByConsumerId,
      InvalidGateyLimit, InvalidGateyLimitBankId, UserNotFoundByUserId, UnknownError),
    List(apiTagRateLimits, apiTagConsumer),
    Some(List(canCreateRateLimits)),
    http4sPartialFunction = Some(createGateyLimit)
  )

  // Route: GET /obp/v7.0.0/management/consumers/CONSUMER_ID/gatey-limits
  lazy val getGateyLimits: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "management" / "consumers" / consumerId / "gatey-limits" =>
      EndpointHelpers.withUser(req) { (_, cc) =>
        for {
          _ <- NewStyle.function.getConsumerByConsumerId(consumerId, Some(cc))
        } yield GateyLimitsJsonV700(GateyLimits.getByConsumer(consumerId).map(createGateyLimitJson))
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getGateyLimits),
    "GET",
    "/management/consumers/CONSUMER_ID/gatey-limits",
    "Get Gatey Limits",
    s"""Every Gatey limit of a Consumer, whatever its dates, oldest first.
       |
       |$limitsDescription""".stripMargin,
    EmptyBody,
    GateyLimitsJsonV700(List(limitExample)),
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, ConsumerNotFoundByConsumerId, UnknownError),
    List(apiTagRateLimits, apiTagConsumer),
    Some(List(canReadCallLimits)),
    http4sPartialFunction = Some(getGateyLimits)
  )

  // Route: PUT /obp/v7.0.0/management/consumers/CONSUMER_ID/gatey-limits/GATEY_LIMIT_ID
  lazy val updateGateyLimit: Http4sRoute = Http4sRoute {
    case req @ PUT -> `prefixPath` / "management" / "consumers" / consumerId / "gatey-limits" / gateyLimitId =>
      EndpointHelpers.withUserAndBody[PostGateyLimitJsonV700, GateyLimitJsonV700](req) { (_, body, cc) =>
        for {
          _ <- NewStyle.function.getConsumerByConsumerId(consumerId, Some(cc))
          _ <- Future(GateyLimits.get(consumerId, gateyLimitId)).map(unboxFullOrFail(_, Some(cc), GateyLimitNotFound, 404))
          values <- checked(body, cc)
          updated <- Future(GateyLimits.update(consumerId, gateyLimitId, values)).map(unboxFullOrFail(_, Some(cc), UnknownError, 400))
        } yield createGateyLimitJson(updated)
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(updateGateyLimit),
    "PUT",
    "/management/consumers/CONSUMER_ID/gatey-limits/GATEY_LIMIT_ID",
    "Update Gatey Limit",
    s"""Replace the values of a Gatey limit. Send every value, as on create: a value left out is removed, not kept.
       |
       |$limitsDescription""".stripMargin,
    postExample,
    limitExample,
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat, ConsumerNotFoundByConsumerId,
      GateyLimitNotFound, InvalidGateyLimit, InvalidGateyLimitBankId, UserNotFoundByUserId, UnknownError),
    List(apiTagRateLimits, apiTagConsumer),
    Some(List(canUpdateRateLimits)),
    http4sPartialFunction = Some(updateGateyLimit)
  )

  // Route: DELETE /obp/v7.0.0/management/consumers/CONSUMER_ID/gatey-limits/GATEY_LIMIT_ID (204)
  lazy val deleteGateyLimit: Http4sRoute = Http4sRoute {
    case req @ DELETE -> `prefixPath` / "management" / "consumers" / consumerId / "gatey-limits" / gateyLimitId =>
      EndpointHelpers.withUserDelete(req) { (_, cc) =>
        for {
          _ <- NewStyle.function.getConsumerByConsumerId(consumerId, Some(cc))
          deleted <- Future(GateyLimits.delete(consumerId, gateyLimitId)).map(unboxFullOrFail(_, Some(cc), GateyLimitNotFound, 404))
        } yield deleted
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(deleteGateyLimit),
    "DELETE",
    "/management/consumers/CONSUMER_ID/gatey-limits/GATEY_LIMIT_ID",
    "Delete Gatey Limit",
    s"""Delete a Gatey limit. Gatey stops applying it the next time it asks Get My Gatey Access.
       |
       |$limitsDescription""".stripMargin,
    EmptyBody,
    EmptyBody,
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, ConsumerNotFoundByConsumerId, GateyLimitNotFound, UnknownError),
    List(apiTagRateLimits, apiTagConsumer),
    Some(List(canDeleteRateLimits)),
    http4sPartialFunction = Some(deleteGateyLimit)
  )

  // Route: GET /obp/v7.0.0/api/versions
  // As v6.0.0, and also the versions served elsewhere whose docs this API holds: today GATEYv1, with served_at.
  lazy val getScannedApiVersions: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "api" / "versions" =>
      EndpointHelpers.executeAndRespond(req) { _ =>
        Future {
          // The OBP versions and the scanned standards, as v6.0.0 lists them: what this API serves itself.
          val ownVersions = ApiVersionUtils.versions.filter(_.urlPrefix.trim.nonEmpty).map { version =>
            ScannedApiVersionJsonV700(version.urlPrefix, version.apiStandard, version.apiShortVersion,
              version.fullyQualifiedVersion, APIUtil.versionIsAllowed(version), None)
          }
          // Gatey's version, only while there is a copy of its docs to serve.
          val gateyVersion = GateyDocs.current.toList.map { copy =>
            val version = GateyDocs.apiVersion
            ScannedApiVersionJsonV700(version.urlPrefix, version.apiStandard, version.apiShortVersion,
              version.fullyQualifiedVersion, is_active = true, Some(copy.servedAt))
          }
          ScannedApiVersionsJsonV700(ownVersions ++ gateyVersion)
        }
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getScannedApiVersions),
    "GET",
    "/api/versions",
    "Get Scanned API Versions",
    s"""Get the API versions this API documents, and whether each is active.
       |
       |Each version has these fields:
       |
       |* `url_prefix`: the first part of the version's paths, such as `obp`, `berlin-group` or `gatey`.
       |* `api_standard`: the standard, such as `obp`, `BG` or `GATEY`.
       |* `api_short_version`: the version within the standard, such as `v7.0.0` or `v1.3`.
       |* `fully_qualified_version`: the standard and the version together, such as `OBPv7.0.0` or `BGv1.3`. Use it to get the version's Resource Docs: `/resource-docs/FULLY_QUALIFIED_VERSION/obp`.
       |* `is_active`: whether the version can be called. A version switched off with the `api_disabled_versions` prop is listed, but not active.
       |* `served_at`: given only for a version served by another service. Its endpoints are called at this address, not at this API's host.
       |
       |Unlike v6.0.0, this list can include `GATEYv1`, the endpoints of Gatey, the OBP AI Gateway. It is listed when this API is set up to use Gatey and has a copy of Gatey's Resource Docs. Gatey's endpoints are served at its `served_at` address. See $glossaryLink.
       |
       |""".stripMargin,
    EmptyBody,
    ScannedApiVersionsJsonV700(List(
      ScannedApiVersionJsonV700("obp", "obp", "v7.0.0", "OBPv7.0.0", is_active = true, None),
      ScannedApiVersionJsonV700("gatey", "GATEY", "v1", "GATEYv1", is_active = true, Some("https://gatey.example.com"))
    )),
    List(UnknownError),
    List(apiTagApi, apiTagDocumentation),
    None,
    http4sPartialFunction = Some(getScannedApiVersions)
  )
}

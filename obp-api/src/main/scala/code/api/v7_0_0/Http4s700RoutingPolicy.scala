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
import code.api.util.APIUtil.{EmptyBody, Http4sRoute, ResourceDoc, userAuthenticationMessage}
import code.api.util.ApiRole.{canGetOpenCorridorRoutingPolicy, canUpdateOpenCorridorRoutingPolicy}
import code.api.util.ApiTag._
import code.api.util.ErrorMessages._
import code.api.util.http4s.Http4sRequestAttributes.EndpointHelpers
import code.api.util.{APIUtil, CustomJsonFormats, Glossary, NewStyle, RoutingRules}
import code.api.v1_2_1.BankRoutingJsonV121
import code.opencorridorroutes.{ApprovedHubRouting, RoutingPolicies, RoutingPolicyView}
import code.util.Helper
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model.Bank
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.common.Full
import org.http4s._
import org.http4s.dsl.io._
import org.json4s.Formats

import java.util.Date
import scala.collection.mutable.ArrayBuffer
import scala.concurrent.Future

/** A bank's routing policy as a request gives it. It replaces the bank's earlier policy. */
case class PutRoutingPolicyJsonV700(
  approved_hubs: List[BankRoutingJsonV121],
  excluded_countries: List[String],
  excluded_obp_hosts: List[String]
)

/** One approved hub as a response shows it: the routing the bank gave, and the member it names now ("" when none). */
case class ApprovedHubJsonV700(scheme: String, address: String, bank_id: String)

/** A bank's routing policy as a response shows it. */
case class RoutingPolicyJsonV700(
  bank_id: String,
  approved_hubs: List[ApprovedHubJsonV700],
  excluded_countries: List[String],
  excluded_obp_hosts: List[String],
  updated_at: Option[Date],
  updated_by_user_id: String
)

/**
 * The routing policy of a sending bank: which hubs OBP-API may send its Open Corridor payments through, and which
 * countries and OBP instances they must not go to. A person at the bank sets it, normally in API Manager.
 */
object Http4s700RoutingPolicy {

  implicit val formats: Formats = CustomJsonFormats.formats

  private val implementedInApiVersion = ApiVersion.v7_0_0
  private val prefixPath = Root / ApiPathZero.toString / implementedInApiVersion.toString

  val resourceDocs = ArrayBuffer[ResourceDoc]()

  private val CountryPattern = "^[A-Z]{2}$".r

  /** The problems with a policy, in plain words. Empty when the policy is valid. */
  def problemsWith(body: PutRoutingPolicyJsonV700): List[String] = {
    val hubProblems = body.approved_hubs.zipWithIndex.flatMap { case (routing, index) =>
      if (routing.scheme.trim.isEmpty || routing.address.trim.isEmpty)
        Some(s"approved_hubs[$index] needs a scheme and an address")
      else None
    }
    val countryProblems = body.excluded_countries.filter(country => CountryPattern.findFirstIn(country.trim.toUpperCase).isEmpty)
      .map(country => s"excluded_countries: $country is not an ISO 3166 alpha-2 country code, such as NG")
    val hostProblems =
      if (body.excluded_obp_hosts.exists(_.trim.isEmpty)) List("excluded_obp_hosts must not contain an empty host") else Nil
    hubProblems ++ countryProblems ++ hostProblems
  }

  /** The member each approved hub names now, by bank_id, in the policy's order. A routing no member has is left out. */
  def approvedHubBankIds(policy: RoutingPolicyView, banks: List[Bank]): List[String] =
    policy.approvedHubs.flatMap(routing => memberNamedBy(banks, routing)).distinct

  private def memberNamedBy(banks: List[Bank], routing: ApprovedHubRouting): Option[String] =
    if (code.api.Constant.isImplicitOBPBankScheme(routing.scheme))
      banks.find(_.bankId.value == routing.address).map(_.bankId.value)
    else RoutingRules.findBank(banks, routing.scheme, routing.address) match {
      case Full(member) => Some(member.bankId.value)
      case _ => None
    }

  private def toJson(policy: RoutingPolicyView, banks: List[Bank]): RoutingPolicyJsonV700 =
    RoutingPolicyJsonV700(
      bank_id = policy.bankId,
      approved_hubs = policy.approvedHubs.map(routing =>
        ApprovedHubJsonV700(routing.scheme, routing.address, memberNamedBy(banks, routing).getOrElse(""))),
      excluded_countries = policy.excludedCountries,
      excluded_obp_hosts = policy.excludedObpHosts,
      updated_at = policy.updatedAt,
      updated_by_user_id = policy.updatedByUserId
    )

  private val routingPolicyJsonExample = RoutingPolicyJsonV700(
    bank_id = "bank.a.uk",
    approved_hubs = List(ApprovedHubJsonV700("BIC", "BANKBGB2", "bank.b.uk")),
    excluded_countries = List("KP"),
    excluded_obp_hosts = List("obp.sanctioned.example"),
    updated_at = Some(APIUtil.DateWithDayExampleObject),
    updated_by_user_id = "9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1"
  )

  private val whatThePolicyDoes =
    s"""A payment to a bank that is not a member of this OBP instance goes through a member that has an onward route to it: a hub. OBP-API chooses the hub, but only among those the sending bank has approved here. So a new hub cannot carry the bank's payments until the bank approves it. A bank with no policy, or with no approved hubs, cannot pay through hubs at all. Payments to members are paid directly and the policy does not apply to them.
       |
       |`approved_hubs` names each approved hub by one of its bank routings, for example its BIC, in the bank's order of preference. OBP-API uses the first approved hub whose route fits the payment. `excluded_countries` (ISO 3166 alpha-2) and `excluded_obp_hosts` name where the bank's payments must not go, for example because of sanctions. A route whose beneficiary bank is in an excluded country or on an excluded OBP instance is never used.
       |
       |In the response, each approved hub shows the `bank_id` of the member it names now. It is empty when no member has that routing any more, and then the hub is not used.
       |
       |See ${Glossary.getGlossaryItemLink("Onward Routes")}.""".stripMargin

  // Route: GET /obp/v7.0.0/banks/BANK_ID/open-corridor/routing-policy
  lazy val getOpenCorridorRoutingPolicy: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "banks" / _ / "open-corridor" / "routing-policy" =>
      EndpointHelpers.withUserAndBank(req) { (_, bank, cc) =>
        for {
          (banks, _) <- NewStyle.function.getBanks(Some(cc))
        } yield toJson(RoutingPolicies.forBank(bank.bankId.value), banks)
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getOpenCorridorRoutingPolicy),
    "GET",
    "/banks/BANK_ID/open-corridor/routing-policy",
    "Get Open Corridor Routing Policy",
    s"""Get the routing policy of BANK_ID. It names the hubs its Open Corridor payments may go through, and the countries and OBP instances they must not go to.
       |
       |A bank that has never set a policy gets an empty one, and cannot pay through hubs.
       |
       |$whatThePolicyDoes
       |
       |**Who may call it.** A person with the Role CanGetOpenCorridorRoutingPolicy at BANK_ID, or an application whose Consumer holds that Scope at BANK_ID, calling as itself.
       |
       |${userAuthenticationMessage(true)}
       |""".stripMargin,
    EmptyBody,
    routingPolicyJsonExample,
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, $BankNotFound, UnknownError),
    apiTagBank :: apiTagTransactionRequest :: Nil,
    Some(List(canGetOpenCorridorRoutingPolicy)),
    http4sPartialFunction = Some(getOpenCorridorRoutingPolicy)
  )

  // Route: PUT /obp/v7.0.0/banks/BANK_ID/open-corridor/routing-policy
  lazy val updateOpenCorridorRoutingPolicy: Http4sRoute = Http4sRoute {
    case req @ PUT -> `prefixPath` / "banks" / _ / "open-corridor" / "routing-policy" =>
      EndpointHelpers.withUserAndBankAndBody[PutRoutingPolicyJsonV700, RoutingPolicyJsonV700](req) { (user, bank, body, cc) =>
        for {
          _ <- Helper.booleanToFuture(OpenCorridorDisabled, cc = Some(cc)) {
            APIUtil.getPropsAsBoolValue("open_corridor_enabled", false)
          }
          problems = problemsWith(body)
          _ <- Helper.booleanToFuture(s"$InvalidJsonValue ${problems.mkString(". ")}.", cc = Some(cc)) {
            problems.isEmpty
          }
          approvedHubs = body.approved_hubs.map(routing => ApprovedHubRouting(routing.scheme.trim.toUpperCase, routing.address.trim))
          (banks, _) <- NewStyle.function.getBanks(Some(cc))
          // Each approved hub must name a member other than the bank itself: only a member can be paid as a hub.
          hubsNotMembers = approvedHubs.filter(routing => memberNamedBy(banks, routing).forall(_ == bank.bankId.value))
          _ <- Helper.booleanToFuture(
            s"$OpenCorridorRoutingPolicyHubNotMember ${hubsNotMembers.map(routing => s"${routing.scheme} ${routing.address}").mkString(", ")}.",
            cc = Some(cc)) {
            hubsNotMembers.isEmpty
          }
          policy <- Future(RoutingPolicies.replaceForBank(
            bankId = bank.bankId.value,
            approvedHubs = approvedHubs,
            excludedCountries = body.excluded_countries.map(_.trim.toUpperCase).distinct,
            excludedObpHosts = body.excluded_obp_hosts.map(_.trim.toLowerCase).distinct,
            updatedByUserId = user.userId
          ))
        } yield toJson(policy, banks)
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(updateOpenCorridorRoutingPolicy),
    "PUT",
    "/banks/BANK_ID/open-corridor/routing-policy",
    "Update Open Corridor Routing Policy",
    s"""Replace the routing policy of BANK_ID. It names the hubs its Open Corridor payments may go through, and the countries and OBP instances they must not go to.
       |
       |The policy replaces the bank's earlier one whole. Sending an empty list of approved hubs stops the bank paying through hubs.
       |
       |$whatThePolicyDoes
       |
       |An approved hub is refused when no member of this OBP instance has that routing, or when it names BANK_ID itself.
       |
       |Requires `open_corridor_enabled=true` on this instance.
       |
       |**Who may call it.** A person with the Role CanUpdateOpenCorridorRoutingPolicy at BANK_ID, normally in API Manager. Or an application whose Consumer holds that Scope at BANK_ID, calling as itself.
       |
       |${userAuthenticationMessage(true)}
       |""".stripMargin,
    PutRoutingPolicyJsonV700(
      approved_hubs = List(BankRoutingJsonV121("BIC", "BANKBGB2")),
      excluded_countries = List("KP"),
      excluded_obp_hosts = List("obp.sanctioned.example")
    ),
    routingPolicyJsonExample,
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, OpenCorridorDisabled, InvalidJsonFormat, InvalidJsonValue,
         OpenCorridorRoutingPolicyHubNotMember, $BankNotFound, UnknownError),
    apiTagBank :: apiTagTransactionRequest :: Nil,
    Some(List(canUpdateOpenCorridorRoutingPolicy)),
    http4sPartialFunction = Some(updateOpenCorridorRoutingPolicy)
  )
}

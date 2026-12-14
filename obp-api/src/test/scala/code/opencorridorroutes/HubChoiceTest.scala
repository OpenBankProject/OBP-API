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

import code.opencorridorroutes.HubChoiceOutcome._
import org.scalatest.{GivenWhenThen, Tag}
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

import java.util.Date

/**
 * Choosing the hub for an Open Corridor payment to a bank on another OBP instance, with no server.
 *
 * Bank A pays a customer of Bank C. Bank C is not a member of this OBP instance. Hubs B and D are members
 * with onward routes to Bank C.
 */
class HubChoiceTest extends AnyFeatureSpec with Matchers with GivenWhenThen {

  object HubChoiceTag extends Tag("HubChoice")

  private val bankCBic = "DEMCZZ22"
  private val later = new Date(System.currentTimeMillis() + 3600 * 1000L)

  // A valid route from a hub to Bank C.
  private def routeToBankC(
    hubBankId: String,
    obpHost: String = "obp-b.example.org",
    country: String = "NG",
    currencies: List[String] = List("KES"),
    rates: List[OnwardRouteRate] = Nil,
    bic: String = bankCBic
  ): OnwardRouteView =
    OnwardRouteView(hubBankId, "Bank C", List(OnwardRouteBankRouting("BIC", bic)), obpHost, country, currencies, rates, new Date(), later)

  private def policy(
    approvedHubs: List[String] = Nil,
    excludedCountries: List[String] = Nil,
    excludedObpHosts: List[String] = Nil
  ): RoutingPolicyView =
    RoutingPolicyView("bank.a", approvedHubs.map(hubBankId => ApprovedHubRouting("OBP", hubBankId)), excludedCountries, excludedObpHosts, Some(new Date()), "user")

  // Pay 100 KES to Bank C from Bank A, with the hubs the policy approves taken as members.
  private def choose(
    routes: List[OnwardRouteView],
    routingPolicy: RoutingPolicyView,
    currency: String = "KES",
    beneficiaryCurrency: Option[String] = None,
    scheme: String = "BIC",
    address: String = bankCBic
  ): HubChoiceOutcome =
    HubChoice.choose(
      sendingBankId = "bank.a",
      scheme = scheme,
      address = address,
      currency = currency,
      amount = BigDecimal("100"),
      beneficiaryCurrency = beneficiaryCurrency,
      validRoutes = routes,
      policy = routingPolicy,
      approvedHubBankIds = routingPolicy.approvedHubs.map(_.address),
      decimalPlaces = _ => 2
    )

  private def chosenHubOf(outcome: HubChoiceOutcome): String = outcome match {
    case Chosen(chosenHub) => chosenHub.hubBankId
    case other => fail(s"expected a hub to be chosen, got $other")
  }

  Feature("Choosing a hub") {
    Scenario("The approved hub with a route in the currency sent is chosen", HubChoiceTag) {
      chosenHubOf(choose(List(routeToBankC("hub.b")), policy(List("hub.b")))) should equal("hub.b")
    }

    Scenario("The BIC matches in any letter case and under SWIFT_BIC", HubChoiceTag) {
      chosenHubOf(choose(List(routeToBankC("hub.b")), policy(List("hub.b")), scheme = "SWIFT_BIC", address = "demczz22")) should equal("hub.b")
    }

    Scenario("The sending bank's order of preference decides between two hubs", HubChoiceTag) {
      val routes = List(routeToBankC("hub.b"), routeToBankC("hub.d"))
      chosenHubOf(choose(routes, policy(List("hub.d", "hub.b")))) should equal("hub.d")
      chosenHubOf(choose(routes, policy(List("hub.b", "hub.d")))) should equal("hub.b")
    }

    Scenario("A preferred hub without a route in the currency sent is passed over", HubChoiceTag) {
      val routes = List(routeToBankC("hub.d", currencies = List("USD")), routeToBankC("hub.b"))
      chosenHubOf(choose(routes, policy(List("hub.d", "hub.b")))) should equal("hub.b")
    }

    Scenario("The sending bank's own route is never used: it pays on its other OBP instance itself", HubChoiceTag) {
      choose(List(routeToBankC("bank.a")), policy(List("bank.a"))) shouldBe a[NoRoute]
    }
  }

  Feature("Refusing a payment") {
    Scenario("No member reaches the bank", HubChoiceTag) {
      choose(List(routeToBankC("hub.b", bic = "OTHERBIC")), policy(List("hub.b"))) shouldBe a[NoRoute]
    }

    Scenario("No route takes the currency sent", HubChoiceTag) {
      val outcome = choose(List(routeToBankC("hub.b")), policy(List("hub.b")), currency = "USD")
      outcome shouldBe a[NoRoute]
      outcome.asInstanceOf[NoRoute].reason should include("The routes take KES")
    }

    Scenario("The sending bank has approved no hubs", HubChoiceTag) {
      val outcome = choose(List(routeToBankC("hub.b")), policy())
      outcome shouldBe a[NotAllowedByPolicy]
      outcome.asInstanceOf[NotAllowedByPolicy].reason should include("approved no hubs")
    }

    Scenario("The only hub that reaches the bank is not approved", HubChoiceTag) {
      val outcome = choose(List(routeToBankC("hub.b")), policy(List("hub.d")))
      outcome shouldBe a[NotAllowedByPolicy]
      outcome.asInstanceOf[NotAllowedByPolicy].reason should include("approves none of them")
    }

    Scenario("The bank is in an excluded country, or on an excluded OBP instance", HubChoiceTag) {
      choose(List(routeToBankC("hub.b")), policy(List("hub.b"), excludedCountries = List("ng"))) shouldBe a[NotAllowedByPolicy]
      choose(List(routeToBankC("hub.b")), policy(List("hub.b"), excludedObpHosts = List("OBP-B.example.org"))) shouldBe a[NotAllowedByPolicy]
    }

    Scenario("Two approved hubs place the bank on different OBP instances", HubChoiceTag) {
      val routes = List(routeToBankC("hub.b"), routeToBankC("hub.d", obpHost = "obp-z.example.org"))
      val outcome = choose(routes, policy(List("hub.b", "hub.d")))
      outcome shouldBe a[ConflictingRoutes]
      outcome.asInstanceOf[ConflictingRoutes].reason should include("hub.d says obp-z.example.org")
    }

    Scenario("Two approved hubs place the bank in different countries, even when one route is in another currency", HubChoiceTag) {
      val routes = List(routeToBankC("hub.b"), routeToBankC("hub.d", country = "GH", currencies = List("USD")))
      choose(routes, policy(List("hub.b", "hub.d"))) shouldBe a[ConflictingRoutes]
    }
  }

  Feature("Ignoring routes from members the sending bank has not approved") {
    Scenario("A route from a hub that is not approved cannot block the payment", HubChoiceTag) {
      val routes = List(routeToBankC("hub.b"), routeToBankC("hub.d", obpHost = "obp-z.example.org", country = "GH"))
      chosenHubOf(choose(routes, policy(List("hub.b")))) should equal("hub.b")
    }
  }

  Feature("Converting currency") {
    val kesToNgn = OnwardRouteRate("KES", "NGN", BigDecimal("11.207"), later)

    Scenario("The amount received comes from the hub's rate, rounded down to the currency's smallest unit", HubChoiceTag) {
      choose(List(routeToBankC("hub.b", rates = List(kesToNgn))), policy(List("hub.b")), beneficiaryCurrency = Some("NGN")) match {
        case Chosen(chosenHub) =>
          chosenHub.beneficiaryCurrency should equal("NGN")
          chosenHub.beneficiaryAmount should equal(BigDecimal("1120.70"))
          chosenHub.rate should equal(Some(BigDecimal("11.207")))
        case other => fail(s"expected a hub to be chosen, got $other")
      }
    }

    Scenario("A hub with no rate for the currency received is passed over", HubChoiceTag) {
      val routes = List(routeToBankC("hub.d"), routeToBankC("hub.b", rates = List(kesToNgn)))
      chosenHubOf(choose(routes, policy(List("hub.d", "hub.b")), beneficiaryCurrency = Some("NGN"))) should equal("hub.b")
    }

    Scenario("No approved hub has a rate for the currency received", HubChoiceTag) {
      choose(List(routeToBankC("hub.b")), policy(List("hub.b")), beneficiaryCurrency = Some("NGN")) shouldBe a[NotAllowedByPolicy]
    }

    Scenario("A beneficiary currency equal to the currency sent needs no rate", HubChoiceTag) {
      choose(List(routeToBankC("hub.b")), policy(List("hub.b")), beneficiaryCurrency = Some("kes")) match {
        case Chosen(chosenHub) =>
          chosenHub.beneficiaryAmount should equal(BigDecimal("100"))
          chosenHub.rate should equal(None)
        case other => fail(s"expected a hub to be chosen, got $other")
      }
    }
  }
}

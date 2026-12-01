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

import code.api.util.RoutingRules

import scala.math.BigDecimal.RoundingMode

/** The hub chosen for a payment, and what the beneficiary receives through it. */
case class ChosenHub(
  hubBankId: String,
  route: OnwardRouteView,
  beneficiaryCurrency: String,
  beneficiaryAmount: BigDecimal,
  rate: Option[BigDecimal]
)

/** The result of looking for a hub: one was chosen, or the reason none can be used. */
sealed trait HubChoiceOutcome
object HubChoiceOutcome {
  /** A hub was chosen. */
  case class Chosen(chosenHub: ChosenHub) extends HubChoiceOutcome
  /** No member of this OBP instance reaches the bank in the payment's currency. */
  case class NoRoute(reason: String) extends HubChoiceOutcome
  /** The sending bank's approved hubs disagree about where the bank is, so none of them can be trusted with the payment. */
  case class ConflictingRoutes(reason: String) extends HubChoiceOutcome
  /** Hubs reach the bank, but none that the sending bank's routing policy allows. */
  case class NotAllowedByPolicy(reason: String) extends HubChoiceOutcome
}

/**
 * Choosing the hub for an Open Corridor payment to a bank that is not a member of this OBP instance.
 *
 * The steps, in order:
 *   1. find the members with a valid onward route to the bank, other than the sending bank itself;
 *   2. keep the routes that take payments in the payment's currency;
 *   3. keep the hubs the sending bank's routing policy approves, in the policy's order of preference;
 *   4. refuse when the approved hubs disagree about the OBP instance or country the bank is in;
 *   5. leave out routes to a country or OBP instance the policy excludes;
 *   6. when the beneficiary is to receive another currency, keep the routes with a current rate for it;
 *   7. take the first route left.
 *
 * Only the approved hubs' routes are compared in step 4. A route from a member the sending bank has not approved
 * cannot block its payments, so one wrong or careless route on this OBP instance does not stop everyone paying the bank.
 *
 * Hub scores (how reliable each hub has been) are not built yet. Until they are, the sending bank's order of
 * preference decides.
 *
 * This object reads nothing from the database, so the caller passes in everything it needs.
 */
object HubChoice {

  import HubChoiceOutcome._

  /**
   * @param sendingBankId      the bank making the payment
   * @param scheme             the scheme of the beneficiary bank's routing, as the payment names it
   * @param address            the address of the beneficiary bank's routing
   * @param currency           the currency the payment is sent in
   * @param amount             the amount sent
   * @param beneficiaryCurrency the currency the beneficiary is to receive, when it differs from `currency`
   * @param validRoutes        every valid onward route on this OBP instance
   * @param policy             the sending bank's routing policy
   * @param approvedHubBankIds the bank_ids of the policy's approved hubs that are members now, in the policy's order
   * @param decimalPlaces      the number of decimal places of a currency
   */
  def choose(
    sendingBankId: String,
    scheme: String,
    address: String,
    currency: String,
    amount: BigDecimal,
    beneficiaryCurrency: Option[String],
    validRoutes: List[OnwardRouteView],
    policy: RoutingPolicyView,
    approvedHubBankIds: List[String],
    decimalPlaces: String => Int
  ): HubChoiceOutcome = {
    val wantedAddress = address.trim
    val sentCurrency = currency.trim.toUpperCase
    val receivedCurrency = beneficiaryCurrency.map(_.trim.toUpperCase).filter(_.nonEmpty).getOrElse(sentCurrency)
    val beneficiaryBank = s"$scheme $wantedAddress"

    // 1. The routes to the bank, through any member other than the sending bank.
    val routesToBank = validRoutes.filter(route =>
      route.bankId != sendingBankId &&
        route.bankRoutings.exists(routing =>
          RoutingRules.sameScheme(routing.scheme, scheme) && routing.address.trim.equalsIgnoreCase(wantedAddress)))

    // 2. The routes that take payments in the currency sent.
    val routesInCurrency = routesToBank.filter(_.currencies.exists(_.equalsIgnoreCase(sentCurrency)))

    // 3. The approved hubs' routes, in the order of the sending bank's preference.
    val approvedRoutes = approvedHubBankIds.distinct.flatMap(hubBankId => routesInCurrency.find(_.bankId == hubBankId))

    // 4. Every approved hub's route to the bank, in any currency, must place it on the same OBP instance, in the same country.
    val approvedRoutesToBank = routesToBank.filter(route => approvedHubBankIds.contains(route.bankId))
    val placements = approvedRoutesToBank.map(route => (route.obpHost.trim.toLowerCase, route.country.trim.toUpperCase)).distinct

    // 5. The approved routes that go nowhere the policy excludes.
    val excludedCountries = policy.excludedCountries.map(_.trim.toUpperCase).toSet
    val excludedObpHosts = policy.excludedObpHosts.map(_.trim.toLowerCase).toSet
    val allowedRoutes = approvedRoutes.filterNot(route =>
      excludedCountries.contains(route.country.trim.toUpperCase) || excludedObpHosts.contains(route.obpHost.trim.toLowerCase))

    // 6. The rate each allowed route offers for the currency the beneficiary receives. None when no conversion is needed.
    def rateOf(route: OnwardRouteView): Option[Option[BigDecimal]] =
      if (receivedCurrency == sentCurrency) Some(None)
      else route.rates
        .find(rate => rate.from.equalsIgnoreCase(sentCurrency) && rate.to.equalsIgnoreCase(receivedCurrency))
        .map(rate => Some(rate.rate))
    val routesWithRate = allowedRoutes.flatMap(route => rateOf(route).map(rate => (route, rate)))

    if (routesToBank.isEmpty)
      NoRoute(s"no member of this OBP instance has an onward route to the bank $beneficiaryBank")
    else if (routesInCurrency.isEmpty)
      NoRoute(s"no onward route to the bank $beneficiaryBank takes payments in $sentCurrency. " +
        s"The routes take ${routesToBank.flatMap(_.currencies).distinct.sorted.mkString(", ")}")
    else if (policy.approvedHubs.isEmpty)
      NotAllowedByPolicy(s"the bank $sendingBankId has approved no hubs, so it cannot pay through one. " +
        "Its routing policy is set with PUT /obp/v7.0.0/banks/BANK_ID/open-corridor/routing-policy")
    else if (approvedRoutes.isEmpty)
      NotAllowedByPolicy(s"the bank $beneficiaryBank is reached through ${routesInCurrency.map(_.bankId).mkString(", ")}, " +
        s"and the routing policy of $sendingBankId approves none of them")
    else if (placements.size > 1)
      ConflictingRoutes(s"the approved hubs that reach the bank $beneficiaryBank disagree about where it is: " +
        approvedRoutesToBank.map(route => s"${route.bankId} says ${route.obpHost} in ${route.country}").mkString(", "))
    else if (allowedRoutes.isEmpty)
      NotAllowedByPolicy(s"every approved route to the bank $beneficiaryBank goes to a country or OBP instance " +
        s"the routing policy of $sendingBankId excludes: " +
        approvedRoutes.map(route => s"${route.bankId} to ${route.obpHost} in ${route.country}").mkString(", "))
    else if (routesWithRate.isEmpty)
      NotAllowedByPolicy(s"no approved hub that reaches the bank $beneficiaryBank has a current rate from $sentCurrency to $receivedCurrency")
    else {
      // 7. The first route left is the bank's most preferred hub that fits.
      val (route, rate) = routesWithRate.head
      // Converted amounts are rounded down to the currency's smallest unit, so the hub is never asked to pay more than its rate gives.
      val beneficiaryAmount = rate
        .map(rateValue => (amount * rateValue).setScale(decimalPlaces(receivedCurrency), RoundingMode.DOWN))
        .getOrElse(amount)
      Chosen(ChosenHub(route.bankId, route, receivedCurrency, beneficiaryAmount, rate))
    }
  }
}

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

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s.jvalue2monadic
import org.json4s.jvalue2extractable
import code.api.Constant.INCOMING_SETTLEMENT_ACCOUNT_ID
import code.api.util.APIUtil
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{canAttachOpenCorridorPromise, canGetOpenCorridorRoutingPolicy, canUpdateOnwardRoutes, canUpdateOpenCorridorRoutingPolicy}
import code.api.util.ErrorMessages.{AuthenticatedUserIsRequired, InvalidJsonValue, OpenCorridorDirectPaymentCannotConvert, OpenCorridorNoOnwardRoute, OpenCorridorRouteNotAllowedByPolicy, OpenCorridorRoutingPolicyHubNotMember, UserHasMissingRoles}
import code.api.v6_0_0.V600ServerSetup
import code.bankconnectors.DoobieBankAccountRoutingQueries
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{AccountId, BankId, ErrorMessage}
import com.openbankproject.commons.util.ApiVersion
import com.openbankproject.commons.util.JsonAliases.parse
import org.json4s.JsonAST.{JBool, JString}
import org.scalatest.Tag

// A sending bank's routing policy, and Open Corridor payments that OBP-API sends through a hub within it.
class RoutingPolicyTest extends V600ServerSetup {

  def v7 = baseRequest / "obp" / "v7.0.0"

  object VersionOfApi extends Tag(ApiVersion.v7_0_0.toString)
  object GetPolicyEndpoint extends Tag(nameOf(Http4s700RoutingPolicy.getOpenCorridorRoutingPolicy))
  object UpdatePolicyEndpoint extends Tag(nameOf(Http4s700RoutingPolicy.updateOpenCorridorRoutingPolicy))
  object CreatePromiseEndpoint extends Tag("createTransactionRequestOpenCorridor")

  // Bank A is the sending bank and Bank B the hub. Bank C is on another OBP instance.
  private def bankA = testBankId1.value
  private def bankB = testBankId2.value

  private def policyUrl(bankId: String) = v7 / "banks" / bankId / "open-corridor" / "routing-policy"
  private def routesUrl(bankId: String) = v7 / "banks" / bankId / "open-corridor" / "onward-routes"
  private def promiseUrl(bankId: String, accountId: String) =
    v7 / "banks" / bankId / "accounts" / accountId / "owner" / "transaction-request-types" / "OPEN_CORRIDOR_PROMISE" / "transaction-requests"
  private def evidenceUrl(bankId: String, accountId: String, transactionRequestId: String) =
    v7 / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "open-corridor" / "promise"
  private def message(response: code.setup.APIResponse) = response.body.extractAs[ErrorMessage].message

  // A BIC unique to this test run, so routes from other runs never match it.
  private def uniqueBic(): String = "T" + APIUtil.generateUUID().replace("-", "").take(7).toUpperCase

  private def grant(bankId: String, role: String): Unit =
    Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, role)

  private def policyBody(approvedHubBankIds: List[String], excludedCountries: List[String] = Nil): String =
    s"""{
       |  "approved_hubs": [${approvedHubBankIds.map(hubBankId => s"""{"scheme": "OBP", "address": "$hubBankId"}""").mkString(", ")}],
       |  "excluded_countries": [${excludedCountries.map(country => s""""$country"""").mkString(", ")}],
       |  "excluded_obp_hosts": []
       |}""".stripMargin

  // Bank B states that it reaches Bank C, in the given currency, converting it to NGN.
  private def stateRouteToBankC(bankCBic: String, currency: String): Unit = {
    grant(bankB, canUpdateOnwardRoutes.toString)
    val routes =
      s"""{"onward_routes": [{
         |  "full_name": "Bank C",
         |  "bank_routings": [{"scheme": "BIC", "address": "$bankCBic"}],
         |  "obp_host": "obp-b.example.org",
         |  "country": "NG",
         |  "currencies": ["$currency"],
         |  "rates": [{"from": "$currency", "to": "NGN", "rate": "11.20"}]
         |}]}""".stripMargin
    makePutRequest(routesUrl(bankB).PUT <@ user1, routes).code should equal(200)
  }

  // A bank reports a promise only once it has published the wallet it signs with.
  private def publishWallet(bankId: String): Unit = {
    val settlement = AccountId(INCOMING_SETTLEMENT_ACCOUNT_ID)
    if (DoobieBankAccountRoutingQueries.findByBankAccountScheme(BankId(bankId), settlement, "CARDANO").isEmpty)
      DoobieBankAccountRoutingQueries.create(BankId(bankId), settlement, "CARDANO", s"addr_test_$bankId")
  }

  private def accountCurrency: String =
    code.bankconnectors.Connector.connector.vend
      .getBankAccountLegacy(testBankId1, testAccountId0, None)
      .map(_._1.currency).openOrThrowException("test account")

  // A payment from Bank A to a customer of the bank with this BIC.
  private def promiseBody(bankCBic: String, currency: String, beneficiaryCurrency: Option[String] = None): String =
    s"""{
       |  "to": {
       |    "name": "Chidi Beneficiary",
       |    "description": "Customer of Bank C",
       |    "other_bank_routing_scheme": "BIC",
       |    "other_bank_routing_address": "$bankCBic",
       |    "other_branch_routing_scheme": "",
       |    "other_branch_routing_address": "",
       |    "other_account_routing_scheme": "ACCOUNT_NUMBER",
       |    "other_account_routing_address": "0123456789",
       |    "other_account_secondary_routing_scheme": "",
       |    "other_account_secondary_routing_address": ""
       |  },
       |  "value": {"currency": "$currency", "amount": "10.00"},
       |  "description": "Payment through a hub",
       |  "charge_policy": "SHARED",${beneficiaryCurrency.map(currencyCode => s""" "beneficiary_currency": "$currencyCode",""").getOrElse("")}
       |  "originator": {
       |    "name": "Alice Sender",
       |    "address": "1 Sender Street, London, UK",
       |    "account_routing": {"scheme": "IBAN", "address": "GB29 NWBK 6016 1331 9268 19"}
       |  }
       |}""".stripMargin

  Feature(s"test ${UpdatePolicyEndpoint.name} and ${GetPolicyEndpoint.name}") {
    Scenario("Without a login the caller gets 401", UpdatePolicyEndpoint, VersionOfApi) {
      setPropsValues("open_corridor_enabled" -> "true")
      val response = makePutRequest(policyUrl(bankA).PUT, policyBody(List(bankB)))
      response.code should equal(401)
      message(response) should equal(AuthenticatedUserIsRequired)
    }

    Scenario("A user without the Role gets 403", UpdatePolicyEndpoint, GetPolicyEndpoint, VersionOfApi) {
      setPropsValues("open_corridor_enabled" -> "true")
      val update = makePutRequest(policyUrl(bankB).PUT <@ user2, policyBody(List(bankA)))
      update.code should equal(403)
      message(update) should startWith(UserHasMissingRoles)
      val read = makeGetRequest(policyUrl(bankB).GET <@ user2)
      read.code should equal(403)
      message(read) should startWith(UserHasMissingRoles)
    }

    Scenario("A policy is stored, shown with the member each hub names, and replaced whole", UpdatePolicyEndpoint, GetPolicyEndpoint, VersionOfApi) {
      setPropsValues("open_corridor_enabled" -> "true")
      grant(bankA, canUpdateOpenCorridorRoutingPolicy.toString)
      grant(bankA, canGetOpenCorridorRoutingPolicy.toString)

      val update = makePutRequest(policyUrl(bankA).PUT <@ user1, policyBody(List(bankB), excludedCountries = List("kp")))
      update.code should equal(200)
      val stored = update.body.extractAs[RoutingPolicyJsonV700]
      stored.approved_hubs.map(_.bank_id) should equal(List(bankB))
      stored.excluded_countries should equal(List("KP"))
      stored.updated_by_user_id should equal(resourceUser1.userId)

      makeGetRequest(policyUrl(bankA).GET <@ user1).body.extractAs[RoutingPolicyJsonV700].approved_hubs.map(_.bank_id) should equal(List(bankB))

      makePutRequest(policyUrl(bankA).PUT <@ user1, policyBody(Nil)).code should equal(200)
      makeGetRequest(policyUrl(bankA).GET <@ user1).body.extractAs[RoutingPolicyJsonV700].approved_hubs should equal(Nil)
    }

    Scenario("An approved hub that is not a member, or is the bank itself, is refused", UpdatePolicyEndpoint, VersionOfApi) {
      setPropsValues("open_corridor_enabled" -> "true")
      grant(bankA, canUpdateOpenCorridorRoutingPolicy.toString)
      val notMember = makePutRequest(policyUrl(bankA).PUT <@ user1,
        """{"approved_hubs": [{"scheme": "BIC", "address": "NOSUCHBIC"}], "excluded_countries": [], "excluded_obp_hosts": []}""")
      notMember.code should equal(400)
      message(notMember) should startWith(OpenCorridorRoutingPolicyHubNotMember)
      message(notMember) should include("NOSUCHBIC")
      val itself = makePutRequest(policyUrl(bankA).PUT <@ user1, policyBody(List(bankA)))
      itself.code should equal(400)
      message(itself) should startWith(OpenCorridorRoutingPolicyHubNotMember)
    }
  }

  Feature(s"test ${CreatePromiseEndpoint.name} - paying a bank on another OBP instance through a hub") {
    Scenario("OBP-API sends the payment to the approved hub, and the hub's credit notification names the beneficiary bank", CreatePromiseEndpoint, VersionOfApi) {
      setPropsValues("open_corridor_enabled" -> "true")
      val currency = accountCurrency
      val bankCBic = uniqueBic()
      stateRouteToBankC(bankCBic, currency)
      grant(bankA, canUpdateOpenCorridorRoutingPolicy.toString)
      makePutRequest(policyUrl(bankA).PUT <@ user1, policyBody(List(bankB))).code should equal(200)

      When("Bank A pays a customer of Bank C, naming Bank C")
      val created = makePostRequest(promiseUrl(bankA, testAccountId0.value).POST <@ user1, promiseBody(bankCBic, currency, Some("NGN")))
      Then("the payment is made to the hub, Bank B")
      created.code should equal(201)
      val route = created.body \ "open_corridor_route"
      (route \ "via_hub") should equal(JBool(true))
      (route \ "next_bank_id") should equal(JString(bankB))
      (route \ "beneficiary_bank" \ "obp_host") should equal(JString("obp-b.example.org"))
      And("the beneficiary receives the amount the hub's rate gives")
      (route \ "beneficiary_value" \ "currency") should equal(JString("NGN"))
      (route \ "beneficiary_value" \ "amount") should equal(JString("112.00"))
      (route \ "rate") should equal(JString("11.20"))

      When("Bank A's node attaches the promise evidence")
      val transactionRequestId = (created.body \ "id").extractAs[String]
      grant(bankA, canAttachOpenCorridorPromise.toString)
      publishWallet(bankA)
      val evidence =
        """{"tx_hash": "63eacfe3dbc133f922d461bd3e6488ce21d55f03c5131cd79c965fe2e7491642", "blockchain": "cardano",
          | "commitment": "9c56cc51b374c3ba189210d5b6d4bf57790d351c96c47c02190ecf1e430ba0d1",
          | "salt": "5f4dcc3b5aa765d61d8327deb882cf99", "preimage": "{}"}""".stripMargin
      makePostRequest(evidenceUrl(bankA, testAccountId0.value, transactionRequestId).POST <@ user1, evidence).code should equal(201)
      Then("Bank B's credit notification carries the onward leg to Bank C")
      val creditRows = code.messageoutbox.MessageOutbox.bySubjectId(transactionRequestId)
      creditRows.map(_.operationName) should equal(List("obp_credit_notification"))
      creditRows.head.targetId should equal(bankB)
      val onward = parse(creditRows.head.payloadJson) \ "onward"
      (onward \ "beneficiary_bank_routings")(0) \ "address" should equal(JString(bankCBic))
      (onward \ "beneficiary_value" \ "amount") should equal(JString("112.00"))
    }

    Scenario("An amount with a huge exponent is refused with 400 before a hub is chosen", CreatePromiseEndpoint, VersionOfApi) {
      setPropsValues("open_corridor_enabled" -> "true")
      val currency = accountCurrency
      val bankCBic = uniqueBic()
      stateRouteToBankC(bankCBic, currency)
      grant(bankA, canUpdateOpenCorridorRoutingPolicy.toString)
      makePutRequest(policyUrl(bankA).PUT <@ user1, policyBody(List(bankB))).code should equal(200)

      // Written out in full, this amount would be about a billion characters long.
      val hugeAmount = promiseBody(bankCBic, currency).replace(""""amount": "10.00"""", """"amount": "1E999999999"""")
      val response = makePostRequest(promiseUrl(bankA, testAccountId0.value).POST <@ user1, hugeAmount)
      response.code should equal(400)
      message(response) should startWith(InvalidJsonValue)
      message(response) should include("at most 30 digits")
    }

    Scenario("A bank whose policy approves no hub cannot pay through one", CreatePromiseEndpoint, VersionOfApi) {
      setPropsValues("open_corridor_enabled" -> "true")
      val currency = accountCurrency
      val bankCBic = uniqueBic()
      stateRouteToBankC(bankCBic, currency)
      grant(bankA, canUpdateOpenCorridorRoutingPolicy.toString)
      makePutRequest(policyUrl(bankA).PUT <@ user1, policyBody(Nil)).code should equal(200)

      val response = makePostRequest(promiseUrl(bankA, testAccountId0.value).POST <@ user1, promiseBody(bankCBic, currency))
      response.code should equal(400)
      message(response) should startWith(OpenCorridorRouteNotAllowedByPolicy)
      message(response) should include("approved no hubs")
    }

    Scenario("A bank no member reaches is refused with 404", CreatePromiseEndpoint, VersionOfApi) {
      setPropsValues("open_corridor_enabled" -> "true")
      val response = makePostRequest(promiseUrl(bankA, testAccountId0.value).POST <@ user1, promiseBody(uniqueBic(), accountCurrency))
      response.code should equal(404)
      message(response) should startWith(OpenCorridorNoOnwardRoute)
    }

    Scenario("A member is paid directly, and cannot be paid in another currency", CreatePromiseEndpoint, VersionOfApi) {
      setPropsValues("open_corridor_enabled" -> "true")
      val currency = accountCurrency
      val direct = promiseBody("ignored", currency)
        .replace(""""other_bank_routing_scheme": "BIC"""", """"other_bank_routing_scheme": "OBP"""")
        .replace(""""other_bank_routing_address": "ignored"""", s""""other_bank_routing_address": "$bankB"""")
      val created = makePostRequest(promiseUrl(bankA, testAccountId0.value).POST <@ user1, direct)
      created.code should equal(201)
      (created.body \ "open_corridor_route" \ "via_hub") should equal(JBool(false))
      (created.body \ "open_corridor_route" \ "next_bank_id") should equal(JString(bankB))

      val otherCurrency = if (currency == "NGN") "KES" else "NGN"
      val converted = promiseBody("ignored", currency, Some(otherCurrency))
        .replace(""""other_bank_routing_scheme": "BIC"""", """"other_bank_routing_scheme": "OBP"""")
        .replace(""""other_bank_routing_address": "ignored"""", s""""other_bank_routing_address": "$bankB"""")
      val refused = makePostRequest(promiseUrl(bankA, testAccountId0.value).POST <@ user1, converted)
      refused.code should equal(400)
      message(refused) should startWith(OpenCorridorDirectPaymentCannotConvert)
    }
  }
}

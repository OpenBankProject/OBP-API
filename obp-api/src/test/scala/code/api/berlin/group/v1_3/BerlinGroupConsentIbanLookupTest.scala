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

package code.api.berlin.group.v1_3

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.Constant.{SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID}
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{ConsentAccessAccountsJson, ConsentAccessJson, PostConsentResponseJson}
import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages._
import code.api.v5_1_0.PutConsentPayloadJsonV510
import code.bankconnectors.{BankAccountRoutingRow, Connector, DoobieBankAccountRoutingQueries}
import code.setup.APIResponse
import com.openbankproject.commons.model.enums.AccountRoutingScheme
import org.json4s.jvalue2extractable
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import java.lang.reflect.{InvocationHandler, InvocationTargetException, Method, Proxy}
import java.util.concurrent.ConcurrentLinkedQueue
import scala.jdk.CollectionConverters._

/**
 * A consent names the same account in several lists. With a connector to a core banking system each lookup
 * is a call to the bank, so one request looks every IBAN up once and uses the answer for all the lists.
 */
class BerlinGroupConsentIbanLookupTest extends BerlinGroupConsentFixtures {

  object IbanLookup extends Tag("BerlinGroupConsentIbanLookup")

  private val unknownIban = "DE00000000000000000000"

  private def ref(iban: String) = ConsentAccessAccountsJson(Some(iban), None, None, None, None, None)

  private def routings: List[BankAccountRoutingRow] = DoobieBankAccountRoutingQueries
    .findAllByScheme(AccountRoutingScheme.IBAN.toString)
    .sortBy(_.accountRouting.address)

  /** The IBANs the connector was asked for while `body` ran, with the result of `body`. */
  private def countingLookups[A](body: => A): (A, List[String]) = {
    val asked = new ConcurrentLinkedQueue[String]()
    val original = Connector.connector.vend
    val handler = new InvocationHandler {
      override def invoke(proxy: AnyRef, method: Method, args: Array[AnyRef]): AnyRef = {
        if (method.getName == "getBankAccountByIban") asked.add(args(0).asInstanceOf[String])
        try method.invoke(original, Option(args).getOrElse(Array.empty[AnyRef]): _*)
        catch { case e: InvocationTargetException => throw e.getCause }
      }
    }
    val counting = Proxy
      .newProxyInstance(classOf[Connector].getClassLoader, Array(classOf[Connector]), handler)
      .asInstanceOf[Connector]
    Connector.connector.default.set(counting)
    try {
      val result = body
      (result, asked.asScala.toList)
    } finally Connector.connector.default.set(original)
  }

  private def createConsent(access: ConsentAccessJson): APIResponse =
    makePostRequest((V1_3_BG / "consents").POST <@ (user1), write(bgConsentPostBody().copy(access = access)))

  Feature("One request looks each IBAN up once") {

    Scenario("creating a consent that names two accounts in all three lists", BerlinGroupV1_3, IbanLookup) {
      val accounts = routings.take(2)
      val ibans = accounts.map(_.accountRouting.address)
      val refs = Some(ibans.map(ref))

      val (response, asked) = countingLookups(createConsent(ConsentAccessJson(accounts = refs, balances = refs, transactions = refs)))

      response.code should equal(201)
      asked.sorted should equal(ibans.sorted)
      And("The consent still grants every list for both accounts, in the same order")
      val consentId = response.body.extractAs[PostConsentResponseJson].consentId
      consentViewsOf(consentId).map(v => (v.bank_id, v.account_id, v.view_id)) should equal(
        List(SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID)
          .flatMap(view => accounts.map(a => (a.bankId.value, a.accountId.value, view))))
    }

    Scenario("an account named only for its balances is looked up too", BerlinGroupV1_3, IbanLookup) {
      val List(first, second) = routings.take(2).map(_.accountRouting.address)

      val (response, asked) = countingLookups(createConsent(
        ConsentAccessJson(accounts = Some(List(ref(first))), balances = Some(List(ref(second))))))

      response.code should equal(201)
      asked.sorted should equal(List(first, second).sorted)
    }

    Scenario("the PSU choosing the accounts of a bank-offered consent", BerlinGroupV1_3, IbanLookup) {
      val held = ibanAddressableAccountsHeldBy(resourceUser1)
      val iban = routings.find(r => held.contains((r.bankId.value, r.accountId.value))).get.accountRouting.address
      val offered = ConsentAccessJson(accounts = Some(Nil), balances = Some(Nil), transactions = Some(Nil))
      val consentId = createUnclaimedBerlinGroupConsent(body = Some(bgConsentPostBody().copy(access = offered))).consentId
      val refs = Some(List(ref(iban)))

      val (response, asked) = countingLookups(makePutRequest(
        (baseRequest / "obp" / "v7.0.0" / "my" / "consents" / consentId / "account-access").PUT <@ (user1),
        write(PutConsentPayloadJsonV510(ConsentAccessJson(accounts = refs, balances = refs, transactions = refs)))))

      response.code should equal(200)
      asked should equal(List(iban))
      consentViewsOf(consentId).map(_.view_id) should equal(List(
        SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID))
    }
  }

  Feature("An unknown IBAN is refused as before") {

    Scenario("in the accounts list", BerlinGroupV1_3, IbanLookup) {
      val known = routings.head.accountRouting.address
      val refs = Some(List(ref(known), ref(unknownIban)))

      val response = createConsent(ConsentAccessJson(accounts = refs, balances = refs))

      response.code should equal(404)
      response.body.toString should include(s"$BankAccountNotFoundByIban Current IBAN is $unknownIban")
    }

    Scenario("in the balances list only", BerlinGroupV1_3, IbanLookup) {
      val known = routings.head.accountRouting.address

      val response = createConsent(ConsentAccessJson(accounts = Some(List(ref(known))), balances = Some(List(ref(unknownIban)))))

      response.code should equal(400)
      response.body.toString should include(s"$InvalidConnectorResponse IBAN: $unknownIban")
    }
  }
}

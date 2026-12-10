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

package code.bankconnectors

import code.setup.{DefaultUsers, ServerSetupWithTestData}
import com.openbankproject.commons.model.CounterpartyTrait
import net.liftweb.common.Box
import net.liftweb.util.Helpers.randomString
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._

/**
 * The payee a payment names: getOrCreateCounterparty reuses a Counterparty the paying account
 * already saved for the same routing, and otherwise creates one.
 *
 * Two rules are checked here. A payee is looked for only among the paying bank, account and view's own
 * Counterparties. A new payee whose name is already taken gets a number, so the payment does not fail.
 */
class GetOrCreateCounterpartyTest extends ServerSetupWithTestData with DefaultUsers {

  object GetOrCreateCounterparty extends Tag("GetOrCreateCounterparty")

  private val viewId = "owner"

  // The paying side: a bank and account of its own for each test, so earlier tests cannot interfere.
  private case class Payer(bankId: String, accountId: String)

  private def newPayer(): Payer =
    Payer("bank." + randomString(8).toLowerCase, "acc-" + randomString(8).toLowerCase)

  private def payee(payer: Payer, name: String, bic: String, accountAddress: String): Box[CounterpartyTrait] =
    Await.result(
      LocalMappedConnector.getOrCreateCounterparty(
        name = name,
        description = "Payee for a test payment",
        currency = "EUR",
        createdByUserId = resourceUser1.userId,
        thisBankId = payer.bankId,
        thisAccountId = payer.accountId,
        thisViewId = viewId,
        otherBankRoutingScheme = "BIC",
        otherBankRoutingAddress = bic,
        otherBranchRoutingScheme = "",
        otherBranchRoutingAddress = "",
        otherAccountRoutingScheme = "OBP",
        otherAccountRoutingAddress = accountAddress,
        otherAccountSecondaryRoutingScheme = "",
        otherAccountSecondaryRoutingAddress = "",
        callContext = None
      ),
      20.seconds
    )._1

  feature("Paying the same payee again") {
    scenario("The same routing from the same account gives the same Counterparty", GetOrCreateCounterparty) {
      val payer = newPayer()
      val first = payee(payer, "John Smith", "DEMCZZ22", "settlement-c").openOrThrowException("first payee")
      val second = payee(payer, "John Smith", "DEMCZZ22", "settlement-c").openOrThrowException("second payee")
      second.counterpartyId should equal(first.counterpartyId)
    }
  }

  feature("A payee is looked for only at the paying account") {
    scenario("Two accounts paying the same routing each get their own Counterparty", GetOrCreateCounterparty) {
      val payerA = newPayer()
      val payerB = newPayer()
      val fromA = payee(payerA, "Shared Beneficiary", "DEMDZZ22", "settlement-d").openOrThrowException("payee of A")
      val fromB = payee(payerB, "Shared Beneficiary", "DEMDZZ22", "settlement-d").openOrThrowException("payee of B")
      fromB.counterpartyId should not equal fromA.counterpartyId
      fromB.thisBankId should equal(payerB.bankId)
      fromB.thisAccountId should equal(payerB.accountId)
    }
  }

  feature("A name that is already taken") {
    scenario("A new routing under a taken name gets a numbered name instead of failing", GetOrCreateCounterparty) {
      val payer = newPayer()
      val first = payee(payer, "John Smith", "DEMBZZ22", "settlement-b").openOrThrowException("first payee")
      val second = payee(payer, "John Smith", "DEMCZZ22", "settlement-c").openOrThrowException("second payee")
      val third = payee(payer, "John Smith", "DEMEZZ22", "settlement-e").openOrThrowException("third payee")
      first.name should equal("John Smith")
      second.name should equal("John Smith (2)")
      third.name should equal("John Smith (3)")
      second.otherBankRoutingAddress should equal("DEMCZZ22")
    }

    scenario("A long name is shortened so its number still fits", GetOrCreateCounterparty) {
      val payer = newPayer()
      // 36 characters: the longest name the Counterparty name column holds.
      val longName = "Beneficiary with a very long name 36"
      longName.length should equal(36)
      payee(payer, longName, "DEMBZZ22", "settlement-b").openOrThrowException("first payee")
      val second = payee(payer, longName, "DEMCZZ22", "settlement-c").openOrThrowException("second payee")
      second.name should equal("Beneficiary with a very long nam (2)")
      second.name.length should equal(36)
    }
  }
}

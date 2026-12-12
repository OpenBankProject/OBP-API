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

package code.model.dataAccess

import code.bankconnectors.DoobieBankAccountRoutingQueries
import code.setup.ServerSetup
import com.openbankproject.commons.model.{AccountId, BankId}
import net.liftweb.util.Helpers.randomString

/**
 * The routings of an account come back ordered by scheme, whatever order they were stored in.
 * Responses list them in this order, and callers that need one routing take the first.
 */
class MappedBankAccountRoutingOrderTest extends ServerSetup {

  Feature("The order of an account's routings") {
    Scenario("Routings stored out of order come back ordered by scheme") {
      val bankId = "bank." + randomString(8).toLowerCase
      val accountId = "acc-" + randomString(8).toLowerCase
      val stored = List("IBAN" -> "DE89370400440532013000", "AccountNumber" -> "123456789", "BBAN" -> "370400440532013000", "AccountId" -> accountId)
      stored.foreach { case (scheme, address) =>
        DoobieBankAccountRoutingQueries.create(BankId(bankId), AccountId(accountId), scheme, address)
      }
      val account = MappedBankAccount.insert(bankId, accountId, accountCurrency = "EUR")

      account.accountRoutings.map(_.scheme) should equal(List("AccountId", "AccountNumber", "BBAN", "IBAN"))
      account.accountRoutings.map(r => r.scheme -> r.address) should equal(stored.sortBy(_._1))
    }
  }
}

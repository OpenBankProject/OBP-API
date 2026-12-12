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

import code.transaction.TransactionQuery
import com.openbankproject.commons.model.{AccountId, BankId}
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/**
 * LocalMappedConnector caches the transactions of an account in two shapes, Transaction and
 * TransactionCore. The two must not share a cache key: a hit would hand one shape to a caller
 * expecting the other.
 */
class TransactionsCacheKeysTest extends AnyFlatSpec with Matchers {

  private val bankId = BankId("bank-1")
  private val accountId = AccountId("account-1")
  private val params = TransactionQuery.fromQueryParams(Nil)

  "the Transaction and TransactionCore cache keys" should "differ for the same account and params" in {
    TransactionsCacheKeys.transactions(bankId, accountId, params) should not be
      TransactionsCacheKeys.transactionsCore(bankId, accountId, params)
  }

  "the Transaction cache key" should "carry the account and the whole query" in {
    TransactionsCacheKeys.transactions(bankId, accountId, params) shouldBe
      "(code.bankconnectors.LocalMappedConnector,getTransactionsCached,bank-1_account-1_TransactionQuery(None,None,None,None,None,None))"
  }
}

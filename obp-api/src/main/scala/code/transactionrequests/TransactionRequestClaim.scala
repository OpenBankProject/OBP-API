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

package code.transactionrequests

import net.liftweb.mapper._

/**
 * A transaction request that one caller has claimed for execution. The unique key lets only one
 * caller hold the claim, so a transaction request that a connector keeps outside the mapped store
 * is still executed at most once. Rows are written by DoobieTransactionRequestQueries.
 */
class TransactionRequestClaim extends LongKeyedMapper[TransactionRequestClaim] with IdPK {
  def getSingleton: TransactionRequestClaim.type = TransactionRequestClaim

  object TransactionRequestId extends MappedString(this, 255)
}

object TransactionRequestClaim extends TransactionRequestClaim with LongKeyedMetaMapper[TransactionRequestClaim] {
  override def dbIndexes: List[BaseIndex[TransactionRequestClaim]] = UniqueIndex(TransactionRequestId) :: super.dbIndexes
}

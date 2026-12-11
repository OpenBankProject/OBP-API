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
 * A claim on booking a payment that the mapped transaction request store does not hold, because a
 * connector keeps it elsewhere (a stored procedure, REST or RabbitMQ connector, for example).
 *
 * A payment in the mapped store is claimed by moving its status out of the one it waits in. A payment kept
 * elsewhere cannot be claimed that way, so it is claimed here instead: inserting its row is the claim, and
 * the unique index on the payment's id lets only one caller insert it. The row is kept after booking, so a
 * payment is never booked a second time.
 *
 * `outcome` says how far booking got: CLAIMED while it runs, BOOKED when it finished, FAILED when it failed.
 * A payment left CLAIMED or FAILED needs someone to check with the system that keeps it whether the money
 * moved; `detail` holds the error booking failed with. This includes a booking that the bank refused
 * outright, for example for lack of funds: a connector reports a refusal and a lost answer in the same way,
 * so OBP does not try to tell them apart. If no money moved and the payment should be authorised again,
 * delete its row here and, in the system that keeps it, set the payment back to the status it waited in
 * before it was authorised (RCVD for a payment authorised on its own).
 */
class PaymentBookingClaim extends LongKeyedMapper[PaymentBookingClaim] with IdPK with CreatedUpdated {
  def getSingleton: PaymentBookingClaim.type = PaymentBookingClaim

  object transactionRequestId extends MappedString(this, 255) {
    override def dbColumnName = "transaction_request_id"
  }
  object outcome extends MappedString(this, 32) {
    override def dbColumnName = "outcome"
  }
  object detail extends MappedString(this, 2000) {
    override def dbColumnName = "detail"
    override def defaultValue: Null = null
  }
}

object PaymentBookingClaim extends PaymentBookingClaim with LongKeyedMetaMapper[PaymentBookingClaim] {
  override def dbTableName = "payment_booking_claim"
  override def dbIndexes = UniqueIndex(transactionRequestId) :: super.dbIndexes

  val Claimed = "CLAIMED"
  val Booked = "BOOKED"
  val Failed = "FAILED"
}

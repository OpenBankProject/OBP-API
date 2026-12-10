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

import code.api.util.CallContext
import code.api.util.ErrorMessages.UnknownError
import code.api.util.NewStyle
import code.bankconnectors.DoobieTransactionRequestQueries
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model.{BankId, TransactionRequestId}
import com.openbankproject.commons.model.enums.TransactionRequestStatus.PENDING
import net.liftweb.common.Full

import scala.concurrent.Future

/**
 * What the endpoints that book a payment after its challenge share, so that each payment is booked at
 * most once wherever it is kept and wherever its money moves.
 */
object PaymentBooking extends MdcLoggable {

  /** The connector methods that book a payment after its challenge: the one called, and the one it calls. */
  val BookingMethodsV210: List[String] = List("createTransactionAfterChallengeV210", "makePaymentv210")

  /** The connector method that books a transfer (TRANSFER_TO_PHONE, TRANSFER_TO_ATM, TRANSFER_TO_ACCOUNT) after its challenge. */
  val BookingMethodsV300: List[String] = List("createTransactionAfterChallengev300")

  /**
   * True when booking a payment of this bank with `bookingMethods` moves money only in OBP's own
   * database. Then a booking that failed and recorded no transaction moved nothing, and the payment can
   * wait for an answer again. That holds when the connector is the mapped one, or when it is the star
   * connector and every booking method routes to the mapped one for this bank. Any other connector hands
   * the booking to a system outside OBP, which may have moved the money before the failure reached OBP.
   */
  def runsInThisDatabase(bankId: BankId, bookingMethods: List[String] = BookingMethodsV210): Boolean =
    code.bankconnectors.Connector.connector.vend match {
      case code.bankconnectors.LocalMappedConnector => true
      case star if star eq code.bankconnectors.StarConnector =>
        bookingMethods.forall { method =>
          code.bankconnectors.getConnectorNameAndMethodRouting(method, Array[(String, AnyRef)]("bankId" -> bankId))._2 == "mapped"
        }
      case _ => false
    }

  /** True when the mapped transaction request store holds the payment. */
  def inMappedStore(paymentId: TransactionRequestId): Boolean =
    TransactionRequests.transactionRequestProvider.vend.getMappedTransactionRequest(paymentId).isDefined

  /**
   * Books a payment the mapped store holds with `book`, which calls the connector methods
   * `bookingMethods`. When booking fails in a system outside OBP (see runsInThisDatabase), that system
   * may have moved the money, so the payment is marked PENDING: no answer to its challenge can book it
   * again, and someone has to check with that system. A failure to book is passed on.
   */
  def keepPendingWhenBookingFailsOutside[A](bankId: BankId, paymentId: TransactionRequestId, bookingMethods: List[String],
                                           callContext: Option[CallContext])(book: => Future[A]): Future[A] =
    Future.unit.flatMap(_ => book).recoverWith { case error if !runsInThisDatabase(bankId, bookingMethods) =>
      logger.error(s"Booking payment ${paymentId.value} failed in a system outside OBP, which may have moved the money; " +
        s"it is marked ${PENDING.toString}. Check with that system before it is authorised again.", error)
      NewStyle.function.saveTransactionRequestStatusImpl(paymentId, PENDING.toString, callContext)
        .recover { case statusError =>
          logger.error(s"Payment ${paymentId.value} could not be marked ${PENDING.toString} after its booking failed.", statusError)
        }
        .transformWith(_ => Future.failed(error)) // the booking failure is what the caller needs to see
    }

  /**
   * Claims a payment that the mapped store does not hold, and books it with `book` only if this call
   * claimed it. Gives None when another caller claimed it first. See bookClaimedPaymentHeldElsewhere for
   * what happens after the claim.
   */
  def bookPaymentHeldElsewhere[A](paymentId: TransactionRequestId, callContext: Option[CallContext])
                                 (book: => Future[A]): Future[Option[A]] =
    Future(DoobieTransactionRequestQueries.claimPaymentHeldElsewhere(paymentId.value)).flatMap {
      case Full(true) => bookClaimedPaymentHeldElsewhere(paymentId, callContext)(book).map(Some(_))
      case Full(false) => Future.successful(None)
      case other => Future.failed(new RuntimeException(s"$UnknownError Payment ${paymentId.value} could not be claimed for booking: $other"))
    }

  /**
   * Books a payment that the mapped store does not hold and that this caller has claimed (see
   * DoobieTransactionRequestQueries.claimPaymentHeldElsewhere), and records how booking ended.
   *
   * OBP cannot tell whether the money moved before such a booking failed. So the claim stays, the
   * payment is never booked again, and it is marked PENDING: its claim's outcome says FAILED, and someone
   * has to check with the system that keeps it. A failure to book is passed on.
   */
  def bookClaimedPaymentHeldElsewhere[A](paymentId: TransactionRequestId, callContext: Option[CallContext])
                                        (book: => Future[A]): Future[A] = {
    def recordOutcome(outcome: String, detail: Option[String]): Future[Unit] =
      Future(DoobieTransactionRequestQueries.recordBookingOutcome(paymentId.value, outcome, detail)).map {
        case Full(true) => ()
        case other => logger.error(s"Could not record the booking outcome $outcome of payment ${paymentId.value}: $other")
      }
    Future.unit.flatMap(_ => book).transformWith {
      case scala.util.Success(booked) =>
        recordOutcome(PaymentBookingClaim.Booked, None).map(_ => booked)
      case scala.util.Failure(error) =>
        logger.error(s"Booking payment ${paymentId.value}, which a connector keeps outside the mapped store, failed. " +
          s"It will not be booked again and is marked ${PENDING.toString}: check with the system that keeps it " +
          "whether the money moved.", error)
        recordOutcome(PaymentBookingClaim.Failed, Option(error.getMessage))
          .flatMap(_ => NewStyle.function.saveTransactionRequestStatusImpl(paymentId, PENDING.toString, callContext))
          .recover { case statusError =>
            logger.error(s"Payment ${paymentId.value} could not be marked ${PENDING.toString} after its booking failed; " +
              "the system that keeps it still shows its earlier status.", statusError)
          }
          .transformWith(_ => Future.failed(error)) // the booking failure is what the caller needs to see
    }
  }
}

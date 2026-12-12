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

import code.api.util.DoobieUtil
import code.util.Helper.MdcLoggable
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import net.liftweb.common.{Box, Failure, Full}
import net.liftweb.util.Helpers.tryo

import java.sql.{SQLException, Timestamp}

object DoobieTransactionRequestQueries extends MdcLoggable {

  /**
   * Atomically locks the transaction request row using SELECT FOR UPDATE.
   * This ensures that concurrent MFA challenge answers cannot be processed simultaneously
   * for the same transaction request.
   *
   * Returns the locked row's status as Some, or None when the request id does not exist.
   * `.option` (not `.unique`) is deliberate: a missing row must not raise an exception, so
   * the caller can let the downstream lookup return the correct 404 instead of a misleading
   * "lock failed" 400.
   */
  def atomicallyLockTransactionRequest(transReqId: String, maxWaitSeconds: Option[Int] = None): ConnectionIO[Option[String]] = {
    val selectLock =
      fr"SELECT mstatus FROM mappedtransactionrequest" ++ DoobieUtil.lockHint ++
        fr"WHERE mtransactionrequestid = $transReqId" ++ DoobieUtil.forUpdate
    maxWaitSeconds match {
      case Some(seconds) => DoobieUtil.lockWithin[String](selectLock, seconds)
      case None => selectLock.query[String].option
    }
  }

  /**
   * Box semantics: Full(Some(status)) = row locked; Full(None) = request id does not exist
   * (query ran cleanly); Failure = a genuine DB/lock error. Callers check `.isDefined` on the
   * Box, so only a real lock failure short-circuits with 400 — a missing row falls through.
   *
   * With `maxWaitSeconds` a lock that another request still holds after that time is a Failure.
   */
  def lockTransactionRequest(transReqId: String, maxWaitSeconds: Option[Int] = None): Box[Option[String]] = {
    // The FOR UPDATE lock is only useful when it is HELD after this method returns, which requires
    // the request-scoped transaction. Outside a request scope, runUpdate falls back to a standalone
    // transactor that commits (and releases the lock) immediately — a silent no-op lock. Warn loudly
    // so a scheduler/background caller does not proceed believing it holds mutual exclusion.
    if (!DoobieUtil.hasRequestScopeConnection) {
      logger.warn(s"lockTransactionRequest($transReqId) called without a request-scoped connection: " +
        "the FOR UPDATE lock is released immediately and provides NO mutual exclusion.")
    }
    tryo {
      DoobieUtil.runUpdate(atomicallyLockTransactionRequest(transReqId, maxWaitSeconds))
    }
  }

  /**
   * Moves a transaction request from one status to another only if it still has the status the caller
   * read: one conditional update, so of two requests racing for the same move exactly one wins. Full(true)
   * = this call made the move; Full(false) = the status had already changed; Failure = the update failed.
   *
   * This is a guarantee of the mapped store. A connector that keeps transaction requests elsewhere has to
   * give the same one itself.
   */
  def compareAndSetStatus(transReqId: String, from: String, to: String): Box[Boolean] = {
    val now = new Timestamp(System.currentTimeMillis())
    tryo {
      DoobieUtil.runUpdate(
        sql"""UPDATE mappedtransactionrequest SET mstatus = $to, updatedat = $now
              WHERE mtransactionrequestid = $transReqId AND mstatus = $from""".update.run
      ) == 1
    }
  }

  /**
   * Claims a payment that the mapped store does not hold for booking, by inserting its row into
   * payment_booking_claim with the outcome CLAIMED. The unique index on the payment's id lets one insert
   * succeed; any other finds the row there already. Full(true) = this call claimed the payment;
   * Full(false) = it had been claimed already; Failure = the insert failed for another reason.
   *
   * The insert is committed at once, in a transaction of its own. The payment is booked by a system
   * outside this database, so a rollback of the request transaction would not undo the booking, and must
   * not undo the claim either.
   */
  def claimPaymentHeldElsewhere(transReqId: String): Box[Boolean] = {
    val now = new Timestamp(System.currentTimeMillis())
    val claimed = code.transactionrequests.PaymentBookingClaim.Claimed
    tryo {
      DoobieUtil.runUpdateInOwnTransaction(
        sql"""INSERT INTO payment_booking_claim (transaction_request_id, outcome, createdat, updatedat)
              VALUES ($transReqId, $claimed, $now, $now)""".update.run
      ) == 1
    } match {
      case Failure(_, Full(error), _) if isUniqueViolation(error) => Full(false)
      case other => other
    }
  }

  /**
   * Records how booking a payment claimed by claimPaymentHeldElsewhere ended: BOOKED or FAILED, with the
   * error in `detail`. Committed at once, like the claim. Full(true) = the claim's row was updated.
   */
  def recordBookingOutcome(transReqId: String, outcome: String, detail: Option[String]): Box[Boolean] = {
    val now = new Timestamp(System.currentTimeMillis())
    val shortDetail = detail.map(fitDetail)
    tryo {
      DoobieUtil.runUpdateInOwnTransaction(
        sql"""UPDATE payment_booking_claim SET outcome = $outcome, detail = $shortDetail, updatedat = $now
              WHERE transaction_request_id = $transReqId""".update.run
      ) == 1
    }
  }

  /**
   * `text` cut to fit payment_booking_claim.detail, a column of 2000. Oracle counts that length in bytes
   * by default, so the text is cut to 2000 bytes of UTF-8, between whole characters.
   */
  private[bankconnectors] def fitDetail(text: String): String = {
    val maxBytes = 2000
    def utf8Length(codePoint: Int): Int =
      if (codePoint < 0x80) 1 else if (codePoint < 0x800) 2 else if (codePoint < 0x10000) 3 else 4
    var end = 0
    var used = 0
    var fits = true
    while (fits && end < text.length) {
      val codePoint = text.codePointAt(end)
      if (used + utf8Length(codePoint) <= maxBytes) {
        used += utf8Length(codePoint)
        end += Character.charCount(codePoint)
      } else fits = false
    }
    text.substring(0, end)
  }

  /**
   * True when `error`, or an error that caused it, is a unique constraint violation. PostgreSQL and H2
   * report one with SQLSTATE 23505. MySQL, MariaDB, SQL Server and Oracle use the general 23000 for every
   * integrity constraint violation, so for them the vendor's error code tells a duplicate key apart: 1062
   * (MySQL, MariaDB), 2627 and 2601 (SQL Server), 1 (Oracle ORA-00001).
   */
  private[bankconnectors] def isUniqueViolation(error: Throwable): Boolean =
    Iterator.iterate(error)(_.getCause).takeWhile(_ != null).take(10).exists {
      case e: SQLException => e.getSQLState match {
        case "23505" => true
        case "23000" => Set(1062, 2627, 2601, 1).contains(e.getErrorCode)
        case _ => false
      }
      case _ => false
    }
}

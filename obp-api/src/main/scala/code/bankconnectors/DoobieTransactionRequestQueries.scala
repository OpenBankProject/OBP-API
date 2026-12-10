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
import code.transactionrequests.TransactionRequestClaim
import code.util.Helper.MdcLoggable
import doobie._
import doobie.implicits._
import net.liftweb.common.Box
import net.liftweb.util.Helpers.tryo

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
  def atomicallyLockTransactionRequest(transReqId: String): ConnectionIO[Option[String]] = {
    val selectLock =
      fr"SELECT mstatus FROM mappedtransactionrequest" ++ DoobieUtil.lockHint ++
        fr"WHERE mtransactionrequestid = $transReqId" ++ DoobieUtil.forUpdate
    selectLock.query[String].option
  }

  /**
   * Box semantics: Full(Some(status)) = row locked; Full(None) = request id does not exist
   * (query ran cleanly); Failure = a genuine DB/lock error. Callers check `.isDefined` on the
   * Box, so only a real lock failure short-circuits with 400 — a missing row falls through.
   */
  def lockTransactionRequest(transReqId: String): Box[Option[String]] = {
    // The FOR UPDATE lock is only useful when it is HELD after this method returns, which requires
    // the request-scoped transaction. Outside a request scope, runUpdate falls back to a standalone
    // transactor that commits (and releases the lock) immediately — a silent no-op lock. Warn loudly
    // so a scheduler/background caller does not proceed believing it holds mutual exclusion.
    if (!DoobieUtil.hasRequestScopeConnection) {
      logger.warn(s"lockTransactionRequest($transReqId) called without a request-scoped connection: " +
        "the FOR UPDATE lock is released immediately and provides NO mutual exclusion.")
    }
    tryo {
      DoobieUtil.runUpdate(atomicallyLockTransactionRequest(transReqId))
    }
  }

  /**
   * Moves a transaction request from one status to another only if it still has the status the caller
   * read: one conditional update, so of two requests racing for the same move exactly one wins. Full(true)
   * = this call made the move; Full(false) = the status had already changed; Failure = the update failed.
   *
   * This is a guarantee of the mapped store. A transaction request kept elsewhere is claimed with
   * claimTransactionRequest instead.
   */
  def compareAndSetStatus(transReqId: String, from: String, to: String): Box[Boolean] =
    tryo {
      DoobieUtil.runUpdate(
        sql"""UPDATE mappedtransactionrequest SET mstatus = $to
              WHERE mtransactionrequestid = $transReqId AND mstatus = $from""".update.run
      ) == 1
    }

  private def claimTable = Fragment.const(TransactionRequestClaim.dbTableName)
  private def claimColumn = Fragment.const(TransactionRequestClaim.TransactionRequestId.dbColumnName)

  /**
   * Claims a transaction request for execution in OBP-API's own claim table, whoever stores it. The claim
   * is committed at once, so other requests see it straight away. Full(true) = this call holds the claim;
   * Full(false) = another caller claimed it already; Failure = the insert failed for another reason.
   */
  def claimTransactionRequest(transReqId: String): Box[Boolean] =
    tryo {
      try DoobieUtil.runUpdateCommitted(
        (fr"INSERT INTO" ++ claimTable ++ fr"(" ++ claimColumn ++ fr") VALUES ($transReqId)").update.run) == 1
      catch {
        // a duplicate key: SQL states of class 23 are integrity constraint violations
        case e: java.sql.SQLException if Option(e.getSQLState).exists(_.startsWith("23")) => false
      }
    }

  /** Gives up a claim, so the transaction request can be claimed and executed again. */
  def releaseTransactionRequestClaim(transReqId: String): Box[Int] =
    tryo {
      DoobieUtil.runUpdateCommitted(
        (fr"DELETE FROM" ++ claimTable ++ fr"WHERE" ++ claimColumn ++ fr"= $transReqId").update.run)
    }
}

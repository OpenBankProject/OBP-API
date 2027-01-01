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

package code.messageoutbox

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.actorsystem.ObpActorSystem
import code.api.util.CommonsEmailWrapper
import code.bankconnectors.opencorridor.OpenCorridorPublisher
import code.util.Helper.MdcLoggable
import net.liftweb.common.{Box, Failure, Full}
import org.json4s._
import org.json4s.native.Serialization

import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import scala.concurrent.Await
import scala.concurrent.duration._

/**
 * Publishes message_outbox rows and records the replies. Runs on the
 * actor-system scheduler (started from Boot), one pass per tick, rows
 * processed serially — throughput is not the concern here, at-least-once
 * delivery with a recorded audit trail is.
 *
 * The loop, backoff and PENDING/DELIVERED/STICKY supervision are generic;
 * each `outbox_type` contributes its publish + reply interpretation. A row
 * whose type has no registered publisher goes STICKY (an operator problem,
 * not a retry problem).
 *
 * OPEN_CORRIDOR reply handling (locked wire contract §4.2/§4.4):
 *  - transport failure / timeout / broker unregistered → row stays PENDING,
 *    attempts+1 (retried next tick; exponential backoff by attempts).
 *  - errorCode == "" → DELIVERED, except a settlement instruction, which is
 *    DELIVERED only when the bank reports status FINAL; SUBMITTED / SETTLING
 *    keep the row PENDING — redelivery IS the status poll, and the Bank Node
 *    never pays twice for the same idempotency_key.
 *  - OBP-BANK-NODE-SETTLEMENT-FAILED and CBS-DELIVERY-FAILED → stay PENDING:
 *    both are transient on the node side and redelivery is safe (idempotent
 *    verification; the CBS dedupes on transaction_request_id).
 *  - COMMITMENT-MISMATCH / BAD-MESSAGE / NOT-IMPLEMENTED /
 *    SETTLEMENT-NOT-CONFIGURED / SETTLEMENT-BELOW-MINIMUM / CBS-REJECTED → STICKY: retry cannot fix it;
 *    it needs an operator (GET /management/message-outbox + /retry). The
 *    error and full reply are recorded — never swallowed. CBS-REJECTED is
 *    the bank's CBS refusing the credit itself (unknown account, name
 *    mismatch) — the asynchronous beneficiary refusal, distinct from the
 *    transient CBS-DELIVERY-FAILED.
 *  - Every outcome that keeps a row PENDING counts an attempt. Once a row has
 *    used open_corridor.outbox_max_attempts of them (a transport failure that
 *    never clears, a retryable error that keeps coming back, or a settlement
 *    that never reaches FINAL), it goes STICKY and is logged at ERROR, so an
 *    operator reconciles it instead of the relay resending it for ever. Its
 *    last_error keeps the underlying cause.
 *
 * EMAIL: each row is first claimed (MessageOutbox.claimForDelivery), so with
 * several instances only one sends it. Sent → DELIVERED. Not sent → stays
 * PENDING and is retried with the same backoff, until maxEmailAttempts, then
 * STICKY (an address or mail server an operator must look at).
 *
 * WEBHOOK: claimed the same way, then posted by WebhookOutbox.deliver, which
 * says which replies are retried and which go STICKY at once.
 */
object MessageOutboxRelay extends MdcLoggable {

  private implicit val formats: org.json4s.Formats = code.api.util.CustomJsonFormats.nullTolerateFormats

  /** Base backoff between attempts for a row; doubles per attempt, capped. */
  private val baseBackoff = 10.seconds
  private val maxBackoff = 10.minutes
  /** Cap on how long one row's publish may block the (serial) relay pass. */
  private val perRowTimeout = 60.seconds
  /** Attempts after which an EMAIL row that could not be sent goes STICKY. */
  private val maxEmailAttempts = 8
  /** Attempts after which an OPEN_CORRIDOR row still PENDING goes STICKY. The backoff reaches its
    * 10 minute cap after 6 attempts, so the default of 144 gives up after roughly a day. Read on
    * every row so that a change to the prop applies without a restart. */
  val defaultMaxOpenCorridorAttempts = 144
  def maxOpenCorridorAttemptsInEffect: Int =
    code.api.util.APIUtil.getPropsAsIntValue("open_corridor.outbox_max_attempts", defaultMaxOpenCorridorAttempts)
  /** A pass can outlast the interval (many emails, or a slow publish); the scheduler would then
    * start another over the same PENDING rows and deliver them twice. */
  private val passRunning = new AtomicBoolean(false)

  // OPEN_CORRIDOR errors retrying cannot fix. CBS-DELIVERY-FAILED is
  // deliberately NOT here: a CBS being down is transient, and with credit
  // notifications sent at promise time a sticky classification would park
  // every credit that hits a CBS blip. CBS-REJECTED IS here: the CBS
  // answered and refused the beneficiary — redelivering the same credit
  // cannot change its mind.
  private val openCorridorStickyErrorCodes = Set(
    "OBP-BANK-NODE-COMMITMENT-MISMATCH",
    "OBP-BANK-NODE-BAD-MESSAGE",
    "OBP-BANK-NODE-NOT-IMPLEMENTED",
    "OBP-BANK-NODE-SETTLEMENT-NOT-CONFIGURED",
    "OBP-BANK-NODE-CBS-REJECTED",
    // The promise on the chain was signed by a wallet other than the one the sending bank published.
    "OBP-BANK-NODE-PROMISE-SIGNER-MISMATCH",
    // The sending bank's published wallet differs from the one the receiving node remembers for it: an operator must accept the change first.
    "OBP-BANK-NODE-PROMISE-SIGNER-CHANGED",
    // The net sizes to less than one rail output may carry; the amount is
    // fixed by the instruction, so every resend is refused the same way.
    "OBP-BANK-NODE-SETTLEMENT-BELOW-MINIMUM"
  )

  /** Whether a Bank Node error reply means resending cannot help. */
  private[messageoutbox] def isStickyOpenCorridorError(errorCode: String): Boolean =
    openCorridorStickyErrorCodes.exists(errorCode.startsWith)

  def start(intervalSeconds: Long): Unit = {
    implicit val executor = ObpActorSystem.localActorSystem.dispatcher
    ObpActorSystem.localActorSystem.scheduler.scheduleAtFixedRate(
      initialDelay = scala.concurrent.duration.Duration(intervalSeconds, TimeUnit.SECONDS),
      interval = scala.concurrent.duration.Duration(intervalSeconds, TimeUnit.SECONDS)
    )(new Runnable {
        def run(): Unit =
          if (passRunning.compareAndSet(false, true)) {
            try relayOnePass()
            catch { case e: Throwable => logger.error("message outbox relay pass failed", e) }
            finally passRunning.set(false)
          }
      }
    )
    logger.info(s"message outbox relay started (interval ${intervalSeconds}s)")
  }

  /** One pass over the PENDING rows that are due (backoff by attempts). */
  def relayOnePass(): Unit = {
    val now = System.currentTimeMillis()
    // Open Corridor rows are only relayed where Open Corridor is enabled; emails always are.
    val openCorridorEnabled = code.api.util.APIUtil.getPropsAsBoolValue("open_corridor_enabled", false)
    val due = MessageOutbox.pending()
      .filter(row => row.outboxType != MessageOutbox.TYPE_OPEN_CORRIDOR || openCorridorEnabled)
      .filter { row =>
      val backoff = (baseBackoff * math.pow(2, math.min(row.attempts, 6)).toLong).min(maxBackoff)
      row.updatedAt.getTime + backoff.toMillis <= now || row.attempts == 0
    }
    if (due.nonEmpty) logger.debug(s"message outbox relay: ${due.size} row(s) due")
    // One bad row must not stop the rows behind it from being relayed in this pass.
    due.foreach { row =>
      try relayRow(row)
      catch { case e: Exception => logger.error(s"message outbox row ${row.id}: relay failed: ${e.getMessage}", e) }
    }
  }

  def relayRow(row: MessageOutbox): Unit = row.outboxType match {
    case MessageOutbox.TYPE_OPEN_CORRIDOR => relayOpenCorridorRow(row)
    case MessageOutbox.TYPE_EMAIL => relayEmailRow(row)
    case MessageOutbox.TYPE_WEBHOOK => WebhookOutbox.deliver(row)
    case other =>
      MessageOutbox.markSticky(row.id, row.attempts + 1, s"no publisher registered for outbox_type '$other'")
      logger.error(s"message outbox row ${row.id}: unknown outbox_type '$other' — STICKY")
  }

  private def relayEmailRow(read: MessageOutbox): Unit =
    // Another instance's relay may have claimed it first; then it is theirs to send.
    if (MessageOutbox.claimForDelivery(read)) {
      val row = MessageOutbox.findById(read.id).openOrThrowException("claimed row")
      val sent: Box[String] =
        try {
          val email = MessageOutbox.emailPayload(row).toEmailContent
          if (email.htmlContent.isDefined) CommonsEmailWrapper.sendHtmlEmail(email)
          else CommonsEmailWrapper.sendTextEmail(email)
        } catch { case e: Throwable => Failure(s"email send failed: ${e.getMessage}") }
      sent match {
        case Full(messageId) =>
          MessageOutbox.markDelivered(row.id, messageId)
          logger.info(s"message outbox row ${row.id}: ${row.operationName} to ${row.targetId} DELIVERED")
        case failure =>
          val error = failure match {
            case Failure(msg, _, _) => msg
            case _ => "not sent (see the email log)"
          }
          // The claim already counted this attempt.
          val status = if (row.attempts >= maxEmailAttempts) MessageOutbox.STATUS_STICKY else MessageOutbox.STATUS_PENDING
          MessageOutbox.setStatusAndError(row.id, status, error.take(2000))
          logger.warn(s"message outbox row ${row.id}: ${row.operationName} to ${row.targetId} " +
            s"not sent (attempt ${row.attempts}, now $status): $error")
      }
    }

  private def relayOpenCorridorRow(row: MessageOutbox): Unit = {
    val replyBox: Box[com.openbankproject.commons.dto.InBoundOpenCorridorReply] =
      try {
        Await.result(
          OpenCorridorPublisher.publishRawAndAwaitReply(row.targetId, row.operationName, row.payloadJson),
          perRowTimeout
        )
      } catch {
        case e: Throwable => Failure(s"publish await failed: ${e.getMessage}")
      }

    replyBox match {
      case Full(reply) =>
        val replyJson = Serialization.write(reply)
        val errorCode = reply.status.errorCode
        if (errorCode.isEmpty) {
          val settlementStatus =
            if (row.operationName == "obp_settlement_instruction")
              (reply.data \ "status").extractOptAs[String].getOrElse("")
            else ""
          if (row.operationName == "obp_settlement_instruction" && settlementStatus != "FINAL") {
            // Broadcast but not final — keep polling by redelivery (§4.4).
            keepPendingOrGiveUp(row, error = "", replyJson = Some(replyJson), cause = s"settlement status '$settlementStatus' is not FINAL",
              logRetry = () => logger.info(s"message outbox row ${row.id}: settlement ${row.subjectId} status '$settlementStatus' — will re-poll"))
          } else {
            MessageOutbox.markDelivered(row.id, replyJson)
            logger.info(s"message outbox row ${row.id}: ${row.operationName} to ${row.targetId} DELIVERED")
          }
        } else if (isStickyOpenCorridorError(errorCode)) {
          MessageOutbox.markSticky(row.id, row.attempts + 1, errorCode, replyJson)
          logger.error(s"message outbox row ${row.id}: ${row.operationName} to ${row.targetId} " +
            s"STICKY error $errorCode — operator reconciliation required (subject ${row.subjectId})")
        } else {
          // Retryable business failure (e.g. SETTLEMENT-FAILED, CBS-DELIVERY-FAILED).
          keepPendingOrGiveUp(row, error = errorCode, replyJson = Some(replyJson), cause = s"replied $errorCode",
            logRetry = () => logger.warn(s"message outbox row ${row.id}: ${row.operationName} to ${row.targetId} " +
              s"replied $errorCode — will retry"))
        }
      case failure =>
        val error = failure match {
          case Failure(msg, _, _) => msg
          case _ => "no reply"
        }
        keepPendingOrGiveUp(row, error = error, replyJson = None, cause = s"transport failure: $error",
          logRetry = () => logger.warn(s"message outbox row ${row.id}: ${row.operationName} to ${row.targetId} " +
            s"transport failure (attempt ${row.attempts}): $error"))
    }
  }

  /**
   * This method records one more attempt on an OPEN_CORRIDOR row whose outcome would keep it
   * PENDING. Below the attempt limit the row stays PENDING and `logRetry` reports the retry. At the
   * limit the row goes STICKY instead, with the cause kept in last_error, and is logged at ERROR:
   * without a limit a message that can never be delivered is resent every backoff interval for ever
   * and never reaches the operator's reconciliation list. `replyJson`, when the node replied, is kept
   * as last_reply_json either way; with no reply the column keeps what an earlier attempt recorded.
   */
  private def keepPendingOrGiveUp(row: MessageOutbox, error: String, replyJson: Option[String], cause: String,
                                  logRetry: () => Unit): Unit = {
    val attempts = row.attempts + 1
    val maxAttempts = maxOpenCorridorAttemptsInEffect
    if (attempts >= maxAttempts) {
      val gaveUp = s"gave up after $attempts attempts: $cause".take(2000)
      replyJson match {
        case Some(reply) => MessageOutbox.markSticky(row.id, attempts, gaveUp, reply)
        case None        => MessageOutbox.markSticky(row.id, attempts, gaveUp)
      }
      logger.error(s"message outbox row ${row.id}: ${row.operationName} to ${row.targetId} " +
        s"STICKY after $attempts attempts ($cause) — operator reconciliation required (subject ${row.subjectId})")
    } else {
      replyJson match {
        case Some(reply) => MessageOutbox.recordAttempt(row.id, attempts, error.take(2000), reply)
        case None        => MessageOutbox.recordAttempt(row.id, attempts, error.take(2000))
      }
      logRetry()
    }
  }
}

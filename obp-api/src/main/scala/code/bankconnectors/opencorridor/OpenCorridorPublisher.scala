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

package code.bankconnectors.opencorridor

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.amqpbroker.{AmqpBankBroker, AmqpBankConnections}
import code.api.util.APIUtil
import code.api.util.ErrorMessages._
import code.bankconnectors.rabbitmq.ResponseCallback
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.dto._
import com.rabbitmq.client.AMQP.BasicProperties
import com.rabbitmq.client.CancelCallback
import net.liftweb.common.{Box, Failure, Full}
import org.json4s.native.Serialization.write
import org.json4s.jvalue2extractable

import java.util
import java.util.UUID
import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.Future
import org.json4s.jvalue2extractable

/**
 * Open Corridor Interface C publisher: server-initiated publish-and-await-reply to a
 * BANK's own RabbitMQ vhost, keyed by bank_id through the AmqpBankBroker
 * registry.
 *
 * Structurally the same RPC shape as `RabbitMQUtils.sendRequestUndGetResponseFromRabbitMQ`
 * (publish to a request queue, await on a per-request `replyTo` queue, correlate by
 * `correlationId`) but deliberately self-contained: `RabbitMQUtils`' object init hard-requires
 * the global `rabbitmq_connector.*` props, which describe the OBP adapter broker, not the
 * per-bank brokers this publisher talks to. The wire bodies are the flat lower_snake_case
 * DTOs from `com.openbankproject.commons.dto` (locked contract — see the MessageDocs in
 * `RabbitMQConnector_vOct2024`).
 */
object OpenCorridorPublisher extends MdcLoggable {

  private implicit val formats: org.json4s.Formats = code.api.util.CustomJsonFormats.nullTolerateFormats

  /** The queue each Bank Node reads, on its bank's own vhost. Not the Connector's `obp_rpc_queue`: a Bank Node and an Adapter reading one queue would take each other's messages. */
  val BANK_NODE_QUEUE_NAME = "obp_bank_node_queue"
  val REPLY_QUEUE_NAME_PREFIX = "obp_reply_queue"

  /** Application-level cap on how long to wait for the bank's reply; kept below the
    * 60s reply-queue TTL, mirroring the RabbitMQUtils setup. */
  val PUBLISH_RESPONSE_TIMEOUT_IN_MILLIS: Long =
    APIUtil.getPropsAsLongValue("open_corridor.publish_response_timeout", 30000L)

  private val rpcQueueArgs = new util.HashMap[String, AnyRef]()
  rpcQueueArgs.put("x-message-ttl", Integer.valueOf(60000))

  private val replyQueueArgs = new util.HashMap[String, AnyRef]()
  replyQueueArgs.put("x-expires", Integer.valueOf(60000))
  replyQueueArgs.put("x-message-ttl", Integer.valueOf(60000))

  private val cancelCallback: CancelCallback =
    (consumerTag: String) => logger.info(s"Open Corridor consumerTag($consumerTag) cancelled")

  /**
   * Publish one Interface C message to the bank's vhost and await the Bank Node's
   * reply envelope. `messageId` is the operation (`obp_credit_notification` /
   * `obp_settlement_instruction` / ...); the body is the flat wire DTO.
   *
   * The returned envelope's `status.errorCode` is NOT interpreted here beyond
   * parsing — callers must handle non-empty error codes explicitly (they must
   * never be swallowed).
   */
  def publishAndAwaitReply(bankId: String, messageId: String, wireBody: AnyRef): Future[Box[InBoundOpenCorridorReply]] =
    publishRawAndAwaitReply(bankId, messageId, write(wireBody))

  /** Same, but with an already-serialized wire body (the outbox stores payloads as JSON). */
  def publishRawAndAwaitReply(bankId: String, messageId: String, bodyJson: String): Future[Box[InBoundOpenCorridorReply]] = {
    AmqpBankBroker.findByBankId(bankId) match {
      case Full(broker) => publishToBroker(broker, messageId, bodyJson)
      case _ => Future.successful(Failure(s"$AmqpBankBrokerNotConfigured BANK_ID: $bankId"))
    }
  }

  private def publishToBroker(broker: AmqpBankBroker, messageId: String, bodyJson: String): Future[Box[InBoundOpenCorridorReply]] = {
    val replyJsonFuture: Future[String] =
      try {
        val connection = AmqpBankConnections.connectionFor(broker)
        val channel = connection.createChannel()

        val queueExists = try {
          val tempChannel = connection.createChannel()
          try {
            tempChannel.queueDeclarePassive(BANK_NODE_QUEUE_NAME)
            true
          } finally {
            if (tempChannel.isOpen) tempChannel.close()
          }
        } catch {
          case _: java.io.IOException => false
        }
        if (!queueExists) {
          channel.queueDeclare(BANK_NODE_QUEUE_NAME, true, false, false, rpcQueueArgs)
        }

        val replyQueueName = channel.queueDeclare(
          s"${REPLY_QUEUE_NAME_PREFIX}_${messageId.replace("obp_", "")}_${UUID.randomUUID.toString}",
          false, true, true, replyQueueArgs
        ).getQueue

        val correlationId = UUID.randomUUID().toString
        val props = new BasicProperties.Builder()
          .messageId(messageId)
          .contentType("application/json")
          .correlationId(correlationId)
          .replyTo(replyQueueName)
          .build()

        logger.info(s"Open Corridor publish: bank=${broker.bankId} messageId=$messageId correlationId=$correlationId replyTo=$replyQueueName")
        // Body content is never logged: credit notifications carry the commit–reveal
        // evidence (promise_salt / promise_preimage, with the payment instruction
        // embedded in the preimage) plus originator PII, none of which
        // SecureLogging.maskSensitive knows how to mask.
        logger.debug(s"Open Corridor publish body: ${bodyJson.length} chars (content not logged)")
        channel.basicPublish("", BANK_NODE_QUEUE_NAME, props, bodyJson.getBytes("UTF-8"))

        val responseCallback = new ResponseCallback(correlationId, channel)
        channel.basicConsume(replyQueueName, true, responseCallback, cancelCallback)
        code.api.util.FutureUtil.futureWithTimeout(responseCallback.take())(
          code.api.util.FutureUtil.EndpointTimeout(PUBLISH_RESPONSE_TIMEOUT_IN_MILLIS),
          code.api.util.FutureUtil.EndpointContext(None),
          global
        ).andThen {
          // On timeout the ResponseCallback never ran, so the per-publish channel is still open.
          case scala.util.Failure(_) =>
            try { if (channel.isOpen) channel.close() }
            catch { case e: Throwable => logger.debug(s"Open Corridor timeout channel cleanup failed: $e") }
        }
      } catch {
        case e: Throwable =>
          logger.warn(s"Open Corridor publish failed: bank=${broker.bankId} messageId=$messageId", e)
          Future.failed(e)
      }

    replyJsonFuture.map { replyJson =>
      logger.debug(s"Open Corridor reply: bank=${broker.bankId} messageId=$messageId body=${replyJson.length} chars (content not logged)")
      net.liftweb.util.Helpers.tryo(
        org.json4s.native.JsonMethods.parse(replyJson).extractAs[InBoundOpenCorridorReply]
      ) match {
        case Full(reply) =>
          logger.debug(s"Open Corridor reply parsed: bank=${broker.bankId} messageId=$messageId errorCode='${reply.status.errorCode}'")
          Full(reply)
        case _ =>
          // The raw body stays out of the Failure message — it propagates to callers
          // and can surface in API error responses. Log it at debug only, truncated,
          // where the SecureLogging funnel at least applies.
          logger.debug(s"Open Corridor reply did not parse as the inbound envelope: bank=${broker.bankId} messageId=$messageId body=${replyJson.take(500)}")
          Failure(s"$InvalidConnectorResponse Open Corridor reply did not parse as the inbound envelope. bank=${broker.bankId} messageId=$messageId")
      }
    }.recover {
      case e: Throwable => Failure(s"$OpenCorridorPublishFailed bank=${broker.bankId} messageId=$messageId Details: ${e.getMessage}")
    }
  }

  /** Publish `obp_credit_notification` to the CREDITOR (beneficiary) bank's vhost. */
  def sendCreditNotification(
    creditorBankId: String,
    message: OutBoundOpenCorridorCreditNotification
  ): Future[Box[InBoundOpenCorridorReply]] =
    publishAndAwaitReply(creditorBankId, "obp_credit_notification", message)

  /** Publish `obp_settlement_instruction` to the DEBTOR bank's vhost. */
  def sendSettlementInstruction(
    debtorBankId: String,
    message: OutBoundOpenCorridorSettlementInstruction
  ): Future[Box[InBoundOpenCorridorReply]] =
    publishAndAwaitReply(debtorBankId, "obp_settlement_instruction", message)
}

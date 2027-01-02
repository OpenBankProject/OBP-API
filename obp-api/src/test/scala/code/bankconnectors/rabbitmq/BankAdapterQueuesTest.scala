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

package code.bankconnectors.rabbitmq

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.amqpbroker.AmqpBankBroker
import code.api.util.ErrorMessages.{AmqpBankBrokerUnavailable, BankAdapterQueueNotFound, ServiceIsTooBusy}
import code.api.util.{APIUtil, NewStyle}
import code.bankconnectors.{StarConnector, bankIdOf}
import code.methodrouting.MethodRoutingCommons
import code.setup.{DefaultUsers, ServerSetupWithTestData}
import com.openbankproject.commons.dto.InBoundGetBankAccounts
import com.openbankproject.commons.model._
import com.rabbitmq.client.AMQP.BasicProperties
import com.rabbitmq.client.{Connection, ConnectionFactory, DefaultConsumer, Envelope}
import net.liftweb.common.{Box, Failure, Full}
import org.json4s._
import org.json4s.native.JsonMethods.parse
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.util.{Base64, Date, UUID}
import java.util.concurrent.ConcurrentLinkedQueue
import scala.concurrent.Await
import scala.concurrent.duration._
import scala.jdk.CollectionConverters._
import scala.util.Try

/**
 * Each bank with a broker record has its own Adapter, on its own virtual host.
 * The scenarios with messages need a RabbitMQ with its management API on this machine (guest/guest, ports 5672 and 15672) and are cancelled without one. They make their own virtual hosts and delete them.
 */
class BankAdapterQueuesTest extends ServerSetupWithTestData with DefaultUsers {

  object BankQueues extends Tag("BankAdapterQueues")

  private val methodName = "getBankAccounts"
  private val run = UUID.randomUUID.toString.take(8)
  private val bankA = BankId(s"queue-bank-a-$run")
  private val bankB = BankId(s"queue-bank-b-$run")
  private val bankWithoutRecord = BankId(s"queue-bank-shared-$run")

  private def account(bankId: BankId): BankIdAccountId = BankIdAccountId(bankId, AccountId(s"account-of-${bankId.value}"))
  private def bankAccount(id: BankIdAccountId): BankAccountCommons = BankAccountCommons(
    accountId = id.accountId, accountType = "CURRENT", balance = 1, currency = "GHS", name = "", label = "", number = "1", bankId = id.bankId,
    lastUpdate = new Date(), branchId = "", accountRoutings = Nil, accountRules = Nil, accountHolder = "")

  // ── the broker ────────────────────────────────────────────────────────────
  private def management(method: String, path: String, body: String = ""): Int = {
    val request = HttpRequest.newBuilder(URI.create(s"http://localhost:15672/api/$path"))
      .header("Authorization", "Basic " + Base64.getEncoder.encodeToString("guest:guest".getBytes))
      .header("Content-Type", "application/json")
      .timeout(java.time.Duration.ofSeconds(10))
      .method(method, HttpRequest.BodyPublishers.ofString(body)).build()
    HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build().send(request, HttpResponse.BodyHandlers.discarding()).statusCode()
  }

  /** Runs the test with virtual hosts of its own, which are deleted afterwards. */
  private def withVirtualHosts(names: String*)(test: => Unit): Unit = {
    assume(Try(management("GET", "overview")).toOption.contains(200), "no RabbitMQ management API on localhost:15672")
    try {
      names.foreach { name =>
        management("PUT", s"vhosts/$name") should (be(201) or be(204))
        management("PUT", s"permissions/$name/guest", """{"configure":".*","write":".*","read":".*"}""") should (be(201) or be(204))
      }
      test
    } finally names.foreach(name => management("DELETE", s"vhosts/$name"))
  }

  /** Stands in for a bank's Adapter: makes its queue the way an Adapter does, keeps what it receives and returns every account it is asked for. */
  private class StubAdapter(virtualHost: String) {
    val received = new ConcurrentLinkedQueue[List[String]]()
    val expirations = new ConcurrentLinkedQueue[String]()
    private val connection: Connection = {
      val factory = new ConnectionFactory()
      factory.setVirtualHost(virtualHost)
      factory.newConnection()
    }
    private val channel = connection.createChannel()
    channel.queueDeclare("obp_rpc_queue", true, false, false, null)
    channel.basicConsume("obp_rpc_queue", true, new DefaultConsumer(channel) {
      override def handleDelivery(consumerTag: String, envelope: Envelope, properties: BasicProperties, body: Array[Byte]): Unit = {
        val ids = for {
          JArray(accounts) <- List(parse(new String(body, "UTF-8")) \ "bankIdAccountIds")
          asked <- accounts
        } yield BankIdAccountId(BankId((asked \ "bankId" \ "value").extractAs[String]), AccountId((asked \ "accountId" \ "value").extractAs[String]))
        received.add(ids.map(_.bankId.value))
        expirations.add(String.valueOf(properties.getExpiration))
        val answer = InBoundGetBankAccounts(InboundAdapterCallContext(), Status("", Nil), ids.map(bankAccount))
        channel.basicPublish("", properties.getReplyTo, new BasicProperties.Builder().correlationId(properties.getCorrelationId).build(), write(answer).getBytes("UTF-8"))
      }
    })
    def banksAskedFor: List[List[String]] = received.asScala.toList
    def stop(): Unit = Try(connection.close())
  }

  private def register(bankId: BankId, virtualHost: String, port: Int = 5672): Unit =
    AmqpBankBroker.upsert(bankId.value, "localhost", port, virtualHost, "guest", "guest", useSsl = false)

  private def accountsAt(bankIds: BankId*): Box[List[String]] =
    Await.result(StarConnector.getBankAccounts(bankIds.toList.map(account), None), 70.seconds)._1.map(_.map(_.bankId.value))

  private def withRabbitMQRouting(test: => Unit): Unit = {
    val routingId = Await.result(NewStyle.function.createOrUpdateMethodRouting(
      MethodRoutingCommons(methodName, "rabbitmq_vOct2024", isBankIdExactMatch = false, bankIdPattern = None)), 20.seconds)
      .flatMap(_.methodRoutingId).openOrThrowException("could not store the method routing")
    try test finally {
      Await.result(NewStyle.function.deleteMethodRouting(routingId), 20.seconds)
      List(bankA, bankB).foreach(bankId => AmqpBankBroker.deleteByBankId(bankId.value))
    }
  }

  Feature("the bank a connector call is for") {
    Scenario("a payment is for the bank of the account that pays", BankQueues) {
      val from = "fromAccount" -> bankAccount(account(bankA))
      val to = "toAccount" -> bankAccount(account(bankB))
      bankIdOf(Array[(String, AnyRef)](from, to)) should equal(Some(bankA.value))
      bankIdOf(Array[(String, AnyRef)](to, from)) should equal(Some(bankB.value))
      bankIdOf(Array[(String, AnyRef)]("iban" -> "DE89")) should equal(None)
    }
  }

  Feature("each bank has its own queue") {

    Scenario("each Adapter gets only its own bank's messages, also when a call covers several banks", BankQueues) {
      withVirtualHosts(s"obp-test-a-$run", s"obp-test-b-$run") {
        withRabbitMQRouting {
          val (adapterA, adapterB) = (new StubAdapter(s"obp-test-a-$run"), new StubAdapter(s"obp-test-b-$run"))
          register(bankA, s"obp-test-a-$run")
          register(bankB, s"obp-test-b-$run")

          accountsAt(bankA) should equal(Full(List(bankA.value)))
          accountsAt(bankB) should equal(Full(List(bankB.value)))
          accountsAt(bankA, bankB).map(_.toSet) should equal(Full(Set(bankA.value, bankB.value)))

          adapterA.banksAskedFor should equal(List(List(bankA.value), List(bankA.value)))
          adapterB.banksAskedFor should equal(List(List(bankB.value), List(bankB.value)))
          // every message expires when OBP-API stops waiting for its answer
          adapterA.expirations.asScala.toSet should equal(Set(RabbitMQUtils.RABBITMQ_RESPONSE_TIMEOUT_IN_MILLIS.toString))

          // a changed record is used for the next message
          register(bankA, s"obp-test-b-$run")
          accountsAt(bankA) should equal(Full(List(bankA.value)))
          adapterB.banksAskedFor.last should equal(List(bankA.value))
          List(adapterA, adapterB).foreach(_.stop())
        }
      }
    }

    Scenario("a bank without a record uses the shared broker, and one with a record never does", BankQueues) {
      withVirtualHosts(s"obp-test-shared-$run", s"obp-test-a-$run") {
        setPropsValues("rabbitmq_connector.host" -> "localhost", "rabbitmq_connector.port" -> "5672", "rabbitmq_connector.username" -> "guest",
          "rabbitmq_connector.password" -> "guest", "rabbitmq_connector.virtual_host" -> s"obp-test-shared-$run")
        withRabbitMQRouting {
          val sharedAdapter = new StubAdapter(s"obp-test-shared-$run")
          accountsAt(bankWithoutRecord) should equal(Full(List(bankWithoutRecord.value)))

          // bank A's Adapter has not connected yet, so there is no queue on its virtual host
          register(bankA, s"obp-test-a-$run")
          accountsAt(bankA) match {
            case Failure(message, _, _) => message should startWith(BankAdapterQueueNotFound)
            case other => fail(s"expected a failure, got $other")
          }
          sharedAdapter.banksAskedFor should equal(List(List(bankWithoutRecord.value)))
          sharedAdapter.stop()
        }
      }
    }

    Scenario("one bank's broker being down does not affect another bank", BankQueues) {
      withVirtualHosts(s"obp-test-b-$run") {
        withRabbitMQRouting {
          val adapterB = new StubAdapter(s"obp-test-b-$run")
          register(bankA, "/", port = 1)
          register(bankB, s"obp-test-b-$run")
          accountsAt(bankA) match {
            case Failure(message, _, _) => message should startWith(AmqpBankBrokerUnavailable)
            case other => fail(s"expected a failure, got $other")
          }
          accountsAt(bankB) should equal(Full(List(bankB.value)))
          // a list that left out bank A's accounts would look complete, so the call fails
          accountsAt(bankB, bankA) shouldBe a[Failure]
          adapterB.stop()
        }
      }
    }

    Scenario("one bank being too busy does not affect another bank", BankQueues) {
      withVirtualHosts(s"obp-test-b-$run") {
        withRabbitMQRouting {
          val adapterB = new StubAdapter(s"obp-test-b-$run")
          register(bankB, s"obp-test-b-$run")
          val busyName = s"$methodName BANK_ID: ${bankA.value}"
          val openCalls = APIUtil.expectedOpenFuturesPerService + 1 - APIUtil.expectedOpenFuturesPerService % 2
          (1 to openCalls).foreach(_ => APIUtil.incrementFutureCounter(busyName))
          try {
            intercept[RuntimeException](accountsAt(bankA)).getMessage should startWith(ServiceIsTooBusy)
            accountsAt(bankB) should equal(Full(List(bankB.value)))
          } finally (1 to openCalls).foreach(_ => APIUtil.decrementFutureCounter(busyName))
          // an idle bank leaves nothing behind in the map
          APIUtil.serviceNameCountersMap.containsKey(busyName) should equal(false)
          adapterB.stop()
        }
      }
    }
  }
}

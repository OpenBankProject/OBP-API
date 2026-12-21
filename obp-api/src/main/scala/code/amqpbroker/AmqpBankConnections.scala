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

package code.amqpbroker

import code.api.util.APIUtil
import code.api.util.ErrorMessages.AmqpBankBrokerUnavailable
import code.util.Helper.MdcLoggable
import com.rabbitmq.client.{Connection, ConnectionFactory}

import java.util.concurrent.ConcurrentHashMap

/**
 * One open connection for each bank that has an [[AmqpBankBroker]] record, shared by everything that sends messages to that bank: the RabbitMQ Connector (to the bank's Adapter) and Open Corridor (to its Bank Node).
 *
 * Banks do not affect each other: each has its own lock, so waiting for one bank's broker never holds up a call to another bank. Channels are not kept, because they are not thread safe: open one for each message.
 */
object AmqpBankConnections extends MdcLoggable {

  /** How long to wait for a bank's broker to accept a connection or answer a request on a channel. */
  private val brokerTimeoutInMillis = 5000

  /** After a failed connection, calls to that bank fail at once for this long, instead of each waiting for the broker in turn. */
  private val retryAfterFailureInMillis = 5000L

  private case class Coordinates(host: String, port: Int, virtualHost: String, username: String, password: String, useSsl: Boolean)

  /** The state for one bank. Read and change it only while holding its lock. */
  private class BankConnection {
    var open: Option[(Coordinates, Connection)] = None
    var failed: Option[(Coordinates, Long)] = None
  }

  private val bankConnections = new ConcurrentHashMap[String, BankConnection]()

  /**
   * The open connection to this bank's broker. It is made when first needed, and again when the old one has closed or the bank's record has changed.
   * Throws a RuntimeException that starts with AmqpBankBrokerUnavailable when the broker cannot be reached.
   */
  def connectionFor(broker: AmqpBankBroker): Connection = {
    val coordinates = Coordinates(broker.host, broker.port, broker.virtualHost, broker.username, broker.password, broker.useSsl)
    val bankConnection = bankConnections.computeIfAbsent(broker.bankId, _ => new BankConnection)
    bankConnection.synchronized {
      bankConnection.open match {
        case Some((openedWith, connection)) if openedWith == coordinates && connection.isOpen => connection
        case previous =>
          previous.foreach { case (_, connection) => closeQuietly(connection) }
          bankConnection.open = None
          bankConnection.failed.foreach { case (failedWith, failedAt) =>
            if (failedWith == coordinates && System.currentTimeMillis() - failedAt < retryAfterFailureInMillis)
              throw new RuntimeException(s"$AmqpBankBrokerUnavailable BANK_ID: ${broker.bankId}")
          }
          try {
            val connection = connect(broker.bankId, coordinates)
            bankConnection.open = Some((coordinates, connection))
            bankConnection.failed = None
            connection
          } catch {
            case e: Exception =>
              bankConnection.failed = Some((coordinates, System.currentTimeMillis()))
              logger.warn(s"Could not connect to the broker of bank ${broker.bankId} at ${broker.host}:${broker.port}${broker.virtualHost}", e)
              throw new RuntimeException(s"$AmqpBankBrokerUnavailable BANK_ID: ${broker.bankId}", e)
          }
      }
    }
  }

  private def connect(bankId: String, coordinates: Coordinates): Connection = {
    val factory = new ConnectionFactory()
    factory.setHost(coordinates.host)
    factory.setPort(coordinates.port)
    factory.setVirtualHost(coordinates.virtualHost)
    factory.setUsername(coordinates.username)
    factory.setPassword(coordinates.password)
    factory.setConnectionTimeout(brokerTimeoutInMillis)
    factory.setHandshakeTimeout(brokerTimeoutInMillis)
    factory.setChannelRpcTimeout(brokerTimeoutInMillis)
    // connectionFor replaces a closed connection, so the client must not bring the old one back as well.
    factory.setAutomaticRecoveryEnabled(false)
    if (coordinates.useSsl) factory.useSslProtocol(createSslContext())
    logger.info(s"Connecting to the broker of bank $bankId at ${coordinates.host}:${coordinates.port}${coordinates.virtualHost}")
    factory.newConnection(s"obp-api-$bankId")
  }

  private def closeQuietly(connection: Connection): Unit =
    try { if (connection.isOpen) connection.close(brokerTimeoutInMillis) }
    catch { case e: Exception => logger.debug(s"Closing an old broker connection failed: $e") }

  /** TLS 1.3 context from the instance's keystore and truststore props. */
  private def createSslContext(): javax.net.ssl.SSLContext = {
    import java.io.FileInputStream
    import java.security.KeyStore
    import javax.net.ssl.{KeyManagerFactory, SSLContext, TrustManagerFactory}

    val keystorePath = APIUtil.getPropsValue("keystore.path").getOrElse("")
    val keystorePassword = APIUtil.getPropsValue("keystore.password").getOrElse(APIUtil.initPasswd)
    val truststorePath = APIUtil.getPropsValue("truststore.path").getOrElse("")
    val truststorePassword = APIUtil.getPropsValue("truststore.password").getOrElse(APIUtil.initPasswd)

    val keyManagers = if (keystorePath.nonEmpty) {
      val keyStore = KeyStore.getInstance(KeyStore.getDefaultType)
      val keystoreFile = new FileInputStream(keystorePath)
      try keyStore.load(keystoreFile, keystorePassword.toCharArray) finally keystoreFile.close()
      val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm)
      kmf.init(keyStore, keystorePassword.toCharArray)
      kmf.getKeyManagers
    } else null

    val trustManagers = if (truststorePath.nonEmpty) {
      val trustStore = KeyStore.getInstance(KeyStore.getDefaultType)
      val truststoreFile = new FileInputStream(truststorePath)
      try trustStore.load(truststoreFile, truststorePassword.toCharArray) finally truststoreFile.close()
      val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm)
      tmf.init(trustStore)
      tmf.getTrustManagers
    } else null

    val sslContext = SSLContext.getInstance("TLSv1.3")
    sslContext.init(keyManagers, trustManagers, null)
    sslContext
  }
}

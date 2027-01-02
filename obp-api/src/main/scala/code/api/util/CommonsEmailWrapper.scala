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

package code.api.util

import code.util.Helper.MdcLoggable
import jakarta.activation.{DataHandler, FileDataSource, URLDataSource}
import jakarta.mail._
import jakarta.mail.internet._
import net.liftweb.common.{Box, Empty, Full}

import java.io.File
import java.net.URL
import java.util.Properties

/**
 * Jakarta Mail Wrapper for OBP-API
 * This wrapper provides a simple interface to send emails using Jakarta Mail
 */
object CommonsEmailWrapper extends MdcLoggable {

  case class EmailConfig(
    smtpHost: String,
    smtpPort: Int,
    username: String,
    password: String,
    useTLS: Boolean = true,
    useSSL: Boolean = false,
    debug: Boolean = false,
    tlsProtocols: String = "TLSv1.2",
    timeoutMillis: Int = CommonsEmailWrapper.defaultTimeoutMillis
  )

  val defaultTimeoutMillis = 30000

  // mail.smtp.timeout_millis as a positive number of milliseconds; anything else falls back to the default,
  // because Jakarta Mail reads 0 (and Lift reads an unparseable value as 0) as "wait forever".
  def timeoutMillisFrom(value: Option[String]): Int =
    value.flatMap(v => scala.util.Try(v.trim.toInt).toOption).filter(_ > 0).getOrElse(defaultTimeoutMillis)

  case class EmailContent(
    from: String,
    to: List[String],
    cc: List[String] = List.empty,
    bcc: List[String] = List.empty,
    subject: String,
    textContent: Option[String] = None,
    htmlContent: Option[String] = None,
    attachments: List[EmailAttachment] = List.empty
  )

  case class EmailAttachment(
    filePath: Option[String] = None,
    url: Option[String] = None,
    name: Option[String] = None
  )

  def getDefaultEmailConfig(): EmailConfig = {
    EmailConfig(
      smtpHost = APIUtil.getPropsValue("mail.smtp.host", "localhost"),
      smtpPort = APIUtil.getPropsValue("mail.smtp.port", "1025").toInt,
      username = APIUtil.getPropsValue("mail.smtp.user", ""),
      password = APIUtil.getPropsValue("mail.smtp.password", ""),
      useTLS = APIUtil.getPropsValue("mail.smtp.starttls.enable", "false").toBoolean,
      useSSL = APIUtil.getPropsValue("mail.smtp.ssl.enable", "false").toBoolean,
      debug = APIUtil.getPropsValue("mail.debug", "false").toBoolean,
      tlsProtocols = APIUtil.getPropsValue("mail.smtp.ssl.protocols", "TLSv1.2"),
      timeoutMillis = timeoutMillisFrom(APIUtil.getPropsValue("mail.smtp.timeout_millis").toOption)
    )
  }

  def isTestMode: Boolean = APIUtil.getPropsValue("mail.test.mode", "false").toBoolean

  // What logEmailInTestMode logs (sendTextEmail, sendHtmlEmail, sendEmailWithAttachments), oldest first and
  // bounded, so tests can check what OBP has sent and when. Kept only when OBP runs its tests (Props.testMode): a
  // sandbox in mail test mode must not hold challenge codes and reset links in memory.
  private val testModeMailLimit = 200
  private val testModeMail = new java.util.concurrent.ConcurrentLinkedQueue[EmailContent]()
  def testModeSentMail: List[EmailContent] = {
    import scala.jdk.CollectionConverters._
    testModeMail.asScala.toList
  }
  def clearTestModeSentMail(): Unit = testModeMail.clear()

  private def logEmailInTestMode(content: EmailContent): Box[String] = {
    if (net.liftweb.util.Props.testMode) {
      // mail.test.mode.delay_millis makes a send take that long, as an SMTP round trip does, so a test can tell
      // whether a request waited for its mail.
      val delay = APIUtil.getPropsAsIntValue("mail.test.mode.delay_millis", 0)
      if (delay > 0) Thread.sleep(delay.toLong)
      testModeMail.add(content)
      while (testModeMail.size > testModeMailLimit) testModeMail.poll()
    }
    logger.info("=" * 80)
    logger.info("EMAIL TEST MODE - Email would be sent with the following content:")
    logger.info("=" * 80)
    logger.info(s"From: ${content.from}")
    logger.info(s"To: ${content.to.mkString(", ")}")
    if (content.cc.nonEmpty) logger.info(s"CC: ${content.cc.mkString(", ")}")
    if (content.bcc.nonEmpty) logger.info(s"BCC: ${content.bcc.mkString(", ")}")
    logger.info(s"Subject: ${content.subject}")
    logger.info("-" * 80)
    content.textContent.foreach { text =>
      logger.info("TEXT CONTENT:")
      logger.info(text)
      logger.info("-" * 80)
    }
    content.htmlContent.foreach { html =>
      logger.info("HTML CONTENT:")
      logger.info(html)
      logger.info("-" * 80)
    }
    if (content.attachments.nonEmpty) {
      logger.info(s"ATTACHMENTS: ${content.attachments.length}")
      content.attachments.foreach { att =>
        logger.info(s"  - ${att.name.getOrElse("unnamed")} (${att.filePath.orElse(att.url).getOrElse("unknown source")})")
      }
    }
    logger.info("=" * 80)
    Full("test-mode-message-id-" + System.currentTimeMillis())
  }

  def sendTextEmail(content: EmailContent): Box[String] = {
    if (isTestMode) {
      logEmailInTestMode(content)
    } else {
      sendTextEmail(getDefaultEmailConfig(), content)
    }
  }

  def sendHtmlEmail(content: EmailContent): Box[String] = {
    if (isTestMode) {
      logEmailInTestMode(content)
    } else {
      sendHtmlEmail(getDefaultEmailConfig(), content)
    }
  }

  def sendEmailWithAttachments(content: EmailContent): Box[String] = {
    if (isTestMode) {
      logEmailInTestMode(content)
    } else {
      sendEmailWithAttachments(getDefaultEmailConfig(), content)
    }
  }

  def sendTextEmail(config: EmailConfig, content: EmailContent): Box[String] = {
    try {
      logger.debug(s"Sending text email from ${content.from} to ${content.to.mkString(", ")}")
      val session = createSession(config)
      val message = new MimeMessage(session)
      setCommonHeaders(message, content)
      message.setText(content.textContent.getOrElse(""), "UTF-8")
      Transport.send(message)
      logger.info(s"sendTextEmail says: sent to=${content.to.mkString(",")} subject='${content.subject}' messageId=${message.getMessageID}")
      Full(message.getMessageID)
    } catch {
      case e: Exception =>
        logger.error(s"Failed to send text email: ${e.getMessage}", e)
        Empty
    }
  }

  // Variant that preserves the exception so callers can classify SMTP failures
  // (auth / connect / TLS / recipient rejection) instead of returning a generic
  // EmailSendingFailed. Used by the self-test endpoint and the password-reset
  // endpoint; existing fire-and-forget callers (signup) keep using sendTextEmail above.
  def sendTextEmailEither(content: EmailContent): Either[Throwable, String] = {
    if (isTestMode) Right("test-mode-message-id-" + System.currentTimeMillis())
    else sendTextEmailEither(getDefaultEmailConfig(), content)
  }

  def sendTextEmailEither(config: EmailConfig, content: EmailContent): Either[Throwable, String] = {
    try {
      val session = createSession(config)
      val message = new MimeMessage(session)
      setCommonHeaders(message, content)
      message.setText(content.textContent.getOrElse(""), "UTF-8")
      Transport.send(message)
      logger.info(s"sendTextEmailEither says: sent to=${content.to.mkString(",")} subject='${content.subject}' messageId=${message.getMessageID}")
      Right(message.getMessageID)
    } catch {
      case e: Throwable =>
        logger.error(s"sendTextEmailEither says: failed to send text email: ${e.getMessage}", e)
        Left(e)
    }
  }

  def sendHtmlEmailEither(content: EmailContent): Either[Throwable, String] = {
    if (isTestMode) Right("test-mode-message-id-" + System.currentTimeMillis())
    else sendHtmlEmailEither(getDefaultEmailConfig(), content)
  }

  def sendHtmlEmailEither(config: EmailConfig, content: EmailContent): Either[Throwable, String] = {
    try {
      val session = createSession(config)
      val message = new MimeMessage(session)
      setCommonHeaders(message, content)
      val multipart = new MimeMultipart("alternative")
      content.textContent.foreach { text =>
        val textPart = new MimeBodyPart()
        textPart.setText(text, "UTF-8")
        multipart.addBodyPart(textPart)
      }
      content.htmlContent.foreach { html =>
        val htmlPart = new MimeBodyPart()
        htmlPart.setContent(html, "text/html; charset=UTF-8")
        multipart.addBodyPart(htmlPart)
      }
      message.setContent(multipart)
      Transport.send(message)
      logger.info(s"sendHtmlEmailEither says: sent to=${content.to.mkString(",")} subject='${content.subject}' messageId=${message.getMessageID}")
      Right(message.getMessageID)
    } catch {
      case e: Throwable =>
        logger.error(s"sendHtmlEmailEither says: failed to send html email: ${e.getMessage}", e)
        Left(e)
    }
  }

  def sendHtmlEmail(config: EmailConfig, content: EmailContent): Box[String] = {
    try {
      logger.debug(s"Sending HTML email from ${content.from} to ${content.to.mkString(", ")}")
      val session = createSession(config)
      val message = new MimeMessage(session)
      setCommonHeaders(message, content)
      val multipart = {
        new MimeMultipart("alternative")
      }
      content.textContent.foreach { text =>
        val textPart = new MimeBodyPart()
        textPart.setText(text, "UTF-8")
        multipart.addBodyPart(textPart)
      }
      content.htmlContent.foreach { html =>
        val htmlPart = new MimeBodyPart()
        htmlPart.setContent(html, "text/html; charset=UTF-8")
        multipart.addBodyPart(htmlPart)
      }
      message.setContent(multipart)
      Transport.send(message)
      logger.info(s"sendHtmlEmail says: sent to=${content.to.mkString(",")} subject='${content.subject}' messageId=${message.getMessageID}")
      Full(message.getMessageID)
    } catch {
      case e: Exception =>
        logger.error(s"Failed to send HTML email: ${e.getMessage}", e)
        Empty
    }
  }

  def sendEmailWithAttachments(config: EmailConfig, content: EmailContent): Box[String] = {
    try {
      logger.debug(s"Sending email with attachments from ${content.from} to ${content.to.mkString(", ")}")
      val session = createSession(config)
      val message = new MimeMessage(session)
      setCommonHeaders(message, content)
      val multipart = new MimeMultipart()
      // Add text or HTML part
      (content.htmlContent, content.textContent) match {
        case (Some(html), _) =>
          val htmlPart = new MimeBodyPart()
          htmlPart.setContent(html, "text/html; charset=UTF-8")
          multipart.addBodyPart(htmlPart)
        case (None, Some(text)) =>
          val textPart = new MimeBodyPart()
          textPart.setText(text, "UTF-8")
          multipart.addBodyPart(textPart)
        case _ =>
          val textPart = new MimeBodyPart()
          textPart.setText("", "UTF-8")
          multipart.addBodyPart(textPart)
      }
      // Add attachments
      content.attachments.foreach { att =>
        val attachPart = new MimeBodyPart()
        if (att.filePath.isDefined) {
          val fds = new FileDataSource(new File(att.filePath.get))
          attachPart.setDataHandler(new DataHandler(fds))
          attachPart.setFileName(att.name.getOrElse(new File(att.filePath.get).getName))
        } else if (att.url.isDefined) {
          val uds = new URLDataSource(java.net.URI.create(att.url.get).toURL)
          attachPart.setDataHandler(new DataHandler(uds))
          attachPart.setFileName(att.name.getOrElse(att.url.get.split('/').last))
        }
        multipart.addBodyPart(attachPart)
      }
      message.setContent(multipart)
      Transport.send(message)
      logger.info(s"sendEmailWithAttachments says: sent to=${content.to.mkString(",")} subject='${content.subject}' messageId=${message.getMessageID} attachments=${content.attachments.length}")
      Full(message.getMessageID)
    } catch {
      case e: Exception =>
        logger.error(s"Failed to send email with attachments: ${e.getMessage}", e)
        Empty
    }
  }

  def sessionProperties(config: EmailConfig): Properties = {
    val props = new Properties()
    props.put("mail.smtp.host", config.smtpHost)
    props.put("mail.smtp.port", config.smtpPort.toString)
    props.put("mail.smtp.auth", "true")
    props.put("mail.smtp.starttls.enable", config.useTLS.toString)
    props.put("mail.smtp.ssl.enable", config.useSSL.toString)
    props.put("mail.debug", config.debug.toString)
    props.put("mail.smtp.ssl.protocols", config.tlsProtocols)
    // Jakarta Mail waits without limit by default; mail is sent inside requests, which must not hang on SMTP.
    props.put("mail.smtp.connectiontimeout", config.timeoutMillis.toString)
    props.put("mail.smtp.timeout", config.timeoutMillis.toString)
    props.put("mail.smtp.writetimeout", config.timeoutMillis.toString)
    props
  }

  private def createSession(config: EmailConfig): Session = {
    val props = sessionProperties(config)
    val authenticator = new Authenticator() {
      override def getPasswordAuthentication: PasswordAuthentication =
        new PasswordAuthentication(config.username, config.password)
    }
    Session.getInstance(props, authenticator)
  }

  private def setCommonHeaders(message: MimeMessage, content: EmailContent): Unit = {
    message.setFrom(new InternetAddress(content.from))
    content.to.foreach(addr => message.addRecipient(Message.RecipientType.TO, new InternetAddress(addr)))
    content.cc.foreach(addr => message.addRecipient(Message.RecipientType.CC, new InternetAddress(addr)))
    content.bcc.foreach(addr => message.addRecipient(Message.RecipientType.BCC, new InternetAddress(addr)))
    message.setSubject(content.subject, "UTF-8")
  }

  def createFileAttachment(filePath: String, name: Option[String] = None): EmailAttachment =
    EmailAttachment(filePath = Some(filePath), url = None, name = name)

  def createUrlAttachment(url: String, name: String): EmailAttachment =
    EmailAttachment(filePath = None, url = Some(url), name = Some(name))

} 
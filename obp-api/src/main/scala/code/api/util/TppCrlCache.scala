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
import org.bouncycastle.asn1.ASN1IA5String
import org.bouncycastle.asn1.x509.{CRLDistPoint, DistributionPointName, Extension, GeneralName, GeneralNames}
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils

import java.io.{ByteArrayInputStream, IOException}
import java.net.{HttpURLConnection, URI}
import java.security.cert.{CertificateFactory, X509CRL, X509Certificate}
import java.util.concurrent.ConcurrentHashMap
import scala.util.{Failure, Success, Try}

/**
 * The revocation lists (CRLs) of the CAs that issue TPP signature certificates, kept in memory.
 *
 * A CRL is downloaded from the address written in the certificate (its CRL Distribution Points)
 * and kept until its "next update" date, which is how long the CA says it stays valid. OBP-API asks
 * the CA again every `tpp_signature_crl.refresh_interval_in_seconds`. If the CA cannot be reached,
 * the kept CRL is still used until its next update date, so a short outage at a CA does not block
 * its TPPs. Only when no valid CRL is held is the certificate refused.
 *
 * Only http and https addresses are used. The caller must check that a trusted CA issued the
 * certificate before asking for its CRL, so OBP-API never fetches an address a stranger chose.
 */
object TppCrlCache extends MdcLoggable {

  /** A CRL larger than this is refused, so a CRL address cannot fill the memory. */
  private val MaxCrlBytes = 20 * 1024 * 1024
  /** How long a CRL without a next update date is kept when its CA cannot be reached. */
  private val ValidityWithoutNextUpdateMillis = 24L * 60 * 60 * 1000
  /** After a failed download, how long to wait before trying the same address again. */
  private val RetryAfterFailureMillis = 30L * 1000

  /** How often to ask the CA for a newer CRL while the kept one is still valid. */
  def refreshIntervalMillis: Long =
    APIUtil.getPropsAsLongValue("tpp_signature_crl.refresh_interval_in_seconds", 300L) * 1000
  /** How long to wait for a CA to connect and to answer. */
  def timeoutMillis: Int =
    APIUtil.getPropsAsIntValue("tpp_signature_crl.timeout_in_milliseconds", 5000)

  /** A kept CRL, when it was downloaded, when it was last asked for, and until when it is valid. */
  private case class Kept(crl: Option[X509CRL], downloadedAt: Long, triedAt: Long, validUntil: Long, failed: Boolean)

  private val kept = new ConcurrentHashMap[String, Kept]()
  private val locks = new ConcurrentHashMap[String, Object]()

  /** Forget every kept CRL (for tests). */
  private[util] def clear(): Unit = kept.clear()

  /** The http and https addresses in the certificate's CRL Distribution Points. */
  def crlAddresses(certificate: X509Certificate): List[String] =
    Option(certificate.getExtensionValue(Extension.cRLDistributionPoints.getId)).toList.flatMap { extensionValue =>
      val distributionPoints = CRLDistPoint.getInstance(JcaX509ExtensionUtils.parseExtensionValue(extensionValue))
      distributionPoints.getDistributionPoints.toList
        .flatMap(distributionPoint => Option(distributionPoint.getDistributionPoint))
        .filter(_.getType == DistributionPointName.FULL_NAME)
        .flatMap(pointName => GeneralNames.getInstance(pointName.getName).getNames.toList)
        .filter(_.getTagNo == GeneralName.uniformResourceIdentifier)
        .map(generalName => ASN1IA5String.getInstance(generalName.getName).getString.trim)
        .filter(address => address.toLowerCase.startsWith("http://") || address.toLowerCase.startsWith("https://"))
    }

  /** The valid CRLs for the certificate: one for each of its addresses that has one. */
  def crlsFor(certificate: X509Certificate): List[X509CRL] =
    crlAddresses(certificate).flatMap(crlAt)

  /** The CRL at this address: the kept one while it is recent, otherwise a new download. */
  private def crlAt(address: String): Option[X509CRL] = {
    def recent(entry: Kept, now: Long): Boolean =
      if (entry.failed) now - entry.triedAt < RetryAfterFailureMillis
      else now - entry.triedAt < refreshIntervalMillis
    def stillValid(entry: Kept, now: Long): Option[X509CRL] = entry.crl.filter(_ => now < entry.validUntil)

    val now = System.currentTimeMillis()
    Option(kept.get(address)) match {
      case Some(entry) if recent(entry, now) => stillValid(entry, now)
      case _ =>
        // One download per address at a time; the others wait and then use its result
        locks.computeIfAbsent(address, _ => new Object).synchronized {
          val now = System.currentTimeMillis()
          val previous = Option(kept.get(address))
          previous match {
            case Some(entry) if recent(entry, now) => stillValid(entry, now)
            case _ =>
              download(address) match {
                case Success(crl) =>
                  val validUntil = Option(crl.getNextUpdate).map(_.getTime).getOrElse(now + ValidityWithoutNextUpdateMillis)
                  kept.put(address, Kept(Some(crl), now, now, validUntil, failed = false))
                  if (validUntil <= now) logger.warn(s"The CRL at $address is out of date: its next update was ${crl.getNextUpdate}")
                  Some(crl).filter(_ => now < validUntil)
                case Failure(error) =>
                  val keptCrl = previous.flatMap(entry => stillValid(entry, now))
                  kept.put(address, previous.map(_.copy(triedAt = now, failed = true))
                    .getOrElse(Kept(None, 0L, now, 0L, failed = true)))
                  keptCrl match {
                    case Some(crl) =>
                      logger.warn(s"Could not download the CRL at $address (${error.getMessage}). " +
                        s"Using the one downloaded earlier, valid until ${new java.util.Date(previous.get.validUntil)}.")
                    case None =>
                      logger.error(s"Could not download the CRL at $address (${error.getMessage}), and no valid one is kept: " +
                        "certificates that name this address are refused.")
                  }
                  keptCrl
              }
          }
        }
    }
  }

  /** Downloads and parses a CRL (DER or PEM). */
  private def download(address: String): Try[X509CRL] = Try {
    val connection = new URI(address).toURL.openConnection().asInstanceOf[HttpURLConnection]
    connection.setConnectTimeout(timeoutMillis)
    connection.setReadTimeout(timeoutMillis)
    connection.setInstanceFollowRedirects(false)
    try {
      val status = connection.getResponseCode
      if (status != HttpURLConnection.HTTP_OK) throw new IOException(s"HTTP $status")
      val in = connection.getInputStream
      val bytes = try in.readNBytes(MaxCrlBytes + 1) finally in.close()
      if (bytes.length > MaxCrlBytes) throw new IOException(s"the CRL is larger than $MaxCrlBytes bytes")
      CertificateFactory.getInstance("X.509").generateCRL(new ByteArrayInputStream(bytes)).asInstanceOf[X509CRL]
    } finally connection.disconnect()
  }
}

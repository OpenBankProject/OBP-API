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

package code.regulatedentities

import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.Date

import code.api.util.{APIUtil, BerlinGroupSigning, DoobieUtil}
import com.nimbusds.jose.jwk.{ECKey, JWK, JWKSet, RSAKey}
import com.nimbusds.jose.util.Base64URL
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import net.liftweb.common.{Box, Empty, Full}
import net.liftweb.common.Box.tryo

import scala.jdk.CollectionConverters._
import scala.util.Try

/**
 * The certificates of a Regulated Entity.
 *
 * An entity may hold several certificates, each with its own valid-from and valid-to dates, so a
 * new certificate can be added before the old one expires. The certificate check accepts a
 * certificate only while the time is between those two dates.
 *
 * A certificate is found by its fingerprint: the SHA-256 hash of its DER encoding, in lower-case hex.
 */
trait RegulatedEntityCertificateTrait {
  def regulatedEntityCertificateId: String
  def regulatedEntityId: String
  def certificatePem: String
  def fingerprint: String
  def serialNumber: String
  def issuer: String
  def subject: String
  def validFrom: Date
  def validTo: Date

  def isCurrentAt(at: Date): Boolean = !at.before(validFrom) && !at.after(validTo)
}

object RegulatedEntityCertificates {

  def fingerprintOf(certificate: X509Certificate): String =
    MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded).map("%02x".format(_)).mkString

  def getCertificates(regulatedEntityId: String): List[RegulatedEntityCertificateTrait] =
    RegulatedEntityCertificate.findAllByEntityId(regulatedEntityId)

  def getCertificate(regulatedEntityId: String, certificateId: String): Box[RegulatedEntityCertificateTrait] =
    RegulatedEntityCertificate.find(regulatedEntityId, certificateId)

  def getByFingerprint(certificate: X509Certificate): List[RegulatedEntityCertificateTrait] =
    RegulatedEntityCertificate.findAllByFingerprint(fingerprintOf(certificate))

  def createCertificate(regulatedEntityId: String, certificatePem: String, certificate: X509Certificate,
                        validFrom: Date, validTo: Date): Box[RegulatedEntityCertificateTrait] = tryo {
    RegulatedEntityCertificate.insert(RegulatedEntityCertificate(
      regulatedEntityCertificateId = APIUtil.generateUUID(),
      regulatedEntityId = regulatedEntityId,
      certificatePem = certificatePem,
      fingerprint = fingerprintOf(certificate),
      serialNumber = certificate.getSerialNumber.toString,
      issuer = certificate.getIssuerX500Principal.getName,
      subject = certificate.getSubjectX500Principal.getName,
      validFrom = validFrom,
      validTo = validTo
    ))
  }

  def deleteCertificate(regulatedEntityId: String, certificateId: String): Box[Boolean] = tryo {
    RegulatedEntityCertificate.delete(regulatedEntityId, certificateId)
    true
  }

  def deleteCertificates(regulatedEntityId: String): Box[Boolean] = tryo {
    RegulatedEntityCertificate.deleteByEntityId(regulatedEntityId)
    true
  }

  /** The IDs of the entities that hold this certificate and for which it is current now. */
  def entityIdsWithCurrentCertificate(certificate: X509Certificate, at: Date = new Date()): List[String] =
    getByFingerprint(certificate).filter(_.isCurrentAt(at)).map(_.regulatedEntityId).distinct

  /** True when some entity holds this certificate, but none for which it is current now. */
  def isHeldButNotCurrent(certificate: X509Certificate, at: Date = new Date()): Boolean = {
    val held = getByFingerprint(certificate)
    held.nonEmpty && !held.exists(_.isCurrentAt(at))
  }

  /** The certificate's public key as a JSON Web Key. Its `kid` is the certificate's SHA-256 thumbprint. */
  def jwkOf(certificate: X509Certificate): JWK = {
    val thumbprint = Base64URL.encode(MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded))
    JWK.parse(certificate) match {
      case rsa: RSAKey => new RSAKey.Builder(rsa).keyID(thumbprint.toString).x509CertSHA256Thumbprint(thumbprint).build()
      case ec: ECKey => new ECKey.Builder(ec).keyID(thumbprint.toString).x509CertSHA256Thumbprint(thumbprint).build()
      case other => other
    }
  }

  /** The public keys of the entity's current certificates, as a JSON Web Key Set. */
  def currentJwks(regulatedEntityId: String, at: Date = new Date()): JWKSet = {
    // A certificate whose key cannot be written as a JWK is left out, so the others are still published
    val keys: List[JWK] = getCertificates(regulatedEntityId).filter(_.isCurrentAt(at)).flatMap { held =>
      Try(jwkOf(BerlinGroupSigning.parseCertificate(held.certificatePem))).toOption
    }
    new JWKSet(keys.asJava)
  }
}

case class RegulatedEntityCertificate(
  regulatedEntityCertificateId: String,
  regulatedEntityId: String,
  certificatePem: String,
  fingerprint: String,
  serialNumber: String,
  issuer: String,
  subject: String,
  validFrom: Date,
  validTo: Date
) extends RegulatedEntityCertificateTrait

object RegulatedEntityCertificate {

  private val selectColumns =
    fr"""SELECT regulatedentitycertificateid, regulatedentityid, certificatepem, fingerprint,
                serialnumber, issuer, subject, validfrom, validto
         FROM regulatedentitycertificate"""

  private type Row = (Option[String], Option[String], Option[String], Option[String],
    Option[String], Option[String], Option[String], Option[java.sql.Timestamp],
    Option[java.sql.Timestamp])

  private def readDate(value: Option[java.sql.Timestamp]): Date = value.map(t => new Date(t.getTime)).orNull

  private def fromRow(row: Row): RegulatedEntityCertificate = row match {
    case (certificateId, entityId, certificatePem, fingerprint, serialNumber, issuer, subject,
          validFrom, validTo) =>
      RegulatedEntityCertificate(certificateId.orNull, entityId.orNull, certificatePem.orNull,
        fingerprint.orNull, serialNumber.orNull, issuer.orNull, subject.orNull, readDate(validFrom),
        readDate(validTo))
  }

  private def query(condition: Fragment): List[RegulatedEntityCertificate] =
    DoobieUtil.runQuery((selectColumns ++ condition).query[Row].to[List]).map(fromRow)

  private def timestamp(value: Date): Option[java.sql.Timestamp] =
    Option(value).map(d => new java.sql.Timestamp(d.getTime))

  private def thisCertificate(regulatedEntityId: String, certificateId: String): Fragment =
    fr"WHERE regulatedentityid = ${Option(regulatedEntityId)}" ++
      fr"AND regulatedentitycertificateid = ${Option(certificateId)}"

  def findAllByEntityId(regulatedEntityId: String): List[RegulatedEntityCertificate] =
    query(fr"WHERE regulatedentityid = ${Option(regulatedEntityId)} ORDER BY validfrom ASC, id ASC")

  def find(regulatedEntityId: String, certificateId: String): Box[RegulatedEntityCertificate] =
    query(thisCertificate(regulatedEntityId, certificateId)).headOption match {
      case Some(row) => Full(row)
      case None => Empty
    }

  def findAllByFingerprint(fingerprint: String): List[RegulatedEntityCertificate] =
    query(fr"WHERE fingerprint = ${Option(fingerprint)} ORDER BY id ASC")

  def insert(row: RegulatedEntityCertificate): RegulatedEntityCertificate = {
    val now = new java.sql.Timestamp(System.currentTimeMillis())
    DoobieUtil.runUpdate(
      sql"""INSERT INTO regulatedentitycertificate
            (regulatedentitycertificateid, regulatedentityid, certificatepem, fingerprint,
             serialnumber, issuer, subject, validfrom, validto, createdat, updatedat)
            VALUES (${Option(row.regulatedEntityCertificateId)}, ${Option(row.regulatedEntityId)},
             ${Option(row.certificatePem)}, ${Option(row.fingerprint)}, ${Option(row.serialNumber)},
             ${Option(row.issuer)}, ${Option(row.subject)}, ${timestamp(row.validFrom)},
             ${timestamp(row.validTo)}, $now, $now)"""
        .update.run)
    row
  }

  def delete(regulatedEntityId: String, certificateId: String): Int =
    DoobieUtil.runUpdate(
      (fr"DELETE FROM regulatedentitycertificate" ++ thisCertificate(regulatedEntityId, certificateId))
        .update.run)

  def deleteByEntityId(regulatedEntityId: String): Int =
    DoobieUtil.runUpdate(
      sql"DELETE FROM regulatedentitycertificate WHERE regulatedentityid = ${Option(regulatedEntityId)}"
        .update.run)
}

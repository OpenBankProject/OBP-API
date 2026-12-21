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

import code.util.MappedUUID
import net.liftweb.common.Box
import net.liftweb.common.Box.tryo
import net.liftweb.mapper._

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
    RegulatedEntityCertificate.findAll(
      By(RegulatedEntityCertificate.RegulatedEntityId_, regulatedEntityId),
      OrderBy(RegulatedEntityCertificate.ValidFrom, Ascending)
    )

  def getCertificate(regulatedEntityId: String, certificateId: String): Box[RegulatedEntityCertificateTrait] =
    RegulatedEntityCertificate.find(
      By(RegulatedEntityCertificate.RegulatedEntityId_, regulatedEntityId),
      By(RegulatedEntityCertificate.RegulatedEntityCertificateId_, certificateId)
    )

  def getByFingerprint(certificate: X509Certificate): List[RegulatedEntityCertificateTrait] =
    RegulatedEntityCertificate.findAll(By(RegulatedEntityCertificate.Fingerprint, fingerprintOf(certificate)))

  def createCertificate(regulatedEntityId: String, certificatePem: String, certificate: X509Certificate,
                        validFrom: Date, validTo: Date): Box[RegulatedEntityCertificateTrait] = tryo {
    RegulatedEntityCertificate.create
      .RegulatedEntityId_(regulatedEntityId)
      .CertificatePem(certificatePem)
      .Fingerprint(fingerprintOf(certificate))
      .SerialNumber(certificate.getSerialNumber.toString)
      .Issuer(certificate.getIssuerX500Principal.getName)
      .Subject(certificate.getSubjectX500Principal.getName)
      .ValidFrom(validFrom)
      .ValidTo(validTo)
      .saveMe()
  }

  def deleteCertificate(regulatedEntityId: String, certificateId: String): Box[Boolean] = tryo {
    RegulatedEntityCertificate.bulkDelete_!!(
      By(RegulatedEntityCertificate.RegulatedEntityId_, regulatedEntityId),
      By(RegulatedEntityCertificate.RegulatedEntityCertificateId_, certificateId)
    )
  }

  def deleteCertificates(regulatedEntityId: String): Box[Boolean] = tryo {
    RegulatedEntityCertificate.bulkDelete_!!(By(RegulatedEntityCertificate.RegulatedEntityId_, regulatedEntityId))
  }

  /** The IDs of the entities that hold this certificate and for which it is current now. */
  def entityIdsWithCurrentCertificate(certificate: X509Certificate, at: Date = new Date()): List[String] =
    getByFingerprint(certificate).filter(_.isCurrentAt(at)).map(_.regulatedEntityId).distinct

  /** True when some entity holds this certificate, but none for which it is current now. */
  def isHeldButNotCurrent(certificate: X509Certificate, at: Date = new Date()): Boolean = {
    val held = getByFingerprint(certificate)
    held.nonEmpty && !held.exists(_.isCurrentAt(at))
  }
}

class RegulatedEntityCertificate extends RegulatedEntityCertificateTrait
  with LongKeyedMapper[RegulatedEntityCertificate] with IdPK with CreatedUpdated {
  override def getSingleton: RegulatedEntityCertificate.type = RegulatedEntityCertificate
  object RegulatedEntityCertificateId_ extends MappedUUID(this) {
    override def dbColumnName = "RegulatedEntityCertificateId"
  }
  object RegulatedEntityId_ extends MappedString(this, 100) {
    override def dbColumnName = "RegulatedEntityId"
  }
  object CertificatePem extends MappedText(this)
  object Fingerprint extends MappedString(this, 64)
  object SerialNumber extends MappedString(this, 128)
  object Issuer extends MappedString(this, 512)
  object Subject extends MappedString(this, 512)
  object ValidFrom extends MappedDateTime(this)
  object ValidTo extends MappedDateTime(this)

  override def regulatedEntityCertificateId: String = RegulatedEntityCertificateId_.get
  override def regulatedEntityId: String = RegulatedEntityId_.get
  override def certificatePem: String = CertificatePem.get
  override def fingerprint: String = Fingerprint.get
  override def serialNumber: String = SerialNumber.get
  override def issuer: String = Issuer.get
  override def subject: String = Subject.get
  override def validFrom: Date = ValidFrom.get
  override def validTo: Date = ValidTo.get
}

object RegulatedEntityCertificate extends RegulatedEntityCertificate with LongKeyedMetaMapper[RegulatedEntityCertificate] {
  override def dbTableName = "RegulatedEntityCertificate"
  override def dbIndexes: List[BaseIndex[RegulatedEntityCertificate]] =
    Index(RegulatedEntityId_) :: Index(Fingerprint) :: UniqueIndex(RegulatedEntityCertificateId_) :: super.dbIndexes
}

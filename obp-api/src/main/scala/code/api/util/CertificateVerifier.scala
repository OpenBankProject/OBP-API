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

import java.io.{ByteArrayInputStream, FileInputStream}
import java.security.KeyStore
import java.security.cert._
import java.util.{Base64, Collections}
import javax.net.ssl.TrustManagerFactory
import scala.io.Source
import scala.jdk.CollectionConverters._
import scala.util.{Failure, Success, Try}

object CertificateVerifier extends MdcLoggable {

  /** Whether a TPP signature certificate is checked against its CA's revocation list. */
  def revocationCheckEnabled: Boolean =
    APIUtil.getPropsAsBoolValue("use_tpp_signature_revocation_list", defaultValue = true)

  /**
   * Loads a trust store (`.p12` file) from a configured path.
   *
   * This function:
   * - Reads the trust store password from the application properties (`truststore.path.tpp_signature`).
   * - Uses Java's `KeyStore` class to load the certificates.
   *
   * @return An `Option[KeyStore]` containing the loaded trust store, or `None` if loading fails.
   */
  private def loadTrustStore(): Option[KeyStore] = {
    val trustStorePath = APIUtil.getPropsValue("truststore.path.tpp_signature")
      .or(APIUtil.getPropsValue("truststore.path")).getOrElse("")
    val trustStorePassword = APIUtil.getPropsValue("truststore.password.tpp_signature", "").toCharArray

    Try {
      val trustStore = KeyStore.getInstance("PKCS12")
      val trustStoreInputStream = new FileInputStream(trustStorePath)
      try {
        trustStore.load(trustStoreInputStream, trustStorePassword)
      } finally {
        trustStoreInputStream.close()
      }
      trustStore
    } match {
      case Success(store) =>
        logger.info(s"Loaded trust store from: $trustStorePath")
        Some(store)
      case Failure(e) =>
        logger.info(s"Failed to load trust store: ${e.getMessage}")
        None
    }
  }

  /**
   * Verifies an X.509 certificate against the loaded trust store.
   *
   * This function:
   * - Parses the PEM certificate into an `X509Certificate` using `parsePemToX509Certificate`.
   * - Loads the trust store using `loadTrustStore()`.
   * - Extracts trusted root CAs from the trust store.
   * - Validates the certificate chain using Java's `CertPathValidator`.
   * - When `use_tpp_signature_revocation_list` is true (the default), and only once the chain is
   *   known to come from a trusted CA, checks the certificate against its CA's revocation list
   *   (CRL), downloaded from the address in the certificate and kept by `TppCrlCache`.
   *
   * @param pemCertificate The X.509 certificate in PEM format.
   * @return `true` if the certificate is valid and trusted, otherwise `false`.
   */
  def validateCertificate(certificate: X509Certificate): Boolean = {
    Try {
      // Load trust store
      val trustStore = loadTrustStore()
        .getOrElse(throw new Exception("Trust store could not be loaded."))

      val trustManagerFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm)
      trustManagerFactory.init(trustStore)

      // Get trusted CAs from the trust store
      val trustAnchors = trustStore.aliases().asScala
        .filter(trustStore.isCertificateEntry(_))
        .map(alias => trustStore.getCertificate(alias).asInstanceOf[X509Certificate])
        .map(cert => new TrustAnchor(cert, null))
        .toSet
        .asJava  // Convert Scala Set to Java Set

      if (trustAnchors.isEmpty) throw new Exception("No trusted certificates found in trust store.")

      // Set up PKIX parameters for validation
      val pkixParams = new PKIXParameters(trustAnchors)
      val certPath = CertificateFactory.getInstance("X.509").generateCertPath(Collections.singletonList(certificate))
      val validator = CertPathValidator.getInstance("PKIX")

      // Validate the certificate chain first, without revocation: the CRL address is only
      // trusted, and only fetched, once a trusted CA is known to have written it
      pkixParams.setRevocationEnabled(false)
      validator.validate(certPath, pkixParams)

      if (revocationCheckEnabled) {
        // Then check it against its CA's revocation list. With no valid CRL Java refuses it
        // ("Could not determine revocation status").
        val crls = TppCrlCache.crlsFor(certificate)
        pkixParams.addCertStore(CertStore.getInstance("Collection", new CollectionCertStoreParameters(crls.asJava)))
        pkixParams.setRevocationEnabled(true)
        validator.validate(certPath, pkixParams)
      }

      logger.info("Certificate is valid and trusted.")
      true
    } match {
      case Success(_) => true
      case Failure(e: CertPathValidatorException) =>
        logger.info(s"Certificate validation failed: ${e.getMessage}")
        false
      case Failure(e) =>
        logger.info(s"Error: ${e.getMessage}")
        false
    }
  }

  /**
   * Converts a PEM certificate (Base64-encoded) into an `X509Certificate` object.
   *
   * This function:
   * - Removes the PEM header and footer (`-----BEGIN CERTIFICATE-----` and `-----END CERTIFICATE-----`).
   * - Decodes the Base64-encoded certificate data.
   * - Generates and returns an `X509Certificate` object.
   *
   * @param pem The X.509 certificate in PEM format.
   * @return The parsed `X509Certificate` object.
   */
  private def parsePemToX509Certificate(pem: String): X509Certificate = {
    val cleanedPem = pem.replaceAll("-----BEGIN CERTIFICATE-----", "")
      .replaceAll("-----END CERTIFICATE-----", "")
      .replaceAll("\\s", "")

    val decoded = Base64.getDecoder.decode(cleanedPem)
    val certFactory = CertificateFactory.getInstance("X.509")
    certFactory.generateCertificate(new ByteArrayInputStream(decoded)).asInstanceOf[X509Certificate]
  }

  def loadPemCertificateFromFile(filePath: String): Option[String] = {
    Try {
      val source = Source.fromFile(filePath)
      try source.getLines().mkString("\n") // Read entire file into a single string
      finally source.close()
    } match {
      case Success(pem) => Some(pem)
      case Failure(exception) =>
        logger.error(s"Failed to load PEM certificate from file: ${exception.getMessage}")
        None
    }
  }

  def main(args: Array[String]): Unit = {
    // change the following path if using this function to test on your localhost
    val certificatePath = "/path/to/certificate.pem"
    val pemCertificate = loadPemCertificateFromFile(certificatePath)
    val certificate = BerlinGroupSigning.parseCertificate(pemCertificate.getOrElse(""))

    val isValid = validateCertificate(certificate)
    logger.info(s"Certificate verification result: $isValid")

    loadTrustStore().foreach { trustStore =>
      logger.info(s"Trust Store contains ${trustStore.size()} certificates.")
    }
  }
}

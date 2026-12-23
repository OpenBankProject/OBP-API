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

import code.setup.PropsReset
import com.sun.net.httpserver.HttpServer
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509._
import org.bouncycastle.cert.jcajce.{JcaX509CRLConverter, JcaX509CertificateConverter, JcaX509v2CRLBuilder, JcaX509v3CertificateBuilder}
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.scalatest.BeforeAndAfterAll
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

import java.math.BigInteger
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.cert.X509Certificate
import java.security.{KeyPair, KeyPairGenerator, KeyStore}
import java.util.Date
import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}

/**
 * CertificateVerifier checks a TPP signature certificate against its CA's revocation list (CRL),
 * downloaded from the address in the certificate and kept by TppCrlCache. A test CA publishes a CRL
 * over local HTTP with one revoked certificate on it; the test counts the downloads and can make
 * the CA fail.
 */
class CertificateVerifierRevocationTest extends AnyFeatureSpec with Matchers with PropsReset with BeforeAndAfterAll {

  private val trustStorePassword = "test-revocation"
  private val oneDay = 24L * 60 * 60 * 1000

  private def newKeyPair(): KeyPair = {
    val generator = KeyPairGenerator.getInstance("RSA")
    generator.initialize(2048)
    generator.generateKeyPair()
  }

  private val caKeys = newKeyPair()
  private val caName = new X500Name("CN=Revocation Test CA")
  private val caCertificate: X509Certificate = {
    val now = System.currentTimeMillis()
    val builder = new JcaX509v3CertificateBuilder(caName, BigInteger.ONE, new Date(now - oneDay), new Date(now + 30 * oneDay), caName, caKeys.getPublic)
    builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(true))
    builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign))
    new JcaX509CertificateConverter().getCertificate(builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(caKeys.getPrivate)))
  }

  // The CA's CRL, served at http://127.0.0.1:<port>/ca.crl
  private val crlServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
  private val crlUrl = s"http://127.0.0.1:${crlServer.getAddress.getPort}/ca.crl"
  // An address nothing listens on: a CA whose CRL cannot be downloaded
  private val unreachableCrlUrl = {
    val probe = new java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
    try s"http://127.0.0.1:${probe.getLocalPort}/ca.crl" finally probe.close()
  }

  /** How many times the CA was asked for its CRL. */
  private val crlRequests = new AtomicInteger(0)
  /** When false, the CA answers 503, as if it were down. */
  private val caUp = new AtomicBoolean(true)

  private def tppCertificate(serialNumber: Long, crlAddress: String, issuerKeys: KeyPair = caKeys): X509Certificate = {
    val now = System.currentTimeMillis()
    val builder = new JcaX509v3CertificateBuilder(caName, BigInteger.valueOf(serialNumber), new Date(now - oneDay), new Date(now + 30 * oneDay),
      new X500Name(s"CN=Revocation Test TPP $serialNumber"), newKeyPair().getPublic)
    builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature))
    val distributionPoint = new DistributionPoint(
      new DistributionPointName(new GeneralNames(new GeneralName(GeneralName.uniformResourceIdentifier, crlAddress))), null, null)
    builder.addExtension(Extension.cRLDistributionPoints, false, new CRLDistPoint(Array(distributionPoint)))
    new JcaX509CertificateConverter().getCertificate(builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(issuerKeys.getPrivate)))
  }

  private val goodCertificate = tppCertificate(1001, crlUrl)
  private val revokedCertificate = tppCertificate(1002, crlUrl)
  private val unreachableCrlCertificate = tppCertificate(1003, unreachableCrlUrl)
  // Claims the test CA's name, but is signed with another key: not issued by a trusted CA
  private val strangerCertificate = tppCertificate(1004, crlUrl, issuerKeys = newKeyPair())

  private val crlBytes: Array[Byte] = {
    val now = new Date()
    val builder = new JcaX509v2CRLBuilder(caCertificate, now)
    builder.setNextUpdate(new Date(now.getTime + oneDay))
    builder.addCRLEntry(revokedCertificate.getSerialNumber, now, CRLReason.keyCompromise)
    new JcaX509CRLConverter().getCRL(builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(caKeys.getPrivate))).getEncoded
  }

  private val trustStorePath = {
    val store = KeyStore.getInstance("PKCS12")
    store.load(null, null)
    store.setCertificateEntry("revocation-test-ca", caCertificate)
    val path = Files.createTempFile("revocation-test-truststore", ".p12")
    val out = Files.newOutputStream(path)
    try store.store(out, trustStorePassword.toCharArray) finally out.close()
    path.toFile.deleteOnExit()
    path
  }

  override def beforeAll(): Unit = {
    super.beforeAll()
    crlServer.createContext("/ca.crl", exchange => {
      crlRequests.incrementAndGet()
      if (!caUp.get()) { exchange.sendResponseHeaders(503, -1); exchange.close() } else {
      exchange.getResponseHeaders.add("Content-Type", "application/pkix-crl")
      exchange.sendResponseHeaders(200, crlBytes.length.toLong)
      exchange.getResponseBody.write(crlBytes)
      exchange.close()
      }
    })
    crlServer.start()
  }

  override def afterAll(): Unit = {
    crlServer.stop(0)
    super.afterAll()
  }

  /** Fresh start: the trust store set, no CRL kept, the CA up and no downloads counted. */
  private def useTrustStore(revocationCheck: Boolean, refreshIntervalInSeconds: Int = 300): Unit = {
    setPropsValues(
      "truststore.path.tpp_signature" -> trustStorePath.toString,
      "truststore.password.tpp_signature" -> trustStorePassword,
      "use_tpp_signature_revocation_list" -> revocationCheck.toString,
      "tpp_signature_crl.refresh_interval_in_seconds" -> refreshIntervalInSeconds.toString,
      "tpp_signature_crl.timeout_in_milliseconds" -> "2000"
    )
    TppCrlCache.clear()
    caUp.set(true)
    crlRequests.set(0)
  }

  Feature("A TPP signature certificate is checked against its CA's revocation list") {
    Scenario("a certificate that is not on the CRL is accepted") {
      useTrustStore(revocationCheck = true)
      CertificateVerifier.validateCertificate(goodCertificate) shouldBe true
    }
    Scenario("a certificate on the CRL is refused") {
      useTrustStore(revocationCheck = true)
      CertificateVerifier.validateCertificate(revokedCertificate) shouldBe false
    }
    Scenario("a certificate whose CRL cannot be downloaded is refused") {
      useTrustStore(revocationCheck = true)
      CertificateVerifier.validateCertificate(unreachableCrlCertificate) shouldBe false
    }
    Scenario("with use_tpp_signature_revocation_list=false a revoked certificate is accepted") {
      useTrustStore(revocationCheck = false)
      CertificateVerifier.validateCertificate(revokedCertificate) shouldBe true
      crlRequests.get() shouldBe 0
    }
  }

  Feature("The CRL is kept, not downloaded for every request") {
    Scenario("many checks download the CRL once") {
      useTrustStore(revocationCheck = true)
      (1 to 5).foreach(_ => CertificateVerifier.validateCertificate(goodCertificate) shouldBe true)
      CertificateVerifier.validateCertificate(revokedCertificate) shouldBe false
      crlRequests.get() shouldBe 1
    }
    Scenario("when the CA is down, the kept CRL is used until its next update date") {
      // Refresh interval 0: every check asks the CA again
      useTrustStore(revocationCheck = true, refreshIntervalInSeconds = 0)
      CertificateVerifier.validateCertificate(goodCertificate) shouldBe true
      caUp.set(false)
      CertificateVerifier.validateCertificate(goodCertificate) shouldBe true
      CertificateVerifier.validateCertificate(revokedCertificate) shouldBe false
      crlRequests.get() should be >= 2
    }
    Scenario("when the CA is down and no CRL was kept, the certificate is refused") {
      useTrustStore(revocationCheck = true)
      caUp.set(false)
      CertificateVerifier.validateCertificate(goodCertificate) shouldBe false
    }
    Scenario("a certificate not issued by a trusted CA is refused without fetching its CRL address") {
      useTrustStore(revocationCheck = true)
      CertificateVerifier.validateCertificate(strangerCertificate) shouldBe false
      crlRequests.get() shouldBe 0
    }
  }
}

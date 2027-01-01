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

import com.openbankproject.commons.util.ClassTagExtraction.*
import java.math.BigInteger
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.cert.X509Certificate
import java.security.{KeyPair, KeyPairGenerator, KeyStore}
import java.time.{ZoneOffset, ZonedDateTime}
import java.util.Date

import code.model.Consumer
import code.api.util.APIUtil.OAuth._
import code.api.util.JwsUtil.{getPem, signRequest, verifyJws}
import code.api.util.X509.validate
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.api.v4_0_0.V400ServerSetup
import com.github.dwickern.macros.NameOf.nameOf
import com.nimbusds.jose.crypto.RSASSASigner
import com.openbankproject.commons.model.ErrorMessage
import com.sun.net.httpserver.HttpServer
import net.liftweb.common.Full
import net.liftweb.util.Helpers._
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509._
import org.bouncycastle.cert.jcajce.{JcaX509CRLConverter, JcaX509CertificateConverter, JcaX509v2CRLBuilder, JcaX509v3CertificateBuilder}
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.json4s.jvalue2extractable
import org.scalatest.Tag

class JavaWebSignatureTest extends V400ServerSetup {
  /**
   * Test tags
   * Example: To run tests with tag "getPermissions":
   * 	mvn test -D tagsToInclude
   *
   *  This is made possible by the scalatest maven plugin
   */
  object File extends Tag("JwsUtil.scala")
  object Function1 extends Tag("signRequest")
  object Function2 extends Tag("verifyJws")
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.verifyRequestSignResponse))

  Feature(s"test functions: $Function1, $Function2 at file $File") {
    Scenario("We will sing with a private RSA key and then verify with public RSA key") {
      When("We make a request v4.0.0")
      val httpBody =
        s"""{
           |"instructedAmount": {"currency": "EUR", "amount": "123.50"},
           |"debtorAccount": {"iban": "DE40100100103307118608"},
           |"creditorName": "Merchant123",
           |"creditorAccount": {"iban": "DE02100100109307118603"},
           |"remittanceInformationUnstructured": "Ref Number Merchant"
           |}
           |""".stripMargin


      // x-jws-signature and digest
      val httpParams = signRequest(Full(httpBody), "post", "/berlin-group/v1.3/payments/sepa-credit-transfers", "application/json;charset=utf-8")

      // Hard-coded request headers
      val requestHeaders = httpParams

      validate(getPem(requestHeaders))
      val isVerified = verifyJws(CertificateUtil.rsaPublicKey, httpBody, requestHeaders, "post", "/berlin-group/v1.3/payments/sepa-credit-transfers")
      isVerified should equal(true)
    }
    
    Scenario("We will sing with a private RSA key and then verify with public RSA key - fails due to signing time is set in the future") {
      When("We make a request v4.0.0")
      val httpBody =
        s"""{
           |"instructedAmount": {"currency": "EUR", "amount": "123.50"},
           |"debtorAccount": {"iban": "DE40100100103307118608"},
           |"creditorName": "Merchant123",
           |"creditorAccount": {"iban": "DE02100100109307118603"},
           |"remittanceInformationUnstructured": "Ref Number Merchant"
           |}
           |""".stripMargin


      // x-jws-signature and digest
      val httpParams = signRequest(
        Full(httpBody), 
        "post", 
        "/berlin-group/v1.3/payments/sepa-credit-transfers", 
        "application/json;charset=utf-8",
        signingTime = Some(ZonedDateTime.now(ZoneOffset.UTC).plusSeconds(3))
      )

      // Hard-coded request headers
      val requestHeaders = httpParams

      validate(getPem(requestHeaders))
      val isVerified = verifyJws(CertificateUtil.rsaPublicKey, httpBody, requestHeaders, "post", "/berlin-group/v1.3/payments/sepa-credit-transfers")
      isVerified should equal(false)
    }
    
    Scenario("We will sing with a private RSA key and then verify with public RSA key - fails due to signing time is set 60 seconds in the past") {
      When("We make a request v4.0.0")
      val httpBody =
        s"""{
           |"instructedAmount": {"currency": "EUR", "amount": "123.50"},
           |"debtorAccount": {"iban": "DE40100100103307118608"},
           |"creditorName": "Merchant123",
           |"creditorAccount": {"iban": "DE02100100109307118603"},
           |"remittanceInformationUnstructured": "Ref Number Merchant"
           |}
           |""".stripMargin


      // x-jws-signature and digest
      val httpParams = signRequest(
        Full(httpBody), 
        "post", 
        "/berlin-group/v1.3/payments/sepa-credit-transfers", 
        "application/json;charset=utf-8",
        signingTime = Some(ZonedDateTime.now(ZoneOffset.UTC).minusSeconds(60))
      )

      // Hard-coded request headers
      val requestHeaders = httpParams

      validate(getPem(requestHeaders))
      val isVerified = verifyJws(CertificateUtil.rsaPublicKey, httpBody, requestHeaders, "post", "/berlin-group/v1.3/payments/sepa-credit-transfers")
      isVerified should equal(false)
    }
  }

  // A test CA in a trust store, publishing a CRL over local HTTP that revokes one certificate
  private val trustStorePassword = "test-jws"
  private val oneDay = 24L * 60 * 60 * 1000
  private def newKeyPair(): KeyPair = {
    val generator = KeyPairGenerator.getInstance("RSA")
    generator.initialize(2048)
    generator.generateKeyPair()
  }
  private val caKeys = newKeyPair()
  private val caName = new X500Name("CN=JWS Test CA")
  private val caCertificate: X509Certificate = {
    val now = System.currentTimeMillis()
    val builder = new JcaX509v3CertificateBuilder(caName, BigInteger.ONE, new Date(now - oneDay), new Date(now + 30 * oneDay), caName, caKeys.getPublic)
    builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(true))
    builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign))
    new JcaX509CertificateConverter().getCertificate(builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(caKeys.getPrivate)))
  }
  private val crlServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
  private val crlUrl = s"http://127.0.0.1:${crlServer.getAddress.getPort}/ca.crl"

  // A TPP certificate and its key. selfSigned = true makes it its own issuer, not the test CA's.
  private def tppCertificate(serialNumber: Long, selfSigned: Boolean = false): (KeyPair, X509Certificate) = {
    val keys = newKeyPair()
    val now = System.currentTimeMillis()
    val subject = new X500Name(s"CN=JWS Test TPP $serialNumber")
    val builder = new JcaX509v3CertificateBuilder(if (selfSigned) subject else caName, BigInteger.valueOf(serialNumber),
      new Date(now - oneDay), new Date(now + 30 * oneDay), subject, keys.getPublic)
    builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature))
    val distributionPoint = new DistributionPoint(
      new DistributionPointName(new GeneralNames(new GeneralName(GeneralName.uniformResourceIdentifier, crlUrl))), null, null)
    builder.addExtension(Extension.cRLDistributionPoints, false, new CRLDistPoint(Array(distributionPoint)))
    val issuerKey = if (selfSigned) keys.getPrivate else caKeys.getPrivate
    (keys, new JcaX509CertificateConverter().getCertificate(builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(issuerKey))))
  }
  private val good = tppCertificate(2001)
  private val revoked = tppCertificate(2002)
  private val otherConsumers = tppCertificate(2003)
  private val selfSigned = tppCertificate(2004, selfSigned = true)

  private val crlBytes: Array[Byte] = {
    val now = new Date()
    val builder = new JcaX509v2CRLBuilder(caCertificate, now)
    builder.setNextUpdate(new Date(now.getTime + oneDay))
    builder.addCRLEntry(revoked._2.getSerialNumber, now, CRLReason.keyCompromise)
    new JcaX509CRLConverter().getCRL(builder.build(new JcaContentSignerBuilder("SHA256withRSA").build(caKeys.getPrivate))).getEncoded
  }
  private val trustStorePath = {
    val store = KeyStore.getInstance("PKCS12")
    store.load(null, null)
    store.setCertificateEntry("jws-test-ca", caCertificate)
    val path = Files.createTempFile("jws-test-truststore", ".p12")
    val out = Files.newOutputStream(path)
    try store.store(out, trustStorePassword.toCharArray) finally out.close()
    path.toFile.deleteOnExit()
    path
  }

  override def beforeAll(): Unit = {
    super.beforeAll()
    crlServer.createContext("/ca.crl", exchange => {
      exchange.getResponseHeaders.add("Content-Type", "application/pkix-crl")
      exchange.sendResponseHeaders(200, crlBytes.length.toLong)
      exchange.getResponseBody.write(crlBytes)
      exchange.close()
    })
    crlServer.start()
  }

  override def afterAll(): Unit = {
    crlServer.stop(0)
    super.afterAll()
  }

  private val echoPath = "/obp/v4.0.0/development/echo/jws-verified-request-jws-signed-response"

  private def registerCertificate(consumer: Consumer, pem: String): Unit =
    Consumer.update(consumer.copy(clientCertificate = pem))

  /** Trust the test CA, check revocation, register the certificates, then call the echo endpoint. */
  private def callEchoSignedWith(signedWith: (KeyPair, X509Certificate),
                                 signingTime: Option[ZonedDateTime] = None) = {
    setPropsValues(
      "truststore.path.tpp_signature" -> trustStorePath.toString,
      "truststore.password.tpp_signature" -> trustStorePassword,
      "use_tpp_signature_revocation_list" -> "true"
    )
    TppCrlCache.clear()
    registerCertificate(testConsumer, CertificateUtil.toPem(good._2))
    registerCertificate(testConsumer2, CertificateUtil.toPem(otherConsumers._2))
    try {
      val (keys, certificate) = signedWith
      val requestGet = (v4_0_0_Request / "development" / "echo" / "jws-verified-request-jws-signed-response").GET <@ (user1)
      val signHeaders = signRequest(
        Full(""),
        "get",
        echoPath,
        "application/json;charset=UTF-8",
        signingTime = signingTime,
        signer = new RSASSASigner(keys.getPrivate),
        x5c = java.util.Base64.getEncoder.encodeToString(certificate.getEncoded)
      ).map(i => (i.name, i.values.mkString(",")))
      makeGetRequest(requestGet, signHeaders)
    } finally {
      registerCertificate(testConsumer, "")
      registerCertificate(testConsumer2, "")
    }
  }

  Feature(s"Assuring that endpoint $ApiEndpoint1 works as expected - v2.1.0") {
    Scenario("We try to make ur call - successful", ApiEndpoint1) {
      When("We sign the request with the Consumer's registered certificate, issued by a trusted CA")
      val responseGet = callEchoSignedWith(good)
      Then("We should get a 200")
      responseGet.code should equal(200)
    }
    Scenario("We try to make ur call - unsuccessful", ApiEndpoint1) {
      When("We make the request")
      // Sign with a timestamp 65 seconds in the past — always outside the 60s validity window,
      // no sleep needed, and independent of the jws.signing_time_validity_seconds prop value.
      val responseGet = callEchoSignedWith(good, signingTime = Some(ZonedDateTime.now(ZoneOffset.UTC).minusSeconds(65)))
      Then("We should get a 401")
      responseGet.code should equal(401)
    }
    Scenario("A request signed with a self-signed certificate is refused", ApiEndpoint1) {
      When("We sign the request with a certificate no trusted CA issued")
      val responseGet = callEchoSignedWith(selfSigned)
      Then("We should get a 401 with OBP-20312")
      responseGet.code should equal(401)
      responseGet.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.X509PublicKeyCannotBeValidated)
    }
    Scenario("A request signed with a revoked certificate is refused", ApiEndpoint1) {
      When("We sign the request with a certificate on the CA's revocation list")
      val responseGet = callEchoSignedWith(revoked)
      Then("We should get a 401 with OBP-20312")
      responseGet.code should equal(401)
      responseGet.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.X509PublicKeyCannotBeValidated)
    }
    Scenario("A request signed with another Consumer's certificate is refused", ApiEndpoint1) {
      When("We sign the request with a trusted certificate registered to another Consumer")
      val responseGet = callEchoSignedWith(otherConsumers)
      Then("We should get a 401 with OBP-20312")
      responseGet.code should equal(401)
      val message = responseGet.body.extractAs[ErrorMessage].message
      message should startWith(ErrorMessages.X509PublicKeyCannotBeValidated)
      message should include("registered certificate")
    }
  }

}

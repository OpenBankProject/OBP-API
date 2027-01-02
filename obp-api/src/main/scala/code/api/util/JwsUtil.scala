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
import org.json4s._
import code.api.{CertificateConstants, Constant}
import code.util.Helper.MdcLoggable
import com.nimbusds.jose.crypto.RSASSAVerifier
import com.nimbusds.jose.jwk.JWK
import com.nimbusds.jose.util.{JSONObjectUtils, X509CertUtils}
import com.nimbusds.jose.{JWSAlgorithm, JWSHeader, JWSObject, JWSSigner, Payload}
import com.openbankproject.commons.model.User
import net.liftweb.common.{Box, Failure, Full}
import code.api.util.APIUtil.HTTPParam
import com.openbankproject.commons.util.json
import net.liftweb.util.SecurityHelpers

import java.security.interfaces.RSAPublicKey
import java.time.format.DateTimeFormatter
import java.time.{Duration, ZoneOffset, ZonedDateTime}
import java.util
import scala.collection.immutable.{HashMap, List}
import scala.jdk.CollectionConverters._


object JwsUtil extends MdcLoggable {
  implicit val formats: org.json4s.Formats = CustomJsonFormats.formats
  case class JwsProtectedHeader(b64: Boolean,
                                `x5t#S256`: Option[String],
                                x5c: Option[List[String]],
                                crit: List[String],
                                sigT: String,
                                sigD: sigD,
                                alg: String
                               )

  case class sigD(pars: List[String], mId: String)

  /**
   * Rebuilds detached payload from request's headers in accordance to the JWS header
   * @param s JWS Header in form of JSON string
   * @param requestHeaders List of HTTP Request parameters
   * @return The detached payload used for JWS verification
   *         
   * More info: JSON Web Signature (JWS) Unencoded Payload Option (RFC 7797)
   */
  def rebuildDetachedPayload(s: String, requestHeaders: List[HTTPParam], verb: String, url: String): String = {
    json.parse(s).extractOptAs[JwsProtectedHeader] match {
      case Some(header) =>
        val headers = header.sigD.pars.flatMap( i =>
          RequestHeadersUtil.find(requestHeaders, i).map(i => s"${i.name.toLowerCase()}: ${i.values.mkString}")
        )
        val requestTarget = s"""(request-target): ${verb.toLowerCase()} ${url}\n"""
        requestTarget + headers.mkString("\n") + "\n" // Add new line after each item
      case None => "Cannot extract JWS Header"
    }
  }
  def verifySigningTime(jwsProtectedHeader: String): Boolean = {
    json.parse(jwsProtectedHeader).extractOptAs[JwsProtectedHeader] match {
      case Some(header) =>
        val signingTime = ZonedDateTime.parse(header.sigT, DateTimeFormatter.ISO_ZONED_DATE_TIME)
        val verifyingTime = ZonedDateTime.now(ZoneOffset.UTC)
        val timeDifference = Duration.between(verifyingTime, signingTime)
        val timeDifferenceInNanos = (timeDifference.abs.getSeconds * 1000000000L) + timeDifference.abs.getNano
        val criteriaOneOk = signingTime.isBefore(verifyingTime) || // Signing Time > Verifying Time otherwise
          (signingTime.isAfter(verifyingTime) && timeDifferenceInNanos < (2 * 1000000000L)) // IF "Verifying Time > Signing Time" THEN "Verifying Time - Signing Time < 2 seconds"
        val validitySeconds = APIUtil.getPropsAsLongValue("jws.signing_time_validity_seconds", 60L)
        val criteriaTwoOk = timeDifferenceInNanos < (validitySeconds * 1000000000L) // Signing Time - Verifying Time < validitySeconds
        criteriaOneOk && criteriaTwoOk
      case None => false
    }
  }
  def computeDigest(input: String): String = SecurityHelpers.hash256(input)
  def verifyDigestHeader(headerValue: String, httpBody: String): Boolean = {
    headerValue == s"SHA-256=${computeDigest(httpBody)}"
  }
  def getDigestHeaderValue(requestHeaders: List[HTTPParam]): String = {
    RequestHeadersUtil.find(requestHeaders, "digest").map(_.values.mkString).getOrElse("None")
  }
  def getJwsHeaderValue(requestHeaders: List[HTTPParam]): String = {
    RequestHeadersUtil.find(requestHeaders, "x-jws-signature").map(_.values.mkString).getOrElse("None")
  }
  def checkRequestIsSigned(requestHeaders: List[HTTPParam]): Boolean = {
    RequestHeadersUtil.exists(requestHeaders, "x-jws-signature") ||
    RequestHeadersUtil.exists(requestHeaders, "digest")
  }
  private def getDeferredCriticalHeaders() = {
    val deferredCriticalHeaders  = new util.HashSet[String]()
    deferredCriticalHeaders.add("sigT")
    deferredCriticalHeaders.add("sigD")
    deferredCriticalHeaders
  }
  
  def verifyJws(publicKey: RSAPublicKey, httpBody: String, requestHeaders: List[HTTPParam], verb: String, url: String): Boolean = {
    // Verify digest header
    val isVerifiedDigestHeader = verifyDigestHeader(getDigestHeaderValue(requestHeaders), httpBody)
    val xJwsSignature = getJwsHeaderValue(requestHeaders)
    // Rebuild detached header
    val jwsProtectedHeaderAsString = JWSObject.parse(xJwsSignature).getHeader().toString()
    val rebuiltDetachedPayload = rebuildDetachedPayload(jwsProtectedHeaderAsString, requestHeaders, verb, url)
    // Parse JWS with detached payload
    val parsedJWSObject: JWSObject = JWSObject.parse(xJwsSignature, new Payload(rebuiltDetachedPayload));
    // Verify the RSA
    val verifier = new RSASSAVerifier(publicKey, getDeferredCriticalHeaders())
    val isVerifiedJws = parsedJWSObject.verify(verifier)
    val isVerifiedSigningTime = verifySigningTime(jwsProtectedHeaderAsString)
    logger.debug("JWS Protected Header: " + jwsProtectedHeaderAsString)
    logger.debug("Rebuilt Detached Payload: " + rebuiltDetachedPayload)
    logger.debug("Is Verified Jws: " + isVerifiedJws)
    logger.debug("Is Verified Digest Header: " + isVerifiedDigestHeader)
    logger.debug("Is Verified Signing Time: " + isVerifiedSigningTime)
    logger.debug("X-JWS-Signature: " + xJwsSignature)
    logger.debug("Digest Header Value: " + getDigestHeaderValue(requestHeaders))
    isVerifiedJws && isVerifiedDigestHeader && isVerifiedSigningTime
  }

  /**
   * Verifies Signed Request. It assumes that Customers has a sored certificate.
   * @param body of the signed request
   * @param verb GET, POST, DELETE, etc.
   * @param url of the the signed request. For example: /berlin-group/v1.3/payments/sepa-credit-transfers
   * @param reqHeaders All request headers of the signed request
   * @param forwardResult Propagated result of calling function
   * @return Propagated result of calling function or signing request error
   */
  def verifySignedRequest(body: Box[String], verb: String, url: String, reqHeaders: List[HTTPParam], forwardResult: (Box[User], Option[CallContext])) = {
    if(forceVerifyRequestSignResponse(url)){
      checkRequestIsSigned(forwardResult._2.map(_.requestHeaders).getOrElse(Nil)) match {
        case false => 
          (Failure(ErrorMessages.X509RequestIsNotSigned), forwardResult._2)
        case true =>
          val pem: String = getPem(forwardResult._2.map(_.requestHeaders).getOrElse(Nil))
          X509.validate(pem) match {
            case Full(true) => // PEM certificate is ok
              x5cCertificateProblem(pem, forwardResult._2) match {
                case Some(problem) => ErrorUtil.apiFailure(problem, 401)(forwardResult)
                case None =>
                  val jwkPublic: JWK = X509.pemToRsaJwk(pem)
                  val isVerified = JwsUtil.verifyJws(jwkPublic.toRSAKey.toRSAPublicKey, body.getOrElse(""), reqHeaders, verb, url)
                  if (isVerified) forwardResult else (Failure(ErrorMessages.X509PublicKeyCannotVerify), forwardResult._2)
              }
            case Failure(msg, t, c) => (Failure(msg, t, c), forwardResult._2) // PEM certificate is not valid
            case _ => (Failure(ErrorMessages.X509GeneralError), forwardResult._2) // PEM certificate cannot be validated
          }
      }
    } else {
      forwardResult
    }

  }

  /**
   * Why the certificate in the x5c header of a signed request cannot be trusted, or None if it can.
   * The signature only proves that the request was not changed. This proves who signed it: the
   * certificate must be issued by a CA in the trust store, must not be revoked, and must be the
   * calling Consumer's registered certificate. It is checked the same way as a Berlin Group
   * TPP-Signature-Certificate, so `bypass_tpp_signature_validation` skips the CA check here too.
   */
  private def x5cCertificateProblem(pem: String, callContext: Option[CallContext]): Option[String] = {
    val certificate = X509CertUtils.parse(pem)
    val bypassValidation = APIUtil.getPropsAsBoolValue("bypass_tpp_signature_validation", defaultValue = false)
    val registeredCertificate = callContext.flatMap(_.consumer.toOption)
      .map(_.clientCertificate).filter(c => c != null && c.trim.nonEmpty)
    if (!bypassValidation && !CertificateVerifier.validateCertificate(certificate))
      Some(s"${ErrorMessages.X509PublicKeyCannotBeValidated} The certificate in the x5c header was not issued by a trusted CA, or it has been revoked.")
    else if (!registeredCertificate.exists(sameCertificate(pem, _)))
      Some(s"${ErrorMessages.X509PublicKeyCannotBeValidated} The certificate in the x5c header is not the calling Consumer's registered certificate.")
    else None
  }

  // Compare only the Base64 content, as the stored PEM may lack markers or line breaks.
  private def sameCertificate(pem1: String, pem2: String): Boolean = {
    def base64Of(pem: String) = pem.replace(CertificateConstants.BEGIN_CERT, "")
      .replace(CertificateConstants.END_CERT, "").replaceAll("\\s+", "")
    base64Of(pem1) == base64Of(pem2)
  }
  
  def forceVerifyRequestSignResponse(url: String): Boolean = {
    val standards: List[String] = APIUtil.getPropsValue(nameOfProperty="force_jws", "None").split(",").map(_.trim).toList
    val pathOfStandard = HashMap(
      "BGv1.3"->"berlin-group/v1.3", 
      "OBPv4.0.0"->"obp/v4.0.0", 
      "OBPv5.0.0"->"obp/v5.0.0", 
      "OBPv6.0.0"->"obp/v6.0.0", 
      "OBPv3.1.0"->"obp/v3.1.0", 
      "UKv1.3"->"open-banking/v3.1"
    ).withDefaultValue("{Not found any standard to match}")
    standards.exists(standard => url.contains(pathOfStandard(standard))) || url.contains("development/echo/jws-verified-request-jws-signed-response")
  }
  

  def getPem(requestHeaders: List[HTTPParam]): String = {
    val xJwsSignature = getJwsHeaderValue(requestHeaders)
    val jwsProtectedHeaderAsString = JWSObject.parse(xJwsSignature).getHeader().toString()
    val x5c = json.parse(jwsProtectedHeaderAsString).extractOptAs[JwsProtectedHeader] match {
      case Some(header) =>
        header.x5c.map(_.headOption.getOrElse("None")).getOrElse("None")
      case None => "None"
    }
    s"""${CertificateConstants.BEGIN_CERT}
       |$x5c
       |${CertificateConstants.END_CERT}
       |""".stripMargin
  }

  private def signRequestResponseCommon(body: Box[String], 
                                        verb: String, 
                                        url: String, 
                                        requestResponse: String, 
                                        contentType: String,
                                        psuIpAddress: Option[String] = None,
                                        psuGeoLocation: Option[String] = None,
                                        signingTime: Option[ZonedDateTime] = None,
                                        signer: JWSSigner = CertificateUtil.rsaSigner,
                                        x5c: String = CertificateUtil.x5c
                                       ): List[HTTPParam] = {
    val digest = "SHA-256=" + computeDigest(body.getOrElse(""))
    // The payload which will not be encoded and must be passed to
    // the JWS consumer in a detached manner
    val host = Constant.HostName
    val detachedPayload: Payload = new Payload(
      s"""($requestResponse): ${verb.toLowerCase} ${url}
         |host: ${host}
         |content-type: $contentType
         |psu-ip-address: ${psuIpAddress.getOrElse("None")}
         |psu-geo-location: ${psuGeoLocation.getOrElse("None")}
         |digest: $digest
         |""".stripMargin)
    logger.debug("signRequestResponseCommon says Detached Payload of Signing: " + detachedPayload)
    
    val sigD =
      s"""{
        |    "pars": [
        |      "($requestResponse)",
        |      "host",
        |      "content-type",
        |      "psu-ip-address",
        |      "psu-geo-location",
        |      "digest"
        |    ],
        |    "mId": "http://uri.etsi.org/19182/HttpHeaders"
        |  }
        |  """.stripMargin
    // We create the time in the following format: '2011-12-03T10:15:30Z'

    logger.debug("signRequestResponseCommon says sigD is: " + sigD)

    val sigT: String = signingTime match {
      case None => ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ISO_ZONED_DATE_TIME)
      case Some(time) => time.format(DateTimeFormatter.ISO_ZONED_DATE_TIME)
    }
    logger.debug("signRequestResponseCommon says sigT is: " + sigT)

    val criticalParams: util.Set[String] = new util.HashSet[String]()
    logger.debug("signRequestResponseCommon says criticalParams is: " + criticalParams)

    criticalParams.add("b64")
    criticalParams.addAll(getDeferredCriticalHeaders())
    // Create and sign JWS

    logger.debug("signRequestResponseCommon says before Create and sign JWS")
    val jwsProtectedHeader: JWSHeader = new JWSHeader.Builder(JWSAlgorithm.RS256)
      .base64URLEncodePayload(false)
      .x509CertChain(List(new com.nimbusds.jose.util.Base64(x5c)).asJava)
      .criticalParams(criticalParams)
      .customParam("sigT", sigT)
      .customParam("sigD", JSONObjectUtils.parse(sigD))
      .build();
    val jwsObject: JWSObject = new JWSObject(jwsProtectedHeader, detachedPayload)


    // Compute the RSA signature
    logger.debug("signRequestResponseCommon says before Compute the RSA signature")
    jwsObject.sign(signer)

    val isDetached = true
    val jws: String = jwsObject.serialize(isDetached)

    logger.debug("signRequestResponseCommon says returning..")
    List(HTTPParam("x-jws-signature", List(jws)), HTTPParam("digest", List(digest))) :::
    List(
      HTTPParam("host", List(host)),
      HTTPParam("content-type", List(contentType)),
      HTTPParam("psu-ip-address", List(psuIpAddress.getOrElse("None"))),
      HTTPParam("psu-geo-location", List(psuGeoLocation.getOrElse("None"))),
    )
  }

  /**
   * This function signs request we send to a TPP app.
   * @param body HTTP body of an request 
   * @param verb HTTP method of an request
   * @param url HTTP relative path of an request 
   * @return Request header params: x-jws-signature and digest
   */
  def signResponse(body: Box[String], verb: String, url: String, contentType: String): List[HTTPParam] = {
    signRequestResponseCommon(body, verb, url, "status-line", contentType)
  }

  /**
   * This function simulates signing request at a TPP app.
   * @param body HTTP body of an request 
   * @param verb HTTP method of an request
   * @param url HTTP relative path of an request
   * @param signer the TPP's private key; OBP-API's own key by default
   * @param x5c the TPP's certificate (Base64 DER, no PEM markers); OBP-API's own by default
   * @return Request header params: x-jws-signature and digest
   */
  def signRequest(body: Box[String], verb: String, url: String, contentType: String, signingTime: Option[ZonedDateTime] = None,
                  signer: JWSSigner = CertificateUtil.rsaSigner, x5c: String = CertificateUtil.x5c): List[HTTPParam] = {
    signRequestResponseCommon(body, verb, url, "request-target", contentType, signingTime = signingTime, signer = signer, x5c = x5c)
  }
  
}

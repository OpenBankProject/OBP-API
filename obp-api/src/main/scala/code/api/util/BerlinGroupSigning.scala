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

import code.api.util.APIUtil.{HTTPParam, OBPReturnType}
import code.api.util.ErrorUtil.apiFailure
import code.api.util.newstyle.RegulatedEntityNewStyle.getRegulatedEntitiesNewStyle
import code.api.{ObpApiFailure, RequestHeader}
import code.consumer.Consumers
import code.model.Consumer
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model.{RegulatedEntityTrait, User}
import net.liftweb.common.{Box, EmptyBox, Failure, Full}
import net.liftweb.util.Helpers

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths}
import java.security._
import java.security.cert.{CertificateFactory, X509Certificate}
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.{Base64, Date, UUID}
import scala.concurrent.Future
import scala.util.matching.Regex

object BerlinGroupSigning extends MdcLoggable {

  lazy val p12Path = APIUtil.getPropsValue("truststore.path.tpp_signature")
    .or(APIUtil.getPropsValue("truststore.path")).getOrElse("")
  lazy val p12Password = APIUtil.getPropsValue("truststore.password.tpp_signature", "")
  lazy val alias = APIUtil.getPropsValue("truststore.alias.tpp_signature", "")
  // Load the private key and certificate from the keystore
  lazy val (privateKey, certificate) = P12StoreUtil.loadPrivateKey(
    p12Path = p12Path, // Replace with the actual file path
    p12Password = p12Password, // Replace with the keystore password
    alias = alias // Replace with the key alias
  )

  // Define a regular expression to extract the value of CN, allowing for optional spaces around '='
  val cnPattern: Regex = """CN\s*=\s*([^,]+)""".r
  // Define a regular expression to extract the value of EMAILADDRESS, allowing for optional spaces around '='
  val emailPattern: Regex = """EMAILADDRESS\s*=\s*([^,]+)""".r
  // Define a regular expression to extract the value of Organization, allowing for optional spaces around '='
  val organisationlPattern: Regex = """O\s*=\s*([^,]+)""".r

  // Step 1: Calculate Digest (SHA-256 Hash of the Body)
  def generateDigest(body: String): String = {
    val sha256Digest = MessageDigest.getInstance("SHA-256")
    val digest = sha256Digest.digest(body.getBytes("UTF-8"))
    val base64Digest = Base64.getEncoder.encodeToString(digest)
    s"SHA-256=$base64Digest"
  }

  /**
   * Whether the Digest header, "SHA-256=<base64>" or "SHA-512=<base64>" (IG 1.3.12, 12.1), is the hash of the
   * body; Left with the reason when it names another algorithm or is not of that form.
   */
  def digestMatchesBody(digestHeader: String, body: String): Either[String, Boolean] = {
    val (algorithm, value) = digestHeader.trim.span(_ != '=')
    algorithm.trim.toUpperCase match {
      case supported @ ("SHA-256" | "SHA-512") if value.startsWith("=") =>
        val expected = Base64.getEncoder.encodeToString(
          MessageDigest.getInstance(supported).digest(body.getBytes(StandardCharsets.UTF_8)))
        Right(expected == value.drop(1).trim)
      case _ =>
        Left(s"The Digest must be SHA-256=<base64 hash of the body> or SHA-512=<base64 hash of the body>.")
    }
  }

  // Step 2: Create Signing String (Concatenation of required headers)
  def createSigningString(headers: Map[String, String]): String = {
    // headers="digest x-request-id": IG 1.3.12, 12.2 allows no other entries, apart from psu-id,
    // psu-corporate-id and tpp-redirect-uri, which are signed exactly when the request sends them.
    val orderedKeys = List(
      RequestHeader.Digest,
      RequestHeader.`X-Request-ID`,
    )
    orderedKeys.flatMap(key => headers.get(key).map(value => s"${key.toLowerCase()}: $value")).mkString("\n")
  }

  // Step 3: Generate Signature using RSA Private Key
  def signString(signingString: String, privateKeyPem: String): String = {
    val privateKey: PrivateKey = loadPrivateKey(privateKeyPem)
    val signature = Signature.getInstance("SHA256withRSA")
    signature.initSign(privateKey)
    signature.update(signingString.getBytes(StandardCharsets.UTF_8))
    Base64.getEncoder.encodeToString(signature.sign())
  }

  // Load RSA Private Key from PEM String
  def loadPrivateKey(pem: String): PrivateKey = {
    val keyString = pem
      .replaceAll("-----BEGIN .*?PRIVATE KEY-----", "") // Remove headers
      .replaceAll("-----END .*?PRIVATE KEY-----", "")
      .replaceAll("\\s", "") // Remove all whitespace and new lines

    val decodedKey = Base64.getDecoder.decode(keyString)
    val keySpec = new PKCS8EncodedKeySpec(decodedKey)
    KeyFactory.getInstance("RSA").generatePrivate(keySpec)
  }

  // Step 4: Attach Certificate (Load from PEM String)


  // Step 5: Verify Request on ASPSP Side
  /**
   * Whether `signatureStr` is a SHA256withRSA signature of `signingString` by `publicKey`. A value that
   * cannot be one (not Base64, or not the key's length) is a signature that does not verify, so it
   * answers false rather than throwing. An unusable public key still throws: that is a different problem.
   */
  def verifySignature(signingString: String, signatureStr: String, publicKey: PublicKey,
                      jcaAlgorithm: String = "SHA256withRSA"): Boolean = {
    logger.debug(s"signingString: $signingString")
    logger.debug(s"signatureStr: $signatureStr")
    val signature = Signature.getInstance(jcaAlgorithm)
    signature.initVerify(publicKey)
    signature.update(signingString.getBytes(StandardCharsets.UTF_8))
    try {
      signature.verify(Base64.getDecoder.decode(signatureStr))
    } catch {
      case e @ (_: SignatureException | _: IllegalArgumentException) =>
        logger.debug(s"The signature cannot be verified: ${e.getMessage}")
        false
    }
  }

  /**
   * The JCA name of the signature algorithm that the Signature header's `algorithm` names, when it suits the
   * certificate's key and hashes with SHA-256 or SHA-512 (IG 1.3.12, 12.2); None otherwise.
   */
  def jcaSignatureAlgorithm(algorithm: String, publicKey: PublicKey): Option[String] =
    (publicKey.getAlgorithm.toUpperCase, algorithm.trim.toLowerCase) match {
      case ("RSA", "rsa-sha256") => Some("SHA256withRSA")
      case ("RSA", "rsa-sha512") => Some("SHA512withRSA")
      case ("EC", "ecdsa-sha256") => Some("SHA256withECDSA")
      case ("EC", "ecdsa-sha512") => Some("SHA512withECDSA")
      case _ => None
    }

  private val alwaysSignedHeaders = List(RequestHeader.Digest, RequestHeader.`X-Request-ID`).map(_.toLowerCase)
  private val conditionallySignedHeaders =
    List(RequestHeader.`PSU-ID`, RequestHeader.`PSU-Corporate-ID`, RequestHeader.`TPP-Redirect-URI`)

  /**
   * What is wrong with the Signature header's `headers` list, if anything. IG 1.3.12, 12.2: it must include
   * digest and x-request-id, must include psu-id, psu-corporate-id and tpp-redirect-uri if and only if the
   * request sends that header, and no other entries may be included. With
   * `berlin_group_signature_require_conditional_headers=false` a sent conditional header may be left out.
   */
  def signedHeadersProblem(signedHeaders: List[String], requestHeaders: List[HTTPParam]): Option[String] = {
    val signed = signedHeaders.map(_.trim.toLowerCase).filter(_.nonEmpty)
    val conditional = conditionallySignedHeaders.map(_.toLowerCase)
    val sent = conditionallySignedHeaders.filter(RequestHeadersUtil.exists(requestHeaders, _)).map(_.toLowerCase)
    val requireConditional = APIUtil.getPropsAsBoolValue("berlin_group_signature_require_conditional_headers", defaultValue = true)
    val missing = alwaysSignedHeaders.filterNot(signed.contains) ++
      (if (requireConditional) sent.filterNot(signed.contains) else Nil)
    val notAllowed = signed.filterNot(h => alwaysSignedHeaders.contains(h) || sent.contains(h)).distinct
    if (missing.nonEmpty) Some(s"The Signature header's headers must include ${missing.mkString(", ")}.")
    else if (notAllowed.nonEmpty) {
      val unsent = notAllowed.filter(conditional.contains)
      val reason = if (unsent.nonEmpty) s" (${unsent.mkString(", ")} only when the request sends that header)" else ""
      Some(s"The Signature header's headers may not include ${notAllowed.mkString(", ")}$reason.")
    }
    else None
  }

  def parseCertificate(certString: String): X509Certificate = {
    // Decode Base64 certificate
    val certBytes = Base64.getDecoder.decode(
      certString.replace("-----BEGIN CERTIFICATE-----", "")
        .replace("-----END CERTIFICATE-----", "")
        .replaceAll("\\s", "")
    )

    // Parse certificate
    val certFactory = CertificateFactory.getInstance("X.509")
    val certificate = certFactory.generateCertificate(new java.io.ByteArrayInputStream(certBytes)).asInstanceOf[X509Certificate]
    certificate
  }

  def getRegulatedEntityByCertificate(certificate: X509Certificate, callContext: Option[CallContext]): Future[List[RegulatedEntityTrait]] = {
    val issuerCN = cnPattern.findFirstMatchIn(certificate.getIssuerDN.getName)
      .map(_.group(1).trim)
      .getOrElse("CN not found")

    val serialNumber = certificate.getSerialNumber.toString
    // An entity also matches when it holds this certificate and today is within its dates
    val entityIdsWithCurrentCertificate =
      code.regulatedentities.RegulatedEntityCertificates.entityIdsWithCurrentCertificate(certificate)

    for {
      (entities, _) <- getRegulatedEntitiesNewStyle(callContext)
    } yield {
      entities.filter { entity =>
        val attrs = entity.attributes.getOrElse(Nil)

        // Extract serial number and CA name from attributes
        val serialOpt = attrs.collectFirst { case a if a.name.equalsIgnoreCase("CERTIFICATE_SERIAL_NUMBER") => a.value.trim }
        val caNameOpt = attrs.collectFirst { case a if a.name.equalsIgnoreCase("CERTIFICATE_CA_NAME") => a.value.trim }

        val serialMatches = serialOpt.contains(serialNumber)
        val caNameMatches = caNameOpt.exists(_.equalsIgnoreCase(issuerCN))

        val isMatch = serialMatches && caNameMatches

        // Log everything for debugging
        val serialLog = serialOpt.getOrElse("N/A")
        val caNameLog = caNameOpt.getOrElse("N/A")
        val allAttrsLog = attrs.map(a => s"${a.name}='${a.value}'").mkString(", ")

        if (isMatch)
          logger.debug(s"[MATCH] Entity '${entity.entityName}' (Code: ${entity.entityCode}) matches CN='$issuerCN', Serial='$serialNumber' " +
            s"(Attributes found: Serial='$serialLog', CA Name='$caNameLog', All Attributes: [$allAttrsLog])")

        isMatch || entityIdsWithCurrentCertificate.contains(entity.entityId)
      }
    }
  }

  // The refusal when no entity matched: a held but expired certificate is named as such
  def noEntityByCertificateMessage(certificate: X509Certificate): String =
    if (code.regulatedentities.RegulatedEntityCertificates.isHeldButNotCurrent(certificate))
      ErrorMessages.RegulatedEntityCertificateIsNotCurrent
    else ErrorMessages.RegulatedEntityNotFoundByCertificate


  /**
   * Verifies Signed Request. It assumes that Customers has a sored certificate.
   *
   * @param body          of the signed request
   * @param verb          GET, POST, DELETE, etc.
   * @param url           of the the signed request. For example: /berlin-group/v1.3/payments/sepa-credit-transfers
   * @param reqHeaders    All request headers of the signed request
   * @param forwardResult Propagated result of calling function
   * @return Propagated result of calling function or signing request error
   */
  def verifySignedRequest(body: Box[String], verb: String, url: String, reqHeaders: List[HTTPParam], forwardResult: (Box[User], Option[CallContext])): (Box[User], Option[CallContext]) = {
    def checkRequestIsSigned(requestHeaders: List[HTTPParam]): Boolean = {
      RequestHeadersUtil.exists(requestHeaders, RequestHeader.`TPP-Signature-Certificate`) &&
      RequestHeadersUtil.exists(requestHeaders, RequestHeader.Signature) &&
      RequestHeadersUtil.exists(requestHeaders, RequestHeader.Digest)
    }
    checkRequestIsSigned(forwardResult._2.map(_.requestHeaders).getOrElse(Nil)) match {
      case false =>
        forwardResult
      case true =>
        val requestHeaders = forwardResult._2.map(_.requestHeaders).getOrElse(Nil)
        // checkRequestIsSigned only proves the header is present, not that it holds a usable
        // certificate — an unparseable one is a 401, not a 500.
        getCertificateFromTppSignatureCertificate(requestHeaders) match {
          case Full(certificate) =>
            X509.validateCertificate(certificate) match {
              case Full(true) => // PEM certificate is ok
                val requestHeaderDigest = getHeaderValue(RequestHeader.Digest, requestHeaders)
                digestMatchesBody(requestHeaderDigest, body.getOrElse("")) match {
                  case Left(problem) => apiFailure(s"${ErrorMessages.InvalidDigestHeader}$problem", 400)(forwardResult)
                  case Right(true) => // The Digest is the hash of the body: its integrity is confirmed.
                  val signatureHeaderValue = getHeaderValue(RequestHeader.Signature, requestHeaders)
                  val publicKey = certificate.getPublicKey
                  // A Signature header that breaks a rule of IG 12.2 is a signature that does not verify.
                  def signatureInvalid(reason: String) =
                    apiFailure(s"${ErrorMessages.X509PublicKeyCannotVerify} $reason", 401)(forwardResult)
                  BerlinGroupSignatureHeaderParser.parseSignatureHeader(signatureHeaderValue) match {
                    case Left(error) => signatureInvalid(error)
                    case Right(parsed) =>
                      (signedHeadersProblem(parsed.headers, requestHeaders), jcaSignatureAlgorithm(parsed.algorithm, publicKey)) match {
                        case (Some(problem), _) => signatureInvalid(problem)
                        case (None, None) =>
                          signatureInvalid(s"The algorithm '${parsed.algorithm}' does not suit the certificate's ${publicKey.getAlgorithm} key, " +
                            s"or does not use SHA-256 or SHA-512.")
                        case (None, Some(jcaAlgorithm)) =>
                          val headers = parsed.headers.map(h =>
                            if (h.toLowerCase() == RequestHeader.Digest.toLowerCase()) {
                              s"$h: $requestHeaderDigest"
                            } else {
                              s"$h: ${getHeaderValue(h, requestHeaders)}"
                            }
                          )
                          val signingString = headers.mkString("\n")
                          val isVerified = verifySignature(signingString, parsed.signature, publicKey, jcaAlgorithm)
                          val isValidated = CertificateVerifier.validateCertificate(certificate)
                          val bypassValidation = APIUtil.getPropsAsBoolValue("bypass_tpp_signature_validation", defaultValue = false)
                          (isVerified, isValidated) match {
                            case (true, true) => forwardResult
                            case (true, false) if bypassValidation => forwardResult
                            case (true, false) => apiFailure(ErrorMessages.X509PublicKeyCannotBeValidated, 401)(forwardResult)
                            case (false, _) => apiFailure(ErrorMessages.X509PublicKeyCannotVerify, 401)(forwardResult)
                          }
                      }
                  }
                  case Right(false) => // The Digest does NOT match the body, its integrity is NOT confirmed.
                    logger.debug(s"Request header digest does not match the body: $requestHeaderDigest")
                    apiFailure(ErrorMessages.X509PublicKeyCannotVerify, 401)(forwardResult)
                }
              case Failure(msg, t, c) => (Failure(msg, t, c), forwardResult._2) // PEM certificate is not valid
              case _ => apiFailure(ErrorMessages.X509GeneralError, 401)(forwardResult) // PEM certificate cannot be validated
            }
          case Failure(msg, t, c) => (Failure(msg, t, c), forwardResult._2) // certificate header unusable
          case _ => apiFailure(ErrorMessages.X509CannotGetCertificate, 401)(forwardResult)
        }
    }
  }

  def getHeaderValue(name: String, requestHeaders: List[HTTPParam]): String = {
    RequestHeadersUtil.find(requestHeaders, name).map(_.values.mkString)
      .getOrElse(SecureRandomUtil.csprng.nextLong().toString)
  }
  /**
   * The `TPP-Signature-Certificate` header parsed into an X509 certificate, or a Failure saying why
   * it could not be.
   *
   * Returns a Box rather than throwing. Every step here consumes caller-supplied input and can fail
   * on data we do not control: the header may be absent, not base64, base64 of something that is
   * not a PEM, or a PEM that is not a certificate. Callers map the Failure to a 401; an exception
   * would surface as a 500 instead.
   *
   * In particular this must NOT use `getHeaderValue`, which substitutes a random Long for an absent
   * header. That is a serviceable "never matches" sentinel for the string comparisons it was
   * written for (Digest, Signature), but not for a value about to be Base64-decoded: a negative
   * Long renders with a leading '-', and `Base64.getDecoder` rejects it with
   * "Illegal base64 character 2d" — so a merely missing header became a 500, and only for the
   * ~half of calls where the random Long happened to be negative.
   */
  def getCertificateFromTppSignatureCertificate(requestHeaders: List[HTTPParam]): Box[X509Certificate] = {
    RequestHeadersUtil.find(requestHeaders, RequestHeader.`TPP-Signature-Certificate`)
      .map(_.values.mkString.trim)
      .filter(_.nonEmpty) match {
      case None =>
        Failure(ErrorMessages.X509CannotGetCertificate)
      case Some(headerValue) =>
        // Decode the Base64 string, then pull the PEM certificate out of whatever it decoded to.
        Helpers.tryo(new String(Base64.getDecoder.decode(headerValue), StandardCharsets.UTF_8)) match {
          case Full(decodedString) =>
            getCertificatePem(decodedString) match {
              case "" => Failure(ErrorMessages.X509CannotGetCertificate)
              case certificatePemString => Helpers.tryo(parseCertificate(certificatePemString)) ?~ ErrorMessages.X509GeneralError
            }
          case _ => Failure(ErrorMessages.X509GeneralError)
        }
    }
  }

  private def getCertificatePem(decodedString: String) = {
    // Extract the certificate portion from the decoded string
    val certStart = "-----BEGIN CERTIFICATE-----"
    val certEnd = "-----END CERTIFICATE-----"

    // Find the start and end indices of the certificate
    val startIndex = decodedString.indexOf(certStart)
    val endIndex = decodedString.indexOf(certEnd, startIndex) + certEnd.length

    if (startIndex >= 0 && endIndex >= 0) {
      // Extract and print the certificate part
      val extractedCert = decodedString.substring(startIndex, endIndex)
      logger.debug("Extracted Certificate:")
      logger.debug(extractedCert)
      extractedCert
    } else {
      logger.debug("Certificate not found in the decoded string.")
      ""
    }
  }
  private def getPrivateKeyPem(decodedString: String) = {
    // Extract the certificate portion from the decoded string
    val certStart = "-----BEGIN PRIVATE KEY-----"
    val certEnd = "-----END PRIVATE KEY-----"

    // Find the start and end indices of the certificate
    val startIndex = decodedString.indexOf(certStart)
    val endIndex = decodedString.indexOf(certEnd, startIndex) + certEnd.length

    if (startIndex >= 0 && endIndex >= 0) {
      // Extract and print the certificate part
      val extractedCert = decodedString.substring(startIndex, endIndex)
      logger.debug("|---> Extracted Private Key:")
      logger.debug(extractedCert)
      extractedCert
    } else {
      logger.debug("|---> Private Key not found in the decoded string.")
      ""
    }
  }

  def parseSignatureHeader(signatureHeader: String): Map[String, String] = {
    val regex = new Regex("""(\w+)\s*=\s*"([^"]*)"""", "key", "value")
    regex.findAllMatchIn(signatureHeader).map(m => m.group("key") -> m.group("value")).toMap
  }

  def getCurrentDate: String = {
    val sdf = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz")
    sdf.format(new Date())
  }

  def getOrCreateConsumer(requestHeaders: List[HTTPParam], forwardResult: (Box[User], Option[CallContext])): OBPReturnType[Box[User]] = {
    val tppSignatureCert: String = APIUtil.getRequestHeader(RequestHeader.`TPP-Signature-Certificate`, requestHeaders)
    if (tppSignatureCert.isEmpty) {
      Future(forwardResult)
    } else getCertificateFromTppSignatureCertificate(requestHeaders) match {
      // Header present but unusable: leave the caller's result untouched rather than throwing.
      // Consumer creation is a side effect of a signed request, not the thing being authorised —
      // verifySignedRequest is what rejects a bad certificate.
      case unusable: EmptyBox =>
        logger.debug(s"getOrCreateConsumer: unusable TPP-Signature-Certificate: $unusable")
        Future(forwardResult)
      // Dynamic consumer creation/update, when TPP-Signature-Certificate holds a real certificate
      case Full(certificate) =>
        createOrUpdateConsumerForCertificate(certificate, requestHeaders, forwardResult)
    }
  }

  // The good-certificate branch of getOrCreateConsumer, extracted so that method stays within one
  // screen and one nesting level. Looks the regulated entity up by certificate, then creates and
  // stamps a Consumer for it; ambiguity or no match leaves the caller's result as a Failure.
  private def createOrUpdateConsumerForCertificate(
    certificate: X509Certificate,
    requestHeaders: List[HTTPParam],
    forwardResult: (Box[User], Option[CallContext])
  ): OBPReturnType[Box[User]] = {
    val extractedEmail = emailPattern.findFirstMatchIn(certificate.getSubjectDN.getName).map(_.group(1))
    val extractOrganisation = organisationlPattern.findFirstMatchIn(certificate.getSubjectDN.getName).map(_.group(1))

    for {
      entities <- getRegulatedEntityByCertificate(certificate, forwardResult._2)
    } yield {
      entities match {
        case Nil =>
          (ObpApiFailure(noEntityByCertificateMessage(certificate), 401, forwardResult._2), forwardResult._2)

        case single :: Nil =>
          code.regulatedentities.RegulatedEntityStatus.refusal(single) match {
            // With regulated_entities.check_status on, only an active entity gets a Consumer
            case Some(message) =>
              (ObpApiFailure(message, 403, forwardResult._2), forwardResult._2)
            case None =>
              createConsumerForEntity(single, certificate, extractedEmail, requestHeaders, forwardResult)
          }

        case multiple =>
          val names = multiple.map(e => s"'${e.entityName}' (Code: ${e.entityCode})").mkString(", ")
          (ObpApiFailure(s"${ErrorMessages.RegulatedEntityAmbiguityByCertificate}: multiple TPPs found: $names", 401, forwardResult._2), forwardResult._2)
      }
    }
  }

  // With regulated_entities.check_status on, a call of an entity that is not active is refused
  def refuseEntityThatIsNotActive(requestHeaders: List[HTTPParam], forwardResult: (Box[User], Option[CallContext])): OBPReturnType[Box[User]] = {
    if (!code.regulatedentities.RegulatedEntityStatus.checkStatusEnabled) {
      Future(forwardResult)
    } else getCertificateFromTppSignatureCertificate(requestHeaders) match {
      case Full(certificate) =>
        for {
          entities <- getRegulatedEntityByCertificate(certificate, forwardResult._2)
        } yield {
          entities.flatMap(code.regulatedentities.RegulatedEntityStatus.refusal(_)).headOption match {
            case Some(message) =>
              (ObpApiFailure(message, 403, forwardResult._2), forwardResult._2)
            case None =>
              forwardResult
          }
        }
      case _ =>
        Future(forwardResult)
    }
  }

  // Creates or updates the Consumer of the one regulated entity the certificate matched.
  private def createConsumerForEntity(
    single: RegulatedEntityTrait,
    certificate: X509Certificate,
    extractedEmail: Option[String],
    requestHeaders: List[HTTPParam],
    forwardResult: (Box[User], Option[CallContext])
  ): (Box[User], Option[CallContext]) = {
    val idno = single.entityCode
    val entityName = Option(single.entityName)

    val consumer: Box[Consumer] = Consumers.consumers.vend.getOrCreateConsumer(
      consumerId = None,
      key = Some(Helpers.randomString(40).toLowerCase),
      secret = Some(Helpers.randomString(40).toLowerCase),
      aud = None,
      azp = Some(idno),
      iss = Some(RequestHeader.`TPP-Signature-Certificate`),
      sub = None,
      Some(true),
      name = entityName,
      appType = None,
      description = Some(s"Certificate serial number:${certificate.getSerialNumber}"),
      developerEmail = extractedEmail,
      redirectURL = None,
      createdByUserId = None,
      certificate = None,
      logoUrl = code.api.Constant.consumerDefaultLogoUrl
    )

    consumer match {
      case Full(consumer) =>
        val certificateFromHeader = getHeaderValue(RequestHeader.`TPP-Signature-Certificate`, requestHeaders)
        Consumers.consumers.vend.updateConsumer(
          id = consumer.id,
          name = entityName,
          certificate = Some(certificateFromHeader)
        ) match {
          case Full(updatedConsumer) =>
            (forwardResult._1, forwardResult._2.map(_.copy(consumer = Full(updatedConsumer))))
          // another Consumer holds this certificate, so this TPP is not let in
          case Failure(ErrorMessages.ConsumerCertificateAlreadyExists, _, _) =>
            (ObpApiFailure(ErrorMessages.ConsumerCertificateAlreadyExists, 401, forwardResult._2), forwardResult._2)
          case error =>
            logger.debug(error)
            (Failure(s"${ErrorMessages.CreateConsumerError} Regulated entity: $idno"), forwardResult._2)
        }
      case error =>
        logger.debug(error)
        (Failure(s"${ErrorMessages.CreateConsumerError} Regulated entity: $idno"), forwardResult._2)
    }
  }

  // Example Usage
  def main(args: Array[String]): Unit = {
    // Digest for request
    val body = new String(Files.readAllBytes(Paths.get("/path/to/request_body.json")), "UTF-8")
    val digest = generateDigest(body)

    // Generate UUID for X-Request-ID
    val xRequestId = UUID.randomUUID().toString

    // Get current date in RFC 7231 format
    val dateHeader = getCurrentDate


    val redirectUri = "https://tpp.example.com/redirect"
    val headers = Map(
      RequestHeader.Digest -> s"SHA-256=$digest",
      RequestHeader.`X-Request-ID` -> xRequestId,
      RequestHeader.Date -> dateHeader,
      RequestHeader.`TPP-Redirect-URI` -> redirectUri,
    )

    val signingString = createSigningString(headers)

    // Load PEM files as strings
    val certificatePath = "/path/to/certificate.pem"
    val certificateFullString = new String(Files.readAllBytes(Paths.get(certificatePath)))


    val signature = signString(signingString, P12StoreUtil.privateKeyToPEM(privateKey))

    println(s"1) Digest: $digest")
    println(s"2) ${RequestHeader.`X-Request-ID`}: $xRequestId")
    println(s"3) ${RequestHeader.Date}: $dateHeader")
    println(s"4) ${RequestHeader.`TPP-Redirect-URI`}: $redirectUri")
    val signatureHeaderValue =
      s"""keyId="SN=43A, CA=CN=MAIB Prisacaru Sergiu (Test), O=MAIB", algorithm="rsa-sha256", headers="digest x-request-id", signature="$signature""""
    println(s"5) Signature: $signatureHeaderValue")

    // Convert public certificate to Base64 for Signature-Certificate header
    val certificateBase64 = Base64.getEncoder.encodeToString(certificateFullString.getBytes(StandardCharsets.UTF_8))
    println(s"6.1) TPP-Signature-Certificate: $certificateBase64")
    val certificate2Base64 = Base64.getEncoder.encodeToString(P12StoreUtil.certificateToPEM(certificate).getBytes(StandardCharsets.UTF_8))
    println(s"6.2) TPP-Signature-Certificate 2: ${certificate2Base64}")

    val isVerified = verifySignature(signingString, signature, certificate.getPublicKey)
    println(s"Signature Verification: $isVerified")

    val parsedSignature = parseSignatureHeader(signatureHeaderValue)
    println(s"Parsed Signature Header: $parsedSignature")
  }
}

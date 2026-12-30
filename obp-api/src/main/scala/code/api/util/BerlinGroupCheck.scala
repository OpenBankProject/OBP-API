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

import code.api.berlin.group.ConstantsBG
import code.api.berlin.group.v1_3.BgSpecValidation
import code.api.{APIFailureNewStyle, RequestHeader}
import code.api.util.APIUtil.{HTTPParam, OBPReturnType, fullBoxOrException}
import code.api.util.BerlinGroupSigning.{getCertificateFromTppSignatureCertificate, getHeaderValue}
import code.metrics.MappedMetric
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.model.User
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.common.{Box, Empty, Failure}

import scala.concurrent.Future
import scala.util.Try
import com.openbankproject.commons.ExecutionContext.Implicits.global

object BerlinGroupCheck extends MdcLoggable {


  private val defaultMandatoryHeaders = "Content-Type,Date,Digest,PSU-Device-ID,PSU-Device-Name,PSU-IP-Address,Signature,TPP-Signature-Certificate,X-Request-ID"
  // Parse mandatory headers from a comma-separated string (def so tests can override via Props)
  private def berlinGroupMandatoryHeaders: List[String] = APIUtil.getPropsValue("berlin_group_mandatory_headers", defaultValue = defaultMandatoryHeaders)
    .split(",")
    .map(_.trim.toLowerCase)
    .toList.filterNot(_.isEmpty)
  private def berlinGroupMandatoryHeaderConsent: List[String] = APIUtil.getPropsValue("berlin_group_mandatory_header_consent", defaultValue = "TPP-Redirect-URI")
    .split(",")
    .map(_.trim.toLowerCase)
    .toList.filterNot(_.isEmpty)

  private val tppRedirectHeaders = List(RequestHeader.`TPP-Redirect-URI`, RequestHeader.`TPP-Nok-Redirect-URI`)

  // Default true: Consent-ID is a mandatory header of these reads in the standard. An instance whose
  // clients read accounts with a PSU's own token and no consent turns it off.
  private def requireConsentIdForAis: Boolean =
    APIUtil.getPropsAsBoolValue("berlin_group_require_consent_id_for_ais", defaultValue = true)

  /**
   * Whether the request is one of the AIS reads that NextGenPSD2 1.3.12 declares with a mandatory
   * Consent-ID header (consentId_HEADER_mandatory): the account and card-account lists, one account,
   * its balances, its transactions and, for accounts, one transaction.
   */
  private val AccountsSegment = "accounts"
  private val CardAccountsSegment = "card-accounts"

  def requiresConsentIdHeader(verb: String, url: String): Boolean = {
    val prefix = s"/${ConstantsBG.berlinGroupVersion1.urlPrefix}/${ConstantsBG.berlinGroupVersion1.apiShortVersion}/"
    val path = url.takeWhile(_ != '?').stripSuffix("/")
    val start = path.indexOf(prefix)
    verb.equalsIgnoreCase("GET") && start >= 0 && {
      path.substring(start + prefix.length).split("/").toList match {
        case kind :: rest if kind == AccountsSegment || kind == CardAccountsSegment =>
          rest match {
            case Nil | _ :: Nil => true
            case _ :: ("balances" | "transactions") :: Nil => true
            // One transaction is a read of an account only; card accounts have no such endpoint.
            case _ :: "transactions" :: _ :: Nil => kind == AccountsSegment
            case _ => false
          }
        case _ => false
      }
    }
  }

  // Default true: PSU-IP-Address is a mandatory header of these requests in the standard. An instance
  // whose clients do not send it yet can turn it off.
  private def requirePsuIpAddress: Boolean =
    APIUtil.getPropsAsBoolValue("berlin_group_require_psu_ip_address", defaultValue = true)

  private val PaymentServices = Set("payments", "bulk-payments", "periodic-payments")

  /**
   * Whether the request is one that NextGenPSD2 1.3.12 declares with a mandatory PSU-IP-Address header
   * (PSU-IP-Address_mandatory; IG 5.3.1, 6.3.1.1 and 8.1): a payment initiation, consent creation or signing
   * basket creation.
   */
  def requiresPsuIpAddressHeader(verb: String, url: String): Boolean = {
    val prefix = s"/${ConstantsBG.berlinGroupVersion1.urlPrefix}/${ConstantsBG.berlinGroupVersion1.apiShortVersion}/"
    val path = url.takeWhile(_ != '?').stripSuffix("/")
    val start = path.indexOf(prefix)
    verb.equalsIgnoreCase("POST") && start >= 0 && {
      path.substring(start + prefix.length).split("/").toList match {
        case "consents" :: Nil => true
        case "signing-baskets" :: Nil => true
        case service :: _ :: Nil => PaymentServices.contains(service)
        case _ => false
      }
    }
  }

  def hasUnwantedConsentIdHeaderForBGEndpoint(path: String, reqHeaders: List[HTTPParam]): Boolean = {
    val hasConsentIdId = RequestHeadersUtil.find(reqHeaders, RequestHeader.`Consent-ID`).flatMap(_.values.headOption).isDefined

    val parts = path.stripPrefix("/").stripSuffix("/").split("/").toList
    val doesNotRequireConsentId = parts.reverse match {
      case "consents" :: restOfThePath => true
      case consentId :: "consents" :: restOfThePath => true
      case "status" :: consentId :: "consents" :: restOfThePath => true
      case "authorisations" :: consentId :: "consents" :: restOfThePath => true
      case authorisationId :: "authorisations" :: consentId :: "consents" :: restOfThePath => true
      case _ => false
    }
    doesNotRequireConsentId && hasConsentIdId && path.contains(ConstantsBG.berlinGroupVersion1.urlPrefix)
  }

  /**
   * How far the Date header may be from the server's clock, in seconds; 0, the default, turns the check off.
   * The Date is part of what the TPP signs, so a window is what stops a captured signed request being
   * replayed later. Off unless configured, so a deployment whose TPPs send a skewed clock keeps working
   * after an upgrade until it chooses a window.
   */
  private def dateHeaderMaxSkewSeconds: Long =
    APIUtil.getPropsAsLongValue("berlin_group_date_header_max_skew_seconds", 0L)

  private def dateHeaderOutsideSkew(dateHeader: String): Boolean = {
    val maxSkew = dateHeaderMaxSkewSeconds
    maxSkew > 0 && scala.util.Try {
      val sent = java.time.ZonedDateTime.parse(dateHeader, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant
      math.abs(java.time.Duration.between(sent, java.time.Instant.now()).getSeconds) > maxSkew
    }.getOrElse(false)
  }

  private def validateHeaders(
                               verb: String,
                               url: String,
                               reqHeaders: List[HTTPParam],
                               forwardResult: (Box[User], Option[CallContext])
                             ): (Box[User], Option[CallContext]) = {

    val maybeRequestId: Option[String] = RequestHeadersUtil.find(reqHeaders, RequestHeader.`X-Request-ID`).flatMap(_.values.headOption)

    val missingHeaders: List[String] = {
      // The path decides, not the raw url: "/consents?x=1" is still the consent-creation endpoint.
      if (url.contains(ConstantsBG.berlinGroupVersion1.urlPrefix) && url.takeWhile(_ != '?').stripSuffix("/").endsWith("/consents"))
        (berlinGroupMandatoryHeaders ++ berlinGroupMandatoryHeaderConsent).filterNot(RequestHeadersUtil.exists(reqHeaders, _))
      else
        berlinGroupMandatoryHeaders.filterNot(RequestHeadersUtil.exists(reqHeaders, _))
    } ++ {
      val consentIdMissing = requireConsentIdForAis && requiresConsentIdHeader(verb, url) &&
        RequestHeadersUtil.find(reqHeaders, RequestHeader.`Consent-ID`).flatMap(_.values.headOption).forall(_.trim.isEmpty)
      if (consentIdMissing) List(RequestHeader.`Consent-ID`) else Nil
    } ++ {
      val psuIpAddressMissing = requirePsuIpAddress && requiresPsuIpAddressHeader(verb, url) &&
        RequestHeadersUtil.find(reqHeaders, RequestHeader.`PSU-IP-Address`).flatMap(_.values.headOption).forall(_.trim.isEmpty) &&
        !berlinGroupMandatoryHeaders.contains(RequestHeader.`PSU-IP-Address`.toLowerCase) // otherwise it is reported already
      if (psuIpAddressMissing) List(RequestHeader.`PSU-IP-Address`) else Nil
    } ++ {
      // A signed request carries the Digest it signs (IG 1.3.12, 12.1): a Signature without one is
      // malformed, not an unsigned request.
      val digestMissing = RequestHeadersUtil.exists(reqHeaders, RequestHeader.Signature) &&
        !RequestHeadersUtil.exists(reqHeaders, RequestHeader.Digest) &&
        !berlinGroupMandatoryHeaders.contains(RequestHeader.Digest.toLowerCase) // otherwise it is reported already
      if (digestMissing) List(RequestHeader.Digest) else Nil
    }

    val resultWithWrongDateHeaderCheck: Option[(Box[User], Option[CallContext])] = {
      val date: Option[String] = RequestHeadersUtil.find(reqHeaders, RequestHeader.Date).flatMap(_.values.headOption)
      val problem: Option[String] = date.flatMap { value =>
        if (!DateTimeUtil.isValidRfc7231Date(value)) Some(ErrorMessages.NotValidRfc7231Date)
        else if (dateHeaderOutsideSkew(value)) Some(s"${ErrorMessages.DateHeaderOutsideAllowedSkew}It may differ by at most ${dateHeaderMaxSkewSeconds} seconds.")
        else None
      }
      problem.map { message =>
        (
          fullBoxOrException(
            Empty ~> APIFailureNewStyle(message, 400, forwardResult._2.map(_.toLight))
          ),
          forwardResult._2
        )
      }
    }

    val resultWithMissingHeaderCheck: Option[(Box[User], Option[CallContext])] =
      if (missingHeaders.nonEmpty) {
        val message = if (missingHeaders.size == 1)
          ErrorMessages.MissingMandatoryBerlinGroupHeaders.replace("headers", "header")
        else
          ErrorMessages.MissingMandatoryBerlinGroupHeaders

        Some(
          (
            fullBoxOrException(
              Empty ~> APIFailureNewStyle(s"$message(${missingHeaders.mkString(", ")})", 400, forwardResult._2.map(_.toLight))
            ),
            forwardResult._2
          )
        )
      } else None

    val resultWithInvalidRequestIdCheck: Option[(Box[User], Option[CallContext])] =
      if (maybeRequestId.exists(id => !APIUtil.checkIfStringIsUUID(id))) {
        Some(
          (
            fullBoxOrException(
              Empty ~> APIFailureNewStyle(s"${ErrorMessages.InvalidUuidValue} (${RequestHeader.`X-Request-ID`})", 400, forwardResult._2.map(_.toLight))
            ),
            forwardResult._2
          )
        )
      } else None

    val resultWithRequestIdUsedTwiceCheck: Option[(Box[User], Option[CallContext])] = {
      // An X-Request-ID that once created a resource is spent, whatever the verb of the request that
      // presents it again: a GET, PUT or DELETE replaying it is refused just like a second POST. The
      // lookup goes through the index on the metric table's correlationid column.
      val alreadyUsed = maybeRequestId match {
        case Some(id) =>
          MappedMetric.existsCreatedWithCorrelationId(id)
        case None =>
          false
      }
      if (alreadyUsed) {
        Some(
          (
            fullBoxOrException(
              Empty ~> APIFailureNewStyle(s"${ErrorMessages.InvalidRequestIdValueAlreadyUsed}(${RequestHeader.`X-Request-ID`})", 400, forwardResult._2.map(_.toLight))
            ),
            forwardResult._2
          )
        )
      } else None
    }


    // === TPP redirect URIs ===
    // The PSU's browser is sent to these after authorisation, so they must meet the same redirect URL
    // rules as a Consumer's redirect URL: a javascript: or plain-http public target is refused here.
    val resultWithInvalidTppRedirectUriCheck: Option[(Box[User], Option[CallContext])] =
      tppRedirectHeaders.iterator.flatMap { headerName =>
        RequestHeadersUtil.find(reqHeaders, headerName).flatMap(_.values.headOption).flatMap { value =>
          RedirectUrlValidation.problemWith(value.trim).map(problem => s"${ErrorMessages.InvalidRedirectUrl}$headerName '$value': $problem")
        }
      }.toList.headOption.map { message =>
        (fullBoxOrException(Empty ~> APIFailureNewStyle(message, 400, forwardResult._2.map(_.toLight))), forwardResult._2)
      }

    // === Signature Header Parsing ===
    val resultWithInvalidSignatureHeaderCheck: Option[(Box[User], Option[CallContext])] = {
      val maybeSignature: Option[String] = RequestHeadersUtil.find(reqHeaders, RequestHeader.Signature).flatMap(_.values.headOption)
      maybeSignature.flatMap { header =>
        BerlinGroupSignatureHeaderParser.parseSignatureHeader(header) match {
          case Right(parsed) =>
            logger.debug(s"Parsed Signature Header:")
            logger.debug(s"  SN: ${parsed.keyId.sn}")
            logger.debug(s"  CA: ${parsed.keyId.ca}")
            logger.debug(s"  CN: ${parsed.keyId.cn}")
            logger.debug(s"  O:  ${parsed.keyId.o}")
            logger.debug(s"  Headers: ${parsed.headers.mkString(", ")}")
            logger.debug(s"  Algorithm: ${parsed.algorithm}")
            logger.debug(s"  Signature: ${parsed.signature}")

            // A Signature header without a usable TPP-Signature-Certificate cannot have its keyId.SN
            // checked against anything, so it is an invalid signature header (400) — not a 500.
            val certSerialNumber = getCertificateFromTppSignatureCertificate(reqHeaders).map(_.getSerialNumber)

            logger.debug(s"Certificate serial number (decimal): ${certSerialNumber.map(_.toString)}")
            logger.debug(s"Certificate serial number (hex): ${certSerialNumber.map(sn => sn.toString(16).toUpperCase)}")

            val snMatches = certSerialNumber
              .map(BerlinGroupSignatureHeaderParser.doesSerialNumberMatch(parsed.keyId.sn, _))
              .getOrElse(false)

            if (!snMatches) {
              logger.debug(s"Serial number mismatch (or no usable certificate). Parsed SN: ${parsed.keyId.sn}, Certificate decimal: ${certSerialNumber.map(_.toString)}, Certificate hex: ${certSerialNumber.map(sn => sn.toString(16).toUpperCase)}")
              Some(
                (
                  fullBoxOrException(
                    Empty ~> APIFailureNewStyle(
                      s"${ErrorMessages.InvalidSignatureHeader} keyId.SN does not match the serial number from certificate",
                      400,
                      forwardResult._2.map(_.toLight)
                    )
                  ),
                  forwardResult._2
                )
              )
            } else {
              None // All good
            }

          case Left(error) =>
            Some(
              (
                fullBoxOrException(
                  Empty ~> APIFailureNewStyle(
                    s"${ErrorMessages.InvalidSignatureHeader} $error",
                    400,
                    forwardResult._2.map(_.toLight)
                  )
                ),
                forwardResult._2
              )
            )
        }
      }
    }

    // Chain validation steps
    resultWithMissingHeaderCheck
      .orElse(resultWithWrongDateHeaderCheck)
      .orElse(resultWithInvalidRequestIdCheck)
      .orElse(resultWithRequestIdUsedTwiceCheck)
      .orElse(resultWithInvalidTppRedirectUriCheck)
      .orElse(resultWithInvalidSignatureHeaderCheck)
      .getOrElse(forwardResult)
  }

  /**
   * Whether the PSU was behind this request, which is what `frequencyPerDay` counts: it is "the
   * requested maximum frequency for an access without PSU involvement per day".
   *
   * NextGenPSD2 settles the question with one header. On every AIS read and consent-management call,
   * `PSU-IP-Address` "shall be contained if and only if this request was actively initiated by the
   * PSU" (psd2-api v1.3, parameter `PSU-IP-Address_conditionalForAis`). Omitting it is therefore the
   * TPP's declaration that no PSU is involved, and that is the case the daily limit governs.
   *
   * This used to be read the other way round: only a request carrying a sentinel value counted, so a
   * TPP that simply sent nothing — the very shape the spec reserves for unattended access — was never
   * counted at all, and each TPP decided whether its own daily limit applied to it.
   *
   * The two sentinels are still honoured, for a TPP that sends the header unconditionally and marks
   * the no-PSU case in the value rather than by omission.
   */
  def isTppRequestsWithoutPsuInvolvement(requestHeaders: List[HTTPParam]): Boolean = {
    def valueOf(name: String): Option[String] =
      RequestHeadersUtil.find(requestHeaders, name).map(_.values.mkString.trim).filter(_.nonEmpty)

    val psuIpAddress = valueOf(RequestHeader.`PSU-IP-Address`)
    val markedAsUnattended = psuIpAddress.contains("0.0.0.0") ||
      valueOf(RequestHeader.`PSU-Device-ID`).contains("no-psu-involved") ||
      valueOf(RequestHeader.`PSU-Device-Name`).contains("no-psu-involved")

    val withoutPsu = psuIpAddress.isEmpty || markedAsUnattended
    logger.debug(s"isTppRequestsWithoutPsuInvolvement: $withoutPsu (PSU-IP-Address: $psuIpAddress)")
    withoutPsu
  }

  /**
   * Whether the request is one the ASPSP's SCA front end makes while a PSU authorises: starting or
   * updating the authorisation of a consent, a payment or a signing basket (a POST to
   * .../{resourceId}/authorisations or a PUT to .../{resourceId}/authorisations/{authorisationId}), or
   * reading or cancelling the payment being authorised (a GET or DELETE of
   * {payment-service}/{payment-product}/{paymentId}), which the front end shows to the PSU and lets them refuse.
   */
  def isScaFrontEndRequest(verb: String, url: String): Boolean = {
    val prefix = s"/${ConstantsBG.berlinGroupVersion1.urlPrefix}/${ConstantsBG.berlinGroupVersion1.apiShortVersion}/"
    val path = url.takeWhile(_ != '?').stripSuffix("/")
    val start = path.indexOf(prefix)
    def authorisation(rest: List[String]): Boolean = rest match {
      case Nil => verb.equalsIgnoreCase("POST")
      case _ :: Nil => verb.equalsIgnoreCase("PUT")
      case _ => false
    }
    start >= 0 && {
      path.substring(start + prefix.length).split("/").toList match {
        case ("consents" | "signing-baskets") :: _ :: "authorisations" :: rest => authorisation(rest)
        case service :: _ :: _ :: "authorisations" :: rest if PaymentServices.contains(service) => authorisation(rest)
        case service :: _ :: _ :: Nil if PaymentServices.contains(service) =>
          verb.equalsIgnoreCase("GET") || verb.equalsIgnoreCase("DELETE")
        case _ => false
      }
    }
  }

  /**
   * Whether the request comes from the ASPSP's own SCA front end, declared in sca_front_end_consumer_ids,
   * with a signed-in PSU, and is one of the calls in isScaFrontEndRequest. Under the Redirect approach
   * the PSU authorises at the ASPSP, so these calls come from the ASPSP's front end and not from a TPP.
   * The front end holds no TPP certificate and is not the party the TPP headers and the request
   * signature identify, so those checks are not applied to it. Whether the PSU may address the consent
   * or the payment is still decided by the endpoint. Every other request from that Consumer, and every
   * request without a signed-in user, is checked as usual.
   *
   * A request that presents a consent (Consent-ID or Consent-JWT) is never a front-end call. Under a
   * consent OBP-API takes the Consumer from the certificate or Consumer-Key header and the user from
   * the consent, so the Consumer is only what the caller says it is until the signature proves it.
   * The front end acts in the PSU's own session and presents no consent.
   */
  def isScaFrontEndCall(verb: String, url: String, reqHeaders: List[HTTPParam], forwardResult: (Box[User], Option[CallContext])): Boolean = {
    val consumer = forwardResult._2.flatMap(_.consumer.toOption)
    // A signed-in PSU: a person, not the client identity a client-credentials token leaves on the call.
    forwardResult._1.toOption.exists(user => !Consent.isConsumersOwnUser(user, consumer)) &&
      !presentsAConsent(reqHeaders) &&
      isScaFrontEndRequest(verb, url) &&
      Consent.isScaFrontEnd(consumer.map(_.consumerId))
  }

  /**
   * Whether the header checks of [[validate]] refuse this Berlin Group request.
   *
   * Authentication runs before those checks, and it is there that a consent's daily allowance is
   * spent (ConsentUtil). A request they refuse is answered 400 and never served, so it must not
   * spend an access: with the default mandatory headers, which include PSU-IP-Address, every read
   * that leaves it out would otherwise use up the allowance without reaching the account.
   */
  def refusedByHeaderChecks(verb: String, url: String, reqHeaders: List[HTTPParam]): Boolean =
    url.contains(ConstantsBG.berlinGroupVersion1.urlPrefix) &&
      // validateHeaders reports a refusal by throwing it (fullBoxOrException).
      Try(validateHeaders(verb, url, reqHeaders, (Empty, None))).isFailure

  /**
   * Whether the signature check of [[validate]] refuses this Berlin Group request. Like the header
   * checks it runs after authentication, so a request it refuses must not spend a consent access.
   */
  def refusedBySignatureCheck(callContext: CallContext): Boolean =
    callContext.url.contains(ConstantsBG.berlinGroupVersion1.urlPrefix) &&
      // a refusal is returned as a failure or thrown
      Try(BerlinGroupSigning.verifySignedRequest(callContext.httpBody, callContext.verb, callContext.url,
        callContext.requestHeaders, (Empty, Some(callContext)))._1).toOption.forall(_.isInstanceOf[Failure])

  /** Whether any Consent-ID, Consent-Id or Consent-JWT header is present, whatever its value. */
  private def presentsAConsent(reqHeaders: List[HTTPParam]): Boolean =
    Seq(RequestHeader.`Consent-ID`, RequestHeader.`Consent-JWT`).exists(RequestHeadersUtil.find(reqHeaders, _).isDefined)

  def validate(body: Box[String], verb: String, url: String, reqHeaders: List[HTTPParam], forwardResult: (Box[User], Option[CallContext])): OBPReturnType[Box[User]] = {
    if (url.contains(ConstantsBG.berlinGroupVersion1.urlPrefix) && isScaFrontEndCall(verb, url, reqHeaders, forwardResult)) {
      // The URL is left out: it carries the consent id or the payment id.
      logger.debug(s"Berlin Group TPP header and signature checks skipped for a $verb call from the SCA front end")
      Future(forwardResult)
    } else if(url.contains(ConstantsBG.berlinGroupVersion1.urlPrefix)) {
      validateHeaders(verb, url, reqHeaders, forwardResult) match {
        case (user, _) if user.isDefined || user == Empty => // All good. Chain another check
          // Verify signed request (Berlin Group)
          BerlinGroupSigning.verifySignedRequest(body, verb, url, reqHeaders, forwardResult) match {
            case (user, cc) if (user.isDefined || user == Empty) && cc.exists(_.consumer.isEmpty) => // There is no Consumer in the database
              // Create Consumer on the fly on a first usage of RequestHeader.`TPP-Signature-Certificate`
              logger.info(s"Start BerlinGroupSigning.getOrCreateConsumer")
              BerlinGroupSigning.getOrCreateConsumer(reqHeaders, forwardResult)
            // A TPP that already has a Consumer has its entity's status checked on every call
            case verified @ (user, _) if user.isDefined || user == Empty =>
              BerlinGroupSigning.refuseEntityThatIsNotActive(reqHeaders, verified)
            case forwardError => // Forward error case
              Future(forwardError)
          }
        case forwardError => // Forward error case
          Future(forwardError)
      }
    } else {
      Future(forwardResult)
    }
  }

}

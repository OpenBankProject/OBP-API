/**
Open Bank Project - API
Copyright (C) 2011-2019, TESOBE GmbH.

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
package code.api

import code.api.util.ErrorMessages._
import code.api.util._
import code.consumer.Consumers
import code.consumer.Consumers.consumers
import code.loginattempts.LoginAttempt
import code.model.{AppType, Consumer}
import code.model.dataAccess.AuthUser
import code.scope.Scope
import code.users.Users
import code.util.Helper.MdcLoggable
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.openid.connect.sdk.claims.IDTokenClaimsSet
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model.User
import net.liftweb.common.Box.tryo
import net.liftweb.common._
import net.liftweb.mapper.By
import net.liftweb.util.Helpers
import org.apache.commons.lang3.StringUtils

import java.net.URI
import scala.concurrent.Future
import scala.jdk.CollectionConverters._

/**
* This object provides the API calls necessary to third party applications
* so they could authenticate their users.
*/

// OAuth2Login is a Bearer-token validator (Google / Yahoo / Azure / Keycloak / OBPOIDC)
// consumed by `APIUtil.getUserFuture` and `OBPRestHelper.OAuth2.getUser`. It has no
// HTTP routes of its own — the legacy `extends RestHelper` mixin was vestigial.
object OAuth2Login extends MdcLoggable {

  private def getValueOfOAuh2HeaderField(sc: CallContext) = {
    val valueOfAuthReqHeaderField = sc.authReqHeaderField.getOrElse("")
      .replaceAll("Authorization:", "")
      .replaceAll("Bearer", "")
      .trim()
    valueOfAuthReqHeaderField
  }

  /*
    Method for Old Style Endpoints
   */
  def getUser(cc: CallContext): (Box[User], Option[CallContext]) = {
    APIUtil.getPropsAsBoolValue("allow_oauth2_login", true) match {
      case true =>
        val value = getValueOfOAuh2HeaderField(cc)
        if (Google.isIssuer(value)) {
          Google.applyIdTokenRules(value, cc)
        } else if (Yahoo.isIssuer(value)) {
          Yahoo.applyIdTokenRules(value, cc)
        } else if (Azure.isIssuer(value)) {
          Azure.applyIdTokenRules(value, cc)
        } else if (Keycloak.isIssuer(value)) {
          Keycloak.applyRules(value, cc)
        } else if (UnknownProvider.isIssuer(value)) {
          UnknownProvider.applyRules(value, cc)
        } else {
          (Failure(Oauth2IsNotRecognized), Some(cc))
        }
      case false =>
        (Failure(Oauth2IsNotAllowed), Some(cc))
    }
  }
  /*
    Method for New Style Endpoints
   */
  def getUserFuture(cc: CallContext): Future[(Box[User], Option[CallContext])] = {
    APIUtil.getPropsAsBoolValue("allow_oauth2_login", true) match {
      case true =>
        val value = getValueOfOAuh2HeaderField(cc)
        if (Google.isIssuer(value)) {
          Google.applyIdTokenRulesFuture(value, cc)
        } else if (Yahoo.isIssuer(value)) {
          Yahoo.applyIdTokenRulesFuture(value, cc)
        } else if (Azure.isIssuer(value)) {
          Azure.applyIdTokenRulesFuture(value, cc)
        } else if (OBPOIDC.isIssuer(value)) {
          logger.debug("getUserFuture says: I will call OBPOIDC.applyIdTokenRulesFuture")
          OBPOIDC.applyIdTokenRulesFuture(value, cc)
        } else if (Keycloak.isIssuer(value)) {
          Keycloak.applyRulesFuture(value, cc)
        } else if (UnknownProvider.isIssuer(value)) {
          UnknownProvider.applyRulesFuture(value, cc)
        } else {
          Future(Failure(Oauth2IsNotRecognized), Some(cc))
        }
      case false =>
        Future((Failure(Oauth2IsNotAllowed), Some(cc)))
    }
  }

  /**
    * The Consumer behind the client-credentials token in the Authorization header, or why there is none.
    * Only the providers that issue access tokens to applications are asked, in the order getUserFuture
    * asks them. See OAuth2Util.consumerOfClientToken.
    */
  def consumerOfClientCredentialsToken(cc: CallContext): Box[Consumer] =
    if (!APIUtil.getPropsAsBoolValue("allow_oauth2_login", true)) Failure(Oauth2IsNotAllowed)
    else {
      val token = getValueOfOAuh2HeaderField(cc)
      if (OBPOIDC.isIssuer(token)) OBPOIDC.consumerOfClientToken(token, cc)
      else if (Keycloak.isIssuer(token)) Keycloak.consumerOfClientToken(token, cc)
      else if (UnknownProvider.isIssuer(token)) UnknownProvider.consumerOfClientToken(token, cc)
      else Failure(Oauth2IsNotRecognized)
    }

  /**
    * Surface insecure-but-working OAuth2 configuration at startup. Called from Boot.
    * Public identity providers (Google/Yahoo/Microsoft) issue tokens to any registered
    * application, so accepting their tokens without an audience allowlist means any
    * such token authenticates against this instance.
    */
  def logConfigWarnings(): Unit = {
    Google.warnAboutProviderTokenConfig(Google.google)
    Yahoo.warnAboutProviderTokenConfig(Yahoo.yahoo)
    Azure.warnAboutProviderTokenConfig(Azure.microsoft)
  }


  trait OAuth2Util {

    def wellKnownOpenidConfiguration: URI

    def urlOfJwkSets: Box[String] = Constant.oauth2JwkSetUrl

    /**
      * Name of the props key holding the comma-separated list of allowed audiences
      * (OAuth2 client IDs) for this identity provider. None = no audience restriction.
      *
      * Public providers (e.g. Google) issue tokens to any registered application, so
      * signature+issuer+expiry alone only proves "Google signed this for someone" —
      * the aud claim is what binds the token to OUR application. Operator-controlled
      * issuers (Keycloak, OBP-OIDC) don't override this because only their own
      * applications can obtain tokens in the first place.
      */
    protected def allowedAudiencesPropsName: Option[String] = None

    /**
      * Name under which this provider appears in the oauth2.oidc_provider props -
      * the list the ecosystem apps (API Explorer/Manager, Portal) read via the
      * /well-known endpoint to offer login options. None = not subject to
      * enablement enforcement (operator-controlled issuers like Keycloak/OBP-OIDC,
      * whose tokens can only be obtained through the operator's own applications).
      */
    protected def oidcProviderName: Option[String] = None

    /**
      * Enforce oauth2.oidc_provider as the registry of enabled public identity
      * providers: when the props is set, id_tokens from public providers not
      * listed there are rejected even if their JWKS URL is configured (a leftover
      * JWKS URL in oauth2.jwk_set.url no longer enables token acceptance on its own).
      *
      * Backward compatible: props missing = no restriction; empty string = all
      * providers enabled (mirrors the /well-known "show all" semantics).
      */
    protected def validateProviderEnabled: Box[Unit] =
      oidcProviderName match {
        case None => Full(())
        case Some(providerName) =>
          APIUtil.getPropsValue("oauth2.oidc_provider").toOption.map(_.trim) match {
            case None => Full(()) // props missing = no restriction (backward compatible)
            case Some("") => Full(()) // empty string = all available providers are enabled
            case Some(value) =>
              if (value.split(",").map(_.trim.toLowerCase).contains(providerName)) Full(())
              else Failure(Oauth2ProviderNotEnabled)
          }
      }

    /**
      * Check the token's aud claim against the provider's allowed-audiences props.
      * Props absent or empty = allow (backward compatible). A multi-valued aud is
      * accepted if ANY value is in the allowed set. Matching is case-sensitive
      * (OAuth2 client IDs are case-sensitive).
      */
    protected def validateAudience(token: String): Box[Unit] =
      allowedAudiencesPropsName
        .flatMap(APIUtil.getPropsValue(_).toOption)
        .map(_.split(",").map(_.trim).filter(_.nonEmpty).toSet)
        .filter(_.nonEmpty) match {
          case None => Full(())
          case Some(allowed) =>
            val audiences = JwtUtil.getAudience(token)
            if (audiences.exists(allowed.contains)) Full(())
            else {
              logger.warn(s"validateAudience - rejected token: aud $audiences not in allowed audiences (${allowedAudiencesPropsName.getOrElse("")})")
              Failure(Oauth2TokenAudienceNotAllowed)
            }
        }

    /**
      * Warn at startup about inconsistent or insecure provider configuration.
      * Called from Boot via OAuth2Login.logConfigWarnings() — provider objects
      * initialize lazily, so a warning in the object body would only appear on
      * the first request instead of at startup.
      *
      * Two cases for a provider whose JWKS URL is configured in oauth2.jwk_set.url:
      * - provider disabled by oauth2.oidc_provider: its tokens are rejected
      *   (OBP-20218), so the JWKS URL is a leftover — surface the inconsistency.
      * - provider enabled but no audience allowlist: id_tokens minted for ANY
      *   application registered with this public provider would authenticate here.
      */
    def warnAboutProviderTokenConfig(identityProvider: String): Unit =
      allowedAudiencesPropsName.foreach { propsName =>
        val jwksConfigured = Constant.oauth2JwkSetUrl.toList.flatMap(_.split(","))
          .exists(_.toLowerCase.contains(identityProvider))
        if (jwksConfigured) {
          if (validateProviderEnabled.isEmpty) {
            logger.warn(s"oauth2.jwk_set.url contains a $identityProvider JWKS URL but $identityProvider is not listed " +
              s"in oauth2.oidc_provider: $identityProvider tokens will be rejected (OBP-20218). " +
              s"Remove the JWKS URL, or add $identityProvider to oauth2.oidc_provider to enable it.")
          } else if (APIUtil.getPropsValue(propsName).toOption.forall(_.trim.isEmpty)) {
            logger.warn(s"$identityProvider token validation is enabled (oauth2.jwk_set.url contains a $identityProvider JWKS URL) " +
              s"but $propsName is not set: id_tokens issued to ANY $identityProvider OAuth client " +
              s"will be accepted. Set $propsName to your client ID(s) on shared instances.")
          }
        }
      }

    /**
      * Get all JWKS URLs from configuration.
      * This is a helper method for trying multiple JWKS URLs when validating tokens.
      * We need more than one JWKS URL if we have multiple OIDC providers configured etc.
      * @return List of all configured JWKS URLs
      */
    protected def getAllJwksUrls: List[String] = {
      val url: List[String] = Constant.oauth2JwkSetUrl.toList
      url.flatMap(_.split(",").toList).map(_.trim).filter(_.nonEmpty)
    }

    /**
      * Try to validate a JWT token with multiple JWKS URLs.
      * This is a generic retry mechanism that works for both ID tokens and access tokens.
      *
      * @param token The JWT token to validate
      * @param tokenType Description of token type for logging (e.g., "ID token", "access token")
      * @param validateFunc Function that validates token against a JWKS URL
      * @tparam T The type of claims returned (IDTokenClaimsSet or JWTClaimsSet)
      * @return Boxed claims or failure
      */
    protected def tryValidateWithAllJwksUrls[T](
      token: String,
      tokenType: String,
      validateFunc: (String, String) => Box[T]
    ): Box[T] = {
      logger.debug(s"tryValidateWithAllJwksUrls - attempting to validate $tokenType")

      // Extract issuer for better error reporting
      val actualIssuer = JwtUtil.getIssuer(token).getOrElse("NO_ISSUER_CLAIM")
      logger.debug(s"tryValidateWithAllJwksUrls - JWT issuer claim: '$actualIssuer'")

      // Get all JWKS URLs
      val allJwksUrls = getAllJwksUrls

      if (allJwksUrls.isEmpty) {
        logger.debug(s"tryValidateWithAllJwksUrls - No JWKS URLs configured")
        return Failure(Oauth2ThereIsNoUrlOfJwkSet)
      }

      logger.debug(s"tryValidateWithAllJwksUrls - Will try ${allJwksUrls.size} JWKS URL(s): $allJwksUrls")

      // Try each JWKS URL until one succeeds
      val results = allJwksUrls.map { url =>
        logger.debug(s"tryValidateWithAllJwksUrls - Trying JWKS URL: '$url'")
        val result = validateFunc(token, url)
        result match {
          case Full(_) =>
            logger.debug(s"tryValidateWithAllJwksUrls - SUCCESS with JWKS URL: '$url'")
          case Failure(msg, _, _) =>
            logger.debug(s"tryValidateWithAllJwksUrls - FAILED with JWKS URL: '$url', reason: $msg")
          case _ =>
            logger.debug(s"tryValidateWithAllJwksUrls - FAILED with JWKS URL: '$url'")
        }
        result
      }

      // Return the first successful result, or the last failure
      results.find(_.isDefined).getOrElse {
        logger.debug(s"tryValidateWithAllJwksUrls - All ${allJwksUrls.size} JWKS URL(s) failed for issuer: '$actualIssuer'")
        logger.debug(s"tryValidateWithAllJwksUrls - Tried URLs: $allJwksUrls")
        results.lastOption.getOrElse(Failure(Oauth2ThereIsNoUrlOfJwkSet))
      }
    }

    def checkUrlOfJwkSets(identityProvider: String) = {
      val url: List[String] = Constant.oauth2JwkSetUrl.toList
      val jwksUris: List[String] = url.map(_.toLowerCase()).map(_.split(",").toList).flatten

      logger.debug(s"checkUrlOfJwkSets - identityProvider: '$identityProvider'")
      logger.debug(s"checkUrlOfJwkSets - oauth2.jwk_set.url raw value: '${Constant.oauth2JwkSetUrl}'")
      logger.debug(s"checkUrlOfJwkSets - parsed jwksUris: $jwksUris")

      // Enhanced matching for both URL-based and semantic identifiers
      val identityProviderLower = identityProvider.toLowerCase()
      val jwksUri = jwksUris.filter(_.contains(identityProviderLower))

      logger.debug(s"checkUrlOfJwkSets - identityProviderLower: '$identityProviderLower'")
      logger.debug(s"checkUrlOfJwkSets - filtered jwksUri: $jwksUri")

      jwksUri match {
        case x :: _ =>
          logger.debug(s"checkUrlOfJwkSets - SUCCESS: Found matching JWKS URI: '$x'")
          Full(x)
        case Nil =>
          logger.debug(s"checkUrlOfJwkSets - FAILURE: Cannot match issuer '$identityProvider' with any JWKS URI")
          logger.debug(s"checkUrlOfJwkSets - Expected issuer pattern: '$identityProvider' (case-insensitive contains match)")
          logger.debug(s"checkUrlOfJwkSets - Available JWKS URIs: $jwksUris")
          logger.debug(s"checkUrlOfJwkSets - Identity provider (lowercase): '$identityProviderLower'")
          logger.debug(s"checkUrlOfJwkSets - Matching logic: Looking for JWKS URIs containing '$identityProviderLower'")
          Failure(Oauth2CannotMatchIssuerAndJwksUriException)
      }
    }

    def checkUrlOfJwkSetsWithToken(identityProvider: String, jwtToken: String) = {
      val actualIssuer = JwtUtil.getIssuer(jwtToken).getOrElse("NO_ISSUER_CLAIM")
      val url: List[String] = Constant.oauth2JwkSetUrl.toList
      val jwksUris: List[String] = url.map(_.toLowerCase()).map(_.split(",").toList).flatten

      logger.debug(s"checkUrlOfJwkSetsWithToken - Expected identity provider: '$identityProvider'")
      logger.debug(s"checkUrlOfJwkSetsWithToken - Actual JWT issuer claim: '$actualIssuer'")
      logger.debug(s"checkUrlOfJwkSetsWithToken - oauth2.jwk_set.url raw value: '${Constant.oauth2JwkSetUrl}'")
      logger.debug(s"checkUrlOfJwkSetsWithToken - parsed jwksUris: $jwksUris")

      // Enhanced matching for both URL-based and semantic identifiers
      val identityProviderLower = identityProvider.toLowerCase()
      val jwksUri = jwksUris.filter(_.contains(identityProviderLower))

      logger.debug(s"checkUrlOfJwkSetsWithToken - identityProviderLower: '$identityProviderLower'")
      logger.debug(s"checkUrlOfJwkSetsWithToken - filtered jwksUri: $jwksUri")

      jwksUri match {
        case x :: _ =>
          logger.debug(s"checkUrlOfJwkSetsWithToken - SUCCESS: Found matching JWKS URI: '$x'")
          Full(x)
        case Nil =>
          logger.debug(s"checkUrlOfJwkSetsWithToken - FAILURE: Cannot match issuer with any JWKS URI")
          logger.debug(s"checkUrlOfJwkSetsWithToken - Expected identity provider: '$identityProvider'")
          logger.debug(s"checkUrlOfJwkSetsWithToken - Actual JWT issuer claim: '$actualIssuer'")
          logger.debug(s"checkUrlOfJwkSetsWithToken - Available JWKS URIs: $jwksUris")
          logger.debug(s"checkUrlOfJwkSetsWithToken - Expected pattern (lowercase): '$identityProviderLower'")
          logger.debug(s"checkUrlOfJwkSetsWithToken - Matching logic: Looking for JWKS URIs containing '$identityProviderLower'")
          logger.debug(s"checkUrlOfJwkSetsWithToken - TROUBLESHOOTING:")
          logger.debug(s"checkUrlOfJwkSetsWithToken - 1. Verify oauth2.jwk_set.url contains URL matching '$identityProvider'")
          logger.debug(s"checkUrlOfJwkSetsWithToken - 2. Check if JWT issuer '$actualIssuer' should match identity provider '$identityProvider'")
          logger.debug(s"checkUrlOfJwkSetsWithToken - 3. Ensure case-insensitive substring matching works: does any JWKS URI contain '$identityProviderLower'?")
          Failure(Oauth2CannotMatchIssuerAndJwksUriException)
      }
    }

    def getClaim(name: String, jwtToken: String): Option[String] = {
      val claim = JwtUtil.getClaim(name = name, jwtToken = jwtToken)
      claim match {
        case null => None
        case string => Some(string)
      }
    }
    def isIssuer(jwtToken: String, identityProvider: String): Boolean = {
      JwtUtil.getIssuer(jwtToken).map { issuer =>
        // Direct match or contains match for backward compatibility
        issuer == identityProvider || issuer.contains(identityProvider) ||
        // For URL-based issuers, also try exact match ignoring trailing slash
        (issuer.endsWith("/") && issuer.dropRight(1) == identityProvider) ||
        (identityProvider.endsWith("/") && identityProvider.dropRight(1) == issuer)
      }.getOrElse(false)
    }
    def validateIdToken(idToken: String): Box[IDTokenClaimsSet] = {
      tryValidateWithAllJwksUrls(idToken, "ID token", JwtUtil.validateIdToken)
    }
    def validateAccessToken(accessToken: String): Box[JWTClaimsSet] = {
      tryValidateWithAllJwksUrls(accessToken, "access token", JwtUtil.validateAccessToken)
    }
    /** New Style Endpoints
      * This function creates user based on "iss" and "sub" fields
      * It is mapped in next way:
      * iss => ResourceUser.provider_
      * sub => ResourceUser.providerId
      * @param jwtToken Google's response example:
      *                {
      *                "access_token": "ya29.GluUBg5DflrJciFikW5hqeKEp9r1whWnU5x2JXCm9rKkRMs2WseXX8O5UugFMDsIKuKCZlE7tTm1fMII_YYpvcMX6quyR5DXNHH8Lbx5TrZN__fA92kszHJEVqPc",
      *                "id_token": "eyJhbGciOiJSUzI1NiIsImtpZCI6IjA4ZDMyNDVjNjJmODZiNjM2MmFmY2JiZmZlMWQwNjk4MjZkZDFkYzEiLCJ0eXAiOiJKV1QifQ.eyJpc3MiOiJodHRwczovL2FjY291bnRzLmdvb2dsZS5jb20iLCJhenAiOiI0MDc0MDg3MTgxOTIuYXBwcy5nb29nbGV1c2VyY29udGVudC5jb20iLCJhdWQiOiI0MDc0MDg3MTgxOTIuYXBwcy5nb29nbGV1c2VyY29udGVudC5jb20iLCJzdWIiOiIxMTM5NjY4NTQyNDU3ODA4OTI5NTkiLCJlbWFpbCI6Im1hcmtvLm1pbGljLnNyYmlqYUBnbWFpbC5jb20iLCJlbWFpbF92ZXJpZmllZCI6dHJ1ZSwiYXRfaGFzaCI6Im5HS1JUb0tOblZBMjhINk1od1hCeHciLCJuYW1lIjoiTWFya28gTWlsacSHIiwicGljdHVyZSI6Imh0dHBzOi8vbGg1Lmdvb2dsZXVzZXJjb250ZW50LmNvbS8tWGQ0NGhuSjZURG8vQUFBQUFBQUFBQUkvQUFBQUFBQUFBQUEvQUt4cndjYWR3emhtNE40dFdrNUU4QXZ4aS1aSzZrczRxZy9zOTYtYy9waG90by5qcGciLCJnaXZlbl9uYW1lIjoiTWFya28iLCJmYW1pbHlfbmFtZSI6Ik1pbGnEhyIsImxvY2FsZSI6ImVuIiwiaWF0IjoxNTQ3NzA1NjkxLCJleHAiOjE1NDc3MDkyOTF9.iUxhF_SU2vi76zPuRqAKJvFOzpb_EeP3lc5u9FO9o5xoXzVq3QooXexTfK2f1YAcWEy9LSftA34PB0QTuCZpkQChZVM359n3a3hplf6oWWkBXZN2_IG10NwEH4g0VVBCsjWBDMp6lvepN_Zn15x8opUB7272m4-smAou_WmUPTeivXRF8yPcp4J55DigcY31YP59dMQr2X-6Rr1vCRnJ6niqqJ1UDldfsgt4L7dXmUCnkDdXHwEQAZwbKbR4dUoEha3QeylCiBErmLdpIyqfKECphC6piGXZB-rRRqLz41WNfuF-3fswQvGmIkzTJDR7lQaletMp7ivsfVw8N5jFxg",
      *                "expires_in": 3600,
      *                "token_type": "Bearer",
      *                "scope": "https://www.googleapis.com/auth/userinfo.profile https://www.googleapis.com/auth/userinfo.email",
      *                "refresh_token": "1/HkTtUahtUTdG7D6urpPNz6g-_qufF-Y1YppcBf0v3Cs"
      *                }
      * @return an existing or a new user
      */
    // TODO Record the user's agreement to the Terms and Conditions and the Privacy Policy for users created here (first
    //  sign-in through Keycloak or another OIDC provider), as AuthUser's own sign-up does: a UserAgreement each for
    //  terms_and_conditions and privacy_conditions holding the full text of webui_terms_and_conditions and
    //  webui_privacy_policy at that moment (with its date and hash). Today only AuthUser.actionsAfterSignup records them, so users
    //  from an external identity provider have none. The same applies to getOrCreateResourceUser below.
    def getOrCreateResourceUserFuture(jwtToken: String): Future[Box[User]] = {
      val uniqueIdGivenByProvider = JwtUtil.getSubject(jwtToken).getOrElse("")
      val provider = resolveProvider(jwtToken)
      Users.users.vend.getOrCreateUserByProviderIdFuture(
        provider = provider,
        idGivenByProvider = uniqueIdGivenByProvider,
        consentId = None,
        name = getClaim(name = "given_name", jwtToken = jwtToken).orElse(Some(uniqueIdGivenByProvider)),
        email = getClaim(name = "email", jwtToken = jwtToken)
      ).map(_._1)
    }
    /** Old Style Endpoints
      * This function creates user based on "iss" and "sub" fields
      * It is mapped in next way:
      * iss => ResourceUser.provider_
      * sub => ResourceUser.providerId
      * @param jwtToken Google's response example:
      *                {
      *                "access_token": "ya29.GluUBg5DflrJciFikW5hqeKEp9r1whWnU5x2JXCm9rKkRMs2WseXX8O5UugFMDsIKuKCZlE7tTm1fMII_YYpvcMX6quyR5DXNHH8Lbx5TrZN__fA92kszHJEVqPc",
      *                "id_token": "eyJhbGciOiJSUzI1NiIsImtpZCI6IjA4ZDMyNDVjNjJmODZiNjM2MmFmY2JiZmZlMWQwNjk4MjZkZDFkYzEiLCJ0eXAiOiJKV1QifQ.eyJpc3MiOiJodHRwczovL2FjY291bnRzLmdvb2dsZS5jb20iLCJhenAiOiI0MDc0MDg3MTgxOTIuYXBwcy5nb29nbGV1c2VyY29udGVudC5jb20iLCJhdWQiOiI0MDc0MDg3MTgxOTIuYXBwcy5nb29nbGV1c2VyY29udGVudC5jb20iLCJzdWIiOiIxMTM5NjY4NTQyNDU3ODA4OTI5NTkiLCJlbWFpbCI6Im1hcmtvLm1pbGljLnNyYmlqYUBnbWFpbC5jb20iLCJlbWFpbF92ZXJpZmllZCI6dHJ1ZSwiYXRfaGFzaCI6Im5HS1JUb0tOblZBMjhINk1od1hCeHciLCJuYW1lIjoiTWFya28gTWlsacSHIiwicGljdHVyZSI6Imh0dHBzOi8vbGg1Lmdvb2dsZXVzZXJjb250ZW50LmNvbS8tWGQ0NGhuSjZURG8vQUFBQUFBQUFBQUkvQUFBQUFBQUFBQUEvQUt4cndjYWR3emhtNE40dFdrNUU4QXZ4aS1aSzZrczRxZy9zOTYtYy9waG90by5qcGciLCJnaXZlbl9uYW1lIjoiTWFya28iLCJmYW1pbHlfbmFtZSI6Ik1pbGnEhyIsImxvY2FsZSI6ImVuIiwiaWF0IjoxNTQ3NzA1NjkxLCJleHAiOjE1NDc3MDkyOTF9.iUxhF_SU2vi76zPuRqAKJvFOzpb_EeP3lc5u9FO9o5xoXzVq3QooXexTfK2f1YAcWEy9LSftA34PB0QTuCZpkQChZVM359n3a3hplf6oWWkBXZN2_IG10NwEH4g0VVBCsjWBDMp6lvepN_Zn15x8opUB7272m4-smAou_WmUPTeivXRF8yPcp4J55DigcY31YP59dMQr2X-6Rr1vCRnJ6niqqJ1UDldfsgt4L7dXmUCnkDdXHwEQAZwbKbR4dUoEha3QeylCiBErmLdpIyqfKECphC6piGXZB-rRRqLz41WNfuF-3fswQvGmIkzTJDR7lQaletMp7ivsfVw8N5jFxg",
      *                "expires_in": 3600,
      *                "token_type": "Bearer",
      *                "scope": "https://www.googleapis.com/auth/userinfo.profile https://www.googleapis.com/auth/userinfo.email",
      *                "refresh_token": "1/HkTtUahtUTdG7D6urpPNz6g-_qufF-Y1YppcBf0v3Cs"
      *                }
      * @return an existing or a new user
      */
    def getOrCreateResourceUser(jwtToken: String): Box[User] = {
      // A Keycloak service account's sub is a random id; its own user is named after the client id instead.
      val uniqueIdGivenByProvider =
        if (Keycloak.isServiceAccountToken(jwtToken)) getClaim(name = "azp", jwtToken = jwtToken).getOrElse("")
        else JwtUtil.getSubject(jwtToken).getOrElse("")
      val provider = resolveProvider(jwtToken)
      // Only Keycloak issues the federated form. From any other issuer it would name an arbitrary user_id.
      val federatedRef =
        if (Keycloak.isIssuer(jwtToken)) KeycloakFederatedUserReference.parse(uniqueIdGivenByProvider)
        else Left("not issued by Keycloak")
      federatedRef match {
        case Right(fedRef) => // Users log on via Keycloak, which uses User Federation to access the external OBP database.
          logger.debug(s"External ID = ${fedRef.externalId}")
          logger.debug(s"Storage Provider ID = ${fedRef.storageProviderId}")
          Users.users.vend.getUserByUserId(fedRef.externalId.toString)
        case Left(error) =>
          logger.debug(s"Parse error: $error")
          Users.users.vend.getUserByProviderId(provider = provider, idGivenByProvider = uniqueIdGivenByProvider).or { // Find a user
            Users.users.vend.createResourceUser( // Otherwise create a new one
              provider = provider,
              providerId = Some(uniqueIdGivenByProvider),
              None,
              name = getClaim(name = "given_name", jwtToken = jwtToken).orElse(Some(uniqueIdGivenByProvider)),
              email = getClaim(name = "email", jwtToken = jwtToken),
              userId = None,
              createdByUserInvitationId = None,
              company = None,
              lastMarketingAgreementSignedDate = None
            )
          }
      }
    }

      def resolveProvider(jwtToken: String) = {
      // First try to get provider from token's provider claim. Only OBP's own identity providers, which read
      // OBP's user store, may name it: from any other issuer it could point a token at someone else's user.
      val providerFromToken = JwtUtil.getProvider(jwtToken)
        .filter(_ => OBPOIDC.isIssuer(jwtToken) || Keycloak.isIssuer(jwtToken))

      if (Keycloak.isServiceAccountToken(jwtToken)) Keycloak.clientCredentialsProvider
      else providerFromToken.filter(_.trim.nonEmpty) match {
        case Some(provider) =>
          logger.debug(s"resolveProvider says: using provider from token claim: $provider")
          provider
        case None if OBPOIDC.isIssuer(jwtToken) && isClientCredentials(jwtToken) =>
          clientCredentialsProvider(jwtToken)
        case None if OBPOIDC.isIssuer(jwtToken) =>
          // OBP-OIDC authenticates against the OBP-API user store, so its users ARE local users —
          // use the local provider to avoid creating a duplicate user during the OIDC flow.
          logger.debug(s"resolveProvider says: we are in OBP-OIDC, use Constant.localIdentityProvider ${Constant.localIdentityProvider}")
          Constant.localIdentityProvider
        case None => // All other cases implies a new user creation
          logger.debug("resolveProvider says: Other cases ")
          // TODO raise exception in case of else case
          JwtUtil.getIssuer(jwtToken).getOrElse("")
      }
    }

    /** A token with no person behind it: OBP-OIDC puts the client id in sub and names no provider. */
    def isClientCredentials(jwtToken: String): Boolean =
      getClaim(name = "grant_type", jwtToken = jwtToken).contains("client_credentials") ||
        JwtUtil.getSubject(jwtToken).exists(sub => sub.nonEmpty && getClaim(name = "azp", jwtToken = jwtToken).contains(sub))

    /** Where an app's own user lives. Not the local provider, where anyone may sign up with a username equal
      * to a client id and then be the user everything the app does is recorded as. An app that already has a
      * user there keeps it, unless that user is a person who signed up with the client id as username. */
    private def clientCredentialsProvider(jwtToken: String): String = {
      val clientId = JwtUtil.getSubject(jwtToken).getOrElse("")
      val local = Constant.localIdentityProvider
      lazy val localUser = Users.users.vend.getUserByProviderId(provider = local, idGivenByProvider = clientId)
      lazy val signedUp = localUser.isDefined &&
        AuthUser.find(By(AuthUser.username, clientId), By(AuthUser.provider, local)).isDefined
      if (Users.users.vend.getUserByProviderId(provider = OBPOIDC.clientCredentialsProvider, idGivenByProvider = clientId).isDefined)
        OBPOIDC.clientCredentialsProvider
      else if (localUser.isDefined && !signedUp) local
      else {
        if (signedUp) logger.warn(s"resolveProvider says: a person signed up with the client id $clientId as username; the client gets a user of its own")
        OBPOIDC.clientCredentialsProvider
      }
    }

    /**
      * This function resolves the token to a consumer based on the "azp", "aud", "iss", "sub",
      * "name" and "email" claims. Please note that a user must be created before consumer.
      * Lookup order (see MappedConsumersProvider.getOrCreateConsumer):
      *   1. by consumerId (not used from here — None is passed)
      *   2. by Consumer.key == azp — a pre-registered consumer whose key is the OAuth2 client ID
      *      takes priority over auto-created ones
      *   3. by the (azp, iss) pair — the auto-created consumer for this client+issuer
      * No match => a new consumer is auto-created for the (azp, iss) pair. Granularity is one
      * consumer per OAuth client per issuer, NOT per user: the sub claim is stored on the
      * consumer but is not part of the lookup key. The consumer name comes from the token's
      * "name" claim (the first user who logged in with this client) falling back to description.
      * @param jwtToken Google's response example:
      *                {
      *                "access_token": "ya29.GluUBg5DflrJciFikW5hqeKEp9r1whWnU5x2JXCm9rKkRMs2WseXX8O5UugFMDsIKuKCZlE7tTm1fMII_YYpvcMX6quyR5DXNHH8Lbx5TrZN__fA92kszHJEVqPc",
      *                "id_token": "eyJhbGciOiJSUzI1NiIsImtpZCI6IjA4ZDMyNDVjNjJmODZiNjM2MmFmY2JiZmZlMWQwNjk4MjZkZDFkYzEiLCJ0eXAiOiJKV1QifQ.eyJpc3MiOiJodHRwczovL2FjY291bnRzLmdvb2dsZS5jb20iLCJhenAiOiI0MDc0MDg3MTgxOTIuYXBwcy5nb29nbGV1c2VyY29udGVudC5jb20iLCJhdWQiOiI0MDc0MDg3MTgxOTIuYXBwcy5nb29nbGV1c2VyY29udGVudC5jb20iLCJzdWIiOiIxMTM5NjY4NTQyNDU3ODA4OTI5NTkiLCJlbWFpbCI6Im1hcmtvLm1pbGljLnNyYmlqYUBnbWFpbC5jb20iLCJlbWFpbF92ZXJpZmllZCI6dHJ1ZSwiYXRfaGFzaCI6Im5HS1JUb0tOblZBMjhINk1od1hCeHciLCJuYW1lIjoiTWFya28gTWlsacSHIiwicGljdHVyZSI6Imh0dHBzOi8vbGg1Lmdvb2dsZXVzZXJjb250ZW50LmNvbS8tWGQ0NGhuSjZURG8vQUFBQUFBQUFBQUkvQUFBQUFBQUFBQUEvQUt4cndjYWR3emhtNE40dFdrNUU4QXZ4aS1aSzZrczRxZy9zOTYtYy9waG90by5qcGciLCJnaXZlbl9uYW1lIjoiTWFya28iLCJmYW1pbHlfbmFtZSI6Ik1pbGnEhyIsImxvY2FsZSI6ImVuIiwiaWF0IjoxNTQ3NzA1NjkxLCJleHAiOjE1NDc3MDkyOTF9.iUxhF_SU2vi76zPuRqAKJvFOzpb_EeP3lc5u9FO9o5xoXzVq3QooXexTfK2f1YAcWEy9LSftA34PB0QTuCZpkQChZVM359n3a3hplf6oWWkBXZN2_IG10NwEH4g0VVBCsjWBDMp6lvepN_Zn15x8opUB7272m4-smAou_WmUPTeivXRF8yPcp4J55DigcY31YP59dMQr2X-6Rr1vCRnJ6niqqJ1UDldfsgt4L7dXmUCnkDdXHwEQAZwbKbR4dUoEha3QeylCiBErmLdpIyqfKECphC6piGXZB-rRRqLz41WNfuF-3fswQvGmIkzTJDR7lQaletMp7ivsfVw8N5jFxg",
      *                "expires_in": 3600,
      *                "token_type": "Bearer",
      *                "scope": "https://www.googleapis.com/auth/userinfo.profile https://www.googleapis.com/auth/userinfo.email",
      *                "refresh_token": "1/HkTtUahtUTdG7D6urpPNz6g-_qufF-Y1YppcBf0v3Cs"
      *                }
      * @return an existing or a new consumer
      */
    def getOrCreateConsumer(jwtToken: String, userId: Box[String], description: Option[String]): Box[Consumer] = {
      val aud = Some(JwtUtil.getAudience(jwtToken).mkString(","))
      // azp identifies the OAuth client. Some IdPs put the client only in client_id (RFC 9068),
      // e.g. on client_credentials tokens, so fall back to that.
      val azp = getClaim(name = "azp", jwtToken = jwtToken).filter(_.nonEmpty)
        .orElse(getClaim(name = "client_id", jwtToken = jwtToken).filter(_.nonEmpty))
      val iss = getClaim(name = "iss", jwtToken = jwtToken)
      val sub = getClaim(name = "sub", jwtToken = jwtToken)
      val email = getClaim(name = "email", jwtToken = jwtToken)
      val name = getClaim(name = "name", jwtToken = jwtToken).orElse(description)
      // Without a client identifier no lookup can ever match, so every request would auto-create
      // a new Consumer. Refuse instead.
      if (azp.isEmpty) {
        logger.warn(s"getOrCreateConsumer says: token from iss=${iss.getOrElse("None")} sub=${sub.getOrElse("None")} has neither azp nor client_id claim; not creating a Consumer")
        return Failure(s"$Oauth2TokenHaveNoConsumer The token has neither an azp nor a client_id claim.")
      }
      Consumers.consumers.vend.getOrCreateConsumer(
        consumerId = None,
        key = None,
        secret = None,
        aud = aud,
        azp = azp,
        iss = iss,
        sub = sub,
        Some(true),
        name = name,
        appType = Some(AppType.Confidential),
        description = description,
        developerEmail = email,
        redirectURL = None,
        createdByUserId = userId.toOption
      )

    }

    def applyIdTokenRules(token: String, cc: CallContext): (Box[User], Some[CallContext]) = {
      logger.debug("applyIdTokenRules - starting ID token validation")

      // Extract issuer from token for debugging
      val actualIssuer = JwtUtil.getIssuer(token).getOrElse("NO_ISSUER_CLAIM")
      logger.debug(s"applyIdTokenRules - JWT issuer claim: '$actualIssuer'")

      // Checked before signature validation: a disabled provider needs no JWKS fetch.
      validateProviderEnabled match {
        case failure: Failure =>
          logger.debug(s"applyIdTokenRules - provider not enabled in oauth2.oidc_provider, issuer was: '$actualIssuer'")
          return (failure, Some(cc))
        case _ => // enabled, or not subject to enablement enforcement
      }

      validateIdToken(token) match {
        case Full(_) =>
          logger.debug("applyIdTokenRules - ID token validation successful")
          // Also enforced on the ID-token login path: in REQUIRED mode an unbound ID token
          // must not be a bypass around certificate-bound access tokens.
          TokenBinding.verifyTokenBinding(token, cc) match {
            case failure: Failure => return (failure, Some(cc))
            case _ => // binding ok, or checking not enabled
          }
          validateAudience(token) match {
            case Full(_) =>
              val user = getOrCreateResourceUser(token)
              val consumer = getOrCreateConsumer(token, user.map(_.userId), Some("OpenID Connect"))
              LoginAttempt.userIsLocked(user.map(_.provider).getOrElse(""), user.map(_.name).getOrElse("")) match {
                case true => ((Failure(UsernameHasBeenLocked), Some(cc.copy(consumer = consumer))))
                case false => (user, Some(cc.copy(consumer = consumer)))
              }
            case audienceFailure: Failure => (audienceFailure, Some(cc))
            case _ => (Failure(Oauth2TokenAudienceNotAllowed), Some(cc))
          }
        case ParamFailure(a, b, c, apiFailure : APIFailure) =>
          logger.debug(s"applyIdTokenRules - ParamFailure during token validation: $a")
          logger.debug(s"applyIdTokenRules - JWT issuer was: '$actualIssuer'")
          (ParamFailure(a, b, c, apiFailure : APIFailure), Some(cc))
        case Failure(msg, t, c) =>
          logger.debug(s"applyIdTokenRules - Failure during token validation: $msg")
          logger.debug(s"applyIdTokenRules - JWT issuer was: '$actualIssuer'")
          if (msg.contains("OBP-20208")) {
            logger.debug("applyIdTokenRules - OBP-20208: JWKS URI matching failed. Diagnostic info:")
            logger.debug(s"applyIdTokenRules - Actual JWT issuer: '$actualIssuer'")
            logger.debug(s"applyIdTokenRules - oauth2.jwk_set.url config: '${Constant.oauth2JwkSetUrl}'")
            logger.debug("applyIdTokenRules - Resolution steps:")
            logger.debug("1. Verify oauth2.jwk_set.url contains URLs that match the JWT issuer")
            logger.debug("2. Check if JWT issuer claim matches expected identity provider")
            logger.debug("3. Ensure case-insensitive substring matching works between issuer and JWKS URLs")
            logger.debug("4. Consider if trailing slashes or URL formatting might be causing mismatch")
          }
          (Failure(msg, t, c), Some(cc))
        case _ =>
          logger.debug("applyIdTokenRules - Unknown failure during token validation")
          logger.debug(s"applyIdTokenRules - JWT issuer was: '$actualIssuer'")
          (Failure(Oauth2IJwtCannotBeVerified), Some(cc))
      }
    }
    def applyIdTokenRulesFuture(value: String, cc: CallContext): Future[(Box[User], Some[CallContext])] = Future {
      applyIdTokenRules(value, cc)
    }

    def applyAccessTokenRules(token: String, cc: CallContext): (Box[User], Some[CallContext]) = {
      // Checked before signature validation: a disabled provider needs no JWKS fetch.
      validateProviderEnabled match {
        case failure: Failure => return (failure, Some(cc))
        case _ => // enabled, or not subject to enablement enforcement
      }

      validateAccessToken(token) match {
        case Full(_) =>
          // FAPI / RFC 8705 sender-constrained token check (oauth2.token_binding.mode).
          // Runs after signature validation so the cnf claim can be trusted.
          TokenBinding.verifyTokenBinding(token, cc) match {
            case failure: Failure => return (failure, Some(cc))
            case _ => // binding ok, or checking not enabled
          }
          validateAudience(token) match {
            case Full(_) =>
              val user = getOrCreateResourceUser(token)
              val consumer: Box[Consumer] = getOrCreateConsumer(token, user.map(_.userId), Some("OAuth 2.0"))
              consumer match {
                case Full(_) =>
                  LoginAttempt.userIsLocked(user.map(_.provider).getOrElse(""), user.map(_.name).getOrElse("")) match {
                    case true => ((Failure(UsernameHasBeenLocked), Some(cc.copy(consumer = consumer))))
                    case false => (user, Some(cc.copy(consumer = consumer)))
                  }
                case ParamFailure(msg, exception, chain, apiFailure: APIFailure) =>
                  logger.debug(s"ParamFailure - message: $msg, param: $apiFailure, exception: ${exception.map(_.getMessage).openOr("none")}, chain: ${chain.map(_.msg).openOr("none")}")
                  (ParamFailure(msg, exception, chain, apiFailure: APIFailure), Some(cc))
                case Failure(msg, exception, c) =>
                  logger.error(s"Failure - message: $msg, exception: ${exception.map(_.getMessage).openOr("none")}")
                  (Failure(msg, exception, c), Some(cc))
                case _ =>
                  (Failure(CreateConsumerError), Some(cc))
              }
            case audienceFailure: Failure => (audienceFailure, Some(cc))
            case _ => (Failure(Oauth2TokenAudienceNotAllowed), Some(cc))
          }
        case ParamFailure(a, b, c, apiFailure: APIFailure) =>
          (ParamFailure(a, b, c, apiFailure: APIFailure), Some(cc))
        case Failure(msg, t, c) =>
          (Failure(msg, t, c), Some(cc))
        case _ =>
          (Failure(Oauth2IJwtCannotBeVerified), Some(cc))
      }
    }
    def applyAccessTokenRulesFuture(value: String, cc: CallContext): Future[(Box[User], Some[CallContext])] = Future {
      applyAccessTokenRules(value, cc)
    }

    /** The signature and lifetime check this provider's own token path applies to its tokens. */
    protected def validateClientToken(token: String): Box[Any] = validateAccessToken(token)

    /**
      * The Consumer of a client-credentials token, for a request on which the TPP proves who it is with
      * its own token (a Berlin Group consent read). The token is checked as on this provider's token
      * path -- enabled provider, signature and lifetime, certificate binding, audience -- and its
      * Consumer is found by azp and iss as there. No user is created or returned: under a consent the
      * consent alone says who the PSU is.
      *
      * A token with a person behind it is refused. Reading through a consent is the TPP's own act, and
      * a PSU's access token in its hands would be a second way into the same data that the consent
      * does not bound.
      */
    def consumerOfClientToken(token: String, cc: CallContext): Box[Consumer] =
      for {
        _ <- validateProviderEnabled
        _ <- validateClientToken(token)
        _ <- TokenBinding.verifyTokenBinding(token, cc)
        _ <- validateAudience(token)
        _ <- if (Keycloak.isServiceAccountToken(token) || isClientCredentials(token)) Full(())
             else Failure(ConsentReadTokenIsNotAClients)
        consumer <- getOrCreateConsumer(token, Empty, Some("OAuth 2.0"))
      } yield consumer
  }

  object Google extends OAuth2Util {
    val google = "google"
    /**
      * OpenID Connect Discovery.
      * Google exposes OpenID Connect discovery documents ( https://YOUR_DOMAIN/.well-known/openid-configuration ).
      * These can be used to automatically configure applications.
      */
    override def wellKnownOpenidConfiguration: URI = new URI("https://accounts.google.com/.well-known/openid-configuration")
    override def urlOfJwkSets: Box[String] = checkUrlOfJwkSets(identityProvider = google)
    override protected def allowedAudiencesPropsName: Option[String] = Some("oauth2.google.allowed_audiences")
    override protected def oidcProviderName: Option[String] = Some(google)
    def isIssuer(jwt: String): Boolean = isIssuer(jwtToken=jwt, identityProvider = google)
  }

  object Yahoo extends OAuth2Util {
    val yahoo = "yahoo"
    /**
      * OpenID Connect Discovery.
      * Yahoo exposes OpenID Connect discovery documents ( https://YOUR_DOMAIN/.well-known/openid-configuration ).
      * These can be used to automatically configure applications.
      */
    override def wellKnownOpenidConfiguration: URI = new URI("https://login.yahoo.com/.well-known/openid-configuration")
    override def urlOfJwkSets: Box[String] = checkUrlOfJwkSets(identityProvider = yahoo)
    override protected def allowedAudiencesPropsName: Option[String] = Some("oauth2.yahoo.allowed_audiences")
    override protected def oidcProviderName: Option[String] = Some(yahoo)
    def isIssuer(jwt: String): Boolean = isIssuer(jwtToken=jwt, identityProvider = yahoo)
  }

  object Azure extends OAuth2Util {
    val microsoft = "microsoft"
    /**
      * OpenID Connect Discovery.
      * Yahoo exposes OpenID Connect discovery documents ( https://YOUR_DOMAIN/.well-known/openid-configuration ).
      * These can be used to automatically configure applications.
      */
    override def wellKnownOpenidConfiguration: URI = new URI("https://login.microsoftonline.com/common/v2.0/.well-known/openid-configuration")
    override def urlOfJwkSets: Box[String] = checkUrlOfJwkSets(identityProvider = microsoft)
    override protected def allowedAudiencesPropsName: Option[String] = Some("oauth2.microsoft.allowed_audiences")
    override protected def oidcProviderName: Option[String] = Some(microsoft)
    def isIssuer(jwt: String): Boolean = isIssuer(jwtToken=jwt, identityProvider = microsoft)
  }

  object UnknownProvider extends OAuth2Util {
     /**
      * OpenID Connect Discovery.
      * Yahoo exposes OpenID Connect discovery documents ( https://YOUR_DOMAIN/.well-known/openid-configuration ).
      * These can be used to automatically configure applications.
      */
    override def wellKnownOpenidConfiguration: URI = new URI("")

    def isIssuer(jwt: String): Boolean = {
      val url: List[String] = Constant.oauth2JwkSetUrl.toList
      val jwksUris: List[String] = url.map(_.toLowerCase()).map(_.split(",").toList).flatten
      jwksUris.exists( url => JwtUtil.validateAccessToken(jwt, url).isDefined)
    }
    def applyRules(token: String, cc: CallContext): (Box[User], Some[CallContext]) = {
      super.applyAccessTokenRules(token, cc)
    }

    def applyRulesFuture(value: String, cc: CallContext): Future[(Box[User], Some[CallContext])] = Future {
      applyRules(value, cc)
    }
  }

  object Keycloak extends OAuth2Util {
    val keycloakHost = APIUtil.getPropsValue(nameOfProperty = "oauth2.keycloak.host", "http://localhost:7070")
    // The provider of the users that Keycloak's service-account (client-credentials) tokens resolve to: one no
    // person can sign up under. Like OBP-OIDC's, each is named after its client id.
    val clientCredentialsProvider = "keycloak#client"
    /** A token Keycloak issued to a client's service account: preferred_username is "service-account-" + the client id. */
    def isServiceAccountToken(jwtToken: String): Boolean = isIssuer(jwtToken) && {
      val clientId = getClaim(name = "azp", jwtToken = jwtToken).orElse(getClaim(name = "client_id", jwtToken = jwtToken))
      clientId.exists(id => id.nonEmpty && getClaim(name = "preferred_username", jwtToken = jwtToken).contains(s"service-account-$id"))
    }
    /**
      * OpenID Connect Discovery.
      * Yahoo exposes OpenID Connect discovery documents ( https://YOUR_DOMAIN/.well-known/openid-configuration ).
      * These can be used to automatically configure applications.
      */
    override def wellKnownOpenidConfiguration: URI =
      new URI(
        APIUtil.getPropsValue(nameOfProperty = "oauth2.keycloak.well_known", "http://localhost:8000/realms/master/.well-known/openid-configuration")
      )
    override def urlOfJwkSets: Box[String] = checkUrlOfJwkSets(identityProvider = keycloakHost)
    def isIssuer(jwt: String): Boolean = isIssuer(jwtToken=jwt, identityProvider = keycloakHost)

    def applyRules(token: String, cc: CallContext): (Box[User], Some[CallContext]) = {
      JwtUtil.getClaim("typ", token) match {
        case "ID" => super.applyIdTokenRules(token, cc) // Authentication
        case "Bearer" => // Authorization
          val result = super.applyAccessTokenRules(token, cc)
          result._2.flatMap(_.consumer.map(_.id.get)) match {
            case Some(consumerPrimaryKey) =>
              addScopesToConsumer(token, consumerPrimaryKey)
            case None => // Do nothing
          }
          result
        case "" => super.applyAccessTokenRules(token, cc)
      }
    }

    private def addScopesToConsumer(token: String,  consumerPrimaryKey: Long): Unit = {
      val sourceOfTruth = APIUtil.getPropsAsBoolValue(nameOfProperty = "oauth2.keycloak.source_of_truth", defaultValue = false)
      // Consumers allowed to use the source of truth feature
      val resourceAccessName = APIUtil.getPropsValue(nameOfProperty = "oauth2.keycloak.resource_access_key_name_to_trust", "open-bank-project")
      val consumerId = getClaim(name = "azp", jwtToken = token).getOrElse("")
      if(sourceOfTruth) {
        logger.debug("Extracting roles from Access Token")
        import org.json4s._
        import com.openbankproject.commons.util.JsonAliases._
        implicit val formats: Formats = DefaultFormats
        val jsonString = JwtUtil.getSignedPayloadAsJson(token)
        val json = parse(jsonString.getOrElse(""))
        val openBankRoles: List[String] =
        // Sync Keycloak's roles
          (json \ "resource_access" \ resourceAccessName \ "roles").extract[List[String]]
            .filter(role => tryo(ApiRole.valueOf(role)).isDefined) // Keep only the roles OBP-API can recognise
        val scopes = Scope.scope.vend.getScopesByConsumerId(consumerPrimaryKey.toString).getOrElse(Nil)
        val databaseState = scopes.map(_.roleName)
        // Already exist at DB
        val existingRoles = openBankRoles.intersect(databaseState)
        // Roles to add into DB
        val rolesToAdd = openBankRoles.toSet diff databaseState.toSet
        rolesToAdd.foreach(roleName => Scope.scope.vend.addScope("", consumerPrimaryKey.toString, roleName))
        // Roles to delete from DB
        val rolesToDelete = databaseState.toSet diff openBankRoles.toSet
        rolesToDelete.foreach( roleName =>
          Scope.scope.vend.deleteScope(scopes.find(s => s.roleName == roleName || s.consumerId == consumerId))
        )
        logger.debug(s"Consumer ID: $consumerId # Existing roles: ${existingRoles.mkString(",")} # Added roles: ${rolesToAdd.mkString(",")} # Deleted roles: ${rolesToDelete.mkString(",")}")
      } else {
        logger.debug(s"Adding scopes omitted due to oauth2.keycloak.source_of_truth = $sourceOfTruth # Consumer ID: $consumerId")
      }
    }

    def applyRulesFuture(value: String, cc: CallContext): Future[(Box[User], Some[CallContext])] = Future {
      applyRules(value, cc)
    }
  }

  object OBPOIDC extends OAuth2Util {
    val obpOidcHost = APIUtil.getPropsValue(nameOfProperty = "oauth2.obp_oidc.host", "http://localhost:9000")
    val obpOidcIssuer = "obp-oidc"
    // The provider of the users OBP-OIDC's client-credentials tokens resolve to: one no person can sign up under.
    val clientCredentialsProvider = "obp-oidc#client"
    /**
      * OBP-OIDC (Open Bank Project OIDC Provider)
      * OBP-OIDC exposes OpenID Connect discovery documents at /.well-known/openid-configuration
      * This is the native OIDC provider for OBP ecosystem
      */
    override def wellKnownOpenidConfiguration: URI =
      new URI(
        APIUtil.getPropsValue(nameOfProperty = "oauth2.obp_oidc.well_known", s"$obpOidcHost/obp-oidc/.well-known/openid-configuration")
      )
    override def urlOfJwkSets: Box[String] = checkUrlOfJwkSets(identityProvider = obpOidcIssuer)
    def isIssuer(jwt: String): Boolean = isIssuer(jwtToken=jwt, identityProvider = obpOidcIssuer)
    // getUserFuture validates OBP-OIDC tokens as ID tokens; a client's token gets the same check.
    override protected def validateClientToken(token: String): Box[Any] = validateIdToken(token)
  }

}

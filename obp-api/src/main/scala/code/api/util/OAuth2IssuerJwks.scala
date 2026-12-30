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

import code.api.Constant

import java.net.URI
import scala.util.Try

/**
  * Which of the trusted JWKS URLs may vouch for a token with a given issuer.
  *
  * A token's signature proves only that the holder of some key signed it. Checking it against every
  * configured JWKS URL let any trusted identity provider sign a token naming another as its issuer, and the
  * issuer decides how the token is treated: an OBP-OIDC token, for example, logs in as a local user. So a
  * token is checked only against the JWKS URLs bound to the issuer it names, in this order:
  *
  *  1. explicitly, in oauth2.jwk_set.issuer_map: entries "issuer=>jwks url", comma separated. An issuer with
  *     an entry here is checked against its entries only. Needed when the keys are fetched from somewhere
  *     other than under the issuer, e.g. from an internal host name (http://keycloak:8080/...) while the
  *     tokens name the public one (https://auth.example.com/realms/obp).
  *  2. by location: a URL in oauth2.jwk_set.url under the issuer's URL, as an OIDC provider publishes its
  *     keys (OBP-OIDC: <issuer>/jwks, Keycloak: <issuer>/protocol/openid-connect/certs, Yahoo).
  *  3. for Google and Microsoft, which publish their keys elsewhere: a URL in oauth2.jwk_set.url on the
  *     provider's own key host (www.googleapis.com, login.microsoftonline.com).
  *
  * A URL named in oauth2.jwk_set.issuer_map is bound to its issuer there and to no other.
  */
object OAuth2IssuerJwks {

  val issuerMapPropsName = "oauth2.jwk_set.issuer_map"

  val googleIssuers = Set("https://accounts.google.com", "accounts.google.com")
  private val googleJwksHosts = Set("www.googleapis.com")
  private val microsoftIssuerHosts = Set("login.microsoftonline.com", "sts.windows.net")
  private val microsoftJwksHosts = Set("login.microsoftonline.com")

  /** The URLs in oauth2.jwk_set.url. */
  def configuredJwksUrls: List[String] =
    Constant.oauth2JwkSetUrl.toList.flatMap(_.split(",").toList).map(_.trim).filter(_.nonEmpty)

  /** The (issuer, jwks url) entries of oauth2.jwk_set.issuer_map. Malformed entries are ignored. */
  def explicitBindings: List[(String, String)] =
    parseIssuerMap(APIUtil.getPropsValue(issuerMapPropsName).toOption.getOrElse(""))

  def parseIssuerMap(value: String): List[(String, String)] =
    value.split(",").toList.map(_.trim).filter(_.nonEmpty).flatMap { entry =>
      entry.split("=>", 2).map(_.trim) match {
        case Array(issuer, jwks) if issuer.nonEmpty && jwks.nonEmpty => Some(issuer -> jwks)
        case _ => None
      }
    }

  /** Every JWKS URL any issuer may be checked against: the configured ones and the explicitly bound ones. */
  def allJwksUrls: List[String] = (configuredJwksUrls ++ explicitBindings.map(_._2)).distinct

  /** The JWKS URLs a token naming this issuer may be checked against, from the current props. */
  def jwksUrlsFor(issuer: String): List[String] = jwksUrlsFor(issuer, configuredJwksUrls, explicitBindings)

  def jwksUrlsFor(issuer: String, configured: List[String], explicit: List[(String, String)]): List[String] = {
    val iss = issuer.trim
    if (iss.isEmpty) Nil
    else {
      val bound = explicit.collect { case (i, jwks) if sameIssuer(i, iss) => jwks }
      if (bound.nonEmpty) bound.distinct
      else {
        val boundElsewhere = explicit.map(_._2).flatMap(normalizeUrl).toSet
        configured
          .filterNot(url => normalizeUrl(url).exists(boundElsewhere.contains))
          .filter(url => isUnderIssuer(iss, url) || isPublicProviderKeyHost(iss, url))
          .distinct
      }
    }
  }

  /** Two issuer values naming the same issuer: equal, or equal as URLs up to a trailing slash and case of scheme/host. */
  def sameIssuer(a: String, b: String): Boolean = {
    val (x, y) = (a.trim, b.trim)
    x == y || ((normalizeUrl(x), normalizeUrl(y)) match {
      case (Some(nx), Some(ny)) => nx == ny
      case _ => false
    })
  }

  /** An Entra ID (Azure AD) issuer: https://login.microsoftonline.com/<tenant>/v2.0 or https://sts.windows.net/<tenant>/ */
  def isMicrosoftIssuer(issuer: String): Boolean = httpsHost(issuer).exists(microsoftIssuerHosts.contains)

  private def isUnderIssuer(issuer: String, jwksUrl: String): Boolean =
    (normalizeUrl(issuer), normalizeUrl(jwksUrl)) match {
      case (Some(i), Some(u)) => u.startsWith(i + "/")
      case _ => false
    }

  private def isPublicProviderKeyHost(issuer: String, jwksUrl: String): Boolean = {
    val jwksHost = httpsHost(jwksUrl)
    if (googleIssuers.contains(issuer)) jwksHost.exists(googleJwksHosts.contains)
    else if (isMicrosoftIssuer(issuer)) jwksHost.exists(microsoftJwksHosts.contains)
    else false
  }

  private def httpsHost(url: String): Option[String] =
    Try(new URI(url.trim)).toOption
      .filter(u => Option(u.getScheme).exists(_.equalsIgnoreCase("https")))
      .flatMap(u => Option(u.getHost)).map(_.toLowerCase)

  /**
    * scheme://host[:port]/path with scheme and host in lower case and no trailing slash, for an absolute
    * http(s) URL with no user info, query or fragment; None for anything else.
    */
  def normalizeUrl(url: String): Option[String] =
    Try(new URI(url.trim)).toOption.flatMap { u =>
      val scheme = Option(u.getScheme).map(_.toLowerCase)
      val host = Option(u.getHost).map(_.toLowerCase)
      val rawPath = Option(u.getRawPath).getOrElse("")
      val dotSegment = rawPath.split("/").exists(seg => seg == "." || seg == "..")
      val plain = u.getRawUserInfo == null && u.getRawQuery == null && u.getRawFragment == null && !dotSegment
      (scheme, host) match {
        case (Some(s), Some(h)) if (s == "http" || s == "https") && h.nonEmpty && plain =>
          val port = if (u.getPort == -1) "" else s":${u.getPort}"
          val path = rawPath.replaceAll("/+$", "")
          Some(s"$s://$h$port$path")
        case _ => None
      }
    }

  /** The issuer is a URL strictly under base + "/" + segment + "/", e.g. a Keycloak realm under <host>/realms/. */
  def isUnder(issuer: String, base: String, segment: String): Boolean =
    (normalizeUrl(issuer), normalizeUrl(base)) match {
      case (Some(i), Some(b)) => i.startsWith(s"$b/$segment/") && i.length > s"$b/$segment/".length
      case _ => false
    }
}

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

package code.api.util.http4s

import cats.effect.IO
import code.api.util.APIUtil
import org.http4s._
import org.http4s.dsl.io._
import org.http4s.headers.{Accept, Location, `Content-Type`}
import org.http4s.Charset

object AppsPage {

  private def appDiscoveryPairs = APIUtil.getAppDiscoveryPairs

  // List of all known public_*_url props with each value as Some(url) only when the
  // prop is explicitly configured. None means the prop has only a registered default
  // (e.g. localhost) and was not set by the operator — rendered as "Public URL is not set".
  private def appDiscoveryEntries: List[(String, Option[String])] = {
    APIUtil.getRegisteredDefaults.toList
      .filter { case (key, _) => key.startsWith("public_") && key.endsWith("_url") }
      .sortBy(_._1)
      .map { case (key, _) =>
        val explicit: Option[String] = APIUtil.getPropsValue(key).toOption
          .filter(_.nonEmpty)
          .map(v => APIUtil.maskSensitivePropValue(key, v))
        (key, explicit)
      }
  }

  private val acronyms = Set("obp", "api", "mcp", "oidc")

  // Render order for probe endpoints (also controls which endpoints are known).
  private val probeEndpoints = List("status", "health", "ready")

  // For each app-key, which probe endpoints it exposes. Rendered as JSON fields
  // (e.g. "status_url") and HTML links (e.g. [status]) in `probeEndpoints` order.
  private val appProbes: Map[String, Set[String]] = Map(
    "public_obp_portal_url"       -> Set("status", "health"),
    "public_obp_api_manager_url"  -> Set("status", "health"),
    "public_obp_cohort_url"       -> Set("health"),
    "public_obp_conformator_url"  -> Set("status", "health"),
    "public_obp_hub_url"          -> Set("status", "health"),
    "public_obp_oidc_url"         -> Set("status"),
    "public_obp_api_url"          -> Set("status", "health"),
    "public_obp_opey_url"         -> Set("status", "health"),
    "public_obp_api_explorer_url" -> Set("status", "health"),
    "public_obp_mcp_url"          -> Set("status", "health", "ready"),
    "public_obp_mcp_internal_url" -> Set("status", "health", "ready"),
    "public_obp_hola_url"         -> Set("status", "health"),
    "public_obp_stripe_url"       -> Set("status"),
  )

  private def probesFor(key: String): List[String] =
    appProbes.get(key).map(s => probeEndpoints.filter(s.contains)).getOrElse(Nil)

  private def probeUrl(baseUrl: String, endpoint: String): String =
    s"${baseUrl.stripSuffix("/")}/$endpoint"

  private def humanName(key: String): String =
    key.stripPrefix("public_")
      .stripSuffix("_url")
      .replace("_", " ")
      .split(" ")
      .map(w => if (acronyms.contains(w.toLowerCase)) w.toUpperCase else w.capitalize)
      .mkString(" ")

  private def prefersJson(req: Request[IO]): Boolean =
    req.headers.get[Accept].exists { accept =>
      accept.values.toList.exists { mediaRange =>
        mediaRange.mediaRange == MediaType.application.json
      }
    }

  // Where a browser opening the root of the API is sent: the Portal, when public_obp_portal_url
  // is set. People who type the API's address expect to land on the Portal. The App Directory
  // stays at /apps, and a request for JSON at the root still gets the JSON App Directory.
  private def portalUri: Option[Uri] =
    APIUtil.getPropsValue("public_obp_portal_url").toOption
      .map(_.trim)
      .filter(_.nonEmpty)
      .flatMap(url => Uri.fromString(url).toOption)

  val routes: HttpRoutes[IO] = HttpRoutes.of[IO] {
    case req @ GET -> Root =>
      if (prefersJson(req)) jsonResponse
      else portalUri match {
        case Some(portal) => Found(Location(portal))
        case None => htmlResponse
      }
    case req @ GET -> Root / "apps" =>
      if (prefersJson(req)) jsonResponse else htmlResponse
  }

  private def jsonResponse: IO[Response[IO]] = {
    val pairs = appDiscoveryPairs
    val appDirectory = pairs.map { case (name, url) =>
      val probeFields = probesFor(name)
        .map(ep => s""", "${ep}_url": "${probeUrl(url, ep)}"""")
        .mkString
      s"""    {"name": "${humanName(name)}", "key": "$name", "url": "$url"$probeFields}"""
    }.mkString(",\n")

    val json =
      s"""{
         |  "app_directory": [
         |$appDirectory
         |  ],
         |  "discovery_endpoints": {
         |    "api_info": "/obp/v6.0.0/root",
         |    "resource_docs": "/obp/v6.0.0/resource-docs/v6.0.0/obp",
         |    "well_known": "/obp/v5.1.0/well-known",
         |    "banks": "/obp/v6.0.0/banks"
         |  },
         |  "links": {
         |    "github": "https://github.com/OpenBankProject/OBP-API",
         |    "tesobe": "https://www.tesobe.com",
         |    "open_bank_project": "https://www.openbankproject.com"
         |  },
         |  "copyright": "Copyright TESOBE GmbH 2010-2026"
         |}""".stripMargin

    Ok(json).map(_.withContentType(`Content-Type`(MediaType.application.json, Charset.`UTF-8`)))
  }

  private def htmlResponse: IO[Response[IO]] = {
    val appDiscoveryLinks = appDiscoveryEntries.map {
      case (name, Some(url)) =>
        val probeLinks = probesFor(name)
          .map(ep => s""" <a href="${probeUrl(url, ep)}">[$ep]</a>""")
          .mkString
        s"""        <li><a href="$url">${humanName(name)}</a> <small>($name)</small>$probeLinks</li>"""
      case (name, None) =>
        s"""        <li>${humanName(name)} <small>($name)</small> <em>Public URL is not set</em></li>"""
    }.mkString("\n")

    val html =
      s"""<!DOCTYPE html>
         |<html>
         |<head>
         |  <title>OBP API - Apps</title>
         |  <style>
         |    body { font-family: sans-serif; max-width: 800px; margin: 40px auto; padding: 0 20px; }
         |    h1 { color: #333; }
         |    h2 { color: #555; margin-top: 30px; }
         |    ul { line-height: 2; }
         |    a { color: #0066cc; }
         |    small { color: #999; }
         |  </style>
         |</head>
         |<body>
         |  <h1>Welcome to the OBP API technical discovery page</h1>
         |  <p>OBP API is a headless open source Open Banking API stack. Navigate to the Apps below to interact with the APIs or see the Discovery Endpoints.</p>
         |
         |  <h2>App Directory</h2>
         |  <ul>
         |$appDiscoveryLinks
         |  </ul>
         |
         |  <h2>Discovery Endpoints</h2>
         |<p>See also API Explorer, Portal or MCP Server above.</p>
         |  <ul>
         |    <li><a href="/obp/v6.0.0/root">API Info</a></li>
         |    <li><a href="/obp/v6.0.0/resource-docs/v6.0.0/obp">API Documentation</a></li>
         |    <li><a href="/obp/v5.1.0/well-known">Well Known URIs</a></li>
         |    <li><a href="/obp/v6.0.0/banks">Banks</a></li>
         |  </ul>
         |
         |  <h2>Links</h2>
         |  <ul>
         |    <li><a href="https://github.com/OpenBankProject/OBP-API">OBP-API on GitHub</a></li>
         |    <li><a href="https://www.tesobe.com">TESOBE</a></li>
         |    <li><a href="https://www.openbankproject.com">Open Bank Project</a></li>
         |  </ul>
         |
         |  <footer style="margin-top: 40px; padding-top: 20px; border-top: 1px solid #ddd; color: #999; font-size: 0.9em;">
         |    Copyright TESOBE GmbH 2010-2026
         |  </footer>
         |</body>
         |</html>""".stripMargin

    Ok(html).map(_.withContentType(`Content-Type`(MediaType.text.html, Charset.`UTF-8`)))
  }
}

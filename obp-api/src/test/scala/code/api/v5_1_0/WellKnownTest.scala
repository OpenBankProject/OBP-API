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

package code.api.v5_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._

/**
 * This suite checks Get Well Known URIs. It lists the identity providers named in oauth2.oidc_provider to anyone, each with the URL of its OpenID discovery document. Its ResourceDoc's example must have the fields it really answers with. The example was once the JWKS endpoint's (jwks_uris), so API Explorer and generated clients were told the wrong shape.
 */
class WellKnownTest extends V510ServerSetup {

  private val obpOidcUrl = "https://oidc.example.com/obp-oidc/.well-known/openid-configuration"
  private val keycloakUrl = "https://keycloak.example.com/realms/obp/.well-known/openid-configuration"

  private def wellKnown() = makeGetRequest((v5_1_0_Request / "well-known").GET)

  // The provider names and URLs of an answer, or of the ResourceDoc's example
  private def providers(json: JValue): List[(String, String)] =
    (json \ "well_known_uris").children.map(entry => ((entry \ "provider").extractAs[String], (entry \ "url").extractAs[String]))

  private def fieldNames(json: JValue): Set[String] = json match {
    case JObject(fields) => fields.map(_._1).toSet
    case _ => Set.empty
  }

  Feature("Get Well Known URIs lists the identity providers") {

    Scenario("anyone gets each provider named in oauth2.oidc_provider, with its discovery URL") {
      setPropsValues("oauth2.oidc_provider" -> "obp-oidc,keycloak", "oauth2.obp_oidc.well_known" -> obpOidcUrl,
        "oauth2.keycloak.well_known" -> keycloakUrl)
      val response = wellKnown()
      response.code should equal(200)
      providers(response.body).toSet should equal(Set("obp-oidc" -> obpOidcUrl, "keycloak" -> keycloakUrl))
    }

    Scenario("only the providers named are listed") {
      setPropsValues("oauth2.oidc_provider" -> "obp-oidc", "oauth2.obp_oidc.well_known" -> obpOidcUrl)
      providers(wellKnown().body) should equal(List("obp-oidc" -> obpOidcUrl))
    }

    Scenario("none lists no provider") {
      setPropsValues("oauth2.oidc_provider" -> "none")
      val response = wellKnown()
      response.code should equal(200)
      providers(response.body) should equal(Nil)
    }
  }

  Feature("The ResourceDoc of Get Well Known URIs shows what it answers") {

    Scenario("its example has the fields of a real answer: well_known_uris, each with provider and url") {
      setPropsValues("oauth2.oidc_provider" -> "obp-oidc", "oauth2.obp_oidc.well_known" -> obpOidcUrl)
      val answer = wellKnown().body
      val docs = makeGetRequest((v5_1_0_Request / "resource-docs" / "v5.1.0" / "obp").GET <<? List("functions" -> "getOAuth2ServerWellKnown"))
      docs.code should equal(200)
      val example = (docs.body \ "resource_docs").children.map(_ \ "success_response_body").headOption.getOrElse(JNothing)
      fieldNames(example) should equal(fieldNames(answer))
      (example \ "jwks_uris") should equal(JNothing)
      providers(example) should not be empty
      // Every provider, in the example and in the answer, has the same fields
      ((example \ "well_known_uris").children ++ (answer \ "well_known_uris").children).map(fieldNames).toSet should equal(Set(Set("provider", "url")))
    }
  }
}

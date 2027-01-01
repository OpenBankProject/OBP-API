/**
Open Bank Project - API
Copyright (C) 2011-2019, TESOBE GmbH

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
TESOBE GmbH
Osloer Strasse 16/17
Berlin 13359, Germany

This product includes software developed at
TESOBE (http://www.tesobe.com/)
  */
package code.api.v6_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.util.APIUtil
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic
import code.api.util.APIUtil.OAuth._
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic


class AppDirectoryTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint extends Tag(nameOf(Implementations6_0_0.getAppDirectory))

  Feature("Get App Directory v6.0.0") {

    Scenario("We get app directory without authentication - should succeed", VersionOfApi, ApiEndpoint) {
      When("We call the apps-directory endpoint without authentication")
      val request = (v6_0_0_Request / "app-directory").GET
      val response = makeGetRequest(request)

      Then("We should get a 200")
      response.code should equal(200)
    }

    Scenario("We get app directory with authentication - should also succeed", VersionOfApi, ApiEndpoint) {
      When("We call the apps-directory endpoint with authentication")
      val request = (v6_0_0_Request / "app-directory").GET <@(user1)
      val response = makeGetRequest(request)

      Then("We should get a 200")
      response.code should equal(200)
    }

    Scenario("Response only contains public_*_url keys", VersionOfApi, ApiEndpoint) {
      When("We call the apps-directory endpoint")
      val request = (v6_0_0_Request / "app-directory").GET
      val response = makeGetRequest(request)

      Then("We should get a 200")
      response.code should equal(200)

      And("Every returned key should match public_*_url pattern")
      val props = (response.body \ "app_directory").children
      props.foreach { prop =>
        val name = (prop \ "name").extractAs[String]
        withClue(s"Key '$name' should match public_*_url: ") {
          name should startWith("public_")
          name should endWith("_url")
        }
      }
    }

    Scenario("Response does not contain sensitive keywords in keys", VersionOfApi, ApiEndpoint) {
      When("We call the apps-directory endpoint")
      val request = (v6_0_0_Request / "app-directory").GET
      val response = makeGetRequest(request)

      Then("We should get a 200")
      response.code should equal(200)

      And("No key should contain any sensitive keyword")
      val props = (response.body \ "app_directory").children
      props.foreach { prop =>
        val name = (prop \ "name").extractAs[String].toLowerCase
        APIUtil.sensitiveKeywords.foreach { keyword =>
          name should not include(keyword)
        }
      }
    }

    Scenario("Response does not contain sensitive keywords in values", VersionOfApi, ApiEndpoint) {
      When("We call the apps-directory endpoint")
      val request = (v6_0_0_Request / "app-directory").GET
      val response = makeGetRequest(request)

      Then("We should get a 200")
      response.code should equal(200)

      And("No value should contain any sensitive keyword (must be masked or excluded)")
      val props = (response.body \ "app_directory").children
      props.foreach { prop =>
        val value = (prop \ "value").extractAs[String].toLowerCase
        if (value != "****") {
          APIUtil.sensitiveKeywords.foreach { keyword =>
            value should not include(keyword)
          }
        }
      }
    }

    Scenario("Response does not expose internal infrastructure props", VersionOfApi, ApiEndpoint) {
      When("We call the apps-directory endpoint")
      val request = (v6_0_0_Request / "app-directory").GET
      val response = makeGetRequest(request)

      Then("We should get a 200")
      response.code should equal(200)

      And("Internal infrastructure keys should not be present")
      val props = (response.body \ "app_directory").children
      val names = props.map(p => (p \ "name").extractAs[String])
      names should not contain("connector")
      names should not contain("write_metrics")
      names should not contain("db.driver")
      names should not contain("cache.redis.url")
      names should not contain("cache.redis.port")
      names should not contain("mail.smtp.host")
      names should not contain("es.metrics.host")
    }
  }

  Feature("App Directory unit-level checks v6.0.0") {

    Scenario("maskSensitivePropValue masks keys containing sensitive keywords", VersionOfApi, ApiEndpoint) {
      APIUtil.maskSensitivePropValue("db_password", "mysecretpw") should equal("****")
      APIUtil.maskSensitivePropValue("oauth_token_url", "https://example.com") should equal("****")
      APIUtil.maskSensitivePropValue("api_secret", "abc123") should equal("****")
      APIUtil.maskSensitivePropValue("jdbc_connection", "jdbc:postgresql://localhost") should equal("****")
      APIUtil.maskSensitivePropValue("some_passphrase", "value") should equal("****")
      APIUtil.maskSensitivePropValue("my_credential", "value") should equal("****")
      APIUtil.maskSensitivePropValue("authorization_header", "Bearer xyz") should equal("****")
    }

    Scenario("maskSensitivePropValue masks values containing sensitive keywords", VersionOfApi, ApiEndpoint) {
      APIUtil.maskSensitivePropValue("some_prop", "contains_password_here") should equal("****")
      APIUtil.maskSensitivePropValue("some_prop", "jdbc:postgresql://localhost") should equal("****")
    }

    Scenario("maskSensitivePropValue does not mask safe values", VersionOfApi, ApiEndpoint) {
      APIUtil.maskSensitivePropValue("hostname", "https://api.example.com") should equal("https://api.example.com")
      APIUtil.maskSensitivePropValue("webui_api_explorer_url", "https://explorer.example.com") should equal("https://explorer.example.com")
      APIUtil.maskSensitivePropValue("api_port", "8080") should equal("8080")
    }

    Scenario("getAppDiscoveryPairs only returns public_*_url keys", VersionOfApi, ApiEndpoint) {
      val pairs = APIUtil.getAppDiscoveryPairs
      pairs.foreach { case (key, _) =>
        withClue(s"Key '$key' should match public_*_url: ") {
          key should startWith("public_")
          key should endWith("_url")
        }
      }
    }

    Scenario("getAppDiscoveryPairs does not return keys with sensitive keywords", VersionOfApi, ApiEndpoint) {
      val pairs = APIUtil.getAppDiscoveryPairs
      pairs.foreach { case (key, _) =>
        APIUtil.sensitiveKeywords.foreach { keyword =>
          withClue(s"Key '$key' should not contain sensitive keyword '$keyword': ") {
            key.toLowerCase should not include(keyword)
          }
        }
      }
    }

    Scenario("getAppDiscoveryPairs values are never raw sensitive data", VersionOfApi, ApiEndpoint) {
      val pairs = APIUtil.getAppDiscoveryPairs
      pairs.foreach { case (key, value) =>
        if (value != "****") {
          APIUtil.sensitiveKeywords.foreach { keyword =>
            withClue(s"Value for key '$key' should not contain sensitive keyword '$keyword': ") {
              value.toLowerCase should not include(keyword)
            }
          }
        }
      }
    }

    Scenario("publicAppUrlPropNames contains expected app URLs", VersionOfApi, ApiEndpoint) {
      APIUtil.publicAppUrlPropNames should contain("public_obp_api_url")
      APIUtil.publicAppUrlPropNames should contain("public_obp_portal_url")
      APIUtil.publicAppUrlPropNames should contain("public_obp_api_explorer_url")
      APIUtil.publicAppUrlPropNames should contain("public_obp_api_manager_url")
      APIUtil.publicAppUrlPropNames should contain("public_obp_cohort_url")
      APIUtil.publicAppUrlPropNames should contain("public_obp_sandbox_populator_url")
      APIUtil.publicAppUrlPropNames should contain("public_obp_conformator_url")
      APIUtil.publicAppUrlPropNames should contain("public_obp_hub_url")
      APIUtil.publicAppUrlPropNames should contain("public_obp_oidc_url")
      APIUtil.publicAppUrlPropNames should contain("public_keycloak_url")
      APIUtil.publicAppUrlPropNames should contain("public_obp_hola_url")
      APIUtil.publicAppUrlPropNames should contain("public_obp_mcp_url")
      APIUtil.publicAppUrlPropNames should contain("public_obp_opey_url")
      APIUtil.publicAppUrlPropNames should contain("public_obp_stripe_url")
    }

    Scenario("all publicAppUrlPropNames follow public_*_url convention", VersionOfApi, ApiEndpoint) {
      APIUtil.publicAppUrlPropNames.foreach { key =>
        withClue(s"Key '$key' should start with public_ and end with _url: ") {
          key should startWith("public_")
          key should endWith("_url")
        }
      }
    }

    Scenario("publicAppUrlPropNames do not include sensitive keys", VersionOfApi, ApiEndpoint) {
      // Words that contain sensitive substrings but are not themselves sensitive.
      // e.g. "keycloak" contains "key" but is just a product name.
      val whitelistedWords = List("keycloak")
      APIUtil.publicAppUrlPropNames.foreach { key =>
        APIUtil.sensitiveKeywords.foreach { keyword =>
          // Strip whitelisted words before checking for sensitive substrings
          val keyToCheck = whitelistedWords.foldLeft(key.toLowerCase) { (k, w) => k.replace(w, "") }
          withClue(s"Public URL key '$key' should not contain sensitive keyword '$keyword': ") {
            keyToCheck should not include(keyword)
          }
        }
      }
    }
  }

  Feature("Operator-set public app URLs in the App Directory") {

    Scenario("A public_*_url prop the code does not know is picked up from the props file or the environment", VersionOfApi, ApiEndpoint) {
      When("The operator sets a project's own app URL in the props file and another in the environment")
      val names = APIUtil.operatorPublicAppUrlPropNames(
        propsFileNames = List("public_my_app_url", "public_obp_portal_url", "hostname", "public_Bad-Name_url", "my_app_url"),
        environmentNames = List("OBP_PUBLIC_OTHER_APP_URL", "OBP_HOSTNAME", "PUBLIC_NO_PREFIX_URL", "OBP_PUBLIC_X_URL_EXTRA"),
        environmentPrefix = "OBP_"
      )

      Then("Both are listed, with the environment name turned into the prop name")
      names should contain("public_my_app_url")
      names should contain("public_other_app_url")

      And("A known prop set by the operator is listed too")
      names should contain("public_obp_portal_url")

      And("Names that are not public_*_url, or not written in lower case letters, digits and underscores, are not")
      names should not contain("hostname")
      names should not contain("public_Bad-Name_url")
      names should not contain("my_app_url")
      names should not contain("public_no_prefix_url")
      names should not contain("public_x_url_extra")
      names.size should equal(3)
    }
  }
}

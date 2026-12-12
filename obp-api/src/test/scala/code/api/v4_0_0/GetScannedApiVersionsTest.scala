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
package code.api.v4_0_0

import code.api.Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID
import code.api.util.ApiVersionUtils
import code.api.util.APIUtil
import org.json4s.jvalue2extractable
import code.api.util.ApiRole._
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import code.setup.PropsReset
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ListResult
import com.openbankproject.commons.util.{ApiVersion, ScannedApiVersion}
import org.scalatest.Tag

import scala.jdk.CollectionConverters._
import org.json4s.jvalue2extractable
class GetScannedApiVersionsTest extends V400ServerSetup with PropsReset {

  /**
   * Test tags
   * Example: To run tests with tag "getPermissions":
   * 	mvn test -D tagsToInclude
   *
   *  This is made possible by the scalatest maven plugin
   */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint extends Tag(nameOf(Implementations4_0_0.getScannedApiVersions))

  Feature("test props-api_disabled_versions,  Get all scanned API versions should works") {
    Scenario("We get all the scanned API versions with disabled versions filtered out", ApiEndpoint, VersionOfApi) {
      //  api_disabled_versions=[OBPv3.0.0,BGv1.3]
      setPropsValues("api_disabled_versions"-> "[OBPv3.0.0,BGv1.3]")
      Entitlement.entitlement.vend.addEntitlement(DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, resourceUser1.userId, CanCreateDynamicEntityDefinition.toString)
      When("We make a request v4.0.0")
      val request = (v4_0_0_Request / "api" / "versions").GET

      val response = makeGetRequest(request)
      Then("We should get a 200")
      response.code should equal(200)

      val listResult = response.body.extract[ListResult[List[ScannedApiVersion]]]
      val responseApiVersions = listResult.results
      // The same source the endpoint uses: the OBP versions plus the live ScannedApis scan.
      // Building this from ApiVersion.allScannedApiVersion would assert against the registry of
      // every ScannedApiVersion ever constructed, which is how six retired standards stayed on
      // the wire after their code was deleted.
      val scannedApiVersions = ApiVersionUtils.versions.filter { version =>
        version.urlPrefix.trim.nonEmpty && APIUtil.versionIsAllowed(version)
      }

      responseApiVersions should equal(scannedApiVersions)
      
      // Verify that disabled versions are not included
      responseApiVersions.exists(_.fullyQualifiedVersion == "OBPv3.0.0") should equal(false)
      responseApiVersions.exists(_.fullyQualifiedVersion == "BGv1.3") should equal(false)

    }
  }

  Feature("test props-api_enabled_versions,  Get all scanned API versions should works") {
    Scenario("We get all the scanned API versions with disabled versions filtered out", ApiEndpoint, VersionOfApi) {
      //  api_enabled_versions=[OBPv2.2.0,OBPv3.0.0,UKv2.0]
      setPropsValues("api_enabled_versions"-> "[OBPv2.2.0,OBPv3.0.0,UKv2.0,OBPv4.0.0]")
      Entitlement.entitlement.vend.addEntitlement(DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, resourceUser1.userId, CanCreateDynamicEntityDefinition.toString)
      When("We make a request v4.0.0")
      val request = (v4_0_0_Request / "api" / "versions").GET

      val response = makeGetRequest(request)
      Then("We should get a 200")
      response.code should equal(200)

      val listResult = response.body.extract[ListResult[List[ScannedApiVersion]]]
      val responseApiVersions = listResult.results
      // The same source the endpoint uses: the OBP versions plus the live ScannedApis scan.
      // Building this from ApiVersion.allScannedApiVersion would assert against the registry of
      // every ScannedApiVersion ever constructed, which is how six retired standards stayed on
      // the wire after their code was deleted.
      val scannedApiVersions = ApiVersionUtils.versions.filter { version =>
        version.urlPrefix.trim.nonEmpty && APIUtil.versionIsAllowed(version)
      }

      responseApiVersions should equal(scannedApiVersions)

      // Verify that disabled versions are not included
      responseApiVersions.exists(_.fullyQualifiedVersion == "OBPv2.2.0") should equal(true)
      responseApiVersions.exists(_.fullyQualifiedVersion == "OBPv3.0.0") should equal(true)
      responseApiVersions.exists(_.fullyQualifiedVersion == "UKv2.0") should equal(true)

    }
  }
  
  Feature("Get all scanned API versions should works") {

    Scenario("We get all the scanned API versions", ApiEndpoint, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, resourceUser1.userId, CanCreateDynamicEntityDefinition.toString)
      When("We make a request v4.0.0")
      val request = (v4_0_0_Request / "api" / "versions").GET

      val response = makeGetRequest(request)
      Then("We should get a 200")
      response.code should equal(200)

      val listResult = response.body.extract[ListResult[List[ScannedApiVersion]]]
      val responseApiVersions = listResult.results
      val scannedApiVersions = ApiVersionUtils.versions.filter { version =>
        version.urlPrefix.trim.nonEmpty
      }

      responseApiVersions should equal(scannedApiVersions)

    }
  }

}

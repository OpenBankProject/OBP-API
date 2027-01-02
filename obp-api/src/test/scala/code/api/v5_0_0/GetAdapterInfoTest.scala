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
package code.api.v5_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.util.ApiRole.canGetAdapterInfo
import org.json4s.jvalue2extractable
import code.api.util.ErrorMessages.{UserHasMissingRoles, AuthenticatedUserIsRequired}
import code.api.v3_0_0.AdapterInfoJsonV300
import code.api.v5_0_0.Http4s500.Implementations5_0_0
import code.api.util.APIUtil.OAuth._
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag
import org.json4s.jvalue2extractable

class GetAdapterInfoTest extends V500ServerSetup with DefaultUsers {

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v5_0_0.toString)
  object ApiEndpoint extends Tag(nameOf(Implementations5_0_0.getAdapterInfo))

  Feature("Get Adapter Info v5.0.0") {
    Scenario(s"$AuthenticatedUserIsRequired error case", ApiEndpoint, VersionOfApi) {
      When("We make a request v5.0.0")
      val request310 = (v5_0_0_Request / "adapter").GET
      val response310 = makeGetRequest(request310)
      Then("We should get a 401")
      response310.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response310.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
    Scenario(s"$UserHasMissingRoles error case", ApiEndpoint, VersionOfApi) {
      When("We make a request v5.0.0")
      val request310 = (v5_0_0_Request / "adapter").GET <@ (user1)
      val response310 = makeGetRequest(request310)
      Then("We should get a 403")
      response310.code should equal(403)
      And("error should be " + UserHasMissingRoles + canGetAdapterInfo)
      response310.body.extractAs[ErrorMessage].message should equal (UserHasMissingRoles + canGetAdapterInfo)
    }
    Scenario("We will try to get adapter info", ApiEndpoint, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canGetAdapterInfo.toString)
      When("We make a request v5.0.0")
      val request310 = (v5_0_0_Request / "adapter").GET <@ (user1)
      val response310 = makeGetRequest(request310)
      Then("We should get a 200")
      response310.code should equal(200)
      Then("We should get a 200")
      response310.code should equal(200)
      response310.body.extractAs[AdapterInfoJsonV500].name should equal("LocalMappedConnector")
      response310.body.extractAs[AdapterInfoJsonV500].total_duration >0 shouldBe(true)
    }
  }


}

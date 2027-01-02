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

package code.api.v4_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s.jvalue2monadic
import org.json4s.jvalue2extractable
import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages._
import code.api.util.ApiRole
import code.entitlement.Entitlement
import code.setup.APIResponse
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import com.openbankproject.commons.util.json
import org.json4s.JArray
import org.json4s.JString
import org.scalatest.Tag
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic

// Boots its own JVM with read_authentication_type_validation_requires_role forced true, via
// OBP_READ_AUTHENTICATION_TYPE_VALIDATION_REQUIRES_ROLE (see run_tests_parallel.sh and the CI job
// that runs this class in isolation). Same rationale as JsonSchemaValidationPublicPropTrueTest:
// the prop's effect is baked into Http4s400's ResourceDoc error list at object-initialization
// time, so it needs its own process to observe the true branch.
class AuthenticationTypeValidationPublicPropTrueTest extends V400ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object PropGatedPublicEndpoint extends Tag("PropGatedPublicEndpoint")

  private val mockOperationId = "MOCK_OPERATION_ID"

  private val allowedDirectLogin =
    """
      |["DirectLogin"]
      |""".stripMargin

  private def grantEntitlement(role: ApiRole) =
    Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, role.toString)

  private def addOneAuthenticationTypeValidation(allowedAuthTypes: String, operationId: String): APIResponse = {
    grantEntitlement(ApiRole.canCreateAuthenticationTypeValidation)
    val request = (v4_0_0_Request / "management" / "authentication-type-validations" / operationId).POST <@ user1
    val response = makePostRequest(request, allowedAuthTypes)
    response.code should equal(201)
    response
  }

  Feature(s"test GET /endpoints/authentication-type-validations version $VersionOfApi - read_authentication_type_validation_requires_role=true") {
    Scenario("Anonymous access is rejected when the prop requires authentication", PropGatedPublicEndpoint, VersionOfApi) {
      When("We make an anonymous request to the public endpoint")
      val request = (v4_0_0_Request / "endpoints" / "authentication-type-validations").GET
      val response = makeGetRequest(request)
      Then("We should get a 401")
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }

    // user2 deliberately: the setup below grants roles to user1, so asserting the 403 as user1
    // could not tell "the role is required" apart from "some role user1 already holds suffices".
    Scenario("Authenticated access without the role is rejected when the prop requires the role", PropGatedPublicEndpoint, VersionOfApi) {
      addOneAuthenticationTypeValidation(allowedDirectLogin, mockOperationId)

      When("We make an authenticated request as a user holding no entitlement")
      val request = (v4_0_0_Request / "endpoints" / "authentication-type-validations").GET <@ user2
      val response = makeGetRequest(request)
      Then("We should get a 403 naming the missing role")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should include(
        ApiRole.canGetAuthenticationTypeValidation.toString)
    }

    Scenario("Authenticated access with the role succeeds when the prop requires the role", PropGatedPublicEndpoint, VersionOfApi) {
      addOneAuthenticationTypeValidation(allowedDirectLogin, mockOperationId)
      grantEntitlement(ApiRole.canGetAuthenticationTypeValidation)

      When("We make an authenticated request as a user holding the role")
      val request = (v4_0_0_Request / "endpoints" / "authentication-type-validations").GET <@ user1
      val response = makeGetRequest(request)
      Then("We should get a 200")
      response.code should equal(200)
      val authTypeValidations = response.body \ "authentication_types_validations"
      authTypeValidations shouldBe a[JArray]
      val authTypeValidation = authTypeValidations(0)
      authTypeValidation \ "operation_id" should equal(JString(mockOperationId))
      authTypeValidation \ "allowed_authentication_types" should equal(json.parse(allowedDirectLogin))
    }
  }
}

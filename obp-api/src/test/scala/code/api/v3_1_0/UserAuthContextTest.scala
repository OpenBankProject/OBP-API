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
package code.api.v3_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import com.openbankproject.commons.model.ErrorMessage
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import com.openbankproject.commons.util.ApiVersion
import code.api.util.ErrorMessages._
import code.api.v3_1_0.Http4s310.Implementations3_1_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import scala.language.postfixOps

class UserAuthContextTest extends V310ServerSetup {
  private val authContextPath = "auth-context"

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v3_1_0.toString)
  object ApiEndpoint1 extends Tag("createUserAuthContext")
  object ApiEndpoint2 extends Tag("getUserAuthContexts")
  object ApiEndpoint3 extends Tag(nameOf(Implementations3_1_0.deleteUserAuthContexts))
  object ApiEndpoint4 extends Tag(nameOf(Implementations3_1_0.deleteUserAuthContextById))

  val postUserAuthContextJson = SwaggerDefinitionsJSON.postUserAuthContextJson
  val postUserAuthContextJson2 = SwaggerDefinitionsJSON.postUserAuthContextJson.copy(key="TOKEN")

  Feature("Add/Get/Delete User Auth Context v3.1.0") {
    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("We will call the Add endpoint without a user credentials", ApiEndpoint1, VersionOfApi) {
      // When("We make a request v3.1.0")
      // val request310 = (v3_1_0_Request / "users" / userId1.value / "auth-context").POST
      // val response310 = makePostRequest(request310, write(postUserAuthContextJson))
      // Then("We should get a 401")
      // response310.code should equal(401)
      // And("error should be " + AuthenticatedUserIsRequired)
      // response310.body.extract[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    // }
    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("We will call the Add endpoint without a proper role", ApiEndpoint1, VersionOfApi) {
      // When("We make a request v3.1.0")
      // val request310 = (v3_1_0_Request / "users" / userId1.value / "auth-context").POST <@(user1)
      // val response310 = makePostRequest(request310, write(postUserAuthContextJson))
      // Then("We should get a 403")
      // response310.code should equal(403)
      // And("error should be " + UserHasMissingRoles + CanCreateUserAuthContext)
      // response310.body.extract[ErrorMessage].message should equal (UserHasMissingRoles + CanCreateUserAuthContext)
    // }

    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("We will call the Get endpoint without a user credentials", ApiEndpoint2, VersionOfApi) {
      // When("We make a request v3.1.0")
      // val request310 = (v3_1_0_Request / "users" / userId1.value / "auth-context").GET
      // val response310 = makeGetRequest(request310)
      // Then("We should get a 401")
      // response310.code should equal(401)
      // And("error should be " + AuthenticatedUserIsRequired)
      // response310.body.extract[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    // }
    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("We will call the Get endpoint without a proper role", ApiEndpoint2, VersionOfApi) {
      // When("We make a request v3.1.0")
      // val request310 = (v3_1_0_Request / "users" / userId1.value / "auth-context").GET <@(user1)
      // val response310 = makeGetRequest(request310)
      // Then("We should get a 403")
      // response310.code should equal(403)
      // And("error should be " + UserHasMissingRoles + CanGetUserAuthContext)
      // response310.body.extract[ErrorMessage].message should equal (UserHasMissingRoles + CanGetUserAuthContext)
    // }

    Scenario("We will call the deleteUserAuthContexts endpoint without a user credentials", ApiEndpoint3, VersionOfApi) {
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "users" / userId1.value / authContextPath).DELETE
      val response310 = makeDeleteRequest(request310)
      Then("We should get a 401")
      response310.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response310.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
    Scenario("We will call the deleteUserAuthContexts endpoint without a proper role", ApiEndpoint3, VersionOfApi) {
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "users" / userId1.value / authContextPath).DELETE <@(user1)
      val response310 = makeDeleteRequest(request310)
      Then("We should get a 403")
      response310.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanDeleteUserAuthContext)
      response310.body.extractAs[ErrorMessage].message should equal (UserHasMissingRoles + CanDeleteUserAuthContext)
    }

    Scenario("We will call the deleteUserAuthContextById endpoint without a user credentials", ApiEndpoint4, VersionOfApi) {
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "users" / userId1.value / authContextPath/ "userAuthContextId").DELETE
      val response310 = makeDeleteRequest(request310)
      Then("We should get a 401")
      response310.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response310.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
    Scenario("We will call the deleteUserAuthContextById endpoint without a proper role", ApiEndpoint4, VersionOfApi) {
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "users" / userId1.value / authContextPath / "userAuthContextId").DELETE <@(user1)
      val response310 = makeDeleteRequest(request310)
      Then("We should get a 403")
      response310.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanDeleteUserAuthContext)
      response310.body.extractAs[ErrorMessage].message should equal (UserHasMissingRoles + CanDeleteUserAuthContext)
    }

    // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
    // Commented out: this scenario only exercises an endpoint that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
    // Scenario("We will call the Add, Get and Delete endpoints with user credentials and role", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, VersionOfApi) {
      // When("We try to create the UserAuthContext v3.1.0")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanCreateUserAuthContext.toString)
      // val requestUserAuthContext310 = (v3_1_0_Request / "users" / userId1.value / "auth-context").POST <@(user1)
      // val responseUserAuthContext310 = makePostRequest(requestUserAuthContext310, write(postUserAuthContextJson))
      // Then("We should get a 201")
      // responseUserAuthContext310.code should equal(201)
      // val customerJson = responseUserAuthContext310.body.extract[UserAuthContextJson]

      // When("We try to create the UserAuthContext v3.1.0")
      // val successReq = (v3_1_0_Request / "users" / userId1.value / "auth-context").POST <@(user1)
      // val successRes = makePostRequest(successReq, write(postUserAuthContextJson2))
      // Then("We should get a 201")
      // successRes.code should equal(201)
      // successRes.body.extract[UserAuthContextJson]

      // When("We try to make the GET request v3.1.0")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetUserAuthContext.toString)
      // val successGetReq = (v3_1_0_Request / "users" / userId1.value / "auth-context").GET <@(user1)
      // val successGetRes = makeGetRequest(successGetReq)
      // Then("We should get a 200")
      // successGetRes.code should equal(200)
      // val userAuthContexts = successGetRes.body.extract[UserAuthContextsJson]
      // userAuthContexts.user_auth_contexts.map(_.user_id).forall(userId1.value ==) shouldBe (true)

      // When("We try to make the DELETE request v3.1.0")
      // Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanDeleteUserAuthContext.toString)
      // val existsUserAuthContextId = userAuthContexts.user_auth_contexts.head.user_auth_context_id
      // val successDeleteReq = (v3_1_0_Request / "users" / userId1.value / "auth-context" / existsUserAuthContextId).DELETE <@(user1)
      // val successDeleteRes = makeDeleteRequest(successDeleteReq)
      // Then("We should get a 200")
      // successDeleteRes.code should equal(200)

      // When("We try to make the DELETE request v3.1.0")
      // makePostRequest(requestUserAuthContext310, write(postUserAuthContextJson)) // add a new UserAuthContext to do delete
      // val successDeleteUserAuthContextsReq = (v3_1_0_Request / "users" / userId1.value / "auth-context").DELETE <@(user1)
      // val successDeleteUserAuthContextsRes = makeDeleteRequest(successDeleteUserAuthContextsReq)
      // Then("We should get a 200")
      // successDeleteUserAuthContextsRes.code should equal(200)
    // }
  }
}

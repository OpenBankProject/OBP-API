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

package code.api.v6_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.Constant
import code.api.util.APIUtil.OAuth._
import code.api.util.{CallContext, ErrorMessages}
import code.api.util.ApiRole.CanVerifyUserCredentials
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import code.bankconnectors.Connector
import code.entitlement.Entitlement
import code.loginattempts.LoginAttempt
import code.model.dataAccess.AuthUser
import code.setup.DefaultUsers
import code.util.Helper.MdcLoggable
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{ErrorMessage, InboundExternalUser}
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.common.{Box, Empty, Full}
import org.json4s.native.Serialization.write
import net.liftweb.util.Helpers.randomString
import org.scalatest.Tag

/**
 * Test suite for verifying external user credentials via a mocked connector.
 *
 * This is a separate test class because it swaps the global Connector to mock
 * checkExternalUserCredentials — which would interfere with local-auth tests
 * in VerifyUserCredentialsTest.
 */
class VerifyExternalUserCredentialsTest extends V600ServerSetup with DefaultUsers {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint extends Tag(nameOf(Implementations6_0_0.verifyUserCredentials))

  val externalProvider = "mock_external_provider"
  val externalUsername = "ext_user_" + randomString(8).toLowerCase
  val externalPassword = "ExternalPassword123!"
  val externalEmail = externalUsername + "@external.example.com"

  // Mock connector that only overrides checkExternalUserCredentials.
  // Accepts one known username+password pair; rejects everything else.
  object MockExternalAuthConnector extends Connector with MdcLoggable {
    implicit override val nameOfConnector: String = "MockExternalAuthConnector"

    override def checkExternalUserCredentials(
      username: String,
      password: String,
      callContext: Option[CallContext]
    ): Box[InboundExternalUser] = {
      if (username == externalUsername && password == externalPassword) {
        Full(InboundExternalUser(
          aud = "",
          exp = "",
          iat = "",
          iss = externalProvider,
          sub = externalUsername,
          azp = None,
          email = Some(externalEmail),
          emailVerified = Some("true"),
          name = Some("External Test User")
        ))
      } else {
        Empty
      }
    }
  }

  override def beforeAll(): Unit = {
    super.beforeAll()
    Connector.connector.default.set(MockExternalAuthConnector)
  }

  override def afterAll(): Unit = {
    Connector.connector.default.set(Connector.buildOne)
    LoginAttempt.resetBadLoginAttempts(externalProvider, externalUsername)
    super.afterAll()
  }

  Feature(s"Verify External User Credentials - POST /obp/v6.0.0/users/verify-credentials - $VersionOfApi") {

    Scenario("Successfully verify external user credentials via connector", ApiEndpoint, VersionOfApi) {
      setPropsValues("connector.user.authentication" -> "true")
      val addedEntitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanVerifyUserCredentials.toString)

      When("We verify valid external credentials")
      val postJson = Map(
        "username" -> externalUsername,
        "password" -> externalPassword,
        "provider" -> externalProvider
      )
      val request = (v6_0_0_Request / "users" / "verify-credentials").POST <@ (user1)
      val response = try {
        makePostRequest(request, write(postJson))
      } finally {
        Entitlement.entitlement.vend.deleteEntitlement(addedEntitlement)
      }

      Then("We should get a 200")
      response.code should equal(200)

      And("The response should contain the external user details")
      val json = response.body
      (json \ "username").extractAs[String] should equal(externalUsername)
      (json \ "provider").extractAs[String] should equal(externalProvider)
    }

    Scenario("Fail to verify external user with wrong password", ApiEndpoint, VersionOfApi) {
      val addedEntitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanVerifyUserCredentials.toString)

      When("We verify external credentials with wrong password")
      val postJson = Map(
        "username" -> externalUsername,
        "password" -> "WrongPassword!",
        "provider" -> externalProvider
      )
      val request = (v6_0_0_Request / "users" / "verify-credentials").POST <@ (user1)
      val response = try {
        makePostRequest(request, write(postJson))
      } finally {
        LoginAttempt.resetBadLoginAttempts(externalProvider, externalUsername)
        Entitlement.entitlement.vend.deleteEntitlement(addedEntitlement)
      }

      Then("We should get a 401")
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should include("OBP-20004")
    }

    Scenario("Successful external login should reset bad login attempts for that provider", ApiEndpoint, VersionOfApi) {
      setPropsValues("connector.user.authentication" -> "true")
      
      val addedEntitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanVerifyUserCredentials.toString)

      try {
        LoginAttempt.resetBadLoginAttempts(externalProvider, externalUsername)

        When("We first trigger some failed attempts with wrong password")
        for (_ <- 1 to 3) {
          val postJson = Map(
            "username" -> externalUsername,
            "password" -> "WrongPassword!",
            "provider" -> externalProvider
          )
          val request = (v6_0_0_Request / "users" / "verify-credentials").POST <@ (user1)
          makePostRequest(request, write(postJson))
        }

        Then("Bad login attempts should be > 0")
        val attemptsBefore = LoginAttempt.getOrCreateBadLoginStatus(
          externalProvider, externalUsername
        ).map(_.badAttemptsSinceLastSuccessOrReset).openOr(0)
        attemptsBefore should be > 0

        When("We then successfully authenticate with correct credentials")
        val postJson = Map(
          "username" -> externalUsername,
          "password" -> externalPassword,
          "provider" -> externalProvider
        )
        val request = (v6_0_0_Request / "users" / "verify-credentials").POST <@ (user1)
        val response = makePostRequest(request, write(postJson))

        Then("We should get a 200")
        response.code should equal(200)

        And("Bad login attempts should have been reset to zero")
        val attemptsAfter = LoginAttempt.getOrCreateBadLoginStatus(
          externalProvider, externalUsername
        ).map(_.badAttemptsSinceLastSuccessOrReset).openOr(0)
        attemptsAfter should equal(0)
      } finally {
        LoginAttempt.resetBadLoginAttempts(externalProvider, externalUsername)
        Entitlement.entitlement.vend.deleteEntitlement(addedEntitlement)
      }
    }

    Scenario("External user should be locked after too many failed attempts", ApiEndpoint, VersionOfApi) {
      // max.bad.login.attempts defaults to 5, locking triggers at > 5 (i.e. 6+).
      // After locking, even correct credentials should fail.
      val addedEntitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanVerifyUserCredentials.toString)

      try {
        LoginAttempt.resetBadLoginAttempts(externalProvider, externalUsername)

        When("We fire 7 failed login attempts to exceed the lock threshold")
        for (_ <- 1 to 7) {
          val postJson = Map(
            "username" -> externalUsername,
            "password" -> "WrongPassword!",
            "provider" -> externalProvider
          )
          val request = (v6_0_0_Request / "users" / "verify-credentials").POST <@ (user1)
          makePostRequest(request, write(postJson))
        }

        Then("The external user should now be locked")
        LoginAttempt.userIsLocked(externalProvider, externalUsername) should be(true)

        When("We try to authenticate with correct credentials")
        val postJson = Map(
          "username" -> externalUsername,
          "password" -> externalPassword,
          "provider" -> externalProvider
        )
        val request = (v6_0_0_Request / "users" / "verify-credentials").POST <@ (user1)
        val response = makePostRequest(request, write(postJson))

        Then("We should get a 401 because the account is locked")
        response.code should equal(401)
      } finally {
        LoginAttempt.resetBadLoginAttempts(externalProvider, externalUsername)
        Entitlement.entitlement.vend.deleteEntitlement(addedEntitlement)
      }
    }

    Scenario("External user locking should not lock local user with same username", ApiEndpoint, VersionOfApi) {
      // Lock the external user, then verify the local user is unaffected.
      val localPassword = "LocalPassword123!"
      val localUser = AuthUser(
        email = externalUsername + "@local.example.com",
        username = externalUsername,
        validated = true,
        firstName = "Local",
        lastName = "User",
        provider = Constant.localIdentityProvider).withPassword(localPassword).saveMe()

      val addedEntitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanVerifyUserCredentials.toString)

      try {
        LoginAttempt.resetBadLoginAttempts(Constant.localIdentityProvider, externalUsername)
        LoginAttempt.resetBadLoginAttempts(externalProvider, externalUsername)

        When("We lock the external user by firing 7 failed attempts")
        for (_ <- 1 to 7) {
          val postJson = Map(
            "username" -> externalUsername,
            "password" -> "WrongPassword!",
            "provider" -> externalProvider
          )
          val request = (v6_0_0_Request / "users" / "verify-credentials").POST <@ (user1)
          makePostRequest(request, write(postJson))
        }

        Then("The external user should be locked")
        LoginAttempt.userIsLocked(externalProvider, externalUsername) should be(true)

        And("The local user should NOT be locked")
        LoginAttempt.userIsLocked(Constant.localIdentityProvider, externalUsername) should be(false)

        And("The local user should still authenticate successfully")
        val localPostJson = Map(
          "username" -> externalUsername,
          "password" -> localPassword,
          "provider" -> Constant.localIdentityProvider
        )
        val localRequest = (v6_0_0_Request / "users" / "verify-credentials").POST <@ (user1)
        val localResponse = makePostRequest(localRequest, write(localPostJson))
        localResponse.code should equal(200)
      } finally {
        LoginAttempt.resetBadLoginAttempts(Constant.localIdentityProvider, externalUsername)
        LoginAttempt.resetBadLoginAttempts(externalProvider, externalUsername)
        localUser.delete_!
        Entitlement.entitlement.vend.deleteEntitlement(addedEntitlement)
      }
    }

    Scenario("External auth failure should not affect local user with same username", ApiEndpoint, VersionOfApi) {
      // Create a local user with the same username as the external user
      val localPassword = "LocalPassword123!"
      val localUser = AuthUser(
        email = externalUsername + "@local.example.com",
        username = externalUsername,
        validated = true,
        firstName = "Local",
        lastName = "User",
        provider = Constant.localIdentityProvider).withPassword(localPassword).saveMe()

      val addedEntitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanVerifyUserCredentials.toString)

      try {
        LoginAttempt.resetBadLoginAttempts(Constant.localIdentityProvider, externalUsername)
        LoginAttempt.resetBadLoginAttempts(externalProvider, externalUsername)

        val localAttemptsBefore = LoginAttempt.getOrCreateBadLoginStatus(
          Constant.localIdentityProvider, externalUsername
        ).map(_.badAttemptsSinceLastSuccessOrReset).openOr(0)

        When("We fail to verify external credentials with wrong password")
        val postJson = Map(
          "username" -> externalUsername,
          "password" -> "WrongPassword!",
          "provider" -> externalProvider
        )
        val request = (v6_0_0_Request / "users" / "verify-credentials").POST <@ (user1)
        val response = makePostRequest(request, write(postJson))

        Then("We should get a 401")
        response.code should equal(401)

        And("The local user's bad login attempts should NOT have increased")
        val localAttemptsAfter = LoginAttempt.getOrCreateBadLoginStatus(
          Constant.localIdentityProvider, externalUsername
        ).map(_.badAttemptsSinceLastSuccessOrReset).openOr(0)
        localAttemptsAfter should equal(localAttemptsBefore)

        And("The local user should still authenticate successfully")
        val localPostJson = Map(
          "username" -> externalUsername,
          "password" -> localPassword,
          "provider" -> Constant.localIdentityProvider
        )
        val localRequest = (v6_0_0_Request / "users" / "verify-credentials").POST <@ (user1)
        val localResponse = makePostRequest(localRequest, write(localPostJson))
        localResponse.code should equal(200)
      } finally {
        LoginAttempt.resetBadLoginAttempts(Constant.localIdentityProvider, externalUsername)
        LoginAttempt.resetBadLoginAttempts(externalProvider, externalUsername)
        localUser.delete_!
        Entitlement.entitlement.vend.deleteEntitlement(addedEntitlement)
      }
    }
  }
}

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

package code.api

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.Constant.localIdentityProvider
import code.api.util.ErrorMessages
import code.api.util.ErrorMessages._
import code.api.v2_0_0.Http4s200.Implementations2_0_0
import code.api.v3_0_0.Http4s300.Implementations3_0_0
import code.api.v3_0_0.UserJsonV300
import code.consumer.Consumers
import code.loginattempts.LoginAttempt
import code.model.dataAccess.AuthUser
import code.setup.{APIResponse, ServerSetup, TestPasswordConfig}
import code.userlocks.UserLocksProvider
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.JsonAST.{JArray, JField, JObject, JString}
import net.liftweb.util.Helpers._
import org.scalatest.{BeforeAndAfter, Tag}



class DirectLoginTest extends ServerSetup with BeforeAndAfter {

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi200 extends Tag(ApiVersion.v2_0_0.toString)
  object VersionOfApi300 extends Tag(ApiVersion.v3_0_0.toString)
  object ApiEndpoint1 extends Tag("getCurrentUser")
  object ApiEndpoint2 extends Tag(nameOf(Implementations3_0_0.getCurrentUser))

  val KEY = randomString(40).toLowerCase
  val SECRET = randomString(40).toLowerCase
  val EMAIL = randomString(10).toLowerCase + "@example.com"
  val USERNAME = "username with spaces"
  val NO_EXISTING_PW = TestPasswordConfig.INVALID_PASSWORD
  val VALID_PW = TestPasswordConfig.VALID_PASSWORD

  val KEY_DISABLED = randomString(40).toLowerCase
  val SECRET_DISABLED = randomString(40).toLowerCase
  val EMAIL_DISABLED = randomString(10).toLowerCase + "@example.com"
  val USERNAME_DISABLED = randomString(10).toLowerCase
  val PASSWORD_DISABLED = randomString(20)

  before {
    // TestPasswordConfig.VALID_PASSWORD is generated per JVM unless pinned in props, and
    // ServerSetup preserves AuthUser rows across suites and runs. So an existing row created by
    // an earlier JVM carries a password this run does not know: reset it instead of skipping.
    AuthUser.findByUsername(USERNAME) match {
      case net.liftweb.common.Full(existing) =>
        AuthUser.update(existing.withPassword(VALID_PW).copy(validated = true))
      case _ =>
        AuthUser(
          email = EMAIL,
          username = USERNAME,
          validated = true,
          firstName = randomString(10),
          lastName = randomString(10)).withPassword(VALID_PW).saveMe()
    }

    if (Consumers.consumers.vend.getConsumerByConsumerKey(KEY).isEmpty)
      Consumers.consumers.vend.createConsumer(
        Some(KEY), Some(SECRET), Some(true), Some("test application"), None, Some("description"), Some("eveline@example.com"), None,None,None,None,None).openOrThrowException(attemptedToOpenAnEmptyBox)


    if (AuthUser.findByUsername(USERNAME_DISABLED).isEmpty)
      AuthUser(
        email = EMAIL_DISABLED,
        username = USERNAME_DISABLED,
        validated = true,
        firstName = randomString(10),
        lastName = randomString(10)).withPassword(PASSWORD_DISABLED).saveMe()

    if (Consumers.consumers.vend.getConsumerByConsumerKey(KEY_DISABLED).isEmpty)
      Consumers.consumers.vend.createConsumer(Some(KEY_DISABLED), Some(SECRET_DISABLED), Some(false), Some("test application disabled"), None, Some("description"), Some("eveline@example.com"), None, 
        None, None,None, None).openOrThrowException(attemptedToOpenAnEmptyBox)
  }

  val accessControlOriginHeader = ("Access-Control-Allow-Origin", "*")

  val invalidUsernamePasswordHeader = ("Authorization", ("DirectLogin username=\"notExistingUser\", " +
    "password=%s, consumer_key=%s").format(NO_EXISTING_PW, KEY))

  val invalidUsernamePasswordCharaterHeader = ("Authorization", ("DirectLogin username=\" a#s \", " +
    "password=%s, consumer_key=%s").format(NO_EXISTING_PW, KEY))

  val validUsernameInvalidPasswordHeader = ("Authorization", ("DirectLogin username=%s," +
    "password=%s, consumer_key=%s").format(USERNAME, NO_EXISTING_PW, KEY))

  val invalidConsumerKeyHeader = ("Authorization", ("DirectLogin username=%s, " +
    "password=%s, consumer_key=%s").format(USERNAME, VALID_PW, "invalid"))

  val validDeprecatedHeader = ("Authorization", "DirectLogin username=%s, password=%s, consumer_key=%s".
    format(USERNAME, VALID_PW, KEY))

  val validHeader = ("DirectLogin", "username=%s, password=%s, consumer_key=%s".
    format(USERNAME, VALID_PW, KEY))

  val disabledConsumerValidHeader = ("Authorization", "DirectLogin username=%s, password=%s, consumer_key=%s".
    format(USERNAME_DISABLED, PASSWORD_DISABLED, KEY_DISABLED))

  val invalidUsernamePasswordCharaterHeaders = List(accessControlOriginHeader, invalidUsernamePasswordCharaterHeader)

  val invalidUsernamePasswordHeaders = List(accessControlOriginHeader, invalidUsernamePasswordHeader)

  val validUsernameInvalidPasswordHeaders = List(accessControlOriginHeader, validUsernameInvalidPasswordHeader)

  val invalidConsumerKeyHeaders = List(accessControlOriginHeader, invalidConsumerKeyHeader)

  val validHeaders = List(accessControlOriginHeader, validHeader, ("Authorization", "Basic 123456"))
  val validDeprecatedHeaders = List(accessControlOriginHeader, validDeprecatedHeader)

  val disabledConsumerKeyHeaders = List(accessControlOriginHeader, disabledConsumerValidHeader)

  def directLoginRequest = baseRequest / "my" / "logins" / "direct"

  Feature("DirectLogin") {
    Scenario("Invalid auth header") {

      //setupUserAndConsumer

      Given("the app we are testing is registered and active")
      Then("We should be able to find it")
      //val consumers =  OBPConsumer.findAll()
      //assert(registeredApplication(KEY) == true)

      When("we try to login without an Authorization header")
      val request = directLoginRequest
      val response = makePostRequestAdditionalHeader(request, "", List(accessControlOriginHeader))

      Then("We should get a 400 - Bad Request")
      response.code should equal(400)
      assertResponse(response, ErrorMessages.MissingDirectLoginHeader)
    }

    Scenario("Invalid credentials") {

      //setupUserAndConsumer

      Given("the app we are testing is registered and active")
      Then("We should be able to find it")
      //assert(registeredApplication(KEY) == true)

      When("we try to login with an invalid username/password")
      val request = directLoginRequest
      val response = makePostRequestAdditionalHeader(request, "", invalidUsernamePasswordHeaders)

      Then("We should get a 401 - Unauthorized")
      response.code should equal(401)
      assertResponse(response, ErrorMessages.InvalidLoginCredentials)
    }

    Scenario("Invalid Characters") {
      When("we try to login with an invalid username Characters and invalid password Characters")
      val request = directLoginRequest
      val response = makePostRequestAdditionalHeader(request, "", invalidUsernamePasswordCharaterHeaders)

      Then("We should get a 400 - Invalid Characters")
      response.code should equal(400)
      assertResponse(response, ErrorMessages.InvalidValueCharacters)
    }

    Scenario("valid Username, invalid password, login in too many times. The username will be locked") {
      When("login with an valid username and invalid password, failed more than 5 times.")
      val request = directLoginRequest
      var response = makePostRequestAdditionalHeader(request, "", validUsernameInvalidPasswordHeaders)

      response = makePostRequestAdditionalHeader(request, "", validUsernameInvalidPasswordHeaders)
      response = makePostRequestAdditionalHeader(request, "", validUsernameInvalidPasswordHeaders)
      response = makePostRequestAdditionalHeader(request, "", validUsernameInvalidPasswordHeaders)
      response = makePostRequestAdditionalHeader(request, "", validUsernameInvalidPasswordHeaders)
      response = makePostRequestAdditionalHeader(request, "", validUsernameInvalidPasswordHeaders)
      response = makePostRequestAdditionalHeader(request, "", validUsernameInvalidPasswordHeaders)

      Then("We should get a 401 - the username has been locked")
      response.code should equal(401)
      assertResponse(response, ErrorMessages.UsernameHasBeenLocked)

      Then("We login in with the valid username and valid passpord, the username still be locked ")
      response = makePostRequestAdditionalHeader(request, "", validHeaders)
      Then("We should get a 401 - the username has been locked")
      response.code should equal(401)
      assertResponse(response, ErrorMessages.UsernameHasBeenLocked)

      Then("We unlock the username")
      LoginAttempt.resetBadLoginAttempts(localIdentityProvider, USERNAME)
    }

    Scenario("Consumer API key is disabled") {
      Given("The app we are testing is registered and disabled")
      When("We try to login with username/password")
      val request = directLoginRequest
      val response = makePostRequestAdditionalHeader(request, "", disabledConsumerKeyHeaders)
      Then("We should get a 401")
      response.code should equal(401)
      assertResponse(response, ErrorMessages.InvalidConsumerKey)
    }

    Scenario("The per-IP login rate limit refuses DirectLogin once the caller's IP is over it") {
      Given("the login rate limit in enforce mode, with a low per-IP limit and a high per-account one")
      setPropsValues(
        "auth.rate_limit.enabled" -> "true",
        "auth.rate_limit.mode" -> "enforce",
        "auth.rate_limit.per_ip.per_minute" -> "2",
        "auth.rate_limit.per_ip.per_hour" -> "1000",
        "auth.rate_limit.per_user.per_minute" -> "1000"
      )

      When("one IP tries three different unknown usernames")
      // each attempt uses a new username, so only the per-IP limit can refuse it
      val responses = (1 to 3).map { _ =>
        val header = ("DirectLogin", "username=%s, password=%s, consumer_key=%s".format(
          "ratelimit_" + randomString(10).toLowerCase, NO_EXISTING_PW, KEY))
        makePostRequestAdditionalHeader(directLoginRequest, "", List(accessControlOriginHeader, header))
      }

      Then("the third attempt is refused with 429 TooManyRequestsAuth")
      responses.last.code should equal(429)
      assertResponse(responses.last, ErrorMessages.TooManyRequestsAuth)
    }

    Scenario("DirectLogin is refused, on both paths, when allow_direct_login is false") {
      Given("an instance where DirectLogin is turned off")
      setPropsValues("allow_direct_login" -> "false")

      When("valid credentials are posted, in the DirectLogin header only, to the unversioned and the v6.0.0 endpoint")
      val versionedRequest = baseRequest / "obp" / "v6.0.0" / "my" / "logins" / "direct"
      List(directLoginRequest, versionedRequest).foreach { request =>
        val response = makePostRequestAdditionalHeader(request, "", List(accessControlOriginHeader, validHeader))
        Then("each is refused with 403 DirectLoginIsDisabled and no token is issued")
        withClue(s"${request.url} ${org.json4s.native.JsonMethods.compact(org.json4s.native.JsonMethods.render(response.body))}") {
          response.code should equal(403)
          assertResponse(response, ErrorMessages.DirectLoginIsDisabled)
          (response.body \ "token") should equal(JNothing)
        }
      }
    }

    Scenario("The v6.0.0 endpoint issues a token when DirectLogin is allowed") {
      val response = makePostRequestAdditionalHeader(
        baseRequest / "obp" / "v6.0.0" / "my" / "logins" / "direct", "", validHeaders)
      response.code should equal(201)
      (response.body \ "token").extractAs[String].length should be > 0
    }

    Scenario("Missing DirectLogin header") {

      //setupUserAndConsumer

      Given("the app we are testing is registered and active")
      Then("We should be able to find it")
      //assert(registeredApplication(KEY) == true)

      When("we try to login with a missing DirectLogin header")
      val request = directLoginRequest
      val response = makePostRequest(request,"")

      Then("We should get a 400 - Bad Request")
      response.code should equal(400)
      assertResponse(response, ErrorMessages.MissingDirectLoginHeader)
    }

    Scenario("Login without consumer key") {

      //setupUserAndConsumer

      Given("the app we are testing is registered and active")
      Then("We should be able to find it")
      //assert(registeredApplication(KEY) == true)

      When("the consumer key is invalid")
      val request = directLoginRequest
      val response = makePostRequestAdditionalHeader(request, "", invalidConsumerKeyHeaders)

      Then("We should get a 401 - Unauthorized")
      response.code should equal(401)
      assertResponse(response, ErrorMessages.InvalidConsumerKey)
    }

    Scenario("Login with correct everything! - Deprecated Header", ApiEndpoint1, ApiEndpoint2) {

      //setupUserAndConsumer

      Given("the app we are testing is registered and active")
      Then("We should be able to find it")
      //assert(registeredApplication(KEY) == true)

      When("the header and credentials are good")
      val request = directLoginRequest
      val response = makePostRequestAdditionalHeader(request, "", validDeprecatedHeaders)
      var token = "INVALID"
      Then("We should get a 201 - OK and a token")
      response.code should equal(201)
      response.body match {
        case JObject(List(JField(name, JString(value)))) =>
          name should equal("token")
          value.length should be > 0
          token = value
        case _ => fail("Expected a token")
      }

      // TODO Check that we are logged in. TODO Add an endpoint like /me that returns the currently logged in user.
      When("when we use the token it should work")
      val headerWithToken = ("Authorization", "DirectLogin token=%s".format(token))
      val validHeadersWithToken = List(accessControlOriginHeader, headerWithToken)
      // v2.0.0 corePrivateAccountsAllBanks is commented out; v5.1.0 serves the path with the v3.0.0 handler.
      val request2 = v510Request / "my" / "accounts"
      val response2 = makeGetRequest(request2, validHeadersWithToken)

      Then("We should get a 200 - OK and an empty list of accounts")
      response2.code should equal(200)
      // v5.1.0 answers {"accounts": [...]}, where v2.0.0 answered a bare list.
      (response2.body \ "accounts").children shouldBe empty

      When("when we use the token to get current user and it should work - New Style")
      val requestCurrentUserNewStyle = baseRequest / "obp" / "v3.0.0" / "users" / "current"
      val responseCurrentUserNewStyle = makeGetRequest(requestCurrentUserNewStyle, validHeadersWithToken)
      And("We should get a 200")
      responseCurrentUserNewStyle.code should equal(200)
      val currentUserNewStyle = responseCurrentUserNewStyle.body.extractAs[UserJsonV300]
      currentUserNewStyle.username shouldBe USERNAME

      // /obp/v3.0.0/my/entitlements had no test coverage at all under DirectLogin token auth -
      // added while investigating a peer-reported 401 from a real-process OIDC end-to-end
      // script, which this suite could not reproduce.
      When("when we use the token to get my entitlements - v3.0.0")
      val requestMyEntitlements = baseRequest / "obp" / "v3.0.0" / "my" / "entitlements"
      val responseMyEntitlements = makeGetRequest(requestMyEntitlements, validHeadersWithToken)
      And("We should get a 200")
      responseMyEntitlements.code should equal(200)
      
      // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
      // v2.0.0 getCurrentUser is commented out (see docs/OLD_VERSION_ONLY_CODE.md), so the Old Style check is too.
      // When("when we use the token to get current user and it should work - Old Style")
      // val requestCurrentUserOldStyle = baseRequest / "obp" / "v2.0.0" / "users" / "current"
      // val responseCurrentUserOldStyle = makeGetRequest(requestCurrentUserOldStyle, validHeadersWithToken)
      // And("We should get a 200")
      // responseCurrentUserOldStyle.code should equal(200)
      // val currentUserOldStyle = responseCurrentUserOldStyle.body.extract[UserJsonV300]
      // currentUserOldStyle.username shouldBe USERNAME

      // currentUserNewStyle.username shouldBe currentUserOldStyle.username
    }
    
    Scenario("Login with correct everything!", ApiEndpoint1, ApiEndpoint2) {

      //setupUserAndConsumer

      Given("the app we are testing is registered and active")
      Then("We should be able to find it")
      //assert(registeredApplication(KEY) == true)

      When("the header and credentials are good")
      val request = directLoginRequest
      val response = makePostRequestAdditionalHeader(request, "", validHeaders)
      var token = "INVALID"
      Then("We should get a 201 - OK and a token")
      response.code should equal(201)
      response.body match {
        case JObject(List(JField(name, JString(value)))) =>
          name should equal("token")
          value.length should be > 0
          token = value
        case _ => fail("Expected a token")
      }

      // TODO Check that we are logged in. TODO Add an endpoint like /me that returns the currently logged in user.
      When("when we use the token it should work")
      val headerWithToken = ("Authorization", "DirectLogin token=%s".format(token))
      val validHeadersWithToken = List(accessControlOriginHeader, headerWithToken)
      // v2.0.0 corePrivateAccountsAllBanks is commented out; v5.1.0 serves the path with the v3.0.0 handler.
      val request2 = v510Request / "my" / "accounts"
      val response2 = makeGetRequest(request2, validHeadersWithToken)

      Then("We should get a 200 - OK and an empty list of accounts")
      response2.code should equal(200)
      // v5.1.0 answers {"accounts": [...]}, where v2.0.0 answered a bare list.
      (response2.body \ "accounts").children shouldBe empty

      When("when we use the token to get current user and it should work - New Style")
      val requestCurrentUserNewStyle = baseRequest / "obp" / "v3.0.0" / "users" / "current"
      val responseCurrentUserNewStyle = makeGetRequest(requestCurrentUserNewStyle, validHeadersWithToken)
      And("We should get a 200")
      responseCurrentUserNewStyle.code should equal(200)
      val currentUserNewStyle = responseCurrentUserNewStyle.body.extractAs[UserJsonV300]
      currentUserNewStyle.username shouldBe USERNAME
      
      // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
      // v2.0.0 getCurrentUser is commented out (see docs/OLD_VERSION_ONLY_CODE.md), so the Old Style check is too.
      // When("when we use the token to get current user and it should work - Old Style")
      // val requestCurrentUserOldStyle = baseRequest / "obp" / "v2.0.0" / "users" / "current"
      // val responseCurrentUserOldStyle = makeGetRequest(requestCurrentUserOldStyle, validHeadersWithToken)
      // And("We should get a 200")
      // responseCurrentUserOldStyle.code should equal(200)
      // val currentUserOldStyle = responseCurrentUserOldStyle.body.extract[UserJsonV300]
      // currentUserOldStyle.username shouldBe USERNAME

      // currentUserNewStyle.username shouldBe currentUserOldStyle.username
    } 
    
    Scenario("Login with correct everything and use props local_identity_provider", ApiEndpoint1, ApiEndpoint2) {

      setPropsValues("local_identity_provider"-> Constant.HostName)

      Given("the app we are testing is registered and active")
      Then("We should be able to find it")
      //assert(registeredApplication(KEY) == true)

      When("the header and credentials are good")
      val request = directLoginRequest
      val response = makePostRequestAdditionalHeader(request, "", validHeaders)
      var token = "INVALID"
      Then("We should get a 201 - OK and a token")
      response.code should equal(201)
      response.body match {
        case JObject(List(JField(name, JString(value)))) =>
          name should equal("token")
          value.length should be > 0
          token = value
        case _ => fail("Expected a token")
      }

      // TODO Check that we are logged in. TODO Add an endpoint like /me that returns the currently logged in user.
      When("when we use the token it should work")
      val headerWithToken = ("Authorization", "DirectLogin token=%s".format(token))
      val validHeadersWithToken = List(accessControlOriginHeader, headerWithToken)
      // v2.0.0 corePrivateAccountsAllBanks is commented out; v5.1.0 serves the path with the v3.0.0 handler.
      val request2 = v510Request / "my" / "accounts"
      val response2 = makeGetRequest(request2, validHeadersWithToken)

      Then("We should get a 200 - OK and an empty list of accounts")
      response2.code should equal(200)
      // v5.1.0 answers {"accounts": [...]}, where v2.0.0 answered a bare list.
      (response2.body \ "accounts").children shouldBe empty

      When("when we use the token to get current user and it should work - New Style")
      val requestCurrentUserNewStyle = baseRequest / "obp" / "v3.0.0" / "users" / "current"
      val responseCurrentUserNewStyle = makeGetRequest(requestCurrentUserNewStyle, validHeadersWithToken)
      And("We should get a 200")
      responseCurrentUserNewStyle.code should equal(200)
      val currentUserNewStyle = responseCurrentUserNewStyle.body.extractAs[UserJsonV300]
      currentUserNewStyle.username shouldBe USERNAME
      
      // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
      // v2.0.0 getCurrentUser is commented out (see docs/OLD_VERSION_ONLY_CODE.md), so the Old Style check is too.
      // When("when we use the token to get current user and it should work - Old Style")
      // val requestCurrentUserOldStyle = baseRequest / "obp" / "v2.0.0" / "users" / "current"
      // val responseCurrentUserOldStyle = makeGetRequest(requestCurrentUserOldStyle, validHeadersWithToken)
      // And("We should get a 200")
      // responseCurrentUserOldStyle.code should equal(200)
      // val currentUserOldStyle = responseCurrentUserOldStyle.body.extract[UserJsonV300]
      // currentUserOldStyle.username shouldBe USERNAME

      // currentUserNewStyle.username shouldBe currentUserOldStyle.username
    }

    Scenario("Login with correct everything but the user is locked", ApiEndpoint1, ApiEndpoint2) {
      lazy val username = "firstname.lastname"
      lazy val header = ("DirectLogin", "username=%s, password=%s, consumer_key=%s".
        format(username, VALID_PW, KEY))
      
      // Delete the user
      AuthUser.findAllByUsername(username).map(_.delete_!)
      // Create the user
      AuthUser(
        email = EMAIL,
        username = username,
        validated = true,
        firstName = randomString(10),
        lastName = randomString(10)).withPassword(VALID_PW).saveMe()

      When("the header and credentials are good")
      lazy val response = makePostRequestAdditionalHeader(directLoginRequest, "", List(accessControlOriginHeader, header))
      var token = ""
      Then("We should get a 201 - OK and a token")
      response.code should equal(201)
      response.body match {
        case JObject(List(JField(name, JString(value)))) =>
          name should equal("token")
          value.length should be > 0
          token = value
        case _ => fail("Expected a token")
      }
      
      When("when we use the token it should work")
      lazy val headerWithToken = ("DirectLogin", "token=%s".format(token))
      lazy val validHeadersWithToken = List(accessControlOriginHeader, headerWithToken)

      // Lock the user in order to test functionality
      UserLocksProvider.lockUser(localIdentityProvider, username)

      When("when we use the token to get current user and it should NOT work due to locked user - New Style")
      lazy val requestCurrentUserNewStyle = baseRequest / "obp" / "v3.0.0" / "users" / "current"
      lazy val responseCurrentUserNewStyle = makeGetRequest(requestCurrentUserNewStyle, validHeadersWithToken)
      And("We should get a 401")
      responseCurrentUserNewStyle.code should equal(401)
      responseCurrentUserNewStyle.body.extractAs[ErrorMessage].message should include(ErrorMessages.UsernameHasBeenLocked)

      When("when we use the token to get current user and it should NOT work due to locked user - Old Style")
      lazy val requestCurrentUserOldStyle = baseRequest / "obp" / "v2.0.0" / "users" / "current"
      lazy val responseCurrentUserOldStyle = makeGetRequest(requestCurrentUserOldStyle, validHeadersWithToken)
      And("We should get a 400")
      responseCurrentUserOldStyle.code should equal(400)
      responseCurrentUserOldStyle.body.extractAs[ErrorMessage].message should include(ErrorMessages.UsernameHasBeenLocked)
    }

    Scenario("Login with correct credentials but user email is not validated", ApiEndpoint1, ApiEndpoint2) {
      lazy val username = "unvalidated.user"
      lazy val email = randomString(10).toLowerCase + "@example.com"
      lazy val header = ("DirectLogin", "username=%s, password=%s, consumer_key=%s".
        format(username, VALID_PW, KEY))
      
      Given("A user exists but email is not validated")
      // Delete the user if exists
      AuthUser.findAllByUsername(username).map(_.delete_!)
      // Create the user with validated = false
      AuthUser(
        email = email,
        username = username,
        validated = false,
        firstName = randomString(10),
        lastName = randomString(10)).withPassword(VALID_PW).saveMe()

      When("we try to login with correct credentials but unvalidated email")
      lazy val request = directLoginRequest
      lazy val response = makePostRequestAdditionalHeader(request, "", List(accessControlOriginHeader, header))

      Then("We should get a 401 - Unauthorized")
      response.code should equal(401)
      assertResponse(response, ErrorMessages.UserEmailNotValidated)
      
      // Clean up: delete the test user
      AuthUser.findAllByUsername(username).map(_.delete_!)
    }



    Scenario("Test the last issued token is valid as well as a previous one", ApiEndpoint2) {

      When("The header and credentials are good")
      val request = directLoginRequest
      val response = makePostRequestAdditionalHeader(request, "", validHeaders)
      var token = ""
      Then("We should get a 201 - OK and a token")
      response.code should equal(201)
      response.body match {
        case JObject(List(JField(name, JString(value)))) =>
          name should equal("token")
          value.length should be > 0
          token = value
        case _ => fail("Expected a token")
      }

      val headerWithToken = ("DirectLogin", "token=%s".format(token))
      val validHeadersWithToken = List(accessControlOriginHeader, headerWithToken)
      When("When we use the token to get current user and it should work - New Style")
      val requestCurrentUserNewStyle = baseRequest / "obp" / "v3.0.0" / "users" / "current"
      val responseCurrentUserNewStyle = makeGetRequest(requestCurrentUserNewStyle, validHeadersWithToken)
      And("We should get a 200")
      responseCurrentUserNewStyle.code should equal(200)
      val currentUserNewStyle = responseCurrentUserNewStyle.body.extractAs[UserJsonV300]
      currentUserNewStyle.username shouldBe USERNAME

      When("When we issue a new token")
      makePostRequestAdditionalHeader(request, "", validHeaders)
      Then("The previous one should be valid")
      val secondResponse = makeGetRequest(requestCurrentUserNewStyle, validHeadersWithToken)
      And("We should get a 200")
      secondResponse.code should equal(200)
      // assertResponse(failedResponse, DirectLoginInvalidToken)


    }


    Scenario("Test DirectLogin header value is case insensitive", ApiEndpoint2) {

      When("The header and credentials are good")
      val request = directLoginRequest
      val response = makePostRequestAdditionalHeader(request, "", validHeaders)
      var token = ""
      Then("We should get a 201 - OK and a token")
      response.code should equal(201)
      response.body match {
        case JObject(List(JField(name, JString(value)))) =>
          name should equal("token")
          value.length should be > 0
          token = value
        case _ => fail("Expected a token")
      }

      val headerWithToken = ("dIreCtLoGin", "token=%s".format(token))
      val validHeadersWithToken = List(accessControlOriginHeader, headerWithToken)
      When("When we use the token to get current user and it should work - New Style")
      val requestCurrentUserNewStyle = baseRequest / "obp" / "v3.0.0" / "users" / "current"
      val responseCurrentUserNewStyle = makeGetRequest(requestCurrentUserNewStyle, validHeadersWithToken)
      And("We should get a 200")
      responseCurrentUserNewStyle.code should equal(200)
      val currentUserNewStyle = responseCurrentUserNewStyle.body.extractAs[UserJsonV300]
      currentUserNewStyle.username shouldBe USERNAME

      When("When we issue a new token")
      makePostRequestAdditionalHeader(request, "", validHeaders)
      Then("The previous one should be valid")
      val secondResponse = makeGetRequest(requestCurrentUserNewStyle, validHeadersWithToken)
      And("We should get a 200")
      secondResponse.code should equal(200)
      // assertResponse(failedResponse, DirectLoginInvalidToken)


    }


  }

  private def assertResponse(response: APIResponse, expectedErrorMessage: String): Unit = {
    response.body.extractAs[ErrorMessage].message should startWith(expectedErrorMessage)
  }
  
}
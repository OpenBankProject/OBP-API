package code.api.v7_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.Constant
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{canGetUserCounts, canGetUserSignInCounts, canVerifyUserCredentials}
import code.api.util.ErrorMessages.{AuthenticatedUserIsRequired, InvalidUserCountDates, UserHasMissingRoles}
import code.api.util.ApiRole
import code.api.v6_0_0.V600ServerSetup
import code.entitlement.Entitlement
import code.loginattempts.LoginAttempt
import code.model.dataAccess.AuthUser
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.util.Helpers.randomString
import org.json4s.jvalue2extractable
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import java.time.{LocalDate, ZoneOffset}

/**
 * This suite checks GET /obp/v7.0.0/management/user-sign-in-counts and GET /obp/v7.0.0/management/user-counts:
 * that each needs its Role, that bad dates are refused, that a successful Verify User Credentials is counted as
 * a sign-in and a failed one is not, and that a User created with a password is counted.
 */
class UserCountsEndpointTest extends V600ServerSetup {

  def v7_0_0_Request = baseRequest / "obp" / "v7.0.0"

  object VersionOfApi extends Tag(ApiVersion.v7_0_0.toString)
  object SignInCountsEndpoint extends Tag("getUserSignInCounts")
  object UserCountsEndpoint extends Tag("getUserCounts")

  private def signInCounts = v7_0_0_Request / "management" / "user-sign-in-counts"
  private def userCounts = v7_0_0_Request / "management" / "user-counts"

  private val testUsername = "user_counts_test_" + randomString(8).toLowerCase
  private val testPassword = "TestPassword123!"
  private var testAuthUser: AuthUser = null

  override def beforeAll(): Unit = {
    super.beforeAll()
    testAuthUser = AuthUser(email = testUsername + "@example.com", username = testUsername, validated = true,
      firstName = "Count", lastName = "Test", provider = Constant.localIdentityProvider).withPassword(testPassword).saveMe()
  }

  override def afterAll(): Unit = {
    if (testAuthUser != null) testAuthUser.delete_!
    LoginAttempt.resetBadLoginAttempts(Constant.localIdentityProvider, testUsername)
    super.afterAll()
  }

  private def withRole[T](role: ApiRole)(body: => T): T = {
    val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, role.toString)
    try body finally Entitlement.entitlement.vend.deleteEntitlement(entitlement)
  }

  private def verifyCredentials(password: String): Int = withRole(canVerifyUserCredentials) {
    val body = write(Map("username" -> testUsername, "password" -> password, "provider" -> Constant.localIdentityProvider))
    makePostRequest((baseRequest / "obp" / "v6.0.0" / "users" / "verify-credentials").POST <@ (user1), body).code
  }

  private def today: String = LocalDate.now(ZoneOffset.UTC).toString

  Feature(s"User sign-in counts and User counts - $VersionOfApi") {

    Scenario("anonymous access is 401, and a user without the Role gets 403", SignInCountsEndpoint, UserCountsEndpoint, VersionOfApi) {
      for ((request, role) <- List[(code.setup.OBPReq, ApiRole)](signInCounts -> canGetUserSignInCounts, userCounts -> canGetUserCounts)) {
        val anonymous = makeGetRequest(request.GET)
        anonymous.code should equal(401)
        anonymous.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
        val noRole = makeGetRequest(request.GET <@ (user1))
        noRole.code should equal(403)
        noRole.body.extractAs[ErrorMessage].message should equal(UserHasMissingRoles + role)
      }
    }

    Scenario("a badly formed date, dates in the wrong order, or a range over 366 days is refused with 400", SignInCountsEndpoint, UserCountsEndpoint, VersionOfApi) {
      for ((request, role) <- List[(code.setup.OBPReq, ApiRole)](signInCounts -> canGetUserSignInCounts, userCounts -> canGetUserCounts)) {
        withRole(role) {
          for (params <- List(
            List("from_date" -> "2026-02-30"),
            List("from_date" -> "2026-05-02", "to_date" -> "2026-05-01"),
            List("from_date" -> "2025-01-01", "to_date" -> "2026-01-02")
          )) {
            val response = makeGetRequest(request.GET <@ (user1) <<? params)
            response.code should equal(400)
            response.body.extractAs[ErrorMessage].message should equal(InvalidUserCountDates)
          }
        }
      }
    }

    Scenario("each successful Verify User Credentials is a sign-in, and a wrong password is not", SignInCountsEndpoint, VersionOfApi) {
      verifyCredentials(testPassword) should equal(200)
      verifyCredentials(testPassword) should equal(200)
      verifyCredentials("WrongPassword123!") should equal(401)

      val response = withRole(canGetUserSignInCounts)(makeGetRequest(signInCounts.GET <@ (user1)))
      response.code should equal(200)
      val counts = response.body.extractAs[UserSignInCountsJsonV700]

      Then("the default range is the last 30 days, ending today, with every day listed")
      counts.to_date should equal(today)
      counts.days.size should equal(30)
      counts.days.last.date should equal(today)

      And("today has the two sign-ins of one User")
      counts.days.last.sign_ins should equal(2)
      counts.days.last.users_signed_in should equal(1)
      counts.sign_ins should equal(2)
      counts.users_signed_in should equal(1)
    }

    Scenario("a User created with a password today is counted", UserCountsEndpoint, VersionOfApi) {
      val response = withRole(canGetUserCounts)(makeGetRequest(userCounts.GET <@ (user1) <<?
        List("from_date" -> today, "to_date" -> today)))
      response.code should equal(200)
      val counts = response.body.extractAs[UserCountsJsonV700]
      counts.days.map(_.date) should equal(List(today))
      counts.users_created should be >= 1L
      counts.days.head.users_created should equal(counts.users_created)
      counts.total_users should be >= counts.users_created
    }
  }
}

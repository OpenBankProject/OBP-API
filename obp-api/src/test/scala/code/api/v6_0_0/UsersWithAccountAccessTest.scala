package code.api.v6_0_0

import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.canSeeAccountAccessForAnyUser
import code.api.util.ErrorMessages.{BankAccountNotFound, MissingQueryParams, UserHasMissingRoles}
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.util.ApiVersion
import org.json4s.jvalue2monadic
import org.scalatest.Tag

// Get Users With Account Access needs only its Role, not access to the account or view.
class UsersWithAccountAccessTest extends V600ServerSetup with DefaultUsers {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations6_0_0.getUsersWithAccountAccess))

  private def request(params: List[(String, String)]) =
    (v6_0_0_Request / "banks" / testBankId1.value / "users-with-account-access").GET <@ (user2) <<? params

  private val accountAndView = List("account_id" -> testAccountId1.value, "view_id" -> "owner")

  feature(s"$ApiEndpoint1 - $VersionOfApi") {
    scenario("A user without the Role gets 403", ApiEndpoint1, VersionOfApi) {
      val response = makeGetRequest(request(accountAndView))
      response.code should equal(403)
      response.body.toString should include(UserHasMissingRoles)
    }

    scenario("A user with only the Role, and no access to the view, gets 200", ApiEndpoint1, VersionOfApi) {
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser2.userId, canSeeAccountAccessForAnyUser.toString)
      try {
        val response = makeGetRequest(request(accountAndView))
        response.code should equal(200)
        val users = (response.body \ "users").children.map(u => (u \ "user_id").values.toString)
        users should contain(resourceUser1.userId)
        users should not contain resourceUser2.userId
      } finally Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }

    scenario("A request without the view gets 400", ApiEndpoint1, VersionOfApi) {
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser2.userId, canSeeAccountAccessForAnyUser.toString)
      try {
        val response = makeGetRequest(request(List("account_id" -> testAccountId1.value)))
        response.code should equal(400)
        response.body.toString should include(MissingQueryParams)
        response.body.toString should include("view_id")
      } finally Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }

    scenario("An account that does not exist at the bank gets 404", ApiEndpoint1, VersionOfApi) {
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser2.userId, canSeeAccountAccessForAnyUser.toString)
      try {
        val response = makeGetRequest(request(List("account_id" -> "no-such-account", "view_id" -> "owner")))
        response.code should equal(404)
        response.body.toString should include(BankAccountNotFound)
      } finally Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }
}

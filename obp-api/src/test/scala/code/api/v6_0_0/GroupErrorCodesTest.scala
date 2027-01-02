package code.api.v6_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole
import code.api.util.ApiRole._
import code.api.util.ErrorMessages.{GroupNotEnabled, GroupNotFound}
import code.entitlement.Entitlement
import code.group.GroupTrait
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.JsonDSL._
import org.json4s.native.JsonMethods.{compact, render}
import org.json4s.jvalue2extractable
import org.scalatest.Tag

/** A Group that does not exist, or is not enabled, is reported with its own error code. */
class GroupErrorCodesTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object GroupErrors extends Tag("groupErrorCodes")

  private def v7 = baseRequest / "obp" / "v7.0.0"
  private def bankId = testBankId1.value
  private def grant(role: ApiRole, bank: String = "") =
    Entitlement.entitlement.vend.addEntitlement(bank, resourceUser1.userId, role.toString)
  private def message(r: code.setup.APIResponse) = r.body.extractAs[ErrorMessage].message
  private def membership(groupId: String) = compact(render("group_id" -> groupId))
  private val missing = "no-such-group-id"

  Feature("Group endpoints report a missing Group as GroupNotFound") {
    Scenario("every endpoint that looks a Group up by its id", GroupErrors, VersionOfApi) {
      grant(canGetEntitlementsForAnyBank)
      grant(canAddUserToGroupAtOneBank, bankId)
      grant(canRemoveUserFromGroupAtOneBank, bankId)

      val responses = List(
        "GET group" -> makeGetRequest((v6_0_0_Request / "management" / "groups" / missing).GET <@ (user1)),
        "PUT group" -> makePutRequest((v6_0_0_Request / "management" / "groups" / missing).PUT <@ (user1),
          compact(render("group_name" -> "renamed"))),
        "DELETE group" -> makeDeleteRequest((v6_0_0_Request / "management" / "groups" / missing).DELETE <@ (user1)),
        "GET group entitlements" -> makeGetRequest((v6_0_0_Request / "management" / "groups" / missing / "entitlements").GET <@ (user1)),
        "POST group membership" -> makePostRequest((v6_0_0_Request / "users" / resourceUser2.userId / "group-entitlements").POST <@ (user1),
          membership(missing)),
        "DELETE group membership" -> makeDeleteRequest(
          (v6_0_0_Request / "users" / resourceUser2.userId / "group-entitlements" / missing).DELETE <@ (user1)),
        "POST sync members" -> makePostRequest((v7 / "management" / "groups" / missing / "sync-members").POST <@ (user1), ""),
        "POST sync member" -> makePostRequest(
          (v7 / "management" / "groups" / missing / "users" / resourceUser2.userId / "sync").POST <@ (user1), "")
      )

      responses.foreach { case (name, r) =>
        withClue(s"$name: ${r.body}") {
          r.code should equal(404)
          message(r) should startWith(GroupNotFound)
        }
      }
    }
  }

  Feature("Group endpoints report a disabled Group as GroupNotEnabled") {
    Scenario("joining or syncing a Group that is not enabled", GroupErrors, VersionOfApi) {
      grant(canAddUserToGroupAtOneBank, bankId)
      grant(canRemoveUserFromGroupAtOneBank, bankId)
      val off = GroupTrait.group.vend.createGroup(Some(bankId), "disabled-group", "", List("CanTestDisabledGroupRole"),
        isEnabled = false).openOrThrowException("group")

      val responses = List(
        "POST group membership" -> makePostRequest((v6_0_0_Request / "users" / resourceUser2.userId / "group-entitlements").POST <@ (user1),
          membership(off.groupId)),
        "POST sync members" -> makePostRequest((v7 / "management" / "groups" / off.groupId / "sync-members").POST <@ (user1), ""),
        "POST sync member" -> makePostRequest(
          (v7 / "management" / "groups" / off.groupId / "users" / resourceUser2.userId / "sync").POST <@ (user1), "")
      )

      responses.foreach { case (name, r) =>
        withClue(s"$name: ${r.body}") {
          r.code should equal(400)
          message(r) should startWith(GroupNotEnabled)
        }
      }
    }
  }
}

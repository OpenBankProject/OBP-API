package code.api.v6_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole
import code.api.util.ApiRole._
import code.api.util.ErrorMessages.{AbacRuleNotFound, BankAttributeNotFound, MandateNotFound, MandateProvisionNotFound, ProductAttributeNotFound, RegulatedEntityNotFound}
import code.entitlement.Entitlement
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.jvalue2extractable
import org.json4s.native.Serialization.write
import org.scalatest.Tag

/** Looking up a record by an id that does not exist answers 404 with that record's own error code. */
class NotFoundErrorCodesTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object NotFoundErrors extends Tag("notFoundErrorCodes")

  private def v4 = baseRequest / "obp" / "v4.0.0"
  private def v5 = baseRequest / "obp" / "v5.1.0"
  private def bankId = testBankId1.value
  private def grant(role: ApiRole, bank: String = "") =
    Entitlement.entitlement.vend.addEntitlement(bank, resourceUser1.userId, role.toString)
  private def message(r: code.setup.APIResponse) = r.body.extractAs[ErrorMessage].message
  private val missing = "no-such-id"

  Feature("A lookup by an unknown id names the missing record") {
    Scenario("mandate, mandate provision, ABAC rule, bank and product attribute, regulated entity", NotFoundErrors, VersionOfApi) {
      grant(canGetMandate, bankId)
      grant(canGetMandateProvision, bankId)
      grant(canGetAbacRule)
      grant(canExecuteAbacRule)
      grant(canUpdateAbacRule)
      grant(canDeleteAbacRule)
      grant(canGetBankAttribute, bankId)
      grant(canGetProductAttribute, bankId)
      grant(canGetRegulatedEntityAttributes)
      grant(canGetRegulatedEntityAttribute)

      val cases = List(
        ("GET mandate", MandateNotFound,
          makeGetRequest((v6_0_0_Request / "banks" / bankId / "accounts" / testAccountId1.value / "mandates" / missing).GET <@ (user1))),
        ("GET mandate provision", MandateProvisionNotFound,
          makeGetRequest((v6_0_0_Request / "banks" / bankId / "mandates" / missing / "provisions" / missing).GET <@ (user1))),
        ("GET ABAC rule", AbacRuleNotFound,
          makeGetRequest((v6_0_0_Request / "management" / "abac-rules" / missing).GET <@ (user1))),
        ("execute ABAC rule", AbacRuleNotFound,
          makePostRequest((v6_0_0_Request / "management" / "abac-rules" / missing / "execute").POST <@ (user1), "{}")),
        ("PUT ABAC rule", AbacRuleNotFound,
          makePutRequest((v6_0_0_Request / "management" / "abac-rules" / missing).PUT <@ (user1),
            write(UpdateAbacRuleJsonV600("no-such-rule", "account != null && account.balance < 0", "Unknown", "account-access",
              is_active = true, rule_language = Some("cel"))))),
        ("DELETE ABAC rule", AbacRuleNotFound,
          makeDeleteRequest((v6_0_0_Request / "management" / "abac-rules" / missing).DELETE <@ (user1))),
        ("GET bank attribute", BankAttributeNotFound,
          makeGetRequest((v4 / "banks" / bankId / "attributes" / missing).GET <@ (user1))),
        ("GET product attribute", ProductAttributeNotFound,
          makeGetRequest((v4 / "banks" / bankId / "products" / "SAVINGS" / "attributes" / missing).GET <@ (user1))),
        ("GET regulated entity", RegulatedEntityNotFound,
          makeGetRequest((v5 / "regulated-entities" / missing).GET)),
        ("GET regulated entity attributes", RegulatedEntityNotFound,
          makeGetRequest((v5 / "regulated-entities" / missing / "attributes").GET <@ (user1))),
        ("GET regulated entity attribute", RegulatedEntityNotFound,
          makeGetRequest((v5 / "regulated-entities" / missing / "attributes" / missing).GET <@ (user1)))
      )

      cases.foreach { case (name, expected, r) =>
        withClue(s"$name: ${r.body}") {
          r.code should equal(404)
          message(r) should startWith(expected)
        }
      }
    }
  }
}

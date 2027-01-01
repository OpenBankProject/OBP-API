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
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.ErrorMessages._
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import code.entitlement.Entitlement
import code.mandate.MappedMandateProvider
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s._
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import java.util.{Date, UUID}

class MandateProvisionTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations6_0_0.deleteMandateProvision))
  object ApiEndpoint2 extends Tag(nameOf(Implementations6_0_0.updateMandateProvision))
  object ApiEndpoint3 extends Tag(nameOf(Implementations6_0_0.createMandateProvision))

  def v6 = baseRequest / "obp" / "v6.0.0"

  def grant(bankId: String, role: String): Unit =
    Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, role)

  def createMandate(bankId: String): String =
    MappedMandateProvider.createMandate(bankId, "account-" + UUID.randomUUID().toString.take(8),
      "customer-id", "Test mandate", "REF-1", "Legal text", "Description", "ACTIVE",
      new Date(), new Date(), resourceUser1.userId).openOrThrowException("mandate not created").mandateId

  def createProvision(mandateId: String): String =
    MappedMandateProvider.createMandateProvision(mandateId, "Original", "Original provision", "Clause 1",
      "SIGNATORY_RULE", "{}", "[]", "", "", "", true, 1)
      .openOrThrowException("provision not created").provisionId

  def provisionName(provisionId: String): Option[String] =
    MappedMandateProvider.getMandateProvisionById(provisionId).map(_.provisionName).toOption

  def provisionUrl(bankId: String, mandateId: String, provisionId: String) =
    v6 / "banks" / bankId / "mandates" / mandateId / "provisions" / provisionId

  def deleteProvision(bankId: String, mandateId: String, provisionId: String) =
    makeDeleteRequest(provisionUrl(bankId, mandateId, provisionId).DELETE <@ (user1))

  val updateJson = UpdateMandateProvisionJsonV600(
    provision_name = "Changed", provision_description = "Changed provision", legal_reference = "Clause 2",
    provision_type = "SIGNATORY_RULE", conditions = "{}", signatory_requirements = Nil,
    linked_view_id = None, linked_abac_rule_id = None, linked_challenge_type = None,
    is_active = true, sort_order = 2)

  def updateProvision(bankId: String, mandateId: String, provisionId: String) =
    makePutRequest(provisionUrl(bankId, mandateId, provisionId).PUT <@ (user1), write(updateJson))

  Feature(s"Delete Mandate Provision - $VersionOfApi") {

    Scenario("A provision of a mandate of another bank is not deleted, and answers 404", VersionOfApi, ApiEndpoint1) {
      val otherMandateId = createMandate(testBankId2.value)
      val provisionId = createProvision(otherMandateId)
      grant(testBankId1.value, CanDeleteMandateProvision.toString)

      val response = deleteProvision(testBankId1.value, otherMandateId, provisionId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateProvisionNotFound)
      provisionName(provisionId) should equal(Some("Original"))
    }

    Scenario("A provision of another mandate of the same bank is not deleted, and answers 404", VersionOfApi, ApiEndpoint1) {
      val mandate1 = createMandate(testBankId1.value)
      val mandate2 = createMandate(testBankId1.value)
      val provisionId = createProvision(mandate1)
      grant(testBankId1.value, CanDeleteMandateProvision.toString)

      val response = deleteProvision(testBankId1.value, mandate2, provisionId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateProvisionNotFound)
      provisionName(provisionId) should equal(Some("Original"))
    }

    Scenario("A provision of the mandate and bank in the path is deleted", VersionOfApi, ApiEndpoint1) {
      val mandateId = createMandate(testBankId1.value)
      val provisionId = createProvision(mandateId)
      grant(testBankId1.value, CanDeleteMandateProvision.toString)

      val response = deleteProvision(testBankId1.value, mandateId, provisionId)
      response.code should equal(204)
      provisionName(provisionId) should equal(None)
    }
  }

  Feature(s"Update Mandate Provision - $VersionOfApi") {

    Scenario("A provision of a mandate of another bank is not changed, and answers 404", VersionOfApi, ApiEndpoint2) {
      val otherMandateId = createMandate(testBankId2.value)
      val provisionId = createProvision(otherMandateId)
      grant(testBankId1.value, CanUpdateMandateProvision.toString)

      val response = updateProvision(testBankId1.value, otherMandateId, provisionId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateProvisionNotFound)
      provisionName(provisionId) should equal(Some("Original"))
    }

    Scenario("A provision of the mandate and bank in the path is changed", VersionOfApi, ApiEndpoint2) {
      val mandateId = createMandate(testBankId1.value)
      val provisionId = createProvision(mandateId)
      grant(testBankId1.value, CanUpdateMandateProvision.toString)

      val response = updateProvision(testBankId1.value, mandateId, provisionId)
      response.code should equal(200)
      provisionName(provisionId) should equal(Some("Changed"))
    }
  }

  val createJson = CreateMandateProvisionJsonV600(
    provision_name = "New", provision_description = "New provision", legal_reference = "Clause 3",
    provision_type = "SIGNATORY_RULE", conditions = "{}", signatory_requirements = Nil,
    linked_view_id = None, linked_abac_rule_id = None, linked_challenge_type = None,
    is_active = true, sort_order = 3)

  def createProvisionByApi(bankId: String, mandateId: String) =
    makePostRequest((v6 / "banks" / bankId / "mandates" / mandateId / "provisions").POST <@ (user1), write(createJson))

  def provisionCount(mandateId: String): Int =
    MappedMandateProvider.getMandateProvisionsByMandateId(mandateId).map(_.size).openOr(0)

  Feature(s"Create Mandate Provision - $VersionOfApi") {

    Scenario("No provision is added to a mandate of another bank, and it answers 404", VersionOfApi, ApiEndpoint3) {
      val otherMandateId = createMandate(testBankId2.value)
      grant(testBankId1.value, CanCreateMandateProvision.toString)

      val response = createProvisionByApi(testBankId1.value, otherMandateId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateNotFound)
      provisionCount(otherMandateId) should equal(0)
    }

    Scenario("No provision is added to a mandate that does not exist, and it answers 404", VersionOfApi, ApiEndpoint3) {
      val missingMandateId = UUID.randomUUID().toString
      grant(testBankId1.value, CanCreateMandateProvision.toString)

      val response = createProvisionByApi(testBankId1.value, missingMandateId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateNotFound)
      provisionCount(missingMandateId) should equal(0)
    }

    Scenario("A provision is added to a mandate of the bank in the path", VersionOfApi, ApiEndpoint3) {
      val mandateId = createMandate(testBankId1.value)
      grant(testBankId1.value, CanCreateMandateProvision.toString)

      val response = createProvisionByApi(testBankId1.value, mandateId)
      response.code should equal(201)
      provisionCount(mandateId) should equal(1)
    }
  }

  object ApiEndpoint4 extends Tag(nameOf(Implementations6_0_0.getMandateProvisions))
  object ApiEndpoint5 extends Tag(nameOf(Implementations6_0_0.getMandateProvision))

  def getProvisions(bankId: String, mandateId: String) =
    makeGetRequest((v6 / "banks" / bankId / "mandates" / mandateId / "provisions").GET <@ (user1))

  def getProvision(bankId: String, mandateId: String, provisionId: String) =
    makeGetRequest(provisionUrl(bankId, mandateId, provisionId).GET <@ (user1))

  Feature(s"Get Mandate Provisions - $VersionOfApi") {

    Scenario("The provisions of a mandate of another bank are not shown, and it answers 404", VersionOfApi, ApiEndpoint4) {
      val otherMandateId = createMandate(testBankId2.value)
      createProvision(otherMandateId)
      grant(testBankId1.value, CanGetMandateProvision.toString)

      val response = getProvisions(testBankId1.value, otherMandateId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateNotFound)
    }

    Scenario("The provisions of a mandate of the bank in the path are shown", VersionOfApi, ApiEndpoint4) {
      val mandateId = createMandate(testBankId1.value)
      createProvision(mandateId)
      grant(testBankId1.value, CanGetMandateProvision.toString)

      val response = getProvisions(testBankId1.value, mandateId)
      response.code should equal(200)
      response.body.extractAs[MandateProvisionsJsonV600].provisions.map(_.mandate_id) should equal(List(mandateId))
    }
  }

  Feature(s"Get Mandate Provision - $VersionOfApi") {

    Scenario("A provision of a mandate of another bank is not shown, and it answers 404", VersionOfApi, ApiEndpoint5) {
      val otherMandateId = createMandate(testBankId2.value)
      val provisionId = createProvision(otherMandateId)
      grant(testBankId1.value, CanGetMandateProvision.toString)

      val response = getProvision(testBankId1.value, otherMandateId, provisionId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateProvisionNotFound)
    }

    Scenario("A provision of another mandate of the same bank is not shown, and it answers 404", VersionOfApi, ApiEndpoint5) {
      val mandate1 = createMandate(testBankId1.value)
      val mandate2 = createMandate(testBankId1.value)
      val provisionId = createProvision(mandate1)
      grant(testBankId1.value, CanGetMandateProvision.toString)

      val response = getProvision(testBankId1.value, mandate2, provisionId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateProvisionNotFound)
    }

    Scenario("A provision of the mandate and bank in the path is shown", VersionOfApi, ApiEndpoint5) {
      val mandateId = createMandate(testBankId1.value)
      val provisionId = createProvision(mandateId)
      grant(testBankId1.value, CanGetMandateProvision.toString)

      val response = getProvision(testBankId1.value, mandateId, provisionId)
      response.code should equal(200)
      response.body.extractAs[MandateProvisionJsonV600].provision_id should equal(provisionId)
    }
  }
}

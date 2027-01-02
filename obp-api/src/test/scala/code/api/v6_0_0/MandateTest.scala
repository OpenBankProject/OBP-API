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

class MandateTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations6_0_0.updateMandate))
  object ApiEndpoint2 extends Tag(nameOf(Implementations6_0_0.getMandate))
  object ApiEndpoint3 extends Tag(nameOf(Implementations6_0_0.deleteMandate))

  def v6 = baseRequest / "obp" / "v6.0.0"

  def grant(bankId: String, role: String): Unit =
    Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, role)

  def createMandate(bankId: String, accountId: String): String =
    MappedMandateProvider.createMandate(bankId, accountId,
      "customer-id", "Original", "REF-1", "Legal text", "Description", "REVOKED",
      new Date(), new Date(), resourceUser1.userId).openOrThrowException("mandate not created").mandateId

  val updateJson = UpdateMandateJsonV600(
    mandate_name = "Changed", mandate_reference = "REF-2", legal_text = "Changed text",
    description = "Changed", status = "ACTIVE",
    valid_from = "2026-01-01T00:00:00Z", valid_to = "2027-01-01T00:00:00Z")

  def updateMandate(bankId: String, accountId: String, mandateId: String) =
    makePutRequest((v6 / "banks" / bankId / "accounts" / accountId / "mandates" / mandateId).PUT <@ (user1),
      write(updateJson))

  def mandateStatus(mandateId: String): String =
    MappedMandateProvider.getMandateById(mandateId).map(_.status).openOr("")

  Feature(s"Update Mandate - $VersionOfApi") {

    Scenario("A mandate of another bank is not changed, and answers 404", VersionOfApi, ApiEndpoint1) {
      val mandateId = createMandate(testBankId2.value, testAccountId1.value)
      grant(testBankId1.value, CanUpdateMandate.toString)

      val response = updateMandate(testBankId1.value, testAccountId1.value, mandateId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateNotFound)
      mandateStatus(mandateId) should equal("REVOKED")
    }

    Scenario("A mandate of another account of the same bank is not changed, and answers 404", VersionOfApi, ApiEndpoint1) {
      val mandateId = createMandate(testBankId1.value, "account-" + UUID.randomUUID().toString.take(8))
      grant(testBankId1.value, CanUpdateMandate.toString)

      val response = updateMandate(testBankId1.value, testAccountId1.value, mandateId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateNotFound)
      mandateStatus(mandateId) should equal("REVOKED")
    }

    Scenario("A mandate of the bank and account in the path is changed", VersionOfApi, ApiEndpoint1) {
      val mandateId = createMandate(testBankId1.value, testAccountId1.value)
      grant(testBankId1.value, CanUpdateMandate.toString)

      val response = updateMandate(testBankId1.value, testAccountId1.value, mandateId)
      response.code should equal(200)
      response.body.extractAs[MandateJsonV600].mandate_name should equal("Changed")
      mandateStatus(mandateId) should equal("ACTIVE")
    }
  }

  Feature(s"Get Mandate - $VersionOfApi") {

    Scenario("A mandate of another bank is not shown, and answers 404", VersionOfApi, ApiEndpoint2) {
      val mandateId = createMandate(testBankId2.value, testAccountId1.value)
      grant(testBankId1.value, CanGetMandate.toString)

      val request = (v6 / "banks" / testBankId1.value / "accounts" / testAccountId1.value / "mandates" / mandateId).GET <@ (user1)
      val response = makeGetRequest(request)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateNotFound)
    }
  }

  Feature(s"Delete Mandate - $VersionOfApi") {

    Scenario("A mandate of another bank is not deleted, and answers 404", VersionOfApi, ApiEndpoint3) {
      val mandateId = createMandate(testBankId2.value, testAccountId1.value)
      grant(testBankId1.value, CanDeleteMandate.toString)

      val request = (v6 / "banks" / testBankId1.value / "accounts" / testAccountId1.value / "mandates" / mandateId).DELETE <@ (user1)
      val response = makeDeleteRequest(request)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateNotFound)
      mandateStatus(mandateId) should equal("REVOKED")
    }

    Scenario("Deleting a mandate also deletes its provisions", VersionOfApi, ApiEndpoint3) {
      val mandateId = createMandate(testBankId1.value, testAccountId1.value)
      MappedMandateProvider.createMandateProvision(mandateId, "Provision", "Description", "Ref", "TYPE",
        "", "", "", "", "", true, 1).openOrThrowException("provision not created")
      grant(testBankId1.value, CanDeleteMandate.toString)

      val request = (v6 / "banks" / testBankId1.value / "accounts" / testAccountId1.value / "mandates" / mandateId).DELETE <@ (user1)
      val response = makeDeleteRequest(request)
      response.code should equal(204)
      mandateStatus(mandateId) should equal("")
      MappedMandateProvider.getMandateProvisionsByMandateId(mandateId).openOr(Nil) shouldBe empty
    }
  }
}

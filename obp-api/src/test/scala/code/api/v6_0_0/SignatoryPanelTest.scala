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

class SignatoryPanelTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations6_0_0.updateSignatoryPanel))

  def v6 = baseRequest / "obp" / "v6.0.0"

  def grant(bankId: String, role: String): Unit =
    Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, role)

  def createMandate(bankId: String): String =
    MappedMandateProvider.createMandate(bankId, "account-" + UUID.randomUUID().toString.take(8),
      "customer-id", "Test mandate", "REF-1", "Legal text", "Description", "ACTIVE",
      new Date(), new Date(), resourceUser1.userId).openOrThrowException("mandate not created").mandateId

  def createPanel(mandateId: String): String =
    MappedMandateProvider.createSignatoryPanel(mandateId, "Original", "Original panel", "user-a")
      .openOrThrowException("panel not created").panelId

  val updateJson = UpdateSignatoryPanelJsonV600(
    panel_name = "Changed", description = "Changed panel", user_ids = List("user-x"))

  def updatePanel(bankId: String, mandateId: String, panelId: String) =
    makePutRequest((v6 / "banks" / bankId / "mandates" / mandateId / "signatory-panels" / panelId).PUT <@ (user1),
      write(updateJson))

  def panelName(panelId: String): String =
    MappedMandateProvider.getSignatoryPanelById(panelId).map(_.panelName).openOr("")

  Feature(s"Update Signatory Panel - $VersionOfApi") {

    Scenario("A panel of a mandate of another bank is not changed, and answers 404", VersionOfApi, ApiEndpoint1) {
      val otherMandateId = createMandate(testBankId2.value)
      val panelId = createPanel(otherMandateId)
      grant(testBankId1.value, CanUpdateSignatoryPanel.toString)

      val response = updatePanel(testBankId1.value, otherMandateId, panelId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(SignatoryPanelNotFound)
      panelName(panelId) should equal("Original")
    }

    Scenario("A panel of another mandate of the same bank is not changed, and answers 404", VersionOfApi, ApiEndpoint1) {
      val mandate1 = createMandate(testBankId1.value)
      val mandate2 = createMandate(testBankId1.value)
      val panelId = createPanel(mandate1)
      grant(testBankId1.value, CanUpdateSignatoryPanel.toString)

      val response = updatePanel(testBankId1.value, mandate2, panelId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(SignatoryPanelNotFound)
      panelName(panelId) should equal("Original")
    }

    Scenario("A panel of the mandate and bank in the path is changed", VersionOfApi, ApiEndpoint1) {
      val mandateId = createMandate(testBankId1.value)
      val panelId = createPanel(mandateId)
      grant(testBankId1.value, CanUpdateSignatoryPanel.toString)

      val response = updatePanel(testBankId1.value, mandateId, panelId)
      response.code should equal(200)
      response.body.extractAs[SignatoryPanelJsonV600].user_ids should equal(List("user-x"))
      panelName(panelId) should equal("Changed")
    }
  }

  object ApiEndpoint2 extends Tag(nameOf(Implementations6_0_0.createSignatoryPanel))

  val createJson = CreateSignatoryPanelJsonV600(
    panel_name = "New", description = "New panel", user_ids = List("user-x"))

  def createPanelByApi(bankId: String, mandateId: String) =
    makePostRequest((v6 / "banks" / bankId / "mandates" / mandateId / "signatory-panels").POST <@ (user1),
      write(createJson))

  def panelCount(mandateId: String): Int =
    MappedMandateProvider.getSignatoryPanelsByMandateId(mandateId).map(_.size).openOr(0)

  Feature(s"Create Signatory Panel - $VersionOfApi") {

    Scenario("A panel is not added to a mandate of another bank, and answers 404", VersionOfApi, ApiEndpoint2) {
      val otherMandateId = createMandate(testBankId2.value)
      grant(testBankId1.value, CanCreateSignatoryPanel.toString)

      val response = createPanelByApi(testBankId1.value, otherMandateId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateNotFound)
      panelCount(otherMandateId) should equal(0)
    }

    Scenario("A panel is not added to a mandate that does not exist, and answers 404", VersionOfApi, ApiEndpoint2) {
      val missingMandateId = "mandate-" + UUID.randomUUID().toString
      grant(testBankId1.value, CanCreateSignatoryPanel.toString)

      val response = createPanelByApi(testBankId1.value, missingMandateId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateNotFound)
      panelCount(missingMandateId) should equal(0)
    }

    Scenario("A panel is added to a mandate of the bank in the path", VersionOfApi, ApiEndpoint2) {
      val mandateId = createMandate(testBankId1.value)
      grant(testBankId1.value, CanCreateSignatoryPanel.toString)

      val response = createPanelByApi(testBankId1.value, mandateId)
      response.code should equal(201)
      response.body.extractAs[SignatoryPanelJsonV600].mandate_id should equal(mandateId)
      panelCount(mandateId) should equal(1)
    }
  }

  object ApiEndpoint3 extends Tag(nameOf(Implementations6_0_0.getSignatoryPanels))

  def getPanels(bankId: String, mandateId: String) =
    makeGetRequest((v6 / "banks" / bankId / "mandates" / mandateId / "signatory-panels").GET <@ (user1))

  Feature(s"Get Signatory Panels - $VersionOfApi") {

    Scenario("The panels of a mandate of another bank are not shown, and it answers 404", VersionOfApi, ApiEndpoint3) {
      val otherMandateId = createMandate(testBankId2.value)
      createPanel(otherMandateId)
      grant(testBankId1.value, CanGetSignatoryPanel.toString)

      val response = getPanels(testBankId1.value, otherMandateId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(MandateNotFound)
    }

    Scenario("The panels of a mandate of the bank in the path are shown", VersionOfApi, ApiEndpoint3) {
      val mandateId = createMandate(testBankId1.value)
      createPanel(mandateId)
      grant(testBankId1.value, CanGetSignatoryPanel.toString)

      val response = getPanels(testBankId1.value, mandateId)
      response.code should equal(200)
      response.body.extractAs[SignatoryPanelsJsonV600].signatory_panels.map(_.mandate_id) should equal(List(mandateId))
    }
  }
}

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

package code.regulatedentities

import code.api.util.ErrorMessages.RegulatedEntityIsNotActive
import code.setup.PropsReset
import com.openbankproject.commons.model.{RegulatedEntityAttributeSimple, RegulatedEntityTraitCommons}
import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

/**
 * This suite checks which regulated entities are refused because of their ENTITY_STATUS attribute,
 * with the prop regulated_entities.check_status on and off.
 */
class RegulatedEntityStatusTest extends AnyFeatureSpec with Matchers with GivenWhenThen with PropsReset {

  // Builds an entity matched by certificate, with ENTITY_STATUS only when a status is given
  private def entity(status: Option[String]): RegulatedEntityTraitCommons = {
    val certificateAttributes = List(
      RegulatedEntityAttributeSimple("STRING", "CERTIFICATE_SERIAL_NUMBER", "1082"),
      RegulatedEntityAttributeSimple("STRING", "CERTIFICATE_CA_NAME", "BANK CA (test)")
    )
    val statusAttribute = status.map(s => RegulatedEntityAttributeSimple("STRING", "ENTITY_STATUS", s)).toList
    RegulatedEntityTraitCommons(
      entityId = "entity-id", certificateAuthorityCaOwnerId = "", entityName = "Bank X TPP", entityCode = "198762948",
      entityCertificatePublicKey = "", entityType = "", entityAddress = "", entityTownCity = "", entityPostCode = "",
      entityCountry = "", entityWebSite = "", services = "PSP_AI",
      attributes = Some(certificateAttributes ++ statusAttribute)
    )
  }

  Feature("With regulated_entities.check_status on, only an active entity is accepted") {
    Scenario("An active entity is accepted") {
      setPropsValues("regulated_entities.check_status" -> "true")
      RegulatedEntityStatus.refusal(entity(Some("active"))) shouldBe None
      RegulatedEntityStatus.refusal(entity(Some("ACTIVE"))) shouldBe None
    }

    Scenario("An applicant, suspended or revoked entity is refused with a message that names its status") {
      setPropsValues("regulated_entities.check_status" -> "true")
      List("applicant", "suspended", "revoked").foreach { status =>
        withClue(status) {
          val refusal = RegulatedEntityStatus.refusal(entity(Some(status)))
          refusal shouldBe defined
          refusal.get should startWith(RegulatedEntityIsNotActive)
          refusal.get should include(s"'$status'")
        }
      }
    }

    Scenario("An entity with no ENTITY_STATUS attribute counts as active") {
      setPropsValues("regulated_entities.check_status" -> "true")
      RegulatedEntityStatus.refusal(entity(None)) shouldBe None
      RegulatedEntityStatus.refusal(entity(None).copy(attributes = None)) shouldBe None
    }

    Scenario("An ENTITY_STATUS that is not one of the four is treated as not active") {
      setPropsValues("regulated_entities.check_status" -> "true")
      val refusal = RegulatedEntityStatus.refusal(entity(Some("dormant")))
      refusal shouldBe defined
      refusal.get should include("'dormant'")
    }
  }

  Feature("With regulated_entities.check_status off, nothing is refused") {
    Scenario("The prop is false: every status is accepted") {
      setPropsValues("regulated_entities.check_status" -> "false")
      List(Some("applicant"), Some("active"), Some("suspended"), Some("revoked"), Some("dormant"), None).foreach { status =>
        withClue(status) { RegulatedEntityStatus.refusal(entity(status)) shouldBe None }
      }
    }

    Scenario("The prop is not set: it defaults to false and a suspended entity is accepted") {
      RegulatedEntityStatus.checkStatusEnabled shouldBe false
      RegulatedEntityStatus.refusal(entity(Some("suspended"))) shouldBe None
    }
  }
}

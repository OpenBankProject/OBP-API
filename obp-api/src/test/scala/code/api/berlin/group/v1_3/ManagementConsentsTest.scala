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

package code.api.berlin.group.v1_3

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{CanGetConsentsAtAnyBank, CanGetConsentsAtOneBank, CanRevokeConsentAtBank}
import code.api.util.ErrorMessages._
import code.api.v7_0_0.Http4s700ManagementConsents
import code.consent.{ConsentStatus, Consents}
import code.entitlement.Entitlement
import code.setup.APIResponse
import com.github.dwickern.macros.NameOf.nameOf
import org.json4s.JsonAST.JString
import org.scalatest.Tag
import org.json4s.jvalue2monadic
import org.json4s.jvalue2extractable

/**
 * The v7.0.0 management consent endpoints: they name a consent by its consent reference id, and never
 * show its consent id or its JWT, which are credentials.
 */
class ManagementConsentsTest extends BerlinGroupConsentFixtures {

  object GetConsents extends Tag(nameOf(Http4s700ManagementConsents.getConsents))
  object GetConsentAtBank extends Tag(nameOf(Http4s700ManagementConsents.getConsentAtBank))
  object RevokeConsentAtBank extends Tag(nameOf(Http4s700ManagementConsents.revokeConsentAtBank))

  private def v7 = baseRequest / "obp" / "v7.0.0"

  /** A consent and the bank its view is at. */
  private def consentAndBank(): (code.consent.ConsentTrait, String) = {
    val consent = createUnclaimedBerlinGroupConsent()
    (consent, consentViewsOf(consent.consentId).head.bank_id)
  }

  private def messageOf(response: APIResponse): String = (response.body \ "message").extractAs[String]

  /** Every string value anywhere in the response. */
  private def stringsOf(response: APIResponse): List[String] =
    response.body.filterField(_ => true).collect { case (_, JString(value)) => value }

  private def fieldNamesOf(response: APIResponse): List[String] =
    response.body.filterField(_ => true).map(_._1)

  private def neitherIdNorJwtIn(response: APIResponse, consentId: String, jwt: String): Unit = {
    stringsOf(response) should not contain consentId
    stringsOf(response) should not contain jwt
    response.body.toString should not include consentId
    fieldNamesOf(response) should not contain "consent_id"
    fieldNamesOf(response) should not contain "jwt"
    fieldNamesOf(response) should not contain "jti"
  }

  Feature("GET /obp/v7.0.0/management/banks/BANK_ID/consents/CONSENT_REFERENCE_ID") {

    Scenario("without the role it is refused", GetConsentAtBank) {
      val (consent, bankId) = consentAndBank()
      val response = makeGetRequest((v7 / "management" / "banks" / bankId / "consents" / consent.consentReferenceId).GET <@ (user1))
      response.code should equal(403)
      messageOf(response) should startWith(UserHasMissingRoles)
    }

    Scenario("with the role at the bank it returns the consent by its consent reference id only", GetConsentAtBank) {
      val (consent, bankId) = consentAndBank()
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetConsentsAtOneBank.toString)

      val response = makeGetRequest((v7 / "management" / "banks" / bankId / "consents" / consent.consentReferenceId).GET <@ (user1))

      response.code should equal(200)
      (response.body \ "consent_reference_id").extractAs[String] should equal(consent.consentReferenceId)
      (response.body \ "views").children.map(v => (v \ "bank_id").extractAs[String]) should contain(bankId)
      val stored = Consents.consentProvider.vend.getConsentByConsentId(consent.consentId).openOrThrowException("consent")
      neitherIdNorJwtIn(response, consent.consentId, stored.jsonWebToken)
    }

    Scenario("the consent id is not accepted in place of the consent reference id", GetConsentAtBank) {
      val (consent, bankId) = consentAndBank()
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetConsentsAtOneBank.toString)

      val response = makeGetRequest((v7 / "management" / "banks" / bankId / "consents" / consent.consentId).GET <@ (user1))

      response.code should equal(404)
      messageOf(response) should startWith(ConsentNotFoundByConsentReferenceId)
    }
  }

  Feature("DELETE /obp/v7.0.0/management/banks/BANK_ID/consents/CONSENT_REFERENCE_ID") {

    Scenario("without the role it is refused and the consent stays", RevokeConsentAtBank) {
      val (consent, bankId) = consentAndBank()
      val response = makeDeleteRequest((v7 / "management" / "banks" / bankId / "consents" / consent.consentReferenceId) <@ (user1))
      response.code should equal(403)
      Consents.consentProvider.vend.getConsentByConsentId(consent.consentId).map(_.status) should not equal(
        net.liftweb.common.Full(ConsentStatus.REVOKED.toString))
    }

    Scenario("with the role it revokes another user's consent and a second revoke is refused", RevokeConsentAtBank) {
      val (consent, bankId) = consentAndBank()
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanRevokeConsentAtBank.toString)
      val path = v7 / "management" / "banks" / bankId / "consents" / consent.consentReferenceId

      val response = makeDeleteRequest(path <@ (user1))

      response.code should equal(200)
      (response.body \ "status").extractAs[String] should equal(ConsentStatus.REVOKED.toString)
      val stored = Consents.consentProvider.vend.getConsentByConsentId(consent.consentId).openOrThrowException("consent")
      stored.status should equal(ConsentStatus.REVOKED.toString)
      neitherIdNorJwtIn(response, consent.consentId, stored.jsonWebToken)

      val again = makeDeleteRequest(path <@ (user1))
      again.code should equal(400)
      messageOf(again) should startWith(ConsentAlreadyRevoked)
    }
  }

  Feature("GET /obp/v7.0.0/management/consents") {

    Scenario("it lists consents without their consent id or JWT", GetConsents) {
      val (consent, _) = consentAndBank()
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetConsentsAtAnyBank.toString)

      val response = makeGetRequest((v7 / "management" / "consents").GET <@ (user1) <<? List("limit" -> "500"))

      response.code should equal(200)
      (response.body \ "consents").children.map(c => (c \ "consent_reference_id").extractAs[String]) should contain(consent.consentReferenceId)
      val stored = Consents.consentProvider.vend.getConsentByConsentId(consent.consentId).openOrThrowException("consent")
      neitherIdNorJwtIn(response, consent.consentId, stored.jsonWebToken)
    }

    Scenario("a consent_id filter is refused", GetConsents) {
      val (consent, _) = consentAndBank()
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetConsentsAtAnyBank.toString)

      val response = makeGetRequest((v7 / "management" / "consents").GET <@ (user1) <<? List("consent_id" -> consent.consentId))

      response.code should equal(400)
      messageOf(response) should startWith(InvalidUrlParameters)
    }
  }
}

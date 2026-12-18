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
package code.consent

import code.api.util.{APIUtil, CertificateUtil, ConsentJWT, ConsentView, DoobieUtil, ErrorMessages}
import code.setup.ServerSetup
import com.nimbusds.jwt.JWTClaimsSet
import com.openbankproject.commons.util.JsonAliases.compactRender
import net.liftweb.common.Failure
import doobie.implicits._
import org.json4s.{DefaultFormats, Extraction}
import org.scalatest.Tag

/**
 * Storing a consent's token also stores what the consent covers, in consent_item. When that second
 * write fails, the database may already have given up the whole transaction (SQL Server and Postgres
 * do), so the caller has to hear about it: an endpoint that carried on would answer 201 for a consent
 * that is not there.
 */
class ConsentItemStorageTest extends ServerSetup {

  object ConsentItemStorage extends Tag("ConsentItemStorage")

  private def storeTokenNaming(bankIds: String*) = {
    val consent = MappedConsent.insert(userId = "", consumerId = "", status = "received")
    val now = System.currentTimeMillis() / 1000
    val claims = ConsentJWT(createdByUserId = "", sub = APIUtil.generateUUID(), iss = "", aud = "", jti = consent.consentId,
      iat = now, nbf = now, exp = now + 3600, request_headers = Nil, name = None, email = None, entitlements = Nil,
      views = bankIds.toList.map(ConsentView(_, "account-1", "owner", None)), access = None)
    val json = compactRender(Extraction.decompose(claims)(DefaultFormats))
    val token = CertificateUtil.jwtWithHmacProtection(JWTClaimsSet.parse(json), consent.secret)
    (consent, Consents.consentProvider.vend.setJsonWebToken(consent.consentId, token))
  }

  private def itemBankIds(consentReferenceId: String): List[String] =
    DoobieUtil.runQuery(
      sql"SELECT bank_id FROM consent_item WHERE consent_reference_id = $consentReferenceId".query[String].to[List])

  Feature("What a consent covers is stored together with its token") {

    Scenario("the consent item is written", ConsentItemStorage) {
      val (consent, stored) = storeTokenNaming("bank-1")
      stored.map(_.consentId).toOption shouldBe Some(consent.consentId)
      itemBankIds(consent.consentReferenceId) shouldBe List("bank-1")
    }

    Scenario("a view without a bank gets no item, and the other views still do", ConsentItemStorage) {
      When("the token holds views without a bank, as UK Open Banking's permissions are kept")
      val (consent, stored) = storeTokenNaming(null, "", "bank-1")
      Then("the consent is stored, with an item for the view that names a bank")
      stored.map(_.consentId).toOption shouldBe Some(consent.consentId)
      itemBankIds(consent.consentReferenceId) shouldBe List("bank-1")
    }

    Scenario("a consent item that cannot be written is reported to the caller", ConsentItemStorage) {
      When("the bank id does not fit its column, so the database refuses the row")
      val (_, stored) = storeTokenNaming("b" * 300)
      Then("the call fails, and its message does not quote the database")
      stored shouldBe a[Failure]
      stored.asInstanceOf[Failure].msg shouldBe ErrorMessages.ConsentAccessNotStored
    }
  }
}

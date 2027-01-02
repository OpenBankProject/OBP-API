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
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.StartConsentAuthorisationJson
import code.api.util.APIUtil.OAuth._
import code.consent.{ConsentStatus, Consents}
import org.json4s.jvalue2extractable
import org.scalatest.Tag

import java.time.LocalDate

/**
 * What a Berlin Group consent may and may not do once it has left the `received` state.
 *
 * A consent that the TPP has terminated, or that was rejected, is finished: no authorisation call
 * may bring it back to `valid`. And the dates a consent is given have to mean what the standard
 * says -- `validUntil` is the last day it may be used, and the 180-day ceiling is measured from the
 * day of the request, not from the day the server started.
 */
class BerlinGroupV13ConsentLifecycleTest extends BerlinGroupConsentFixtures {

  object BerlinGroupV13ConsentLifecycle extends Tag("BerlinGroupV13ConsentLifecycle")

  private val EmptyScaAuthenticationData = """{"scaAuthenticationData":""}"""

  private def statusOf(consentId: String): String =
    Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("consent must exist").status

  private def authorise(consentId: String): Unit = {
    val started = makePostRequest((V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1),
      EmptyScaAuthenticationData)
    started.code should equal(201)
    val authorisationId = started.body.extractAs[StartConsentAuthorisationJson].authorisationId
    makePutRequest((V1_3_BG / "consents" / consentId / "authorisations" / authorisationId).PUT <@ (user1),
      """{"scaAuthenticationData":"123"}""").code should equal(200)
  }

  Feature("a finished consent stays finished") {

    Scenario("a consent the TPP terminated cannot be authorised again", BerlinGroupV13ConsentLifecycle) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      Given("a consent that was authorised and then terminated by the TPP")
      val consentId = createUnclaimedBerlinGroupConsent().consentId
      authorise(consentId)
      statusOf(consentId) should equal(ConsentStatus.valid.toString)
      makeDeleteRequest((V1_3_BG / "consents" / consentId).DELETE <@ (user1)).code should equal(204)
      statusOf(consentId) should equal(ConsentStatus.terminatedByTpp.toString)

      When("a new authorisation is started on it and answered")
      val started = makePostRequest((V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1),
        EmptyScaAuthenticationData)
      if (started.code == 201) {
        val authorisationId = started.body.extractAs[StartConsentAuthorisationJson].authorisationId
        makePutRequest((V1_3_BG / "consents" / consentId / "authorisations" / authorisationId).PUT <@ (user1),
          """{"scaAuthenticationData":"123"}""")
      }

      Then("the consent is still terminated")
      statusOf(consentId) should equal(ConsentStatus.terminatedByTpp.toString)
    }

    Scenario("a consent the TPP terminates while its authorisation is being answered stays terminated", BerlinGroupV13ConsentLifecycle) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val consentId = createUnclaimedBerlinGroupConsent().consentId
      val started = makePostRequest((V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1), EmptyScaAuthenticationData)
      started.code should equal(201)
      val authorisationId = started.body.extractAs[StartConsentAuthorisationJson].authorisationId

      val termination = code.api.util.APIUtil.vendor.HikariDatasource.ds.getConnection()
      import scala.concurrent.ExecutionContext.Implicits.global
      val answered = try {
        termination.setAutoCommit(false)
        val terminate = termination.prepareStatement("UPDATE mappedconsent SET mstatus = ? WHERE mconsentid = ?")
        terminate.setString(1, ConsentStatus.terminatedByTpp.toString)
        terminate.setString(2, consentId)
        terminate.executeUpdate() should equal(1)
        terminate.close()
        val answering = scala.concurrent.Future(
          makePutRequest((V1_3_BG / "consents" / consentId / "authorisations" / authorisationId).PUT <@ (user1),
            """{"scaAuthenticationData":"123"}"""))
        // Long enough for the answer to have reached the consent, short of H2's lock timeout.
        Thread.sleep(700)
        termination.commit()
        scala.concurrent.Await.result(answering, scala.concurrent.duration.Duration(60, "s"))
      } finally {
        termination.rollback()
        termination.close()
      }

      withClue(s"body ${answered.body}: ")(answered.code should equal(409))
      statusOf(consentId) should equal(ConsentStatus.terminatedByTpp.toString)
    }

    Scenario("starting an authorisation on a terminated consent is refused", BerlinGroupV13ConsentLifecycle) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val consentId = createUnclaimedBerlinGroupConsent().consentId
      authorise(consentId)
      makeDeleteRequest((V1_3_BG / "consents" / consentId).DELETE <@ (user1)).code should equal(204)

      val started = makePostRequest((V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1),
        EmptyScaAuthenticationData)

      started.code should (be >= 400 and be < 500)
    }
  }

  Feature("the dates of a consent") {

    Scenario("a consent valid until today can still be used until the end of today", BerlinGroupV13ConsentLifecycle) {
      val expiry = BgSpecValidation.getDate(LocalDate.now().toString)

      withClue("a consent whose last valid day is today is already expired at midnight: ") {
        expiry.getTime should be > System.currentTimeMillis()
      }
    }

    Scenario("the 180-day ceiling follows the calendar, not the day the server started", BerlinGroupV13ConsentLifecycle) {
      // maxValidDays is evaluated once, when the object is initialised. A server that has been up for
      // 180 days then rejects every validUntil, because the ceiling it compares against is in the past.
      // Time cannot be moved inside a test, so the structure is what is checked: the ceiling must be
      // computed per call, which means there is no stored field behind it.
      val storedField = BgSpecValidation.getClass.getDeclaredFields.map(_.getName).filter(_ == "maxValidDays")

      withClue("maxValidDays is a field set at class initialisation: ") {
        storedField.toList should equal(Nil)
      }
    }
  }
}

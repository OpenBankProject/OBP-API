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

package code.scheduler

import java.util.{Date, UUID}

import code.api.util.DoobieUtil
import code.consent.{ConsentStatus, MappedConsent}
import code.setup.ServerSetup
import com.openbankproject.commons.util.ApiStandards
import doobie.implicits._
import doobie.implicits.javasql._

/**
 * The unfinishedObpConsents task: OBP consents still INITIATED after the time limit are rejected, so an app that
 * reuses a pending consent is never stuck on one. Seeds real consent rows, backdates them with SQL (the ORM sets
 * updatedAt itself on save) and runs the task directly.
 */
class ConsentSchedulerTest extends ServerSetup {

  private val sixHours = 21600
  private val hourMs = 3600000L

  private def consent(status: ConsentStatus.Value, apiStandard: String, hoursAgo: Long): String = {
    val consentId = UUID.randomUUID.toString
    MappedConsent.insertWithConsentId(consentId, status = status.toString, apiStandard = apiStandard)
    val backdated = new java.sql.Timestamp(new Date().getTime - hoursAgo * hourMs)
    DoobieUtil.runUpdate(
      sql"UPDATE mappedconsent SET updatedat = $backdated WHERE mconsentid = $consentId".update.run)
    consentId
  }

  /** A consent in `status` whose validity ends `validUntil`. */
  private def consentValidUntil(status: String, apiStandard: String, validUntil: Date): String = {
    val consentId = UUID.randomUUID.toString
    MappedConsent.insertWithConsentId(consentId, status = status, apiStandard = apiStandard, validUntil = validUntil)
    consentId
  }

  private def statusOf(consentId: String): String =
    MappedConsent.findByConsentId(consentId).map(_.status).openOr("missing")

  Feature("Rejecting OBP consents that stay INITIATED") {

    Scenario("An OBP consent INITIATED for longer than the limit is rejected, with a note saying why") {
      val id = consent(ConsentStatus.INITIATED, ApiStandards.obp.toString, hoursAgo = 7)
      ConsentScheduler.unfinishedObpConsents(sixHours)
      statusOf(id) shouldBe ConsentStatus.REJECTED.toString
      MappedConsent.findByConsentId(id).map(_.note).openOr("") should include("not accepted within 21600 seconds")
    }

    Scenario("A recent INITIATED consent, one already ACCEPTED and one of another standard are left alone") {
      val recent = consent(ConsentStatus.INITIATED, ApiStandards.obp.toString, hoursAgo = 1)
      val accepted = consent(ConsentStatus.ACCEPTED, ApiStandards.obp.toString, hoursAgo = 7)
      val otherStandard = consent(ConsentStatus.INITIATED, "BG", hoursAgo = 7)
      ConsentScheduler.unfinishedObpConsents(sixHours)
      statusOf(recent) shouldBe ConsentStatus.INITIATED.toString
      statusOf(accepted) shouldBe ConsentStatus.ACCEPTED.toString
      statusOf(otherStandard) shouldBe ConsentStatus.INITIATED.toString
    }
  }

  Feature("Expiring consents whose validity has ended") {

    Scenario("An accepted OBP consent valid for another hour is still ACCEPTED after the expiry job") {
      // valid until was kept as a date, so a consent valid until later today read back as midnight and expired at once
      val id = consentValidUntil(ConsentStatus.ACCEPTED.toString, ApiStandards.obp.toString, new Date(new Date().getTime + hourMs))
      ConsentScheduler.expiredObpConsents()
      statusOf(id) shouldBe ConsentStatus.ACCEPTED.toString
    }

    Scenario("An accepted OBP consent whose validity ended a minute ago is EXPIRED") {
      val id = consentValidUntil(ConsentStatus.ACCEPTED.toString, ApiStandards.obp.toString, new Date(new Date().getTime - 60000L))
      ConsentScheduler.expiredObpConsents()
      statusOf(id) shouldBe ConsentStatus.EXPIRED.toString
    }

    Scenario("A Berlin Group consent is still valid on its last day") {
      // today is the consent's last day, so it is valid until the end of today
      val endOfToday = code.api.berlin.group.v1_3.BgSpecValidation.getDate(java.time.LocalDate.now().toString)
      val id = consentValidUntil(ConsentStatus.valid.toString, code.api.berlin.group.ConstantsBG.berlinGroupVersion1.apiStandard, endOfToday)
      ConsentScheduler.expiredBerlinGroupConsents()
      statusOf(id) shouldBe ConsentStatus.valid.toString
    }
  }
}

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

package code.api.UKOpenBanking.v4_0_1

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.Constant
import code.api.util.APIUtil.{DateWithDayFormat, ResourceDoc, buildOperationId}
import code.api.util.ErrorMessages.{ConsentDoesNotMatchConsumer, ConsentDoesNotMatchStandard, ConsentDoesNotMatchUser, ConsentExpiredIssue, ConsentIdClaimMissing, ConsentNotFound}
import code.api.util.{CallContext, CertificateUtil, Consent}
import code.consent.{ConsentStatus, Consents}
import code.model.UserExtended
import code.scheduler.ConsentScheduler
import code.transactionChallenge.{Challenges, MappedChallengeProvider, MappedExpectedChallengeAnswer}
import code.views.Views
import com.openbankproject.commons.model.{BankIdAccountId, ErrorMessage, ViewId}
import com.openbankproject.commons.model.enums.ChallengeType
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.common.{Failure, Full}
import org.mindrot.jbcrypt.BCrypt
import org.json4s._
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._

// Test suite for UK Open Banking Read/Write v4.0.1 (AccountInfo).
//
// The 9 endpoints wired to real connector data (see Http4sUKOBv401AccountInfo)
// get a full scenario matrix: unauthenticated -> 401, authenticated with real
// seeded data -> 200/201/204 with real field values, error paths (unknown
// consent/account), and a full consent create -> get -> delete -> get lifecycle.
//
// getAccounts / getAccountsAccountIdBalances / getAccountsAccountIdTransactions call
// NewStyle.function.checkUKConsent (code.api.util.ConsentUtil.checkUKConsent), which reads
// the `consent_id` claim off the Bearer access token — no external identity-provider call.
// These OAuth1-signed test requests carry no Bearer JWT, so the claim lookup deterministically
// fails with a 403 ConsentIdClaimMissing (see the scenario comments on those three features).
// getBalances / getTransactions (the account-aggregate variants) share the same
// checkUKConsent guard but only assert "unauthenticated -> 401" / "authenticated ->
// not 401" (mirroring UKOpenBankingV310AisTests' precedent): they previously skipped
// the consent check entirely and returned real data straight from a DirectLogin
// token, which let a token with no bound consent reach 500 instead of the 403
// OBP-35035 every other AISP data endpoint gives it.
//
// That 401/not-401 limit is also why the two aggregate endpoints' substance is covered out of
// repo. What getTransactions does per account -- resolve that account's own bank for moderation,
// and resolve and apply the consent's granted transaction directions -- only happens once a real
// consent is in play, which needs a Bearer token this suite cannot mint. uk_direction.py drives it
// against a running instance with a real consent, on the bulk path as well as the per-account one;
// it was the bulk path being absent from that probe that let the gap stand.
//
// The remaining 80 endpoints are still static spec-faithful stubs; their tests
// are unchanged (two scenarios: authenticated -> fixed code, unauthenticated -> 401).
class UKOpenBankingV401AccountInfoTests extends UKOpenBankingV401ServerSetup {

  object UKOpenBankingV401AccountInfo extends Tag("UKOpenBankingV401AccountInfo")
  val acc = testAccountId1.value

  private val consentPermissions = List("ReadAccountsBasic")
  private val consentPostBody =
    """{
      |  "Data": {
      |    "Permissions": ["ReadAccountsBasic"],
      |    "ExpirationDateTime": "2030-01-01",
      |    "TransactionFromDateTime": "2020-01-01",
      |    "TransactionToDateTime": "2030-01-01"
      |  },
      |  "Risk": {}
      |}""".stripMargin

  // consumerId is the consumer these consents are then read with (getAuthed signs as testConsumer),
  // because that is what the endpoint itself records -- createAccountAccessConsents passes the
  // calling consumer straight into saveUKConsent. It used to pass None here, which produced a row
  // no production path creates: one naming no creating TPP. That was invisible while such a row was
  // readable by anyone, and became a 403 the moment "records no TPP" stopped meaning "matches every
  // caller". The fixture was the thing that was wrong.
  private def createRealConsent(): String = {
    val consent = Consents.consentProvider.vend.saveUKConsent(
      user = Some(resourceUser1),
      bankId = None,
      accountIds = None,
      consumerId = Some(testConsumer.consumerId),
      permissions = consentPermissions,
      expirationDateTime = Some(DateWithDayFormat.parse("2030-01-01")),
      transactionFromDateTime = Some(DateWithDayFormat.parse("2020-01-01")),
      transactionToDateTime = Some(DateWithDayFormat.parse("2030-01-01")),
      apiStandard = Some("UKOpenBanking"),
      apiVersion = Some("4.0.1")
    ).openOrThrowException("test consent creation failed")
    consent.consentId
  }

  // Create a UK consent row with an arbitrary apiStandard value (to simulate a foreign-standard
  // or legacy consent for the cross-standard boundary test).
  private def createConsentWithStandard(standard: Option[String]): String =
    Consents.consentProvider.vend.saveUKConsent(
      user = Some(resourceUser1),
      bankId = None,
      accountIds = None,
      consumerId = None,
      permissions = consentPermissions,
      expirationDateTime = Some(DateWithDayFormat.parse("2030-01-01")),
      transactionFromDateTime = Some(DateWithDayFormat.parse("2020-01-01")),
      transactionToDateTime = Some(DateWithDayFormat.parse("2030-01-01")),
      apiStandard = standard,
      apiVersion = Some("4.0.1")
    ).openOrThrowException("test consent creation failed").consentId

  // A pending (not yet authorised -- no bound PSU) consent, created by "consumer" (the OAuth1
  // consumer backing user1). For the cross-consumer regression tests: user2 authenticates with a
  // *different* consumer (consumer2, see DefaultUsers), so this simulates a second TPP trying to
  // reach a first TPP's still-pending consent before any PSU has authorised it.
  private def createPendingConsentForConsumer1(): String =
    Consents.consentProvider.vend.saveUKConsent(
      user = None,
      bankId = None,
      accountIds = None,
      consumerId = Some(testConsumer.consumerId),
      permissions = consentPermissions,
      expirationDateTime = Some(DateWithDayFormat.parse("2030-01-01")),
      transactionFromDateTime = Some(DateWithDayFormat.parse("2020-01-01")),
      transactionToDateTime = Some(DateWithDayFormat.parse("2030-01-01")),
      apiStandard = Some("UKOpenBanking"),
      apiVersion = Some("4.0.1")
    ).openOrThrowException("test consent creation failed").consentId

  // ── Cross-standard exercise boundary (ConsentUtil.assertConsentStandard) ──
  Feature("A consent may only be exercised by the standard that created it") {
    import code.api.util.Consent
    Scenario("a UK consent is accepted by the UK gate, rejected by OBP and BG gates", UKOpenBankingV401AccountInfo) {
      val consentId = createConsentWithStandard(Some(Consent.ConsentStandardUK))
      Consent.assertConsentStandardById(consentId, Consent.ConsentStandardUK) should equal(None)
      Consent.assertConsentStandardById(consentId, Consent.ConsentStandardOBP).isDefined should equal(true)
      Consent.assertConsentStandardById(consentId, Consent.ConsentStandardBG).isDefined should equal(true)
    }
    Scenario("an OBP consent is rejected by the UK gate", UKOpenBankingV401AccountInfo) {
      val consentId = createConsentWithStandard(Some(Consent.ConsentStandardOBP))
      Consent.assertConsentStandardById(consentId, Consent.ConsentStandardUK).isDefined should equal(true)
      Consent.assertConsentStandardById(consentId, Consent.ConsentStandardOBP) should equal(None)
    }
    Scenario("a legacy consent with no standard is grandfathered for every gate", UKOpenBankingV401AccountInfo) {
      val consentId = createConsentWithStandard(None)
      Consent.assertConsentStandardById(consentId, Consent.ConsentStandardUK) should equal(None)
      Consent.assertConsentStandardById(consentId, Consent.ConsentStandardOBP) should equal(None)
      Consent.assertConsentStandardById(consentId, Consent.ConsentStandardBG) should equal(None)
    }
  }

  // ── AccountAccessApi ───────────────────────────────────────────────
  Feature("UKOB v4.0.1 POST /aisp/account-access-consents") {
    Scenario("authenticated with real body -> 201 real ConsentId", UKOpenBankingV401AccountInfo) {
      val response = postAuthed(consentPostBody, "aisp", "account-access-consents")
      response.code should equal(201)
      val consentId = (response.body \ "Data" \ "ConsentId").extractAs[String]
      consentId should not be empty
      Consents.consentProvider.vend.getConsentByConsentId(consentId).isDefined should equal(true)
      (response.body \ "Data" \ "Permissions").extract[List[String]] should equal(consentPermissions)
      // v4.0.1 four-letter status codes on the wire (not the stored long name) + StatusReason.
      (response.body \ "Data" \ "Status").extractAs[String] should equal("AWAU")
      (response.body \ "Data" \ "StatusReason" \ "StatusReasonCode").extract[List[String]] should equal(List("U036"))
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      postUnauthed(consentPostBody, "aisp", "account-access-consents").code should equal(401)
    }
    // Creating a consent is a client-credentials call: the TPP is authenticated as an app and no PSU
    // exists yet. A doc listing AuthenticatedUserIsRequired sends ResourceDocMiddleware down
    // anonymousAccess, which 401s a request carrying no user. Pinned here because nothing else would
    // notice the doc's error list changing back -- the endpoint would keep working for as long as OAuth2
    // token parsing auto-vivifies a user for a client-credentials token, and start 401ing the day
    // that stops.
    Scenario("ResourceDoc needs only an identified application, so a PSU-less TPP call is not rejected", UKOpenBankingV401AccountInfo) {
      val docs = ResourceDoc.getResourceDocs(
        List(buildOperationId(ApiVersion.ukOpenBankingV401, "createAccountAccessConsents")))
      docs should not be empty
      docs.foreach(_.requiresApplicationButNotUser shouldBe true)
    }
    Scenario("all three datetime fields omitted -> 201, open-ended (no expiry/date restriction)", UKOpenBankingV401AccountInfo) {
      val bodyWithoutDates =
        """{
          |  "Data": {
          |    "Permissions": ["ReadAccountsBasic"]
          |  },
          |  "Risk": {}
          |}""".stripMargin
      val response = postAuthed(bodyWithoutDates, "aisp", "account-access-consents")
      response.code should equal(201)
      val consentId = (response.body \ "Data" \ "ConsentId").extractAs[String]
      val consent = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("consent")
      // MappedDateTime fields left unset by a null write come back as Java null, not a sentinel date.
      consent.expirationDateTime should equal(null)
      consent.transactionFromDateTime should equal(null)
      consent.transactionToDateTime should equal(null)
    }
    Scenario("full ISO-8601 datetime with time and offset is preserved, not truncated to a bare date", UKOpenBankingV401AccountInfo) {
      val bodyWithFullDatetime =
        """{
          |  "Data": {
          |    "Permissions": ["ReadAccountsBasic"],
          |    "ExpirationDateTime": "2030-06-15T13:45:30+02:00",
          |    "TransactionFromDateTime": "2020-01-01",
          |    "TransactionToDateTime": "2030-01-01"
          |  },
          |  "Risk": {}
          |}""".stripMargin
      val response = postAuthed(bodyWithFullDatetime, "aisp", "account-access-consents")
      response.code should equal(201)
      val consentId = (response.body \ "Data" \ "ConsentId").extractAs[String]
      val consent = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("consent")
      // 2030-06-15T13:45:30+02:00 == 2030-06-15T11:45:30Z -- if the parser truncated to the bare
      // date (the pre-fix DateWithDayFormat behaviour), this would be 2030-06-15T00:00:00Z instead.
      consent.expirationDateTime.getTime should equal(
        java.time.OffsetDateTime.parse("2030-06-15T13:45:30+02:00").toInstant.toEpochMilli)
    }
    Scenario("malformed datetime -> 400, not 500", UKOpenBankingV401AccountInfo) {
      val bodyWithBadDate =
        """{
          |  "Data": {
          |    "Permissions": ["ReadAccountsBasic"],
          |    "ExpirationDateTime": "not-a-date",
          |    "TransactionFromDateTime": "2020-01-01",
          |    "TransactionToDateTime": "2030-01-01"
          |  },
          |  "Risk": {}
          |}""".stripMargin
      postAuthed(bodyWithBadDate, "aisp", "account-access-consents").code should equal(400)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/account-access-consents/CONSENT_ID") {
    Scenario("authenticated with real consent -> 200 real data", UKOpenBankingV401AccountInfo) {
      val consentId = createRealConsent()
      val response = getAuthed("aisp", "account-access-consents", consentId)
      response.code should equal(200)
      (response.body \ "Data" \ "ConsentId").extractAs[String] should equal(consentId)
      (response.body \ "Data" \ "Permissions").extract[List[String]] should equal(consentPermissions)
      // freshly-created consent is AWAITINGAUTHORISATION → wire code AWAU
      (response.body \ "Data" \ "Status").extractAs[String] should equal("AWAU")
    }
    Scenario("authenticated with unknown consent -> 403", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "account-access-consents", "fake-consentid").code should equal(403)
    }
    // A caller who is not entitled to a consent must not be able to tell "there is no such consent"
    // from "that one is not yours". The two used to answer differently -- 400 with the id spelled
    // back, against 403 -- which turns the endpoint into a way of confirming that an id exists.
    // Berlin Group's equivalents already answer the same thing both ways.
    Scenario("a consent that does not exist and one that is not yours answer identically", UKOpenBankingV401AccountInfo) {
      val someoneElses = createRealConsent() // resourceUser1's, created under testConsumer

      val missing = getAuthedAsUser2("aisp", "account-access-consents", "no-such-consent-at-all")
      val foreign = getAuthedAsUser2("aisp", "account-access-consents", someoneElses)

      withClue("the two answers differ, so the endpoint confirms which ids exist: ") {
        missing.code should equal(foreign.code)
        missing.body should equal(foreign.body)
      }
      missing.code should equal(403)

      And("neither answer names a consent")
      val message = missing.body.extractAs[ErrorMessage].message
      message should startWith(ConsentNotFound)
      message should not include someoneElses
      message should not include "no-such-consent-at-all"
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "account-access-consents", "fake-consentid").code should equal(401)
    }
    // IDOR regression (currently RED): the endpoint only checks that the consent exists, never
    // that the caller owns it (see Http4sUKOBv401AccountInfo.getAccountAccessConsentsConsentId,
    // which discards the resolved user via `(_, cc)` before the lookup). Any authenticated party
    // can currently read any other party's consent details -- this must become a 403
    // ConsentDoesNotMatchUser once the ownership check is added, mirroring the identity contract
    // already enforced at consent authorise time (Http4s510: consent.userId == user.userId).
    Scenario("authenticated as a different user than the consent owner -> 403, not 200", UKOpenBankingV401AccountInfo) {
      val consentId = createRealConsent() // owned by resourceUser1
      val response = getAuthedAsUser2("aisp", "account-access-consents", consentId)
      response.code should equal(403)
      // The refusal is still a 403 and still has no side effect, which is what this scenario
      // guards. Only the wording moved: these endpoints now answer ConsentNotFound whatever the
      // reason, so a caller cannot tell "that one is not yours" from "there is no such consent".
      // The specific reason is logged instead.
      response.body.extractAs[ErrorMessage].message should startWith(ConsentNotFound)
    }
    // Cross-consumer regression (currently RED): a pending consent (no bound PSU yet) is
    // currently readable by ANY authenticated party, because the ownership check
    // (Option(consent.userId).forall(_.isBlank) || ...) deliberately lets pending consents
    // through -- it only guards against a *different bound user*, not a *different consumer*.
    // getAuthedAsUser2 authenticates as consumer2 (see DefaultUsers), a different OAuth1
    // consumer than the one that created this pending consent (testConsumer/consumer). Once
    // fixed, a different consumer must get 403 ConsentDoesNotMatchConsumer here.
    Scenario("authenticated as a different consumer than the creator, pending consent -> 403, not 200", UKOpenBankingV401AccountInfo) {
      val consentId = createPendingConsentForConsumer1()
      val response = getAuthedAsUser2("aisp", "account-access-consents", consentId)
      response.code should equal(403)
      // The refusal is still a 403 and still has no side effect, which is what this scenario
      // guards. Only the wording moved: these endpoints now answer ConsentNotFound whatever the
      // reason, so a caller cannot tell "that one is not yours" from "there is no such consent".
      // The specific reason is logged instead.
      response.body.extractAs[ErrorMessage].message should startWith(ConsentNotFound)
    }
  }
  Feature("UKOB v4.0.1 DELETE /aisp/account-access-consents/CONSENT_ID") {
    Scenario("full consent lifecycle: create -> get -> delete -> get", UKOpenBankingV401AccountInfo) {
      val consentId = createRealConsent()

      getAuthed("aisp", "account-access-consents", consentId).code should equal(200)

      deleteAuthed("aisp", "account-access-consents", consentId).code should equal(204)

      val afterDelete = getAuthed("aisp", "account-access-consents", consentId)
      afterDelete.code should equal(200)
      // stored status is REVOKED, but the v4.0.1 wire format reports the spec's CANC code
      (afterDelete.body \ "Data" \ "Status").extractAs[String] should equal("CANC")
    }
    Scenario("authenticated with unknown consent -> 403", UKOpenBankingV401AccountInfo) {
      // Same answer as a consent that exists but is not the caller's, on purpose -- see the GET twin.
      deleteAuthed("aisp", "account-access-consents", "fake-consentid").code should equal(403)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      deleteUnauthed("aisp", "account-access-consents", "fake-consentid").code should equal(401)
    }
    // IDOR regression (currently RED, most severe of the two): deleteAccountAccessConsentsConsentId
    // (Http4sUKOBv401AccountInfo) resolves the consent by id and calls
    // Consents.consentProvider.vend.revoke(consentId) directly -- no ownership check at all. Any
    // authenticated party can currently revoke any other party's consent. Once fixed this must be
    // a 403 ConsentDoesNotMatchUser, and -- critically -- the consent's stored status must be left
    // untouched (still AWAITINGAUTHORISATION), proving the rejected delete had zero side effect.
    Scenario("authenticated as a different user than the consent owner -> 403, and consent is left untouched", UKOpenBankingV401AccountInfo) {
      val consentId = createRealConsent() // owned by resourceUser1
      val response = deleteAuthedAsUser2("aisp", "account-access-consents", consentId)
      response.code should equal(403)
      // The refusal is still a 403 and still has no side effect, which is what this scenario
      // guards. Only the wording moved: these endpoints now answer ConsentNotFound whatever the
      // reason, so a caller cannot tell "that one is not yours" from "there is no such consent".
      // The specific reason is logged instead.
      response.body.extractAs[ErrorMessage].message should startWith(ConsentNotFound)

      val stillThere = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("consent")
      stillThere.status should equal(ConsentStatus.AWAITINGAUTHORISATION.toString)
    }
    // Cross-consumer regression (currently RED, most severe of this pair): a pending consent
    // (no bound PSU yet) is currently revokable by ANY authenticated party -- same root cause
    // as the GET cross-consumer gap above (the ownership check treats "no bound user yet" as
    // "anyone may proceed"). getAuthedAsUser2/deleteAuthedAsUser2 authenticate as consumer2, a
    // different OAuth1 consumer than the one that created this pending consent. Once fixed,
    // this must be 403 ConsentDoesNotMatchConsumer, and the consent must be left untouched.
    Scenario("authenticated as a different consumer than the creator, pending consent -> 403, and consent is left untouched", UKOpenBankingV401AccountInfo) {
      val consentId = createPendingConsentForConsumer1()
      val response = deleteAuthedAsUser2("aisp", "account-access-consents", consentId)
      response.code should equal(403)
      // The refusal is still a 403 and still has no side effect, which is what this scenario
      // guards. Only the wording moved: these endpoints now answer ConsentNotFound whatever the
      // reason, so a caller cannot tell "that one is not yours" from "there is no such consent".
      // The specific reason is logged instead.
      response.body.extractAs[ErrorMessage].message should startWith(ConsentNotFound)

      val stillThere = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("consent")
      stillThere.status should equal(ConsentStatus.AWAITINGAUTHORISATION.toString)
    }
  }
  // ── Consent.grantUKConsentAccountAccess (Gap 4 fix) ───────────────────
  // Regression test for the previously-unverified scenario: before this fix,
  // createUKConsentJWT wrote every permission as ConsentView(bank_id=null,
  // account_id=null, view_id=permission) — a row that could never match a real
  // account (see User.hasAccountAccess: plain bank_id/account_id equality, no
  // wildcard) — so a UK consent's declared Permissions had zero effect on what
  // could actually be read. This exercises the fix at the same access-check
  // layer checkViewAccessAndReturnView (and therefore every UK data endpoint)
  // relies on, since the full HTTP path requires a Bearer JWT with a consent_id
  // claim that this OAuth1-signed test suite cannot mint (see the comment above
  // "GET /aisp/accounts" below).
  Feature("UKOB v4.0.1 Consent.grantUKConsentAccountAccess binds permissions to the selected account only") {
    Scenario("the consent's scope lands in its JWT, and the PSU gains nothing", UKOpenBankingV401AccountInfo) {
      val userExtended = UserExtended(resourceUser1)
      val bankIdAccountId = BankIdAccountId(testBankId1, testAccountId1)

      // Baseline: ServerSetupWithTestData's default view grants don't include the UK read views.
      userExtended.hasAccountAccess(
        Views.views.vend.getOrCreateSystemView(Constant.SYSTEM_READ_ACCOUNTS_BASIC_VIEW_ID).openOrThrowException("view"),
        bankIdAccountId, None) should equal(false)

      val consentId = createRealConsent() // permissions = List("ReadAccountsBasic") only
      val consent = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("consent")

      val result = Await.result(
        Consent.grantUKConsentAccountAccess(resourceUser1, testBankId1, List(acc), consent, None),
        10.seconds)
      result.isDefined should equal(true)

      // The JWT is the consent's scope: binding replaces the (null, null, permission) placeholders
      // createUKConsentJWT wrote with the real account, for the declared permission and no other.
      // What that scope is worth at request time is pinned in UKOpenBankingV401ConsentScopingTests,
      // which drives the whole applyUKRules path.
      val boundViews = {
        implicit val formats = code.api.util.CustomJsonFormats.formats
        val updated = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("consent")
        code.api.util.JwtUtil.getSignedPayloadAsJson(updated.jsonWebToken)
          .map(com.openbankproject.commons.util.JsonAliases.parse(_).extractAs[code.api.util.ConsentJWT])
          .openOrThrowException("consent jwt").views
      }
      boundViews.map(v => (v.bank_id, v.account_id, v.view_id)) should equal(
        List((testBankId1.value, acc, Constant.SYSTEM_READ_ACCOUNTS_BASIC_VIEW_ID)))

      // And the PSU is left exactly as they were. Binding used to write AccountAccess rows under
      // the PSU, which is what made every consent that PSU granted share one set of rows; the
      // consent's access now belongs to a principal of its own.
      userExtended.hasAccountAccess(
        Views.views.vend.getOrCreateSystemView(Constant.SYSTEM_READ_ACCOUNTS_BASIC_VIEW_ID).openOrThrowException("view"),
        bankIdAccountId, None) should equal(false)
      userExtended.hasAccountAccess(
        Views.views.vend.getOrCreateSystemView(Constant.SYSTEM_READ_BALANCES_VIEW_ID).openOrThrowException("view"),
        bankIdAccountId, None) should equal(false)
    }
  }

  // ── Consent.grantUKConsentAccountAccess must reject accounts the PSU does not hold ──
  // Regression test for the account-ownership gap: grantUKConsentAccountAccess only verified
  // that the requested account_ids *exist* (checkBankAccountExists), never that the PSU
  // authorising the consent actually holds them. Without this check, any authenticated user
  // could authorise a UK consent naming ANY existing account_id (e.g. testAccountId1, held by
  // resourceUser1) and be granted every consented view on it -- an account-access IDOR. This
  // mirrors the existing "binds permissions to the selected account only" scenario above but
  // asserts on account holder-ship (AccountHolders.getAccountsHeld) rather than permission scope.
  Feature("UKOB v4.0.1 Consent.grantUKConsentAccountAccess rejects an account the PSU does not hold") {
    Scenario("resourceUser2 tries to authorise a consent naming resourceUser1's account -> rejected, no access granted", UKOpenBankingV401AccountInfo) {
      val userExtended = UserExtended(resourceUser2)
      val bankIdAccountId = BankIdAccountId(testBankId1, testAccountId1)

      // testAccountId1 is held by resourceUser1 (ServerSetupWithTestData.beforeEach), not resourceUser2.
      code.accountholders.AccountHolders.accountHolders.vend
        .getAccountsHeld(testBankId1, resourceUser2)
        .contains(bankIdAccountId) should equal(false)

      val consentId = createRealConsent() // permissions = List("ReadAccountsBasic")
      val consent = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("consent")

      val result = Await.result(
        Consent.grantUKConsentAccountAccess(resourceUser2, testBankId1, List(acc), consent, None),
        10.seconds)
      result.isDefined should equal(false)
      result match {
        case Failure(msg, _, _) => msg should include("OBP-35037")
        case other => fail(s"expected Failure(OBP-35037...), got $other")
      }

      // No AccountAccess row must have been created for resourceUser2 on this account.
      userExtended.hasAccountAccess(
        Views.views.vend.getOrCreateSystemView(Constant.SYSTEM_READ_ACCOUNTS_BASIC_VIEW_ID).openOrThrowException("view"),
        bankIdAccountId, None) should equal(false)
    }
  }

  // Regression coverage for Gap 14 (UK consents previously never expired): checkUKConsent must
  // reactively reject an AUTHORISED consent whose ExpirationDateTime has passed, independent of
  // ConsentScheduler's proactive sweep timing. Exercised by calling Consent.checkUKConsent
  // directly with a hand-built CallContext carrying a self-signed Bearer JWT with a consent_id
  // claim -- JwtUtil.getOptionalClaim only parses the JWT structurally (SignedJWT.parse), it does
  // not verify the signature, so this doesn't need to be signed with the real shared secret. This
  // sidesteps the suite-wide limitation noted above (OAuth1-signed test requests carry no real
  // Bearer JWT) for the one scenario that specifically needs one.
  Feature("UKOB v4.0.1 Consent.checkUKConsent rejects an authorised consent past its ExpirationDateTime") {
    Scenario("expired consent -> Failure(ConsentExpiredIssue), not silently accepted", UKOpenBankingV401AccountInfo) {
      val consent = Consents.consentProvider.vend.saveUKConsent(
        user = Some(resourceUser1),
        bankId = None,
        accountIds = None,
        consumerId = None,
        permissions = consentPermissions,
        expirationDateTime = Some(new java.util.Date(System.currentTimeMillis() - 60000L)), // 1 minute ago
        transactionFromDateTime = None,
        transactionToDateTime = None,
        apiStandard = Some("UKOpenBanking"),
        apiVersion = Some("4.0.1")
      ).openOrThrowException("consent creation failed")
      Consents.consentProvider.vend.updateConsentUser(consent.consentId, resourceUser1)
      Consents.consentProvider.vend.updateConsentStatus(consent.consentId, ConsentStatus.AUTHORISED)

      val claimsSet = new com.nimbusds.jwt.JWTClaimsSet.Builder()
        .claim("consent_id", consent.consentId)
        .build()
      val jwt = CertificateUtil.jwtWithHmacProtection(claimsSet)
      val callContext = CallContext(authReqHeaderField = Full(s"Bearer $jwt"))

      Consent.checkUKConsent(resourceUser1, Some(callContext)) match {
        case Failure(msg, _, _) => msg.contains(ConsentExpiredIssue) should equal(true)
        case other => fail(s"expected Failure(ConsentExpiredIssue), got $other")
      }
    }
  }

  // Gap 12 (re-authentication) security guards on POST /obp/v5.1.0/banks/BANK_ID/consents/
  // CONSENT_ID/authorise/challenge -- the first step of the ceremony, so it can be exercised
  // without a completed SCA/OTP. The successful re-auth path (start challenge -> answer OTP ->
  // stays AUTHORISED) needs the full OTP ceremony, which has no test harness in this repo yet
  // (the authorise endpoints shipped with no coverage), so it's not asserted here; these cover
  // the security-relevant rejection branches the re-auth relaxation introduces.
  private def scaChallengeRequest(consentId: String) =
    (baseRequest / "obp" / "v5.1.0" / "banks" / testBankId1.value / "consents" / consentId / "authorise" / "challenge").POST
  // Option, because the state that matters for the authorise guards is the one a TPP actually
  // creates: no PSU bound yet. saveUKConsent writes mUserId straight from this.
  private def createUKConsent(user: Option[com.openbankproject.commons.model.User], expiration: Option[java.util.Date]): String = {
    val consent = Consents.consentProvider.vend.saveUKConsent(
      user = user, bankId = None, accountIds = None, consumerId = None,
      permissions = consentPermissions, expirationDateTime = expiration,
      transactionFromDateTime = None, transactionToDateTime = None,
      apiStandard = Some("UKOpenBanking"), apiVersion = Some("4.0.1")
    ).openOrThrowException("consent creation failed")
    consent.consentId
  }
  Feature("UKOB v4.0.1 re-authentication guards on the SCA challenge endpoint") {
    Scenario("challenge-start on an already-authorised consent bound to a different PSU -> 403", UKOpenBankingV401AccountInfo) {
      val consentId = createUKConsent(Some(resourceUser1), Some(new java.util.Date(System.currentTimeMillis() + 3600000L)))
      Consents.consentProvider.vend.updateConsentUser(consentId, resourceUser1)
      Consents.consentProvider.vend.updateConsentStatus(consentId, ConsentStatus.AUTHORISED)
      // user2 != the bound resourceUser1 -> hijack guard rejects
      val response = makePostRequest(scaChallengeRequest(consentId) <@ (user2), "")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message.contains(ConsentDoesNotMatchUser) should equal(true)
    }
    Scenario("challenge-start on an authorised consent past its ExpirationDateTime -> 400 ConsentExpiredIssue", UKOpenBankingV401AccountInfo) {
      val consentId = createUKConsent(Some(resourceUser1), Some(new java.util.Date(System.currentTimeMillis() - 60000L)))
      Consents.consentProvider.vend.updateConsentUser(consentId, resourceUser1)
      Consents.consentProvider.vend.updateConsentStatus(consentId, ConsentStatus.AUTHORISED)
      val response = makePostRequest(scaChallengeRequest(consentId) <@ (user1), "")
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message.contains(ConsentExpiredIssue) should equal(true)
    }
    // Note: the terminal-status rejection (EXPIRED/REJECTED can't be re-authed) is enforced by
    // ukReAuthableStatuses not containing those; it isn't asserted via a third HTTP scenario here
    // because a second same-user OAuth1 call within this block collides on the test harness's
    // nonce/timestamp replay check (a harness artifact -- production UK uses OAuth2 Bearer).
  }

  // An OBP consent revoked through the OBP revoke endpoints is REVOKED, a status the UK authorise
  // endpoints accept for re-authentication. Both endpoints refuse it by its standard, so its owner
  // cannot turn it back to AUTHORISED.
  Feature("UKOB v4.0.1 the authorise endpoints act on UK consents only") {
    import code.api.util.Consent
    // A revoked OBP consent bound to resourceUser1, so only the standard check stands in the way.
    def revokedObpConsent(): String = {
      val consentId = createConsentWithStandard(Some(Consent.ConsentStandardOBP))
      Consents.consentProvider.vend.updateConsentUser(consentId, resourceUser1)
      Consents.consentProvider.vend.updateConsentStatus(consentId, ConsentStatus.REVOKED)
      consentId
    }
    Scenario("challenge-start on a revoked OBP consent of the caller -> 403 ConsentDoesNotMatchStandard", UKOpenBankingV401AccountInfo) {
      val consentId = revokedObpConsent()
      val response = makePostRequest(scaChallengeRequest(consentId) <@ (user1), "")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should include(ConsentDoesNotMatchStandard)
    }
    Scenario("authorise on a revoked OBP consent of the caller -> 403 ConsentDoesNotMatchStandard, consent stays REVOKED", UKOpenBankingV401AccountInfo) {
      val consentId = revokedObpConsent()
      val response = makePostRequest(authoriseRequest(consentId) <@ (user1),
        s"""{"account_ids":["$acc"],"challenge_id":"any","answer":"123"}""")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should include(ConsentDoesNotMatchStandard)
      storedConsent(consentId).status should equal(ConsentStatus.REVOKED.toString)
    }
  }

  // Gap 15: every UK v4.0.1 response carries x-fapi-interaction-id (FAPI tracing). Uses a stub
  // endpoint that returns 200 so the assertion is purely about the header, independent of consent.
  Feature("UKOB v4.0.1 x-fapi-interaction-id response header") {
    Scenario("generated as a UUID when the request omits it", UKOpenBankingV401AccountInfo) {
      val response = getAuthed("aisp", "accounts", "fake-accountid", "beneficiaries")
      response.code should equal(200)
      val interactionId = response.headers.map(_.get("x-fapi-interaction-id")).orNull
      interactionId should not be null
      interactionId should not be empty
      // a generated value is a UUID
      java.util.UUID.fromString(interactionId).toString should equal(interactionId)
    }
    Scenario("echoed verbatim when the request supplies it", UKOpenBankingV401AccountInfo) {
      val supplied = "test-interaction-id-12345"
      val response = makeGetRequest(
        v401("aisp", "accounts", "fake-accountid", "beneficiaries").GET <@ (user1),
        List(("x-fapi-interaction-id", supplied)))
      response.code should equal(200)
      response.headers.map(_.get("x-fapi-interaction-id")).orNull should equal(supplied)
    }
  }

  // ── AccountsApi ────────────────────────────────────────────────────
  // checkUKConsent extracts the `consent_id` claim from the Bearer access token (no external
  // Hydra call since Consent.checkUKConsent dropped the Hydra dependency). These OAuth1-signed
  // test requests carry no Bearer JWT at all, so the claim lookup deterministically fails ->
  // 403 ConsentIdClaimMissing, mirroring "authenticated but no bound consent" in production.
  Feature("UKOB v4.0.1 GET /aisp/accounts") {
    Scenario("authenticated without a consent-bound token -> 403", UKOpenBankingV401AccountInfo) {
      val response = getAuthed("aisp", "accounts")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message.trim should equal(ConsentIdClaimMissing.trim)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID") {
    // Issue A fix: this endpoint now runs checkUKConsent before the account lookup, matching
    // its sibling /balances and /transactions endpoints below. This OAuth1-signed test suite
    // carries no Bearer JWT, so the consent check deterministically 403s here -- the previous
    // "200 real account data" scenarios (dropped) actually reached real data with zero consent
    // enforcement, which was Issue A itself.
    Scenario("authenticated without a consent-bound token -> 403", UKOpenBankingV401AccountInfo) {
      grantUKReadViews(testAccountId1, resourceUser1)
      val response = getAuthed("aisp", "accounts", acc)
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message.trim should equal(ConsentIdClaimMissing.trim)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", acc).code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/balances") {
    Scenario("authenticated without a consent-bound token -> 403", UKOpenBankingV401AccountInfo) {
      val response = getAuthed("aisp", "accounts", acc, "balances")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message.trim should equal(ConsentIdClaimMissing.trim)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", acc, "balances").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/beneficiaries") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "accounts", "fake-accountid", "beneficiaries").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", "fake-accountid", "beneficiaries").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/direct-debits") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "accounts", "fake-accountid", "direct-debits").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", "fake-accountid", "direct-debits").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/offers") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "accounts", "fake-accountid", "offers").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", "fake-accountid", "offers").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/parties") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "accounts", "fake-accountid", "parties").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", "fake-accountid", "parties").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/party") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "accounts", "fake-accountid", "party").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", "fake-accountid", "party").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/product") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "accounts", "fake-accountid", "product").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", "fake-accountid", "product").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/scheduled-payments") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "accounts", "fake-accountid", "scheduled-payments").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", "fake-accountid", "scheduled-payments").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/standing-orders") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "accounts", "fake-accountid", "standing-orders").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", "fake-accountid", "standing-orders").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/statements") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "accounts", "fake-accountid", "statements").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", "fake-accountid", "statements").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/statements/STATEMENT_ID") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "accounts", "fake-accountid", "statements", "fake-statementid").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", "fake-accountid", "statements", "fake-statementid").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/statements/STATEMENT_ID/file") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "accounts", "fake-accountid", "statements", "fake-statementid", "file").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", "fake-accountid", "statements", "fake-statementid", "file").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/statements/STATEMENT_ID/transactions") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "accounts", "fake-accountid", "statements", "fake-statementid", "transactions").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", "fake-accountid", "statements", "fake-statementid", "transactions").code should equal(401)
    }
  }
  // ── TransactionsApi ────────────────────────────────────────────────
  // See the "no external Hydra call" note above Feature("UKOB v4.0.1 GET /aisp/accounts").
  Feature("UKOB v4.0.1 GET /aisp/accounts/ACCOUNT_ID/transactions") {
    Scenario("authenticated without a consent-bound token -> 403", UKOpenBankingV401AccountInfo) {
      val response = getAuthed("aisp", "accounts", acc, "transactions")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message.trim should equal(ConsentIdClaimMissing.trim)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "accounts", acc, "transactions").code should equal(401)
    }
  }

  // ── BalancesApi ────────────────────────────────────────────────────
  // DATA-DEPENDENT: checkUKConsent requires a consent-bound token (see class doc above).
  Feature("UKOB v4.0.1 GET /aisp/balances") {
    Scenario("authenticated", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "balances").code should not equal (401)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "balances").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/beneficiaries") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "beneficiaries").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "beneficiaries").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/direct-debits") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "direct-debits").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "direct-debits").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/offers") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "offers").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "offers").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/party") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "party").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "party").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/products") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "products").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "products").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/scheduled-payments") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "scheduled-payments").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "scheduled-payments").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/standing-orders") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "standing-orders").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "standing-orders").code should equal(401)
    }
  }
  Feature("UKOB v4.0.1 GET /aisp/statements") {
    Scenario("authenticated -> 200", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "statements").code should equal(200)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "statements").code should equal(401)
    }
  }
  // DATA-DEPENDENT: checkUKConsent requires a consent-bound token (see class doc above).
  Feature("UKOB v4.0.1 GET /aisp/transactions") {
    Scenario("authenticated", UKOpenBankingV401AccountInfo) {
      getAuthed("aisp", "transactions").code should not equal (401)
    }
    Scenario("unauthenticated -> 401", UKOpenBankingV401AccountInfo) {
      getUnauthed("aisp", "transactions").code should equal(401)
    }
  }

  // A refused authorisation must leave the consent exactly as it found it.
  //
  // POST .../consents/CONSENT_ID/authorise used to bind the PSU (updateConsentUser) before
  // grantUKConsentAccountAccess had decided whether the request was acceptable at all, and nothing
  // in the sequence is transactional. A rejected attempt therefore claimed the consent for whoever
  // made it: status still AWAITINGAUTHORISATION, mUserId now the caller. From there the
  // ConsentDoesNotMatchUser guard at the top of the same endpoint locked the genuine PSU out of
  // their own consent, and the creating TPP lost its GET/DELETE as well, with no way back through
  // the API. Consent ids reach the browser in the authorisation redirect, so one failing request
  // from anyone who had seen one was enough to destroy it.
  //
  // The endpoint asserts the outcome; the DB assertions after it are the actual regression -- a
  // 400 alone was always true, and was true while the consent was being claimed.
  private def authoriseRequest(consentId: String) =
    (baseRequest / "obp" / "v5.1.0" / "banks" / testBankId1.value / "consents" / consentId / "authorise").POST
  private def storedConsent(consentId: String) =
    Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException(s"consent $consentId")
  // An unbound consent stores mUserId as null rather than "", so read it defensively -- the
  // assertion is "nobody", and both spellings mean that.
  private def boundPsuOf(consentId: String): String =
    Option(storedConsent(consentId).userId).map(_.trim).getOrElse("")

  // The profile defines the authentication journey as taking place in the context of one consent:
  // the ConsentId is the intent identifier, and the intent id is carried into the request object so
  // that "the access token that is eventually generated [is] bound to a specific consent". OBP mints
  // its own OTP challenge instead of using that mechanism, so the binding the profile gets
  // structurally has to be asserted here -- and the connector will not do it: LocalMappedConnector's
  // validateChallengeAnswerC4 ignores the consentId it is handed and matches on challengeId, answer
  // and userId alone. The Berlin Group twin of this endpoint already asserts it
  // (Http4sBGv13AIS: startedChallenge.consentId.contains(consentId)).
  Feature("UKOB v4.0.1 a challenge only authorises the consent it was minted for") {
    Scenario("a challenge minted on one consent cannot authorise another -> 400, and the other consent is untouched", UKOpenBankingV401AccountInfo) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val expiry = Some(new java.util.Date(System.currentTimeMillis() + 3600000L))
      // Two consents the same PSU may authorise. The PSU guard at the top of the authorise endpoint
      // passes for both, so nothing but the binding stands between them.
      val challenged = createUKConsent(None, expiry)
      val other = createUKConsent(None, expiry)

      val challenge = makePostRequest(scaChallengeRequest(challenged) <@ (user1), "")
      challenge.code should equal(200)
      val challengeId = (challenge.body \ "challenge_id").extractAs[String]

      When("the challenge minted on one consent is answered against the other")
      val refused = makePostRequest(authoriseRequest(other) <@ (user1),
        s"""{"account_ids":["$acc"],"challenge_id":"$challengeId","answer":"123"}""")

      Then("it is refused with the same answer the Berlin Group twin gives")
      refused.code should equal(400)
      refused.body.extractAs[ErrorMessage].message should include("OBP-40022")

      // The refusal is the point, but so is what it did not do: an authorisation that got this far
      // used to bind the PSU and flip the status on a consent nobody authenticated for.
      And("the consent it was aimed at is left exactly as it was")
      boundPsuOf(other) should equal("")
      storedConsent(other).status should equal(ConsentStatus.AWAITINGAUTHORISATION.toString)

      And("so is the consent the challenge actually belonged to")
      boundPsuOf(challenged) should equal("")
      storedConsent(challenged).status should equal(ConsentStatus.AWAITINGAUTHORISATION.toString)
    }
  }

  // The challenge type the caller asks for is the type that has to be stored. createChallengesC2
  // took the ChallengeType argument and then wrote OBP_TRANSACTION_REQUEST_CHALLENGE for every
  // caller, so every consent challenge -- UK here, Berlin Group through the same connector call --
  // was persisted as a transaction-request challenge. The column is what an operator reads to tell
  // a payment SCA from a consent SCA, and what any connector implementing this trait is handed.
  Feature("UKOB v4.0.1 the consent SCA challenge is stored as a consent challenge") {
    Scenario("challenge-start persists challengeType OBP_CONSENT_CHALLENGE, bound to the consent", UKOpenBankingV401AccountInfo) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val consentId = createUKConsent(None, Some(new java.util.Date(System.currentTimeMillis() + 3600000L)))

      val challenge = makePostRequest(scaChallengeRequest(consentId) <@ (user1), "")
      challenge.code should equal(200)
      val challengeId = (challenge.body \ "challenge_id").extractAs[String]

      val stored = Challenges.ChallengeProvider.vend.getChallenge(challengeId)
        .openOrThrowException(s"challenge $challengeId")
      stored.challengeType should equal(ChallengeType.OBP_CONSENT_CHALLENGE.toString)
      stored.consentId should equal(Some(consentId))
    }
  }

  Feature("UKOB v4.0.1 a refused authorisation does not claim the consent") {
    Scenario("account_ids naming an account the PSU does not hold -> refused, consent left unbound", UKOpenBankingV401AccountInfo) {
      // The dummy SCA answer is `123` only when this is set; test props leave it unset, so the
      // challenge would otherwise refuse before the account check is ever reached. Same as the
      // Berlin Group authorisation scenarios do.
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      // Created the way a TPP creates one: no PSU yet.
      val consentId = createUKConsent(None, Some(new java.util.Date(System.currentTimeMillis() + 3600000L)))
      boundPsuOf(consentId) should equal("")

      // testAccountId1 belongs to resourceUser1, so user2 authorising against it is the refusal.
      code.accountholders.AccountHolders.accountHolders.vend
        .getAccountsHeld(testBankId1, resourceUser2)
        .contains(BankIdAccountId(testBankId1, testAccountId1)) should equal(false)

      val challenge = makePostRequest(scaChallengeRequest(consentId) <@ (user2), "")
      challenge.code should equal(200)
      val challengeId = (challenge.body \ "challenge_id").extractAs[String]

      val refused = makePostRequest(authoriseRequest(consentId) <@ (user2),
        s"""{"account_ids":["$acc"],"challenge_id":"$challengeId","answer":"123"}""")
      // 403, the same answer the ConsentDoesNotMatchUser guard earlier in this endpoint gives:
      // both are "you may not authorise this", not "your request was malformed".
      refused.code should equal(403)
      val message = refused.body.extractAs[ErrorMessage].message
      message should include("OBP-35037")
      // And it has to arrive as itself. Passing this Box through connectorEmptyResponse reported
      // an authorisation decision as InvalidConnectorResponse, burying the reason behind a cause
      // it has nothing to do with.
      message should not include "OBP-50200"
      message should not include "connectorEmptyResponse"

      // The regression: before the reorder both of these came back naming resourceUser2.
      boundPsuOf(consentId) should equal("")
      storedConsent(consentId).status should equal(ConsentStatus.AWAITINGAUTHORISATION.toString)
    }
  }

  // A consent's OBP_CONSENT_CHALLENGE rows are deleted once none of them can be used any more: after
  // a correct answer, and when the consent becomes REVOKED, REJECTED or EXPIRED. A wrong answer keeps
  // its row, because the attempt counter on it is what limits the next guesses. Rows of other types
  // on the same consent stay: the Berlin Group authorisation endpoints list theirs after answering.
  private def consentChallengesOf(consentId: String, challengeType: ChallengeType.Value) =
    MappedExpectedChallengeAnswer.findAllByConsentId(consentId)
      .filter(_.challengeType == challengeType.toString)
  private def seedConsentChallenge(consentId: String, challengeType: ChallengeType.Value): String = {
    val challengeId = java.util.UUID.randomUUID.toString
    val salt = BCrypt.gensalt()
    MappedChallengeProvider.saveChallenge(
      challengeId = challengeId,
      transactionRequestId = "",
      salt = salt,
      expectedAnswer = BCrypt.hashpw("123", salt).substring(0, 44),
      expectedUserId = resourceUser1.userId,
      scaMethod = None,
      scaStatus = None,
      consentId = Some(consentId),
      basketId = None,
      authenticationMethodId = None,
      challengeType = challengeType.toString
    ).openOrThrowException(s"challenge for consent $consentId")
    challengeId
  }

  Feature("UKOB v4.0.1 a consent's SCA challenges are deleted once they can no longer be used") {
    Scenario("a correct answer deletes the consent's challenges, other challenge types stay", UKOpenBankingV401AccountInfo) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val consentId = createUKConsent(None, Some(new java.util.Date(System.currentTimeMillis() + 3600000L)))

      val challenge = makePostRequest(scaChallengeRequest(consentId) <@ (user1), "")
      challenge.code should equal(200)
      val challengeId = (challenge.body \ "challenge_id").extractAs[String]
      // A second challenge the PSU started and never answered, and a Berlin Group one on the same id.
      seedConsentChallenge(consentId, ChallengeType.OBP_CONSENT_CHALLENGE)
      seedConsentChallenge(consentId, ChallengeType.BERLIN_GROUP_CONSENT_CHALLENGE)
      consentChallengesOf(consentId, ChallengeType.OBP_CONSENT_CHALLENGE).size should equal(2)

      When("the PSU answers the challenge correctly")
      val authorised = makePostRequest(authoriseRequest(consentId) <@ (user1),
        s"""{"account_ids":["$acc"],"challenge_id":"$challengeId","answer":"123"}""")
      authorised.code should equal(200)
      storedConsent(consentId).status should equal(ConsentStatus.AUTHORISED.toString)

      Then("both OBP consent challenges are gone, and the Berlin Group one is still there")
      consentChallengesOf(consentId, ChallengeType.OBP_CONSENT_CHALLENGE) should be(empty)
      Challenges.ChallengeProvider.vend.getChallenge(challengeId).isDefined should equal(false)
      consentChallengesOf(consentId, ChallengeType.BERLIN_GROUP_CONSENT_CHALLENGE).size should equal(1)
    }
    Scenario("a wrong answer keeps the challenge and its attempt count", UKOpenBankingV401AccountInfo) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val consentId = createUKConsent(None, Some(new java.util.Date(System.currentTimeMillis() + 3600000L)))

      val challenge = makePostRequest(scaChallengeRequest(consentId) <@ (user1), "")
      challenge.code should equal(200)
      val challengeId = (challenge.body \ "challenge_id").extractAs[String]

      val refused = makePostRequest(authoriseRequest(consentId) <@ (user1),
        s"""{"account_ids":["$acc"],"challenge_id":"$challengeId","answer":"999"}""")
      refused.code should not equal (200)

      val stored = Challenges.ChallengeProvider.vend.getChallenge(challengeId)
        .openOrThrowException(s"challenge $challengeId")
      stored.attemptCounter should equal(1)
      stored.successful should equal(false)
      storedConsent(consentId).status should equal(ConsentStatus.AWAITINGAUTHORISATION.toString)
    }
    Scenario("a correct answer that is then refused still spends the challenge", UKOpenBankingV401AccountInfo) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      val consentId = createUKConsent(None, Some(new java.util.Date(System.currentTimeMillis() + 3600000L)))

      // user2 does not hold testAccountId1, so the authorisation is refused after the answer is checked.
      val challenge = makePostRequest(scaChallengeRequest(consentId) <@ (user2), "")
      challenge.code should equal(200)
      val challengeId = (challenge.body \ "challenge_id").extractAs[String]

      val refused = makePostRequest(authoriseRequest(consentId) <@ (user2),
        s"""{"account_ids":["$acc"],"challenge_id":"$challengeId","answer":"123"}""")
      refused.code should equal(403)

      consentChallengesOf(consentId, ChallengeType.OBP_CONSENT_CHALLENGE) should be(empty)
      storedConsent(consentId).status should equal(ConsentStatus.AWAITINGAUTHORISATION.toString)
    }
    Scenario("REJECTED, REVOKED and EXPIRED delete the consent's challenges, AUTHORISED does not", UKOpenBankingV401AccountInfo) {
      val expiry = Some(new java.util.Date(System.currentTimeMillis() + 3600000L))

      val authorised = createUKConsent(None, expiry)
      seedConsentChallenge(authorised, ChallengeType.OBP_CONSENT_CHALLENGE)
      Consents.consentProvider.vend.updateConsentStatus(authorised, ConsentStatus.AUTHORISED)
      consentChallengesOf(authorised, ChallengeType.OBP_CONSENT_CHALLENGE).size should equal(1)

      // REJECTED is what the management endpoint PUT /management/banks/BANK_ID/consents/CONSENT_ID sets.
      val rejected = createUKConsent(None, expiry)
      seedConsentChallenge(rejected, ChallengeType.OBP_CONSENT_CHALLENGE)
      seedConsentChallenge(rejected, ChallengeType.BERLIN_GROUP_CONSENT_CHALLENGE)
      Consents.consentProvider.vend.updateConsentStatus(rejected, ConsentStatus.REJECTED)
      consentChallengesOf(rejected, ChallengeType.OBP_CONSENT_CHALLENGE) should be(empty)
      consentChallengesOf(rejected, ChallengeType.BERLIN_GROUP_CONSENT_CHALLENGE).size should equal(1)

      // Every revoke endpoint, the UK DELETE included, goes through ConsentProvider.revoke.
      val revoked = createUKConsent(None, expiry)
      seedConsentChallenge(revoked, ChallengeType.OBP_CONSENT_CHALLENGE)
      Consents.consentProvider.vend.revoke(revoked).isDefined should equal(true)
      consentChallengesOf(revoked, ChallengeType.OBP_CONSENT_CHALLENGE) should be(empty)

      val expired = createUKConsent(None, expiry)
      seedConsentChallenge(expired, ChallengeType.OBP_CONSENT_CHALLENGE)
      Consents.consentProvider.vend.updateConsentStatus(expired, ConsentStatus.EXPIRED)
      consentChallengesOf(expired, ChallengeType.OBP_CONSENT_CHALLENGE) should be(empty)
    }
    Scenario("the UK expiry sweep deletes the challenges of the consents it expires", UKOpenBankingV401AccountInfo) {
      val consentId = createUKConsent(Some(resourceUser1), Some(new java.util.Date(System.currentTimeMillis() - 60000L)))
      Consents.consentProvider.vend.updateConsentStatus(consentId, ConsentStatus.AUTHORISED)
      seedConsentChallenge(consentId, ChallengeType.OBP_CONSENT_CHALLENGE)

      ConsentScheduler.expiredUKConsents()

      storedConsent(consentId).status should equal(ConsentStatus.EXPIRED.toString)
      consentChallengesOf(consentId, ChallengeType.OBP_CONSENT_CHALLENGE) should be(empty)
    }
  }
}

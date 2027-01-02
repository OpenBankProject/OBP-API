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
import org.json4s.{jvalue2extractable, jvalue2monadic}
import code.api.Constant.{SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID}
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{ConsentAccessAccountsJson, ConsentAccessJson}
import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages._
import code.api.v5_1_0.PutConsentPayloadJsonV510
import code.accountholders.AccountHolders
import code.api.v7_0_0.Http4s700MyConsents
import code.consent.MappedConsent
import code.consent.{ConsentStatus, Consents}
import code.bankconnectors.DoobieBankAccountRoutingQueries
import code.setup.APIResponse
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{AccountId, BankId, BankIdAccountId}
import com.openbankproject.commons.model.enums.AccountRoutingScheme
import org.json4s.native.Serialization.write
import org.scalatest.Tag
import org.json4s.jvalue2monadic
import org.json4s.jvalue2extractable

/**
 * PUT /obp/v7.0.0/my/consents/CONSENT_ID/account-access: the PSU choosing the accounts of a bank-offered
 * Berlin Group consent before authorising it, on their own token and without a role.
 */
class MyConsentAccountAccessTest extends BerlinGroupConsentFixtures {

  object UpdateMyConsentAccountAccess extends Tag(nameOf(Http4s700MyConsents.updateMyConsentAccountAccess))

  private def ref(iban: String) = ConsentAccessAccountsJson(Some(iban), None, None, None, None, None)

  private def ibanOf(bankAndAccount: (String, String)): String =
    DoobieBankAccountRoutingQueries.findByBankAccountScheme(
      BankId(bankAndAccount._1), AccountId(bankAndAccount._2), AccountRoutingScheme.IBAN.toString
    ).map(_.accountRouting.address).getOrElse(throw new RuntimeException(s"no IBAN for $bankAndAccount"))

  // The test accounts are recreated for every scenario, so these are read each time rather than kept.

  /** An IBAN of an account user1 holds, and user2 does not. */
  private def heldIban: String = ibanOf(ibanAddressableAccountsHeldBy(resourceUser1).toList.sortBy(_.toString).head)

  /** A consent created by the TPP that leaves the choice of accounts to the PSU. */
  private def bankOfferedConsent(access: ConsentAccessJson = ConsentAccessJson(accounts = Some(Nil), balances = Some(Nil))): String =
    createUnclaimedBerlinGroupConsent(body = Some(bgConsentPostBody().copy(access = access))).consentId

  private def choose(consentId: String, access: ConsentAccessJson, session: Option[(Consumer, Token)] = user1): APIResponse =
    makePutRequest(
      (baseRequest / "obp" / "v7.0.0" / "my" / "consents" / consentId / "account-access").PUT <@ (session),
      write(PutConsentPayloadJsonV510(access)))

  private def messageOf(response: APIResponse): String = (response.body \ "message").extractAs[String]

  Feature("PUT /obp/v7.0.0/my/consents/CONSENT_ID/account-access") {

    Scenario("the PSU chooses the accounts of a bank-offered consent without any role", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent()

      val response = choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban))), balances = Some(List(ref(heldIban)))))

      response.code should equal(200)
      Then("The consent now grants exactly the chosen account, for the lists it asked for")
      val held = ibanAddressableAccountsHeldBy(resourceUser1).find(a => ibanOf(a) == heldIban).get
      consentViewsOf(consentId).map(v => (v.bank_id, v.account_id, v.view_id)).toSet should equal(Set(
        (held._1, held._2, SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID),
        (held._1, held._2, SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID)))
      And("It is still waiting for authorisation and bound to no one: SCA binds it")
      val stored = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("consent")
      stored.status should equal(ConsentStatus.received.toString)
      Option(stored.userId).forall(_.isBlank) should be(true)
    }

    Scenario("a consent that already names its accounts cannot be rewritten", UpdateMyConsentAccountAccess) {
      val consentId = createUnclaimedBerlinGroupConsent(iban = Some(heldIban)).consentId

      val response = choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban)))))

      response.code should equal(400)
      messageOf(response) should startWith("OBP-35062")
    }

    Scenario("an allAccounts consent cannot be rewritten either", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent(ConsentAccessJson(accounts = None, availableAccounts = Some("allAccounts")))

      choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban))))).code should equal(400)
    }

    Scenario("a list the consent does not ask for is refused", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent(ConsentAccessJson(accounts = Some(Nil)))

      val response = choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban))), transactions = Some(List(ref(heldIban)))))

      response.code should equal(400)
      messageOf(response) should startWith("OBP-35063")
      consentViewsOf(consentId) should be(empty)
    }

    Scenario("choosing no account is refused", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent()

      val response = choose(consentId, ConsentAccessJson(accounts = Some(Nil), balances = Some(Nil)))

      response.code should equal(400)
      messageOf(response) should startWith("OBP-35063")
    }

    Scenario("an account the PSU does not hold is refused", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent()
      ibanAddressableAccountsHeldBy(resourceUser2).map(ibanOf) should not contain heldIban

      val response = choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban)))), user2)

      response.code should equal(403)
      messageOf(response) should startWith("OBP-35037")
      And("the refusal names no account, so it says nothing about accounts the caller does not hold")
      val account = ibanAddressableAccountsHeldBy(resourceUser1).find(a => ibanOf(a) == heldIban).get
      messageOf(response) should not include account._2
      consentViewsOf(consentId) should be(empty)
    }

    Scenario("an IBAN no account has is refused exactly as an account the PSU does not hold", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent()

      val unknown = choose(consentId, ConsentAccessJson(accounts = Some(List(ref("DE00000000000000000000")))))
      val notHeld = choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban)))), user2)

      unknown.code should equal(403)
      messageOf(unknown) should equal(messageOf(notHeld))
    }

    Scenario("the accounts can be chosen again while the consent waits for authorisation", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent()
      choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban))))).code should equal(200)

      Then("a second choice is measured against what the TPP offered, so balances can still be chosen")
      val response = choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban))), balances = Some(List(ref(heldIban)))))

      withClue(response.body.toString) { response.code should equal(200) }
      consentViewsOf(consentId).map(_.view_id).toSet should equal(Set(
        SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID))
    }

    Scenario("another PSU who chooses first does not lock out the PSU the consent is for", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent()
      Given("another PSU who holds an account too: here user2 is made a co-holder of user1's account")
      val held = ibanAddressableAccountsHeldBy(resourceUser1).find(a => ibanOf(a) == heldIban).get
      val account = BankIdAccountId(com.openbankproject.commons.model.BankId(held._1), com.openbankproject.commons.model.AccountId(held._2))
      AccountHolders.accountHolders.vend.getOrCreateAccountHolder(resourceUser2, account)
      try {
        choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban)))), user2).code should equal(200)
      } finally {
        AccountHolders.accountHolders.vend.deleteAccountHolder(resourceUser2, account)
      }

      Then("the PSU the consent is for can still make their own choice")
      val response = choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban))), balances = Some(List(ref(heldIban)))))

      withClue(response.body.toString) { response.code should equal(200) }
      consentViewsOf(consentId).map(v => (v.bank_id, v.account_id)).toSet should equal(Set(held))
    }

    Scenario("a consent whose stored JWT cannot be read is not reported as missing", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent()
      MappedConsent.setJsonWebToken(consentId, "not-a-jwt", "", None)

      val response = choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban)))))

      response.code should equal(500)
      messageOf(response) should startWith("OBP-35064")
    }

    Scenario("a consent bound to another user is refused", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent()
      Consents.consentProvider.vend.updateConsentUser(consentId, resourceUser2)

      val response = choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban)))))

      response.code should equal(403)
      messageOf(response) should startWith(ConsentDoesNotMatchUser.take(9))
    }

    Scenario("a consent bound to the caller can still have its accounts chosen before SCA", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent()
      Consents.consentProvider.vend.updateConsentUser(consentId, resourceUser1)

      choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban))))).code should equal(200)
    }

    Scenario("a consent that is no longer waiting for authorisation is refused", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent()
      Consents.consentProvider.vend.updateConsentStatus(consentId, ConsentStatus.valid)

      val response = choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban)))))

      withClue(response.body.toString) { response.code should equal(401) }
      messageOf(response) should startWith(ConsentStatusIssue.take(9))
    }

    Scenario("a client-credentials token is not a PSU", UpdateMyConsentAccountAccess) {
      val consentId = bankOfferedConsent()

      choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban)))), clientCredentialsSession).code should equal(401)
      choose(consentId, ConsentAccessJson(accounts = Some(List(ref(heldIban)))), azpOnlyClientCredentialsSession).code should equal(401)
      consentViewsOf(consentId) should be(empty)
    }

    Scenario("an unknown consent is not found", UpdateMyConsentAccountAccess) {
      choose("does-not-exist", ConsentAccessJson(accounts = Some(List(ref(heldIban))))).code should equal(404)
    }
  }

  Feature("Http4s700MyConsents rules") {

    Scenario("bank offered means no account named and no global scope", UpdateMyConsentAccountAccess) {
      Http4s700MyConsents.isBankOffered(ConsentAccessJson(accounts = Some(Nil), balances = Some(Nil))) should be(true)
      Http4s700MyConsents.isBankOffered(ConsentAccessJson(accounts = Some(Nil), balances = Some(List(ref(heldIban))))) should be(false)
      Http4s700MyConsents.isBankOffered(ConsentAccessJson(accounts = None, availableAccounts = Some("allAccounts"))) should be(false)
      Http4s700MyConsents.isBankOffered(ConsentAccessJson(accounts = None)) should be(false)
    }

    Scenario("a choice fits when it names IBANs only in lists the consent has", UpdateMyConsentAccountAccess) {
      val stored = ConsentAccessJson(accounts = Some(Nil), balances = Some(Nil))
      Http4s700MyConsents.fitsBankOfferedConsent(ConsentAccessJson(accounts = Some(List(ref(heldIban)))), stored) should be(true)
      Http4s700MyConsents.fitsBankOfferedConsent(
        ConsentAccessJson(accounts = Some(List(ref(heldIban))), transactions = Some(List(ref(heldIban)))), stored) should be(false)
      Http4s700MyConsents.fitsBankOfferedConsent(
        ConsentAccessJson(accounts = Some(List(ConsentAccessAccountsJson(None, Some("bban"), None, None, None, None)))), stored) should be(false)
      Http4s700MyConsents.fitsBankOfferedConsent(
        ConsentAccessJson(accounts = Some(List(ref(heldIban))), availableAccounts = Some("allAccounts")), stored) should be(false)
    }
  }
}

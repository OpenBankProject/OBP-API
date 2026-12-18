/**
 * Open Bank Project - API
 * Copyright (C) 2011-2019, TESOBE GmbH.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 *
 * Email: contact@tesobe.com
 * TESOBE GmbH.
 * Osloer Strasse 16/17
 * Berlin 13359, Germany
 *
 * This product includes software developed at
 * TESOBE (http://www.tesobe.com/)
 *
 */

package code.api.berlin.group.v1_3

import code.api.util.CustomJsonFormats
import code.model.ModeratedTransaction
import code.setup.PropsReset
import com.openbankproject.commons.model._
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._
import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers


class JSONFactory_BERLIN_GROUP_1_3Test extends AnyFeatureSpec with Matchers with GivenWhenThen with PropsReset {

    implicit val formats: org.json4s.Formats = CustomJsonFormats.formats
  
    Feature("test createTransactionJSON method") {
    Scenario("createTransactionJSON should return a valid JSON object") {
      def mockModeratedTransaction(): ModeratedTransaction = {
        val mockThisBankAccount = new code.model.ModeratedBankAccount(
          accountId = AccountId("test-account-id"),
          owners = Some(Set.empty),
          accountType = Some("CURRENT"),
          balance = "1000.00",
          currency = Some("EUR"),
          label = None,
          nationalIdentifier = Some("NATID"),
          iban = Some("DE89370400440532013000"),
          number = Some("12345678"),
          bankName = Some("Test Bank"),
          bankId = BankId("test-bank-id"),
          bankRoutingScheme = Some("IBAN"),
          bankRoutingAddress = Some(""),
          accountRoutingScheme = Some("IBAN"),
          accountRoutingAddress = Some(""),
          accountRoutings = Nil,
          accountRules = Nil
        )

        val mockOtherBankAccount = new code.model.ModeratedOtherBankAccount(
          id = "other-id",
          label = AccountName("", NoAlias),
          nationalIdentifier = Some("NATID"),
          swift_bic = Some("BIC"),
          iban = Some(""),
          bankName = Some("Other Bank"),
          number = Some("87654321"),
          metadata = None,
          kind = Some("CURRENT"),
          bankRoutingScheme = Some("IBAN1"),
          bankRoutingAddress = Some("DE89370400440532013000"),
          accountRoutingScheme = Some("IBAN1"),
          accountRoutingAddress = Some("DE89370400440532013000")
        )

        new ModeratedTransaction(
          UUID = "uuid-1234",
          id = TransactionId("test-transaction-id"),
          bankAccount = Some(mockThisBankAccount),
          otherBankAccount = Some(mockOtherBankAccount),
          metadata = None,
          transactionType = Some("TRANSFER"),
          amount = Some(BigDecimal("100.00")),
          currency = Some("EUR"),
          description = Some("Test transaction"),
          startDate = Some(new java.util.Date()),
          finishDate = Some(new java.util.Date()),
          balance = "900.00",
          status = Some("booked")
        )
      }
      
      val transaction = mockModeratedTransaction() 

      val result = JSONFactory_BERLIN_GROUP_1_3.createTransactionJSON(transaction)

      result.transactionId shouldBe transaction.id.value
      
      result.transactionAmount.currency shouldBe transaction.currency.get
      result.bookingDate should not be empty
      result.valueDate should not be empty


      val jsonString: String = compactRender(Extraction.decompose(result))

      // An incoming transaction whose counterparty has neither a name nor an IBAN (its routing scheme is
      // IBAN1): the debtor is the counterparty, so nothing is said about it, and the account itself is not
      // put in its place.
      jsonString.contains("creditorName") shouldBe false
      jsonString.contains("creditorAccount") shouldBe false
      jsonString.contains("debtorName") shouldBe false
      jsonString.contains("debtorAccount") shouldBe false
    }

    Scenario("the debtor of an incoming transaction is the counterparty, and only an IBAN is given as its account") {
      def otherAccount(label: String, iban: Option[String], scheme: Option[String]) = new code.model.ModeratedOtherBankAccount(
        id = "other-id",
        label = AccountName(label, NoAlias),
        nationalIdentifier = None,
        swift_bic = None,
        iban = iban,
        bankName = None,
        number = None,
        metadata = None,
        kind = None,
        bankRoutingScheme = None,
        bankRoutingAddress = None,
        accountRoutingScheme = scheme,
        accountRoutingAddress = iban
      )
      def incoming(other: code.model.ModeratedOtherBankAccount) = new ModeratedTransaction(
        UUID = "uuid-1", id = TransactionId("t-1"), bankAccount = None, otherBankAccount = Some(other),
        metadata = None, transactionType = None, amount = Some(BigDecimal("10.00")), currency = Some("EUR"),
        description = None, startDate = Some(new java.util.Date()), finishDate = None, balance = "10.00",
        status = Some("booked"))

      // The view hides the scheme and the value is an IBAN.
      val withIban = JSONFactory_BERLIN_GROUP_1_3.createTransactionJSON(
        incoming(otherAccount("Payer", Some("DE89370400440532013000"), None)))
      withIban.debtorName shouldBe Some("Payer")
      withIban.debtorAccount.flatMap(_.iban) shouldBe Some("DE89370400440532013000")
      withIban.creditorName shouldBe None
      withIban.creditorAccount shouldBe None

      // An IBAN in print format, or in lower case, is still an IBAN; it is given in its compact form.
      for (printed <- List("DE89 3704 0044 0532 0130 00", "de89370400440532013000")) {
        JSONFactory_BERLIN_GROUP_1_3.createTransactionJSON(
          incoming(otherAccount("Payer", Some(printed), Some("IBAN")))).debtorAccount.flatMap(_.iban) shouldBe
          Some("DE89370400440532013000")
      }

      // An account number is not an IBAN, whether or not the scheme is visible.
      for (scheme <- List(None, Some("ACCOUNT_NUMBER"))) {
        val withAccountNumber = JSONFactory_BERLIN_GROUP_1_3.createTransactionJSON(
          incoming(otherAccount("Payer", Some("4711"), scheme)))
        withAccountNumber.debtorName shouldBe Some("Payer")
        withAccountNumber.debtorAccount shouldBe None
      }

      // An IBAN-shaped value under another visible scheme is not taken for an IBAN.
      JSONFactory_BERLIN_GROUP_1_3.createTransactionJSON(
        incoming(otherAccount("Payer", Some("DE89370400440532013000"), Some("ACCOUNT_NUMBER")))).debtorAccount shouldBe None
    }

    // a card transaction's originalAmount is its own amount, never the balance
    Scenario("createCardTransactionJson gives the transaction's own amount as originalAmount, not the account balance") {
      val account = new code.model.ModeratedBankAccount(
        accountId = AccountId("card-account-id"), owners = Some(Set.empty), accountType = Some("CARD"),
        balance = "98765.43", currency = Some("GBP"), label = None, nationalIdentifier = None, iban = None,
        number = Some("12345678"), bankName = None, bankId = BankId("test-bank-id"), bankRoutingScheme = None,
        bankRoutingAddress = None, accountRoutingScheme = None, accountRoutingAddress = None,
        accountRoutings = Nil, accountRules = Nil)
      val transaction = new ModeratedTransaction(
        UUID = "uuid-card", id = TransactionId("card-t-1"), bankAccount = Some(account), otherBankAccount = None,
        metadata = None, transactionType = None, amount = Some(BigDecimal("12.50")), currency = Some("EUR"),
        description = Some("Coffee"), startDate = Some(new java.util.Date()), finishDate = Some(new java.util.Date()),
        balance = "98765.43", status = Some("COMPLETED"))

      val result = JSONFactory_BERLIN_GROUP_1_3.createCardTransactionJson(transaction)

      result.originalAmount shouldBe result.transactionAmount
      result.originalAmount.currency shouldBe "EUR"
      result.originalAmount.amount should not include "98765.43"
    }
  }

  Feature("createTransactionRequestJson builds the scaRedirect link of a payment initiation") {
    def scaRedirectOf(paymentId: String): JValue = {
      val response = JSONFactory_BERLIN_GROUP_1_3.createTransactionRequestJson(
        TransactionRequestBGV1(TransactionRequestId(paymentId), "INITIATED"), "payments", "sepa-credit-transfers"
      )
      Extraction.decompose(response._links) \ "scaRedirect" \ "href"
    }

    Scenario("a URL without PLACEHOLDER gets the payment id appended once") {
      setPropsValues("psu_make_payment_sca_redirect_url" -> "https://psu.example/pay")
      scaRedirectOf("p1") shouldBe JString("https://psu.example/pay/p1")
    }

    Scenario("a URL with PLACEHOLDER gets the payment id in its place and nowhere else") {
      setPropsValues("psu_make_payment_sca_redirect_url" -> "https://psu.example/confirm?PAYMENT_ID=PLACEHOLDER")
      scaRedirectOf("p1") shouldBe JString("https://psu.example/confirm?PAYMENT_ID=p1")
    }

    Scenario("spaces around psu_make_payment_sca_redirect_url do not reach the link") {
      setPropsValues("psu_make_payment_sca_redirect_url" -> " https://psu.example/pay \t")
      scaRedirectOf("p1") shouldBe JString("https://psu.example/pay/p1")
    }

    Scenario("a blank psu_make_payment_sca_redirect_url gives no scaRedirect link") {
      setPropsValues("psu_make_payment_sca_redirect_url" -> "  ")
      scaRedirectOf("p1") shouldBe JNothing
    }

    Scenario("without psu_make_payment_sca_redirect_url there is no scaRedirect link and no error text") {
      scaRedirectOf("p1") shouldBe JNothing
      compactRender(Extraction.decompose(
        JSONFactory_BERLIN_GROUP_1_3.createTransactionRequestJson(
          TransactionRequestBGV1(TransactionRequestId("p1"), "INITIATED"), "payments", "sepa-credit-transfers")
      )) should not include "OBP-00010"
    }
  }

  Feature("createPostConsentResponseJson builds the scaRedirect link of a consent under redirection") {
    def consentResponse(consentId: String) = {
      val now = new java.util.Date()
      val consent = code.consent.MappedConsent(
        consentPrimaryKey = 0, consentId = consentId, userId = "", secret = "", status = "received", challenge = "",
        salt = "", jsonWebToken = "", jsonWebTokenPayload = "", jwtExpiresAt = now, consumerId = "",
        consentRequestId = "", apiStandard = "", apiVersion = "", recurringIndicator = false, validUntil = now,
        frequencyPerDay = 0, usesSoFarTodayCounter = 0, usesSoFarTodayCounterUpdatedAt = now,
        combinedServiceIndicator = false, lastActionDate = now, expirationDateTime = now, transactionFromDateTime = now,
        transactionToDateTime = now, statusUpdateDateTime = now, note = "", consentReferenceId = "", createdAt = now,
        updatedAt = now)
      JSONFactory_BERLIN_GROUP_1_3.createPostConsentResponseJson(consent)
    }
    def scaRedirectOf(consentId: String): JValue =
      Extraction.decompose(consentResponse(consentId)._links) \ "scaRedirect" \ "href"

    Scenario("a URL without PLACEHOLDER gets the consent id appended once") {
      setPropsValues(
        "psu_authentication_method" -> "redirection",
        "psu_authentication_method_sca_redirect_url" -> "https://psu.example/consent")
      scaRedirectOf("c1") shouldBe JString("https://psu.example/consent/c1")
    }

    Scenario("a URL with PLACEHOLDER gets the consent id in its place and nowhere else") {
      setPropsValues(
        "psu_authentication_method" -> "redirection",
        "psu_authentication_method_sca_redirect_url" -> "https://psu.example/confirm?CONSENT_ID=PLACEHOLDER")
      scaRedirectOf("c1") shouldBe JString("https://psu.example/confirm?CONSENT_ID=c1")
    }

    Scenario("spaces around psu_authentication_method_sca_redirect_url do not reach the link") {
      setPropsValues(
        "psu_authentication_method" -> "redirection",
        "psu_authentication_method_sca_redirect_url" -> " https://psu.example/confirm?CONSENT_ID=PLACEHOLDER \t")
      scaRedirectOf("c1") shouldBe JString("https://psu.example/confirm?CONSENT_ID=c1")
    }

    Scenario("a blank psu_authentication_method_sca_redirect_url gives no scaRedirect link") {
      setPropsValues(
        "psu_authentication_method" -> "redirection",
        "psu_authentication_method_sca_redirect_url" -> "  ")
      scaRedirectOf("c1") shouldBe JNothing
    }

    Scenario("without psu_authentication_method_sca_redirect_url there is no scaRedirect link and no error text") {
      setPropsValues("psu_authentication_method" -> "redirection")
      scaRedirectOf("c1") shouldBe JNothing
      compactRender(Extraction.decompose(consentResponse("c1"))) should not include "OBP-00010"
      // The status link does not depend on the redirect page, so it is still given.
      Extraction.decompose(consentResponse("c1")._links) \ "status" \ "href" shouldBe JString(s"/${code.api.berlin.group.ConstantsBG.berlinGroupVersion1.apiShortVersion}/consents/c1/status")
    }
  }

  Feature("createCardAccountListJson links each card account to the card account endpoints") {
    Scenario("the balances and transactions links point to /card-accounts/ACCOUNT_ID") {
      val card = BankAccountCommons(
        accountId = AccountId("card-1"), accountType = "CARD", balance = BigDecimal("0"), currency = "EUR",
        name = "Card", label = "", number = "", bankId = BankId("bank-1"), lastUpdate = new java.util.Date(),
        branchId = "", accountRoutings = Nil, accountRules = Nil, accountHolder = "")
      val readable = List(BankIdAccountId(BankId("bank-1"), AccountId("card-1")))
      // the user is not used when building the list
      val links = JSONFactory_BERLIN_GROUP_1_3.createCardAccountListJson(List(card), readable, readable, null)
        .cardAccounts.head._links
      val prefix = s"/${OBP_BERLIN_GROUP_1_3.apiVersion.urlPrefix}/${OBP_BERLIN_GROUP_1_3.version}/card-accounts/card-1"
      links.balances.map(_.href) shouldBe Some(s"$prefix/balances")
      links.transactions.map(_.href) shouldBe Some(s"$prefix/transactions")
    }
  }
}

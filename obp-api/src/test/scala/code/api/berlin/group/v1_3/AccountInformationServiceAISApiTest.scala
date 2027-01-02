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
import org.json4s._
import code.api.Constant
import code.api.Constant.{SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID}
import code.api.berlin.group.ConstantsBG
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3._
import code.api.berlin.group.v1_3.Http4sBGv13AIS
import code.api.util.APIUtil
import code.api.util.APIUtil.OAuth._
import code.api.berlin.group.v1_3.model.ScaStatusResponse
import code.api.util.Consent
import code.api.util.ErrorMessages._
import code.api.v4_0_0.PostViewJsonV400
import code.consent.{ConsentStatus, ConsentTrait, Consents}
import code.model.TokenType.Access
import code.model.UserX
import code.bankconnectors.DoobieBankAccountRoutingQueries
import code.model.dataAccess.ResourceUser
import code.setup.{APIResponse, DefaultUsers}
import code.token.Tokens
import code.views.Views
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{AccountId, AccountRouting, BankAccount, BankIdAccountId, ErrorMessage}
import code.accountholders.AccountHolders
import com.openbankproject.commons.model.enums.AccountRoutingScheme
import org.json4s.native.Serialization.write
import net.liftweb.util.Helpers.randomString
import net.liftweb.util.TimeHelpers.TimeSpan
import org.scalatest.Tag

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import scala.concurrent.Await
import scala.concurrent.duration._

class AccountInformationServiceAISApiTest extends BerlinGroupConsentFixtures {

  // OBP implements the Redirect and Decoupled approaches, answered with scaAuthenticationData. The
  // Embedded approach's steps are refused rather than answered with an example of a successful step.
  private def expectEmbeddedRefused(response: APIResponse): Unit = {
    response.code should equal(400)
    response.body.toString should include("OBP-35068")
  }

  object getAccountList extends Tag(nameOf(Http4sBGv13AIS.getAccountList))

  object getAccountDetails extends Tag(nameOf(Http4sBGv13AIS.getAccountDetails))

  object getBalances extends Tag(nameOf(Http4sBGv13AIS.getBalances))

  object getTransactionList extends Tag(nameOf(Http4sBGv13AIS.getTransactionList))

  object getTransactionDetails extends Tag(nameOf(Http4sBGv13AIS.getTransactionDetails))

  object getCardAccountTransactionList extends Tag(nameOf(Http4sBGv13AIS.getCardAccountTransactionList))

  object getCardAccounts extends Tag(nameOf(Http4sBGv13AIS.getCardAccounts))

  object createConsent extends Tag(nameOf(Http4sBGv13AIS.createConsent))

  object deleteConsent extends Tag(nameOf(Http4sBGv13AIS.deleteConsent))

  object getConsentInformation extends Tag(nameOf(Http4sBGv13AIS.getConsentInformation))

  object getConsentStatus extends Tag(nameOf(Http4sBGv13AIS.getConsentStatus))

  /** Calls `method` on `target`, rethrowing what the method itself threw rather than the reflection wrapper. */
  private def invokeOn(target: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef =
    try method.invoke(target, Option(args).getOrElse(Array.empty[AnyRef]): _*)
    catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }

  /** `bankAccount` as it is, unless it is `account`: then it also carries `routing`. */
  private def withRouting(bankAccount: BankAccount, account: BankIdAccountId, routing: AccountRouting): BankAccount = {
    val isTheAccount = bankAccount.bankId == account.bankId && bankAccount.accountId == account.accountId
    if (!isTheAccount) bankAccount
    else java.lang.reflect.Proxy.newProxyInstance(classOf[BankAccount].getClassLoader, Array(classOf[BankAccount]),
      new java.lang.reflect.InvocationHandler {
        override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef =
          if (method.getName == "accountRoutings") routing :: bankAccount.accountRoutings.filterNot(_.scheme == routing.scheme)
          else invokeOn(bankAccount, method, args)
      }).asInstanceOf[BankAccount]
  }

  /** The body that starts a consent authorisation, and the DUMMY SCA method's answer to it. */
  private val StartAuthorisationBody = """{"scaAuthenticationData":""}"""
  private val ScaAnswerBody = """{"scaAuthenticationData":"123"}"""

  /**
   * Gives resourceUser1 a new account whose only routing is `routing`, as the connector returns it (the local
   * routing table has none), has the PSU authorise an availableAccounts consent, and returns the account and
   * the consent's views as (bank_id, account_id, view_id).
   */
  private def authoriseAvailableAccountsConsentWithConnectorRouting(consentBody: PostConsentJson, routing: AccountRouting): (AccountId, List[(String, String, String)]) = {
    val accountId = AccountId("connector-iban-" + randomString(8))
    createAccountRelevantResource(Some(resourceUser1), testBankId1, accountId, "EUR")
    DoobieBankAccountRoutingQueries.deleteByBankAccount(testBankId1, accountId)
    try withConnectorRoutings(BankIdAccountId(testBankId1, accountId), routing) {
      val responsePost = makePostRequest((V1_3_BG / "consents").POST <@ (user1), write(consentBody))
      responsePost.code should equal(201)
      val consentId = responsePost.body.extractAs[PostConsentResponseJson].consentId
      val responseStart = makePostRequest((V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1), StartAuthorisationBody)
      responseStart.code should be (201)
      val authorisationId = responseStart.body.extractAs[StartConsentAuthorisationJson].authorisationId
      makePutRequest((V1_3_BG / "consents" / consentId / "authorisations" / authorisationId).PUT <@ (user1),
        ScaAnswerBody).code should be (200)
      (accountId, consentViewsOf(consentId).map(v => (v.bank_id, v.account_id, v.view_id)))
    } finally {
      AccountHolders.accountHolders.vend.deleteAccountHolder(resourceUser1, BankIdAccountId(testBankId1, accountId))
    }
  }

  private type ConnectorAnswer[T] = scala.concurrent.Future[(net.liftweb.common.Box[T], Option[code.api.util.CallContext])]

  /**
   * Runs `body` with a connector that answers getBankAccounts and checkBankAccountExists as the one in use
   * does, except that `account` carries `routing` among its routings. That is a deployment whose core
   * banking system keeps the account's IBAN: the local routing table never sees it.
   */
  private def withConnectorRoutings[A](account: BankIdAccountId, routing: AccountRouting)(body: => A): A = {
    import scala.concurrent.ExecutionContext.Implicits.global
    val original = code.bankconnectors.Connector.connector.vend
    val addRouting: BankAccount => BankAccount = withRouting(_, account, routing)
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef = {
        val result = invokeOn(original, method, args)
        method.getName match {
          case "getBankAccounts" =>
            result.asInstanceOf[ConnectorAnswer[List[BankAccount]]].map { case (accounts, cc) => (accounts.map(_.map(addRouting)), cc) }
          case "checkBankAccountExists" =>
            result.asInstanceOf[ConnectorAnswer[BankAccount]].map { case (found, cc) => (found.map(addRouting), cc) }
          case _ => result
        }
      }
    }
    val replacement = java.lang.reflect.Proxy
      .newProxyInstance(classOf[code.bankconnectors.Connector].getClassLoader, Array(classOf[code.bankconnectors.Connector]), handler)
      .asInstanceOf[code.bankconnectors.Connector]
    code.bankconnectors.Connector.connector.default.set(replacement)
    try body finally code.bankconnectors.Connector.connector.default.set(original)
  }

  /**
   * Runs `body` with a connector whose getBankAccounts also returns `extra`, whatever it was asked for: a core
   * banking system that answers with every account of the customer rather than the ones requested.
   */
  private def withConnectorAlsoReturning[A](extra: BankAccount)(body: => A): A = {
    import scala.concurrent.ExecutionContext.Implicits.global
    val original = code.bankconnectors.Connector.connector.vend
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef = {
        val result = invokeOn(original, method, args)
        if (method.getName == "getBankAccounts")
          result.asInstanceOf[ConnectorAnswer[List[BankAccount]]].map { case (accounts, cc) => (accounts.map(_ :+ extra), cc) }
        else result
      }
    }
    val replacement = java.lang.reflect.Proxy
      .newProxyInstance(classOf[code.bankconnectors.Connector].getClassLoader, Array(classOf[code.bankconnectors.Connector]), handler)
      .asInstanceOf[code.bankconnectors.Connector]
    code.bankconnectors.Connector.connector.default.set(replacement)
    try body finally code.bankconnectors.Connector.connector.default.set(original)
  }

  // body-dispatch variants — use string literals since handlers are unified in http4s
  object startConsentAuthorisationTransactionAuthorisation extends Tag("startConsentAuthorisationTransactionAuthorisation")
  object startConsentAuthorisationUpdatePsuAuthentication extends Tag("startConsentAuthorisationUpdatePsuAuthentication")
  object startConsentAuthorisationSelectPsuAuthenticationMethod extends Tag("startConsentAuthorisationSelectPsuAuthenticationMethod")

  object getConsentAuthorisation extends Tag(nameOf(Http4sBGv13AIS.getConsentAuthorisation))

  object getConsentScaStatus extends Tag(nameOf(Http4sBGv13AIS.getConsentScaStatus))

  object updateConsentsPsuDataTransactionAuthorisation extends Tag("updateConsentsPsuDataTransactionAuthorisation")
  object updateConsentsPsuDataUpdatePsuAuthentication extends Tag("updateConsentsPsuDataUpdatePsuAuthentication")
  object updateConsentsPsuDataUpdateSelectPsuAuthenticationMethod extends Tag("updateConsentsPsuDataUpdateSelectPsuAuthenticationMethod")
  object updateConsentsPsuDataUpdateAuthorisationConfirmation extends Tag("updateConsentsPsuDataUpdateAuthorisationConfirmation")

  Feature(s"BG v1.3 - $getAccountList") {
    Scenario("Not Authentication User, test failed ", BerlinGroupV1_3, getAccountList) {
      val requestGet = (V1_3_BG / "accounts").GET
      val response = makeGetRequest(requestGet)

      Then("We should get a 401 ")
      response.code should equal(401)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(AuthenticatedUserIsRequired)
    }

    Scenario("A user who reaches no account through Berlin Group gets an empty list", BerlinGroupV1_3, getAccountList) {
      val requestGet = (V1_3_BG / "accounts").GET <@ (user1)
      val response = makeGetRequest(requestGet)

      Then("We should get a 200 with an empty array (IG 1.3.12, 6.5.1: no accessible account is a positive response)")
      response.code should equal(200)
      (response.body \ "accounts") should equal(JArray(Nil))
    }

    Scenario("The list holds only the accounts the user may read, even when the connector answers with more", BerlinGroupV1_3, getAccountList) {
      val readable = AccountId("bg-readable-" + randomString(8))
      val unreadable = AccountId("bg-unreadable-" + randomString(8))
      createAccountRelevantResource(None, testBankId1, readable, "EUR")
      val unreadableAccount = createAccountRelevantResource(None, testBankId1, unreadable, "EUR")
      val readAccounts = Views.views.vend.getOrCreateSystemView(SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID)
        .openOrThrowException("the ReadAccountsBerlinGroup system view")
      Views.views.vend.grantAccessToSystemView(testBankId1, readable, readAccounts, resourceUser1)
      val warnings = new ch.qos.logback.core.read.ListAppender[ch.qos.logback.classic.spi.ILoggingEvent]()
      val newStyleLogger = org.slf4j.LoggerFactory.getLogger(code.api.util.NewStyle.getClass.getName)
        .asInstanceOf[ch.qos.logback.classic.Logger]
      warnings.start()
      newStyleLogger.addAppender(warnings)
      try withConnectorAlsoReturning(unreadableAccount) {
        val response = makeGetRequest((V1_3_BG / "accounts").GET <@ (user1))

        Then("We should get a 200 listing the readable account and not the one only the connector added")
        response.code should equal(200)
        val listed = (response.body \ "accounts").children.map(account => (account \ "resourceId").extractAs[String])
        listed should equal(List(readable.value))

        And("the account the connector added is named in a warning, so an account that goes missing can be traced")
        org.scalatest.concurrent.Eventually.eventually(org.scalatest.concurrent.Eventually.timeout(5.seconds)) {
          import scala.collection.JavaConverters._
          warnings.list.asScala.exists(event =>
            event.getLevel == ch.qos.logback.classic.Level.WARN && event.getFormattedMessage.contains(unreadable.value)) shouldBe true
        }
      } finally {
        newStyleLogger.detachAppender(warnings)
        Views.views.vend.revokeAccessToSystemView(testBankId1, readable, readAccounts, resourceUser1)
      }
    }

    Scenario("withBalance=true shows only the balances of the account's own bank when another bank has the same account id", BerlinGroupV1_3, getAccountList) {
      val accountId = AccountId("bg-same-id-" + randomString(8))
      createAccountRelevantResource(None, testBankId1, accountId, "EUR")
      createAccountRelevantResource(None, testBankId2, accountId, "EUR")
      val balanceProvider = code.bankaccountbalance.BankAccountBalanceX.bankAccountBalanceProvider.vend
      def storeBalance(bankId: com.openbankproject.commons.model.BankId, balanceType: String, amount: String) =
        Await.result(balanceProvider.createOrUpdateBankAccountBalance(bankId, accountId, None, balanceType, BigDecimal(amount)), 10.seconds)
          .openOrThrowException("the stored balance")
      val ownBalance = storeBalance(testBankId1, "closingBooked", "11.00")
      val otherBanksBalance = storeBalance(testBankId2, "expected", "99.00")
      val grantedViews = List(SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID).map(viewId =>
        Views.views.vend.getOrCreateSystemView(viewId).openOrThrowException(s"the $viewId system view"))
      grantedViews.foreach(Views.views.vend.grantAccessToSystemView(testBankId1, accountId, _, resourceUser1))
      try {
        val response = makeGetRequest((V1_3_BG / "accounts").GET <@ (user1) <<? List(("withBalance", "true")))

        Then("We should get a 200 listing the account with the balance stored for it at its own bank only")
        response.code should equal(200)
        val listed = (response.body \ "accounts").children.filter(account => (account \ "resourceId") == JString(accountId.value))
        listed.size should equal(1)
        (listed.head \ "balances").children.map(balance => (balance \ "balanceType").extractAs[String]) should equal(List("closingBooked"))
      } finally {
        grantedViews.foreach(Views.views.vend.revokeAccessToSystemView(testBankId1, accountId, _, resourceUser1))
        List(ownBalance, otherBanksBalance).foreach(balance =>
          Await.result(balanceProvider.deleteBankAccountBalance(balance.balanceId), 10.seconds))
      }
    }

    Scenario("An account without an IBAN is listed and shown without an iban field", BerlinGroupV1_3, getAccountList, getAccountDetails) {
      val accountId = AccountId("bg-no-iban-" + randomString(8))
      createAccountRelevantResource(None, testBankId1, accountId, "EUR")
      DoobieBankAccountRoutingQueries.deleteByBankAccount(testBankId1, accountId)
      val readAccounts = Views.views.vend.getOrCreateSystemView(SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID)
        .openOrThrowException("the ReadAccountsBerlinGroup system view")
      Views.views.vend.grantAccessToSystemView(testBankId1, accountId, readAccounts, resourceUser1)
      try {
        val list = makeGetRequest((V1_3_BG / "accounts").GET <@ (user1))
        Then("The list carries the account with no iban field rather than an empty one (an empty string is not an IBAN)")
        list.code should equal(200)
        val listed = (list.body \ "accounts").children.filter(account => (account \ "resourceId") == JString(accountId.value))
        listed.size should equal(1)
        (listed.head \ "iban") should equal(JNothing)

        val details = makeGetRequest((V1_3_BG / "accounts" / accountId.value).GET <@ (user1))
        Then("The account details carry no iban field either")
        details.code should equal(200)
        (details.body \ "account" \ "resourceId") should equal(JString(accountId.value))
        (details.body \ "account" \ "iban") should equal(JNothing)
      } finally {
        Views.views.vend.revokeAccessToSystemView(testBankId1, accountId, readAccounts, resourceUser1)
      }
    }
  }

  Feature(s"BG v1.3 - $getCardAccounts") {
    // user1 holds the owner view on the test accounts but not ReadAccountsBerlinGroup, so no card account is listed
    Scenario("Authentication User with only non Berlin Group views gets an empty list", BerlinGroupV1_3, getCardAccounts) {
      val requestGet = (V1_3_BG / "card-accounts").GET <@ (user1)
      val response = makeGetRequest(requestGet)

      Then("We should get a 200 with an empty array (IG 1.3.12: no accessible card account is a positive response)")
      response.code should equal(200)
      (response.body \ "cardAccounts") should equal(JArray(Nil))
    }
  }

  Feature(s"BG v1.3 - $getAccountDetails") {
    Scenario("Not Authentication User, test failed ", BerlinGroupV1_3, getAccountDetails) {
      val requestGet = (V1_3_BG / "accounts" / "accountId").GET
      val response = makeGetRequest(requestGet)

      Then("We should get a 401 ")
      response.code should equal(401)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(AuthenticatedUserIsRequired)
    }

    Scenario("Authentication User, test succeed", BerlinGroupV1_3, getAccountDetails) {
      val bankId = APIUtil.defaultBankId
      val accountId = testAccountId0.value
      
      
      grantUserAccessToViewViaEndpoint(
        bankId,
        accountId,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID, is_system = true)
      )
      grantUserAccessToViewViaEndpoint(
        bankId,
        accountId,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID, is_system = true)
      )
      grantUserAccessToViewViaEndpoint(
        bankId,
        accountId,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true)
      )
      
      val requestGet = (V1_3_BG / "accounts" / accountId).GET <@ (user1)
      val response = makeGetRequest(requestGet)

      Then("We should get a 200 ")
      response.code should equal(200)
      val jsonResponse = response.body.extractAs[AccountDetailsJsonV13]
      jsonResponse.account.resourceId should be (accountId)

      jsonResponse.account._links.balances match {
        case Some(link) =>
          link.href.contains(berlinGroupVersion1) shouldBe true
        case None => // Nothing to check
      }
      jsonResponse.account._links.transactions match {
        case Some(link) =>
          link.href.contains(berlinGroupVersion1) shouldBe true
        case None => // Nothing to check
      }

    }
  }

  Feature(s"BG v1.3 - $getBalances") {
    Scenario("Authentication User, test succeed", BerlinGroupV1_3, getBalances) {
      val bankId = APIUtil.defaultBankId
      
      Then("We should get a 403 ")
      val requestGetFailed = (V1_3_BG / "accounts" / testAccountId1.value / "balances").GET <@ (user1)
      val responseGetFailed: APIResponse = makeGetRequest(requestGetFailed)
      responseGetFailed.code should equal(403)
      responseGetFailed.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(NoViewReadAccountsBerlinGroup)
      
      grantUserAccessToViewViaEndpoint(
        bankId,
        testAccountId1.value,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID, is_system = true)
      )
      
      val requestGet = (V1_3_BG / "accounts" / testAccountId1.value / "balances").GET <@ (user1)
      val response: APIResponse = makeGetRequest(requestGet)

      Then("We should get a 200 ")
      response.code should equal(200)
      response.body.extractAs[AccountBalancesV13].`balances`.length > 0 should be (true)
      response.body.extractAs[AccountBalancesV13].account.iban should not be ("")
    }
  }  

  Feature(s"BG v1.3 - $getTransactionList") {
    Scenario("Authentication User, test succeed", BerlinGroupV1_3, getTransactionList) {
      val testAccountId = testAccountId1

      val requestGetFailed = (V1_3_BG / "accounts" / testAccountId.value / "transactions").GET <@ (user1)
      val responseGetFailed: APIResponse = makeGetRequest(requestGetFailed)
      Then("We should get a 403 ")
      responseGetFailed.code should equal(403)
      responseGetFailed.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(UserNoPermissionAccessView)
      
      val bankId = APIUtil.defaultBankId 
      grantUserAccessToViewViaEndpoint(
        bankId,
        testAccountId.value,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true)
      )
      val requestGet = (V1_3_BG / "accounts" /testAccountId1.value/ "transactions").GET <@ (user1) <<? List(("bookingStatus", "both"))
      val response: APIResponse = makeGetRequest(requestGet)

      Then("We should get a 200 ")
      response.code should equal(200)
      response.body.extractAs[TransactionsJsonV13].account.iban should not be ("")
      response.body.extractAs[TransactionsJsonV13].transactions.booked.head.length >0 should be (true)
      response.body.extractAs[TransactionsJsonV13].transactions.pending.head.length >0 should be (true)

      val requestGet2 = (V1_3_BG / "accounts" / testAccountId1.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", "booked"))
      val response2: APIResponse = makeGetRequest(requestGet2)
      Then("We should get a 200 ")
      response2.code should equal(200)
      response2.body.extractAs[TransactionsJsonV13].account.iban should not be ("")
      response2.body.extractAs[TransactionsJsonV13].transactions.pending.isEmpty should be(true)
      response2.body.extractAs[TransactionsJsonV13].transactions.booked.nonEmpty should be(true)

      val requestGet3 = (V1_3_BG / "accounts" / testAccountId1.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", "pending"))
      val response3: APIResponse = makeGetRequest(requestGet3)
      Then("We should get a 200 ")
      response3.code should equal(200)
      response3.body.extractAs[TransactionsJsonV13].account.iban should not be ("")
      response3.body.extractAs[TransactionsJsonV13].transactions.pending.nonEmpty should be(true)
      response3.body.extractAs[TransactionsJsonV13].transactions.booked.isEmpty should be(true)
    }
  }

  Feature(s"BG v1.3 - $getTransactionList - Parameter Validation") {
    Scenario("Authentication User, test failed with invalid bookingStatus parameter", BerlinGroupV1_3, getTransactionList) {
      val testAccountId = testAccountId1
      val bankId = APIUtil.defaultBankId
      grantUserAccessToViewViaEndpoint(
        bankId,
        testAccountId.value,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true)
      )

      val requestGetWithInvalidStatus = (V1_3_BG / "accounts" / testAccountId.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", "invalid"))
      val responseInvalid: APIResponse = makeGetRequest(requestGetWithInvalidStatus)
      Then("We should get a 400 for invalid bookingStatus")
      responseInvalid.code should equal(400)
      responseInvalid.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include(InvalidUrlParameters)
      responseInvalid.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include("bookingStatus parameter must take two one of those values : booked, pending or both!")
    }

    Scenario("Authentication User, test failed with empty bookingStatus parameter", BerlinGroupV1_3, getTransactionList) {
      val testAccountId = testAccountId1
      val bankId = APIUtil.defaultBankId
      grantUserAccessToViewViaEndpoint(
        bankId,
        testAccountId.value,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true)
      )

      val requestGetWithEmptyStatus = (V1_3_BG / "accounts" / testAccountId.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", ""))
      val responseEmpty: APIResponse = makeGetRequest(requestGetWithEmptyStatus)
      Then("We should get a 400 for empty bookingStatus")
      responseEmpty.code should equal(400)
      responseEmpty.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include(InvalidUrlParameters)
      responseEmpty.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include("bookingStatus parameter must take two one of those values : booked, pending or both!")
    }

    Scenario("Authentication User, test failed with case sensitive bookingStatus parameter", BerlinGroupV1_3, getTransactionList) {
      val testAccountId = testAccountId1
      val bankId = APIUtil.defaultBankId
      grantUserAccessToViewViaEndpoint(
        bankId,
        testAccountId.value,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true)
      )

      val requestGetWithUpperCaseStatus = (V1_3_BG / "accounts" / testAccountId.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", "BOOKED"))
      val responseUpperCase: APIResponse = makeGetRequest(requestGetWithUpperCaseStatus)
      Then("We should get a 400 for case sensitive bookingStatus")
      responseUpperCase.code should equal(400)
      responseUpperCase.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include(InvalidUrlParameters)
      responseUpperCase.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include("bookingStatus parameter must take two one of those values : booked, pending or both!")

      val requestGetWithMixedCaseStatus = (V1_3_BG / "accounts" / testAccountId.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", "Booked"))
      val responseMixedCase: APIResponse = makeGetRequest(requestGetWithMixedCaseStatus)
      Then("We should get a 400 for mixed case bookingStatus")
      responseMixedCase.code should equal(400)
      responseMixedCase.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include(InvalidUrlParameters)
      responseMixedCase.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include("bookingStatus parameter must take two one of those values : booked, pending or both!")
    }

    Scenario("Authentication User, test failed with special characters in bookingStatus parameter", BerlinGroupV1_3, getTransactionList) {
      val testAccountId = testAccountId1
      val bankId = APIUtil.defaultBankId
      grantUserAccessToViewViaEndpoint(
        bankId,
        testAccountId.value,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true)
      )

      val invalidBookingStatuses = List("booked!", "pending@", "both#", "booked ", " booked", "booked;", "null", "undefined")
      
      invalidBookingStatuses.foreach { invalidStatus =>
        val requestGetWithSpecialChars = (V1_3_BG / "accounts" / testAccountId.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", invalidStatus))
        val responseSpecialChars: APIResponse = makeGetRequest(requestGetWithSpecialChars)
        Then(s"We should get a 400 for bookingStatus with special characters: '$invalidStatus'")
        responseSpecialChars.code should equal(400)
        responseSpecialChars.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include(InvalidUrlParameters)
        responseSpecialChars.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include("bookingStatus parameter must take two one of those values : booked, pending or both!")
      }
    }

    Scenario("Authentication User, test missing bookingStatus parameter handling", BerlinGroupV1_3, getTransactionList) {
      val testAccountId = testAccountId1
      val bankId = APIUtil.defaultBankId
      grantUserAccessToViewViaEndpoint(
        bankId,
        testAccountId.value,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true)
      )

      // Test without bookingStatus parameter - should fail because it returns empty string which is invalid
      val requestGetWithoutBookingStatus = (V1_3_BG / "accounts" / testAccountId.value / "transactions").GET <@ (user1)
      val responseWithoutParam: APIResponse = makeGetRequest(requestGetWithoutBookingStatus)
      Then("We should get a 400 for missing bookingStatus parameter (treated as empty string)")
      responseWithoutParam.code should equal(400)
      responseWithoutParam.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include(InvalidUrlParameters)
      responseWithoutParam.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include("bookingStatus parameter must take two one of those values : booked, pending or both!")
    }

    Scenario("Authentication User, test multiple invalid bookingStatus parameters", BerlinGroupV1_3, getTransactionList) {
      val testAccountId = testAccountId1
      val bankId = APIUtil.defaultBankId
      grantUserAccessToViewViaEndpoint(
        bankId,
        testAccountId.value,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true)
      )

      // Test with multiple bookingStatus parameters - only first one should be considered
      val requestGetWithMultipleParams = (V1_3_BG / "accounts" / testAccountId.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", "invalid"), ("bookingStatus", "booked"))
      val responseMultipleParams: APIResponse = makeGetRequest(requestGetWithMultipleParams)
      Then("We should get a 400 because first parameter is invalid")
      responseMultipleParams.code should equal(400)
      responseMultipleParams.body.extractAs[ErrorMessage].message should include(DuplicateQueryParameters)
    }

    Scenario("Authentication User, test URL encoding in bookingStatus parameter", BerlinGroupV1_3, getTransactionList) {
      val testAccountId = testAccountId1
      val bankId = APIUtil.defaultBankId
      grantUserAccessToViewViaEndpoint(
        bankId,
        testAccountId.value,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true)
      )

      // Values decode to "bad", "bookedx", "pendingz" — none of booked/pending/both.
      val encodedInvalidStatuses = List("%62%61%64", "boo%6b%65%64x", "pend%69ngz")
      
      encodedInvalidStatuses.foreach { encodedStatus =>
        val requestGetWithEncodedStatus = (V1_3_BG / "accounts" / testAccountId.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", encodedStatus))
        val responseEncoded: APIResponse = makeGetRequest(requestGetWithEncodedStatus)
        Then(s"We should get a 400 for URL encoded invalid bookingStatus: '$encodedStatus'")
        responseEncoded.code should equal(400)
        responseEncoded.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include(InvalidUrlParameters)
        responseEncoded.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include("bookingStatus parameter must take two one of those values : booked, pending or both!")
      }
    }
  }

  Feature(s"BG v1.3 - $getTransactionDetails") {
    Scenario("Authentication User, test succeed", BerlinGroupV1_3, getTransactionDetails, getTransactionList) {
      val testAccountId = testAccountId1

      val requestGetFailed = (V1_3_BG / "accounts" / testAccountId.value / "transactions" / "whatever").GET <@ (user1)
      val responseGetFailed: APIResponse = makeGetRequest(requestGetFailed)
      Then("We should get a 403 ")
      responseGetFailed.code should equal(403)
      responseGetFailed.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(UserNoPermissionAccessView)
      
      val bankId = APIUtil.defaultBankId
      grantUserAccessToViewViaEndpoint(
        bankId,
        testAccountId.value,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true)
      )
      val requestGet = (V1_3_BG / "accounts" / testAccountId.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", "both"))
      val response: APIResponse = makeGetRequest(requestGet)

      Then("We should get a 200 ")
      response.code should equal(200)
      response.body.extractAs[TransactionsJsonV13].account.iban should not be ("")
      response.body.extractAs[TransactionsJsonV13].transactions.pending.head.length > 0 should be (true)
      val transactionId = response.body.extractAs[TransactionsJsonV13].transactions.pending.head.head.transactionId

      val requestGet2 = (V1_3_BG / "accounts" / testAccountId.value / "transactions" / transactionId).GET <@ (user1)
      val response2: APIResponse = makeGetRequest(requestGet2)
      response2.code should equal(200)
      // NextGenPSD2 IG 1.3.12, 6.5.5: the body is {"transactionsDetails": {...}}, with nothing around it
      response2.body match {
        case JObject(fields) => fields.map(_._1) should equal(List("transactionsDetails"))
        case other => fail(s"the transaction details are $other")
      }
      (response2.body \ "transactionsDetails" \ "transactionId") should equal(JString(transactionId))
    }

    // With PSD2 certificates required, a caller sending no TPP certificate is refused before the account is read
    Scenario("PSD2 certificate required but not sent, test failed", BerlinGroupV1_3, getTransactionDetails) {
      setPropsValues("requirePsd2Certificates" -> "CERTIFICATE")
      val requestGet = (V1_3_BG / "accounts" / testAccountId1.value / "transactions" / "whatever").GET <@ (user1)
      val response: APIResponse = makeGetRequest(requestGet)
      Then("We should get a 401 ")
      response.code should equal(401)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include(X509CannotGetCertificate)
    }
  }

  Feature(s"BG v1.3 - $getCardAccountTransactionList") {
    Scenario("Authentication User, test succeed", BerlinGroupV1_3, getCardAccountTransactionList) {
      val testAccountId = testAccountId1
      val requestGetFailed = (V1_3_BG / "card-accounts" / testAccountId.value / "transactions").GET <@ (user1)
      val responseGetFailed: APIResponse = makeGetRequest(requestGetFailed)
      Then("We should get a 403 ")
      responseGetFailed.code should equal(403)
      responseGetFailed.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(UserNoPermissionAccessView)

      val bankId = APIUtil.defaultBankId
      grantUserAccessToViewViaEndpoint(
        bankId,
        testAccountId.value,
        resourceUser1.userId,
        user1,
        PostViewJsonV400(view_id = SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true)
      )

      val requestGet = (V1_3_BG / "card-accounts" / testAccountId.value / "transactions").GET <@ (user1)
      val response: APIResponse = makeGetRequest(requestGet)
      Then("We should get a 200 ")
      response.code should equal(200)
      response.body.extractAs[CardTransactionsJsonV13].cardAccount.maskedPan.length >0 should be (true)
      response.body.extractAs[CardTransactionsJsonV13].transactions.booked.length >0 should be (true)
    }
  }

  Feature(s"BG v1.3 - $createConsent - postJsonBodyAvailableAccounts") {
    lazy val postJsonBody = PostConsentJson(
      access = ConsentAccessJson(
        accounts = None,
        balances = None,
        transactions = None,
        availableAccounts = Some("allAccounts"),
        allPsd2 = None
      ),
      recurringIndicator = false,
      validUntil = getNextMonthDate(),
      frequencyPerDay = 1,
      combinedServiceIndicator = Some(false)
    )
    val postJsonBodyWrong1 = postJsonBody.copy(
      access = postJsonBody.access.copy(
        availableAccounts = Some("wrong")
      )
    )
    val postJsonBodyWrong2 = postJsonBody.copy(
      frequencyPerDay = 2
    )
    val postJsonBodyWrong3 = postJsonBody.copy(
      recurringIndicator = true
    )

    Scenario("Authentication User, test failed due to availableAccounts wrong value", BerlinGroupV1_3, createConsent) {
      val requestPost = (V1_3_BG / "consents" ).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, write(postJsonBodyWrong1))

      Then("We should get a 400")
      response.code should equal(400)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(BerlinGroupConsentAccessAvailableAccounts)
    }
    Scenario("Authentication User, test failed due to frequency per day", BerlinGroupV1_3, createConsent) {
      val requestPost = (V1_3_BG / "consents" ).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, write(postJsonBodyWrong2))

      Then("We should get a 400")
      response.code should equal(400)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(BerlinGroupConsentAccessFrequencyPerDay)
    }
    Scenario("Authentication User, test failed due to recurringIndicator = true", BerlinGroupV1_3, createConsent) {
      val requestPost = (V1_3_BG / "consents" ).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, write(postJsonBodyWrong3))

      Then("We should get a 400")
      response.code should equal(400)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(BerlinGroupConsentAccessRecurringIndicator)
    }
    Scenario("Authentication User, test succeed", BerlinGroupV1_3, createConsent) {
      val requestPost = (V1_3_BG / "consents" ).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, write(postJsonBody))

      Then("We should get a 201 ")
      response.code should equal(201)
      val jsonResponse = response.body.extractAs[PostConsentResponseJson]
      jsonResponse.consentId should not be (empty)
      And("The Location header names the created consent")
      response.headers.map(_.get("Location")) should equal(Some(s"/berlin-group/v1.3/consents/${jsonResponse.consentId}"))
      jsonResponse.consentStatus should be (ConsentStatus.received.toString)
    }

    Scenario("An availableAccounts consent gains the PSU's own accounts when it is authorised", BerlinGroupV1_3, updateConsentsPsuDataTransactionAuthorisation) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")

      Given("An availableAccounts consent, which names no IBAN")
      val requestPost = (V1_3_BG / "consents").POST <@ (user1)
      val responsePost = makePostRequest(requestPost, write(postJsonBody))
      responsePost.code should equal(201)
      val consentId = responsePost.body.extractAs[PostConsentResponseJson].consentId

      Then("Nothing can be resolved at creation: the consent is created with an empty view list")
      consentViewsOf(consentId) should be (Nil)

      When("The PSU answers the SCA challenge")
      val requestStartAuthorisation = (V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1)
      val responseStartAuthorisation = makePostRequest(requestStartAuthorisation, StartAuthorisationBody)
      responseStartAuthorisation.code should be (201)
      val authorisationId = responseStartAuthorisation.body.extractAs[StartConsentAuthorisationJson].authorisationId

      val requestUpdatePsuData = (V1_3_BG / "consents" / consentId / "authorisations" / authorisationId).PUT <@ (user1)
      val responseUpdatePsuData = makePutRequest(requestUpdatePsuData, ScaAnswerBody)
      responseUpdatePsuData.code should be (200)
      responseUpdatePsuData.body.extractAs[ScaStatusResponse].scaStatus should be ("finalised")

      Then("The consent covers every IBAN-addressable account the authorising PSU holds, and only for reading the account list")
      val grantedViews = consentViewsOf(consentId)
      grantedViews should not be (empty)
      grantedViews.map(_.view_id).distinct should be (List(SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID))
      grantedViews.map(v => (v.bank_id, v.account_id)).toSet should be (ibanAddressableAccountsHeldBy(resourceUser1))

      And("The account list it serves is not empty — before the views were materialised here, an authorised availableAccounts consent answered with nothing")
      ibanAddressableAccountsHeldBy(resourceUser1) should not be (empty)
    }

    Scenario("An availableAccounts consent gains an account whose IBAN only the connector knows", BerlinGroupV1_3, updateConsentsPsuDataTransactionAuthorisation) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      Given("An account the PSU holds whose IBAN is kept by the core banking system, not in the local routing table")
      When("The PSU authorises an availableAccounts consent")
      val (accountId, views) = authoriseAvailableAccountsConsentWithConnectorRouting(postJsonBody,
        AccountRouting(AccountRoutingScheme.IBAN.toString, "DE89370400440532013000"))
      Then("The consent covers that account too, because its IBAN is read from the account the connector returns")
      views should contain((testBankId1.value, accountId.value, SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID))
    }

    Scenario("An availableAccounts consent does not gain an account whose IBAN routing has an empty address", BerlinGroupV1_3, updateConsentsPsuDataTransactionAuthorisation) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")
      Given("An account the PSU holds for which the connector returns an IBAN routing without an address")
      When("The PSU authorises an availableAccounts consent")
      val (accountId, views) = authoriseAvailableAccountsConsentWithConnectorRouting(postJsonBody,
        AccountRouting(AccountRoutingScheme.IBAN.toString, " "))
      Then("That account is not bound: it has no IBAN Berlin Group could address it by")
      views.map(v => (v._1, v._2)) should not contain((testBankId1.value, accountId.value))
    }

    Scenario("Authorising a consent that names one IBAN does not widen it to the PSU's other accounts", BerlinGroupV1_3, updateConsentsPsuDataTransactionAuthorisation) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")

      Given("A consent narrowed to a single IBAN, and a PSU who holds more than that one account")
      ibanAddressableAccountsHeldBy(resourceUser1).size should be > 1
      val requestPost = (V1_3_BG / "consents").POST <@ (user1)
      val responsePost = makePostRequest(requestPost, write(bgConsentPostBody()))
      responsePost.code should equal(201)
      val consentId = responsePost.body.extractAs[PostConsentResponseJson].consentId
      val viewsAtCreation = consentViewsOf(consentId)
      viewsAtCreation should not be (empty)

      When("The PSU authorises it")
      val requestStartAuthorisation = (V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1)
      val responseStartAuthorisation = makePostRequest(requestStartAuthorisation, StartAuthorisationBody)
      responseStartAuthorisation.code should be (201)
      val authorisationId = responseStartAuthorisation.body.extractAs[StartConsentAuthorisationJson].authorisationId

      val requestUpdatePsuData = (V1_3_BG / "consents" / consentId / "authorisations" / authorisationId).PUT <@ (user1)
      val responseUpdatePsuData = makePutRequest(requestUpdatePsuData, ScaAnswerBody)
      responseUpdatePsuData.code should be (200)

      Then("Its accounts are exactly the ones it named. This is the availableAccounts test's mirror image: " +
        "the predicate that decides whether to resolve the PSU's holdings must read the value of " +
        "availableAccounts, not merely whether an access object is present — every consent carries one")
      consentViewsOf(consentId) should be (viewsAtCreation)
    }
  }

  Feature("BG v1.3 - the counterparty of a transaction") {

    val payerWithoutIban = "Payer Without Iban"
    val payeeWithIban = "Payee With Iban"

    /** A booked transaction on testAccountId1 whose counterparty is `holder`, with `iban` as its IBAN routing if non-empty. */
    def bookedTransaction(amount: Long, holder: String, iban: String): String = {
      val now = new Date()
      code.transaction.MappedTransaction.insert(
        bank = APIUtil.defaultBankId,
        account = testAccountId1.value,
        transactionType = "SEPA",
        amount = amount,
        newAccountBalance = 0L,
        currency = "EUR",
        tStartDate = now,
        tFinishDate = now,
        description = "counterparty test",
        counterpartyAccountHolder = holder,
        counterpartyIban = iban,
        cpOtherAccountRoutingScheme = if (iban.isEmpty) "ACCOUNT_NUMBER" else "IBAN",
        cpOtherAccountRoutingAddress = if (iban.isEmpty) "4711" else iban,
        status = "COMPLETED"
      ).transactionId
    }

    Scenario("The payer of an incoming transaction and the payee of an outgoing one are the counterparty, and an absent IBAN is left out", BerlinGroupV1_3, getTransactionList) {
      Views.views.vend.systemView(com.openbankproject.commons.model.ViewId(SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID))
        .flatMap(view => Views.views.vend.grantAccessToSystemView(com.openbankproject.commons.model.BankId(APIUtil.defaultBankId), testAccountId1, view, resourceUser1))
        .openOrThrowException("could not grant the transactions view")
      val incoming = bookedTransaction(1500L, payerWithoutIban, "")
      val outgoing = bookedTransaction(-2500L, payeeWithIban, "DE89370400440532013000")

      val response = makeGetRequest((V1_3_BG / "accounts" / testAccountId1.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", "booked")))
      response.code should equal(200)
      val booked = (response.body \ "transactions" \ "booked").children
      def transaction(id: String): JValue = booked.find(t => (t \ "transactionId") == JString(id))
        .getOrElse(fail(s"transaction $id is not listed"))

      Then("The incoming transaction names its payer and has no debtor account, as the payer has no IBAN")
      (transaction(incoming) \ "debtorName") should equal(JString(payerWithoutIban))
      (transaction(incoming) \ "debtorAccount") should equal(JNothing)

      And("The outgoing transaction names its payee and the payee's IBAN")
      (transaction(outgoing) \ "creditorName") should equal(JString(payeeWithIban))
      (transaction(outgoing) \ "creditorAccount" \ "iban") should equal(JString("DE89370400440532013000"))

      And("No listed transaction carries an empty IBAN")
      booked.flatMap(t => List(t \ "debtorAccount" \ "iban", t \ "creditorAccount" \ "iban")) should not contain (JString(""))
    }

    def grantTransactionsView(): Unit =
      Views.views.vend.systemView(com.openbankproject.commons.model.ViewId(SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID))
        .flatMap(view => Views.views.vend.grantAccessToSystemView(com.openbankproject.commons.model.BankId(APIUtil.defaultBankId), testAccountId1, view, resourceUser1))
        .openOrThrowException("could not grant the transactions view")

    Scenario("dateFrom and dateTo choose the transactions listed, and all of them are listed, not 50", BerlinGroupV1_3, getTransactionList) {
      grantTransactionsView()
      // 60 transactions in 2001, a year no other test uses, one day apart from 1 January
      val firstDay = LocalDate.of(2001, 1, 1)
      val ids = (0 until 60).map { i =>
        val day = Date.from(firstDay.plusDays(i).atTime(12, 0).atZone(java.time.ZoneId.systemDefault).toInstant)
        code.transaction.MappedTransaction.insert(
          bank = APIUtil.defaultBankId, account = testAccountId1.value, transactionType = "SEPA",
          amount = 100L, newAccountBalance = 0L, currency = "EUR", tStartDate = day, tFinishDate = day,
          description = "date range test", status = "COMPLETED"
        ).transactionId
      }.toSet

      def bookedIds(params: List[(String, String)]): Set[String] = {
        val response = makeGetRequest((V1_3_BG / "accounts" / testAccountId1.value / "transactions").GET <@ (user1) <<? (("bookingStatus", "booked") :: params))
        response.code should equal(200)
        (response.body \ "transactions" \ "booked").children.map(t => (t \ "transactionId").extractAs[String]).toSet
      }

      Then("A range covering all 60 lists all 60 and nothing else")
      bookedIds(List(("dateFrom", "2001-01-01"), ("dateTo", "2001-12-31"))) should equal(ids)
      And("dateTo counts its whole day, and the range leaves out the days outside it")
      bookedIds(List(("dateFrom", "2001-01-11"), ("dateTo", "2001-01-20"))).size should equal(10)

      Then("A dateFrom that is not an ISO date is refused with 400")
      val response = makeGetRequest((V1_3_BG / "accounts" / testAccountId1.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", "booked"), ("dateFrom", "01.01.2001")))
      response.code should equal(400)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(InvalidDateFormat)
    }

    Scenario("A transaction list longer than berlin_group_transactions_max_rows is refused with 400", BerlinGroupV1_3, getTransactionList, getCardAccountTransactionList) {
      grantTransactionsView()
      setPropsValues("berlin_group_transactions_max_rows" -> "5")
      // 6 transactions in 2002, a year no other test uses, one day apart from 1 January
      val firstDay = LocalDate.of(2002, 1, 1)
      (0 until 6).foreach { i =>
        val day = Date.from(firstDay.plusDays(i).atTime(12, 0).atZone(java.time.ZoneId.systemDefault).toInstant)
        code.transaction.MappedTransaction.insert(
          bank = APIUtil.defaultBankId, account = testAccountId1.value, transactionType = "SEPA",
          amount = 100L, newAccountBalance = 0L, currency = "EUR", tStartDate = day, tFinishDate = day,
          description = "max rows test", status = "COMPLETED")
      }
      val wholeYear = List(("bookingStatus", "booked"), ("dateFrom", "2002-01-01"), ("dateTo", "2002-12-31"))

      Then("A range holding 6 transactions is refused on both lists, asking for a narrower range")
      for (path <- List(V1_3_BG / "accounts", V1_3_BG / "card-accounts")) {
        val response = makeGetRequest((path / testAccountId1.value / "transactions").GET <@ (user1) <<? wholeYear)
        response.code should equal(400)
        response.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(TransactionListTooLong)
      }

      And("A range holding 5 transactions lists all 5")
      val response = makeGetRequest((V1_3_BG / "accounts" / testAccountId1.value / "transactions").GET <@ (user1) <<? List(("bookingStatus", "booked"), ("dateFrom", "2002-01-01"), ("dateTo", "2002-01-05")))
      response.code should equal(200)
      (response.body \ "transactions" \ "booked").children.size should equal(5)
    }

    /** The details of one transaction of testAccountId1, as GET /accounts/ACCOUNT_ID/transactions/TRANSACTIONID answers them. */
    def transactionDetails(transactionId: String): JValue = {
      val response = makeGetRequest((V1_3_BG / "accounts" / testAccountId1.value / "transactions" / transactionId).GET <@ (user1))
      response.code should equal(200)
      response.body \ "transactionsDetails"
    }

    Scenario("The details of a transaction name the counterparty as the payer of an incoming one and the payee of an outgoing one", BerlinGroupV1_3, getTransactionDetails) {
      grantTransactionsView()
      val incoming = transactionDetails(bookedTransaction(1500L, payerWithoutIban, ""))
      val outgoing = transactionDetails(bookedTransaction(-2500L, payeeWithIban, "DE89370400440532013000"))

      Then("The incoming transaction names its payer, has no debtor account as the payer has no IBAN, and no creditor")
      (incoming \ "debtorName") should equal(JString(payerWithoutIban))
      (incoming \ "debtorAccount") should equal(JNothing)
      (incoming \ "creditorName") should equal(JNothing)
      (incoming \ "creditorAccount") should equal(JNothing)

      And("The outgoing transaction names its payee and the payee's IBAN, and no debtor")
      (outgoing \ "creditorName") should equal(JString(payeeWithIban))
      (outgoing \ "creditorAccount" \ "iban") should equal(JString("DE89370400440532013000"))
      (outgoing \ "debtorName") should equal(JNothing)
      (outgoing \ "debtorAccount") should equal(JNothing)
    }

    Scenario("The details of a transaction carry no invented mandate id, no empty bank transaction code, and ISO dates", BerlinGroupV1_3, getTransactionDetails) {
      grantTransactionsView()
      val details = transactionDetails(bookedTransaction(1500L, "Some Payer", "DE89370400440532013000"))

      Then("mandateId, which names a direct-debit mandate, is not filled with the transaction's own id")
      (details \ "mandateId") should equal(JNothing)
      And("bankTransactionCode is left out rather than given as an empty string")
      (details \ "bankTransactionCode") should equal(JNothing)
      And("bookingDate and valueDate are ISO dates, as in the transaction list")
      (details \ "bookingDate") match {
        case JString(date) => date should fullyMatch regex """\d{4}-\d{2}-\d{2}"""
        case other => fail(s"bookingDate is $other")
      }
      (details \ "valueDate") match {
        case JString(date) => date should fullyMatch regex """\d{4}-\d{2}-\d{2}"""
        case other => fail(s"valueDate is $other")
      }
    }
  }

  Feature(s"BG v1.3 - $createConsent - postJsonBodyAllPsd2") {
    lazy val allPsd2Body = PostConsentJson(
      access = ConsentAccessJson(accounts = None, balances = None, transactions = None,
        availableAccounts = None, allPsd2 = Some("allAccounts")),
      recurringIndicator = true,
      validUntil = getNextMonthDate(),
      frequencyPerDay = 4,
      combinedServiceIndicator = Some(false)
    )

    Scenario("An allPsd2 value other than allAccounts is refused", BerlinGroupV1_3, createConsent) {
      val response = makePostRequest((V1_3_BG / "consents").POST <@ (user1),
        write(allPsd2Body.copy(access = allPsd2Body.access.copy(allPsd2 = Some("wrong")))))

      Then("We should get a 400")
      response.code should equal(400)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(BerlinGroupConsentAccessAllPsd2)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.code should equal("FORMAT_ERROR")
    }

    Scenario("An allPsd2 consent gains the PSU's own accounts with accounts, balances and transactions when it is authorised", BerlinGroupV1_3, updateConsentsPsuDataTransactionAuthorisation) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")

      Given("An allPsd2 consent, which names no IBAN")
      val responsePost = makePostRequest((V1_3_BG / "consents").POST <@ (user1), write(allPsd2Body))
      responsePost.code should equal(201)
      val consentId = responsePost.body.extractAs[PostConsentResponseJson].consentId

      When("The PSU answers the SCA challenge")
      val started = makePostRequest((V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1), StartAuthorisationBody)
      started.code should be (201)
      val authorisationId = started.body.extractAs[StartConsentAuthorisationJson].authorisationId
      val answered = makePutRequest((V1_3_BG / "consents" / consentId / "authorisations" / authorisationId).PUT <@ (user1), ScaAnswerBody)
      answered.code should be (200)
      answered.body.extractAs[ScaStatusResponse].scaStatus should be ("finalised")

      Then("Every IBAN-addressable account the PSU holds is bound for all PSD2 account information services")
      val held = ibanAddressableAccountsHeldBy(resourceUser1)
      held should not be (empty)
      val expected = for {
        (bankId, accountId) <- held
        viewId <- Set(SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID,
          SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID)
      } yield (bankId, accountId, viewId)
      consentViewsOf(consentId).map(v => (v.bank_id, v.account_id, v.view_id)).toSet should be (expected)
    }
  }

  Feature(s"BG v1.3 - $createConsent") {
    Scenario("Authentication User, test succeed", BerlinGroupV1_3, createConsent) {
      val testBankId = testAccountId1
      val accountsRoutingIban = DoobieBankAccountRoutingQueries.findAllByScheme(AccountRoutingScheme.IBAN.toString)
      val acountRoutingIban = accountsRoutingIban.head
      val postJsonBody = PostConsentJson(
        access = ConsentAccessJson(
          accounts = Option(List( ConsentAccessAccountsJson(
            iban = Some(acountRoutingIban.accountRouting.address),
            bban = None,
            pan = None,
            maskedPan = None,
            msisdn = None,
            currency = None,
          ))),
          balances = None,
          transactions = None,
          availableAccounts = None,
          allPsd2 = None
        ),
        recurringIndicator = true,
        validUntil = getNextMonthDate(),
        frequencyPerDay = 4,
        combinedServiceIndicator = Some(false)
      )
      val requestPost = (V1_3_BG / "consents" ).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, write(postJsonBody))

      Then("We should get a 201 ")
      response.code should equal(201)
      val jsonResponse = response.body.extractAs[PostConsentResponseJson]
      jsonResponse.consentId should not be (empty)
      And("The Location header names the created consent")
      response.headers.map(_.get("Location")) should equal(Some(s"/berlin-group/v1.3/consents/${jsonResponse.consentId}"))
      jsonResponse.consentStatus should be (ConsentStatus.received.toString)
    }
  }


  Feature(s"BG v1.3 - $createConsent and $deleteConsent") {
    Scenario("Authentication User, test succeed", BerlinGroupV1_3, createConsent) {
      val testBankId = testAccountId1
      val accountsRoutingIban = DoobieBankAccountRoutingQueries.findAllByScheme(AccountRoutingScheme.IBAN.toString)
      val acountRoutingIban = accountsRoutingIban.head
      val postJsonBody = PostConsentJson(
        access = ConsentAccessJson(
          accounts = Option(List( ConsentAccessAccountsJson(
            iban = Some(acountRoutingIban.accountRouting.address),
            bban = None,
            pan = None,
            maskedPan = None,
            msisdn = None,
            currency = None,
          ))),
          balances = None,
          transactions = None,
          availableAccounts = None,
          allPsd2 = None
        ),
        recurringIndicator = true,
        validUntil = getNextMonthDate(),
        frequencyPerDay = 4,
        combinedServiceIndicator = Some(false)
      )
      val requestPost = (V1_3_BG / "consents" ).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, write(postJsonBody))

      Then("We should get a 201 ")
      response.code should equal(201)
      response.body.extractAs[PostConsentResponseJson].consentId should not be (empty)

      val consentId =response.body.extractAs[PostConsentResponseJson].consentId

      Then("We test the delete consent ")  
      val requestDelete = (V1_3_BG / "consents"/ consentId ).DELETE <@ (user1)
      val responseDelete = makeDeleteRequest(requestDelete)
      responseDelete.code should be (204)

      Then(s"We test the $getConsentStatus")
      val requestGetStatus = (V1_3_BG / "consents" / consentId / "status").GET <@ (user1)
      val responseGetStatus = makeGetRequest(requestGetStatus)
      responseGetStatus.code should be(200)
      responseGetStatus.body.extractAs[ConsentStatusJsonV13].consentStatus should be(ConsentStatus.terminatedByTpp.toString)

      //TODO We can not delete one consent two time, will fix it later.
//      val responseDeleteSecondTime = makeDeleteRequest(requestDelete)
//      responseDeleteSecondTime.code should be (400)
    }
  }  

  Feature(s"BG v1.3 - $createConsent and $getConsentInformation and $getConsentStatus") {
    Scenario("Authentication User, test succeed", BerlinGroupV1_3, createConsent) {
      val testBankId = testAccountId1
      val accountsRoutingIban = DoobieBankAccountRoutingQueries.findAllByScheme(AccountRoutingScheme.IBAN.toString)
      val acountRoutingIban = accountsRoutingIban.head
      val postJsonBody = PostConsentJson(
        access = ConsentAccessJson(
          accounts = Option(List( ConsentAccessAccountsJson(
            iban = Some(acountRoutingIban.accountRouting.address),
            bban = None,
            pan = None,
            maskedPan = None,
            msisdn = None,
            currency = None,
          ))),
          balances = None,
          transactions = None,
          availableAccounts = None,
          allPsd2 = None
        ),
        recurringIndicator = true,
        validUntil = getNextMonthDate(),
        frequencyPerDay = 4,
        combinedServiceIndicator = Some(false)
      )
      val requestPost = (V1_3_BG / "consents" ).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, write(postJsonBody))

      Then("We should get a 201 ")
      response.code should equal(201)
      response.body.extractAs[PostConsentResponseJson].consentId should not be (empty)

      val consentId =response.body.extractAs[PostConsentResponseJson].consentId

      Then(s"We test the $getConsentInformation")
      val requestGet = (V1_3_BG / "consents"/consentId ).GET <@ (user1)
      val responseGet = makeGetRequest(requestGet)
      responseGet.code should be (200)
      responseGet.body.extractAs[GetConsentResponseJson].consentStatus should be (ConsentStatus.received.toString)

      Then(s"We test the $getConsentStatus")
      val requestGetStatus = (V1_3_BG / "consents"/consentId /"status" ).GET <@ (user1)
      val responseGetStatus = makeGetRequest(requestGetStatus)
      responseGetStatus.code should be (200)
      responseGetStatus.body.extractAs[ConsentStatusJsonV13].consentStatus should be (ConsentStatus.received.toString)
      
    }
  }

    Feature(s"BG v1.3 - ${startConsentAuthorisationTransactionAuthorisation.name} ") {
      Scenario("Authentication User, test succeed", BerlinGroupV1_3, startConsentAuthorisationTransactionAuthorisation) {
        val accountsRoutingIban = DoobieBankAccountRoutingQueries.findAllByScheme(AccountRoutingScheme.IBAN.toString)
        val acountRoutingIban = accountsRoutingIban.head
        val postJsonBody = PostConsentJson(
          access = ConsentAccessJson(
            accounts = Option(List( ConsentAccessAccountsJson(
              iban = Some(acountRoutingIban.accountRouting.address),
              bban = None,
              pan = None,
              maskedPan = None,
              msisdn = None,
              currency = None,
            ))),
            balances = None,
            transactions = None,
            availableAccounts = None,
            allPsd2 = None
          ),
          recurringIndicator = true,
          validUntil = getNextMonthDate(),
          frequencyPerDay = 4,
          combinedServiceIndicator = Some(false)
        )
        val requestPost = (V1_3_BG / "consents" ).POST <@ (user1)
        val response: APIResponse = makePostRequest(requestPost, write(postJsonBody))

        Then("We should get a 201 ")
        response.code should equal(201)
        response.body.extractAs[PostConsentResponseJson].consentId should not be (empty)

        val consentId =response.body.extractAs[PostConsentResponseJson].consentId

        Then(s"We test the $startConsentAuthorisationTransactionAuthorisation")
        // a challenge the user can be sent: with the default SMS and no linked customer there is no one to send it to
        setPropsValues("suggested_default_sca_method" -> "DUMMY")
        val requestStartConsentAuthorisation = (V1_3_BG / "consents"/consentId /"authorisations" ).POST <@ (user1)
        val responseStartConsentAuthorisation = makePostRequest(requestStartConsentAuthorisation, StartAuthorisationBody)
        responseStartConsentAuthorisation.code should be (201)
        responseStartConsentAuthorisation.body.extractAs[StartConsentAuthorisationJson].scaStatus should be (ConsentStatus.received.toString)
      }
    }
  
    Feature(s"BG v1.3 - ${startConsentAuthorisationUpdatePsuAuthentication.name} ") {
      Scenario("updatePsuAuthentication is refused: the Embedded approach is not implemented", BerlinGroupV1_3, startConsentAuthorisationUpdatePsuAuthentication) {
        val requestStartConsentAuthorisation = (V1_3_BG / "consents"/"consentId" /"authorisations" ).POST <@ (user1)
        val responseStartConsentAuthorisation = makePostRequest(requestStartConsentAuthorisation, """{ "psuData": { "password": "start12"}}""")
        expectEmbeddedRefused(responseStartConsentAuthorisation)
      }
    }
  
    Feature(s"BG v1.3 - ${startConsentAuthorisationSelectPsuAuthenticationMethod.name} ") {
      Scenario("selectPsuAuthenticationMethod is refused: the Embedded approach is not implemented", BerlinGroupV1_3, startConsentAuthorisationSelectPsuAuthenticationMethod) {
        val requestStartConsentAuthorisation = (V1_3_BG / "consents"/"consentId" /"authorisations" ).POST <@ (user1)
        val responseStartConsentAuthorisation = makePostRequest(requestStartConsentAuthorisation, """{"authenticationMethodId":"authenticationMethodId"}""")
        expectEmbeddedRefused(responseStartConsentAuthorisation)
      }
    }


    Feature(s"BG v1.3 - ${startConsentAuthorisationTransactionAuthorisation.name} and ${getConsentAuthorisation.name} and ${getConsentScaStatus.name} and ${updateConsentsPsuDataTransactionAuthorisation.name}") {
      Scenario("Authentication User, test succeed", BerlinGroupV1_3, startConsentAuthorisationTransactionAuthorisation) {
        val accountsRoutingIban = DoobieBankAccountRoutingQueries.findAllByScheme(AccountRoutingScheme.IBAN.toString)
        val acountRoutingIban = accountsRoutingIban.head
        val postJsonBody = PostConsentJson(
          access = ConsentAccessJson(
            accounts = Option(List( ConsentAccessAccountsJson(
              iban = Some(acountRoutingIban.accountRouting.address),
              bban = None,
              pan = None,
              maskedPan = None,
              msisdn = None,
              currency = None,
            ))),
            balances = None,
            transactions = None,
            availableAccounts = None,
            allPsd2 = None
          ),
          recurringIndicator = true,
          validUntil = getNextMonthDate(),
          frequencyPerDay = 4,
          combinedServiceIndicator = Some(false)
        )
        val requestPost = (V1_3_BG / "consents" ).POST <@ (user1)
        val response: APIResponse = makePostRequest(requestPost, write(postJsonBody))
  
        Then("We should get a 201 ")
        response.code should equal(201)
        response.body.extractAs[PostConsentResponseJson].consentId should not be (empty)
  
        val consentId =response.body.extractAs[PostConsentResponseJson].consentId
  
        Then(s"We test the $startConsentAuthorisationTransactionAuthorisation")
        // a challenge the user can be sent: with the default SMS and no linked customer there is no one to send it to
        setPropsValues("suggested_default_sca_method" -> "DUMMY")
        val requestStartConsentAuthorisation = (V1_3_BG / "consents"/consentId /"authorisations" ).POST <@ (user1)
        val responseStartConsentAuthorisation = makePostRequest(requestStartConsentAuthorisation, StartAuthorisationBody)
        responseStartConsentAuthorisation.code should be (201)
        responseStartConsentAuthorisation.body.extractAs[StartConsentAuthorisationJson].scaStatus should be (ConsentStatus.received.toString)

        Then(s"We test the $getConsentAuthorisation")
        val requestGetConsentAuthorisation = (V1_3_BG / "consents"/consentId /"authorisations" ).GET<@ (user1)
        val responseGetConsentAuthorisation = makeGetRequest(requestGetConsentAuthorisation)
        responseGetConsentAuthorisation.code should be (200)
        responseGetConsentAuthorisation.body.extractAs[AuthorisationJsonV13].authorisationIds.length > 0 should be (true)

        Then(s"We test the $getConsentScaStatus")
        val authorisationId = responseGetConsentAuthorisation.body.extractAs[AuthorisationJsonV13].authorisationIds.head
        val requestGetConsentScaStatus = (V1_3_BG / "consents"/consentId /"authorisations"/authorisationId ).GET <@ (user1)
        val responseGetConsentScaStatus = makeGetRequest(requestGetConsentScaStatus)
        responseGetConsentScaStatus.code should be (200)
        responseGetConsentScaStatus.body.extractAs[ScaStatusJsonV13].scaStatus should be (ConsentStatus.received.toString)
      }
    }  

    Feature(s"BG v1.3 - updateConsentsPsuData") {
      Scenario("Authentication User, only mocked data, just test succeed", BerlinGroupV1_3, updateConsentsPsuDataTransactionAuthorisation) {
        val requestStartConsentAuthorisation = (V1_3_BG / "consents"/"consentId" /"authorisations"/ "AUTHORISATIONID" ).PUT <@ (user1)
        val responseStartConsentAuthorisation = makePutRequest(requestStartConsentAuthorisation, StartAuthorisationBody)
        responseStartConsentAuthorisation.code should be (403)
      }
      
      
      Scenario("updatePsuAuthentication is refused: the Embedded approach is not implemented", BerlinGroupV1_3, updateConsentsPsuDataUpdatePsuAuthentication) {
        val requestStartConsentAuthorisation = (V1_3_BG / "consents"/"consentId" /"authorisations"/ "AUTHORISATIONID" ).PUT <@ (user1)
        val responseStartConsentAuthorisation = makePutRequest(requestStartConsentAuthorisation, """{  "psuData":{"password":"start12"  }}""")
        expectEmbeddedRefused(responseStartConsentAuthorisation)
      }
      Scenario("selectPsuAuthenticationMethod is refused: the Embedded approach is not implemented", BerlinGroupV1_3, updateConsentsPsuDataUpdateSelectPsuAuthenticationMethod) {
        val requestStartConsentAuthorisation = (V1_3_BG / "consents"/"consentId" /"authorisations"/ "AUTHORISATIONID" ).PUT <@ (user1)
        val responseStartConsentAuthorisation = makePutRequest(requestStartConsentAuthorisation, """{ "authenticationMethodId":""}""")
        expectEmbeddedRefused(responseStartConsentAuthorisation)
      }
      Scenario("authorisationConfirmation is refused: the Embedded approach is not implemented", BerlinGroupV1_3, updateConsentsPsuDataUpdateAuthorisationConfirmation) {
        val requestStartConsentAuthorisation = (V1_3_BG / "consents"/"consentId" /"authorisations"/ "AUTHORISATIONID" ).PUT <@ (user1)
        val responseStartConsentAuthorisation = makePutRequest(requestStartConsentAuthorisation, """{"confirmationCode":"confirmationCode"}""")
        expectEmbeddedRefused(responseStartConsentAuthorisation)
      }
    }

  Feature(s"BG v1.3 - unclaimed consent SCA (regression: GET /obp/v5.1.0/user/current/consents/CONSENT_ID 404 before SCA, wrong authorisationId from ${startConsentAuthorisationTransactionAuthorisation.name})") {
    Scenario("Unclaimed consent: viewable pre-SCA by any user, authorisable, and claimed by the answering PSU on correct OTP", BerlinGroupV1_3, startConsentAuthorisationTransactionAuthorisation, updateConsentsPsuDataTransactionAuthorisation) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")

      val createdConsent = createUnclaimedBerlinGroupConsent()
      Option(createdConsent.userId).forall(_.isBlank) should be (true)
      val consentId = createdConsent.consentId

      Then("A different logged-in user can GET the unclaimed consent — this used to 404 (Bug A)")
      val requestGetConsent = (baseRequest / "obp" / "v5.1.0" / "user" / "current" / "consents" / consentId).GET <@ (user2)
      val responseGetConsent = makeGetRequest(requestGetConsent)
      responseGetConsent.code should be (200)

      Then(s"We test the $startConsentAuthorisationTransactionAuthorisation")
      val requestStartConsentAuthorisation = (V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1)
      val responseStartConsentAuthorisation = makePostRequest(requestStartConsentAuthorisation, StartAuthorisationBody)
      responseStartConsentAuthorisation.code should be (201)
      val authorisationId = responseStartConsentAuthorisation.body.extractAs[StartConsentAuthorisationJson].authorisationId

      Then("The returned authorisationId must resolve on GET — this used to be the wrong field (Bug C)")
      val requestGetConsentScaStatus = (V1_3_BG / "consents" / consentId / "authorisations" / authorisationId).GET <@ (user1)
      val responseGetConsentScaStatus = makeGetRequest(requestGetConsentScaStatus)
      responseGetConsentScaStatus.code should be (200)

      Then(s"We submit the correct OTP to $updateConsentsPsuDataTransactionAuthorisation and the consent becomes valid, owned by the answering PSU")
      val requestUpdatePsuData = (V1_3_BG / "consents" / consentId / "authorisations" / authorisationId).PUT <@ (user1)
      val responseUpdatePsuData = makePutRequest(requestUpdatePsuData, ScaAnswerBody)
      responseUpdatePsuData.code should be (200)
      responseUpdatePsuData.body.extractAs[ScaStatusResponse].scaStatus should be ("finalised")

      val updatedConsent = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("test consent lookup failed")
      updatedConsent.userId should be (resourceUser1.userId)
      updatedConsent.status should be (ConsentStatus.valid.toString)
    }

    Scenario("Unclaimed consent: an incorrect OTP is rejected with 400 and the consent stays unclaimed (documents that updateConsentUser in updateConsentsPsuDataAll is never reached on a failed challenge answer, unrelated to this fix)", BerlinGroupV1_3, updateConsentsPsuDataTransactionAuthorisation) {
      setPropsValues("suggested_default_sca_method" -> "DUMMY")

      val createdConsent = createUnclaimedBerlinGroupConsent()
      val consentId = createdConsent.consentId

      val requestStartConsentAuthorisation = (V1_3_BG / "consents" / consentId / "authorisations").POST <@ (user1)
      val responseStartConsentAuthorisation = makePostRequest(requestStartConsentAuthorisation, StartAuthorisationBody)
      responseStartConsentAuthorisation.code should be (201)
      val authorisationId = responseStartConsentAuthorisation.body.extractAs[StartConsentAuthorisationJson].authorisationId

      Then("We submit a wrong OTP")
      val requestUpdatePsuData = (V1_3_BG / "consents" / consentId / "authorisations" / authorisationId).PUT <@ (user1)
      val responseUpdatePsuData = makePutRequest(requestUpdatePsuData, """{"scaAuthenticationData":"wrong-otp"}""")
      responseUpdatePsuData.code should be (400)
      responseUpdatePsuData.body.extractAs[ErrorMessagesBG].tppMessages.head.text should include ("OBP-40016")

      Then("The consent is not claimed — validateChallengeAnswerC4 fails the Box before updateConsentUser runs")
      val updatedConsent = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("test consent lookup failed")
      Option(updatedConsent.userId).forall(_.isBlank) should be (true)
      updatedConsent.status should be (ConsentStatus.received.toString)
    }
  }

  Feature(s"BG v1.3 - $createConsent consent ownership") {
    Scenario("A consent created on a client-credentials session is left unowned, not bound to the consumer's own pseudo-user", BerlinGroupV1_3, createConsent) {
      val requestPost = (V1_3_BG / "consents").POST <@ (clientCredentialsSession)
      val response: APIResponse = makePostRequest(requestPost, write(bgConsentPostBody()))

      Then("We should get a 201")
      response.code should equal(201)
      val consentId = response.body.extractAs[PostConsentResponseJson].consentId

      Then("The consent must be left unowned — a pseudo-user owner is neither blank nor the PSU, so it " +
        "would fail the mUserId guard on GET /obp/v5.1.0/user/current/consents/CONSENT_ID and hide the " +
        "consent from the real PSU at SCA time (OBP-35001)")
      val createdConsent = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("test consent lookup failed")
      Option(createdConsent.userId).forall(_.isBlank) should be (true)
      createdConsent.status should be (ConsentStatus.received.toString)
    }

    Scenario("A consent created by a client whose Consumer key is not its client id is left unowned too", BerlinGroupV1_3, createConsent) {
      val requestPost = (V1_3_BG / "consents").POST <@ (azpOnlyClientCredentialsSession)
      val response: APIResponse = makePostRequest(requestPost, write(bgConsentPostBody()))

      Then("We should get a 201")
      response.code should equal(201)
      val consentId = response.body.extractAs[PostConsentResponseJson].consentId

      Then("The client's own user, named after the client id kept in azp, must not become the owner")
      val createdConsent = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("test consent lookup failed")
      Option(createdConsent.userId).forall(_.isBlank) should be (true)
      createdConsent.consumerId should be (azpOnlyConsumer.consumerId)

      Then("So the PSU can read it before authorising it")
      val read = makeGetRequest((baseRequest / "obp" / "v5.1.0" / "user" / "current" / "consents" / consentId).GET <@ (user1))
      read.code should equal(200)
    }

    Scenario("A consent created on a genuine PSU session is still owned by that PSU", BerlinGroupV1_3, createConsent) {
      val requestPost = (V1_3_BG / "consents").POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, write(bgConsentPostBody()))

      Then("We should get a 201")
      response.code should equal(201)
      val consentId = response.body.extractAs[PostConsentResponseJson].consentId

      Then("Filtering out the consumer's pseudo-user must not drop a real PSU session (DirectLogin/OAuth1)")
      val createdConsent = Consents.consentProvider.vend.getConsentByConsentId(consentId).openOrThrowException("test consent lookup failed")
      createdConsent.userId should be (resourceUser1.userId)
    }
  }

  // Reading a consent's authorisation sub-resources is the TPP polling its own consent -- in Berlin
  // Group the PSU never calls the API at all, it authenticates at the ASPSP under Redirect or hands
  // its factors to the TPP under Embedded. Both handlers already reflect that, taking no user. The
  // ResourceDocs did not, and a doc listing AuthenticatedUserIsRequired sends the middleware down
  // anonymousAccess, which 401s a request carrying no user.
  //
  // Pinned because nothing else would notice a revert: these keep working for as long as OAuth2
  // token parsing auto-vivifies a user for a client-credentials token, and start 401ing the day
  // that stops. The consent endpoints in the same file need only an application too, so
  // this is also a consistency guard within the family.
  Feature("BG v1.3 - consent authorisation sub-resources accept a client-credentials caller") {
    for (name <- List(nameOf(Http4sBGv13AIS.getConsentAuthorisation), nameOf(Http4sBGv13AIS.getConsentScaStatus))) {
      Scenario(s"$name needs only an identified application", BerlinGroupV1_3) {
        val docs = APIUtil.ResourceDoc.getResourceDocs(
          List(APIUtil.buildOperationId(ConstantsBG.berlinGroupVersion1, name)))
        docs should not be empty
        docs.foreach(_.requiresApplicationButNotUser shouldBe true)
      }
    }
  }

}
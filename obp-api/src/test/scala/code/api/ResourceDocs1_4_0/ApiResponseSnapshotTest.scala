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

package code.api.ResourceDocs1_4_0

import code.api.Constant.SYSTEM_OWNER_VIEW_ID
import code.api.util.APIUtil.OAuth._
import code.api.util.{APIUtil, Consent, ConsentView, JwtUtil}
import code.api.v3_1_0.PostConsentBodyCommonJson
import code.accountholders.AccountHolders
import code.consent.Consents
import code.metadata.counterparties.MappedCounterpartyMetadata
import code.bankconnectors.DoobieBankAccountRoutingQueries
import code.model.dataAccess.{MappedBank, MappedBankAccount}
import code.setup.{DefaultConnectorTestSetup, DefaultUsers, ServerSetup}
import code.transaction.MappedTransaction
import code.views.Views
import com.openbankproject.commons.model.{AccountId, BankId, BankIdAccountId}
import org.json4s._
import org.json4s.native.JsonMethods.parse
import org.scalatest.Tag

import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.{Date, TimeZone}

/**
 * Snapshot tests for the responses of the most used endpoints of each STABLE API version.
 *
 * [[ApiContractSnapshotTest]] compares the resource docs of a version with their snapshots. This
 * suite does the same for real responses: it asks the test server for banks, accounts,
 * transactions, the current user and consents, and compares each response byte for byte with a
 * snapshot committed under `api-contract/<version>/responses/`. Comparing, laying out, writing
 * new snapshots with UPDATE_API_CONTRACT_SNAPSHOTS=true and describing a difference all work as
 * in [[ApiContractSnapshot]].
 *
 * The data is made here, not by [[code.setup.ServerSetupWithTestData]], because that data is
 * random: bank names, account numbers, IBANs, amounts and descriptions change on every run. Here
 * every value that the test can choose is fixed, so it shows up in the snapshot as it is. Only the
 * values that the server makes itself are replaced before the comparison; see
 * [[ApiResponseSnapshotTest.maskGeneratedValues]].
 *
 * Nothing is sorted. The order of fields and of array items is kept as the server sends it.
 */
class ApiResponseSnapshotTest extends ServerSetup with DefaultUsers with DefaultConnectorTestSetup {

  object ApiResponseSnapshotTag extends Tag("ApiResponseSnapshot")

  private val version = "v5.1.0"
  private val bankId = "contract-bank"
  private val accountId = "contract-account"
  private val iban = "DE89370400440532013000"
  private val firstTransactionId = "c1a5e3b2-0001-4c6a-9d1e-000000000001"
  private val secondTransactionId = "c1a5e3b2-0002-4c6a-9d1e-000000000002"

  private def at(isoTime: String): Date = Date.from(Instant.parse(isoTime))

  private lazy val snapshotDirectory: File =
    new File(new File(ApiContractSnapshot.sourceDirectory("api-contract"), version), "responses")

  /** The values of the consent made for each scenario, as (placeholder, text to replace). */
  private var consentValues: List[(String, String)] = Nil

  override def beforeEach(): Unit = {
    super.beforeEach()
    wipeTestData()
    createFixedData()
  }

  override def afterEach(): Unit = {
    super.afterEach()
    wipeTestData()
  }

  /** One bank with one account of resourceUser1, two transactions on it, and one consent. */
  private def createFixedData(): Unit = {
    MappedBank.insert(
      bankId = bankId,
      fullBankName = "Contract Test Bank",
      shortBankName = "Contract Bank",
      logoURL = "https://contract-bank.example.com/logo.png",
      websiteURL = "https://contract-bank.example.com",
      swiftBIC = "CTBKDEFF",
      nationalIdentifier = "CTB-0001",
      bankRoutingScheme = "OBP",
      bankRoutingAddress = bankId,
      createdByUserId = "")

    List("IBAN" -> iban, "AccountId" -> accountId).foreach { case (scheme, address) =>
      DoobieBankAccountRoutingQueries.create(BankId(bankId), AccountId(accountId), scheme, address)
    }
    val account = MappedBankAccount.insert(
      bankId = bankId,
      accountId = accountId,
      accountCurrency = "EUR",
      accountNumber = "123456789",
      holder = "Contract Holder",
      accountBalance = 150000,
      accountName = "Contract Account",
      kind = "CURRENT",
      accountLabel = "Contract Label",
      accountLastUpdate = at("2024-01-31T12:00:00Z"),
      branchId = "contract-branch")

    val ownerView = Views.views.vend.getOrCreateSystemView(SYSTEM_OWNER_VIEW_ID).openOrThrowException("the owner view")
    AccountHolders.accountHolders.vend.getOrCreateAccountHolder(resourceUser1, BankIdAccountId(BankId(bankId), AccountId(accountId)))
    Views.views.vend.grantAccessToSystemView(BankId(bankId), AccountId(accountId), ownerView, resourceUser1)

    List(
      (firstTransactionId, "2024-01-10T09:30:00Z", 25000L, 125000L, "Salary January", "Example Employer Ltd"),
      (secondTransactionId, "2024-01-15T14:45:00Z", -4500L, 120500L, "Groceries", "Example Market")
    ).zipWithIndex.foreach { case ((transactionId, time, amount, balanceAfter, description, counterparty), index) =>
      MappedTransaction.insert(
        bank = bankId,
        account = accountId,
        transactionId = transactionId,
        transactionType = "TRANSFER",
        tStartDate = at(time),
        tFinishDate = at(time),
        currency = account.currency,
        amount = amount,
        newAccountBalance = balanceAfter,
        description = description,
        counterpartyAccountHolder = counterparty,
        counterpartyAccountKind = "CURRENT",
        counterpartyAccountNumber = "987654321",
        counterpartyBankName = "Example Counterparty Bank",
        counterpartyIban = "GB33BUKB20201555555555",
        counterpartyNationalId = "ECB-0001",
        cpOtherAccountRoutingScheme = "IBAN",
        cpOtherAccountRoutingAddress = "GB33BUKB20201555555555",
        cpOtherAccountSecondaryRoutingScheme = "AccountNumber",
        cpOtherAccountSecondaryRoutingAddress = "987654321",
        cpOtherBankRoutingScheme = "BIC",
        cpOtherBankRoutingAddress = "BUKBGB22",
        status = "COMPLETED")
      // The server gives a counterparty a random public alias the first time it reads it, so give it one first.
      MappedCounterpartyMetadata.insert(
        counterpartyId = APIUtil.createImplicitCounterpartyId(bankId, accountId, counterparty, "IBAN", "GB33BUKB20201555555555"),
        thisBankId = bankId,
        thisAccountId = accountId,
        counterpartyName = counterparty,
        publicAlias = s"ALIAS_CONTRACT_${index + 1}")
    }

    val consumerId = testConsumer.consumerId
    val consent = Consents.consentProvider.vend.createObpConsent(resourceUser1, "12345678", None, Some(testConsumer))
      .openOrThrowException("the consent")
    val body = PostConsentBodyCommonJson(false, None, Nil, Nil, Some(consumerId), None, None, None)
    val view = ConsentView(bankId, accountId, SYSTEM_OWNER_VIEW_ID, None)
    val jwt = Consent.createConsentJWT(resourceUser1, body, consent.secret, consent.consentId, Some(consumerId), None, 3600, None, Some(List(view)))
    Consents.consentProvider.vend.setJsonWebToken(consent.consentId, jwt).openOrThrowException("the consent JWT")
    val claims = parse(JwtUtil.getSignedPayloadAsJson(jwt).openOrThrowException("the consent JWT payload"))
    def claim(name: String): String = (claims \ name).values.toString
    // In jwt_payload the claims are written inside a JSON string, so their quotes are escaped.
    def numericClaim(name: String, placeholder: String) = s"\\\"$name\\\":$placeholder" -> s"\\\"$name\\\":${claim(name)}"
    def lastActionDate(zone: TimeZone) = {
      val format = new SimpleDateFormat("yyyy-MM-dd")
      format.setTimeZone(zone)
      format.format(consent.lastActionDate)
    }
    consentValues = List(
      "<CONSENT_ID>" -> consent.consentId,
      "<CONSENT_REFERENCE_ID>" -> consent.consentReferenceId,
      "<CONSENT_JWT>" -> jwt,
      "<CONSENT_JWT_SUBJECT>" -> claim("sub"),
      numericClaim("nbf", "<CONSENT_JWT_NOT_BEFORE>"),
      numericClaim("iat", "<CONSENT_JWT_ISSUED_AT>"),
      numericClaim("exp", "<CONSENT_JWT_EXPIRES>"),
      "<CONSENT_JWT_EXPIRES_AT>" -> Instant.ofEpochSecond(claim("exp").toLong).toString
    ) ++ List(TimeZone.getTimeZone("UTC"), TimeZone.getDefault).map(lastActionDate).distinct.map(date =>
      "\"last_action_date\":\"<CONSENT_LAST_ACTION_DATE>\"" -> s"\"last_action_date\":\"$date\"")
  }

  /**
   * The values in a response that the server makes on each run, and what each is replaced with.
   * Each one is replaced where it appears with its exact value, so a value that only looks like
   * an id is left alone:
   *
   *  - `<USER_ID>`: the user id of resourceUser1, a new UUID each time the test users are made.
   *  - `<CONSUMER_ID>`, `<CONSUMER_KEY>`: the test Consumer, which DefaultUsers makes with random values.
   *  - `<HOST_NAME>`: the `hostname` prop, which a user's provider and a consent's issuer carry.
   *    The local test runner gives each shard its own port, so it is not the same on every run.
   *  - `<CONSENT_ID>`, `<CONSENT_REFERENCE_ID>`, `<CONSENT_JWT>`: the consent made for the scenario.
   *    The JWT is signed with a new secret each time.
   *  - From the claims of that JWT, as `jwt_payload` shows them: the subject, a new UUID
   *    (`<CONSENT_JWT_SUBJECT>`), and the times it was made and expires, in seconds
   *    (`<CONSENT_JWT_NOT_BEFORE>`, `<CONSENT_JWT_ISSUED_AT>`, `<CONSENT_JWT_EXPIRES>`). The expiry is
   *    also shown as `jwt_expires_at` (`<CONSENT_JWT_EXPIRES_AT>`).
   *  - `<CONSENT_LAST_ACTION_DATE>`: `last_action_date` of that consent, the day it was made.
   *
   * Times made during the run are then masked by [[ApiContractSnapshot.maskVolatileValues]].
   */
  private def maskGeneratedValues(body: String): String = {
    val generated = List(
      "<USER_ID>" -> resourceUser1.userId,
      "<CONSUMER_ID>" -> testConsumer.consumerId,
      "<CONSUMER_KEY>" -> testConsumer.key,
      "<HOST_NAME>" -> code.api.Constant.HostName
    ) ++ consentValues
    // The longest values first, so that a value that contains a shorter one is replaced whole.
    val masked = generated.filter(_._2.nonEmpty).sortBy(-_._2.length).foldLeft(body) {
      case (text, (placeholder, value)) => text.replace(value, placeholder)
    }
    ApiContractSnapshot.maskVolatileValues(masked)
  }

  /** The endpoints to check: a snapshot name and the path below /obp/<version>. */
  private val endpoints: List[(String, List[String])] = List(
    "getBanks" -> List("banks"),
    "getBank" -> List("banks", bankId),
    "corePrivateAccountsAllBanks" -> List("my", "accounts"),
    "privateAccountsAtOneBank" -> List("banks", bankId, "accounts", "private"),
    "getCoreAccountById" -> List("my", "banks", bankId, "accounts", accountId, "account"),
    "getPrivateAccountByIdFull" -> List("banks", bankId, "accounts", accountId, SYSTEM_OWNER_VIEW_ID, "account"),
    "getBankAccountsBalances" -> List("banks", bankId, "balances"),
    "getTransactionsForBankAccount" -> List("banks", bankId, "accounts", accountId, SYSTEM_OWNER_VIEW_ID, "transactions"),
    "getTransactionByIdForBankAccount" ->
      List("banks", bankId, "accounts", accountId, SYSTEM_OWNER_VIEW_ID, "transactions", firstTransactionId, "transaction"),
    "getCurrentUser" -> List("users", "current"),
    "getMyConsents" -> List("my", "consents"),
    "getMyConsentsByBank" -> List("banks", bankId, "my", "consents")
  )

  Feature(s"The responses of the most used endpoints of $version do not change") {
    for ((name, path) <- endpoints) {
      Scenario(s"$name matches its snapshot", ApiResponseSnapshotTag) {
        val url = s"/obp/$version/${path.mkString("/")}"
        When(s"GET $url is requested by resourceUser1")
        val request = path.foldLeft(baseRequest / "obp" / version)(_ / _).GET <@ user1
        val (code, body, _) = request.executeRaw()
        withClue(s"GET $url answered $code: ${body.take(500)}") { code should equal(200) }
        Then("the response matches its committed snapshot")
        ApiContractSnapshot.check(new File(snapshotDirectory, s"$name.json"), maskGeneratedValues(body),
          s"$version/responses/$name.json").foreach(fail(_))
      }
    }
  }
}

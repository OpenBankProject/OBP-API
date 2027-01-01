/**
Open Bank Project - API
Copyright (C) 2011-2019, TESOBE GmbH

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
TESOBE GmbH
Osloer Strasse 16/17
Berlin 13359, Germany

This product includes software developed at
TESOBE (http://www.tesobe.com/)
  */
package code.api.v5_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.RequestHeader
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.{accountRoutingJsonV121, bankRoutingJsonV121, branchRoutingJsonV141, postCounterpartyLimitV510}
import code.api.v5_0_0.ConsentJsonV500
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.Constant
import com.openbankproject.commons.model.{AccountId, BankId, ViewId}
import code.api.util.{APIUtil, Consent}
import code.consent.Consents
import code.counterpartylimit.CounterpartyLimitProvider
import code.metadata.counterparties.Counterparties
import code.views.system.{AccountAccess, ViewDefinition}
import scala.concurrent.Await
import scala.concurrent.duration._
import code.api.util.ErrorMessages._
import code.api.util.ExampleValue.counterpartyNameExample
import code.api.v1_4_0.JSONFactory1_4_0.TransactionRequestAccountJsonV140
import code.api.v2_1_0.{CounterpartyIdJson, TransactionRequestBodyCounterpartyJSON, TransactionRequestBodySandBoxTanJSON}
import code.api.v3_0_0.CoreAccountsJsonV300
import code.api.v3_0_0.Http4s300.Implementations3_0_0
import code.api.v3_1_0.PostConsentChallengeJsonV310
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.api.v4_0_0.{TransactionRequestWithChargeJSON400, UsersJsonV400}
import code.api.v5_0_0.ConsentRequestResponseJson
import code.api.v5_0_0.Http4s500.Implementations5_0_0
import code.api.v5_1_0.Http4s510.Implementations5_1_0
import code.consent.ConsentStatus
import code.entitlement.Entitlement
import code.setup.PropsReset
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{AmountOfMoneyJsonV121, ErrorMessage}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import scala.language.postfixOps

class VRPConsentRequestTest extends V510ServerSetup with PropsReset{

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v5_1_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations5_1_0.createVRPConsentRequest))
  
  object ApiEndpoint2 extends Tag(nameOf(Implementations5_0_0.getConsentByConsentRequestId))
  object ApiEndpoint3 extends Tag(nameOf(Implementations5_0_0.createConsentByConsentRequestId))
  object ApiEndpoint4 extends Tag(nameOf(Implementations5_0_0.getConsentByConsentRequestId))
  object ApiEndpoint5 extends Tag(nameOf(Implementations3_0_0.corePrivateAccountsAllBanks))
  object ApiEndpoint6 extends Tag(nameOf(Implementations5_0_0.getConsentRequest))
  object ApiEndpoint7 extends Tag(nameOf(Implementations4_0_0.createTransactionRequestCounterparty))


  val validHeaderConsumerKey = List((RequestHeader.`Consumer-Key`, user1.map(_._1.key).getOrElse("SHOULD_NOT_HAPPEN")))

  val createVRPConsentRequestWithoutLoginUrl = (v5_1_0_Request / "consumer" / "vrp-consent-requests")
  val createVRPConsentRequestUrl = (v5_1_0_Request / "consumer"/ "vrp-consent-requests").POST<@(user1)
  def getConsentRequestUrl(requestId:String) = (v5_1_0_Request / "consumer"/ "consent-requests"/requestId).GET<@(user1)
  def createConsentByConsentRequestIdEmail(requestId:String) = (v5_1_0_Request / "consumer"/ "consent-requests"/requestId/"EMAIL"/"consents").POST<@(user1)
  def createConsentByConsentRequestIdImplicit(requestId:String) = (v5_1_0_Request / "consumer"/ "consent-requests"/requestId/"IMPLICIT"/"consents").POST<@(user1)
  def createConsentBySmsUrl(requestId:String) = (v5_1_0_Request / "consumer"/ "consent-requests"/requestId/"SMS"/"consents").POST<@(user1)
  def getConsentByRequestIdUrl(requestId:String) = (v5_1_0_Request / "consumer"/ "consent-requests"/requestId/"consents").GET<@(user1)

  val fromAccountJson = ConsentRequestFromAccountJson (
    bank_routing = bankRoutingJsonV121.copy(address = testBankId1.value),
    account_routing = accountRoutingJsonV121.copy(address = testAccountId0.value),
    branch_routing = branchRoutingJsonV141
  )

  val postCounterpartyLimitTestMonthly = PostCounterpartyLimitV510(
    currency = "EUR",
    max_single_amount = "10", // if I transfer 11 euros, then we trigger this guard.
    max_monthly_amount = "11", // if I transfer 10, then transfer 20, --> we trigger this guard.
    max_number_of_monthly_transactions = 2, //if I transfer 10, then transfer 2, then transfer 3 --> we can trigger this guard. 
    max_yearly_amount = "30", //
    max_number_of_yearly_transactions = 5,
    max_total_amount = "50", //
    max_number_of_transactions = 6
  )

  val postCounterpartyLimitTestYearly = PostCounterpartyLimitV510(
    currency = "EUR",
    max_single_amount = "100", 
    max_monthly_amount = "200", 
    max_number_of_monthly_transactions = 20, 
    max_yearly_amount = "11", //if I transfer 11 euros, then we trigger this guard.
    max_number_of_yearly_transactions = 2,//if I transfer 1, then transfer 2, then transfer 3 --> we can trigger this guard. 
    max_total_amount = "50", 
    max_number_of_transactions = 20
  )
  
  val postCounterpartyLimitTestTotal = PostCounterpartyLimitV510(
    currency = "EUR",
    max_single_amount = "100", 
    max_monthly_amount = "200", 
    max_number_of_monthly_transactions = 20, 
    max_yearly_amount = "100",
    max_number_of_yearly_transactions = 20,
    max_total_amount = "11",      //if I transfer 5 euros, then transfer 10  --> we can trigger this guard.
    max_number_of_transactions = 2//if I transfer 1, then transfer 2, then transfer 3 --> we can trigger this guard. 
  )
  
  val toAccountJson = ConsentRequestToAccountJson (
    counterparty_name = counterpartyNameExample.value,
    bank_routing = bankRoutingJsonV121.copy(address = testBankId1.value),
    account_routing = accountRoutingJsonV121.copy(address = testAccountId1.value),
    branch_routing = branchRoutingJsonV141,
    limit = postCounterpartyLimitTestMonthly
  )
  lazy val postVRPConsentRequestMonthlyGuardJson = SwaggerDefinitionsJSON.postVRPConsentRequestJsonV510.copy(
    from_account=fromAccountJson,
    to_account=toAccountJson.copy(limit= postCounterpartyLimitTestMonthly)
  )
  lazy val postVRPConsentRequestYearlyGuardJson = SwaggerDefinitionsJSON.postVRPConsentRequestJsonV510.copy(
    from_account=fromAccountJson,
    to_account=toAccountJson.copy(limit= postCounterpartyLimitTestYearly)
  )
  lazy val postVRPConsentRequestTotalGuardJson = SwaggerDefinitionsJSON.postVRPConsentRequestJsonV510.copy(
    from_account=fromAccountJson,
    to_account=toAccountJson.copy(limit= postCounterpartyLimitTestTotal)
  )


  Feature("Create/Get Consent Request v5.1.0") {
    Scenario("We will call the Create endpoint without a user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v5.1.0")
      val response510 = makePostRequest(createVRPConsentRequestWithoutLoginUrl, write(postVRPConsentRequestMonthlyGuardJson))
      Then("We should get a 401")
      response510.code should equal(401)
      response510.body.extractAs[ErrorMessage].message should equal (ApplicationNotIdentified)
    }

    Scenario("We will call the Create, Get and Delete endpoints with user credentials ", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, ApiEndpoint5, VersionOfApi) {
      When(s"We try $ApiEndpoint1 v5.1.0")
      val createConsentResponse = makePostRequest(createVRPConsentRequestUrl, write(postVRPConsentRequestMonthlyGuardJson))
      Then("We should get a 201")
      createConsentResponse.code should equal(201)
      val createConsentRequestResponseJson = createConsentResponse.body.extractAs[ConsentRequestResponseJson]
      val consentRequestId = createConsentRequestResponseJson.consent_request_id

      When("We try to make the GET request v5.1.0")
      val successGetRes = makeGetRequest(getConsentRequestUrl(consentRequestId))
      Then("We should get a 200")
      successGetRes.code should equal(200)
      val getConsentRequestResponseJson = successGetRes.body.extractAs[ConsentRequestResponseJson]
      getConsentRequestResponseJson.payload should not be("")

      When("We try to make the GET request v5.1.0")
      Then("We grant the role and test it again")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      val createConsentByRequestResponse = makePostRequest(createConsentByConsentRequestIdEmail(consentRequestId), write(""))
      Then("We should get a 200")
      createConsentByRequestResponse.code should equal(201)
      val consentId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].consent_id
      val consentJwt = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].jwt
      val accountAccess = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access
      accountAccess.isDefined should equal(true)
      accountAccess.get.bank_id should equal(fromAccountJson.bank_routing.address)
      accountAccess.get.account_id should equal(fromAccountJson.account_routing.address)
      accountAccess.get.view_id contains("_vrp-") shouldBe( true)
      
      setPropsValues("consumer_validation_method_for_consent"->"CONSUMER_KEY_VALUE")
      val requestWhichFails = (v5_1_0_Request / "my"/ "accounts").GET
      val responseWhichFails = makeGetRequest(requestWhichFails, List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey)
      Then("We get 401 error")
      responseWhichFails.code should equal(401)
      responseWhichFails.body.toString contains(ConsentStatusIssue) shouldBe(true)


      val answerConsentChallengeRequest = (v5_1_0_Request / "banks" / testBankId1.value / "consents" / consentId / "challenge").POST <@ (user1)
      val challenge = Consent.challengeAnswerAtTestEnvironment
      val post = PostConsentChallengeJsonV310(answer = challenge)
      val answerConsentChallengeResponse = makePostRequest(answerConsentChallengeRequest, write(post))
      Then("We should get a 201")
      answerConsentChallengeResponse.code should equal(201)

      When("We try to make the GET request v5.1.0")
      val getConsentByRequestResponse = makeGetRequest(getConsentByRequestIdUrl(consentRequestId))
      Then("We should get a 200")
      getConsentByRequestResponse.code should equal(200)
      val getConsentByRequestResponseJson = getConsentByRequestResponse.body.extractAs[ConsentJsonV500]
      getConsentByRequestResponseJson.consent_request_id.head should be(consentRequestId)
      getConsentByRequestResponseJson.status should be(ConsentStatus.ACCEPTED.toString)


      val requestGetMyAccounts = (v5_1_0_Request / "my"/ "accounts").GET
      val responseGetMyAccounts = makeGetRequest(requestGetMyAccounts, List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey)
      Then("We get 200 and proper response")
      responseGetMyAccounts.code should equal(200)
      responseGetMyAccounts.body.extractAs[CoreAccountsJsonV300].accounts.length > 0 shouldBe(true)

      Then("We can test the COUNTERPARTY payment limit")

      val consentRequestBankId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.bank_id
      val consentRequestAccountId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.account_id
      val consentRequestViewId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.view_id
      val consentRequestCounterpartyId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.helper_info.head.counterparty_ids
      
      val createTransReqRequest = (v4_0_0_Request / "banks" / consentRequestBankId / "accounts" / consentRequestAccountId /
        consentRequestViewId / "transaction-request-types" / "COUNTERPARTY" / "transaction-requests").POST
      val transactionRequestBodyCounterparty = TransactionRequestBodyCounterpartyJSON(
        to = CounterpartyIdJson(consentRequestCounterpartyId.head),
        value = AmountOfMoneyJsonV121("EUR","1"),
        description ="testing the limit",
        charge_policy = "SHARED",
        future_date = None,
        None,
      )
      val response = makePostRequest(createTransReqRequest, write(transactionRequestBodyCounterparty), List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey)
      response.code shouldBe(201)
      response.body.extractAs[TransactionRequestWithChargeJSON400].status shouldBe("COMPLETED")
    }
  

    Scenario("A VRP consent whose challenge has nowhere to go leaves no mandate behind", ApiEndpoint1, ApiEndpoint3, VersionOfApi) {
      When("the PSU converts a VRP consent request that names no email address with an EMAIL challenge")
      val createConsentResponse = makePostRequest(createVRPConsentRequestUrl, write(postVRPConsentRequestMonthlyGuardJson.copy(email = None)))
      createConsentResponse.code should equal(201)
      val consentRequestId = createConsentResponse.body.extractAs[ConsentRequestResponseJson].consent_request_id
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      def vrpViews = ViewDefinition.findAll().count(_.viewId.value.startsWith(Constant.VRP_VIEW_ID_PREFIX))
      def counterparties = { import doobie.implicits._; code.api.util.DoobieUtil.runQuery(sql"SELECT COUNT(*) FROM mappedcounterparty".query[Long].unique) }
      val (viewsBefore, counterpartiesBefore) = (vrpViews, counterparties)
      val response = makePostRequest(createConsentByConsentRequestIdEmail(consentRequestId), write(""))

      Then("the request is refused before the view, its grant, the counterparty or its limit are written")
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should include ("email")
      vrpViews should equal(viewsBefore)
      counterparties should equal(counterpartiesBefore)
    }

    Scenario("A VRP consent with too long a time to live leaves no mandate behind", ApiEndpoint1, ApiEndpoint3, VersionOfApi) {
      When("consents.max_time_to_live is lowered after a VRP consent request was created, and the PSU then converts it")
      // Creating the request checks the same limit, so only a limit lowered in between reaches this check.
      val createConsentResponse = makePostRequest(createVRPConsentRequestUrl, write(postVRPConsentRequestMonthlyGuardJson.copy(time_to_live = Some(1000L))))
      createConsentResponse.code should equal(201)
      val consentRequestId = createConsentResponse.body.extractAs[ConsentRequestResponseJson].consent_request_id
      setPropsValues("consents.max_time_to_live" -> "999")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      def vrpViews = ViewDefinition.findAll().count(_.viewId.value.startsWith(Constant.VRP_VIEW_ID_PREFIX))
      def counterparties = { import doobie.implicits._; code.api.util.DoobieUtil.runQuery(sql"SELECT COUNT(*) FROM mappedcounterparty".query[Long].unique) }
      val (viewsBefore, counterpartiesBefore) = (vrpViews, counterparties)
      val response = makePostRequest(createConsentByConsentRequestIdEmail(consentRequestId), write(""))

      Then("the request is refused before the mandate is written")
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should include (ConsentMaxTTL)
      vrpViews should equal(viewsBefore)
      counterparties should equal(counterpartiesBefore)
    }

    Scenario("A VRP consent whose SMS challenge cannot be sent is rejected and its mandate released", ApiEndpoint1, ApiEndpoint3, VersionOfApi) {
      // With an SMS provider configured this would send a real message; the scenario needs none.
      assume(APIUtil.getPropsValue("sca_phone_api_key").isEmpty, "sca_phone_api_key is set, so an SMS would be sent")
      When("the PSU converts a VRP consent request with an SMS challenge on an instance with no SMS provider")
      val createConsentResponse = makePostRequest(createVRPConsentRequestUrl, write(postVRPConsentRequestMonthlyGuardJson))
      createConsentResponse.code should equal(201)
      val consentRequestId = createConsentResponse.body.extractAs[ConsentRequestResponseJson].consent_request_id
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      def vrpViews = ViewDefinition.findAll().count(_.viewId.value.startsWith(Constant.VRP_VIEW_ID_PREFIX))
      def vrpGrants = AccountAccess.findAll().count(_.viewId.startsWith(Constant.VRP_VIEW_ID_PREFIX))
      val (viewsBefore, grantsBefore) = (vrpViews, vrpGrants)
      val response = makePostRequest(createConsentBySmsUrl(consentRequestId), write(""))

      Then("the send fails, the consent is rejected, and the view and the PSU's grant on it are released")
      response.code should equal(400)
      val getConsent = makeGetRequest(getConsentByRequestIdUrl(consentRequestId))
      getConsent.body.extractAs[ConsentJsonV500].status should equal(ConsentStatus.REJECTED.toString)
      vrpGrants should equal(grantsBefore)
      vrpViews should equal(viewsBefore)
    }

    Scenario("Revoking a VRP consent releases the mandate it created", ApiEndpoint1, ApiEndpoint3, VersionOfApi) {
      When("the PSU creates a VRP consent request and converts it")
      val createConsentResponse = makePostRequest(createVRPConsentRequestUrl, write(postVRPConsentRequestMonthlyGuardJson))
      createConsentResponse.code should equal(201)
      val consentRequestId = createConsentResponse.body.extractAs[ConsentRequestResponseJson].consent_request_id

      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      val createConsentByRequestResponse = makePostRequest(createConsentByConsentRequestIdEmail(consentRequestId), write(""))
      createConsentByRequestResponse.code should equal(201)
      val consentJson = createConsentByRequestResponse.body.extractAs[ConsentJsonV500]
      val consentId = consentJson.consent_id
      val access = consentJson.account_access.getOrElse(fail("the converted consent named no account access"))
      val bankId = BankId(access.bank_id)
      val accountId = AccountId(access.account_id)
      val viewId = ViewId(access.view_id)
      viewId.value should startWith(Constant.VRP_VIEW_ID_PREFIX)

      Then("the mandate exists: the PSU holds the view, and its counterparty has a limit")
      ViewDefinition.findCustomView(bankId.value, accountId.value, viewId.value).isDefined should be(true)
      AccountAccess.findAllByBankIdAccountIdViewId(bankId, accountId, viewId).size should be > 0
      val counterparties = Counterparties.counterparties.vend.getCounterparties(bankId, accountId, viewId).getOrElse(Nil)
      counterparties.size should be > 0
      counterparties.foreach { counterparty =>
        Await.result(CounterpartyLimitProvider.counterpartyLimit.vend.getCounterpartyLimit(
          bankId.value, accountId.value, viewId.value, counterparty.counterpartyId), 10.seconds
        ).isDefined should be(true)
      }

      When("the consent is revoked")
      Consents.consentProvider.vend.revoke(consentId).isDefined should be(true)

      Then("nothing of the mandate is left to pay with")
      // The authority the PSU held, the amount it was good for, and the view that carried it.
      AccountAccess.findAllByBankIdAccountIdViewId(bankId, accountId, viewId).size should be(0)
      counterparties.foreach { counterparty =>
        Await.result(CounterpartyLimitProvider.counterpartyLimit.vend.getCounterpartyLimit(
          bankId.value, accountId.value, viewId.value, counterparty.counterpartyId), 10.seconds
        ).isDefined should be(false)
      }
      ViewDefinition.findCustomView(bankId.value, accountId.value, viewId.value).isDefined should be(false)

      And("the PSU's own access to the account is untouched")
      AccountAccess.findAllByBankIdAccountIdViewId(bankId, accountId, ViewId(Constant.SYSTEM_OWNER_VIEW_ID)).size should be > 0
    }
    Scenario("We will call the Create (IMPLICIT), Get and Delete endpoints with user credentials ", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, ApiEndpoint5, ApiEndpoint6, VersionOfApi) {
      When(s"We try $ApiEndpoint1 v5.1.0")
      val createConsentResponse = makePostRequest(createVRPConsentRequestUrl, write(postVRPConsentRequestMonthlyGuardJson))
      Then("We should get a 201")
      createConsentResponse.code should equal(201)
      val createConsentRequestResponseJson = createConsentResponse.body.extractAs[ConsentRequestResponseJson]
      val consentRequestId = createConsentRequestResponseJson.consent_request_id

      When("We try to make the GET request v5.1.0")
      val successGetRes = makeGetRequest(getConsentRequestUrl(consentRequestId))
      Then("We should get a 200")
      successGetRes.code should equal(200)
      val getConsentRequestResponseJson = successGetRes.body.extractAs[ConsentRequestResponseJson]
      getConsentRequestResponseJson.payload should not be("")

      When("We try to make the GET request v5.1.0")
      Then("We grant the role and test it again")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      val createConsentByRequestResponse = makePostRequest(createConsentByConsentRequestIdImplicit(consentRequestId), write(""))
      Then("We should get a 200")
      createConsentByRequestResponse.code should equal(201)
      val consentId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].consent_id
      val consentJwt = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].jwt
      val accountAccess = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access
      accountAccess.isDefined should equal(true)
      accountAccess.get.bank_id should equal(fromAccountJson.bank_routing.address)
      accountAccess.get.account_id should equal(fromAccountJson.account_routing.address)
      accountAccess.get.view_id contains("_vrp-") shouldBe( true)


      setPropsValues("consumer_validation_method_for_consent"->"CONSUMER_KEY_VALUE")
      val requestWhichFails = (v5_1_0_Request / "my"/ "accounts").GET
      val responseWhichFails = makeGetRequest(requestWhichFails, List((s"Consent-JWT", consentJwt)))
      Then("We get successful response")
      responseWhichFails.code should equal(401)


      val answerConsentChallengeRequest = (v5_1_0_Request / "banks" / testBankId1.value / "consents" / consentId / "challenge").POST <@ (user1)
      val challenge = Consent.challengeAnswerAtTestEnvironment
      val post = PostConsentChallengeJsonV310(answer = challenge)
      val answerConsentChallengeResponse = makePostRequest(answerConsentChallengeRequest, write(post))
      Then("We should get a 201")
      answerConsentChallengeResponse.code should equal(201)

      When("We try to make the GET request v5.1.0")
      val getConsentByRequestResponse = makeGetRequest(getConsentByRequestIdUrl(consentRequestId))
      Then("We should get a 200")
      getConsentByRequestResponse.code should equal(200)
      val getConsentByRequestResponseJson = getConsentByRequestResponse.body.extractAs[ConsentJsonV500]
      getConsentByRequestResponseJson.consent_request_id.head should be(consentRequestId)
      getConsentByRequestResponseJson.status should be(ConsentStatus.ACCEPTED.toString)
    }

    Scenario("We will create consent properly, and test the counterparty limit - monthly guard", ApiEndpoint1, ApiEndpoint3, ApiEndpoint7, VersionOfApi) {
      When(s"We try $ApiEndpoint1 v5.1.0")
      val createConsentResponse = makePostRequest(createVRPConsentRequestUrl, write(postVRPConsentRequestMonthlyGuardJson))
      Then("We should get a 201")
      createConsentResponse.code should equal(201)
      val createConsentRequestResponseJson = createConsentResponse.body.extractAs[ConsentRequestResponseJson]
      val consentRequestId = createConsentRequestResponseJson.consent_request_id

      When("We try to make the GET request v5.1.0")
      val successGetRes = makeGetRequest(getConsentRequestUrl(consentRequestId))
      Then("We should get a 200")
      successGetRes.code should equal(200)
      val getConsentRequestResponseJson = successGetRes.body.extractAs[ConsentRequestResponseJson]
      getConsentRequestResponseJson.payload should not be("")

      When("We try to make the GET request v5.1.0")
      Then("We grant the role and test it again")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      val createConsentByRequestResponse = makePostRequest(createConsentByConsentRequestIdEmail(consentRequestId), write(""))
      Then("We should get a 200")
      createConsentByRequestResponse.code should equal(201)
      val consentId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].consent_id
      val consentJwt = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].jwt
      val accountAccess = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access
      accountAccess.isDefined should equal(true)
      accountAccess.get.bank_id should equal(fromAccountJson.bank_routing.address)
      accountAccess.get.account_id should equal(fromAccountJson.account_routing.address)
      accountAccess.get.view_id contains("_vrp-") shouldBe( true)

      val answerConsentChallengeRequest = (v5_1_0_Request / "banks" / testBankId1.value / "consents" / consentId / "challenge").POST <@ (user1)
      val challenge = Consent.challengeAnswerAtTestEnvironment
      val post = PostConsentChallengeJsonV310(answer = challenge)
      val answerConsentChallengeResponse = makePostRequest(answerConsentChallengeRequest, write(post))
      Then("We should get a 201")
      answerConsentChallengeResponse.code should equal(201)
      
      Then("We can test the COUNTERPARTY payment limit")

      val consentRequestBankId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.bank_id
      val consentRequestAccountId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.account_id
      val consentRequestViewId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.view_id
      val consentRequestCounterpartyId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.helper_info.head.counterparty_ids

      val createTransReqRequest = (v4_0_0_Request / "banks" / consentRequestBankId / "accounts" / consentRequestAccountId /
        consentRequestViewId / "transaction-request-types" / "COUNTERPARTY" / "transaction-requests").POST
      val transactionRequestBodyCounterparty = TransactionRequestBodyCounterpartyJSON(
        to = CounterpartyIdJson(consentRequestCounterpartyId.head),
        value = AmountOfMoneyJsonV121("EUR","11"),
        description ="testing the limit",
        charge_policy = "SHARED",
        future_date = None,
        None,
      )
      setPropsValues("consumer_validation_method_for_consent"->"CONSUMER_KEY_VALUE")
      val response = makePostRequest(createTransReqRequest, write(transactionRequestBodyCounterparty), List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey)
      response.code shouldBe(400)
      response.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response.body.extractAs[ErrorMessage].message contains("max_single_amount") shouldBe(true)
      
      //("we try the max_monthly_amount limit (11 euros) . now we transfer 9 euro first. then 9 euros, we will get the error")
      val response1 = makePostRequest(
        createTransReqRequest, 
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","3"))), 
        List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey
      )
      response1.code shouldBe(201)
      val response2 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","9"))),
        List((s"Consent-JWT", consentJwt) ) ::: validHeaderConsumerKey
      )

      response2.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response2.body.extractAs[ErrorMessage].message contains("max_monthly_amount") shouldBe(true)
      
      //("we try the max_number_of_monthly_transactions limit (2 times), we try the 3rd request, we will get the error. response2 failed, so does not count in database.")
      val response3 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","2"))),
        List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey
      )
      response3.code shouldBe(201)
      
      val response4 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","2"))),
        List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey
      )
      response4.code shouldBe(400)

      response4.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response4.body.extractAs[ErrorMessage].message contains("max_number_of_monthly_transactions") shouldBe(true)

    }

    Scenario("A VRP consent pays only its beneficiary, within its limit, whatever the payment type", ApiEndpoint1, ApiEndpoint3, ApiEndpoint7, VersionOfApi) {
      val createConsentResponse = makePostRequest(createVRPConsentRequestUrl, write(postVRPConsentRequestMonthlyGuardJson))
      createConsentResponse.code should equal(201)
      val consentRequestId = createConsentResponse.body.extractAs[ConsentRequestResponseJson].consent_request_id
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      val createConsentByRequestResponse = makePostRequest(createConsentByConsentRequestIdEmail(consentRequestId), write(""))
      createConsentByRequestResponse.code should equal(201)
      val consent = createConsentByRequestResponse.body.extractAs[ConsentJsonV500]
      val answerConsentChallengeRequest = (v5_1_0_Request / "banks" / testBankId1.value / "consents" / consent.consent_id / "challenge").POST <@ (user1)
      makePostRequest(answerConsentChallengeRequest, write(PostConsentChallengeJsonV310(answer = Consent.challengeAnswerAtTestEnvironment))).code should equal(201)
      setPropsValues("consumer_validation_method_for_consent"->"CONSUMER_KEY_VALUE")
      val headers = List((s"Consent-JWT", consent.jwt)) ::: validHeaderConsumerKey
      val access = consent.account_access.get
      def transactionRequestUrl(transactionRequestType: String) = (v4_0_0_Request / "banks" / access.bank_id / "accounts" / access.account_id /
        access.view_id / "transaction-request-types" / transactionRequestType / "transaction-requests").POST
      def accountBody(toAccountId: String, amount: String) = TransactionRequestBodySandBoxTanJSON(
        to = TransactionRequestAccountJsonV140(testBankId1.value, toAccountId),
        value = AmountOfMoneyJsonV121("EUR", amount),
        description = "paying by account")

      When("the consent pays an account that is not its beneficiary")
      val toOtherAccount = makePostRequest(transactionRequestUrl("ACCOUNT"), write(accountBody(testAccountId0.value, "1")), headers)
      Then("it is refused with 403")
      toOtherAccount.code should equal(403)
      toOtherAccount.body.extractAs[ErrorMessage].message should startWith(InsufficientAuthorisationToCreateTransactionRequest)

      When("the consent pays its beneficiary's account more than the limit allows")
      val overTheLimit = makePostRequest(transactionRequestUrl("ACCOUNT"), write(accountBody(testAccountId1.value, "11")), headers)
      Then("the beneficiary's limit refuses it")
      overTheLimit.code should equal(400)
      overTheLimit.body.extractAs[ErrorMessage].message should include(CounterpartyLimitValidationError)
      overTheLimit.body.extractAs[ErrorMessage].message should include("max_single_amount")

      When("the consent pays its beneficiary's account within the limit")
      Then("it is created")
      makePostRequest(transactionRequestUrl("ACCOUNT"), write(accountBody(testAccountId1.value, "3")), headers).code should equal(201)

      When("the consent uses a payment type that does not name a beneficiary")
      val refund = makePostRequest(transactionRequestUrl("REFUND"), write(accountBody(testAccountId1.value, "1")), headers)
      Then("it is refused with 403")
      refund.code should equal(403)
      refund.body.extractAs[ErrorMessage].message should startWith(InsufficientAuthorisationToCreateTransactionRequest)
    }

    Scenario("We will create consent properly, and test the counterparty limit - yearly guard", ApiEndpoint1, ApiEndpoint3, ApiEndpoint7, VersionOfApi) {
      When(s"We try $ApiEndpoint1 v5.1.0")
      val createConsentResponse = makePostRequest(createVRPConsentRequestUrl, write(postVRPConsentRequestYearlyGuardJson))
      Then("We should get a 201")
      createConsentResponse.code should equal(201)
      val createConsentRequestResponseJson = createConsentResponse.body.extractAs[ConsentRequestResponseJson]
      val consentRequestId = createConsentRequestResponseJson.consent_request_id

      When("We try to make the GET request v5.1.0")
      val successGetRes = makeGetRequest(getConsentRequestUrl(consentRequestId))
      Then("We should get a 200")
      successGetRes.code should equal(200)
      val getConsentRequestResponseJson = successGetRes.body.extractAs[ConsentRequestResponseJson]
      getConsentRequestResponseJson.payload should not be("")

      When("We try to make the GET request v5.1.0")
      Then("We grant the role and test it again")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      val createConsentByRequestResponse = makePostRequest(createConsentByConsentRequestIdEmail(consentRequestId), write(""))
      Then("We should get a 200")
      createConsentByRequestResponse.code should equal(201)
      val consentId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].consent_id
      val consentJwt = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].jwt
      val accountAccess = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access
      accountAccess.isDefined should equal(true)
      accountAccess.get.bank_id should equal(fromAccountJson.bank_routing.address)
      accountAccess.get.account_id should equal(fromAccountJson.account_routing.address)
      accountAccess.get.view_id contains("_vrp-") shouldBe( true)

      val answerConsentChallengeRequest = (v5_1_0_Request / "banks" / testBankId1.value / "consents" / consentId / "challenge").POST <@ (user1)
      val challenge = Consent.challengeAnswerAtTestEnvironment
      val post = PostConsentChallengeJsonV310(answer = challenge)
      val answerConsentChallengeResponse = makePostRequest(answerConsentChallengeRequest, write(post))
      Then("We should get a 201")
      answerConsentChallengeResponse.code should equal(201)

      Then("We can test the COUNTERPARTY payment limit")

      val consentRequestBankId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.bank_id
      val consentRequestAccountId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.account_id
      val consentRequestViewId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.view_id
      val consentRequestCounterpartyId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.helper_info.head.counterparty_ids

      val createTransReqRequest = (v4_0_0_Request / "banks" / consentRequestBankId / "accounts" / consentRequestAccountId /
        consentRequestViewId / "transaction-request-types" / "COUNTERPARTY" / "transaction-requests").POST
      val transactionRequestBodyCounterparty = TransactionRequestBodyCounterpartyJSON(
        to = CounterpartyIdJson(consentRequestCounterpartyId.head),
        value = AmountOfMoneyJsonV121("EUR","11"),
        description ="testing the limit",
        charge_policy = "SHARED",
        future_date = None,
        None,
      )
      setPropsValues("consumer_validation_method_for_consent"->"CONSUMER_KEY_VALUE")
      val response1 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","3"))),
        List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey
      )
      response1.code shouldBe(201)
      val response2 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","9"))),
       List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey
      )
      response2.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response2.body.extractAs[ErrorMessage].message contains("max_yearly_amount") shouldBe(true)

      //("we try the max_number_of_monthly_transactions limit (2 times), we try the 3rd request, we will get the error. response2 failed, so does not count in database.")
      val response3 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","2"))),
        List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey
      )
      response3.code shouldBe(201)

      val response4 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","2"))),
        List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey
      )
      response4.code shouldBe(400)

      response4.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response4.body.extractAs[ErrorMessage].message contains("max_number_of_yearly_transactions") shouldBe(true)

    }

    Scenario("We will create consent properly, and test the counterparty limit - total guard", ApiEndpoint1, ApiEndpoint3, ApiEndpoint7, VersionOfApi) {
      When(s"We try $ApiEndpoint1 v5.1.0")
      val createConsentResponse = makePostRequest(createVRPConsentRequestUrl, write(postVRPConsentRequestTotalGuardJson))
      Then("We should get a 201")
      createConsentResponse.code should equal(201)
      val createConsentRequestResponseJson = createConsentResponse.body.extractAs[ConsentRequestResponseJson]
      val consentRequestId = createConsentRequestResponseJson.consent_request_id

      When("We try to make the GET request v5.1.0")
      val successGetRes = makeGetRequest(getConsentRequestUrl(consentRequestId))
      Then("We should get a 200")
      successGetRes.code should equal(200)
      val getConsentRequestResponseJson = successGetRes.body.extractAs[ConsentRequestResponseJson]
      getConsentRequestResponseJson.payload should not be("")

      When("We try to make the GET request v5.1.0")
      Then("We grant the role and test it again")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      val createConsentByRequestResponse = makePostRequest(createConsentByConsentRequestIdEmail(consentRequestId), write(""))
      Then("We should get a 200")
      createConsentByRequestResponse.code should equal(201)
      val consentId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].consent_id
      val consentJwt = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].jwt
      val accountAccess = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access
      accountAccess.isDefined should equal(true)
      accountAccess.get.bank_id should equal(fromAccountJson.bank_routing.address)
      accountAccess.get.account_id should equal(fromAccountJson.account_routing.address)
      accountAccess.get.view_id contains("_vrp-") shouldBe( true)

      val answerConsentChallengeRequest = (v5_1_0_Request / "banks" / testBankId1.value / "consents" / consentId / "challenge").POST <@ (user1)
      val challenge = Consent.challengeAnswerAtTestEnvironment
      val post = PostConsentChallengeJsonV310(answer = challenge)
      val answerConsentChallengeResponse = makePostRequest(answerConsentChallengeRequest, write(post))
      Then("We should get a 201")
      answerConsentChallengeResponse.code should equal(201)

      Then("We can test the COUNTERPARTY payment limit")

      val consentRequestBankId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.bank_id
      val consentRequestAccountId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.account_id
      val consentRequestViewId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.view_id
      val consentRequestCounterpartyId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].account_access.get.helper_info.head.counterparty_ids

      val createTransReqRequest = (v4_0_0_Request / "banks" / consentRequestBankId / "accounts" / consentRequestAccountId /
        consentRequestViewId / "transaction-request-types" / "COUNTERPARTY" / "transaction-requests").POST
      val transactionRequestBodyCounterparty = TransactionRequestBodyCounterpartyJSON(
        to = CounterpartyIdJson(consentRequestCounterpartyId.head),
        value = AmountOfMoneyJsonV121("EUR","11"),
        description ="testing the limit",
        charge_policy = "SHARED",
        future_date = None,
        None
      )
      setPropsValues("consumer_validation_method_for_consent"->"CONSUMER_KEY_VALUE")
      //("we try the max_monthly_amount limit (11 euros) . now we transfer 9 euro first. then 9 euros, we will get the error")
      val response1 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","3"))),
        List( (s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey
      )
      response1.code shouldBe(201)
      val response2 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","9"))),
        List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey
      )

      response2.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response2.body.extractAs[ErrorMessage].message contains("max_total_amount") shouldBe(true)

      //("we try the max_number_of_monthly_transactions limit (2 times), we try the 3rd request, we will get the error. response2 failed, so does not count in database.")
      val response3 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","2"))),
        List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey
      )
      response3.code shouldBe(201)

      val response4 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","2"))),
        List((s"Consent-JWT", consentJwt)) ::: validHeaderConsumerKey
      )
      response4.code shouldBe(400)

      response4.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response4.body.extractAs[ErrorMessage].message contains("max_number_of_transactions") shouldBe(true)

    }

    
  }

}

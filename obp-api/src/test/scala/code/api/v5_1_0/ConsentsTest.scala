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
import code.api.{Constant, RequestHeader}
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{ConsentAccessAccountsJson, ConsentAccessJson}
import code.bankconnectors.DoobieBankAccountRoutingQueries
import com.openbankproject.commons.model.enums.AccountRoutingScheme
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.{Consent, ConsentView}
import code.api.util.ErrorMessages._
import code.api.v3_1_0.{ConsentJsonV310, PostConsentBodyCommonJson, PostConsentChallengeJsonV310,PostConsentEntitlementJsonV310}
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.api.v4_0_0.{PutConsentStatusJsonV400, PutConsentUserJsonV400, UsersJsonV400}
import code.api.v5_0_0.Http4s500.Implementations5_0_0
import code.api.v5_0_0.{AccountAccessV500, ConsentJsonV500, ConsentRequestResponseJson}
import code.api.v5_1_0.Http4s510.Implementations5_1_0
import code.consent.{ConsentStatus, Consents}
import code.entitlement.Entitlement
import code.setup.PropsReset
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{AccountRoutingJsonV121, ErrorMessage}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import scala.language.postfixOps

class ConsentsTest extends V510ServerSetup with PropsReset{

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v5_1_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations5_0_0.createConsentRequest))
  object ApiEndpoint2 extends Tag(nameOf(Implementations5_0_0.getConsentByConsentRequestId))
  object ApiEndpoint3 extends Tag(nameOf(Implementations5_0_0.createConsentByConsentRequestId))
  object ApiEndpoint4 extends Tag(nameOf(Implementations5_0_0.getConsentByConsentRequestId))
  object ApiEndpoint5 extends Tag(nameOf(Implementations4_0_0.getUsers))
  object ApiEndpoint6 extends Tag(nameOf(Implementations5_1_0.revokeConsentAtBank))
  object ApiEndpoint7 extends Tag(nameOf(Implementations5_1_0.getConsentByConsentId))
  object ApiEndpoint8 extends Tag(nameOf(Implementations5_1_0.getMyConsentsByBank))
  object getMyConsents extends Tag(nameOf(Implementations5_1_0.getMyConsents))
  object ApiEndpoint9 extends Tag(nameOf(Implementations5_1_0.getConsentsAtBank))
  object GetConsents extends Tag(nameOf(Implementations5_1_0.getConsents))
  object UpdateConsentStatusByConsent extends Tag(nameOf(Implementations5_1_0.updateConsentStatusByConsent))
  object UpdateConsentAccountAccessByConsentId extends Tag(nameOf(Implementations5_1_0.updateConsentAccountAccessByConsentId))
  object UpdateConsentUserIdByConsentId extends Tag(nameOf(Implementations5_1_0.updateConsentUserIdByConsentId))
  object revokeMyConsent extends Tag(nameOf(Implementations5_1_0.revokeMyConsent))

  lazy val entitlements = List(PostConsentEntitlementJsonV310("", CanGetAnyUser.toString()))
  lazy val bankId = testBankId1.value
  lazy val accountAccess = List(AccountAccessV500(
    account_routing = AccountRoutingJsonV121(
      scheme = "AccountId",
      address = testAccountId1.value), Constant.SYSTEM_OWNER_VIEW_ID))
  lazy val postConsentRequestJsonV310 = SwaggerDefinitionsJSON.postConsentRequestJsonV500
    .copy(entitlements=Some(entitlements))
    .copy(consumer_id=Some(testConsumer.consumerId))
    .copy(bank_id=Some(bankId))
    .copy(account_access=accountAccess)

  lazy val consentStatus = PutConsentStatusJsonV400(status = "AUTHORISED")

  val validHeaderConsumerKey = List((RequestHeader.`Consumer-Key`, user1.map(_._1.key).getOrElse("SHOULD_NOT_HAPPEN")))

  val createConsentRequestWithoutLoginUrl = (v5_1_0_Request / "consumer" / "consent-requests")
  val createConsentRequestUrl = (v5_1_0_Request / "consumer"/ "consent-requests").POST<@(user1)
  def getConsentRequestUrl(requestId:String) = (v5_1_0_Request / "consumer"/ "consent-requests"/requestId).GET<@(user1)
  def createConsentByConsentRequestIdEmail(requestId:String) = (v5_1_0_Request / "consumer"/ "consent-requests"/requestId/"EMAIL"/"consents").POST<@(user1)
  def getConsentByRequestIdUrl(requestId:String) = (v5_1_0_Request / "consumer"/ "consent-requests"/requestId/"consents").GET<@(user1)
  def getConsentByIdUrl(requestId:String) = (v5_1_0_Request / "consumer" / "current" / "consents" / requestId ).GET<@(user1)
  def revokeConsentUrl(consentId: String) = (v5_1_0_Request / "banks" / bankId / "consents" / consentId).DELETE
  def getMyConsentAtBank(consentId: String) = (v5_1_0_Request / "banks" / bankId / "my" / "consents").GET
  def getMyConsent(consentId: String) = (v5_1_0_Request / "my" / "consents").GET
  def getConsentsAtBAnk(consentId: String) = (v5_1_0_Request / "management"/ "consents" / "banks" / bankId).GET
  def getConsents(consentId: String) = (v5_1_0_Request / "management"/ "consents").GET
  def updateConsentStatusByConsent(consentId: String) = (v5_1_0_Request / "management" / "banks" / bankId / "consents" / consentId).PUT
  def updateConsentPayloadByConsent(consentId: String) = (v5_1_0_Request / "management" / "banks" / bankId / "consents" / consentId / "account-access").PUT
  def updateConsentUserByConsent(consentId: String) = (v5_1_0_Request / "management" / "banks" / bankId / "consents" / consentId / "created-by-user").PUT
  def revokeMyConsentUrl(consentId: String) = (v5_1_0_Request / "my" / "consents" / consentId ).DELETE

  // stores a consent of user2 with these views and roles, returns its reference id
  private def createConsentOfUser2(views: List[ConsentView], roles: List[PostConsentEntitlementJsonV310]): String =
    storeConsentOfUser2(views, roles).consentReferenceId

  private def storeConsentOfUser2(views: List[ConsentView], roles: List[PostConsentEntitlementJsonV310]) = {
    val consumerId = testConsumer.consumerId
    val consent = Consents.consentProvider.vend.createObpConsent(resourceUser2, "12345678", None, Some(testConsumer))
      .openOrThrowException("consent")
    val body = PostConsentBodyCommonJson(false, None, Nil, roles, Some(consumerId), None, None, None)
    val jwt = Consent.createConsentJWT(resourceUser2, body, consent.secret, consent.consentId, Some(consumerId), None, 3600, None, Some(views))
    Consents.consentProvider.vend.setJsonWebToken(consent.consentId, jwt).openOrThrowException("consent with JWT")
  }

  // stores a Berlin Group consent of user2 with these views, not yet authorised
  private def storeBerlinGroupConsentOfUser2(views: List[ConsentView]) = {
    val consumerId = testConsumer.consumerId
    val validUntil = new java.util.Date(System.currentTimeMillis() + 3600 * 1000L)
    val consent = Consents.consentProvider.vend.createBerlinGroupConsent(Some(resourceUser2), Some(testConsumer),
      recurringIndicator = true, validUntil, frequencyPerDay = 4, combinedServiceIndicator = false,
      apiStandard = Some(Consent.ConsentStandardBG), apiVersion = None).openOrThrowException("consent")
    val body = PostConsentBodyCommonJson(false, None, Nil, Nil, Some(consumerId), None, None, None)
    val jwt = Consent.createConsentJWT(resourceUser2, body, consent.secret, consent.consentId, Some(consumerId), None, 3600, None, Some(views))
    Consents.consentProvider.vend.setJsonWebToken(consent.consentId, jwt).openOrThrowException("consent with JWT")
  }

  // the consent with no user, as one that no user has claimed yet
  private def withoutUser(consentId: String): String = {
    code.consent.MappedConsent.setUserIdAndLastActionDate(consentId, null, new java.util.Date())
      .openOrThrowException("consent without a user")
    consentId
  }

  // an IBAN of a test account at the given bank, or at any other bank
  private def ibanAt(atBank: Boolean): String =
    DoobieBankAccountRoutingQueries.findAllByScheme(AccountRoutingScheme.IBAN.toString)
      .find(r => (r.bankId.value == bankId) == atBank)
      .map(_.accountRouting.address).getOrElse(throw new IllegalStateException("no test account with an IBAN"))

  private def accountAccessBody(iban: String) = write(PutConsentPayloadJsonV510(
    ConsentAccessJson(accounts = Some(List(ConsentAccessAccountsJson(Some(iban), None, None, None, None, None))))))

  private lazy val viewAtThisBank = ConsentView(bankId, testAccountId1.value, Constant.SYSTEM_OWNER_VIEW_ID, None)
  private lazy val viewAtOtherBank = viewAtThisBank.copy(bank_id = testBankId2.value)

  Feature(s"test $ApiEndpoint6 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint6, VersionOfApi) {
      When(s"We make a request $ApiEndpoint6")
      val response510 = makeDeleteRequest(revokeConsentUrl("whatever"))
      Then("We should get a 401")
      response510.code should equal(401)
      response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint6 version $VersionOfApi - Authorized access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint6, VersionOfApi) {
      When(s"We make a request $ApiEndpoint1")
      val response510 = makeDeleteRequest(revokeConsentUrl("whatever")<@(user1))
      Then("We should get a 403")
      response510.code should equal(403)
      response510.body.extractAs[ErrorMessage].message contains (UserHasMissingRoles + CanRevokeConsentAtBank) should be (true)
    }
  }

  Feature(s"test $ApiEndpoint8 version $VersionOfApi - Unauthenticated access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint8, VersionOfApi) {
      When(s"We make a request $ApiEndpoint8")
      val response510 = makeGetRequest(getMyConsentAtBank("whatever"))
      Then("We should get a 401")
      response510.code should equal(401)
      response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint8 version $VersionOfApi - Authenticated access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint8, VersionOfApi) {
      When(s"We make a request $ApiEndpoint1")
      val response510 = makeGetRequest(getMyConsentAtBank("whatever")<@(user1))
      Then("We should get a 200")
      response510.code should equal(200)
    }
  }

  Feature(s"test $getMyConsents version $VersionOfApi - Unauthenticated access") {
    Scenario("We will call the endpoint without user credentials", getMyConsents, VersionOfApi) {
      When(s"We make a request $getMyConsents")
      val response510 = makeGetRequest(getMyConsent("whatever"))
      Then("We should get a 401")
      response510.code should equal(401)
      response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $getMyConsents version $VersionOfApi - Authenticated access") {
    Scenario("We will call the endpoint with user credentials", getMyConsents, VersionOfApi) {
      When(s"We make a request $ApiEndpoint1")
      val response510 = makeGetRequest(getMyConsent("whatever")<@(user1))
      Then("We should get a 200")
      response510.code should equal(200)
    }
  }


  Feature(s"test $ApiEndpoint9 version $VersionOfApi - Unauthenticated access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint9, VersionOfApi) {
      When(s"We make a request $ApiEndpoint9")
      val response510 = makeGetRequest(getConsentsAtBAnk("whatever"))
      Then("We should get a 401")
      response510.code should equal(401)
      response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint9 version $VersionOfApi - Authenticated access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint9, VersionOfApi) {
      When(s"We make a request $ApiEndpoint1")
      val response510 = makeGetRequest(getConsentsAtBAnk("whatever") <@ (user1))
      Then("We should get a 403")
      response510.code should equal(403)
      response510.body.extractAs[ErrorMessage].message contains (UserHasMissingRoles + s"$CanGetConsentsAtOneBank or $CanGetConsentsAtAnyBank") should be(true)
    }
  }

  Feature(s"test $ApiEndpoint9 version $VersionOfApi - Authenticated access with Role $CanGetConsentsAtOneBank") {
    Scenario("We get only the consents with a view or a role at the bank in the path", ApiEndpoint9, VersionOfApi) {
      val otherBankId = testBankId2.value
      val roleAtBank = PostConsentEntitlementJsonV310(bankId, CanCreateCustomer.toString)
      val roleAtOtherBank = PostConsentEntitlementJsonV310(otherBankId, CanCreateCustomer.toString)
      val systemRole = PostConsentEntitlementJsonV310("", CanGetAnyUser.toString)
      List(roleAtBank, roleAtOtherBank, systemRole).foreach { role =>
        Entitlement.entitlement.vend.addEntitlement(role.bank_id, resourceUser2.userId, role.role_name)
      }
      val viewAtBank = ConsentView(bankId, testAccountId1.value, Constant.SYSTEM_OWNER_VIEW_ID, None)
      val viewAtOtherBank = viewAtBank.copy(bank_id = otherBankId)

      Given("Consents of user2 at the bank, at another bank, and at no bank")
      val withView = createConsentOfUser2(List(viewAtBank), Nil)
      val withRole = createConsentOfUser2(Nil, List(roleAtBank))
      val otherBankView = createConsentOfUser2(List(viewAtOtherBank), Nil)
      val otherBankRole = createConsentOfUser2(Nil, List(roleAtOtherBank))
      val otherBankViewAndSystemRole = createConsentOfUser2(List(viewAtOtherBank), List(systemRole))
      val onlySystemRole = createConsentOfUser2(Nil, List(systemRole))
      val noViewsOrRoles = createConsentOfUser2(Nil, Nil)

      When(s"user1 makes a request $ApiEndpoint9 with the role at the bank only")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetConsentsAtOneBank.toString)
      val response510 = makeGetRequest(getConsentsAtBAnk("whatever") <@ (user1))
      Then("We should get a 200")
      response510.code should equal(200)
      val found = (response510.body \ "consents").children.map(i => (i \ "consent_reference_id").extractAs[String])
      And("The consents at the bank are in the list")
      found should contain allOf (withView, withRole)
      And("The other consents are not")
      found should contain noneOf (otherBankView, otherBankRole, otherBankViewAndSystemRole, onlySystemRole, noViewsOrRoles)

      When("user1 also names the other bank in the query")
      val responseOtherBank = makeGetRequest((getConsentsAtBAnk("whatever") <<? List(("bank_id", otherBankId))) <@ (user1))
      Then("No consent of the other bank is returned")
      responseOtherBank.code should equal(200)
      (responseOtherBank.body \ "consents").children should be(Nil)

      When("user1 asks for the other bank, where the role is not held")
      val responseNoRole = makeGetRequest((v5_1_0_Request / "management" / "consents" / "banks" / otherBankId).GET <@ (user1))
      Then("We should get a 403")
      responseNoRole.code should equal(403)
      responseNoRole.body.extractAs[ErrorMessage].message should include(UserHasMissingRoles + s"$CanGetConsentsAtOneBank or $CanGetConsentsAtAnyBank")
    }
  }

  Feature(s"test $GetConsents version $VersionOfApi - Unauthenticated access") {
    Scenario("We will call the endpoint without user credentials", GetConsents, VersionOfApi) {
      When(s"We make a request $GetConsents")
      val response510 = makeGetRequest(getConsents("whatever"))
      Then("We should get a 401")
      response510.code should equal(401)
      response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $GetConsents version $VersionOfApi - Authenticated access") {
    Scenario("We will call the endpoint with user credentials", GetConsents, VersionOfApi) {
      When(s"We make a request $ApiEndpoint1")
      val response510 = makeGetRequest(getConsents("whatever") <@ (user1))
      Then("We should get a 403")
      response510.code should equal(403)
      response510.body.extractAs[ErrorMessage].message contains (UserHasMissingRoles + s"$CanGetConsentsAtAnyBank") should be(true)
    }
  }
  Feature(s"test $GetConsents version $VersionOfApi - Authenticated access with proper entitlement") {
    Scenario("We will call the endpoint with user credentials", GetConsents, VersionOfApi) {
      When(s"We make a request $ApiEndpoint1")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetConsentsAtAnyBank.toString)
      val response510 = makeGetRequest(getConsents("whatever") <@ (user1))
      Then("We should get a 200")
      response510.code should equal(200)
    }
  }


  Feature(s"test $UpdateConsentStatusByConsent version $VersionOfApi - Unauthenticated access") {
    Scenario("We will call the endpoint without user credentials", UpdateConsentStatusByConsent, VersionOfApi) {
      When(s"We make a request $UpdateConsentStatusByConsent")
      val response510 = makePutRequest(updateConsentStatusByConsent("whatever"), write(consentStatus))
      Then("We should get a 401")
      response510.code should equal(401)
      response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }

  Feature(s"test $revokeMyConsent version $VersionOfApi- Unauthenticated access") {
    Scenario("We will call the endpoint with user credentials", revokeMyConsent, VersionOfApi) {
      When(s"We make a request $revokeMyConsent")
      val response510 = makeDeleteRequest(revokeMyConsentUrl("xxxx"))
      Then("We should get a 401")
      response510.code should equal(401)
      response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  
  Feature(s"test $UpdateConsentStatusByConsent version $VersionOfApi - Authenticated access") {
    Scenario("We will call the endpoint with user credentials", UpdateConsentStatusByConsent, VersionOfApi) {
      When(s"We make a request $UpdateConsentStatusByConsent")
      val response510 = makePutRequest(updateConsentStatusByConsent("whatever") <@ user1, write(consentStatus))
      Then("We should get a 403")
      response510.code should equal(403)
      response510.body.extractAs[ErrorMessage].message contains (UserHasMissingRoles + s"$CanUpdateConsentStatusAtOneBank or $CanUpdateConsentStatusAtAnyBank") should be(true)
    }
  }
  Feature(s"test $UpdateConsentStatusByConsent version $VersionOfApi - Authenticated access with Role $CanUpdateConsentStatusAtAnyBank") {
    Scenario("We will call the endpoint with user credentials", UpdateConsentStatusByConsent, VersionOfApi) {
      When(s"We make a request $UpdateConsentStatusByConsent")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanUpdateConsentStatusAtAnyBank.toString)
      val response510 = makePutRequest(updateConsentStatusByConsent("whatever") <@ user1, write(consentStatus))
      Then("We should get a 404")
      response510.code should equal(404)
      response510.body.extractAs[ErrorMessage].message should startWith(ConsentNotFound)
    }
  }


  Feature(s"test $UpdateConsentAccountAccessByConsentId version $VersionOfApi - Unauthenticated access") {
    Scenario("We will call the endpoint without user credentials", UpdateConsentAccountAccessByConsentId, VersionOfApi) {
      When(s"We make a request $UpdateConsentAccountAccessByConsentId")
      val response510 = makePutRequest(updateConsentPayloadByConsent("whatever"), write(consentStatus))
      Then("We should get a 401")
      response510.code should equal(401)
      response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $UpdateConsentAccountAccessByConsentId version $VersionOfApi - Authenticated access") {
    Scenario("We will call the endpoint with user credentials", UpdateConsentAccountAccessByConsentId, VersionOfApi) {
      When(s"We make a request $UpdateConsentAccountAccessByConsentId")
      val response510 = makePutRequest(updateConsentPayloadByConsent("whatever") <@ user1, write(consentStatus))
      Then("We should get a 403")
      response510.code should equal(403)
      response510.body.extractAs[ErrorMessage].message contains (UserHasMissingRoles + s"$CanUpdateConsentAccountAccessAtOneBank or $CanUpdateConsentAccountAccessAtAnyBank") should be(true)
    }
  }
  Feature(s"test $UpdateConsentAccountAccessByConsentId version $VersionOfApi - Authenticated access with Role $CanUpdateConsentStatusAtAnyBank") {
    Scenario("We will call the endpoint with user credentials", UpdateConsentAccountAccessByConsentId, VersionOfApi) {
      When(s"We make a request $UpdateConsentAccountAccessByConsentId")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanUpdateConsentAccountAccessAtAnyBank.toString)
      val response510 = makePutRequest(updateConsentPayloadByConsent("whatever") <@ user1, write(consentStatus))
      Then("We should get a 404")
      response510.code should equal(404)
      response510.body.extractAs[ErrorMessage].message should startWith(ConsentNotFound)
    }
  }
  Feature(s"test $UpdateConsentStatusByConsent version $VersionOfApi - only consents at the bank in the path") {
    Scenario("A Role holder at one bank cannot change a consent of another bank", UpdateConsentStatusByConsent, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanUpdateConsentStatusAtOneBank.toString)
      val otherBankConsent = storeConsentOfUser2(List(viewAtOtherBank), Nil).consentId
      val thisBankConsent = storeConsentOfUser2(List(viewAtThisBank), Nil).consentId

      When("user1 updates a consent with views only at another bank")
      val refused = makePutRequest(updateConsentStatusByConsent(otherBankConsent) <@ user1, write(consentStatus))
      Then("We should get a 404")
      refused.code should equal(404)
      refused.body.extractAs[ErrorMessage].message should startWith(ConsentNotFound)
      Consents.consentProvider.vend.getConsentByConsentId(otherBankConsent).openOrThrowException("consent")
        .status should not equal (ConsentStatus.AUTHORISED.toString)

      When("user1 updates a consent with a view at the bank")
      val accepted = makePutRequest(updateConsentStatusByConsent(thisBankConsent) <@ user1, write(consentStatus))
      Then("We should get a 200")
      accepted.code should equal(200)
    }
  }
  Feature(s"test $UpdateConsentAccountAccessByConsentId version $VersionOfApi - only consents and accounts at the bank in the path") {
    Scenario("A Role holder at one bank cannot widen a consent to another bank", UpdateConsentAccountAccessByConsentId, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanUpdateConsentAccountAccessAtOneBank.toString)
      val otherBankConsent = storeBerlinGroupConsentOfUser2(List(viewAtOtherBank))
      val thisBankConsent = storeBerlinGroupConsentOfUser2(List(viewAtThisBank))

      When("user1 updates a consent with views only at another bank")
      val refused = makePutRequest(updateConsentPayloadByConsent(otherBankConsent.consentId) <@ user1, accountAccessBody(ibanAt(atBank = true)))
      Then("We should get a 404")
      refused.code should equal(404)
      refused.body.extractAs[ErrorMessage].message should startWith(ConsentNotFound)

      When("user1 names an account at another bank")
      val otherBankAccount = makePutRequest(updateConsentPayloadByConsent(thisBankConsent.consentId) <@ user1, accountAccessBody(ibanAt(atBank = false)))
      Then("We should get a 404 and the consent is unchanged")
      otherBankAccount.code should equal(404)
      otherBankAccount.body.extractAs[ErrorMessage].message should equal(BankAccountNotFoundByIban)
      Consents.consentProvider.vend.getConsentByConsentId(thisBankConsent.consentId).openOrThrowException("consent")
        .jsonWebToken should equal(thisBankConsent.jsonWebToken)

      When("user1 names an account at the bank")
      val accepted = makePutRequest(updateConsentPayloadByConsent(thisBankConsent.consentId) <@ user1, accountAccessBody(ibanAt(atBank = true)))
      Then("We should get a 200")
      accepted.code should equal(200)
    }
  }
  Feature(s"test $UpdateConsentAccountAccessByConsentId version $VersionOfApi - only Berlin Group consents not yet authorised") {
    Scenario("A Role holder cannot change the accounts of a consent the customer has authorised", UpdateConsentAccountAccessByConsentId, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanUpdateConsentAccountAccessAtOneBank.toString)
      val body = accountAccessBody(ibanAt(atBank = true))
      val validConsent = storeBerlinGroupConsentOfUser2(List(viewAtThisBank))
      Consents.consentProvider.vend.updateConsentStatus(validConsent.consentId, ConsentStatus.valid).openOrThrowException("valid consent")
      val obpConsent = storeConsentOfUser2(List(viewAtThisBank), Nil)

      When("user1 updates a Berlin Group consent that is valid")
      val authorised = makePutRequest(updateConsentPayloadByConsent(validConsent.consentId) <@ user1, body)
      Then("We should get a 401 and the consent is unchanged")
      authorised.code should equal(401)
      authorised.body.extractAs[ErrorMessage].message should startWith(ConsentStatusIssue + ConsentStatus.received)
      val stored = Consents.consentProvider.vend.getConsentByConsentId(validConsent.consentId).openOrThrowException("consent")
      stored.jsonWebToken should equal(validConsent.jsonWebToken)
      stored.status should equal(ConsentStatus.valid.toString)

      When("user1 updates a consent that is not a Berlin Group one")
      val otherStandard = makePutRequest(updateConsentPayloadByConsent(obpConsent.consentId) <@ user1, body)
      Then("We should get a 403 and the consent is unchanged")
      otherStandard.code should equal(403)
      otherStandard.body.extractAs[ErrorMessage].message should startWith(ConsentDoesNotMatchStandard)
      Consents.consentProvider.vend.getConsentByConsentId(obpConsent.consentId).openOrThrowException("consent")
        .jsonWebToken should equal(obpConsent.jsonWebToken)
    }
  }
  Feature(s"test $UpdateConsentUserIdByConsentId version $VersionOfApi - only consents at the bank in the path") {
    Scenario("A Role holder at one bank cannot bind a consent of another bank to a user", UpdateConsentUserIdByConsentId, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanUpdateConsentUserAtOneBank.toString)
      // consents that no user has claimed yet
      val otherBankConsent = withoutUser(storeConsentOfUser2(List(viewAtOtherBank), Nil).consentId)
      val thisBankConsent = withoutUser(storeConsentOfUser2(List(viewAtThisBank), Nil).consentId)
      val body = write(PutConsentUserJsonV400(user_id = resourceUser1.userId))

      When("user1 binds a consent with views only at another bank")
      val refused = makePutRequest(updateConsentUserByConsent(otherBankConsent) <@ user1, body)
      Then("We should get a 404 and the consent still has no user")
      refused.code should equal(404)
      refused.body.extractAs[ErrorMessage].message should startWith(ConsentNotFound)
      Option(Consents.consentProvider.vend.getConsentByConsentId(otherBankConsent).openOrThrowException("consent").userId)
        .forall(_.isBlank) should be(true)

      When("user1 binds a consent with a view at the bank")
      val accepted = makePutRequest(updateConsentUserByConsent(thisBankConsent) <@ user1, body)
      Then("We should get a 200")
      accepted.code should equal(200)
    }
  }
  Feature(s"test $revokeMyConsent version $VersionOfApi") {
    Scenario("We will call the endpoint with user credentials", revokeMyConsent, VersionOfApi) {
      When(s"We make a request $revokeMyConsent")
      val response510 = makeDeleteRequest(revokeMyConsentUrl("xxxx")<@(user1))
      Then("We should get a 404")
      response510.code should equal(404)
      response510.body.extractAs[ErrorMessage].message should startWith(ConsentNotFound)
    }
  }
  
  Feature(s"Create/Use/Revoke Consent $VersionOfApi") {
    Scenario("We will call the Create, Get and Delete endpoints with user credentials ", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, ApiEndpoint5, ApiEndpoint6, ApiEndpoint7, VersionOfApi) {
      When(s"We try $ApiEndpoint1 v5.0.0")
      val createConsentResponse = makePostRequest(createConsentRequestUrl, write(postConsentRequestJsonV310))
      Then("We should get a 201")
      createConsentResponse.code should equal(201)
      val createConsentRequestResponseJson = createConsentResponse.body.extractAs[ConsentRequestResponseJson]
      val consentRequestId = createConsentRequestResponseJson.consent_request_id

      When("We try to make the GET request v5.0.0")
      val successGetRes = makeGetRequest(getConsentRequestUrl(consentRequestId))
      Then("We should get a 200")
      successGetRes.code should equal(200)
      val getConsentRequestResponseJson = successGetRes.body.extractAs[ConsentRequestResponseJson]
      getConsentRequestResponseJson.payload should not be("")
      
      When("We try to make the GET request v5.0.0")
      Then("We grant the role and test it again")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
      val createConsentByRequestResponse = makePostRequest(createConsentByConsentRequestIdEmail(consentRequestId), write(""))
      Then("We should get a 201")
      createConsentByRequestResponse.code should equal(201)
      val consentId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].consent_id
      val consentJwt = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].jwt
      
      setPropsValues("consumer_validation_method_for_consent"->"CONSUMER_KEY_VALUE")
      val requestWhichFails = (v5_1_0_Request / "users").GET
      val responseWhichFails = makeGetRequest(requestWhichFails, List((s"Consent-JWT", consentJwt)))
      Then("We get successful response")
      responseWhichFails.code should equal(401)
      
      
      val answerConsentChallengeRequest = (v5_1_0_Request / "banks" / testBankId1.value / "consents" / consentId / "challenge").POST <@ (user1)
      val challenge = Consent.challengeAnswerAtTestEnvironment
      val post = PostConsentChallengeJsonV310(answer = challenge)
      val answerConsentChallengeResponse = makePostRequest(answerConsentChallengeRequest, write(post))
      Then("We should get a 201")
      answerConsentChallengeResponse.code should equal(201)
      
      When("We try to make the GET request v5.0.0")
      val getConsentByRequestResponse = makeGetRequest(getConsentByRequestIdUrl(consentRequestId))
      Then("We should get a 200")
      getConsentByRequestResponse.code should equal(200)
      val getConsentByRequestResponseJson = getConsentByRequestResponse.body.extractAs[ConsentJsonV500]
      getConsentByRequestResponseJson.consent_request_id.head should be(consentRequestId)
      getConsentByRequestResponseJson.status should be(ConsentStatus.ACCEPTED.toString)

      When("We try to make the GET request v5.1.0")
      val getConsentById = makeGetRequest(getConsentByIdUrl(getConsentByRequestResponseJson.consent_id))
      Then("We should get a 200")
      getConsentById.code should equal(200)
      val getConsentByIdJson = getConsentById.body.extractAs[ConsentJsonV500]
      getConsentByIdJson.consent_request_id.head should be(consentRequestId)
      getConsentByIdJson.status should be(ConsentStatus.ACCEPTED.toString)


      val requestGetUsers = (v5_1_0_Request / "users").GET
      
      // Test Request Header "Consent-JWT:SOME_VALUE"
      val consentRequestHeader = (s"Consent-JWT", getConsentByRequestResponseJson.jwt)
      val responseGetUsers = makeGetRequest(requestGetUsers, List(consentRequestHeader) ::: validHeaderConsumerKey)
      Then("We get successful response")
      responseGetUsers.code should equal(200)
      val users = responseGetUsers.body.extractAs[UsersJsonV400].users
      users.size should be > 0
      
      // Test Request Header "Consent-Id:SOME_VALUE"
      val consentIdRequestHeader = (s"Consent-Id", getConsentByRequestResponseJson.consent_id)
      val responseGetUsersSecond = makeGetRequest(requestGetUsers, List(consentIdRequestHeader) ::: validHeaderConsumerKey)
      Then("We get successful response")
      responseGetUsersSecond.code should equal(200)
      val usersSecond = responseGetUsersSecond.body.extractAs[UsersJsonV400].users
      usersSecond.size should be > 0
      users.size should equal(usersSecond.size)
      
      // Test Request Header "Consent-JWT:INVALID_JWT_VALUE"
      val wrongRequestHeader = (s"Consent-JWT", "INVALID_JWT_VALUE")
      val responseGetUsersWrong = makeGetRequest(requestGetUsers, List(wrongRequestHeader))
      Then("We get successful response")
      responseGetUsersWrong.code should equal(401)
      responseGetUsersWrong.body.extractAs[ErrorMessage].message contains (ConsentHeaderValueInvalid) should be (true)
      
      // Revoke consent
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanRevokeConsentAtBank.toString)
      val response510 = makeDeleteRequest(revokeConsentUrl(getConsentByRequestResponseJson.consent_id)<@(user1))
      Then("We should get a 200")
      response510.code should equal(200)
      
      // We cannot get all users anymore
      makeGetRequest(requestGetUsers, List(consentIdRequestHeader)).code should equal(401)
      
      {

        When(s"We try $ApiEndpoint1 v5.0.0")
        val createConsentResponse = makePostRequest(createConsentRequestUrl, write(postConsentRequestJsonV310))
        Then("We should get a 201")
        createConsentResponse.code should equal(201)
        val createConsentRequestResponseJson = createConsentResponse.body.extractAs[ConsentRequestResponseJson]
        val consentRequestId = createConsentRequestResponseJson.consent_request_id

        When("We try to make the GET request v5.0.0")
        Then("We grant the role and test it again")
        Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetAnyUser.toString)
        val createConsentByRequestResponse = makePostRequest(createConsentByConsentRequestIdEmail(consentRequestId), write(""))
        Then("We should get a 201")
        createConsentByRequestResponse.code should equal(201)
        val consentId = createConsentByRequestResponse.body.extractAs[ConsentJsonV500].consent_id

        
        When(s"We make a request $revokeMyConsent")
        val response510 = makeDeleteRequest(revokeMyConsentUrl(consentId)<@(user1))
        Then("We should get a 200")
        response510.code should equal(200)
        response510.body.extractAs[ConsentJsonV310].status shouldBe("REVOKED")

        When("We try to make the GET request v5.0.0")
        // We cannot get all users anymore
        makeGetRequest(requestGetUsers, List(consentIdRequestHeader)).code should equal(401)
        
        
      }
    }
  }
  
}

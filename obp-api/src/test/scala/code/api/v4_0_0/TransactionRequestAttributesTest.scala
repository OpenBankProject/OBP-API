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

package code.api.v4_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.Constant
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.APIUtil
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.ErrorMessages._
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag


class TransactionRequestAttributesTest extends V400ServerSetup {

  lazy val bankId = testBankId1.value
  lazy val accountId = testAccountId1.value
  lazy val postTransactionRequestAttributeJsonV400 = SwaggerDefinitionsJSON.transactionRequestAttributeJsonV400
  lazy val putTransactionRequestAttributeJsonV400 = SwaggerDefinitionsJSON.transactionRequestAttributeJsonV400.copy(name = "test")
  lazy val view = Constant.SYSTEM_OWNER_VIEW_ID

  /**
   * Test tags
   * Example: To run tests with tag "getPermissions":
   * mvn test -D tagsToInclude
   *
   * This is made possible by the scalatest maven plugin
   */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString())

  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.createTransactionRequestAttribute))

  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.updateTransactionRequestAttribute))

  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.getTransactionRequestAttributes))

  object ApiEndpoint4 extends Tag(nameOf(Implementations4_0_0.getTransactionRequestAttributeById))


  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Unauthorized access") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {}
    } else {
      Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
        When("We make a request v4.0.0")
        lazy val transactionRequest = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1)
        lazy val transactionRequestId = transactionRequest.transaction_request_id

        val request400 = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attribute").POST
        val response400 = makePostRequest(request400, write(postTransactionRequestAttributeJsonV400))
        Then("We should get a 401")
        response400.code should equal(401)
        response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
      }
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - authorized access- missing role") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("We will call the endpoint with user credentials", ApiEndpoint1, VersionOfApi) {}
    } else {
      Scenario("We will call the endpoint with user credentials", ApiEndpoint1, VersionOfApi) {
        lazy val transactionRequest = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1)
        lazy val transactionRequestId = transactionRequest.transaction_request_id

        When("We make a request v4.0.0")
        val request400 = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attribute").POST <@ (user1)
        val response400 = makePostRequest(request400, write(postTransactionRequestAttributeJsonV400))
        Then("We should get a 403")
        response400.code should equal(403)
        response400.body.extractAs[ErrorMessage].message should include(UserHasMissingRoles)
      }
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - authorized access - with role - should be success!") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("We will call the endpoint with user credentials", ApiEndpoint1, VersionOfApi) {}
    } else {
      Scenario("We will call the endpoint with user credentials", ApiEndpoint1, VersionOfApi) {
        lazy val bankId = testBankId1.value
        lazy val bankAccount = randomPrivateAccountViaEndpoint(bankId)
        lazy val accountId = bankAccount.id
        lazy val postTransactionRequestAttributeJsonV400 = SwaggerDefinitionsJSON.transactionRequestAttributeJsonV400
        lazy val putTransactionRequestAttributeJsonV400 = SwaggerDefinitionsJSON.transactionRequestAttributeJsonV400.copy(name = "test")
        lazy val view = bankAccount.views_available.map(_.id).headOption.getOrElse(Constant.SYSTEM_OWNER_VIEW_ID)
        lazy val transactionRequest = randomTransactionRequestViaEndpoint(bankId, bankAccount.id, view, user1)
        lazy val transactionRequestId = transactionRequest.transaction_request_id


        When("We make a request v4.0.0")
        val request400 = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attribute").POST <@ (user1)
        val response400 = makePostRequest(request400, write(putTransactionRequestAttributeJsonV400))
        Then("We should get a 403")
        response400.code should equal(403)
        response400.body.extractAs[ErrorMessage].message should include(UserHasMissingRoles)

        Then("We grant the role to the user1")
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canCreateTransactionRequestAttributeAtOneBank.toString())

        val responseWithRole = makePostRequest(request400, write(putTransactionRequestAttributeJsonV400))
        Then("We should get a 201")
        responseWithRole.code should equal(201)
        responseWithRole.body.extractAs[TransactionRequestAttributeResponseJson].name equals ("test") should be(true)
        responseWithRole.body.extractAs[TransactionRequestAttributeResponseJson].value equals (postTransactionRequestAttributeJsonV400.value) should be(true)
        responseWithRole.body.extractAs[TransactionRequestAttributeResponseJson].`type` equals (postTransactionRequestAttributeJsonV400.attribute_type) should be(true)
      }
    }
  }

  Feature(s"test $ApiEndpoint1 and $ApiEndpoint2 version $VersionOfApi - open_corridor_ names are refused") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("Attributes named open_corridor_ cannot be created, renamed to or edited", ApiEndpoint1, VersionOfApi) {}
    } else {
      Scenario("Attributes named open_corridor_ cannot be created, renamed to or edited", ApiEndpoint1, ApiEndpoint2, VersionOfApi) {
        val transactionRequestId = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1).transaction_request_id
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canCreateTransactionRequestAttributeAtOneBank.toString())
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canUpdateTransactionRequestAttributeAtOneBank.toString())
        val evidence = postTransactionRequestAttributeJsonV400.copy(name = "open_corridor_commitment")

        When("We create an attribute named open_corridor_commitment")
        val createRequest = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attribute").POST <@ (user1)
        val createResponse = makePostRequest(createRequest, write(evidence))
        Then("We should get a 400")
        createResponse.code should equal(400)
        createResponse.body.extractAs[ErrorMessage].message should equal(TransactionRequestAttributeNameReserved)

        When("We rename an ordinary attribute to open_corridor_commitment")
        val attributeId = createTransactionRequestAttributeEndpoint(bankId, accountId, transactionRequestId, user1)
        val updateRequest = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attributes" / attributeId).PUT <@ (user1)
        val updateResponse = makePutRequest(updateRequest, write(evidence))
        Then("We should get a 400")
        updateResponse.code should equal(400)
        updateResponse.body.extractAs[ErrorMessage].message should equal(TransactionRequestAttributeNameReserved)
      }
    }
  }

  Feature(s"test $ApiEndpoint1 and $ApiEndpoint2 version $VersionOfApi - the Berlin Group return address names are refused") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("Attributes named TPP-Redirect-URI or TPP-Nok-Redirect-URI cannot be created, renamed to or edited", ApiEndpoint1, VersionOfApi) {}
    } else {
      Scenario("Attributes named TPP-Redirect-URI or TPP-Nok-Redirect-URI cannot be created, renamed to or edited", ApiEndpoint1, ApiEndpoint2, VersionOfApi) {
        val transactionRequestId = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1).transaction_request_id
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canCreateTransactionRequestAttributeAtOneBank.toString())
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canUpdateTransactionRequestAttributeAtOneBank.toString())
        val createRequest = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attribute").POST <@ (user1)
        val attributeId = createTransactionRequestAttributeEndpoint(bankId, accountId, transactionRequestId, user1)
        val updateRequest = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attributes" / attributeId).PUT <@ (user1)

        // capitals and surrounding spaces make no difference
        List("TPP-Redirect-URI", "TPP-Nok-Redirect-URI", " tpp-redirect-uri ").foreach { name =>
          val returnAddress = postTransactionRequestAttributeJsonV400.copy(name = name, value = "https://elsewhere.example.com/back")

          When(s"We create an attribute named '$name'")
          val createResponse = makePostRequest(createRequest, write(returnAddress))
          Then("We should get a 400")
          createResponse.code should equal(400)
          createResponse.body.extractAs[ErrorMessage].message should equal(TransactionRequestAttributeNameReserved)

          When(s"We rename an ordinary attribute to '$name'")
          val updateResponse = makePutRequest(updateRequest, write(returnAddress))
          Then("We should get a 400")
          updateResponse.code should equal(400)
          updateResponse.body.extractAs[ErrorMessage].message should equal(TransactionRequestAttributeNameReserved)
        }

        When("We change the value of a return address OBP itself kept")
        val kept = scala.concurrent.Await.result(
          code.transactionRequestAttribute.TransactionRequestAttributeX.transactionRequestAttributeProvider.vend
            .createOrUpdateTransactionRequestAttribute(com.openbankproject.commons.model.BankId(bankId),
              com.openbankproject.commons.model.TransactionRequestId(transactionRequestId), None, "TPP-Redirect-URI",
              com.openbankproject.commons.model.enums.TransactionRequestAttributeType.STRING, "https://tpp.example.com/back"),
          scala.concurrent.duration.Duration(10, "seconds")).openOrThrowException("the attribute was not kept")
        val editRequest = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attributes" / kept.transactionRequestAttributeId).PUT <@ (user1)
        val editResponse = makePutRequest(editRequest, write(putTransactionRequestAttributeJsonV400))
        Then("We should get a 400")
        editResponse.code should equal(400)
        editResponse.body.extractAs[ErrorMessage].message should equal(TransactionRequestAttributeNameReserved)
      }
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - Unauthorized access") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {}
    } else {
      Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
        When("We make a request v4.0.0")
        lazy val transactionRequest = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1)
        lazy val transactionRequestId = transactionRequest.transaction_request_id
        val request400 = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attributes" / "transactionRequestAttributeId").PUT
        val response400 = makePutRequest(request400, write(putTransactionRequestAttributeJsonV400))
        Then("We should get a 401")
        response400.code should equal(401)
        response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
      }
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - authorized access- missing role") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("We will call the endpoint with user credentials", ApiEndpoint2, VersionOfApi) {}
    } else {
      Scenario("We will call the endpoint with user credentials", ApiEndpoint2, VersionOfApi) {
        lazy val transactionRequest = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1)
        lazy val transactionRequestId = transactionRequest.transaction_request_id
        When("We make a request v4.0.0")
        val request400 = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attributes" / "transactionRequestAttributeId").PUT <@ (user1)
        val response400 = makePutRequest(request400, write(putTransactionRequestAttributeJsonV400))
        Then("We should get a 403")
        response400.code should equal(403)
        response400.body.extractAs[ErrorMessage].message should include(UserHasMissingRoles)
      }
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - authorized access - with role - should be success!") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("We will call the endpoint with user credentials", ApiEndpoint1, VersionOfApi) {}
    } else {
      Scenario("We will call the endpoint with user credentials", ApiEndpoint1, VersionOfApi) {
        lazy val transactionRequest = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1)
        lazy val transactionRequestId = transactionRequest.transaction_request_id
        When("We make a request v4.0.0")
        val request400 = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attribute").POST <@ (user1)
        val response400 = makePostRequest(request400, write(putTransactionRequestAttributeJsonV400))
        Then("We should get a 403")
        response400.code should equal(403)
        response400.body.extractAs[ErrorMessage].message should include(UserHasMissingRoles)

        Then("We grant the role to the user1")
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canCreateTransactionRequestAttributeAtOneBank.toString())

        val responseWithRole = makePostRequest(request400, write(putTransactionRequestAttributeJsonV400))
        Then("We should get a 201")
        responseWithRole.code should equal(201)
        responseWithRole.body.extractAs[TransactionRequestAttributeResponseJson].name equals ("test") should be(true)
        responseWithRole.body.extractAs[TransactionRequestAttributeResponseJson].value equals (postTransactionRequestAttributeJsonV400.value) should be(true)
        responseWithRole.body.extractAs[TransactionRequestAttributeResponseJson].`type` equals (postTransactionRequestAttributeJsonV400.attribute_type) should be(true)
      }
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - authorized access - with role - wrong transactionRequestAttributeId") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {}
    } else {
      Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
        lazy val transactionRequest = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1)
        lazy val transactionRequestId = transactionRequest.transaction_request_id

        When("We make a request v4.0.0")
        val request400 = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attributes" / "transactionRequestAttributeId").PUT <@ (user1)
        val response400 = makePutRequest(request400, write(putTransactionRequestAttributeJsonV400))
        Then("We should get a 403")
        response400.code should equal(403)
        response400.body.extractAs[ErrorMessage].message should include(UserHasMissingRoles)

        Then("We grant the role to the user1")
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canUpdateTransactionRequestAttributeAtOneBank.toString())

        val responseWithRole = makePutRequest(request400, write(putTransactionRequestAttributeJsonV400))
        Then("We should get a 400")
        responseWithRole.code should equal(400)
        responseWithRole.toString should include(TransactionRequestAttributeNotFound)
      }
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - authorized access - with role - with transactionRequestAttributeId") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("We will call the endpoint with user credentials", ApiEndpoint2, VersionOfApi) {}
    } else {
      Scenario("We will call the endpoint with user credentials", ApiEndpoint2, VersionOfApi) {

        lazy val transactionRequest = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1)
        lazy val transactionRequestId = transactionRequest.transaction_request_id

        Then("We grant the role to the user1")
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canUpdateTransactionRequestAttributeAtOneBank.toString())

        Then("we create the Transaction Request Attribute ")
        val transactionRequestAttributeId = createTransactionRequestAttributeEndpoint(bankId: String, accountId: String, transactionRequestId: String, user1)


        val requestWithId = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attributes" / transactionRequestAttributeId).PUT <@ (user1)
        val responseWithId = makePutRequest(requestWithId, write(putTransactionRequestAttributeJsonV400))

        responseWithId.body.extractAs[TransactionRequestAttributeResponseJson].name equals ("test") should be(true)
        responseWithId.body.extractAs[TransactionRequestAttributeResponseJson].value equals (putTransactionRequestAttributeJsonV400.value) should be(true)
        responseWithId.body.extractAs[TransactionRequestAttributeResponseJson].`type` equals (putTransactionRequestAttributeJsonV400.attribute_type) should be(true)
      }
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - request and attribute must belong to the path") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("An attribute is updated only through its own bank, account and transaction request", ApiEndpoint2, VersionOfApi) {}
    } else {
      Scenario("An attribute is updated only through its own bank, account and transaction request", ApiEndpoint2, VersionOfApi) {
        val otherAccountId = testAccountId0.value
        val transactionRequestId = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1).transaction_request_id
        val otherTransactionRequestId = randomTransactionRequestViaEndpoint(bankId, otherAccountId, view, user1).transaction_request_id
        val attributeId = createTransactionRequestAttributeEndpoint(bankId, accountId, transactionRequestId, user1)
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canUpdateTransactionRequestAttributeAtOneBank.toString())

        When("We name an account the transaction request is not paid from")
        val wrongAccount = (v4_0_0_Request / "banks" / bankId / "accounts" / otherAccountId / "transaction-requests" / transactionRequestId / "attributes" / attributeId).PUT <@ (user1)
        val wrongAccountResponse = makePutRequest(wrongAccount, write(putTransactionRequestAttributeJsonV400))
        Then("We should get a 404")
        wrongAccountResponse.code should equal(404)
        wrongAccountResponse.body.extractAs[ErrorMessage].message should include(InvalidTransactionRequestId)

        When("We name another transaction request than the one the attribute belongs to")
        val wrongRequest = (v4_0_0_Request / "banks" / bankId / "accounts" / otherAccountId / "transaction-requests" / otherTransactionRequestId / "attributes" / attributeId).PUT <@ (user1)
        val wrongRequestResponse = makePutRequest(wrongRequest, write(putTransactionRequestAttributeJsonV400))
        Then("We should get a 404")
        wrongRequestResponse.code should equal(404)
        wrongRequestResponse.body.extractAs[ErrorMessage].message should equal(TransactionRequestAttributeNotFound)
      }
    }
  }

  Feature(s"test $ApiEndpoint3 version $VersionOfApi - authorized access - with role - wrong transactionRequestAttributeId") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {}
    } else {
      Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {

        lazy val transactionRequest = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1)
        lazy val transactionRequestId = transactionRequest.transaction_request_id

        When("We make a request v4.0.0")
        Then("we create the Transaction Request Attribute ")
        val transactionRequestAttributeId = createTransactionRequestAttributeEndpoint(bankId: String, accountId: String, transactionRequestId: String, user1)


        val request400 = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attributes").GET <@ (user1)
        val response400 = makeGetRequest(request400)
        Then("We should get a 403")
        response400.code should equal(403)
        response400.body.extractAs[ErrorMessage].message should include(UserHasMissingRoles)

        Then("We grant the role to the user1")
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetTransactionRequestAttributesAtOneBank.toString)

        val responseWithRole = makeGetRequest(request400)
        Then("We should get a 200")
        responseWithRole.code should equal(200)
      }
    }
  }

  Feature(s"test $ApiEndpoint4 version $VersionOfApi - authorized access - with role - with transactionRequestAttributeId") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("We will call the endpoint with user credentials", ApiEndpoint2, VersionOfApi) {}
    } else {
      Scenario("We will call the endpoint with user credentials", ApiEndpoint2, VersionOfApi) {

        lazy val transactionRequest = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1)
        lazy val transactionRequestId = transactionRequest.transaction_request_id

        Then("we create the Transaction Request Attribute ")
        val transactionRequestAttributeId = createTransactionRequestAttributeEndpoint(bankId, accountId, transactionRequestId, user1)

        Then("We grant the role to the user1")
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canGetTransactionRequestAttributeAtOneBank.toString())

        val requestWithId = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId / "transaction-requests" / transactionRequestId / "attributes" / transactionRequestAttributeId).GET <@ (user1)
        val responseWithId = makeGetRequest(requestWithId)

        responseWithId.body.extractAs[TransactionRequestAttributeResponseJson].name should equal(postTransactionRequestAttributeJsonV400.name)
        responseWithId.body.extractAs[TransactionRequestAttributeResponseJson].value should equal(postTransactionRequestAttributeJsonV400.value)
        responseWithId.body.extractAs[TransactionRequestAttributeResponseJson].`type` should equal(postTransactionRequestAttributeJsonV400.attribute_type)
      }
    }
  }

  Feature(s"test $ApiEndpoint4 version $VersionOfApi - request and attribute must belong to the path") {
    if (!APIUtil.getPropsAsBoolValue("transactionRequests_enabled", defaultValue = false)) {
      ignore("An attribute is read only through its own bank, account and transaction request", ApiEndpoint4, VersionOfApi) {}
    } else {
      Scenario("An attribute is read only through its own bank, account and transaction request", ApiEndpoint4, VersionOfApi) {
        val otherAccountId = testAccountId0.value
        val transactionRequestId = randomTransactionRequestViaEndpoint(bankId, accountId, view, user1).transaction_request_id
        val otherTransactionRequestId = randomTransactionRequestViaEndpoint(bankId, otherAccountId, view, user1).transaction_request_id
        val attributeId = createTransactionRequestAttributeEndpoint(bankId, accountId, transactionRequestId, user1)
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canGetTransactionRequestAttributeAtOneBank.toString())

        When("We name an account the transaction request is not paid from")
        val wrongAccount = (v4_0_0_Request / "banks" / bankId / "accounts" / otherAccountId / "transaction-requests" / transactionRequestId / "attributes" / attributeId).GET <@ (user1)
        val wrongAccountResponse = makeGetRequest(wrongAccount)
        Then("We should get a 404")
        wrongAccountResponse.code should equal(404)
        wrongAccountResponse.body.extractAs[ErrorMessage].message should include(InvalidTransactionRequestId)

        When("We name another transaction request than the one the attribute belongs to")
        val wrongRequest = (v4_0_0_Request / "banks" / bankId / "accounts" / otherAccountId / "transaction-requests" / otherTransactionRequestId / "attributes" / attributeId).GET <@ (user1)
        val wrongRequestResponse = makeGetRequest(wrongRequest)
        Then("We should get a 404")
        wrongRequestResponse.code should equal(404)
        wrongRequestResponse.body.extractAs[ErrorMessage].message should equal(TransactionRequestAttributeNotFound)
      }
    }
  }

}

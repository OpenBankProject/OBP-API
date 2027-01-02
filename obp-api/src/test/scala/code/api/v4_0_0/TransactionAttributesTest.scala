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
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.ErrorMessages._
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import code.transactionattribute.DoobieTransactionAttributeProvider
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{BankId, ErrorMessage, TransactionId}
import com.openbankproject.commons.model.enums.TransactionAttributeType
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag
import scala.concurrent.Await
import scala.concurrent.duration.Duration


class TransactionAttributesTest extends V400ServerSetup {
  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.createTransactionAttribute))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.updateTransactionAttribute))
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.getTransactionAttributes))
  object ApiEndpoint4 extends Tag(nameOf(Implementations4_0_0.getTransactionAttributeById))


  lazy val bankId = testBankId1.value
  lazy val accountId = testAccountId1.value
  lazy val postTransactionAttributeJsonV400 = SwaggerDefinitionsJSON.transactionAttributeJsonV400
  lazy val putTransactionAttributeJsonV400 = SwaggerDefinitionsJSON.transactionAttributeJsonV400.copy(name="test")
  lazy val view = Constant.SYSTEM_OWNER_VIEW_ID

  

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v4.0.0")
      lazy val transaction = randomTransactionViaEndpoint(bankId, accountId, view)
      lazy val transactionId = transaction.id
      
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attribute").POST
      val response400 = makePostRequest(request400, write(postTransactionAttributeJsonV400))
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - authorized access- missing role") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint1, VersionOfApi) {
      lazy val transaction = randomTransactionViaEndpoint(bankId, accountId, view)
      lazy val transactionId = transaction.id
      
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attribute").POST <@ (user1)
      val response400 = makePostRequest(request400, write(postTransactionAttributeJsonV400))
      Then("We should get a 403")
      response400.code should equal(403)
      response400.body.extractAs[ErrorMessage].message.toString contains (UserHasMissingRoles) should be (true)
    }
  }

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - authorized access - with role - should be success!") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint1, VersionOfApi) {
      lazy val bankId = testBankId1.value
      lazy val bankAccount = randomPrivateAccountViaEndpoint(bankId)
      lazy val accountId = bankAccount.id
      lazy val postTransactionAttributeJsonV400 = SwaggerDefinitionsJSON.transactionAttributeJsonV400
      lazy val putTransactionAttributeJsonV400 = SwaggerDefinitionsJSON.transactionAttributeJsonV400.copy(name="test")
      lazy val view = bankAccount.views_available.map(_.id).headOption.getOrElse(Constant.SYSTEM_OWNER_VIEW_ID)
      lazy val transaction = randomTransactionViaEndpoint(bankId, bankAccount.id, view)
      lazy val transactionId = transaction.id
      
      
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attribute").POST <@ (user1)
      val response400 = makePostRequest(request400, write(putTransactionAttributeJsonV400))
      Then("We should get a 403")
      response400.code should equal(403)
      response400.body.extractAs[ErrorMessage].message.toString contains (UserHasMissingRoles) should be (true)

      Then("We grant the role to the user1")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canCreateTransactionAttributeAtOneBank.toString)

      val responseWithRole = makePostRequest(request400, write(putTransactionAttributeJsonV400))
      Then("We should get a 201")
      responseWithRole.code should equal(201)
      responseWithRole.body.extractAs[TransactionAttributeResponseJson].name equals("test") should be (true) 
      responseWithRole.body.extractAs[TransactionAttributeResponseJson].value equals(postTransactionAttributeJsonV400.value) should be (true)
      responseWithRole.body.extractAs[TransactionAttributeResponseJson].`type` equals(postTransactionAttributeJsonV400.`type`) should be (true)
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
      When("We make a request v4.0.0")
      lazy val transaction = randomTransactionViaEndpoint(bankId, accountId, view)
      lazy val transactionId = transaction.id
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attributes" / "transactionAttributeId").PUT
      val response400 = makePutRequest(request400, write(putTransactionAttributeJsonV400))
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - authorized access- missing role") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint2, VersionOfApi) {
      lazy val transaction = randomTransactionViaEndpoint(bankId, accountId, view)
      lazy val transactionId = transaction.id
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attributes" / "transactionAttributeId").PUT <@ (user1)
      val response400 = makePutRequest(request400, write(putTransactionAttributeJsonV400))
      Then("We should get a 403")
      response400.code should equal(403)
      response400.body.extractAs[ErrorMessage].message.toString contains (UserHasMissingRoles) should be (true)
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - authorized access - with role - should be success!") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint1, VersionOfApi) {
      lazy val transaction = randomTransactionViaEndpoint(bankId, accountId, view)
      lazy val transactionId = transaction.id
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attribute").POST <@ (user1)
      val response400 = makePostRequest(request400, write(putTransactionAttributeJsonV400))
      Then("We should get a 403")
      response400.code should equal(403)
      response400.body.extractAs[ErrorMessage].message.toString contains (UserHasMissingRoles) should be (true)

      Then("We grant the role to the user1")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canCreateTransactionAttributeAtOneBank.toString)

      val responseWithRole = makePostRequest(request400, write(putTransactionAttributeJsonV400))
      Then("We should get a 201")
      responseWithRole.code should equal(201)
      responseWithRole.body.extractAs[TransactionAttributeResponseJson].name equals("test") should be (true)
      responseWithRole.body.extractAs[TransactionAttributeResponseJson].value equals(postTransactionAttributeJsonV400.value) should be (true)
      responseWithRole.body.extractAs[TransactionAttributeResponseJson].`type` equals(postTransactionAttributeJsonV400.`type`) should be (true)
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - authorized access - with role - wrong transactionAttributeId") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
      lazy val transaction = randomTransactionViaEndpoint(bankId, accountId, view)
      lazy val transactionId = transaction.id
      
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attributes" / "transactionAttributeId").PUT <@ (user1)
      val response400 = makePutRequest(request400, write(putTransactionAttributeJsonV400))
      Then("We should get a 403")
      response400.code should equal(403)
      response400.body.extractAs[ErrorMessage].message.toString contains (UserHasMissingRoles) should be (true)

      Then("We grant the role to the user1")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canUpdateTransactionAttributeAtOneBank.toString)

      val responseWithRole = makePutRequest(request400, write(putTransactionAttributeJsonV400))
      Then("We should get a 201")
      responseWithRole.code should equal(400)
      responseWithRole.toString contains TransactionAttributeNotFound should be (true)

    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - authorized access - with role - with transactionAttributeId") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint2, VersionOfApi) {

      lazy val transaction = randomTransactionViaEndpoint(bankId, accountId, view)
      lazy val transactionId = transaction.id
      
      Then("We grant the role to the user1")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canUpdateTransactionAttributeAtOneBank.toString)

      Then("we create the Transaction Attribute ")
      val transactionAttributeId = createTransactionAttributeEndpoint(bankId:String, accountId:String, transactionId:String,  user1)
     

      val requestWithId = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attributes" / transactionAttributeId).PUT <@ (user1)
      val responseWithId = makePutRequest(requestWithId, write(putTransactionAttributeJsonV400))

      responseWithId.body.extractAs[TransactionAttributeResponseJson].name  equals("test") should be (true)
      responseWithId.body.extractAs[TransactionAttributeResponseJson].value  equals(putTransactionAttributeJsonV400.value) should be (true)
      responseWithId.body.extractAs[TransactionAttributeResponseJson].`type`  equals(putTransactionAttributeJsonV400.`type`) should be (true)
    }
  }

  Feature(s"test $ApiEndpoint2 version $VersionOfApi - attribute of another transaction") {
    Scenario("We try to update an attribute that belongs to another bank and transaction", ApiEndpoint2, VersionOfApi) {
      lazy val transaction = randomTransactionViaEndpoint(bankId, accountId, view)
      lazy val transactionId = transaction.id
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canUpdateTransactionAttributeAtOneBank.toString)

      Given("An attribute stored for a transaction at another bank")
      val otherAttribute = Await.result(
        DoobieTransactionAttributeProvider.createOrUpdateTransactionAttribute(
          BankId("other-bank-id"), TransactionId("other-transaction-id"), None, "original",
          TransactionAttributeType.STRING, "original value"),
        Duration(30, "seconds")).openOrThrowException("the test attribute could not be created")

      When("We update it through the path of our own transaction")
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attributes" / otherAttribute.transactionAttributeId).PUT <@ (user1)
      val response400 = makePutRequest(request400, write(putTransactionAttributeJsonV400))
      Then("We should get a 404 and the attribute should be unchanged")
      response400.code should equal(404)
      response400.body.extractAs[ErrorMessage].message should equal(TransactionAttributeNotFound)
      val stored = Await.result(
        DoobieTransactionAttributeProvider.getTransactionAttributeById(otherAttribute.transactionAttributeId),
        Duration(30, "seconds")).openOrThrowException("attribute should still exist")
      stored.bankId.value should equal("other-bank-id")
      stored.transactionId.value should equal("other-transaction-id")
      stored.name should equal("original")
    }
  }

    Feature(s"test $ApiEndpoint3 version $VersionOfApi - authorized access - with role - wrong transactionAttributeId") {
      Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {

        lazy val transaction = randomTransactionViaEndpoint(bankId, accountId, view)
        lazy val transactionId = transaction.id
        
        When("We make a request v4.0.0")
        Then("we create the Transaction Attribute ")
        val transactionAttributeId = createTransactionAttributeEndpoint(bankId:String, accountId:String, transactionId:String,  user1)


        val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attributes" ).GET <@ (user1)
        val response400 = makeGetRequest(request400)
        Then("We should get a 403")
        response400.code should equal(403)
        response400.body.extractAs[ErrorMessage].message.toString contains (UserHasMissingRoles) should be (true)

        Then("We grant the role to the user1")
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetTransactionAttributesAtOneBank.toString)

        val responseWithRole = makeGetRequest(request400)
        Then("We should get a 200")
        responseWithRole.code should equal(200)
      }
    }

    Feature(s"test $ApiEndpoint4 version $VersionOfApi - authorized access - with role - with transactionAttributeId") {
      Scenario("We will call the endpoint with user credentials", ApiEndpoint2, VersionOfApi) {

        lazy val transaction = randomTransactionViaEndpoint(bankId, accountId, view)
        lazy val transactionId = transaction.id
        
        Then("we create the Transaction Attribute ")
        val transactionAttributeId = createTransactionAttributeEndpoint(bankId, accountId, transactionId, user1)

        Then("We grant the role to the user1")
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canGetTransactionAttributeAtOneBank.toString)

        val requestWithId = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attributes" / transactionAttributeId).GET <@ (user1)
        val responseWithId = makeGetRequest(requestWithId)

        responseWithId.body.extractAs[TransactionAttributeResponseJson].name equals(postTransactionAttributeJsonV400.name) should be (true)
        responseWithId.body.extractAs[TransactionAttributeResponseJson].value equals(postTransactionAttributeJsonV400.value) should be (true)
        responseWithId.body.extractAs[TransactionAttributeResponseJson].`type` equals(postTransactionAttributeJsonV400.`type`) should be (true)
      }
    }

    Feature(s"test $ApiEndpoint4 version $VersionOfApi - attribute of another bank and transaction") {
      Scenario("We ask for another bank's attribute through our own transaction", ApiEndpoint4, VersionOfApi) {
        lazy val transaction = randomTransactionViaEndpoint(bankId, accountId, view)
        lazy val transactionId = transaction.id

        // an attribute stored at another bank, on another transaction
        val otherAttribute = scala.concurrent.Await.result(
          code.transactionattribute.TransactionAttributeX.transactionAttributeProvider.vend.createOrUpdateTransactionAttribute(
            testBankId2, com.openbankproject.commons.model.TransactionId("other-transaction-id"), None,
            "secret", com.openbankproject.commons.model.enums.TransactionAttributeType.STRING, "other bank's value"),
          scala.concurrent.duration.Duration.Inf
        ).openOrThrowException("the attribute could not be created")

        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canGetTransactionAttributeAtOneBank.toString)

        val request400 = (v4_0_0_Request / "banks" / bankId / "accounts"/ accountId /"transactions" / transactionId / "attributes" / otherAttribute.transactionAttributeId).GET <@ (user1)
        val response400 = makeGetRequest(request400)
        Then("We should get a 404")
        response400.code should equal(404)
        response400.body.extractAs[ErrorMessage].message should equal(TransactionAttributeNotFound)
      }
    }

}

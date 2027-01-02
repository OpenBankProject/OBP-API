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

package code.api.v3_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import java.util.Date

import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.{createPhysicalCardJsonV310, updatePhysicalCardJsonV310}
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.CanCreateCustomer
import code.api.util.ApiRole
import code.api.v3_1_0.Http4s310.Implementations3_1_0
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import org.json4s.native.Serialization.write
import org.scalatest.Tag
import code.api.util.ErrorMessages._
import code.api.v1_3_0.ReplacementJSON
import com.openbankproject.commons.model.{CardAction, CardReplacementReason}
import com.openbankproject.commons.util.ApiVersion

class CardTest extends V310ServerSetup with DefaultUsers {

  object VersionOfApi extends Tag(ApiVersion.v3_1_0.toString)
  object ApiEndpointAddCardForBank extends Tag("addCardForBank")
  object ApiEndpointUpdatedCardForBank extends Tag(nameOf(Implementations3_1_0.updatedCardForBank))
  object ApiEndpointGetCardForBank extends Tag(nameOf(Implementations3_1_0.getCardForBank))
  object ApiEndpointGetCardsForBank extends Tag(nameOf(Implementations3_1_0.getCardsForBank))
  object ApiEndpointDeleteCardForBank extends Tag(nameOf(Implementations3_1_0.deleteCardForBank))
  
  
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("test Card APIs") {
    // Scenario("We will create Card with many error cases", 
      // ApiEndpointAddCardForBank, 
      // ApiEndpointUpdatedCardForBank,
      // ApiEndpointGetCardForBank,
      // ApiEndpointGetCardsForBank, 
      // ApiEndpointDeleteCardForBank, 
      // VersionOfApi
    // ) {
      // Given("The test bank and test account")
      // val testBank = testBankId1
      // val testAccount = testAccountId1
      // val dummyCard = createPhysicalCardJsonV310
      
      // And("We need to prepare the Customer Info")

      // Then("We prepare the Customer data")
      // val request310 = (baseRequest / "obp" / "v5.1.0" / "banks" / testBankId1.value / "customers").POST <@(user1)
      // val postCustomerJson = SwaggerDefinitionsJSON.postCustomerJsonV310
      // Entitlement.entitlement.vend.addEntitlement(testBank.value, resourceUser1.userId, CanCreateCustomer.toString)
      // val responseCustomer310 = makePostRequest(request310, write(postCustomerJson))
      // val customerId = responseCustomer310.body.extract[CustomerJsonV310].customer_id
      
      // val properCardJson = dummyCard.copy(account_id = testAccount.value, issue_number = "123", customer_id = customerId)

      // val requestAnonymous = (v3_1_0_Request / "management"/"banks" / testBank.value / "cards" ).POST 
      // val requestWithAuthUser = (v3_1_0_Request / "management" /"banks" / testBank.value / "cards" ).POST <@ (user1)

      // Then(s"We test with anonymous user.")
      // val responseAnonymous = makePostRequest(requestAnonymous, write(properCardJson))
      // And(s"We should get  401 and get the authentication error")
      // responseAnonymous.code should equal(401)
      // responseAnonymous.body.toString contains(s"$AuthenticatedUserIsRequired") should be (true)


      // Then(s"We call the authentication user, but totally wrong Json format.")
      // val wrongPostJsonFormat = testBankId1
      // val responseWrongJsonFormat = makePostRequest(requestWithAuthUser, write(wrongPostJsonFormat))
      // And(s"We should get 400 and get the error message: $InvalidJsonFormat.")
      // responseWrongJsonFormat.code should equal(400)
      // responseWrongJsonFormat.body.toString contains(s"$InvalidJsonFormat")

      // Then(s"We call the authentication user, but wrong card.allows value")
      // val withWrongVlaueForAllows = properCardJson.copy(allows = List("123"))
      // val responseWithWrongVlaueForAllows = makePostRequest(requestWithAuthUser, write(withWrongVlaueForAllows))
      // And(s"We should get 400 and get the error message")
      // responseWithWrongVlaueForAllows.code should equal(400)
      // responseWithWrongVlaueForAllows.body.toString contains(AllowedValuesAre++ CardAction.availableValues.mkString(", "))

      // Then(s"We call the authentication user, but wrong card.replacement value")
      // val wrongCardReplacementReasonJson = dummyCard.copy(replacement = Some(ReplacementJSON(new Date(),"Wrong"))) // The replacement must be Enum of `CardReplacementReason` 
      // val responseWrongCardReplacementReasonJson = makePostRequest(requestWithAuthUser, write(wrongCardReplacementReasonJson))
      // And(s"We should get 400 and get the error message")
      // responseWrongCardReplacementReasonJson.code should equal(400)
      // responseWrongCardReplacementReasonJson.body.toString contains(AllowedValuesAre + CardReplacementReason.availableValues.mkString(", "))

      // Then(s"We call the authentication user, but too long issue number.")
      // val properCardJsonTooLongIssueNumber = dummyCard.copy(account_id = testAccount.value, issue_number = "01234567891")
      // val responseUserWrongIssueNumber = makePostRequest(requestWithAuthUser, write(properCardJsonTooLongIssueNumber))
      // And(s"We should get  400 and the error message missing can ${ApiRole.canCreateCardsForBank} role")
      // responseUserWrongIssueNumber.code should equal(400)
      // responseUserWrongIssueNumber.body.toString contains(s"${maximumLimitExceeded.replace("10000", "10")}") should be (true)
      
      // Then(s"We call the authentication user, but without proper role:  ${ApiRole.canCreateCardsForBank}")
      // val responseUserButNoRole = makePostRequest(requestWithAuthUser, write(properCardJson))
      // And(s"We should get  403 and the error message missing can ${ApiRole.canCreateCardsForBank} role")
      // responseUserButNoRole.code should equal(403)
      // responseUserButNoRole.body.toString contains(s"${ApiRole.canCreateCardsForBank}") should be (true)

      // Then(s"We grant the user ${ApiRole.canCreateCardsForBank} role, but with the wrong AccountId")
      // Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canCreateCardsForBank.toString)
      // val wrongAccountCardJson = dummyCard
      // val responseHasRoleWrongAccountId = makePostRequest(requestWithAuthUser, write(wrongAccountCardJson))
      // And(s"We should get 404 and get the error message: $BankAccountNotFound.")
      // responseHasRoleWrongAccountId.code should equal(404)
      // responseHasRoleWrongAccountId.body.toString contains(s"$BankAccountNotFound")

      // Then(s"We grant the user ${ApiRole.canCreateCardsForBank} role, but wrong customerId")
      // val wrongCustomerCardJson = properCardJson.copy(customer_id = "wrongId")
      // val responsewrongCustomerCardJson = makePostRequest(requestWithAuthUser, write(wrongCustomerCardJson))
      // And(s"We should get 400 and get the error message: $CustomerNotFoundByCustomerId.")
      // responsewrongCustomerCardJson.code should equal(404)
      // responsewrongCustomerCardJson.body.toString contains(s"$CustomerNotFoundByCustomerId") should be (true)
 
      // Then(s"We test the success case, prepare all stuff.")
      // val responseProper = makePostRequest(requestWithAuthUser, write(properCardJson))
      // And("We should get 400 and get the error message: Not Found the BankAccount.")
      // responseProper.code should equal(201)
      // val cardJsonV31 = responseProper.body.extract[PhysicalCardJsonV310]
      // cardJsonV31.card_number should be (properCardJson.card_number)
      // cardJsonV31.card_type should be (properCardJson.card_type)
      // cardJsonV31.name_on_card should be (properCardJson.name_on_card)
      // cardJsonV31.issue_number should be (properCardJson.issue_number)
      // cardJsonV31.serial_number should be (properCardJson.serial_number )
      // cardJsonV31.valid_from_date should be (properCardJson.valid_from_date )
      // cardJsonV31.expires_date should be (properCardJson.expires_date )
      // cardJsonV31.enabled should be (properCardJson.enabled )
      // cardJsonV31.cancelled should be (false)
      // cardJsonV31.on_hot_list should be (false)
      // cardJsonV31.technology should be (properCardJson.technology )
      // cardJsonV31.networks should be (properCardJson.networks )
      // cardJsonV31.allows should be (properCardJson.allows )
      // cardJsonV31.account.id should be (properCardJson.account_id )
      // cardJsonV31.replacement should be {
        // properCardJson.replacement match {
          // case Some(x) => x
          // case None => null
        // }
      // }
      // cardJsonV31.pin_reset.toString() should be(properCardJson.pin_reset.toString())
      // cardJsonV31.collected should be {
        // properCardJson.collected match {
          // case Some(x) => x
          // case None => null
        // }
      // }
      // cardJsonV31.posted should be {
        // properCardJson.posted match {
          // case Some(x) => x
          // case None => null
        // }
      // }
      
      

      // Then(s"We create the card with same bankId, cardNumber and issueNumber")
      // val responseDeplicated = makePostRequest(requestWithAuthUser, write(properCardJson))
      // And("We should get 400 and get the error message: the card already exsiting .")
      // responseDeplicated.code should equal(400)
      // responseDeplicated.body.toString contains(s"$CardAlreadyExists") should be (true)
      
      
      // Then("We test the getCards")
      // val requestGetWihtWrongCustomerId = (v3_1_0_Request / "management"/"banks" / testBank.value / "cards").GET <@ user1 <<? (List(("customer_id","12323")))
      // Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canGetCardsForBank.toString)
      // val responseGetWrongCustomerId = makeGetRequest(requestGetWihtWrongCustomerId)
      // And("We should get 200 and updated card data")
      // responseGetWrongCustomerId.code should equal(200)
      // responseGetWrongCustomerId.body.extract[PhysicalCardsJsonV310].cards.size should be (0)

      // val requestGetWihtWrongAccountId = (v3_1_0_Request / "management"/"banks" / testBank.value / "cards").GET <@ user1 <<? List(("account_id","12323"))
      // Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canGetCardsForBank.toString)
      // val responseGetWihtWrongAccountId = makeGetRequest(requestGetWihtWrongAccountId)
      // And("We should get 200 and updated card data")
      // responseGetWihtWrongAccountId.code should equal(200)
      // responseGetWihtWrongAccountId.body.extract[PhysicalCardsJsonV310].cards.size should be (0)

      // val requestGetWihtProperAccountId = (v3_1_0_Request / "management"/"banks" / testBank.value / "cards").GET <@ user1 <<? List(("account_id",testAccountId1.value))
      // val responseGetWihtProperAccountId = makeGetRequest(requestGetWihtProperAccountId)
      // And("We should get 200 and updated card data")
      // responseGetWihtProperAccountId.code should equal(200)
      // responseGetWihtProperAccountId.body.extract[PhysicalCardsJsonV310].cards.size should be (1)
      // responseGetWihtProperAccountId.body.extract[PhysicalCardsJsonV310].cards.head should be (cardJsonV31)

      // val requestGetWihtProperCustomterId = (v3_1_0_Request / "management"/"banks" / testBank.value / "cards").GET <@ user1 <<? List(("customer_id",customerId),("account_id",testAccountId1.value))
      // val responseGetWihtProperCustomterId = makeGetRequest(requestGetWihtProperCustomterId)
      // And("We should get 200 and updated card data")
      // responseGetWihtProperCustomterId.code should equal(200)
      // responseGetWihtProperCustomterId.body.extract[PhysicalCardsJsonV310].cards.size should be (1)
      // responseGetWihtProperCustomterId.body.extract[PhysicalCardsJsonV310].cards.head should be (cardJsonV31)

      // Then("We test the getCard by cardId")
      // val cardId = cardJsonV31.card_id
      // val requestGetCard = (v3_1_0_Request / "management"/"banks" / testBank.value / "cards" / cardId).GET <@ (user1)
      // val responseGetCard = makeGetRequest(requestGetCard)
      // And("We should get 200 and updated card data")
      // responseGetCard.code should equal(200)
      // responseGetCard.body.extract[PhysicalCardWithAttributesJsonV310].bank_id should be (cardJsonV31.bank_id)
      // responseGetCard.body.extract[PhysicalCardWithAttributesJsonV310].allows should be (cardJsonV31.allows)
      // responseGetCard.body.extract[PhysicalCardWithAttributesJsonV310].card_number should be (cardJsonV31.card_number)

      // Then("We test the update card by cardId")
      // val updatedCardJson = properCardJson.copy(name_on_card = "testName1")
      // Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canUpdateCardsForBank.toString)
      // val requestUpdateCard = (v3_1_0_Request / "management"/"banks" / testBank.value / "cards" / cardId).PUT <@ (user1)
      // val responseUpdateCard = makePutRequest(requestUpdateCard, write(updatedCardJson))
      // And("We should get 200 and updated card data")
      // responseUpdateCard.code should equal(200)
      // responseUpdateCard.body.extract[PhysicalCardJsonV310] should be (cardJsonV31.copy(name_on_card = "testName1"))

      // Then("We test the getCard by cardId again to make sure, card has been updated.")
      // val requestGetCardAfterUpdated = (v3_1_0_Request / "management"/"banks" / testBank.value / "cards" / cardId).GET <@ (user1)
      // val responseGetCardAfterUpdated = makeGetRequest(requestGetCardAfterUpdated)
      // And("We should get 200 and updated card data")
      // responseGetCardAfterUpdated.code should equal(200)
      // responseGetCardAfterUpdated.body.extract[PhysicalCardWithAttributesJsonV310].card_type should be (cardJsonV31.copy(name_on_card = "testName1").card_type)
      // responseGetCardAfterUpdated.body.extract[PhysicalCardWithAttributesJsonV310].card_number should be (cardJsonV31.copy(name_on_card = "testName1").card_number)
      // responseGetCardAfterUpdated.body.extract[PhysicalCardWithAttributesJsonV310].card_type should be (cardJsonV31.copy(name_on_card = "testName1").card_type)
      
      
      // Then("We test the delete card by cardId")
      // Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canDeleteCardsForBank.toString)
      // val requestDeleteCard = (v3_1_0_Request / "management"/"banks" / testBank.value / "cards" / cardId).DELETE <@ (user1)
      // val responseDeleteCard = makeDeleteRequest(requestDeleteCard)
      // And("We should get 204 and card has been delete")
      // responseDeleteCard.code should equal(204)

      // Then("We test the getCard by cardId again to make sure, card has been deleted.")
      // val requestGetCardAfterDelete = (v3_1_0_Request / "management"/"banks" / testBank.value / "cards" / cardId).GET <@ (user1)
      // val responseGetCardAfterDelete = makeGetRequest(requestGetCardAfterDelete)
      // And("We could not find the card and get proper error ")
      // responseGetCardAfterDelete.code should equal(400)
      // responseGetCardAfterDelete.body.toString contains(s"$CardNotFound")

      // Then("We test the getCards again to make sure card has been deleted")
      // val responseGetCardsAfterdelete = makeGetRequest(requestGetWihtProperCustomterId)
      // And("We should get 200 and updated card data")
      // responseGetCardsAfterdelete.code should equal(200)
      // responseGetCardsAfterdelete.body.extract[PhysicalCardsJsonV310].cards.size should be (0)

      
    // }
  // }

  Feature("Get, update and delete a Card (the card is created through v5.1.0)") {
    Scenario("We read, filter, update and delete a card",
      ApiEndpointGetCardsForBank, ApiEndpointGetCardForBank, ApiEndpointUpdatedCardForBank,
      ApiEndpointDeleteCardForBank, VersionOfApi) {
      Given("A customer and a card at the test bank")
      val testBank = testBankId1
      Entitlement.entitlement.vend.addEntitlement(testBank.value, resourceUser1.userId, CanCreateCustomer.toString)
      val customerId = makePostRequest(
        (baseRequest / "obp" / "v5.1.0" / "banks" / testBank.value / "customers").POST <@ (user1),
        write(SwaggerDefinitionsJSON.postCustomerJsonV310)).body.extractAs[CustomerJsonV310].customer_id
      val properCardJson = createPhysicalCardJsonV310.copy(account_id = testAccountId1.value, issue_number = "123", customer_id = customerId)
      Entitlement.entitlement.vend.addEntitlement(testBank.value, resourceUser1.userId, ApiRole.canCreateCardsForBank.toString)
      val cardId = createCardViaKeptVersion(testBank.value, properCardJson)

      Then("getCards filters by customer and by account")
      Entitlement.entitlement.vend.addEntitlement(testBank.value, resourceUser1.userId, ApiRole.canGetCardsForBank.toString)
      def getCards(params: List[(String, String)]) =
        makeGetRequest((v3_1_0_Request / "management" / "banks" / testBank.value / "cards").GET <@ user1 <<? params)
      val wrongCustomer = getCards(List(("customer_id", "12323")))
      wrongCustomer.code should equal(200)
      wrongCustomer.body.extractAs[PhysicalCardsJsonV310].cards.size should be (0)
      val wrongAccount = getCards(List(("account_id", "12323")))
      wrongAccount.code should equal(200)
      wrongAccount.body.extractAs[PhysicalCardsJsonV310].cards.size should be (0)
      val byAccount = getCards(List(("account_id", testAccountId1.value)))
      byAccount.code should equal(200)
      byAccount.body.extractAs[PhysicalCardsJsonV310].cards.map(_.card_id) should be (List(cardId))
      val byCustomerAndAccount = getCards(List(("customer_id", customerId), ("account_id", testAccountId1.value)))
      byCustomerAndAccount.code should equal(200)
      byCustomerAndAccount.body.extractAs[PhysicalCardsJsonV310].cards.map(_.card_id) should be (List(cardId))

      Then("getCard returns the card")
      val cardRequest = v3_1_0_Request / "management" / "banks" / testBank.value / "cards" / cardId
      val responseGetCard = makeGetRequest(cardRequest.GET <@ (user1))
      responseGetCard.code should equal(200)
      val card = responseGetCard.body.extractAs[PhysicalCardWithAttributesJsonV310]
      card.bank_id should be (testBank.value)
      card.card_number should be (properCardJson.card_number)
      card.allows should be (properCardJson.allows)
      card.name_on_card should be (properCardJson.name_on_card)

      Then("updateCard changes the name on the card")
      Entitlement.entitlement.vend.addEntitlement(testBank.value, resourceUser1.userId, ApiRole.canUpdateCardsForBank.toString)
      val responseUpdateCard = makePutRequest(cardRequest.PUT <@ (user1), write(properCardJson.copy(name_on_card = "testName1")))
      responseUpdateCard.code should equal(200)
      responseUpdateCard.body.extractAs[PhysicalCardJsonV310].name_on_card should be ("testName1")
      val afterUpdate = makeGetRequest(cardRequest.GET <@ (user1))
      afterUpdate.code should equal(200)
      afterUpdate.body.extractAs[PhysicalCardWithAttributesJsonV310].name_on_card should be ("testName1")
      afterUpdate.body.extractAs[PhysicalCardWithAttributesJsonV310].card_number should be (properCardJson.card_number)

      Then("deleteCard removes the card")
      Entitlement.entitlement.vend.addEntitlement(testBank.value, resourceUser1.userId, ApiRole.canDeleteCardsForBank.toString)
      makeDeleteRequest(cardRequest.DELETE <@ (user1)).code should equal(204)
      val afterDelete = makeGetRequest(cardRequest.GET <@ (user1))
      afterDelete.code should equal(400)
      afterDelete.body.toString contains (s"$CardNotFound") should be (true)
      val cardsAfterDelete = getCards(List(("customer_id", customerId), ("account_id", testAccountId1.value)))
      cardsAfterDelete.code should equal(200)
      cardsAfterDelete.body.extractAs[PhysicalCardsJsonV310].cards.size should be (0)
    }
  }

  Feature("Delete Card checks only the delete role") {
    Scenario("A user with CanDeleteCardsForBank alone deletes a card", ApiEndpointDeleteCardForBank, VersionOfApi) {
      Given("A card created by user1")
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, CanCreateCustomer.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canCreateCardsForBank.toString)
      val customerId = makePostRequest(
        (baseRequest / "obp" / "v5.1.0" / "banks" / testBankId1.value / "customers").POST <@ (user1),
        write(SwaggerDefinitionsJSON.postCustomerJsonV310)
      ).body.extractAs[CustomerJsonV310].customer_id
      val cardJson = createPhysicalCardJsonV310.copy(account_id = testAccountId1.value, issue_number = "123", customer_id = customerId)
      val cardId = createCardViaKeptVersion(testBankId1.value, cardJson)
      val requestDelete = (v3_1_0_Request / "management" / "banks" / testBankId1.value / "cards" / cardId).DELETE <@ (user2)

      When("user2 holds only CanCreateCardsForBank")
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser2.userId, ApiRole.canCreateCardsForBank.toString)
      val responseCreateRoleOnly = makeDeleteRequest(requestDelete)
      Then("the delete is refused for the missing delete role")
      responseCreateRoleOnly.code should equal(403)
      responseCreateRoleOnly.body.toString should include(ApiRole.canDeleteCardsForBank.toString)

      When("user2 holds only CanDeleteCardsForBank")
      Entitlement.entitlement.vend.deleteEntitlement(
        Entitlement.entitlement.vend.getEntitlement(testBankId1.value, resourceUser2.userId, ApiRole.canCreateCardsForBank.toString))
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser2.userId, ApiRole.canDeleteCardsForBank.toString)
      val responseDelete = makeDeleteRequest(requestDelete)
      Then("the card is deleted")
      responseDelete.code should equal(204)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canGetCardsForBank.toString)
      makeGetRequest((v3_1_0_Request / "management" / "banks" / testBankId1.value / "cards" / cardId).GET <@ (user1))
        .body.toString should include(CardNotFound)
    }
  }

  Feature("A card's PIN resets are its own") {
    Scenario("Two cards get a PIN reset on the same date", ApiEndpointGetCardForBank, VersionOfApi) {
      Given("A card with a PIN reset on the example date")
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, CanCreateCustomer.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canCreateCardsForBank.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canGetCardsForBank.toString)
      val customerId = makePostRequest(
        (baseRequest / "obp" / "v5.1.0" / "banks" / testBankId1.value / "customers").POST <@ (user1),
        write(SwaggerDefinitionsJSON.postCustomerJsonV310)
      ).body.extractAs[CustomerJsonV310].customer_id
      val pinReset = SwaggerDefinitionsJSON.pinResetJSON
      val firstJson = createPhysicalCardJsonV310.copy(account_id = testAccountId1.value, issue_number = "123",
        customer_id = customerId, pin_reset = List(pinReset.copy(reason_requested = "FORGOT")))
      val firstCardId = createCardViaKeptVersion(testBankId1.value, firstJson)

      When("another card is created with a PIN reset on the same date for another reason")
      val secondJson = firstJson.copy(card_number = "4111111111111112", serial_number = "pin-reset-2",
        pin_reset = List(pinReset.copy(reason_requested = "GOOD_SECURITY_PRACTICE")))
      val secondCardId = createCardViaKeptVersion(testBankId1.value, secondJson)

      Then("each card keeps its own PIN reset")
      def pinResetReasons(cardId: String) =
        makeGetRequest((v3_1_0_Request / "management" / "banks" / testBankId1.value / "cards" / cardId).GET <@ (user1))
          .body.extractAs[PhysicalCardWithAttributesJsonV310].pin_reset.map(_.reason_requested)
      pinResetReasons(firstCardId) should be (List("FORGOT"))
      pinResetReasons(secondCardId) should be (List("GOOD_SECURITY_PRACTICE"))
    }
  }

}

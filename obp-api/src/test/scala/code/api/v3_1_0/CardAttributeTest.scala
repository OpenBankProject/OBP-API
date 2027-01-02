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
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.createPhysicalCardJsonV310
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.CanCreateCustomer
import code.api.util.ApiRole
// for the 403 scenarios: the error body and its message
import code.api.util.ErrorMessages.{CardAttributeNotFound, UserHasMissingRoles}
import com.openbankproject.commons.model.ErrorMessage
import code.api.v3_1_0.Http4s310.Implementations3_1_0
import code.cardattribute.DoobieCardAttributeProvider
import code.cards.MappedPhysicalCard
import code.model.dataAccess.MappedBankAccount
import com.openbankproject.commons.model.BankId
import com.openbankproject.commons.model.enums.CardAttributeType
import net.liftweb.util.Helpers.randomString
import scala.concurrent.Await
import scala.concurrent.duration.Duration
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag
import code.api.util.http4s.Http4sResourceDocAggregation

class CardAttributeTest extends V310ServerSetup with DefaultUsers {

  object VersionOfApi extends Tag(ApiVersion.v3_1_0.toString)
  object ApiEndpointAddCardForBank extends Tag("addCardForBank")
  object ApiEndpointDeleteCardForBank extends Tag(nameOf(Implementations3_1_0.createCardAttribute))
  
  
  Feature("test Card APIs") {
    Scenario("We will create Card with many error cases", 
      ApiEndpointAddCardForBank, 
      ApiEndpointDeleteCardForBank, 
      VersionOfApi
    ) {
      Given("The test bank and test account")
      val testBank = testBankId1
      val testAccount = testAccountId1
      val dummyCard = createPhysicalCardJsonV310
      
      And("We need to prepare the Customer Info")

      Then("We prepare the Customer data")
      val requestForCreateCustomer = (baseRequest / "obp" / "v5.1.0" / "banks" / testBankId1.value / "customers").POST <@(user1)
      val postCustomerJson = SwaggerDefinitionsJSON.postCustomerJsonV310
      Entitlement.entitlement.vend.addEntitlement(testBank.value, resourceUser1.userId, CanCreateCustomer.toString)
      val responseCustomer310 = makePostRequest(requestForCreateCustomer, write(postCustomerJson))
      val customerId = responseCustomer310.body.extractAs[CustomerJsonV310].customer_id
      
      val properCardJson = dummyCard.copy(account_id = testAccount.value, issue_number = "123", customer_id = customerId)

      Then(s"We grant the user ${ApiRole.canCreateCardsForBank} role")
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canCreateCardsForBank.toString)
      // v3.1.0 addCardForBank is commented out, so the card is created through v5.1.0. Its fields
      // are not checked here: this suite is about card attributes.
      val cardId = createCardViaKeptVersion(testBank.value, properCardJson)
      // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
      // Commented out: these checks covered the v3.1.0 addCardForBank response, which only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
      // val requestForCreateCard = (v3_1_0_Request / "management" /"banks" / testBank.value / "cards" ).POST <@ (user1)
      // Then(s"We test the success case, prepare all stuff.")
      // val responseProper = makePostRequest(requestForCreateCard, write(properCardJson))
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
      //   properCardJson.replacement match {
      //     case Some(x) => x
      //     case None => null
      //   }
      // }
      // cardJsonV31.pin_reset.toString() should be(properCardJson.pin_reset.toString())
      // cardJsonV31.collected should be {
      //   properCardJson.collected match {
      //     case Some(x) => x
      //     case None => null
      //   }
      // }
      // cardJsonV31.posted should be {
      //   properCardJson.posted match {
      //     case Some(x) => x
      //     case None => null
      //   }
      // }

      Then(s"We call the create card attribute")
      val requestForCreateCardAttribute = (v3_1_0_Request / "management"/ "banks" / testBankId1.value / "cards" /cardId /"attribute").POST <@(user1)
      val properCreateCardAttributeJson = Http4sResourceDocAggregation.v310.filter(_.partialFunctionName==nameOf(Implementations3_1_0.createCardAttribute)).head.exampleRequestBody.asInstanceOf[CardAttributeJson]
      val responseForCreateCardAttribute = makePostRequest(requestForCreateCardAttribute, write(properCreateCardAttributeJson))
      responseForCreateCardAttribute.code should be (201)
      responseForCreateCardAttribute.body.toString contains (properCreateCardAttributeJson.name) should be (true)
      responseForCreateCardAttribute.body.toString contains (properCreateCardAttributeJson.value) should be (true)
      responseForCreateCardAttribute.body.toString contains (properCreateCardAttributeJson.`type`) should be (true)

    }
  }

  // a logged-in user with no card role at the bank must not write or overwrite that bank's card attributes
  Feature("Card attributes need a card role at the bank") {
    val cardAttributeJson = CardAttributeJson("TAX_NUMBER", "STRING", "123")

    Scenario("Create Card Attribute without CanCreateCardsForBank", ApiEndpointDeleteCardForBank, VersionOfApi) {
      When("user2, who has no role at the bank, posts a card attribute")
      val request = (v3_1_0_Request / "management" / "banks" / testBankId1.value / "cards" / "any-card-id" / "attribute").POST <@ (user2)
      val response = makePostRequest(request, write(cardAttributeJson))
      Then("We should get a 403 naming the missing role")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should equal(UserHasMissingRoles + ApiRole.canCreateCardsForBank)
    }

    Scenario("Update Card Attribute without CanUpdateCardsForBank", VersionOfApi) {
      When("user2, who has no role at the bank, puts a card attribute")
      val request = (v3_1_0_Request / "management" / "banks" / testBankId1.value / "cards" / "any-card-id" / "attributes" / "any-attribute-id").PUT <@ (user2)
      val response = makePutRequest(request, write(cardAttributeJson))
      Then("We should get a 403 naming the missing role")
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should equal(UserHasMissingRoles + ApiRole.canUpdateCardsForBank)
    }

    Scenario("Update Card Attribute refuses an attribute of another bank's card", VersionOfApi) {
      Given("a card at the bank in the path, and an attribute of a card at another bank")
      val account = MappedBankAccount.find(testBankId1.value, testAccountId1.value)
        .openOrThrowException("test account not found")
      val cardId = MappedPhysicalCard.insert(
        cardId = randomString(10), bankId = testBankId1.value, bankCardNumber = randomString(16),
        cardType = "Debit", nameOnCard = "", issueNumber = "", serialNumber = randomString(10),
        validFrom = new java.util.Date(), expires = new java.util.Date(), enabled = true,
        cancelled = false, onHotList = false, technology = "", networks = "", allows = "",
        accountKey = account.accountPrimaryKey, replacementDate = None, replacementReason = None,
        collected = None, posted = None, customerId = "", cvv = "", brand = "").cardId
      val otherCardId = randomString(10)
      val attributeId = Await.result(
        DoobieCardAttributeProvider.createOrUpdateCardAttribute(
          Some(testBankId2), Some(otherCardId), None, "TAX_NUMBER", CardAttributeType.STRING, "123"),
        Duration(30, "seconds")).openOrThrowException("the test attribute could not be created")
        .cardAttributeId.getOrElse("")
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canUpdateCardsForBank.toString)

      When("user1, with the role at the bank in the path, puts that attribute through their own card")
      val request = (v3_1_0_Request / "management" / "banks" / testBankId1.value / "cards" / cardId / "attributes" / attributeId).PUT <@ (user1)
      val response = makePutRequest(request, write(CardAttributeJson("TAX_NUMBER", "STRING", "999")))

      Then("We should get a 404 and the attribute is left as it was")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(CardAttributeNotFound)
      val kept = Await.result(DoobieCardAttributeProvider.getCardAttributeById(attributeId), Duration(30, "seconds"))
        .openOrThrowException("attribute not found")
      kept.cardId should equal(Some(otherCardId))
      kept.bankId should equal(Some(testBankId2))
      kept.value should equal("123")
    }
  }

  Feature("Deleting a card deletes its attributes") {
    Scenario("Delete Card removes the attributes of the card", ApiEndpointDeleteCardForBank, VersionOfApi) {
      Given("a card with an attribute")
      val account = MappedBankAccount.find(testBankId1.value, testAccountId1.value)
        .openOrThrowException("test account not found")
      val cardId = MappedPhysicalCard.insert(
        cardId = code.api.util.APIUtil.generateUUID(), bankId = testBankId1.value,
        bankCardNumber = randomString(16), cardType = "", nameOnCard = "", issueNumber = "",
        serialNumber = randomString(10), validFrom = new java.util.Date(), expires = new java.util.Date(),
        enabled = false, cancelled = false, onHotList = false, technology = "", networks = "", allows = "",
        accountKey = account.accountPrimaryKey, replacementDate = None, replacementReason = None,
        collected = None, posted = None, customerId = "", cvv = "", brand = ""
      ).cardId
      Await.result(DoobieCardAttributeProvider.createOrUpdateCardAttribute(
        Some(BankId(testBankId1.value)), Some(cardId), None, "TAX_NUMBER", CardAttributeType.STRING, "123"),
        Duration.Inf).openOrThrowException("the card attribute must be created")

      When("the card is deleted")
      // the Resource Doc of Delete Card names CanCreateCardsForBank as well as CanDeleteCardsForBank
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canCreateCardsForBank.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canDeleteCardsForBank.toString)
      val response = makeDeleteRequest((v3_1_0_Request / "management" / "banks" / testBankId1.value / "cards" / cardId).DELETE <@ (user1))

      Then("We should get a 204 and no attribute of the card is left")
      response.code should equal(204)
      MappedPhysicalCard.findByBankAndCardId(testBankId1.value, cardId).isDefined should equal(false)
      Await.result(DoobieCardAttributeProvider.getCardAttributesFromProvider(cardId), Duration.Inf).openOr(Nil) shouldBe empty
    }
  }
}

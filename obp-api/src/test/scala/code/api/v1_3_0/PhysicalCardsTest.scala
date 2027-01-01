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

package code.api.v1_3_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import java.util.Date
import org.json4s.jvalue2extractable
import code.api.util.APIUtil.OAuth._
import code.api.util.{APIUtil, ApiRole, CallContext, OBPQueryParam}
import code.bankconnectors.Connector
import code.entitlement.Entitlement
import code.setup.{DefaultConnectorTestSetup, DefaultUsers, ServerSetup}
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.model._
import net.liftweb.common.{Box, Full}

import scala.concurrent.Future
import com.openbankproject.commons.ExecutionContext.Implicits.global
import org.json4s.jvalue2extractable

class PhysicalCardsTest extends ServerSetup with DefaultUsers with DefaultConnectorTestSetup {

  def v1_3Request = baseRequest / "obp" / "v1.3.0"

  lazy val bank = createBank(APIUtil.defaultBankId)
  lazy val accId = "a-account"
  lazy val accountCurrency = "EUR"
  lazy val account = createAccount(bank.bankId, AccountId(accId), accountCurrency)

  override def beforeAll(): Unit = {
    super.beforeAll()
    //use the mock connector
    Connector.connector.default.set(MockedCardConnector)
  }

  override def afterAll(): Unit = {
    super.afterAll()
    //reset the default connector
    Connector.connector.default.set(Connector.buildOne)
    wipeTestData()
  }

  def createCard(number: String) = PhysicalCard(
    cardId = "",
    bankId = bank.bankId.value,
    bankCardNumber = number,
    cardType = "",
    nameOnCard = "",
    issueNumber = "",
    serialNumber = "",
    validFrom = new Date(),
    expires = new Date(),
    enabled = true,
    cancelled = false,
    onHotList = false,
    technology = "",
    networks = List(),
    allows = List(),
    account = account,
    replacement = None,
    pinResets = Nil,
    collected = None,
    posted = None,
    customerId = "",
  )

  val user1CardAtBank1 = createCard("1")
  val user1CardAtBank2 = createCard("2")
  val user2CardAtBank1 = createCard("a")
  val user2CardAtBank2 = createCard("b")

  val user1AllCards = List(user1CardAtBank1, user1CardAtBank2)
  val user2AllCards = List(user2CardAtBank1, user2CardAtBank2)

  val user1CardsForOneBank = List(user1CardAtBank1)
  val user2CardsForOneBank = List(user2CardAtBank1)

  object MockedCardConnector extends Connector with MdcLoggable {

    implicit override val nameOfConnector: String = "MockedCardConnector"


    override def getBankLegacy(bankId: BankId, callContext: Option[CallContext]): net.liftweb.common.Full[(com.openbankproject.commons.model.Bank, Option[code.api.util.CallContext])] = Full(bank, callContext)

    override def getBank(bankId: BankId, callContext: Option[CallContext]): scala.concurrent.Future[net.liftweb.common.Full[(com.openbankproject.commons.model.Bank, Option[code.api.util.CallContext])]] = Future {
      getBankLegacy(bankId, callContext)
    }
    
    //these methods are required in this test, there is no need to extends connector.
    override def getPhysicalCardsForUser(user: User, callContext: Option[CallContext]): scala.concurrent.Future[(net.liftweb.common.Full[List[com.openbankproject.commons.model.PhysicalCard]], Option[code.api.util.CallContext])] = {
      val cardList = if (user == resourceUser1) {
        user1AllCards
      } else if (user == resourceUser2) {
        user2AllCards
      } else {
        List()
      }
      Future(Full(cardList), callContext)
    }

    override def getPhysicalCardsForBank(bank: Bank, user: User, queryParams: List[OBPQueryParam], callContext: Option[CallContext]): scala.concurrent.Future[(net.liftweb.common.Full[List[com.openbankproject.commons.model.PhysicalCard]], Option[code.api.util.CallContext])] = Future {
      val cardList = if (user == resourceUser1) {
        user1CardsForOneBank
      } else if (user == resourceUser2) {
        user2CardsForOneBank
      } else {
        List()
      }
      Full(cardList)
    }.map((_, callContext))
  }

  Feature("Getting details of physical cards") {

    Scenario("A user wants to get details of all their cards across all banks") {
      When("A user requests their cards")

      val request = (v1_3Request / "cards").GET <@ (user1)
      val response = makeGetRequest(request)

      Then("We should get a 200")
      response.code should equal(200)

      //dummy connector above tells us we should get back user1AllCards
      //we are just testing that the api calls the connector properly
      And("We should get the correct cards")
      val expectedCardNumbers = user1AllCards.map(_.bankCardNumber)
      val json = response.body.extractAs[PhysicalCardsJSON]
      val returnedCardNumbers = json.cards.map(_.bank_card_number)

      returnedCardNumbers should equal(expectedCardNumbers)
    }

    Scenario("A user wants to get details of all their cards issued by a single bank") {
      When("A user requests their cards")

      //our dummy connector doesn't care about the value of the bank id, so we can just use "somebank"
      val request = (v1_3Request / "banks" / bank.bankId.value / "cards").GET <@ (user1)
      val response1 = makeGetRequest(request)

      Then("We should get a 403")
      response1.code should equal(403)

      When("We add one required entitlement")
      Entitlement.entitlement.vend.addEntitlement(bank.bankId.value, resourceUser1.userId, ApiRole.CanGetCardsForBank.toString)
      val response = makeGetRequest(request)
      
      
      Then("We should get a 200")
      response.code should equal(200)

      //dummy connector above tells us we should get back user1CardsForOneBank
      //we are just testing that the api calls the connector properly
      And("We should get the correct cards")

      val expectedCardNumbers = user1CardsForOneBank.map(_.bankCardNumber)
      val json = response.body.extractAs[PhysicalCardsJSON]
      val returnedCardNumbers = json.cards.map(_.bank_card_number)

      returnedCardNumbers should equal(expectedCardNumbers)
    }

  }


}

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

package code.api.v2_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.CanCreateTransactionType
import code.api.util.{APIUtil, ApiRole, ErrorMessages}
import code.api.v2_0_0.{TransactionTypeJsonV200, TransactionTypesJsonV200}
import code.api.v2_0_0.Http4s200.Implementations2_0_0
import code.api.v2_1_0.Http4s210.Implementations2_1_0
import code.setup.DefaultUsers
import code.TransactionTypes.TransactionType.TransactionTypeProvider
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{AmountOfMoneyJsonV121, ErrorMessage, TransactionTypeId}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization._
import org.scalatest.Tag
import code.api.util.DoobieUtil
import doobie.implicits._

/**
  * Created by zhanghongwei on 17/11/16.
  */
class CreateTransactionTypeTest extends V210ServerSetup with DefaultUsers {

  object VersionOfApi extends Tag(ApiVersion.v2_0_0.toString)
  object VersionOfApi210 extends Tag(ApiVersion.v2_1_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations2_0_0.getTransactionTypes))
  object ApiEndpoint2 extends Tag(nameOf(Implementations2_1_0.createTransactionType))

  lazy val transactionTypeJSON = TransactionTypeJsonV200(
    TransactionTypeId("1"), //mockTransactionTypeId,
    testBankId1.value,
    "1", //short_code
    "This is for test ", //summary,
    "Many data here", //description,
    AmountOfMoneyJsonV121("EUR", "0"))

  override def beforeAll(): Unit = {
    super.beforeAll()
  }

  override def afterAll(): Unit = {
    super.afterAll()
    // The Lift entity is gone; the table is Doobie/Flyway-owned now.
    DoobieUtil.runUpdate(sql"DELETE FROM mappedtransactiontype".update.run)
  }

  Feature("Assuring that endpoint 'Create Transaction Type at bank' works as expected - v2.1.0") {

    Scenario("We try to put data without Authentication - Create Transaction Type...", VersionOfApi210, ApiEndpoint2) {
      When("We make the request")
      val requestPut = (v2_1Request / "banks" / testBankId1.value / "transaction-types").PUT <@ (user1)
      val responsePut = makePutRequest(requestPut, write(transactionTypeJSON))
      Then("We should get a 400")
      responsePut.code should equal(400)
      And("We should get a message: " + ErrorMessages.InsufficientAuthorisationToCreateTransactionType)
      responsePut.body.extractAs[ErrorMessage].message should equal (ErrorMessages.InsufficientAuthorisationToCreateTransactionType)
    }

    Scenario("We try to get all roles with Authentication - Create Transaction Type...", VersionOfApi, ApiEndpoint1, VersionOfApi210, ApiEndpoint2) {
      Given("The Authentication")
      setCanCreateTransactionType

      When("We make the request")
      val requestPut = (v2_1Request / "banks" / testBankId1.value / "transaction-types").PUT <@ (user1)
      val responsePut = makePutRequest(requestPut, write(transactionTypeJSON))

      And("We should get a 200")
      responsePut.code should equal(200)

      When("We make the request")
      val requestGet = (v2_1Request / "banks" / testBankId1.value / "transaction-types").GET <@ (user1)
      val responseGet = makeGetRequest(requestGet)

      And("We should get a 200")
      responseGet.code should equal(200)
      responseGet.body.extractAs[TransactionTypesJsonV200].transaction_types.size should equal(1)
    }
  }

  Feature("Assuring We pass the Authentication - Create Transaction Type... - v2.1.0") {

    Scenario("We try to insert and update data, call 'Create Transaction Type offered by the bank' correctly ", VersionOfApi210, ApiEndpoint2) {
      Given("The Authentication")
      setCanCreateTransactionType

      Then("We make the request")
      val requestPut1 = (v2_1Request / "banks" / testBankId1.value / "transaction-types").PUT <@ (user1)
      val responsePut1 = makePutRequest(requestPut1, write(transactionTypeJSON))

      And("We should get a 200")
      responsePut1.code should equal(200)

      Then("update input value and We make the request")
      lazy val transactionTypeJSON2 = TransactionTypeJsonV200(
        TransactionTypeId("1"), //mockTransactionTypeId,
        testBankId1.value,
        "1", //short_code
        "change here  ", //summary,
        "Many data here", //description,
        AmountOfMoneyJsonV121("EUR", "0"))

      val requestPut = (v2_1Request / "banks" / testBankId1.value / "transaction-types").PUT <@ (user1)
      val responsePut = makePutRequest(requestPut, write(transactionTypeJSON2))

      And("We should get a 200")
      responsePut.code should equal(200)
    }

    Scenario("We try to insert and update error, call 'Create Transaction Type offered by the bank' correctly ", VersionOfApi210, ApiEndpoint2) {
      Given("The Authentication")
      setCanCreateTransactionType

      Then("insert some data and We make the request")
      val requestPut1 = (v2_1Request / "banks" / testBankId1.value / "transaction-types").PUT <@ (user1)
      val responsePut1 = makePutRequest(requestPut1, write(transactionTypeJSON))

      And("We should get a 200")
      responsePut1.code should equal(200)

      Then("insert new data and We make the request")
      lazy val transactionTypeJSON1 = TransactionTypeJsonV200(
        TransactionTypeId("3"), //mockTransactionTypeId,
        testBankId1.value,
        "1", //short_code
        "1  ", //summary,
        "1", //description,
        AmountOfMoneyJsonV121("EUR", "0"))

      val requestPut2 = (v2_1Request / "banks" / testBankId1.value / "transaction-types").PUT <@ (user1)
      val responsePut2 = makePutRequest(requestPut2, write(transactionTypeJSON1))

      And("We should get a 400")
      responsePut2.code should equal(400)
      And("We should get a message: " + ErrorMessages.CreateTransactionTypeInsertError)
      responsePut2.body.extractAs[ErrorMessage].message should startWith (ErrorMessages.CreateTransactionTypeInsertError)


      Then("insert new data and We make the request")
      lazy val transactionTypeJSON2 = TransactionTypeJsonV200(
        TransactionTypeId("1"), //mockTransactionTypeId,
        testBankId1.value, // the BANK_ID in the URL, so the bad currency, not the bank check, makes the update fail
        "1", //short_code
        "1  ", //summary,
        "1", //description,
        AmountOfMoneyJsonV121("EUReeeeeeee", "0"))

      val requestPut3 = (v2_1Request / "banks" / testBankId1.value / "transaction-types").PUT <@ (user1)
      val responsePut3 = makePutRequest(requestPut3, write(transactionTypeJSON2))

      And("We should get a 400")
      responsePut3.code should equal(400)
      And("We should get a message: " + ErrorMessages.CreateTransactionTypeUpdateError)
      responsePut3.body.extractAs[ErrorMessage].message should startWith (ErrorMessages.CreateTransactionTypeUpdateError)
    }

    // the Role is at the BANK_ID in the URL, so a body naming another bank must be refused
    Scenario("We try to create a Transaction Type at another bank than the one in the URL", VersionOfApi210, ApiEndpoint2) {
      Given("The Authentication at testBankId1 only")
      setCanCreateTransactionType

      When("We make the request with testBankId2 in the body")
      val otherBankJSON = transactionTypeJSON.copy(id = TransactionTypeId("other-bank-new"), bank_id = testBankId2.value)
      val requestPut = (v2_1Request / "banks" / testBankId1.value / "transaction-types").PUT <@ (user1)
      val responsePut = makePutRequest(requestPut, write(otherBankJSON))

      Then("We should get a 400")
      responsePut.code should equal(400)
      responsePut.body.extractAs[ErrorMessage].message should startWith (ErrorMessages.InvalidJsonValue)
      And("No Transaction Type was created")
      transactionTypeCount("other-bank-new") should equal(0)
    }

    // an existing type is updated by id, so the id of another bank's type must be refused
    Scenario("We try to overwrite a Transaction Type of another bank by its id", VersionOfApi210, ApiEndpoint2) {
      Given("A Transaction Type at testBankId2, and the Authentication at testBankId1 only")
      val otherBankType = transactionTypeJSON.copy(id = TransactionTypeId("other-bank-existing"), bank_id = testBankId2.value, short_code = "other")
      TransactionTypeProvider.vend.createOrUpdateTransactionType(otherBankType).isDefined should equal(true)
      setCanCreateTransactionType

      When("We make the request at testBankId1 with that id")
      val takeOver = otherBankType.copy(bank_id = testBankId1.value, summary = "taken over")
      val requestPut = (v2_1Request / "banks" / testBankId1.value / "transaction-types").PUT <@ (user1)
      val responsePut = makePutRequest(requestPut, write(takeOver))

      Then("We should get a 400")
      responsePut.code should equal(400)
      responsePut.body.extractAs[ErrorMessage].message should startWith (ErrorMessages.InvalidJsonValue)
      And("The other bank's Transaction Type is unchanged")
      val stored = TransactionTypeProvider.vend.getTransactionType(otherBankType.id).openOrThrowException("type exists")
      stored.bankId.value should equal(testBankId2.value)
      stored.summary should equal(otherBankType.summary)
    }
  }
  /** How many stored Transaction Types carry this id, read off the table. */
  private def transactionTypeCount(transactionTypeId: String): Int =
    DoobieUtil.runQuery(
      sql"SELECT COUNT(*) FROM mappedtransactiontype WHERE mtransactiontypeid = $transactionTypeId"
        .query[Int].unique)

  /**
    * set CanCreateTransactionType Entitlements to user1
    */
  def setCanCreateTransactionType: Unit = {
    addEntitlement(testBankId1.value, resourceUser1.userId, CanCreateTransactionType.toString)
    Then("We add entitlement to user1")
    val hasEntitlement = APIUtil.hasEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.canCreateTransactionType)
    hasEntitlement should equal(true)
  }
}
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

package code.crm

import java.util.Date

import code.setup.{DefaultUsers, ServerSetup}
import net.liftweb.mapper.By

class MappedCrmEventProviderTest extends ServerSetup with DefaultUsers {
  
  override def beforeAll() = {
    super.beforeAll()
    MappedCrmEvent.bulkDelete_!!()
  }
  
  override def afterEach() = {
    super.afterEach()
    MappedCrmEvent.bulkDelete_!!()
  }
  
  def createCrmEvent1() = MappedCrmEvent.create
    .mCrmEventId("ASDFIUHUIUYFD444")
    .mBankId(testBankId1.value)
    .mUserId(resourceUser1)
    .mScheduledDate(new Date(12340000))
    .mActualDate(new Date(12340000))
    .mChannel("PHONE")
    .mDetail("Call about mortgage")
    .mResult("No answer")
    .mCategory("Category X")
    .saveMe()

  // Different bank and different user
  def createCrmEvent2() = MappedCrmEvent.create
    .mCrmEventId("YYASDFYYGYHUIURR")
    .mBankId(testBankId2.value)
    .mUserId(resourceUser2)
    .mScheduledDate(new Date(12340000))
    .mActualDate(new Date(12340000))
    .mChannel("PHONE")
    .mDetail("Another Call about mortgage")
    .mResult("No answer again")
    .mCategory("Category X")
    .saveMe()

  def createCrmEvent3() = MappedCrmEvent.create
    .mCrmEventId("HY677SRDD")
    .mBankId(testBankId2.value)
    .mUserId(resourceUser2)
    .mScheduledDate(new Date(12340000))
    .mActualDate(new Date(12340000))
    .mChannel("PHONE")
    .mDetail("Want to save some money?")
    .mResult("Yes, is coming into the Branch")
    .mCategory("Category Y")
    .saveMe()

  Feature("Getting crm events") {

    Scenario("No crm events exist for user and we try to get them") {
      Given("No MappedCrmEvent exists for a user (any bank)")
      MappedCrmEvent.find(By(MappedCrmEvent.mUserId, resourceUser2)).isDefined should equal(false) // (Would find on any bank)

      When("We try to get it by bank and user")
      val foundOpt = MappedCrmEventProvider.getCrmEvents(testBankId1, resourceUser2)
      val foundList = foundOpt.get

      Then("We don't")
      foundList.size should equal(0)
    }

    Scenario("A CrmEvent exists for user and we try to get it") {
      val createdThing1 = createCrmEvent1()
      Given("MappedCrmEvent exists for a user on a bank")
      MappedCrmEvent.find(
        By(MappedCrmEvent.mBankId, testBankId1.toString),
        By(MappedCrmEvent.mUserId, resourceUser1.userPrimaryKey.value)
      ).isDefined should equal(true)

      When("We try to get it by bank and user")
      val foundOpt = MappedCrmEventProvider.getCrmEvents(testBankId1, resourceUser1)

      Then("We do")
      foundOpt.isDefined should equal(true)

      And("It is the right thing")
      val foundThing = foundOpt.get
      foundThing(0) should equal(createdThing1)
    }


    Scenario("No crm events exist for a bank and we try to get them") {
      Given("No MappedCrmEvent exists for a bank")
      MappedCrmEvent.find(By(MappedCrmEvent.mBankId, testBankId1.value)).isDefined should equal(false)

      When("We create on another bank")
      val createdThing = createCrmEvent2()

      When("We try to get it by bank")
      val foundOpt = MappedCrmEventProvider.getCrmEvents(testBankId1)
      val foundList = foundOpt.get

      Then("We don't")
      foundList.size should equal(0)
    }

    Scenario("CrmEvents exist for bank and user and we try to get them") {

      val createdThing2 = createCrmEvent2()
      val createdThing3 = createCrmEvent3()

      Given("MappedCrmEvent exists for a user")
      MappedCrmEvent.find(
        By(MappedCrmEvent.mBankId, testBankId2.toString),
        By(MappedCrmEvent.mUserId, resourceUser2.userPrimaryKey.value)
      ).isDefined should equal(true)

      When("We try to get them")
      val foundOpt = MappedCrmEventProvider.getCrmEvents(testBankId2, resourceUser2)

      Then("We do")
      foundOpt.isDefined should equal(true)

      And("There should be two")
      val foundThings = foundOpt.get
      foundThings.size should equal(2)

      // TODO Check they are the same

    }


  }



}

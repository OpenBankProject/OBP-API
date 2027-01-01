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

package code.api.v1_4_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import com.openbankproject.commons.model.ErrorMessage
import code.api.util.APIUtil.OAuth._
import code.api.util.{ApiRole, ErrorMessages}
import code.api.v1_4_0.JSONFactory1_4_0.{CustomerFaceImageJson, CustomerJsonV140}
import code.api.v2_0_0.{CreateCustomerJson, V200ServerSetup}
import code.customer.CustomerX
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import code.usercustomerlinks.UserCustomerLink
import org.json4s.native.Serialization._

class CustomerTest extends V200ServerSetup with DefaultUsers {

  def createCustomerJson(customerNumber: String) = {
    CreateCustomerJson(
      title = "The title",
      branchId = "The branchId",
      nameSuffix = "The nameSuffix",
      user_id = resourceUser1.userId,
      customer_number = customerNumber,
      legal_name = "Someone",
      mobile_phone_number = "125245",
      email = "hello@hullo.com",
      face_image = CustomerFaceImageJson("www.example.com/person/123/image.png", exampleDate),
      date_of_birth = exampleDate,
      relationship_status = "Single",
      dependants = 1,
      dob_of_dependants = List(exampleDate),
      highest_education_attained = "Bachelor’s Degree",
      employment_status = "Employed",
      kyc_status = true,
      last_ok_date = exampleDate
    )
  }


  override def beforeAll(): Unit = {
    super.beforeAll()
  }

  override def afterAll(): Unit = {
    super.afterAll()
    CustomerX.customerProvider.vend.bulkDeleteCustomers()
    UserCustomerLink.userCustomerLink.vend.bulkDeleteUserCustomerLinks()
  }


  Feature("Assuring that create customer, v1.4.0, feedback and get customer, v1.4.0, feedback are the same") {

    Scenario("There is a user, and the bank in questions has customer info for that user - v1.4.0") {
      Given("The bank in question has customer info")

      val customerPostJSON1 = createCustomerJson(mockCustomerNumber1)
      Then("User is linked to 0 customers")
      UserCustomerLink.userCustomerLink.vend.getUserCustomerLinksByUserId(customerPostJSON1.user_id).size should equal(0)
      val requestPost = (v1_4Request / "banks" / testBankId1.value / "customer").POST <@ (user1)
      val responsePost = makePostRequest(requestPost, write(customerPostJSON1))
      Then("We should get a 403")
      responsePost.code should equal(403)

      When("We add one required entitlement")
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.CanCreateCustomer.toString)
      val responsePost1Entitlement = makePostRequest(requestPost, write(customerPostJSON1))
      Then("We should get a 403")
      responsePost1Entitlement.code should equal(403)

      When("We add all required entitlement")
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, ApiRole.CanCreateUserCustomerLink.toString)
      val responsePost2Entitlement = makePostRequest(requestPost, write(customerPostJSON1))
      Then("We should get a 200")
      responsePost2Entitlement.code should equal(200)
      And("We should get the right information back")
      val infoPost = responsePost2Entitlement.body.extractAs[CustomerJsonV140]

      When("We make the request")
      val requestGet = (v1_4Request / "banks" / testBankId1.value / "customer").GET <@ (user1)
      val responseGet = makeGetRequest(requestGet)

      Then("We should get a 200")
      responseGet.code should equal(200)

      And("We should get the right information back")
      val infoGet = responseGet.body.extractAs[CustomerJsonV140]

      And("POST feedback and GET feedback must be the same")
      infoGet should equal(infoPost)

      And("User is linked to 1 customer")
      UserCustomerLink.userCustomerLink.vend.getUserCustomerLinksByUserId(customerPostJSON1.user_id).size should equal(1)


      When("We try to make the second request with same customer number at same bank")
      val secondResponsePost = makePostRequest(requestPost, write(customerPostJSON1))
      Then("We should get a 400")
      secondResponsePost.code should equal(400)
      And("We should get a message: " + ErrorMessages.CustomerNumberAlreadyExists)
      secondResponsePost.body.extractAs[ErrorMessage].message should startWith (ErrorMessages.CustomerNumberAlreadyExists)
      And("User is linked to 1 customer")
      UserCustomerLink.userCustomerLink.vend.getUserCustomerLinksByUserId(customerPostJSON1.user_id).size should equal(1)

      When("We try to make a request with changed customer number at same bank")
      val customerPostJSON2 = createCustomerJson(mockCustomerNumber2)
      val requestPost2 = (v1_4Request / "banks" / testBankId1.value / "customer").POST <@ (user1)
      val responsePost2 = makePostRequest(requestPost2, write(customerPostJSON2))
      Then("We should get a 200")
      responsePost2.code should equal(200)
      And("User is linked to 2 customers")
      UserCustomerLink.userCustomerLink.vend.getUserCustomerLinksByUserId(customerPostJSON1.user_id).size should equal(2)

      When("We try to make a request with same customer number at different bank")
      Then("first we add all required entitlements")
      Entitlement.entitlement.vend.addEntitlement(testBankId2.value, resourceUser1.userId, ApiRole.CanCreateCustomer.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId2.value, resourceUser1.userId, ApiRole.CanCreateUserCustomerLink.toString)
      val customerPostJSON3 = createCustomerJson(mockCustomerNumber1)
      val requestPost3 = (v1_4Request / "banks" / testBankId2.value / "customer").POST <@ (user1)
      val responsePost3 = makePostRequest(requestPost3, write(customerPostJSON3))
      Then("We should get a 200")
      responsePost3.code should equal(200)
      And("User is linked to 3 customers")
      UserCustomerLink.userCustomerLink.vend.getUserCustomerLinksByUserId(customerPostJSON1.user_id).size should equal(3)

      When("We try to make the second request with same customer number at same bank")
      val secondResponsePost3 = makePostRequest(requestPost3, write(customerPostJSON3))
      Then("We should get a 400")
      secondResponsePost3.code should equal(400)
      And("We should get a message: " + ErrorMessages.CustomerNumberAlreadyExists)
      secondResponsePost3.body.extractAs[ErrorMessage].message should startWith (ErrorMessages.CustomerNumberAlreadyExists)
      And("User is linked to 3 customers")
      UserCustomerLink.userCustomerLink.vend.getUserCustomerLinksByUserId(customerPostJSON3.user_id).size should equal(3)
    }
  }


}

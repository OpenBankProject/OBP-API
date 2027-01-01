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
package code.api.v3_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import com.openbankproject.commons.model.ErrorMessage
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import com.openbankproject.commons.util.ApiVersion
import code.api.util.ErrorMessages._
import code.api.v3_1_0.Http4s310.Implementations3_1_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class TaxResidenceTest extends V310ServerSetup {

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v3_1_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations3_1_0.createTaxResidence))
  object ApiEndpoint2 extends Tag(nameOf(Implementations3_1_0.getTaxResidence))
  object ApiEndpoint3 extends Tag(nameOf(Implementations3_1_0.deleteTaxResidence))

  val postTaxResidenceJson = SwaggerDefinitionsJSON.postTaxResidenceJsonV310
  val postCustomerJson = SwaggerDefinitionsJSON.postCustomerJsonV310
  lazy val bankId = randomBankId

  Feature("Add the Tax Residence of the Customer specified by a CUSTOMER_ID v3.1.0 - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "banks" / bankId / "customers" / "CUSTOMER_ID" / "tax-residence").POST
      val response310 = makePostRequest(request310, write(postTaxResidenceJson))
      Then("We should get a 401")
      response310.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response310.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
  }
  Feature("Get the Tax Residence of the Customer specified by  CUSTOMER_ID v3.1.0 - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "banks" / bankId / "customers" / "CUSTOMER_ID" / "tax-residences").GET
      val response310 = makeGetRequest(request310)
      Then("We should get a 401")
      response310.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response310.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
  }
  Feature("Delete the Tax Residence of the Customer specified by a TAX_RESIDENCE_ID v3.1.0 - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint3, VersionOfApi) {
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "banks" / bankId / "customers" / "CUSTOMER_ID" / "tax_residencies" / "TAX_RESIDENCE_ID").DELETE
      val response310 = makeDeleteRequest(request310)
      Then("We should get a 401")
      response310.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response310.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
  }


  Feature("Add the Tax Residence of the Customer specified by a CUSTOMER_ID v3.1.0 - Authorized access") {
    Scenario("We will call the endpoint without the proper Role " + canCreateTaxResidence, ApiEndpoint1, VersionOfApi) {
      When("We make a request v3.1.0 without a Role " + canCreateTaxResidence)
      val request310 = (v3_1_0_Request / "banks" / bankId / "customers" / "CUSTOMER_ID" / "tax-residence").POST <@(user1)
      val response310 = makePostRequest(request310, write(postTaxResidenceJson))
      Then("We should get a 403")
      response310.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanCreateTaxResidence)
      val errorMessage = response310.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (CanCreateTaxResidence.toString()) should be (true)
    }
    Scenario("We will call the endpoint with the proper Role " + canCreateTaxResidence, ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateTaxResidence.toString)
      When("We make a request v3.1.0 with the Role " + canCreateTaxResidence + " but with non existing CUSTOMER_ID")
      val request310 = (v3_1_0_Request / "banks" / bankId / "customers" / "CUSTOMER_ID" / "tax-residence").POST <@(user1)
      val response310 = makePostRequest(request310, write(postTaxResidenceJson))
      Then("We should get a 404")
      response310.code should equal(404)
      And("error should be " + CustomerNotFoundByCustomerId)
      response310.body.extractAs[ErrorMessage].message should startWith (CustomerNotFoundByCustomerId)
    }
    Scenario("We will call the endpoint with the proper Role " + canCreateTaxResidence + " and an existing customer", ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
      When("We make a request v3.1.0")
      val requestCustomer310 = (v510Request / "banks" / bankId / "customers").POST <@(user1)
      val responseCustomer310 = makePostRequest(requestCustomer310, write(postCustomerJson))
      Then("We should get a 201")
      responseCustomer310.code should equal(201)
      val customerJson = responseCustomer310.body.extractAs[CustomerJsonV310]

      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateTaxResidence.toString)
      When("We make a request v3.1.0 with the Role " + canCreateTaxResidence)
      val request310 = (v3_1_0_Request / "banks" / bankId / "customers" / customerJson.customer_id / "tax-residence").POST <@(user1)
      val response310 = makePostRequest(request310, write(postTaxResidenceJson))
      Then("We should get a 201")
      response310.code should equal(201)
      val taxResidenceJson = response310.body.extractAs[TaxResidenceV310]

      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetTaxResidence.toString)
      When("We make a request v3.1.0 with the Role " + canGetTaxResidence)
      val requestGet310 = (v3_1_0_Request / "banks" / bankId / "customers" / customerJson.customer_id / "tax-residences").GET <@(user1)
      val responseGet310 = makeGetRequest(requestGet310)
      Then("We should get a 200")
      responseGet310.code should equal(200)
      val taxResidenceGetJson = responseGet310.body.extractAs[TaxResidenceJsonV310]

      val createTexResienceId = taxResidenceJson.tax_residence_id
      val getList = taxResidenceGetJson.tax_residence.map(_.tax_residence_id)

      getList.toString contains (createTexResienceId) should be (true)

      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanDeleteTaxResidence.toString)
      When("We make a request v3.1.0 with the Role " + canDeleteTaxResidence + " but with non existing CUSTOMER_ID")
      val requestDelete310 = (v3_1_0_Request / "banks" / bankId / "customers" / customerJson.customer_id / "tax_residencies" / createTexResienceId).DELETE <@(user1)
      val responseDelete310 = makeDeleteRequest(requestDelete310)
      Then("We should get a 200")
      responseDelete310.code should equal(200)

    }
  }

  // The Create endpoint adds a tax residence only to a customer at the bank in the path
  Feature("Create Tax Residence v3.1.0 stays within the bank in the path") {
    Scenario("A customer at another bank than the one in the path is not found", ApiEndpoint1, VersionOfApi) {
      val bankA = testBankId1.value
      val bankB = testBankId2.value
      Entitlement.entitlement.vend.addEntitlement(bankA, resourceUser1.userId, CanCreateTaxResidence.toString)
      Entitlement.entitlement.vend.addEntitlement(bankB, resourceUser1.userId, CanCreateCustomer.toString)
      val customer = makePostRequest((v510Request / "banks" / bankB / "customers").POST <@(user1), write(postCustomerJson))
      customer.code should equal(201)
      val customerAtB = customer.body.extractAs[CustomerJsonV310].customer_id
      When("We add a tax residence to bank B's customer through bank A's path")
      val request310 = (v3_1_0_Request / "banks" / bankA / "customers" / customerAtB / "tax-residence").POST <@(user1)
      val response310 = makePostRequest(request310, write(postTaxResidenceJson))
      Then("We should get a 404")
      response310.code should equal(404)
      And("error should be " + CustomerNotFoundByCustomerId)
      response310.body.extractAs[ErrorMessage].message should startWith (CustomerNotFoundByCustomerId)
    }
  }


  Feature("Get the Tax Residence of the Customer specified by  CUSTOMER_ID v3.1.0 - Authorized access") {
    Scenario("We will call the endpoint without the proper Role " + canGetTaxResidence, ApiEndpoint2, VersionOfApi) {
      When("We make a request v3.1.0 without a Role " + canGetTaxResidence)
      val request310 = (v3_1_0_Request / "banks" / bankId / "customers" / "CUSTOMER_ID" / "tax-residences").GET <@(user1)
      val response310 = makeGetRequest(request310)
      Then("We should get a 403")
      response310.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanGetTaxResidence)
      val errorMessage = response310.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (CanGetTaxResidence.toString()) should be (true)
    }
    Scenario("We will call the endpoint with the proper Role " + canGetTaxResidence, ApiEndpoint2, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetTaxResidence.toString)
      When("We make a request v3.1.0 with the Role " + canGetTaxResidence + " but with non existing CUSTOMER_ID")
      val request310 = (v3_1_0_Request / "banks" / bankId / "customers" / "CUSTOMER_ID" / "tax-residences").GET <@(user1)
      val response310 = makeGetRequest(request310)
      Then("We should get a 404")
      response310.code should equal(404)
      And("error should be " + CustomerNotFoundByCustomerId)
      response310.body.extractAs[ErrorMessage].message should startWith (CustomerNotFoundByCustomerId)
    }
  }

  // The Get endpoint reads the tax residences only of a customer at the bank in the path
  Feature("Get Tax Residences v3.1.0 stays within the bank in the path") {
    Scenario("A customer at another bank than the one in the path is not found", ApiEndpoint2, VersionOfApi) {
      val bankA = testBankId1.value
      val bankB = testBankId2.value
      Entitlement.entitlement.vend.addEntitlement(bankA, resourceUser1.userId, CanGetTaxResidence.toString)
      Entitlement.entitlement.vend.addEntitlement(bankB, resourceUser1.userId, CanCreateCustomer.toString)
      val customer = makePostRequest((v510Request / "banks" / bankB / "customers").POST <@(user1), write(postCustomerJson))
      customer.code should equal(201)
      val customerAtB = customer.body.extractAs[CustomerJsonV310].customer_id
      When("We read bank B's customer's tax residences through bank A's path")
      val request310 = (v3_1_0_Request / "banks" / bankA / "customers" / customerAtB / "tax-residences").GET <@(user1)
      val response310 = makeGetRequest(request310)
      Then("We should get a 404")
      response310.code should equal(404)
      And("error should be " + CustomerNotFoundByCustomerId)
      response310.body.extractAs[ErrorMessage].message should startWith (CustomerNotFoundByCustomerId)
    }
  }


  Feature("Delete the Tax Residence of the Customer specified by CUSTOMER_ID and TAX_RESIDENCE_ID v3.1.0 - Authorized access") {
    Scenario("We will call the endpoint without the proper Role " + canDeleteTaxResidence, ApiEndpoint3, VersionOfApi) {
      When("We make a request v3.1.0 without a Role " + canDeleteTaxResidence)
      val request310 = (v3_1_0_Request / "banks" / bankId / "customers" / "CUSTOMER_ID" / "tax_residencies" / "TAX_RESIDENCE_ID").DELETE <@(user1)
      val response310 = makeDeleteRequest(request310)
      Then("We should get a 403")
      response310.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanDeleteTaxResidence)
      val errorMessage = response310.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (CanDeleteTaxResidence.toString()) should be (true)
    }
    Scenario("We will call the endpoint with the proper Role " + canDeleteTaxResidence, ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanDeleteTaxResidence.toString)
      When("We make a request v3.1.0 with the Role " + canDeleteTaxResidence + " but with non existing CUSTOMER_ID")
      val request310 = (v3_1_0_Request / "banks" / bankId / "customers" / "CUSTOMER_ID" / "tax_residencies" / "TAX_RESIDENCE_ID").DELETE <@(user1)
      val response310 = makeDeleteRequest(request310)
      Then("We should get a 404")
      response310.code should equal(404)
      And("error should be " + CustomerNotFoundByCustomerId)
      response310.body.extractAs[ErrorMessage].message should startWith (CustomerNotFoundByCustomerId)
    }
  }

  // The Delete endpoint deletes only a tax residence of the customer in the path, at the bank in the path
  Feature("Delete Tax Residence v3.1.0 stays within the bank and customer in the path") {
    // Creates a customer at the bank with a tax residence, and returns (customer id, tax residence id)
    def customerWithTaxResidence(bank: String): (String, String) = {
      Entitlement.entitlement.vend.addEntitlement(bank, resourceUser1.userId, CanCreateCustomer.toString)
      Entitlement.entitlement.vend.addEntitlement(bank, resourceUser1.userId, CanCreateTaxResidence.toString)
      val customer = makePostRequest((v510Request / "banks" / bank / "customers").POST <@(user1), write(postCustomerJson))
      customer.code should equal(201)
      val customerId = customer.body.extractAs[CustomerJsonV310].customer_id
      val taxResidence = makePostRequest((v3_1_0_Request / "banks" / bank / "customers" / customerId / "tax-residence").POST <@(user1), write(postTaxResidenceJson))
      taxResidence.code should equal(201)
      (customerId, taxResidence.body.extractAs[TaxResidenceV310].tax_residence_id)
    }
    Scenario("A customer at another bank than the one in the path is not found", ApiEndpoint3, VersionOfApi) {
      val bankA = testBankId1.value
      val bankB = testBankId2.value
      val (customerAtB, taxResidenceAtB) = customerWithTaxResidence(bankB)
      Entitlement.entitlement.vend.addEntitlement(bankA, resourceUser1.userId, CanDeleteTaxResidence.toString)
      When("We delete bank B's customer's tax residence through bank A's path")
      val request310 = (v3_1_0_Request / "banks" / bankA / "customers" / customerAtB / "tax_residencies" / taxResidenceAtB).DELETE <@(user1)
      val response310 = makeDeleteRequest(request310)
      Then("We should get a 404")
      response310.code should equal(404)
      And("error should be " + CustomerNotFoundByCustomerId)
      response310.body.extractAs[ErrorMessage].message should startWith (CustomerNotFoundByCustomerId)
    }
    Scenario("A tax residence of another customer than the one in the path is not found", ApiEndpoint3, VersionOfApi) {
      val bankA = testBankId1.value
      val bankB = testBankId2.value
      val (customerAtA, _) = customerWithTaxResidence(bankA)
      val (_, taxResidenceAtB) = customerWithTaxResidence(bankB)
      Entitlement.entitlement.vend.addEntitlement(bankA, resourceUser1.userId, CanDeleteTaxResidence.toString)
      When("We delete bank B's tax residence through bank A's customer")
      val request310 = (v3_1_0_Request / "banks" / bankA / "customers" / customerAtA / "tax_residencies" / taxResidenceAtB).DELETE <@(user1)
      val response310 = makeDeleteRequest(request310)
      Then("We should get a 404")
      response310.code should equal(404)
      And("error should be " + TaxResidenceNotFound)
      response310.body.extractAs[ErrorMessage].message should startWith (TaxResidenceNotFound)
    }
  }


}

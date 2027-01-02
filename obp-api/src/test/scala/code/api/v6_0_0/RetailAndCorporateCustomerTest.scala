/**
Open Bank Project - API
Copyright (C) 2011-2025, TESOBE GmbH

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
package code.api.v6_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{CanCreateCustomer, CanDeleteCustomerLink, CanGetCustomerLink, CanGetCustomerLinks, CanGetCustomersAtOneBank, CanUpdateCustomerLink}
import code.api.util.ErrorMessages._
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import code.customer.CustomerX
import code.customerlinks.CustomerLinkX
import net.liftweb.common.Full
import code.entitlement.Entitlement
import code.usercustomerlinks.UserCustomerLink
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class RetailAndCorporateCustomerTest extends V600ServerSetup {

  override def beforeAll(): Unit = {
    super.beforeAll()
  }

  override def afterAll(): Unit = {
    super.afterAll()
    CustomerX.customerProvider.vend.bulkDeleteCustomers()
    UserCustomerLink.userCustomerLink.vend.bulkDeleteUserCustomerLinks()
  }

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations6_0_0.createRetailCustomer))
  object ApiEndpoint2 extends Tag(nameOf(Implementations6_0_0.getRetailCustomersAtOneBank))
  object ApiEndpoint3 extends Tag(nameOf(Implementations6_0_0.createCorporateCustomer))
  object ApiEndpoint4 extends Tag(nameOf(Implementations6_0_0.getCorporateCustomersAtOneBank))
  object ApiEndpoint5 extends Tag(nameOf(Implementations6_0_0.getCustomerChildren))
  object ApiEndpoint6 extends Tag(nameOf(Implementations6_0_0.getCorporateCustomerSubsidiaries))
  object ApiEndpoint7 extends Tag(nameOf(Implementations6_0_0.getRetailCustomerByCustomerId))
  object ApiEndpoint8 extends Tag(nameOf(Implementations6_0_0.getCorporateCustomerByCustomerId))
  object ApiEndpoint9 extends Tag(nameOf(Implementations6_0_0.getCustomerLinksByCustomerId))
  object ApiEndpoint10 extends Tag(nameOf(Implementations6_0_0.getCustomerLinkById))
  object ApiEndpoint11 extends Tag(nameOf(Implementations6_0_0.updateCustomerLink))
  object ApiEndpoint12 extends Tag(nameOf(Implementations6_0_0.deleteCustomerLink))

  lazy val bankId = testBankId1.value

  // Helper to create a retail customer for testing
  def createTestRetailCustomer(legalName: String = "Test Retail Customer"): CustomerJsonV600 = {
    Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
    val postJson = PostRetailCustomerJsonV600(
      legal_name = legalName,
      mobile_phone_number = "+44 07972 444 876",
      email = Some("retail@example.com"),
      date_of_birth = Some("1990-05-15")
    )
    val request = (v6_0_0_Request / "banks" / bankId / "retail-customers").POST <@ (user1)
    val response = makePostRequest(request, write(postJson))
    response.code should equal(201)
    val customer = response.body.extractAs[CustomerJsonV600]
    customer.customer_type should equal("INDIVIDUAL")
    customer
  }

  // Helper to create a corporate customer for testing
  def createTestCorporateCustomer(
    legalName: String = "Test Corporation Ltd",
    customerType: Option[String] = None,
    parentCustomerId: Option[String] = None
  ): CustomerJsonV600 = {
    Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
    val postJson = PostCorporateCustomerJsonV600(
      legal_name = legalName,
      mobile_phone_number = "+44 020 7946 0958",
      email = Some("corporate@example.com"),
      customer_type = customerType,
      parent_customer_id = parentCustomerId
    )
    val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers").POST <@ (user1)
    val response = makePostRequest(request, write(postJson))
    response.code should equal(201)
    response.body.extractAs[CustomerJsonV600]
  }

  Feature(s"$ApiEndpoint1 - Create Retail Customer $VersionOfApi") {
    
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When(s"We make a request $VersionOfApi without user credentials")
      val postJson = PostRetailCustomerJsonV600(
        legal_name = "Test Customer",
        mobile_phone_number = "+44 07972 444 876"
      )
      val request = (v6_0_0_Request / "banks" / bankId / "retail-customers").POST
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 401")
      response.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }

    Scenario("We will call the endpoint without the proper role", ApiEndpoint1, VersionOfApi) {
      When(s"We make a request $VersionOfApi without the role " + CanCreateCustomer)
      val postJson = PostRetailCustomerJsonV600(
        legal_name = "Test Customer",
        mobile_phone_number = "+44 07972 444 876"
      )
      val request = (v6_0_0_Request / "banks" / bankId / "retail-customers").POST <@ (user1)
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 403")
      response.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanCreateCustomer)
      response.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles)
    }

    Scenario("We will create a retail customer successfully", ApiEndpoint1, VersionOfApi) {
      When(s"We make a request $VersionOfApi with the role " + CanCreateCustomer)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
      val postJson = PostRetailCustomerJsonV600(
        legal_name = "John Doe",
        mobile_phone_number = "+44 07972 444 876",
        email = Some("john.doe@example.com"),
        date_of_birth = Some("1985-03-20"),
        relationship_status = Some("Single"),
        dependants = Some(0),
        dob_of_dependants = Some(List())
      )
      val request = (v6_0_0_Request / "banks" / bankId / "retail-customers").POST <@ (user1)
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 201")
      response.code should equal(201)
      And("The customer_type should be INDIVIDUAL")
      val customer = response.body.extractAs[CustomerJsonV600]
      customer.customer_type should equal("INDIVIDUAL")
      customer.legal_name should equal("John Doe")
      customer.mobile_phone_number should equal("+44 07972 444 876")
      customer.parent_customer_id should equal("")
    }

    Scenario("We will create a retail customer with invalid date format", ApiEndpoint1, VersionOfApi) {
      When(s"We make a request $VersionOfApi with invalid date_of_birth format")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
      val postJson = PostRetailCustomerJsonV600(
        legal_name = "Jane Doe",
        mobile_phone_number = "+44 07972 444 877",
        date_of_birth = Some("03/20/1985") // Invalid format
      )
      val request = (v6_0_0_Request / "banks" / bankId / "retail-customers").POST <@ (user1)
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 400")
      response.code should equal(400)
      And("error should mention date format")
      response.body.extractAs[ErrorMessage].message should include("YYYY-MM-DD")
    }

    Scenario("We will refuse a customer number already used at the bank", ApiEndpoint1, VersionOfApi) {
      Given("A retail customer with a known customer number exists at the bank")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
      val postJson = PostRetailCustomerJsonV600(
        legal_name = "Duplicate Retail",
        customer_number = Some("v600-duplicate-retail"),
        mobile_phone_number = "+44 07972 444 878"
      )
      val request = (v6_0_0_Request / "banks" / bankId / "retail-customers").POST <@ (user1)
      makePostRequest(request, write(postJson)).code should equal(201)

      When("We create another retail customer with the same customer number")
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 409")
      response.code should equal(409)
      And("error should be " + CustomerNumberAlreadyExists)
      response.body.extractAs[ErrorMessage].message should equal(CustomerNumberAlreadyExists)
    }
  }

  Feature(s"$ApiEndpoint2 - Get Retail Customers at Bank $VersionOfApi") {
    
    Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
      When(s"We make a request $VersionOfApi without user credentials")
      val request = (v6_0_0_Request / "banks" / bankId / "retail-customers").GET
      val response = makeGetRequest(request)
      Then("We should get a 401")
      response.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }

    Scenario("We will call the endpoint without the proper role", ApiEndpoint2, VersionOfApi) {
      When(s"We make a request $VersionOfApi without the role " + CanGetCustomersAtOneBank)
      val request = (v6_0_0_Request / "banks" / bankId / "retail-customers").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 403")
      response.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanGetCustomersAtOneBank)
      response.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles)
    }

    Scenario("We will get retail customers successfully", ApiEndpoint2, VersionOfApi) {
      Given("We create a retail customer")
      val customer = createTestRetailCustomer("Retail Customer for List")
      
      When(s"We make a request $VersionOfApi with the role " + CanGetCustomersAtOneBank)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomersAtOneBank.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "retail-customers").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 200")
      response.code should equal(200)
      And("The response should contain only INDIVIDUAL customers")
      val customers = response.body.extractAs[CustomerJSONsV600]
      customers.customers.length should be > 0
      customers.customers.foreach(c => c.customer_type should equal("INDIVIDUAL"))
      customers.customers.exists(_.customer_id == customer.customer_id) should be(true)
    }
  }

  Feature(s"$ApiEndpoint3 - Create Corporate Customer $VersionOfApi") {
    
    Scenario("We will call the endpoint without user credentials", ApiEndpoint3, VersionOfApi) {
      When(s"We make a request $VersionOfApi without user credentials")
      val postJson = PostCorporateCustomerJsonV600(
        legal_name = "Test Corp",
        mobile_phone_number = "+44 020 7946 0958"
      )
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers").POST
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 401")
      response.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }

    Scenario("We will call the endpoint without the proper role", ApiEndpoint3, VersionOfApi) {
      When(s"We make a request $VersionOfApi without the role " + CanCreateCustomer)
      val postJson = PostCorporateCustomerJsonV600(
        legal_name = "Test Corp",
        mobile_phone_number = "+44 020 7946 0958"
      )
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers").POST <@ (user1)
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 403")
      response.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanCreateCustomer)
      response.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles)
    }

    Scenario("We will create a corporate customer successfully", ApiEndpoint3, VersionOfApi) {
      When(s"We make a request $VersionOfApi with the role " + CanCreateCustomer)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
      val postJson = PostCorporateCustomerJsonV600(
        legal_name = "ACME Corporation Ltd",
        mobile_phone_number = "+44 020 7946 0958",
        email = Some("info@acme.com"),
        customer_type = Some("CORPORATE")
      )
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers").POST <@ (user1)
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 201")
      response.code should equal(201)
      And("The customer_type should be CORPORATE")
      val customer = response.body.extractAs[CustomerJsonV600]
      customer.customer_type should equal("CORPORATE")
      customer.legal_name should equal("ACME Corporation Ltd")
      customer.parent_customer_id should equal("")
    }

    Scenario("We will create a subsidiary customer with parent", ApiEndpoint3, VersionOfApi) {
      Given("We create a parent corporate customer")
      val parentCustomer = createTestCorporateCustomer("Parent Corporation", Some("CORPORATE"))
      
      When(s"We create a subsidiary customer with parent_customer_id")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
      val postJson = PostCorporateCustomerJsonV600(
        legal_name = "Subsidiary Company Ltd",
        mobile_phone_number = "+44 020 7946 0959",
        customer_type = Some("SUBSIDIARY"),
        parent_customer_id = Some(parentCustomer.customer_id)
      )
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers").POST <@ (user1)
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 201")
      response.code should equal(201)
      And("The customer_type should be SUBSIDIARY and parent_customer_id should be set")
      val customer = response.body.extractAs[CustomerJsonV600]
      customer.customer_type should equal("SUBSIDIARY")
      customer.parent_customer_id should equal(parentCustomer.customer_id)
    }

    Scenario("We will fail to create subsidiary with non-existing parent", ApiEndpoint3, VersionOfApi) {
      When(s"We create a subsidiary customer with invalid parent_customer_id")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
      val postJson = PostCorporateCustomerJsonV600(
        legal_name = "Orphan Subsidiary Ltd",
        mobile_phone_number = "+44 020 7946 0960",
        customer_type = Some("SUBSIDIARY"),
        parent_customer_id = Some("non-existing-customer-id")
      )
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers").POST <@ (user1)
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 404")
      response.code should equal(404)
      And("error should mention customer not found")
      response.body.extractAs[ErrorMessage].message should include("Customer")
    }

    Scenario("We will refuse a parent customer from another bank", ApiEndpoint3, VersionOfApi) {
      Given("A corporate customer at the second bank")
      val otherBankId = testBankId2.value
      Entitlement.entitlement.vend.addEntitlement(otherBankId, resourceUser1.userId, CanCreateCustomer.toString)
      val parentJson = PostCorporateCustomerJsonV600(
        legal_name = "Parent Corp At Other Bank",
        mobile_phone_number = "+44 020 7946 0962",
        customer_type = Some("CORPORATE")
      )
      val parentRequest = (v6_0_0_Request / "banks" / otherBankId / "corporate-customers").POST <@ (user1)
      val parentResponse = makePostRequest(parentRequest, write(parentJson))
      parentResponse.code should equal(201)
      val parent = parentResponse.body.extractAs[CustomerJsonV600]

      When("We create a subsidiary at the first bank with that customer as its parent")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
      val postJson = PostCorporateCustomerJsonV600(
        legal_name = "Subsidiary At First Bank",
        mobile_phone_number = "+44 020 7946 0963",
        customer_type = Some("SUBSIDIARY"),
        parent_customer_id = Some(parent.customer_id)
      )
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers").POST <@ (user1)
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 404")
      response.code should equal(404)
      And("error should be " + ParentCustomerNotFound)
      response.body.extractAs[ErrorMessage].message should equal(ParentCustomerNotFound)
    }

    Scenario("We will fail to create corporate customer with invalid customer_type", ApiEndpoint3, VersionOfApi) {
      When(s"We create a corporate customer with customer_type=INDIVIDUAL")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
      val postJson = PostCorporateCustomerJsonV600(
        legal_name = "Invalid Type Corp",
        mobile_phone_number = "+44 020 7946 0961",
        customer_type = Some("INDIVIDUAL") // Invalid for corporate endpoint
      )
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers").POST <@ (user1)
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 400")
      response.code should equal(400)
      And("error should mention invalid customer type")
      response.body.extractAs[ErrorMessage].message should include("customer_type")
    }

    Scenario("We will refuse a customer number already used at the bank", ApiEndpoint3, VersionOfApi) {
      Given("A corporate customer with a known customer number exists at the bank")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCustomer.toString)
      val postJson = PostCorporateCustomerJsonV600(
        legal_name = "Duplicate Corp",
        customer_number = Some("v600-duplicate-corporate"),
        mobile_phone_number = "+44 020 7946 0962"
      )
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers").POST <@ (user1)
      makePostRequest(request, write(postJson)).code should equal(201)

      When("We create another corporate customer with the same customer number")
      val response = makePostRequest(request, write(postJson))
      Then("We should get a 409")
      response.code should equal(409)
      And("error should be " + CustomerNumberAlreadyExists)
      response.body.extractAs[ErrorMessage].message should equal(CustomerNumberAlreadyExists)
    }
  }

  Feature(s"$ApiEndpoint4 - Get Corporate Customers at Bank $VersionOfApi") {
    
    Scenario("We will call the endpoint without user credentials", ApiEndpoint4, VersionOfApi) {
      When(s"We make a request $VersionOfApi without user credentials")
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers").GET
      val response = makeGetRequest(request)
      Then("We should get a 401")
      response.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }

    Scenario("We will call the endpoint without the proper role", ApiEndpoint4, VersionOfApi) {
      When(s"We make a request $VersionOfApi without the role " + CanGetCustomersAtOneBank)
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 403")
      response.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanGetCustomersAtOneBank)
      response.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles)
    }

    Scenario("We will get corporate customers successfully", ApiEndpoint4, VersionOfApi) {
      Given("We create a corporate customer")
      val customer = createTestCorporateCustomer("Corporate Customer for List", Some("CORPORATE"))
      
      When(s"We make a request $VersionOfApi with the role " + CanGetCustomersAtOneBank)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomersAtOneBank.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 200")
      response.code should equal(200)
      And("The response should contain only CORPORATE or SUBSIDIARY customers")
      val customers = response.body.extractAs[CustomerJSONsV600]
      customers.customers.length should be > 0
      customers.customers.foreach { c =>
        List("CORPORATE", "SUBSIDIARY") should contain(c.customer_type)
      }
      customers.customers.exists(_.customer_id == customer.customer_id) should be(true)
    }
  }

  Feature(s"$ApiEndpoint5 - Get Customer Children $VersionOfApi") {
    
    Scenario("We will call the endpoint without user credentials", ApiEndpoint5, VersionOfApi) {
      When(s"We make a request $VersionOfApi without user credentials")
      val request = (v6_0_0_Request / "banks" / bankId / "customers" / "CUSTOMER_ID" / "children").GET
      val response = makeGetRequest(request)
      Then("We should get a 401")
      response.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }

    Scenario("We will call the endpoint without the proper role", ApiEndpoint5, VersionOfApi) {
      When(s"We make a request $VersionOfApi without the role " + CanGetCustomersAtOneBank)
      val request = (v6_0_0_Request / "banks" / bankId / "customers" / "CUSTOMER_ID" / "children").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 403")
      response.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanGetCustomersAtOneBank)
      response.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles)
    }

    Scenario("We will get customer children successfully", ApiEndpoint5, VersionOfApi) {
      Given("We create a parent customer and child customers")
      val parentCustomer = createTestCorporateCustomer("Parent for Children Test", Some("CORPORATE"))
      val child1 = createTestCorporateCustomer("Child 1", Some("SUBSIDIARY"), Some(parentCustomer.customer_id))
      val child2 = createTestCorporateCustomer("Child 2", Some("SUBSIDIARY"), Some(parentCustomer.customer_id))
      
      When(s"We make a request $VersionOfApi with the role " + CanGetCustomersAtOneBank)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomersAtOneBank.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "customers" / parentCustomer.customer_id / "children").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 200")
      response.code should equal(200)
      And("The response should contain the child customers")
      val children = response.body.extractAs[CustomerJSONsV600]
      children.customers.length should be >= 2
      children.customers.exists(_.customer_id == child1.customer_id) should be(true)
      children.customers.exists(_.customer_id == child2.customer_id) should be(true)
      children.customers.foreach(_.parent_customer_id should equal(parentCustomer.customer_id))
    }

    Scenario("We will get empty list for customer with no children", ApiEndpoint5, VersionOfApi) {
      Given("We create a customer with no children")
      val customer = createTestCorporateCustomer("Childless Customer", Some("CORPORATE"))
      
      When(s"We make a request $VersionOfApi with the role " + CanGetCustomersAtOneBank)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomersAtOneBank.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "customers" / customer.customer_id / "children").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 200")
      response.code should equal(200)
      And("The response should contain an empty list")
      val children = response.body.extractAs[CustomerJSONsV600]
      children.customers.length should equal(0)
    }
  }

  Feature(s"$ApiEndpoint6 - Get Customer Subsidiaries $VersionOfApi") {
    
    Scenario("We will call the endpoint without user credentials", ApiEndpoint6, VersionOfApi) {
      When(s"We make a request $VersionOfApi without user credentials")
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers" / "CUSTOMER_ID" / "subsidiaries").GET
      val response = makeGetRequest(request)
      Then("We should get a 401")
      response.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }

    Scenario("We will call the endpoint without the proper role", ApiEndpoint6, VersionOfApi) {
      When(s"We make a request $VersionOfApi without the role " + CanGetCustomersAtOneBank)
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers" / "CUSTOMER_ID" / "subsidiaries").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 403")
      response.code should equal(403)
      And("error should be " + UserHasMissingRoles + CanGetCustomersAtOneBank)
      response.body.extractAs[ErrorMessage].message should startWith(UserHasMissingRoles)
    }

    Scenario("We will get customer subsidiaries successfully", ApiEndpoint6, VersionOfApi) {
      Given("We create a corporate customer and subsidiaries")
      val corporateCustomer = createTestCorporateCustomer("Corporate for Subsidiaries Test", Some("CORPORATE"))
      val subsidiary1 = createTestCorporateCustomer("Subsidiary 1", Some("SUBSIDIARY"), Some(corporateCustomer.customer_id))
      val subsidiary2 = createTestCorporateCustomer("Subsidiary 2", Some("SUBSIDIARY"), Some(corporateCustomer.customer_id))
      
      When(s"We make a request $VersionOfApi with the role " + CanGetCustomersAtOneBank)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomersAtOneBank.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers" / corporateCustomer.customer_id / "subsidiaries").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 200")
      response.code should equal(200)
      And("The response should contain the subsidiary customers")
      val subsidiaries = response.body.extractAs[CustomerJSONsV600]
      subsidiaries.customers.length should be >= 2
      subsidiaries.customers.exists(_.customer_id == subsidiary1.customer_id) should be(true)
      subsidiaries.customers.exists(_.customer_id == subsidiary2.customer_id) should be(true)
      subsidiaries.customers.foreach(_.parent_customer_id should equal(corporateCustomer.customer_id))
    }

    Scenario("We will get empty list for customer with no subsidiaries", ApiEndpoint6, VersionOfApi) {
      Given("We create a corporate customer with no subsidiaries")
      val customer = createTestCorporateCustomer("No Subsidiaries Corp", Some("CORPORATE"))
      
      When(s"We make a request $VersionOfApi with the role " + CanGetCustomersAtOneBank)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomersAtOneBank.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers" / customer.customer_id / "subsidiaries").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 200")
      response.code should equal(200)
      And("The response should contain an empty list")
      val subsidiaries = response.body.extractAs[CustomerJSONsV600]
      subsidiaries.customers.length should equal(0)
    }

    Scenario("We will not get the subsidiaries of a customer of another bank", ApiEndpoint6, VersionOfApi) {
      Given("A corporate customer at bank 1 and the role at bank 2")
      val customer = createTestCorporateCustomer("Other Bank Parent Corp", Some("CORPORATE"))
      Entitlement.entitlement.vend.addEntitlement(testBankId2.value, resourceUser1.userId, CanGetCustomersAtOneBank.toString)
      When("We ask for its subsidiaries through bank 2")
      val request = (v6_0_0_Request / "banks" / testBankId2.value / "corporate-customers" / customer.customer_id / "subsidiaries").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 404")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(CustomerNotFoundByCustomerId)
    }
  }

  Feature(s"$ApiEndpoint7 - Get Retail Customer by CUSTOMER_ID $VersionOfApi") {

    Scenario("We will get a retail customer of the bank in the path", ApiEndpoint7, VersionOfApi) {
      val customer = createTestRetailCustomer("Retail Customer by Id")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomersAtOneBank.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "retail-customers" / customer.customer_id).GET <@ (user1)
      val response = makeGetRequest(request)
      response.code should equal(200)
    }

    Scenario("We will not get a retail customer of another bank", ApiEndpoint7, VersionOfApi) {
      Given("A retail customer at bank 1 and the role at bank 2")
      val customer = createTestRetailCustomer("Other Bank Retail Customer")
      Entitlement.entitlement.vend.addEntitlement(testBankId2.value, resourceUser1.userId, CanGetCustomersAtOneBank.toString)
      When("We ask for it through bank 2")
      val request = (v6_0_0_Request / "banks" / testBankId2.value / "retail-customers" / customer.customer_id).GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 404")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(CustomerNotFoundByCustomerId)
    }
  }

  Feature(s"$ApiEndpoint8 - Get Corporate Customer by CUSTOMER_ID $VersionOfApi") {

    Scenario("We will get a corporate customer of the bank in the path", ApiEndpoint8, VersionOfApi) {
      val customer = createTestCorporateCustomer("Corporate Customer by Id", Some("CORPORATE"))
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomersAtOneBank.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "corporate-customers" / customer.customer_id).GET <@ (user1)
      val response = makeGetRequest(request)
      response.code should equal(200)
    }

    Scenario("We will not get a corporate customer of another bank", ApiEndpoint8, VersionOfApi) {
      Given("A corporate customer at bank 1 and the role at bank 2")
      val customer = createTestCorporateCustomer("Other Bank Corp", Some("CORPORATE"))
      Entitlement.entitlement.vend.addEntitlement(testBankId2.value, resourceUser1.userId, CanGetCustomersAtOneBank.toString)
      When("We ask for it through bank 2")
      val request = (v6_0_0_Request / "banks" / testBankId2.value / "corporate-customers" / customer.customer_id).GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 404")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(CustomerNotFoundByCustomerId)
    }
  }

  feature(s"$ApiEndpoint9 - Get Customer Links by CUSTOMER_ID $VersionOfApi") {

    scenario("We will get the customer links of a customer of the bank in the path", ApiEndpoint9, VersionOfApi) {
      val customer = createTestRetailCustomer("Customer Links Customer")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomerLinks.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "customers" / customer.customer_id / "customer-links").GET <@ (user1)
      val response = makeGetRequest(request)
      response.code should equal(200)
    }

    scenario("We will not get the customer links of a customer of another bank", ApiEndpoint9, VersionOfApi) {
      Given("A customer at bank 1 and the role at bank 2")
      val customer = createTestRetailCustomer("Other Bank Customer Links Customer")
      Entitlement.entitlement.vend.addEntitlement(testBankId2.value, resourceUser1.userId, CanGetCustomerLinks.toString)
      When("We ask for its customer links through bank 2")
      val request = (v6_0_0_Request / "banks" / testBankId2.value / "customers" / customer.customer_id / "customer-links").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 404")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(CustomerNotFoundByCustomerId)
    }
  }

  feature(s"$ApiEndpoint10, $ApiEndpoint11 and $ApiEndpoint12 - Customer Link by CUSTOMER_LINK_ID $VersionOfApi") {

    scenario("We will not get, update or delete a customer link of another bank", ApiEndpoint10, ApiEndpoint11, ApiEndpoint12, VersionOfApi) {
      Given("A customer link at bank 1 and the Roles at bank 2")
      val link = CustomerLinkX.customerLink.vend.createCustomerLink(
        bankId, "customer-a", bankId, "customer-b", "spouse").openOrThrowException("Could not create the customer link")
      val otherBankId = testBankId2.value
      Entitlement.entitlement.vend.addEntitlement(otherBankId, resourceUser1.userId, CanGetCustomerLink.toString)
      Entitlement.entitlement.vend.addEntitlement(otherBankId, resourceUser1.userId, CanUpdateCustomerLink.toString)
      Entitlement.entitlement.vend.addEntitlement(otherBankId, resourceUser1.userId, CanDeleteCustomerLink.toString)
      val path = v6_0_0_Request / "banks" / otherBankId / "customer-links" / link.customerLinkId

      When("We get it through bank 2")
      val getResponse = makeGetRequest(path.GET <@ (user1))
      Then("We should get a 404")
      getResponse.code should equal(404)
      getResponse.body.extractAs[ErrorMessage].message should startWith(CustomerLinkNotFound)

      When("We update it through bank 2")
      val putResponse = makePutRequest(path.PUT <@ (user1), write(PutCustomerLinkJsonV600("parent")))
      Then("We should get a 404 and the link should be unchanged")
      putResponse.code should equal(404)
      putResponse.body.extractAs[ErrorMessage].message should startWith(CustomerLinkNotFound)
      CustomerLinkX.customerLink.vend.getCustomerLinkById(link.customerLinkId).map(_.relationshipTo) should equal(Full("spouse"))

      When("We delete it through bank 2")
      val deleteResponse = makeDeleteRequest(path.DELETE <@ (user1))
      Then("We should get a 404 and the link should still exist")
      deleteResponse.code should equal(404)
      deleteResponse.body.extractAs[ErrorMessage].message should startWith(CustomerLinkNotFound)
      CustomerLinkX.customerLink.vend.getCustomerLinkById(link.customerLinkId).isDefined should equal(true)
    }
  }
}

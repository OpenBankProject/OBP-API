/**
Open Bank Project - API
Copyright (C) 2011-2022, TESOBE GmbH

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
package code.api.v5_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.accountattribute.AccountAttributeX
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.APIUtil
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.ErrorMessages._
import code.api.v3_1_0.CustomerJsonV310
import code.api.v5_0_0.Http4s500.Implementations5_0_0
import code.customer.CustomerX
import code.entitlement.Entitlement
import code.usercustomerlinks.UserCustomerLink
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.enums.AccountAttributeType
import com.openbankproject.commons.model.{AccountId, BankAccount, ErrorMessage, ProductCode}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._
import scala.language.postfixOps

class CustomerOverviewTest extends V500ServerSetup {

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
  object VersionOfApi extends Tag(ApiVersion.v5_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations5_0_0.getCustomerOverview))
  object ApiEndpoint2 extends Tag(nameOf(Implementations5_0_0.getCustomerOverviewFlat))

  lazy val bankId = testBankId1.value
  val getCustomerJson = SwaggerDefinitionsJSON.postCustomerOverviewJsonV500

  // a new account that the overview finds by its customer_number attribute
  private def createAccountOfCustomer(customerNumber: String): BankAccount = {
    val account = createAccount(testBankId1, AccountId(APIUtil.generateUUID()), "EUR")
    Await.result(
      AccountAttributeX.accountAttributeProvider.vend.createOrUpdateAccountAttribute(
        testBankId1, account.accountId, ProductCode("1234"), None,
        "customer_number", AccountAttributeType.STRING, customerNumber, None),
      10.seconds)
    account
  }

  Feature(s"$ApiEndpoint1 $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When(s"We make a request $VersionOfApi")
      val request = (v5_0_0_Request / "banks" / bankId / "customers" / "customer-number-query" / "overview").POST
      val response = makePostRequest(request, write(PostCustomerOverviewJsonV500))
      Then("We should get a 401")
      response.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
  }

  Feature(s"$ApiEndpoint1 $VersionOfApi - Authorized access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint1, VersionOfApi) {
      When(s"We make a request $VersionOfApi")
      val request = (v5_0_0_Request / "banks" / bankId / "customers" / "customer-number-query" / "overview").POST <@(user1)
      val response = makePostRequest(request, write(getCustomerJson))
      Then("We should get a 403")
      response.code should equal(403)
      And("error should be " + canGetCustomerOverview)
      val errorMessage = response.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (canGetCustomerOverview.toString()) should be (true)
    }
    Scenario(s"We will call the endpoint $ApiEndpoint1 with a user credentials and a proper role", ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomerOverview.toString)
      When(s"We make a request $VersionOfApi")
      val request = (v5_0_0_Request / "banks" / bankId / "customers" / "customer-number-query" / "overview").POST <@(user1)
      val response = makePostRequest(request, write(getCustomerJson))
      Then("We should get a 404")
      response.code should equal(404)
      val errorMessage = response.body.extractAs[ErrorMessage].message
      errorMessage contains (CustomerNotFound) should be (true)
    }
    Scenario(s"We will call the endpoint $ApiEndpoint1 with a user credentials and a proper role and successful result", ApiEndpoint1, VersionOfApi) {
      val legalName = "Evelin Doe"
      val mobileNumber = "+44 123 456"
      val customer: CustomerJsonV310 = createCustomerEndpointV500(bankId, legalName, mobileNumber)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomerOverview.toString)
      When(s"We make a request $VersionOfApi")
      val request = (v5_0_0_Request / "banks" / bankId / "customers" / "customer-number-query" / "overview").POST <@(user1)
      val response = makePostRequest(request, write(PostCustomerOverviewJsonV500(customer.customer_number)))
      Then("We should get a 200")
      response.code should equal(200)
      val infoPost = response.body.extractAs[CustomerOverviewJsonV500]
      infoPost.legal_name should equal(legalName)
      infoPost.mobile_phone_number should equal(mobileNumber)
    }
    Scenario(s"We will call the endpoint $ApiEndpoint1 and check the balance of the customer's account", ApiEndpoint1, VersionOfApi) {
      val customer: CustomerJsonV310 = createCustomerEndpointV500(bankId, "Evelin Doe", "+44 123 456")
      val account = createAccountOfCustomer(customer.customer_number)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomerOverview.toString)
      When(s"We make a request $VersionOfApi")
      val request = (v5_0_0_Request / "banks" / bankId / "customers" / "customer-number-query" / "overview").POST <@(user1)
      val response = makePostRequest(request, write(PostCustomerOverviewJsonV500(customer.customer_number)))
      Then("We should get a 200 with the account's currency and amount in their own fields")
      response.code should equal(200)
      val accounts = response.body.extractAs[CustomerOverviewJsonV500].accounts
      accounts.map(_.account_id) should equal(List(account.accountId.value))
      accounts.head.balance.currency should equal("EUR")
      accounts.head.balance.amount should equal(account.balance.toString())
    }
    Scenario(s"We will call the endpoint $ApiEndpoint1 and check each contract shows its own terms", ApiEndpoint1, VersionOfApi) {
      val customer: CustomerJsonV310 = createCustomerEndpointV500(bankId, "Evelin Doe", "+44 123 456")
      val account = createAccountOfCustomer(customer.customer_number)
      // two contracts with their own interest rate, and a branch code for both
      List((Some("contract-1"), "interest_rate", "1.5"), (Some("contract-2"), "interest_rate", "2.5"),
        (None, "branch_code", "branch-1")).foreach { case (contract, name, value) =>
        Await.result(
          AccountAttributeX.accountAttributeProvider.vend.createOrUpdateAccountAttribute(
            testBankId1, account.accountId, ProductCode("1234"), None,
            name, AccountAttributeType.STRING, value, contract),
          10.seconds)
      }
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomerOverview.toString)
      When(s"We make a request $VersionOfApi")
      val request = (v5_0_0_Request / "banks" / bankId / "customers" / "customer-number-query" / "overview").POST <@(user1)
      val response = makePostRequest(request, write(PostCustomerOverviewJsonV500(customer.customer_number)))
      Then("We should get a 200 with each contract's own interest rate and the shared branch code")
      response.code should equal(200)
      val contracts = response.body.extractAs[CustomerOverviewJsonV500].accounts.head.contracts.getOrElse(Nil)
      contracts.map(c => (c.contract_code, c.interest_rate, c.branch_code)).sortBy(_._1) should equal(List(
        ("contract-1", Some("1.5"), Some("branch-1")),
        ("contract-2", Some("2.5"), Some("branch-1"))))
    }
  }



  // Overview Flat
  Feature(s"$ApiEndpoint2 $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
      When(s"We make a request $VersionOfApi")
      val request = (v5_0_0_Request / "banks" / bankId / "customers" / "customer-number-query" / "overview-flat").POST
      val response = makePostRequest(request, write(PostCustomerOverviewJsonV500))
      Then("We should get a 401")
      response.code should equal(401)
      And("error should be " + AuthenticatedUserIsRequired)
      response.body.extractAs[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    }
  }

  Feature(s"$ApiEndpoint2 $VersionOfApi - Authorized access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint2, VersionOfApi) {
      When(s"We make a request $VersionOfApi")
      val request = (v5_0_0_Request / "banks" / bankId / "customers" / "customer-number-query" / "overview-flat").POST <@(user1)
      val response = makePostRequest(request, write(getCustomerJson))
      Then("We should get a 403")
      response.code should equal(403)
      And("error should be " + canGetCustomerOverviewFlat)
      val errorMessage = response.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (canGetCustomerOverviewFlat.toString()) should be (true)
    }
    Scenario(s"We will call the endpoint $ApiEndpoint2 with a user credentials and a proper role", ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomerOverviewFlat.toString)
      When(s"We make a request $VersionOfApi")
      val request = (v5_0_0_Request / "banks" / bankId / "customers" / "customer-number-query" / "overview-flat").POST <@(user1)
      val response = makePostRequest(request, write(getCustomerJson))
      Then("We should get a 404")
      response.code should equal(404)
      val errorMessage = response.body.extractAs[ErrorMessage].message
      errorMessage contains (CustomerNotFound) should be (true)
    }
    Scenario(s"We will call the endpoint $ApiEndpoint2 with a user credentials and a proper role and successful result", ApiEndpoint2, VersionOfApi) {
      val legalName = "Evelin Doe"
      val mobileNumber = "+44 123 456"
      val customer: CustomerJsonV310 = createCustomerEndpointV500(bankId, legalName, mobileNumber)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomerOverviewFlat.toString)
      When(s"We make a request $VersionOfApi")
      val request = (v5_0_0_Request / "banks" / bankId / "customers" / "customer-number-query" / "overview-flat").POST <@(user1)
      val response = makePostRequest(request, write(PostCustomerOverviewJsonV500(customer.customer_number)))
      Then("We should get a 200")
      response.code should equal(200)
      val infoPost = response.body.extractAs[CustomerOverviewFlatJsonV500]
      infoPost.legal_name should equal(legalName)
      infoPost.mobile_phone_number should equal(mobileNumber)
    }
    Scenario(s"We will call the endpoint $ApiEndpoint2 and check the balance of the customer's account", ApiEndpoint2, VersionOfApi) {
      val customer: CustomerJsonV310 = createCustomerEndpointV500(bankId, "Evelin Doe", "+44 123 456")
      val account = createAccountOfCustomer(customer.customer_number)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCustomerOverviewFlat.toString)
      When(s"We make a request $VersionOfApi")
      val request = (v5_0_0_Request / "banks" / bankId / "customers" / "customer-number-query" / "overview-flat").POST <@(user1)
      val response = makePostRequest(request, write(PostCustomerOverviewJsonV500(customer.customer_number)))
      Then("We should get a 200 with the account's currency and amount in their own fields")
      response.code should equal(200)
      val accounts = response.body.extractAs[CustomerOverviewFlatJsonV500].accounts
      accounts.map(_.account_id) should equal(List(account.accountId.value))
      accounts.head.balance.currency should equal("EUR")
      accounts.head.balance.amount should equal(account.balance.toString())
    }
  }
  
}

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
import code.api.util.APIUtil.OAuth._
import org.json4s.jvalue2extractable
import code.api.util.ApiRole.{CanGetCorrelatedUsersInfo, CanGetCorrelatedUsersInfoAtAnyBank}
import code.api.util.ErrorMessages.{CustomerNotFoundByCustomerId, UserHasMissingRoles, AuthenticatedUserIsRequired}
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.model.enums.UserAttributeType
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag
import org.json4s.jvalue2extractable

class CorrelatedUserInfoTest extends V400ServerSetup {
  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.getCorrelatedUsersInfoByCustomerId))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.getMyCorrelatedEntities))

  lazy val bankId = randomBankId

  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Unauthorized access") {
    lazy val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "customers" / customerId / "correlated-users").GET
      val response400 = makeGetRequest(request400)
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Authorized access without roles") {
    lazy val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "customers" / customerId / "correlated-users").GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 403")
      response400.code should equal(403)
      val errorMessage = response400.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (CanGetCorrelatedUsersInfoAtAnyBank.toString()) should be (true)
    }
  }
  
  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Authorized access with roles") {
    Scenario("We will call the endpoint without user credentials-bank level role", ApiEndpoint1, VersionOfApi) {
      lazy val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
      val link = createUserCustomerLink(bankId, resourceUser1.userId, customerId)
      
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCorrelatedUsersInfo.toString)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "customers" / customerId / "correlated-users").GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 200")
      response400.code should equal(200)
      val customerAndUsersWithAttributesResponseJson = response400.body.extractAs[CustomerAndUsersWithAttributesResponseJson]
      customerAndUsersWithAttributesResponseJson.customer.bank_id should be (bankId)
      customerAndUsersWithAttributesResponseJson.users.length should be (1)
    }

    Scenario("We will call the endpoint without user credentials - system level role", ApiEndpoint1, VersionOfApi) {
      lazy val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
      val link = createUserCustomerLink(bankId, resourceUser1.userId, customerId)
      
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetCorrelatedUsersInfoAtAnyBank.toString)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "customers" / customerId / "correlated-users").GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 200")
      response400.code should equal(200)
      val customerAndUsersWithAttributesResponseJson = response400.body.extractAs[CustomerAndUsersWithAttributesResponseJson]
      customerAndUsersWithAttributesResponseJson.customer.bank_id should be (bankId)
      customerAndUsersWithAttributesResponseJson.users.length should be (1)
    }

    // a Role at one bank must not reach a customer of another bank
    Scenario("We will not get a customer of another bank", ApiEndpoint1, VersionOfApi) {
      val otherBankId = createBank(code.api.util.APIUtil.generateUUID()).bankId.value
      val otherCustomerId = createAndGetCustomerIdViaEndpoint(otherBankId, resourceUser1.userId)
      createUserCustomerLink(otherBankId, resourceUser1.userId, otherCustomerId)
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCorrelatedUsersInfo.toString)
      When("We make a request v4.0.0 with the bank in the URL different from the customer's bank")
      val request400 = (v4_0_0_Request / "banks" / bankId / "customers" / otherCustomerId / "correlated-users").GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 404")
      response400.code should equal(404)
      response400.body.extractAs[ErrorMessage].message should startWith (CustomerNotFoundByCustomerId)
    }
  }


  Feature(s"test $ApiEndpoint2 version $VersionOfApi - Unauthorized access") {
    lazy val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "my" / "correlated-entities").GET
      val response400 = makeGetRequest(request400)
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint2 version $VersionOfApi - Authorized access") {
    Scenario("We will call the endpoint without user credentials-bank level role", ApiEndpoint1, VersionOfApi) {
      lazy val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
      val link = createUserCustomerLink(bankId, resourceUser1.userId, customerId)
      
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCorrelatedUsersInfo.toString)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "my" / "correlated-entities").GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 200")
      response400.code should equal(200)
      val correlatedEntities = response400.body.extractAs[CorrelatedEntities]
      correlatedEntities.correlated_entities.head.customer.bank_id should be (bankId)
      correlatedEntities.correlated_entities.head.users.length should be (1)
    }

    // another user linked to the same customer must not see the caller's co-user's personal attributes
    Scenario("We will not get other users' personal attributes", ApiEndpoint2, VersionOfApi) {
      val customerId = createAndGetCustomerIdViaEndpoint(bankId, resourceUser1.userId)
      createUserCustomerLink(bankId, resourceUser1.userId, customerId)
      createUserCustomerLink(bankId, resourceUser2.userId, customerId)
      val provider = code.users.UserAttributeProvider.userAttributeProvider.vend
      def addAttribute(userId: String, name: String, isPersonal: Boolean) = scala.concurrent.Await.result(
        provider.createOrUpdateUserAttribute(userId, None, name, UserAttributeType.STRING, "value", isPersonal),
        scala.concurrent.duration.Duration(10, "seconds"))
      addAttribute(resourceUser2.userId, "OTHER_PERSONAL", isPersonal = true)
      addAttribute(resourceUser2.userId, "OTHER_PUBLIC", isPersonal = false)
      addAttribute(resourceUser1.userId, "OWN_PERSONAL", isPersonal = true)
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "my" / "correlated-entities").GET <@(user1)
      val response400 = makeGetRequest(request400)
      Then("We should get a 200 without the other user's personal attribute")
      response400.code should equal(200)
      val entity = response400.body.extractAs[CorrelatedEntities].correlated_entities.find(_.customer.customer_id == customerId).get
      val names = entity.users.flatMap(_.user_attributes.map(_.name))
      names should contain ("OTHER_PUBLIC")
      names should contain ("OWN_PERSONAL")
      names should not contain ("OTHER_PERSONAL")
    }
  }

}

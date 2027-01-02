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

package code.api.v6_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import java.util.UUID
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON._
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.ErrorMessages
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class CounterpartyAttributeTest extends V600ServerSetup with DefaultUsers {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object Create extends Tag(nameOf(Implementations6_0_0.createCounterpartyAttribute))
  object Update extends Tag(nameOf(Implementations6_0_0.updateCounterpartyAttribute))
  object Delete extends Tag(nameOf(Implementations6_0_0.deleteCounterpartyAttribute))
  object GetAll extends Tag(nameOf(Implementations6_0_0.getAllCounterpartyAttributes))
  object GetOne extends Tag(nameOf(Implementations6_0_0.getCounterpartyAttributeById))

  val bankId = testBankId1.value
  val accountId = testAccountId1.value
  // The test data, counterparties included, is wiped before every scenario, so each scenario gets its
  // own counterparty and attribute, created on first use after that wipe.
  private var counterpartyOfThisScenario: Option[String] = None
  private var attributeOfThisScenario: Option[String] = None
  def counterpartyId: String = counterpartyOfThisScenario.getOrElse {
    val created = createMockCounterparty()
    counterpartyOfThisScenario = Some(created)
    created
  }
  def attributeId: String = attributeOfThisScenario.getOrElse {
    val created = createMockAttribute(counterpartyId)
    attributeOfThisScenario = Some(created)
    created
  }
  override def beforeEach(): Unit = {
    super.beforeEach()
    counterpartyOfThisScenario = None
    attributeOfThisScenario = None
  }

  def createMockCounterparty(): String = {
    val counterparty = createCounterparty(bankId, accountId, accountId, true, UUID.randomUUID.toString)
    counterparty.counterpartyId
  }

  def createMockAttribute(counterpartyId: String): String = {
    val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCounterpartyAttribute.toString)
    val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes").POST <@ user1
    val response = makePostRequest(request, write(counterpartyAttributeRequestJsonV600))
    Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    response.body.extractAs[CounterpartyAttributeResponseJsonV600].counterparty_attribute_id
  }

  Feature("Create Counterparty Attribute") {

    Scenario("401 Unauthorized", Create, VersionOfApi) {
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes").POST
      val response = makePostRequest(request, write(counterpartyAttributeRequestJsonV600))
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }

    Scenario("403 Forbidden (no role)", Create, VersionOfApi) {
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes").POST <@ user1
      val response = makePostRequest(request, write(counterpartyAttributeRequestJsonV600))
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.UserHasMissingRoles + CanCreateCounterpartyAttribute)
    }

    Scenario("201 Success + Field Echo", Create, VersionOfApi) {
      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCounterpartyAttribute.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes").POST <@ user1
      val response = makePostRequest(request, write(counterpartyAttributeRequestJsonV600))
      response.code should equal(201)
      val created = response.body.extractAs[CounterpartyAttributeResponseJsonV600]
      created.name should equal(counterpartyAttributeRequestJsonV600.name)
      created.attribute_type should equal(counterpartyAttributeRequestJsonV600.attribute_type)
      created.value should equal(counterpartyAttributeRequestJsonV600.value)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }

    Scenario("403 Forbidden when the Role was granted at a different bank", Create, VersionOfApi) {
      // A Counterparty Attribute belongs to one bank's account, so the Role that writes one belongs
      // to that bank too. Granting it at some other bank must authorise nothing here.
      val otherBankId = testBankId2.value
      val entitlement = Entitlement.entitlement.vend.addEntitlement(
        otherBankId, resourceUser1.userId, CanCreateCounterpartyAttribute.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes").POST <@ user1
      val response = makePostRequest(request, write(counterpartyAttributeRequestJsonV600))
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.UserHasMissingRoles + CanCreateCounterpartyAttribute)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }

    Scenario("400 Invalid Type", Create, VersionOfApi) {
      val badJson = counterpartyAttributeRequestJsonV600.copy(attribute_type = "UNSUPPORTED")
      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCounterpartyAttribute.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes").POST <@ user1
      val response = makePostRequest(request, write(badJson))
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should include("field can only accept")
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }

  Feature("Update Counterparty Attribute") {

    Scenario("401 Unauthorized", Update, VersionOfApi) {
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes" / attributeId).PUT
      val response = makePutRequest(request, write(counterpartyAttributeRequestJsonV600))
      response.code should equal(401)
    }

    Scenario("403 Forbidden", Update, VersionOfApi) {
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes" / attributeId).PUT <@ user1
      val response = makePutRequest(request, write(counterpartyAttributeRequestJsonV600))
      response.code should equal(403)
    }

    Scenario("200 Success", Update, VersionOfApi) {
      lazy val counterpartyId = createMockCounterparty()
      lazy val attributeId = createMockAttribute(counterpartyId)

      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanUpdateCounterpartyAttribute.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes" / attributeId).PUT <@ user1
      val response = makePutRequest(request, write(counterpartyAttributeRequestJsonV600))
      response.code should equal(200)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }

  Feature("Delete Counterparty Attribute") {
    Scenario("401 Unauthorized", Delete, VersionOfApi) {
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes" / attributeId).DELETE
      val response = makeDeleteRequest(request)
      response.code should equal(401)
    }

    Scenario("403 Forbidden", Delete, VersionOfApi) {
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes" / attributeId).DELETE <@ user1
      val response = makeDeleteRequest(request)
      response.code should equal(403)
    }

    Scenario("204 Success", Delete, VersionOfApi) {
      lazy val counterpartyId = createMockCounterparty()
      lazy val attributeId = createMockAttribute(counterpartyId)

      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanDeleteCounterpartyAttribute.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes" / attributeId).DELETE <@ user1
      val response = makeDeleteRequest(request)
      response.code should equal(204)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }

  Feature("Get All Counterparty Attributes") {
    Scenario("401 Unauthorized", GetAll, VersionOfApi) {
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes").GET
      val response = makeGetRequest(request)
      response.code should equal(401)
    }

    Scenario("403 Forbidden", GetAll, VersionOfApi) {
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes").GET <@ user1
      val response = makeGetRequest(request)
      response.code should equal(403)
    }

    Scenario("200 Success", GetAll, VersionOfApi) {
      lazy val counterpartyId = createMockCounterparty()
      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCounterpartyAttributes.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes").GET <@ user1
      val response = makeGetRequest(request)
      response.code should equal(200)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }

  Feature("Get Counterparty Attribute by ID") {

    Scenario("401 Unauthorized", GetOne, VersionOfApi) {
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes" / attributeId).GET
      val response = makeGetRequest(request)
      response.code should equal(401)
    }

    Scenario("403 Forbidden", GetOne, VersionOfApi) {
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes" / attributeId).GET <@ user1
      val response = makeGetRequest(request)
      response.code should equal(403)
    }

    Scenario("200 Success", GetOne, VersionOfApi) {
      lazy val counterpartyId = createMockCounterparty()
      lazy val attributeId = createMockAttribute(counterpartyId)
      val entitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCounterpartyAttribute.toString)
      val request = (v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyId / "attributes" / attributeId).GET <@ user1
      val response = makeGetRequest(request)
      response.code should equal(200)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }

  Feature("Counterparty Attributes are only reachable through the counterparty's own account") {

    Scenario("400 when the counterparty belongs to a different account", Create, GetAll, VersionOfApi) {
      Given("A counterparty of testAccount0, addressed through testAccount1")
      val otherAccountId = testAccountId0.value
      val counterpartyOfOtherAccount = createCounterparty(bankId, otherAccountId, otherAccountId, true, UUID.randomUUID.toString).counterpartyId
      val createEntitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanCreateCounterpartyAttribute.toString)
      val getEntitlement = Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, CanGetCounterpartyAttributes.toString)
      val attributesUrl = v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / counterpartyOfOtherAccount / "attributes"

      Then("Creating an attribute is refused and nothing is created")
      val createResponse = makePostRequest(attributesUrl.POST <@ user1, write(counterpartyAttributeRequestJsonV600))
      createResponse.code should equal(400)
      createResponse.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.CounterpartyNotFoundByCounterpartyId)

      And("Listing its attributes is refused")
      val listResponse = makeGetRequest(attributesUrl.GET <@ user1)
      listResponse.code should equal(400)
      listResponse.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.CounterpartyNotFoundByCounterpartyId)

      Entitlement.entitlement.vend.deleteEntitlement(createEntitlement)
      Entitlement.entitlement.vend.deleteEntitlement(getEntitlement)
    }

    Scenario("404 when the attribute belongs to a different counterparty", GetOne, Update, Delete, VersionOfApi) {
      Given("An attribute of one counterparty, addressed through another counterparty of the same account")
      val attributeOfFirstCounterparty = createMockAttribute(createMockCounterparty())
      val secondCounterparty = createMockCounterparty()
      val entitlements = List(CanGetCounterpartyAttribute, CanUpdateCounterpartyAttribute, CanDeleteCounterpartyAttribute).map(role =>
        Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, role.toString))
      val attributeUrl = v6_0_0_Request / "banks" / bankId / "accounts" / accountId / "counterparties" / secondCounterparty / "attributes" / attributeOfFirstCounterparty

      Then("Getting, updating and deleting it are all refused")
      val getResponse = makeGetRequest(attributeUrl.GET <@ user1)
      getResponse.code should equal(404)
      getResponse.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.CounterpartyAttributeNotFound)
      val updateResponse = makePutRequest(attributeUrl.PUT <@ user1, write(counterpartyAttributeRequestJsonV600))
      updateResponse.code should equal(404)
      val deleteResponse = makeDeleteRequest(attributeUrl.DELETE <@ user1)
      deleteResponse.code should equal(404)

      And("The attribute is untouched")
      scala.concurrent.Await.result(
        code.counterpartyattribute.CounterpartyAttributeX.counterpartyAttributeProvider.vend
          .getCounterpartyAttributeById(attributeOfFirstCounterparty),
        scala.concurrent.duration.Duration(10, "seconds")).isDefined should equal(true)

      entitlements.foreach(Entitlement.entitlement.vend.deleteEntitlement(_))
    }
  }
}

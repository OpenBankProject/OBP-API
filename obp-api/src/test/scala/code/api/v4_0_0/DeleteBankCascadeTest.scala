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
import org.json4s._
import code.DynamicData.{DynamicData, DynamicDataAccess, DynamicDataProvider}
import code.accountholders.MapperAccountHolders
import code.dynamicEntity.{DynamicEntity, DynamicEntityCommons, DynamicEntityProvider}
import net.liftweb.util.StringHelpers
import code.api.Constant
import java.util.concurrent.TimeUnit

import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.createViewJsonV300
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{CanDeleteBankCascade, canGetCustomersMinimalAtAllBanks}
import code.api.util.ErrorMessages.{UserHasMissingRoles, AuthenticatedUserIsRequired}
import code.api.util.{APIUtil, ApiRole}
import code.api.v3_1_0.CreateAccountResponseJsonV310
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.{Entitlement, MappedEntitlement}
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{AmountOfMoneyJsonV121, BankId, ErrorMessage}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class DeleteBankCascadeTest extends V400ServerSetup {

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * mvn test -D tagsToInclude
    *
    * This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.deleteBankCascade))
  
  lazy val addAccountJson = SwaggerDefinitionsJSON.createAccountRequestJsonV310.copy(user_id = resourceUser1.userId, balance = AmountOfMoneyJsonV121("EUR","0"))

  /** The record ids of the access rows granted at a space on an entity's records; the store has no such listing. */
  private def accessRowIdsAt(space: String, entityName: String): List[String] = {
    import doobie.implicits._
    code.api.util.DoobieUtil.runQuery(
      sql"SELECT dynamicdataid FROM dynamicdataaccess WHERE bankid = $space AND entityname = $entityName"
        .query[Option[String]].to[List]).map(_.orNull)
  }


  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Unauthorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      val bankId = createBank(APIUtil.generateUUID()).bankId.value
      When("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "management" / "cascading" / "banks" / bankId ).DELETE
      val response400 = makeDeleteRequest(request400)
      Then("We should get a 401")
      response400.code should equal(401)
      response400.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
    }
  }
  Feature(s"test $ApiEndpoint1 version $VersionOfApi - Authorized access") {
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, VersionOfApi) {
      When("We make a request v4.0.0")
      val bankId = createBank(APIUtil.generateUUID()).bankId.value
      val request400 = (v4_0_0_Request / "management" / "cascading" / "banks" / bankId ).DELETE <@(user1)
      val response400 = makeDeleteRequest(request400)
      Then("We should get a 403")
      response400.code should equal(403)
      val errorMessage = response400.body.extractAs[ErrorMessage].message
      errorMessage contains (UserHasMissingRoles) should be (true)
      errorMessage contains (CanDeleteBankCascade.toString()) should be (true)
    }
  }
  Feature(s"test $ApiEndpoint1 - Authorized access") {
    Scenario("We will call the endpoint with user credentials", ApiEndpoint1, VersionOfApi) {
      When("We grant the role")
      val bankId = createBank(APIUtil.generateUUID()).bankId.value
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.canCreateAccount.toString)
      And("We make a request v4.0.0")
      val request400 = (v4_0_0_Request / "banks" / bankId / "accounts" ).POST <@(user1)
      val response400 = makePostRequest(request400, write(addAccountJson))

  
      Then("We should get a 201")
      response400.code should equal(201)
      val account = response400.body.extractAs[CreateAccountResponseJsonV310]
      account.account_id should not be empty

      val postBodyView = createViewJsonV300.copy(name = "_cascade_delete", metadata_view = "_cascade_delete", is_public = false).toCreateViewJson
      createViewViaEndpoint(bankId, account.account_id, postBodyView, user1)
      
      createAccountAttributeViaEndpoint(
        bankId,
        account.account_id,
        "REQUIRED_CHALLENGE_ANSWERS",
        "2",
        "INTEGER",
        Some("LKJL98769F")
      )

      val customerNumber = createCustomerViaEndpointAndGetNumber(bankId, resourceUser1.userId)
      createAccountAttributeViaEndpoint(
        bankId,
        account.account_id,
        "customer_number",
        customerNumber,
        "STRING",
        None
      )

      grantUserAccessToViewViaEndpoint(
        bankId,
        account.account_id,
        resourceUser2.userId,
        user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_OWNER_VIEW_ID, is_system = true)
      )

      createWebhookViaEndpoint(
        bankId,
        account.account_id,
        resourceUser1.userId,
        user1
      )

      When("We grant the role")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.canDeleteBankCascade.toString)
      And("We make a delete cascade request v4.0.0")
      val deleteRequest400 = (v4_0_0_Request / "management" / "cascading" / "banks" / bankId ).DELETE <@(user1)
      val deleteResponse400 = makeDeleteRequest(deleteRequest400)
      Then("We should get a 200")
      deleteResponse400.code should equal(200)

      When("We try to delete one more time")
      makeDeleteRequest(request400).code should equal(404)

      // Bnam customers must be deleted as well
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canGetCustomersMinimalAtAllBanks.toString)
      When(s"We make a request $VersionOfApi")
      val request = (v4_0_0_Request / "customers-minimal").GET <@(user1)
      val response = makeGetRequest(request)
      Then("We should get a 200")
      response.code should equal(200)
      val responseBody = response.body.extractAs[CustomersMinimalJsonV400]
      responseBody.customers.length equals 0
    }
    Scenario("We delete a bank whose accounts have paid by transaction requests", ApiEndpoint1, VersionOfApi) {
      val bankId = createBank(APIUtil.generateUUID()).bankId.value
      val (fromAccountId, toAccountId, transactionRequestIds) = createPaymentsForDeleteCascade(bankId)
      doubleEntryBookTransactionsOfAccount(bankId, fromAccountId) should not be empty
      transactionRequestsAndChallenges(transactionRequestIds)._2 should not be empty

      When("We grant the role")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.canDeleteBankCascade.toString)
      And("We make a delete cascade request v4.0.0")
      val deleteRequest400 = (v4_0_0_Request / "management" / "cascading" / "banks" / bankId ).DELETE <@(user1)
      makeDeleteRequest(deleteRequest400).code should equal(200)

      Then("The double-entry book rows, transaction requests and challenges of its accounts are deleted")
      doubleEntryBookTransactionsOfAccount(bankId, fromAccountId) shouldBe empty
      doubleEntryBookTransactionsOfAccount(bankId, toAccountId) shouldBe empty
      val (transactionRequestsAfter, challengesAfter) = transactionRequestsAndChallenges(transactionRequestIds)
      transactionRequestsAfter shouldBe empty
      challengesAfter shouldBe empty
    }
    Scenario("We delete a bank that has dynamic entities, their records and a ZZ_BAK_ copy", ApiEndpoint1, VersionOfApi) {
      val bankId = createBank(APIUtil.generateUUID()).bankId.value
      val otherBankId = createBank(APIUtil.generateUUID()).bankId.value
      val owner = "bank-cascade-owner"
      val suffix = APIUtil.generateUUID().take(8).replace("-", "")
      def defineWithRecord(space: String, name: String): Unit = {
        DynamicEntityProvider.connectorMethodProvider.vend.createOrUpdate(DynamicEntityCommons(
          name, s"""{"$name":{"properties":{"${StringHelpers.snakify(name)}_id":{"type":"string"},"note":{"type":"string"}}}}""",
          None, owner, Some(space), hasPersonalEntity = false)).openOrThrowException("definition")
        DynamicDataProvider.connectorMethodProvider.vend.save(Some(space), name,
          JObject(JField(StringHelpers.snakify(name) + "_id", JString(APIUtil.generateUUID())), JField("note", JString("kept?"))),
          Some(owner), false).openOrThrowException("record")
      }
      defineWithRecord(bankId, s"Echo$suffix")
      defineWithRecord(bankId, s"ZZ_BAK_Echo$suffix")
      defineWithRecord(otherBankId, s"Echo$suffix")
      def definitionsAt(space: String) = DynamicEntity.findAllScoped(Some(space))
      def recordsAt(space: String) = DynamicData.findAll().filter(_.bankId.contains(space))
      val readRole = s"CanGetDynamicEntityRecord_Echo$suffix"
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, readRole)
      def readRoleGrantsAt(space: String) = MappedEntitlement.findAllByBankId(space).filter(_.roleName == readRole)
      definitionsAt(bankId) should have size 2
      recordsAt(bankId) should have size 2
      readRoleGrantsAt(bankId) should have size 1

      When("We grant the role and delete the bank with the cascading endpoint")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.canDeleteBankCascade.toString)
      makeDeleteRequest((v4_0_0_Request / "management" / "cascading" / "banks" / bankId).DELETE <@(user1)).code should equal(200)

      Then("The bank's definitions and records are gone, and the other bank keeps its own")
      definitionsAt(bankId) shouldBe empty
      recordsAt(bankId) shouldBe empty
      readRoleGrantsAt(bankId) shouldBe empty
      definitionsAt(otherBankId) should have size 1
      recordsAt(otherBankId) should have size 1
    }

    Scenario("We delete a bank whose id is the one that marks the system space", ApiEndpoint1, VersionOfApi) {
      val bankId = createBank(Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID).bankId.value
      val name = s"System${APIUtil.generateUUID().take(8).replace("-", "")}"
      // A system level definition and record, which are stored under that same marker.
      DynamicEntityProvider.connectorMethodProvider.vend.createOrUpdate(DynamicEntityCommons(
        name, s"""{"$name":{"properties":{"${StringHelpers.snakify(name)}_id":{"type":"string"},"note":{"type":"string"}}}}""",
        None, "bank-cascade-owner", None, hasPersonalEntity = false)).openOrThrowException("definition")
      DynamicDataProvider.connectorMethodProvider.vend.save(None, name,
        JObject(JField(StringHelpers.snakify(name) + "_id", JString(APIUtil.generateUUID())), JField("note", JString("kept"))),
        Some("bank-cascade-owner"), false).openOrThrowException("record")
      def systemDefinitions = DynamicEntity.findAll().filter(_.entityName == name)
      def systemRecords = DynamicData.findAll().filter(_.dynamicEntityName == name)
      systemDefinitions should have size 1
      systemRecords should have size 1

      When("We delete that bank with the cascading endpoint")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.canDeleteBankCascade.toString)
      makeDeleteRequest((v4_0_0_Request / "management" / "cascading" / "banks" / bankId).DELETE <@(user1)).code should equal(200)

      Then("The bank is gone, and the system level definition and its record are kept")
      code.model.dataAccess.MappedBank.findByBankId(BankId(bankId)).isDefined should equal(false)
      systemDefinitions should have size 1
      systemRecords should have size 1
    }

    Scenario("We delete a bank that has records whose definition is already gone", ApiEndpoint1, VersionOfApi) {
      val bankId = createBank(APIUtil.generateUUID()).bankId.value
      val otherBankId = createBank(APIUtil.generateUUID()).bankId.value
      // A definition can be deleted while personal records of it remain (its delete checks for community
      // records only), which leaves records, and the access rows granted on them, with no definition.
      val entityName = s"Gone${APIUtil.generateUUID().take(8).replace("-", "")}"
      def orphanAt(space: String): Unit = {
        val record = DynamicData.insert(dynamicDataId = APIUtil.generateUUID(), entityName = entityName,
          dataJson = "{}", bankId = Some(space), userId = Some("bank-cascade-owner"), isPersonalEntity = true,
          writerUserId = null, writerOnBehalfOfUserId = null)
        DynamicDataAccess.grant(bankId = Some(space), entityName = entityName,
          dynamicDataId = record.dynamicDataId.orNull, userId = resourceUser2.userId, canRead = true,
          canUpdate = false, canDelete = false, canGrant = false, grantedBy = "bank-cascade-owner")
      }
      orphanAt(bankId)
      orphanAt(otherBankId)
      def recordsAt(space: String) = DynamicData.findAll(Some(space), entityName, None)
      def accessRowsAt(space: String) = accessRowIdsAt(space, entityName)

      When("We delete the bank with the cascading endpoint")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.canDeleteBankCascade.toString)
      makeDeleteRequest((v4_0_0_Request / "management" / "cascading" / "banks" / bankId).DELETE <@(user1)).code should equal(200)

      Then("Those records and access rows go with the bank, and the other bank keeps its own")
      recordsAt(bankId) shouldBe empty
      accessRowsAt(bankId) shouldBe empty
      recordsAt(otherBankId) should have size 1
      accessRowsAt(otherBankId) should have size 1
    }

    Scenario("We delete a bank that shares an account id with another bank", ApiEndpoint1, VersionOfApi) {
      val bankId = createBank(APIUtil.generateUUID()).bankId.value
      val otherBankId = createBank(APIUtil.generateUUID()).bankId.value
      val accountId = createAccountViaEndpoint(bankId, addAccountJson, user1).account_id
      val customerId = createAndGetCustomerIdViaEndpoint(bankId)
      val otherCustomerId = createAndGetCustomerIdViaEndpoint(otherBankId)
      // Each bank links its own customer to its own account, and the two accounts have the same id.
      val links = code.customeraccountlinks.CustomerAccountLinkX.customerAccountLink.vend
      links.createCustomerAccountLink(customerId, bankId, accountId, "Owner").isDefined should equal(true)
      links.createCustomerAccountLink(otherCustomerId, otherBankId, accountId, "Owner").isDefined should equal(true)
      def customerExists(id: String) = code.customer.MappedCustomer.findByCustomerId(id).isDefined
      def linksAt(bank: String) = links.getCustomerAccountLinksByBankIdAccountId(bank, accountId).openOrThrowException("links")

      When("We delete the first bank with the cascading endpoint")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.canDeleteBankCascade.toString)
      makeDeleteRequest((v4_0_0_Request / "management" / "cascading" / "banks" / bankId).DELETE <@(user1)).code should equal(200)

      Then("Its customer and link are gone, and the other bank keeps its customer and link")
      customerExists(customerId) should equal(false)
      linksAt(bankId) shouldBe empty
      customerExists(otherCustomerId) should equal(true)
      linksAt(otherBankId) should have size 1
    }

    Scenario("We delete a bank whose accounts have holders", ApiEndpoint1, VersionOfApi) {
      val bankId = createBank(APIUtil.generateUUID()).bankId.value
      val accountId = createAccountViaEndpoint(bankId, addAccountJson, user1).account_id
      def accountHolders = MapperAccountHolders.findAll()
        .filter(holder => holder.accountBankPermalink == bankId && holder.accountPermalink == accountId)
      accountHolders should not be empty

      When("We grant the role")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.canDeleteBankCascade.toString)
      And("We delete the bank with the cascading endpoint")
      val deleteRequest400 = (v4_0_0_Request / "management" / "cascading" / "banks" / bankId ).DELETE <@(user1)
      makeDeleteRequest(deleteRequest400).code should equal(200)

      Then("The holders of its accounts are deleted")
      accountHolders shouldBe empty
    }
  }


}

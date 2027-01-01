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

package code.api.v7_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole
import code.api.util.ApiRole._
import code.entitlement.Entitlement
import code.scope.Scope
import code.setup.ServerSetupWithTestData
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.util.ApiVersion
import org.json4s.JsonDSL._
import org.json4s._
import org.json4s.native.JsonMethods.parse
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import java.util.UUID

/**
 * Deleting a Dynamic Entity deletes the grants of its record Roles, but only in its own space.
 *
 * A record Role is named after the entity alone (CanGetDynamicEntityRecord_<entity>), with no bank, so
 * an entity of the same name at another bank, or at SYS, uses the same Role names. Deleting one of
 * them used to delete every grant of those names at every bank, and to unregister the Roles while the
 * other entity still used them.
 */
class DynamicEntityDeleteEntitlementsTest extends ServerSetupWithTestData {

  object VersionOfApi extends Tag(ApiVersion.v7_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Http4s700DynamicEntityDefinitions.deleteDynamicEntityDefinitionCascade))

  private val SYS = DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID

  def v7 = baseRequest / "obp" / "v7.0.0"

  private def definitionsAt(bankId: String) = v7 / "management" / "banks" / bankId / "dynamic-entities"

  private def newEntityName(): String = "test_delete_grants_" + UUID.randomUUID().toString.take(8).replace("-", "")

  private def definition(entityName: String): JValue =
    ("entity_name" -> entityName) ~
    ("has_personal_entity" -> false) ~
    ("schema" -> parse(
      """{"description": "Entity for the delete-grants test.", "required": ["name"],
        | "properties": {"name": {"type": "string", "maxLength": 40, "minLength": 1, "example": "Test"}}}""".stripMargin))

  private def grant(bankId: String, userId: String, roleName: String): Unit =
    Entitlement.entitlement.vend.addEntitlement(bankId, userId, roleName)

  private def createdAt(bankId: String, entityName: String): String = {
    grant(bankId, resourceUser1.userId, canCreateDynamicEntityDefinition.toString)
    val response = makePostRequest(definitionsAt(bankId).POST <@ (user1), write(definition(entityName)))
    response.code should equal(201)
    (response.body \ "dynamic_entity_id").extractAs[String]
  }

  private def cascadeDelete(bankId: String, dynamicEntityId: String): Unit = {
    grant(bankId, resourceUser1.userId, canDeleteCascadeDynamicEntityDefinition.toString)
    makeDeleteRequest((definitionsAt(bankId) / "cascade" / dynamicEntityId).DELETE <@ (user1)).code should equal(204)
  }

  /** The bank ids at which user2 holds `roleName`. */
  private def user2BanksFor(roleName: String): Set[String] =
    Entitlement.entitlement.vend.getEntitlementsByUserId(resourceUser2.userId).openOr(Nil)
      .filter(_.roleName == roleName).map(_.bankId).toSet

  Feature("Deleting a Dynamic Entity leaves the grants of another space's entity of the same name") {

    Scenario("an entity named the same at a bank and at SYS: deleting one leaves the other's grants", ApiEndpoint1, VersionOfApi) {
      val entityName = newEntityName()
      val readRole = s"CanGetDynamicEntityRecord_$entityName"
      val bank = testBankId1.value

      Given(s"$entityName at ${bank} and at SYS, and user2 granted its read Role at both, and at the empty bank id")
      val atBank = createdAt(bank, entityName)
      val atSys = createdAt(SYS, entityName)
      grant(bank, resourceUser2.userId, readRole)
      grant(SYS, resourceUser2.userId, readRole)
      grant("", resourceUser2.userId, readRole)
      user2BanksFor(readRole) should equal(Set(bank, SYS, ""))

      When("the system level entity is deleted")
      cascadeDelete(SYS, atSys)

      Then("only the system space's grants are gone, SYS and the empty bank id")
      user2BanksFor(readRole) should equal(Set(bank))
      And("the Role is still registered, because the bank's entity still uses it")
      ApiRole.availableRoles should contain(readRole)

      When("the bank's entity is deleted too")
      cascadeDelete(bank, atBank)

      Then("its grant goes, and with no entity of that name left the Role is no longer registered")
      user2BanksFor(readRole) shouldBe empty
      ApiRole.availableRoles should not contain readRole
    }

    Scenario("the Scopes granted to a Consumer go with the entity, in its own space only", ApiEndpoint1, VersionOfApi) {
      val entityName = newEntityName()
      val readRole = s"CanGetDynamicEntityRecord_$entityName"
      val bank = testBankId1.value
      val consumerId = "delete-scopes-" + UUID.randomUUID().toString.take(8)
      def consumerBanksFor(roleName: String): Set[String] =
        Scope.scope.vend.getScopesByConsumerId(consumerId).openOr(Nil)
          .filter(_.roleName == roleName).map(_.bankId).toSet

      Given(s"$entityName at ${bank} and at SYS, and a Consumer given its read Role as a Scope at both, and at the empty bank id")
      val atBank = createdAt(bank, entityName)
      val atSys = createdAt(SYS, entityName)
      Scope.scope.vend.addScope(bank, consumerId, readRole)
      Scope.scope.vend.addScope(SYS, consumerId, readRole)
      Scope.scope.vend.addScope("", consumerId, readRole)
      consumerBanksFor(readRole) should equal(Set(bank, SYS, ""))

      When("the system level entity is deleted")
      cascadeDelete(SYS, atSys)

      Then("only the system space's Scopes are gone")
      consumerBanksFor(readRole) should equal(Set(bank))

      When("the bank's entity is deleted too")
      cascadeDelete(bank, atBank)

      Then("its Scope goes, so a new entity of that name starts with none")
      consumerBanksFor(readRole) shouldBe empty
    }

    Scenario("a cascade delete that replaces an earlier ZZ_BAK_ entity removes that entity's grants", ApiEndpoint1, VersionOfApi) {
      val entityName = newEntityName()
      val backupName = s"ZZ_BAK_$entityName"
      val backupReadRole = s"CanGetDynamicEntityRecord_$backupName"
      val bank = testBankId1.value

      Given(s"$entityName at $bank, an earlier $backupName there, and user2 granted that entity's read Role")
      val entityId = createdAt(bank, entityName)
      val entity = code.dynamicEntity.DynamicEntityProvider.connectorMethodProvider.vend.getById(Some(bank), entityId)
        .openOrThrowException("the entity should exist")
      code.dynamicEntity.DynamicEntityProvider.connectorMethodProvider.vend.createOrUpdate(code.dynamicEntity.DynamicEntityCommons(
        backupName, entity.metadataJson.replace(entityName, backupName), None, resourceUser2.userId, Some(bank),
        hasPersonalEntity = false)).isDefined should equal(true)
      grant(bank, resourceUser2.userId, backupReadRole)
      user2BanksFor(backupReadRole) should equal(Set(bank))

      When(s"$entityName is deleted with the cascade, which replaces $backupName with a copy of it")
      cascadeDelete(bank, entityId)

      Then("the copy exists, and user2 no longer holds a Role on it")
      code.dynamicEntity.DynamicEntityProvider.connectorMethodProvider.vend.getByEntityName(Some(bank), backupName)
        .isDefined should equal(true)
      user2BanksFor(backupReadRole) shouldBe empty
    }

    Scenario("the generated field Roles' grants go with the entity, and an explicit field Role's grants stay", ApiEndpoint1, VersionOfApi) {
      val entityName = newEntityName()
      val writeRole = s"CanWriteDynamicEntityField_${entityName}__internal_note"
      val readRole = s"CanGetDynamicEntityField_${entityName}__secret_note"
      val sharedRole = "CanWriteSharedField_" + entityName
      val bank = testBankId1.value
      val withFieldRoles: JValue =
        ("entity_name" -> entityName) ~
        ("has_personal_entity" -> false) ~
        ("schema" -> parse(
          s"""{"description": "Entity for the delete-grants test.", "required": ["name"],
             | "properties": {"name": {"type": "string", "maxLength": 40, "minLength": 1, "example": "Test"},
             | "internal_note": {"type": "string", "example": "note", "write_role_required": true},
             | "secret_note": {"type": "string", "example": "hush", "read_role_required": true},
             | "shared_note": {"type": "string", "example": "shared", "write_role": "$sharedRole"}}}""".stripMargin))
      def create(): String = {
        grant(bank, resourceUser1.userId, canCreateDynamicEntityDefinition.toString)
        val response = makePostRequest(definitionsAt(bank).POST <@ (user1), write(withFieldRoles))
        response.code should equal(201)
        (response.body \ "dynamic_entity_id").extractAs[String]
      }

      Given(s"$entityName at $bank with restricted fields, and user2 granted their field Roles")
      val entityId = create()
      grant(bank, resourceUser2.userId, writeRole)
      grant(bank, resourceUser2.userId, readRole)
      grant(bank, resourceUser2.userId, sharedRole)

      When("the entity is deleted and an entity of the same name is created again")
      cascadeDelete(bank, entityId)
      ApiRole.availableRoles should not contain writeRole
      val again = create()

      Then("user2 holds none of the generated field Roles, so cannot write or read those fields of the new entity")
      user2BanksFor(writeRole) shouldBe empty
      user2BanksFor(readRole) shouldBe empty
      And("the explicit Role, which other entities may share, is still held")
      user2BanksFor(sharedRole) should equal(Set(bank))
      cascadeDelete(bank, again)
    }
  }
}

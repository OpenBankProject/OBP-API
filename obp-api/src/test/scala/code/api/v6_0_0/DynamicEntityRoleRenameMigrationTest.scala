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

import code.api.Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID
import code.api.util.APIUtil
import code.api.util.migration.MigrationOfDynamicEntityRoleNames
import code.api.util.migration.RoleRows
import code.entitlement.MappedEntitlement
import code.group.GroupTrait
import code.migration.MigrationScriptLogProvider
import code.setup.ServerSetup
import org.scalatest.Tag

/**
 * The migration that moves stored Dynamic Entity Roles onto their new names and spaces.
 *
 * A Role rename is not like a Role that merely narrows: the old name stops existing, so an Entitlement
 * carrying it authorises nothing at all rather than authorising less. The mapping is one-to-one, which
 * is why this is migrated rather than left to every operator to re-grant, and these scenarios are what
 * say the mapping is the one intended.
 *
 * The migration runs in two passes, Record Roles first and Definition Roles later, and each is checked
 * for the decisions it makes rather than for examples of them. The Record pass: a Record Role is renamed
 * and moved to the system space; a Definition Role is left for the second pass; a Role that authorised
 * every bank has no successor and must be left for a human; and a Group holding only Record Roles moves
 * to the system space with them, while one holding a mix stays put so that its other Roles keep working.
 * The Definition pass: the System and BankLevel variants both become the one merged Role, at SYS and at
 * their bank respectively; the any-bank Roles are still left alone; and a Group the Record pass had to
 * leave behind, because it also held a Definition Role, can now move, while one holding a Role from
 * outside Dynamic Entities still cannot.
 */
class DynamicEntityRoleRenameMigrationTest extends ServerSetup {

  object RoleRenameMigration extends Tag("DynamicEntityRoleRenameMigration")

  private val suffix = APIUtil.generateUUID().take(8)
  private val userId = s"role-rename-user-$suffix"

  private def entitlementRowsFor(roleName: String): List[MappedEntitlement] =
    MappedEntitlement.findAllByUserId(userId).filter(_.roleName == roleName)

  private def giveEntitlement(bankId: String, roleName: String): Unit =
    MappedEntitlement.insert(bankId, userId, roleName, createdByProcess = "", grantedByUserId = None, groupId = None)

  // The Group is written through the provider, which stores the bank id as given ("" stays "") and the
  // Roles comma-joined, as the Mapper fixture did.
  private def makeGroup(name: String, bankId: String, roles: List[String]): GroupTrait =
    GroupTrait.group.vend.createGroup(Some(bankId), name, "role rename test", roles, isEnabled = true)
      .openOrThrowException(s"group $name should be created")

  // Read back as stored - the raw bank id and the comma-joined Roles - which is what the scenarios assert on.
  private def reloadGroup(groupName: String): RoleRows.GroupRow =
    RoleRows.groups().find(_.groupName == groupName).getOrElse(fail(s"group $groupName should exist"))

  Feature("The Dynamic Entity Role rename migration") {

    Scenario("it renames a Record Role and moves a system level one onto the system space", RoleRenameMigration) {
      val entity = s"country_$suffix"
      Given("a system level grant under the old name, and a bank level one")
      giveEntitlement("", s"CanCreateDynamicEntity_System$entity")
      giveEntitlement("bank_one", s"CanGetDynamicEntity_$entity")

      When("the migration runs")
      MigrationOfDynamicEntityRoleNames.renameEverywhere(s"roleRenameTest_$suffix") should equal(true)

      Then("the system level grant carries the new name at the system space")
      val systemRows = entitlementRowsFor(s"CanCreateDynamicEntityRecord_$entity")
      systemRows.size should equal(1)
      systemRows.head.bankId should equal(DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID)

      And("the bank level grant carries the new name and stays at its bank")
      val bankRows = entitlementRowsFor(s"CanGetDynamicEntityRecord_$entity")
      bankRows.size should equal(1)
      bankRows.head.bankId should equal("bank_one")

      And("nothing is left under the old names")
      entitlementRowsFor(s"CanCreateDynamicEntity_System$entity") shouldBe empty
      entitlementRowsFor(s"CanGetDynamicEntity_$entity") shouldBe empty
    }

    Scenario("it leaves a Definition Role and an any-bank Role alone", RoleRenameMigration) {
      Given("a Definition Role, which the Record pass leaves for the Definition pass")
      giveEntitlement("", "CanCreateSystemLevelDynamicEntity")
      And("an any-bank Role, which has no single successor")
      giveEntitlement("", "CanCreateAnyBankLevelDynamicEntity")

      When("the migration runs")
      MigrationOfDynamicEntityRoleNames.renameEverywhere(s"roleRenameTest2_$suffix")

      Then("both are untouched, name and bank id alike")
      val definitionRows = entitlementRowsFor("CanCreateSystemLevelDynamicEntity")
      definitionRows.size should equal(1)
      definitionRows.head.bankId should equal("")

      val anyBankRows = entitlementRowsFor("CanCreateAnyBankLevelDynamicEntity")
      anyBankRows.size should equal(1)
      anyBankRows.head.bankId should equal("")
    }

    Scenario("a Group of Record Roles moves to the system space; a mixed Group stays put", RoleRenameMigration) {
      val entity = s"parcel_$suffix"
      val pureName = s"pure_group_$suffix"
      val mixedName = s"mixed_group_$suffix"

      Given("a system level Group holding only Record Roles")
      makeGroup(pureName, "", List(s"CanCreateDynamicEntity_System$entity", s"CanGetDynamicEntity_System$entity"))
      And("another holding a Record Role and a Definition Role")
      makeGroup(mixedName, "", List(s"CanCreateDynamicEntity_System$entity", "CanCreateSystemLevelDynamicEntity"))

      When("the migration runs")
      MigrationOfDynamicEntityRoleNames.renameEverywhere(s"roleRenameTest3_$suffix")

      Then("the pure Group carries the new names and has moved to the system space")
      val pure = reloadGroup(pureName)
      pure.listOfRoles should equal(s"CanCreateDynamicEntityRecord_$entity,CanGetDynamicEntityRecord_$entity")
      pure.bankId should equal(DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID)

      And("the mixed Group carries the new name for its Record Role but stays at the empty bank id")
      val mixed = reloadGroup(mixedName)
      mixed.listOfRoles should equal(s"CanCreateDynamicEntityRecord_$entity,CanCreateSystemLevelDynamicEntity")
      mixed.bankId should equal("")
    }

    Scenario("the Definition pass merges the System and BankLevel variants, each in its own space", RoleRenameMigration) {
      Given("a system level Definition Role at the empty bank id, and a bank level one at its bank")
      giveEntitlement("", "CanUpdateSystemLevelDynamicEntity")
      giveEntitlement("bank_one", "CanUpdateBankLevelDynamicEntity")
      And("an any-bank Role, which has no single successor")
      giveEntitlement("", "CanGetAnyBankLevelDynamicEntities")

      When("the Definition pass runs")
      MigrationOfDynamicEntityRoleNames.renameDefinitionRolesEverywhere(s"definitionRoleRenameTest_$suffix") should equal(true)

      Then("both carry the merged name, the system one at the system space and the bank one at its bank")
      entitlementRowsFor("CanUpdateDynamicEntityDefinition").map(_.bankId).sorted should equal(
        List(DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, "bank_one").sorted)

      And("nothing is left under the old names")
      entitlementRowsFor("CanUpdateSystemLevelDynamicEntity") shouldBe empty
      entitlementRowsFor("CanUpdateBankLevelDynamicEntity") shouldBe empty

      And("the any-bank Role is untouched")
      val anyBankRows = entitlementRowsFor("CanGetAnyBankLevelDynamicEntities")
      anyBankRows.size should equal(1)
      anyBankRows.head.bankId should equal("")
    }

    Scenario("the Definition pass moves a Group the Record pass left behind, but not one holding another kind of Role", RoleRenameMigration) {
      val entity = s"field_$suffix"
      val leftBehindName = s"left_behind_group_$suffix"
      val otherRoleName = s"other_role_group_$suffix"

      Given("a system level Group holding a Record Role and a Definition Role, which the Record pass left at the empty bank id")
      makeGroup(leftBehindName, "", List(s"CanCreateDynamicEntity_System$entity", "CanDeleteSystemLevelDynamicEntity"))
      MigrationOfDynamicEntityRoleNames.renameEverywhere(s"roleRenameTest4_$suffix")
      reloadGroup(leftBehindName).bankId should equal("")
      And("another holding a Definition Role and a Role from outside Dynamic Entities")
      makeGroup(otherRoleName, "", List("CanDeleteSystemLevelDynamicEntity", "CanGetAnyUser"))

      When("the Definition pass runs")
      MigrationOfDynamicEntityRoleNames.renameDefinitionRolesEverywhere(s"definitionRoleRenameTest2_$suffix")

      Then("the left-behind Group carries the new names and has moved to the system space")
      val leftBehind = reloadGroup(leftBehindName)
      leftBehind.listOfRoles should equal(s"CanCreateDynamicEntityRecord_$entity,CanDeleteDynamicEntityDefinition")
      leftBehind.bankId should equal(DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID)

      And("the other Group carries the new name but stays at the empty bank id, where CanGetAnyUser belongs")
      val other = reloadGroup(otherRoleName)
      other.listOfRoles should equal("CanDeleteDynamicEntityDefinition,CanGetAnyUser")
      other.bankId should equal("")
    }
  }

  // Two stored grants can have the same successor, and the successor can already be stored, for
  // example after an earlier run of the migration that stopped part way. The unique index on
  // (bank id, user id, role name) then refuses the rename, and the boot that runs the migration
  // stopped there. Each scenario uses its own user, so the rows of one cannot meet those of another.

  private def entitlementsOf(user: String): List[RoleRows.EntitlementRow] =
    RoleRows.entitlements().filter(_.userId == user)

  private def grant(user: String, bankId: String, roleName: String): Long = {
    MappedEntitlement.insert(bankId, user, roleName, createdByProcess = "", grantedByUserId = None, groupId = None)
    entitlementsOf(user).filter(e => e.bankId == bankId && e.roleName == roleName).map(_.id).max
  }

  private def remark(migrationName: String): String =
    MigrationScriptLogProvider.migrationScriptLogProvider.vend.getMigrationScriptLogs()
      .find(_.name == migrationName).map(_.remark).getOrElse("")

  // SQL Server and MySQL (MariaDB is reached through the MySQL driver) compare text without case by default.
  private val comparesWithoutCase = {
    val driver = APIUtil.getPropsValue("db.driver").openOr("").toLowerCase
    driver.contains("sqlserver") || driver.contains("mysql")
  }

  Feature("The Dynamic Entity Role rename migration when two grants end up as one") {

    Scenario("the Record pass keeps one grant where a System twin, a plain Role and the new name meet", RoleRenameMigration) {
      val user = s"collide-record-${APIUtil.generateUUID().take(8)}"
      val entity = s"TESTING_$suffix"
      Given("a user holding the System twin and the plain Role at the empty bank id, which both become one Role at SYS")
      val twin = grant(user, "", s"CanGetDynamicEntity_System$entity")
      val plain = grant(user, "", s"CanGetDynamicEntity_$entity")
      And("holding a Role whose new name is already stored at SYS, as an earlier, interrupted run leaves it")
      val alreadyRenamed = grant(user, DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, s"CanCreateDynamicEntityRecord_$entity")
      val notYetRenamed = grant(user, "", s"CanCreateDynamicEntity_System$entity")
      And("holding a bank level Role whose new name is already stored at the same bank")
      val bankRenamed = grant(user, "bank_one", s"CanDeleteDynamicEntityRecord_$entity")
      val bankOld = grant(user, "bank_one", s"CanDeleteDynamicEntity_$entity")

      When("the Record pass runs")
      val migrationName = s"roleRenameCollision_$suffix"
      MigrationOfDynamicEntityRoleNames.renameEverywhere(migrationName) should equal(true)

      Then("the user holds each new Role once, at its space")
      entitlementsOf(user).map(e => (e.bankId, e.roleName)).sorted should equal(List(
        (DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, s"CanCreateDynamicEntityRecord_$entity"),
        (DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, s"CanGetDynamicEntityRecord_$entity"),
        ("bank_one", s"CanDeleteDynamicEntityRecord_$entity")
      ).sorted)

      And("a grant already under its new name is kept, and of two old grants the one with the lower id is kept")
      entitlementsOf(user).map(_.id).sorted should equal(List(math.min(twin, plain), alreadyRenamed, bankRenamed).sorted)
      List(math.max(twin, plain), notYetRenamed, bankOld).foreach(id => entitlementsOf(user).map(_.id) should not contain id)

      And("the migration log says which grants were merged")
      remark(migrationName) should include("merged 3 row(s)")
    }

    Scenario("the Definition pass keeps one grant where several old Roles and the new name meet", RoleRenameMigration) {
      val user = s"collide-definition-${APIUtil.generateUUID().take(8)}"
      Given("a user holding the System and the BankLevel create Role at the empty bank id, which both become one Role at SYS")
      val systemLevel = grant(user, "", "CanCreateSystemLevelDynamicEntity")
      val bankLevel = grant(user, "", "CanCreateBankLevelDynamicEntity")
      And("holding a bank level Role whose new name is already stored at that bank")
      val alreadyRenamed = grant(user, "bank_one", "CanUpdateDynamicEntityDefinition")
      val notYetRenamed = grant(user, "bank_one", "CanUpdateBankLevelDynamicEntity")

      When("the Definition pass runs")
      val migrationName = s"definitionRoleRenameCollision_$suffix"
      MigrationOfDynamicEntityRoleNames.renameDefinitionRolesEverywhere(migrationName) should equal(true)

      Then("the user holds each new Role once, at its space")
      entitlementsOf(user).map(e => (e.bankId, e.roleName)).sorted should equal(List(
        (DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, "CanCreateDynamicEntityDefinition"),
        ("bank_one", "CanUpdateDynamicEntityDefinition")
      ).sorted)
      entitlementsOf(user).map(_.id).sorted should equal(List(math.min(systemLevel, bankLevel), alreadyRenamed).sorted)
      entitlementsOf(user).map(_.id) should not contain notYetRenamed

      And("the migration log says which grants were merged")
      remark(migrationName) should include("merged 2 row(s)")
    }

    Scenario("names that differ only in case meet where the database compares them without case", RoleRenameMigration) {
      val user = s"collide-case-${APIUtil.generateUUID().take(8)}"
      Given("an old Role whose new name differs only in case from one already stored at SYS")
      grant(user, DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, s"CanGetDynamicEntityRecord_CASE$suffix")
      grant(user, "", s"CanGetDynamicEntity_Systemcase$suffix")

      When("the Record pass runs")
      MigrationOfDynamicEntityRoleNames.renameEverywhere(s"roleRenameCaseCollision_$suffix") should equal(true)

      Then("SQL Server and MySQL, whose unique index ignores case, keep one grant; a database that compares case keeps both")
      entitlementsOf(user).size should equal(if (comparesWithoutCase) 1 else 2)
    }
  }
}

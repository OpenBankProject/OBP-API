package code.dynamicEntity

import code.DynamicData.{DynamicData, MappedDynamicDataProvider}
import code.api.util.APIUtil
import code.setup.ServerSetup
import net.liftweb.common.Full
import org.json4s.JObject
import org.json4s.JsonDSL._
import net.liftweb.util.Helpers

/**
 * Creating a dynamic-entity record must INSERT, never overwrite a row that already holds the id.
 *
 * The record id can be supplied by the caller in the request body, and `dynamicdataid` is unique
 * within one space: one bank (or none) and one entity (index
 * dynamicdata_bankid_dynamicentityname_dynamicdataid). An id-keyed upsert on the create path would
 * let anyone who names an existing id rewrite that row, and because the write also sets `userid`,
 * `ispersonalentity` and the other owner columns, it would re-own it.
 *
 * Mapper's create path was `DynamicData.create.DynamicDataId(id)...saveMe()`, an INSERT, so a
 * duplicate id hit the unique index and came back as a Failure with the existing row untouched.
 * These scenarios pin that: in the same space a duplicate id is refused, in another space the same
 * id is a record of its own, the existing row is untouched either way, and the update path is the
 * one allowed to rewrite - after `get` has scoped the lookup by user and bank.
 */
class DynamicDataCreateIsInsertOnlyTest extends ServerSetup {

  // getIdName turns "<entity>_Id" into snake_case, so an all-lowercase entity name keeps the
  // id field predictable: insertonlyprobe_id.
  private val entityName = "insertonlyprobe"
  private val idField = "insertonlyprobe_id"

  private def body(id: String, marker: String): JObject =
    (idField -> id) ~ ("marker" -> marker)

  Feature("creating a record whose id already exists") {

    def victimRecord(victimBank: Option[String], victimUser: Option[String]): String = {
      val victimId = APIUtil.generateUUID()
      MappedDynamicDataProvider.save(
        victimBank, entityName, body(victimId, "victim data"), victimUser,
        isPersonalEntity = true) match {
        case Full(_) => victimId // the victim's record now exists
        case other => fail(s"the first create must succeed, got $other")
      }
    }

    def victimRowIsIntact(victimBank: Option[String], victimUser: Option[String], victimId: String): Unit =
      DynamicData.find(victimBank, entityName, victimId, Some(DynamicData.Ownership(true, victimUser))) match {
        case Full(row) =>
          row.dataJson should include("victim data")
          row.dataJson should not include "attacker data"
          row.userId should equal(victimUser)
          row.bankId should equal(victimBank)
        case other => fail(s"the victim's record must still be there, got $other")
      }

    Scenario("in the same space, is refused and does not overwrite or re-own the existing row") {
      val victimBank = Some("insertonly-victim-bank")
      val victimUser = Some("insertonly-victim-user")
      val victimId = victimRecord(victimBank, victimUser)

      // Someone else creates in the same bank and entity, naming the victim's id. Under an upsert
      // this rewrote the row.
      val attackerResult = MappedDynamicDataProvider.save(
        victimBank, entityName, body(victimId, "attacker data"),
        Some("insertonly-attacker-user"), isPersonalEntity = true)

      attackerResult.isDefined should equal(false)
      victimRowIsIntact(victimBank, victimUser, victimId)

      DynamicData.delete(victimBank, entityName, victimId)
    }

    Scenario("in another space, is a record of its own and leaves the existing row alone") {
      val victimBank = Some("insertonly-victim-bank-2")
      val victimUser = Some("insertonly-victim-user-2")
      val victimId = victimRecord(victimBank, victimUser)

      val attackerBank = Some("insertonly-attacker-bank")
      val attackerUser = Some("insertonly-attacker-user")
      MappedDynamicDataProvider.save(attackerBank, entityName, body(victimId, "attacker data"),
        attackerUser, isPersonalEntity = true).isDefined should equal(true)

      victimRowIsIntact(victimBank, victimUser, victimId)
      DynamicData.find(attackerBank, entityName, victimId, Some(DynamicData.Ownership(true, attackerUser))) match {
        case Full(row) =>
          row.dataJson should include("attacker data")
          row.bankId should equal(attackerBank)
        case other => fail(s"the record in the other space must be readable, got $other")
      }

      DynamicData.delete(victimBank, entityName, victimId)
      DynamicData.delete(attackerBank, entityName, victimId)
    }
  }

  Feature("the update path") {

    Scenario("still rewrites the record it was given, for its owner") {
      val id = APIUtil.generateUUID()
      val bank = Some("insertonly-update-bank")
      val user = Some("insertonly-update-user-" + Helpers.randomString(6).toLowerCase)

      MappedDynamicDataProvider.save(bank, entityName, body(id, "before"), user,
        isPersonalEntity = true).isDefined should equal(true)

      MappedDynamicDataProvider.update(bank, entityName, body(id, "after"), id, user,
        isPersonalEntity = true).isDefined should equal(true)

      DynamicData.find(bank, entityName, id, Some(DynamicData.Ownership(true, user))) match {
        case Full(row) =>
          row.dataJson should include("after")
          row.userId should equal(user)
        case other => fail(s"the updated record must be readable, got $other")
      }

      DynamicData.delete(bank, entityName, id)
    }
  }
}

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
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic
import code.DynamicData.DynamicDataProvider
import code.api.Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID
import code.api.dynamic.endpoint.helper.DynamicEndpointHelper
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{canCreateBankLevelDynamicEndpoint, canCreateBankLevelEndpointMapping, canCreateDynamicEndpoint, canCreateEndpointMapping}
import code.dynamicEntity.{DynamicEntityCommons, DynamicEntityProvider}
import code.dynamicentitywebhook.DynamicEntityWebhooks
import code.entitlement.Entitlement
import code.messageoutbox.MessageOutbox
import com.openbankproject.commons.util.ApiVersion
import org.json4s.JsonAST._
import org.json4s.JsonDSL._
import org.json4s.native.JsonMethods.{compact, render}
import org.scalatest.Tag
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic

/**
 * This suite drives a Dynamic Endpoint whose host is `dynamic_entity` end to end: a swagger whose
 * operations are served from a Dynamic Entity's records through Endpoint Mappings, called at
 * /obp/dynamic-endpoint/... like any client would call it.
 *
 * It checks that a PUT updates the record its URL names, in place: the record keeps its id, its values
 * change, no second record appears, and the entity's webhooks see one UPDATED. A PUT used to delete the
 * record and create a new one with a new id, which a client holding the id lost track of, and which
 * webhooks saw as DELETED then CREATED.
 */
class DynamicEndpointBackedByDynamicEntityTest extends V400ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object DynamicEndpointPut extends Tag("dynamicEndpoint PUT backed by a Dynamic Entity")
  object DynamicEndpointPost extends Tag("dynamicEndpoint POST backed by a Dynamic Entity")

  private def newSuffix = java.util.UUID.randomUUID().toString.replace("-", "").take(8)
  private val suffix = newSuffix
  private val entityName = s"gadget_$suffix"
  private val idField = s"${entityName}_id"
  private val collectionPath = s"gadgets-$suffix"

  /** A swagger served from the Dynamic Entity: create, read one, update one. */
  private val swagger: String = swaggerFor(suffix)

  private def swaggerFor(suffix: String): String = {
    val collectionPath = s"gadgets-$suffix"
    s"""{
       |  "swagger": "2.0",
       |  "info": {"title": "Gadgets $suffix", "version": "1.0.0"},
       |  "definitions": {
       |    "Gadget": {
       |      "type": "object",
       |      "properties": {
       |        "gadget_id": {"type": "string", "example": "a1"},
       |        "name": {"type": "string", "example": "lamp"},
       |        "status": {"type": "string", "example": "OPEN"}
       |      }
       |    }
       |  },
       |  "paths": {
       |    "/$collectionPath": {
       |      "post": {
       |        "operationId": "POST_gadget_$suffix",
       |        "consumes": ["application/json"], "produces": ["application/json"],
       |        "parameters": [{"in": "body", "name": "body", "required": true, "schema": {"$$ref": "#/definitions/Gadget"}}],
       |        "responses": {"201": {"description": "Created", "schema": {"$$ref": "#/definitions/Gadget"}}},
       |        "summary": "Create a gadget $suffix"
       |      }
       |    },
       |    "/$collectionPath/{gadget_id}": {
       |      "get": {
       |        "operationId": "GET_gadget_$suffix",
       |        "produces": ["application/json"],
       |        "parameters": [{"in": "path", "name": "gadget_id", "required": true, "type": "string"}],
       |        "responses": {"200": {"description": "OK", "schema": {"$$ref": "#/definitions/Gadget"}}},
       |        "summary": "Get a gadget $suffix"
       |      },
       |      "put": {
       |        "operationId": "PUT_gadget_$suffix",
       |        "consumes": ["application/json"], "produces": ["application/json"],
       |        "parameters": [
       |          {"in": "path", "name": "gadget_id", "required": true, "type": "string"},
       |          {"in": "body", "name": "body", "required": true, "schema": {"$$ref": "#/definitions/Gadget"}}
       |        ],
       |        "responses": {"200": {"description": "OK", "schema": {"$$ref": "#/definitions/Gadget"}}},
       |        "summary": "Update a gadget $suffix"
       |      }
       |    }
       |  },
       |  "host": "dynamic_entity",
       |  "schemes": ["https"]
       |}""".stripMargin
  }

  /** Each response field read from the entity, the record found by its id field. */
  private val responseMapping: JValue = responseMappingFor(entityName)

  private def responseMappingFor(entityName: String): JValue = {
    val idField = s"${entityName}_id"
    def from(field: String): JValue = ("entity" -> entityName) ~ ("field" -> field) ~ ("query" -> idField)
    ("gadget_id" -> from(idField)) ~ ("name" -> from("name")) ~ ("status" -> from("status"))
  }

  /** The entity's fields taken from the request body. */
  private val requestMapping: JValue = ("name" -> "name") ~ ("status" -> "status")

  /** The ResourceDoc OBP generated for one operation of the swagger. */
  private def generatedDoc(verb: String, url: String) =
    DynamicEndpointHelper.doc.find(doc => doc.requestVerb == verb && doc.requestUrl.endsWith(url))
      .getOrElse(fail(s"no generated ResourceDoc for $verb $url"))

  private def dynamicEndpoint(segments: String*) = segments.foldLeft(baseRequest / "obp" / "dynamic-endpoint")(_ / _)

  Feature("A Dynamic Endpoint backed by a Dynamic Entity") {

    Scenario("a PUT updates the record its URL names in place: same id, new values, one UPDATED", DynamicEndpointPut, VersionOfApi) {
      Given("a system level Dynamic Entity, and a webhook on it")
      val entityId = DynamicEntityProvider.connectorMethodProvider.vend.createOrUpdate(DynamicEntityCommons(
        entityName,
        // With `required`, as every definition made through the API has it: record validation reads it.
        s"""{"$entityName":{"required":[],"properties":{"name":{"type":"string","example":"lamp"},"status":{"type":"string","example":"OPEN"}}}}""",
        None, resourceUser1.userId, None, hasPersonalEntity = false)).openOrThrowException("entity").dynamicEntityId.get
      val webhook = DynamicEntityWebhooks.dynamicEntityWebhookProvider.vend.create(DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID,
        entityId, entityName, s"https://receiver-$suffix.invalid/hook", List("CREATED", "UPDATED", "DELETED"), Nil,
        isActive = true, "", resourceUser1.userId).openOrThrowException("webhook")

      And("a Dynamic Endpoint served from it, with an Endpoint Mapping for each operation")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateDynamicEndpoint.toString)
      val createdEndpoint = makePostRequest((v4_0_0_Request / "management" / "dynamic-endpoints").POST <@ (user1), swagger)
      withClue(createdEndpoint.body) { createdEndpoint.code should equal(201) }

      val postDoc = generatedDoc("POST", s"/$collectionPath")
      val getDoc = generatedDoc("GET", s"/$collectionPath/GADGET_ID")
      val putDoc = generatedDoc("PUT", s"/$collectionPath/GADGET_ID")

      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateEndpointMapping.toString)
      List(postDoc, getDoc, putDoc).foreach { doc =>
        val mapping = compact(render(("operation_id" -> doc.operationId) ~
          ("request_mapping" -> requestMapping) ~ ("response_mapping" -> responseMapping)))
        val created = makePostRequest((v4_0_0_Request / "management" / "endpoint-mappings").POST <@ (user1), mapping)
        withClue(created.body) { created.code should equal(201) }
        doc.roles.toList.flatten.foreach(role => Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, role.toString))
      }

      When("a gadget is created through the endpoint")
      val created = makePostRequest(dynamicEndpoint(collectionPath).POST <@ (user1),
        compact(render(("name" -> "lamp") ~ ("status" -> "OPEN"))))
      // Success, whichever code: the dispatcher answers 200 for every operation, not the swagger's 201.
      withClue(created.body) { List(200, 201) should contain(created.code) }
      val gadgetId = (created.body \ "gadget_id").extractAs[String]
      gadgetId should not be empty

      When("it is changed with a PUT")
      val updated = makePutRequest(dynamicEndpoint(collectionPath, gadgetId).PUT <@ (user1),
        compact(render(("name" -> "brighter lamp") ~ ("status" -> "CLOSED"))))
      withClue(updated.body) { updated.code should equal(200) }

      Then("the response is the same record, with the new values")
      (updated.body \ "gadget_id").extractAs[String] should equal(gadgetId)
      (updated.body \ "name").extractAs[String] should equal("brighter lamp")
      (updated.body \ "status").extractAs[String] should equal("CLOSED")

      And("reading it by its id gives the new values")
      val read = makeGetRequest(dynamicEndpoint(collectionPath, gadgetId).GET <@ (user1))
      withClue(read.body) { read.code should equal(200) }
      (read.body \ "status").extractAs[String] should equal("CLOSED")

      And("the entity still holds exactly one record, under the same id")
      val records = DynamicDataProvider.connectorMethodProvider.vend.getAllCommunity(None, entityName)
      records.flatMap(_.dynamicDataId) should equal(List(gadgetId))

      And("the webhook saw it created and then updated, never deleted")
      val queued = MessageOutbox.findWebhookRows(webhook.webhookId, None, Int.MaxValue, 0)
        .sortBy(_.id)
      queued.map(_.operationName) should equal(List("dynamic_entity.record.created", "dynamic_entity.record.updated"))
      queued.foreach(_.payloadJson should include(gadgetId))
    }

    Scenario("a POST on a bank level endpoint creates the record at its bank, without write-restricted fields", DynamicEndpointPost, VersionOfApi) {
      val suffix = newSuffix
      val entityName = s"gadget_$suffix"
      val collectionPath = s"gadgets-$suffix"
      val bankId = testBankId1.value

      Given("a Dynamic Entity at the bank whose status only a holder of its write role may set, and a system one of the same name")
      DynamicEntityProvider.connectorMethodProvider.vend.createOrUpdate(DynamicEntityCommons(entityName,
        s"""{"$entityName":{"required":[],"properties":{"name":{"type":"string","example":"lamp"},"status":{"type":"string","example":"OPEN","write_role_required":true}}}}""",
        None, resourceUser1.userId, Some(bankId), hasPersonalEntity = false)).openOrThrowException("bank entity")
      DynamicEntityProvider.connectorMethodProvider.vend.createOrUpdate(DynamicEntityCommons(entityName,
        s"""{"$entityName":{"required":[],"properties":{"name":{"type":"string","example":"lamp"},"status":{"type":"string","example":"OPEN"}}}}""",
        None, resourceUser1.userId, None, hasPersonalEntity = false)).openOrThrowException("system entity")

      And("a Dynamic Endpoint at the bank served from it, with an Endpoint Mapping for its POST")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canCreateBankLevelDynamicEndpoint.toString)
      val createdEndpoint = makePostRequest((v4_0_0_Request / "management" / "banks" / bankId / "dynamic-endpoints").POST <@ (user1), swaggerFor(suffix))
      withClue(createdEndpoint.body) { createdEndpoint.code should equal(201) }

      val postDoc = generatedDoc("POST", s"/$collectionPath")
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, canCreateBankLevelEndpointMapping.toString)
      val mapping = compact(render(("operation_id" -> postDoc.operationId) ~
        ("request_mapping" -> requestMapping) ~ ("response_mapping" -> responseMappingFor(entityName))))
      val createdMapping = makePostRequest((v4_0_0_Request / "management" / "banks" / bankId / "endpoint-mappings").POST <@ (user1), mapping)
      withClue(createdMapping.body) { createdMapping.code should equal(201) }
      postDoc.roles.toList.flatten.foreach(role => Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, role.toString))

      When("a gadget is created through the endpoint, with a status")
      val created = makePostRequest(dynamicEndpoint("banks", bankId, collectionPath).POST <@ (user1),
        compact(render(("name" -> "lamp") ~ ("status" -> "OPEN"))))
      withClue(created.body) { List(200, 201) should contain(created.code) }

      Then("the record is at the bank, without the status")
      val atBank = DynamicDataProvider.connectorMethodProvider.vend.getAllCommunity(Some(bankId), entityName)
      atBank.size should equal(1)
      val stored = com.openbankproject.commons.util.JsonAliases.parse(atBank.head.dataJson)
      (stored \ "name") should equal(JString("lamp"))
      (stored \ "status") should equal(JNothing)

      And("the system entity of the same name holds no record")
      DynamicDataProvider.connectorMethodProvider.vend.getAllCommunity(None, entityName) shouldBe empty
    }
  }
}

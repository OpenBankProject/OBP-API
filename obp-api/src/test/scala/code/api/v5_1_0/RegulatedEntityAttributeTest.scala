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

package code.api.v5_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON._
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.ErrorMessages
import code.api.v5_1_0.Http4s510.Implementations5_1_0
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class RegulatedEntityAttributeTest extends V510ServerSetup with DefaultUsers {

  object VersionOfApi extends Tag(ApiVersion.v5_1_0.toString)
  object Create extends Tag(nameOf(Implementations5_1_0.createRegulatedEntityAttribute))
  object Update extends Tag(nameOf(Implementations5_1_0.updateRegulatedEntityAttribute))
  object Delete extends Tag(nameOf(Implementations5_1_0.deleteRegulatedEntityAttribute))
  object GetAll extends Tag(nameOf(Implementations5_1_0.getAllRegulatedEntityAttributes))
  object GetOne extends Tag(nameOf(Implementations5_1_0.getRegulatedEntityAttributeById))

  lazy val entityId = createMockRegulatedEntity()
  lazy val attributeId = createMockAttribute(entityId)
  
  def createMockRegulatedEntity(): String = {
    val json = regulatedEntityPostJsonV510
    val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanCreateRegulatedEntity.toString)
    val request = (v5_1_0_Request / "regulated-entities").POST <@ user1
    val response = makePostRequest(request, write(json))
    Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    (response.body.extractAs[RegulatedEntityJsonV510].entity_id)
  }

  def createMockAttribute(entityId: String): String = {
    val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanCreateRegulatedEntityAttribute.toString)
    val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes").POST <@ user1
    val response = makePostRequest(request, write(regulatedEntityAttributeRequestJsonV510))
    Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    response.body.extractAs[RegulatedEntityAttributeResponseJsonV510].regulated_entity_attribute_id
  }
  
  Feature("Create Regulated Entity Attribute") {
    
    Scenario("401 Unauthorized", Create, VersionOfApi) {
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes").POST
      val response = makePostRequest(request, write(regulatedEntityAttributeRequestJsonV510))
      response.code should equal(401)
      response.body.extractAs[ErrorMessage].message should equal(ErrorMessages.AuthenticatedUserIsRequired)
    }

    Scenario("403 Forbidden (no role)", Create, VersionOfApi) {
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes").POST <@ user1
      val response = makePostRequest(request, write(regulatedEntityAttributeRequestJsonV510))
      response.code should equal(403)
      response.body.extractAs[ErrorMessage].message should startWith(ErrorMessages.UserHasMissingRoles + CanCreateRegulatedEntityAttribute)
    }

    Scenario("201 Success + Field Echo", Create, VersionOfApi) {
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanCreateRegulatedEntityAttribute.toString)
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes").POST <@ user1
      val response = makePostRequest(request, write(regulatedEntityAttributeRequestJsonV510))
      response.code should equal(201)
      val created = response.body.extractAs[RegulatedEntityAttributeResponseJsonV510]
      created.name should equal(regulatedEntityAttributeRequestJsonV510.name)
      created.attribute_type should equal(regulatedEntityAttributeRequestJsonV510.attribute_type)
      created.value should equal(regulatedEntityAttributeRequestJsonV510.value)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }

    Scenario("400 Invalid Type", Create, VersionOfApi) {
      val badJson = regulatedEntityAttributeRequestJsonV510.copy(attribute_type = "UNSUPPORTED")
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanCreateRegulatedEntityAttribute.toString)
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes").POST <@ user1
      val response = makePostRequest(request, write(badJson))
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should include("field can only accept")
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }

  Feature("Update Regulated Entity Attribute") {
    
    Scenario("401 Unauthorized", Update, VersionOfApi) {
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes" / attributeId).PUT
      val response = makePutRequest(request, write(regulatedEntityAttributeRequestJsonV510))
      response.code should equal(401)
    }

    Scenario("403 Forbidden", Update, VersionOfApi) {
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes" / attributeId).PUT <@ user1
      val response = makePutRequest(request, write(regulatedEntityAttributeRequestJsonV510))
      response.code should equal(403)
    }

    Scenario("200 Success", Update, VersionOfApi) {
      lazy val entityId = createMockRegulatedEntity()
      lazy val attributeId = createMockAttribute(entityId)
      
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanUpdateRegulatedEntityAttribute.toString)
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes" / attributeId).PUT <@ user1
      val response = makePutRequest(request, write(regulatedEntityAttributeRequestJsonV510))
      response.code should equal(200) 
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }

  Feature("Delete Regulated Entity Attribute") {
    lazy val entityId = createMockRegulatedEntity()
    lazy val attributeId = createMockAttribute(entityId)
    Scenario("401 Unauthorized", Delete, VersionOfApi) {
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes" / attributeId).DELETE
      val response = makeDeleteRequest(request)
      response.code should equal(401)
    }

    Scenario("403 Forbidden", Delete, VersionOfApi) {
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes" / attributeId).DELETE <@ user1
      val response = makeDeleteRequest(request)
      response.code should equal(403)
    }

    Scenario("204 Success", Delete, VersionOfApi) {
      lazy val entityId = createMockRegulatedEntity()
      lazy val attributeId = createMockAttribute(entityId)
      
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanDeleteRegulatedEntityAttribute.toString)
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes" / attributeId).DELETE <@ user1
      val response = makeDeleteRequest(request)
      response.code should equal(204)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }

  Feature("Get All Regulated Entity Attributes") {
    lazy val entityId = createMockRegulatedEntity()
    lazy val attributeId = createMockAttribute(entityId)
    Scenario("401 Unauthorized", GetAll, VersionOfApi) {
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes").GET
      val response = makeGetRequest(request)
      response.code should equal(401)
    }

    Scenario("403 Forbidden", GetAll, VersionOfApi) {
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes").GET <@ user1
      val response = makeGetRequest(request)
      response.code should equal(403)
    }

    Scenario("200 Success", GetAll, VersionOfApi) {
      lazy val entityId = createMockRegulatedEntity()
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetRegulatedEntityAttributes.toString)
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes").GET <@ user1
      val response = makeGetRequest(request)
      response.code should equal(200)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }

  Feature("Get Regulated Entity Attribute by ID") {
    lazy val entityId = createMockRegulatedEntity()
    
    Scenario("401 Unauthorized", GetOne, VersionOfApi) {
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes" / attributeId).GET
      val response = makeGetRequest(request)
      response.code should equal(401)
    }

    Scenario("403 Forbidden", GetOne, VersionOfApi) {
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes" / attributeId).GET <@ user1
      val response = makeGetRequest(request)
      response.code should equal(403)
    }

    Scenario("200 Success", GetOne, VersionOfApi) {
      lazy val entityId = createMockRegulatedEntity()
      lazy val attributeId = createMockAttribute(entityId)
      val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetRegulatedEntityAttribute.toString)
      val request = (v5_1_0_Request / "regulated-entities" / entityId / "attributes" / attributeId).GET <@ user1
      val response = makeGetRequest(request)
      response.code should equal(200)
      Entitlement.entitlement.vend.deleteEntitlement(entitlement)
    }
  }
}

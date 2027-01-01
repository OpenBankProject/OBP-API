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
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.ErrorMessages._
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import code.apiproductattribute.DoobieApiProductAttributesProvider
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s._
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import java.util.UUID

class ApiProductAttributeTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations6_0_0.deleteApiProductAttribute))
  object ApiEndpoint2 extends Tag(nameOf(Implementations6_0_0.updateApiProductAttribute))
  object ApiEndpoint3 extends Tag(nameOf(Implementations6_0_0.getApiProducts))
  object ApiEndpoint4 extends Tag(nameOf(Implementations6_0_0.getApiProduct))
  object ApiEndpoint5 extends Tag(nameOf(Implementations6_0_0.getApiProductAttribute))

  def v6 = baseRequest / "obp" / "v6.0.0"

  def grant(bankId: String, role: String): Unit =
    Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, role)

  def newProductCode(): String = "attr-test-" + UUID.randomUUID().toString.take(8)

  def createProduct(bankId: String, code: String): Unit = {
    grant(bankId, CanCreateApiProduct.toString)
    val json = PostPutApiProductJsonV600(
      parent_api_product_code = None, name = s"Attribute test $code", category = None,
      more_info_url = None, terms_and_conditions_url = None, description = None, collection_id = None,
      monthly_subscription_currency = None, monthly_subscription_amount = None,
      per_second_call_limit = None, per_minute_call_limit = None, per_hour_call_limit = None,
      per_day_call_limit = None, per_week_call_limit = None, per_month_call_limit = None, tags = None)
    makePostRequest((v6 / "banks" / bankId / "api-products" / code).POST <@ (user1), write(json)).code should equal(201)
  }

  def createAttribute(bankId: String, code: String): String = {
    grant(bankId, CanCreateApiProductAttribute.toString)
    val json = ApiProductAttributeJsonV600(name = "tier", `type` = "STRING", value = "gold", is_active = Some(true))
    val response = makePostRequest((v6 / "banks" / bankId / "api-products" / code / "attribute").POST <@ (user1), write(json))
    response.code should equal(201)
    response.body.extractAs[ApiProductAttributeResponseJsonV600].api_product_attribute_id
  }

  def deleteAttribute(bankId: String, code: String, attributeId: String) =
    makeDeleteRequest((v6 / "banks" / bankId / "api-products" / code / "attributes" / attributeId).DELETE <@ (user1))

  def updateAttribute(bankId: String, code: String, attributeId: String) = {
    val json = ApiProductAttributeJsonV600(name = "tier", `type` = "STRING", value = "platinum", is_active = Some(true))
    makePutRequest((v6 / "banks" / bankId / "api-products" / code / "attributes" / attributeId).PUT <@ (user1), write(json))
  }

  def stillThere(attributeId: String): Boolean =
    DoobieApiProductAttributesProvider.getApiProductAttributeById(attributeId).isDefined

  Feature(s"Delete Api Product Attribute - $VersionOfApi") {

    Scenario("An attribute of another bank is not deleted, and answers 404", VersionOfApi, ApiEndpoint1) {
      val otherBankCode = newProductCode()
      createProduct(testBankId2.value, otherBankCode)
      val attributeId = createAttribute(testBankId2.value, otherBankCode)
      val ownCode = newProductCode()
      createProduct(testBankId1.value, ownCode)
      grant(testBankId1.value, CanDeleteApiProductAttribute.toString)

      val response = deleteAttribute(testBankId1.value, ownCode, attributeId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(ApiProductAttributeNotFound)
      stillThere(attributeId) should equal(true)
    }

    Scenario("An attribute of another API product of the same bank is not deleted, and answers 404", VersionOfApi, ApiEndpoint1) {
      val code1 = newProductCode()
      val code2 = newProductCode()
      createProduct(testBankId1.value, code1)
      createProduct(testBankId1.value, code2)
      val attributeId = createAttribute(testBankId1.value, code1)
      grant(testBankId1.value, CanDeleteApiProductAttribute.toString)

      val response = deleteAttribute(testBankId1.value, code2, attributeId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(ApiProductAttributeNotFound)
      stillThere(attributeId) should equal(true)
    }

    Scenario("An attribute of the bank and API product in the path is deleted", VersionOfApi, ApiEndpoint1) {
      val code = newProductCode()
      createProduct(testBankId1.value, code)
      val attributeId = createAttribute(testBankId1.value, code)
      grant(testBankId1.value, CanDeleteApiProductAttribute.toString)

      val response = deleteAttribute(testBankId1.value, code, attributeId)
      response.code should equal(200)
      stillThere(attributeId) should equal(false)
    }
  }

  feature(s"Update Api Product Attribute - $VersionOfApi") {

    scenario("An attribute of another bank is not changed or moved, and answers 404", VersionOfApi, ApiEndpoint2) {
      val otherBankCode = newProductCode()
      createProduct(testBankId2.value, otherBankCode)
      val attributeId = createAttribute(testBankId2.value, otherBankCode)
      val ownCode = newProductCode()
      createProduct(testBankId1.value, ownCode)
      grant(testBankId1.value, CanUpdateApiProductAttribute.toString)

      val response = updateAttribute(testBankId1.value, ownCode, attributeId)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(ApiProductAttributeNotFound)
      val kept = DoobieApiProductAttributesProvider.getApiProductAttributeById(attributeId).openOrThrowException("attribute")
      kept.bankId should equal(testBankId2.value)
      kept.apiProductCode should equal(otherBankCode)
      kept.value should equal("gold")
    }

    scenario("An unknown attribute id answers 404 and creates nothing", VersionOfApi, ApiEndpoint2) {
      val code = newProductCode()
      createProduct(testBankId1.value, code)
      grant(testBankId1.value, CanUpdateApiProductAttribute.toString)

      val response = updateAttribute(testBankId1.value, code, "no-such-" + UUID.randomUUID().toString)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(ApiProductAttributeNotFound)
      DoobieApiProductAttributesProvider.getApiProductAttributesByBankIdAndCode(testBankId1.value, code)
        .openOrThrowException("attributes") should equal(Nil)
    }

    scenario("An attribute of the bank and API product in the path is updated", VersionOfApi, ApiEndpoint2) {
      val code = newProductCode()
      createProduct(testBankId1.value, code)
      val attributeId = createAttribute(testBankId1.value, code)
      grant(testBankId1.value, CanUpdateApiProductAttribute.toString)

      val response = updateAttribute(testBankId1.value, code, attributeId)
      response.code should equal(200)
      DoobieApiProductAttributesProvider.getApiProductAttributeById(attributeId)
        .openOrThrowException("attribute").value should equal("platinum")
    }
  }

  // getApiProductsIsPublic is true by default, so these GETs need no login
  feature(s"Get Api Products without a login - $VersionOfApi") {

    scenario("An anonymous caller can read the products, a product and an attribute", VersionOfApi, ApiEndpoint3, ApiEndpoint4, ApiEndpoint5) {
      val code = newProductCode()
      createProduct(testBankId1.value, code)
      val attributeId = createAttribute(testBankId1.value, code)

      val list = makeGetRequest((v6 / "banks" / testBankId1.value / "api-products").GET)
      list.code should equal(200)
      list.body.extractAs[ApiProductsJsonV600].api_products.map(_.api_product_code) should contain(code)

      val one = makeGetRequest((v6 / "banks" / testBankId1.value / "api-products" / code).GET)
      one.code should equal(200)
      one.body.extractAs[ApiProductJsonV600].api_product_code should equal(code)

      val attribute = makeGetRequest((v6 / "banks" / testBankId1.value / "api-products" / code / "attributes" / attributeId).GET)
      attribute.code should equal(200)
      attribute.body.extractAs[ApiProductAttributeResponseJsonV600].api_product_attribute_id should equal(attributeId)
    }
  }

  feature(s"Get Api Product Attribute - $VersionOfApi") {

    scenario("An attribute of another bank is not shown, and answers 404", VersionOfApi, ApiEndpoint5) {
      val otherBankCode = newProductCode()
      createProduct(testBankId2.value, otherBankCode)
      val attributeId = createAttribute(testBankId2.value, otherBankCode)
      val ownCode = newProductCode()
      createProduct(testBankId1.value, ownCode)

      val response = makeGetRequest((v6 / "banks" / testBankId1.value / "api-products" / ownCode / "attributes" / attributeId).GET)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(ApiProductAttributeNotFound)
    }

    scenario("An attribute of another API product of the same bank is not shown, and answers 404", VersionOfApi, ApiEndpoint5) {
      val code1 = newProductCode()
      val code2 = newProductCode()
      createProduct(testBankId1.value, code1)
      createProduct(testBankId1.value, code2)
      val attributeId = createAttribute(testBankId1.value, code1)

      val response = makeGetRequest((v6 / "banks" / testBankId1.value / "api-products" / code2 / "attributes" / attributeId).GET)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should startWith(ApiProductAttributeNotFound)
    }
  }
}

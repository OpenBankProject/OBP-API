/**
Open Bank Project - API
Copyright (C) 2011-2019, TESOBE GmbH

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
package code.api.v4_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.ErrorMessages._
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.ErrorMessage
import code.productattribute.ProductAttributeX
import com.openbankproject.commons.model.{BankId, ProductCode}
import com.openbankproject.commons.model.enums.ProductAttributeType
import scala.concurrent.Await
import scala.concurrent.duration.Duration
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import scala.collection.immutable.{List, Nil}

class ProductTest extends V400ServerSetup {

  override def beforeAll(): Unit = {
    super.beforeAll()
  }

  override def afterAll(): Unit = {
    super.afterAll()
  }

  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v4_0_0.toString)
  object ApiEndpoint1 extends Tag("createProduct")
  object ApiEndpoint2 extends Tag("getProduct")
  object ApiEndpoint3 extends Tag("getProducts")
  object ApiEndpoint4 extends Tag(nameOf(Implementations4_0_0.updateProductAttribute))

  lazy val testBankId = randomBankId
  lazy val parentPutProductJsonV400: PutProductJsonV400 = SwaggerDefinitionsJSON.putProductJsonV400.copy(parent_product_code ="")
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def createProduct(code: String, json: PutProductJsonV400) = {
    // When("We try to create a product v4.0.0")
    // val request400 = (v4_0_0_Request / "banks" / testBankId / "products" / code).PUT <@ (user1)
    // val response400 = makePutRequest(request400, write(json))
    // Then("We should get a 201")
    // response400.code should equal(201)
    // val product = response400.body.extract[ProductJsonV400]
    // product.product_code shouldBe code
    // product.parent_product_code shouldBe json.parent_product_code
    // product.bank_id shouldBe testBankId
    // product.name shouldBe json.name
    // product.more_info_url shouldBe json.more_info_url
    // product.terms_and_conditions_url shouldBe json.terms_and_conditions_url
    // product.description shouldBe json.description
    // product
  // }
  
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Create Product v4.0.0") {
    // Scenario("We will call the Add endpoint without a user credentials", ApiEndpoint1, VersionOfApi) {
      // When("We make a request v4.0.0")
      // val request400 = (v4_0_0_Request / "banks" / testBankId / "products" / "CODE").PUT
      // val response400 = makePutRequest(request400, write(parentPutProductJsonV400))
      // Then("We should get a 401")
      // response400.code should equal(401)
      // And("error should be " + AuthenticatedUserIsRequired)
      // response400.body.extract[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
    // }
    // Scenario("We will call the Add endpoint without a proper role", ApiEndpoint1, VersionOfApi) {
      // When("We make a request v4.0.0")
      // val request400 = (v4_0_0_Request / "banks" / testBankId / "products" / "CODE").PUT <@(user1)
      // val response400 = makePutRequest(request400, write(parentPutProductJsonV400))
      // Then("We should get a 403")
      // response400.code should equal(403)
      // val createProductEntitlements = canCreateProduct :: canCreateProductAtAnyBank ::  Nil
      // val createProductEntitlementsRequiredText = UserHasMissingRoles + createProductEntitlements.mkString(" or ")
      // And("error should be " + createProductEntitlementsRequiredText)
      // response400.body.extract[ErrorMessage].message contains (createProductEntitlementsRequiredText) should be (true)
    // }
    // Scenario("We will call the Add endpoint with user credentials and role", ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, VersionOfApi) {

      // Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateProduct.toString)

      // // Create an grandparent
      // val grandparent: ProductJsonV400 = createProduct(code = "GRANDPARENT_CODE", json = parentPutProductJsonV400)

      // // Create an parent
      // val product: ProductJsonV400 = createProduct(code = "PARENT_CODE", json = parentPutProductJsonV400.copy(parent_product_code = grandparent.product_code))

      // // Get
      // val requestGet400 = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code ).GET <@(user1)
      // val responseGet400 = makeGetRequest(requestGet400)
      // Then("We should get a 200")
      // responseGet400.code should equal(200)
      // val product1 = responseGet400.body.extract[ProductJsonV400]

      // // Create an child
      // val childPutProductJsonV400 = parentPutProductJsonV400.copy(parent_product_code = product.product_code)
      // createProduct(code = "PRODUCT_CODE", json = childPutProductJsonV400)

      // // Get
      // val requestGetAll400 = (v4_0_0_Request / "banks" / product.bank_id / "products").GET <@(user1)
      // val responseGetAll400 = makeGetRequest(requestGetAll400)
      // Then("We should get a 200")
      // responseGetAll400.code should equal(200)
      // val products: ProductsJsonV400 = responseGetAll400.body.extract[ProductsJsonV400]
      // products.products.size shouldBe 3

    // }
    // // with apiOptions.getProductsIsPublic=false the product refuses anonymous callers with 401; the prop is read once at startup, so this JVM sees only one branch
    // Scenario("We will call the Get Product endpoint without user credentials", ApiEndpoint2, VersionOfApi) {
      // Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateProduct.toString)
      // val product: ProductJsonV400 = createProduct(code = "ANONYMOUS_GET_CODE", json = parentPutProductJsonV400)
      // When("We get the product with no authentication")
      // val requestGet400 = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code).GET
      // val responseGet400 = makeGetRequest(requestGet400)
      // if (code.api.util.APIUtil.getProductsIsPublic) {
        // Then("We should get a 200")
        // responseGet400.code should equal(200)
      // } else {
        // Then("We should get a 401")
        // responseGet400.code should equal(401)
        // And("error should be " + AuthenticatedUserIsRequired)
        // responseGet400.body.extract[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
      // }
    // }
    // // with apiOptions.getProductsIsPublic=false the product list refuses anonymous callers with 401; the prop is read once at startup, so this JVM sees only one branch
    // Scenario("We will call the Get Products endpoint without user credentials", ApiEndpoint3, VersionOfApi) {
      // When("We get the products with no authentication")
      // val requestGetAll400 = (v4_0_0_Request / "banks" / testBankId / "products").GET
      // val responseGetAll400 = makeGetRequest(requestGetAll400)
      // if (code.api.util.APIUtil.getProductsIsPublic) {
        // Then("We should get a 200")
        // responseGetAll400.code should equal(200)
      // } else {
        // Then("We should get a 401")
        // responseGetAll400.code should equal(401)
        // And("error should be " + AuthenticatedUserIsRequired)
        // responseGetAll400.body.extract[ErrorMessage].message should equal (AuthenticatedUserIsRequired)
      // }
    // }
    // Scenario("Test the getProducts by url parameters", ApiEndpoint3, VersionOfApi) {

      // When("We need to first create the products ")
      // Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateProduct.toString)
      // createProduct(code = "PRODUCT_CODE", json = parentPutProductJsonV400)
      
      
      // When("we grant the CanCreateProductAttribute role")
      // Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateProductAttribute.toString)
      
      // val requestGetAll400 = (v4_0_0_Request / "banks" / testBankId / "products").GET <@(user1)
      // val responseGetAll400 = makeGetRequest(requestGetAll400)
      // Then("We should get a 200")
      // responseGetAll400.code should equal(200)
      // val products: ProductsJsonV400 = responseGetAll400.body.extract[ProductsJsonV400]
      // products.products.head.product_code should be ("PRODUCT_CODE")

    // }

    // Scenario("Filtering getProducts by attribute returns only this bank's products, even when another bank uses the same product code", ApiEndpoint3, VersionOfApi) {
      // val sharedCode = "SHARED_" + java.util.UUID.randomUUID().toString.take(8)
      // val otherBankId = "other-bank-" + java.util.UUID.randomUUID().toString.take(8)
      // val attributeName = "filter_test_" + java.util.UUID.randomUUID().toString.take(8)

      // Given("A product with the same code at this bank and at another bank")
      // List(testBankId, otherBankId).foreach { bankId =>
        // code.products.MappedProduct.create
          // .mBankId(bankId)
          // .mCode(sharedCode)
          // .mName(s"Product $sharedCode at $bankId")
          // .saveMe()
      // }

      // And("Only this bank's product has the attribute being filtered on")
      // code.productAttributeattribute.MappedProductAttribute.create
        // .mBankId(testBankId)
        // .mCode(sharedCode)
        // .mName(attributeName)
        // .mType("STRING")
        // .mValue("yes")
        // .saveMe()

      // When("We get this bank's products filtered by that attribute")
      // val request400 = (v4_0_0_Request / "banks" / testBankId / "products").GET <@(user1) <<? List(attributeName -> "yes")
      // val response400 = makeGetRequest(request400)

      // Then("We should get a 200 with this bank's product only")
      // response400.code should equal(200)
      // val products = response400.body.extract[ProductsJsonV400].products
      // products.map(product => (product.bank_id, product.product_code)) should equal(List((testBankId, sharedCode)))
    // }
  // }

  Feature("Update Product Attribute v4.0.0") {
    Scenario("We will call the Update endpoint with an attribute of another bank or another product", ApiEndpoint4, VersionOfApi) {
      // attributes created directly, so no role at the other bank is needed
      val otherBankAttribute = Await.result(
        ProductAttributeX.productAttributeProvider.vend.createOrUpdateProductAttribute(
          BankId("other-bank-for-product-attribute-v400"), ProductCode("PRODUCT_CODE"), None,
          "other bank attribute", ProductAttributeType.STRING, "12345678", None),
        Duration.Inf).openOrThrowException("could not create the test attribute")
      val otherProductAttribute = Await.result(
        ProductAttributeX.productAttributeProvider.vend.createOrUpdateProductAttribute(
          BankId(testBankId), ProductCode("OTHER_PRODUCT_CODE"), None,
          "other product attribute", ProductAttributeType.STRING, "12345678", None),
        Duration.Inf).openOrThrowException("could not create the test attribute")
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanUpdateProductAttribute.toString)
      val putJson = SwaggerDefinitionsJSON.productAttributeJsonV400.copy(name = "updated product")
      When("We update the other bank's attribute through the bank in the path")
      val requestOtherBank = (v4_0_0_Request / "banks" / testBankId / "products" / "PRODUCT_CODE" / "attributes" / otherBankAttribute.productAttributeId).PUT <@(user1)
      val responseOtherBank = makePutRequest(requestOtherBank, write(putJson))
      Then("We should get a 404")
      responseOtherBank.code should equal(404)
      responseOtherBank.body.extractAs[ErrorMessage].message should equal (ProductAttributeNotFound)
      And("The attribute stays at its own bank, unchanged")
      val stored = Await.result(
        ProductAttributeX.productAttributeProvider.vend.getProductAttributeById(otherBankAttribute.productAttributeId),
        Duration.Inf).openOrThrowException("the test attribute is gone")
      stored.bankId.value should equal ("other-bank-for-product-attribute-v400")
      stored.name should equal ("other bank attribute")
      When("We update an attribute of another product through the product in the path")
      val requestOtherProduct = (v4_0_0_Request / "banks" / testBankId / "products" / "PRODUCT_CODE" / "attributes" / otherProductAttribute.productAttributeId).PUT <@(user1)
      val responseOtherProduct = makePutRequest(requestOtherProduct, write(putJson))
      Then("We should get a 404")
      responseOtherProduct.code should equal(404)
      responseOtherProduct.body.extractAs[ErrorMessage].message should equal (ProductAttributeNotFound)
    }
  }


}

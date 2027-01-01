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
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON.productFeeJsonV400
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.ErrorMessages.{ProductFeeNotFoundById, UserHasMissingRoles, AuthenticatedUserIsRequired}
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.entitlement.Entitlement
import code.productfee.MappedProductFeeProvider
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{BankId, ErrorMessage, ProductCode}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration.Duration

class ProductFeeTest extends V400ServerSetup {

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
  object ApiEndpoint1 extends Tag(nameOf(Implementations4_0_0.createProductFee))
  object ApiEndpoint2 extends Tag(nameOf(Implementations4_0_0.getProductFee))
  object ApiEndpoint3 extends Tag(nameOf(Implementations4_0_0.getProductFees))
  object ApiEndpoint4 extends Tag(nameOf(Implementations4_0_0.updateProductFee))
  object ApiEndpoint5 extends Tag(nameOf(Implementations4_0_0.deleteProductFee))

  lazy val testBankId = randomBankId
  lazy val parentPutProductJsonV400: PutProductJsonV400 = SwaggerDefinitionsJSON.putProductJsonV400.copy(parent_product_code ="")
  def createProduct(code: String, json: PutProductJsonV400) = {
    When("We try to create a product v4.0.0")
    // v4.0.0 createProduct is commented out; v5.1.0 serves this path with the v5.0.0 handler.
    val request400 = (v5_1_0_Request / "banks" / testBankId / "products" / code).PUT <@ (user1)
    val response400 = makePutRequest(request400, write(json))
    Then("We should get a 201")
    response400.code should equal(201)
    val product = response400.body.extractAs[ProductJsonV400]
    product.product_code shouldBe code
    product.parent_product_code shouldBe json.parent_product_code
    product.bank_id shouldBe testBankId
    product.name shouldBe json.name
    product.more_info_url shouldBe json.more_info_url
    product.terms_and_conditions_url shouldBe json.terms_and_conditions_url
    product.description shouldBe json.description
    product
  }
  
  Feature("Create Product Fee v4.0.0") {
    Scenario("We will call the Add endpoint with user credentials and role", 
      ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, ApiEndpoint5) {

      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateProduct.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateProductFee.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanUpdateProductFee.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanDeleteProductFee.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanGetProductFee.toString)
      
      // Create an grandparent
      val grandparent: ProductJsonV400 = createProduct(code = "GRANDPARENT_CODE", json = parentPutProductJsonV400)

      // Create an parent
      val product: ProductJsonV400 = createProduct(code = "PARENT_CODE", json = parentPutProductJsonV400.copy(parent_product_code = grandparent.product_code))

      // Get
      // getProduct and getProducts of v4.0.0 are commented out; v5.1.0 serves them with the v5.0.0 handlers.
      val requestGet400 = (v5_1_0_Request / "banks" / product.bank_id / "products" / product.product_code ).GET <@(user1)
      val responseGet400 = makeGetRequest(requestGet400)
      Then("We should get a 200")
      responseGet400.code should equal(200)
      val product1 = responseGet400.body.extractAs[ProductJsonV400]

      // Create an child
      val childPutProductJsonV400 = parentPutProductJsonV400.copy(parent_product_code = product.product_code)
      createProduct(code = "PRODUCT_CODE", json = childPutProductJsonV400)

      // Get
      val requestGetAll400 = (v5_1_0_Request / "banks" / product.bank_id / "products").GET <@(user1)
      val responseGetAll400 = makeGetRequest(requestGetAll400)
      Then("We should get a 200")
      responseGetAll400.code should equal(200)
      val products: ProductsJsonV400 = responseGetAll400.body.extractAs[ProductsJsonV400]
      products.products.size shouldBe 3

      // then we createProductFee
      val requestCreateProductFee = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fee").POST <@(user1)
      
      val responseCreateProductFee = makePostRequest(requestCreateProductFee, write(productFeeJsonV400))
      
      responseCreateProductFee.code should equal(201)
      val productFeeCreate1: ProductFeeResponseJsonV400 = responseCreateProductFee.body.extractAs[ProductFeeResponseJsonV400]

      productFeeCreate1.name should be(productFeeJsonV400.name)
      // then we create second Product Fee
      val responseCreateProductFee2 = makePostRequest(requestCreateProductFee, write(productFeeJsonV400))
      
      responseCreateProductFee2.code should equal(201)
      
      val productFeeCreate2: ProductFeeResponseJsonV400 = responseCreateProductFee2.body.extractAs[ProductFeeResponseJsonV400]
      productFeeCreate2.name should be(productFeeJsonV400.name)
      
      // then we getProductFees
      val requestGetProductFees = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fees").GET <@(user1)

      val responseGetProductFees = makeGetRequest(requestGetProductFees)
      responseGetProductFees.code should equal(200)
      val productFees: ProductFeesResponseJsonV400 = responseGetProductFees.body.extractAs[ProductFeesResponseJsonV400]
      
      productFees.product_fees.length should be (2)
      val productFeeId = productFees.product_fees.head.product_fee_id
      
      // then we getProductFee
      val requestGetProductFee = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fees" / productFeeId).GET <@(user1)
      val responseGetProductFee = makeGetRequest(requestGetProductFee)
      responseGetProductFee.code should equal(200)
      val productFee: ProductFeeResponseJsonV400 = responseGetProductFee.body.extractAs[ProductFeeResponseJsonV400]

      productFee should be (productFees.product_fees.head)
      
      // then we updateProductFee
      val requestPutProductFee = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fees" / productFeeId).PUT <@(user1)
      val updatedName = "test Case 123"
      val responsePutProductFee = makePutRequest(requestPutProductFee,write(productFeeJsonV400.copy(name = updatedName)) )
      responsePutProductFee.code should equal(201)
      val putProductFee: ProductFeeResponseJsonV400 = responsePutProductFee.body.extractAs[ProductFeeResponseJsonV400]
      putProductFee.name should be (updatedName)
      
      // then we getProductFee
      val responseGetProductFeeUpdated = makeGetRequest(requestGetProductFee)
      val productFeeUpdated: ProductFeeResponseJsonV400 = responseGetProductFeeUpdated.body.extractAs[ProductFeeResponseJsonV400]

      productFeeUpdated.name should be (updatedName)
      
      // then we deleteProductFee
      val requestDeleteProductFee = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fees" / productFeeId).DELETE <@(user1)
      val responseDeleteProductFee = makeDeleteRequest(requestDeleteProductFee)
      responseDeleteProductFee.code should equal(204)
      
      // then we getProductFee
      val responseGetProductFeeAfterDeleted = makeGetRequest(requestGetProductFee)
      responseGetProductFeeAfterDeleted.code should equal(404)
      responseGetProductFeeAfterDeleted.body.toString contains(ProductFeeNotFoundById) should be (true)
    }

    Scenario("We will test the error cases",
      ApiEndpoint1, ApiEndpoint2, ApiEndpoint3, ApiEndpoint4, ApiEndpoint5) {
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateProduct.toString)
      // Create an grandparent
      val grandparent: ProductJsonV400 = createProduct(code = "GRANDPARENT_CODE", json = parentPutProductJsonV400)

      // Create an parent
      val product: ProductJsonV400 = createProduct(code = "PARENT_CODE", json = parentPutProductJsonV400.copy(parent_product_code = grandparent.product_code))

      // then we createProductFee
      val requestCreateProductFee = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fee").POST
      val responseCreateProductFee = makePostRequest(requestCreateProductFee, write(productFeeJsonV400))
      responseCreateProductFee.code should equal(401)
      responseCreateProductFee.body.toString contains(AuthenticatedUserIsRequired) should be (true)
      
      {
        val requestCreateProductFee = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fee").POST <@(user1)
        val responseCreateProductFee = makePostRequest(requestCreateProductFee, write(productFeeJsonV400))
        responseCreateProductFee.code should equal(403)
        responseCreateProductFee.body.toString contains(UserHasMissingRoles) should be (true)
        responseCreateProductFee.body.toString contains(canCreateProductFee.toString()) should be (true)
      }
            

      // then we getProductFees
      val requestGetProductFees = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fees").GET
      val responseGetProductFees = makeGetRequest(requestGetProductFees)
      // with apiOptions.getProductsIsPublic=false the fees refuse anonymous callers with 401; the prop is read once at startup, so this JVM sees only one branch
      if (code.api.util.APIUtil.getProductsIsPublic) {
        responseGetProductFees.code should equal(200)
      } else {
        responseGetProductFees.code should equal(401)
        responseGetProductFees.body.toString contains(AuthenticatedUserIsRequired) should be (true)
      }


      // then we getProductFee
      val productFeeId = "xxx"
      val requestGetProductFee = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fees" / productFeeId).GET 
      val responseGetProductFee = makeGetRequest(requestGetProductFee)
      // without a login the fee is looked up only when products are public
      if (code.api.util.APIUtil.getProductsIsPublic) {
        responseGetProductFee.code should equal(404)
        responseGetProductFee.body.toString contains(ProductFeeNotFoundById) should be (true)
      } else {
        responseGetProductFee.code should equal(401)
        responseGetProductFee.body.toString contains(AuthenticatedUserIsRequired) should be (true)
      }

    
      // then we updateProductFee
      val requestPutProductFee = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fees" / productFeeId).PUT 
      val updatedName = "test Case 123"
      val responsePutProductFee = makePutRequest(requestPutProductFee,write(productFeeJsonV400.copy(name = updatedName)) )
      responsePutProductFee.code should equal(401)
      responsePutProductFee.body.toString contains(AuthenticatedUserIsRequired) should be (true)
      
      {
        val requestPutProductFee = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fees" / productFeeId).PUT <@(user1)
        val updatedName = "test Case 123"
        val responsePutProductFee = makePutRequest(requestPutProductFee,write(productFeeJsonV400.copy(name = updatedName)) )
        responsePutProductFee.code should equal(403)
        responsePutProductFee.body.toString contains(UserHasMissingRoles) should be (true)
        responsePutProductFee.body.toString contains(canUpdateProductFee.toString()) should be (true)
      }

      // then we deleteProductFee
      val requestDeleteProductFee = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fees" / productFeeId).DELETE 
      val responseDeleteProductFee = makeDeleteRequest(requestDeleteProductFee)
      responseDeleteProductFee.code should equal(401)
      responseDeleteProductFee.body.toString contains(AuthenticatedUserIsRequired) should be (true)
      
      {
        val requestDeleteProductFee = (v4_0_0_Request / "banks" / product.bank_id / "products" / product.product_code / "fees" / productFeeId).DELETE <@(user1)
        val responseDeleteProductFee = makeDeleteRequest(requestDeleteProductFee)
        responseDeleteProductFee.code should equal(403)
        responseDeleteProductFee.body.toString contains(UserHasMissingRoles) should be (true)
        responseDeleteProductFee.body.toString contains(canDeleteProductFee.toString()) should be (true)
      }

    }

    Scenario("We will call Get Product Fees without a user", ApiEndpoint3, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateProduct.toString)
      val product: ProductJsonV400 = createProduct(code = "ANONYMOUS_FEES_CODE", json = parentPutProductJsonV400)
      When("We get the fees with no login")
      val request = (v4_0_0_Request / "banks" / testBankId / "products" / product.product_code / "fees").GET
      val response = makeGetRequest(request)
      // anyone may read fees when products are public, else a login is needed
      if (code.api.util.APIUtil.getProductsIsPublic) {
        Then("We should get a 200")
        response.code should equal(200)
        response.body.extractAs[ProductFeesResponseJsonV400].product_fees shouldBe empty
      } else {
        Then("We should get a 401")
        response.code should equal(401)
        response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
      }
    }

    Scenario("We will call Get Product Fee without a user", ApiEndpoint2, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateProduct.toString)
      val product: ProductJsonV400 = createProduct(code = "ANONYMOUS_FEE_CODE", json = parentPutProductJsonV400)
      val fee = Await.result(
        MappedProductFeeProvider.createOrUpdateProductFee(
          BankId(testBankId), ProductCode(product.product_code), None,
          "anonymous fee", true, "more info", "EUR", BigDecimal(10), "DAILY", "TYPE1"),
        Duration.Inf).openOrThrowException("could not create the test fee")
      When("We get the fee with no login")
      val request = (v4_0_0_Request / "banks" / testBankId / "products" / product.product_code / "fees" / fee.productFeeId).GET
      val response = makeGetRequest(request)
      // anyone may read a fee when products are public, else a login is needed
      if (code.api.util.APIUtil.getProductsIsPublic) {
        Then("We should get a 200")
        response.code should equal(200)
        response.body.extractAs[ProductFeeResponseJsonV400].product_fee_id should equal(fee.productFeeId)
      } else {
        Then("We should get a 401")
        response.code should equal(401)
        response.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
      }
    }

    Scenario("We will call the Update endpoint with a fee of another bank or another product", ApiEndpoint4, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateProduct.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanUpdateProductFee.toString)
      val product: ProductJsonV400 = createProduct(code = "PRODUCT_CODE", json = parentPutProductJsonV400)
      // fees created directly, so no role at the other bank is needed
      def createFee(bankId: String, productCode: String) = Await.result(
        MappedProductFeeProvider.createOrUpdateProductFee(
          BankId(bankId), ProductCode(productCode), None,
          "original fee", true, "more info", "EUR", BigDecimal(10), "DAILY", "TYPE1"),
        Duration.Inf).openOrThrowException("could not create the test fee")

      val otherBankFee = createFee("other-bank-for-product-fee-v400", product.product_code)
      val otherProductFee = createFee(testBankId, "OTHER_PRODUCT_CODE")

      List(otherBankFee, otherProductFee).foreach { fee =>
        When("We update the fee through the bank and product in the path")
        val requestPut = (v4_0_0_Request / "banks" / testBankId / "products" / product.product_code / "fees" / fee.productFeeId).PUT <@(user1)
        val responsePut = makePutRequest(requestPut, write(productFeeJsonV400.copy(name = "updated fee")))
        Then("We should get a 404")
        responsePut.code should equal(404)
        responsePut.body.extractAs[ErrorMessage].message should equal (s"$ProductFeeNotFoundById {${fee.productFeeId}}")
        And("The fee stays at its own bank and product, unchanged")
        val stored = Await.result(
          MappedProductFeeProvider.getProductFeeById(fee.productFeeId),
          Duration.Inf).openOrThrowException("the test fee is gone")
        stored.bankId should equal (fee.bankId)
        stored.productCode should equal (fee.productCode)
        stored.name should equal ("original fee")
      }
    }

    Scenario("We will call the Delete endpoint with a fee of another bank or another product", ApiEndpoint5, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateProduct.toString)
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanDeleteProductFee.toString)
      val product: ProductJsonV400 = createProduct(code = "PRODUCT_CODE", json = parentPutProductJsonV400)
      def createFee(bankId: String, productCode: String) = Await.result(
        MappedProductFeeProvider.createOrUpdateProductFee(
          BankId(bankId), ProductCode(productCode), None,
          "original fee", true, "more info", "EUR", BigDecimal(10), "DAILY", "TYPE1"),
        Duration.Inf).openOrThrowException("could not create the test fee")

      val otherBankFee = createFee("other-bank-for-product-fee-v400", product.product_code)
      val otherProductFee = createFee(testBankId, "OTHER_PRODUCT_CODE")

      List(otherBankFee, otherProductFee).foreach { fee =>
        When("We delete the fee through the bank and product in the path")
        val requestDelete = (v4_0_0_Request / "banks" / testBankId / "products" / product.product_code / "fees" / fee.productFeeId).DELETE <@(user1)
        val responseDelete = makeDeleteRequest(requestDelete)
        Then("We should get a 404")
        responseDelete.code should equal(404)
        responseDelete.body.extractAs[ErrorMessage].message should equal (s"$ProductFeeNotFoundById {${fee.productFeeId}}")
        And("The fee is still there")
        Await.result(
          MappedProductFeeProvider.getProductFeeById(fee.productFeeId),
          Duration.Inf).isDefined should equal (true)
      }
    }
  }
}

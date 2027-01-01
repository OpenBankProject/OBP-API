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
package code.api.v3_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{CanCreateProduct, CanMaintainProductCollection}
import code.api.util.ErrorMessages.ProductCollectionCodeAlreadyUsed
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import code.api.v3_1_0.Http4s310.Implementations3_1_0
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import org.json4s.native.Serialization.write
import com.openbankproject.commons.util.JsonAliases.prettyRender
import org.scalatest.Tag

class ProductCollectionTest extends V310ServerSetup {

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
  object VersionOfApi extends Tag(ApiVersion.v3_1_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations3_1_0.createProductCollection))

  lazy val testBankId = randomBankId
  lazy val putProductCollectionsV310 = SwaggerDefinitionsJSON.putProductCollectionsV310.copy(parent_product_code = "A", children_product_codes = List("B", "C", "D"))

  lazy val parentPostPutProductJsonV310: PostPutProductJsonV310 = SwaggerDefinitionsJSON.postPutProductJsonV310.copy(parent_product_code ="")
  // v3.1.0 createProduct is commented out, so the product is created by the V310ServerSetup
  // helper, which stores every v3.1.0 field through the connector.
  def createProduct(code: String, json: PostPutProductJsonV310): ProductJsonV310 = createProduct(testBankId, code, json)

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: this helper called v3.1.0 createProduct, which only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // def createProduct(code: String, json: PostPutProductJsonV310) = {
  //   When("We try to create a product v3.1.0")
  //   val request310 = (v3_1_0_Request / "banks" / testBankId / "products" / code).PUT <@ (user1)
  //   val response310 = makePutRequest(request310, write(json))
  //   Then("We should get a 201")
  //   response310.code should equal(201)
  //   val product = response310.body.extract[ProductJsonV310]
  //   product.code shouldBe code
  //   product.parent_product_code shouldBe json.parent_product_code
  //   product.bank_id shouldBe testBankId
  //   product.name shouldBe json.name
  //   product.category shouldBe json.category
  //   product.super_family shouldBe json.super_family
  //   product.family shouldBe json.family
  //   product.more_info_url shouldBe json.more_info_url
  //   product.details shouldBe json.details
  //   product.description shouldBe json.description
  //   product
  // }


  Feature("Create Product Collections v3.1.0") {
    Scenario("We will call the endpoint with a user credentials", ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanCreateProduct.toString)
      createProduct(code = "A", json = parentPostPutProductJsonV310)
      createProduct(code = "B", json = parentPostPutProductJsonV310)
      createProduct(code = "C", json = parentPostPutProductJsonV310)
      createProduct(code = "D", json = parentPostPutProductJsonV310)
      Entitlement.entitlement.vend.addEntitlement(testBankId, resourceUser1.userId, CanMaintainProductCollection.toString)
      When("We make a request v3.1.0")
      val request310 = (v3_1_0_Request / "banks" / testBankId / "product-collections" / "A portfolio of car loans is a ABS").PUT <@ (user1)
      val response310 = makePutRequest(request310, write(putProductCollectionsV310))
      Then("We should get a 201")
      response310.code should equal(201)
      response310.body.extractAs[ProductCollectionsJsonV310]
    }

    Scenario("A maintainer at another bank cannot replace a collection with the same code", ApiEndpoint1, VersionOfApi) {
      val bankA = testBankId1.value
      val bankB = testBankId2.value
      val collectionCode = "shared-collection-code"
      List("PCA1", "PCA2").foreach(code => createProduct(bankA, code, parentPostPutProductJsonV310))
      List("PCB1", "PCB2").foreach(code => createProduct(bankB, code, parentPostPutProductJsonV310))
      Entitlement.entitlement.vend.addEntitlement(bankA, resourceUser1.userId, CanMaintainProductCollection.toString)
      Entitlement.entitlement.vend.addEntitlement(bankB, resourceUser2.userId, CanMaintainProductCollection.toString)

      Given("Bank A has a collection")
      val requestA = (v3_1_0_Request / "banks" / bankA / "product-collections" / collectionCode).PUT <@ (user1)
      val bodyA = putProductCollectionsV310.copy(parent_product_code = "PCA1", children_product_codes = List("PCA2"))
      makePutRequest(requestA, write(bodyA)).code should equal(201)

      When("A maintainer at bank B puts a collection with the same code")
      val requestB = (v3_1_0_Request / "banks" / bankB / "product-collections" / collectionCode).PUT <@ (user2)
      val bodyB = putProductCollectionsV310.copy(parent_product_code = "PCB1", children_product_codes = List("PCB2"))
      val responseB = makePutRequest(requestB, write(bodyB))
      Then("We should get a 400 and bank A's collection is unchanged")
      responseB.code should equal(400)
      responseB.body.extractAs[ErrorMessage].message should startWith(ProductCollectionCodeAlreadyUsed)
      val responseGet = makeGetRequest((v3_1_0_Request / "banks" / bankA / "product-collections" / collectionCode).GET <@ (user1))
      responseGet.code should equal(200)
      val tree = responseGet.body.extractAs[ProductCollectionJsonTreeV310]
      tree.products.map(_.code) shouldBe List("PCA2")
    }
  }

}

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
import java.util.Date

import code.api.util.APIUtil
import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages.{AuthenticatedUserIsRequired, InvalidUrlParameters}
import code.api.v6_0_0.V600ServerSetup
import code.customer.CustomerX
import code.usercustomerlinks.UserCustomerLink
import code.users.UserAttributeProvider
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.enums.UserAttributeType
import com.openbankproject.commons.model.{BankId, CustomerFaceImage, ErrorMessage}
import com.openbankproject.commons.util.ApiVersion
import org.json4s._
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._

/** GET /my/personal-data: everything OBP-API holds about the calling User, and nothing about anyone else. */
class MyPersonalDataTest extends V600ServerSetup {

  def v7 = baseRequest / "obp" / "v7.0.0"
  object VersionOfApi extends Tag(ApiVersion.v7_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Http4s700MyPersonalData.getMyPersonalData))

  private val personalData = v7 / "my" / "personal-data"
  private def message(r: code.setup.APIResponse) = r.body.extractAs[ErrorMessage].message
  private def compactRender(json: JValue): String =
    org.json4s.native.JsonMethods.compact(org.json4s.native.JsonMethods.render(json))

  private def addAttribute(userId: String, name: String, value: String, isPersonal: Boolean): Unit =
    Await.result(UserAttributeProvider.userAttributeProvider.vend.createOrUpdateUserAttribute(
      userId, None, name, UserAttributeType.STRING, value, isPersonal), 10.seconds)
      .openOrThrowException("expected the user attribute to be created")

  private def linkedCustomer(userId: String): String = {
    val customerId = CustomerX.customerProvider.vend.addCustomer(
      BankId(testBankId1.value), APIUtil.generateUUID(), "Personal Data Test", "+49 123 456", "personal-data@example.com",
      CustomerFaceImage(new Date(), "http://example.com/face.png"),
      new Date(), "single", 0, Nil, "Bachelor", "employed", true, new Date(),
      None, None, "", "", ""
    ).openOrThrowException("expected the customer to be created").customerId
    UserCustomerLink.userCustomerLink.vend.getOCreateUserCustomerLink(userId, customerId, new Date(), true)
    customerId
  }

  Feature(s"test ${ApiEndpoint1.name} - Unauthorized access") {
    Scenario("Without a login the caller gets 401", ApiEndpoint1, VersionOfApi) {
      val response = makeGetRequest(personalData.GET)
      response.code should equal(401)
      message(response) should equal(AuthenticatedUserIsRequired)
    }
  }

  Feature(s"test ${ApiEndpoint1.name} - Authorized access") {
    Scenario("Each User sees only their own data", ApiEndpoint1, VersionOfApi) {
      val marker = APIUtil.generateUUID().take(8)
      addAttribute(resourceUser1.userId, "nickname", s"one-$marker", isPersonal = true)
      addAttribute(resourceUser1.userId, "segment", s"one-segment-$marker", isPersonal = false)
      addAttribute(resourceUser2.userId, "nickname", s"two-$marker", isPersonal = true)
      val customerOfUser1 = linkedCustomer(resourceUser1.userId)
      val customerOfUser2 = linkedCustomer(resourceUser2.userId)

      When("user1 exports their personal data")
      val mine = makeGetRequest(personalData.GET <@ user1)
      Then("user1 gets their own record, attributes and Customers")
      mine.code should equal(200)
      (mine.body \ "user" \ "user_id").extractAs[String] should equal(resourceUser1.userId)
      (mine.body \ "personal_data_fields").children.map(f => (f \ "value").extractAs[String]) should contain(s"one-$marker")
      (mine.body \ "user_attributes").children.map(f => (f \ "value").extractAs[String]) should contain(s"one-segment-$marker")
      (mine.body \ "customers").children.map(c => (c \ "customer_id").extractAs[String]) should contain(customerOfUser1)
      (mine.body \ "limit").extractAs[Int] should equal(Http4s700MyPersonalData.defaultLimit)
      List("consents", "metrics", "audit_entries").foreach(field => (mine.body \ field) shouldBe a[JArray])
      And("nothing about user2")
      val text = compactRender(mine.body)
      text should not include s"two-$marker"
      text should not include customerOfUser2
      text should not include resourceUser2.userId

      When("user2 exports their personal data")
      val theirs = makeGetRequest(personalData.GET <@ user2)
      Then("user2 gets their own, and nothing of user1's")
      theirs.code should equal(200)
      (theirs.body \ "user" \ "user_id").extractAs[String] should equal(resourceUser2.userId)
      val theirText = compactRender(theirs.body)
      theirText should include(s"two-$marker")
      theirText should include(customerOfUser2)
      theirText should not include s"one-$marker"
      theirText should not include customerOfUser1
    }

    Scenario("The page of metrics and audit entries is set with limit and offset", ApiEndpoint1, VersionOfApi) {
      val response = makeGetRequest(personalData.GET <<? List("limit" -> "5", "offset" -> "2") <@ user1)
      response.code should equal(200)
      (response.body \ "limit").extractAs[Int] should equal(5)
      (response.body \ "offset").extractAs[Int] should equal(2)
      (response.body \ "metrics").children.size should be <= 5
    }

    Scenario("A limit or offset out of range gets 400", ApiEndpoint1, VersionOfApi) {
      List(List("limit" -> "0"), List("limit" -> "501"), List("limit" -> "ten"), List("offset" -> "-1")).foreach { params =>
        val response = makeGetRequest(personalData.GET <<? params <@ user1)
        response.code should equal(400)
        message(response) should include(InvalidUrlParameters)
      }
    }

    Scenario("The export never gives a Consent's token", ApiEndpoint1, VersionOfApi) {
      val response = makeGetRequest(personalData.GET <@ user1)
      response.code should equal(200)
      (response.body \ "consents").children.foreach(c => (c \ "jwt") should equal(JNothing))
    }
  }
}

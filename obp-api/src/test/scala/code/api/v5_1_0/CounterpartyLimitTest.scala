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
import java.util.UUID
import code.api.Constant.{CAN_ADD_TRANSACTION_REQUEST_TO_ANY_ACCOUNT, CAN_ADD_TRANSACTION_REQUEST_TO_BENEFICIARY, CAN_GET_COUNTERPARTY, CAN_MANAGE_COUNTERPARTY_LIMITS, CAN_SEE_TRANSACTION_REQUESTS, SYSTEM_OWNER_VIEW_ID, VRP_VIEW_ID_PREFIX}
import code.views.Views
import com.openbankproject.commons.model.{AccountId, BankId, BankIdAccountId, CreateViewJson}
import code.api.util.ErrorMessages._
import code.api.util.APIUtil.OAuth._
import code.api.v2_1_0.{CounterpartyIdJson, TransactionRequestBodyCounterpartyJSON}
import code.api.v4_0_0.Http4s400.Implementations4_0_0
import code.api.v5_1_0.Http4s510.Implementations5_1_0
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.{AmountOfMoneyJsonV121, ErrorMessage}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class CounterpartyLimitTest extends V510ServerSetup {
  /**
    * Test tags
    * Example: To run tests with tag "getPermissions":
    * 	mvn test -D tagsToInclude
    *
    *  This is made possible by the scalatest maven plugin
    */
  object VersionOfApi extends Tag(ApiVersion.v5_1_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations5_1_0.createCounterpartyLimit))
  object ApiEndpoint2 extends Tag(nameOf(Implementations5_1_0.getCounterpartyLimit))
  object ApiEndpoint3 extends Tag(nameOf(Implementations5_1_0.updateCounterpartyLimit))
  object ApiEndpoint4 extends Tag(nameOf(Implementations5_1_0.deleteCounterpartyLimit))
  object ApiEndpoint5 extends Tag(nameOf(Implementations4_0_0.createTransactionRequestCounterparty))
  object ApiEndpoint6 extends Tag(nameOf(Implementations5_1_0.getCounterpartyLimitStatus))

  
  val bankId = testBankId1.value
  val accountId = testAccountId1.value
  val ownerView = SYSTEM_OWNER_VIEW_ID
  val postCounterpartyLimitTestMonthly  = PostCounterpartyLimitV510(
    currency = "EUR",
    max_single_amount = "10.0", // if I transfer 11 euros, then we trigger this guard.
    max_monthly_amount = "11.0", // if I transfer 10, then transfer 20, --> we trigger this guard.
    max_number_of_monthly_transactions = 2, //if I transfer 10, then transfer 2, then transfer 3 --> we can trigger this guard. 
    max_yearly_amount = "30.0", //
    max_number_of_yearly_transactions = 5,
    max_total_amount = "50.0", //
    max_number_of_transactions = 6
  )
  val putCounterpartyLimitV510 = PostCounterpartyLimitV510(
    currency = "EUR",
    max_single_amount = "1.1",
    max_monthly_amount = "2.1",
    max_number_of_monthly_transactions = 3,
    max_yearly_amount = "4.1",
    max_number_of_yearly_transactions = 5,
    max_total_amount="6.1",
    max_number_of_transactions=7,
  )
  val postCounterpartyLimitTestYearly = PostCounterpartyLimitV510(
    currency = "EUR",
    max_single_amount = "100",
    max_monthly_amount = "200",
    max_number_of_monthly_transactions = 20,
    max_yearly_amount = "11", //if I transfer 11 euros, then we trigger this guard.
    max_number_of_yearly_transactions = 2,//if I transfer 1, then transfer 2, then transfer 3 --> we can trigger this guard. 
    max_total_amount = "50",
    max_number_of_transactions = 20
  )

  val postCounterpartyLimitTestTotal = PostCounterpartyLimitV510(
    currency = "EUR",
    max_single_amount = "100",
    max_monthly_amount = "200",
    max_number_of_monthly_transactions = 20,
    max_yearly_amount = "100",
    max_number_of_yearly_transactions = 20,
    max_total_amount = "11",      //if I transfer 5 euros, then transfer 10  --> we can trigger this guard.
    max_number_of_transactions = 2//if I transfer 1, then transfer 2, then transfer 3 --> we can trigger this guard. 
  )

  Feature(s"test $ApiEndpoint1,$ApiEndpoint2, $ApiEndpoint3, $ApiEndpoint4,   Authorized access") {
    
    Scenario("We will call the endpoint without user credentials", ApiEndpoint1, ApiEndpoint2,ApiEndpoint3,ApiEndpoint4,VersionOfApi) {
      val counterparty = createCounterparty(bankId, accountId, accountId, true, UUID.randomUUID.toString); 
      
      When("We make a request v5.1.0")
      val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").POST
      val response510 = makePostRequest(request510, write(postCounterpartyLimitTestMonthly))
      Then("We should get a 401")
      response510.code should equal(401)
      response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)

      {

        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").PUT
        val response510 = makePutRequest(request510, write(postCounterpartyLimitTestMonthly))
        Then("We should get a 401")
        response510.code should equal(401)
        response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)

      }
      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").GET
        val response510 = makeGetRequest(request510)
        Then("We should get a 401")
        response510.code should equal(401)
        response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)

      }
      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").DELETE
        val response510 = makeDeleteRequest(request510)
        Then("We should get a 401")
        response510.code should equal(401)
        response510.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)

      }
    }
    
    Scenario("We will call the endpoint success case", ApiEndpoint1, ApiEndpoint2,ApiEndpoint3,ApiEndpoint4,VersionOfApi) {
      val counterparty = createCounterparty(bankId, accountId, accountId, true, UUID.randomUUID.toString);   
      
      When("We make a request v5.1.0")
      val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").POST <@ (user1)
      val response510 = makePostRequest(request510, write(postCounterpartyLimitTestMonthly))
      Then("We should get a 201")
      response510.code should equal(201)
      response510.body.extractAs[CounterpartyLimitV510].max_monthly_amount should equal(postCounterpartyLimitTestMonthly.max_monthly_amount)
      response510.body.extractAs[CounterpartyLimitV510].max_number_of_monthly_transactions should equal(postCounterpartyLimitTestMonthly.max_number_of_monthly_transactions)
      response510.body.extractAs[CounterpartyLimitV510].max_number_of_yearly_transactions should equal(postCounterpartyLimitTestMonthly.max_number_of_yearly_transactions)
      response510.body.extractAs[CounterpartyLimitV510].max_single_amount should equal(postCounterpartyLimitTestMonthly.max_single_amount)
      response510.body.extractAs[CounterpartyLimitV510].max_yearly_amount should equal(postCounterpartyLimitTestMonthly.max_yearly_amount)

      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").GET<@ (user1)
        val response510 = makeGetRequest(request510)
        Then("We should get a 200")
        response510.code should equal(200)
        response510.body.extractAs[CounterpartyLimitV510].max_monthly_amount should equal(postCounterpartyLimitTestMonthly.max_monthly_amount)
        response510.body.extractAs[CounterpartyLimitV510].max_number_of_monthly_transactions should equal(postCounterpartyLimitTestMonthly.max_number_of_monthly_transactions)
        response510.body.extractAs[CounterpartyLimitV510].max_number_of_yearly_transactions should equal(postCounterpartyLimitTestMonthly.max_number_of_yearly_transactions)
        response510.body.extractAs[CounterpartyLimitV510].max_single_amount should equal(postCounterpartyLimitTestMonthly.max_single_amount)
        response510.body.extractAs[CounterpartyLimitV510].max_yearly_amount should equal(postCounterpartyLimitTestMonthly.max_yearly_amount)
        
      }
      
      {

        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").PUT<@ (user1)
        val response510 = makePutRequest(request510, write(putCounterpartyLimitV510))
        Then("We should get a 200")
        response510.code should equal(200)
        response510.body.extractAs[CounterpartyLimitV510].max_monthly_amount should equal(putCounterpartyLimitV510.max_monthly_amount)
        response510.body.extractAs[CounterpartyLimitV510].max_number_of_monthly_transactions should equal(putCounterpartyLimitV510.max_number_of_monthly_transactions)
        response510.body.extractAs[CounterpartyLimitV510].max_number_of_yearly_transactions should equal(putCounterpartyLimitV510.max_number_of_yearly_transactions)
        response510.body.extractAs[CounterpartyLimitV510].max_single_amount should equal(putCounterpartyLimitV510.max_single_amount)
        response510.body.extractAs[CounterpartyLimitV510].max_yearly_amount should equal(putCounterpartyLimitV510.max_yearly_amount)
        response510.body.extractAs[CounterpartyLimitV510].max_total_amount should equal(putCounterpartyLimitV510.max_total_amount)
        response510.body.extractAs[CounterpartyLimitV510].max_number_of_transactions should equal(putCounterpartyLimitV510.max_number_of_transactions)
      }
      
      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").GET<@ (user1)
        val response510 = makeGetRequest(request510)
        Then("We should get a 200")
        response510.code should equal(200)
        response510.body.extractAs[CounterpartyLimitV510].max_monthly_amount should equal(putCounterpartyLimitV510.max_monthly_amount)
        response510.body.extractAs[CounterpartyLimitV510].max_number_of_monthly_transactions should equal(putCounterpartyLimitV510.max_number_of_monthly_transactions)
        response510.body.extractAs[CounterpartyLimitV510].max_number_of_yearly_transactions should equal(putCounterpartyLimitV510.max_number_of_yearly_transactions)
        response510.body.extractAs[CounterpartyLimitV510].max_single_amount should equal(putCounterpartyLimitV510.max_single_amount)
        response510.body.extractAs[CounterpartyLimitV510].max_yearly_amount should equal(putCounterpartyLimitV510.max_yearly_amount)
        response510.body.extractAs[CounterpartyLimitV510].max_total_amount should equal(putCounterpartyLimitV510.max_total_amount)
        response510.body.extractAs[CounterpartyLimitV510].max_number_of_transactions should equal(putCounterpartyLimitV510.max_number_of_transactions)
      }
      
      {
        val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId /"views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").DELETE<@ (user1)
        val response510 = makeDeleteRequest(request510)
        Then("We should get a 204")
        response510.code should equal(204)
      }
    }
    
    Scenario("We will call the endpoint wrong bankId case", ApiEndpoint1, ApiEndpoint2,ApiEndpoint3,ApiEndpoint4,VersionOfApi) {
      val counterparty = createCounterparty(bankId, accountId, accountId, true, UUID.randomUUID.toString);   
      
      When("We make a request v5.1.0")
      val request510 = (v5_1_0_Request / "banks" / "wrongId" / "accounts" / accountId / "views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").POST <@ (user1)
      val response510 = makePostRequest(request510, write(postCounterpartyLimitTestMonthly))
      Then("We should get a 404")
      response510.code should equal(404)
      response510.body.extractAs[ErrorMessage].message contains(BankNotFound) shouldBe (true)

      {
        val request510 = (v5_1_0_Request / "banks" / "wrongId" / "accounts" / accountId /"views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").GET<@ (user1)
        val response510 = makeGetRequest(request510)
        Then("We should get a 404")
        response510.code should equal(404)
        response510.body.extractAs[ErrorMessage].message contains(BankNotFound) shouldBe (true)
        
      }
      
      {

        val request510 = (v5_1_0_Request / "banks" / "wrongId" / "accounts" / accountId /"views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").PUT<@ (user1)
        val response510 = makePutRequest(request510, write(putCounterpartyLimitV510))
        Then("We should get a 404")
        response510.code should equal(404)
        response510.body.extractAs[ErrorMessage].message contains(BankNotFound) shouldBe (true)
      }
      
      {
        val request510 = (v5_1_0_Request / "banks" / "wrongId" / "accounts" / accountId /"views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").GET<@ (user1)
        val response510 = makeGetRequest(request510)
        Then("We should get a 404")
        response510.code should equal(404)
        response510.body.extractAs[ErrorMessage].message contains(BankNotFound) shouldBe (true)
      }
      
      {
        val request510 = (v5_1_0_Request / "banks" / "wrongId"  / "accounts" / accountId /"views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").DELETE<@ (user1)
        val response510 = makeDeleteRequest(request510)
        Then("We should get a 404")
        response510.code should equal(404)
        response510.body.extractAs[ErrorMessage].message contains(BankNotFound) shouldBe (true)
      }
    }

    // the holder of a VRP view must not raise, replace or remove its own limits
    Scenario("We will try to change the limits of a VRP view", ApiEndpoint1, ApiEndpoint3, ApiEndpoint4, VersionOfApi) {
      Given("a VRP view granted to the user, like the one a VRP consent request makes")
      val vrpViewName = s"${VRP_VIEW_ID_PREFIX}${UUID.randomUUID.toString}".dropRight(5)
      val vrpView = Views.views.vend.createCustomView(
        BankIdAccountId(BankId(bankId), AccountId(accountId)),
        CreateViewJson(
          name = vrpViewName,
          description = vrpViewName,
          metadata_view = vrpViewName,
          is_public = false,
          which_alias_to_use = vrpViewName,
          hide_metadata_if_alias_used = true,
          allowed_actions = List(CAN_ADD_TRANSACTION_REQUEST_TO_BENEFICIARY, CAN_GET_COUNTERPARTY, CAN_SEE_TRANSACTION_REQUESTS)
        )
      ).openOrThrowException(attemptedToOpenAnEmptyBox)
      Views.views.vend.grantAccessToCustomView(vrpView.uid, resourceUser1)
      val vrpViewId = vrpView.viewId.value
      vrpViewId should startWith(VRP_VIEW_ID_PREFIX)
      val counterparty = createCounterparty(bankId, accountId, accountId, true, UUID.randomUUID.toString)
      val limitsRequest = v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / vrpViewId / "counterparties" / counterparty.counterpartyId / "limits"

      When("We create, update and delete its limit")
      val responses = List(
        makePostRequest(limitsRequest.POST <@ (user1), write(postCounterpartyLimitTestMonthly)),
        makePutRequest(limitsRequest.PUT <@ (user1), write(putCounterpartyLimitV510)),
        makeDeleteRequest(limitsRequest.DELETE <@ (user1))
      )
      Then("Each call is refused with 403")
      responses.foreach { response =>
        response.code should equal(403)
        response.body.extractAs[ErrorMessage].message should startWith(NoViewPermission)
      }
    }

    // a user whose views of the account cannot manage limits must not change them
    Scenario("We will try to change the limits of a view without the permission to manage them", ApiEndpoint1, ApiEndpoint3, ApiEndpoint4, VersionOfApi) {
      Given("a custom view that may pay but not manage limits, granted to user1 and user2")
      val customViewName = s"_${UUID.randomUUID.toString.replace("-", "")}".take(30)
      val customView = Views.views.vend.createCustomView(
        BankIdAccountId(BankId(bankId), AccountId(accountId)),
        CreateViewJson(
          name = customViewName,
          description = customViewName,
          metadata_view = customViewName,
          is_public = false,
          which_alias_to_use = "",
          hide_metadata_if_alias_used = false,
          allowed_actions = List(CAN_ADD_TRANSACTION_REQUEST_TO_ANY_ACCOUNT, CAN_GET_COUNTERPARTY)
        )
      ).openOrThrowException(attemptedToOpenAnEmptyBox)
      Views.views.vend.grantAccessToCustomView(customView.uid, resourceUser1)
      Views.views.vend.grantAccessToCustomView(customView.uid, resourceUser2)
      val customViewId = customView.viewId.value
      val counterparty = createCounterparty(bankId, accountId, accountId, true, UUID.randomUUID.toString)
      val limitsRequest = v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / customViewId / "counterparties" / counterparty.counterpartyId / "limits"
      val refusal = s"$NoViewPermission $CAN_MANAGE_COUNTERPARTY_LIMITS"

      When("user2, who holds only the custom view, creates a limit on it")
      val createResponse = makePostRequest(limitsRequest.POST <@ (user2), write(postCounterpartyLimitTestMonthly))
      Then("the call is refused with 403")
      createResponse.code should equal(403)
      createResponse.body.extractAs[ErrorMessage].message should startWith(refusal)

      When("user1, who holds the owner view as well, sets a limit on the custom view")
      makePostRequest(limitsRequest.POST <@ (user1), write(postCounterpartyLimitTestMonthly)).code should equal(201)

      Then("user2 can neither raise nor delete that limit")
      val responses = List(
        makePutRequest(limitsRequest.PUT <@ (user2), write(putCounterpartyLimitV510)),
        makeDeleteRequest(limitsRequest.DELETE <@ (user2))
      )
      responses.foreach { response =>
        response.code should equal(403)
        response.body.extractAs[ErrorMessage].message should startWith(refusal)
      }
      And("the limit is unchanged")
      val getResponse = makeGetRequest(limitsRequest.GET <@ (user1))
      getResponse.code should equal(200)
      getResponse.body.extractAs[CounterpartyLimitV510].max_single_amount should equal(postCounterpartyLimitTestMonthly.max_single_amount)
    }

    Scenario("We will create consent properly, and test the counterparty limit - monthly guard", ApiEndpoint1, ApiEndpoint4, VersionOfApi) {
      When(s"We try $ApiEndpoint1 v5.1.0")
      val counterparty = createCounterparty(bankId, accountId, accountId, true, UUID.randomUUID.toString);

      When("We make a request v5.1.0")
      val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").POST <@ (user1)
      val response510 = makePostRequest(request510, write(postCounterpartyLimitTestMonthly))
      Then("We should get a 201")
      response510.code should equal(201)

      Then("We can test the COUNTERPARTY payment limit")

      val createTransReqRequest = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId /
        ownerView / "transaction-request-types" / "COUNTERPARTY" / "transaction-requests").POST  <@ (user1)
      
      val transactionRequestBodyCounterparty = TransactionRequestBodyCounterpartyJSON(
        to = CounterpartyIdJson(counterparty.counterpartyId),
        value = AmountOfMoneyJsonV121("EUR","11"),
        description ="testing the limit",
        charge_policy = "SHARED",
        future_date = None,
        None,
      )
    
      val response = makePostRequest(createTransReqRequest, write(transactionRequestBodyCounterparty))
      
      response.code shouldBe(400)
      response.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response.body.extractAs[ErrorMessage].message contains("max_single_amount") shouldBe(true)

      //("we try the max_monthly_amount limit (11 euros) . now we transfer 9 euro first. then 9 euros, we will get the error")
      val response1 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","3")))
      )
      response1.code shouldBe(201)
      val response2 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","9")))
      )

      response2.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response2.body.extractAs[ErrorMessage].message contains("max_monthly_amount") shouldBe(true)

      //("we try the max_number_of_monthly_transactions limit (2 times), we try the 3rd request, we will get the error. response2 failed, so does not count in database.")
      val response3 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","2")))
      )
      response3.code shouldBe(201)

      val response4 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","2")))
      )
      response4.code shouldBe(400)

      response4.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response4.body.extractAs[ErrorMessage].message contains("max_number_of_monthly_transactions") shouldBe(true)

    }

    Scenario("We will create consent properly, and test the counterparty limit - yearly guard", ApiEndpoint1, ApiEndpoint4, VersionOfApi) {
      When(s"We try $ApiEndpoint1 v5.1.0")
      val counterparty = createCounterparty(bankId, accountId, accountId, true, UUID.randomUUID.toString);

      When("We make a request v5.1.0")
      val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").POST <@ (user1)
      val response510 = makePostRequest(request510, write(postCounterpartyLimitTestYearly))
      Then("We should get a 201")
      response510.code should equal(201)

      Then("We can test the COUNTERPARTY payment limit")

      val createTransReqRequest = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId /
        ownerView / "transaction-request-types" / "COUNTERPARTY" / "transaction-requests").POST  <@ (user1)

      val transactionRequestBodyCounterparty = TransactionRequestBodyCounterpartyJSON(
        to = CounterpartyIdJson(counterparty.counterpartyId),
        value = AmountOfMoneyJsonV121("EUR","11"),
        description ="testing the limit",
        charge_policy = "SHARED",
        future_date = None,
        None,
      )

      val response1 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","3")))
      )
      response1.code shouldBe(201)
      val response2 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","9")))
      )
      response2.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response2.body.extractAs[ErrorMessage].message contains("max_yearly_amount") shouldBe(true)

      //("we try the max_number_of_monthly_transactions limit (2 times), we try the 3rd request, we will get the error. response2 failed, so does not count in database.")
      val response3 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","2")))
      )
      response3.code shouldBe(201)

      val response4 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","2")))
      )
      response4.code shouldBe(400)

      response4.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response4.body.extractAs[ErrorMessage].message contains("max_number_of_yearly_transactions") shouldBe(true)

    }

    Scenario("We will create consent properly, and test the counterparty limit - total guard", ApiEndpoint1, ApiEndpoint4, VersionOfApi) {
      When(s"We try $ApiEndpoint1 v5.1.0")
      val counterparty = createCounterparty(bankId, accountId, accountId, true, UUID.randomUUID.toString);

      When("We make a request v5.1.0")
      val request510 = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / ownerView /"counterparties" / counterparty.counterpartyId /"limits").POST <@ (user1)
      val response510 = makePostRequest(request510, write(postCounterpartyLimitTestTotal))
      Then("We should get a 201")
      response510.code should equal(201)

      Then("We can test the COUNTERPARTY payment limit")

      val createTransReqRequest = (v4_0_0_Request / "banks" / bankId / "accounts" / accountId /
        ownerView / "transaction-request-types" / "COUNTERPARTY" / "transaction-requests").POST  <@ (user1)

      val transactionRequestBodyCounterparty = TransactionRequestBodyCounterpartyJSON(
        to = CounterpartyIdJson(counterparty.counterpartyId),
        value = AmountOfMoneyJsonV121("EUR","11"),
        description ="testing the limit",
        charge_policy = "SHARED",
        future_date = None,
        None,
      )

      //("we try the max_monthly_amount limit (11 euros) . now we transfer 9 euro first. then 9 euros, we will get the error")
      val response1 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","3")))
      )
      response1.code shouldBe(201)
      val response2 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","9")))
      )

      response2.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response2.body.extractAs[ErrorMessage].message contains("max_total_amount") shouldBe(true)

      //("we try the max_number_of_monthly_transactions limit (2 times), we try the 3rd request, we will get the error. response2 failed, so does not count in database.")
      val response3 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","2")))
      )
      response3.code shouldBe(201)

      val response4 = makePostRequest(
        createTransReqRequest,
        write(transactionRequestBodyCounterparty.copy(value=AmountOfMoneyJsonV121("EUR","2")))
      )
      response4.code shouldBe(400)

      response4.body.extractAs[ErrorMessage].message contains(CounterpartyLimitValidationError) shouldBe (true)
      response4.body.extractAs[ErrorMessage].message contains("max_number_of_transactions") shouldBe(true)

      val requestLimitStatus = (v5_1_0_Request / "banks" / bankId / "accounts" / accountId / "views" / ownerView /"counterparties" / counterparty.counterpartyId /"limit-status").GET <@ (user1)
      val responseLimitStatus = makeGetRequest(requestLimitStatus)
      responseLimitStatus.code shouldBe (200)
      responseLimitStatus.body.extractAs[CounterpartyLimitStatusV510].status.currency_status shouldBe("EUR")
      responseLimitStatus.body.extractAs[CounterpartyLimitStatusV510].status.max_number_of_monthly_transactions_status shouldBe(2)
      responseLimitStatus.body.extractAs[CounterpartyLimitStatusV510].status.max_number_of_yearly_transactions_status shouldBe(2)
      responseLimitStatus.body.extractAs[CounterpartyLimitStatusV510].status.max_number_of_transactions_status shouldBe(2)

    }

  }
}

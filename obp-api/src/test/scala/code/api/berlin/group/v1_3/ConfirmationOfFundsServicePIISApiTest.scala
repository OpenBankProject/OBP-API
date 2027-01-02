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

package code.api.berlin.group.v1_3

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.ErrorMessagesBG
import com.openbankproject.commons.model.ErrorMessage
import code.api.berlin.group.v1_3.{Http4sBGv13PIIS => APIMethods_ConfirmationOfFundsServicePIISApi}
import code.api.util.APIUtil.OAuth._
import code.api.util.CustomJsonFormats
import code.api.Constant.SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID
import code.api.util.ErrorMessages.{BankAccountNotFound, BankAccountNotFoundByIban, InvalidJsonContent, InvalidJsonFormat, InvalidNumber, NoViewReadAccountsBerlinGroup, NotPositiveAmount}
import code.api.v4_0_0.PostViewJsonV400
import code.bankconnectors.DoobieBankAccountRoutingQueries
import code.model.dataAccess.MappedBankAccount
import code.setup.{APIResponse, DefaultUsers}
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.enums.AccountRoutingScheme
import com.openbankproject.commons.util.json
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class ConfirmationOfFundsServicePIISApiTest extends BerlinGroupServerSetupV1_3 with DefaultUsers {

  object PIIS extends Tag("Confirmation of Funds Service (PIIS)")
  object checkAvailabilityOfFunds extends Tag(nameOf(APIMethods_ConfirmationOfFundsServicePIISApi.checkAvailabilityOfFunds))

  // The example body is a JvalueCaseClass when the ResourceDoc wraps it explicitly, but a raw
  // JValue when built via `json.parse(...)` alone (json4s JValue is already a scala.Product, so
  // the old lift-json-era implicit wrapping never fires). Accept both shapes.
  val checkAvailabilityOfFundsJsonBody: JValue = APIMethods_ConfirmationOfFundsServicePIISApi
    .resourceDocs
    .filter(_.partialFunctionName == "checkAvailabilityOfFunds")
    .head.exampleRequestBody match {
      case JvalueCaseClass(jvalue) => jvalue
      case jvalue: JValue => jvalue
      case other => Extraction.decompose(other)(CustomJsonFormats.formats)
    }

  // Gives user1 the ReadBalancesBerlinGroup view on the account, which the endpoint requires
  private def grantReadBalancesView(bankId: String, accountId: String): Unit = {
    grantUserAccessToViewViaEndpoint(
      bankId,
      accountId,
      resourceUser1.userId,
      user1,
      PostViewJsonV400(view_id = SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID, is_system = true)
    )
  }

  Feature(s"BG v1.3 - ${checkAvailabilityOfFunds.name}") {
    Scenario("Failed Case, invalid Iban", BerlinGroupV1_3, PIIS, checkAvailabilityOfFunds) {
      val requestPost = (V1_3_BG / "funds-confirmations").POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, write(checkAvailabilityOfFundsJsonBody))


      Then("We should get a 404 ")
      response.code should equal(404)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(BankAccountNotFoundByIban)
    }

    Scenario("Failed Case, invalid post json", BerlinGroupV1_3, PIIS, checkAvailabilityOfFunds) {
      val requestPost = (V1_3_BG / "funds-confirmations").POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, "")

      Then("We should get a 400 ")
      response.code should equal(400)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(InvalidJsonFormat)
    }
    
    Scenario("Failed Case, no ReadBalancesBerlinGroup view on the account", BerlinGroupV1_3, PIIS, checkAvailabilityOfFunds) {
      // user2 is given no view on the account, so it may not learn anything about its balance
      val accountsIban = DoobieBankAccountRoutingQueries.findAllByScheme(AccountRoutingScheme.IBAN.toString)
      val iban = accountsIban.head.accountRouting.address
      val body = json.parse(
        s"""{
          "instructedAmount" : {
            "amount" : "123",
            "currency" : "EUR"
          },
          "account" : {
            "iban" : "$iban",
          }
         }""")

      val requestPost = (V1_3_BG / "funds-confirmations").POST <@ (user2)
      val response: APIResponse = makePostRequest(requestPost, write(body))

      Then("We should get a 403 ")
      response.code should equal(403)
      response.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(NoViewReadAccountsBerlinGroup)
    }

    Scenario("Failed Case, amount is not a plain decimal above zero", BerlinGroupV1_3, PIIS, checkAvailabilityOfFunds) {
      val accountsIban = DoobieBankAccountRoutingQueries.findAllByScheme(AccountRoutingScheme.IBAN.toString)
      val iban = accountsIban.head.accountRouting.address
      grantReadBalancesView(accountsIban.head.bankId.value, accountsIban.head.accountId.value)

      // posts the amount as user1, who holds the view, so only the amount check can refuse it
      def postAmount(amount: String): APIResponse = {
        val body = json.parse(
          s"""{
            "instructedAmount" : {
              "amount" : "$amount",
              "currency" : "EUR"
            },
            "account" : {
              "iban" : "$iban",
            }
           }""")
        makePostRequest((V1_3_BG / "funds-confirmations").POST <@ (user1), write(body))
      }

      Then("An amount in exponent notation gets a 400 ")
      // a small exponent, so the test stays cheap on code that takes it
      val exponentResponse = postAmount("1E3")
      exponentResponse.code should equal(400)
      exponentResponse.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(InvalidNumber)

      Then("An amount with more than 14 digits gets a 400 ")
      val longResponse = postAmount("123456789012345")
      longResponse.code should equal(400)
      longResponse.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(InvalidNumber)

      Then("A negative amount gets a 400 ")
      val negativeResponse = postAmount("-1")
      negativeResponse.code should equal(400)
      negativeResponse.body.extractAs[ErrorMessagesBG].tppMessages.head.text should startWith(NotPositiveAmount)
    }

    Scenario("Success case - Enough Funds", BerlinGroupV1_3, PIIS, checkAvailabilityOfFunds) {
      val accountsIban = DoobieBankAccountRoutingQueries.findAllByScheme(AccountRoutingScheme.IBAN.toString)
      val iban = accountsIban.head.accountRouting.address
      // the caller needs the ReadBalancesBerlinGroup view on the account to have its funds confirmed
      grantReadBalancesView(accountsIban.head.bankId.value, accountsIban.head.accountId.value)

      val checkAvailabilityOfFundsJsonBody = json.parse(
        s"""{
          "instructedAmount" : {
            "amount" : "123",
            "currency" : "EUR"
          },
          "account" : {
            "iban" : "$iban",
          }
         }""")
      
      val requestPost = (V1_3_BG / "funds-confirmations").POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, write(checkAvailabilityOfFundsJsonBody))


      Then("We should get a 200 ")
      response.code should equal(200)
      (response.body \ "fundsAvailable").extractAs[Boolean] should be (true)
    }

    Scenario("Success case - Not Enough Funds", BerlinGroupV1_3, PIIS, checkAvailabilityOfFunds) {
      val accountsIban = DoobieBankAccountRoutingQueries.findAllByScheme(AccountRoutingScheme.IBAN.toString)
      val iban = accountsIban.head.accountRouting.address
      val account = MappedBankAccount.find(accountsIban.head.bankId.value, accountsIban.head.accountId.value).openOrThrowException("Can not be empty here")
      val balance = account.balance
      val laggerbalance = balance +1000
      // the caller needs the ReadBalancesBerlinGroup view on the account to have its funds confirmed
      grantReadBalancesView(accountsIban.head.bankId.value, accountsIban.head.accountId.value)

      val checkAvailabilityOfFundsJsonBody = json.parse(
        s"""{
          "instructedAmount" : {
            "amount" : "${laggerbalance.toString}",
            "currency" : "EUR"
          },
          "account" : {
            "iban" : "$iban",
          }
         }""")

      val requestPost = (V1_3_BG / "funds-confirmations").POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, write(checkAvailabilityOfFundsJsonBody))


      Then("We should get a 200 ")
      response.code should equal(200)
      (response.body \ "fundsAvailable").extractAs[Boolean] should be (false)
    }
  }

}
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
import code.api.Constant
import code.api.Constant.SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{ErrorMessageBG, ErrorMessagesBG}
import code.api.util.APIUtil
import code.api.util.APIUtil.OAuth._
import code.api.util.BerlinGroupError
import code.api.util.ErrorMessages._
import code.api.v4_0_0.PostViewJsonV400
import code.bankconnectors.DoobieBankAccountRoutingQueries
import code.setup.{APIResponse, DefaultUsers}
import code.views.Views
import com.openbankproject.commons.model.{BankAccountRoutingTrait, ViewId}
import com.openbankproject.commons.model.enums.{AccountRoutingScheme, PaymentServiceTypes, TransactionRequestTypes}
import net.liftweb.common.{Empty, ParamFailure}
import org.json4s.jvalue2extractable
import org.scalatest.Tag

/**
 * What a TPP is told when a Berlin Group request names something the bank does not have, or the bank refuses it.
 *
 * Berlin Group answers an unknown resource with RESOURCE_UNKNOWN: 404 when it is named in the path, 403 when it
 * is named in the body. The tppMessages carry Berlin Group codes, never bare HTTP status numbers, and never the
 * details a core banking system put into its error.
 */
class BerlinGroupV13ErrorMappingTest extends BerlinGroupServerSetupV1_3 with DefaultUsers {

  object BerlinGroupV13ErrorMapping extends Tag("BerlinGroupV13ErrorMapping")

  private val sepa = TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString
  private val payments = PaymentServiceTypes.payments.toString
  private val UnknownIban = "DE89370400440532013000"
  private val BackendDetails = "CoreBank - Status.errorCode: 404. Error.details:List(InboundStatusMessage(mock,error,404,not found,Some(0)))"

  private def ibanAccounts = DoobieBankAccountRoutingQueries
    .findAllByScheme(AccountRoutingScheme.IBAN.toString)
    .filterNot(_.bankId.value == "DEFAULT_BANK_ID_NOT_SET")

  private def mayPayFrom(account: BankAccountRoutingTrait): Unit =
    Views.views.vend.systemView(ViewId(SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID))
      .flatMap(view => Views.views.vend.grantAccessToSystemView(account.bankId, account.accountId, view, resourceUser1))
      .openOrThrowException("could not grant the payment initiation view")

  private def paymentFrom(debtorIban: String): APIResponse = {
    mayPayFrom(ibanAccounts.head)
    makePostRequest((V1_3_BG / payments / sepa).POST <@ (user1),
      s"""{
         | "debtorAccount": { "iban": "$debtorIban" },
         | "instructedAmount": { "currency": "EUR", "amount": "12" },
         | "creditorAccount": { "iban": "${ibanAccounts.last.accountRouting.address}" },
         | "creditorName": "70charname"
         |}""".stripMargin)
  }

  private def tppMessage(response: APIResponse): ErrorMessageBG =
    response.body.extractAs[ErrorMessagesBG].tppMessages.head

  /** Runs `body` with a connector whose answers to `methodName` are `answer`, and every other call as before. */
  private def withConnectorAnswering[A](methodName: String, answer: Array[AnyRef] => AnyRef)(body: => A): A = {
    val original = code.bankconnectors.Connector.connector.vend
    val handler = new java.lang.reflect.InvocationHandler {
      override def invoke(proxy: AnyRef, method: java.lang.reflect.Method, args: Array[AnyRef]): AnyRef =
        if (method.getName == methodName) answer(args)
        else
          try method.invoke(original, Option(args).getOrElse(Array.empty[AnyRef]): _*)
          catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
    }
    val replacement = java.lang.reflect.Proxy
      .newProxyInstance(classOf[code.bankconnectors.Connector].getClassLoader, Array(classOf[code.bankconnectors.Connector]), handler)
      .asInstanceOf[code.bankconnectors.Connector]
    code.bankconnectors.Connector.connector.default.set(replacement)
    try body finally code.bankconnectors.Connector.connector.default.set(original)
  }

  /** What a remote connector hands back when its core banking system answered "not found". */
  private def notFoundAtTheBank(args: Array[AnyRef]): AnyRef = {
    val failure = ParamFailure(BackendDetails, Empty, Empty, code.api.APIFailure(BackendDetails, 404))
    scala.concurrent.Future.successful((failure, args.last))
  }

  Feature("an unknown debtor account in the body of a payment") {

    Scenario("is answered with 403 RESOURCE_UNKNOWN", BerlinGroupV13ErrorMapping) {
      val response = paymentFrom(UnknownIban)

      withClue(s"body ${response.body}: ") {
        response.code should equal(403)
        tppMessage(response).code should equal("RESOURCE_UNKNOWN")
        tppMessage(response).text should startWith(BankAccountNotFoundByIban)
      }
    }

    Scenario("is answered with 403 RESOURCE_UNKNOWN and without the core banking system's details when the bank says so", BerlinGroupV13ErrorMapping) {
      // An instance that shows internal errors puts the whole chain into the error message, the core banking
      // system's part included.
      setPropsValues("display_internal_errors" -> "true")
      val response = withConnectorAnswering("getBankAccountByIban", notFoundAtTheBank)(paymentFrom(UnknownIban))

      withClue(s"body ${response.body}: ") {
        response.code should equal(403)
        tppMessage(response).code should equal("RESOURCE_UNKNOWN")
        tppMessage(response).text should not include "CoreBank"
        tppMessage(response).text should not include "InboundStatusMessage"
      }
    }
  }

  /** What a connector hands back when it could not ask its core banking system at all. */
  private def connectorDown(args: Array[AnyRef]): AnyRef =
    scala.concurrent.Future.successful((net.liftweb.common.Failure("OBP-50000: Unknown Error. The core banking system did not answer."), args.last))

  Feature("a connector that cannot answer") {

    Scenario("is not reported as an unknown debtor account", BerlinGroupV13ErrorMapping) {
      val response = withConnectorAnswering("getBankAccountByIban", connectorDown)(paymentFrom(UnknownIban))

      withClue(s"body ${response.body}: ") {
        response.code should equal(500)
        tppMessage(response).code should not equal "RESOURCE_UNKNOWN"
        tppMessage(response).text should include("did not answer")
      }
    }

    Scenario("is not reported as an unknown transaction", BerlinGroupV13ErrorMapping) {
      grantUserAccessToViewViaEndpoint(APIUtil.defaultBankId, testAccountId1.value, resourceUser1.userId, user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true))
      val response = withConnectorAnswering("getTransaction", connectorDown)(
        makeGetRequest((V1_3_BG / "accounts" / testAccountId1.value / "transactions" / "any-transaction").GET <@ (user1)))

      withClue(s"body ${response.body}: ") {
        response.code should equal(500)
        tppMessage(response).code should not equal "RESOURCE_UNKNOWN"
      }
    }
  }

  Feature("an unknown transaction in the path") {

    def transactionOf(transactionId: String): APIResponse = {
      grantUserAccessToViewViaEndpoint(APIUtil.defaultBankId, testAccountId1.value, resourceUser1.userId, user1,
        PostViewJsonV400(view_id = Constant.SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID, is_system = true))
      makeGetRequest((V1_3_BG / "accounts" / testAccountId1.value / "transactions" / transactionId).GET <@ (user1))
    }

    Scenario("is answered with 404 RESOURCE_UNKNOWN", BerlinGroupV13ErrorMapping) {
      val response = transactionOf("no-such-transaction")

      withClue(s"body ${response.body}: ") {
        response.code should equal(404)
        tppMessage(response).code should equal("RESOURCE_UNKNOWN")
        tppMessage(response).text should startWith(TransactionNotFound)
      }
    }

    Scenario("is answered with 404 RESOURCE_UNKNOWN and without the core banking system's details when the bank says so", BerlinGroupV13ErrorMapping) {
      // An instance that shows internal errors puts the whole chain into the error message, the core banking
      // system's part included.
      setPropsValues("display_internal_errors" -> "true")
      val response = withConnectorAnswering("getTransaction", notFoundAtTheBank)(transactionOf("no-such-transaction"))

      withClue(s"body ${response.body}: ") {
        response.code should equal(404)
        tppMessage(response).code should equal("RESOURCE_UNKNOWN")
        tppMessage(response).text should not include "CoreBank"
      }
    }
  }

  Feature("tppMessages carry Berlin Group codes") {

    Scenario("an error with no code of its own is given the Berlin Group code its HTTP status stands for", BerlinGroupV13ErrorMapping) {
      val unmapped = "OBP-99999: an error with no Berlin Group code of its own."
      BerlinGroupError.translateToBerlinGroupError("400", unmapped) should equal("FORMAT_ERROR")
      BerlinGroupError.translateToBerlinGroupError("403", unmapped) should equal("RESOURCE_UNKNOWN")
      BerlinGroupError.translateToBerlinGroupError("404", unmapped) should equal("RESOURCE_UNKNOWN")
      BerlinGroupError.translateToBerlinGroupError("405", unmapped) should equal("SERVICE_INVALID")
      BerlinGroupError.translateToBerlinGroupError("409", unmapped) should equal("STATUS_INVALID")
      BerlinGroupError.translateToBerlinGroupError("429", unmapped) should equal("ACCESS_EXCEEDED")
    }

    Scenario("an error that already has a Berlin Group code keeps it", BerlinGroupV13ErrorMapping) {
      BerlinGroupError.translateToBerlinGroupError("401", s"$ConsentNotFound") should not equal "FORMAT_ERROR"
      BerlinGroupError.translateToBerlinGroupError("400", s"$InvalidJsonFormat x") should equal("FORMAT_ERROR")
      BerlinGroupError.translateToBerlinGroupError("403", "OBP-20307: x") should equal("ROLE_INVALID")
    }
  }
}

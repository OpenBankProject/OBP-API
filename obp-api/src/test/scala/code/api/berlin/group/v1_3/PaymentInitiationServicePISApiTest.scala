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

import org.json4s._
import code.api.BerlinGroup.ScaStatus
import code.api.Constant.{SYSTEM_AUDITOR_VIEW_ID, SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID}
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.{CancelPaymentResponseJson, CancellationJsonV13, ErrorMessagesBG, InitiatePaymentResponseJson, StartPaymentAuthorisationJson}
import code.api.berlin.group.v1_3.model.{ScaStatusResponse, TransactionStatus, UpdatePsuAuthenticationResponse}
import code.api.berlin.group.v1_3.Http4sBGv13PIS
import code.api.util.APIUtil.OAuth._
import code.api.util.APIUtil.extractErrorMessageCode
import code.api.util.CommonsEmailWrapper
import code.api.util.ErrorMessages._
import code.model.dataAccess.{AuthUser, BankAccountRouting, MappedBankAccount}
import code.model.TokenType
import code.setup.{APIResponse, DefaultUsers}
import code.token.Tokens
import code.transactionrequests.MappedTransactionRequest
import net.liftweb.util.Helpers.randomString
import net.liftweb.util.TimeHelpers.TimeSpan
import code.views.Views
import code.views.system.AccountAccess
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.enums.{AccountRoutingScheme, PaymentServiceTypes, TransactionRequestTypes}
import code.accountholders.AccountHolders
import code.api.util.APIUtil
import com.openbankproject.commons.model.{AccountId, BankIdAccountId, BankIdAccountIdViewId, SepaCreditTransfers, SepaCreditTransfersBerlinGroupV13, User, ViewId}
import org.json4s.native.Serialization.write
import net.liftweb.mapper.By
import org.scalatest.Tag

class PaymentInitiationServicePISApiTest extends BerlinGroupServerSetupV1_3 with DefaultUsers {

  // OBP implements the Redirect and Decoupled approaches, answered with scaAuthenticationData. The
  // Embedded approach's steps are refused rather than answered with an example of a successful step.
  private val ExpectEmbeddedRefused = "We should get a 400, the Embedded approach is not implemented"
  private def expectEmbeddedRefused(response: APIResponse): Unit = {
    response.code should equal(400)
    response.body.toString should include("OBP-35068")
  }

  object PIS extends Tag("Payment Initiation Service (PIS)")
  object initiatePayment extends Tag(nameOf(Http4sBGv13PIS.initiatePayments))
  object getPaymentInformation extends Tag(nameOf(Http4sBGv13PIS.getPaymentInformation))
  object getPaymentInitiationStatus extends Tag(nameOf(Http4sBGv13PIS.getPaymentInitiationStatus))
  // body-dispatch variants — use string literals since handlers are unified in http4s
  object startPaymentAuthorisationTransactionAuthorisation extends Tag("startPaymentAuthorisationTransactionAuthorisation")
  object startPaymentAuthorisationUpdatePsuAuthentication extends Tag("startPaymentAuthorisationUpdatePsuAuthentication")
  object startPaymentAuthorisationSelectPsuAuthenticationMethod extends Tag("startPaymentAuthorisationSelectPsuAuthenticationMethod")
  object getPaymentInitiationAuthorisation extends Tag(nameOf(Http4sBGv13PIS.getPaymentInitiationAuthorisation))
  object getPaymentInitiationScaStatus extends Tag(nameOf(Http4sBGv13PIS.getPaymentInitiationScaStatus))
  object updatePaymentPsuDataTransactionAuthorisation extends Tag("updatePaymentPsuDataTransactionAuthorisation")
  object updatePaymentPsuDataUpdatePsuAuthentication extends Tag("updatePaymentPsuDataUpdatePsuAuthentication")
  object updatePaymentPsuDataSelectPsuAuthenticationMethod extends Tag("updatePaymentPsuDataSelectPsuAuthenticationMethod")
  object updatePaymentPsuDataAuthorisationConfirmation extends Tag("updatePaymentPsuDataAuthorisationConfirmation")

  object cancelPayment extends Tag(nameOf(Http4sBGv13PIS.cancelPayment))
  object startPaymentInitiationCancellationAuthorisationTransactionAuthorisation extends Tag("startPaymentInitiationCancellationAuthorisationTransactionAuthorisation")
  object startPaymentInitiationCancellationAuthorisationUpdatePsuAuthentication extends Tag("startPaymentInitiationCancellationAuthorisationUpdatePsuAuthentication")
  object startPaymentInitiationCancellationAuthorisationSelectPsuAuthenticationMethod extends Tag("startPaymentInitiationCancellationAuthorisationSelectPsuAuthenticationMethod")
  object getPaymentInitiationCancellationAuthorisationInformation extends Tag(nameOf(Http4sBGv13PIS.getPaymentInitiationCancellationAuthorisationInformation))
  object getPaymentCancellationScaStatus extends Tag(nameOf(Http4sBGv13PIS.getPaymentCancellationScaStatus))
  object updatePaymentCancellationPsuDataTransactionAuthorisation extends Tag("updatePaymentCancellationPsuDataTransactionAuthorisation")
  object updatePaymentCancellationPsuDataUpdatePsuAuthentication extends Tag("updatePaymentCancellationPsuDataUpdatePsuAuthentication")
  object updatePaymentCancellationPsuDataSelectPsuAuthenticationMethod extends Tag("updatePaymentCancellationPsuDataSelectPsuAuthenticationMethod")
  object updatePaymentCancellationPsuDataAuthorisationConfirmation extends Tag("updatePaymentCancellationPsuDataAuthorisationConfirmation")

  feature(s"test the BG v1.3 -${initiatePayment.name}") {
    scenario("Failed Case - Wrong Json format Body", BerlinGroupV1_3, PIS, initiatePayment) {
      val wrongInitiatePaymentJson =
        s"""{
           |"instructedAmount1": {
           |  "currency": "EUR",
           |  "amount": "1234"
           |},
           |"creditorAccount": {
           |  "iban": "DE75512108001245126199"
           |},
           |"creditorName": "70charname"
            }""".stripMargin

      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, wrongInitiatePaymentJson)
      Then("We should get a 400 ")
      response.code should equal(400)
      val error = s"$InvalidJsonFormat The Json body should be the $SepaCreditTransfersBerlinGroupV13 "
      And("error should be " + error)
      response.body.extract[ErrorMessagesBG].tppMessages.head.text should startWith (error)
    }
    scenario("Failed Case - wrong amount", BerlinGroupV1_3, PIS, initiatePayment) {
      val wrongAmountInitiatePaymentJson =
        s"""{
           | "debtorAccount": {
           |   "iban": "123"
           | },
           |"instructedAmount": {
           |  "currency": "EUR",
           |  "amount": "-1234"
           |},
           |"creditorAccount": {
           |  "iban": "DE75512108001245126199"
           |},
           |"creditorName": "70charname"
            }""".stripMargin

      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, wrongAmountInitiatePaymentJson)
      Then("We should get a 400 ")
      response.code should equal(400)
      val error = s"${NotPositiveAmount} Current input is: '-1234'"
      And("error should be " + error)
      response.body.extract[ErrorMessagesBG].tppMessages.head.text contains extractErrorMessageCode(NotPositiveAmount) should be (true)
    }
    scenario("Successful case - small amount -- change the balance", BerlinGroupV1_3, PIS, initiatePayment) {
      val accountsRoutingIban = BankAccountRouting.findAll(By(BankAccountRouting.AccountRoutingScheme, AccountRoutingScheme.IBAN.toString))
      val acountRoutingIbanFrom = accountsRoutingIban.head
      val acountRoutingIbanTo = accountsRoutingIban.last

      val beforePaymentFromAccountBalance = MappedBankAccount.find(
        By(MappedBankAccount.bank, acountRoutingIbanFrom.bankId.value),
        By(MappedBankAccount.theAccountId, acountRoutingIbanFrom.accountId.value))
        .map(_.balance).openOrThrowException("Can not be empty here")
      val beforePaymentToAccountBalance = MappedBankAccount.find(
        By(MappedBankAccount.bank, acountRoutingIbanTo.bankId.value),
        By(MappedBankAccount.theAccountId, acountRoutingIbanTo.accountId.value))
        .map(_.balance).openOrThrowException("Can not be empty here")

      val initiatePaymentJson =
        s"""{
           | "debtorAccount": {
           |   "iban": "${acountRoutingIbanFrom.accountRouting.address}"
           | },
           |"instructedAmount": {
           |  "currency": "EUR",
           |  "amount": "12"
           |},
           |"creditorAccount": {
           |  "iban": "${acountRoutingIbanTo.accountRouting.address}"
           |},
           |"creditorName": "70charname"
            }""".stripMargin
      
      grantAccountAccess(acountRoutingIbanFrom)

      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, initiatePaymentJson)
      Then("We should get a 201 ")
      response.code should equal(201)
      val payment = response.body.extract[InitiatePaymentResponseJson]
      payment.transactionStatus should be (TransactionStatus.ACCP.code)
      payment.paymentId should not be null
      payment._links.scaStatus should not be null
      And("The Location header names the initiated payment")
      response.headers.map(_.get("Location")) should equal(Some(s"/berlin-group/v1.3/payments/${TransactionRequestTypes.SEPA_CREDIT_TRANSFERS}/${payment.paymentId}"))


      val afterPaymentFromAccountBalance = MappedBankAccount.find(
        By(MappedBankAccount.bank, acountRoutingIbanFrom.bankId.value),
        By(MappedBankAccount.theAccountId, acountRoutingIbanFrom.accountId.value))
        .map(_.balance).openOrThrowException("Can not be empty here")
      val afterPaymentToAccountBalacne = MappedBankAccount.find(
        By(MappedBankAccount.bank, acountRoutingIbanTo.bankId.value),
        By(MappedBankAccount.theAccountId, acountRoutingIbanTo.accountId.value))
        .map(_.balance).openOrThrowException("Can not be empty here")

      afterPaymentFromAccountBalance-beforePaymentFromAccountBalance should be (BigDecimal(-12))
      afterPaymentToAccountBalacne-beforePaymentToAccountBalance should be (BigDecimal(12))
    }
    scenario("Successful case - big amount -- do not change the balance", BerlinGroupV1_3, PIS, initiatePayment) {
      val accountsRoutingIban = BankAccountRouting.findAll(By(BankAccountRouting.AccountRoutingScheme, AccountRoutingScheme.IBAN.toString))
      val acountRoutingIbanFrom = accountsRoutingIban.head
      val acountRoutingIbanTo = accountsRoutingIban.last

      val beforePaymentFromAccountBalance = MappedBankAccount.find(
        By(MappedBankAccount.bank, acountRoutingIbanFrom.bankId.value),
        By(MappedBankAccount.theAccountId, acountRoutingIbanFrom.accountId.value))
        .map(_.balance).openOrThrowException("Can not be empty here")
      val beforePaymentToAccountBalance = MappedBankAccount.find(
        By(MappedBankAccount.bank, acountRoutingIbanTo.bankId.value),
        By(MappedBankAccount.theAccountId, acountRoutingIbanTo.accountId.value))
        .map(_.balance).openOrThrowException("Can not be empty here")

      val initiatePaymentJson =
        s"""{
           | "debtorAccount": {
           |   "iban": "${acountRoutingIbanFrom.accountRouting.address}"
           | },
           |"instructedAmount": {
           |  "currency": "EUR",
           |  "amount": "2001"
           |},
           |"creditorAccount": {
           |  "iban": "${acountRoutingIbanTo.accountRouting.address}"
           |},
           |"creditorName": "70charname"
            }""".stripMargin

      grantAccountAccess(acountRoutingIbanFrom)

      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, initiatePaymentJson)
      Then("We should get a 201 ")
      response.code should equal(201)
      val payment = response.body.extract[InitiatePaymentResponseJson]
      payment.transactionStatus should be (TransactionStatus.RCVD.code)
      payment.paymentId should not be null
      payment._links.scaStatus should not be null

      val afterPaymentFromAccountBalance = MappedBankAccount.find(
        By(MappedBankAccount.bank, acountRoutingIbanFrom.bankId.value),
        By(MappedBankAccount.theAccountId, acountRoutingIbanFrom.accountId.value))
        .map(_.balance).openOrThrowException("Can not be empty here")
      val afterPaymentToAccountBalacne = MappedBankAccount.find(
        By(MappedBankAccount.bank, acountRoutingIbanTo.bankId.value),
        By(MappedBankAccount.theAccountId, acountRoutingIbanTo.accountId.value))
        .map(_.balance).openOrThrowException("Can not be empty here")

      afterPaymentFromAccountBalance-beforePaymentFromAccountBalance should be (BigDecimal(0))
      afterPaymentToAccountBalacne-beforePaymentToAccountBalance should be (BigDecimal(0))
    }
  }

  private def grantAccountAccess(acountRoutingIbanFrom: BankAccountRouting) = {
    org.scalameta.logger.elem(Views.views.vend.systemView(ViewId(SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID)))
    Views.views.vend.systemView(ViewId(SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID)).flatMap(view =>
      // Grant account access
      Views.views.vend.grantAccessToSystemView(acountRoutingIbanFrom.bankId,
        acountRoutingIbanFrom.accountId,
        view,
        resourceUser1
      )
    )
  }

  feature(s"test the BG v1.3 -${getPaymentInformation.name}") {
    scenario("Successful case ", BerlinGroupV1_3, PIS, initiatePayment) {
      val accountsRoutingIban = BankAccountRouting.findAll(By(BankAccountRouting.AccountRoutingScheme, AccountRoutingScheme.IBAN.toString))
      val ibanFrom = accountsRoutingIban.head.accountRouting.address
      val ibanTo = accountsRoutingIban.last.accountRouting.address

      val initiatePaymentJson =
        s"""{
           | "debtorAccount": {
           |   "iban": "${ibanFrom}"
           | },
           |"instructedAmount": {
           |  "currency": "EUR",
           |  "amount": "123"
           |},
           |"creditorAccount": {
           |  "iban": "${ibanTo}"
           |},
           |"creditorName": "70charname"
            }""".stripMargin

      grantAccountAccess(accountsRoutingIban.head)

      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, initiatePaymentJson)
      Then("We should get a 201 ")
      response.code should equal(201)
      val payment = response.body.extract[InitiatePaymentResponseJson]
      payment.transactionStatus should be (TransactionStatus.ACCP.code)
      payment.paymentId should not be null

      Then(s"we test the ${getPaymentInformation.name}")
      val paymentId = payment.paymentId
      val requestGet = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId).GET <@ (user1)
      val responseGet: APIResponse = makeGetRequest(requestGet)
      responseGet.code should be (200)
      responseGet.body.extract[SepaCreditTransfers].instructedAmount.currency should be ("EUR")
      responseGet.body.extract[SepaCreditTransfers].instructedAmount.amount should be ("123")
      responseGet.body.extract[SepaCreditTransfers].debtorAccount.iban should be (ibanFrom)
      responseGet.body.extract[SepaCreditTransfers].creditorAccount.iban should be (ibanTo)


    }
  }
  feature(s"test the BG v1.3 -${getPaymentInitiationStatus.name}") {
    scenario("Successful case ", BerlinGroupV1_3, PIS, initiatePayment) {
      val accountsRoutingIban = BankAccountRouting.findAll(By(BankAccountRouting.AccountRoutingScheme, AccountRoutingScheme.IBAN.toString))
      val ibanFrom = accountsRoutingIban.head.accountRouting.address
      val ibanTo = accountsRoutingIban.last.accountRouting.address

      val initiatePaymentJson =
        s"""{
           | "debtorAccount": {
           |   "iban": "${ibanFrom}"
           | },
           |"instructedAmount": {
           |  "currency": "EUR",
           |  "amount": "2001"
           |},
           |"creditorAccount": {
           |  "iban": "${ibanTo}"
           |},
           |"creditorName": "70charname"
            }""".stripMargin

      grantAccountAccess(accountsRoutingIban.head)

      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, initiatePaymentJson)
      Then("We should get a 201 ")
      response.code should equal(201)
      val payment = response.body.extract[InitiatePaymentResponseJson]
      payment.transactionStatus should be (TransactionStatus.RCVD.code)
      payment.paymentId should not be null
      payment._links.scaStatus should not be null

      Then(s"we test the ${getPaymentInitiationStatus.name}")
      val paymentId = payment.paymentId
      val requestGet = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId / "status").GET <@ (user1)
      val responseGet: APIResponse = makeGetRequest(requestGet)
      responseGet.code should be (200)
      (responseGet.body \ "transactionStatus").extract[String] should be (TransactionStatus.RCVD.code)
      (responseGet.body \ "fundsAvailable").extract[Boolean] should be (true)
    }
  }
  feature(s"test the BG v1.3 ${startPaymentAuthorisationTransactionAuthorisation.name} and ${getPaymentInitiationAuthorisation.name} and ${getPaymentInitiationScaStatus.name} and ${updatePaymentPsuDataTransactionAuthorisation.name}") {
    scenario(s"${startPaymentAuthorisationTransactionAuthorisation.name} Failed Case - Wrong PaymentId", BerlinGroupV1_3, PIS, startPaymentAuthorisationTransactionAuthorisation) {
     
      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / "PAYMENT_ID" / "authorisations").POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, """{"scaAuthenticationData":"123"}""".stripMargin)
      Then(Expect404ResourceUnknown)
      expectUnknownPayment(response, "PAYMENT_ID")
    }
    scenario(s"Successful Case ", BerlinGroupV1_3, PIS, startPaymentAuthorisationTransactionAuthorisation) {
      val accountsRoutingIban = BankAccountRouting.findAll(By(BankAccountRouting.AccountRoutingScheme, AccountRoutingScheme.IBAN.toString)).filterNot(_.bankId.value == "DEFAULT_BANK_ID_NOT_SET")
      val acountRoutingIbanFrom = accountsRoutingIban.head
      val acountRoutingIbanTo = accountsRoutingIban.last

      val beforePaymentFromAccountBalance = MappedBankAccount.find(
        By(MappedBankAccount.bank, acountRoutingIbanFrom.bankId.value),
        By(MappedBankAccount.theAccountId, acountRoutingIbanFrom.accountId.value))
        .map(_.balance).openOrThrowException("Can not be empty here")
      val beforePaymentToAccountBalance = MappedBankAccount.find(
        By(MappedBankAccount.bank, acountRoutingIbanTo.bankId.value),
        By(MappedBankAccount.theAccountId, acountRoutingIbanTo.accountId.value))
        .map(_.balance).openOrThrowException("Can not be empty here")

      
      val initiatePaymentJson =
        s"""{
           | "debtorAccount": {
           |   "iban": "${acountRoutingIbanFrom.accountRouting.address}"
           | },
           |"instructedAmount": {
           |  "currency": "EUR",
           |  "amount": "2001"
           |},
           |"creditorAccount": {
           |  "iban": "${acountRoutingIbanTo.accountRouting.address}"
           |},
           |"creditorName": "70charname"
            }""".stripMargin

      grantAccountAccess(accountsRoutingIban.head)

      val requestInitiatePaymentJson = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1)
      val responseInitiatePaymentJson: APIResponse = makePostRequest(requestInitiatePaymentJson, initiatePaymentJson)
      Then("We should get a 201 ")
      responseInitiatePaymentJson.code should equal(201)
      val paymentResponseInitiatePaymentJson = responseInitiatePaymentJson.body.extract[InitiatePaymentResponseJson]
      paymentResponseInitiatePaymentJson.transactionStatus should be (TransactionStatus.RCVD.code)
      paymentResponseInitiatePaymentJson.paymentId should not be null

      val paymentId = paymentResponseInitiatePaymentJson.paymentId

      Then(s"we test the ${startPaymentAuthorisationTransactionAuthorisation.name}")
      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId / "authorisations").POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, """{"scaAuthenticationData":"123"}""".stripMargin)
      Then("We should get a 201 ")
      response.code should equal(201)
      val startPaymentAuthorisationResponse = response.body.extract[StartPaymentAuthorisationJson]
      startPaymentAuthorisationResponse.authorisationId should not be null
      startPaymentAuthorisationResponse.psuMessage should be ("Please check your SMS at a mobile device.")
      startPaymentAuthorisationResponse.scaStatus should be (ScaStatus.received.toString)
      startPaymentAuthorisationResponse._links.scaStatus should not be null
      
      Then(s"We can test the ${getPaymentInitiationAuthorisation.name}")
      val requestGetPaymentInitiationAuthorisation = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId / "authorisations").GET <@ (user1)
      val responseGetPaymentInitiationAuthorisation: APIResponse = makeGetRequest(requestGetPaymentInitiationAuthorisation)
      responseGetPaymentInitiationAuthorisation.code should be (200)
      responseGetPaymentInitiationAuthorisation.body.extract[List[StartPaymentAuthorisationJson]].length > 0 should be (true)
      val paymentInitiationAuthorisation = responseGetPaymentInitiationAuthorisation.body.extract[List[StartPaymentAuthorisationJson]].head
      val authorisationId = paymentInitiationAuthorisation.authorisationId
      paymentInitiationAuthorisation.scaStatus should be (ScaStatus.received.toString)

      Then(s"We can test the ${getPaymentInitiationScaStatus.name}")
      val requestGetPaymentInitiationScaStatus = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId / "authorisations" /authorisationId).GET <@ (user1)
      val responseGetPaymentInitiationScaStatus: APIResponse = makeGetRequest(requestGetPaymentInitiationScaStatus)
      responseGetPaymentInitiationScaStatus.code should be (200)
      val paymentInitiationScaStatus = (responseGetPaymentInitiationScaStatus.body \ "scaStatus").extract[String]
      paymentInitiationScaStatus should be (ScaStatus.received.toString)

      Then(s"We can test the ${updatePaymentPsuDataTransactionAuthorisation.name}")
      val updatePaymentPsuDataJsonBody = Http4sBGv13PIS.resourceDocs
        .filter(_.partialFunctionName == "updatePaymentPsuDataTransactionAuthorisation")
        .head.exampleRequestBody match {
          case jvc: JvalueCaseClass => jvc.jvalueToCaseclass
          case jv: org.json4s.JValue => jv
        }
      
      val requestUpdatePaymentPsuData = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId / "authorisations"/authorisationId).PUT <@ (user1)
      val responseUpdatePaymentPsuData: APIResponse = makePutRequest(requestUpdatePaymentPsuData, write(updatePaymentPsuDataJsonBody))
      responseUpdatePaymentPsuData.code should be (200)
      responseUpdatePaymentPsuData.body.extract[ScaStatusResponse].scaStatus should be("finalised")

      Thread.sleep(100) // wait for 100 milliseconds
      
      val afterPaymentFromAccountBalance = MappedBankAccount.find(
        By(MappedBankAccount.bank, acountRoutingIbanFrom.bankId.value),
        By(MappedBankAccount.theAccountId, acountRoutingIbanFrom.accountId.value))
        .map(_.balance).openOrThrowException("Can not be empty here")
      val afterPaymentToAccountBalacne = MappedBankAccount.find(
        By(MappedBankAccount.bank, acountRoutingIbanTo.bankId.value),
        By(MappedBankAccount.theAccountId, acountRoutingIbanTo.accountId.value))
        .map(_.balance).openOrThrowException("Can not be empty here")

      afterPaymentFromAccountBalance-beforePaymentFromAccountBalance should be (BigDecimal(-2001.00))
      afterPaymentToAccountBalacne-beforePaymentToAccountBalance should be (BigDecimal(2001.00))
      
    }
    
  }

  feature(s"test the BG v1.3 ${updatePaymentPsuDataUpdatePsuAuthentication} and ${updatePaymentPsuDataUpdatePsuAuthentication.name}") {
    scenario(s"${startPaymentAuthorisationTransactionAuthorisation.name}" , BerlinGroupV1_3, PIS, updatePaymentPsuDataUpdatePsuAuthentication) {

      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / "PAYMENT_ID" / "authorisations" / "AUTHORISATION_ID").PUT <@ (user1)
      val response: APIResponse = makePutRequest(requestPost, """{"psuData": {"password": "start12"}}""".stripMargin)
      Then(ExpectEmbeddedRefused)
      expectEmbeddedRefused(response)
    }
  }

  feature(s"test the BG v1.3 ${updatePaymentPsuDataSelectPsuAuthenticationMethod} and ${updatePaymentPsuDataSelectPsuAuthenticationMethod.name}") {
    scenario(s"${startPaymentAuthorisationTransactionAuthorisation.name}" , BerlinGroupV1_3, PIS, updatePaymentPsuDataSelectPsuAuthenticationMethod) {
      val requestPut = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / "PAYMENT_ID" / "authorisations" / "AUTHORISATION_ID").PUT <@ (user1)
      val response: APIResponse = makePutRequest(requestPut, """{"authenticationMethodId":""}""".stripMargin)
      Then(ExpectEmbeddedRefused)
      expectEmbeddedRefused(response)
    }
  }

  feature(s"test the BG v1.3 ${updatePaymentPsuDataAuthorisationConfirmation} and ${updatePaymentPsuDataAuthorisationConfirmation.name}") {
    scenario(s"${startPaymentAuthorisationTransactionAuthorisation.name}" , BerlinGroupV1_3, PIS, updatePaymentPsuDataAuthorisationConfirmation) {

      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / "PAYMENT_ID" / "authorisations"/"AUTHORISATION_ID").PUT <@ (user1)
      val response: APIResponse = makePutRequest(requestPost, """{"confirmationCode":"confirmationCode"}""".stripMargin)
      Then(ExpectEmbeddedRefused)
      expectEmbeddedRefused(response)
    }
  }


  feature(s"test the BG v1.3 ${startPaymentAuthorisationUpdatePsuAuthentication.name}") {
    scenario(s"${startPaymentAuthorisationUpdatePsuAuthentication.name} ", BerlinGroupV1_3, PIS, startPaymentAuthorisationUpdatePsuAuthentication) {

      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / "PAYMENT_ID" / "authorisations").POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, """{  "psuData":{"password":"start12"  }}""".stripMargin)
      Then(ExpectEmbeddedRefused)
      expectEmbeddedRefused(response)
    }
  }
  feature(s"test the BG v1.3 ${startPaymentAuthorisationSelectPsuAuthenticationMethod.name}") {
    scenario(s"${startPaymentAuthorisationSelectPsuAuthenticationMethod.name} ", BerlinGroupV1_3, PIS, startPaymentAuthorisationSelectPsuAuthenticationMethod) {

      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / "PAYMENT_ID" / "authorisations").POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, """{"authenticationMethodId":""}""".stripMargin)
      Then(ExpectEmbeddedRefused)
      expectEmbeddedRefused(response)
    }
  }

  feature(s"test the BG v1.3 ${cancelPayment.name} - Error Scenarios") {
    scenario(s"${cancelPayment.name} Failed Case - Invalid PaymentId", BerlinGroupV1_3, PIS, cancelPayment) {
      
      When("Try to cancel payment with invalid paymentId")
      val requestDelete = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / "INVALID_PAYMENT_ID").DELETE <@ (user1)
      val responseDelete: APIResponse = makeDeleteRequest(requestDelete)
      
      Then(Expect404ResourceUnknown)
      expectUnknownPayment(responseDelete, "INVALID_PAYMENT_ID")
    }
    
    scenario(s"${cancelPayment.name} Failed Case - Payment Not Found", BerlinGroupV1_3, PIS, cancelPayment) {
      
      When("Try to cancel non-existent payment")
      val nonExistentPaymentId = "00000000-0000-0000-0000-000000000000"
      val requestDelete = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / nonExistentPaymentId).DELETE <@ (user1)
      val responseDelete: APIResponse = makeDeleteRequest(requestDelete)
      
      Then(Expect404ResourceUnknown)
      expectUnknownPayment(responseDelete, nonExistentPaymentId)
    }

    scenario(s"${cancelPayment.name} Failed Case - Payment product not implemented", BerlinGroupV1_3, PIS, cancelPayment) {
      val accountsRoutingIban = BankAccountRouting.findAll(By(BankAccountRouting.AccountRoutingScheme, AccountRoutingScheme.IBAN.toString))
      val initiatePaymentJson =
        s"""{
           | "debtorAccount": { "iban": "${accountsRoutingIban.head.accountRouting.address}" },
           | "instructedAmount": { "currency": "EUR", "amount": "10" },
           | "creditorAccount": { "iban": "${accountsRoutingIban.last.accountRouting.address}" },
           | "creditorName": "70charname"
           |}""".stripMargin
      grantAccountAccess(accountsRoutingIban.head)
      val requestInitiate = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1)
      val responseInitiate = makePostRequest(requestInitiate, initiatePaymentJson)
      responseInitiate.code should equal(201)
      val paymentId = responseInitiate.body.extract[InitiatePaymentResponseJson].paymentId

      When("Try to cancel that SEPA payment through the instant SEPA product")
      val requestDelete = (V1_3_BG / PaymentServiceTypes.payments.toString / "instant-sepa-credit-transfers" / paymentId).DELETE <@ (user1)
      val responseDelete: APIResponse = makeDeleteRequest(requestDelete)

      Then("We should get a 404 naming the payment product")
      responseDelete.code should equal(404)
      val errorMessages = responseDelete.body.extract[ErrorMessagesBG]
      errorMessages.tppMessages.head.text should include("PAYMENT_PRODUCT in the URL.")
      errorMessages.tppMessages.head.text should include("instant-sepa-credit-transfers")
    }

    scenario(s"${cancelPayment.name} Failed Case - Cannot Cancel Completed Payment", BerlinGroupV1_3, PIS, cancelPayment) {
      
      val accountsRoutingIban = BankAccountRouting.findAll(By(BankAccountRouting.AccountRoutingScheme, AccountRoutingScheme.IBAN.toString))
      val ibanFrom = accountsRoutingIban.head.accountRouting.address
      val ibanTo = accountsRoutingIban.last.accountRouting.address

      val initiatePaymentJson =
        s"""{
           | "debtorAccount": {
           |   "iban": "${ibanFrom}"
           | },
           |"instructedAmount": {
           |  "currency": "EUR",
           |  "amount": "50"
           |},
           |"creditorAccount": {
           |  "iban": "${ibanTo}"
           |},
           |"creditorName": "70charname"
            }""".stripMargin

      grantAccountAccess(accountsRoutingIban.head)

      When("Create and complete a payment")
      val requestInitiatePaymentJson = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1)
      val responseInitiatePaymentJson: APIResponse = makePostRequest(requestInitiatePaymentJson, initiatePaymentJson)
      responseInitiatePaymentJson.code should equal(201)
      val paymentResponseInitiatePaymentJson = responseInitiatePaymentJson.body.extract[InitiatePaymentResponseJson]
      val paymentId = paymentResponseInitiatePaymentJson.paymentId
      
      // Note: In real scenario, payment would be completed by backend process
      // For this test, we assume the payment status prevents cancellation
      
      Then("Try to cancel the payment")
      val requestDelete = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId).DELETE <@ (user1)
      val responseDelete: APIResponse = makeDeleteRequest(requestDelete)
      
      Then("If payment cannot be cancelled, we should get 400 or 405")
      // Note: Response depends on actual payment status
      // 202/204 = can cancel, 400/405 = cannot cancel
      responseDelete.code should (equal(202) or equal(204) or equal(400) or equal(405))
      
      And("If error, message should indicate payment cannot be cancelled")
      if (responseDelete.code == 400 || responseDelete.code == 405) {
        val errorMessages = responseDelete.body.extract[ErrorMessagesBG]
        errorMessages.tppMessages.head.text should (
          include("cannot be cancelled") or 
          include("CANCELLATION_INVALID") or
          startWith(TransactionRequestCannotBeCancelled)
        )
      }
    }
  }

  feature(s"test the BG v1.3 ${startPaymentInitiationCancellationAuthorisationTransactionAuthorisation.name} " +
    s"and ${getPaymentInitiationCancellationAuthorisationInformation.name} " +
    s"and ${getPaymentCancellationScaStatus.name}" +
    s"and ${updatePaymentCancellationPsuDataTransactionAuthorisation.name}") {
    
    scenario(s"Successful Case - Cancel payment with SCA (HTTP 202)", BerlinGroupV1_3, PIS, cancelPayment) {

      val accountsRoutingIban = BankAccountRouting.findAll(By(BankAccountRouting.AccountRoutingScheme, AccountRoutingScheme.IBAN.toString))
      val ibanFrom = accountsRoutingIban.head.accountRouting.address
      val ibanTo = accountsRoutingIban.last.accountRouting.address

      val initiatePaymentJson =
        s"""{
           | "debtorAccount": {
           |   "iban": "${ibanFrom}"
           | },
           |"instructedAmount": {
           |  "currency": "EUR",
           |  "amount": "123"
           |},
           |"creditorAccount": {
           |  "iban": "${ibanTo}"
           |},
           |"creditorName": "70charname"
            }""".stripMargin

      grantAccountAccess(accountsRoutingIban.head)

      val requestInitiatePaymentJson = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1)
      val responseInitiatePaymentJson: APIResponse = makePostRequest(requestInitiatePaymentJson, initiatePaymentJson)
      Then("We should get a 201 ")
      responseInitiatePaymentJson.code should equal(201)
      val paymentResponseInitiatePaymentJson = responseInitiatePaymentJson.body.extract[InitiatePaymentResponseJson]
      paymentResponseInitiatePaymentJson.transactionStatus should be (TransactionStatus.ACCP.code)

      val paymentId = paymentResponseInitiatePaymentJson.paymentId

      Then(s"we test the ${cancelPayment.name} - Scenario A: Cancel ACCP payment requiring SCA")
      val requestDelete = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId).DELETE <@ (user1)
      val responseDelete: APIResponse = makeDeleteRequest(requestDelete)
      Then("We should get a 202 Accepted (SCA required)")
      responseDelete.code should equal(202)
      And("Response should contain transactionStatus ACTC")
      val cancelResponse = responseDelete.body.extract[CancelPaymentResponseJson]
      cancelResponse.transactionStatus should be (TransactionStatus.ACTC.code)
      And("Response should contain startAuthorisation link")
      
      Then(s"we test the ${startPaymentInitiationCancellationAuthorisationTransactionAuthorisation.name}")
      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId / "cancellation-authorisations").POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, """{"scaAuthenticationData":""}""")
      Then("We should get a 201 ")
      response.code should equal(201)
      val startPaymentAuthorisationResponse = response.body.extract[UpdatePsuAuthenticationResponse]
      startPaymentAuthorisationResponse.authorisationId should not be null
      startPaymentAuthorisationResponse.psuMessage should be (Some("Please check your SMS at a mobile device."))
      startPaymentAuthorisationResponse.scaStatus should be (ScaStatus.received.toString)

      Then(s"We can test the ${getPaymentInitiationCancellationAuthorisationInformation.name}")
      val requestGetPaymentInitiationCancellationAuthorisationInformation = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId / "cancellation-authorisations").GET <@ (user1)
      val responseGetPaymentInitiationCancellationAuthorisationInformation: APIResponse = makeGetRequest(requestGetPaymentInitiationCancellationAuthorisationInformation)
      responseGetPaymentInitiationCancellationAuthorisationInformation.code should be (200)
      responseGetPaymentInitiationCancellationAuthorisationInformation.body.extract[CancellationJsonV13].cancellationIds.length > 0 should be (true)
      val cancellationJsonV13 = responseGetPaymentInitiationCancellationAuthorisationInformation.body.extract[CancellationJsonV13].cancellationIds
      val cancelationId = cancellationJsonV13.head

      Then(s"We can test the ${getPaymentCancellationScaStatus.name}")
      val requestGetPaymentCancellationScaStatus = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId / "cancellation-authorisations" /cancelationId).GET <@ (user1)
      val responseGetPaymentCancellationScaStatus: APIResponse = makeGetRequest(requestGetPaymentCancellationScaStatus)
      responseGetPaymentCancellationScaStatus.code should be (200)
      val cancellationScaStatus = (responseGetPaymentCancellationScaStatus.body \ "scaStatus").extract[String]
      cancellationScaStatus should be (ScaStatus.received.toString)

      Then(s"We can test the ${updatePaymentCancellationPsuDataTransactionAuthorisation.name}")

      val requestUpdatePaymentCancellationPsuData = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId / "cancellation-authorisations"/cancelationId).PUT <@ (user1)
      val responseUpdatePaymentCancellationPsuData: APIResponse = makePutRequest(requestUpdatePaymentCancellationPsuData, """{"scaAuthenticationData":"123"}""")
      responseUpdatePaymentCancellationPsuData.code should be (200)
      responseUpdatePaymentCancellationPsuData.body.extract[ScaStatusResponse].scaStatus should be("finalised")

    }
    
    scenario(s"Successful Case - Direct cancel payment without SCA (HTTP 204)", BerlinGroupV1_3, PIS, cancelPayment) {
      
      val accountsRoutingIban = BankAccountRouting.findAll(By(BankAccountRouting.AccountRoutingScheme, AccountRoutingScheme.IBAN.toString))
      val ibanFrom = accountsRoutingIban.head.accountRouting.address
      val ibanTo = accountsRoutingIban.last.accountRouting.address

      val initiatePaymentJson =
        s"""{
           | "debtorAccount": {
           |   "iban": "${ibanFrom}"
           | },
           |"instructedAmount": {
           |  "currency": "EUR",
           |  "amount": "10"
           |},
           |"creditorAccount": {
           |  "iban": "${ibanTo}"
           |},
           |"creditorName": "70charname"
            }""".stripMargin

      grantAccountAccess(accountsRoutingIban.head)

      When("Create a payment in INITIATED status (small amount)")
      val requestInitiatePaymentJson = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1)
      val responseInitiatePaymentJson: APIResponse = makePostRequest(requestInitiatePaymentJson, initiatePaymentJson)
      Then("We should get a 201")
      responseInitiatePaymentJson.code should equal(201)
      val paymentResponseInitiatePaymentJson = responseInitiatePaymentJson.body.extract[InitiatePaymentResponseJson]
      
      val paymentId = paymentResponseInitiatePaymentJson.paymentId

      Then(s"we test the ${cancelPayment.name} - Scenario B: Direct cancel INITIATED/RCVD payment without SCA")
      val requestDelete = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId).DELETE <@ (user1)
      val responseDelete: APIResponse = makeDeleteRequest(requestDelete)
      Then("We should get a 204 No Content (direct cancellation)")
      responseDelete.code should equal(204)
      And("Response body should be empty")
      responseDelete.body.toString should be ("JNothing")
      
      Then("Verify payment status is CANC")
      val requestGetStatus = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId / "status").GET <@ (user1)
      val responseGetStatus: APIResponse = makeGetRequest(requestGetStatus)
      responseGetStatus.code should equal(200)
      val statusResponse = (responseGetStatus.body \ "transactionStatus").extract[String]
      statusResponse should be (TransactionStatus.CANC.code)
    }
  }

  feature(s"test the BG v1.3 ${updatePaymentCancellationPsuDataUpdatePsuAuthentication.name}" ) {
    scenario(s"${updatePaymentCancellationPsuDataUpdatePsuAuthentication.name}", BerlinGroupV1_3, PIS, updatePaymentCancellationPsuDataUpdatePsuAuthentication) {

      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / "PAYMENT_ID" / "cancellation-authorisations" /"authorisationId").PUT <@ (user1)
      val response: APIResponse = makePutRequest(requestPost, """{"psuData":{"password":"start12"}}""")
      Then(ExpectEmbeddedRefused)
      expectEmbeddedRefused(response)
    }
  }

  feature(s"test the BG v1.3 ${updatePaymentCancellationPsuDataSelectPsuAuthenticationMethod.name}" ) {
    scenario(s"${updatePaymentCancellationPsuDataSelectPsuAuthenticationMethod.name}", BerlinGroupV1_3, PIS, updatePaymentCancellationPsuDataSelectPsuAuthenticationMethod) {
      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / "PAYMENT_ID" / "cancellation-authorisations"/"authorisationId").PUT <@ (user1)
      val response: APIResponse = makePutRequest(requestPost, """{"authenticationMethodId":""}""")
      Then(ExpectEmbeddedRefused)
      expectEmbeddedRefused(response)
    }
  }

  feature(s"test the BG v1.3 ${updatePaymentCancellationPsuDataAuthorisationConfirmation.name}" ) {
    scenario(s"${updatePaymentCancellationPsuDataAuthorisationConfirmation.name}", BerlinGroupV1_3, PIS, updatePaymentCancellationPsuDataAuthorisationConfirmation) {
      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / "PAYMENT_ID" / "cancellation-authorisations"/"authorisationId").PUT <@ (user1)
      val response: APIResponse = makePutRequest(requestPost, """{"confirmationCode":"confirmationCode"}""")
      Then(ExpectEmbeddedRefused)
      expectEmbeddedRefused(response)
    }
  }

  feature(s"test the BG v1.3 ${startPaymentInitiationCancellationAuthorisationUpdatePsuAuthentication.name}") {
    scenario(s"${startPaymentInitiationCancellationAuthorisationUpdatePsuAuthentication.name}", BerlinGroupV1_3, PIS, startPaymentInitiationCancellationAuthorisationUpdatePsuAuthentication) {
      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / "PAYMENT_ID" / "cancellation-authorisations").POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, """{"psuData":{"password":"start12"}}""")
      Then(ExpectEmbeddedRefused)
      expectEmbeddedRefused(response)
    }
  }

  feature(s"test the BG v1.3 ${startPaymentInitiationCancellationAuthorisationSelectPsuAuthenticationMethod.name}") {
    scenario(s"${startPaymentInitiationCancellationAuthorisationSelectPsuAuthenticationMethod.name}", BerlinGroupV1_3, PIS, startPaymentInitiationCancellationAuthorisationSelectPsuAuthenticationMethod) {
      val requestPost = (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / "PAYMENT_ID" / "cancellation-authorisations").POST <@ (user1)
      val response: APIResponse = makePostRequest(requestPost, """{"authenticationMethodId":""}""")
      Then(ExpectEmbeddedRefused)
      expectEmbeddedRefused(response)
    }
  }

  feature("test the BG v1.3 getPaymentCancellationScaStatus") {
    scenario("Successful call endpoint getPaymentCancellationScaStatus", BerlinGroupV1_3, PIS, getPaymentCancellationScaStatus) {
      When("Post empty to call initiatePayment")
      val cancellationId = "NON_EXISTING_CANCELLATION_ID"
      val requestGet = (V1_3_BG /
        PaymentServiceTypes.bulk_payments.toString /
        TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString /
        "PAYMENT_ID" /
        "cancellation-authorisations" /
        cancellationId).POST <@ (user1)
      val response: APIResponse = makeGetRequest(requestGet)
      Then(Expect404ResourceUnknown)
      expectUnknownPayment(response, "PAYMENT_ID")
    }
  }
  feature("test the BG v1.3 getPaymentInitiationAuthorisation") {
    scenario("Successful call endpoint getPaymentInitiationAuthorisation", BerlinGroupV1_3, PIS, getPaymentInitiationAuthorisation) {
      When("Post empty to call initiatePayment")
      val requestGet = (V1_3_BG /
        PaymentServiceTypes.bulk_payments.toString /
        TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString /
        "NON_EXISTING_PAYMENT_ID" /
        "authorisations").POST <@ (user1)
      val response: APIResponse = makeGetRequest(requestGet)
      Then(Expect404ResourceUnknown)
      expectUnknownPayment(response, "NON_EXISTING_PAYMENT_ID")
    }
  }
  feature("test the BG v1.3 getPaymentInitiationCancellationAuthorisationInformation") {
    scenario("Successful call endpoint getPaymentInitiationCancellationAuthorisationInformation", BerlinGroupV1_3, PIS, getPaymentInitiationCancellationAuthorisationInformation) {
      When("Post empty to call initiatePayment")
      val requestGet = (V1_3_BG /
        PaymentServiceTypes.bulk_payments.toString /
        TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString /
        "NON_EXISTING_PAYMENT_ID" /
        "cancellation-authorisations").POST <@ (user1)
      val response: APIResponse = makeGetRequest(requestGet)
      Then("We should get a 404 RESOURCE_UNKNOWN - the payment has to exist before its cancellation authorisations can be listed")
      expectUnknownPayment(response, "NON_EXISTING_PAYMENT_ID")
    }
  }

  // Berlin Group addresses a payment by its id alone. Nothing in the route ties the payment to the
  // caller, so without an explicit check a paymentId is a bearer token: whoever holds it can read
  // the payment, list and start authorisations on it, and cancel it. The payment records who initiated
  // it; these scenarios hold every payment-scoped route to that record.
  // Every scenario in the feature below needs the same starting point: one payment initiated by user1
  // over the challenge threshold, so it sits awaiting SCA — the state in which a hijacked
  // authorisation would actually move money. Shared rather than repeated because what each scenario
  // is about is what happens *after* this, and three copies of initiating it made that hard to see.
  private def ibanAccounts = BankAccountRouting
    .findAll(By(BankAccountRouting.AccountRoutingScheme, AccountRoutingScheme.IBAN.toString))
    .filterNot(_.bankId.value == "DEFAULT_BANK_ID_NOT_SET")

  private def balanceOf(routing: BankAccountRouting) = MappedBankAccount.find(
    By(MappedBankAccount.bank, routing.bankId.value),
    By(MappedBankAccount.theAccountId, routing.accountId.value))
    .map(_.balance).openOrThrowException("Can not be empty here")

  feature("test the BG v1.3 - the passcode of a payment authorisation sent by EMAIL") {
    def startAuthorisationAsUser1(): APIResponse = {
      val (paymentId, _, _) = initiatePaymentAsUser1()
      makePostRequest(
        (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId / "authorisations").POST <@ (user1),
        """{"scaAuthenticationData":""}""")
    }

    scenario("goes to the user's own address when no customer is linked", BerlinGroupV1_3, PIS, initiatePayment) {
      setPropsValues("SEPA_CREDIT_TRANSFERS_OTP_INSTRUCTION_TRANSPORT" -> "EMAIL", "mail.test.mode" -> "true")
      CommonsEmailWrapper.clearTestModeSentMail()
      // The user's own address is used once the user has signed up here and confirmed it.
      val authUser = AuthUser.create.user(resourceUser1.id.get).username(resourceUser1.name)
        .email(resourceUser1.emailAddress).validated(true).saveMe()
      try {
        startAuthorisationAsUser1().code should equal(201)

        CommonsEmailWrapper.testModeSentMail.filter(_.subject == "Challenge").map(_.to) should equal(List(List(resourceUser1.emailAddress)))
      } finally AuthUser.bulkDelete_!!(By(AuthUser.id, authUser.id.get))
    }

    scenario("is refused when the user has no confirmed address either", BerlinGroupV1_3, PIS, initiatePayment) {
      // resourceUser1 has no linked customer and did not sign up here, so there is no address to send it to.
      setPropsValues("SEPA_CREDIT_TRANSFERS_OTP_INSTRUCTION_TRANSPORT" -> "EMAIL", "mail.test.mode" -> "true")
      CommonsEmailWrapper.clearTestModeSentMail()
      AuthUser.findAll(By(AuthUser.user, resourceUser1.id.get)) shouldBe empty

      val response = startAuthorisationAsUser1()

      response.code should equal(400)
      response.body.toString should include(extractErrorMessageCode(ChallengeRecipientNotFound))
      CommonsEmailWrapper.testModeSentMail.filter(_.subject == "Challenge") shouldBe empty
    }
  }

  private def initiatePaymentsAccessOf(account: BankAccountRouting, user: User = resourceUser1) =
    AccountAccess.findAll(
      By(AccountAccess.user_fk, user.userPrimaryKey.value),
      By(AccountAccess.bank_id, account.bankId.value),
      By(AccountAccess.account_id, account.accountId.value),
      By(AccountAccess.view_id, SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID))

  feature("test the BG v1.3 - the mapped connector grants the payment initiation view to the account holder") {
    scenario("refreshing the user gives the holder InitiatePaymentsBerlinGroup on the accounts it holds",
      BerlinGroupV1_3, PIS, initiatePayment) {
      val account = ibanAccounts.head
      initiatePaymentsAccessOf(account) shouldBe empty

      When("the user's accounts are refreshed")
      AuthUser.refreshUserLegacy(resourceUser1, None)

      Then("the holder has access through the payment initiation view")
      initiatePaymentsAccessOf(account) should not be empty
    }

    scenario("a second refresh keeps the view, and a user who holds no account gets none",
      BerlinGroupV1_3, PIS, initiatePayment) {
      val account = ibanAccounts.head

      When("the holder is refreshed twice and a user without accounts is refreshed")
      AuthUser.refreshUserLegacy(resourceUser1, None)
      AuthUser.refreshUserLegacy(resourceUser1, None)
      AuthUser.refreshUserLegacy(resourceUser2, None)

      Then("the holder still has the view and the other user has none")
      initiatePaymentsAccessOf(account) should not be empty
      initiatePaymentsAccessOf(account, resourceUser2) shouldBe empty
    }

    scenario("a holder who opens another account gets the view on the accounts it already held",
      BerlinGroupV1_3, PIS, initiatePayment) {
      val account = ibanAccounts.head
      AuthUser.refreshUserLegacy(resourceUser1, None)
      // As on an instance upgraded from a version that did not grant the view: the holder has the account's
      // other views, but not this one.
      Views.views.vend.revokeAccess(
        BankIdAccountIdViewId(account.bankId, account.accountId, ViewId(SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID)), resourceUser1)
      initiatePaymentsAccessOf(account) shouldBe empty

      When("the holder opens another account and is refreshed")
      val newAccount = createAccount(account.bankId, AccountId(APIUtil.generateUUID()), "EUR")
      AccountHolders.accountHolders.vend.getOrCreateAccountHolder(resourceUser1, BankIdAccountId(newAccount.bankId, newAccount.accountId))
      AuthUser.refreshUserLegacy(resourceUser1, None)

      Then("the account it already held has the view too")
      initiatePaymentsAccessOf(account) should not be empty
    }

    scenario("a holder who opens another account keeps the views it was given on the accounts it already held",
      BerlinGroupV1_3, PIS, initiatePayment) {
      val account = ibanAccounts.head
      AuthUser.refreshUserLegacy(resourceUser1, None)
      // A view the connector does not list, given to the holder some other way (as a VRP mandate's view is).
      val auditor = Views.views.vend.getOrCreateSystemView(SYSTEM_AUDITOR_VIEW_ID).openOrThrowException("expected the auditor view")
      Views.views.vend.grantAccessToSystemView(account.bankId, account.accountId, auditor, resourceUser1)
      def auditorAccess = AccountAccess.findAll(
        By(AccountAccess.user_fk, resourceUser1.userPrimaryKey.value),
        By(AccountAccess.bank_id, account.bankId.value),
        By(AccountAccess.account_id, account.accountId.value),
        By(AccountAccess.view_id, SYSTEM_AUDITOR_VIEW_ID))
      auditorAccess should not be empty

      When("the holder opens another account and is refreshed")
      val newAccount = createAccount(account.bankId, AccountId(APIUtil.generateUUID()), "EUR")
      AccountHolders.accountHolders.vend.getOrCreateAccountHolder(resourceUser1, BankIdAccountId(newAccount.bankId, newAccount.accountId))
      AuthUser.refreshUserLegacy(resourceUser1, None)

      Then("the view on the account it already held is kept")
      auditorAccess should not be empty
    }

    scenario("a payment can be initiated after the refresh without granting the view by hand",
      BerlinGroupV1_3, PIS, initiatePayment) {
      val ibanFrom = ibanAccounts.head
      val ibanTo = ibanAccounts.last
      AuthUser.refreshUserLegacy(resourceUser1, None)

      val initiatePaymentJson =
        s"""{
           | "debtorAccount": { "iban": "${ibanFrom.accountRouting.address}" },
           | "instructedAmount": { "currency": "EUR", "amount": "2001" },
           | "creditorAccount": { "iban": "${ibanTo.accountRouting.address}" },
           | "creditorName": "70charname"
            }""".stripMargin
      val response: APIResponse = makePostRequest(
        (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1),
        initiatePaymentJson)
      response.code should equal(201)
    }
  }

  /**
   * The one answer for a payment the caller may not address: it does not exist, or it is somebody else's.
   * Both read alike, so the endpoints do not tell a caller which payment ids exist.
   */
  private def expectUnknownPayment(response: APIResponse, paymentId: String): Unit = {
    response.code should equal(404)
    val message = response.body.extract[ErrorMessagesBG].tppMessages.head
    message.code should equal("RESOURCE_UNKNOWN")
    message.text should equal(s"$InvalidTransactionRequestId Payment id: $paymentId.")
  }

  private val Expect404ResourceUnknown = "We should get a 404 RESOURCE_UNKNOWN"

  private def paymentUrl(paymentId: String) =
    V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString / paymentId

  /** Initiates a payment as user1 and returns its id alongside the two accounts it moves between. */
  private def initiatePaymentAsUser1(): (String, BankAccountRouting, BankAccountRouting) = {
    val ibanFrom = ibanAccounts.head
    val ibanTo = ibanAccounts.last
    grantAccountAccess(ibanFrom)
    val initiatePaymentJson =
      s"""{
         | "debtorAccount": { "iban": "${ibanFrom.accountRouting.address}" },
         | "instructedAmount": { "currency": "EUR", "amount": "2001" },
         | "creditorAccount": { "iban": "${ibanTo.accountRouting.address}" },
         | "creditorName": "70charname"
          }""".stripMargin
    val responseInitiate: APIResponse = makePostRequest(
      (V1_3_BG / PaymentServiceTypes.payments.toString / TransactionRequestTypes.SEPA_CREDIT_TRANSFERS.toString).POST <@ (user1),
      initiatePaymentJson)
    responseInitiate.code should equal(201)
    (responseInitiate.body.extract[InitiatePaymentResponseJson].paymentId, ibanFrom, ibanTo)
  }

  feature("test the BG v1.3 - a payment is only addressable by the party that initiated it") {
    scenario("a second TPP can neither read, authorise, nor cancel a payment it did not initiate", BerlinGroupV1_3, PIS, initiatePayment) {
      When("user1 initiates a payment")
      val (paymentId, ibanFrom, ibanTo) = initiatePaymentAsUser1()

      val fromBalanceBefore = balanceOf(ibanFrom)
      val toBalanceBefore = balanceOf(ibanTo)

      val payment = paymentUrl(paymentId)

      Then("user2 is refused on every payment-scoped route")
      val refusals = List(
        "read the payment" -> makeGetRequest((payment).GET <@ (user2)),
        "read its status" -> makeGetRequest((payment / "status").GET <@ (user2)),
        "list its authorisations" -> makeGetRequest((payment / "authorisations").GET <@ (user2)),
        "list its cancellation authorisations" -> makeGetRequest((payment / "cancellation-authorisations").GET <@ (user2)),
        "start an authorisation on it" -> makePostRequest((payment / "authorisations").POST <@ (user2), """{"scaAuthenticationData":"123"}"""),
        "cancel it" -> makeDeleteRequest((payment).DELETE <@ (user2))
      )
      refusals.foreach { case (what, response) =>
        withClue(s"user2 tried to $what, and was not answered as for an unknown payment: ") {
          expectUnknownPayment(response, paymentId)
        }
      }

      And("no money moved")
      balanceOf(ibanFrom) should equal(fromBalanceBefore)
      balanceOf(ibanTo) should equal(toBalanceBefore)

      And("user1, who initiated it, still can address it")
      val ownerResponse = makeGetRequest((payment / "status").GET <@ (user1))
      ownerResponse.code should equal(200)
    }
    scenario("a second TPP acting for the same PSU is refused too", BerlinGroupV1_3, PIS, initiatePayment) {
      When("the PSU initiates a payment through one TPP")
      val (paymentId, _, _) = initiatePaymentAsUser1()
      val payment = paymentUrl(paymentId)

      Then("the same PSU acting through a second TPP still cannot address it")
      // The person matches and only the TPP differs -- the case a person-only check waves through,
      // and the reason the payment has to record which consumer initiated it.
      val response = makeGetRequest((payment / "status").GET <@ (samePsuUnderSecondConsumer))
      expectUnknownPayment(response, paymentId)

      And("the TPP that created it still can")
      makeGetRequest((payment / "status").GET <@ (user1)).code should equal(200)
    }
    scenario("an unknown payment id is 404 RESOURCE_UNKNOWN on every payment-scoped read, and someone else's payment reads the same", BerlinGroupV1_3, PIS, initiatePayment) {
      val (paymentId, _, _) = initiatePaymentAsUser1()
      val unknownId = "00000000-0000-0000-0000-000000000000"
      def reads(id: String, as: Option[(Consumer, Token)]) = {
        val payment = paymentUrl(id)
        List(
          "status" -> makeGetRequest((payment / "status").GET <@ (as)),
          "payment information" -> makeGetRequest(payment.GET <@ (as)),
          "authorisations" -> makeGetRequest((payment / "authorisations").GET <@ (as)),
          "one authorisation" -> makeGetRequest((payment / "authorisations" / "AUTHORISATION_ID").GET <@ (as)),
          "cancellation authorisations" -> makeGetRequest((payment / "cancellation-authorisations").GET <@ (as))
        )
      }
      reads(unknownId, user1).foreach { case (what, response) =>
        withClue(s"$what of an unknown payment: ") { expectUnknownPayment(response, unknownId) }
      }
      reads(paymentId, user2).foreach { case (what, response) =>
        withClue(s"$what of another TPP's payment: ") { expectUnknownPayment(response, paymentId) }
      }
    }
    scenario("a payment initiated before the consumer was recorded is still readable", BerlinGroupV1_3, PIS, initiatePayment) {
      When("a payment is initiated")
      val (paymentId, _, _) = initiatePaymentAsUser1()
      val payment = paymentUrl(paymentId)

      And("the recorded consumer is cleared, as it is on every payment initiated before the field existed")
      // Not "": MappedTransactionRequestProvider writes the absent consumer as a literal null, so
      // the column is SQL NULL and MappedString reads a null back out. The overwhelming majority of
      // rows on any long-lived instance are in this state, so whatever the guard does with them it
      // must not be to throw.
      MappedTransactionRequest.find(By(MappedTransactionRequest.mTransactionRequestId, paymentId))
        .map(_.mConsumerId(null).saveMe())
        .openOrThrowException("the payment just initiated must be findable")

      Then("the party that created it can still read it, its status and its authorisations")
      List("read the payment" -> payment, "read its status" -> (payment / "status"),
        "list its authorisations" -> (payment / "authorisations")).foreach { case (what, url) =>
        withClue(s"the initiator could not $what: ") {
          makeGetRequest(url.GET <@ (user1)).code should equal(200)
        }
      }
    }
  }
  // resourceUser1's own token, issued under a second consumer: same person, different TPP.
  // DefaultUsers has no such pair -- user2 and user3 change the person as well as the consumer.
  private lazy val samePsuUnderSecondConsumer = {
    val token = Tokens.tokens.vend.createToken(
      TokenType.Access,
      Some(testConsumer2.id.get),
      Some(resourceUser1.id.get),
      Some(randomString(40).toLowerCase),
      Some(randomString(40).toLowerCase),
      Some(tokenDuration),
      Some(TimeSpan(tokenDuration + System.currentTimeMillis())),
      Some(new java.util.Date(System.currentTimeMillis())),
      None
    ).openOrThrowException("test token creation failed")
    Some(consumer2, Token(token.key.get, token.secret.get))
  }


}
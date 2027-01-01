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
Osloerstrasse 16/17
Berlin 13359, Germany

This product includes software developed at
TESOBE (http://www.tesobe.com/)
  */
package code.api.v6_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.Constant
import code.api.util.APIUtil.OAuth._
import code.api.v4_0_0.TransactionRequestWithChargeJSON400
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import code.bankconnectors.LocalMappedConnector
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.AmountOfMoneyJsonV121
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._

/**
  * This suite checks when an ETH_SEND_TRANSACTION request is asked for a challenge. OBP has no exchange
  * rate for ETH, so the threshold set in EUR cannot be converted. Every such payment then gets a
  * challenge, unless the operator has set a threshold in ETH.
  */
class EthSendTransactionRequestTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object CreateTransactionRequestEthereumSendTransaction extends Tag(nameOf(Implementations6_0_0.createTransactionRequestEthereumeSendTransaction))

  private val toAddress = "0x" + "ab" * 20

  private def createEthSendTransactionRequest(amount: String) = {
    setPropsValues("transactionRequests_enabled" -> "true")
    setPropsValues("transactionRequests_supported_types" -> "ETH_SEND_TRANSACTION")
    // The test user has no phone number or e-mail address, so the challenge is not sent anywhere.
    setPropsValues("ETH_SEND_TRANSACTION_OTP_INSTRUCTION_TRANSPORT" -> "DUMMY")
    val request = (v6_0_0_Request / "banks" / testBankId1.value / "accounts" / testAccountId1.value /
      Constant.SYSTEM_OWNER_VIEW_ID / "transaction-request-types" / "ETH_SEND_TRANSACTION" / "transaction-requests").POST <@ (user1)
    makePostRequest(request, write(TransactionRequestBodyEthereumJsonV600(
      to = toAddress,
      value = AmountOfMoneyJsonV121("ETH", amount),
      description = "large ETH payment"
    )))
  }

  private def challengeThresholdInEth(): String = {
    val (threshold, _) = Await.result(
      LocalMappedConnector.getChallengeThreshold(testBankId1.value, testAccountId1.value, Constant.SYSTEM_OWNER_VIEW_ID,
        "ETH_SEND_TRANSACTION", "ETH", resourceUser1.userId, resourceUser1.name, None),
      10.seconds
    )
    threshold.map(_.amount).openOrThrowException("The connector gave no challenge threshold for ETH")
  }

  Feature("Challenge threshold of an ETH_SEND_TRANSACTION transaction request - v6.0.0") {

    Scenario("A payment of 5,000 ETH gets a challenge", CreateTransactionRequestEthereumSendTransaction, VersionOfApi) {
      When("We create an ETH_SEND_TRANSACTION transaction request for 5,000 ETH")
      val response = createEthSendTransactionRequest("5000")
      Then("We should get a 201")
      withClue(s"The response was ${response.body}:") { response.code should equal(201) }
      val transactionRequest = response.body.extractAs[TransactionRequestWithChargeJSON400]
      And("The transaction request waits for a challenge and no transaction is booked")
      transactionRequest.status should equal("INITIATED")
      transactionRequest.challenges should not be empty
      transactionRequest.transaction_ids.filter(_.nonEmpty) should be(empty)
    }

    Scenario("The threshold is zero without an exchange rate, and the operator can set one in ETH", CreateTransactionRequestEthereumSendTransaction, VersionOfApi) {
      When("No threshold is set in ETH")
      Then("The threshold is zero, so every amount gets a challenge")
      BigDecimal(challengeThresholdInEth()) should equal(BigDecimal(0))

      When("The operator sets a threshold of 2 ETH")
      setPropsValues("transactionRequests_challenge_threshold_ETH_SEND_TRANSACTION_IN_ETH" -> "2")
      Then("The threshold is 2 ETH")
      BigDecimal(challengeThresholdInEth()) should equal(BigDecimal(2))
    }
  }
}

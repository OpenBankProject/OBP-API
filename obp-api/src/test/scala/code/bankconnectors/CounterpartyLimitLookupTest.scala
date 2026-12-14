package code.bankconnectors

import code.api.util.APIUtil.OBPReturnType
import code.api.util.CallContext
import code.api.util.ErrorMessages.{CounterpartyLimitValidationError, InvalidConnectorResponse, NotImplemented}
import code.model.BankAccountX
import code.setup.{DefaultUsers, ServerSetupWithTestData}
import com.openbankproject.commons.model.{AccountId, AmountOfMoneyJsonV121, BankAccount, CounterpartyLimitTrait, ViewId}
import net.liftweb.common.{Box, Empty, Failure}
import net.liftweb.util.Helpers.randomString
import org.scalatest.Tag

import scala.concurrent.duration._
import scala.concurrent.{Await, Future}
import scala.util.Try

/**
 * A payment to a counterparty is checked against the limit the view sets for that counterparty.
 * When the limit cannot be read, the payment is refused: a lookup that failed is not the same as
 * a counterparty with no limit.
 */
class CounterpartyLimitLookupTest extends ServerSetupWithTestData with DefaultUsers {

  object CounterpartyLimitLookup extends Tag("CounterpartyLimitLookup")

  private def newAccount(): BankAccount = {
    val bank = createBank("bank." + randomString(8).toLowerCase)
    val accountId = AccountId("acc-" + randomString(8).toLowerCase)
    createAccountRelevantResource(Some(resourceUser1), bank.bankId, accountId, "EUR")
    BankAccountX(bank.bankId, accountId).openOrThrowException("test account")
  }

  /** A connector whose getCounterpartyLimit answers with `answer`. */
  private def connectorAnswering(answer: Box[CounterpartyLimitTrait]): Connector = new Connector {
    override def getCounterpartyLimit(bankId: String, accountId: String, viewId: String, counterpartyId: String,
                                      callContext: Option[CallContext]): OBPReturnType[Box[CounterpartyLimitTrait]] =
      Future.successful((answer, callContext))
  }

  /** Check a payment of 1,000,000 EUR with the given connector answer. */
  private def check(answer: Box[CounterpartyLimitTrait]): Try[Boolean] = {
    val fromAccount = newAccount()
    Connector.connector.doWith(connectorAnswering(answer)) {
      Try(Await.result(LocalMappedConnectorInternal.checkCounterpartyLimit(
        fromAccount, ViewId("owner"), "counterparty-" + randomString(8), AmountOfMoneyJsonV121("EUR", "1000000"), None),
        30.seconds))
    }
  }

  Feature("Reading the counterparty limit of a payment") {

    Scenario("The payment is refused when the limit cannot be read", CounterpartyLimitLookup) {
      val result = check(Failure("The adapter did not answer"))
      result.isFailure shouldBe true
      And("it is reported as a connector problem, not as a payment over its limit")
      result.failed.get.getMessage should include(InvalidConnectorResponse)
      result.failed.get.getMessage should not include CounterpartyLimitValidationError
      And("the connector's own failure text is not passed on to the caller")
      result.failed.get.getMessage should not include "The adapter did not answer"
      And("it is answered as a server error, not as a fault in the request")
      result.failed.get.getMessage should include("\"failCode\":500")
    }

    Scenario("The payment is allowed when no limit is set for the counterparty", CounterpartyLimitLookup) {
      check(Empty) shouldBe scala.util.Success(true)
    }

    Scenario("The payment is allowed when the connector does not implement counterparty limits", CounterpartyLimitLookup) {
      // Such a connector cannot create a limit either, so no limit can exist.
      check(Failure(NotImplemented + "getCounterpartyLimit")) shouldBe scala.util.Success(true)
    }
  }
}

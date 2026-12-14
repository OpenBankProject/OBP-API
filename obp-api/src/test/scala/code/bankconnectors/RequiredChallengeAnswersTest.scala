package code.bankconnectors

import code.api.util.APIUtil.OBPReturnType
import code.api.util.CallContext
import code.api.util.ErrorMessages.{InvalidConnectorResponse, NotImplemented}
import code.setup.ServerSetup
import com.openbankproject.commons.model.enums.AccountAttributeType
import com.openbankproject.commons.model.{AccountAttribute, AccountAttributeCommons, AccountId, BankId, ProductCode, TransactionRequestId}
import code.api.APIFailureNewStyle
import net.liftweb.common.{Box, Empty, Failure, Full, ParamFailure}
import org.scalatest.Tag

import scala.concurrent.duration._
import scala.concurrent.{Await, Future}
import scala.util.Try

/**
 * How many people have to answer a payment's challenge is read from the account attribute
 * REQUIRED_CHALLENGE_ANSWERS. When that attribute cannot be read, the payment does not go ahead
 * on a single answer.
 */
class RequiredChallengeAnswersTest extends ServerSetup {

  object RequiredChallengeAnswers extends Tag("RequiredChallengeAnswers")

  private val bankId = BankId("bank-x")
  private val accountId = AccountId("account-x")

  private def attribute(name: String, value: String): AccountAttribute =
    AccountAttributeCommons(bankId, accountId, ProductCode("product"), "attribute-id", name, AccountAttributeType.INTEGER, value)

  /** A connector whose getAccountAttributesByAccount answers with `answer`. */
  private def connectorAnswering(answer: Box[List[AccountAttribute]]): Connector = new Connector {
    override def getAccountAttributesByAccount(bankId: BankId, accountId: AccountId,
                                               callContext: Option[CallContext]): OBPReturnType[Box[List[AccountAttribute]]] =
      Future.successful((answer, callContext))
  }

  /** The status a Failure carries, when it carries one. */
  private def failCodeOf(result: Box[Int]): Option[Int] = result match {
    case ParamFailure(_, _, _, failure: APIFailureNewStyle) => Some(failure.failCode)
    case _ => None
  }

  Feature("Reading the number of answers a payment's challenge needs") {

    Scenario("the error says which request it belongs to", RequiredChallengeAnswers) {
      val callContext = CallContext(url = "/obp/v5.1.0/required-challenge-answers-test")
      val result = Connector.connector.doWith(connectorAnswering(Failure("The adapter did not answer"))) {
        Try(Await.result(LocalMappedConnector.allChallengesSuccessfullyAnswered(
          bankId, accountId, TransactionRequestId("transaction-request-x"), Some(callContext)), 30.seconds))
      }
      result.failed.get.getMessage should include("/obp/v5.1.0/required-challenge-answers-test")
    }


    Scenario("the account's attribute decides", RequiredChallengeAnswers) {
      LocalMappedConnector.requiredChallengeAnswersOf(Full(List(attribute("REQUIRED_CHALLENGE_ANSWERS", "3")))) shouldBe Full(3)
    }

    Scenario("one answer when the account does not set the attribute", RequiredChallengeAnswers) {
      LocalMappedConnector.requiredChallengeAnswersOf(Full(List(attribute("OTHER", "3")))) shouldBe Full(1)
      LocalMappedConnector.requiredChallengeAnswersOf(Full(Nil)) shouldBe Full(1)
      LocalMappedConnector.requiredChallengeAnswersOf(Empty) shouldBe Full(1)
    }

    Scenario("one answer when the connector does not implement account attributes", RequiredChallengeAnswers) {
      LocalMappedConnector.requiredChallengeAnswersOf(Failure(NotImplemented + "getAccountAttributesByAccount")) shouldBe Full(1)
    }

    Scenario("a Failure without a message is a failed lookup too") {
      // tryo makes such a Failure from an exception that has no message.
      LocalMappedConnector.requiredChallengeAnswersOf(Failure(null)) shouldBe a[Failure]
    }

    Scenario("no number when the attributes cannot be read", RequiredChallengeAnswers) {
      val result = LocalMappedConnector.requiredChallengeAnswersOf(Failure("The adapter did not answer"))
      result shouldBe a[Failure]
      result.asInstanceOf[Failure].msg should include(InvalidConnectorResponse)
      // The connector's own failure text is logged, not passed on to the caller.
      result.asInstanceOf[Failure].msg should not include "The adapter did not answer"
      // A read that failed is the server's problem, not the caller's.
      failCodeOf(result) shouldBe Some(500)
    }

    Scenario("no number when the attribute is not a number", RequiredChallengeAnswers) {
      val result = LocalMappedConnector.requiredChallengeAnswersOf(Full(List(attribute("REQUIRED_CHALLENGE_ANSWERS", "two"))))
      result shouldBe a[Failure]
      failCodeOf(result) shouldBe Some(400)
    }

    Scenario("no number when the attribute is below one", RequiredChallengeAnswers) {
      // Zero would let a payment through with no answer at all.
      LocalMappedConnector.requiredChallengeAnswersOf(Full(List(attribute("REQUIRED_CHALLENGE_ANSWERS", "0")))) shouldBe a[Failure]
      LocalMappedConnector.requiredChallengeAnswersOf(Full(List(attribute("REQUIRED_CHALLENGE_ANSWERS", "-2")))) shouldBe a[Failure]
    }

    Scenario("a payment's challenges do not count as answered when the attributes cannot be read", RequiredChallengeAnswers) {
      val result = Connector.connector.doWith(connectorAnswering(Failure("The adapter did not answer"))) {
        Try(Await.result(LocalMappedConnector.allChallengesSuccessfullyAnswered(
          bankId, accountId, TransactionRequestId("transaction-request-x"), None), 30.seconds))
      }
      result.isFailure shouldBe true
      result.failed.get.getMessage should include("REQUIRED_CHALLENGE_ANSWERS could not be read")
      result.failed.get.getMessage should not include "The adapter did not answer"
      result.failed.get.getMessage should include("\"failCode\":500")
    }
  }
}

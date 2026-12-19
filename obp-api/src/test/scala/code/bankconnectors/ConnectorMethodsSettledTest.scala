package code.bankconnectors

import com.openbankproject.commons.util.ScalaSource
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/** A connector class whose ScalaSource answer nothing else in the test run asks for. */
abstract class SettleProbeConnector extends Connector {
  def probeMethod(value: Int): Int = value
}

/**
 * The methods a connector can be called with are kept only once every class they are worked out from has a
 * settled ScalaSource answer, so a failed read of one of those classes is not kept for the life of the process.
 * No server, no database.
 */
class ConnectorMethodsSettledTest extends AnyFlatSpec with Matchers {

  "ConnectorMethods.isSettledFor" should "be false until the connector's own classes have been read" in {
    ConnectorMethods.declaredByConnector
    ScalaSource.isSettled(classOf[Connector]) shouldBe true
    ScalaSource.isSettled(classOf[SettleProbeConnector]) shouldBe false
    ConnectorMethods.isSettledFor(classOf[SettleProbeConnector]) shouldBe false
  }

  it should "be true once overriddenIn has read every class it works from" in {
    ConnectorMethods.overriddenIn(classOf[SettleProbeConnector])
    ConnectorMethods.isSettledFor(classOf[SettleProbeConnector]) shouldBe true
  }
}

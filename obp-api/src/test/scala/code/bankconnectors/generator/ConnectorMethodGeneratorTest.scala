package code.bankconnectors.generator

import org.apache.commons.io.FileUtils
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

import java.io.File

/**
 * Checks, by reading the source files as text, that the generated message docs live once in
 * CommonConnectorMessageDocs and not again in each connector: no server, no database.
 */
class ConnectorMethodGeneratorTest extends AnyFeatureSpec with Matchers {

  private val start = "//---------------- dynamic start -------------------please don't modify this line"
  private val end   = "//---------------- dynamic end ---------------------please don't modify this line"

  // The obp-api folder, found the same way ConnectorBuilderUtil finds it
  private val moduleDir = new File(getClass.getResource("").toURI.toString.replaceFirst("target/.*", "").replace("file:", ""))

  private def dynamicRegion(path: String): String = {
    val source = FileUtils.readFileToString(new File(moduleDir, path), "utf-8")
    source.indexOf(start) should be >= 0
    source.indexOf(end) should be > source.indexOf(start)
    source.substring(source.indexOf(start), source.indexOf(end))
  }

  Feature("The connector generator writes the message docs once") {

    // The generator itself is not run here: its examples read web UI props from the database
    Scenario("No generated connector defines a MessageDoc inside its dynamic region") {
      val connectors = List(
        "src/main/scala/code/bankconnectors/rest/RestConnector_vMar2019.scala",
        "src/main/scala/code/bankconnectors/storedprocedure/StoredProcedureConnector_vDec2019.scala",
        "src/main/scala/code/bankconnectors/rabbitmq/RabbitMQConnector_vOct2024.scala",
        "src/main/scala/code/bankconnectors/grpc/GrpcConnector_vFeb2026.scala"
      )
      connectors.filter(dynamicRegion(_).contains("= MessageDoc(")) should equal(Nil)
    }

    Scenario("CommonConnectorMessageDocs has a dynamic region holding the shared docs") {
      val sharedDocs = "src/main/scala/code/bankconnectors/generator/CommonConnectorMessageDocs.scala"
      dynamicRegion(sharedDocs) should include("def getBankDoc = MessageDoc(")
    }
  }
}

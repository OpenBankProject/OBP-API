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

package code.bankconnectors.storedprocedure

import code.api.util.{APIUtil, CustomJsonFormats}
import code.api.util.ErrorMessages.{AdapterFunctionNotImplemented, AdapterUnknownError}
import code.model.dataAccess.internalMapping.MappedAccountIdMappingProvider
import code.setup.{PropsReset, ServerSetup}
import com.openbankproject.commons.dto.InBoundTrait
import com.openbankproject.commons.model._
import com.openbankproject.commons.util.JsonAliases
import net.liftweb.common.{Failure, Full}
import net.liftweb.util.StringHelpers
import org.json4s.native.Serialization.write

import java.sql.{Connection, DriverManager}
import scala.concurrent.duration._
import scala.concurrent.{Await, Future}

/**
 * The stored procedure connector against a real SQL Server, with procedures written the way an adapter writes
 * them: T-SQL that reads @outbound_json and answers in @inbound_json. The names in that T-SQL are the message
 * contract, so renaming a field of a message used here fails the test.
 *
 * Runs where the stored_procedure_connector.* props name a SQL Server, and is cancelled elsewhere. With
 * OBP_TEST_SQLSERVER_REQUIRED=true, which CI sets, it fails instead. To run it on your machine, start a SQL Server
 * with a database to spare and set OBP_STORED_PROCEDURE_CONNECTOR_DRIVER, _URL, _USER and _PASSWORD.
 */
class StoredProcedureConnectorSqlServerTest extends ServerSetup with PropsReset {

  private val connector = StoredProcedureConnector_vDec2019

  private def prop(name: String) = APIUtil.getPropsValue(s"stored_procedure_connector.$name").openOr("")
  private val hasSqlServer = prop("url").startsWith("jdbc:sqlserver:")

  private def withSqlServer(test: Connection => Any): Unit =
    if (!hasSqlServer) {
      if (sys.env.get("OBP_TEST_SQLSERVER_REQUIRED").contains("true"))
        fail("OBP_TEST_SQLSERVER_REQUIRED=true but stored_procedure_connector.url names no SQL Server")
      else cancel("stored_procedure_connector.url names no SQL Server")
    } else {
      Class.forName(prop("driver"))
      val connection = DriverManager.getConnection(prop("url"), prop("user"), prop("password"))
      try test(connection) finally connection.close()
    }

  private def execute(connection: Connection, sql: String): Unit = {
    val statement = connection.createStatement()
    try statement.execute(sql) finally statement.close()
  }

  private def createProcedure(connection: Connection, name: String, body: String): Unit =
    execute(connection,
      s"""CREATE OR ALTER PROCEDURE $name @outbound_json NVARCHAR(MAX), @inbound_json NVARCHAR(MAX) OUT AS
         |BEGIN
         |  SET NOCOUNT ON;
         |  DECLARE @correlation_id NVARCHAR(100) = JSON_VALUE(@outbound_json, '$$.outboundAdapterCallContext.correlationId');
         |  DECLARE @bank_id NVARCHAR(100) = JSON_VALUE(@outbound_json, '$$.bankId.value');
         |$body
         |END""".stripMargin)

  // answers with @data, an object or a list
  private val answerData =
    """  SET @inbound_json = (SELECT
      |    JSON_QUERY((SELECT @correlation_id AS correlationId FOR JSON PATH, WITHOUT_ARRAY_WRAPPER)) AS inboundAdapterCallContext,
      |    JSON_QUERY(N'{"errorCode": "", "backendMessages": []}') AS status,
      |    JSON_QUERY(@data) AS data
      |    FOR JSON PATH, WITHOUT_ARRAY_WRAPPER);""".stripMargin

  // as the connector writes a message
  private def asJson(message: Any): String = write(message.asInstanceOf[AnyRef])(CustomJsonFormats.nullTolerateFormats)

  private def await[T](call: Future[T]): T = Await.result(call, 60.seconds)

  private val bankId = BankId("bank-1")

  Feature("The stored procedure connector on SQL Server") {

    Scenario("a read that answers with an object") {
      withSqlServer { connection =>
        createProcedure(connection, "obp_get_bank",
          s"""  DECLARE @data NVARCHAR(MAX) = (SELECT @bank_id AS [bankId.value], N'One' AS shortName, N'Bank Žürich' AS fullName,
             |    N'' AS logoUrl, N'https://example.com' AS websiteUrl, N'BIC' AS bankRoutingScheme, N'ONEXXX' AS bankRoutingAddress
             |    FOR JSON PATH, WITHOUT_ARRAY_WRAPPER);
             |$answerData""".stripMargin)

        val (bank, _) = await(connector.getBank(bankId, None)).openOrThrowException("the bank")
        bank.bankId should equal(bankId)
        bank.shortName should equal("One")
        bank.fullName should equal("Bank Žürich")
        bank.websiteUrl should equal("https://example.com")
        bank.bankRoutingScheme should equal("BIC")
        bank.bankRoutingAddress should equal("ONEXXX")
      }
    }

    Scenario("a read that answers with a list, longer than an NVARCHAR(4000)") {
      withSqlServer { connection =>
        createProcedure(connection, "obp_get_banks",
          s"""  DECLARE @data NVARCHAR(MAX) = (SELECT TOP 200 CONCAT('bank-', ROW_NUMBER() OVER (ORDER BY object_id)) AS [bankId.value],
             |    N'short' AS shortName, N'full' AS fullName, N'' AS logoUrl, N'' AS websiteUrl,
             |    N'BIC' AS bankRoutingScheme, N'ONEXXX' AS bankRoutingAddress
             |    FROM sys.all_objects FOR JSON PATH);
             |$answerData""".stripMargin)

        val (banks, _) = await(connector.getBanks(None)).openOrThrowException("the banks")
        banks.map(_.bankId.value) should equal((1 to 200).map(i => s"bank-$i"))
        banks.map(_.shortName).distinct should equal(List("short"))
      }
    }

    Scenario("a write") {
      withSqlServer { connection =>
        execute(connection, "DROP TABLE IF EXISTS connector_test_label")
        execute(connection, "CREATE TABLE connector_test_label (bank_id NVARCHAR(100), account_id NVARCHAR(100), label NVARCHAR(100))")
        createProcedure(connection, "obp_update_account_label",
          """  INSERT INTO connector_test_label VALUES
            |    (@bank_id, JSON_VALUE(@outbound_json, '$.accountId.value'), JSON_VALUE(@outbound_json, '$.label'));
            |  SET @inbound_json = (SELECT @correlation_id AS [inboundAdapterCallContext.correlationId], N'' AS [status.errorCode],
            |    JSON_QUERY(N'[]') AS [status.backendMessages], CAST(1 AS BIT) AS data FOR JSON PATH, WITHOUT_ARRAY_WRAPPER);""".stripMargin)

        val accountId = MappedAccountIdMappingProvider.getOrCreateAccountId("core-account-1").openOrThrowException("an account id")
        def accountsWritten(): List[String] = {
          execute(connection, "DELETE FROM connector_test_label")
          await(connector.updateAccountLabel(bankId, accountId, "Ferien Ž", None))._1 should equal(Full(true))
          val rows = connection.createStatement().executeQuery("SELECT bank_id, account_id, label FROM connector_test_label")
          val written = Iterator.continually(rows).takeWhile(_.next())
            .map(row => (row.getString("bank_id"), row.getString("account_id"), row.getString("label"))).toList
          written.map(row => (row._1, row._3)) should equal(List(("bank-1", "Ferien Ž")))
          written.map(_._2)
        }
        accountsWritten() should equal(List(accountId.value))

        And("with implicitly_convert_ids the procedure gets the account number the bank knows")
        setPropsValues("implicitly_convert_ids" -> "true")
        accountsWritten() should equal(List("core-account-1"))
      }
    }

    Scenario("a business error, which the procedure reports in its status") {
      withSqlServer { connection =>
        createProcedure(connection, "obp_get_bank",
          """  SET @inbound_json = N'{"inboundAdapterCallContext": {"correlationId": ""},
            |    "status": {"errorCode": "404", "backendMessages": [{"source": "core", "status": "refused", "errorCode": "B-7", "text": "Unknown bank"}]},
            |    "data": null}';""".stripMargin)

        await(connector.getBank(bankId, None)) match {
          case failure: Failure =>
            failure.msg should include("CoreBank - Status.errorCode: 404")
            failure.msg should include("Unknown bank")
          case other => fail(s"expected a failure, got $other")
        }
      }
    }

    Scenario("a SQL error, and a procedure that does not exist") {
      withSqlServer { connection =>
        def expectError(message: String): Unit = await(connector.getBank(bankId, None)) match {
          case failure: Failure => failure.msg should include(message)
          case other => fail(s"expected a failure, got $other")
        }
        createProcedure(connection, "obp_get_bank", "  THROW 50001, N'no login-mapping exists', 1;")
        expectError(AdapterUnknownError)
        execute(connection, "DROP PROCEDURE obp_get_bank")
        expectError(AdapterFunctionNotImplemented)
      }
    }

    Scenario("every message: the example of the message docs is sent, and read back unchanged") {
      withSqlServer { connection =>
        execute(connection, "DROP TABLE IF EXISTS connector_test_answer")
        execute(connection, "CREATE TABLE connector_test_answer (name NVARCHAR(200) PRIMARY KEY, answer NVARCHAR(MAX))")
        // the example of a dynamic entity is a class made for the docs, not the message
        val docs = connector.messageDocs.toList.filterNot(_.exampleInboundMessage.getClass.getSimpleName.endsWith("Doc"))
        docs.size should be > 100

        val problems = docs.flatMap { doc =>
          val name = StringHelpers.snakify(doc.process.replace("obp.", "obp_"))
          val example = asJson(doc.exampleInboundMessage)
          val insert = connection.prepareStatement("INSERT INTO connector_test_answer VALUES (?, ?)")
          insert.setNString(1, name)
          insert.setNString(2, example)
          insert.executeUpdate()
          insert.close()
          createProcedure(connection, name, s"  SELECT @inbound_json = answer FROM connector_test_answer WHERE name = '$name';")

          val inBound = Manifest.classType[InBoundTrait[_]](doc.exampleInboundMessage.getClass)
          val answer = StoredProcedureUtils.callProcedure(name, doc.exampleOutboundMessage.asInstanceOf[TopicTrait])(inBound)
          execute(connection, s"DROP PROCEDURE $name")
          answer match {
            case Full(read) if JsonAliases.parse(asJson(read)) == JsonAliases.parse(example) => None
            case Full(read) => Some(s"$name was read as ${asJson(read)} from $example")
            case other => Some(s"$name: $other")
          }
        }
        problems should equal(Nil)
      }
    }
  }
}

package code.bankconnectors.storedprocedure

import code.api.util.ErrorMessages.{AdapterFunctionNotImplemented, AdapterTimeOurError}
import org.h2.tools.SimpleResultSet
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

import java.sql.{Connection, DriverManager}
import scala.concurrent.duration._
import scala.concurrent.{Await, Future}
import scala.concurrent.ExecutionContext.Implicits.global

/** A procedure for H2 that runs a query long enough to need cancelling. */
object SlowProcedureForTest {
  // H2 reads out parameters from the columns of the result, so it returns two columns
  def slow(conn: Connection, in: String, out: String): java.sql.ResultSet = {
    val result = new SimpleResultSet()
    result.addColumn("IN_JSON", java.sql.Types.VARCHAR, 0, 0)
    result.addColumn("OUT_JSON", java.sql.Types.VARCHAR, 0, 0)
    // H2 calls this once without running it, only to learn the columns
    if (conn.getMetaData.getURL != "jdbc:columnlist:connection") {
      val rs = conn.createStatement().executeQuery(
        "SELECT SUM(MOD(X, 7)) FROM SYSTEM_RANGE(1, 90000000000)")
      rs.next()
      result.addRow(in, rs.getString(1))
    }
    result
  }
}

/**
 * Checks that the stored procedure connector gives up on a procedure at its time limit, so the
 * procedure does not keep its database connection: an in-memory H2 database, no server.
 */
class StoredProcedureTimeoutTest extends AnyFeatureSpec with Matchers {

  Feature("The stored procedure connector puts a time limit on each call") {

    Scenario("A procedure that runs past the limit is cancelled and reported as an adapter timeout") {
      val conn = DriverManager.getConnection("jdbc:h2:mem:sp_timeout_test")
      try {
        conn.createStatement().execute(
          "CREATE ALIAS SLOW_PROC FOR 'code.bankconnectors.storedprocedure.SlowProcedureForTest.slow'")
        val startedAt = System.currentTimeMillis()
        // without a limit the query runs for minutes, so the wait below fails instead of hanging
        val outcome = Future(scala.util.Try(StoredProcedureUtils.callOnConnection(conn, "SLOW_PROC", "{}", 1)))
        val result = Await.result(outcome, 30.seconds)
        val elapsed = System.currentTimeMillis() - startedAt

        val error = result.failed.get
        error shouldBe a[StoredProcedureTimeoutException]
        error.getMessage should startWith(AdapterTimeOurError)
        error.getMessage should include("SLOW_PROC")
        elapsed should be < 15000L
      } finally {
        conn.close()
      }
    }
  }

  Feature("The stored procedure connector says when the database has no such procedure") {

    Scenario("A missing procedure is reported as an adapter function that is not implemented") {
      val conn = DriverManager.getConnection("jdbc:h2:mem:sp_missing_test")
      try {
        val error = scala.util.Try(StoredProcedureUtils.callOnConnection(conn, "obp_confirm_payment_cancellation", "{}", 5)).failed.get
        error shouldBe a[StoredProcedureMissingException]
        error.getMessage should startWith(AdapterFunctionNotImplemented)
      } finally conn.close()
    }

    Scenario("Each database's own error for a missing procedure is recognised, and only for the procedure that was called") {
      val name = "obp_confirm_payment_cancellation"
      def missing(message: String, state: String, code: Int) =
        StoredProcedureUtils.saysProcedureMissing(new java.sql.SQLException(message, state, code), name)

      missing(s"Could not find stored procedure '$name'.", "S00062", 2812) shouldBe true
      missing(s"ERROR: procedure $name(character varying) does not exist", "42883", 0) shouldBe true
      missing(s"PROCEDURE obp.$name does not exist", "42000", 1305) shouldBe true
      missing(s"ORA-06550: line 1, column 7:\nPLS-00201: identifier '${name.toUpperCase}' must be declared\n" +
        "ORA-06550: line 1, column 7:\nPL/SQL: Statement ignored", "65000", 6550) shouldBe true
      missing(s"Function \"${name.toUpperCase}\" not found; SQL statement:\n{ CALL $name(?, ?) }", "90022", 90022) shouldBe true
      // The procedure exists and has run up to a call of one that does not.
      missing("Could not find stored procedure 'some_other_procedure'.", "S00062", 2812) shouldBe false
      missing(s"Could not find stored procedure '${name}_log'.", "S00062", 2812) shouldBe false
      missing(s"Could not find stored procedure 'before_$name'.", "S00062", 2812) shouldBe false
      missing("ERROR: function some_other_procedure(text) does not exist\n  Hint: No function matches the given name and argument types.\n" +
        s"  Where: PL/pgSQL function $name(text) line 1 at PERFORM", "42883", 0) shouldBe false
      missing("ORA-06550: line 1, column 7:\nPLS-00201: identifier 'SOME_OTHER_PROCEDURE' must be declared\n" +
        s"ORA-06512: at \"OBP.${name.toUpperCase}\", line 3", "65000", 6550) shouldBe false
      missing(s"$name: deadlock victim", "40001", 1205) shouldBe false
    }
  }
}

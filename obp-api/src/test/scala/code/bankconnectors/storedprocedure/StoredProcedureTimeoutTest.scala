package code.bankconnectors.storedprocedure

import code.api.util.ErrorMessages.AdapterTimeOurError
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
}

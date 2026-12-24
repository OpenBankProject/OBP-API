package code.opencorridorroutes

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import code.api.util.liquibase.PostgresTestTarget
import doobie._
import doobie.implicits._
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import java.sql.{Connection, DriverManager}
import java.util.Date
import scala.concurrent.duration._
import scala.concurrent.{Await, Future}
import scala.concurrent.ExecutionContext.Implicits.global as futureEc

/**
 * Two first saves of one bank's routing policy, on Postgres.
 *
 * Both find no row, both insert, and the unique index on bank_id refuses the second, which then
 * replaces the row the first one wrote. Within a request the save runs on the request's own
 * connection, inside its transaction, and on Postgres a failed statement aborts that transaction:
 * every later statement fails with "current transaction is aborted" until it rolls back. So the
 * second save has to roll back to a savepoint taken before its insert, or its retry fails too.
 * H2 does not abort the transaction, which is why this needs a real Postgres.
 */
class RoutingPolicyConcurrentSaveTest extends AnyFlatSpec with Matchers {

  private val adminUrl = sys.env.getOrElse("OBP_TEST_POSTGRES_URL", "jdbc:postgresql://localhost:5432/postgres")
  private val user = sys.env.getOrElse("OBP_TEST_POSTGRES_USER", sys.props("user.name"))
  private val password = sys.env.getOrElse("OBP_TEST_POSTGRES_PASSWORD", "")
  private val databaseName = "obp_suite_routing_policy_race"
  private val databaseUrl = adminUrl.replaceAll("/[^/]+$", s"/$databaseName")

  private def connect(url: String): Connection = DriverManager.getConnection(url, user, password)

  private def execute(c: Connection, sql: String): Unit = {
    val st = c.createStatement()
    try st.execute(sql) finally st.close()
  }

  private def reachable: Boolean = try { connect(adminUrl).close(); true } catch { case _: Throwable => false }

  // Runs a program on a connection whose transaction the caller owns, as a request's connection is.
  private def runOn[A](c: Connection, program: ConnectionIO[A]): A =
    program.transact(Transactor.fromConnection[IO](c, None).copy(strategy0 = doobie.util.transactor.Strategy.void))
      .unsafeRunSync()

  "a second first save of a bank's policy" should "replace the first, inside an open transaction" in {
    PostgresTestTarget.requireReachable(reachable, adminUrl)
    code.setup.DisposableDatabaseGuard.isDisposable(databaseUrl) should equal(true)

    val admin = connect(adminUrl)
    try {
      execute(admin, s"DROP DATABASE IF EXISTS $databaseName")
      execute(admin, s"CREATE DATABASE $databaseName")
    } finally admin.close()

    try {
      val setup = connect(databaseUrl)
      try {
        execute(setup,
          """CREATE TABLE opencorridorroutingpolicy (id BIGSERIAL PRIMARY KEY, bank_id VARCHAR(255),
            |approved_hubs TEXT, excluded_countries TEXT, excluded_obp_hosts TEXT, updated_at TIMESTAMP,
            |updated_by_user_id VARCHAR(255))""".stripMargin)
        execute(setup, "CREATE UNIQUE INDEX opencorridorroutingpolicy_bank_id ON opencorridorroutingpolicy (bank_id)")
      } finally setup.close()

      val first = connect(databaseUrl)
      val second = connect(databaseUrl)
      try {
        first.setAutoCommit(false)
        second.setAutoCommit(false)

        // The first save inserts and has not committed yet.
        runOn(first, OpenCorridorRoutingPolicy.saveProgram("bank-a", "first", "", "", new Date(), "user-1", mySql = false))

        // The second save finds no committed row, so it inserts, and waits on the first's key.
        val secondSave = Future(
          runOn(second, OpenCorridorRoutingPolicy.saveProgram("bank-a", "second", "", "", new Date(), "user-2", mySql = false)))
        val watcher = connect(databaseUrl)
        try {
          def waiting: Int = {
            val rs = watcher.createStatement().executeQuery(
              s"SELECT COUNT(*) FROM pg_stat_activity WHERE datname = '$databaseName' AND wait_event_type = 'Lock'")
            try { rs.next(); rs.getInt(1) } finally rs.close()
          }
          val deadline = System.currentTimeMillis() + 10000
          while (waiting == 0 && !secondSave.isCompleted && System.currentTimeMillis() < deadline) Thread.sleep(20)
          withClue("the second save never waited on the first's key: ") { waiting should be > 0 }
        } finally watcher.close()
        first.commit()

        // The unique index refuses the second insert; the second save must still replace the row.
        Await.result(secondSave, 30.seconds)
        second.commit()

        val check = connect(databaseUrl)
        try {
          val rs = check.createStatement().executeQuery(
            "SELECT approved_hubs, updated_by_user_id FROM opencorridorroutingpolicy WHERE bank_id = 'bank-a'")
          rs.next() should equal(true)
          rs.getString(1) should equal("second")
          rs.getString(2) should equal("user-2")
          rs.next() should equal(false)
        } finally check.close()
      } finally {
        first.close()
        second.close()
      }
    } finally {
      val cleanup = connect(adminUrl)
      try execute(cleanup, s"DROP DATABASE IF EXISTS $databaseName") finally cleanup.close()
    }
  }

  "a first save of a bank's policy on MySQL" should "not fail when another first save of the same bank runs at once" in {
    // On MySQL an UPDATE that finds no row takes a gap lock. Two first saves that have both done their UPDATE
    // then each wait for the other's gap lock to insert, InnoDB rolls one of them back as a deadlock, and the
    // savepoint goes with it. The other save here writes a row of another bank first, so the save under test
    // is the lighter transaction, the one InnoDB would pick.
    val target = code.setup.VendorDatabases.mySql.getOrElse(cancel("no OBP_TEST_MYSQL_URL and not a MySQL CI run - skipping"))
    val race = "obp_suite_routing_policy_race"
    def on(c: Connection): Connection = { c.setCatalog(race); c }
    val admin = target.connect()
    try {
      execute(admin, s"DROP DATABASE IF EXISTS $race")
      execute(admin, s"CREATE DATABASE $race")
    } finally admin.close()
    try {
      val setup = on(target.connect())
      try {
        execute(setup,
          """CREATE TABLE opencorridorroutingpolicy (id BIGINT AUTO_INCREMENT PRIMARY KEY, bank_id VARCHAR(255),
            |approved_hubs TEXT, excluded_countries TEXT, excluded_obp_hosts TEXT, updated_at TIMESTAMP NULL,
            |updated_by_user_id VARCHAR(255))""".stripMargin)
        execute(setup, "CREATE UNIQUE INDEX opencorridorroutingpolicy_bank_id ON opencorridorroutingpolicy (bank_id)")
      } finally setup.close()

      val saving = on(target.connect())
      val other = on(target.connect())
      val watcher = on(target.connect())
      try {
        saving.setAutoCommit(false)
        other.setAutoCommit(false)

        // another first save of the bank that has looked for its row and found none
        execute(other, "INSERT INTO opencorridorroutingpolicy (bank_id, approved_hubs) VALUES ('bank-z', 'z')")
        execute(other, "UPDATE opencorridorroutingpolicy SET approved_hubs = 'other' WHERE bank_id = 'bank-a'")

        // this save runs, and has to wait for the other
        val save = Future(runOn(saving,
          OpenCorridorRoutingPolicy.saveProgram("bank-a", "first", "", "", new Date(), "user-1", mySql = true)))
        def waiting: Int = {
          val rs = watcher.createStatement().executeQuery(
            "SELECT COUNT(*) FROM information_schema.innodb_trx WHERE trx_state = 'LOCK WAIT'")
          try { rs.next(); rs.getInt(1) } finally rs.close()
        }
        val deadline = System.currentTimeMillis() + 10000
        while (waiting == 0 && !save.isCompleted && System.currentTimeMillis() < deadline) Thread.sleep(20)

        // the other save inserts its row and commits
        val otherInsert = scala.util.Try(execute(other,
          "INSERT INTO opencorridorroutingpolicy (bank_id, approved_hubs, updated_by_user_id) VALUES ('bank-a', 'other', 'user-2')"))
        scala.util.Try(other.commit())

        // neither save failed, and this one, the later, is the policy
        withClue("the other save failed: ") { otherInsert.isSuccess shouldBe true }
        Await.result(save, 30.seconds)
        saving.commit()
        val rs = watcher.createStatement().executeQuery(
          "SELECT approved_hubs, updated_by_user_id FROM opencorridorroutingpolicy WHERE bank_id = 'bank-a'")
        rs.next() should equal(true)
        rs.getString(1) should equal("first")
        rs.getString(2) should equal("user-1")
        rs.next() should equal(false)
      } finally {
        saving.close()
        other.close()
        watcher.close()
      }
    } finally {
      val cleanup = target.connect()
      try execute(cleanup, s"DROP DATABASE IF EXISTS $race") finally cleanup.close()
    }
  }
}

package code.api.util.liquibase

import java.sql.{Connection, DriverManager}
import org.postgresql.ds.PGSimpleDataSource
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/**
 * The changelog has to build a working schema on Postgres, not only on H2.
 *
 * The rest of the suite runs on H2, so without this the only database ever exercised is the one
 * whose dialect happens to match. That was tolerable when each vendor had its own hand-written
 * script set and a Postgres deployment ran SQL somebody had read; it is not now, because the
 * Postgres DDL is generated from the changelog at boot and nothing else looks at it.
 *
 * What is checked is what actually went wrong when the Postgres scripts were first written:
 *
 *   - identifiers arriving lowercase. A quoted "MAPPEDATM" is a distinct, case-sensitive name in
 *     Postgres, and every query the application issues is unquoted lowercase - the table would
 *     exist and never be found. This is the mirror of the H2 trap, where the folding goes the
 *     other way.
 *   - unbounded text landing as TEXT. Lift's MappedText became CHARACTER VARYING(1000000000) under
 *     H2, which is past Postgres's varchar ceiling of 10485760, so it cannot be carried across
 *     literally; text.type is the changelog property that names each vendor's own.
 *   - the unique indexes restored late in the migration being present here too.
 *
 * It builds a database of its own, migrates it, checks it, and drops it. That needs a reachable
 * Postgres. Where one is not required it cancels itself rather than failing, so a developer without
 * Postgres running still gets a green suite; where OBP_TEST_POSTGRES_REQUIRED=true - CI, which now
 * runs a Postgres service container - a missing one is a failure, because a cancelled test reports
 * as a pass and this check being silently absent is the exact state it exists to prevent. See
 * PostgresTestTarget. Point it somewhere else with OBP_TEST_POSTGRES_URL / _USER / _PASSWORD.
 */
class PostgresMigrationTest extends AnyFlatSpec with Matchers {

  private val adminUrl = sys.env.getOrElse("OBP_TEST_POSTGRES_URL",
    "jdbc:postgresql://localhost:5432/postgres")
  private val user = sys.env.getOrElse("OBP_TEST_POSTGRES_USER", sys.props("user.name"))
  private val password = sys.env.getOrElse("OBP_TEST_POSTGRES_PASSWORD", "")

  // A name of its own, so this can never touch a database anybody cares about.
  private val databaseName = "obp_liquibase_migration_test"

  private def withAdmin[A](f: Connection => A): A = {
    val c = DriverManager.getConnection(adminUrl, user, password)
    try f(c) finally c.close()
  }

  private def execute(c: Connection, sql: String): Unit = {
    val st = c.createStatement()
    try st.execute(sql) finally st.close()
  }

  private def scalar(c: Connection, sql: String): Int = {
    val st = c.createStatement()
    try {
      val rs = st.executeQuery(sql)
      rs.next()
      rs.getInt(1)
    } finally st.close()
  }

  private def postgresReachable: Boolean =
    try withAdmin(_ => true) catch { case _: Throwable => false }

  private def dataSourceFor(db: String): PGSimpleDataSource = {
    val ds = new PGSimpleDataSource()
    ds.setUrl(adminUrl.replaceAll("/[^/]+$", s"/$db"))
    ds.setUser(user)
    ds.setPassword(password)
    ds
  }

  "the changelog" should "build a usable schema on Postgres" in {
    PostgresTestTarget.requireReachable(postgresReachable, adminUrl)

    // Defence in depth. databaseName is a literal today, so this cannot fire - but a CREATE
    // DATABASE / DROP DATABASE pair is worth guarding against whatever it becomes later.
    withClue(s"refusing to CREATE/DROP a database that is not disposable: $databaseName ") {
      code.setup.DisposableDatabaseGuard.isDisposable(
        s"jdbc:postgresql://localhost:5432/$databaseName") should equal(true)
    }

    withAdmin { admin =>
      execute(admin, s"DROP DATABASE IF EXISTS $databaseName")
      execute(admin, s"CREATE DATABASE $databaseName")
    }
    try {
      // Both passes, in Boot's order. The views the application reads are held back from the first one so the
      // legacy migrations can still alter the columns they select - see LiquibaseSchemaSetup.createViewsAfterMigrations.
      LiquibaseSchemaSetup.bringUpToDate(dataSourceFor(databaseName))
      LiquibaseSchemaSetup.createViewsAfterMigrations(dataSourceFor(databaseName))

      val c = dataSourceFor(databaseName).getConnection
      try {
        // The H2 side of this is MigratedTablesExistTest; the count has to agree with it, or the
        // two vendors have drifted apart. DATABASECHANGELOG and its lock table are Liquibase's own
        // bookkeeping, not schema.
        // BASE TABLE only: the changelog also creates views.
        val tables = scalar(c,
          "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'public' " +
            "AND table_type = 'BASE TABLE' " +
            "AND lower(table_name) NOT IN ('databasechangelog', 'databasechangeloglock')")
        withClue("table count must match the H2 schema: ") {
          tables should equal(186)
        }

        val lowercased = scalar(c,
          "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'public' " +
            "AND table_name <> lower(table_name)")
        withClue("no table may keep an uppercase name: ") {
          lowercased should equal(0)
        }

        val unboundedText = scalar(c,
          "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = 'public' " +
            "AND data_type = 'text'")
        withClue("unbounded text columns must be TEXT on Postgres: ") {
          unboundedText should be > 0
        }

        val oidcViews = scalar(c,
          "SELECT COUNT(*) FROM information_schema.views WHERE table_schema = 'public' " +
            "AND table_name IN ('v_oidc_users', 'v_oidc_clients', 'v_oidc_admin_clients')")
        withClue("OBP-API no longer creates the OIDC views: ") {
          oidcViews should equal(0)
        }

        val restored = scalar(c,
          "SELECT COUNT(*) FROM pg_indexes WHERE schemaname = 'public' AND indexname IN " +
            "('connector_trace_correlationid', 'consent_item_bank_id', " +
            "'mappednarrative_bank_account_transaction_c')")
        withClue("the late-restored indexes must exist on Postgres: ") {
          restored should equal(3)
        }
      } finally c.close()
    } finally {
      withAdmin { admin =>
        // Postgres refuses to drop a database with sessions on it; terminate anything left rather
        // than leaving the database behind.
        execute(admin, "SELECT pg_terminate_backend(pid) FROM pg_stat_activity " +
          s"WHERE datname = '$databaseName' AND pid <> pg_backend_pid()")
        execute(admin, s"DROP DATABASE IF EXISTS $databaseName")
      }
    }
  }

  /**
   * OBP-API no longer creates the OIDC views, and leaves alone any it finds. A long-lived deployment may still have
   * v_oidc_users as the script under src/main/scripts/sql/OIDC made it, with username as authuser's own
   * varchar(100), and an OBP-OIDC reading it in database mode. When OBP-API created the views itself, its version
   * cast username to text, Postgres refused to change the column's type in place, and apisandbox did not start:
   *
   *     ERROR: cannot change data type of view column "username" from character varying(100) to text
   *
   * Both passes must now run on such a database, and the view must be as the script left it.
   */
  private def usernameIsVarchar(c: Connection): Int =
    scalar(c, "SELECT CASE WHEN data_type = 'character varying' THEN 1 ELSE 0 END FROM information_schema.columns " +
      "WHERE table_name = 'v_oidc_users' AND column_name = 'username'")

  "createViewsAfterMigrations" should "leave a v_oidc_users view made by the old SQL script as it is" in {
    PostgresTestTarget.requireReachable(postgresReachable, adminUrl)

    val db = "obp_suite_oidc_legacy_view_upgrade"
    withClue(s"refusing to CREATE/DROP a database that is not disposable: $db ") {
      code.setup.DisposableDatabaseGuard.isDisposable(
        s"jdbc:postgresql://localhost:5432/$db") should equal(true)
    }

    withAdmin { admin =>
      execute(admin, s"DROP DATABASE IF EXISTS $db")
      execute(admin, s"CREATE DATABASE $db")
    }
    try {
      // The main pass: authuser.username lands as varchar(100), per the current baseline.
      LiquibaseSchemaSetup.bringUpToDate(dataSourceFor(db))

      // The view as cre_v_oidc_users.sql makes it: username keeps authuser's varchar(100).
      val c = dataSourceFor(db).getConnection
      try {
        execute(c,
          """CREATE VIEW v_oidc_users AS
            |SELECT
            |    ru.userid_ AS user_id,
            |    au.username,
            |    au.firstname,
            |    au.lastname,
            |    au.email,
            |    au.validated,
            |    au.provider,
            |    au.password_pw,
            |    au.password_slt,
            |    au.createdat,
            |    au.updatedat
            |FROM authuser au
            |INNER JOIN resourceuser ru ON au.user_c = ru.id
            |WHERE au.validated = true""".stripMargin)

        usernameIsVarchar(c) should equal(1)
      } finally c.close()

      // The late pass, as Boot runs it after the migrations. Must not throw, and must not touch the view.
      noException should be thrownBy LiquibaseSchemaSetup.createViewsAfterMigrations(dataSourceFor(db))
      val after = dataSourceFor(db).getConnection
      try {
        withClue("v_oidc_users must be left as the script made it: ") {
          usernameIsVarchar(after) should equal(1)
        }
      } finally after.close()
    } finally {
      withAdmin { admin =>
        execute(admin, "SELECT pg_terminate_backend(pid) FROM pg_stat_activity " +
          s"WHERE datname = '$db' AND pid <> pg_backend_pid()")
        execute(admin, s"DROP DATABASE IF EXISTS $db")
      }
    }
  }
}

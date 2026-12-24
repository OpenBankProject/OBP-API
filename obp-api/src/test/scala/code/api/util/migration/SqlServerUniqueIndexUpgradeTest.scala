package code.api.util.migration

import code.api.util.liquibase.LiquibaseSchemaSetup
import code.api.util.{APIUtil, DBUtil, DoobieUtil}
import code.setup.ServerSetup
import doobie.Fragment
import doobie.implicits._
import liquibase.Scope
import liquibase.changelog.FastCheckService

/**
 * The unique indexes of authuser and mappeduserauthcontext are still unique after an upgrade on SQL Server.
 *
 * Two legacy migrations widen columns of these tables. SQL Server does not change a column that an index uses,
 * so they drop the index first and create it again afterwards. They used to create a plain index. Two users
 * could then have the same username at one provider.
 */
class SqlServerUniqueIndexUpgradeTest extends ServerSetup {

  private case class Case(table: String, index: String, columns: String, narrow: String, migrate: String => Boolean)

  private val cases = List(
    Case("authuser", "authuser_username_provider", "username, provider",
      "ALTER TABLE authuser ALTER COLUMN firstname nvarchar(32)",
      MigrationOfAuthUser.alterColumnUsernameProviderEmailFirstnameAndLastname),
    Case("mappeduserauthcontext", "mappeduserauthcontext_muserid_mkey_createdat", "muserid, mkey, createdat",
      "ALTER TABLE mappeduserauthcontext ALTER COLUMN mvalue nvarchar(255)",
      MigrationOfUserAuthContextFieldLength.alterColumnKeyAndValueLength)
  )

  private def execute(sql: String): Unit = {
    DoobieUtil.runUpdate(Fragment.const(sql).update.run)
    ()
  }

  /** Whether the index is unique. None when there is no such index. */
  private def isUnique(one: Case): Option[Boolean] =
    DoobieUtil.runQuery(
      sql"SELECT is_unique FROM sys.indexes WHERE object_id = OBJECT_ID(${one.table}) AND name = ${one.index}"
        .query[Boolean].option)

  private def recreate(one: Case, kind: String): Unit = {
    execute(s"DROP INDEX IF EXISTS ${one.index} ON ${one.table}")
    execute(s"CREATE $kind INDEX ${one.index} ON ${one.table} (${one.columns})")
  }

  Feature("SQL Server keeps its unique indexes through an upgrade") {
    cases.foreach { one =>
      Scenario(s"${one.table}: the migration that widens its columns leaves the index unique") {
        if (!DBUtil.isSqlServer) cancel("only SQL Server has to drop the index to widen the columns")
        try {
          execute(one.narrow)
          isUnique(one) shouldBe Some(true)

          one.migrate(s"sqlServerUniqueIndexUpgradeTest_${APIUtil.generateUUID().take(8)}") shouldBe true

          isUnique(one) shouldBe Some(true)
        } finally if (!isUnique(one).contains(true)) recreate(one, "UNIQUE")
      }

      Scenario(s"${one.table}: an index that an earlier build left plain becomes unique at the next start") {
        if (!DBUtil.isSqlServer) cancel("only SQL Server has to drop the index to widen the columns")
        try {
          recreate(one, "")
          isUnique(one) shouldBe Some(false)
          execute(s"DELETE FROM DATABASECHANGELOG WHERE ID = 'sqlserver-make-unique-${one.index}'")

          // Liquibase remembers, for the life of the process, that this database was up to date.
          Scope.getCurrentScope.getSingleton(classOf[FastCheckService]).clearCache()
          LiquibaseSchemaSetup.bringUpToDate(APIUtil.vendor.HikariDatasource.ds)

          isUnique(one) shouldBe Some(true)
        } finally if (!isUnique(one).contains(true)) recreate(one, "UNIQUE")
      }
    }
  }
}

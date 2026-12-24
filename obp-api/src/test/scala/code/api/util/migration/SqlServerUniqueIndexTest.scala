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
package code.api.util.migration

import code.api.util.APIUtil
import code.migration.DoobieMigrationScriptLogProvider
import code.setup.ServerSetup
import net.liftweb.db.{DB, SuperConnection}
import net.liftweb.util.DefaultConnectionIdentifier
import org.scalatest.Tag

import java.sql.SQLException
import scala.util.Try

/**
 * The unique indexes of authuser and mappeduserauthcontext on SQL Server.
 *
 * Two migrations widen columns that these indexes use. SQL Server does not let them do that while
 * the index is there, so they drop it first and create it again afterwards. It has to come back
 * as a unique index. Without it the database accepts two users with one username at one provider.
 */
class SqlServerUniqueIndexTest extends ServerSetup {

  object SqlServerUniqueIndex extends Tag("SqlServerUniqueIndex")

  private val isSqlServer = APIUtil.getPropsValue("db.driver").openOr("").contains("sqlserver")

  private case class IndexCase(table: String, index: String, columns: String, widen: String => Boolean)

  private val authUser = IndexCase("authuser", "authuser_username_provider", "username, provider",
    MigrationOfAuthUser.alterColumnUsernameProviderEmailFirstnameAndLastname)
  private val userAuthContext = IndexCase("mappeduserauthcontext",
    "mappeduserauthcontext_muserid_mkey_createdat", "muserid, mkey, createdat",
    MigrationOfUserAuthContextFieldLength.alterColumnKeyAndValueLength)
  private val bothCases = List(authUser, userAuthContext)

  private def withConnection[T](work: SuperConnection => T): T =
    DB.use(DefaultConnectionIdentifier) { connection =>
      val result = work(connection)
      if (!connection.getAutoCommit) connection.commit()
      result
    }

  private def execute(sql: String): Unit = withConnection { connection =>
    val statement = connection.createStatement()
    try statement.execute(sql) finally statement.close()
  }

  /** Whether the index is unique, or None when there is no index of that name. */
  private def isUnique(one: IndexCase): Option[Boolean] = withConnection { connection =>
    val statement = connection.prepareStatement(
      "SELECT is_unique FROM sys.indexes WHERE object_id = OBJECT_ID(?) AND name = ?")
    try {
      statement.setString(1, one.table)
      statement.setString(2, one.index)
      val rs = statement.executeQuery()
      try if (rs.next()) Some(rs.getBoolean(1)) else None finally rs.close()
    } finally statement.close()
  }

  private def recreateIndex(one: IndexCase, unique: Boolean): Unit = execute(
    s"""IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('${one.table}') AND name = '${one.index}')
       |  DROP INDEX ${one.index} ON ${one.table};
       |CREATE ${if (unique) "UNIQUE " else ""}INDEX ${one.index} ON ${one.table} (${one.columns});""".stripMargin)

  private def addAuthUser(username: String, provider: String): Unit =
    execute(s"INSERT INTO authuser (username, provider) VALUES ('$username', '$provider')")

  Feature("The migrations that widen indexed columns on SQL Server keep the index unique") {
    bothCases.foreach { one =>
      Scenario(s"${one.table}: the index is still unique after its columns were widened", SqlServerUniqueIndex) {
        assume(isSqlServer, "only SQL Server has to drop the index to widen the columns")
        val run = APIUtil.generateUUID().take(8)
        try {
          Given("the index as an older build created it")
          isUnique(one) shouldBe Some(true)

          When("the migration runs")
          one.widen(s"sqlServerUniqueIndexTest_${one.table}_$run") shouldBe true

          Then("the index is there and unique")
          isUnique(one) shouldBe Some(true)

          if (one == authUser) {
            And("the database refuses a second user with the same username and provider")
            addAuthUser(s"user-$run", s"provider-$run")
            intercept[SQLException](addAuthUser(s"user-$run", s"provider-$run"))
          }
        } finally {
          Try(execute(s"DELETE FROM authuser WHERE provider = 'provider-$run'"))
          if (!isUnique(one).contains(true)) Try(recreateIndex(one, unique = true))
        }
      }
    }
  }

  /** The migration log entry of this name: whether it was successful, and its remark. */
  private def logEntry(name: String): Option[(Boolean, String)] =
    DoobieMigrationScriptLogProvider.getMigrationScriptLogs().find(_.name == name).map(log => (log.isSuccessful, log.remark))

  private def rowsOf(provider: String): Int = withConnection { connection =>
    val statement = connection.createStatement()
    try {
      val rs = statement.executeQuery(s"SELECT COUNT(*) FROM authuser WHERE provider = '$provider'")
      rs.next()
      rs.getInt(1)
    } finally statement.close()
  }

  Feature("A database that an earlier build left with plain indexes gets its unique indexes back") {

    Scenario("both plain indexes are unique after the migration", SqlServerUniqueIndex) {
      assume(isSqlServer, "only SQL Server databases were left with plain indexes")
      val name = s"sqlServerUniqueIndexTest_repair_${APIUtil.generateUUID().take(8)}"
      try {
        Given("both indexes as an earlier build left them")
        bothCases.foreach(recreateIndex(_, unique = false))
        bothCases.map(isUnique) shouldBe List(Some(false), Some(false))

        When("the migration runs")
        MigrationOfSqlServerUniqueIndexes.makeUniqueAgain(name) shouldBe true

        Then("both are unique, and the migration is recorded as successful")
        bothCases.map(isUnique) shouldBe List(Some(true), Some(true))
        logEntry(name).map(_._1) shouldBe Some(true)
      } finally bothCases.filterNot(isUnique(_).contains(true)).foreach(one => Try(recreateIndex(one, unique = true)))
    }

    Scenario("repeated keys are written down and not removed, and the migration works once they are gone", SqlServerUniqueIndex) {
      assume(isSqlServer, "only SQL Server databases were left with plain indexes")
      val run = APIUtil.generateUUID().take(8)
      val name = s"sqlServerUniqueIndexTest_repeated_$run"
      val provider = s"provider-$run"
      try {
        Given("plain indexes, and two users with the same username and provider")
        bothCases.foreach(recreateIndex(_, unique = false))
        // SQL Server's default collation ignores case, and so does the unique index.
        addAuthUser(s"user-$run", provider)
        addAuthUser(s"USER-$run", provider)
        addAuthUser(s"other-$run", provider)

        When("the migration runs")
        MigrationOfSqlServerUniqueIndexes.makeUniqueAgain(name) shouldBe false

        Then("no row is removed and the index of that table is still there")
        rowsOf(provider) shouldBe 3
        isUnique(authUser) shouldBe Some(false)

        And("the other table has its unique index back")
        isUnique(userAuthContext) shouldBe Some(true)

        And("the migration log names the repeated key, and only that one")
        val Some((successful, remark)) = logEntry(name)
        successful shouldBe false
        remark.toLowerCase should include(s"username=user-$run, provider=$provider] 2 rows")
        remark should not include s"other-$run"

        When("the extra user is gone and the migration runs again")
        execute(s"DELETE FROM authuser WHERE provider = '$provider'")
        MigrationOfSqlServerUniqueIndexes.makeUniqueAgain(name) shouldBe true

        Then("the index is unique")
        isUnique(authUser) shouldBe Some(true)
      } finally {
        Try(execute(s"DELETE FROM authuser WHERE provider = '$provider'"))
        bothCases.filterNot(isUnique(_).contains(true)).foreach(one => Try(recreateIndex(one, unique = true)))
      }
    }

    Scenario("other databases have nothing to repair", SqlServerUniqueIndex) {
      assume(!isSqlServer, "this is about the other databases")
      val name = s"sqlServerUniqueIndexTest_other_${APIUtil.generateUUID().take(8)}"
      MigrationOfSqlServerUniqueIndexes.makeUniqueAgain(name) shouldBe true
      logEntry(name).map(_._1) shouldBe Some(true)
    }
  }
}

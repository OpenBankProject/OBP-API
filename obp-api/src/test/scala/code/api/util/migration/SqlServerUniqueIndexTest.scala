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
          Given("the index as Schemifier creates it")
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
}

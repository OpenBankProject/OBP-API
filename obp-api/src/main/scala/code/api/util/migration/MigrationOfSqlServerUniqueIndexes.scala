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
import code.api.util.migration.Migration.saveLog
import code.util.Helper.MdcLoggable
import net.liftweb.db.{DB, SuperConnection}
import net.liftweb.util.DefaultConnectionIdentifier

import java.sql.{ResultSet, SQLException}
import scala.collection.mutable.ListBuffer

/**
 * Makes two indexes unique again on a SQL Server database that an earlier build left with plain ones.
 *
 * alterColumnUsernameProviderFirstnameAndLastnameAtAuthUser and alterUserAuthContextColumnKeyAndValueLength drop the
 * unique index of their table to widen its columns, and used to create it again without UNIQUE. They run once per
 * database, so correcting them does not help a database they have already run on. The schema changelog does not help either: it
 * finds an index of the right name and leaves it alone.
 *
 * No row is removed. An index whose table holds two rows with the same key stays as it is. The keys are written to the
 * log and to the migration log, and the migration is recorded as not successful. The start goes on, and the next
 * start tries again.
 */
object MigrationOfSqlServerUniqueIndexes extends MdcLoggable {

  private[migration] case class UniqueIndex(table: String, name: String, columns: List[String])

  private[migration] val indexes = List(
    UniqueIndex("authuser", "authuser_username_provider", List("username", "provider")),
    UniqueIndex("mappeduserauthcontext", "mappeduserauthcontext_muserid_mkey_createdat", List("muserid", "mkey", "createdat"))
  )

  /** How many repeated keys are written out for one table. */
  private val maxKeysWritten = 20

  def makeUniqueAgain(name: String): Boolean = {
    val startDate = System.currentTimeMillis()
    val isSqlServer = APIUtil.getPropsValue("db.driver").exists(_.contains("com.microsoft.sqlserver.jdbc.SQLServerDriver"))
    // Each index on its own, so that repeated keys in one table do not keep the other index plain.
    val results: List[Either[String, String]] =
      if (isSqlServer) indexes.map(makeUniqueAgain)
      else List(Right("Nothing to do: only SQL Server databases were left with plain indexes"))
    results.foreach(_.left.foreach(problem => logger.error(s"Migration.database.$name: $problem")))
    val isSuccessful = results.forall(_.isRight)
    saveLog(name, APIUtil.gitCommit, isSuccessful, startDate, System.currentTimeMillis(), results.map(_.merge).mkString("\n"))
    isSuccessful
  }

  private def makeUniqueAgain(index: UniqueIndex): Either[String, String] = {
    val columns = index.columns.mkString(", ")
    try DB.use(DefaultConnectionIdentifier) { connection =>
      val isPlain = query(connection,
        s"SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('${index.table}') AND name = '${index.name}' AND is_unique = 0")(_ => ()).nonEmpty
      if (!isPlain) Right(s"${index.name}: no change needed")
      else {
        // SQL Server compares the values here the way the unique index does.
        val repeatedKeys = query(connection,
          s"SELECT TOP ${maxKeysWritten + 1} $columns, COUNT(*) FROM ${index.table} GROUP BY $columns HAVING COUNT(*) > 1 ORDER BY $columns") { row =>
          val key = index.columns.zipWithIndex.map { case (column, i) => s"$column=${row.getString(i + 1)}" }.mkString(", ")
          s"[$key] ${row.getInt(index.columns.size + 1)} rows"
        }
        if (repeatedKeys.isEmpty) {
          // One statement, so the index is never missing: if it fails, the plain one stays.
          val statement = connection.createStatement()
          try statement.execute(s"CREATE UNIQUE INDEX ${index.name} ON ${index.table} ($columns) WITH (DROP_EXISTING = ON)")
          finally statement.close()
          Right(s"${index.name}: was a plain index, is unique now")
        } else {
          val more = if (repeatedKeys.size > maxKeysWritten) "; and more" else ""
          Left(s"${index.name} is not unique, because ${index.table} has several rows with the same key. Nothing was " +
            s"changed. Remove or change the extra rows; the next start then makes the index unique. " +
            s"Keys: ${repeatedKeys.take(maxKeysWritten).mkString("; ")}$more")
        }
      }
    } catch {
      // For example another instance that has just written a row with a key the table already has.
      case e: SQLException => Left(s"${index.name} could not be made unique and stays as it was: ${e.getMessage}")
    }
  }

  private def query[T](connection: SuperConnection, sql: String)(read: ResultSet => T): List[T] = {
    val statement = connection.createStatement()
    try {
      val rows = statement.executeQuery(sql)
      val found = ListBuffer.empty[T]
      while (rows.next()) found += read(rows)
      found.toList
    } finally statement.close()
  }
}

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

import java.sql.SQLException

import code.api.util.APIUtil
import code.api.util.migration.Migration.{DbFunction, saveLog}
import code.metrics.MetricArchive
import net.liftweb.mapper.Schemifier

/**
 * Drop the index `metricarchive_url` from databases that still have it.
 *
 * Earlier builds declared `Index(url)` on MetricArchive, and Schemifier created it. The column holds
 * up to 2000 characters, which is more than some databases can put in an index entry: SQL Server
 * stops at 1700 bytes and stores the column as NVARCHAR (2 bytes a character), and Postgres stops
 * at 2704 bytes. An archive row with a longer url could not be inserted, and the archiver tried the
 * same row again on every run. Nothing looks up the archive by url, so the index is dropped rather
 * than the url shortened.
 *
 * Schemifier only adds indexes, it never removes one, so this migration is needed on a database
 * that was created by an older build. A database created by this build has no such index, and the
 * migration then only records that there was nothing to drop.
 */
object MigrationOfMetricArchiveUrlIndex {

  val tableName = "metricarchive"
  val indexName = "metricarchive_url"

  /** H2 and Oracle keep unquoted names in upper case, and the metadata lookup takes the name as given. */
  def indexExists(): Boolean =
    List(tableName, tableName.toUpperCase).distinct.exists(DbFunction.indexExistsByName(_, indexName))

  /** SQL Server, MySQL and MariaDB need the table named in DROP INDEX; the other databases do not accept it. */
  def dropStatement(dbDriver: String): String = {
    val driver = dbDriver.toLowerCase
    if (driver.contains("sqlserver") || driver.contains("mysql") || driver.contains("mariadb"))
      s"DROP INDEX $indexName ON $tableName"
    else
      s"DROP INDEX $indexName"
  }

  def dropUrlIndex(name: String): Boolean = {
    val startDate = System.currentTimeMillis()
    val commitId: String = APIUtil.gitCommit
    val (isSuccessful, comment) =
      if (!DbFunction.tableExists(MetricArchive)) {
        (false, s"${MetricArchive._dbTableNameLC} table does not exist")
      } else if (!indexExists()) {
        (true, s"$indexName is not on $tableName; nothing to drop")
      } else {
        val dbDriver = APIUtil.getPropsValue("db.driver", "org.h2.Driver")
        try {
          val executedSql = DbFunction.maybeWrite(true, Schemifier.infoF _) { () => dropStatement(dbDriver) }
          (true, s"Executed SQL:\n$executedSql")
        } catch {
          // Not recorded as successful, so the next boot tries again.
          case e: SQLException => (false, s"${dropStatement(dbDriver)} failed: ${e.getMessage}")
        }
      }
    val endDate = System.currentTimeMillis()
    saveLog(name, commitId, isSuccessful, startDate, endDate, comment)
    isSuccessful
  }
}

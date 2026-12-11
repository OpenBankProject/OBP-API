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

import java.time.format.DateTimeFormatter
import java.time.{ZoneId, ZonedDateTime}

import code.api.util.APIUtil
import code.api.util.migration.Migration.{DbFunction, saveLog}
import code.metrics.MetricArchive
import net.liftweb.common.Full
import net.liftweb.mapper.Schemifier

/**
 * Widen `metricarchive.correlationid` from varchar(36) to varchar(256) so it matches
 * the live `metric` table (which was already widened by
 * [[MigrationOfMetricTable.alterColumnCorrelationidLength]]).
 *
 * Why this is needed: the correlation id is whatever the caller sends in `X-Request-ID`
 * (mandatory for Berlin Group / PSD2, optional elsewhere) — a free-form, client-controlled
 * string up to 256 chars, not a UUID. The archive column was modelled as a MappedUUID
 * (varchar 36), so the MetricsArchiveScheduler failed on the first row whose correlation id
 * exceeded 36 chars with `value too long for type character varying(36)`. Because the
 * archiver moves rows oldest-first, the same un-archivable rows were retried every run, so
 * no archive run ever succeeded. Lift's Schemifier never alters an existing column's width,
 * so this explicit migration is required on already-provisioned databases.
 */
object MigrationOfMetricArchiveTable {

  val oneDayAgo = ZonedDateTime.now(ZoneId.of("UTC")).minusDays(1)
  val oneYearInFuture = ZonedDateTime.now(ZoneId.of("UTC")).plusYears(1)
  val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm'Z'")

  def alterColumnCorrelationidLength(name: String): Boolean = {
    DbFunction.tableExists(MetricArchive)
    match {
      case true =>
        val startDate = System.currentTimeMillis()
        val commitId: String = APIUtil.gitCommit
        var isSuccessful = false

        // On SQL Server, Schemifier creates the column as NVARCHAR(36) NOT NULL. A bare ALTER COLUMN would
        // turn it into a VARCHAR that allows NULL, so keep NVARCHAR and the column's NULL or NOT NULL, as
        // MigrationOfMetricTable does for metric, and leave a column that is already wide enough alone.
        val executedSql =
          APIUtil.getPropsValue("db.driver") match {
            case Full(dbDriver) if dbDriver.contains("com.microsoft.sqlserver.jdbc.SQLServerDriver") =>
              if (DbFunction.columnMaxLength("metricarchive", "correlationid").exists(_ >= 256))
                "-- metricarchive.correlationid is already at least 256 characters wide; not altered"
              else DbFunction.maybeWrite(true, Schemifier.infoF _) { () =>
                DbFunction.sqlServerAlterIndexedColumn("metricarchive", "correlationid", "NVARCHAR(256)")
              }
            case _ =>
              DbFunction.maybeWrite(true, Schemifier.infoF _) { () =>
                """
                  |ALTER TABLE metricarchive ALTER COLUMN correlationid TYPE character varying(256);
                  |""".stripMargin
              }
          }

        val endDate = System.currentTimeMillis()
        val comment: String =
          s"""Executed SQL:
             |$executedSql
             |""".stripMargin
        isSuccessful = true
        saveLog(name, commitId, isSuccessful, startDate, endDate, comment)
        isSuccessful

      case false =>
        val startDate = System.currentTimeMillis()
        val commitId: String = APIUtil.gitCommit
        val isSuccessful = false
        val endDate = System.currentTimeMillis()
        val comment: String =
          s"""${MetricArchive._dbTableNameLC} table does not exist""".stripMargin
        saveLog(name, commitId, isSuccessful, startDate, endDate, comment)
        isSuccessful
    }
  }
}

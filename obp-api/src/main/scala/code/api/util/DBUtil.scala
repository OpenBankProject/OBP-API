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

package code.api.util

import code.api.Constant
import net.liftweb.db.DB
import net.liftweb.util.DefaultConnectionIdentifier
import net.liftweb.util.Helpers.tryo

import java.sql.{ResultSet, Types}

object DBUtil {
  def dbUrl: String = APIUtil.getPropsValue("db.url") openOr Constant.h2DatabaseDefaultUrlValue

  /**
   * Whether the configured database is SQL Server. It cannot change while the instance runs, and it is asked
   * on every paginated or locking query, so it is worked out once.
   */
  lazy val isSqlServer: Boolean =
    dbUrl.contains("sqlserver") || APIUtil.getPropsValue("db.driver").exists(_.contains("sqlserver"))

  /** Whether the configured database is MySQL or MariaDB, worked out once for the same reason. */
  lazy val isMySql: Boolean =
    dbUrl.startsWith("jdbc:mysql:") || dbUrl.startsWith("jdbc:mariadb:") ||
      APIUtil.getPropsValue("db.driver").exists(d => d.contains("mysql") || d.contains("mariadb"))

  /**
   * Run on each new MySQL or MariaDB connection. GROUP_CONCAT, which DoobieUtil.stringAgg writes there, cuts its
   * result at group_concat_max_len, 1024 bytes by default, and only warns; this lifts the limit to the largest
   * value both accept, so the result is bounded by max_allowed_packet instead.
   */
  val mySqlConnectionInitSql: String = "SET SESSION group_concat_max_len = 4294967295"

  /** Whether the configured database is Oracle, worked out once for the same reason. */
  lazy val isOracle: Boolean =
    dbUrl.startsWith("jdbc:oracle:") || APIUtil.getPropsValue("db.driver").exists(_.contains("oracle"))

  /** The endpoint timeout in whole seconds, rounded up, which is the unit JDBC takes. */
  private[code] def queryTimeoutSeconds: Int =
    math.max(1L, (Constant.longEndpointTimeoutInMillis + 999) / 1000).toInt

  /**
   * SQL Server-safe alternative to Lift's DB.runQuery.
   *
   * Lift's DB.runQuery uses DB.asString which doesn't handle SQL Server's NVARCHAR type
   * (JDBC type -9), causing MatchError. This function handles all JDBC types properly.
   *
   * The query is cancelled by the database after `long_endpoint_timeout`, so use this for
   * read-only queries only.
   *
   * @param query SQL query string
   * @param params Query parameters (for prepared statement)
   * @return Tuple of (column names, rows as List[List[String]])
   */
  def runQuery(query: String, params: List[String] = Nil): (List[String], List[List[String]]) = {
    DB.use(DefaultConnectionIdentifier) { conn =>
      val stmt = conn.prepareStatement(query)
      try {
        // The database cancels the query once the caller can no longer receive its answer. The
        // endpoint timeout (long_endpoint_timeout) answers the caller with a 504, but without this
        // the query carried on, holding its pool connection, for as long as it took: one
        // aggregate-metrics query held its connection for about ten minutes. Only read-only
        // SELECTs come through here, so cancelling never interrupts a write.
        stmt.setQueryTimeout(queryTimeoutSeconds)
        // Set parameters
        params.zipWithIndex.foreach { case (param, idx) =>
          stmt.setString(idx + 1, param)
        }

        val rs = stmt.executeQuery()
        val meta = rs.getMetaData
        val colCount = meta.getColumnCount

        // Get column names
        val colNames = (1 to colCount).map(i => meta.getColumnName(i)).toList

        // Get rows - convert all types to String safely
        var rows = List[List[String]]()
        while (rs.next()) {
          val row = (1 to colCount).map { i =>
            safeGetString(rs, i, meta.getColumnType(i))
          }.toList
          rows = rows :+ row
        }

        (colNames, rows)
      } finally {
        stmt.close()
      }
    }
  }

  /**
   * Safely convert any JDBC type to String, including SQL Server's NVARCHAR (-9).
   */
  private def safeGetString(rs: ResultSet, columnIndex: Int, jdbcType: Int): String = {
    val value = jdbcType match {
      case Types.NVARCHAR | Types.NCHAR | Types.LONGNVARCHAR | Types.NCLOB =>
        // SQL Server NVARCHAR types that Lift doesn't handle
        rs.getNString(columnIndex)
      case Types.CLOB =>
        val clob = rs.getClob(columnIndex)
        if (clob != null) clob.getSubString(1, clob.length().toInt) else null
      case Types.BLOB =>
        val blob = rs.getBlob(columnIndex)
        if (blob != null) new String(blob.getBytes(1, blob.length().toInt)) else null
      case _ =>
        rs.getString(columnIndex)
    }
    if (rs.wasNull()) null else value
  }
  
  def getDbConnectionParameters: (String, String, String) = {
    dbUrl.contains("jdbc:h2") match {
      case true => getH2DbConnectionParameters
      case false => getOtherDbConnectionParameters
    }
  }
  
  private def getOtherDbConnectionParameters: (String, String, String) = {
    // Split URL parameters by both ? / & (PostgreSQL, MySQL) and ; (SQL Server)
    val params = dbUrl.split("[?&;]")
    val username = params.find(_.startsWith("user=")).map(_.split("=", 2)(1))
    val password = params.find(_.startsWith("password=")).map(_.split("=", 2)(1))
    val dbUser = APIUtil.getPropsValue("db.user").orElse(username)
    val dbPassword = APIUtil.getPropsValue("db.password").orElse(password)
    (dbUrl, dbUser.getOrElse(""), dbPassword.getOrElse(""))
  }
  // H2 database has specific bd url string which is different compared to other databases
  private def getH2DbConnectionParameters: (String, String, String) = {
    val username = dbUrl.split(";").filter(_.contains("user")).toList.headOption.map(_.split("=")(1))
    val password = dbUrl.split(";").filter(_.contains("password")).toList.headOption.map(_.split("=")(1))
    val dbUser = APIUtil.getPropsValue("db.user").orElse(username)
    val dbPassword = APIUtil.getPropsValue("db.password").orElse(password)
    (dbUrl, dbUser.getOrElse(""), dbPassword.getOrElse(""))
  }
}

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

package bootstrap.liftweb

import code.api.util.APIUtil
import code.util.DatabaseConnectionHoldWatch
import code.util.Helper.MdcLoggable
import com.zaxxer.hikari.{HikariConfig, HikariDataSource}

import java.sql.Connection
import net.liftweb.common.{Box, Full, Logger}
import net.liftweb.db.ConnectionManager
import net.liftweb.util.ConnectionIdentifier
import net.liftweb.util.Helpers.tryo

/**
 * The Custom DB vendor.
 *
 * @param driverName the name of the database driver
 * @param dbUrl the URL for the JDBC data connection
 * @param dbUser the optional username
 * @param dbPassword the optional db password
 */
class CustomDBVendor(driverName: String,
                     dbUrl: String,
                     dbUser: Box[String],
                     dbPassword: Box[String]) extends CustomProtoDBVendor with MdcLoggable {

  object HikariDatasource {
    val config = new HikariConfig()

    val connectionTimeout = APIUtil.getPropsAsLongValue("hikari.connectionTimeout", 30000L)
    // Default 20: each request holds its transaction connection for its whole lifetime,
    // so a pool of 10 exhausts at ~5 concurrent requests (rate-limit queries need a 2nd connection).
    // Kept prop-overridable so ops can tune higher.
    val maximumPoolSize   = APIUtil.getPropsAsIntValue("hikari.maximumPoolSize", 20)
    val idleTimeout       = APIUtil.getPropsAsLongValue("hikari.idleTimeout", 600000L)
    val keepaliveTime     = APIUtil.getPropsAsLongValue("hikari.keepaliveTime", 30000L)
    val maxLifetime       = APIUtil.getPropsAsLongValue("hikari.maxLifetime", 1800000L)

    config.setConnectionTimeout(connectionTimeout)
    config.setMaximumPoolSize(maximumPoolSize)
    config.setIdleTimeout(idleTimeout)
    config.setKeepaliveTime(keepaliveTime)
    config.setMaxLifetime(maxLifetime)
    //Liftweb DB.scala will set all the new connections to false, so here we set default to false
    val autoCommitValue: Boolean = false
    config.setAutoCommit(autoCommitValue)
    logger.info(s"We set HikariDatasource config.setAutoCommit=$autoCommitValue")
    logger.info(s"Note: HirakiCP will reset any connection to autoCommit=$autoCommitValue when it returns it to the pool if it has been otherwise set in code. (This can cause further debug messages and some performance impact.)")

    (dbUser, dbPassword) match {
      case (Full(user), Full(pwd)) =>
        config.setJdbcUrl(dbUrl)
        config.setUsername(user)
        config.setPassword(pwd)
      case _ =>
        config.setJdbcUrl(dbUrl)
    }

    // Oracle's driver binds a double as a decimal NUMBER unless told otherwise, which keeps about 15 significant
    // digits; with this it sends the IEEE 754 value, which the BINARY_DOUBLE columns store exactly.
    if (code.api.util.DBUtil.isOracle) config.addDataSourceProperty("SetFloatAndDoubleUseBinary", "true")
    if (code.api.util.DBUtil.isMySql) config.setConnectionInitSql(code.api.util.DBUtil.mySqlConnectionInitSql)

    config.addDataSourceProperty("cachePrepStmts", "true")
    config.addDataSourceProperty("prepStmtCacheSize", "250")
    config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048")

    // Telemetry: the pool's connections, waits and timeouts, as the standard hikaricp_* series.
    config.setMetricRegistry(code.telemetry.Telemetry.registry)

    // Every connection taken from the pool, whichever way it is taken (Lift Mapper, Doobie, the
    // request transaction), passes through here, so DatabaseConnectionHoldWatch sees them all.
    val ds: HikariDataSource = new HikariDataSource(config) {
      override def getConnection(): Connection = {
        // A thread of the shared pool that may have to wait says so, and the pool starts another one in its place if it
        // needs to. Without it, enough waiting threads leave none for the requests that hold the connections, which
        // then never give them back. This is not left out when a connection seems to be free: another thread can take
        // it first. It costs a few microseconds at most.
        val connection = DatabaseConnectionHoldWatch.watch(scala.concurrent.blocking(super.getConnection()))
        // Oracle reads '' as NULL; OracleEmptyStrings keeps the two apart, as every other database does.
        if (code.api.util.DBUtil.isOracle) code.api.util.OracleEmptyStrings.wrap(connection) else connection
      }
    }
    DatabaseConnectionHoldWatch.pool = Some(ds)

    @volatile private var ownTransactionPoolStarted = false

    /**
     * A small pool, created on first use, for writes that are committed in a transaction of their own
     * while a request holds a connection of the main pool (see DoobieUtil.runUpdateInOwnTransaction).
     * Its connections never come from the main pool, so such a write does not wait for it when requests
     * hold every connection there. Its size is the prop hikari.ownTransactionPoolSize (default 2).
     */
    lazy val ownTransactionDs: HikariDataSource = {
      val ownConfig = new HikariConfig()
      config.copyStateTo(ownConfig)
      ownConfig.setPoolName("obp-own-transaction")
      ownConfig.setMaximumPoolSize(APIUtil.getPropsAsIntValue("hikari.ownTransactionPoolSize", 2))
      ownConfig.setMinimumIdle(0)
      val ownDs = new HikariDataSource(ownConfig)
      ownTransactionPoolStarted = true
      ownDs
    }

    def closeOwnTransactionPool(): Unit = if (ownTransactionPoolStarted) ownTransactionDs.close()
  }

  def createOne: Box[Connection] =  {
    tryo{(t:Throwable) => logger.error("Cannot load database driver: %s".format(driverName), t)}{Class.forName(driverName);()}
    tryo{(t:Throwable) => logger.error("Unable to get database connection. url=%s".format(dbUrl),t)}(HikariDatasource.ds.getConnection())
  }

  def closeAllConnections_!(): Unit = {
    HikariDatasource.closeOwnTransactionPool()
    HikariDatasource.ds.close()
  }
}

trait CustomProtoDBVendor extends ConnectionManager with MdcLoggable {

  def createOne: Box[Connection]

  def newConnection(name: ConnectionIdentifier): Box[Connection] = {
    createOne
  }

  // A plain close(): the connection may be DatabaseConnectionHoldWatch's wrapper rather than
  // HikariCP's own ProxyConnection, and either way close() returns it to the pool.
  def releaseConnection(conn: Connection): Unit = conn.close()

}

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
import code.api.util.migration.Migration.DbFunction
import code.setup.ServerSetup
import net.liftweb.db.{DB, SuperConnection}
import net.liftweb.util.DefaultConnectionIdentifier
import org.scalatest.Tag

import scala.collection.mutable.ListBuffer
import scala.util.Try

/**
 * The migrations that widen metric.correlationid and metricarchive.correlationid to 256 characters
 * (MigrationOfMetricTable and MigrationOfMetricArchiveTable, alterColumnCorrelationidLength).
 *
 * Liquibase puts an index on the column (metric_correlationid) before the migrations run. SQL
 * Server does not let ALTER COLUMN change the type of a column that an index depends on, so the
 * migration must keep the column's type and look after the index itself. These scenarios run the
 * migration on the schema the changelog creates, and, on SQL Server, on a narrower column
 * left by an older build. metricarchive has no such index, but its column must keep its type and
 * its NOT NULL in the same way.
 */
class MetricCorrelationIdLengthMigrationTest extends ServerSetup {

  object MetricCorrelationIdLength extends Tag("MetricCorrelationIdLength")

  private val driver = APIUtil.getPropsValue("db.driver").openOr("org.h2.Driver")
  private val isSqlServer = driver.contains("sqlserver")
  private val isH2 = driver.contains("org.h2.Driver")

  private val metricTable = "metric"
  private val archiveTable = "metricarchive"
  private val column = "correlationid"
  private val index = "metric_correlationid"
  private val targetLength = 256

  /** Facts about one column, read from JDBC metadata. */
  private case class ColumnShape(typeName: String, length: Int, nullable: Boolean)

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

  private def columnShape(table: String = metricTable): Option[ColumnShape] = withConnection { connection =>
    val schema = DbFunction.getDefaultSchemaName(connection)
    val rs = connection.getMetaData.getColumns(null, schema, null, null)
    try {
      val found = ListBuffer.empty[ColumnShape]
      while (rs.next()) {
        if (rs.getString(3).equalsIgnoreCase(table) && rs.getString(4).equalsIgnoreCase(column))
          found += ColumnShape(
            rs.getString(6).toLowerCase,
            rs.getInt(7),
            rs.getInt(11) == java.sql.DatabaseMetaData.columnNullable)
      }
      found.headOption
    } finally rs.close()
  }

  // H2 keeps unquoted table names in upper case, and the metadata lookup takes the name as given.
  private def indexExists(): Boolean =
    List(metricTable, metricTable.toUpperCase).exists(DbFunction.indexExistsByName(_, index))

  /** Put the column back to the shape the changelog creates, whatever a failed run left. */
  private def restore(shape: ColumnShape): Unit = if (isSqlServer) {
    execute(
      s"""IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('$metricTable') AND name = '$index')
         |  DROP INDEX $index ON $metricTable""".stripMargin)
    execute(s"ALTER TABLE $metricTable ALTER COLUMN $column ${shape.typeName}(${shape.length}) NOT NULL")
    execute(s"CREATE INDEX $index ON $metricTable ($column)")
  }

  Feature("Widening metric.correlationid works on a schema that indexes the column") {

    Scenario("on the schema the changelog creates, the migration succeeds and changes nothing", MetricCorrelationIdLength) {
      assume(!isH2, "the migration's ALTER statement targets Postgres and SQL Server")
      assume(Migration.legacyScriptsApplyTo(driver), "the legacy migrations do not run on MySQL, MariaDB and Oracle")
      val run = APIUtil.generateUUID().take(8)

      Given("the column as the changelog creates it, with its index")
      val before = columnShape()
      before.map(_.length) shouldBe Some(targetLength)
      indexExists() shouldBe true

      try {
        When("the migration runs")
        MigrationOfMetricTable.alterColumnCorrelationidLength(s"metricCorrelationIdLengthTest_current_$run") shouldBe true

        Then("the column keeps its type, its width and its NOT NULL")
        columnShape() shouldBe before

        And("the index is still there")
        indexExists() shouldBe true
      } finally {
        if (columnShape() != before || !indexExists()) before.foreach(shape => Try(restore(shape)))
      }
    }

    Scenario("on SQL Server, a narrower column from an older build is widened and its index kept", MetricCorrelationIdLength) {
      assume(isSqlServer, "the older shape is rebuilt with SQL Server statements")
      val run = APIUtil.generateUUID().take(8)

      Given("a correlationid column that an older build left at 128 characters, with its index")
      val before = columnShape()
      execute(s"DROP INDEX $index ON $metricTable")
      execute(s"ALTER TABLE $metricTable ALTER COLUMN $column NVARCHAR(128) NOT NULL")
      execute(s"CREATE INDEX $index ON $metricTable ($column)")
      columnShape().map(_.length) shouldBe Some(128)

      try {
        When("the migration runs")
        MigrationOfMetricTable.alterColumnCorrelationidLength(s"metricCorrelationIdLengthTest_narrow_$run") shouldBe true

        Then("the column is 256 characters wide, still nvarchar and still NOT NULL")
        columnShape() shouldBe Some(ColumnShape("nvarchar", targetLength, nullable = false))

        And("the index is back")
        indexExists() shouldBe true
      } finally {
        before.foreach(shape => Try(restore(shape)))
      }
    }
  }

  Feature("A migration whose SQL fails half way says so") {

    Scenario("an error of a later statement is not lost", MetricCorrelationIdLength) {
      // As SQL Server's driver does it: the first result arrives, the error waits behind it.
      val later = new java.sql.SQLException("the second statement failed")
      val statement = java.lang.reflect.Proxy.newProxyInstance(getClass.getClassLoader, Array(classOf[java.sql.Statement]),
        (_: AnyRef, method: java.lang.reflect.Method, _: Array[AnyRef]) => method.getName match {
          case "execute" => Boolean.box(false)
          case "getUpdateCount" => Int.box(0)
          case "getMoreResults" => throw later
        }).asInstanceOf[java.sql.Statement]
      the[java.sql.SQLException] thrownBy DbFunction.executeToTheEnd(statement, "two statements") shouldBe later
    }

    Scenario("on SQL Server, the column and its index stay as they were, and so does the connection", MetricCorrelationIdLength) {
      assume(isSqlServer, "the batch is written for SQL Server")
      val before = columnShape()
      // An XML column cannot have this index, so the batch fails after it has dropped the index.
      withConnection { _ =>
        a[java.sql.SQLException] should be thrownBy DbFunction.maybeWrite(true) { () =>
          DbFunction.sqlServerAlterIndexedColumn(metricTable, column, "XML")
        }
        DB.runQuery("SELECT @@OPTIONS & 16384")._2.flatten shouldBe List("0")
      }
      columnShape() shouldBe before
      indexExists() shouldBe true
    }
  }

  Feature("Widening metricarchive.correlationid keeps the column's type and its NOT NULL") {

    Scenario("on the schema the changelog creates, the migration succeeds and changes nothing", MetricCorrelationIdLength) {
      assume(!isH2, "the migration's ALTER statement targets Postgres and SQL Server")
      assume(Migration.legacyScriptsApplyTo(driver), "the legacy migrations do not run on MySQL, MariaDB and Oracle")
      val run = APIUtil.generateUUID().take(8)

      Given("the column as the changelog creates it")
      val before = columnShape(archiveTable)
      before.map(_.length) shouldBe Some(targetLength)

      When("the migration runs")
      MigrationOfMetricArchiveTable.alterColumnCorrelationidLength(s"archiveCorrelationIdLengthTest_current_$run") shouldBe true

      Then("the column keeps its type, its width and its NULL or NOT NULL")
      columnShape(archiveTable) shouldBe before
    }

    List("NOT NULL" -> false, "NULL" -> true).foreach { case (nullClause, nullable) =>
      Scenario(s"on SQL Server, a 36 character $nullClause column from an older build is widened", MetricCorrelationIdLength) {
        assume(isSqlServer, "the older shape is rebuilt with SQL Server statements")
        val run = APIUtil.generateUUID().take(8)
        val before = columnShape(archiveTable)

        Given(s"a correlationid column that an older build left at 36 characters, $nullClause")
        execute(s"ALTER TABLE $archiveTable ALTER COLUMN $column NVARCHAR(36) $nullClause")
        columnShape(archiveTable) shouldBe Some(ColumnShape("nvarchar", 36, nullable))

        try {
          When("the migration runs")
          MigrationOfMetricArchiveTable.alterColumnCorrelationidLength(s"archiveCorrelationIdLengthTest_narrow_$run") shouldBe true

          Then(s"the column is 256 characters wide, still nvarchar and still $nullClause")
          columnShape(archiveTable) shouldBe Some(ColumnShape("nvarchar", targetLength, nullable))
        } finally {
          val restored = if (before.exists(_.nullable)) "NULL" else "NOT NULL"
          Try(execute(s"ALTER TABLE $archiveTable ALTER COLUMN $column NVARCHAR($targetLength) $restored"))
        }
      }
    }
  }
}

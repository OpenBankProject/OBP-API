package code.api.util.liquibase

import code.api.util.APIUtil
import code.setup.ServerSetup
import liquibase.database.{Database, DatabaseFactory}
import liquibase.database.core.{H2Database, MSSQLDatabase, MySQLDatabase, OracleDatabase, PostgresDatabase}
import liquibase.database.jvm.JdbcConnection
import liquibase.precondition.core.IndexExistsPrecondition
import liquibase.snapshot.SnapshotGenerator
import liquibase.structure.core.Index

import java.util.ServiceLoader
import scala.jdk.CollectionConverters._
import scala.util.Try

/**
 * An index that Schemifier created with capitals in its name is found by the lower-case name the changelog asks
 * for. Otherwise a SQL Server database built by an older build fails to start: the changelog creates the index
 * a second time.
 */
class SqlServerIndexSnapshotGeneratorTest extends ServerSetup {

  private val table = "ObpIndexCaseProbe"
  private val index = "ObpIndexCaseProbe_Name"

  private def withConnection[A](work: java.sql.Connection => A): A = {
    val connection = APIUtil.vendor.HikariDatasource.ds.getConnection
    try work(connection) finally connection.close()
  }

  private def execute(connection: java.sql.Connection, sql: String): Unit = {
    val statement = connection.createStatement()
    try statement.execute(sql) finally statement.close()
  }

  private def indexExists(database: Database, tableName: Option[String], indexName: String): Boolean = {
    val precondition = new IndexExistsPrecondition()
    tableName.foreach(precondition.setTableName)
    precondition.setIndexName(indexName)
    Try(precondition.check(database, null, null, null)).isSuccess
  }

  Feature("Finding an index whatever the case of its name") {

    Scenario("it is registered, and used on SQL Server only") {
      val generator = ServiceLoader.load(classOf[SnapshotGenerator]).asScala
        .collectFirst { case it: SqlServerIndexSnapshotGenerator => it }
        .getOrElse(fail("SqlServerIndexSnapshotGenerator is not registered in META-INF/services"))

      generator.getPriority(classOf[Index], new MSSQLDatabase()) should be > SnapshotGenerator.PRIORITY_NONE
      List(new H2Database(), new PostgresDatabase(), new MySQLDatabase(), new OracleDatabase()).foreach { database =>
        withClue(database.getShortName) {
          generator.getPriority(classOf[Index], database) should equal(SnapshotGenerator.PRIORITY_NONE)
        }
      }
    }

    // Most changesets name the table in the precondition, and many name the index only. Every database has to find
    // the index both ways. H2, Postgres and Oracle do so because they change the case of a name themselves.
    List("with" -> Some(table.toLowerCase), "without" -> None).foreach { case (label, tableName) =>
      Scenario(s"the index precondition of the changelog, $label a table name, finds an index created with capitals in its name") {
        withConnection { connection =>
          execute(connection, s"CREATE TABLE $table (id INT NOT NULL, name VARCHAR(50))")
          if (!connection.getAutoCommit) connection.commit()
          try {
            execute(connection, s"CREATE INDEX $index ON $table (name)")
            if (!connection.getAutoCommit) connection.commit()
            val database = DatabaseFactory.getInstance.findCorrectDatabaseImplementation(new JdbcConnection(connection))
            indexExists(database, tableName, index.toLowerCase) shouldBe true
            indexExists(database, tableName, "obpindexcaseprobe_other") shouldBe false
          } finally {
            execute(connection, s"DROP TABLE $table")
            if (!connection.getAutoCommit) connection.commit()
          }
        }
      }
    }
  }
}

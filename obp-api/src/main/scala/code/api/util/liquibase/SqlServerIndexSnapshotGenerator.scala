package code.api.util.liquibase

import liquibase.database.Database
import liquibase.database.core.MSSQLDatabase
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.DatabaseException
import liquibase.snapshot.{DatabaseSnapshot, SnapshotGenerator}
import liquibase.snapshot.jvm.IndexSnapshotGenerator
import liquibase.structure.DatabaseObject
import liquibase.structure.core.Index

import java.sql.SQLException

/**
 * Finds an index on SQL Server whatever the case of its name, as SQL Server itself does.
 *
 * A changeset creates an index only when `indexExists` does not find it. Liquibase compares the names with
 * `equals`. SQL Server keeps the case an index was created with, and Schemifier wrote names such as
 * ETag_etagresource. The changelog asks for etag_etagresource, so Liquibase found nothing. It then tried to
 * create the index, and SQL Server refused because the index was there. A database built by an older build did
 * not start.
 *
 * So the name is first looked up in the catalogue, in the database's own collation, and Liquibase is asked for
 * the name as it is stored.
 *
 * Registered in META-INF/services/liquibase.snapshot.SnapshotGenerator. It takes the place of Liquibase's own
 * generator on SQL Server only.
 */
class SqlServerIndexSnapshotGenerator extends IndexSnapshotGenerator {

  override def getPriority(objectType: Class[_ <: DatabaseObject], database: Database): Int =
    if (database.isInstanceOf[MSSQLDatabase]) super.getPriority(objectType, database)
    else SnapshotGenerator.PRIORITY_NONE

  override def replaces(): Array[Class[_ <: SnapshotGenerator]] = Array(classOf[IndexSnapshotGenerator])

  override protected def snapshotObject(example: DatabaseObject, snapshot: DatabaseSnapshot): DatabaseObject = {
    example match {
      case index: Index =>
        for {
          indexName <- Option(index.getName)
          table <- Option(index.getRelation)
          tableName <- Option(table.getName)
          storedName <- storedIndexName(snapshot.getDatabase, Option(table.getSchema).map(_.getName).orNull, tableName, indexName)
        } index.setName(storedName)
      case _ => ()
    }
    super.snapshotObject(example, snapshot)
  }

  private def storedIndexName(database: Database, schemaName: String, tableName: String, indexName: String): Option[String] =
    database.getConnection match {
      case connection: JdbcConnection =>
        val qualifiedTable = (Option(schemaName).filter(_.nonEmpty).toList :+ tableName)
          .map(name => "[" + name.replace("]", "]]") + "]").mkString(".")
        try {
          val statement = connection.getUnderlyingConnection.prepareStatement(
            "SELECT name FROM sys.indexes WHERE object_id = OBJECT_ID(?) AND name = ?")
          try {
            statement.setString(1, qualifiedTable)
            statement.setString(2, indexName)
            val result = statement.executeQuery()
            try if (result.next()) Option(result.getString(1)) else None
            finally result.close()
          } finally statement.close()
        } catch {
          case e: SQLException => throw new DatabaseException(e)
        }
      case _ => None
    }
}

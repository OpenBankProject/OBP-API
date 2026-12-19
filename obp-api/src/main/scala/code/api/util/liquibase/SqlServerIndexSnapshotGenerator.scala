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
        val table = Option(index.getRelation).filter(_.getName != null)
        for {
          indexName <- Option(index.getName)
          storedName <- storedIndexName(
            snapshot.getDatabase,
            table.flatMap(it => Option(it.getSchema)).flatMap(schema => Option(schema.getName)).filter(_.nonEmpty),
            table.map(_.getName),
            indexName)
        } index.setName(storedName)
      case _ => ()
    }
    super.snapshotObject(example, snapshot)
  }

  /** Many preconditions name the index only. Then any table of the default schema may have it. */
  private def storedIndexName(database: Database, schemaName: Option[String], tableName: Option[String], indexName: String): Option[String] =
    database.getConnection match {
      case connection: JdbcConnection =>
        // SCHEMA_ID(NULL) is NULL, so with no default schema name the session's own default schema is asked for
        val (condition, value) = tableName match {
          case Some(table) =>
            val qualifiedTable = (schemaName.toList :+ table).map(name => "[" + name.replace("]", "]]") + "]").mkString(".")
            ("i.object_id = OBJECT_ID(?)", Some(qualifiedTable))
          case None =>
            Option(database.getDefaultSchemaName).filter(_.nonEmpty) match {
              case Some(schema) => ("i.object_id IN (SELECT t.object_id FROM sys.tables t WHERE t.schema_id = SCHEMA_ID(?))", Some(schema))
              case None => ("i.object_id IN (SELECT t.object_id FROM sys.tables t WHERE t.schema_id = SCHEMA_ID())", None)
            }
        }
        try {
          val statement = connection.getUnderlyingConnection.prepareStatement(
            s"SELECT i.name FROM sys.indexes i WHERE $condition AND i.name = ?")
          try {
            value.foreach(statement.setString(1, _))
            statement.setString(if (value.isDefined) 2 else 1, indexName)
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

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
import code.api.util.migration.Migration.{DbFunction, saveLog}
import code.consent.MappedConsent
import net.liftweb.db.DB
import net.liftweb.util.DefaultConnectionIdentifier

/**
 * Migration: switch consent_reference_id from a stringified row PK (Long) to a UUID.
 *
 * On EXISTING deploys, this:
 *   1. Backs up `mappedconsent` and `consent_item` (snapshot tables prefixed `backup_2026_05_`).
 *   2. Drops the v_consent view (its column types are about to change).
 *   3. Adds `mappedconsent.consent_reference_id VARCHAR(36)` (nullable for now).
 *   4. Backfills every existing consent row with a fresh UUID.
 *   5. Adds NOT NULL + UNIQUE on the new column.
 *   6. Widens `consent_item.consent_reference_id` from BIGINT to VARCHAR(36).
 *   7. Rewrites every consent_item row's consent_reference_id to point at its parent
 *      consent's new UUID (joining on the old Long via ::text cast).
 *
 * v_consent gets recreated by `MigrationOfConsentView.addConsentView` (already in the registry
 * with this migration's updated projection), wrapped here so it's part of the same logical step.
 *
 * On FRESH deploys, Schemifier creates everything with the correct shape directly from the
 * Scala model. The `tableExists` guards make most steps no-ops; backup CREATEs against an
 * empty table produce empty backup tables, which is harmless.
 */
object MigrationOfConsentReferenceIdUuid {

  /** Whether a consent item still holds the row id of its consent, as older builds wrote it. */
  private def hasItemsPointingAtRowIds(): Boolean =
    DbFunction.tableExistsByName("consent_item") && DB.use(DefaultConnectionIdentifier) { connection =>
      val statement = connection.createStatement()
      try {
        statement.setMaxRows(1)
        val result = statement.executeQuery(
          """SELECT ci.id FROM consent_item ci
            |JOIN mappedconsent c ON CAST(ci.consent_reference_id AS VARCHAR(36)) = CAST(c.id AS VARCHAR(36))""".stripMargin)
        try result.next() finally result.close()
      } finally statement.close()
    }

  def migrate(name: String): Boolean = {
    val dbDriver = APIUtil.getPropsValue("db.driver") openOr "org.h2.Driver"
    val isH2 = dbDriver.contains("org.h2.Driver")
    // H2 is only used in tests. Schemifier builds a fresh schema each run with the new
    // column types already in place (MappedConsent.mConsentReferenceId via MappedUUID,
    // ConsentItem.consentReferenceId via MappedString(36)), and v_consent is recreated by
    // addConsentView earlier in the migration chain. Running the Postgres/MSSQL ALTERs
    // here would only break the fresh schema — gen_random_uuid()/USING-cast/UPDATE-FROM
    // are not H2 syntax, and a failure mid-way drops v_consent without recreating it.
    if (isH2) {
      val startDate = System.currentTimeMillis()
      val commitId: String = APIUtil.gitCommit
      val endDate = System.currentTimeMillis()
      saveLog(name, commitId, true, startDate, endDate, "H2 detected — fresh schema already has the new column shape; nothing to migrate.")
      return true
    }
    // The changelog creates the column with its unique index, also on a database that predates them, and gives
    // every consent a reference id. Steps 3 to 5 then have nothing to do; on SQL Server they would drop that
    // index and enforce uniqueness with a constraint of another name instead. Only consent items from before
    // the column can still need work, because they point at the consent's row id.
    val columnReady = DbFunction.columnExistsByName("mappedconsent", "consent_reference_id") &&
      DbFunction.indexExistsByName("mappedconsent", "mappedconsent_consent_reference_id")
    if (columnReady && !hasItemsPointingAtRowIds()) {
      val now = System.currentTimeMillis()
      saveLog(name, APIUtil.gitCommit, true, now, now, "mappedconsent.consent_reference_id and its unique index are already there; nothing to migrate.")
      return true
    }
    DbFunction.tableExistsByName("mappedconsent") match {
      case true =>
        val startDate = System.currentTimeMillis()
        val commitId: String = APIUtil.gitCommit
        val isMssql = dbDriver.contains("com.microsoft.sqlserver.jdbc.SQLServerDriver")
        var isSuccessful = false
        val sqlLog = new StringBuilder()

        try {
          // 1. Backups — table-snapshot copies so we can recover from any later failure.
          val backupMappedConsent = if (isMssql) {
            "IF OBJECT_ID('backup_2026_05_mappedconsent', 'U') IS NULL SELECT * INTO backup_2026_05_mappedconsent FROM mappedconsent;"
          } else {
            "CREATE TABLE backup_2026_05_mappedconsent AS SELECT * FROM mappedconsent;"
          }
          val backupConsentItem = if (isMssql) {
            "IF OBJECT_ID('backup_2026_05_consent_item', 'U') IS NULL SELECT * INTO backup_2026_05_consent_item FROM consent_item;"
          } else {
            "CREATE TABLE backup_2026_05_consent_item AS SELECT * FROM consent_item;"
          }
          sqlLog.append(DbFunction.maybeWrite(true)(() => backupMappedConsent)).append("\n")
          sqlLog.append(DbFunction.maybeWrite(true)(() => backupConsentItem)).append("\n")

          // 2. Drop the existing v_consent view; its consent_reference_id column type is changing.
          sqlLog.append(DbFunction.maybeWrite(true)(() => "DROP VIEW IF EXISTS v_consent;")).append("\n")

          if (!columnReady) {
            // 3. Add the new UUID column on mappedconsent, nullable for the backfill.
            val addColumn = if (isMssql) {
              """IF NOT EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID('mappedconsent') AND name = 'consent_reference_id')
                |  ALTER TABLE mappedconsent ADD consent_reference_id VARCHAR(36) NULL;""".stripMargin
            } else {
              "ALTER TABLE mappedconsent ADD COLUMN IF NOT EXISTS consent_reference_id VARCHAR(36);"
            }
            sqlLog.append(DbFunction.maybeWrite(true)(() => addColumn)).append("\n")

            // 4. Backfill every existing consent row with a fresh UUID.
            val backfillConsents = if (isMssql) {
              "UPDATE mappedconsent SET consent_reference_id = LOWER(CONVERT(varchar(36), NEWID())) WHERE consent_reference_id IS NULL;"
            } else {
              // md5 over random input, cast to uuid, works on every Postgres version. gen_random_uuid() needs
              // Postgres 13 or the pgcrypto extension, and Postgres looks it up when it plans the statement, so
              // it would fail even with no rows to fill. The row id in the input keeps two rows apart even if
              // random() and the clock were to repeat.
              "UPDATE mappedconsent SET consent_reference_id = CAST(CAST(md5(random()::text || clock_timestamp()::text || id::text) AS uuid) AS VARCHAR(36)) WHERE consent_reference_id IS NULL;"
            }
            sqlLog.append(DbFunction.maybeWrite(true)(() => backfillConsents)).append("\n")

            // 5. Enforce NOT NULL + UNIQUE.
            val setNotNull = if (isMssql) {
              """IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID('mappedconsent') AND name = 'consent_reference_id' AND is_nullable = 1)
                |BEGIN
                |  IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('mappedconsent') AND name = 'mappedconsent_consent_reference_id')
                |    DROP INDEX mappedconsent_consent_reference_id ON mappedconsent;
                |  IF EXISTS (SELECT 1 FROM sys.key_constraints WHERE name = 'uq_mappedconsent_consent_reference_id' AND parent_object_id = OBJECT_ID('mappedconsent'))
                |    ALTER TABLE mappedconsent DROP CONSTRAINT uq_mappedconsent_consent_reference_id;
                |  ALTER TABLE mappedconsent ALTER COLUMN consent_reference_id nvarchar(36) NOT NULL;
                |END""".stripMargin
            } else {
              "ALTER TABLE mappedconsent ALTER COLUMN consent_reference_id SET NOT NULL;"
            }
            sqlLog.append(DbFunction.maybeWrite(true)(() => setNotNull)).append("\n")
            val addConstraint = if (isMssql) {
              """IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('mappedconsent') AND name = 'mappedconsent_consent_reference_id')
                |   AND NOT EXISTS (SELECT 1 FROM sys.key_constraints WHERE name = 'uq_mappedconsent_consent_reference_id' AND parent_object_id = OBJECT_ID('mappedconsent'))
                |  ALTER TABLE mappedconsent ADD CONSTRAINT uq_mappedconsent_consent_reference_id UNIQUE (consent_reference_id);""".stripMargin
            } else {
              // an earlier run that did not finish can have added the constraint already
              """ALTER TABLE mappedconsent DROP CONSTRAINT IF EXISTS uq_mappedconsent_consent_reference_id;
                |ALTER TABLE mappedconsent ADD CONSTRAINT uq_mappedconsent_consent_reference_id UNIQUE (consent_reference_id);""".stripMargin
            }
            sqlLog.append(DbFunction.maybeWrite(true)(() => addConstraint)).append("\n")
          }

          // 6. Widen consent_item.consent_reference_id from BIGINT to VARCHAR(36). SQL Server does not
          //    change the type of an indexed column, and the column is indexed before this runs,
          //    so the indexes go first. They are put back, under the same names, after step 7.
          val alterConsentItem = if (isMssql) {
            """IF EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types t ON c.user_type_id = t.user_type_id WHERE c.object_id = OBJECT_ID('consent_item') AND c.name = 'consent_reference_id' AND t.name NOT IN ('varchar', 'nvarchar'))
              |BEGIN
              |  DECLARE @dropIndexes NVARCHAR(MAX) = N'';
              |  SELECT @dropIndexes = @dropIndexes + N'DROP INDEX ' + QUOTENAME(i.name) + N' ON consent_item; '
              |  FROM sys.indexes i
              |  JOIN sys.index_columns ic ON ic.object_id = i.object_id AND ic.index_id = i.index_id
              |  JOIN sys.columns c ON c.object_id = ic.object_id AND c.column_id = ic.column_id
              |  WHERE i.object_id = OBJECT_ID('consent_item') AND c.name = 'consent_reference_id';
              |  EXEC sp_executesql @dropIndexes;
              |  ALTER TABLE consent_item ALTER COLUMN consent_reference_id nvarchar(36);
              |END""".stripMargin
          } else {
            "ALTER TABLE consent_item ALTER COLUMN consent_reference_id TYPE VARCHAR(36) USING consent_reference_id::text;"
          }
          sqlLog.append(DbFunction.maybeWrite(true)(() => alterConsentItem)).append("\n")

          // 7. Rewrite each consent_item row to point at its parent consent's new UUID.
          //    Old value is the parent's row PK (id) stringified; join on that, write the UUID.
          val backfillConsentItem = if (isMssql) {
            """UPDATE ci SET ci.consent_reference_id = c.consent_reference_id
              |FROM consent_item ci
              |JOIN mappedconsent c ON ci.consent_reference_id = CAST(c.id AS VARCHAR(36));""".stripMargin
          } else {
            """UPDATE consent_item ci
              |SET consent_reference_id = c.consent_reference_id
              |FROM mappedconsent c
              |WHERE ci.consent_reference_id = c.id::text;""".stripMargin
          }
          sqlLog.append(DbFunction.maybeWrite(true)(() => backfillConsentItem)).append("\n")
          // The indexes step 6 dropped on SQL Server, as the changelog declares them.
          if (isMssql) {
            val recreateIndexes =
              """IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('consent_item') AND name = 'consent_item_consent_reference_id')
                |  CREATE INDEX consent_item_consent_reference_id ON consent_item (consent_reference_id);
                |IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('consent_item') AND name = 'consent_item_consent_reference_id_bank_id')
                |  CREATE INDEX consent_item_consent_reference_id_bank_id ON consent_item (consent_reference_id, bank_id);""".stripMargin
            sqlLog.append(DbFunction.maybeWrite(true)(() => recreateIndexes)).append("\n")
          }

          // 8. v_consent is recreated in the finally block below, with the new column projection.
          isSuccessful = true
        } catch {
          case e: Exception =>
            isSuccessful = false
            sqlLog.append(s"\nException: ${e.getMessage}\n")
        } finally {
          // Runs on success and on failure: step 2 dropped v_consent, so a failure part-way must not
          // leave it missing.
          MigrationOfConsentView.addConsentView(name + "_view_rebuild")
        }

        val endDate = System.currentTimeMillis()
        val comment: String =
          s"""Executed SQL:
             |$sqlLog
             |""".stripMargin
        saveLog(name, commitId, isSuccessful, startDate, endDate, comment)
        isSuccessful

      case false =>
        val startDate = System.currentTimeMillis()
        val commitId: String = APIUtil.gitCommit
        val isSuccessful = false
        val endDate = System.currentTimeMillis()
        val comment: String = s"""mappedconsent table does not exist""".stripMargin
        saveLog(name, commitId, isSuccessful, startDate, endDate, comment)
        isSuccessful
    }
  }
}

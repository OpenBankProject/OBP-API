package code.api.util.migration

import code.api.util.{APIUtil, DBUtil, DoobieUtil}
import code.api.util.migration.Migration.DbFunction
import code.setup.ServerSetup
import doobie.implicits._
import doobie.Fragment

import scala.util.Try

/**
 * Upgrading a database written by a build from before consents had their own reference id.
 *
 * Such a build had no consent_reference_id column on mappedconsent: a consent's reference was its
 * row id, and consent_item rows pointed at that id. MigrationOfConsentReferenceIdUuid adds the
 * column, gives every existing consent a reference id of its own, makes the column unique and NOT
 * NULL, and points each consent item at its consent's new reference id.
 *
 * The migration does nothing on H2, whose schema the changelog builds fresh every run, and legacy
 * migrations do not run on MySQL, MariaDB or Oracle; so the scenario runs on Postgres and SQL Server
 * and cancels itself elsewhere.
 */
class ConsentReferenceIdUpgradeTest extends ServerSetup {

  private val referenceIndex = "mappedconsent_consent_reference_id"
  private val referenceConstraint = "uq_mappedconsent_consent_reference_id"
  private val backups = List("backup_2026_05_mappedconsent", "backup_2026_05_consent_item")

  private def isPostgres: Boolean = APIUtil.getPropsValue("db.driver").exists(_.contains("postgresql"))

  private def execute(sql: String): Unit = {
    DoobieUtil.runUpdate(Fragment.const(sql).update.run)
    ()
  }

  private def dropBackups(): Unit =
    backups.filter(DbFunction.tableExistsByName).foreach(table => execute(s"DROP TABLE $table"))

  /**
   * Take the consent table back to the shape an older build left: no reference id column, and no
   * index, constraint or view on it (v_consent selects the column, so the column cannot be dropped
   * while the view exists; the migration recreates the view).
   */
  private def rebuildPreReferenceIdShape(): Unit = {
    execute("DROP VIEW IF EXISTS v_consent")
    if (DBUtil.isSqlServer) {
      execute(
        s"""IF EXISTS (SELECT 1 FROM sys.key_constraints WHERE name = '$referenceConstraint' AND parent_object_id = OBJECT_ID('mappedconsent'))
           |  ALTER TABLE mappedconsent DROP CONSTRAINT $referenceConstraint""".stripMargin)
      execute(
        s"""IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('mappedconsent') AND name = '$referenceIndex')
           |  DROP INDEX $referenceIndex ON mappedconsent""".stripMargin)
      execute(
        """IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID('mappedconsent') AND name = 'consent_reference_id')
          |  ALTER TABLE mappedconsent DROP COLUMN consent_reference_id""".stripMargin)
    } else {
      execute(s"ALTER TABLE mappedconsent DROP CONSTRAINT IF EXISTS $referenceConstraint")
      execute(s"DROP INDEX IF EXISTS $referenceIndex")
      execute("ALTER TABLE mappedconsent DROP COLUMN IF EXISTS consent_reference_id")
    }
  }

  /**
   * Put the column back as the changelog builds it - a nullable VARCHAR(36) with a unique index - whether the
   * scenario got as far as the migration or not: before it, the column may be missing; after it, it is NOT NULL
   * (NVARCHAR on SQL Server) under a constraint in place of the index. Later suites in the same JVM use it.
   */
  private def restoreChangelogShape(): Unit = {
    if (DBUtil.isSqlServer) {
      execute(
        s"""IF EXISTS (SELECT 1 FROM sys.key_constraints WHERE name = '$referenceConstraint' AND parent_object_id = OBJECT_ID('mappedconsent'))
           |  ALTER TABLE mappedconsent DROP CONSTRAINT $referenceConstraint""".stripMargin)
      execute(
        s"""IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('mappedconsent') AND name = '$referenceIndex')
           |  DROP INDEX $referenceIndex ON mappedconsent""".stripMargin)
      execute(
        """IF EXISTS (SELECT 1 FROM sys.columns WHERE object_id = OBJECT_ID('mappedconsent') AND name = 'consent_reference_id')
          |  ALTER TABLE mappedconsent ALTER COLUMN consent_reference_id VARCHAR(36) NULL
          |ELSE
          |  ALTER TABLE mappedconsent ADD consent_reference_id VARCHAR(36) NULL""".stripMargin)
    } else {
      execute(s"ALTER TABLE mappedconsent DROP CONSTRAINT IF EXISTS $referenceConstraint")
      execute("ALTER TABLE mappedconsent ADD COLUMN IF NOT EXISTS consent_reference_id VARCHAR(36)")
      execute("ALTER TABLE mappedconsent ALTER COLUMN consent_reference_id DROP NOT NULL")
    }
    if (!DbFunction.indexExistsByName("mappedconsent", referenceIndex))
      execute(s"CREATE UNIQUE INDEX $referenceIndex ON mappedconsent(consent_reference_id)")
  }

  private def referenceColumnIsNullable: Boolean =
    DoobieUtil.runQuery(
      sql"""SELECT is_nullable FROM information_schema.columns
            WHERE LOWER(table_name) = 'mappedconsent' AND LOWER(column_name) = 'consent_reference_id'"""
        .query[String].to[List]) == List("YES")

  private def referenceIds(user: String): Map[Long, Option[String]] =
    DoobieUtil.runQuery(
      sql"SELECT id, consent_reference_id FROM mappedconsent WHERE muserid = $user"
        .query[(Long, Option[String])].to[List]).toMap

  private def itemReferences(bank: String): List[String] =
    DoobieUtil.runQuery(
      sql"SELECT consent_reference_id FROM consent_item WHERE bank_id = $bank".query[String].to[List])

  private def isBigIntColumn(table: String, column: String): Boolean =
    DoobieUtil.runQuery(
      sql"""SELECT data_type FROM information_schema.columns
            WHERE LOWER(table_name) = $table AND LOWER(column_name) = $column"""
        .query[String].to[List]).map(_.toLowerCase) == List("bigint")

  private val itemReferenceIndexes = List("consent_item_consent_reference_id", "consent_item_consent_reference_id_bank_id")

  private def createItemReferenceIndexes(): Unit = {
    if (!DbFunction.indexExistsByName("consent_item", "consent_item_consent_reference_id"))
      execute("CREATE INDEX consent_item_consent_reference_id ON consent_item (consent_reference_id)")
    if (!DbFunction.indexExistsByName("consent_item", "consent_item_consent_reference_id_bank_id"))
      execute("CREATE INDEX consent_item_consent_reference_id_bank_id ON consent_item (consent_reference_id, bank_id)")
  }

  private def dropItemReferenceIndexes(): Unit =
    if (DBUtil.isSqlServer) itemReferenceIndexes.foreach(index => execute(s"DROP INDEX IF EXISTS $index ON consent_item"))
    else itemReferenceIndexes.foreach(index => execute(s"DROP INDEX IF EXISTS $index"))

  /**
   * Take consent_item back to the shape an older build left: a numeric reference column, and the
   * indexes on it, which existed before the migrations ran.
   */
  private def rebuildNumericItemReference(): Unit = {
    // Reference ids written by other suites are not numbers, so they cannot stay in the old shape.
    execute("DELETE FROM consent_item")
    if (DBUtil.isSqlServer) {
      dropItemReferenceIndexes()
      execute("ALTER TABLE consent_item ALTER COLUMN consent_reference_id BIGINT")
    } else
      execute("ALTER TABLE consent_item ALTER COLUMN consent_reference_id TYPE BIGINT USING consent_reference_id::bigint")
    createItemReferenceIndexes()
  }

  Feature("A database from before consents had their own reference id can be upgraded") {

    Scenario("existing consents get distinct reference ids, and their items point at them") {
      assume(isPostgres || DBUtil.isSqlServer,
        "the migration does nothing on H2, and legacy migrations do not run on MySQL, MariaDB or Oracle")
      val run = APIUtil.generateUUID().take(8)
      val user = s"upgrade-$run"
      val bank = s"bank-$run"
      try {
        dropBackups()

        Given("the consent table has the shape an older build left: no reference id column")
        rebuildPreReferenceIdShape()
        DbFunction.columnExistsByName("mappedconsent", "consent_reference_id") shouldBe false

        And("three consents, each with a consent item that points at the consent's row id")
        (1 to 3).foreach { n =>
          DoobieUtil.runUpdate(
            sql"""INSERT INTO mappedconsent (mconsentid, muserid, mstatus, mapistandard)
                  VALUES (${APIUtil.generateUUID()}, $user, ${"VALID"}, ${s"test-$n"})""".update.run)
        }
        val rowIds = DoobieUtil.runQuery(
          sql"SELECT id FROM mappedconsent WHERE muserid = $user".query[Long].to[List]).sorted
        rowIds.size shouldBe 3
        rowIds.foreach { rowId =>
          DoobieUtil.runUpdate(
            sql"""INSERT INTO consent_item (consent_item_id, consent_reference_id, item_type, bank_id)
                  VALUES (${APIUtil.generateUUID()}, ${rowId.toString}, ${"ROLE"}, $bank)""".update.run)
        }

        When("the migration runs")
        MigrationOfConsentReferenceIdUuid.migrate(s"consentReferenceIdUpgradeTest_$run") shouldBe true

        Then("every existing consent has a reference id, and no two share one")
        val after = referenceIds(user)
        after.keySet shouldBe rowIds.toSet
        after.values.foreach(_ should not be empty)
        after.values.flatten.toSet.size shouldBe rowIds.size

        And("each consent item points at its consent's new reference id")
        itemReferences(bank).sorted shouldBe after.values.flatten.toList.sorted

        And("a second consent with the same reference id is refused")
        val taken = after.values.flatten.head
        Try(DoobieUtil.runUpdate(
          sql"""INSERT INTO mappedconsent (mconsentid, muserid, consent_reference_id)
                VALUES (${APIUtil.generateUUID()}, $user, $taken)""".update.run)).isFailure shouldBe true

        And("the consents as they were before the upgrade are kept in the backup table, and v_consent is back")
        DbFunction.tableExistsByName("backup_2026_05_mappedconsent") shouldBe true
        DoobieUtil.runQuery(
          sql"SELECT COUNT(*) FROM backup_2026_05_mappedconsent WHERE muserid = $user".query[Int].unique) shouldBe 3
        DbFunction.tableExistsByName("v_consent") shouldBe true
      } finally {
        // Each step on its own, so that a failure here cannot hide the one the scenario reported.
        Try(DoobieUtil.runUpdate(sql"DELETE FROM consent_item WHERE bank_id = $bank".update.run))
        Try(DoobieUtil.runUpdate(sql"DELETE FROM mappedconsent WHERE muserid = $user".update.run))
        Try(dropBackups())
        Try(restoreChangelogShape())
        Try(MigrationOfConsentView.addConsentView(s"consentReferenceIdUpgradeTest_view_$run"))
      }
    }

    Scenario("items are pointed at their consents when the changelog has already added the column") {
      assume(isPostgres || DBUtil.isSqlServer,
        "the migration does nothing on H2, and legacy migrations do not run on MySQL, MariaDB or Oracle")
      val run = APIUtil.generateUUID().take(8)
      val user = s"upgrade-$run"
      val bank = s"bank-$run"
      try {
        dropBackups()

        Given("a consent that the changelog gave a reference id, and an item that still points at its row id")
        val reference = APIUtil.generateUUID()
        DoobieUtil.runUpdate(
          sql"""INSERT INTO mappedconsent (mconsentid, muserid, mstatus, consent_reference_id)
                VALUES (${APIUtil.generateUUID()}, $user, ${"VALID"}, $reference)""".update.run)
        val rowId = referenceIds(user).keys.head
        DoobieUtil.runUpdate(
          sql"""INSERT INTO consent_item (consent_item_id, consent_reference_id, item_type, bank_id)
                VALUES (${APIUtil.generateUUID()}, ${rowId.toString}, ${"ROLE"}, $bank)""".update.run)

        When("the migration runs")
        MigrationOfConsentReferenceIdUuid.migrate(s"consentReferenceIdItemsTest_$run") shouldBe true

        Then("the item points at the consent's reference id, which has not changed")
        referenceIds(user) shouldBe Map(rowId -> Some(reference))
        itemReferences(bank) shouldBe List(reference)

        And("the column and its unique index are as the changelog built them")
        referenceColumnIsNullable shouldBe true
        DbFunction.indexExistsByName("mappedconsent", referenceIndex) shouldBe true
      } finally {
        Try(DoobieUtil.runUpdate(sql"DELETE FROM consent_item WHERE bank_id = $bank".update.run))
        Try(DoobieUtil.runUpdate(sql"DELETE FROM mappedconsent WHERE muserid = $user".update.run))
        Try(dropBackups())
        Try(MigrationOfConsentView.addConsentView(s"consentReferenceIdItemsTest_view_$run"))
      }
    }

    Scenario("the upgrade scenario leaves the consent table as the changelog builds it") {
      assume(isPostgres || DBUtil.isSqlServer,
        "the upgrade scenario only runs on Postgres and SQL Server")
      Then("the reference id column is there, nullable, with its unique index, and v_consent selects it")
      DbFunction.columnExistsByName("mappedconsent", "consent_reference_id") shouldBe true
      referenceColumnIsNullable shouldBe true
      DbFunction.indexExistsByName("mappedconsent", referenceIndex) shouldBe true
      DbFunction.tableExistsByName("v_consent") shouldBe true
    }

    Scenario("an indexed numeric reference column on the consent items becomes text") {
      assume(isPostgres || DBUtil.isSqlServer, "the migration changes nothing on this database")
      val run = APIUtil.generateUUID().take(8)
      val user = s"upgrade-$run"
      val bank = s"bank-$run"
      try {
        dropBackups()

        Given("a consent item that points at its consent's row id through an indexed numeric column")
        val reference = APIUtil.generateUUID()
        DoobieUtil.runUpdate(
          sql"""INSERT INTO mappedconsent (mconsentid, muserid, mstatus, consent_reference_id)
                VALUES (${APIUtil.generateUUID()}, $user, ${"VALID"}, $reference)""".update.run)
        val rowId = referenceIds(user).keys.head
        rebuildNumericItemReference()
        isBigIntColumn("consent_item", "consent_reference_id") shouldBe true
        itemReferenceIndexes.foreach(DbFunction.indexExistsByName("consent_item", _) shouldBe true)
        execute(s"INSERT INTO consent_item (consent_item_id, consent_reference_id, item_type, bank_id) " +
          s"VALUES ('${APIUtil.generateUUID()}', $rowId, 'VIEW', '$bank')")

        When("the migration runs")
        MigrationOfConsentReferenceIdUuid.migrate(s"consentItemReferenceTest_$run") shouldBe true

        Then("the column holds text, and the item points at its consent's reference id")
        isBigIntColumn("consent_item", "consent_reference_id") shouldBe false
        itemReferences(bank) shouldBe List(reference)

        And("the indexes on the column are back")
        itemReferenceIndexes.foreach(DbFunction.indexExistsByName("consent_item", _) shouldBe true)
      } finally {
        Try(execute("DELETE FROM consent_item"))
        if (DBUtil.isSqlServer) Try(dropItemReferenceIndexes())
        Try(execute(s"ALTER TABLE consent_item ALTER COLUMN consent_reference_id ${if (DBUtil.isSqlServer) "" else "TYPE "}VARCHAR(36)"))
        Try(createItemReferenceIndexes())
        Try(DoobieUtil.runUpdate(sql"DELETE FROM mappedconsent WHERE muserid = $user".update.run))
        Try(dropBackups())
        Try(MigrationOfConsentView.addConsentView(s"consentItemReferenceTest_view_$run"))
      }
    }
  }
}

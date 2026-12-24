package code.api.util.liquibase

import code.api.util.{APIUtil, DBUtil}
import code.api.util.migration.Migration.DbFunction
import code.setup.ServerSetup
import liquibase.Scope
import liquibase.changelog.FastCheckService

import java.sql.Connection
import scala.util.Try

/**
 * A database built by an older version is brought to the current shape of two tables.
 *
 * Older builds had a unique index on the customer number of a social media handle, and an index on the url of an
 * archived metric. The changelog no longer creates them and drops them where they exist. It also gives each handle
 * stored without a bank the bank of its customer.
 */
class DroppedIndexUpgradeTest extends ServerSetup {

  private val socialMediaTable = "mappedsocialmedia"
  private val oldSocialMediaIndex = "mappedsocialmedia_mcustomernumber"
  private val urlIndex = "metricarchive_url"

  private def withConnection[A](work: Connection => A): A = {
    val connection = APIUtil.vendor.HikariDatasource.ds.getConnection
    try {
      val result = work(connection)
      if (!connection.getAutoCommit) connection.commit()
      result
    } finally connection.close()
  }

  private def execute(sql: String, values: String*): Unit = withConnection { connection =>
    val statement = connection.prepareStatement(sql)
    try {
      values.zipWithIndex.foreach { case (value, i) => statement.setString(i + 1, value) }
      statement.executeUpdate()
      ()
    } finally statement.close()
  }

  private def banksOfHandles(customerNumber: String): List[Option[String]] = withConnection { connection =>
    val statement = connection.prepareStatement(s"SELECT bank FROM $socialMediaTable WHERE mcustomernumber = ?")
    try {
      statement.setString(1, customerNumber)
      val found = statement.executeQuery()
      Iterator.continually(found).takeWhile(_.next()).map(r => Option(r.getString(1))).toList
    } finally statement.close()
  }

  // H2 and Oracle keep unquoted names in upper case, and the metadata lookup takes the name as given.
  private def indexExists(table: String, index: String): Boolean =
    List(table, table.toUpperCase).exists(DbFunction.indexExistsByName(_, index))

  private def dropIndexIfThere(table: String, index: String): Unit = if (indexExists(table, index)) {
    val driver = APIUtil.getPropsValue("db.driver", "org.h2.Driver")
    val namesTheTable = DBUtil.isSqlServer || driver.contains("mysql") || driver.contains("mariadb")
    execute(s"DROP INDEX $index" + (if (namesTheTable) s" ON $table" else ""))
  }

  /** What a start of the application does on a database that has not seen this changeset. */
  private def upgrade(changeset: String): Unit = {
    execute("DELETE FROM DATABASECHANGELOG WHERE ID = ?", changeset)
    // Liquibase remembers, for the life of the process, that this database was up to date.
    Scope.getCurrentScope.getSingleton(classOf[FastCheckService]).clearCache()
    LiquibaseSchemaSetup.bringUpToDate(APIUtil.vendor.HikariDatasource.ds)
  }

  Feature("The indexes of older builds") {

    Scenario("a new database has neither of them, and finds handles by bank and customer number") {
      indexExists(socialMediaTable, oldSocialMediaIndex) shouldBe false
      indexExists("metricarchive", urlIndex) shouldBe false
      indexExists(socialMediaTable, "mappedsocialmedia_bank_mcustomernumber") shouldBe true
    }

    Scenario("an upgrade drops the unique index on the customer number") {
      try {
        execute(s"CREATE UNIQUE INDEX $oldSocialMediaIndex ON $socialMediaTable (mcustomernumber)")
        indexExists(socialMediaTable, oldSocialMediaIndex) shouldBe true

        upgrade(s"drop-index-$oldSocialMediaIndex")

        indexExists(socialMediaTable, oldSocialMediaIndex) shouldBe false
      } finally dropIndexIfThere(socialMediaTable, oldSocialMediaIndex)
    }

    Scenario("an upgrade drops the index on the url of an archived metric") {
      // MySQL and MariaDB refuse this index on a url of this width, so no build could have left it there.
      val created = Try(execute(s"CREATE INDEX $urlIndex ON metricarchive (url)")).isSuccess
      assume(created, s"this database does not accept an index on metricarchive.url")
      try {
        indexExists("metricarchive", urlIndex) shouldBe true

        upgrade(s"drop-index-$urlIndex")

        indexExists("metricarchive", urlIndex) shouldBe false
      } finally dropIndexIfThere("metricarchive", urlIndex)
    }
  }

  Feature("Dynamic Entity indexes that the space model replaced") {

    // Each old index, with its table and the index that replaced it.
    val replacedIndexes = List(
      ("dynamicdata", "dynamicdata_dynamicdataid", "dynamicdata_bankid_dynamicentityname_dynamicdataid"),
      ("dynamicdataaccess", "dynamicdataaccess_dynamicdataid_userid", "dynamicdataaccess_bankid_entityname_dynamicdataid_userid"),
      ("dynamicresourcedoc", "dynamicresourcedoc_requesturl_requestverb", "dynamicresourcedoc_bankid_requesturl_requestverb")
    )

    Scenario("an upgrade does not bring an old index back where its replacement is already there") {
      // A record id is unique within one entity, so the same id in two entities is allowed. The old index on the id
      // alone cannot be created over these rows: before the fix, OBP-API stopped at start on such a database.
      val sharedRecordId = APIUtil.generateUUID()
      val entityNames = List("first_entity", "second_entity")
      try {
        entityNames.foreach { entityName =>
          execute("INSERT INTO dynamicdata (bankid, dynamicentityname, dynamicdataid, datajson) VALUES (?, ?, ?, ?)",
            "SYS", entityName, sharedRecordId, "{}")
        }
        replacedIndexes.foreach { case (table, oldIndex, replacement) =>
          indexExists(table, replacement) shouldBe true
          indexExists(table, oldIndex) shouldBe false

          upgrade(s"create-index-$oldIndex")

          indexExists(table, oldIndex) shouldBe false
        }
      } finally execute("DELETE FROM dynamicdata WHERE dynamicdataid = ?", sharedRecordId)
    }
  }

  Feature("Handles stored without a bank") {

    Scenario("a handle gets the bank of its customer only when one bank has that customer number") {
      val ownNumber = APIUtil.generateUUID().take(20)
      val sharedNumber = APIUtil.generateUUID().take(20)
      try {
        List("bank-a" -> ownNumber, "bank-a" -> sharedNumber, "bank-b" -> sharedNumber).foreach { case (bank, number) =>
          // The customer id is unique, and SQL Server counts two missing ids as the same one.
          execute("INSERT INTO mappedcustomer (mcustomerid, mbank, mnumber) VALUES (?, ?, ?)",
            APIUtil.generateUUID(), bank, number)
        }
        List(ownNumber, sharedNumber).foreach { number =>
          execute(s"INSERT INTO $socialMediaTable (mcustomernumber) VALUES (?)", number)
        }

        upgrade("fill-mappedsocialmedia-bank")

        banksOfHandles(ownNumber) shouldBe List(Some("bank-a"))
        banksOfHandles(sharedNumber) shouldBe List(None)
      } finally {
        List(ownNumber, sharedNumber).foreach { number =>
          execute(s"DELETE FROM $socialMediaTable WHERE mcustomernumber = ?", number)
          execute("DELETE FROM mappedcustomer WHERE mnumber = ?", number)
        }
      }
    }
  }
}

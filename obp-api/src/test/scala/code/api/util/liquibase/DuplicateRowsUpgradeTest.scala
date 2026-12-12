package code.api.util.liquibase

import code.api.util.{APIUtil, DBUtil}
import code.api.util.migration.Migration.DbFunction
import code.setup.ServerSetup
import liquibase.Scope
import liquibase.changelog.FastCheckService

import java.sql.Connection
import scala.util.Try

/**
 * A database whose rows break a unique index the changelog adds can be upgraded.
 *
 * Older builds did not have these indexes, so such a database can hold several rows with one key. Each scenario
 * takes an index away, adds two rows with the same key, removes the records of the changesets concerned, and
 * runs the changelog as a start of the application does. DedupChangesetsTest covers which row is kept, on H2.
 * This test runs on whatever database the suite uses, because the statements have to work on all of them.
 */
class DuplicateRowsUpgradeTest extends ServerSetup {

  /** `ownColumn` is a column outside the key that has to differ between the two rows. */
  private case class Case(changeset: String, table: String, index: String, key: List[String], ownColumn: Option[String])

  private val duplicatesAreDeleted = List(
    Case("dedup-accountidmapping", "accountidmapping", "accountidmapping_maccountplaintextreference", List("maccountplaintextreference"), Some("maccountid")),
    Case("dedup-mappedcustomeridmapping", "mappedcustomeridmapping", "mappedcustomeridmapping_mcustomerplaintextreference", List("mcustomerplaintextreference"), Some("mcustomerid")),
    Case("dedup-transactionidmapping", "transactionidmapping", "transactionidmapping_transactionplaintextreference", List("transactionplaintextreference"), Some("transactionid")),
    Case("dedup-mappedatm", "mappedatm", "mappedatm_mbankid_matmid", List("mbankid", "matmid"), None),
    Case("dedup-mappedcomment", "mappedcomment", "mappedcomment_apiid", List("apiid"), None),
    Case("dedup-mappedtag", "mappedtag", "mappedtag_tagid", List("tagid"), None),
    Case("dedup-mappedtransactionimage", "mappedtransactionimage", "mappedtransactionimage_imageid", List("imageid"), None),
    Case("dedup-consent_item", "consent_item", "consent_item_consent_item_id", List("consent_item_id"), None),
    Case("dedup-jobscheduler", "jobscheduler", "jobscheduler_name", List("name"), Some("jobid"))
  )

  private val resourceUsers =
    Case("give-resource-users-their-own-user-id", "resourceuser", "resourceuser_userid_unique", List("userid_"), Some("providerid"))

  private def withConnection[A](work: Connection => A): A = {
    val connection = APIUtil.vendor.HikariDatasource.ds.getConnection
    try {
      val result = work(connection)
      if (!connection.getAutoCommit) connection.commit()
      result
    } finally connection.close()
  }

  private def execute(sql: String, values: Option[String]*): Unit = withConnection { connection =>
    val statement = connection.prepareStatement(sql)
    try {
      values.zipWithIndex.foreach { case (value, i) => statement.setString(i + 1, value.orNull) }
      statement.executeUpdate()
      ()
    } finally statement.close()
  }

  /** Row id and the first key column of the rows `ids` names, or of the rows with `value` in `column`. */
  private def rows(one: Case, column: String, value: String): List[(Long, Option[String])] = withConnection { connection =>
    val statement = connection.prepareStatement(s"SELECT id, ${one.key.head} FROM ${one.table} WHERE $column LIKE ? ORDER BY id")
    try {
      statement.setString(1, value)
      val found = statement.executeQuery()
      Iterator.continually(found).takeWhile(_.next()).map(r => (r.getLong(1), Option(r.getString(2)))).toList
    } finally statement.close()
  }

  // H2 and Oracle keep unquoted names in upper case, and the metadata lookup takes the name as given.
  private def indexExists(one: Case): Boolean =
    List(one.table, one.table.toUpperCase).exists(DbFunction.indexExistsByName(_, one.index))

  private def dropIndex(one: Case): Unit = {
    val driver = APIUtil.getPropsValue("db.driver", "org.h2.Driver")
    val namesTheTable = DBUtil.isSqlServer || driver.contains("mysql") || driver.contains("mariadb")
    execute(s"DROP INDEX ${one.index}" + (if (namesTheTable) s" ON ${one.table}" else ""))
  }

  private def insert(one: Case, key: Option[String], own: String): Unit = {
    val columns = one.key ++ one.ownColumn
    execute(s"INSERT INTO ${one.table} (${columns.mkString(", ")}) VALUES (${columns.map(_ => "?").mkString(", ")})",
      one.key.map(_ => key) ++ one.ownColumn.map(_ => Option(own)): _*)
  }

  /** What a start of the application does on a database that has not seen these changesets. */
  private def upgrade(one: Case): Unit = {
    execute("DELETE FROM DATABASECHANGELOG WHERE ID IN (?, ?)", Some(one.changeset), Some(s"create-index-${one.index}"))
    // Liquibase remembers, for the life of the process, that this database was up to date.
    Scope.getCurrentScope.getSingleton(classOf[FastCheckService]).clearCache()
    LiquibaseSchemaSetup.bringUpToDate(APIUtil.vendor.HikariDatasource.ds)
  }

  private def withoutIndex(one: Case, column: String, value: String)(scenario: => Unit): Unit = {
    dropIndex(one)
    try {
      indexExists(one) shouldBe false
      scenario
      withClue(s"${one.index}: ")(indexExists(one) shouldBe true)
    } finally {
      Try(execute(s"DELETE FROM ${one.table} WHERE $column LIKE ?", Some(value)))
      if (!indexExists(one)) Try(execute(s"CREATE UNIQUE INDEX ${one.index} ON ${one.table} (${one.key.mkString(", ")})"))
    }
  }

  Feature("A database with rows that share a key can be upgraded to a schema that makes the key unique") {

    duplicatesAreDeleted.foreach { one =>
      Scenario(s"${one.table}: the oldest of the rows with one key is kept, and the index is created") {
        val key = s"key-${APIUtil.generateUUID().take(8)}"
        withoutIndex(one, one.key.head, key) {
          insert(one, Some(key), APIUtil.generateUUID())
          insert(one, Some(key), APIUtil.generateUUID())
          val before = rows(one, one.key.head, key)
          before.size shouldBe 2

          upgrade(one)

          rows(one, one.key.head, key) shouldBe before.take(1)
        }
      }
    }

    Scenario("resourceuser: no user is deleted, and each one without a user id of its own gets one") {
      val run = s"upgrade-${APIUtil.generateUUID().take(8)}"
      val shared = APIUtil.generateUUID()
      withoutIndex(resourceUsers, "providerid", s"$run%") {
        List(Some(shared), Some(shared), None, None).zipWithIndex.foreach { case (userId, n) => insert(resourceUsers, userId, s"$run-$n") }
        val before = rows(resourceUsers, "providerid", s"$run%")
        before.size shouldBe 4

        upgrade(resourceUsers)

        val after = rows(resourceUsers, "providerid", s"$run%")
        after.map(_._1) shouldBe before.map(_._1)
        withClue("the oldest user keeps the shared user id: ")(after.head._2 shouldBe Some(shared))
        after.flatMap(_._2).distinct.size shouldBe 4
      }
    }
  }
}

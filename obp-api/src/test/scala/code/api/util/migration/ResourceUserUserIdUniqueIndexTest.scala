package code.api.util.migration

import code.api.util.{APIUtil, DBUtil, DoobieUtil}
import code.api.util.migration.Migration.DbFunction
import code.setup.ServerSetup
import doobie.implicits._
import doobie.Fragment

import scala.util.Try

/**
 * Upgrading a database written by a build from before resourceuser.userid_ had a unique index.
 *
 * The migration addUniqueIndexOnResourceUserUserId creates that index. A database can hold
 * resource users with no user id, or two resource users with the same user id, and the index
 * cannot be created over them: every database refuses the repeated value, and SQL Server also
 * refuses a second NULL. The migration must give those users their own user ids first, so that
 * the boot that runs it can finish.
 */
class ResourceUserUserIdUniqueIndexTest extends ServerSetup {

  private val index = "resourceuser_userid_unique"

  private def execute(sql: String): Unit = {
    DoobieUtil.runUpdate(Fragment.const(sql).update.run)
    ()
  }

  private def dropIndexIfExists(): Unit =
    if (DBUtil.isSqlServer)
      execute(
        s"""IF EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('resourceuser') AND name = '$index')
           |  DROP INDEX $index ON resourceuser""".stripMargin)
    else execute(s"DROP INDEX IF EXISTS $index")

  // H2 keeps unquoted table names in upper case, and the metadata lookup takes the name as given.
  private def indexExists: Boolean =
    List("resourceuser", "RESOURCEUSER").exists(DbFunction.indexExistsByName(_, index))

  /** The user id stored for each row of this run, keyed by row id. */
  private def storedUserIds(provider: String): Map[Long, Option[String]] =
    DoobieUtil.runQuery(
      sql"SELECT id, userid_ FROM resourceuser WHERE provider_ = $provider".query[(Long, Option[String])].to[List]).toMap

  private def setUserId(rowId: Long, userId: Option[String]): Unit = {
    DoobieUtil.runUpdate(sql"UPDATE resourceuser SET userid_ = $userId WHERE id = $rowId".update.run)
    ()
  }

  feature("The unique index on resourceuser.userid_ can be added to a database that breaks it") {

    scenario("users without a user id and users sharing one each get their own, and the index is created") {
      assume(Migration.legacyScriptsApplyTo(APIUtil.getPropsValue("db.driver", "org.h2.Driver")),
        "legacy migrations do not run on MySQL, MariaDB or Oracle")
      val run = APIUtil.generateUUID().take(8)
      val provider = s"upgrade-$run"
      try {
        Given("the resource user table has no unique index on userid_")
        dropIndexIfExists()
        indexExists shouldBe false

        And("two users share one user id and two users have none")
        (1 to 5).foreach { n =>
          DoobieUtil.runUpdate(
            sql"""INSERT INTO resourceuser (provider_, providerid, name_, userid_)
                  VALUES ($provider, ${s"user-$n"}, ${s"user-$n"}, ${APIUtil.generateUUID()})""".update.run)
        }
        val rowIds = storedUserIds(provider).keys.toList.sorted
        rowIds.size shouldBe 5
        val List(first, sameAsFirst, noUserIdA, noUserIdB, other) = rowIds
        val shared = storedUserIds(provider)(first).get
        setUserId(sameAsFirst, Some(shared))
        setUserId(noUserIdA, None)
        setUserId(noUserIdB, None)
        val otherUserId = storedUserIds(provider)(other)

        When("the migration that adds the unique index runs")
        MigrationOfUserIdIndexes.addUniqueIndexOnResourceUserUserId(s"resourceUserUserIdUniqueIndexTest_$run") shouldBe true

        Then("no user was removed")
        val after = storedUserIds(provider)
        after.keySet shouldBe rowIds.toSet

        And("the first user keeps the shared id and a user that was fine keeps its own")
        after(first) shouldBe Some(shared)
        after(other) shouldBe otherUserId

        And("every user now has a user id of its own")
        after.values.foreach(_ should not be empty)
        after.values.flatten.toSet.size shouldBe rowIds.size

        And("the index exists")
        indexExists shouldBe true
      } finally {
        // Each step on its own, so that a failure here cannot hide the one the scenario reported.
        Try(DoobieUtil.runUpdate(sql"DELETE FROM resourceuser WHERE provider_ = $provider".update.run))
        if (!indexExists) Try(execute(s"CREATE UNIQUE INDEX $index ON resourceuser(userid_)"))
      }
    }
  }
}

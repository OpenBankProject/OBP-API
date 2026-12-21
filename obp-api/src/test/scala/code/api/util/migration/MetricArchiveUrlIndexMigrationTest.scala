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
import code.api.util.migration.MigrationOfMetricArchiveUrlIndex.{indexExists, indexName, tableName}
import code.setup.ServerSetup
import net.liftweb.db.{DB, SuperConnection}
import net.liftweb.util.DefaultConnectionIdentifier
import org.scalatest.Tag

import scala.util.Try

/**
 * MigrationOfMetricArchiveUrlIndex drops the index on metricarchive.url that older builds created.
 */
class MetricArchiveUrlIndexMigrationTest extends ServerSetup {

  object MetricArchiveUrlIndex extends Tag("MetricArchiveUrlIndex")

  private val dbDriver = APIUtil.getPropsValue("db.driver", "org.h2.Driver")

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

  private def dropIndexIfThere(): Unit =
    if (indexExists()) Try(execute(MigrationOfMetricArchiveUrlIndex.dropStatement(dbDriver)))

  Feature("metricarchive.url is not indexed") {

    Scenario("a database this build creates has no index on metricarchive.url", MetricArchiveUrlIndex) {
      indexExists() shouldBe false
    }

    Scenario("the migration drops the index an older build created", MetricArchiveUrlIndex) {
      val run = APIUtil.generateUUID().take(8)

      Given("the index as Schemifier created it from Index(url)")
      // MySQL and MariaDB refuse this index on a utf8mb4 VARCHAR(2000), so an older build could not
      // have left it there either.
      val created = Try(execute(s"CREATE INDEX $indexName ON $tableName ( url )")).isSuccess
      assume(created, s"this database does not accept an index on $tableName.url")

      try {
        indexExists() shouldBe true

        When("the migration runs")
        MigrationOfMetricArchiveUrlIndex.dropUrlIndex(s"metricArchiveUrlIndexTest_drop_$run") shouldBe true

        Then("the index is gone")
        indexExists() shouldBe false
      } finally {
        dropIndexIfThere()
      }
    }

    Scenario("the migration succeeds when there is no index to drop", MetricArchiveUrlIndex) {
      val run = APIUtil.generateUUID().take(8)
      dropIndexIfThere()
      MigrationOfMetricArchiveUrlIndex.dropUrlIndex(s"metricArchiveUrlIndexTest_absent_$run") shouldBe true
      indexExists() shouldBe false
    }
  }
}

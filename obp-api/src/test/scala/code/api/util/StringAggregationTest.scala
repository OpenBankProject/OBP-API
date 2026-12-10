package code.api.util

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import doobie._
import doobie.implicits._
import cats.syntax.all._
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import code.setup.VendorDatabases

import java.sql.Connection

/**
 * DoobieUtil.stringAgg must return every value of the group, however long the result. The account
 * firehose and the account directory join an account's owners, routings and attributes with it.
 *
 * MySQL's GROUP_CONCAT cuts its result at group_concat_max_len, 1024 bytes unless the session raises
 * it, and only warns. Oracle's LISTAGG returns a VARCHAR2 and fails with ORA-01489 past 4000 bytes, and
 * an XML aggregate fails with ORA-64451 on a control character. A NULL value is left out, as string_agg
 * leaves it out. Each check needs the database, from OBP_TEST_MYSQL_URL or OBP_TEST_ORACLE_URL or a CI
 * run on that database (see VendorDatabases), and cancels without it.
 */
class StringAggregationTest extends AnyFlatSpec with Matchers {

  private val rows = 200
  // Characters XML would escape, a control character XML cannot hold, and a trailing ':' that must not
  // merge into the separator.
  private val item: String = ("x" * 45) + "&<>\"\u0001:"
  private val expected = List.fill(rows)(item).mkString("::")

  /** The aggregate over all rows, and over none. */
  private def aggregate(target: VendorDatabases.Target, mySql: Boolean, oracle: Boolean,
                        connectionInitSql: Option[String]): (Option[String], Option[String]) = {
    val c: Connection = target.connect()
    try {
      val st = c.createStatement()
      try {
        connectionInitSql.foreach(st.execute)
        st.execute("DROP TABLE IF EXISTS obp_suite_agg_probe")
        st.execute("CREATE TABLE obp_suite_agg_probe (v VARCHAR(100))")
      } finally st.close()
      try {
        val insert = c.prepareStatement("INSERT INTO obp_suite_agg_probe (v) VALUES (?)")
        try {
          (1 to rows).foreach { _ => insert.setString(1, item); insert.executeUpdate() }
          insert.setNull(1, java.sql.Types.VARCHAR)
          insert.executeUpdate()
        } finally insert.close()
        val xa = Transactor.fromConnection[IO](c, None).copy(strategy0 = doobie.util.transactor.Strategy.void)
        def query(where: Fragment) =
          (fr"SELECT" ++ DoobieUtil.stringAggFor(mySql, oracle, fr"v", "::") ++ fr"FROM obp_suite_agg_probe" ++ where)
            .query[Option[String]].unique
        val (all, none) = (query(Fragment.empty), query(fr"WHERE v IS NULL")).tupled.transact(xa).unsafeRunSync()
        (DoobieUtil.readStringAggFor(oracle, all, "::"), DoobieUtil.readStringAggFor(oracle, none, "::"))
      } finally {
        val drop = c.createStatement()
        try drop.execute("DROP TABLE IF EXISTS obp_suite_agg_probe") finally drop.close()
      }
    } finally c.close()
  }

  "stringAgg on MySQL" should "return the whole result, not the first 1024 bytes" in {
    val target = VendorDatabases.mySql.getOrElse(cancel("no OBP_TEST_MYSQL_URL and not a MySQL CI run - skipping"))
    aggregate(target, mySql = true, oracle = false, Some(DBUtil.mySqlConnectionInitSql)) should equal((Some(expected), None))
  }

  "stringAgg on Oracle" should "return the whole result, past 4000 bytes, with its characters as stored" in {
    val target = VendorDatabases.oracle.getOrElse(cancel("no OBP_TEST_ORACLE_URL and not an Oracle CI run - skipping"))
    aggregate(target, mySql = false, oracle = true, None) should equal((Some(expected), None))
  }
}

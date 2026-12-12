package code.setup

import java.sql.{Connection, DriverManager}

/**
 * Where a test that checks SQL written for one vendor finds a database of that vendor: the URL a developer
 * gives in OBP_TEST_MYSQL_URL or OBP_TEST_ORACLE_URL, or else the database of a CI run on that vendor, which
 * the setup-test-database action exports as TEST_DB, TEST_DB_URL, TEST_DB_USER and TEST_DB_PASSWORD.
 * None when there is neither, and the test then cancels.
 */
object VendorDatabases {

  final case class Target(url: String, user: Option[String], password: Option[String]) {
    def connect(): Connection = (user, password) match {
      case (Some(u), Some(p)) => DriverManager.getConnection(url, u, p)
      case _ => DriverManager.getConnection(url)
    }
  }

  private def ciDatabase(vendors: Set[String]): Option[Target] =
    for {
      vendor <- sys.env.get("TEST_DB") if vendors.contains(vendor)
      url <- sys.env.get("TEST_DB_URL")
    } yield Target(url, sys.env.get("TEST_DB_USER"), sys.env.get("TEST_DB_PASSWORD"))

  /** A MySQL or MariaDB database. */
  def mySql: Option[Target] =
    sys.env.get("OBP_TEST_MYSQL_URL").map(Target(_, None, None)).orElse(ciDatabase(Set("mysql", "mariadb")))

  /** An Oracle database. */
  def oracle: Option[Target] =
    sys.env.get("OBP_TEST_ORACLE_URL").map(Target(_, None, None)).orElse(ciDatabase(Set("oracle")))
}

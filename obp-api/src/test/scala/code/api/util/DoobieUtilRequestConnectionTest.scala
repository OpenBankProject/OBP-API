package code.api.util

import code.api.util.http4s.RequestScopeConnection
import code.setup.ServerSetup
import doobie.implicits._
import org.scalatest.Tag

/**
 * DoobieUtil runs a query on the request's connection while the request is open. Once that
 * connection is closed (the request has ended, but a Future it started is still running), the
 * query runs on its own connection from the pool instead of failing on the closed one.
 */
class DoobieUtilRequestConnectionTest extends ServerSetup {

  object DoobieRequestConnection extends Tag("DoobieUtilRequestConnection")

  private def withRequestConnection[A](open: Boolean)(body: => A): A = {
    val real = APIUtil.vendor.HikariDatasource.ds.getConnection
    if (!open) real.close()
    RequestScopeConnection.currentProxy.set(RequestScopeConnection.makeProxy(real))
    try body finally {
      RequestScopeConnection.currentProxy.set(null)
      if (!real.isClosed) real.close()
    }
  }

  Feature("Running a Doobie query from a request") {

    Scenario("while the request's connection is open, the query uses it", DoobieRequestConnection) {
      withRequestConnection(open = true) {
        DoobieUtil.hasRequestScopeConnection shouldBe true
        DoobieUtil.runQuery(sql"SELECT 1".query[Int].unique) shouldBe 1
      }
    }

    Scenario("once the request's connection is closed, the query runs on a connection of its own", DoobieRequestConnection) {
      withRequestConnection(open = false) {
        DoobieUtil.hasRequestScopeConnection shouldBe false
        DoobieUtil.runQuery(sql"SELECT 1".query[Int].unique) shouldBe 1
      }
    }
  }
}

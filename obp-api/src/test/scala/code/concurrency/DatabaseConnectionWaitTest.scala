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
package code.concurrency

import code.api.util.APIUtil
import code.setup.ServerSetup

import scala.concurrent.{Await, BlockContext, CanAwait, Future}
import scala.concurrent.duration._

/**
 * When every database connection is in use, threads of the shared pool that wait for one must not stop the requests
 * that hold the connections: those need a thread of the same pool to finish and give their connection back.
 */
class DatabaseConnectionWaitTest extends ServerSetup {

  import com.openbankproject.commons.ExecutionContext.Implicits.global

  Feature("waiting for a database connection") {

    Scenario("the shared thread pool goes on while many of its threads wait for a connection") {
      val dataSource = APIUtil.vendor.HikariDatasource.ds
      val held = (1 to APIUtil.vendor.HikariDatasource.maximumPoolSize).map(_ => dataSource.getConnection())
      val waiting =
        try {
          val waiting = (1 to Runtime.getRuntime.availableProcessors() * 2).map(_ => Future(dataSource.getConnection().close()))
          Thread.sleep(500)
          withClue("every thread of the pool waits for a connection: ")(
            Await.result(Future("went on"), 5.seconds) should equal("went on"))
          waiting
        } finally held.foreach(_.close())
      Await.result(Future.sequence(waiting), 30.seconds)
    }

    Scenario("the pool is told of every wait, also when a connection seems to be free") {
      // Another thread can take the free connection first, and this one then waits after all.
      val dataSource = APIUtil.vendor.HikariDatasource.ds
      dataSource.getConnection().close()
      withClue("idle connections: ")(dataSource.getHikariPoolMXBean.getIdleConnections should be > 0)
      var told = 0
      val counting = new BlockContext {
        override def blockOn[T](thunk: => T)(implicit permission: CanAwait): T = { told += 1; thunk }
      }
      BlockContext.withBlockContext(counting)(dataSource.getConnection().close())
      told should equal(1)
    }
  }
}

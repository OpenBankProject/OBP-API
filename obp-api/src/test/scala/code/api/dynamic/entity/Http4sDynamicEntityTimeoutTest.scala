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

package code.api.dynamic.entity

import cats.effect.IO
import cats.effect.unsafe.IORuntime
import code.api.util.http4s.RequestScopeConnection
import org.http4s.{Method, Request, Response, Status, Uri}
import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

import java.util.concurrent.atomic.AtomicBoolean
import scala.concurrent.duration._

/**
 * A dynamic-entity call is held to the endpoint timeout, like every other endpoint: when it runs
 * too long the caller gets a 504 and the call is stopped, so its transaction is rolled back and
 * its database connection goes back to the pool.
 */
class Http4sDynamicEntityTimeoutTest extends AnyFeatureSpec with Matchers with GivenWhenThen {

  implicit val runtime: IORuntime = IORuntime.global

  Feature("Dynamic Entity calls are held to the endpoint timeout") {

    Scenario("A write that runs past the timeout gets a 504 and its transaction is stopped") {
      Given("A dynamic-entity POST whose handler would run for an hour inside its transaction")
      val cancelled = new AtomicBoolean(false)
      val handler: IO[Response[IO]] =
        IO.sleep(1.hour).as(Response[IO](Status.Created)).onCancel(IO(cancelled.set(true)))
      val req = Request[IO](Method.POST, Uri.unsafeFromString("/obp/dynamic-entity/FooBar"))

      When("It runs with a 200 ms endpoint timeout")
      val started = System.nanoTime()
      val response = Http4sDynamicEntity
        .withinEndpointTimeout(req, 200L)(RequestScopeConnection.withBusinessDBTransaction(handler))
        .unsafeRunSync()
      val tookMs = (System.nanoTime() - started) / 1000000

      Then("The caller gets a 504 with a JSON message soon after the timeout")
      response.status shouldBe Status.GatewayTimeout
      tookMs should be < 10000L
      response.as[String].unsafeRunSync() should include("did not respond within 200ms")

      And("The handler inside the transaction was stopped, so the transaction rolls back")
      cancelled.get() shouldBe true
    }

    Scenario("A call that finishes in time keeps its own response") {
      Given("A dynamic-entity GET that answers at once")
      val req = Request[IO](Method.GET, Uri.unsafeFromString("/obp/dynamic-entity/FooBar"))

      When("It runs with a 5 s endpoint timeout")
      val response = Http4sDynamicEntity
        .withinEndpointTimeout(req, 5000L)(IO.pure(Response[IO](Status.Ok)))
        .unsafeRunSync()

      Then("The caller gets the handler's response")
      response.status shouldBe Status.Ok
    }
  }
}

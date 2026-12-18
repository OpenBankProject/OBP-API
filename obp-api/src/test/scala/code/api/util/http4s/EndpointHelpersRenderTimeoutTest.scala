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

package code.api.util.http4s

import cats.effect.IO
import cats.effect.unsafe.implicits.global
import code.api.util.CallContext
import code.api.util.http4s.Http4sRequestAttributes.{EndpointHelpers, callContextKey}
import org.http4s.{Request, Response, Status}
import org.json4s.{CustomSerializer, DefaultFormats, Formats, JString}
import org.scalatest.GivenWhenThen
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

import scala.concurrent.Future
import scala.concurrent.duration._

/**
 * The endpoint time limit (ResourceDocMiddleware's timeoutTo) must still answer when a handler's
 * result takes a long time to turn into JSON, so the request, and the database connection it
 * holds, end at the limit and not when the rendering finishes.
 */
class EndpointHelpersRenderTimeoutTest extends AnyFeatureSpec with Matchers with GivenWhenThen {

  case class SlowToRender(name: String)

  private val renderMillis = 8000L

  private object SlowSerializer extends CustomSerializer[SlowToRender](_ => (
    { case JString(name) => SlowToRender(name) },
    { case SlowToRender(name) => Thread.sleep(renderMillis); JString(name) }
  ))

  private implicit val formats: Formats = DefaultFormats + SlowSerializer

  private def reqWithCallContext: Request[IO] =
    Request[IO]().withAttribute(callContextKey, CallContext())

  Feature("The endpoint time limit applies while the response is being rendered") {

    Scenario("A result that takes eight seconds to render is cut off by a one-second limit") {
      Given("a handler whose result takes eight seconds to turn into JSON")
      // load the helpers and settings first, so only the slow render is timed
      EndpointHelpers.executeAndRespond(reqWithCallContext)(_ => Future.successful(List("warm"))).unsafeRunSync()
      val req = reqWithCallContext
      val started = System.nanoTime()

      When("the response is built under a one-second time limit")
      val resp = EndpointHelpers
        .executeAndRespond(req)(_ => Future.successful(List(SlowToRender("slow"))))
        .timeoutTo(1.second, IO.pure(Response[IO](Status.GatewayTimeout)))
        .unsafeRunSync()
      val tookMillis = (System.nanoTime() - started) / 1000000

      Then("the time limit answers 504 well before the rendering would have finished")
      resp.status.code should equal(504)
      tookMillis should be < 4000L
    }
  }

  Feature("A response that is already JSON is sent without being built again") {

    Scenario("RenderedJson is sent exactly as given, as JSON") {
      val json = """{"glossary_items":[{"title":"A"}],"total_count":1}"""
      When("a handler returns JSON it built earlier")
      val resp = EndpointHelpers
        .executeAndRespond(reqWithCallContext)(_ => Future.successful(EndpointHelpers.RenderedJson(json, Some(1))))
        .unsafeRunSync()
      Then("the body is that JSON, not a quoted string or a wrapper object")
      resp.status.code should equal(200)
      resp.bodyText.compile.string.unsafeRunSync() should equal(json)
      resp.contentType.map(_.mediaType) should equal(Some(org.http4s.MediaType.application.json))
    }
  }
}

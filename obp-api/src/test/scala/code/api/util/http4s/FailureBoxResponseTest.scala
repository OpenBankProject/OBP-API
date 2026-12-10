package code.api.util.http4s

import cats.effect.IO
import cats.effect.unsafe.IORuntime
import code.api.APIFailureNewStyle
import code.api.util.ErrorMessages.{AnUnspecifiedOrInternalErrorOccurred, BankNotFound, UserHasMissingRoles}
import code.api.util.http4s.Http4sRequestAttributes.EndpointHelpers
import code.api.util.{APIUtil, CallContext}
import code.setup.ServerSetup
import net.liftweb.common.{Failure, Full, ParamFailure}
import org.http4s.{Method, Request, Response, Uri}
import org.json4s._
import org.scalatest.Tag

import scala.concurrent.Future
import scala.util.Try

/**
 * A handler that returns a Failure Box as its value, instead of throwing, gets the same error
 * response as a handler that throws it: never 200 or 201 with the Failure as the body.
 */
class FailureBoxResponseTest extends ServerSetup {

  object FailureBoxResponse extends Tag("FailureBoxResponse")

  private implicit val runtime: IORuntime = IORuntime.global

  private def request(version: String): Request[IO] = {
    val cc = CallContext(url = s"/obp/$version/failure-box", verb = "GET", implementedInVersion = version,
      correlationId = APIUtil.generateUUID())
    Request[IO](Method.GET, Uri.unsafeFromString(s"/obp/$version/failure-box"))
      .withAttribute(Http4sRequestAttributes.callContextKey, cc)
  }

  /** The status and the message of a response. */
  private def read(response: Response[IO]): (Int, String) = {
    val text = response.bodyText.compile.string.unsafeRunSync()
    val message = Try(org.json4s.native.JsonMethods.parse(text) \ "message") match {
      case scala.util.Success(JString(m)) => m
      case _ => text
    }
    (response.status.code, message)
  }

  private def respond[A](version: String)(value: A): (Int, String) =
    read(EndpointHelpers.executeAndRespond(request(version))(_ => Future.successful(value)).unsafeRunSync())

  private def thrown(version: String)(message: String): (Int, String) =
    read(EndpointHelpers.executeAndRespond(request(version))(_ => Future.failed(new RuntimeException(message))).unsafeRunSync())

  feature("A handler that returns a Failure Box as its value") {

    scenario("gets the error of its message, as if it had thrown it", FailureBoxResponse) {
      val (code, message) = respond("v5.1.0")(Failure(BankNotFound))
      code shouldBe 400
      message should startWith("OBP-30001")
      (code, message) shouldBe thrown("v5.1.0")(BankNotFound)
    }

    scenario("gets the status its APIFailureNewStyle sets", FailureBoxResponse) {
      val (code, message) = respond("v5.1.0")(ParamFailure(BankNotFound, APIFailureNewStyle(BankNotFound, 404)))
      code shouldBe 404
      message should startWith("OBP-30001")
    }

    scenario("gets the status of its message on each version, as a thrown error does", FailureBoxResponse) {
      val roleMessage = s"$UserHasMissingRoles CanGetAnyUser"
      respond("v5.1.0")(Failure(roleMessage))._1 shouldBe thrown("v5.1.0")(roleMessage)._1
      respond("v2.0.0")(Failure(roleMessage))._1 shouldBe thrown("v2.0.0")(roleMessage)._1
    }

    scenario("hides a message that is not an OBP error, as a thrown Failure does", FailureBoxResponse) {
      val failure = Failure("the adapter did not answer")
      val (code, message) = respond("v5.1.0")(failure)
      message should startWith(AnUnspecifiedOrInternalErrorOccurred)
      message should not include "adapter"
      (code, message) shouldBe read(EndpointHelpers.executeAndRespond(request("v5.1.0"))(
        _ => Future(APIUtil.fullBoxOrException(failure))(scala.concurrent.ExecutionContext.global)).unsafeRunSync())
    }

    scenario("is not answered 201 by a create helper", FailureBoxResponse) {
      val (code, message) = read(EndpointHelpers.executeFutureCreated(request("v5.1.0"))(
        Future.successful(Failure(BankNotFound))).unsafeRunSync())
      code shouldBe 400
      message should startWith("OBP-30001")
    }

    scenario("is not answered 201 with a Location header by the create helper that adds one", FailureBoxResponse) {
      val response = EndpointHelpers.executeFutureCreatedAt(request("v5.1.0"))(
        Future.successful(Failure(BankNotFound): net.liftweb.common.Box[String]))(_ => Some("/somewhere")).unsafeRunSync()
      response.headers.get(org.typelevel.ci.CIString("Location")) shouldBe None
      val (code, message) = read(response)
      code shouldBe 400
      message should startWith("OBP-30001")
    }

    scenario("is not answered with the status a helper was given", FailureBoxResponse) {
      val (code, message) = read(EndpointHelpers.executeFutureWithStatus(request("v5.1.0"))(
        Future.successful((Failure(BankNotFound), 201))).unsafeRunSync())
      code shouldBe 400
      message should startWith("OBP-30001")
    }
  }

  feature("A handler that returns a value that is not a Failure") {

    scenario("is answered 200 with the value", FailureBoxResponse) {
      respond("v5.1.0")(Map("bank_id" -> "a-bank"))._1 shouldBe 200
      respond("v5.1.0")(Full(Map("bank_id" -> "a-bank")))._1 shouldBe 200
    }
  }
}

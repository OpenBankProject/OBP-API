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

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import cats.effect._
import code.api.util.APIUtil.{HTTPParam, ResourceDoc}
import code.api.util.ErrorMessages.{AuthenticatedUserIsRequired, InvalidJsonFormat}
import code.api.util.{AuthHeaderParser, CallContext, RemoteIpUtil, WriteMetricUtil}
import code.util.Helper.MdcLoggable
import code.api.util.newstyle.ViewNewStyle
import com.openbankproject.commons.model.{Bank, BankAccount, BankIdAccountId, CounterpartyTrait, User, View}
import net.liftweb.common.{Box, Empty, Full}
import org.http4s._
import org.http4s.dsl.io._
import org.http4s.headers.`Content-Type`
import org.typelevel.ci.CIString
import org.typelevel.vault.Key

import java.util.{Date, UUID}
import scala.collection.mutable.ArrayBuffer
import scala.concurrent.Future
import scala.language.higherKinds
import code.api.util.http4s.RequestScopeConnection

/**
 * Http4s support utilities for OBP API.
 * 
 * This file contains three main components:
 * 
 * 1. Http4sRequestAttributes: Request attribute management and endpoint helpers
 *    - Stores CallContext in http4s request Vault
 *    - Provides helper methods to simplify endpoint implementations
 *    - Validated entities are stored in CallContext fields
 * 
 * 2. Http4sCallContextBuilder: Builds CallContext from http4s Request[IO]
 *    - Extracts headers, auth params, and request metadata
 *    - Supports DirectLogin, OAuth, and Gateway authentication
 * 
 * 3. ResourceDocMatcher: Matches requests to ResourceDoc entries
 *    - Finds ResourceDoc by HTTP verb and URL pattern
 *    - Extracts path parameters (BANK_ID, ACCOUNT_ID, etc.)
 *    - Attaches ResourceDoc to CallContext for metrics/rate limiting
 */

/**
 * Request attributes and helper methods for http4s endpoints.
 * 
 * CallContext is stored in request attributes using http4s Vault (type-safe key-value store).
 * Validated entities (user, bank, bankAccount, view, counterparty) are stored within CallContext.
 */
object Http4sRequestAttributes {
  
  /**
   * Vault key for storing CallContext in http4s request attributes.
   * CallContext contains request data and validated entities (user, bank, account, view, counterparty).
   */
  val callContextKey: Key[CallContext] =
    Key.newKey[IO, CallContext].unsafeRunSync()(cats.effect.unsafe.IORuntime.global)

  /**
   * Vault key for the traffic note of a request: what inner layers learn about it (its endpoint, its
   * Consumer, a refusal) for TrafficSources, which Http4sApp records once the response is ready.
   * Installed by Http4sApp on every request; bridge hops keep it, because `withUri` keeps attributes.
   */
  val trafficNoteKey: Key[code.telemetry.TrafficSources.Note] =
    Key.newKey[IO, code.telemetry.TrafficSources.Note].unsafeRunSync()(cats.effect.unsafe.IORuntime.global)

  /** The request's traffic note, when Http4sApp installed one (tests that call routes directly have none). */
  def trafficNote(req: Request[IO]): Option[code.telemetry.TrafficSources.Note] = req.attributes.lookup(trafficNoteKey)

  /**
   * Vault key for caching the (already-read) request body across bridge cascade hops.
   *
   * Http4s body streams are single-shot: `request.bodyText.compile.string` drains the stream.
   * Without a cache, the first version's middleware reads the body to build the CallContext;
   * subsequent bridge calls (v400→v310→v300→v220→v210) re-read an empty stream and the
   * eventual handler sees no body. The first `fromRequest` call stores the body as
   * `Some(String)` (POSTs/PUTs) or `None` (GETs/etc.) — later calls return it untouched.
   */
  val cachedBodyKey: Key[Option[String]] =
    Key.newKey[IO, Option[String]].unsafeRunSync()(cats.effect.unsafe.IORuntime.global)

  /**
   * Set on a response whose body is a file's bytes (EndpointHelpers.executeAndRespondBytes), so that
   * ResourceDocMiddleware keeps its Content-Type instead of making it application/json.
   */
  val fileContentResponseKey: Key[Unit] =
    Key.newKey[IO, Unit].unsafeRunSync()(cats.effect.unsafe.IORuntime.global)

  /**
   * Vault key for how the caller's certificate was established — the full PeerTrust.Resolution,
   * from which the CallContext takes certificateTrust (the mode: "direct" / "forwarded" / "none")
   * and certificateTrustDetail (the forwarding proxy's subject DN, or the rejection reason).
   *
   * Both are persisted on the metric row (certificate_trust / certificate_trust_detail), so "why
   * is this TPP suddenly anonymous" is a metrics query rather than a guess at the deployment's
   * trust configuration.
   */
  val callerCertificateTrustKey: Key[code.api.util.PeerTrust.Resolution] =
    Key.newKey[IO, code.api.util.PeerTrust.Resolution].unsafeRunSync()(cats.effect.unsafe.IORuntime.global)

  /**
   * Implicit class that adds .callContext accessor to Request[IO].
   * 
   * Usage:
   * {{{
   * import Http4sRequestAttributes.RequestOps
   * 
   * case req @ GET -> Root / "banks" =>
   *   implicit val cc: CallContext = req.callContext
   *   // Use cc for business logic
   * }}}
   */
  implicit class RequestOps(val req: Request[IO]) extends AnyVal {
    /**
     * Extract CallContext from request attributes.
     * Throws RuntimeException if not found (should never happen with ResourceDocMiddleware).
     */
    def callContext: CallContext = {
      req.attributes.lookup(callContextKey).getOrElse(
        throw new RuntimeException("CallContext not found in request attributes")
      )
    }
  }
  
  /**
   * Helper methods to eliminate boilerplate in endpoint implementations.
   * 
   * These methods handle:
   * - CallContext extraction from request
   * - User/Bank extraction from CallContext
   * - Future execution with IO.fromFuture
   * - JSON serialization with Lift JSON
   * - Ok response creation
   */
  object EndpointHelpers extends MdcLoggable {
    import com.openbankproject.commons.util.JsonAliases.prettyRender
    import org.json4s.{Extraction, Formats}

    // OBP responses are always JSON. Passing a raw String to http4s' Ok/Created uses the
    // default EntityEncoder[String], which sets `Content-Type: text/plain`. Override it so
    // clients (and the strict application/json check in the frontend) see the real type.
    private val jsonContentType = `Content-Type`(MediaType.application.json)

    /**
     * Add the CallContext-derived headers (APIUtil.getHeadersNewStyle): X-Rate-Limit-Limit /
     * -Remaining / -Reset, GatewayLogin, ASPSP-SCA-Approach, pagination Range, mirrored and
     * echoed request headers. RateLimitingUtil.underCallLimits stamps the rate-limit values on
     * the CallContext during ResourceDocMiddleware.authenticate; this is where they reach the
     * client. Lift's futureToResponse did the same for every response.
     */
    def withCallContextHeaders(response: Response[IO])(implicit cc: CallContext): Response[IO] =
      code.api.util.APIUtil.getHeadersNewStyle(Some(cc.toLight)).list.foldLeft(response) {
        case (r, (name, value)) => r.putHeaders(Header.Raw(CIString(name), value))
      }

    /**
     * Renders a handler's result as JSON. On the way it records, for Telemetry, how many items a
     * list response carried. The count is taken from the JSON this method builds for rendering, so
     * the result is not decomposed a second time. What counting does cost, on a list response, is
     * one walk of the list (json4s holds array elements in a linked List, whose size is counted),
     * a registry lookup of the operation's meter, and an atomic update: small next to decomposing
     * and rendering the same list, but not nothing.
     */
    private def renderJson[A](result: A)(implicit formats: Formats, cc: CallContext): String = result match {
      // JSON the handler built earlier is sent as it is
      case rendered: RenderedJson =>
        for (operationId <- cc.operationId; count <- rendered.itemCount)
          code.telemetry.Telemetry.recordResponseItemCount(operationId, count)
        rendered.json
      case _ => renderFreshJson(result)
    }

    /**
     * A response that is already JSON text, such as one joined from parts an endpoint keeps cached,
     * with how many list items it carries for Telemetry. It is sent without being built again.
     */
    case class RenderedJson(json: String, itemCount: Option[Int])

    private def renderFreshJson[A](result: A)(implicit formats: Formats, cc: CallContext): String = {
      val startMillis = System.currentTimeMillis()
      val json = Extraction.decompose(result)
      cc.operationId.foreach(operationId => code.telemetry.Telemetry.recordResponseItems(operationId, json))
      val rendered = prettyRender(json)
      // name the endpoint whose response took long to build
      val tookMillis = System.currentTimeMillis() - startMillis
      if (tookMillis > slowRenderMillis)
        logger.warn(s"renderJson says: building the response of ${cc.operationId.getOrElse(cc.url)} took $tookMillis ms")
      rendered
    }

    /**
     * A handler that returns a Failure Box as its value, instead of throwing it, is answered with the
     * error the Failure carries, exactly as if it had been thrown: the status of its APIFailureNewStyle
     * when it has one, otherwise the status ErrorResponseConverter gives its message. Without this,
     * the Failure would be rendered as the body of a 200 or 201. A (Failure, status) pair is treated
     * the same way. Every other value is passed on unchanged.
     */
    private[http4s] def failureBoxAsError[A](result: Either[Throwable, A]): Either[Throwable, A] = {
      def asError(failure: net.liftweb.common.Failure): Throwable =
        scala.util.Try(code.api.util.APIUtil.fullBoxOrException(failure)).failed
          .getOrElse(new RuntimeException(failure.msg))
      result match {
        case Right(failure: net.liftweb.common.Failure) => Left(asError(failure))
        case Right((failure: net.liftweb.common.Failure, _)) => Left(asError(failure))
        case other => other
      }
    }

    private val slowRenderMillis = 5000L

    // build the JSON in a fiber of its own, so the time limit can still answer
    private def renderJsonApart[A](result: A)(implicit formats: Formats, cc: CallContext): IO[String] =
      IO.blocking(renderJson(result)).start.flatMap(_.joinWithNever)

    private def toJsonOk[A](result: A)(implicit formats: Formats, cc: CallContext): IO[Response[IO]] =
      renderJsonApart(result).flatMap(jsonString => Ok(jsonString, jsonContentType).map(withCallContextHeaders))

    /**
     * Write endpoint metric and log timing after the response is built.
     * Stamps endTime and httpCode onto the CallContext before converting to light form.
     */
    // Metric recording runs on the blocking threadpool (IO.blocking) so that
    // synchronous logger/DB writes do not steal cats-effect compute threads.
    // Not fired as a background fiber: response waits for metric to be written,
    // matching v6 behaviour and avoiding unbounded concurrent H2 write contention.
    private def recordMetric(responseBody: Any, response: Response[IO])(implicit cc: CallContext): IO[Unit] =
      IO(WriteMetricUtil.recordConsumerLastCall(cc.consumer.map(_.consumerId).toOption, cc.startTime)) >>
      (if (!code.metrics.MetricsProps.writeMetrics) IO.unit
      else IO.blocking {
        val endTime = new Date()
        val duration = cc.startTime.map(s => endTime.getTime - s.getTime).getOrElse(-1L)
        val ccLight = cc.copy(httpCode = Some(response.status.code), endTime = Some(endTime)).toLight
        logger.info(s"Endpoint (${cc.verb}) ${cc.url} returned ${response.status.code}, took $duration Milliseconds")
        // the metric keeps the JSON text of a pre-built response, not its wrapper
        val body = responseBody match {
          case rendered: RenderedJson => rendered.json
          case other => other
        }
        WriteMetricUtil.writeEndpointMetric(body, Some(ccLight))
      })

    /**
     * This records the endpoint metric for a response that was built outside these helpers, such as
     * the handler of a Dynamic Resource Doc, which builds its own Response. Every other endpoint gets
     * its metric from the helper it runs in; without this, calls to those handlers left no metric row.
     *
     * The body is read only when metrics are written at all. Those handlers build their bodies from
     * in-memory strings, so reading it here does not consume what the client receives.
     */
    def recordMetricFor(response: Response[IO])(implicit cc: CallContext): IO[Response[IO]] =
      if (!code.metrics.MetricsProps.writeMetrics)
        IO(WriteMetricUtil.recordConsumerLastCall(cc.consumer.map(_.consumerId).toOption, cc.startTime)).as(response)
      else response.bodyText.compile.string.flatMap { text =>
        val body: Any = scala.util.Try(com.openbankproject.commons.util.JsonAliases.parse(text)).getOrElse(text)
        recordMetric(body, response)
      }.as(response)

    /**
     * Execute Future-based business logic and return JSON response.
     * Returns 200 OK on success, converts errors via ErrorResponseConverter.
     */
    def executeAndRespond[A](req: Request[IO])(f: CallContext => Future[A])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      RequestScopeConnection.fromFuture(f(cc)).attempt.map(failureBoxAsError).flatMap {
        case Right(result) => toJsonOk(result).flatTap(recordMetric(result, _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /** A file's bytes and what to send with them; see [[executeAndRespondBytes]]. */
    case class BytesResponse(bytes: Array[Byte], mediaType: MediaType, fileName: String, inline: Boolean,
                             etag: String, cacheControl: String, metricSummary: Map[String, Any])

    /**
     * Execute Future-based business logic that returns a file's bytes rather than JSON: 200 with the
     * file's own Content-Type. Errors are JSON, converted via ErrorResponseConverter, as everywhere else.
     *
     * The bytes may come from anyone, so the response stops a browser treating them as anything other
     * than the declared type: X-Content-Type-Options nosniff, and a sandbox Content-Security-Policy so a
     * document opened from this origin cannot run scripts. The metric records metricSummary, never the bytes.
     */
    def executeAndRespondBytes(req: Request[IO])(f: CallContext => Future[BytesResponse]): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      RequestScopeConnection.fromFuture(f(cc)).attempt.map(failureBoxAsError).flatMap {
        case Right(file) =>
          val disposition = (if (file.inline) "inline" else "attachment") +
            "; filename=\"" + file.fileName.replaceAll("[\"\\\\\r\n]", "_") + "\""
          val response = Response[IO](Status.Ok)
            .withEntity(file.bytes)
            .withContentType(`Content-Type`(file.mediaType))
            .putHeaders(
              Header.Raw(CIString("Content-Disposition"), disposition),
              Header.Raw(CIString("X-Content-Type-Options"), "nosniff"),
              Header.Raw(CIString("Content-Security-Policy"), "sandbox; default-src 'none'"),
              Header.Raw(CIString("ETag"), "\"" + file.etag + "\""),
              Header.Raw(CIString("Cache-Control"), file.cacheControl))
          IO.pure(withCallContextHeaders(response).withAttribute(Http4sRequestAttributes.fileContentResponseKey, ()))
            .flatTap(recordMetric(file.metricSummary, _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /** [[executeAndRespondBytes]] for a validated User. */
    def withUserBytes(req: Request[IO])(f: (User, CallContext) => Future[BytesResponse]): IO[Response[IO]] =
      executeAndRespondBytes(req) { cc =>
        cc.user.toOption match {
          case Some(user) => f(user, cc)
          case None => Future.failed(new RuntimeException(AuthenticatedUserIsRequired))
        }
      }

    /**
     * Execute business logic requiring validated User.
     * Returns 200 OK on success, converts errors via ErrorResponseConverter.
     */
    def withUser[A](req: Request[IO])(f: (User, CallContext) => Future[A])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      val io = for {
        user <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
        result <- RequestScopeConnection.fromFuture(f(user, cc))
      } yield result
      io.attempt.map(failureBoxAsError).flatMap {
        case Right(result) => toJsonOk(result).flatTap(recordMetric(result, _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Execute business logic requiring validated Bank.
     * Returns 200 OK on success, converts errors via ErrorResponseConverter.
     */
    def withBank[A](req: Request[IO])(f: (Bank, CallContext) => Future[A])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      val io = for {
        bank <- IO.fromOption(cc.bank)(new RuntimeException("Bank not found in CallContext"))
        result <- RequestScopeConnection.fromFuture(f(bank, cc))
      } yield result
      io.attempt.map(failureBoxAsError).flatMap {
        case Right(result) => toJsonOk(result).flatTap(recordMetric(result, _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Execute business logic requiring both User and Bank.
     * Returns 200 OK on success, converts errors via ErrorResponseConverter.
     */
    def withUserAndBank[A](req: Request[IO])(f: (User, Bank, CallContext) => Future[A])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      val io = for {
        user <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
        bank <- IO.fromOption(cc.bank)(new RuntimeException("Bank not found in CallContext"))
        result <- RequestScopeConnection.fromFuture(f(user, bank, cc))
      } yield result
      io.attempt.map(failureBoxAsError).flatMap {
        case Right(result) => toJsonOk(result).flatTap(recordMetric(result, _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Execute business logic requiring both User and Bank, without a typed body.
     * Returns 201 Created on success, converts errors via ErrorResponseConverter.
     */
    def withUserAndBankCreated[A](req: Request[IO])(f: (User, Bank, CallContext) => Future[A])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      val io = for {
        user   <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
        bank   <- IO.fromOption(cc.bank)(new RuntimeException("Bank not found in CallContext"))
        result <- RequestScopeConnection.fromFuture(f(user, bank, cc))
      } yield result
      io.attempt.map(failureBoxAsError).flatMap {
        case Right(result) =>
          renderJsonApart(result).flatMap(jsonString =>
            Created(jsonString, jsonContentType).map(withCallContextHeaders)).flatTap(recordMetric(result, _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Parse the request body from CallContext into type B.
     * Returns Left(error message) if body is absent or not valid JSON for B.
     */
    private def parseBody[B](cc: CallContext)(implicit formats: Formats, classTag: scala.reflect.ClassTag[B]): Either[String, B] =
      cc.httpBody match {
        case None | Some("") => Left(s"$InvalidJsonFormat Missing request body.")
        case Some(raw) =>
          scala.util.Try(com.openbankproject.commons.util.JsonAliases.parse(raw).extractAs[B]).toEither.left.map(_ => s"$InvalidJsonFormat ${classTag.runtimeClass.getSimpleName}")
      }

    /**
     * Execute POST/PUT business logic with JSON body parsing.
     * Returns 200 OK on success, 400 on body parse failure, converts errors via ErrorResponseConverter.
     */
    def executeFutureWithBody[B, A](req: Request[IO])(f: (B, CallContext) => Future[A])(implicit formats: Formats, classTag: scala.reflect.ClassTag[B]): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      parseBody[B](cc) match {
        case Left(msg)   => ErrorResponseConverter.createErrorResponse(400, msg, cc).flatTap(recordMetric(msg, _))
        case Right(body) =>
          RequestScopeConnection.fromFuture(f(body, cc)).attempt.map(failureBoxAsError).flatMap {
            case Right(result) => toJsonOk(result).flatTap(recordMetric(result, _))
            case Left(err)     => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
          }
      }
    }

    /**
     * Execute POST business logic with JSON body parsing.
     * Returns 201 Created on success, 400 on body parse failure, converts errors via ErrorResponseConverter.
     */
    def executeFutureWithBodyCreated[B, A](req: Request[IO])(f: (B, CallContext) => Future[A])(implicit formats: Formats, classTag: scala.reflect.ClassTag[B]): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      parseBody[B](cc) match {
        case Left(msg)   => ErrorResponseConverter.createErrorResponse(400, msg, cc).flatTap(recordMetric(msg, _))
        case Right(body) =>
          RequestScopeConnection.fromFuture(f(body, cc)).attempt.map(failureBoxAsError).flatMap {
            case Right(result) =>
              renderJsonApart(result).flatMap(jsonString =>
                Created(jsonString, jsonContentType).map(withCallContextHeaders)).flatTap(recordMetric(result, _))
            case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
          }
      }
    }

    /**
     * Execute POST/PUT business logic with JSON body parsing, requiring validated User.
     * Returns 200 OK on success, 400 on body parse failure, converts errors via ErrorResponseConverter.
     */
    def withUserAndBody[B, A](req: Request[IO])(f: (User, B, CallContext) => Future[A])(implicit formats: Formats, classTag: scala.reflect.ClassTag[B]): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      parseBody[B](cc) match {
        case Left(msg) => ErrorResponseConverter.createErrorResponse(400, msg, cc).flatTap(recordMetric(msg, _))
        case Right(body) =>
          val io = for {
            user   <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
            result <- RequestScopeConnection.fromFuture(f(user, body, cc))
          } yield result
          io.attempt.map(failureBoxAsError).flatMap {
            case Right(result) => toJsonOk(result).flatTap(recordMetric(result, _))
            case Left(err)     => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
          }
      }
    }

    /**
     * Execute POST business logic with JSON body parsing, requiring validated User.
     * Returns 201 Created on success, 400 on body parse failure, converts errors via ErrorResponseConverter.
     */
    def withUserAndBodyCreated[B, A](req: Request[IO])(f: (User, B, CallContext) => Future[A])(implicit formats: Formats, classTag: scala.reflect.ClassTag[B]): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      parseBody[B](cc) match {
        case Left(msg) => ErrorResponseConverter.createErrorResponse(400, msg, cc).flatTap(recordMetric(msg, _))
        case Right(body) =>
          val io = for {
            user   <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
            result <- RequestScopeConnection.fromFuture(f(user, body, cc))
          } yield result
          io.attempt.map(failureBoxAsError).flatMap {
            case Right(result) =>
              renderJsonApart(result).flatMap(jsonString =>
                Created(jsonString, jsonContentType).map(withCallContextHeaders)).flatTap(recordMetric(result, _))
            case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
          }
      }
    }

    /**
     * Execute POST/PUT business logic with JSON body parsing, requiring validated User and Bank.
     * Returns 200 OK on success, 400 on body parse failure, converts errors via ErrorResponseConverter.
     */
    def withUserAndBankAndBody[B, A](req: Request[IO])(f: (User, Bank, B, CallContext) => Future[A])(implicit formats: Formats, classTag: scala.reflect.ClassTag[B]): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      parseBody[B](cc) match {
        case Left(msg) => ErrorResponseConverter.createErrorResponse(400, msg, cc).flatTap(recordMetric(msg, _))
        case Right(body) =>
          val io = for {
            user   <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
            bank   <- IO.fromOption(cc.bank)(new RuntimeException("Bank not found in CallContext"))
            result <- RequestScopeConnection.fromFuture(f(user, bank, body, cc))
          } yield result
          io.attempt.map(failureBoxAsError).flatMap {
            case Right(result) => toJsonOk(result).flatTap(recordMetric(result, _))
            case Left(err)     => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
          }
      }
    }

    /**
     * Execute POST business logic with JSON body parsing, requiring validated User and Bank.
     * Returns 201 Created on success, 400 on body parse failure, converts errors via ErrorResponseConverter.
     */
    def withUserAndBankAndBodyCreated[B, A](req: Request[IO])(f: (User, Bank, B, CallContext) => Future[A])(implicit formats: Formats, classTag: scala.reflect.ClassTag[B]): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      parseBody[B](cc) match {
        case Left(msg) => ErrorResponseConverter.createErrorResponse(400, msg, cc).flatTap(recordMetric(msg, _))
        case Right(body) =>
          val io = for {
            user   <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
            bank   <- IO.fromOption(cc.bank)(new RuntimeException("Bank not found in CallContext"))
            result <- RequestScopeConnection.fromFuture(f(user, bank, body, cc))
          } yield result
          io.attempt.map(failureBoxAsError).flatMap {
            case Right(result) =>
              renderJsonApart(result).flatMap(jsonString =>
                Created(jsonString, jsonContentType).map(withCallContextHeaders)).flatTap(recordMetric(result, _))
            case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
          }
      }
    }

    /**
     * Execute business logic requiring validated User and BankAccount (URL must contain ACCOUNT_ID).
     * Returns 200 OK on success, converts errors via ErrorResponseConverter.
     */
    def withBankAccount[A](req: Request[IO])(f: (User, BankAccount, CallContext) => Future[A])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      val io = for {
        user        <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
        bankAccount <- IO.fromOption(cc.bankAccount)(new RuntimeException("BankAccount not found in CallContext"))
        result      <- RequestScopeConnection.fromFuture(f(user, bankAccount, cc))
      } yield result
      io.attempt.map(failureBoxAsError).flatMap {
        case Right(result) => toJsonOk(result).flatTap(recordMetric(result, _))
        case Left(err)     => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Like withBankAccount, but first requires one of the user's views on the account
     * (including views a consent grants) to have the given permission, else 403.
     */
    def withAccountPermission[A](req: Request[IO], permission: String)(f: (User, BankAccount, View, CallContext) => Future[A])(implicit formats: Formats): IO[Response[IO]] = {
      import com.openbankproject.commons.ExecutionContext.Implicits.global
      withBankAccount(req) { (user, account, cc) =>
        ViewNewStyle.checkAccountPermission(user, BankIdAccountId(account.bankId, account.accountId), permission, Some(cc))
          .flatMap(view => f(user, account, view, cc))
      }
    }

    /**
     * Execute POST business logic requiring validated User, BankAccount, and View (URL must contain VIEW_ID).
     * Returns 201 Created on success, converts errors via ErrorResponseConverter.
     */
    def withViewCreated[A](req: Request[IO])(f: (User, BankAccount, View, CallContext) => Future[A])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      val io = for {
        user        <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
        bankAccount <- IO.fromOption(cc.bankAccount)(new RuntimeException("BankAccount not found in CallContext"))
        view        <- IO.fromOption(cc.view)(new RuntimeException("View not found in CallContext"))
        result      <- RequestScopeConnection.fromFuture(f(user, bankAccount, view, cc))
      } yield result
      io.attempt.map(failureBoxAsError).flatMap {
        case Right(result) =>
          renderJsonApart(result).flatMap(jsonString =>
            Created(jsonString, jsonContentType).map(withCallContextHeaders)).flatTap(recordMetric(result, _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Execute POST business logic with JSON body parsing, requiring validated User, BankAccount, and View.
     * Returns 201 Created on success, 400 on body parse failure, converts errors via ErrorResponseConverter.
     */
    def withViewAndBodyCreated[B, A](req: Request[IO])(f: (User, BankAccount, View, B, CallContext) => Future[A])(implicit formats: Formats, classTag: scala.reflect.ClassTag[B]): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      parseBody[B](cc) match {
        case Left(msg) => ErrorResponseConverter.createErrorResponse(400, msg, cc).flatTap(recordMetric(msg, _))
        case Right(body) =>
          val io = for {
            user        <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
            bankAccount <- IO.fromOption(cc.bankAccount)(new RuntimeException("BankAccount not found in CallContext"))
            view        <- IO.fromOption(cc.view)(new RuntimeException("View not found in CallContext"))
            result      <- RequestScopeConnection.fromFuture(f(user, bankAccount, view, body, cc))
          } yield result
          io.attempt.map(failureBoxAsError).flatMap {
            case Right(result) =>
              renderJsonApart(result).flatMap(jsonString =>
                Created(jsonString, jsonContentType).map(withCallContextHeaders)).flatTap(recordMetric(result, _))
            case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
          }
      }
    }

    /**
     * Execute business logic requiring validated User, BankAccount, and View (URL must contain VIEW_ID).
     * Returns 200 OK on success, converts errors via ErrorResponseConverter.
     */
    def withView[A](req: Request[IO])(f: (User, BankAccount, View, CallContext) => Future[A])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      val io = for {
        user        <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
        bankAccount <- IO.fromOption(cc.bankAccount)(new RuntimeException("BankAccount not found in CallContext"))
        view        <- IO.fromOption(cc.view)(new RuntimeException("View not found in CallContext"))
        result      <- RequestScopeConnection.fromFuture(f(user, bankAccount, view, cc))
      } yield result
      io.attempt.map(failureBoxAsError).flatMap {
        case Right(result) => toJsonOk(result).flatTap(recordMetric(result, _))
        case Left(err)     => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Execute business logic requiring validated User, BankAccount, View, and Counterparty (URL must contain COUNTERPARTY_ID).
     * Returns 200 OK on success, converts errors via ErrorResponseConverter.
     */
    def withCounterparty[A](req: Request[IO])(f: (User, BankAccount, View, CounterpartyTrait, CallContext) => Future[A])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      val io = for {
        user         <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
        bankAccount  <- IO.fromOption(cc.bankAccount)(new RuntimeException("BankAccount not found in CallContext"))
        view         <- IO.fromOption(cc.view)(new RuntimeException("View not found in CallContext"))
        counterparty <- IO.fromOption(cc.counterparty)(new RuntimeException("Counterparty not found in CallContext"))
        result       <- RequestScopeConnection.fromFuture(f(user, bankAccount, view, counterparty, cc))
      } yield result
      io.attempt.map(failureBoxAsError).flatMap {
        case Right(result) => toJsonOk(result).flatTap(recordMetric(result, _))
        case Left(err)     => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Execute Future-based business logic with error handling.
     * Returns 200 OK on success, converts errors via ErrorResponseConverter.
     * Takes a by-name Future (caller manages CallContext themselves).
     */
    def executeFuture[A](req: Request[IO])(f: => Future[A])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      RequestScopeConnection.fromFuture(f).attempt.map(failureBoxAsError).flatMap {
        case Right(result) => toJsonOk(result).flatTap(recordMetric(result, _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Execute Future-based business logic with error handling.
     * Returns 201 Created on success, converts errors via ErrorResponseConverter.
     */
    def executeFutureCreated[A](req: Request[IO])(f: => Future[A])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      RequestScopeConnection.fromFuture(f).attempt.map(failureBoxAsError).flatMap {
        case Right(result) =>
          renderJsonApart(result).flatMap(jsonString =>
            Created(jsonString, jsonContentType).map(withCallContextHeaders)).flatTap(recordMetric(result, _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Like [[executeFutureCreated]], and the 201 also carries a Location header naming the created resource,
     * as `location` finds it in the result; no header when it finds none. Berlin Group's creating calls
     * need it (NextGenPSD2 IG 1.3.12 gives Location as mandatory on payment initiation, consent creation and
     * signing basket creation).
     */
    def executeFutureCreatedAt[A](req: Request[IO])(f: => Future[A])(location: A => Option[String])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      RequestScopeConnection.fromFuture(f).attempt.map(failureBoxAsError).flatMap {
        case Right(result) =>
          renderJsonApart(result).flatMap(jsonString => Created(jsonString, jsonContentType))
            .map(response => location(result).fold(response)(path => response.putHeaders(Header.Raw(CIString("Location"), path))))
            .map(withCallContextHeaders).flatTap(recordMetric(result, _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Execute Future-based business logic that returns a (result, statusCode) pair, rendering the
     * result JSON with the caller-supplied HTTP status. Converts errors via ErrorResponseConverter.
     *
     * Used by the native dynamic-endpoint proxy (code.api.dynamic.endpoint.Http4sDynamicEndpoint),
     * where the status code is dynamic — it comes from the backend connector / obp_mock response
     * (the `code` field), not a fixed 200/201. The caller has already built and attached the
     * CallContext (auth/role checks run inside `f`); on a thrown auth/role failure the `.attempt`
     * branch renders the correct 401/403 via ErrorResponseConverter, exactly like the other helpers.
     */
    def executeFutureWithStatus[A](req: Request[IO])(f: => Future[(A, Int)])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      RequestScopeConnection.fromFuture(f).attempt.map(failureBoxAsError).flatMap {
        case Right((result, code)) =>
          val status = Status.fromInt(code).getOrElse(Status.Ok)
          renderJsonApart(result).map(jsonString =>
            withCallContextHeaders(Response[IO](status).withEntity(jsonString).withContentType(jsonContentType))).flatTap(recordMetric(result, _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Execute business logic requiring validated User that returns a (result, statusCode) pair.
     * A 204 renders with no body; any other status renders the result as JSON. Used by write
     * endpoints that answer 201/200/204 when applied directly and 202 Accepted when maker/checker
     * queues the change as a DynamicChangeRequest instead.
     */
    def withUserAndStatus[A](req: Request[IO])(f: (User, CallContext) => Future[(A, Int)])(implicit formats: Formats): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      val io = for {
        user   <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
        result <- RequestScopeConnection.fromFuture(f(user, cc))
      } yield result
      io.attempt.map(failureBoxAsError).flatMap {
        case Right((_, 204)) => NoContent().map(withCallContextHeaders).flatTap(recordMetric("", _))
        case Right((result, code)) =>
          val status = Status.fromInt(code).getOrElse(Status.Ok)
          renderJsonApart(result).map(jsonString =>
            withCallContextHeaders(Response[IO](status).withEntity(jsonString).withContentType(jsonContentType))).flatTap(recordMetric(result, _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Execute DELETE business logic (no auth required).
     * Returns 204 No Content on success, converts errors via ErrorResponseConverter.
     */
    def executeDelete(req: Request[IO])(f: CallContext => Future[_]): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      RequestScopeConnection.fromFuture(f(cc)).attempt.map(failureBoxAsError).flatMap {
        case Right(_)  => NoContent().map(withCallContextHeaders).flatTap(recordMetric("", _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Execute DELETE business logic requiring validated User.
     * Returns 204 No Content on success, converts errors via ErrorResponseConverter.
     */
    def withUserDelete(req: Request[IO])(f: (User, CallContext) => Future[_]): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      val io = for {
        user   <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
        result <- RequestScopeConnection.fromFuture(f(user, cc))
      } yield result
      io.attempt.map(failureBoxAsError).flatMap {
        case Right(_)  => NoContent().map(withCallContextHeaders).flatTap(recordMetric("", _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }

    /**
     * Execute DELETE business logic requiring validated User and Bank.
     * Returns 204 No Content on success, converts errors via ErrorResponseConverter.
     */
    def withUserAndBankDelete(req: Request[IO])(f: (User, Bank, CallContext) => Future[_]): IO[Response[IO]] = {
      implicit val cc: CallContext = req.callContext
      val io = for {
        user   <- IO.fromOption(cc.user.toOption)(new RuntimeException(AuthenticatedUserIsRequired))
        bank   <- IO.fromOption(cc.bank)(new RuntimeException("Bank not found in CallContext"))
        result <- RequestScopeConnection.fromFuture(f(user, bank, cc))
      } yield result
      io.attempt.map(failureBoxAsError).flatMap {
        case Right(_)  => NoContent().map(withCallContextHeaders).flatTap(recordMetric("", _))
        case Left(err) => ErrorResponseConverter.toHttp4sResponse(err, cc).flatTap(recordMetric(err.getMessage, _))
      }
    }
  }
}

/**
 * Builds shared CallContext from http4s Request[IO].
 * 
 * This builder extracts all necessary request data and populates the shared CallContext,
 * enabling the existing authentication and validation code to work with http4s requests.
 */
object Http4sCallContextBuilder {
  
  /**
   * Build CallContext from http4s Request[IO]
   * Populates all fields needed by getUserAndSessionContextFuture
   * 
   * @param request The http4s request
   * @param apiVersion The API version string (e.g., "v7.0.0")
   * @return IO[CallContext] with all request data populated
   */
  def fromRequest(request: Request[IO], apiVersion: String): IO[CallContext] = {
    val noBody = Set(Method.GET, Method.DELETE, Method.HEAD, Method.OPTIONS)
    for {
      body <- request.attributes.lookup(Http4sRequestAttributes.cachedBodyKey) match {
        case Some(cached) => IO.pure(cached)
        case None =>
          if (noBody.contains(request.method)) IO.pure(None)
          else request.bodyText.compile.string.map(s => if (s.isEmpty) None else Some(s))
      }
    } yield CallContext(
      url = request.uri.renderString,
      domainApiUrl = request.attributes.lookup(code.api.dynamic.domainapi.DomainApiPaths.domainApiCallKey).map(_.calledUrl),
      forwardedFor = RemoteIpUtil.forwardedForPath(
        request.remoteAddr.map(_.toUriString).getOrElse(""),
        requestHeaderValues(request, "X-Forwarded-For")
      ),
      verb = request.method.name,
      implementedInVersion = apiVersion,
      correlationId = extractCorrelationId(request),
      ipAddress = extractIpAddress(request),
      requestHeaders = extractHeaders(request),
      certificateTrust = request.attributes.lookup(Http4sRequestAttributes.callerCertificateTrustKey).map(_.mode),
      certificateTrustDetail = request.attributes.lookup(Http4sRequestAttributes.callerCertificateTrustKey).flatMap(_.detail),
      httpBody = body,
      authReqHeaderField = extractAuthHeader(request),
      directLoginParams = extractDirectLoginParams(request),
      startTime = Some(new Date())
    )
  }
  
  /**
   * Extract headers from http4s request and convert to List[HTTPParam]
   */
  private def extractHeaders(request: Request[IO]): List[HTTPParam] = {
    request.headers.headers.map { h =>
      HTTPParam(h.name.toString, List(h.value))
    }.toList
  }
  
  /**
   * Extract correlation ID from X-Request-ID header or generate a new UUID
   */
  private def extractCorrelationId(request: Request[IO]): String = {
    request.headers.get(CIString("X-Request-ID"))
      .map(_.head.value)
      .getOrElse(UUID.randomUUID().toString)
  }
  
  /**
   * Extract the trusted client IP. Defaults to the immediate socket peer; consults a
   * forwarded-for header only when `trust.proxy.enabled = true`. See [[RemoteIpUtil]].
   */
  /** The trusted client IP for a request, as CallContext.ipAddress would carry it. Public so
   *  request-level middleware (SelfServiceRateLimitMiddleware) keys on the same value. */
  def clientIp(request: Request[IO]): String = extractIpAddress(request)

  /** How the request's client address was decided (for TrafficSources and Deployment Checks). */
  def clientIpResolution(request: Request[IO]): RemoteIpUtil.Resolution =
    RemoteIpUtil.resolve(
      request.remoteAddr.map(_.toUriString).getOrElse(""),
      name => requestHeaderValues(request, name)
    )

  /** A request header's value. A header sent on several lines is joined in order, so an
   *  X-Forwarded-For line the client wrote cannot hide the lines the proxies added after it. */
  private def requestHeaderValues(request: Request[IO], name: String): Option[String] =
    request.headers.get(CIString(name)).map(_.toList.map(_.value).mkString(", "))

  private def extractIpAddress(request: Request[IO]): String = clientIpResolution(request).clientIp
  
  /**
   * Extract Authorization header value as Box[String]
   */
  private def extractAuthHeader(request: Request[IO]): Box[String] = {
    request.headers.get(CIString("Authorization"))
      .map(h => Full(h.head.value))
      .getOrElse(Empty)
  }
  
  /**
   * Extract DirectLogin header parameters if present.
   * Supports two formats:
   * 1. New format (2021): `DirectLogin: token=xxx`                  (dedicated header)
   * 2. Old format (deprecated): `Authorization: DirectLogin token=xxx`
   *
   * Delegates the actual parsing of header values to [[AuthHeaderParser]] so
   * it stays consistent with other transports (e.g. gRPC).
   */
  private def extractDirectLoginParams(request: Request[IO]): Map[String, String] = {
    // Try new format first: DirectLogin header
    request.headers.get(CIString("DirectLogin"))
      .map(h => AuthHeaderParser.parseDirectLoginHeader(h.head.value))
      .getOrElse {
        // Fall back to old format: Authorization: DirectLogin token=xxx
        request.headers.get(CIString("Authorization"))
          .filter(_.head.value.contains("DirectLogin"))
          .map(h => AuthHeaderParser.parseDirectLoginHeader(h.head.value))
          .getOrElse(Map.empty)
      }
  }

}

/**
 * Selects the ResourceDoc of the http4s route that serves a request, and reads the path parameters
 * the middleware validates (BANK_ID, ACCOUNT_ID, VIEW_ID, COUNTERPARTY_ID) from the doc's template.
 *
 * A doc is never chosen by comparing the request URL with its template: the template is documentation
 * (resource-docs, Swagger), and which route serves a request is asked of the routes themselves.
 */
object ResourceDocMatcher extends code.util.Helper.MdcLoggable {

  // API prefix pattern: /<urlPrefix>/v<version> — handles both OBP (/obp/vX.X.X) and BG (/berlin-group/v1.3)
  private val apiPrefixPattern = """^/[^/]+/v[\d.]+""".r

  /** A doc that carries its route, with the docs of the same bucket that share that route. */
  final case class RouteBoundDoc(
    doc: ResourceDoc,
    route: code.api.util.APIUtil.Http4sRoutePF,
    sharingTheRoute: List[ResourceDoc]
  )

  /**
   * The docs that carry their route, by (VERB, apiVersion) and in the order given. A request is only
   * put to the routes of its own verb and version, and which docs share a route is worked out once
   * here instead of on every request.
   */
  final case class RouteIndex(byVerbAndVersion: Map[(String, String), List[RouteBoundDoc]])

  private def routeOf(doc: ResourceDoc): Option[code.api.util.APIUtil.Http4sRoutePF] =
    doc.http4sPartialFunction.flatMap(handler => Option(handler)).flatMap(_.route)

  /**
   * The docs in the order their routes are tried: the order the middleware must select from, so the doc
   * that validates a request is the doc of the route that runs it. Docs that share a route stay together,
   * in registration order.
   *
   * A doc whose route is not in `routesInOrder` is an error (a route left out of the chain would never be
   * served, or served without its doc's checks), unless it is named in `outsideTheChain`: routes that are
   * deliberately run before the middleware, and so have no place in the order it selects from. A doc
   * with no route at all documents an endpoint served somewhere else (the message-docs Swagger is served
   * by Http4sResourceDocs); it is left out, because there is nothing for the middleware to validate it against.
   */
  def orderByRoutes(
    docs: Iterable[ResourceDoc],
    routesInOrder: Iterable[code.api.util.APIUtil.Http4sHandler],
    outsideTheChain: Iterable[code.api.util.APIUtil.Http4sHandler] = Nil
  ): ArrayBuffer[ResourceDoc] = {
    // Routes are compared by identity: an alias of a route (`val b = a`) is the same route.
    def keyOf(h: code.api.util.APIUtil.Http4sHandler): AnyRef = h.routes
    val position = new java.util.IdentityHashMap[AnyRef, Integer]()
    routesInOrder.zipWithIndex.foreach { case (h, i) => if (!position.containsKey(keyOf(h))) position.put(keyOf(h), i) }
    val outside = new java.util.IdentityHashMap[AnyRef, Boolean]()
    outsideTheChain.foreach(h => outside.put(keyOf(h), true))
    val withRoute = docs.toSeq.filter(_.http4sPartialFunction.exists(_ != null))
    val kept = withRoute.filterNot(doc => outside.containsKey(keyOf(doc.http4sPartialFunction.get)))
    val missing = kept.filterNot(doc => position.containsKey(keyOf(doc.http4sPartialFunction.get)))
    if (missing.nonEmpty)
      throw new IllegalStateException(
        "ResourceDocs whose route is not in the route chain: " +
          missing.map(d => s"${d.partialFunctionName} (${d.requestVerb} ${d.requestUrl})").mkString(", "))
    ArrayBuffer(kept.sortBy(doc => position.get(keyOf(doc.http4sPartialFunction.get)).intValue): _*)
  }

  /** The API version a request path is for: the segment after the API prefix, as in the route index. */
  private def apiVersionOf(pathString: String): String =
    pathString.split("/").filter(_.nonEmpty).drop(1).headOption.getOrElse("")

  /**
   * Build the index [[selectByRoute]] uses. Call this once, at middleware construction; docs without a
   * route are left out.
   */
  def buildRouteIndex(docs: Iterable[ResourceDoc]): RouteIndex = {
    val bound = docs.toList.flatMap(doc => routeOf(doc).map(doc -> _))
    val buckets = bound.groupBy { case (doc, _) => (doc.requestVerb.toUpperCase, doc.implementedInApiVersion.apiShortVersion) }
    RouteIndex(buckets.map { case (key, inBucket) =>
      key -> inBucket.map { case (doc, route) =>
        RouteBoundDoc(doc, route, inBucket.collect { case (other, otherRoute) if otherRoute eq route => other })
      }
    })
  }

  /**
   * Select the ResourceDoc of the route that serves `req`.
   *
   * A ResourceDoc whose `http4sPartialFunction` is an [[code.api.util.APIUtil.Http4sRoute]] carries
   * the pattern match of its handler, so the request is put to that match instead of being compared
   * with the doc's URL template. The doc that comes back is the doc of the route that will run,
   * whatever the template says, and nothing about a segment has to be guessed to be a placeholder
   * or a fixed word.
   *
   * Only the routes of the request's verb and API version are asked, in the order the docs were given,
   * which must be the order the routes are tried in when a request could be served by more than one.
   * Several docs may share one route (a handler that serves every transaction-request type has a doc
   * per type); the segments the request has in common with each doc's template then tell them apart.
   * When no doc has a word of the request (an empty segment, a type that has no doc of its own) the
   * first of them is used: the request is served by that handler either way, so it is still validated
   * under the roles and errors of the endpoint that serves it rather than run with no validation.
   */
  def selectByRoute(req: Request[IO], index: RouteIndex): Option[ResourceDoc] = {
    val key = (req.method.name.toUpperCase, apiVersionOf(req.uri.path.renderString))
    index.byVerbAndVersion.getOrElse(key, Nil)
      .find(_.route.isDefinedAt(req))
      .map { first =>
        if (first.sharingTheRoute.size <= 1) first.doc
        else {
          // The docs that share this route differ in a fixed word of the URL (a transaction-request type,
          // an SCA method). The request carries that word as it is, so the doc that agrees with the request
          // in the most segments is the doc the request is for; a word no doc has leaves them all level and
          // the first doc is used.
          val requestSegments = apiPrefixPattern.replaceFirstIn(req.uri.path.renderString, "").split("/").filter(_.nonEmpty)
          def agreement(doc: ResourceDoc): Int =
            doc.requestUrl.split("/").filter(_.nonEmpty).zip(requestSegments).count { case (template, actual) => template == actual }
          first.sharingTheRoute.maxBy(agreement)
        }
      }
  }

  /** Select by route from docs that have not been indexed; builds the index on every call, so use it for tests. */
  def selectByRoute(req: Request[IO], docs: Iterable[ResourceDoc]): Option[ResourceDoc] =
    selectByRoute(req, buildRouteIndex(docs))

  /**
   * Extract path parameters from the selected ResourceDoc
   *
   * @param path Request path
   * @param resourceDoc Matched ResourceDoc
   * @return Map with keys: BANK_ID, ACCOUNT_ID, VIEW_ID, COUNTERPARTY_ID (if present)
   */
  /** The path parameters the middleware validates; any other capitalised word in a template is documentation. */
  private val pathParamNames = Set("BANK_ID", "ACCOUNT_ID", "VIEW_ID", "COUNTERPARTY_ID")

  def extractPathParams(
    path: Uri.Path,
    resourceDoc: ResourceDoc
  ): Map[String, String] = {
    val pathString = path.renderString
    // Strip the API prefix (/obp/vX.X.X) from the path for matching
    val strippedPath = apiPrefixPattern.replaceFirstIn(pathString, "")
    val templateSegments = resourceDoc.requestUrl.split("/").filter(_.nonEmpty)
    // A route can serve a path with an empty segment (`/banks/B/api-products//subscriptions`), and the
    // doc selected for it is the route's. Read the parameters by position with the empty segment kept,
    // so BANK_ID and the other checks see the value the request carries (an empty one) instead of finding
    // no parameters at all and skipping validation.
    val positionalSegments = strippedPath.split("/", -1).drop(1)
    val pathSegments =
      if (positionalSegments.length == templateSegments.length) positionalSegments
      else strippedPath.split("/").filter(_.nonEmpty)

    if (pathSegments.length != templateSegments.length) {
      Map.empty
    } else {
      pathSegments.zip(templateSegments).collect {
        case (pathSeg, templateSeg) if pathParamNames.contains(templateSeg) => templateSeg -> pathSeg
      }.toMap
    }
  }
  
  /**
   * Update CallContext with matched ResourceDoc
   * MUST be called after successful match for metrics/rate limiting consistency
   * 
   * @param callContext Current CallContext
   * @param resourceDoc Matched ResourceDoc
   * @return Updated CallContext with resourceDocument and operationId set
   */
  def attachToCallContext(
    callContext: CallContext,
    resourceDoc: ResourceDoc
  ): CallContext = {
    callContext.copy(
      resourceDocument = Some(resourceDoc),
      operationId = Some(resourceDoc.operationId)
    )
  }
}

/**
 * Http4s configuration utilities.
 */
object Http4sConfigUtil {
  
  /**
   * Parse hostname from a string that may be either a plain host or a full URI.
   * 
   * Supports both formats:
   * - Plain host: "127.0.0.1" or "localhost"
   * - Full URI: "http://127.0.0.1:8080" or "https://example.com"
   * 
   * @param hostnameValue The hostname or URI string to parse
   * @return The extracted hostname/IP address
   * 
   * Examples:
   * {{{
   * parseHostname("127.0.0.1")                  // Returns: "127.0.0.1"
   * parseHostname("http://127.0.0.1:8080")      // Returns: "127.0.0.1"
   * parseHostname("https://api.example.com")    // Returns: "api.example.com"
   * parseHostname("localhost")                  // Returns: "localhost"
   * }}}
   */
  def parseHostname(hostnameValue: String): String = {
    val trimmed = hostnameValue.trim
    // Try to parse as URI first
    Uri.fromString(trimmed).toOption
      .flatMap(_.host.map(_.renderString))
      .getOrElse(trimmed) // If not a valid URI, use as-is
  }
}

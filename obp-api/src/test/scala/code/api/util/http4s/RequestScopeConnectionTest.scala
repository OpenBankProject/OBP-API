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

import cats.effect.{IO, IOLocal}
import cats.effect.unsafe.IORuntime
import net.liftweb.common.{Box, Empty, Full}
import net.liftweb.db.ConnectionManager
import net.liftweb.util.{ConnectionIdentifier, DefaultConnectionIdentifier}
import org.scalatest.{BeforeAndAfter, GivenWhenThen}

import java.lang.reflect.{InvocationHandler, Method, Proxy => JProxy}
import java.sql.Connection
import scala.concurrent.{ExecutionContext, Future}
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

/**
 * Unit tests for the request-scoped transaction infrastructure:
 *   - RequestScopeConnection.makeProxy  — lifecycle methods are no-ops
 *   - RequestAwareConnectionManager     — proxy vs. delegate selection
 *   - RequestScopeConnection.fromFuture — TTL propagation to Future workers
 *   - ExecutionContext.keepThreadLocals — the request's connection kept across a foreign thread
 *   - RequestScopeConnection.afterCommit — actions held until the transaction succeeds
 *
 * All tests use JDK dynamic proxy to build trackable mock Connections; no
 * mocking framework is needed.  The `after` block resets the global TTL so
 * that tests do not bleed state into each other.
 */
class RequestScopeConnectionTest extends AnyFeatureSpec with Matchers with GivenWhenThen with BeforeAndAfter {

  // Use the OBP EC so TtlRunnable wraps every Future submission — required for
  // the TTL propagation scenarios.
  implicit val ec: ExecutionContext = com.openbankproject.commons.ExecutionContext.Implicits.global
  implicit val runtime: IORuntime   = IORuntime.global

  after {
    // Reset global TTL state and fiber-locals so tests are independent.
    RequestScopeConnection.currentProxy.set(null)
    RequestScopeConnection.requestProxyLocal.set(None).unsafeRunSync()
    RequestScopeConnection.requestLazyAcquire.set(None).unsafeRunSync()
    RequestScopeConnection.currentAfterCommit.set(null)
    RequestScopeConnection.requestAfterCommitLocal.set(None).unsafeRunSync()
  }

  // ─── helpers ─────────────────────────────────────────────────────────────────

  /** Mutable counters written by the tracking Connection handler. */
  class ConnectionTracker {
    @volatile var commitCount   = 0
    @volatile var rollbackCount = 0
    @volatile var closeCount    = 0
    @volatile var autoCommitArg: Option[Boolean] = None
  }

  /** Create a JDK-proxy Connection that records lifecycle calls. */
  private def trackingConn(t: ConnectionTracker): Connection =
    JProxy.newProxyInstance(
      classOf[Connection].getClassLoader,
      Array(classOf[Connection]),
      new InvocationHandler {
        def invoke(proxy: Any, method: Method, args: Array[AnyRef]): AnyRef =
          method.getName match {
            case "commit"        => t.commitCount   += 1; null
            case "rollback"      => t.rollbackCount += 1; null
            case "close"         => t.closeCount    += 1; null
            case "setAutoCommit" =>
              if (args != null && args.nonEmpty)
                t.autoCommitArg = Some(args(0).asInstanceOf[Boolean])
              null
            case "getAutoCommit" => Boolean.box(t.autoCommitArg.getOrElse(true))
            case "isClosed"      => Boolean.box(false)
            case _               => null
          }
      }
    ).asInstanceOf[Connection]

  private def simpleManager(conn: Connection): ConnectionManager =
    new ConnectionManager {
      def newConnection(name: ConnectionIdentifier): Box[Connection] = Full(conn)
      def releaseConnection(c: Connection): Unit = ()
    }

  // ─── makeProxy ───────────────────────────────────────────────────────────────

  Feature("RequestScopeConnection.makeProxy — lifecycle methods are no-ops") {

    Scenario("commit on the proxy does not reach the real connection") {
      Given("A tracked real connection wrapped in a proxy")
      val t     = new ConnectionTracker
      val proxy = RequestScopeConnection.makeProxy(trackingConn(t))

      When("commit is called on the proxy")
      proxy.commit()

      Then("The real connection's commit counter remains zero")
      t.commitCount shouldBe 0
    }

    Scenario("rollback on the proxy does not reach the real connection") {
      Given("A tracked real connection wrapped in a proxy")
      val t     = new ConnectionTracker
      val proxy = RequestScopeConnection.makeProxy(trackingConn(t))

      When("rollback is called on the proxy")
      proxy.rollback()

      Then("The real connection's rollback counter remains zero")
      t.rollbackCount shouldBe 0
    }

    Scenario("rollback to a savepoint on the proxy reaches the real connection") {
      Given("A real connection that records the savepoint it is rolled back to")
      val savepoint = new java.sql.Savepoint {
        def getSavepointId: Int = 1
        def getSavepointName: String = "cascade"
      }

      var rolledBackTo: Option[AnyRef] = None
      val real = JProxy.newProxyInstance(
        classOf[Connection].getClassLoader,
        Array(classOf[Connection]),
        new InvocationHandler {
          def invoke(proxy: Any, method: Method, args: Array[AnyRef]): AnyRef = {
            if (method.getName == "rollback" && args != null && args.length == 1) rolledBackTo = Some(args(0))
            null
          }
        }
      ).asInstanceOf[Connection]

      When("rollback(savepoint) is called on the proxy, as a cascade that failed does")
      RequestScopeConnection.makeProxy(real).rollback(savepoint)

      Then("The real connection rolls back to that savepoint, so the cascade can undo its own writes")
      rolledBackTo shouldBe Some(savepoint)
    }

    Scenario("close on the proxy does not reach the real connection") {
      Given("A tracked real connection wrapped in a proxy")
      val t     = new ConnectionTracker
      val proxy = RequestScopeConnection.makeProxy(trackingConn(t))

      When("close is called on the proxy")
      proxy.close()

      Then("The real connection's close counter remains zero")
      t.closeCount shouldBe 0
    }

    Scenario("non-lifecycle methods are forwarded to the real connection") {
      Given("A tracked real connection wrapped in a proxy")
      val t     = new ConnectionTracker
      val proxy = RequestScopeConnection.makeProxy(trackingConn(t))

      When("setAutoCommit(false) is called on the proxy")
      proxy.setAutoCommit(false)

      Then("The real connection receives the call with the correct argument")
      t.autoCommitArg shouldBe Some(false)
    }

    Scenario("an error from the real connection reaches the caller as it was thrown") {
      Given("A real connection that refuses every statement, as a closed connection does")
      val closed = JProxy.newProxyInstance(
        classOf[Connection].getClassLoader,
        Array(classOf[Connection]),
        new InvocationHandler {
          def invoke(proxy: Any, method: Method, args: Array[AnyRef]): AnyRef =
            throw new java.sql.SQLException("Connection is closed")
        }
      ).asInstanceOf[Connection]
      val proxy = RequestScopeConnection.makeProxy(closed)

      When("a statement is prepared through the proxy")
      val thrown = the[java.sql.SQLException] thrownBy proxy.prepareStatement("SELECT 1")

      Then("the caller gets the SQLException itself, not a reflection wrapper")
      thrown.getMessage shouldBe "Connection is closed"
    }
  }

  // ─── RequestAwareConnectionManager.newConnection ─────────────────────────────

  Feature("RequestAwareConnectionManager.newConnection — proxy vs. delegate selection") {

    Scenario("Returns the request proxy when currentProxy TTL is populated") {
      Given("A proxy stored in the TTL")
      val proxy = RequestScopeConnection.makeProxy(trackingConn(new ConnectionTracker))
      RequestScopeConnection.currentProxy.set(proxy)

      And("A delegate that would return a different connection")
      val mgr = new RequestAwareConnectionManager(simpleManager(trackingConn(new ConnectionTracker)))

      When("newConnection is called")
      val result = mgr.newConnection(DefaultConnectionIdentifier)

      Then("The proxy is returned — the delegate is bypassed")
      result shouldBe Full(proxy)
    }

    Scenario("Falls through to the delegate when TTL holds null") {
      Given("No proxy in the TTL")
      RequestScopeConnection.currentProxy.set(null)

      And("A delegate that returns a known connection")
      val delegateConn = trackingConn(new ConnectionTracker)
      val mgr          = new RequestAwareConnectionManager(simpleManager(delegateConn))

      When("newConnection is called")
      val result = mgr.newConnection(DefaultConnectionIdentifier)

      Then("The delegate's connection is returned")
      result shouldBe Full(delegateConn)
    }
  }

  // ─── RequestAwareConnectionManager.releaseConnection ─────────────────────────

  Feature("RequestAwareConnectionManager.releaseConnection — proxy is never released") {

    Scenario("Releasing the proxy is a no-op — the delegate is not called") {
      Given("A proxy set in the TTL")
      val proxy = RequestScopeConnection.makeProxy(trackingConn(new ConnectionTracker))
      RequestScopeConnection.currentProxy.set(proxy)

      var delegateReleased = false
      val delegate = new ConnectionManager {
        def newConnection(name: ConnectionIdentifier): Box[Connection] = Empty
        def releaseConnection(conn: Connection): Unit = delegateReleased = true
      }
      val mgr = new RequestAwareConnectionManager(delegate)

      When("releaseConnection is called with the proxy instance")
      mgr.releaseConnection(proxy)

      Then("The delegate's releaseConnection is never invoked")
      delegateReleased shouldBe false
    }

    Scenario("Releasing a non-proxy connection delegates normally") {
      Given("No proxy in the TTL (null)")
      RequestScopeConnection.currentProxy.set(null)

      var releasedConn: Connection = null
      val realConn = trackingConn(new ConnectionTracker)
      val delegate = new ConnectionManager {
        def newConnection(name: ConnectionIdentifier): Box[Connection] = Empty
        def releaseConnection(conn: Connection): Unit = releasedConn = conn
      }
      val mgr = new RequestAwareConnectionManager(delegate)

      When("releaseConnection is called with a non-proxy connection")
      mgr.releaseConnection(realConn)

      Then("The delegate receives the exact same connection instance")
      releasedConn should be theSameInstanceAs realConn
    }
  }

  // ─── RequestScopeConnection.fromFuture ───────────────────────────────────────

  Feature("RequestScopeConnection.fromFuture — TTL propagation to Future workers") {

    Scenario("Future observes the proxy via TTL when requestProxyLocal is populated") {
      Given("A proxy stored in requestProxyLocal")
      val proxy = RequestScopeConnection.makeProxy(trackingConn(new ConnectionTracker))

      val program = for {
        _    <- RequestScopeConnection.requestProxyLocal.set(Some(proxy))
        seen <- RequestScopeConnection.fromFuture {
                  // TtlRunnable (OBP EC) captures currentProxy from the submitting
                  // compute thread and restores it on the worker thread.
                  Future { RequestScopeConnection.currentProxy.get() }
                }
        _    <- RequestScopeConnection.requestProxyLocal.set(None) // cleanup
      } yield seen

      When("fromFuture is executed inside an IO fiber")
      val seen = program.unsafeRunSync()

      Then("The Future observed the proxy through the TransmittableThreadLocal")
      seen should be theSameInstanceAs proxy
    }

    Scenario("Future observes null TTL when requestProxyLocal holds None") {
      Given("requestProxyLocal is None (no active request scope)")
      val program = for {
        _    <- RequestScopeConnection.requestProxyLocal.set(None)
        seen <- RequestScopeConnection.fromFuture {
                  Future { RequestScopeConnection.currentProxy.get() }
                }
      } yield seen

      When("fromFuture is executed with no proxy active")
      val seen = program.unsafeRunSync()

      Then("The Future sees null in the TTL — no proxy was propagated")
      seen shouldBe null
    }

    Scenario("Future observes the proxy via TTL when acquired lazily through requestLazyAcquire") {
      Given("requestProxyLocal is None but requestLazyAcquire holds an acquisition IO")
      val proxy = RequestScopeConnection.makeProxy(trackingConn(new ConnectionTracker))
      val acquireIO: IO[Connection] = IO.pure(proxy)

      val program = for {
        _    <- RequestScopeConnection.requestLazyAcquire.set(Some(acquireIO))
        seen <- RequestScopeConnection.fromFuture {
                  Future { RequestScopeConnection.currentProxy.get() }
                }
      } yield seen

      When("fromFuture is executed with only requestLazyAcquire populated")
      val seen = program.unsafeRunSync()

      Then("The Future observed the proxy acquired lazily through the TransmittableThreadLocal")
      seen should be theSameInstanceAs proxy
    }

    Scenario("Lazy acquisition is skipped when requestProxyLocal already holds a proxy") {
      Given("requestProxyLocal already holds a cached proxy")
      val cachedProxy  = RequestScopeConnection.makeProxy(trackingConn(new ConnectionTracker))
      var acquireCalled = false
      val acquireIO: IO[Connection] = IO { acquireCalled = true; cachedProxy }

      val program = for {
        _    <- RequestScopeConnection.requestProxyLocal.set(Some(cachedProxy))
        _    <- RequestScopeConnection.requestLazyAcquire.set(Some(acquireIO))
        seen <- RequestScopeConnection.fromFuture {
                  Future { RequestScopeConnection.currentProxy.get() }
                }
      } yield seen

      When("fromFuture is executed")
      val seen = program.unsafeRunSync()

      Then("The cached proxy is used and the acquisition IO is never called")
      seen should be theSameInstanceAs cachedProxy
      acquireCalled shouldBe false
    }

    Scenario("fromFuture returns the value produced by the Future") {
      Given("A simple Future that returns a known value")
      val program = for {
        _      <- RequestScopeConnection.requestProxyLocal.set(None)
        result <- RequestScopeConnection.fromFuture {
                    Future.successful(42)
                  }
      } yield result

      When("fromFuture wraps and awaits the Future")
      val result = program.unsafeRunSync()

      Then("The returned value matches the Future's result")
      result shouldBe 42
    }
  }

  // ─── ExecutionContext.keepThreadLocals ───────────────────────────────────────

  Feature("ExecutionContext.keepThreadLocals — the work after a call answered elsewhere keeps the request") {

    Scenario("Work after a call answered on a thread outside the OBP ExecutionContext keeps the proxy") {
      Given("A request proxy, and a call that a thread of a client library answers")
      val proxy = RequestScopeConnection.makeProxy(trackingConn(new ConnectionTracker))
      val call = scala.concurrent.Promise[Unit]()
      val waiting = new java.util.concurrent.CountDownLatch(2)
      def observedAfter(keep: Future[Unit] => Future[Unit]): IO[Connection] =
        RequestScopeConnection.fromFuture {
          val observed = keep(call.future).map(_ => Thread.sleep(20)).map(_ => RequestScopeConnection.currentProxy.get())
          waiting.countDown()
          observed
        }

      When("The call is answered while the request waits for it")
      val (kept, lost) = (for {
        _ <- RequestScopeConnection.requestProxyLocal.set(Some(proxy))
        kept <- observedAfter(com.openbankproject.commons.ExecutionContext.keepThreadLocals(_)).start
        lost <- observedAfter(identity).start
        _ <- IO.blocking(waiting.await())
        seenByClient <- IO.async_[Connection] { done =>
          val client = new Thread(() => {
            call.success(())
            done(Right(RequestScopeConnection.currentProxy.get()))
          })
          client.start()
        }
        _ = withClue("the client's own thread was left with the request's proxy: ") { seenByClient shouldBe null }
        k <- kept.joinWithNever
        l <- lost.joinWithNever
      } yield (k, l)).unsafeRunSync()

      Then("The work after it sees the request's proxy only when the thread locals were kept")
      kept shouldBe theSameInstanceAs(proxy)
      lost shouldBe null
    }

    Scenario("The completing thread is left as it was") {
      Given("A thread that works for another request")
      val proxy = RequestScopeConnection.makeProxy(trackingConn(new ConnectionTracker))
      val otherProxy = RequestScopeConnection.makeProxy(trackingConn(new ConnectionTracker))
      val promise = scala.concurrent.Promise[String]()
      RequestScopeConnection.currentProxy.set(proxy)
      val kept = com.openbankproject.commons.ExecutionContext.keepThreadLocals(promise.future)

      When("That thread completes the future")
      RequestScopeConnection.currentProxy.set(otherProxy)
      promise.success("answer")

      Then("It still has its own request's connection, and the answer is passed on")
      RequestScopeConnection.currentProxy.get() should be theSameInstanceAs otherProxy
      scala.concurrent.Await.result(kept, scala.concurrent.duration.Duration(5, "seconds")) shouldBe "answer"
    }

    Scenario("A failed call stays failed") {
      val failure = new IllegalStateException("the core banking system refused")
      val kept = com.openbankproject.commons.ExecutionContext.keepThreadLocals(Future.failed[String](failure))
      scala.concurrent.Await.ready(kept, scala.concurrent.duration.Duration(5, "seconds")).value.get.failed.get shouldBe failure
    }
  }

  // ─── RequestScopeConnection.afterCommit ──────────────────────────────────────

  // These routes make no database call, so withBusinessDBTransaction borrows no connection and
  // the scenarios need no database. The ordering they check is the same as when a commit runs.
  Feature("RequestScopeConnection.afterCommit — actions wait for the transaction") {

    Scenario("An action registered inside a transaction runs only after the route has succeeded") {
      Given("A route that registers an action from a Future callback")
      val ranAfterCommit = new java.util.concurrent.atomic.AtomicBoolean(false)
      var ranBeforeRouteFinished = true
      val route: IO[org.http4s.Response[IO]] = for {
        _ <- RequestScopeConnection.fromFuture {
               Future(()).map(_ => RequestScopeConnection.afterCommit(ranAfterCommit.set(true)))
             }
        _ <- IO { ranBeforeRouteFinished = ranAfterCommit.get() }
      } yield org.http4s.Response[IO](org.http4s.Status.Ok)

      When("The route runs inside withBusinessDBTransaction")
      RequestScopeConnection.withBusinessDBTransaction(route).unsafeRunSync()

      Then("The action had not run while the route was still running")
      ranBeforeRouteFinished shouldBe false
      And("It ran once the transaction scope finished successfully")
      ranAfterCommit.get() shouldBe true
    }

    Scenario("An action registered inside a transaction is dropped when the route fails") {
      Given("A route that registers an action and then fails")
      val ran = new java.util.concurrent.atomic.AtomicBoolean(false)
      val route: IO[org.http4s.Response[IO]] = for {
        _ <- RequestScopeConnection.fromFuture(Future(RequestScopeConnection.afterCommit(ran.set(true))))
        response <- IO.raiseError[org.http4s.Response[IO]](new RuntimeException("route failed"))
      } yield response

      When("The route runs inside withBusinessDBTransaction")
      val outcome = RequestScopeConnection.withBusinessDBTransaction(route).attempt.unsafeRunSync()

      Then("The failure reaches the caller and the action never runs")
      outcome.isLeft shouldBe true
      ran.get() shouldBe false
    }

    Scenario("An action registered outside any transaction runs at once") {
      Given("No transaction scope")
      val ran = new java.util.concurrent.atomic.AtomicBoolean(false)

      When("An action is registered from a Future")
      RequestScopeConnection.fromFuture(Future(RequestScopeConnection.afterCommit(ran.set(true)))).unsafeRunSync()

      Then("It has already run")
      ran.get() shouldBe true
    }

    Scenario("A failing action does not stop the others or fail the request") {
      Given("A route that registers a failing action followed by a good one")
      val goodRan = new java.util.concurrent.atomic.AtomicBoolean(false)
      val route: IO[org.http4s.Response[IO]] = for {
        _ <- RequestScopeConnection.fromFuture(Future {
               RequestScopeConnection.afterCommit(throw new RuntimeException("action failed"))
               RequestScopeConnection.afterCommit(goodRan.set(true))
             })
      } yield org.http4s.Response[IO](org.http4s.Status.Ok)

      When("The route runs inside withBusinessDBTransaction")
      val response = RequestScopeConnection.withBusinessDBTransaction(route).unsafeRunSync()

      Then("The response is the route's and the good action ran")
      response.status shouldBe org.http4s.Status.Ok
      goodRan.get() shouldBe true
    }
  }

  // ─── outsideRequestTransaction ───────────────────────────────────────────────

  Feature("RequestScopeConnection.outsideRequestTransaction — work that must commit on its own") {

    Scenario("Inside the block a connection comes from the pool, not the request proxy") {
      Given("A request proxy in the TTL and a delegate with its own connection")
      val proxy = RequestScopeConnection.makeProxy(trackingConn(new ConnectionTracker))
      RequestScopeConnection.currentProxy.set(proxy)
      val delegateConn = trackingConn(new ConnectionTracker)
      val mgr = new RequestAwareConnectionManager(simpleManager(delegateConn))

      When("A connection is asked for inside the block")
      val inside = RequestScopeConnection.outsideRequestTransaction(mgr.newConnection(DefaultConnectionIdentifier))

      Then("It is the delegate's connection")
      inside shouldBe Full(delegateConn)

      And("The request proxy is back once the block ends")
      RequestScopeConnection.currentProxy.get() shouldBe proxy
      mgr.newConnection(DefaultConnectionIdentifier) shouldBe Full(proxy)
    }

    Scenario("The request proxy is back even when the block throws") {
      Given("A request proxy in the TTL")
      val proxy = RequestScopeConnection.makeProxy(trackingConn(new ConnectionTracker))
      RequestScopeConnection.currentProxy.set(proxy)

      When("The block throws")
      an[IllegalStateException] should be thrownBy
        RequestScopeConnection.outsideRequestTransaction[Unit](throw new IllegalStateException("boom"))

      Then("The proxy is still the thread's request connection")
      RequestScopeConnection.currentProxy.get() shouldBe proxy
    }

    Scenario("An after-commit action registered inside the block runs at once, and the request keeps its own") {
      Given("A request with a list of actions to run after its commit")
      val pending = new java.util.concurrent.ConcurrentLinkedQueue[() => Unit]()
      RequestScopeConnection.currentAfterCommit.set(pending)
      val ran = new java.util.concurrent.atomic.AtomicBoolean(false)

      When("An action is registered inside the block")
      RequestScopeConnection.outsideRequestTransaction(RequestScopeConnection.afterCommit(ran.set(true)))

      Then("It has run, and nothing was added to the request's list")
      ran.get() shouldBe true
      pending.isEmpty shouldBe true

      And("The request's list is back once the block ends")
      RequestScopeConnection.currentAfterCommit.get() shouldBe pending
    }

    Scenario("Outside any request the block runs as it is") {
      Given("No proxy in the TTL")
      RequestScopeConnection.currentProxy.set(null)

      When("The block runs")
      val result = RequestScopeConnection.outsideRequestTransaction(RequestScopeConnection.currentProxy.get())

      Then("It saw no proxy, and none is set afterwards")
      result shouldBe null
      RequestScopeConnection.currentProxy.get() shouldBe null
    }
  }
}

# Request transactions and request cancellation: options

This is a design note, not a plan of work. It describes three gaps in how a request's database work
is bounded, lists the ways to close each one, and recommends one. Nothing here is decided yet.
The measurements come from probe tests run against develop in December 2026. The probes are not
part of the build.

## How a request's database work is bounded today

`ResourceDocMiddleware` runs every write request inside
`RequestScopeConnection.withBusinessDBTransaction`. That opens one connection on first use and
keeps it in two places. One is a cats-effect `IOLocal`. The other is a TransmittableThreadLocal
(`currentProxy`), which `RequestScopeConnection.fromFuture` sets while it submits the handler's
Future. Lift
Mapper (through `RequestAwareConnectionManager`) and `DoobieUtil` both look for that connection.
When the request succeeds the transaction is committed; when it fails or is cancelled it is rolled
back. Then the connection is closed.

So a write joins the request transaction only when it runs on a thread that inherited
`currentProxy`. That holds for a Future started on the OBP execution context
(`com.openbankproject.commons.ExecutionContext.Implicits.global`, which wraps every task in a
`TtlRunnable`) inside `fromFuture`. It also holds for the work after a call through the star
connector. It does not hold anywhere else.

A connector call may be answered by a thread of a client library (HTTP, RabbitMQ, gRPC), and that
thread has no `currentProxy`. So the star connector completes the call's Future with the thread
locals of the thread that made the call (`ExecutionContext.keepThreadLocals`). Without this, the
work after the call takes a second connection. If the request has already changed a row that this
work reads or updates, the second connection waits for the request's lock while the request waits
for the work. PostgreSQL and SQL Server do not see that as a deadlock, so the request never ends.

A connector that the `connector` prop names directly, without `star`, does not get this. The code
that books a payment therefore also calls `keepThreadLocals` itself. Other code does not.

## Gap A: writes that escape the request transaction

### What was measured

After a request is rolled back, these writes are still in the database:

| Write made from | Survives the rollback |
|---|---|
| a Future on scala's own `ExecutionContext.Implicits.global` | yes |
| `IO.blocking { ... }` inside the handler | yes |
| a Future awaited with a plain `IO.fromFuture` instead of `RequestScopeConnection.fromFuture` | yes |
| a Future started inside the request but not awaited, writing after the commit | yes, on a new auto-commit connection, through Lift Mapper and through `DoobieUtil` alike |

In main code on develop (counted in December 2026), 5 files import scala's global execution context. There are 21 uses of
`IO.blocking`, and 12 uses of a plain `IO.fromFuture` outside `RequestScopeConnection.scala`. Not
every one of them writes. Each one has to be read to know.

### Options

1. **Make the request connection reach every thread.** Propagate `currentProxy` through
   `IO.blocking` (by wrapping the blocking body), and replace scala's global execution context with
   the OBP one in main code. This closes the first two rows mechanically. It does not help a write
   that runs after the request has ended. It also widens the set of threads that may touch one
   JDBC connection, and a `java.sql.Connection` is not safe for concurrent use.
2. **Forbid the escape routes in main code, and check it in CI.** A build-time check refuses
   `scala.concurrent.ExecutionContext.Implicits.global`, a plain `IO.fromFuture` and an
   `IO.blocking` that reaches the database, except at listed, reviewed sites. The check can be a
   scalafix rule, or a plain search in a test like `ResourceDocRouteBindingTest`. Existing sites are moved to
   `RequestScopeConnection.fromFuture` or to the OBP execution context. This keeps the one rule
   that already works and makes it hard to break by accident.
3. **Refuse a write that has no request transaction while a request is open.** Some writes
   arrive on a request's thread with no request connection. Others arrive after their request has
   closed its connection. Fail both, instead of opening an auto-commit connection. This turns silent escapes
   into errors. It would also break the code that relies on writing outside the request on
   purpose: metrics, the message outbox, schedulers and `afterCommit` actions. Those would each need
   a marker that says "this write is meant to be on its own".
4. **Leave it and document it.** Keep today's behaviour and list the escape routes for reviewers.

### Recommendation

Option 2 first, then option 3 for the late-write case only. Option 2 is cheap, keeps the threading
model as it is, and stops new escapes. The late write (a Future that outlives its request) is the
case option 2 cannot see. Today both `RequestAwareConnectionManager` (for Lift Mapper) and
`DoobieUtil` skip a closed request connection and open an auto-commit one. Making both refuse a
closed request connection instead would make that case an error, and they would keep behaving
alike.

## Gap B: a request is not stopped when its caller gives up

### What was measured

A 300 ms timeout around a request whose Future writes a row, waits 800 ms and writes a second row
did not stop the request. It answered 200 after about 810 ms and both rows were committed. The
Future keeps running after the wait for it is abandoned, and the request transaction is still
committed with everything it wrote. Retries are a separate matter: with an `Idempotency-Key` a
retried payment is not applied twice. Without one it is.

Whether Ember cancels the request fiber when the client closes the connection was not measured.

### Options

1. **Roll back when the request is cancelled.** `withBusinessDBTransaction` already rolls back on
   cancellation. The missing part is that the wait in `fromFuture` must be cancellable and, once
   cancelled, the request must not commit. With that, a cancelled request leaves nothing behind,
   even though its Future may run on. Its later writes then land on a closed connection, which is
   Gap A's late-write case.
2. **Stop the Future's work as well.** Pass a cancellation signal into the handler's Future (an
   `AtomicBoolean` on the `CallContext`, checked by `NewStyle` before each connector call). This
   saves the work, but every long handler has to check it, and a connector call already running
   cannot be stopped.
3. **Set a server-side deadline per request.** Apply a timeout to each request in the middleware
   chain, so that option 1 takes effect without depending on the client. The timeout is set in the
   props, with a longer one for known slow endpoints.
4. **Rely on idempotency.** Make `Idempotency-Key` required on payment-creating endpoints, so a
   client that retries after a timeout cannot apply a payment twice. This does not stop the
   abandoned request from committing.

### Recommendation

Options 1 and 3 together, then 4 for payment-creating endpoints if the API contract allows it.
Option 1 makes "the caller gave up" mean "nothing was written", which is the property a client
expects. Option 3 makes it happen on the server's terms. Option 2 costs a change in every
long-running handler for a saving in work, not in correctness, so it is not worth doing first.
Option 4 is a contract change for clients and needs its own decision.

## Gap C: an error response still commits the request transaction

### What was found

`withBusinessDBTransaction` commits when the route's `IO` succeeds and rolls back when it fails or
is cancelled. The `EndpointHelpers` turn every error into a `Response`, whether the handler threw
it or returned it as a `Failure` Box. So a request that writes rows and then fails is answered with
an error status, and its rows are still committed.

### Options

1. **Roll back on an error status.** Roll back when the response status is 400 or above. This
   matches what a client is told. It would also undo writes that some handlers make on purpose
   before they answer with an error. A wrong challenge answer counts an attempt and answers 400,
   and a failed login records the attempt. Without those counts, a challenge or a password could
   be guessed without limit.
2. **Roll back on an error status, with marked writes kept.** As option 1, except for writes that must
   stay even when the request fails, such as attempt counters and audit records. Each of those is
   made on its own connection, or registered to run after the rollback. Each such write has to be found and
   marked first.
3. **Leave it, and make handlers fail before they write.** Keep today's behaviour, and check in
   review that a handler validates everything before its first write.

### Recommendation

Option 2. It gives the behaviour a client expects, and keeps the counters that protect challenges
and passwords. Option 1 must not be done on its own, because it weakens that protection.

## What each recommendation needs before work starts

- A list of the current escape sites (Gap A), read one by one, with each marked as "joins the
  request" or "is meant to be on its own".
- A decision on what a cancelled payment request answers, if the client is still connected to
  read it.
- A measurement of whether Ember cancels the request fiber on client disconnect.
- A list of the writes that must stay when a request fails (Gap C): attempt counters, audit and
  metric records.

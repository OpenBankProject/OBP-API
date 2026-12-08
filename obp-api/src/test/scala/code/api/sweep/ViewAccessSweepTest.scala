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

package code.api.sweep

import cats.effect.unsafe.IORuntime
import code.api.util.APIUtil.ResourceDoc
import code.api.util.CustomJsonFormats
import code.setup.{DefaultUsers, ServerSetupWithTestData}
import org.json4s.Extraction
import org.json4s.native.JsonMethods.{compact, render}
import org.scalatest.Tag

/**
 * Every account endpoint refuses a logged-in user who has no view on the account.
 *
 * A missing view or consent check has been fixed nine times so far, one endpoint at a time. Each
 * fix was right, and nothing stopped the next endpoint from making the same mistake. This sweep
 * takes every account endpoint from the registry, so an endpoint added tomorrow is called the day
 * it is registered.
 *
 * ── What is swept ──
 *
 * Endpoints implemented in OBP v5.1.0 or later whose URL names an ACCOUNT_ID and which ask for no
 * Role. An endpoint that asks for a Role is how bank staff reach accounts that are not theirs, and
 * AuthSweepTest already checks that a user without the Role is refused.
 *
 * ── Who calls ──
 *
 * resourceUser2, who holds no Roles and no view on the fixture accounts: ServerSetupWithTestData
 * gives every fixture account to resourceUser1 only. BANK_ID and ACCOUNT_ID are that real
 * account, VIEW_ID is `owner`, and every other id is made up. A body, when the verb takes one, is
 * the endpoint's own example, so that a parse error does not stop the call before the view check.
 * After that, resourceUser1 makes the same calls, and at least one must answer 2xx: otherwise the
 * refusals could come from the sweep's own setup, and the scenario would pass while testing nothing.
 *
 * ── What counts as a failure ──
 *
 * Any 2xx: the endpoint read or changed an account the caller has no view on. A 401, 403 or 404 is
 * a refusal (404 tells the caller nothing about an account it may not see). Any other status is
 * not a leak, so it does not fail here, but it is reported with info so that an endpoint which
 * never reaches its view check (a 400 on the example body, say) is visible rather than silent.
 */
object ViewAccessSweepTest {

  private def isOnOrAfter510(doc: ResourceDoc): Boolean = {
    val v = doc.implementedInApiVersion
    val parts = v.apiShortVersion.stripPrefix("v").split('.').toList.flatMap(p => scala.util.Try(p.toInt).toOption)
    v.apiStandard.equalsIgnoreCase("obp") && (parts.padTo(3, 0) match {
      case major :: minor :: _ => major > 5 || (major == 5 && minor >= 1)
      case _                   => false
    })
  }

  /** The endpoints this sweep calls: OBP v5.1.0 or later, about an account, asking for no Role. */
  def scope: List[ResourceDoc] = EndpointCatalog.all
    .filter(EndpointCatalog.skipReason(_).isEmpty)
    .filter(isOnOrAfter510)
    .filter(_.requestUrl.contains("ACCOUNT_ID"))
    .filter(_.roles.forall(_.isEmpty))
}

class ViewAccessSweepTest extends ServerSetupWithTestData with DefaultUsers with SweepFixtures {

  object ViewAccessSweep extends Tag("ViewAccessSweep")

  implicit val runtime: IORuntime = IORuntime.global

  /** A logged-in user with no Roles and no view on any fixture account. */
  private def noViewHeaders: Map[String, String] = Map("DirectLogin" -> s"token=${token2.value}")

  /** The fixture accounts' owner, who has views on them: the sweep's control caller. */
  private def ownerHeaders: Map[String, String] = Map("DirectLogin" -> s"token=${token1.value}")

  /**
   * Endpoints that may answer 2xx to a user with no view, each with the reason.
   *
   * Kept short on purpose: an entry here is an endpoint this sweep no longer protects. An entry
   * marked "known gap, to be fixed" is a real defect that a later commit removes.
   *
   * Empty today. Two entries were expected and neither is needed: Create Account Access Request
   * already refuses a caller with no view on the account, and Create Account (PUT, with
   * NEW_ACCOUNT_ID) asks for the CanCreateAccount Role, so it is outside this sweep.
   */
  private val expectedAccess: Map[String, String] = Map.empty

  private def exampleBody(doc: ResourceDoc): String = {
    implicit val formats = CustomJsonFormats.formats
    if (doc.requestVerb.equalsIgnoreCase("GET") || doc.requestVerb.equalsIgnoreCase("DELETE")) ""
    else doc.exampleRequestBody match {
      case null => ""
      case body => try compact(render(Extraction.decompose(body))) catch { case _: Exception => "" }
    }
  }

  private def entities: Map[String, String] = {
    val bankId = realBankId.getOrElse(fail("the fixtures created no bank, so no account can be swept"))
    val accountId = realAccountId(bankId).getOrElse(fail(s"the fixtures created no account at bank $bankId"))
    Map("BANK_ID" -> bankId, "ACCOUNT_ID" -> accountId, "VIEW_ID" -> "owner")
  }

  /** A failure line for a 2xx that no entry excuses, or None. */
  private def check(doc: ResourceDoc, ids: Map[String, String]): Option[String] = {
    val path = EndpointCatalog.concretePath(doc, ids)
    val (status, json) = callApi(doc.requestVerb, path, noViewHeaders, exampleBody(doc))
    val where = s"${doc.operationId} ${doc.requestVerb} $path"
    if (status >= 200 && status < 300)
      expectedAccess.get(doc.operationId) match {
        case Some(why) => info(s"$where answered $status; allowed: $why"); None
        case None      => Some(s"$where answered $status to a user with no view: ${compact(render(json)).take(300)}")
      }
    else {
      if (!Set(401, 403, 404).contains(status))
        info(s"$where answered $status rather than 401, 403 or 404: no data came back, but the " +
             s"refusal may have a reason other than the missing view")
      None
    }
  }

  /** True when the account's owner gets a 2xx: the call reaches the endpoint's own code. */
  private def ownerSucceeds(doc: ResourceDoc, ids: Map[String, String]): Boolean = {
    val (status, _) = callApi(doc.requestVerb, EndpointCatalog.concretePath(doc, ids), ownerHeaders, exampleBody(doc))
    status >= 200 && status < 300
  }

  private lazy val byVersion: Map[String, List[ResourceDoc]] =
    ViewAccessSweepTest.scope.groupBy(_.implementedInApiVersion.toString)

  feature("Every account endpoint refuses a user with no view on the account") {

    byVersion.keys.toList.sorted.foreach { version =>
      scenario(s"$version -- a user with no view gets no account data", ViewAccessSweep) {
        // Disabled endpoints answer 404, which would pass here while testing nothing.
        setPropsValues("api_disabled_endpoints" -> "[]", "api_enabled_endpoints" -> "[]")
        val docs = byVersion(version)
        val ids = entities

        When(s"each of the ${docs.size} $version account endpoints is called by a user with no view")
        val failures = docs.flatMap(check(_, ids))

        Then("none of them answers 2xx")
        withClue(s"${failures.size} of ${docs.size} $version account endpoints answered a user who " +
                 s"has no view on the account:\n${failures.mkString("\n")}\n") {
          failures shouldBe empty
        }

        // Without this, a sweep whose every call fails for its own reasons passes
        And("the account's owner, making the same calls, gets at least one 2xx")
        val reached = docs.filter(ownerSucceeds(_, ids))
        info(s"${reached.size} of ${docs.size} $version endpoints answered the owner with 2xx")
        withClue(s"no $version account endpoint answered the account's owner with 2xx, so the " +
                 s"refusals above may come from the sweep's own setup rather than a view check. ") {
          reached should not be empty
        }
      }
    }

    scenario("every exception names an endpoint that still exists", ViewAccessSweep) {
      val unknown = expectedAccess.keySet -- EndpointCatalog.all.map(_.operationId).toSet
      withClue(s"these operation ids are not in the registry, so their entry excuses nothing and " +
               s"should be deleted: ${unknown.mkString(", ")}. ") {
        unknown shouldBe empty
      }
    }
  }
}

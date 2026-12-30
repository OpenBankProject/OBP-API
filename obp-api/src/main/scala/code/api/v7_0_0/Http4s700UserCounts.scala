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
package code.api.v7_0_0

import code.api.Constant.ApiPathZero
import code.api.util.APIUtil.{EmptyBody, ResourceDoc, Http4sRoute}
import code.api.util.ApiRole._
import code.api.util.ApiTag._
import code.api.util.CustomJsonFormats
import code.api.util.ErrorMessages._
import code.api.util.http4s.Http4sRequestAttributes.EndpointHelpers
import code.users.UserCounts
import code.util.Helper
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.util.ApiVersion
import org.http4s._
import org.http4s.dsl.io._
import org.json4s.Formats

import java.time.{LocalDate, ZoneOffset}
import java.time.temporal.ChronoUnit
import java.util.Date
import scala.collection.mutable.ArrayBuffer
import scala.concurrent.Future
import scala.util.Try

/** One day of sign-ins: how many there were, and how many different Users signed in. */
case class UserSignInDayJsonV700(date: String, sign_ins: Long, users_signed_in: Long)

/** The sign-ins OBP-API checked in a range of days, in total and day by day. */
case class UserSignInCountsJsonV700(
  from_date: String,
  to_date: String,
  sign_ins: Long,
  users_signed_in: Long,
  days: List[UserSignInDayJsonV700]
)

/** One day of Users created. */
case class UserCreatedDayJsonV700(date: String, users_created: Long)

/** The Users created in a range of days, in total and day by day, and the number of Users there are now. */
case class UserCountsJsonV700(
  from_date: String,
  to_date: String,
  total_users: Long,
  users_created: Long,
  days: List[UserCreatedDayJsonV700]
)

/**
 * This object holds the v7.0.0 endpoints that count sign-ins and Users by day, for a dashboard or a report
 * (see [[code.users.UserCounts]]).
 *
 * It is declared in its own object to keep Http4s700's initialiser under the JVM's 64KB method limit.
 */
object Http4s700UserCounts {

  implicit val formats: Formats = CustomJsonFormats.formats

  private val implementedInApiVersion = ApiVersion.v7_0_0
  private val prefixPath = Root / ApiPathZero.toString / implementedInApiVersion.toString

  val resourceDocs = ArrayBuffer[ResourceDoc]()

  private val MaxDays = 366
  private val DefaultDays = 30

  /**
   * The days asked for, from the query parameters from_date and to_date (YYYY-MM-DD, both counted). A
   * missing to_date is today, and a missing from_date is 29 days before to_date. None when a date is badly
   * formed, the dates are in the wrong order, or the range is longer than MaxDays.
   */
  private def daysAskedFor(params: Map[String, String]): Option[(LocalDate, LocalDate)] = {
    val today = LocalDate.now(ZoneOffset.UTC)
    val toDate = params.get("to_date").map(d => Try(LocalDate.parse(d.trim)).toOption).getOrElse(Some(today))
    val fromDate = params.get("from_date").map(d => Try(LocalDate.parse(d.trim)).toOption)
      .getOrElse(toDate.map(_.minusDays(DefaultDays - 1)))
    (fromDate, toDate) match {
      case (Some(from), Some(to)) if !from.isAfter(to) && ChronoUnit.DAYS.between(from, to) < MaxDays => Some((from, to))
      case _ => None
    }
  }

  // The start of a day in UTC
  private def startOf(date: LocalDate): Date = Date.from(date.atStartOfDay(ZoneOffset.UTC).toInstant)

  // Every day from the first to the last, so that a day with nothing on it is still listed, with zeros
  private def everyDay(from: LocalDate, to: LocalDate): List[LocalDate] =
    Iterator.iterate(from)(_.plusDays(1)).takeWhile(!_.isAfter(to)).toList

  // Route: GET /obp/v7.0.0/management/user-sign-in-counts
  lazy val getUserSignInCounts: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "management" / "user-sign-in-counts" =>
      EndpointHelpers.withUser(req) { (_, cc) =>
        val asked = daysAskedFor(req.uri.query.params)
        for {
          _ <- Helper.booleanToFuture(InvalidUserCountDates, failCode = 400, cc = Some(cc)) { asked.isDefined }
          (from, to) = asked.get
          (days, usersSignedIn) <- Future {
            (UserCounts.signInsByDay(startOf(from), startOf(to.plusDays(1))),
              UserCounts.usersSignedIn(startOf(from), startOf(to.plusDays(1))))
          }
        } yield {
          val byDate = days.map(day => day.date -> day).toMap
          UserSignInCountsJsonV700(
            from_date = from.toString,
            to_date = to.toString,
            sign_ins = days.map(_.count).sum,
            users_signed_in = usersSignedIn,
            days = everyDay(from, to).map { date =>
              val day = byDate.get(date)
              UserSignInDayJsonV700(date.toString, day.map(_.count).getOrElse(0L), day.map(_.users).getOrElse(0L))
            }
          )
        }
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getUserSignInCounts),
    "GET",
    "/management/user-sign-in-counts",
    "Get User Sign-in Counts",
    s"""Get the number of sign-ins on each day of a range, and the number of different Users who signed in.
       |
       |A sign-in is counted when an identity provider asks this instance to check a User's password (Verify
       |User Credentials) and the password is right. OBP-OIDC does this, and so does Keycloak with the OBP user
       |storage provider. A User who signs in with an identity provider that keeps its own passwords is not counted.
       |
       |Every day of the range is listed, with zeros on a day with no sign-ins. Days start at midnight UTC.
       |`users_signed_in` at the top counts each User once across the whole range, so it is usually less than
       |the sum of the days.
       |
       |Query parameters:
       |
       |- `from_date`: the first day counted, as YYYY-MM-DD. It defaults to ${DefaultDays - 1} days before `to_date`.
       |- `to_date`: the last day counted, as YYYY-MM-DD. It defaults to today.
       |
       |The range may be at most $MaxDays days.
       |""".stripMargin,
    EmptyBody,
    UserSignInCountsJsonV700(
      from_date = "2026-12-01",
      to_date = "2026-12-02",
      sign_ins = 57,
      users_signed_in = 31,
      days = List(UserSignInDayJsonV700("2026-12-01", 25, 19), UserSignInDayJsonV700("2026-12-02", 32, 22))
    ),
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidUserCountDates, UnknownError),
    List(apiTagUser, apiTagMetric),
    Some(List(canGetUserSignInCounts)),
    http4sPartialFunction = Some(getUserSignInCounts)
  )

  // Route: GET /obp/v7.0.0/management/user-counts
  lazy val getUserCounts: Http4sRoute = Http4sRoute {
    case req @ GET -> `prefixPath` / "management" / "user-counts" =>
      EndpointHelpers.withUser(req) { (_, cc) =>
        val asked = daysAskedFor(req.uri.query.params)
        for {
          _ <- Helper.booleanToFuture(InvalidUserCountDates, failCode = 400, cc = Some(cc)) { asked.isDefined }
          (from, to) = asked.get
          (days, totalUsers) <- Future {
            (UserCounts.usersCreatedByDay(startOf(from), startOf(to.plusDays(1))), UserCounts.totalUsers())
          }
        } yield {
          val byDate = days.map(day => day.date -> day.count).toMap
          UserCountsJsonV700(
            from_date = from.toString,
            to_date = to.toString,
            total_users = totalUsers,
            users_created = days.map(_.count).sum,
            days = everyDay(from, to).map(date => UserCreatedDayJsonV700(date.toString, byDate.getOrElse(date, 0L)))
          )
        }
      }
  }

  resourceDocs += ResourceDoc(
    implementedInApiVersion,
    nameOf(getUserCounts),
    "GET",
    "/management/user-counts",
    "Get User Counts",
    s"""Get the number of Users created on each day of a range, and the number of Users there are now.
       |
       |Only Users with a password on this instance are counted: those who signed up here, or were created
       |here. A User known only through an outside identity provider is not counted.
       |
       |Every day of the range is listed, with zeros on a day when no User was created. Days start at midnight UTC.
       |
       |Query parameters:
       |
       |- `from_date`: the first day counted, as YYYY-MM-DD. It defaults to ${DefaultDays - 1} days before `to_date`.
       |- `to_date`: the last day counted, as YYYY-MM-DD. It defaults to today.
       |
       |The range may be at most $MaxDays days.
       |""".stripMargin,
    EmptyBody,
    UserCountsJsonV700(
      from_date = "2026-12-01",
      to_date = "2026-12-02",
      total_users = 412,
      users_created = 9,
      days = List(UserCreatedDayJsonV700("2026-12-01", 4), UserCreatedDayJsonV700("2026-12-02", 5))
    ),
    List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidUserCountDates, UnknownError),
    List(apiTagUser, apiTagMetric),
    Some(List(canGetUserCounts)),
    http4sPartialFunction = Some(getUserCounts)
  )
}

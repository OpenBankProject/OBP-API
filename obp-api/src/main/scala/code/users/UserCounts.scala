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
package code.users

import code.api.util.{DBUtil, DoobieUtil}
import code.util.Helper.MdcLoggable
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import net.liftweb.common.Failure
import net.liftweb.util.Helpers.tryo

import java.time.LocalDate
import java.util.Date

/**
 * Counts of Users by day: the sign-ins OBP-API has checked, and the Users created with a password on this
 * instance.
 *
 * A sign-in is recorded when an identity provider asks OBP-API to check a User's password and the check
 * succeeds (POST /users/verify-credentials). A User who signs in somewhere that does not ask OBP-API, such
 * as an identity provider that keeps its own passwords, is not counted.
 */
object UserCounts extends MdcLoggable {

  /** One day's counts. users is the number of different Users; it is 0 where it does not apply. */
  case class Day(date: LocalDate, count: Long, users: Long)

  /**
   * Records a successful sign-in. A failure is logged and never stops the sign-in, since the count is
   * only for reports.
   */
  def recordSignIn(userId: String, consumerId: String): Unit =
    tryo {
      DoobieUtil.runUpdate(
        sql"""INSERT INTO usersignin (userid, consumerid, createdat)
              VALUES (${Option(userId)}, ${Option(consumerId)}, ${new java.sql.Timestamp(System.currentTimeMillis())})"""
          .update.run)
    } match {
      case failure: Failure => logger.warn(s"UserCounts.recordSignIn: the sign-in was not recorded: ${failure.messageChain}")
      case _ =>
    }

  private def timestamp(date: Date): java.sql.Timestamp = new java.sql.Timestamp(date.getTime)

  // The year, month and day of a column. SQL Server has no EXTRACT; every other supported database has it.
  private def dayParts(column: String): Fragment =
    if (DBUtil.isSqlServer) Fragment.const(s"YEAR($column), MONTH($column), DAY($column)")
    else Fragment.const(s"EXTRACT(YEAR FROM $column), EXTRACT(MONTH FROM $column), EXTRACT(DAY FROM $column)")

  private def byDay(rows: List[(Int, Int, Int, Long, Long)]): List[Day] =
    rows.map { case (year, month, day, count, users) => Day(LocalDate.of(year, month, day), count, users) }

  private def runList[A: Read](query: Fragment): List[A] =
    DoobieUtil.runQuery(query.execWith(
      HPS.setQueryTimeout(DBUtil.queryTimeoutSeconds).flatMap(_ => HPS.executeQuery(HRS.list[A]))))

  /** The sign-ins in [from, to) by day, with the number of different Users who signed in that day. */
  def signInsByDay(from: Date, to: Date): List[Day] = {
    val parts = dayParts("createdat")
    byDay(runList[(Int, Int, Int, Long, Long)](
      fr"SELECT" ++ parts ++ fr", count(*), count(DISTINCT userid) FROM usersignin" ++
        fr"WHERE createdat >= ${timestamp(from)} AND createdat < ${timestamp(to)} GROUP BY" ++ parts))
  }

  /** The number of different Users who signed in during [from, to). */
  def usersSignedIn(from: Date, to: Date): Long =
    runList[Long](fr"SELECT count(DISTINCT userid) FROM usersignin" ++
      fr"WHERE createdat >= ${timestamp(from)} AND createdat < ${timestamp(to)}").headOption.getOrElse(0L)

  /** The Users created with a password on this instance in [from, to), by day. */
  def usersCreatedByDay(from: Date, to: Date): List[Day] = {
    val parts = dayParts("createdat")
    byDay(runList[(Int, Int, Int, Long, Long)](
      fr"SELECT" ++ parts ++ fr", count(*), 0 FROM authuser" ++
        fr"WHERE createdat >= ${timestamp(from)} AND createdat < ${timestamp(to)} GROUP BY" ++ parts))
  }

  /** The number of Users created with a password on this instance, up to now. */
  def totalUsers(): Long =
    runList[Long](fr"SELECT count(*) FROM authuser").headOption.getOrElse(0L)
}

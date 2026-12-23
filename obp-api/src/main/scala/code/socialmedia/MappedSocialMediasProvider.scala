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

package code.socialmedia

import java.util.Date

import code.api.util.DoobieUtil
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._

/**
 * A social-media handle claimed by a customer.
 *
 * mcustomernumber carries a unique index, so a customer has at most one handle row — addSocialMedias
 * returning false for a repeat customer number is the constraint firing, not a validation check.
 */
case class MappedSocialMedia(
  customerNumber: String,
  `type`: String,
  handle: String,
  dateAdded: Date,
  dateActivated: Date
) extends SocialMedia

object MappedSocialMedia {

  private val selectColumns =
    fr"SELECT mcustomernumber, mtype, mhandle, mdateadded, mdateactivated FROM mappedsocialmedia"

  private type Row = (Option[String], Option[String], Option[String], Option[java.sql.Timestamp],
    Option[java.sql.Timestamp])

  private def fromRow(row: Row): MappedSocialMedia = row match {
    case (customerNumber, mediaType, handle, dateAdded, dateActivated) =>
      MappedSocialMedia(customerNumber.orNull, mediaType.orNull, handle.orNull, dateAdded.orNull,
        dateActivated.orNull)
  }

  private def query(condition: Fragment): List[MappedSocialMedia] =
    DoobieUtil.runQuery((selectColumns ++ condition).query[Row].to[List]).map(fromRow)

  /**
   * A customer number is unique only within its bank, so both are needed. Newest first — updatedat is
   * what orders the caller's list, so writes must stamp it.
   */
  def findAllByBankAndCustomerNumber(bankId: String, customerNumber: String): List[MappedSocialMedia] =
    query(fr"WHERE bank = ${Option(bankId)} AND mcustomernumber = ${Option(customerNumber)}" ++
      fr"ORDER BY updatedat DESC, id DESC")

  /** Mapper's `.save` swallowed a failing write and returned false, so the INSERT is caught here too. */
  def insert(bankId: String, customerNumber: String, mediaType: String, handle: String, dateAdded: Date,
             dateActivated: Date): Boolean = {
    val now = new java.sql.Timestamp(System.currentTimeMillis())
    val added = new java.sql.Timestamp(dateAdded.getTime)
    val activated = new java.sql.Timestamp(dateActivated.getTime)
    net.liftweb.util.Helpers.tryo {
      DoobieUtil.runUpdate(
        sql"""INSERT INTO mappedsocialmedia
              (bank, mcustomernumber, mtype, mhandle, mdateadded, mdateactivated, createdat, updatedat)
              VALUES (${Option(bankId)}, ${Option(customerNumber)}, ${Option(mediaType)}, ${Option(handle)},
                      $added, $activated, $now, $now)"""
          .update.run)
    }.isDefined
  }

  def deleteAll(): Unit = {
    DoobieUtil.runUpdate(sql"DELETE FROM mappedsocialmedia".update.run)
    ()
  }
}

object MappedSocialMediasProvider extends SocialMediaHandleProvider {

  override def getSocialMedias(bankId: String, customerNumber: String): List[MappedSocialMedia] =
    MappedSocialMedia.findAllByBankAndCustomerNumber(bankId, customerNumber)

  override def addSocialMedias(bankId: String, customerNumber: String, `type`: String, handle: String,
                               dateAdded: Date, dateActivated: Date): Boolean =
    MappedSocialMedia.insert(bankId, customerNumber, `type`, handle, dateAdded, dateActivated)
}

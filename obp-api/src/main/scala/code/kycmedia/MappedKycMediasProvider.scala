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

package code.kycmedias

import java.util.Date

import code.api.util.DoobieUtil
import code.api.util.ErrorMessages.KycMediaIdAlreadyUsed
import com.openbankproject.commons.model.KycMedia
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import net.liftweb.common.{Box, Failure, Full}

/**
 * A media item supporting a KYC check or document.
 *
 * `mid` is the caller-supplied id that decides update-vs-insert, and carries a unique index that
 * keeps that decision single-valued.
 */
case class MappedKycMedia(
  bankId: String,
  customerId: String,
  idKycMedia: String,
  customerNumber: String,
  `type`: String,
  url: String,
  date: Date,
  relatesToKycDocumentId: String,
  relatesToKycCheckId: String
) extends KycMedia

object MappedKycMedia {

  private val selectColumns =
    fr"""SELECT mbankid, mcustomerid, mid, mcustomernumber, mtype, murl, mdate,
                mrelatestokycdocumentid, mrelatestokyccheckid
         FROM mappedkycmedia"""

  private type Row = (Option[String], Option[String], Option[String], Option[String],
    Option[String], Option[String], Option[java.sql.Timestamp], Option[String], Option[String])

  private def fromRow(row: Row): MappedKycMedia = row match {
    case (bankId, customerId, id, customerNumber, mediaType, url, date, documentId, checkId) =>
      MappedKycMedia(bankId.orNull, customerId.orNull, id.orNull, customerNumber.orNull,
        mediaType.orNull, url.orNull, date.orNull, documentId.orNull, checkId.orNull)
  }

  private def query(condition: Fragment): List[MappedKycMedia] =
    DoobieUtil.runQuery((selectColumns ++ condition).query[Row].to[List]).map(fromRow)

  def findById(id: String): Option[MappedKycMedia] = query(fr"WHERE mid = $id").headOption

  /** Newest first — updatedat is what orders the caller's list, so writes must stamp it. */
  def findAllByCustomerId(customerId: String): List[MappedKycMedia] =
    query(fr"WHERE mcustomerid = $customerId ORDER BY updatedat DESC, id DESC")

  def upsert(bankId: String, customerId: String, id: String, customerNumber: String,
             mediaType: String, url: String, date: Date, relatesToKycDocumentId: String,
             relatesToKycCheckId: String): MappedKycMedia = {
    val now = new java.sql.Timestamp(System.currentTimeMillis())
    val ts = new java.sql.Timestamp(date.getTime)
    val updated = DoobieUtil.runUpdate(
      sql"""UPDATE mappedkycmedia SET mbankid = $bankId, mcustomerid = $customerId,
              mcustomernumber = $customerNumber, mtype = $mediaType, murl = $url, mdate = $ts,
              mrelatestokycdocumentid = $relatesToKycDocumentId,
              mrelatestokyccheckid = $relatesToKycCheckId, updatedat = $now
            WHERE mid = $id""".update.run)
    if (updated == 0) {
      DoobieUtil.runUpdate(
        sql"""INSERT INTO mappedkycmedia
              (mbankid, mcustomerid, mid, mcustomernumber, mtype, murl, mdate,
               mrelatestokycdocumentid, mrelatestokyccheckid, createdat, updatedat)
              VALUES ($bankId, $customerId, $id, $customerNumber, $mediaType, $url, $ts,
               $relatesToKycDocumentId, $relatesToKycCheckId, $now, $now)"""
          .update.run)
    }
    MappedKycMedia(bankId, customerId, id, customerNumber, mediaType, url, date,
      relatesToKycDocumentId, relatesToKycCheckId)
  }

  def deleteByCustomerId(customerId: String): Boolean = {
    DoobieUtil.runUpdate(sql"DELETE FROM mappedkycmedia WHERE mcustomerid = $customerId".update.run)
    true
  }

  def deleteAll(): Unit = {
    DoobieUtil.runUpdate(sql"DELETE FROM mappedkycmedia".update.run)
    ()
  }
}

object MappedKycMediasProvider extends KycMediaProvider {

  override def getKycMedias(customerId: String): List[MappedKycMedia] =
    MappedKycMedia.findAllByCustomerId(customerId)

  override def addKycMedias(bankId: String, customerId: String, id: String, customerNumber: String,
                            `type`: String, url: String, date: Date, relatesToKycDocumentId: String,
                            relatesToKycCheckId: String): Box[KycMedia] =
    MappedKycMedia.findById(id) match {
      // only the same customer at the same bank may update this media
      case Some(media) if media.bankId != bankId || media.customerId != customerId =>
        Failure(KycMediaIdAlreadyUsed)
      case _ => Full(MappedKycMedia.upsert(bankId, customerId, id, customerNumber, `type`, url, date,
      relatesToKycDocumentId, relatesToKycCheckId))
    }
}

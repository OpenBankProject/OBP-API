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

package code.endpointTag

import code.api.util.{APIUtil, CustomJsonFormats, DoobieUtil}
import com.openbankproject.commons.model.EndpointTagT
import doobie._
import doobie.implicits._
import net.liftweb.common.{Box, Empty, Full}
import net.liftweb.util.Helpers.tryo
import org.apache.commons.lang3.StringUtils

/**
 * One user-defined tag on an endpoint.
 *
 * The name is kept from the Lift entity rather than becoming DoobieEndpointTag: the concrete type
 * is used directly by LocalMappedConnector's twelve endpoint-tag methods, so renaming it would
 * churn the connector for no gain. (The provider trait and the Connector trait are both stated in
 * terms of the obp-commons EndpointTagT, so nothing leaks beyond LocalMappedConnector.)
 *
 * A tag is system-level when bankId is absent and bank-level otherwise; Mapper stored the
 * system-level case by writing null into the column and read it back as None for null-or-empty,
 * which is preserved here.
 */
case class EndpointTag(
  endpointTagIdValue: String,
  operationId: String,
  tagName: String,
  bankIdValue: Option[String]
) extends EndpointTagT {
  override def endpointTagId: Option[String] = Option(endpointTagIdValue)
  override def bankId: Option[String] = bankIdValue
}

object EndpointTag {

  private val selectColumns =
    fr"SELECT endpointtagid, operationid, tagname, bankid FROM endpointtag"

  private type Row = (Option[String], Option[String], Option[String], Option[String])

  private def fromRow(row: Row): EndpointTag = row match {
    case (endpointTagId, operationId, tagName, bankId) =>
      // null and "" both mean "system-level", matching the Mapper getter.
      EndpointTag(endpointTagId.orNull, operationId.orNull, tagName.orNull,
        bankId.filter(_.nonEmpty))
  }

  /** How many queries this store has run. A test uses it to check that a listing reads the tags only once. */
  private[code] lazy val queriesRun = code.telemetry.Telemetry.counter("obp.api.endpoint_tag.queries")

  private def query(condition: Fragment): List[EndpointTag] = {
    queriesRun.increment()
    DoobieUtil.runQuery((selectColumns ++ condition).query[Row].to[List]).map(fromRow)
  }

  private def one(condition: Fragment): Box[EndpointTag] =
    query(DoobieUtil.firstRowOf(condition)).headOption match {
      case Some(row) => Full(row)
      case None => Empty
    }

  def findAll(): List[EndpointTag] = query(Fragment.empty)

  def findAllOrderedByTagName(): List[EndpointTag] = query(fr"ORDER BY tagname ASC")

  def findByEndpointTagId(endpointTagId: String): Box[EndpointTag] =
    one(fr"WHERE endpointtagid = $endpointTagId")

  def findByOperationId(operationId: String): Box[EndpointTag] =
    one(fr"WHERE operationid = $operationId")

  def findAllByOperationId(operationId: String): List[EndpointTag] =
    query(fr"WHERE operationid = $operationId ORDER BY tagname ASC")

  def findAllByBankIdAndOperationId(bankId: String, operationId: String): List[EndpointTag] =
    query(fr"WHERE bankid = $bankId AND operationid = $operationId ORDER BY tagname ASC")

  def findByOperationIdAndTagName(operationId: String, tagName: String): Box[EndpointTag] =
    one(fr"WHERE operationid = $operationId AND tagname = $tagName")

  def insert(bankId: Option[String], operationId: String, tagName: String): EndpointTag = {
    val newId = APIUtil.generateUUID()
    val now = new java.sql.Timestamp(System.currentTimeMillis())
    import doobie.implicits.javasql._
    DoobieUtil.runUpdate(
      sql"""INSERT INTO endpointtag (endpointtagid, bankid, operationid, tagname, createdat, updatedat)
            VALUES ($newId, $bankId, $operationId, $tagName, $now, $now)"""
        .update.run)
    EndpointTag(newId, operationId, tagName, bankId.filter(_.nonEmpty))
  }

  /** Overwrite an existing tag by id; Empty when there is no such row. */
  def updateById(endpointTagId: String, bankId: Option[String], operationId: String, tagName: String): Box[EndpointTag] =
    findByEndpointTagId(endpointTagId) match {
      case Full(_) =>
        val now = new java.sql.Timestamp(System.currentTimeMillis())
        import doobie.implicits.javasql._
        DoobieUtil.runUpdate(
          sql"""UPDATE endpointtag SET bankid = $bankId, operationid = $operationId,
                tagname = $tagName, updatedat = $now WHERE endpointtagid = $endpointTagId"""
            .update.run)
        Full(EndpointTag(endpointTagId, operationId, tagName, bankId.filter(_.nonEmpty)))
      case other => other
    }

  def deleteByEndpointTagId(endpointTagId: String): Boolean =
    DoobieUtil.runUpdate(sql"DELETE FROM endpointtag WHERE endpointtagid = $endpointTagId".update.run) > 0

  def deleteAll(): Unit = {
    DoobieUtil.runUpdate(sql"DELETE FROM endpointtag".update.run)
    ()
  }
}

object MappedEndpointTagProvider extends EndpointTagProvider with CustomJsonFormats {

  override def getById(endpointTagId: String): Box[EndpointTagT] =
    EndpointTag.findByEndpointTagId(endpointTagId)

  override def getByOperationId(operationId: String): Box[EndpointTagT] =
    EndpointTag.findByOperationId(operationId)

  override def createOrUpdate(endpointTag: EndpointTagT): Box[EndpointTagT] = {
    //to find exists endpointTag, if endpointTagId supplied, query by endpointTagId, or use endpointName and endpointTagId to do query
    val existsEndpointTag: Box[EndpointTag] = endpointTag.endpointTagId match {
      case Some(id) if StringUtils.isNotBlank(id) => EndpointTag.findByEndpointTagId(id)
      case _ => Empty
    }
    tryo {
      existsEndpointTag match {
        case Full(existing) =>
          // Mapper reused the found row and only wrote OperationId/TagName, leaving BankId as it
          // was on that row; a fresh row got whatever BankId its defaults gave it (empty).
          EndpointTag.updateById(existing.endpointTagIdValue, existing.bankIdValue,
            endpointTag.operationId, endpointTag.tagName)
            .openOrThrowException("the row just matched must still be updatable")
        case _ =>
          EndpointTag.insert(None, endpointTag.operationId, endpointTag.tagName)
      }
    }
  }

  override def delete(endpointTagId: String): Box[Boolean] =
    EndpointTag.findByEndpointTagId(endpointTagId).map(_ => EndpointTag.deleteByEndpointTagId(endpointTagId))

  override def getAllEndpointTags: List[EndpointTagT] = EndpointTag.findAll()
}

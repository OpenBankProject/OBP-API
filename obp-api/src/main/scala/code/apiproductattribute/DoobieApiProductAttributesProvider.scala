package code.apiproductattribute

import java.sql.Timestamp

import code.api.util.{APIUtil, DoobieUtil}
import code.util.Helper.MdcLoggable
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import net.liftweb.common.{Box, Empty, Full}
import net.liftweb.util.Helpers.tryo

/** One api-product-attribute row, standing in for the Lift entity in return types. */
case class ApiProductAttributeRow(
  bankId: String,
  apiProductCode: String,
  apiProductAttributeId: String,
  name: String,
  attributeType: String,
  value: String,
  isActive: Option[Boolean]
) extends ApiProductAttributeTrait

/**
 * Doobie implementation of the api-product-attribute store, replacing the Lift
 * ApiProductAttribute entity.
 *
 * createOrUpdateApiProductAttribute looks up by apiProductAttributeId, not by
 * (bankId, apiProductCode) - a bank/product pair can carry more than one attribute with the same
 * name at once, so the unique index (and this lookup) is on the id alone. Supplying an id with no
 * matching row falls back to create, matching the Mapper version.
 *
 * Writes go through runUpdate: outside a request scope runQuery's fallback transactor is
 * Strategy.void on a pool with autoCommit off, so the write would be rolled back on return.
 */
object DoobieApiProductAttributesProvider extends MdcLoggable with ApiProductAttributesProvider {

  private def rowOf(r: (Option[String], Option[String], Option[String], Option[String], Option[String], Option[String], Option[Boolean])): ApiProductAttributeRow =
    ApiProductAttributeRow(r._1.orNull, r._2.orNull, r._3.orNull, r._4.orNull, r._5.orNull, r._6.orNull, Some(r._7.getOrElse(false)))

  private val selectCols: Fragment =
    fr"""SELECT bankid, apiproductcode, apiproductattributeid, name, type_c, value, isactive
         FROM apiproductattribute"""

  override def getApiProductAttributesByBankIdAndCode(
    bankId: String,
    apiProductCode: String
  ): Box[List[ApiProductAttributeTrait]] = tryo {
    DoobieUtil.runQuery(
      (selectCols ++ fr"WHERE bankid = $bankId AND apiproductcode = $apiProductCode")
        .query[(Option[String], Option[String], Option[String], Option[String], Option[String], Option[String], Option[Boolean])].to[List]
    ).map(rowOf)
  }

  override def getApiProductAttributeById(apiProductAttributeId: String): Box[ApiProductAttributeTrait] =
    DoobieUtil.runQuery(
      (selectCols ++ DoobieUtil.firstRowOf(fr"WHERE apiproductattributeid = $apiProductAttributeId"))
        .query[(Option[String], Option[String], Option[String], Option[String], Option[String], Option[String], Option[Boolean])].option
    ) match {
      case Some(r) => Full(rowOf(r))
      case None    => Empty
    }

  override def createOrUpdateApiProductAttribute(
    bankId: String,
    apiProductCode: String,
    apiProductAttributeId: Option[String],
    name: String,
    attributeType: String,
    value: String,
    isActive: Option[Boolean]
  ): Box[ApiProductAttributeTrait] = {
    val active = isActive.getOrElse(true)
    apiProductAttributeId match {
      case Some(id) =>
        // only updates an attribute of this bank and API product, never moves it and never creates one
        getApiProductAttributeById(id).filter(it => it.bankId == bankId && it.apiProductCode == apiProductCode).flatMap { _ =>
          tryo {
            val now = new Timestamp(System.currentTimeMillis)
            DoobieUtil.runUpdate(
              sql"""UPDATE apiproductattribute
                    SET name = ${Option(name)}, type_c = $attributeType, value = ${Option(value)}, isactive = $active,
                        updatedat = $now
                    WHERE apiproductattributeid = $id AND bankid = $bankId AND apiproductcode = $apiProductCode"""
                .update.run)
            ApiProductAttributeRow(bankId, apiProductCode, id, name, attributeType, value, Some(active))
          }
        }
      case None =>
        createNew(bankId, apiProductCode, name, attributeType, value, active)
    }
  }

  private def createNew(
    bankId: String,
    apiProductCode: String,
    name: String,
    attributeType: String,
    value: String,
    isActive: Boolean
  ): Box[ApiProductAttributeTrait] = {
    val id = APIUtil.generateUUID()
    val now = new Timestamp(System.currentTimeMillis)
    tryo {
      DoobieUtil.runUpdate(
        sql"""INSERT INTO apiproductattribute
                (apiproductattributeid, bankid, apiproductcode, name, type_c, value, isactive, createdat, updatedat)
              VALUES ($id, $bankId, $apiProductCode, ${Option(name)}, $attributeType, ${Option(value)}, $isActive, $now, $now)"""
          .update.run)
      ApiProductAttributeRow(bankId, apiProductCode, id, name, attributeType, value, Some(isActive))
    }
  }

  override def deleteApiProductAttribute(apiProductAttributeId: String): Box[Boolean] =
    getApiProductAttributeById(apiProductAttributeId) match {
      case Full(_) =>
        tryo {
          DoobieUtil.runUpdate(
            sql"DELETE FROM apiproductattribute WHERE apiproductattributeid = $apiProductAttributeId".update.run)
          true
        }
      case _ => Empty
    }

  override def deleteApiProductAttributesByBankIdAndCode(bankId: String, apiProductCode: String): Box[Boolean] =
    tryo {
      DoobieUtil.runUpdate(
        sql"DELETE FROM apiproductattribute WHERE bankid = $bankId AND apiproductcode = $apiProductCode".update.run)
      true
    }
}

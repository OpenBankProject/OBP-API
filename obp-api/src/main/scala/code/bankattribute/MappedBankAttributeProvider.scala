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

package code.bankattribute

import code.util.{MappedUUID, UUIDString}
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model.enums.BankAttributeType
import com.openbankproject.commons.model.{BankAttributeTrait, BankId}
import net.liftweb.common.{Box, Empty, Full}
import net.liftweb.mapper.{MappedBoolean, _}
import net.liftweb.util.Helpers.tryo

import scala.concurrent.Future


object BankAttributeProvider extends BankAttributeProviderTrait {

  override def getBankAttributesFromProvider(bankId: BankId): Future[Box[List[BankAttribute]]] =
    Future {
      Box !!  BankAttribute.findAll(
          By(BankAttribute.BankId_, bankId.value)
        )
    }

  override def getBankAttributeById(bankAttributeId: String): Future[Box[BankAttribute]] = Future {
    BankAttribute.find(By(BankAttribute.BankAttributeId, bankAttributeId))
  }

  override def createOrUpdateBankAttribute(bankId: BankId,
                                              bankAttributeId: Option[String],
                                              name: String,
                                              attributType: BankAttributeType.Value,
                                              value: String,
                                              isActive: Option[Boolean]): Future[Box[BankAttribute]] =  {
     bankAttributeId match {
      case Some(id) => Future {
        // an update never moves an attribute to another bank
        BankAttribute.find(By(BankAttribute.BankAttributeId, id), By(BankAttribute.BankId_, bankId.value)) match {
            case Full(attribute) => tryo {
              attribute.BankId_(bankId.value)
                .Name(name)
                .Type(attributType.toString)
                .`Value`(value)
                .IsActive(isActive.getOrElse(true))
                .saveMe()
            }
            case _ => Empty
          }
      }
      case None => Future {
        Full {
          BankAttribute.create
            .BankId_(bankId.value)
            .Name(name)
            .Type(attributType.toString())
            .`Value`(value)
            .IsActive(isActive.getOrElse(true))
            .saveMe()
        }
      }
    }
  }

  override def deleteBankAttribute(bankAttributeId: String): Future[Box[Boolean]] = Future {
    Some(
      BankAttribute.bulkDelete_!!(By(BankAttribute.BankAttributeId, bankAttributeId))
    )
  }
}

class BankAttribute extends BankAttributeTrait with LongKeyedMapper[BankAttribute] with IdPK {

  override def getSingleton: BankAttribute.type = BankAttribute

  object BankId_ extends UUIDString(this) // combination of this
  object BankAttributeId extends MappedUUID(this)
  object Name extends MappedString(this, 50)
  object Type extends MappedString(this, 50)
  object `Value` extends MappedString(this, 255)
  object IsActive extends MappedBoolean(this) {
    override def defaultValue = true
  }


  override def bankId: BankId = BankId(BankId_.get)
  override def bankAttributeId: String = BankAttributeId.get
  override def name: String = Name.get
  override def attributeType: BankAttributeType.Value = BankAttributeType.withName(Type.get)
  override def value: String = `Value`.get
  override def isActive: Option[Boolean] = if (IsActive.jdbcFriendly(IsActive.calcFieldName) == null) { None } else Some(IsActive.get)
  
}

object BankAttribute extends BankAttribute with LongKeyedMetaMapper[BankAttribute] {
  override def dbIndexes = Index(BankId_) :: super.dbIndexes
}


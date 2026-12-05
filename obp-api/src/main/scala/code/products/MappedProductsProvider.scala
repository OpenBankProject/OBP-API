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

package code.products

import com.openbankproject.commons.model.Product
import code.util.UUIDString
import com.openbankproject.commons.model.{BankId, License, Meta, ProductCode}
import net.liftweb.mapper._


object MappedProductsProvider extends ProductsProvider {

  override protected def getProductFromProvider(bankId: BankId, productCode: ProductCode): Option[Product] =
  // Does this implicit cast from MappedProduct to Product?
  MappedProduct.find(
    By(MappedProduct.mBankId, bankId.value),
    By(MappedProduct.mCode, productCode.value)
  )

  override protected def getProductsFromProvider(bankId: BankId): Option[List[Product]] = {
    Some(MappedProduct.findAll(By(MappedProduct.mBankId, bankId.value)))
  }


}

class MappedProduct extends Product with LongKeyedMapper[MappedProduct] with IdPK {

  override def getSingleton: MappedProduct.type = MappedProduct

  object mBankId extends UUIDString(this) // combination of this
  object mCode extends MappedString(this, 50)   // and this is unique
  object mParentProductCode extends MappedString(this, 50)   // and this is unique

  object mName extends MappedString(this, 125)

  // Note we have an database pk called id but don't expose it


  object mCategory extends MappedString(this, 50)
  object mFamily extends MappedString(this, 50)
  object mSuperFamily extends MappedString(this, 50)
  object mMoreInfoUrl extends MappedString(this, 2000) // use URL field?
  object mTermsAndConditionsUrl extends MappedString(this, 2000) // use URL field?
  object mDetails extends MappedString(this, 2000)
  object mDescription extends MappedString(this, 2000)


  // Exposed inside meta.license See below
  object mLicenseId extends UUIDString(this) // This are common open data fields in OBP, add class for them?
  object mLicenseName extends MappedString(this, 255)

  override def bankId: BankId = BankId(mBankId.get)

  override def code: ProductCode = ProductCode(mCode.get)
  override def parentProductCode: ProductCode = ProductCode(mParentProductCode.get)
  override def name: String = mName.get

  override def category: String = mCategory.get
  override def family : String = mFamily.get
  override def superFamily : String = mSuperFamily.get
  override def moreInfoUrl: String = mMoreInfoUrl.get
  override def termsAndConditionsUrl: String = mTermsAndConditionsUrl.get
  override def details: String = mDetails.get
  override def description: String = mDescription.get

  override def meta = Meta (
    license = License (
      id = mLicenseId.get,
      name = mLicenseName.get
    )
  )


}

//
object MappedProduct extends MappedProduct with LongKeyedMetaMapper[MappedProduct] {
  override def dbIndexes = UniqueIndex(mBankId, mCode) :: Index(mBankId) :: super.dbIndexes
}

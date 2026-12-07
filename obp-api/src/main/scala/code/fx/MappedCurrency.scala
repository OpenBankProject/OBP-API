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

package code.fx

import net.liftweb.mapper._

class MappedCurrency extends Currency with KeyedMapper[String, MappedCurrency]{
  def getSingleton: MappedCurrency.type = MappedCurrency

  object mCurrencyCode extends MappedStringIndex(this, 3){
    override def dbNotNull_? = true
    override def dbIndexed_? = true
  }

  object mCurrencyName extends MappedString(this, 50)

  object mCurrencySymbol extends MappedString(this, 3)

  override def currencyCode: String = mCurrencyCode.get

  override def currencyName: String = mCurrencyName.get

  override def currencySymbol: String = mCurrencySymbol.get

  override def primaryKeyField: MappedField[String, MappedCurrency] with IndexedField[String] = mCurrencyCode
}

object MappedCurrency extends MappedCurrency with KeyedMetaMapper[String, MappedCurrency]{}

trait Currency {
  def currencyCode: String

  def currencyName: String

  def currencySymbol: String
}

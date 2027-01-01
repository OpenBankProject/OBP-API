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

package code.metadata.counterparties

import code.util.Inject

import code.api.util.APIUtil
import com.openbankproject.commons.model.CounterpartyBespoke

import scala.collection.immutable.List

object CounterpartyBespokes {

  val counterpartyBespokers = new Inject(() => buildOne) {}

  def buildOne: CounterpartyBespokes = MapperCounterpartyBespokes

}

trait CounterpartyBespokes {
  //Note: Here is tricky, it return the MappedCounterpartyBespoke not the CounterpartyBespokeTrait, because it will be used in `one-to-many` model ...
  def createCounterpartyBespokes(mapperCounterpartyPrimaryKey: Long, bespokes: List[CounterpartyBespoke]): List[MappedCounterpartyBespoke]
  def getCounterpartyBespokesByCounterpartyId(mapperCounterpartyPrimaryKey: Long): List[MappedCounterpartyBespoke]
}

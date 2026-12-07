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

package code.loginattempts

import java.util.Date

import net.liftweb.mapper._

class MappedBadLoginAttempt extends BadLoginAttempt with LongKeyedMapper[MappedBadLoginAttempt] with IdPK {
  def getSingleton: MappedBadLoginAttempt.type = MappedBadLoginAttempt

  object mUsername extends MappedString(this, 100) {
    override def dbNotNull_? = true
  }
  object Provider extends MappedString(this, 100)
  object mBadAttemptsSinceLastSuccessOrReset extends MappedInt(this)
  object mLastFailureDate extends MappedDateTime(this)

  override def username: String = mUsername.get
  override def provider: String = Provider.get
  override def badAttemptsSinceLastSuccessOrReset: Int = mBadAttemptsSinceLastSuccessOrReset.get
  override def lastFailureDate: Date = mLastFailureDate.get
}

object MappedBadLoginAttempt extends MappedBadLoginAttempt with LongKeyedMetaMapper[MappedBadLoginAttempt] {
  override def dbIndexes = UniqueIndex(Provider,mUsername) :: super.dbIndexes
}

trait BadLoginAttempt {
  def username: String
  def provider: String
  def badAttemptsSinceLastSuccessOrReset : Int
  def lastFailureDate : Date
}

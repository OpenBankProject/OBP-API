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

package code.api.util

import com.openbankproject.commons.util.optional
import org.scalatest.Tag
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

// Two classes that hold values of each other, each with a field marked @optional.
case class OptionalCycleFirst(@optional note: String, second: OptionalCycleSecond)
case class OptionalCycleSecond(@optional label: String, firsts: List[OptionalCycleFirst])

/**
 * OptionalFieldSerializer.getOptionals, with no database. It lists the paths of the fields marked
 * @optional in a class and in the classes nested in it.
 */
class OptionalFieldSerializerTest extends AnyFeatureSpec with Matchers {

  object OptionalFields extends Tag("OptionalFieldSerializer")

  Feature("OptionalFieldSerializer.getOptionals") {
    Scenario("gives the same paths for a class however the classes that refer to it were asked about before", OptionalFields) {
      // Asking about the first class walks the second one with the walk cut short at the first.
      // That cut-short result must not become the answer for the second class.
      OptionalFieldSerializer.getOptionals(classOf[OptionalCycleFirst]) should contain theSameElementsAs List("note", "second.label")
      OptionalFieldSerializer.getOptionals(classOf[OptionalCycleSecond]) should contain theSameElementsAs List("label", "firsts.note")
    }
  }
}

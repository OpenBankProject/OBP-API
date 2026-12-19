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

package code.errormessages

import code.api.util.ErrorMessages.{duplicatedMessageNumbersIn, getDuplicatedMessageNumbers}
import code.setup.ServerSetup

class DuplicatedMessages extends ServerSetup {
  Feature("Try to find duplicated message numbers") {
    Scenario("Parse the file ErrorMessages.scala") {
      Then("Size of list of duplicated message numbers has to be 0")
      getDuplicatedMessageNumbers.size should equal(0)
    }

    // A positive control: a check that finds nothing in the real file proves nothing until it is
    // seen finding something in a file that has a duplicate.
    Scenario("Report a number that two vals start with, in all three string forms") {
      val triple = "\"" * 3
      val source = List(
        "object ErrorMessages {",
        "  val A = \"OBP-10001: plain\"",
        "  val B = s\"OBP-10001: interpolated $x\"",
        s"  val C = ${triple}OBP-10002: triple quoted$triple",
        "  final val D: String =",
        s"    ${triple}OBP-10002: the right-hand side starts on the next line$triple",
        "  val E = \"OBP-10003: appears once\"",
        "  // val F = \"OBP-10003: a commented-out val does not count\"",
        "  def $E = E",
        "}"
      ).mkString("\n")
      duplicatedMessageNumbersIn(source).toMap should equal(Map("\"OBP-10001" -> 2, "\"OBP-10002" -> 2))
    }
  }
}

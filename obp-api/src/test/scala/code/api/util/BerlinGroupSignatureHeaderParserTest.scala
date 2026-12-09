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

import code.api.util.BerlinGroupSignatureHeaderParser.parseKeyIdField
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/**
 * keyId is "SN=<serial number>,CA=<distinguished name of the issuing CA>" (NextGenPSD2 IG 1.3.12, 12.2).
 * The CA's name is a whole distinguished name and may hold commas of its own.
 */
class BerlinGroupSignatureHeaderParserTest extends AnyFlatSpec with Matchers {

  "parseKeyIdField" should "take the CA name whole when it has no O attribute" in {
    val parsed = parseKeyIdField("SN=1A2B,CA=CN=conformator-signing-test,C=DE")
    parsed.map(_.sn) shouldBe Right("1A2B")
    parsed.map(_.ca) shouldBe Right("CN=conformator-signing-test,C=DE")
    parsed.map(_.cn) shouldBe Right(Some("conformator-signing-test"))
    parsed.map(_.o) shouldBe Right(None)
  }

  it should "read the IG's example, with spaces and an O attribute" in {
    val parsed = parseKeyIdField("SN=9FA1,CA=CN=D-TRUST%20CA%202-1%202015,O=D-Trust%20GmbH,C=DE")
    parsed.map(_.sn) shouldBe Right("9FA1")
    parsed.map(_.ca) shouldBe Right("CN=D-TRUST%20CA%202-1%202015,O=D-Trust%20GmbH,C=DE")
    parsed.map(_.o) shouldBe Right(Some("D-Trust%20GmbH"))
  }

  it should "take a CA name that does not start with CN" in {
    parseKeyIdField("SN=43A, CA=O=Some Bank, CN=Issuing CA").map(_.ca) shouldBe Right("O=Some Bank,CN=Issuing CA")
  }

  it should "accept CA first, with the serial number among the CA's attributes" in {
    val parsed = parseKeyIdField("CA=CN=MAIB Prisacaru Sergiu (Test), SN=43A, O=MAIB")
    parsed.map(_.sn) shouldBe Right("43A")
    parsed.map(_.ca) shouldBe Right("CN=MAIB Prisacaru Sergiu (Test),O=MAIB")
  }

  it should "refuse a keyId without SN or without CA" in {
    parseKeyIdField("CA=CN=Test CA,O=Test") shouldBe a[Left[_, _]]
    parseKeyIdField("SN=43A,CN=Test CA,O=Test") shouldBe a[Left[_, _]]
    parseKeyIdField("SN=,CA=CN=Test CA") shouldBe a[Left[_, _]]
    parseKeyIdField("SN=43A,CA=") shouldBe a[Left[_, _]]
  }

  it should "refuse a field before CA that is not the serial number" in {
    parseKeyIdField("O=Test,SN=43A,CA=CN=Test CA") shouldBe a[Left[_, _]]
  }
}

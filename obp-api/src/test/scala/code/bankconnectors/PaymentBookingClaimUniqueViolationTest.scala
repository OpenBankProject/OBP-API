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

package code.bankconnectors

import java.sql.{SQLException, SQLIntegrityConstraintViolationException}

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/**
 * A payment held outside the mapped store is claimed for booking by inserting a row that a unique index
 * guards, and an insert that the index refuses means another caller claimed it. Each supported database
 * reports that refusal in its own way; any other failure must not be read as "claimed already", or a
 * payment would be refused on every answer and never booked.
 */
class PaymentBookingClaimUniqueViolationTest extends AnyFlatSpec with Matchers {

  private def error(sqlState: String, vendorCode: Int): SQLException = new SQLException("insert refused", sqlState, vendorCode)

  "A duplicate key" should "be recognised as one on every supported database" in {
    DoobieTransactionRequestQueries.isUniqueViolation(error("23505", 0)) shouldBe true // PostgreSQL, H2
    DoobieTransactionRequestQueries.isUniqueViolation(error("23000", 1062)) shouldBe true // MySQL, MariaDB
    DoobieTransactionRequestQueries.isUniqueViolation(error("23000", 2627)) shouldBe true // SQL Server, unique constraint
    DoobieTransactionRequestQueries.isUniqueViolation(error("23000", 2601)) shouldBe true // SQL Server, unique index
    DoobieTransactionRequestQueries.isUniqueViolation(error("23000", 1)) shouldBe true // Oracle ORA-00001
  }

  it should "be recognised when another exception wraps it" in {
    DoobieTransactionRequestQueries.isUniqueViolation(new RuntimeException("wrapped", error("23505", 0))) shouldBe true
  }

  "Other integrity violations and other failures" should "not be read as a duplicate key" in {
    DoobieTransactionRequestQueries.isUniqueViolation(error("23502", 0)) shouldBe false // not null, PostgreSQL
    DoobieTransactionRequestQueries.isUniqueViolation(error("23000", 1048)) shouldBe false // not null, MySQL
    DoobieTransactionRequestQueries.isUniqueViolation(error("23000", 515)) shouldBe false // not null, SQL Server
    DoobieTransactionRequestQueries.isUniqueViolation(new SQLIntegrityConstraintViolationException("fk", "23503", 0)) shouldBe false
    DoobieTransactionRequestQueries.isUniqueViolation(error("08006", 0)) shouldBe false // connection failure
    DoobieTransactionRequestQueries.isUniqueViolation(new RuntimeException("timeout")) shouldBe false
  }

  "The error kept with a failed booking" should "fit the detail column in bytes, which is how Oracle counts" in {
    val bytes = (text: String) => text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length
    DoobieTransactionRequestQueries.fitDetail("connector refused") shouldBe "connector refused"
    DoobieTransactionRequestQueries.fitDetail("x" * 3000) shouldBe "x" * 2000
    val accented = DoobieTransactionRequestQueries.fitDetail("é" * 2000) // two bytes each in UTF-8
    bytes(accented) should be <= 2000
    accented shouldBe "é" * 1000
    val emoji = new String(Character.toChars(0x1F4B6)) // four bytes, two chars: must not be split
    val cut = DoobieTransactionRequestQueries.fitDetail("a" + emoji * 600)
    bytes(cut) should be <= 2000
    cut shouldBe "a" + emoji * 499
  }
}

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
package code.api.v6_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.util.APIUtil.OAuth._
import code.api.v1_2_1.BankRoutingJsonV121
import code.model.dataAccess.{BankRouting, MappedBank}
import com.openbankproject.commons.model.BankRoutingJson
import net.liftweb.util.Helpers.randomString
import org.json4s._
import org.scalatest.Tag

import java.util.UUID

/**
 * A list of banks shows each bank's routings as Get Bank shows them, and the routings of many banks
 * are read in groups of ids.
 */
class BankListRoutingsTest extends V600ServerSetup {

  object BankListRoutings extends Tag("BankListRoutings")

  // The bank as the database gives it back, so that it carries the routings stored for it.
  private def newBank(routings: List[BankRoutingJson]): MappedBank = {
    val id = s"bank-list-routings-${UUID.randomUUID().toString.take(12)}"
    MappedBank.insert(
      bankId = id,
      fullBankName = randomString(8),
      shortBankName = randomString(5),
      logoURL = "", websiteURL = "", swiftBIC = "",
      nationalIdentifier = randomString(5),
      bankRoutingScheme = "",
      bankRoutingAddress = "",
      createdByUserId = "")
    BankRouting.replaceRoutingsOf(id, routings)
    MappedBank.findByBankId(com.openbankproject.commons.model.BankId(id)).openOrThrowException("the bank just stored")
  }

  // A BIC address no other bank has: a scheme and address pair is stored only once.
  private def newBicAddress(): String =
    s"TESTDE${UUID.randomUUID().toString.replace("-", "").take(16).toUpperCase}XXX"

  private def someBanks(): List[MappedBank] =
    newBank(Nil) :: (1 to 5).toList.map(_ => newBank(List(
      BankRoutingJson("BIC", newBicAddress()),
      BankRoutingJson("BLZ", randomString(8)))))

  feature("Bank routings in a list of banks") {

    scenario("the BIC addresses made for the banks of these tests are all different", BankListRoutings) {
      val addresses = (1 to 2000).toList.map(_ => newBicAddress())
      addresses.distinct.size should equal(addresses.size)
    }

    scenario("each bank in the list shows the same routings as Get Bank shows for it", BankListRoutings) {
      val banks = someBanks()
      val listed = JSONFactory600.createBanksJsonV600(banks.map(_ -> Nil)).banks
      listed.map(_.bank_id) should equal(banks.map(_.bankId.value))
      listed.map(_.bank_routings) should equal(banks.map(bank => JSONFactory600.createBankJsonV600(bank).bank_routings))
      listed.head.bank_routings should equal(List(BankRoutingJsonV121("OBP", banks.head.bankId.value)))
      listed(1).bank_routings.map(_.scheme) should equal(List("OBP", "BIC", "BLZ"))
    }

    scenario("a long list of bank ids is read in groups and gives every stored bank its routings", BankListRoutings) {
      val stored = someBanks().tail.map(_.bankId.value)
      val unknown = (1 to 2500).toList.map(n => s"bank-list-routings-unknown-$n")
      // Stored banks in the first, a middle and the last group of ids.
      val ids = stored.take(1) ::: unknown.take(1200) ::: stored.slice(1, 2) ::: unknown.drop(1200) ::: stored.drop(2)
      BankRouting.routingsOfBanks(ids) should equal(stored.map(id => id -> BankRouting.routingsOf(id)).toMap)
    }

    scenario("Get Banks shows the routings of each bank", BankListRoutings) {
      val banks = someBanks()
      val response = makeGetRequest((v6_0_0_Request / "banks").GET)
      response.code should equal(200)
      val shown = (response.body \ "banks").children
        .map(b => ((b \ "bank_id").extractAs[String], (b \ "bank_routings").extract[List[BankRoutingJsonV121]]))
        .toMap
      banks.foreach { bank =>
        shown.get(bank.bankId.value) should equal(Some(JSONFactory600.createBankJsonV600(bank).bank_routings))
      }
    }
  }
}

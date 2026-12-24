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

import code.api.util.APIUtil.OAuth._
import code.api.v1_2_1.BankRoutingJsonV121
import code.model.dataAccess.{BankRouting, MappedBank}
import com.openbankproject.commons.model.BankRoutingJson
import net.liftweb.db.{DB, DBLogEntry}
import net.liftweb.util.Helpers.randomString
import org.json4s._
import org.scalatest.Tag

import java.util.UUID
import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}

/**
 * A list of banks reads the bank routing table once for every 1000 banks it holds, and shows each
 * bank's routings as Get Bank shows them.
 */
class BankListRoutingsTest extends V600ServerSetup {

  object BankListRoutings extends Tag("BankListRoutings")

  /** Counts the queries on the bank routing table that `body` makes. */
  private def bankRoutingQueriesIn(body: => Any): Int = {
    BankRoutingQueryCounter.install()
    BankRoutingQueryCounter.count.set(0)
    BankRoutingQueryCounter.enabled.set(true)
    try body finally BankRoutingQueryCounter.enabled.set(false)
    BankRoutingQueryCounter.count.get()
  }

  private def newBank(routings: List[BankRoutingJson]): MappedBank = {
    val id = s"bank-list-routings-${UUID.randomUUID().toString.take(12)}"
    val bank = MappedBank.create
      .fullBankName(randomString(8))
      .shortBankName(randomString(5))
      .permalink(id)
      .national_identifier(randomString(5))
      .mBankRoutingScheme("")
      .mBankRoutingAddress("")
      .saveMe()
    BankRouting.replaceRoutingsOf(id, routings)
    bank
  }

  private def someBanks(): List[MappedBank] =
    newBank(Nil) :: (1 to 5).toList.map(_ => newBank(List(
      BankRoutingJson("BIC", s"TESTDE${randomString(2).toUpperCase}XXX"),
      BankRoutingJson("BLZ", randomString(8)))))

  feature("Bank routings in a list of banks") {

    scenario("each bank in the list shows the same routings as Get Bank shows for it", BankListRoutings) {
      val banks = someBanks()
      val listed = JSONFactory600.createBanksJsonV600(banks.map(_ -> Nil)).banks
      listed.map(_.bank_id) should equal(banks.map(_.bankId.value))
      listed.map(_.bank_routings) should equal(banks.map(bank => JSONFactory600.createBankJsonV600(bank).bank_routings))
      listed.head.bank_routings should equal(List(BankRoutingJsonV121("OBP", banks.head.bankId.value)))
      listed(1).bank_routings.map(_.scheme) should equal(List("OBP", "BIC", "BLZ"))
    }

    scenario("a list of up to 1000 banks reads the bank routings with one query", BankListRoutings) {
      val banks = someBanks()
      bankRoutingQueriesIn(JSONFactory600.createBanksJsonV600(banks.map(_ -> Nil))) should equal(1)
    }

    scenario("a longer list of banks is read in groups of 1000 ids", BankListRoutings) {
      val stored = someBanks().tail.map(_.bankId.value)
      val unknown = (1 to 2500).toList.map(n => s"bank-list-routings-unknown-$n")
      // Stored banks in the first, the second and the last group of ids.
      val ids = stored.take(1) ::: unknown.take(1200) ::: stored.slice(1, 2) ::: unknown.drop(1200) ::: stored.drop(2)
      lazy val routings = BankRouting.routingsOfBanks(ids)
      bankRoutingQueriesIn(routings) should equal(3)
      routings should equal(stored.map(id => id -> BankRouting.routingsOf(id)).toMap)
    }

    scenario("one bank's routings are read once", BankListRoutings) {
      val bank = someBanks().last
      bankRoutingQueriesIn(JSONFactory600.createBankJsonV600(bank)) should equal(1)
    }

    scenario("Get Banks shows the routings of each bank", BankListRoutings) {
      val banks = someBanks()
      val response = makeGetRequest((v6_0_0_Request / "banks").GET)
      response.code should equal(200)
      val shown = (response.body \ "banks").children
        .map(b => ((b \ "bank_id").extract[String], (b \ "bank_routings").extract[List[BankRoutingJsonV121]]))
        .toMap
      banks.foreach { bank =>
        shown.get(bank.bankId.value) should equal(Some(JSONFactory600.createBankJsonV600(bank).bank_routings))
      }
    }
  }
}

private object BankRoutingQueryCounter {
  val enabled = new AtomicBoolean(false)
  val count = new AtomicInteger(0)
  private val installed = new AtomicBoolean(false)

  def install(): Unit = if (installed.compareAndSet(false, true)) DB.addLogFunc { case (log, _) =>
    if (enabled.get()) log.statementEntries.foreach { case DBLogEntry(statement, _) =>
      if (statement.toLowerCase.contains("from mappedbankrouting")) count.incrementAndGet()
    }
  }
}

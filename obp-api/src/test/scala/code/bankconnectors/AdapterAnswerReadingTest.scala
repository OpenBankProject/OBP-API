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

import code.api.util.CustomJsonFormats
import code.api.v5_1_0.V510ServerSetup
import code.bankconnectors.storedprocedure.StoredProcedureConnector_vDec2019
import com.openbankproject.commons.dto.{InBoundGetBank, InBoundUpdateAccountLabel}
import com.openbankproject.commons.util.{JsonAliases, ReflectUtils}
import net.liftweb.common.{Empty, Failure, Full}
import org.json4s.native.Serialization

/**
 * Reading an adapter's answer. AdapterAnswerShapeTest covers the comparison itself.
 */
class AdapterAnswerReadingTest extends V510ServerSetup {

  private val bank =
    """{"bankId": {"value": "bank-1"}, "shortName": "One", "fullName": "Bank One", "logoUrl": "", "websiteUrl": "",
      | "bankRoutingScheme": "BIC", "bankRoutingAddress": "ONEXXX"}""".stripMargin
  private def answer(data: String) =
    s"""{"inboundAdapterCallContext": {"correlationId": "c1"}, "status": {"errorCode": "", "backendMessages": []}, "data": $data}"""

  feature("An answer that cannot be read is refused with the place that is wrong") {

    scenario("a list where a boolean belongs") {
      Connector.extractAdapterResponse[InBoundUpdateAccountLabel](answer("[true]"), Empty, "obp_update_account_label") match {
        case failure: Failure =>
          val text = failure.messageChain + failure.toString
          text should include("The Json body should be the com.openbankproject.commons.dto.InBoundUpdateAccountLabel")
          text should include("obp_update_account_label: data: boolean expected, got array")
        case other => fail(s"expected a failure, got $other")
      }
    }

    scenario("a valid answer is read as before") {
      Connector.extractAdapterResponse[InBoundGetBank](answer(bank), Empty, "obp_get_bank") match {
        case Full(inBound) => inBound.data.bankId.value should equal("bank-1")
        case other => fail(s"expected the bank, got $other")
      }
    }
  }

  feature("The message docs") {

    scenario("no example answer deviates from its own message") {
      val docs = StoredProcedureConnector_vDec2019.messageDocs.toList
        .filterNot(_.exampleInboundMessage.getClass.getSimpleName.endsWith("Doc"))
      docs.size should be > 100
      val deviating = docs.flatMap { doc =>
        val example = JsonAliases.parse(Serialization.write(doc.exampleInboundMessage)(CustomJsonFormats.nullTolerateFormats))
        val deviations = AdapterAnswerShape.deviations(example, ReflectUtils.classToType(doc.exampleInboundMessage.getClass))
        if (deviations.isEmpty) None else Some(s"${doc.process} ${AdapterAnswerShape.describe(deviations)}")
      }
      deviating should equal(Nil)
    }
  }
}

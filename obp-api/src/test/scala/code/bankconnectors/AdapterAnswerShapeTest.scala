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

import com.openbankproject.commons.dto._
import com.openbankproject.commons.util.JsonAliases
import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

/**
 * What OBP-API says about an adapter's answer of the wrong shape. Pure: no server, no database.
 */
class AdapterAnswerShapeTest extends AnyFeatureSpec with Matchers {

  private val envelope = """"inboundAdapterCallContext": {"correlationId": "c1"}, "status": {"errorCode": "", "backendMessages": []}"""
  private val bank =
    """{"bankId": {"value": "bank-1"}, "shortName": "One", "fullName": "Bank One", "logoUrl": "", "websiteUrl": "",
      | "bankRoutingScheme": "BIC", "bankRoutingAddress": "ONEXXX"}""".stripMargin
  private def customer(creditLimit: String = """{"currency": "EUR", "amount": "secret-4711"}""", extra: String = "") =
    s"""{"customerId": "c-1", "bankId": "bank-1", "number": "1", "legalName": "Secret Name", "mobileNumber": "1",
       | "email": "e", "faceImage": {"date": "2026-01-02T00:00:00Z", "url": "u"}, "dateOfBirth": "2000-01-02T00:00:00Z",
       | "relationshipStatus": "s", "dependents": 1, "dobOfDependents": [], "highestEducationAttained": "h",
       | "employmentStatus": "e", "creditRating": {"rating": "A", "source": "s"}, "creditLimit": $creditLimit,
       | "kycStatus": true, "lastOkDate": "2026-01-02T00:00:00Z", "title": "t", "branchId": "b", "nameSuffix": "n"$extra}""".stripMargin
  private def answer(data: String) = s"""{$envelope, "data": $data}"""

  private def bankDeviations(data: String) =
    AdapterAnswerShape.deviations[InBoundGetBank](JsonAliases.parse(answer(data))).map(_.toString)
  private def customerDeviations(data: String) =
    AdapterAnswerShape.deviations[InBoundGetCustomersByUserId](JsonAliases.parse(answer(data))).map(_.toString)

  Feature("The deviations of an answer from the message it should be") {

    Scenario("a valid answer has none") {
      bankDeviations(bank) should equal(Nil)
      customerDeviations(s"[${customer()}]") should equal(Nil)
    }

    Scenario("a list around a nested object is named by its path, once for all elements") {
      val wrapped = customer(creditLimit = """[{"currency": "EUR", "amount": "secret-4711"}]""")
      customerDeviations(s"[$wrapped, $wrapped]") should equal(List("data[].creditLimit: object expected, got array"))
    }

    Scenario("a needed field that is missing is named, an optional one is not") {
      // swiftBic and nationalIdentifier are @optional, customerType is an Option: none is in these answers
      bankDeviations(bank.replace("\"shortName\": \"One\", ", "")) should equal(List("data.shortName: string expected, missing"))
    }

    Scenario("null is accepted for any field") {
      bankDeviations(bank.replace("\"One\"", "null")) should equal(Nil)
    }

    Scenario("a value of the wrong type") {
      bankDeviations(bank.replace("\"One\"", "{\"a\": 1}")) should equal(List("data.shortName: string expected, got object"))
      customerDeviations(s"[${customer().replace("\"kycStatus\": true", "\"kycStatus\": \"yes\"")}]") should equal(
        List("data[].kycStatus: boolean expected, got string"))
      customerDeviations(s"[${customer().replace("\"dateOfBirth\": \"2000-01-02T00:00:00Z\"", "\"dateOfBirth\": \"02.01.2000\"")}]") should equal(
        List("data[].dateOfBirth: date like 2026-01-31T00:00:00Z expected, got string"))
    }

    Scenario("a number where a string belongs is read, so it is no deviation") {
      bankDeviations(bank.replace("\"One\"", "1")) should equal(Nil)
    }

    Scenario("an error answer needs no data") {
      val refused = """{"inboundAdapterCallContext": {"correlationId": "c1"}, "status": {"errorCode": "OBP-1", "backendMessages": []}}"""
      AdapterAnswerShape.deviations[InBoundGetBank](JsonAliases.parse(refused)) should equal(Nil)
    }

    Scenario("the description holds no values") {
      val wrapped = customer(creditLimit = """[{"currency": "EUR", "amount": "secret-4711"}]""")
      val text = AdapterAnswerShape.describe(AdapterAnswerShape.deviations[InBoundGetCustomersByUserId](
        JsonAliases.parse(answer(s"[$wrapped]"))))
      text should include("creditLimit")
      text should not include "secret-4711"
      text should not include "Secret Name"
    }

    Scenario("a long list of deviations is cut") {
      val many = (1 to 30).toList.map(i => AdapterAnswerShape.Deviation(s"data.f$i", "string", "missing"))
      AdapterAnswerShape.describe(many) should endWith("and 20 more")
    }
  }
}

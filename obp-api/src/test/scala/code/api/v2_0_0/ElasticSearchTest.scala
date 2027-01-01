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

package code.api.v2_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole
import code.api.util.ErrorMessages.InvalidElasticSearchType
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import com.openbankproject.commons.model.ErrorMessage

class ElasticSearchTest extends V200ServerSetup with DefaultUsers {

  Feature("Search Metrics and Search Warehouse only accept a plain esType - v2.0.0") {

    Scenario("We search metrics with an esType that leaves the metrics index") {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canSearchMetrics.toString)
      When("esType holds dot segments")
      val request = (v2_0Request / "search" / "metrics" / "esType=..&q=*").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 400 with the invalid esType message")
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should equal(InvalidElasticSearchType)
    }

    Scenario("We search the warehouse with an esType that leaves the allowed indices") {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, ApiRole.canSearchWarehouse.toString)
      When("esType holds a question mark")
      val request = (v2_0Request / "search" / "warehouse" / "esType=x?y&q=*").GET <@ (user1)
      val response = makeGetRequest(request)
      Then("We should get a 400 with the invalid esType message")
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should equal(InvalidElasticSearchType)
    }
  }
}

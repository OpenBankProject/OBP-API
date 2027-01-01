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
import code.api.util.OBPDescending
import code.api.util.OBPLimit
import code.api.util.OBPOrdering
import code.metrics.{APIMetrics, MetricBatchWriter}
import com.openbankproject.commons.util.ApiVersion
import org.json4s.{jvalue2extractable, jvalue2monadic}
import org.scalatest.Tag

import java.util.UUID

/**
 * GET /obp/v6.0.0/root, GET /obp/v6.0.0/ and GET /obp/v7.0.0/root run through EndpointHelpers: an anonymous call is
 * answered, carries the X-Rate-Limit-* headers, and leaves a metric row. Each call carries a unique
 * query parameter, so its row can be told from the rows other suites write (write_metrics is JVM-wide).
 */
class RootEndpointRecordedTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint1 extends Tag("root")

  private def rowsFor(marker: String) = {
    MetricBatchWriter.flush()
    // A limit no other query uses, so the cached result of an earlier query is not returned.
    val limit = 3000 + scala.util.Random.nextInt(1000)
    APIMetrics.apiMetrics.vend
      .getAllMetrics(List(OBPLimit(limit), OBPOrdering(None, OBPDescending)))
      .filter(_.getUrl().contains(marker))
  }

  Feature(s"root of version $VersionOfApi is recorded - $VersionOfApi") {

    List[(String, () => code.setup.OBPReq, String)](
      ("GET /obp/v6.0.0/root", () => v6_0_0_Request / "root", "v6.0.0"),
      ("GET /obp/v6.0.0/ (bare prefix)", () => v6_0_0_Request, "v6.0.0"),
      ("GET /obp/v7.0.0/root", () => baseRequest / "obp" / "v7.0.0" / "root", "v7.0.0")
    ).foreach { case (label, request, servedVersion) =>
      Scenario(s"$label answers without authentication, with rate limit headers and a metric row", ApiEndpoint1, VersionOfApi) {
        setPropsValues("write_metrics" -> "true")
        val marker = UUID.randomUUID().toString.replace("-", "")

        When("an anonymous caller makes the request")
        val response = makeGetRequest(request().GET <<? List(("recorded", marker)))

        Then("it is answered, and carries the API info")
        response.code should equal(200)
        (response.body \ "version").extractOptAs[String] should not be empty

        And("the X-Rate-Limit-* headers are present")
        List("X-Rate-Limit-Limit", "X-Rate-Limit-Remaining", "X-Rate-Limit-Reset").foreach { name =>
          withClue(s"$name: ") {
            response.headers.flatMap(h => Option(h.get(name))) should not be empty
          }
        }

        And("a metric row was written for the call")
        val rows = rowsFor(marker)
        rows should have size 1
        rows.head.getVerb() should equal("GET")
        rows.head.getHttpCode() should equal(200)
        rows.head.getImplementedInVersion() should equal(servedVersion)
      }
    }
  }
}

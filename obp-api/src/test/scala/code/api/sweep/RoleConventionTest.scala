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

package code.api.sweep

import code.api.util.ApiRole
import code.setup.ServerSetupWithTestData
import org.scalatest.Tag

/**
 * Checks every endpoint in EndpointCatalog against RoleConvention: a DELETE endpoint must only
 * accept delete Roles, and a POST, PUT or PATCH endpoint must not accept a read Role. Senti once swapped CanDeleteIpPenalty for CanGetIpPenalties on Delete IP
 * Penalty and nothing noticed, so a user who may only see IP penalties could have lifted them.
 */
class RoleConventionTest extends ServerSetupWithTestData {

  object RoleConventionTag extends Tag("RoleConvention")

  // Endpoints whose roles the framework enforces, so the doc's roles are the real gate.
  private def checked = EndpointCatalog.all.filter(EndpointCatalog.roleSkipReason(_).isEmpty)

  feature("Every delete endpoint asks for a delete Role") {

    scenario("no DELETE endpoint accepts a Role that is not a delete Role", RoleConventionTag) {
      val violations = checked
        .filterNot(doc => RoleConvention.allowedExceptions.contains(doc.operationId))
        .flatMap(RoleConvention.deleteViolations)
      withClue(s"${violations.size} delete endpoints accept a Role that is not a delete Role. " +
               "Give each one its delete Role from ApiRole, or, if the Role is right on purpose, " +
               "add it to RoleConvention.allowedExceptions with the reason:\n" +
               violations.mkString("\n") + "\n") {
        violations shouldBe empty
      }
    }

    scenario("the probe's mistake on Delete IP Penalty is reported", RoleConventionTag) {
      val doc = EndpointCatalog.all.find(_.operationId == "OBPv7.0.0-deleteIpPenalty")
      withClue("OBPv7.0.0-deleteIpPenalty is no longer in the catalog, so update this test: ") {
        doc should not be empty
      }
      RoleConvention.deleteViolations(doc.get) shouldBe empty
      // The read Role in place of the delete Role, as the careless-edit probe made it.
      val withReadRole = doc.get.copy(roles = Some(List(ApiRole.canGetIpPenalties)))
      val reported = RoleConvention.deleteViolations(withReadRole)
      reported should have size 1
      reported.head should include("CanGetIpPenalties")
    }

    scenario("every allowed exception still names a delete endpoint that needs it", RoleConventionTag) {
      val byId = EndpointCatalog.all.map(doc => doc.operationId -> doc).toMap
      RoleConvention.allowedExceptions.keys.foreach { operationId =>
        withClue(s"$operationId is in RoleConvention.allowedExceptions but is not in the catalog " +
                 "any more. Remove the entry: ") {
          byId.contains(operationId) shouldBe true
        }
        withClue(s"$operationId is in RoleConvention.allowedExceptions but now only accepts " +
                 "delete Roles. Remove the entry: ") {
          RoleConvention.deleteViolations(byId(operationId)) should not be empty
        }
      }
    }
  }

  feature("No endpoint that changes data accepts a read Role") {

    scenario("no POST, PUT or PATCH endpoint accepts a read Role", RoleConventionTag) {
      val violations = checked
        .filterNot(doc => RoleConvention.allowedReadRolesOnWrite.contains(doc.operationId))
        .flatMap(RoleConvention.writeViolations)
      withClue(s"${violations.size} endpoints that change data accept a read Role. Give each one " +
               "its create or update Role from ApiRole, or, if the endpoint only reads, add it to " +
               "RoleConvention.allowedReadRolesOnWrite with the reason:\n" +
               violations.mkString("\n") + "\n") {
        violations shouldBe empty
      }
    }

    scenario("a read Role on Create IP Penalty is reported", RoleConventionTag) {
      val doc = EndpointCatalog.all.find(_.operationId == "OBPv7.0.0-createIpPenalty")
      withClue("OBPv7.0.0-createIpPenalty is no longer in the catalog, so update this test: ") {
        doc should not be empty
      }
      RoleConvention.writeViolations(doc.get) shouldBe empty
      // The same kind of mistake as the probe's, on an endpoint that creates.
      val withReadRole = doc.get.copy(roles = Some(List(ApiRole.canGetIpPenalties)))
      val reported = RoleConvention.writeViolations(withReadRole)
      reported should have size 1
      reported.head should include("CanGetIpPenalties")
    }

    scenario("every allowed read Role on a write endpoint is still needed", RoleConventionTag) {
      val byId = EndpointCatalog.all.map(doc => doc.operationId -> doc).toMap
      RoleConvention.allowedReadRolesOnWrite.keys.foreach { operationId =>
        withClue(s"$operationId is in RoleConvention.allowedReadRolesOnWrite but is not in the " +
                 "catalog any more. Remove the entry: ") {
          byId.contains(operationId) shouldBe true
        }
        withClue(s"$operationId is in RoleConvention.allowedReadRolesOnWrite but no longer " +
                 "accepts a read Role. Remove the entry: ") {
          RoleConvention.writeViolations(byId(operationId)) should not be empty
        }
      }
    }
  }
}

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
import code.api.util.ApiRole._
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import code.entitlement.Entitlement
import code.setup.DefaultUsers
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag

/** DELETE /entitlements/ENTITLEMENT_ID answers 204 with no body, as its ResourceDoc says. */
class DeleteEntitlementTest extends V600ServerSetup with DefaultUsers {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint extends Tag(nameOf(Implementations6_0_0.deleteEntitlement))

  feature(s"Delete an Entitlement - $VersionOfApi") {
    scenario("With the Role, the Entitlement is deleted and the answer is 204 with no body", ApiEndpoint, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanDeleteEntitlementAtAnyBank.toString)
      val entitlementId = Entitlement.entitlement.vend
        .addEntitlement(testBankId1.value, resourceUser2.userId, CanGetCustomersAtOneBank.toString)
        .map(_.entitlementId).openOrThrowException("could not create the Entitlement")

      val response = makeDeleteRequest((v6_0_0_Request / "entitlements" / entitlementId).DELETE <@ (user1))
      response.code should equal(204)
      Entitlement.entitlement.vend.getEntitlementById(entitlementId).isDefined should equal(false)

      Then("deleting it again still answers 204")
      makeDeleteRequest((v6_0_0_Request / "entitlements" / entitlementId).DELETE <@ (user1)).code should equal(204)
    }
  }
}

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
import org.json4s.jvalue2extractable
import code.accountaccessrequest.AccountAccessRequestTrait
import code.api.util.APIUtil.OAuth._
import code.api.util.APIUtil.generateUUID
import code.api.util.ApiRole.canUpdateAccountAccessRequestAtAnyBank
import code.api.util.ErrorMessages.MakerCheckerSameUser
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import com.github.dwickern.macros.NameOf.nameOf
import code.api.v6_0_0.JSONFactory600.{PostApproveAccountAccessRequestJsonV600, PostRejectAccountAccessRequestJsonV600}
import code.entitlement.Entitlement
import code.users.Users
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.model.enums.AccountAccessRequestStatus
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag
import org.json4s.jvalue2extractable

/** The checker of an account access request must be a different person from its maker,
 *  also when one of them calls through a Consent of the other. */
class AccountAccessRequestMakerCheckerTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations6_0_0.approveAccountAccessRequest))
  object ApiEndpoint2 extends Tag(nameOf(Implementations6_0_0.rejectAccountAccessRequest))

  // a user minted by a Consent that user1 gave, so it acts for user1
  private def consentUserOfUser1(): String = {
    val consent = code.consent.MappedConsent.insertWithConsentId(generateUUID(), userId = resourceUser1.userId)
    Users.users.vend.createResourceUser(
      provider = "maker-checker-test-provider",
      providerId = Some(generateUUID()),
      createdByConsentId = Some(consent.consentId),
      name = Some("maker-checker-test-agent"),
      email = None,
      userId = None,
      createdByUserInvitationId = None,
      company = None,
      lastMarketingAgreementSignedDate = None
    ).openOrThrowException("expected the consent user to be created").userId
  }

  // a request made by user1's consent user, for user2
  private def requestMadeForUser1(): String =
    AccountAccessRequestTrait.accountAccessRequest.vend.createAccountAccessRequest(
      bankId = testBankId1.value, accountId = testAccountId1.value, viewId = "owner", isSystemView = true,
      requestorUserId = consentUserOfUser1(), targetUserId = resourceUser2.userId,
      businessJustification = "maker checker test"
    ).openOrThrowException("expected the account access request to be created").accountAccessRequestId

  private def requestPath(requestId: String) =
    v6_0_0_Request / "banks" / testBankId1.value / "accounts" / testAccountId1.value /
      "account-access-requests" / requestId

  Feature(s"Maker and checker of an account access request are different people - $VersionOfApi") {

    Scenario("user1 cannot approve a request their own Consent made", ApiEndpoint1, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateAccountAccessRequestAtAnyBank.toString)
      val requestId = requestMadeForUser1()
      val response = makePostRequest((requestPath(requestId) / "approval").POST <@ (user1),
        write(PostApproveAccountAccessRequestJsonV600(comment = Some("approving my own request"))))
      Then("We should get a 400 and the request stays INITIATED")
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should equal(MakerCheckerSameUser)
      AccountAccessRequestTrait.accountAccessRequest.vend.getById(requestId)
        .map(_.status) shouldBe net.liftweb.common.Full(AccountAccessRequestStatus.INITIATED.toString)
    }

    Scenario("user1 cannot reject a request their own Consent made", ApiEndpoint2, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateAccountAccessRequestAtAnyBank.toString)
      val requestId = requestMadeForUser1()
      val response = makePostRequest((requestPath(requestId) / "rejection").POST <@ (user1),
        write(PostRejectAccountAccessRequestJsonV600(comment = "rejecting my own request")))
      Then("We should get a 400")
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should equal(MakerCheckerSameUser)
    }
  }
}

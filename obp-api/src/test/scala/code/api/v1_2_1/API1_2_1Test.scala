/**
Open Bank Project - API
Copyright (C) 2011-2019, TESOBE GmbH.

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
package code.api.v1_2_1

import com.openbankproject.commons.util.ClassTagExtraction.*
import _root_.org.json4s.native.Serialization.write
import code.api.Constant._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.APIUtil
import code.api.util.APIUtil.OAuth._
import code.api.util.APIUtil.isValidSystemViewId
import code.api.util.ErrorMessages._
import code.bankconnectors.Connector
import code.setup.{APIResponse, DefaultUsers, PrivateUser2AccountsAndSetUpWithTestData, ServerSetupWithTestData}
import code.accountholders.AccountHolders
import code.views.Views
import code.views.system.AccountAccess
// ErrorMessage is excluded: this file is in package code.api.v1_2_1, which defines its
// own ErrorMessage, and that one shadows the wildcard-imported commons class. Both are
// case class ErrorMessage(code: Int, message: String), so resolution never changed the
// behaviour here - the exclusion just states which one the extract calls below mean.
import com.openbankproject.commons.model.{ErrorMessage => _, _}
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._
import net.liftweb.util.Helpers._
import org.scalatest.Tag

import scala.util.Random._

class API1_2_1Test extends ServerSetupWithTestData with DefaultUsers with PrivateUser2AccountsAndSetUpWithTestData {

  def v1_2_1Request = baseRequest / "obp" / "v1.2.1"

  val viewFields = List(
    CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_OTHER_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_METADATA,
    CAN_SEE_TRANSACTION_DESCRIPTION,
    CAN_SEE_TRANSACTION_AMOUNT,
    CAN_SEE_TRANSACTION_TYPE,
    CAN_SEE_TRANSACTION_CURRENCY,
    CAN_SEE_TRANSACTION_START_DATE,
    CAN_SEE_TRANSACTION_FINISH_DATE,
    CAN_SEE_TRANSACTION_BALANCE,
    CAN_SEE_COMMENTS,
    CAN_SEE_OWNER_COMMENT,
    CAN_SEE_TAGS,
    CAN_SEE_IMAGES,
    CAN_SEE_BANK_ACCOUNT_OWNERS,
    CAN_SEE_BANK_ACCOUNT_TYPE,
    CAN_SEE_BANK_ACCOUNT_BALANCE,
    CAN_SEE_BANK_ACCOUNT_CURRENCY,
    CAN_SEE_BANK_ACCOUNT_LABEL,
    CAN_SEE_BANK_ACCOUNT_NATIONAL_IDENTIFIER,
    CAN_SEE_BANK_ACCOUNT_SWIFT_BIC,
    CAN_SEE_BANK_ACCOUNT_IBAN,
    CAN_SEE_BANK_ACCOUNT_NUMBER,
    CAN_SEE_BANK_ACCOUNT_BANK_NAME,
    CAN_SEE_OTHER_ACCOUNT_NATIONAL_IDENTIFIER,
    CAN_SEE_OTHER_ACCOUNT_SWIFT_BIC,
    CAN_SEE_OTHER_ACCOUNT_IBAN,
    CAN_SEE_OTHER_ACCOUNT_BANK_NAME,
    CAN_SEE_OTHER_ACCOUNT_NUMBER,
    CAN_SEE_OTHER_ACCOUNT_METADATA,
    CAN_SEE_OTHER_ACCOUNT_KIND,
    CAN_SEE_MORE_INFO,
    CAN_SEE_URL,
    CAN_SEE_IMAGE_URL,
    CAN_SEE_OPEN_CORPORATES_URL,
    CAN_SEE_CORPORATE_LOCATION,
    CAN_SEE_PHYSICAL_LOCATION,
    CAN_SEE_PUBLIC_ALIAS,
    CAN_SEE_PRIVATE_ALIAS,
    CAN_ADD_MORE_INFO,
    CAN_ADD_URL,
    CAN_ADD_IMAGE_URL,
    CAN_ADD_OPEN_CORPORATES_URL,
    CAN_ADD_CORPORATE_LOCATION,
    CAN_ADD_PHYSICAL_LOCATION,
    CAN_ADD_PUBLIC_ALIAS,
    CAN_ADD_PRIVATE_ALIAS,
    CAN_DELETE_CORPORATE_LOCATION,
    CAN_DELETE_PHYSICAL_LOCATION,
    CAN_EDIT_OWNER_COMMENT,
    CAN_ADD_COMMENT,
    CAN_DELETE_COMMENT,
    CAN_ADD_TAG,
    CAN_DELETE_TAG,
    CAN_ADD_IMAGE,
    CAN_DELETE_IMAGE,
    CAN_ADD_WHERE_TAG,
    CAN_SEE_WHERE_TAG,
    CAN_DELETE_WHERE_TAG
  )

  /************************* test tags ************************/

  /**
   * Example: To run tests with tag "getPermissions":
   * 	mvn test -D tagsToInclude=getPermissions
   *
   *  This is made possible by the scalatest maven plugin
   */

  object CurrentTest extends Tag("currentScenario")
  object API1_2_1 extends Tag("api1.2.1")
  object APIInfo extends Tag("apiInfo")
  object GetHostedBanks extends Tag("hostedBanks")
  object GetHostedBank extends Tag("getHostedBank")
  object GetBankAccounts extends Tag("getBankAccounts")
  object GetPublicBankAccounts extends Tag("getPublicBankAccounts")
  object GetPrivateBankAccounts extends Tag("getPrivateBankAccounts")
  //I would have prefered to change, e.g. GetBankAccounts to be GetBankAccountsForOneBank instead of
  //making a new tag GetBankAccountsForAllBanks, but I didn't as to preserve tag compatibility between api versions
  object GetBankAccountsForAllBanks extends Tag("getBankAccountsForAllBanks")
  object GetPublicBankAccountsForAllBanks extends Tag("getPublicBankAccountsForAllBanks")
  object GetPrivateBankAccountsForAllBanks extends Tag("getPrivateBankAccountsForAllBanks")
  object GetBankAccount extends Tag("getBankAccount")
  object GetViews extends Tag("getViews")
  object PostView extends Tag("postView")
  object PutView extends Tag("putView")
  object DeleteView extends Tag("deleteView")
  object GetPermissions extends Tag("getPermissions")
  object GetPermission extends Tag("getPermission")
  object PostPermission extends Tag("postPermission")
  object PostPermissions extends Tag("postPermissions")
  object DeletePermission extends Tag("deletePermission")
  object DeletePermissions extends Tag("deletePermissions")
  object GetCounterparties extends Tag("getCounterparties")
  object GetCounterparty extends Tag("getCounterparty")
  object GetCounterpartyMetadata extends Tag("getCounterpartyMetadata")
  object GetPublicAlias extends Tag("getPublicAlias")
  object PostPublicAlias extends Tag("postPublicAlias")
  object PutPublicAlias extends Tag("putPublicAlias")
  object DeletePublicAlias extends Tag("deletePublicAlias")
  object GetPrivateAlias extends Tag("getPrivateAlias")
  object PostPrivateAlias extends Tag("postPrivateAlias")
  object PutPrivateAlias extends Tag("putPrivateAlias")
  object DeletePrivateAlias extends Tag("deletePrivateAlias")
  object PostMoreInfo extends Tag("postMoreInfo")
  object PutMoreInfo extends Tag("putMoreInfo")
  object DeleteMoreInfo extends Tag("deleteMoreInfo")
  object PostURL extends Tag("postURL")
  object PutURL extends Tag("putURL")
  object DeleteURL extends Tag("deleteURL")
  object PostImageURL extends Tag("postImageURL")
  object PutImageURL extends Tag("putImageURL")
  object DeleteImageURL extends Tag("DeleteImageURL")
  object PostOpenCorporatesURL extends Tag("postOpenCorporatesURL")
  object PutOpenCorporatesURL extends Tag("putOpenCorporatesURL")
  object DeleteOpenCorporatesURL extends Tag("deleteOpenCorporatesURL")
  object PostCorporateLocation extends Tag("postCorporateLocation")
  object PutCorporateLocation extends Tag("putCorporateLocation")
  object DeleteCorporateLocation extends Tag("deleteCorporateLocation")
  object PostPhysicalLocation extends Tag("postPhysicalLocation")
  object PutPhysicalLocation extends Tag("putPhysicalLocation")
  object DeletePhysicalLocation extends Tag("deletePhysicalLocation")
  object GetTransactions extends Tag("getTransactions")
  object GetTransactionsWithParams extends Tag("getTransactionsWithParams")
  object GetTransaction extends Tag("getTransaction")
  object GetNarrative extends Tag("getNarrative")
  object PostNarrative extends Tag("postNarrative")
  object PutNarrative extends Tag("putNarrative")
  object UpdateAccountLabel extends Tag("updateAccountLabel")
  object DeleteNarrative extends Tag("deleteNarrative")
  object GetComments extends Tag("getComments")
  object PostComment extends Tag("postComment")
  object DeleteComment extends Tag("deleteComment")
  object GetTags extends Tag("getTags")
  object PostTag extends Tag("postTag")
  object DeleteTag extends Tag("deleteTag")
  object GetImages extends Tag("getImages")
  object PostImage extends Tag("postImage")
  object DeleteImage extends Tag("deleteImage")
  object GetWhere extends Tag("getWhere")
  object PostWhere extends Tag("postWhere")
  object PutWhere extends Tag("putWhere")
  object DeleteWhere extends Tag("deleteWhere")
  object GetTransactionAccount extends Tag("getTransactionAccount")
  object Payments extends Tag("payments")
  object MeataViewComment extends Tag("meataViewComment")
  object MeataViewTag extends Tag("meataViewTag")
  object MeataViewImage extends Tag("meataViewImage")
  object MeataViewWhere extends Tag("meataViewWhere")
  
  /********************* API test methods ********************/
  /********************* Setup through the kept versions ********************/
  // The v1.2.1 handlers for the account list, the views, the permissions, the other accounts and
  // the transactions are commented out (see docs/OLD_VERSION_ONLY_CODE.md), so these helpers read
  // their test data through v5.1.0, which serves the same paths with newer handlers. Only the
  // fields the scenarios use are read, because the newer handlers answer in newer shapes.
  case class IdJSON(id: String)
  private case class ViewIdJSON(id: String, is_public: Boolean)

  private def accountViewsViaKeptVersion(bankId: String, accountId: String, consumerAndToken: Option[(Consumer, Token)]): List[ViewIdJSON] = {
    val reply = makeGetRequest(v510Request / "banks" / bankId / "accounts" / accountId / "views" <@(consumerAndToken))
    reply.code should equal(200)
    (reply.body \ "views").children.map(v =>
      ViewIdJSON((v \ "id").extractAs[String], (v \ "is_public").extractOptAs[Boolean].getOrElse(false)))
  }

  // How many views a user holds on an account, read through v5.1.0 (served by v3.0.0
  // getPermissionForUserForBankAccount); the v1.2.1 handler for this path is commented out.
  private def userViewCountViaKeptVersion(bankId: String, accountId: String, providerId: String, consumerAndToken: Option[(Consumer, Token)]): Int = {
    val reply = makeGetRequest(v510Request / "banks" / bankId / "accounts" / accountId / "permissions" / defaultProvider / providerId <@(consumerAndToken))
    // A failed lookup must not read as zero views, or the "nothing changed" checks pass without testing anything.
    reply.code should equal(200)
    (reply.body \ "views").children.size
  }

  def randomCustomViewPermalink(bankId: String, account: AccountJSON) : String = {
    val possibleViewsPermalinks = accountViewsViaKeptVersion(bankId, account.id, user1)
      .filterNot(_.is_public==true)
      .filterNot(view=> isValidSystemViewId(view.id))
    val randomPosition = nextInt(possibleViewsPermalinks.size)
    possibleViewsPermalinks(randomPosition).id
  }

  //In default for each account, we create 6 views. But for this method, it only return the random view one, not others.
  //also see `@def createRandomView(bankId: BankId, accountId: AccountId)`. we prepare the metadataView_(SYSTEM_OWNER_VIEW_ID) there.
  //this  metadataView_(SYSTEM_OWNER_VIEW_ID) is used for some tests.
  def getTheRandomView(bankId: String, account: AccountJSON) : String = {
    val possibleViewsPermalinksWithoutOwner = accountViewsViaKeptVersion(bankId, account.id, user1)
      .filterNot(_.is_public==true)
      .filterNot(_.id.contains(SYSTEM_OWNER_VIEW_ID)) 
      .filterNot(_.id.contains(SYSTEM_AUDITOR_VIEW_ID))
      .filterNot(_.id.contains(SYSTEM_ACCOUNTANT_VIEW_ID))
      .filterNot(_.id.contains(SYSTEM_FIREHOSE_VIEW_ID))
      .filterNot(_.id.contains(SYSTEM_MANAGE_CUSTOM_VIEWS_VIEW_ID))
    val randomPosition = nextInt(possibleViewsPermalinksWithoutOwner.size)
    possibleViewsPermalinksWithoutOwner(randomPosition).id
  }

  def randomBank : String = {
    // getBanks of v5.0.0 and below is commented out, so the bank list comes from v5.1.0.
    val banksJson = makeGetRequest(v510Request / "banks").body.extractAs[code.api.v4_0_0.BanksJson400]
    val randomPosition = nextInt(banksJson.banks.size)
    val bank = banksJson.banks(randomPosition)
    bank.id
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def randomPublicAccount(bankId : String) : AccountJSON = {
    // val accountsJson = getPublicAccounts(bankId).body.extract[AccountsJSON].accounts
    // val randomPosition = nextInt(accountsJson.size)
    // accountsJson(randomPosition)
  // }

  def randomPrivateAccount(bankId : String) : AccountJSON = {
    val accountsJson = makeGetRequest(v510Request / "banks" / bankId / "accounts" / "private" <@(user1)).body.extractAs[AccountsJSON].accounts
    val randomPosition = nextInt(accountsJson.size)
    accountsJson(randomPosition)
  }

  def privateAccountThatsNot(bankId: String, accId : String) : AccountJSON = {
    val accountsJson = makeGetRequest(v510Request / "banks" / bankId / "accounts" / "private" <@(user1)).body.extractAs[AccountsJSON].accounts
    accountsJson.find(acc => acc.id != accId).getOrElse(fail(s"no private account that's not $accId"))
  }

  def randomAccountPermission(bankId : String, accountId : String) : PermissionJSON = {
    val persmissionsInfo = makeGetRequest(v510Request / "banks" / bankId / "accounts" / accountId / "permissions" <@(user1)).body.extractAs[PermissionsJSON]
    val randomPermission = nextInt(persmissionsInfo.permissions.size)
    persmissionsInfo.permissions(randomPermission)
  }

  def randomCounterparty(bankId : String, accountId : String, viewId : String): IdJSON = {
    val reply = makeGetRequest(v510Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" <@(user1))
    val otherAccounts = (reply.body \ "other_accounts").children.map(o => IdJSON((o \ "id").extractAs[String]))
    otherAccounts(nextInt(otherAccounts.size))
  }

  def randomLocation : LocationPlainJSON = {
    def sign = {
      val b = nextBoolean()
      if(b) 1
      else -1
    }
    val longitude : Double = nextInt(180)*sign*nextDouble()
    val latitude : Double = nextInt(90)*sign*nextDouble()
    JSONFactory.createLocationPlainJSON(latitude, longitude)
  }

  def randomTransaction(bankId : String, accountId : String, viewId: String) : IdJSON = {
    val reply = makeGetRequest(v510Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" <@(user1))
    val transactionsJson = (reply.body \ "transactions").children.map(o => IdJSON((o \ "id").extractAs[String]))
    val randomPosition = nextInt(transactionsJson.size)
    transactionsJson(randomPosition)
  }

  def randomCustomViewsIdsToGrant(bankId : String, accountId : String) : List[String]= {
    //get the view ids of the available views on the bank accounts
    val viewsIds = accountViewsViaKeptVersion(bankId, accountId, user1)
      .filterNot(_.is_public)
      .map(_.id)
    //choose randomly some view ids to grant
    val (viewsIdsToGrant, _) = viewsIds.splitAt(nextInt(viewsIds.size) + 1)
    viewsIdsToGrant.distinct//there maybe two `owner` views here, no sense to use it this way in v121
  }

  def randomView(isPublic: Boolean, alias: String) : CreateViewJsonV121 = {
    CreateViewJsonV121(
      name = "_"+randomString(3),//Now, all created views should start with `_`.
      description = randomString(3),
      is_public = isPublic,
      which_alias_to_use=alias,
      hide_metadata_if_alias_used = false,
      allowed_actions = viewFields
    )
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getAPIInfo : APIResponse = {
    // val request = v1_2_1Request / "root"
    // makeGetRequest(request)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getBanksInfo : APIResponse  = {
    // val request = v1_2_1Request / "banks"
    // makeGetRequest(request)
  // }

  def getBankInfo(bankId : String) : APIResponse  = {
    val request = v1_2_1Request / "banks" / bankId
    makeGetRequest(request)
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getPublicAccounts(bankId : String) : APIResponse= {
    // val request = v1_2_1Request / "banks" / bankId / "accounts" / "public"
    // makeGetRequest(request)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getPrivateAccounts(bankId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    // val request = v1_2_1Request / "banks" / bankId / "accounts" / "private" <@(consumerAndToken)
    // makeGetRequest(request)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getBankAccountsForAllBanks(consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    // val request = v1_2_1Request / "accounts" <@(consumerAndToken)
    // makeGetRequest(request)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getPublicAccountsForAllBanks() : APIResponse= {
    // val request = v1_2_1Request / "accounts" / "public"
    // makeGetRequest(request)
  // }

  def getPrivateAccountsForAllBanks(consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v1_2_1Request / "accounts" / "private" <@(consumerAndToken)
    makeGetRequest(request)
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getBankAccounts(bankId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    // val request = v1_2_1Request / "banks" / bankId / "accounts" <@(consumerAndToken)
    // makeGetRequest(request)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getPublicBankAccountDetails(bankId : String, accountId : String, viewId : String) : APIResponse = {
    // val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "account"
    // makeGetRequest(request)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // //get one bank account
  // def getPrivateBankAccountDetails(bankId : String, accountId : String, viewId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    // val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "account" <@(consumerAndToken)
    // makeGetRequest(request)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getAccountViews(bankId : String, accountId : String, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    // val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / "views" <@(consumerAndToken)
    // makeGetRequest(request)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def postView(bankId: String, accountId: String, view: CreateViewJsonV121, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    // val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / "views").POST <@(consumerAndToken)
    // makePostRequest(request, write(view))
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def putView(bankId: String, accountId: String, viewId : String, view: UpdateViewJsonV121, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    // val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / "views" / viewId).PUT <@(consumerAndToken)
    // makePutRequest(request, write(view))
  // }

  def deleteView(bankId: String, accountId: String, viewId: String, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / "views" / viewId).DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getAccountPermissions(bankId : String, accountId : String, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    // val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / "permissions" <@(consumerAndToken)
    // makeGetRequest(request)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getUserAccountPermission(bankId : String, accountId : String, providerId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    // val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / "permissions" / defaultProvider / providerId <@(consumerAndToken)
    // makeGetRequest(request)
  // }

  def grantUserAccessToView(bankId : String, accountId : String, providerId : String, viewId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse= {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / "permissions"/ defaultProvider / providerId / "views" / viewId).POST <@(consumerAndToken)
    makePostRequest(request, "")
  }

  def grantUserAccessToViews(bankId : String, accountId : String, providerId : String, viewIds : List[String], consumerAndToken: Option[(Consumer, Token)]) : APIResponse= {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / "permissions"/ defaultProvider / providerId / "views").POST <@(consumerAndToken)
    val viewsJson = ViewIdsJson(viewIds)
    makePostRequest(request, write(viewsJson))
  }

  def revokeUserAccessToView(bankId : String, accountId : String, providerId : String, viewId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse= {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / "permissions"/ defaultProvider / providerId / "views" / viewId).DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def revokeUserAccessToAllViews(bankId : String, accountId : String, providerId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse= {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / "permissions"/ defaultProvider / providerId / "views").DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getTheCounterparties(bankId : String, accountId : String, viewId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    // val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" <@(consumerAndToken)
    // makeGetRequest(request)
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def getTheCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    // val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId <@(consumerAndToken)
    // makeGetRequest(request)
  // }

  def getMetadataOfOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" <@(consumerAndToken)
    makeGetRequest(request)
  }

  def getThePublicAliasForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "public_alias" <@(consumerAndToken)
    makeGetRequest(request)
  }

  def postAPublicAliasForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, alias : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "public_alias").POST <@(consumerAndToken)
    val aliasJson = AliasJSON(alias)
    makePostRequest(request, write(aliasJson))
  }

  def updateThePublicAliasForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, alias : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "public_alias").PUT <@(consumerAndToken)
    val aliasJson = AliasJSON(alias)
    makePutRequest(request, write(aliasJson))
  }

  def deleteThePublicAliasForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "public_alias").DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getThePrivateAliasForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "private_alias" <@(consumerAndToken)
    makeGetRequest(request)
  }

  def postAPrivateAliasForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, alias : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "private_alias").POST <@(consumerAndToken)
    val aliasJson = AliasJSON(alias)
    makePostRequest(request, write(aliasJson))
  }

  def updateThePrivateAliasForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, alias : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "private_alias").PUT <@(consumerAndToken)
    val aliasJson = AliasJSON(alias)
    makePutRequest(request, write(aliasJson))
  }

  def deleteThePrivateAliasForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "private_alias").DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getMoreInfoForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : String = {
    getMetadataOfOneCounterparty(bankId,accountId,viewId,otherBankAccountId,consumerAndToken).body.extractAs[OtherAccountMetadataJSON].more_info
  }

  def postMoreInfoForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, moreInfo : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "more_info").POST <@(consumerAndToken)
    val moreInfoJson = MoreInfoJSON(moreInfo)
    makePostRequest(request, write(moreInfoJson))
  }

  def updateMoreInfoForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, moreInfo : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" /"more_info").PUT <@(consumerAndToken)
    val moreInfoJson = MoreInfoJSON(moreInfo)
    makePutRequest(request, write(moreInfoJson))
  }

  def deleteMoreInfoForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" /"more_info").DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getUrlForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : String = {
    getMetadataOfOneCounterparty(bankId,accountId, viewId,otherBankAccountId,consumerAndToken).body.extractAs[OtherAccountMetadataJSON].URL
  }

  def postUrlForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, url : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" /"url").POST <@(consumerAndToken)
    val urlJson = UrlJSON(url)
    makePostRequest(request, write(urlJson))
  }

  def updateUrlForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, url : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" /"url").PUT <@(consumerAndToken)
    val urlJson = UrlJSON(url)
    makePutRequest(request, write(urlJson))
  }

  def deleteUrlForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "url").DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getImageUrlForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : String = {
    getMetadataOfOneCounterparty(bankId,accountId, viewId,otherBankAccountId,consumerAndToken).body.extractAs[OtherAccountMetadataJSON].image_URL
  }

  def postImageUrlForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, imageUrl : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "image_url").POST <@(consumerAndToken)
    val imageUrlJson = ImageUrlJSON(imageUrl)
    makePostRequest(request, write(imageUrlJson))
  }

  def updateImageUrlForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, imageUrl : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "image_url").PUT <@(consumerAndToken)
    val imageUrlJson = ImageUrlJSON(imageUrl)
    makePutRequest(request, write(imageUrlJson))
  }

  def deleteImageUrlForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "image_url").DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getOpenCorporatesUrlForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : String = {
    getMetadataOfOneCounterparty(bankId,accountId, viewId,otherBankAccountId, consumerAndToken).body.extractAs[OtherAccountMetadataJSON].open_corporates_URL
  }

  def postOpenCorporatesUrlForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, openCorporateUrl : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "open_corporates_url").POST <@(consumerAndToken)
    val openCorporateUrlJson = OpenCorporateUrlJSON(openCorporateUrl)
    makePostRequest(request, write(openCorporateUrlJson))
  }

  def updateOpenCorporatesUrlForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, openCorporateUrl : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "open_corporates_url").PUT <@(consumerAndToken)
    val openCorporateUrlJson = OpenCorporateUrlJSON(openCorporateUrl)
    makePutRequest(request, write(openCorporateUrlJson))
  }

  def deleteOpenCorporatesUrlForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "open_corporates_url").DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getCorporateLocationForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : LocationJSONV121 = {
    getMetadataOfOneCounterparty(bankId,accountId, viewId,otherBankAccountId, consumerAndToken).body.extractAs[OtherAccountMetadataJSON].corporate_location
  }

  def postCorporateLocationForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, corporateLocation : LocationPlainJSON, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "corporate_location").POST <@(consumerAndToken)
    val corpLocationJson = CorporateLocationJSON(corporateLocation)
    makePostRequest(request, write(corpLocationJson))
  }

  def updateCorporateLocationForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, corporateLocation : LocationPlainJSON, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "corporate_location").PUT <@(consumerAndToken)
    val corpLocationJson = CorporateLocationJSON(corporateLocation)
    makePutRequest(request, write(corpLocationJson))
  }

  def deleteCorporateLocationForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "corporate_location").DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getPhysicalLocationForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : LocationJSONV121 = {
    getMetadataOfOneCounterparty(bankId,accountId, viewId,otherBankAccountId, consumerAndToken).body.extractAs[OtherAccountMetadataJSON].physical_location
  }

  def postPhysicalLocationForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, physicalLocation : LocationPlainJSON, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "physical_location").POST <@(consumerAndToken)
    val physLocationJson = PhysicalLocationJSON(physicalLocation)
    makePostRequest(request, write(physLocationJson))
  }

  def updatePhysicalLocationForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, physicalLocation : LocationPlainJSON, consumerAndToken: Option[(Consumer, Token)])  : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "physical_location").PUT <@(consumerAndToken)
    val physLocationJson = PhysicalLocationJSON(physicalLocation)
    makePutRequest(request, write(physLocationJson))
  }

  def deletePhysicalLocationForOneCounterparty(bankId : String, accountId : String, viewId : String, otherBankAccountId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "other_accounts" / otherBankAccountId / "metadata" / "physical_location").DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getTransactions(bankId : String, accountId : String, viewId : String, consumerAndToken: Option[(Consumer, Token)], params: List[(String, String)] = Nil): APIResponse = {
    // Only the payment scenario uses this; the v1.2.1 handler is commented out, so it reads through v5.1.0.
    val request = v510Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" <@(consumerAndToken)
    makeGetRequest(request, params)
  }

  def getTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    // Only the payment scenario uses this; the v1.2.1 handler is commented out, so it reads through v5.1.0.
    val request = v510Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "transaction" <@(consumerAndToken)
    makeGetRequest(request)
  }

  def postTransaction(bankId: String, accountId: String, viewId: String, paymentJson: MakePaymentJson, consumerAndToken: Option[(Consumer, Token)]): APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions").POST <@(consumerAndToken)
    makePostRequest(request, compactRender(Extraction.decompose(paymentJson)))
  }

  def getNarrativeForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "narrative" <@(consumerAndToken)
    makeGetRequest(request)
  }

  def postNarrativeForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, narrative: String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "narrative").POST <@(consumerAndToken)
    val narrativeJson = TransactionNarrativeJSON(narrative)
    makePostRequest(request, write(narrativeJson))
  }

  def updateNarrativeForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, narrative: String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "narrative").PUT <@(consumerAndToken)
    val narrativeJson = TransactionNarrativeJSON(narrative)
    makePutRequest(request, write(narrativeJson))
  }
  
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: only code that OBP versions below v5.1.0 reach used this. See docs/OLD_VERSION_ONLY_CODE.md.
  // def updateAccountLabel(bankId : String, accountId : String, label: String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    // val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId).POST <@(consumerAndToken)
    // val json = SwaggerDefinitionsJSON.updateAccountJSON.copy(label = label)
    // makePostRequest(request, write(json))
  // }

  def deleteNarrativeForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "narrative").DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getCommentsForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "comments" <@(consumerAndToken)
    makeGetRequest(request)
  }

  def postCommentForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, comment: PostTransactionCommentJSON, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "comments").POST <@(consumerAndToken)
    makePostRequest(request, write(comment))
  }

  def deleteCommentForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, commentId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "comments" / commentId).DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getTagsForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "tags" <@(consumerAndToken)
    makeGetRequest(request)
  }

  def postTagForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, tag: PostTransactionTagJSON, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "tags").POST <@(consumerAndToken)
    makePostRequest(request, write(tag))
  }

  def deleteTagForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, tagId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "tags" / tagId).DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getImagesForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "images" <@(consumerAndToken)
    makeGetRequest(request)
  }

  def postImageForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, image: PostTransactionImageJSON, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "images").POST <@(consumerAndToken)
    makePostRequest(request, write(image))
  }

  def deleteImageForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, imageId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "images" / imageId).DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getWhereForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "where" <@(consumerAndToken)
    makeGetRequest(request)
  }

  def postWhereForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, where : LocationPlainJSON, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "where").POST <@(consumerAndToken)
    val whereJson = PostTransactionWhereJSON(where)
    makePostRequest(request, write(whereJson))
  }

  def updateWhereForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, where : LocationPlainJSON, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "where").PUT <@(consumerAndToken)
    val whereJson = PostTransactionWhereJSON(where)
    makePutRequest(request, write(whereJson))
  }

  def deleteWhereForOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = (v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "metadata" / "where").DELETE <@(consumerAndToken)
    makeDeleteRequest(request)
  }

  def getTheCounterpartyOfOneTransaction(bankId : String, accountId : String, viewId : String, transactionId : String, consumerAndToken: Option[(Consumer, Token)]) : APIResponse = {
    val request = v1_2_1Request / "banks" / bankId / "accounts" / accountId / viewId / "transactions" / transactionId / "other_account" <@(consumerAndToken)
    makeGetRequest(request)
  }

  Feature("we can make payments") {

    def transactionCount(accounts: BankAccount*) : Int = {
      accounts.foldLeft(0)((accumulator, account) => {
        //TODO: might be nice to avoid direct use of the connector, but if we use an api call we need to do
        //it with the correct account owners, and be sure that we don't even run into pagination problems
        accumulator + Connector.connector.vend.getTransactionsLegacy(account.bankId, account.accountId, None).map(_._1).openOrThrowException(attemptedToOpenAnEmptyBox).size
      })
    }



    /*

    TODO check we have equivelent tests in Create Transaction Request tests

    if (APIUtil.getPropsAsBoolValue("payments_enabled", false) == false) {
      ignore("we make a payment", Payments) {}
    } else {
      Scenario("we make a payment", Payments) {
        val testBank = createPaymentTestBank()
        val bankId = testBank.bankId
        val accountId1 = AccountId("__acc1")
        val accountId2 = AccountId("__acc2")
        createAccountAndOwnerView(Some(resourceUser1), bankId, accountId1, "EUR")
        createAccountAndOwnerView(Some(resourceUser1), bankId, accountId2, "EUR")

        def getFromAccount: BankAccount = {
          BankAccount(bankId, accountId1).getOrElse(fail("couldn't get from account"))
        }

        def getToAccount: BankAccount = {
          BankAccount(bankId, accountId2).getOrElse(fail("couldn't get to account"))
        }

        val fromAccount = getFromAccount
        val toAccount = getToAccount

        val totalTransactionsBefore = transactionCount(fromAccount, toAccount)

        val beforeFromBalance = fromAccount.balance
        val beforeToBalance = toAccount.balance

        val amt = BigDecimal("12.50")

        val payJson = MakePaymentJson(toAccount.bankId.value, toAccount.accountId.value, amt.toString)

        val postResult = postTransaction(fromAccount.bankId.value, fromAccount.accountId.value, view, payJson, user1)

        val transId: String = (postResult.body \ "transaction_id") match {
          case JString(i) => i
          case _ => ""
        }
        transId should not equal ("")

        val reply = getTransaction(
          fromAccount.bankId.value, fromAccount.accountId.value, view, transId, user1)

        Then("we should get a 200 ok code")
        reply.code should equal(200)
        // The transaction is read through v5.1.0 (v3.1.0 getTransactionByIdForBankAccount), whose
        // answer keeps details.value and details.new_balance but differs elsewhere.
        val transJson = reply.body

        val fromAccountTransAmt = (transJson \ "details" \ "value" \ "amount").extract[String]
        //the from account transaction should have a negative value
        //since money left the account
        And("the json we receive back should have a transaction amount equal to the amount specified to pay")
        fromAccountTransAmt should equal((-amt).toString)

        val expectedNewFromBalance = beforeFromBalance - amt
        And("the account sending the payment should have a new_balance amount equal to the previous balance minus the amount paid")
        (transJson \ "details" \ "new_balance" \ "amount").extract[String] should equal(expectedNewFromBalance.toString)
        getFromAccount.balance should equal(expectedNewFromBalance)
        val toAccountTransactionsReq = getTransactions(toAccount.bankId.value, toAccount.accountId.value, view, user1)
        toAccountTransactionsReq.code should equal(200)
        val newestToAccountTransaction = (toAccountTransactionsReq.body \ "transactions").children.head

        //here amt should be positive (unlike in the transaction in the "from" account")
        And("the newest transaction for the account receiving the payment should have the proper amount")
        (newestToAccountTransaction \ "details" \ "value" \ "amount").extract[String] should equal(amt.toString)

        And("the account receiving the payment should have the proper balance")
        val expectedNewToBalance = beforeToBalance + amt
        (newestToAccountTransaction \ "details" \ "new_balance" \ "amount").extract[String] should equal(expectedNewToBalance.toString)
        getToAccount.balance should equal(expectedNewToBalance)

        And("there should now be 2 new transactions in the database (one for the sender, one for the receiver")
        transactionCount(fromAccount, toAccount) should equal(totalTransactionsBefore + 2)
      }
    }

    Scenario("we can't make a payment without access to the owner view", Payments) {
      val testBank = createPaymentTestBank()
      val bankId = testBank.bankId

      val accountId1 = AccountId("__acc1")
      val accountId2 = AccountId("__acc2")
      createAccountAndOwnerView(Some(resourceUser1), bankId, accountId1, "EUR")
      createAccountAndOwnerView(Some(resourceUser1), bankId, accountId2, "EUR")

      def getFromAccount : BankAccount = {
        BankAccount(bankId, accountId1).getOrElse(fail("couldn't get from account"))
      }

      def getToAccount : BankAccount = {
        BankAccount(bankId, accountId2).getOrElse(fail("couldn't get to account"))
      }

      val fromAccount = getFromAccount
      val toAccount = getToAccount

      val totalTransactionsBefore = transactionCount(fromAccount, toAccount)

      val beforeFromBalance = fromAccount.balance
      val beforeToBalance = toAccount.balance

      val amt = BigDecimal("12.33")

      val payJson = MakePaymentJson(toAccount.bankId.value, toAccount.accountId.value, amt.toString)
      val postResult = postTransaction(fromAccount.bankId.value, fromAccount.accountId.value, view, payJson, user2)

      Then("we should get a 400")
      postResult.code should equal(400)

      And("the number of transactions for each account should remain unchanged")
      totalTransactionsBefore should equal(transactionCount(fromAccount, toAccount))

      And("the balances of each account should remain unchanged")
      beforeFromBalance should equal(getFromAccount.balance)
      beforeToBalance should equal(getToAccount.balance)
    }

    Scenario("we can't make a payment without an oauth user", Payments) {
      val testBank = createPaymentTestBank()
      val bankId = testBank.bankId
      val accountId1 = AccountId("__acc1")
      val accountId2 = AccountId("__acc2")
      createAccountAndOwnerView(Some(resourceUser1), bankId, accountId1, "EUR")
      createAccountAndOwnerView(Some(resourceUser1), bankId, accountId2, "EUR")

      def getFromAccount : BankAccount = {
        BankAccount(bankId, accountId1).getOrElse(fail("couldn't get from account"))
      }

      def getToAccount : BankAccount = {
        BankAccount(bankId, accountId2).getOrElse(fail("couldn't get to account"))
      }

      val fromAccount = getFromAccount
      val toAccount = getToAccount

      val totalTransactionsBefore = transactionCount(fromAccount, toAccount)

      val beforeFromBalance = fromAccount.balance
      val beforeToBalance = toAccount.balance

      val amt = BigDecimal("12.33")

      val payJson = MakePaymentJson(toAccount.bankId.value, toAccount.accountId.value, amt.toString)
      val postResult = postTransaction(fromAccount.bankId.value, fromAccount.accountId.value, view, payJson, None)

      Then("we should get a 400")
      postResult.code should equal(400)

      And("the number of transactions for each account should remain unchanged")
      totalTransactionsBefore should equal(transactionCount(fromAccount, toAccount))

      And("the balances of each account should remain unchanged")
      beforeFromBalance should equal(getFromAccount.balance)
      beforeToBalance should equal(getToAccount.balance)
    }

    Scenario("we can't make a payment of zero units of currency", Payments) {
      When("we try to make a payment with amount = 0")

      val testBank = createPaymentTestBank()
      val bankId = testBank.bankId
      val accountId1 = AccountId("__acc1")
      val accountId2 = AccountId("__acc2")
      createAccountAndOwnerView(Some(resourceUser1), bankId, accountId1, "EUR")
      createAccountAndOwnerView(Some(resourceUser1), bankId, accountId2, "EUR")

      def getFromAccount : BankAccount = {
        BankAccount(bankId, accountId1).getOrElse(fail("couldn't get from account"))
      }

      def getToAccount : BankAccount = {
        BankAccount(bankId, accountId2).getOrElse(fail("couldn't get to account"))
      }

      val fromAccount = getFromAccount
      val toAccount = getToAccount

      val totalTransactionsBefore = transactionCount(fromAccount, toAccount)

      val beforeFromBalance = fromAccount.balance
      val beforeToBalance = toAccount.balance

      val amt = BigDecimal("0")

      val payJson = MakePaymentJson(toAccount.bankId.value, toAccount.accountId.value, amt.toString)
      val postResult = postTransaction(fromAccount.bankId.value, fromAccount.accountId.value, view, payJson, user1)

      Then("we should get a 400")
      postResult.code should equal(400)

      And("the number of transactions for each account should remain unchanged")
      totalTransactionsBefore should equal(transactionCount(fromAccount, toAccount))

      And("the balances of each account should remain unchanged")
      beforeFromBalance should equal(getFromAccount.balance)
      beforeToBalance should equal(getToAccount.balance)
    }

    Scenario("we can't make a payment with a negative amount of money", Payments) {

      val testBank = createPaymentTestBank()
      val bankId = testBank.bankId
      val accountId1 = AccountId("__acc1")
      val accountId2 = AccountId("__acc2")
      val acc1 = createAccountAndOwnerView(Some(resourceUser1), bankId, accountId1, "EUR")
      val acc2  = createAccountAndOwnerView(Some(resourceUser1), bankId, accountId2, "EUR")

      When("we try to make a payment with amount < 0")

      def getFromAccount : BankAccount = {
        BankAccount(bankId, accountId1).getOrElse(fail("couldn't get from account"))
      }

      def getToAccount : BankAccount = {
        BankAccount(bankId, accountId2).getOrElse(fail("couldn't get to account"))
      }

      val fromAccount = getFromAccount
      val toAccount = getToAccount

      val totalTransactionsBefore = transactionCount(fromAccount, toAccount)

      val beforeFromBalance = fromAccount.balance
      val beforeToBalance = toAccount.balance

      val amt = BigDecimal("-20.30")

      val payJson = MakePaymentJson(toAccount.bankId.value, toAccount.accountId.value, amt.toString)
      val postResult = postTransaction(fromAccount.bankId.value, fromAccount.accountId.value, view, payJson, user1)

      Then("we should get a 400")
      postResult.code should equal(400)

      And("the number of transactions for each account should remain unchanged")
      totalTransactionsBefore should equal(transactionCount(fromAccount, toAccount))

      And("the balances of each account should remain unchanged")
      beforeFromBalance should equal(getFromAccount.balance)
      beforeToBalance should equal(getToAccount.balance)
    }

    Scenario("we can't make a payment to an account that doesn't exist", Payments) {

      val testBank = createPaymentTestBank()
      val bankId = testBank.bankId
      val accountId1 = AccountId("__acc1")
      val acc1 = createAccountAndOwnerView(Some(resourceUser1), bankId, accountId1, "EUR")

      When("we try to make a payment to an account that doesn't exist")

      def getFromAccount : BankAccount = {
        BankAccount(bankId, accountId1).getOrElse(fail("couldn't get from account"))
      }

      val fromAccount = getFromAccount

      val totalTransactionsBefore = transactionCount(fromAccount)

      val beforeFromBalance = fromAccount.balance

      val amt = BigDecimal("17.30")

      val payJson = MakePaymentJson(bankId.value, "ACCOUNTTHATDOESNOTEXIST232321321", amt.toString)
      val postResult = postTransaction(fromAccount.bankId.value, fromAccount.accountId.value, view, payJson, user1)

      Then("we should get a 400")
      postResult.code should equal(400)

      And("the number of transactions for the sender's account should remain unchanged")
      totalTransactionsBefore should equal(transactionCount(fromAccount))

      And("the balance of the sender's account should remain unchanged")
      beforeFromBalance should equal(getFromAccount.balance)
    }

    Scenario("we can't make a payment between accounts with different currencies", Payments) {
      When("we try to make a payment to an account that has a different currency")
      val testBank = createPaymentTestBank()
      val bankId = testBank.bankId
      val accountId1 = AccountId("__acc1")
      val accountId2 = AccountId("__acc2")
      createAccountAndOwnerView(Some(resourceUser1), bankId, accountId1, "EUR")
      createAccountAndOwnerView(Some(resourceUser1), bankId, accountId2, "GBP")

      def getFromAccount : BankAccount = {
        BankAccount(bankId, accountId1).getOrElse(fail("couldn't get from account"))
      }

      def getToAccount : BankAccount = {
        BankAccount(bankId, accountId2).getOrElse(fail("couldn't get to account"))
      }

      val fromAccount = getFromAccount
      val toAccount = getToAccount

      val totalTransactionsBefore = transactionCount(fromAccount, toAccount)

      val beforeFromBalance = fromAccount.balance
      val beforeToBalance = toAccount.balance

      val amt = BigDecimal("4.95")

      val payJson = MakePaymentJson(toAccount.bankId.value, toAccount.accountId.value, amt.toString)
      val postResult = postTransaction(fromAccount.bankId.value, fromAccount.accountId.value, view, payJson, user1)

      Then("we should get a 400")
      postResult.code should equal(400)

      And("the number of transactions for each account should remain unchanged")
      totalTransactionsBefore should equal(transactionCount(fromAccount, toAccount))

      And("the balances of each account should remain unchanged")
      beforeFromBalance should equal(getFromAccount.balance)
      beforeToBalance should equal(getToAccount.balance)
    }
      */
  }





/************************ the tests ************************/
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("base line URL works"){
    // Scenario("we get the api information", API1_2_1, APIInfo){
      // Given("We will not use an access token")
      // When("the request is sent")
      // val reply = getAPIInfo
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val apiInfo = reply.body.extract[APIInfoJSON]
      // apiInfo.version should equal ("v1.2.1")
// /*      apiInfo.git_commit.nonEmpty should equal (true)*/
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Information about the hosted banks"){
    // Scenario("we get the hosted banks information", API1_2_1, GetHostedBanks){
      // Given("We will not use an access token")
      // When("the request is sent")
      // val reply = getBanksInfo
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val banksInfo = reply.body.extract[BanksJSON]
      // banksInfo.banks.foreach(b => {
        // b.id.nonEmpty should equal (true)
      // })
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Information about one hosted bank"){
    // Scenario("we get the hosted bank information", API1_2_1, GetHostedBank){
      // Given("We will not use an access token")
      // When("the request is sent")
      // val reply = getBankInfo(randomBank)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val bankInfo = reply.body.extract[BankJSON]
      // bankInfo.id.nonEmpty should equal (true)
    // }

    // Scenario("we don't get the hosted bank information", API1_2_1, GetHostedBank){
      // Given("We will not use an access token and request a random bankId")
      // When("the request is sent")
      // val reply = getBankInfo(randomString(10))
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }

  def assertViewExistsWithCondition(accJson: AccountsJSON, cond: ViewJSONV121 => Boolean): Unit = {
    val exists = accJson.accounts.exists(acc => acc.views_available.exists(cond))
    exists should equal(true)
  }

  def assertAllAccountsHaveAViewWithCondition(accJson: AccountsJSON, cond: ViewJSONV121 => Boolean): Unit = {
    val forAll = accJson.accounts.forall(acc => acc.views_available.exists(cond))
    forAll should equal(true)
  }

  def assertAccountsFromOneBank(accJson : AccountsJSON) : Unit = {
    accJson.accounts.size should be > 0
    val theBankId = accJson.accounts.head.bank_id
    theBankId should not equal("")

    accJson.accounts.foreach(acc => acc.bank_id should equal(theBankId))
  }

  def assertAtLeastOneAccountHasAllViewsWithCondition(accJson: AccountsJSON, cond: ViewJSONV121 => Boolean): Unit = {
    val exists = accJson.accounts.exists(acc => {
      acc.views_available.forall(cond)
    })

    exists should equal(true)
  }

  def assertAccountsFromMoreThanOneBank(accJson: AccountsJSON) : Unit = {
    accJson.accounts.size should be > 0
    val firstBankId = accJson.accounts.head.bank_id

    val differentBankExists = accJson.accounts.exists(acc => acc.bank_id != firstBankId)
    differentBankExists should be (true)
  }

  def assertNoDuplicateAccounts(accJson : AccountsJSON) : Unit = {
    //bankId : String, accountId: String
    type AccountIdentifier = (String, String)
    //unique accounts have unique bankId + accountId
    val accountIdentifiers : Set[AccountIdentifier] = {
      accJson.accounts.map(acc => (acc.bank_id, acc.id)).toSet
    }
    //if they are all unique, the set will contain the same number of elements as the list
    accJson.accounts.size should equal(accountIdentifiers.size)
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Information about all the bank accounts for all banks"){
// //    Scenario("we get only the public bank accounts", API1_2, GetBankAccountsForAllBanks) {
// //      accountTestsSpecificDBSetup()
// //      Given("We will not use an access token")
// //      When("the request is sent")
// //      val reply = getBankAccountsForAllBanks(None)
// //      Then("we should get a 200 ok code")
// //      reply.code should equal (200)
// //      val publicAccountsInfo = reply.body.extract[AccountsJSON]
// //      And("some fields should not be empty")
// //      publicAccountsInfo.accounts.foreach(a => {
// //        a.id.nonEmpty should equal (true)
// //        a.views_available.nonEmpty should equal (true)
// //        a.views_available.foreach(
// //          //check that all the views are public
// //          v => v.is_public should equal (true)
// //        )
// //      })
// //
// //      And("There are accounts from more than one bank")
// //      assertAccountsFromMoreThanOneBank(publicAccountsInfo)
// //
// //      And("There are no duplicate accounts")
// //      assertNoDuplicateAccounts(publicAccountsInfo)
// //    }
    // Scenario("we get the bank accounts the user has access to", API1_2_1, GetBankAccountsForAllBanks){
      // accountTestsSpecificDBSetup()
      // Given("We will use an access token")
      // When("the request is sent")
      // val reply = getBankAccountsForAllBanks(user1)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val accountsInfo = reply.body.extract[AccountsJSON]
      // And("some fields should not be empty")
      // accountsInfo.accounts.foreach(a => {
        // a.id.nonEmpty should equal (true)
        // a.views_available.nonEmpty should equal (true)
      // })

      // //test that this call is a combination of accounts with more than public access, and accounts with public access
// //      And("Some accounts should have only public views")
// //      assertAtLeastOneAccountHasAllViewsWithCondition(accountsInfo, _.is_public)
      // And("Some accounts should have only private views")
      // assertAtLeastOneAccountHasAllViewsWithCondition(accountsInfo, !_.is_public)

      // And("There are accounts from more than one bank")
      // assertAccountsFromMoreThanOneBank(accountsInfo)

      // And("There are no duplicate accounts")
      // assertNoDuplicateAccounts(accountsInfo)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Information about the public bank accounts for all banks"){
    // Scenario("we get the public bank accounts", API1_2_1, GetPublicBankAccountsForAllBanks){
      // accountTestsSpecificDBSetup()
      // Given("We will not use an access token")
      // When("the request is sent")
      // val reply = getPublicAccountsForAllBanks()
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val publicAccountsInfo = reply.body.extract[AccountsJSON]
      // And("some fields should not be empty")
      // publicAccountsInfo.accounts.foreach(a => {
        // a.id.nonEmpty should equal (true)
        // a.views_available.nonEmpty should equal (true)
        // a.views_available.foreach(
          // //check that all the views are public
          // v => v.is_public should equal (true)
        // )
      // })

      // And("There are accounts from more than one bank")
      // assertAccountsFromMoreThanOneBank(publicAccountsInfo)

      // And("There are no duplicate accounts")
      // assertNoDuplicateAccounts(publicAccountsInfo)
    // }
  // }

  Feature("Information about the private bank accounts for all banks"){
    Scenario("we get the private bank accounts", API1_2_1, GetPrivateBankAccountsForAllBanks){
      accountTestsSpecificDBSetup()
      Given("We will use an access token")
      When("the request is sent")
      val reply = getPrivateAccountsForAllBanks(user1)
      Then("we should get a 200 ok code")
      reply.code should equal (200)
      And("some fields should not be empty")
      val privateAccountsInfo = reply.body.extractAs[AccountsJSON]
      privateAccountsInfo.accounts.foreach(a => {
        a.id.nonEmpty should equal (true)
        a.views_available.nonEmpty should equal (true)
      })

      And("All accounts should have at least one private view")
      assertAllAccountsHaveAViewWithCondition(privateAccountsInfo, !_.is_public)

      And("There are accounts from more than one bank")
      assertAccountsFromMoreThanOneBank(privateAccountsInfo)

      And("There are no duplicate accounts")
      assertNoDuplicateAccounts(privateAccountsInfo)
    }
    Scenario("we don't get the private bank accounts", API1_2_1, GetPrivateBankAccountsForAllBanks){
      accountTestsSpecificDBSetup()
      Given("We will not use an access token")
      When("the request is sent")
      val reply = getPrivateAccountsForAllBanks(None)
      Then("we should get a 401 code")
      reply.code should equal (401)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Information about all the bank accounts for a single bank"){
// //    Scenario("we get only the public bank accounts", API1_2, GetBankAccounts) {
// //      accountTestsSpecificDBSetup()
// //      Given("We will not use an access token")
// //      When("the request is sent")
// //      val reply = getBankAccounts(randomBank, None)
// //      Then("we should get a 200 ok code")
// //      reply.code should equal (200)
// //      val publicAccountsInfo = reply.body.extract[AccountsJSON]
// //      And("some fields should not be empty")
// //      publicAccountsInfo.accounts.foreach(a => {
// //        a.id.nonEmpty should equal (true)
// //        a.views_available.nonEmpty should equal (true)
// //        a.views_available.foreach(
// //          //check that all the views are public
// //          v => v.is_public should equal (true)
// //        )
// //      })
// //
// //      And("The accounts are only from one bank")
// //      assertAccountsFromOneBank(publicAccountsInfo)
// //
// //      And("There are no duplicate accounts")
// //      assertNoDuplicateAccounts(publicAccountsInfo)
// //    }
    // Scenario("we get the bank accounts the user have access to", API1_2_1, GetBankAccounts){
      // accountTestsSpecificDBSetup()
      // Given("We will use an access token")
      // When("the request is sent")
      // val reply = getBankAccounts(randomBank, user1)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val accountsInfo = reply.body.extract[AccountsJSON]
      // And("some fields should not be empty")
      // accountsInfo.accounts.foreach(a => {
        // a.id.nonEmpty should equal (true)
        // a.views_available.nonEmpty should equal (true)
      // })

      // //test that this call is a combination of accounts with more than public access, and accounts with public access
      // And("Some accounts should have only public views")

// //      assertAtLeastOneAccountHasAllViewsWithCondition(accountsInfo, _.is_public)
// //      And("Some accounts should have only private views")
      // assertAtLeastOneAccountHasAllViewsWithCondition(accountsInfo, !_.is_public)

      // And("The accounts are only from one bank")
      // assertAccountsFromOneBank(accountsInfo)

      // And("There are no duplicate accounts")
      // assertNoDuplicateAccounts(accountsInfo)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Information about the public bank accounts for a single bank"){
    // Scenario("we get the public bank accounts", API1_2_1, GetPublicBankAccounts){
      // accountTestsSpecificDBSetup()
      // Given("We will not use an access token")
      // When("the request is sent")
      // val reply = getPublicAccounts(randomBank)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val publicAccountsInfo = reply.body.extract[AccountsJSON]
      // And("some fields should not be empty")
      // publicAccountsInfo.accounts.foreach(a => {
        // a.id.nonEmpty should equal (true)
        // a.views_available.nonEmpty should equal (true)
        // a.views_available.foreach(
          // //check that all the views are public
          // v => v.is_public should equal (true)
        // )
      // })

      // And("The accounts are only from one bank")
      // assertAccountsFromOneBank(publicAccountsInfo)

      // And("There are no duplicate accounts")
      // assertNoDuplicateAccounts(publicAccountsInfo)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Information about the private bank accounts for a single bank"){
    // Scenario("we get the private bank accounts", API1_2_1, GetPrivateBankAccounts){
      // accountTestsSpecificDBSetup()
      // Given("We will use an access token")
      // When("the request is sent")
      // val reply = getPrivateAccounts(randomBank, user1)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // And("some fields should not be empty")
      // val privateAccountsInfo = reply.body.extract[AccountsJSON]
      // privateAccountsInfo.accounts.foreach(a => {
        // a.id.nonEmpty should equal (true)
        // a.views_available.nonEmpty should equal (true)
      // })

      // And("All accounts should have at least one private view")
      // assertAllAccountsHaveAViewWithCondition(privateAccountsInfo, !_.is_public)

      // And("The accounts are only from one bank")
      // assertAccountsFromOneBank(privateAccountsInfo)

      // And("There are no duplicate accounts")
      // assertNoDuplicateAccounts(privateAccountsInfo)
    // }
    // Scenario("we don't get the private bank accounts", API1_2_1, GetPrivateBankAccounts){
      // accountTestsSpecificDBSetup()
      // Given("We will not use an access token")
      // When("the request is sent")
      // val reply = getPrivateAccounts(randomBank, None)
      // Then("we should get a 401 code")
      // reply.code should equal (401)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Information about a bank account"){
    // //For now, can not get the public accounts from this endpoint: accountById - v121
// //    Scenario("we get data without using an access token", API1_2, GetBankAccount) {
// //      Given("We will not use an access token")
// //      val bankId = randomBank
// //      val bankAccount : AccountJSON = randomPublicAccount(bankId)
// //      val randomPosition = nextInt(bankAccount.views_available.size)
// //      val view = bankAccount.views_available.toList(randomPosition)
// //      When("the request is sent")
// //      val reply = getPublicBankAccountDetails(bankId, bankAccount.id, view.id)
// //      Then("we should get a 200 ok code")
// //      reply.code should equal (200)
// //      And("some fields should not be empty")
// //      val publicAccountDetails = reply.body.extract[ModeratedAccountJSON]
// //      publicAccountDetails.id.nonEmpty should equal (true)
// //      publicAccountDetails.bank_id.nonEmpty should equal (true)
// //      publicAccountDetails.views_available.nonEmpty should equal (true)
// //    }

    // Scenario("we get data by using an access token", API1_2_1, GetBankAccount){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val randomPosition = nextInt(bankAccount.views_available.size)
      // val view = bankAccount.views_available.toList(randomPosition)
      // When("the request is sent")
      // val reply = getPrivateBankAccountDetails(bankId, bankAccount.id, view.id, user1)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val privateAccountDetails = reply.body.extract[ModeratedAccountJSON]
      // And("some fields should not be empty")
      // privateAccountDetails.id.nonEmpty should equal (true)
      // privateAccountDetails.bank_id.nonEmpty should equal (true)
      // privateAccountDetails.views_available.nonEmpty should equal (true)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("List of the views of specific bank account"){
    // Scenario("We will get the list of the available views on a bank account", API1_2_1, GetViews){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // When("the request is sent")
      // val reply = getAccountViews(bankId, bankAccount.id, user1)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // reply.body.extract[ViewsJSONV121]
    // }

    // Scenario("We will not get the list of the available views on a bank account due to missing token", API1_2_1, GetViews){
      // Given("We will not use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // When("the request is sent")
      // val reply = getAccountViews(bankId, bankAccount.id, None)
      // Then("we should get a 401 code")
      // reply.code should equal (401)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("We will not get the list of the available views on a bank account due to insufficient privileges", API1_2_1, GetViews){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // When("the request is sent")
      // val reply = getAccountViews(bankId, bankAccount.id, user3)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }
  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Create a view on a bank account"){
    // Scenario("we will create a view on a bank account", API1_2_1, PostView){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val viewsBefore = getAccountViews(bankId, bankAccount.id, user1).body.extract[ViewsJSONV121].views
      // val view = randomView(true, "")
      // When("the request is sent")
      // val reply = postView(bankId, bankAccount.id, view, user1)
      // Then("we should get a 201 code")
      // reply.code should equal (201)
      // reply.body.extract[ViewJSONV121]
      // And("we should get a new view")
      // val viewsAfter = getAccountViews(bankId, bankAccount.id, user1).body.extract[ViewsJSONV121].views
      // viewsBefore.size should equal (viewsAfter.size -1)
    // }

    // Scenario("We will not create a view on a bank account due to missing token", API1_2_1, PostView){
      // Given("We will not use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomView(true, "")
      // When("the request is sent")
      // val reply = postView(bankId, bankAccount.id, view, None)
      // Then("we should get a 401 code")
      // reply.code should equal (401)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("We will not create a view on a bank account due to insufficient privileges", API1_2_1, PostView){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomView(true, "")
      // When("the request is sent")
      // val reply = postView(bankId, bankAccount.id, view, user3)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("We will not create a view because the bank account does not exist", API1_2_1, PostView){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val view = randomView(true, "")
      // When("the request is sent")
      // val reply = postView(bankId, randomString(10), view, user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("We will not create a view because the view already exists", API1_2_1, PostView){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomView(true, "")
      // postView(bankId, bankAccount.id, view, user1)
      // When("the request is sent")
      // val reply = postView(bankId, bankAccount.id, view, user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // // a new view may only get actions the caller has on one of their views
    // Scenario("We will not create a view with an action that none of the caller's views has", API1_2_1, PostView){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val baseView = randomView(true, "")
      // val view = baseView.copy(allowed_actions = baseView.allowed_actions :+ "can_do_what_no_view_of_the_caller_can")
      // When("the request is sent")
      // val reply = postView(bankId, bankAccount.id, view, user1)
      // Then("we should get a 403 and the SourceViewHasLessPermission message")
      // reply.code should equal (403)
      // reply.body.extract[ErrorMessage].message should startWith (code.api.util.ErrorMessages.SourceViewHasLessPermission)
    // }

    // Scenario("we are not allowed to create a view with an empty name") {
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val viewsBefore = getAccountViews(bankId, bankAccount.id, user1).body.extract[ViewsJSONV121].views
      // val viewWithEmptyName = CreateViewJsonV121(
        // name = "",
        // description = randomString(10),
        // is_public = true,
        // which_alias_to_use="alias",
        // hide_metadata_if_alias_used = false,
        // allowed_actions = viewFields
      // )

      // When("the request is sent")
      // val reply = postView(bankId, bankAccount.id, viewWithEmptyName, user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  
    // Scenario("can not create the System View") {
      // Given("The BANK_ID, ACCOUNT_ID, Login user, views")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val viewWithSystemName = CreateViewJsonV121(
        // name = SYSTEM_OWNER_VIEW_ID,
        // description = randomString(10),
        // is_public = true,
        // which_alias_to_use="alias",
        // hide_metadata_if_alias_used = false,
        // allowed_actions = viewFields
      // )
      // When("the request is sent")
      // val reply = postView(bankId, bankAccount.id, viewWithSystemName, user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Update a view on a bank account") {

    // val updatedViewDescription = "aloha"
    // val updatedAliasToUse = "public"
    // val allowedActions = List("can_see_images", "can_delete_comment")

    // def viewUpdateJson(originalView : ViewJSONV121) = {
      // //it's not perfect, assumes too much about originalView (i.e. randomView(true, ""))
      // new UpdateViewJsonV121(
        // description = updatedViewDescription,
        // is_public = !originalView.is_public,
        // which_alias_to_use = updatedAliasToUse,
        // hide_metadata_if_alias_used = !originalView.hide_metadata_if_alias_used,
        // allowed_actions = allowedActions
      // )
    // }

    // def someViewUpdateJson() = {
      // new UpdateViewJsonV121(
        // description = updatedViewDescription,
        // is_public = true,
        // which_alias_to_use = updatedAliasToUse,
        // hide_metadata_if_alias_used = true,
        // allowed_actions = allowedActions
      // )
    // }

    // Scenario("we will update a view on a bank account", API1_2_1, PutView){
      // Given("A view exists")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomView(true, "")
      // val creationReply = postView(bankId, bankAccount.id, view, user1)
      // creationReply.code should equal (201)
      // val createdView : ViewJSONV121 = creationReply.body.extract[ViewJSONV121]
      // createdView.can_see_images should equal(true)
      // createdView.can_delete_comment should equal(true)
      // createdView.can_delete_physical_location should equal(true)
      // createdView.can_edit_owner_comment should equal(true)
      // createdView.description should not equal(updatedViewDescription)
      // createdView.is_public should equal(true)
      // createdView.hide_metadata_if_alias_used should equal(false)

      // When("We use a valid access token and valid put json")
      // val reply = putView(bankId, bankAccount.id, createdView.id, viewUpdateJson(createdView), user1)
      // Then("We should get back the updated view")
      // reply.code should equal (200)
      // val updatedView = reply.body.extract[ViewJSONV121]
      // updatedView.can_see_images should equal(true)
      // updatedView.can_delete_comment should equal(true)
      // updatedView.can_delete_physical_location should equal(false)
      // updatedView.can_edit_owner_comment should equal(false)
      // updatedView.description should equal(updatedViewDescription)
      // updatedView.is_public should equal(false)
      // updatedView.hide_metadata_if_alias_used should equal(true)
    // }

    // Scenario("we will not update a view that doesn't exist", API1_2_1, PutView){
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)

      // Given("a view does not exist")
      // val nonExistantViewId = "_asdfasdfasdfasdfasdf"
      // val getReply = getAccountViews(bankId, bankAccount.id, user1)
      // getReply.code should equal (200)
      // val views : ViewsJSONV121 = getReply.body.extract[ViewsJSONV121]
      // views.views.foreach(v => v.id should not equal(nonExistantViewId))

      // When("we try to update that view")
      // val reply = putView(bankId, bankAccount.id, nonExistantViewId, someViewUpdateJson(), user1)
      // Then("We should get a 400")
      // reply.code should equal(400)
      // reply.body.extract[ErrorMessage].message should equal (ViewNotFound)
    // }

    // Scenario("We will not update a view on a bank account due to missing token", API1_2_1, PutView){
      // Given("A view exists")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomView(true, "")
      // val creationReply = postView(bankId, bankAccount.id, view, user1)
      // creationReply.code should equal (201)
      // val createdView : ViewJSONV121 = creationReply.body.extract[ViewJSONV121]

      // When("we don't use an access token")
      // val reply = putView(bankId, bankAccount.id, createdView.id, viewUpdateJson(createdView), None)
      // Then("we should get a 401")
      // reply.code should equal(401)

      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("we will not update a view on a bank account due to insufficient privileges", API1_2_1, PutView){
      // Given("A view exists")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomView(true, "")
      // val creationReply = postView(bankId, bankAccount.id, view, user1)
      // creationReply.code should equal (201)
      // val createdView : ViewJSONV121 = creationReply.body.extract[ViewJSONV121]

      // When("we try to update a view without having sufficient privileges to do so")
      // val reply = putView(bankId, bankAccount.id, createdView.id, viewUpdateJson(createdView), user3)
      // Then("we should get a 400")
      // reply.code should equal(400)

      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // // the view may only get actions the caller already has on one of their views of the account
    // Scenario("we will not give a view an action that none of the caller's views has", API1_2_1, PutView){
      // Given("A view exists")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomView(true, "")
      // val creationReply = postView(bankId, bankAccount.id, view, user1)
      // creationReply.code should equal (201)
      // val createdView : ViewJSONV121 = creationReply.body.extract[ViewJSONV121]

      // When("we ask for an action that no view of the caller has")
      // val reply = putView(bankId, bankAccount.id, createdView.id,
        // viewUpdateJson(createdView).copy(allowed_actions = allowedActions :+ "can_do_what_no_view_of_the_caller_can"), user1)
      // Then("we should get a 403 and the SourceViewHasLessPermission message")
      // reply.code should equal (403)
      // reply.body.extract[ErrorMessage].message should startWith (code.api.util.ErrorMessages.SourceViewHasLessPermission)
    // }

    // Scenario("we can not update a System view on a bank account") {
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
    
      // val updateViewJSON = UpdateViewJsonV121(
        // description = "good",
        // is_public =false,
        // which_alias_to_use ="",
        // hide_metadata_if_alias_used= false,
        // allowed_actions= Nil
      // )
    
      // When("We use a valid access token and valid put json")
      // val reply = putView(bankId, bankAccount.id, SYSTEM_OWNER_VIEW_ID, updateViewJSON, user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }

  Feature("Delete a view on a bank account"){
    Scenario("we will delete a view on a bank account", API1_2_1, DeleteView){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // The v1.2.1 create-view handler is commented out, so the view is created through the provider.
      val view = createCustomRandomView(BankId(bankId), AccountId(bankAccount.id))
      val viewsBefore = accountViewsViaKeptVersion(bankId, bankAccount.id, user1)
      When("the request is sent")
      val reply = deleteView(bankId, bankAccount.id, view.viewId.value, user1)
      Then("we should get a 204 code")
      reply.code should equal (204)
      And("the views should be updated")
      val viewsAfter = accountViewsViaKeptVersion(bankId, bankAccount.id, user1)
      viewsBefore.size should equal (viewsAfter.size +1)
    }

    Scenario("We can't delete the owner view", API1_2_1, DeleteView){

      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      def getOwnerView() = {
        val views = accountViewsViaKeptVersion(bankId, bankAccount.id, user1)
        views.find(v => v.id == SYSTEM_OWNER_VIEW_ID)
      }

      Given("The owner view exists")
      val ownerView = getOwnerView()
      ownerView.isDefined should equal(true)

      When("We attempt to delete the view")
      val reply = deleteView(bankId, bankAccount.id, ownerView.get.id, user1)

      Then("We should get a 400 code")
      reply.code should equal(400)

      And("the owner view should still exist")
      getOwnerView().isDefined should equal(true)
    }

    Scenario("We will not delete a view on a bank account due to missing token", API1_2_1, DeleteView){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      When("the request is sent")
      val reply = deleteView(bankId, bankAccount.id, view, None)
      Then("we should get a 401 code")
      reply.code should equal (401)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("We will not delete a view on a bank account due to insufficient privileges", API1_2_1, DeleteView){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      When("the request is sent")
      val reply = deleteView(bankId, bankAccount.id, view, user3)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("We will not delete a view on a bank account because it does not exist", API1_2_1, PostView){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      When("the request is sent")
      val reply = deleteView(bankId, bankAccount.id, randomString(10), user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  
    Scenario("we can not delete a system view on a bank account", API1_2_1, DeleteView){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val reply = deleteView(bankId, bankAccount.id, SYSTEM_OWNER_VIEW_ID, user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Information about the permissions of a specific bank account"){
    // Scenario("we will get one bank account permissions by using an access token", API1_2_1, GetPermissions){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // When("the request is sent")
      // val reply = getAccountPermissions(bankId, bankAccount.id, user1)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val permissions = reply.body.extract[PermissionsJSON]

      // def stringNotEmpty(s : String): Unit = {
        // s should not equal null
        // s should not equal ""
      // }

      // for {
        // permission <- permissions.permissions
      // } {
        // val user = permission.user

        // // Open point: Need to come up with a better way to check that information is not missing
        // // idea: reflection on all the json case classes, marking "required" information with annotations
        // stringNotEmpty(user.id)
        // stringNotEmpty(user.provider)

        // for {
          // view <- permission.views
        // } {
           // stringNotEmpty(view.id)
        // }
      // }
    // }

    // Scenario("we will not get one bank account permissions", API1_2_1, GetPermissions){
      // Given("We will not use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // When("the request is sent")
      // val reply = getAccountPermissions(bankId, bankAccount.id, None)
      // Then("we should get a 401 code")
      // reply.code should equal (401)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("we will not get one bank account permissions by using an other access token", API1_2_1, GetPermissions){
      // Given("We will use an access token, but that does not grant owner view")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // When("the request is sent")
      // val reply = getAccountPermissions(bankId, bankAccount.id, user3)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Information about the permissions of a specific user on a specific bank account"){
    // Scenario("we will get the permissions by using an access token", API1_2_1, GetPermission){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val permission = randomAccountPermission(bankId, bankAccount.id)
      // val userID = permission.user.id
      // When("the request is sent")
      // val reply = getUserAccountPermission(bankId, bankAccount.id, userID, user1)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val viewsInfo = reply.body.extract[ViewsJSONV121]
      // And("some fields should not be empty")
      // viewsInfo.views.foreach(v => v.id.nonEmpty should equal (true))
    // }

    // Scenario("we will not get the permissions of a specific user", API1_2_1, GetPermission){
      // Given("We will not use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val permission = randomAccountPermission(bankId, bankAccount.id)
      // val userID = permission.user.id
      // When("the request is sent")
      // val reply = getUserAccountPermission(bankId, bankAccount.id, userID, None)
      // Then("we should get a 401 code")
      // reply.code should equal (401)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }

    // Scenario("we will not get the permissions of a random user", API1_2_1, GetPermission){
      // Given("We will use an access token with random user id")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // When("the request is sent")
      // val reply = getUserAccountPermission(bankId, bankAccount.id, randomString(10), user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }

  Feature("Grant a user access to a view on a bank account"){
    Scenario("we will grant a user access to a view on an bank account", API1_2_1, PostPermission){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId = resourceUser2.idGivenByProvider
      val viewsBefore = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      When("the request is sent")
      val reply = grantUserAccessToView(bankId, bankAccount.id, userId, randomCustomViewPermalink(bankId, bankAccount), user1)
      Then("we should get a 201 ok code")
      reply.code should equal (201)
      val viewInfo = reply.body.extractAs[ViewJSONV121]
      And("some fields should not be empty")
      viewInfo.id.nonEmpty should equal (true)
      val viewsAfter = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      viewsAfter should equal(viewsBefore + 1)
    }

    Scenario("we cannot grant a user access to a view on an bank account because the user does not exist", API1_2_1, PostPermission){
      Given("We will use an access token with a random user Id")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      When("the request is sent")
      val reply = grantUserAccessToView(bankId, bankAccount.id, randomString(10), randomCustomViewPermalink(bankId, bankAccount), user1)
      Then("we should get a 403 ok code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we cannot grant a user access to a view on an bank account because the view does not exist", API1_2_1, PostPermission){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId = resourceUser2.idGivenByProvider
      val viewsBefore = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      When("the request is sent")
      val reply = grantUserAccessToView(bankId, bankAccount.id, userId, randomString(10), user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message contains(UserLacksPermissionCanGrantAccessToViewForTargetAccount) shouldBe(true)
      val viewsAfter = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      viewsAfter should equal(viewsBefore)
    }

    Scenario("we cannot grant a user access to a view on an bank account because the user does not have owner view access", API1_2_1, PostPermission){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId = resourceUser2.idGivenByProvider
      val viewsBefore = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      When("the request is sent")
      val reply = grantUserAccessToView(bankId, bankAccount.id, userId, randomCustomViewPermalink(bankId, bankAccount), user3)
      Then("we should get a 403 ok code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      val viewsAfter = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      viewsAfter should equal(viewsBefore)
    }
  }

  Feature("Grant a user access to a list of views on a bank account"){
    Scenario("we will grant a user access to a list of views on an bank account", API1_2_1, PostPermissions){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId = resourceUser3.idGivenByProvider
      val viewsIdsToGrant = randomCustomViewsIdsToGrant(bankId, bankAccount.id)
      val viewsBefore = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      When("the request is sent")
      val reply = grantUserAccessToViews(bankId, bankAccount.id, userId, viewsIdsToGrant, user1)
      Then("we should get a 201 ok code")
      reply.code should equal (201)
      val viewsInfo = reply.body.extractAs[ViewsJSONV121]
      And("some fields should not be empty")
      viewsInfo.views.foreach(v => v.id.nonEmpty should equal (true))
      And("the granted views should be the same")
      viewsIdsToGrant.toSet should equal(viewsInfo.views.map(_.id).toSet)
      val viewsAfter = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      viewsAfter should equal(viewsBefore + viewsIdsToGrant.length)
      //we revoke access to the granted views for the next tests
      revokeUserAccessToAllViews(bankId, bankAccount.id, userId, user1)
    }

    Scenario("we cannot grant a user access to a list of views on an bank account because the user does not exist", API1_2_1, PostPermissions){
      Given("We will use an access token with a random user Id")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId = randomString(10)
      val viewsIdsToGrant= randomCustomViewsIdsToGrant(bankId, bankAccount.id)
      When("the request is sent")
      val reply = grantUserAccessToViews(bankId, bankAccount.id, userId, viewsIdsToGrant, user1)
      Then("we should get a 403 ok code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we cannot grant a user access to a list of views on an bank account because they don't exist", API1_2_1, PostPermissions){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId = resourceUser3.idGivenByProvider
      val viewsIdsToGrant= List(randomString(10),randomString(10))
      When("the request is sent")
      val reply = grantUserAccessToViews(bankId, bankAccount.id, userId, viewsIdsToGrant, user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message contains(UserLacksPermissionCanGrantAccessToViewForTargetAccount) shouldBe(true)
    }

    Scenario("we cannot grant a user access to a list of views on an bank account because some views don't exist", API1_2_1, PostPermissions){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId = resourceUser3.idGivenByProvider
      val viewsIdsToGrant= randomCustomViewsIdsToGrant(bankId, bankAccount.id) ++ List(randomString(10),randomString(10))
      val viewsBefore = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      When("the request is sent")
      val reply = grantUserAccessToViews(bankId, bankAccount.id, userId, viewsIdsToGrant, user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message contains(UserLacksPermissionCanGrantAccessToViewForTargetAccount) shouldBe(true)
      val viewsAfter = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      viewsAfter should equal(viewsBefore)
    }

    Scenario("we cannot grant a user access to a list of views on an bank account because the user does not have owner view access", API1_2_1, PostPermissions){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId = resourceUser3.idGivenByProvider
      val viewsIdsToGrant= randomCustomViewsIdsToGrant(bankId, bankAccount.id) ++ List(randomString(10),randomString(10))
      val viewsBefore = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      When("the request is sent")
      val reply = grantUserAccessToViews(bankId, bankAccount.id, userId, viewsIdsToGrant, user3)
      Then("we should get a 403 ok code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      val viewsAfter = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      viewsAfter should equal(viewsBefore)
    }
  }

  Feature("Revoke a user access to a view on a bank account"){
    Scenario("we will revoke the access of a user to a view different from owner on an bank account", API1_2_1, DeletePermission){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId2 = resourceUser2.idGivenByProvider
      val viewId = getTheRandomView(bankId, bankAccount)
      val viewsIdsToGrant = viewId :: Nil
      val replyGranted = grantUserAccessToViews(bankId, bankAccount.id, userId2, viewsIdsToGrant, user1)
      Then("we should get a 201")
      replyGranted.code should equal(201)
      val viewsBefore = userViewCountViaKeptVersion(bankId, bankAccount.id, userId2, user1)
      When("the request is sent")
      val reply = revokeUserAccessToView(bankId, bankAccount.id, userId2, viewId, user1)
      Then("we should get a 204 no content code")
      reply.code should equal (204)
      val viewsAfter = userViewCountViaKeptVersion(bankId, bankAccount.id, userId2, user1)
      viewsAfter should equal(viewsBefore -1)
    }

    Scenario("we will revoke the access of a user to owner view on an bank account if there is more than one user", API1_2_1, DeletePermission){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val viewId = SYSTEM_OWNER_VIEW_ID
      val userId1 = resourceUser2.idGivenByProvider
      val userId2 = resourceUser2.idGivenByProvider
      val replyGrant1 = grantUserAccessToView(bankId, bankAccount.id, userId1, viewId, user1)
      replyGrant1.code should equal (201)
      val replyGrant2 = grantUserAccessToView(bankId, bankAccount.id, userId2, viewId, user1)
      replyGrant2.code should equal (201)
      val viewsBefore = userViewCountViaKeptVersion(bankId, bankAccount.id, userId1, user1)
      When("the request is sent")
      val reply = revokeUserAccessToView(bankId, bankAccount.id, userId1, viewId, user1)
      Then("we should get a 204 no content code")
      reply.code should equal (204)
      val viewsAfter = userViewCountViaKeptVersion(bankId, bankAccount.id, userId1, user1)
      viewsAfter should equal(viewsBefore -1)
    }

    Scenario("a user cannot revoke their own access to a view on a bank account, even if another user has access to it", API1_2_1, DeletePermission){
      Given("The owner view of an account is held by the caller and by another user")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      grantUserAccessToView(bankId, bankAccount.id, resourceUser2.idGivenByProvider, SYSTEM_OWNER_VIEW_ID, user1).code should equal (201)

      When("The caller tries to revoke their own access to the owner view")
      val reply = revokeUserAccessToView(bankId, bankAccount.id, resourceUser1.idGivenByProvider, SYSTEM_OWNER_VIEW_ID, user1)

      Then("we should get a 403 code")
      reply.code should equal (403)
      reply.body.extractAs[ErrorMessage].message should include (CannotRevokeOwnAccountAccess)

      And("The caller should still have access to the owner view")
      AccountAccess.findByBankIdAccountIdViewIdUserPrimaryKey(BankId(bankId), AccountId(bankAccount.id), ViewId(SYSTEM_OWNER_VIEW_ID), resourceUser1.userPrimaryKey).isDefined should equal (true)

      //clean up: the later tests expect user2 to have no access to the test accounts
      revokeUserAccessToAllViews(bankId, bankAccount.id, resourceUser2.idGivenByProvider, user1).code should equal (204)
    }

    Scenario("we cannot revoke the access to a user that does not exist", API1_2_1, DeletePermission){
      Given("We will use an access token with a random user Id")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      When("the request is sent")
      val reply = revokeUserAccessToView(bankId, bankAccount.id, randomString(10), randomCustomViewPermalink(bankId, bankAccount), user1)
      Then("we should get a 403 ok code")
      reply.code should equal (403)
    }

    Scenario("we can revoke the access of a user to owner view on a bank account if that user is an account holder of that account", API1_2_1, DeletePermission){
      Given("A user is the account holder of an account (and has access to the owner view)")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val ownerViewId = ViewId(SYSTEM_OWNER_VIEW_ID)

      //set up: make authuser3 the account holder and make sure they have access to the owner view
      grantUserAccessToView(bankId, bankAccount.id, resourceUser3.idGivenByProvider, ownerViewId.value, user1)
      setAccountHolder(resourceUser3, BankId(bankId), AccountId(bankAccount.id))

      When("We try to revoke this user's access to the owner view")
      val reply = revokeUserAccessToView(bankId, bankAccount.id, resourceUser3.idGivenByProvider, ownerViewId.value, user1)

      Then("We will get a 204 response code")
      reply.code should equal (204)

      And("The account holder do not have access to the owner view")
      val view = Views.views.vend.systemView(ownerViewId).openOrThrowException(attemptedToOpenAnEmptyBox)
      Views.views.vend.getOwners(view).toList should not contain (resourceUser3)
    }

    Scenario("we cannot revoke a user access to a view on an bank account because the view does not exist", API1_2_1, DeletePermission){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId =resourceUser2.idGivenByProvider
      val viewsBefore = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      When("the request is sent")
      val reply = revokeUserAccessToView(bankId, bankAccount.id, userId, randomString(10), user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      val viewsAfter = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      viewsAfter should equal(viewsBefore)
    }

    Scenario("we cannot revoke a user access to a view on an bank account because the user does not have owner view access", API1_2_1, DeletePermission){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId = resourceUser2.idGivenByProvider
      val viewsBefore = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      When("the request is sent")
      val reply = revokeUserAccessToView(bankId, bankAccount.id, userId, randomCustomViewPermalink(bankId, bankAccount), user3)
      Then("we should get a 403 ok code")
      reply.code should equal (403)
      val viewsAfter = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      viewsAfter should equal(viewsBefore)
    }
  }
  Feature("Revoke a user access to all the views on a bank account"){
    Scenario("we will revoke the access of a user to all the views on an bank account", API1_2_1, DeletePermissions){
      Given("A user with access to several views on the account, the owner view among them")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId = resourceUser2.idGivenByProvider
      val viewsIdsToGrant = randomCustomViewPermalink(bankId, bankAccount) :: SYSTEM_AUDITOR_VIEW_ID :: SYSTEM_OWNER_VIEW_ID :: Nil
      grantUserAccessToViews(bankId, bankAccount.id, userId, viewsIdsToGrant, user1).code should equal (201)
      userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1) should be >= 3
      When("the request is sent")
      val reply = revokeUserAccessToAllViews(bankId, bankAccount.id, userId, user1)
      Then("we should get a 204 no content code")
      reply.code should equal (204)
      val viewsAfter = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      viewsAfter should equal(0)
    }

    Scenario("we cannot revoke the access to all views for a user that does not exist", API1_2_1, DeletePermissions){
      Given("We will use an access token with a random user Id")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      When("the request is sent")
      val reply = revokeUserAccessToAllViews(bankId, bankAccount.id, randomString(510), user1)
      Then("we should get a 403 ok code")
      reply.code should equal (403)
    }

    Scenario("we cannot revoke a user access to a view on an bank account because the user does not have owner view access", API1_2_1, DeletePermissions){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId = resourceUser2.idGivenByProvider
      val viewId = randomCustomViewPermalink(bankId, bankAccount)
      val viewsIdsToGrant = viewId :: Nil
      grantUserAccessToViews(bankId, bankAccount.id, userId, viewsIdsToGrant, user1)
      val viewsBefore = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      When("the request is sent")
      val reply = revokeUserAccessToAllViews(bankId, bankAccount.id, userId, user3)
      Then("we should get a 403 ok code")
      reply.code should equal (403)
      val viewsAfter = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)
      viewsAfter should equal(viewsBefore)
    }

    // a caller whose only view can revoke custom views must not be able to remove another user's owner view through revoke-all
    Scenario("a user cannot revoke all the views of another user if one of them is a view the caller cannot revoke", API1_2_1, DeletePermissions){
      Given("The caller holds only a custom view that can revoke custom views, and another user holds the owner view")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val callerView = createCustomRandomView(BankId(bankId), AccountId(bankAccount.id))
      code.views.system.ViewPermission.resetViewPermissions(callerView, List(CAN_REVOKE_ACCESS_TO_CUSTOM_VIEWS))
      grantUserAccessToView(bankId, bankAccount.id, resourceUser3.idGivenByProvider, callerView.viewId.value, user1).code should equal (201)
      grantUserAccessToView(bankId, bankAccount.id, resourceUser2.idGivenByProvider, SYSTEM_OWNER_VIEW_ID, user1).code should equal (201)

      When("The caller tries to revoke all the views of the other user")
      val reply = revokeUserAccessToAllViews(bankId, bankAccount.id, resourceUser2.idGivenByProvider, user3)

      Then("we should get a 403 code")
      reply.code should equal (403)
      reply.body.extractAs[ErrorMessage].message should include (UserLacksPermissionCanRevokeAccessToViewForTargetAccount)

      And("The other user should still have access to the owner view")
      AccountAccess.findByBankIdAccountIdViewIdUserPrimaryKey(BankId(bankId), AccountId(bankAccount.id), ViewId(SYSTEM_OWNER_VIEW_ID), resourceUser2.userPrimaryKey).isDefined should equal (true)

      //clean up: the later tests expect user2 and user3 to have no access to the test accounts
      revokeUserAccessToAllViews(bankId, bankAccount.id, resourceUser2.idGivenByProvider, user1).code should equal (204)
      revokeUserAccessToAllViews(bankId, bankAccount.id, resourceUser3.idGivenByProvider, user1).code should equal (204)
    }

    Scenario("a user cannot revoke their own access to all the views on a bank account", API1_2_1, DeletePermissions){
      Given("A user with access to the owner view of an account")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val userId = resourceUser1.idGivenByProvider
      val ownerViewUsersBefore = AccountAccess.findAllByBankIdAccountIdViewId(BankId(bankId), AccountId(bankAccount.id), ViewId(SYSTEM_OWNER_VIEW_ID)).flatMap(a => code.model.dataAccess.ResourceUser.findByPrimaryKey(a.userPrimaryKey).toList).map(_.userId).distinct
      ownerViewUsersBefore should equal (List(resourceUser1.userId))
      val viewsBefore = userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1)

      When("the request is sent")
      val reply = revokeUserAccessToAllViews(bankId, bankAccount.id, userId, user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      reply.body.extractAs[ErrorMessage].message should include (CannotRevokeOwnAccountAccess)

      And("None of the user's access to the account should have been revoked")
      AccountAccess.findByBankIdAccountIdViewIdUserPrimaryKey(BankId(bankId), AccountId(bankAccount.id), ViewId(SYSTEM_OWNER_VIEW_ID), resourceUser1.userPrimaryKey).isDefined should equal (true)
      userViewCountViaKeptVersion(bankId, bankAccount.id, userId, user1) should equal (viewsBefore)
    }

    Scenario("we can revoke the access of an account holder to the owner view on a bank account via a revoke all views call",
      API1_2_1, DeletePermissions){
      Given("A user is the account holder of an account (and has access to the owner view)")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val ownerViewId = SYSTEM_OWNER_VIEW_ID

      //set up: make authuser3 the account holder and make sure they have access to the owner view
      grantUserAccessToView(bankId, bankAccount.id, resourceUser3.idGivenByProvider, ownerViewId, user1)
      setAccountHolder(resourceUser3, BankId(bankId), AccountId(bankAccount.id))

      When("We try to revoke this user's access to all views")
      val reply = revokeUserAccessToAllViews(bankId, bankAccount.id, resourceUser3.idGivenByProvider, user1)

      Then("we should get a 204 code")
      reply.code should equal (204)

      And("The user should no longer have access to the owner view of this account")
      AccountAccess.findByBankIdAccountIdViewIdUserPrimaryKey(BankId(bankId), AccountId(bankAccount.id), ViewId(ownerViewId), resourceUser3.userPrimaryKey).isDefined should equal (false)

      //clean up
      AccountHolders.accountHolders.vend.deleteAccountHolder(resourceUser3, BankIdAccountId(BankId(bankId), AccountId(bankAccount.id)))
    }
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("We get the list of the other bank accounts linked with a bank account"){
    // Scenario("we will get the other bank accounts of a bank account", API1_2_1, GetCounterparties){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // When("the request is sent")
      // val reply = getTheCounterparties(bankId, bankAccount.id, randomCustomViewPermalink(bankId, bankAccount), user1)
      // Then("we should get a 200 code")
      // reply.code should equal (200)
      // val accountsJson = reply.body.extract[OtherAccountsJSON]
      // And("some fields should not be empty")
      // accountsJson.other_accounts.foreach( a =>
        // a.id.nonEmpty should equal (true)
      // )
    // }

    // Scenario("we will not get the other bank accounts of a bank account due to missing view access ", API1_2_1, GetCounterparties){
      // Given("We will not use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // When("the request is sent")
      // val reply = getTheCounterparties(bankId, bankAccount.id, randomCustomViewPermalink(bankId, bankAccount), None)
      // Then("we should get a 403 code")
      // reply.code should equal (403)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message contains ("OBP-20017") shouldBe (true)
    // }

    // Scenario("we will not get the other bank accounts of a bank account because the user does not have enough privileges", API1_2_1, GetCounterparties){
      // Given("We will use an access token ")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // When("the request is sent")
      // val reply = getTheCounterparties(bankId, bankAccount.id, randomCustomViewPermalink(bankId, bankAccount), user3)
      // Then("we should get a 403 code")
      // reply.code should equal (403)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message contains ("OBP-20017") shouldBe (true)
    // }

    // Scenario("we will not get the other bank accounts of a bank account because the view does not exist", API1_2_1, GetCounterparties){
      // Given("We will use an access token ")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // When("the request is sent")
      // val reply = getTheCounterparties(bankId, bankAccount.id, randomString(10), user1)
      // Then("we should get a 403 code")
      // reply.code should equal (403)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message contains ("OBP-20017") shouldBe (true)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("We get one specific other bank account among the other accounts "){
    // Scenario("we will get one random other bank account of a bank account", API1_2_1, GetCounterparty){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      // When("the request is sent")
      // val reply = getTheCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      // Then("we should get a 200 code")
      // reply.code should equal (200)
      // val accountJson = reply.body.extract[OtherAccountJSON]
      // And("some fields should not be empty")
      // accountJson.id.nonEmpty should equal (true)
    // }

    // Scenario("we will not get one random other bank account of a bank account due to a missing token", API1_2_1, GetCounterparty){
      // Given("We will not use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      // When("the request is sent")
      // val reply = getTheCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      // Then("we should get a 401 code")
      // reply.code should equal (401)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message contains ("OBP-20001") shouldBe (true)
    // }

    // Scenario("we will not get one random other bank account of a bank account because the user does not have enough privileges", API1_2_1, GetCounterparty){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      // When("the request is sent")
      // val reply = getTheCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user3)
      // Then("we should get a 403 code")
      // reply.code should equal (403)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message contains ("OBP-20017") shouldBe (true)
    // }

    // Scenario("we will not get one random other bank account of a bank account because the view does not exist", API1_2_1, GetCounterparty){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val otherBankAccount = randomCounterparty(bankId, bankAccount.id, randomCustomViewPermalink(bankId, bankAccount))
      // When("the request is sent")
      // val reply = getTheCounterparty(bankId, bankAccount.id, randomString(10), otherBankAccount.id, user1)
      // Then("we should get a 403 code")
      // reply.code should equal (403)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message contains ("OBP-20017") shouldBe (true)
    // }

    // Scenario("we will not get one random other bank account of a bank account because the account does not exist", API1_2_1, GetCounterparty){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent")
      // val reply = getTheCounterparty(bankId, bankAccount.id, view, randomString(10), user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
      // And("we should get an error message")
      // reply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }

  Feature("We get the metadata of one specific other bank account among the other accounts"){
    Scenario("we will get the metadata of one random other bank account", API1_2_1, GetCounterpartyMetadata){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getMetadataOfOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      Then("we should get a 200 code")
      reply.code should equal (200)
      And("some fields should not be empty")
      reply.body.extractAs[OtherAccountMetadataJSON]
    }

    Scenario("we will not get the metadata of one random other bank account due to a missing token", API1_2_1, GetCounterpartyMetadata){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getMetadataOfOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      Then("we should get a 401 code")
      reply.code should equal (401)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the metadata of one random other bank account because the user does not have enough privileges", API1_2_1, GetCounterpartyMetadata){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getMetadataOfOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user3)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the metadata of one random other bank account because the view does not exist", API1_2_1, GetCounterpartyMetadata){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getMetadataOfOneCounterparty(bankId, bankAccount.id, randomString(5), otherBankAccount.id, user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the metadata of one random other bank account because the account does not exist", API1_2_1, GetCounterpartyMetadata){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      When("the request is sent")
      val reply = getMetadataOfOneCounterparty(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We get the public alias of one specific other bank account among the other accounts "){
    Scenario("we will get the public alias of one random other bank account", API1_2_1, GetPublicAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      Then("we should get a 200 code")
      reply.code should equal (200)
      reply.body.extractAs[AliasJSON]
    }

    Scenario("we will not get the public alias of one random other bank account due to a missing token", API1_2_1, GetPublicAlias){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      Then("we should get a 401 code")
      reply.code should equal (401)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the public alias of one random other bank account because the user does not have enough privileges", API1_2_1, GetPublicAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user3)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the public alias of one random other bank account because the view does not exist", API1_2_1, GetPublicAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, randomString(5), otherBankAccount.id, user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the public alias of one random other bank account because the account does not exist", API1_2_1, GetPublicAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We post a public alias for one specific other bank"){
    Scenario("we will post a public alias for one random other bank account", API1_2_1, PostPublicAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomAlias = randomString(5)
      val postReply = postAPublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[SuccessMessage]
      And("the alias should be changed")
      val getReply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterThePost : AliasJSON = getReply.body.extractAs[AliasJSON]
      randomAlias should equal (theAliasAfterThePost.alias)
    }

    Scenario("we will not post a public alias for a random other bank account due to a missing token", API1_2_1, PostPublicAlias){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      When("the request is sent")
      val postReply = postAPublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the alias should not be changed")
      val getReply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterThePost : AliasJSON = getReply.body.extractAs[AliasJSON]
      randomAlias should not equal (theAliasAfterThePost.alias)
    }

    Scenario("we will not post a public alias for a random other bank account because the user does not have enough privileges", API1_2_1, PostPublicAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      When("the request is sent")
      val postReply = postAPublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user3)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the alias should not be changed")
      val getReply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterThePost : AliasJSON = getReply.body.extractAs[AliasJSON]
      randomAlias should not equal (theAliasAfterThePost.alias)
    }

    Scenario("we will not post a public alias for a random other bank account because the view does not exist", API1_2_1, PostPublicAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      When("the request is sent")
      val postReply = postAPublicAliasForOneCounterparty(bankId, bankAccount.id, randomString(5), otherBankAccount.id, randomAlias, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the alias should not be changed")
      val getReply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterThePost : AliasJSON = getReply.body.extractAs[AliasJSON]
      randomAlias should not equal (theAliasAfterThePost.alias)
    }

    Scenario("we will not post a public alias for a random other bank account because the account does not exist", API1_2_1, PostPublicAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomAlias = randomString(5)
      When("the request is sent")
      val postReply = postAPublicAliasForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomAlias, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We update the public alias for one specific other bank"){
    Scenario("we will update the public alias for one random other bank account", API1_2_1, PutPublicAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomAlias = randomString(5)
      val putReply = updateThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user1)
      Then("we should get a 200 code")
      putReply.code should equal (200)
      putReply.body.extractAs[SuccessMessage]
      And("the alias should be changed")
      val getReply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterThePost : AliasJSON = getReply.body.extractAs[AliasJSON]
      randomAlias should equal (theAliasAfterThePost.alias)
    }

    Scenario("we will not update the public alias for a random other bank account due to a missing token", API1_2_1, PutPublicAlias){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      When("the request is sent")
      val putReply = updateThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, None)
      Then("we should get a 401 code")
      putReply.code should equal (401)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the alias should not be changed")
      val getReply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterThePost : AliasJSON = getReply.body.extractAs[AliasJSON]
      randomAlias should not equal (theAliasAfterThePost.alias)
    }

    Scenario("we will not update the public alias for a random other bank account because the user does not have enough privileges", API1_2_1, PutPublicAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      When("the request is sent")
      val putReply = updateThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user3)
      Then("we should get a 403 code")
      putReply.code should equal (403)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the public alias for a random other bank account because the account does not exist", API1_2_1, PutPublicAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomAlias = randomString(5)
      When("the request is sent")
      val putReply = updateThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomAlias, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete the public alias for one specific other bank"){
    Scenario("we will delete the public alias for one random other bank account", API1_2_1, DeletePublicAlias){
      Given("We will use an access token and will set an alias first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      postAPublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user1)
      When("the delete request is sent")
      val deleteReply = deleteThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      And("the public alias should be null")
      val getReply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterTheDelete : AliasJSON = getReply.body.extractAs[AliasJSON]
      theAliasAfterTheDelete.alias should equal (null)
    }
    Scenario("we will not delete the public alias for a random other bank account due to a missing token", API1_2_1, DeletePublicAlias){
      Given("We will not use an access token and will set an alias first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      postAPublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user1)
      When("the delete request is sent")
      val deleteReply = deleteThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
      And("the public alias should not be null")
      val getReply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterTheDelete : AliasJSON = getReply.body.extractAs[AliasJSON]
      theAliasAfterTheDelete.alias should not equal (null)
    }
    Scenario("we will not delete the public alias for a random other bank account because the user does not have enough privileges", API1_2_1, DeletePublicAlias){
      Given("We will use an access token and will set an alias first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      postAPublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user1)
      When("the delete request is sent")
      val deleteReply = deleteThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user3)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
      And("the public alias should not be null")
      val getReply = getThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterTheDelete : AliasJSON = getReply.body.extractAs[AliasJSON]
      theAliasAfterTheDelete.alias should not equal (null)
    }
    Scenario("we will not delete the public alias for a random other bank account because the account does not exist", API1_2_1, DeletePublicAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomAlias = randomString(5)
      When("the delete request is sent")
      val deleteReply = deleteThePublicAliasForOneCounterparty(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }
  }

  Feature("We get the private alias of one specific other bank account among the other accounts "){
    Scenario("we will get the private alias of one random other bank account", API1_2_1, GetPrivateAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      Then("we should get a 200 code")
      reply.code should equal (200)
      reply.body.extractAs[AliasJSON]
    }

    Scenario("we will not get the private alias of one random other bank account due to a missing token", API1_2_1, GetPrivateAlias){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      Then("we should get a 401 code")
      reply.code should equal (401)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the private alias of one random other bank account because the user does not have enough privileges", API1_2_1, GetPrivateAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user3)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the private alias of one random other bank account because the view does not exist", API1_2_1, GetPrivateAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, randomString(5), otherBankAccount.id, user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the private alias of one random other bank account because the account does not exist", API1_2_1, GetPrivateAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)

      When("the request is sent")
      val reply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We post a private alias for one specific other bank"){
    Scenario("we will post a private alias for one random other bank account", API1_2_1, PostPrivateAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomAlias = randomString(5)
      val postReply = postAPrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[SuccessMessage]
      And("the alias should be changed")
      val getReply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterThePost : AliasJSON = getReply.body.extractAs[AliasJSON]
      randomAlias should equal (theAliasAfterThePost.alias)
    }

    Scenario("we will not post a private alias for a random other bank account due to a missing token", API1_2_1, PostPrivateAlias){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      When("the request is sent")
      val postReply = postAPrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the alias should not be changed")
      val getReply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterThePost : AliasJSON = getReply.body.extractAs[AliasJSON]
      randomAlias should not equal (theAliasAfterThePost.alias)
    }

    Scenario("we will not post a private alias for a random other bank account because the user does not have enough privileges", API1_2_1, PostPrivateAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      When("the request is sent")
      val postReply = postAPrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user3)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the alias should not be changed")
      val getReply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterThePost : AliasJSON = getReply.body.extractAs[AliasJSON]
      randomAlias should not equal (theAliasAfterThePost.alias)
    }

    Scenario("we will not post a private alias for a random other bank account because the view does not exist", API1_2_1, PostPrivateAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      When("the request is sent")
      val postReply = postAPrivateAliasForOneCounterparty(bankId, bankAccount.id, randomString(5), otherBankAccount.id, randomAlias, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the alias should not be changed")
      val getReply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterThePost : AliasJSON = getReply.body.extractAs[AliasJSON]
      randomAlias should not equal (theAliasAfterThePost.alias)
    }

    Scenario("we will not post a private alias for a random other bank account because the account does not exist", API1_2_1, PostPrivateAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomAlias = randomString(5)
      When("the request is sent")
      val postReply = postAPrivateAliasForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomAlias, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We update the private alias for one specific other bank"){
    Scenario("we will update the private alias for one random other bank account", API1_2_1, PutPrivateAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomAlias = randomString(5)
      val putReply = updateThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user1)
      Then("we should get a 200 code")
      putReply.code should equal (200)
      putReply.body.extractAs[SuccessMessage]
      And("the alias should be changed")
      val getReply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterThePost : AliasJSON = getReply.body.extractAs[AliasJSON]
      randomAlias should equal (theAliasAfterThePost.alias)
    }

    Scenario("we will not update the private alias for a random other bank account due to a missing token", API1_2_1, PutPrivateAlias){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      When("the request is sent")
      val putReply = updateThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, None)
      Then("we should get a 401 code")
      putReply.code should equal (401)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the alias should not be changed")
      val getReply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterThePost : AliasJSON = getReply.body.extractAs[AliasJSON]
      randomAlias should not equal (theAliasAfterThePost.alias)
    }

    Scenario("we will not update the private alias for a random other bank account because the user does not have enough privileges", API1_2_1, PutPrivateAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      When("the request is sent")
      val putReply = updateThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user3)
      Then("we should get a 403 code")
      putReply.code should equal (403)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the private alias for a random other bank account because the account does not exist", API1_2_1, PutPrivateAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomAlias = randomString(5)
      When("the request is sent")
      val putReply = updateThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomAlias, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete the private alias for one specific other bank"){
    Scenario("we will delete the private alias for one random other bank account", API1_2_1, DeletePrivateAlias){
      Given("We will use an access token and will set an alias first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      postAPrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user1)
      When("the delete request is sent")
      val deleteReply = deleteThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      And("the Private alias should be null")
      val getReply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterTheDelete : AliasJSON = getReply.body.extractAs[AliasJSON]
      theAliasAfterTheDelete.alias should equal (null)
    }
    Scenario("we will not delete the private alias for a random other bank account due to a missing token", API1_2_1, DeletePrivateAlias){
      Given("We will not use an access token and will set an alias first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      postAPrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user1)
      When("the delete request is sent")
      val deleteReply = deleteThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
      And("the Private alias should not be null")
      val getReply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterTheDelete : AliasJSON = getReply.body.extractAs[AliasJSON]
      theAliasAfterTheDelete.alias should not equal (null)
    }
    Scenario("we will not delete the private alias for a random other bank account because the user does not have enough privileges", API1_2_1, DeletePrivateAlias){
      Given("We will use an access token and will set an alias first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomAlias = randomString(5)
      postAPrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomAlias, user1)
      When("the delete request is sent")
      val deleteReply = deleteThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user3)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
      And("the Private alias should not be null")
      val getReply = getThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      val theAliasAfterTheDelete : AliasJSON = getReply.body.extractAs[AliasJSON]
      theAliasAfterTheDelete.alias should not equal (null)
    }
    Scenario("we will not delete the private alias for a random other bank account because the account does not exist", API1_2_1, DeletePrivateAlias){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomAlias = randomString(5)
      When("the delete request is sent")
      val deleteReply = deleteThePrivateAliasForOneCounterparty(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }
  }

  Feature("We post more information for one specific other bank"){
    Scenario("we will post more information for one random other bank account", API1_2_1, PostMoreInfo){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomInfo = randomString(20)
      val postReply = postMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomInfo, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[SuccessMessage]
      And("the information should be changed")
      val moreInfo = getMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomInfo should equal (moreInfo)
    }

    Scenario("we will not post more information for a random other bank account due to a missing token", API1_2_1, PostMoreInfo){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomInfo = randomString(20)
      When("the request is sent")
      val postReply = postMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomInfo, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the information should not be changed")
      val moreInfo = getMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomInfo should not equal (moreInfo)
    }

    Scenario("we will not post more information for a random other bank account because the user does not have enough privileges", API1_2_1, PostMoreInfo){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomInfo = randomString(20)
      When("the request is sent")
      val postReply = postMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomInfo, user3)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the information should not be changed")
      val moreInfo = getMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomInfo should not equal (moreInfo)
    }

    Scenario("we will not post more information for a random other bank account because the view does not exist", API1_2_1, PostMoreInfo){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomInfo = randomString(20)
      When("the request is sent")
      val postReply = postMoreInfoForOneCounterparty(bankId, bankAccount.id, randomString(5), otherBankAccount.id, randomInfo, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the information should not be changed")
      val moreInfo = getMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomInfo should not equal (moreInfo)
    }

    Scenario("we will not post more information for a random other bank account because the account does not exist", API1_2_1, PostMoreInfo){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomInfo = randomString(20)
      When("the request is sent")
      val postReply = postMoreInfoForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomInfo, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We update the information for one specific other bank"){
    Scenario("we will update the information for one random other bank account", API1_2_1, PutMoreInfo){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomInfo = randomString(20)
      val putReply = updateMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomInfo, user1)
      Then("we should get a 200 code")
      putReply.code should equal (200)
      putReply.body.extractAs[SuccessMessage]
      And("the information should be changed")
      val moreInfo = getMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomInfo should equal (moreInfo)
    }

    Scenario("we will not update the information for a random other bank account due to a missing token", API1_2_1, PutMoreInfo){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomInfo = randomString(20)
      When("the request is sent")
      val putReply = updateMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomInfo, None)
      Then("we should get a 401 code")
      putReply.code should equal (401)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the information should not be changed")
      val moreInfo = getMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomInfo should not equal (moreInfo)
    }

    Scenario("we will not update the information for a random other bank account because the user does not have enough privileges", API1_2_1, PutMoreInfo){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomInfo = randomString(20)
      When("the request is sent")
      val putReply = updateMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomInfo, user3)
      Then("we should get a 403 code")
      putReply.code should equal (403)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the information for a random other bank account because the account does not exist", API1_2_1, PutMoreInfo){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomInfo = randomString(20)
      When("the request is sent")
      val putReply = updateMoreInfoForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomInfo, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete the information for one specific other bank"){
    Scenario("we will delete the information for one random other bank account", API1_2_1, DeleteMoreInfo){
      Given("We will use an access token and will set an info first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomInfo = randomString(20)
      postMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomInfo, user1)
      When("the delete request is sent")
      val deleteReply = deleteMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      And("the info should be null")
      val infoAfterDelete = getMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      infoAfterDelete should equal (null)
    }

    Scenario("we will not delete the information for a random other bank account due to a missing token", API1_2_1, DeleteMoreInfo){
      Given("We will not use an access token and will set an info first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomInfo = randomString(20)
      postMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomInfo, user1)
      When("the delete request is sent")
      val deleteReply = deleteMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
      And("the info should not be null")
      val infoAfterDelete = getMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      infoAfterDelete should not equal (null)
    }

    Scenario("we will not delete the information for a random other bank account because the user does not have enough privileges", API1_2_1, DeleteMoreInfo){
      Given("We will use an access token and will set an info first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomInfo = randomString(20)
      postMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomInfo, user1)
      When("the delete request is sent")
      val deleteReply = deleteMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user3)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
      And("the info should not be null")
      val infoAfterDelete = getMoreInfoForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      infoAfterDelete should not equal (null)
    }

    Scenario("we will not delete the information for a random other bank account because the account does not exist", API1_2_1, DeleteMoreInfo){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomInfo = randomString(20)
      When("the delete request is sent")
      val deleteReply = deleteMoreInfoForOneCounterparty(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }
  }

  Feature("We post the url for one specific other bank"){
    Scenario("we will post the url for one random other bank account", API1_2_1, PostURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomURL = randomString(20)
      val postReply = postUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[SuccessMessage]
      And("the url should be changed")
      val url = getUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomURL should equal (url)
    }

    Scenario("we will not post the url for a random other bank account due to a missing token", API1_2_1, PostURL){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      When("the request is sent")
      val postReply = postUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the url should not be changed")
      val url = getUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomURL should not equal (url)
    }

    Scenario("we will not post the url for a random other bank account because the user does not have enough privileges", API1_2_1, PostURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      When("the request is sent")
      val postReply = postUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the url should not be changed")
      val url = getUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomURL should not equal (url)
    }

    Scenario("we will not post the url for a random other bank account because the view does not exist", API1_2_1, PostURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      When("the request is sent")
      val postReply = postUrlForOneCounterparty(bankId, bankAccount.id, randomString(5), otherBankAccount.id, randomURL, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the url should not be changed")
      val url = getUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomURL should not equal (url)
    }

    Scenario("we will not post the url for a random other bank account because the account does not exist", API1_2_1, PostURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomURL = randomString(20)
      When("the request is sent")
      val postReply = postUrlForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomURL, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We update the url for one specific other bank"){
    Scenario("we will update the url for one random other bank account", API1_2_1, PutURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomURL = randomString(20)
      val putReply = updateUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user1)
      Then("we should get a 200 code")
      putReply.code should equal (200)
      putReply.body.extractAs[SuccessMessage]
      And("the url should be changed")
      val url = getUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomURL should equal (url)
    }

    Scenario("we will not update the url for a random other bank account due to a missing token", API1_2_1, PutURL){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      When("the request is sent")
      val putReply = updateUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, None)
      Then("we should get a 401 code")
      putReply.code should equal (401)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the url should not be changed")
      val url = getUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomURL should not equal (url)
    }

    Scenario("we will not update the url for a random other bank account because the user does not have enough privileges", API1_2_1, PutURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      When("the request is sent")
      val putReply = updateUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user3)
      Then("we should get a 403 code")
      putReply.code should equal (403)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the url for a random other bank account because the account does not exist", API1_2_1, PutURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomURL = randomString(20)
      When("the request is sent")
      val putReply = updateUrlForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomURL, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete the url for one specific other bank"){
    Scenario("we will delete the url for one random other bank account", API1_2_1, DeleteURL){
      Given("We will use an access token and will set an open corporates url first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      postUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user1)
      When("the delete request is sent")
      val deleteReply = deleteUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      And("the url should be null")
      val urlAfterDelete = getUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      urlAfterDelete should equal (null)
    }

    Scenario("we will not delete the url for a random other bank account due to a missing token", API1_2_1, DeleteURL){
      Given("We will not use an access token and will set an open corporates url first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      postUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user1)
      When("the delete request is sent")
      val deleteReply = deleteUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
      And("the url should not be null")
      val urlAfterDelete = getUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      urlAfterDelete should not equal (null)
    }

    Scenario("we will not delete the url for a random other bank account because the user does not have enough privileges", API1_2_1, DeleteURL){
      Given("We will use an access token and will set an open corporates url first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      postUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user1)
      When("the delete request is sent")
      val deleteReply = deleteUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user3)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
      And("the url should not be null")
      val urlAfterDelete = getUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      urlAfterDelete should not equal (null)
    }

    Scenario("we will not delete the url for a random other bank account because the account does not exist", API1_2_1, DeleteURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomURL = randomString(20)
      When("the delete request is sent")
      val deleteReply = deleteUrlForOneCounterparty(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }
  }

  Feature("We post the image url for one specific other bank"){
    Scenario("we will post the image url for one random other bank account", API1_2_1, PostImageURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomImageURL = randomString(20)
      val postReply = postImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomImageURL, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[SuccessMessage]
      And("the image url should be changed")
      val url = getImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomImageURL should equal (url)
    }

    Scenario("we will not post the image url for a random other bank account due to a missing token", API1_2_1, PostImageURL){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomImageURL = randomString(20)
      When("the request is sent")
      val postReply = postImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomImageURL, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the image url should not be changed")
      val url = getImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomImageURL should not equal (url)
    }

    Scenario("we will not post the image url for a random other bank account because the user does not have enough privileges", API1_2_1, PostImageURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomImageURL = randomString(20)
      When("the request is sent")
      val postReply = postImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomImageURL, user3)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the image url should not be changed")
      val url = getImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomImageURL should not equal (url)
    }

    Scenario("we will not post the image url for a random other bank account because the view does not exist", API1_2_1, PostImageURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomImageURL = randomString(20)
      When("the request is sent")
      val postReply = postImageUrlForOneCounterparty(bankId, bankAccount.id, randomString(5), otherBankAccount.id, randomImageURL, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the image url should not be changed")
      val url = getImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomImageURL should not equal (url)
    }

    Scenario("we will not post the image url for a random other bank account because the account does not exist", API1_2_1, PostImageURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomImageURL = randomString(20)
      When("the request is sent")
      val postReply = postImageUrlForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomImageURL, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We update the image url for one specific other bank"){
    Scenario("we will update the image url for one random other bank account", API1_2_1, PutImageURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomImageURL = randomString(20)
      val putReply = updateImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomImageURL, user1)
      Then("we should get a 200 code")
      putReply.code should equal (200)
      putReply.body.extractAs[SuccessMessage]
      And("the image url should be changed")
      val url = getImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomImageURL should equal (url)
    }

    Scenario("we will not update the image url for a random other bank account due to a missing token", API1_2_1, PutImageURL){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomImageURL = randomString(20)
      When("the request is sent")
      val putReply = updateImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomImageURL, None)
      Then("we should get a 400 code")
      putReply.code should equal (401)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the image url should not be changed")
      val url = getImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomImageURL should not equal (url)
    }

    Scenario("we will not update the image url for a random other bank account because the user does not have enough privileges", API1_2_1, PutImageURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomImageURL = randomString(20)
      When("the request is sent")
      val putReply = updateImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomImageURL, user3)
      Then("we should get a 403 code")
      putReply.code should equal (403)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the image url for a random other bank account because the account does not exist", API1_2_1, PutImageURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomImageURL = randomString(20)
      When("the request is sent")
      val putReply = updateImageUrlForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomImageURL, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete the image url for one specific other bank"){
    Scenario("we will delete the image url for one random other bank account", API1_2_1, DeleteImageURL){
      Given("We will use an access token and will set a url first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomImageURL = randomString(20)
      postImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomImageURL, user1)
      When("the delete request is sent")
      val deleteReply = deleteImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      And("the image url should be null")
      val urlAfterDelete = getImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      urlAfterDelete should equal (null)
    }

    Scenario("we will not delete the image url for a random other bank account due to a missing token", API1_2_1, DeleteImageURL){
      Given("We will not use an access token and will set a url first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomImageURL = randomString(20)
      postImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomImageURL, user1)
      When("the delete request is sent")
      val deleteReply = deleteImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
      And("the image url should not be null")
      val urlAfterDelete = getImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      urlAfterDelete should not equal (null)
    }

    Scenario("we will not delete the image url for a random other bank account because the user does not have enough privileges", API1_2_1, DeleteImageURL){
      Given("We will use an access token and will set a url first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomImageURL = randomString(20)
      postImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomImageURL, user1)
      When("the delete request is sent")
      val deleteReply = deleteImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user3)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
      And("the image url should not be null")
      val urlAfterDelete = getImageUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      urlAfterDelete should not equal (null)
    }

    Scenario("we will not delete the image url for a random other bank account because the account does not exist", API1_2_1, DeleteImageURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomImageURL = randomString(20)
      When("the delete request is sent")
      val deleteReply = deleteImageUrlForOneCounterparty(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }
  }

  Feature("We post the open corporates url for one specific other bank"){
    Scenario("we will post the open corporates url for one random other bank account", API1_2_1, PostOpenCorporatesURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomURL = randomString(20)
      val postReply = postOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[SuccessMessage]
      And("the open corporates url should be changed")
      val url = getOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomURL should equal (url)
    }

    Scenario("we will not post the open corporates url for a random other bank account due to a missing token", API1_2_1, PostOpenCorporatesURL){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      When("the request is sent")
      val postReply = postOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the open corporates url should not be changed")
      val url = getOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomURL should not equal (url)
    }

    Scenario("we will not post the open corporates url for a random other bank account because the user does not have enough privileges", API1_2_1, PostOpenCorporatesURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      When("the request is sent")
      val postReply = postOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user3)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the open corporates url should not be changed")
      val url = getOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomURL should not equal (url)
    }

    Scenario("we will not post the open corporates url for a random other bank account because the view does not exist", API1_2_1, PostOpenCorporatesURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      When("the request is sent")
      val postReply = postOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, randomString(5), otherBankAccount.id, randomURL, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the open corporates url should not be changed")
      val url = getOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomURL should not equal (url)
    }

    Scenario("we will not post the open corporates url for a random other bank account because the account does not exist", API1_2_1, PostOpenCorporatesURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomURL = randomString(20)
      When("the request is sent")
      val postReply = postOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomURL, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We update the open corporates url for one specific other bank"){
    Scenario("we will update the open corporates url for one random other bank account", API1_2_1, PutOpenCorporatesURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomURL = randomString(20)
      val putReply = updateOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user1)
      Then("we should get a 200 code")
      putReply.code should equal (200)
      putReply.body.extractAs[SuccessMessage]
      And("the open corporates url should be changed")
      val url = getOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomURL should equal (url)
    }

    Scenario("we will not update the open corporates url for a random other bank account due to a missing token", API1_2_1, PutOpenCorporatesURL){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      When("the request is sent")
      val putReply = updateOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, None)
      Then("we should get a 401 code")
      putReply.code should equal (401)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the open corporates url should not be changed")
      val url = getOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomURL should not equal (url)
    }

    Scenario("we will not update the open corporates url for a random other bank account because the user does not have enough privileges", API1_2_1, PutOpenCorporatesURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      When("the request is sent")
      val putReply = updateOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user3)
      Then("we should get a 403 code")
      putReply.code should equal (403)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the open corporates url for a random other bank account because the account does not exist", API1_2_1, PutOpenCorporatesURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomURL = randomString(20)
      When("the request is sent")
      val putReply = updateOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomURL, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete the open corporates url for one specific other bank"){
    Scenario("we will delete the open corporates url for one random other bank account", API1_2_1, DeleteOpenCorporatesURL){
      Given("We will use an access token and will set an open corporates url first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      postOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user1)
      When("the delete request is sent")
      val deleteReply = deleteOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      And("the open corporates url should be null")
      val urlAfterDelete = getOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      urlAfterDelete should equal (null)
    }

    Scenario("we will not delete the open corporates url for a random other bank account due to a missing token", API1_2_1, DeleteOpenCorporatesURL){
      Given("We will not use an access token and will set an open corporates url first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      postOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user1)
      When("the delete request is sent")
      val deleteReply = deleteOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
      And("the open corporates url should not be null")
      val urlAfterDelete = getOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      urlAfterDelete should not equal (null)
    }

    Scenario("we will not delete the open corporates url for a random other bank account because the user does not have enough privileges", API1_2_1, DeleteOpenCorporatesURL){
      Given("We will use an access token and will set an open corporates url first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomURL = randomString(20)
      postOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomURL, user1)
      When("the delete request is sent")
      val deleteReply = deleteOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user3)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
      And("the open corporates url should not be null")
      val urlAfterDelete = getOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      urlAfterDelete should not equal (null)
    }

    Scenario("we will not delete the open corporates url for a random other bank account because the account does not exist", API1_2_1, DeleteOpenCorporatesURL){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomURL = randomString(20)
      When("the delete request is sent")
      val deleteReply = deleteOpenCorporatesUrlForOneCounterparty(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }
  }

  Feature("We post the corporate location for one specific other bank"){
    Scenario("we will post the corporate location for one random other bank account", API1_2_1, PostCorporateLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[SuccessMessage]
      And("the corporate location should be changed")
      val location = getCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomLoc.latitude should equal (location.latitude)
      randomLoc.longitude should equal (location.longitude)
    }

    Scenario("we will not post the corporate location for a random other bank account due to a missing token", API1_2_1, PostCorporateLocation){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not post the corporate location for one random other bank account because the coordinates don't exist", API1_2_1, PostCorporateLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      var randomLoc = JSONFactory.createLocationPlainJSON(400,200)
      When("the request is sent")
      val postReply = postCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not post the corporate location for a random other bank account because the user does not have enough privileges", API1_2_1, PostCorporateLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user3)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not post the corporate location for a random other bank account because the view does not exist", API1_2_1, PostCorporateLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postCorporateLocationForOneCounterparty(bankId, bankAccount.id, randomString(5), otherBankAccount.id, randomLoc, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not post the corporate location for a random other bank account because the account does not exist", API1_2_1, PostCorporateLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomLoc, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We update the corporate location for one specific other bank"){
    Scenario("we will update the corporate location for one random other bank account", API1_2_1, PutCorporateLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomLoc = randomLocation
      val putReply = updateCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      Then("we should get a 200 code")
      putReply.code should equal (200)
      putReply.body.extractAs[SuccessMessage]
      And("the corporate location should be changed")
      val location = getCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomLoc.latitude should equal (location.latitude)
      randomLoc.longitude should equal (location.longitude)
    }

    Scenario("we will not update the corporate location for one random other bank account because the coordinates don't exist", API1_2_1, PutCorporateLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      var randomLoc = JSONFactory.createLocationPlainJSON(400,200)
      When("the request is sent")
      val putReply = updateCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the corporate location for a random other bank account due to a missing token", API1_2_1, PutCorporateLocation){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val putReply = updateCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, None)
      Then("we should get a 401 code")
      putReply.code should equal (401)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the corporate location for a random other bank account because the user does not have enough privileges", API1_2_1, PutCorporateLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val putReply = updateCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user3)
      Then("we should get a 403 code")
      putReply.code should equal (403)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the corporate location for a random other bank account because the account does not exist", API1_2_1, PutCorporateLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomLoc = randomLocation
      When("the request is sent")
      val putReply = updateCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomLoc, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete the corporate location for one specific other bank"){
    Scenario("we will delete the corporate location for one random other bank account", API1_2_1, DeleteCorporateLocation){
      Given("We will use an access token and will set a corporate location first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      When("the delete request is sent")
      val deleteReply = deleteCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      And("the corporate location should be null")
      val locationAfterDelete = getCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      locationAfterDelete should equal (null)
    }

    Scenario("we will not delete the corporate location for a random other bank account due to a missing token", API1_2_1, DeleteCorporateLocation){
      Given("We will not use an access token and will set a corporate location first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      When("the delete request is sent")
      val deleteReply = deleteCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
      And("the corporate location should not be null")
      val locationAfterDelete = getCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      locationAfterDelete should not equal (null)
    }

    Scenario("we will not delete the corporate location for a random other bank account because the user does not have enough privileges", API1_2_1, DeleteCorporateLocation){
      Given("We will use an access token and will set a corporate location first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      When("the delete request is sent")
      val deleteReply = deleteCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user3)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
      And("the corporate location should not be null")
      val locationAfterDelete = getCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      locationAfterDelete should not equal (null)
    }

    Scenario("we will not delete the corporate location for a random other bank account because the account does not exist", API1_2_1, DeleteCorporateLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomLoc = randomLocation
      When("the delete request is sent")
      val deleteReply = deleteCorporateLocationForOneCounterparty(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }
  }

  Feature("We post the physical location for one specific other bank"){
    Scenario("we will post the physical location for one random other bank account", API1_2_1, PostPhysicalLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[SuccessMessage]
      And("the physical location should be changed")
      val location = getPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomLoc.latitude should equal (location.latitude)
      randomLoc.longitude should equal (location.longitude)
    }

    Scenario("we will not post the physical location for one random other bank account because the coordinates don't exist", API1_2_1, PostPhysicalLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      var randomLoc = JSONFactory.createLocationPlainJSON(400,200)
      When("the request is sent")
      val postReply = postPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not post the physical location for a random other bank account due to a missing token", API1_2_1, PostPhysicalLocation){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not post the physical location for a random other bank account because the user does not have enough privileges", API1_2_1, PostPhysicalLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user3)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not post the physical location for a random other bank account because the view does not exist", API1_2_1, PostPhysicalLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postPhysicalLocationForOneCounterparty(bankId, bankAccount.id, randomString(5), otherBankAccount.id, randomLoc, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not post the physical location for a random other bank account because the account does not exist", API1_2_1, PostPhysicalLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomLoc, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We update the physical location for one specific other bank"){
    Scenario("we will update the physical location for one random other bank account", API1_2_1, PutPhysicalLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomLoc = randomLocation
      val putReply = updatePhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      Then("we should get a 200 code")
      putReply.code should equal (200)
      putReply.body.extractAs[SuccessMessage]
      And("the physical location should be changed")
      val location = getPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      randomLoc.latitude should equal (location.latitude)
      randomLoc.longitude should equal (location.longitude)
    }

    Scenario("we will not update the physical location for one random other bank account because the coordinates don't exist", API1_2_1, PutPhysicalLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      var randomLoc = JSONFactory.createLocationPlainJSON(400,200)
      When("the request is sent")
      val putReply = updatePhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the physical location for a random other bank account due to a missing token", API1_2_1, PutPhysicalLocation){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val putReply = updatePhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, None)
      Then("we should get a 401 code")
      putReply.code should equal (401)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the physical location for a random other bank account because the user does not have enough privileges", API1_2_1, PutPhysicalLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val putReply = updatePhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user3)
      Then("we should get a 403 code")
      putReply.code should equal (403)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the physical location for a random other bank account because the account does not exist", API1_2_1, PutPhysicalLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomLoc = randomLocation
      When("the request is sent")
      val putReply = updatePhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, randomString(5), randomLoc, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete the physical location for one specific other bank"){
    Scenario("we will delete the physical location for one random other bank account", API1_2_1, DeletePhysicalLocation){
      Given("We will use an access token and will set a physical location first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      When("the delete request is sent")
      val deleteReply = deletePhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      And("the physical location should be null")
      val locationAfterDelete = getPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      locationAfterDelete should equal (null)
    }

    Scenario("we will not delete the physical location for a random other bank account due to a missing token", API1_2_1, DeletePhysicalLocation){
      Given("We will not use an access token and will set a physical location first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      When("the delete request is sent")
      val deleteReply = deletePhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
      And("the physical location should not be null")
      val locationAfterDelete = getPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      locationAfterDelete should not equal (null)
    }

    Scenario("we will not delete the physical location for a random other bank account because the user does not have enough privileges", API1_2_1, DeletePhysicalLocation){
      Given("We will use an access token and will set a physical location first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val otherBankAccount = randomCounterparty(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, randomLoc, user1)
      When("the delete request is sent")
      val deleteReply = deletePhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
      And("the physical location should not be null")
      val locationAfterDelete = getPhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, otherBankAccount.id, user1)
      locationAfterDelete should not equal (null)
    }

    Scenario("we will not delete the physical location for a random other bank account because the account does not exist", API1_2_1, DeletePhysicalLocation){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomLoc = randomLocation
      When("the delete request is sent")
      val deleteReply = deletePhysicalLocationForOneCounterparty(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Information about all the transaction"){
    // Scenario("we get all the transactions of one random (private) bank account", API1_2_1, GetTransactions){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent")
      // val reply = getTransactions(bankId,bankAccount.id,view, user1)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val transactions = reply.body.extract[TransactionsJSON]
    // }

    // Scenario("we do not get transactions of one random bank account, because the account doesn't exist", API1_2_1, GetTransactions){
      // Given("We will use an access token")
      // When("the request is sent")
      // val bankId = randomBank
      // val reply = getTransactions(bankId,randomString(5),randomString(5), user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }

    // Scenario("we do not get transactions of one random bank account, because the view doesn't exist", API1_2_1, GetTransactions){
      // Given("We will use an access token")
      // When("the request is sent")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val reply = getTransactions(bankId,bankAccount.id,randomString(5), user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("transactions with params"){
    // import java.util.{Calendar, Date}

    // val defaultFormat = APIUtil.DateWithMsFormat
    // val rollbackFormat = APIUtil.DateWithMsRollbackFormat

    // Scenario("we don't get transactions due to wrong value for obp_sort_direction parameter", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with a wrong value for param obp_sort_direction")
      // val params = ("obp_sort_direction", "foo") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }
    // Scenario("we get all the transactions sorted by ASC", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with the value ASC for param obp_sort_by")
      // val params = ("obp_sort_direction", "ASC") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val transactions = reply.body.extract[TransactionsJSON]
      // And("transactions array should not be empty")
      // transactions.transactions.size should not equal (0)
      // val transaction1 = transactions.transactions(0)
      // val transaction2 = transactions.transactions(1)
      // transaction1.details.completed.before(transaction2.details.completed) should equal(true)
    // }
    // Scenario("we get all the transactions sorted by asc", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with the value asc for param obp_sort_by")
      // val params = ("obp_sort_direction", "asc") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val transactions = reply.body.extract[TransactionsJSON]
      // And("transactions array should not be empty")
      // transactions.transactions.size should not equal (0)
      // val transaction1 = transactions.transactions(0)
      // val transaction2 = transactions.transactions(1)
      // transaction1.details.completed.before(transaction2.details.completed) should equal(true)
    // }
    // Scenario("we get all the transactions sorted by DESC", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with the value DESC for param obp_sort_by")
      // val params = ("obp_sort_direction", "DESC") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val transactions = reply.body.extract[TransactionsJSON]
      // And("transactions array should not be empty")
      // transactions.transactions.size should not equal (0)
      // val transaction1 = transactions.transactions(0)
      // val transaction2 = transactions.transactions(1)
      // transaction1.details.completed.before(transaction2.details.completed) should equal(false)
    // }
    // Scenario("we get all the transactions sorted by desc", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with the value desc for param obp_sort_by")
      // val params = ("obp_sort_direction", "desc") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val transactions = reply.body.extract[TransactionsJSON]
      // And("transactions array should not be empty")
      // transactions.transactions.size should not equal (0)
      // val transaction1 = transactions.transactions(0)
      // val transaction2 = transactions.transactions(1)
      // transaction1.details.completed.before(transaction2.details.completed) should equal(false)

    // }
    // Scenario("we don't get transactions due to wrong value (not a number) for obp_limit parameter", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with a wrong value for param obp_limit")
      // val params = ("obp_limit", "foo") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }
    // Scenario("we don't get transactions due to wrong value (0) for obp_limit parameter", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with a wrong value for param obp_limit")
      // val params = ("obp_limit", "0") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }
    // Scenario("we don't get transactions due to wrong value (-100) for obp_limit parameter", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with a wrong value for param obp_limit")
      // val params = ("obp_limit", "-100") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }
    // Scenario("we get only 5 transactions due to the obp_limit parameter value", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with the value ASC for parameter obp_limit")
      // val params = ("obp_limit", "5") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val transactions = reply.body.extract[TransactionsJSON]
      // And("transactions size should be equal to 5")
      // transactions.transactions.size should equal (5)
    // }
    // Scenario("we don't get transactions due to wrong value for obp_from_date parameter", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with a wrong value for param obp_from_date")
      // val params = ("obp_from_date", "foo") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }
    // Scenario("we get transactions from a previous date with the right format", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with obp_from_date into a proper format")
      // val currentDate = new Date()
      // val calendar = Calendar.getInstance
      // calendar.setTime(currentDate)
      // calendar.add(Calendar.YEAR, -1)
      // val pastDate = calendar.getTime
      // val formatedPastDate = defaultFormat.format(pastDate)
      // val params = ("obp_from_date", formatedPastDate) :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 code")
      // reply.code should equal (200)
      // And("transactions size should not be empty")
      // val transactions = reply.body.extract[TransactionsJSON]
      // transactions.transactions.size should not equal (0)
    // }
    // Scenario("we get transactions from a previous date (obp_from_date) with the fallback format", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with obp_from_date into an accepted format")
      // val currentDate = new Date()
      // val calendar = Calendar.getInstance
      // calendar.setTime(currentDate)
      // calendar.add(Calendar.YEAR, -1)
      // val pastDate = calendar.getTime
      // val formatedPastDate = rollbackFormat.format(pastDate)
      // val params = ("obp_from_date", formatedPastDate) :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 code")
      // reply.code should equal (200)
      // And("transactions size should not be empty")
      // val transactions = reply.body.extract[TransactionsJSON]
      // transactions.transactions.size should not equal (0)
    // }
    // Scenario("we don't get transactions from a date in the future", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with obp_from_date into a proper format")
      // val currentDate = new Date()
      // val calendar = Calendar.getInstance
      // calendar.setTime(currentDate)
      // calendar.add(Calendar.YEAR, 1)
      // val futureDate = calendar.getTime
      // val formatedFutureDate = defaultFormat.format(futureDate)
      // val params = ("obp_from_date", formatedFutureDate) :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 code")
      // reply.code should equal (200)
      // And("transactions size should not be empty")
      // val transactions = reply.body.extract[TransactionsJSON]
      // transactions.transactions.size should equal (0)
    // }
    // Scenario("we don't get transactions due to wrong value for obp_to_date parameter", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with a wrong value for param obp_to_date")
      // val params = ("obp_to_date", "foo") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }
    // Scenario("we get transactions from a previous (obp_to_date) date with the right format", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with obp_to_date into a proper format")
      // val currentDate = new Date()
      // val formatedCurrentDate = defaultFormat.format(currentDate)
      // val params = ("obp_to_date", formatedCurrentDate) :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 code")
      // reply.code should equal (200)
      // And("transactions size should not be empty")
      // val transactions = reply.body.extract[TransactionsJSON]
      // transactions.transactions.size should not equal (0)
    // }
    // Scenario("we get transactions from a previous date with the fallback format", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with obp_to_date into an accepted format")
      // val currentDate = new Date()
      // val formatedCurrentDate = defaultFormat.format(currentDate)
      // val params = ("obp_to_date", formatedCurrentDate) :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 code")
      // reply.code should equal (200)
      // And("transactions size should not be empty")
      // val transactions = reply.body.extract[TransactionsJSON]
      // transactions.transactions.size should not equal (0)
    // }
    // Scenario("we don't get transactions from a date in the past", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with obp_to_date into a proper format")
      // val currentDate = new Date()
      // val calendar = Calendar.getInstance
      // calendar.setTime(currentDate)
      // calendar.add(Calendar.YEAR, -1)
      // val pastDate = calendar.getTime
      // val formatedPastDate = defaultFormat.format(pastDate)
      // val params = ("obp_to_date", formatedPastDate) :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 code")
      // reply.code should equal (200)
      // And("transactions size should be empty")
      // val transactions = reply.body.extract[TransactionsJSON]
      // transactions.transactions.size should equal (0)
    // }
    // Scenario("we don't get transactions due to wrong value (not a number) for obp_offset parameter", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with a wrong value for param obp_offset")
      // val params = ("obp_offset", "foo") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }
    // Scenario("we don't get transactions due to the (2000) for obp_offset parameter", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with a wrong value for param obp_offset")
      // val params = ("obp_offset", "2000") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 code")
      // reply.code should equal (200)
      // And("transactions size should be empty")
      // val transactions = reply.body.extract[TransactionsJSON]
      // transactions.transactions.size should equal (0)
    // }
    // Scenario("we don't get transactions due to wrong value (-100) for obp_offset parameter", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with a wrong value for param obp_offset")
      // val params = ("obp_offset", "-100") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }
    // Scenario("we get only 5 transactions due to the obp_offset parameter value", API1_2_1, GetTransactions, GetTransactionsWithParams){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent with the value ASC for parameter obp_offset")
      // val params = ("obp_offset", "5") :: Nil
      // val reply = getTransactions(bankId,bankAccount.id,view, user1, params)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val transactions = reply.body.extract[TransactionsJSON]
      // And("transactions size should be equal to 5")
      // transactions.transactions.size should equal (5)
    // }
  // }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("Information about a transaction"){
    // Scenario("we get transaction data by using an access token", API1_2_1, GetTransaction){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // val transaction = randomTransaction(bankId, bankAccount.id, view)
      // When("the request is sent")
      // val reply = getTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // reply.body.extract[TransactionJSON]
    // }

    // Scenario("we will not get transaction data due to a missing token", API1_2_1, GetTransaction){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // val transaction = randomTransaction(bankId, bankAccount.id, view)
      // When("the request is sent")
      // val reply = getTransaction(bankId, bankAccount.id, view, transaction.id, None)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }

    // Scenario("we will not get transaction data because user does not have enough privileges", API1_2_1, GetTransaction){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // val transaction = randomTransaction(bankId, bankAccount.id, view)
      // When("the request is sent")
      // val reply = getTransaction(bankId, bankAccount.id, view, transaction.id, user3)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }

    // Scenario("we will not get transaction data because the account does not exist", API1_2_1, GetTransaction){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // val transaction = randomTransaction(bankId, bankAccount.id, view)
      // When("the request is sent")
      // val reply = getTransaction(bankId, randomString(5), view, transaction.id, user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }

    // Scenario("we will not get transaction data because the view does not exist", API1_2_1, GetTransaction){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // val transaction = randomTransaction(bankId, bankAccount.id, view)
      // When("the request is sent")
      // val reply = getTransaction(bankId, bankAccount.id, randomString(5), transaction.id, user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }

    // Scenario("we will not get transaction data because the transaction does not exist", API1_2_1, GetTransaction){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = randomCustomViewPermalink(bankId, bankAccount)
      // When("the request is sent")
      // val reply = getTransaction(bankId, bankAccount.id, view, randomString(5), user1)
      // Then("we should get a 400 code")
      // reply.code should equal (400)
    // }

  // }

  Feature("We get the narrative of one random transaction"){
    Scenario("we will get the narrative of one random transaction", API1_2_1, GetNarrative){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      Then("we should get a 200 code")
      reply.code should equal (200)
      reply.body.extractAs[TransactionNarrativeJSON]
    }

    Scenario("we will not get the narrative of one random transaction due to a missing token", API1_2_1, GetNarrative){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, None)
      Then("we should get a 401 code")
      reply.code should equal (401)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the narrative of one random transaction because the user does not have enough privileges", API1_2_1, GetNarrative){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user3)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the narrative of one random transaction because the view does not exist", API1_2_1, GetNarrative){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getNarrativeForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the narrative of one random transaction because the transaction does not exist", API1_2_1, GetNarrative){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      When("the request is sent")
      val reply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, randomString(5), user1)
      
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We post the narrative for one random transaction"){
    Scenario("we will post the narrative for one random transaction", API1_2_1, PostNarrative){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomNarrative = randomString(20)
      val postReply = postNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomNarrative, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[SuccessMessage]
      And("the narrative should be added")
      val getReply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theNarrativeAfterThePost : TransactionNarrativeJSON = getReply.body.extractAs[TransactionNarrativeJSON]
      randomNarrative should equal (theNarrativeAfterThePost.narrative)
    }

    Scenario("we will not post the narrative for one random transaction due to a missing token", API1_2_1, PostNarrative){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomNarrative = randomString(20)
      When("the request is sent")
      val postReply = postNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomNarrative, None)
      println(s"postReply = $postReply")
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the narrative should not be added")
      val getReply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      println(s"getReply = $getReply")
      val theNarrativeAfterThePost : TransactionNarrativeJSON = getReply.body.extractAs[TransactionNarrativeJSON]
      randomNarrative should not equal (theNarrativeAfterThePost.narrative)
    }

    Scenario("we will not post the narrative for one random transaction because the user does not have enough privileges", API1_2_1, PostNarrative){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomNarrative = randomString(20)
      When("the request is sent")
      val postReply = postNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomNarrative, user3)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the narrative should not be added")
      val getReply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theNarrativeAfterThePost : TransactionNarrativeJSON = getReply.body.extractAs[TransactionNarrativeJSON]
      randomNarrative should not equal (theNarrativeAfterThePost.narrative)
    }

    Scenario("we will not post the narrative for one random transaction because the view does not exist", API1_2_1, PostNarrative){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomNarrative = randomString(20)
      When("the request is sent")
      val postReply = postNarrativeForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, randomNarrative, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the narrative should not be added")
      val getReply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theNarrativeAfterThePost : TransactionNarrativeJSON = getReply.body.extractAs[TransactionNarrativeJSON]
      randomNarrative should not equal (theNarrativeAfterThePost.narrative)
    }

    Scenario("we will not post the narrative for one random transaction because the transaction does not exist", API1_2_1, PostNarrative){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val randomNarrative = randomString(20)
      When("the request is sent")
      val postReply = postNarrativeForOneTransaction(bankId, bankAccount.id, view, randomString(5), randomNarrative, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We update the narrative for one random transaction"){
    Scenario("we will the narrative for one random transaction", API1_2_1, PutNarrative){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomNarrative = randomString(20)
      val putReply = updateNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomNarrative, user1)
      Then("we should get a 200 code")
      putReply.code should equal (200)
      putReply.body.extractAs[SuccessMessage]
      And("the narrative should be changed")
      val getReply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val narrativeAfterThePost : TransactionNarrativeJSON = getReply.body.extractAs[TransactionNarrativeJSON]
      randomNarrative should equal (narrativeAfterThePost.narrative)
    }

    Scenario("we will not update the narrative for one random transaction due to a missing token", API1_2_1, PutNarrative){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomNarrative = randomString(20)
      When("the request is sent")
      val putReply = updateNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomNarrative, None)
      Then("we should get a 401 code")
      putReply.code should equal (401)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the narrative should not be changed")
      val getReply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val narrativeAfterThePost : TransactionNarrativeJSON = getReply.body.extractAs[TransactionNarrativeJSON]
      randomNarrative should not equal (narrativeAfterThePost.narrative)
    }

    Scenario("we will not update the narrative for one random transaction because the user does not have enough privileges", API1_2_1, PutNarrative){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomNarrative = randomString(20)
      When("the request is sent")
      val putReply = updateNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomNarrative, user3)
      Then("we should get a 403 code")
      putReply.code should equal (403)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the narrative should not be changed")
      val getReply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val narrativeAfterThePost : TransactionNarrativeJSON = getReply.body.extractAs[TransactionNarrativeJSON]
      randomNarrative should not equal (narrativeAfterThePost.narrative)
    }

    Scenario("we will not update the narrative for one random transaction because the transaction does not exist", API1_2_1, PutNarrative){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val transactionId = randomString(5)
      val randomNarrative = randomString(20)
      When("the request is sent")
      val putReply = updateNarrativeForOneTransaction(bankId, bankAccount.id, view, transactionId, randomNarrative, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete the narrative for one random transaction"){
    Scenario("we will delete the narrative for one random transaction", API1_2_1, DeleteNarrative){
      Given("We will use an access token and will set a narrative first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomNarrative = randomString(20)
      postNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomNarrative, user1)
      When("the delete request is sent")
      val deleteReply = deleteNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      And("the narrative should be null")
      val getReply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val narrativeAfterTheDelete : TransactionNarrativeJSON = getReply.body.extractAs[TransactionNarrativeJSON]
      narrativeAfterTheDelete.narrative should equal (null)
    }

    Scenario("we will not delete narrative for one random transaction due to a missing token", API1_2_1, DeleteNarrative){
      Given("We will not use an access token and will set a narrative first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomNarrative = randomString(20)
      postNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomNarrative, user1)
      When("the delete request is sent")
      val deleteReply = deleteNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
      And("the public narrative should not be null")
      val getReply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val narrativeAfterTheDelete : TransactionNarrativeJSON = getReply.body.extractAs[TransactionNarrativeJSON]
      narrativeAfterTheDelete.narrative should not equal (null)
    }

    Scenario("we will not delete the narrative for one random transaction because the user does not have enough privileges", API1_2_1, DeleteNarrative){
      Given("We will use an access token and will set a narrative first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomNarrative = randomString(20)
      postNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomNarrative, user1)
      When("the delete request is sent")
      val deleteReply = deleteNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user3)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
      And("the narrative should not be null")
      val getReply = getNarrativeForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val narrativeAfterTheDelete : TransactionNarrativeJSON = getReply.body.extractAs[TransactionNarrativeJSON]
      narrativeAfterTheDelete.narrative should not equal (null)
    }

    Scenario("we will not delete the narrative for one random transaction because the transaction does not exist", API1_2_1, DeleteNarrative){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = SYSTEM_OWNER_VIEW_ID
      val randomNarrative = randomString(20)
      When("the delete request is sent")
      val deleteReply = deleteNarrativeForOneTransaction(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }
  }

  Feature("We get the comments of one random transaction"){
    Scenario("we will get the comments of one random transaction", API1_2_1, GetComments){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getCommentsForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      Then("we should get a 200 code")
      reply.code should equal (200)
      reply.body.extractAs[TransactionCommentsJSON]
    }
    
    Scenario("we will not get the comments of one random transaction due to a missing token", API1_2_1, GetComments){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getCommentsForOneTransaction(bankId, bankAccount.id, view, transaction.id, None)
      Then("we should get a 401 code")
      reply.code should equal (401)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the comments of one random transaction because the user does not have enough privileges", API1_2_1, GetComments){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getCommentsForOneTransaction(bankId, bankAccount.id, view, transaction.id, user3)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the comments of one random transaction because the view does not exist", API1_2_1, GetComments){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getCommentsForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the comments of one random transaction because the transaction does not exist", API1_2_1, GetComments){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      When("the request is sent")
      val reply = getCommentsForOneTransaction(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We post a comment for one random transaction"){
    Scenario("we will post a comment for one random transaction", API1_2_1, PostComment){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomComment = PostTransactionCommentJSON(randomString(20))
      val postReply = postCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomComment, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[TransactionCommentJSON]
      And("the comment should be added")
      val getReply = getCommentsForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theCommentsAfterThePost = getReply.body.extractAs[TransactionCommentsJSON].comments
      val theComment = theCommentsAfterThePost.find(_.value == randomComment.value)
      theComment.nonEmpty should equal (true)
      theComment.get.user should not equal (null)

    }

    Scenario("we will not post a comment for one random transaction due to a missing token", API1_2_1, PostComment){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomComment = PostTransactionCommentJSON(randomString(20))
      When("the request is sent")
      val postReply = postCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomComment, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the comment should not be added")
      val getReply = getCommentsForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theCommentsAfterThePost = getReply.body.extractAs[TransactionCommentsJSON].comments
      val notFound = theCommentsAfterThePost.find(_.value == randomComment.value) match {
        case None => true
        case Some(_) => false
      }
      notFound should equal (true)
    }


    Scenario("we will not post a comment for one random transaction because the user does not have enough privileges", API1_2_1, PostComment){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
       val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomComment = PostTransactionCommentJSON(randomString(20))
      When("the request is sent")
      val postReply = postCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomComment, user3)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the comment should not be added")
      val getReply = getCommentsForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theCommentsAfterThePost = getReply.body.extractAs[TransactionCommentsJSON].comments
      val notFound = theCommentsAfterThePost.find(_.value == randomComment.value) match {
        case None => true
        case Some(_) => false
      }
      notFound should equal (true)
    }

    Scenario("we will not post a comment for one random transaction because the view does not exist", API1_2_1, PostComment){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
       val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomComment = PostTransactionCommentJSON(randomString(20))
      When("the request is sent")
      val postReply = postCommentForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, randomComment, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the comment should not be added")
      val getReply = getCommentsForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theCommentsAfterThePost = getReply.body.extractAs[TransactionCommentsJSON].comments
      val notFound = theCommentsAfterThePost.find(_.value == randomComment.value) match {
        case None => true
        case Some(_) => false
      }
      notFound should equal (true)
    }

    Scenario("we will not post a comment for one random transaction because the transaction does not exist", API1_2_1, PostComment){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomComment = PostTransactionCommentJSON(randomString(20))
      When("the request is sent")
      val postReply = postCommentForOneTransaction(bankId, bankAccount.id, view, randomString(5), randomComment, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete a comment for one random transaction"){
    Scenario("we will delete a comment for one random transaction", API1_2_1, DeleteComment){
      Given("We will use an access token and will set a comment first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomComment = PostTransactionCommentJSON(randomString(20))
      val postedReply = postCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomComment, user1)
      val postedComment = postedReply.body.extractAs[TransactionCommentJSON]
      When("the delete request is sent")
      val deleteReply = deleteCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedComment.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
    }

    Scenario("we will not delete a comment for one random transaction due to a missing token", API1_2_1, DeleteComment){
      Given("We will not use an access token and will set a comment first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomComment = PostTransactionCommentJSON(randomString(20))
      val postedReply = postCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomComment, user1)
      val postedComment = postedReply.body.extractAs[TransactionCommentJSON]
      When("the delete request is sent")
      val deleteReply = deleteCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedComment.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
    }

    Scenario("we will not delete a comment for one random transaction because the user does not have enough privileges", API1_2_1, DeleteComment){
      Given("We will use an access token and will set a comment first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomComment = PostTransactionCommentJSON(randomString(20))
      val postedReply = postCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomComment, user1)
      val postedComment = postedReply.body.extractAs[TransactionCommentJSON]
      When("the delete request is sent")
      val deleteReply = deleteCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedComment.id, user3)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
    }

    Scenario("we will not delete a comment for one random transaction because the user did not post the comment", API1_2_1, DeleteComment){
      Given("We will use an access token and will set a comment first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = CUSTOM_PUBLIC_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomComment = PostTransactionCommentJSON(randomString(20))
      val postedReply = postCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomComment, user2)
      val postedComment = postedReply.body.extractAs[TransactionCommentJSON]
      When("the delete request is sent")
      val deleteReply = deleteCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedComment.id, user3)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }

    // the public view has can_add_comment but not can_delete_comment, so only the poster check lets the poster delete it
    Scenario("we will delete a comment we posted for one random transaction through a view without can_delete_comment", API1_2_1, DeleteComment){
      Given("We will use an access token and will set a comment first through the public view")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = CUSTOM_PUBLIC_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomComment = PostTransactionCommentJSON(randomString(20))
      val postedReply = postCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomComment, user2)
      val postedComment = postedReply.body.extractAs[TransactionCommentJSON]
      When("the poster sends the delete request")
      val deleteReply = deleteCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedComment.id, user2)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
    }

    Scenario("we will not delete a comment for one random transaction because the comment does not exist", API1_2_1, DeleteComment){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the delete request is sent")
      val deleteReply = deleteCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }

    Scenario("we will not delete a comment for one random transaction because the transaction does not exist", API1_2_1, DeleteComment){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomComment = PostTransactionCommentJSON(randomString(20))
      val postedReply = postCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomComment, user1)
      val postedComment = postedReply.body.extractAs[TransactionCommentJSON]
      When("the delete request is sent")
      val deleteReply = deleteCommentForOneTransaction(bankId, bankAccount.id, view, randomString(5), postedComment.id, user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }

    Scenario("we will not delete a comment for one random transaction because the view does not exist", API1_2_1, DeleteComment){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomComment = PostTransactionCommentJSON(randomString(20))
      val postedReply = postCommentForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomComment, user1)
      val postedComment = postedReply.body.extractAs[TransactionCommentJSON]
      When("the delete request is sent")
      val deleteReply = deleteCommentForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, postedComment.id, user1)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
    }
  }
  
  Feature("We get, post and delete a comment for one random transaction - metadata-view"){
    Scenario("we will get,post and delete view(not owner) comment of one random transaction if we set the metedata_view = owner", API1_2_1, MeataViewComment) {
      
      Given("We will use an access token and will set a comment first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val ownerViewId = SYSTEM_OWNER_VIEW_ID
      val notOwnerViewId = getTheRandomView(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, notOwnerViewId)
      
      val randomComment = PostTransactionCommentJSON(randomString(20))
      
      When("post comment request is sent")
      val postedReply = postCommentForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, randomComment, user1)
      val postedComment = postedReply.body.extractAs[TransactionCommentJSON]
      When("get request is sent using notOwnerViewId")
      val replyAfterPost = getCommentsForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyAfterPost.code should equal (200)
      replyAfterPost.body.extractAs[TransactionCommentsJSON]
      
      
      
      When("get request is sent using ownerViewId")
      val replyOwnerAfterPost = getCommentsForOneTransaction(bankId, bankAccount.id, ownerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyOwnerAfterPost.code should equal (200)
      replyOwnerAfterPost.body.extractAs[TransactionCommentsJSON]

      
      replyAfterPost.body should be (replyOwnerAfterPost.body)
      

      When("the delete request is sent")
      val deleteReply = deleteCommentForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, postedComment.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      
      
      
      When("the request is sent using notOwnerviewId")
      val replyAfterDelelte = getCommentsForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyAfterDelelte.code should equal (200)
      replyAfterDelelte.body.extractAs[TransactionCommentsJSON]
      
      When("the request is sent using ownerViewId")
      val replyOwnerAfterDelete = getCommentsForOneTransaction(bankId, bankAccount.id, ownerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyOwnerAfterDelete.code should equal (200)
      replyOwnerAfterDelete.body.extractAs[TransactionCommentsJSON]


      replyAfterDelelte.body should be (replyOwnerAfterDelete.body)
      
      
      replyOwnerAfterPost.body should not be (replyOwnerAfterDelete.body)
      replyAfterDelelte.body should not be (replyAfterPost.body)
      
    }
  }

  Feature("We get the tags of one random transaction"){
    Scenario("we will get the tags of one random transaction", API1_2_1, GetTags){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getTagsForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      Then("we should get a 200 code")
      reply.code should equal (200)
      reply.body.extractAs[TransactionTagsJSON]
    }

    Scenario("we will not get the tags of one random transaction due to a missing token", API1_2_1, GetTags){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getTagsForOneTransaction(bankId, bankAccount.id, view, transaction.id, None)
      Then("we should get a 401 code")
      reply.code should equal (401)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the tags of one random transaction because the user does not have enough privileges", API1_2_1, GetTags){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getTagsForOneTransaction(bankId, bankAccount.id, view, transaction.id, user3)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the tags of one random transaction because the view does not exist", API1_2_1, GetTags){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getTagsForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the tags of one random transaction because the transaction does not exist", API1_2_1, GetTags){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      When("the request is sent")
      val reply = getTagsForOneTransaction(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We post a tag for one random transaction"){
    Scenario("we will post a tag for one random transaction", API1_2_1, PostTag){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomTag = PostTransactionTagJSON(randomString(5))
      val postReply = postTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomTag, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[TransactionTagJSON]
      And("the tag should be added")
      val getReply = getTagsForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theTagsAfterThePost = getReply.body.extractAs[TransactionTagsJSON].tags
      val theTag = theTagsAfterThePost.find(_.value == randomTag.value)
      theTag.nonEmpty should equal (true)
      theTag.get.user should not equal (null)
    }

    Scenario("we will not post a tag for one random transaction due to a missing token", API1_2_1, PostTag){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomTag = PostTransactionTagJSON(randomString(5))
      When("the request is sent")
      val postReply = postTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomTag, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the tag should not be added")
      val getReply = getTagsForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theTagsAfterThePost = getReply.body.extractAs[TransactionTagsJSON].tags
      val notFound = theTagsAfterThePost.find(_.value == randomTag.value) match {
        case None => true
        case Some(_) => false
      }
      notFound should equal (true)
    }

    Scenario("we will not post a tag for one random transaction because the user does not have enough privileges", API1_2_1, PostTag){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
       val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomTag = PostTransactionTagJSON(randomString(5))
      When("the request is sent")
      val postReply = postTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomTag, user3)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the tag should not be added")
      val getReply = getTagsForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theTagsAfterThePost = getReply.body.extractAs[TransactionTagsJSON].tags
      val notFound = theTagsAfterThePost.find(_.value == randomTag.value) match {
        case None => true
        case Some(_) => false
      }
      notFound should equal (true)
    }

    Scenario("we will not post a tag for one random transaction because the view does not exist", API1_2_1, PostTag){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
       val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomTag = PostTransactionTagJSON(randomString(5))
      When("the request is sent")
      val postReply = postTagForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, randomTag, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the tag should not be added")
      val getReply = getTagsForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theTagsAfterThePost = getReply.body.extractAs[TransactionTagsJSON].tags
      val notFound = theTagsAfterThePost.find(_.value == randomTag.value) match {
        case None => true
        case Some(_) => false
      }
      notFound should equal (true)
    }

    Scenario("we will not post a tag for one random transaction because the transaction does not exist", API1_2_1, PostTag){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomTag = PostTransactionTagJSON(randomString(5))
      When("the request is sent")
      val postReply = postTagForOneTransaction(bankId, bankAccount.id, view, randomString(5), randomTag, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete a tag for one random transaction"){
    Scenario("we will delete a tag for one random transaction", API1_2_1, DeleteTag){
      Given("We will use an access token and will set a tag first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomTag = PostTransactionTagJSON(randomString(5))
      val postedReply = postTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomTag, user1)
      val postedTag = postedReply.body.extractAs[TransactionTagJSON]
      When("the delete request is sent")
      val deleteReply = deleteTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedTag.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
    }

    Scenario("we will not delete a tag for one random transaction due to a missing token", API1_2_1, DeleteTag){
      Given("We will not use an access token and will set a tag first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomTag = PostTransactionTagJSON(randomString(5))
      val postedReply = postTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomTag, user1)
      val postedTag = postedReply.body.extractAs[TransactionTagJSON]
      When("the delete request is sent")
      val deleteReply = deleteTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedTag.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
    }

    Scenario("we will not delete a tag for one random transaction because the user does not have enough privileges", API1_2_1, DeleteTag){
      Given("We will use an access token and will set a tag first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomTag = PostTransactionTagJSON(randomString(5))
      val postedReply = postTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomTag, user1)
      val postedTag = postedReply.body.extractAs[TransactionTagJSON]
      When("the delete request is sent")
      val deleteReply = deleteTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedTag.id, user3)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
    }

    Scenario("we will not delete a tag for one random transaction because the user did not post the tag", API1_2_1, DeleteTag){
      Given("We will use an access token and will set a tag first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = CUSTOM_PUBLIC_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomTag = PostTransactionTagJSON(randomString(5))
      val postedReply = postTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomTag, user2)
      val postedTag = postedReply.body.extractAs[TransactionTagJSON]
      When("the delete request is sent")
      val deleteReply = deleteTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedTag.id, user3)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }

    // the public view has can_add_tag but not can_delete_tag, so only the poster check lets the poster delete it
    Scenario("we will delete a tag we posted for one random transaction through a view without can_delete_tag", API1_2_1, DeleteTag){
      Given("We will use an access token and will set a tag first through the public view")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = CUSTOM_PUBLIC_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomTag = PostTransactionTagJSON(randomString(5))
      val postedReply = postTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomTag, user2)
      val postedTag = postedReply.body.extractAs[TransactionTagJSON]
      When("the poster sends the delete request")
      val deleteReply = deleteTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedTag.id, user2)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
    }

    Scenario("we will not delete a tag for one random transaction because the tag does not exist", API1_2_1, DeleteTag){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the delete request is sent")
      val deleteReply = deleteTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }

    Scenario("we will not delete a tag for one random transaction because the transaction does not exist", API1_2_1, DeleteTag){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomTag = PostTransactionTagJSON(randomString(5))
      val postedReply = postTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomTag, user1)
      val postedTag = postedReply.body.extractAs[TransactionTagJSON]
      When("the delete request is sent")
      val deleteReply = deleteTagForOneTransaction(bankId, bankAccount.id, view, randomString(5), postedTag.id, user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }

    Scenario("we will not delete a tag for one random transaction because the view does not exist", API1_2_1, DeleteTag){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomTag = PostTransactionTagJSON(randomString(5))
      val postedReply = postTagForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomTag, user1)
      val postedTag = postedReply.body.extractAs[TransactionTagJSON]
      When("the delete request is sent")
      val deleteReply = deleteTagForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id,  postedTag.id, user1)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
    }
  }

  Feature("We get, post and delete a tag for one random transaction - metadata-view"){
    Scenario("we will get,post and delete view(not owner) Tag of one random transaction if we set the metedata_view = owner", API1_2_1, MeataViewTag) {
      
      Given("We will use an access token and will set a tag first")
      val ownerViewId = SYSTEM_OWNER_VIEW_ID
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val notOwnerViewId = getTheRandomView(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, notOwnerViewId)
      val randomTag = PostTransactionTagJSON(randomString(5))
      
      
      When("post tag request is sent")
      val postedReply = postTagForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, randomTag, user1)
      val postedTag = postedReply.body.extractAs[TransactionTagJSON]
      When("get request is sent using notOwnerViewId")
      val replyAfterPost = getTagsForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyAfterPost.code should equal (200)
      replyAfterPost.body.extractAs[TransactionTagsJSON]
      
      
      When("get request is sent using ownerViewId")
      val replyOwnerAfterPost = getTagsForOneTransaction(bankId, bankAccount.id, ownerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyOwnerAfterPost.code should equal (200)
      replyOwnerAfterPost.body.extractAs[TransactionTagsJSON]

      
      replyAfterPost.body should be (replyOwnerAfterPost.body)
      

      When("the delete request is sent")
      val deleteReply = deleteTagForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, postedTag.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      
      
      
      When("the request is sent using notOwnerviewId")
      val replyAfterDelelte = getTagsForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyAfterDelelte.code should equal (200)
      replyAfterDelelte.body.extractAs[TransactionTagsJSON]
      
      When("the request is sent using ownerViewId")
      val replyOwnerAfterDelete = getTagsForOneTransaction(bankId, bankAccount.id, ownerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyOwnerAfterDelete.code should equal (200)
      replyOwnerAfterDelete.body.extractAs[TransactionTagsJSON]


      replyAfterDelelte.body should be (replyOwnerAfterDelete.body)
      
      
      replyOwnerAfterPost.body should not be (replyOwnerAfterDelete.body)
      replyAfterDelelte.body should not be (replyAfterPost.body)
      
    }
  }
  
  Feature("We get the images of one random transaction"){
    Scenario("we will get the images of one random transaction", API1_2_1, GetImages){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getImagesForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      Then("we should get a 200 code")
      reply.code should equal (200)
      reply.body.extractAs[TransactionImagesJSON]
    }

    Scenario("we will not get the images of one random transaction due to a missing token", API1_2_1, GetImages){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getImagesForOneTransaction(bankId, bankAccount.id, view, transaction.id, None)
      Then("we should get a 401 code")
      reply.code should equal (401)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the images of one random transaction because the user does not have enough privileges", API1_2_1, GetImages){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getImagesForOneTransaction(bankId, bankAccount.id, view, transaction.id, user3)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the images of one random transaction because the view does not exist", API1_2_1, GetImages){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getImagesForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the images of one random transaction because the transaction does not exist", API1_2_1, GetImages){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      When("the request is sent")
      val reply = getImagesForOneTransaction(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We post an image for one random transaction"){
    Scenario("we will post an image for one random transaction", API1_2_1, PostImage){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com")
      val postReply = postImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomImage, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[TransactionImageJSON]
      And("the image should be added")
      val getReply = getImagesForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theImagesAfterThePost = getReply.body.extractAs[TransactionImagesJSON].images
      val theImage = theImagesAfterThePost.find(_.URL == randomImage.URL)
      theImage.nonEmpty should equal (true)
      theImage.get.user should not equal (null)
    }

    Scenario("we will not post an image for one random transaction due to a missing token", API1_2_1, PostImage){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com/"+randomString(5))
      When("the request is sent")
      val postReply = postImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomImage, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the image should not be added")
      val getReply = getImagesForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theImagesAfterThePost = getReply.body.extractAs[TransactionImagesJSON].images
      val notFound = theImagesAfterThePost.find(_.URL == randomImage.URL) match {
        case None => true
        case Some(_) => false
      }
      notFound should equal (true)
    }

    Scenario("we will not post an image for one random transaction because the user does not have enough privileges", API1_2_1, PostImage){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
       val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com")
      When("the request is sent")
      val postReply = postImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomImage, user3)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the image should not be added")
      val getReply = getImagesForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theImagesAfterThePost = getReply.body.extractAs[TransactionImagesJSON].images
      val notFound = theImagesAfterThePost.find(_.URL == randomImage.URL) match {
        case None => true
        case Some(_) => false
      }
      notFound should equal (true)
    }

    Scenario("we will not post an image for one random transaction because the view does not exist", API1_2_1, PostImage){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
       val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com")
      When("the request is sent")
      val postReply = postImageForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, randomImage, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
      And("the image should not be added")
      val getReply = getImagesForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      val theImagesAfterThePost = getReply.body.extractAs[TransactionImagesJSON].images
      val notFound = theImagesAfterThePost.find(_.URL == randomImage.URL) match {
        case None => true
        case Some(_) => false
      }
      notFound should equal (true)
    }

    Scenario("we will not post an image for one random transaction because the transaction does not exist", API1_2_1, PostImage){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com")
      When("the request is sent")
      val postReply = postImageForOneTransaction(bankId, bankAccount.id, view, randomString(5), randomImage, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete an image for one random transaction"){
    Scenario("we will delete an image for one random transaction", API1_2_1, DeleteImage){
      Given("We will use an access token and will set an image first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com")
      val postedReply = postImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomImage, user1)
      val postedImage = postedReply.body.extractAs[TransactionImageJSON]
      When("the delete request is sent")
      val deleteReply = deleteImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedImage.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
    }

    Scenario("we will not delete an image for one random transaction due to a missing token", API1_2_1, DeleteImage){
      Given("We will not use an access token and will set an image first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com")
      val postedReply = postImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomImage, user1)
      val postedImage = postedReply.body.extractAs[TransactionImageJSON]
      When("the delete request is sent")
      val deleteReply = deleteImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedImage.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
    }

    Scenario("we will not delete an image for one random transaction because the user does not have enough privileges", API1_2_1, DeleteImage){
      Given("We will use an access token and will set an image first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com")
      val postedReply = postImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomImage, user1)
      val postedImage = postedReply.body.extractAs[TransactionImageJSON]
      When("the delete request is sent")
      val deleteReply = deleteImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedImage.id, user3)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
    }

    Scenario("we will not delete an image for one random transaction because the user did not post the image", API1_2_1, DeleteImage){
      Given("We will use an access token and will set an image first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = CUSTOM_PUBLIC_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com")
      val postedReply = postImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomImage, user1)
      val postedImage = postedReply.body.extractAs[TransactionImageJSON]
      When("the delete request is sent")
      val deleteReply = deleteImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedImage.id, user3)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }

    // the public view has can_add_image but not can_delete_image, so only the poster check lets the poster delete it
    Scenario("we will delete an image we posted for one random transaction through a view without can_delete_image", API1_2_1, DeleteImage){
      Given("We will use an access token and will set an image first through the public view")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = CUSTOM_PUBLIC_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com")
      val postedReply = postImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomImage, user1)
      val postedImage = postedReply.body.extractAs[TransactionImageJSON]
      When("the poster sends the delete request")
      val deleteReply = deleteImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, postedImage.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
    }

    Scenario("we will not delete an image for one random transaction because the image does not exist", API1_2_1, DeleteImage){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the delete request is sent")
      val deleteReply = deleteImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }

    Scenario("we will not delete an image for one random transaction because the transaction does not exist", API1_2_1, DeleteImage){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com")
      val postedReply = postImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomImage, user1)
      val postedImage = postedReply.body.extractAs[TransactionImageJSON]
      When("the delete request is sent")
      val deleteReply = deleteImageForOneTransaction(bankId, bankAccount.id, view, randomString(5), postedImage.id, user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }

    Scenario("we will not delete an image for one random transaction because the view does not exist", API1_2_1, DeleteImage){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com")
      val postedReply = postImageForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomImage, user1)
      val postedImage = postedReply.body.extractAs[TransactionImageJSON]
      When("the delete request is sent")
      val deleteReply = deleteImageForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, postedImage.id, user1)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
    }
  }
  
  Feature("We get, post and image a image for one random transaction - metadata-view"){
    Scenario("we will get,post and delete view(not owner) iamge of transaction if we set the metedata_view = owner", API1_2_1, MeataViewImage) {
      
      Given("We will use an access token and will set a image first")
      val ownerViewId = SYSTEM_OWNER_VIEW_ID
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val notOwnerViewId = getTheRandomView(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, notOwnerViewId)
      val randomImage = PostTransactionImageJSON(randomString(5),"http://www.mysuperimage.com")
      
      
      When("post image request is sent")
      val postedReply = postImageForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, randomImage, user1)
      val postedImage = postedReply.body.extractAs[TransactionImageJSON]
      When("get request is sent using notOwnerViewId")
      val replyAfterPost = getImagesForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyAfterPost.code should equal (200)
      replyAfterPost.body.extractAs[TransactionImagesJSON]
      
      
      When("get request is sent using ownerViewId")
      val replyOwnerAfterPost = getImagesForOneTransaction(bankId, bankAccount.id, ownerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyOwnerAfterPost.code should equal (200)
      replyOwnerAfterPost.body.extractAs[TransactionImagesJSON]

      
      replyAfterPost.body should be (replyOwnerAfterPost.body)
      

      When("the delete request is sent")
      val deleteReply = deleteImageForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, postedImage.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      
      
      
      When("the request is sent using notOwnerviewId")
      val replyAfterDelelte = getImagesForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyAfterDelelte.code should equal (200)
      replyAfterDelelte.body.extractAs[TransactionImagesJSON]
      
      When("the request is sent using ownerViewId")
      val replyOwnerAfterDelete = getImagesForOneTransaction(bankId, bankAccount.id, ownerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyOwnerAfterDelete.code should equal (200)
      replyOwnerAfterDelete.body.extractAs[TransactionImagesJSON]


      replyAfterDelelte.body should be (replyOwnerAfterDelete.body)
      
      
      replyOwnerAfterPost.body should not be (replyOwnerAfterDelete.body)
      replyAfterDelelte.body should not be (replyAfterPost.body)
      
    }
  }

  Feature("We get the where of one random transaction"){
    Scenario("we will get the where of one random transaction", API1_2_1, GetWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      When("the request is sent")
      val reply = getWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      Then("we should get a 200 code")
      reply.code should equal (200)
    }

    Scenario("we will not get the where of one random transaction due to a missing token", API1_2_1, GetWhere){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      When("the request is sent")
      val reply = getWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, None)
      Then("we should get a 401 code")
      reply.code should equal (401)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the where of one random transaction because the user does not have enough privileges", API1_2_1, GetWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      When("the request is sent")
      val reply = getWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, user3)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the where of one random transaction because the view does not exist", API1_2_1, GetWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      When("the request is sent")
      val reply = getWhereForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the where of one random transaction because the transaction does not exist", API1_2_1, GetWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      When("the request is sent")
      val reply = getWhereForOneTransaction(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We post the where for one random transaction"){
    Scenario("we will post the where for one random transaction", API1_2_1, PostWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      Then("we should get a 201 code")
      postReply.code should equal (201)
      postReply.body.extractAs[SuccessMessage]
      And("the where should be posted")
      val location = getWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1).body.extractAs[TransactionWhereJSON]
      randomLoc.latitude should equal (location.where.latitude)
      randomLoc.longitude should equal (location.where.longitude)
      location.where.user should not equal (null)
    }

    Scenario("we will not post the where for one random transaction because the coordinates don't exist", API1_2_1, PostWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      var randomLoc = JSONFactory.createLocationPlainJSON(400,200)
      When("the request is sent")
      val postReply = postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not post the where for a random transaction due to a missing token", API1_2_1, PostWhere){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, None)
      Then("we should get a 401 code")
      postReply.code should equal (401)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not post the where for a random transaction because the user does not have enough privileges", API1_2_1, PostWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user3)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not post the where for a random transaction because the view does not exist", API1_2_1, PostWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply =  postWhereForOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, randomLoc, user1)
      Then("we should get a 403 code")
      postReply.code should equal (403)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not post the where for a random transaction because the transaction does not exist", API1_2_1, PostWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomLoc = randomLocation
      When("the request is sent")
      val postReply = postWhereForOneTransaction(bankId, bankAccount.id, view, randomString(5), randomLoc, user1)
      Then("we should get a 400 code")
      postReply.code should equal (400)
      And("we should get an error message")
      postReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We update the where for one random transaction"){
    Scenario("we will update the where for one random transaction", API1_2_1, PutWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val randomLoc = randomLocation
      val putReply = updateWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      Then("we should get a 200 code")
      putReply.code should equal (200)
      putReply.body.extractAs[SuccessMessage]
      And("the where should be changed")
      val location = getWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1).body.extractAs[TransactionWhereJSON]
      randomLoc.latitude should equal (location.where.latitude)
      randomLoc.longitude should equal (location.where.longitude)
    }

    Scenario("we will not update the where for one random transaction because the coordinates don't exist", API1_2_1, PutWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      var randomLoc = JSONFactory.createLocationPlainJSON(400,200)
      When("the request is sent")
      val putReply = updateWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the where for a random transaction due to a missing token", API1_2_1, PutWhere){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      var randomLoc = randomLocation
      When("the request is sent")
      val putReply = updateWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, None)
      Then("we should get a 401 code")
      putReply.code should equal (401)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the where for a random transaction because the user does not have enough privileges", API1_2_1, PutWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      When("the request is sent")
      val putReply = updateWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user3)
      Then("we should get a 403 code")
      putReply.code should equal (403)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not update the where for a random transaction because the transaction does not exist", API1_2_1, PutWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomLoc = randomLocation
      When("the request is sent")
      val putReply = updateWhereForOneTransaction(bankId, bankAccount.id, view, randomString(5), randomLoc, user1)
      Then("we should get a 400 code")
      putReply.code should equal (400)
      And("we should get an error message")
      putReply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  Feature("We delete the where for one random transaction"){
    Scenario("we will delete the where for one random transaction", API1_2_1, DeleteWhere){
      Given("We will use an access token and will set a where tag first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      When("the delete request is sent")
      val deleteReply = deleteWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      And("the where should be null")
      val locationAfterDelete = getWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1).body.extractAs[TransactionWhereJSON]
      locationAfterDelete.where should equal (null)
    }

    Scenario("we will not delete the where for a random transaction due to a missing token", API1_2_1, DeleteWhere){
      Given("We will not use an access token and will set a where tag first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      When("the delete request is sent")
      val deleteReply = deleteWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, None)
      Then("we should get a 401 code")
      deleteReply.code should equal (401)
      // And("the where should not be null")
    }

    Scenario("we will not delete the where for a random transaction because the user does not have enough privileges", API1_2_1, DeleteWhere){
      Given("We will use an access token and will set a where tag first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      When("the delete request is sent")
      val deleteReply = deleteWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, user3)
      Then("we should get a 403 code")
      deleteReply.code should equal (403)
      // And("the where should not be null")
    }

    Scenario("we will not delete the where for one random transaction because the user did not post the geo tag", API1_2_1, DeleteWhere){
      Given("We will use an access token and will set a where tag first")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = CUSTOM_PUBLIC_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      When("the delete request is sent")
      val deleteReply = deleteWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, user3)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }

    // the public view has can_add_where_tag but not can_delete_where_tag, so only the poster check lets the poster delete it
    Scenario("we will delete the where we posted for one random transaction through a view without can_delete_where_tag", API1_2_1, DeleteWhere){
      Given("We will use an access token and will set a where tag first through the public view")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = CUSTOM_PUBLIC_VIEW_ID
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      val randomLoc = randomLocation
      postWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, randomLoc, user1)
      When("the poster sends the delete request")
      val deleteReply = deleteWhereForOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
    }

    Scenario("we will not delete the where for a random transaction because the transaction does not exist", API1_2_1, DeleteWhere){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val randomLoc = randomLocation
      When("the delete request is sent")
      val deleteReply = deleteWhereForOneTransaction(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      deleteReply.code should equal (400)
    }
  }
  
  Feature("We get, post and delete a where for one random transaction - metadata-view"){
    Scenario("we will get,post and delete view(not owner) where of one random transaction if we set the metedata_view = owner", API1_2_1, MeataViewWhere) {
      
      Given("We will use an access token and will set a where first")
      val ownerViewId = SYSTEM_OWNER_VIEW_ID
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val notOwnerViewId = getTheRandomView(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, notOwnerViewId)
      val randomWhere = randomLocation
      
      
      When("post where request is sent")
      val postedReply = postWhereForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, randomWhere, user1)
      When("get request is sent using notOwnerViewId")
      val replyAfterPost = getWhereForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyAfterPost.code should equal (200)
      replyAfterPost.body.extractAs[TransactionWhereJSON]
      
      
      When("get request is sent using ownerViewId")
      val replyOwnerAfterPost = getWhereForOneTransaction(bankId, bankAccount.id, ownerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyOwnerAfterPost.code should equal (200)
      replyOwnerAfterPost.body.extractAs[TransactionWhereJSON]

      
      replyAfterPost.body should be (replyOwnerAfterPost.body)
      

      When("the delete request is sent")
      val deleteReply = deleteWhereForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, user1)
      Then("we should get a 204 code")
      deleteReply.code should equal (204)
      
      
      
      When("the request is sent using notOwnerviewId")
      val replyAfterDelelte = getWhereForOneTransaction(bankId, bankAccount.id, notOwnerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyAfterDelelte.code should equal (200)
      replyAfterDelelte.body.extractAs[TransactionWhereJSON]
      
      When("the request is sent using ownerViewId")
      val replyOwnerAfterDelete = getWhereForOneTransaction(bankId, bankAccount.id, ownerViewId, transaction.id, user1)
      Then("we should get a 200 code")
      replyOwnerAfterDelete.code should equal (200)
      replyOwnerAfterDelete.body.extractAs[TransactionWhereJSON]


      replyAfterDelelte.body should be (replyOwnerAfterDelete.body)
      
      
      replyOwnerAfterPost.body should not be (replyOwnerAfterDelete.body)
      replyAfterDelelte.body should not be (replyAfterPost.body)
      
    }
  }

  Feature("We get the other bank account of a transaction "){
    Scenario("we will get the other bank account of a random transaction", API1_2_1, GetTransactionAccount){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getTheCounterpartyOfOneTransaction(bankId, bankAccount.id, view, transaction.id, user1)
      Then("we should get a 200 code")
      reply.code should equal (200)
      val accountJson = reply.body.extractAs[OtherAccountJSON]
      And("some fields should not be empty")
      accountJson.id.nonEmpty should equal (true)
    }

    Scenario("we will not get the other bank account of a random transaction due to a missing token", API1_2_1, GetTransactionAccount){
      Given("We will not use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getTheCounterpartyOfOneTransaction(bankId, bankAccount.id, view, transaction.id, None)
      Then("we should get a 401 code")
      reply.code should equal (401)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get get the other bank account of a random transaction because the user does not have enough privileges", API1_2_1, GetTransactionAccount){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getTheCounterpartyOfOneTransaction(bankId, bankAccount.id, view, transaction.id, user3)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }

    Scenario("we will not get the other bank account of a random transaction because the view does not exist", API1_2_1, GetTransactionAccount){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      val transaction = randomTransaction(bankId, bankAccount.id, view)
      When("the request is sent")
      val reply = getTheCounterpartyOfOneTransaction(bankId, bankAccount.id, randomString(5), transaction.id, user1)
      Then("we should get a 403 code")
      reply.code should equal (403)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message contains (UserNoPermissionAccessView) shouldBe (true)
    }

    Scenario("we will not get get the other bank account of a random transaction because the transaction does not exist", API1_2_1, GetTransactionAccount){
      Given("We will use an access token")
      val bankId = randomBank
      val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      val view = randomCustomViewPermalink(bankId, bankAccount)
      When("the request is sent")
      val reply = getTheCounterpartyOfOneTransaction(bankId, bankAccount.id, view, randomString(5), user1)
      Then("we should get a 400 code")
      reply.code should equal (400)
      And("we should get an error message")
      reply.body.extractAs[ErrorMessage].message.nonEmpty should equal (true)
    }
  }

  // THIS-CODE-IS-COMMENTED-OUT-BECAUSE-IT-IS-UNREACHABLE-IN-OBP-BEFORE-OBPv5.1.0
  // Commented out: every scenario here only exercised endpoints that only OBP versions below v5.1.0 could reach. See docs/OLD_VERSION_ONLY_CODE.md.
  // Feature("We Update Account Label"){
    // Scenario("we will the update label for one random account", API1_2_1, UpdateAccountLabel){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = SYSTEM_OWNER_VIEW_ID
      // When("the request is sent")
      // val randomLabel = randomString(20)
      // val postReply = updateAccountLabel(bankId, bankAccount.id, randomLabel, user1)
      // Then("we should get a 200 code")
      // postReply.code should equal (200)
      // postReply.body.extract[SuccessMessage]
      
      // When("the request is sent")
      // val reply = getPrivateBankAccountDetails(bankId, bankAccount.id, view, user1)
      // Then("we should get a 200 ok code")
      // reply.code should equal (200)
      // val privateAccountDetails = reply.body.extract[ModeratedAccountJSON]
      // And("some fields should not be empty")
      // privateAccountDetails.label should equal (randomLabel)
    // }
    // Scenario("we will not the update label for one random account due to a missing token", API1_2_1, UpdateAccountLabel){
      // Given("We will use an access token")
      // val bankId = randomBank
      // val bankAccount : AccountJSON = randomPrivateAccount(bankId)
      // val view = SYSTEM_OWNER_VIEW_ID
      // When("the request is sent")
      // val randomLabel = randomString(20)
      // val postReply = updateAccountLabel(bankId, bankAccount.id, randomLabel, None)
      // Then("we should get a 401 code")
      // postReply.code should equal (401)
      // And("we should get an error message")
      // postReply.body.extract[ErrorMessage].message.nonEmpty should equal (true)
    // }
  // }


}

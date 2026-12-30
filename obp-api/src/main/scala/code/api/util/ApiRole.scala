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

package code.api.util

import org.json4s._
import code.api.dynamic.endpoint.helper.DynamicEndpointHelper
import code.api.dynamic.entity.helper.DynamicEntityHelper
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.util.{JavaReflectUtils, JsonAble}
import org.json4s.JsonDSL._
import org.json4s.{Formats, JsonAST}

import java.util.concurrent.ConcurrentHashMap

sealed trait ApiRole extends JsonAble {
  val requiresBankId: Boolean
  override def toString() = getClass().getSimpleName

  def & (apiRole: ApiRole): RoleCombination = RoleCombination(this, apiRole)

  override def toJValue(implicit format: Formats): JsonAST.JValue = ("role", this.toString()) ~ ("requires_bank_id", requiresBankId)
}

/**
 * default relation of ApiRoles is or, So: List(role1, role2, role3) is: one of role1, role2 or role3.
 * this type is for and relationship, So: List(role1, role2 & role3) is: role1 or (role2 and role3)
 * @param left
 * @param right
 */
case class RoleCombination(left: ApiRole, right: ApiRole) extends ApiRole{
  val roles: List[ApiRole] = (left, right) match {
    case(l: RoleCombination, r: RoleCombination) => l.roles ::: r.roles
    case(l: RoleCombination, r: ApiRole) => l.roles :+ r
    case(l: ApiRole, r: RoleCombination) => l :: r.roles
    case _ => left :: right :: Nil
  }
  override val requiresBankId: Boolean = roles.exists(_.requiresBankId)
  override def toString() = roles.mkString("(", " and ", ")")
}

object RoleCombination {
  def unapply(role: ApiRole): Option[List[ApiRole]] = role match{
    case andRole: RoleCombination => Option(andRole.roles)
    case _ => None
  }
}

/** API Roles
  *
  * As a convention, Roles should start with one of:
  *
  * Can
  *   Create (in preference to Add)
  *   Get (in preference to Read)
  *   Update
  *   Delete
  *   Maintain
  *   Search
  *   Enable
  *   Disable
  *
  * If requiresBankId is true, its a bank specific Role else applies to all banks.
  *
  */

// Remember to add to the list of roles below


object ApiRole extends MdcLoggable{

  case class CanGetAccountsHeldAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetAccountsHeldAtOneBank: CanGetAccountsHeldAtOneBank = CanGetAccountsHeldAtOneBank()
  case class CanGetAccountsHeldAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAccountsHeldAtAnyBank: CanGetAccountsHeldAtAnyBank = CanGetAccountsHeldAtAnyBank()

  case class CanCreateRegulatedEntity(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateRegulatedEntity = CanCreateRegulatedEntity()
  case class CanDeleteRegulatedEntity(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteRegulatedEntity = CanDeleteRegulatedEntity()

  case class CanSearchWarehouse(requiresBankId: Boolean = false) extends ApiRole
  lazy val canSearchWarehouse = CanSearchWarehouse()

  case class CanSearchWarehouseStatistics(requiresBankId: Boolean = false) extends ApiRole
  lazy val canSearchWarehouseStatistics = CanSearchWarehouseStatistics()

  case class CanSearchMetrics(requiresBankId: Boolean = false) extends ApiRole
  lazy val canSearchMetrics = CanSearchMetrics()

  case class CanGetCustomersAtAllBanks(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCustomersAtAllBanks = CanGetCustomersAtAllBanks()
  
  case class CanGetCustomersMinimalAtAllBanks(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCustomersMinimalAtAllBanks = CanGetCustomersMinimalAtAllBanks()
  
  case class CanGetCustomersAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomersAtOneBank = CanGetCustomersAtOneBank()
  
  // Reading every CRM event (customer name, number and the staff notes) at one bank.
  case class CanGetCrmEvents(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCrmEvents = CanGetCrmEvents()

  case class CanGetCustomersMinimalAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomersMinimalAtOneBank = CanGetCustomersMinimalAtOneBank()
  
  case class CanGetCustomerOverview(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomerOverview = CanGetCustomerOverview()
  
  case class CanGetCustomerOverviewFlat(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomerOverviewFlat = CanGetCustomerOverviewFlat()

  case class CanCreateCustomer(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateCustomer = CanCreateCustomer()


  // TRACE
  case class CanGetSystemLogCacheTrace(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSystemLogCacheTrace = CanGetSystemLogCacheTrace()
  // DEBUG
  case class CanGetSystemLogCacheDebug(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSystemLogCacheDebug = CanGetSystemLogCacheDebug()
  // INFO
  case class CanGetSystemLogCacheInfo(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSystemLogCacheInfo = CanGetSystemLogCacheInfo()
  // WARNING
  case class CanGetSystemLogCacheWarning(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSystemLogCacheWarning = CanGetSystemLogCacheWarning()
  // ERROR
  case class CanGetSystemLogCacheError(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSystemLogCacheError = CanGetSystemLogCacheError()
  // ALL
  case class CanGetSystemLogCacheAll(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSystemLogCacheAll = CanGetSystemLogCacheAll()

  // Calling waitingForGodot, a diagnostic endpoint that delays its response on request.
  case class CanGetWaitingForGodot(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetWaitingForGodot = CanGetWaitingForGodot()

  case class CanUpdateAgentStatusAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateAgentStatusAtAnyBank = CanUpdateAgentStatusAtAnyBank()
  
  case class CanUpdateAgentStatusAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateAgentStatusAtOneBank = CanUpdateAgentStatusAtOneBank()

  case class CanUpdateCustomerEmail(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCustomerEmail = CanUpdateCustomerEmail()

  case class CanUpdateCustomerNumber(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCustomerNumber = CanUpdateCustomerNumber()
  
  case class CanUpdateCustomerMobilePhoneNumber(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCustomerMobilePhoneNumber = CanUpdateCustomerMobilePhoneNumber()  
  
  case class CanUpdateCustomerIdentity(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCustomerIdentity = CanUpdateCustomerIdentity()

  case class CanUpdateCustomerBranch(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCustomerBranch = CanUpdateCustomerBranch()

  case class CanUpdateCustomerData(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCustomerData = CanUpdateCustomerData()

  case class CanUpdateCustomerCreditLimit(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCustomerCreditLimit = CanUpdateCustomerCreditLimit()

  case class CanUpdateCustomerCreditRatingAndSource(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCustomerCreditRatingAndSource = CanUpdateCustomerCreditRatingAndSource()

  case class CanUpdateCustomerCreditRatingAndSourceAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateCustomerCreditRatingAndSourceAtAnyBank = CanUpdateCustomerCreditRatingAndSourceAtAnyBank()

  case class CanCreateCustomerAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateCustomerAtAnyBank = CanCreateCustomerAtAnyBank()
  
  case class CanGetCorrelatedUsersInfo(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCorrelatedUsersInfo = CanGetCorrelatedUsersInfo() 
  
  case class CanGetCorrelatedUsersInfoAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCorrelatedUsersInfoAtAnyBank = CanGetCorrelatedUsersInfoAtAnyBank()

  case class CanCreateUserCustomerLink(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateUserCustomerLink = CanCreateUserCustomerLink()
  
  case class CanDeleteUserCustomerLink(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteUserCustomerLink = CanDeleteUserCustomerLink()
  
  case class CanGetUserCustomerLink(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetUserCustomerLink = CanGetUserCustomerLink()

  case class CanCreateUserCustomerLinkAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateUserCustomerLinkAtAnyBank = CanCreateUserCustomerLinkAtAnyBank()
  
  case class CanGetUserCustomerLinkAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetUserCustomerLinkAtAnyBank = CanGetUserCustomerLinkAtAnyBank()
  
  case class CanDeleteUserCustomerLinkAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteUserCustomerLinkAtAnyBank = CanDeleteUserCustomerLinkAtAnyBank()

  case class CanCreateAccount(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateAccount = CanCreateAccount()

  // Lets the caller give an account number when creating an account, for loading accounts that
  // already have numbers. Without it the bank assigns the number, except on a sandbox instance
  // (allow_sandbox_account_creation=true).
  case class CanCreateAccountWithAccountNumber(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateAccountWithAccountNumber = CanCreateAccountWithAccountNumber()

  case class CanUpdateAccount(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateAccount = CanUpdateAccount()

  case class CanCreateAccountAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateAccountAttributeAtOneBank = CanCreateAccountAttributeAtOneBank()
  
  case class CanUpdateAccountAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateAccountAttribute = CanUpdateAccountAttribute()
  
  case class CanGetAnyUser (requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAnyUser = CanGetAnyUser()

  case class CanVerifyUserCredentials(requiresBankId: Boolean = false) extends ApiRole
  lazy val canVerifyUserCredentials = CanVerifyUserCredentials()

  case class CanCreateAnyTransactionRequest(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateAnyTransactionRequest = CanCreateAnyTransactionRequest()

  // Open Corridor: the bank's own Bank Node (M2M service user) reports Cardano promise
  // evidence back to the PENDING OPEN_CORRIDOR_PROMISE Transaction Request.
  case class CanAttachOpenCorridorPromise(requiresBankId: Boolean = true) extends ApiRole
  lazy val canAttachOpenCorridorPromise = CanAttachOpenCorridorPromise()

  // Operator role for registering each onboarded bank's AMQP broker coordinates
  // (host/port/vhost/credentials) in the per-bank publish registry. Transport
  // registry, not corridor-specific; Open Corridor Interface C is the first consumer.
  // Named per bank and granted per bank: the coordinates decide where one bank's settlement and
  // credit messages are published, so a grant for one bank must not repoint another's. It was
  // declared requiresBankId = false until 2026-09-23, which made a single row cover every bank.
  case class CanConfigureAmqpBankBroker(requiresBankId: Boolean = true) extends ApiRole
  lazy val canConfigureAmqpBankBroker = CanConfigureAmqpBankBroker()

  // Open Corridor: operator role for the settle-pair trigger — nets a bank pair's
  // PENDING promises, posts the net Transaction and enqueues the Interface C messages.
  case class CanSettleOpenCorridor(requiresBankId: Boolean = true) extends ApiRole
  lazy val canSettleOpenCorridor = CanSettleOpenCorridor()

  // Open Corridor: replace a bank's onward routes, the banks on other OBP instances that can be reached through it.
  // Normally held as a Scope by the bank's own Bank Node, which confirms its routes from time to time. The operator
  // grants it to the members that may carry payments between OBP instances.
  case class CanUpdateOnwardRoutes(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateOnwardRoutes = CanUpdateOnwardRoutes()

  // Open Corridor: read and replace a sending bank's routing policy, the hubs its payments may go through and the
  // countries and OBP instances they must not go to. Held by a person at the bank, who sets it in API Manager.
  case class CanGetOpenCorridorRoutingPolicy(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetOpenCorridorRoutingPolicy = CanGetOpenCorridorRoutingPolicy()
  case class CanUpdateOpenCorridorRoutingPolicy(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateOpenCorridorRoutingPolicy = CanUpdateOpenCorridorRoutingPolicy()

  // Operator role for reading the generic message outbox (delivery states,
  // sticky failures) across all outbox types.
  case class CanGetMessageOutbox(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetMessageOutbox = CanGetMessageOutbox()

  // Operator role for re-queuing a STICKY message-outbox row after
  // reconciliation — flips it back to PENDING for the relay to redeliver.
  case class CanRetryMessageOutbox(requiresBankId: Boolean = false) extends ApiRole
  lazy val canRetryMessageOutbox = CanRetryMessageOutbox()

  case class CanAddSocialMediaHandle(requiresBankId: Boolean = true) extends ApiRole
  lazy val canAddSocialMediaHandle = CanAddSocialMediaHandle()

  case class CanGetSocialMediaHandles(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetSocialMediaHandles = CanGetSocialMediaHandles()

  case class CanCreateCustomerAddress(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateCustomerAddress = CanCreateCustomerAddress()

  case class CanDeleteCustomerAddress(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteCustomerAddress = CanDeleteCustomerAddress()

  case class CanGetCustomerAddress(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomerAddress = CanGetCustomerAddress()

  case class CanCreateSandbox(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateSandbox = CanCreateSandbox()

  case class CanGetEntitlementsForAnyUserAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetEntitlementsForAnyUserAtOneBank = CanGetEntitlementsForAnyUserAtOneBank()

  case class CanCreateEntitlementAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateEntitlementAtOneBank = CanCreateEntitlementAtOneBank()
  
  case class CanCreateSystemViewPermission(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateSystemViewPermission = CanCreateSystemViewPermission()
  
  case class CanDeleteSystemViewPermission(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteSystemViewPermission = CanDeleteSystemViewPermission()

  case class CanDeleteEntitlementAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteEntitlementAtOneBank = CanDeleteEntitlementAtOneBank()

  case class CanGetEntitlementsForAnyUserAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetEntitlementsForAnyUserAtAnyBank = CanGetEntitlementsForAnyUserAtAnyBank()

  case class CanGetEntitlementsForOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetEntitlementsForOneBank = CanGetEntitlementsForOneBank()

  case class CanGetEntitlementsForAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetEntitlementsForAnyBank = CanGetEntitlementsForAnyBank()

  case class CanCreateEntitlementAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateEntitlementAtAnyBank = CanCreateEntitlementAtAnyBank()

  case class CanDeleteEntitlementAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteEntitlementAtAnyBank = CanDeleteEntitlementAtAnyBank()

  case class CanGetRolesWithEntitlementCountsAtAllBanks(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetRolesWithEntitlementCountsAtAllBanks = CanGetRolesWithEntitlementCountsAtAllBanks()

  case class CanGetConsumers(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetConsumers = CanGetConsumers()

  case class CanDisableConsumers(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDisableConsumers = CanDisableConsumers()

  case class CanEnableConsumers(requiresBankId: Boolean = false) extends ApiRole
  lazy val canEnableConsumers = CanEnableConsumers()

  case class CanUpdateConsumerRedirectUrl(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateConsumerRedirectUrl = CanUpdateConsumerRedirectUrl()

  case class CanUpdateConsumerLogoUrl(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateConsumerLogoUrl = CanUpdateConsumerLogoUrl()
  case class CanUpdateConsumerCertificate(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateConsumerCertificate = CanUpdateConsumerCertificate()
  case class CanUpdateConsumerName(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateConsumerName = CanUpdateConsumerName()
  case class CanUpdateConsumerGrantTypes(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateConsumerGrantTypes = CanUpdateConsumerGrantTypes()

  case class CanCreateConsumer (requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateConsumer = CanCreateConsumer()

  case class CanGetCurrentConsumer(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCurrentConsumer = CanGetCurrentConsumer()

  case class CanVerifyOidcClient(requiresBankId: Boolean = false) extends ApiRole
  lazy val canVerifyOidcClient = CanVerifyOidcClient()

  case class CanGetOidcClient(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetOidcClient = CanGetOidcClient()

  case class CanGetOidcConsent(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetOidcConsent = CanGetOidcConsent()

  case class CanCreateTestEmail(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateTestEmail = CanCreateTestEmail()

  case class CanCreateTransactionType(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateTransactionType = CanCreateTransactionType()

  case class CanCreateCardsForBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateCardsForBank = CanCreateCardsForBank()

  case class CanUpdateCardsForBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCardsForBank = CanUpdateCardsForBank()

  case class CanDeleteCardsForBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteCardsForBank = CanDeleteCardsForBank()

  case class CanGetCardsForBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCardsForBank = CanGetCardsForBank()

  case class CanCreateCustomerAccountLink(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateCustomerAccountLink = CanCreateCustomerAccountLink()

  case class CanUpdateCustomerAccountLink(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCustomerAccountLink = CanUpdateCustomerAccountLink()

  case class CanDeleteCustomerAccountLink(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteCustomerAccountLink = CanDeleteCustomerAccountLink()

  case class CanGetCustomerAccountLink(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomerAccountLink = CanGetCustomerAccountLink()
  
  case class CanGetCustomerAccountLinks(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomerAccountLinks = CanGetCustomerAccountLinks()

  case class CanCreateCustomerLink(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateCustomerLink = CanCreateCustomerLink()

  case class CanUpdateCustomerLink(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCustomerLink = CanUpdateCustomerLink()

  case class CanDeleteCustomerLink(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteCustomerLink = CanDeleteCustomerLink()

  case class CanGetCustomerLink(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomerLink = CanGetCustomerLink()

  case class CanGetCustomerLinks(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomerLinks = CanGetCustomerLinks()

  case class CanGetInvestigationReport(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetInvestigationReport = CanGetInvestigationReport()

  case class CanCreateBranch(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateBranch = CanCreateBranch()

  case class CanUpdateBranch(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateBranch = CanUpdateBranch()
  
  case class CanCreateBranchAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateBranchAtAnyBank = CanCreateBranchAtAnyBank()

  case class CanDeleteBranch(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteBranch = CanDeleteBranch()

  case class CanDeleteBranchAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteBranchAtAnyBank = CanDeleteBranchAtAnyBank()

  case class CanCreateAtm(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateAtm = CanCreateAtm()  
  
  case class CanDeleteAtm(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteAtm = CanDeleteAtm()

  case class CanDeleteAtmAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteAtmAtAnyBank = CanDeleteAtmAtAnyBank()
  
  case class CanUpdateAtm(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateAtm = CanUpdateAtm()

  case class CanCreateAtmAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateAtmAtAnyBank = CanCreateAtmAtAnyBank()

  case class CanUpdateAtmAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateAtmAtAnyBank = CanUpdateAtmAtAnyBank()

  case class CanCreateCounterparty(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateCounterparty = CanCreateCounterparty()
  
  case class CanCreateCounterpartyAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateCounterpartyAtAnyBank = CanCreateCounterpartyAtAnyBank()

  case class CanDeleteCounterparty(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteCounterparty = CanDeleteCounterparty()
  
  case class CanDeleteCounterpartyAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteCounterpartyAtAnyBank = CanDeleteCounterpartyAtAnyBank()
  
  case class CanGetCounterparty(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCounterparty = CanGetCounterparty() 
  
  case class CanGetCounterpartiesAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCounterpartiesAtAnyBank = CanGetCounterpartiesAtAnyBank()
  
  case class CanGetCounterparties(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCounterparties = CanGetCounterparties()

  case class CanGetApiCollectionsForUser(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetApiCollectionsForUser = CanGetApiCollectionsForUser()

  case class CanGetAllApiCollections(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAllApiCollections = CanGetAllApiCollections()

  case class CanManageFeaturedApiCollections(requiresBankId: Boolean = false) extends ApiRole
  lazy val canManageFeaturedApiCollections = CanManageFeaturedApiCollections()

  case class CanGetCounterpartyAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCounterpartyAtAnyBank = CanGetCounterpartyAtAnyBank()
  
  case class CanCreateProduct(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateProduct = CanCreateProduct()

  case class CanCreateProductAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateProductAtAnyBank = CanCreateProductAtAnyBank()

  case class CanUpdateProductTagsAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateProductTagsAtOneBank = CanUpdateProductTagsAtOneBank()

  case class CanUpdateProductTagsAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateProductTagsAtAnyBank = CanUpdateProductTagsAtAnyBank()

  case class CanCreateAsset(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateAsset = CanCreateAsset()

  // Files: held at a bank or at SYS (the system space). There are deliberately no AtAnyBank versions.
  case class CanCreateFileAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateFileAtOneBank = CanCreateFileAtOneBank()

  case class CanCreatePublicFileAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreatePublicFileAtOneBank = CanCreatePublicFileAtOneBank()

  case class CanGetFileAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetFileAtOneBank = CanGetFileAtOneBank()
  // Sets a file's scan status (pending, clean, rejected), and reads the files of the space that are not clean,
  // so a scanner can fetch what it has to scan. Held by a scanner app as a Scope, or by staff who approve files.
  case class CanUpdateFileScanStatusAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateFileScanStatusAtOneBank = CanUpdateFileScanStatusAtOneBank()

  // Queues a plain-text email to one of the bank's Customers through the message outbox (Send Email to Customer).
  // Held by an application, such as a programme website, as a Scope, to confirm what a Customer did or tell them
  // about a decision.
  case class CanSendEmailToCustomerAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canSendEmailToCustomerAtOneBank = CanSendEmailToCustomerAtOneBank()

  case class CanCreateFxRate(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateFxRate = CanCreateFxRate()

  case class CanCreateFxRateAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateFxRateAtAnyBank = CanCreateFxRateAtAnyBank()

  case class CanCreateBank (requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateBank = CanCreateBank()

  // Changing an existing bank: any bank, or only the bank the Role is held at.
  case class CanUpdateBank (requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateBank = CanUpdateBank()

  case class CanUpdateBankAtOneBank (requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateBankAtOneBank = CanUpdateBankAtOneBank()

  case class CanCreateSettlementAccountAtOneBank (requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateSettlementAccountAtOneBank = CanCreateSettlementAccountAtOneBank()

  // System role for the south-side rail/adapter to deliver the asynchronous UTILITY
  // vend result (e.g. a prepaid-electricity token / receipt) back to OBP. Not bank-scoped — the rail is a
  // trusted system actor, not a per-bank user.
  case class CanCreateUtilityVendResult (requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateUtilityVendResult = CanCreateUtilityVendResult()

  case class CanGetSettlementAccountAtOneBank (requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetSettlementAccountAtOneBank = CanGetSettlementAccountAtOneBank()

  case class CanReadMetrics (requiresBankId: Boolean = false) extends ApiRole
  lazy val canReadMetrics = CanReadMetrics()
  
  case class CanGetMetricsAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetMetricsAtOneBank = CanGetMetricsAtOneBank()

  case class CanGetConfig(requiresBankId: Boolean = false) extends ApiRole
  case class CanGetCacheConfig(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCacheConfig = CanGetCacheConfig()

  case class CanGetCacheInfo(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCacheInfo = CanGetCacheInfo()

  case class CanGetDatabasePoolInfo(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetDatabasePoolInfo = CanGetDatabasePoolInfo()

  case class CanGetMetricsDiagnostics(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetMetricsDiagnostics = CanGetMetricsDiagnostics()

  case class CanCreateMetricsArchiveRun(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateMetricsArchiveRun = CanCreateMetricsArchiveRun()

  case class CanGetSchedulerJobLocks(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSchedulerJobLocks = CanGetSchedulerJobLocks()

  case class CanDeleteSchedulerJobLock(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteSchedulerJobLock = CanDeleteSchedulerJobLock()

  case class CanGetConnectorHealth(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetConnectorHealth = CanGetConnectorHealth()


  case class CanGetCacheNamespaces(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCacheNamespaces = CanGetCacheNamespaces()

  case class CanInvalidateCacheNamespace(requiresBankId: Boolean = false) extends ApiRole
  lazy val canInvalidateCacheNamespace = CanInvalidateCacheNamespace()

  case class CanDeleteCacheNamespace(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteCacheNamespace = CanDeleteCacheNamespace()

  case class CanDeleteCacheKey(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteCacheKey = CanDeleteCacheKey()
  lazy val canGetConfig = CanGetConfig()
  
  case class CanGetAdapterInfo(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAdapterInfo = CanGetAdapterInfo()
  
  case class CanGetAdapterInfoAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetAdapterInfoAtOneBank = CanGetAdapterInfoAtOneBank()
  
  case class CanGetDatabaseInfo(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetDatabaseInfo = CanGetDatabaseInfo()
  
  case class CanGetMigrations(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetMigrations = CanGetMigrations()
  
  case class CanGetCallContext(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCallContext = CanGetCallContext()

  case class CanGetConnectorMetrics(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetConnectorMetrics = CanGetConnectorMetrics()

  case class CanGetConnectorTrace(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetConnectorTrace = CanGetConnectorTrace()

  case class CanGetConfigProps(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetConfigProps = CanGetConfigProps()

  // Telemetry is about the running instance, which belongs to no bank, so the Role is held at the
  // empty bank id. It is separate from CanReadMetrics: JVM and cache figures are not API usage records.
  case class CanGetTelemetry(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetTelemetry = CanGetTelemetry()

  // What has been granted, across all Users and Consumers. CanGetReachableRoles shows only Role names,
  // never who holds them, so it can be given to a code-review service; CanGetAllScopes shows the Consumers too.
  case class CanGetAllScopes(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAllScopes = CanGetAllScopes()

  case class CanGetReachableRoles(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetReachableRoles = CanGetReachableRoles()

  // IP penalties restrict an address on the whole instance, which belongs to no bank, so these
  // Roles are held at the empty bank id.
  case class CanCreateIpPenalty(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateIpPenalty = CanCreateIpPenalty()

  case class CanGetIpPenalties(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetIpPenalties = CanGetIpPenalties()

  case class CanDeleteIpPenalty(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteIpPenalty = CanDeleteIpPenalty()

  // Platform Apps: the Consumers an installation runs as part of its own deployment (Portal, API Manager...).
  case class CanCreatePlatformApp(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreatePlatformApp = CanCreatePlatformApp()

  case class CanGetPlatformApps(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetPlatformApps = CanGetPlatformApps()

  case class CanDeletePlatformApp(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeletePlatformApp = CanDeletePlatformApp()

  // Domain APIs: a space's dynamic endpoints published under a base path of its own. Held at a bank id, or at
  // SYS for the system space, like the other Roles of the dynamic spaces.
  case class CanCreateDomainApi(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateDomainApi = CanCreateDomainApi()

  case class CanGetDomainApis(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetDomainApis = CanGetDomainApis()

  case class CanUpdateDomainApi(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateDomainApi = CanUpdateDomainApi()

  case class CanDeleteDomainApi(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteDomainApi = CanDeleteDomainApi()

  // Dynamic Entity webhooks: requests OBP sends to a URL when records of a Dynamic Entity change. Held at a
  // bank id, or at SYS for the system space, like the other Roles of the dynamic spaces.
  case class CanCreateDynamicEntityWebhook(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateDynamicEntityWebhook = CanCreateDynamicEntityWebhook()

  case class CanGetDynamicEntityWebhooks(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetDynamicEntityWebhooks = CanGetDynamicEntityWebhooks()

  case class CanUpdateDynamicEntityWebhook(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateDynamicEntityWebhook = CanUpdateDynamicEntityWebhook()

  case class CanDeleteDynamicEntityWebhook(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteDynamicEntityWebhook = CanDeleteDynamicEntityWebhook()

  // Dynamic Entity audit chains: tamper-evident records of every change to the records of a Dynamic Entity. Held at a bank id, or at SYS for the system space. There is no Role to stop or delete a chain, because nobody can.
  case class CanCreateDynamicEntityAuditChain(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateDynamicEntityAuditChain = CanCreateDynamicEntityAuditChain()

  case class CanGetDynamicEntityAuditChain(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetDynamicEntityAuditChain = CanGetDynamicEntityAuditChain()

  // Gatey, the OBP AI Gateway: may the caller send requests through it. Held at a bank id for requests about that bank, or at SYS for requests that name no bank. SYS does not cover every bank.
  case class CanUseGatey(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUseGatey = CanUseGatey()

  // The root audit chain covers the chains of every space, so its Roles are held at no bank.
  case class CanGetDynamicEntityAuditRootChain(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetDynamicEntityAuditRootChain = CanGetDynamicEntityAuditRootChain()

  case class CanSealDynamicEntityAuditRootChain(requiresBankId: Boolean = false) extends ApiRole
  lazy val canSealDynamicEntityAuditRootChain = CanSealDynamicEntityAuditRootChain()

  // Data retention: how long a space's resources stay live, legal holds, runs and approvals, and the
  // retention archive. Each Role targets one space: held at a bank id, or at SYS for the system space.
  // See RETENTION_PLAN.md.
  case class CanManageRetentionPolicy(requiresBankId: Boolean = true) extends ApiRole
  lazy val canManageRetentionPolicy = CanManageRetentionPolicy()

  case class CanGetRetentionPolicies(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetRetentionPolicies = CanGetRetentionPolicies()

  case class CanRunRetentionPolicy(requiresBankId: Boolean = true) extends ApiRole
  lazy val canRunRetentionPolicy = CanRunRetentionPolicy()

  case class CanApproveRetentionRun(requiresBankId: Boolean = true) extends ApiRole
  lazy val canApproveRetentionRun = CanApproveRetentionRun()

  case class CanGetRetentionRuns(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetRetentionRuns = CanGetRetentionRuns()

  case class CanManageRetentionHold(requiresBankId: Boolean = true) extends ApiRole
  lazy val canManageRetentionHold = CanManageRetentionHold()

  case class CanGetRetentionArchive(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetRetentionArchive = CanGetRetentionArchive()

  // Shows which Consumers and client IP addresses are sending the most traffic to the instance
  // (TrafficSources). About the instance, so held at the empty bank id. It names Consumers and IP
  // addresses, which is why it is a Role of its own and not part of CanGetTelemetry.
  case class CanGetTrafficSources(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetTrafficSources = CanGetTrafficSources()

  // Reads anonymised usage statistics of the whole instance, so it has no bank id
  case class CanGetPolicyStatistics(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetPolicyStatistics = CanGetPolicyStatistics()

  // Reads how many sign-ins there were each day across the whole instance, so it has no bank id
  case class CanGetUserSignInCounts(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetUserSignInCounts = CanGetUserSignInCounts()

  // Reads how many Users were created each day across the whole instance, so it has no bank id
  case class CanGetUserCounts(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetUserCounts = CanGetUserCounts()

  case class CanGetSignalStats(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSignalStats = CanGetSignalStats()

  // Deleting a channel destroys other users' in-flight messages, so it is a
  // management action, not something any authenticated publisher may do.
  case class CanDeleteSignalChannel(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteSignalChannel = CanDeleteSignalChannel()

  case class CanDeleteEntitlementRequestsAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteEntitlementRequestsAtAnyBank = CanDeleteEntitlementRequestsAtAnyBank()

  case class CanDeleteEntitlementRequestsAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteEntitlementRequestsAtOneBank = CanDeleteEntitlementRequestsAtOneBank()

  case class CanGetEntitlementRequestsAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetEntitlementRequestsAtAnyBank = CanGetEntitlementRequestsAtAnyBank()

  case class CanGetEntitlementRequestsAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetEntitlementRequestsAtOneBank = CanGetEntitlementRequestsAtOneBank()

  case class CanUseAccountFirehoseAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUseAccountFirehoseAtAnyBank = CanUseAccountFirehoseAtAnyBank()
  
  case class CanUseAccountFirehose(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUseAccountFirehose = CanUseAccountFirehose()
  
  case class CanUseCustomerFirehoseAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUseCustomerFirehoseAtAnyBank = CanUseCustomerFirehoseAtAnyBank()

  case class CanUseCustomerFirehose(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUseCustomerFirehose = CanUseCustomerFirehose()

  case class CanReadAggregateMetrics (requiresBankId: Boolean = false) extends ApiRole
  lazy val canReadAggregateMetrics = CanReadAggregateMetrics()

  case class CanCreateScopeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateScopeAtOneBank = CanCreateScopeAtOneBank()

  case class CanCreateScopeAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateScopeAtAnyBank = CanCreateScopeAtAnyBank()

  case class CanDeleteScopeAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteScopeAtAnyBank = CanDeleteScopeAtAnyBank()

  case class CanDeleteScopeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteScopeAtOneBank = CanDeleteScopeAtOneBank()

  case class CanUnlockUser (requiresBankId: Boolean = false) extends ApiRole
  lazy val canUnlockUser = CanUnlockUser()
  
  case class CanLockUser (requiresBankId: Boolean = false) extends ApiRole
  lazy val canLockUser = CanLockUser()
  
  case class CanDeleteUser (requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteUser = CanDeleteUser()

  case class CanValidateUser (requiresBankId: Boolean = false) extends ApiRole
  lazy val canValidateUser = CanValidateUser()
  
  case class CanGetUsersWithAttributes (requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetUsersWithAttributes = CanGetUsersWithAttributes()
  
  case class CanCreateNonPersonalUserAttribute (requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateNonPersonalUserAttribute = CanCreateNonPersonalUserAttribute()
  
  case class CanGetNonPersonalUserAttributes (requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetNonPersonalUserAttributes = CanGetNonPersonalUserAttributes()
  
  case class CanDeleteNonPersonalUserAttribute (requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteNonPersonalUserAttribute = CanDeleteNonPersonalUserAttribute()

  // v6.0.0 User Attribute roles (consistent naming - "user attributes" means non-personal)
  case class CanCreateUserAttribute (requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateUserAttribute = CanCreateUserAttribute()
  
  case class CanGetUserAttributes (requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetUserAttributes = CanGetUserAttributes()
  
  case class CanUpdateUserAttribute (requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateUserAttribute = CanUpdateUserAttribute()
  
  case class CanDeleteUserAttribute (requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteUserAttribute = CanDeleteUserAttribute()

  case class CanReadUserLockedStatus(requiresBankId: Boolean = false) extends ApiRole
  lazy val canReadUserLockedStatus = CanReadUserLockedStatus()

  case class CanUpdateRateLimits(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateRateLimits = CanUpdateRateLimits()

  case class CanCreateRateLimits(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateRateLimits = CanCreateRateLimits()
  
  case class CanDeleteRateLimits(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteRateLimits = CanDeleteRateLimits()

  case class CanCreateCustomerMessage(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateCustomerMessage = CanCreateCustomerMessage()

  case class CanGetCustomerMessages(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomerMessages = CanGetCustomerMessages()

  case class CanReadCallLimits(requiresBankId: Boolean = false) extends ApiRole
  lazy val canReadCallLimits = CanReadCallLimits()

  case class CanGetRateLimits(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetRateLimits = CanGetRateLimits()

  case class CanCheckFundsAvailable (requiresBankId: Boolean = false) extends ApiRole
  lazy val canCheckFundsAvailable = CanCheckFundsAvailable()

  case class CanCreateWebhook(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateWebhook = CanCreateWebhook()

  case class CanCreateSystemAccountNotificationWebhook(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateSystemAccountNotificationWebhook = CanCreateSystemAccountNotificationWebhook()

  case class CanCreateAccountNotificationWebhookAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateAccountNotificationWebhookAtOneBank = CanCreateAccountNotificationWebhookAtOneBank()

  case class CanDeleteSystemAccountNotificationWebhook(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteSystemAccountNotificationWebhook = CanDeleteSystemAccountNotificationWebhook()

  case class CanDeleteAccountNotificationWebhookAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteAccountNotificationWebhookAtOneBank = CanDeleteAccountNotificationWebhookAtOneBank()

  case class CanUpdateWebhook(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateWebhook = CanUpdateWebhook()

  case class CanGetWebhooks(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetWebhooks = CanGetWebhooks()

  case class CanCreateUserAuthContext(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateUserAuthContext = CanCreateUserAuthContext()

  case class CanGetUserAuthContext(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetUserAuthContext = CanGetUserAuthContext()

  case class CanDeleteUserAuthContext(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteUserAuthContext = CanDeleteUserAuthContext()

  // Starting a User Auth Context Update (which emails a challenge to a Customer of the bank). Held either by the
  // App, as a Scope, or by the User, as an Entitlement, always at one bank.
  case class CanCreateUserAuthContextUpdate(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateUserAuthContextUpdate = CanCreateUserAuthContextUpdate()

  case class CanGetTaxResidence(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetTaxResidence = CanGetTaxResidence()

  case class CanCreateTaxResidence(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateTaxResidence = CanCreateTaxResidence()

  case class CanDeleteTaxResidence(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteTaxResidence = CanDeleteTaxResidence()

  case class CanRefreshUser(requiresBankId: Boolean = false) extends ApiRole
  lazy val canRefreshUser = CanRefreshUser()

  case class CanSyncUser(requiresBankId: Boolean = false) extends ApiRole
  lazy val canSyncUser = CanSyncUser()

  case class CanGetAccountApplications(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAccountApplications = CanGetAccountApplications()

  case class CanUpdateAccountApplications(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateAccountApplications = CanUpdateAccountApplications()

  case class CanReadFx(requiresBankId: Boolean = true) extends ApiRole
  lazy val canReadFx = CanReadFx()

  case class CanUpdateProductAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateProductAttribute = CanUpdateProductAttribute()

  case class CanUpdateBankAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateBankAttribute = CanUpdateBankAttribute()

  case class CanUpdateAtmAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateAtmAttribute = CanUpdateAtmAttribute()

  case class CanUpdateAtmAttributeAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateAtmAttributeAtAnyBank = CanUpdateAtmAttributeAtAnyBank()

  case class CanGetBankAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetBankAttribute = CanGetBankAttribute()

  case class CanGetAtmAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetAtmAttribute = CanGetAtmAttribute()

  case class CanGetAtmAttributeAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAtmAttributeAtAnyBank = CanGetAtmAttributeAtAnyBank()

  case class CanGetProductAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetProductAttribute = CanGetProductAttribute()

  case class CanDeleteProductAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteProductAttribute = CanDeleteProductAttribute()

  case class CanDeleteBankAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteBankAttribute = CanDeleteBankAttribute()

  case class CanDeleteAtmAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteAtmAttribute = CanDeleteAtmAttribute()

  case class CanDeleteAtmAttributeAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteAtmAttributeAtAnyBank = CanDeleteAtmAttributeAtAnyBank()

  case class CanCreateProductAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateProductAttribute = CanCreateProductAttribute()

  case class CanCreateBankAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateBankAttribute = CanCreateBankAttribute()

  case class CanCreateAtmAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateAtmAttribute = CanCreateAtmAttribute()

  case class CanCreateAtmAttributeAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateAtmAttributeAtAnyBank = CanCreateAtmAttributeAtAnyBank()

  case class CanUpdateProductFee(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateProductFee = CanUpdateProductFee()

  case class CanGetProductFee(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetProductFee = CanGetProductFee()

  case class CanDeleteProductFee(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteProductFee = CanDeleteProductFee()

  case class CanCreateProductFee(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateProductFee = CanCreateProductFee()

  case class CanMaintainProductCollection(requiresBankId: Boolean = true) extends ApiRole
  lazy val canMaintainProductCollection = CanMaintainProductCollection()

  case class CanCreateApiProduct(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateApiProduct = CanCreateApiProduct()
  case class CanUpdateApiProduct(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateApiProduct = CanUpdateApiProduct()
  case class CanGetApiProduct(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetApiProduct = CanGetApiProduct()
  case class CanDeleteApiProduct(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteApiProduct = CanDeleteApiProduct()
  case class CanCreateApiProductAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateApiProductAttribute = CanCreateApiProductAttribute()
  case class CanUpdateApiProductAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateApiProductAttribute = CanUpdateApiProductAttribute()
  case class CanGetApiProductAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetApiProductAttribute = CanGetApiProductAttribute()
  case class CanDeleteApiProductAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteApiProductAttribute = CanDeleteApiProductAttribute()

  // API Product Subscription roles, held at the product's bank (a billing adapter serving several
  // banks is granted the role at each of them). Developers need none of these for their own
  // consumers: ownership is enforced in the handler. See docs/API_PRODUCT_SUBSCRIPTION_PLAN.md.
  case class CanCreateApiProductSubscriptionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateApiProductSubscriptionAtOneBank = CanCreateApiProductSubscriptionAtOneBank()
  case class CanGetApiProductSubscriptionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetApiProductSubscriptionAtOneBank = CanGetApiProductSubscriptionAtOneBank()
  case class CanUpdateApiProductSubscriptionStatusAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateApiProductSubscriptionStatusAtOneBank = CanUpdateApiProductSubscriptionStatusAtOneBank()
  case class CanDeleteApiProductSubscriptionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteApiProductSubscriptionAtOneBank = CanDeleteApiProductSubscriptionAtOneBank()
  case class CanCreateApiProductSubscriptionAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateApiProductSubscriptionAttributeAtOneBank = CanCreateApiProductSubscriptionAttributeAtOneBank()
  case class CanUpdateApiProductSubscriptionAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateApiProductSubscriptionAttributeAtOneBank = CanUpdateApiProductSubscriptionAttributeAtOneBank()
  case class CanDeleteApiProductSubscriptionAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteApiProductSubscriptionAttributeAtOneBank = CanDeleteApiProductSubscriptionAttributeAtOneBank()

  case class CanCreateSystemView(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateSystemView = CanCreateSystemView()
  case class CanUpdateSystemView(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateSystemView = CanUpdateSystemView()
  case class CanGetSystemView(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSystemView = CanGetSystemView()
  case class CanGetSystemViews(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSystemViews = CanGetSystemViews()
  case class CanDeleteSystemView(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteSystemView = CanDeleteSystemView()

  case class CanGetCustomViews(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCustomViews = CanGetCustomViews()
  // reads custom views at the one bank the Entitlement names
  case class CanGetCustomViewsAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomViewsAtOneBank = CanGetCustomViewsAtOneBank()

  case class CanCreateCustomView(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateCustomView = CanCreateCustomView()

  case class CanGetRegulatedEntityAttribute(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetRegulatedEntityAttribute = CanGetRegulatedEntityAttribute()

  case class CanGetRegulatedEntityAttributes(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetRegulatedEntityAttributes = CanGetRegulatedEntityAttributes()

  case class CanCreateRegulatedEntityAttribute(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateRegulatedEntityAttribute = CanCreateRegulatedEntityAttribute()

  case class CanUpdateRegulatedEntityAttribute(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateRegulatedEntityAttribute = CanUpdateRegulatedEntityAttribute()

  case class CanDeleteRegulatedEntityAttribute(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteRegulatedEntityAttribute = CanDeleteRegulatedEntityAttribute()

  // Roles to manage the several certificates a Regulated Entity may hold
  case class CanCreateRegulatedEntityCertificate(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateRegulatedEntityCertificate = CanCreateRegulatedEntityCertificate()

  case class CanGetRegulatedEntityCertificates(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetRegulatedEntityCertificates = CanGetRegulatedEntityCertificates()

  case class CanDeleteRegulatedEntityCertificate(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteRegulatedEntityCertificate = CanDeleteRegulatedEntityCertificate()

  case class CanGetCounterpartyAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCounterpartyAttribute = CanGetCounterpartyAttribute()

  case class CanGetCounterpartyAttributes(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCounterpartyAttributes = CanGetCounterpartyAttributes()

  // A Counterparty Attribute belongs to one bank's account, and adapter info is asked for one bank,
  // so these Roles name a bank like every other attribute Role does (CanCreateProductAttribute,
  // CanCreateAtmAttribute and the rest). They were declared requiresBankId = false, which meant a
  // single Entitlement row authorised them at every bank however the endpoint was addressed.
  // Existing grants are NOT migrated: an Entitlement held at the system scope stops authorising
  // these endpoints, and an operator grants the Role again at the banks that need it. The release
  // note of 23/09/2026 says so, and ANY_BANK_ROLE_REMOVAL_PLAN.md has the reasoning.
  case class CanCreateCounterpartyAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateCounterpartyAttribute = CanCreateCounterpartyAttribute()

  case class CanUpdateCounterpartyAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCounterpartyAttribute = CanUpdateCounterpartyAttribute()

  case class CanDeleteCounterpartyAttribute(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteCounterpartyAttribute = CanDeleteCounterpartyAttribute()


  case class CanGetMethodRoutings(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetMethodRoutings = CanGetMethodRoutings()

  case class CanCreateMethodRouting(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateMethodRouting = CanCreateMethodRouting()

  case class CanUpdateMethodRouting(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateMethodRouting = CanUpdateMethodRouting()

  case class CanDeleteMethodRouting(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteMethodRouting = CanDeleteMethodRouting()

  case class CanCreateHistoricalTransaction(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateHistoricalTransaction = CanCreateHistoricalTransaction()

  case class CanGetWebUiProps(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetWebUiProps = CanGetWebUiProps()

  case class CanCreateWebUiProps(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateWebUiProps = CanCreateWebUiProps()

  case class CanDeleteWebUiProps(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteWebUiProps = CanDeleteWebUiProps()

  case class CanGetViewPermissionsAtAllBanks(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetViewPermissionsAtAllBanks = CanGetViewPermissionsAtAllBanks()

  case class CanCreateAbacRule(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateAbacRule = CanCreateAbacRule()

  case class CanGetAbacRule(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAbacRule = CanGetAbacRule()

  case class CanUpdateAbacRule(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateAbacRule = CanUpdateAbacRule()

  case class CanDeleteAbacRule(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteAbacRule = CanDeleteAbacRule()

  case class CanExecuteAbacRule(requiresBankId: Boolean = false) extends ApiRole
  lazy val canExecuteAbacRule = CanExecuteAbacRule()

  // Mandate roles (bank-level)
  case class CanCreateMandate(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateMandate = CanCreateMandate()
  case class CanGetMandate(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetMandate = CanGetMandate()
  case class CanUpdateMandate(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateMandate = CanUpdateMandate()
  case class CanDeleteMandate(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteMandate = CanDeleteMandate()

  // Mandate Provision roles (bank-level)
  case class CanCreateMandateProvision(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateMandateProvision = CanCreateMandateProvision()
  case class CanGetMandateProvision(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetMandateProvision = CanGetMandateProvision()
  case class CanUpdateMandateProvision(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateMandateProvision = CanUpdateMandateProvision()
  case class CanDeleteMandateProvision(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteMandateProvision = CanDeleteMandateProvision()

  // Signatory Panel roles (bank-level)
  case class CanCreateSignatoryPanel(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateSignatoryPanel = CanCreateSignatoryPanel()
  case class CanGetSignatoryPanel(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetSignatoryPanel = CanGetSignatoryPanel()
  case class CanUpdateSignatoryPanel(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateSignatoryPanel = CanUpdateSignatoryPanel()
  case class CanDeleteSignatoryPanel(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteSignatoryPanel = CanDeleteSignatoryPanel()

  // The Definition Roles gate a Dynamic Entity's definition (its schema and flags), as opposed to the
  // Record Roles (CanCreateDynamicEntityRecord_<Entity> and friends), which gate its rows. Each one is
  // granted at a bank id or at DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID (SYS) for the system space, and none
  // reaches every bank at once. They replace the System, BankLevel and AnyBankLevel variants; stored
  // grants of those were renamed by MigrationOfDynamicEntityRoleNames.renameDefinitionRolesEverywhere.
  case class CanCreateDynamicEntityDefinition(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateDynamicEntityDefinition = CanCreateDynamicEntityDefinition()

  case class CanUpdateDynamicEntityDefinition(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateDynamicEntityDefinition = CanUpdateDynamicEntityDefinition()

  case class CanDeleteDynamicEntityDefinition(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteDynamicEntityDefinition = CanDeleteDynamicEntityDefinition()

  case class CanGetDynamicEntityDefinitions(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetDynamicEntityDefinitions = CanGetDynamicEntityDefinitions()

  case class CanDeleteCascadeDynamicEntityDefinition(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteCascadeDynamicEntityDefinition = CanDeleteCascadeDynamicEntityDefinition()

  case class CanBackupDynamicEntityDefinition(requiresBankId: Boolean = true) extends ApiRole
  lazy val canBackupDynamicEntityDefinition = CanBackupDynamicEntityDefinition()

  case class CanGetDynamicEntityDiagnostics(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetDynamicEntityDiagnostics = CanGetDynamicEntityDiagnostics()

  case class CanCleanupOrphanedDynamicEntityRecords(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCleanupOrphanedDynamicEntityRecords = CanCleanupOrphanedDynamicEntityRecords()

  case class CanGetDynamicEntityReferenceTypes(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetDynamicEntityReferenceTypes = CanGetDynamicEntityReferenceTypes()

  case class CanGetDynamicEndpoint(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetDynamicEndpoint = CanGetDynamicEndpoint()

  case class CanGetDynamicEndpoints(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetDynamicEndpoints = CanGetDynamicEndpoints()

  case class CanGetBankLevelDynamicEndpoint(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetBankLevelDynamicEndpoint = CanGetBankLevelDynamicEndpoint()

  case class CanGetBankLevelDynamicEndpoints(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetBankLevelDynamicEndpoints = CanGetBankLevelDynamicEndpoints()

  case class CanCreateDynamicEndpoint(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateDynamicEndpoint = CanCreateDynamicEndpoint()

  case class CanCreateBankLevelDynamicEndpoint(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateBankLevelDynamicEndpoint = CanCreateBankLevelDynamicEndpoint()

  case class CanUpdateDynamicEndpoint(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateDynamicEndpoint = CanUpdateDynamicEndpoint()

  case class CanUpdateBankLevelDynamicEndpoint(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateBankLevelDynamicEndpoint = CanUpdateBankLevelDynamicEndpoint()

  case class CanDeleteDynamicEndpoint(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteDynamicEndpoint = CanDeleteDynamicEndpoint()

  case class CanDeleteBankLevelDynamicEndpoint(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteBankLevelDynamicEndpoint = CanDeleteBankLevelDynamicEndpoint()

  case class CanCreateResetPasswordUrl(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateResetPasswordUrl = CanCreateResetPasswordUrl()

  case class CanAddKycCheck(requiresBankId: Boolean = true) extends ApiRole
  lazy val canAddKycCheck = CanAddKycCheck()

  case class CanAddKycDocument(requiresBankId: Boolean = true) extends ApiRole
  lazy val canAddKycDocument = CanAddKycDocument()

  case class CanAddKycMedia(requiresBankId: Boolean = true) extends ApiRole
  lazy val canAddKycMedia = CanAddKycMedia()

  case class CanAddKycStatus(requiresBankId: Boolean = true) extends ApiRole
  lazy val canAddKycStatus = CanAddKycStatus()

  case class CanGetAnyKycChecks(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAnyKycChecks = CanGetAnyKycChecks()

  case class CanGetAnyKycDocuments(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAnyKycDocuments = CanGetAnyKycDocuments()

  case class CanGetAnyKycMedia(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAnyKycMedia = CanGetAnyKycMedia()

  case class CanGetAnyKycStatuses(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAnyKycStatuses = CanGetAnyKycStatuses()

  case class CanCreateDirectDebitAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateDirectDebitAtOneBank = CanCreateDirectDebitAtOneBank()

  case class CanCreateStandingOrderAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateStandingOrderAtOneBank = CanCreateStandingOrderAtOneBank()

  case class CanCreateCustomerAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateCustomerAttributeAtOneBank = CanCreateCustomerAttributeAtOneBank()

  case class CanCreateCustomerAttributeAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateCustomerAttributeAtAnyBank = CanCreateCustomerAttributeAtAnyBank()

  case class CanUpdateCustomerAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateCustomerAttributeAtOneBank = CanUpdateCustomerAttributeAtOneBank()

  case class CanUpdateCustomerAttributeAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateCustomerAttributeAtAnyBank = CanUpdateCustomerAttributeAtAnyBank()

  case class CanDeleteCustomerAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteCustomerAttributeAtOneBank = CanDeleteCustomerAttributeAtOneBank()

  case class CanDeleteCustomerAttributeAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteCustomerAttributeAtAnyBank = CanDeleteCustomerAttributeAtAnyBank()

  case class CanGetCustomerAttributesAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomerAttributesAtOneBank = CanGetCustomerAttributesAtOneBank()

  case class CanGetCustomerAttributesAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCustomerAttributesAtAnyBank = CanGetCustomerAttributesAtAnyBank()

  case class CanGetCustomerAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomerAttributeAtOneBank = CanGetCustomerAttributeAtOneBank()

  case class CanGetCustomerAttributeAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetCustomerAttributeAtAnyBank = CanGetCustomerAttributeAtAnyBank()

  case class CanCreateTransactionAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateTransactionAttributeAtOneBank = CanCreateTransactionAttributeAtOneBank()

  case class CanUpdateTransactionAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateTransactionAttributeAtOneBank = CanUpdateTransactionAttributeAtOneBank()

  case class CanGetTransactionAttributesAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetTransactionAttributesAtOneBank = CanGetTransactionAttributesAtOneBank()

  case class CanGetTransactionAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetTransactionAttributeAtOneBank = CanGetTransactionAttributeAtOneBank()

  case class CanCreateTransactionRequestAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateTransactionRequestAttributeAtOneBank = CanCreateTransactionRequestAttributeAtOneBank()

  case class CanUpdateTransactionRequestAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateTransactionRequestAttributeAtOneBank = CanUpdateTransactionRequestAttributeAtOneBank()

  case class CanGetTransactionRequestAttributesAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetTransactionRequestAttributesAtOneBank = CanGetTransactionRequestAttributesAtOneBank()

  case class CanGetTransactionRequestAttributeAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetTransactionRequestAttributeAtOneBank = CanGetTransactionRequestAttributeAtOneBank()

  case class CanGetTransactionRequestAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetTransactionRequestAtAnyBank = CanGetTransactionRequestAtAnyBank()

  case class CanGetTransactionRequestAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetTransactionRequestAtOneBank = CanGetTransactionRequestAtOneBank()

  case class CanUpdateTransactionRequestStatusAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateTransactionRequestStatusAtAnyBank = CanUpdateTransactionRequestStatusAtAnyBank()

  case class CanUpdateTransactionRequestStatusAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateTransactionRequestStatusAtOneBank = CanUpdateTransactionRequestStatusAtOneBank()

  case class CanGetDoubleEntryTransactionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetDoubleEntryTransactionAtOneBank = CanGetDoubleEntryTransactionAtOneBank()

  case class CanGetDoubleEntryTransactionAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetDoubleEntryTransactionAtAnyBank = CanGetDoubleEntryTransactionAtAnyBank()

  case class CanReadResourceDoc(requiresBankId: Boolean = false) extends ApiRole
  lazy val canReadResourceDoc = CanReadResourceDoc()

  case class CanReadStaticResourceDoc(requiresBankId: Boolean = false) extends ApiRole
  lazy val canReadStaticResourceDoc = CanReadStaticResourceDoc()

  case class CanReadDynamicResourceDocsAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canReadDynamicResourceDocsAtOneBank = CanReadDynamicResourceDocsAtOneBank()

  case class CanReadGlossary(requiresBankId: Boolean = false) extends ApiRole
  lazy val canReadGlossary = CanReadGlossary()

  // Dynamic Glossary Items are system level, like the static Glossary they are merged into.
  case class CanCreateGlossaryItem(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateGlossaryItem = CanCreateGlossaryItem()
  case class CanUpdateGlossaryItem(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateGlossaryItem = CanUpdateGlossaryItem()
  case class CanDeleteGlossaryItem(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteGlossaryItem = CanDeleteGlossaryItem()

  case class CanCreateCustomerAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateCustomerAttributeDefinitionAtOneBank = CanCreateCustomerAttributeDefinitionAtOneBank()

  case class CanDeleteCustomerAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteCustomerAttributeDefinitionAtOneBank = CanDeleteCustomerAttributeDefinitionAtOneBank()

  case class CanGetCustomerAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCustomerAttributeDefinitionAtOneBank = CanGetCustomerAttributeDefinitionAtOneBank()

  case class CanCreateAccountAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateAccountAttributeDefinitionAtOneBank = CanCreateAccountAttributeDefinitionAtOneBank()

  case class CanDeleteAccountAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteAccountAttributeDefinitionAtOneBank = CanDeleteAccountAttributeDefinitionAtOneBank()

  case class CanGetAccountAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetAccountAttributeDefinitionAtOneBank = CanGetAccountAttributeDefinitionAtOneBank()

  case class CanDeleteProductAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteProductAttributeDefinitionAtOneBank = CanDeleteProductAttributeDefinitionAtOneBank()

  case class CanGetProductAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetProductAttributeDefinitionAtOneBank = CanGetProductAttributeDefinitionAtOneBank()

  case class CanCreateProductAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateProductAttributeDefinitionAtOneBank = CanCreateProductAttributeDefinitionAtOneBank()

  case class CanCreateBankAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateBankAttributeDefinitionAtOneBank = CanCreateBankAttributeDefinitionAtOneBank()

  case class CanCreateTransactionAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateTransactionAttributeDefinitionAtOneBank = CanCreateTransactionAttributeDefinitionAtOneBank()

  case class CanDeleteTransactionAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteTransactionAttributeDefinitionAtOneBank = CanDeleteTransactionAttributeDefinitionAtOneBank()

  case class CanGetTransactionAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetTransactionAttributeDefinitionAtOneBank = CanGetTransactionAttributeDefinitionAtOneBank()

  case class CanCreateTransactionRequestAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateTransactionRequestAttributeDefinitionAtOneBank = CanCreateTransactionRequestAttributeDefinitionAtOneBank()

  case class CanDeleteTransactionRequestAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteTransactionRequestAttributeDefinitionAtOneBank = CanDeleteTransactionRequestAttributeDefinitionAtOneBank()

  case class CanGetTransactionRequestAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetTransactionRequestAttributeDefinitionAtOneBank = CanGetTransactionRequestAttributeDefinitionAtOneBank()

  case class CanGetCardAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetCardAttributeDefinitionAtOneBank = CanGetCardAttributeDefinitionAtOneBank()

  case class CanDeleteCardAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteCardAttributeDefinitionAtOneBank = CanDeleteCardAttributeDefinitionAtOneBank()

  case class CanCreateCardAttributeDefinitionAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateCardAttributeDefinitionAtOneBank = CanCreateCardAttributeDefinitionAtOneBank()

  case class CanDeleteTransactionCascade(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteTransactionCascade = CanDeleteTransactionCascade()

  case class CanDeleteAccountCascade(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteAccountCascade = CanDeleteAccountCascade()

  case class CanDeleteBankCascade(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteBankCascade = CanDeleteBankCascade()

  case class CanDeleteProductCascade(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteProductCascade = CanDeleteProductCascade()

  case class CanDeleteCustomerCascade(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteCustomerCascade = CanDeleteCustomerCascade()

  case class CanGetConnectorEndpoint(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetConnectorEndpoint = CanGetConnectorEndpoint()

  case class CanCreateJsonSchemaValidation(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateJsonSchemaValidation = CanCreateJsonSchemaValidation()

  case class CanUpdateJsonSchemaValidation(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateJsonSchemaValidation = CanUpdateJsonSchemaValidation()

  case class CanDeleteJsonSchemaValidation(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteJsonSchemaValidation = CanDeleteJsonSchemaValidation()

  case class CanGetJsonSchemaValidation(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetJsonSchemaValidation = CanGetJsonSchemaValidation()

  case class CanCreateAuthenticationTypeValidation(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateAuthenticationTypeValidation = CanCreateAuthenticationTypeValidation()

  case class CanUpdateAuthenticationTypeValidation(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateAuthenticationTypeValidation = CanUpdateAuthenticationTypeValidation()

  case class CanDeleteAuthenticationValidation(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteAuthenticationValidation = CanDeleteAuthenticationValidation()

  case class CanGetAuthenticationTypeValidation(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAuthenticationTypeValidation = CanGetAuthenticationTypeValidation()

  case class CanCreateConnectorMethod(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateConnectorMethod = CanCreateConnectorMethod()

  case class CanGetConnectorMethod(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetConnectorMethod = CanGetConnectorMethod()

  case class CanUpdateConnectorMethod(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateConnectorMethod = CanUpdateConnectorMethod()

  case class CanGetAllConnectorMethods(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAllConnectorMethods = CanGetAllConnectorMethods()

  case class CanGetSystemConnectorMethodNames(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSystemConnectorMethodNames = CanGetSystemConnectorMethodNames()

  case class CanGetConnectorNames(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetConnectorNames = CanGetConnectorNames()

  case class CanCreateDynamicResourceDoc(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateDynamicResourceDoc = CanCreateDynamicResourceDoc()

  case class CanUpdateDynamicResourceDoc(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateDynamicResourceDoc = CanUpdateDynamicResourceDoc()

  case class CanGetDynamicResourceDoc(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetDynamicResourceDoc = CanGetDynamicResourceDoc()

  case class CanGetAllDynamicResourceDocs(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAllDynamicResourceDocs = CanGetAllDynamicResourceDocs()

  case class CanDeleteDynamicResourceDoc(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteDynamicResourceDoc = CanDeleteDynamicResourceDoc()

  case class CanCreateBankLevelDynamicResourceDoc(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateBankLevelDynamicResourceDoc = CanCreateBankLevelDynamicResourceDoc()

  case class CanUpdateBankLevelDynamicResourceDoc(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateBankLevelDynamicResourceDoc = CanUpdateBankLevelDynamicResourceDoc()

  case class CanGetBankLevelDynamicResourceDoc(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetBankLevelDynamicResourceDoc = CanGetBankLevelDynamicResourceDoc()

  case class CanGetAllBankLevelDynamicResourceDocs(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetAllBankLevelDynamicResourceDocs = CanGetAllBankLevelDynamicResourceDocs()

  case class CanDeleteBankLevelDynamicResourceDoc(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteBankLevelDynamicResourceDoc = CanDeleteBankLevelDynamicResourceDoc()

  case class CanCreateDynamicMessageDoc(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateDynamicMessageDoc = CanCreateDynamicMessageDoc()

  case class CanCreateBankLevelDynamicMessageDoc(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateBankLevelDynamicMessageDoc = CanCreateBankLevelDynamicMessageDoc()

  case class CanUpdateDynamicMessageDoc(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateDynamicMessageDoc = CanUpdateDynamicMessageDoc()

  case class CanGetDynamicMessageDoc(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetDynamicMessageDoc = CanGetDynamicMessageDoc()

  case class CanGetBankLevelDynamicMessageDoc(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetBankLevelDynamicMessageDoc = CanGetBankLevelDynamicMessageDoc()

  case class CanGetAllDynamicMessageDocs(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAllDynamicMessageDocs = CanGetAllDynamicMessageDocs()

  case class CanDeleteDynamicMessageDoc(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteDynamicMessageDoc = CanDeleteDynamicMessageDoc()

  case class CanDeleteBankLevelDynamicMessageDoc(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteBankLevelDynamicMessageDoc = CanDeleteBankLevelDynamicMessageDoc()

  case class CanCreateEndpointMapping(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateEndpointMapping = CanCreateEndpointMapping()

  case class CanUpdateEndpointMapping(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateEndpointMapping = CanUpdateEndpointMapping()

  case class CanGetEndpointMapping(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetEndpointMapping = CanGetEndpointMapping()

  case class CanGetAllEndpointMappings(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAllEndpointMappings = CanGetAllEndpointMappings()

  case class CanDeleteEndpointMapping(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteEndpointMapping = CanDeleteEndpointMapping()

  case class CanCreateBankLevelEndpointMapping(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateBankLevelEndpointMapping = CanCreateBankLevelEndpointMapping()

  case class CanUpdateBankLevelEndpointMapping(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateBankLevelEndpointMapping = CanUpdateBankLevelEndpointMapping()

  case class CanGetBankLevelEndpointMapping(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetBankLevelEndpointMapping = CanGetBankLevelEndpointMapping()

  case class CanGetAllBankLevelEndpointMappings(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetAllBankLevelEndpointMappings = CanGetAllBankLevelEndpointMappings()

  case class CanDeleteBankLevelEndpointMapping(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteBankLevelEndpointMapping = CanDeleteBankLevelEndpointMapping()

  case class CanCreateUserInvitation(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateUserInvitation = CanCreateUserInvitation()
  case class CanGetUserInvitation(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetUserInvitation = CanGetUserInvitation()

  case class CanCreateSystemLevelEndpointTag(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateSystemLevelEndpointTag = CanCreateSystemLevelEndpointTag()

  case class CanUpdateSystemLevelEndpointTag(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateSystemLevelEndpointTag = CanUpdateSystemLevelEndpointTag()

  case class CanDeleteSystemLevelEndpointTag(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteSystemLevelEndpointTag = CanDeleteSystemLevelEndpointTag()

  case class CanGetSystemLevelEndpointTag(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSystemLevelEndpointTag = CanGetSystemLevelEndpointTag()

  case class CanCreateBankLevelEndpointTag(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateBankLevelEndpointTag = CanCreateBankLevelEndpointTag()

  case class CanUpdateBankLevelEndpointTag(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateBankLevelEndpointTag = CanUpdateBankLevelEndpointTag()

  case class CanDeleteBankLevelEndpointTag(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteBankLevelEndpointTag = CanDeleteBankLevelEndpointTag()

  case class CanGetBankLevelEndpointTag(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetBankLevelEndpointTag = CanGetBankLevelEndpointTag()

//  // BankAccountBalance roles
  case class CanCreateBankAccountBalance(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateBankAccountBalance = CanCreateBankAccountBalance()
//
//  case class CanGetBankAccountBalance(requiresBankId: Boolean = false) extends ApiRole
//  lazy val canGetBankAccountBalance = CanGetBankAccountBalance()
//
//  case class CanGetBankAccountBalances(requiresBankId: Boolean = false) extends ApiRole
//  lazy val canGetBankAccountBalances = CanGetBankAccountBalances()

  case class CanUpdateBankAccountBalance(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateBankAccountBalance = CanUpdateBankAccountBalance()

  case class CanDeleteBankAccountBalance(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteBankAccountBalance = CanDeleteBankAccountBalance()

  case class CanCreateHistoricalTransactionAtBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateHistoricalTransactionAtBank = CanCreateHistoricalTransactionAtBank()

  case class CanGetAccountsMinimalForCustomerAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAccountsMinimalForCustomerAtAnyBank = CanGetAccountsMinimalForCustomerAtAnyBank()

  case class CanGetAccountsMinimalForCustomerAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetAccountsMinimalForCustomerAtOneBank = CanGetAccountsMinimalForCustomerAtOneBank()

  case class CanUpdateConsentStatusAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateConsentStatusAtOneBank = CanUpdateConsentStatusAtOneBank()
  case class CanUpdateConsentStatusAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateConsentStatusAtAnyBank = CanUpdateConsentStatusAtAnyBank()
  case class CanUpdateConsentAccountAccessAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateConsentAccountAccessAtOneBank = CanUpdateConsentAccountAccessAtOneBank()
  case class CanUpdateConsentAccountAccessAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateConsentAccountAccessAtAnyBank = CanUpdateConsentAccountAccessAtAnyBank()
  case class CanUpdateConsentUserAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateConsentUserAtOneBank = CanUpdateConsentUserAtOneBank()
  case class CanUpdateConsentUserAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateConsentUserAtAnyBank = CanUpdateConsentUserAtAnyBank()
  case class CanRevokeConsentAtBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canRevokeConsentAtBank = CanRevokeConsentAtBank()
  case class CanGetConsentsAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetConsentsAtOneBank = CanGetConsentsAtOneBank()
  case class CanGetConsentsAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetConsentsAtAnyBank = CanGetConsentsAtAnyBank()
  // Counts only, so a reporting service need not hold the right to read every Consent.
  case class CanGetConsentCounts(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetConsentCounts = CanGetConsentCounts()

  case class CanSeeAccountAccessForAnyUser(requiresBankId: Boolean = false) extends ApiRole
  lazy val canSeeAccountAccessForAnyUser = CanSeeAccountAccessForAnyUser()

  case class CanGetAccountAccessTrace(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAccountAccessTrace = CanGetAccountAccessTrace()

  case class CanGetSystemIntegrity(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetSystemIntegrity = CanGetSystemIntegrity()
  case class CanGetProviders(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetProviders = CanGetProviders()

  // Group management roles
  // Each is authorised at the Group's space only: its bank, or SYS for a system level Group. There are deliberately
  // no AllBanks versions (ANY_BANK_ROLE_REMOVAL_PLAN.md).
  case class CanCreateGroupAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateGroupAtOneBank = CanCreateGroupAtOneBank()
  
  case class CanUpdateGroupAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateGroupAtOneBank = CanUpdateGroupAtOneBank()
  
  case class CanDeleteGroupAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteGroupAtOneBank = CanDeleteGroupAtOneBank()
  
  case class CanGetGroupsAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetGroupsAtOneBank = CanGetGroupsAtOneBank()

  // Organisation roles for staff, held at the Organisation's bank_id: the bank that administers it, or SYS.
  // Not CanCreateOrganisation, CanGetOrganisation or CanUpdateOrganisation: the Tenant migration renames those.
  case class CanCreateOrganisationAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateOrganisationAtOneBank = CanCreateOrganisationAtOneBank()
  case class CanGetOrganisationAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetOrganisationAtOneBank = CanGetOrganisationAtOneBank()
  case class CanUpdateOrganisationStatusAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateOrganisationStatusAtOneBank = CanUpdateOrganisationStatusAtOneBank()

  // Tenant management roles. A Tenant belongs to no bank, so these are system Roles.
  case class CanCreateTenant(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateTenant = CanCreateTenant()
  case class CanGetTenant(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetTenant = CanGetTenant()
  case class CanUpdateTenant(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateTenant = CanUpdateTenant()
  case class CanDeleteTenant(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteTenant = CanDeleteTenant()

  // Routing Scheme registry roles (system-scoped: schemes are global infrastructure)
  case class CanCreateRoutingScheme(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateRoutingScheme = CanCreateRoutingScheme()
  case class CanUpdateRoutingScheme(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateRoutingScheme = CanUpdateRoutingScheme()
  case class CanDeleteRoutingScheme(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteRoutingScheme = CanDeleteRoutingScheme()
  // Per-bank opt-in / opt-out for routing schemes the bank's adapter supports
  case class CanUpdateBankSupportedRoutingScheme(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateBankSupportedRoutingScheme = CanUpdateBankSupportedRoutingScheme()

  // Group membership management roles, authorised at the Group's space like the Group management roles above
  case class CanAddUserToGroupAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canAddUserToGroupAtOneBank = CanAddUserToGroupAtOneBank()
  
  case class CanRemoveUserFromGroupAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canRemoveUserFromGroupAtOneBank = CanRemoveUserFromGroupAtOneBank()
  
  case class CanGetUserGroupMembershipsAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetUserGroupMembershipsAtOneBank = CanGetUserGroupMembershipsAtOneBank()

  // Account Access Request roles
  case class CanCreateAccountAccessRequestAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canCreateAccountAccessRequestAtAnyBank = CanCreateAccountAccessRequestAtAnyBank()
  case class CanCreateAccountAccessRequestAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canCreateAccountAccessRequestAtOneBank = CanCreateAccountAccessRequestAtOneBank()

  case class CanGetAccountAccessRequestsAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetAccountAccessRequestsAtAnyBank = CanGetAccountAccessRequestsAtAnyBank()
  case class CanGetAccountAccessRequestsAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetAccountAccessRequestsAtOneBank = CanGetAccountAccessRequestsAtOneBank()

  case class CanUpdateAccountAccessRequestAtAnyBank(requiresBankId: Boolean = false) extends ApiRole
  lazy val canUpdateAccountAccessRequestAtAnyBank = CanUpdateAccountAccessRequestAtAnyBank()

  // Maker/checker for dynamic code: approval is system level only (dynamic code runs in the shared JVM)
  case class CanApproveDynamicChangeRequest(requiresBankId: Boolean = false) extends ApiRole
  lazy val canApproveDynamicChangeRequest = CanApproveDynamicChangeRequest()
  case class CanGetDynamicChangeRequests(requiresBankId: Boolean = false) extends ApiRole
  lazy val canGetDynamicChangeRequests = CanGetDynamicChangeRequests()
  case class CanUpdateAccountAccessRequestAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canUpdateAccountAccessRequestAtOneBank = CanUpdateAccountAccessRequestAtOneBank()

  case class CanGetAccountDirectoryAtOneBank(requiresBankId: Boolean = true) extends ApiRole
  lazy val canGetAccountDirectoryAtOneBank = CanGetAccountDirectoryAtOneBank()

  // Chat Room roles
  case class CanDeleteBankChatRoom(requiresBankId: Boolean = true) extends ApiRole
  lazy val canDeleteBankChatRoom = CanDeleteBankChatRoom()
  case class CanDeleteSystemChatRoom(requiresBankId: Boolean = false) extends ApiRole
  lazy val canDeleteSystemChatRoom = CanDeleteSystemChatRoom()
  case class CanArchiveBankChatRoom(requiresBankId: Boolean = true) extends ApiRole
  lazy val canArchiveBankChatRoom = CanArchiveBankChatRoom()
  case class CanArchiveSystemChatRoom(requiresBankId: Boolean = false) extends ApiRole
  lazy val canArchiveSystemChatRoom = CanArchiveSystemChatRoom()
  case class CanSetBankChatRoomIsOpenRoom(requiresBankId: Boolean = true) extends ApiRole
  lazy val canSetBankChatRoomIsOpenRoom = CanSetBankChatRoomIsOpenRoom()
  case class CanSetSystemChatRoomIsOpenRoom(requiresBankId: Boolean = false) extends ApiRole
  lazy val canSetSystemChatRoomIsOpenRoom = CanSetSystemChatRoomIsOpenRoom()

  private val dynamicApiRoles = new ConcurrentHashMap[String, ApiRole]

  private case class DynamicApiRole(role: String, requiresBankId: Boolean = false) extends ApiRole{
    override def toString(): String = role
  }

  def getOrCreateDynamicApiRole(roleName: String, requiresBankId: Boolean = false): ApiRole = {
    logger.trace(s"code.api.util.ApiRole.getOrCreateDynamicApiRole.size is ${dynamicApiRoles.size()}")
    dynamicApiRoles.computeIfAbsent(roleName, _ => DynamicApiRole(roleName, requiresBankId))
  }
  def removeDynamicApiRole(roleName: String): ApiRole = {
    logger.trace(s"code.api.util.ApiRole.removeDynamicApiRole.size is ${dynamicApiRoles.size()}")
    dynamicApiRoles.remove(roleName)
  }

  private val roles = {
    val list = JavaReflectUtils.valuesOfType[ApiRole](this).values.toList
    val duplicatedRoleName = list.groupBy(_.toString()).filter(_._2.size > 1).map(_._1)
    assume(duplicatedRoleName.isEmpty, s"Duplicated role: ${duplicatedRoleName.mkString(", ")}")
    list
  }

  lazy val rolesMappedToClasses = roles.map(_.getClass)

  def valueOf(value: String): ApiRole = {
    roles.find(_.toString == value) match {
      case Some(x) => x // We find exactly one Role
      case _ if dynamicApiRoles.containsKey(value) => dynamicApiRoles.get(value)
      case _ if DynamicEntityHelper.dynamicEntityRoles.contains(value) ||
                DynamicEndpointHelper.allDynamicEndpointRoles.exists(_.toString() == value)
                =>
        getOrCreateDynamicApiRole(value)
      case _ => throw new IllegalArgumentException("Incorrect ApiRole value: " + value) // There is no Role
    }
  }

  // Checked only by the /management/cascading endpoints, so not offered while allow_cascade_delete=false
  // leaves those endpoints out. valueOf still resolves them, for entitlements granted earlier.
  private lazy val cascadeDeleteRoleNames: Set[String] = Set[ApiRole](
    canDeleteTransactionCascade,
    canDeleteAccountCascade,
    canDeleteBankCascade,
    canDeleteProductCascade,
    canDeleteCustomerCascade
  ).map(_.toString)
  private lazy val offeredRoleNames: List[String] =
    roles.map(_.toString).filter(name => APIUtil.cascadeDeleteEnabled || !cascadeDeleteRoleNames.contains(name))

  def availableRoles: List[String] = {
    import scala.jdk.CollectionConverters._
    val dynamicRoles = dynamicApiRoles.keys().asScala.toList
    dynamicRoles ::: offeredRoleNames
  }

}

object Util {

  private val allowedPrefixes =
    List(
      "CanCreate",
      "CanGet",
      "CanUpdate",
      "CanDelete",
      "CanSearch",
      "CanEnable",
      "CanDisable"
    )
  private val allowedExistingNames =
    List(
      "CanQueryOtherUser",
      "CanAddSocialMediaHandle",
      "CanReadMetrics",
      "CanUseFirehoseAtAnyBank",
      "CanReadAggregateMetrics",
      "CanUnlockUser",
      "CanReadUserLockedStatus",
      "CanReadCallLimits",
      "CanCheckFundsAvailable",
      "CanRefreshUser",
      "CanReadFx",
      "CanSetCallLimits",
      "CanDeleteRateLimits",
      "CanMaintainProductCollection"
    )
  private val allowed = allowedPrefixes ::: allowedExistingNames

  // A class declared in `object ApiRole`, one per line. A commented-out class does not match, because
  // the pattern needs the line to start with the class (or its modifiers).
  private val classPattern =
    """(?m)^[ \t]*(?:(?:abstract|sealed|final|private|protected)\s+)*(?:case\s+)?class\s+(\w+)""".r

  /**
   * The names of the classes in `object ApiRole` whose name does not start with one of the allowed prefixes.
   * Works on the text of the file, so nothing but the standard library is needed to run it.
   */
  def wronglyNamedRoles(source: String): List[String] = {
    val objectStart = source.indexOf("object ApiRole")
    val afterStart = if (objectStart >= 0) source.substring(objectStart) else source
    // `object ApiRole` ends where the next top-level object (here: Util) begins
    val nextObject = "(?m)^object ".r.findFirstMatchIn(afterStart.substring("object ApiRole".length))
    val body = nextObject.map(m => afterStart.substring(0, m.start + "object ApiRole".length)).getOrElse(afterStart)
    classPattern.findAllMatchIn(body).map(_.group(1)).filterNot(name => allowed.exists(name.startsWith)).toList
  }

  def checkWrongDefinedNames: List[String] = {
    val file = new java.io.File("obp-api/src/main/scala/code/api/util/ApiRole.scala")
    val source = scala.io.Source.fromFile(file, "UTF-8")
    try wronglyNamedRoles(source.mkString) finally source.close()
  }

  def main (args: Array[String]): Unit = {
    checkWrongDefinedNames.foreach(name => println("INCORRECT - " + name))
  }

}
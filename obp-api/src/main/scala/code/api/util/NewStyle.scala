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


import org.apache.pekko.http.scaladsl.model.HttpMethod
import code.DynamicEndpoint.{DynamicEndpointProvider, DynamicEndpointT}
import code.api.Constant.{SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID, SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID}
// checkPaymentServerTypeError was inlined from the retired BG v1.3 PIS builder (see PaymentInitiationServicePISApi.scala)
import code.api.cache.{Caching, Redis}
import code.api.dynamic.domainapi.DomainApiPaths
import code.api.dynamic.endpoint.helper.DynamicEndpointHelper
import code.api.dynamic.entity.helper.{DynamicEntityHelper, DynamicEntityInfo}
import code.api.util.APIUtil._
import code.api.util.ErrorMessages.{InsufficientAuthorisationToCreateTransactionRequest, _}
import code.api.{APIFailure, APIFailureNewStyle, Constant, JsonResponseException}
import code.apicollection.{ApiCollectionTrait, DoobieApiCollectionsProvider}
import code.apiproduct.{ApiProductTrait, MappedApiProductsProvider}
import code.apiproductattribute.{ApiProductAttributeTrait, DoobieApiProductAttributesProvider}
import code.apiproductsubscription.{ApiProductSubscriptionEnforcer, ApiProductSubscriptionStatus, ApiProductSubscriptionTrait, DoobieApiProductSubscriptionsProvider}
import code.apiproductsubscriptionattribute.{ApiProductSubscriptionAttributeTrait, DoobieApiProductSubscriptionAttributesProvider}
import code.apicollectionendpoint.{ApiCollectionEndpointTrait, DoobieApiCollectionEndpointsProvider}
import code.featuredapicollection.{FeaturedApiCollectionTrait, DoobieFeaturedApiCollectionsProvider}
import code.atmattribute.AtmAttributeX
import code.authtypevalidation.{AuthenticationTypeValidationProvider, JsonAuthTypeValidation}
import code.bankconnectors.Connector
import code.branches.Branches.{Branch, DriveUpString, LobbyString}
import code.connectormethod.{ConnectorMethodProvider, JsonConnectorMethod}
import code.consumer.Consumers
import code.crm.CrmEvent
import code.crm.CrmEvent.CrmEvent
import code.dynamicEntity.{DynamicEntityProvider, DynamicEntityT}
import code.dynamicMessageDoc.{DynamicMessageDocProvider, JsonDynamicMessageDoc}
import code.dynamicResourceDoc.{DynamicResourceDocProvider, JsonDynamicResourceDoc}
import code.endpointMapping.{EndpointMappingProvider, EndpointMappingT}
import code.entitlement.Entitlement
import code.entitlementrequest.EntitlementRequest
import code.fx.{DoobieFXRateQueries, fx}
import code.metadata.counterparties.Counterparties
import code.methodrouting.{MethodRoutingCommons, MethodRoutingProvider, MethodRoutingT}
import code.model._
import code.model.dataAccess.AuthUser
import code.usercustomerlinks.UserCustomerLink
import code.users._
import code.util.Helper
import code.util.Helper.MdcLoggable
import code.validation.{JsonSchemaValidationProvider, JsonValidation}
import code.transactionChallenge.Challenges
import code.transactionrequests.TransactionRequests
import code.views.Views
import code.views.system.ViewPermission
import code.webhook.AccountWebhook
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.dto.{CustomerAndAttribute, GetProductsParam, ProductCollectionItemsTree}
import com.openbankproject.commons.model._
import code.context.UserAuthContextUpdateProvider
import com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SCA
import com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.SCAStatus
import com.openbankproject.commons.model.enums.{SuppliedAnswerType, _}
import com.openbankproject.commons.util.JsonUtils
import code.api.cache.CacheKey
import net.liftweb.common._
import code.api.JsonResponse
import org.json4s.JsonDSL._
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._
import net.liftweb.util.Helpers.tryo
import net.liftweb.util.Props
import org.apache.commons.lang3.StringUtils

import java.security.AccessControlException
import java.util.Date
import scala.concurrent.Future

object NewStyle extends MdcLoggable{

  object HttpCode {
    def `200`(callContext: Option[CallContext]): Option[CallContext] = {
      callContext.map(_.copy(httpCode = Some(200)))
    }
    def `201`(callContext: Option[CallContext]): Option[CallContext] = {
      callContext.map(_.copy(httpCode = Some(201)))
    }
    def `202`(callContext: Option[CallContext]): Option[CallContext] = {
      callContext.map(_.copy(httpCode = Some(202)))
    }
    def `204`(callContext: Option[CallContext]): Option[CallContext] = {
      callContext.map(_.copy(httpCode = Some(204)))
    }
    def `401`(callContext: Option[CallContext]): Option[CallContext] = {
      callContext.map(_.copy(httpCode = Some(401)))
    }
    def `200`(callContext: CallContext): Option[CallContext] = {
      Some(callContext.copy(httpCode = Some(200)))
    }
    def `201`(callContext: CallContext): Option[CallContext] = {
      Some(callContext.copy(httpCode = Some(201)))
    }
    def `204`(callContext: CallContext): Option[CallContext] = {
      Some(callContext.copy(httpCode = Some(204)))
    }
    def `400`(callContext: CallContext): Option[CallContext] = {
      Some(callContext.copy(httpCode = Some(400)))
    }
    def `400`(callContext: Option[CallContext]): Option[CallContext] = {
      callContext.map(_.copy(httpCode = Some(400)))
    }
    def `404`(callContext: CallContext): Option[CallContext] = {
      Some(callContext.copy(httpCode = Some(404)))
    }
  }

  // text that stops a regular expression match once the time is up
  private class DeadlineCharSequence(text: CharSequence, deadlineNanos: Long) extends CharSequence {
    override def charAt(index: Int): Char = {
      if (System.nanoTime() > deadlineNanos)
        throw new IllegalArgumentException("the pattern took too long to match")
      text.charAt(index)
    }
    override def length(): Int = text.length()
    override def subSequence(start: Int, end: Int): CharSequence =
      new DeadlineCharSequence(text.subSequence(start, end), deadlineNanos)
    override def toString: String = text.toString
  }

  object function {

    import com.openbankproject.commons.ExecutionContext
    import com.openbankproject.commons.ExecutionContext.Implicits.global


    def getCrmEvents(bankId : BankId, callContext: Option[CallContext]): Future[List[CrmEvent]] = {
      Future {
        CrmEvent.crmEventProvider.vend.getCrmEvents(bankId)
      } map {
        unboxFullOrFail(_, callContext, "No CRM Events available.", 404)
      }
    }

    private def validateBankId(bankId: Option[String], callContext: Option[CallContext]): Unit = {
      bankId.foreach(validateBankId(_, callContext))
    }

    private def validateBankId(bankId: String, callContext: Option[CallContext]): Unit = try {
      BankId.checkPermission(bankId)
    } catch {
      case _: AccessControlException =>
        val correlationId = callContext.map(_.correlationId).getOrElse("none")
        throw JsonResponseException(s"$DynamicResourceDocMethodPermission No permission of operate bank $bankId", 400, correlationId)
    }

    def getBranch(bankId : BankId, branchId : BranchId, callContext: Option[CallContext]): OBPReturnType[BranchT] = {
      Connector.connector.vend.getBranch(bankId, branchId, callContext) map {
        x => fullBoxOrException(x ~> APIFailureNewStyle(BranchNotFoundByBranchId, 400, callContext.map(_.toLight)))
      } map { unboxFull(_) }
    }
    
    def createOrUpdateBranch(branch: BranchT, callContext: Option[CallContext]): OBPReturnType[BranchT] = 
      Connector.connector.vend.createOrUpdateBranch(branch, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, CountNotSaveOrUpdateResource + " Branch", 400), i._2)
      }
    

    /**
      * delete a branch, just set isDeleted field to true, marks it is deleted
      * also check this: https://github.com/OpenBankProject/OBP-API/issues/1241
      * @param branch to be deleted branch
      * @param callContext call context
      * @return true is mean delete success, false is delete fail
      */
    def deleteBranch(branch : BranchT, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      val deletedBranch = Branch(
        branch.branchId ,
        branch.bankId ,
        branch.name ,
        branch.address ,
        branch.location ,
        branch.lobbyString.map(it => LobbyString(it.hours)),
        branch.driveUpString.map(it => DriveUpString(it.hours)),
        branch.meta: Meta,
        branch.branchRouting.map(it => Routing(it.scheme, it.address)),
        branch.lobby,
        branch.driveUp,
        branch.isAccessible,
        branch.accessibleFeatures,
        branch.branchType,
        branch.moreInfo,
        branch.phoneNumber,
        Some(true)
      )
      createOrUpdateBranch(deletedBranch, callContext) map {
          i =>  (i._1.isDeleted.get, callContext)
        }
    }

    def getAtm(bankId : BankId, atmId : AtmId, callContext: Option[CallContext]): OBPReturnType[AtmT] = {
      Connector.connector.vend.getAtm(bankId, atmId, callContext) map {
        x => fullBoxOrException(x ~> APIFailureNewStyle(AtmNotFoundByAtmId, 404, callContext.map(_.toLight)))
      } map { unboxFull(_) }
    }

    def updateAtmSupportedLanguages(bankId : BankId, atmId : AtmId, supportedLanguages: List[String], callContext: Option[CallContext]): OBPReturnType[AtmT] = {
      Connector.connector.vend.updateAtmSupportedLanguages(bankId, atmId, supportedLanguages, callContext) map {
        x => fullBoxOrException(x ~> APIFailureNewStyle(UpdateAtmSupportedLanguagesException, 404, callContext.map(_.toLight)))
      } map { unboxFull(_) }
    }

    def updateAtmSupportedCurrencies(bankId : BankId, atmId : AtmId, supportedCurrencies: List[String], callContext: Option[CallContext]): OBPReturnType[AtmT] = {
      Connector.connector.vend.updateAtmSupportedCurrencies(bankId, atmId, supportedCurrencies, callContext) map {
        x => fullBoxOrException(x ~> APIFailureNewStyle(UpdateAtmSupportedCurrenciesException, 404, callContext.map(_.toLight)))
      } map { unboxFull(_) }
    }

    def updateAtmAccessibilityFeatures(bankId : BankId, atmId : AtmId, supportedCurrencies: List[String], callContext: Option[CallContext]): OBPReturnType[AtmT] = {
      Connector.connector.vend.updateAtmAccessibilityFeatures(bankId, atmId, supportedCurrencies, callContext) map {
        x => fullBoxOrException(x ~> APIFailureNewStyle(UpdateAtmAccessibilityFeaturesException, 404, callContext.map(_.toLight)))
      } map { unboxFull(_) }
    }

    def updateAtmServices(bankId : BankId, atmId : AtmId, services: List[String], callContext: Option[CallContext]): OBPReturnType[AtmT] = {
      Connector.connector.vend.updateAtmServices(bankId, atmId, services, callContext) map {
        x => fullBoxOrException(x ~> APIFailureNewStyle(UpdateAtmServicesException, 404, callContext.map(_.toLight)))
      } map { unboxFull(_) }
    }

    def updateAtmNotes(bankId : BankId, atmId : AtmId, notes: List[String], callContext: Option[CallContext]): OBPReturnType[AtmT] = {
      Connector.connector.vend.updateAtmNotes(bankId, atmId, notes, callContext) map {
        x => fullBoxOrException(x ~> APIFailureNewStyle(UpdateAtmNotesException, 404, callContext.map(_.toLight)))
      } map { unboxFull(_) }
    }

    def updateAtmLocationCategories(bankId : BankId, atmId : AtmId, locationCategories: List[String], callContext: Option[CallContext]): OBPReturnType[AtmT] = {
      Connector.connector.vend.updateAtmLocationCategories(bankId, atmId, locationCategories, callContext) map {
        x => fullBoxOrException(x ~> APIFailureNewStyle(UpdateAtmLocationCategoriesException, 404, callContext.map(_.toLight)))
      } map { unboxFull(_) }
    }
    
    def createOrUpdateAtm(atm: AtmT, callContext: Option[CallContext]): OBPReturnType[AtmT] = {
      Connector.connector.vend.createOrUpdateAtm(atm, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$CreateAtmError", 400), i._2)
      } 
    }    
    def deleteAtm(atm: AtmT, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Connector.connector.vend.deleteAtm(atm, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$DeleteAtmError", 400), i._2)
      } 
    }

    def createSystemLevelEndpointTag(operationId:String, tagName:String, callContext: Option[CallContext]): OBPReturnType[EndpointTagT] = {
      Connector.connector.vend.createSystemLevelEndpointTag(operationId, tagName, callContext) map { 
        i => (unboxFullOrFail(i._1, callContext, s"$CreateEndpointTagError", 400), i._2)
      }
    }
    
    def updateSystemLevelEndpointTag(endpointTagId: String, operationId:String, tagName:String, callContext: Option[CallContext]): OBPReturnType[EndpointTagT] = {
     Connector.connector.vend.updateSystemLevelEndpointTag(endpointTagId: String, operationId:String, tagName:String, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$UpdateEndpointTagError", 400), i._2)
      }
    }

    def createBankLevelEndpointTag(bankId:String, operationId:String, tagName:String, callContext: Option[CallContext]): OBPReturnType[EndpointTagT] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.createBankLevelEndpointTag(bankId, operationId, tagName, callContext) map { 
        i => (unboxFullOrFail(i._1, callContext, s"$CreateEndpointTagError", 400), i._2)
      }
    }
    
    def updateBankLevelEndpointTag(bankId:String, endpointTagId: String, operationId:String, tagName:String, callContext: Option[CallContext]): OBPReturnType[EndpointTagT] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.updateBankLevelEndpointTag(bankId, endpointTagId, operationId, tagName, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$UpdateEndpointTagError", 400), i._2)
      }
    }
    
    def checkSystemLevelEndpointTagExists(operationId: String, tagName:String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Connector.connector.vend.getSystemLevelEndpointTag(operationId: String, tagName: String, callContext) map {
        i => (i._1.isDefined, i._2)
      }
    }
    
    def checkBankLevelEndpointTagExists(bankId: String, operationId: String, tagName:String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.getBankLevelEndpointTag(bankId: String, operationId: String, tagName: String, callContext) map {
        i => (i._1.isDefined, i._2)
      }
    }

    def getEndpointTag(endpointTagId : String, callContext: Option[CallContext]) : OBPReturnType[EndpointTagT] = {
      Connector.connector.vend.getEndpointTagById(endpointTagId, callContext) map {
        i => (unboxFullOrFail(i._1,  callContext, s"$EndpointTagNotFoundByEndpointTagId Current ENDPOINT_TAG_ID is $endpointTagId", 404), i._2)
      }
    }

    def deleteEndpointTag(endpointTagId : String, callContext: Option[CallContext]) : OBPReturnType[Boolean] = {
      Connector.connector.vend.deleteEndpointTag(endpointTagId, callContext) map {
        i => (unboxFullOrFail(i._1,  callContext, s"$UnknownEndpointTagError Current ENDPOINT_TAG_ID is $endpointTagId", 404), i._2)
      }
    }

    def getSystemLevelEndpointTags(operationId : String, callContext: Option[CallContext]) : OBPReturnType[List[EndpointTagT]] = {
      Connector.connector.vend.getSystemLevelEndpointTags(operationId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForGetEndpointTags Current OPERATION_ID is $operationId", 404), i._2)
      }
    }

    def getBankLevelEndpointTags(bankId:String, operationId : String, callContext: Option[CallContext]) : OBPReturnType[List[EndpointTagT]] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.getBankLevelEndpointTags(bankId, operationId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForGetEndpointTags Current OPERATION_ID is $operationId", 404), i._2)
      }
    }
    
    def getBank(bankId : BankId, callContext: Option[CallContext]) : OBPReturnType[Bank] = {
      Connector.connector.vend.getBank(bankId, callContext) map {
        unboxFullOrFail(_, callContext, s"$BankNotFound Current BankId is $bankId", 404)
      }
    }
    def getBanks(callContext: Option[CallContext]) : Future[(List[Bank], Option[CallContext])] = {
      Connector.connector.vend.getBanks(callContext: Option[CallContext]) map {
        connectorEmptyResponse(_, callContext)
      }
    }
    def getAllAtms(callContext: Option[CallContext]) : Future[(List[AtmT], Option[CallContext])] = {
      Connector.connector.vend.getAllAtms(callContext: Option[CallContext]) map {
        connectorEmptyResponse(_, callContext)
      }
    }
    def createOrUpdateBank(bankId: String,
                           fullBankName: String,
                           shortBankName: String,
                           logoURL: String,
                           websiteURL: String,
                           swiftBIC: String,
                           national_identifier: String,
                           bankRoutingScheme: String,
                           bankRoutingAddress: String,
                           callContext: Option[CallContext],
                           bankRoutings: Option[List[BankRoutingJson]] = None): OBPReturnType[Bank] = {
      validateBankId(bankId, callContext)
      Future {
        Connector.connector.vend.createOrUpdateBank(
          bankId,
          fullBankName,
          shortBankName,
          logoURL,
          websiteURL,
          swiftBIC,
          national_identifier,
          bankRoutingScheme,
          bankRoutingAddress,
          callContext,
          bankRoutings
        ) map {
          i =>  (i, callContext)
        }
      } map { unboxFull(_) }
    }

    /**
     * The bank routings of a create or update bank request, ready to store (see
     * RoutingRules.bankRoutingsToStore). Fails with 400 when they hold two different BICs, and with
     * 409 when another bank already has one of them.
     */
    def bankRoutingsToStore(bankId: String, requested: List[code.api.v1_2_1.BankRoutingJsonV121], callContext: Option[CallContext]): Future[List[BankRoutingJson]] = {
      for {
        routings <- Future(unboxFullOrFail(RoutingRules.bankRoutingsToStore(requested), callContext, InvalidJsonValue, 400))
        (banks, _) <- getBanks(callContext)
        otherBanks = banks.filterNot(_.bankId.value == bankId)
        taken = routings.filter(r => RoutingRules.findBank(otherBanks, r.scheme, r.address) match {
          case Empty => false
          case _ => true // Found, or found more than once: either way another bank has it.
        })
        _ <- Helper.booleanToFuture(
          s"$BankRoutingAlreadyExists ${taken.map(r => s"${r.scheme} ${r.address}").mkString("; ")}", 409, callContext) {
          taken.isEmpty
        }
      } yield routings
    }
    def getBankAccount(bankId : BankId, accountId : AccountId, callContext: Option[CallContext]): OBPReturnType[BankAccount] = {
      Connector.connector.vend.checkBankAccountExists(bankId, accountId, callContext) map { i =>
        (unboxFullOrFail(i._1, callContext,s"$BankAccountNotFound Current BankId is $bankId and Current AccountId is $accountId", 404 ), i._2)
      }
    }
    /**
     * The accounts behind `bankIdAccountIds`, and only those. A connector may answer with more accounts
     * than it was asked for (a core banking system that returns every account of the customer); callers
     * pass the accounts the user may see, so anything else the connector adds is dropped here.
     */
    def getBankAccounts(bankIdAccountIds: List[BankIdAccountId], callContext: Option[CallContext]): OBPReturnType[List[BankAccount]] = {
      val requested = bankIdAccountIds.toSet
      Connector.connector.vend.getBankAccounts(bankIdAccountIds: List[BankIdAccountId], callContext: Option[CallContext]) map { i =>
        val accounts = unboxFullOrFail(i._1, callContext,s"$InvalidConnectorResponseForGetBankAccounts", 400 )
        val (kept, dropped) = accounts.partition(account => requested.contains(BankIdAccountId(account.bankId, account.accountId)))
        // Ids are compared exactly. A connector that answers with an id it changed (case, padding) has the
        // account dropped here, so name what was dropped: otherwise the account just goes missing from the list.
        if (dropped.nonEmpty) {
          logger.warn(s"getBankAccounts dropped accounts the connector returned but that were not requested: " +
            dropped.map(account => s"${account.bankId.value}/${account.accountId.value}").mkString(", "))
        }
        (kept, i._2)
      }
    }
    
    def getAccountCanReadBalancesOfBerlinGroup(user : User, callContext: Option[CallContext]): OBPReturnType[List[BankIdAccountId]] = {
      val viewIds = List(ViewId(SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID))
      Views.views.vend.getPrivateBankAccountsFuture(user, viewIds) map { i =>
        (i, callContext )
      }
    }

    def getAccountCanReadTransactionsOfBerlinGroup(user : User, callContext: Option[CallContext]): OBPReturnType[List[BankIdAccountId]] = {
      val viewIds = List(ViewId(Constant.SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID))
      Views.views.vend.getPrivateBankAccountsFuture(user, viewIds) map { i =>
        (i, callContext )
      }
    }

    /**
     * The accounts the user reaches through the ReadAccountsBerlinGroup view. None is an empty list, not an
     * error: NextGenPSD2 IG 1.3.12, 6.5.1, answers an account list with no accessible account with 200 and an
     * empty array.
     */
    def getAccountListOfBerlinGroup(user : User, callContext: Option[CallContext]): OBPReturnType[List[BankIdAccountId]] = {
      val viewIds = List(ViewId(SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID))
      Views.views.vend.getPrivateBankAccountsFuture(user, viewIds) map { i => (i, callContext) }
    }

    def getBankAccountsWithAttributes(bankId: BankId, queryParams: List[OBPQueryParam], callContext: Option[CallContext]): OBPReturnType[List[FastFirehoseAccount]] = {
      Connector.connector.vend.getBankAccountsWithAttributes(bankId, queryParams, callContext) map { i =>
        (unboxFullOrFail(i._1, callContext,s"$InvalidConnectorResponseForGetBankAccountsWithAttributes", 400 ), i._2)
      }
    }

    def getAccountDirectory(bankId: BankId, queryParams: List[OBPQueryParam], callContext: Option[CallContext]): OBPReturnType[List[AccountDirectoryItem]] = {
      Connector.connector.vend.getAccountDirectory(bankId, queryParams, callContext) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForGetAccountDirectory", 400), i._2)
      }
    }

    def getAccountRouting(bankId: Option[BankId], scheme: String, address: String, callContext: Option[CallContext]) : OBPReturnType[BankAccountRoutingTrait] = {
      Future(Connector.connector.vend.getAccountRouting(bankId: Option[BankId], scheme: String, address : String, callContext: Option[CallContext])) map { i =>
        unboxFullOrFail(i, callContext,s"$AccountRoutingNotFound Current scheme is $scheme, current address is $address, current bankId is $bankId", 404 )
      }
    }

    def getBankAccountByRouting(bankId: Option[BankId], scheme: String, address: String, callContext: Option[CallContext]) : OBPReturnType[BankAccount] = {
      Connector.connector.vend.getBankAccountByRouting(bankId: Option[BankId], scheme: String, address : String, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext,s"$BankAccountNotFoundByAccountRouting Current scheme is $scheme, current address is $address, current bankId is $bankId", 404 ), i._2)
      }
    }

    def getBankAccountByRoutings(
      bankAccountRoutings: BankAccountRoutings,
      callContext: Option[CallContext]
    ): OBPReturnType[BankAccount] = {
      Connector.connector.vend.getBankAccountByRoutings(
        bankAccountRoutings: BankAccountRoutings,
        callContext: Option[CallContext]
      ) map { i =>
        (
          unboxFullOrFail(i._1, callContext,s"$BankAccountNotFoundByRoutings " +
          s"Current bank scheme is ${bankAccountRoutings.bank.scheme}, current bank address is ${bankAccountRoutings.bank.address}," +
          s"Current account scheme is ${bankAccountRoutings.account.scheme}, current account address is ${bankAccountRoutings.account.scheme}," +
          s"Current branch scheme is ${bankAccountRoutings.branch.scheme}, current branch address is ${bankAccountRoutings.branch.scheme}",
          404 
        ), i._2)
      }
    }

    def getAccountRoutingsByScheme(bankId: Option[BankId], scheme: String, callContext: Option[CallContext]) : OBPReturnType[List[BankAccountRoutingTrait]] = {
      Connector.connector.vend.getAccountRoutingsByScheme(bankId: Option[BankId], scheme: String, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext,s"$AccountRoutingNotFound Current scheme is $scheme, current bankId is $bankId", 404 ), i._2)
      }
    }

    // a caller's pattern must be short, so it stays quick to compile and match
    def compileAccountRoutingAddressRegex(
      addressRegex: String,
      callContext: Option[CallContext]
    ): Future[java.util.regex.Pattern] = {
      tryons(InvalidAccountRoutingAddressRegex, 400, callContext) {
        require(addressRegex.length <= 100, "the pattern is longer than 100 characters")
        java.util.regex.Pattern.compile(addressRegex)
      }
    }

    // all matching for one request gets 100 milliseconds, so it cannot hold a thread
    def filterAccountRoutingsByAddressRegex[R <: BankAccountRoutingTrait](
      accountRoutings: List[R],
      pattern: java.util.regex.Pattern,
      callContext: Option[CallContext]
    ): Future[List[R]] = {
      // Scala 3 makes no Manifest for List[R]; the type argument is erased at run time anyway
      implicit val listManifest: Manifest[List[R]] = manifest[List[BankAccountRoutingTrait]].asInstanceOf[Manifest[List[R]]]
      tryons(InvalidAccountRoutingAddressRegex, 400, callContext) {
        val deadline = System.nanoTime() + 100L * 1000 * 1000
        accountRoutings.filter(routing =>
          pattern.matcher(new DeadlineCharSequence(routing.accountRouting.address, deadline)).find())
      }
    }

    def getBankAccountByAccountId(accountId : AccountId, callContext: Option[CallContext]) : OBPReturnType[BankAccount] = {
      Connector.connector.vend.checkBankAccountExists(BankId(defaultBankId), accountId : AccountId, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext,s"$BankAccountNotFoundByAccountId Current account_id is $accountId", 404 ), i._2)
      }
    }

    /** The account of each IBAN. An IBAN that is named more than once is looked up once. */
    def getBankAccountsByIban(ibans : List[String], callContext: Option[CallContext]) : OBPReturnType[Map[String, BankAccount]] = {
      Future.sequence(ibans.distinct.map( iban =>
        Connector.connector.vend.getBankAccountByIban(iban : String, callContext: Option[CallContext]) map { i =>
          iban -> unboxFullOrFail(i._1, callContext,s"$BankAccountNotFoundByIban Current IBAN is $iban", 404 )
        }  
      )).map(accounts => (accounts.toMap, callContext))
    }
    def getBankAccountByIban(iban : String, callContext: Option[CallContext]) : OBPReturnType[BankAccount] = {
      Connector.connector.vend.getBankAccountByIban(iban : String, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext,s"$BankAccountNotFoundByIban Current IBAN is $iban", 404 ), i._2)
      }
    }
    def getToBankAccountByIban(iban : String, callContext: Option[CallContext]) : OBPReturnType[BankAccount] = {
      Connector.connector.vend.getBankAccountByIban(iban : String, callContext: Option[CallContext]) map { i =>
        i._1 match {
          case Full(account) => (account, i._2)
          case _ =>
            val account = BankAccountInMemory(
              accountRoutings = List(
                AccountRouting(scheme = AccountRoutingScheme.IBAN.toString, address = iban)
              )
            )
            (account, i._2)
        }
      }
    }

    def checkBankAccountExists(bankId : BankId, accountId : AccountId, callContext: Option[CallContext]) : OBPReturnType[BankAccount] = {
      Connector.connector.vend.checkBankAccountExists(bankId, accountId, callContext) } map { i =>
        (unboxFullOrFail(i._1, callContext, s"$BankAccountNotFound Current BankId is $bankId and Current AccountId is $accountId", 404), i._2)
      }

    def getBankAccountByNumber(bankId : Option[BankId], accountNumber : String, callContext: Option[CallContext]) : OBPReturnType[(BankAccount)] = {
      Connector.connector.vend.getBankAccountByNumber(bankId, accountNumber, callContext) } map { i =>
        (unboxFullOrFail(i._1, callContext, s"$BankAccountNotFound Current BankId is $bankId and Current AccountNumber is $accountNumber", 404), i._2)
      }

    // This method handles external bank accounts that may not exist in our database.
    // If the account is not found, we create an in-memory account using counterparty information for payment processing.
    def getOtherBankAccountByNumber(bankId : Option[BankId], accountNumber : String, counterparty: Option[CounterpartyTrait], callContext: Option[CallContext]) : OBPReturnType[(BankAccount)] = {
      Connector.connector.vend.getOtherBankAccountByNumber(bankId, accountNumber, counterparty, callContext) } map { i =>
        (unboxFullOrFail(i._1, callContext, s"$BankAccountNotFound Current BankId is $bankId and Current AccountNumber is $accountNumber", 404), i._2)
      }

    def getBankSettlementAccounts(bankId: BankId, callContext: Option[CallContext]): OBPReturnType[List[BankAccount]] = {
      Connector.connector.vend.getBankSettlementAccounts(bankId: BankId, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext,s"$BankNotFound Current BankId is $bankId", 404 ), i._2)
      }
    }

    def getTransaction(bankId: BankId, accountId : AccountId, transactionId : TransactionId, callContext: Option[CallContext] = None) : OBPReturnType[Transaction] = {
      Connector.connector.vend.getTransaction(bankId, accountId, transactionId, callContext) map {
        x => (unboxFullOrFail(x._1, callContext, TransactionNotFound, 404), x._2)
      }
    }
    
    def permission(bankId: BankId,accountId: AccountId, user: User, callContext: Option[CallContext]) = Future {
      Views.views.vend.permission(BankIdAccountId(bankId, accountId), user)
    } map { fullBoxOrException(_)
    } map { unboxFull(_) } 
    
  
    def revokeAllAccountAccess(account: BankAccount, u: User, provider : String, providerId: String, callContext: Option[CallContext]) = Future {
      account.revokeAllAccountAccess(u, provider, providerId, callContext)
    } map {
      x =>
        (unboxFullOrFail(
          x,
          callContext,
          UserLacksPermissionCanRevokeAccessToViewForTargetAccount + s"current UserId(${u.userId})",
          403),
          callContext
        )
    }
    
    def moderatedBankAccountCore(account: BankAccount, view: View, user: Box[User], callContext: Option[CallContext]) = Future {
      account.moderatedBankAccountCore(view, BankIdAccountId(account.bankId, account.accountId), user, callContext)
    } map { fullBoxOrException(_)
    } map { unboxFull(_) }

    def getCounterpartiesFromTransaction(bankId: BankId, accountId: AccountId, callContext: Option[CallContext]): OBPReturnType[List[Counterparty]]=
      Connector.connector.vend.getCounterpartiesFromTransaction(bankId: BankId, accountId: AccountId, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext,s"$InvalidConnectorResponse: ${nameOf(getCounterpartiesFromTransaction _)}", 400 ), i._2)
      }

    def moderatedOtherBankAccounts(account: BankAccount, 
                                   view: View, 
                                   user: Box[User], 
                                   callContext: Option[CallContext]): OBPReturnType[List[ModeratedOtherBankAccount]] = 
      account.moderatedOtherBankAccounts(view, BankIdAccountId(account.bankId, account.accountId), user, callContext) map { i =>
        (unboxFullOrFail(i._1, callContext,s"$InvalidConnectorResponse: ${nameOf(moderatedOtherBankAccounts _)}", 400 ), i._2)
      }
      
    def moderatedOtherBankAccount(account: BankAccount,
                                  counterpartyId: String,
                                  view: View,
                                  user: Box[User],
                                  callContext: Option[CallContext]): OBPReturnType[ModeratedOtherBankAccount] =
      account.moderatedOtherBankAccount(counterpartyId, view, BankIdAccountId(account.bankId, account.accountId), user, callContext)
        .map { i => (connectorEmptyResponse(i._1, i._2), i._2) }
        .recoverWith { case _: NoSuchElementException =>
          val json = s"""{"failCode":400,"failMsg":"${CounterpartyNotFound.replace("\"", "\\\"")}"}"""
          Future.failed(new Exception(json))
        }

    def getTransactionsCore(bankId: BankId, accountId: AccountId, queryParams:  List[OBPQueryParam], callContext: Option[CallContext]): OBPReturnType[List[TransactionCore]] =
      Connector.connector.vend.getTransactionsCore(bankId: BankId, accountId: AccountId, queryParams:  List[OBPQueryParam], callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext,s"$InvalidConnectorResponseForGetTransactions", 400 ), i._2)
      }
    
    
    def checkAuthorisationToCreateTransactionRequest(viewId : ViewId, bankAccountId: BankIdAccountId, user: User, callContext: Option[CallContext]) : Future[Boolean] = {
      Future{
        APIUtil.checkAuthorisationToCreateTransactionRequest(viewId : ViewId, bankAccountId: BankIdAccountId, user: User, callContext: Option[CallContext])
      } map {
        unboxFullOrFail(_, callContext, s"$InsufficientAuthorisationToCreateTransactionRequest " +
          s"Current ViewId(${viewId.value})," +
          s"current UserId(${user.userId})"+
          s"current ConsumerId(${callContext.map(_.consumer.map(_.consumerId).getOrElse("")).getOrElse("")})"
        )
      }
    }

    def checkMakerCheckerForTransactionRequest(
      bankId: BankId,
      accountId: AccountId,
      viewId: ViewId,
      transactionRequestId: TransactionRequestId,
      challengeId: String,
      checkerUserId: String,
      callContext: Option[CallContext]
    ): Future[Boolean] = {
      Future {
        // Check if the view has the can_bypass_maker_checker_separation permission
        val permissionName = Constant.CAN_BYPASS_MAKER_CHECKER_SEPARATION
        val hasPermission = Views.views.vend.customView(viewId, BankIdAccountId(bankId, accountId)) match {
          case Full(view) => ViewPermission.findViewPermission(view, permissionName).isDefined
          case _ => Views.views.vend.systemView(viewId) match {
            case Full(view) => ViewPermission.findViewPermission(view, permissionName).isDefined
            case _ => false
          }
        }

        // If the view has can_bypass_maker_checker_separation, no check needed
        if (hasPermission) {
          Full(true)
        } else {
          // Maker-checker is required — get the TR
          val transactionRequest = TransactionRequests.transactionRequestProvider.vend
            .getTransactionRequest(transactionRequestId)

          transactionRequest match {
            case Full(tr) =>
              tr.user_id match {
                case None | Some("") =>
                  Failure(MakerCheckerUnknownMaker)
                case Some(makerUserId) if makerUserId == checkerUserId =>
                  // Same user as maker — check if this is a multi-challenge scenario
                  // where the user is answering their own assigned SCA challenge
                  val challenges = Challenges.ChallengeProvider.vend
                    .getChallengesByTransactionRequestId(transactionRequestId.value)
                  challenges match {
                    case Full(challengeList) if challengeList.size > 1 =>
                      // Multiple challenges: allow if this specific challenge is assigned to the checker
                      val isOwnChallenge = challengeList.exists(c =>
                        c.challengeId == challengeId && c.expectedUserId == checkerUserId
                      )
                      if (isOwnChallenge) Full(true)
                      else Failure(MakerCheckerSameUser)
                    case _ =>
                      // Single challenge or no challenges found: block same user
                      Failure(MakerCheckerSameUser)
                  }
                case _ =>
                  tr.on_behalf_of_user_id match {
                    case Some(onBehalfOfUserId) if onBehalfOfUserId.nonEmpty && onBehalfOfUserId == checkerUserId =>
                      Failure(MakerCheckerSameUser)
                    case _ =>
                      Full(true)
                  }
              }
            case _ =>
              Failure(s"$InvalidTransactionRequestId Current TransactionRequestId($transactionRequestId)")
          }
        }
      } map {
        unboxFullOrFail(_, callContext, "Maker/Checker check failed")
      }
    }

    def getConsumerByConsumerId(consumerId: String, callContext: Option[CallContext]): Future[Consumer] = {
      Consumers.consumers.vend.getConsumerByConsumerIdFuture(consumerId) map {
        unboxFullOrFail(_, callContext, s"$ConsumerNotFoundByConsumerId Current ConsumerId is $consumerId", 404)
      }
    }
    def checkConsumerByConsumerId(consumerId: String, callContext: Option[CallContext]): Future[Consumer] = {
      Consumers.consumers.vend.getConsumerByConsumerIdFuture(consumerId) map {
        unboxFullOrFail(_, callContext, s"$ConsumerNotFoundByConsumerId Current ConsumerId is $consumerId", 404)
      } map {
        c => c.isActive match {
          case true => c
          case false => unboxFullOrFail(Empty, callContext, s"$ConsumerIsDisabled ConsumerId: $consumerId")
        }
      }
    }

    /**
     * The Consumer a new Consent is pinned to: the one named in the request body, else the one
     * making the call. A Consent that names neither cannot be created.
     *
     * A Consent is a bearer credential carrying the granting User's views and Roles, and the pin is
     * what stops a leaked JWT being usable by whoever holds it: Consent.checkConsent refuses any
     * call whose Consumer is not the Consent's own. So a Consent naming no Consumer is not a
     * permissive Consent, it is a broken one -- unusable by every caller OBP can identify, and a
     * pure bearer token on an instance that identifies none. Neither is worth creating, hence the
     * 400 rather than a null column.
     *
     * The body value names the grantee, which is how the Portal creates a Consent for another
     * application (Opey, OBP-MCP) to use: the caller is the grantor, consumer_id is the grantee, and
     * skip_consent_sca_for_consumer_id_pairs keys off that pair. Omitting it therefore means "for
     * myself", which is also what the consent-request flow has always done with the Consumer that
     * created the request.
     *
     * ==Why the "Any application" consent is gone==
     *
     * Omitting consumer_id used to mean a Consent any application could present, and that was
     * deliberate -- 898879f12 (2020-01-30, "Create consent - POC All application case") added a
     * fallback putting the granting User's first-registered Consumer in the JWT's aud purely so the
     * active-Consumer check had something to look up, while the stored row recorded no Consumer. It
     * worked because checkConsent then compared nothing to the caller.
     *
     * b68e26fa6 / bd57de4a4 (2025-07, TPP access control) added tppIsConsentHolder, which compares
     * the stored row to the calling Consumer. That made pinned Consents genuinely pinned -- the point
     * of the change -- and in the same stroke made an "Any application" Consent usable by no
     * identified application at all, since a null column never equals a real consumer id. So the
     * capability had already been dead for over a year; what remained was a path that created
     * Consents which silently did not work, and on an instance that identifies no Consumer at all
     * (consumer_validation_method_for_consent=NONE with no certificates) a pure bearer token.
     *
     * If "Any application" is ever wanted back, do not restore the null column: store
     * Constant.ALL_CONSUMERS and give tppIsConsentHolder an explicit branch for that literal, so the
     * intent is visible in the row and in the API rather than inferred from an absence.
     */
    def resolveConsentConsumer(consumerIdFromBody: Option[String], callContext: Option[CallContext]): Future[Consumer] = {
      val callerConsumerId = callContext.flatMap(_.consumer.toOption).map(_.consumerId)
      consumerIdFromBody.filter(_.nonEmpty).orElse(callerConsumerId.filter(_.nonEmpty)) match {
        case Some(consumerId) => checkConsumerByConsumerId(consumerId, callContext)
        case None => Future(unboxFullOrFail(Empty, callContext, ConsentConsumerIsRequired, 400))
      }
    }

    def getAccountWebhooks(queryParams: List[OBPQueryParam], callContext: Option[CallContext]): Future[List[AccountWebhook]] = {
      AccountWebhook.accountWebhook.vend.getAccountWebhooksFuture(queryParams) map {
        unboxFullOrFail(_, callContext, GetWebhooksError)
      }
    }

    def updateConsumer(id: Long, 
                       key: Option[String] = None,
                       secret: Option[String] = None,
                       isActive: Option[Boolean] = None,
                       name: Option[String] = None,
                       appType: Option[AppType] = None,
                       description: Option[String] = None,
                       developerEmail: Option[String] = None,
                       redirectURL: Option[String] = None,
                       createdByUserId: Option[String] = None,
                       logoURL: Option[String] = None,
                       certificate: Option[String] = None,
                       callContext: Option[CallContext]): Future[Consumer] = {
      Future(Consumers.consumers.vend.updateConsumer(id, key, secret, isActive, name, appType, description, developerEmail, redirectURL, createdByUserId, logoURL, certificate)) map {
        // a certificate another Consumer holds is bad input, not a missing Consumer
        case taken @ Failure(ConsumerCertificateAlreadyExists, _, _) => unboxFullOrFail(taken, callContext, UpdateConsumerError, 400)
        case other => unboxFullOrFail(other, callContext, UpdateConsumerError, 404)
      }
    }
    def getConsumerByPrimaryId(id: Long, callContext: Option[CallContext]): Future[Consumer] = {
      Consumers.consumers.vend.getConsumerByPrimaryIdFuture(id) map {
        unboxFullOrFail(_, callContext, ConsumerNotFoundByConsumerId, 404)
      }
    }
    def getCustomers(bankId : BankId, callContext: Option[CallContext], queryParams: List[OBPQueryParam]): Future[List[Customer]] = {
      Connector.connector.vend.getCustomers(bankId, callContext, queryParams) map {
        connectorEmptyResponse(_, callContext)
      }
    }
    def getCustomersAtAllBanks(callContext: Option[CallContext], queryParams: List[OBPQueryParam]): OBPReturnType[List[Customer]] = {
      Connector.connector.vend.getCustomersAtAllBanks(callContext, queryParams) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def getCustomersByCustomerPhoneNumber(bankId : BankId, phoneNumber: String, callContext: Option[CallContext]): OBPReturnType[List[Customer]] = {
      Connector.connector.vend.getCustomersByCustomerPhoneNumber(bankId, phoneNumber, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def getCustomersByCustomerLegalName(bankId : BankId, legalName: String, callContext: Option[CallContext]): OBPReturnType[List[Customer]] = {
      Connector.connector.vend.getCustomersByCustomerLegalName(bankId, legalName, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def getCustomerByCustomerId(customerId : String, callContext: Option[CallContext]): OBPReturnType[Customer] = {
      Connector.connector.vend.getCustomerByCustomerId(customerId, callContext) map {
        unboxFullOrFail(_, callContext, s"$CustomerNotFoundByCustomerId. Current CustomerId($customerId)", 404)
      }
    }
    
    def checkCustomerNumberAvailable(bankId: BankId, customerNumber: String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Connector.connector.vend.checkCustomerNumberAvailable(bankId: BankId, customerNumber: String, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse", 400), i._2) 
      }
    }
    
    def checkAgentNumberAvailable(bankId: BankId, agentNumber: String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Connector.connector.vend.checkAgentNumberAvailable(bankId: BankId, agentNumber: String, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse", 400), i._2) 
      }
    }
    
    def getCustomerByCustomerNumber(customerNumber : String, bankId : BankId, callContext: Option[CallContext]): OBPReturnType[Customer] = {
      Connector.connector.vend.getCustomerByCustomerNumber(customerNumber, bankId, callContext) map {
        unboxFullOrFail(_, callContext, CustomerNotFound, 404)
      }
    }

    def getCustomerAddress(customerId : String, callContext: Option[CallContext]): OBPReturnType[List[CustomerAddress]] = {
      Connector.connector.vend.getCustomerAddress(customerId, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def createCustomerAddress(customerId: String,
                              line1: String,
                              line2: String,
                              line3: String,
                              city: String,
                              county: String,
                              state: String,
                              postcode: String,
                              countryCode: String,
                              status: String,
                              tags: String,
                              callContext: Option[CallContext]): OBPReturnType[CustomerAddress] = {
      Connector.connector.vend.createCustomerAddress(
        customerId,
        line1,
        line2,
        line3,
        city,
        county,
        state,
        postcode,
        countryCode,
        tags,
        status,
        callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def updateCustomerAddress(customerAddressId: String,
                              line1: String,
                              line2: String,
                              line3: String,
                              city: String,
                              county: String,
                              state: String,
                              postcode: String,
                              countryCode: String,
                              status: String,
                              tags: String,
                              callContext: Option[CallContext]): OBPReturnType[CustomerAddress] = {
      Connector.connector.vend.updateCustomerAddress(
        customerAddressId,
        line1,
        line2,
        line3,
        city,
        county,
        state,
        postcode,
        countryCode,
        tags,
        status,
        callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def deleteCustomerAddress(customerAddressId : String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Connector.connector.vend.deleteCustomerAddress(customerAddressId, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def createTaxResidence(customerId : String, domain: String, taxNumber: String, callContext: Option[CallContext]): OBPReturnType[TaxResidence] = {
      Connector.connector.vend.createTaxResidence(customerId, domain, taxNumber, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def getTaxResidences(customerId : String, callContext: Option[CallContext]): OBPReturnType[List[TaxResidence]] = {
      Connector.connector.vend.getTaxResidence(customerId, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def deleteTaxResidence(taxResienceId : String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Connector.connector.vend.deleteTaxResidence(taxResienceId, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def createUserInvitation(bankId: BankId, firstName: String, lastName: String, email: String, company: String, country: String, purpose: String, callContext: Option[CallContext]): OBPReturnType[UserInvitation] = Future {
      val response: Box[UserInvitation] = UserInvitationProvider.userInvitationProvider.vend.createUserInvitation(bankId, firstName, lastName, email, company, country, purpose)
      (unboxFullOrFail(response, callContext, s"$CannotCreateUserInvitation", 400), callContext)
    }
    def getUserInvitation(bankId: BankId, secretLink: Long, callContext: Option[CallContext]): OBPReturnType[UserInvitation] = Future {
      val response: Box[UserInvitation] = UserInvitationProvider.userInvitationProvider.vend.getUserInvitation(bankId, secretLink)
      (unboxFullOrFail(response, callContext, s"$CannotGetUserInvitation", 404), callContext)
    }
    def getUserInvitations(bankId: BankId, callContext: Option[CallContext]): OBPReturnType[List[UserInvitation]] = Future {
      val response = UserInvitationProvider.userInvitationProvider.vend.getUserInvitations(bankId)
      (unboxFullOrFail(response, callContext, s"$CannotGetUserInvitation", 400), callContext)
    }
    
    def getAdapterInfo(callContext: Option[CallContext]): OBPReturnType[InboundAdapterInfoInternal] = {
        Connector.connector.vend.getAdapterInfo(callContext) map {
          connectorEmptyResponse(_, callContext)
        }
    }

    def getEntitlementsByUserId(userId: String, callContext: Option[CallContext]): Future[List[Entitlement]] = {
      Entitlement.entitlement.vend.getEntitlementsByUserIdFuture(userId) map {
        connectorEmptyResponse(_, callContext)
      }
    }
    def getAgreementByUserId(userId: String, agreementType: String, callContext: Option[CallContext]): Future[Box[UserAgreement]] = {
      Future(UserAgreementProvider.userAgreementProvider.vend.getLastUserAgreement(userId, agreementType))
    }

    def getEntitlementsByBankId(bankId: String, callContext: Option[CallContext]): Future[List[Entitlement]] = {
      Entitlement.entitlement.vend.getEntitlementsByBankId(bankId) map {
        connectorEmptyResponse(_, callContext)
      }
    }

    def getEntitlementRequestsFuture(userId: String, callContext: Option[CallContext]): Future[List[EntitlementRequest]] = {
      EntitlementRequest.entitlementRequest.vend.getEntitlementRequestsFuture(userId) map {
        connectorEmptyResponse(_, callContext)
      }
    }
    def getEntitlementRequestsFuture(callContext: Option[CallContext]): Future[List[EntitlementRequest]] = {
      EntitlementRequest.entitlementRequest.vend.getEntitlementRequestsFuture() map {
        connectorEmptyResponse(_, callContext)
      }
    }
    def getEntitlementRequestsFuture(queryParams: List[OBPQueryParam], callContext: Option[CallContext]): Future[List[EntitlementRequest]] = {
      EntitlementRequest.entitlementRequest.vend.getEntitlementRequestsFuture(queryParams) map {
        connectorEmptyResponse(_, callContext)
      }
    }
    def getEntitlementRequestsFuture(userId: String, queryParams: List[OBPQueryParam], callContext: Option[CallContext]): Future[List[EntitlementRequest]] = {
      EntitlementRequest.entitlementRequest.vend.getEntitlementRequestsFuture(userId, queryParams) map {
        connectorEmptyResponse(_, callContext)
      }
    }

    def getCounterparties(bankId : BankId, accountId : AccountId, viewId : ViewId, callContext: Option[CallContext]): OBPReturnType[List[CounterpartyTrait]] = {
      Connector.connector.vend.getCounterparties(bankId,accountId,viewId, callContext) map { i=>
        (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def getMetadata(bankId : BankId, accountId : AccountId, counterpartyId : String, callContext: Option[CallContext]): Future[CounterpartyMetadata] = {
      Future(Counterparties.counterparties.vend.getMetadata(bankId, accountId, counterpartyId)) map {
        x => fullBoxOrException(x ~> APIFailureNewStyle(CounterpartyNotFoundByCounterpartyId, 400, callContext.map(_.toLight)))
      } map { unboxFull(_) }
    }

    /**
     * This returns the counterparty COUNTERPARTY_ID only if it belongs to the account BANK_ID / ACCOUNT_ID.
     * A counterparty id is unique on its own, but the caller's access is checked for one account, so a
     * counterparty of any other account must be treated as not found. The check is made here, whatever
     * the connector returns, so that every endpoint which names a bank and account is held to them.
     */
    def getCounterpartyTrait(bankId : BankId, accountId : AccountId, counterpartyId : String, callContext: Option[CallContext]): OBPReturnType[CounterpartyTrait] =
    {
      Connector.connector.vend.getCounterpartyTrait(bankId, accountId, counterpartyId, callContext) map { i =>
        val counterpartyOfThisAccount = i._1.filter(counterparty =>
          counterparty.thisBankId == bankId.value && counterparty.thisAccountId == accountId.value)
        (unboxFullOrFail(counterpartyOfThisAccount, callContext, s"$CounterpartyNotFoundByCounterpartyId Current counterpartyId($counterpartyId) ", 400),
          i._2)
      }
    }

    def isEnabledTransactionRequests(callContext: Option[CallContext]): Future[Box[Unit]] = Helper.booleanToFuture(failMsg = TransactionRequestsNotEnabled, cc=callContext)(APIUtil.getPropsAsBoolValue("transactionRequests_enabled", false))

    /**
     * Wraps a computation `f` in a Future, capturing exceptions and returning detailed error messages.
     *
     * @param failMsg     Base error message to return if the computation fails.
     * @param failCode    HTTP status code to return on failure (default: 400).
     * @param callContext Optional call context for logging or metadata.
     * @param f           The computation to execute (call-by-name to defer evaluation).
     * @param m           Implicit Manifest for type `T` (handled by Scala compiler).
     * @return Future[T]  Success: Result of `f`; Failure: Detailed error message.
     */
    def tryons[T](
      failMsg: String,
      failCode: Int = 400,
      callContext: Option[CallContext]
    )(f: => T)(implicit m: Manifest[T]): Future[T] = {
      Future {
        try {
          // Attempt to execute `f` and wrap the result in `Full` (success) or `Failure` (error)
          tryo(f) match {
            case Full(result) =>
              Full(result)  // Success: Forward the result
            case Failure(msg, _, _) =>
              // `tryo` encountered an exception (e.g., validation error)
              Failure(s"$failMsg. Details: $msg", Empty, Empty)
            case Empty =>
              // Edge case: Empty result (unlikely but handled defensively)
              Failure(s"$failMsg. Details: Empty result", Empty, Empty)
          }
        } catch {
          case e: Exception =>
            // Directly caught exception (e.g., JSON parsing error)
            Failure(s"$failMsg. Details: ${e.getMessage}", Full(e), Empty)
        }
      } map {
        x => 
          unboxFullOrFail(x, callContext, failMsg, failCode)
      }
    }

    def extractHttpParamsFromUrl(url: String): Future[List[HTTPParam]] = {
      createHttpParamsByUrlFuture(url) map { unboxFull(_) }
    }
    def createObpParams(httpParams: List[HTTPParam], allowedParams: List[String], callContext: Option[CallContext]): OBPReturnType[List[OBPQueryParam]] = {
      val httpParamsAllowed = httpParams.filter(
        x => allowedParams.contains(x.name)
      )
      createQueriesByHttpParamsFuture(httpParamsAllowed, callContext)
    }
    
    def extractQueryParams(url: String,
                           allowedParams: List[String],
                           callContext: Option[CallContext]): OBPReturnType[List[OBPQueryParam]] = {
      val httpParams = createHttpParamsByUrl(url).toList.flatten
      val httpParamsAllowed = httpParams.filter(
        x => allowedParams.contains(x.name)
      )
      createQueriesByHttpParamsFuture(httpParamsAllowed, callContext)
    }
    
    
    def isValidCurrencyISOCode(currencyCode: String,  callContext: Option[CallContext]) = {
      tryons(failMsg = InvalidISOCurrencyCode+s" Current currencyCode is $currencyCode",400, callContext) {
        assert(APIUtil.isValidCurrencyISOCode(currencyCode))
      }
    }
    def isValidCurrencyISOCode(currencyCode: String, failMsg: String, callContext: Option[CallContext])= {
      tryons(failMsg = failMsg,400, callContext) {
        assert(APIUtil.isValidCurrencyISOCode(currencyCode))
      }
    }

    /**
     * as check entitlement methods return map parameter,
     * do request payload validation with json-schema
     * @param callContext callContext
     * @param boxResult hasXXEntitlement method return value, if validation fail, return fail box or throw exception for Future type
     * @tparam T
     * @return
     */
    private def validateRequestPayload[T](callContext: Option[CallContext])(boxResult: Box[T]): Box[T] = {
      val interceptResult: Option[JsonResponse] = callContext.flatMap(_.resourceDocument)
        .filter(v => v.isNotEndpointAuthCheck)                           // endpoint not do auth check automatic
        .flatMap(v => afterAuthenticateInterceptResult(callContext, v.operationId)) // request payload validation error message

      if(boxResult.isEmpty || interceptResult.isEmpty) {
        boxResult
      } else {
        val jsonResponse = interceptResult.get // not empty: checked above
        throw JsonResponseException(jsonResponse)
      }
    }

    @deprecated("Use handleEntitlementsAndScopes instead. It checks virtual roles (super_admin, oidc_operator), Scopes, and just-in-time entitlements in addition to Entitlements.", "OBP v6.0.0")
    def hasEntitlement(bankId: String, userId: String, role: ApiRole, callContext: Option[CallContext], errorMsg: String = ""): Future[Box[Unit]] = {
      val errorInfo =
        if(StringUtils.isBlank(errorMsg)&& !bankId.isEmpty) UserHasMissingRoles + role.toString() + s" at Bank($bankId)" 
        else if(StringUtils.isBlank(errorMsg)&& bankId.isEmpty) UserHasMissingRoles + role.toString() 
        else errorMsg

      Helper.booleanToFuture(errorInfo, cc=callContext) {
        APIUtil.holdsVirtualRole(userId, role) || APIUtil.hasEntitlement(bankId, userId, role)
      } map validateRequestPayload(callContext)
    }
    // scala not allow overload method both have default parameter, so this method name is just in order avoid the same name with hasEntitlement
    @deprecated("Use handleEntitlementsAndScopes instead. It checks virtual roles (super_admin, oidc_operator), Scopes, and just-in-time entitlements in addition to Entitlements.", "OBP v6.0.0")
    def ownEntitlement(bankId: String, userId: String, role: ApiRole,callContext: Option[CallContext], errorMsg: String = ""): Box[Unit] = {
      val errorInfo = if(StringUtils.isBlank(errorMsg)) UserHasMissingRoles + role.toString()
                      else errorMsg
      val boxResult = Helper.booleanToBox(APIUtil.hasEntitlement(bankId, userId, role), errorInfo)
      validateRequestPayload(callContext)(boxResult)
    }
    
    @deprecated("Use handleEntitlementsAndScopes instead. It checks virtual roles (super_admin, oidc_operator), Scopes, and just-in-time entitlements in addition to Entitlements.", "OBP v6.0.0")
    def hasAtLeastOneEntitlement(failMsg: => String)(bankId: String, userId: String, roles: List[ApiRole], callContext: Option[CallContext]): Future[Box[Unit]] =
      Helper.booleanToFuture(failMsg, cc=callContext) {
        APIUtil.hasAtLeastOneEntitlement(bankId, userId, roles)
      } map validateRequestPayload(callContext)

    def handleEntitlementsAndScopes(failMsg: => String)(bankId: String, userId: String, roles: List[ApiRole], callContext: Option[CallContext]): Future[Box[Unit]] =
      Helper.booleanToFuture(failMsg, cc=callContext) {
        APIUtil.handleAccessControlRegardingEntitlementsAndScopes(bankId, userId, APIUtil.getConsumerPrimaryKey(callContext),roles)
      } map validateRequestPayload(callContext)

    @deprecated("Use handleEntitlementsAndScopes instead. It checks virtual roles (super_admin, oidc_operator), Scopes, and just-in-time entitlements in addition to Entitlements.", "OBP v6.0.0")
    def hasAtLeastOneEntitlement(bankId: String, userId: String, roles: List[ApiRole], callContext: Option[CallContext]): Future[Box[Unit]] = {
      val errorMessage = if (roles.filter(_.requiresBankId).isEmpty) UserHasMissingRoles + roles.mkString(" or ") else UserHasMissingRoles + roles.mkString(" or ") + s" for BankId($bankId)."
      hasAtLeastOneEntitlement(errorMessage)(bankId, userId, roles, callContext)
    }
    def handleEntitlementsAndScopes(bankId: String, userId: String, roles: List[ApiRole], callContext: Option[CallContext]): Future[Box[Unit]] = {
      val errorMessage = if (roles.filter(_.requiresBankId).isEmpty) UserHasMissingRoles + roles.mkString(" or ") else UserHasMissingRoles + roles.mkString(" or ") + s" for BankId($bankId)."
      handleEntitlementsAndScopes(errorMessage)(bankId, userId, roles, callContext)
    }

    @deprecated("Use handleEntitlementsAndScopes instead. It checks virtual roles (super_admin, oidc_operator), Scopes, and just-in-time entitlements in addition to Entitlements.", "OBP v6.0.0")
    def hasAllEntitlements(bankId: String, userId: String, roles: List[ApiRole], callContext: Option[CallContext]): Box[Unit] = {
      val errorMessage = if (roles.filter(_.requiresBankId).isEmpty)
        s"$UserHasMissingRoles${roles.mkString(" and ")} entitlements are required."
      else
        s"$UserHasMissingRoles${roles.mkString(" and ")} entitlements are required for BankId($bankId)."

      val boxResult = Helper.booleanToBox(APIUtil.hasAllEntitlements(bankId, userId, roles), errorMessage)
      validateRequestPayload(callContext)(boxResult)
    }

    @deprecated("Use handleEntitlementsAndScopes instead. It checks virtual roles (super_admin, oidc_operator), Scopes, and just-in-time entitlements in addition to Entitlements.", "OBP v6.0.0")
    def hasAllEntitlements(bankId: String, userId: String, specificBankRoles: List[ApiRole], anyBankRoles: List[ApiRole], callContext: Option[CallContext]): Box[Unit] = {
      val errorMsg = UserHasMissingRoles + specificBankRoles.mkString(" and ") + " OR " + anyBankRoles.mkString(" and ") + " entitlements are required."
      val boxResult = Helper.booleanToBox(
        APIUtil.hasAllEntitlements(bankId, userId, specificBankRoles) || APIUtil.hasAllEntitlements("", userId, anyBankRoles),
        errorMsg)
      validateRequestPayload(callContext)(boxResult)
    }

    @deprecated("Use handleEntitlementsAndScopes instead. It checks virtual roles (super_admin, oidc_operator), Scopes, and just-in-time entitlements in addition to Entitlements.", "OBP v6.0.0")
    def hasEntitlementAndScope(bankId: String, userId: String, consumerId: String, role: ApiRole, callContext: Option[CallContext]): Box[EntitlementAndScopeStatus] = {
      val boxResult = APIUtil.hasEntitlementAndScope(bankId, userId, consumerId, role)
      validateRequestPayload(callContext)(boxResult)
    }

    def createUserAuthContext(user: User, key: String, value: String,  callContext: Option[CallContext]): OBPReturnType[UserAuthContext] = 
      for{
        (userAuthContext, callContext) <- Connector.connector.vend.createUserAuthContext(user.userId, key, value, callContext) map { 
          i => (connectorEmptyResponse(i._1, callContext), i._2)
        }
        _ <- AuthUser.refreshUser(user, callContext)
      }yield{
        (userAuthContext, callContext)
      }
    
    def createUserAuthContextUpdate(userId: String, key: String, value: String, callContext: Option[CallContext]): OBPReturnType[UserAuthContextUpdate] = {
      Connector.connector.vend.createUserAuthContextUpdate(userId, key, value, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def getUserAuthContexts(userId: String, callContext: Option[CallContext]): OBPReturnType[List[UserAuthContext]] = {
      Connector.connector.vend.getUserAuthContexts(userId, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def deleteUserAuthContexts(userId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Connector.connector.vend.deleteUserAuthContexts(userId, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def deleteUserAuthContextById(user: User, userAuthContextId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      for {
        (userAuthContext, callContext) <- Connector.connector.vend.deleteUserAuthContextById(userAuthContextId, callContext)  map {
          i => (connectorEmptyResponse(i._1, callContext), i._2)
        }
        _ <- AuthUser.refreshUser(user, callContext)
      } yield {
        (userAuthContext, callContext)
      }
    
    def deleteUser(userPrimaryKey: UserPrimaryKey, callContext: Option[CallContext]): OBPReturnType[Boolean] = Future {
      AuthUser.scrambleAuthUser(userPrimaryKey) match {
        case Full(true) =>
          Users.users.vend.scrambleDataOfResourceUser(userPrimaryKey) match {
            case Full(true) =>
              val createdByUserInvitationId: String = Users.users.vend.getUserByResourceUserId(userPrimaryKey.value).flatMap(_.createdByUserInvitationId).getOrElse(generateUUID())
              (UserInvitationProvider.userInvitationProvider.vend.scrambleUserInvitation(createdByUserInvitationId).getOrElse(false), callContext)
            case _ =>
              (false, callContext)
          }
        case _ =>
          (false, callContext)
      }
    }
    def validateUser(userPrimaryKey: UserPrimaryKey, callContext: Option[CallContext]): OBPReturnType[AuthUser] = Future {
      val response = AuthUser.validateAuthUser(userPrimaryKey)
      (unboxFullOrFail(response, callContext, s"$UserNotFoundById", 404), callContext)
    }

    def findByUserId(userId: String, callContext: Option[CallContext]): OBPReturnType[User] = {
      Future { UserX.findByUserId(userId).map(user =>(user, callContext))} map {
        unboxFullOrFail(_, callContext, s"$UserNotFoundById Current USER_ID($userId)", 404)
      }
    }
  
    def getOrCreateResourceUser(provider: String, username: String, callContext: Option[CallContext]): OBPReturnType[User] = {
      Future { UserX.getOrCreateDauthResourceUser(provider, username).map(user =>(user, callContext))} map {
        unboxFullOrFail(_, callContext, s"$CannotGetOrCreateUser Current USERName($username) PROVIDER ($provider)", 404)
      }
    }
  
    def createTransactionRequestv210(
      u: User,
      viewId: ViewId,
      fromAccount: BankAccount,
      toAccount: BankAccount,
      transactionRequestType: TransactionRequestType,
      transactionRequestCommonBody: TransactionRequestCommonBodyJSON,
      detailsPlain: String,
      chargePolicy: String,
      challengeType: Option[String],
      scaMethod: Option[SCA],
      callContext: Option[CallContext]): OBPReturnType[TransactionRequest] =
    {
      Connector.connector.vend.createTransactionRequestv210(
        u: User,
        viewId: ViewId,
        fromAccount: BankAccount,
        toAccount: BankAccount,
        transactionRequestType: TransactionRequestType,
        transactionRequestCommonBody: TransactionRequestCommonBodyJSON,
        detailsPlain: String,
        chargePolicy: String,
        challengeType: Option[String],
        scaMethod: Option[SCA],
        callContext: Option[CallContext]
      ) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForGetTransactionRequests210", 400), i._2)
      }
    }  
    def createTransactionRequestv400(
                                      u: User,
                                      viewId: ViewId,
                                      fromAccount: BankAccount,
                                      toAccount: BankAccount,
                                      transactionRequestType: TransactionRequestType,
                                      transactionRequestCommonBody: TransactionRequestCommonBodyJSON,
                                      detailsPlain: String,
                                      chargePolicy: String,
                                      challengeType: Option[ChallengeType.Value],
                                      scaMethod: Option[SCA],
                                      reasons: Option[List[TransactionRequestReason]],
                                      callContext: Option[CallContext]): OBPReturnType[TransactionRequest] =
    {
      Connector.connector.vend.createTransactionRequestv400(
        u: User,
        viewId: ViewId,
        fromAccount: BankAccount,
        toAccount: BankAccount,
        transactionRequestType: TransactionRequestType,
        transactionRequestCommonBody: TransactionRequestCommonBodyJSON,
        detailsPlain: String,
        chargePolicy: String,
        challengeType = challengeType.map(_.toString),
        scaMethod: Option[SCA],
        reasons: Option[List[TransactionRequestReason]],
        callContext: Option[CallContext]
      ) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForGetTransactionRequests210", 400), i._2)
      }
    }
    
    def createTransactionRequestBGV1(
      initiator: Option[User],
      paymentServiceType: PaymentServiceTypes,
      transactionRequestType: TransactionRequestTypes,
      transactionRequestBody: BerlinGroupTransactionRequestCommonBodyJson,
      callContext: Option[CallContext]
    ): OBPReturnType[TransactionRequestBGV1] = {
      val response = if(paymentServiceType.equals(PaymentServiceTypes.payments)){
        Connector.connector.vend.createTransactionRequestSepaCreditTransfersBGV1(
          initiator: Option[User],
          paymentServiceType: PaymentServiceTypes,
          transactionRequestType: TransactionRequestTypes,
          transactionRequestBody.asInstanceOf[SepaCreditTransfersBerlinGroupV13],
          callContext: Option[CallContext]
        ) 
      }else if(paymentServiceType.equals(PaymentServiceTypes.periodic_payments)){
        Connector.connector.vend.createTransactionRequestPeriodicSepaCreditTransfersBGV1(
          initiator: Option[User],
          paymentServiceType: PaymentServiceTypes,
          transactionRequestType: TransactionRequestTypes,
          transactionRequestBody.asInstanceOf[PeriodicSepaCreditTransfersBerlinGroupV13],
          callContext: Option[CallContext]
        )
      }else Future(throw new RuntimeException(
        s"${InvalidTransactionRequestType.replaceAll("TRANSACTION_REQUEST_TYPE", "PAYMENT_SERVICE in the URL.")}: '${paymentServiceType}'.It should be `payments` or `periodic-payments` for now, will support `bulk-payments` soon"
      ))

      response map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForCreateTransactionRequestBGV1", 400), i._2)
      }
    }

    def notifyTransactionRequest(fromAccount: BankAccount, toAccount: BankAccount, transactionRequest: TransactionRequest, callContext: Option[CallContext]): OBPReturnType[TransactionRequestStatusValue] = {
      Connector.connector.vend.notifyTransactionRequest(fromAccount: BankAccount, toAccount: BankAccount, transactionRequest: TransactionRequest, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$TransactionRequestStatusNotInitiated Can't notify TransactionRequestId(${transactionRequest.id}) ", 400), i._2)
      }
    }
    
    def getCounterpartyByCounterpartyId(counterpartyId: CounterpartyId, callContext: Option[CallContext]): OBPReturnType[CounterpartyTrait] = 
    {
      Connector.connector.vend.getCounterpartyByCounterpartyId(counterpartyId: CounterpartyId, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$CounterpartyNotFoundByCounterpartyId Current counterpartyId($counterpartyId) ", 400),
          i._2)
      }
    }
    
    def deleteCounterpartyByCounterpartyId(counterpartyId: CounterpartyId, callContext: Option[CallContext]): OBPReturnType[Boolean] = 
    {
      Connector.connector.vend.deleteCounterpartyByCounterpartyId(counterpartyId: CounterpartyId, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$DeleteCounterpartyError Current counterpartyId($counterpartyId) ", 400),
          i._2)
      }
    }
    
    def saveTransactionRequestStatusImpl(transactionRequestId: TransactionRequestId, status: String, callContext: Option[CallContext]): OBPReturnType[Boolean] = 
    {
      Connector.connector.vend.saveTransactionRequestStatusImpl(transactionRequestId: TransactionRequestId, status: String, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse ${nameOf(saveTransactionRequestStatusImpl _)}", 400),
          i._2)
      }
    }
    def getBankAccountFromCounterparty(counterparty: CounterpartyTrait, isOutgoingAccount: Boolean, callContext: Option[CallContext]) : OBPReturnType[BankAccount] =
    {
      Connector.connector.vend.getBankAccountFromCounterparty(counterparty: CounterpartyTrait, isOutgoingAccount: Boolean, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse ${nameOf(getBankAccountFromCounterparty _)}", 400),
          i._2)
      }
    }
    
    def getCounterpartyByIban(iban: String, callContext: Option[CallContext]) : OBPReturnType[CounterpartyTrait] = 
    {
      Connector.connector.vend.getCounterpartyByIban(iban: String, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(
          i._1, 
          callContext, 
          s"$CounterpartyNotFoundByIban. Please check how do you create Counterparty, " +
            s"set the proper IBan value to `other_account_secondary_routing_address`. Current Iban = $iban ",
          404),
          i._2)
        
      }
    }

    def getCounterpartyByIbanAndBankAccountId(iban: String, bankId: BankId, accountId: AccountId, callContext: Option[CallContext]) : OBPReturnType[CounterpartyTrait] =
    {
      Connector.connector.vend.getCounterpartyByIbanAndBankAccountId(iban: String, bankId: BankId, accountId: AccountId, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(
          i._1,
          callContext,
          s"$CounterpartyNotFoundByIban. Please check how do you create Counterparty, " +
            s"set the proper Iban value to `other_account_secondary_routing_address`. Current Iban = $iban. " +
            s"Check also the bankId and the accountId, Current BankId = ${bankId.value}, Current AccountId = ${accountId.value}",
          404),
          i._2)
      }
    }

    def getOrCreateCounterparty(
      name: String,
      description: String,
      currency: String,
      createdByUserId: String,
      thisBankId: String,
      thisAccountId: String,
      thisViewId: String,
      otherBankRoutingScheme: String,
      otherBankRoutingAddress: String,
      otherBranchRoutingScheme: String,
      otherBranchRoutingAddress: String,
      otherAccountRoutingScheme: String,
      otherAccountRoutingAddress: String,
      otherAccountSecondaryRoutingScheme: String,
      otherAccountSecondaryRoutingAddress: String,
      callContext: Option[CallContext]
    ) : OBPReturnType[CounterpartyTrait] =
    {
      Connector.connector.vend.getOrCreateCounterparty(
        name: String,
        description: String,
        currency: String,
        createdByUserId: String,
        thisBankId: String,
        thisAccountId: String,
        thisViewId: String,
        otherBankRoutingScheme: String,
        otherBankRoutingAddress: String,
        otherBranchRoutingScheme: String,
        otherBranchRoutingAddress: String,
        otherAccountRoutingScheme: String,
        otherAccountRoutingAddress: String,
        otherAccountSecondaryRoutingScheme: String,
        otherAccountSecondaryRoutingAddress: String,
        callContext: Option[CallContext]
      ) map { i =>
        (unboxFullOrFail(
          i._1,
          callContext,
          s"$CreateCounterpartyError.",
          404),
          i._2)
      }
    }
    
    def getCounterpartyByRoutings(
      otherBankRoutingScheme: String,
      otherBankRoutingAddress: String,
      otherBranchRoutingScheme: String,
      otherBranchRoutingAddress: String,
      otherAccountRoutingScheme: String,
      otherAccountRoutingAddress: String,
      otherAccountSecondaryRoutingScheme: String,
      otherAccountSecondaryRoutingAddress: String,
      callContext: Option[CallContext]
    ) : OBPReturnType[CounterpartyTrait] =
    {
      Connector.connector.vend.getCounterpartyByRoutings(
        otherBankRoutingScheme: String,
        otherBankRoutingAddress: String,
        otherBranchRoutingScheme: String,
        otherBranchRoutingAddress: String,
        otherAccountRoutingScheme: String,
        otherAccountRoutingAddress: String,
        otherAccountSecondaryRoutingScheme: String,
        otherAccountSecondaryRoutingAddress: String,
        callContext: Option[CallContext]
      ) map { i =>
        (unboxFullOrFail(
          i._1,
          callContext,
          s"$CounterpartyNotFoundByRoutings. Current routings: " +
            s"otherBankRoutingScheme($otherBankRoutingScheme), " +
            s"otherBankRoutingAddress($otherBankRoutingAddress)"+
            s"otherBranchRoutingScheme($otherBranchRoutingScheme)"+
            s"otherBranchRoutingAddress($otherBranchRoutingAddress)"+
            s"otherAccountRoutingScheme($otherAccountRoutingScheme)"+
            s"otherAccountRoutingAddress($otherAccountRoutingAddress)"+
            s"otherAccountSecondaryRoutingScheme($otherAccountSecondaryRoutingScheme)"+
            s"otherAccountSecondaryRoutingAddress($otherAccountSecondaryRoutingAddress)"+
          404),
          i._2)
      }
    }
    
    def getTransactionRequestImpl(transactionRequestId: TransactionRequestId, callContext: Option[CallContext]): OBPReturnType[TransactionRequest] = 
    {
      //Note: this method is not over CBS yet, so use Future here.
      Future{ Connector.connector.vend.getTransactionRequestImpl(transactionRequestId, callContext)} map {
        unboxFullOrFail(_, callContext, s"$InvalidTransactionRequestId Current TransactionRequestId($transactionRequestId) ")
      }
    }
    
    def validateChallengeAnswer(challengeId: String, suppliedAnswer: String, suppliedAnswerType:SuppliedAnswerType.Value,  callContext: Option[CallContext]): OBPReturnType[Boolean] =
     Connector.connector.vend.validateChallengeAnswerV2(challengeId, suppliedAnswer, suppliedAnswerType, callContext) map { i =>
       (unboxFullOrFail(i._1, callContext, s"${
         InvalidChallengeAnswer
           .replace("answer may be expired.", s"answer may be expired (${transactionRequestChallengeTtl} seconds).")
           .replace("up your allowed attempts.", s"up your allowed attempts (${allowedAnswerTransactionRequestChallengeAttempts} times).")
       }"), i._2)
      }

    /**
     * Validate a challenge answer without checking the userId.
     * Used when a checker (different user) answers a challenge that was assigned to the maker,
     * in the single-challenge maker-checker scenario. The maker-checker check has already
     * verified this user is allowed to answer.
     */
    def validateChallengeAnswerWithoutUserIdCheck(
      challengeId: String,
      suppliedAnswer: String,
      suppliedAnswerType: SuppliedAnswerType.Value,
      callContext: Option[CallContext]
    ): OBPReturnType[Boolean] = {
      Future {
        val result = Challenges.ChallengeProvider.vend.validateChallenge(challengeId, suppliedAnswer, None)
        (Full(result.isDefined), callContext)
      } map { i =>
        (unboxFullOrFail(i._1, callContext, s"${
          InvalidChallengeAnswer
            .replace("answer may be expired.", s"answer may be expired (${transactionRequestChallengeTtl} seconds).")
            .replace("up your allowed attempts.", s"up your allowed attempts (${allowedAnswerTransactionRequestChallengeAttempts} times).")
        }"), i._2)
      }
    }

    def allChallengesSuccessfullyAnswered(
      bankId: BankId,
      accountId: AccountId,
      transReqId: TransactionRequestId,
      callContext: Option[CallContext]
    ): OBPReturnType[Boolean] = 
     Connector.connector.vend.allChallengesSuccessfullyAnswered(
       bankId: BankId,
       accountId: AccountId,
       transReqId: TransactionRequestId,
       callContext: Option[CallContext]
       ) map { i =>
       (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse"), i._2)
     }
    
    def validateAndCheckIbanNumber(iban: String, callContext: Option[CallContext]): OBPReturnType[IbanChecker] = 
     Connector.connector.vend.validateAndCheckIbanNumber(iban: String, callContext: Option[CallContext]) map { i =>
       (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse() "), i._2)
      }

    // The challenge types raised on a Berlin Group payment: one to execute it, one to cancel it.
    private val berlinGroupPaymentChallengeTypes: Set[ChallengeType.Value] =
      Set(ChallengeType.BERLIN_GROUP_PAYMENT_CHALLENGE, ChallengeType.BERLIN_GROUP_PAYMENT_CANCELLATION_CHALLENGE)

    //At moment this method is used for Berlin Group Payments and Consents
    def validateChallengeAnswerC4(
      challengeType: ChallengeType.Value,
      transactionRequestId: Option[String], 
      consentId: Option[String], 
      challengeId: String,
      suppliedAnswer: String,
      suppliedAnswerType: SuppliedAnswerType.Value,
      callContext: Option[CallContext]
    ): OBPReturnType[ChallengeTrait] = {
      if(berlinGroupPaymentChallengeTypes.contains(challengeType) && transactionRequestId.isEmpty ){
        Future{ throw new Exception(s"$UnknownError The following parameters can not be empty for BERLINGROUP_PAYMENT_CHALLENGE challengeType: paymentId($transactionRequestId) ")}
      }else if(challengeType == ChallengeType.BERLIN_GROUP_CONSENT_CHALLENGE && consentId.isEmpty ){
        Future{ throw new Exception(s"$UnknownError The following parameters can not be empty for BERLINGROUP_CONSENT_CHALLENGE challengeType: consentId($consentId) ")}
      }else{
        Connector.connector.vend.validateChallengeAnswerC4(
          transactionRequestId: Option[String],
          consentId: Option[String],
          challengeId: String,
          suppliedAnswer: String,
          suppliedAnswerType: SuppliedAnswerType.Value,
          callContext: Option[CallContext]
        ) map { i =>
          (unboxFullOrFail(i._1, callContext, s"${
            InvalidChallengeAnswer
              .replace("answer may be expired.", s"answer may be expired (${transactionRequestChallengeTtl} seconds).")
              .replace("up your allowed attempts.", s"up your allowed attempts (${allowedAnswerTransactionRequestChallengeAttempts} times).")
          }"), i._2)
        }
      }
    }

    //At moment this method is used for Berlin Group SigningBasketsApi.scala
    def validateChallengeAnswerC5(
      challengeType: ChallengeType.Value,
      transactionRequestId: Option[String],
      consentId: Option[String],
      basketId: Option[String],
      challengeId: String,
      suppliedAnswer: String,
      suppliedAnswerType: SuppliedAnswerType.Value,
      callContext: Option[CallContext]
    ): OBPReturnType[Box[ChallengeTrait]] = {
      if(berlinGroupPaymentChallengeTypes.contains(challengeType) && transactionRequestId.isEmpty ){
        Future{ throw new Exception(s"$UnknownError The following parameters can not be empty for BERLINGROUP_PAYMENT_CHALLENGE challengeType: paymentId($transactionRequestId) ")}
      } else if(challengeType == ChallengeType.BERLIN_GROUP_CONSENT_CHALLENGE && consentId.isEmpty ){
        Future{ throw new Exception(s"$UnknownError The following parameters can not be empty for BERLINGROUP_CONSENT_CHALLENGE challengeType: consentId($consentId) ")}
      } else if(challengeType == ChallengeType.BERLIN_GROUP_SIGNING_BASKETS_CHALLENGE && basketId.isEmpty ){
        Future{ throw new Exception(s"$UnknownError The following parameters can not be empty for BERLINGROUP_CONSENT_CHALLENGE challengeType: basketId($basketId) ")}
      } else {
        Connector.connector.vend.validateChallengeAnswerC5(
          transactionRequestId: Option[String],
          consentId: Option[String],
          basketId: Option[String],
          challengeId: String,
          suppliedAnswer: String,
          suppliedAnswerType: SuppliedAnswerType.Value,
          callContext: Option[CallContext]
        )
      }
    }

    /**
     * 
     * @param userIds OBP support multiple challenges, we can ask different users to answer different challenges
     * @param challengeType OBP support different challenge types, @see the Enum ChallengeType
     * @param scaMethod @see the Enum StrongCustomerAuthentication
     * @param scaStatus @see the Enum StrongCustomerAuthenticationStatus
     * @param transactionRequestId it is also the BelinGroup PaymentId
     * @param consentId 
     * @param authenticationMethodId this is used for BelinGroup Consent
     * @param callContext
     * @return
     */
    def createChallengesC2(
      userIds: List[String],
      challengeType: ChallengeType.Value,
      transactionRequestId: Option[String],
      scaMethod: Option[SCA],
      scaStatus: Option[SCAStatus],//Only use for BerlinGroup Now
      consentId: Option[String], // Note: consentId and transactionRequestId are exclusive here.
      authenticationMethodId: Option[String],
      callContext: Option[CallContext]
    ) : OBPReturnType[List[ChallengeTrait]] = {
      if(berlinGroupPaymentChallengeTypes.contains(challengeType) && (transactionRequestId.isEmpty || scaStatus.isEmpty || scaMethod.isEmpty)){
        Future{ throw new Exception(s"$UnknownError The following parameters can not be empty for BERLINGROUP_PAYMENT challengeType: paymentId($transactionRequestId), scaStatus($scaStatus), scaMethod($scaMethod) ")}
      }else if(challengeType == ChallengeType.BERLIN_GROUP_CONSENT_CHALLENGE && (consentId.isEmpty || scaStatus.isEmpty || scaMethod.isEmpty)){
        Future{ throw new Exception(s"$UnknownError The following parameters can not be empty for BERLINGROUP_CONSENT challengeType: consentId($consentId), scaStatus($scaStatus), scaMethod($scaMethod) ")}
      }else{
        Connector.connector.vend.createChallengesC2(
          userIds: List[String],
          challengeType: ChallengeType.Value,
          transactionRequestId: Option[String],
          scaMethod: Option[SCA],
          scaStatus: Option[SCAStatus],//Only use for BerlinGroup Now
          consentId: Option[String], // Note: consentId and transactionRequestId are exclusive here.
          authenticationMethodId: Option[String],
          callContext: Option[CallContext]
        ) map { i =>
          (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForCreateChallenge ", 400), i._2)
        }
      }
    }

    /**
     *
     * @param userIds OBP support multiple challenges, we can ask different users to answer different challenges
     * @param challengeType OBP support different challenge types, @see the Enum ChallengeType
     * @param scaMethod @see the Enum StrongCustomerAuthentication
     * @param scaStatus @see the Enum StrongCustomerAuthenticationStatus
     * @param transactionRequestId it is also the BelinGroup PaymentId
     * @param consentId
     * @param basketId
     * @param authenticationMethodId this is used for BelinGroup Consent
     * @param callContext
     * @return
     */
    def createChallengesC3(
      userIds: List[String],
      challengeType: ChallengeType.Value,
      transactionRequestId: Option[String],
      scaMethod: Option[SCA],
      scaStatus: Option[SCAStatus],//Only use for BerlinGroup Now
      consentId: Option[String], // Note: consentId and transactionRequestId and basketId are exclusive here.
      basketId: Option[String], // Note: consentId and transactionRequestId and basketId are exclusive here.
      authenticationMethodId: Option[String],
      callContext: Option[CallContext]
    ) : OBPReturnType[List[ChallengeTrait]] = {
      if(berlinGroupPaymentChallengeTypes.contains(challengeType) && (transactionRequestId.isEmpty || scaStatus.isEmpty || scaMethod.isEmpty)){
        Future{ throw new Exception(s"$UnknownError The following parameters can not be empty for BERLINGROUP_PAYMENT challengeType: paymentId($transactionRequestId), scaStatus($scaStatus), scaMethod($scaMethod) ")}
      } else if(challengeType == ChallengeType.BERLIN_GROUP_CONSENT_CHALLENGE && (consentId.isEmpty || scaStatus.isEmpty || scaMethod.isEmpty)){
        Future{ throw new Exception(s"$UnknownError The following parameters can not be empty for BERLINGROUP_CONSENT challengeType: consentId($consentId), scaStatus($scaStatus), scaMethod($scaMethod) ")}
      } else if(challengeType == ChallengeType.BERLIN_GROUP_SIGNING_BASKETS_CHALLENGE && (basketId.isEmpty || scaStatus.isEmpty || scaMethod.isEmpty)){
        Future{ throw new Exception(s"$UnknownError The following parameters can not be empty for BERLINGROUP_CONSENT challengeType: basketId($basketId), scaStatus($scaStatus), scaMethod($scaMethod) ")}
      } else {
        Connector.connector.vend.createChallengesC3(
          userIds: List[String],
          challengeType: ChallengeType.Value,
          transactionRequestId: Option[String],
          scaMethod: Option[SCA],
          scaStatus: Option[SCAStatus],//Only use for BerlinGroup Now
          consentId: Option[String], // Note: consentId and transactionRequestId and consentId  are exclusive here.
          basketId: Option[String], // Note: consentId and transactionRequestId and consentId are exclusive here.
          authenticationMethodId: Option[String],
          callContext: Option[CallContext]
        ) map { i =>
          (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForCreateChallenge ", 400), i._2)
        }
      }
    }
    
    def getChallengesByTransactionRequestId(
      transactionRequestId: String, 
      callContext:  Option[CallContext]
    ): OBPReturnType[List[ChallengeTrait]] = {
      Connector.connector.vend.getChallengesByTransactionRequestId(
        transactionRequestId: String,
        callContext:  Option[CallContext]
      ) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidChallengeTransactionRequestId Current transactionRequestId($transactionRequestId) ", 400), i._2)
      }
    }    
    def getChallengesByConsentId(
      consentId: String, 
      callContext:  Option[CallContext]
    ): OBPReturnType[List[ChallengeTrait]] = {
      Connector.connector.vend.getChallengesByConsentId(
        consentId: String,
        callContext:  Option[CallContext]
      ) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidChallengeTransactionRequestId Current transactionRequestId($consentId) ", 400), i._2)
      }
    }
    def getChallengesByBasketId(
      basketId: String,
      callContext:  Option[CallContext]
    ): OBPReturnType[List[ChallengeTrait]] = {
      Connector.connector.vend.getChallengesByBasketId(
        basketId: String,
        callContext:  Option[CallContext]
      ) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidChallengeTransactionRequestId Current basketId($basketId) ", 400), i._2)
      }
    }

    def getChallenge(
      challengeId: String, 
      callContext:  Option[CallContext]
    ): OBPReturnType[ChallengeTrait] = {
      Connector.connector.vend.getChallenge(
        challengeId: String,
        callContext:  Option[CallContext]
      ) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidChallengeChallengeId Current challengeId($challengeId) ", 400), i._2)
      }
    } 
    
    def createTransactionAfterChallengeV300(
      initiator: User,
      fromAccount: BankAccount,
      transReqId: TransactionRequestId,
      transactionRequestType: TransactionRequestType,
      callContext: Option[CallContext]): OBPReturnType[TransactionRequest] = 
    {
      Connector.connector.vend.createTransactionAfterChallengev300(
        initiator: User,
        fromAccount: BankAccount,
        transReqId: TransactionRequestId,
        transactionRequestType: TransactionRequestType,
        callContext: Option[CallContext]
      ) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForCreateTransactionAfterChallengev300 ", 400), i._2)
      }
      
    }
    
    def createTransactionAfterChallengeV210(fromAccount: BankAccount, transactionRequest: TransactionRequest, callContext: Option[CallContext]): OBPReturnType[TransactionRequest] =
      Connector.connector.vend.createTransactionAfterChallengeV210(fromAccount: BankAccount, transactionRequest: TransactionRequest, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForCreateTransactionAfterChallengev300 ", 400), i._2)
      } 
    
    def makePaymentv210(fromAccount: BankAccount,
                      toAccount: BankAccount,
                      transactionRequestId: TransactionRequestId,
                      transactionRequestCommonBody: TransactionRequestCommonBodyJSON,
                      amount: BigDecimal,
                      description: String,
                      transactionRequestType: TransactionRequestType,
                      chargePolicy: String,
                      callContext: Option[CallContext]): OBPReturnType[TransactionId]=
      Connector.connector.vend.makePaymentv210(
        fromAccount: BankAccount,
        toAccount: BankAccount,
        transactionRequestId: TransactionRequestId,
        transactionRequestCommonBody: TransactionRequestCommonBodyJSON,
        amount: BigDecimal,
        description: String,
        transactionRequestType: TransactionRequestType,
        chargePolicy: String, 
        callContext: Option[CallContext]
      ) map { i => 
        (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForMakePayment ",400), i._2)
      }

    def getChargeValue(chargeLevelAmount: BigDecimal, transactionRequestCommonBodyAmount: BigDecimal, callContext: Option[CallContext]): OBPReturnType[String] =
      Connector.connector.vend.getChargeValue(
        chargeLevelAmount: BigDecimal, 
        transactionRequestCommonBodyAmount: BigDecimal, 
        callContext: Option[CallContext]
      ) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$GetChargeValueError ", 400), i._2)
      }

    def getStatus(challengeThresholdAmount: BigDecimal, transactionRequestCommonBodyAmount: BigDecimal, transactionRequestType: TransactionRequestType, callContext: Option[CallContext]): OBPReturnType[TransactionRequestStatus.Value]=
      Connector.connector.vend.getStatus(
        challengeThresholdAmount: BigDecimal, 
        transactionRequestCommonBodyAmount: BigDecimal, 
        transactionRequestType: TransactionRequestType, 
        callContext: Option[CallContext]
      ) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForGetStatus ", 400), i._2)
      }
      
    def getTransactionRequestTypeCharges(bankId: BankId, accountId: AccountId, viewId: ViewId, transactionRequestTypes: List[TransactionRequestType], callContext: Option[CallContext]):OBPReturnType[List[TransactionRequestTypeCharge]] = 
      Connector.connector.vend.getTransactionRequestTypeCharges(bankId: BankId, accountId: AccountId, viewId: ViewId, transactionRequestTypes: List[TransactionRequestType], callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$GetTransactionRequestTypeChargesError ", 400), i._2)
      }
    
    def saveDoubleEntryBookTransaction(doubleEntryTransaction: DoubleEntryTransaction, callContext: Option[CallContext]): OBPReturnType[DoubleEntryTransaction] =
      Connector.connector.vend.saveDoubleEntryBookTransaction(doubleEntryTransaction: DoubleEntryTransaction, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForSaveDoubleEntryBookTransaction ", 400), i._2)
      }

    def getDoubleEntryBookTransaction(bankId: BankId, accountId: AccountId, transactionId: TransactionId, callContext: Option[CallContext]): OBPReturnType[DoubleEntryTransaction] =
      Connector.connector.vend.getDoubleEntryBookTransaction(bankId: BankId, accountId: AccountId, transactionId: TransactionId, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$DoubleEntryTransactionNotFound ", 404), i._2)
      }
    def getBalancingTransaction(transactionId: TransactionId, callContext: Option[CallContext]): OBPReturnType[DoubleEntryTransaction] =
      Connector.connector.vend.getBalancingTransaction(transactionId: TransactionId, callContext: Option[CallContext]) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$DoubleEntryTransactionNotFound ", 404), i._2)
      }

    def cancelPaymentV400(transactionId: TransactionId, callContext: Option[CallContext]): OBPReturnType[CancelPayment] = {
      Connector.connector.vend.cancelPaymentV400(transactionId: TransactionId, callContext) map { i =>
        (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponseForCancelPayment ",400), i._2)
      }
    }

    /**
     * Fails with InvalidConnectorResponseForConfirmPaymentCancellation when the bank refused, and with
     * PaymentCancellationOutcomeUnknown when no answer came: then the bank may have cancelled the payment.
     */
    def confirmPaymentCancellation(transactionRequestId: TransactionRequestId, transactionId: TransactionId,
                                   challengeId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      // A refusal is an answer OBP could read, or a connector that never asked the bank because it does not implement
      // this. Anything else leaves it open whether the bank cancelled: a failed Future, an empty or unreadable
      // answer (its message starts with INTERNAL-), a timeout, or a 5xx the bank, the adapter or a gateway gave.
      // Codes above 599 are the bank's own, so they come with an answer and say why it refused. 501 says the adapter
      // does not implement the call, and an adapter whose database lacks the procedure answers with
      // AdapterFunctionNotImplemented: in both cases the bank was never asked.
      val noAnswerCodes = List(AdapterUnknownError, AdapterTimeOurError).map(_.takeWhile(_ != ':'))
      def saysNothing(httpCode: Int, message: String): Boolean =
        ((500 to 599).contains(httpCode) && httpCode != 501) || httpCode == 408 || Option(message).exists(_.startsWith("INTERNAL-"))
      def isNoAnswer(answer: Box[Boolean]): Boolean = answer match {
        case Full(_) => false
        case Empty => true
        case ParamFailure(_, _, _, failure: APIFailureNewStyle) if saysNothing(failure.failCode, failure.failMsg) => true
        case ParamFailure(_, _, _, failure: APIFailure) if saysNothing(failure.responseCode, failure.msg) => true
        case Failure(message, _, _) => noAnswerCodes.exists(code => Option(message).exists(_.contains(code)))
      }
      // flatMap, so that an error thrown by the call itself is handled as a failed Future is. The request may hold
      // the payment's lock, so what follows has to stay on its connection, whichever thread the answer comes in on.
      val answered = Future.unit.flatMap(_ =>
        Connector.connector.vend.confirmPaymentCancellation(transactionRequestId, transactionId, challengeId, callContext))
      ExecutionContext.keepThreadLocals(answered).recover {
        case error => (Failure(ErrorUtil.adapterUnknownError(error), Full(error), Empty), callContext)
      } map {
        case (noAnswer, _) if isNoAnswer(noAnswer) =>
          (unboxFullOrFail(noAnswer, callContext, s"$PaymentCancellationOutcomeUnknown ", 500), callContext)
        case (answer, updatedCallContext) =>
          // A connector that answers false has not cancelled the payment, which is no different from a refusal.
          (unboxFullOrFail(answer.filter(identity), callContext, s"$InvalidConnectorResponseForConfirmPaymentCancellation ", 400), updatedCallContext)
      }
    }

    def createOrUpdateProductAttribute(
      bankId: BankId,
      productCode: ProductCode,
      productAttributeId: Option[String],
      name: String,
      attributeType: ProductAttributeType.Value,
      value: String,
      isActive: Option[Boolean],
      callContext: Option[CallContext]
    ): OBPReturnType[ProductAttribute] = {
      Connector.connector.vend.createOrUpdateProductAttribute(
        bankId: BankId,
        productCode: ProductCode,
        productAttributeId: Option[String],
        name: String,
        attributeType: ProductAttributeType.Value,
        value: String,
        isActive: Option[Boolean],
        callContext: Option[CallContext]
      ) map {
          i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    
    def createOrUpdateProductFee(
      bankId: BankId,
      productCode: ProductCode,
      productFeeId: Option[String],
      name: String,
      isActive: Boolean,
      moreInfo: String,
      currency: String,
      amount: BigDecimal,
      frequency: String,
      `type`: String,
      callContext: Option[CallContext]
    ): OBPReturnType[ProductFeeTrait] = {
      Connector.connector.vend.createOrUpdateProductFee(
        bankId: BankId,
        productCode: ProductCode,
        productFeeId: Option[String],
        name: String,
        isActive: Boolean,
        moreInfo: String,
        currency: String,
        amount: BigDecimal,
        frequency: String,
        `type`: String,
        callContext: Option[CallContext]
      ) map { 
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def getProductFeeById(
      productFeeId: String, 
      callContext: Option[CallContext]
    ) : OBPReturnType[ProductFeeTrait] =
      Connector.connector.vend.getProductFeeById(
        productFeeId: String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, ProductFeeNotFoundById + " {" + productFeeId + "}", 404), i._2)
      }

    def deleteProductFee(
      productFeeId: String, 
      callContext: Option[CallContext]
    ) : OBPReturnType[Boolean] =
      Connector.connector.vend.deleteProductFee(
        productFeeId: String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, ProductFeeNotFoundById + " {" + productFeeId + "}", 404), i._2)
      }

    def getProductFeesFromProvider(
      bankId: BankId,
      productCode: ProductCode,
      callContext: Option[CallContext]
    ): OBPReturnType[List[ProductFeeTrait]] = {
      Connector.connector.vend.getProductFeesFromProvider(
        bankId: BankId,
        productCode: ProductCode,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    
    def createOrUpdateBankAttribute(
      bankId: BankId,
      bankAttributeId: Option[String],
      name: String,
      attributeType: BankAttributeType.Value,
      value: String,
      isActive: Option[Boolean],
      callContext: Option[CallContext]
    ): OBPReturnType[BankAttributeTrait] = {
      Connector.connector.vend.createOrUpdateBankAttribute(
        bankId: BankId,
        bankAttributeId: Option[String],
        name: String,
        attributeType: BankAttributeType.Value,
        value: String,
        isActive: Option[Boolean],
        callContext: Option[CallContext]
      ) map {
          i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    
    def createOrUpdateAtmAttribute(
      bankId: BankId,
      atmId: AtmId,
      atmAttributeId: Option[String],
      name: String,
      attributeType: AtmAttributeType.Value,
      value: String,
      isActive: Option[Boolean],
      callContext: Option[CallContext]
    ): OBPReturnType[AtmAttributeTrait] = {
      Connector.connector.vend.createOrUpdateAtmAttribute(
        bankId: BankId,
        atmId: AtmId,
        atmAttributeId: Option[String],
        name: String,
        attributeType: AtmAttributeType.Value,
        value: String,
        isActive: Option[Boolean],
        callContext: Option[CallContext]
      ) map {
          i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def getBankAttributesByBank(bankId: BankId,callContext: Option[CallContext]): OBPReturnType[List[BankAttributeTrait]] = {
      Connector.connector.vend.getBankAttributesByBank(
        bankId: BankId,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def getAtmAttributesByAtm(bank: BankId, atm: AtmId, callContext: Option[CallContext]): OBPReturnType[List[AtmAttributeTrait]] = {
      Connector.connector.vend.getAtmAttributesByAtm(
        bank: BankId,
        atm: AtmId,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def getProductAttributesByBankAndCode(
                                           bank: BankId,
                                           productCode: ProductCode,
                                           callContext: Option[CallContext]
                                         ): OBPReturnType[List[ProductAttribute]] = {
      Connector.connector.vend.getProductAttributesByBankAndCode(
        bank: BankId,
        productCode: ProductCode,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    
    def getProductAttributeById(
      productAttributeId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[ProductAttribute] = {
      Connector.connector.vend.getProductAttributeById(
        productAttributeId: String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$ProductAttributeNotFound Current PRODUCT_ATTRIBUTE_ID is $productAttributeId", 404), i._2)
      }
    }
    
    def getBankAttributeById(
      bankAttributeId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[BankAttributeTrait] = {
      Connector.connector.vend.getBankAttributeById(
        bankAttributeId: String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$BankAttributeNotFound Current BANK_ATTRIBUTE_ID is $bankAttributeId", 404), i._2)
      }
    }
    
    def getAtmAttributeById(
      atmAttributeId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[AtmAttributeTrait] = {
      Connector.connector.vend.getAtmAttributeById(
        atmAttributeId: String,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    
    def deleteBankAttribute(
      bankAttributeId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[Boolean] = {
      Connector.connector.vend.deleteBankAttribute(
        bankAttributeId: String,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    
    def deleteAtmAttribute(
      atmAttributeId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[Boolean] = {
      Connector.connector.vend.deleteAtmAttribute(
        atmAttributeId: String,
        callContext: Option[CallContext]
      ) map {
        x => (unboxFullOrFail(x._1, callContext, DeleteAtmAttributeError + s"Current ATM_ATTRIBUTE_ID is ${atmAttributeId}", 400), x._2)
      }
    } 
    
    def deleteAtmAttributesByAtmId(
      bankId: BankId,
      atmId: AtmId,
      callContext: Option[CallContext]
    ): OBPReturnType[Boolean] = {
      Connector.connector.vend.deleteAtmAttributesByAtmId(
        bankId: BankId,
        atmId: AtmId,
        callContext: Option[CallContext]
      ) map {
        x => (unboxFullOrFail(x._1, callContext, DeleteAtmAttributeError+ s"Current ATM_ID is ${atmId}", 400), x._2)
      }
    } 
    
    def deleteProductAttribute(
      productAttributeId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[Boolean] = {
      Connector.connector.vend.deleteProductAttribute(
        productAttributeId: String,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def getAccountAttributeById(accountAttributeId: String, callContext: Option[CallContext]): OBPReturnType[AccountAttribute] = 
      Connector.connector.vend.getAccountAttributeById(accountAttributeId: String, callContext: Option[CallContext]) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    
    def getTransactionAttributeById(transactionAttributeId: String, callContext: Option[CallContext]): OBPReturnType[TransactionAttribute] = 
      Connector.connector.vend.getTransactionAttributeById(transactionAttributeId: String, callContext: Option[CallContext]) map {
        x => (unboxFullOrFail(x._1, callContext, TransactionAttributeNotFound, 400), x._2)
      }

    def createOrUpdateAccountAttribute(
                                        bankId: BankId,
                                        accountId: AccountId,
                                        productCode: ProductCode,
                                        accountAttributeId: Option[String],
                                        name: String,
                                        attributeType: AccountAttributeType.Value,
                                        value: String,
                                        productInstanceCode: Option[String],
                                        callContext: Option[CallContext]
                                      ): OBPReturnType[AccountAttribute] = {
      Connector.connector.vend.createOrUpdateAccountAttribute(
        bankId: BankId,
        accountId: AccountId,
        productCode: ProductCode,
        accountAttributeId: Option[String],
        name: String,
        attributeType: AccountAttributeType.Value,
        value: String,
        productInstanceCode: Option[String],
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def createOrUpdateCustomerAttribute(
      bankId: BankId,
      customerId: CustomerId,
      customerAttributeId: Option[String],
      name: String,
      attributeType: CustomerAttributeType.Value,
      value: String,
      callContext: Option[CallContext]
    ): OBPReturnType[CustomerAttribute] = {
      Connector.connector.vend.createOrUpdateCustomerAttribute(
        bankId: BankId,
        customerId: CustomerId,
        customerAttributeId: Option[String],
        name: String,
        attributeType: CustomerAttributeType.Value,
        value: String,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def createOrUpdateTransactionAttribute(
      bankId: BankId,
      transactionId: TransactionId,
      transactionAttributeId: Option[String],
      name: String,
      attributeType: TransactionAttributeType.Value,
      value: String,
      callContext: Option[CallContext]
    ): OBPReturnType[TransactionAttribute] = {
      Connector.connector.vend.createOrUpdateTransactionAttribute(
        bankId: BankId,
        transactionId: TransactionId,
        transactionAttributeId: Option[String],
        name: String,
        attributeType: TransactionAttributeType.Value,
        value: String,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    
    def getUserAttributes(userId: String, callContext: Option[CallContext]): OBPReturnType[List[UserAttribute]] = {
      Connector.connector.vend.getUserAttributes(
        userId: String, callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    } 
    
    def getPersonalUserAttributes(userId: String, callContext: Option[CallContext]): OBPReturnType[List[UserAttribute]] = {
      Connector.connector.vend.getPersonalUserAttributes(
        userId: String, callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    } 
    
    
    def getNonPersonalUserAttributes(userId: String, callContext: Option[CallContext]): OBPReturnType[List[UserAttribute]] = {
      Connector.connector.vend.getNonPersonalUserAttributes(
        userId: String, callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    } 
    
    def getUserAttributesByUsers(userIds: List[String], callContext: Option[CallContext]): OBPReturnType[List[UserAttribute]] = {
      Connector.connector.vend.getUserAttributesByUsers(
        userIds, callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def createOrUpdateUserAttribute(
      userId: String,
      userAttributeId: Option[String],
      name: String,
      attributeType: UserAttributeType.Value,
      value: String,
      isPersonal: Boolean,
      callContext: Option[CallContext]
    ): OBPReturnType[UserAttribute] = {
      Connector.connector.vend.createOrUpdateUserAttribute(
        userId: String,
        userAttributeId: Option[String],
        name: String,
        attributeType: UserAttributeType.Value,
        value: String,
        isPersonal: Boolean,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    
    def createAccountAttributes(bankId: BankId,
                                accountId: AccountId,
                                productCode: ProductCode,
                                accountAttributes: List[ProductAttribute],
                                productInstanceCode: Option[String],
                                callContext: Option[CallContext]): OBPReturnType[List[AccountAttribute]] = {
      Connector.connector.vend.createAccountAttributes(
        bankId: BankId,
        accountId: AccountId,
        productCode: ProductCode,
        accountAttributes,
        productInstanceCode: Option[String],
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def getAccountAttributesByAccount(bankId: BankId,
                                      accountId: AccountId,
                                      callContext: Option[CallContext]): OBPReturnType[List[AccountAttribute]] = {
      Connector.connector.vend.getAccountAttributesByAccount(
        bankId: BankId,
        accountId: AccountId,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def getAccountAttributesForAccounts(bankId: BankId,
                                        accounts: List[BankAccount],
                                        callContext: Option[CallContext]): OBPReturnType[ List[ (BankAccount, List[AccountAttribute]) ]] = {
      Future.sequence(accounts.map( account =>
        Connector.connector.vend.getAccountAttributesByAccount(bankId, AccountId(account.accountId.value), callContext: Option[CallContext]) map { i =>
          (connectorEmptyResponse(i._1.map(x => (account,x)), callContext), i._2)
        }
      )).map(t => (t.map(_._1), callContext))
    }
    
    def getModeratedAccountAttributesByAccount(bankId: BankId, 
                                               accountId: AccountId, 
                                               viewId: ViewId, 
                                               callContext: Option[CallContext]): OBPReturnType[List[AccountAttribute]] = {
      Connector.connector.vend.getAccountAttributesByAccountCanBeSeenOnView(
        bankId: BankId,
        accountId: AccountId,
        viewId,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def getModeratedAccountAttributesByAccounts(accounts: List[BankIdAccountId],
                                                viewId: ViewId, 
                                                callContext: Option[CallContext]): OBPReturnType[List[AccountAttribute]] = {
      Connector.connector.vend.getAccountAttributesByAccountsCanBeSeenOnView(
        accounts,
        viewId,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def getModeratedAttributesByTransactions(bankId: BankId,
                                             transactionIds: List[TransactionId],
                                             viewId: ViewId,
                                             callContext: Option[CallContext]): OBPReturnType[List[TransactionAttribute]] = {
      Connector.connector.vend.getTransactionAttributesByTransactionsCanBeSeenOnView(
        bankId,
        transactionIds,
        viewId,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def getCustomerAttributes(bankId: BankId,
      customerId: CustomerId,
      callContext: Option[CallContext]): OBPReturnType[List[CustomerAttribute]] = {
      Connector.connector.vend.getCustomerAttributes(
        bankId: BankId,
        customerId: CustomerId,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    /**
     * get CustomerAttribute according name and values
     * @param bankId CustomerAttribute must belongs the bank
     * @param nameValues key is attribute name, value is attribute values.
     *                   CustomerAttribute name must equals name,
     *                   CustomerAttribute value must be one of values
     * @param callContext
     * @return filtered CustomerAttribute.customerId
     */
    def getCustomerIdsByAttributeNameValues(
                                            bankId: BankId,
                                            nameValues: Map[String, List[String]],
                                            callContext: Option[CallContext]): Future[(List[CustomerId], Option[CallContext])] =
      Connector.connector.vend.getCustomerIdsByAttributeNameValues(bankId, nameValues, callContext)  map {
        i =>
          val customerIds: Box[List[CustomerId]] = i._1.map(_.map(CustomerId(_)))
          (connectorEmptyResponse(customerIds, callContext), i._2)
      }

    def getTransactionIdsByAttributeNameValues(
      bankId: BankId,
      nameValues: Map[String, List[String]],
      callContext: Option[CallContext]): Future[(List[TransactionId], Option[CallContext])] =
      Connector.connector.vend.getTransactionIdsByAttributeNameValues(bankId, nameValues, callContext)  map {
        i =>
          val transactionIds: Box[List[TransactionId]] = i._1.map(_.map(TransactionId(_)))
          (connectorEmptyResponse(transactionIds, callContext), i._2)
      }
    
    
    def getCustomerAttributesForCustomers(
      customers: List[Customer],
      callContext: Option[CallContext]): OBPReturnType[List[CustomerAndAttribute]] = {
      Connector.connector.vend.getCustomerAttributesForCustomers(
        customers: List[Customer],
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    
    def getTransactionAttributes(bankId: BankId,
      transactionId: TransactionId,
      callContext: Option[CallContext]): OBPReturnType[List[TransactionAttribute]] = {
      Connector.connector.vend.getTransactionAttributes(
        bankId: BankId,
        transactionId: TransactionId,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }    
    def getModeratedTransactionAttributes(bankId: BankId,
                                          transactionId: TransactionId,
                                          viewId: ViewId,
      callContext: Option[CallContext]): OBPReturnType[List[TransactionAttribute]] = {
      Connector.connector.vend.getTransactionAttributesCanBeSeenOnView(
        bankId: BankId,
        transactionId: TransactionId,
        viewId,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def getCustomerAttributeById(
      customerAttributeId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[CustomerAttribute] = {
      Connector.connector.vend.getCustomerAttributeById(
        customerAttributeId: String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext,CustomerAttributeNotFound), i._2)
      }
    }
    
    
    def createAccountApplication(
                                  productCode: ProductCode,
                                  userId: Option[String],
                                  customerId: Option[String],
                                  callContext: Option[CallContext]
                                ): OBPReturnType[AccountApplication] =
      Connector.connector.vend.createAccountApplication(productCode, userId, customerId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, CreateAccountApplicationError, 400), i._2)
      }


    def getAllAccountApplication(callContext: Option[CallContext]): OBPReturnType[List[AccountApplication]] =
      Connector.connector.vend.getAllAccountApplication(callContext) map {
        i => (unboxFullOrFail(i._1, callContext, UnknownError, 400), i._2)
      }

    def getAccountApplicationById(accountApplicationId: String, callContext: Option[CallContext]): OBPReturnType[AccountApplication] =
      Connector.connector.vend.getAccountApplicationById(accountApplicationId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$AccountApplicationNotFound Current Account-Application-Id($accountApplicationId)", 400), i._2)
      }

    def updateAccountApplicationStatus(accountApplicationId:String, status: String, callContext: Option[CallContext]): OBPReturnType[AccountApplication] =
      Connector.connector.vend.updateAccountApplicationStatus(accountApplicationId, status, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$UpdateAccountApplicationStatusError  Current Account-Application-Id($accountApplicationId)", 400), i._2)
      }

    def findUsers(userIds: List[String], callContext: Option[CallContext]): OBPReturnType[List[User]] = Future {
      val userList = userIds.filterNot(StringUtils.isBlank).distinct.map(UserX.findByUserId).collect {
        case Full(user) => user
      }
      (userList, callContext)
    }

    def createBankAccount(
      bankId: BankId,
      accountId: AccountId,
      accountType: String,
      accountLabel: String,
      currency: String,
      initialBalance: BigDecimal,
      accountHolderName: String,
      branchId: String,
      accountRoutings: List[AccountRouting],
      callContext: Option[CallContext]
    ): OBPReturnType[BankAccount] = {
      // The bank assigns account numbers. The request names the scheme; an ACCOUNT_NUMBER routing
      // with an empty address (or no account number routing at all) asks for one. An NG.NUBAN
      // routing with an empty address asks for a NUBAN, worked out from the bank's NG.BANK_CODE
      // routing. A number may be given only on a sandbox or with CanCreateAccountWithAccountNumber,
      // and is checked first. A NUBAN is the account's number, so a request has at most one number,
      // whether it is given as an account number, as a NUBAN, or as both with the same value.
      val routings = Option(accountRoutings).getOrElse(Nil).filter(_ != null)
        .map(r => AccountRouting(Option(r.scheme).getOrElse("").trim, Option(r.address).getOrElse("").trim))
        .filter(r => r.scheme.nonEmpty || r.address.nonEmpty)
      val (numberRoutings, notNumberRoutings) = routings.partition(r => RoutingRules.isAccountNumberScheme(r.scheme))
      val (nubanRoutings, otherRoutings) = notNumberRoutings.partition(r => Nuban.isNubanScheme(r.scheme))
      val wantsNuban = nubanRoutings.nonEmpty
      val suppliedNumbers = (numberRoutings ++ nubanRoutings).map(_.address).filter(_.nonEmpty).distinct
      val suppliedNumber = suppliedNumbers.headOption
      def mayGiveNumber: Boolean =
        APIUtil.getPropsAsBoolValue("allow_sandbox_account_creation", false) ||
          callContext.flatMap(_.user.toOption).exists(user =>
            APIUtil.hasEntitlement(bankId.value, user.userId, ApiRole.canCreateAccountWithAccountNumber))
      // Routings others pay to, such as an IBAN, are given only by the bank's staff.
      def mayGiveRoutings: Boolean =
        mayGiveNumber || callContext.flatMap(_.user.toOption).exists(user =>
          APIUtil.hasEntitlement(bankId.value, user.userId, ApiRole.canCreateAccount) ||
            APIUtil.hasEntitlement(bankId.value, user.userId, ApiRole.canCreateSettlementAccountAtOneBank))
      def numberIsTaken(number: String): Future[Boolean] =
        Connector.connector.vend.getBankAccountByRouting(Some(bankId), RoutingRules.AccountNumberScheme, number, callContext)
          .map(_._1 match {
            case Empty => false
            case _ => true // Found, or held more than once: either way it is taken.
          })
      def matchesScheme(number: String): Boolean =
        code.routingscheme.RoutingSchemes.routingScheme.vend.getRoutingSchemeIncludingRetired(RoutingRules.AccountNumberScheme)
          .map(_.addressPattern).filter(p => p != null && p.trim.nonEmpty)
          .map(pattern => scala.util.Try(number.matches(pattern)).getOrElse(true))
          .openOr(true)
      // The bank's CBN code, needed only when a NUBAN is asked for or given.
      def nubanBankCode: Future[Either[String, String]] =
        if (!wantsNuban) Future.successful(Right(""))
        else getBank(bankId, callContext).map { case (bank, _) => Nuban.bankCodeOf(bank) }
      for {
        _ <- Helper.booleanToFuture(TooManyAccountNumbers, 400, callContext) { suppliedNumbers.size <= 1 }
        _ <- Helper.booleanToFuture(
          s"$AccountRoutingAddressNotAssigned Schemes without an address: ${otherRoutings.filter(_.address.isEmpty).map(_.scheme).mkString(", ")}", 400, callContext) {
          otherRoutings.forall(_.address.nonEmpty)
        }
        _ <- Helper.booleanToFuture(AccountNumberAssignedByBank, 400, callContext) { suppliedNumber.isEmpty || mayGiveNumber }
        _ <- Helper.booleanToFuture(AccountRoutingGivenByBank, 403, callContext) { otherRoutings.isEmpty || mayGiveRoutings }
        bankCode <- nubanBankCode
        _ <- Helper.booleanToFuture(s"$NubanBankCodeNotUsable ${bankCode.left.getOrElse("")}", 400, callContext) { bankCode.isRight }
        _ <- Helper.booleanToFuture(NubanCheckDigitInvalid, 400, callContext) {
          !wantsNuban || suppliedNumber.forall(number => Nuban.isValid(bankCode.getOrElse(""), number))
        }
        _ <- Helper.booleanToFuture(AccountNumberDoesNotMatchScheme, 400, callContext) { suppliedNumber.forall(matchesScheme) }
        taken <- suppliedNumber.map(numberIsTaken).getOrElse(Future.successful(false))
        _ <- Helper.booleanToFuture(s"$AccountNumberAlreadyExists (${suppliedNumber.getOrElse("")})", 409, callContext) { !taken }
        // Exactly one account number routing goes to the connector. A given number keeps the
        // caller's spelling of the scheme, so versions before v6.0.0 show it as they always did.
        // Otherwise an ACCOUNT_NUMBER routing with an empty address asks the connector to assign one.
        // When a NUBAN is asked for, one NG.NUBAN routing goes too: with the given number, or with an
        // empty address to ask the connector to work one out.
        givenNumberRouting = numberRoutings.find(_.address.nonEmpty)
        routingsForConnector =
          if (wantsNuban) otherRoutings ++ givenNumberRouting.toList :+ AccountRouting(Nuban.NubanScheme, suppliedNumber.getOrElse(""))
          else otherRoutings :+ givenNumberRouting.getOrElse(AccountRouting(RoutingRules.AccountNumberScheme, ""))
        result <- Connector.connector.vend.createBankAccount(
          bankId: BankId,
          accountId: AccountId,
          accountType: String,
          accountLabel: String,
          currency: String,
          initialBalance: BigDecimal,
          accountHolderName: String,
          branchId: String,
          routingsForConnector,
          callContext
        ) map {
          i => (unboxFullOrFail(i._1, callContext, UnknownError, 400), i._2)
        }
      } yield result
    }

    def updateBankAccount(
                           bankId: BankId,
                           accountId: AccountId,
                           accountType: String,
                           accountLabel: String,
                           branchId: String,
                           accountRoutings: List[AccountRouting],
                           callContext: Option[CallContext]
                         ): OBPReturnType[BankAccount] =
      Connector.connector.vend.updateBankAccount(
        bankId: BankId,
        accountId: AccountId,
        accountType: String,
        accountLabel: String,
        branchId: String,
        accountRoutings,
        callContext
      ) map {
        i => (unboxFullOrFail(i._1, callContext, UnknownError, 400), i._2)
      }
    
    def findCustomers(customerIds: List[String], callContext: Option[CallContext]): OBPReturnType[List[Customer]] = {
      // look each id up as a customer; ids with no customer are left out
      val customerList = customerIds.filterNot(StringUtils.isBlank).distinct
        .map(Connector.connector.vend.getCustomerByCustomerId(_, callContext).map(_.map(_._1)))
      Future.foldLeft(customerList)(List.empty[Customer]) { (prev, next) =>
         next match {
           case Full(customer) => customer :: prev
           case _ => prev
        }
      } map {
        (_, callContext)
      }
    }

    def getOrCreateProductCollection(collectionCode: String, 
                                     productCodes: List[String], 
                                     callContext: Option[CallContext]): OBPReturnType[List[ProductCollection]] = {
      Connector.connector.vend.getOrCreateProductCollection(collectionCode, productCodes, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse  Current collection code($collectionCode)", 400), i._2)
      }
    }
    def getProduct(bankId : BankId, productCode : ProductCode, callContext: Option[CallContext]) : OBPReturnType[Product] =
      Connector.connector.vend.getProduct(bankId : BankId, productCode : ProductCode, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, ProductNotFoundByProductCode + " {" + productCode.value + "}", 404), i._2)
      }
    def createOrUpdateProduct(
      bankId : String,
      code : String,
      parentProductCode : Option[String],
      name : String,
      category : String,
      family : String,
      superFamily : String,
      moreInfoUrl : String,
      termsAndConditionsUrl : String,
      details : String,
      description : String,
      metaLicenceId : String,
      metaLicenceName : String,
      callContext: Option[CallContext]
    ) : OBPReturnType[Product] =
      Connector.connector.vend.createOrUpdateProduct(
        bankId : String,
        code : String,
        parentProductCode : Option[String],
        name : String,
        category : String,
        family : String,
        superFamily : String,
        moreInfoUrl : String,
        termsAndConditionsUrl : String,
        details : String,
        description : String,
        metaLicenceId : String,
        metaLicenceName : String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, CreateProductError + "or"+ UpdateProductError , 404), i._2)
      }
      
    def getProductTree(bankId : BankId, productCode : ProductCode, callContext: Option[CallContext]) : OBPReturnType[List[Product]] =
      Connector.connector.vend.getProductTree(bankId : BankId, productCode : ProductCode, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, GetProductTreeError + " {" + productCode.value + "}", 404), i._2)
      }
    def getProducts(bankId : BankId, params: List[GetProductsParam], callContext: Option[CallContext]) : OBPReturnType[List[Product]] =
      Connector.connector.vend.getProducts(bankId : BankId, params, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, GetProductError + " {" + bankId.value + "}", 404), i._2)
      }
    
    def getProductCollection(collectionCode: String, 
                             callContext: Option[CallContext]): OBPReturnType[List[ProductCollection]] = {
      Connector.connector.vend.getProductCollection(collectionCode, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse  Current collection code($collectionCode)", 400), i._2)
      }
    }
    def getOrCreateProductCollectionItems(collectionCode: String,
                                          memberProductCodes: List[String],
                                          callContext: Option[CallContext]): OBPReturnType[List[ProductCollectionItem]] = {
      Connector.connector.vend.getOrCreateProductCollectionItem(collectionCode, memberProductCodes, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse  Current collection code($collectionCode)", 400), i._2)
      }
    }
    def getProductCollectionItems(collectionCode: String,
                                          callContext: Option[CallContext]): OBPReturnType[List[ProductCollectionItem]] = {
      Connector.connector.vend.getProductCollectionItem(collectionCode, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse  Current collection code($collectionCode)", 400), i._2)
      }
    }
    def getProductCollectionItemsTree(collectionCode: String, 
                                      bankId: String,
                                      callContext: Option[CallContext]): OBPReturnType[List[(ProductCollectionItem, Product, List[ProductAttribute])]] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.getProductCollectionItemsTree(collectionCode, bankId, callContext) map {
        i => {
          val data: Box[List[ProductCollectionItemsTree]] = i._1
          val tupleData: Box[List[(ProductCollectionItemCommons, ProductCommons, List[ProductAttributeCommons])]] =
            data.map(boxValue=> boxValue.map(it => (it.productCollectionItem, it.product, it.attributes)))
          (unboxFullOrFail(tupleData, callContext, s"$InvalidConnectorResponse  Current collection code($collectionCode)", 400), i._2)
        }
      }
    }


    def getCurrentCurrencies(bankId: BankId, callContext: Option[CallContext]): OBPReturnType[List[String]] = {
      Connector.connector.vend.getCurrentCurrencies(bankId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse", 400), i._2)
      }
    }
    
    def getExchangeRate(bankId: BankId, fromCurrencyCode: String, toCurrencyCode: String, callContext: Option[CallContext]): Future[FXRate] =
      Future(Connector.connector.vend.getCurrentFxRate(bankId, fromCurrencyCode, toCurrencyCode, callContext)) map {
        fallbackFxRate =>
          fallbackFxRate match {
            case Empty =>
              val rate = fx.exchangeRate(fromCurrencyCode, toCurrencyCode, None, callContext)
              val inverseRate = fx.exchangeRate(toCurrencyCode, fromCurrencyCode, None, callContext)
              (rate, inverseRate) match {
                case (Some(r), Some(ir)) =>
                  // Not persisted - matches the Mapper version, which built this as an unsaved
                  // instance purely to satisfy the FXRate return type.
                  Full(
                    code.fx.FXRateRow(bankId, fromCurrencyCode, toCurrencyCode, r, ir, new Date())
                  )
                case _ => fallbackFxRate
              }
            case _ => fallbackFxRate
          }
      } map {
        unboxFullOrFail(_, callContext, FXCurrencyCodeCombinationsNotSupported)
      }
    
    def createOrUpdateFXRate(bankId: String,
                             fromCurrencyCode: String,
                             toCurrencyCode: String,
                             conversionValue: Double,
                             inverseConversionValue: Double,
                             effectiveDate: Date,
                             callContext: Option[CallContext]
                            ): OBPReturnType[FXRate] = 
      Connector.connector.vend.createOrUpdateFXRate(bankId, fromCurrencyCode, toCurrencyCode, conversionValue, inverseConversionValue, effectiveDate, callContext).map {
         i => (unboxFullOrFail(i._1, callContext, s"$createFxCurrencyIssue Can not createMeeting in the backend. ", 400), i._2)
      }
    
    def createMeeting(
      bankId: BankId,
      staffUser: User,
      customerUser: User,
      providerId: String,
      purposeId: String,
      when: Date,
      sessionId: String,
      customerToken: String,
      staffToken: String,
      creator: ContactDetails,
      invitees: List[Invitee],
      callContext: Option[CallContext]
    ): OBPReturnType[Meeting] =
    {
      Connector.connector.vend.createMeeting(
        bankId: BankId,
        staffUser: User,
        customerUser: User,
        providerId: String,
        purposeId: String,
        when: Date,
        sessionId: String,
        customerToken: String,
        staffToken: String,
        creator: ContactDetails,
        invitees: List[Invitee],
        callContext: Option[CallContext]
    ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse Can not createMeeting in the backend. ", 400), i._2)
      }
    }
    
    def getMeetings(
      bankId : BankId, 
      user: User,
      callContext: Option[CallContext]
    ) :OBPReturnType[List[Meeting]] ={
      Connector.connector.vend.getMeetings(
        bankId : BankId,
        user: User,
        callContext: Option[CallContext]
      ) map {
          i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse Can not getMeetings in the backend. ", 400), i._2)
        }
      }
    
    def getMeeting(
      bankId: BankId,
      user: User, 
      meetingId : String,
      callContext: Option[CallContext]
    ) :OBPReturnType[Meeting]={ 
      Connector.connector.vend.getMeeting(
        bankId: BankId,
        user: User,
        meetingId : String,
        callContext: Option[CallContext]
    ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$MeetingNotFound Current MeetingId(${meetingId}) ", 400), i._2)
      }
    }

    def getCoreBankAccountsFuture(bankIdAccountIds: List[BankIdAccountId], callContext: Option[CallContext]): OBPReturnType[List[CoreAccount]] = 
      {
        Connector.connector.vend.getCoreBankAccounts(bankIdAccountIds, callContext) map {
          i => (unboxFullOrFail(i, callContext, s"$InvalidConnectorResponse Can not ${nameOf(getCoreBankAccountsFuture(bankIdAccountIds, callContext))} in the backend. ", 400))
        }
      }

    def getBankAccountsHeldFuture(bankIdAccountIds: List[BankIdAccountId], callContext: Option[CallContext]): OBPReturnType[List[AccountHeld]] = {
      Connector.connector.vend.getBankAccountsHeld(bankIdAccountIds, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse Cannot ${nameOf(getBankAccountsHeldFuture(bankIdAccountIds, callContext))} in the backend. ", 400), i._2)
      }
    }
    def getAccountsHeld(bankId: BankId, user: User, callContext: Option[CallContext]): OBPReturnType[List[BankIdAccountId]] = {
      Connector.connector.vend.getAccountsHeld(bankId, user, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse Cannot ${nameOf(getAccountsHeld(bankId, user, callContext))} in the backend. ", 400), i._2)
      }
    }
    def getAccountsHeldByUser(user: User, callContext: Option[CallContext]): OBPReturnType[List[BankIdAccountId]] = {
      Connector.connector.vend.getAccountsHeldByUser(user, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse Cannot ${nameOf(getAccountsHeldByUser(user, callContext))} in the backend. ", 400), i._2)
      }
    }

    def createOrUpdateKycCheck(bankId: String,
                                customerId: String,
                                id: String,
                                customerNumber: String,
                                date: Date,
                                how: String,
                                staffUserId: String,
                                mStaffName: String,
                                mSatisfied: Boolean,
                                comments: String,
                                callContext: Option[CallContext]): OBPReturnType[KycCheck] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.createOrUpdateKycCheck(bankId, customerId, id, customerNumber, date, how, staffUserId, mStaffName, mSatisfied, comments, callContext)
       .map {
          i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse Can not create or update KycCheck in the backend. ", 400), i._2)
       }
    }

    def createOrUpdateKycDocument(bankId: String,
                                  customerId: String,
                                  id: String,
                                  customerNumber: String,
                                  `type`: String,
                                  number: String,
                                  issueDate: Date,
                                  issuePlace: String,
                                  expiryDate: Date,
                                  callContext: Option[CallContext]): OBPReturnType[KycDocument] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.createOrUpdateKycDocument(
          bankId,
          customerId,
          id,
          customerNumber,
          `type`,
          number,
          issueDate,
          issuePlace,
          expiryDate,
          callContext)
        .map {
          i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse Can not create or update KycDocument in the backend. ", 400), i._2)
        }
    }

    def createOrUpdateKycMedia(bankId: String,
                               customerId: String,
                               id: String,
                               customerNumber: String,
                               `type`: String,
                               url: String,
                               date: Date,
                               relatesToKycDocumentId: String,
                               relatesToKycCheckId: String,
                               callContext: Option[CallContext]): OBPReturnType[KycMedia] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.createOrUpdateKycMedia(
        bankId,
        customerId,
        id,
        customerNumber,
        `type`,
        url,
        date,
        relatesToKycDocumentId,
        relatesToKycCheckId,
        callContext
      ).map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse Can not create or update KycMedia in the backend. ", 400), i._2)
      }
    }

    def createOrUpdateKycStatus(bankId: String,
      customerId: String,
      customerNumber: String,
      ok: Boolean,
      date: Date,
      callContext: Option[CallContext]): OBPReturnType[KycStatus] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.createOrUpdateKycStatus(
        bankId,
        customerId,
        customerNumber,
        ok,
        date,
        callContext
      ).map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse Can not create or update KycStatus in the backend. ", 400), i._2)
      }
    }

    def getKycChecks(customerId: String,
                              callContext: Option[CallContext]
                             ): OBPReturnType[List[KycCheck]] = {
      Connector.connector.vend.getKycChecks(customerId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse  Current customerId ($customerId)", 400), i._2)
      }
    }

    def getKycDocuments(customerId: String,
                                 callContext: Option[CallContext]
                                ): OBPReturnType[List[KycDocument]] = {
      Connector.connector.vend.getKycDocuments(customerId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse  Current customerId ($customerId)", 400), i._2)
      }
    }

    def getKycMedias(customerId: String,
                              callContext: Option[CallContext]
                             ): OBPReturnType[List[KycMedia]] = {
      Connector.connector.vend.getKycMedias(customerId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse  Current customerId ($customerId)", 400), i._2)
      }
    }

    def getKycStatuses(customerId: String,
                                callContext: Option[CallContext]
                               ): OBPReturnType[List[KycStatus]] = {
      Connector.connector.vend.getKycStatuses(customerId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse  Current customerId ($customerId)", 400), i._2)
      }
    }


    def createMessage(user : User,
                      bankId : BankId,
                      message : String,
                      fromDepartment : String,
                      fromPerson : String,
                      callContext: Option[CallContext]) : OBPReturnType[CustomerMessage] = {
      Connector.connector.vend.createMessage(
        user : User,
        bankId : BankId,
        message : String,
        fromDepartment : String,
        fromPerson : String,
        callContext: Option[CallContext]) map {
          i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse  Can not create message in the backend.", 400), i._2)
      }
    }

    def createCustomerMessage(
      customer: Customer,
      bankId: BankId,
      transport: String,
      message: String,
      fromDepartment: String,
      fromPerson: String,
      callContext: Option[CallContext]
    ) : OBPReturnType[CustomerMessage] = {
      Connector.connector.vend.createCustomerMessage(
        customer: Customer,
        bankId : BankId,
        transport: String,
        message : String,
        fromDepartment : String,
        fromPerson : String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse  Can not create message in the backend.", 400), i._2)
      }
    }
    
     def getCustomerMessages(customer : Customer, bankId : BankId, callContext: Option[CallContext]) : OBPReturnType[List[CustomerMessage]] = {
      Connector.connector.vend.getCustomerMessages(
        customer : Customer, 
        bankId : BankId,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse  Can not get messages in the backend.", 400), i._2)
      }
    }

    def getUserCustomerLinkByCustomerId(customerId: String, callContext: Option[CallContext]) : OBPReturnType[UserCustomerLink] = {
      Future {UserCustomerLink.userCustomerLink.vend.getUserCustomerLinkByCustomerId(customerId)}   map {
        i => (unboxFullOrFail(i, callContext, s"$UserCustomerLinksNotFoundForUser Current customerId ($customerId)", 400), callContext)
      }
    }
    def getOCreateUserCustomerLink(bankId: BankId, customerNumber: String, userId: String, callContext: Option[CallContext]) : OBPReturnType[UserCustomerLink] = {
      Connector.connector.vend.getCustomerByCustomerNumber(customerNumber, bankId, callContext) map {
        _ match {
            case Full(tuple) => 
              UserCustomerLink.userCustomerLink.vend.getOCreateUserCustomerLink(userId, tuple._1.customerId, new Date(), true)
            case _ =>
              Empty
        }
      } map {
        i => (unboxFullOrFail(i, callContext, s"$CreateUserCustomerLinksError Current customerId ($customerNumber)", 400), callContext)
      }
    }

    def createCustomer(
                        bankId: BankId,
                        legalName: String,
                        mobileNumber: String,
                        email: String,
                        faceImage:
                        CustomerFaceImageTrait,
                        dateOfBirth: Date,
                        relationshipStatus: String,
                        dependents: Int,
                        dobOfDependents: List[Date],
                        highestEducationAttained: String,
                        employmentStatus: String,
                        kycStatus: Boolean,
                        lastOkDate: Date,
                        creditRating: Option[CreditRatingTrait],
                        creditLimit: Option[AmountOfMoneyTrait],
                        title: String,
                        branchId: String,
                        nameSuffix: String,
                        callContext: Option[CallContext]): OBPReturnType[Customer] = 
      Connector.connector.vend.createCustomer(
        bankId: BankId,
        legalName: String,
        mobileNumber: String,
        email: String,
        faceImage: CustomerFaceImageTrait,
        dateOfBirth: Date,
        relationshipStatus: String,
        dependents: Int,
        dobOfDependents: List[Date],
        highestEducationAttained: String,
        employmentStatus: String,
        kycStatus: Boolean,
        lastOkDate: Date,
        creditRating: Option[CreditRatingTrait],
        creditLimit: Option[AmountOfMoneyTrait],
        title: String,
        branchId: String,
        nameSuffix: String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, CreateCustomerError), i._2)
      }
    def createCustomerC2(
                        bankId: BankId,
                        legalName: String,
                        customerNumber: String,
                        mobileNumber: String,
                        email: String,
                        faceImage:
                        CustomerFaceImageTrait,
                        dateOfBirth: Date,
                        relationshipStatus: String,
                        dependents: Int,
                        dobOfDependents: List[Date],
                        highestEducationAttained: String,
                        employmentStatus: String,
                        kycStatus: Boolean,
                        lastOkDate: Date,
                        creditRating: Option[CreditRatingTrait],
                        creditLimit: Option[AmountOfMoneyTrait],
                        title: String,
                        branchId: String,
                        nameSuffix: String,
                        customerType: String = "",
                        parentCustomerId: String = "",
                        callContext: Option[CallContext]): OBPReturnType[Customer] =
      Connector.connector.vend.createCustomerC2(
        bankId: BankId,
        legalName: String,
        customerNumber: String,
        mobileNumber: String,
        email: String,
        faceImage: CustomerFaceImageTrait,
        dateOfBirth: Date,
        relationshipStatus: String,
        dependents: Int,
        dobOfDependents: List[Date],
        highestEducationAttained: String,
        employmentStatus: String,
        kycStatus: Boolean,
        lastOkDate: Date,
        creditRating: Option[CreditRatingTrait],
        creditLimit: Option[AmountOfMoneyTrait],
        title: String,
        branchId: String,
        nameSuffix: String,
        customerType: String,
        parentCustomerId: String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, CreateCustomerError), i._2)
      }

    def updateCustomerScaData(customerId: String,
                              mobileNumber: Option[String],
                              email: Option[String],
                              customerNumber: Option[String],
                              callContext: Option[CallContext]): OBPReturnType[Customer] =
      Connector.connector.vend.updateCustomerScaData(
        customerId,
        mobileNumber,
        email,
        customerNumber,
        callContext) map {
        i => (unboxFullOrFail(i._1, callContext, UpdateCustomerError), i._2)
      }

    def createAgent(
      bankId: String,
      legalName : String,
      mobileNumber : String,
      agentNumber : String,
      callContext: Option[CallContext]
    ): OBPReturnType[Agent] =
      Connector.connector.vend.createAgent(
        bankId: String,
        legalName : String,
        mobileNumber : String,
        agentNumber : String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, CreateAgentError), i._2)
      }
    
    def getAgents(bankId : String, queryParams: List[OBPQueryParam], callContext: Option[CallContext]): OBPReturnType[List[Agent]] = {
      Connector.connector.vend.getAgents(bankId : String, queryParams: List[OBPQueryParam], callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext,  s"$AgentsNotFound."), i._2)
      }
    }

    def getAgentByAgentId(agentId : String, callContext: Option[CallContext]): OBPReturnType[Agent] = {
      Connector.connector.vend.getAgentByAgentId(agentId : String, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext,  s"$AgentNotFound. Current AGENT_ID($agentId)"), i._2)
      }
    }

    def getAgentByAgentNumber(bankId: BankId, agentNumber : String, callContext: Option[CallContext]): OBPReturnType[Agent] = {
      Connector.connector.vend.getAgentByAgentNumber(bankId: BankId, agentNumber : String, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext,  s"$AgentNotFound. Current BANK_ID(${bankId.value}) and AGENT_NUMBER($agentNumber)"), i._2)
      }
    }
    
    def updateAgentStatus(
      agentId: String,
      isPendingAgent: Boolean,
      isConfirmedAgent: Boolean,
      callContext: Option[CallContext]): OBPReturnType[Agent] =
      Connector.connector.vend.updateAgentStatus(
        agentId: String,
        isPendingAgent: Boolean,
        isConfirmedAgent: Boolean,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, UpdateAgentError), i._2)
      }
      
    def updateCustomerCreditData(customerId: String,
                                 creditRating: Option[String],
                                 creditSource: Option[String],
                                 creditLimit: Option[AmountOfMoney],
                                 callContext: Option[CallContext]): OBPReturnType[Customer] =
      Connector.connector.vend.updateCustomerCreditData(
        customerId,
        creditRating,
        creditSource,
        creditLimit,
        callContext) map {
        i => (unboxFullOrFail(i._1, callContext, UpdateCustomerError), i._2)
      }

    def updateCustomerGeneralData(customerId: String,
                                  legalName: Option[String] = None,
                                  faceImage: Option[CustomerFaceImageTrait] = None,
                                  dateOfBirth: Option[Date] = None,
                                  relationshipStatus: Option[String] = None,
                                  dependents: Option[Int] = None,
                                  highestEducationAttained: Option[String] = None,
                                  employmentStatus: Option[String] = None,
                                  title: Option[String] = None,
                                  branchId: Option[String] = None,
                                  nameSuffix: Option[String] = None,
                                  customerType: Option[String] = None,
                                  parentCustomerId: Option[String] = None,
                                  callContext: Option[CallContext]): OBPReturnType[Customer] =
      Connector.connector.vend.updateCustomerGeneralData(
        customerId,
        legalName,
        faceImage,
        dateOfBirth,
        relationshipStatus,
        dependents,
        highestEducationAttained,
        employmentStatus,
        title,
        branchId,
        nameSuffix,
        customerType,
        parentCustomerId,
        callContext) map {
        i => (unboxFullOrFail(i._1, callContext, UpdateCustomerError), i._2)
      }

    def getCustomersByParentCustomerId(bankId: BankId, parentCustomerId: String, callContext: Option[CallContext]): OBPReturnType[List[Customer]] =
      Connector.connector.vend.getCustomersByParentCustomerId(bankId, parentCustomerId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$CustomerNotFound Current BANK_ID(${bankId.value}) and PARENT_CUSTOMER_ID($parentCustomerId)"), i._2)
      }

    def getCustomersByCustomerTypes(bankId: BankId, customerTypes: List[String], callContext: Option[CallContext], queryParams: List[OBPQueryParam]): OBPReturnType[List[Customer]] =
      Connector.connector.vend.getCustomersByCustomerTypes(bankId, customerTypes, callContext, queryParams) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }

    def createPhysicalCard(
      bankCardNumber: String,
      nameOnCard: String,
      cardType: String,
      issueNumber: String,
      serialNumber: String,
      validFrom: Date,
      expires: Date,
      enabled: Boolean,
      cancelled: Boolean,
      onHotList: Boolean,
      technology: String,
      networks: List[String],
      allows: List[String],
      accountId: String,
      bankId: String,
      replacement: Option[CardReplacementInfo],
      pinResets: List[PinResetInfo],
      collected: Option[CardCollectionInfo],
      posted: Option[CardPostedInfo],
      customerId: String,
      cvv: String,
      brand: String,
      callContext: Option[CallContext]
    ): OBPReturnType[PhysicalCard] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.createPhysicalCard(
        bankCardNumber: String,
        nameOnCard: String,
        cardType: String,
        issueNumber: String,
        serialNumber: String,
        validFrom: Date,
        expires: Date,
        enabled: Boolean,
        cancelled: Boolean,
        onHotList: Boolean,
        technology: String,
        networks: List[String],
        allows: List[String],
        accountId: String,
        bankId: String,
        replacement: Option[CardReplacementInfo],
        pinResets: List[PinResetInfo],
        collected: Option[CardCollectionInfo],
        posted: Option[CardPostedInfo],
        customerId: String,
        cvv: String,
        brand: String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$CreateCardError"), i._2)
      }
    }

    def updatePhysicalCard(
      cardId: String,
      bankCardNumber: String,
      nameOnCard: String,
      cardType: String,
      issueNumber: String,
      serialNumber: String,
      validFrom: Date,
      expires: Date,
      enabled: Boolean,
      cancelled: Boolean,
      onHotList: Boolean,
      technology: String,
      networks: List[String],
      allows: List[String],
      accountId: String,
      bankId: String,
      replacement: Option[CardReplacementInfo],
      pinResets: List[PinResetInfo],
      collected: Option[CardCollectionInfo],
      posted: Option[CardPostedInfo],
      customerId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[PhysicalCardTrait] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.updatePhysicalCard(
        cardId: String,
        bankCardNumber: String,
        nameOnCard: String,
        cardType: String,
        issueNumber: String,
        serialNumber: String,
        validFrom: Date,
        expires: Date,
        enabled: Boolean,
        cancelled: Boolean,
        onHotList: Boolean,
        technology: String,
        networks: List[String],
        allows: List[String],
        accountId: String,
        bankId: String,
        replacement: Option[CardReplacementInfo],
        pinResets: List[PinResetInfo],
        collected: Option[CardCollectionInfo],
        posted: Option[CardPostedInfo],
        customerId: String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$UpdateCardError"), i._2)
      }
    }

    def getPhysicalCardsForBank(bank: Bank, user : User, queryParams: List[OBPQueryParam], callContext:Option[CallContext]) : OBPReturnType[List[PhysicalCard]] =
      Connector.connector.vend.getPhysicalCardsForBank(bank: Bank, user : User, queryParams: List[OBPQueryParam], callContext:Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, CardNotFound), i._2)
      }

    def getPhysicalCardByCardNumber(bankCardNumber: String,  callContext:Option[CallContext]) : OBPReturnType[PhysicalCardTrait] = {
      Connector.connector.vend.getPhysicalCardByCardNumber(bankCardNumber: String,  callContext:Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, InvalidCardNumber), i._2)
      }
    }

    def getPhysicalCardForBank(bankId: BankId, cardId:String ,callContext:Option[CallContext]) : OBPReturnType[PhysicalCardTrait] =
      Connector.connector.vend.getPhysicalCardForBank(bankId: BankId, cardId: String, callContext:Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, s"$CardNotFound Current CardId($cardId)"), i._2)
      }

    def deletePhysicalCardForBank(bankId: BankId, cardId:String ,callContext:Option[CallContext]) : OBPReturnType[Boolean] =
      Connector.connector.vend.deletePhysicalCardForBank(bankId: BankId, cardId: String, callContext:Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, s"$CardNotFound Current CardId($cardId)"), i._2)
      }
    def getMethodRoutingsByMethodName(methodName: Box[String]): Future[List[MethodRoutingT]] = Future {
      this.getMethodRoutings(methodName.toOption)
    }
    def checkMethodRoutingAlreadyExists(methodRouting: MethodRoutingT, callContext:Option[CallContext]): OBPReturnType[Boolean] = Future {
      val methodRoutingCommons: MethodRoutingCommons = {
        val commons: MethodRoutingCommons = MethodRoutingCommons.toCommons(methodRouting)
        commons.copy(methodRoutingId = None, parameters = commons.parameters.sortBy(_.key))
      }

      val exists: Boolean =
        this.getMethodRoutings(Some(methodRouting.methodName), Option(methodRouting.isBankIdExactMatch), methodRouting.bankIdPattern)
          .exists {v =>
              val commons: MethodRoutingCommons = MethodRoutingCommons.toCommons(v)
              methodRoutingCommons == commons.copy(methodRoutingId = None, parameters = commons.parameters.sortBy(_.key))
          }

      val notExists = if(exists) Empty else Full(true)
      (unboxFullOrFail(notExists, callContext, s"$MethodRoutingAlreadyExistsError Please modify the following parameters:" +
        s"is_bank_id_exact_match(${methodRouting.isBankIdExactMatch}), " +
        s"method_name(${methodRouting.methodName}), " +
        s"bank_id_pattern(${methodRouting.bankIdPattern.getOrElse("")})"
      ), callContext)
    }
    def getCardAttributeById(cardAttributeId: String, callContext:Option[CallContext], notFoundCode: Int = 400) =
      Connector.connector.vend.getCardAttributeById(cardAttributeId: String, callContext:Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, s"$CardAttributeNotFound Current CardAttributeId($cardAttributeId)", notFoundCode), i._2)
      }
    
    
    def createOrUpdateCardAttribute(
      bankId: Option[BankId],
      cardId: Option[String],
      cardAttributeId: Option[String],
      name: String,
      attributeType: CardAttributeType.Value,
      value: String,
      callContext: Option[CallContext]
    ): OBPReturnType[CardAttribute] = {
      Connector.connector.vend.createOrUpdateCardAttribute(
        bankId: Option[BankId],
        cardId: Option[String],
        cardAttributeId: Option[String],
        name: String,
        attributeType: CardAttributeType.Value,
        value: String,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }
    def deleteCardAttribute(cardAttributeId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Connector.connector.vend.deleteCardAttribute(cardAttributeId, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def getCardAttributesFromProvider(
      cardId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[List[CardAttribute]] = {
      Connector.connector.vend.getCardAttributesFromProvider(
        cardId: String,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def getTransactionRequestAttributesFromProvider(transactionRequestId: TransactionRequestId,
                                                    callContext: Option[CallContext]): OBPReturnType[List[TransactionRequestAttributeTrait]] = {
      Connector.connector.vend.getTransactionRequestAttributesFromProvider(
        transactionRequestId: TransactionRequestId,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def getTransactionRequestAttributes(bankId: BankId,
                                        transactionRequestId: TransactionRequestId,
                                        callContext: Option[CallContext]): OBPReturnType[List[TransactionRequestAttributeTrait]] = {
      Connector.connector.vend.getTransactionRequestAttributes(
        bankId: BankId,
        transactionRequestId: TransactionRequestId,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def getTransactionRequestAttributesCanBeSeenOnView(bankId: BankId,
                                                       transactionRequestId: TransactionRequestId,
                                                       viewId: ViewId,
                                                       callContext: Option[CallContext]): OBPReturnType[List[TransactionRequestAttributeTrait]] = {
      Connector.connector.vend.getTransactionRequestAttributesCanBeSeenOnView(
        bankId: BankId,
        transactionRequestId: TransactionRequestId,
        viewId: ViewId,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def getTransactionRequestAttributeById(transactionRequestAttributeId: String,
                                           callContext: Option[CallContext]): OBPReturnType[TransactionRequestAttributeTrait] = {
      Connector.connector.vend.getTransactionRequestAttributeById(
        transactionRequestAttributeId: String,
        callContext: Option[CallContext]
      ) map {
        x => (unboxFullOrFail(x._1, callContext, TransactionRequestAttributeNotFound, 400), x._2)
      }
    }

    def getTransactionRequestIdsByAttributeNameValues(
      bankId: BankId, 
      params: Map[String, List[String]],
      isPersonal: Boolean,
      callContext: Option[CallContext]
    ): OBPReturnType[List[String]] = {
      Connector.connector.vend.getTransactionRequestIdsByAttributeNameValues(
        bankId: BankId,
        params: Map[String, List[String]],
        isPersonal,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }


    def getByAttributeNameValues(
      bankId: BankId, 
      params: Map[String, List[String]],
      isPersonal: Boolean,
      callContext: Option[CallContext]
    ): OBPReturnType[List[TransactionRequestAttributeTrait]] = {
      Connector.connector.vend.getByAttributeNameValues(
        bankId: BankId, 
        params: Map[String, List[String]], 
        isPersonal, 
        callContext
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def createOrUpdateTransactionRequestAttribute(bankId: BankId,
                                                  transactionRequestId: TransactionRequestId,
                                                  transactionRequestAttributeId: Option[String],
                                                  name: String,
                                                  attributeType: TransactionRequestAttributeType.Value,
                                                  value: String,
                                                  callContext: Option[CallContext]): OBPReturnType[TransactionRequestAttributeTrait] = {
      Connector.connector.vend.createOrUpdateTransactionRequestAttribute(
        bankId: BankId,
        transactionRequestId: TransactionRequestId,
        transactionRequestAttributeId: Option[String],
        name: String,
        attributeType: TransactionRequestAttributeType.Value,
        value: String,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def createTransactionRequestAttributes(bankId: BankId,
                                           transactionRequestId: TransactionRequestId,
                                           transactionRequestAttributes: List[TransactionRequestAttributeJsonV400],
                                           isPersonal: Boolean,
                                           callContext: Option[CallContext]): OBPReturnType[List[TransactionRequestAttributeTrait]] = {
      Connector.connector.vend.createTransactionRequestAttributes(
        bankId: BankId,
        transactionRequestId: TransactionRequestId,
        transactionRequestAttributes: List[TransactionRequestAttributeJsonV400],
        isPersonal: Boolean,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def deleteTransactionRequestAttribute(transactionRequestAttributeId: String,
                                          callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Connector.connector.vend.deleteTransactionRequestAttribute(
        transactionRequestAttributeId: String,
        callContext: Option[CallContext]
      ) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def createOrUpdateMethodRouting(methodRouting: MethodRoutingT) = Future {
      val result = MethodRoutingProvider.connectorMethodProvider.vend.createOrUpdate(methodRouting)
      invalidateMethodRoutingCache()
      result
     }

    def deleteMethodRouting(methodRoutingId: String) = Future {
      val result = MethodRoutingProvider.connectorMethodProvider.vend.delete(methodRoutingId)
      invalidateMethodRoutingCache()
      result
    }

    /**
     * Drop every memoized `getMethodRoutings(...)` entry after a routing is created,
     * updated, or deleted, so the change takes effect on the next connector call instead
     * of waiting out `methodRouting.cache.ttl.seconds`. The Redis memoize key
     * for these entries embeds the literal method name `getMethodRoutings`, so a single
     * pattern delete clears all argument variants. No-op / logged when Redis is
     * unavailable (deleteKeysByPattern swallows and returns 0).
     */
    private def invalidateMethodRoutingCache(): Unit = {
      Redis.deleteKeysByPattern("*getMethodRoutings*")
    }

    def getMethodRoutingById(methodRoutingId : String, callContext: Option[CallContext]): OBPReturnType[MethodRoutingT] = {
      val methodRoutingBox: Box[MethodRoutingT] = MethodRoutingProvider.connectorMethodProvider.vend.getById(methodRoutingId)
      Future{
        val methodRouting = unboxFullOrFail(methodRoutingBox, callContext, MethodRoutingNotFoundByMethodRoutingId)
        (methodRouting, callContext)
      }
    }

    // Default 30s. MethodRouting rows change only via the /management/method_routings API,
    // which now invalidates this cache on write (see invalidateMethodRoutingCache), so the
    // TTL is only a backstop against missed invalidations rather than the propagation path.
    // 30s is enough to collapse the per-request DB storm: StarConnector intercepts every
    // connector call and resolves routings up to twice per call, so a single API request
    // issues dozens of identical getMethodRoutings queries.
    // Set methodRouting.cache.ttl.seconds=0 to disable (e.g. in tests that mutate routings
    // and assert immediately without going through NewStyle).
    private[this] val methodRoutingTTL = {
      if(Props.testMode || Props.devMode) 0
      else APIUtil.getPropsValue(s"methodRouting.cache.ttl.seconds", "30").toInt
    }

    def getMethodRoutings(methodName: Option[String], isBankIdExactMatch: Option[Boolean] = None, bankIdPattern: Option[String] = None): List[MethodRoutingT] = {
      import scala.concurrent.duration._

      val cacheKey = CacheKey("code.api.util.NewStyle.function", "getMethodRoutings", methodName, isBankIdExactMatch, bankIdPattern)
      Caching.memoizeSyncWithProvider(Some(cacheKey))(methodRoutingTTL.second) {
        MethodRoutingProvider.connectorMethodProvider.vend.getMethodRoutings(methodName, isBankIdExactMatch, bankIdPattern)
      }
    }

    def createOrUpdateEndpointMapping(bankId: Option[String], endpointMapping: EndpointMappingT, callContext: Option[CallContext]) = {
      validateBankId(bankId, callContext)
      Future {
        val result = EndpointMappingProvider.endpointMappingProvider.vend.createOrUpdate(bankId, endpointMapping)
        invalidateEndpointMappingCache()
        (result, callContext)
      } map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def deleteEndpointMapping(bankId: Option[String], endpointMappingId: String, callContext: Option[CallContext]) = {
      validateBankId(bankId, callContext)
      Future {
        val result = EndpointMappingProvider.endpointMappingProvider.vend.delete(bankId, endpointMappingId)
        invalidateEndpointMappingCache()
        (result, callContext)
      } map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    /**
     * Drop every memoized `getEndpointMappings(...)` entry after a mapping is created,
     * updated, or deleted, so the change takes effect on the next request instead of waiting
     * out `endpointMapping.cache.ttl.seconds`. Mirrors invalidateMethodRoutingCache: the
     * memoize key embeds the literal method name, so one pattern delete clears every bankId
     * variant. The pattern is a prefix of the actual name the macro renders
     * (`getEndpointMappingsCached`), which is what makes one wildcard cover it. No-op / logged
     * when Redis is unavailable (deleteKeysByPattern swallows and returns 0).
     *
     * This became necessary with the cache key fix below. While callContext was part of the
     * key nothing could ever hit, so a stale entry was unreachable by construction; now that
     * the cache works, writes have to publish themselves.
     *
     * A single delete here is not quite enough: a reader that fetched the pre-write value from
     * the provider a moment earlier can still complete its own cache write AFTER this delete
     * finishes, silently reintroducing the stale entry for the rest of the TTL -- nothing else
     * would clear it until the next write. Scheduling a second delete closes that window the
     * conventional way: any straggler write that lands in the gap gets cleared shortly after,
     * long before an operator or caller would reasonably treat it as current.
     */
    private[util] def invalidateEndpointMappingCache(): Unit = {
      Redis.deleteKeysByPattern("*getEndpointMappings*")
      code.actorsystem.ObpActorSystem.localActorSystem.scheduler.scheduleOnce(
        endpointMappingCacheInvalidationDelay
      )(Redis.deleteKeysByPattern("*getEndpointMappings*"))(
        code.actorsystem.ObpActorSystem.localActorSystem.dispatcher
      )
      ()
    }

    private[util] val endpointMappingCacheInvalidationDelay: scala.concurrent.duration.FiniteDuration =
      scala.concurrent.duration.FiniteDuration(
        APIUtil.getPropsAsIntValue("endpointMapping.cache.invalidation.delay.ms", 500), "ms")

    def getEndpointMappingById(bankId: Option[String], endpointMappingId : String, callContext: Option[CallContext]): OBPReturnType[EndpointMappingT] = {
      validateBankId(bankId, callContext)

      val endpointMappingBox: Box[EndpointMappingT] = EndpointMappingProvider.endpointMappingProvider.vend.getById(bankId, endpointMappingId)
      Future{
        val endpointMapping = unboxFullOrFail(endpointMappingBox, callContext, s"$EndpointMappingNotFoundByEndpointMappingId Current ENDPOINT_MAPPING_ID is $endpointMappingId", 404)
        (endpointMapping, callContext)
      }
    }

    def getEndpointMappingByOperationId(bankId: Option[String], operationId : String, callContext: Option[CallContext]): OBPReturnType[EndpointMappingT] = {
      validateBankId(bankId, callContext)

      val endpointMappingBox: Box[EndpointMappingT] = EndpointMappingProvider.endpointMappingProvider.vend.getByOperationId(bankId, operationId)
      Future{
        val endpointMapping = unboxFullOrFail(endpointMappingBox, callContext, s"$EndpointMappingNotFoundByOperationId Current OPERATION_ID is $operationId",404)
        (endpointMapping, callContext)
      }
    }

    private[this] val endpointMappingTTL = APIUtil.getPropsValue(s"endpointMapping.cache.ttl.seconds", "0").toInt

    /**
     * The memoized half of getEndpointMappings, split into its own method for two reasons.
     *
     * Neither the key nor the cached value may mention the callContext. The key, because
     * CallContext carries per-request state (startTime, correlationId, url, verb, ipAddress, user) - keying on it
     * made the key unique per request, so the cache could never hit. The value, because a hit
     * would hand the caller the originating request's CallContext, and because Kryo
     * cannot encode the lambda reachable through CallContext.resourceDocument: every write of
     * the old (mappings, callContext) tuple failed and cachePut swallowed it as "result served
     * uncached", so endpointMapping.cache.ttl.seconds bought nothing but a WARN per call.
     */
    private def getEndpointMappingsCached(bankId: Option[String]): List[EndpointMappingT] = {
      import scala.concurrent.duration._

      val cacheKey = CacheKey("code.api.util.NewStyle.function", "getEndpointMappingsCached", bankId)
      Caching.memoizeSyncWithProvider(Some(cacheKey))(endpointMappingTTL.second) {
        EndpointMappingProvider.endpointMappingProvider.vend.getAllEndpointMappings(bankId)
      }
    }

    def getEndpointMappings(bankId: Option[String], callContext: Option[CallContext]): OBPReturnType[List[EndpointMappingT]] = Future{
      validateBankId(bankId, callContext)
      (getEndpointMappingsCached(bankId), callContext)
    }

    /**
     * Invalidate the Redis-backed resource-doc caches whose contents include
     * dynamic documentation (the `dynamic` and `all` views). Bumping the
     * namespace version orphans every cached key under that namespace, so the
     * next `/resource-docs` request regenerates from the database instead of
     * serving a pre-change snapshot (TTL is 1 hour by default).
     *
     * Call after a Dynamic Endpoint or Dynamic Resource Doc is created, updated,
     * or deleted: each one generates resource docs. For a Dynamic Entity,
     * DynamicEntityHelper.forgetDefinitions calls it once the change has
     * committed. The static resource-doc / swagger caches are not touched because
     * dynamic docs only reach them through the content=all documents, which are
     * left to their TTL.
     */
    private[code] def invalidateDynamicResourceDocCaches(): Unit = {
      Constant.incrementCacheNamespaceVersion(Constant.RD_DYNAMIC_NAMESPACE)
      Constant.incrementCacheNamespaceVersion(Constant.RD_ALL_NAMESPACE)
    }

    /**
     * This says whether a new Dynamic Entity name is allowed in every API version: it may not contain a
     * hyphen or any whitespace. A Domain API reads a hyphen in an entity-name segment of its URLs as an
     * underscore, so a name with a hyphen could be confused with the name that has an underscore there.
     * v6.0.0 and later also require lowercase snake_case; v4.0.0 still accepts other letters and digits.
     * Entities created before this rule keep their names, and only a new or changed name is checked.
     */
    private def dynamicEntityNameIsAllowed(entityName: String): Boolean =
      !entityName.exists(character => character == '-' || character.isWhitespace)

    private def refuseDynamicEntityName(entityName: String, callContext: Option[CallContext]): Future[Box[DynamicEntityT]] =
      Helper.booleanToFuture(s"$DynamicEntityNameHasHyphenOrSpace Current value: '$entityName'", 400, cc=callContext)(false)
        .map(_.asInstanceOf[Box[DynamicEntityT]])

    private def createDynamicEntity(dynamicEntity: DynamicEntityT, callContext: Option[CallContext]): Future[Box[DynamicEntityT]] = {
      val existsDynamicEntity = DynamicEntityProvider.connectorMethodProvider.vend.getByEntityName(dynamicEntity.bankId, dynamicEntity.entityName)

      if(existsDynamicEntity.isDefined) {
        val errorMsg = if (dynamicEntity.bankId.isEmpty)
          s"$DynamicEntityNameAlreadyExists current entityName is '${dynamicEntity.entityName}'."
        else
          s"$DynamicEntityNameAlreadyExists current entityName is '${dynamicEntity.entityName}' bankId is ${dynamicEntity.bankId.getOrElse("")}."

        return Helper.booleanToFuture(errorMsg, cc=callContext)(existsDynamicEntity.isEmpty).map(_.asInstanceOf[Box[DynamicEntityT]])
      }

      if (!dynamicEntityNameIsAllowed(dynamicEntity.entityName)) {
        return refuseDynamicEntityName(dynamicEntity.entityName, callContext)
      }

      val ambiguities = DomainApiPaths.storedEntityNameAmbiguities(dynamicEntity.bankId, dynamicEntity.entityName, None)
      if (ambiguities.nonEmpty) {
        return Helper.booleanToFuture(s"$DynamicPathAmbiguous${ambiguities.mkString("; ")}", 409, cc=callContext)(false).map(_.asInstanceOf[Box[DynamicEntityT]])
      }

      Future {
        // The provider calls DynamicEntityHelper.forgetDefinitions, which also drops the dynamic
        // resource-doc caches once the change has committed.
        DynamicEntityProvider.connectorMethodProvider.vend.createOrUpdate(dynamicEntity)
      }
    }

    private def updateDynamicEntity(dynamicEntity: DynamicEntityT, dynamicEntityId: String , callContext: Option[CallContext]): Future[Box[DynamicEntityT]] = {
      val originEntity = DynamicEntityProvider.connectorMethodProvider.vend.getById(dynamicEntity.bankId, dynamicEntityId)
      // if can't find by id, return 404 error
      val idNotExistsMsg = s"$DynamicEntityNotFoundByDynamicEntityId dynamicEntityId = ${dynamicEntity.dynamicEntityId.get}."

      if (originEntity.isEmpty) {
        return Helper.booleanToFuture(idNotExistsMsg, 404, cc=callContext)(originEntity.isDefined).map(_.asInstanceOf[Box[DynamicEntityT]])
      }

      val originEntityName = originEntity.map(_.entityName).orNull
      // if entityName changed and the new entityName already exists, return error message
      if(dynamicEntity.entityName != originEntityName) {
        val existsDynamicEntity = DynamicEntityProvider.connectorMethodProvider.vend.getByEntityName(dynamicEntity.bankId, dynamicEntity.entityName)

        if(existsDynamicEntity.isDefined) {
          val errorMsg = if (dynamicEntity.bankId.isDefined)
            s"$DynamicEntityNameAlreadyExists current entityName is '${dynamicEntity.entityName}' bankId(${dynamicEntity.bankId.getOrElse("")})"
          else
            s"$DynamicEntityNameAlreadyExists current entityName is '${dynamicEntity.entityName}'."
            
          return Helper.booleanToFuture(errorMsg, cc=callContext)(existsDynamicEntity.isEmpty).map(_.asInstanceOf[Box[DynamicEntityT]])
        }

        // Only a new name is checked, so an entity caught in an ambiguity that predates the rule, or named
        // with a hyphen before hyphens were refused, can still have its definition changed.
        if (!dynamicEntityNameIsAllowed(dynamicEntity.entityName)) {
          return refuseDynamicEntityName(dynamicEntity.entityName, callContext)
        }
        val ambiguities = DomainApiPaths.storedEntityNameAmbiguities(dynamicEntity.bankId, dynamicEntity.entityName, Some(originEntityName))
        if (ambiguities.nonEmpty) {
          return Helper.booleanToFuture(s"$DynamicPathAmbiguous${ambiguities.mkString("; ")}", 409, cc=callContext)(false).map(_.asInstanceOf[Box[DynamicEntityT]])
        }
      }

      Future {
        // The provider calls DynamicEntityHelper.forgetDefinitions, which also drops the dynamic
        // resource-doc caches once the change has committed.
        val saved = DynamicEntityProvider.connectorMethodProvider.vend.createOrUpdate(dynamicEntity)
        // a new name frees the old one: its grants go, the creator gets the new name's
        for {
          origin <- originEntity
          renamed <- saved if renamed.entityName != originEntityName
        } {
          code.scope.Scope.scope.vend.deleteDynamicEntityScopes(originEntityName, origin.bankId)
          Entitlement.entitlement.vend.deleteDynamicEntityEntitlement(
            originEntityName, origin.bankId, DynamicEntityInfo.generatedFieldRoleNames(origin))
          List(
            DynamicEntityInfo.canCreateRole(renamed.entityName, renamed.bankId),
            DynamicEntityInfo.canUpdateRole(renamed.entityName, renamed.bankId),
            DynamicEntityInfo.canGetRole(renamed.entityName, renamed.bankId),
            DynamicEntityInfo.canDeleteRole(renamed.entityName, renamed.bankId)
          ).foreach(role => Entitlement.entitlement.vend.addEntitlement(
            code.api.dynamic.entity.helper.DynamicEntitySpace.bankIdOrSystem(renamed.bankId), renamed.userId, role.toString()))
        }
        saved
      }

    }

    def createOrUpdateDynamicEntity(dynamicEntity: DynamicEntityT, callContext: Option[CallContext]): Future[Box[DynamicEntityT]] =
      dynamicEntity.dynamicEntityId match {
        case Some(dynamicEntityId) => updateDynamicEntity(dynamicEntity, dynamicEntityId, callContext)
        case None => createDynamicEntity(dynamicEntity, callContext)
      }

    /**
     * delete one DynamicEntity and corresponding entitlement and dynamic entitlement
     * @param dynamicEntityId
     * @return
     */
    def deleteDynamicEntity(bankId: Option[String], dynamicEntityId: String): Future[Box[Boolean]] = {
      validateBankId(bankId, None)
      Future {
        // Refused here as well as in the provider, because some callers do not look at the Box this returns.
        if (code.dynamicentityauditchain.DynamicEntityAuditChains.hasChain(dynamicEntityId))
          unboxFullOrFail(Empty, None, DynamicEntityHasAuditChain, 400)
        deleteDynamicEntityNow(bankId, dynamicEntityId)
      }
    }

    /**
     * The delete of deleteDynamicEntity on the calling thread, for a caller that deletes inside its own
     * database transaction (the bank cascade).
     */
    def deleteDynamicEntityNow(bankId: Option[String], dynamicEntityId: String): Box[Boolean] = {
      val result = for {
        entity <- DynamicEntityProvider.connectorMethodProvider.vend.getById(bankId, dynamicEntityId)
        fieldRoleNames = DynamicEntityInfo.generatedFieldRoleNames(entity)
        deleteEntityResult <- DynamicEntityProvider.connectorMethodProvider.vend.delete(entity)
        deleteEntitleMentResult <- if (deleteEntityResult) {
          // Consumers' Scopes go too, so they do not carry over to a new entity of this name
          code.scope.Scope.scope.vend.deleteDynamicEntityScopes(entity.entityName, entity.bankId)
            .flatMap(_ => Entitlement.entitlement.vend.deleteDynamicEntityEntitlement(entity.entityName, entity.bankId, fieldRoleNames))
        } else {
          Box !! false
        }
      } yield {
        if (deleteEntitleMentResult) {
          // The Role names carry no bank, so while an entity of this name is left in another space
          // they are still its Roles and stay registered.
          val nameStillUsed = DynamicEntityProvider.connectorMethodProvider.vend
            .getDynamicEntities(None, returnBothBankAndSystemLevel = true)
            .exists(_.entityName == entity.entityName)
          if (!nameStillUsed)
            (DynamicEntityInfo.roleNames(entity.entityName, entity.bankId) ++ fieldRoleNames).foreach(ApiRole.removeDynamicApiRole(_))
          // Cascade row-level ACL rows for this entity (§7) — safety net for any rows not already
          // cleaned up by per-row delete; no-op for non-row-level entities.
          code.DynamicData.DynamicDataAccessProvider.provider.vend.deleteAllForEntity(entity.bankId, entity.entityName)
        }
        deleteEntitleMentResult
      }
      // The entity's generated resource docs go with it: the provider's delete calls
      // DynamicEntityHelper.forgetDefinitions, which drops the doc caches once the delete has committed.
      result
    }

    def getDynamicEntityById(bankId: Option[String], dynamicEntityId : String, callContext: Option[CallContext]): OBPReturnType[DynamicEntityT] = {
      validateBankId(bankId, callContext)

      val dynamicEntityBox: Box[DynamicEntityT] = DynamicEntityProvider.connectorMethodProvider.vend.getById(bankId, dynamicEntityId)
      val dynamicEntity = unboxFullOrFail(dynamicEntityBox, callContext, DynamicEntityNotFoundByDynamicEntityId, 404)
      Future{
        (dynamicEntity, callContext)
      }
    }

    def getDynamicEntityByEntityName(bankId: Option[String], entityName : String, callContext: Option[CallContext]): OBPReturnType[Box[DynamicEntityT]] = {
      validateBankId(bankId, callContext)
      Future {
        val boxedDynamicEntity = DynamicEntityProvider.connectorMethodProvider.vend.getByEntityName(bankId, entityName)
        (boxedDynamicEntity, callContext)
      }
    }

    private[this] val dynamicEntityTTL = {
      if(Props.testMode || Props.devMode) 0
      else APIUtil.getPropsValue(s"dynamicEntity.cache.ttl.seconds", "30").toInt
    }

    def getDynamicEntities(bankId: Option[String], returnBothBankAndSystemLevel: Boolean): List[DynamicEntityT] = {
      validateBankId(bankId, None)
      getDynamicEntities(bankId, returnBothBankAndSystemLevel, dynamicEntityDefinitionsVersion)
    }

    /**
     * The dynamic_entity cache namespace version, which the memoized definition lists below carry in their
     * keys. DynamicEntityHelper.forgetDefinitions bumps it once a definition change has committed, so every
     * list memoized before the change becomes unreachable on every instance, including one that a read still
     * in flight writes after the bump: it is written under the version that read started with.
     */
    private def dynamicEntityDefinitionsVersion: Long =
      if (dynamicEntityTTL == 0) 0L // nothing is memoized, so no need to ask Redis
      else Constant.recentCacheNamespaceVersion(Constant.DYNAMIC_ENTITY_NAMESPACE)

    // The version is part of the key, so a definition change makes the old lists unreachable. The name
    // stays getDynamicEntities so the key and its Telemetry label stay the same apart from the version.
    private def getDynamicEntities(bankId: Option[String], returnBothBankAndSystemLevel: Boolean, definitionsVersion: Long): List[DynamicEntityT] = {
      import scala.concurrent.duration._

      val cacheKey = CacheKey("code.api.util.NewStyle.function", "getDynamicEntities", bankId, returnBothBankAndSystemLevel, definitionsVersion)
      Caching.memoizeSyncWithProvider(Some(cacheKey))(dynamicEntityTTL.second) {
        DynamicEntityProvider.connectorMethodProvider.vend.getDynamicEntities(bankId, returnBothBankAndSystemLevel)
      }
    }

    def getDynamicEntitiesByUserId(userId: String): List[DynamicEntityT] =
      getDynamicEntitiesByUserId(userId, dynamicEntityDefinitionsVersion)

    private def getDynamicEntitiesByUserId(userId: String, definitionsVersion: Long): List[DynamicEntityT] = {
      import scala.concurrent.duration._

      val cacheKey = CacheKey("code.api.util.NewStyle.function", "getDynamicEntitiesByUserId", userId, definitionsVersion)
      Caching.memoizeSyncWithProvider(Some(cacheKey))(dynamicEntityTTL.second) {
        DynamicEntityProvider.connectorMethodProvider.vend.getDynamicEntitiesByUserId(userId: String)
      }
    }
    
    def makeHistoricalPayment(
      fromAccount: BankAccount,
      toAccount: BankAccount,
      posted:  Date,
      completed: Date,
      amount: BigDecimal,
      currency: String,
      description: String,
      transactionRequestType: String,
      chargePolicy: String,
      callContext: Option[CallContext]
    ) : OBPReturnType[TransactionId] =
      Connector.connector.vend.makeHistoricalPayment(
        fromAccount: BankAccount,
        toAccount: BankAccount,
        posted:  Date,
        completed: Date,
        amount: BigDecimal,
        currency: String,
        description: String,
        transactionRequestType: String,
        chargePolicy: String,
        callContext: Option[CallContext]
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$CreateTransactionsException"), i._2)
      }

    def invokeDynamicConnector(operation: DynamicEntityOperation,
                               entityName: String,
                               requestBody: Option[JObject],
                               entityId: Option[String],
                               bankId: Option[String],
                               queryParameters: Option[Map[String, List[String]]],
                               userId: Option[String],
                               isPersonalEntity: Boolean,
                               callContext: Option[CallContext]): OBPReturnType[Box[JValue]] = {
      import DynamicEntityOperation._
      validateBankId(bankId, callContext)

      val dynamicEntityBox = DynamicEntityProvider.connectorMethodProvider.vend.getByEntityName(bankId, entityName)
      // do validate, any validate process fail will return immediately
      if(dynamicEntityBox.isEmpty) {
        return Helper.booleanToFuture(s"$DynamicEntityNotExists entity's name is '$entityName'", cc=callContext)(false)
          .map(it => (it.map(_.asInstanceOf[JValue]), callContext))
      }

      //To make sure create and update contain the requestBody
      if(operation == CREATE || operation == UPDATE) {
        if(requestBody.isEmpty) {
          throw new RuntimeException(s"$InvalidJsonFormat requestBody is required for $operation operation.")
        }
      }
      
      //To make sure the GET_ONE/UPDATE/DELETE contain the entityId
      if(operation == GET_ONE || operation == UPDATE || operation == DELETE) {
        if (entityId.isEmpty || entityId.filter(StringUtils.isBlank).isDefined) {
          throw new RuntimeException(s"$InvalidJsonFormat entityId is required for $operation operation.")
        }
      }
      
      // check if there is (entityIdName, entityIdValue) pair in the requestBody, if no, we will add it. 
      val requestBodyDynamicInstance: Option[JObject] = requestBody.map { requestJsonJObject =>
       
        val entityIdName = DynamicEntityHelper.createEntityId(entityName)
        
        val entityIdValue = requestJsonJObject \ entityIdName

        entityIdValue match {
            //if the value is not existing, we need to add the `(entityIdName, entityIdValue)` pair
          case JNothing | JNull => requestJsonJObject ~ (entityIdName -> entityId.getOrElse(generateUUID()))
            // if it is there, we just return it. 
          case _: JString => requestJsonJObject
            //If it is Integer, we need to cast it to String.
          case JInt(i) => JsonUtils.transformField(requestJsonJObject){
            case (jField, "") if jField.name == entityIdName => JField(entityIdName, JString(i.toString))
          }.asInstanceOf[JObject]
            //If it contains `entityIdName` and value is EmptyString, we need to set the `entityId or new UUID` for the value.
          case _ => JsonUtils.transformField(requestJsonJObject){
            case (jField, "") if jField.name == entityIdName => JField(entityIdName, JString(entityId.getOrElse(generateUUID())))
          }.asInstanceOf[JObject]
        }
      }

      // The id of a Dynamic Entity record is kept in a database column of a fixed width
      // (code.DynamicData.DynamicData.DynamicDataId). A caller is allowed to supply that id instead of
      // letting one be generated, which is how an entity is given a natural key such as a country code,
      // so the value can be any length at all. Check it here and answer with a message that says what is
      // wrong: without this check an over-long id only fails once it reaches the database driver, and the
      // caller is told nothing more useful than "value too long for type character varying".
      val maximumRecordIdLength = code.DynamicData.DynamicData.idColumnWidth
      val overLongRecordId: Option[String] = requestBodyDynamicInstance.flatMap { body =>
        body \ DynamicEntityHelper.createEntityId(entityName) match {
          case JString(recordId) if recordId.length > maximumRecordIdLength => Some(recordId)
          case _ => None
        }
      }
      if (overLongRecordId.isDefined) {
        return Helper.booleanToFuture(
          s"$DynamicEntityRecordIdTooLong The maximum length is $maximumRecordIdLength characters, the given id is ${overLongRecordId.get.length} characters long.",
          cc = callContext)(false)
          .map(it => (it.map(_.asInstanceOf[JValue]), callContext))
      }

      requestBodyDynamicInstance match {
          // @(variable-binding pattern), we can use the empty variable 
          // If there is not instance in requestBody, we just call the `dynamicEntityProcess` directly.
        case empty @None => 
          Connector.connector.vend.dynamicEntityProcess(operation, entityName, empty, entityId, bankId, queryParameters, userId, isPersonalEntity, callContext)
        // @(variable-binding pattern), we can use both v and body variables.
        case requestBody @Some(body) =>
          // If the request body is existing, we need to validate the body first. 
          val dynamicEntity: DynamicEntityT = dynamicEntityBox.openOrThrowException(DynamicEntityNotExists)
          dynamicEntity.validateEntityJson(body, callContext).flatMap {
            // If there is no error in the request body
            case None => 
              Connector.connector.vend.dynamicEntityProcess(operation, entityName, requestBody, entityId, bankId, queryParameters, userId,  isPersonalEntity, callContext)
            // If there are errors, we need to show them to end user. 
            case Some(errorMsg) => 
              Helper.booleanToFuture(s"$DynamicEntityInstanceValidateFail details: $errorMsg", cc=callContext)(false)
              .map(it => (it.map(_.asInstanceOf[JValue]), callContext))
          }
      }
    }
    def dynamicEndpointProcess(url: String, jValue: JValue, method: HttpMethod, params: Map[String, List[String]], pathParams: Map[String, String],
      callContext: Option[CallContext]): OBPReturnType[Box[JValue]] = {
      Connector.connector.vend.dynamicEndpointProcess(url, jValue, method, params, pathParams, callContext)
    }


    def createDirectDebit(bankId : String, 
                          accountId: String, 
                          customerId: String,
                          userId: String,
                          couterpartyId: String,
                          dateSigned: Date,
                          dateStarts: Date,
                          dateExpires: Option[Date], 
                          callContext: Option[CallContext]): OBPReturnType[DirectDebitTrait] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.createDirectDebit(
        bankId, 
        accountId, 
        customerId, 
        userId, 
        couterpartyId, 
        dateSigned, 
        dateStarts, 
        dateExpires, 
        callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def createStandingOrder(bankId: String,
                            accountId: String,
                            customerId: String,
                            userId: String,
                            couterpartyId: String,
                            amountValue: BigDecimal,
                            amountCurrency: String,
                            whenFrequency: String,
                            whenDetail: String,
                            dateSigned: Date,
                            dateStarts: Date,
                            dateExpires: Option[Date],
                            callContext: Option[CallContext]): OBPReturnType[StandingOrderTrait] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.createStandingOrder(
        bankId,
        accountId,
        customerId,
        userId,
        couterpartyId,
        amountValue,
        amountCurrency,
        whenFrequency,
        whenDetail,
        dateSigned,
        dateStarts,
        dateExpires,
        callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    private lazy val supportedConnectorNames: Set[String] = {
       APIUtil.getPropsValue("connector", "star") match {
         case "star" =>
           APIUtil.getPropsValue("starConnector_supported_types", "mapped")
           .split(',').map(_.trim).toSet
         case conn => Set(conn)
       }
    }

    def getSupportedConnectorNames(): List[String] = {
      Connector.nameToConnector.keys
        .filter(it => supportedConnectorNames.exists(it.startsWith(_)))
        .toList
    }

    def getConnectorByName(connectorName: String): Option[Connector] = {
      if(supportedConnectorNames.exists(connectorName.startsWith _)) {
        Connector.nameToConnector.get(connectorName)
      } else {
        None
      }
    }

    def getConnectorMethod(connectorName: String, methodName: String): Option[java.lang.reflect.Method] = {
      getConnectorByName(connectorName).flatMap(_.callableMethods.get(methodName))
    }

    def createDynamicEndpoint(bankId:Option[String], userId: String, swaggerString: String, callContext: Option[CallContext]): OBPReturnType[DynamicEndpointT] = {
      validateBankId(bankId, callContext)
      Future {
        val created = DynamicEndpointProvider.connectorMethodProvider.vend.create(bankId: Option[String], userId, swaggerString)
        if (created.isDefined) invalidateDynamicResourceDocCaches()
        (created, callContext)
      } map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def updateDynamicEndpointHost(bankId: Option[String], userId: String, swaggerString: String, callContext: Option[CallContext]): OBPReturnType[DynamicEndpointT] = {
      validateBankId(bankId, callContext)
      Future {
        val updated = DynamicEndpointProvider.connectorMethodProvider.vend.updateHost(bankId, userId, swaggerString)
        if (updated.isDefined) invalidateDynamicResourceDocCaches()
        (updated, callContext)
      } map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def getDynamicEndpoint(bankId: Option[String], dynamicEndpointId: String, callContext: Option[CallContext]): OBPReturnType[DynamicEndpointT] = {
      validateBankId(bankId, callContext)

      val dynamicEndpointBox: Box[DynamicEndpointT] = DynamicEndpointProvider.connectorMethodProvider.vend.get(bankId, dynamicEndpointId)
      val errorMessage = 
        if(bankId.isEmpty)
          DynamicEndpointNotFoundByDynamicEndpointId.replace("DYNAMIC_ENDPOINT_ID.", s"DYNAMIC_ENDPOINT_ID($dynamicEndpointId).")
        else
          DynamicEndpointNotFoundByDynamicEndpointId.replace("for DYNAMIC_ENDPOINT_ID.",s"for DYNAMIC_ENDPOINT_ID($dynamicEndpointId) and BANK_ID(${bankId.getOrElse("")}).")
      val dynamicEndpoint = unboxFullOrFail(dynamicEndpointBox, callContext, errorMessage, 404)
      Future{
        (dynamicEndpoint, callContext)
      }
    }

    def getDynamicEndpoints(bankId: Option[String], callContext: Option[CallContext]): OBPReturnType[List[DynamicEndpointT]] = {
      validateBankId(bankId, callContext)
      Future {
        (DynamicEndpointProvider.connectorMethodProvider.vend.getAll(bankId), callContext)
      }
    }

    def getDynamicEndpointsByUserId(userId: String, callContext: Option[CallContext]): OBPReturnType[List[DynamicEndpointT]] = Future {
      (DynamicEndpointProvider.connectorMethodProvider.vend.getDynamicEndpointsByUserId(userId), callContext)
    }
    /**
     * delete one DynamicEndpoint and corresponding entitlement and dynamic entitlement
     * @param dynamicEndpointId
     * @param callContext
     * @return
     */
    def deleteDynamicEndpoint(bankId: Option[String], dynamicEndpointId: String, callContext: Option[CallContext]): Future[Box[Boolean]] = {
      validateBankId(bankId, callContext)

      val dynamicEndpoint: OBPReturnType[DynamicEndpointT] = this.getDynamicEndpoint(bankId, dynamicEndpointId, callContext)
        for {
          (entity, _) <- dynamicEndpoint
          deleteEndpointResult: Box[Boolean] = {
            val roles = DynamicEndpointHelper.getRoles(bankId, dynamicEndpointId).map(_.toString())
            // keep a Role another Dynamic Endpoint still uses
            val stillUsed = DynamicEndpointHelper.roleNamesOfOtherDynamicEndpoints(dynamicEndpointId)
            roles.filterNot(stillUsed.contains).foreach(ApiRole.removeDynamicApiRole(_))
            val rolesDeleteResult: Box[Boolean] =
              Entitlement.entitlement.vend.deleteEntitlements(roles, entity.bankId.getOrElse(""))
            Box !! (rolesDeleteResult == Full(true))
            } 
          deleteSuccess = if(deleteEndpointResult.isDefined && deleteEndpointResult.head) {
            tryo {DynamicEndpointProvider.connectorMethodProvider.vend.delete(bankId, dynamicEndpointId)}
          }else{
            Full(false)
          }
        } yield {
          if (deleteSuccess == Full(true)) invalidateDynamicResourceDocCaches()
          deleteSuccess
        }
    }

    def deleteCustomerAttribute(customerAttributeId : String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Connector.connector.vend.deleteCustomerAttribute(customerAttributeId, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def createCounterparty(
      name: String,
      description: String,
      currency: String,
      createdByUserId: String,
      thisBankId: String,
      thisAccountId: String,
      thisViewId: String,
      otherAccountRoutingScheme: String,
      otherAccountRoutingAddress: String,
      otherAccountSecondaryRoutingScheme: String,
      otherAccountSecondaryRoutingAddress: String,
      otherBankRoutingScheme: String,
      otherBankRoutingAddress: String,
      otherBranchRoutingScheme: String,
      otherBranchRoutingAddress: String,
      isBeneficiary:Boolean,
      bespoke: List[CounterpartyBespoke],
      callContext: Option[CallContext]) : OBPReturnType[CounterpartyTrait] = {
      Future {
        unboxFullOrFail(Connector.connector.vend.createCounterparty(
          name: String,
          description: String,
          currency: String,
          createdByUserId: String,
          thisBankId: String,
          thisAccountId: String,
          thisViewId: String,
          otherAccountRoutingScheme: String,
          otherAccountRoutingAddress: String,
          otherAccountSecondaryRoutingScheme: String,
          otherAccountSecondaryRoutingAddress: String,
          otherBankRoutingScheme: String,
          otherBankRoutingAddress: String,
          otherBranchRoutingScheme: String,
          otherBranchRoutingAddress: String,
          isBeneficiary:Boolean,
          bespoke: List[CounterpartyBespoke],
          callContext: Option[CallContext]
        ), callContext, s"$CreateCounterpartyError ")
      }}

    def getOrCreateMetadata(
      bankId: BankId, 
      accountId : AccountId, 
      counterpartyId:String, 
      counterpartyName:String,
      callContext: Option[CallContext]
    )  : OBPReturnType[CounterpartyMetadata]= {
      Future{(unboxFullOrFail(Counterparties.counterparties.vend.getOrCreateMetadata(bankId: BankId,
        accountId : AccountId,
        counterpartyId:String,
        counterpartyName:String
      ), callContext, CreateOrUpdateCounterpartyMetadataError), callContext)}
    }
    def deleteMetadata(
      bankId: BankId, 
      accountId : AccountId, 
      counterpartyId:String, 
      callContext: Option[CallContext]
    )  : OBPReturnType[Boolean]= {
      Future{(unboxFullOrFail(Counterparties.counterparties.vend.deleteMetadata(
        bankId: BankId,
        accountId : AccountId,
        counterpartyId:String
      ), callContext, DeleteCounterpartyMetadataError), callContext)}
    }

    def getPhysicalCardsForUser(user : User, callContext: Option[CallContext]) : OBPReturnType[List[PhysicalCard]] = {
      Connector.connector.vend.getPhysicalCardsForUser(user : User, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$CardNotFound"), i._2)
      }
    }

    def checkUKConsent(user: User, callContext: Option[CallContext]) = Future {
      Consent.checkUKConsent(user, callContext)
    } map { fullBoxOrException(_) }


    def getApiCollectionById(apiCollectionId : String, callContext: Option[CallContext]) : OBPReturnType[ApiCollectionTrait] = {
      Future(DoobieApiCollectionsProvider.getApiCollectionById(apiCollectionId)) map {
        i => (unboxFullOrFail(i, callContext, s"$ApiCollectionNotFound Please specify a valid value for API_COLLECTION_ID. Current API_COLLECTION_ID($apiCollectionId) "), callContext)
      }
    }

    def getApiCollectionByUserIdAndCollectionName(userId : String, apiCollectionName : String, callContext: Option[CallContext]) : OBPReturnType[ApiCollectionTrait] = {
      Future(DoobieApiCollectionsProvider.getApiCollectionByUserIdAndCollectionName(userId, apiCollectionName)) map {
        i => (unboxFullOrFail(i, callContext, s"$ApiCollectionNotFound Please specify a valid value for API_COLLECTION_NAME. Current API_COLLECTION_NAME($apiCollectionName) "), callContext)
      }
    }

    def getApiCollectionsByUserId(userId : String, callContext: Option[CallContext]) : OBPReturnType[List[ApiCollectionTrait]] = {
      Future(DoobieApiCollectionsProvider.getApiCollectionsByUserId(userId), callContext) 
    }

    def getAllApiCollections(callContext: Option[CallContext]) : OBPReturnType[List[ApiCollectionTrait]] = {
      Future(DoobieApiCollectionsProvider.getAllApiCollections(), callContext) 
    }

    def getFeaturedApiCollections(callContext: Option[CallContext]) : OBPReturnType[List[ApiCollectionTrait]] = {
      // First get featured collections from database, sorted by sortOrder
      val dbFeaturedApiCollections = DoobieFeaturedApiCollectionsProvider.getAllFeaturedApiCollections()
      val dbApiCollectionIds = dbFeaturedApiCollections.map(_.apiCollectionId).toSet

      // Get actual ApiCollections for database featured entries
      val dbApiCollections = dbFeaturedApiCollections
        .map(f => DoobieApiCollectionsProvider.getApiCollectionById(f.apiCollectionId))
        .filter(_.isDefined)
        .filter(_.head.isSharable)
        .map(_.head)

      // Get props-based featured IDs that are NOT in database
      val propsApiCollectionIds = APIUtil.getPropsValue("featured_api_collection_ids", "")
        .split(",")
        .map(_.trim)
        .filter(_.nonEmpty)
        .toList
        .filterNot(dbApiCollectionIds.contains)

      // Get actual ApiCollections for props entries and sort them by name
      val propsApiCollections = propsApiCollectionIds
        .map(DoobieApiCollectionsProvider.getApiCollectionById)
        .filter(_.isDefined)
        .filter(_.head.isSharable)
        .map(_.head)
        .sortBy(_.apiCollectionName)

      // Merge: database entries first (preserve sortOrder), then props entries (sorted by name)
      Future{(dbApiCollections ++ propsApiCollections, callContext)}
    }
    
    def createApiCollection(
      userId: String,
      apiCollectionName: String,
      isSharable: Boolean,
      description: String,
      callContext: Option[CallContext]
    ) : OBPReturnType[ApiCollectionTrait] = {
      Future(DoobieApiCollectionsProvider.createApiCollection(
        userId: String,
        apiCollectionName: String,
        isSharable: Boolean,
        description: String)
      ) map {
        i => (unboxFullOrFail(i, callContext, CreateApiCollectionError), callContext)
      }
    }    
    
    def updateApiCollection(apiCollectionId : String, 
                            apiCollectionName: String, 
                            isSharable: Boolean, 
                            description: String, 
                            callContext: Option[CallContext]
    ) : OBPReturnType[ApiCollectionTrait] = {
      Future(DoobieApiCollectionsProvider.updateApiCollectionById(
        apiCollectionId: String,
        apiCollectionName: String,
        description: String,
        isSharable: Boolean)
      ) map {
        i => (unboxFullOrFail(i, callContext, UpdateApiCollectionError), callContext)
      }
    }

    def getUserByUserId(userId : String, callContext: Option[CallContext]) : OBPReturnType[User] = {
      Users.users.vend.getUserByUserIdFuture(userId) map {
        x => (unboxFullOrFail(x, callContext, s"$UserNotFoundByUserId Current USER_ID($userId) "),callContext)
      }
    }
    def getUsersByUserIds(userIds : List[String], callContext: Option[CallContext]) : OBPReturnType[List[User]] = {
      val users = for {
        userId <- userIds
        user <- Users.users.vend.getUserByUserId(userId)
        //(attributes, callContext) <- NewStyle.function.getUserAttributes(userId, callContext)
      } yield {
        user
      }
      Future(users,callContext)
    }

    def deleteApiCollectionById(apiCollectionId : String, callContext: Option[CallContext]) : OBPReturnType[Boolean] = {
      Future(DoobieApiCollectionsProvider.deleteApiCollectionById(apiCollectionId)) map {
        i => (unboxFullOrFail(i, callContext, s"$DeleteApiCollectionError Current API_COLLECTION_ID($apiCollectionId) "), callContext)
      }
    }

    def getApiProductByBankIdAndCode(bankId: String, apiProductCode: String, callContext: Option[CallContext]): OBPReturnType[ApiProductTrait] = {
      Future(MappedApiProductsProvider.getApiProductByBankIdAndCode(bankId, apiProductCode)) map {
        i => (unboxFullOrFail(i, callContext, s"$ApiProductNotFound Current BANK_ID($bankId) API_PRODUCT_CODE($apiProductCode)"), callContext)
      }
    }

    def getApiProductsByBankId(bankId: String, callContext: Option[CallContext]): OBPReturnType[List[ApiProductTrait]] = {
      Future(MappedApiProductsProvider.getApiProductsByBankId(bankId), callContext)
    }

    def getApiProductsByBankId(bankId: String, tag: Option[String], callContext: Option[CallContext]): OBPReturnType[List[ApiProductTrait]] = {
      Future(MappedApiProductsProvider.getApiProductsByBankId(bankId, tag), callContext)
    }

    def createOrUpdateApiProduct(
      bankId: String,
      apiProductCode: String,
      parentApiProductCode: String,
      name: String,
      category: String,
      moreInfoUrl: String,
      termsAndConditionsUrl: String,
      description: String,
      collectionId: String,
      monthlySubscriptionCurrency: String,
      monthlySubscriptionAmount: String,
      perSecondCallLimit: Long,
      perMinuteCallLimit: Long,
      perHourCallLimit: Long,
      perDayCallLimit: Long,
      perWeekCallLimit: Long,
      perMonthCallLimit: Long,
      tags: List[String],
      callContext: Option[CallContext]
    ): OBPReturnType[ApiProductTrait] = {
      Future(MappedApiProductsProvider.createOrUpdateApiProduct(
        bankId, apiProductCode, parentApiProductCode, name, category,
        moreInfoUrl, termsAndConditionsUrl, description,
        collectionId, monthlySubscriptionCurrency, monthlySubscriptionAmount,
        perSecondCallLimit, perMinuteCallLimit, perHourCallLimit,
        perDayCallLimit, perWeekCallLimit, perMonthCallLimit,
        tags
      )) map {
        i => (unboxFullOrFail(i, callContext, CreateApiProductError), callContext)
      }
    }

    def deleteApiProduct(bankId: String, apiProductCode: String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Future(MappedApiProductsProvider.deleteApiProduct(bankId, apiProductCode)) map {
        i => (unboxFullOrFail(i, callContext, s"$DeleteApiProductError Current BANK_ID($bankId) API_PRODUCT_CODE($apiProductCode)"), callContext)
      }
    }

    def getApiProductAttributeById(apiProductAttributeId: String, callContext: Option[CallContext]): OBPReturnType[ApiProductAttributeTrait] = {
      Future(DoobieApiProductAttributesProvider.getApiProductAttributeById(apiProductAttributeId)) map {
        i => (unboxFullOrFail(i, callContext, s"$ApiProductAttributeNotFound Current API_PRODUCT_ATTRIBUTE_ID($apiProductAttributeId)"), callContext)
      }
    }

    def getApiProductAttributesByBankIdAndCode(bankId: String, apiProductCode: String, callContext: Option[CallContext]): OBPReturnType[List[ApiProductAttributeTrait]] = {
      Future(DoobieApiProductAttributesProvider.getApiProductAttributesByBankIdAndCode(bankId, apiProductCode)) map {
        i => (unboxFullOrFail(i, callContext, s"$ApiProductAttributeNotFound Current BANK_ID($bankId) API_PRODUCT_CODE($apiProductCode)"), callContext)
      }
    }

    def createOrUpdateApiProductAttribute(
      bankId: String,
      apiProductCode: String,
      apiProductAttributeId: Option[String],
      name: String,
      attributeType: String,
      value: String,
      isActive: Option[Boolean],
      callContext: Option[CallContext]
    ): OBPReturnType[ApiProductAttributeTrait] = {
      Future(DoobieApiProductAttributesProvider.createOrUpdateApiProductAttribute(
        bankId, apiProductCode, apiProductAttributeId, name, attributeType, value, isActive
      )) map {
        i => (unboxFullOrFail(i, callContext, CreateApiProductAttributeError), callContext)
      }
    }

    def deleteApiProductAttribute(apiProductAttributeId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Future(DoobieApiProductAttributesProvider.deleteApiProductAttribute(apiProductAttributeId)) map {
        i => (unboxFullOrFail(i, callContext, s"$DeleteApiProductAttributeError Current API_PRODUCT_ATTRIBUTE_ID($apiProductAttributeId)"), callContext)
      }
    }

    // ─── API Product Subscriptions (see docs/API_PRODUCT_SUBSCRIPTION_PLAN.md) ───

    def createApiProductSubscription(
      bankId: String,
      apiProductCode: String,
      consumerId: String,
      status: String,
      startDate: java.util.Date,
      endDate: Option[java.util.Date],
      createdByUserId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[ApiProductSubscriptionTrait] = {
      Future(DoobieApiProductSubscriptionsProvider.createApiProductSubscription(
        bankId, apiProductCode, consumerId, status, startDate, endDate, createdByUserId
      )) map {
        i => (unboxFullOrFail(i, callContext, CreateApiProductSubscriptionError), callContext)
      }
    }

    def getApiProductSubscriptionById(apiProductSubscriptionId: String, callContext: Option[CallContext]): OBPReturnType[ApiProductSubscriptionTrait] = {
      Future(DoobieApiProductSubscriptionsProvider.getApiProductSubscriptionById(apiProductSubscriptionId)) map {
        i => (unboxFullOrFail(i, callContext, s"$ApiProductSubscriptionNotFound Current API_PRODUCT_SUBSCRIPTION_ID($apiProductSubscriptionId)", 404), callContext)
      }
    }

    def getApiProductSubscriptionsByConsumerId(consumerId: String, callContext: Option[CallContext]): OBPReturnType[List[ApiProductSubscriptionTrait]] = {
      Future(DoobieApiProductSubscriptionsProvider.getApiProductSubscriptionsByConsumerId(consumerId), callContext)
    }

    def getApiProductSubscriptionsByConsumerIds(consumerIds: List[String], callContext: Option[CallContext]): OBPReturnType[List[ApiProductSubscriptionTrait]] = {
      Future(DoobieApiProductSubscriptionsProvider.getApiProductSubscriptionsByConsumerIds(consumerIds), callContext)
    }

    def getApiProductSubscriptionsByBankIdAndProductCode(bankId: String, apiProductCode: String, callContext: Option[CallContext]): OBPReturnType[List[ApiProductSubscriptionTrait]] = {
      Future(DoobieApiProductSubscriptionsProvider.getApiProductSubscriptionsByBankIdAndProductCode(bankId, apiProductCode), callContext)
    }

    def getNonCancelledApiProductSubscription(consumerId: String, bankId: String, apiProductCode: String, callContext: Option[CallContext]): Future[Box[ApiProductSubscriptionTrait]] = {
      Future(DoobieApiProductSubscriptionsProvider.getNonCancelledApiProductSubscription(consumerId, bankId, apiProductCode))
    }

    /**
     * Validates the status value and the transition (ApiProductSubscriptionStatus), then moves it.
     * Phase 3 of the plan hooks enforcement (rate limits, scopes) in here.
     */
    def updateApiProductSubscriptionStatus(apiProductSubscriptionId: String, newStatus: String, endDate: Option[java.util.Date], callContext: Option[CallContext]): OBPReturnType[ApiProductSubscriptionTrait] = {
      for {
        (current, _) <- getApiProductSubscriptionById(apiProductSubscriptionId, callContext)
        _ <- Helper.booleanToFuture(s"$InvalidApiProductSubscriptionStatus Current value: $newStatus", cc = callContext) {
          ApiProductSubscriptionStatus.isValid(newStatus)
        }
        _ <- Helper.booleanToFuture(
          s"$InvalidApiProductSubscriptionStatusTransition From ${current.status} to $newStatus. Allowed from ${current.status}: ${ApiProductSubscriptionStatus.allowedFrom(current.status).toList.sorted.mkString(", ")}.",
          cc = callContext) {
          ApiProductSubscriptionStatus.canTransition(current.status, newStatus)
        }
        updated <- Future(DoobieApiProductSubscriptionsProvider.updateApiProductSubscriptionStatus(apiProductSubscriptionId, newStatus, endDate)) map {
          unboxFullOrFail(_, callContext, UpdateApiProductSubscriptionError)
        }
        // Phase 3: apply rate limits and scopes for the new status; returns the refreshed subscription.
        enforced <- ApiProductSubscriptionEnforcer.onStatusChanged(updated)
      } yield (enforced, callContext)
    }

    def deleteApiProductSubscription(apiProductSubscriptionId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Future(DoobieApiProductSubscriptionsProvider.deleteApiProductSubscription(apiProductSubscriptionId)) map {
        i => (unboxFullOrFail(i, callContext, s"$DeleteApiProductSubscriptionError Current API_PRODUCT_SUBSCRIPTION_ID($apiProductSubscriptionId)"), callContext)
      }
    }

    def getApiProductSubscriptionAttributes(apiProductSubscriptionId: String, callContext: Option[CallContext]): OBPReturnType[List[ApiProductSubscriptionAttributeTrait]] = {
      Future(DoobieApiProductSubscriptionAttributesProvider.getApiProductSubscriptionAttributes(apiProductSubscriptionId)) map {
        i => (unboxFullOrFail(i, callContext, s"$ApiProductSubscriptionAttributeNotFound Current API_PRODUCT_SUBSCRIPTION_ID($apiProductSubscriptionId)"), callContext)
      }
    }

    def getApiProductSubscriptionAttributeById(apiProductSubscriptionAttributeId: String, callContext: Option[CallContext]): OBPReturnType[ApiProductSubscriptionAttributeTrait] = {
      Future(DoobieApiProductSubscriptionAttributesProvider.getApiProductSubscriptionAttributeById(apiProductSubscriptionAttributeId)) map {
        i => (unboxFullOrFail(i, callContext, s"$ApiProductSubscriptionAttributeNotFound Current API_PRODUCT_SUBSCRIPTION_ATTRIBUTE_ID($apiProductSubscriptionAttributeId)", 404), callContext)
      }
    }

    def createOrUpdateApiProductSubscriptionAttribute(
      apiProductSubscriptionId: String,
      apiProductSubscriptionAttributeId: Option[String],
      name: String,
      attributeType: String,
      value: String,
      isActive: Option[Boolean],
      callContext: Option[CallContext]
    ): OBPReturnType[ApiProductSubscriptionAttributeTrait] = {
      Future(DoobieApiProductSubscriptionAttributesProvider.createOrUpdateApiProductSubscriptionAttribute(
        apiProductSubscriptionId, apiProductSubscriptionAttributeId, name, attributeType, value, isActive
      )) map {
        i => (unboxFullOrFail(i, callContext, CreateApiProductSubscriptionAttributeError), callContext)
      }
    }

    def deleteApiProductSubscriptionAttribute(apiProductSubscriptionAttributeId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Future(DoobieApiProductSubscriptionAttributesProvider.deleteApiProductSubscriptionAttribute(apiProductSubscriptionAttributeId)) map {
        i => (unboxFullOrFail(i, callContext, s"$DeleteApiProductSubscriptionAttributeError Current API_PRODUCT_SUBSCRIPTION_ATTRIBUTE_ID($apiProductSubscriptionAttributeId)"), callContext)
      }
    }

    def deleteApiProductSubscriptionAttributes(apiProductSubscriptionId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Future(DoobieApiProductSubscriptionAttributesProvider.deleteApiProductSubscriptionAttributes(apiProductSubscriptionId)) map {
        i => (unboxFullOrFail(i, callContext, s"$DeleteApiProductSubscriptionAttributeError Current API_PRODUCT_SUBSCRIPTION_ID($apiProductSubscriptionId)"), callContext)
      }
    }

    def deleteApiProductAttributesByBankIdAndCode(bankId: String, apiProductCode: String, callContext: Option[CallContext]): OBPReturnType[Boolean] = {
      Future(DoobieApiProductAttributesProvider.deleteApiProductAttributesByBankIdAndCode(bankId, apiProductCode)) map {
        i => (unboxFullOrFail(i, callContext, s"$DeleteApiProductAttributeError Current BANK_ID($bankId) API_PRODUCT_CODE($apiProductCode)"), callContext)
      }
    }

    def createApiCollectionEndpoint(
      apiCollectionId: String,
      operationId: String,
      callContext: Option[CallContext]
    ) : OBPReturnType[ApiCollectionEndpointTrait] = {
      Future(DoobieApiCollectionEndpointsProvider.createApiCollectionEndpoint(
        apiCollectionId: String,
        operationId: String
      )) map {
        i => (unboxFullOrFail(i, callContext, CreateApiCollectionEndpointError), callContext)
      }
    }

    def getApiCollectionEndpointById(apiCollectionEndpointId : String, callContext: Option[CallContext]) : OBPReturnType[ApiCollectionEndpointTrait] = {
      Future(DoobieApiCollectionEndpointsProvider.getApiCollectionEndpointById(apiCollectionEndpointId)) map {
        i => (unboxFullOrFail(i, callContext, s"$ApiCollectionEndpointNotFound Please specify a valid value for API_COLLECTION_ENDPOINT_ID. " +
          s"Current API_COLLECTION_ENDPOINT_ID($apiCollectionEndpointId) "), callContext)
      }
    }

    def getApiCollectionEndpointByApiCollectionIdAndOperationId(apiCollectionId:String, operationId : String, callContext: Option[CallContext]) : OBPReturnType[ApiCollectionEndpointTrait] = {
      Future(DoobieApiCollectionEndpointsProvider.getApiCollectionEndpointByApiCollectionIdAndOperationId(apiCollectionId, operationId)) map {
        i => (unboxFullOrFail(i, callContext, s"$ApiCollectionEndpointNotFound Current API_COLLECTION_ID($apiCollectionId) and OPERATION_ID($operationId) "), callContext)
      }
    }

    def getApiCollectionEndpoints(apiCollectionId : String, callContext: Option[CallContext]) : OBPReturnType[List[ApiCollectionEndpointTrait]] = {
      Future(DoobieApiCollectionEndpointsProvider.getApiCollectionEndpoints(apiCollectionId), callContext)
    }

    def deleteApiCollectionEndpointById(apiCollectionEndpointById : String, callContext: Option[CallContext]) : OBPReturnType[Boolean] = {
      Future(DoobieApiCollectionEndpointsProvider.deleteApiCollectionEndpointById(apiCollectionEndpointById)) map {
        i => (unboxFullOrFail(i, callContext, s"$DeleteApiCollectionEndpointError Current API_COLLECTION_ENDPOINT_ID($apiCollectionEndpointById) "), callContext)
      }
    }

    // Featured API Collections functions
    def createFeaturedApiCollection(
      apiCollectionId: String,
      sortOrder: Int,
      callContext: Option[CallContext]
    ): OBPReturnType[FeaturedApiCollectionTrait] = {
      Future(DoobieFeaturedApiCollectionsProvider.createFeaturedApiCollection(apiCollectionId, sortOrder)) map {
        i => (unboxFullOrFail(i, callContext, CreateFeaturedApiCollectionError), callContext)
      }
    }

    def getFeaturedApiCollectionByApiCollectionId(
      apiCollectionId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[FeaturedApiCollectionTrait] = {
      Future(DoobieFeaturedApiCollectionsProvider.getFeaturedApiCollectionByApiCollectionId(apiCollectionId)) map {
        i => (unboxFullOrFail(i, callContext, s"$FeaturedApiCollectionNotFound Current API_COLLECTION_ID($apiCollectionId)"), callContext)
      }
    }

    def getAllFeaturedApiCollectionsAdmin(callContext: Option[CallContext]): OBPReturnType[List[FeaturedApiCollectionTrait]] = {
      Future(DoobieFeaturedApiCollectionsProvider.getAllFeaturedApiCollections(), callContext)
    }

    def updateFeaturedApiCollection(
      apiCollectionId: String,
      sortOrder: Int,
      callContext: Option[CallContext]
    ): OBPReturnType[FeaturedApiCollectionTrait] = {
      Future {
        val featured = DoobieFeaturedApiCollectionsProvider.getFeaturedApiCollectionByApiCollectionId(apiCollectionId)
        featured.flatMap { f =>
          DoobieFeaturedApiCollectionsProvider.updateFeaturedApiCollection(f.featuredApiCollectionId, sortOrder)
        }
      } map {
        i => (unboxFullOrFail(i, callContext, s"$UpdateFeaturedApiCollectionError Current API_COLLECTION_ID($apiCollectionId)"), callContext)
      }
    }

    def deleteFeaturedApiCollectionByApiCollectionId(
      apiCollectionId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[Boolean] = {
      Future(DoobieFeaturedApiCollectionsProvider.deleteFeaturedApiCollectionByApiCollectionId(apiCollectionId)) map {
        i => (unboxFullOrFail(i, callContext, s"$DeleteFeaturedApiCollectionError Current API_COLLECTION_ID($apiCollectionId)"), callContext)
      }
    }

    def checkFeaturedApiCollectionDoesNotExist(
      apiCollectionId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[Boolean] = {
      Future {
        val existing = DoobieFeaturedApiCollectionsProvider.getFeaturedApiCollectionByApiCollectionId(apiCollectionId)
        existing match {
          case net.liftweb.common.Full(_) =>
            throw new RuntimeException(FeaturedApiCollectionAlreadyExists)
          case _ =>
            (true, callContext)
        }
      }
    }

    def createJsonSchemaValidation(validation: JsonValidation, callContext: Option[CallContext]): OBPReturnType[JsonValidation] =
      Future {
        val newValidation = JsonSchemaValidationProvider.validationProvider.vend.create(validation)
        val errorMsg = s"$UnknownError Can not create JSON Schema Validation in the backend. "
        (unboxFullOrFail(newValidation, callContext, errorMsg, 400), callContext)
      }

    def updateJsonSchemaValidation(operationId: String, jsonschema: String, callContext: Option[CallContext]): OBPReturnType[JsonValidation] =
      Future {
        val updatedValidation = JsonSchemaValidationProvider.validationProvider.vend.update(JsonValidation(operationId, jsonschema))
        val errorMsg = s"$UnknownError Can not update JSON Schema Validation in the backend. "
        (unboxFullOrFail(updatedValidation, callContext, errorMsg, 400), callContext)
      }

    def getJsonSchemaValidations(callContext: Option[CallContext]): OBPReturnType[List[JsonValidation]] =
      Future {
        val validations: List[JsonValidation] = JsonSchemaValidationProvider.validationProvider.vend.getAll()
        validations -> callContext
      }

    def getJsonSchemaValidationByOperationId(operationId: String, callContext: Option[CallContext]): OBPReturnType[JsonValidation] =
      Future {
        val validation = JsonSchemaValidationProvider.validationProvider.vend.getByOperationId(operationId)
        (unboxFullOrFail(validation, callContext, JsonSchemaValidationNotFound, 400), callContext)
      }

    def deleteJsonSchemaValidation(operationId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Future {
        val result = JsonSchemaValidationProvider.validationProvider.vend.deleteByOperationId(operationId)
        (unboxFullOrFail(result, callContext, ValidationDeleteError, 400), callContext)
      }

    def isJsonSchemaValidationExists(operationId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Future {
        val result = JsonSchemaValidationProvider.validationProvider.vend.getByOperationId(operationId)
        (result.isDefined, callContext)
      }

    // authTypeValidation related functions
    def createAuthenticationTypeValidation(AuthTypeValidation: JsonAuthTypeValidation, callContext: Option[CallContext]): OBPReturnType[JsonAuthTypeValidation] =
      Future {
        val newAuthTypeValidation = AuthenticationTypeValidationProvider.validationProvider.vend.create(AuthTypeValidation)
        val errorMsg = s"$UnknownError Can not create Authentication Type Validation in the backend. "
        (unboxFullOrFail(newAuthTypeValidation, callContext, errorMsg, 400), callContext)
      }

    def updateAuthenticationTypeValidation(operationId: String, authTypes: List[AuthenticationType], callContext: Option[CallContext]): OBPReturnType[JsonAuthTypeValidation] =
      Future {
        val updatedAuthTypeValidation = AuthenticationTypeValidationProvider.validationProvider.vend.update(JsonAuthTypeValidation(operationId, authTypes))
        val errorMsg = s"$UnknownError Can not update Authentication Type Validation in the backend. "
        (unboxFullOrFail(updatedAuthTypeValidation, callContext, errorMsg, 400), callContext)
      }

    def getAuthenticationTypeValidations(callContext: Option[CallContext]): OBPReturnType[List[JsonAuthTypeValidation]] =
      Future {
        val AuthTypeValidations: List[JsonAuthTypeValidation] = AuthenticationTypeValidationProvider.validationProvider.vend.getAll()
        AuthTypeValidations -> callContext
      }

    def getAuthenticationTypeValidationByOperationId(operationId: String, callContext: Option[CallContext]): OBPReturnType[JsonAuthTypeValidation] =
      Future {
        val AuthTypeValidation = AuthenticationTypeValidationProvider.validationProvider.vend.getByOperationId(operationId)
        (unboxFullOrFail(AuthTypeValidation, callContext, AuthenticationTypeValidationNotFound, 400), callContext)
      }

    def deleteAuthenticationTypeValidation(operationId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Future {
        val result = AuthenticationTypeValidationProvider.validationProvider.vend.deleteByOperationId(operationId)
        (unboxFullOrFail(result, callContext, AuthenticationTypeValidationDeleteError, 400), callContext)
      }

    def isAuthenticationTypeValidationExists(operationId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Future {
        val result = AuthenticationTypeValidationProvider.validationProvider.vend.getByOperationId(operationId)
        (result.isDefined, callContext)
      }


    def createJsonConnectorMethod(connectorMethod: JsonConnectorMethod, callContext: Option[CallContext]): OBPReturnType[JsonConnectorMethod] =
      Future {
        // provenance is taken from the authenticated CallContext user, never from the request body
        val createdByUserId = callContext.flatMap(_.user).map(_.userId)
        val newInternalConnector = ConnectorMethodProvider.provider.vend.create(connectorMethod, createdByUserId)
        val errorMsg = s"$UnknownError Can not create Connector Method in the backend. "
        (unboxFullOrFail(newInternalConnector, callContext, errorMsg, 400), callContext)
      }

    def updateJsonConnectorMethod(connectorMethodId: String, connectorMethodBody: String, programmingLang: String, callContext: Option[CallContext]): OBPReturnType[JsonConnectorMethod] =
      Future {
        val updatedByUserId = callContext.flatMap(_.user).map(_.userId)
        val updatedConnectorMethod = ConnectorMethodProvider.provider.vend.update(connectorMethodId, connectorMethodBody, programmingLang, updatedByUserId)
        val errorMsg = s"$UnknownError Can not update Connector Method in the backend. "
        (unboxFullOrFail(updatedConnectorMethod, callContext, errorMsg, 400), callContext)
      }

    def connectorMethodExists(connectorMethodId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Future {
        val result =  ConnectorMethodProvider.provider.vend.getById(connectorMethodId)
        (result.isDefined, callContext)
      }

    def connectorMethodNameExists(connectorMethodName: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Future {
        val result =  ConnectorMethodProvider.provider.vend.getByMethodNameWithoutCache(connectorMethodName)
        (result.isDefined, callContext)
      }
    
    def getJsonConnectorMethods(callContext: Option[CallContext]): OBPReturnType[List[JsonConnectorMethod]] =
      Future {
        val connectorMethods: List[JsonConnectorMethod] = ConnectorMethodProvider.provider.vend.getAll()
        connectorMethods -> callContext
      }

    def getJsonConnectorMethodById(connectorMethodId: String, callContext: Option[CallContext]): OBPReturnType[JsonConnectorMethod] =
      Future {
        val connectorMethod = ConnectorMethodProvider.provider.vend.getById(connectorMethodId)
        (unboxFullOrFail(connectorMethod, callContext, s"$ConnectorMethodNotFound Current CONNECTOR_METHOD_ID(${connectorMethodId})", 400), callContext)
      }

    def isJsonDynamicResourceDocExists(bankId: Option[String], requestVerb : String, requestUrl : String,  callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Future {
        val result = DynamicResourceDocProvider.provider.vend.getByVerbAndUrl(bankId, requestVerb, requestUrl)
        (result.isDefined, callContext)
      }

    def createJsonDynamicResourceDoc(bankId: Option[String], dynamicResourceDoc: JsonDynamicResourceDoc, callContext: Option[CallContext]): OBPReturnType[JsonDynamicResourceDoc] =
      Future {
        // provenance is taken from the authenticated CallContext user, never from the request body
        val createdByUserId = callContext.flatMap(_.user).map(_.userId)
        val newInternalConnector = DynamicResourceDocProvider.provider.vend.create(bankId, dynamicResourceDoc, createdByUserId)
        if (newInternalConnector.isDefined) invalidateDynamicResourceDocCaches()
        val errorMsg = s"$UnknownError Can not create Dynamic Resource Doc in the backend. "
        (unboxFullOrFail(newInternalConnector, callContext, errorMsg, 400), callContext)
      }

    def updateJsonDynamicResourceDoc(bankId: Option[String], entity: JsonDynamicResourceDoc, callContext: Option[CallContext]): OBPReturnType[JsonDynamicResourceDoc] =
      Future {
        val updatedByUserId = callContext.flatMap(_.user).map(_.userId)
        val updatedConnectorMethod = DynamicResourceDocProvider.provider.vend.update(bankId, entity, updatedByUserId)
        if (updatedConnectorMethod.isDefined) invalidateDynamicResourceDocCaches()
        val errorMsg = s"$UnknownError Can not update Dynamic Resource Doc in the backend. "
        (unboxFullOrFail(updatedConnectorMethod, callContext, errorMsg, 400), callContext)
      }

    def isJsonDynamicResourceDocExists(bankId: Option[String], dynamicResourceDocId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Future {
        val result =  DynamicResourceDocProvider.provider.vend.getById(bankId, dynamicResourceDocId)
        (result.isDefined, callContext)
      }

    def getJsonDynamicResourceDocs(bankId: Option[String], callContext: Option[CallContext]): OBPReturnType[List[JsonDynamicResourceDoc]] =
      Future {
        val dynamicResourceDocs: List[JsonDynamicResourceDoc] = DynamicResourceDocProvider.provider.vend.getAll(bankId)
        dynamicResourceDocs -> callContext
      }

    def getJsonDynamicResourceDocById(bankId: Option[String], dynamicResourceDocId: String, callContext: Option[CallContext]): OBPReturnType[JsonDynamicResourceDoc] =
      Future {
        val dynamicResourceDoc = DynamicResourceDocProvider.provider.vend.getById(bankId, dynamicResourceDocId)
        (unboxFullOrFail(dynamicResourceDoc, callContext, s"$DynamicResourceDocNotFound Current DYNAMIC_RESOURCE_DOC_ID(${dynamicResourceDocId})", 400), callContext)
      }

    def deleteJsonDynamicResourceDocById(bankId: Option[String], dynamicResourceDocId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Future {
        val dynamicResourceDoc = DynamicResourceDocProvider.provider.vend.deleteById(bankId, dynamicResourceDocId)
        if (dynamicResourceDoc == Full(true)) invalidateDynamicResourceDocCaches()
        (unboxFullOrFail(dynamicResourceDoc, callContext, s"$DynamicResourceDocDeleteError Current DYNAMIC_RESOURCE_DOC_ID(${dynamicResourceDocId})", 400), callContext)
      }

    def createJsonDynamicMessageDoc(bankId: Option[String], dynamicMessageDoc: JsonDynamicMessageDoc, callContext: Option[CallContext]): OBPReturnType[JsonDynamicMessageDoc] =
      Future {
        // provenance is taken from the authenticated CallContext user, never from the request body
        val createdByUserId = callContext.flatMap(_.user).map(_.userId)
        val newInternalConnector = DynamicMessageDocProvider.provider.vend.create(bankId, dynamicMessageDoc, createdByUserId)
        val errorMsg = s"$UnknownError Can not create Dynamic Message Doc in the backend. "
        (unboxFullOrFail(newInternalConnector, callContext, errorMsg, 400), callContext)
      }

    def updateJsonDynamicMessageDoc(bankId: Option[String], entity: JsonDynamicMessageDoc, callContext: Option[CallContext]): OBPReturnType[JsonDynamicMessageDoc] =
      Future {
        val updatedByUserId = callContext.flatMap(_.user).map(_.userId)
        val updatedConnectorMethod = DynamicMessageDocProvider.provider.vend.update(bankId, entity, updatedByUserId)
        val errorMsg = s"$UnknownError Can not update Dynamic Message Doc  in the backend. "
        (unboxFullOrFail(updatedConnectorMethod, callContext, errorMsg, 400), callContext)
      }

    def isJsonDynamicMessageDocExists(bankId: Option[String], process: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Future {
        val result =  DynamicMessageDocProvider.provider.vend.getByProcess(bankId, process)
        (result.isDefined, callContext)
      }

    def getJsonDynamicMessageDocs(bankId: Option[String], callContext: Option[CallContext]): OBPReturnType[List[JsonDynamicMessageDoc]] =
      Future {
        val dynamicMessageDocs: List[JsonDynamicMessageDoc] = DynamicMessageDocProvider.provider.vend.getAll(bankId)
        dynamicMessageDocs -> callContext
      }

    def getJsonDynamicMessageDocById(bankId: Option[String], dynamicMessageDocId: String, callContext: Option[CallContext]): OBPReturnType[JsonDynamicMessageDoc] =
      Future {
        val dynamicMessageDoc = DynamicMessageDocProvider.provider.vend.getById(bankId, dynamicMessageDocId)
        (unboxFullOrFail(dynamicMessageDoc, callContext, s"$DynamicMessageDocNotFound Current DYNAMIC_RESOURCE_DOC_ID(${dynamicMessageDocId})", 400), callContext)
      }

    def deleteJsonDynamicMessageDocById(bankId: Option[String], dynamicMessageDocId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Future {
        val dynamicMessageDoc = DynamicMessageDocProvider.provider.vend.deleteById(bankId, dynamicMessageDocId)
        (unboxFullOrFail(dynamicMessageDoc, callContext, s"$DynamicMessageDocDeleteError", 400), callContext)
      }

    def validateUserAuthContextUpdateRequest(bankId: String, userId: String, key: String, value: String, scaMethod: String, callContext: Option[CallContext]): OBPReturnType[UserAuthContextUpdate] = {
      validateBankId(bankId, callContext)

      Connector.connector.vend.validateUserAuthContextUpdateRequest(bankId, userId, key, value, scaMethod, callContext) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    def checkAnswer(authContextUpdateId: String, challenge: String, callContext: Option[CallContext]):  OBPReturnType[UserAuthContextUpdate] = {
      Connector.connector.vend.checkAnswer(authContextUpdateId: String, challenge: String, callContext: Option[CallContext]) map {
        i => (connectorEmptyResponse(i._1, callContext), i._2)
      }
    }

    /**
     * This checks that a User Auth Context Update may be requested at the bank bankId. A request emails a challenge
     * to a Customer of that bank, so it must come from an App the bank has granted the Scope
     * CanCreateUserAuthContextUpdate, or from a User it has granted the Role CanCreateUserAuthContextUpdate, in
     * both cases at that bank. Either is enough. The check applies whatever the instance's scope settings are.
     */
    def checkCanRequestUserAuthContextUpdate(bankId: BankId, user: User, callContext: Option[CallContext]): Future[Box[Unit]] = {
      val role = ApiRole.canCreateUserAuthContextUpdate
      Helper.booleanToFuture(
        s"$ConsumerHasMissingRoles $role at bank ${bankId.value}, and the User does not have the Role $role there either.",
        failCode = 403, cc = callContext) {
        APIUtil.hasScope(bankId.value, APIUtil.getConsumerPrimaryKey(callContext), role) ||
          APIUtil.hasEntitlement(bankId.value, user.userId, role)
      }
    }

    /**
     * This answers the challenge of a User Auth Context Update on behalf of the User who requested it, and is
     * shared by the v3.1.0 and v5.0.0 answer endpoints.
     *
     * The update must belong to the answering User and have been requested at the bank bankId. Otherwise any
     * logged-in User could answer, or simply use up, the challenge of someone else's update, and a User who
     * answered correctly for a CUSTOMER_NUMBER at one bank could be linked to the Customer with the same number at
     * another bank. An update of another User or another bank is reported exactly like one that does not exist,
     * and is checked before the answer, so its challenge is not used up. Only an ACCEPTED answer (the right one-time password) has any effect: it creates the User Auth
     * Context and, for the key CUSTOMER_NUMBER, links the User to the Customer with that number at the bank. A
     * REJECTED answer changes nothing, so a wrong answer can never link a User to someone else's Customer.
     */
    def answerUserAuthContextUpdateChallenge(
      bankId: BankId,
      authContextUpdateId: String,
      answer: String,
      answeringUser: User,
      callContext: Option[CallContext]
    ): OBPReturnType[UserAuthContextUpdate] = {
      for {
        _ <- Helper.booleanToFuture(UserAuthContextUpdateNotFound, cc = callContext) {
          UserAuthContextUpdateProvider.userAuthContextUpdateProvider.vend
            .getUserAuthContextUpdateOfUserAtBank(authContextUpdateId, answeringUser.userId, bankId.value).isDefined
        }
        (userAuthContextUpdate, callContext) <- checkAnswer(authContextUpdateId, answer, callContext)
        callContext <- if (userAuthContextUpdate.status == UserAuthContextUpdateStatus.ACCEPTED.toString) {
          val key = userAuthContextUpdate.key.trim
          val value = userAuthContextUpdate.value.trim
          for {
            (_, callContext) <- createUserAuthContext(answeringUser, key, value, callContext)
            callContext <- key match {
              case "CUSTOMER_NUMBER" => getOCreateUserCustomerLink(bankId, value, answeringUser.userId, callContext).map(_._2)
              case _ => Future.successful(callContext)
            }
          } yield callContext
        } else Future.successful(callContext)
      } yield (userAuthContextUpdate, callContext)
    }

    def sendCustomerNotification(
      scaMethod: StrongCustomerAuthentication,
      recipient: String,
      subject: Option[String], //Only for EMAIL, SMS do not need it, so here it is Option
      message: String,
      callContext: Option[CallContext]
    ):  OBPReturnType[String] = {
      Connector.connector.vend.sendCustomerNotification(
        scaMethod: StrongCustomerAuthentication,
        recipient: String,
        subject: Option[String], //Only for EMAIL, SMS do not need it, so here it is Option
        message: String,
        callContext: Option[CallContext]
      ) map {
        i =>
          (unboxFullOrFail(
            i._1,
            callContext,
            s"$InvalidConnectorResponse sendCustomerNotification does not return proper response from backend"),
            i._2)
      }
    }
    
    def createCustomerAccountLink(customerId: String, bankId: String, accountId: String, relationshipType: String, callContext: Option[CallContext]): OBPReturnType[CustomerAccountLinkTrait] =
      Connector.connector.vend.createCustomerAccountLink(customerId: String, bankId, accountId: String, relationshipType: String, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, CreateCustomerAccountLinkError), i._2)
      }
    
    def createAgentAccountLink(agentId: String, bankId: String, accountId: String, callContext: Option[CallContext]): OBPReturnType[AgentAccountLinkTrait] =
      Connector.connector.vend.createAgentAccountLink(agentId: String, bankId, accountId: String, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, CreateAgentAccountLinkError), i._2)
      }
    
    def getCustomerAccountLinksByCustomerId(customerId: String, callContext: Option[CallContext]): OBPReturnType[List[CustomerAccountLinkTrait]] =
      Connector.connector.vend.getCustomerAccountLinksByCustomerId(customerId: String, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, GetCustomerAccountLinksError), i._2)
      }
    
    def getAgentAccountLinksByAgentId(agentId: String, callContext: Option[CallContext]): OBPReturnType[List[CustomerAccountLinkTrait]] =
      Connector.connector.vend.getAgentAccountLinksByAgentId(agentId: String, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, GetAgentAccountLinksError), i._2)
      }
    
    def getCustomerAccountLinksByBankIdAccountId(bankId: String, accountId: String, callContext: Option[CallContext]): OBPReturnType[List[CustomerAccountLinkTrait]] =
      Connector.connector.vend.getCustomerAccountLinksByBankIdAccountId(bankId, accountId: String, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, GetCustomerAccountLinksError), i._2)
      }
    
    def getCustomerAccountLinkById(customerAccountLinkId: String, callContext: Option[CallContext]): OBPReturnType[CustomerAccountLinkTrait] =
      Connector.connector.vend.getCustomerAccountLinkById(customerAccountLinkId: String, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, CustomerAccountLinkNotFoundById), i._2)
      }
    
    def deleteCustomerAccountLinkById(customerAccountLinkId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Connector.connector.vend.deleteCustomerAccountLinkById(customerAccountLinkId: String, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, DeleteCustomerAccountLinkError), i._2)
      }
    
    def updateCustomerAccountLinkById(customerAccountLinkId: String, relationshipType: String, callContext: Option[CallContext]): OBPReturnType[CustomerAccountLinkTrait] =
      Connector.connector.vend.updateCustomerAccountLinkById(customerAccountLinkId: String, relationshipType: String, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, UpdateCustomerAccountLinkError), i._2)
      }
    
    def createCustomerLink(bankId: String, customerId: String, otherBankId: String, otherCustomerId: String, relationshipTo: String, callContext: Option[CallContext]): OBPReturnType[code.customerlinks.CustomerLinkTrait] =
      Connector.connector.vend.createCustomerLink(bankId, customerId, otherBankId, otherCustomerId, relationshipTo, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, CreateCustomerLinkError), i._2)
      }

    def getCustomerLinkById(customerLinkId: String, callContext: Option[CallContext]): OBPReturnType[code.customerlinks.CustomerLinkTrait] =
      Connector.connector.vend.getCustomerLinkById(customerLinkId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, CustomerLinkNotFound), i._2)
      }

    def getCustomerLinksByBankId(bankId: String, callContext: Option[CallContext]): OBPReturnType[List[code.customerlinks.CustomerLinkTrait]] =
      Connector.connector.vend.getCustomerLinksByBankId(bankId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, CustomerLinkNotFound), i._2)
      }

    def getCustomerLinksByCustomerId(customerId: String, callContext: Option[CallContext]): OBPReturnType[List[code.customerlinks.CustomerLinkTrait]] =
      Connector.connector.vend.getCustomerLinksByCustomerId(customerId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, CustomerLinkNotFound), i._2)
      }

    def updateCustomerLinkById(customerLinkId: String, relationshipTo: String, callContext: Option[CallContext]): OBPReturnType[code.customerlinks.CustomerLinkTrait] =
      Connector.connector.vend.updateCustomerLinkById(customerLinkId, relationshipTo, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, UpdateCustomerLinkError), i._2)
      }

    def deleteCustomerLinkById(customerLinkId: String, callContext: Option[CallContext]): OBPReturnType[Boolean] =
      Connector.connector.vend.deleteCustomerLinkById(customerLinkId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, CustomerLinkNotFound), i._2)
      }

    def getConsentImplicitSCA(user: User, callContext: Option[CallContext]): OBPReturnType[ConsentImplicitSCAT] =
      Connector.connector.vend.getConsentImplicitSCA(user: User, callContext: Option[CallContext]) map {
        i => (unboxFullOrFail(i._1, callContext, GetConsentImplicitSCAError), i._2)
      }
    
    def getAtmsByBankId(bankId: BankId, offset: Box[String], limit: Box[String],  callContext: Option[CallContext]): OBPReturnType[List[AtmT]] =
      Connector.connector.vend.getAtms(bankId, callContext) map {
        case Empty =>
          fullBoxOrException(Empty ?~! atmsNotFound)
        case Full((List(), callContext)) =>
          Full(List())
        case Full((list, _)) => Full(list)
        case Failure(msg, _, _) => fullBoxOrException(Empty ?~! msg)
        case ParamFailure(msg, _, _, _) => fullBoxOrException(Empty ?~! msg)
      } map {
        unboxFull(_)
      } map {
        atm =>
          // Before we slice we need to sort in order to keep consistent results
          (atm.sortWith(_.atmId.value < _.atmId.value)
            // Slice the result in next way: from=offset and until=offset + limit
            .slice(offset.getOrElse("0").toInt, offset.getOrElse("0").toInt + limit.getOrElse("100").toInt)
            , callContext)
      }

    def createOrUpdateCounterpartyLimit(
      bankId: String,
      accountId: String,
      viewId: String,
      counterpartyId: String,
      currency: String,
      maxSingleAmount: BigDecimal,
      maxMonthlyAmount: BigDecimal,
      maxNumberOfMonthlyTransactions: Int,
      maxYearlyAmount: BigDecimal,
      maxNumberOfYearlyTransactions: Int,
      maxTotalAmount: BigDecimal,
      maxNumberOfTransactions: Int,
      callContext: Option[CallContext]
    ): OBPReturnType[CounterpartyLimitTrait] =
      Connector.connector.vend.createOrUpdateCounterpartyLimit(
        bankId: String,
        accountId: String,
        viewId: String,
        counterpartyId: String,
        currency: String,
        maxSingleAmount: BigDecimal,
        maxMonthlyAmount: BigDecimal,
        maxNumberOfMonthlyTransactions: Int,
        maxYearlyAmount: BigDecimal,
        maxNumberOfYearlyTransactions: Int,
        maxTotalAmount: BigDecimal,
        maxNumberOfTransactions: Int,
        callContext: Option[CallContext]
    ) map {
      i => (unboxFullOrFail(i._1, callContext, CreateCounterpartyLimitError), i._2)
    }

    def getCounterpartyLimit(
      bankId: String,
      accountId: String,
      viewId: String,
      counterpartyId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[CounterpartyLimitTrait] =
      Connector.connector.vend.getCounterpartyLimit(
        bankId: String,
        accountId: String,
        viewId: String,
        counterpartyId: String,
        callContext: Option[CallContext]
    ) map {
      i => (unboxFullOrFail(i._1, callContext, s"$GetCounterpartyLimitError Current BANK_ID($bankId), " +
        s"ACCOUNT_ID($accountId), VIEW_ID($viewId),COUNTERPARTY_ID($counterpartyId)"), i._2)
    }

    def getCountOfTransactionsFromAccountToCounterparty(
      fromBankId: BankId, 
      fromAccountId: AccountId, 
      counterpartyId: CounterpartyId, 
      fromDate: Date, 
      toDate: Date, 
      callContext: Option[CallContext]
    ): OBPReturnType[Int] =
      Connector.connector.vend.getCountOfTransactionsFromAccountToCounterparty(
        fromBankId: BankId,
        fromAccountId: AccountId,
        counterpartyId: CounterpartyId,
        fromDate: Date,
        toDate: Date,
        callContext: Option[CallContext]
      ) map {
        i =>
          (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse ${nameOf(getCountOfTransactionsFromAccountToCounterparty _)}"), i._2)
      }

    def getSumOfTransactionsFromAccountToCounterparty(
      fromBankId: BankId, 
      fromAccountId: AccountId, 
      counterpartyId: CounterpartyId, 
      fromDate: Date, 
      toDate:Date, 
      callContext: Option[CallContext]
    ):OBPReturnType[AmountOfMoney] =
      Connector.connector.vend.getSumOfTransactionsFromAccountToCounterparty(
        fromBankId: BankId,
        fromAccountId: AccountId, 
        counterpartyId: CounterpartyId, 
        fromDate: Date,
        toDate:Date, 
        callContext: Option[CallContext]
      ) map {
        i =>
          (unboxFullOrFail(i._1, callContext, s"$InvalidConnectorResponse ${nameOf(getCountOfTransactionsFromAccountToCounterparty _)}"), i._2)
      }
    
    def deleteCounterpartyLimit(
      bankId: String,
      accountId: String,
      viewId: String,
      counterpartyId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[Boolean] =
      Connector.connector.vend.deleteCounterpartyLimit(
        bankId: String,
        accountId: String,
        viewId: String,
        counterpartyId: String,
        callContext: Option[CallContext]
    ) map {
      i => (unboxFullOrFail(i._1, callContext, s"$DeleteCounterpartyLimitError"), i._2)
    }

    // Trading Methods
    def createTradingOffer(
      bankId: BankId,
      accountId: AccountId,
      offerType: String,
      assetCode: String,
      assetAmount: BigDecimal,
      priceCurrency: String,
      priceAmount: BigDecimal,
      settlementAccountId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.TradingOffer] = {
      Connector.connector.vend.createTradingOffer(
        bankId, accountId, offerType, assetCode, assetAmount,
        priceCurrency, priceAmount, settlementAccountId, callContext
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$OfferNotFound"), i._2)
      }
    }

    def getTradingOffer(
      offerId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.TradingOffer] = {
      Connector.connector.vend.getTradingOffer(offerId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$OfferNotFound"), i._2)
      }
    }

    def cancelTradingOffer(
      offerId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.TradingOffer] = {
      Connector.connector.vend.cancelTradingOffer(offerId, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$OfferNotFound"), i._2)
      }
    }

    def updateTradingOffer(
      offerId: String,
      priceAmount: Option[BigDecimal],
      expiryDatetime: Option[Date],
      minimumFill: Option[BigDecimal],
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.TradingOffer] = {
      Connector.connector.vend.updateTradingOffer(offerId, priceAmount, expiryDatetime, minimumFill, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$OfferNotFound"), i._2)
      }
    }

    def getTradingOffers(
      bankId: BankId,
      accountId: AccountId,
      status: Option[String],
      offerType: Option[String],
      callContext: Option[CallContext]
    ): OBPReturnType[List[com.openbankproject.commons.model.TradingOffer]] = {
      Connector.connector.vend.getTradingOffers(bankId, accountId, status, offerType, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$BankAccountNotFound"), i._2)
      }
    }

    // Market Methods
    def createMarketOrder(
      bankId: BankId,
      accountId: AccountId,
      side: String,
      price: BigDecimal,
      quantity: BigDecimal,
      settlementAccountId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.MarketOrder] = {
      Connector.connector.vend.createMarketOrder(
        bankId, accountId, side, price, quantity, settlementAccountId, callContext
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$OrderNotFound"), i._2)
      }
    }

    def getMarketOrder(
      bankId: BankId,
      accountId: AccountId,
      orderId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.MarketOrder] = {
      Connector.connector.vend.getMarketOrder(bankId, accountId, orderId, callContext) map {
        // 404: a missing order and another account's order look the same
        i => (unboxFullOrFail(i._1, callContext, s"$OrderNotFound", 404), i._2)
      }
    }

    def cancelMarketOrder(
      bankId: BankId,
      accountId: AccountId,
      orderId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.MarketOrder] = {
      Connector.connector.vend.cancelMarketOrder(bankId, accountId, orderId, callContext) map {
        // 404: a missing order and another account's order look the same
        i => (unboxFullOrFail(i._1, callContext, s"$OrderNotFound", 404), i._2)
      }
    }

    def createMarketMatch(
      bankId: BankId,
      accountId: AccountId,
      orderId: String,
      counterOrderId: String,
      amount: BigDecimal,
      price: BigDecimal,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.MarketMatch] = {
      Connector.connector.vend.createMarketMatch(
        bankId, accountId, orderId, counterOrderId, amount, price, callContext
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidMatchParameters"), i._2)
      }
    }

    def getMarketTrade(
      bankId: BankId,
      accountId: AccountId,
      tradeId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.MarketTrade] = {
      Connector.connector.vend.getMarketTrade(bankId, accountId, tradeId, callContext) map {
        // 404: a missing trade and another account's trade look the same
        i => (unboxFullOrFail(i._1, callContext, s"$TradeNotFound", 404), i._2)
      }
    }

    def requestSettlement(
      bankId: BankId,
      accountId: AccountId,
      tradeId: String,
      step: Option[String],
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.Settlement] = {
      Connector.connector.vend.requestSettlement(bankId, accountId, tradeId, step, callContext) map {
        i => (unboxFullOrFail(i._1, callContext, s"$SettlementFailed"), i._2)
      }
    }

    def notifyDeposit(
      bankId: BankId,
      accountId: AccountId,
      txHash: String,
      from: String,
      to: String,
      amount: BigDecimal,
      confirmations: Int,
      requiredConfirmations: Int,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.Deposit] = {
      Connector.connector.vend.notifyDeposit(
        bankId, accountId, txHash, from, to, amount, confirmations, requiredConfirmations, callContext
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidTradingAmount"), i._2)
      }
    }

    def requestWithdrawal(
      bankId: BankId,
      accountId: AccountId,
      settlementAccountId: String,
      amount: BigDecimal,
      address: String,
      requiredConfirmations: Int,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.Withdrawal] = {
      Connector.connector.vend.requestWithdrawal(
        bankId, accountId, settlementAccountId, amount, address, requiredConfirmations, callContext
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$WithdrawalFailed"), i._2)
      }
    }

    // TCC Payment Authorization NewStyle Wrappers
    def createPaymentAuth(
      bankId: BankId,
      accountId: AccountId,
      tradeId: String,
      buyerAccountId: String,
      sellerAccountId: String,
      amountFiat: BigDecimal,
      currency: String,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.PaymentAuth] = {
      Connector.connector.vend.createPaymentAuth(
        bankId, accountId, tradeId, buyerAccountId, sellerAccountId, amountFiat, currency, callContext
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$CreatePaymentAuthError"), i._2)
      }
    }

    def capturePaymentAuth(
      bankId: BankId,
      accountId: AccountId,
      authId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.PaymentAuth] = {
      Connector.connector.vend.capturePaymentAuth(
        bankId, accountId, authId, callContext
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidPaymentAuthState"), i._2)
      }
    }

    def releasePaymentAuth(
      bankId: BankId,
      accountId: AccountId,
      authId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.PaymentAuth] = {
      Connector.connector.vend.releasePaymentAuth(
        bankId, accountId, authId, callContext
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$InvalidPaymentAuthState"), i._2)
      }
    }

    def getPaymentAuth(
      bankId: BankId,
      accountId: AccountId,
      authId: String,
      callContext: Option[CallContext]
    ): OBPReturnType[com.openbankproject.commons.model.PaymentAuth] = {
      Connector.connector.vend.getPaymentAuth(
        bankId, accountId, authId, callContext
      ) map {
        i => (unboxFullOrFail(i._1, callContext, s"$PaymentAuthNotFound"), i._2)
      }
    }
  }

}

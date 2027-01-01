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

package code.api.v7_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import cats.data.{Kleisli, OptionT}
import cats.effect._
import code.api.Constant
import code.api.Constant._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON._
import code.api.util.APIUtil.{Http4sRoute, EmptyBody, _}
import code.api.util.{APIUtil, ApiRole, CallContext, CustomJsonFormats, Glossary, NewStyle}
import code.api.util.ApiRole.{canAttachOpenCorridorPromise, canConfigureAmqpBankBroker, canGetMessageOutbox, canRetryMessageOutbox, canSettleOpenCorridor, canCreateAccount, canCreateEntitlementAtAnyBank, canCreateEntitlementAtOneBank, canCreateMetricsArchiveRun, canCreateGlossaryItem, canCreateRoutingScheme, canCreateTestEmail, canCreateUtilityVendResult, canDeleteAccountNotificationWebhookAtOneBank, canDeleteEntitlementAtAnyBank, canDeleteGlossaryItem, canDeleteRoutingScheme, canDeleteSchedulerJobLock, canDeleteSystemAccountNotificationWebhook, canGetAccountAccessTrace, canGetAccountDirectoryAtOneBank, canGetAnyUser, canGetCacheConfig, canGetCacheInfo, canGetCacheNamespaces, canGetConfig, canGetConnectorHealth, canGetCustomersAtOneBank, canGetDatabasePoolInfo, canGetMetricsDiagnostics, canGetMigrations, canGetSchedulerJobLocks, canReadMetrics, canUpdateBankSupportedRoutingScheme, canUpdateGlossaryItem, canUpdateRoutingScheme, canUpdateSystemView}
import code.api.util.CommonsEmailWrapper
import code.model.dataAccess.{AuthUser, BankAccountCreation, MappedBank, ResourceUser, SelfServiceBank}
import code.consent.Consents
import code.accountcreation.AccountCreations
import code.api.util.ApiTag._
import code.api.util.ErrorMessages._
import code.api.util.http4s.{ErrorResponseConverter, Http4sRequestAttributes, IdempotencyMiddleware, RequestScopeConnection, ResourceDocMiddleware, ResourceDocMatcher}
import code.api.util.http4s.Http4sRequestAttributes.{EndpointHelpers, RequestOps}
import code.api.util.newstyle.ViewNewStyle
import code.api.v1_4_0.JSONFactory1_4_0
import code.api.v2_0_0.AccountsHelper.accountTypeFilterText
import code.api.v2_0_0.{BasicViewJson, CreateEntitlementJSON, JSONFactory200}
import code.api.v4_0_0.JSONFactory400
import code.api.v6_0_0.{BasicAccountJsonV600, BasicAccountsJsonV600, BankJsonV600, BanksJsonV600, CacheConfigJsonV600, CacheInfoJsonV600, CacheNamespaceInfoJsonV600, CacheNamespaceJsonV600, CacheNamespacesJsonV600, ConnectorInfoJsonV600, ConnectorsJsonV600, DatabasePoolInfoJsonV600, FeaturesJsonV600, InMemoryCacheStatusJsonV600, JSONFactory600, RedisCacheStatusJsonV600, StoredProcedureConnectorHealthJsonV600, UserV600}
import code.api.v6_0_0.JSONFactory600.ViewJsonV600
import code.api.v7_0_0.JSONFactory700.{ApiProductSubscriptionAttributeJsonV700, ApiProductSubscriptionJsonV700, ApiProductSubscriptionsJsonV700, PostApiProductSubscriptionJsonV700, PutApiProductSubscriptionStatusJsonV700}
import code.apiproductsubscription.{ApiProductSubscriptionStatus, ApiProductSubscriptionTrait}
import code.api.cache.Redis
import code.bankconnectors.storedprocedure.StoredProcedureUtils
import code.migration.MigrationScriptLogProvider
import code.bankconnectors.{Connector => BankConnector}
import code.entitlement.Entitlement
import code.glossaryitem.DynamicGlossaryItems
import code.routingscheme.{RoutingSchemes, RoutingSchemeValidation}
import code.payeelookup.PayeeLookups
import code.utilitypayment.{UtilityCallbackDispatcher, UtilityPaymentCallbacks}
import code.bulkpayment.{BulkPaymentHandler, BulkPayments}
import code.transactionrequests.MappedTransactionRequestProvider
import com.openbankproject.commons.model.TransactionRequestCharge
import code.metadata.tags.Tags
import code.views.Views
import code.accountattribute.AccountAttributeX
import code.users.{Users => UserVend}
import com.openbankproject.commons.model.{AccountId, AccountRouting, AccountRoutingJsonV121, AmountOfMoneyJsonV121, Bank, BankId, BankIdAccountId, CoreAccount, CounterpartyId, CustomerId, ListResult, ProductCode, TransactionRequestType, User, ViewId}
import com.openbankproject.commons.model.enums.ChallengeType
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.util.{ApiVersion, ApiVersionStatus, ScannedApiVersion}
import code.loginattempts.LoginAttempt
import code.metrics.{APIMetrics, MappedMetric}
import code.users.UserAgreementProvider
import net.liftweb.common.{Box, Full}
import com.openbankproject.commons.util.JsonAliases.prettyRender
import org.json4s.{Extraction, Formats}
import org.http4s._
import org.http4s.dsl.io._
import org.typelevel.ci.CIString

import scala.jdk.CollectionConverters._
import scala.collection.mutable.ArrayBuffer
import scala.concurrent.Future
import scala.language.{higherKinds, implicitConversions}
import code.util.{BankNameGenerator, Helper}

object Http4s700 {

  type HttpF[A] = OptionT[IO, A]

  implicit val formats: Formats = CustomJsonFormats.formats
  implicit def convertAnyToJsonString(any: Any): String = prettyRender(Extraction.decompose(any))

  val implementedInApiVersion: ScannedApiVersion = ApiVersion.v7_0_0
  val versionStatus = ApiVersionStatus.BLEEDING_EDGE.toString
  val resourceDocs = ArrayBuffer[ResourceDoc]()

  /*
   * IMPORTANT: Endpoint Exclusion Pattern
   *
   * excludeEndpoints is used to filter out old endpoints when v7.0.0 has a DIFFERENT URL pattern.
   *
   * WHEN TO EXCLUDE:
   * - Old and new endpoints have DIFFERENT URLs (e.g., v4.0.0: /users/:username vs v7.0.0: /providers/:provider/users/:username)
   * - The old endpoint should not be accessible via v7.0.0 at all
   *
   * WHEN NOT TO EXCLUDE:
   * - Old and new endpoints have the SAME URL and HTTP method (e.g., GET /api/versions)
   * - In this case, collectResourceDocs() automatically deduplicates by (URL, method) and keeps newest version
   * - Excluding by function name would remove BOTH versions since they share the same name!
   *
   * Why? The routing works as follows:
   * 1. allResourceDocs = collectResourceDocs() deduplicates docs by (URL, method), keeps newest
   * 2. excludeEndpoints filters ResourceDocs by partialFunctionName (removes by name, not by version)
   * 3. The filtered docs determine which endpoints are available
   *
   * Pattern: Add nameOf(Implementations{version}.endpointName) :: with a comment explaining why
   *
   * An excluded endpoint is also not served at v7.0.0: the bridge to v6.0.0 does not pass on a request that one
   * of them would serve (see excludedRouteIndex), so it gets a 404.
   */
  lazy val excludeEndpoints: List[String] =
    // v7.0.0 has POST /my/accounts/account-routing-regex-query instead: it searches only the caller's own accounts
    nameOf(code.api.v4_0_0.Http4s400.Implementations4_0_0.getAccountsByAccountRoutingRegex) ::
    Nil

  /**
   * Aggregated resource docs from all API versions (v7.0.0 + v6.0.0 + v5.1.0 + ... + v1.3.0)
   *
   * This method implements the resource docs aggregation pattern for v7.0.0:
   * 1. Takes Http4sResourceDocAggregation.v600 (which already contains v6.0.0 + v5.1.0 + ... + v1.3.0)
   * 2. Adds v7.0.0's own resourceDocs
   * 3. Deduplicates by (requestUrl, requestVerb), keeping the newest version
   * 4. Filters out explicitly excluded old endpoints
   *
   * Note: We cannot extend OBPRestHelper (Lift framework) in Http4s700 (Http4s framework)
   * due to type incompatibilities. Instead, we implement the collectResourceDocs logic inline.
   *
   * The deduplication algorithm:
   * - Sort all docs by API version (descending: v7.0.0, v6.0.0, v5.1.0, ...)
   * - For each doc, check if (requestUrl, requestVerb) has been seen
   * - If not seen, add to result (this keeps the newest version)
   * - If seen, skip (this omits older versions of the same endpoint)
   *
   * Performance: Computed once and cached (lazy val) to avoid recomputation on every request.
   */
  lazy val allResourceDocs: ArrayBuffer[ResourceDoc] = {
    // Ensure Implementations7_0_0 is initialized so that resourceDocs is populated.
    // The Kleisli wrapper in wrappedRoutesV700Services defers Implementations7_0_0 init
    // to the first actual API request, which may not have happened yet when a resource-docs
    // request arrives first. Accessing the object here forces its body (resourceDocs += calls).
    val _init = Implementations7_0_0
    // v6.0.0's aggregated docs (v6.0.0 + v5.1.0 + ... + v1.2.1), sourced Lift-free.
    // Combine with v7.0.0's docs.
    val allDocs = code.api.util.http4s.Http4sResourceDocAggregation.v600 ++ resourceDocs

    // Deduplicate by (requestUrl, requestVerb), keeping newest version
    // Sort by API version (descending) so newer versions come first
    implicit val ordering = new Ordering[ScannedApiVersion] {
      override def compare(x: ScannedApiVersion, y: ScannedApiVersion): Int =
        y.toString().compareTo(x.toString())
    }

    val sortedDocs = allDocs.sortBy(_.implementedInApiVersion)

    val result = ArrayBuffer[ResourceDoc]()
    val urlAndMethods = scala.collection.mutable.Set[(String, String)]()

    for (doc <- sortedDocs) {
      val urlAndMethod = (doc.requestUrl, doc.requestVerb)
      if (!urlAndMethods.contains(urlAndMethod)) {
        urlAndMethods.add(urlAndMethod)
        result += doc
      }
    }

    // Filter out explicitly excluded old endpoints
    if (excludeEndpoints.isEmpty) {
      result
    } else {
      result.filterNot(it => it.partialFunctionName.matches(excludeEndpoints.mkString("|")))
    }
  }

  object Implementations7_0_0 extends code.util.Helper.MdcLoggable {

    // Common prefix: /obp/v7.0.0
    val prefixPath = Root / ApiPathZero.toString / implementedInApiVersion.toString

    // IMPORTANT: each `val endpoint` MUST be declared BEFORE its `resourceDocs +=` line.
    //
    // `allRoutes` sorts resourceDocs by URL segment count and reads `http4sPartialFunction`
    // from each entry. In a Scala object, vals are initialized in declaration order.
    // If `resourceDocs += ResourceDoc(..., http4sPartialFunction = Some(myEndpoint))` runs
    // before `val myEndpoint` is initialized, `Some(null)` is stored. The sort+fold then
    // produces a null-route chain that NPEs on every request — and because OptionT.orElse
    // only recovers from None (not failed IO), the NPE propagates up and kills the entire
    // http4s handler chain, including the bridge to v6.0.0.
    //
    // Convention: val → resourceDocs +=, never the other way around.

    // The granting Roles of a grant whose bank_id is in the body, naming the bank_id each bank Role
    // was checked at: "CanCreateScopeAtOneBank at bank_id SYS or CanCreateScopeAtAnyBank".
    private def grantingRolesAt(roles: List[ApiRole], bankId: String): String =
      roles.map(role => if (role.requiresBankId && bankId.nonEmpty) s"$role at bank_id $bankId" else role.toString)
        .mkString(" or ")

    // Route: GET /obp/v7.0.0/root
    val root: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "root" =>
        EndpointHelpers.executeFuture(req) {
          Future.successful(JSONFactory700.getApiInfoJSON(implementedInApiVersion, versionStatus))
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(root),
      "GET",
      "/root",
      "Get API Info (root)",
      s"""Returns information about:
        |
        |* API version
        |* Hosted by information
        |* Git Commit
        """,
      EmptyBody,
      apiInfoJSON,
      List(
        UnknownError
      ),
      apiTagApi :: Nil,
      http4sPartialFunction = Some(root)
    )

    // Note: GET /obp/v7.0.0/banks is intentionally NOT defined here.
    // The v7 implementation used the older v4.0.0 shape (BanksJson400: `id`, `short_name`),
    // which is behind v6.0.0's BanksJsonV600 (`bank_id`, `bank_code`). Rather than duplicate
    // (and drift from) the v6 shape, we let the request fall through to `v700ToV600Bridge`,
    // which rewrites /obp/v7.0.0/banks → /obp/v6.0.0/banks and serves Http4s600.getBanks,
    // tagging the response `X-OBP-Version-Served: v6.0.0`. v7 thus inherits the latest shape.

    // Note: resource-docs requests (`GET /obp/v7.0.0/resource-docs/...`) are intercepted by
    // `Http4sResourceDocs.routes`, which is registered earlier in `Http4sApp.baseServices`
    // (line 109, ahead of `v700Routes` at line 113). The self-documenting ResourceDoc metadata
    // for those URLs is registered in `ResourceDocs1_4_0.ResourceDocsAPIMethods.localResourceDocs`
    // (getResourceDocsObp / Swagger / OpenAPI31 / bank-level) and surfaces through
    // `getResourceDocsList`'s localResourceDocs append for the obp standard.
    // There is intentionally no v7-specific handler here.

    // ── POC endpoints — one per EndpointHelper category ────────────────────

    // ─── corePrivateAccountsAllBanks (v7) ─────────────────────────────────────
    // Same semantics as v3.0.0 /my/accounts but with renamed fields so callers
    // can read the (bank_id, account_id, view_id) tuple without remapping.
    //   v3: { id, ..., views: [ { id, ... } ] }
    //   v7: { account_id, ..., views: [ { view_id, ... } ] }

    val corePrivateAccountsAllBanks: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "my" / "accounts" =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            availablePrivateAccounts <- Views.views.vend.getPrivateBankAccountsFuture(user)
            (coreAccounts, _)        <- NewStyle.function.getCoreBankAccountsFuture(availablePrivateAccounts, Some(cc))
            filtered = filterCoreAccountsByType(coreAccounts, req)
          } yield JSONFactory700.createCoreAccountsByCoreAccountsJsonV700(filtered, user)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(corePrivateAccountsAllBanks),
      "GET",
      "/my/accounts",
      "Get Accounts at all Banks (private)",
      s"""Returns the list of accounts containing private views for the user.
      |Each account lists the views available to the user.
      |
      |This endpoint is the v7.0.0 version of `/obp/v3.0.0/my/accounts` with
      |renamed identifier fields: `account_id` (was `id`) and `view_id` (was `id` on each view)
      |so the response gives the `(bank_id, account_id, view_id)` tuple directly.
      |
      |${accountTypeFilterText("/my/accounts")}
      |
      |${userAuthenticationMessage(true)}
      |""",
      EmptyBody,
      JSONFactory700.coreAccountsJsonV700Example,
      List($AuthenticatedUserIsRequired, UnknownError),
      List(apiTagAccount, apiTagPSD2AIS, apiTagPrivateData, apiTagPsd2),
      None,
      http4sPartialFunction = Some(corePrivateAccountsAllBanks)
    )

    private def filterCoreAccountsByType(accounts: List[CoreAccount], req: Request[IO]): List[CoreAccount] = {
      val qp = req.uri.query.multiParams
      val filters = qp.get("account_type_filter").toList.flatMap(_.flatMap(_.split(","))).filter(_.nonEmpty)
      val filtersOperation = qp.get("account_type_filter_operation").flatMap(_.headOption).getOrElse("INCLUDE")
      accounts.filter { account =>
        (filters, filtersOperation) match {
          case (f, "INCLUDE") if f.nonEmpty => f.contains(account.accountType)
          case (f, "EXCLUDE") if f.nonEmpty => !f.contains(account.accountType)
          case _                            => true
        }
      }
    }

    // ─── Self-service bank creation — /my/banks ──────────────────────────────
    // One bank per registered user, gated by props self_service_bank_creation.limit
    // (default 0 = disabled). Every public-facing string (bank_id, short name, full
    // name) is generated by BankNameGenerator, so no user-supplied text can reach the
    // anonymous GET /banks listing — which is why the POST takes an empty body.
    // Response shapes reuse the v6 bank JSON (BankJson600 / BanksJsonV600).

    // ─── Delegation fan-down for /my/banks ───────────────────────────────────
    // Resolving UP (agent caller → the granting human) is cc.onBehalfOfUserId.
    // This is the fan DOWN: the human plus every agent user minted from any Consent the
    // human granted — i.e. all user ids whose creations belong to that human. Match the
    // result against CreatedByUserId. Reads only server-written columns
    // (MappedConsent.mUserId, ResourceUser.CreatedByConsentId); the input must be an
    // already-resolved human id (cc.onBehalfOfUserId), never a raw caller value.

    private def humanAndAgentUserIds(humanUserId: String): List[String] = {
      val consentIds = Consents.consentProvider.vend.getConsentsByUser(humanUserId)
        .map(_.consentId).filter(_.nonEmpty)
      val agentUserIds =
        if (consentIds.isEmpty) Nil
        else ResourceUser.findAllByCreatedByConsentIds(consentIds).map(_.userId)
      (humanUserId :: agentUserIds).filter(_.nonEmpty).distinct
    }

    // Baked into the ResourceDoc description at boot so API consumers see the effective
    // value on this instance (props changes require a restart anyway). The handler reads
    // the prop per-request, so tests overriding props are unaffected.
    private val selfServiceBankCreationConfiguredLimit =
      APIUtil.getPropsAsIntValue("self_service_bank_creation.limit", 0)
    private val selfServiceBankCreationStatusText =
      if (selfServiceBankCreationConfiguredLimit > 0)
        s"On this instance, each User may create up to $selfServiceBankCreationConfiguredLimit bank(s) via this endpoint."
      else
        "On this instance, self-service bank creation is currently disabled."

    val createMyBank: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "my" / "banks" =>
        EndpointHelpers.executeFutureCreated(req) {
          implicit val cc: CallContext = req.callContext
          val selfServiceBankLimit = APIUtil.getPropsAsIntValue("self_service_bank_creation.limit", 0)
          for {
            _ <- Helper.booleanToFuture(SelfServiceBankCreationDisabled, cc = Some(cc)) {
              selfServiceBankLimit > 0
            }
            _ <- Helper.booleanToFuture(
              s"$InvalidJsonFormat The request body must be empty or an empty JSON object {} — the bank identity is generated by the server.",
              cc = Some(cc)) {
              // API Explorer and similar clients send {} for POSTs — treat it as empty.
              cc.httpBody.forall(requestBody => {
                val withoutWhitespace = requestBody.replaceAll("\\s", "")
                withoutWhitespace.isEmpty || withoutWhitespace == "{}"
              })
            }
            banksCreatedByUser <- Future {
              // Quota binds to the human: banks created by the human directly or by any
              // of their consent-agents count toward the same limit — otherwise every
              // new consent would arrive with a fresh quota.
              // Counted in OBP's record of self-service banks; banks made with CanCreateBank do not count.
              val creatorUserIds = humanAndAgentUserIds(cc.onBehalfOfUserId)
              code.model.dataAccess.SelfServiceBank.countByCreatedByUserIds(creatorUserIds)
            }
            _ <- Helper.booleanToFuture(SelfServiceBankLimitReached, failCode = 403, cc = Some(cc)) {
              banksCreatedByUser < selfServiceBankLimit
            }
            generatedName <- Future {
              unboxFullOrFail(
                BankNameGenerator.generateUnique(candidateBankId =>
                  MappedBank.findByBankId(BankId(candidateBankId)).isDefined),
                Some(cc), UnknownError, 500
              )
            }
            // A self-service bank gives a developer a space of their own without CanCreateBank. A User must
            // never create a bank on a backend system, so it is refused unless banks are stored by OBP itself
            // (the mapped connector, or a star connector routing this bank's creation to mapped).
            _ <- Helper.booleanToFuture(SelfServiceBankNeedsMappedConnector, cc = Some(cc)) {
              APIUtil.isDataFromOBPSide("createOrUpdateBank", Array(("bankId", generatedName.bankId)))
            }
            (bank, _) <- NewStyle.function.createOrUpdateBank(
              generatedName.bankId,
              generatedName.fullName,
              generatedName.shortName,
              "", "", "", "", "", "",
              Some(cc)
            )
            // Recorded so that what Roles normally vouch for (e.g. files stored with CanCreateFileAtOneBank
            // starting clean) does not apply in a bank anyone could make and grant themselves Roles in.
            _ <- Future(SelfServiceBank.record(bank.bankId.value, cc.onBehalfOfUserId))
            // Creator grant targets the HUMAN (see v6.0.0 createBank): under a Consent the
            // authenticated user is a per-consent shadow, and roles granted to it are stranded.
            _ <- Future(Entitlement.entitlement.vend.addEntitlement(
              generatedName.bankId, cc.onBehalfOfUserId, canCreateEntitlementAtOneBank.toString(),
              grantedByUserId = Some(cc.userId)))
          } yield JSONFactory600.createBankJSON600(bank)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createMyBank),
      "POST",
      "/my/banks",
      "Create My Bank (Self-Service)",
      s"""Create a bank for the current User without requiring the role CanCreateBank.
      |
      |This is the self-service flavour of Create Bank, intended for
      |sandbox instances: it gives a developer a space of their own without the role CanCreateBank.
      |
      |$selfServiceBankCreationStatusText
      |
      |It is refused unless OBP stores banks itself (the mapped connector, or a star connector routing
      |createOrUpdateBank to mapped): a User may never create a bank on a backend system. Anyone can grant
      |themselves Roles in such a bank, so they vouch for nothing there; for example, files stored in it
      |start pending until they are scanned.
      |
      |When the limit is reached, further banks require the role CanCreateBank
      |(see POST /banks). The limit binds to the human User: banks created by the User
      |directly and by any agent acting for the User under a Consent count toward the
      |same limit.
      |
      |The request body must be empty (an empty JSON object `{}` is also accepted):
      |the bank_id, short name and full name are
      |auto-generated by the server (e.g. bank_id `granite-astra-falcon-4f2a`, full name
      |`Granite Astra Falcon Bank`) and are permanent. Users holding the role CanCreateBank can instead use POST /banks to create
      |banks with chosen names and branding.
      |
      |The user creating the bank is automatically assigned the Role
      |CanCreateEntitlementAtOneBank at the new bank, and can therefore manage the bank
      |and assign Roles to other Users.
      |
      |The settlement accounts are automatically created by the system when the bank is
      |created, as for POST /banks.
      |
      |${userAuthenticationMessage(true)}
      |""",
      EmptyBody,
      bankJson600,
      List(
        $AuthenticatedUserIsRequired,
        SelfServiceBankCreationDisabled,
        SelfServiceBankLimitReached,
        SelfServiceBankNeedsMappedConnector,
        InvalidJsonFormat,
        UnknownError
      ),
      apiTagBank :: Nil,
      None,
      http4sPartialFunction = Some(createMyBank)
    )

    val getMyBanks: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "my" / "banks" =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            banksCreatedByUser <- Future {
              val creatorUserIds = humanAndAgentUserIds(cc.onBehalfOfUserId)
              MappedBank.findAllByCreatedByUserIds(creatorUserIds)
            }
            // Each bank's attributes, as Get Bank returns them (only active ones are shown).
            banksWithAttributes <- Future.sequence(banksCreatedByUser.map(bank =>
              NewStyle.function.getBankAttributesByBank(bank.bankId, Some(cc)).map(result => (bank, result._1))))
            // Each bank's still-valid onward routes, as in Get Banks.
            onwardRoutesByBankId <- Future(code.opencorridorroutes.OnwardRoutes.validForBanks(banksCreatedByUser.map(_.bankId.value)))
          } yield JSONFactory600.createBanksJsonV600(banksWithAttributes, onwardRoutesByBankId)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getMyBanks),
      "GET",
      "/my/banks",
      "Get My Banks",
      s"""Returns the banks belonging to the current User. These are the banks the User created, and the banks an agent created while acting for the User under a Consent.
      |
      |Delegation is resolved on the server from the Consent records. When the caller is a consent-based agent, the list shows the granting User's banks. When the caller is the User, the list includes the banks created by any of their consent-based agents. Nothing is accepted from the caller to influence this resolution.
      |
      |Each bank is shown with its bank routings, its active bank attributes and its onward routes, as in Get Banks.
      |
      |${userAuthenticationMessage(true)}
      |""",
      EmptyBody,
      BanksJsonV600(List(BankJsonV600(
        bank_id = "granite-astra-falcon-4f2a",
        bank_code = "",
        full_name = "Granite Astra Falcon Bank",
        logo = "",
        website = "",
        bank_routings = Nil,
        attributes = Some(List(code.api.v4_0_0.BankAttributeBankResponseJsonV400(name = "OPEN_CORRIDOR_PARTICIPANT", value = "true")))
      ))),
      List($AuthenticatedUserIsRequired, UnknownError),
      apiTagBank :: Nil,
      None,
      http4sPartialFunction = Some(getMyBanks)
    )

    // Category: withUserDelete (user auth, 204 No Content)
    val deleteEntitlement: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "entitlements" / entitlementId =>
        EndpointHelpers.withUserDelete(req) { (_, cc) =>
          Entitlement.entitlement.vend.getEntitlementById(entitlementId) match {
            case Full(e) => Future(Entitlement.entitlement.vend.deleteEntitlement(Some(e))).map(_ => ())
            case _       => Future.successful(()) // idempotent — already gone
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deleteEntitlement),
      "DELETE",
      "/entitlements/ENTITLEMENT_ID",
      "Delete Entitlement",
      """Delete the Entitlement specified by ENTITLEMENT_ID. Idempotent — returns 204 even if not found.""",
      EmptyBody,
      EmptyBody,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      apiTagEntitlement :: apiTagRole :: Nil,
      Some(List(canDeleteEntitlementAtAnyBank)),
      http4sPartialFunction = Some(deleteEntitlement)
    )

    // Route: DELETE /obp/v7.0.0/banks/BANK_ID/entitlements/ENTITLEMENT_ID (204)
    // The one place CanDeleteEntitlementAtOneBank is checked: someone who manages Roles at one bank can take
    // them away there, without the power to delete Entitlements at every bank.
    val deleteEntitlementAtOneBank: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "banks" / _ / "entitlements" / entitlementId =>
        EndpointHelpers.withUserAndBankDelete(req) { (_, bank, cc) =>
          for {
            entitlement <- Future(Entitlement.entitlement.vend.getEntitlementById(entitlementId)
              .filter(_.bankId == bank.bankId.value))
              .map(unboxFullOrFail(_, Some(cc), s"$EntitlementNotFound Current ENTITLEMENT_ID($entitlementId) at BANK_ID(${bank.bankId.value}).", 404))
            _ <- Future(Entitlement.entitlement.vend.deleteEntitlement(Some(entitlement)))
          } yield ()
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deleteEntitlementAtOneBank),
      "DELETE",
      "/banks/BANK_ID/entitlements/ENTITLEMENT_ID",
      "Delete Entitlement at One Bank",
      s"""Delete an Entitlement held at the bank BANK_ID. The Entitlement must be at that bank: one at another
        |bank, or a system Entitlement, answers 404 here.
        |
        |You need CanDeleteEntitlementAtOneBank at BANK_ID, or CanDeleteEntitlementAtAnyBank. So someone who
        |manages the Roles at one bank can take them away there, without the power to delete Entitlements at
        |every bank. To delete any Entitlement, use Delete Entitlement.
        |
        |${userAuthenticationMessage(true)}
        |""".stripMargin,
      EmptyBody,
      EmptyBody,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, BankNotFound, EntitlementNotFound, UnknownError),
      apiTagEntitlement :: apiTagRole :: Nil,
      Some(List(ApiRole.canDeleteEntitlementAtOneBank, canDeleteEntitlementAtAnyBank)),
      http4sPartialFunction = Some(deleteEntitlementAtOneBank)
    )

    // Category: withUserAndBodyCreated (user auth, body parsing, 201 Created)
    val addEntitlement: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "users" / userId / "entitlements" =>
        EndpointHelpers.withUserAndBodyCreated[CreateEntitlementJSON, AnyRef](req) { (user, body, cc) =>
          for {
            (targetUser, _) <- NewStyle.function.findByUserId(userId, Some(cc))
            // Explicit target: fail loud rather than redirect. A consent user (an agent
            // identity minted by a Consent) cannot hold durable roles — grant to the
            // granting human instead.
            _ <- Helper.booleanToFuture(
              s"$InvalidUserId USER_ID names a consent user (an agent identity minted by a Consent). Entitlements target humans - use the granting user's USER_ID.",
              failCode = 400, cc = Some(cc))(!targetUser.isConsentUser)
            role     <- NewStyle.function.tryons(
              s"$InvalidJsonFormat Unknown role: ${body.role_name}. Possible roles: ${ApiRole.availableRoles.sorted.mkString(", ")}",
              400, Some(cc)) { ApiRole.valueOf(body.role_name) }
            _ <- Helper.booleanToFuture(
              failMsg = if (role.requiresBankId) EntitlementIsBankRole else EntitlementIsSystemRole,
              cc = Some(cc))(role.requiresBankId == body.bank_id.nonEmpty)
            // The granting role is scoped to the body's bank_id, which the middleware cannot see
            // (no BANK_ID in the URL): the doc keeps the roles for the catalog but
            // disableAutoValidateRoles, and the check runs here against body.bank_id. Without
            // this, a caller holding only CanCreateEntitlementAtOneBank at that bank was 403'd
            // by the middleware's bank-less check (only super admins got through).
            grantingRoles = canCreateEntitlementAtOneBank :: canCreateEntitlementAtAnyBank :: Nil
            _ <- if (APIUtil.isSuperAdmin(user.userId)) Future.successful(())
                 else Helper.booleanToFuture(
                   UserHasMissingRoles + grantingRolesAt(grantingRoles, body.bank_id), failCode = 403, cc = Some(cc)) {
                   APIUtil.hasAtLeastOneEntitlement(body.bank_id, user.userId, grantingRoles)
                 }
            // Bank ids are matched exactly, case included: a grant at a bank id naming no bank is a
            // row no check will ever read. SYS is the system space of Dynamic Entities, not a bank.
            _ <- Helper.booleanToFuture(failMsg = BankNotFound, failCode = 404, cc = Some(cc)) {
              APIUtil.isBankIdWhereRolesCanBeHeld(body.bank_id, Some(cc))
            }
            _ <- Helper.booleanToFuture(failMsg = EntitlementAlreadyExists, failCode = 409, cc = Some(cc))(
              !hasEntitlement(body.bank_id, userId, role))
            entitlement <- Future(Entitlement.entitlement.vend.addEntitlement(
              body.bank_id, userId, body.role_name,
              grantedByUserId = Some(user.userId)))
              .map(e => unboxFull(e))
          } yield JSONFactory200.createEntitlementJSON(entitlement)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(addEntitlement),
      "POST",
      "/users/USER_ID/entitlements",
      "Add Entitlement for a User",
      """Grant a Role to a User. Set bank_id to "" for system-level roles, or a valid bank_id for bank-level roles.
        |The bank_id must name an existing Bank (matched exactly, case included), or be SYS, the system space of Dynamic Entities.""".stripMargin,
      CreateEntitlementJSON("gh.29.uk", "CanGetAnyUser"),
      EmptyBody,
      List($AuthenticatedUserIsRequired, UserNotFoundById, InvalidJsonFormat, BankNotFound, EntitlementAlreadyExists, UnknownError),
      apiTagEntitlement :: apiTagRole :: apiTagUser :: Nil,
      Some(List(canCreateEntitlementAtOneBank, canCreateEntitlementAtAnyBank)),
      http4sPartialFunction = Some(addEntitlement)
    ).disableAutoValidateRoles() // roles are bank-scoped by body.bank_id; checked in the handler

    // ── Account Access Trace ────────────────────────────────────────────────
    //
    // Path uses TARGET_VIEW_ID and TARGET_USER_ID (not VIEW_ID / USER_ID) on
    // purpose: the middleware's VIEW_ID validation runs an access check on the
    // CALLING user, which is wrong for a diagnostic that asks about ANOTHER user.
    // The caller's authority comes from CanGetAccountAccessTrace.
    val getAccountAccessTrace: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "banks" / _ / "accounts" / _ / "views" / targetViewIdStr / "users" / targetUserIdStr / "account-access-trace" =>
        EndpointHelpers.withBankAccount(req) { (_, account, cc) =>
          val bankIdAccountId = BankIdAccountId(account.bankId, account.accountId)
          val targetViewId    = ViewId(targetViewIdStr)
          for {
            // Validate target view exists (custom or system)
            _ <- {
              Views.views.vend.customViewFuture(targetViewId, bankIdAccountId).flatMap {
                case Full(v) => Future.successful(Full(v))
                case _       => Views.views.vend.systemViewFuture(targetViewId)
              }
            }.map(unboxFullOrFail(_, Some(cc), s"$ViewNotFound Current ViewId is $targetViewIdStr"))

            // Validate target user exists
            targetUser <- UserVend.users.vend.getUserByUserIdFuture(targetUserIdStr).map(
              x => unboxFullOrFail(x, Some(cc), s"$UserNotFoundByUserId Current USER_ID($targetUserIdStr)", 404)
            )

            // Step A — AccountAccess trace
            permissions      <- Future(Views.views.vend.permissions(bankIdAccountId))
            targetUserPerm    = permissions.find(_.user.userId == targetUser.userId)
            accountAccessViewIds   = targetUserPerm.toList.flatMap(_.views.map(_.viewId.value))
            hasAccountAccessForView = accountAccessViewIds.contains(targetViewIdStr)

            // Step B — Entitlement trace (mirrors APIUtil.checkAbacAccountAccess gate)
            entitlementBox        = Entitlement.entitlement.vend.getEntitlement("", targetUser.userId, ApiRole.canExecuteAbacRule.toString)
            hasCanExecuteAbacRule = entitlementBox.isDefined

            // Step C — ABAC per-rule trace (lists ALL rules under the policy, active or not)
            allRules     = code.abacrule.MappedAbacRuleProvider.getAbacRulesByPolicy(ABAC_POLICY_ACCOUNT_ACCESS)
            ruleTraces  <- Future.sequence(allRules.map { rule =>
              if (!rule.isActive) {
                Future.successful(JSONFactory700.AbacRuleTraceJsonV700(
                  rule_id = rule.abacRuleId, rule_name = rule.ruleName,
                  is_active = false, result = "SKIPPED",
                  error_message = Some("Rule is not active")
                ))
              } else {
                code.abacrule.AbacRuleEngine.executeRule(
                  ruleId = rule.abacRuleId,
                  authenticatedUserId = targetUser.userId,
                  callContext = cc,
                  bankId  = Some(account.bankId.value),
                  accountId = Some(account.accountId.value),
                  viewId  = Some(targetViewIdStr)
                ).map {
                  case Full(true)  => JSONFactory700.AbacRuleTraceJsonV700(rule.abacRuleId, rule.ruleName, true, "PASS", None)
                  case Full(false) => JSONFactory700.AbacRuleTraceJsonV700(rule.abacRuleId, rule.ruleName, true, "FAIL", None)
                  case net.liftweb.common.Failure(msg, _, _) =>
                                      JSONFactory700.AbacRuleTraceJsonV700(rule.abacRuleId, rule.ruleName, true, "ERROR", Some(msg))
                  case _           => JSONFactory700.AbacRuleTraceJsonV700(rule.abacRuleId, rule.ruleName, true, "ERROR", Some("empty result"))
                }.recover { case ex =>
                  JSONFactory700.AbacRuleTraceJsonV700(rule.abacRuleId, rule.ruleName, true, "ERROR", Some(ex.getMessage))
                }
              }
            })

            allowAbacProp     = APIUtil.getPropsAsBoolValue("allow_abac_account_access", false)
            anyRulePassed     = ruleTraces.exists(_.result == "PASS")
            // Mirrors enforcement: prop ON + entitlement + at least one PASS
            standaloneAbacResult  = allowAbacProp && hasCanExecuteAbacRule && anyRulePassed

            hasAccess     = hasAccountAccessForView || standaloneAbacResult
            accessSource       =
              if      (hasAccountAccessForView) "ACCOUNT_ACCESS"
              else if (standaloneAbacResult)        "ABAC"
              else                              "NONE"
          } yield {
            JSONFactory700.AccountAccessTraceJsonV700(
              user_id      = targetUser.userId,
              bank_id      = account.bankId.value,
              account_id   = account.accountId.value,
              view_id      = targetViewIdStr,
              has_access      = hasAccess,
              access_source = accessSource,
              account_access_trace = JSONFactory700.AccountAccessLookupJsonV700(
                has_account_access_for_view = hasAccountAccessForView,
                account_access_view_ids = accountAccessViewIds
              ),
              entitlement_trace = JSONFactory700.EntitlementTraceJsonV700(
                has_can_execute_abac_rule = hasCanExecuteAbacRule
              ),
              abac_trace = JSONFactory700.AbacEvaluationTraceJsonV700(
                policy = ABAC_POLICY_ACCOUNT_ACCESS,
                allow_abac_account_access = allowAbacProp,
                standalone_abac_result = standaloneAbacResult,
                rules_evaluated = ruleTraces
              )
            )
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getAccountAccessTrace),
      "GET",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/TARGET_VIEW_ID/users/TARGET_USER_ID/account-access-trace",
      "Get Account Access Trace",
      s"""Return a diagnostic trace of how a target user's access to a view on an account is decided.
        |Use this for auditing, debugging "why doesn't user X have access?" support tickets, and
        |verifying ABAC rule behaviour against real users.
        |
        |Top-level verdict:
        |
        |* `has_access` — does the target user have access to the named view?
        |* `access_source` — what actually decided: `"ACCOUNT_ACCESS"` | `"ABAC"` | `"NONE"`.
        |  Use this (not `standalone_abac_result`) to answer "did ABAC grant this user's access?"
        |
        |Three diagnostic sections:
        |
        |* `account_access_trace` — what the AccountAccess table says: which views the target user
        |  holds on this account, and whether the asked view is among them.
        |* `entitlement_trace` — whether the target user has the `CanExecuteAbacRule` entitlement
        |  (the runtime opt-in for ABAC fallback).
        |* `abac_trace` — the ABAC subsystem evaluated standalone: master prop value, the standalone
        |  verdict, and each active rule under the `account-access` policy with result
        |  `PASS` / `FAIL` / `ERROR` / `SKIPPED`.
        |
        |Path uses `TARGET_VIEW_ID` and `TARGET_USER_ID` (not `VIEW_ID` / `USER_ID`) because the
        |trace asks about another user, not the caller. The caller's authority to read this comes
        |from `CanGetAccountAccessTrace`.
        |
        |Diagnostic only — does not affect enforcement. For the full runtime gate model, see
        |${Glossary.getGlossaryItemLink("ABAC_Account_Access_Enforcement")}.
        |
        |Authentication is Required.""".stripMargin,
      EmptyBody,
      JSONFactory700.AccountAccessTraceJsonV700(
        user_id = "9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1",
        bank_id = "gh.29.uk",
        account_id = "8ca8a7e4-6d02-40e3-a129-0b2bf89de9f0",
        view_id    = "owner",
        has_access      = true,
        access_source = "ACCOUNT_ACCESS",
        account_access_trace = JSONFactory700.AccountAccessLookupJsonV700(
          has_account_access_for_view = true,
          account_access_view_ids = List("owner")
        ),
        entitlement_trace = JSONFactory700.EntitlementTraceJsonV700(
          has_can_execute_abac_rule = false
        ),
        abac_trace = JSONFactory700.AbacEvaluationTraceJsonV700(
          policy = ABAC_POLICY_ACCOUNT_ACCESS,
          allow_abac_account_access = false,
          standalone_abac_result = false,
          rules_evaluated = Nil
        )
      ),
      List($AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, ViewNotFound, UserNotFoundByUserId, UnknownError),
      apiTagABAC :: apiTagAccount :: apiTagView :: Nil,
      Some(List(canGetAccountAccessTrace)),
      http4sPartialFunction = Some(getAccountAccessTrace)
    )

    // ── Phase 1 — Simple GETs ───────────────────────────────────────────────

    // Route: GET /obp/v7.0.0/public/consent-config
    // Anonymous: operator-published policy that TPPs/agents need to know before issuing
    // a consent. The /public prefix marks client-facing config that needs no authentication.
    val getConsentsConfig: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "public" / "consent-config" =>
        EndpointHelpers.executeAndRespond(req) { _ =>
          Future.successful(JSONFactory700.ConsentsConfigJsonV700(
            consents_allowed            = APIUtil.getPropsAsBoolValue("consents.allowed", false),
            max_time_to_live_in_seconds = APIUtil.getPropsAsIntValue("consents.max_time_to_live", code.api.Constant.DEFAULT_CONSENT_TTL),
            sca_enabled                 = APIUtil.getPropsAsBoolValue("consents.sca.enabled", true)
          ))
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getConsentsConfig),
      "GET",
      "/public/consent-config",
      "Get Consents Configuration",
      """Returns the operator-configured consent policy for this OBP instance:
        |
        |* `consents_allowed` — whether consent issuance is enabled at all.
        |* `max_time_to_live_in_seconds` — the cap enforced when a client supplies `time_to_live` on consent creation. Exceeding this triggers `OBP-35020`.
        |* `sca_enabled` — whether Strong Customer Authentication is required for consent activation.
        |
        |No Authentication is Required — clients need these values before they hold credentials.""",
      EmptyBody,
      JSONFactory700.consentsConfigJsonV700Example,
      List(UnknownError),
      apiTagConsent :: apiTagApi :: Nil,
      http4sPartialFunction = Some(getConsentsConfig)
    )

    // Route: GET /obp/v7.0.0/consumers/current/identity
    // Answers "which Consumer am I?" for whoever is calling: a logged-in User (via their Consumer) or an
    // Application on its own (client_credentials or a Consumer-Key). No Role: a caller may always learn
    // its own identity. Unlike GET /obp/v6.0.0/consumers/current it carries no rate limits or call counters.
    val getCurrentConsumerIdentity: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "consumers" / "current" / "identity" =>
        EndpointHelpers.executeFuture(req) {
          implicit val cc: CallContext = req.callContext
          for {
            consumer <- Future(cc.consumer match {
              case Full(c) => Full(c)
              case _ => net.liftweb.common.Empty
            }).map(unboxFullOrFail(_, Some(cc), ApplicationNotIdentified, 401))
          } yield JSONFactory700.createCurrentConsumerIdentityJsonV700(consumer)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getCurrentConsumerIdentity),
      "GET",
      "/consumers/current/identity",
      "Get Current Consumer Identity",
      s"""Returns the identity of the Consumer making this call: `consumer_id` and `consumer_name`.
        |
        |Nothing else is returned: no description, no key, no rate limits, no call counters. For those, see Get Current Consumer (v6.0.0),
        |which requires a Role.
        |
        |No Role is required. The caller must be identifiable as a Consumer, either through a logged-in User (whose
        |Consumer this is) or as an Application on its own (OAuth2 client credentials, or a Consumer Key).
        |A call with no credentials gets ${ApplicationNotIdentified}
        |
        |Use it from a service (for example the Portal or the API Manager) to show which Consumer it is configured
        |with, or to check that its client id matches a registered Consumer.
        |""".stripMargin,
      EmptyBody,
      JSONFactory700.currentConsumerIdentityJsonV700Example,
      List(ApplicationNotIdentified, UnknownError),
      apiTagConsumer :: apiTagApi :: Nil,
      None,
      http4sPartialFunction = Some(getCurrentConsumerIdentity)
    )

    // Route: GET /obp/v7.0.0/management/consumers
    // Same list as v5.1.0 Get Consumers without consumer_key: the key is a credential, the list references Consumers by consumer_id.
    val getConsumers: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "consumers" =>
        EndpointHelpers.executeFuture(req) {
          implicit val cc: CallContext = req.callContext
          for {
            httpParams <- NewStyle.function.extractHttpParamsFromUrl(req.uri.renderString)
            (obpQueryParams, _) <- APIUtil.createQueriesByHttpParamsFuture(httpParams, Some(cc))
            consumers <- code.consumer.Consumers.consumers.vend.getConsumersFuture(obpQueryParams, Some(cc))
          } yield JSONFactory700.createConsumersJsonV700(consumers)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getConsumers),
      "GET",
      "/management/consumers",
      "Get Consumers",
      s"""Get all Consumers.
        |
        |The response has no `consumer_key`: the key is a credential. Refer to a Consumer by its `consumer_id`.
        |
        |${userAuthenticationMessage(true)}
        |
        |${urlParametersDocument(true, true)}
        |
        |""".stripMargin,
      EmptyBody,
      JSONFactory700.consumersJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      apiTagConsumer :: Nil,
      Some(List(ApiRole.canGetConsumers)),
      http4sPartialFunction = Some(getConsumers)
    )

    // Route: GET /obp/v7.0.0/management/consumers/CONSUMER_ID
    // v6.0.0 Get Consumer without consumer_key.
    val getConsumer: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "consumers" / consumerId =>
        EndpointHelpers.executeFuture(req) {
          implicit val cc: CallContext = req.callContext
          for {
            consumer <- NewStyle.function.getConsumerByConsumerId(consumerId, Some(cc))
            callCounters <- Future(code.api.util.RateLimitingUtil.consumerRateLimitState(consumer.consumerId).toList)
            date = new java.util.Date()
            (activeRateLimit, rateLimitIds) <- code.api.util.RateLimitingUtil.getActiveRateLimitsWithIds(consumer.consumerId, date)
          } yield JSONFactory700.createConsumerDetailsJsonV700(
            JSONFactory600.createConsumerJsonV600(
              consumer,
              None,
              JSONFactory600.createActiveRateLimitsJsonV600FromCallLimit(activeRateLimit, rateLimitIds, date),
              JSONFactory600.createRedisCallCountersJson(callCounters)
            )
          )
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getConsumer),
      "GET",
      "/management/consumers/CONSUMER_ID",
      "Get Consumer",
      s"""Get the Consumer specified by CONSUMER_ID, with its active rate limits and current call counters.
        |
        |The response has no `consumer_key` and no `consumer_secret`: both are credentials.
        |
        |${userAuthenticationMessage(true)}
        |
        |""".stripMargin,
      EmptyBody,
      JSONFactory700.consumerDetailsJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, ConsumerNotFoundByConsumerId, UnknownError),
      apiTagConsumer :: Nil,
      Some(List(ApiRole.canGetConsumers)),
      http4sPartialFunction = Some(getConsumer)
    )

    // The four Consumer field updates share everything but the field: read the body, find the Consumer,
    // apply the change, answer without the key.
    private def updateConsumerField[T: scala.reflect.ClassTag](req: Request[IO], consumerId: String)(
      update: (T, code.model.Consumer, CallContext) => Future[code.model.Consumer]
    ): IO[Response[IO]] =
      EndpointHelpers.executeFuture(req) {
        implicit val cc: CallContext = req.callContext
        for {
          postJson <- NewStyle.function.tryons(InvalidJsonFormat, 400, Some(cc)) {
            com.openbankproject.commons.util.JsonAliases.parse(cc.httpBody.getOrElse("")).extractAs[T]
          }
          consumer <- NewStyle.function.getConsumerByConsumerId(consumerId, Some(cc))
          updatedConsumer <- update(postJson, consumer, cc)
        } yield JSONFactory700.createConsumerJsonV700(updatedConsumer)
      }

    private val updateConsumerNoKeyText = "The response has no `consumer_key`: the key is a credential."
    private val Implementations5_1_0 = code.api.v5_1_0.Http4s510.Implementations5_1_0

    // Route: PUT /obp/v7.0.0/management/consumers/CONSUMER_ID/consumer/redirect_url
    val updateConsumerRedirectURL: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "management" / "consumers" / consumerId / "consumer" / "redirect_url" =>
        updateConsumerField[code.api.v2_1_0.ConsumerRedirectUrlJSON](req, consumerId) { (postJson, consumer, cc) =>
          implicit val callContext: CallContext = cc
          for {
            user <- Future.successful(cc.user.openOrThrowException(AuthenticatedUserIsRequired))
            _ <- Helper.booleanToFuture(UserNoPermissionUpdateConsumer, 400, Some(cc)) {
              consumer.createdByUserId.equals(user.userId)
            }
            _ <- code.api.util.RedirectUrlValidation.checkRedirectUrls(postJson.redirect_url, Some(cc))
            updatedConsumer <- NewStyle.function.updateConsumer(
              id = consumer.id,
              // may disable the Consumer until checked, but never enables it
              isActive = if (APIUtil.getPropsAsBoolValue("consumers_enabled_by_default", defaultValue = false)) None else Some(false),
              redirectURL = Some(postJson.redirect_url),
              callContext = Some(cc))
          } yield updatedConsumer
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(updateConsumerRedirectURL),
      "PUT",
      "/management/consumers/CONSUMER_ID/consumer/redirect_url",
      "Update Consumer RedirectURL",
      s"""Update the redirect URL of the Consumer specified by CONSUMER_ID. Only the user who created the Consumer may change it.
        |
        |${Implementations5_1_0.consumerDisabledText()}
        |
        |$updateConsumerNoKeyText
        |
        |${Implementations5_1_0.redirectUrlRulesText}
        |""".stripMargin,
      consumerRedirectUrlJSON,
      JSONFactory700.consumersJsonV700Example.consumers.head,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat, ConsumerNotFoundByConsumerId,
        UserNoPermissionUpdateConsumer, InvalidRedirectUrl, RedirectUrlHostNotAllowed, UnknownError),
      apiTagConsumer :: Nil,
      Some(List(ApiRole.canUpdateConsumerRedirectUrl)),
      http4sPartialFunction = Some(updateConsumerRedirectURL)
    )

    // Route: PUT /obp/v7.0.0/management/consumers/CONSUMER_ID/consumer/logo_url
    val updateConsumerLogoURL: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "management" / "consumers" / consumerId / "consumer" / "logo_url" =>
        updateConsumerField[code.api.v5_1_0.ConsumerLogoUrlJson](req, consumerId) { (postJson, consumer, cc) =>
          NewStyle.function.updateConsumer(id = consumer.id, logoURL = Some(postJson.logo_url), callContext = Some(cc))
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(updateConsumerLogoURL),
      "PUT",
      "/management/consumers/CONSUMER_ID/consumer/logo_url",
      "Update Consumer LogoURL",
      s"""Update the logo URL of the Consumer specified by CONSUMER_ID.
        |
        |${Implementations5_1_0.consumerDisabledText()}
        |
        |$updateConsumerNoKeyText
        |""".stripMargin,
      consumerLogoUrlJson,
      JSONFactory700.consumersJsonV700Example.consumers.head,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat, ConsumerNotFoundByConsumerId, UnknownError),
      apiTagConsumer :: Nil,
      Some(List(ApiRole.canUpdateConsumerLogoUrl)),
      http4sPartialFunction = Some(updateConsumerLogoURL)
    )

    // Route: PUT /obp/v7.0.0/management/consumers/CONSUMER_ID/consumer/certificate
    val updateConsumerCertificate: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "management" / "consumers" / consumerId / "consumer" / "certificate" =>
        updateConsumerField[code.api.v5_1_0.ConsumerCertificateJson](req, consumerId) { (postJson, consumer, cc) =>
          NewStyle.function.updateConsumer(id = consumer.id, certificate = Some(postJson.certificate), callContext = Some(cc))
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(updateConsumerCertificate),
      "PUT",
      "/management/consumers/CONSUMER_ID/consumer/certificate",
      "Update Consumer Certificate",
      s"""Update the certificate of the Consumer specified by CONSUMER_ID.
        |
        |${Implementations5_1_0.consumerDisabledText()}
        |
        |$updateConsumerNoKeyText
        |""".stripMargin,
      consumerCertificateJson,
      JSONFactory700.consumersJsonV700Example.consumers.head,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat, ConsumerNotFoundByConsumerId,
        ConsumerCertificateAlreadyExists, UnknownError),
      apiTagConsumer :: Nil,
      Some(List(ApiRole.canUpdateConsumerCertificate)),
      http4sPartialFunction = Some(updateConsumerCertificate)
    )

    // Route: PUT /obp/v7.0.0/management/consumers/CONSUMER_ID/consumer/name
    val updateConsumerName: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "management" / "consumers" / consumerId / "consumer" / "name" =>
        updateConsumerField[code.api.v5_1_0.ConsumerNameJson](req, consumerId) { (postJson, consumer, cc) =>
          NewStyle.function.updateConsumer(id = consumer.id, name = Some(postJson.app_name), callContext = Some(cc))
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(updateConsumerName),
      "PUT",
      "/management/consumers/CONSUMER_ID/consumer/name",
      "Update Consumer Name",
      s"""Update the name of the Consumer specified by CONSUMER_ID.
        |
        |${Implementations5_1_0.consumerDisabledText()}
        |
        |$updateConsumerNoKeyText
        |""".stripMargin,
      consumerNameJson,
      JSONFactory700.consumersJsonV700Example.consumers.head,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat, ConsumerNotFoundByConsumerId, UnknownError),
      apiTagConsumer :: Nil,
      Some(List(ApiRole.canUpdateConsumerName)),
      http4sPartialFunction = Some(updateConsumerName)
    )

    // Route: GET /obp/v7.0.0/consumers/current/scopes
    // The Roles the calling Consumer holds as Scopes. No Role, like the identity above: a service may always
    // learn what it has been granted, so its status page can say which Scopes it still needs.
    val getCurrentConsumerScopes: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "consumers" / "current" / "scopes" =>
        EndpointHelpers.executeFuture(req) {
          implicit val cc: CallContext = req.callContext
          for {
            consumer <- Future(cc.consumer match {
              case Full(c) => Full(c)
              case _ => net.liftweb.common.Empty
            }).map(unboxFullOrFail(_, Some(cc), ApplicationNotIdentified, 401))
            scopes <- Future(code.scope.Scope.scope.vend.getScopesByConsumerId(consumer.id.toString).openOr(Nil))
          } yield JSONFactory700.createCurrentConsumerScopesJsonV700(consumer, scopes)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getCurrentConsumerScopes),
      "GET",
      "/consumers/current/scopes",
      "Get Current Consumer Scopes",
      s"""Returns the Roles the Consumer making this call holds as Scopes, each with its `bank_id`
        |(a bank id, SYS for the system space, or empty for a system Role).
        |
        |No Role is required. The caller must be identifiable as a Consumer, either through a logged-in User (whose
        |Consumer this is) or as an Application on its own (OAuth2 client credentials, or a Consumer Key).
        |A call with no credentials gets ${ApplicationNotIdentified}
        |
        |Use it from a service (for example the Portal or the API Manager) to check that its Consumer holds the Scopes
        |it needs. To list another Consumer's Scopes, see Get Scopes for Consumer.
        |""".stripMargin,
      EmptyBody,
      JSONFactory700.currentConsumerScopesJsonV700Example,
      List(ApplicationNotIdentified, UnknownError),
      apiTagConsumer :: apiTagScope :: apiTagApi :: Nil,
      None,
      http4sPartialFunction = Some(getCurrentConsumerScopes)
    )

    // Route: POST /obp/v7.0.0/consumers/CONSUMER_ID/scopes (201)
    // As v4.0.0's, with two differences: bank_id may be SYS, the system space of Dynamic Entities, where
    // the Definition and Record Roles live (v4.0.0 refuses it as an unknown bank); and the duplicate check
    // looks the Scope up by the Consumer's primary key, the key Scopes are stored under.
    val addScope: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "consumers" / consumerId / "scopes" =>
        EndpointHelpers.withUserAndBodyCreated[code.api.v3_0_0.CreateScopeJson, AnyRef](req) { (user, body, cc) =>
          for {
            consumer <- NewStyle.function.getConsumerByConsumerId(consumerId, Some(cc))
            role <- NewStyle.function.tryons(
              s"$IncorrectRoleName ${body.role_name}. Possible roles are ${ApiRole.availableRoles.sorted.mkString(", ")}",
              400, Some(cc)) { ApiRole.valueOf(body.role_name) }
            _ <- Helper.booleanToFuture(
              failMsg = if (role.requiresBankId) EntitlementIsBankRole else EntitlementIsSystemRole,
              cc = Some(cc))(role.requiresBankId == body.bank_id.nonEmpty)
            // The granting Role is held at the body's bank_id (SYS included), which the middleware cannot
            // see: the doc keeps the Roles for the catalogue but disableAutoValidateRoles.
            grantingRoles = ApiRole.canCreateScopeAtOneBank :: ApiRole.canCreateScopeAtAnyBank :: Nil
            _ <- if (APIUtil.isSuperAdmin(user.userId)) Future.successful(())
                 else Helper.booleanToFuture(
                   UserHasMissingRoles + grantingRolesAt(grantingRoles, body.bank_id), failCode = 403, cc = Some(cc)) {
                   APIUtil.hasAtLeastOneEntitlement(body.bank_id, user.userId, grantingRoles)
                 }
            _ <- Helper.booleanToFuture(failMsg = BankNotFound, failCode = 404, cc = Some(cc)) {
              APIUtil.isBankIdWhereRolesCanBeHeld(body.bank_id, Some(cc))
            }
            _ <- Helper.booleanToFuture(failMsg = EntitlementAlreadyExists, failCode = 409, cc = Some(cc)) {
              !APIUtil.hasScope(body.bank_id, consumer.id.toString, role)
            }
            scope <- Future(code.scope.Scope.scope.vend.addScope(body.bank_id, consumer.id.toString, body.role_name))
              .map(unboxFull(_))
          } yield code.api.v3_0_0.JSONFactory300.createScopeJson(scope)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(addScope),
      "POST",
      "/consumers/CONSUMER_ID/scopes",
      "Create Scope for a Consumer",
      s"""Grant a Role to a Consumer (App), as a Scope.
        |
        |For a system Role (e.g. CanGetAnyUser) set `bank_id` to an empty string. For a bank Role set it to a
        |bank id, or to SYS for the system space of Dynamic Entities, where the Definition Roles
        |(e.g. CanGetDynamicEntityDefinitions) and the Record Roles of system entities are held.
        |
        |The caller needs CanCreateScopeAtAnyBank, or CanCreateScopeAtOneBank at that `bank_id`.
        |""".stripMargin,
      code.api.v3_0_0.CreateScopeJson("SYS", "CanGetDynamicEntityDefinitions"),
      code.api.v3_0_0.ScopeJson("88f52c12-38ab-4c5f-8ef1-8a0f63a84a44", "CanGetDynamicEntityDefinitions", "SYS"),
      List($AuthenticatedUserIsRequired, ConsumerNotFoundByConsumerId, InvalidJsonFormat, IncorrectRoleName,
        EntitlementIsBankRole, EntitlementIsSystemRole, UserHasMissingRoles, BankNotFound, EntitlementAlreadyExists, UnknownError),
      apiTagScope :: apiTagConsumer :: Nil,
      Some(List(ApiRole.canCreateScopeAtOneBank, ApiRole.canCreateScopeAtAnyBank)),
      http4sPartialFunction = Some(addScope)
    ).disableAutoValidateRoles() // roles are bank-scoped by body.bank_id; checked in the handler

    // Route: GET /obp/v7.0.0/public/password-config
    // Anonymous: clients need the policy before they hold credentials, to validate
    // a proposed password locally during signup or password reset. The /public
    // prefix marks client-facing config that needs no authentication.
    val getPasswordPolicy: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "public" / "password-config" =>
        EndpointHelpers.executeAndRespond(req) { _ =>
          Future.successful(JSONFactory700.passwordPoliciesJsonV700)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getPasswordPolicy),
      "GET",
      "/public/password-config",
      "Get Password Policy",
      """Returns the password policy this instance enforces when a password is set (user creation and password reset).
        |
        |A password is valid if it satisfies AT LEAST ONE of the `policies`. For each policy:
        |
        |* `min_length` / `max_length` — inclusive length bounds.
        |* `required_character_classes` — the password must contain at least one character matching each class `regex`.
        |* `allowed_characters` — every character of the password must be one of these.
        |* `regex` — a single pattern equivalent to the three rules above, written in a portable
        |regex subset that behaves identically in Java, JavaScript and Python, so it can be used verbatim.
        |
        |The structured fields are the normative contract; `regex` is a convenience.
        |Clients can use either to give immediate feedback while a user types a new password.
        |The server remains the final enforcer: a password failing the policy is rejected
        |with `OBP-30207` (InvalidStrongPasswordFormat).
        |
        |The policy applies only when a password is set; already-stored passwords are never re-checked against it (we don't store the password in plain text).
        |
        |No Authentication is Required.""".stripMargin,
      EmptyBody,
      JSONFactory700.passwordPoliciesJsonV700,
      List(UnknownError),
      apiTagApi :: apiTagUser :: Nil,
      http4sPartialFunction = Some(getPasswordPolicy)
    )

    // Route: GET /obp/v7.0.0/public/chat-config
    // Anonymous: chat clients need the link-host whitelist to render messages
    // (links to non-whitelisted hosts stay inert text) before and regardless
    // of authentication. The /public prefix marks client-facing config that
    // needs no authentication.
    val getChatConfig: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "public" / "chat-config" =>
        EndpointHelpers.executeAndRespond(req) { _ =>
          Future(JSONFactory700.ChatConfigJsonV700(
            code.chat.ChatLinkPolicy.allowedHosts.toList.sorted,
            code.chat.ChatContentPolicy.maxContentLength))
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getChatConfig),
      "GET",
      "/public/chat-config",
      "Get Chat Config",
      """Returns the chat configuration this instance enforces.
        |
        |* `allowed_link_hosts` — chat message content is rejected with `OBP-39015` when it
        |contains an http(s) link to a host not in this list (exact match or subdomain). The
        |list is derived from this instance's own host, the hosts of the apps in its App
        |Directory (`public_*_url` props), and the `chat.allowed_link_hosts` prop (defaulting
        |to tesobe.com and openbankproject.com when that prop is not defined).
        |* `max_message_length` — content longer than this is rejected with `OBP-39016`
        |(prop `chat.max_message_length`, default 10000 characters).
        |
        |Chat clients should apply the same policy at render time and in composers: show links
        |to hosts outside the list as plain text rather than making them clickable, and cap
        |input at the maximum length.
        |
        |No Authentication is Required.""".stripMargin,
      EmptyBody,
      JSONFactory700.chatConfigJsonV700Example,
      List(UnknownError),
      apiTagApi :: Nil,
      http4sPartialFunction = Some(getChatConfig)
    )

    // Route: GET /obp/v7.0.0/api/error-messages
    val getErrorMessages: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "api" / "error-messages" =>
        EndpointHelpers.executeAndRespond(req) { _ =>
          Future.successful(ListResult("error_messages", JSONFactory700.errorMessagesCatalog))
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getErrorMessages),
      "GET",
      "/api/error-messages",
      "Get Error Messages",
      """Returns the catalog of OBP error codes and messages defined in this API instance.
        |
        |Each entry has the OBP error code (e.g. `OBP-00001`), the internal name of the
        |constant, and the human-readable message text.
        |
        |The catalog is derived by reflecting over `ErrorMessages` at first access and
        |cached for the lifetime of the server.
        |
        |No Authentication is Required.""".stripMargin,
      EmptyBody,
      ListResult(
        "error_messages",
        List(JSONFactory700.ErrorMessageEntryJsonV700(
          code    = "OBP-00001",
          name    = "HostnameNotSpecified",
          message = "Hostname not specified. Could not get hostname from Props."
        ))
      ),
      List(UnknownError),
      apiTagDocumentation :: apiTagApi :: Nil,
      http4sPartialFunction = Some(getErrorMessages)
    )

    // Route: GET /obp/v7.0.0/api/tags
    val getApiTags: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "api" / "tags" =>
        EndpointHelpers.executeAndRespond(req) { _ =>
          Future.successful(JSONFactory700.createApiTagsJsonV700(allResourceDocs.toList))
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getApiTags),
      "GET",
      "/api/tags",
      "Get API Tags",
      """Returns every API tag known to this instance, with the number of endpoints that carry each tag.
        |
        |Tags are the groupings used by API Explorer and the Resource Docs (e.g. `Account`, `Bank`,
        |`Transaction Request`). The counts are taken from the aggregated v7.0.0 Resource Docs, i.e. the
        |same set of endpoints returned by `GET /obp/v7.0.0/resource-docs/v7.0.0/obp` before any locale
        |or content filtering. Dynamic tags (from Dynamic Entities and Dynamic Endpoints) are included
        |and may have a count of 0.
        |
        |An endpoint with several tags is counted once under each of its tags, so the per-tag counts sum
        |to more than `number_of_endpoints`, which is the number of distinct endpoints counted.
        |
        |`tags` is sorted by `number_of_endpoints` descending, then by tag name.
        |
        |This supersedes `GET /tags` (v5.1.0), which returns tag names only.
        |
        |No Authentication is Required.""".stripMargin,
      EmptyBody,
      JSONFactory700.apiTagsJsonV700Example,
      List(UnknownError),
      apiTagDocumentation :: apiTagApi :: Nil,
      http4sPartialFunction = Some(getApiTags)
    )

    // ── Phase 1 batch 2 ─────────────────────────────────────────────────────

    // Route: GET /obp/v7.0.0/users/user-id/USER_ID
    val getUserByUserId: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "users" / "user-id" / userId =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          for {
            user <- UserVend.users.vend.getUserByUserIdFuture(userId).map(
              x => unboxFullOrFail(x, cc.callContext, s"$UserNotFoundByUserId Current USER_ID($userId)", 404)
            )
            entitlements <- NewStyle.function.getEntitlementsByUserId(user.userId, cc.callContext)
            agreements <- Future {
              val acceptMarketingInfo = UserAgreementProvider.userAgreementProvider.vend.getLastUserAgreement(user.userId, "accept_marketing_info")
              val termsAndConditions = UserAgreementProvider.userAgreementProvider.vend.getLastUserAgreement(user.userId, "terms_and_conditions")
              val privacyConditions = UserAgreementProvider.userAgreementProvider.vend.getLastUserAgreement(user.userId, "privacy_conditions")
              val agreementList = acceptMarketingInfo.toList ::: termsAndConditions.toList ::: privacyConditions.toList
              if (agreementList.isEmpty) None else Some(agreementList)
            }
            isLocked = LoginAttempt.userIsLocked(user.provider, user.name)
            authUser = code.model.dataAccess.AuthUser.findByResourceUserPrimaryKey(
              user.userPrimaryKey.value)
            userMetrics <- Future {
              MappedMetric.findNewestByUserId(userId, 5)
            }
            lastActivityDate = userMetrics.headOption.map(_.getDate())
            recentOperationIds = userMetrics.map(_.getImplementedByPartialFunction()).distinct.take(5)
          } yield JSONFactory700.createUserInfoDetailJsonV700(
            user,
            JSONFactory600.createUserInfoJsonV600(
              user,
              authUser.map(_.firstName).getOrElse(""),
              authUser.map(_.lastName).getOrElse(""),
              entitlements,
              agreements,
              isLocked,
              lastActivityDate,
              recentOperationIds
            )
          )
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getUserByUserId),
      "GET",
      "/users/user-id/USER_ID",
      "Get User by USER_ID",
      """Get user by USER_ID.
        |
        |Authentication is required.
        |
        |CanGetAnyUser entitlement is required.""",
      EmptyBody,
      JSONFactory700.userInfoDetailJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UserNotFoundByUserId, UnknownError),
      apiTagUser :: Nil,
      Some(List(canGetAnyUser)),
      http4sPartialFunction = Some(getUserByUserId)
    )

    // Route: GET /obp/v7.0.0/users/current
    // v7 signature change over v6: the response carries the user's own mobile phone
    // fields (number, is_validated flag, validated date) stored on ResourceUser —
    // distinct from the bank-scoped mobile_phone_number on Customer (KYC data).
    val getCurrentUser: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "users" / "current" =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            entitlements <- NewStyle.function.getEntitlementsByUserId(user.userId, Some(cc))
          } yield {
            val permissions = Views.views.vend.getPermissionForUser(user).toOption
            val virtualRoleNames =
              if (APIUtil.isSuperAdmin(user.userId)) JSONFactory200.superAdminVirtualRoles
              else if (APIUtil.isOidcOperator(user.userId)) JSONFactory200.oidcOperatorVirtualRoles
              else List.empty
            val existingRoleNames = entitlements.map(_.roleName).toSet
            val virtualEntitlements = virtualRoleNames.filterNot(existingRoleNames.contains).map { role =>
              new Entitlement {
                def entitlementId    = ""
                def bankId           = ""
                def userId           = user.userId
                def roleName         = role
                def createdByProcess =
                  if (APIUtil.isSuperAdmin(user.userId)) "super_admin_user_ids"
                  else "oidc_operator_user_ids"
                def entitlementRequestId: Option[String] = None
                def groupId: Option[String]              = None
                def grantedByUserId: Option[String]      = None
              }
            }
            val currentUser = UserV600(user, entitlements ::: virtualEntitlements, permissions)
            // The delegated on-behalf-of user only (consentCreator for OBP-native consents,
            // consenter for BG/UK) — NOT cc.onBehalfOfUser, whose .or(user) fallback would show a
            // plain user as their own on-behalf-of. Null unless a consent is in play.
            val onBehalfOfUser =
              if (cc.consentCreator.or(cc.consenter).isDefined) {
                val u = cc.consentCreator.or(cc.consenter).toOption.get
                val ents = Entitlement.entitlement.vend.getEntitlementsByUserId(u.userId)
                  .headOption.toList.flatten
                val perms = Views.views.vend.getPermissionForUser(u).toOption
                Some(UserV600(u, ents, perms))
              } else None
            JSONFactory700.createUserJsonV700(currentUser, onBehalfOfUser)
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getCurrentUser),
      "GET",
      "/users/current",
      "Get User (Current)",
      """Get the logged in user.
        |
        |In v7.0.0 the response includes the user's own mobile phone fields:
        |`mobile_phone_number`, `mobile_phone_number_is_validated` and
        |`mobile_phone_number_validated_date`. These belong to the authenticated
        |user (global across banks) and are distinct from the bank-scoped
        |`mobile_phone_number` on Customer, which is KYC data of a legal entity.
        |
        |Authentication is required.""".stripMargin,
      EmptyBody,
      JSONFactory700.userJsonV700Example,
      List($AuthenticatedUserIsRequired, UnknownError),
      apiTagUser :: Nil,
      None,
      http4sPartialFunction = Some(getCurrentUser)
    )

    // Accepted shape of a user's own mobile phone number (POST /users and
    // PUT /my/user/mobile-phone-number): optional leading "+", then 5-50 of
    // digits, spaces, dashes, dots and parentheses.
    private val mobilePhoneNumberRegex = """\+?[0-9\-\s().]{5,50}"""

    // The shape alone is not enough: the character class is a UNION, so "     " (five spaces),
    // "((.))" and "-.-.-" all satisfy it and a digit-free string would be stored as somebody's
    // mobile number, leaving the later validation/SMS flow with nothing to send to. Require at
    // least five actual digits as well.
    private val MinMobilePhoneNumberDigits = 5

    private def isValidMobilePhoneNumber(value: String): Boolean =
      value.matches(mobilePhoneNumberRegex) && value.count(_.isDigit) >= MinMobilePhoneNumberDigits

    // Route: PUT /obp/v7.0.0/my/user/mobile-phone-number
    val updateMyMobilePhoneNumber: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "my" / "user" / "mobile-phone-number" =>
        EndpointHelpers.withUserAndBody[JSONFactory700.PutMyMobilePhoneNumberJsonV700, JSONFactory700.MyMobilePhoneNumberJsonV700](req) { (user, body, cc) =>
          val mobilePhoneNumber = body.mobile_phone_number.trim
          for {
            // Refused for a consent user rather than redirected to cc.onBehalfOfUserId, unlike
            // the other "my" writes in this file. The mobile number is an authentication channel
            // (validation codes, SMS OTP), so letting an agent identity minted by a Consent
            // repoint the granting human's second factor would be an escalation, not a
            // convenience; and writing it to the agent's own shadow row instead would silently
            // do nothing the caller could observe. The human must set their own number.
            _ <- Helper.booleanToFuture(
              s"$InvalidUserId The caller is a consent user (an agent identity minted by a Consent). " +
              "A mobile phone number is an authentication channel and can only be set by the user themselves.",
              failCode = 400, cc = Some(cc))(!user.isConsentUser)
            _ <- Helper.booleanToFuture(InvalidPhoneNumber, cc = Some(cc)) {
              isValidMobilePhoneNumber(mobilePhoneNumber)
            }
            resourceUser <- Future {
              UserVend.users.vend.getResourceUserByResourceUserId(user.userPrimaryKey.value)
            } map { x => unboxFullOrFail(x, Some(cc), UserNotFoundByUserId, 404) }
            updated <- Future {
              val numberChanged = !resourceUser.mobilePhoneNumber.contains(mobilePhoneNumber)
              // a changed number is unverified: reset the flag, but keep
              // mobilePhoneNumberValidatedDate as the audit trail of the last successful
              // validation. ResourceUser is a case class here, so this is a copy rather than
              // the chained setters develop's Mapper entity used.
              code.model.dataAccess.ResourceUser.update(resourceUser.copy(
                mobilePhoneNumber = Some(mobilePhoneNumber),
                mobilePhoneNumberIsValidated =
                  if (numberChanged) Some(false) else resourceUser.mobilePhoneNumberIsValidated))
            }
          } yield JSONFactory700.MyMobilePhoneNumberJsonV700(
            mobile_phone_number = updated.mobilePhoneNumber,
            mobile_phone_number_is_validated = updated.mobilePhoneNumberIsValidated,
            mobile_phone_number_validated_date = updated.mobilePhoneNumberValidatedDate
          )
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(updateMyMobilePhoneNumber),
      "PUT",
      "/my/user/mobile-phone-number",
      "Update My Mobile Phone Number",
      """Set or update the mobile phone number of the currently authenticated user.
        |
        |This number belongs to the authenticated user (global across banks) and is
        |distinct from the bank-scoped `mobile_phone_number` on Customer, which is
        |KYC data of a legal entity.
        |
        |Setting a different number resets `mobile_phone_number_is_validated` to
        |`false`. `mobile_phone_number_validated_date` is left untouched: it is the
        |audit trail of the last successful validation and is only written by the
        |validation flow.
        |
        |Authentication is required.""".stripMargin,
      JSONFactory700.putMyMobilePhoneNumberJsonV700Example,
      JSONFactory700.myMobilePhoneNumberJsonV700Example,
      List($AuthenticatedUserIsRequired, InvalidJsonFormat, InvalidPhoneNumber, UnknownError),
      apiTagUser :: Nil,
      None,
      http4sPartialFunction = Some(updateMyMobilePhoneNumber)
    )

    // Route: POST /obp/v7.0.0/users (201)
    // v7 signature change over v6: the body accepts an optional mobile_phone_number,
    // stored on the ResourceUser as unverified (is_validated=false, no validated
    // date) — verification is a separate flow. Password policy, duplicate-username
    // check, validation email and default entitlements are shared with v6.
    val createUser: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "users" =>
        EndpointHelpers.executeFutureCreated(req) {
          implicit val cc: CallContext = req.callContext
          val rawBody = cc.httpBody.getOrElse("")
          for {
            postedData <- NewStyle.function.tryons(
              s"$InvalidJsonFormat The Json body should be the ${classOf[JSONFactory700.CreateUserJsonV700]}",
              400, Some(cc)) {
              com.openbankproject.commons.util.JsonAliases.parse(rawBody).extract[JSONFactory700.CreateUserJsonV700]
            }
            mobilePhoneNumber = postedData.mobile_phone_number.map(_.trim).filter(_.nonEmpty)
            _ <- Helper.booleanToFuture(InvalidPhoneNumber, 400, Some(cc)) {
              mobilePhoneNumber.forall(isValidMobilePhoneNumber)
            }
            savedUser <- code.api.v6_0_0.Http4s600.Implementations6_0_0.createAndSaveAuthUser(
              postedData.email, postedData.username, postedData.password, postedData.first_name, postedData.last_name
            )
            resourceUser <- Future {
              UserVend.users.vend.getResourceUserByResourceUserId(savedUser.user)
            } map { x => unboxFullOrFail(x, Some(cc), UserNotFoundByUserId, 404) }
            storedResourceUser <- Future {
              mobilePhoneNumber match {
                case Some(number) =>
                  // A number supplied at creation starts unvalidated.
                  code.model.dataAccess.ResourceUser.update(resourceUser.copy(
                    mobilePhoneNumber = Some(number),
                    mobilePhoneNumberIsValidated = Some(false)))
                case None => resourceUser
              }
            }
          } yield {
            code.api.v6_0_0.Http4s600.Implementations6_0_0.sendSignupValidationEmailIfRequired(savedUser)
            AuthUser.grantDefaultEntitlementsToAuthUser(savedUser)
            JSONFactory700.createCreatedUserJsonV700(
              JSONFactory200.createUserJSONfromAuthUser(savedUser),
              storedResourceUser
            )
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createUser),
      "POST",
      "/users",
      "Create User (self-registration)",
      s"""Creates an OBP user (self-registration). No authorisation required.
        |
        |Requires email, username, password, first_name and last_name.
        |
        |v7.0.0 adds the optional `mobile_phone_number`: the registering person's own
        |number (global across banks, distinct from the bank-scoped `mobile_phone_number`
        |on Customer, which is KYC data of a legal entity). It is stored unverified —
        |`mobile_phone_number_is_validated` is `false` and
        |`mobile_phone_number_validated_date` is empty until a separate validation flow
        |succeeds. Omit the field, or send null / blank, to register without a number.
        |
        |Validation checks performed:
        |- Password must meet strong password requirements ($InvalidStrongPasswordFormat)
        |- Username must be unique (409, $DuplicateUsername)
        |- `mobile_phone_number`, when present, must be an optional leading `+` followed by
        |  5 to 50 digits, spaces, dashes, dots or parentheses ($InvalidPhoneNumber)
        |
        |Email validation behavior:
        |- Controlled by property `authUser.skipEmailValidation` (default: false)
        |- When false: the user is created with validated=false and a validation email is sent.
        |  The link uses `public_obp_portal_url` (or legacy `portal_external_url`); if that is
        |  not set, or sending fails, the user can retry via POST /obp/v7.0.0/users/validation-emails.
        |- When true: the user is created with validated=true and no email is sent.
        |- Default entitlements are granted immediately regardless of validation status.
        |
        |""".stripMargin,
      JSONFactory700.createUserJsonV700Example,
      JSONFactory700.createdUserJsonV700Example,
      List(InvalidJsonFormat, InvalidStrongPasswordFormat, DuplicateUsername, InvalidPhoneNumber, "Error occurred during user creation.", UnknownError),
      List(apiTagUser, apiTagOnboarding),
      None,
      http4sPartialFunction = Some(createUser)
    )

    // Route: GET /obp/v7.0.0/my/metrics
    // Same fetch path as GET /management/metrics (APIMetrics.getMetricsFromHttpParams)
    // with the user filter locked to the logged-in user.
    val getMyMetrics: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "my" / "metrics" =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            httpParams <- NewStyle.function.extractHttpParamsFromUrl(req.uri.renderString)
            // The caller may only ever see their own calls: identity filters are
            // rejected outright rather than silently ignored.
            identityParams = httpParams.map(_.name)
              .filter(Set("user_id", "username", "email", "provider_provider_id", "anon").contains)
            _ <- Helper.booleanToFuture(
              s"$UserFilterParametersNotSupported Parameters found: [${identityParams.mkString(", ")}]",
              cc = Some(cc)) {
              identityParams.isEmpty
            }
            // "My" spans the delegation family: the human plus every agent user minted
            // from a Consent they granted (metric rows record the authenticated principal,
            // so an agent's calls sit under the agent's own user id). Resolve up to the
            // human, then fan down — both via server-written columns only.
            (metrics, _) <- APIMetrics.getMetricsFromHttpParams(
              httpParams, cc.callContext,
              lockedUserIds = Some(humanAndAgentUserIds(cc.onBehalfOfUserId)))
          } yield JSONFactory600.createMetricsJsonV600(metrics)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getMyMetrics),
      "GET",
      "/my/metrics",
      "Get Metrics (My)",
      s"""Get the API metrics rows of the currently authenticated user — a record of each REST API call this user has made.
        |
        |No role is required: this endpoint only ever returns calls belonging to the logged in user —
        |their own calls, plus calls made by agent users minted from Consents this user granted
        |(e.g. an AI agent calling on their behalf). Called under such a Consent, it returns the
        |same family of calls, resolved through the granting user.
        |The identity filter parameters accepted by `GET /management/metrics` (`user_id`, `username`, `email`,
        |`provider_provider_id`, `anon`) are NOT supported here and are rejected with an error —
        |the user filter is always the current user's delegation family.
        |
        |**NOTE: Automatic from_date Default**
        |
        |If you do not provide a `from_date` parameter it is automatically set to a few minutes ago
        |(now - ${(APIUtil.getPropsValue("MappedMetrics.stable.boundary.seconds", "600").toInt - 1) / 60} minutes).
        |For historical queries, always explicitly specify your desired `from_date` — this also enables
        |long-term caching of the result.
        |
        |The other filter and pagination parameters work as on `GET /management/metrics`:
        |
        |eg: /my/metrics?from_date=$DateWithMsExampleString&to_date=$DateWithMsExampleString&limit=50&offset=2
        |
        |1 from_date e.g.:from_date=$DateWithMsExampleString
        |
        |2 to_date e.g.:to_date=$DateWithMsExampleString Defaults to a far future date i.e. ${APIUtil.ToDateInFuture}
        |
        |3 limit (for pagination: defaults to 50) eg:limit=200
        |
        |4 offset (for pagination: zero index, defaults to 0) eg: offset=10
        |
        |5 sort_by (defaults to date field) eg: sort_by=date
        |
        |6 direction (defaults to date desc) eg: direction=desc
        |
        |7 consumer_id (if null ignore)
        |
        |8 app_name (if null ignore)
        |
        |9 url (if null ignore)
        |
        |10 implemented_by_partial_function (if null ignore)
        |
        |11 implemented_in_version (if null ignore)
        |
        |12 verb (if null ignore)
        |
        |13 correlation_id (if null ignore)
        |
        |14 duration (if null ignore) - Returns calls where duration > specified value (in milliseconds). eg: duration=5000
        |
        |Authentication is required.""".stripMargin,
      EmptyBody,
      metricsJsonV600,
      List($AuthenticatedUserIsRequired, UserFilterParametersNotSupported, UnknownError),
      apiTagMetric :: apiTagUser :: Nil,
      None,
      http4sPartialFunction = Some(getMyMetrics)
    )

    // ─── getTopUsers ──────────────────────────────────────────────────────────────

    val getTopUsers: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "metrics" / "top-users" =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          for {
            httpParams <- NewStyle.function.extractHttpParamsFromUrl(req.uri.renderString)
            // applyMetricsFromDateDefault, not the raw params: without a from_date,
            // APIUtil.getFromDate substitutes the epoch, which makes
            // MappedMetrics.determineMetricsCacheTTL classify the query as "only stable data"
            // and cache it for 24 HOURS -- so the default, no-parameter call to this endpoint
            // would freeze for a day while traffic kept arriving. The same default also turns
            // the query into a full scan of `metric` since 1970. Every other metrics-reading
            // endpoint goes through this helper for exactly these two reasons.
            (obpQueryParams, callContext) <- APIUtil.createQueriesByHttpParamsFuture(
              APIMetrics.applyMetricsFromDateDefault(httpParams), cc.callContext)
            topUsers <- APIMetrics.apiMetrics.vend.getTopUsersFuture(obpQueryParams) map {
              APIUtil.unboxFullOrFail(_, callContext, GetTopUsersError)
            }
          } yield JSONFactory700.createTopUsersJsonV700(topUsers)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getTopUsers),
      "GET",
      "/management/metrics/top-users",
      "Get Top Users",
      s"""Get the users behind the API traffic: one row per distinct user with their call count,
        |sorted by count descending.
        |
        |**On-behalf-of aware**: calls made under a Consent (e.g. by an agent or a TPP) are
        |attributed to the granting (on-behalf-of) user, resolved via the consent table — not to
        |the consent's technical shadow user. Anonymous calls are excluded. For a given window and
        |filters the number of distinct users listed here therefore matches the
        |`distinct_user_count` field of GET /management/aggregate-metrics.
        |
        |require CanReadMetrics role
        |
        |Should be able to filter on the following fields
        |
        |eg: /management/metrics/top-users?from_date=$DateWithMsExampleString&to_date=$DateWithMsExampleString&limit=50
        |
        |1 from_date (defaults to just inside the metrics stable boundary, i.e. a few minutes ago) eg:from_date=$DateWithMsExampleString
        |
        |2 to_date (defaults to a far-future date, i.e. no upper bound) eg:to_date=$DateWithMsExampleString
        |
        |3 consumer_id  (if null ignore)
        |
        |4 user_id (if null ignore)
        |
        |5 anon (if null ignore) only support two value : true (return where user_id is null) or false (return where user_id is not null)
        |
        |6 url (if null ignore), note: can not contain '&'.
        |
        |7 app_name (if null ignore)
        |
        |8 implemented_by_partial_function (if null ignore)
        |
        |9 implemented_in_version (if null ignore)
        |
        |10 verb (if null ignore)
        |
        |11 correlation_id (if null ignore)
        |
        |12 limit (defaults to 50) eg: limit=200
        |
      """.stripMargin,
      EmptyBody,
      JSONFactory700.TopUsersJsonV700(List(
        JSONFactory700.TopUserJsonV700(1000, "9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1", "felixsmith"),
        JSONFactory700.TopUserJsonV700(250, "8ca8a7e4-6d02-48e3-a029-0b2bf89de9f0", "susan.uk.29@example.com")
      )),
      List(
        $AuthenticatedUserIsRequired,
        UserHasMissingRoles,
        InvalidFilterParameterFormat,
        GetTopUsersError,
        UnknownError
      ),
      apiTagMetric :: apiTagUser :: Nil,
      Some(canReadMetrics :: Nil),
      http4sPartialFunction = Some(getTopUsers)
    )

    // ─── getTopConsumers ──────────────────────────────────────────────────────────

    val getTopConsumers: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "metrics" / "top-consumers" =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          for {
            httpParams <- NewStyle.function.extractHttpParamsFromUrl(req.uri.renderString)
            // See getTopUsers above for why the default from_date must be applied here.
            (obpQueryParams, callContext) <- APIUtil.createQueriesByHttpParamsFuture(
              APIMetrics.applyMetricsFromDateDefault(httpParams), cc.callContext)
            topConsumers <- APIMetrics.apiMetrics.vend.getTopConsumersByConsumerIdFuture(obpQueryParams) map {
              APIUtil.unboxFullOrFail(_, callContext, GetTopConsumersError)
            }
          } yield JSONFactory700.createTopConsumersJsonV700(topConsumers)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getTopConsumers),
      "GET",
      "/management/metrics/top-consumers",
      "Get Top Consumers",
      s"""Get the Consumers (apps) behind the API traffic: one row per distinct consumer with its
        |call count, sorted by count descending.
        |
        |Unlike the v3.1.0 version — which joins metric rows to consumers by APP NAME, dropping
        |calls whose app name no longer matches a consumer and double-counting duplicate names —
        |this groups by the consumer id stored on each metric row. For a given window and filters
        |the number of distinct consumers listed here therefore matches the
        |`distinct_consumer_count` field of GET /management/aggregate-metrics. Calls that carried
        |no consumer are excluded. `app_name` and `developer_email` are empty when the consumer
        |row no longer exists.
        |
        |require CanReadMetrics role
        |
        |Should be able to filter on the following fields
        |
        |eg: /management/metrics/top-consumers?from_date=$DateWithMsExampleString&to_date=$DateWithMsExampleString&limit=50
        |
        |1 from_date (defaults to just inside the metrics stable boundary, i.e. a few minutes ago) eg:from_date=$DateWithMsExampleString
        |
        |2 to_date (defaults to a far-future date, i.e. no upper bound) eg:to_date=$DateWithMsExampleString
        |
        |3 consumer_id  (if null ignore)
        |
        |4 user_id (if null ignore)
        |
        |5 anon (if null ignore) only support two value : true (return where user_id is null) or false (return where user_id is not null)
        |
        |6 url (if null ignore), note: can not contain '&'.
        |
        |7 app_name (if null ignore)
        |
        |8 implemented_by_partial_function (if null ignore)
        |
        |9 implemented_in_version (if null ignore)
        |
        |10 verb (if null ignore)
        |
        |11 correlation_id (if null ignore)
        |
        |12 limit (defaults to 50) eg: limit=200
        |
      """.stripMargin,
      EmptyBody,
      JSONFactory700.TopConsumersJsonV700(List(
        JSONFactory700.TopConsumerJsonV700(1000, "7uy8a7e4-6d02-40e3-a129-0b2bf89de8uh", "API-EXPLORER", "developer@example.com"),
        JSONFactory700.TopConsumerJsonV700(250, "8uy8a7e4-6d02-40e3-a129-0b2bf89de8uh", "API-Manager", "manager@example.com")
      )),
      List(
        $AuthenticatedUserIsRequired,
        UserHasMissingRoles,
        InvalidFilterParameterFormat,
        GetTopConsumersError,
        UnknownError
      ),
      apiTagMetric :: apiTagApi :: Nil,
      Some(canReadMetrics :: Nil),
      http4sPartialFunction = Some(getTopConsumers)
    )

    // ─── getConsumerLastCalls ─────────────────────────────────────────────────────
    // Read from Redis only (code.metrics.ConsumerLastCall), so it costs one HGETALL whatever the
    // metric table holds. Without Redis the list is empty rather than an error.

    val getConsumerLastCalls: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "metrics" / "consumer-last-calls" =>
        EndpointHelpers.withUser(req) { (_, _) =>
          Future {
            val lastCalls =
              try code.metrics.ConsumerLastCall.getAll()
              catch {
                case scala.util.control.NonFatal(e) =>
                  logger.warn(s"getConsumerLastCalls says: Redis read failed: ${e.getMessage}")
                  code.metrics.ConsumerLastCall.LastCalls(None, Map.empty)
              }
            JSONFactory700.createConsumerLastCallsJsonV700(lastCalls)
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getConsumerLastCalls),
      "GET",
      "/management/metrics/consumer-last-calls",
      "Get Consumer Last Calls",
      s"""When each Consumer last called the API, most recent first.
        |
        |Kept in Redis, not in the metric table, so it is cheap to read for every Consumer at once. Each node records a
        |Consumer at most once a minute, so `last_call_at` can be up to a minute early. The data is lost when Redis
        |restarts: `tracked_since` is when recording began, and a Consumer that is not listed has made no call since then.
        |`tracked_since` is null when nothing has been recorded yet, or Redis is not available.
        |
        |Recorded whether or not `write_metrics` is on.
        |
        |${userAuthenticationMessage(true)}
        |""".stripMargin,
      EmptyBody,
      JSONFactory700.consumerLastCallsJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      apiTagMetric :: apiTagConsumer :: Nil,
      Some(canReadMetrics :: Nil),
      http4sPartialFunction = Some(getConsumerLastCalls)
    )

    // ── Trading Endpoints ──────────────────────────────────────────────────

    // Route: POST /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/trading/offers
    val createTradingOffer: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "trading" / "offers" =>
        EndpointHelpers.withUserAndBodyCreated[JSONFactory700.CreateOfferRequestJson, JSONFactory700.TradingOfferJson](req) { (user, createOfferJson, cc) =>
          for {
            // Validate offer_type
            _ <- Helper.booleanToFuture(
              failMsg = InvalidOfferType,
              failCode = 400,
              cc = Some(cc)
            )(createOfferJson.offer_type == "BUY" || createOfferJson.offer_type == "SELL")

            // Validate asset_amount
            _ <- Helper.booleanToFuture(
              failMsg = InvalidTradingAmount,
              failCode = 400,
              cc = Some(cc)
            )(createOfferJson.asset_amount > 0)

            // Validate price_amount
            _ <- Helper.booleanToFuture(
              failMsg = InvalidTradingAmount,
              failCode = 400,
              cc = Some(cc)
            )(createOfferJson.price_amount > 0)

            // Invoke connector
            (offer, callContext) <- NewStyle.function.createTradingOffer(
              BankId(bankId),
              AccountId(accountId),
              createOfferJson.offer_type,
              createOfferJson.asset_code,
              createOfferJson.asset_amount,
              createOfferJson.price_currency,
              createOfferJson.price_amount,
              createOfferJson.settlement_account_id,
              Some(cc)
            )
          } yield JSONFactory700.createTradingOfferJson(offer)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createTradingOffer),
      "POST",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/trading/offers",
      "Create Trading Offer",
      """**WORK IN PROGRESS**
        |
        |Create a new trading offer to buy or sell digital assets.
        |
        |The offer will be matched against existing offers in the order book.
        |The offer_id is automatically generated as a UUID.
        |
        |Authentication is required.""",
      JSONFactory700.CreateOfferRequestJson(
        offer_type = "BUY",
        asset_code = "OGCR",
        asset_amount = BigDecimal("100.00"),
        price_currency = "EUR",
        price_amount = BigDecimal("1.50"),
        settlement_account_id = "settlement-account-123"
      ),
      JSONFactory700.TradingOfferJson(
        offer_id = "550e8400-e29b-41d4-a716-446655440000",
        status = "active",
        offer_details = JSONFactory700.OfferDetailsJson(
          offer_type = "BUY",
          asset_code = "OGCR",
          asset_amount = BigDecimal("100.00"),
          price_currency = "EUR",
          price_amount = BigDecimal("1.50"),
          settlement_account_id = "settlement-account-123",
          expiry_datetime = None,
          minimum_fill = None
        ),
        account_info = JSONFactory700.AccountInfoJson(
          bank_id = "gh.29.uk",
          account_id = "8ca8a7e4-6d02-48e3-a029-0b2bf89de9f0",
          view_id = "owner"
        ),
        executions = List.empty,
        user_id = "user-abc-123",
        consent_id = None,
        created_at = "2026-04-15T10:30:00Z",
        updated_at = "2026-04-15T10:30:00Z"
      ),
      List(InvalidJsonFormat, InvalidOfferType, InvalidTradingAmount, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
      apiTagTrading :: apiTagTrade :: Nil,
      http4sPartialFunction = Some(createTradingOffer)
    )

    // Route: GET /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/trading/offers/OFFER_ID
    val getTradingOffer: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "trading" / "offers" / offerId =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            // Invoke connector
            (offer, callContext) <- NewStyle.function.getTradingOffer(offerId, Some(cc))
          } yield JSONFactory700.createTradingOfferJson(offer)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getTradingOffer),
      "GET",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/trading/offers/OFFER_ID",
      "Get Trading Offer",
      """**WORK IN PROGRESS**
        |
        |Get details of a specific trading offer including execution history.
        |
        |Authentication is required.""",
      EmptyBody,
      JSONFactory700.TradingOfferJson(
        offer_id = "550e8400-e29b-41d4-a716-446655440000",
        status = "active",
        offer_details = JSONFactory700.OfferDetailsJson(
          offer_type = "BUY",
          asset_code = "OGCR",
          asset_amount = BigDecimal("100.00"),
          price_currency = "EUR",
          price_amount = BigDecimal("1.50"),
          settlement_account_id = "settlement-account-123",
          expiry_datetime = None,
          minimum_fill = None
        ),
        account_info = JSONFactory700.AccountInfoJson(
          bank_id = "gh.29.uk",
          account_id = "8ca8a7e4-6d02-48e3-a029-0b2bf89de9f0",
          view_id = "owner"
        ),
        executions = List.empty,
        user_id = "user-abc-123",
        consent_id = None,
        created_at = "2026-04-15T10:30:00Z",
        updated_at = "2026-04-15T10:30:00Z"
      ),
      List(OfferNotFound, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
      apiTagTrading :: apiTagTrade :: Nil,
      http4sPartialFunction = Some(getTradingOffer)
    )

    // Route: GET /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/trading/offers
    val getTradingOffers: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "trading" / "offers" =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          // Extract query parameters
          val status = req.uri.query.params.get("status")
          val offerType = req.uri.query.params.get("offer_type")

          for {
            // Invoke connector
            (offers, callContext) <- NewStyle.function.getTradingOffers(
              BankId(bankId),
              AccountId(accountId),
              status,
              offerType,
              Some(cc)
            )
          } yield {
            // Convert to JSON
            val offersJson = offers.map(JSONFactory700.createTradingOfferJson)
            JSONFactory700.TradingOffersJson(offersJson)
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getTradingOffers),
      "GET",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/trading/offers",
      "Get Trading Offers",
      """**WORK IN PROGRESS**
        |
        |Get a list of trading offers for a specific account.
        |
        |Optional query parameters:
        |- status: Filter by offer status (e.g., "active", "cancelled", "filled", "expired")
        |- offer_type: Filter by offer type ("BUY" or "SELL")
        |
        |Results are sorted by creation date (most recent first).
        |
        |Authentication is required.""",
      EmptyBody,
      JSONFactory700.TradingOffersJson(
        offers = List(
          JSONFactory700.TradingOfferJson(
            offer_id = "550e8400-e29b-41d4-a716-446655440000",
            status = "active",
            offer_details = JSONFactory700.OfferDetailsJson(
              offer_type = "BUY",
              asset_code = "OGCR",
              asset_amount = BigDecimal("100.00"),
              price_currency = "EUR",
              price_amount = BigDecimal("1.50"),
              settlement_account_id = "settlement-account-123",
              expiry_datetime = None,
              minimum_fill = None
            ),
            account_info = JSONFactory700.AccountInfoJson(
              bank_id = "gh.29.uk",
              account_id = "8ca8a7e4-6d02-48e3-a029-0b2bf89de9f0",
              view_id = "owner"
            ),
            executions = List.empty,
            user_id = "user-abc-123",
            consent_id = None,
            created_at = "2026-04-15T10:30:00Z",
            updated_at = "2026-04-15T10:30:00Z"
          )
        )
      ),
      List($AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
      apiTagTrading :: apiTagTrade :: Nil,
      http4sPartialFunction = Some(getTradingOffers)
    )

    // Route: DELETE /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/trading/offers/OFFER_ID
    val cancelTradingOffer: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "trading" / "offers" / offerId =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            // Invoke connector
            (offer, callContext) <- NewStyle.function.cancelTradingOffer(offerId, Some(cc))
          } yield JSONFactory700.createCancelOfferResponseJson(offer)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(cancelTradingOffer),
      "DELETE",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/trading/offers/OFFER_ID",
      "Cancel Trading Offer",
      """**WORK IN PROGRESS**
        |
        |Cancel an active trading offer.
        |
        |This operation is idempotent - canceling an already-cancelled offer returns success.
        |
        |Authentication is required.""",
      EmptyBody,
      JSONFactory700.CancelOfferResponseJson(
        offer_id = "550e8400-e29b-41d4-a716-446655440000",
        status = "cancelled"
      ),
      List(OfferNotFound, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
      apiTagTrading :: apiTagTrade :: Nil,
      http4sPartialFunction = Some(cancelTradingOffer)
    )


    // ── End Phase 1 batch 2 ──────────────────────────────────────────────────

    // ── Market Endpoints (Phase 2) ─────────────────────────────────────────

    // Route: POST /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/orders
    val createMarketOrder: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "market" / "orders" =>
        EndpointHelpers.withUserAndBodyCreated[JSONFactory700.CreateMarketOrderRequestJson, JSONFactory700.MarketOrderJson](req) { (user, createOrderJson, cc) =>
          for {
            // Validate bank and account
            (_, callContext) <- NewStyle.function.getBankAccount(BankId(bankId), AccountId(accountId), Some(cc))

            // Validate side
            _ <- Helper.booleanToFuture(
              failMsg = InvalidOrderSide,
              failCode = 400,
              cc = callContext
            )(createOrderJson.side == "BUY" || createOrderJson.side == "SELL")

            // Validate price
            _ <- Helper.booleanToFuture(
              failMsg = InvalidTradingAmount,
              failCode = 400,
              cc = callContext
            )(createOrderJson.price > 0)

            // Validate quantity
            _ <- Helper.booleanToFuture(
              failMsg = InvalidTradingAmount,
              failCode = 400,
              cc = callContext
            )(createOrderJson.quantity > 0)

            // the caller must have this view on the settlement account too
            _ <- Helper.booleanToFuture(
              failMsg = s"$BankAccountNotFound Current BankId is $bankId and Current AccountId is ${createOrderJson.settlement_account_id}",
              failCode = 404,
              cc = callContext
            )(APIUtil.checkViewAccessAndReturnView(
              ViewId(viewId),
              BankIdAccountId(BankId(bankId), AccountId(createOrderJson.settlement_account_id)),
              Some(user),
              callContext
            ).isDefined)

            // Invoke connector
            (order, callContext2) <- NewStyle.function.createMarketOrder(
              BankId(bankId),
              AccountId(accountId),
              createOrderJson.side,
              createOrderJson.price,
              createOrderJson.quantity,
              createOrderJson.settlement_account_id,
              callContext
            )
          } yield JSONFactory700.createMarketOrderJson(order)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createMarketOrder),
      "POST",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/orders",
      "Create Market Order",
      """**WORK IN PROGRESS**
        |
        |Create a new market order to buy or sell assets.
        |
        |The order will be matched against existing orders in the order book.
        |The order_id is automatically generated as a UUID.
        |Each request creates a new order with a unique order_id.
        |
        |Authentication is required.""",
      JSONFactory700.CreateMarketOrderRequestJson(
        side = "BUY",
        price = BigDecimal("25.0"),
        quantity = BigDecimal("10.0"),
        settlement_account_id = "buyer-fiat-account"
      ),
      JSONFactory700.MarketOrderJson(
        order_id = "550e8400-e29b-41d4-a716-446655440000",
        side = "BUY",
        price = BigDecimal("25.0"),
        quantity = BigDecimal("10.0"),
        account_id = "buyer-fiat-account",
        status = "active",
        user_id = "user-abc-123",
        consent_id = None,
        created_at = "2026-04-16T00:30:00Z",
        updated_at = "2026-04-16T00:30:00Z"
      ),
      List(InvalidJsonFormat, InvalidOrderSide, InvalidTradingAmount, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
      apiTagTrading :: apiTagMarket :: Nil,
      http4sPartialFunction = Some(createMarketOrder)
    )

    // Route: GET /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/orders/ORDER_ID
    val getMarketOrder: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "market" / "orders" / orderId =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            // Validate bank and account
            (_, callContext) <- NewStyle.function.getBankAccount(BankId(bankId), AccountId(accountId), Some(cc))

            // Get order
            (order, callContext2) <- NewStyle.function.getMarketOrder(
              BankId(bankId),
              AccountId(accountId),
              orderId,
              callContext
            )
          } yield JSONFactory700.createMarketOrderJson(order)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getMarketOrder),
      "GET",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/orders/ORDER_ID",
      "Get Market Order",
      """**WORK IN PROGRESS**
        |
        |Get details of a specific market order.
        |
        |Authentication is required.""",
      EmptyBody,
      JSONFactory700.MarketOrderJson(
        order_id = "550e8400-e29b-41d4-a716-446655440000",
        side = "BUY",
        price = BigDecimal("25.0"),
        quantity = BigDecimal("10.0"),
        account_id = "buyer-fiat-account",
        status = "active",
        user_id = "user-abc-123",
        consent_id = None,
        created_at = "2026-04-16T00:30:00Z",
        updated_at = "2026-04-16T00:30:00Z"
      ),
      List(OrderNotFound, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
      apiTagTrading :: apiTagMarket :: Nil,
      http4sPartialFunction = Some(getMarketOrder)
    )

    // Route: DELETE /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/orders/ORDER_ID
    val cancelMarketOrder: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "market" / "orders" / orderId =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            // Validate bank and account
            (_, callContext) <- NewStyle.function.getBankAccount(BankId(bankId), AccountId(accountId), Some(cc))

            // Cancel order
            (order, callContext2) <- NewStyle.function.cancelMarketOrder(
              BankId(bankId),
              AccountId(accountId),
              orderId,
              callContext
            )
          } yield JSONFactory700.createMarketOrderJson(order)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(cancelMarketOrder),
      "DELETE",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/orders/ORDER_ID",
      "Cancel Market Order",
      """**WORK IN PROGRESS**
        |
        |Cancel an active market order.
        |
        |This operation is idempotent - canceling an already-cancelled order returns success.
        |
        |Authentication is required.""",
      EmptyBody,
      JSONFactory700.MarketOrderJson(
        order_id = "550e8400-e29b-41d4-a716-446655440000",
        side = "BUY",
        price = BigDecimal("25.0"),
        quantity = BigDecimal("10.0"),
        account_id = "buyer-fiat-account",
        status = "cancelled",
        user_id = "user-abc-123",
        consent_id = None,
        created_at = "2026-04-16T00:30:00Z",
        updated_at = "2026-04-16T00:35:00Z"
      ),
      List(OrderNotFound, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
      apiTagTrading :: apiTagMarket :: Nil,
      http4sPartialFunction = Some(cancelMarketOrder)
    )

    // Route: POST /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/matches
    val createMarketMatch: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "market" / "matches" =>
        EndpointHelpers.withUserAndBodyCreated[JSONFactory700.CreateMarketMatchRequestJson, JSONFactory700.MarketMatchJson](req) { (user, createMatchJson, cc) =>
          for {
            // Validate bank and account
            (_, callContext) <- NewStyle.function.getBankAccount(BankId(bankId), AccountId(accountId), Some(cc))

            // Validate amount
            _ <- Helper.booleanToFuture(
              failMsg = InvalidMatchParameters,
              failCode = 400,
              cc = callContext
            )(createMatchJson.amount > 0)

            // Validate price
            _ <- Helper.booleanToFuture(
              failMsg = InvalidMatchParameters,
              failCode = 400,
              cc = callContext
            )(createMatchJson.price > 0)

            // only an order of the account in the path can be matched from it
            _ <- NewStyle.function.getMarketOrder(BankId(bankId), AccountId(accountId), createMatchJson.order_id, callContext)

            // Invoke connector
            (matchResult, callContext2) <- NewStyle.function.createMarketMatch(
              BankId(bankId),
              AccountId(accountId),
              createMatchJson.order_id,
              createMatchJson.counter_order_id,
              createMatchJson.amount,
              createMatchJson.price,
              callContext
            )
          } yield JSONFactory700.createMarketMatchJson(matchResult)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createMarketMatch),
      "POST",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/matches",
      "Create Market Match",
      """**WORK IN PROGRESS**
        |
        |Create a match between two market orders.
        |
        |This creates a MarketMatch and automatically generates a corresponding MarketTrade.
        |
        |Authentication is required.""",
      JSONFactory700.CreateMarketMatchRequestJson(
        order_id = "order-123",
        counter_order_id = "order-456",
        amount = BigDecimal("5.0"),
        price = BigDecimal("25.0")
      ),
      JSONFactory700.MarketMatchJson(
        match_id = "match-789",
        order_id = "order-123",
        counter_order_id = "order-456",
        amount = BigDecimal("5.0"),
        price = BigDecimal("25.0"),
        user_id = "user-abc-123",
        consent_id = None,
        created_at = "2026-04-16T00:40:00Z"
      ),
      List(InvalidJsonFormat, InvalidMatchParameters, OrderNotFound, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
      apiTagTrading :: apiTagMarket :: Nil,
      http4sPartialFunction = Some(createMarketMatch)
    )

    // Route: GET /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/trades/TRADE_ID
    val getMarketTrade: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "market" / "trades" / tradeId =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            // Validate bank and account
            (_, callContext) <- NewStyle.function.getBankAccount(BankId(bankId), AccountId(accountId), Some(cc))

            // Get trade
            (trade, callContext2) <- NewStyle.function.getMarketTrade(
              BankId(bankId),
              AccountId(accountId),
              tradeId,
              callContext
            )
          } yield JSONFactory700.createMarketTradeJson(trade)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getMarketTrade),
      "GET",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/trades/TRADE_ID",
      "Get Market Trade",
      """**WORK IN PROGRESS**
        |
        |Get details of a specific market trade.
        |
        |Authentication is required.""",
      EmptyBody,
      JSONFactory700.MarketTradeJson(
        trade_id = "trade-789",
        buy_order_id = "order-123",
        sell_order_id = "order-456",
        amount = BigDecimal("5.0"),
        price = BigDecimal("25.0"),
        status = "pending",
        user_id = "user-abc-123",
        consent_id = None,
        created_at = "2026-04-16T00:40:00Z"
      ),
      List(TradeNotFound, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
      apiTagTrading :: apiTagMarket :: Nil,
      http4sPartialFunction = Some(getMarketTrade)
    )

    // Route: POST /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/settlements
    val requestSettlement: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "market" / "settlements" =>
        EndpointHelpers.withUserAndBodyCreated[JSONFactory700.RequestSettlementJson, JSONFactory700.SettlementJson](req) { (user, requestJson, cc) =>
          for {
            // Validate bank and account
            (_, callContext) <- NewStyle.function.getBankAccount(BankId(bankId), AccountId(accountId), Some(cc))

            // Look up the trade; a missing one is refused below as not found
            (tradeBox, _) <- BankConnector.connector.vend.getMarketTrade(BankId(bankId), AccountId(accountId), requestJson.trade_id, callContext)

            // the trade belongs to the account in the path when its buy or sell order does (getMarketOrder only finds orders of that account)
            tradeIsOfThisAccount <- tradeBox match {
              case Full(trade) =>
                Future.sequence(List(trade.buyOrderId, trade.sellOrderId).map(orderId =>
                  BankConnector.connector.vend.getMarketOrder(BankId(bankId), AccountId(accountId), orderId, callContext).map(_._1.isDefined)
                )).map(_.contains(true))
              case _ => Future.successful(false)
            }

            // the trade must exist and be of the account in the path, else anyone with a view on one account settles any trade
            _ <- Helper.booleanToFuture(
              failMsg = TradeNotFound,
              failCode = 404,
              cc = callContext
            )(tradeIsOfThisAccount)

            // Invoke connector
            (settlement, callContext2) <- NewStyle.function.requestSettlement(
              BankId(bankId),
              AccountId(accountId),
              requestJson.trade_id,
              requestJson.step,
              callContext
            )
          } yield JSONFactory700.createSettlementJson(settlement)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(requestSettlement),
      "POST",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/settlements",
      "Request Settlement",
      """**WORK IN PROGRESS**
        |
        |Request settlement for a completed trade.
        |
        |Authentication is required.""",
      JSONFactory700.RequestSettlementJson(
        trade_id = "trade-789",
        step = Some("step1")
      ),
      JSONFactory700.SettlementJson(
        settlement_id = "settlement-101",
        trade_id = "trade-789",
        step = Some("step1"),
        status = "pending",
        user_id = "user-abc-123",
        consent_id = None,
        created_at = "2026-04-16T00:45:00Z",
        completed_at = None
      ),
      // TradeNotFound: the trade_id is unknown or no side of the trade is an order of the account in the path
      List(InvalidJsonFormat, TradeNotFound, SettlementFailed, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
      apiTagTrading :: apiTagMarket :: Nil,
      http4sPartialFunction = Some(requestSettlement)
    )

    // Route: POST /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/deposits
//    val notifyDeposit: HttpRoutes[IO] = HttpRoutes.of[IO] {
//      case req @ POST -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "market" / "deposits" =>
//        EndpointHelpers.withUserAndBodyCreated[JSONFactory700.NotifyDepositJson, JSONFactory700.DepositJson](req) { (user, depositJson, cc) =>
//          for {
//            // Validate bank and account
//            (_, callContext) <- NewStyle.function.getBankAccount(BankId(bankId), AccountId(accountId), Some(cc))
//
//            // Validate amount
//            _ <- Helper.booleanToFuture(
//              failMsg = InvalidTradingAmount,
//              failCode = 400,
//              cc = callContext
//            )(depositJson.amount > 0)
//
//            // Validate confirmations
//            _ <- Helper.booleanToFuture(
//              failMsg = InvalidMatchParameters,
//              failCode = 400,
//              cc = callContext
//            )(depositJson.confirmations >= 0)
//
//            // Invoke connector
//            (deposit, callContext2) <- NewStyle.function.notifyDeposit(
//              BankId(bankId),
//              AccountId(accountId),
//              depositJson.tx_hash,
//              depositJson.from,
//              depositJson.to,
//              depositJson.amount,
//              depositJson.confirmations,
//              12,  // Ethereum mainnet standard: 12 confirmations required
//              callContext
//            )
//          } yield JSONFactory700.createDepositJson(deposit)
//        }
//    }
//
//    resourceDocs += ResourceDoc(
//      null,
//      implementedInApiVersion,
//      nameOf(notifyDeposit),
//      "POST",
//      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/deposits",
//      "Notify Deposit",
//      """**WORK IN PROGRESS**
//        |
//        |Record a blockchain deposit notification.
//        |
//        |Authentication is required.""",
//      JSONFactory700.NotifyDepositJson(
//        tx_hash = "0x123abc",
//        from = "0xsender",
//        to = "0xreceiver",
//        amount = BigDecimal("100.0"),
//        confirmations = 6
//      ),
//      JSONFactory700.DepositJson(
//        deposit_id = "deposit-202",
//        tx_hash = "0x123abc",
//        from = "0xsender",
//        to = "0xreceiver",
//        amount = BigDecimal("100.0"),
//        confirmations = 6,
//        required_confirmations = 12,
//        status = "pending",
//        nonce = Some(123456L),
//        gas_used = Some(21000L),
//        error_message = None,
//        user_id = "user-abc-123",
//        consent_id = None,
//        created_at = "2026-04-16T00:50:00Z"
//      ),
//      List(InvalidJsonFormat, InvalidTradingAmount, InvalidMatchParameters, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
//      apiTagTrading :: apiTagMarket :: Nil,
//      http4sPartialFunction = Some(notifyDeposit)
//    )

    // Route: POST /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/withdrawals
    // Off: moving funds out should go through transaction requests instead
//    val requestWithdrawal: Http4sRoute = Http4sRoute {
//      case req @ POST -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "market" / "withdrawals" =>
//        EndpointHelpers.withUserAndBodyCreated[JSONFactory700.RequestWithdrawalJson, JSONFactory700.WithdrawalJson](req) { (user, withdrawalJson, cc) =>
//          for {
//            // Validate bank and account
//            (_, callContext) <- NewStyle.function.getBankAccount(BankId(bankId), AccountId(accountId), Some(cc))
//
//            // Validate amount
//            _ <- Helper.booleanToFuture(
//              failMsg = InvalidTradingAmount,
//              failCode = 400,
//              cc = callContext
//            )(withdrawalJson.amount > 0)
//
//            // Invoke connector
//            (withdrawal, callContext2) <- NewStyle.function.requestWithdrawal(
//              BankId(bankId),
//              AccountId(accountId),
//              withdrawalJson.settlement_account_id,
//              withdrawalJson.amount,
//              withdrawalJson.address,
//              12,  // Ethereum mainnet standard: 12 confirmations required
//              callContext
//            )
//          } yield JSONFactory700.createWithdrawalJson(withdrawal)
//        }
//    }
//
//    resourceDocs += ResourceDoc(
//      implementedInApiVersion,
//      nameOf(requestWithdrawal),
//      "POST",
//      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/withdrawals",
//      "Request Withdrawal",
//      """**WORK IN PROGRESS**
//        |
//        |Request a withdrawal to a blockchain address.
//        |
//        |The withdrawal_id is automatically generated as a UUID.
//        |Each request creates a new withdrawal with a unique withdrawal_id.
//        |
//        |Authentication is required.""",
//      JSONFactory700.RequestWithdrawalJson(
//        settlement_account_id = "account-123",
//        amount = BigDecimal("50.0"),
//        address = "0xdestination"
//      ),
//      JSONFactory700.WithdrawalJson(
//        withdrawal_id = "withdrawal-303",
//        account_id = "account-123",
//        amount = BigDecimal("50.0"),
//        address = "0xdestination",
//        status = "pending",
//        tx_hash = None,
//        confirmations = None,
//        required_confirmations = 12,
//        nonce = None,
//        gas_used = None,
//        error_message = None,
//        user_id = "user-abc-123",
//        consent_id = None,
//        created_at = "2026-04-16T00:55:00Z"
//      ),
//      List(InvalidJsonFormat, InvalidTradingAmount, WithdrawalFailed, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
//      apiTagTrading :: apiTagMarket :: Nil,
//      http4sPartialFunction = Some(requestWithdrawal)
//    )

//    // ── TCC Payment Authorization Endpoints (Phase 3 - P3) ─────────────────
//
//    // Route: POST /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/payment-auths
//    val createPaymentAuth: HttpRoutes[IO] = HttpRoutes.of[IO] {
//      case req @ POST -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "market" / "payment-auths" =>
//        EndpointHelpers.withUserAndBodyCreated[JSONFactory700.CreatePaymentAuthRequestJson, JSONFactory700.PaymentAuthJson](req) { (user, createAuthJson, cc) =>
//          for {
//            // Validate bank and account
//            (_, callContext) <- NewStyle.function.getBankAccount(BankId(bankId), AccountId(accountId), Some(cc))
//
//            // Validate amount
//            _ <- Helper.booleanToFuture(
//              failMsg = InvalidTradingAmount,
//              failCode = 400,
//              cc = callContext
//            )(createAuthJson.amount_fiat > 0)
//
//            // Invoke connector to create payment authorization (PREAUTH state)
//            (auth, callContext2) <- NewStyle.function.createPaymentAuth(
//              BankId(bankId),
//              AccountId(accountId),
//              createAuthJson.trade_id,
//              createAuthJson.buyer_account_id,
//              createAuthJson.seller_account_id,
//              createAuthJson.amount_fiat,
//              createAuthJson.currency,
//              callContext
//            )
//          } yield JSONFactory700.createPaymentAuthJson(auth)
//        }
//    }
//
//    resourceDocs += ResourceDoc(
//      null,
//      implementedInApiVersion,
//      nameOf(createPaymentAuth),
//      "POST",
//      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/payment-auths",
//      "Create Payment Authorization (TCC Preauth)",
//      """**WORK IN PROGRESS**
//        |
//        |Create a payment authorization for a trade settlement using the Try-Confirm-Cancel (TCC) pattern.
//        |
//        |This creates a PREAUTH state authorization that freezes funds for the trade.
//        |The auth_id is automatically generated as a UUID.
//        |
//        |TCC Flow:
//        |- PREAUTH: Funds are frozen (this endpoint)
//        |- CAPTURED: Funds are actually deducted (capture endpoint)
//        |- RELEASED: Funds are unfrozen/refunded (release endpoint)
//        |
//        |Authentication is required.""",
//      JSONFactory700.CreatePaymentAuthRequestJson(
//        trade_id = "trade-789",
//        buyer_account_id = "buyer-account-456",
//        seller_account_id = "seller-account-789",
//        amount_fiat = BigDecimal("1000.0"),
//        currency = "EUR"
//      ),
//      JSONFactory700.PaymentAuthJson(
//        auth_id = "auth-101",
//        trade_id = "trade-789",
//        buyer_account_id = "buyer-account-456",
//        seller_account_id = "seller-account-789",
//        amount_fiat = BigDecimal("1000.0"),
//        currency = "EUR",
//        state = "PREAUTH",
//        hold_id = None,
//        error_message = None,
//        user_id = "user-abc-123",
//        consent_id = None,
//        created_at = "2026-04-17T10:00:00Z",
//        updated_at = "2026-04-17T10:00:00Z"
//      ),
//      List(InvalidJsonFormat, InvalidTradingAmount, CreatePaymentAuthError, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
//      apiTagTrading :: apiTagMarket :: Nil,
//      http4sPartialFunction = Some(createPaymentAuth)
//    )
//
//    // Route: POST /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/payment-auths/AUTH_ID/capture
//    val capturePaymentAuth: HttpRoutes[IO] = HttpRoutes.of[IO] {
//      case req @ POST -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "market" / "payment-auths" / authId / "capture" =>
//        EndpointHelpers.withUser(req) { (user, cc) =>
//          for {
//            // Validate bank and account
//            (_, callContext) <- NewStyle.function.getBankAccount(BankId(bankId), AccountId(accountId), Some(cc))
//
//            // Invoke connector to capture payment (PREAUTH → CAPTURED)
//            (auth, callContext2) <- NewStyle.function.capturePaymentAuth(
//              BankId(bankId),
//              AccountId(accountId),
//              authId,
//              callContext
//            )
//          } yield JSONFactory700.createPaymentAuthJson(auth)
//        }
//    }
//
//    resourceDocs += ResourceDoc(
//      null,
//      implementedInApiVersion,
//      nameOf(capturePaymentAuth),
//      "POST",
//      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/payment-auths/AUTH_ID/capture",
//      "Capture Payment Authorization (TCC Confirm)",
//      """**WORK IN PROGRESS**
//        |
//        |Capture a payment authorization to complete the trade settlement.
//        |
//        |This transitions the authorization from PREAUTH to CAPTURED state.
//        |Funds are actually deducted from the buyer's account.
//        |
//        |Only PREAUTH state authorizations can be captured.
//        |
//        |Authentication is required.""",
//      EmptyBody,
//      JSONFactory700.PaymentAuthJson(
//        auth_id = "auth-101",
//        trade_id = "trade-789",
//        buyer_account_id = "buyer-account-456",
//        seller_account_id = "seller-account-789",
//        amount_fiat = BigDecimal("1000.0"),
//        currency = "EUR",
//        state = "CAPTURED",
//        hold_id = None,
//        error_message = None,
//        user_id = "user-abc-123",
//        consent_id = None,
//        created_at = "2026-04-17T10:00:00Z",
//        updated_at = "2026-04-17T10:05:00Z"
//      ),
//      List(PaymentAuthNotFound, InvalidPaymentAuthState, PaymentAuthAlreadyCaptured, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
//      apiTagTrading :: apiTagMarket :: Nil,
//      http4sPartialFunction = Some(capturePaymentAuth)
//    )
//
//    // Route: POST /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/payment-auths/AUTH_ID/release
//    val releasePaymentAuth: HttpRoutes[IO] = HttpRoutes.of[IO] {
//      case req @ POST -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "market" / "payment-auths" / authId / "release" =>
//        EndpointHelpers.withUser(req) { (user, cc) =>
//          for {
//            // Validate bank and account
//            (_, callContext) <- NewStyle.function.getBankAccount(BankId(bankId), AccountId(accountId), Some(cc))
//
//            // Invoke connector to release payment (PREAUTH/CAPTURED → RELEASED)
//            (auth, callContext2) <- NewStyle.function.releasePaymentAuth(
//              BankId(bankId),
//              AccountId(accountId),
//              authId,
//              callContext
//            )
//          } yield JSONFactory700.createPaymentAuthJson(auth)
//        }
//    }
//
//    resourceDocs += ResourceDoc(
//      null,
//      implementedInApiVersion,
//      nameOf(releasePaymentAuth),
//      "POST",
//      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/payment-auths/AUTH_ID/release",
//      "Release Payment Authorization (TCC Cancel)",
//      """**WORK IN PROGRESS**
//        |
//        |Release a payment authorization to cancel the trade settlement.
//        |
//        |This transitions the authorization to RELEASED state.
//        |Frozen funds are unfrozen (if PREAUTH) or refunded (if CAPTURED).
//        |
//        |Both PREAUTH and CAPTURED state authorizations can be released.
//        |
//        |Authentication is required.""",
//      EmptyBody,
//      JSONFactory700.PaymentAuthJson(
//        auth_id = "auth-101",
//        trade_id = "trade-789",
//        buyer_account_id = "buyer-account-456",
//        seller_account_id = "seller-account-789",
//        amount_fiat = BigDecimal("1000.0"),
//        currency = "EUR",
//        state = "RELEASED",
//        hold_id = None,
//        error_message = None,
//        user_id = "user-abc-123",
//        consent_id = None,
//        created_at = "2026-04-17T10:00:00Z",
//        updated_at = "2026-04-17T10:10:00Z"
//      ),
//      List(PaymentAuthNotFound, InvalidPaymentAuthState, PaymentAuthAlreadyReleased, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
//      apiTagTrading :: apiTagMarket :: Nil,
//      http4sPartialFunction = Some(releasePaymentAuth)
//    )
//
//    // Route: GET /obp/v7.0.0/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/payment-auths/AUTH_ID
//    val getPaymentAuth: HttpRoutes[IO] = HttpRoutes.of[IO] {
//      case req @ GET -> `prefixPath` / "banks" / bankId / "accounts" / accountId / "views" / viewId / "market" / "payment-auths" / authId =>
//        EndpointHelpers.withUser(req) { (user, cc) =>
//          for {
//            // Validate bank and account
//            (_, callContext) <- NewStyle.function.getBankAccount(BankId(bankId), AccountId(accountId), Some(cc))
//
//            // Invoke connector to get payment authorization
//            (auth, callContext2) <- NewStyle.function.getPaymentAuth(
//              BankId(bankId),
//              AccountId(accountId),
//              authId,
//              callContext
//            )
//          } yield JSONFactory700.createPaymentAuthJson(auth)
//        }
//    }
//
//    resourceDocs += ResourceDoc(
//      null,
//      implementedInApiVersion,
//      nameOf(getPaymentAuth),
//      "GET",
//      "/banks/BANK_ID/accounts/ACCOUNT_ID/views/VIEW_ID/market/payment-auths/AUTH_ID",
//      "Get Payment Authorization",
//      """**WORK IN PROGRESS**
//        |
//        |Get details of a payment authorization.
//        |
//        |Returns the current state and details of the authorization.
//        |
//        |Authentication is required.""",
//      EmptyBody,
//      JSONFactory700.PaymentAuthJson(
//        auth_id = "auth-101",
//        trade_id = "trade-789",
//        buyer_account_id = "buyer-account-456",
//        seller_account_id = "seller-account-789",
//        amount_fiat = BigDecimal("1000.0"),
//        currency = "EUR",
//        state = "PREAUTH",
//        hold_id = None,
//        error_message = None,
//        user_id = "user-abc-123",
//        consent_id = None,
//        created_at = "2026-04-17T10:00:00Z",
//        updated_at = "2026-04-17T10:00:00Z"
//      ),
//      List(PaymentAuthNotFound, $AuthenticatedUserIsRequired, $BankNotFound, $BankAccountNotFound, UnknownError),
//      apiTagTrading :: apiTagMarket :: Nil,
//      http4sPartialFunction = Some(getPaymentAuth)
//    )

    // ── End Market Endpoints (Phase 2) ─────────────────────────────────────

    // ── Phase 1 batch 3 — system endpoints ──────────────────────────────────

    // ── End Phase 1 batch 3 ──────────────────────────────────────────────────

    // ── Test email (self) ─────────────────────────────────────────────────────
    // POST /management/self-test-emails — send a test email to the authenticated
    // user's own address. Useful for admins to verify SMTP configuration (host,
    // port, TLS, credentials, sender address) end-to-end without needing a
    // real-world trigger such as signup or password reset.
    //
    // Recipient is always the caller's emailAddress (not a body parameter): keeps
    // the DoS surface to "spam yourself", and the role gate (canCreateTestEmail)
    // restricts it further to trusted operators.

    val createTestEmail: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "self-test-emails" =>
        EndpointHelpers.executeFutureCreated(req) {
          implicit val cc: CallContext = req.callContext
          val user = cc.user.openOrThrowException(AuthenticatedUserIsRequired)
          val toAddress = Option(user.emailAddress).getOrElse("")
          val fromAddress = AuthUser.emailFrom
          val portalUrlBox = APIUtil.getPropsValue("portal_external_url")
          val subject = s"OBP test email from ${Constant.HostName}"
          val body =
            s"""Hello ${user.name},
               |
               |This is a test email sent from ${Constant.HostName} at ${java.time.Instant.now()}.
               |
               |If you received this, SMTP delivery from the OBP API server is working.
               |
               |Validation and password-reset links sent to users are built from:
               |  portal_external_url = ${portalUrlBox.getOrElse("(unset)")}
               |
               |Triggered by: ${user.userId}
               |""".stripMargin
          for {
            _ <- Helper.booleanToFuture(UserEmailAddressMissing, 400, Some(cc)) {
              toAddress.nonEmpty
            }
            // 503, not 500. The server is not broken -- it is not configured to do this, and a
            // 500 tells a caller with retry logic that the fault is transient. Neither of these
            // resolves without an operator editing props.
            _ <- Helper.booleanToFuture(
              s"$IncompleteServerConfiguration portal_external_url is not set — signup-validation and password-reset emails will not be delivered.",
              503, Some(cc)) {
              portalUrlBox.isDefined
            }
            _ <- Helper.booleanToFuture(
              s"$IncompleteServerConfiguration mail.users.userinfo.sender.address is still the default 'noreply@example.com' — most SMTP servers will reject this From address.",
              503, Some(cc)) {
              fromAddress != "noreply@example.com"
            }
            sendOutcome <- Future {
              CommonsEmailWrapper.sendTextEmailEither(
                CommonsEmailWrapper.EmailContent(
                  from = fromAddress,
                  to = List(toAddress),
                  subject = subject,
                  textContent = Some(body)
                )
              )
            }
            messageId <- sendOutcome match {
              case Right(id) => Future.successful(id)
              case Left(e) =>
                val (errMsg, status) = classifySmtpException(e)
                Helper.booleanToFuture(errMsg, status, Some(cc)) { false }.map(_ => "")
            }
          } yield JSONFactory700.TestEmailResponseJsonV700(
            to = toAddress,
            from = fromAddress,
            subject = subject,
            message_id = messageId
          )
        }
    }

    // Walk the exception chain and map the most specific known cause to a
    // dedicated OBP error code. Falls back to EmailSendingFailed for genuinely
    // unknown failures. Always appends the exception chain detail so the
    // operator sees the underlying server message (e.g. SMTP 535 from auth).
    private def classifySmtpException(e: Throwable): (String, Int) = {
      val chain = Iterator.iterate(e: Throwable)(_.getCause).takeWhile(_ != null).toList
      val detail = chain
        .map(t => s"${t.getClass.getSimpleName}: ${Option(t.getMessage).getOrElse("").take(200)}")
        .mkString(" -> ")
      val baseMsg = chain.collectFirst {
        case _: jakarta.mail.AuthenticationFailedException => SmtpAuthenticationFailed
        case _: jakarta.mail.SendFailedException           => SmtpRecipientRejected
        case _: javax.net.ssl.SSLException                 => SmtpTlsHandshakeFailed
        case _: java.net.UnknownHostException              => SmtpConnectionFailed
        case _: java.net.ConnectException                  => SmtpConnectionFailed
        case _: java.net.SocketTimeoutException            => SmtpConnectionFailed
        case _: jakarta.mail.MessagingException            => SmtpProtocolError
      }.getOrElse(EmailSendingFailed)
      (s"$baseMsg Detail: $detail", 500)
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createTestEmail),
      "POST",
      "/management/self-test-emails",
      "Send Self Test Email",
      """Send a test email to the authenticated user's own email address.
        |
        |Useful for admins to verify that emails sent during user signup, email
        |validation and password reset can actually be delivered. This endpoint uses
        |the same From address and the same SMTP path as those flows, so a successful
        |result here is a strong signal that those flows will work too.
        |
        |The From address comes from `AuthUser.emailFrom`, which reads the property
        |`mail.users.userinfo.sender.address`. The endpoint fails with 500 if this
        |is still the default `noreply@example.com`, because most SMTP servers will
        |reject that From address.
        |
        |The endpoint also fails with 500 if `portal_external_url` is not set,
        |because that property is required to build the links embedded in
        |signup-validation and password-reset emails. Without it, those flows
        |silently skip sending. The configured value (or `(unset)`) is included
        |in the body of the test email so the admin can confirm visually.
        |
        |The recipient is always the caller's own email address — there is no `to`
        |parameter. The role `CanCreateTestEmail` is required.
        |
        |Returns the recipient, sender, subject and the message-id assigned by the
        |SMTP server. If the email cannot be sent, returns 500 with the most
        |specific OBP error code for the underlying cause:
        |
        |- `$SmtpAuthenticationFailed` — credentials rejected by the SMTP server
        |- `$SmtpConnectionFailed` — TCP connect failed (host unreachable, port closed, timeout, DNS resolution failure)
        |- `$SmtpTlsHandshakeFailed` — STARTTLS/SSL handshake failed (protocol mismatch, untrusted certificate)
        |- `$SmtpRecipientRejected` — server accepted the connection but rejected the recipient, message, or From address
        |- `$SmtpProtocolError` — other Jakarta Mail protocol-level error
        |- `$EmailSendingFailed` — fallback when the underlying cause does not match any of the above
        |
        |In all cases the underlying exception chain (class name and message) is
        |appended after `Detail:` so the operator can diagnose without server logs.
        |""".stripMargin,
      EmptyBody,
      JSONFactory700.TestEmailResponseJsonV700(
        to = "alice@example.com",
        from = "noreply@openbankproject.com",
        subject = "OBP test email from openbankproject.com",
        message_id = "<abc123@smtp.example.com>"
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UserEmailAddressMissing, IncompleteServerConfiguration,
           SmtpAuthenticationFailed, SmtpConnectionFailed, SmtpTlsHandshakeFailed, SmtpRecipientRejected, SmtpProtocolError,
           EmailSendingFailed, UnknownError),
      apiTagEmail :: apiTagSystem :: Nil,
      Some(List(canCreateTestEmail)),
      http4sPartialFunction = Some(createTestEmail)
    )

    // ── Resend validation email (anonymous) ────────────────────────────────────
    // The signup flow at Http4s600.createUser may fail to deliver the validation
    // email (SMTP unreachable, recipient mailbox full, user typo). Without a way
    // to retry, the unvalidated user is stuck — they can't log in (validated=false
    // blocks auth) and the anonymous password-reset endpoint at /users/password-
    // reset-url filters validated=true so it can't help either. This endpoint
    // closes that gap.
    //
    // Anti-enumeration: always returns the same 201 message regardless of whether
    // the user exists, is already validated, the rate limit was hit, or the SMTP
    // send failed. All decisions are logged server-side only.
    //
    // Provider scoping: locked to Constant.localIdentityProvider. OIDC/SSO users
    // never use the email-validation flow (they're created already-validated on
    // first login) so widening the scope would only risk false matches.
    //
    // uniqueId reuse: deliberately does NOT rotate AuthUser.uniqueId. The same
    // validation JWT link is regenerated each call. This avoids the "user clicks
    // older email after a newer resend" race and also avoids invalidating any
    // pending password-reset link the same user might have outstanding.

    private val ResendValidationRateLimit = 3
    private val ResendValidationRateLimitWindowSeconds = 3600

    private def sha256HexLower(s: String): String = {
      val md = java.security.MessageDigest.getInstance("SHA-256")
      md.digest(s.getBytes("UTF-8")).map("%02x".format(_)).mkString
    }

    /** Per-key Redis counter. Returns (allowed, currentCount). Fails open if
     *  Redis is unreachable — losing the rate limit briefly is acceptable for
     *  this endpoint (downstream user-exists + validated=false checks bound the
     *  spam surface; the rate limit is defence-in-depth, not the only gate). */
    private def checkResendValidationRateLimit(emailLower: String): (Boolean, Long) = {
      val key = "resend-validation:" + sha256HexLower(emailLower)
      try {
        val ttl = Redis.use(code.api.JedisMethod.TTL, key).map(_.toLong)
        ttl match {
          case Some(-2) =>
            Redis.use(code.api.JedisMethod.SET, key, Some(ResendValidationRateLimitWindowSeconds), Some("1"))
            (true, 1L)
          case Some(t) if t > 0 =>
            val cnt = Redis.use(code.api.JedisMethod.INCR, key).map(_.toLong).getOrElse(1L)
            (cnt <= ResendValidationRateLimit, cnt)
          case _ =>
            Redis.use(code.api.JedisMethod.SET, key, Some(ResendValidationRateLimitWindowSeconds), Some("1"))
            (true, 1L)
        }
      } catch {
        case e: Throwable =>
          logger.warn(s"createValidationEmail says: rate-limit check failed, failing open: ${e.getMessage}")
          (true, 0L)
      }
    }

    val createValidationEmail: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "users" / "validation-emails" =>
        EndpointHelpers.executeFutureCreated(req) {
          implicit val cc: CallContext = req.callContext
          val rawBody = cc.httpBody.getOrElse("")
          val standardAck = JSONFactory700.ValidationEmailResponseJsonV700(
            message = "If an unvalidated account exists for this username and email, a validation email has been sent."
          )
          for {
            posted <- NewStyle.function.tryons(
              s"$InvalidJsonFormat The Json body should be the ${classOf[JSONFactory700.PostValidationEmailRequestJsonV700].getSimpleName}",
              400, Some(cc)) {
              com.openbankproject.commons.util.JsonAliases.parse(rawBody).extract[JSONFactory700.PostValidationEmailRequestJsonV700]
            }
          } yield {
            val username = Option(posted.username).map(_.trim).getOrElse("")
            val emailRaw = Option(posted.email).map(_.trim).getOrElse("")
            val emailLower = emailRaw.toLowerCase

            if (username.isEmpty || emailLower.isEmpty) {
              logger.info("createValidationEmail says: skipped (empty username or email)")
            } else {
              val (allowed, count) = checkResendValidationRateLimit(emailLower)
              if (!allowed) {
                logger.info(s"createValidationEmail says: skipped (rate limit exceeded, count=$count, max=$ResendValidationRateLimit per ${ResendValidationRateLimitWindowSeconds}s)")
              } else {
                AuthUser.findByUsernameAndProvider(username, Constant.localIdentityProvider) match {
                  case Full(user) if user.email != null
                                  && user.email.toLowerCase == emailLower
                                  && !user.validated =>
                    // same portal URL as the signup email, so both links match
                    val portalUrlBox = APIUtil.getPortalUrl
                    val senderAddress = AuthUser.emailFrom
                    val portalMissing = portalUrlBox.isEmpty
                    val senderIsDefault = senderAddress == "noreply@example.com"
                    if (portalMissing) {
                      logger.warn("createValidationEmail says: skipped — public_obp_portal_url (or legacy portal_external_url) not set; cannot build validation link")
                    } else if (senderIsDefault) {
                      logger.warn("createValidationEmail says: skipped — mail.users.userinfo.sender.address is still the default 'noreply@example.com' (most SMTP servers will reject this From address)")
                    } else {
                      val portalUrl = portalUrlBox.openOr("")
                      val expiryMinutes = APIUtil.getPropsAsIntValue("email_validation_token_expiry_minutes", 1440)
                        val claimsSet = new com.nimbusds.jwt.JWTClaimsSet.Builder()
                          .subject(user.uniqueId)
                          .expirationTime(new java.util.Date(System.currentTimeMillis() + expiryMinutes * 60L * 1000L))
                          .issueTime(new java.util.Date())
                          .build()
                      val jwtToken = code.api.util.CertificateUtil.jwtWithHmacProtection(claimsSet)
                      val emailLink = portalUrl + "/user-validation?token=" + java.net.URLEncoder.encode(jwtToken, "UTF-8")
                      val outcome = CommonsEmailWrapper.sendHtmlEmailEither(CommonsEmailWrapper.EmailContent(
                        from = senderAddress,
                        to = List(user.email),
                        bcc = AuthUser.bccEmail.toList,
                        subject = "Sign up confirmation",
                        textContent = Some(s"Welcome! Please validate your account: $emailLink"),
                        htmlContent = Some(s"<p>Welcome! Please <a href='$emailLink'>validate your account</a>.</p>")
                      ))
                      outcome match {
                        case Right(msgId) =>
                          logger.info(s"createValidationEmail says: resent validation email messageId=$msgId")
                        case Left(e) =>
                          val (errMsg, _) = classifySmtpException(e)
                          logger.warn(s"createValidationEmail says: SMTP send failed: $errMsg")
                      }
                    }
                  case Full(_) =>
                    logger.info("createValidationEmail says: skipped (user already validated or email mismatch)")
                  case _ =>
                    logger.info("createValidationEmail says: skipped (no local-provider user with that username)")
                }
              }
            }
            standardAck
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createValidationEmail),
      "POST",
      "/users/validation-emails",
      "Create Validation Email (Resend)",
      """Create a new account-validation email for a user and send it by email.
        |The validation link travels only via email; it is NOT returned in the
        |response.
        |
        |This is the recovery endpoint for users who signed up but did not receive
        |(or lost) the original validation email. The anonymous password-reset
        |endpoint cannot help them — it filters on `validated=true`, which an
        |unvalidated user is by definition not.
        |
        |No authentication or role is required. The endpoint is self-service: an
        |unvalidated user cannot authenticate, so any auth requirement would make
        |the endpoint useless to its intended caller.
        |
        |Anti-enumeration: the response is always the same generic acknowledgement,
        |regardless of whether the user exists, is already validated, the rate
        |limit was hit, or the SMTP send failed. The only way to find out what
        |actually happened is the server log.
        |
        |Rate-limit: 3 attempts per email per hour (Redis-backed). Over-limit
        |requests still receive the same 201 acknowledgement.
        |
        |The endpoint only operates on users whose provider is the local identity
        |provider (`local_identity_provider` prop). OIDC / SSO users never have a
        |validation-email flow and are not eligible.
        |
        |The validation token is the same one minted at signup (reuses
        |`AuthUser.uniqueId`). Multiple resends produce the same link, not
        |competing tokens — clicking any of the delivered emails works.
        |
        |Email configuration (public_obp_portal_url or legacy portal_external_url,
        |SMTP, sender address) must be
        |set up correctly for delivery to succeed. See /status (Email section) and
        |POST /obp/v7.0.0/management/self-test-emails for diagnostics.
        |""".stripMargin,
      JSONFactory700.PostValidationEmailRequestJsonV700(
        username = "alice",
        email = "alice@example.com"
      ),
      JSONFactory700.validationEmailResponseJsonV700Example,
      List(InvalidJsonFormat, UnknownError),
      apiTagUser :: apiTagEmail :: Nil,
      None,
      http4sPartialFunction = Some(createValidationEmail)
    )


    // ── Routing Schemes ───────────────────────────────────────────────────────
    // A registry of country-qualified routing scheme names (e.g. TZ.MSISDN,
    // TZ.BILL_CONTROL_NUMBER) so that downstream adapters and clients agree on
    // identifier scheme semantics. Two tiers:
    //   • /routing-schemes              — system catalogue (5 endpoints)
    //   • /banks/BANK_ID/supported-routing-schemes — per-bank subset (2 endpoints)
    // Scheme is the resource key. SCHEME segments may contain '.' — http4s
    // matches path segments by '/', not by '.', so "TZ.MSISDN" is a single
    // segment.

    val createRoutingScheme: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "routing-schemes" =>
        EndpointHelpers.withUserAndBodyCreated[JSONFactory700.PostRoutingSchemeJsonV700, JSONFactory700.RoutingSchemeJsonV700](req) { (user, body, cc) =>
          for {
            _ <- Helper.booleanToFuture(InvalidRoutingSchemeName, 400, Some(cc)) {
              RoutingSchemeValidation.isValidSchemeName(body.scheme)
            }
            _ <- Helper.booleanToFuture(RoutingSchemeCountryMismatch, 400, Some(cc)) {
              RoutingSchemeValidation.countryMatchesPrefix(body.scheme, body.country)
            }
            _ <- Helper.booleanToFuture(InvalidRoutingSchemeCategory, 400, Some(cc)) {
              RoutingSchemeValidation.ValidCategories.contains(body.category)
            }
            status = body.status.getOrElse("ACTIVE")
            _ <- Helper.booleanToFuture(InvalidRoutingSchemeStatus, 400, Some(cc)) {
              RoutingSchemeValidation.ValidStatuses.contains(status)
            }
            _ <- Helper.booleanToFuture(InvalidRoutingSchemeAddressPattern, 400, Some(cc)) {
              RoutingSchemeValidation.isValidRegex(body.address_pattern)
            }
            _ <- Helper.booleanToFuture(RoutingSchemeExampleAddressMismatch, 400, Some(cc)) {
              RoutingSchemeValidation.addressMatchesPattern(body.address_pattern, body.example_address)
            }
            existing <- Future(RoutingSchemes.routingScheme.vend.getRoutingSchemeIncludingRetired(body.scheme))
            _ <- Helper.booleanToFuture(RoutingSchemeAlreadyExists, 409, Some(cc))(existing.isEmpty)
            created <- Future {
              RoutingSchemes.routingScheme.vend.createRoutingScheme(
                scheme = body.scheme,
                country = body.country,
                category = body.category,
                addressPattern = body.address_pattern,
                secondaryAddressPattern = body.secondary_address_pattern,
                exampleAddress = body.example_address,
                description = body.description,
                downstreamRails = body.downstream_rails.getOrElse(Nil),
                status = status,
                createdByUserId = user.userId
              )
            }.map(unboxFullOrFail(_, Some(cc), CreateRoutingSchemeError, 400))
          } yield JSONFactory700.createRoutingSchemeJsonV700(created)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createRoutingScheme),
      "POST",
      "/routing-schemes",
      "Create Routing Scheme",
      """Register a new routing scheme.
        |
        |Scheme names follow the convention `<COUNTRY>.<LOCAL_SCHEME>` — uppercase ISO 3166-1 alpha-2 country code, a dot, then an uppercase local scheme name (e.g. `TZ.MSISDN`, `TZ.BILL_CONTROL_NUMBER`).
        |
        |Globally-unique schemes `IBAN`, `BIC`, `OBP` are accepted unprefixed; their `country` MUST be the literal `INT`.
        |
        |Categories: ACCOUNT, BANK, BRANCH, IDENTITY, BILL, UTILITY. The category constrains which OBP fields may carry a routing of this scheme.
        |
        |`address_pattern` is a regex used to validate addresses presented in this scheme. `example_address` MUST match the pattern.
        |
        |Authentication is Required.""".stripMargin,
      JSONFactory700.PostRoutingSchemeJsonV700(
        scheme = "TZ.MSISDN",
        country = "TZ",
        category = "ACCOUNT",
        address_pattern = "^255[0-9]{9}$",
        secondary_address_pattern = None,
        example_address = "255778300336",
        description = "Tanzanian mobile number, E.164 without leading +.",
        downstream_rails = Some(List("TIPS", "MNO_DIRECT")),
        status = Some("ACTIVE")
      ),
      JSONFactory700.RoutingSchemeJsonV700(
        scheme = "TZ.MSISDN",
        country = "TZ",
        category = "ACCOUNT",
        address_pattern = "^255[0-9]{9}$",
        secondary_address_pattern = None,
        example_address = "255778300336",
        description = "Tanzanian mobile number, E.164 without leading +.",
        downstream_rails = List("TIPS", "MNO_DIRECT"),
        status = "ACTIVE",
        created_by_user_id = "9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1",
        created_at = new java.util.Date(),
        updated_at = new java.util.Date()
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat,
           InvalidRoutingSchemeName, RoutingSchemeCountryMismatch,
           InvalidRoutingSchemeCategory, InvalidRoutingSchemeStatus,
           InvalidRoutingSchemeAddressPattern, RoutingSchemeExampleAddressMismatch,
           RoutingSchemeAlreadyExists, CreateRoutingSchemeError, UnknownError),
      apiTagRoutingScheme :: Nil,
      Some(List(canCreateRoutingScheme)),
      http4sPartialFunction = Some(createRoutingScheme)
    )

    val getRoutingSchemes: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "routing-schemes" =>
        EndpointHelpers.executeAndRespond(req) { cc =>
          val q = req.uri.query.params
          val country  = q.get("country").filter(_.nonEmpty)
          val category = q.get("category").filter(_.nonEmpty)
          val rail     = q.get("rail").filter(_.nonEmpty)
          // Default to ACTIVE only; pass status=ALL to include retired/deprecated.
          val rawStatus = q.get("status").filter(_.nonEmpty).getOrElse("ACTIVE")
          val statusFilter = if (rawStatus.equalsIgnoreCase("ALL")) None else Some(rawStatus.toUpperCase)
          val limit  = q.get("limit").flatMap(s => scala.util.Try(s.toInt).toOption).getOrElse(100).max(1).min(500)
          val offset = q.get("offset").flatMap(s => scala.util.Try(s.toInt).toOption).getOrElse(0).max(0)
          for {
            page <- RoutingSchemes.routingScheme.vend.getRoutingSchemes(country, category, statusFilter, rail, limit, offset)
              .map(unboxFullOrFail(_, Some(cc), UnknownError, 500))
            (rows, total) = page
          } yield JSONFactory700.createRoutingSchemesJsonV700(rows, total, limit, offset)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getRoutingSchemes),
      "GET",
      "/routing-schemes",
      "Get Routing Schemes",
      """Lists registered routing schemes.
        |
        |Query parameters (all optional):
        |- `country` — ISO 3166-1 alpha-2, e.g. `TZ`
        |- `category` — ACCOUNT, BANK, BRANCH, IDENTITY, BILL, UTILITY
        |- `status` — defaults to `ACTIVE`. Pass `ALL` to include DEPRECATED and RETIRED.
        |- `rail` — match against the `downstream_rails` list (e.g. `TIPS`, `RTGS`)
        |- `limit` (default 100, max 500), `offset` (default 0)""".stripMargin,
      EmptyBody,
      JSONFactory700.RoutingSchemesJsonV700(
        routing_schemes = List(
          JSONFactory700.RoutingSchemeSummaryJsonV700(
            scheme = "TZ.MSISDN", country = "TZ", category = "ACCOUNT",
            status = "ACTIVE", address_pattern = "^255[0-9]{9}$",
            example_address = "255778300336"
          )
        ),
        pagination = JSONFactory700.RoutingSchemePaginationJsonV700(total = 1, limit = 100, offset = 0)
      ),
      List(UnknownError),
      apiTagRoutingScheme :: Nil,
      None,
      http4sPartialFunction = Some(getRoutingSchemes)
    )

    val getRoutingScheme: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "routing-schemes" / schemeName =>
        EndpointHelpers.executeAndRespond(req) { cc =>
          for {
            row <- Future(RoutingSchemes.routingScheme.vend.getRoutingSchemeIncludingRetired(schemeName))
              .map(unboxFullOrFail(_, Some(cc), RoutingSchemeNotFound, 404))
          } yield JSONFactory700.createRoutingSchemeJsonV700(row)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getRoutingScheme),
      "GET",
      "/routing-schemes/SCHEME",
      "Get Routing Scheme",
      """Returns the routing scheme identified by `SCHEME` (e.g. `TZ.MSISDN`).""",
      EmptyBody,
      JSONFactory700.RoutingSchemeJsonV700(
        scheme = "TZ.MSISDN",
        country = "TZ",
        category = "ACCOUNT",
        address_pattern = "^255[0-9]{9}$",
        secondary_address_pattern = None,
        example_address = "255778300336",
        description = "Tanzanian mobile number, E.164 without leading +.",
        downstream_rails = List("TIPS", "MNO_DIRECT"),
        status = "ACTIVE",
        created_by_user_id = "9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1",
        created_at = new java.util.Date(),
        updated_at = new java.util.Date()
      ),
      List(RoutingSchemeNotFound, UnknownError),
      apiTagRoutingScheme :: Nil,
      None,
      http4sPartialFunction = Some(getRoutingScheme)
    )

    val updateRoutingScheme: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "routing-schemes" / schemeName =>
        EndpointHelpers.withUserAndBody[JSONFactory700.PutRoutingSchemeJsonV700, JSONFactory700.RoutingSchemeJsonV700](req) { (_, body, cc) =>
          for {
            existing <- Future(RoutingSchemes.routingScheme.vend.getRoutingSchemeIncludingRetired(schemeName))
              .map(unboxFullOrFail(_, Some(cc), RoutingSchemeNotFound, 404))
            _ <- Helper.booleanToFuture(InvalidRoutingSchemeStatus, 400, Some(cc)) {
              body.status.forall(RoutingSchemeValidation.ValidStatuses.contains)
            }
            _ <- Helper.booleanToFuture(InvalidRoutingSchemeAddressPattern, 400, Some(cc)) {
              body.address_pattern.forall(RoutingSchemeValidation.isValidRegex)
            }
            // If either pattern or example is being updated, the post-update
            // pair must be consistent.
            effectivePattern = body.address_pattern.getOrElse(existing.addressPattern)
            effectiveExample = body.example_address.getOrElse(existing.exampleAddress)
            _ <- Helper.booleanToFuture(RoutingSchemeExampleAddressMismatch, 400, Some(cc)) {
              RoutingSchemeValidation.addressMatchesPattern(effectivePattern, effectiveExample)
            }
            updated <- Future {
              RoutingSchemes.routingScheme.vend.updateRoutingScheme(
                scheme = schemeName,
                addressPattern = body.address_pattern,
                secondaryAddressPattern = body.secondary_address_pattern,
                exampleAddress = body.example_address,
                description = body.description,
                downstreamRails = body.downstream_rails,
                status = body.status
              )
            }.map(unboxFullOrFail(_, Some(cc), UpdateRoutingSchemeError, 400))
          } yield JSONFactory700.createRoutingSchemeJsonV700(updated)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(updateRoutingScheme),
      "PUT",
      "/routing-schemes/SCHEME",
      "Update Routing Scheme",
      """Updates a routing scheme. All body fields are optional.
        |
        |Immutable fields (cannot be changed via this endpoint): `scheme`, `country`, `category`.
        |
        |If you tighten `address_pattern`, existing addresses already on the books are not retroactively rejected — the change applies only to new validations.
        |
        |Authentication is Required.""".stripMargin,
      JSONFactory700.PutRoutingSchemeJsonV700(
        address_pattern = Some("^255[0-9]{9}$"),
        secondary_address_pattern = None,
        example_address = Some("255778300336"),
        description = Some("Tanzanian mobile number, E.164 without leading +."),
        downstream_rails = Some(List("TIPS", "MNO_DIRECT")),
        status = Some("ACTIVE")
      ),
      JSONFactory700.RoutingSchemeJsonV700(
        scheme = "TZ.MSISDN",
        country = "TZ",
        category = "ACCOUNT",
        address_pattern = "^255[0-9]{9}$",
        secondary_address_pattern = None,
        example_address = "255778300336",
        description = "Tanzanian mobile number, E.164 without leading +.",
        downstream_rails = List("TIPS", "MNO_DIRECT"),
        status = "ACTIVE",
        created_by_user_id = "9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1",
        created_at = new java.util.Date(),
        updated_at = new java.util.Date()
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat,
           RoutingSchemeNotFound, InvalidRoutingSchemeStatus,
           InvalidRoutingSchemeAddressPattern, RoutingSchemeExampleAddressMismatch,
           UpdateRoutingSchemeError, UnknownError),
      apiTagRoutingScheme :: Nil,
      Some(List(canUpdateRoutingScheme)),
      http4sPartialFunction = Some(updateRoutingScheme)
    )

    val deleteRoutingScheme: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "routing-schemes" / schemeName =>
        EndpointHelpers.withUserDelete(req) { (_, cc) =>
          for {
            _ <- Future(RoutingSchemes.routingScheme.vend.getRoutingSchemeIncludingRetired(schemeName))
              .map(unboxFullOrFail(_, Some(cc), RoutingSchemeNotFound, 404))
            _ <- Future(RoutingSchemes.routingScheme.vend.deleteRoutingScheme(schemeName))
              .map(unboxFullOrFail(_, Some(cc), DeleteRoutingSchemeError, 400))
          } yield ()
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deleteRoutingScheme),
      "DELETE",
      "/routing-schemes/SCHEME",
      "Delete Routing Scheme",
      """Soft-deletes the routing scheme — sets its status to `RETIRED`. The row is kept for audit and resolution of historical records that reference it; subsequent attempts to use the scheme in a payee lookup or payment fail as if the scheme were not registered.
        |
        |Authentication is Required.""".stripMargin,
      EmptyBody,
      EmptyBody,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, RoutingSchemeNotFound,
           DeleteRoutingSchemeError, UnknownError),
      apiTagRoutingScheme :: Nil,
      Some(List(canDeleteRoutingScheme)),
      http4sPartialFunction = Some(deleteRoutingScheme)
    )

    // ─── Account Notification Webhooks: delete ───────────────────────────────
    //
    // The two create endpoints arrived in v4.0.0 with no way to remove what they made, so a
    // notification webhook was permanent for everyone, by every route: the provider's delete
    // methods existed but nothing called them. These are that missing half.

    val deleteSystemAccountNotificationWebhook: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "web-hooks" / "account" / "notifications" / "on-create-transaction" / webhookId =>
        EndpointHelpers.withUserDelete(req) { (_, cc) =>
          val provider = code.webhook.SystemAccountNotificationWebhookTrait.systemAccountNotificationWebhook.vend
          for {
            _ <- provider.getSystemAccountNotificationWebhookByIdFuture(webhookId)
              .map(unboxFullOrFail(_, Some(cc), NotificationWebhookNotFound, 404))
            _ <- provider.deleteSystemAccountNotificationWebhookFuture(webhookId)
              .map(unboxFullOrFail(_, Some(cc), DeleteWebhookError, 400))
          } yield ()
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deleteSystemAccountNotificationWebhook),
      "DELETE",
      "/web-hooks/account/notifications/on-create-transaction/WEBHOOK_ID",
      "Delete system level Account Notification Webhook",
      """Delete a system level account notification webhook, so that it stops firing for transactions created anywhere on this instance.
        |
        |The webhook id is the `webhook_id` returned when the webhook was created.
        |
        |Deletion is permanent: the row is removed rather than deactivated, so a webhook deleted in error has to be created again.
        |
        |Authentication is Required.""".stripMargin,
      EmptyBody,
      EmptyBody,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, NotificationWebhookNotFound,
           DeleteWebhookError, UnknownError),
      apiTagWebhook :: apiTagBank :: Nil,
      Some(List(canDeleteSystemAccountNotificationWebhook)),
      http4sPartialFunction = Some(deleteSystemAccountNotificationWebhook)
    )

    val deleteBankAccountNotificationWebhook: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "banks" / _ / "web-hooks" / "account" / "notifications" / "on-create-transaction" / webhookId =>
        EndpointHelpers.withUserAndBankDelete(req) { (_, bank, cc) =>
          val provider = code.webhook.BankAccountNotificationWebhookTrait.bankAccountNotificationWebhook.vend
          for {
            webhook <- provider.getBankAccountNotificationWebhookByIdFuture(webhookId)
              .map(unboxFullOrFail(_, Some(cc), NotificationWebhookNotFound, 404))
            // A webhook belonging to another bank is reported as not found rather than forbidden.
            // The role is held per bank, so answering 403 here would let a caller with the role at
            // one bank discover which webhook ids exist at every other bank.
            _ <- Future(if (webhook.bankId == bank.bankId.value) Full(true) else net.liftweb.common.Empty)
              .map(unboxFullOrFail(_, Some(cc), NotificationWebhookNotFound, 404))
            _ <- provider.deleteBankAccountNotificationWebhookFuture(webhookId)
              .map(unboxFullOrFail(_, Some(cc), DeleteWebhookError, 400))
          } yield ()
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deleteBankAccountNotificationWebhook),
      "DELETE",
      "/banks/BANK_ID/web-hooks/account/notifications/on-create-transaction/WEBHOOK_ID",
      "Delete bank level Account Notification Webhook",
      """Delete a bank level account notification webhook, so that it stops firing for transactions created on the specified bank.
        |
        |The webhook id is the `webhook_id` returned when the webhook was created. A webhook belonging to a different bank is reported as not found.
        |
        |Deletion is permanent: the row is removed rather than deactivated, so a webhook deleted in error has to be created again.
        |
        |Authentication is Required.""".stripMargin,
      EmptyBody,
      EmptyBody,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, $BankNotFound,
           NotificationWebhookNotFound, DeleteWebhookError, UnknownError),
      apiTagWebhook :: apiTagBank :: Nil,
      Some(List(canDeleteAccountNotificationWebhookAtOneBank)),
      http4sPartialFunction = Some(deleteBankAccountNotificationWebhook)
    )

    val getBankSupportedRoutingSchemes: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "banks" / _ / "supported-routing-schemes" =>
        EndpointHelpers.withUserAndBank(req) { (_, bank, cc) =>
          for {
            rows <- RoutingSchemes.routingScheme.vend.getBankSupportedRoutingSchemes(bank.bankId.value)
              .map(unboxFullOrFail(_, Some(cc), UnknownError, 500))
          } yield JSONFactory700.createBankSupportedRoutingSchemesJsonV700(bank.bankId.value, rows)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getBankSupportedRoutingSchemes),
      "GET",
      "/banks/BANK_ID/supported-routing-schemes",
      "Get Bank Supported Routing Schemes",
      """Returns the subset of routing schemes the bank's adapter routes for, with optional per-bank notes (e.g. cutoff times, downstream rail caveats).
        |
        |Use this to gate UI options: a transaction-request creation form should list payee-type choices based on what this bank supports, not the global registry.
        |
        |Authentication is Required.""".stripMargin,
      EmptyBody,
      JSONFactory700.BankSupportedRoutingSchemesJsonV700(
        bank_id = "bank.tz",
        supported_routing_schemes = List(
          JSONFactory700.BankSupportedRoutingSchemeJsonV700(
            scheme = "TZ.MSISDN",
            bank_notes = Some("Routed via the instant-payment rail (TIPS).")
          )
        )
      ),
      List($AuthenticatedUserIsRequired, BankNotFound, UnknownError),
      apiTagRoutingScheme :: apiTagBank :: Nil,
      None,
      http4sPartialFunction = Some(getBankSupportedRoutingSchemes)
    )

    val putBankSupportedRoutingScheme: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "banks" / _ / "supported-routing-schemes" / schemeName =>
        EndpointHelpers.withUserAndBankAndBody[JSONFactory700.PutBankSupportedRoutingSchemeJsonV700, JSONFactory700.BankSupportedRoutingSchemeJsonV700](req) { (_, bank, body, cc) =>
          for {
            // Scheme must exist in the global registry (and not be retired)
            // before a bank can opt in / out of it.
            scheme <- Future(RoutingSchemes.routingScheme.vend.getRoutingSchemeIncludingRetired(schemeName))
              .map(unboxFullOrFail(_, Some(cc), RoutingSchemeNotFound, 404))
            _ <- Helper.booleanToFuture(RoutingSchemeNotSupportedByBank, 400, Some(cc)) {
              scheme.status != "RETIRED"
            }
            row <- Future {
              RoutingSchemes.routingScheme.vend.putBankSupportedRoutingScheme(
                bankId = bank.bankId.value,
                scheme = schemeName,
                enabled = body.enabled.getOrElse(true),
                bankNotes = body.bank_notes
              )
            }.map(unboxFullOrFail(_, Some(cc), UpdateRoutingSchemeError, 400))
          } yield JSONFactory700.BankSupportedRoutingSchemeJsonV700(
            scheme = row.scheme,
            bank_notes = row.bankNotes
          )
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(putBankSupportedRoutingScheme),
      "PUT",
      "/banks/BANK_ID/supported-routing-schemes/SCHEME",
      "Set Bank Supported Routing Scheme",
      """Opt this bank in to (or out of) a registered routing scheme. Set `enabled: false` to opt out without losing the per-bank notes.
        |
        |The scheme must exist in the global registry (`GET /routing-schemes/SCHEME`) and not be RETIRED.
        |
        |Authentication is Required.""".stripMargin,
      JSONFactory700.PutBankSupportedRoutingSchemeJsonV700(
        bank_notes = Some("Routed via the instant-payment rail (TIPS). Daily cutoff 22:00 EAT."),
        enabled = Some(true)
      ),
      JSONFactory700.BankSupportedRoutingSchemeJsonV700(
        scheme = "TZ.MSISDN",
        bank_notes = Some("Routed via the instant-payment rail (TIPS). Daily cutoff 22:00 EAT.")
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat,
           BankNotFound, RoutingSchemeNotFound, RoutingSchemeNotSupportedByBank,
           UpdateRoutingSchemeError, UnknownError),
      apiTagRoutingScheme :: apiTagBank :: Nil,
      Some(List(canUpdateBankSupportedRoutingScheme)),
      http4sPartialFunction = Some(putBankSupportedRoutingScheme)
    )

    // ── End Routing Schemes ───────────────────────────────────────────────────

    // ── The Glossary ──────────────────────────────────────────────────────────
    // One resource. GET /api/glossary is the Glossary itself — the union of the static Items
    // compiled into Glossary.scala and the Dynamic Items held in the database — and an Item is
    // addressed by its title underneath it. POST, PUT and DELETE maintain the Dynamic Items: a
    // Dynamic Item replaces a static one of the same title, so an operator can correct, extend or
    // localise shipped text without redeploying the API. Whether an Item is stored or shipped is
    // the `is_dynamic` field, not a different path.
    //
    // Title is the resource key. TITLE segments may contain '.' and spaces — http4s matches path
    // segments by '/' and url-decodes them, so "Bank.bank_id" is a single segment.

    private val GlossaryItemMaxTitleLength = 255

    private def isValidGlossaryItemTitle(title: String): Boolean =
      title.nonEmpty && title.length <= GlossaryItemMaxTitleLength

    private val v7GlossaryDocsRequireRole = APIUtil.getPropsAsBoolValue("apiOptions.glossaryDocsRequireRole", false)

    // Titles are matched case-insensitively with '-', '_', '/' and runs of whitespace all treated
    // as a single space. That way the hyphenated anchor form a reader copies out of a
    // /glossary#Some-Item link finds the Item titled "Some Item", and the one shipped title
    // containing a slash stays reachable as a path segment, which '%2F' is not.
    private def normaliseGlossaryTitle(title: String): String =
      Option(title).getOrElse("").trim.toLowerCase.replaceAll("[-_/\\s]+", " ")

    // Rendering every Item through Pegdown is too expensive to do per request: expanding the
    // placeholders (which can inline whole other Items) and converting the markdown to HTML for
    // the whole Glossary took several seconds a call in production. A lazy val would never pick
    // up a Dynamic Glossary Item change, so the merged Glossary, already expanded and rendered,
    // is cached against the Glossary version token. That token covers the Dynamic Item watermark
    // and the glossary cache namespace; the first is re-read every ten minutes and the second every ten seconds.
    // Each entry keeps the database row it came from, so one lookup serves both the Glossary and
    // a single Item without going back to the table.
    private case class GlossaryEntry(
        item: Glossary.GlossaryItem,
        meta: Option[code.glossaryitem.DynamicGlossaryItemTrait],
        expandedDescription: JSONFactory700.GlossaryItemDescriptionJsonV700
    ) {
      // the served JSON, built once per cached entry, with and without the author
      lazy val jsonWithAuthor: String = servedJson(includeAuthor = true)
      lazy val jsonWithoutAuthor: String = servedJson(includeAuthor = false)

      def servedJson(includeAuthor: Boolean): String =
        com.openbankproject.commons.util.JsonAliases.compactRender(Extraction.decompose(
          JSONFactory700.createServedGlossaryItemJsonV700(item, meta, expandedDescription, includeAuthor)))
    }

    private val cachedGlossaryEntries =
      new java.util.concurrent.atomic.AtomicReference[Option[(String, List[GlossaryEntry])]](None)

    // Gatey's own Glossary Items (see code.gatey.GateyDocs), rendered once for each copy fetched from Gatey. They follow
    // OBP-API's own Items. An Item of OBP-API with the same title wins, so Gatey can never replace one.
    private val cachedGateyGlossaryEntries =
      new java.util.concurrent.atomic.AtomicReference[Option[(java.util.Date, List[GlossaryEntry])]](None)

    private def gateyGlossaryEntries: List[GlossaryEntry] =
      code.gatey.GateyDocs.current match {
        case None => Nil
        case Some(copy) =>
          cachedGateyGlossaryEntries.get() match {
            case Some((fetchedAt, entries)) if fetchedAt == copy.fetchedAt => entries
            case _ =>
              val entries = copy.glossaryItems.map { item =>
                GlossaryEntry(item, None, JSONFactory700.createGlossaryItemDescriptionJsonV700(item, expanded = true))
              }
              cachedGateyGlossaryEntries.set(Some((copy.fetchedAt, entries)))
              entries
          }
      }

    private def glossaryEntries: List[GlossaryEntry] = {
      val obpEntries = obpGlossaryEntries
      val obpTitles = obpEntries.map(_.item.title.toLowerCase).toSet
      obpEntries ++ gateyGlossaryEntries.filterNot(entry => obpTitles.contains(entry.item.title.toLowerCase))
    }

    private def obpGlossaryEntries: List[GlossaryEntry] = {
      val version = Glossary.glossaryVersionForCacheKey
      cachedGlossaryEntries.get() match {
        case Some((cachedVersion, entries)) if cachedVersion == version => entries
        case _ =>
          // One request builds the Glossary while the others wait for it, rather than every
          // request that arrives during a rebuild rendering the whole Glossary again itself.
          cachedGlossaryEntries.synchronized {
            cachedGlossaryEntries.get() match {
              case Some((cachedVersion, entries)) if cachedVersion == version => entries
              case _ =>
                val rowsByTitle = DynamicGlossaryItems.dynamicGlossaryItem.vend.getAllDynamicGlossaryItems
                  .map(_.map(row => row.title.toLowerCase -> row).toMap)
                  .getOrElse(Map.empty[String, code.glossaryitem.DynamicGlossaryItemTrait])
                val entries = APIUtil.getGlossaryItems.map { item =>
                  GlossaryEntry(item, rowsByTitle.get(item.title.toLowerCase),
                    JSONFactory700.createGlossaryItemDescriptionJsonV700(item, expanded = true))
                }
                cachedGlossaryEntries.set(Some((version, entries)))
                entries
            }
          }
      }
    }

    // The Glossary reads without a login, as it always has, unless this instance says otherwise.
    private def glossaryReadIsAllowed(cc: CallContext): Future[Any] =
      if (v7GlossaryDocsRequireRole) {
        Helper.booleanToFuture(AuthenticatedUserIsRequired, failCode = 401, cc = Some(cc))(cc.user.isDefined).flatMap { _ =>
          NewStyle.function.hasEntitlement("", cc.user.openOrThrowException("user required").userId, ApiRole.canReadGlossary, Some(cc))
        }
      } else Future.unit

    val getGlossary: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "api" / "glossary" =>
        EndpointHelpers.executeAndRespond(req) { cc =>
          val q = req.uri.query.params
          val search = q.get("search").map(_.trim).filter(_.nonEmpty).map(_.toLowerCase)
          val source = q.get("source").map(_.trim.toLowerCase).getOrElse("all")
          val limit  = q.get("limit").flatMap(v => scala.util.Try(v.toInt).toOption)
          val offset = q.get("offset").flatMap(v => scala.util.Try(v.toInt).toOption).getOrElse(0).max(0)
          for {
            _ <- glossaryReadIsAllowed(cc)
            _ <- Helper.booleanToFuture(InvalidGlossarySource, 400, Some(cc))(Set("all", "static", "dynamic")(source))
          } yield {
            // Search looks at the text of an Item as well as its title, and takes the words of the
            // search separately rather than as one string. Someone who does not yet know what a
            // thing is called here cannot guess its title, so a search for "agent messages" has to
            // find the Item titled "Signal Channels"; matching the whole phrase against titles
            // alone found nothing at all. Every word must appear somewhere in the Item, and the
            // Items whose titles hold all of them are listed first, so an exact title still leads.
            val searchWords: List[String] = search.toList.flatMap(_.split("\\s+")).filter(_.nonEmpty)
            val inSource = glossaryEntries.filter { entry =>
              val item = entry.item
              source match {
                case "static"  => !item.isDynamic
                case "dynamic" => item.isDynamic
                case _         => true
              }
            }
            val matching =
              if (searchWords.isEmpty) inSource
              else {
                val (titleMatches, bodyMatches) = inSource.filter { entry =>
                  val titleAndText = s"${entry.item.title}\n${entry.item.textDescription}".toLowerCase
                  searchWords.forall(titleAndText.contains)
                }.partition { entry =>
                  val title = entry.item.title.toLowerCase
                  searchWords.forall(title.contains)
                }
                titleMatches ++ bodyMatches
              }
            // Paging is opt in: without limit the Glossary answers whole, as it has for years.
            val page = limit match {
              case Some(n) => matching.slice(offset, offset + n.max(0))
              case None    => matching
            }
            // joins each Item's cached JSON, so the Glossary is not rendered per call
            val items = page.map(entry => if (cc.user.isDefined) entry.jsonWithAuthor else entry.jsonWithoutAuthor)
            EndpointHelpers.RenderedJson(
              items.mkString("{\"glossary_items\":[", ",", s"""],"total_count":${matching.size}}"""),
              itemCount = Some(page.size))
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getGlossary),
      "GET",
      "/api/glossary",
      "Get Glossary of the API",
      """Returns the Glossary of the API: the union of
        |
        |* **static Glossary Items**, compiled into the API and only changing when the API is redeployed, and
        |* **Dynamic Glossary Items**, held in the database and maintained with POST, PUT and DELETE on this same path.
        |
        |A Dynamic Item replaces a static one of the same title. Each entry reports which it is:
        |
        |* `is_dynamic` — true when the entry comes from the database rather than the API source.
        |* `overrides_static_item` — true when this Dynamic Item is displacing a static Item of the same title. Overriding has to be declared when the Item is created, so this is deliberate; the API also reports these in its logs at startup.
        |* `glossary_item_id`, `created_at` and `updated_at` are present for a Dynamic Item and absent for a static one, which has nothing to manage. `created_by_user_id` is returned to authenticated callers only.
        |
        |**One Item at a time.** `GET /obp/v7.0.0/api/glossary/TITLE` returns a single Item. Prefer it — the whole Glossary is around a megabyte, which is a lot to download to read one entry.
        |
        |**Optional query parameters:**
        |
        |* `search` — only Items that contain what you type, case insensitively, looking at the title and at the text of the Item. The words are matched one by one and an Item has to contain all of them, so `search=agent messages` finds the Item titled `Signal Channels` even though neither word is in its title. Items whose titles contain every word are listed before those that only match on their text.
        |* `source` — `all` (default), `static` or `dynamic`.
        |* `limit` and `offset` — page the result. Without `limit` the whole Glossary is returned, as it always has been. `total_count` counts what matched before paging.
        |
        |This is the same Glossary that `GET /obp/v3.0.0/api/glossary` returns. That version is deprecated and its JSON does not change, so it carries neither the fields above nor these parameters.
        |
        |""",
      EmptyBody,
      JSONFactory700.GlossaryJsonV700(
        glossary_items = List(
          JSONFactory700.GlossaryItemJsonV700(
            glossary_item_id = None,
            title = "Bank.bank_id",
            description = JSONFactory700.GlossaryItemDescriptionJsonV700(
              markdown = "The unique identifier of the Bank on this OBP instance.",
              html = "<p>The unique identifier of the Bank on this OBP instance.</p>"
            ),
            is_dynamic = false,
            overrides_static_item = false,
            shadows_static_glossary_item = false,
            created_by_user_id = None,
            created_at = None,
            updated_at = None
          )
        ),
        total_count = 1
      ),
      // No $AuthenticatedUserIsRequired here on purpose: declaring it is what makes the
      // middleware demand a login, and the Glossary has always read without one.
      List(UserHasMissingRoles, InvalidGlossarySource, UnknownError),
      apiTagDocumentation :: Nil,
      None,
      http4sPartialFunction = Some(getGlossary)
    )

    val getGlossaryItem: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "api" / "glossary" / titleSegment =>
        EndpointHelpers.executeAndRespond(req) { cc =>
          val expanded = !req.uri.query.params.get("expanded").map(_.trim.toLowerCase).contains("false")
          for {
            _ <- glossaryReadIsAllowed(cc)
            // A Dynamic Item wins over a static one of the same title, exactly as it does in the
            // Glossary itself, so this always answers with the text the Glossary is serving.
            json <- Future {
              val wanted = normaliseGlossaryTitle(titleSegment)
              Box(glossaryEntries.find(entry => normaliseGlossaryTitle(entry.item.title) == wanted)
                .map { entry =>
                  // The expanded text is already rendered in the cache; the text as authored is
                  // asked for rarely (by an editor) and is one Item, so it is rendered here.
                  val description =
                    if (expanded) entry.expandedDescription
                    else JSONFactory700.createGlossaryItemDescriptionJsonV700(entry.item, expanded = false)
                  JSONFactory700.createServedGlossaryItemJsonV700(entry.item, entry.meta, description,
                    includeAuthor = cc.user.isDefined)
                })
            }.map(unboxFullOrFail(_, Some(cc), GlossaryItemNotFound, 404))
          } yield json
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getGlossaryItem),
      "GET",
      "/api/glossary/TITLE",
      "Get Glossary Item",
      """Returns one Glossary Item — the Dynamic Item with this title if there is one, and the static Item shipped with the API otherwise. That is the same precedence the Glossary itself uses, so this is always the text the Glossary is serving.
        |
        |Reading an Item costs a fraction of the whole Glossary, so an agent or a page that wants one entry should ask for it here.
        |
        |The title is matched case insensitively, with hyphens, underscores, slashes and spaces all treated alike: `/api/glossary/Signal-Channels` finds the Item titled `Signal Channels`. (A title containing a slash cannot be written literally in a path, and `%2F` does not survive most proxies, which is why the slash is folded in too.)
        |
        |`is_dynamic` says which kind you got. A static Item has no `glossary_item_id`, `created_by_user_id`, `created_at` or `updated_at`, and cannot be updated or deleted — create a Dynamic Item with `overrides_static_item: true` to displace it.
        |
        |**Optional query parameter:**
        |
        |* `expanded` — `true` by default: Glossary Items quote each other through placeholders, and the default expands them into the text a reader wants. Pass `expanded=false` to get the description exactly as it was authored, which is what an editor must send back to PUT.
        |
        |Returns 404 only when neither a Dynamic nor a static Glossary Item has this title.
        |
        |""",
      EmptyBody,
      JSONFactory700.GlossaryItemJsonV700(
        glossary_item_id = Some("8f2b1c44-1f2a-4c3d-9a7e-5b6c7d8e9f01"),
        title = "Bank.bank_id",
        description = JSONFactory700.GlossaryItemDescriptionJsonV700(
          markdown = "The unique identifier of the Bank on this OBP instance.",
          html = "<p>The unique identifier of the Bank on this OBP instance.</p>"
        ),
        is_dynamic = true,
        overrides_static_item = true,
        shadows_static_glossary_item = true,
        created_by_user_id = Some("9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1"),
        created_at = Some(new java.util.Date()),
        updated_at = Some(new java.util.Date())
      ),
      List(UserHasMissingRoles, GlossaryItemNotFound, UnknownError),
      apiTagDocumentation :: Nil,
      None,
      http4sPartialFunction = Some(getGlossaryItem)
    )

    val createGlossaryItem: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "api" / "glossary" =>
        EndpointHelpers.withUserAndBodyCreated[JSONFactory700.PostGlossaryItemJsonV700, JSONFactory700.GlossaryItemJsonV700](req) { (user, body, cc) =>
          // A json null extracts to a null String rather than failing, so guard before trimming.
          val title = Option(body.title).map(_.trim).getOrElse("")
          for {
            _ <- Helper.booleanToFuture(InvalidGlossaryItemTitle, 400, Some(cc))(isValidGlossaryItemTitle(title))
            // the Glossary can only show an Item that has a description
            _ <- Helper.booleanToFuture(s"$InvalidJsonFormat description is required.", 400, Some(cc))(body.description != null)
            existing <- Future(DynamicGlossaryItems.dynamicGlossaryItem.vend.getDynamicGlossaryItemByTitle(title))
            _ <- Helper.booleanToFuture(GlossaryItemAlreadyExists, 409, Some(cc))(existing.isEmpty)
            overridesStaticItem = body.overrides_static_item.getOrElse(false)
            // Shadowing a static Item is refused unless it was asked for, so it is never a side
            // effect of picking a title that happens to be taken.
            _ <- Helper.booleanToFuture(GlossaryItemShadowsStaticItem, 409, Some(cc)) {
              overridesStaticItem || !Glossary.staticGlossaryItemExists(title)
            }
            created <- Future {
              DynamicGlossaryItems.dynamicGlossaryItem.vend.createDynamicGlossaryItem(
                title = title,
                description = body.description,
                overridesStaticItem = overridesStaticItem,
                createdByUserId = user.userId
              )
            }.map(unboxFullOrFail(_, Some(cc), CreateGlossaryItemError, 400))
            // Reflect the write on every node within ten seconds of the commit.
            _ = Glossary.dynamicGlossaryItemsChanged()
          } yield JSONFactory700.createGlossaryItemJsonV700(created)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createGlossaryItem),
      "POST",
      "/api/glossary",
      "Create Glossary Item",
      """Adds an Item to the Glossary. The Item is stored in the database — a Dynamic Glossary Item — and served by `GET /obp/v7.0.0/api/glossary` alongside the Items compiled into the API.
        |
        |`description` is markdown, the same flavour the static Glossary uses. It is returned as both markdown and rendered html.
        |
        |Titles are unique case insensitively — creating one that already exists returns 409; update it with `PUT /obp/v7.0.0/api/glossary/TITLE` instead.
        |
        |**Overriding a static Glossary Item.** If the title matches one of the API's own (static) Items, the request is refused with `OBP-30577` unless you set `overrides_static_item: true`. That way an Item never displaces shipped documentation just because its title happened to be taken. When you do declare it, this Item replaces the static one everywhere the Glossary is served — including the Glossary text embedded in endpoint descriptions — and deleting it restores the static text.
        |
        |The response reports both `overrides_static_item` (what you declared) and `shadows_static_glossary_item` (whether a static Item of this title exists right now). They differ if a static Item is added later with a title this one already used; that case is reported in the API logs at startup.
        |
        |Authentication is Required.""".stripMargin,
      JSONFactory700.PostGlossaryItemJsonV700(
        title = "Bank.bank_id",
        description = "The unique identifier of the Bank on this OBP instance.\n\nExample value: gh.29.uk",
        overrides_static_item = Some(true)
      ),
      JSONFactory700.GlossaryItemJsonV700(
        glossary_item_id = Some("8f2b1c44-1f2a-4c3d-9a7e-5b6c7d8e9f01"),
        title = "Bank.bank_id",
        description = JSONFactory700.GlossaryItemDescriptionJsonV700(
          markdown = "The unique identifier of the Bank on this OBP instance.",
          html = "<p>The unique identifier of the Bank on this OBP instance.</p>"
        ),
        is_dynamic = true,
        overrides_static_item = true,
        shadows_static_glossary_item = true,
        created_by_user_id = Some("9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1"),
        created_at = Some(new java.util.Date()),
        updated_at = Some(new java.util.Date())
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat,
           InvalidGlossaryItemTitle, GlossaryItemAlreadyExists, CreateGlossaryItemError, UnknownError),
      apiTagDocumentation :: Nil,
      Some(List(canCreateGlossaryItem)),
      http4sPartialFunction = Some(createGlossaryItem)
    )

    val updateGlossaryItem: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "api" / "glossary" / titleSegment =>
        EndpointHelpers.withUserAndBody[JSONFactory700.PutGlossaryItemJsonV700, JSONFactory700.GlossaryItemJsonV700](req) { (_, body, cc) =>
          for {
            _ <- Future(DynamicGlossaryItems.dynamicGlossaryItem.vend.getDynamicGlossaryItemByTitle(titleSegment))
              .map(unboxFullOrFail(_, Some(cc), GlossaryItemNotFound, 404))
            _ <- Helper.booleanToFuture(s"$InvalidJsonFormat description is required.", 400, Some(cc))(body.description != null)
            updated <- Future {
              DynamicGlossaryItems.dynamicGlossaryItem.vend.updateDynamicGlossaryItem(
                titleSegment, body.description, body.overrides_static_item)
            }.map(unboxFullOrFail(_, Some(cc), UpdateGlossaryItemError, 400))
            _ = Glossary.dynamicGlossaryItemsChanged()
          } yield JSONFactory700.createGlossaryItemJsonV700(updated)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(updateGlossaryItem),
      "PUT",
      "/api/glossary/TITLE",
      "Update Glossary Item",
      """Replaces the description of a Glossary Item held in the database.
        |
        |The title cannot be changed: it is the key. Create a new Item and delete this one to rename.
        |
        |Only Items stored in the database can be updated. A title that only a static Glossary Item has returns 404 — shipped text is displaced by creating a Dynamic Item with `overrides_static_item: true`, not by editing it here.
        |
        |Send the description as it was authored. `GET /obp/v7.0.0/api/glossary/TITLE?expanded=false` returns exactly that, whereas the default expands the placeholders Items use to quote each other.
        |
        |Authentication is Required.""".stripMargin,
      JSONFactory700.PutGlossaryItemJsonV700(
        description = "The unique identifier of the Bank on this OBP instance.\n\nExample value: gh.29.uk",
        overrides_static_item = Some(true)
      ),
      JSONFactory700.GlossaryItemJsonV700(
        glossary_item_id = Some("8f2b1c44-1f2a-4c3d-9a7e-5b6c7d8e9f01"),
        title = "Bank.bank_id",
        description = JSONFactory700.GlossaryItemDescriptionJsonV700(
          markdown = "The unique identifier of the Bank on this OBP instance.",
          html = "<p>The unique identifier of the Bank on this OBP instance.</p>"
        ),
        is_dynamic = true,
        overrides_static_item = true,
        shadows_static_glossary_item = true,
        created_by_user_id = Some("9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1"),
        created_at = Some(new java.util.Date()),
        updated_at = Some(new java.util.Date())
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat,
           GlossaryItemNotFound, UpdateGlossaryItemError, UnknownError),
      apiTagDocumentation :: Nil,
      Some(List(canUpdateGlossaryItem)),
      http4sPartialFunction = Some(updateGlossaryItem)
    )

    val deleteGlossaryItem: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "api" / "glossary" / titleSegment =>
        EndpointHelpers.withUserDelete(req) { (_, cc) =>
          for {
            _ <- Future(DynamicGlossaryItems.dynamicGlossaryItem.vend.getDynamicGlossaryItemByTitle(titleSegment))
              .map(unboxFullOrFail(_, Some(cc), GlossaryItemNotFound, 404))
            _ <- Future(DynamicGlossaryItems.dynamicGlossaryItem.vend.deleteDynamicGlossaryItem(titleSegment))
              .map(unboxFullOrFail(_, Some(cc), DeleteGlossaryItemError, 400))
            _ = Glossary.dynamicGlossaryItemsChanged()
          } yield ()
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deleteGlossaryItem),
      "DELETE",
      "/api/glossary/TITLE",
      "Delete Glossary Item",
      """Removes a Glossary Item held in the database.
        |
        |Only Items stored in the database can be deleted: a title that only a static Glossary Item has returns 404, since shipped text lives in the API source.
        |
        |If the Item was displacing a static Glossary Item of the same title, the static text is served again from the next call to `GET /obp/v7.0.0/api/glossary`.
        |
        |Authentication is Required.""".stripMargin,
      EmptyBody,
      EmptyBody,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, GlossaryItemNotFound,
           DeleteGlossaryItemError, UnknownError),
      apiTagDocumentation :: Nil,
      Some(List(canDeleteGlossaryItem)),
      http4sPartialFunction = Some(deleteGlossaryItem)
    )

    // ── End The Glossary ────────────────────────────────────────────

    // ── Payee Lookup ──────────────────────────────────────────────────────────
    // Generic "confirmation-of-payee" / pre-payment lookup. Caller supplies
    // an identifier { scheme, address } pair (e.g. {TZ.MSISDN, 255778300336});
    // endpoint resolves to a payee name and returns a short-lived lookup_id
    // that can be quoted in a subsequent transaction-request as evidence the
    // payer saw the resolved name. Auth perimeter is the source account's
    // view: the same view that lets you pay from this account lets you lookup
    // a payee.

    private val PayeeLookupValidCategories: Set[String] = Set("ACCOUNT", "BILL", "UTILITY")
    private val PayeeLookupTtlSeconds: Long = 600 // 10 minutes
    // how many lookups one user may make in an hour
    private def payeeLookupMaxPerUserPerHour: Int =
      APIUtil.getPropsAsIntValue("payee_lookup.max_per_user_per_hour", 30)

    val createPayeeLookup: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / _ / "accounts" / _ / _ / "payees" / "lookup" =>
        EndpointHelpers.withViewAndBodyCreated[JSONFactory700.PostPayeeLookupJsonV700, JSONFactory700.PayeeLookupResponseJsonV700](req) { (user, bankAccount, view, body, cc) =>
          for {
            // only a private view that may pay from this account can look up
            _ <- Helper.booleanToFuture(s"$InsufficientAuthorisationToCreateTransactionRequest Current ViewId(${view.viewId.value})", 403, Some(cc)) {
              !view.isPublic && APIUtil.checkAuthorisationToCreateTransactionRequest(
                view.viewId, BankIdAccountId(bankAccount.bankId, bankAccount.accountId), user, Some(cc)).isDefined
            }
            _ <- Helper.booleanToFuture(s"$PayeeLookupLimitReached At most $payeeLookupMaxPerUserPerHour lookups an hour.", 429, Some(cc)) {
              PayeeLookups.payeeLookup.vend.countPayeeLookupsByUserSince(
                user.userId, new java.util.Date(System.currentTimeMillis() - 60L * 60 * 1000)) < payeeLookupMaxPerUserPerHour
            }
            // 1. identifier.scheme must exist in the registry.
            scheme <- Future(RoutingSchemes.routingScheme.vend.getRoutingScheme(body.identifier.scheme))
              .map(unboxFullOrFail(_, Some(cc), PayeeLookupIdentifierTypeNotRegistered, 400))
            // 2. Scheme must be in a payee-lookup-valid category.
            _ <- Helper.booleanToFuture(PayeeLookupIdentifierTypeWrongCategory, 400, Some(cc)) {
              PayeeLookupValidCategories.contains(scheme.category)
            }
            // 3. identifier.value must match the scheme's address_pattern.
            _ <- Helper.booleanToFuture(PayeeLookupAddressMismatch, 400, Some(cc)) {
              RoutingSchemeValidation.addressMatchesPattern(scheme.addressPattern, body.identifier.value)
            }
            // 4. Resolve payee. In mapped mode the destination account is
            //    located by its account_routing (scheme,address). In adapter
            //    mode the south-side connector handles this.
            payeeBox <- BankConnector.connector.vend
              .getBankAccountByRouting(None, body.identifier.scheme, body.identifier.value, Some(cc))
              .map(_._1)
            payeeAccount <- Future {
              unboxFullOrFail(payeeBox, Some(cc), PayeeNotFound, 404)
            }
            // 5. Persist a lookup record with a 10-minute TTL.
            lookupId = APIUtil.generateUUID()
            stored <- Future {
              PayeeLookups.payeeLookup.vend.createPayeeLookup(
                lookupId = lookupId,
                identifierType = body.identifier.scheme,
                identifier = body.identifier.value,
                fspId = body.identifier.fsp_id,
                networkProvider = None,
                fullName = payeeAccount.label,
                accountCategory = None,
                accountType = Some(payeeAccount.accountType),
                identityType = None,
                identityValue = None,
                fromBankId = bankAccount.bankId.value,
                fromAccountId = bankAccount.accountId.value,
                createdByUserId = user.userId,
                ttlSeconds = PayeeLookupTtlSeconds
              )
            }.map(unboxFullOrFail(_, Some(cc), PayeeLookupCreateError, 500))
          } yield JSONFactory700.PayeeLookupResponseJsonV700(
            lookup_id = stored.lookupId,
            expires_at = stored.expiresAt,
            identifier = JSONFactory700.QualifiedIdentifierJsonV700(
              scheme = stored.identifierType,
              value = stored.identifier,
              fsp_id = stored.fspId
            ),
            network_provider = stored.networkProvider,
            full_name = stored.fullName,
            account_category = stored.accountCategory,
            account_type = stored.accountType,
            identity = None
          )
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createPayeeLookup),
      "POST",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/VIEW_ID/payees/lookup",
      "Create Payee Lookup",
      """Look up a payee (Confirmation-of-Payee) before initiating a payment.
        |
        |The endpoint is **polymorphic on `identifier.scheme`**: pass any registered routing scheme as the `identifier.scheme` and the corresponding `identifier.value`. The scheme's `category` must be one of ACCOUNT, BILL, UTILITY for it to be valid here.
        |
        |The `identifier` is a `QualifiedIdentifier` — `scheme` and `value` travel as a pair because neither is meaningful on its own. Optionally include `fsp_id` (Financial Service Provider) for multi-FSP namespaces where the same value may live with different providers (e.g. TZ.MSISDN); for such namespaces `scheme + value` alone may not uniquely identify the wallet.
        |
        |Examples:
        |- Mobile-money / TIPS payee: `identifier: { scheme: TZ.MSISDN, value: 255778300336, fsp_id: 503 }`
        |- TIPS bank-account name verify: `identifier: { scheme: TZ.BANK_ACCOUNT, value: 24110000296 }`
        |- Bill inquiry: `identifier: { scheme: TZ.BILL_CONTROL_NUMBER, value: 991043383705 }`
        |- Utility meter inquiry: `identifier: { scheme: TZ.UTILITY_METER, value: 24730238417 }`
        |
        |The response includes a `lookup_id` valid for 10 minutes. A subsequent transaction-request can quote it via `verified_payee_lookup_id` to prove the payer saw the resolved name (Confirmation-of-Payee handshake).
        |
        |Authentication is Required. The view in the path (`/banks/BANK_ID/accounts/ACCOUNT_ID/VIEW_ID`) must let the caller pay from the source account: it must have the permission `can_add_transaction_request_to_any_account` or `can_add_transaction_request_to_beneficiary`, or the caller must have the Role CanCreateAnyTransactionRequest. A public view is refused.
        |
        |Each User may make at most `payee_lookup.max_per_user_per_hour` lookups in an hour (30 if the prop is not set). Beyond that, the endpoint returns 429.""".stripMargin,
      JSONFactory700.PostPayeeLookupJsonV700(
        identifier = JSONFactory700.QualifiedIdentifierJsonV700(
          scheme = "TZ.MSISDN", value = "255778300336", fsp_id = Some("503")
        )
      ),
      JSONFactory700.PayeeLookupResponseJsonV700(
        lookup_id = "lkp_01HXY7Z8AB9C0D1E2F3G4H5J6K",
        expires_at = new java.util.Date(System.currentTimeMillis() + 10L * 60 * 1000),
        identifier = JSONFactory700.QualifiedIdentifierJsonV700(
          scheme = "TZ.MSISDN", value = "255778300336", fsp_id = Some("503")
        ),
        network_provider = Some("PROVIDERA"),
        full_name = "Jane Doe",
        account_category = Some("PERSON"),
        account_type = Some("WALLET"),
        identity = None
      ),
      List($AuthenticatedUserIsRequired, InvalidJsonFormat,
           InsufficientAuthorisationToCreateTransactionRequest, PayeeLookupLimitReached,
           PayeeLookupIdentifierTypeNotRegistered, PayeeLookupIdentifierTypeWrongCategory,
           PayeeLookupAddressMismatch, PayeeNotFound, PayeeLookupCreateError, UnknownError),
      apiTagPayee :: apiTagAccount :: Nil,
      None,
      http4sPartialFunction = Some(createPayeeLookup)
    )

    // ── End Payee Lookup ──────────────────────────────────────────────────────

    // ── MOBILE_WALLET transaction request ─────────────────────────────────────
    // POST to a mobile-money wallet identified by an MSISDN. In mapped mode the
    // destination resolves via the country-qualified MSISDN routing scheme
    // (defaults to TZ.MSISDN; override via `country_code`). The endpoint plugs
    // into the existing v400 payment pipeline so the standard transaction-request
    // response shape is preserved.

    val createTransactionRequestMobileWallet: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / _ / "accounts" / _ / _ / "transaction-request-types" / "MOBILE_WALLET" / "transaction-requests" =>
        EndpointHelpers.withViewAndBodyCreated[JSONFactory700.TransactionRequestBodyMobileWalletJsonV700, JSONFactory700.TransactionRequestWithChargeMobileWalletJsonV700](req) { (user, fromAccount, view, body, cc) =>
          val countryCode = body.country_code.getOrElse("TZ")
          val msisdnScheme = s"${countryCode}.MSISDN"
          val chargePolicy = body.charge_policy.getOrElse("SHARED")
          val callCtx = Some(cc)
          for {
            // 1. The MSISDN routing scheme must exist in the registry and
            //    msisdn must match its address_pattern.
            scheme <- Future(RoutingSchemes.routingScheme.vend.getRoutingScheme(msisdnScheme))
              .map(unboxFullOrFail(_, callCtx, PayeeLookupIdentifierTypeNotRegistered, 400))
            _ <- Helper.booleanToFuture(MobileWalletInvalidMsisdn, 400, callCtx) {
              RoutingSchemeValidation.addressMatchesPattern(scheme.addressPattern, body.to.msisdn)
            }
            // 2. If the caller provided a verified_payee_lookup_id, validate it
            //    is unexpired AND matches the supplied msisdn. This is the
            //    Confirmation-of-Payee handshake.
            _ <- body.verified_payee_lookup_id match {
              case Some(lkpId) =>
                for {
                  lkp <- Future(PayeeLookups.payeeLookup.vend.getActivePayeeLookup(lkpId))
                    .map(unboxFullOrFail(_, callCtx, PayeeLookupExpiredOrNotFound, 400))
                  _ <- Helper.booleanToFuture(PayeeLookupMismatch, 400, callCtx) {
                    lkp.identifier == body.to.msisdn && lkp.identifierType == msisdnScheme
                  }
                } yield ()
              case None => Future.successful(())
            }
            // 3. Resolve destination account via routing (mapped-mode path).
            destinationBox <- BankConnector.connector.vend
              .getBankAccountByRouting(None, msisdnScheme, body.to.msisdn, callCtx)
              .map(_._1)
            toAccount <- Future {
              unboxFullOrFail(destinationBox, callCtx, MobileWalletDestinationNotFound, 404)
            }
            // 4. Standard view authorisation check (same as v4 COUNTERPARTY).
            _ <- NewStyle.function.checkAuthorisationToCreateTransactionRequest(
              view.viewId, BankIdAccountId(fromAccount.bankId, fromAccount.accountId), user, callCtx
            )
            // a view that may pay only its beneficiaries pays a wallet saved as one
            payee <- code.bankconnectors.LocalMappedConnectorInternal.beneficiaryPaid(
              APIUtil.canOnlyPayBeneficiaries(view.viewId, BankIdAccountId(fromAccount.bankId, fromAccount.accountId), user, callCtx),
              view.viewId, fromAccount, body.value, callCtx
            )(code.bankconnectors.LocalMappedConnectorInternal.paysTo(toAccount, callCtx))
            // 5. Serialise the body to JSON for the connector's audit blob.
            detailsPlain = prettyRender(Extraction.decompose(body))
            // 6. Create the transaction request via the standard pipeline.
            txnReqType = TransactionRequestType("MOBILE_WALLET")
            (tr, _) <- NewStyle.function.createTransactionRequestv400(
              user,
              view.viewId,
              fromAccount,
              toAccount,
              txnReqType,
              body,
              detailsPlain,
              chargePolicy,
              Some(ChallengeType.OBP_TRANSACTION_REQUEST_CHALLENGE),
              // The SCA method configured for this type, as for every other transaction request type.
              getScaMethodAtInstance(txnReqType.value).toOption,
              None,
              callCtx
            )
            _ <- payee.map(code.bankconnectors.LocalMappedConnectorInternal.recordTransactionRequestCounterparty(tr.id, _)).getOrElse(Future.unit)
          } yield JSONFactory700.createTransactionRequestWithChargeMobileWalletJsonV700(tr, body, Nil, Nil)
        }
    }

    val mobileWalletBodyExample = JSONFactory700.TransactionRequestBodyMobileWalletJsonV700(
      to = JSONFactory700.MobileWalletToJsonV700(
        msisdn = "255778300336",
        fsp_id = Some("503"),
        network_provider = Some("PROVIDERA"),
        full_name = Some("Jane Doe"),
        account_category = Some("PERSON"),
        account_type = Some("WALLET"),
        identity = None
      ),
      value = com.openbankproject.commons.model.AmountOfMoneyJsonV121(currency = "TZS", amount = "1000"),
      description = "wallet payment",
      client_reference = Some("ref-0001"),
      verified_payee_lookup_id = None,
      country_code = Some("TZ"),
      data_fields = Some(List(JSONFactory700.MobileWalletDataFieldJsonV700("fieldName1", "fieldValue1"))),
      charge_policy = Some("SHARED")
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createTransactionRequestMobileWallet),
      "POST",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/VIEW_ID/transaction-request-types/MOBILE_WALLET/transaction-requests",
      "Create Transaction Request (MOBILE_WALLET)",
      """Initiate a payment to a mobile-money wallet identified by an MSISDN (phone number).
        |
        |The destination wallet is resolved via the country-qualified MSISDN routing scheme — by default `TZ.MSISDN`; override via the `country_code` field. The scheme must be registered in the routing-scheme catalogue (`GET /obp/v7.0.0/routing-schemes/TZ.MSISDN`) and the wallet account must have a matching `account_routings` entry.
        |
        |**Confirmation-of-Payee handshake** (optional): call `POST /banks/.../accounts/.../payees/lookup` first, then pass the returned `lookup_id` here as `verified_payee_lookup_id`. The endpoint will reject the request if the lookup has expired or does not match the supplied `msisdn`.
        |
        |**Provider passthrough**: `data_fields` carries arbitrary name/value pairs that adapters can forward to the downstream MNO / TIPS rail without OBP interpretation.
        |
        |Authentication is Required.""".stripMargin,
      mobileWalletBodyExample,
      JSONFactory700.TransactionRequestWithChargeMobileWalletJsonV700(
        id = "4050046c-63b3-4868-8a22-14b4181d33a6",
        `type` = "MOBILE_WALLET",
        from = code.api.v1_4_0.JSONFactory1_4_0.TransactionRequestAccountJsonV140(
          bank_id = "gh.29.uk",
          account_id = "8ca8a7e4-6d02-40e3-a129-0b2bf89de9f1"
        ),
        details = mobileWalletBodyExample,
        transaction_ids = List("902ba3bb-dedd-45e7-9319-2fd3f2cd98a1"),
        status = "COMPLETED",
        start_date = code.api.util.APIUtil.DateWithDayExampleObject,
        end_date = code.api.util.APIUtil.DateWithDayExampleObject,
        challenges = Nil,
        charge = code.api.v2_0_0.TransactionRequestChargeJsonV200(
          summary = "Total charges for completed transaction",
          value = com.openbankproject.commons.model.AmountOfMoneyJsonV121(currency = "TZS", amount = "0.00")
        ),
        attributes = None
      ),
      List($AuthenticatedUserIsRequired, InvalidJsonFormat,
           PayeeLookupIdentifierTypeNotRegistered, MobileWalletInvalidMsisdn,
           PayeeLookupExpiredOrNotFound, PayeeLookupMismatch,
           MobileWalletDestinationNotFound,
           InsufficientAuthorisationToCreateTransactionRequest, CounterpartyLimitValidationError,
           // NotPositiveAmount: the connector refuses an amount that is not above zero, so a payer cannot pull money from the wallet.
           NotPositiveAmount,
           MobileWalletPaymentError, UnknownError),
      apiTagTransactionRequest :: apiTagPayee :: Nil,
      None,
      http4sPartialFunction = Some(createTransactionRequestMobileWallet)
    )

    // ── End MOBILE_WALLET ─────────────────────────────────────────────────────

    // ── UTILITY transaction request ───────────────────────────────────────────
    // Polymorphic bill / utility payment (prepaid utility meter token purchase, bill
    // payment, ...). The destination biller is identified by a QualifiedIdentifier
    // whose `scheme` must be a registered routing scheme of category UTILITY or BILL —
    // e.g. TZ.UTILITY_METER (prepaid electricity meter). Verify the destination first
    // via POST .../payees/lookup, then pay quoting `verified_payee_lookup_id`
    // (Confirmation-of-Payee handshake). Plugs into the v400 payment pipeline.
    // If `callback_url` is supplied, a one-shot callback is registered and the
    // result is POSTed back asynchronously — a failed callback never fails the
    // payment.
    val UtilityValidCategories: Set[String] = Set("UTILITY", "BILL")

    val createTransactionRequestUtility: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / _ / "accounts" / _ / _ / "transaction-request-types" / "UTILITY" / "transaction-requests" =>
        EndpointHelpers.withViewAndBodyCreated[JSONFactory700.TransactionRequestBodyUtilityJsonV700, JSONFactory700.TransactionRequestWithChargeUtilityJsonV700](req) { (user, fromAccount, view, body, cc) =>
          val callCtx = Some(cc)
          val chargePolicy = body.charge_policy.getOrElse("SHARED")
          val callbackUrlProblem = body.callback_url.flatMap(UtilityCallbackDispatcher.urlProblem(_))
          for {
            // only a callback_url OBP may send the result to
            _ <- Helper.booleanToFuture(s"$InvalidUtilityCallbackUrl${callbackUrlProblem.getOrElse("")}", 400, callCtx) {
              callbackUrlProblem.isEmpty
            }
            // 1. identifier.scheme must be a registered routing scheme.
            scheme <- Future(RoutingSchemes.routingScheme.vend.getRoutingScheme(body.to.scheme))
              .map(unboxFullOrFail(_, callCtx, PayeeLookupIdentifierTypeNotRegistered, 400))
            // 2. scheme category must be UTILITY or BILL.
            _ <- Helper.booleanToFuture(UtilityIdentifierTypeWrongCategory, 400, callCtx) {
              UtilityValidCategories.contains(scheme.category)
            }
            // 3. identifier.value must match the scheme's address_pattern.
            _ <- Helper.booleanToFuture(UtilityInvalidIdentifier, 400, callCtx) {
              RoutingSchemeValidation.addressMatchesPattern(scheme.addressPattern, body.to.value)
            }
            // 4. optional Confirmation-of-Payee handshake against a prior lookup.
            _ <- body.verified_payee_lookup_id match {
              case Some(lkpId) =>
                for {
                  lkp <- Future(PayeeLookups.payeeLookup.vend.getActivePayeeLookup(lkpId))
                    .map(unboxFullOrFail(_, callCtx, PayeeLookupExpiredOrNotFound, 400))
                  _ <- Helper.booleanToFuture(PayeeLookupMismatch, 400, callCtx) {
                    lkp.identifier == body.to.value && lkp.identifierType == body.to.scheme
                  }
                } yield ()
              case None => Future.successful(())
            }
            // 5. resolve the destination biller/utility account via routing.
            destinationBox <- BankConnector.connector.vend
              .getBankAccountByRouting(None, body.to.scheme, body.to.value, callCtx)
              .map(_._1)
            toAccount <- Future {
              unboxFullOrFail(destinationBox, callCtx, UtilityDestinationNotFound, 404)
            }
            // 6. standard view authorisation check (same as v4 COUNTERPARTY).
            _ <- NewStyle.function.checkAuthorisationToCreateTransactionRequest(
              view.viewId, BankIdAccountId(fromAccount.bankId, fromAccount.accountId), user, callCtx
            )
            // a view that may pay only its beneficiaries pays a biller saved as one
            payee <- code.bankconnectors.LocalMappedConnectorInternal.beneficiaryPaid(
              APIUtil.canOnlyPayBeneficiaries(view.viewId, BankIdAccountId(fromAccount.bankId, fromAccount.accountId), user, callCtx),
              view.viewId, fromAccount, body.value, callCtx
            )(code.bankconnectors.LocalMappedConnectorInternal.paysTo(toAccount, callCtx))
            // 7. serialise the body to JSON for the connector's audit blob.
            detailsPlain = prettyRender(Extraction.decompose(body))
            // 8. create the transaction request via the standard pipeline.
            txnReqType = TransactionRequestType("UTILITY")
            (tr, _) <- NewStyle.function.createTransactionRequestv400(
              user,
              view.viewId,
              fromAccount,
              toAccount,
              txnReqType,
              body,
              detailsPlain,
              chargePolicy,
              Some(ChallengeType.OBP_TRANSACTION_REQUEST_CHALLENGE),
              // The SCA method configured for this type, as for every other transaction request type.
              getScaMethodAtInstance(txnReqType.value).toOption,
              None,
              callCtx
            )
            _ <- payee.map(code.bankconnectors.LocalMappedConnectorInternal.recordTransactionRequestCounterparty(tr.id, _)).getOrElse(Future.unit)
            // 9. Register the one-shot result callback (step c), if asked. It is NOT fired
            //    here: the vend is asynchronous, so the token does not yet exist. The callback
            //    is fired by createUtilityVendResult once the rail delivers the vend result —
            //    carrying the real token, and from a separate, already-committed request (which
            //    also avoids racing this request's transaction commit).
            callbackJson = body.callback_url.flatMap { url =>
              val callbackId = APIUtil.generateUUID()
              UtilityPaymentCallbacks.utilityPaymentCallback.vend.createCallback(
                callbackId = callbackId,
                transactionRequestId = tr.id.value,
                callbackUrl = url,
                identifierType = body.to.scheme,
                identifier = body.to.value,
                fromBankId = fromAccount.bankId.value,
                fromAccountId = fromAccount.accountId.value,
                createdByUserId = user.userId
              ).toOption.map { stored =>
                JSONFactory700.UtilityCallbackJsonV700(
                  callback_id = stored.callbackId,
                  callback_url = stored.callbackUrl,
                  status = stored.status
                )
              }
            }
            // vend_result is None at creation — it arrives asynchronously via createUtilityVendResult.
          } yield JSONFactory700.createTransactionRequestWithChargeUtilityJsonV700(tr, body, callbackJson, None, Nil, Nil)
        }
    }

    val utilityBodyExample = JSONFactory700.TransactionRequestBodyUtilityJsonV700(
      to = JSONFactory700.QualifiedIdentifierJsonV700(
        scheme = "TZ.UTILITY_METER", value = "24730238417", fsp_id = None
      ),
      value = com.openbankproject.commons.model.AmountOfMoneyJsonV121(currency = "TZS", amount = "1000"),
      description = "Prepaid utility meter token purchase",
      client_reference = Some("ref-0001"),
      verified_payee_lookup_id = None,
      payer = Some(JSONFactory700.UtilityPayerJsonV700(
        phone = Some("255700000000"),
        name = Some("Jane Doe"),
        email = Some("jane.doe@example.com")
      )),
      callback_url = Some("https://example.com/utility/callback"),
      data_fields = None,
      charge_policy = Some("SHARED")
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createTransactionRequestUtility),
      "POST",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/VIEW_ID/transaction-request-types/UTILITY/transaction-requests",
      "Create Transaction Request (UTILITY)",
      """Initiate a bill / utility payment — e.g. a prepaid-electricity meter token purchase, or a bill payment.
        |
        |The endpoint is **polymorphic on `to.scheme`**: the destination biller is identified by a `QualifiedIdentifier` whose `scheme` must be a registered routing scheme of category **UTILITY** or **BILL** (e.g. `TZ.UTILITY_METER`, `TZ.BILL_CONTROL_NUMBER`). The scheme must be registered in the routing-scheme catalogue (`GET /obp/v7.0.0/routing-schemes/TZ.UTILITY_METER`) and `to.value` must match its `address_pattern`.
        |
        |**Confirmation-of-Payee handshake** (recommended): call `POST /banks/.../accounts/.../payees/lookup` first (the meter-number / control-number inquiry), then pass the returned `lookup_id` here as `verified_payee_lookup_id`. The endpoint rejects the request if the lookup has expired or does not match the supplied identifier.
        |
        |**Payer block**: `payer` carries the depositor's phone / name / email for the biller receipt.
        |
        |**Callback** (optional): supply `callback_url` to register a one-shot callback. The vend is asynchronous — the electricity token does not exist yet at creation, so the response returns `vend_result: null` and the registered callback's status is `REGISTERED`. Once the downstream rail delivers the vend result (via the system endpoint `POST /banks/BANK_ID/utility-payments/UTILITY_TRANSACTION_REQUEST_ID/vend-result`), OBP records the token/receipt on the transaction request and POSTs the enriched result to `callback_url`. A failed or unreachable callback never fails the payment.
        |
        |The `callback_url` must use https and must not point at a loopback, private or link-local address, or at this OBP instance. When the instance sets `utility_payment.callback_allowed_hosts`, its host must also be one of those hosts. Otherwise the request is refused with 400.
        |
        |**Provider passthrough**: `data_fields` carries arbitrary name/value pairs that adapters forward to the downstream rail without OBP interpretation.
        |
        |Authentication is Required.""".stripMargin,
      utilityBodyExample,
      JSONFactory700.TransactionRequestWithChargeUtilityJsonV700(
        id = "4050046c-63b3-4868-8a22-14b4181d33a6",
        `type` = "UTILITY",
        from = code.api.v1_4_0.JSONFactory1_4_0.TransactionRequestAccountJsonV140(
          bank_id = "gh.29.uk",
          account_id = "8ca8a7e4-6d02-40e3-a129-0b2bf89de9f1"
        ),
        details = utilityBodyExample,
        transaction_ids = List("902ba3bb-dedd-45e7-9319-2fd3f2cd98a1"),
        status = "COMPLETED",
        start_date = code.api.util.APIUtil.DateWithDayExampleObject,
        end_date = code.api.util.APIUtil.DateWithDayExampleObject,
        challenges = Nil,
        charge = code.api.v2_0_0.TransactionRequestChargeJsonV200(
          summary = "Total charges for completed transaction",
          value = com.openbankproject.commons.model.AmountOfMoneyJsonV121(currency = "TZS", amount = "0.00")
        ),
        callback = Some(JSONFactory700.UtilityCallbackJsonV700(
          callback_id = "cbk_01HXY7Z8AB9C0D1E2F3G4H5J6K",
          callback_url = "https://example.com/utility/callback",
          status = "REGISTERED"
        )),
        vend_result = None,
        attributes = None
      ),
      List($AuthenticatedUserIsRequired, InvalidJsonFormat, InvalidUtilityCallbackUrl,
           PayeeLookupIdentifierTypeNotRegistered, UtilityIdentifierTypeWrongCategory,
           UtilityInvalidIdentifier, PayeeLookupExpiredOrNotFound, PayeeLookupMismatch,
           UtilityDestinationNotFound,
           InsufficientAuthorisationToCreateTransactionRequest, CounterpartyLimitValidationError,
           // NotPositiveAmount: the connector refuses an amount that is not above zero, so a payer cannot pull money from the biller.
           NotPositiveAmount,
           UtilityPaymentError, UnknownError),
      apiTagTransactionRequest :: apiTagPayee :: Nil,
      None,
      http4sPartialFunction = Some(createTransactionRequestUtility)
    )

    // ── UTILITY vend-result delivery (inbound, asynchronous) ───────────────────
    // The downstream rail/adapter calls this once the utility vend settles, delivering
    // the token / receipt (e.g. a 20-digit STS prepaid-electricity token). OBP persists the
    // vend fields as transaction-request attributes and — if the payer registered a
    // callback_url on the original request — POSTs the vend result to it. The rail is a
    // trusted system actor, gated by canCreateUtilityVendResult. Returns 200.
    // System path: a flat /utility-payments/UTILITY_TRANSACTION_REQUEST_ID segment avoids
    // ACCOUNT_ID/VIEW_ID middleware resolution (the rail has no view on the payer's account).
    val createUtilityVendResult: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / _ / "utility-payments" / trIdStr / "vend-result" =>
        EndpointHelpers.withUserAndBody[JSONFactory700.PostUtilityVendResultJsonV700, JSONFactory700.UtilityVendResultResponseJsonV700](req) { (_, body, cc) =>
          val callCtx = Some(cc)
          val trId = com.openbankproject.commons.model.TransactionRequestId(trIdStr)
          // Only present fields are persisted; the vend status is always written.
          val attrs: List[(String, String)] =
            (JSONFactory700.UtilityVendAttribute.VendStatus -> body.status) :: List(
              body.token.map(JSONFactory700.UtilityVendAttribute.Token -> _),
              body.rcpt_num.map(JSONFactory700.UtilityVendAttribute.RcptNum -> _),
              body.units.map(JSONFactory700.UtilityVendAttribute.Units -> _),
              body.provider_reference.map(JSONFactory700.UtilityVendAttribute.ProviderReference -> _),
              body.provider_message.map(JSONFactory700.UtilityVendAttribute.ProviderMessage -> _)
            ).flatten
          for {
            // 1. The transaction request must exist (404 otherwise).
            (tr, _) <- Future(BankConnector.connector.vend.getTransactionRequestImpl(trId, callCtx))
              .map(unboxFullOrFail(_, callCtx, UtilityTransactionRequestNotFound, 404))
            bankId = BankId(tr.from.bank_id)
            // 2. Persist the vend fields as transaction-request attributes.
            _ <- Future.sequence(attrs.map { case (name, value) =>
              NewStyle.function.createOrUpdateTransactionRequestAttribute(
                bankId, trId, None, name,
                com.openbankproject.commons.model.enums.TransactionRequestAttributeType.STRING, value, callCtx
              )
            })
            // 3. Read attributes back and project the typed vend_result.
            (attributes, _) <- NewStyle.function.getTransactionRequestAttributesFromProvider(trId, callCtx)
            vendResult = JSONFactory700.utilityVendResultFromAttributes(attributes)
            // 4. If the payer registered a callback, deliver the vend result to it. The callback
            //    row was committed by the create request, so the dispatcher's async status update
            //    no longer races an uncommitted row. A failed callback never fails this request.
            callbackJson = UtilityPaymentCallbacks.utilityPaymentCallback.vend
              .getCallbackByTransactionRequestId(trIdStr).toOption.map { cb =>
                val payload = prettyRender(Extraction.decompose(
                  JSONFactory700.UtilityVendResultResponseJsonV700(
                    transaction_request_id = tr.id.value, `type` = tr.`type`,
                    status = tr.status, vend_result = vendResult, callback = None
                  )
                ))
                UtilityCallbackDispatcher.deliver(cb.callbackId, cb.callbackUrl, payload)
                JSONFactory700.UtilityCallbackJsonV700(
                  callback_id = cb.callbackId, callback_url = cb.callbackUrl, status = cb.status
                )
              }
          } yield JSONFactory700.UtilityVendResultResponseJsonV700(
            transaction_request_id = tr.id.value, `type` = tr.`type`,
            status = tr.status, vend_result = vendResult, callback = callbackJson
          )
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createUtilityVendResult),
      "POST",
      "/banks/BANK_ID/utility-payments/UTILITY_TRANSACTION_REQUEST_ID/vend-result",
      "Deliver UTILITY Vend Result",
      """**System endpoint** — called by the downstream rail/adapter (not the payer) to deliver the
        |asynchronous result of a UTILITY payment, e.g. a prepaid-electricity purchase.
        |
        |The vend is asynchronous: the original `POST .../transaction-request-types/UTILITY/transaction-requests`
        |returns immediately with `vend_result: null`, and the actual deliverable — the **STS prepaid token**
        |(typically 20 digits) plus receipt (`rcpt_num`, `units`, `provider_reference`) — arrives here once the
        |rail settles the vend. OBP records the vend fields as attributes on the transaction request and,
        |if the payer registered a `callback_url`, POSTs this vend result to that URL (a failed or
        |unreachable callback never fails this request).
        |
        |`UTILITY_TRANSACTION_REQUEST_ID` is the `id` returned by the original UTILITY transaction request.
        |
        |Requires the `CanCreateUtilityVendResult` system entitlement.""".stripMargin,
      JSONFactory700.PostUtilityVendResultJsonV700(
        status = "COMPLETED",
        token = Some("1234 5678 9012 3456 7890"),
        rcpt_num = Some("202306141018422348674"),
        units = Some("46.5"),
        provider_reference = Some("REF800930701197"),
        provider_message = Some("Vend successful")
      ),
      JSONFactory700.UtilityVendResultResponseJsonV700(
        transaction_request_id = "4050046c-63b3-4868-8a22-14b4181d33a6",
        `type` = "UTILITY",
        status = "COMPLETED",
        vend_result = Some(JSONFactory700.UtilityVendResultJsonV700(
          status = "COMPLETED",
          token = Some("1234 5678 9012 3456 7890"),
          rcpt_num = Some("202306141018422348674"),
          units = Some("46.5"),
          provider_reference = Some("REF800930701197"),
          provider_message = Some("Vend successful")
        )),
        callback = Some(JSONFactory700.UtilityCallbackJsonV700(
          callback_id = "cbk_01HXY7Z8AB9C0D1E2F3G4H5J6K",
          callback_url = "https://example.com/utility/callback",
          status = "REGISTERED"
        ))
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat,
           UtilityTransactionRequestNotFound, UnknownError),
      apiTagTransactionRequest :: apiTagPayee :: Nil,
      Some(List(canCreateUtilityVendResult)),
      http4sPartialFunction = Some(createUtilityVendResult)
    )

    // ── End UTILITY ───────────────────────────────────────────────────────────

    // ── OPEN_CORRIDOR_PROMISE transaction request ─────────────────────────────
    // Travel-Rule-friendly TR with FATF Recommendation 16 originator block.
    // Money-movement is identical to SIMPLE; the originator is persisted as a
    // side-car on the TR row and surfaced on the v7 response. Lives natively at
    // v7 (rather than bridging to v4) because only v7's response shape carries
    // the originator block.
    val createTransactionRequestOpenCorridor: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / _ / "accounts" / _ / _ / "transaction-request-types" / "OPEN_CORRIDOR_PROMISE" / "transaction-requests" =>
        EndpointHelpers.withViewAndBodyCreated[JSONFactory700.TransactionRequestBodyOpenCorridorJsonV700, JSONFactory700.TransactionRequestWithChargeOpenCorridorJsonV700](req) { (user, fromAccount, view, body, cc) =>
          val callCtx = Some(cc)
          for {
            // The same switch as settling: a promise that could never be settled here is refused up front.
            _ <- code.util.Helper.booleanToFuture(OpenCorridorDisabled, cc = callCtx) {
              APIUtil.getPropsAsBoolValue("open_corridor_enabled", false)
            }
            _ <- NewStyle.function.checkAuthorisationToCreateTransactionRequest(
              view.viewId, BankIdAccountId(fromAccount.bankId, fromAccount.accountId), user, callCtx
            )
            // a view that may pay only its beneficiaries promises only to one saved on it
            _ <- code.bankconnectors.LocalMappedConnectorInternal.beneficiaryPaid(
              APIUtil.canOnlyPayBeneficiaries(view.viewId, BankIdAccountId(fromAccount.bankId, fromAccount.accountId), user, callCtx),
              view.viewId, fromAccount, body.value, callCtx
            )(code.bankconnectors.LocalMappedConnectorInternal.hasRouting(body.to))
            (tr, routeJson, _) <- code.bankconnectors.opencorridor.OpenCorridorProcessor.create(
              user, fromAccount.bankId, fromAccount.accountId, view.viewId, fromAccount, body, callCtx
            )
            (originatorJson, _) <- JSONFactory700.buildTransactionRequestOriginatorJson(tr, callCtx)
          } yield JSONFactory700.createTransactionRequestWithChargeOpenCorridorJsonV700(tr, body, originatorJson, Nil, Some(routeJson))
        }
    }

    val openCorridorBodyExample = JSONFactory700.TransactionRequestBodyOpenCorridorJsonV700(
      to = code.api.v4_0_0.PostSimpleCounterpartyJson400(
        name = "Other Bank",
        description = "Beneficiary at receiving institution",
        other_bank_routing_scheme = "BIC",
        other_bank_routing_address = "DEUTDEFF",
        other_account_routing_scheme = "IBAN",
        other_account_routing_address = "DE89 3704 0044 0532 0130 00",
        other_account_secondary_routing_scheme = "",
        other_account_secondary_routing_address = "",
        other_branch_routing_scheme = "",
        other_branch_routing_address = ""
      ),
      value = com.openbankproject.commons.model.AmountOfMoneyJsonV121(currency = "EUR", amount = "100.00"),
      description = "Open Corridor Travel-Rule payment",
      charge_policy = "SHARED",
      originator = com.openbankproject.commons.model.TransactionRequestOriginator(
        name = "Alice Sender",
        address = "1 Sender Street, London, UK",
        account_routing = com.openbankproject.commons.model.TransactionRequestOriginatorAccountRouting(
          scheme = "IBAN",
          address = "GB29 NWBK 6016 1331 9268 19"
        )
      ),
      future_date = None
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createTransactionRequestOpenCorridor),
      "POST",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/VIEW_ID/transaction-request-types/OPEN_CORRIDOR_PROMISE/transaction-requests",
      "Create Transaction Request (OPEN_CORRIDOR_PROMISE)",
      """Initiate an OPEN_CORRIDOR_PROMISE Transaction Request — an Open Corridor Travel-Rule-friendly payment that carries FATF Recommendation 16 originator information about the actual payer.
        |
        |The beneficiary routing fields are the same shape as the SIMPLE transaction request type, and the `originator` block is mandatory and persisted alongside the transaction request. The v7 response includes a populated originator block.
        |
        |An OPEN_CORRIDOR_PROMISE does not post a Transaction at create time: the request is held at status `PENDING` as a promise, accumulating for bilateral netting. The Open Corridor settle step later nets all pending promises between a bank pair and posts one net Transaction, at which point covered promises become `COMPLETED`.
        |
        |Requires `open_corridor_enabled=true` on this instance. Whether it is on shows in GET /banks/BANK_ID/transaction-request-types, which lists OPEN_CORRIDOR_PROMISE exactly when it is.
        |
        |**Paying a bank on another OBP instance.** `to` always names the beneficiary's own bank. When that bank is a member of this OBP instance, it is paid directly. When it is not, OBP-API pays it through a hub: a member with a valid onward route to it, in the currency sent. OBP-API chooses the hub among those the sending bank's routing policy approves, in the policy's order of preference. It never uses a route to a country or OBP instance the policy excludes. The payment is then made to the hub, which carries it on to the beneficiary bank. Its credit notification names the beneficiary bank and what the beneficiary receives. See Get and Update Open Corridor Routing Policy, and Get Onward Routes.
        |
        |`beneficiary_currency` is optional. Set it when the beneficiary is to receive a different currency from `value.currency`. Only a hub that converts can carry such a payment. Before anything is sent, OBP-API works out the amount received from the hub's current rate on its onward route. The amount is rounded down to the currency's smallest unit.
        |
        |`open_corridor_route` in the response shows the route. `next_bank_id` is the member this payment is made to, and `via_hub` says whether it is a hub. `beneficiary_bank`, `beneficiary_value` and `rate` describe the onward leg.
        |
        |A payment is refused with OBP-40070 when no member reaches the bank in the currency sent. It is refused with OBP-40071 when hubs reach the bank but the routing policy allows none of them. It is refused with OBP-40072 when the approved hubs disagree about where the bank is. Each message gives the reason.
        |
        |The caller is either a User with account access to VIEW_ID, or an application acting as itself (OAuth2 client credentials) whose Consumer has been given access to VIEW_ID of this account (see Consumer Account Access). The view needs `can_add_transaction_request_to_any_account` or `can_add_transaction_request_to_beneficiary`. The Transaction Request records the Consumer that created it.
        |
        |Authentication is Required.""".stripMargin,
      openCorridorBodyExample,
      JSONFactory700.TransactionRequestWithChargeOpenCorridorJsonV700(
        id = "4050046c-63b3-4868-8a22-14b4181d33a6",
        `type` = "OPEN_CORRIDOR_PROMISE",
        from = code.api.v1_4_0.JSONFactory1_4_0.TransactionRequestAccountJsonV140(
          bank_id = "gh.29.uk",
          account_id = "8ca8a7e4-6d02-40e3-a129-0b2bf89de9f1"
        ),
        details = openCorridorBodyExample,
        // Promises are held at PENDING with no posted Transaction: they accumulate for
        // bilateral netting and the settle-pair step posts the net later.
        transaction_ids = Nil,
        status = "PENDING",
        start_date = code.api.util.APIUtil.DateWithDayExampleObject,
        end_date = code.api.util.APIUtil.DateWithDayExampleObject,
        challenges = Nil,
        charge = code.api.v2_0_0.TransactionRequestChargeJsonV200(
          summary = "Total charges for completed transaction",
          value = com.openbankproject.commons.model.AmountOfMoneyJsonV121(currency = "EUR", amount = "0.00")
        ),
        originator = Some(JSONFactory700.TransactionRequestOriginatorJsonV700(
          name = "Alice Sender",
          address = "1 Sender Street, London, UK",
          account_routing = JSONFactory700.TransactionRequestOriginatorAccountRoutingJsonV700(
            scheme = "IBAN",
            address = "GB29 NWBK 6016 1331 9268 19"
          ),
          source = "explicit"
        )),
        open_corridor_route = Some(JSONFactory700.OpenCorridorRouteJsonV700(
          via_hub = false,
          next_bank_id = "deutde.bank",
          beneficiary_bank = None,
          beneficiary_value = com.openbankproject.commons.model.AmountOfMoneyJsonV121(currency = "EUR", amount = "100.00"),
          rate = None
        ))
      ),
      List($AuthenticatedUserIsRequired, OpenCorridorDisabled, InvalidJsonFormat, InvalidJsonValue,
           CounterpartyBeneficiaryPermit, InvalidChargePolicy,
           InsufficientAuthorisationToCreateTransactionRequest, CounterpartyLimitValidationError,
           OpenCorridorNoOnwardRoute, OpenCorridorRouteNotAllowedByPolicy, OpenCorridorConflictingOnwardRoutes,
           OpenCorridorDirectPaymentCannotConvert,
           // NotPositiveAmount: the connector refuses an amount that is not above zero, so a negative promise is never netted.
           NotPositiveAmount,
           UnknownError),
      apiTagTransactionRequest :: Nil,
      None,
      http4sPartialFunction = Some(createTransactionRequestOpenCorridor)
    )

    // ── OPEN_CORRIDOR promise report-back (salt relay intake) ────────────────
    // After the bank's Bank Node writes the Promise commitment on-chain, it reports
    // the tx hash and the commit–reveal evidence (commitment, salt, preimage) back
    // here. OBP-API stores them as Transaction Request attributes on the PENDING
    // promise TR and later relays the evidence to the beneficiary bank inside
    // obp_credit_notification. The evidence is opaque to OBP-API.
    val attachOpenCorridorPromise: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / _ / "accounts" / _ / "transaction-requests" / transactionRequestIdStr / "open-corridor" / "promise" if transactionRequestIdStr.nonEmpty =>
        EndpointHelpers.withUserAndBankAndBodyCreated[JSONFactory700.PostOpenCorridorPromiseJsonV700, JSONFactory700.OpenCorridorPromiseJsonV700](req) { (user, bank, body, cc) =>
          for {
            account <- scala.concurrent.Future(cc.bankAccount.getOrElse(throw new RuntimeException(BankAccountNotFound)))
            (promiseJson, _) <- code.bankconnectors.opencorridor.OpenCorridorProcessor.attachPromiseEvidence(
              user, bank.bankId, account.accountId,
              com.openbankproject.commons.model.TransactionRequestId(transactionRequestIdStr), body, Some(cc)
            )
          } yield promiseJson
        }
    }

    val openCorridorPromiseBodyExample = JSONFactory700.PostOpenCorridorPromiseJsonV700(
      tx_hash = "63eacfe3dbc133f922d461bd3e6488ce21d55f03c5131cd79c965fe2e7491642",
      blockchain = "cardano",
      commitment = "9c56cc51b374c3ba189210d5b6d4bf57790d351c96c47c02190ecf1e430ba0d1",
      salt = "5f4dcc3b5aa765d61d8327deb882cf99",
      preimage = "{\"tx_request_id\":\"tr-abc-123\",\"instruction\":\"...\"}"
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(attachOpenCorridorPromise),
      "POST",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/transaction-requests/TRANSACTION_REQUEST_ID/open-corridor/promise",
      "Attach Open Corridor Promise Evidence",
      """Attach on-chain promise evidence to a PENDING OPEN_CORRIDOR_PROMISE Transaction Request.
        |
        |Called by the bank's own Bank Node (machine-to-machine) after it has written the Promise commitment to the blockchain. The body carries the transaction hash of the on-chain write plus the commit–reveal evidence: the `commitment` (the hash written on-chain), the `salt`, and the `preimage`. OBP-API stores these as Transaction Request attributes. On the first successful attach, it relays them to the beneficiary bank in the `obp_credit_notification` message, through the transactional outbox. The beneficiary bank can then check `SHA-256(salt ‖ preimage)` against the on-chain commitment without the originating bank's help. On the strength of that checked promise, it can credit its customer before settlement.
        |
        |The evidence fields are opaque strings to OBP-API — they are stored and relayed verbatim, never parsed.
        |
        |The bank must have published the wallet its Bank Node signs with: an account routing with the scheme CARDANO on its OBP-INCOMING-SETTLEMENT-ACCOUNT. The credit notification names that wallet. The beneficiary bank credits nothing until it has checked that this wallet signed the promise on the chain. A bank that has not published its wallet cannot report a promise (OBP-40078).
        |
        |This call is idempotent: re-posting identical evidence returns the stored record. Posting different evidence for a Transaction Request that already has evidence attached is refused — evidence is append-once and cannot be overwritten.
        |
        |**Who may call it.** A person with the Role CanAttachOpenCorridorPromise at BANK_ID may call it. So may an application whose Consumer holds that Scope at BANK_ID and calls as itself. The bank's Bank Node does this with an OAuth2 client-credentials token.
        |Such a token gives the application a User of its own (provider obp-oidc#client). So `reported_by_user_id` is the application's own User when it acted, and the person's when a person did.
        |A person calling through a Consumer that holds the Scope still needs their own Entitlement.
        |
        |Authentication is Required.""".stripMargin,
      openCorridorPromiseBodyExample,
      JSONFactory700.OpenCorridorPromiseJsonV700(
        transaction_request_id = "4050046c-63b3-4868-8a22-14b4181d33a6",
        transaction_request_status = "PENDING",
        tx_hash = "63eacfe3dbc133f922d461bd3e6488ce21d55f03c5131cd79c965fe2e7491642",
        blockchain = "cardano",
        commitment = "9c56cc51b374c3ba189210d5b6d4bf57790d351c96c47c02190ecf1e430ba0d1",
        salt = "5f4dcc3b5aa765d61d8327deb882cf99",
        preimage = "{\"tx_request_id\":\"tr-abc-123\",\"instruction\":\"...\"}",
        reported_by_user_id = "9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1",
        reported_at = "2026-07-28T10:00:00.000Z"
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, $BankNotFound, $BankAccountNotFound,
           InvalidJsonFormat, InvalidJsonValue, InvalidTransactionRequestId,
           OpenCorridorPromiseTypeMismatch, OpenCorridorPromiseNotPending,
           OpenCorridorPromiseEvidenceConflict, OpenCorridorSignerWalletMissing, TransactionRequestLockFailed, UnknownError),
      apiTagTransactionRequest :: Nil,
      Some(List(canAttachOpenCorridorPromise)),
      http4sPartialFunction = Some(attachOpenCorridorPromise)
    )

    // ── Message outbox (operator) ─────────────────────────────────────────────
    // Read/repair access to the generic transactional outbox. The relay retries
    // transient failures itself; STICKY rows wait here for a human.

    val getMessageOutbox: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "message-outbox" =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          scala.concurrent.Future {
            import code.messageoutbox.MessageOutbox
            val params = req.uri.query.params
            val limit = params.get("limit").flatMap(l => scala.util.Try(l.toInt).toOption)
              .filter(l => l > 0 && l <= 500).getOrElse(100)
            val rows = MessageOutbox.findAllFiltered(
              params.get("status").map(_.trim.toUpperCase).filter(_.nonEmpty),
              params.get("outbox_type").map(_.trim.toUpperCase).filter(_.nonEmpty),
              limit)
            JSONFactory700.MessageOutboxJsonV700(rows.map(JSONFactory700.createMessageOutboxRowJson))
          }
        }
    }

    val retryMessageOutboxRow: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "message-outbox" / outboxIdStr / "retry" =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          import code.messageoutbox.MessageOutbox
          val rowOpt: Option[MessageOutbox] = scala.util.Try(outboxIdStr.toLong).toOption
            .flatMap(id => MessageOutbox.findById(id).toOption)
          for {
            _ <- Helper.booleanToFuture(s"$MessageOutboxRowNotFound OUTBOX_ID: $outboxIdStr", failCode = 404, cc = Some(cc)) {
              rowOpt.isDefined
            }
            row = rowOpt.get
            _ <- Helper.booleanToFuture(s"$MessageOutboxRowNotSticky Current status: ${row.status}.", cc = Some(cc)) {
              row.status == MessageOutbox.STATUS_STICKY
            }
            updated <- scala.concurrent.Future {
              MessageOutbox.resetForRetry(row.id)
                .openOrThrowException("the row just checked must still be readable")
            }
          } yield JSONFactory700.createMessageOutboxRowJson(updated)
        }
    }

    val messageOutboxRowExampleV700 = JSONFactory700.MessageOutboxRowJsonV700(
      outbox_id = 42L,
      outbox_type = "OPEN_CORRIDOR",
      subject_id = "4050046c-63b3-4868-8a22-14b4181d33a6",
      subject_id_type = "transaction_request_id",
      operation_name = "obp_credit_notification",
      target_id = "gh.29.uk",
      status = "STICKY",
      attempts = 3,
      last_error = "OBP-BANK-NODE-COMMITMENT-MISMATCH",
      created_at = "2026-08-09T15:17:02.000Z",
      updated_at = "2026-08-09T15:26:27.000Z"
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getMessageOutbox),
      "GET",
      "/management/message-outbox",
      "Get Message Outbox",
      s"""List rows of the generic transactional message outbox — the messages OBP-API must deliver asynchronously, written in the same DB transaction as the business event that caused them and published by the relay with at-least-once redelivery.
        |
        |Filter with `outbox_type` (e.g. `OPEN_CORRIDOR`), `status` (`PENDING` / `DELIVERED` / `STICKY`) and `limit` (default 100, max 500). `subject_id` + `subject_id_type` name the business object each message is about (a settlement, a transaction request, ...) — not to be confused with the per-request Correlation-Id.
        |
        |STICKY rows are failures redelivery cannot fix: an error reply that retrying cannot change, or an Open Corridor message still undelivered after ${code.messageoutbox.MessageOutboxRelay.maxOpenCorridorAttemptsInEffect} attempts on this instance (its `last_error` keeps the cause). After reconciliation, re-queue one with the retry endpoint. The wire payload is not exposed: it can carry commit-reveal evidence and originator PII.
        |
        |Authentication is Required.""".stripMargin,
      EmptyBody,
      JSONFactory700.MessageOutboxJsonV700(List(messageOutboxRowExampleV700)),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      apiTagApi :: Nil,
      Some(List(canGetMessageOutbox)),
      http4sPartialFunction = Some(getMessageOutbox)
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(retryMessageOutboxRow),
      "POST",
      "/management/message-outbox/OUTBOX_ID/retry",
      "Retry Message Outbox Row",
      """Re-queue one STICKY message-outbox row after operator reconciliation: the row flips back to PENDING with its attempts reset, and the relay redelivers it on the next pass.
        |
        |Only STICKY rows can be re-queued — PENDING rows retry automatically, and DELIVERED rows are done.
        |
        |Authentication is Required.""".stripMargin,
      EmptyBody,
      messageOutboxRowExampleV700,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles,
        MessageOutboxRowNotFound, MessageOutboxRowNotSticky, UnknownError),
      apiTagApi :: Nil,
      Some(List(canRetryMessageOutbox)),
      http4sPartialFunction = Some(retryMessageOutboxRow)
    )

    // ── Create Account ────────────────────────────────────────────────────────
    // v7.0.0 successor of v4.0.0 addAccount (POST, server-generated id) and
    // v5.0.0 createAccount (PUT, caller-chosen id). Differences from those:
    // the response applies the implicit OBP routing (like every v6.0.0+ read),
    // OBP-family schemes are refused in the request body since they are
    // derived, never stored, and CanCreateAccount is required unconditionally
    // (self-service account opening without the role is deprecated — Account
    // Applications are the self-service path), so the docs auto-validate.

    private def createAccountCommon(
      user: User,
      bank: Bank,
      body: JSONFactory700.CreateAccountRequestJsonV700,
      accountIdOpt: Option[String],
      cc: CallContext
    ): Future[JSONFactory700.CreateAccountResponseJsonV700] = {
      val bankId = bank.bankId
      val routings = body.account_routings.getOrElse(Nil)
      for {
        _ <- Helper.booleanToFuture(
          s"$InvalidAccountRoutings The OBP routing is implicit: scheme OBP (or OBP_ACCOUNT_ID) cannot be supplied in account_routings; it is derived from the account id.",
          400, cc = Some(cc)) {
          !routings.exists(r => Constant.isImplicitOBPAccountScheme(r.scheme))
        }
        accountId <- accountIdOpt match {
          case Some(id) =>
            for {
              _ <- Helper.booleanToFuture(InvalidAccountIdFormat, 400, cc = Some(cc)) { isValidID(id) }
              (existing, _) <- BankConnector.connector.vend.checkBankAccountExists(bankId, AccountId(id), Some(cc))
              _ <- Helper.booleanToFuture(AccountIdAlreadyExists, cc = Some(cc)) { existing.isEmpty }
            } yield AccountId(id)
          case None => Future.successful(AccountId(APIUtil.generateUUID()))
        }
        // CanCreateAccount is enforced by ResourceDocMiddleware from the doc.
        // The implicit owner is the HUMAN: under a Consent the caller (user.userId) is the
        // per-consent shadow, and an account held by it strands when the consent dies.
        ownerId = body.user_id.filter(_.trim.nonEmpty).getOrElse(cc.onBehalfOfUserId)
        (owner, _) <- NewStyle.function.findByUserId(ownerId, Some(cc))
        // Explicit target: fail loud rather than redirect (see the entitlement endpoints).
        _ <- Helper.booleanToFuture(
          s"$InvalidUserId user_id names a consent user (an agent identity minted by a Consent). Accounts are held by humans - use the granting user's USER_ID.",
          failCode = 400, cc = Some(cc))(!owner.isConsentUser)
        initialBalance <- NewStyle.function.tryons(InvalidAccountInitialBalance, 400, Some(cc)) {
          BigDecimal(body.balance.amount)
        }
        _ <- Helper.booleanToFuture(InitialBalanceMustBeZero, cc = Some(cc)) { 0 == initialBalance }
        _ <- Helper.booleanToFuture(InvalidISOCurrencyCode, cc = Some(cc)) {
          isValidCurrencyISOCode(body.balance.currency)
        }
        _ <- Helper.booleanToFuture(
          s"$InvalidAccountRoutings Duplication detected in account routings, please specify only one value per routing scheme",
          400, cc = Some(cc)) {
          routings.map(_.scheme).distinct.size == routings.size
        }
        alreadyExisting <- Future.sequence(routings.map(routing =>
          NewStyle.function.getAccountRouting(Some(bankId), routing.scheme, routing.address, Some(cc))
            .map(_ => Some(routing)).fallbackTo(Future.successful(None))))
        conflicts = alreadyExisting.collect {
          case Some(r) => s"bankId: ${bankId.value}, scheme: ${r.scheme}, address: ${r.address}"
        }
        _ <- Helper.booleanToFuture(s"$AccountRoutingAlreadyExist (${conflicts.mkString("; ")})", cc = Some(cc)) {
          conflicts.isEmpty
        }
        (bankAccount, _) <- NewStyle.function.createBankAccount(
          bankId, accountId, body.product_code, body.label, body.balance.currency,
          initialBalance, owner.name, body.branch_id.getOrElse(""),
          routings.map(r => AccountRouting(r.scheme, r.address)), Some(cc))
        (productAttributes, _) <- NewStyle.function.getProductAttributesByBankAndCode(
          bankId, ProductCode(body.product_code), Some(cc))
        (accountAttributes, _) <- NewStyle.function.createAccountAttributes(
          bankId, accountId, ProductCode(body.product_code), productAttributes, None, Some(cc))
        _ <- BankAccountCreation.setAccountHolderAndRefreshUserAccountAccess(bankId, accountId, owner, Some(cc))
        // Who made the call (user.userId, the agent under a Consent) and for whom: kept in OBP, because
        // the account itself may live behind the Connector. AccountCreation_CreatedByUserId.
        creation <- Future(AccountCreations.accountCreationProvider.vend.record(bankId.value, accountId.value, user.userId)) map {
          x => unboxFullOrFail(x, Some(cc), s"$UnknownError The account ${accountId.value} was created, but who created it could not be recorded.", 500)
        }
      } yield JSONFactory700.createAccountJsonV700(ownerId, bankAccount, accountAttributes, creation)
    }

    val createAccountV700: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / _ / "accounts" =>
        EndpointHelpers.withUserAndBankAndBodyCreated[JSONFactory700.CreateAccountRequestJsonV700, JSONFactory700.CreateAccountResponseJsonV700](req) { (user, bank, body, cc) =>
          createAccountCommon(user, bank, body, None, cc)
        }
    }

    val createAccountWithIdV700: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "banks" / _ / "accounts" / accountIdStr =>
        EndpointHelpers.withUserAndBankAndBodyCreated[JSONFactory700.CreateAccountRequestJsonV700, JSONFactory700.CreateAccountResponseJsonV700](req) { (user, bank, body, cc) =>
          createAccountCommon(user, bank, body, Some(accountIdStr), cc)
        }
    }

    val createAccountRequestBodyExampleV700 = JSONFactory700.CreateAccountRequestJsonV700(
      user_id = Some("9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1"),
      label = "My Account",
      product_code = "OPEN_CORRIDOR",
      balance = AmountOfMoneyJsonV121("EUR", "0"),
      branch_id = Some(""),
      account_routings = Some(List(AccountRoutingJsonV121("IBAN", "DE91100000000123456789")))
    )
    val createAccountResponseExampleV700 = JSONFactory700.CreateAccountResponseJsonV700(
      account_id = "8ca8a7e4-6d02-40e3-a129-0b2bf89de9f0",
      bank_id = "gh.29.uk",
      user_id = "9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1",
      label = "My Account",
      product_code = "OPEN_CORRIDOR",
      balance = AmountOfMoneyJsonV121("EUR", "0"),
      branch_id = "",
      account_routings = List(
        AccountRoutingJsonV121("OBP", "8ca8a7e4-6d02-40e3-a129-0b2bf89de9f0"),
        AccountRoutingJsonV121("IBAN", "DE91100000000123456789")
      ),
      account_attributes = Nil,
      metadata = JSONFactory700.AccountMetadataJsonV700(JSONFactory700.AccountCreatedJsonV700(
        at = "2026-09-30T10:12:00Z",
        user_id = "a9f2c7e1-3d4b-4a5c-8e6f-7a8b9c0d1e2f",
        on_behalf_of_user_id = "9ca9a7e4-6d02-40e3-a129-0b2bf89de9b1",
        consent_reference_id = Some("4c7e8f2a-1b3d-4e5f-9a6b-7c8d9e0f1a2b")))
    )

    val createAccountDescriptionV700 =
      """Create an Account at the bank specified by BANK_ID.
        |
        |The logged-in user must have the Role CanCreateAccount at BANK_ID. Unlike the v4.0.0/v5.0.0 Create Account, creating an account for yourself does not waive the Role: self-service account opening is deprecated in v7.0.0 — use Account Applications for customer-initiated account opening.
        |
        |The body USER_ID is optional; when present the created Account is owned by the User specified by USER_ID, otherwise by the logged-in User.
        |
        |The `product_code` SHOULD be a product_code from Product. If it matches one, Account Attributes are created from the Product Attributes.
        |
        |`account_routings` carries external routings only (e.g. IBAN). The OBP-family schemes (`OBP`, `OBP_ACCOUNT_ID`) are refused: the canonical `{"scheme": "OBP", "address": "<account_id>"}` routing is implicit and included in every response, never stored. One routing per scheme; a routing address already registered at the bank is refused.
        |
        |The balance amount MUST be zero.
        |
        |The response `metadata.created` says who created the Account and for whom: `user_id` is the User who made the call and `on_behalf_of_user_id` the User it was made for. They differ when an application acting for a User, such as an AI agent, calls with a Consent; see [On Behalf Of](/glossary#On-Behalf-Of). `consent_reference_id` is then the Consent's reference id, the one Metrics record for the same call; it is omitted when the caller acted for themselves. OBP keeps this record itself, whichever Connector holds the Account.
        |
        |Authentication is Required.""".stripMargin

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createAccountV700),
      "POST",
      "/banks/BANK_ID/accounts",
      "Create Account (POST)",
      s"""$createAccountDescriptionV700
        |
        |The ACCOUNT_ID is generated by the server and returned in the response. To specify the ACCOUNT_ID yourself, use the PUT variant.""".stripMargin,
      createAccountRequestBodyExampleV700,
      createAccountResponseExampleV700,
      List($AuthenticatedUserIsRequired, $BankNotFound, InvalidJsonFormat, UserNotFoundById,
        UserHasMissingRoles, InvalidAccountRoutings, AccountRoutingAlreadyExist,
        InvalidAccountInitialBalance, InitialBalanceMustBeZero, InvalidISOCurrencyCode, UnknownError),
      apiTagAccount :: apiTagOnboarding :: Nil,
      Some(List(canCreateAccount)),
      http4sPartialFunction = Some(createAccountV700)
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createAccountWithIdV700),
      "PUT",
      "/banks/BANK_ID/accounts/NEW_ACCOUNT_ID",
      "Create Account (PUT)",
      s"""$createAccountDescriptionV700
        |
        |The Account is created with the NEW_ACCOUNT_ID given in the URL, which must not already exist at the bank. To let the server generate the ACCOUNT_ID, use the POST variant.""".stripMargin,
      createAccountRequestBodyExampleV700,
      createAccountResponseExampleV700,
      List($AuthenticatedUserIsRequired, $BankNotFound, InvalidJsonFormat, UserNotFoundById,
        UserHasMissingRoles, InvalidAccountIdFormat, AccountIdAlreadyExists,
        InvalidAccountRoutings, AccountRoutingAlreadyExist,
        InvalidAccountInitialBalance, InitialBalanceMustBeZero, InvalidISOCurrencyCode, UnknownError),
      apiTagAccount :: apiTagOnboarding :: Nil,
      Some(List(canCreateAccount)),
      http4sPartialFunction = Some(createAccountWithIdV700)
    )

    // Route: GET /obp/v7.0.0/banks/BANK_ID/account-directory
    // The v6.0.0 Account Directory plus, for each account created through v7.0.0 Create Account,
    // who created it and for whom (metadata.created, read from AccountCreations).
    val getAccountDirectory: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "banks" / _ / "account-directory" =>
        EndpointHelpers.withUserAndBank(req) { (_, bank, cc) =>
          val allowedParams = List("limit", "offset", "sort_direction")
          for {
            httpParams <- NewStyle.function.extractHttpParamsFromUrl(req.uri.renderString)
            (obpQueryParams, _) <- NewStyle.function.createObpParams(httpParams, allowedParams, Some(cc))
            (accounts, _) <- NewStyle.function.getAccountDirectory(bank.bankId, obpQueryParams, Some(cc))
            creations <- Future(AccountCreations.accountCreationProvider.vend.getForAccounts(bank.bankId.value, accounts.map(_.id)))
          } yield {
            val viewsPerAccount: Map[BankIdAccountId, List[String]] = accounts.map { account =>
              val bankIdAccountId = BankIdAccountId(BankId(account.bankId), AccountId(account.id))
              bankIdAccountId -> Views.views.vend.availableViewsForAccount(bankIdAccountId).map(_.viewId.value)
            }.toMap
            JSONFactory700.createAccountDirectoryJsonV700(accounts, viewsPerAccount, creations.map(c => c.accountId -> c).toMap)
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getAccountDirectory),
      "GET",
      "/banks/BANK_ID/account-directory",
      "Get Account Directory at Bank",
      s"""Returns the accounts at the bank with their identifiers, for management UIs that need to list accounts without exposing sensitive data: balances and owners are not included.
        |
        |Each account has account_id, bank_id, label, account_number, account_type, branch_id, account_routings, account_attributes and view_ids, as in v6.0.0.
        |
        |An account created through v7.0.0 Create Account also has `metadata.created`, the same object Create Account returned: `at` is when it was created, `user_id` the User who made the call and `on_behalf_of_user_id` the User it was made for. They differ when an application acting for a User, such as an AI agent, called with a Consent; see [On Behalf Of](/glossary#On-Behalf-Of). `consent_reference_id` is then the Consent's reference id, and is omitted when the caller acted for themselves. `metadata` is omitted for an account OBP holds no creation record for, such as one created by an earlier API version, by the Connector, or the settlement accounts created with the bank.
        |
        |${urlParametersDocument(true, false)}
        |
        |Authentication is Required
        |""".stripMargin,
      EmptyBody,
      JSONFactory700.AccountDirectoryJsonV700(List(JSONFactory700.AccountDirectoryItemJsonV700(
        account_id = "8ca8a7e4-6d02-40e3-a129-0b2bf89de9f0",
        bank_id = "gh.29.uk",
        label = "My Account",
        account_number = "123456789",
        account_type = "CURRENT",
        branch_id = "BRANCH_1",
        account_routings = List(AccountRoutingJsonV121("OBP", "8ca8a7e4-6d02-40e3-a129-0b2bf89de9f0")),
        account_attributes = List(com.openbankproject.commons.model.FastFirehoseAttributes(`type` = "STRING", code = "OVERDRAFT_LIMIT", value = "1000")),
        view_ids = List("owner"),
        metadata = Some(createAccountResponseExampleV700.metadata)
      ))),
      List($AuthenticatedUserIsRequired, $BankNotFound, UserHasMissingRoles, UnknownError),
      apiTagAccount :: Nil,
      Some(List(canGetAccountDirectoryAtOneBank)),
      http4sPartialFunction = Some(getAccountDirectory)
    )

    // ── OPEN_CORRIDOR per-bank broker registry (admin) ────────────────────────
    // Operator endpoints for the per-bank RabbitMQ publish registry: each onboarded
    // bank's Bank Node consumes on its own vhost, so Interface C publishing needs
    // the bank's broker coordinates. Passwords are write-only (never echoed).

    val setAmqpBankBroker: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "banks" / _ / "amqp-broker" =>
        EndpointHelpers.withUserAndBankAndBody[JSONFactory700.PostAmqpBankBrokerJsonV700, JSONFactory700.AmqpBankBrokerJsonV700](req) { (_, bank, body, cc) =>
          for {
            _ <- code.util.Helper.booleanToFuture(s"$InvalidJsonValue host, virtual_host and username must be non-empty and port must be positive", cc = Some(cc)) {
              body.host.trim.nonEmpty && body.virtual_host.trim.nonEmpty && body.username.trim.nonEmpty && body.port > 0
            }
            broker <- scala.concurrent.Future {
              code.amqpbroker.AmqpBankBroker.upsert(
                bank.bankId.value, body.host, body.port, body.virtual_host, body.username, body.password, body.use_ssl
              )
            }
          } yield JSONFactory700.AmqpBankBrokerJsonV700(
            bank_id = broker.bankId, host = broker.host, port = broker.port,
            virtual_host = broker.virtualHost, username = broker.username, use_ssl = broker.useSsl
          )
        }
    }

    val getAmqpBankBroker: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "banks" / _ / "amqp-broker" =>
        EndpointHelpers.withUserAndBank(req) { (_, bank, cc) =>
          scala.concurrent.Future {
            code.amqpbroker.AmqpBankBroker.findByBankId(bank.bankId.value) match {
              case net.liftweb.common.Full(broker) =>
                JSONFactory700.AmqpBankBrokerJsonV700(
                  bank_id = broker.bankId, host = broker.host, port = broker.port,
                  virtual_host = broker.virtualHost, username = broker.username, use_ssl = broker.useSsl
                )
              case _ =>
                throw new RuntimeException(s"$AmqpBankBrokerNotConfigured BANK_ID: ${bank.bankId.value}")
            }
          }
        }
    }

    val deleteAmqpBankBroker: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "banks" / _ / "amqp-broker" =>
        EndpointHelpers.withUserAndBankDelete(req) { (_, bank, cc) =>
          scala.concurrent.Future {
            code.amqpbroker.AmqpBankBroker.deleteByBankId(bank.bankId.value)
          }
        }
    }

    val openCorridorBrokerBodyExample = JSONFactory700.PostAmqpBankBrokerJsonV700(
      host = "rabbitmq.bank.example.com",
      port = 5672,
      virtual_host = "/bank.gh.29.uk",
      username = "obp-api",
      password = "***", // NOSONAR — a mask shown in place of the password, which is never returned
      use_ssl = false
    )
    val openCorridorBrokerResponseExample = JSONFactory700.AmqpBankBrokerJsonV700(
      bank_id = "gh.29.uk",
      host = "rabbitmq.bank.example.com",
      port = 5672,
      virtual_host = "/bank.gh.29.uk",
      username = "obp-api",
      use_ssl = false
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(setAmqpBankBroker),
      "PUT",
      "/banks/BANK_ID/amqp-broker",
      "Set AMQP Bank Broker",
      """Register (or replace) the AMQP broker coordinates for a bank — where OBP-API publishes messages destined for that bank's own infrastructure. One registration per bank (upsert semantics). A change takes effect on the next message.
        |
        |Each bank has its own virtual host on the broker. Two programs at the bank can read from it, each from its own queue:
        |
        |* The bank's Adapter reads `obp_rpc_queue`. When Method Routing sends a call for this bank to the RabbitMQ Connector, the message goes there. The Adapter creates the queue when it first connects. A bank that has no registration here uses the shared broker in the `rabbitmq_connector.*` props. A bank that has one never uses the shared broker.
        |* The bank's Open Corridor Bank Node reads `obp_bank_node_queue`. OBP-API publishes `obp_credit_notification` to the creditor bank's vhost and `obp_settlement_instruction` / `obp_settlement_advice` there.
        |
        |The password is write-only and never returned by any endpoint.
        |
        |This record carries transport coordinates only. The bank's on-chain settlement address is NOT part of it: it is the `CARDANO` account routing on the bank's `OBP-INCOMING-SETTLEMENT-ACCOUNT` (manage it via Update Account / Create Account).
        |
        |Authentication is Required.""".stripMargin,
      openCorridorBrokerBodyExample,
      openCorridorBrokerResponseExample,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, $BankNotFound, InvalidJsonFormat, InvalidJsonValue, UnknownError),
      apiTagBank :: Nil,
      Some(List(canConfigureAmqpBankBroker)),
      http4sPartialFunction = Some(setAmqpBankBroker)
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getAmqpBankBroker),
      "GET",
      "/banks/BANK_ID/amqp-broker",
      "Get AMQP Bank Broker",
      """Get the registered RabbitMQ broker coordinates for a bank (password omitted).
        |
        |Authentication is Required.""".stripMargin,
      EmptyBody,
      openCorridorBrokerResponseExample,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, $BankNotFound, AmqpBankBrokerNotConfigured, UnknownError),
      apiTagBank :: Nil,
      Some(List(canConfigureAmqpBankBroker)),
      http4sPartialFunction = Some(getAmqpBankBroker)
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deleteAmqpBankBroker),
      "DELETE",
      "/banks/BANK_ID/amqp-broker",
      "Delete AMQP Bank Broker",
      """Remove a bank's Open Corridor RabbitMQ broker registration. Idempotent.
        |
        |Authentication is Required.""".stripMargin,
      EmptyBody,
      EmptyBody,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, $BankNotFound, UnknownError),
      apiTagBank :: Nil,
      Some(List(canConfigureAmqpBankBroker)),
      http4sPartialFunction = Some(deleteAmqpBankBroker)
    )

    // ── OPEN_CORRIDOR settlements (the netting trigger + status resource) ─────
    // Bilateral settle-on-demand: nets the pair's PENDING OPEN_CORRIDOR_PROMISE
    // TRs (SUM(A→B) − SUM(B→A)), posts ONE net Transaction between the pair's
    // settlement accounts via an internal OPEN_CORRIDOR_SETTLEMENT TR, discharges
    // the covered promises, and enqueues the Interface C messages in the same DB
    // transaction (transactional outbox; the relay publishes them).
    // The URL bank is one side of the pair; CanSettleOpenCorridor is bank-scoped
    // and checked there, so a bank can only settle corridors it is party to.
    val createOpenCorridorSettlement: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / _ / "open-corridor" / "settlements" =>
        EndpointHelpers.withUserAndBankAndBodyCreated[JSONFactory700.PostOpenCorridorSettlementJsonV700, JSONFactory700.OpenCorridorSettleResultJsonV700](req) { (user, bank, body, cc) =>
          for {
            _ <- code.util.Helper.booleanToFuture(OpenCorridorDisabled, cc = Some(cc)) {
              APIUtil.getPropsAsBoolValue("open_corridor_enabled", false)
            }
            _ <- code.util.Helper.booleanToFuture(s"$InvalidJsonValue other_bank_id and currency must be non-empty", cc = Some(cc)) {
              body.other_bank_id.trim.nonEmpty && body.currency.trim.nonEmpty
            }
            _ <- code.util.Helper.booleanToFuture(s"$OpenCorridorSameBankNotAllowed", cc = Some(cc)) {
              body.other_bank_id != bank.bankId.value
            }
            (_, _) <- NewStyle.function.getBank(BankId(body.other_bank_id), Some(cc))
            (result, _) <- code.bankconnectors.opencorridor.OpenCorridorSettlement.settlePair(
              user, bank.bankId.value, body.other_bank_id, body.currency, Some(cc))
          } yield result
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createOpenCorridorSettlement),
      "POST",
      "/banks/BANK_ID/open-corridor/settlements",
      "Create Open Corridor Settlement",
      """Trigger bilateral Open Corridor netting between BANK_ID and the other bank (`other_bank_id`), and create the settlement resource that tracks it.
        |
        |This creates the settlement; it does not mean value has moved when the call returns. The OBP ledger side completes here (netting, promise discharge, the one net ledger Transaction), while the value leg is executed asynchronously by the debtor bank's node on its settlement rail. Poll the settlement with GET /banks/BANK_ID/open-corridor/settlements/SETTLEMENT_ID to observe SETTLING → SUBMITTED → FINAL.
        |
        |Computes `net = SUM(PENDING A→B promises) − SUM(PENDING B→A promises)`, mints one internal OPEN_CORRIDOR_SETTLEMENT Transaction Request between the pair's settlement accounts whose execution posts ONE net Transaction (debtor's outgoing settlement account → creditor's incoming), records that Transaction's id on each covered promise in the `settled_by_transaction_ids` attribute (and the settlement TR's id in `settled_by_transaction_request_id`), and sets the covered promises to COMPLETED. N promises collapse into one settlement — that compression is the netting.
        |
        |Only promises whose on-chain evidence has been attached are covered: an unevidenced promise generated no credit notification and no beneficiary payout, so netting it would move value for a payment nobody delivered — it stays PENDING for a later cycle.
        |
        |In the same database transaction, the Interface C messages are written to the transactional outbox: one `obp_settlement_advice` per beneficiary bank listing the covered promise ids it already paid out against (credit notifications travel at promise-report-back time, not here), and one `obp_settlement_instruction` for the net amount to the debtor bank. The outbox relay publishes them and records each bank's reply.
        |
        |NOTE: the posted net Transaction deliberately does not mirror any single covered promise — it can differ in direction, amount and accounts. Reconciliation must follow the `settled_by_transaction_ids` linkage, never assume the Transaction matches the promise body.
        |
        |A trigger for a pair with no PENDING evidenced promises is a no-op. When the flows offset exactly (net zero) the promises are discharged with no Transaction posted and no settlement instruction sent — the settlement advices still go out.
        |
        |When `open_corridor.min_settlement_amount.<CURRENCY>` is set and the net is above zero but below it, the call is refused with OBP-40068 and nothing is netted: the promises stay PENDING and are covered by a later trigger once the pair's net reaches the minimum. Set it at or above what the settlement rail can pay in one transfer (a Cardano output must carry at least 1 ADA).
        |
        |`net_amount` is always the absolute value; direction is carried by `debtor_bank_id` → `creditor_bank_id` (assigned from the sign of the net). Either bank in the pair may trigger settlement — the role is checked at the URL's BANK_ID, and who ends up debtor is decided by the net, not by who called.
        |
        |Requires `open_corridor_enabled=true` on this instance and the `CanSettleOpenCorridor` role at BANK_ID.
        |
        |**Who may call it.** A person with the Role CanSettleOpenCorridor at BANK_ID, or an application whose Consumer holds it
        |as a Scope at BANK_ID and calls as itself, such as the bank's Bank Node with an OAuth2 client-credentials token.
        |A person calling through a Consumer that holds the Scope still needs their own Entitlement.
        |
        |Authentication is Required.""".stripMargin,
      JSONFactory700.PostOpenCorridorSettlementJsonV700(other_bank_id = "ke.01.kcs", currency = "KES"),
      JSONFactory700.OpenCorridorSettleResultJsonV700(
        settlement_id = "6bb27397-6c9b-4c5c-b28f-b19f26d1c6f4",
        settlement_transaction_request_id = "6bb27397-6c9b-4c5c-b28f-b19f26d1c6f4",
        transaction_id = "902ba3bb-dedd-45e7-9319-2fd3f2cd98a1",
        debtor_bank_id = "gh.29.uk",
        creditor_bank_id = "ke.01.kcs",
        currency = "KES",
        net_amount = "2500.00",
        covered_transaction_request_ids = List("4050046c-63b3-4868-8a22-14b4181d33a6"),
        settlement_advices_enqueued = 1,
        settlement_instructions_enqueued = 1
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, OpenCorridorDisabled, InvalidJsonFormat, InvalidJsonValue,
           OpenCorridorSameBankNotAllowed, OpenCorridorNetBelowMinimum,
           $BankNotFound, AmqpBankBrokerNotConfigured, OpenCorridorSettlementAddressMissing, UnknownError),
      apiTagTransactionRequest :: Nil,
      Some(List(canSettleOpenCorridor)),
      http4sPartialFunction = Some(createOpenCorridorSettlement)
    )

    // ── Platform fee sweep (fees in ADA, rail-decoupled) ─────────────────────
    // Sums BANK_ID's unswept fee accruals (originator-pays bps stamped on each
    // covered promise; returns exempt) and enqueues ONE settlement instruction
    // with purpose=PLATFORM_FEE — creditor is the PLATFORM's settlement
    // account. The bank's node pays it in ADA like any settlement.
    val createOpenCorridorFeeSettlement: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / _ / "open-corridor" / "fee-settlements" =>
        EndpointHelpers.withUserAndBankAndBodyCreated[JSONFactory700.PostOpenCorridorFeeSettlementJsonV700, code.opencorridorfees.OpenCorridorFeeSweepResultJsonV700](req) { (_, bank, body, cc) =>
          for {
            _ <- code.util.Helper.booleanToFuture(OpenCorridorDisabled, cc = Some(cc)) {
              APIUtil.getPropsAsBoolValue("open_corridor_enabled", false)
            }
            _ <- code.util.Helper.booleanToFuture(s"$InvalidJsonValue currency must be non-empty", cc = Some(cc)) {
              body.currency.trim.nonEmpty
            }
            (result, _) <- code.opencorridorfees.OpenCorridorFees.sweep(
              bank.bankId.value, body.currency, Some(cc))
          } yield result
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createOpenCorridorFeeSettlement),
      "POST",
      "/banks/BANK_ID/open-corridor/fee-settlements",
      "Create Open Corridor Fee Settlement",
      """Sweep BANK_ID's accrued platform fees into one fee settlement.
        |
        |Fees accrue when a netting cycle covers a promise BANK_ID originated (originator pays; the amount is the charge stamped on the promise at create time; RETURN promises are fee-exempt). This endpoint sums the unswept accruals in `currency` and enqueues one `obp_settlement_instruction` with `purpose = "PLATFORM_FEE"` to BANK_ID's node: creditor is the platform's incoming settlement account (its CARDANO routing; the platform is configured as a bank via `open_corridor.platform_bank_id`), `settlement_system = cardano-ada` regardless of the corridor's settlement rail — every Bank Node holds an ADA wallet for promise commitments.
        |
        |The node executes it like any settlement: idempotent on the fee settlement id, converted at settle-time FX (persisted and displayed), promoted to FINAL at confirmation depth. The outbox row's redelivery doubles as the status poll. Swept accruals are stamped with the fee settlement id; a sweep with nothing owed is a no-op returning amount 0.
        |
        |Requires `open_corridor_enabled=true` and the `CanSettleOpenCorridor` role at BANK_ID (interim — a platform-operator role may replace this).
        |
        |**Who may call it.** A person with the Role CanSettleOpenCorridor at BANK_ID, or an application whose Consumer holds it
        |as a Scope at BANK_ID and calls as itself, such as the bank's Bank Node with an OAuth2 client-credentials token.
        |A person calling through a Consumer that holds the Scope still needs their own Entitlement.
        |
        |Authentication is Required.""".stripMargin,
      JSONFactory700.PostOpenCorridorFeeSettlementJsonV700(currency = "KES"),
      code.opencorridorfees.OpenCorridorFeeSweepResultJsonV700(
        fee_settlement_id = "8cc38498-7d0c-4d6d-c39f-c20f37e2d7g5",
        debtor_bank_id = "ke.01.kcs",
        platform_bank_id = "obp.platform",
        currency = "KES",
        amount = "42.00",
        accruals_swept = 21,
        settlement_instructions_enqueued = 1
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, OpenCorridorDisabled, InvalidJsonFormat, InvalidJsonValue,
           $BankNotFound, AmqpBankBrokerNotConfigured, OpenCorridorSettlementAddressMissing, UnknownError),
      apiTagTransactionRequest :: Nil,
      Some(List(canSettleOpenCorridor)),
      http4sPartialFunction = Some(createOpenCorridorFeeSettlement)
    )

    // The settlement resource's read side: ledger fields from the
    // OPEN_CORRIDOR_SETTLEMENT TR, rail status from the settlement-instruction
    // outbox row (the node's last reply — redelivery doubles as the poll).
    val getOpenCorridorSettlement: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "banks" / _ / "open-corridor" / "settlements" / settlementId =>
        EndpointHelpers.withUserAndBank(req) { (_, bank, cc) =>
          for {
            _ <- code.util.Helper.booleanToFuture(OpenCorridorDisabled, cc = Some(cc)) {
              APIUtil.getPropsAsBoolValue("open_corridor_enabled", false)
            }
            (result, _) <- code.bankconnectors.opencorridor.OpenCorridorSettlement.getSettlementStatus(
              bank.bankId.value, settlementId, Some(cc))
          } yield result
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getOpenCorridorSettlement),
      "GET",
      "/banks/BANK_ID/open-corridor/settlements/SETTLEMENT_ID",
      "Get Open Corridor Settlement",
      s"""Read one Open Corridor settlement. BANK_ID must be a party (debtor or creditor) of the settlement — other banks get a 404.
        |
        |The two status fields deliberately separate the two layers:
        |
        |* `ledger_status` — the OBP-side OPEN_CORRIDOR_SETTLEMENT Transaction Request (COMPLETED at settle time: netting, promise discharge and the net ledger Transaction are done).
        |* `settlement_status` — the value leg on the rail, as last reported by the debtor bank's node: `NET_ZERO` (nothing to move), `INSTRUCTED` (no node reply yet), `SETTLING` / `SUBMITTED` (in flight, with `settlement_depth` = confirmation depth when reported), `FINAL` (node reported finality), `ERROR` (a non-retryable node error, or the instruction was still not FINAL after ${code.messageoutbox.MessageOutboxRelay.maxOpenCorridorAttemptsInEffect} delivery attempts on this instance; operator reconciliation — see the message's `last_error`).
        |
        |`messages` lists the settlement's Interface C outbox rows (settlement advices and the settlement instruction) with their delivery state.
        |
        |Requires `open_corridor_enabled=true` on this instance and the `CanSettleOpenCorridor` role at BANK_ID.
        |
        |**Who may call it.** A person with the Role CanSettleOpenCorridor at BANK_ID, or an application whose Consumer holds it
        |as a Scope at BANK_ID and calls as itself, such as the bank's Bank Node with an OAuth2 client-credentials token.
        |A person calling through a Consumer that holds the Scope still needs their own Entitlement.
        |
        |Authentication is Required.""".stripMargin,
      EmptyBody,
      JSONFactory700.OpenCorridorSettlementStatusJsonV700(
        settlement_id = "6bb27397-6c9b-4c5c-b28f-b19f26d1c6f4",
        debtor_bank_id = "gh.29.uk",
        creditor_bank_id = "ke.01.kcs",
        currency = "KES",
        net_amount = "2500.00",
        transaction_id = "902ba3bb-dedd-45e7-9319-2fd3f2cd98a1",
        ledger_status = "COMPLETED",
        settlement_status = "SUBMITTED",
        settlement_depth = Some(2),
        covered_transaction_request_ids = List("4050046c-63b3-4868-8a22-14b4181d33a6"),
        messages = List(JSONFactory700.OpenCorridorSettlementMessageJsonV700(
          operation_name = "obp_settlement_instruction",
          target_bank_id = "gh.29.uk",
          delivery_status = "PENDING",
          attempts = 3,
          last_error = ""
        )),
        settlement_tx_id = Some("91e92fceea0d3b373989ae869fa2e12d77488ace8edcf70325a0ed4ecd500c40"),
        settlement_asset = Some("ADA"),
        settlement_asset_amount = Some("61943319")
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, OpenCorridorDisabled, $BankNotFound,
           OpenCorridorSettlementNotFound, UnknownError),
      apiTagTransactionRequest :: Nil,
      Some(List(canSettleOpenCorridor)),
      http4sPartialFunction = Some(getOpenCorridorSettlement)
    )

    // ── End OPEN_CORRIDOR_PROMISE ─────────────────────────────────────────────

    // ── BULK transaction request ──────────────────────────────────────────────
    // One TransactionRequest with type=BULK serves as the envelope; N actual
    // Transactions (one per payment) are linked back to it via transaction_ids.
    // Per-payment outcomes live in BulkPayment so each result can be
    // mapped back to its end_to_end_id. Validation failures (unknown scheme,
    // bad address, missing destination) mark the individual payment FAILED but
    // do not abort the whole batch — matches how real CBS bulk processing
    // behaves. See BulkPaymentHandler for the orchestration.

    val createTransactionRequestBulk: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / _ / "accounts" / _ / _ / "transaction-request-types" / "BULK" / "transaction-requests" =>
        EndpointHelpers.withViewAndBodyCreated[JSONFactory700.TransactionRequestBodyBulkJsonV700, JSONFactory700.BulkTransactionRequestResponseJsonV700](req) { (user, fromAccount, view, body, cc) =>
          val callCtx = Some(cc)
          val chargePolicy = body.charge_policy.getOrElse("SHARED")
          for {
            // 1. Envelope-level validation (idempotency, size, currency, totals).
            _ <- BulkPaymentHandler.validateEnvelope(body, fromAccount, callCtx)
            // 2. Standard view-based authorisation check.
            _ <- NewStyle.function.checkAuthorisationToCreateTransactionRequest(
              view.viewId, BankIdAccountId(fromAccount.bankId, fromAccount.accountId), user, callCtx
            )
            // a batch names its payees by routing alone, so it needs more than beneficiaries
            _ <- Helper.booleanToFuture(s"$InsufficientAuthorisationToCreateTransactionRequest View ${view.viewId.value} may pay only its beneficiaries, and a BULK payment does not name one.", 403, callCtx) {
              !APIUtil.canOnlyPayBeneficiaries(view.viewId, BankIdAccountId(fromAccount.bankId, fromAccount.accountId), user, callCtx)
            }
            trId = APIUtil.generateUUID()
            // 3. Claim the batch_reference for idempotency BEFORE creating the parent TR or
            //    fanning out any payment. The UniqueIndex(FromBankId, FromAccountId, BatchReference)
            //    makes this the single atomic point of idempotency: two concurrent submissions both
            //    pass the earlier isBatchReferenceUsed check, but only one wins the INSERT here. The
            //    loser's Box is a Failure — we must surface it (409) so it aborts before any payment,
            //    rather than dropping it and double-charging.
            _ <- Future {
              unboxFullOrFail(
                BulkPayments.bulkPayment.vend.claimBatchReference(
                  fromAccount.bankId.value, fromAccount.accountId.value, body.batch_reference, trId
                ),
                callCtx, BulkBatchReferenceAlreadyUsed, 409
              )
            }
            // 4. Create the parent BULK TR row. toAccount = self (envelope only;
            //    the real destinations live in the per-payment side-table).
            detailsPlain = prettyRender(Extraction.decompose(body))
            parentTrBox = MappedTransactionRequestProvider.createTransactionRequestImpl210(
              com.openbankproject.commons.model.TransactionRequestId(trId),
              TransactionRequestType("BULK"),
              fromAccount,
              fromAccount,
              body,
              detailsPlain,
              "INITIATED",
              TransactionRequestCharge(
                "Bulk payment",
                com.openbankproject.commons.model.AmountOfMoney(fromAccount.currency, "0")
              ),
              chargePolicy,
              None, None, None, None,
              callCtx
            )
            _ <- Future {
              // Compensate before surfacing a parent-TR creation failure: the claim above has
              // already been written, but NO payment has executed yet, so releasing the
              // batch_reference is safe and lets the client retry a transient failure. Without
              // this, the committed claim would 409 every retry of a batch that never ran.
              // (Never release after the fan-out below — payments may have partially executed.)
              if (parentTrBox.isEmpty) {
                BulkPayments.bulkPayment.vend.releaseBatchReference(
                  fromAccount.bankId.value, fromAccount.accountId.value, body.batch_reference, trId
                )
              }
              unboxFullOrFail(parentTrBox, callCtx, BulkPaymentTransactionRequestError, 500)
            }
            // 5. Fan-out — sequential per-payment execution. Returns one row
            //    per input item (SUCCEEDED / FAILED + reason).
            itemRows <- BulkPaymentHandler.executeAllItems(body, fromAccount, trId, chargePolicy, callCtx)
            // 6. Roll up the parent status.
            rollupStatus = BulkPaymentHandler.computeStatus(itemRows)
            _ <- Future {
              MappedTransactionRequestProvider.saveTransactionRequestStatusImpl(
                com.openbankproject.commons.model.TransactionRequestId(trId), rollupStatus
              )
            }
            // 7. Read back the final TR with rolled-up status + transaction_ids.
            finalTr <- Future {
              unboxFullOrFail(
                MappedTransactionRequestProvider.getTransactionRequest(
                  com.openbankproject.commons.model.TransactionRequestId(trId)
                ),
                callCtx, BulkPaymentTransactionRequestError, 500
              )
            }
          } yield JSONFactory700.createBulkTransactionRequestResponseJsonV700(
            finalTr, body.batch_reference, itemRows
          )
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createTransactionRequestBulk),
      "POST",
      "/banks/BANK_ID/accounts/ACCOUNT_ID/VIEW_ID/transaction-request-types/BULK/transaction-requests",
      "Create Transaction Request (BULK)",
      """Submit a batch of payments against a single source account.
        |
        |Each item in `payments` is a heterogeneous payment instruction:
        |- `end_to_end_id` — caller-supplied unique reference (ISO 20022 convention). Must be unique within the batch.
        |- `to_account_routing.scheme` — any registered routing scheme of category `ACCOUNT` (e.g. `TZ.BANK_ACCOUNT`, `TZ.MSISDN`).
        |- `to_account_routing.address` — must match the scheme's `address_pattern`.
        |- `value` + `description` — per-payment amount and label. Currency must match the source account's currency.
        |
        |The envelope `value` must equal the sum of item amounts (caller declares the total; the server validates it).
        |
        |**Idempotency**: `batch_reference` is unique per (source account, batch). Re-submitting the same batch_reference returns `OBP-30536`.
        |
        |**Atomicity**: validation failures (unknown scheme, address mismatch, missing destination) mark the individual payment as `FAILED` and do not abort the batch. The TR-level `status` rolls up to `COMPLETED`, `PARTIALLY_COMPLETED`, or `FAILED` accordingly.
        |
        |**Maximum size**: `bulk_payments.max_items_per_batch` (default 1000).
        |
        |Authentication is Required.""".stripMargin,
      JSONFactory700.TransactionRequestBodyBulkJsonV700(
        batch_reference = "BATCH-2026-05-13-001",
        payments = List(
          JSONFactory700.BulkPaymentItemJsonV700(
            end_to_end_id = "E2E-0001",
            to_account_routing = com.openbankproject.commons.model.AccountRoutingJsonV121(
              scheme = "TZ.BANK_ACCOUNT", address = "24110000296"
            ),
            value = com.openbankproject.commons.model.AmountOfMoneyJsonV121("TZS", "50000.00"),
            description = "Payroll April 2026 — beneficiary 1"
          ),
          JSONFactory700.BulkPaymentItemJsonV700(
            end_to_end_id = "E2E-0002",
            to_account_routing = com.openbankproject.commons.model.AccountRoutingJsonV121(
              scheme = "TZ.MSISDN", address = "255778300336"
            ),
            value = com.openbankproject.commons.model.AmountOfMoneyJsonV121("TZS", "25000.00"),
            description = "Payroll April 2026 — beneficiary 2"
          )
        ),
        requested_execution_date = None,
        value = com.openbankproject.commons.model.AmountOfMoneyJsonV121("TZS", "75000.00"),
        description = "Payroll batch April 2026",
        charge_policy = Some("SHARED")
      ),
      JSONFactory700.BulkTransactionRequestResponseJsonV700(
        id = "d8839721-ad8f-45dd-9f78-2080414b93f9",
        batch_reference = "BATCH-2026-05-13-001",
        status = "COMPLETED",
        from = code.api.v1_4_0.JSONFactory1_4_0.TransactionRequestAccountJsonV140(
          bank_id = "bank.tz", account_id = "8ca8a7e4-6d02-40e3-a129-0b2bf89de9f0"
        ),
        total_value = com.openbankproject.commons.model.AmountOfMoneyJsonV121("TZS", "75000.00"),
        total_payments = 2,
        succeeded_count = 2,
        failed_count = 0,
        payments = List(
          JSONFactory700.BulkPaymentItemResultJsonV700(
            end_to_end_id = "E2E-0001",
            to_account_routing = com.openbankproject.commons.model.AccountRoutingJsonV121(
              scheme = "TZ.BANK_ACCOUNT", address = "24110000296"
            ),
            value = com.openbankproject.commons.model.AmountOfMoneyJsonV121("TZS", "50000.00"),
            status = "SUCCEEDED",
            transaction_id = Some("902ba3bb-dedd-45e7-9319-2fd3f2cd98a1"),
            failure_reason = None
          ),
          JSONFactory700.BulkPaymentItemResultJsonV700(
            end_to_end_id = "E2E-0002",
            to_account_routing = com.openbankproject.commons.model.AccountRoutingJsonV121(
              scheme = "TZ.MSISDN", address = "255778300336"
            ),
            value = com.openbankproject.commons.model.AmountOfMoneyJsonV121("TZS", "25000.00"),
            status = "SUCCEEDED",
            transaction_id = Some("a3b40c2c-fff5-462b-924e-ab8eb4c89523"),
            failure_reason = None
          )
        ),
        transaction_ids = List("902ba3bb-dedd-45e7-9319-2fd3f2cd98a1", "a3b40c2c-fff5-462b-924e-ab8eb4c89523"),
        start_date = new java.util.Date(),
        end_date = new java.util.Date()
      ),
      List($AuthenticatedUserIsRequired, InvalidJsonFormat,
           BulkPaymentsArrayEmpty, BulkPaymentsArrayTooLarge,
           BulkPaymentCurrencyMismatch, BulkDuplicateEndToEndId,
           // NotPositiveAmount: an item amount that is not a number above zero refuses the batch.
           // InvalidNumber: the declared total does not equal the sum of the items.
           NotPositiveAmount, InvalidNumber,
           BulkBatchReferenceAlreadyUsed, BulkPaymentTransactionRequestError,
           InsufficientAuthorisationToCreateTransactionRequest,
           UnknownError),
      apiTagTransactionRequest :: Nil,
      None,
      http4sPartialFunction = Some(createTransactionRequestBulk)
    )

    // ── End BULK ──────────────────────────────────────────────────────────────

    // ── Test-only rollback endpoint ───────────────────────────────────────────
    // Route: POST /obp/v7.0.0/management/system-views/VIEW_ID/factory-reset
    //
    // Reset an existing system view's permissions and view-level flags to the
    // code-defined defaults. The ViewDefinition row is preserved so any
    // AccountAccess records that reference this view remain valid — only the
    // contents of the view are wiped and rewritten.
    //
    // Each successful invocation is audit-logged at INFO level with the
    // calling user_id and the reset view_id; this is a high-impact admin
    // action and we want a trace of who reset what.
    val factoryResetSystemView: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "system-views" / viewIdStr / "factory-reset" =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          val viewId = ViewId(viewIdStr)
          for {
            view <- ViewNewStyle.factoryResetSystemView(viewId, Some(cc))
          } yield {
            logger.info(
              s"AUDIT factoryResetSystemView: user_id=${user.userId} provider=${user.provider} " +
              s"view_id=${viewId.value} permissions_count=${view.allowed_actions.size}"
            )
            JSONFactory600.createViewJsonV600(view)
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(factoryResetSystemView),
      "POST",
      "/management/system-views/VIEW_ID/factory-reset",
      "Factory Reset a System View",
      s"""Reset the system view identified by VIEW_ID to the code-defined defaults.
         |
         |This wipes the view's existing permissions and re-applies whatever the
         |running OBP-API code currently defines as the default permission set
         |for that system view id. View-level flags (name, description, is_firehose,
         |alias settings, is_public) are also restored to defaults.
         |
         |The underlying view row is preserved, so any AccountAccess records that
         |grant users this view on specific accounts remain in place — only the
         |contents of the view itself are reset.
         |
         |Each successful invocation is audit-logged with the calling user_id and
         |the reset view_id.
         |
         |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      ViewJsonV600(
        bank_id = "",
        account_id = "",
        view_id = "auditor",
        view_name = "Auditor",
        description = "auditor",
        metadata_view = "",
        is_public = false,
        is_system = true,
        is_firehose = Some(false),
        alias = "",
        hide_metadata_if_alias_used = false,
        can_grant_access_to_views = Nil,
        can_revoke_access_to_views = Nil,
        allowed_actions = List(
          "can_see_bank_account_balance",
          "can_see_transaction_amount",
          "can_add_comment",
          "can_add_tag"
        )
      ),
      List(
        $AuthenticatedUserIsRequired,
        UserHasMissingRoles,
        SystemViewNotFound,
        UnknownError
      ),
      apiTagSystemView :: Nil,
      Some(List(canUpdateSystemView)),
      http4sPartialFunction = Some(factoryResetSystemView)
    )

    // Route: GET /obp/v7.0.0/management/system/diagnostics/metrics
    //
    // Operator diagnostic for the metrics-archiving pipeline. Reports the
    // archiving props plus row counts and the oldest/newest record in both the
    // `metric` and `metricarchive` tables, then runs integrity checks that
    // surface whether MetricsArchiveScheduler is keeping each table inside its
    // configured retention window. Intended for use from the API Manager.
    val getMetricsDiagnostics: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "system" / "diagnostics" / "metrics" =>
        EndpointHelpers.withUser(req) { (_, _) =>
          Future {
            JSONFactory700.createMetricsAndArchiveMetricsDiagnosticsJsonV700()
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getMetricsDiagnostics),
      "GET",
      "/management/system/diagnostics/metrics",
      "Get Metrics and Archive Metrics Diagnostics",
      s"""Diagnostic for the metrics-archiving pipeline (`MetricsArchiveScheduler`).
         |
         |Returns:
         |
         |* `config` — the relevant props as the scheduler reads them (configured
         |  value, or the code default when unset): `write_metrics`,
         |  `enable_metrics_scheduler`, `retain_metrics_scheduler_interval_in_seconds`,
         |  `retain_metrics_days`, `retain_archive_metrics_days`,
         |  `retain_metrics_move_limit`.
         |* `metric` — row count and oldest/newest record (date + age in days) of
         |  the live `metric` table.
         |* `metric_archive` — the same for the `metricarchive` table.
         |* `last_run` / `last_successful_run` — the most recent (and most recent
         |  successful) scheduler run from the `metricsarchiverun` audit log, including
         |  rows moved, rows deleted, duration and success. Absent if no run has been
         |  recorded yet.
         |* `checks` — a list of integrity checks, each with a `status` of `OK`,
         |  `WARNING`, or `ERROR`:
         |    * `check_metrics_are_being_written` — warns if `write_metrics` is off,
         |      so no new metrics are being recorded.
         |    * `check_archive_scheduler_is_enabled` — errors if `enable_metrics_scheduler`
         |      is off, so old metrics are never archived nor deleted.
         |    * `check_metric_retention_policy_is_respected` — flags if the oldest live
         |      metric is older than the retention window (move job not keeping up / stopped).
         |    * `check_all_old_metrics_can_be_archived` — always OK; old metric rows with no
         |      correlation id are now archived with a generated `ORIGINALLY_NOT_SET-<uuid>` id.
         |    * `check_archive_retention_policy_is_respected` — flags if the oldest archived
         |      metric is older than the archive retention (cleanup not keeping up / stopped).
         |    * `check_archive_metrics_is_fresh_enough` — flags if a backlog exists but
         |      the newest archived record is stale (move job stopped). "enough" because
         |      a fresh record is only required when there is a backlog to move.
         |    * `check_last_archive_run_succeeded` — reports the outcome of the most recent
         |      run from the run log (errors if the last run failed; warns if none recorded).
         |* `everything_as_expected` — `true` only when every check is `OK`.
         |
         |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.metricsAndArchiveMetricsDiagnosticsJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      apiTagMetric :: apiTagSystem :: apiTagApi :: Nil,
      Some(List(canGetMetricsDiagnostics)),
      http4sPartialFunction = Some(getMetricsDiagnostics)
    )

    // Route: POST /obp/v7.0.0/management/system/diagnostics/metrics/run
    //
    // Manually trigger one metrics-archive run. This calls the exact same
    // `MetricsArchiveScheduler.runOnce()` the timer uses, so it honours the same
    // concurrency lock (won't start if a run is already in progress), the same
    // retention props, and records the run in the `metricsarchiverun` log.
    // The run executes synchronously and may take a while for large backlogs
    // (it moves up to `retain_metrics_move_limit` rows). `runOnce` works outside the
    // request's transaction, so its lock row is committed at once and other
    // instances are refused the lock instead of waiting for this request to end.
    val triggerMetricsArchiveRun: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "system" / "diagnostics" / "metrics" / "run" =>
        EndpointHelpers.withUser(req) { (user, _) =>
          Future {
            val outcome = code.scheduler.MetricsArchiveScheduler.runOnce()
            logger.info(s"AUDIT triggerMetricsArchiveRun: user_id=${user.userId} outcome=${outcome.getClass.getSimpleName}")
            JSONFactory700.createTriggerMetricsArchiveRunResponseJsonV700(outcome)
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(triggerMetricsArchiveRun),
      "POST",
      "/management/system/diagnostics/metrics/run",
      "Trigger a Metrics Archive Run",
      s"""Manually run the metrics-archiving job once, on demand.
         |
         |This invokes the **same** code path as the scheduled
         |`MetricsArchiveScheduler` run, so it respects all the same checks:
         |
         |* **Concurrency lock** — if an archive run is already in progress (the
         |  `JobScheduler` lock is held, on this or another node), no new run is
         |  started and the response `status` is `skipped_already_in_progress`.
         |* **Retention rules** — moves `metric` rows older than
         |  `retain_metrics_days` to `metricarchive`, up to
         |  `retain_metrics_move_limit` rows; then deletes `metricarchive` rows
         |  older than `retain_archive_metrics_days`.
         |* **Run log** — the outcome is written to the `metricsarchiverun` audit
         |  log, exactly as a scheduled run would be.
         |
         |Response fields:
         |* `status` — `completed` (a run executed — inspect `run.success`),
         |  `skipped_already_in_progress`, or `not_started` (taking the lock failed
         |  although no run holds it, for example on a database error; `message`
         |  gives the reason).
         |* `message` — human-readable summary.
         |* `run` — the recorded run (run id, counts, duration, success, remark);
         |  present only when `status` is `completed`.
         |* `in_progress` — present only when `status` is `skipped_already_in_progress`:
         |  the lock that blocked the run
         |  (`job_id`, `api_instance_id`, `started_at`, `age_seconds`). A large
         |  `age_seconds` (much older than a normal run) indicates a stale lock left
         |  by a dead JVM — clear the matching `jobscheduler` row to unblock.
         |
         |Note: the run executes synchronously, so a large backlog may take a while.
         |
         |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.triggerMetricsArchiveRunResponseJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      apiTagMetric :: apiTagSystem :: apiTagApi :: Nil,
      Some(List(canCreateMetricsArchiveRun)),
      http4sPartialFunction = Some(triggerMetricsArchiveRun)
    )

    // Route: GET /obp/v7.0.0/management/system/scheduler/job-locks
    //
    // List the `jobscheduler` lock rows (newest first, capped at 100). This table
    // holds a row only while a scheduled job holds its lock — the row is deleted
    // when the job finishes — so in healthy operation this is empty. Any row here
    // is a currently-running job or a stale lock left by a dead JVM; `age_seconds`
    // tells them apart, and the row can be cleared with the DELETE route below.
    val getSchedulerJobs: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "system" / "scheduler" / "job-locks" =>
        EndpointHelpers.withUser(req) { (_, _) =>
          Future {
            JSONFactory700.createSchedulerJobsJsonV700(code.scheduler.JobScheduler.mostRecent(100))
          }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getSchedulerJobs),
      "GET",
      "/management/system/scheduler/job-locks",
      "Get Scheduler Job Locks",
      s"""List the scheduler lock rows from the `jobscheduler` table (most recent first, up to 100).
         |
         |**This is a lock table, not a job-history log.** A row exists only while a
         |scheduled job (e.g. `MetricsArchiveScheduler`) holds its lock; it is deleted
         |when the job finishes. So in healthy operation this list is **empty**.
         |
         |A row that is present is therefore one of:
         |* a job genuinely running right now (small `age_seconds`), or
         |* a **stale lock** left by a JVM that died mid-run (large `age_seconds`) —
         |  this blocks new runs of that job (e.g. "Trigger a Metrics Archive Run"
         |  returns `skipped_already_in_progress`). Clear it with
         |  `DELETE /management/system/scheduler/job-locks/JOB_ID`.
         |
         |Each row reports `job_id`, `name`, `api_instance_id`, `started_at` and
         |`age_seconds` (seconds since the lock was taken).
         |
         |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.schedulerJobsJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      apiTagSystem :: apiTagApi :: Nil,
      Some(List(canGetSchedulerJobLocks)),
      http4sPartialFunction = Some(getSchedulerJobs)
    )

    // Route: DELETE /obp/v7.0.0/management/system/scheduler/job-locks/JOB_ID
    //
    // Clear a scheduler lock row by its job id. Use this to release a stale lock
    // left by a dead JVM so the job (e.g. metrics archiving) can run again.
    // Idempotent — returns 204 even if the row is already gone.
    val deleteSchedulerJob: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "management" / "system" / "scheduler" / "job-locks" / jobId =>
        EndpointHelpers.withUserDelete(req) { (_, _) =>
          Future { code.scheduler.JobScheduler.deleteByJobId(jobId); () }
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deleteSchedulerJob),
      "DELETE",
      "/management/system/scheduler/job-locks/JOB_ID",
      "Delete Scheduler Job Lock",
      s"""Clear a scheduler lock row from the `jobscheduler` table by its `JOB_ID`.
         |
         |Use this to release a **stale lock** left by a JVM that died mid-run, which
         |would otherwise keep a scheduled job (e.g. `MetricsArchiveScheduler`) from
         |starting — see "Get Scheduler Job Locks" to find the `job_id` and judge staleness
         |from its `age_seconds`.
         |
         |**Caution:** if the job is genuinely still running on some node, deleting its
         |lock lets a second run start concurrently. Only clear locks you have confirmed
         |are stale (much older than a normal run).
         |
         |Idempotent — returns 204 even if no row with that `JOB_ID` exists.
         |
         |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      EmptyBody,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      apiTagSystem :: apiTagApi :: Nil,
      Some(List(canDeleteSchedulerJobLock)),
      http4sPartialFunction = Some(deleteSchedulerJob)
    )

    // Enabled only in Lift test mode (Props.testMode == true, i.e. -Drun.mode=test).
    // Props.testMode is set from the JVM system property before any props file loads,
    // so it is reliably available at object-initialization time unlike file-based props.
    // POST /obp/v7.0.0/test/rollback-check: writes one entitlement to DB via
    // RequestScopeConnection.fromFuture, then raises IO.raiseError so the middleware
    // hits Outcome.Errored → rollback.  Used by Http4s700TransactionTest to verify
    // that data written inside a failed request is never committed.
    if (net.liftweb.util.Props.testMode) {
      val testRollbackEndpoint: Http4sRoute = Http4sRoute {
        case req @ POST -> `prefixPath` / "test" / "rollback-check" =>
          val cc = req.callContext
          cc.user.toOption match {
            case Some(user) =>
              RequestScopeConnection.fromFuture(
                Future(Entitlement.entitlement.vend.addEntitlement("", user.userId, "TestRollbackSentinel"))
              ).flatMap(_ => IO.raiseError[Response[IO]](new RuntimeException("[test] intentional rollback")))
            case None =>
              IO.pure(Response[IO](Status.Unauthorized))
          }
      }
      resourceDocs += ResourceDoc(
        implementedInApiVersion,
        "testRollbackEndpoint",
        "POST", "/test/rollback-check", "Test rollback", "Test-only: write then throw to verify rollback",
        EmptyBody, EmptyBody,
        List($AuthenticatedUserIsRequired, UnknownError),
        Nil,
        None,
        http4sPartialFunction = Some(testRollbackEndpoint)
      )
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Dynamic-code provenance (v7.0.0, read-only)
    // ─────────────────────────────────────────────────────────────────────────
    // GET-only endpoints that expose the provenance captured on the v4.0.0 create/update
    // endpoints (created_by_user_id, updated_by_user_id, method_body_hash, created_at,
    // updated_at) for the three runtime-compiled-code types. The v4 create/update/get shapes are
    // frozen (STABLE); these v7 reads wrap the unchanged v4 resource JSON with a `provenance`
    // object. Create/update/delete stay on v4. Roles mirror the v4 GET roles.
    // ═══════════════════════════════════════════════════════════════════════════

    val getDynamicResourceDocsProvenance: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "dynamic-resource-docs" =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          Future(code.dynamicResourceDoc.DynamicResourceDoc.findAll(None))
            .map(rows => JSONFactory700.DynamicResourceDocsProvenanceJsonV700(
              rows.map(JSONFactory700.createDynamicResourceDocProvenanceJsonV700)))
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getDynamicResourceDocsProvenance),
      "GET",
      "/management/dynamic-resource-docs",
      "Get Dynamic Resource Docs (with provenance)",
      s"""Returns all Dynamic Resource Docs, each wrapped with a `provenance` object recording who created / last updated the runtime-compiled code and a SHA-256 of its programming language and method body.
        |
        |This is the v7.0.0 read view of the v4.0.0 Dynamic Resource Docs; create / update / delete remain on v4.0.0.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.DynamicResourceDocsProvenanceJsonV700(Nil),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      apiTagDynamicResourceDoc :: Nil,
      Some(List(ApiRole.canGetAllDynamicResourceDocs)),
      http4sPartialFunction = Some(getDynamicResourceDocsProvenance)
    )

    val getDynamicResourceDocProvenance: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "dynamic-resource-docs" / dynamicResourceDocId =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          Future(code.dynamicResourceDoc.DynamicResourceDoc.findById(None, dynamicResourceDocId))
            .map(box => unboxFullOrFail(box, Some(cc), s"$DynamicResourceDocNotFound Current DYNAMIC_RESOURCE_DOC_ID($dynamicResourceDocId)", 404))
            .map(JSONFactory700.createDynamicResourceDocProvenanceJsonV700)
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getDynamicResourceDocProvenance),
      "GET",
      "/management/dynamic-resource-docs/DYNAMIC_RESOURCE_DOC_ID",
      "Get Dynamic Resource Doc (with provenance)",
      s"""Returns the Dynamic Resource Doc specified by DYNAMIC_RESOURCE_DOC_ID, wrapped with a `provenance` object (created_by_user_id, updated_by_user_id, method_body_hash, created_at, updated_at).
        |
        |This is the v7.0.0 read view of the v4.0.0 Dynamic Resource Doc; create / update / delete remain on v4.0.0.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.DynamicResourceDocProvenanceJsonV700(
        jsonDynamicResourceDoc,
        JSONFactory700.ProvenanceJsonV700(Some(code.api.util.ExampleValue.userIdExample.value), None, Some("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"), Some(APIUtil.DateWithMsExampleString), Some(APIUtil.DateWithMsExampleString), Some("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"), Some(true))
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, DynamicResourceDocNotFound, UnknownError),
      apiTagDynamicResourceDoc :: Nil,
      Some(List(ApiRole.canGetDynamicResourceDoc)),
      http4sPartialFunction = Some(getDynamicResourceDocProvenance)
    )

    val getConnectorMethodsProvenance: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "connector-methods" =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          Future(code.connectormethod.DoobieConnectorMethodProvider.getAllWithProvenance())
            .map(rows => JSONFactory700.ConnectorMethodsProvenanceJsonV700(
              rows.map(JSONFactory700.createConnectorMethodProvenanceJsonV700)))
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getConnectorMethodsProvenance),
      "GET",
      "/management/connector-methods",
      "Get Connector Methods (with provenance)",
      s"""Returns all Connector Methods, each wrapped with a `provenance` object recording who created / last updated the runtime-compiled code and a SHA-256 of its programming language and method body.
        |
        |This is the v7.0.0 read view of the v4.0.0 Connector Methods; create / update remain on v4.0.0.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.ConnectorMethodsProvenanceJsonV700(Nil),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      apiTagConnectorMethod :: Nil,
      Some(List(ApiRole.canGetAllConnectorMethods)),
      http4sPartialFunction = Some(getConnectorMethodsProvenance)
    )

    val getConnectorMethodProvenance: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "connector-methods" / connectorMethodId =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          Future(code.connectormethod.DoobieConnectorMethodProvider.getByIdWithProvenance(connectorMethodId))
            .map(box => unboxFullOrFail(box, Some(cc), s"$ConnectorMethodNotFound Current CONNECTOR_METHOD_ID($connectorMethodId)", 404))
            .map(JSONFactory700.createConnectorMethodProvenanceJsonV700)
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getConnectorMethodProvenance),
      "GET",
      "/management/connector-methods/CONNECTOR_METHOD_ID",
      "Get Connector Method (with provenance)",
      s"""Returns the Connector Method specified by CONNECTOR_METHOD_ID, wrapped with a `provenance` object (created_by_user_id, updated_by_user_id, method_body_hash, created_at, updated_at).
        |
        |This is the v7.0.0 read view of the v4.0.0 Connector Method; create / update remain on v4.0.0.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.ConnectorMethodProvenanceJsonV700(
        jsonScalaConnectorMethod,
        JSONFactory700.ProvenanceJsonV700(Some(code.api.util.ExampleValue.userIdExample.value), None, Some("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"), Some(APIUtil.DateWithMsExampleString), Some(APIUtil.DateWithMsExampleString), Some("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"), Some(true))
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, ConnectorMethodNotFound, UnknownError),
      apiTagConnectorMethod :: Nil,
      Some(List(ApiRole.canGetConnectorMethod)),
      http4sPartialFunction = Some(getConnectorMethodProvenance)
    )

    val getDynamicMessageDocsProvenance: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "dynamic-message-docs" =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          Future(code.dynamicMessageDoc.DynamicMessageDoc.findAll(None))
            .map(rows => JSONFactory700.DynamicMessageDocsProvenanceJsonV700(
              rows.map(JSONFactory700.createDynamicMessageDocProvenanceJsonV700)))
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getDynamicMessageDocsProvenance),
      "GET",
      "/management/dynamic-message-docs",
      "Get Dynamic Message Docs (with provenance)",
      s"""Returns all Dynamic Message Docs, each wrapped with a `provenance` object recording who created / last updated the runtime-compiled code and a SHA-256 of its programming language and method body.
        |
        |This is the v7.0.0 read view of the v4.0.0 Dynamic Message Docs; create / update / delete remain on v4.0.0.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.DynamicMessageDocsProvenanceJsonV700(Nil),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      apiTagDynamicMessageDoc :: Nil,
      Some(List(ApiRole.canGetAllDynamicMessageDocs)),
      http4sPartialFunction = Some(getDynamicMessageDocsProvenance)
    )

    val getDynamicMessageDocProvenance: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "dynamic-message-docs" / dynamicMessageDocId =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          Future(code.dynamicMessageDoc.DynamicMessageDoc.findById(None, dynamicMessageDocId))
            .map(box => unboxFullOrFail(box, Some(cc), s"$DynamicMessageDocNotFound Current DYNAMIC_MESSAGE_DOC_ID($dynamicMessageDocId)", 404))
            .map(JSONFactory700.createDynamicMessageDocProvenanceJsonV700)
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getDynamicMessageDocProvenance),
      "GET",
      "/management/dynamic-message-docs/DYNAMIC_MESSAGE_DOC_ID",
      "Get Dynamic Message Doc (with provenance)",
      s"""Returns the Dynamic Message Doc specified by DYNAMIC_MESSAGE_DOC_ID, wrapped with a `provenance` object (created_by_user_id, updated_by_user_id, method_body_hash, created_at, updated_at).
        |
        |This is the v7.0.0 read view of the v4.0.0 Dynamic Message Doc; create / update / delete remain on v4.0.0.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.DynamicMessageDocProvenanceJsonV700(
        jsonDynamicMessageDoc,
        JSONFactory700.ProvenanceJsonV700(Some(code.api.util.ExampleValue.userIdExample.value), None, Some("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"), Some(APIUtil.DateWithMsExampleString), Some(APIUtil.DateWithMsExampleString), Some("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"), Some(true))
      ),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, DynamicMessageDocNotFound, UnknownError),
      apiTagDynamicMessageDoc :: Nil,
      Some(List(ApiRole.canGetDynamicMessageDoc)),
      http4sPartialFunction = Some(getDynamicMessageDocProvenance)
    )


    // ─── API Product Subscriptions (see docs/API_PRODUCT_SUBSCRIPTION_PLAN.md) ──────────────────
    // Rule zero: a developer never needs a role for their own consumers; ownership
    // (the Consumer's creator, or a member of its Organisation: ConsumerOwnership) is checked here. Roles are checked at the PRODUCT's
    // bank (…AtOneBank); a billing adapter serving several banks is granted the role at each.
    // Docs for the management endpoints declare their roles for the catalog but disable auto
    // validation, because the bank is the subscription's bank, not a BANK_ID in the path.
    // The API Product endpoints these extend are v6.0.0; new endpoints go in v7.0.0.

    private def apiProductAttributeValue(attributes: List[code.apiproductattribute.ApiProductAttributeTrait], name: String): Option[String] =
      attributes.find(a => a.name.equalsIgnoreCase(name) && a.isActive.getOrElse(true)).map(_.value.trim.toLowerCase)

    // The Consumer's creator, or a member of the Organisation it belongs to: see ConsumerOwnership.
    private def userOwnsConsumer(consumer: code.model.Consumer, userId: String): Boolean =
      code.organisation.ConsumerOwnership.canActFor(consumer, userId)

    private def userOwnsSubscription(subscription: ApiProductSubscriptionTrait, userId: String): Future[Boolean] =
      code.consumer.Consumers.consumers.vend.getConsumerByConsumerIdFuture(subscription.consumerId)
        .map(_.exists(c => userOwnsConsumer(c, userId)))

    private def subscriptionRoleCheck(bankId: String, userId: String, role: ApiRole, cc: CallContext): Future[Box[Unit]] =
      NewStyle.function.handleEntitlementsAndScopes(bankId, userId, role :: Nil, Some(cc))

    private def subscriptionWithAttributesJson(subscription: ApiProductSubscriptionTrait, cc: CallContext): Future[ApiProductSubscriptionJsonV700] =
      NewStyle.function.getApiProductSubscriptionAttributes(subscription.apiProductSubscriptionId, Some(cc))
        .map { case (attributes, _) => JSONFactory700.createApiProductSubscriptionJsonV700(subscription, Some(attributes)) }

    private def subscriptionsWithAttributesJson(subscriptions: List[ApiProductSubscriptionTrait], cc: CallContext): Future[ApiProductSubscriptionsJsonV700] =
      Future.sequence(subscriptions.map(subscriptionWithAttributesJson(_, cc)))
        .map(JSONFactory700.createApiProductSubscriptionsJsonV700)

    // Route: POST /obp/v7.0.0/banks/BANK_ID/api-products/API_PRODUCT_CODE/subscriptions (201)
    val createApiProductSubscription: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "banks" / _ / "api-products" / apiProductCode / "subscriptions" =>
        EndpointHelpers.executeFutureCreated(req) {
          implicit val cc: CallContext = req.callContext
          val rawBody = cc.httpBody.getOrElse("")
          val bank = cc.bank.get
          val user = cc.user.openOrThrowException(AuthenticatedUserIsRequired)
          for {
            postJson <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the PostApiProductSubscriptionJsonV700", 400, Some(cc)) {
              com.openbankproject.commons.util.JsonAliases.parse(rawBody).extractAs[PostApiProductSubscriptionJsonV700]
            }
            consumerId = Option(postJson.consumer_id).map(_.trim).getOrElse("")
            _ <- Helper.booleanToFuture(s"$InvalidJsonFormat consumer_id is required: the Consumer to subscribe, never the calling Consumer.", cc = Some(cc)) {
              consumerId.nonEmpty
            }
            (product, _) <- NewStyle.function.getApiProductByBankIdAndCode(bank.bankId.value, apiProductCode, Some(cc))
            (attributes, _) <- NewStyle.function.getApiProductAttributesByBankIdAndCode(bank.bankId.value, apiProductCode, Some(cc))
            consumer <- NewStyle.function.getConsumerByConsumerId(consumerId, Some(cc))
            selfSubscribe = !apiProductAttributeValue(attributes, "SELF_SUBSCRIBE").contains("false")
            billingSystem = apiProductAttributeValue(attributes, "BILLING_SYSTEM").filter(_.nonEmpty).getOrElse("none")
            // No role needed when the product is open to self-service AND the caller owns the consumer.
            _ <- if (selfSubscribe && userOwnsConsumer(consumer, user.userId)) Future.successful(Full(()))
                 else subscriptionRoleCheck(product.bankId, user.userId, ApiRole.canCreateApiProductSubscriptionAtOneBank, cc)
            existing <- NewStyle.function.getNonCancelledApiProductSubscription(consumer.consumerId, product.bankId, product.apiProductCode, Some(cc))
            _ <- Helper.booleanToFuture(ApiProductSubscriptionAlreadyExists, 409, Some(cc)) { existing.isEmpty }
            (created, _) <- NewStyle.function.createApiProductSubscription(
              product.bankId, product.apiProductCode, consumer.consumerId, ApiProductSubscriptionStatus.Requested,
              postJson.start_date.getOrElse(new java.util.Date()), postJson.end_date, user.userId, Some(cc))
            // BILLING_SYSTEM none / absent: nobody needs to approve or pay, so it is active at once.
            (subscription, _) <- if (billingSystem == "none")
                NewStyle.function.updateApiProductSubscriptionStatus(created.apiProductSubscriptionId, ApiProductSubscriptionStatus.Active, None, Some(cc))
              else Future.successful((created, Some(cc)))
          } yield JSONFactory700.createApiProductSubscriptionJsonV700(subscription, None)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createApiProductSubscription),
      "POST",
      "/banks/BANK_ID/api-products/API_PRODUCT_CODE/subscriptions",
      "Create Api Product Subscription",
      s"""Subscribe a Consumer to an Api Product.
        |
        |The body names the Consumer to subscribe (`consumer_id`); it is never the calling Consumer. A developer
        |may subscribe a Consumer they created (Consumer.created_by_user_id is the caller) without any Role, as
        |long as the product's `SELF_SUBSCRIBE` attribute is not `false`. Otherwise one of the roles below is
        |required at the product's bank, which is how a bank enrols a
        |partner's Consumer itself.
        |
        |The subscription is created with status `requested`. If the product's `BILLING_SYSTEM` attribute is
        |`none` or absent it becomes `active` at once; `manual` waits for a bank admin; `stripe` / `invoice_ninja`
        |wait for that billing system to PUT the status.
        |
        |Refused with 409 if the Consumer already holds a non-cancelled subscription to this product.
        |
        |See ${Glossary.getGlossaryItemLink("API Product Subscription")}.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      JSONFactory700.postApiProductSubscriptionJsonV700Example,
      JSONFactory700.apiProductSubscriptionJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat, ApiProductNotFound, ConsumerNotFoundByConsumerId, ApiProductSubscriptionAlreadyExists, CreateApiProductSubscriptionError, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      Some(List(ApiRole.canCreateApiProductSubscriptionAtOneBank)),
      http4sPartialFunction = Some(createApiProductSubscription)
    ).disableAutoValidateRoles()

    // Route: GET /obp/v7.0.0/my/api-product-subscriptions
    val getMyApiProductSubscriptions: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "my" / "api-product-subscriptions" =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            consumers <- code.organisation.ConsumerOwnership.consumersFor(user.userId)
            (subscriptions, _) <- NewStyle.function.getApiProductSubscriptionsByConsumerIds(consumers.map(_.consumerId), Some(cc))
            json <- subscriptionsWithAttributesJson(subscriptions, cc)
          } yield json
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getMyApiProductSubscriptions),
      "GET",
      "/my/api-product-subscriptions",
      "Get My Api Product Subscriptions",
      s"""Get the Api Product Subscriptions of every Consumer the current User created, with their attributes.
        |
        |No Role is required.
        |
        |See ${Glossary.getGlossaryItemLink("API Product Subscription")}.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.apiProductSubscriptionsJsonV700Example,
      List($AuthenticatedUserIsRequired, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      None,
      http4sPartialFunction = Some(getMyApiProductSubscriptions)
    )

    // Route: GET /obp/v7.0.0/my/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID
    val getMyApiProductSubscription: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "my" / "api-product-subscriptions" / apiProductSubscriptionId =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            (subscription, _) <- NewStyle.function.getApiProductSubscriptionById(apiProductSubscriptionId, Some(cc))
            owned <- userOwnsSubscription(subscription, user.userId)
            // 404, not 403: do not reveal that someone else's subscription exists.
            _ <- Helper.booleanToFuture(s"$ApiProductSubscriptionNotFound Current API_PRODUCT_SUBSCRIPTION_ID($apiProductSubscriptionId)", 404, Some(cc)) { owned }
            json <- subscriptionWithAttributesJson(subscription, cc)
          } yield json
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getMyApiProductSubscription),
      "GET",
      "/my/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID",
      "Get My Api Product Subscription",
      s"""Get one Api Product Subscription of a Consumer the current User created, with its attributes.
        |
        |No Role is required. A subscription of a Consumer the User did not create is reported as not found.
        |
        |See ${Glossary.getGlossaryItemLink("API Product Subscription")}.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.apiProductSubscriptionJsonV700Example,
      List($AuthenticatedUserIsRequired, ApiProductSubscriptionNotFound, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      None,
      http4sPartialFunction = Some(getMyApiProductSubscription)
    )

    // Route: PUT /obp/v7.0.0/my/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID/status
    val updateMyApiProductSubscriptionStatus: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "my" / "api-product-subscriptions" / apiProductSubscriptionId / "status" =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          val rawBody = cc.httpBody.getOrElse("")
          for {
            putJson <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the PutApiProductSubscriptionStatusJsonV700", 400, Some(cc)) {
              com.openbankproject.commons.util.JsonAliases.parse(rawBody).extractAs[PutApiProductSubscriptionStatusJsonV700]
            }
            (subscription, _) <- NewStyle.function.getApiProductSubscriptionById(apiProductSubscriptionId, Some(cc))
            owned <- userOwnsSubscription(subscription, user.userId)
            _ <- Helper.booleanToFuture(ConsumerNotOwnedByUser, 403, Some(cc)) { owned }
            _ <- Helper.booleanToFuture(s"$InvalidApiProductSubscriptionStatusTransition A developer may only set the status to ${ApiProductSubscriptionStatus.Cancelled}.", cc = Some(cc)) {
              putJson.status == ApiProductSubscriptionStatus.Cancelled
            }
            // only the bank or its billing system may move a suspended subscription on
            _ <- Helper.booleanToFuture(s"$InvalidApiProductSubscriptionStatusTransition A developer may not cancel a ${ApiProductSubscriptionStatus.Suspended} subscription.", cc = Some(cc)) {
              subscription.status != ApiProductSubscriptionStatus.Suspended
            }
            (updated, _) <- NewStyle.function.updateApiProductSubscriptionStatus(apiProductSubscriptionId, ApiProductSubscriptionStatus.Cancelled, putJson.end_date, Some(cc))
            json <- subscriptionWithAttributesJson(updated, cc)
          } yield json
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(updateMyApiProductSubscriptionStatus),
      "PUT",
      "/my/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID/status",
      "Cancel My Api Product Subscription",
      s"""Cancel an Api Product Subscription of a Consumer the current User created.
        |
        |No Role is required. The only status a developer may set is `cancelled`; any other value is refused.
        |`cancelled` is terminal: to subscribe again, create a new subscription.
        |A suspended subscription cannot be cancelled here. Only the bank or its billing system can move it on.
        |
        |See ${Glossary.getGlossaryItemLink("API Product Subscription")}.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      JSONFactory700.putApiProductSubscriptionStatusJsonV700Example,
      JSONFactory700.apiProductSubscriptionJsonV700Example,
      List($AuthenticatedUserIsRequired, InvalidJsonFormat, ApiProductSubscriptionNotFound, ConsumerNotOwnedByUser, InvalidApiProductSubscriptionStatusTransition, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      None,
      http4sPartialFunction = Some(updateMyApiProductSubscriptionStatus)
    )

    // Route: GET /obp/v7.0.0/banks/BANK_ID/api-products/API_PRODUCT_CODE/subscriptions
    val getApiProductSubscriptionsByProduct: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "banks" / _ / "api-products" / apiProductCode / "subscriptions" =>
        EndpointHelpers.withUserAndBank(req) { (_, bank, cc) =>
          for {
            (product, _) <- NewStyle.function.getApiProductByBankIdAndCode(bank.bankId.value, apiProductCode, Some(cc))
            (subscriptions, _) <- NewStyle.function.getApiProductSubscriptionsByBankIdAndProductCode(product.bankId, product.apiProductCode, Some(cc))
            json <- subscriptionsWithAttributesJson(subscriptions, cc)
          } yield json
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getApiProductSubscriptionsByProduct),
      "GET",
      "/banks/BANK_ID/api-products/API_PRODUCT_CODE/subscriptions",
      "Get Api Product Subscriptions by Product",
      s"""Get every Api Product Subscription to this Api Product (the subscribers), with attributes.
        |
        |See ${Glossary.getGlossaryItemLink("API Product Subscription")}.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.apiProductSubscriptionsJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, ApiProductNotFound, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      Some(List(ApiRole.canGetApiProductSubscriptionAtOneBank)),
      http4sPartialFunction = Some(getApiProductSubscriptionsByProduct)
    )

    // Route: GET /obp/v7.0.0/management/consumers/CONSUMER_ID/api-product-subscriptions
    val getConsumerApiProductSubscriptions: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "consumers" / consumerId / "api-product-subscriptions" =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          val role = ApiRole.canGetApiProductSubscriptionAtOneBank
          for {
            consumer <- NewStyle.function.getConsumerByConsumerId(consumerId, Some(cc))
            owner = userOwnsConsumer(consumer, user.userId)
            (subscriptions, _) <- NewStyle.function.getApiProductSubscriptionsByConsumerId(consumer.consumerId, Some(cc))
            // The owner sees every subscription. Anyone else sees those at the banks where they hold the
            // role, and is refused outright when they hold it nowhere.
            visible <- if (owner) Future.successful(subscriptions)
                       else Future {
                         val consumerPk = APIUtil.getConsumerPrimaryKey(Some(cc))
                         val allowedBanks = subscriptions.map(_.bankId).distinct
                           .filter(bankId => APIUtil.handleAccessControlRegardingEntitlementsAndScopes(bankId, user.userId, consumerPk, role :: Nil))
                           .toSet
                         subscriptions.filter(s => allowedBanks.contains(s.bankId))
                       }
            roleSomewhere <- if (owner || visible.nonEmpty) Future.successful(true)
                             else Entitlement.entitlement.vend.getEntitlementsByUserIdFuture(user.userId)
                               .map(_.map(_.exists(_.roleName == role.toString)).getOrElse(false))
            _ <- Helper.booleanToFuture(s"$UserHasMissingRoles$role at a bank of the Consumer's subscriptions, unless you created the Consumer.", 403, Some(cc)) {
              roleSomewhere
            }
            json <- subscriptionsWithAttributesJson(visible, cc)
          } yield json
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getConsumerApiProductSubscriptions),
      "GET",
      "/management/consumers/CONSUMER_ID/api-product-subscriptions",
      "Get Api Product Subscriptions by Consumer",
      s"""Get every Api Product Subscription held by a Consumer, at any bank, with attributes.
        |
        |A Consumer is not bank-scoped. The caller who created the Consumer sees all of its subscriptions;
        |anyone else sees the subscriptions at the banks where they hold the role, and gets 403 if they
        |hold it at none of them.
        |
        |See ${Glossary.getGlossaryItemLink("API Product Subscription")}.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.apiProductSubscriptionsJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, ConsumerNotFoundByConsumerId, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      Some(List(ApiRole.canGetApiProductSubscriptionAtOneBank)),
      http4sPartialFunction = Some(getConsumerApiProductSubscriptions)
    ).disableAutoValidateRoles()

    // Route: GET /obp/v7.0.0/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID
    val getApiProductSubscription: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "api-product-subscriptions" / apiProductSubscriptionId =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            (subscription, _) <- NewStyle.function.getApiProductSubscriptionById(apiProductSubscriptionId, Some(cc))
            _ <- subscriptionRoleCheck(subscription.bankId, user.userId, ApiRole.canGetApiProductSubscriptionAtOneBank, cc)
            json <- subscriptionWithAttributesJson(subscription, cc)
          } yield json
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getApiProductSubscription),
      "GET",
      "/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID",
      "Get Api Product Subscription",
      s"""Get an Api Product Subscription by API_PRODUCT_SUBSCRIPTION_ID, with attributes.
        |
        |The role is checked at the subscription's bank.
        |
        |See ${Glossary.getGlossaryItemLink("API Product Subscription")}.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.apiProductSubscriptionJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, ApiProductSubscriptionNotFound, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      Some(List(ApiRole.canGetApiProductSubscriptionAtOneBank)),
      http4sPartialFunction = Some(getApiProductSubscription)
    ).disableAutoValidateRoles()

    // Route: PUT /obp/v7.0.0/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID/status
    // The one write a billing adapter makes.
    val updateApiProductSubscriptionStatus: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "management" / "api-product-subscriptions" / apiProductSubscriptionId / "status" =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          val rawBody = cc.httpBody.getOrElse("")
          for {
            putJson <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the PutApiProductSubscriptionStatusJsonV700", 400, Some(cc)) {
              com.openbankproject.commons.util.JsonAliases.parse(rawBody).extractAs[PutApiProductSubscriptionStatusJsonV700]
            }
            (subscription, _) <- NewStyle.function.getApiProductSubscriptionById(apiProductSubscriptionId, Some(cc))
            _ <- subscriptionRoleCheck(subscription.bankId, user.userId, ApiRole.canUpdateApiProductSubscriptionStatusAtOneBank, cc)
            (updated, _) <- NewStyle.function.updateApiProductSubscriptionStatus(apiProductSubscriptionId, putJson.status, putJson.end_date, Some(cc))
            json <- subscriptionWithAttributesJson(updated, cc)
          } yield json
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(updateApiProductSubscriptionStatus),
      "PUT",
      "/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID/status",
      "Update Api Product Subscription Status",
      s"""Move an Api Product Subscription to a new status. This is the one write a billing system makes.
        |
        |Allowed transitions: `requested` to `active` or `cancelled`; `active` to `past_due`, `suspended` or `cancelled`;
        |`past_due` to `active`, `suspended` or `cancelled`; `suspended` to `active` or `cancelled`. `cancelled` is terminal.
        |`end_date`, when given, replaces the stored end date.
        |
        |The role is checked at the subscription's bank.
        |
        |See ${Glossary.getGlossaryItemLink("API Product Subscription")}.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      JSONFactory700.putApiProductSubscriptionStatusJsonV700Example,
      JSONFactory700.apiProductSubscriptionJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat, ApiProductSubscriptionNotFound, InvalidApiProductSubscriptionStatus, InvalidApiProductSubscriptionStatusTransition, UpdateApiProductSubscriptionError, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      Some(List(ApiRole.canUpdateApiProductSubscriptionStatusAtOneBank)),
      http4sPartialFunction = Some(updateApiProductSubscriptionStatus)
    ).disableAutoValidateRoles()

    // Route: DELETE /obp/v7.0.0/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID
    val deleteApiProductSubscription: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "management" / "api-product-subscriptions" / apiProductSubscriptionId =>
        EndpointHelpers.withUserDelete(req) { (user, cc) =>
          for {
            (subscription, _) <- NewStyle.function.getApiProductSubscriptionById(apiProductSubscriptionId, Some(cc))
            _ <- subscriptionRoleCheck(subscription.bankId, user.userId, ApiRole.canDeleteApiProductSubscriptionAtOneBank, cc)
            // A live subscription is cancelled first so that Phase 3 enforcement releases what it granted.
            _ <- if (subscription.status == ApiProductSubscriptionStatus.Cancelled) Future.successful(())
                 else NewStyle.function.updateApiProductSubscriptionStatus(apiProductSubscriptionId, ApiProductSubscriptionStatus.Cancelled, None, Some(cc))
            _ <- NewStyle.function.deleteApiProductSubscriptionAttributes(apiProductSubscriptionId, Some(cc))
            _ <- Future(code.apiproductsubscription.MappedApiProductSubscriptionScopesProvider.deleteScopeRecords(apiProductSubscriptionId))
            _ <- NewStyle.function.deleteApiProductSubscription(apiProductSubscriptionId, Some(cc))
          } yield ""
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deleteApiProductSubscription),
      "DELETE",
      "/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID",
      "Delete Api Product Subscription",
      s"""Delete an Api Product Subscription and its attributes. A live subscription is cancelled first, so anything
        |it granted to the Consumer is released. Prefer cancelling over deleting: a cancelled subscription is history.
        |
        |The role is checked at the subscription's bank.
        |
        |See ${Glossary.getGlossaryItemLink("API Product Subscription")}.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      EmptyBody,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, ApiProductSubscriptionNotFound, DeleteApiProductSubscriptionError, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      Some(List(ApiRole.canDeleteApiProductSubscriptionAtOneBank)),
      http4sPartialFunction = Some(deleteApiProductSubscription)
    ).disableAutoValidateRoles()

    // Route: POST /obp/v7.0.0/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID/attribute (201)
    val createApiProductSubscriptionAttribute: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "api-product-subscriptions" / apiProductSubscriptionId / "attribute" =>
        EndpointHelpers.executeFutureCreated(req) {
          implicit val cc: CallContext = req.callContext
          val rawBody = cc.httpBody.getOrElse("")
          val user = cc.user.openOrThrowException(AuthenticatedUserIsRequired)
          for {
            (subscription, _) <- NewStyle.function.getApiProductSubscriptionById(apiProductSubscriptionId, Some(cc))
            _ <- subscriptionRoleCheck(subscription.bankId, user.userId, ApiRole.canCreateApiProductSubscriptionAttributeAtOneBank, cc)
            postJson <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the ApiProductSubscriptionAttributeJsonV700", 400, Some(cc)) {
              com.openbankproject.commons.util.JsonAliases.parse(rawBody).extractAs[ApiProductSubscriptionAttributeJsonV700]
            }
            (attribute, _) <- NewStyle.function.createOrUpdateApiProductSubscriptionAttribute(
              subscription.apiProductSubscriptionId, None, postJson.name, postJson.`type`, postJson.value, postJson.is_active, Some(cc))
          } yield JSONFactory700.createApiProductSubscriptionAttributeResponseJsonV700(attribute)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createApiProductSubscriptionAttribute),
      "POST",
      "/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID/attribute",
      "Create Api Product Subscription Attribute",
      s"""Create an attribute on an Api Product Subscription. Billing systems store their own identifiers here,
        |for example `STRIPE_SUBSCRIPTION_ID`.
        |
        |The role is checked at the subscription's bank.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      JSONFactory700.apiProductSubscriptionAttributeJsonV700Example,
      JSONFactory700.apiProductSubscriptionAttributeResponseJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat, ApiProductSubscriptionNotFound, CreateApiProductSubscriptionAttributeError, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      Some(List(ApiRole.canCreateApiProductSubscriptionAttributeAtOneBank)),
      http4sPartialFunction = Some(createApiProductSubscriptionAttribute)
    ).disableAutoValidateRoles()

    // Route: PUT /obp/v7.0.0/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID/attributes/API_PRODUCT_SUBSCRIPTION_ATTRIBUTE_ID
    val updateApiProductSubscriptionAttribute: Http4sRoute = Http4sRoute {
      case req @ PUT -> `prefixPath` / "management" / "api-product-subscriptions" / apiProductSubscriptionId / "attributes" / attributeId =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          val rawBody = cc.httpBody.getOrElse("")
          for {
            (subscription, _) <- NewStyle.function.getApiProductSubscriptionById(apiProductSubscriptionId, Some(cc))
            _ <- subscriptionRoleCheck(subscription.bankId, user.userId, ApiRole.canUpdateApiProductSubscriptionAttributeAtOneBank, cc)
            (existing, _) <- NewStyle.function.getApiProductSubscriptionAttributeById(attributeId, Some(cc))
            _ <- Helper.booleanToFuture(s"$ApiProductSubscriptionAttributeNotFound The attribute does not belong to API_PRODUCT_SUBSCRIPTION_ID($apiProductSubscriptionId)", 404, Some(cc)) {
              existing.apiProductSubscriptionId == subscription.apiProductSubscriptionId
            }
            putJson <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the ApiProductSubscriptionAttributeJsonV700", 400, Some(cc)) {
              com.openbankproject.commons.util.JsonAliases.parse(rawBody).extractAs[ApiProductSubscriptionAttributeJsonV700]
            }
            (attribute, _) <- NewStyle.function.createOrUpdateApiProductSubscriptionAttribute(
              subscription.apiProductSubscriptionId, Some(attributeId), putJson.name, putJson.`type`, putJson.value, putJson.is_active, Some(cc))
          } yield JSONFactory700.createApiProductSubscriptionAttributeResponseJsonV700(attribute)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(updateApiProductSubscriptionAttribute),
      "PUT",
      "/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID/attributes/API_PRODUCT_SUBSCRIPTION_ATTRIBUTE_ID",
      "Update Api Product Subscription Attribute",
      s"""Update an attribute of an Api Product Subscription.
        |
        |The role is checked at the subscription's bank.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      JSONFactory700.apiProductSubscriptionAttributeJsonV700Example,
      JSONFactory700.apiProductSubscriptionAttributeResponseJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, InvalidJsonFormat, ApiProductSubscriptionNotFound, ApiProductSubscriptionAttributeNotFound, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      Some(List(ApiRole.canUpdateApiProductSubscriptionAttributeAtOneBank)),
      http4sPartialFunction = Some(updateApiProductSubscriptionAttribute)
    ).disableAutoValidateRoles()

    // Route: GET /obp/v7.0.0/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID/attributes
    val getApiProductSubscriptionAttributes: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "api-product-subscriptions" / apiProductSubscriptionId / "attributes" =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          for {
            (subscription, _) <- NewStyle.function.getApiProductSubscriptionById(apiProductSubscriptionId, Some(cc))
            _ <- subscriptionRoleCheck(subscription.bankId, user.userId, ApiRole.canGetApiProductSubscriptionAtOneBank, cc)
            (attributes, _) <- NewStyle.function.getApiProductSubscriptionAttributes(subscription.apiProductSubscriptionId, Some(cc))
          } yield attributes.map(JSONFactory700.createApiProductSubscriptionAttributeResponseJsonV700)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getApiProductSubscriptionAttributes),
      "GET",
      "/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID/attributes",
      "Get Api Product Subscription Attributes",
      s"""Get the attributes of an Api Product Subscription.
        |
        |The role is checked at the subscription's bank.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      List(JSONFactory700.apiProductSubscriptionAttributeResponseJsonV700Example),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, ApiProductSubscriptionNotFound, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      Some(List(ApiRole.canGetApiProductSubscriptionAtOneBank)),
      http4sPartialFunction = Some(getApiProductSubscriptionAttributes)
    ).disableAutoValidateRoles()

    // Route: DELETE /obp/v7.0.0/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID/attributes/API_PRODUCT_SUBSCRIPTION_ATTRIBUTE_ID
    val deleteApiProductSubscriptionAttribute: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "management" / "api-product-subscriptions" / apiProductSubscriptionId / "attributes" / attributeId =>
        EndpointHelpers.withUserDelete(req) { (user, cc) =>
          for {
            (subscription, _) <- NewStyle.function.getApiProductSubscriptionById(apiProductSubscriptionId, Some(cc))
            _ <- subscriptionRoleCheck(subscription.bankId, user.userId, ApiRole.canDeleteApiProductSubscriptionAttributeAtOneBank, cc)
            (existing, _) <- NewStyle.function.getApiProductSubscriptionAttributeById(attributeId, Some(cc))
            _ <- Helper.booleanToFuture(s"$ApiProductSubscriptionAttributeNotFound The attribute does not belong to API_PRODUCT_SUBSCRIPTION_ID($apiProductSubscriptionId)", 404, Some(cc)) {
              existing.apiProductSubscriptionId == subscription.apiProductSubscriptionId
            }
            _ <- NewStyle.function.deleteApiProductSubscriptionAttribute(attributeId, Some(cc))
          } yield ""
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deleteApiProductSubscriptionAttribute),
      "DELETE",
      "/management/api-product-subscriptions/API_PRODUCT_SUBSCRIPTION_ID/attributes/API_PRODUCT_SUBSCRIPTION_ATTRIBUTE_ID",
      "Delete Api Product Subscription Attribute",
      s"""Delete an attribute of an Api Product Subscription.
        |
        |The role is checked at the subscription's bank.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      EmptyBody,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, ApiProductSubscriptionNotFound, ApiProductSubscriptionAttributeNotFound, DeleteApiProductSubscriptionAttributeError, UnknownError),
      apiTagApi :: apiTagApiProductSubscription :: Nil,
      Some(List(ApiRole.canDeleteApiProductSubscriptionAttributeAtOneBank)),
      http4sPartialFunction = Some(deleteApiProductSubscriptionAttribute)
    ).disableAutoValidateRoles()

    // Route: DELETE /obp/v7.0.0/management/banks/BANK_ID/cards/CARD_ID/attributes/CARD_ATTRIBUTE_ID
    val deleteCardAttribute: Http4sRoute = Http4sRoute {
      case req @ DELETE -> `prefixPath` / "management" / "banks" / _ / "cards" / cardId / "attributes" / attributeId =>
        EndpointHelpers.withUserAndBankDelete(req) { (_, bank, cc) =>
          for {
            (attribute, _) <- NewStyle.function.getCardAttributeById(attributeId, Some(cc), 404)
            _ <- Helper.booleanToFuture(s"$CardAttributeNotFound The attribute does not belong to CARD_ID($cardId) at BANK_ID(${bank.bankId.value})", 404, Some(cc)) {
              attribute.cardId.contains(cardId) && attribute.bankId.contains(bank.bankId)
            }
            _ <- NewStyle.function.deleteCardAttribute(attributeId, Some(cc))
          } yield ()
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deleteCardAttribute),
      "DELETE",
      "/management/banks/BANK_ID/cards/CARD_ID/attributes/CARD_ATTRIBUTE_ID",
      "Delete Card Attribute",
      s"""Delete an attribute of a Card at the bank.
        |
        |The attribute must belong to the card CARD_ID at BANK_ID. Deleting a card or its account deletes the card's attributes as well.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      EmptyBody,
      List($AuthenticatedUserIsRequired, $BankNotFound, UserHasMissingRoles, CardAttributeNotFound, UnknownError),
      apiTagCard :: apiTagCardAttribute :: apiTagAttribute :: Nil,
      Some(List(ApiRole.canDeleteCardsForBank)),
      http4sPartialFunction = Some(deleteCardAttribute)
    )

    // ═══════════════════════════════════════════════════════════════════════════
    // Maker/checker for dynamic code: Dynamic Change Requests
    // Design: docs/MAKER_CHECKER_DYNAMIC_CODE_DESIGN.md. Approval is system level (no bank endpoints).
    // ═══════════════════════════════════════════════════════════════════════════

    import code.dynamicchangerequest.{DynamicChangeRequestTrait, MakerChecker}
    import code.api.v7_0_0.JSONFactory700.{DynamicChangeRequestJsonV700, DynamicChangeRequestsJsonV700, PostApproveDynamicChangeRequestJsonV700, PostDeactivateDynamicArtefactJsonV700, PostDynamicChangeRequestJsonV700, PostRejectDynamicChangeRequestJsonV700, PostWithdrawDynamicChangeRequestJsonV700}
    import com.openbankproject.commons.model.enums.{DynamicChangeRequestOperation, DynamicChangeRequestTargetType}
    import com.openbankproject.commons.model.enums.DynamicChangeRequestTargetType._

    private def changeRequestProvider = DynamicChangeRequestTrait.dynamicChangeRequest.vend

    private def loadChangeRequest(id: String, cc: CallContext): Future[DynamicChangeRequestTrait] = Future {
      unboxFullOrFail(changeRequestProvider.getById(id), Some(cc), s"$DynamicChangeRequestNotFound CHANGE_REQUEST_ID($id)", 404)
    }.map(MakerChecker.expireIfDue)

    /** The maker must already hold the role the direct v4/v6 write would demand. */
    private def makerRolesFor(targetType: DynamicChangeRequestTargetType, operation: DynamicChangeRequestOperation.Value, bankLevel: Boolean): List[ApiRole] =
      (targetType, operation) match {
        case (DYNAMIC_RESOURCE_DOC, DynamicChangeRequestOperation.CREATE)            => if (bankLevel) List(ApiRole.canCreateBankLevelDynamicResourceDoc) else List(ApiRole.canCreateDynamicResourceDoc)
        case (DYNAMIC_RESOURCE_DOC, DynamicChangeRequestOperation.UPDATE | DynamicChangeRequestOperation.ACTIVATE) => if (bankLevel) List(ApiRole.canUpdateBankLevelDynamicResourceDoc) else List(ApiRole.canUpdateDynamicResourceDoc)
        case (DYNAMIC_RESOURCE_DOC, DynamicChangeRequestOperation.DELETE)            => if (bankLevel) List(ApiRole.canDeleteBankLevelDynamicResourceDoc) else List(ApiRole.canDeleteDynamicResourceDoc)
        case (DYNAMIC_MESSAGE_DOC, DynamicChangeRequestOperation.CREATE)             => if (bankLevel) List(ApiRole.canCreateBankLevelDynamicMessageDoc) else List(ApiRole.canCreateDynamicMessageDoc)
        case (DYNAMIC_MESSAGE_DOC, DynamicChangeRequestOperation.UPDATE | DynamicChangeRequestOperation.ACTIVATE)  => List(ApiRole.canUpdateDynamicMessageDoc)
        case (DYNAMIC_MESSAGE_DOC, DynamicChangeRequestOperation.DELETE)             => if (bankLevel) List(ApiRole.canDeleteBankLevelDynamicMessageDoc) else List(ApiRole.canDeleteDynamicMessageDoc)
        case (CONNECTOR_METHOD, DynamicChangeRequestOperation.CREATE)                => List(ApiRole.canCreateConnectorMethod)
        case (CONNECTOR_METHOD, _)                     => List(ApiRole.canUpdateConnectorMethod)
        case (ABAC_RULE, DynamicChangeRequestOperation.CREATE)                       => List(ApiRole.canCreateAbacRule)
        case (ABAC_RULE, DynamicChangeRequestOperation.UPDATE | DynamicChangeRequestOperation.ACTIVATE)            => List(ApiRole.canUpdateAbacRule)
        case (ABAC_RULE, DynamicChangeRequestOperation.DELETE)                       => List(ApiRole.canDeleteAbacRule)
        case _                                         => List(ApiRole.canApproveDynamicChangeRequest)
      }

    /** The v4/v6 path the explicit submission stands in for, so apply() resolves the same scope. */
    private def syntheticRequestPath(targetType: DynamicChangeRequestTargetType, targetId: Option[String], bankId: Option[String]): (String, String) = {
      val (version, segment) = targetType match {
        case DYNAMIC_RESOURCE_DOC => ("v4.0.0", "dynamic-resource-docs")
        case DYNAMIC_MESSAGE_DOC  => ("v4.0.0", "dynamic-message-docs")
        case CONNECTOR_METHOD     => ("v4.0.0", "connector-methods")
        case ABAC_RULE            => ("v6.0.0", "abac-rules")
        case other                => ("v7.0.0", other.toString.toLowerCase.replace('_', '-'))
      }
      val scope = bankId.filter(_.nonEmpty).map(b => s"/banks/$b").getOrElse("")
      val id = targetId.filter(_.nonEmpty).map("/" + _).getOrElse("")
      (version, s"/obp/$version/management$scope/$segment$id")
    }

    /** True when the target is in the space the request names: that bank, or system level. */
    private def targetInScope(targetType: DynamicChangeRequestTargetType, targetId: String, bankId: Option[String]): Boolean = {
      val wanted = bankId.filter(_.nonEmpty)
      def sameSpace(found: Option[String]) = found.flatMap(Option(_)).filter(_.nonEmpty) == wanted
      targetType match {
        case DYNAMIC_RESOURCE_DOC => code.dynamicResourceDoc.DynamicResourceDocProvider.provider.vend.getById(None, targetId).exists(r => sameSpace(r.bankId))
        case DYNAMIC_MESSAGE_DOC  => code.dynamicMessageDoc.DynamicMessageDocProvider.provider.vend.getById(None, targetId).exists(r => sameSpace(r.bankId))
        case _                    => true
      }
    }

    private val changeRequestExample = DynamicChangeRequestJsonV700(
      dynamic_change_request_id = "0d1c9e3c-6c2b-4c1e-9a53-2d5b2f0d7f11",
      target_type = "DYNAMIC_RESOURCE_DOC",
      target_id = "",
      operation = "CREATE",
      status = "INITIATED",
      request_verb = "POST",
      request_path = "/obp/v4.0.0/management/dynamic-resource-docs",
      payload_hash = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08",
      current_payload_hash = "",
      proposed_payload = Extraction.decompose(jsonDynamicResourceDoc),
      // A CREATE has nothing to replace. The swagger export needs an object here, not JNothing.
      current_payload = JObject(Nil),
      requestor_user_id = code.api.util.ExampleValue.userIdExample.value,
      business_justification = "Expose the new loan quote endpoint for the mobile app.",
      checker_user_id = "",
      checker_comment = "",
      created_at = APIUtil.DateWithMsExampleString,
      actioned_at = "",
      expires_at = APIUtil.DateWithMsExampleString
    )

    private val makerCheckerIntro =
      s"""Maker/checker for runtime-supplied code and configuration (dynamic resource docs, connector methods, dynamic message docs, ABAC rules).
        |
        |When `dynamic_code_requires_approval` is true and the target type is listed in `dynamic_code_approval_target_types`, the v4.0.0 / v6.0.0 create, update and delete endpoints validate and compile the body as before but return `202 Accepted` with a Dynamic Change Request instead of applying it. A DIFFERENT user holding `CanApproveDynamicChangeRequest` approves the request by its `payload_hash`; only then is the change applied, and the runtime executes only rows whose body hash equals the approved hash.
        |
        |Approval is system level. Dynamic code runs in the shared JVM, so a bank-level artefact is approved by the same system-level checker; there are no bank-level change request endpoints.
        |""".stripMargin

    val createDynamicChangeRequest: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "dynamic-change-requests" =>
        EndpointHelpers.executeFutureCreated(req) {
          implicit val cc: CallContext = req.callContext
          val u = cc.user.openOrThrowException(AuthenticatedUserIsRequired)
          val rawBody = cc.httpBody.getOrElse("")
          for {
            postJson <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the PostDynamicChangeRequestJsonV700", 400, Some(cc)) {
              com.openbankproject.commons.util.JsonAliases.parse(rawBody).extractAs[PostDynamicChangeRequestJsonV700]
            }
            targetType <- NewStyle.function.tryons(s"$InvalidJsonFormat target_type must be one of ${DynamicChangeRequestTargetType.values.mkString(", ")}", 400, Some(cc)) {
              DynamicChangeRequestTargetType.withName(postJson.target_type)
            }
            operation <- NewStyle.function.tryons(s"$InvalidJsonFormat operation must be one of CREATE, UPDATE, DELETE, ACTIVATE", 400, Some(cc)) {
              DynamicChangeRequestOperation.withName(postJson.operation)
            }
            _ <- Helper.booleanToFuture(s"$InvalidJsonFormat operation DEACTIVATE is a direct action, use the deactivation endpoint", cc = Some(cc)) { operation != DynamicChangeRequestOperation.DEACTIVATE }
            // re-activating a deactivated row needs a second person even when approval is off
            _ <- Helper.booleanToFuture(s"$DynamicChangeRequestTargetTypeNotManaged ${postJson.target_type}", cc = Some(cc)) {
              MakerChecker.isManaged(targetType) ||
                (operation == DynamicChangeRequestOperation.ACTIVATE && MakerChecker.applicableTargetTypes.contains(targetType))
            }
            _ <- Helper.booleanToFuture(s"$InvalidJsonFormat target_id is required for ${operation}", cc = Some(cc)) {
              operation == DynamicChangeRequestOperation.CREATE || postJson.target_id.exists(_.nonEmpty)
            }
            bankLevel = postJson.bank_id.exists(_.nonEmpty)
            roles = makerRolesFor(targetType, operation, bankLevel)
            _ <- Helper.booleanToFuture(UserHasMissingRoles + roles.mkString(" or "), failCode = 403, cc = Some(cc)) {
              APIUtil.hasAtLeastOneEntitlement(postJson.bank_id.getOrElse(""), u.userId, roles)
            }
            // only targets in the bank the role was checked at, or system level
            _ <- Helper.booleanToFuture(s"$DynamicChangeRequestTargetNotFound ${targetType} ${postJson.target_id.getOrElse("")}", 404, Some(cc)) {
              operation == DynamicChangeRequestOperation.CREATE || targetInScope(targetType, postJson.target_id.getOrElse(""), postJson.bank_id)
            }
            (verb, path) = {
              val (_, p) = syntheticRequestPath(targetType, postJson.target_id, postJson.bank_id)
              (operation match { case DynamicChangeRequestOperation.CREATE => "POST"; case DynamicChangeRequestOperation.UPDATE => "PUT"; case DynamicChangeRequestOperation.DELETE => "DELETE"; case _ => "POST" }, p)
            }
            payload = if (operation == DynamicChangeRequestOperation.ACTIVATE) """{"is_active":true}""" else com.openbankproject.commons.util.JsonAliases.compactRender(postJson.proposed_payload)
            created <- Future(MakerChecker.submit(targetType, operation, postJson.target_id, verb, path, payload, u.userId, postJson.business_justification.getOrElse("")))
              .map(unboxFullOrFail(_, Some(cc), DynamicChangeRequestTargetNotFound, 404))
          } yield JSONFactory700.createDynamicChangeRequestJsonV700(created)
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(createDynamicChangeRequest),
      "POST",
      "/management/dynamic-change-requests",
      "Create Dynamic Change Request",
      s"""Submit a change to a dynamic artefact for approval by a second user.
        |
        |$makerCheckerIntro
        |This explicit submission is for tooling that wants to attach a `business_justification` up front. In the common case the maker simply calls the v4.0.0 / v6.0.0 create, update or delete endpoint and receives the change request in a `202 Accepted` response.
        |
        |`proposed_payload` is the exact body the corresponding v4.0.0 / v6.0.0 endpoint accepts. `bank_id` selects the bank-level variant of that endpoint; omit it for system level. `target_id` is required for UPDATE, DELETE and ACTIVATE. The caller must hold the role the direct write would demand (for example `CanCreateDynamicResourceDoc`).
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      PostDynamicChangeRequestJsonV700("DYNAMIC_RESOURCE_DOC", "CREATE", None, None, Extraction.decompose(jsonDynamicResourceDoc), Some("Expose the new loan quote endpoint for the mobile app.")),
      changeRequestExample,
      List($AuthenticatedUserIsRequired, InvalidJsonFormat, UserHasMissingRoles, DynamicChangeRequestTargetTypeNotManaged, DynamicChangeRequestTargetNotFound, UnknownError),
      apiTagDynamicChangeRequest :: apiTagDynamic :: Nil,
      None,
      http4sPartialFunction = Some(createDynamicChangeRequest)
    )

    val getDynamicChangeRequests: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "dynamic-change-requests" =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          val q = req.uri.query.multiParams
          def param(name: String): Option[String] = q.get(name).flatMap(_.headOption).filter(_.nonEmpty)
          Future {
            changeRequestProvider.getAll(param("status"), param("target_type"), param("target_id"), param("requestor_user_id"))
              .map(MakerChecker.expireIfDue)
          }.map(rows => DynamicChangeRequestsJsonV700(rows.map(JSONFactory700.createDynamicChangeRequestJsonV700)))
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getDynamicChangeRequests),
      "GET",
      "/management/dynamic-change-requests",
      "Get Dynamic Change Requests",
      s"""Returns all Dynamic Change Requests, newest first. The table is never pruned: it is the audit log of every proposed, approved, rejected, withdrawn, expired and failed change.
        |
        |Optional query parameters: `status` (INITIATED, APPROVED, REJECTED, WITHDRAWN, EXPIRED, FAILED), `target_type`, `target_id`, `requestor_user_id`.
        |
        |$makerCheckerIntro
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      DynamicChangeRequestsJsonV700(List(changeRequestExample)),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      apiTagDynamicChangeRequest :: apiTagDynamic :: Nil,
      Some(List(ApiRole.canGetDynamicChangeRequests)),
      http4sPartialFunction = Some(getDynamicChangeRequests)
    )

    val getMyDynamicChangeRequests: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "my" / "dynamic-change-requests" =>
        EndpointHelpers.withUser(req) { (u, cc) =>
          Future(changeRequestProvider.getByRequestorUserId(u.userId).map(MakerChecker.expireIfDue))
            .map(rows => DynamicChangeRequestsJsonV700(rows.map(JSONFactory700.createDynamicChangeRequestJsonV700)))
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getMyDynamicChangeRequests),
      "GET",
      "/my/dynamic-change-requests",
      "Get My Dynamic Change Requests",
      s"""Returns the Dynamic Change Requests submitted by the authenticated user, newest first. No role is required.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      DynamicChangeRequestsJsonV700(List(changeRequestExample)),
      List($AuthenticatedUserIsRequired, UnknownError),
      apiTagDynamicChangeRequest :: apiTagDynamic :: Nil,
      None,
      http4sPartialFunction = Some(getMyDynamicChangeRequests)
    )

    // Route: POST /obp/v7.0.0/management/dynamic-resource-docs/compile
    // Dry run for tooling: compile a method body and report the compiler's diagnostics, mapped to the
    // body's own line numbers. Nothing is stored, evaluated or cached. Compiling is still a full scalac run
    // that can execute code at top level, so it needs the create role, the kill switch, and a per-user throttle.
    private val dynamicCompileCallsPerMinute = 20
    private val dynamicCompileCalls = new java.util.concurrent.ConcurrentHashMap[String, java.util.ArrayDeque[Long]]()
    private def allowDynamicCompile(userId: String): Boolean = dynamicCompileCalls.synchronized {
      val now = System.currentTimeMillis()
      val q = dynamicCompileCalls.computeIfAbsent(userId, _ => new java.util.ArrayDeque[Long]())
      while (!q.isEmpty && q.peekFirst() < now - 60000L) q.pollFirst()
      if (q.size() >= dynamicCompileCallsPerMinute) false else { q.addLast(now); true }
    }

    val compileDynamicResourceDoc: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "dynamic-resource-docs" / "compile" =>
        EndpointHelpers.withUser(req) { (u, cc) =>
          import code.api.v7_0_0.JSONFactory700.{DynamicCompileErrorJsonV700, DynamicCompileResultJsonV700, DynamicResourceDocCompileJsonV700}
          for {
            _ <- code.util.Helper.booleanToFuture(s"${code.api.util.ErrorMessages.TooManyRequests} at most $dynamicCompileCallsPerMinute dry-run compiles per minute per user", 429, Some(cc)) { allowDynamicCompile(u.userId) }
            body <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the ${classOf[DynamicResourceDocCompileJsonV700].getSimpleName}", 400, Some(cc)) {
              com.openbankproject.commons.util.JsonAliases.parse(cc.httpBody.getOrElse("")).extractAs[DynamicResourceDocCompileJsonV700]
            }
            _ <- code.util.Helper.booleanToFuture(s"""$InvalidJsonFormat The request_verb must be one of ["POST", "PUT", "GET", "DELETE"]""", cc = Some(cc)) {
              Set("POST", "PUT", "GET", "DELETE").contains(body.request_verb)
            }
            programmingLang = body.programming_lang.getOrElse("Scala")
            _ <- code.util.Helper.booleanToFuture(
              s"""${code.api.util.ErrorMessages.DynamicCodeLangNotSupport} programming_lang $programmingLang, currently supported languages: ${code.api.dynamic.endpoint.helper.CompiledObjects.supportedLanguagesText}""",
              cc = Some(cc)) {
              code.api.dynamic.endpoint.helper.CompiledObjects.isSupportedLanguage(programmingLang)
            }
            // A Dynamic Query runs no user code, so only the other languages need dynamic code to be enabled.
            _ <- code.util.Helper.booleanToFuture(DynamicCodeExecutionDisabled, cc = Some(cc)) {
              code.api.util.DynamicUtil.dynamicCodeExecutionEnabled || code.api.dynamic.endpoint.helper.CompiledObjects.isQuery(programmingLang)
            }
            _ <- code.util.Helper.booleanToFuture(s"${code.api.util.ErrorMessages.DynamicQueryInvalid}${code.api.dynamic.endpoint.helper.CompiledObjects.queryVerbMessage}", cc = Some(cc)) {
              code.api.dynamic.endpoint.helper.CompiledObjects.verbAllowed(programmingLang, body.request_verb)
            }
            result <- Future {
              val start = System.currentTimeMillis()
              val problems = scala.util.Try(code.api.dynamic.endpoint.helper.CompiledObjects.compileProblems(body.example_request_body, body.success_response_body, body.method_body, programmingLang)) match {
                case scala.util.Success(ps) => ps
                case scala.util.Failure(e) => List(code.api.util.DynamicUtil.CompileProblem(0, 0, "ERROR", Option(e.getMessage).getOrElse(e.toString)))
              }
              // building a Java class runs its constructor, so Java skips this step
              val isJava = code.api.util.APIUtil.normaliseDynamicCodeLanguage(programmingLang) == "java"
              val dependencyError: Option[String] =
                if (problems.nonEmpty || isJava) None
                else scala.util.Try(code.api.dynamic.endpoint.helper.CompiledObjects(body.example_request_body, body.success_response_body, body.method_body, programmingLang).validateDependency()) match {
                  case scala.util.Success(_) => None
                  case scala.util.Failure(e: code.api.JsonResponseException) => Some(com.openbankproject.commons.util.JsonAliases.compactRender(e.jsonResponse.body))
                  case scala.util.Failure(e) => Some(Option(e.getMessage).getOrElse(e.toString))
                }
              DynamicCompileResultJsonV700(
                compiles = problems.isEmpty && dependencyError.isEmpty,
                errors = problems.map(p => DynamicCompileErrorJsonV700(p.line, p.column, p.severity, p.message)),
                dependency_error = dependencyError,
                duration_ms = System.currentTimeMillis() - start
              )
            }
          } yield result
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(compileDynamicResourceDoc),
      "POST",
      "/management/dynamic-resource-docs/compile",
      "Compile Dynamic Resource Doc (dry run)",
      s"""Compiles a Dynamic Resource Doc method body exactly as Create Dynamic Resource Doc would, and reports the result without storing anything.
        |
        |Send the fields that shape the compiled code: `request_verb`, `request_url`, the URL-encoded `method_body`, and the optional
        |`example_request_body` and `success_response_body` (they become the generated `RequestRootJsonClass` / `ResponseRootJsonClass`).
        |
        |`programming_lang` is the language of the method body, as on Create Dynamic Resource Doc: one of ${code.api.dynamic.endpoint.helper.CompiledObjects.supportedLanguagesText}.
        |It is optional and defaults to Scala. Any other value is rejected with ${code.api.util.ErrorMessages.DynamicCodeLangNotSupport.takeWhile(_ != ':')}.
        |A Java body is compiled as written, so `example_request_body` and `success_response_body` do not affect it. It must declare a public class
        |implementing `Supplier<Function<Object[], Object>>`; the function receives the raw request body, the path parameters and the CallContext.
        |
        |A `Query` body is a Dynamic Query declaration, not code: nothing is compiled, and it is checked against the Dynamic Entity definitions
        |instead, with any problem reported in `errors` without a line number. A Dynamic Query only reads, so its `request_verb` must be `GET`,
        |and it does not need user-supplied code to be enabled. See the Glossary entry Dynamic Query.
        |
        |`errors` carry the compiler's messages with `line` and `column` relative to the method body you sent (the server's added lines are
        |subtracted; 0 when the compiler gave no position). When the body compiles and `dynamic_code_obp_calls_are_restricted` is on,
        |the dependency validator runs too and any forbidden call is reported in `dependency_error`. `compiles` is true only when both pass.
        |
        |The compiler diagnostics are produced without running anything. When the body compiles, the dependency check builds it as Create would,
        |so the same rules apply as for creating: the
        |`allow_user_generated_scala_code` kill switch, the create role, and at most $dynamicCompileCallsPerMinute calls per minute per user.
        |A Java body gets no dependency check here, because building it would run its constructor and static initialisers;
        |Create Dynamic Resource Doc checks it.
        |
        |Built for editors that let an author, or an assistant such as Opey, iterate on a body until it compiles before submitting it.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      JSONFactory700.dynamicResourceDocCompileJsonV700Example,
      JSONFactory700.dynamicCompileResultJsonV700Example,
      List($AuthenticatedUserIsRequired, InvalidJsonFormat, UserHasMissingRoles, DynamicCodeExecutionDisabled, code.api.util.ErrorMessages.DynamicCodeLangNotSupport,
        code.api.util.ErrorMessages.DynamicQueryInvalid, code.api.util.ErrorMessages.TooManyRequests, UnknownError),
      apiTagDynamicResourceDoc :: apiTagDynamic :: Nil,
      Some(List(ApiRole.canCreateDynamicResourceDoc)),
      http4sPartialFunction = Some(compileDynamicResourceDoc)
    )

    /**
     * The value of a Right, or a failed Future carrying the Left's status and OBP error message, failed
     * the way booleanToFuture fails one (an APIFailureNewStyle), so it is answered with that status.
     */
    private def answerOrFail[A](answer: Either[(Int, String), A], cc: CallContext): Future[A] = Future {
      answer match {
        case Right(value) => value
        case Left((status, message)) =>
          code.api.util.APIUtil.fullBoxOrException[A](
            net.liftweb.common.Failure(message, net.liftweb.common.Empty, net.liftweb.common.Empty) ~> code.api.APIFailureNewStyle(message, status, Some(cc.toLight)))
            .openOrThrowException(message)
      }
    }

    // Route: POST /obp/v7.0.0/management/dynamic-resource-docs/explain
    // For the author of a Dynamic Query: the statements it would run (SQL with ? for values) and the access
    // it needs, for the requesting User or for an anonymous caller. Reads no record.
    val explainDynamicQuery: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "dynamic-resource-docs" / "explain" =>
        EndpointHelpers.withUser(req) { (u, cc) =>
          import code.api.v7_0_0.JSONFactory700.{DynamicQueryExplainJsonV700, createDynamicQueryExplanationJsonV700}
          import code.api.dynamic.entity.query.{DynamicQuery, DynamicQueryDeclaration}
          for {
            body <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the ${classOf[DynamicQueryExplainJsonV700].getSimpleName}", 400, Some(cc)) {
              com.openbankproject.commons.util.JsonAliases.parse(cc.httpBody.getOrElse("")).extractAs[DynamicQueryExplainJsonV700]
            }
            declaration <- answerOrFail(
              DynamicQueryDeclaration.parse(java.net.URLDecoder.decode(body.method_body, "UTF-8"))
                .left.map(error => (400, s"${code.api.util.ErrorMessages.DynamicQueryInvalid}${error.message}")), cc)
            space = body.bank_id.map(_.trim).filter(_.nonEmpty).flatMap(code.api.dynamic.entity.helper.DynamicEntitySpace.bankIdOrNoneForSystem)
            callerUserId = if (body.as_anonymous_caller.contains(true)) None else Some(u.userId)
            callerParameters = body.caller_parameters.map(_.trim).filter(_.nonEmpty)
              .map(text => org.http4s.Query.unsafeFromString(text).multiParams.map { case (name, values) => name -> values.toList })
              .getOrElse(Map.empty[String, List[String]])
            explanation <- Future {
              DynamicQuery.explain(space, declaration, callerParameters, callerUserId,
                if (callerUserId.isEmpty) "" else code.api.util.APIUtil.getConsumerPrimaryKey(Some(cc)))
            }
            explained <- answerOrFail(explanation.left.map(failure => (failure.status, failure.message)), cc)
          } yield createDynamicQueryExplanationJsonV700(explained, callerUserId)
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(explainDynamicQuery),
      "POST",
      "/management/dynamic-resource-docs/explain",
      "Explain Dynamic Query",
      s"""Explains how a Dynamic Query (a Dynamic Resource Doc whose `programming_lang` is `Query`) would be answered, without reading any record,
        |so its author can check that the SQL is sane and that the access rules are the ones they expect.
        |
        |Send the URL-encoded declaration as `method_body`, as in a Dynamic Resource Doc. Optionally:
        |
        |* `bank_id`: the Dynamic Entity space to explain it in, a bank id or `SYS`. The system space when absent.
        |* `caller_parameters`: the parameters a caller would add, as a query string, such as `obp_sort_by=name&obp_limit=10`.
        |* `as_anonymous_caller`: true to explain it for a caller who is not logged in, rather than for you.
        |
        |The answer has two parts.
        |
        |`steps` are the reads the query would make, in order: the page, its count when the envelope names one, then each join. Each step
        |says whether it goes through the query projection (with its SQL, every value shown as `?`), through the Dynamic Entity record
        |provider (described in words: OBP does not build that SQL), or reuses an earlier step's records. The SQL comes from the same code
        |that builds the statements a call runs, so it cannot differ from them.
        |
        |`entities`, `restricted_fields`, `rules`, `caller_may_run` and `refusal` describe access: every Dynamic Entity the query reads, with
        |the Role that grants read access and whether the explained caller can read it; every read-restricted field it returns, copies,
        |filters, sorts or picks by; the rules every Dynamic Query applies; and, when the caller could not run it, the exact refusal they
        |would get (${code.api.util.ErrorMessages.DynamicQueryEntityNotReadable.takeWhile(_ != ':')} or ${code.api.util.ErrorMessages.DynamicQueryInvalid.takeWhile(_ != ':')}).
        |
        |A declaration that is not valid is answered with ${code.api.util.ErrorMessages.DynamicQueryInvalid.takeWhile(_ != ':')}, as Check would answer it. See the Glossary entry Dynamic Query.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      JSONFactory700.dynamicQueryExplainJsonV700Example,
      JSONFactory700.dynamicQueryExplanationJsonV700Example,
      List($AuthenticatedUserIsRequired, InvalidJsonFormat, UserHasMissingRoles, code.api.util.ErrorMessages.DynamicQueryInvalid, UnknownError),
      apiTagDynamicResourceDoc :: apiTagDynamic :: Nil,
      Some(List(ApiRole.canCreateDynamicResourceDoc)),
      http4sPartialFunction = Some(explainDynamicQuery)
    )

    // Route: GET /obp/v7.0.0/management/dynamic-code-approval-config
    // Lets a client (the API Manager create/edit pages) tell the maker up front whether a write will be
    // applied or queued for approval. Authenticated, no role: any user who can create an artefact needs this.
    val getDynamicCodeApprovalConfig: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "dynamic-code-approval-config" =>
        EndpointHelpers.withUser(req) { (_, _) =>
          Future.successful(JSONFactory700.DynamicCodeApprovalConfigJsonV700(
            dynamic_code_execution_enabled = code.api.util.DynamicUtil.dynamicCodeExecutionEnabled,
            requires_approval        = MakerChecker.enabled,
            target_types             = if (MakerChecker.enabled) MakerChecker.managedTargetTypes.toList.sorted else Nil,
            delete_requires_approval = MakerChecker.enabled && MakerChecker.requireApprovalForDelete,
            request_ttl_hours        = MakerChecker.requestTtlHours,
            approval_role            = ApiRole.canApproveDynamicChangeRequest.toString
          ))
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getDynamicCodeApprovalConfig),
      "GET",
      "/management/dynamic-code-approval-config",
      "Get Dynamic Code Approval Config",
      s"""Returns whether maker/checker approval gates dynamic code and configuration on this instance, so a client can tell the maker before they submit.
        |
        |* `dynamic_code_execution_enabled` — the `allow_user_generated_scala_code` prop, the master kill switch. When false, creating or running any user-supplied Scala fails with $DynamicCodeExecutionDisabled, whatever the approval settings say.
        |* `requires_approval` — the `dynamic_code_requires_approval` prop. When false every other field is informational and writes are applied directly.
        |* `target_types` — the `dynamic_code_approval_target_types` prop: the target types whose create, update and delete calls are queued as Dynamic Change Requests. Empty when approval is off.
        |* `delete_requires_approval` — the `dynamic_code_delete_requires_approval` prop, combined with `requires_approval`.
        |* `request_ttl_hours` — the `dynamic_code_approval_request_ttl_hours` prop: INITIATED requests older than this expire. 0 means never.
        |* `approval_role` — the Role a checker must hold to approve, reject or deactivate.
        |
        |$makerCheckerIntro
        |No Role is required. ${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      JSONFactory700.dynamicCodeApprovalConfigJsonV700Example,
      List($AuthenticatedUserIsRequired, UnknownError),
      apiTagDynamicChangeRequest :: apiTagDynamic :: apiTagApi :: Nil,
      None,
      http4sPartialFunction = Some(getDynamicCodeApprovalConfig)
    )

    val getDynamicChangeRequest: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "dynamic-change-requests" / changeRequestId if changeRequestId.nonEmpty =>
        EndpointHelpers.withUser(req) { (_, cc) =>
          loadChangeRequest(changeRequestId, cc).map(JSONFactory700.createDynamicChangeRequestJsonV700)
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getDynamicChangeRequest),
      "GET",
      "/management/dynamic-change-requests/CHANGE_REQUEST_ID",
      "Get Dynamic Change Request",
      s"""Returns one Dynamic Change Request: the proposed payload, the live target's current payload (so a client can render a diff), both hashes and the status.
        |
        |A checker approves by sending back `payload_hash` exactly as returned here.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      changeRequestExample,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, DynamicChangeRequestNotFound, UnknownError),
      apiTagDynamicChangeRequest :: apiTagDynamic :: Nil,
      Some(List(ApiRole.canGetDynamicChangeRequests)),
      http4sPartialFunction = Some(getDynamicChangeRequest)
    )

    val approveDynamicChangeRequest: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "dynamic-change-requests" / changeRequestId / "approval" if changeRequestId.nonEmpty =>
        EndpointHelpers.withUser(req) { (u, cc) =>
          implicit val c: CallContext = cc
          val rawBody = cc.httpBody.getOrElse("")
          for {
            postJson <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the PostApproveDynamicChangeRequestJsonV700", 400, Some(cc)) {
              com.openbankproject.commons.util.JsonAliases.parse(rawBody).extractAs[PostApproveDynamicChangeRequestJsonV700]
            }
            request <- loadChangeRequest(changeRequestId, cc)
            approved <- Future(MakerChecker.approve(request, u.userId, postJson.payload_hash, postJson.checker_comment.getOrElse("")))
              .map(unboxFullOrFail(_, Some(cc), DynamicChangeRequestNotInitiated, 400))
          } yield JSONFactory700.createDynamicChangeRequestJsonV700(approved)
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(approveDynamicChangeRequest),
      "POST",
      "/management/dynamic-change-requests/CHANGE_REQUEST_ID/approval",
      "Approve Dynamic Change Request",
      s"""Approve a Dynamic Change Request and apply it.
        |
        |The checker must not be the requestor ($MakerCheckerSameUser). `payload_hash` must equal the request's stored hash, so the client has to show the checker exactly what is being approved. The server then re-checks that the live target has not changed since submission, wins the INITIATED to APPROVED transition (a concurrent approval or rejection loses), re-compiles and re-validates the payload, applies it through the same provider the v4.0.0 / v6.0.0 endpoint uses, and records the approved body hash on the target. If re-validation or apply fails the request is moved to FAILED with the reason in `checker_comment` and the target is left unchanged.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      PostApproveDynamicChangeRequestJsonV700("9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08", Some("Reviewed the method body; matches UAT hash.")),
      changeRequestExample.copy(status = "APPROVED", checker_user_id = code.api.util.ExampleValue.userIdExample.value, checker_comment = "Reviewed the method body; matches UAT hash.", actioned_at = APIUtil.DateWithMsExampleString),
      List($AuthenticatedUserIsRequired, InvalidJsonFormat, UserHasMissingRoles, DynamicChangeRequestNotFound, DynamicChangeRequestNotInitiated, DynamicChangeRequestHashMismatch, DynamicChangeRequestStale, MakerCheckerSameUser, DynamicChangeRequestApplyFailed, UnknownError),
      apiTagDynamicChangeRequest :: apiTagDynamic :: Nil,
      Some(List(ApiRole.canApproveDynamicChangeRequest)),
      http4sPartialFunction = Some(approveDynamicChangeRequest)
    )

    val rejectDynamicChangeRequest: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "dynamic-change-requests" / changeRequestId / "rejection" if changeRequestId.nonEmpty =>
        EndpointHelpers.withUser(req) { (u, cc) =>
          implicit val c: CallContext = cc
          val rawBody = cc.httpBody.getOrElse("")
          for {
            postJson <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the PostRejectDynamicChangeRequestJsonV700", 400, Some(cc)) {
              com.openbankproject.commons.util.JsonAliases.parse(rawBody).extractAs[PostRejectDynamicChangeRequestJsonV700]
            }
            _ <- Helper.booleanToFuture(CheckerCommentRequiredForRejection, cc = Some(cc)) { postJson.comment.trim.nonEmpty }
            request <- loadChangeRequest(changeRequestId, cc)
            rejected <- Future(MakerChecker.reject(request, u.userId, postJson.comment))
              .map(unboxFullOrFail(_, Some(cc), DynamicChangeRequestNotInitiated, 400))
          } yield JSONFactory700.createDynamicChangeRequestJsonV700(rejected)
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(rejectDynamicChangeRequest),
      "POST",
      "/management/dynamic-change-requests/CHANGE_REQUEST_ID/rejection",
      "Reject Dynamic Change Request",
      s"""Reject a Dynamic Change Request. A comment is required. The checker must not be the requestor. Nothing is applied.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      PostRejectDynamicChangeRequestJsonV700("Body performs network calls that are not permitted."),
      changeRequestExample.copy(status = "REJECTED", checker_user_id = code.api.util.ExampleValue.userIdExample.value, checker_comment = "Body performs network calls that are not permitted.", actioned_at = APIUtil.DateWithMsExampleString),
      List($AuthenticatedUserIsRequired, InvalidJsonFormat, UserHasMissingRoles, DynamicChangeRequestNotFound, DynamicChangeRequestNotInitiated, MakerCheckerSameUser, CheckerCommentRequiredForRejection, UnknownError),
      apiTagDynamicChangeRequest :: apiTagDynamic :: Nil,
      Some(List(ApiRole.canApproveDynamicChangeRequest)),
      http4sPartialFunction = Some(rejectDynamicChangeRequest)
    )

    val withdrawDynamicChangeRequest: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "dynamic-change-requests" / changeRequestId / "withdrawal" if changeRequestId.nonEmpty =>
        EndpointHelpers.withUser(req) { (u, cc) =>
          implicit val c: CallContext = cc
          val rawBody = cc.httpBody.getOrElse("")
          for {
            postJson <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the PostWithdrawDynamicChangeRequestJsonV700", 400, Some(cc)) {
              if (rawBody.trim.isEmpty) PostWithdrawDynamicChangeRequestJsonV700(None)
              else com.openbankproject.commons.util.JsonAliases.parse(rawBody).extractAs[PostWithdrawDynamicChangeRequestJsonV700]
            }
            request <- loadChangeRequest(changeRequestId, cc)
            withdrawn <- Future(MakerChecker.withdraw(request, u.userId, postJson.comment.getOrElse("")))
              .map(unboxFullOrFail(_, Some(cc), DynamicChangeRequestNotInitiated, 400))
          } yield JSONFactory700.createDynamicChangeRequestJsonV700(withdrawn)
        }
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(withdrawDynamicChangeRequest),
      "POST",
      "/management/dynamic-change-requests/CHANGE_REQUEST_ID/withdrawal",
      "Withdraw Dynamic Change Request",
      s"""Withdraw a Dynamic Change Request you submitted. Only the requestor can withdraw, and only while it is INITIATED. No role is required.
        |
        |${userAuthenticationMessage(true)}""".stripMargin,
      PostWithdrawDynamicChangeRequestJsonV700(Some("Superseded by a corrected version.")),
      changeRequestExample.copy(status = "WITHDRAWN", checker_comment = "Superseded by a corrected version.", actioned_at = APIUtil.DateWithMsExampleString),
      List($AuthenticatedUserIsRequired, InvalidJsonFormat, DynamicChangeRequestNotFound, DynamicChangeRequestNotInitiated, DynamicChangeRequestNotRequestor, UnknownError),
      apiTagDynamicChangeRequest :: apiTagDynamic :: Nil,
      None,
      http4sPartialFunction = Some(withdrawDynamicChangeRequest)
    )

    // ─── Deactivation: four eyes to enable, one pair to disable ───────────────
    private def deactivateArtefact(req: Request[IO], targetType: DynamicChangeRequestTargetType, targetId: String): IO[Response[IO]] =
      EndpointHelpers.withUser(req) { (u, cc) =>
        implicit val c: CallContext = cc
        val rawBody = cc.httpBody.getOrElse("")
        for {
          postJson <- NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the PostDeactivateDynamicArtefactJsonV700", 400, Some(cc)) {
            if (rawBody.trim.isEmpty) PostDeactivateDynamicArtefactJsonV700(None)
            else com.openbankproject.commons.util.JsonAliases.parse(rawBody).extractAs[PostDeactivateDynamicArtefactJsonV700]
          }
          audit <- Future(MakerChecker.deactivate(targetType, targetId, u.userId, postJson.comment.getOrElse("")))
            .map(unboxFullOrFail(_, Some(cc), s"$DynamicChangeRequestTargetNotFound $targetType $targetId", 404))
        } yield JSONFactory700.createDynamicChangeRequestJsonV700(audit)
      }

    private val deactivationDescription =
      s"""Deactivate this dynamic artefact immediately. Deactivation reduces capability, so a single holder of `CanApproveDynamicChangeRequest` may do it directly; it is audited as a Dynamic Change Request with operation DEACTIVATE and status APPROVED. Re-activation requires a Dynamic Change Request with operation ACTIVATE approved by a second user.
        |
        |An inactive artefact is never compiled or executed, regardless of whether maker/checker is enabled.
        |
        |${userAuthenticationMessage(true)}""".stripMargin

    private val deactivationExample = changeRequestExample.copy(operation = "DEACTIVATE", status = "APPROVED", target_id = "0d1c9e3c-6c2b-4c1e-9a53-2d5b2f0d7f22", request_path = "", proposed_payload = Extraction.decompose(Map("is_active" -> false)), checker_user_id = code.api.util.ExampleValue.userIdExample.value, actioned_at = APIUtil.DateWithMsExampleString)

    val deactivateDynamicResourceDoc: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "dynamic-resource-docs" / dynamicResourceDocId / "deactivation" if dynamicResourceDocId.nonEmpty =>
        deactivateArtefact(req, DYNAMIC_RESOURCE_DOC, dynamicResourceDocId)
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deactivateDynamicResourceDoc),
      "POST",
      "/management/dynamic-resource-docs/DYNAMIC_RESOURCE_DOC_ID/deactivation",
      "Deactivate Dynamic Resource Doc",
      deactivationDescription,
      PostDeactivateDynamicArtefactJsonV700(Some("Suspected data leak; disabling pending review.")),
      deactivationExample,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, DynamicChangeRequestTargetNotFound, UnknownError),
      apiTagDynamicChangeRequest :: apiTagDynamicResourceDoc :: Nil,
      Some(List(ApiRole.canApproveDynamicChangeRequest)),
      http4sPartialFunction = Some(deactivateDynamicResourceDoc)
    )

    val deactivateConnectorMethod: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "connector-methods" / connectorMethodId / "deactivation" if connectorMethodId.nonEmpty =>
        deactivateArtefact(req, CONNECTOR_METHOD, connectorMethodId)
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deactivateConnectorMethod),
      "POST",
      "/management/connector-methods/CONNECTOR_METHOD_ID/deactivation",
      "Deactivate Connector Method",
      deactivationDescription,
      PostDeactivateDynamicArtefactJsonV700(Some("Suspected data leak; disabling pending review.")),
      deactivationExample.copy(target_type = "CONNECTOR_METHOD"),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, DynamicChangeRequestTargetNotFound, UnknownError),
      apiTagDynamicChangeRequest :: apiTagConnectorMethod :: Nil,
      Some(List(ApiRole.canApproveDynamicChangeRequest)),
      http4sPartialFunction = Some(deactivateConnectorMethod)
    )

    val deactivateDynamicMessageDoc: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "dynamic-message-docs" / dynamicMessageDocId / "deactivation" if dynamicMessageDocId.nonEmpty =>
        deactivateArtefact(req, DYNAMIC_MESSAGE_DOC, dynamicMessageDocId)
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deactivateDynamicMessageDoc),
      "POST",
      "/management/dynamic-message-docs/DYNAMIC_MESSAGE_DOC_ID/deactivation",
      "Deactivate Dynamic Message Doc",
      deactivationDescription,
      PostDeactivateDynamicArtefactJsonV700(Some("Suspected data leak; disabling pending review.")),
      deactivationExample.copy(target_type = "DYNAMIC_MESSAGE_DOC"),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, DynamicChangeRequestTargetNotFound, UnknownError),
      apiTagDynamicChangeRequest :: apiTagDynamicMessageDoc :: Nil,
      Some(List(ApiRole.canApproveDynamicChangeRequest)),
      http4sPartialFunction = Some(deactivateDynamicMessageDoc)
    )

    val deactivateAbacRule: Http4sRoute = Http4sRoute {
      case req @ POST -> `prefixPath` / "management" / "abac-rules" / abacRuleId / "deactivation" if abacRuleId.nonEmpty =>
        deactivateArtefact(req, ABAC_RULE, abacRuleId)
    }
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(deactivateAbacRule),
      "POST",
      "/management/abac-rules/ABAC_RULE_ID/deactivation",
      "Deactivate ABAC Rule",
      deactivationDescription,
      PostDeactivateDynamicArtefactJsonV700(Some("Suspected data leak; disabling pending review.")),
      deactivationExample.copy(target_type = "ABAC_RULE"),
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, DynamicChangeRequestTargetNotFound, UnknownError),
      apiTagDynamicChangeRequest :: apiTagABAC :: Nil,
      Some(List(ApiRole.canApproveDynamicChangeRequest)),
      http4sPartialFunction = Some(deactivateAbacRule)
    )


    // All routes combined (without middleware - for direct use).
    //
    // Routes are sorted automatically by URL template specificity (segment count,
    // descending) derived from each ResourceDoc's requestUrl. This guarantees
    // most-specific-first ordering without manual maintenance — adding a new
    // ResourceDoc with http4sPartialFunction places it correctly at startup.
    //
    // Two routes with equal segment count keep declaration order (stable sort).
    // If two equal-length routes could ever conflict, add an explicit tiebreaker
    // by giving the higher-priority route more segments (e.g. use a literal
    // segment instead of a variable).
    //
    // REQUIREMENT: each `val endpoint` must be declared BEFORE its `resourceDocs +=`
    // so that `Some(endpoint)` captures the initialized route, not null.
    // ─── getConsumerRateLimits ─────────────────────────────────────────────
    // Every per-consumer rate limit row on the instance, so an operator can see what overrides the
    // consumer limiter's defaults without opening each consumer. Per-consumer reads stay in v5.1.0 / v6.0.0.
    lazy val getConsumerRateLimits: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "rate-limits" =>
        EndpointHelpers.withUser(req) { (_, _) =>
          for {
            rows <- code.ratelimiting.RateLimitingDI.rateLimiting.vend.getAll()
            consumerIds = rows.map(_.consumerId).distinct
            consumers <- Future.traverse(consumerIds)(id =>
              code.consumer.Consumers.consumers.vend.getConsumerByConsumerIdFuture(id).map(box => id -> box.map(_.name).openOr(""))
            )
            names = consumers.toMap
            now = new java.util.Date()
          } yield JSONFactory700.ConsumerRateLimitsJsonV700(
            rows.sortBy(r => (names.getOrElse(r.consumerId, ""), r.consumerId, r.fromDate.getTime))
              .map(r => JSONFactory700.createConsumerRateLimitJsonV700(r, names.getOrElse(r.consumerId, ""), now))
          )
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getConsumerRateLimits),
      "GET",
      "/management/rate-limits",
      "Get Rate Limits for all Consumers",
      s"""Returns every per-consumer rate limit row on this instance, across all Consumers, sorted by Consumer name.
         |
         |These rows are what override the consumer limiter's defaults (see Get Rate Limiter Config, whose `consumer_default` row applies
         |to a Consumer with no rows of its own). `is_active` is whether `from_date`..`to_date` covers now. `api_version`, `api_name`
         |and `bank_id` narrow a row to one endpoint or bank; all absent means the row applies to every call the Consumer makes.
         |-1 means unlimited and 0 blocks every call.
         |
         |For one Consumer's rows use Get Rate Limits for a Consumer (v5.1.0); to change them use the v6.0.0 endpoints.
         |
         |${userAuthenticationMessage(true)}
         |""".stripMargin,
      EmptyBody,
      JSONFactory700.consumerRateLimitsJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      List(apiTagRateLimits, apiTagConsumer, apiTagApi),
      Some(List(ApiRole.canReadCallLimits)),
      http4sPartialFunction = Some(getConsumerRateLimits)
    )

    // ─── getRateLimiterConfig ──────────────────────────────────────────────
    lazy val getRateLimiterConfig: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "management" / "rate-limiter-config" =>
        EndpointHelpers.withUser(req) { (_, _) =>
          Future(JSONFactory700.createRateLimitersJsonV700())
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getRateLimiterConfig),
      "GET",
      "/management/rate-limiter-config",
      "Get Rate Limiter Config",
      s"""Returns the live configuration of the three rate limiters on this instance, in the order they are checked:
         |
         |1. **self_service** runs before routing and authentication, keyed by client IP address, on the endpoints anyone can call before the bank has granted them anything, and on the public documentation. A trip answers 429 `OBP-10060`. Each of its `limits` rows is a scope, with the endpoints it `covers` and its own `mode`: a scope can stay in shadow mode while the limiter's `mode` is enforce (the `documentation` scope does, unless its own mode is set).
         |2. **authentication** runs inside the credential check, keyed by IP address and account. A trip answers 429 `OBP-10061`.
         |3. **consumer** runs after authentication, keyed by Consumer, or by IP address for anonymous calls. A trip answers 429 `OBP-10018`.
         |
         |`mode` is `shadow` (trips are logged and reported in the `X-Rate-Limit-Warning` header, the request is allowed) or `enforce` (429).
         |In `limits`, -1 means unlimited and 0 blocks every call; windows a limiter does not have are absent. The consumer limiter's
         |`consumer_default` row is what applies to a Consumer with no rate limit rows of its own.
         |
         |See the Rate Limiting glossary entry.
         |
         |${userAuthenticationMessage(true)}
         |""".stripMargin,
      EmptyBody,
      JSONFactory700.rateLimitersJsonV700Example,
      List($AuthenticatedUserIsRequired, UserHasMissingRoles, UnknownError),
      List(apiTagRateLimits, apiTagSystem, apiTagApi),
      Some(List(canGetConfig)),
      http4sPartialFunction = Some(getRateLimiterConfig)
    )

    // ─── getMyCustomersAtBank / getMyCustomers (v7 — agent aware) ────────────
    //
    // The v5.0.0 pair reads by the caller's own id. For a consent user that is the agent identity,
    // which owns nothing, so it reads back nothing it created -- the "dropping stones into a well"
    // problem. These read for the on-behalf-of User instead, behind an explicit Consent grant.
    //
    // Visibility is by resource TYPE and all-or-nothing within the Bank the Consent names, never by
    // provenance ("the rows this agent created"): a partial view the agent cannot explain to itself
    // is worse than none, and provenance filtering would need a per-table consent column the
    // delegation model rejects. ON_BEHALF_OF_USER_ID_PLAN.md, Decision 11.
    //
    // Older versions are unchanged and fail closed (the agent owns nothing, so it sees nothing), which
    // is why this may be version-scoped at all: the split is only ever safe in the direction where the
    // old endpoint shows less. The version is not a security boundary -- a consent user may call v5.

    /** 403 unless the caller is the granting User itself, or its Consent names this Bank's linked Customers. */
    private def requireLinkedCustomersGrant(bankId: String, cc: CallContext): Future[net.liftweb.common.Box[Unit]] =
      if (!cc.user.exists(_.isConsentUser)) Future.successful(Full(()))
      else code.util.Helper.booleanToFuture(
        s"$ConsentMyResourcesMissing linked_customers entry needed: bank_id '$bankId', action '${code.api.util.ConsentMyResources.actionRead}'",
        403, cc = Some(cc)) {
        cc.consentMyResources.exists(_.coversLinkedCustomers(bankId, code.api.util.ConsentMyResources.actionRead))
      }

    /** The User whose links are read: the caller, or the User its Consent acts for. Same rule as the provider. */
    private def linkedCustomerOwnerId(userId: String): String =
      code.users.Users.users.vend
        .attributedUserId(userId, code.users.UserReference.UserCustomerLink_UserId).openOr(userId)

    val getMyCustomersAtBank: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "banks" / _ / "my" / "customers" =>
        EndpointHelpers.withUserAndBank(req) { (user, bank, cc) =>
          for {
            _ <- requireLinkedCustomersGrant(bank.bankId.value, cc)
            (customers, _) <- BankConnector.connector.vend
              .getCustomersByUserId(linkedCustomerOwnerId(user.userId), Some(cc))
              .map(connectorEmptyResponse(_, Some(cc)))
          } yield code.api.v2_1_0.JSONFactory210.createCustomersJson(customers.filter(_.bankId == bank.bankId.value))
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getMyCustomersAtBank),
      "GET",
      "/banks/BANK_ID/my/customers",
      "Get My Customers at Bank",
      s"""Returns the Customers at the Bank linked to the User this call is made for.
         |
         |Called by that User, this is their own linked Customers.
         |
         |Called by a consent user (an agent identity minted by a Consent), it is the linked Customers of the
         |User the Consent acts for -- all of them at this Bank, exactly as that User sees them -- and only when
         |the Consent's `my_resources.linked_customers` names this `bank_id` with the `read` action. Otherwise
         |the answer is 403 naming the entry that is missing. A Consent never grants a partial view: an agent
         |either sees this Bank's linked Customers or it sees none.
         |
         |$${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      customerJSONs,
      List($AuthenticatedUserIsRequired, $BankNotFound, ConsentMyResourcesMissing, UserCustomerLinksNotFoundForUser, UnknownError),
      List(apiTagCustomer, apiTagUser),
      None,
      http4sPartialFunction = Some(getMyCustomersAtBank)
    )

    val getMyCustomers: Http4sRoute = Http4sRoute {
      case req @ GET -> `prefixPath` / "my" / "customers" =>
        EndpointHelpers.withUser(req) { (user, cc) =>
          val callerIsConsentUser = user.isConsentUser
          val grantedBankIds =
            cc.consentMyResources.map(_.linkedCustomerBankIds(code.api.util.ConsentMyResources.actionRead)).getOrElse(Nil)
          for {
            _ <- if (!callerIsConsentUser) Future.successful(Full(()))
                 else code.util.Helper.booleanToFuture(
                   s"$ConsentMyResourcesMissing linked_customers entry needed with action '${code.api.util.ConsentMyResources.actionRead}'",
                   403, cc = Some(cc)) { grantedBankIds.nonEmpty }
            (customers, _) <- BankConnector.connector.vend
              .getCustomersByUserId(linkedCustomerOwnerId(user.userId), Some(cc))
              .map(connectorEmptyResponse(_, Some(cc)))
            visible = if (callerIsConsentUser) customers.filter(c => grantedBankIds.contains(c.bankId)) else customers
          } yield code.api.v2_1_0.JSONFactory210.createCustomersJson(visible)
        }
    }

    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      nameOf(getMyCustomers),
      "GET",
      "/my/customers",
      "Get My Customers",
      s"""Returns the Customers linked to the User this call is made for, at every Bank.
         |
         |Called by that User, this is all of their own linked Customers.
         |
         |Called by a consent user (an agent identity minted by a Consent), it is the linked Customers of the
         |User the Consent acts for, at the Banks the Consent's `my_resources.linked_customers` names with the
         |`read` action. A Consent that names no Bank gets 403 rather than an empty list, so an agent is never
         |left unable to tell "you may not see this" from "there is nothing here".
         |
         |$${userAuthenticationMessage(true)}""".stripMargin,
      EmptyBody,
      customerJSONs,
      List($AuthenticatedUserIsRequired, ConsentMyResourcesMissing, UserCustomerLinksNotFoundForUser, UnknownError),
      List(apiTagCustomer, apiTagUser),
      None,
      http4sPartialFunction = Some(getMyCustomers)
    )

    // Dynamic Entity definitions, one set of URLs for every space (SYS included). Declared in their own
    // object to keep this initialiser under the JVM's 64KB method limit.
    resourceDocs ++= Http4s700DynamicEntityDefinitions.resourceDocs

    // Telemetry, for people; Prometheus reads the separate Telemetry port instead.
    resourceDocs ++= Http4s700Telemetry.resourceDocs

    // What has been granted across all Users and Consumers: every Scope, and the Role names anyone holds.
    resourceDocs ++= Http4s700Grants.resourceDocs

    // One Role as the caller holds it, for services that guard their own data with OBP Roles.
    resourceDocs ++= Http4s700MyRoles.resourceDocs

    // Gatey, the OBP AI Gateway: what a caller may do through it, and the limits Gatey holds it to.
    resourceDocs ++= Http4s700Gatey.resourceDocs

    // IP penalties: an operator's temporary per-minute limit on one address.
    resourceDocs ++= Http4s700IpPenalties.resourceDocs

    // Platform Apps: the Consumers this installation runs as part of its own deployment, and the Scopes they need.
    resourceDocs ++= Http4s700PlatformApps.resourceDocs

    // Consumer grant types: how people and the application itself may call through a Consumer.
    resourceDocs ++= Http4s700ConsumerGrantTypes.resourceDocs

    // Domain APIs: a space's Dynamic Entities and Dynamic Resource Docs published under a base path of its own.
    resourceDocs ++= Http4s700DomainApis.resourceDocs

    // Dynamic Entity webhooks: URLs OBP sends a request to when records of a Dynamic Entity change.
    resourceDocs ++= Http4s700DynamicEntityWebhooks.resourceDocs

    // Dynamic Entity audit chains: tamper-evident records of every change to the records of a Dynamic Entity.
    resourceDocs ++= Http4s700DynamicEntityAuditChains.resourceDocs

    // Groups: bring the members of a Group in line with its current Roles.
    resourceDocs ++= Http4s700Groups.resourceDocs

    // Group Membership Requests: a user asks to join a Group, and someone who may add users to it answers.
    resourceDocs ++= Http4s700GroupMembershipRequests.resourceDocs

    // Where traffic is coming from: the busiest Consumers, addresses, and callers and endpoints.
    resourceDocs ++= Http4s700TrafficSources.resourceDocs

    // Anonymised usage statistics for policy work: calls and consents by participant type, use case and month.
    resourceDocs ++= Http4s700PolicyStatistics.resourceDocs

    // Sign-ins and Users counted by day, for a dashboard or a report.
    resourceDocs ++= Http4s700UserCounts.resourceDocs

    // Deployment Checks: is this instance, and what sits in front of it, set up correctly.
    resourceDocs ++= Http4s700DeploymentChecks.resourceDocs

    // The asset registry: the currencies, metals, accounting units, crypto assets and bank-issued assets amounts are held in.
    resourceDocs ++= Http4s700Assets.resourceDocs

    // Files: documents and photographs stored in a space and attached to records, and the public ones served without login.
    resourceDocs ++= Http4s700Files.resourceDocs

    // Send Email to Customer: a bank, or an application for it, tells one of its Customers about something.
    resourceDocs ++= Http4s700CustomerEmails.resourceDocs

    // Tenants: the customers of the operator of this instance.
    resourceDocs ++= Http4s700Tenants.resourceDocs

    // Organisations: a company or team that owns Consumers, and the /my/consumers endpoints its members and a
    // Consumer's creator use.
    resourceDocs ++= Http4s700Organisations.resourceDocs

    // What an OIDC provider reads from OBP-API to finish signing a User in for a Consumer.
    resourceDocs ++= Http4s700OpenIdConnect.resourceDocs

    // Data retention: retention policies, runs and their approval, the disposal register, legal holds and the archive.
    resourceDocs ++= Http4s700Retention.resourceDocs

    // Consumer account access: a view of an account granted to a Consumer, for an application acting as itself.
    resourceDocs ++= Http4s700ConsumerAccountAccess.resourceDocs

    // Customers at a bank, each with its Customer Attributes, filtered by Customer Attributes.
    resourceDocs ++= Http4s700Customers.resourceDocs

    // The caller's own accounts whose account routing matches a pattern.
    resourceDocs ++= Http4s700MyAccounts.resourceDocs

    // The PSU choosing the accounts of a bank-offered Berlin Group consent before authorising it.
    resourceDocs ++= Http4s700MyConsents.resourceDocs

    // Bank staff listing, reading and revoking consents by their consent reference id, never their consent id.
    resourceDocs ++= Http4s700ManagementConsents.resourceDocs

    // Everything OBP-API holds about the calling User, for a data subject access request.
    resourceDocs ++= Http4s700MyPersonalData.resourceDocs

    // Onward routes: the banks on other OBP instances that can be reached through a member of this one.
    resourceDocs ++= Http4s700OnwardRoutes.resourceDocs

    // The routing policy of a sending bank: the hubs its payments may go through, and where they must not go.
    resourceDocs ++= Http4s700RoutingPolicy.resourceDocs

    // The order in which the routes are tried. ResourceDocMiddleware selects the doc of the first
    // route that serves a request, so it is given this same list: the doc that validates a request
    // is the doc of the route that runs it.
    val orderedResourceDocs: ArrayBuffer[ResourceDoc] =
      resourceDocs.sortBy(rd => -rd.requestUrl.split("/").count(_.nonEmpty))

    val allRoutes: HttpRoutes[IO] = {
      val sorted = orderedResourceDocs
        .flatMap(_.http4sPartialFunction)
        .map(_.routes)
      sorted.foldLeft(HttpRoutes.empty[IO]) { (acc, route) =>
        HttpRoutes[IO](req => acc.run(req).orElse(route.run(req)))
      }
    }

    // Routes wrapped with ResourceDocMiddleware for automatic validation.
    // IdempotencyMiddleware is nested inside so that auth/CallContext is populated
    // before the idempotency scope key is computed; on a cache hit the inner
    // routes (and any DB transaction) are skipped.
    val allRoutesWithMiddleware: HttpRoutes[IO] =
      ResourceDocMiddleware.apply(orderedResourceDocs, routes => IdempotencyMiddleware(routes))
  }

  // ─── path-rewriting bridge: /obp/v7.0.0/… → /obp/v6.0.0/… ─────────────
  // Catches v7.0.0 paths that NO v7 route serves and forwards them to
  // Http4s600 (which has all 243 v6.0.0 endpoints). Paths that a v7 route DOES
  // serve are intentionally excluded: if the middleware returned
  // OptionT.none for such a path (e.g. api_disabled_endpoints), the bridge must
  // not silently re-serve them from v6. "Served by a v7 route" is asked of the
  // routes themselves, through the same ordered docs the middleware selects from.
  private lazy val v7RouteIndex: ResourceDocMatcher.RouteIndex =
    ResourceDocMatcher.buildRouteIndex(Implementations7_0_0.orderedResourceDocs)

  // The older endpoints v7.0.0 does not serve (excludeEndpoints), each under its own version.
  private lazy val excludedDocs: List[ResourceDoc] = {
    val names = excludeEndpoints.toSet
    code.api.util.http4s.Http4sResourceDocAggregation.v600.filter(doc => names.contains(doc.partialFunctionName)).toList
  }
  private lazy val excludedRouteIndex: ResourceDocMatcher.RouteIndex = ResourceDocMatcher.buildRouteIndex(excludedDocs)
  private lazy val excludedVersions: List[String] = excludedDocs.map(_.implementedInApiVersion.apiShortVersion).distinct

  // True when the request, sent to an excluded endpoint's own version, would be served by that endpoint
  private def isExcluded(req: Request[IO], rawPath: String): Boolean =
    excludedVersions.exists { version =>
      val there = rawPath.replaceFirst("/obp/v7\\.0\\.0/", s"/obp/$version/")
      ResourceDocMatcher.selectByRoute(req.withUri(req.uri.withPath(Uri.Path.unsafeFromString(there))), excludedRouteIndex).nonEmpty
    }

  private val v700ToV600Bridge: HttpRoutes[IO] = Kleisli[HttpF, Request[IO], Response[IO]] { req =>
    val rawPath = req.uri.path.renderString
    if (rawPath.startsWith("/obp/v7.0.0/") &&
        ResourceDocMatcher.selectByRoute(req, v7RouteIndex).isEmpty && !isExcluded(req, rawPath)) {
      val rewritten = rawPath.replaceFirst("/obp/v7\\.0\\.0/", "/obp/v6.0.0/")
      val newUri = req.uri.withPath(Uri.Path.unsafeFromString(rewritten))
      code.api.v6_0_0.Http4s600.wrappedRoutesV600Services.run(req.withUri(newUri))
        .map(_.putHeaders(Header.Raw(CIString("X-OBP-Version-Served"), "v6.0.0")))
    } else {
      OptionT.none[IO, Response[IO]]
    }
  }

  lazy val wrappedRoutesV700Services: HttpRoutes[IO] =
    Kleisli[HttpF, Request[IO], Response[IO]] { req =>
      Implementations7_0_0.allRoutesWithMiddleware.run(req)
        // Dynamic Entity records at /banks/BANK_ID/dynamic-entities/...: the entity set changes at
        // runtime, so these have no static ResourceDoc and must be tried before the bridge claims the path.
        .orElse(code.api.dynamic.entity.Http4sDynamicEntity.wrappedRoutesDynamicEntityV700.run(req))
        .orElse(v700ToV600Bridge.run(req))
    }
}

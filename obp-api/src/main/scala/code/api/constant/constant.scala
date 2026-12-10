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

package code.api

import code.api.util.{APIUtil, ErrorMessages}
import code.api.cache.Redis
import code.util.Helper.MdcLoggable
import code.api.v1_2_1.BankRoutingJsonV121
import com.openbankproject.commons.model.AccountRoutingJsonV121
import com.openbankproject.commons.util.ApiStandards
import net.liftweb.common.Box
import net.liftweb.util.Props


// Note: Import this with: import code.api.Constant._
object Constant extends MdcLoggable {
  logger.info("Instantiating Constants")

  final val directLoginHeaderName = "DirectLogin"

  // createdByProcess of entitlement rows the consent engine copies onto a consent user —
  // the per-consent principal a Consent-JWT authenticates as (its ResourceUser row carries
  // CreatedByConsentId). Only rows tagged with this value may target a consent user:
  // addEntitlement redirects any other grant to the consent's granting human, so durable
  // roles (e.g. bank-creator grants) can never strand on a principal that dies with its
  // consent. Also the marker for cleaning these rows up when the consent is revoked.
  final val consent_user = "consent_user"

  // createdByProcess of entitlement rows granted through group membership (the Groups
  // feature). The value predates this constant: the Groups feature originally wrote it to
  // its own `process` column, a duplicate of createdByProcess since retired — provenance
  // now lives in createdByProcess like every other granting mechanism, and group rows are
  // identified by their group_id.
  final val group_membership = "GROUP_MEMBERSHIP"

  /**
   * This is the value the bank id column holds for a Dynamic Entity record that belongs to no bank.
   *
   * A Dynamic Entity record is either scoped to one bank, which the Dynamic Entity feature calls a
   * space, or it is system level and belongs to the instance as a whole. The system level case used
   * to be written as a SQL NULL. That could not stay, because the uniqueness of a record's id has to
   * be enforced per space rather than across the whole instance: two spaces may each legitimately
   * hold a record whose natural key is the country code DE, and before this change the second one
   * was refused. Postgres treats NULLs as distinct inside a unique index, so a composite unique
   * index over the bank id would have stopped enforcing anything at all for the system level rows --
   * the very rows every existing instance is full of. Writing a real value instead removes that
   * exception, and the index in DynamicData.dbIndexes can then say plainly what it means.
   *
   * The value is three characters long, and every endpoint that accepts a caller supplied bank id
   * requires at least four (APIUtil.checkShortString plus a per endpoint minimum length check), so
   * no caller can create a bank that collides with it. DynamicEntitySystemLevelBankIdTest holds that
   * property down, because the minimum length check is written out separately in each endpoint
   * rather than shared, and so is the part of the rule most likely to drift.
   *
   * This value is an internal storage detail and is never published. DynamicData.bankId filters it
   * back out, so every reader still sees None for a system level record exactly as before.
   */
  final val DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID = "SYS"

  object Pagination {
    final val offset = 0
    final val limit = 50
  }

  final val shortEndpointTimeoutInMillis = APIUtil.getPropsAsLongValue(nameOfProperty = "short_endpoint_timeout", 1L * 1000L)
  final val mediumEndpointTimeoutInMillis = APIUtil.getPropsAsLongValue(nameOfProperty = "medium_endpoint_timeout", 7L * 1000L)
  final val longEndpointTimeoutInMillis = APIUtil.getPropsAsLongValue(nameOfProperty = "long_endpoint_timeout", 55L * 1000L)

  final val h2DatabaseDefaultUrlValue = "jdbc:h2:mem:OBPTest_H2_v2.1.214;NON_KEYWORDS=VALUE;DB_CLOSE_DELAY=10"

  final val HostName = APIUtil.getPropsValue("hostname").openOrThrowException(ErrorMessages.HostnameNotSpecified)
  final val CONNECTOR = APIUtil.getPropsValue("connector")
  final val openidConnectEnabled = APIUtil.getPropsAsBoolValue("openid_connect.enabled", false)

  final val bgRemoveSignOfAmounts = APIUtil.getPropsAsBoolValue("BG_remove_sign_of_amounts", false)

  final val ApiInstanceId = {
    val apiInstanceIdFromProps = APIUtil.getPropsValue("api_instance_id")
    if(apiInstanceIdFromProps.isDefined){
      if(apiInstanceIdFromProps.head.endsWith("final")){
        apiInstanceIdFromProps.head
      }else{
        s"${apiInstanceIdFromProps.head}_${APIUtil.generateUUID()}"
      }
    }else{
      APIUtil.generateUUID()
    }
  }

  /**
   * Get the global cache namespace prefix for Redis keys.
   * This prefix ensures that cache keys from different OBP instances and environments don't conflict.
   *
   * The prefix format is: {instance_id}_{environment}_
   * Examples:
   *   - "mybank_prod_"
   *   - "mybank_test_"
   *   - "mybank_dev_"
   *   - "abc123_staging_"
   *
   * @return A string prefix to be prepended to all Redis cache keys
   */
  def getGlobalCacheNamespacePrefix: String = {
    val instanceId = APIUtil.getPropsValue("api_instance_id").getOrElse("obp")
    val environment = Props.mode match {
      case Props.RunModes.Production => "prod"
      case Props.RunModes.Staging => "staging"
      case Props.RunModes.Development => "dev"
      case Props.RunModes.Test => "test"
      case _ => "unknown"
    }
    s"${instanceId}_${environment}_"
  }

  /**
   * Get the current version counter for a cache namespace.
   * This allows for easy cache invalidation by incrementing the counter.
   *
   * The counter is stored in Redis with a key like: "mybank_prod_cache_version_rd_localised"
   * If the counter doesn't exist, it defaults to 1.
   *
   * @param namespaceId The cache namespace identifier (e.g., "rd_localised", "rd_dynamic", "connector")
   * @return The current version counter for that namespace
   */
  def getCacheNamespaceVersion(namespaceId: String): Long = {
    val versionKey = s"${getGlobalCacheNamespacePrefix}cache_version_${namespaceId}"
    try {
      Redis.use(JedisMethod.GET, versionKey, None, None)
        .map(_.toLong)
        .getOrElse {
          // Initialize counter to 1 if it doesn't exist
          Redis.use(JedisMethod.SET, versionKey, None, Some("1"))
          1L
        }
    } catch {
      case _: Throwable =>
        // If Redis is unavailable, return 1 as default
        1L
    }
  }

  /** How long [[recentCacheNamespaceVersion]] trusts its copy of a namespace version before re-reading Redis. */
  final val RecentNamespaceVersionMillis = 1000L

  private val recentNamespaceVersions = new java.util.concurrent.ConcurrentHashMap[String, (Long, Long)]()

  /**
   * The version of a cache namespace, re-read from Redis at most once every
   * [[RecentNamespaceVersionMillis]]. For caches held in each instance's memory (message docs,
   * JSON Schemas, the Glossary), which put the version in their own keys so that bumping the
   * namespace reaches them too, without a Redis read on every request. After a bump, the instance
   * that made it sees the new version at once and the others within a second.
   */
  def recentCacheNamespaceVersion(namespaceId: String): Long = {
    val now = System.currentTimeMillis()
    Option(recentNamespaceVersions.get(namespaceId)) match {
      case Some((version, readAt)) if now - readAt < RecentNamespaceVersionMillis => version
      case _ =>
        val version = getCacheNamespaceVersion(namespaceId)
        recentNamespaceVersions.put(namespaceId, (version, now))
        version
    }
  }

  /** Forget the local copies of namespace versions, so the next read goes to Redis (tests). */
  def forgetRecentCacheNamespaceVersions(): Unit = recentNamespaceVersions.clear()

  /**
   * Increment the version counter for a cache namespace.
   * This effectively invalidates all cached keys in that namespace by making them unreachable.
   *
   * Usage example:
   *   Before: mybank_prod_rd_localised_1_en_US_v4.0.0
   *   After incrementing: mybank_prod_rd_localised_2_en_US_v4.0.0
   *   (old keys with "_1_" are now orphaned and will be ignored)
   *
   * @param namespaceId The cache namespace identifier (e.g., "rd_localised", "rd_dynamic")
   * @return The new version number, or None if increment failed
   */
  def incrementCacheNamespaceVersion(namespaceId: String): Option[Long] = {
    val versionKey = s"${getGlobalCacheNamespacePrefix}cache_version_${namespaceId}"
    try {
      val newVersion = Redis.use(JedisMethod.INCR, versionKey, None, None)
        .map(_.toLong)
      logger.info(s"Cache namespace version incremented: ${namespaceId} -> ${newVersion.getOrElse("unknown")}")
      // This instance sees the new version at once; the others within RecentNamespaceVersionMillis.
      newVersion.foreach(v => recentNamespaceVersions.put(namespaceId, (v, System.currentTimeMillis())))
      newVersion
    } catch {
      case e: Throwable =>
        logger.error(s"Failed to increment cache namespace version for ${namespaceId}: ${e.getMessage}")
        None
    }
  }

  /**
   * Build a versioned cache prefix with the namespace counter included.
   * Format: {instance}_{env}_{prefix}_{version}_
   *
   * @param basePrefix The base prefix name (e.g., "rd_localised", "rd_dynamic")
   * @return Versioned prefix string (e.g., "mybank_prod_rd_localised_1_")
   */
  def getVersionedCachePrefix(basePrefix: String): String = {
    val version = getCacheNamespaceVersion(basePrefix)
    s"${getGlobalCacheNamespacePrefix}${basePrefix}_${version}_"
  }

  final val localIdentityProvider = APIUtil.getPropsValue("local_identity_provider", HostName)

  final val mailUsersUserinfoSenderAddress = APIUtil.getPropsValue("mail.users.userinfo.sender.address", "noreply@example.com")

  def oauth2JwkSetUrl: Box[String] = APIUtil.getPropsValue(nameOfProperty = "oauth2.jwk_set.url")

  final val consumerDefaultLogoUrl = APIUtil.getPropsValue("consumer_default_logo_url")

  // This is the part before the version. Do not change this default!
  final val ApiPathZero = APIUtil.getPropsValue("apiPathZero", ApiStandards.obp.toString)

  final val CUSTOM_PUBLIC_VIEW_ID = "_public"
  final val SYSTEM_OWNER_VIEW_ID = "owner" // From this commit new owner views are system views
  final val SYSTEM_AUDITOR_VIEW_ID = "auditor"
  final val SYSTEM_ACCOUNTANT_VIEW_ID = "accountant"
  final val SYSTEM_FIREHOSE_VIEW_ID = "firehose"
  final val SYSTEM_STANDARD_VIEW_ID = "standard"
  final val SYSTEM_STAGE_ONE_VIEW_ID = "StageOne"
  final val SYSTEM_MANAGE_CUSTOM_VIEWS_VIEW_ID = "ManageCustomViews"
  // UK Open Banking
  final val SYSTEM_READ_ACCOUNTS_BASIC_VIEW_ID = "ReadAccountsBasic"
  final val SYSTEM_READ_ACCOUNTS_DETAIL_VIEW_ID = "ReadAccountsDetail"
  final val SYSTEM_READ_BALANCES_VIEW_ID = "ReadBalances"
  final val SYSTEM_READ_TRANSACTIONS_BASIC_VIEW_ID = "ReadTransactionsBasic"
  final val SYSTEM_READ_TRANSACTIONS_DEBITS_VIEW_ID = "ReadTransactionsDebits"
  final val SYSTEM_READ_TRANSACTIONS_CREDITS_VIEW_ID = "ReadTransactionsCredits"
  final val SYSTEM_READ_TRANSACTIONS_DETAIL_VIEW_ID = "ReadTransactionsDetail"
  // Berlin Group
  final val SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID = "ReadAccountsBerlinGroup"
  final val SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID = "ReadBalancesBerlinGroup"
  final val SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID = "ReadTransactionsBerlinGroup"
  final val SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID = "InitiatePaymentsBerlinGroup"

  // A VRP mandate gets its own private custom view, named after the mandate. The prefix is how the
  // consent conversion recognises a VRP consent, and how revocation finds the artefacts to release,
  // so both ends read it from here rather than repeating the literal.
  final val VRP_VIEW_ID_PREFIX = "_vrp-"

  //This is used for the canRevokeAccessToViews_ and canGrantAccessToViews_ fields of SYSTEM_OWNER_VIEW_ID or SYSTEM_STANDARD_VIEW_ID.
  final val DEFAULT_CAN_GRANT_AND_REVOKE_ACCESS_TO_VIEWS =
    SYSTEM_OWNER_VIEW_ID::
    SYSTEM_AUDITOR_VIEW_ID::
    SYSTEM_ACCOUNTANT_VIEW_ID::
    SYSTEM_FIREHOSE_VIEW_ID::
    SYSTEM_STANDARD_VIEW_ID::
    SYSTEM_STAGE_ONE_VIEW_ID::
    SYSTEM_MANAGE_CUSTOM_VIEWS_VIEW_ID::
    SYSTEM_READ_ACCOUNTS_BASIC_VIEW_ID::
    SYSTEM_READ_ACCOUNTS_DETAIL_VIEW_ID::
    SYSTEM_READ_BALANCES_VIEW_ID::
    SYSTEM_READ_TRANSACTIONS_BASIC_VIEW_ID::
    SYSTEM_READ_TRANSACTIONS_DEBITS_VIEW_ID::
    SYSTEM_READ_TRANSACTIONS_CREDITS_VIEW_ID::
    SYSTEM_READ_TRANSACTIONS_DETAIL_VIEW_ID::
    SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID::
    SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID::
    SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID ::
      SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID :: Nil

  //We allow CBS side to generate views by getBankAccountsForUser.viewsToGenerate filed.
  // viewsToGenerate can be any views, and OBP will check the following list, to make sure only allowed views are generated
  // If some views are not allowed, obp just log it, do not throw exceptions.
  final val VIEWS_GENERATED_FROM_CBS_WHITE_LIST =
    SYSTEM_OWNER_VIEW_ID::
    SYSTEM_ACCOUNTANT_VIEW_ID::
    SYSTEM_AUDITOR_VIEW_ID::
    SYSTEM_STAGE_ONE_VIEW_ID::
    SYSTEM_STANDARD_VIEW_ID::
    SYSTEM_MANAGE_CUSTOM_VIEWS_VIEW_ID::
    SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_ID::
    SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_ID::
    SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_ID ::
      SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID :: Nil

  // OBP-family routing schemes.
  //
  // These schemes are *implicit self-identifiers*: the routing address by
  // definition equals the entity's primary key (bank_id or account_id).
  // They are never persisted as explicit BankAccountRouting / bank routing
  // rows; the connector resolves them virtually against the entity's primary
  // key, and v7 responses prepend the canonical entry.
  //
  // "OBP" alone is overloaded — it is accepted in BOTH bank- and account-
  // routing contexts and resolved according to the lookup target.
  final val OBP_ACCOUNT_ROUTING_SCHEMES: Set[String] = Set("OBP", "OBP_ACCOUNT_ID")
  final val OBP_BANK_ROUTING_SCHEMES: Set[String]    = Set("OBP", "OBP_BANK_ID")

  def isImplicitOBPAccountScheme(scheme: String): Boolean =
    scheme != null && OBP_ACCOUNT_ROUTING_SCHEMES.exists(_.equalsIgnoreCase(scheme))

  def isImplicitOBPBankScheme(scheme: String): Boolean =
    scheme != null && OBP_BANK_ROUTING_SCHEMES.exists(_.equalsIgnoreCase(scheme))

  // Prepend the canonical implicit OBP self-routing { scheme: "OBP", address: accountId }
  // to a list of stored account routings, dropping any OBP-family entry from the stored
  // list so the response always carries exactly one canonical OBP routing.
  def accountRoutingsWithImplicitOBP(
    accountId: String,
    stored: List[AccountRoutingJsonV121]
  ): List[AccountRoutingJsonV121] = {
    val nonObp = stored.filterNot(r => isImplicitOBPAccountScheme(r.scheme))
    AccountRoutingJsonV121("OBP", accountId) :: nonObp
  }

  // Bank-level counterpart of accountRoutingsWithImplicitOBP — prepends
  // { scheme: "OBP", address: bankId } and drops any stored OBP-family entry.
  def bankRoutingsWithImplicitOBP(
    bankId: String,
    stored: List[BankRoutingJsonV121]
  ): List[BankRoutingJsonV121] = {
    val nonObp = stored.filterNot(r => isImplicitOBPBankScheme(r.scheme))
    BankRoutingJsonV121("OBP", bankId) :: nonObp
  }

  //These are the default incoming and outgoing account ids. we will create both during the boot.scala.
  final val INCOMING_SETTLEMENT_ACCOUNT_ID = "OBP-INCOMING-SETTLEMENT-ACCOUNT"
  final val OUTGOING_SETTLEMENT_ACCOUNT_ID = "OBP-OUTGOING-SETTLEMENT-ACCOUNT"
  final val ALL_CONSUMERS = "ALL_CONSUMERS"

  final val PARAM_LOCALE = "locale"
  final val PARAM_TIMESTAMP = "_timestamp_"

  // Cache Namespace IDs - Single source of truth for all namespace identifiers
  final val CALL_COUNTER_NAMESPACE = "call_counter"
  final val RL_ACTIVE_NAMESPACE = "rl_active"
  final val RD_LOCALISED_NAMESPACE = "rd_localised"
  final val RD_DYNAMIC_NAMESPACE = "rd_dynamic"
  final val RD_STATIC_NAMESPACE = "rd_static"
  final val RD_ALL_NAMESPACE = "rd_all"
  final val SWAGGER_STATIC_NAMESPACE = "swagger_static"
  final val CONNECTOR_NAMESPACE = "connector"
  final val METRICS_STABLE_NAMESPACE = "metrics_stable"
  final val METRICS_RECENT_NAMESPACE = "metrics_recent"
  final val ABAC_RULE_NAMESPACE = "abac_rule"
  final val CONNECTOR_OUTBOUND_NAMESPACE = "connector_outbound"
  final val CONNECTOR_INBOUND_NAMESPACE = "connector_inbound"
  final val FINANCIAL_PRODUCTS_NAMESPACE = "financial_products"
  final val API_PRODUCTS_NAMESPACE = "api_products"
  // The rendered message docs of each connector (GET /message-docs/CONNECTOR) and each connector's
  // JSON Schema (GET /message-docs/CONNECTOR/json-schema), in Redis and in each instance's memory.
  final val MESSAGE_DOCS_NAMESPACE = "message_docs"
  // The Glossary as each instance holds it in memory. Bumping it reloads the Glossary at once and
  // rebuilds every cached resource-docs document, because their keys carry the Glossary version.
  final val GLOSSARY_NAMESPACE = "glossary"
  // Dynamic entity definitions: the definition lists memoized in Redis and the definitions map each
  // instance builds from them. A definition change bumps it once committed, so every instance reads
  // the definitions again.
  final val DYNAMIC_ENTITY_NAMESPACE = "dynamic_entity"

  // List of all versioned cache namespaces
  final val ALL_CACHE_NAMESPACES = List(
    CALL_COUNTER_NAMESPACE,
    RL_ACTIVE_NAMESPACE,
    RD_LOCALISED_NAMESPACE,
    RD_DYNAMIC_NAMESPACE,
    RD_STATIC_NAMESPACE,
    RD_ALL_NAMESPACE,
    SWAGGER_STATIC_NAMESPACE,
    CONNECTOR_NAMESPACE,
    METRICS_STABLE_NAMESPACE,
    METRICS_RECENT_NAMESPACE,
    ABAC_RULE_NAMESPACE,
    CONNECTOR_OUTBOUND_NAMESPACE,
    CONNECTOR_INBOUND_NAMESPACE,
    FINANCIAL_PRODUCTS_NAMESPACE,
    API_PRODUCTS_NAMESPACE,
    MESSAGE_DOCS_NAMESPACE,
    GLOSSARY_NAMESPACE,
    DYNAMIC_ENTITY_NAMESPACE
  )

  // Cache key prefixes with global namespace and versioning for easy invalidation
  // Version counter allows invalidating entire cache namespaces by incrementing the counter
  // Example: rd_localised_1_ → rd_localised_2_ (all old keys with _1_ become unreachable)
  def LOCALISED_RESOURCE_DOC_PREFIX: String = getVersionedCachePrefix(RD_LOCALISED_NAMESPACE)
  def DYNAMIC_RESOURCE_DOC_CACHE_KEY_PREFIX: String = getVersionedCachePrefix(RD_DYNAMIC_NAMESPACE)
  def STATIC_RESOURCE_DOC_CACHE_KEY_PREFIX: String = getVersionedCachePrefix(RD_STATIC_NAMESPACE)
  def ALL_RESOURCE_DOC_CACHE_KEY_PREFIX: String = getVersionedCachePrefix(RD_ALL_NAMESPACE)
  def STATIC_SWAGGER_DOC_CACHE_KEY_PREFIX: String = getVersionedCachePrefix(SWAGGER_STATIC_NAMESPACE)
  def MESSAGE_DOCS_CACHE_KEY_PREFIX: String = getVersionedCachePrefix(MESSAGE_DOCS_NAMESPACE)
  final val CREATE_LOCALISED_RESOURCE_DOC_JSON_TTL: Int = APIUtil.getPropsValue(s"createLocalisedResourceDocJson.cache.ttl.seconds", "3600").toInt
  final val GET_DYNAMIC_RESOURCE_DOCS_TTL: Int = APIUtil.getPropsValue(s"dynamicResourceDocsObp.cache.ttl.seconds", "3600").toInt
  final val GET_STATIC_RESOURCE_DOCS_TTL: Int = APIUtil.getPropsValue(s"staticResourceDocsObp.cache.ttl.seconds", "3600").toInt
  // def, not final val: DynamicUtil.Validation.validateDependency (dynamic-code dependency
  // checking) needs this to react to a props change without a restart -- e.g. test-time
  // setPropsValues overrides. A final val here would freeze at whatever value was true the
  // moment this object was first touched (typically during server boot, well before any test
  // scenario runs), and no later prop override could ever reach it.
  def SHOW_USED_CONNECTOR_METHODS: Boolean = APIUtil.getPropsAsBoolValue(s"show_used_connector_methods", false)

  // Rate Limiting Cache Prefixes (with global namespace and versioning)
  // Both call_counter and rl_active are versioned for consistent cache invalidation
  def CALL_COUNTER_PREFIX: String = getVersionedCachePrefix(CALL_COUNTER_NAMESPACE)
  def RATE_LIMIT_ACTIVE_PREFIX: String = getVersionedCachePrefix(RL_ACTIVE_NAMESPACE)
  final val RATE_LIMIT_ACTIVE_CACHE_TTL: Int = APIUtil.getPropsValue("rateLimitActive.cache.ttl.seconds", "3600").toInt

  // Default max time_to_live for consents, in seconds. 90 days — aligns with PSD2 AIS / UK Open Banking.
  // Used as the fallback when the `consents.max_time_to_live` prop is unset.
  final val DEFAULT_CONSENT_TTL: Int = 7776000

  // Connector Cache Prefixes (with global namespace and versioning)
  def CONNECTOR_PREFIX: String = getVersionedCachePrefix(CONNECTOR_NAMESPACE)

  // Metrics Cache Prefixes (with global namespace and versioning)
  def METRICS_STABLE_PREFIX: String = getVersionedCachePrefix(METRICS_STABLE_NAMESPACE)
  def METRICS_RECENT_PREFIX: String = getVersionedCachePrefix(METRICS_RECENT_NAMESPACE)

  // ABAC Cache Prefixes (with global namespace and versioning)
  def ABAC_RULE_PREFIX: String = getVersionedCachePrefix(ABAC_RULE_NAMESPACE)

  // Connector Metrics Redis Counter Prefixes (with global namespace and versioning)
  def CONNECTOR_OUTBOUND_PREFIX: String = getVersionedCachePrefix(CONNECTOR_OUTBOUND_NAMESPACE)
  def CONNECTOR_INBOUND_PREFIX: String = getVersionedCachePrefix(CONNECTOR_INBOUND_NAMESPACE)

  // Financial Product list cache (bank-scoped and all-banks share this namespace).
  def FINANCIAL_PRODUCTS_PREFIX: String = getVersionedCachePrefix(FINANCIAL_PRODUCTS_NAMESPACE)
  // Api Product list cache.
  def API_PRODUCTS_PREFIX: String = getVersionedCachePrefix(API_PRODUCTS_NAMESPACE)

  // ABAC Policy Constants
  final val ABAC_POLICY_ACCOUNT_ACCESS = "account-access"

  // List of all ABAC Policies
  final val ABAC_POLICIES: List[String] = List(
    ABAC_POLICY_ACCOUNT_ACCESS
  )

  // Map of ABAC Policies to their descriptions
  final val ABAC_POLICY_DESCRIPTIONS: Map[String, String] = Map(
    ABAC_POLICY_ACCOUNT_ACCESS -> "Rules for controlling access to account information and account-related operations"
  )

  final val CAN_SEE_TRANSACTION_OTHER_BANK_ACCOUNT = "can_see_transaction_other_bank_account"
  final val CAN_SEE_TRANSACTION_METADATA = "can_see_transaction_metadata"
  final val CAN_SEE_TRANSACTION_DESCRIPTION = "can_see_transaction_description"
  final val CAN_SEE_TRANSACTION_AMOUNT = "can_see_transaction_amount"
  final val CAN_SEE_TRANSACTION_TYPE = "can_see_transaction_type"
  final val CAN_SEE_TRANSACTION_CURRENCY = "can_see_transaction_currency"
  final val CAN_SEE_TRANSACTION_START_DATE = "can_see_transaction_start_date"
  final val CAN_SEE_TRANSACTION_FINISH_DATE = "can_see_transaction_finish_date"
  final val CAN_SEE_TRANSACTION_BALANCE = "can_see_transaction_balance"
  final val CAN_SEE_COMMENTS = "can_see_comments"
  final val CAN_SEE_OWNER_COMMENT = "can_see_owner_comment"
  final val CAN_SEE_TAGS = "can_see_tags"
  final val CAN_SEE_IMAGES = "can_see_images"
  final val CAN_SEE_BANK_ACCOUNT_OWNERS = "can_see_bank_account_owners"
  final val CAN_SEE_BANK_ACCOUNT_TYPE = "can_see_bank_account_type"
  final val CAN_SEE_BANK_ACCOUNT_BALANCE = "can_see_bank_account_balance"
  final val CAN_QUERY_AVAILABLE_FUNDS = "can_query_available_funds"
  final val CAN_SEE_BANK_ACCOUNT_LABEL = "can_see_bank_account_label"
  final val CAN_SEE_BANK_ACCOUNT_NATIONAL_IDENTIFIER = "can_see_bank_account_national_identifier"
  final val CAN_SEE_BANK_ACCOUNT_SWIFT_BIC = "can_see_bank_account_swift_bic"
  final val CAN_SEE_BANK_ACCOUNT_IBAN = "can_see_bank_account_iban"
  final val CAN_SEE_BANK_ACCOUNT_NUMBER = "can_see_bank_account_number"
  final val CAN_SEE_BANK_ACCOUNT_BANK_NAME = "can_see_bank_account_bank_name"
  final val CAN_SEE_BANK_ACCOUNT_BANK_PERMALINK = "can_see_bank_account_bank_permalink"
  final val CAN_SEE_BANK_ROUTING_SCHEME = "can_see_bank_routing_scheme"
  final val CAN_SEE_BANK_ROUTING_ADDRESS = "can_see_bank_routing_address"
  final val CAN_SEE_BANK_ACCOUNT_ROUTING_SCHEME = "can_see_bank_account_routing_scheme"
  final val CAN_SEE_BANK_ACCOUNT_ROUTING_ADDRESS = "can_see_bank_account_routing_address"
  final val CAN_SEE_OTHER_ACCOUNT_NATIONAL_IDENTIFIER = "can_see_other_account_national_identifier"
  final val CAN_SEE_OTHER_ACCOUNT_SWIFT_BIC = "can_see_other_account_swift_bic"
  final val CAN_SEE_OTHER_ACCOUNT_IBAN = "can_see_other_account_iban"
  final val CAN_SEE_OTHER_ACCOUNT_BANK_NAME = "can_see_other_account_bank_name"
  final val CAN_SEE_OTHER_ACCOUNT_NUMBER = "can_see_other_account_number"
  final val CAN_SEE_OTHER_ACCOUNT_METADATA = "can_see_other_account_metadata"
  final val CAN_SEE_OTHER_ACCOUNT_KIND = "can_see_other_account_kind"
  final val CAN_SEE_OTHER_BANK_ROUTING_SCHEME = "can_see_other_bank_routing_scheme"
  final val CAN_SEE_OTHER_BANK_ROUTING_ADDRESS = "can_see_other_bank_routing_address"
  final val CAN_SEE_OTHER_ACCOUNT_ROUTING_SCHEME = "can_see_other_account_routing_scheme"
  final val CAN_SEE_OTHER_ACCOUNT_ROUTING_ADDRESS = "can_see_other_account_routing_address"
  final val CAN_SEE_MORE_INFO = "can_see_more_info"
  final val CAN_SEE_URL = "can_see_url"
  final val CAN_SEE_IMAGE_URL = "can_see_image_url"
  final val CAN_SEE_OPEN_CORPORATES_URL = "can_see_open_corporates_url"
  final val CAN_SEE_CORPORATE_LOCATION = "can_see_corporate_location"
  final val CAN_SEE_PHYSICAL_LOCATION = "can_see_physical_location"
  final val CAN_SEE_PUBLIC_ALIAS = "can_see_public_alias"
  final val CAN_SEE_PRIVATE_ALIAS = "can_see_private_alias"
  final val CAN_ADD_MORE_INFO = "can_add_more_info"
  final val CAN_ADD_URL = "can_add_url"
  final val CAN_ADD_IMAGE_URL = "can_add_image_url"
  final val CAN_ADD_OPEN_CORPORATES_URL = "can_add_open_corporates_url"
  final val CAN_ADD_CORPORATE_LOCATION = "can_add_corporate_location"
  final val CAN_ADD_PHYSICAL_LOCATION = "can_add_physical_location"
  final val CAN_ADD_PUBLIC_ALIAS = "can_add_public_alias"
  final val CAN_ADD_PRIVATE_ALIAS = "can_add_private_alias"
  final val CAN_ADD_COUNTERPARTY = "can_add_counterparty"
  final val CAN_GET_COUNTERPARTY = "can_get_counterparty"
  final val CAN_DELETE_COUNTERPARTY = "can_delete_counterparty"
  final val CAN_DELETE_CORPORATE_LOCATION = "can_delete_corporate_location"
  final val CAN_DELETE_PHYSICAL_LOCATION = "can_delete_physical_location"
  final val CAN_EDIT_OWNER_COMMENT = "can_edit_owner_comment"
  final val CAN_ADD_COMMENT = "can_add_comment"
  final val CAN_DELETE_COMMENT = "can_delete_comment"
  final val CAN_ADD_TAG = "can_add_tag"
  final val CAN_DELETE_TAG = "can_delete_tag"
  final val CAN_ADD_IMAGE = "can_add_image"
  final val CAN_DELETE_IMAGE = "can_delete_image"
  final val CAN_ADD_WHERE_TAG = "can_add_where_tag"
  final val CAN_SEE_WHERE_TAG = "can_see_where_tag"
  final val CAN_DELETE_WHERE_TAG = "can_delete_where_tag"
  final val CAN_ADD_TRANSACTION_REQUEST_TO_OWN_ACCOUNT = "can_add_transaction_request_to_own_account"
  final val CAN_ADD_TRANSACTION_REQUEST_TO_ANY_ACCOUNT = "can_add_transaction_request_to_any_account"
  final val CAN_SEE_BANK_ACCOUNT_CREDIT_LIMIT = "can_see_bank_account_credit_limit"
  final val CAN_CREATE_DIRECT_DEBIT = "can_create_direct_debit"
  final val CAN_CREATE_STANDING_ORDER = "can_create_standing_order"
  final val CAN_REVOKE_ACCESS_TO_CUSTOM_VIEWS = "can_revoke_access_to_custom_views"
  final val CAN_GRANT_ACCESS_TO_CUSTOM_VIEWS = "can_grant_access_to_custom_views"
  final val CAN_SEE_TRANSACTION_REQUESTS = "can_see_transaction_requests"
  final val CAN_SEE_TRANSACTION_REQUEST_TYPES = "can_see_transaction_request_types"
  final val CAN_SEE_AVAILABLE_VIEWS_FOR_BANK_ACCOUNT = "can_see_available_views_for_bank_account"
  final val CAN_UPDATE_BANK_ACCOUNT_LABEL = "can_update_bank_account_label"
  final val CAN_CREATE_CUSTOM_VIEW = "can_create_custom_view"
  final val CAN_DELETE_CUSTOM_VIEW = "can_delete_custom_view"
  final val CAN_UPDATE_CUSTOM_VIEW = "can_update_custom_view"
  final val CAN_GET_CUSTOM_VIEW = "can_get_custom_view"
  final val CAN_SEE_VIEWS_WITH_PERMISSIONS_FOR_ALL_USERS = "can_see_views_with_permissions_for_all_users"
  final val CAN_SEE_VIEWS_WITH_PERMISSIONS_FOR_ONE_USER = "can_see_views_with_permissions_for_one_user"
  final val CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT = "can_see_transaction_this_bank_account"
  final val CAN_SEE_TRANSACTION_STATUS = "can_see_transaction_status"
  final val CAN_SEE_BANK_ACCOUNT_CURRENCY = "can_see_bank_account_currency"
  final val CAN_ADD_TRANSACTION_REQUEST_TO_BENEFICIARY = "can_add_transaction_request_to_beneficiary"
  final val CAN_GRANT_ACCESS_TO_VIEWS = "can_grant_access_to_views"
  final val CAN_REVOKE_ACCESS_TO_VIEWS = "can_revoke_access_to_views"
  final val CAN_BYPASS_MAKER_CHECKER_SEPARATION = "can_bypass_maker_checker_separation"
  final val CAN_ANSWER_TRANSACTION_REQUEST_CHALLENGE = "can_answer_transaction_request_challenge"
  // lets a user create, change or delete the counterparty limits on an account
  final val CAN_MANAGE_COUNTERPARTY_LIMITS = "can_manage_counterparty_limits"

  final val SYSTEM_OWNER_VIEW_PERMISSION_ADMIN = List(
    CAN_SEE_AVAILABLE_VIEWS_FOR_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_REQUESTS,
    CAN_SEE_TRANSACTION_REQUEST_TYPES,
    CAN_UPDATE_BANK_ACCOUNT_LABEL,
    CAN_SEE_VIEWS_WITH_PERMISSIONS_FOR_ONE_USER,
    CAN_SEE_VIEWS_WITH_PERMISSIONS_FOR_ALL_USERS,
    CAN_SEE_TRANSACTION_DESCRIPTION,
    CAN_ADD_TRANSACTION_REQUEST_TO_ANY_ACCOUNT,
    CAN_ADD_TRANSACTION_REQUEST_TO_BENEFICIARY,
    CAN_GRANT_ACCESS_TO_VIEWS,
    CAN_REVOKE_ACCESS_TO_VIEWS,
    CAN_BYPASS_MAKER_CHECKER_SEPARATION,
    CAN_ANSWER_TRANSACTION_REQUEST_CHALLENGE,
    CAN_MANAGE_COUNTERPARTY_LIMITS
  )

  final val SYSTEM_MANAGER_VIEW_PERMISSION = List(
    CAN_REVOKE_ACCESS_TO_CUSTOM_VIEWS,
    CAN_GRANT_ACCESS_TO_CUSTOM_VIEWS,
    CAN_CREATE_CUSTOM_VIEW,
    CAN_DELETE_CUSTOM_VIEW,
    CAN_UPDATE_CUSTOM_VIEW,
    CAN_GET_CUSTOM_VIEW,
    CAN_BYPASS_MAKER_CHECKER_SEPARATION,
    CAN_ANSWER_TRANSACTION_REQUEST_CHALLENGE
  )

  final val SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_PERMISSION = List(
    CAN_ADD_TRANSACTION_REQUEST_TO_ANY_ACCOUNT,
    CAN_ADD_TRANSACTION_REQUEST_TO_BENEFICIARY,
    CAN_BYPASS_MAKER_CHECKER_SEPARATION,
    CAN_ANSWER_TRANSACTION_REQUEST_CHALLENGE
  )

  final val SYSTEM_PUBLIC_VIEW_PERMISSION = List(
    CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_OTHER_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_METADATA,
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
    CAN_SEE_BANK_ACCOUNT_IBAN,
    CAN_SEE_BANK_ACCOUNT_NUMBER,
    CAN_SEE_BANK_ACCOUNT_BANK_NAME,
    CAN_SEE_BANK_ACCOUNT_BANK_PERMALINK,
    CAN_SEE_OTHER_ACCOUNT_NATIONAL_IDENTIFIER,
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
    CAN_ADD_COUNTERPARTY,
    CAN_GET_COUNTERPARTY,
    CAN_EDIT_OWNER_COMMENT,
    CAN_ADD_COMMENT,
    CAN_ADD_TAG,
    CAN_ADD_IMAGE,
    CAN_ADD_WHERE_TAG,
    CAN_SEE_WHERE_TAG,
    CAN_SEE_BANK_ROUTING_SCHEME,
    CAN_SEE_BANK_ROUTING_ADDRESS,
    CAN_SEE_BANK_ACCOUNT_ROUTING_SCHEME,
    CAN_SEE_BANK_ACCOUNT_ROUTING_ADDRESS,
    CAN_SEE_OTHER_BANK_ROUTING_SCHEME,
    CAN_SEE_OTHER_BANK_ROUTING_ADDRESS,
    CAN_SEE_OTHER_ACCOUNT_ROUTING_SCHEME,
    CAN_SEE_OTHER_ACCOUNT_ROUTING_ADDRESS,
    CAN_SEE_TRANSACTION_STATUS
  )

  final val SYSTEM_READ_TRANSACTIONS_BERLIN_GROUP_VIEW_PERMISSION = List(
    CAN_SEE_TRANSACTION_AMOUNT,
    CAN_SEE_TRANSACTION_BALANCE,
    CAN_SEE_TRANSACTION_CURRENCY,
    CAN_SEE_TRANSACTION_DESCRIPTION,
    CAN_SEE_TRANSACTION_FINISH_DATE,
    CAN_SEE_TRANSACTION_START_DATE,
    CAN_SEE_OTHER_ACCOUNT_IBAN,
    CAN_SEE_TRANSACTION_OTHER_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_TYPE,
    CAN_SEE_BANK_ACCOUNT_LABEL,
    CAN_SEE_BANK_ACCOUNT_BALANCE,
    CAN_SEE_BANK_ACCOUNT_ROUTING_ADDRESS,
    CAN_SEE_BANK_ACCOUNT_CURRENCY,
    CAN_SEE_TRANSACTION_STATUS
  )

  final val SYSTEM_VIEW_PERMISSION_COMMON = List(
    CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_OTHER_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_METADATA,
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
    CAN_SEE_BANK_ACCOUNT_BANK_PERMALINK,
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
    CAN_ADD_COUNTERPARTY,
    CAN_GET_COUNTERPARTY,
    CAN_DELETE_COUNTERPARTY,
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
    CAN_DELETE_WHERE_TAG,
    CAN_SEE_BANK_ROUTING_SCHEME,
    CAN_SEE_BANK_ROUTING_ADDRESS,
    CAN_SEE_BANK_ACCOUNT_ROUTING_SCHEME,
    CAN_SEE_BANK_ACCOUNT_ROUTING_ADDRESS,
    CAN_SEE_OTHER_BANK_ROUTING_SCHEME,
    CAN_SEE_OTHER_BANK_ROUTING_ADDRESS,
    CAN_SEE_OTHER_ACCOUNT_ROUTING_SCHEME,
    CAN_SEE_OTHER_ACCOUNT_ROUTING_ADDRESS,
    CAN_SEE_TRANSACTION_STATUS,
    CAN_ADD_TRANSACTION_REQUEST_TO_OWN_ACCOUNT,
    CAN_BYPASS_MAKER_CHECKER_SEPARATION,
    CAN_ANSWER_TRANSACTION_REQUEST_CHALLENGE
  )

  // Design boundary for every SYSTEM_READ_*_VIEW_PERMISSION set below: these express what
  // *fields* a view exposes, never a consent's time-boxing or access-frequency limit. BG's
  // frequencyPerDay/recurringIndicator/validUntil and UK's TransactionFromDateTime/ToDateTime/
  // ExpirationDateTime belong on the consent record (see ConsentJWT in ConsentUtil.scala), not
  // here — do not add a can_* string like "can_see_transactions_last_90_days" to narrow a view
  // by date range or usage count; that's the consent's job, applied before the view is reached.

  // UK Open Banking v4.0.1 system views — previously all six shared the generic
  // SYSTEM_VIEW_PERMISSION_COMMON set, so "Detail" granted nothing beyond "Basic" and a
  // consent scoped to Balances alone still exposed full transaction/counterparty data.
  // Mapped from the UK v4.0.1 spec's Detail Permissions table (see
  // standards-permissions-research/uk-v401/account-and-transaction-api-profile.html).
  final val SYSTEM_READ_ACCOUNTS_BASIC_VIEW_PERMISSION = List(
    CAN_SEE_BANK_ACCOUNT_LABEL,
    CAN_SEE_BANK_ACCOUNT_TYPE,
    CAN_SEE_BANK_ACCOUNT_CURRENCY,
    CAN_SEE_BANK_ACCOUNT_BANK_NAME
  )

  final val SYSTEM_READ_ACCOUNTS_DETAIL_VIEW_PERMISSION = SYSTEM_READ_ACCOUNTS_BASIC_VIEW_PERMISSION ++ List(
    CAN_SEE_BANK_ACCOUNT_IBAN,
    CAN_SEE_BANK_ACCOUNT_NUMBER,
    CAN_SEE_BANK_ACCOUNT_SWIFT_BIC,
    CAN_SEE_BANK_ACCOUNT_ROUTING_SCHEME,
    CAN_SEE_BANK_ACCOUNT_ROUTING_ADDRESS
  )

  // CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT is not here to expose transactions -- this view shows
  // none. It is here because View.moderateAccount gates the whole ModeratedBankAccount on it,
  // whatever field the caller actually wants, and the UK balances endpoint reaches the account
  // through moderatedBankAccountCore. Without it, GET /aisp/accounts/ACCOUNT_ID/balances answers
  // OBP-20022 "You need the `can_see_transaction_this_bank_account` permission on the
  // view(ReadBalances)" -- the endpoint is unusable for the one thing the view exists for.
  //
  // That gate is the thing worth fixing: a permission named for transactions should not decide
  // whether an account can be read at all. Doing it properly means changing every view and every
  // caller of moderateAccount, so it is tracked separately rather than smuggled in here.
  final val SYSTEM_READ_BALANCES_VIEW_PERMISSION = List(
    CAN_SEE_BANK_ACCOUNT_BALANCE,
    CAN_QUERY_AVAILABLE_FUNDS,
    CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT
  )

  final val SYSTEM_READ_TRANSACTIONS_BASIC_VIEW_PERMISSION = List(
    CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_AMOUNT,
    CAN_SEE_TRANSACTION_TYPE,
    CAN_SEE_TRANSACTION_CURRENCY,
    CAN_SEE_TRANSACTION_START_DATE,
    CAN_SEE_TRANSACTION_FINISH_DATE,
    CAN_SEE_TRANSACTION_STATUS
  )

  // ReadTransactionsDebits / ReadTransactionsCredits (UK v4.0.1 spec: independently-selectable
  // Permissions codes) are direction-filtered, not field-filtered — a PSU who only grants
  // ReadTransactionsCredits should see the same transaction fields as ReadTransactionsBasic,
  // just restricted to credit-direction rows. Neither view widens or narrows field visibility,
  // so both share Basic's permission set here.
  //
  // Enforcement mechanism (decided, not yet wired into the transactions endpoint): filter by
  // which of the two view_ids the consent granted, resolved the same way
  // Http4sUKOBv401AccountInfo.getAccountsAccountIdTransactions already resolves Basic-or-Detail
  // via ViewNewStyle.checkViewsAccessAndReturnView — no new can_* permission string, since
  // direction is a query-parameter-shaped concern, not a field-visibility one. Wiring this in
  // requires the endpoint to also filter the returned transaction list by amount sign, which in
  // turn depends on fixing JSONFactory_UKOpenBanking_401.transactionJson's separate,
  // pre-existing CreditDebitIndicator hardcoding (always "Credit", never derived from the
  // transaction) — tracked as a follow-up, out of scope for this view/permission gap.
  final val SYSTEM_READ_TRANSACTIONS_DEBITS_VIEW_PERMISSION = SYSTEM_READ_TRANSACTIONS_BASIC_VIEW_PERMISSION
  final val SYSTEM_READ_TRANSACTIONS_CREDITS_VIEW_PERMISSION = SYSTEM_READ_TRANSACTIONS_BASIC_VIEW_PERMISSION

  final val SYSTEM_READ_TRANSACTIONS_DETAIL_VIEW_PERMISSION = SYSTEM_READ_TRANSACTIONS_BASIC_VIEW_PERMISSION ++ List(
    CAN_SEE_TRANSACTION_OTHER_BANK_ACCOUNT,
    CAN_SEE_OTHER_ACCOUNT_IBAN,
    CAN_SEE_OTHER_ACCOUNT_BANK_NAME,
    CAN_SEE_OTHER_ACCOUNT_NUMBER,
    CAN_SEE_OTHER_ACCOUNT_KIND,
    CAN_SEE_OTHER_ACCOUNT_SWIFT_BIC,
    CAN_SEE_OTHER_ACCOUNT_NATIONAL_IDENTIFIER,
    CAN_SEE_OTHER_ACCOUNT_ROUTING_SCHEME,
    CAN_SEE_OTHER_ACCOUNT_ROUTING_ADDRESS,
    CAN_SEE_OTHER_BANK_ROUTING_SCHEME,
    CAN_SEE_OTHER_BANK_ROUTING_ADDRESS
  )

  // Berlin Group NextGenPSD2 system views — these two previously had zero ViewPermission rows
  // at all (pure membership gating), unlike ReadTransactionsBerlinGroup which already has a
  // full permission set above. BG's access object is IBAN-keyed, so unlike UK's Basic/Detail
  // split, the account identifier (IBAN) is included by default here.
  final val SYSTEM_READ_ACCOUNTS_BERLIN_GROUP_VIEW_PERMISSION = List(
    CAN_SEE_BANK_ACCOUNT_LABEL,
    CAN_SEE_BANK_ACCOUNT_TYPE,
    CAN_SEE_BANK_ACCOUNT_CURRENCY,
    CAN_SEE_BANK_ACCOUNT_BANK_NAME,
    CAN_SEE_BANK_ACCOUNT_IBAN
  )

  final val SYSTEM_READ_BALANCES_BERLIN_GROUP_VIEW_PERMISSION = List(
    CAN_SEE_BANK_ACCOUNT_BALANCE,
    CAN_QUERY_AVAILABLE_FUNDS
  )

  // Auditor system view: read-only on the account itself. The auditor can
  // see everything but cannot modify account data, counterparties, images,
  // locations, aliases, URLs, or initiate / approve payments.
  // The only writes allowed are the auditor's own annotations: comments and
  // tags (including where_tags). Those are scoped to the auditor's view as
  // separate metadata — they do not change the account or its data.
  final val SYSTEM_AUDITOR_VIEW_PERMISSION = List(
    // See transactions
    CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_OTHER_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_METADATA,
    CAN_SEE_TRANSACTION_AMOUNT,
    CAN_SEE_TRANSACTION_TYPE,
    CAN_SEE_TRANSACTION_CURRENCY,
    CAN_SEE_TRANSACTION_START_DATE,
    CAN_SEE_TRANSACTION_FINISH_DATE,
    CAN_SEE_TRANSACTION_BALANCE,
    CAN_SEE_TRANSACTION_STATUS,
    // See this account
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
    CAN_SEE_BANK_ACCOUNT_BANK_PERMALINK,
    CAN_SEE_BANK_ACCOUNT_ROUTING_SCHEME,
    CAN_SEE_BANK_ACCOUNT_ROUTING_ADDRESS,
    // See bank
    CAN_SEE_BANK_ROUTING_SCHEME,
    CAN_SEE_BANK_ROUTING_ADDRESS,
    // See other accounts
    CAN_SEE_OTHER_ACCOUNT_NATIONAL_IDENTIFIER,
    CAN_SEE_OTHER_ACCOUNT_SWIFT_BIC,
    CAN_SEE_OTHER_ACCOUNT_IBAN,
    CAN_SEE_OTHER_ACCOUNT_BANK_NAME,
    CAN_SEE_OTHER_ACCOUNT_NUMBER,
    CAN_SEE_OTHER_ACCOUNT_METADATA,
    CAN_SEE_OTHER_ACCOUNT_KIND,
    CAN_SEE_OTHER_ACCOUNT_ROUTING_SCHEME,
    CAN_SEE_OTHER_ACCOUNT_ROUTING_ADDRESS,
    CAN_SEE_OTHER_BANK_ROUTING_SCHEME,
    CAN_SEE_OTHER_BANK_ROUTING_ADDRESS,
    // See metadata (everyone's)
    CAN_SEE_COMMENTS,
    CAN_SEE_OWNER_COMMENT,
    CAN_SEE_TAGS,
    CAN_SEE_WHERE_TAG,
    CAN_SEE_IMAGES,
    CAN_SEE_MORE_INFO,
    CAN_SEE_URL,
    CAN_SEE_IMAGE_URL,
    CAN_SEE_OPEN_CORPORATES_URL,
    CAN_SEE_CORPORATE_LOCATION,
    CAN_SEE_PHYSICAL_LOCATION,
    CAN_SEE_PUBLIC_ALIAS,
    CAN_SEE_PRIVATE_ALIAS,
    // Read counterparties (no modification)
    CAN_GET_COUNTERPARTY,
    // Auditor's own annotations only
    CAN_ADD_COMMENT,
    CAN_DELETE_COMMENT,
    CAN_ADD_TAG,
    CAN_DELETE_TAG,
    CAN_ADD_WHERE_TAG,
    CAN_DELETE_WHERE_TAG
  )

  final val ALL_VIEW_PERMISSION_NAMES = List(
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
    CAN_QUERY_AVAILABLE_FUNDS,
    CAN_SEE_BANK_ACCOUNT_LABEL,
    CAN_SEE_BANK_ACCOUNT_NATIONAL_IDENTIFIER,
    CAN_SEE_BANK_ACCOUNT_SWIFT_BIC,
    CAN_SEE_BANK_ACCOUNT_IBAN,
    CAN_SEE_BANK_ACCOUNT_NUMBER,
    CAN_SEE_BANK_ACCOUNT_BANK_NAME,
    CAN_SEE_BANK_ACCOUNT_BANK_PERMALINK,
    CAN_SEE_BANK_ROUTING_SCHEME,
    CAN_SEE_BANK_ROUTING_ADDRESS,
    CAN_SEE_BANK_ACCOUNT_ROUTING_SCHEME,
    CAN_SEE_BANK_ACCOUNT_ROUTING_ADDRESS,
    CAN_SEE_OTHER_ACCOUNT_NATIONAL_IDENTIFIER,
    CAN_SEE_OTHER_ACCOUNT_SWIFT_BIC,
    CAN_SEE_OTHER_ACCOUNT_IBAN,
    CAN_SEE_OTHER_ACCOUNT_BANK_NAME,
    CAN_SEE_OTHER_ACCOUNT_NUMBER,
    CAN_SEE_OTHER_ACCOUNT_METADATA,
    CAN_SEE_OTHER_ACCOUNT_KIND,
    CAN_SEE_OTHER_BANK_ROUTING_SCHEME,
    CAN_SEE_OTHER_BANK_ROUTING_ADDRESS,
    CAN_SEE_OTHER_ACCOUNT_ROUTING_SCHEME,
    CAN_SEE_OTHER_ACCOUNT_ROUTING_ADDRESS,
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
    CAN_ADD_COUNTERPARTY,
    CAN_GET_COUNTERPARTY,
    CAN_DELETE_COUNTERPARTY,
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
    CAN_DELETE_WHERE_TAG,
    CAN_ADD_TRANSACTION_REQUEST_TO_OWN_ACCOUNT,
    CAN_ADD_TRANSACTION_REQUEST_TO_ANY_ACCOUNT,
    CAN_SEE_BANK_ACCOUNT_CREDIT_LIMIT,
    CAN_CREATE_DIRECT_DEBIT,
    CAN_CREATE_STANDING_ORDER,
    CAN_REVOKE_ACCESS_TO_CUSTOM_VIEWS,
    CAN_GRANT_ACCESS_TO_CUSTOM_VIEWS,
    CAN_SEE_TRANSACTION_REQUESTS,
    CAN_SEE_TRANSACTION_REQUEST_TYPES,
    CAN_SEE_AVAILABLE_VIEWS_FOR_BANK_ACCOUNT,
    CAN_UPDATE_BANK_ACCOUNT_LABEL,
    CAN_CREATE_CUSTOM_VIEW,
    CAN_DELETE_CUSTOM_VIEW,
    CAN_UPDATE_CUSTOM_VIEW,
    CAN_GET_CUSTOM_VIEW,
    CAN_SEE_VIEWS_WITH_PERMISSIONS_FOR_ALL_USERS,
    CAN_SEE_VIEWS_WITH_PERMISSIONS_FOR_ONE_USER,
    CAN_SEE_TRANSACTION_THIS_BANK_ACCOUNT,
    CAN_SEE_TRANSACTION_STATUS,
    CAN_SEE_BANK_ACCOUNT_CURRENCY,
    CAN_ADD_TRANSACTION_REQUEST_TO_BENEFICIARY,
    CAN_GRANT_ACCESS_TO_VIEWS,
    CAN_REVOKE_ACCESS_TO_VIEWS,
    CAN_BYPASS_MAKER_CHECKER_SEPARATION,
    CAN_ANSWER_TRANSACTION_REQUEST_CHALLENGE,
    CAN_MANAGE_COUNTERPARTY_LIMITS,
  )


  final val TECHNOLOGY_LIFTWEB = "liftweb"
  final val TECHNOLOGY_HTTP4S = "http4s"

}


object CertificateConstants {
  final val BEGIN_CERT: String = "-----BEGIN CERTIFICATE-----"
  final val END_CERT: String = "-----END CERTIFICATE-----"
}
object PrivateKeyConstants {
  final val BEGIN_KEY: String = "-----BEGIN PRIVATE KEY-----"
  final val END_KEY: String = "-----END PRIVATE KEY-----"
}

object JedisMethod extends Enumeration {
  type JedisMethod = Value
  val GET, SET, EXISTS, DELETE, TTL, INCR, FLUSHDB, SCAN = Value
}


object ChargePolicy extends Enumeration {
  type ChargePolicy = Value
  val SHARED, SENDER, RECEIVER = Value
}

object RequestHeader {
  final lazy val `Consumer-Key` = "Consumer-Key"
  @deprecated("Use Consent-JWT","11-03-2020")
  final lazy val `Consent-Id` = "Consent-Id"
  final lazy val `Consent-ID` = "Consent-ID" // Berlin Group
  final lazy val `Consent-JWT` = "Consent-JWT"
  final lazy val `PSD2-CERT` = "PSD2-CERT"
  final lazy val `If-None-Match` = "If-None-Match"

  // "Client ID of the PSU in the ASPSP client interface" -- the only place Berlin Group carries the
  // PSU's identity, psuData being passwords only. Conditional rather than mandatory: the standard
  // asks for it when the ASPSP does not already know who the PSU is (Implementation Guidelines
  // V1.3.12, sections 7.1 p.195 and 7.2.1 p.206), which is why it stays out of BerlinGroupCheck's
  // mandatory header list.
  final lazy val `PSU-ID` = "PSU-ID" // Berlin Group
  final lazy val `PSU-Corporate-ID` = "PSU-Corporate-ID" // Berlin Group
  final lazy val `PSU-Geo-Location` = "PSU-Geo-Location" // Berlin Group
  final lazy val `PSU-Device-Name` = "PSU-Device-Name" // Berlin Group
  final lazy val `PSU-Device-ID` = "PSU-Device-ID" // Berlin Group
  final lazy val `PSU-IP-Address` = "PSU-IP-Address" // Berlin Group
  final lazy val `X-Request-ID` = "X-Request-ID" // Berlin Group
  final lazy val `TPP-Redirect-URI` = "TPP-Redirect-URI" // Berlin Group
  final lazy val `TPP-Nok-Redirect-URI` = "TPP-Nok-Redirect-URI" // Redirect URI in case of an error.
  final lazy val Date = "Date" // Berlin Group
  // Headers to support the signature function of Berlin Group
  final lazy val Digest = "Digest" // Berlin Group
  final lazy val Signature = "Signature" // Berlin Group
  final lazy val `TPP-Signature-Certificate` = "TPP-Signature-Certificate" // Berlin Group

  /**
   * The If-Modified-Since request HTTP header makes the request conditional:
   * the server sends back the requested resource, with a 200 status,
   * only if it has been last modified after the given date.
   * If the resource has not been modified since, the response is a 304 without any body;
   * the Last-Modified response header of a previous request contains the date of last modification.
   * Unlike If-Unmodified-Since, If-Modified-Since can only be used with a GET or HEAD.
   *
   * When used in combination with If-None-Match, it is ignored, unless the server doesn't support If-None-Match.
   */
  final lazy val `If-Modified-Since` = "If-Modified-Since"
}
object ResponseHeader {
  final lazy val `ASPSP-SCA-Approach` = "ASPSP-SCA-Approach" // Berlin Group
  final lazy val `Correlation-Id` = "Correlation-Id"
  final lazy val `WWW-Authenticate` = "WWW-Authenticate"
  final lazy val ETag = "ETag"
  final lazy val `Cache-Control` = "Cache-Control"
  final lazy val Connection = "Connection"
}

object BerlinGroup extends Enumeration {
  object ScaStatus extends Enumeration{
    type ChargePolicy = Value
    val received, psuIdentified, psuAuthenticated, scaMethodSelected, started, finalised, failed, exempted = Value
  }
  object AuthenticationType extends Enumeration{
    type ChargePolicy = Value
//    - 'SMS_OTP': An SCA method, where an OTP linked to the transaction to be authorised is sent to the PSU through a SMS channel.
//      - 'CHIP_OTP': An SCA method, where an OTP is generated by a chip card, e.g. a TOP derived from an EMV cryptogram.
//      To contact the card, the PSU normally needs a (handheld) device.
//    With this device, the PSU either reads the challenging data through a visual interface like flickering or
//      the PSU types in the challenge through the device key pad.
//      The device then derives an OTP from the challenge data and displays the OTP to the PSU.
//      - 'PHOTO_OTP': An SCA method, where the challenge is a QR code or similar encoded visual data
//      which can be read in by a consumer device or specific mobile app.
//      The device resp. the specific app than derives an OTP from the visual challenge data and displays
//      the OTP to the PSU.
//      - 'PUSH_OTP': An OTP is pushed to a dedicated authentication APP and displayed to the PSU.
    val SMS_OTP, CHIP_OTP, PHOTO_OTP, PUSH_OTP = Value
  }
}

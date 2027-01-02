/**
  * Open Bank Project - API
  * Copyright (C) 2011-2019, TESOBE GmbH
  * *
  * This program is free software: you can redistribute it and/or modify
  * it under the terms of the GNU Affero General Public License as published by
  * the Free Software Foundation, either version 3 of the License, or
  * (at your option) any later version.
  * *
  * This program is distributed in the hope that it will be useful,
  * but WITHOUT ANY WARRANTY; without even the implied warranty of
  * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
  * GNU Affero General Public License for more details.
  * *
  * You should have received a copy of the GNU Affero General Public License
  * along with this program.  If not, see <http://www.gnu.org/licenses/>.
  * *
  * Email: contact@tesobe.com
  * TESOBE GmbH
  * Osloer Strasse 16/17
  * Berlin 13359, Germany
  * *
  * This product includes software developed at
  * TESOBE (http://www.tesobe.com/)
  *
  */
package code.api.v5_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.Constant
import code.api.berlin.group.ConstantsBG
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3.ConsentAccessJson
import code.api.util.APIUtil.{DateWithDay, DateWithSeconds, gitCommit, stringOrNull}
import code.api.util.ErrorMessages.MandatoryPropertyIsNotSet
import code.api.util.RateLimitingPeriod.LimitCallPeriod
import code.api.util._
import code.api.v1_2_1.BankRoutingJsonV121
import code.api.v1_4_0.JSONFactory1_4_0.{ChallengeJsonV140, LocationJsonV140, MetaJsonV140, TransactionRequestAccountJsonV140, transformToLocationFromV140, transformToMetaFromV140}
import code.api.v2_0_0.TransactionRequestChargeJsonV200
import code.api.v2_1_0.ResourceUserJSON
import code.api.v3_0_0.JSONFactory300.{createLocationJson, createMetaJson, transformToAddressFromV300}
import code.api.v3_0_0.{AddressJsonV300, OpeningTimesV300}
import code.api.v3_1_0.{CallLimitJson, RateLimit, RedisCallLimitJson}
import code.api.v2_0_0.{EntitlementJSONs, JSONFactory200}
import code.api.v3_0_0.ViewsJSON300
import code.api.v4_0_0.{EnergySource400, HostedAt400, HostedBy400, UserAgreementJson}
import code.api.v5_0_0.PostConsentRequestJsonV500
import code.entitlement.Entitlement
import code.model.dataAccess.AuthUser
import code.users.UserAgreement
import code.atms.Atms.Atm
import code.consent.MappedConsent
import code.metrics.APIMetric
import code.model.Consumer
import code.ratelimiting.RateLimiting
import code.users.{UserAttribute, Users}
import code.util.Helper.MdcLoggable
import code.views.system.{AccountAccess, ViewDefinition, ViewPermission}
import com.openbankproject.commons.model._
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.common.{Box, Full}
import com.openbankproject.commons.util.json
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._

import java.text.SimpleDateFormat
import java.util.Date
import scala.util.Try

case class WellKnownUrisJsonV510(well_known_uris: List[WellKnownUriJsonV510])
case class WellKnownUriJsonV510(provider: String, url: String)

case class RegulatedEntityAttributeRequestJsonV510(
  name: String,
  attribute_type: String,
  value: String,
  is_active: Option[Boolean]
)

case class RegulatedEntityAttributeResponseJsonV510(
  regulated_entity_id: String,
  regulated_entity_attribute_id: String,
  name: String,
  attribute_type: String,
  value: String,
  is_active: Option[Boolean]
)

case class RegulatedEntityAttributesJsonV510(
  attributes: List[RegulatedEntityAttributeResponseJsonV510]
)

case class SuggestedSessionTimeoutV510(timeout_in_seconds: String)
case class APIInfoJsonV510(
                           version : String,
                           version_status: String,
                           git_commit : String,
                           stage : String,
                           connector : String,
                           hostname : String,
                           local_identity_provider : String,
                           hosted_by : HostedBy400,
                           hosted_at : HostedAt400,
                           energy_source : EnergySource400,
                           resource_docs_requires_role: Boolean
                         )

case class RegulatedEntityJsonV510(
                                    entity_id: String,
                                    certificate_authority_ca_owner_id: String,
                                    entity_certificate_public_key: String,
                                    entity_name: String,
                                    entity_code: String,
                                    entity_type: String,
                                    entity_address: String,
                                    entity_town_city: String,
                                    entity_post_code: String,
                                    entity_country: String,
                                    entity_web_site: String,
                                    services: JValue,
                                    attributes: Option[List[RegulatedEntityAttributeSimple]]
                                  )
case class RegulatedEntityPostJsonV510(
                                      certificate_authority_ca_owner_id: String,
                                      entity_certificate_public_key: String,
                                      entity_name: String,
                                      entity_code: String,
                                      entity_type: String,
                                      entity_address: String,
                                      entity_town_city: String,
                                      entity_post_code: String,
                                      entity_country: String,
                                      entity_web_site: String,
                                      services: JValue,
                                      attributes: Option[List[RegulatedEntityAttributeSimple]]
                                    )
case class RegulatedEntitiesJsonV510(entities: List[RegulatedEntityJsonV510])

case class LogCacheJsonV510(level: String, message: String)
case class LogsCacheJsonV510(logs: List[String])

case class WaitingForGodotJsonV510(sleep_in_milliseconds: Long)

case class CertificateInfoJsonV510(
                                    subject_domain_name: String,
                                    issuer_domain_name: String,
                                    not_before: String,
                                    not_after: String,
                                    roles: Option[List[String]],
                                    roles_info: Option[String] = None
                                  )

case class CheckSystemIntegrityJsonV510(
  success: Boolean,
  debug_info: Option[String] = None
)

case class ConsentJsonV510(consent_id: String,
                           jwt: String,
                           status: String,
                           consent_request_id: Option[String],
                           scopes: Option[List[Role]],
                           consumer_id:String)


case class ConsentInfoJsonV510(consent_reference_id: String,
                               consent_id: String,
                               consumer_id: String,
                               created_by_user_id: String,
                               status: String,
                               last_action_date: String,
                               last_usage_date: String,
                               jwt: String,
                               jwt_payload: String,
                               api_standard: String,
                               api_version: String,
                               jwt_expires_at: String,
                              )
case class ConsentsInfoJsonV510(consents: List[ConsentInfoJsonV510])

case class PutConsentPayloadJsonV510(access: ConsentAccessJson)

case class AllConsentJsonV510(consent_reference_id: String,
                              consumer_id: String,
                              created_by_user_id: String,
                              provider: Option[String],
                              provider_id: Option[String],
                              status: String,
                              last_action_date: String,
                              last_usage_date: String,
                              jwt_payload: Box[ConsentJWTV510],
                              frequency_per_day: Option[Int] = None,
                              remaining_requests: Option[Int] = None,
                              api_standard: String,
                              api_version: String,
                              note: String,
                             )
case class ConsentsJsonV510(number_of_rows: Long, consents: List[AllConsentJsonV510])

/* ── The v5.1.0 rendering of a consent JWT payload ───────────────────────────────────────────
 *
 * AllConsentJsonV510.jwt_payload used to be typed as code.api.util.ConsentJWT -- the live,
 * internal claim set the API reads on every consent-authenticated request. That coupled a frozen
 * response to a model that is still being developed: every claim added to ConsentJWT silently
 * changed a STABLE v5.1.0 response, and FrozenClassTest fired each time. It fired for
 * my_resources.linked_customers (2026-09-11), and it would fire for the next claim too, with the
 * cheap fix always being "regenerate the snapshot" -- which is how a frozen-contract guard stops
 * meaning anything.
 *
 * So the payload is rendered through types that belong to v5.1.0 and are allowed to stand still.
 * These carry EXACTLY the fields the v5.1.0 contract was frozen with, so the JSON on the wire is
 * unchanged; only the Scala type behind it is v5.1.0's own. ConsentJWT is now free to grow.
 *
 * Adding a field here is a deliberate change to a STABLE response and needs the same scrutiny as
 * any other. New consent claims belong on ConsentJWT and surface in a later version's payload
 * type, not here. ON_BEHALF_OF_USER_ID_PLAN.md, and README "Steps to freeze an API".
 */
case class ConsentPersonalDynamicEntityV510(bank_id: String, entity_name: String, actions: List[String])

case class ConsentMyResourcesV510(personal_dynamic_entities: List[ConsentPersonalDynamicEntityV510])

case class ConsentJWTV510(createdByUserId: String,
                          sub: String,
                          iss: String,
                          aud: String,
                          jti: String,
                          iat: Long,
                          nbf: Long,
                          exp: Long,
                          request_headers: List[APIUtil.HTTPParam],
                          name: Option[String],
                          email: Option[String],
                          entitlements: List[Role],
                          views: List[ConsentView],
                          access: Option[ConsentAccessJson],
                          my_resources: Option[ConsentMyResourcesV510]
                         )

object ConsentJWTV510 {
  /** Narrow the live claim set to what v5.1.0 publishes. Claims v5.1.0 does not know are dropped. */
  def fromConsentJWT(jwt: ConsentJWT): ConsentJWTV510 = ConsentJWTV510(
    createdByUserId = jwt.createdByUserId,
    sub             = jwt.sub,
    iss             = jwt.iss,
    aud             = jwt.aud,
    jti             = jwt.jti,
    iat             = jwt.iat,
    nbf             = jwt.nbf,
    exp             = jwt.exp,
    request_headers = jwt.request_headers,
    name            = jwt.name,
    email           = jwt.email,
    entitlements    = jwt.entitlements,
    views           = jwt.views,
    access          = jwt.access,
    my_resources    = jwt.my_resources.map(r => ConsentMyResourcesV510(
      r.personal_dynamic_entities.map(e =>
        ConsentPersonalDynamicEntityV510(e.bank_id, e.entity_name, e.actions))))
  )
}


case class CurrencyJsonV510(alphanumeric_code: String)
case class CurrenciesJsonV510(currencies: List[CurrencyJsonV510])

case class PostAtmJsonV510 (
  id : Option[String],
  bank_id : String,
  name : String,
  address: AddressJsonV300,
  location: LocationJsonV140,
  meta: MetaJsonV140,

  monday: OpeningTimesV300,
  tuesday: OpeningTimesV300,
  wednesday: OpeningTimesV300,
  thursday: OpeningTimesV300,
  friday: OpeningTimesV300,
  saturday: OpeningTimesV300,
  sunday: OpeningTimesV300,

  is_accessible : String,
  located_at : String,
  more_info : String,
  has_deposit_capability : String,

  supported_languages: List[String],
  services: List[String],
  accessibility_features: List[String],
  supported_currencies: List[String],
  notes: List[String],
  location_categories: List[String],
  minimum_withdrawal: String,
  branch_identification: String,
  site_identification: String,
  site_name: String,
  cash_withdrawal_national_fee: String,
  cash_withdrawal_international_fee: String,
  balance_inquiry_fee: String,
  atm_type: String,
  phone: String
)

case class PostCounterpartyLimitV510(
  currency: String,
  max_single_amount: String,
  max_monthly_amount: String,
  max_number_of_monthly_transactions: Int,
  max_yearly_amount: String,
  max_number_of_yearly_transactions: Int,
  max_total_amount: String,
  max_number_of_transactions: Int
)

case class CounterpartyLimitV510(
  counterparty_limit_id: String,
  bank_id: String,
  account_id: String,
  view_id: String,
  counterparty_id: String,
  currency: String,
  max_single_amount: String,
  max_monthly_amount: String,
  max_number_of_monthly_transactions: Int,
  max_yearly_amount: String,
  max_number_of_yearly_transactions: Int,
  max_total_amount: String,
  max_number_of_transactions: Int
)

case class CounterpartyLimitStatus(
  currency_status: String,
  max_monthly_amount_status: String,
  max_number_of_monthly_transactions_status: Int,
  max_yearly_amount_status: String,
  max_number_of_yearly_transactions_status: Int,
  max_total_amount_status: String,
  max_number_of_transactions_status: Int
)

case class CounterpartyLimitStatusV510(
  counterparty_limit_id: String,
  bank_id: String,
  account_id: String,
  view_id: String,
  counterparty_id: String,
  currency: String,
  max_single_amount: String,
  max_monthly_amount: String,
  max_number_of_monthly_transactions: Int,
  max_yearly_amount: String,
  max_number_of_yearly_transactions: Int,
  max_total_amount: String,
  max_number_of_transactions: Int,
  status: CounterpartyLimitStatus
)

case class AtmJsonV510 (
  id : Option[String],
  bank_id : String,
  name : String,
  address: AddressJsonV300,
  location: LocationJsonV140,
  meta: MetaJsonV140,

  monday: OpeningTimesV300,
  tuesday: OpeningTimesV300,
  wednesday: OpeningTimesV300,
  thursday: OpeningTimesV300,
  friday: OpeningTimesV300,
  saturday: OpeningTimesV300,
  sunday: OpeningTimesV300,

  is_accessible : String,
  located_at : String,
  more_info : String,
  has_deposit_capability : String,

  supported_languages: List[String],
  services: List[String],
  accessibility_features: List[String],
  supported_currencies: List[String],
  notes: List[String],
  location_categories: List[String],
  minimum_withdrawal: String,
  branch_identification: String,
  site_identification: String,
  site_name: String,
  cash_withdrawal_national_fee: String,
  cash_withdrawal_international_fee: String,
  balance_inquiry_fee: String,
  atm_type: String,
  phone: String,
  attributes: Option[List[AtmAttributeResponseJsonV510]]
)

case class AtmsJsonV510(atms : List[AtmJsonV510])

case class ProductAttributeJsonV510(
                                     name: String,
                                     `type`: String,
                                     value: String,
                                     is_active: Option[Boolean]
                                   )
case class ProductAttributeResponseJsonV510(
                                             bank_id: String,
                                             product_code: String,
                                             product_attribute_id: String,
                                             name: String,
                                             `type`: String,
                                             value: String,
                                             is_active: Option[Boolean]
                                           )
case class ProductAttributeResponseWithoutBankIdJsonV510(
                                                          product_code: String,
                                                          product_attribute_id: String,
                                                          name: String,
                                                          `type`: String,
                                                          value: String,
                                                          is_active: Option[Boolean]
                                                        )

case class AtmAttributeJsonV510(
                                name: String,
                                `type`: String,
                                value: String,
                                is_active: Option[Boolean])

case class AtmAttributeResponseJsonV510(
                                        bank_id: String,
                                        atm_id: String,
                                        atm_attribute_id: String,
                                        name: String,
                                        `type`: String,
                                        value: String,
                                        is_active: Option[Boolean]
                                      )
case class AtmAttributesResponseJsonV510(atm_attributes: List[AtmAttributeResponseJsonV510])

case class UserAttributeResponseJsonV510(
  user_attribute_id: String,
  name: String,
  `type`: String,
  value: String,
  is_personal: Boolean,
  insert_date: Date
)

case class UserAttributeJsonV510(
  name: String,
  `type`: String,
  value: String
)

case class UserAttributesResponseJsonV510(
  user_attributes: List[UserAttributeResponseJsonV510]
)

case class CustomerIdJson(id: String)
case class AgentJson(
  id: String,
  name:String
)

case class PostAgentJsonV510(
  legal_name: String,
  mobile_phone_number: String,
  agent_number: String,
  currency: String
)

case class PutAgentJsonV510(
  is_pending_agent: Boolean,
  is_confirmed_agent: Boolean
)

case class AgentJsonV510(
  agent_id: String,
  bank_id: String,
  legal_name: String,
  mobile_phone_number: String,
  agent_number: String,
  currency: String,
  is_confirmed_agent: Boolean,
  is_pending_agent: Boolean
)

case class MinimalAgentJsonV510(
  agent_id: String,
  legal_name: String,
  agent_number: String,
)
case class MinimalAgentsJsonV510(
  agents: List[MinimalAgentJsonV510]
)

case class CustomersIdsJsonV510(customers: List[CustomerIdJson])

case class PostCustomerLegalNameJsonV510(legal_name: String)

case class MetricJsonV510(
                       user_id: String,
                       url: String,
                       date: Date,
                       user_name: String,
                       app_name: String,
                       developer_email: String,
                       implemented_by_partial_function: String,
                       implemented_in_version: String,
                       consumer_id: String,
                       verb: String,
                       correlation_id: String,
                       duration: Long,
                       source_ip: String,
                       target_ip: String,
                       response_body: JValue
                     )
case class MetricsJsonV510(metrics: List[MetricJsonV510])


case class ConsumerJwtPostJsonV510(jwt: String)
case class ConsumerPostJsonV510(app_name: Option[String],
                                app_type: Option[String],
                                description: String,
                                developer_email: Option[String],
                                redirect_url: Option[String],
                               )
case class ConsumerJsonV510(consumer_id: String,
                            consumer_key: String,
                            app_name: String,
                            app_type: String,
                            description: String,
                            developer_email: String,
                            company: String,
                            redirect_url: String,
                            certificate_pem: String,
                            certificate_info: Option[CertificateInfoJsonV510],
                            created_by_user: ResourceUserJSON,
                            enabled: Boolean,
                            created: Date,
                            logo_url: Option[String]
                           )
case class MyConsumerJsonV510(consumer_id: String,
                            consumer_key: String,
                            consumer_secret: String,
                            app_name: String,
                            app_type: String,
                            description: String,
                            developer_email: String,
                            company: String,
                            redirect_url: String,
                            certificate_pem: String,
                            certificate_info: Option[CertificateInfoJsonV510],
                            created_by_user: ResourceUserJSON,
                            enabled: Boolean,
                            created: Date,
                            logo_url: Option[String]
                           )
case class ConsumerJsonOnlyForPostResponseV510(consumer_id: String,
                            consumer_key: String,
                            consumer_secret: String,
                            app_name: String,
                            app_type: String,
                            description: String,
                            developer_email: String,
                            company: String,
                            redirect_url: String,
                            certificate_pem: String,
                            certificate_info: Option[CertificateInfoJsonV510],
                            created_by_user: ResourceUserJSON,
                            enabled: Boolean,
                            created: Date,
                            logo_url: Option[String]
                           )

case class ConsumersJsonV510(
  consumers : List[ConsumerJsonV510]
)
case class PostCreateUserAccountAccessJsonV510(username: String, provider:String, view_id:String)

case class PostAccountAccessJsonV510(user_id: String, view_id: String)

case class CreateConsumerRequestJsonV510(
  app_name: String,
  app_type: String,
  description: String,
  developer_email: String,
  company: String,
  redirect_url: String,
  enabled: Boolean,
  client_certificate: Option[String],
  logo_url: Option[String]
)

case class CreateCustomViewJson(
  name: String,
  description: String,
  metadata_view: String,
  is_public: Boolean,
  which_alias_to_use: String,
  hide_metadata_if_alias_used: Boolean,
  allowed_permissions : List[String],
) {
  def toCreateViewJson = CreateViewJson(
    name: String,
    description: String,
    metadata_view: String,
    is_public: Boolean,
    which_alias_to_use: String,
    hide_metadata_if_alias_used: Boolean,
    allowed_actions = allowed_permissions,
  )
}

case class UpdateCustomViewJson(
  description: String,
  metadata_view: String,
  is_public: Boolean,
  which_alias_to_use: String,
  hide_metadata_if_alias_used: Boolean,
  allowed_permissions: List[String]
) {
  def toUpdateViewJson = UpdateViewJSON(
    description: String,
    metadata_view: String,
    is_public: Boolean,
    is_firehose= None,
    which_alias_to_use: String,
    hide_metadata_if_alias_used: Boolean,
    allowed_actions = allowed_permissions
  )
}

case class CustomViewJsonV510(
  id: String,
  name: String,
  description: String,
  metadata_view: String,
  is_public: Boolean,
  alias: String,
  hide_metadata_if_alias_used: Boolean,
  allowed_permissions: List[String]
)

case class ConsentRequestFromAccountJson(
  bank_routing: BankRoutingJsonV121,
  account_routing: AccountRoutingJsonV121,
  branch_routing: BranchRoutingJsonV141
)

case class ConsentRequestToAccountJson(
  counterparty_name: String,
  bank_routing: BankRoutingJsonV121,
  account_routing: AccountRoutingJsonV121,
  branch_routing: BranchRoutingJsonV141,
  limit: PostCounterpartyLimitV510
)

case class CreateViewPermissionJson(
  permission_name: String,
  extra_data: Option[List[String]]
)

case class PostVRPConsentRequestJsonInternalV510(
  consent_type: String,
  from_account: ConsentRequestFromAccountJson,
  to_account: ConsentRequestToAccountJson,
  email: Option[String],
  phone_number: Option[String],
  valid_from: Option[Date],
  time_to_live: Option[Long]) {
  def toPostConsentRequestJsonV500 = {
    PostConsentRequestJsonV500(
      everything = false,
      bank_id = Some(from_account.bank_routing.address),
      account_access = Nil,
      entitlements = None,
      consumer_id = None,
      email = email,
      phone_number = phone_number,
      valid_from = valid_from,
      time_to_live = time_to_live
    )
  }
}

case class PostVRPConsentRequestJsonV510(
  from_account:ConsentRequestFromAccountJson,
  to_account:ConsentRequestToAccountJson,
  email: Option[String],
  phone_number: Option[String],
  valid_from: Option[Date],
  time_to_live: Option[Long]
)

case class APITags(
  tags : List[String]
)

case class ConsumerLogoUrlJson(
  logo_url: String
)
case class ConsumerCertificateJson(
  certificate: String
)
case class ConsumerNameJson(app_name: String)

case class TransactionRequestJsonV510(
  transaction_request_id: String,
  transaction_request_type: String,
  from: TransactionRequestAccountJsonV140,
  details: TransactionRequestBodyAllTypes,
  transaction_ids: List[String],
  status: String,
  start_date: Date,
  end_date: Date,
  challenge: ChallengeJsonV140,
  charge : TransactionRequestChargeJsonV200,
  attributes: List[TransactionRequestAttributeJsonV400]
)

case class TransactionRequestsJsonV510(
  transaction_requests : List[TransactionRequestJsonV510]
)

case class PostTransactionRequestStatusJsonV510(status: String)
case class TransactionRequestStatusJsonV510(transaction_request_id: String, status: String)

case class SyncExternalUserJson(user_id: String)

case class UserValidatedJson(is_validated: Boolean)

case class UserWithNamesJsonV510(
    user_id: String,
    email: String,
    provider_id: String,
    provider: String,
    username: String,
    first_name: String,
    last_name: String,
    entitlements: EntitlementJSONs,
    views: Option[ViewsJSON300],
    agreements: Option[List[UserAgreementJson]],
    is_deleted: Boolean,
    last_marketing_agreement_signed_date: Option[Date],
    is_locked: Boolean
)


case class BankAccountBalanceRequestJsonV510(
  balance_type: String,
  balance_amount: String
)

case class BankAccountBalanceResponseJsonV510(
  bank_id: String,
  account_id: String,
  balance_id: String,
  balance_type: String,
  balance_amount: String
)

case class BankAccountBalancesJsonV510(
  balances: List[BankAccountBalanceResponseJsonV510]
)
case class ViewPermissionJson(
  view_id: String,
  permission_name:String,
  extra_data: Option[List[String]]
)

case class CallLimitJson510(
                             rate_limiting_id: String,
                             from_date: Date,
                             to_date: Date,
                             per_second_call_limit : String,
                             per_minute_call_limit : String,
                             per_hour_call_limit : String,
                             per_day_call_limit : String,
                             per_week_call_limit : String,
                             per_month_call_limit : String,
                             created_at : Date,
                             updated_at : Date
                           )
case class CallLimitsJson510(limits: List[CallLimitJson510])

object JSONFactory510 extends CustomJsonFormats with MdcLoggable {

  def createTransactionRequestJson(tr : TransactionRequest, transactionRequestAttributes: List[TransactionRequestAttributeTrait] ) : TransactionRequestJsonV510 = {
    TransactionRequestJsonV510(
      transaction_request_id = stringOrNull(tr.id.value),
      transaction_request_type = stringOrNull(tr.`type`),
      from = try{TransactionRequestAccountJsonV140 (
        bank_id = stringOrNull(tr.from.bank_id),
        account_id = stringOrNull(tr.from.account_id)
      )} catch {case _ : Throwable => null},
      details = try{tr.body} catch {case _ : Throwable => null},
      transaction_ids = tr.transaction_ids::Nil,
      status = stringOrNull(tr.status),
      start_date = tr.start_date,
      end_date = tr.end_date,
      // Some (mapped) data might not have the challenge. TODO Make this nicer
      challenge = {
        try {ChallengeJsonV140 (id = stringOrNull(tr.challenge.id), allowed_attempts = tr.challenge.allowed_attempts, challenge_type = stringOrNull(tr.challenge.challenge_type))}
          // catch { case _ : Throwable => ChallengeJSON (id = "", allowed_attempts = 0, challenge_type = "")}
        catch { case _ : Throwable => null}
      },
      charge = try {TransactionRequestChargeJsonV200 (summary = stringOrNull(tr.charge.summary),
        value = AmountOfMoneyJsonV121(currency = stringOrNull(tr.charge.value.currency),
          amount = stringOrNull(tr.charge.value.amount))
      )} catch {case _ : Throwable => null},
      attributes = transactionRequestAttributes.filter(_.transactionRequestId==tr.id).map(transactionRequestAttribute => TransactionRequestAttributeJsonV400(
        transactionRequestAttribute.name,
        transactionRequestAttribute.attributeType.toString,
        transactionRequestAttribute.value
      ))
    )
  }

  def createTransactionRequestJSONs(transactionRequests : List[TransactionRequest], transactionRequestAttributes: List[TransactionRequestAttributeTrait]) : TransactionRequestsJsonV510 = {
    TransactionRequestsJsonV510(
      transactionRequests.map(
        transactionRequest =>
          createTransactionRequestJson(transactionRequest, transactionRequestAttributes)
      ))
  }

  def createViewJson(view: View): CustomViewJsonV510 = {
    val alias =
      if (view.usePublicAliasIfOneExists)
        "public"
      else if (view.usePrivateAliasIfOneExists)
        "private"
      else
        ""
    CustomViewJsonV510(
      id = view.viewId.value,
      name = stringOrNull(view.name),
      description = stringOrNull(view.description),
      metadata_view = view.metadataView,
      is_public = view.isPublic,
      alias = alias,
      hide_metadata_if_alias_used = view.hideOtherAccountMetadataIfAlias,
      allowed_permissions = view.asInstanceOf[ViewDefinition].allowed_actions.toList
    )
  }
  def createCustomersIds(customers :  List[Customer]): CustomersIdsJsonV510 =
    CustomersIdsJsonV510(customers.map(x => CustomerIdJson(x.customerId)))

  def waitingForGodot(sleep: Long): WaitingForGodotJsonV510 = WaitingForGodotJsonV510(sleep)

  def createAtmsJsonV510(atmAndAttributesTupleList: List[(AtmT, List[AtmAttributeTrait])] ): AtmsJsonV510 = {
    AtmsJsonV510(atmAndAttributesTupleList.map(
      atmAndAttributesTuple =>
        createAtmJsonV510(atmAndAttributesTuple._1,atmAndAttributesTuple._2)
    ))
  }

  def createAtmJsonV510(atm: AtmT, atmAttributes:List[AtmAttributeTrait]): AtmJsonV510 = {
    AtmJsonV510(
      id = Some(atm.atmId.value),
      bank_id = atm.bankId.value,
      name = atm.name,
      AddressJsonV300(atm.address.line1,
        atm.address.line2,
        atm.address.line3,
        atm.address.city,
        atm.address.county.getOrElse(""),
        atm.address.state,
        atm.address.postCode,
        atm.address.countryCode),
      createLocationJson(atm.location),
      createMetaJson(atm.meta),
      monday = OpeningTimesV300(
        opening_time = atm.OpeningTimeOnMonday.getOrElse(""),
        closing_time = atm.ClosingTimeOnMonday.getOrElse("")),
      tuesday = OpeningTimesV300(
        opening_time = atm.OpeningTimeOnTuesday.getOrElse(""),
        closing_time = atm.ClosingTimeOnTuesday.getOrElse("")),
      wednesday = OpeningTimesV300(
        opening_time = atm.OpeningTimeOnWednesday.getOrElse(""),
        closing_time = atm.ClosingTimeOnWednesday.getOrElse("")),
      thursday = OpeningTimesV300(
        opening_time = atm.OpeningTimeOnThursday.getOrElse(""),
        closing_time = atm.ClosingTimeOnThursday.getOrElse("")),
      friday = OpeningTimesV300(
        opening_time = atm.OpeningTimeOnFriday.getOrElse(""),
        closing_time = atm.ClosingTimeOnFriday.getOrElse("")),
      saturday = OpeningTimesV300(
        opening_time = atm.OpeningTimeOnSaturday.getOrElse(""),
        closing_time = atm.ClosingTimeOnSaturday.getOrElse("")),
      sunday = OpeningTimesV300(
        opening_time = atm.OpeningTimeOnSunday.getOrElse(""),
        closing_time = atm.ClosingTimeOnSunday.getOrElse("")),
      is_accessible = atm.isAccessible.map(_.toString).getOrElse(""),
      located_at = atm.locatedAt.getOrElse(""),
      more_info = atm.moreInfo.getOrElse(""),
      has_deposit_capability = atm.hasDepositCapability.map(_.toString).getOrElse(""),
      supported_languages = atm.supportedLanguages.getOrElse(Nil),
      services = atm.services.getOrElse(Nil),
      accessibility_features = atm.accessibilityFeatures.getOrElse(Nil),
      supported_currencies = atm.supportedCurrencies.getOrElse(Nil),
      notes = atm.notes.getOrElse(Nil),
      location_categories = atm.locationCategories.getOrElse(Nil),
      minimum_withdrawal = atm.minimumWithdrawal.getOrElse(""),
      branch_identification = atm.branchIdentification.getOrElse(""),
      site_identification = atm.siteIdentification.getOrElse(""),
      site_name = atm.siteName.getOrElse(""),
      cash_withdrawal_national_fee = atm.cashWithdrawalNationalFee.getOrElse(""),
      cash_withdrawal_international_fee = atm.cashWithdrawalInternationalFee.getOrElse(""),
      balance_inquiry_fee = atm.balanceInquiryFee.getOrElse(""),
      atm_type = atm.atmType.getOrElse(""),
      phone = atm.phone.getOrElse(""),
      attributes = Some(atmAttributes.map(createAtmAttributeJson))
    )
  }

  def transformToAtmFromV510(postAtmJsonV510: PostAtmJsonV510): Atm = {
    val json = AtmJsonV510(
      id = postAtmJsonV510.id,
      bank_id = postAtmJsonV510.bank_id,
      name = postAtmJsonV510.name,
      address = postAtmJsonV510.address,
      location = postAtmJsonV510.location,
      meta = postAtmJsonV510.meta,
      monday = postAtmJsonV510.monday,
      tuesday = postAtmJsonV510.tuesday,
      wednesday = postAtmJsonV510.wednesday,
      thursday = postAtmJsonV510.thursday,
      friday = postAtmJsonV510.friday,
      saturday = postAtmJsonV510.saturday,
      sunday = postAtmJsonV510.sunday,
      is_accessible = postAtmJsonV510.is_accessible,
      located_at = postAtmJsonV510.located_at,
      more_info = postAtmJsonV510.more_info,
      has_deposit_capability = postAtmJsonV510.has_deposit_capability,
      supported_languages = postAtmJsonV510.supported_languages,
      services = postAtmJsonV510.services,
      accessibility_features =postAtmJsonV510.accessibility_features,
      supported_currencies = postAtmJsonV510.supported_currencies,
      notes = postAtmJsonV510.notes,
      location_categories = postAtmJsonV510.location_categories,
      minimum_withdrawal = postAtmJsonV510.minimum_withdrawal,
      branch_identification = postAtmJsonV510.branch_identification,
      site_identification = postAtmJsonV510.site_identification,
      site_name = postAtmJsonV510.site_name,
      cash_withdrawal_national_fee = postAtmJsonV510.cash_withdrawal_national_fee,
      cash_withdrawal_international_fee = postAtmJsonV510.cash_withdrawal_international_fee,
      balance_inquiry_fee = postAtmJsonV510.balance_inquiry_fee,
      atm_type = postAtmJsonV510.atm_type,
      phone = postAtmJsonV510.phone,
      attributes = None
    )
    transformToAtmFromV510(json)
  }
  def transformToAtmFromV510(atmJsonV510: AtmJsonV510): Atm = {
    val address: Address = transformToAddressFromV300(atmJsonV510.address) // Note the address in V220 is V140
    val location: Location = transformToLocationFromV140(atmJsonV510.location) // Note the location is V140
    val meta: Meta = transformToMetaFromV140(atmJsonV510.meta) // Note the meta  is V140
    val isAccessible: Boolean = Try(atmJsonV510.is_accessible.toBoolean).getOrElse(false)
    val hdc: Boolean = Try(atmJsonV510.has_deposit_capability.toBoolean).getOrElse(false)

    Atm(
      atmId = AtmId(atmJsonV510.id.getOrElse("")),
      bankId = BankId(atmJsonV510.bank_id),
      name = atmJsonV510.name,
      address = address,
      location = location,
      meta = meta,
      OpeningTimeOnMonday = Some(atmJsonV510.monday.opening_time),
      ClosingTimeOnMonday = Some(atmJsonV510.monday.closing_time),

      OpeningTimeOnTuesday = Some(atmJsonV510.tuesday.opening_time),
      ClosingTimeOnTuesday = Some(atmJsonV510.tuesday.closing_time),

      OpeningTimeOnWednesday = Some(atmJsonV510.wednesday.opening_time),
      ClosingTimeOnWednesday = Some(atmJsonV510.wednesday.closing_time),

      OpeningTimeOnThursday = Some(atmJsonV510.thursday.opening_time),
      ClosingTimeOnThursday = Some(atmJsonV510.thursday.closing_time),

      OpeningTimeOnFriday = Some(atmJsonV510.friday.opening_time),
      ClosingTimeOnFriday = Some(atmJsonV510.friday.closing_time),

      OpeningTimeOnSaturday = Some(atmJsonV510.saturday.opening_time),
      ClosingTimeOnSaturday = Some(atmJsonV510.saturday.closing_time),

      OpeningTimeOnSunday = Some(atmJsonV510.sunday.opening_time),
      ClosingTimeOnSunday = Some(atmJsonV510.sunday.closing_time),
      // Easy access for people who use wheelchairs etc. true or false ""=Unknown
      isAccessible = Some(isAccessible),
      locatedAt = Some(atmJsonV510.located_at),
      moreInfo = Some(atmJsonV510.more_info),
      hasDepositCapability = Some(hdc),

      supportedLanguages = Some(atmJsonV510.supported_languages),
      services = Some(atmJsonV510.services),
      accessibilityFeatures = Some(atmJsonV510.accessibility_features),
      supportedCurrencies = Some(atmJsonV510.supported_currencies),
      notes = Some(atmJsonV510.notes),
      minimumWithdrawal = Some(atmJsonV510.minimum_withdrawal),
      branchIdentification = Some(atmJsonV510.branch_identification),
      locationCategories = Some(atmJsonV510.location_categories),
      siteIdentification = Some(atmJsonV510.site_identification),
      siteName = Some(atmJsonV510.site_name),
      cashWithdrawalNationalFee = Some(atmJsonV510.cash_withdrawal_national_fee),
      cashWithdrawalInternationalFee = Some(atmJsonV510.cash_withdrawal_international_fee),
      balanceInquiryFee = Some(atmJsonV510.balance_inquiry_fee),
      atmType = Some(atmJsonV510.atm_type),
      phone = Some(atmJsonV510.phone)
    )
  }

  def getCustomViewNamesCheck(views: List[ViewDefinition]): CheckSystemIntegrityJsonV510 = {
    val success = views.size == 0
    val debugInfo = if(success) None else Some(s"Incorrect custom views: ${views.map(_.viewId.value).mkString(",")}")
    CheckSystemIntegrityJsonV510(
      success = success,
      debug_info = debugInfo
    )
  }
  def getSystemViewNamesCheck(views: List[ViewDefinition]): CheckSystemIntegrityJsonV510 = {
    val success = views.size == 0
    val debugInfo = if(success) None else Some(s"Incorrect system views: ${views.map(_.viewId.value).mkString(",")}")
    CheckSystemIntegrityJsonV510(
      success = success,
      debug_info = debugInfo
    )
  }
  def getAccountAccessUniqueIndexCheck(groupedRows: Map[String, List[AccountAccess]]): CheckSystemIntegrityJsonV510 = {
    val success = groupedRows.size == 0
    val debugInfo = if(success) None else Some(s"Incorrect system views: ${groupedRows.map(_._1).mkString(",")}")
    CheckSystemIntegrityJsonV510(
      success = success,
      debug_info = debugInfo
    )
  }
  def getSensibleCurrenciesCheck(bankCurrencies: List[String], accountCurrencies: List[String]): CheckSystemIntegrityJsonV510 = {
    val incorrectCurrencies: List[String] = bankCurrencies.filterNot(c => accountCurrencies.contains(c))
    val success = incorrectCurrencies.size == 0
    val debugInfo = if(success) None else Some(s"Incorrect currencies: ${incorrectCurrencies.mkString(",")}")
    CheckSystemIntegrityJsonV510(
      success = success,
      debug_info = debugInfo
    )
  }
  def getOrphanedAccountsCheck(orphanedAccounts: List[String]): CheckSystemIntegrityJsonV510 = {
    val success = orphanedAccounts.size == 0
    val debugInfo = if(success) None else Some(s"Orphaned account's ids: ${orphanedAccounts.mkString(",")}")
    CheckSystemIntegrityJsonV510(
      success = success,
      debug_info = debugInfo
    )
  }

  def getConsentInfoJson(consent: MappedConsent): ConsentJsonV510 = {
    val jsonWebTokenAsJValue: Box[ConsentJWT] = JwtUtil.getSignedPayloadAsJson(consent.jsonWebToken).map(parse(_).extractAs[ConsentJWT])
    ConsentJsonV510(
      consent.consentId,
      consent.jsonWebToken,
      consent.status,
      Some(consent.consentRequestId),
      jsonWebTokenAsJValue.map(_.entitlements).toOption,
      consent.consumerId
    )
  }

  def createConsentsInfoJsonV510(consents: List[MappedConsent]): ConsentsInfoJsonV510 = {

    ConsentsInfoJsonV510(
      consents.map { c =>
        ConsentInfoJsonV510(
          consent_reference_id = c.consentReferenceId,
          consent_id = c.consentId,
          consumer_id = c.consumerId,
          created_by_user_id = c.userId,
          status = c.status,
          last_action_date =
            if (c.lastActionDate != null) new SimpleDateFormat(DateWithDay).format(c.lastActionDate) else null,
          last_usage_date =
            if (c.usesSoFarTodayCounterUpdatedAt != null) new SimpleDateFormat(DateWithSeconds).format(c.usesSoFarTodayCounterUpdatedAt) else null,
          jwt = c.jsonWebToken,
          jwt_payload = null,
          api_standard = c.apiStandard,
          api_version = c.apiVersion,
          jwt_expires_at = null
        )
      }
    )
  }

  def createConsentsJsonV510(consents: List[MappedConsent], totalPages: Long): ConsentsJsonV510 = {
    // Temporary cache (cleared after function ends)
    val cache = scala.collection.mutable.HashMap.empty[String, Box[User]]

    // Cached lookup
    def getUserCached(userId: String): Box[User] = {
      cache.getOrElseUpdate(userId, Users.users.vend.getUserByUserId(userId))
    }
    ConsentsJsonV510(
      number_of_rows = totalPages,
      consents = consents.map { c =>
        val jwtPayload = JwtUtil
          .getSignedPayloadAsJson(c.jsonWebToken)
          .flatMap { payload =>
            Try(parse(payload).extractAs[ConsentJWT]).recover {
              case e: MappingException =>
                logger.warn(s"Invalid JWT payload: ${e.getMessage}")
                null
            }.toOption
          }.toOption

        AllConsentJsonV510(
          consent_reference_id = c.consentReferenceId,
          consumer_id = c.consumerId,
          created_by_user_id = c.userId,
          provider = getUserCached(c.userId).map(_.provider).orElse(Some(null)), // cached version
          provider_id = getUserCached(c.userId).map(_.idGivenByProvider).orElse(Some(null)), // cached version
          status = c.status,
          last_action_date = if (c.lastActionDate != null) new SimpleDateFormat(DateWithDay).format(c.lastActionDate) else null,
          last_usage_date = if (c.usesSoFarTodayCounterUpdatedAt != null) new SimpleDateFormat(DateWithSeconds).format(c.usesSoFarTodayCounterUpdatedAt) else null,
          // null is what the MappingException branch above yields for an unparseable JWT;
          // keep it rather than collapsing it to Empty, so the rendered field does not change.
          jwt_payload = jwtPayload.map(j => if (j == null) null else ConsentJWTV510.fromConsentJWT(j)),
          frequency_per_day = if(c.apiStandard == ConstantsBG.berlinGroupVersion1.apiStandard) Some(c.frequencyPerDay) else None,
          remaining_requests = if(c.apiStandard == ConstantsBG.berlinGroupVersion1.apiStandard) Some(c.frequencyPerDay - c.usesSoFarTodayCounter) else None,
          api_standard = c.apiStandard,
          api_version = c.apiVersion,
          note = c.note
        )
      }
    )
  }

  def getApiInfoJSON(apiVersion : ApiVersion, apiVersionStatus: String) = {
    val organisation = APIUtil.hostedByOrganisation
    val email = APIUtil.hostedByEmail
    val phone = APIUtil.hostedByPhone
    val organisationWebsite = APIUtil.organisationWebsite
    val hostedBy = new HostedBy400(organisation, email, phone, organisationWebsite)

    val organisationHostedAt = APIUtil.hostedAtOrganisation
    val organisationWebsiteHostedAt = APIUtil.hostedAtOrganisationWebsite
    val hostedAt = HostedAt400(organisationHostedAt, organisationWebsiteHostedAt)

    val organisationEnergySource = APIUtil.energySourceOrganisation
    val organisationWebsiteEnergySource = APIUtil.energySourceOrganisationWebsite
    val energySource = EnergySource400(organisationEnergySource, organisationWebsiteEnergySource)

    val connector = code.api.Constant.CONNECTOR.openOrThrowException(s"$MandatoryPropertyIsNotSet. The missing prop is `connector` ")
    val resourceDocsRequiresRole = APIUtil.resourceDocsRequiresRole

    APIInfoJsonV510(
      version = apiVersion.vDottedApiVersion,
      version_status = apiVersionStatus,
      git_commit = gitCommit,
      connector = connector,
      hostname = Constant.HostName,
      stage = System.getProperty("run.mode"),
      local_identity_provider = Constant.localIdentityProvider,
      hosted_by = hostedBy,
      hosted_at = hostedAt,
      energy_source = energySource,
      resource_docs_requires_role = resourceDocsRequiresRole
    )
  }

  def createAtmAttributeJson(atmAttribute: AtmAttributeTrait): AtmAttributeResponseJsonV510 =
    AtmAttributeResponseJsonV510(
      bank_id = atmAttribute.bankId.value,
      atm_id = atmAttribute.atmId.value,
      atm_attribute_id = atmAttribute.atmAttributeId,
      name = atmAttribute.name,
      `type` = atmAttribute.attributeType.toString,
      value = atmAttribute.value,
      is_active = atmAttribute.isActive
    )

  def createAtmAttributesJson(atmAttributes: List[AtmAttributeTrait]): AtmAttributesResponseJsonV510 =
    AtmAttributesResponseJsonV510(atmAttributes.map(createAtmAttributeJson))

  def createUserAttributeJson(userAttribute: UserAttribute): UserAttributeResponseJsonV510 = {
    UserAttributeResponseJsonV510(
      user_attribute_id = userAttribute.userAttributeId,
      name = userAttribute.name,
      `type` = userAttribute.attributeType.toString,
      value = userAttribute.value,
      insert_date = userAttribute.insertDate,
      is_personal = userAttribute.isPersonal
    )
  }

  def getSyncedUser(user :  User): SyncExternalUserJson = {
    SyncExternalUserJson(user.userId)
  }

  def createUserAttributesJson(userAttribute: List[UserAttribute]): UserAttributesResponseJsonV510 = {
    UserAttributesResponseJsonV510(userAttribute.map(createUserAttributeJson))
  }

  def createRegulatedEntityJson(entity: RegulatedEntityTrait): RegulatedEntityJsonV510 = {
    RegulatedEntityJsonV510(
      entity_id = entity.entityId,
      certificate_authority_ca_owner_id = entity.certificateAuthorityCaOwnerId,
      entity_certificate_public_key = entity.entityCertificatePublicKey,
      entity_name = entity.entityName,
      entity_code = entity.entityCode,
      entity_type = entity.entityType,
      entity_address = entity.entityAddress,
      entity_town_city = entity.entityTownCity,
      entity_post_code = entity.entityPostCode,
      entity_country = entity.entityCountry,
      entity_web_site = entity.entityWebSite,
      services = json.parse(entity.services),
      attributes = entity.attributes
    )
  }
  def createRegulatedEntitiesJson(entities: List[RegulatedEntityTrait]): RegulatedEntitiesJsonV510 = {
    RegulatedEntitiesJsonV510(entities.map(createRegulatedEntityJson))
  }

  def createMetricJson(metric: APIMetric): MetricJsonV510 = {
    MetricJsonV510(
      user_id = metric.getUserId(),
      user_name = metric.getUserName(),
      developer_email = metric.getDeveloperEmail(),
      app_name = metric.getAppName(),
      url = metric.getUrl(),
      date = metric.getDate(),
      consumer_id = metric.getConsumerId(),
      verb = metric.getVerb(),
      implemented_in_version = metric.getImplementedInVersion(),
      implemented_by_partial_function = metric.getImplementedByPartialFunction(),
      correlation_id = metric.getCorrelationId(),
      duration = metric.getDuration(),
      source_ip = metric.getSourceIp(),
      target_ip = metric.getTargetIp(),
      response_body = parseOpt(metric.getResponseBody()).getOrElse(JString("Not enabled"))
    )
  }

  def createMetricsJson(metrics: List[APIMetric]): MetricsJsonV510 = {
    MetricsJsonV510(metrics.map(createMetricJson))
  }

  def createConsumerJSON(c: Consumer, certificateInfo: Option[CertificateInfoJsonV510] = None): ConsumerJsonV510 = {

    // consumer.createdbyuserid is nullable and reads back as null, as MappedString did. This
    // used to call .toString() on the Mapper FIELD, whose toString maps null to "" - now it
    // is a raw String, so the same call threw. "" reproduces the old lookup, which found none.
    val resourceUserJSON = Users.users.vend.getUserByUserId(Option(c.createdByUserId).getOrElse("")) match {
      case Full(resourceUser) => ResourceUserJSON(
        user_id = resourceUser.userId,
        email = resourceUser.emailAddress,
        provider_id = resourceUser.idGivenByProvider,
        provider = resourceUser.provider,
        username = resourceUser.name
      )
      case _ => null
    }

    ConsumerJsonV510(
      consumer_id = c.consumerId,
      consumer_key = c.key,
      app_name = c.name,
      // consumer.apptype is nullable too, and the same .toString() on a raw String throws.
      // No row in the reference data holds NULL there today, which is the only reason this is
      // latent rather than live - the column allows it and MappedString would have given "".
      app_type = Option(c.appType).getOrElse(""),
      description = c.description,
      developer_email = c.developerEmail,
      company = c.company,
      redirect_url = c.redirectURL,
      certificate_pem = c.clientCertificate,
      certificate_info = certificateInfo,
      created_by_user = resourceUserJSON,
      enabled = c.isActive,
      created = c.createdAt,
      logo_url =  if (c.logoUrl == null || c.logoUrl.isEmpty ) null else Some(c.logoUrl)
    )
  }
  def createMyConsumerJSON(c: Consumer, certificateInfo: Option[CertificateInfoJsonV510] = None): MyConsumerJsonV510 = {

    // consumer.createdbyuserid is nullable and reads back as null, as MappedString did. This
    // used to call .toString() on the Mapper FIELD, whose toString maps null to "" - now it
    // is a raw String, so the same call threw. "" reproduces the old lookup, which found none.
    val resourceUserJSON = Users.users.vend.getUserByUserId(Option(c.createdByUserId).getOrElse("")) match {
      case Full(resourceUser) => ResourceUserJSON(
        user_id = resourceUser.userId,
        email = resourceUser.emailAddress,
        provider_id = resourceUser.idGivenByProvider,
        provider = resourceUser.provider,
        username = resourceUser.name
      )
      case _ => null
    }

    MyConsumerJsonV510(
      consumer_id = c.consumerId,
      consumer_key = c.key,
      consumer_secret = c.secret,
      app_name = c.name,
      // consumer.apptype is nullable too, and the same .toString() on a raw String throws.
      // No row in the reference data holds NULL there today, which is the only reason this is
      // latent rather than live - the column allows it and MappedString would have given "".
      app_type = Option(c.appType).getOrElse(""),
      description = c.description,
      developer_email = c.developerEmail,
      company = c.company,
      redirect_url = c.redirectURL,
      certificate_pem = c.clientCertificate,
      certificate_info = certificateInfo,
      created_by_user = resourceUserJSON,
      enabled = c.isActive,
      created = c.createdAt,
      logo_url =  if (c.logoUrl == null || c.logoUrl.isEmpty ) null else Some(c.logoUrl)
    )
  }
  def createConsumerJsonOnlyForPostResponseV510(c: Consumer, certificateInfo: Option[CertificateInfoJsonV510] = None): ConsumerJsonOnlyForPostResponseV510 = {

    // consumer.createdbyuserid is nullable and reads back as null, as MappedString did. This
    // used to call .toString() on the Mapper FIELD, whose toString maps null to "" - now it
    // is a raw String, so the same call threw. "" reproduces the old lookup, which found none.
    val resourceUserJSON = Users.users.vend.getUserByUserId(Option(c.createdByUserId).getOrElse("")) match {
      case Full(resourceUser) => ResourceUserJSON(
        user_id = resourceUser.userId,
        email = resourceUser.emailAddress,
        provider_id = resourceUser.idGivenByProvider,
        provider = resourceUser.provider,
        username = resourceUser.name
      )
      case _ => null
    }

    ConsumerJsonOnlyForPostResponseV510(
      consumer_id = c.consumerId,
      consumer_key = c.key,
      consumer_secret = c.secret,
      app_name = c.name,
      // consumer.apptype is nullable too, and the same .toString() on a raw String throws.
      // No row in the reference data holds NULL there today, which is the only reason this is
      // latent rather than live - the column allows it and MappedString would have given "".
      app_type = Option(c.appType).getOrElse(""),
      description = c.description,
      developer_email = c.developerEmail,
      company = c.company,
      redirect_url = c.redirectURL,
      certificate_pem = c.clientCertificate,
      certificate_info = certificateInfo,
      created_by_user = resourceUserJSON,
      enabled = c.isActive,
      created = c.createdAt,
      logo_url =  if (c.logoUrl == null || c.logoUrl.isEmpty ) null else Some(c.logoUrl)
    )
  }

  def createRedactedConsumerJSON(c: Consumer): ConsumerJsonV510 =
    createConsumerJSON(c).copy(consumer_key = code.api.util.APIUtil.redactConsumerKey(c.key))

  def createConsumersJson(consumers:List[Consumer]) = {
    ConsumersJsonV510(consumers.map(createRedactedConsumerJSON))
  }

  def createAgentJson(agent: Agent, bankAccount: BankAccount): AgentJsonV510 = {
    AgentJsonV510(
      agent_id =  agent.agentId,
      bank_id =  agent.bankId,
      legal_name = agent.legalName,
      mobile_phone_number = agent.mobileNumber,
      agent_number = agent.number,
      currency = bankAccount.currency,
      is_confirmed_agent = agent.isConfirmedAgent,
      is_pending_agent = agent.isPendingAgent
    )
  }

  def createViewPermissionJson(viewPermission: ViewPermission): ViewPermissionJson = {
    val value = viewPermission.extraData.orNull
    ViewPermissionJson(
      viewPermission.viewId,
      viewPermission.permission,
      if(value == null || value.isEmpty) None else Some(value.split(",").toList)
    )
  }

  def createMinimalAgentsJson(agents: List[Agent]): MinimalAgentsJsonV510 = {
    MinimalAgentsJsonV510(
      agents
        .filter(_.isConfirmedAgent == true)
        .map(agent => MinimalAgentJsonV510(
          agent_id = agent.agentId,
          legal_name = agent.legalName,
          agent_number = agent.number
        )))
  }

  def createRegulatedEntityAttributeJson(attribute: RegulatedEntityAttributeTrait): RegulatedEntityAttributeResponseJsonV510 = {
    RegulatedEntityAttributeResponseJsonV510(
      regulated_entity_id = attribute.regulatedEntityId.value,
      regulated_entity_attribute_id = attribute.regulatedEntityAttributeId,
      name = attribute.name,
      attribute_type = attribute.attributeType.toString,
      value = attribute.value,
      is_active = attribute.isActive
    )
  }


  def createRegulatedEntityAttributesJson(attributes: List[RegulatedEntityAttributeTrait]): RegulatedEntityAttributesJsonV510 = {
    // Implement the logic to convert the attributes to the desired JSON format
    RegulatedEntityAttributesJsonV510(
      attributes.map(createRegulatedEntityAttributeJson)
    )
  }

  def createBankAccountBalanceJson(balance: BankAccountBalanceTrait): BankAccountBalanceResponseJsonV510 = {
    BankAccountBalanceResponseJsonV510(
      bank_id = balance.bankId.value,
      account_id = balance.accountId.value,
      balance_id = balance.balanceId.value,
      balance_type = balance.balanceType,
      balance_amount = balance.balanceAmount.toString
    )
  }

  def createBankAccountBalancesJson(balances: List[BankAccountBalanceTrait]): BankAccountBalancesJsonV510 = {
    BankAccountBalancesJsonV510(
      balances.map(createBankAccountBalanceJson)
    )
  }

  def createCallLimitJson(rateLimitings: List[RateLimiting]): CallLimitsJson510 = {
    CallLimitsJson510(
      rateLimitings.map( i =>
        CallLimitJson510(
          rate_limiting_id = i.rateLimitingId,
          from_date = i.fromDate,
          to_date = i.toDate,
          per_second_call_limit = i.perSecondCallLimit.toString,
          per_minute_call_limit = i.perMinuteCallLimit.toString,
          per_hour_call_limit = i.perHourCallLimit.toString,
          per_day_call_limit = i.perDayCallLimit.toString,
          per_week_call_limit = i.perWeekCallLimit.toString,
          per_month_call_limit = i.perMonthCallLimit.toString,
          created_at = i.createdAt,
          updated_at = i.updatedAt,
        )
      )
    )


  }

  def createUserWithNamesJSON(
      user: User,
      firstName: String,
      lastName: String,
      entitlements: List[Entitlement],
      agreements: Option[List[UserAgreement]],
      isLocked: Boolean
  ): UserWithNamesJsonV510 = {
    UserWithNamesJsonV510(
      user_id = user.userId,
      email = user.emailAddress,
      provider_id = user.idGivenByProvider,
      provider = stringOrNull(user.provider),
      username = stringOrNull(user.name),
      first_name = firstName,
      last_name = lastName,
      entitlements = JSONFactory200.createEntitlementJSONs(entitlements),
      views = None,
      agreements = agreements.map(
        _.map(i => UserAgreementJson(`type` = i.agreementType, text = i.agreementText))
      ),
      is_deleted = user.isDeleted.getOrElse(false),
      last_marketing_agreement_signed_date = user.lastMarketingAgreementSignedDate,
      is_locked = isLocked
    )
  }

}

package code.api.v7_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.util.{APIUtil, DoobieUtil}
import doobie.implicits._
import doobie.implicits.javasql._
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.CanGetPolicyStatistics
import code.api.util.ErrorMessages.{AuthenticatedUserIsRequired, InvalidPolicyStatisticsMonths, UserHasMissingRoles}
import code.api.v6_0_0.V600ServerSetup
import code.consent.MappedConsent
import code.entitlement.Entitlement
import code.metrics.{MappedMetric, PolicyStatistics}
import code.model.Consumer
import code.regulatedentities.MappedRegulatedEntityProvider
import com.nimbusds.jose.crypto.MACSigner
import com.nimbusds.jose.{JWSAlgorithm, JWSHeader, JWSObject, Payload}
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.util.Helpers.randomString
import org.json4s.jvalue2extractable
import org.scalatest.Tag

import java.time.{LocalDate, ZoneOffset}
import java.util.Date

/**
 * This suite checks GET /obp/v7.0.0/management/policy-statistics: that it needs its Role, that it
 * refuses bad months, and that it counts calls and consents by participant type, use case and month,
 * leaves out the groups smaller than the minimum, and names no Consumer.
 */
class PolicyStatisticsEndpointTest extends V600ServerSetup {

  def v7_0_0_Request = baseRequest / "obp" / "v7.0.0"

  object VersionOfApi extends Tag(ApiVersion.v7_0_0.toString)
  object ApiEndpoint extends Tag("getPolicyStatistics")

  private def policyStatistics = v7_0_0_Request / "management" / "policy-statistics"

  // A month long ago, so that no other suite's calls or consents fall in it
  private val testMonth = "2001-03"
  private def inTestMonth: Date = Date.from(LocalDate.of(2001, 3, 15).atStartOfDay().toInstant(ZoneOffset.UTC))

  private def withRole[T](body: => T): T = {
    val entitlement = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, CanGetPolicyStatistics.toString)
    try body finally Entitlement.entitlement.vend.deleteEntitlement(entitlement)
  }

  // A consent JWT that grants the given views and Roles; only its claims are read
  private def consentJwt(views: List[String], roles: List[String]): String = {
    val viewsJson = views.map(v => s"""{"bank_id":"b","account_id":"a","view_id":"$v"}""").mkString(",")
    val rolesJson = roles.map(r => s"""{"role_name":"$r","bank_id":""}""").mkString(",")
    val jws = new JWSObject(new JWSHeader(JWSAlgorithm.HS256), new Payload(s"""{"views":[$viewsJson],"entitlements":[$rolesJson]}"""))
    jws.sign(new MACSigner(randomString(40)))
    jws.serialize()
  }

  Feature(s"Get Policy Statistics - GET /obp/v7.0.0/management/policy-statistics - $VersionOfApi") {

    Scenario("anonymous access is 401, and a user without the Role gets 403", ApiEndpoint, VersionOfApi) {
      val anonymous = makeGetRequest(policyStatistics.GET)
      anonymous.code should equal(401)
      anonymous.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
      val noRole = makeGetRequest(policyStatistics.GET <@ (user1))
      noRole.code should equal(403)
      noRole.body.extractAs[ErrorMessage].message should equal(UserHasMissingRoles + CanGetPolicyStatistics)
    }

    Scenario("a badly formed month, months in the wrong order, or a range over 24 months is refused with 400", ApiEndpoint, VersionOfApi) {
      withRole {
        for (params <- List(
          List("from_month" -> "2026-13"),
          List("from_month" -> "2026-05", "to_month" -> "2026-04"),
          List("from_month" -> "2024-01", "to_month" -> "2026-01")
        )) {
          val response = makeGetRequest(policyStatistics.GET <@ (user1) <<? params)
          response.code should equal(400)
          response.body.extractAs[ErrorMessage].message should equal(InvalidPolicyStatisticsMonths)
        }
      }
    }

    Scenario("calls and consents are counted by participant type, use case and month, small groups left out", ApiEndpoint, VersionOfApi) {
      val certificate = "-----BEGIN CERTIFICATE-----POLICY" + randomString(20) + "-----END CERTIFICATE-----"
      val entity = MappedRegulatedEntityProvider.createRegulatedEntity(None, Some(certificate), Some("Policy Test TPP"),
        Some("POLICY-" + randomString(6)), Some("PSD_AISP_POLICY_TEST"), None, None, None, None, None, None)
        .openOrThrowException("test regulated entity could not be created")
      val consumer = Consumer.insert(Consumer(consumerId = APIUtil.generateUUID(),
        key = randomString(40).toLowerCase, secret = randomString(40).toLowerCase,
        name = "policy-statistics-" + randomString(8), description = "policy statistics test",
        isActive = true, clientCertificate = certificate))
      val consumerId = consumer.consumerId

      def call(function: String) = MappedMetric.insert(userId = resourceUser1.userId,
        url = "/policy-statistics-test", date = inTestMonth, duration = 0L, userName = "", appName = "",
        developerEmail = "", consumerId = consumerId, implementedByPartialFunction = function,
        implementedInVersion = "v5.1.0", verb = "GET", httpCode = 200, correlationId = "",
        responseBody = "", sourceIp = "", targetIp = "", apiInstanceId = "", consentReferenceId = "",
        certificateTrust = "", certificateTrustDetail = "")
      // The insert stamps the row with the current time, so the test month is written afterwards
      def consent(jwt: String) = {
        val row = MappedConsent.insert(userId = resourceUser1.userId, consumerId = consumerId, status = "VALID")
        DoobieUtil.runUpdate(sql"""UPDATE mappedconsent SET mjsonwebtoken = $jwt,
              createdat = ${new java.sql.Timestamp(inTestMonth.getTime)}
              WHERE mconsentid = ${row.consentId}""".update.run)
      }

      List.fill(10)(call("getBanks"))
      List.fill(3)(call("noSuchEndpointPolicyStatisticsTest"))
      List.fill(10)(consent(consentJwt(List("ReadAccountsBerlinGroup"), Nil)))
      List.fill(2)(consent(consentJwt(Nil, List("CanGetAnyUser"))))
      try {
        val response = withRole(makeGetRequest(policyStatistics.GET <@ (user1) <<?
          List("from_month" -> testMonth, "to_month" -> testMonth)))
        response.code should equal(200)
        val statistics = response.body.extractAs[PolicyStatisticsJsonV700]
        statistics.minimum_group_size should equal(PolicyStatistics.DefaultMinimumGroupSize)

        Then("the ten calls to getBanks are one group under their licence type and the endpoint's first tag")
        val getBanksTag = APIUtil.allStaticResourceDocs.find(_.partialFunctionName == "getBanks").get.tags.head.tag
        statistics.api_calls should equal(List(PolicyStatisticsGroupJsonV700(testMonth, "PSD_AISP_POLICY_TEST", getBanksTag, 10)))
        And("the three calls to an unknown endpoint are left out")
        statistics.suppressed_api_call_groups should equal(1)

        Then("the ten consents are one group under the view they grant, and the two others are left out")
        statistics.consents should equal(List(PolicyStatisticsGroupJsonV700(testMonth, "PSD_AISP_POLICY_TEST", "ReadAccountsBerlinGroup", 10)))
        statistics.suppressed_consent_groups should equal(1)

        And("the response names no Consumer and no User")
        val body = org.json4s.native.JsonMethods.compact(org.json4s.native.JsonMethods.render(response.body))
        body should not include consumerId
        body should not include resourceUser1.userId
      } finally {
        DoobieUtil.runUpdate(sql"DELETE FROM metric WHERE consumerid = $consumerId".update.run)
        DoobieUtil.runUpdate(sql"DELETE FROM mappedconsent WHERE mconsumerid = $consumerId".update.run)
        DoobieUtil.runUpdate(sql"DELETE FROM consumer WHERE id = ${consumer.id}".update.run)
        MappedRegulatedEntityProvider.deleteRegulatedEntity(entity.entityId)
      }
    }
  }
}

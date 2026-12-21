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
package code.metrics

import code.api.util.{APIUtil, DBUtil, DoobieUtil}
import code.consent.MappedConsent
import com.openbankproject.commons.model.RegulatedEntityTrait
import doobie._
import doobie.implicits._
import doobie.implicits.javasql._
import net.liftweb.mapper.{By_<, By_>=}
import org.json4s._

import java.time.{YearMonth, ZoneOffset}
import java.util.Date

/**
 * Anonymised usage statistics for policy work: API calls and consents counted by participant type,
 * use case and month.
 *
 * A participant is a Consumer. Its type is the licence type (entity_type) of the Regulated Entity whose
 * certificate the Consumer presents. The use case of an API call is the first API tag of the endpoint
 * called. The use case of a consent is each permission it grants: a view, a Role, or a Berlin Group
 * access kind. Only these three values and a count leave this object: never a Consumer, User or
 * Customer id. A group counted fewer times than the minimum group size is left out, so that a small
 * group cannot point to one person or one firm.
 */
object PolicyStatistics {

  /** One group of the statistics: how many calls or consents fall in it. */
  case class Group(month: String, participantType: String, useCase: String, count: Long)

  /** The groups that are shown, and how many groups were left out because they were too small. */
  case class Suppressed(groups: List[Group], suppressedGroups: Int)

  // The participant type of a Consumer that no Regulated Entity's certificate matches
  val NotARegulatedEntity = "NOT_A_REGULATED_ENTITY"
  // The participant type of a Regulated Entity that has no entity_type
  val UnknownLicenceType = "UNKNOWN"
  // The use case of a call no ResourceDoc describes, or of a consent that grants nothing
  val OtherUseCase = "Other"

  val DefaultMinimumGroupSize = 10

  // Read on each call so that changing the prop needs no restart
  def minimumGroupSize: Int =
    math.max(1, APIUtil.getPropsAsIntValue("policy_statistics.minimum_group_size", DefaultMinimumGroupSize))

  /** The first moment of a month, and the first moment of the month after another, in UTC. */
  def monthRange(from: YearMonth, to: YearMonth): (Date, Date) =
    (Date.from(from.atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC)),
      Date.from(to.plusMonths(1).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC)))

  private def monthOf(year: Int, month: Int): String = YearMonth.of(year, month).toString

  /** Leaves out every group counted fewer than `minimum` times, and counts how many were left out. */
  def suppress(groups: List[Group], minimum: Int): Suppressed = {
    val (kept, dropped) = groups.partition(_.count >= minimum)
    Suppressed(kept.sortBy(g => (g.month, g.participantType, g.useCase)), dropped.size)
  }

  // A certificate is compared without line breaks or spaces, as dynamic registration does
  private def normaliseCertificate(pem: String): String =
    Option(pem).getOrElse("").replace("\\n", "").replaceAll("\\s", "")

  /**
   * The participant type of each Consumer id given: the entity_type of the Regulated Entity whose
   * certificate the Consumer presents.
   */
  def participantTypes(consumerIds: Set[String], entities: List[RegulatedEntityTrait]): Map[String, String] = {
    val typeByCertificate: Map[String, String] = entities
      .filter(e => normaliseCertificate(e.entityCertificatePublicKey).nonEmpty)
      .map(e => normaliseCertificate(e.entityCertificatePublicKey) ->
        Option(e.entityType).map(_.trim).filter(_.nonEmpty).getOrElse(UnknownLicenceType))
      .toMap
    consumerIds.map { consumerId =>
      val certificate = code.consumer.Consumers.consumers.vend.getConsumerByConsumerId(consumerId)
        .map(c => normaliseCertificate(c.clientCertificate.get)).getOrElse("")
      consumerId -> typeByCertificate.getOrElse(certificate, NotARegulatedEntity)
    }.toMap
  }

  // One row per Consumer, endpoint and month: (consumer id, endpoint, year, month, count)
  private type CallRow = (Option[String], Option[String], Int, Int, Long)

  /**
   * Counts the API calls in [from, to) by Consumer, endpoint and month, from the metric table and
   * from its archive, since older calls are moved there.
   */
  def apiCallRows(from: Date, to: Date): List[CallRow] = {
    val fromTs = new java.sql.Timestamp(from.getTime)
    val toTs = new java.sql.Timestamp(to.getTime)
    // SQL Server has no EXTRACT; every other supported database has it
    val (yearOf, monthOfDate) =
      if (DBUtil.isSqlServer) (Fragment.const("YEAR(date_c)"), Fragment.const("MONTH(date_c)"))
      else (Fragment.const("EXTRACT(YEAR FROM date_c)"), Fragment.const("EXTRACT(MONTH FROM date_c)"))
    def callsIn(table: String): Fragment =
      fr"SELECT consumerid, implementedbypartialfunction," ++ yearOf ++ fr"AS call_year," ++ monthOfDate ++
        fr"AS call_month FROM" ++ Fragment.const(table) ++ fr"WHERE date_c >= $fromTs AND date_c < $toTs"
    val query = fr"SELECT consumerid, implementedbypartialfunction, call_year, call_month, count(*) FROM (" ++
      callsIn("metric") ++ fr"UNION ALL" ++ callsIn("metricarchive") ++
      fr") calls GROUP BY consumerid, implementedbypartialfunction, call_year, call_month"
    DoobieUtil.runQuery(
      query.execWith(
        HPS.setQueryTimeout(DBUtil.queryTimeoutSeconds).flatMap(_ => HPS.executeQuery(HRS.list[CallRow]))
      )
    )
  }

  /**
   * The API call groups: each row's Consumer replaced by its participant type, and its endpoint by
   * its use case, then the rows that now share a group added together.
   */
  def apiCallGroups(rows: List[CallRow], participantTypeOf: String => String, useCaseOf: String => String): List[Group] =
    rows.map { case (consumerId, function, year, month, count) =>
      (monthOf(year, month), participantTypeOf(consumerId.getOrElse("")), useCaseOf(function.getOrElse("")), count)
    }.groupBy { case (month, participant, useCase, _) => (month, participant, useCase) }
      .map { case ((month, participant, useCase), counted) => Group(month, participant, useCase, counted.map(_._4).sum) }
      .toList

  /**
   * The permissions a consent grants, read from its JWT: the views, the Roles, and the Berlin Group
   * access kinds that are set. Only their names are read, never the accounts or the User.
   */
  def consentPermissions(jwt: String): List[String] = {
    val claims: JValue = code.api.util.JwtUtil.getSignedPayloadAsJson(jwt)
      .flatMap(s => net.liftweb.common.Box.tryo(com.openbankproject.commons.util.JsonAliases.parse(s)))
      .getOrElse(JNothing)
    val views = (claims \ "views").children.flatMap(v => (v \ "view_id") match {
      case JString(id) if id.trim.nonEmpty => List(id.trim)
      case _ => Nil
    })
    val roles = (claims \ "entitlements").children.flatMap(r => (r \ "role_name") match {
      case JString(name) if name.trim.nonEmpty => List(name.trim)
      case _ => Nil
    })
    val access = claims \ "access" match {
      case JObject(fields) => fields.collect {
        case (kind, JArray(items)) if items.nonEmpty => kind
        case (kind, JString(value)) if value.trim.nonEmpty => kind
      }
      case _ => Nil
    }
    (views ++ roles ++ access).distinct
  }

  /** The consents created in [from, to). */
  def consentsCreated(from: Date, to: Date): List[MappedConsent] =
    MappedConsent.findAll(By_>=(MappedConsent.createdAt, from), By_<(MappedConsent.createdAt, to))

  /**
   * The consent groups. A consent that grants several permissions is counted once under each of
   * them, and one that grants none under Other.
   */
  def consentGroups(consents: List[MappedConsent], participantTypeOf: String => String): List[Group] =
    consents.flatMap { consent =>
      val month = YearMonth.from(consent.createdAt.get.toInstant.atZone(ZoneOffset.UTC)).toString
      val participant = participantTypeOf(Option(consent.consumerId).getOrElse(""))
      val permissions = consentPermissions(consent.jsonWebToken)
      (if (permissions.isEmpty) List(OtherUseCase) else permissions).map(useCase => (month, participant, useCase))
    }.groupBy(identity)
      .map { case ((month, participant, useCase), counted) => Group(month, participant, useCase, counted.size.toLong) }
      .toList
}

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

import code.api.dynamic.entity.projection.{IndexingCapabilities, ProjectionProvisioner}
import org.json4s.jvalue2monadic
import code.api.dynamic.entity.projection.PostgresProjectionBackend
import code.api.dynamic.entity.query._
import code.api.util.APIUtil
import code.DynamicData.{DynamicDataAccessProvider, DynamicDataProvider}
import code.dynamicEntity.{DynamicEntityCommons, DynamicEntityProvider}
import cats.effect.unsafe.implicits.global
import net.liftweb.util.StringHelpers
import org.json4s.JsonAST._
import org.json4s.jvalue2monadic

/**
 * Phase 3 integration proof for one-hop join queries (obp_exists / obp_not_exists): exercises the actual
 * EXISTS / NOT EXISTS SQL that [[PostgresProjectionBackend.query]] generates, against the real Postgres
 * test DB. Validates the three meanings of (non-)existence, has-any / has-none, NULL-safety (correlated
 * NOT EXISTS, never NOT IN), and user-scoped ACL evaluation for a row-level child.
 *
 * Real definitions are registered (so the planner-resolved [[JoinClause]] resolves child columns via
 * `definitionsMap`), projections provisioned, and rows written through the real provider (dual-write
 * populates the projection). Entity names carry a per-run suffix so reruns never see stale data.
 *
 * Gated OFF by default (set `test.projection.postgres=true` with a Postgres `db.url`). The unit-level
 * parser / planner / in-memory behaviour is covered separately by
 * `code.api.dynamic.entity.query.JoinQuerySpec`.
 */
class DynamicEntityJoinQueryIntegrationTest extends V600ServerSetup {

  private def run[A](io: cats.effect.IO[A]): A = io.unsafeRunSync()
  private val owner  = "itest-owner"
  private val userA  = "itest-user-a"
  private val userB  = "itest-user-b"
  private val sfx    = java.util.UUID.randomUUID().toString.take(8)
  private val Partner  = s"Partner$sfx"
  private val Contract = s"Contract$sfx"
  private val Deal     = s"Deal$sfx"
  private def idField(entity: String): String = StringHelpers.snakify(entity) + "_id"

  /** Create (dynamicEntityId = None) or update (Some(id)) a definition; returns its dynamicEntityId. */
  private def createDef(entity: String, propsJson: String, rowLevel: Boolean = false, existingId: Option[String] = None): String = {
    val metadata = s"""{"$entity":{"properties":$propsJson}}"""
    DynamicEntityProvider.connectorMethodProvider.vend.createOrUpdate(
      DynamicEntityCommons(entity, metadata, existingId, owner, None, hasPersonalEntity = false,
        hasCommunityAccess = true, useRowLevelAccess = rowLevel)
    ).openOrThrowException(s"failed to create definition for $entity")
      .dynamicEntityId.getOrElse(throw new IllegalStateException(s"no dynamicEntityId for $entity"))
  }

  /** Save a record (explicit id so references are controllable). Returns the record's id (= DynamicDataId). */
  private def saveRec(entity: String, fields: (String, JValue)*): String = {
    val id = java.util.UUID.randomUUID().toString
    val body = JObject(JField(idField(entity), JString(id)) :: fields.toList.map { case (k, v) => JField(k, v) })
    DynamicDataProvider.connectorMethodProvider.vend.save(None, entity, body, Some(owner), false)
      .openOrThrowException(s"failed to save $entity record")
    id
  }

  private def queryPartnerIds(plan: QueryPlan, asUser: String): Set[String] = {
    val pidField = idField(Partner)
    PostgresProjectionBackend.query(Partner, None, Some(asUser), isPersonalEntity = false, plan)
      .map(_.flatMap(o => (o \ pidField) match { case JString(s) => Some(s); case _ => None }).toSet)
      .unsafeRunSync()
  }

  private def joinPlan(quantifier: Quantifier, child: String, predicate: List[Filter]): QueryPlan =
    QueryPlan(Nil, List(JoinClause(quantifier, child, "partner_ref", onChild = true, predicate)), Nil, Page.empty)

  private val activeTrue = List(Filter("active", FilterOp.Eq, List("true")))
  private val activeNotTrue = List(Filter("active", FilterOp.Ne, List("true")))

  Feature("DE one-hop EXISTS / NOT EXISTS join queries on Postgres") {
    Scenario("three meanings of (non-)existence, has-any/none, NULL-safety, and user-scoped ACL") {
      if (!APIUtil.getPropsAsBoolValue("test.projection.postgres", false) || IndexingCapabilities.vendor != IndexingCapabilities.Postgres)
        cancel("Postgres projection integration tests disabled (set test.projection.postgres=true with a Postgres db.url).")

      // --- definitions (Partner must exist before Contract/Deal reference it) ---
      createDef(Partner, s"""{"${idField(Partner)}":{"type":"string"},"tier":{"type":"string","indexed":true}}""")
      createDef(Contract, s"""{"${idField(Contract)}":{"type":"string"},"partner_ref":{"type":"reference:$Partner","indexed":true},"active":{"type":"boolean","indexed":true}}""")
      createDef(Deal, s"""{"${idField(Deal)}":{"type":"string"},"partner_ref":{"type":"reference:$Partner","indexed":true}}""", rowLevel = true)

      // --- write all rows first ---
      val p1 = saveRec(Partner, "tier" -> JString("gold"))
      val p2 = saveRec(Partner, "tier" -> JString("silver"))
      val p3 = saveRec(Partner, "tier" -> JString("bronze")) // no contract at all

      saveRec(Contract, "partner_ref" -> JString(p1), "active" -> JBool(true))   // P1 has an ACTIVE contract
      saveRec(Contract, "partner_ref" -> JString(p1), "active" -> JBool(false))  // P1 also has an inactive one
      saveRec(Contract, "partner_ref" -> JString(p2), "active" -> JBool(false))  // P2 only inactive
      saveRec(Contract, "active" -> JBool(false))                                // orphan: partner_ref absent (NULL)

      val d1 = saveRec(Deal, "partner_ref" -> JString(p1))
      val d2 = saveRec(Deal, "partner_ref" -> JString(p2)) // granted to no User; shared with an Organisation below
      DynamicDataAccessProvider.provider.vend.grant(bankId = None, entityName = Deal, dynamicDataId = d1,
        userId = userA, canRead = true, canUpdate = false, canDelete = false, canGrant = false,
        grantedBy = owner)

      // --- provision AFTER writing, so the backfill populates projections from the blobs.
      //     (This makes the test independent of dynamic_entity.indexing.backend; provisioning's backfill +
      //     PostgresProjectionBackend.query do not consult that prop — only test.projection.postgres gates us.)
      List(Partner, Contract, Deal).foreach(e => run(ProjectionProvisioner.ensureProvisioned(None, e)))

      // 1. EXISTS, predicate active=true  -> partners WITH an active contract
      queryPartnerIds(joinPlan(Quantifier.Exists, Contract, activeTrue), owner) shouldBe Set(p1)

      // 2. NOT EXISTS, predicate active=true -> partners with NO active contract (incl. zero-contract P3)
      queryPartnerIds(joinPlan(Quantifier.NotExists, Contract, activeTrue), owner) shouldBe Set(p2, p3)

      // 3. EXISTS, predicate active!=true -> partners that HAVE a non-active contract (excludes P3)
      queryPartnerIds(joinPlan(Quantifier.Exists, Contract, activeNotTrue), owner) shouldBe Set(p1, p2)

      // 4. EXISTS, no predicate -> partners with ANY contract
      queryPartnerIds(joinPlan(Quantifier.Exists, Contract, Nil), owner) shouldBe Set(p1, p2)

      // 5. NOT EXISTS, no predicate -> partners with NO contract at all.
      //    The orphan contract (NULL partner_ref) must not corrupt this (correlated NOT EXISTS, not NOT IN).
      queryPartnerIds(joinPlan(Quantifier.NotExists, Contract, Nil), owner) shouldBe Set(p3)

      val dealExists = joinPlan(Quantifier.Exists, Deal, Nil)
      // userA can read D1 -> P1 counts; D2 invisible -> P2 excluded.
      queryPartnerIds(dealExists, userA) shouldBe Set(p1)
      // userB has no grants -> no readable deals -> no partner matches.
      queryPartnerIds(dealExists, userB) shouldBe Set.empty[String]

      // D2 is shared with an Organisation userB belongs to -> P2 counts for userB, while the Organisation is active.
      val organisationId = code.organisation.Organisations
        .createOrganisation(code.api.Constant.DYNAMIC_ENTITY_SYSTEM_LEVEL_BANK_ID, s"Join team $sfx", "", None, userB, owner)
        .openOrThrowException("the Organisation should be created").organisationId
      DynamicDataAccessProvider.provider.vend.grantToOrganisation(bankId = None, entityName = Deal, dynamicDataId = d2,
        organisationId = organisationId, canRead = true, canUpdate = false, canDelete = false, canGrant = false,
        grantedBy = owner)
      queryPartnerIds(dealExists, userB) shouldBe Set(p2)
      code.organisation.Organisations.updateStatus(organisationId, code.organisation.Organisations.StatusSuspended)
      queryPartnerIds(dealExists, userB) shouldBe Set.empty[String]
      code.organisation.Organisations.deleteOrganisation(organisationId)
    }

    Scenario("indexing is switched on for entities that already have rows, then a join works (backfill)") {
      if (!APIUtil.getPropsAsBoolValue("test.projection.postgres", false) || IndexingCapabilities.vendor != IndexingCapabilities.Postgres)
        cancel("Postgres projection integration tests disabled (set test.projection.postgres=true with a Postgres db.url).")

      val Site  = s"Site$sfx"
      val Visit = s"Visit$sfx"

      // --- definitions WITHOUT indexed: the shape OGCR had before wanting joins ---
      val siteId  = createDef(Site,  s"""{"${idField(Site)}":{"type":"string"},"region":{"type":"string"}}""")
      val visitId = createDef(Visit, s"""{"${idField(Visit)}":{"type":"string"},"site_ref":{"type":"reference:$Site"},"done":{"type":"boolean"}}""")

      // --- rows exist before any field is indexed ---
      val s1 = saveRec(Site, "region" -> JString("north"))
      val s2 = saveRec(Site, "region" -> JString("south"))
      saveRec(Visit, "site_ref" -> JString(s1), "done" -> JBool(true))
      saveRec(Visit, "site_ref" -> JString(s2), "done" -> JBool(false))

      // --- the schema-compatible update: same names and types, only `indexed` added ---
      val siteUnindexed  = DynamicEntityProvider.connectorMethodProvider.vend.getById(None, siteId).openOrThrowException("site def").metadataJson
      val visitUnindexed = DynamicEntityProvider.connectorMethodProvider.vend.getById(None, visitId).openOrThrowException("visit def").metadataJson
      val siteIndexedProps  = s"""{"${idField(Site)}":{"type":"string"},"region":{"type":"string","indexed":true}}"""
      val visitIndexedProps = s"""{"${idField(Visit)}":{"type":"string"},"site_ref":{"type":"reference:$Site","indexed":true},"done":{"type":"boolean","indexed":true}}"""
      code.api.dynamic.entity.helper.DynamicEntityHelper.isSchemaCompatibleChange(
        Site, siteUnindexed, Site, s"""{"$Site":{"properties":$siteIndexedProps}}""") shouldBe true
      code.api.dynamic.entity.helper.DynamicEntityHelper.isSchemaCompatibleChange(
        Visit, visitUnindexed, Visit, s"""{"$Visit":{"properties":$visitIndexedProps}}""") shouldBe true
      createDef(Site,  siteIndexedProps,  existingId = Some(siteId))
      createDef(Visit, visitIndexedProps, existingId = Some(visitId))

      // --- provision after the update: the backfill must pick up the pre-existing rows ---
      List(Site, Visit).foreach(e => run(ProjectionProvisioner.ensureProvisioned(None, e)))

      def siteIds(plan: QueryPlan): Set[String] =
        PostgresProjectionBackend.query(Site, None, Some(owner), isPersonalEntity = false, plan)
          .map(_.flatMap(o => (o \ idField(Site)) match { case JString(x) => Some(x); case _ => None }).toSet)
          .unsafeRunSync()
      val doneTrue = List(Filter("done", FilterOp.Eq, List("true")))
      siteIds(QueryPlan(Nil, List(JoinClause(Quantifier.Exists, Visit, "site_ref", onChild = true, doneTrue)), Nil, Page.empty)) shouldBe Set(s1)
      siteIds(QueryPlan(Nil, List(JoinClause(Quantifier.NotExists, Visit, "site_ref", onChild = true, doneTrue)), Nil, Page.empty)) shouldBe Set(s2)
    }
  }
}

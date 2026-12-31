/**
Open Bank Project - API
Copyright (C) 2011-2025, TESOBE GmbH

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
TESOBE GmbH
Osloer Strasse 16/17
Berlin 13359, Germany

This product includes software developed at
TESOBE (http://www.tesobe.com/)
  */
package code.api.dynamic.entity

import cats.data.{Kleisli, OptionT}
import cats.effect.IO
import code.DynamicData.{DynamicData, DynamicDataProvider, DynamicDataAccessProvider, DynamicDataAccessPermission, DynamicDataT}
import code.api.Constant
import code.api.Constant.PARAM_LOCALE
import code.api.dynamic.entity.helper.{CommunityEntityName, DynamicEntityHelper, DynamicEntityInfo, DynamicEntitySpace, EntityAccessName, EntityName, EntityOrganisationAccessName, PublicEntityName}
import code.api.dynamic.entity.query.{FieldSpec, InMemoryQueryExecutor, JoinTargetInfo, QueryParamParser, QueryPlan, QueryPlanner}
import code.api.dynamic.entity.projection.{IndexingCapabilities, PostgresProjectionBackend, ProjectionReadiness}
import cats.effect.unsafe.implicits.{global => ioRuntime} // aliased: avoids clashing with the EC `global` imported below
import code.api.util.APIUtil._
import code.api.util.ErrorMessages._
import code.api.util.http4s.Http4sRequestAttributes.{EndpointHelpers, RequestOps}
import code.api.util.http4s.{Http4sCallContextBuilder, Http4sRequestAttributes, RequestScopeConnection, ResourceDocMiddleware}
import code.api.util.{ApiRole, CallContext, CustomJsonFormats, NewStyle}
import code.util.Helper
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model._
import com.openbankproject.commons.model.enums.DynamicEntityOperation
import com.openbankproject.commons.model.enums.DynamicEntityOperation._
import com.openbankproject.commons.util.{ApiShortVersions, ApiStandards, JsonUtils}
import net.liftweb.common._
import org.json4s.JsonAST.{JArray, JBool, JObject, JValue}
import org.json4s.JsonDSL._
import org.json4s._
import com.openbankproject.commons.util.JsonAliases._
import net.liftweb.util.StringHelpers
import org.apache.commons.lang3.StringUtils
import org.http4s.{HttpRoutes, Method, Request, Response}

import scala.concurrent.Future
import scala.concurrent.duration.DurationLong

/**
 * Native http4s service for DynamicEntity runtime CRUD (under /obp/dynamic-entity/).
 *
 * Replaces the Lift OBPAPIDynamicEntity dispatch (genericEndpoint / publicEndpoint /
 * communityEndpoint).  The business logic is a faithful port of
 * [[code.api.dynamic.entity.APIMethodsDynamicEntity]] — same `authenticatedAccess` /
 * `anonymousAccess` / `getBank` / `hasEntitlement` / `invokeDynamicConnector` calls,
 * same before/after authenticate interceptors, same response shapes and status codes.
 *
 * Notes on the port:
 *   - The dynamic-entity set is runtime-mutable (`DynamicEntityHelper.definitionsMap` is
 *     kept only until a definition changes), so this service does NOT use `ResourceDocMiddleware`
 *     (whose ResourceDoc index is built once at startup).  Auth / role / bank checks are
 *     performed inline, exactly as the Lift handlers did.
 *   - The before/after authenticate interceptors carry auth-type / query-param / header-key
 *     validation (before) and Force-Error / JSON-schema validation (after) — see
 *     APIUtil.beforeAuthenticateInterceptors / afterAuthenticateInterceptors.  They are
 *     invoked here exactly as the Lift handlers invoked them; the resulting Box[JsonResponse]
 *     is reduced to (message, code) via JsonResponseExtractor and re-raised through
 *     booleanToFuture (no Lift JsonResponse rendering).
 *   - `CallContext` is built via `Http4sCallContextBuilder.fromRequest` and attached to the
 *     request so the `EndpointHelpers` (error conversion + metric) can be reused.
 *   - Mutating verbs (POST/PUT/DELETE) run inside
 *     `RequestScopeConnection.withBusinessDBTransaction`; GET runs on auto-commit.
 */
object Http4sDynamicEntity extends MdcLoggable {

  private type HttpF[A] = OptionT[IO, A]

  implicit val formats: Formats = CustomJsonFormats.formats

  private val apiStandard = ApiStandards.obp.toString
  private val apiVersionString = ApiShortVersions.`dynamic-entity`.toString // "dynamic-entity"

  // ----- helpers ported from APIMethodsDynamicEntity -----

  private def unboxResult[T: Manifest](box: Box[T], entityName: String): T = {
    if (box.isInstanceOf[Failure]) {
      val failure = box.asInstanceOf[Failure]
      // change the internal db column name 'dynamicdataid' to entity's id name
      val msg = failure.msg.replace(DynamicData.idColumnName, StringUtils.uncapitalize(entityName) + "Id")
      val changedMsgFailure = failure.copy(msg = s"$InternalServerError $msg")
      fullBoxOrException[T](changedMsgFailure)
    }
    box.openOrThrowException("impossible error")
  }

  // ----- DE_indexing: declarative filter / sort / paginate for GET-all list reads -----
  // Replaces the old bare-param equality filter. The query contract is `obp_filter[FIELD]=OP:VALUE`
  // (+ obp_sort_by / obp_sort_direction / obp_offset / obp_limit), validated against the entity's
  // declared `indexed` fields. Phase 1 backend = in-memory portable floor (projection backend later).

  private def deIndexedFields(bankId: Option[String], entityName: String): Map[String, FieldSpec] =
    DynamicEntityHelper.definitionOf(bankId, entityName).map(_.indexedFields).getOrElse(Map.empty)

  private def deReferenceFields(bankId: Option[String], entityName: String): Map[String, String] =
    DynamicEntityHelper.definitionOf(bankId, entityName).map(_.referenceFields).getOrElse(Map.empty)

  private def deUnindexedReferenceFields(bankId: Option[String], entityName: String): Map[String, String] =
    DynamicEntityHelper.definitionOf(bankId, entityName).map(_.unindexedReferenceFields).getOrElse(Map.empty)

  /** Resolve a join-target (child) entity's indexed + reference fields for the planner (same bank scope). */
  private def childJoinInfo(bankId: Option[String])(child: String): Option[JoinTargetInfo] =
    DynamicEntityHelper.definitionOf(bankId, child)
      .map(i => JoinTargetInfo(i.indexedFields, i.referenceFields, i.unindexedReferenceFields))

  /** Parse + validate list-read query params into a QueryPlan; fail 400 (clear message) on any error. */
  private def buildQueryPlan(req: Request[IO], bankId: Option[String], entityName: String, cc: Option[CallContext]): Future[QueryPlan] = {
    val planned = QueryParamParser.parse(queryParams(req)).flatMap { case (filters, joins, sort, page) =>
      QueryPlanner.plan(filters, joins, sort, page, entityName,
        deIndexedFields(bankId, entityName), deReferenceFields(bankId, entityName), childJoinInfo(bankId),
        deUnindexedReferenceFields(bankId, entityName))
    }
    planned match {
      case Right(plan) => Future.successful(plan)
      case Left(err)   => Helper.booleanToFuture(err.message, 400, cc = cc) { false }.map(_ => QueryPlan.empty)
    }
  }

  /** Apply a validated plan to the fetched records (Phase 1: in-memory; the SQL backend comes later). */
  private def applyQueryPlan(resultList: JArray, plan: QueryPlan, indexed: Map[String, FieldSpec]): JArray = {
    val records = resultList.arr.collect { case o: JObject => o }
    val fieldTypes = indexed.map { case (name, field) => name -> field.fieldType }
    JArray(InMemoryQueryExecutor.execute(records, plan, fieldTypes))
  }

  /**
   * Legacy GET-all filter (documented, unversioned contract — preserved byte-for-byte): bare query
   * params filter by field value, AND across distinct fields, OR across a field's repeated values,
   * e.g. `?name=A&number=1&number=2` => name==A && (number==1 || number==2). Equality only; runs
   * in-memory on any field. `locale` and the new `obp_*` params (which are handled by the QueryPlan
   * path) are excluded. This composes with the new path: legacy filter first, then operators/sort/page.
   */
  private def filterDynamicObjects(resultList: JArray, params: Map[String, List[String]]): JArray = {
    val legacyParams = params.filter { case (k, _) => k != PARAM_LOCALE && !k.startsWith("obp_") }
    if (legacyParams.isEmpty) resultList
    else JArray(resultList.arr.filter { jValue =>
      legacyParams.forall { case (path, values) => values.exists(JsonUtils.isFieldEquals(jValue, path, _)) }
    })
  }

  private def queryParams(req: Request[IO]): Map[String, List[String]] =
    req.uri.query.multiParams.map { case (k, vs) => k -> vs.toList }

  private def listName(entityName: String): String = StringHelpers.snakify(entityName).replaceFirst("[-_]*$", "_list")
  private def singleName(entityName: String): String = StringHelpers.snakify(entityName).replaceFirst("[-_]*$", "")

  /**
   * Set on a request that arrived at a v7.0.0 URL. From v7.0.0 every response names the space it
   * came from, the system space included (as SYS); the unversioned `/obp/dynamic-entity/` URLs name
   * only a bank, and keep doing so because their callers may rely on the field being absent.
   */
  private val namesEverySpaceKey: org.typelevel.vault.Key[Boolean] =
    org.typelevel.vault.Key.newKey[IO, Boolean].unsafeRunSync()

  // Under a Domain API the base path already fixes the space, so the response leaves bank_id out. The rule
  // is DomainApiPaths.responseUnderDomainApi, which the Domain API's documented examples also go through.
  private def wrapBankId(req: Request[IO], bankId: Option[String], result: JObject): JObject =
    if (req.attributes.lookup(code.api.dynamic.domainapi.DomainApiPaths.domainApiCallKey).isDefined)
      code.api.dynamic.domainapi.DomainApiPaths.responseUnderDomainApi(result)
    else if (bankId.isDefined || req.attributes.lookup(namesEverySpaceKey).contains(true))
      (("bank_id" -> DynamicEntitySpace.bankIdOrSystem(bankId)): JObject) merge result
    else result

  private def namesEverySpace(req: Request[IO]): Boolean =
    req.attributes.lookup(namesEverySpaceKey).contains(true)

  /**
   * This says whether an entity's records are held in OBP's own records table. They are not when a
   * method routing sends dynamicEntityProcess for the entity to another connector, which is the same
   * test the row-level access guard applies (Http4s600.localBackingOkForRowLevel). Metadata is only
   * shown for a locally held record: for one held elsewhere, a leftover local row with the same id
   * would describe a different write.
   */
  private def isLocallyBacked(entityName: String): Boolean =
    !NewStyle.function.getMethodRoutings(Some("dynamicEntityProcess"))
      .exists(_.parameters.exists(parameter => parameter.key == "entityName" && parameter.value == entityName))

  private def recordIdOf(entityName: String, record: JValue): Option[String] =
    record \ DynamicEntityHelper.createEntityId(entityName) match {
      case JString(recordId) => Some(recordId)
      case _ => None
    }

  /** The stored rows behind `records`, by record id, for reading their metadata. Empty for an
   *  entity whose records are not held locally. */
  private def storedRowsByRecordId(bankId: Option[String], entityName: String, records: List[JValue]): Map[String, DynamicDataT] = {
    val recordIds = records.flatMap(recordIdOf(entityName, _))
    if (recordIds.isEmpty || !isLocallyBacked(entityName)) Map.empty
    else dataVend.getByIds(bankId, entityName, recordIds).flatMap(row => row.dynamicDataId.map(_ -> row)).toMap
  }

  private def utcSeconds(date: java.util.Date): String =
    java.time.format.DateTimeFormatter.ISO_INSTANT.format(date.toInstant.truncatedTo(java.time.temporal.ChronoUnit.SECONDS))

  /**
   * This is the metadata block of a record in a v7.0.0 response: when it was created and last
   * updated, and for each, the user who made the call and the user it was made for. The two ids
   * differ only when an agent acted for somebody. A value that was never recorded, because the
   * record was written before the columns existed, is null. `showUserIds` is false on the public
   * reads, which anyone may call, so they carry the times only.
   */
  private def metadataJson(row: DynamicDataT, showUserIds: Boolean): JObject = {
    def orNull(value: Option[String]): JValue = value.map(JString(_)).getOrElse(JNull)
    def event(at: Option[java.util.Date], userId: Option[String], onBehalfOfUserId: Option[String]): JObject = {
      val atField = JField("at", orNull(at.map(utcSeconds)))
      if (showUserIds) JObject(atField :: JField("user_id", orNull(userId)) :: JField("on_behalf_of_user_id", orNull(onBehalfOfUserId)) :: Nil)
      else JObject(atField :: Nil)
    }
    JObject(
      JField("created", event(row.createdDate, row.createdByUserId, row.createdByOnBehalfOfUserId)) ::
      JField("updated", event(row.updatedDate, row.updatedByUserId, row.updatedByOnBehalfOfUserId)) :: Nil)
  }

  /**
   * This builds the response for one record. At a v7.0.0 URL the record is followed by its
   * metadata, when it is held locally; the unversioned URLs return the record alone, as before.
   */
  private def singleResponse(req: Request[IO], bankId: Option[String], entityName: String, record: JValue, showUserIds: Boolean = true): JObject = {
    val recordField = JField(singleName(entityName), record)
    val metadataField =
      if (!namesEverySpace(req)) None
      else recordIdOf(entityName, record).flatMap(storedRowsByRecordId(bankId, entityName, List(record)).get)
        .map(row => JField("metadata", metadataJson(row, showUserIds)))
    wrapBankId(req, bankId, JObject(recordField :: metadataField.toList))
  }

  /**
   * This builds the response for a list of records. At a v7.0.0 URL each item has the same shape as
   * a single record response without bank_id, the record under the entity's name and its metadata
   * beside it, so that no record field can collide with the metadata. The unversioned URLs keep
   * their items as plain records.
   */
  private def listResponse(req: Request[IO], bankId: Option[String], entityName: String, records: JValue, showUserIds: Boolean = true): JObject =
    if (!namesEverySpace(req)) wrapBankId(req, bankId, (listName(entityName) -> records))
    else {
      val items = records match {
        case JArray(values) => values
        case _ => Nil
      }
      val storedRows = storedRowsByRecordId(bankId, entityName, items)
      val wrappedItems = items.map { record =>
        val metadataField = recordIdOf(entityName, record).flatMap(storedRows.get)
          .map(row => JField("metadata", metadataJson(row, showUserIds)))
        JObject(JField(singleName(entityName), record) :: metadataField.toList)
      }
      wrapBankId(req, bankId, (listName(entityName) -> JArray(wrappedItems)))
    }

  private def notFoundMsg(entityName: String, id: String, bankId: Option[String]): String =
    s"$EntityNotFoundByEntityId Entity: '$entityName', entityId: '$id'" + bankId.map(b => s", bank_id: '$b'").getOrElse("")

  /** Resolve bankId to a Bank (404 if missing) for bank-level entities; no-op otherwise. */
  private def bankCheck(bankId: Option[String], cc: Option[CallContext]): Future[(Any, Option[CallContext])] =
    if (bankId.isDefined) NewStyle.function.getBank(BankId(bankId.get), cc).map { case (b, c) => (b, c) }
    else Future.successful(("", cc))

  /**
   * Enrich the CallContext with the dynamic-entity operationId + ResourceDoc, mirroring the
   * Lift handlers.  Used for rate limiting (authenticatedAccess injects operationId), metrics,
   * and the interceptors (Force-Error validation reads resourceDocument.errorResponseBodies).
   * The name key follows the Lift convention: generic system/bank -> `Entity` / `Entity(bankId)`,
   * personal -> `MyEntity...`, public -> `PublicEntity...`, community -> `CommunityEntity...`.
   */
  private def enrichCallContext(cc: CallContext, operation: DynamicEntityOperation, entityName: String, bankId: Option[String], scope: String): CallContext = {
    val splitNameWithBankId = if (bankId.isDefined) s"$entityName(${bankId.getOrElse("")})" else entityName
    val key = scope match {
      case "my"        => s"My$splitNameWithBankId"
      case "public"    => s"Public$splitNameWithBankId"
      case "community" => s"Community$splitNameWithBankId"
      case _           => splitNameWithBankId
    }
    val resourceDoc = DynamicEntityHelper.operationToResourceDoc.get(operation -> key)
    cc.copy(operationId = Some(resourceDoc.map(_.operationId).orNull), resourceDocument = resourceDoc)
  }

  // Before-authenticate interceptors: auth-type / query-param / request-header-key validation.
  // After-authenticate interceptors: Force-Error / JSON-schema validation.
  // Both reduce a Box[JsonResponse] to a Box[ErrorMessage(code, message)] via JsonResponseExtractor.
  private def beforeIntercept(cc: CallContext, operationId: String): Box[ErrorMessage] =
    beforeAuthenticateInterceptResult(Option(cc), operationId).collect { case JsonResponseExtractor(message, code) => ErrorMessage(code, message) }

  private def afterIntercept(cc: Option[CallContext], operationId: String): Box[ErrorMessage] =
    afterAuthenticateInterceptResult(cc, operationId).collect { case JsonResponseExtractor(message, code) => ErrorMessage(code, message) }

  private def failIf(error: Box[ErrorMessage], cc: Option[CallContext]): Future[Box[Unit]] =
    Helper.booleanToFuture(failMsg = error.map(_.message).orNull, failCode = error.map(_.code).openOr(400), cc = cc) { error.isEmpty }

  // ----- Field-level write permissions: POST/PUT never write write-restricted fields -----
  private def writeRestrictedFieldsOf(bankId: Option[String], entityName: String): List[String] =
    DynamicEntityHelper.definitionOf(bankId, entityName).map(_.writeRestrictedFields).getOrElse(Nil)

  private def stripFields(obj: JObject, fields: List[String]): JObject =
    if (fields.isEmpty) obj else JObject(obj.obj.filterNot(f => fields.contains(f.name)))

  // For PUT: drop any write-restricted fields the caller sent, then re-inject their current values from the
  // existing record, so an ordinary update never blanks or clobbers a restricted field (no stale-echo issue).
  private def preserveRestrictedOnPut(incoming: JObject, existing: Box[JValue], restricted: List[String]): JObject = {
    if (restricted.isEmpty) incoming
    else {
      val stripped = stripFields(incoming, restricted).obj
      val preserved = existing match {
        case Full(o: JObject) => o.obj.filter(f => restricted.contains(f.name))
        case _ => Nil
      }
      JObject(stripped ++ preserved)
    }
  }

  // ----- Field-level write path (PATCH): per-field authorisation -----
  // Authorisation is per field present in the body: a write-restricted field is governed by its field write
  // role; an unrestricted field is governed by the entity update role. The caller may change a field iff they
  // hold the role that governs it — there is no blanket entity-update precondition, so holding only a field's
  // write role is sufficient to PATCH that field alone. Returns the distinct role names the caller is missing.
  // For a personal entity that doesn't require a role, the entity update role on unrestricted fields is skipped,
  // but write-restricted fields are still gated by their field write role.
  // ---- Who may call ---------------------------------------------------------------------------
  // An entity's data endpoints work like static endpoints with Roles: a user is required. A person needs the
  // entity's Role as an Entitlement. A Platform App acting as itself calls as its own client-credentials user
  // and needs the Role as a Scope (APIUtil.handleAccessControlRegardingEntitlementsAndScopes).

  /**
   * Personal ("my") endpoints and consent users. A consent user's rows resolve to the User its
   * consent names (UserReference.DynamicData_UserId in the provider), so without a scope check any
   * consent, however narrow, would reach that User's personal rows. The scope is the consent's
   * `my_resources` claim: the consent user passes only if the claim lists this entity with the
   * needed action. The entity role is then required exactly as for anyone else (only when the
   * definition says personalRequiresRole). ideas/CONSENT_MY_RESOURCES.md
   */
  private def consentCoversPersonalResource(bankId: Option[String], entityName: String, isPersonalEntity: Boolean, action: String,
                                            boxUser: Box[User], callContext: Option[CallContext]): Future[Box[Unit]] =
    if (!isPersonalEntity || !boxUser.exists(_.isConsentUser)) Future.successful(Full(()))
    else Helper.booleanToFuture(
      s"$ConsentMyResourcesMissing personal_dynamic_entities entry needed: bank_id '${DynamicEntitySpace.bankIdOrSystem(bankId)}', entity_name '$entityName', action '$action'",
      403, cc = callContext) {
      callContext.flatMap(_.consentMyResources).exists(_.coversPersonalDynamicEntity(bankId, entityName, action))
    }

  /** The user personal rows are read for: the caller, or the user its consent names. Same rule as the provider. */
  private def personalRowOwner(userIdOpt: Option[String], isPersonalEntity: Boolean): Option[String] =
    if (isPersonalEntity) userIdOpt.map(id => code.users.Users.users.vend.attributedUserId(id, code.users.UserReference.DynamicData_UserId).openOr(id))
    else userIdOpt

  /** The entity's role: an Entitlement for a person, a Scope for a Platform App acting as itself. */
  private def checkEntityRole(bankId: Option[String], entityName: String, boxUser: Box[User], role: ApiRole, callContext: Option[CallContext]): Future[Box[Unit]] = {
    val bankIdStr = DynamicEntitySpace.bankIdOrSystem(bankId)
    val userId = boxUser.map(_.userId).openOr("")
    val consumerId = code.api.util.APIUtil.getConsumerPrimaryKey(callContext)
    val errorMessage = UserHasMissingRoles + role.toString + s" at Bank($bankIdStr)"
    Helper.booleanToFuture(errorMessage, cc = callContext) {
      code.api.util.APIUtil.handleAccessControlRegardingEntitlementsAndScopes(bankIdStr, userId, consumerId, List(role))
    }
  }

  private def missingPatchRoleNames(
    bodyFieldNames: List[String], bankId: Option[String], entityName: String, userId: String, consumerId: String, requireEntityRole: Boolean
  ): List[String] = {
    val info = DynamicEntityHelper.definitionOf(bankId, entityName)
    // Only declared schema fields are meaningful (id/audit/unknown fields are ignored by the merge).
    val schemaFields = info.map(_.propertyNames).getOrElse(bodyFieldNames)
    val touched = bodyFieldNames.intersect(schemaFields)
    val writeRestricted = info.map(_.writeRestrictedFields).getOrElse(Nil).toSet
    def has(role: code.api.util.ApiRole): Boolean =
      code.api.util.APIUtil.handleAccessControlRegardingEntitlementsAndScopes(DynamicEntitySpace.bankIdOrSystem(bankId), userId, consumerId, List(role))
    touched.flatMap { f =>
      if (writeRestricted.contains(f)) {
        val role = DynamicEntityInfo.fieldWriteRole(entityName, f, bankId, info.flatMap(_.explicitWriteRole(f)))
        if (has(role)) None else Some(role.toString())
      } else if (requireEntityRole) {
        val role = DynamicEntityInfo.canUpdateRole(entityName, bankId)
        if (has(role)) None else Some(role.toString())
      } else None
    }.distinct
  }

  // PATCH partial-update merge: incoming values override existing; absent fields preserved.
  // Bounded to declared schema fields so id/audit fields aren't written into the stored data.
  private def mergePatch(info: Option[DynamicEntityInfo], existing: Box[JValue], incoming: JObject): JObject = {
    val existingMap: Map[String, JValue] = (existing match { case Full(o: JObject) => o.obj; case _ => Nil }).map(f => f.name -> f.value).toMap
    val incomingMap: Map[String, JValue] = incoming.obj.map(f => f.name -> f.value).toMap
    val names: List[String] = info.map(_.propertyNames).getOrElse((incomingMap.keys ++ existingMap.keys).toList).distinct
    JObject(names.flatMap(n => incomingMap.get(n).orElse(existingMap.get(n)).map(v => JField(n, v))))
  }

  // ----- Field-level read permissions: omit read-restricted fields the caller cannot read -----
  private def omitFields(value: JValue, fields: Set[String]): JValue = value match {
    case JObject(obj) => JObject(obj.filterNot(f => fields.contains(f.name)))
    case JArray(arr)  => JArray(arr.map(omitFields(_, fields)))
    case other        => other
  }

  // Remove any read-restricted field the caller lacks the read role for (anonymous => userIdOpt None => omit all),
  // and, on a read through public access, every field declared hide_field_from_public_access.
  private def applyReadRestrictions(value: JValue, bankId: Option[String], entityName: String, userIdOpt: Option[String],
                                    viaPublicAccess: Boolean = false): JValue = {
    val info = DynamicEntityHelper.definitionOf(bankId, entityName)
    val restricted = info.map(_.readRestrictedFields).getOrElse(Nil) ++ info.map(_.publicHiddenFields).getOrElse(Nil)
    val omit: Set[String] = restricted.filterNot(f => DynamicEntityInfo.mayReadField(bankId, entityName, f, userIdOpt, viaPublicAccess)).toSet
    if (omit.isEmpty) value else omitFields(value, omit)
  }

  /**
   * A caller may not filter or sort on a field they may not read: whether a record comes back would
   * reveal the field's value. This covers the legacy bare-parameter filter (`?field=value`),
   * `obp_filter`, `obp_sort_by`, and the nested filters of `obp_exists` / `obp_not_exists`, which are
   * judged on the joined entity. `viaPublicAccess` says whether this read of `entityName` is through
   * its public access, which hides the fields declared `hide_field_from_public_access`.
   */
  private def refuseUnreadableQueryFields(req: Request[IO], plan: QueryPlan, bankId: Option[String], entityName: String,
                                          userIdOpt: Option[String], viaPublicAccess: Boolean, cc: Option[CallContext]): Future[Box[Unit]] = {
    val consumerId = code.api.util.APIUtil.getConsumerPrimaryKey(cc)
    val joinedEntityReader = DynamicEntityInfo.fieldReader(bankId, userIdOpt, consumerId)
    // a join may only test entities whose records the caller may read
    val missingRoles = plan.joins.map(_.childEntity).distinct
      .filterNot(DynamicEntityInfo.mayReadRecords(bankId, _, userIdOpt, consumerId))
      .map(DynamicEntityInfo.canGetRole(_, bankId).toString)
    val legacyFields = queryParams(req).keys.filter(k => k != PARAM_LOCALE && !k.startsWith("obp_")).map(_.takeWhile(_ != '.'))
    val ownFields = (legacyFields ++ ProjectionReadiness.planFields(plan)).toList.distinct
      .filterNot(f => DynamicEntityInfo.mayReadField(bankId, entityName, f, userIdOpt, viaPublicAccess)).map(f => s"$entityName.$f")
    val joinedFields = plan.joins.flatMap(j => j.predicate.map(_.field).distinct.filterNot(joinedEntityReader(j.childEntity, _)).map(f => s"${j.childEntity}.$f"))
    // the field a join links by counts as filtered on
    val linkFields = plan.joins.filterNot(j =>
      if (j.onChild) joinedEntityReader(j.childEntity, j.linkField)
      else DynamicEntityInfo.mayReadField(bankId, entityName, j.linkField, userIdOpt, viaPublicAccess))
      .map(j => s"${if (j.onChild) j.childEntity else entityName}.${j.linkField}")
    val unreadable = (ownFields ++ joinedFields ++ linkFields).distinct
    Helper.booleanToFuture(s"$UserHasMissingRoles ${missingRoles.mkString(", ")}", 403, cc = cc) { missingRoles.isEmpty }
      .flatMap(_ => Helper.booleanToFuture(s"$DynamicEntityFieldNotReadable${unreadable.mkString(", ")}.", 400, cc = cc) { unreadable.isEmpty })
  }

  // ----- DE_indexing: read-path backend selection (projection vs in-memory) -----
  // Phase 3: applied to the authenticated genericGet only. Public/community stay in-memory for now
  // (different scoping). Projection is used only for pure obp_filter/sort queries (no legacy bare
  // params) whose every field is indexed AND ready; an indexed-but-not-ready field returns 409.
  private sealed trait ProjDecision
  private case object UseProjection extends ProjDecision
  private case object PendingProjection extends ProjDecision
  private case object UseInMemory extends ProjDecision
  private case object JoinsNeedProjection extends ProjDecision // joins present but projection unavailable -> 400

  private def legacyParamsPresent(req: Request[IO]): Boolean =
    queryParams(req).keys.exists(k => k != PARAM_LOCALE && !k.startsWith("obp_"))

  /** True if the request carries any obp_exists / obp_not_exists join clause (used to reject joins on
   *  the non-projection get-all paths: public, community, row-level). */
  private def joinParamsPresent(req: Request[IO]): Boolean =
    queryParams(req).keys.exists(k => k.startsWith("obp_exists[") || k.startsWith("obp_not_exists["))

  private def decideProjection(req: Request[IO], bankId: Option[String], entityName: String, plan: QueryPlan): ProjDecision =
    if (plan.joins.nonEmpty) {
      // Joins are projection-only. Legacy bare params can't combine with joins (they force in-memory).
      if (!IndexingCapabilities.projectionEnabled || legacyParamsPresent(req)) JoinsNeedProjection
      else if (ProjectionReadiness.ready(bankId, entityName, plan)) UseProjection
      else PendingProjection
    } else if (!IndexingCapabilities.projectionEnabled || legacyParamsPresent(req) || ProjectionReadiness.planFields(plan).isEmpty) UseInMemory
    else if (ProjectionReadiness.ready(bankId, entityName, plan)) UseProjection
    else PendingProjection

  private def projectionList(entityName: String, bankId: Option[String], userId: Option[String], isPersonalEntity: Boolean, plan: QueryPlan): Future[JArray] =
    PostgresProjectionBackend.query(entityName, bankId, userId, isPersonalEntity, plan).map(JArray(_)).unsafeToFuture()(ioRuntime)

  // ----- row-level access (use_row_level_access) -----
  // When an entity opts into row-level access the per-entity GET/UPDATE/DELETE roles do NOT
  // gate access; the DynamicDataAccess ACL decides per row. Rows are fetched UNSCOPED (community
  // path) so ownership doesn't pre-filter, then the ACL gates. Row-level entities are local by
  // definition (§8.5 guard), so calling the local provider directly violates no abstraction.
  // See ideas/DYNAMIC_ENTITY_ROW_LEVEL_ACCESS.md §5.

  private def aclVend = DynamicDataAccessProvider.provider.vend
  private def dataVend = DynamicDataProvider.connectorMethodProvider.vend
  private def isRowLevel(bankId: Option[String], entityName: String): Boolean =
    DynamicEntityHelper.definitionOf(bankId, entityName).exists(_.useRowLevelAccess)

  private def rowLevelGet(req: Request[IO], cc: CallContext, bankId: Option[String], entityName: String, id: String): Future[JValue] = {
    val isGetAll = StringUtils.isBlank(id)
    val operation: DynamicEntityOperation = if (isGetAll) GET_ALL else GET_ONE
    val callContext0 = enrichCallContext(cc, operation, entityName, bankId, "")
    val operationId = callContext0.operationId.orNull
    for {
      _ <- failIf(beforeIntercept(callContext0, operationId), Some(callContext0))
      case (Full(u), callContext) <- authenticatedAccess(callContext0)
      (_, callContext) <- bankCheck(bankId, callContext)
      // Row-level: type-level get role is NOT required — the ACL decides per row.
      _ <- failIf(afterIntercept(callContext, operationId), callContext)
      // Row-level get-all is served in-memory (ACL-gated); joins require the projection backend.
      _ <- if (isGetAll && joinParamsPresent(req)) Helper.booleanToFuture(DynamicEntityJoinRequiresProjection, 400, cc = callContext) { false }
           else Future.successful(true)
      _ <- if (isGetAll) refuseUnreadableQueryFields(req, QueryPlan.empty, bankId, entityName, Some(u.userId), viaPublicAccess = false, callContext)
           else Future.successful(true)
      result <- if (isGetAll) Future {
                  // In-memory floor: fetch all rows (unscoped) and keep those the ACL marks readable.
                  // (The projection EXISTS backend for row-level get-all is a documented follow-up; the
                  // in-memory path is always correct, just not index-accelerated.)
                  val readable = aclVend.getReadableDynamicDataIds(bankId, entityName, u.userId).toSet
                  val readableRows = dataVend.getAllCommunity(bankId, entityName).filter(_.dynamicDataId.exists(readable.contains))
                  val readableJson: JArray = JArray(readableRows.map(r => parse(r.dataJson)))
                  val filtered = filterDynamicObjects(readableJson, queryParams(req))
                  listResponse(req, bankId, entityName, applyReadRestrictions(filtered, bankId, entityName, Some(u.userId)))
                } else {
                  val box: Box[JValue] = dataVend.getCommunity(bankId, entityName, id).map(it => parse(it.dataJson))
                  for {
                    // Hide existence: a row you cannot read is indistinguishable from a missing row (404).
                    _ <- Helper.booleanToFuture(notFoundMsg(entityName, id, bankId), 404, cc = callContext) {
                           box.isDefined && aclVend.allows(bankId, entityName, id, u.userId, DynamicDataAccessPermission.Read)
                         }
                  } yield {
                    val singleObject: JValue = unboxResult(box, entityName)
                    singleResponse(req, bankId, entityName, applyReadRestrictions(singleObject, bankId, entityName, Some(u.userId)))
                  }
                }
    } yield result
  }

  private def rowLevelPut(req: Request[IO], cc: CallContext, bankId: Option[String], entityName: String, id: String): Future[JValue] = {
    val callContext0 = enrichCallContext(cc, UPDATE, entityName, bankId, "")
    val operationId = callContext0.operationId.orNull
    for {
      _ <- failIf(beforeIntercept(callContext0, operationId), Some(callContext0))
      case (Full(u), callContext) <- authenticatedAccess(callContext0)
      (_, callContext) <- bankCheck(bankId, callContext)
      _ <- failIf(afterIntercept(callContext, operationId), callContext)
      json <- NewStyle.function.tryons(InvalidJsonFormat, 400, callContext) { parse(cc.httpBody.getOrElse("")) }
      existing: Box[JValue] = dataVend.getCommunity(bankId, entityName, id).map(it => parse(it.dataJson))
      _ <- Helper.booleanToFuture(notFoundMsg(entityName, id, bankId), 404, cc = callContext) { existing.isDefined }
      _ <- Helper.booleanToFuture(s"$UserHasMissingRoles update access on this row", 403, cc = callContext) {
             aclVend.allows(bankId, entityName, id, u.userId, DynamicDataAccessPermission.Update) }
      // Field-level write roles still apply on top of the row ACL.
      updateJson = preserveRestrictedOnPut(json.asInstanceOf[JObject], existing, writeRestrictedFieldsOf(bankId, entityName))
      box: Box[JValue] = dataVend.updateCommunity(bankId, entityName, updateJson, id, Some(u.userId)).map(it => parse(it.dataJson))
      singleObject: JValue = unboxResult(box, entityName)
    } yield singleResponse(req, bankId, entityName, singleObject)
  }

  private def rowLevelPatch(req: Request[IO], cc: CallContext, bankId: Option[String], entityName: String, id: String): Future[JValue] = {
    val callContext0 = enrichCallContext(cc, UPDATE, entityName, bankId, "")
    val operationId = callContext0.operationId.orNull
    for {
      _ <- failIf(beforeIntercept(callContext0, operationId), Some(callContext0))
      case (Full(u), callContext) <- authenticatedAccess(callContext0)
      (_, callContext) <- bankCheck(bankId, callContext)
      _ <- failIf(afterIntercept(callContext, operationId), callContext)
      json <- NewStyle.function.tryons(InvalidJsonFormat, 400, callContext) { parse(cc.httpBody.getOrElse("")) }
      bodyObj = json.asInstanceOf[JObject]
      // Row ACL replaces the entity-update role; per-field write roles still apply (requireEntityRole = false).
      _ <- Helper.booleanToFuture(s"$UserHasMissingRoles update access on this row", 403, cc = callContext) {
             aclVend.allows(bankId, entityName, id, u.userId, DynamicDataAccessPermission.Update) }
      missingRoles = missingPatchRoleNames(bodyObj.obj.map(_.name), bankId, entityName, u.userId, code.api.util.APIUtil.getConsumerPrimaryKey(callContext), requireEntityRole = false)
      _ <- Helper.booleanToFuture(s"$UserHasMissingRoles ${missingRoles.mkString(", ")}", 403, cc = callContext) { missingRoles.isEmpty }
      existing: Box[JValue] = dataVend.getCommunity(bankId, entityName, id).map(it => parse(it.dataJson))
      _ <- Helper.booleanToFuture(notFoundMsg(entityName, id, bankId), 404, cc = callContext) { existing.isDefined }
      mergedJson = mergePatch(DynamicEntityHelper.definitionOf(bankId, entityName), existing, bodyObj)
      box: Box[JValue] = dataVend.updateCommunity(bankId, entityName, mergedJson, id, Some(u.userId)).map(it => parse(it.dataJson))
      singleObject: JValue = unboxResult(box, entityName)
    } yield singleResponse(req, bankId, entityName, singleObject)
  }

  private def rowLevelDelete(req: Request[IO], cc: CallContext, bankId: Option[String], entityName: String, id: String): Future[JValue] = {
    val callContext0 = enrichCallContext(cc, DELETE, entityName, bankId, "")
    val operationId = callContext0.operationId.orNull
    for {
      _ <- failIf(beforeIntercept(callContext0, operationId), Some(callContext0))
      case (Full(u), callContext) <- authenticatedAccess(callContext0)
      (_, callContext) <- bankCheck(bankId, callContext)
      _ <- failIf(afterIntercept(callContext, operationId), callContext)
      existing: Box[JValue] = dataVend.getCommunity(bankId, entityName, id).map(it => parse(it.dataJson))
      _ <- Helper.booleanToFuture(notFoundMsg(entityName, id, bankId), 404, cc = callContext) { existing.isDefined }
      _ <- Helper.booleanToFuture(s"$UserHasMissingRoles delete access on this row", 403, cc = callContext) {
             aclVend.allows(bankId, entityName, id, u.userId, DynamicDataAccessPermission.Delete) }
      _ = dataVend.deleteCommunity(bankId, entityName, id, Some(u.userId))
      _ = aclVend.deleteAllForRow(bankId, entityName, id) // cascade the ACL rows for the deleted data row
    } yield JObject(Nil)
  }

  // ----- row-level access management: share / list / revoke (.../<Entity>/<id>/access) -----
  // §6. Authorisation: ACL CanGrant on the row OR the per-entity admin role. The owner holds
  // CanGrant via their bootstrap row, so they share their own records with no role (§8.1).

  private def boolField(o: JObject, name: String, default: Boolean): Boolean =
    (o \ name) match { case JBool(b) => b; case _ => default }
  private def strField(o: JObject, name: String): Option[String] =
    (o \ name) match { case JString(s) if s.nonEmpty => Some(s); case _ => None }

  private def rowAccessRowJson(a: code.DynamicData.DynamicDataAccessT): JObject =
    ("user_id" -> a.userId) ~
    ("can_read" -> a.canRead) ~
    ("can_update" -> a.canUpdate) ~
    ("can_delete" -> a.canDelete) ~
    ("can_grant" -> a.canGrant) ~
    ("granted_by" -> a.grantedBy)

  private def organisationAccessRowJson(a: code.DynamicData.DynamicDataOrganisationAccessT): JObject =
    ("organisation_id" -> a.organisationId) ~
    ("can_read" -> a.canRead) ~
    ("can_update" -> a.canUpdate) ~
    ("can_delete" -> a.canDelete) ~
    ("can_grant" -> a.canGrant) ~
    ("granted_by" -> a.grantedBy)

  // Grants to Users are listed under "access" and grants to Organisations under "organisation_access",
  // so a client that reads user_id from every "access" entry keeps working.
  private def rowAccessListJson(bankId: Option[String], entityName: String, dataId: String): JObject =
    ("access" -> JArray(aclVend.getAccessForRow(bankId, entityName, dataId).map(rowAccessRowJson))) ~
    ("organisation_access" -> JArray(aclVend.getOrganisationAccessForRow(bankId, entityName, dataId).map(organisationAccessRowJson)))

  // Shared preamble: before-intercept, auth, bank, flag-off (400), grant authorisation (403).
  private def rowAccessAuthorise(cc: CallContext, bankId: Option[String], entityName: String, id: String,
                                 operation: DynamicEntityOperation): Future[(User, Option[CallContext])] = {
    val callContext0 = enrichCallContext(cc, operation, entityName, bankId, "")
    val operationId = callContext0.operationId.orNull
    for {
      _ <- failIf(beforeIntercept(callContext0, operationId), Some(callContext0))
      case (Full(u), callContext) <- authenticatedAccess(callContext0)
      (_, callContext2) <- bankCheck(bankId, callContext)
      _ <- Helper.booleanToFuture(RowLevelAccessNotEnabled, 400, cc = callContext2) { isRowLevel(bankId, entityName) }
      _ <- Helper.booleanToFuture(s"$UserHasMissingRoles grant access on this row", 403, cc = callContext2) {
             aclVend.allows(bankId, entityName, id, u.userId, DynamicDataAccessPermission.Grant) ||
               holdsRowAccessRole(bankId, entityName, u.userId)
           }
    } yield (u, callContext2)
  }

  private def holdsRowAccessRole(bankId: Option[String], entityName: String, userId: String): Boolean =
    hasEntitlement(DynamicEntitySpace.bankIdOrSystem(bankId), userId, DynamicEntityInfo.canGrantRowAccessRole(entityName, bankId))

  // The creator's row is the only one its holder granted to themselves.
  private def creatorOf(bankId: Option[String], entityName: String, id: String): Option[String] =
    aclVend.getAccessForRow(bankId, entityName, id).find(a => a.grantedBy == a.userId).map(_.userId)

  private def listRowAccess(req: Request[IO], bankId: Option[String], entityName: String, id: String): IO[Response[IO]] =
    EndpointHelpers.executeAndRespond(req) { cc =>
      for {
        _ <- rowAccessAuthorise(cc, bankId, entityName, id, GET_ALL)
      } yield rowAccessListJson(bankId, entityName, id)
    }

  private def upsertRowAccess(req: Request[IO], bankId: Option[String], entityName: String, id: String): IO[Response[IO]] =
    EndpointHelpers.executeAndRespond(req) { cc =>
      for {
        (granter, callContext) <- rowAccessAuthorise(cc, bankId, entityName, id, UPDATE)
        json <- NewStyle.function.tryons(InvalidJsonFormat, 400, callContext) { parse(cc.httpBody.getOrElse("")) }
        entries = json match {
          case JArray(arr) => arr.collect { case o: JObject => o }
          case o: JObject  => List(o)
          case _           => Nil
        }
        _ <- Helper.booleanToFuture(InvalidRecordAccessEntry, 400, cc = callContext) {
               entries.nonEmpty && entries.forall(o => strField(o, "user_id").isDefined != strField(o, "organisation_id").isDefined)
             }
        unknownOrganisationIds = entries.flatMap(o => strField(o, "organisation_id"))
          .filterNot(organisationId => code.organisation.Organisations.getOrganisation(organisationId).isDefined)
        _ <- Helper.booleanToFuture(s"$RecordAccessOrganisationNotFound Current value: ${unknownOrganisationIds.mkString(", ")}", 404, cc = callContext) {
               unknownOrganisationIds.isEmpty
             }
        isRowAccessAdmin = holdsRowAccessRole(bankId, entityName, granter.userId)
        // without the Role, a sharer leaves their own and the creator's access alone
        protectedUserIds = (Set(granter.userId) ++ creatorOf(bankId, entityName, id)).filter(_ => !isRowAccessAdmin)
        _ <- Helper.booleanToFuture(RecordAccessOwnOrCreatorEntry, 403, cc = callContext) {
               !entries.flatMap(o => strField(o, "user_id")).exists(protectedUserIds.contains)
             }
        // without the Role, a sharer can only pass on rights they hold themselves
        granterHolds = (permission: DynamicDataAccessPermission) =>
          isRowAccessAdmin || aclVend.allows(bankId, entityName, id, granter.userId, permission)
        _ <- Helper.booleanToFuture(RecordAccessRightNotHeld, 403, cc = callContext) {
               entries.forall { o =>
                 val canGrantDefault = strField(o, "user_id").isDefined
                 (!boolField(o, "can_read", default = false) || granterHolds(DynamicDataAccessPermission.Read)) &&
                   (!boolField(o, "can_update", default = false) || granterHolds(DynamicDataAccessPermission.Update)) &&
                   (!boolField(o, "can_delete", default = false) || granterHolds(DynamicDataAccessPermission.Delete)) &&
                   (!boolField(o, "can_grant", default = canGrantDefault) || granterHolds(DynamicDataAccessPermission.Grant))
               }
             }
        _ = entries.foreach { o =>
              (strField(o, "user_id"), strField(o, "organisation_id")) match {
                case (Some(grantUserId), _) =>
                  aclVend.grant(bankId, entityName, id, grantUserId,
                    canRead = boolField(o, "can_read", default = false),
                    canUpdate = boolField(o, "can_update", default = false),
                    canDelete = boolField(o, "can_delete", default = false),
                    canGrant = boolField(o, "can_grant", default = true), // §8.1: re-share by default
                    grantedBy = granter.userId)
                case (None, Some(grantOrganisationId)) =>
                  // can_grant defaults to false here: with it, every member could change the access list,
                  // including removing the person who shared the record.
                  aclVend.grantToOrganisation(bankId, entityName, id, grantOrganisationId,
                    canRead = boolField(o, "can_read", default = false),
                    canUpdate = boolField(o, "can_update", default = false),
                    canDelete = boolField(o, "can_delete", default = false),
                    canGrant = boolField(o, "can_grant", default = false),
                    grantedBy = granter.userId)
                case _ =>
              }
            }
      } yield rowAccessListJson(bankId, entityName, id)
    }

  private def revokeRowAccess(req: Request[IO], bankId: Option[String], entityName: String, id: String, grantUserId: String): IO[Response[IO]] =
    EndpointHelpers.executeAndRespond(req) { cc =>
      for {
        (revoker, callContext) <- rowAccessAuthorise(cc, bankId, entityName, id, DELETE)
        // without the Role, nobody can take away the creator's access
        _ <- Helper.booleanToFuture(RecordAccessOwnOrCreatorEntry, 403, cc = callContext) {
               !creatorOf(bankId, entityName, id).contains(grantUserId) || holdsRowAccessRole(bankId, entityName, revoker.userId)
             }
        removed = aclVend.revoke(bankId, entityName, id, grantUserId).getOrElse(0) // cascades to downstream grants (§7)
      } yield (("revoked_count" -> removed): JObject)
    }

  private def revokeOrganisationRowAccess(req: Request[IO], bankId: Option[String], entityName: String, id: String, grantOrganisationId: String): IO[Response[IO]] =
    EndpointHelpers.executeAndRespond(req) { cc =>
      for {
        _ <- rowAccessAuthorise(cc, bankId, entityName, id, DELETE)
        removed = aclVend.revokeOrganisation(bankId, entityName, id, grantOrganisationId).getOrElse(0)
      } yield (("revoked_count" -> removed): JObject)
    }

  // ----- generic endpoint (authenticated, system / bank / personal) -----

  private def genericGet(req: Request[IO], bankId: Option[String], entityName: String, id: String, isPersonalEntity: Boolean): IO[Response[IO]] =
    EndpointHelpers.executeAndRespond(req) { cc =>
      if (isRowLevel(bankId, entityName)) rowLevelGet(req, cc, bankId, entityName, id)
      else _genericGet(req, cc, bankId, entityName, id, isPersonalEntity)
    }

  private def _genericGet(req: Request[IO], cc: CallContext, bankId: Option[String], entityName: String, id: String, isPersonalEntity: Boolean): Future[JValue] = {
      val isGetAll = StringUtils.isBlank(id)
      val operation: DynamicEntityOperation = if (isGetAll) GET_ALL else GET_ONE
      val callContext0 = enrichCallContext(cc, operation, entityName, bankId, if (isPersonalEntity) "my" else "")
      val operationId = callContext0.operationId.orNull
      for {
        _ <- failIf(beforeIntercept(callContext0, operationId), Some(callContext0))
        (boxUser, callContext) <- authenticatedAccess(callContext0)
        userIdOpt = boxUser.map(_.userId).toOption
        (_, callContext) <- bankCheck(bankId, callContext)
        personalRequiresRole = DynamicEntityHelper.definitionOf(bankId, entityName).exists(_.personalRequiresRole)
        _ <- consentCoversPersonalResource(bankId, entityName, isPersonalEntity, "read", boxUser, callContext)
        _ <- if (isPersonalEntity && !personalRequiresRole) Future.successful(true)
             else checkEntityRole(bankId, entityName, boxUser, DynamicEntityInfo.canGetRole(entityName, bankId), callContext)
        _ <- failIf(afterIntercept(callContext, operationId), callContext)
        queryPlan <- if (isGetAll) buildQueryPlan(req, bankId, entityName, callContext) else Future.successful(QueryPlan.empty)
        _ <- if (isGetAll) refuseUnreadableQueryFields(req, queryPlan, bankId, entityName, userIdOpt, viaPublicAccess = false, callContext)
             else Future.successful(true)
        decision = if (isGetAll) decideProjection(req, bankId, entityName, queryPlan) else UseInMemory
        _ <- if (decision == JoinsNeedProjection) Helper.booleanToFuture(DynamicEntityJoinRequiresProjection, 400, cc = callContext) { false }
             else Future.successful(true)
        _ <- if (decision == PendingProjection) Helper.booleanToFuture(DynamicEntityFieldNotYetQueryable, 409, cc = callContext) { false }
             else Future.successful(true)
        // Projection path: serve the list from SQL, skipping the fetch-all connector call.
        projList <- if (decision == UseProjection) projectionList(entityName, bankId, personalRowOwner(userIdOpt, isPersonalEntity), isPersonalEntity, queryPlan).map(Option(_))
                    else Future.successful(Option.empty[JArray])
        (box, _) <- if (decision == UseProjection) Future.successful((net.liftweb.common.Empty: Box[JValue], callContext))
                    else NewStyle.function.invokeDynamicConnector(operation, entityName, None, Option(id).filter(StringUtils.isNotBlank), bankId, None, userIdOpt, isPersonalEntity, Some(cc))
        _ <- if (decision == UseProjection) Future.successful(true)
             else Helper.booleanToFuture(notFoundMsg(entityName, id, bankId), 404, cc = callContext) { box.isDefined }
      } yield {
        if (isGetAll) {
          val filtered: JArray = projList.getOrElse {
            val resultList: JArray = unboxResult(box.asInstanceOf[Box[JArray]], entityName)
            val legacyFiltered = filterDynamicObjects(resultList, queryParams(req))
            applyQueryPlan(legacyFiltered, queryPlan, deIndexedFields(bankId, entityName))
          }
          listResponse(req, bankId, entityName, applyReadRestrictions(filtered, bankId, entityName, userIdOpt))
        } else {
          val singleObject: JValue = unboxResult(box.asInstanceOf[Box[JValue]], entityName)
          singleResponse(req, bankId, entityName, applyReadRestrictions(singleObject, bankId, entityName, userIdOpt))
        }
      }
    }

  private def genericPost(req: Request[IO], bankId: Option[String], entityName: String, isPersonalEntity: Boolean): IO[Response[IO]] =
    EndpointHelpers.executeFutureCreated(req) {
      val cc = req.callContext
      val callContext0 = enrichCallContext(cc, CREATE, entityName, bankId, if (isPersonalEntity) "my" else "")
      val operationId = callContext0.operationId.orNull
      for {
        _ <- failIf(beforeIntercept(callContext0, operationId), Some(callContext0))
        (boxUser, callContext) <- authenticatedAccess(callContext0)
        userIdOpt = boxUser.map(_.userId).toOption
        (_, callContext) <- bankCheck(bankId, callContext)
        personalRequiresRole = DynamicEntityHelper.definitionOf(bankId, entityName).exists(_.personalRequiresRole)
        _ <- consentCoversPersonalResource(bankId, entityName, isPersonalEntity, "write", boxUser, callContext)
        _ <- if (isPersonalEntity && !personalRequiresRole) Future.successful(true)
             else checkEntityRole(bankId, entityName, boxUser, DynamicEntityInfo.canCreateRole(entityName, bankId), callContext)
        _ <- failIf(afterIntercept(callContext, operationId), callContext)
        json <- NewStyle.function.tryons(InvalidJsonFormat, 400, callContext) { com.openbankproject.commons.util.JsonAliases.parse(cc.httpBody.getOrElse("")) }
        // Write-restricted fields are never set via POST; strip them before persisting.
        createJson = stripFields(json.asInstanceOf[JObject], writeRestrictedFieldsOf(bankId, entityName))
        (box, _) <- NewStyle.function.invokeDynamicConnector(CREATE, entityName, Some(createJson), None, bankId, None, userIdOpt, isPersonalEntity, Some(cc))
        singleObject: JValue = unboxResult(box.asInstanceOf[Box[JValue]], entityName)
        // Row-level access: bootstrap the owner ACL row (R/U/D + Grant) so the creator can read,
        // edit, and share their own record with no role and no meta-admin hop (§4 / §8.1).
        _ = if (isRowLevel(bankId, entityName)) (singleObject \ DynamicEntityHelper.createEntityId(entityName)) match {
              case JString(rid) =>
                userIdOpt.foreach(uid => aclVend.grant(bankId, entityName, rid, uid, canRead = true, canUpdate = true, canDelete = true, canGrant = true, grantedBy = uid))
              case _ =>
            }
      } yield singleResponse(req, bankId, entityName, singleObject)
    }

  private def genericPut(req: Request[IO], bankId: Option[String], entityName: String, id: String, isPersonalEntity: Boolean): IO[Response[IO]] =
    EndpointHelpers.executeAndRespond(req) { cc =>
      if (isRowLevel(bankId, entityName)) rowLevelPut(req, cc, bankId, entityName, id)
      else _genericPut(req, cc, bankId, entityName, id, isPersonalEntity)
    }

  private def _genericPut(req: Request[IO], cc: CallContext, bankId: Option[String], entityName: String, id: String, isPersonalEntity: Boolean): Future[JValue] = {
      val callContext0 = enrichCallContext(cc, UPDATE, entityName, bankId, if (isPersonalEntity) "my" else "")
      val operationId = callContext0.operationId.orNull
      for {
        _ <- failIf(beforeIntercept(callContext0, operationId), Some(callContext0))
        (boxUser, callContext) <- authenticatedAccess(callContext0)
        userIdOpt = boxUser.map(_.userId).toOption
        (_, callContext) <- bankCheck(bankId, callContext)
        personalRequiresRole = DynamicEntityHelper.definitionOf(bankId, entityName).exists(_.personalRequiresRole)
        _ <- consentCoversPersonalResource(bankId, entityName, isPersonalEntity, "write", boxUser, callContext)
        _ <- if (isPersonalEntity && !personalRequiresRole) Future.successful(true)
             else checkEntityRole(bankId, entityName, boxUser, DynamicEntityInfo.canUpdateRole(entityName, bankId), callContext)
        _ <- failIf(afterIntercept(callContext, operationId), callContext)
        json <- NewStyle.function.tryons(InvalidJsonFormat, 400, callContext) { com.openbankproject.commons.util.JsonAliases.parse(cc.httpBody.getOrElse("")) }
        (existing, _) <- NewStyle.function.invokeDynamicConnector(GET_ONE, entityName, None, Some(id), bankId, None, userIdOpt, isPersonalEntity, Some(cc))
        _ <- Helper.booleanToFuture(notFoundMsg(entityName, id, bankId), 404, cc = callContext) { existing.isDefined }
        // Write-restricted fields are not updated via PUT; preserve their existing values.
        updateJson = preserveRestrictedOnPut(json.asInstanceOf[JObject], existing.asInstanceOf[Box[JValue]], writeRestrictedFieldsOf(bankId, entityName))
        (box: Box[JValue], _) <- NewStyle.function.invokeDynamicConnector(UPDATE, entityName, Some(updateJson), Some(id), bankId, None, userIdOpt, isPersonalEntity, Some(cc))
        singleObject: JValue = unboxResult(box, entityName)
      } yield singleResponse(req, bankId, entityName, singleObject)
    }

  private def genericPatch(req: Request[IO], bankId: Option[String], entityName: String, id: String, isPersonalEntity: Boolean): IO[Response[IO]] =
    EndpointHelpers.executeAndRespond(req) { cc =>
      if (isRowLevel(bankId, entityName)) rowLevelPatch(req, cc, bankId, entityName, id)
      else _genericPatch(req, cc, bankId, entityName, id, isPersonalEntity)
    }

  private def _genericPatch(req: Request[IO], cc: CallContext, bankId: Option[String], entityName: String, id: String, isPersonalEntity: Boolean): Future[JValue] = {
      val callContext0 = enrichCallContext(cc, UPDATE, entityName, bankId, if (isPersonalEntity) "my" else "")
      val operationId = callContext0.operationId.orNull
      for {
        _ <- failIf(beforeIntercept(callContext0, operationId), Some(callContext0))
        (boxUser, callContext) <- authenticatedAccess(callContext0)
        userIdOpt = boxUser.map(_.userId).toOption
        (_, callContext) <- bankCheck(bankId, callContext)
        personalRequiresRole = DynamicEntityHelper.definitionOf(bankId, entityName).exists(_.personalRequiresRole)
        _ <- failIf(afterIntercept(callContext, operationId), callContext)
        json <- NewStyle.function.tryons(InvalidJsonFormat, 400, callContext) { com.openbankproject.commons.util.JsonAliases.parse(cc.httpBody.getOrElse("")) }
        bodyObj = json.asInstanceOf[JObject]
        // Per-field authorisation: each field present in the body needs the role that governs it — its field
        // write role if write-restricted, otherwise the entity update role. No blanket entity-update precondition.
        // For a personal entity without a required role, the entity role on unrestricted fields is skipped.
        _ <- consentCoversPersonalResource(bankId, entityName, isPersonalEntity, "write", boxUser, callContext)
        requireEntityRole = !(isPersonalEntity && !personalRequiresRole)
        missingRoles = missingPatchRoleNames(bodyObj.obj.map(_.name), bankId, entityName, boxUser.map(_.userId).openOr(""), code.api.util.APIUtil.getConsumerPrimaryKey(callContext), requireEntityRole)
        _ <- Helper.booleanToFuture(s"$UserHasMissingRoles ${missingRoles.mkString(", ")}", 403, cc = callContext) { missingRoles.isEmpty }
        (existing, _) <- NewStyle.function.invokeDynamicConnector(GET_ONE, entityName, None, Some(id), bankId, None, userIdOpt, isPersonalEntity, Some(cc))
        _ <- Helper.booleanToFuture(notFoundMsg(entityName, id, bankId), 404, cc = callContext) { existing.isDefined }
        // PATCH = partial update: merge incoming fields over the existing record.
        mergedJson = mergePatch(DynamicEntityHelper.definitionOf(bankId, entityName), existing.asInstanceOf[Box[JValue]], bodyObj)
        (box: Box[JValue], _) <- NewStyle.function.invokeDynamicConnector(UPDATE, entityName, Some(mergedJson), Some(id), bankId, None, userIdOpt, isPersonalEntity, Some(cc))
        singleObject: JValue = unboxResult(box, entityName)
      } yield singleResponse(req, bankId, entityName, singleObject)
    }

  private def genericDelete(req: Request[IO], bankId: Option[String], entityName: String, id: String, isPersonalEntity: Boolean): IO[Response[IO]] =
    EndpointHelpers.executeAndRespond(req) { cc =>
      if (isRowLevel(bankId, entityName)) rowLevelDelete(req, cc, bankId, entityName, id)
      else _genericDelete(req, cc, bankId, entityName, id, isPersonalEntity)
    }

  private def _genericDelete(req: Request[IO], cc: CallContext, bankId: Option[String], entityName: String, id: String, isPersonalEntity: Boolean): Future[JValue] = {
      val callContext0 = enrichCallContext(cc, DELETE, entityName, bankId, if (isPersonalEntity) "my" else "")
      val operationId = callContext0.operationId.orNull
      for {
        _ <- failIf(beforeIntercept(callContext0, operationId), Some(callContext0))
        (boxUser, callContext) <- authenticatedAccess(callContext0)
        userIdOpt = boxUser.map(_.userId).toOption
        (_, callContext) <- bankCheck(bankId, callContext)
        personalRequiresRole = DynamicEntityHelper.definitionOf(bankId, entityName).exists(_.personalRequiresRole)
        _ <- consentCoversPersonalResource(bankId, entityName, isPersonalEntity, "write", boxUser, callContext)
        _ <- if (isPersonalEntity && !personalRequiresRole) Future.successful(true)
             else checkEntityRole(bankId, entityName, boxUser, DynamicEntityInfo.canDeleteRole(entityName, bankId), callContext)
        _ <- failIf(afterIntercept(callContext, operationId), callContext)
        (existing, _) <- NewStyle.function.invokeDynamicConnector(GET_ONE, entityName, None, Some(id), bankId, None, userIdOpt, isPersonalEntity, Some(cc))
        _ <- Helper.booleanToFuture(notFoundMsg(entityName, id, bankId), 404, cc = callContext) { existing.isDefined }
        (box, _) <- NewStyle.function.invokeDynamicConnector(DELETE, entityName, None, Some(id), bankId, None, userIdOpt, isPersonalEntity, Some(cc))
        _: JBool = unboxResult(box.asInstanceOf[Box[JBool]], entityName)
      } yield JObject(Nil)
    }

  // ----- public endpoint (anonymous, read-only; before-interceptors only, no role) -----

  private def publicGet(req: Request[IO], bankId: Option[String], entityName: String, id: String): IO[Response[IO]] =
    EndpointHelpers.executeAndRespond(req) { cc =>
      val isGetAll = StringUtils.isBlank(id)
      val operation: DynamicEntityOperation = if (isGetAll) GET_ALL else GET_ONE
      val callContext0 = enrichCallContext(cc, operation, entityName, bankId, "public")
      val operationId = callContext0.operationId.orNull
      for {
        _ <- failIf(beforeIntercept(callContext0, operationId), Some(callContext0))
        (_, callContext) <- anonymousAccess(callContext0)
        (_, callContext) <- bankCheck(bankId, callContext)
        queryPlan <- if (isGetAll) buildQueryPlan(req, bankId, entityName, callContext) else Future.successful(QueryPlan.empty)
        _ <- if (isGetAll) refuseUnreadableQueryFields(req, queryPlan, bankId, entityName, None, viaPublicAccess = true, callContext)
             else Future.successful(true)
        // Public reads are in-memory only; joins require the projection backend.
        _ <- if (queryPlan.joins.nonEmpty) Helper.booleanToFuture(DynamicEntityJoinRequiresProjection, 400, cc = callContext) { false }
             else Future.successful(true)
        (box, _) <- NewStyle.function.invokeDynamicConnector(operation, entityName, None, Option(id).filter(StringUtils.isNotBlank), bankId, None, None, false, Some(cc))
        _ <- Helper.booleanToFuture(notFoundMsg(entityName, id, bankId), 404, cc = callContext) { box.isDefined }
      } yield {
        if (isGetAll) {
          val resultList: JArray = unboxResult(box.asInstanceOf[Box[JArray]], entityName)
          val legacyFiltered = filterDynamicObjects(resultList, queryParams(req))
          val filtered = applyQueryPlan(legacyFiltered, queryPlan, deIndexedFields(bankId, entityName))
          listResponse(req, bankId, entityName, applyReadRestrictions(filtered, bankId, entityName, None, viaPublicAccess = true), showUserIds = false)
        } else {
          val singleObject: JValue = unboxResult(box.asInstanceOf[Box[JValue]], entityName)
          singleResponse(req, bankId, entityName, applyReadRestrictions(singleObject, bankId, entityName, None, viaPublicAccess = true), showUserIds = false)
        }
      }
    }

  // ----- community endpoint (authenticated + CanGet role, read-only, ALL records) -----

  private def communityGet(req: Request[IO], bankId: Option[String], entityName: String, id: String): IO[Response[IO]] =
    EndpointHelpers.executeAndRespond(req) { cc =>
      val isGetAll = StringUtils.isBlank(id)
      val operation: DynamicEntityOperation = if (isGetAll) GET_ALL else GET_ONE
      val callContext0 = enrichCallContext(cc, operation, entityName, bankId, "community")
      val operationId = callContext0.operationId.orNull
      for {
        _ <- failIf(beforeIntercept(callContext0, operationId), Some(callContext0))
        case (Full(u), callContext) <- authenticatedAccess(callContext0)
        (_, callContext) <- bankCheck(bankId, callContext)
        _ <- NewStyle.function.hasEntitlement(DynamicEntitySpace.bankIdOrSystem(bankId), u.userId, DynamicEntityInfo.canGetRole(entityName, bankId), callContext)
        _ <- failIf(afterIntercept(callContext, operationId), callContext)
        queryPlan <- if (isGetAll) buildQueryPlan(req, bankId, entityName, callContext) else Future.successful(QueryPlan.empty)
        _ <- if (isGetAll) refuseUnreadableQueryFields(req, queryPlan, bankId, entityName, Some(u.userId), viaPublicAccess = false, callContext)
             else Future.successful(true)
        // Community reads are in-memory only; joins require the projection backend.
        _ <- if (queryPlan.joins.nonEmpty) Helper.booleanToFuture(DynamicEntityJoinRequiresProjection, 400, cc = callContext) { false }
             else Future.successful(true)
      } yield {
        if (isGetAll) {
          val resultList: List[JObject] = DynamicDataProvider.connectorMethodProvider.vend.getAllDataJsonCommunity(bankId, entityName)
          val resultArray = JArray(resultList)
          val legacyFiltered = filterDynamicObjects(resultArray, queryParams(req))
          val filtered = applyQueryPlan(legacyFiltered, queryPlan, deIndexedFields(bankId, entityName))
          listResponse(req, bankId, entityName, applyReadRestrictions(filtered, bankId, entityName, Some(u.userId)))
        } else {
          val singleResult = DynamicDataProvider.connectorMethodProvider.vend.getCommunity(bankId, entityName, id)
          val singleObject: JValue = singleResult match {
            case Full(data) => com.openbankproject.commons.util.JsonAliases.parse(data.dataJson)
            case _ => throw new RuntimeException(notFoundMsg(entityName, id, bankId))
          }
          singleResponse(req, bankId, entityName, applyReadRestrictions(singleObject, bankId, entityName, Some(u.userId)))
        }
      }
    }

  // ----- dispatch -----

  /**
   * Match the remaining path segments (after `/obp/dynamic-entity`) against the same
   * extractors the Lift dispatcher used.  Order public -> community -> generic mirrors
   * OBPAPIDynamicEntity.routes.  No match -> OptionT.none (request falls through the chain).
   */
  private def dispatch(req: Request[IO], rest: List[String], apiVersion: String): OptionT[IO, Response[IO]] = {
    val handlerOpt: Option[Request[IO] => IO[Response[IO]]] = (req.method, rest) match {
      case (Method.GET, PublicEntityName(bankId, entityName, id)) =>
        Some(r => publicGet(r, bankId, entityName, id))
      case (Method.GET, CommunityEntityName(bankId, entityName, id)) =>
        Some(r => communityGet(r, bankId, entityName, id))
      // Row-level access management — must precede the generic EntityName match.
      case (Method.GET, EntityAccessName(bankId, entityName, id, None)) =>
        Some(r => listRowAccess(r, bankId, entityName, id))
      case (Method.PUT, EntityAccessName(bankId, entityName, id, None)) =>
        Some(r => upsertRowAccess(r, bankId, entityName, id))
      case (Method.DELETE, EntityAccessName(bankId, entityName, id, Some(grantUserId))) =>
        Some(r => revokeRowAccess(r, bankId, entityName, id, grantUserId))
      case (Method.DELETE, EntityOrganisationAccessName(bankId, entityName, id, grantOrganisationId)) =>
        Some(r => revokeOrganisationRowAccess(r, bankId, entityName, id, grantOrganisationId))
      case (method, EntityName(bankId, entityName, id, isPersonalEntity)) =>
        method match {
          case Method.GET    => Some(r => genericGet(r, bankId, entityName, id, isPersonalEntity))
          case Method.POST   => Some(r => genericPost(r, bankId, entityName, isPersonalEntity))
          case Method.PUT    => Some(r => genericPut(r, bankId, entityName, id, isPersonalEntity))
          case Method.PATCH  => Some(r => genericPatch(r, bankId, entityName, id, isPersonalEntity))
          case Method.DELETE => Some(r => genericDelete(r, bankId, entityName, id, isPersonalEntity))
          case _             => None
        }
      case _ => None
    }

    handlerOpt match {
      case None => OptionT.none[IO, Response[IO]]
      case Some(handler) =>
        OptionT.liftF {
          Http4sCallContextBuilder.fromRequest(req, apiVersion).flatMap { cc =>
            val reqWithCc = req.withAttribute(Http4sRequestAttributes.callContextKey, cc)
            val io = handler(reqWithCc)
            val work =
              if (req.method == Method.GET || req.method == Method.HEAD) io
              else resolveCallerOutsideTheTransaction(cc) *> RequestScopeConnection.withBusinessDBTransaction(io)
            withinEndpointTimeout(req, Constant.longEndpointTimeoutInMillis)(work)
          }
        }
    }
  }

  /** A call that runs too long gets a 504; stopping it rolls back and frees its connection. */
  private[entity] def withinEndpointTimeout(req: Request[IO], timeoutMs: Long)(work: IO[Response[IO]]): IO[Response[IO]] =
    work.timeoutTo(timeoutMs.millis, ResourceDocMiddleware.timeoutResponse(req, timeoutMs))

  /**
   * Authenticate the caller before the write transaction opens.
   *
   * Authenticating a consent request writes: it creates the consent's user and copies the consent's
   * Roles onto it. Inside the transaction those writes stay uncommitted, and the checks the handler runs
   * next read on other connections, so they would not see them: the consent's Role looks missing (403),
   * and personal rows are owned by the consent user instead of the human who granted the consent. Done
   * first, outside any transaction, the writes are committed by the time the handler reads them. The
   * handler still authenticates for itself; this pass only has to leave the committed state behind,
   * so its outcome is not used and a failure is left for the handler to report.
   *
   * ResourceDocMiddleware does the same for every other endpoint (it validates before it opens a
   * transaction); this service builds its own request scope, so it has to do it here.
   */
  private def resolveCallerOutsideTheTransaction(cc: CallContext): IO[Unit] =
    IO.fromFuture(IO(code.api.util.APIUtil.resolveCallerWithoutRateLimiting(cc))).attempt.void

  /** Entry point wired into Http4sApp.baseServices. */
  lazy val wrappedRoutesDynamicEntity: HttpRoutes[IO] =
    Kleisli[HttpF, Request[IO], Response[IO]] { (req: Request[IO]) =>
      req.uri.path.segments.map(_.encoded).toList match {
        case standard :: version :: rest if standard == apiStandard && version == apiVersionString =>
          dispatch(req, rest, apiVersionString)
        case _ =>
          OptionT.none[IO, Response[IO]]
      }
    }

  private val v700String = com.openbankproject.commons.util.ApiVersion.v7_0_0.toString // "v7.0.0"

  /**
   * The v7.0.0 data URLs: `/obp/v7.0.0/banks/BANK_ID/dynamic-entities/...`, where BANK_ID is a bank's
   * id or SYS for the system space, and what follows is the same as after `/obp/dynamic-entity/`
   * (`ENTITY[/ID]`, `my/ENTITY[/ID]`, `public/...`, `community/...`, `ENTITY/ID/access[/USER_ID]`).
   *
   * One URL shape serves every space, so the space comes first and is always named. The path is
   * rewritten into the unversioned shape and handed to the same dispatcher, so both URL families run
   * the same checks against the same storage; the only difference is that a v7.0.0 response names its
   * space even when it is SYS. The `dynamic-entities` segment keeps an entity called, say, `accounts`
   * from colliding with `/banks/BANK_ID/accounts`. Wired into Http4s700 ahead of its bridge to v6.0.0.
   * See DYNAMIC_ENTITY_SPACE_MODEL_PLAN.md, phase 6.
   */
  lazy val wrappedRoutesDynamicEntityV700: HttpRoutes[IO] =
    Kleisli[HttpF, Request[IO], Response[IO]] { (req: Request[IO]) =>
      req.uri.path.segments.map(_.encoded).toList match {
        case standard :: version :: "banks" :: bankIdInUrl :: "dynamic-entities" :: rest
          if standard == apiStandard && version == v700String =>
          val unversionedRest = DynamicEntitySpace.bankIdOrNoneForSystem(bankIdInUrl) match {
            case Some(bankId) => "banks" :: bankId :: rest
            case None         => rest
          }
          dispatch(req.withAttribute(namesEverySpaceKey, true), unversionedRest, v700String)
        case _ =>
          OptionT.none[IO, Response[IO]]
      }
    }
}

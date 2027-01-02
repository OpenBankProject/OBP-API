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

package code.api.sweep

import com.openbankproject.commons.util.ClassTagExtraction.*
import java.io.File

import cats.effect.unsafe.IORuntime
import code.accountholders.AccountHolders
import code.api.RequestHeader
import code.api.util.APIUtil.generateUUID
import code.api.util.{Consent, DBUtil, DoobieUtil}
import code.api.v3_1_0.ConsentJsonV310
import code.api.v4_0_0.PostApiCollectionJson400
import code.api.v7_0_0.JSONFactory700.CreateAccountRequestJsonV700
import code.setup.{DefaultUsers, ServerSetupWithTestData}
import code.users.{AttributionPolicy, UserReference}
import com.openbankproject.commons.model.{AccountId, AmountOfMoneyJsonV121, BankId}
import org.json4s.{Extraction, JValue, jvalue2extractable, jvalue2monadic}
import org.json4s.JsonAST.{JArray, JObject}
import org.json4s.JsonDSL._
import org.json4s.native.JsonMethods.{compact, render}
import org.scalatest.Tag

import scala.io.Source
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic

/**
 * This suite checks that what an agent creates ends up owned by the person it acts for, rather
 * than by the throwaway identity the Consent gave it. It is item 3 of Phase 4 in
 * ON_BEHALF_OF_USER_ID_PLAN.md.
 *
 * It is the complement of ExplicitTargetConsentUserSweepTest. That suite covers the half of the doctrine
 * where the caller names a target by id and is refused; this one covers the half where the caller
 * means "me" and the provider silently redirects the write to the human the Consent was granted by.
 * The caller here IS a consent user, driven by a real Consent JWT minted over the wire.
 *
 * ── Why this is a ratchet and not the sweep the plan described ──
 *
 * The plan says: "call every UseOnBehalfOfUserId create endpoint with the consent JWT; assert no
 * row in any such table references the consent user's id". Taken literally that suite is red on the
 * day it is written and stays red for months, because Phase 2 wires the providers a table at a
 * time and most UseOnBehalfOfUserId and Reject references are still in UserReference.notYetWired
 * (the first scenario logs the current counts). A permanently
 * red suite is one people learn to ignore, which is the same reasoning AuthSweepTest's
 * expectedAuthDeviation records for its own two entries.
 *
 * So the shape is: an explicit inventory of what is NOT yet wired, which may only shrink. Three
 * scenarios, each answering a different question:
 *
 *  1. INVENTORY (source scan). Every reference is either used somewhere in main, or listed in
 *     notYetWired with a reason. A reference that is neither fails -- that is a new table nobody
 *     decided about. A listed reference that HAS become used also fails, so wiring one up forces
 *     the list to shrink and the list can never quietly outlive the gap it describes.
 *
 *  2. OWNERSHIP (runtime, the real property). A consent user creates an account over HTTP; the
 *     account holder must be the human, and no row anywhere in any UseOnBehalfOfUserId column may
 *     reference the consent user -- except in the tables the inventory says are not wired yet.
 *
 *  3. THE SCAN ITSELF WORKS (runtime, negative control). The same consent user creates an API
 *     collection, whose reference (ApiCollection_UserId) is NOT wired. The scan must find that row.
 *     Without this, scenario 2 passes just as happily if the scan is silently looking at nothing --
 *     which is the failure mode a table-driven assertion has and a hand-written one does not.
 */
class OnBehalfOfOwnershipSweepTest extends ServerSetupWithTestData with DefaultUsers with SweepFixtures {

  object OnBehalfOfOwnership extends Tag("OnBehalfOfOwnership")

  implicit val runtime: IORuntime = IORuntime.global

  /**
   * This is UserReference.notYetWired keyed by reference name, the form the source scan produces.
   *
   * The list itself lives in UserReference, next to the policies, so that the "On Behalf Of"
   * Glossary item can render it. It is still written out by hand there rather than derived from
   * "what main does not reference". A derived list would agree with reality by construction: the
   * undecided check could never fail, because anything missing would be added to the list at the
   * same moment; and the staleness check could never fail either. Both assertions would be
   * checking the list against a copy of itself, which is the failure mode
   * SweepCoverageDriftCheckTest exists to prevent elsewhere in this package. Spelling the names
   * out is what makes adding a table a decision somebody has to take.
   */
  private val notYetWired: Map[String, String] =
    UserReference.notYetWired.map { case (ref, why) => ref.name -> why.reason }

  // ── which references main actually uses ────────────────────────────────────

  private def mainSourceRoot: File =
    List(new File("src/main/scala/code"), new File("obp-api/src/main/scala/code"))
      .find(_.isDirectory)
      .getOrElse(fail("cannot locate the main sources - this guard must not pass by failing to look"))

  private def scalaFilesUnder(dir: File): List[File] =
    Option(dir.listFiles).toList.flatten.flatMap { f =>
      if (f.isDirectory) scalaFilesUnder(f)
      else if (f.getName.endsWith(".scala")) List(f) else Nil
    }

  /**
   * This is the set of reference names mentioned anywhere in the main sources, outside the policy
   * file itself.
   *
   * "Mentioned" is weaker than "applied correctly" -- a provider could name the reference and still
   * store the wrong id. That stronger question is what scenario 2 answers at runtime; this one only
   * has to separate "somebody has been here" from "nobody has", which is exactly what the ratchet
   * needs to know.
   *
   * Comments are stripped first, and that is load-bearing rather than tidiness. Documenting a
   * reference is not wiring it: on 2026-09-15 a doc comment on LiftUsers.attributionOf explaining
   * WHY a consent user cannot create a Consent named `UserReference.Consent_UserId` in prose, and
   * the ratchet promptly reported the (entirely correct) Consent_UserId exemption as stale. A guard
   * that fires when someone writes a comment teaches people to write fewer comments, and worse,
   * lets a reference be marked wired without a single call site.
   *
   * The pattern has to admit `_`: reference names carry one at the table/column boundary
   * (Bank_CreatedByUserId). Without it the match stops at the table half, which is not a name in
   * `all`, so the intersect drops it and every wired reference reads as unwired.
   */
  private lazy val usedInMain: Set[String] = {
    val names = UserReference.all.map(_.name).toSet
    val pattern = """UserReference\.([A-Za-z_]+)""".r
    scalaFilesUnder(mainSourceRoot)
      .filterNot(_.getPath.endsWith("code/users/UserReference.scala"))
      .flatMap { f =>
        val source = Source.fromFile(f, "UTF-8")
        try pattern.findAllMatchIn(withoutComments(source.mkString)).map(_.group(1)).toList
        finally source.close()
      }
      .toSet
      .intersect(names)
  }

  /**
   * This returns the given Scala source with its block, scaladoc and line comments blanked out, so
   * that a name appearing only in a comment is not mistaken for a use of it.
   *
   * Deliberately a pair of regexes rather than a lexer: the only thing read out of the result is
   * `UserReference.Xxx`, so the one way this can be wrong -- a `//` inside a string literal
   * truncating the rest of that line -- would have to be followed by a UserReference mention in
   * the same literal to matter, which no call site looks like.
   */
  private def withoutComments(source: String): String =
    source
      .replaceAll("(?s)/\\*.*?\\*/", " ")
      .replaceAll("//[^\n]*", " ")

  // ── the leak scan ──────────────────────────────────────────────────────────

  /**
   * The table each class a UseOnBehalfOfUserId reference names writes to.
   *
   * Upstream read the table and column names off the Lift Mapper entities in ToSchemify.models.
   * This branch has none -- the schema is the Liquibase changelog -- so the table is named here, as
   * UserReferenceAttributionPolicyTest names it, and the column is looked up in the database the
   * suite has just built. A reference whose class is missing here fails the scan rather than being
   * skipped, so the scan can never quietly look at fewer tables than the policy file names.
   */
  private val storeTables: Map[String, String] = Map(
    "code.DynamicData.DynamicDataOrganisationAccess" -> "dynamicdataorganisationaccess",
    "code.organisation.Organisation" -> "obporganisation",
    "code.organisation.OrganisationMember" -> "obporganisationmember",
    "code.dynamicentityauditchain.DynamicEntityAuditChain" -> "dynamic_entity_audit_chain",
    "code.dynamicentityauditchain.DynamicEntityAuditEntry" -> "dynamic_entity_audit_entry",
    "code.DynamicData.DynamicData" -> "dynamicdata",
    "code.DynamicData.DynamicDataAccess" -> "dynamicdataaccess",
    "code.DynamicEndpoint.DynamicEndpoint" -> "dynamicendpoint",
    "code.abacrule.AbacRule" -> "abacrule",
    "code.accountaccessrequest.AccountAccessRequest" -> "accountaccessrequest",
    "code.accountapplication.MappedAccountApplication" -> "mappedaccountapplication",
    "code.accountcreation.AccountCreation" -> "account_creation",
    "code.accountholders.MapperAccountHolders" -> "mapperaccountholders",
    "code.apicollection.DoobieApiCollectionsProvider" -> "apicollection",
    "code.apiproductsubscription.ApiProductSubscription" -> "apiproductsubscription",
    "code.asset.Asset" -> "asset",
    "code.chat.ChatEmailDigestState" -> "chat_email_digest_state",
    "code.chat.ChatMessage" -> "chatmessage",
    "code.chat.ChatRoom" -> "chatroom",
    "code.chat.Participant" -> "participant",
    "code.chat.Reaction" -> "reaction",
    "code.connectormethod.DoobieConnectorMethodProvider" -> "connectormethod",
    "code.context.DoobieUserAuthContextProvider" -> "mappeduserauthcontext",
    "code.context.MappedUserAuthContextUpdateProvider" -> "mappeduserauthcontextupdate",
    "code.crm.DoobieCrmEventProvider" -> "mappedcrmevent",
    "code.customer.MappedCustomerMessage" -> "mappedcustomermessage",
    "code.directdebit.DirectDebit" -> "directdebit",
    "code.domainapi.DomainApi" -> "domain_api",
    "code.dynamicEntity.DynamicEntity" -> "dynamicentity",
    "code.dynamicMessageDoc.DynamicMessageDoc" -> "dynamicmessagedoc",
    "code.dynamicResourceDoc.DynamicResourceDoc" -> "dynamicresourcedoc",
    "code.dynamicchangerequest.DynamicChangeRequest" -> "dynamicchangerequest",
    "code.dynamicentitywebhook.DynamicEntityWebhook" -> "dynamic_entity_webhook",
    "code.entitlement.MappedEntitlement" -> "mappedentitlement",
    "code.entitlementrequest.MappedEntitlementRequest" -> "mappedentitlementrequest",
    "code.files.File" -> "file_t",
    "code.files.FileAccess" -> "fileaccess",
    "code.files.FileAttachment" -> "fileattachment",
    "code.glossaryitem.DynamicGlossaryItem" -> "dynamicglossaryitem",
    "code.group.GroupMembership" -> "groupmembership",
    "code.group.GroupMembershipRequest" -> "groupmembershiprequest",
    "code.kycchecks.MappedKycCheck" -> "mappedkyccheck",
    "code.kycdocuments.MappedKycDocument" -> "mappedkycdocument",
    "code.kycstatuses.MappedKycStatus" -> "mappedkycstatus",
    "code.mandate.Mandate" -> "mandate",
    "code.opencorridorroutes.OpenCorridorRoutingPolicy" -> "opencorridorroutingpolicy",
    "code.mandate.SignatoryPanel" -> "signatorypanel",
    "code.meetings.MappedMeeting" -> "mappedmeeting",
    "code.metadata.counterparties.MappedCounterparty" -> "mappedcounterparty",
    "code.metadata.counterparties.MappedCounterpartyWhereTag" -> "mappedcounterpartywheretag",
    "code.metadata.tags.DoobieTags" -> "mappedtag",
    "code.metadata.transactionimages.DoobieTransactionImages" -> "mappedtransactionimage",
    "code.metadata.wheretags.DoobieWhereTags" -> "mappedwheretag",
    "code.model.dataAccess.MappedBank" -> "mappedbank",
    "code.model.dataAccess.SelfServiceBank" -> "selfservicebank",
    "code.payeelookup.DoobiePayeeLookupProvider" -> "payeelookup",
    "code.routingscheme.RoutingScheme" -> "routingscheme",
    "code.socialmedia.MappedSocialMedia" -> "mappedsocialmedia",
    "code.standingorders.StandingOrder" -> "standingorder",
    "code.tenant.Tenant" -> "tenant",
    "code.transactionChallenge.MappedExpectedChallengeAnswer" -> "expectedchallengeanswer",
    "code.transactionrequests.MappedTransactionRequest" -> "mappedtransactionrequest",
    "code.usercustomerlinks.DoobieUserCustomerLinkProvider" -> "mappedusercustomerlink",
    "code.users.UserAgreement" -> "useragreement",
    "code.users.UserAttribute" -> "userattribute",
    "code.users.UserInitActionProvider" -> "userinitaction",
    "code.utilitypayment.DoobieUtilityPaymentCallbackProvider" -> "utilitypaymentcallback",
    "code.webhook.BankAccountNotificationWebhook" -> "bankaccountnotificationwebhook",
    "code.webhook.MappedAccountWebhook" -> "mappedaccountwebhook",
    "code.webhook.SystemAccountNotificationWebhook" -> "systemaccountnotificationwebhook"
  )

  /** Every column of every table, lower case, read from the database the suite built. */
  private lazy val schemaColumns: Map[String, Set[String]] = DoobieUtil.runQuery(
    doobie.free.connection.raw { connection =>
      val metadata = connection.getMetaData
      val rows = metadata.getColumns(connection.getCatalog, connection.getSchema, null, null)
      val found = scala.collection.mutable.ListBuffer[(String, String)]()
      try while (rows.next()) found += ((rows.getString("TABLE_NAME").toLowerCase, rows.getString("COLUMN_NAME").toLowerCase))
      finally rows.close()
      found.toList
    }
  ).groupBy(_._1).map { case (table, pairs) => table -> pairs.map(_._2).toSet }

  private def snake(name: String): String =
    name.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase

  /** The table a reference's class writes, failing rather than skipping when it is not known. */
  private def tableOf(ref: UserReference): String =
    storeTables.getOrElse(ref.mapperClass,
      fail(s"${ref.name}: no table is known for ${ref.mapperClass}; add it to storeTables"))

  /**
   * The column of `table` a UserReference field names: the Mapper field name lowercased, as
   * snake_case, or with Mapper's `_c` suffix for a reserved word -- the same rule
   * UserReferenceAttributionPolicyTest applies.
   */
  private def columnOf(table: String, field: String): String =
    schemaColumns.get(table).flatMap { columns =>
      List(field.toLowerCase, snake(field), field.toLowerCase + "_c").find(columns.contains)
    }.getOrElse(fail(s"table $table has no column for the field $field"))

  /**
   * This says how to tell two references apart when they name the same column under different
   * policies, which the scan needs in order to read that column at all.
   *
   * MappedEntitlement.mUserId is the one case in the policy file: Entitlement_UserId
   * (UseOnBehalfOfUserId, the role holder) and Entitlement_UserId_ConsentScope (UseAuthenticatedUserId, the consent
   * engine copying the Consent's own scope onto the consent user). MappedEntitlements.addEntitlement
   * picks between them on createdByProcess, so a scan of that column that does not apply the same
   * discriminator reports every consent's own materialised scope as a leak -- which it is not; those
   * rows are meant to be on the consent user and are revoked with it.
   *
   * Reference name -> (discriminator field, the value that belongs to the OTHER reference).
   */
  private val sharedColumnDiscriminator: Map[String, (String, String)] = Map(
    "Entitlement_UserId" -> ("mCreatedByProcess", code.api.Constant.consent_user),
    // MappedExpectedChallengeAnswer.ExpectedUserId is the second case. One table holds two kinds of
    // challenge. A payment challenge names a transaction request, and belongs to the human whose
    // money is moving (ExpectedChallengeAnswer_ExpectedUserId_TransactionRequest). A consent or
    // signing-basket authorisation challenge names no transaction request, and belongs to whoever
    // is doing the authorising, which is the caller (ExpectedChallengeAnswer_ExpectedUserId) -- so
    // a consent user legitimately appears in that column, and the scan must not read it as a leak.
    "ExpectedChallengeAnswer_ExpectedUserId_TransactionRequest" -> ("TransactionRequestId", "")
  )

  /** This lists the columns that more than one reference names under differing policies. Every one
   *  of them must appear in sharedColumnDiscriminator above, or the scan cannot tell which rows
   *  belong to which reference. */
  private lazy val sharedColumns: List[(String, List[UserReference])] =
    UserReference.all
      .flatMap(ref => ref.fields.map(field => s"${ref.mapperClass}.$field" -> ref))
      .groupBy(_._1).toList
      .map { case (column, pairs) => column -> pairs.map(_._2) }
      .filter { case (_, refs) => refs.map(_.policy).distinct.size > 1 }
      .sortBy(_._1)

  /**
   * Every reference whose column holds a value pointing at `user`.
   *
   * Read as SQL rather than through the Mapper because the columns are not one type: some hold the
   * user_id string, some are a MappedLongForeignKey to ResourceUser's primary key
   * (MapperAccountHolders.user is the one that matters here), and one holds a list of ids
   * (SignatoryPanel.UserIds). DBUtil.runQuery stringifies every column, so one comparison covers
   * all three: equal to the primary key, or containing the user_id.
   */
  // A record-both reference (Counterparty, DynamicData, AccountCreation, ...) keeps the agent in its
  // first column on purpose -- that is the audit half -- and the person in its OnBehalfOf column. Only
  // the OnBehalfOf column is about ownership, so only it may not hold the consent user.
  private def ownershipFields(ref: UserReference): List[String] =
    if (ref.fields.exists(_.contains("OnBehalfOf"))) ref.fields.filter(_.contains("OnBehalfOf")) else ref.fields

  private def referencesOwnedBy(userId: String, primaryKey: String): List[String] =
    for {
      ref    <- UserReference.byPolicy(AttributionPolicy.UseOnBehalfOfUserId)
      table   = tableOf(ref)
      column <- ownershipFields(ref).map(name => columnOf(table, name))
      where   = sharedColumnDiscriminator.get(ref.name).map { case (discriminator, otherValue) =>
                  val d = columnOf(table, discriminator)
                  s" WHERE $d IS NULL OR $d <> '$otherValue'"
                }.getOrElse("")
      values  = DBUtil.runQuery(s"SELECT $column FROM $table$where")._2.flatten
      if values.exists(v => v != null && (v == primaryKey || v.contains(userId)))
    } yield ref.name

  // ── minting a consent user over the wire ───────────────────────────────────

  private def consumerKeyHeader: Map[String, String] =
    Map(RequestHeader.`Consumer-Key` -> testConsumer.key)

  private def consentBody(entitlements: List[(String, String)]): String = {
    val json: JObject =
      ("everything"   -> false) ~
      ("views"        -> JArray(Nil)) ~
      ("entitlements" -> JArray(entitlements.map { case (bank, role) =>
                            ("bank_id" -> bank) ~ ("role_name" -> role) })) ~
      ("consumer_id"  -> testConsumer.consumerId) ~
      ("time_to_live" -> 3600)
    compact(render(json))
  }

  /**
   * A Consent granted by resourceUser1, answered, as request headers.
   *
   * A Consent can only carry roles its granting User already holds, so omniscientCaller runs first.
   */
  private def consentUserHeaders(entitlements: List[(String, String)]): Map[String, String] = {
    setPropsValues(
      "consents.allowed" -> "true",
      "consumer_validation_method_for_consent" -> "CONSUMER_KEY_VALUE")
    val humanHeaders = omniscientCaller ++ consumerKeyHeader

    val (createdStatus, createdBody) = callApi(
      "POST", "/obp/v6.0.0/my/consents/IMPLICIT", humanHeaders, consentBody(entitlements))
    withClue(s"could not create the Consent: $createdBody ") { createdStatus should equal(201) }
    val consent = createdBody.extractAs[ConsentJsonV310]

    val (answeredStatus, answeredBody) = callApi(
      "POST", s"/obp/v5.1.0/banks/$bankId/consents/${consent.consent_id}/challenge", humanHeaders,
      compact(render(("answer" -> Consent.challengeAnswerAtTestEnvironment): JObject)))
    withClue(s"could not answer the Consent challenge: $answeredBody ") { answeredStatus should equal(201) }

    Map(RequestHeader.`Consent-JWT` -> consent.jwt) ++ consumerKeyHeader
  }

  /** The consent user's own id, asked for the way an agent would ask: whoami. */
  private def currentUserIdOf(headers: Map[String, String]): String = {
    val (status, body) = callApi("GET", "/obp/v7.0.0/users/current", headers)
    withClue(s"could not read the consent user's own id: $body ") { status should equal(200) }
    (body \ "user_id").extractAs[String]
  }

  private def primaryKeyOf(userId: String): String =
    code.model.dataAccess.ResourceUser
      .findByUserId(userId)
      .map(_.id.toString)
      .openOrThrowException(s"expected a ResourceUser row for $userId")

  private def bankId: String = realBankId.getOrElse(
    fail("the fixtures created no bank, so the consent cannot be scoped to one"))

  private def bodyJson(value: Any): String = compact(render(Extraction.decompose(value)))

  // ── scenarios ──────────────────────────────────────────────────────────────

  Feature("What a consent user creates is owned by the human it acts for") {

    Scenario("every UseOnBehalfOfUserId and Reject reference is wired, or listed as not yet wired", OnBehalfOfOwnership) {
      val inScope = UserReference.all
        .filter(ref => ref.policy == AttributionPolicy.UseOnBehalfOfUserId || ref.policy == AttributionPolicy.Reject)

      val undecided = inScope.map(_.name)
        .filterNot(usedInMain.contains)
        .filterNot(notYetWired.contains)
        .sorted
      withClue(
        s"""|${undecided.size} reference(s) are neither wired nor listed as not-yet-wired. A new
            |table whose owner column nobody has decided about strands rows on consent users
            |silently. Wire the provider, or add the reference to notYetWired with the reason:
            |${undecided.map(n => s"  $n").mkString("\n")}
            |""".stripMargin) {
        undecided shouldBe empty
      }

      val stale = notYetWired.keys.toList.filter(usedInMain.contains).sorted
      withClue(
        s"""|${stale.size} notYetWired entr(ies) name a reference that main now uses. This list may
            |only shrink -- a stale exemption is an assertion that has stopped asserting. Remove
            |these, and check scenario 2's allowlist no longer needs them either:
            |${stale.map(n => s"  $n").mkString("\n")}
            |""".stripMargin) {
        stale shouldBe empty
      }

      info(s"${usedInMain.size} of ${UserReference.all.size} references are wired; " +
           s"${notYetWired.size} are listed as not yet wired")
    }

    // UserReferenceAttributionPolicyTest already refuses two references on one column with the SAME
    // policy. This is the other half of that: where they differ, the leak scan cannot read the
    // column as a whole and has to be told the discriminator the provider uses.
    Scenario("the leak scan knows how to split every column shared by two policies", OnBehalfOfOwnership) {
      val unsplit = sharedColumns.filterNot { case (_, refs) =>
        refs.exists(ref => sharedColumnDiscriminator.contains(ref.name))
      }.map { case (column, refs) => s"  $column -> ${refs.map(r => s"${r.name} (${r.policy})").sorted.mkString(", ")}" }

      withClue(
        s"""|${unsplit.size} column(s) are named by references with different policies, but the scan
            |has no discriminator for them -- so it would read the UseAuthenticatedUserId rows as leaks from the
            |UseOnBehalfOfUserId reference, or miss real leaks by widening the exemption. Add an entry
            |to sharedColumnDiscriminator naming the field the provider branches on:
            |${unsplit.mkString("\n")}
            |""".stripMargin) {
        unsplit shouldBe empty
      }
    }

    Scenario("an account created by a consent user is held by the human, and strands nothing", OnBehalfOfOwnership) {
      val headers   = consentUserHeaders(List(bankId -> "CanCreateAccount"))
      val agentId   = currentUserIdOf(headers)
      val agentKey  = primaryKeyOf(agentId)

      withClue("the Consent JWT must authenticate as a DIFFERENT user from the human that granted " +
               "it, otherwise this scenario is testing nothing: ") {
        agentId should not equal resourceUser1.userId
      }

      val (status, body) = callApi("POST", s"/obp/v7.0.0/banks/$bankId/accounts", headers,
        bodyJson(CreateAccountRequestJsonV700(
          user_id = None,                       // implicit self: the redirect is the whole point
          label = "on behalf of ownership sweep",
          product_code = "1234BW",
          balance = AmountOfMoneyJsonV121("EUR", "0"),
          branch_id = Some(""),
          account_routings = Some(Nil))))
      withClue(s"the consent user could not create an account: $body ") { status should equal(201) }

      val accountId = (body \ "account_id").extractAs[String]
      val holders   = AccountHolders.accountHolders.vend
        .getAccountHolders(BankId(bankId), AccountId(accountId)).map(_.userId)

      withClue(s"the account the agent created is held by $holders: ") {
        holders should contain(resourceUser1.userId)
        holders should not contain agentId
      }

      // AccountCreation_CreatedByUserId records both: the agent made the call, for resourceUser1.
      withClue(s"metadata.created of the account the agent created: ${compact(render(body \ "metadata"))} ") {
        (body \ "metadata" \ "created" \ "user_id").extractAs[String] should equal(agentId)
        (body \ "metadata" \ "created" \ "on_behalf_of_user_id").extractAs[String] should equal(resourceUser1.userId)
      }

      // ... and names the Consent it acted under, by the reference id the metrics record for the call.
      val agentConsentReferenceId = code.model.dataAccess.ResourceUser
        .findByUserId(agentId)
        .flatMap(ru => net.liftweb.common.Box(ru.createdByConsentId))
        .flatMap(consentId => code.consent.Consents.consentProvider.vend.getConsentByConsentId(consentId))
        .map(_.consentReferenceId)
      agentConsentReferenceId.isDefined should be(true)
      (body \ "metadata" \ "created" \ "consent_reference_id").extractOptAs[String] should equal(agentConsentReferenceId.toOption)

      val leaked = referencesOwnedBy(agentId, agentKey).filterNot(notYetWired.contains)
      withClue(
        s"""|${leaked.size} wired reference(s) still hold rows owned by the consent user
            |$agentId (primary key $agentKey). Those rows die with the Consent:
            |${leaked.map(n => s"  $n").mkString("\n")}
            |""".stripMargin) {
        leaked shouldBe empty
      }
    }

    // Without this, the scenario above passes just as happily when the scan reads nothing at all.
    Scenario("the scan detects a row that IS owned by the consent user", OnBehalfOfOwnership) {
      val headers  = consentUserHeaders(Nil)
      val agentId  = currentUserIdOf(headers)
      val agentKey = primaryKeyOf(agentId)

      withClue("ApiCollection_UserId must still be unwired for this control to mean anything; " +
               "once it is wired, replace it here with another unwired reference: ") {
        usedInMain should not contain "ApiCollection_UserId"
      }

      val (status, body) = callApi("POST", "/obp/v4.0.0/my/api-collections", headers,
        bodyJson(PostApiCollectionJson400(
          api_collection_name = generateUUID().take(12),
          is_sharable = true,
          description = Some("on behalf of ownership sweep"))))
      withClue(s"the consent user could not create an api collection: $body ") { status should equal(201) }

      withClue("the api collection was stored against the consent user, but the scan did not see " +
               "it -- so the scan in the scenario above is not looking where it claims to: ") {
        referencesOwnedBy(agentId, agentKey) should contain("ApiCollection_UserId")
      }
    }
  }
}

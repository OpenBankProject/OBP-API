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
import org.json4s.jvalue2extractable
import org.json4s.jvalue2monadic
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.APIUtil.OAuth._
import code.api.util.{APIUtil, ApiRole, DoobieUtil}
import code.api.util.ErrorMessages._
import code.api.v7_0_0.Http4s700.Implementations7_0_0
import code.dynamicResourceDoc.DynamicResourceDoc
import code.abacrule.AbacRule
import code.dynamicchangerequest.MakerChecker
import code.entitlement.Entitlement
import code.setup.ServerSetupWithTestData
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.enums.{DynamicChangeRequestOperation, DynamicChangeRequestTargetType}
import com.openbankproject.commons.util.{ApiShortVersions, ApiVersion}
import doobie.Fragment
import doobie.implicits._
import org.json4s.JsonAST.{JArray, JObject}
import org.json4s.native.Serialization.write
import org.scalatest.Tag

import java.net.{URLDecoder, URLEncoder}

/**
 * Maker/checker for dynamic code (docs/MAKER_CHECKER_DYNAMIC_CODE_DESIGN.md), phase 1, exercised
 * end-to-end over HTTP: a v4.0.0 write is intercepted into a DynamicChangeRequest (202), a second
 * user approves it by hash, the artefact then exists and executes; plus rejection, withdrawal,
 * deactivation, the execution guard against direct DB tampering, and the role/auth surface.
 */
class DynamicChangeRequestTest extends ServerSetupWithTestData {

  object VersionOfApi extends Tag(ApiVersion.v7_0_0.toString)
  object ApiEndpoint1 extends Tag(nameOf(Implementations7_0_0.createDynamicChangeRequest))
  object ApiEndpoint2 extends Tag(nameOf(Implementations7_0_0.getDynamicChangeRequests))
  object ApiEndpoint3 extends Tag(nameOf(Implementations7_0_0.getDynamicChangeRequest))
  object ApiEndpoint4 extends Tag(nameOf(Implementations7_0_0.approveDynamicChangeRequest))
  object ApiEndpoint5 extends Tag(nameOf(Implementations7_0_0.rejectDynamicChangeRequest))
  object ApiEndpoint6 extends Tag(nameOf(Implementations7_0_0.withdrawDynamicChangeRequest))
  object ApiEndpoint7 extends Tag(nameOf(Implementations7_0_0.getMyDynamicChangeRequests))
  object ApiEndpoint8 extends Tag(nameOf(Implementations7_0_0.deactivateDynamicResourceDoc))

  implicit class ResponseWithClue(r: code.setup.APIResponse) {
    /** assert the status code, showing the response body on failure */
    def codeIs(expected: Int): Unit = withClue(s"response body: ${r.body}") { r.code should equal(expected) }
  }

  def v4 = baseRequest / "obp" / "v4.0.0"
  def v7 = baseRequest / "obp" / "v7.0.0"
  def dynamicEndpoint = baseRequest / "obp" / ApiShortVersions.`dynamic-endpoint`.toString

  // The local test.default.props may not enable dynamic code (CI does); these scenarios need it on.
  // Braced body on purpose: .github/scripts/check_test_isolation.py only recognises `def name {` as a helper.
  private def dynamicCodeOn(): Unit = {
    setPropsValues("allow_user_generated_scala_code" -> "true")
  }

  private def enableMakerChecker(): Unit = {
    dynamicCodeOn()
    setPropsValues("dynamic_code_requires_approval" -> "true")
  }

  private def grant(userId: String, roles: ApiRole*): Unit =
    roles.foreach(r => Entitlement.entitlement.vend.addEntitlement("", userId, r.toString))

  private def makerRoles(): Unit =
    grant(resourceUser1.userId, ApiRole.canCreateDynamicResourceDoc, ApiRole.canUpdateDynamicResourceDoc, ApiRole.canDeleteDynamicResourceDoc)

  private def checkerRoles(): Unit =
    grant(resourceUser2.userId, ApiRole.canApproveDynamicChangeRequest, ApiRole.canGetDynamicChangeRequests)

  private def newDoc(suffix: String) = SwaggerDefinitionsJSON.jsonDynamicResourceDoc.copy(
    dynamicResourceDocId = None,
    bankId = None,
    roles = "",
    partialFunctionName = s"makerChecker$suffix",
    requestUrl = s"/mc_native_user_$suffix/MY_USER_ID"
  )

  private def storedDoc(url: String): Option[DynamicResourceDoc] =
    DynamicResourceDoc.findByVerbAndUrl(None, "POST", url).toOption

  /**
   * Writes one column of a stored doc directly, as an edit made in the database behind the API's
   * back. The store has no setter for these on purpose: no production path writes them apart.
   */
  private def setStoredColumn(dynamicResourceDocId: String, column: String, value: String): Unit = {
    DoobieUtil.runUpdate((Fragment.const(s"UPDATE dynamicresourcedoc SET $column =") ++ fr"$value" ++
      fr"WHERE dynamicresourcedocid = $dynamicResourceDocId").update.run)
    ()
  }

  private def callDynamicEndpoint(suffix: String) = {
    val req = (dynamicEndpoint / "dynamic-resource-doc" / s"mc_native_user_$suffix" / "user-xyz").POST <@ (user1)
    makePostRequest(req, """{"name":"Jhon","age":12,"hobby":["coding"]}""")
  }

  private def str(json: org.json4s.JValue, field: String): String = (json \ field).values.toString

  Feature("Maker/checker disabled: today's behaviour is unchanged") {
    Scenario("a v4 create is applied directly, the row is active with no approved hash, and the endpoint runs", VersionOfApi) {
      dynamicCodeOn(); makerRoles()
      val doc = newDoc("off")
      val resp = makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(doc))
      resp.codeIs(201)
      val row = storedDoc(doc.requestUrl).getOrElse(fail("doc not stored"))
      row.isActive should be(true)
      row.approvedHash.getOrElse("") should be("")
      callDynamicEndpoint("off").codeIs(200)
    }

    Scenario("a deactivated Connector Method can be activated again through an approved ACTIVATE request", ApiEndpoint1, ApiEndpoint4, VersionOfApi) {
      dynamicCodeOn(); setPropsValues("dynamic_code_requires_approval" -> "false"); checkerRoles()
      grant(resourceUser1.userId, ApiRole.canCreateConnectorMethod, ApiRole.canUpdateConnectorMethod)
      val body = URLEncoder.encode("Future.successful(Full((null, callContext)))", "UTF-8")
      val methodId = code.connectormethod.ConnectorMethodProvider.provider.vend
        .create(code.connectormethod.JsonConnectorMethod(None, "getAtm", body), Some(resourceUser1.userId))
        .flatMap(m => net.liftweb.common.Box(m.connectorMethodId)).openOrThrowException("connector method not created")
      MakerChecker.isExecutableConnectorMethod(methodId) should be(true)

      When("the approver deactivates it")
      makePostRequest((v7 / "management" / "connector-methods" / methodId / "deactivation").POST <@ (user2), """{"comment":"suspected leak"}""").codeIs(200)
      MakerChecker.isExecutableConnectorMethod(methodId) should be(false)

      When("the maker asks for a CREATE while approval is off")
      val create = makePostRequest((v7 / "management" / "dynamic-change-requests").POST <@ (user1),
        """{"target_type":"CONNECTOR_METHOD","operation":"CREATE","proposed_payload":{}}""")
      Then("it is refused, as only re-activation goes through a request then")
      create.codeIs(400)
      create.body.toString should include(DynamicChangeRequestTargetTypeNotManaged.split(":").head)

      When("the maker asks to re-activate it and a second user approves")
      val activate = makePostRequest((v7 / "management" / "dynamic-change-requests").POST <@ (user1),
        s"""{"target_type":"CONNECTOR_METHOD","operation":"ACTIVATE","target_id":"$methodId","proposed_payload":{}}""")
      activate.codeIs(201)
      makePostRequest((v7 / "management" / "dynamic-change-requests" / str(activate.body, "dynamic_change_request_id") / "approval").POST <@ (user2),
        s"""{"payload_hash":"${str(activate.body, "payload_hash")}"}""").codeIs(200)
      Then("it runs again")
      MakerChecker.isExecutableConnectorMethod(methodId) should be(true)
    }
  }

  Feature("Maker/checker enabled: v4 writes are queued and applied only after a second user approves") {

    Scenario("create is intercepted (202), nothing is stored, and the same user cannot approve", ApiEndpoint3, ApiEndpoint4, VersionOfApi) {
      enableMakerChecker(); makerRoles(); checkerRoles()
      grant(resourceUser1.userId, ApiRole.canApproveDynamicChangeRequest, ApiRole.canGetDynamicChangeRequests)
      val doc = newDoc("same")

      When("the maker POSTs the dynamic resource doc via v4.0.0")
      val resp = makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(doc))
      Then("the write is queued, not applied")
      resp.codeIs(202)
      str(resp.body, "status") should equal("INITIATED")
      str(resp.body, "target_type") should equal("DYNAMIC_RESOURCE_DOC")
      str(resp.body, "operation") should equal("CREATE")
      str(resp.body, "requestor_user_id") should equal(resourceUser1.userId)
      str(resp.body, "request_path") should include("/management/dynamic-resource-docs")
      val hash = str(resp.body, "payload_hash")
      hash.length should equal(64)
      hash should equal(MakerChecker.payloadHash(write(doc)))
      storedDoc(doc.requestUrl) should be(None)
      callDynamicEndpoint("same").codeIs(404)

      val id = str(resp.body, "dynamic_change_request_id")
      When("the maker reads it back")
      val get = makeGetRequest((v7 / "management" / "dynamic-change-requests" / id).GET <@ (user1))
      get.codeIs(200)
      str(get.body, "payload_hash") should equal(hash)

      When("the same user tries to approve")
      val approve = makePostRequest((v7 / "management" / "dynamic-change-requests" / id / "approval").POST <@ (user1),
        s"""{"payload_hash":"$hash","checker_comment":"self"}""")
      Then("maker/checker separation is enforced")
      approve.codeIs(400)
      approve.body.toString should include(MakerCheckerSameUser.split(":").head)
      storedDoc(doc.requestUrl) should be(None)
    }

    Scenario("a queued create compiles the body without running it", VersionOfApi) {
      enableMakerChecker(); makerRoles()
      val probeKey = s"obp.mc.create.probe.${java.util.UUID.randomUUID()}"
      val doc = newDoc("probe").copy(methodBody = code.api.v6_0_0.ValidateDynamicResourceDocTest.escapingBody(probeKey))

      val resp = makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(doc))

      Then("the write is queued, and the statement outside the endpoint did not run")
      resp.codeIs(202)
      System.getProperty(probeKey) should be(null)
    }

    Scenario("a queued create still refuses a body that does not compile", VersionOfApi) {
      enableMakerChecker(); makerRoles()
      val doc = newDoc("broken").copy(methodBody = URLEncoder.encode("this is not scala", "UTF-8"))

      val resp = makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(doc))

      resp.codeIs(400)
      resp.body.toString should include(DynamicCodeCompileFail.split(":").head)
      storedDoc(doc.requestUrl) should be(None)
    }

    Scenario("a bank-level maker cannot ask to change a doc outside their bank, and is not shown it", ApiEndpoint1, VersionOfApi) {
      enableMakerChecker()
      val bankId = testBankId1.value
      Entitlement.entitlement.vend.addEntitlement(bankId, resourceUser1.userId, ApiRole.canUpdateBankLevelDynamicResourceDoc.toString)
      val provider = code.dynamicResourceDoc.DynamicResourceDocProvider.provider.vend
      def storedId(bank: Option[String], suffix: String) =
        provider.create(bank, newDoc(suffix).copy(bankId = bank), Some(resourceUser2.userId))
          .flatMap(d => net.liftweb.common.Box(d.dynamicResourceDocId)).openOrThrowException("doc not created")
      val systemDocId = storedId(None, "foreignsystem")
      val ownDocId = storedId(Some(bankId), "ownbank")
      def ask(targetId: String) = makePostRequest((v7 / "management" / "dynamic-change-requests").POST <@ (user1),
        s"""{"target_type":"DYNAMIC_RESOURCE_DOC","operation":"UPDATE","bank_id":"$bankId","target_id":"$targetId","proposed_payload":${write(newDoc("ownbank").copy(bankId = Some(bankId)))}}""")

      When("the maker names a system-level doc while giving their own bank")
      val foreign = ask(systemDocId)
      Then("it is refused as not found, and the doc's body is not returned")
      foreign.codeIs(404)
      foreign.body.extractAs[com.openbankproject.commons.model.ErrorMessage].message should include(DynamicChangeRequestTargetNotFound)
      foreign.body.toString should not include("current_payload")

      When("the maker names a doc of their own bank")
      val own = ask(ownDocId)
      Then("the request is made, and shows that doc")
      own.codeIs(201)
      (own.body \ "current_payload").toString should include(ownDocId)
    }

    Scenario("a maker cannot approve or reject their own change through one of their own Consents, in either direction", ApiEndpoint4, ApiEndpoint5, VersionOfApi) {
      enableMakerChecker()
      grant(resourceUser1.userId, ApiRole.canApproveDynamicChangeRequest, ApiRole.canGetDynamicChangeRequests)
      // a user minted by a Consent that user1 gave, so it acts for user1
      val consent = code.consent.Consents.consentProvider.vend.createObpConsent(resourceUser1, "", None, None)
        .openOrThrowException("expected the consent to be created")
      val consentUserId = code.users.Users.users.vend.createResourceUser(
        provider = "maker-checker-test-provider", providerId = Some(APIUtil.generateUUID()),
        createdByConsentId = Some(consent.consentId), name = Some("maker-checker-test-agent"), email = None,
        userId = None, createdByUserInvitationId = None, company = None, lastMarketingAgreementSignedDate = None
      ).openOrThrowException("expected the consent user to be created").userId
      def submitAs(userId: String, suffix: String) = {
        val doc = newDoc(suffix)
        val r = MakerChecker.submit(DynamicChangeRequestTargetType.DYNAMIC_RESOURCE_DOC, DynamicChangeRequestOperation.CREATE, None,
          "POST", "/obp/v4.0.0/management/dynamic-resource-docs", write(doc), userId, "").getOrElse(fail("not queued"))
        (r, doc)
      }

      When("user1's Consent submits and user1 approves")
      val (byConsent, doc1) = submitAs(consentUserId, "consentmaker")
      val approve = makePostRequest((v7 / "management" / "dynamic-change-requests" / byConsent.dynamicChangeRequestId / "approval").POST <@ (user1),
        s"""{"payload_hash":"${byConsent.payloadHash}","checker_comment":"self"}""")
      Then("maker/checker separation is enforced")
      approve.codeIs(400)
      approve.body.extractAs[com.openbankproject.commons.model.ErrorMessage].message should include(MakerCheckerSameUser)
      storedDoc(doc1.requestUrl) should be(None)

      When("user1 rejects it")
      val reject = makePostRequest((v7 / "management" / "dynamic-change-requests" / byConsent.dynamicChangeRequestId / "rejection").POST <@ (user1),
        """{"comment":"self"}""")
      reject.codeIs(400)
      reject.body.extractAs[com.openbankproject.commons.model.ErrorMessage].message should include(MakerCheckerSameUser)

      When("user1 submits and user1's Consent approves or rejects")
      val (byUser1, doc2) = submitAs(resourceUser1.userId, "consentchecker")
      MakerChecker.approve(byUser1, consentUserId, byUser1.payloadHash, "self") match {
        case net.liftweb.common.Failure(msg, _, _) => msg should equal(MakerCheckerSameUser)
        case other => fail(s"expected a refusal, got $other")
      }
      MakerChecker.reject(byUser1, consentUserId, "self") match {
        case net.liftweb.common.Failure(msg, _, _) => msg should equal(MakerCheckerSameUser)
        case other => fail(s"expected a refusal, got $other")
      }
      storedDoc(doc2.requestUrl) should be(None)
    }

    Scenario("a second user approves by hash: wrong hash fails, right hash applies, the endpoint runs, a second approval fails", ApiEndpoint4, VersionOfApi) {
      enableMakerChecker(); makerRoles(); checkerRoles()
      val doc = newDoc("ok")
      val resp = makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(doc))
      resp.codeIs(202)
      val id = str(resp.body, "dynamic_change_request_id")
      val hash = str(resp.body, "payload_hash")

      When("the checker sends a different hash")
      val bad = makePostRequest((v7 / "management" / "dynamic-change-requests" / id / "approval").POST <@ (user2),
        """{"payload_hash":"0000000000000000000000000000000000000000000000000000000000000000"}""")
      bad.codeIs(400)
      bad.body.toString should include(DynamicChangeRequestHashMismatch.split(":").head)
      storedDoc(doc.requestUrl) should be(None)

      When("the checker approves the exact hash (sha256: prefix accepted)")
      val ok = makePostRequest((v7 / "management" / "dynamic-change-requests" / id / "approval").POST <@ (user2),
        s"""{"payload_hash":"sha256:$hash","checker_comment":"reviewed"}""")
      Then("the request is APPROVED and the doc exists with its body hash approved")
      ok.codeIs(200)
      str(ok.body, "status") should equal("APPROVED")
      str(ok.body, "checker_user_id") should equal(resourceUser2.userId)
      str(ok.body, "checker_comment") should equal("reviewed")
      (ok.body \ "target_id").values.toString.nonEmpty should be(true)
      val row = storedDoc(doc.requestUrl).getOrElse(fail("doc not applied"))
      row.createdByUserId.getOrElse("") should be(resourceUser1.userId)
      row.methodBodyHash.getOrElse("") should be(APIUtil.dynamicCodeHash(doc.programmingLang, URLDecoder.decode(doc.methodBody, "UTF-8")))
      row.approvedHash.getOrElse("") should be(row.methodBodyHash.getOrElse(""))
      row.isActive should be(true)
      MakerChecker.isExecutableDynamicResourceDoc(row.dynamicResourceDocId) should be(true)

      Then("the compiled endpoint is served")
      val call = callDynamicEndpoint("ok")
      call.codeIs(200)
      call.body.toString should include("user-xyz_from_path")

      When("someone approves again")
      val again = makePostRequest((v7 / "management" / "dynamic-change-requests" / id / "approval").POST <@ (user2),
        s"""{"payload_hash":"$hash"}""")
      again.codeIs(400)
      again.body.toString should include(DynamicChangeRequestNotInitiated.split(":").head)

      Then("the v7 provenance view shows the approval")
      grant(resourceUser2.userId, ApiRole.canGetDynamicResourceDoc)
      val prov = makeGetRequest((v7 / "management" / "dynamic-resource-docs" / row.dynamicResourceDocId).GET <@ (user2))
      prov.codeIs(200)
      str(prov.body \ "provenance", "approved_hash") should equal(row.approvedHash.getOrElse(""))
      (prov.body \ "provenance" \ "is_active").values should equal(true)
    }

    Scenario("the execution guard holds against direct database edits and deactivation is a single-approver action", ApiEndpoint8, VersionOfApi) {
      enableMakerChecker(); makerRoles(); checkerRoles()
      val doc = newDoc("guard")
      val resp = makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(doc))
      val id = str(resp.body, "dynamic_change_request_id")
      makePostRequest((v7 / "management" / "dynamic-change-requests" / id / "approval").POST <@ (user2),
        s"""{"payload_hash":"${str(resp.body, "payload_hash")}"}""").codeIs(200)
      callDynamicEndpoint("guard").codeIs(200)
      val row = storedDoc(doc.requestUrl).getOrElse(fail("doc not applied"))

      When("the stored hash column is changed behind the API's back")
      DynamicResourceDoc.setMethodBodyHash(row.dynamicResourceDocId, "tampered")
      Then("nothing changes: the guard recomputes the hash from the row, it does not trust the column")
      MakerChecker.isExecutableDynamicResourceDoc(row.dynamicResourceDocId) should be(true)
      val approvedBody = row.methodBody
      val approvedLang = row.programmingLang

      When("the body is changed behind the API's back")
      setStoredColumn(row.dynamicResourceDocId, "methodbody", approvedBody + URLEncoder.encode("\n// edited in the database\n", "UTF-8"))
      Then("the endpoint is no longer served")
      MakerChecker.isExecutableDynamicResourceDoc(row.dynamicResourceDocId) should be(false)
      callDynamicEndpoint("guard").codeIs(404)
      setStoredColumn(row.dynamicResourceDocId, "methodbody", approvedBody)
      callDynamicEndpoint("guard").codeIs(200)

      When("only the language is changed behind the API's back")
      setStoredColumn(row.dynamicResourceDocId, "lang", "Java")
      Then("the approval does not carry over: it was for this body as Scala")
      MakerChecker.isExecutableDynamicResourceDoc(row.dynamicResourceDocId) should be(false)
      callDynamicEndpoint("guard").codeIs(404)
      setStoredColumn(row.dynamicResourceDocId, "lang", approvedLang)
      callDynamicEndpoint("guard").codeIs(200)

      When("a maker without the approver role tries to deactivate")
      val forbidden = makePostRequest((v7 / "management" / "dynamic-resource-docs" / row.dynamicResourceDocId / "deactivation").POST <@ (user1), """{"comment":"x"}""")
      forbidden.codeIs(403)

      When("the approver deactivates directly")
      val off = makePostRequest((v7 / "management" / "dynamic-resource-docs" / row.dynamicResourceDocId / "deactivation").POST <@ (user2), """{"comment":"suspected leak"}""")
      Then("it is audited as an APPROVED DEACTIVATE row and the endpoint stops")
      off.codeIs(200)
      str(off.body, "operation") should equal("DEACTIVATE")
      str(off.body, "status") should equal("APPROVED")
      str(off.body, "requestor_user_id") should equal(resourceUser2.userId)
      storedDoc(doc.requestUrl).get.isActive should be(false)
      callDynamicEndpoint("guard").codeIs(404)

      When("the maker asks to re-activate via an explicit change request and the approver approves it")
      val activate = makePostRequest((v7 / "management" / "dynamic-change-requests").POST <@ (user1),
        s"""{"target_type":"DYNAMIC_RESOURCE_DOC","operation":"ACTIVATE","target_id":"${row.dynamicResourceDocId}","proposed_payload":{},"business_justification":"reviewed, false alarm"}""")
      activate.codeIs(201)
      makePostRequest((v7 / "management" / "dynamic-change-requests" / str(activate.body, "dynamic_change_request_id") / "approval").POST <@ (user2),
        s"""{"payload_hash":"${str(activate.body, "payload_hash")}"}""").codeIs(200)
      storedDoc(doc.requestUrl).get.isActive should be(true)
      callDynamicEndpoint("guard").codeIs(200)
    }

    Scenario("an approved ABAC rule create or update keeps is_active false when the approved body says so", ApiEndpoint4, VersionOfApi) {
      enableMakerChecker(); checkerRoles()
      def approve(request: code.dynamicchangerequest.DynamicChangeRequestTrait) =
        makePostRequest((v7 / "management" / "dynamic-change-requests" / request.dynamicChangeRequestId / "approval").POST <@ (user2),
          s"""{"payload_hash":"${request.payloadHash}"}""")
      def body(userId: String) = write(code.api.v6_0_0.CreateAbacRuleJsonV600(rule_name = "mc-inactive-rule",
        rule_code = s"""authenticatedUser.userId == "$userId"""", description = "kept off", policy = "account-access", is_active = false))
      def storedRule(id: String) = AbacRule.findById(id).getOrElse(fail("rule not stored"))

      When("a create with is_active false is approved")
      val created = MakerChecker.submit(DynamicChangeRequestTargetType.ABAC_RULE, DynamicChangeRequestOperation.CREATE, None,
        "POST", "/obp/v6.0.0/management/abac-rules", body("mc-user-a"), resourceUser1.userId, "").getOrElse(fail("not queued"))
      val ok = approve(created)
      ok.codeIs(200)
      val ruleId = str(ok.body, "target_id")
      Then("the rule exists, approved, but stays inactive")
      storedRule(ruleId).isActive should be(false)
      storedRule(ruleId).approvedHash.orNull should be(storedRule(ruleId).currentCodeHash)

      When("an update with is_active false is approved on the inactive rule")
      val updated = MakerChecker.submit(DynamicChangeRequestTargetType.ABAC_RULE, DynamicChangeRequestOperation.UPDATE, Some(ruleId),
        "PUT", s"/obp/v6.0.0/management/abac-rules/$ruleId", body("mc-user-b"), resourceUser1.userId, "").getOrElse(fail("not queued"))
      approve(updated).codeIs(200)
      Then("the new code is approved and the rule is still inactive")
      storedRule(ruleId).ruleCode should include("mc-user-b")
      storedRule(ruleId).isActive should be(false)
    }

    Scenario("a queued ABAC rule create does not run the maker's rule code before a checker approves it", VersionOfApi) {
      enableMakerChecker()
      grant(resourceUser1.userId, ApiRole.canCreateAbacRule)
      val probe = "mc_abac_rule_ran_before_approval"
      System.clearProperty(probe)
      val rule = write(code.api.v6_0_0.CreateAbacRuleJsonV600(rule_name = "mc-unapproved-code",
        rule_code = s"""{ System.setProperty("$probe", "yes"); false }""", description = "has a side effect", policy = "account-access", is_active = true))

      When("the maker POSTs the rule via v6.0.0")
      val resp = makePostRequest((baseRequest / "obp" / "v6.0.0" / "management" / "abac-rules").POST <@ (user1), rule)
      Then("it is queued for approval and its code has not been run")
      resp.codeIs(202)
      str(resp.body, "target_type") should equal("ABAC_RULE")
      Option(System.getProperty(probe)) should be(None)
    }

    Scenario("seeding the approved hash of pre-existing rows runs once per database, not at every boot", VersionOfApi) {
      makerRoles(); checkerRoles()
      val logProvider = code.migration.MigrationScriptLogProvider.migrationScriptLogProvider.vend
      code.migration.DoobieMigrationScriptLogProvider.deleteByName(MakerChecker.seedMigrationName)
      def approvedHashOf(url: String): String =
        storedDoc(url).getOrElse(fail("doc not created")).approvedHash.getOrElse("")

      Given("a row created before approval was required, so it has no approved hash")
      dynamicCodeOn(); setPropsValues("dynamic_code_requires_approval" -> "false")
      val legacy = newDoc("legacy")
      makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(legacy)).codeIs(201)
      approvedHashOf(legacy.requestUrl) should equal("")
      setPropsValues("dynamic_code_requires_approval" -> "true")
      callDynamicEndpoint("legacy").codeIs(404)

      When("the instance boots with approval required for the first time")
      MakerChecker.seedApprovedHashesIfEnabled()
      Then("the row's current body is treated as approved and the seed is logged")
      approvedHashOf(legacy.requestUrl) should equal(APIUtil.dynamicCodeHash(legacy.programmingLang, URLDecoder.decode(legacy.methodBody, "UTF-8")))
      callDynamicEndpoint("legacy").codeIs(200)
      logProvider.isExecuted(MakerChecker.seedMigrationName) should be(true)

      When("a row with no approved hash appears after the seed, e.g. inserted while approval was switched off")
      setPropsValues("dynamic_code_requires_approval" -> "false")
      val late = newDoc("late")
      makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(late)).codeIs(201)
      setPropsValues("dynamic_code_requires_approval" -> "true")
      MakerChecker.seedApprovedHashesIfEnabled()
      Then("a later boot does not bless it: it stays unexecutable until a checker approves it")
      approvedHashOf(late.requestUrl) should equal("")
      MakerChecker.isExecutableDynamicResourceDoc(storedDoc(late.requestUrl).get.dynamicResourceDocId) should be(false)
      callDynamicEndpoint("late").codeIs(404)
    }

    Scenario("a Java Dynamic Resource Doc is compiled as Java when its change request is approved", ApiEndpoint4, VersionOfApi) {
      enableMakerChecker(); makerRoles(); checkerRoles()
      val javaBody =
        """package code.api.util.dynamic;
          |
          |import java.util.LinkedHashMap;
          |import java.util.Map;
          |import java.util.function.Function;
          |import java.util.function.Supplier;
          |
          |public class MakerCheckerJavaDoc implements Supplier<Function<Object[], Object>> {
          |    private Object apply(Object[] args) {
          |        @SuppressWarnings("unchecked")
          |        Map<String, String> pathParams = (Map<String, String>) args[1];
          |        Map<String, Object> response = new LinkedHashMap<>();
          |        response.put("user_id_from_path", pathParams.get("MY_USER_ID") + "_from_java");
          |        return response;
          |    }
          |
          |    @Override
          |    public Function<Object[], Object> get() {
          |        return this::apply;
          |    }
          |}
          |""".stripMargin
      val doc = newDoc("java").copy(methodBody = URLEncoder.encode(javaBody, "UTF-8"), programmingLang = "Java")

      When("the maker submits a Java doc and a checker approves it")
      val created = makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(doc))
      created.codeIs(202)
      makePostRequest((v7 / "management" / "dynamic-change-requests" / str(created.body, "dynamic_change_request_id") / "approval").POST <@ (user2),
        s"""{"payload_hash":"${str(created.body, "payload_hash")}"}""").codeIs(200)

      Then("the stored row is Java, its approval covers the language, and the endpoint runs the Java code")
      val row = storedDoc(doc.requestUrl).getOrElse(fail("doc not applied"))
      row.programmingLang should equal("Java")
      row.approvedHash.getOrElse("") should equal(APIUtil.dynamicCodeHash("Java", javaBody))
      val call = callDynamicEndpoint("java")
      call.codeIs(200)
      str(call.body, "user_id_from_path") should equal("user-xyz_from_java")
    }

    Scenario("the one-off rehash carries over only approvals still valid for the row's body, and keeps pending requests fresh", VersionOfApi) {
      enableMakerChecker(); makerRoles(); checkerRoles()
      def approve(created: code.setup.APIResponse) =
        makePostRequest((v7 / "management" / "dynamic-change-requests" / str(created.body, "dynamic_change_request_id") / "approval").POST <@ (user2),
          s"""{"payload_hash":"${str(created.body, "payload_hash")}"}""").codeIs(200)
      val valid = newDoc("rehashok")
      approve(makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(valid)))
      val edited = newDoc("rehashedited")
      approve(makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(edited)))

      Given("rows hashed in the old form (body only), as an instance had them before the upgrade")
      def oldFormHash(row: DynamicResourceDoc) = APIUtil.sha256Hex(URLDecoder.decode(row.methodBody, "UTF-8"))
      def storeOldFormHashes(row: DynamicResourceDoc): Unit = {
        setStoredColumn(row.dynamicResourceDocId, "methodbodyhash", oldFormHash(row))
        setStoredColumn(row.dynamicResourceDocId, "approvedhash", oldFormHash(row))
      }
      val validRow = storedDoc(valid.requestUrl).get
      storeOldFormHashes(validRow)
      val editedRow = storedDoc(edited.requestUrl).get
      storeOldFormHashes(editedRow)
      And("one of them was edited in the database after its approval")
      setStoredColumn(editedRow.dynamicResourceDocId, "methodbody", editedRow.methodBody + URLEncoder.encode("\n// edited in the database\n", "UTF-8"))
      And("an update to the valid row is pending, queued against its old-form hash")
      val put = makePutRequest((v4 / "management" / "dynamic-resource-docs" / validRow.dynamicResourceDocId).PUT <@ (user1),
        write(valid.copy(dynamicResourceDocId = Some(validRow.dynamicResourceDocId), summary = "pending change")))
      put.codeIs(202)
      val pendingId = str(put.body, "dynamic_change_request_id")
      code.dynamicchangerequest.DynamicChangeRequest.findById(pendingId)
        .foreach(_ => code.dynamicchangerequest.DynamicChangeRequest.setCurrentPayloadHash(pendingId, oldFormHash(storedDoc(valid.requestUrl).get)))
      callDynamicEndpoint("rehashok").codeIs(404)

      When("the instance boots with the language-aware hash for the first time")
      code.migration.DoobieMigrationScriptLogProvider.deleteByName(MakerChecker.rehashMigrationName)
      MakerChecker.rehashDynamicCodeWithLanguage()

      Then("the still-valid approval is moved to the new form and the endpoint is served again")
      val validAfter = storedDoc(valid.requestUrl).get
      val newForm = APIUtil.dynamicCodeHash(validAfter.programmingLang, URLDecoder.decode(validAfter.methodBody, "UTF-8"))
      validAfter.methodBodyHash.getOrElse("") should equal(newForm)
      validAfter.approvedHash.getOrElse("") should equal(newForm)
      callDynamicEndpoint("rehashok").codeIs(200)
      And("the row edited after approval stays unexecutable")
      MakerChecker.isExecutableDynamicResourceDoc(storedDoc(edited.requestUrl).get.dynamicResourceDocId) should be(false)
      And("the pending request is not stale, so it can still be approved")
      approve(put)
      storedDoc(valid.requestUrl).get.summary should equal("pending change")
      And("the rehash is logged so it never runs again")
      code.migration.MigrationScriptLogProvider.migrationScriptLogProvider.vend.isExecuted(MakerChecker.rehashMigrationName) should be(true)
    }

    Scenario("an update is queued with the live hash; rejection needs a comment and leaves the target untouched", ApiEndpoint5, VersionOfApi) {
      enableMakerChecker(); makerRoles(); checkerRoles()
      val doc = newDoc("upd")
      val created = makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(doc))
      makePostRequest((v7 / "management" / "dynamic-change-requests" / str(created.body, "dynamic_change_request_id") / "approval").POST <@ (user2),
        s"""{"payload_hash":"${str(created.body, "payload_hash")}"}""").codeIs(200)
      val row = storedDoc(doc.requestUrl).getOrElse(fail("doc not applied"))
      val docId = row.dynamicResourceDocId

      When("the maker PUTs a changed body")
      val changed = doc.copy(dynamicResourceDocId = Some(docId), summary = "changed summary")
      val put = makePutRequest((v4 / "management" / "dynamic-resource-docs" / docId).PUT <@ (user1), write(changed))
      put.codeIs(202)
      str(put.body, "operation") should equal("UPDATE")
      str(put.body, "target_id") should equal(docId)
      str(put.body, "current_payload_hash") should equal(row.methodBodyHash.getOrElse(""))
      (put.body \ "current_payload" \ "summary").values.toString should equal(doc.summary)
      (put.body \ "proposed_payload" \ "summary").values.toString should equal("changed summary")
      storedDoc(doc.requestUrl).get.summary should equal(doc.summary)
      val id = str(put.body, "dynamic_change_request_id")

      When("the checker rejects without a comment")
      makePostRequest((v7 / "management" / "dynamic-change-requests" / id / "rejection").POST <@ (user2), """{"comment":"  "}""").codeIs(400)
      When("the checker rejects with a comment")
      val rej = makePostRequest((v7 / "management" / "dynamic-change-requests" / id / "rejection").POST <@ (user2), """{"comment":"not now"}""")
      rej.codeIs(200)
      str(rej.body, "status") should equal("REJECTED")
      str(rej.body, "checker_comment") should equal("not now")
      storedDoc(doc.requestUrl).get.summary should equal(doc.summary)

      When("a delete is requested and approved")
      val del = makeDeleteRequest((v4 / "management" / "dynamic-resource-docs" / docId).DELETE <@ (user1))
      del.codeIs(202)
      str(del.body, "operation") should equal("DELETE")
      makePostRequest((v7 / "management" / "dynamic-change-requests" / str(del.body, "dynamic_change_request_id") / "approval").POST <@ (user2),
        s"""{"payload_hash":"${str(del.body, "payload_hash")}"}""").codeIs(200)
      storedDoc(doc.requestUrl) should be(None)
    }

    Scenario("only the requestor can withdraw; listings and /my work; roles and auth are enforced", ApiEndpoint1, ApiEndpoint2, ApiEndpoint6, ApiEndpoint7, VersionOfApi) {
      enableMakerChecker(); makerRoles(); checkerRoles()
      val doc = newDoc("wd")
      val resp = makePostRequest((v4 / "management" / "dynamic-resource-docs").POST <@ (user1), write(doc))
      val id = str(resp.body, "dynamic_change_request_id")

      When("another user tries to withdraw")
      val other = makePostRequest((v7 / "management" / "dynamic-change-requests" / id / "withdrawal").POST <@ (user2), """{"comment":"mine now"}""")
      other.codeIs(400)
      other.body.toString should include(DynamicChangeRequestNotRequestor.split(":").head)
      When("the requestor withdraws")
      val wd = makePostRequest((v7 / "management" / "dynamic-change-requests" / id / "withdrawal").POST <@ (user1), """{"comment":"superseded"}""")
      wd.codeIs(200)
      str(wd.body, "status") should equal("WITHDRAWN")

      Then("/my lists it for the maker and the management listing filters by status")
      val mine = makeGetRequest((v7 / "my" / "dynamic-change-requests").GET <@ (user1))
      mine.codeIs(200)
      (mine.body \ "dynamic_change_requests").asInstanceOf[JArray].arr.exists(r => str(r, "dynamic_change_request_id") == id) should be(true)
      val listed = makeGetRequest((v7 / "management" / "dynamic-change-requests").GET <@ (user2) <<? Map("status" -> "WITHDRAWN"))
      listed.codeIs(200)
      (listed.body \ "dynamic_change_requests").asInstanceOf[JArray].arr.forall(r => str(r, "status") == "WITHDRAWN") should be(true)
      (listed.body \ "dynamic_change_requests").asInstanceOf[JArray].arr.exists(r => str(r, "dynamic_change_request_id") == id) should be(true)

      Then("the listing needs the role and authentication")
      makeGetRequest((v7 / "management" / "dynamic-change-requests").GET <@ (user3)).codeIs(403)
      makeGetRequest((v7 / "management" / "dynamic-change-requests").GET).codeIs(401)
      makePostRequest((v7 / "management" / "dynamic-change-requests" / id / "approval").POST <@ (user3), """{"payload_hash":"x"}""").codeIs(403)

      When("an explicit submission is made without the maker role for that target type")
      val noRole = makePostRequest((v7 / "management" / "dynamic-change-requests").POST <@ (user3),
        s"""{"target_type":"DYNAMIC_RESOURCE_DOC","operation":"CREATE","proposed_payload":${write(newDoc("explicit"))},"business_justification":"j"}""")
      noRole.codeIs(403)
      When("an explicit submission is made by the maker and approved")
      val explicitDoc = newDoc("explicit")
      val explicit = makePostRequest((v7 / "management" / "dynamic-change-requests").POST <@ (user1),
        s"""{"target_type":"DYNAMIC_RESOURCE_DOC","operation":"CREATE","proposed_payload":${write(explicitDoc)},"business_justification":"needed by mobile"}""")
      explicit.codeIs(201)
      str(explicit.body, "business_justification") should equal("needed by mobile")
      str(explicit.body, "request_path") should equal("/obp/v4.0.0/management/dynamic-resource-docs")
      makePostRequest((v7 / "management" / "dynamic-change-requests" / str(explicit.body, "dynamic_change_request_id") / "approval").POST <@ (user2),
        s"""{"payload_hash":"${str(explicit.body, "payload_hash")}"}""").codeIs(200)
      storedDoc(explicitDoc.requestUrl).isDefined should be(true)
      callDynamicEndpoint("explicit").codeIs(200)
    }
  }
}

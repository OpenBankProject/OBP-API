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

import com.openbankproject.commons.util.ClassTagExtraction.*
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

import code.api.RequestHeader
import code.api.berlin.group.signing.TestCertificateGenerator
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.{canCreateRegulatedEntityCertificate, canDeleteRegulatedEntityCertificate, canGetRegulatedEntityCertificates}
import code.api.util.ErrorMessages._
import code.api.util.{APIUtil, BerlinGroupCheck, CallContext}
import code.api.util.APIUtil.HTTPParam
import code.model.Consumer
import com.openbankproject.commons.model.User
import java.util.{Base64, UUID}
import net.liftweb.common.{Box, Empty, Full}
import code.api.v6_0_0.Http4s600.Implementations6_0_0
import code.entitlement.Entitlement
import code.regulatedentities.MappedRegulatedEntityProvider
import code.regulatedentities.attribute.DoobieRegulatedEntityAttributeProvider
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.model.enums.RegulatedEntityAttributeType
import com.openbankproject.commons.model.{ErrorMessage, RegulatedEntityId}
import com.openbankproject.commons.util.ApiVersion
import net.liftweb.util.Helpers.randomString
import org.json4s.native.Serialization.write
import org.json4s.{jvalue2extractable, jvalue2monadic}
import org.scalatest.Tag

import scala.concurrent.Await
import scala.concurrent.duration._
import scala.util.Try

/**
 * This suite checks the v6.0.0 endpoints that manage a Regulated Entity's certificates, and that the
 * certificate check accepts any current certificate of an active entity and refuses the others.
 */
class RegulatedEntityCertificateTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object CreateEndpoint extends Tag(nameOf(Implementations6_0_0.createRegulatedEntityCertificate))
  object GetEndpoint extends Tag(nameOf(Implementations6_0_0.getRegulatedEntityCertificates))
  object DeleteEndpoint extends Tag(nameOf(Implementations6_0_0.deleteRegulatedEntityCertificate))
  object JwksEndpoint extends Tag(nameOf(Implementations6_0_0.getRegulatedEntityJwks))

  private def certificates(entityId: String) = v6_0_0_Request / "regulated-entities" / entityId / "certificates"
  private def jwks(entityId: String) = v6_0_0_Request / "regulated-entities" / entityId / "jwks"

  // Creates a Regulated Entity that may call the account information endpoints
  private def createEntity(): String =
    MappedRegulatedEntityProvider.createRegulatedEntity(None, None, Some("Certificate Test TPP"),
      Some("CERT-" + randomString(6)), None, None, None, None, Some("GH"), None, Some("""["PSP_AI"]"""))
      .openOrThrowException("test regulated entity could not be created").entityId

  private def setStatus(entityId: String, status: String): Unit =
    Await.result(DoobieRegulatedEntityAttributeProvider.createOrUpdateRegulatedEntityAttribute(
      RegulatedEntityId(entityId), None, "ENTITY_STATUS", RegulatedEntityAttributeType.STRING, status, Some(true)), 10.seconds)

  private def newCertificatePem(): String =
    TestCertificateGenerator.generateTestCertificate(commonName = "Certificate Test " + randomString(6)).get.certificatePem

  // A certificate from the test resources whose validity ended in the past
  private lazy val expiredCertificatePem: String = new String(Files.readAllBytes(
    new File(getClass.getResource("/cert/expired-tpp.crt").toURI).toPath), StandardCharsets.UTF_8)

  private def grant(role: String): Unit = Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, role)

  private def postCertificate(entityId: String, json: PostRegulatedEntityCertificateJsonV600) =
    makePostRequest(certificates(entityId).POST <@ (user1), write(json))

  // Runs the certificate check of an OBP call that presents this certificate in PSD2-CERT
  private def certificateCheck(pem: String): Try[Boolean] = {
    val cc = CallContext(url = "/obp/v6.0.0/banks", requestHeaders = List(HTTPParam(RequestHeader.`PSD2-CERT`, List(pem))))
    Try(Await.result(APIUtil.passesPsd2Aisp(Some(cc)), 30.seconds)._1.openOrThrowException("no result"))
  }

  // Runs the Berlin Group checks of a call that presents this certificate in TPP-Signature-Certificate
  private def berlinGroupCall(pem: String, consumer: Box[Consumer]): Try[(Box[User], Option[CallContext])] = {
    val headers = List(
      HTTPParam(RequestHeader.`X-Request-ID`, List(UUID.randomUUID().toString)),
      HTTPParam(RequestHeader.`TPP-Signature-Certificate`, List(Base64.getEncoder.encodeToString(pem.getBytes(StandardCharsets.UTF_8)))))
    val url = "/berlin-group/v1.3/consents/some-consent-id"
    val cc = CallContext(url = url, requestHeaders = headers, consumer = consumer)
    Try(Await.result(BerlinGroupCheck.validate(Full(""), "GET", url, headers, (Empty, Some(cc))), 30.seconds))
  }

  Feature(s"Create Regulated Entity Certificate - POST /regulated-entities/REGULATED_ENTITY_ID/certificates - $VersionOfApi") {

    Scenario("anonymous access is 401, and a user without the Role gets 403", CreateEndpoint, VersionOfApi) {
      val entityId = createEntity()
      val json = PostRegulatedEntityCertificateJsonV600(newCertificatePem(), None, None)
      val anonymous = makePostRequest(certificates(entityId).POST, write(json))
      anonymous.code should equal(401)
      anonymous.body.extractAs[ErrorMessage].message should equal(AuthenticatedUserIsRequired)
      val noRole = postCertificate(entityId, json)
      noRole.code should equal(403)
      noRole.body.extractAs[ErrorMessage].message should equal(UserHasMissingRoles + canCreateRegulatedEntityCertificate)
    }

    Scenario("an unknown entity is 404, a bad certificate or bad dates are 400, and the same certificate twice is 409",
      CreateEndpoint, VersionOfApi) {
      grant(canCreateRegulatedEntityCertificate.toString)
      val entityId = createEntity()
      val pem = newCertificatePem()

      val unknown = postCertificate("no-such-entity-" + randomString(6), PostRegulatedEntityCertificateJsonV600(pem, None, None))
      unknown.code should equal(404)
      unknown.body.extractAs[ErrorMessage].message should equal(RegulatedEntityNotFound)

      val notACertificate = postCertificate(entityId, PostRegulatedEntityCertificateJsonV600("not a certificate", None, None))
      notACertificate.code should equal(400)
      notACertificate.body.extractAs[ErrorMessage].message should startWith(InvalidRegulatedEntityCertificate)

      val beyondItsOwnValidity = postCertificate(entityId,
        PostRegulatedEntityCertificateJsonV600(pem, None, Some("2999-01-01T00:00:00Z")))
      beyondItsOwnValidity.code should equal(400)
      beyondItsOwnValidity.body.extractAs[ErrorMessage].message should equal(InvalidRegulatedEntityCertificateDates)

      val created = postCertificate(entityId, PostRegulatedEntityCertificateJsonV600(pem, None, None))
      created.code should equal(201)
      val certificate = created.body.extractAs[RegulatedEntityCertificateJsonV600]
      certificate.regulated_entity_id should equal(entityId)
      certificate.is_current should equal(true)
      certificate.fingerprint_sha256 should have length 64

      val again = postCertificate(entityId, PostRegulatedEntityCertificateJsonV600(pem, None, None))
      again.code should equal(409)
      again.body.extractAs[ErrorMessage].message should equal(RegulatedEntityCertificateAlreadyExists)
      MappedRegulatedEntityProvider.deleteRegulatedEntity(entityId)
    }
  }

  Feature(s"Get and Delete Regulated Entity Certificates - $VersionOfApi") {

    Scenario("a user without the Role gets 403", GetEndpoint, DeleteEndpoint, VersionOfApi) {
      val entityId = createEntity()
      val get = makeGetRequest(certificates(entityId).GET <@ (user1))
      get.code should equal(403)
      get.body.extractAs[ErrorMessage].message should equal(UserHasMissingRoles + canGetRegulatedEntityCertificates)
      val delete = makeDeleteRequest((certificates(entityId) / "some-certificate-id").DELETE <@ (user1))
      delete.code should equal(403)
      delete.body.extractAs[ErrorMessage].message should equal(UserHasMissingRoles + canDeleteRegulatedEntityCertificate)
    }

    Scenario("an entity's certificates are listed, another entity's certificate is 404, and a deleted one is gone",
      GetEndpoint, DeleteEndpoint, VersionOfApi) {
      List(canCreateRegulatedEntityCertificate, canGetRegulatedEntityCertificates, canDeleteRegulatedEntityCertificate)
        .foreach(role => grant(role.toString))
      val entityId = createEntity()
      val otherEntityId = createEntity()
      val oldOne = postCertificate(entityId, PostRegulatedEntityCertificateJsonV600(newCertificatePem(), None, None))
        .body.extractAs[RegulatedEntityCertificateJsonV600]
      val newOne = postCertificate(entityId, PostRegulatedEntityCertificateJsonV600(newCertificatePem(), None, None))
        .body.extractAs[RegulatedEntityCertificateJsonV600]

      val listed = makeGetRequest(certificates(entityId).GET <@ (user1))
      listed.code should equal(200)
      listed.body.extractAs[RegulatedEntityCertificatesJsonV600].certificates.map(_.regulated_entity_certificate_id) should
        contain theSameElementsAs List(oldOne.regulated_entity_certificate_id, newOne.regulated_entity_certificate_id)

      val ofAnotherEntity = makeDeleteRequest((certificates(otherEntityId) / oldOne.regulated_entity_certificate_id).DELETE <@ (user1))
      ofAnotherEntity.code should equal(404)
      ofAnotherEntity.body.extractAs[ErrorMessage].message should equal(RegulatedEntityCertificateNotFound)

      val deleted = makeDeleteRequest((certificates(entityId) / oldOne.regulated_entity_certificate_id).DELETE <@ (user1))
      deleted.code should equal(204)
      makeGetRequest(certificates(entityId).GET <@ (user1)).body.extractAs[RegulatedEntityCertificatesJsonV600]
        .certificates.map(_.regulated_entity_certificate_id) should equal(List(newOne.regulated_entity_certificate_id))
      MappedRegulatedEntityProvider.deleteRegulatedEntity(entityId)
      MappedRegulatedEntityProvider.deleteRegulatedEntity(otherEntityId)
    }
  }

  Feature(s"Get Regulated Entity JWKS - GET /regulated-entities/REGULATED_ENTITY_ID/jwks - $VersionOfApi") {

    Scenario("anyone can read the keys of the current certificates, and an expired certificate is left out",
      JwksEndpoint, VersionOfApi) {
      grant(canCreateRegulatedEntityCertificate.toString)
      val entityId = createEntity()
      val current = List(newCertificatePem(), newCertificatePem()).map(pem =>
        postCertificate(entityId, PostRegulatedEntityCertificateJsonV600(pem, None, None))
          .body.extractAs[RegulatedEntityCertificateJsonV600])
      postCertificate(entityId, PostRegulatedEntityCertificateJsonV600(expiredCertificatePem, None, None)).code should equal(201)

      val response = makeGetRequest(jwks(entityId).GET)
      response.code should equal(200)
      val keys = (response.body \ "keys").children
      keys should have size 2
      keys.foreach { key =>
        (key \ "kty").extractAs[String] should equal("RSA")
        (key \ "n").extractAs[String] should not be empty
        (key \ "e").extractAs[String] should not be empty
        (key \ "kid").extractAs[String] should equal((key \ "x5t#S256").extractAs[String])
        (key \ "d") should equal(org.json4s.JNothing)
      }
      // Each key carries its own certificate, so it can be matched to the certificate that was added
      keys.map(key => (key \ "x5c").extract[List[String]].head) should contain theSameElementsAs
        current.map(_.certificate_pem.replaceAll("-----(BEGIN|END) CERTIFICATE-----", "").replaceAll("\\s", ""))
      MappedRegulatedEntityProvider.deleteRegulatedEntity(entityId)
    }

    Scenario("an entity with no current certificate gives an empty key set", JwksEndpoint, VersionOfApi) {
      grant(canCreateRegulatedEntityCertificate.toString)
      val withNoCertificate = createEntity()
      val withAnExpiredOne = createEntity()
      postCertificate(withAnExpiredOne, PostRegulatedEntityCertificateJsonV600(expiredCertificatePem, None, None)).code should equal(201)
      List(withNoCertificate, withAnExpiredOne).foreach { entityId =>
        val response = makeGetRequest(jwks(entityId).GET)
        response.code should equal(200)
        (response.body \ "keys") should equal(org.json4s.JArray(Nil))
        MappedRegulatedEntityProvider.deleteRegulatedEntity(entityId)
      }
    }

    Scenario("an unknown entity is 404", JwksEndpoint, VersionOfApi) {
      val response = makeGetRequest(jwks("no-such-entity-" + randomString(6)).GET)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(RegulatedEntityNotFound)
    }
  }

  Feature("The certificate check accepts any current certificate of an active entity") {

    Scenario("a new certificate added before the old one expires is accepted, and so is the old one") {
      setPropsValues("requirePsd2Certificates" -> "ONLINE", "regulated_entities.check_status" -> "true")
      grant(canCreateRegulatedEntityCertificate.toString)
      val entityId = createEntity()
      setStatus(entityId, "active")
      val oldPem = newCertificatePem()
      val newPem = newCertificatePem()
      postCertificate(entityId, PostRegulatedEntityCertificateJsonV600(oldPem, None, None)).code should equal(201)
      postCertificate(entityId, PostRegulatedEntityCertificateJsonV600(newPem, None, None)).code should equal(201)
      certificateCheck(oldPem).get should equal(true)
      certificateCheck(newPem).get should equal(true)
      MappedRegulatedEntityProvider.deleteRegulatedEntity(entityId)
    }

    Scenario("an expired certificate is refused with OBP-34105") {
      setPropsValues("requirePsd2Certificates" -> "ONLINE", "regulated_entities.check_status" -> "true")
      grant(canCreateRegulatedEntityCertificate.toString)
      val entityId = createEntity()
      val created = postCertificate(entityId, PostRegulatedEntityCertificateJsonV600(expiredCertificatePem, None, None))
      created.code should equal(201)
      created.body.extractAs[RegulatedEntityCertificateJsonV600].is_current should equal(false)
      val refused = certificateCheck(expiredCertificatePem)
      refused.isFailure should equal(true)
      refused.failed.get.getMessage should include(RegulatedEntityCertificateIsNotCurrent)
      MappedRegulatedEntityProvider.deleteRegulatedEntity(entityId)
    }

    Scenario("a suspended or revoked entity is refused with OBP-34104, even with a current certificate") {
      setPropsValues("requirePsd2Certificates" -> "ONLINE", "regulated_entities.check_status" -> "true")
      grant(canCreateRegulatedEntityCertificate.toString)
      List("suspended", "revoked").foreach { status =>
        withClue(status) {
          val entityId = createEntity()
          setStatus(entityId, status)
          val pem = newCertificatePem()
          postCertificate(entityId, PostRegulatedEntityCertificateJsonV600(pem, None, None)).code should equal(201)
          val refused = certificateCheck(pem)
          refused.isFailure should equal(true)
          refused.failed.get.getMessage should include(RegulatedEntityIsNotActive)
          refused.failed.get.getMessage should include(s"'$status'")
          MappedRegulatedEntityProvider.deleteRegulatedEntity(entityId)
        }
      }
    }

    Scenario("a TPP that called before is refused with OBP-34104 once suspended, with requirePsd2Certificates left at NONE") {
      setPropsValues("regulated_entities.check_status" -> "true", "berlin_group_mandatory_headers" -> RequestHeader.`X-Request-ID`)
      grant(canCreateRegulatedEntityCertificate.toString)
      // The entity starts with no status, which counts as active
      val entityId = createEntity()
      val pem = newCertificatePem()
      postCertificate(entityId, PostRegulatedEntityCertificateJsonV600(pem, None, None)).code should equal(201)

      val firstCall = berlinGroupCall(pem, Empty)
      firstCall.isSuccess should equal(true)
      val consumer = firstCall.get._2.map(_.consumer).getOrElse(Empty)
      consumer.isDefined should equal(true)
      // The second call comes from the Consumer the first call created
      berlinGroupCall(pem, consumer).isSuccess should equal(true)

      setStatus(entityId, "suspended")
      val refused = berlinGroupCall(pem, consumer)
      refused.isFailure should equal(true)
      refused.failed.get.getMessage should include(RegulatedEntityIsNotActive)
      refused.failed.get.getMessage should include("403")
      refused.failed.get.getMessage should include("'suspended'")
      MappedRegulatedEntityProvider.deleteRegulatedEntity(entityId)
    }

    Scenario("a deleted certificate is no longer accepted") {
      setPropsValues("requirePsd2Certificates" -> "ONLINE")
      List(canCreateRegulatedEntityCertificate, canDeleteRegulatedEntityCertificate).foreach(role => grant(role.toString))
      val entityId = createEntity()
      val pem = newCertificatePem()
      val created = postCertificate(entityId, PostRegulatedEntityCertificateJsonV600(pem, None, None))
        .body.extractAs[RegulatedEntityCertificateJsonV600]
      certificateCheck(pem).get should equal(true)
      makeDeleteRequest((certificates(entityId) / created.regulated_entity_certificate_id).DELETE <@ (user1)).code should equal(204)
      val refused = certificateCheck(pem)
      refused.isFailure should equal(true)
      refused.failed.get.getMessage should include(RegulatedEntityNotFoundByCertificate)
      MappedRegulatedEntityProvider.deleteRegulatedEntity(entityId)
    }
  }
}

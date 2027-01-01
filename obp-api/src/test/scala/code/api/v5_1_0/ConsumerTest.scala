/**
Open Bank Project - API
Copyright (C) 2011-2019, TESOBE GmbH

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
package code.api.v5_1_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import org.json4s._
import code.api.ResourceDocs1_4_0.SwaggerDefinitionsJSON
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole._
import code.api.util.ErrorMessages.{ConsumerCertificateAlreadyExists, InvalidJsonFormat, AuthenticatedUserIsRequired, ApplicationNotIdentified, UserHasMissingRoles, UserNoPermissionUpdateConsumer}
import code.api.v2_1_0.ConsumerRedirectUrlJSON
import code.api.v3_1_0.ConsumerJsonV310
import code.api.v5_1_0.Http4s510.Implementations5_1_0
import code.consumer.Consumers
import code.entitlement.Entitlement
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.util.ApiVersion
import org.json4s.native.Serialization.write
import org.scalatest.Tag

class ConsumerTest extends V510ServerSetup {

  /**
   * Test tags
   * Example: To run tests with tag "getPermissions":
   * 	mvn test -D tagsToInclude
   *
   *  This is made possible by the scalatest maven plugin
   */
  object VersionOfApi extends Tag(ApiVersion.v5_1_0.toString)
  object CreateConsumer extends Tag(nameOf(Implementations5_1_0.createConsumer))
  object GetConsumers extends Tag(nameOf(Implementations5_1_0.getConsumers))
  object UpdateConsumerRedirectURL extends Tag(nameOf(Implementations5_1_0.updateConsumerRedirectURL))
  object UpdateConsumerLogoURL extends Tag(nameOf(Implementations5_1_0.updateConsumerLogoURL))
  object UpdateConsumerName extends Tag(nameOf(Implementations5_1_0.updateConsumerName))
  object UpdateConsumerCertificate extends Tag(nameOf(Implementations5_1_0.updateConsumerCertificate))
  object GetConsumer extends Tag(nameOf(Implementations5_1_0.getConsumer))
  object CreateMyConsumer extends Tag(nameOf(Implementations5_1_0.createMyConsumer))

  // a certificate fits one Consumer, and the Consumer table survives between runs
  private def ownCertificate(json: CreateConsumerRequestJsonV510) = json.copy(client_certificate =
    Some(s"-----BEGIN CERTIFICATE-----\n${java.util.UUID.randomUUID}\n-----END CERTIFICATE-----"))

  Feature("Test all error cases ") {
    Scenario("We test the authentication errors", UpdateConsumerName, GetConsumer, CreateConsumer, GetConsumers, UpdateConsumerRedirectURL, UpdateConsumerLogoURL, UpdateConsumerCertificate,  VersionOfApi) {
      When("We make a request v5.1.0")
      lazy val createConsumerRequestJson = SwaggerDefinitionsJSON.createConsumerRequestJsonV510
      val requestApiEndpoint1 = (v5_1_0_Request / "management" / "consumers").POST
      val responseApiEndpoint1 = makePostRequest(requestApiEndpoint1, write(createConsumerRequestJson))

      val requestApiEndpoint2 = (v5_1_0_Request / "management" / "consumers").GET
      val responseApiEndpoint2 = makeGetRequest(requestApiEndpoint2)

      val requestApiEndpoint3= (v5_1_0_Request / "management" / "consumers" / "CONSUMER_ID" / "consumer" / "redirect_url").PUT
      val responseApiEndpoint3 = makePutRequest(requestApiEndpoint3, write(createConsumerRequestJson))

      val requestApiEndpoint4 = (v5_1_0_Request /"management" / "consumers" / "CONSUMER_ID" / "consumer" / "logo_url").PUT
      val responseApiEndpoint4 = makePutRequest(requestApiEndpoint4, write(createConsumerRequestJson))

      val requestApiUpdateConsumerName = (v5_1_0_Request /"management" / "consumers" / "CONSUMER_ID" / "consumer" / "name").PUT
      val responseApiUpdateConsumerName = makePutRequest(requestApiUpdateConsumerName, write(createConsumerRequestJson))

      val requestApiUpdateConsumerCertificate = (v5_1_0_Request /"management" / "consumers" / "CONSUMER_ID" / "consumer" / "certificate").PUT
      val responseApiUpdateConsumerCertificate = makePutRequest(requestApiUpdateConsumerCertificate, write(createConsumerRequestJson))

      val requestApiEndpoint6 = (v5_1_0_Request / "my" / "consumers").POST
      val responseApiEndpoint6 = makePostRequest(requestApiEndpoint6, write(createConsumerRequestJson))
      
      Then(s"we should get the error messages")
      responseApiEndpoint1.code should equal(401)
      responseApiEndpoint2.code should equal(401)
      responseApiEndpoint3.code should equal(401)
      responseApiEndpoint4.code should equal(401)
      responseApiEndpoint6.code should equal(401)
      responseApiEndpoint1.body.toString contains(s"$AuthenticatedUserIsRequired") should be (true)
      responseApiEndpoint2.body.toString contains(s"$AuthenticatedUserIsRequired") should be (true)
      responseApiEndpoint3.body.toString contains(s"$AuthenticatedUserIsRequired") should be (true)
      responseApiEndpoint4.body.toString contains(s"$AuthenticatedUserIsRequired") should be (true)
      responseApiEndpoint6.body.toString contains(s"$AuthenticatedUserIsRequired") should be (true)

      responseApiUpdateConsumerName.code should equal(401)
      responseApiUpdateConsumerName.body.toString contains(s"$AuthenticatedUserIsRequired") should be (true)

      responseApiUpdateConsumerCertificate.code should equal(401)
      responseApiUpdateConsumerCertificate.body.toString contains(s"$AuthenticatedUserIsRequired") should be (true)

      // Endpoint GetConsumer
      val requestApiEndpoint5 = (v5_1_0_Request / "management" / "consumers" / "whatever").GET
      val responseApiEndpoint5 = makeGetRequest(requestApiEndpoint5)
      responseApiEndpoint5.code should equal(401)
      responseApiEndpoint5.body.toString contains(s"$AuthenticatedUserIsRequired") should be (true)
    }

    Scenario("We test the missing roles errors", UpdateConsumerName, GetConsumer, CreateConsumer, GetConsumers, UpdateConsumerRedirectURL, UpdateConsumerLogoURL, UpdateConsumerCertificate, VersionOfApi) {
      When("We make a request v5.1.0")

      lazy val wrongJsonForTesting = SwaggerDefinitionsJSON.routing
      val requestApiEndpoint1 = (v5_1_0_Request / "management" / "consumers").POST<@ (user1)
      val responseApiEndpoint1 = makePostRequest(requestApiEndpoint1, write(wrongJsonForTesting))

      val requestApiEndpoint2 = (v5_1_0_Request / "management" / "consumers").GET <@ (user1)
      val responseApiEndpoint2 = makeGetRequest(requestApiEndpoint2)

      val requestApiEndpoint3= (v5_1_0_Request / "management" / "consumers" / "CONSUMER_ID" / "consumer" / "redirect_url").PUT<@ (user1)
      val responseApiEndpoint3 = makePutRequest(requestApiEndpoint3, write(wrongJsonForTesting))

      val requestApiEndpoint4 = (v5_1_0_Request /"management" / "consumers" / "CONSUMER_ID" / "consumer" / "logo_url").PUT<@ (user1)
      val responseApiEndpoint4 = makePutRequest(requestApiEndpoint4, write(wrongJsonForTesting))

      val requestApiUpdateConsumerName = (v5_1_0_Request /"management" / "consumers" / "CONSUMER_ID" / "consumer" / "name").PUT<@ (user1)
      val responseApiUpdateConsumerName = makePutRequest(requestApiUpdateConsumerName, write(wrongJsonForTesting))

      val requestApiUpdateConsumerCertificate = (v5_1_0_Request / "management" / "consumers" / "CONSUMER_ID" / "consumer" / "certificate").PUT <@ (user1)
      val responseApiUpdateConsumerCertificate = makePutRequest(requestApiUpdateConsumerCertificate, write(wrongJsonForTesting))

      Then(s"we should get the error messages")
      responseApiEndpoint1.code should equal(403)
      responseApiEndpoint1.body.toString contains(s"$canCreateConsumer") should be (true)
      responseApiEndpoint2.code should equal(403)
      responseApiEndpoint2.body.toString contains(s"$canGetConsumers") should be (true)
      responseApiEndpoint3.code should equal(403)
      responseApiEndpoint3.body.toString contains(s"$canUpdateConsumerRedirectUrl") should be (true)
      responseApiEndpoint4.code should equal(403)
      responseApiEndpoint4.body.toString contains(s"$canUpdateConsumerLogoUrl") should be (true)
      responseApiUpdateConsumerName.code should equal(403)
      responseApiUpdateConsumerName.body.toString contains(s"$canUpdateConsumerName") should be (true)

      responseApiUpdateConsumerCertificate.code should equal(403)
      responseApiUpdateConsumerCertificate.body.toString contains(s"$canUpdateConsumerCertificate") should be (true)

      // Endpoint GetConsumer
      val requestApiEndpoint5 = (v5_1_0_Request / "management" / "consumers" / "whatever").GET <@ user1
      val responseApiEndpoint5 = makeGetRequest(requestApiEndpoint5)
      responseApiEndpoint5.code should equal(403)
      responseApiEndpoint5.body.toString contains (s"$canGetConsumers") should be(true)
    }

    Scenario("We added the proper roles, but wrong json", UpdateConsumerName, CreateConsumer, GetConsumers, UpdateConsumerRedirectURL, UpdateConsumerLogoURL,  VersionOfApi) {
      When("we first grant the missing roles:")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateConsumer.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateConsumerLogoUrl.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateConsumerRedirectUrl.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateConsumerName.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateConsumerCertificate.toString)

      When("We make a request v5.1.0")
      lazy val wrongJsonForTesting = SwaggerDefinitionsJSON.postApiCollectionJson400
      val requestApiEndpoint1 = (v5_1_0_Request / "management" / "consumers").POST<@ (user1)
      val responseApiEndpoint1 = makePostRequest(requestApiEndpoint1, write(wrongJsonForTesting))

      val requestApiEndpoint3= (v5_1_0_Request / "management" / "consumers" / "CONSUMER_ID" / "consumer" / "redirect_url").PUT<@ (user1)
      val responseApiEndpoint3 = makePutRequest(requestApiEndpoint3, write(wrongJsonForTesting))

      val requestApiEndpoint4 = (v5_1_0_Request /"management" / "consumers" / "CONSUMER_ID" / "consumer" / "logo_url").PUT<@ (user1)
      val responseApiEndpoint4 = makePutRequest(requestApiEndpoint4, write(wrongJsonForTesting))

      val requestApiUpdateConsumerName = (v5_1_0_Request / "management" / "consumers" / "CONSUMER_ID" / "consumer" / "name").PUT <@ (user1)
      val responseApiUpdateConsumerName = makePutRequest(requestApiUpdateConsumerName, write(wrongJsonForTesting))

      val requestApiUpdateConsumerCertificate = (v5_1_0_Request / "management" / "consumers" / "CONSUMER_ID" / "consumer" / "certificate").PUT <@ (user1)
      val responseApiUpdateConsumerCertificate = makePutRequest(requestApiUpdateConsumerCertificate, write(wrongJsonForTesting))

      Then(s"we should get the error messages")
      responseApiEndpoint1.code should equal(400)
      responseApiEndpoint1.body.toString contains(s"$InvalidJsonFormat") should be (true)
      responseApiEndpoint3.code should equal(400)
      responseApiEndpoint3.body.toString contains(s"$InvalidJsonFormat") should be (true)
      responseApiEndpoint4.code should equal(400)
      responseApiEndpoint4.body.toString contains(s"$InvalidJsonFormat") should be (true)
      responseApiUpdateConsumerName.code should equal(400)
      responseApiUpdateConsumerName.body.toString contains(s"$InvalidJsonFormat") should be (true)

      responseApiUpdateConsumerCertificate.code should equal(400)
      responseApiUpdateConsumerCertificate.body.toString contains(s"$InvalidJsonFormat") should be (true)
    }
  }

  Feature(s"test all successful cases") {
    Scenario("we create, update and get consumers", UpdateConsumerName, GetConsumer, CreateConsumer, GetConsumers, UpdateConsumerRedirectURL, UpdateConsumerLogoURL, VersionOfApi) {

      When("we first grant the missing roles:")
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateConsumer.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canGetConsumers.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateConsumerLogoUrl.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateConsumerRedirectUrl.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateConsumerName.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateConsumerCertificate.toString)

      lazy val createConsumerRequestJsonV510 = ownCertificate(SwaggerDefinitionsJSON.createConsumerRequestJsonV510)
      lazy val consumerRedirectUrlJSON = SwaggerDefinitionsJSON.consumerRedirectUrlJSON
      lazy val consumerLogoUrlJson = SwaggerDefinitionsJSON.consumerLogoUrlJson
      lazy val consumerNameJson = SwaggerDefinitionsJSON.consumerNameJson
      lazy val consumerCertificateJson = SwaggerDefinitionsJSON.consumerCertificateJson
        .copy(certificate = ownCertificate(createConsumerRequestJsonV510).client_certificate.head)
      val requestApiEndpoint1 = (v5_1_0_Request / "management" / "consumers").POST<@ (user1)
      val responseApiEndpoint1 = makePostRequest(requestApiEndpoint1, write(createConsumerRequestJsonV510))
      val consumerId = responseApiEndpoint1.body.extractAs[ConsumerJsonV510].consumer_id

      val requestApiEndpoint2 = (v5_1_0_Request / "management" / "consumers").GET <@ (user1)
      val responseApiEndpoint2 = makeGetRequest(requestApiEndpoint2)

      val requestApiEndpoint3= (v5_1_0_Request / "management" / "consumers" / consumerId / "consumer" / "redirect_url").PUT<@ (user1)
      val responseApiEndpoint3 = makePutRequest(requestApiEndpoint3, write(consumerRedirectUrlJSON))
      val redirectUrl = responseApiEndpoint3.body.extractAs[ConsumerJsonV510].redirect_url
      redirectUrl shouldBe(consumerRedirectUrlJSON.redirect_url)
      
      
      val requestApiEndpoint4 = (v5_1_0_Request /"management" / "consumers" / consumerId / "consumer" / "logo_url").PUT<@ (user1)
      val responseApiEndpoint4 = makePutRequest(requestApiEndpoint4, write(consumerLogoUrlJson))
      val logoUrl = responseApiEndpoint4.body.extractAs[ConsumerJsonV510].logo_url
      logoUrl.head shouldBe(consumerLogoUrlJson.logo_url)

      val requestApiUpdateConsumerName = (v5_1_0_Request /"management" / "consumers" / consumerId / "consumer" / "name").PUT<@ (user1)
      val responseApiUpdateConsumerName = makePutRequest(requestApiUpdateConsumerName, write(consumerNameJson))
      val name = responseApiUpdateConsumerName.body.extractAs[ConsumerJsonV510].app_name
      name shouldBe(consumerNameJson.app_name)

      val requestApiUpdateConsumerCertificate = (v5_1_0_Request / "management" / "consumers" / consumerId / "consumer" / "certificate").PUT <@ (user1)
      val responseApiUpdateConsumerCertificate = makePutRequest(requestApiUpdateConsumerCertificate, write(consumerCertificateJson))
      val certificatePem = responseApiUpdateConsumerCertificate.body.extractAs[ConsumerJsonV510].certificate_pem
      certificatePem shouldBe(consumerCertificateJson.certificate)
      
      Then(s"we should get the error messages")
      responseApiEndpoint1.code should equal(201)
      responseApiEndpoint2.code should equal(200)
      responseApiEndpoint3.code should equal(200)
      responseApiEndpoint4.code should equal(200)
      
      Then("we try to get the consumers and check it ")
      
      {
        val requestApiEndpoint2 = (v5_1_0_Request / "management" / "consumers").GET <@ (user1)
        val responseApiEndpoint2 = makeGetRequest(requestApiEndpoint2)

        val consumers = responseApiEndpoint2.body.extractAs[ConsumersJsonV510].consumers
        consumers.find(_.consumer_id ==consumerId).head.redirect_url shouldBe(consumerRedirectUrlJSON.redirect_url)
        consumers.find(_.consumer_id ==consumerId).head.logo_url.head shouldBe(consumerLogoUrlJson.logo_url)
        And("no consumer key is handed out by the list")
        consumers.map(_.consumer_key).distinct shouldBe List(code.api.util.APIUtil.RedactedConsumerKey)

        // Endpoint GetConsumer
        val requestApiEndpoint5 = (v5_1_0_Request / "management" / "consumers" / consumerId).GET <@ user1
        val consumer = makeGetRequest(requestApiEndpoint5).body.extractAs[ConsumerJsonV310]
        consumer.consumer_id shouldBe consumerId
      }


      // A Consumer name that is already taken gets a random suffix, and the Consumer table survives
      // between runs, so this Consumer gets a name no earlier run can have used.
      val myConsumerRequestJson = ownCertificate(createConsumerRequestJsonV510).copy(app_name = "myConsumer" + java.util.UUID.randomUUID.toString)
      // only an instance that enables consumers by default lets the creator ask for an enabled Consumer
      setPropsValues("consumers_enabled_by_default" -> "true")
      val requestApiEndpoint6 = (v5_1_0_Request / "my" / "consumers").POST<@ (user1)
      val responseApiEndpoint6 = makePostRequest(requestApiEndpoint6, write(myConsumerRequestJson))
      val consumerJson6 = responseApiEndpoint6.body.extractAs[ConsumerJsonOnlyForPostResponseV510]
      consumerJson6.app_name shouldBe myConsumerRequestJson.app_name
      consumerJson6.redirect_url shouldBe createConsumerRequestJsonV510.redirect_url
      consumerJson6.logo_url.headOption shouldBe createConsumerRequestJsonV510.logo_url.headOption
      consumerJson6.description shouldBe createConsumerRequestJsonV510.description
      consumerJson6.developer_email shouldBe createConsumerRequestJsonV510.developer_email
      consumerJson6.enabled shouldBe createConsumerRequestJsonV510.enabled
      consumerJson6.certificate_pem shouldBe myConsumerRequestJson.client_certificate.head

    }

    Scenario("A user creates their own Consumer asking for it enabled, on an instance that does not enable consumers by default", CreateMyConsumer, VersionOfApi) {
      // the body's enabled flag used to be taken as is, so any logged-in user got a working key without an admin
      setPropsValues("consumers_enabled_by_default" -> "false")
      val myConsumerRequestJson = ownCertificate(SwaggerDefinitionsJSON.createConsumerRequestJsonV510).copy(
        app_name = "myConsumer" + java.util.UUID.randomUUID.toString, enabled = true)
      When("We create the Consumer with POST /my/consumers")
      val request = (v5_1_0_Request / "my" / "consumers").POST <@ (user1)
      val response = makePostRequest(request, write(myConsumerRequestJson))
      Then("The Consumer is created but stays disabled until an admin enables it")
      response.code should equal(201)
      response.body.extractAs[ConsumerJsonOnlyForPostResponseV510].enabled shouldBe false
    }

    Scenario("A user cannot create a Consumer with a client certificate another Consumer holds", CreateConsumer, CreateMyConsumer, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateConsumer.toString)
      val first = ownCertificate(SwaggerDefinitionsJSON.createConsumerRequestJsonV510)
        .copy(app_name = "certHolder" + java.util.UUID.randomUUID.toString)
      makePostRequest((v5_1_0_Request / "management" / "consumers").POST <@ (user1), write(first)).code should equal(201)

      When("user2 creates their own Consumer with the same certificate, written on one line")
      val sameCertificate = first.client_certificate.map(_.replace("\n", ""))
      val second = first.copy(app_name = "certCopy" + java.util.UUID.randomUUID.toString, client_certificate = sameCertificate)
      val response = makePostRequest((v5_1_0_Request / "my" / "consumers").POST <@ (user2), write(second))

      Then("The Consumer is not created")
      response.code should equal(400)
      (response.body \ "message").extractAs[String] should include(ConsumerCertificateAlreadyExists)
    }

    scenario("A user cannot give a Consumer a client certificate another Consumer holds", UpdateConsumerCertificate, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateConsumer.toString)
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateConsumerCertificate.toString)
      def create(json: CreateConsumerRequestJsonV510) = {
        val response = makePostRequest((v5_1_0_Request / "management" / "consumers").POST <@ (user1),
          write(json.copy(app_name = "certUpdate" + java.util.UUID.randomUUID.toString)))
        response.code should equal(201)
        response.body.extractAs[ConsumerJsonV510].consumer_id
      }
      val first = ownCertificate(SwaggerDefinitionsJSON.createConsumerRequestJsonV510)
      create(first)
      val secondConsumerId = create(ownCertificate(SwaggerDefinitionsJSON.createConsumerRequestJsonV510))

      When("the second Consumer's certificate is changed to the first one's")
      val response = makePutRequest(
        (v5_1_0_Request / "management" / "consumers" / secondConsumerId / "consumer" / "certificate").PUT <@ (user1),
        write(SwaggerDefinitionsJSON.consumerCertificateJson.copy(certificate = first.client_certificate.head)))

      Then("the change is refused and the second Consumer keeps its own certificate")
      response.code should equal(400)
      (response.body \ "message").extractAs[String] should include(ConsumerCertificateAlreadyExists)
      Consumers.consumers.vend.getConsumerByConsumerId(secondConsumerId)
        .openOrThrowException("the test consumer is gone").clientCertificate should not equal(first.client_certificate.head)
    }

    scenario("A Berlin Group TPP's new Consumer does not get a certificate another Consumer holds", VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateConsumer.toString)
      val first = ownCertificate(SwaggerDefinitionsJSON.createConsumerRequestJsonV510)
        .copy(app_name = "certHolder" + java.util.UUID.randomUUID.toString)
      makePostRequest((v5_1_0_Request / "management" / "consumers").POST <@ (user1), write(first)).code should equal(201)
      val pem = first.client_certificate.head

      When("the TPP's Consumer is made and then given the certificate, as a signed Berlin Group request does")
      val tppConsumer = Consumers.consumers.vend.getOrCreateConsumer(
        consumerId = None, key = Some(java.util.UUID.randomUUID.toString), secret = Some("secret"), aud = None,
        azp = Some("TPP" + java.util.UUID.randomUUID.toString), iss = Some("TPP-Signature-Certificate"), sub = None,
        isActive = Some(true), name = None, appType = None, description = None, developerEmail = None,
        redirectURL = None, createdByUserId = None, certificate = None, logoUrl = None
      ).openOrThrowException("the TPP consumer was not made")
      val updated = Consumers.consumers.vend.updateConsumer(tppConsumer.id, certificate = Some(pem))

      Then("the certificate is refused, and a new Consumer cannot be made with it either")
      updated.asInstanceOf[net.liftweb.common.Failure].msg should equal(ConsumerCertificateAlreadyExists)
      val created = Consumers.consumers.vend.getOrCreateConsumer(
        consumerId = None, key = Some(java.util.UUID.randomUUID.toString), secret = Some("secret"), aud = None,
        azp = Some("TPP" + java.util.UUID.randomUUID.toString), iss = Some("TPP-Signature-Certificate"), sub = None,
        isActive = Some(true), name = None, appType = None, description = None, developerEmail = None,
        redirectURL = None, createdByUserId = None, certificate = Some(pem.replace("\n", "")), logoUrl = None)
      created.asInstanceOf[net.liftweb.common.Failure].msg should equal(ConsumerCertificateAlreadyExists)
    }
  }

  // Ported from v2.1.0 UpdateConsumerRedirectUrlTest, which is commented out with that version.
  Feature("Only the user who created a Consumer can change its redirect URL") {
    val newRedirectUrl = "x-com.tesobe.helloobp.ios://callback"

    def consumerCreatedByUser1(): String = {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canCreateConsumer.toString)
      val created = makePostRequest((v5_1_0_Request / "management" / "consumers").POST <@ (user1),
        write(ownCertificate(SwaggerDefinitionsJSON.createConsumerRequestJsonV510).copy(app_name = "redirect" + java.util.UUID.randomUUID.toString)))
      created.code should equal(201)
      created.body.extractAs[ConsumerJsonV510].consumer_id
    }

    def redirectUrlRequest(consumerId: String) =
      v5_1_0_Request / "management" / "consumers" / consumerId / "consumer" / "redirect_url"

    Scenario("a user with the role cannot change the redirect URL of a Consumer another user created", UpdateConsumerRedirectURL, VersionOfApi) {
      val consumerId = consumerCreatedByUser1()
      val redirectUrlBefore = Consumers.consumers.vend.getConsumerByConsumerId(consumerId)
        .openOrThrowException("the test consumer is gone").redirectURL
      Entitlement.entitlement.vend.addEntitlement("", resourceUser2.userId, canUpdateConsumerRedirectUrl.toString)

      When("user2 changes the redirect URL of user1's Consumer")
      val response = makePutRequest(redirectUrlRequest(consumerId).PUT <@ (user2), write(ConsumerRedirectUrlJSON(newRedirectUrl)))

      Then("the change is refused and the redirect URL stays as it was")
      response.code should equal(400)
      (response.body \ "message").extractAs[String] should include(UserNoPermissionUpdateConsumer)
      Consumers.consumers.vend.getConsumerByConsumerId(consumerId)
        .openOrThrowException("the test consumer is gone").redirectURL should equal(redirectUrlBefore)
    }

    Scenario("the role is needed even when consumers are enabled by default", UpdateConsumerRedirectURL, VersionOfApi) {
      // The role used to be checked only when consumers_enabled_by_default was false.
      val consumerId = consumerCreatedByUser1()
      setPropsValues("consumers_enabled_by_default" -> "true")

      When("user1, the creator, changes the redirect URL without the role")
      val response = makePutRequest(redirectUrlRequest(consumerId).PUT <@ (user1), write(ConsumerRedirectUrlJSON(newRedirectUrl)))

      Then("the change is refused with UserHasMissingRoles")
      response.code should equal(403)
      (response.body \ "message").extractAs[String] should equal(UserHasMissingRoles + canUpdateConsumerRedirectUrl)
    }

    Scenario("a disabled Consumer stays disabled after its redirect URL changes", UpdateConsumerRedirectURL, VersionOfApi) {
      val consumerId = consumerCreatedByUser1()
      val consumer = Consumers.consumers.vend.getConsumerByConsumerId(consumerId).openOrThrowException("the test consumer is gone")
      Consumers.consumers.vend.updateConsumer(consumer.id, isActive = Some(false))
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canUpdateConsumerRedirectUrl.toString)
      setPropsValues("consumers_enabled_by_default" -> "true")

      When("user1, the creator, changes the redirect URL of the disabled Consumer")
      val response = makePutRequest(redirectUrlRequest(consumerId).PUT <@ (user1), write(ConsumerRedirectUrlJSON(newRedirectUrl)))

      Then("the redirect URL changes and the Consumer is still disabled")
      response.code should equal(200)
      val after = Consumers.consumers.vend.getConsumerByConsumerId(consumerId).openOrThrowException("the test consumer is gone")
      after.redirectURL should equal(newRedirectUrl)
      after.isActive should equal(false)
    }
  }

}

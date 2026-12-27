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

package code.api.ResourceDocs1_4_0

import code.api.cache.Caching
import code.api.util.{APIUtil, ResourceDocFilters}
import code.setup.OBPReq
import com.openbankproject.commons.model.enums.ContentParam
import com.openbankproject.commons.util.JsonAliases
import org.scalatest.Tag

import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.util.UUID

/**
 * This suite checks that a cached resource document is sent as it was stored. The documents are up
 * to eight megabytes, so parsing one only to write the same JSON again costs more than everything
 * else in the request. The stored text used here has spaces that a second rendering would drop.
 */
class ResourceDocsCachedResponseTest extends ResourceDocsV140ServerSetup {

  object CachedResponse extends Tag("ResourceDocsCachedResponse")

  private val httpClient = HttpClient.newHttpClient()

  private def rawGet(request: OBPReq): HttpResponse[String] =
    httpClient.send(HttpRequest.newBuilder(URI.create(request.url)).GET().build(), HttpResponse.BodyHandlers.ofString())

  private def storedText() = s"""{ "stored" : "${UUID.randomUUID()}",  "number" : 1.50 }"""

  private def documentKey(
    apiVersion: String,
    prefix: Option[String] = None,
    content: Option[ContentParam] = None,
    isVersion4OrHigher: Option[Boolean] = Some(true)
  ): String = APIUtil.createResourceDocCacheKey(prefix, apiVersion,
    ResourceDocFilters.forResourceDocs(None, None), None, content, None, isVersion4OrHigher)

  private def redisIsReachable: Boolean = {
    val probe = s"probe-${UUID.randomUUID()}"
    Caching.setStaticResourceDocCache(probe, probe)
    Caching.getStaticResourceDocCache(probe).contains(probe)
  }

  /** Stores `text` with `set`, and cancels the scenario when Redis is not there to keep it. */
  private def store(text: String)(set: String => Unit)(get: => Option[String]): Unit = {
    set(text)
    assume(get.contains(text), "Redis is not reachable, so nothing is cached")
  }

  private def checkSentAsStored(request: OBPReq, text: String): Unit = {
    val response = rawGet(request)
    response.statusCode() should equal(200)
    response.headers().firstValue("Content-Type").orElse("").toLowerCase should startWith("application/json")
    response.body() should equal(text)
  }

  feature("A cached resource document is sent as it was stored") {

    scenario("the obp format, for all, static and dynamic content", CachedResponse) {
      val request = ResourceDocsV5_1Request / "resource-docs" / "v5.1.0" / "obp"

      val all = storedText()
      val allKey = documentKey("v5.1.0")
      store(all)(Caching.setAllResourceDocCache(allKey, _))(Caching.getAllResourceDocCache(allKey))
      checkSentAsStored(request, all)

      val static = storedText()
      val staticKey = documentKey("v5.1.0", content = Some(ContentParam.STATIC))
      store(static)(Caching.setStaticResourceDocCache(staticKey, _))(Caching.getStaticResourceDocCache(staticKey))
      checkSentAsStored(request.copy(baseUrl = request.url + "?content=static"), static)

      val dynamic = storedText()
      val dynamicKey = documentKey("v5.1.0", content = Some(ContentParam.DYNAMIC))
      store(dynamic)(Caching.setDynamicResourceDocCache(dynamicKey, _))(Caching.getDynamicResourceDocCache(dynamicKey))
      checkSentAsStored(request.copy(baseUrl = request.url + "?content=dynamic"), dynamic)
    }

    scenario("the swagger and openapi formats", CachedResponse) {
      val swagger = storedText()
      val swaggerKey = documentKey("v5.1.0")
      store(swagger)(Caching.setStaticSwaggerDocCache(swaggerKey, _))(Caching.getStaticSwaggerDocCache(swaggerKey))
      checkSentAsStored(ResourceDocsV5_1Request / "resource-docs" / "v5.1.0" / "swagger", swagger)

      val openApi = storedText()
      val openApiKey = documentKey("v5.1.0", prefix = Some("openapi31"))
      store(openApi)(Caching.setStaticSwaggerDocCache(openApiKey, _))(Caching.getStaticSwaggerDocCache(openApiKey))
      checkSentAsStored(ResourceDocsV5_1Request / "resource-docs" / "v5.1.0" / "openapi", openApi)
    }

    scenario("the bank level obp format and the message docs", CachedResponse) {
      val bankLevel = storedText()
      val bankLevelKey = documentKey("v5.1.0", prefix = Some("SYS"), isVersion4OrHigher = None)
      store(bankLevel)(Caching.setDynamicResourceDocCache(bankLevelKey, _))(Caching.getDynamicResourceDocCache(bankLevelKey))
      checkSentAsStored(ResourceDocsV5_1Request / "banks" / "SYS" / "resource-docs" / "v5.1.0" / "obp", bankLevel)

      val messageDocs = storedText()
      val messageDocsKey = documentKey("rest_vMar2019", isVersion4OrHigher = None)
      store(messageDocs)(Caching.setStaticSwaggerDocCache(messageDocsKey, _))(Caching.getStaticSwaggerDocCache(messageDocsKey))
      checkSentAsStored(ResourceDocsV3_1Request / "message-docs" / "rest_vMar2019" / "swagger2.0", messageDocs)
    }
  }

  feature("A document for one API Collection is not kept in the cache") {

    scenario("the swagger and openapi formats with an api-collection-id", CachedResponse) {
      assume(redisIsReachable, "Redis is not reachable, so nothing is cached")
      List("swagger" -> None, "openapi" -> Some("openapi31"), "openapi.yaml" -> Some("openapi31yaml")).foreach {
        case (format, prefix) =>
          val collectionId = UUID.randomUUID().toString
          val request = ResourceDocsV5_1Request / "resource-docs" / "v5.1.0" / format
          val response = rawGet(request.copy(baseUrl = request.url + s"?api-collection-id=$collectionId"))
          val key = APIUtil.createResourceDocCacheKey(prefix, "v5.1.0",
            ResourceDocFilters.forResourceDocs(None, None), None, None, Some(collectionId), Some(true))
          withClue(s"$format: ") {
            response.statusCode() should equal(200)
            Caching.getStaticSwaggerDocCache(key) should be(None)
          }
      }
    }
  }

  feature("A resource document is the same whether it was just built or came from the cache") {

    scenario("the first and the second request get the same text", CachedResponse) {
      List("obp", "swagger", "openapi").foreach { format =>
        // This filter is used by no other suite, so the first request builds the document.
        val request = ResourceDocsV5_1Request / "resource-docs" / "v5.1.0" / format
        val url = request.url + "?content=static&functions=getBanks,getCurrentUser,createConsumer"
        val built = rawGet(request.copy(baseUrl = url))
        val cached = rawGet(request.copy(baseUrl = url))
        withClue(s"$format: ") {
          built.statusCode() should equal(200)
          JsonAliases.parse(built.body()).children should not be empty
          // Without Redis the second answer is built again, and its creation date differs.
          if (redisIsReachable) cached.body() should equal(built.body())
        }
      }
    }
  }
}

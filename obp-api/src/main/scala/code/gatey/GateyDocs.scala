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

package code.gatey

import code.api.util.APIUtil.{EmptyBody, ResourceDoc}
import code.api.util.{APIUtil, ApiRole}
import code.api.util.ApiTag.ResourceDocTag
import code.api.util.Glossary.GlossaryItem
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.util.ScannedApiVersion
import net.liftweb.common.Full
import org.json4s._
import org.json4s.native.JsonMethods

import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.time.Duration
import java.util.Date
import java.util.concurrent.atomic.{AtomicBoolean, AtomicReference}
import scala.concurrent.Future
import scala.util.Try

/**
 * Gatey's own Resource Docs and Glossary Items, fetched from Gatey and kept here, so that OBP-API serves them with its
 * own: as the version GATEYv1 under /obp/v7.0.0/resource-docs, in v7.0.0 api/versions and in v7.0.0 api/glossary.
 * API Explorer II, the Portal, OBP-MCP and agents then find Gatey's endpoints the same way as OBP-API's.
 *
 * Nothing here is ever acted on. The docs have no route: OBP-API does not serve, check or forward Gatey's endpoints,
 * which are called at `served_at`, the address Gatey gives for itself. Only what is inside Gatey's own namespace is
 * kept: a doc whose path does not start with /gatey/v1/, or a Glossary Item whose title does not start with "Gatey",
 * is dropped, so Gatey can never replace or add to OBP-API's own docs.
 *
 * The prop `gatey_url` is where OBP-API reaches Gatey. Without it nothing about Gatey appears. The copy is fetched
 * again every few minutes. When Gatey cannot be reached, the last copy is kept; until there has been one, GATEYv1
 * is not offered at all.
 */
object GateyDocs extends MdcLoggable {

  /** The version Gatey's docs are listed under. Its URL prefix and short version make Gatey's paths: /gatey/v1/... */
  lazy val apiVersion: ScannedApiVersion = ScannedApiVersion("gatey", "GATEY", "v1")
  /** The path every Gatey endpoint starts with. */
  val PathPrefix = "/gatey/v1/"
  /** Every Gatey Glossary Item's title starts with this. */
  val TitlePrefix = "Gatey"

  private val RefreshAfterMillis: Long = 5 * 60 * 1000
  private val TimeoutSeconds: Long = 5
  private val MaxBytes: Int = 1024 * 1024
  private val MaxEntries: Int = 200
  private val Verbs = Set("GET", "POST", "PUT", "PATCH", "DELETE")
  private val FunctionName = "^[A-Za-z][A-Za-z0-9_]{0,99}$".r

  /** One good copy of what Gatey published. */
  case class Snapshot(servedAt: String, resourceDocs: List[ResourceDoc], glossaryItems: List[GlossaryItem], fetchedAt: Date)

  private val snapshot = new AtomicReference[Option[Snapshot]](None)
  private val refreshing = new AtomicBoolean(false)

  /** Where OBP-API reaches Gatey, from the prop gatey_url; None means Gatey is not used here. */
  def gateyUrl: Option[String] =
    APIUtil.getPropsValue("gatey_url") match {
      case Full(url) if url.trim.nonEmpty => Some(url.trim.stripSuffix("/"))
      case _ => None
    }

  /** Whether a requested version string names Gatey's docs. */
  def isGateyVersion(requested: String): Boolean = requested == apiVersion.fullyQualifiedVersion

  /**
   * The current copy, if there is one. The first call fetches it and waits (a few seconds at most); later calls answer
   * at once and, when the copy is older than a few minutes, fetch a new one in the background.
   */
  def current: Option[Snapshot] =
    if (gateyUrl.isEmpty) None
    else snapshot.get() match {
      case None =>
        refreshNow()
        snapshot.get()
      case Some(existing) =>
        if (System.currentTimeMillis() - existing.fetchedAt.getTime > RefreshAfterMillis) refreshInBackground()
        Some(existing)
    }

  private def refreshInBackground(): Unit =
    if (refreshing.compareAndSet(false, true)) {
      Future(refreshOnce())(scala.concurrent.ExecutionContext.global)
      ()
    }

  private def refreshNow(): Unit =
    if (refreshing.compareAndSet(false, true)) refreshOnce()

  private def refreshOnce(): Unit =
    try {
      gateyUrl.foreach { baseUrl =>
        val fetched = for {
          docsJson <- fetch(s"$baseUrl${PathPrefix}resource-docs")
          glossaryJson <- fetch(s"$baseUrl${PathPrefix}glossary")
          parsed <- parse(docsJson, glossaryJson)
        } yield parsed
        fetched match {
          case Right(fresh) => snapshot.set(Some(fresh))
          case Left(problem) => logger.warn(s"GateyDocs: kept the last copy of Gatey's docs. $problem")
        }
      }
    } catch {
      case e: Throwable => logger.warn(s"GateyDocs: kept the last copy of Gatey's docs. ${e.getMessage}")
    } finally {
      refreshing.set(false)
    }

  private lazy val httpClient: HttpClient =
    HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(TimeoutSeconds)).followRedirects(HttpClient.Redirect.NEVER).build()

  private def fetch(url: String): Either[String, String] =
    Try {
      val request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(TimeoutSeconds)).GET().build()
      httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray())
    }.toEither.left.map(e => s"$url could not be reached: ${e.getMessage}").flatMap { response =>
      if (response.statusCode() != 200) Left(s"$url answered HTTP ${response.statusCode()}.")
      else if (response.body().length > MaxBytes) Left(s"$url answered more than $MaxBytes bytes.")
      else Right(new String(response.body(), java.nio.charset.StandardCharsets.UTF_8))
    }

  private def text(value: JValue): Option[String] = value match {
    case JString(s) => Some(s)
    case _ => None
  }

  /** Gatey's two answers, checked and turned into OBP's own Resource Docs and Glossary Items. */
  def parse(docsJson: String, glossaryJson: String): Either[String, Snapshot] =
    for {
      docsValue <- Try(JsonMethods.parse(docsJson)).toEither.left.map(_ => "The resource docs are not JSON.")
      glossaryValue <- Try(JsonMethods.parse(glossaryJson)).toEither.left.map(_ => "The Glossary is not JSON.")
      servedAt <- text(docsValue \ "served_at").map(_.trim.stripSuffix("/"))
        .filter(url => url.startsWith("https://") || url.startsWith("http://"))
        .toRight("served_at is missing or is not an http or https address.")
    } yield {
      val docs = (docsValue \ "resource_docs").children.take(MaxEntries).flatMap(toResourceDoc(_, servedAt))
      val items = (glossaryValue \ "glossary_items").children.take(MaxEntries).flatMap(toGlossaryItem)
      Snapshot(servedAt, docs.groupBy(_.partialFunctionName).values.map(_.head).toList.sortBy(_.requestUrl), items, new Date())
    }

  /** One of Gatey's docs as an OBP Resource Doc with no route, or None when it is outside Gatey's namespace or malformed. */
  private def toResourceDoc(value: JValue, servedAt: String): Option[ResourceDoc] =
    for {
      functionName <- text(value \ "implemented_by" \ "function").filter(name => FunctionName.pattern.matcher(name).matches())
      verb <- text(value \ "request_verb").map(_.toUpperCase).filter(Verbs.contains)
      path <- text(value \ "request_url").filter(url => url.startsWith(PathPrefix) && !url.contains("..") && url.length <= 300)
      summary <- text(value \ "summary").map(_.trim).filter(s => s.nonEmpty && s.length <= 200)
    } yield {
      val description = text(value \ "description_markdown").orElse(text(value \ "description")).getOrElse("").take(20000)
      val errors = (value \ "error_response_bodies").children.flatMap(text).map(_.take(500)).take(50)
      val tags = ResourceDocTag("Gatey") :: (value \ "tags").children.flatMap(text).map(_.trim).filter(t => t.nonEmpty && t != "Gatey").take(10).map(ResourceDocTag(_))
      // Role names are shown only when OBP knows them; nothing here enforces them.
      val roles = (value \ "roles").children.flatMap(role => text(role \ "role").orElse(text(role)))
        .flatMap(name => Try(ApiRole.valueOf(name)).toOption)
      val requestBody = value \ "example_request_body" match {
        case body: JObject => body
        case _ => EmptyBody
      }
      val responseBody = value \ "success_response_body" match {
        case body: JObject => body
        case _ => EmptyBody
      }
      val doc = ResourceDoc(apiVersion, functionName, verb, path, summary, description, requestBody, responseBody, errors,
        tags, if (roles.isEmpty) None else Some(roles), specifiedUrl = Some(path))
      // ResourceDoc adds OBP-API's own authentication text and errors to a doc. Gatey's endpoints answer with Gatey's
      // own, so its doc is shown as Gatey wrote it.
      doc.description = description
      doc.errorResponseBodies = errors
      doc
    }

  /** One of Gatey's Glossary Items, or None when its title is outside Gatey's namespace. */
  private def toGlossaryItem(value: JValue): Option[GlossaryItem] =
    for {
      title <- text(value \ "title").map(_.trim).filter(t => t.startsWith(TitlePrefix) && t.length <= 200)
      markdown <- text(value \ "description" \ "markdown").orElse(text(value \ "description")).map(_.take(20000))
    } yield GlossaryItem(title, markdown)

  /** For tests: forget the copy. */
  private[gatey] def clear(): Unit = snapshot.set(None)
  /** For tests: use this copy. */
  def useForTests(copy: Option[Snapshot]): Unit = snapshot.set(copy)
}

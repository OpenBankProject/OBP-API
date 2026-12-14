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

import code.api.util.APIUtil.ResourceDoc
import code.api.util.http4s.Http4sResourceDocAggregation
import code.api.v1_4_0.JSONFactory1_4_0
import code.endpointTag.EndpointTag
import net.liftweb.db.{DB, DBLogEntry}
import org.scalatest.Tag

import java.util.UUID
import java.util.concurrent.atomic.{AtomicBoolean, AtomicInteger}

/**
 * This suite checks the endpoint tags that operators add to ResourceDocs: a listing shows them
 * ahead of the tags in the code, and reads them all with one query however many docs it holds.
 */
class ResourceDocsEndpointTagsTest extends ResourceDocsV140ServerSetup {

  object EndpointTags extends Tag("ResourceDocsEndpointTags")

  /** Counts the queries on the endpoint tag table that `body` makes on this thread. */
  private def endpointTagQueriesIn(body: => Any): Int = {
    EndpointTagQueryCounter.install()
    EndpointTagQueryCounter.count.set(0)
    EndpointTagQueryCounter.enabled.set(true)
    try body finally EndpointTagQueryCounter.enabled.set(false)
    EndpointTagQueryCounter.count.get()
  }

  /** Docs with operation ids no other suite uses, because each doc's JSON is cached by operation id. */
  private def freshDocs(howMany: Int): List[ResourceDoc] = {
    val template = Http4sResourceDocAggregation.v300.head
    (1 to howMany).toList.map(_ => template.copy(partialFunctionName = s"tagTest${UUID.randomUUID().toString.replace("-", "")}"))
  }

  private def addTag(doc: ResourceDoc, tagName: String, bankId: String = null): Unit =
    EndpointTag.create.OperationId(doc.operationId).TagName(tagName).BankId(bankId).saveMe()

  feature("Endpoint tags in a resource docs listing") {

    scenario("each doc shows its own tags first, sorted by name, then the tags in the code", EndpointTags) {
      val docs@List(first, second, third) = freshDocs(3)
      addTag(first, "Zebra")
      addTag(first, "Apple", bankId = "a-bank")
      addTag(second, "Mango")

      val listed = JSONFactory1_4_0.createResourceDocsJson(docs, isVersion4OrHigher = true, None).resource_docs
      val codeTags = first.tags.map(_.tag)
      listed.map(_.operation_id) should equal(docs.map(_.operationId))
      listed(0).tags should equal(List("Apple", "Zebra") ++ codeTags)
      listed(1).tags should equal(List("Mango") ++ codeTags)
      listed(2).tags should equal(codeTags)
      withClue("a doc rendered on its own must show the same tags: ") {
        val doc = freshDocs(1).head
        addTag(doc, "Single")
        JSONFactory1_4_0.createLocalisedResourceDocJson(doc, true, None, includeTechnology = false, "", "", "")
          .tags should equal("Single" :: codeTags)
      }
    }

    scenario("a listing reads the endpoint tags with one query, however many docs it holds", EndpointTags) {
      val docs = freshDocs(25)
      endpointTagQueriesIn(JSONFactory1_4_0.createResourceDocsJson(docs, isVersion4OrHigher = true, None)) should equal(1)
      endpointTagQueriesIn(JSONFactory1_4_0.createResourceDocsJson(docs, isVersion4OrHigher = false, None)) should equal(1)
    }
  }
}

/** DB log functions cannot be removed again, so this one is added once and only counts while enabled. */
private object EndpointTagQueryCounter {
  val enabled = new AtomicBoolean(false)
  val count = new AtomicInteger(0)
  private val installed = new AtomicBoolean(false)

  def install(): Unit = if (installed.compareAndSet(false, true)) DB.addLogFunc { case (log, _) =>
    if (enabled.get()) log.statementEntries.foreach { case DBLogEntry(statement, _) =>
      if (statement.toLowerCase.contains("from endpointtag")) count.incrementAndGet()
    }
  }
}

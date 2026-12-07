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

import code.api.util.http4s.Http4sResourceDocAggregation
import com.openbankproject.commons.util.ApiVersionStatus
import org.scalatest.Tag

import java.io.File
import java.lang.management.ManagementFactory
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.time.{Instant, ZoneOffset}
import scala.util.Try
import scala.util.matching.Regex

/**
 * Snapshot tests for the API contract of every STABLE API version.
 *
 * For each version, this suite asks the running server for the version's resource docs in the
 * obp, swagger and openapi formats, and compares each response with a snapshot file committed
 * under `obp-api/src/test/resources/api-contract/`. The comparison is byte for byte, after two
 * changes to the response, made by [[ApiContractSnapshot.normalise]]:
 *
 *  - values that come from the clock, such as the time of the response, are masked
 *    ([[ApiContractSnapshot.maskVolatileValues]]);
 *  - the members of each `properties` object of a JSON schema are put in order of their names
 *    ([[ApiContractSnapshot.sortSchemaProperties]]).
 *
 * The obp format holds an example request and response body for every endpoint, made by the same
 * JSON code that writes real responses. So these snapshots also show whether a change to the JSON
 * library changes what an endpoint returns, not only what its documentation says.
 *
 * Nothing else is sorted. The order of endpoints, of the fields of example bodies and of array
 * items is kept as the server sends it, because a client can see that order.
 *
 * A version is checked if its status is STABLE, or if it already has a snapshot directory. The
 * second rule keeps a version protected after it stops being STABLE.
 *
 * When a change to the contract is intended, run this suite with the environment variable
 * UPDATE_API_CONTRACT_SNAPSHOTS=true. It then writes new snapshots in place of failing, and the
 * change shows up in the git diff for review. See `api-contract/README.md` for the full command.
 */
class ApiContractSnapshotTest extends ResourceDocsV140ServerSetup {

  object ApiContractSnapshotTag extends Tag("ApiContractSnapshot")

  private val docFormats = List("obp", "swagger", "openapi")

  // Lazy, so that the API objects are only loaded once the test server has started.
  private lazy val stableVersions: List[String] =
    Http4sResourceDocAggregation.allVersions
      .filter(_.versionStatus == ApiVersionStatus.STABLE.toString)
      .map(_.version.toString)

  private lazy val snapshotRoot: File = ApiContractSnapshot.sourceDirectory("api-contract")

  private lazy val versionsWithSnapshots: List[String] =
    Option(snapshotRoot.listFiles()).toList.flatten.filter(_.isDirectory).map(_.getName)

  private lazy val versionsToCheck: List[String] = (stableVersions ++ versionsWithSnapshots).distinct.sorted

  private def fetch(version: String, format: String): (Int, String) = {
    // content=static leaves out the docs of Dynamic Entities and Dynamic Endpoints. Those come
    // from the database, not from the code, so they are not part of a version's contract.
    val request = (baseRequest / "obp" / version / "resource-docs" / version / format).GET <<? List("content" -> "static")
    val (code, body, _) = request.executeRaw()
    (code, body)
  }

  feature("The API contract of each STABLE version does not change") {

    scenario("there is at least one STABLE version to check", ApiContractSnapshotTag) {
      stableVersions should not be empty
    }

    for (format <- docFormats) {
      scenario(s"the $format resource docs of each checked version match their snapshots", ApiContractSnapshotTag) {
        val failures = versionsToCheck.flatMap { version =>
          When(s"GET /obp/$version/resource-docs/$version/$format?content=static is requested")
          val (code, body) = fetch(version, format)
          if (code != 200) Some(s"GET /obp/$version/resource-docs/$version/$format answered $code, not 200: ${body.take(500)}")
          else {
            val snapshotFile = new File(new File(snapshotRoot, version), s"$format.json")
            ApiContractSnapshot.check(snapshotFile, ApiContractSnapshot.normalise(body), s"$version/$format.json")
          }
        }
        Then("every response matches its committed snapshot")
        if (failures.nonEmpty) fail(failures.mkString("\n\n"))
      }
    }
  }

  feature("The snapshot layout can be turned back into the exact response") {

    scenario("a compact JSON body survives the layout unchanged", ApiContractSnapshotTag) {
      val samples = List(
        """{"a":1,"b":[1,2,{"c":"x, y {z} [w]"}],"d":{},"e":[],"f":"quote \" and backslash \\"}""",
        """[{"k":"v"},{"k":"w"}]""",
        """{"empty":"","nested":{"deeper":{"deepest":[[],[1]]}}}"""
      )
      samples.foreach { sample =>
        ApiContractSnapshot.fromLayout(ApiContractSnapshot.toLayout(sample)) should equal(sample)
      }
    }

    scenario("only the times made during this run are masked", ApiContractSnapshotTag) {
      val started = Instant.parse("2026-12-07T08:50:00Z")
      val now = Instant.parse("2026-12-07T08:55:00Z")
      val body = """{"a":"2026-12-07T08:50:11Z","b":"2025-12-07T08:50:07.605Z","c":"2017-09-19T00:00:00Z",""" +
        """"d":"2026-12-07T09:00:00Z","response_date":"2026-12-07T08:54:00Z"}"""
      ApiContractSnapshot.maskVolatileValues(body, started, now) should equal(
        """{"a":"<NOW>","b":"<ONE_YEAR_AGO>","c":"2017-09-19T00:00:00Z",""" +
          """"d":"2026-12-07T09:00:00Z","response_date":"<RESPONSE_DATE>"}""")
    }

    scenario("only the members of a properties object are sorted, and no other byte changes", ApiContractSnapshotTag) {
      val body = """{"b":1,"properties":{"z":{"properties":{"y":[],"x":"s,\"}"}},"a":{"c":2,"b":3}},"a":[{"d":1,"c":2}]}"""
      ApiContractSnapshot.sortSchemaProperties(body) should equal(
        """{"b":1,"properties":{"a":{"c":2,"b":3},"z":{"properties":{"x":"s,\"}","y":[]}}},"a":[{"d":1,"c":2}]}""")
    }

    scenario("a body that cannot be laid out safely is refused", ApiContractSnapshotTag) {
      an[IllegalArgumentException] should be thrownBy ApiContractSnapshot.toLayout("{\"a\":1,\n\"b\":2}")
    }
  }
}

/**
 * Reading, writing and comparing API contract snapshots.
 *
 * A snapshot file holds one response body, laid out over many lines so that a change to one value
 * shows up as a change to one line in a git diff. The layout only adds a line break, followed by
 * spaces for indentation, after `{`, `[` and `,`, and before `}` and `]`, and only outside strings.
 * A compact JSON body has no line breaks of its own, so removing each line break and the spaces
 * after it gives back the exact body. [[toLayout]] checks this before it returns.
 */
object ApiContractSnapshot {

  /** Set to true to write new snapshots instead of comparing with the committed ones. */
  val updateEnvironmentVariable = "UPDATE_API_CONTRACT_SNAPSHOTS"

  private def updateRequested: Boolean =
    sys.env.get(updateEnvironmentVariable).exists(_.equalsIgnoreCase("true"))

  /** What is compared with a snapshot: the response body after the changes described below. */
  def normalise(body: String): String = sortSchemaProperties(maskVolatileValues(body))

  /**
   * Puts the members of every JSON object named `properties` in order of their names, and leaves
   * every other byte as it is. In these documents such an object lists the fields of a JSON schema.
   * The order of the members of a JSON object has no meaning, and the server finds these fields by
   * reflection, in an order that can change from one run to the next. Each member keeps its exact
   * text, and nothing outside these objects moves. The body must be compact JSON.
   */
  def sortSchemaProperties(body: String): String = {
    var i = 0
    def refuse(): Nothing = throw new IllegalArgumentException(s"Not compact JSON at character $i")
    def charAt(index: Int): Char = if (index < body.length) body.charAt(index) else refuse()
    def expect(c: Char): Unit = if (charAt(i) == c) i += 1 else refuse()
    def string(): String = {
      val start = i
      expect('"')
      while (charAt(i) != '"') i += (if (body.charAt(i) == '\\') 2 else 1)
      i += 1
      body.substring(start, i)
    }
    // Reads one value from position i and returns its text, with the properties objects in it sorted.
    def value(isProperties: Boolean): String = charAt(i) match {
      case '{' =>
        i += 1
        val members = scala.collection.mutable.ArrayBuffer[(String, String)]()
        if (charAt(i) != '}') {
          var more = true
          while (more) {
            val key = string()
            expect(':')
            members += key -> value(key == "\"properties\"")
            if (charAt(i) == ',') i += 1 else more = false
          }
        }
        expect('}')
        val ordered = if (isProperties) members.sortBy(_._1) else members
        ordered.map { case (key, text) => s"$key:$text" }.mkString("{", ",", "}")
      case '[' =>
        i += 1
        val items = scala.collection.mutable.ArrayBuffer[String]()
        if (charAt(i) != ']') {
          var more = true
          while (more) {
            items += value(isProperties = false)
            if (charAt(i) == ',') i += 1 else more = false
          }
        }
        expect(']')
        items.mkString("[", ",", "]")
      case '"' => string()
      case _ =>
        val start = i
        while (i < body.length && ",}]".indexOf(body.charAt(i)) < 0) i += 1
        val literal = body.substring(start, i)
        if (literal.isEmpty || literal.exists(Character.isWhitespace)) refuse()
        literal
    }
    val result = value(isProperties = false)
    if (i != body.length) refuse()
    result
  }

  /**
   * The values that depend on the clock, and what each is replaced with:
   *
   *  - `response_date` in the obp format is the time of the response: `<RESPONSE_DATE>`.
   *  - "Generated on: ..." in the description of the openapi format is the time the document was
   *    made: `<GENERATED_ON>`.
   *  - Some example values and descriptions are made from the clock, such as
   *    `"valid_from":"2026-12-07T08:50:11Z"` or the example value of `to_date`. An ISO 8601 time
   *    that falls between the start of this JVM and now becomes `<NOW>`, and one that is exactly a
   *    year earlier becomes `<ONE_YEAR_AGO>`. A fixed example time can never fall in that window,
   *    so a change to one is still caught.
   */
  def maskVolatileValues(body: String, jvmStarted: Instant = jvmStartTime, now: Instant = Instant.now()): String = {
    def withinThisRun(t: Instant) = !t.isBefore(jvmStarted.minusSeconds(1)) && !t.isAfter(now)
    val masked = isoTimestamp.replaceAllIn(body, m => Regex.quoteReplacement(
      Try(Instant.parse(m.matched)).toOption match {
        case Some(t) if withinThisRun(t) => "<NOW>"
        case Some(t) if withinThisRun(t.atZone(ZoneOffset.UTC).plusYears(1).toInstant) => "<ONE_YEAR_AGO>"
        case _ => m.matched
      }))
    masked
      .replaceAll("\"response_date\":\"[^\"]*\"", "\"response_date\":\"<RESPONSE_DATE>\"")
      .replaceAll("Generated on: [0-9T:.\\-]+", "Generated on: <GENERATED_ON>")
  }

  private val isoTimestamp = """\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,9})?Z""".r

  private def jvmStartTime: Instant = Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean.getStartTime)

  /**
   * A directory under `src/test/resources`, as it is in the source tree, not as a copy on the
   * classpath, so that snapshots can be written back to it. The tests may run with either the
   * repository root or the obp-api module as the working directory.
   */
  def sourceDirectory(name: String): File =
    List(new File(s"src/test/resources/$name"), new File(s"obp-api/src/test/resources/$name"))
      .find(_.isDirectory)
      .getOrElse(new File(s"src/test/resources/$name"))

  /** Where the response is written when it differs from its snapshot, so it can be compared with a diff tool. */
  private def actualFileFor(relativeName: String): File =
    new File(if (new File("obp-api").isDirectory) "obp-api/target/api-contract-actual" else "target/api-contract-actual", relativeName)

  /**
   * Compares `actual` with the snapshot. Returns None when they are the same, or when an update was
   * requested and the snapshot has been written. Otherwise returns a message that says where the
   * first difference is.
   */
  def check(snapshotFile: File, actual: String, relativeName: String): Option[String] = {
    val laidOut = toLayout(actual)
    if (updateRequested) {
      write(snapshotFile, laidOut)
      None
    } else if (!snapshotFile.isFile) {
      Some(s"There is no snapshot for $relativeName at ${snapshotFile.getPath}. " +
        s"To create it, run this suite with $updateEnvironmentVariable=true and commit the new file.")
    } else {
      val expectedLayout = new String(Files.readAllBytes(snapshotFile.toPath), StandardCharsets.UTF_8)
      if (fromLayout(expectedLayout) == actual) {
        // A file left by an earlier failure would no longer describe this response.
        Files.deleteIfExists(actualFileFor(relativeName).toPath)
        None
      } else {
        val actualFile = actualFileFor(relativeName)
        write(actualFile, laidOut)
        Some(describeDifference(expectedLayout, laidOut, relativeName, snapshotFile, actualFile))
      }
    }
  }

  private def write(file: File, content: String): Unit = {
    file.getParentFile.mkdirs()
    Files.write(file.toPath, content.getBytes(StandardCharsets.UTF_8))
  }

  private def describeDifference(expected: String, actual: String, relativeName: String, snapshotFile: File, actualFile: File): String = {
    val expectedLines = expected.split("\n", -1).map(_.stripSuffix("\r"))
    val actualLines = actual.split("\n", -1)
    val first = expectedLines.indices.find(i => i >= actualLines.length || expectedLines(i) != actualLines(i))
      .getOrElse(expectedLines.length)
    val context = 3
    def excerpt(lines: Array[String]): String =
      lines.indices.slice(math.max(0, first - context), first + context + 1)
        .map(i => f"${i + 1}%8d${if (i == first) " >" else "  "} ${lines(i)}").mkString("\n")
    s"""The response for $relativeName is not the same as its snapshot.
       |First difference at line ${first + 1}, inside: ${pathAt(expectedLines, first)}
       |Snapshot:
       |${excerpt(expectedLines)}
       |Response:
       |${excerpt(actualLines)}
       |The whole response has been written to ${actualFile.getPath}. To see every difference, run:
       |  diff -u ${snapshotFile.getPath} ${actualFile.getPath}
       |If the change is intended, run this suite with $updateEnvironmentVariable=true and commit the new snapshot.""".stripMargin
  }

  /**
   * The lines that open the objects and arrays around line `index`, from the outside in, for
   * example `"paths":{ > "/obp/v5.1.0/banks":{ > "get":{`. For an item of an array, the item's
   * first line is shown, which in resource docs is usually its operation id.
   */
  private def pathAt(lines: Array[String], index: Int): String = {
    def indentOf(line: String) = line.takeWhile(_ == ' ').length
    if (index >= lines.length) "the end of the file"
    else {
      var depth = indentOf(lines(index))
      var i = index - 1
      var path = List.empty[String]
      while (i >= 0 && depth > 0) {
        if (indentOf(lines(i)) < depth) {
          depth = indentOf(lines(i))
          val opening = lines(i).trim
          val label =
            if ((opening == "{" || opening == "[") && i + 1 < lines.length && i + 1 != index) s"$opening ${lines(i + 1).trim}"
            else opening
          path = label :: path
        }
        i -= 1
      }
      if (path.isEmpty) "the top level" else path.mkString(" > ")
    }
  }

  private val indentUnit = "  "

  /** Lays out a compact JSON body over many lines. See the object's description. */
  def toLayout(body: String): String = {
    require(!body.exists(c => c == '\n' || c == '\r'),
      "The body contains a line break, so the snapshot layout could not be turned back into it.")
    val out = new StringBuilder(body.length + body.length / 4)
    var depth = 0
    var inString = false
    var escaped = false
    var i = 0
    def next: Option[Char] = if (i + 1 < body.length) Some(body.charAt(i + 1)) else None
    def startsWithSpace(c: Option[Char]) = c.exists(ch => ch == ' ' || ch == '\t')
    def newLine(): Unit = { out.append('\n'); out.append(indentUnit * depth) }
    while (i < body.length) {
      val c = body.charAt(i)
      if (inString) {
        out.append(c)
        if (escaped) escaped = false
        else if (c == '\\') escaped = true
        else if (c == '"') inString = false
      } else c match {
        case '"' =>
          inString = true
          out.append(c)
        case '{' | '[' =>
          out.append(c)
          val closing = if (c == '{') '}' else ']'
          if (next.contains(closing)) { out.append(closing); i += 1 }
          else { depth += 1; if (!startsWithSpace(next)) newLine() }
        case '}' | ']' =>
          depth -= 1
          newLine()
          out.append(c)
        case ',' =>
          out.append(c)
          if (!startsWithSpace(next)) newLine()
        case other =>
          out.append(other)
      }
      i += 1
    }
    out.append('\n')
    val laidOut = out.toString
    require(fromLayout(laidOut) == body,
      "The snapshot layout of this body could not be turned back into the same body.")
    laidOut
  }

  /** Turns a snapshot file back into the exact response body. */
  def fromLayout(laidOut: String): String =
    laidOut.split("\n", -1).iterator.zipWithIndex.map { case (line, index) =>
      val withoutReturn = line.stripSuffix("\r")
      if (index == 0) withoutReturn else withoutReturn.dropWhile(_ == ' ')
    }.mkString
}

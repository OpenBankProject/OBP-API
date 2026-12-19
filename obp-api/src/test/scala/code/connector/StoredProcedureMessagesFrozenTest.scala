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

package code.connector

import code.bankconnectors.storedprocedure.StoredProcedureConnector_vDec2019
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import java.net.URI
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, Paths}
import scala.jdk.CollectionConverters._

/**
 * The messages only the stored procedure connector sends. RestConnector_vMar2019_FrozenTest covers the others,
 * which both connectors share.
 *
 * A bank writes its procedures against these names and types, so a change here is a change for every bank that
 * runs the connector. If it is meant, run StoredProcedureMessagesFrozenUtil and commit the new text file.
 */
class StoredProcedureMessagesFrozenTest extends AnyFlatSpec with Matchers {

  "The messages of the stored procedure connector" should "keep their fields and types" in {
    val frozen = Files.readAllLines(StoredProcedureMessagesFrozenUtil.path, UTF_8).asScala.toList
      .map(StoredProcedureMessagesFrozenUtil.normalizeLine)
    val current = StoredProcedureMessagesFrozenUtil.lines
    withClue("no longer in the messages: ") { frozen.diff(current) shouldBe empty }
    withClue("new in the messages: ") { current.diff(frozen) shouldBe empty }
  }
}

object StoredProcedureMessagesFrozenUtil {

  val path: Path = Paths.get(new URI(RestConnector_vMar2019_FrozenUtil.basePath)
    .resolve("src/test/scala/code/connector/StoredProcedureConnector_vDec2019_frozen_messages.txt"))

  /** One line for each field: the class, the field and its type. */
  def lines: List[String] = {
    // the Connector methods with parameters that the stored procedure connector implements itself
    val procedureMethods = classOf[StoredProcedureConnector_vDec2019].getDeclaredMethods.toList
      .filterNot(_.getName.contains("$"))
      .filter(m => m.getParameterCount > 0 && RestConnector_vMar2019_FrozenUtil.connectorAbstractMethodNames.contains(m.getName))
      .map(_.getName)
    val own = procedureMethods.distinct.diff(RestConnector_vMar2019_FrozenUtil.connectorMethodNames)
    (for {
      (className, fields) <- RestConnector_vMar2019_FrozenUtil.fieldsOfMessages(own).toList
      (field, fieldType) <- fields
    } yield normalizeLine(s"$className\t$field\t$fieldType")).sorted
  }

  /** Spells the type of a line the same way whether it was read from TASTy or written by scala-reflect. */
  def normalizeLine(line: String): String = line.split("\t", 3) match {
    case Array(className, field, fieldType) => s"$className\t$field\t${code.util.FrozenTypeNames.normalize(fieldType)}"
    case _ => line
  }

  def main(args: Array[String]): Unit = Files.write(path, lines.asJava, UTF_8)
}

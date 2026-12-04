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

package code.api.util

import code.util.Helper.MdcLoggable

object BerlinGroupSignatureHeaderParser extends MdcLoggable {

  /**
   * A keyId: the certificate's serial number and the distinguished name of the CA that issued it.
   * `cn` and `o` are the CA name's CN and O attributes, when it has them.
   */
  case class ParsedKeyId(sn: String, ca: String, cn: Option[String], o: Option[String])

  case class ParsedSignature(keyId: ParsedKeyId, algorithm: String, headers: List[String], signature: String)

  def parseQuotedValue(value: String): String =
    value.stripPrefix("\"").stripSuffix("\"").trim

  private def fieldName(part: String): String = part.takeWhile(_ != '=').trim.toUpperCase
  private def fieldValue(part: String): String = part.dropWhile(_ != '=').drop(1).trim

  /**
   * Parses keyId, which NextGenPSD2 (IG 1.3.12, 12.2) defines as "SN=<serial number>,CA=<distinguished name
   * of the CA>". The CA's name is a whole distinguished name with commas of its own, so everything from
   * CA= onwards belongs to it, except the SN field when a TPP puts SN after CA.
   */
  def parseKeyIdField(value: String): Either[String, ParsedKeyId] = {
    val parts = value.split(",").map(_.trim).filter(_.nonEmpty).toList
    val snIndex = parts.indexWhere(fieldName(_) == "SN")
    val caIndex = parts.indexWhere(fieldName(_) == "CA")
    val format = "keyId must be SN=<serial number>,CA=<distinguished name of the CA>"
    if (snIndex < 0 || caIndex < 0) {
      Left(s"Missing mandatory 'SN' or 'CA' field: $format")
    } else if (parts.indices.exists(i => i < caIndex && i != snIndex)) {
      Left(s"Unexpected field before 'CA': $format")
    } else {
      val sn = fieldValue(parts(snIndex))
      val caParts = parts.zipWithIndex.collect { case (part, i) if i > caIndex && i != snIndex => part }
      val caName = (fieldValue(parts(caIndex)) :: caParts).filter(_.nonEmpty).mkString(",")
      def attribute(name: String): Option[String] =
        caName.split(",").map(_.trim).find(fieldName(_) == name).map(fieldValue).filter(_.nonEmpty)
      if (sn.isEmpty || fieldValue(parts(caIndex)).isEmpty) Left(s"Empty 'SN' or 'CA' field: $format")
      else Right(ParsedKeyId(sn, caName, attribute("CN"), attribute("O")))
    }
  }

  def parseSignatureHeader(header: String): Either[String, ParsedSignature] = {
    val fields = header.split(",(?=\\s*(keyId|headers|algorithm|signature)=)").map(_.trim)

    val kvMap = fields.flatMap { field =>
      field.split("=", 2) match {
        case Array(k, v) => Some(k.trim -> parseQuotedValue(v.trim))
        case _ => None
      }
    }.toMap

    for {
      keyIdStr <- kvMap.get("keyId").toRight("Missing 'keyId' field")
      keyId <- parseKeyIdField(keyIdStr)
      headers <- kvMap.get("headers").map(_.split("\\s+").toList).toRight("Missing 'headers' field")
      sig <- kvMap.get("signature").toRight("Missing 'signature' field")
      algorithm <- kvMap.get("algorithm").toRight("Missing 'algorithm' field")
    } yield ParsedSignature(keyId, algorithm, headers, sig)
  }

  /**
   * Detect and match incoming SN as decimal or hex against certificate serial number.
   */
  def doesSerialNumberMatch(incomingSn: String, certSerial: java.math.BigInteger): Boolean = {
    try {
      val incomingAsDecimal = new java.math.BigInteger(incomingSn, 10)
      if (incomingAsDecimal == certSerial) {
        logger.debug(s"SN matched in decimal")
        return true
      }
    } catch {
      case _: NumberFormatException =>
        logger.debug(s"Incoming SN is not valid decimal: $incomingSn")
    }

    try {
      val incomingAsHex = new java.math.BigInteger(incomingSn, 16)
      if (incomingAsHex == certSerial) {
        logger.debug(s"SN matched in hex")
        return true
      }
    } catch {
      case _: NumberFormatException =>
        logger.debug(s"Incoming SN is not valid hex: $incomingSn")
    }

    false
  }

  // Example usage
  def main(args: Array[String]): Unit = {
    val testHeaders = List(
      """keyId="CA=CN=MAIB Prisacaru Sergiu (Test), SN=43A, O=MAIB", headers="digest date x-request-id", signature="abc123+=="""",
      """keyId="CA=SomeCAValue, CN=SomeCNValue, SN=43A, O=MAIB", headers="digest date x-request-id", signature="def456+=="""",
      """keyId="CA=MissingCN, SN=43A, O=MAIB", headers="digest date x-request-id", signature="should_fail""""
    )

    testHeaders.foreach { header =>
      println(s"\nParsing header:\n$header")
      parseSignatureHeader(header) match {
        case Right(parsed) =>
          println("Parsed Signature Header:")
          println(s"  SN: ${parsed.keyId.sn}")
          println(s"  CA: ${parsed.keyId.ca}")
          println(s"  CN: ${parsed.keyId.cn}")
          println(s"  O: ${parsed.keyId.o}")
          println(s"  Headers: ${parsed.headers.mkString(", ")}")
          println(s"  Signature: ${parsed.signature}")
        case Left(error) =>
          println(s"Error: $error")
      }
    }
  }
}

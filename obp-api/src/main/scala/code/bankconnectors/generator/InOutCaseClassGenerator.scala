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

package code.bankconnectors.generator

import code.bankconnectors.generator.ConnectorBuilderUtil._

object InOutCaseClassGenerator extends App {

  //We will copy the output to the `obp-commons/src/main/scala/com/openbankproject/commons/dto/JsonsTransfer.scala`
  //We need to check if the outbound/inbound is existing or not.
  val allExistingClasses = getClassesFromPackage("com.openbankproject.commons.dto")
  
  val code = connectorDeclsMethodsReturnOBPRequiredType
    .filterNot(it => allExistingClasses.toString.contains(s"${it.name.capitalize}")) //find what we have not implemented 
    .map(it => {
      val returnType = it.resultType
      val tp = extractReturnModel(returnType)
      val isCaseClass = scala.util.Try(Class.forName(tp.className, false, getClass.getClassLoader)).toOption
        .exists(com.openbankproject.commons.util.JavaReflectUtils.isCaseClass)
      var payload = typeText(returnType)
        .replaceFirst("OBPReturnType\\[Box\\[(.*)\\]\\]$", "$1")
        .replaceFirst("Future\\[Box\\[\\((.*), Option\\[CallContext\\]\\)\\]\\]$", "$1")
      if (!isCaseClass && tp.className.matches("""(code|com\.openbankproject)\..+""")) {
        val name = typeText(tp)
        println(name)
        payload = payload.replace(name, name + "Commons")
      }
      var parameters = it.parameterLists.headOption.getOrElse(Nil)
        .map { case (name, paramType) => s"$name: ${typeText(paramType)}" }.mkString("(", ", ", ")") + typeText(returnType)
      if (parameters.startsWith("(callContext: Option[CallContext])")) {
        parameters = ""
      } else {
        parameters = parameters.replaceFirst("^\\(", ", ").replaceFirst(", callContext: Option.*$", "").replace(",", ",\n")
      }
      s"""
         |case class OutBound${it.name.capitalize} (outboundAdapterCallContext: OutboundAdapterCallContext$parameters) extends TopicTrait
         |case class InBound${it.name.capitalize} (inboundAdapterCallContext: InboundAdapterCallContext, status: Status, data: $payload) extends InBoundTrait[$payload]
     """.stripMargin
    })
  println("#################################Started########################################################################")
  code.foreach(println)
  
  println("#################################Finished########################################################################")
  println("Please copy and compair the result to obp-commons/src/main/scala/com/openbankproject/commons/dto/JsonsTransfer.scala")

}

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

package code.bankconnectors.rabbitmq.Adapter

import org.json4s._
import code.api.ResourceDocs1_4_0.MessageDocsSwaggerDefinitions.successStatus
import code.api.util.APIUtil.MessageDoc
import code.api.util.CustomJsonFormats.formats
import code.api.util.APIUtil
import code.bankconnectors.generator.ConnectorBuilderUtil
import code.bankconnectors.generator.ConnectorBuilderUtil._
import code.bankconnectors.rabbitmq.RabbitMQConnector_vOct2024
import com.openbankproject.commons.model.{Status, TopicTrait}
import com.openbankproject.commons.util.Functions
import com.openbankproject.commons.util.json
import org.json4s.JsonAST.JValue
import org.json4s.{Formats, Serializer, TypeInfo}
import net.liftweb.util.StringHelpers
import org.apache.commons.io.FileUtils

import java.io.File
import java.util.{Date, TimeZone}
import scala.collection.mutable.ArrayBuffer

/**
 * create ms sql server stored procedure according messageDocs.
 */
object AdapterStubBuilder {
  /**
   * A return type written the way the checks below read it: Scala's tuple syntax, and a Future of a
   * (value, Option[CallContext]) pair written as OBPReturnType[value], which is what that alias
   * expands to. The class file keeps the generic signature, so this needs no Scala reflection.
   */
  private[Adapter] def scalaTypeString(tpe: java.lang.reflect.Type): String = tpe match {
    case p: java.lang.reflect.ParameterizedType =>
      val raw = p.getRawType.asInstanceOf[Class[_]]
      val args = p.getActualTypeArguments.toList
      def isCallContextOption(t: java.lang.reflect.Type) = t match {
        case o: java.lang.reflect.ParameterizedType =>
          o.getRawType == classOf[Option[_]] && o.getActualTypeArguments.headOption.exists(_ == classOf[code.api.util.CallContext])
        case _ => false
      }
      (raw, args) match {
        case (f, (pair: java.lang.reflect.ParameterizedType) :: Nil)
          if f == classOf[scala.concurrent.Future[_]] && pair.getRawType == classOf[(_, _)] &&
            isCallContextOption(pair.getActualTypeArguments()(1)) =>
          s"OBPReturnType[${scalaTypeString(pair.getActualTypeArguments()(0))}]"
        case (t, _) if t.getName.startsWith("scala.Tuple") => args.map(scalaTypeString).mkString("(", ", ", ")")
        case _ => args.map(scalaTypeString).mkString(raw.getName + "[", ", ", "]")
      }
    case c: Class[_] => c.getName
    case other => other.getTypeName
  }

  commonMethodNames// do not delete this line, it is to modify "MappedWebUiPropsProvider", to avoid access DB cause dataSource not found exception
  object StatusSerializer extends Serializer[Status] {

    override def deserialize(implicit format: Formats): PartialFunction[(TypeInfo, JValue), Status] = Functions.doNothing

    override def serialize(implicit format: Formats): PartialFunction[Any, JValue] = {
      case x: Status => json.Extraction.decompose(successStatus)(formats)
    }
  }

  def main(args: Array[String]): Unit = {
    // Boot.scala set default TimeZone, So here need also fix the TimeZone to make example Date is a fix value,
    // not affect by local TimeZone.
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    val messageDocs: ArrayBuffer[MessageDoc] = RabbitMQConnector_vOct2024.messageDocs

    val codeList = messageDocs
      //these are only for debugging.
//      .filterNot(_.process.equals("obp.getCustomers"))//getBanks is the template code, already in the code.
//      .filter(_.process.equals("obp.validateAndCheckIbanNumber"))//getBanks is the template code, already in the code.
//      .take(80)
//      .slice(91,1000)
      .map(
        doc => {
          val processName = doc.process
          val outBoundExample = doc.exampleOutboundMessage
          val inBoundExample = doc.exampleInboundMessage
          buildConnectorStub(processName, outBoundExample, inBoundExample)
        })


    println("-------------------")
    codeList.foreach(println(_))
    println("===================")

    val path = new File(getClass.getResource("").toURI.toString.replaceFirst("target/.*", "").replace("file:", ""),
      "src/main/scala/code/bankconnectors/rabbitmq/Adapter/MockedRabbitMqAdapter.scala")
    val source = FileUtils.readFileToString(path, "utf-8")
    val start = "//---------------- dynamic start -------------------please don't modify this line"
    val end   = "//---------------- dynamic end ---------------------please don't modify this line"
    val placeHolderInSource = s"""(?s)$start.+$end"""
    val currentTime = APIUtil.DateWithSecondsFormat.format(new Date())
    val insertCode =
      s"""$start
         |// ---------- created on $currentTime
         |${codeList.mkString}
         |// ---------- created on $currentTime
         |$end """.stripMargin
    val newSource = source.replaceFirst(placeHolderInSource, insertCode)
    FileUtils.writeStringToFile(path, newSource, "utf-8")
    println("finished")

    sys.exit(0)  // Pass 0 for a normal termination, other codes for abnormal termination
  }

  def buildConnectorStub(processName: String, outBoundExample: scala.Product, inBoundExample: scala.Product) = {
    val allParameters: List[(String, Any)] = outBoundExample.asInstanceOf[TopicTrait].nameToValue
    
    val paginationParameters = List("limit","offset","fromDate","toDate")
    
    val parametersRemovedPagination = allParameters.filterNot(parameter => paginationParameters.contains(parameter._1))
      
    val parameters = 
      //do not need the 1st parameter "outboundAdapterCallContext" so remove it.
      if(allParameters.nonEmpty && allParameters.head._1.equals("outboundAdapterCallContext"))
        parametersRemovedPagination.drop(1)
      else
        parametersRemovedPagination
    
    val parameterString = 
      if(parameters.isEmpty) 
        "" 
      else
        parameters.map(_._1).mkString("outBound.",",outBound.",",")
          .replace(".type",".`type`") //type is the keyword in scala. so must be use `type` instead
    
    // eg: processName= obp.getAtms --> connectorMethodName = getAtms
    val connectorMethodName= processName.replace("obp.","") //eg: getBank
    val connectorMethodNameCapitalized = connectorMethodName.capitalize // eg: GetBank 

    //the connector method return types are different, eg: OBPReturnType[Box[T]], Future[Box[(T, Option[CallContext])]],,,
    // we need to prepare different code for them.
    val returnTypeString = code.bankconnectors.LocalMappedConnector.getClass
      .getMethods.find(_.getName == connectorMethodName)
      .map(method => scalaTypeString(method.getGenericReturnType)).getOrElse("")
    
    val obpMappedResponse = if (connectorMethodName == "dynamicEntityProcess") 
      s"code.bankconnectors.LocalMappedConnector.$connectorMethodName(${parameterString}None,None,None,false,None).map(_._1.head)" 
    else if (returnTypeString.contains("OBPReturnType") && allParameters.exists(_._1 == "limit") && connectorMethodName !="getTransactions") 
      s"code.bankconnectors.LocalMappedConnector.$connectorMethodName(${parameterString}Nil,None).map(_._1.head)" 
    else if(returnTypeString.contains("OBPReturnType")&&allParameters.head._1.equals("outboundAdapterCallContext"))
      s"code.bankconnectors.LocalMappedConnector.$connectorMethodName(${parameterString}None).map(_._1.head)" 
    else if(!returnTypeString.contains("OBPReturnType") && !returnTypeString.contains("Future") && returnTypeString.contains("Box[(") && allParameters.head._1.equals("outboundAdapterCallContext"))
      s"Future{code.bankconnectors.LocalMappedConnector.$connectorMethodName(${parameterString}None).map(_._1).head}"
    else if(!returnTypeString.contains("OBPReturnType") && !returnTypeString.contains("Future") && returnTypeString.contains("Box[(") && !allParameters.head._1.equals("outboundAdapterCallContext"))
      s"Future{code.bankconnectors.LocalMappedConnector.$connectorMethodName(${parameterString.dropRight(1)}).map(_._1).head}"
    else if(!returnTypeString.contains("OBPReturnType") && !returnTypeString.contains("Future") && returnTypeString.contains("Box[") && !allParameters.head._1.equals("outboundAdapterCallContext"))
      s"Future{code.bankconnectors.LocalMappedConnector.$connectorMethodName(${parameterString.dropRight(1)}).head}"
    else if(!returnTypeString.contains("OBPReturnType") && returnTypeString.contains("scala.concurrent.Future[net.liftweb.common.Box[") && !returnTypeString.contains("scala.concurrent.Future[net.liftweb.common.Box[("))
      s"code.bankconnectors.LocalMappedConnector.$connectorMethodName(${parameterString}None).map(_.head)"
    else 
      s"code.bankconnectors.LocalMappedConnector.$connectorMethodName(${parameterString}None).map(_.map(_._1).head)"

    val isDataFieldBoolean = inBoundExample.toString.endsWith(",true)") || inBoundExample.toString.endsWith(",false)")
    
    
    //the InBound.data field sometimes can not be null .we need to prepare the proper value for it. this is only use for errro handling.
    // eg: inBoundExample.toString = InBoundValidateChallengeAnswer(InboundAdapterCallContext(....,true)
    val data = if(isDataFieldBoolean) 
      false 
    else 
      null
    
    val inboundAdapterCallContext = if(ConnectorBuilderUtil.specialMethods.contains(connectorMethodName))
      ""
    else
      """          
        |          
        |          inboundAdapterCallContext = InboundAdapterCallContext(
        |            correlationId = outBound.outboundAdapterCallContext.correlationId
        |          ),""".stripMargin
    
    s"""
       |      } else if (obpMessageId.contains("${StringHelpers.snakify(connectorMethodName)}")) {
       |        val outBound = json.parse(message).extract[OutBound$connectorMethodNameCapitalized]
       |        val obpMappedResponse = $obpMappedResponse
       |        
       |        obpMappedResponse.map(response => InBound$connectorMethodNameCapitalized($inboundAdapterCallContext
       |          status = Status("", Nil),
       |          data = response
       |        )).recoverWith {
       |          case e: Exception => Future(InBound$connectorMethodNameCapitalized($inboundAdapterCallContext
       |            status = Status(e.getMessage, Nil),
       |            data = $data
       |          ))
       |        }""".stripMargin
  }

}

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

import code.api.util.CodeGenerateUtils.{createDocExample, sourceTypeOf}
import code.api.util.{APIUtil, CallContext}
import code.bankconnectors.Connector
import com.openbankproject.commons.util.ScalaSource
import com.openbankproject.commons.util.ScalaSource.{SourceMember, SourceType}
import org.apache.commons.io.FileUtils
import org.apache.commons.lang3.StringUtils.uncapitalize

import java.io.File
import java.net.URL
import java.util.Date
import scala.jdk.CollectionConverters._
import scala.language.postfixOps

/**
 * this is util for Connector builders, this should never be called by product code.
 */
object ConnectorBuilderUtil {
  
  def getClassesFromPackage(packageName: String): List[Class[_]] = {
    val classLoader = Thread.currentThread().getContextClassLoader
    val path = packageName.replace('.', '/')
    val resources: Seq[URL] = classLoader.getResources(path).asScala.toSeq

    resources.flatMap { resource =>
      val file = new File(resource.toURI)
      if (file.isDirectory) {
        file.listFiles()
          .filter(_.getName.endsWith(".class"))
          .map(_.getName.stripSuffix(".class"))
          .map(className => Class.forName(s"$packageName.$className"))
      } else {
        Seq.empty
      }
    }.toList
  }
  
  
  // rewrite method code.webuiprops.MappedWebUiPropsProvider#getWebUiPropsValue, avoid access DB cause dataSource not found exception
  {
    import javassist.ClassPool
    val pool = ClassPool.getDefault
    //NOTE: MEMORY_USER this ctClass will be cached in ClassPool, it may load too many classes into heap. 
    val ctClass = pool.getCtClass("code.webuiprops.MappedWebUiPropsProvider$")
    val m = ctClass.getDeclaredMethod("getWebUiPropsValue")
    m.insertBefore("""return ""; """)
    ctClass.toClass
    // if(ctClass != null) ctClass.detach()
  }

  /**
   * //def getAdapterInfo(callContext: Option[CallContext]) : Future[Box[(InboundAdapterInfoInternal, Option[CallContext])]] = ??? 
   * //def validateAndCheckIbanNumber(iban: String, callContext: Option[CallContext]): OBPReturnType[Box[IbanChecker]] = ??? 
   *
   *  This method will only extract the first return class from the method, this is the OBP pattern. 
   *  so we can use it for generate the commons case class.
   *
   *  eg: getAdapterInfo -->  return InboundAdapterInfoInternal
   *  validateAndCheckIbanNumber -->return IbanChecker
   */
  def extractReturnModel(tp: SourceType): SourceType = {
    if (tp.args.isEmpty) {
      tp
    } else {
      extractReturnModel(tp.args(0))
    }
  }

  /**
   * A type as the generated code writes it, where the OBP packages are imported: the bare name, but
   * Owner.Value and Owner.SCA for the values of an enumeration, and (A, B) for a tuple.
   */
  def typeText(tp: SourceType): String =
    if (tp.fullName.matches("""scala\.Tuple\d+""")) tp.args.map(typeText).mkString("(", ", ", ")")
    else {
      val name = tp.simpleName.split('.') match {
        case Array(owner, member) if member == "Value" || member.matches("[A-Z]+") => s"$owner.$member"
        case parts => parts.last
      }
      if (tp.args.isEmpty) name else tp.args.map(typeText).mkString(s"$name[", ", ", "]")
    }

  // The methods of Connector as its source declares them, read from its TASTy.
  val connectorDecls: List[SourceMember] = ScalaSource.sourceMembers(classOf[Connector])
    .getOrElse(throw new IllegalStateException("the TASTy of code.bankconnectors.Connector is not on the classpath"))
  val connectorDeclsMethods: List[SourceMember] = connectorDecls.filter(it => it.isDef && !it.isNonPublic)
  val connectorDeclsMethodsReturnOBPRequiredType: List[SourceMember] = connectorDeclsMethods
    .filter(it => {
      // the class the type expands to: AttributeCategory.Value is a scala.Enumeration#Value, not an OBP class
      extractReturnModel(it.resultType).className.replace('$', '.').matches("((code\\.|com.openbankproject\\.).+)|(scala\\.Boolean)") //to make sure, it returned the OBP class and Boolean.
    })

  private def isOptionCallContext(tp: SourceType): Boolean =
    tp.className == "scala.Option" && tp.args.headOption.exists(_.className == "code.api.util.CallContext")

  
  /*
    * generateMethods and buildMethods has the same function, only responseExpression parameter type
    * different, because overload method can't compile for different responseExpression parameter.
   */

  // Only the Akka connector uses this; it does not share the docs, so they stay in it
  def generateMethods(connectorMethodNames: List[String], connectorCodePath: String, responseExpression: String,
                      setTopic: Boolean = false, doCache: Boolean = false) =
    buildMethods(connectorMethodNames, connectorCodePath, _ => responseExpression, setTopic, doCache, sharedDocs = false)

  def buildMethods(connectorMethodNames: List[String], connectorCodePath: String, connectorMethodToResponse: String => String,
                   setTopic: Boolean = false, doCache: Boolean = false, sharedDocs: Boolean = true): Unit = {

    // The cache key the generated code writes must name the connector object it will live in
    // (the macro that used to build the key read the enclosing class symbol at compile time).
    // connectorCodePath already points at that file, so the fully qualified name is derivable.
    val connectorClassName = connectorCodePath
      .replaceFirst("^src/main/scala/", "")
      .replaceFirst("\\.scala$", "")
      .replace('/', '.')

    // The one exception: topics name the connector, so a doc with topics stays in it
    val docsInConnector = setTopic || !sharedDocs
    val codeList = generatorsFor(connectorMethodNames).map { it =>
      if (docsInConnector) it.toCode(connectorMethodToResponse, setTopic, doCache, connectorClassName)
      else it.toConnectorCode(connectorMethodToResponse, doCache, connectorClassName)
    }

    writeDynamicRegion(connectorCodePath, codeList)
  }

  val sharedMessageDocsPath = "src/main/scala/code/bankconnectors/generator/CommonConnectorMessageDocs.scala"

  // Writes every connector's message docs once, into CommonConnectorMessageDocs
  def buildSharedMessageDocs(methodNames: List[String] = commonMethodNames): Unit =
    writeDynamicRegion(sharedMessageDocsPath, generatorsFor(methodNames).map(_.toDocCode()).map("\n" + _))

  private[generator] def generatorsFor(connectorMethodNames: List[String]): Iterable[ConnectorMethodGenerator] = {
     val nameSignature: Iterable[ConnectorMethodGenerator] = connectorDecls
      .filter(_.isDef)
      .filter(it => connectorMethodNames.contains(it.name))
      .map(ConnectorMethodGenerator(_))

    // check whether some methods names are wrong typo
    if(connectorMethodNames.size > nameSignature.size) {
      val generatedMethodsNames = nameSignature.map(_.methodName).toSet
      val invalidMethodNames = connectorMethodNames.filterNot(generatedMethodsNames.contains(_))
      throw new IllegalArgumentException(s"Some methods not be supported, please check following methods: ${invalidMethodNames.mkString(", \n")}")
    }
    nameSignature
  }

  // Replaces the code between the dynamic start and end lines of the given file
  private def writeDynamicRegion(codePath: String, codeList: Iterable[String]): Unit = {
    println("-------------------")
    codeList.foreach(println(_))
    println("===================")

    val path = new File(getClass.getResource("").toURI.toString.replaceFirst("target/.*", "").replace("file:", ""), codePath)
    val source = FileUtils.readFileToString(path, "utf-8")
    val start = "//---------------- dynamic start -------------------please don't modify this line"
    val end   = "//---------------- dynamic end ---------------------please don't modify this line"
    val placeHolderInSource = s"""(?s)$start.+$end"""
    if (placeHolderInSource.r.findFirstIn(source).isEmpty)
      throw new IllegalStateException(s"$codePath has no dynamic start and end lines.")
    val currentTime = APIUtil.DateWithSecondsFormat.format(new Date())
    val insertCode =
      s"""$start
         |// ---------- created on $currentTime
         |${codeList.mkString}
         |// ---------- created on $currentTime
         |$end """.stripMargin
    // quoteReplacement, so a $ in the generated code is not read as a group
    val newSource = source.replaceFirst(placeHolderInSource, java.util.regex.Matcher.quoteReplacement(insertCode))
    FileUtils.writeStringToFile(path, newSource, "utf-8")
  }


  private[generator] case class ConnectorMethodGenerator(method: SourceMember) {
    val methodName: String = method.name

    private[this] def quoted(name: String) = if (name == "type") "`type`" else name

    private[this] val parameters: List[(String, SourceType)] = method.parameterLists.headOption.getOrElse(Nil)

    private[this] val parametersWithoutCallContext = parameters.filterNot(it => isOptionCallContext(it._2))

    private[this] val description = methodName.replaceAll("""(\w)([A-Z])""", "$1 $2").capitalize

    private[this] val entityName = methodName.replaceFirst("^[a-z]+(OrUpdate)?", "")

    private[this] val resultType = typeText(method.resultType)

    private[this] val isOBPReturnType = resultType.startsWith("OBPReturnType[")

    private[this] def commonsClass(name: String): Class[_] = Class.forName(s"com.openbankproject.commons.dto.$name")

    private[this] val outBoundExample =
      createDocExample(sourceTypeOf(commonsClass(s"OutBound${methodName.capitalize}"))).replaceAll("(?m)^(\\S)", "      $1")
    private[this] val inBoundExample =
      createDocExample(sourceTypeOf(commonsClass(s"InBound${methodName.capitalize}"))).replaceAll("(?m)^(\\S)", "      $1")

    val signature = methodName +
      method.parameterLists.map(_.map { case (name, tp) => s"${quoted(name)}: ${typeText(tp)}" }.mkString("(", ", ", ")")).mkString +
      s": $resultType"

    val hasCallContext = parameters.exists(it => isOptionCallContext(it._2))

    /**
     * Get all the parameters name as a String from `typeSignature` object.
     * eg: it will return
     * , bankId, accountId, accountType, accountLabel, currency, initialBalance, accountHolderName, branchId, accountRoutingScheme, accountRoutingAddress
     */
    private[this] val parametersNamesString = parametersWithoutCallContext // remove the `CallContext` field.
      .map(_._1)//get all parameters name
      .map(quoted)//This is special case for `type`, it is the keyword in scala.
      .map(it => if(it == "queryParams") "OBPQueryParam.getLimit(queryParams), OBPQueryParam.getOffset(queryParams), OBPQueryParam.getFromDate(queryParams), OBPQueryParam.getToDate(queryParams)" else it)
    match {
      case Nil if hasCallContext => "callContext.map(_.toOutboundAdapterCallContext).orNull"
      case Nil => ""
      case list:List[String] if hasCallContext => list.mkString("callContext.map(_.toOutboundAdapterCallContext).orNull, ", ", ", "")
      case list:List[String] => list.mkString(", ")
    }

    // for cache
    private[this] val cacheMethodName = if(resultType.startsWith("Box[")) "memoizeSyncWithProvider" else "memoizeWithProvider"

    private[this] val timeoutFieldName = uncapitalize(methodName.replaceFirst("^[a-z]+", "")) + "TTL"
    private[this] val cacheTimeout =
      if (Class.forName("code.bankconnectors.rabbitmq.RabbitMQConnector_vOct2024").getMethods.exists(_.getName == timeoutFieldName)) timeoutFieldName
      else "accountTTL"

    // end for cache

    private val outBoundName = s"OutBound${methodName.capitalize}"
    private val inBoundName = s"InBound${methodName.capitalize}"

    val inboundDataFieldType = ScalaSource.sourceConstructorParameters(commonsClass(inBoundName))
      .flatMap(_.collectFirst { case ("data", tp) => typeText(tp) })
      .getOrElse(throw new IllegalArgumentException(s"$inBoundName has no data parameter"))

    /**
     * The arguments that make up a generated method's cache key: every parameter except
     * callContext, which the macro-era template excluded with @CacheKeyOmit. Kept separate
     * from parametersNamesString, which rewrites queryParams into the outbound adapter's
     * limit/offset/from/to quadruple and is about the WIRE message, not the key.
     */
    private[this] val cacheKeyArgsString = parametersWithoutCallContext
      .map(it => quoted(it._1))
      .mkString(", ")

    // The doc, the messageDocs line and the method together, for a connector keeping its docs
    def toCode(responseExpression: String => String, setTopic: Boolean = false, doCache: Boolean = false,
               connectorClassName: String = ""): String =
      messageDocsLine + toDocCode(setTopic) + overrideCode(responseExpression, doCache, connectorClassName)

    // What goes in a connector whose docs are shared: the messageDocs line and the method
    def toConnectorCode(responseExpression: String => String, doCache: Boolean = false, connectorClassName: String = ""): String =
      messageDocsLine + overrideCode(responseExpression, doCache, connectorClassName)

    private[this] def messageDocsLine = s"\n  messageDocs += ${methodName}Doc\n"

    // The def <method>Doc = MessageDoc(...) block, the same for every connector without topics
    def toDocCode(setTopic: Boolean = false): String = {
      val (outBoundTopic, inBoundTopic) =  setTopic match {
        case true =>
          (s"""Some(Topics.createTopicByClassName("$outBoundName").request)""" ,
           s"""Some(Topics.createTopicByClassName("$outBoundName").request)""" )
        case false => (None, None)
      }
      s"""  def ${methodName}Doc = MessageDoc(
         |    process = "obp.$methodName",
         |    messageFormat = messageFormat,
         |    description = "$description",
         |    outboundTopic = $outBoundTopic,
         |    inboundTopic = $inBoundTopic,
         |    exampleOutboundMessage = (
         |    $outBoundExample
         |    ),
         |    exampleInboundMessage = (
         |    $inBoundExample
         |    ),
         |    adapterImplementation = Some(AdapterImplementation("- Core", 1))
         |  )
         |""".stripMargin
    }

    private[this] def overrideCode(responseExpression: String => String, doCache: Boolean, connectorClassName: String): String = {
      val callContext = if(hasCallContext) {
        ""
      } else {
        "\n        val callContext: Option[CallContext] = None"
      }

      var body =
      s"""|    import com.openbankproject.commons.dto.{$inBoundName => InBound, $outBoundName => OutBound}  $callContext
          |        val req = OutBound($parametersNamesString)
          |        val response: Future[Box[InBound]] = ${responseExpression(methodName)}
          |        response.map(convertToTuple[$inboundDataFieldType](callContext))        """.stripMargin


      if(doCache && methodName.matches("^(get|check|validate).+")) {
        body =
          s"""    // Cache key: (enclosing class, method, arguments joined by "_") - the shape the
             |    // com.tesobe.CacheKeyFromArguments macro used to generate, now written out. callContext
             |    // is deliberately absent from the key (it carries per-request identity that would make
             |    // every call a miss); every other argument IS part of it, because an argument dropped
             |    // from a cache key serves one caller's data to the next.
             |    val cacheKey = ("$connectorClassName", "$methodName", List($cacheKeyArgsString).mkString("_"))
             |    Caching.${cacheMethodName}(Some(cacheKey.toString()))($cacheTimeout seconds) {
             |
             |    ${body.replaceAll("(?m)^ ", "     ")}
             |
             |        }
             |""".stripMargin
      }
      s"""
         |  override def $signature = {
         |    $body
         |  }
          """.stripMargin
    }
  }

  //TODO WIP, need to fix the code to support the following methods
//  val commonMethodNames = LocalMappedConnector.callableMethods.keySet.toList

    val commonMethodNames = List(
      "getAdapterInfo",
      "getChallengeThreshold",
      "getChargeLevel",
      "getChargeLevelC2",
      "createChallenge",
      "getBank",
      "getBanks",
      "getBankAccountsForUser",
      "getBankAccountsBalances",
      "getBankAccountBalances",
      "getCoreBankAccounts",
      "getBankAccountsHeld",
      "getCounterpartyTrait",
      "getCounterpartyByCounterpartyId",
      "getCounterpartyByIban",
      "getCounterparties",
      "getTransactions",
      "getTransactionsCore",
      "getTransaction",
      "getPhysicalCardForBank",
      "deletePhysicalCardForBank",
      "getPhysicalCardsForBank",
      "createPhysicalCard",
      "updatePhysicalCard",
      "makePaymentv210",
      "makePaymentV400",
      "cancelPaymentV400",
      "createTransactionRequestv210",
      "getTransactionRequests210",
      "getTransactionRequestImpl",
      "createTransactionAfterChallengeV210",
      "updateBankAccount",
      "createBankAccount",
      "getBranch",
      "getBranches",
      "getAtm",
      "getAtms",
      "createTransactionAfterChallengev300",
      "makePaymentv300",
      "createTransactionRequestv300",
      "createCounterparty",
      "checkCustomerNumberAvailable",
      "createCustomer",
      "updateCustomerScaData",
      "updateCustomerCreditData",
      "updateCustomerGeneralData",
      "getCustomersByUserId",
      "getCustomerByCustomerId",
      "getCustomerByCustomerNumber",
      "getCustomerAddress",
      "createCustomerAddress",
      "updateCustomerAddress",
      "deleteCustomerAddress",
      "createTaxResidence",
      "getTaxResidence",
      "deleteTaxResidence",
      "getCustomers",
      "getCheckbookOrders",
      "getStatusOfCreditCardOrder",
      "createUserAuthContext",
      "createUserAuthContextUpdate",
      "deleteUserAuthContexts",
      "deleteUserAuthContextById",
      "getUserAuthContexts",
      "createOrUpdateProductAttribute",
      "getProduct",
      "getProducts",
      "getProductAttributeById",
      "getProductAttributesByBankAndCode",
      "deleteProductAttribute",
      "getAccountAttributeById",
      "createOrUpdateAccountAttribute",
      "createAccountAttributes",
      "getAccountAttributesByAccount",
      "createOrUpdateCardAttribute",
      "getCardAttributeById",
      "getCardAttributesFromProvider",
      "createAccountApplication",
      "getAllAccountApplication",
      "getAccountApplicationById",
      "updateAccountApplicationStatus",
      "getOrCreateProductCollection",
      "getProductCollection",
      "getOrCreateProductCollectionItem",
      "getProductCollectionItem",
      "getProductCollectionItemsTree",
      "createMeeting",
      "getMeetings",
      "getMeeting",
      "createOrUpdateKycCheck",
      "createOrUpdateKycDocument",
      "createOrUpdateKycMedia",
      "createOrUpdateKycStatus",
      "getKycChecks",
      "getKycDocuments",
      "getKycMedias",
      "getKycStatuses",
      "createMessage",
      "makeHistoricalPayment",
      "validateChallengeAnswer",
      //"getBankLegacy", // should not generate for Legacy methods
      //"getBanksLegacy", // should not generate for Legacy methods
      //"getBankAccountsForUserLegacy", // should not generate for Legacy methods
      //"getBankAccountLegacy", // should not generate for Legacy methods
      "getBankAccountByIban",
      "getBankAccountByRouting",
      "getBankAccounts",
      "checkBankAccountExists",
      //"getCoreBankAccountsLegacy", // should not generate for Legacy methods
      //"getBankAccountsHeldLegacy", // should not generate for Legacy methods
      //"checkBankAccountExistsLegacy", // should not generate for Legacy methods
      //"getCounterpartyByCounterpartyIdLegacy", // should not generate for Legacy methods
      //"getCounterpartiesLegacy", // should not generate for Legacy methods
      //"getTransactionsLegacy", // should not generate for Legacy methods
      //"getTransactionLegacy", // should not generate for Legacy methods
      //"createPhysicalCardLegacy", // should not generate for Legacy methods
      //"getCustomerByCustomerIdLegacy", // should not generate for Legacy methods

      "createChallenges",
      "createTransactionRequestv400",
      "createTransactionRequestSepaCreditTransfersBGV1",
      "createTransactionRequestPeriodicSepaCreditTransfersBGV1",
      "getCustomersByCustomerPhoneNumber",
      "getTransactionAttributeById",
      "createOrUpdateCustomerAttribute",
      "createOrUpdateTransactionAttribute",
      "getCustomerAttributes",
      "getCustomerIdsByAttributeNameValues",
      "getCustomerAttributesForCustomers",
      "getTransactionIdsByAttributeNameValues",
      "getTransactionAttributes",
      "getBankAttributesByBank",
      "getCustomerAttributeById",
      "createDirectDebit",
      "deleteCustomerAttribute",
      "getPhysicalCardsForUser",
      "getChallengesByBasketId",
      "createChallengesC2",
      "createChallengesC3",
      "getChallenge",
      "getChallengesByTransactionRequestId",
      "getChallengesByConsentId",
      "validateAndCheckIbanNumber",
      "validateChallengeAnswerC2",
      "validateChallengeAnswerC3",
      "validateChallengeAnswerC4",
      "validateChallengeAnswerC5",
      "validateChallengeAnswerV2",
      "getCounterpartyByIbanAndBankAccountId",
      "getChargeValue",
      "saveTransactionRequestTransaction",
      "saveTransactionRequestChallenge",
      "getTransactionRequestTypes",
      "updateAccountLabel",
      "getProduct",
      "saveTransactionRequestStatusImpl",
      "getTransactionRequestTypeCharges",
      "getAccountsHeld",
      "getAccountsHeldByUser",
      "getRegulatedEntities",
      "getRegulatedEntityByEntityId",
      "getBankAccountBalancesByAccountId",
      "getBankAccountsBalancesByAccountIds",
      "getBankAccountBalanceById",
      "createOrUpdateBankAccountBalance",
      "deleteBankAccountBalance",
      "checkExternalUserCredentials",// this is not a standard connector method.
      "checkExternalUserExists", // this is not a standard connector method. 
      "getCurrentFxRate", // this is speical method
    ).distinct

  /**
   * these connector methods have special parameter or return type
   */
  val specialMethods = List(
    "getStatus",
    "createOrUpdateBranch",
    "createOrUpdateBank",
    "createOrUpdateAtm",
    "createOrUpdateProduct",
    "createOrUpdateFXRate",
//    "getCurrentFxRate",
    "getCounterpartyFromTransaction",
    "getCounterpartiesFromTransaction",
  ).distinct

  val omitMethods = List(
    "createOrUpdateAttributeDefinition", // should not be auto generated
    "deleteAttributeDefinition", // should not be auto generated
    "getAttributeDefinition", // should not be auto generated
    "createStandingOrder", // should not be auto generated
    //** the follow 5 methods should not be generated, should create manually
    "dynamicEntityProcess",
    "dynamicEndpointProcess",
    "createDynamicEndpoint",
    "getDynamicEndpoint",
    "getDynamicEndpoints",
    "getBankAccountByRoutingLegacy",
    "getAccountRoutingsByScheme",
    "getAccountRouting",
    "getBankAccountsWithAttributes",
    "getBankSettlementAccounts",
    "getCountOfTransactionsFromAccountToCounterparty",
    "getStatus",
    "createOrUpdateBank",
    "createOrUpdateProduct",
    "getAllAtms",
    "getCurrentCurrencies",
    "getAgents",
    "getCustomersAtAllBanks",
    "createOrUpdateBankAttribute",
    "getBankAttribute",
    "createOrUpdateAtmAttribute",
    "getAtmAttribute",
    "getBankAttributeById",
    "getAtmAttributeById",
    "getUserAttributes",
    "getPersonalUserAttributes",
    "getNonPersonalUserAttributes",
    "getUserAttributesByUsers",
    "createOrUpdateUserAttribute",
    "getUserAttribute",
    "getUserAttributeById",
    "deleteUserAttribute",
    "getTransactionRequestIdsByAttributeNameValues",
    "sendCustomerNotification",
    "equals",
    "getAtmAttributesByAtm",
    "==",
    "!=",
  ).distinct
}



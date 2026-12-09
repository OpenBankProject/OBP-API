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

import code.api.util.CodeGenerateUtils.createDocExample
import code.api.util.{APIUtil, CallContext}
import code.bankconnectors.Connector
import com.openbankproject.commons.util.ReflectUtils
import org.apache.commons.io.FileUtils
import org.apache.commons.lang3.StringUtils.uncapitalize

import java.io.File
import java.net.URL
import java.util.Date
import scala.jdk.CollectionConverters._
import scala.language.postfixOps
import scala.reflect.runtime.universe._
import scala.reflect.runtime.{universe => ru}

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
  def extractReturnModel(tp: ru.Type): ru.Type = {
    if (tp.typeArgs.isEmpty) {
      tp
    } else {
      extractReturnModel(tp.typeArgs(0))
    }
  }

  val mirror: ru.Mirror = ru.runtimeMirror(this.getClass.getClassLoader)
  // Connector is obp-api's own type, so unlike the JDK/obp-commons cases, its Type can't be
  // precomputed in obp-commons, which cannot see obp-api - built at runtime instead, same
  // technique as Connector.scala/InternalConnector.scala.
  private val connectorType: ru.Type = ReflectUtils.forType("code.bankconnectors.Connector")
  // code.api.util.CallContext is likewise obp-api's own type.
  private val optionCallContextType: ru.Type =
    ru.appliedType(ReflectUtils.forType("scala.Option").typeConstructor, ReflectUtils.forType("code.api.util.CallContext"))
  val clazz: ru.ClassSymbol = connectorType.typeSymbol.asClass
  val connectorDecls: MemberScope = connectorType.decls
  val connectorDeclsMethods: Iterable[Symbol] = connectorDecls.filter(symbol => {
    val isMethod = symbol.isMethod && !symbol.asMethod.isVal && !symbol.asMethod.isVar && !symbol.asMethod.isConstructor && !symbol.isProtected
    isMethod})
  val connectorDeclsMethodsReturnOBPRequiredType: Iterable[MethodSymbol] = connectorDeclsMethods
    .map(it => it.asMethod)
    .filter(it => {
      extractReturnModel(it.returnType).typeSymbol.fullName.matches("((code\\.|com.openbankproject\\.).+)|(scala\\.Boolean)") //to make sure, it returned the OBP class and Boolean.
    })
  
  private val classMirror: ru.ClassMirror = mirror.reflectClass(clazz)
  
  /*
    * generateMethods and buildMethods has the same function, only responseExpression parameter type
    * different, because overload method can't compile for different responseExpression parameter.
   */

  def generateMethods(connectorMethodNames: List[String], connectorCodePath: String, responseExpression: String,
                      setTopic: Boolean = false, doCache: Boolean = false) =
    buildMethods(connectorMethodNames, connectorCodePath, _ => responseExpression, setTopic, doCache)

  def buildMethods(connectorMethodNames: List[String], connectorCodePath: String, connectorMethodToResponse: String => String,
                   setTopic: Boolean = false, doCache: Boolean = false): Unit = {

     val nameSignature: Iterable[ConnectorMethodGenerator] = connectorType.decls
      .filter(_.isMethod)
      .filter(it => connectorMethodNames.contains(it.name.toString))
      .map(it => {
        val (methodName, typeSignature) = (it.name.toString, it.typeSignature)
        ConnectorMethodGenerator(methodName, typeSignature)
      })

    // check whether some methods names are wrong typo
    if(connectorMethodNames.size > nameSignature.size) {
      val generatedMethodsNames = nameSignature.map(_.methodName).toSet
      val invalidMethodNames = connectorMethodNames.filterNot(generatedMethodsNames.contains(_))
      throw new IllegalArgumentException(s"Some methods not be supported, please check following methods: ${invalidMethodNames.mkString(", \n")}")
    }

    // The cache key the generated code writes must name the connector object it will live in
    // (the macro that used to build the key read the enclosing class symbol at compile time).
    // connectorCodePath already points at that file, so the fully qualified name is derivable.
    val connectorClassName = connectorCodePath
      .replaceFirst("^src/main/scala/", "")
      .replaceFirst("\\.scala$", "")
      .replace('/', '.')

    val codeList = nameSignature.map(_.toCode(connectorMethodToResponse, setTopic, doCache, connectorClassName))

    //  private val types: Iterable[ru.Type] = symbols.map(_.typeSignature)
    //  println(symbols)
    println("-------------------")
    codeList.foreach(println(_))
    println("===================")

    val path = new File(getClass.getResource("").toURI.toString.replaceFirst("target/.*", "").replace("file:", ""), connectorCodePath)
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
  }


  private case class ConnectorMethodGenerator(methodName: String, tp: Type) {
    private[this] def paramAnResult = tp.toString
      .replaceAll("""[.\w]+\.(\w+\.([A-Z]+\b|Value)\b)""", "$1") // two times replaceAll to delete package name, but keep enum type name
      .replaceAll("""([.\w]+\.){2,}(\w+\b)""", "$2")
      .replaceFirst("\\)", "): ")
      .replace("cardAttributeType: Value", "cardAttributeType: CardAttributeType.Value") // scala enum is bad for Reflection
      .replace("productAttributeType: Value", "productAttributeType: ProductAttributeType.Value") // scala enum is bad for Reflection
      .replace("accountAttributeType: Value", "accountAttributeType: AccountAttributeType.Value") // scala enum is bad for Reflection
      .replaceFirst("""\btype\b""", "`type`")

    private[this] val params = tp.paramLists(0).filterNot(_.asTerm.info =:= optionCallContextType).map(_.name.toString).mkString(", ", ", ", "").replaceFirst("""\btype\b""", "`type`")
    private[this] val description = methodName.replaceAll("""(\w)([A-Z])""", "$1 $2").capitalize

    private[this] val entityName = methodName.replaceFirst("^[a-z]+(OrUpdate)?", "")

    private[this] val resultType = tp.resultType.toString.replaceAll("(\\w+\\.)+", "")

    private[this] val isOBPReturnType = resultType.startsWith("OBPReturnType[")

    private[this] val outBoundExample = {
      var typeName = s"com.openbankproject.commons.dto.OutBound${methodName.capitalize}"
      val outBoundType = ReflectUtils.getTypeByName(typeName)
      createDocExample(outBoundType).replaceAll("(?m)^(\\S)", "      $1")
    }
    private[this] val inBoundExample = {
      var typeName = s"com.openbankproject.commons.dto.InBound${methodName.capitalize}"
      val inBoundType = ReflectUtils.getTypeByName(typeName)
      createDocExample(inBoundType).replaceAll("(?m)^(\\S)", "      $1")
    }

    var signature = s"$methodName$paramAnResult"

    val hasCallContext = tp.paramLists(0)
      .exists(_.asTerm.info =:= optionCallContextType)

    /**
     * Get all the parameters name as a String from `typeSignature` object.
     * eg: it will return
     * , bankId, accountId, accountType, accountLabel, currency, initialBalance, accountHolderName, branchId, accountRoutingScheme, accountRoutingAddress
     */
    private[this] val parametersNamesString = tp.paramLists(0)//paramLists will return all the curry parameters set.
      .filterNot(_.asTerm.info =:= optionCallContextType) // remove the `CallContext` field.
      .map(_.name.toString)//get all parameters name
      .map(it => if(it =="type") "`type`" else it)//This is special case for `type`, it is the keyword in scala.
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
    private[this] val cacheTimeout = ReflectUtils.findMethod(ReflectUtils.forType("code.bankconnectors.rabbitmq.RabbitMQConnector_vOct2024"), timeoutFieldName)(_ => true)
      .map(_.name.toString)
      .getOrElse("accountTTL")

    // end for cache

    private val outBoundName = s"OutBound${methodName.capitalize}"
    private val inBoundName = s"InBound${methodName.capitalize}"

    val inboundDataFieldType = ReflectUtils
      .constructorParamTypeOf(ReflectUtils.getTypeByName(s"com.openbankproject.commons.dto.$inBoundName"), "data")
      .getOrElse(throw new IllegalArgumentException(s"$inBoundName has no data parameter"))
      .toString.replaceAll(
      """(\w+\.)+(\w+\.Value)|(\w+\.)+(\w+)""", "$2$4"
    )

    /**
     * The arguments that make up a generated method's cache key: every parameter except
     * callContext, which the macro-era template excluded with @CacheKeyOmit. Kept separate
     * from parametersNamesString, which rewrites queryParams into the outbound adapter's
     * limit/offset/from/to quadruple and is about the WIRE message, not the key.
     */
    private[this] val cacheKeyArgsString = tp.paramLists(0)
      .filterNot(_.asTerm.info =:= optionCallContextType)
      .map(_.name.toString)
      .map(it => if (it == "type") "`type`" else it)
      .mkString(", ")

    def toCode(responseExpression: String => String, setTopic: Boolean = false, doCache: Boolean = false,
               connectorClassName: String = "") = {
      val (outBoundTopic, inBoundTopic) =  setTopic match {
        case true =>
          (s"""Some(Topics.createTopicByClassName("$outBoundName").request)""" ,
           s"""Some(Topics.createTopicByClassName("$outBoundName").request)""" )
        case false => (None, None)
      }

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
         |  messageDocs += ${methodName}Doc
         |  def ${methodName}Doc = MessageDoc(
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
         |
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



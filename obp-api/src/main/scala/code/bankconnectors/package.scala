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

package code

import java.lang.reflect.{InvocationHandler, Method}
import java.util.regex.Pattern

import org.apache.pekko.http.scaladsl.model.HttpMethod
import code.api.{APIFailureNewStyle, ApiVersionHolder}
import code.api.util.{CallContext, FutureUtil, NewStyle}
import code.api.util.APIUtil.{canOpenFuture, fullBoxOrException, getCorrelationId, getPropsAsBoolValue}
import code.api.util.ErrorMessages.{InvalidConnectorResponseForMissingRequiredValues, ServiceIsTooBusy}
import code.methodrouting.{MethodRouting, MethodRoutingT}
import code.metrics.{ConnectorTraceProvider, ConnectorMetricsProvider, ConnectorCountsRedis}
import code.util.Helper
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.model.{AccountId, BankId}
import com.openbankproject.commons.ExecutionContext
import com.openbankproject.commons.ExecutionContext.Implicits.global
import net.liftweb.common.{Box, Empty, EmptyBox, Failure, Full, ParamFailure}
import net.liftweb.util.Helpers.now
import net.liftweb.util.ThreadGlobal

import scala.concurrent.Future
import java.lang.reflect.{Type => JavaType}
import scala.util.{Try, Success => TrySuccess, Failure => TryFailure}
import com.openbankproject.commons.util.{ApiVersion, JavaReflectUtils, JavaTypes, ReflectUtils}
import com.openbankproject.commons.util.Functions.Implicits._

package object bankconnectors extends MdcLoggable {

  /**
    * a star connector object, usage:
    *
    * first modify default.props, default connector is mapped:
    *   connector=star
    *   connector.start.methodName.getBanks=mapped
    *   connector.start.methodName.getCustomersByUserIdFuture=rest_vMar2019
    *
    * run the follow demo code anywhere
    *   import code.bankconnectors.StarConnector
    *   val b = new Boot() // initiate connectors state
    *   StarConnector.getBanks(None) //call LocalMappedConnector
    *   StarConnector.getCustomersByUserIdFuture("hello", None) // call RestConnector_vMar2019
    */
  val StarConnector: Connector = {
    //this object is a empty Connector implementation, just for supply default args
    object StubConnector extends Connector

    // Record the outcome of a connector call: counters, plus optional detailed metric/trace persistence.
    def recordConnectorInboundMetrics(connectorName: String, methodName: String, correlationId: String,
                                       duration: Long, isSuccess: Boolean, args: Array[AnyRef]): Unit = {
      code.telemetry.Telemetry.recordConnectorCall(connectorName, methodName, duration, isSuccess)
      ConnectorCountsRedis.incrementInbound(connectorName, methodName, isSuccess)
      if (getPropsAsBoolValue("write_connector_metrics", false)) {
        val params = extractKeyParams(args)
        Future {
          ConnectorMetricsProvider.metrics.vend.saveConnectorMetric(
            connectorName, methodName, correlationId, now, duration, params, isSuccess)
        }
      }
    }

    // correlationId is passed in, not re-derived: APIUtil.getCorrelationId() reads Lift's
    // container session and, since the Lift teardown, is a stub returning "". Calling it here
    // wrote every connectortrace row with an empty correlation id while the matching
    // connectormetric row (which is handed the id the caller extracted) carried the real one --
    // so traces could neither be looked up by OBPCorrelationId nor joined to their metric.
    def recordConnectorTrace(connectorName: String, methodName: String, correlationId: String,
                              method: Method, args: Array[AnyRef],
                              duration: Long, isSuccess: Boolean, result: Try[Any]): Unit = {
      if (getPropsAsBoolValue("write_connector_trace", false)) {
        val outbound = serializeOutboundArgs(method, args)
        val inbound = serializeInboundResult(result)
        val (detailUserId, detailHttpVerb, detailApiUrl) = extractCallContextInfo(args)
        val bankIdValue = extractBankIdFromArgs(args)
        Future {
          ConnectorTraceProvider.saveConnectorTrace(
            correlationId, connectorName, methodName, bankIdValue,
            outbound, inbound, now, duration, isSuccess,
            detailUserId, detailHttpVerb, detailApiUrl)
        }
      }
    }

    // The empty Connector implements both: the $default$ accessors it inherits, and the
    // members Connector itself does not declare. Routing the latter would look them up as
    // connector calls - and NPE on the way, since args is null for a no-arg method.
    def delegateToStub(method: Method, args: Array[AnyRef]): AnyRef = {
      val connectorMethodResult = method.invoke(StubConnector, args:_*)
      if (connectorMethodResult.isInstanceOf[Future[_]] && canOpenFuture(method.getName)) {
        FutureUtil.futureWithLimits(connectorMethodResult.asInstanceOf[Future[_]], method.getName)
      }
      connectorMethodResult
    }

    // The name that open calls are counted under. Each bank is counted separately, so a bank that answers slowly does not make a method too busy for the others.
    def limitName(method: Method, args: Array[AnyRef]): String =
      bankIdOf(method.getParameters.map(_.getName).zip(args)) match {
        case Some(bankId) => s"${method.getName} BANK_ID: $bankId"
        case None => method.getName
      }

    def routeToConnector(method: Method, args: Array[AnyRef], serviceName: => String): AnyRef = {
      val methodName = method.getName
      val argNameToValue: Array[(String, AnyRef)] = method.getParameters.map(_.getName).zip(args)
      // TODO: getConnectorNameAndMethodRouting is also called inside invokeMethod.
      // Consider refactoring invokeMethod to accept a pre-resolved connectorName to avoid the duplicate lookup.
      val (_, connectorName) = getConnectorNameAndMethodRouting(methodName, argNameToValue)

      // Extract correlationId from CallContext before entering any Future callback,
      // because Lift's S.containerSession is unavailable in async contexts.
      val correlationId: String = args.collectFirst {
        case Some(cc: CallContext) => cc.correlationId
        case Full(cc: CallContext) => cc.correlationId
      }.getOrElse(getCorrelationId()) // fallback to Lift session if no CallContext in args

      // Record outbound (before call)
      ConnectorCountsRedis.incrementOutbound(connectorName, methodName)
      val t0 = System.currentTimeMillis()

      val (connectorMethodResult, connectorMethod) = invokeMethod(method, args)

      // Track metrics for Future results
      if (connectorMethodResult.isInstanceOf[Future[_]]) {
        val future = connectorMethodResult.asInstanceOf[Future[Any]]
        future.onComplete { result =>
          val duration = System.currentTimeMillis() - t0
          val isSuccess = result match {
            case TrySuccess(value) => !isFailureBox(value)
            case TryFailure(_) => false
          }
          recordConnectorInboundMetrics(connectorName, methodName, correlationId, duration, isSuccess, args)
          recordConnectorTrace(connectorName, methodName, correlationId, method, args, duration, isSuccess, result)
        }
      } else {
        // Non-future (legacy Box) result - track synchronously
        val duration = System.currentTimeMillis() - t0
        val isSuccess = !isFailureBox(connectorMethodResult)
        recordConnectorInboundMetrics(connectorName, methodName, correlationId, duration, isSuccess, args)
        recordConnectorTrace(connectorName, methodName, correlationId, method, args, duration, isSuccess, TrySuccess(connectorMethodResult))
      }

      if (connectorMethodResult.isInstanceOf[Future[_]] && canOpenFuture(serviceName)) {
        FutureUtil.futureWithLimits(connectorMethodResult.asInstanceOf[Future[_]], serviceName)
      }
      logger.debug(s"do required field validation for ${connectorMethod.toGenericString}")
      val apiVersion = ApiVersionHolder.getApiVersion
      // A connector that calls a system outside OBP answers on a thread of its client library (HTTP, RabbitMQ,
      // gRPC), which does not know the request's database connection. Without it, the caller's work after the
      // call would take another connection. That one is outside the request's transaction, and it waits for ever
      // for a row the request has changed and not committed yet.
      // Only the caller's Future is completed this way. The metrics and traces above are written without
      // waiting for them, so after such a call they stay on a connection of their own.
      val resultForCaller: AnyRef = connectorMethodResult match {
        case future: Future[_] => ExecutionContext.keepThreadLocals(future)
        case other => other
      }
      validateRequiredFields(resultForCaller, connectorMethod.getGenericReturnType, apiVersion)
    }

    val intercept: InvocationHandler = new InvocationHandler {
      override def invoke(proxy: AnyRef, method: Method, rawArgs: Array[AnyRef]): AnyRef = {
        // `java.lang.reflect.Proxy` passes null for a method that declares no parameters; cglib,
        // which this replaced, passed a zero-length array. Everything downstream treats args as a
        // collection -- `.zip(args)`, `args.collectFirst`, `extractKeyParams(args)` -- and every
        // one of those throws on null.
        //
        // isInheritedMember covers the members Connector does not declare, but a NO-ARGUMENT
        // method that Connector DOES declare slips past it and lands in routeToConnector.
        // Measured on GET /obp/v6.0.0/system/connector-method-names, which reads
        // `connector.callableMethods`: 200 on the 2.12/cglib build, 500 on this one, with
        // `Cannot invoke "scala.collection.IterableOnce.knownSize()" because "that" is null` --
        // which is `zip` being handed the null.
        //
        // Normalising to an empty array restores exactly what cglib did, which is what a
        // toolchain migration owes its callers. `method.invoke(target, args: _*)` is unaffected:
        // it compiles to Java varargs and an empty array means the same as null there.
        val args: Array[AnyRef] = if (rawArgs == null) Array.empty[AnyRef] else rawArgs
        if (method.getName.contains("$default$") || ConnectorProxy.isInheritedMember(method)) {
          delegateToStub(method, args)
        } else {
          val argNames = method.getParameters.map(_.getName)
          val accountLists = AccountsAtSeveralBanks.split(method.getName, args,
            accounts => getConnectorNameAndMethodRouting(method.getName, argNames.zip(accounts +: args.tail))._2)
          if (accountLists.isEmpty) invokeForOneBank(method, args)
          else {
            val callContext = args.collectFirst { case Some(cc: CallContext) => cc }
            val answers = accountLists.map(accounts => invokeForOneBank(method, accounts +: args.tail))
            ExecutionContext.keepThreadLocals(AccountsAtSeveralBanks.merge(method.getName, answers, callContext))
          }
        }
      }

      private def invokeForOneBank(method: Method, args: Array[AnyRef]): AnyRef = {
        lazy val serviceName = limitName(method, args)
        if (method.getReturnType.getName == "scala.concurrent.Future" && !canOpenFuture(serviceName)) {
          throw new RuntimeException(ServiceIsTooBusy + s"Current Service($serviceName)")
        }
        routeToConnector(method, args, serviceName)
      }
    }
    ConnectorProxy.create(intercept)
  }

  /**
   * if the connector method invoked according MethodRouting, then pass it to connector
   */
  object MethodRoutingHolder {
    private val _routing = new ThreadGlobal[MethodRoutingT]

    def init[B](boxRouting: Box[MethodRoutingT])(f: => B): B = {
      _routing.doWith(boxRouting.orNull) {
        f
      }
    }

    def methodRouting: Box[MethodRoutingT] = _routing.box
  }
  /**
    * according invoked method and arguments value to invoke connector method
    * @param method invoked method
    * @param args passed arguments
    * @return connector method return value to method info
    */
  private[this]def invokeMethod(method: Method, args: Array[AnyRef]): (AnyRef, Method) = {
    val methodName = method.getName
    val argNameToValue: Array[(String, AnyRef)] = method.getParameters.map(_.getName).zip(args)

    val (methodRouting: Box[MethodRoutingT], connectorName: String) = getConnectorNameAndMethodRouting(methodName, argNameToValue)

    val connector = connectorName match {
      case "star" => throw new IllegalStateException(s"Props of connector.start.methodName.$methodName, value should not be 'star'")
      case name => Connector.getConnectorInstance(name)
    }
    // the method as the connector declares it, for its return type; a proxy connector declares nothing of its own
    val connectorMethod = try connector.getClass.getMethod(methodName, method.getParameterTypes: _*) catch {
      case _: NoSuchMethodException => method
    }

    MethodRoutingHolder.init(methodRouting){
      (method.invoke(connector, args: _*), connectorMethod)
    }
  }

  /**
   * The bank a connector call is for: the first argument that is a bank id, or else the first bank id found inside an argument.
   * The order matters. A payment holds two accounts, and it is for the bank of the first one, the account that pays.
   */
  private[bankconnectors] def bankIdOf(argNameToValue: Array[(String, AnyRef)]): Option[String] =
    argNameToValue.collectFirst { case BankIdExtractor(bankId) => bankId }
      .orElse(argNameToValue.iterator.map { case (_, value) => findBankIdIn(value) }.collectFirst { case Some(bankId) => bankId })

  /**
   * according connector method name, bankId and call parameters to find connector name and MethodRouting
   * @param methodName connector method name
   * @param argNameToValue connector method parameterName -> parameterValue
   * @return connector name and methodRouting instance
   */
  def getConnectorNameAndMethodRouting(methodName: String, argNameToValue: Array[(String, AnyRef)]): (Box[MethodRoutingT], String) = {
    val args = argNameToValue.map(_._2)

    val bankId: Option[String] = bankIdOf(argNameToValue)

    val methodRouting: Box[MethodRoutingT] = bankId match {
      case None if methodName == "dynamicEntityProcess" => {
        val entityName = args.tail.head
        NewStyle.function.getMethodRoutings(Some(methodName))
          .find(_.parameters.exists(it => it.key == "entityName" && it.value == entityName))
      }
      case _ if methodName == "dynamicEndpointProcess" => {
        // dynamicEndpointProcess is always called with (url, body, method, ...)
        val Array(url: String, _, method: HttpMethod, _*) = args: @unchecked
        NewStyle.function.getMethodRoutings(Some(methodName))
          .find(routing => {
            routing.parameters.exists(it => it.key == "http_method" && it.value.equalsIgnoreCase(method.value)) &&
              routing.parameters.exists(it => it.key == "url") &&
              routing.parameters.exists(
                it => {
                  val value = it.value
                  it.key == "url_pattern" && // url_pattern is equals with current target url to remote server or as regex match
                    (value == url || {
                      val regexStr = value.replaceAll("""\{[^/]+?\}""", "[^/]+?")
                      Pattern.compile(regexStr).matcher(url).matches()
                    })
                }
              )
          })
      }
      case None => NewStyle.function.getMethodRoutings(Some(methodName), Some(false))
        .find { routing =>
          val bankIdPattern = routing.bankIdPattern
          bankIdPattern.isEmpty || bankIdPattern.get == MethodRouting.bankIdPatternMatchAny
        }
      // found bankId in method args, so query connectorName with bankId
      case Some(bankId) => {
        //if methodName and bankId do exact match query no result, do query with methodName, and use bankId do match with bankIdPattern
        NewStyle.function.getMethodRoutings(Some(methodName), Some(true), Some(bankId)).headOption
          .orElse {
            NewStyle.function.getMethodRoutings(Some(methodName), Some(false))
              .filter { methodRouting =>
                methodRouting.bankIdPattern.isEmpty || bankId.matches(methodRouting.bankIdPattern.get)
              }
              .sortBy(_.bankIdPattern) // if there are both matched bankIdPattern and null bankIdPattern, the have value bankIdPattern success
              .lastOption
          }
      }
    }
    methodRouting match {
      case Full(routing) => (methodRouting, routing.connectorName)
      case _ if routedWith.contains(methodName) =>
        // Only the connector is taken over. The routing's URL and mappings are those of the other method's message.
        val (_, connectorName) = getConnectorNameAndMethodRouting(routedWith(methodName), argNameToValue)
        (Empty, connectorName)
      case _ => (methodRouting, "mapped")
    }
  }

  /**
   * Methods that go to the connector of another method when they have no routing of their own. confirmPaymentCancellation
   * is the second step of a cancellation that cancelPaymentV400 begins. If it went to the mapped connector, a payment
   * would be marked cancelled in OBP without its bank being asked.
   */
  private val routedWith = Map("confirmPaymentCancellation" -> "cancelPaymentV400")

  private[this] object BankIdExtractor {
    /**
     * according valueName and value to find bankId, it can be String type or BankId type
     * @return String type bankId
     */
    def unapply(nameAndValue: (String, Any)): Option[String] = nameAndValue match {
      case ("bankId", null | None) => None
      case ("bankId", _: EmptyBox) => None
      case ("bankId", v: String) => Some(v)
      case ("bankId", Some(v: String))  => Some(v)
      case ("bankId", Full(v: String))  => Some(v)
      case(name, v) if name.endsWith("BankId") => unapply("bankId" -> v)

      case (_, v: BankId)  => Some(v.toString)
      case (_, Some(v: BankId))  => Some(v.toString)
      case (_, Full(v: BankId))  => Some(v.toString)
      case _ => None
    }
  }
  /**
    * find bankId value in the object, nested bankId value will be searched, For example:
    * BankAccount(BankId("bkId"), AccountId("aId")) ---> Some(BankId("bkId"))
    * List(BankId("bkId"), BankId("bkId2")) ---> Some(BankId("bkId"))
    * Array(BankId("bkId"), BankId("bkId2")) ---> Some(BankId("bkId"))
    *
    * @param obj to extract bankId object
    * @return Some(bankId) or None, type maybe Option[String] or Option[BankId]
    */
  private[this] def findBankIdIn(obj: Any): Option[String] = {
    val processObj: Option[Any] = obj match {
      case null | None => None
      case _: EmptyBox => None
      case Seq() | Array() => None
      case map: Map[_, _] if map.isEmpty => None
      case Seq(head, _*) => Some(head)
      case Array(head, _*) => Some(head)
      case map: Map[_, _] => map.headOption.map(_._2)
      case other => {
        // only obp project defined type will do nested search
        if (ReflectUtils.isObpObject(other)) {
          Some(other)
        } else {
          None
        }
      }
    }

    processObj match {
      case Some(bankId: BankId) => Some(bankId.value)
      case Some(value) if ReflectUtils.isObpObject(value) => {
        val argNameToValues: Map[String, Any] = JavaReflectUtils.constructorArgs(value.asInstanceOf[AnyRef]).toMap
        //find from current object constructor args
        // orElse: if current object constructor args not found value, recursive search args
        var bankIdOption: Option[String] = argNameToValues collectFirst {
          case BankIdExtractor(v) => v
        }
        if(bankIdOption.isEmpty) {
          val argValues = argNameToValues.values
          bankIdOption = argValues.toStream.map(findBankIdIn(_)).find(_.isDefined).map(_.get)
        }
        bankIdOption
      }

      case _ => None
    }
  }

  /**
   * What validateRequiredFields checks in the result of a connector method. It is decided from the
   * shape of the result and the method's declared return type. It gives each value with the class
   * whose required fields it must have. `origin` is what is returned when every check passes, and
   * `pairWithCallContext` puts the result back into a pair with the call context.
   */
  private[bankconnectors] sealed trait RequiredFieldCheck
  private[bankconnectors] case object NoRequiredFieldCheck extends RequiredFieldCheck
  private[bankconnectors] case class RequiredFieldsOf(origin: AnyRef,
                                                      valueAndClass: List[(Any, Class[_])],
                                                      callContext: Option[CallContext],
                                                      resultIsBox: Boolean,
                                                      pairWithCallContext: Option[Option[_]] = None) extends RequiredFieldCheck
  private[bankconnectors] case class RequiredFieldsInFuture(future: Future[_], valueType: JavaType) extends RequiredFieldCheck

  private def isA(tpe: JavaType, clazz: Class[_]): Boolean = clazz.isAssignableFrom(JavaTypes.rawClass(tpe))
  private def typeArg(tpe: JavaType, indexes: Int*): JavaType = JavaTypes.typeArg(tpe, indexes: _*)
  private def hasTypeArg(tpe: JavaType, index: Int)(predicate: JavaType => Boolean): Boolean =
    JavaTypes.typeArgs(tpe).lift(index).exists(predicate)

  private def isOptionOfCallContext(tpe: JavaType): Boolean =
    isA(tpe, classOf[Option[_]]) && hasTypeArg(tpe, 0)(isA(_, classOf[CallContext]))
  // Box[(_, Option[CallContext])]
  private def isBoxOfPairWithCallContext(tpe: JavaType): Boolean =
    isA(tpe, classOf[Box[_]]) && hasTypeArg(tpe, 0)(it => isA(it, classOf[(_, _)]) && hasTypeArg(it, 1)(isOptionOfCallContext))
  // (Box[_], Option[CallContext])
  private def isPairOfBoxAndCallContext(tpe: JavaType): Boolean =
    isA(tpe, classOf[(_, _)]) && hasTypeArg(tpe, 0)(isA(_, classOf[Box[_]])) && hasTypeArg(tpe, 1)(isOptionOfCallContext)
  // (_, Some[CallContext])
  private def isPairWithSomeCallContext(tpe: JavaType): Boolean =
    isA(tpe, classOf[(_, _)]) && hasTypeArg(tpe, 1)(it => isA(it, classOf[Some[_]]) && hasTypeArg(it, 0)(isA(_, classOf[CallContext])))
  // (T, Option[CallContext]) where T is neither a Box nor a pair: the value of an OBPReturnType[T]
  private def isPairOfValueAndCallContext(tpe: JavaType): Boolean =
    isA(tpe, classOf[(_, _)]) && hasTypeArg(tpe, 1)(isOptionOfCallContext) &&
      hasTypeArg(tpe, 0)(it => !isA(it, classOf[Box[_]]) && !isA(it, classOf[(_, _)]))
  // (_, _, Iterable[_])
  private def isTripleEndingWithIterable(tpe: JavaType): Boolean =
    isA(tpe, classOf[(_, _, _)]) && hasTypeArg(tpe, 2)(isA(_, classOf[Iterable[_]]))

  private def classOfType(tpe: JavaType): Class[_] = JavaTypes.rawClass(tpe)

  private[bankconnectors] def requiredFieldCheck(value: AnyRef, returnType: JavaType): RequiredFieldCheck = {
    value match {
      // when method return one of Unit, null, EmptyBox, None, empty Array, empty collection,
      // don't validate fields.
      // BoxedUnit, not `Unit`: the old spelling matched the Unit companion object, which
      // reflectively invoking a Unit-returning connector method never produces, so this arm
      // never fired. () cannot be matched against an AnyRef scrutinee, and the boxed value is
      // what actually arrives here.
      case _: scala.runtime.BoxedUnit | null => NoRequiredFieldCheck
      case (_: EmptyBox, Some(_:CallContext) | None) => NoRequiredFieldCheck
      case _:EmptyBox | None |  Array() => NoRequiredFieldCheck
      case n : Iterable[_] if n.isEmpty => NoRequiredFieldCheck

      // all the follow return value need do validation of requied fields.
      // ArrayBuffer used to be listed here beside GenTraversableOnce; it is an Iterable, so it is
      // covered by the arm below and naming it separately only read as a deliberate special case.
      case coll @(_:Array[_] | _: Iterable[_]) =>
        RequiredFieldsOf(value, List(coll -> classOfType(typeArg(returnType, 0))), None, resultIsBox = false)

      case Full((coll: Iterable[_], cc: Option[_]))
        if coll.nonEmpty && isBoxOfPairWithCallContext(returnType) =>
        RequiredFieldsOf(value, List(coll -> classOfType(typeArg(returnType, 0, 0, 0))), cc.asInstanceOf[Option[CallContext]], resultIsBox = true)

      case Full((v, cc: Option[_]))
        if isBoxOfPairWithCallContext(returnType) =>
        RequiredFieldsOf(value, List(v -> classOfType(typeArg(returnType, 0, 0))), cc.asInstanceOf[Option[CallContext]], resultIsBox = true)

      case Full((v1, v2)) =>
        RequiredFieldsOf(value, List(v1 -> classOfType(typeArg(returnType, 0, 0)), v2 -> classOfType(typeArg(returnType, 0, 1))), None, resultIsBox = true)

      // return type is: Box[List[(ProductCollectionItem, Product, List[ProductAttribute])]]
      case Full(coll: Iterable[_])
        if coll.nonEmpty && hasTypeArg(returnType, 0)(it => hasTypeArg(it, 0)(isTripleEndingWithIterable)) =>
        val collTuple = coll.asInstanceOf[Iterable[(_, _, _)]]
        RequiredFieldsOf(value, List(
          collTuple.map(_._1) -> classOfType(typeArg(returnType, 0, 0, 0)),
          collTuple.map(_._2) -> classOfType(typeArg(returnType, 0, 0, 1)),
          collTuple.map(_._3) -> classOfType(typeArg(returnType, 0, 0, 2, 0))
        ), None, resultIsBox = true)

      case Full(coll: Iterable[_]) if coll.nonEmpty =>
        RequiredFieldsOf(value, List(coll -> classOfType(typeArg(returnType, 0, 0))), None, resultIsBox = true)

      case Full(v) =>
        RequiredFieldsOf(value, List(v -> classOfType(typeArg(returnType, 0))), None, resultIsBox = true)

      // the value of an OBPReturnType future: (Box[T], Option[CallContext])
      case (f @Full(v), cc: Option[_])
        if isPairOfBoxAndCallContext(returnType) || isA(returnType, classOf[Box[_]]) =>
        val elementType = if (isPairOfBoxAndCallContext(returnType)) typeArg(returnType, 0, 0) else typeArg(returnType, 0)
        RequiredFieldsOf(f, List(v -> classOfType(elementType)), cc.asInstanceOf[Option[CallContext]], resultIsBox = true, pairWithCallContext = Some(cc))

      case (v, cc: Option[_])
        if isPairWithSomeCallContext(returnType) || isPairOfValueAndCallContext(returnType) || !isA(returnType, classOf[(_, _)]) =>
        val elementType =
          if (isPairWithSomeCallContext(returnType) || isPairOfValueAndCallContext(returnType)) typeArg(returnType, 0) else returnType
        RequiredFieldsOf(value, List(v -> classOfType(elementType)), cc.asInstanceOf[Option[CallContext]], resultIsBox = false)

      case future: Future[_]  =>
        RequiredFieldsInFuture(future, typeArg(returnType, 0))

      case _ => RequiredFieldsOf(value, List(value -> classOfType(returnType)), None, resultIsBox = false)
    }
  }

  private def validateRequiredFields(value: AnyRef, returnType: JavaType, apiVersion: ApiVersion): AnyRef =
    requiredFieldCheck(value, returnType) match {
      case NoRequiredFieldCheck => value
      case RequiredFieldsInFuture(future, valueType) =>
        future.map(v => validateRequiredFields(v.asInstanceOf[AnyRef], valueType, apiVersion))
      case RequiredFieldsOf(origin, valueAndClass, cc, resultIsBox, pairWithCallContext) =>
        val result = validateMultiple(origin, apiVersion, cc, resultIsBox)(valueAndClass: _*)
        pairWithCallContext.map(result -> _).getOrElse(result)
    }

  private def validateMultiple(originValue: AnyRef,
                               apiVersion: ApiVersion,
                               cc: Option[CallContext],
                               resultIsBox: Boolean)(valueAndClass: (Any, Class[_])*): AnyRef = {
    val (lefts, _) = valueAndClass
      .map(it => Helper.getRequiredFieldInfo(it._2).validate(it._1, apiVersion))
      .classify(_.isLeft)

    if(lefts.isEmpty) { // all validation passed
      originValue
    } else {
      val missingFields = lefts.collect { case Left(fields) => fields }.flatten
      val value = missingFieldsToFailure(missingFields, cc)
      if(resultIsBox) value else fullBoxOrException(value)
    }
  }


  private def missingFieldsToFailure(missingFields: Seq[String], cc: Option[CallContext] = None): ParamFailure[APIFailureNewStyle] = {
    val message = missingFields.map(it => s"data.$it")
                .mkString(s"INTERNAL-$InvalidConnectorResponseForMissingRequiredValues The missing fields: [", ", ", "]")
    logger.error(message)
    ParamFailure(message, Empty, Empty, APIFailureNewStyle(message, 400, cc.map(_.toLight)))
  }

  /**
   * Extract key parameters (bankId, accountId) from connector method args as a compact JSON string.
   * Max 1024 characters to fit in the DB field.
   */
  private def extractKeyParams(args: Array[AnyRef]): String = {
    try {
      val params = scala.collection.mutable.Map[String, String]()
      args.foreach {
        case bankId: BankId => params("bankId") = bankId.value
        case accountId: AccountId => params("accountId") = accountId.value
        case _ => // skip other types
      }
      if (params.isEmpty) ""
      else {
        val json = params.map { case (k, v) => s""""$k":"$v"""" }.mkString("{", ",", "}")
        if (json.length > 1024) json.substring(0, 1024) else json
      }
    } catch {
      case _: Throwable => ""
    }
  }

  /**
   * Serialize method arguments to a JSON string for connector trace.
   * Filters out CallContext to avoid capturing session data.
   */
  private[bankconnectors] def serializeOutboundArgs(method: Method, args: Array[AnyRef]): String = {
    // these calls carry passwords or one-time passcodes, so keep them out of traces
    val methodName = method.getName
    if (Set("checkExternalUserCredentials", "sendCustomerNotification", "checkAnswer").contains(methodName) ||
        methodName.startsWith("validateChallengeAnswer")) return "(not recorded)"
    try {
      val paramNames = method.getParameters.map(_.getName)
      val filtered = paramNames.zip(args).filterNot {
        case (_, v) => v.isInstanceOf[Option[_]] && v.asInstanceOf[Option[_]].exists(_.isInstanceOf[CallContext])
        case _ => false
      }.filterNot {
        case (_, v) => v.isInstanceOf[CallContext]
        case _ => false
      }
      filtered.map { case (name, value) =>
        s"$name=${Option(value).map(_.toString).getOrElse("null")}"
      }.mkString(", ")
    } catch {
      case e: Throwable => s"Failed to serialize args: ${e.getMessage}"
    }
  }

  /**
   * Serialize the result of a connector call for connector trace.
   * Extracts data from Box[(T, Option[CallContext])] tuples, filtering out CallContext.
   */
  private def serializeInboundResult(result: scala.util.Try[Any]): String = {
    try {
      val value = result match {
        case TrySuccess(Full((data, Some(_: CallContext)))) => data
        case TrySuccess(Full((data, None))) => data
        case TrySuccess(Full(data)) => data
        case TrySuccess((data, Some(_: CallContext))) => data
        case TrySuccess((data, None)) => data
        case TrySuccess(data) => data
        case TryFailure(e) => s"Exception: ${e.getMessage}"
      }
      Option(value).map(_.toString).getOrElse("null")
    } catch {
      case e: Throwable => s"Failed to serialize result: ${e.getMessage}"
    }
  }

  /**
   * Extract userId, httpVerb, and url from the CallContext found in method args.
   */
  private def extractCallContextInfo(args: Array[AnyRef]): (String, String, String) = {
    try {
      val cc: Option[CallContext] = args.collectFirst {
        case Some(cc: CallContext) => cc
        case Full(cc: CallContext) => cc
      }
      cc match {
        case Some(callContext) =>
          val userId = callContext.user.map(_.userId).getOrElse("")
          val httpVerb = callContext.verb
          val apiUrl = callContext.url
          (userId, httpVerb, apiUrl)
        case None => ("", "", "")
      }
    } catch {
      case _: Throwable => ("", "", "")
    }
  }

  /**
   * Extract bankId from method args for connector trace.
   */
  private def extractBankIdFromArgs(args: Array[AnyRef]): String = {
    try {
      args.collectFirst {
        case bankId: BankId => bankId.value
      }.getOrElse {
        // Try nested search
        args.toStream.map(findBankIdIn(_)).find(_.isDefined).flatten.getOrElse("")
      }
    } catch {
      case _: Throwable => ""
    }
  }

  /**
   * Check if a connector result value represents a failure (Failure or Empty Box).
   */
  private def isFailureBox(value: Any): Boolean = value match {
    case _: EmptyBox => true
    case (_: EmptyBox, _) => true
    case _ => false
  }
}

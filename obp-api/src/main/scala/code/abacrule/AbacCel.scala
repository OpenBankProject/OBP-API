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

package code.abacrule

import code.abacrule.AbacRuleEngine.AbacRuleFunction
import code.api.util.CallContext
import code.entitlement.Entitlement
import code.util.Helper.MdcLoggable
import com.google.common.collect.{ImmutableCollection, ImmutableList, ImmutableSet}
import com.google.protobuf.{NullValue, Timestamp}
import com.openbankproject.commons.model._
import dev.cel.bundle.{Cel, CelFactory}
import dev.cel.common.ast.{CelConstant, CelExpr}
import dev.cel.common.types.{CelType, CelTypeProvider, ListType, SimpleType, StructType}
import dev.cel.common.{CelAbstractSyntaxTree, CelOptions, CelValidationResult}
import dev.cel.optimizer.CelOptimizerFactory
import dev.cel.optimizer.optimizers.ConstantFoldingOptimizer
import dev.cel.parser.CelStandardMacro
import dev.cel.runtime.CelRuntime
import net.liftweb.common.{Box, Failure, Full}
import net.liftweb.util.Helpers.tryo

import java.util.{Date, Optional}
import scala.jdk.CollectionConverters._
import scala.util.Try

/**
 * ABAC rules written in CEL (Common Expression Language, https://cel.dev).
 *
 * A CEL rule sees a documented view of the data, not OBP's internal classes: the variables in `variables`, whose
 * fields are listed in `objectTypes`. The view is checked when a rule is saved, so a misspelt field, a comparison of
 * text with a number, or a rule that does not give true or false is refused with its line and column.
 *
 * Conventions a rule writer needs to know:
 *  - An object that is not part of the request (for example `account` when no account was given) is null, so a rule
 *    checks `account != null` first. Lists are empty instead.
 *  - A field that has no value (for example a transaction's `finishDate` before it finishes) is left out, so a rule
 *    checks `has(transaction.finishDate)` first.
 *  - Amounts of money are numbers with up to 15 significant digits. They can be compared with any number, such as
 *    `transaction.amount > 10000`. Arithmetic on them can round, so a rule compares rather than adds them up.
 *  - Dates are timestamps, compared with `timestamp("2026-01-01T00:00:00Z")`.
 *  - Reading a field of a null object, or a field that is left out, is an error. An error always denies access.
 *
 * A compiled rule is wrapped as an AbacRuleFunction, the same function type a Scala rule compiles to, so caching,
 * execution and the permissiveness checks in AbacRuleEngine treat both languages alike.
 */
object AbacCel extends MdcLoggable {

  /** One field of an object a CEL rule can read. `typeName` is how the type is shown in the documentation. */
  case class CelField(name: String, celType: CelType, typeName: String, description: String)

  /** One kind of object a CEL rule can read, such as User or Account. */
  case class CelObjectType(name: String, description: String, fields: List[CelField]) {
    lazy val structType: StructType = {
      val fieldTypes: Map[String, CelType] = fields.map(field => field.name -> field.celType).toMap
      StructType.create(name, ImmutableSet.copyOf(fields.map(_.name).asJava), (fieldName: String) => Optional.ofNullable(fieldTypes.getOrElse(fieldName, null)))
    }
  }

  /** One variable a CEL rule can use. `alwaysPresent` is false for objects that are null when the request has none. */
  case class CelVariable(name: String, celType: CelType, typeName: String, description: String, alwaysPresent: Boolean, category: String)

  private def text(name: String, description: String) = CelField(name, SimpleType.STRING, "string", description)
  private def number(name: String, description: String) = CelField(name, SimpleType.DOUBLE, "double", description)
  private def wholeNumber(name: String, description: String) = CelField(name, SimpleType.INT, "int", description)
  private def trueOrFalse(name: String, description: String) = CelField(name, SimpleType.BOOL, "bool", description)
  private def date(name: String, description: String) = CelField(name, SimpleType.TIMESTAMP, "timestamp", description)

  val routingType = CelObjectType("Routing", "A routing of a bank or account, such as an IBAN", List(
    text("scheme", "The routing scheme, for example IBAN or BIC"),
    text("address", "The routing address")
  ))

  val userType = CelObjectType("User", "A user of the API", List(
    text("userId", "The user's ID"),
    text("emailAddress", "The user's email address"),
    text("name", "The user's name"),
    text("provider", "The identity provider that authenticated the user"),
    text("idGivenByProvider", "The user's ID at the identity provider (the username)"),
    text("createdByConsentId", "The ID of the consent that created the user. Left out when a consent did not create the user"),
    trueOrFalse("isConsentUser", "True when a consent created the user"),
    trueOrFalse("isDeleted", "True when the user is deleted")
  ))

  val bankType = CelObjectType("Bank", "A bank", List(
    text("bankId", "The bank's ID"),
    text("shortName", "The bank's short name"),
    text("fullName", "The bank's full name"),
    text("logoUrl", "The bank's logo URL"),
    text("websiteUrl", "The bank's website URL"),
    text("bankRoutingScheme", "The scheme of the bank's main routing"),
    text("bankRoutingAddress", "The address of the bank's main routing")
  ))

  val accountType = CelObjectType("Account", "A bank account", List(
    text("accountId", "The account's ID"),
    text("bankId", "The ID of the account's bank"),
    text("accountType", "The account type, for example CURRENT"),
    number("balance", "The account balance"),
    text("currency", "The account currency (ISO 4217)"),
    text("name", "The account name"),
    text("label", "The account label"),
    text("number", "The account number"),
    text("branchId", "The ID of the account's branch"),
    date("lastUpdate", "When the account's transactions were last refreshed"),
    CelField("accountRoutings", ListType.create(routingType.structType), "list(Routing)", "The account's routings, such as an IBAN")
  ))

  val transactionType = CelObjectType("Transaction", "A transaction on an account", List(
    text("transactionId", "The transaction's ID"),
    text("uuid", "The transaction's universally unique ID"),
    text("bankId", "The ID of the bank of the account the transaction is on"),
    text("accountId", "The ID of the account the transaction is on"),
    text("transactionType", "The transaction type, for example a cash withdrawal"),
    number("amount", "The transaction amount"),
    text("currency", "The transaction currency (ISO 4217)"),
    text("description", "The label the bank gave the transaction. Left out when there is none"),
    date("startDate", "When the transaction was started"),
    date("finishDate", "When the money finished moving. Left out until then"),
    number("balance", "The account balance after the transaction"),
    text("status", "The transaction status. Left out when there is none")
  ))

  val transactionRequestType = CelObjectType("TransactionRequest", "A request to make a transaction", List(
    text("transactionRequestId", "The transaction request's ID"),
    text("transactionRequestType", "The transaction request type, for example SEPA or COUNTERPARTY"),
    text("status", "The transaction request status, for example INITIATED or COMPLETED"),
    number("amount", "The amount to pay. Left out when it is not a number"),
    text("currency", "The currency of the amount to pay (ISO 4217)"),
    text("description", "The description given with the request"),
    text("fromBankId", "The ID of the bank of the paying account"),
    text("fromAccountId", "The ID of the paying account"),
    text("counterpartyId", "The ID of the counterparty paid. Left out when there is none"),
    number("chargeAmount", "The charge for the request. Left out when it is not a number"),
    text("chargeCurrency", "The currency of the charge"),
    text("chargeSummary", "A summary of the charge"),
    date("startDate", "When the request was made"),
    date("endDate", "When the request ended")
  ))

  val customerType = CelObjectType("Customer", "A customer of a bank", List(
    text("customerId", "The customer's ID"),
    text("bankId", "The ID of the customer's bank"),
    text("number", "The customer number the bank gave"),
    text("legalName", "The customer's legal name"),
    text("mobileNumber", "The customer's mobile number"),
    text("email", "The customer's email address"),
    date("dateOfBirth", "The customer's date of birth. Left out when it is not known"),
    text("relationshipStatus", "The customer's relationship status"),
    wholeNumber("dependents", "The customer's number of dependents. Left out when it is not known"),
    text("highestEducationAttained", "The customer's highest education"),
    text("employmentStatus", "The customer's employment status"),
    trueOrFalse("kycStatus", "True when the customer passed Know Your Customer checks. Left out when it is not known"),
    text("title", "The customer's title"),
    text("branchId", "The ID of the customer's branch"),
    text("customerType", "INDIVIDUAL, CORPORATE or SUBSIDIARY. Left out when it is not known"),
    text("parentCustomerId", "The customer ID of the parent customer. Left out when there is none")
  ))

  val attributeType = CelObjectType("Attribute", "An attribute of a user, bank, account, transaction, transaction request or customer", List(
    text("name", "The attribute name"),
    text("value", "The attribute value"),
    text("attributeType", "The attribute type, for example STRING or INTEGER")
  ))

  val authContextType = CelObjectType("AuthContext", "One item of a user's auth context", List(
    text("key", "The auth context key"),
    text("value", "The auth context value"),
    text("consumerId", "The consumer ID of the app that added it")
  ))

  val entitlementType = CelObjectType("Entitlement", "A role granted to a user (an entitlement)", List(
    text("entitlementId", "The entitlement's ID"),
    text("roleName", "The role name, for example CanCreateAccount"),
    text("bankId", "The bank the role is for. Empty for a role that is not for one bank"),
    text("userId", "The ID of the user the role is granted to")
  ))

  val callContextType = CelObjectType("CallContext", "The API call being checked", List(
    text("correlationId", "The correlation ID of the call"),
    text("url", "The URL called"),
    text("verb", "The HTTP verb, for example GET or POST"),
    text("ipAddress", "The IP address of the caller"),
    text("userAgent", "The User-Agent header of the call. Left out when there is none"),
    text("implementedInVersion", "The API version of the endpoint called"),
    text("operationId", "The operation ID of the endpoint called. Left out when there is none"),
    text("consumerId", "The consumer ID of the app that made the call. Left out when there is none"),
    date("startTime", "When the call started. Left out when it is not known")
  ))

  val objectTypes: List[CelObjectType] = List(userType, bankType, accountType, transactionType, transactionRequestType,
    customerType, attributeType, authContextType, entitlementType, callContextType, routingType)

  private def attributes(category: String, name: String, owner: String, alwaysPresent: Boolean = false) =
    CelVariable(name, ListType.create(attributeType.structType), "list(Attribute)", s"Attributes of $owner. Empty when there are none", alwaysPresent, category)

  val variables: List[CelVariable] = List(
    CelVariable("authenticatedUser", userType.structType, "User", "The user who is logged in. Never null", alwaysPresent = true, "User"),
    attributes("User", "authenticatedUserAttributes", "the authenticated user (non-personal attributes only)", alwaysPresent = true),
    CelVariable("authenticatedUserAuthContext", ListType.create(authContextType.structType), "list(AuthContext)", "The auth context of the authenticated user", alwaysPresent = true, "User"),
    CelVariable("authenticatedUserEntitlements", ListType.create(entitlementType.structType), "list(Entitlement)", "The roles of the authenticated user", alwaysPresent = true, "User"),
    CelVariable("onBehalfOfUser", userType.structType, "User", "The user the authenticated user acts for. Null when there is none", alwaysPresent = false, "User"),
    attributes("User", "onBehalfOfUserAttributes", "the on-behalf-of user"),
    CelVariable("onBehalfOfUserAuthContext", ListType.create(authContextType.structType), "list(AuthContext)", "The auth context of the on-behalf-of user", alwaysPresent = false, "User"),
    CelVariable("onBehalfOfUserEntitlements", ListType.create(entitlementType.structType), "list(Entitlement)", "The roles of the on-behalf-of user", alwaysPresent = false, "User"),
    CelVariable("user", userType.structType, "User", "The user the rule is checked for. Null when the request names none", alwaysPresent = false, "User"),
    attributes("User", "userAttributes", "that user"),
    CelVariable("bank", bankType.structType, "Bank", "The bank of the request. Null when there is none", alwaysPresent = false, "Bank"),
    attributes("Bank", "bankAttributes", "the bank"),
    CelVariable("account", accountType.structType, "Account", "The account of the request. Null when there is none", alwaysPresent = false, "Account"),
    attributes("Account", "accountAttributes", "the account"),
    CelVariable("transaction", transactionType.structType, "Transaction", "The transaction of the request. Null when there is none", alwaysPresent = false, "Transaction"),
    attributes("Transaction", "transactionAttributes", "the transaction"),
    CelVariable("transactionRequest", transactionRequestType.structType, "TransactionRequest", "The transaction request of the request. Null when there is none", alwaysPresent = false, "TransactionRequest"),
    attributes("TransactionRequest", "transactionRequestAttributes", "the transaction request"),
    CelVariable("customer", customerType.structType, "Customer", "The customer of the request. Null when there is none", alwaysPresent = false, "Customer"),
    attributes("Customer", "customerAttributes", "the customer"),
    CelVariable("callContext", callContextType.structType, "CallContext", "The API call being checked. Null when the rule is checked outside an API call", alwaysPresent = false, "Context")
  )

  /** Examples for the documentation, as (rule name, policy, rule code, description). Each is checked by AbacCelTest. */
  val examples: List[(String, String, String, String)] = List(
    ("Branch staff read current accounts of their branch", "account-access",
      """authenticatedUserEntitlements.exists(e, e.roleName == "CanReadAccountsAtOneBank") && account != null && account.accountType == "CURRENT" && authenticatedUserAttributes.exists(ua, ua.name == "branch" && accountAttributes.exists(aa, aa.name == "branch" && aa.value == ua.value))""",
      "Allow users with the CanReadAccountsAtOneBank role to read current accounts whose branch attribute matches their own"),
    ("Internal network review of large transactions", "transaction-access",
      """callContext != null && callContext.ipAddress.startsWith("10.") && authenticatedUserEntitlements.exists(e, e.roleName == "CanReadTransactionsAtOneBank") && transaction != null && transaction.amount > 10000""",
      "Allow users with the CanReadTransactionsAtOneBank role, on the internal network, to review transactions over 10,000"),
    ("Assistant views gold and platinum accounts for their manager", "account-access",
      """onBehalfOfUser != null && onBehalfOfUserEntitlements.exists(e, e.roleName == "CanReadAccountsAtOneBank") && authenticatedUserAttributes.exists(a, a.name == "assistant_of" && a.value == onBehalfOfUser.userId) && accountAttributes.exists(aa, aa.name == "tier" && aa.value in ["gold", "platinum"])""",
      "Allow an assistant acting for a user with the CanReadAccountsAtOneBank role to view gold and platinum accounts"),
    ("Fraud analyst reads high-risk transactions that are not completed", "transaction-access",
      """authenticatedUserEntitlements.exists(e, e.roleName == "CanReadTransactionsAtOneBank") && transactionAttributes.exists(ta, ta.name == "risk_score" && int(ta.value) >= 75) && transaction != null && (!has(transaction.status) || transaction.status != "COMPLETED")""",
      "Allow users with the CanReadTransactionsAtOneBank role to read transactions with a risk score of 75 or more that are not completed")
  )

  private val celOptions: CelOptions = CelOptions.current()
    // Lets `transaction.amount > 10000` compare a double with an int
    .enableHeterogeneousNumericComparisons(true)
    // Each exists/all/filter/map over a list stops after this many items, so a rule cannot run for long
    .comprehensionMaxIterations(10000)
    .build()

  private val typeProvider: CelTypeProvider = new CelTypeProvider {
    private val celTypes: ImmutableList[CelType] = ImmutableList.copyOf(objectTypes.map(t => t.structType: CelType).asJava)
    override def types(): ImmutableCollection[CelType] = celTypes
    override def findType(typeName: String): Optional[CelType] =
      Optional.ofNullable(objectTypes.find(_.name == typeName).map(t => t.structType: CelType).orNull)
  }

  private def environment(resultMustBeBoolean: Boolean): Cel = {
    val builder = CelFactory.standardCelBuilder()
      .setOptions(celOptions)
      .setStandardMacros(CelStandardMacro.STANDARD_MACROS)
      .setTypeProvider(typeProvider)
    variables.foreach(variable => builder.addVar(variable.name, variable.celType))
    if (resultMustBeBoolean) builder.setResultType(SimpleType.BOOL)
    builder.build()
  }

  // Cel objects cannot be changed once built, and are safe to share between threads
  private lazy val cel: Cel = environment(resultMustBeBoolean = true)

  // Constant folding works on parts of a rule, which are not all true or false, so it gets an environment without the result type
  private lazy val constantFolder = CelOptimizerFactory.standardCelOptimizerBuilder(environment(resultMustBeBoolean = false))
    .addAstOptimizers(ConstantFoldingOptimizer.getInstance())
    .build()

  /** The errors of a failed parse or check, one per line with the position and the place in the rule marked. */
  private def errorsOf(result: CelValidationResult): String = result.getErrorString

  /**
   * Parse and check a rule. A failure message starts with "Syntax error", "Field reference not found" or
   * "Type mismatch", the words the validate endpoint uses to name the kind of error.
   */
  def check(ruleCode: String): Box[CelAbstractSyntaxTree] = {
    val parsed = cel.parse(ruleCode)
    if (parsed.hasError) Failure(s"Syntax error in the CEL rule: ${errorsOf(parsed)}")
    else {
      val checked = cel.check(parsed.getAst)
      if (!checked.hasError) Full(checked.getAst)
      else {
        val errors = errorsOf(checked)
        val lowerCaseErrors = errors.toLowerCase
        if (lowerCaseErrors.contains("undeclared reference") || lowerCaseErrors.contains("undefined field"))
          Failure(s"Field reference not found in the CEL rule: $errors")
        else if (lowerCaseErrors.contains("expected type") || lowerCaseErrors.contains("no matching overload"))
          Failure(s"Type mismatch in the CEL rule: $errors")
        else Failure(s"The CEL rule is not valid: $errors")
      }
    }
  }

  /**
   * True when the rule gives true whatever the data, for example `true`, `1 == 1` or `account.balance < 0 || true`.
   * The rule's constant parts are worked out first, so a rule that always gives true becomes the constant `true`.
   */
  def isAlwaysTrue(ast: CelAbstractSyntaxTree): Boolean =
    Try(constantFolder.optimize(ast).getExpr).toOption.exists { folded =>
      folded.getKind == CelExpr.ExprKind.Kind.CONSTANT &&
        folded.constant().getKind == CelConstant.Kind.BOOLEAN_VALUE &&
        folded.constant().booleanValue()
    }

  /** Compile a checked rule into the function type every ABAC rule compiles to. An evaluation error is thrown, and denies access. */
  def compile(ruleCode: String): Box[AbacRuleFunction] =
    check(ruleCode).flatMap { ast =>
      tryo(cel.createProgram(ast)).map(program => asRuleFunction(program))
    }

  private def asRuleFunction(program: CelRuntime.Program): AbacRuleFunction = {
    (authenticatedUser: User, authenticatedUserAttributes: List[UserAttributeTrait], authenticatedUserAuthContext: List[UserAuthContext], authenticatedUserEntitlements: List[Entitlement],
     onBehalfOfUserOpt: Option[User], onBehalfOfUserAttributes: List[UserAttributeTrait], onBehalfOfUserAuthContext: List[UserAuthContext], onBehalfOfUserEntitlements: List[Entitlement],
     userOpt: Option[User], userAttributes: List[UserAttributeTrait], bankOpt: Option[Bank], bankAttributes: List[BankAttributeTrait],
     accountOpt: Option[BankAccount], accountAttributes: List[AccountAttribute], transactionOpt: Option[Transaction], transactionAttributes: List[TransactionAttribute],
     transactionRequestOpt: Option[TransactionRequest], transactionRequestAttributes: List[TransactionRequestAttributeTrait],
     customerOpt: Option[Customer], customerAttributes: List[CustomerAttribute], callContext: Option[CallContext]) => {
      val activation: Map[String, AnyRef] = Map(
        "authenticatedUser" -> userView(authenticatedUser),
        "authenticatedUserAttributes" -> listView(authenticatedUserAttributes)(a => attributeView(a.name, a.value, a.attributeType)),
        "authenticatedUserAuthContext" -> listView(authenticatedUserAuthContext)(authContextView),
        "authenticatedUserEntitlements" -> listView(authenticatedUserEntitlements)(entitlementView),
        "onBehalfOfUser" -> objectView(onBehalfOfUserOpt)(userView),
        "onBehalfOfUserAttributes" -> listView(onBehalfOfUserAttributes)(a => attributeView(a.name, a.value, a.attributeType)),
        "onBehalfOfUserAuthContext" -> listView(onBehalfOfUserAuthContext)(authContextView),
        "onBehalfOfUserEntitlements" -> listView(onBehalfOfUserEntitlements)(entitlementView),
        "user" -> objectView(userOpt)(userView),
        "userAttributes" -> listView(userAttributes)(a => attributeView(a.name, a.value, a.attributeType)),
        "bank" -> objectView(bankOpt)(bankView),
        "bankAttributes" -> listView(bankAttributes)(a => attributeView(a.name, a.value, a.attributeType)),
        "account" -> objectView(accountOpt)(accountView),
        "accountAttributes" -> listView(accountAttributes)(a => attributeView(a.name, a.value, a.attributeType)),
        "transaction" -> objectView(transactionOpt)(transactionView),
        "transactionAttributes" -> listView(transactionAttributes)(a => attributeView(a.name, a.value, a.attributeType)),
        "transactionRequest" -> objectView(transactionRequestOpt)(transactionRequestView),
        "transactionRequestAttributes" -> listView(transactionRequestAttributes)(a => attributeView(a.name, a.value, a.attributeType)),
        "customer" -> objectView(customerOpt)(customerView),
        "customerAttributes" -> listView(customerAttributes)(a => attributeView(a.name, a.value, a.attributeType)),
        "callContext" -> objectView(callContext)(callContextView)
      )
      program.eval(activation.asJava) match {
        case result: java.lang.Boolean => result.booleanValue()
        // The checker only accepts rules that give true or false, so this is a safety net
        case _ => false
      }
    }
  }

  // ─── The view of OBP's objects a rule sees ─────────────────────────────────

  /** Builds one object of the view. A value that is null, None or not usable is left out, so `has()` reports it missing. */
  private class ViewBuilder {
    private val fields = new java.util.HashMap[String, AnyRef]()
    def text(name: String, value: String): ViewBuilder = { if (value != null) fields.put(name, value); this }
    def text(name: String, value: Option[String]): ViewBuilder = { value.filter(_ != null).foreach(fields.put(name, _)); this }
    def number(name: String, value: BigDecimal): ViewBuilder = { if (value != null) fields.put(name, java.lang.Double.valueOf(value.toDouble)); this }
    def numberFromText(name: String, value: String): ViewBuilder = { Option(value).flatMap(v => Try(v.trim.toDouble).toOption).foreach(v => fields.put(name, java.lang.Double.valueOf(v))); this }
    def wholeNumber(name: String, value: java.lang.Integer): ViewBuilder = { if (value != null) fields.put(name, java.lang.Long.valueOf(value.longValue())); this }
    def trueOrFalse(name: String, value: Boolean): ViewBuilder = { fields.put(name, java.lang.Boolean.valueOf(value)); this }
    def trueOrFalse(name: String, value: java.lang.Boolean): ViewBuilder = { if (value != null) fields.put(name, value); this }
    def date(name: String, value: Date): ViewBuilder = { if (value != null) fields.put(name, timestampOf(value)); this }
    def date(name: String, value: Option[Date]): ViewBuilder = { value.filter(_ != null).foreach(d => fields.put(name, timestampOf(d))); this }
    def list(name: String, value: java.util.List[AnyRef]): ViewBuilder = { fields.put(name, value); this }
    def build(): java.util.Map[String, AnyRef] = fields
  }

  private def timestampOf(date: Date): Timestamp = {
    val millis = date.getTime
    Timestamp.newBuilder().setSeconds(Math.floorDiv(millis, 1000L)).setNanos((Math.floorMod(millis, 1000L) * 1000000L).toInt).build()
  }

  /** An object that is not part of the request is CEL's null. */
  private def objectView[T](value: Option[T])(view: T => AnyRef): AnyRef =
    value.filter(_ != null).map(view).getOrElse(NullValue.NULL_VALUE)

  private def listView[T](values: List[T])(view: T => AnyRef): java.util.List[AnyRef] =
    Option(values).getOrElse(Nil).filter(_ != null).map(view).asJava

  private def userView(user: User): AnyRef = new ViewBuilder()
    .text("userId", user.userId).text("emailAddress", user.emailAddress).text("name", user.name)
    .text("provider", user.provider).text("idGivenByProvider", user.idGivenByProvider)
    .text("createdByConsentId", user.createdByConsentId)
    .trueOrFalse("isConsentUser", user.createdByConsentId.exists(_ != null))
    .trueOrFalse("isDeleted", user.isDeleted.getOrElse(false))
    .build()

  private def bankView(bank: Bank): AnyRef = new ViewBuilder()
    .text("bankId", Option(bank.bankId).map(_.value).orNull).text("shortName", bank.shortName).text("fullName", bank.fullName)
    .text("logoUrl", bank.logoUrl).text("websiteUrl", bank.websiteUrl)
    .text("bankRoutingScheme", bank.bankRoutingScheme).text("bankRoutingAddress", bank.bankRoutingAddress)
    .build()

  private def accountView(account: BankAccount): AnyRef = new ViewBuilder()
    .text("accountId", Option(account.accountId).map(_.value).orNull).text("bankId", Option(account.bankId).map(_.value).orNull)
    .text("accountType", account.accountType).number("balance", account.balance).text("currency", account.currency)
    .text("name", account.name).text("label", account.label).text("number", account.number).text("branchId", account.branchId)
    .date("lastUpdate", account.lastUpdate)
    .list("accountRoutings", listView(Option(account.accountRoutings).getOrElse(Nil))(routing => new ViewBuilder().text("scheme", routing.scheme).text("address", routing.address).build()))
    .build()

  private def transactionView(transaction: Transaction): AnyRef = new ViewBuilder()
    .text("transactionId", Option(transaction.id).map(_.value).orNull).text("uuid", transaction.uuid)
    .text("bankId", Option(transaction.thisAccount).flatMap(a => Option(a.bankId)).map(_.value).orNull)
    .text("accountId", Option(transaction.thisAccount).flatMap(a => Option(a.accountId)).map(_.value).orNull)
    .text("transactionType", transaction.transactionType).number("amount", transaction.amount).text("currency", transaction.currency)
    .text("description", transaction.description).date("startDate", transaction.startDate).date("finishDate", transaction.finishDate)
    .number("balance", transaction.balance).text("status", transaction.status)
    .build()

  private def transactionRequestView(transactionRequest: TransactionRequest): AnyRef = {
    val body = Option(transactionRequest.body)
    val amountToPay = body.flatMap(b => Option(b.value))
    val charge = Option(transactionRequest.charge)
    new ViewBuilder()
      .text("transactionRequestId", Option(transactionRequest.id).map(_.value).orNull)
      .text("transactionRequestType", transactionRequest.`type`).text("status", transactionRequest.status)
      .numberFromText("amount", amountToPay.map(_.amount).orNull).text("currency", amountToPay.map(_.currency).orNull)
      .text("description", body.map(_.description).orNull)
      .text("fromBankId", Option(transactionRequest.from).map(_.bank_id).orNull)
      .text("fromAccountId", Option(transactionRequest.from).map(_.account_id).orNull)
      .text("counterpartyId", Option(transactionRequest.counterparty_id).map(_.value).filter(v => v != null && v.nonEmpty))
      .numberFromText("chargeAmount", charge.flatMap(c => Option(c.value)).map(_.amount).orNull)
      .text("chargeCurrency", charge.flatMap(c => Option(c.value)).map(_.currency).orNull)
      .text("chargeSummary", charge.map(_.summary).orNull)
      .date("startDate", transactionRequest.start_date).date("endDate", transactionRequest.end_date)
      .build()
  }

  private def customerView(customer: Customer): AnyRef = new ViewBuilder()
    .text("customerId", customer.customerId).text("bankId", customer.bankId).text("number", customer.number)
    .text("legalName", customer.legalName).text("mobileNumber", customer.mobileNumber).text("email", customer.email)
    .date("dateOfBirth", customer.dateOfBirth).text("relationshipStatus", customer.relationshipStatus)
    .wholeNumber("dependents", customer.dependents).text("highestEducationAttained", customer.highestEducationAttained)
    .text("employmentStatus", customer.employmentStatus).trueOrFalse("kycStatus", customer.kycStatus)
    .text("title", customer.title).text("branchId", customer.branchId)
    .text("customerType", customer.customerType).text("parentCustomerId", customer.parentCustomerId)
    .build()

  private def attributeView(name: String, value: String, attributeType: Any): AnyRef = new ViewBuilder()
    .text("name", name).text("value", value).text("attributeType", Option(attributeType).map(_.toString).orNull)
    .build()

  private def authContextView(authContext: UserAuthContext): AnyRef = new ViewBuilder()
    .text("key", authContext.key).text("value", authContext.value).text("consumerId", authContext.consumerId)
    .build()

  private def entitlementView(entitlement: Entitlement): AnyRef = new ViewBuilder()
    .text("entitlementId", entitlement.entitlementId).text("roleName", entitlement.roleName)
    .text("bankId", entitlement.bankId).text("userId", entitlement.userId)
    .build()

  private def callContextView(callContext: CallContext): AnyRef = new ViewBuilder()
    .text("correlationId", callContext.correlationId).text("url", callContext.url).text("verb", callContext.verb)
    .text("ipAddress", callContext.ipAddress)
    .text("userAgent", code.api.util.RequestHeadersUtil.find(Option(callContext.requestHeaders).getOrElse(Nil), "User-Agent").flatMap(_.values.headOption))
    .text("implementedInVersion", callContext.implementedInVersion)
    .text("operationId", callContext.operationId)
    .text("consumerId", callContext.consumer.toOption.flatMap(consumer => Option(consumer.consumerId.get)).filter(_.nonEmpty))
    .date("startTime", callContext.startTime)
    .build()
}

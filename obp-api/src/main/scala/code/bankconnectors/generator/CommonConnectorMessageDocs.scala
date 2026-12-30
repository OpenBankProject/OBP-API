package code.bankconnectors.generator

import code.api.ResourceDocs1_4_0.MessageDocsSwaggerDefinitions
import code.api.util.APIUtil.{AdapterImplementation, MessageDoc, _}
import code.api.util.ExampleValue._
import com.openbankproject.commons.dto._
import com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.SCAStatus
import com.openbankproject.commons.model.enums._
import com.openbankproject.commons.model.{Meta, _}

import java.util.Date
import scala.language.postfixOps

// Message examples shared by the generated connectors, written once, not per connector
trait CommonConnectorMessageDocs {
  //this one import is for implicit convert, don't delete
  import com.openbankproject.commons.model.{AmountOfMoney, CreditLimit, CreditRating, CustomerFaceImage}

  // Each connector sets its own format; the docs are defs, so they read it when called
  def messageFormat: String

  // ConnectorBuilderUtil.buildSharedMessageDocs rewrites the code between these two lines
//---------------- dynamic start -------------------please don't modify this line

  def getAdapterInfoDoc = MessageDoc(
    process = "obp.getAdapterInfo",
    messageFormat = messageFormat,
    description = "Get Adapter Info",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
          OutBoundGetAdapterInfo(MessageDocsSwaggerDefinitions.outboundAdapterCallContext)
    ),
    exampleInboundMessage = (
     InBoundGetAdapterInfo(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= InboundAdapterInfoInternal(errorCode=inboundAdapterInfoInternalErrorCodeExample.value,
      backendMessages=List( InboundStatusMessage(source=sourceExample.value,
      status=inboundStatusMessageStatusExample.value,
      errorCode=inboundStatusMessageErrorCodeExample.value,
      text=inboundStatusMessageTextExample.value,
      duration=Some(BigDecimal(durationExample.value)))),
      name=inboundAdapterInfoInternalNameExample.value,
      version=inboundAdapterInfoInternalVersionExample.value,
      git_commit=inboundAdapterInfoInternalGit_commitExample.value,
      date=inboundAdapterInfoInternalDateExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def validateAndCheckIbanNumberDoc = MessageDoc(
    process = "obp.validateAndCheckIbanNumber",
    messageFormat = messageFormat,
    description = "Validate And Check Iban Number",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundValidateAndCheckIbanNumber(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      iban=ibanExample.value)
    ),
    exampleInboundMessage = (
     InBoundValidateAndCheckIbanNumber(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= IbanChecker(isValid=true,
      details=Some( IbanDetails(bic=bicExample.value,
      bank=bankExample.value,
      branch="string",
      address=addressExample.value,
      city=cityExample.value,
      zip="string",
      phone=phoneExample.value,
      country=countryExample.value,
      countryIso="string",
      sepaCreditTransfer=sepaCreditTransferExample.value,
      sepaDirectDebit=sepaDirectDebitExample.value,
      sepaSddCore=sepaSddCoreExample.value,
      sepaB2b=sepaB2bExample.value,
      sepaCardClearing=sepaCardClearingExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getChallengeThresholdDoc = MessageDoc(
    process = "obp.getChallengeThreshold",
    messageFormat = messageFormat,
    description = "Get Challenge Threshold",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetChallengeThreshold(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=bankIdExample.value,
      accountId=accountIdExample.value,
      viewId=viewIdExample.value,
      transactionRequestType=transactionRequestTypeExample.value,
      currency=currencyExample.value,
      userId=userIdExample.value,
      username=usernameExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetChallengeThreshold(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getChargeLevelDoc = MessageDoc(
    process = "obp.getChargeLevel",
    messageFormat = messageFormat,
    description = "Get Charge Level",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetChargeLevel(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      viewId=ViewId(viewIdExample.value),
      userId=userIdExample.value,
      username=usernameExample.value,
      transactionRequestType=transactionRequestTypeExample.value,
      currency=currencyExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetChargeLevel(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getChargeLevelC2Doc = MessageDoc(
    process = "obp.getChargeLevelC2",
    messageFormat = messageFormat,
    description = "Get Charge Level C2",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetChargeLevelC2(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      viewId=ViewId(viewIdExample.value),
      userId=userIdExample.value,
      username=usernameExample.value,
      transactionRequestType=transactionRequestTypeExample.value,
      currency=currencyExample.value,
      amount=amountExample.value,
      toAccountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      customAttributes=List( CustomAttribute(name=nameExample.value,
      attributeType=com.openbankproject.commons.model.enums.AttributeType.example,
      value=valueExample.value)))
    ),
    exampleInboundMessage = (
     InBoundGetChargeLevelC2(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createChallengeDoc = MessageDoc(
    process = "obp.createChallenge",
    messageFormat = messageFormat,
    description = "Create Challenge",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateChallenge(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      userId=userIdExample.value,
      transactionRequestType=TransactionRequestType(transactionRequestTypeExample.value),
      transactionRequestId=transactionRequestIdExample.value,
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS))
    ),
    exampleInboundMessage = (
     InBoundCreateChallenge(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data="string")
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createChallengesDoc = MessageDoc(
    process = "obp.createChallenges",
    messageFormat = messageFormat,
    description = "Create Challenges",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateChallenges(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      userIds=listExample.value.replace("[","").replace("]","").split(",").toList,
      transactionRequestType=TransactionRequestType(transactionRequestTypeExample.value),
      transactionRequestId=transactionRequestIdExample.value,
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS))
    ),
    exampleInboundMessage = (
     InBoundCreateChallenges(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=listExample.value.replace("[","").replace("]","").split(",").toList)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createChallengesC2Doc = MessageDoc(
    process = "obp.createChallengesC2",
    messageFormat = messageFormat,
    description = "Create Challenges C2",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateChallengesC2(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      userIds=listExample.value.replace("[","").replace("]","").split(",").toList,
      challengeType=com.openbankproject.commons.model.enums.ChallengeType.example,
      transactionRequestId=Some(transactionRequestIdExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      scaStatus=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.example),
      consentId=Some(consentIdExample.value),
      authenticationMethodId=Some("string"))
    ),
    exampleInboundMessage = (
     InBoundCreateChallengesC2(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( ChallengeCommons(challengeId=challengeIdExample.value,
      transactionRequestId=transactionRequestIdExample.value,
      expectedAnswer="string",
      expectedUserId="string",
      salt="string",
      successful=true,
      challengeType=challengeTypeExample.value,
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      scaStatus=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.example),
      authenticationMethodId=Some("string"),
      attemptCounter=123,
      challengePurpose=Some("string"),
      challengeContextHash=Some("string"),
      challengeContextStructure=Some("string"))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createChallengesC3Doc = MessageDoc(
    process = "obp.createChallengesC3",
    messageFormat = messageFormat,
    description = "Create Challenges C3",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateChallengesC3(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      userIds=listExample.value.replace("[","").replace("]","").split(",").toList,
      challengeType=com.openbankproject.commons.model.enums.ChallengeType.example,
      transactionRequestId=Some(transactionRequestIdExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      scaStatus=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.example),
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      authenticationMethodId=Some("string"))
    ),
    exampleInboundMessage = (
     InBoundCreateChallengesC3(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( ChallengeCommons(challengeId=challengeIdExample.value,
      transactionRequestId=transactionRequestIdExample.value,
      expectedAnswer="string",
      expectedUserId="string",
      salt="string",
      successful=true,
      challengeType=challengeTypeExample.value,
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      scaStatus=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.example),
      authenticationMethodId=Some("string"),
      attemptCounter=123,
      challengePurpose=Some("string"),
      challengeContextHash=Some("string"),
      challengeContextStructure=Some("string"))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def validateChallengeAnswerDoc = MessageDoc(
    process = "obp.validateChallengeAnswer",
    messageFormat = messageFormat,
    description = "Validate Challenge Answer",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundValidateChallengeAnswer(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      challengeId=challengeIdExample.value,
      hashOfSuppliedAnswer=hashOfSuppliedAnswerExample.value)
    ),
    exampleInboundMessage = (
     InBoundValidateChallengeAnswer(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def validateChallengeAnswerV2Doc = MessageDoc(
    process = "obp.validateChallengeAnswerV2",
    messageFormat = messageFormat,
    description = "Validate Challenge Answer V2",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundValidateChallengeAnswerV2(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      challengeId=challengeIdExample.value,
      suppliedAnswer=suppliedAnswerExample.value,
      suppliedAnswerType=com.openbankproject.commons.model.enums.SuppliedAnswerType.example)
    ),
    exampleInboundMessage = (
     InBoundValidateChallengeAnswerV2(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def validateChallengeAnswerC2Doc = MessageDoc(
    process = "obp.validateChallengeAnswerC2",
    messageFormat = messageFormat,
    description = "Validate Challenge Answer C2",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundValidateChallengeAnswerC2(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionRequestId=Some(transactionRequestIdExample.value),
      consentId=Some(consentIdExample.value),
      challengeId=challengeIdExample.value,
      hashOfSuppliedAnswer=hashOfSuppliedAnswerExample.value)
    ),
    exampleInboundMessage = (
     InBoundValidateChallengeAnswerC2(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= ChallengeCommons(challengeId=challengeIdExample.value,
      transactionRequestId=transactionRequestIdExample.value,
      expectedAnswer="string",
      expectedUserId="string",
      salt="string",
      successful=true,
      challengeType=challengeTypeExample.value,
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      scaStatus=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.example),
      authenticationMethodId=Some("string"),
      attemptCounter=123,
      challengePurpose=Some("string"),
      challengeContextHash=Some("string"),
      challengeContextStructure=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def validateChallengeAnswerC3Doc = MessageDoc(
    process = "obp.validateChallengeAnswerC3",
    messageFormat = messageFormat,
    description = "Validate Challenge Answer C3",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundValidateChallengeAnswerC3(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionRequestId=Some(transactionRequestIdExample.value),
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      challengeId=challengeIdExample.value,
      hashOfSuppliedAnswer=hashOfSuppliedAnswerExample.value)
    ),
    exampleInboundMessage = (
     InBoundValidateChallengeAnswerC3(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= ChallengeCommons(challengeId=challengeIdExample.value,
      transactionRequestId=transactionRequestIdExample.value,
      expectedAnswer="string",
      expectedUserId="string",
      salt="string",
      successful=true,
      challengeType=challengeTypeExample.value,
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      scaStatus=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.example),
      authenticationMethodId=Some("string"),
      attemptCounter=123,
      challengePurpose=Some("string"),
      challengeContextHash=Some("string"),
      challengeContextStructure=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def validateChallengeAnswerC4Doc = MessageDoc(
    process = "obp.validateChallengeAnswerC4",
    messageFormat = messageFormat,
    description = "Validate Challenge Answer C4",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundValidateChallengeAnswerC4(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionRequestId=Some(transactionRequestIdExample.value),
      consentId=Some(consentIdExample.value),
      challengeId=challengeIdExample.value,
      suppliedAnswer=suppliedAnswerExample.value,
      suppliedAnswerType=com.openbankproject.commons.model.enums.SuppliedAnswerType.example)
    ),
    exampleInboundMessage = (
     InBoundValidateChallengeAnswerC4(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= ChallengeCommons(challengeId=challengeIdExample.value,
      transactionRequestId=transactionRequestIdExample.value,
      expectedAnswer="string",
      expectedUserId="string",
      salt="string",
      successful=true,
      challengeType=challengeTypeExample.value,
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      scaStatus=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.example),
      authenticationMethodId=Some("string"),
      attemptCounter=123,
      challengePurpose=Some("string"),
      challengeContextHash=Some("string"),
      challengeContextStructure=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def validateChallengeAnswerC5Doc = MessageDoc(
    process = "obp.validateChallengeAnswerC5",
    messageFormat = messageFormat,
    description = "Validate Challenge Answer C5",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundValidateChallengeAnswerC5(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionRequestId=Some(transactionRequestIdExample.value),
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      challengeId=challengeIdExample.value,
      suppliedAnswer=suppliedAnswerExample.value,
      suppliedAnswerType=com.openbankproject.commons.model.enums.SuppliedAnswerType.example)
    ),
    exampleInboundMessage = (
     InBoundValidateChallengeAnswerC5(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= ChallengeCommons(challengeId=challengeIdExample.value,
      transactionRequestId=transactionRequestIdExample.value,
      expectedAnswer="string",
      expectedUserId="string",
      salt="string",
      successful=true,
      challengeType=challengeTypeExample.value,
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      scaStatus=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.example),
      authenticationMethodId=Some("string"),
      attemptCounter=123,
      challengePurpose=Some("string"),
      challengeContextHash=Some("string"),
      challengeContextStructure=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getChallengesByTransactionRequestIdDoc = MessageDoc(
    process = "obp.getChallengesByTransactionRequestId",
    messageFormat = messageFormat,
    description = "Get Challenges By Transaction Request Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetChallengesByTransactionRequestId(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionRequestId=transactionRequestIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetChallengesByTransactionRequestId(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( ChallengeCommons(challengeId=challengeIdExample.value,
      transactionRequestId=transactionRequestIdExample.value,
      expectedAnswer="string",
      expectedUserId="string",
      salt="string",
      successful=true,
      challengeType=challengeTypeExample.value,
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      scaStatus=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.example),
      authenticationMethodId=Some("string"),
      attemptCounter=123,
      challengePurpose=Some("string"),
      challengeContextHash=Some("string"),
      challengeContextStructure=Some("string"))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getChallengesByConsentIdDoc = MessageDoc(
    process = "obp.getChallengesByConsentId",
    messageFormat = messageFormat,
    description = "Get Challenges By Consent Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetChallengesByConsentId(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      consentId=consentIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetChallengesByConsentId(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( ChallengeCommons(challengeId=challengeIdExample.value,
      transactionRequestId=transactionRequestIdExample.value,
      expectedAnswer="string",
      expectedUserId="string",
      salt="string",
      successful=true,
      challengeType=challengeTypeExample.value,
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      scaStatus=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.example),
      authenticationMethodId=Some("string"),
      attemptCounter=123,
      challengePurpose=Some("string"),
      challengeContextHash=Some("string"),
      challengeContextStructure=Some("string"))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getChallengesByBasketIdDoc = MessageDoc(
    process = "obp.getChallengesByBasketId",
    messageFormat = messageFormat,
    description = "Get Challenges By Basket Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetChallengesByBasketId(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      basketId=basketIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetChallengesByBasketId(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( ChallengeCommons(challengeId=challengeIdExample.value,
      transactionRequestId=transactionRequestIdExample.value,
      expectedAnswer="string",
      expectedUserId="string",
      salt="string",
      successful=true,
      challengeType=challengeTypeExample.value,
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      scaStatus=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.example),
      authenticationMethodId=Some("string"),
      attemptCounter=123,
      challengePurpose=Some("string"),
      challengeContextHash=Some("string"),
      challengeContextStructure=Some("string"))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getChallengeDoc = MessageDoc(
    process = "obp.getChallenge",
    messageFormat = messageFormat,
    description = "Get Challenge",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetChallenge(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      challengeId=challengeIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetChallenge(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= ChallengeCommons(challengeId=challengeIdExample.value,
      transactionRequestId=transactionRequestIdExample.value,
      expectedAnswer="string",
      expectedUserId="string",
      salt="string",
      successful=true,
      challengeType=challengeTypeExample.value,
      consentId=Some(consentIdExample.value),
      basketId=Some(basketIdExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      scaStatus=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthenticationStatus.example),
      authenticationMethodId=Some("string"),
      attemptCounter=123,
      challengePurpose=Some("string"),
      challengeContextHash=Some("string"),
      challengeContextStructure=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBankDoc = MessageDoc(
    process = "obp.getBank",
    messageFormat = messageFormat,
    description = "Get Bank",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBank(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetBank(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= BankCommons(bankId=BankId(bankIdExample.value),
      shortName=bankShortNameExample.value,
      fullName=bankFullNameExample.value,
      logoUrl=bankLogoUrlExample.value,
      websiteUrl=bankWebsiteUrlExample.value,
      bankRoutingScheme=bankRoutingSchemeExample.value,
      bankRoutingAddress=bankRoutingAddressExample.value,
      swiftBic=bankSwiftBicExample.value,
      nationalIdentifier=bankNationalIdentifierExample.value,
      bankRoutings=List(BankRoutingJson(scheme=bankRoutingSchemeExample.value, address=bankRoutingAddressExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBanksDoc = MessageDoc(
    process = "obp.getBanks",
    messageFormat = messageFormat,
    description = "Get Banks",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
          OutBoundGetBanks(MessageDocsSwaggerDefinitions.outboundAdapterCallContext)
    ),
    exampleInboundMessage = (
     InBoundGetBanks(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( BankCommons(bankId=BankId(bankIdExample.value),
      shortName=bankShortNameExample.value,
      fullName=bankFullNameExample.value,
      logoUrl=bankLogoUrlExample.value,
      websiteUrl=bankWebsiteUrlExample.value,
      bankRoutingScheme=bankRoutingSchemeExample.value,
      bankRoutingAddress=bankRoutingAddressExample.value,
      swiftBic=bankSwiftBicExample.value,
      nationalIdentifier=bankNationalIdentifierExample.value,
      bankRoutings=List(BankRoutingJson(scheme=bankRoutingSchemeExample.value, address=bankRoutingAddressExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBankAccountsForUserDoc = MessageDoc(
    process = "obp.getBankAccountsForUser",
    messageFormat = messageFormat,
    description = "Get Bank Accounts For User",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBankAccountsForUser(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      provider=providerExample.value,
      username=usernameExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetBankAccountsForUser(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( InboundAccountCommons(bankId=bankIdExample.value,
      branchId=branchIdExample.value,
      accountId=accountIdExample.value,
      accountNumber=accountNumberExample.value,
      accountType=accountTypeExample.value,
      balanceAmount=balanceAmountExample.value,
      balanceCurrency=balanceCurrencyExample.value,
      owners=inboundAccountOwnersExample.value.replace("[","").replace("]","").split(",").toList,
      viewsToGenerate=inboundAccountViewsToGenerateExample.value.replace("[","").replace("]","").split(",").toList,
      bankRoutingScheme=bankRoutingSchemeExample.value,
      bankRoutingAddress=bankRoutingAddressExample.value,
      branchRoutingScheme=branchRoutingSchemeExample.value,
      branchRoutingAddress=branchRoutingAddressExample.value,
      accountRoutingScheme=accountRoutingSchemeExample.value,
      accountRoutingAddress=accountRoutingAddressExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def checkExternalUserCredentialsDoc = MessageDoc(
    process = "obp.checkExternalUserCredentials",
    messageFormat = messageFormat,
    description = "Check External User Credentials",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCheckExternalUserCredentials(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      username=usernameExample.value,
      password=passwordExample.value)
    ),
    exampleInboundMessage = (
     InBoundCheckExternalUserCredentials(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= InboundExternalUser(aud=audExample.value,
      exp=expExample.value,
      iat=iatExample.value,
      iss=issExample.value,
      sub=subExample.value,
      azp=Some("string"),
      email=Some(emailExample.value),
      emailVerified=Some(emailVerifiedExample.value),
      name=Some(userNameExample.value),
      userAuthContext=Some(List( BasicUserAuthContext(key=keyExample.value,
      value=valueExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def checkExternalUserExistsDoc = MessageDoc(
    process = "obp.checkExternalUserExists",
    messageFormat = messageFormat,
    description = "Check External User Exists",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCheckExternalUserExists(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      username=usernameExample.value)
    ),
    exampleInboundMessage = (
     InBoundCheckExternalUserExists(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= InboundExternalUser(aud=audExample.value,
      exp=expExample.value,
      iat=iatExample.value,
      iss=issExample.value,
      sub=subExample.value,
      azp=Some("string"),
      email=Some(emailExample.value),
      emailVerified=Some(emailVerifiedExample.value),
      name=Some(userNameExample.value),
      userAuthContext=Some(List( BasicUserAuthContext(key=keyExample.value,
      value=valueExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBankAccountByIbanDoc = MessageDoc(
    process = "obp.getBankAccountByIban",
    messageFormat = messageFormat,
    description = "Get Bank Account By Iban",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBankAccountByIban(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      iban=ibanExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetBankAccountByIban(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBankAccountByRoutingDoc = MessageDoc(
    process = "obp.getBankAccountByRouting",
    messageFormat = messageFormat,
    description = "Get Bank Account By Routing",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBankAccountByRouting(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=Some(BankId(bankIdExample.value)),
      scheme=schemeExample.value,
      address=addressExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetBankAccountByRouting(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBankAccountsDoc = MessageDoc(
    process = "obp.getBankAccounts",
    messageFormat = messageFormat,
    description = "Get Bank Accounts",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBankAccounts(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankIdAccountIds=List( BankIdAccountId(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value))))
    ),
    exampleInboundMessage = (
     InBoundGetBankAccounts(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value))))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBankAccountsBalancesDoc = MessageDoc(
    process = "obp.getBankAccountsBalances",
    messageFormat = messageFormat,
    description = "Get Bank Accounts Balances",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBankAccountsBalances(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankIdAccountIds=List( BankIdAccountId(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value))))
    ),
    exampleInboundMessage = (
     InBoundGetBankAccountsBalances(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= AccountsBalances(accounts=List( AccountBalance(id=idExample.value,
      label=labelExample.value,
      bankId=bankIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      balance= AmountOfMoney(currency=balanceCurrencyExample.value,
      amount=balanceAmountExample.value))),
      overallBalance= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value),
      overallBalanceDate=toDate(overallBalanceDateExample)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBankAccountBalancesDoc = MessageDoc(
    process = "obp.getBankAccountBalances",
    messageFormat = messageFormat,
    description = "Get Bank Account Balances",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBankAccountBalances(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankIdAccountId= BankIdAccountId(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value)))
    ),
    exampleInboundMessage = (
     InBoundGetBankAccountBalances(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= AccountBalances(id=idExample.value,
      label=labelExample.value,
      bankId=bankIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      balances=List( BankAccountBalance(balance= AmountOfMoney(currency=balanceCurrencyExample.value,
      amount=balanceAmountExample.value),
      balanceType=balanceTypeExample.value)),
      overallBalance= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value),
      overallBalanceDate=toDate(overallBalanceDateExample)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCoreBankAccountsDoc = MessageDoc(
    process = "obp.getCoreBankAccounts",
    messageFormat = messageFormat,
    description = "Get Core Bank Accounts",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCoreBankAccounts(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankIdAccountIds=List( BankIdAccountId(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value))))
    ),
    exampleInboundMessage = (
     InBoundGetCoreBankAccounts(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( CoreAccount(id=accountIdExample.value,
      label=labelExample.value,
      bankId=bankIdExample.value,
      accountType=accountTypeExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBankAccountsHeldDoc = MessageDoc(
    process = "obp.getBankAccountsHeld",
    messageFormat = messageFormat,
    description = "Get Bank Accounts Held",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBankAccountsHeld(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankIdAccountIds=List( BankIdAccountId(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value))))
    ),
    exampleInboundMessage = (
     InBoundGetBankAccountsHeld(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( AccountHeld(id=idExample.value,
      label=labelExample.value,
      bankId=bankIdExample.value,
      number=numberExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getAccountsHeldDoc = MessageDoc(
    process = "obp.getAccountsHeld",
    messageFormat = messageFormat,
    description = "Get Accounts Held",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetAccountsHeld(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      user= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))))
    ),
    exampleInboundMessage = (
     InBoundGetAccountsHeld(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( BankIdAccountId(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getAccountsHeldByUserDoc = MessageDoc(
    process = "obp.getAccountsHeldByUser",
    messageFormat = messageFormat,
    description = "Get Accounts Held By User",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetAccountsHeldByUser(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      user= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))))
    ),
    exampleInboundMessage = (
     InBoundGetAccountsHeldByUser(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( BankIdAccountId(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def checkBankAccountExistsDoc = MessageDoc(
    process = "obp.checkBankAccountExists",
    messageFormat = messageFormat,
    description = "Check Bank Account Exists",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCheckBankAccountExists(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundCheckBankAccountExists(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCounterpartyTraitDoc = MessageDoc(
    process = "obp.getCounterpartyTrait",
    messageFormat = messageFormat,
    description = "Get Counterparty Trait",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCounterpartyTrait(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      couterpartyId="string")
    ),
    exampleInboundMessage = (
     InBoundGetCounterpartyTrait(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CounterpartyTraitCommons(createdByUserId=createdByUserIdExample.value,
      name=nameExample.value,
      description=descriptionExample.value,
      currency=currencyExample.value,
      thisBankId=thisBankIdExample.value,
      thisAccountId=thisAccountIdExample.value,
      thisViewId=thisViewIdExample.value,
      counterpartyId=counterpartyIdExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value,
      otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      isBeneficiary=isBeneficiaryExample.value.toBoolean,
      bespoke=List( CounterpartyBespoke(key=keyExample.value,
      value=valueExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCounterpartyByCounterpartyIdDoc = MessageDoc(
    process = "obp.getCounterpartyByCounterpartyId",
    messageFormat = messageFormat,
    description = "Get Counterparty By Counterparty Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCounterpartyByCounterpartyId(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      counterpartyId=CounterpartyId(counterpartyIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetCounterpartyByCounterpartyId(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CounterpartyTraitCommons(createdByUserId=createdByUserIdExample.value,
      name=nameExample.value,
      description=descriptionExample.value,
      currency=currencyExample.value,
      thisBankId=thisBankIdExample.value,
      thisAccountId=thisAccountIdExample.value,
      thisViewId=thisViewIdExample.value,
      counterpartyId=counterpartyIdExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value,
      otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      isBeneficiary=isBeneficiaryExample.value.toBoolean,
      bespoke=List( CounterpartyBespoke(key=keyExample.value,
      value=valueExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCounterpartyByIbanDoc = MessageDoc(
    process = "obp.getCounterpartyByIban",
    messageFormat = messageFormat,
    description = "Get Counterparty By Iban",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCounterpartyByIban(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      iban=ibanExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetCounterpartyByIban(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CounterpartyTraitCommons(createdByUserId=createdByUserIdExample.value,
      name=nameExample.value,
      description=descriptionExample.value,
      currency=currencyExample.value,
      thisBankId=thisBankIdExample.value,
      thisAccountId=thisAccountIdExample.value,
      thisViewId=thisViewIdExample.value,
      counterpartyId=counterpartyIdExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value,
      otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      isBeneficiary=isBeneficiaryExample.value.toBoolean,
      bespoke=List( CounterpartyBespoke(key=keyExample.value,
      value=valueExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCounterpartyByIbanAndBankAccountIdDoc = MessageDoc(
    process = "obp.getCounterpartyByIbanAndBankAccountId",
    messageFormat = messageFormat,
    description = "Get Counterparty By Iban And Bank Account Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCounterpartyByIbanAndBankAccountId(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      iban=ibanExample.value,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetCounterpartyByIbanAndBankAccountId(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CounterpartyTraitCommons(createdByUserId=createdByUserIdExample.value,
      name=nameExample.value,
      description=descriptionExample.value,
      currency=currencyExample.value,
      thisBankId=thisBankIdExample.value,
      thisAccountId=thisAccountIdExample.value,
      thisViewId=thisViewIdExample.value,
      counterpartyId=counterpartyIdExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value,
      otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      isBeneficiary=isBeneficiaryExample.value.toBoolean,
      bespoke=List( CounterpartyBespoke(key=keyExample.value,
      value=valueExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCounterpartiesDoc = MessageDoc(
    process = "obp.getCounterparties",
    messageFormat = messageFormat,
    description = "Get Counterparties",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCounterparties(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      thisBankId=BankId(thisBankIdExample.value),
      thisAccountId=AccountId(thisAccountIdExample.value),
      viewId=ViewId(viewIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetCounterparties(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( CounterpartyTraitCommons(createdByUserId=createdByUserIdExample.value,
      name=nameExample.value,
      description=descriptionExample.value,
      currency=currencyExample.value,
      thisBankId=thisBankIdExample.value,
      thisAccountId=thisAccountIdExample.value,
      thisViewId=thisViewIdExample.value,
      counterpartyId=counterpartyIdExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value,
      otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      isBeneficiary=isBeneficiaryExample.value.toBoolean,
      bespoke=List( CounterpartyBespoke(key=keyExample.value,
      value=valueExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getTransactionsDoc = MessageDoc(
    process = "obp.getTransactions",
    messageFormat = messageFormat,
    description = "Get Transactions",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetTransactions(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      limit=limitExample.value.toInt,
      offset=offsetExample.value.toInt,
      fromDate=outBoundGetTransactionsFromDateExample.value,
      toDate=outBoundGetTransactionsToDateExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetTransactions(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( Transaction(uuid=transactionUuidExample.value,
      id=TransactionId(transactionIdExample.value),
      thisAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      otherAccount= Counterparty(nationalIdentifier=counterpartyNationalIdentifierExample.value,
      kind=counterpartyKindExample.value,
      counterpartyId=counterpartyIdExample.value,
      counterpartyName=counterpartyNameExample.value,
      thisBankId=BankId(thisBankIdExample.value),
      thisAccountId=AccountId(thisAccountIdExample.value),
      otherBankRoutingScheme=counterpartyOtherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=Some(counterpartyOtherBankRoutingAddressExample.value),
      otherAccountRoutingScheme=counterpartyOtherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=Some(counterpartyOtherAccountRoutingAddressExample.value),
      otherAccountProvider=counterpartyOtherAccountProviderExample.value,
      isBeneficiary=isBeneficiaryExample.value.toBoolean),
      transactionType=transactionTypeExample.value,
      amount=BigDecimal(transactionAmountExample.value),
      currency=currencyExample.value,
      description=Some(transactionDescriptionExample.value),
      startDate=toDate(transactionStartDateExample),
      finishDate=Some(toDate(transactionFinishDateExample)),
      balance=BigDecimal(balanceExample.value),
      status=Some(transactionStatusExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getTransactionsCoreDoc = MessageDoc(
    process = "obp.getTransactionsCore",
    messageFormat = messageFormat,
    description = "Get Transactions Core",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetTransactionsCore(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      limit=limitExample.value.toInt,
      offset=offsetExample.value.toInt,
      fromDate=fromDateExample.value,
      toDate=toDateExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetTransactionsCore(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( TransactionCore(id=TransactionId(idExample.value),
      thisAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      otherAccount= CounterpartyCore(kind=kindExample.value,
      counterpartyId=counterpartyIdExample.value,
      counterpartyName=counterpartyNameExample.value,
      thisBankId=BankId(thisBankIdExample.value),
      thisAccountId=AccountId(thisAccountIdExample.value),
      otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=Some(otherBankRoutingAddressExample.value),
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=Some(otherAccountRoutingAddressExample.value),
      otherAccountProvider=otherAccountProviderExample.value,
      isBeneficiary=isBeneficiaryExample.value.toBoolean),
      transactionType=transactionTypeExample.value,
      amount=BigDecimal(amountExample.value),
      currency=currencyExample.value,
      description=Some(descriptionExample.value),
      startDate=toDate(startDateExample),
      finishDate=toDate(finishDateExample),
      balance=BigDecimal(balanceExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getTransactionDoc = MessageDoc(
    process = "obp.getTransaction",
    messageFormat = messageFormat,
    description = "Get Transaction",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetTransaction(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      transactionId=TransactionId(transactionIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetTransaction(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= Transaction(uuid=transactionUuidExample.value,
      id=TransactionId(transactionIdExample.value),
      thisAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      otherAccount= Counterparty(nationalIdentifier=counterpartyNationalIdentifierExample.value,
      kind=counterpartyKindExample.value,
      counterpartyId=counterpartyIdExample.value,
      counterpartyName=counterpartyNameExample.value,
      thisBankId=BankId(thisBankIdExample.value),
      thisAccountId=AccountId(thisAccountIdExample.value),
      otherBankRoutingScheme=counterpartyOtherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=Some(counterpartyOtherBankRoutingAddressExample.value),
      otherAccountRoutingScheme=counterpartyOtherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=Some(counterpartyOtherAccountRoutingAddressExample.value),
      otherAccountProvider=counterpartyOtherAccountProviderExample.value,
      isBeneficiary=isBeneficiaryExample.value.toBoolean),
      transactionType=transactionTypeExample.value,
      amount=BigDecimal(transactionAmountExample.value),
      currency=currencyExample.value,
      description=Some(transactionDescriptionExample.value),
      startDate=toDate(transactionStartDateExample),
      finishDate=Some(toDate(transactionFinishDateExample)),
      balance=BigDecimal(balanceExample.value),
      status=Some(transactionStatusExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getPhysicalCardsForUserDoc = MessageDoc(
    process = "obp.getPhysicalCardsForUser",
    messageFormat = messageFormat,
    description = "Get Physical Cards For User",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetPhysicalCardsForUser(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      user= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))))
    ),
    exampleInboundMessage = (
     InBoundGetPhysicalCardsForUser(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( PhysicalCard(cardId=cardIdExample.value,
      bankId=bankIdExample.value,
      bankCardNumber=bankCardNumberExample.value,
      cardType=cardTypeExample.value,
      nameOnCard=nameOnCardExample.value,
      issueNumber=issueNumberExample.value,
      serialNumber=serialNumberExample.value,
      validFrom=toDate(validFromExample),
      expires=toDate(expiresDateExample),
      enabled=enabledExample.value.toBoolean,
      cancelled=cancelledExample.value.toBoolean,
      onHotList=onHotListExample.value.toBoolean,
      technology=technologyExample.value,
      networks=networksExample.value.replace("[","").replace("]","").split(",").toList,
      allows=List(com.openbankproject.commons.model.CardAction.DEBIT),
      account= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=accountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      replacement=Some( CardReplacementInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.CardReplacementReason.FIRST)),
      pinResets=List( PinResetInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.PinResetReason.FORGOT)),
      collected=Some(CardCollectionInfo(toDate(collectedExample))),
      posted=Some(CardPostedInfo(toDate(postedExample))),
      customerId=customerIdExample.value,
      cvv=Some(cvvExample.value),
      brand=Some(brandExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getPhysicalCardForBankDoc = MessageDoc(
    process = "obp.getPhysicalCardForBank",
    messageFormat = messageFormat,
    description = "Get Physical Card For Bank",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetPhysicalCardForBank(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      cardId=cardIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetPhysicalCardForBank(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= PhysicalCard(cardId=cardIdExample.value,
      bankId=bankIdExample.value,
      bankCardNumber=bankCardNumberExample.value,
      cardType=cardTypeExample.value,
      nameOnCard=nameOnCardExample.value,
      issueNumber=issueNumberExample.value,
      serialNumber=serialNumberExample.value,
      validFrom=toDate(validFromExample),
      expires=toDate(expiresDateExample),
      enabled=enabledExample.value.toBoolean,
      cancelled=cancelledExample.value.toBoolean,
      onHotList=onHotListExample.value.toBoolean,
      technology=technologyExample.value,
      networks=networksExample.value.replace("[","").replace("]","").split(",").toList,
      allows=List(com.openbankproject.commons.model.CardAction.DEBIT),
      account= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=accountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      replacement=Some( CardReplacementInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.CardReplacementReason.FIRST)),
      pinResets=List( PinResetInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.PinResetReason.FORGOT)),
      collected=Some(CardCollectionInfo(toDate(collectedExample))),
      posted=Some(CardPostedInfo(toDate(postedExample))),
      customerId=customerIdExample.value,
      cvv=Some(cvvExample.value),
      brand=Some(brandExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def deletePhysicalCardForBankDoc = MessageDoc(
    process = "obp.deletePhysicalCardForBank",
    messageFormat = messageFormat,
    description = "Delete Physical Card For Bank",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundDeletePhysicalCardForBank(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      cardId=cardIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundDeletePhysicalCardForBank(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getPhysicalCardsForBankDoc = MessageDoc(
    process = "obp.getPhysicalCardsForBank",
    messageFormat = messageFormat,
    description = "Get Physical Cards For Bank",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetPhysicalCardsForBank(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bank= BankCommons(bankId=BankId(bankIdExample.value),
      shortName=bankShortNameExample.value,
      fullName=bankFullNameExample.value,
      logoUrl=bankLogoUrlExample.value,
      websiteUrl=bankWebsiteUrlExample.value,
      bankRoutingScheme=bankRoutingSchemeExample.value,
      bankRoutingAddress=bankRoutingAddressExample.value,
      swiftBic=bankSwiftBicExample.value,
      nationalIdentifier=bankNationalIdentifierExample.value,
      bankRoutings=List(BankRoutingJson(scheme=bankRoutingSchemeExample.value, address=bankRoutingAddressExample.value))),
      user= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))),
      limit=limitExample.value.toInt,
      offset=offsetExample.value.toInt,
      fromDate=fromDateExample.value,
      toDate=toDateExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetPhysicalCardsForBank(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( PhysicalCard(cardId=cardIdExample.value,
      bankId=bankIdExample.value,
      bankCardNumber=bankCardNumberExample.value,
      cardType=cardTypeExample.value,
      nameOnCard=nameOnCardExample.value,
      issueNumber=issueNumberExample.value,
      serialNumber=serialNumberExample.value,
      validFrom=toDate(validFromExample),
      expires=toDate(expiresDateExample),
      enabled=enabledExample.value.toBoolean,
      cancelled=cancelledExample.value.toBoolean,
      onHotList=onHotListExample.value.toBoolean,
      technology=technologyExample.value,
      networks=networksExample.value.replace("[","").replace("]","").split(",").toList,
      allows=List(com.openbankproject.commons.model.CardAction.DEBIT),
      account= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=accountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      replacement=Some( CardReplacementInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.CardReplacementReason.FIRST)),
      pinResets=List( PinResetInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.PinResetReason.FORGOT)),
      collected=Some(CardCollectionInfo(toDate(collectedExample))),
      posted=Some(CardPostedInfo(toDate(postedExample))),
      customerId=customerIdExample.value,
      cvv=Some(cvvExample.value),
      brand=Some(brandExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createPhysicalCardDoc = MessageDoc(
    process = "obp.createPhysicalCard",
    messageFormat = messageFormat,
    description = "Create Physical Card",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreatePhysicalCard(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankCardNumber=bankCardNumberExample.value,
      nameOnCard=nameOnCardExample.value,
      cardType=cardTypeExample.value,
      issueNumber=issueNumberExample.value,
      serialNumber=serialNumberExample.value,
      validFrom=toDate(validFromExample),
      expires=toDate(expiresDateExample),
      enabled=enabledExample.value.toBoolean,
      cancelled=cancelledExample.value.toBoolean,
      onHotList=onHotListExample.value.toBoolean,
      technology=technologyExample.value,
      networks=networksExample.value.replace("[","").replace("]","").split(",").toList,
      allows=allowsExample.value.replace("[","").replace("]","").split(",").toList,
      accountId=accountIdExample.value,
      bankId=bankIdExample.value,
      replacement=Some( CardReplacementInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.CardReplacementReason.FIRST)),
      pinResets=List( PinResetInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.PinResetReason.FORGOT)),
      collected=Some(CardCollectionInfo(toDate(collectedExample))),
      posted=Some(CardPostedInfo(toDate(postedExample))),
      customerId=customerIdExample.value,
      cvv=cvvExample.value,
      brand=brandExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreatePhysicalCard(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= PhysicalCard(cardId=cardIdExample.value,
      bankId=bankIdExample.value,
      bankCardNumber=bankCardNumberExample.value,
      cardType=cardTypeExample.value,
      nameOnCard=nameOnCardExample.value,
      issueNumber=issueNumberExample.value,
      serialNumber=serialNumberExample.value,
      validFrom=toDate(validFromExample),
      expires=toDate(expiresDateExample),
      enabled=enabledExample.value.toBoolean,
      cancelled=cancelledExample.value.toBoolean,
      onHotList=onHotListExample.value.toBoolean,
      technology=technologyExample.value,
      networks=networksExample.value.replace("[","").replace("]","").split(",").toList,
      allows=List(com.openbankproject.commons.model.CardAction.DEBIT),
      account= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=accountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      replacement=Some( CardReplacementInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.CardReplacementReason.FIRST)),
      pinResets=List( PinResetInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.PinResetReason.FORGOT)),
      collected=Some(CardCollectionInfo(toDate(collectedExample))),
      posted=Some(CardPostedInfo(toDate(postedExample))),
      customerId=customerIdExample.value,
      cvv=Some(cvvExample.value),
      brand=Some(brandExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def updatePhysicalCardDoc = MessageDoc(
    process = "obp.updatePhysicalCard",
    messageFormat = messageFormat,
    description = "Update Physical Card",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundUpdatePhysicalCard(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      cardId=cardIdExample.value,
      bankCardNumber=bankCardNumberExample.value,
      nameOnCard=nameOnCardExample.value,
      cardType=cardTypeExample.value,
      issueNumber=issueNumberExample.value,
      serialNumber=serialNumberExample.value,
      validFrom=toDate(validFromExample),
      expires=toDate(expiresDateExample),
      enabled=enabledExample.value.toBoolean,
      cancelled=cancelledExample.value.toBoolean,
      onHotList=onHotListExample.value.toBoolean,
      technology=technologyExample.value,
      networks=networksExample.value.replace("[","").replace("]","").split(",").toList,
      allows=allowsExample.value.replace("[","").replace("]","").split(",").toList,
      accountId=accountIdExample.value,
      bankId=bankIdExample.value,
      replacement=Some( CardReplacementInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.CardReplacementReason.FIRST)),
      pinResets=List( PinResetInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.PinResetReason.FORGOT)),
      collected=Some(CardCollectionInfo(toDate(collectedExample))),
      posted=Some(CardPostedInfo(toDate(postedExample))),
      customerId=customerIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundUpdatePhysicalCard(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= PhysicalCard(cardId=cardIdExample.value,
      bankId=bankIdExample.value,
      bankCardNumber=bankCardNumberExample.value,
      cardType=cardTypeExample.value,
      nameOnCard=nameOnCardExample.value,
      issueNumber=issueNumberExample.value,
      serialNumber=serialNumberExample.value,
      validFrom=toDate(validFromExample),
      expires=toDate(expiresDateExample),
      enabled=enabledExample.value.toBoolean,
      cancelled=cancelledExample.value.toBoolean,
      onHotList=onHotListExample.value.toBoolean,
      technology=technologyExample.value,
      networks=networksExample.value.replace("[","").replace("]","").split(",").toList,
      allows=List(com.openbankproject.commons.model.CardAction.DEBIT),
      account= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=accountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      replacement=Some( CardReplacementInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.CardReplacementReason.FIRST)),
      pinResets=List( PinResetInfo(requestedDate=toDate(requestedDateExample),
      reasonRequested=com.openbankproject.commons.model.PinResetReason.FORGOT)),
      collected=Some(CardCollectionInfo(toDate(collectedExample))),
      posted=Some(CardPostedInfo(toDate(postedExample))),
      customerId=customerIdExample.value,
      cvv=Some(cvvExample.value),
      brand=Some(brandExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def makePaymentv210Doc = MessageDoc(
    process = "obp.makePaymentv210",
    messageFormat = messageFormat,
    description = "Make Paymentv210",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundMakePaymentv210(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      fromAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      toAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      transactionRequestId=TransactionRequestId(transactionRequestIdExample.value),
      transactionRequestCommonBody= TransactionRequestCommonBodyJSONCommons(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      amount=BigDecimal(amountExample.value),
      description=descriptionExample.value,
      transactionRequestType=TransactionRequestType(transactionRequestTypeExample.value),
      chargePolicy=chargePolicyExample.value)
    ),
    exampleInboundMessage = (
     InBoundMakePaymentv210(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=TransactionId(transactionIdExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getChargeValueDoc = MessageDoc(
    process = "obp.getChargeValue",
    messageFormat = messageFormat,
    description = "Get Charge Value",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetChargeValue(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      chargeLevelAmount=BigDecimal("123.321"),
      transactionRequestCommonBodyAmount=BigDecimal("123.321"))
    ),
    exampleInboundMessage = (
     InBoundGetChargeValue(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data="string")
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createTransactionRequestv210Doc = MessageDoc(
    process = "obp.createTransactionRequestv210",
    messageFormat = messageFormat,
    description = "Create Transaction Requestv210",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateTransactionRequestv210(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      initiator= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))),
      viewId=ViewId(viewIdExample.value),
      fromAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      toAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      transactionRequestType=TransactionRequestType(transactionRequestTypeExample.value),
      transactionRequestCommonBody= TransactionRequestCommonBodyJSONCommons(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      detailsPlain="string",
      chargePolicy=chargePolicyExample.value,
      challengeType=Some(challengeTypeExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS))
    ),
    exampleInboundMessage = (
     InBoundCreateTransactionRequestv210(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= TransactionRequest(id=TransactionRequestId(transactionRequestIdExample.value),
      `type`=transactionRequestTypeExample.value,
      from= TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value),
      body= TransactionRequestBodyAllTypes(to_sandbox_tan=Some( TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value)),
      to_sepa=Some(TransactionRequestIban(transactionRequestIban.value)),
      to_counterparty=Some(TransactionRequestCounterpartyId(transactionRequestCounterpartyIdExample.value)),
      to_simple=Some( TransactionRequestSimple(otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value)),
      to_transfer_to_phone=Some( TransactionRequestTransferToPhone(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to=ToAccountTransferToPhone(toExample.value))),
      to_transfer_to_atm=Some( TransactionRequestTransferToAtm(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to= ToAccountTransferToAtm(legal_name="string",
      date_of_birth="string",
      mobile_phone_number="string",
      kyc_document= ToAccountTransferToAtmKycDocument(`type`=typeExample.value,
      number=numberExample.value)))),
      to_transfer_to_account=Some( TransactionRequestTransferToAccount(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      transfer_type="string",
      future_date="string",
      to= ToAccountTransferToAccount(name=nameExample.value,
      bank_code="string",
      branch_number="string",
      account= ToAccountTransferToAccountAccount(number=accountNumberExample.value,
      iban=ibanExample.value)))),
      to_sepa_credit_transfers=Some( SepaCreditTransfers(debtorAccount=PaymentAccount("string"),
      instructedAmount= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      creditorAccount=PaymentAccount("string"),
      creditorName="string")),
      to_agent=Some( TransactionRequestAgentCashWithdrawal(bank_id=bank_idExample.value,
      agent_number="string")),
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      transaction_ids="string",
      status=statusExample.value,
      start_date=toDate(transactionRequestStartDateExample),
      end_date=toDate(transactionRequestEndDateExample),
      challenge= TransactionRequestChallenge(id=challengeIdExample.value,
      allowed_attempts=123,
      challenge_type="string"),
      charge= TransactionRequestCharge(summary=summaryExample.value,
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value)),
      charge_policy="string",
      counterparty_id=CounterpartyId(transactionRequestCounterpartyIdExample.value),
      name=nameExample.value,
      this_bank_id=BankId(bankIdExample.value),
      this_account_id=AccountId(accountIdExample.value),
      this_view_id=ViewId(viewIdExample.value),
      other_account_routing_scheme="string",
      other_account_routing_address="string",
      other_bank_routing_scheme="string",
      other_bank_routing_address="string",
      is_beneficiary=true,
      future_date=Some("string"),
      payment_start_date=Some(toDate(dateExample)),
      payment_end_date=Some(toDate(dateExample)),
      payment_execution_Rule=Some("string"),
      payment_frequency=Some("string"),
      payment_day_of_execution=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createTransactionRequestv400Doc = MessageDoc(
    process = "obp.createTransactionRequestv400",
    messageFormat = messageFormat,
    description = "Create Transaction Requestv400",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateTransactionRequestv400(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      initiator= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))),
      viewId=ViewId(viewIdExample.value),
      fromAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      toAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      transactionRequestType=TransactionRequestType(transactionRequestTypeExample.value),
      transactionRequestCommonBody= TransactionRequestCommonBodyJSONCommons(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      detailsPlain="string",
      chargePolicy=chargePolicyExample.value,
      challengeType=Some(challengeTypeExample.value),
      scaMethod=Some(com.openbankproject.commons.model.enums.StrongCustomerAuthentication.SMS),
      reasons=Some(List( TransactionRequestReason(code=codeExample.value,
      documentNumber=Some(documentNumberExample.value),
      amount=Some(amountExample.value),
      currency=Some(currencyExample.value),
      description=Some(descriptionExample.value)))))
    ),
    exampleInboundMessage = (
     InBoundCreateTransactionRequestv400(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= TransactionRequest(id=TransactionRequestId(transactionRequestIdExample.value),
      `type`=transactionRequestTypeExample.value,
      from= TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value),
      body= TransactionRequestBodyAllTypes(to_sandbox_tan=Some( TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value)),
      to_sepa=Some(TransactionRequestIban(transactionRequestIban.value)),
      to_counterparty=Some(TransactionRequestCounterpartyId(transactionRequestCounterpartyIdExample.value)),
      to_simple=Some( TransactionRequestSimple(otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value)),
      to_transfer_to_phone=Some( TransactionRequestTransferToPhone(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to=ToAccountTransferToPhone(toExample.value))),
      to_transfer_to_atm=Some( TransactionRequestTransferToAtm(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to= ToAccountTransferToAtm(legal_name="string",
      date_of_birth="string",
      mobile_phone_number="string",
      kyc_document= ToAccountTransferToAtmKycDocument(`type`=typeExample.value,
      number=numberExample.value)))),
      to_transfer_to_account=Some( TransactionRequestTransferToAccount(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      transfer_type="string",
      future_date="string",
      to= ToAccountTransferToAccount(name=nameExample.value,
      bank_code="string",
      branch_number="string",
      account= ToAccountTransferToAccountAccount(number=accountNumberExample.value,
      iban=ibanExample.value)))),
      to_sepa_credit_transfers=Some( SepaCreditTransfers(debtorAccount=PaymentAccount("string"),
      instructedAmount= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      creditorAccount=PaymentAccount("string"),
      creditorName="string")),
      to_agent=Some( TransactionRequestAgentCashWithdrawal(bank_id=bank_idExample.value,
      agent_number="string")),
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      transaction_ids="string",
      status=statusExample.value,
      start_date=toDate(transactionRequestStartDateExample),
      end_date=toDate(transactionRequestEndDateExample),
      challenge= TransactionRequestChallenge(id=challengeIdExample.value,
      allowed_attempts=123,
      challenge_type="string"),
      charge= TransactionRequestCharge(summary=summaryExample.value,
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value)),
      charge_policy="string",
      counterparty_id=CounterpartyId(transactionRequestCounterpartyIdExample.value),
      name=nameExample.value,
      this_bank_id=BankId(bankIdExample.value),
      this_account_id=AccountId(accountIdExample.value),
      this_view_id=ViewId(viewIdExample.value),
      other_account_routing_scheme="string",
      other_account_routing_address="string",
      other_bank_routing_scheme="string",
      other_bank_routing_address="string",
      is_beneficiary=true,
      future_date=Some("string"),
      payment_start_date=Some(toDate(dateExample)),
      payment_end_date=Some(toDate(dateExample)),
      payment_execution_Rule=Some("string"),
      payment_frequency=Some("string"),
      payment_day_of_execution=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createTransactionRequestSepaCreditTransfersBGV1Doc = MessageDoc(
    process = "obp.createTransactionRequestSepaCreditTransfersBGV1",
    messageFormat = messageFormat,
    description = "Create Transaction Request Sepa Credit Transfers BG V1",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateTransactionRequestSepaCreditTransfersBGV1(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      initiator=Some( UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample)))),
      paymentServiceType=com.openbankproject.commons.model.enums.PaymentServiceTypes.example,
      transactionRequestType=com.openbankproject.commons.model.enums.TransactionRequestTypes.example,
      transactionRequestBody= SepaCreditTransfersBerlinGroupV13(endToEndIdentification=Some("string"),
      instructionIdentification=Some("string"),
      debtorName=Some("string"),
      debtorAccount=PaymentAccount("string"),
      debtorId=Some("string"),
      ultimateDebtor=Some("string"),
      instructedAmount= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      currencyOfTransfer=Some("string"),
      exchangeRateInformation=Some("string"),
      creditorAccount=PaymentAccount("string"),
      creditorAgent=Some("string"),
      creditorAgentName=Some("string"),
      creditorName="string",
      creditorId=Some("string"),
      creditorAddress=Some("string"),
      creditorNameAndAddress=Some("string"),
      ultimateCreditor=Some("string"),
      purposeCode=Some("string"),
      chargeBearer=Some("string"),
      serviceLevel=Some("string"),
      remittanceInformationUnstructured=Some("string"),
      remittanceInformationUnstructuredArray=Some("string"),
      remittanceInformationStructured=Some("string"),
      remittanceInformationStructuredArray=Some("string"),
      requestedExecutionDate=Some("string"),
      requestedExecutionTime=Some("string")))
    ),
    exampleInboundMessage = (
     InBoundCreateTransactionRequestSepaCreditTransfersBGV1(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= TransactionRequestBGV1(id=TransactionRequestId(idExample.value),
      status=statusExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createTransactionRequestPeriodicSepaCreditTransfersBGV1Doc = MessageDoc(
    process = "obp.createTransactionRequestPeriodicSepaCreditTransfersBGV1",
    messageFormat = messageFormat,
    description = "Create Transaction Request Periodic Sepa Credit Transfers BG V1",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateTransactionRequestPeriodicSepaCreditTransfersBGV1(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      initiator=Some( UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample)))),
      paymentServiceType=com.openbankproject.commons.model.enums.PaymentServiceTypes.example,
      transactionRequestType=com.openbankproject.commons.model.enums.TransactionRequestTypes.example,
      transactionRequestBody= PeriodicSepaCreditTransfersBerlinGroupV13(endToEndIdentification=Some("string"),
      instructionIdentification=Some("string"),
      debtorName=Some("string"),
      debtorAccount=PaymentAccount("string"),
      debtorId=Some("string"),
      ultimateDebtor=Some("string"),
      instructedAmount= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      currencyOfTransfer=Some("string"),
      exchangeRateInformation=Some("string"),
      creditorAccount=PaymentAccount("string"),
      creditorAgent=Some("string"),
      creditorAgentName=Some("string"),
      creditorName="string",
      creditorId=Some("string"),
      creditorAddress=Some("string"),
      creditorNameAndAddress=Some("string"),
      ultimateCreditor=Some("string"),
      purposeCode=Some("string"),
      chargeBearer=Some("string"),
      serviceLevel=Some("string"),
      remittanceInformationUnstructured=Some("string"),
      remittanceInformationUnstructuredArray=Some("string"),
      remittanceInformationStructured=Some("string"),
      remittanceInformationStructuredArray=Some("string"),
      requestedExecutionDate=Some("string"),
      requestedExecutionTime=Some("string"),
      startDate=startDateExample.value,
      executionRule=Some("string"),
      endDate=Some(endDateExample.value),
      frequency=frequencyExample.value,
      dayOfExecution=Some("string")))
    ),
    exampleInboundMessage = (
     InBoundCreateTransactionRequestPeriodicSepaCreditTransfersBGV1(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= TransactionRequestBGV1(id=TransactionRequestId(idExample.value),
      status=statusExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def saveTransactionRequestTransactionDoc = MessageDoc(
    process = "obp.saveTransactionRequestTransaction",
    messageFormat = messageFormat,
    description = "Save Transaction Request Transaction",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundSaveTransactionRequestTransaction(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionRequestId=TransactionRequestId(transactionRequestIdExample.value),
      transactionId=TransactionId(transactionIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundSaveTransactionRequestTransaction(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def saveTransactionRequestChallengeDoc = MessageDoc(
    process = "obp.saveTransactionRequestChallenge",
    messageFormat = messageFormat,
    description = "Save Transaction Request Challenge",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundSaveTransactionRequestChallenge(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionRequestId=TransactionRequestId(transactionRequestIdExample.value),
      challenge= TransactionRequestChallenge(id=challengeIdExample.value,
      allowed_attempts=123,
      challenge_type="string"))
    ),
    exampleInboundMessage = (
     InBoundSaveTransactionRequestChallenge(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def saveTransactionRequestStatusImplDoc = MessageDoc(
    process = "obp.saveTransactionRequestStatusImpl",
    messageFormat = messageFormat,
    description = "Save Transaction Request Status Impl",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundSaveTransactionRequestStatusImpl(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionRequestId=TransactionRequestId(transactionRequestIdExample.value),
      status=statusExample.value)
    ),
    exampleInboundMessage = (
     InBoundSaveTransactionRequestStatusImpl(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getTransactionRequests210Doc = MessageDoc(
    process = "obp.getTransactionRequests210",
    messageFormat = messageFormat,
    description = "Get Transaction Requests210",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetTransactionRequests210(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      initiator= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))),
      fromAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))))
    ),
    exampleInboundMessage = (
     InBoundGetTransactionRequests210(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( TransactionRequest(id=TransactionRequestId(transactionRequestIdExample.value),
      `type`=transactionRequestTypeExample.value,
      from= TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value),
      body= TransactionRequestBodyAllTypes(to_sandbox_tan=Some( TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value)),
      to_sepa=Some(TransactionRequestIban(transactionRequestIban.value)),
      to_counterparty=Some(TransactionRequestCounterpartyId(transactionRequestCounterpartyIdExample.value)),
      to_simple=Some( TransactionRequestSimple(otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value)),
      to_transfer_to_phone=Some( TransactionRequestTransferToPhone(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to=ToAccountTransferToPhone(toExample.value))),
      to_transfer_to_atm=Some( TransactionRequestTransferToAtm(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to= ToAccountTransferToAtm(legal_name="string",
      date_of_birth="string",
      mobile_phone_number="string",
      kyc_document= ToAccountTransferToAtmKycDocument(`type`=typeExample.value,
      number=numberExample.value)))),
      to_transfer_to_account=Some( TransactionRequestTransferToAccount(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      transfer_type="string",
      future_date="string",
      to= ToAccountTransferToAccount(name=nameExample.value,
      bank_code="string",
      branch_number="string",
      account= ToAccountTransferToAccountAccount(number=accountNumberExample.value,
      iban=ibanExample.value)))),
      to_sepa_credit_transfers=Some( SepaCreditTransfers(debtorAccount=PaymentAccount("string"),
      instructedAmount= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      creditorAccount=PaymentAccount("string"),
      creditorName="string")),
      to_agent=Some( TransactionRequestAgentCashWithdrawal(bank_id=bank_idExample.value,
      agent_number="string")),
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      transaction_ids="string",
      status=statusExample.value,
      start_date=toDate(transactionRequestStartDateExample),
      end_date=toDate(transactionRequestEndDateExample),
      challenge= TransactionRequestChallenge(id=challengeIdExample.value,
      allowed_attempts=123,
      challenge_type="string"),
      charge= TransactionRequestCharge(summary=summaryExample.value,
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value)),
      charge_policy="string",
      counterparty_id=CounterpartyId(transactionRequestCounterpartyIdExample.value),
      name=nameExample.value,
      this_bank_id=BankId(bankIdExample.value),
      this_account_id=AccountId(accountIdExample.value),
      this_view_id=ViewId(viewIdExample.value),
      other_account_routing_scheme="string",
      other_account_routing_address="string",
      other_bank_routing_scheme="string",
      other_bank_routing_address="string",
      is_beneficiary=true,
      future_date=Some("string"),
      payment_start_date=Some(toDate(dateExample)),
      payment_end_date=Some(toDate(dateExample)),
      payment_execution_Rule=Some("string"),
      payment_frequency=Some("string"),
      payment_day_of_execution=Some("string"))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getTransactionRequestImplDoc = MessageDoc(
    process = "obp.getTransactionRequestImpl",
    messageFormat = messageFormat,
    description = "Get Transaction Request Impl",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetTransactionRequestImpl(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionRequestId=TransactionRequestId(transactionRequestIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetTransactionRequestImpl(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= TransactionRequest(id=TransactionRequestId(transactionRequestIdExample.value),
      `type`=transactionRequestTypeExample.value,
      from= TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value),
      body= TransactionRequestBodyAllTypes(to_sandbox_tan=Some( TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value)),
      to_sepa=Some(TransactionRequestIban(transactionRequestIban.value)),
      to_counterparty=Some(TransactionRequestCounterpartyId(transactionRequestCounterpartyIdExample.value)),
      to_simple=Some( TransactionRequestSimple(otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value)),
      to_transfer_to_phone=Some( TransactionRequestTransferToPhone(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to=ToAccountTransferToPhone(toExample.value))),
      to_transfer_to_atm=Some( TransactionRequestTransferToAtm(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to= ToAccountTransferToAtm(legal_name="string",
      date_of_birth="string",
      mobile_phone_number="string",
      kyc_document= ToAccountTransferToAtmKycDocument(`type`=typeExample.value,
      number=numberExample.value)))),
      to_transfer_to_account=Some( TransactionRequestTransferToAccount(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      transfer_type="string",
      future_date="string",
      to= ToAccountTransferToAccount(name=nameExample.value,
      bank_code="string",
      branch_number="string",
      account= ToAccountTransferToAccountAccount(number=accountNumberExample.value,
      iban=ibanExample.value)))),
      to_sepa_credit_transfers=Some( SepaCreditTransfers(debtorAccount=PaymentAccount("string"),
      instructedAmount= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      creditorAccount=PaymentAccount("string"),
      creditorName="string")),
      to_agent=Some( TransactionRequestAgentCashWithdrawal(bank_id=bank_idExample.value,
      agent_number="string")),
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      transaction_ids="string",
      status=statusExample.value,
      start_date=toDate(transactionRequestStartDateExample),
      end_date=toDate(transactionRequestEndDateExample),
      challenge= TransactionRequestChallenge(id=challengeIdExample.value,
      allowed_attempts=123,
      challenge_type="string"),
      charge= TransactionRequestCharge(summary=summaryExample.value,
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value)),
      charge_policy="string",
      counterparty_id=CounterpartyId(transactionRequestCounterpartyIdExample.value),
      name=nameExample.value,
      this_bank_id=BankId(bankIdExample.value),
      this_account_id=AccountId(accountIdExample.value),
      this_view_id=ViewId(viewIdExample.value),
      other_account_routing_scheme="string",
      other_account_routing_address="string",
      other_bank_routing_scheme="string",
      other_bank_routing_address="string",
      is_beneficiary=true,
      future_date=Some("string"),
      payment_start_date=Some(toDate(dateExample)),
      payment_end_date=Some(toDate(dateExample)),
      payment_execution_Rule=Some("string"),
      payment_frequency=Some("string"),
      payment_day_of_execution=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getTransactionRequestTypesDoc = MessageDoc(
    process = "obp.getTransactionRequestTypes",
    messageFormat = messageFormat,
    description = "Get Transaction Request Types",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetTransactionRequestTypes(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      initiator= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))),
      fromAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))))
    ),
    exampleInboundMessage = (
     InBoundGetTransactionRequestTypes(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List(TransactionRequestType(transactionRequestTypeExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createTransactionAfterChallengeV210Doc = MessageDoc(
    process = "obp.createTransactionAfterChallengeV210",
    messageFormat = messageFormat,
    description = "Create Transaction After Challenge V210",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateTransactionAfterChallengeV210(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      fromAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      transactionRequest= TransactionRequest(id=TransactionRequestId(transactionRequestIdExample.value),
      `type`=transactionRequestTypeExample.value,
      from= TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value),
      body= TransactionRequestBodyAllTypes(to_sandbox_tan=Some( TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value)),
      to_sepa=Some(TransactionRequestIban(transactionRequestIban.value)),
      to_counterparty=Some(TransactionRequestCounterpartyId(transactionRequestCounterpartyIdExample.value)),
      to_simple=Some( TransactionRequestSimple(otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value)),
      to_transfer_to_phone=Some( TransactionRequestTransferToPhone(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to=ToAccountTransferToPhone(toExample.value))),
      to_transfer_to_atm=Some( TransactionRequestTransferToAtm(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to= ToAccountTransferToAtm(legal_name="string",
      date_of_birth="string",
      mobile_phone_number="string",
      kyc_document= ToAccountTransferToAtmKycDocument(`type`=typeExample.value,
      number=numberExample.value)))),
      to_transfer_to_account=Some( TransactionRequestTransferToAccount(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      transfer_type="string",
      future_date="string",
      to= ToAccountTransferToAccount(name=nameExample.value,
      bank_code="string",
      branch_number="string",
      account= ToAccountTransferToAccountAccount(number=accountNumberExample.value,
      iban=ibanExample.value)))),
      to_sepa_credit_transfers=Some( SepaCreditTransfers(debtorAccount=PaymentAccount("string"),
      instructedAmount= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      creditorAccount=PaymentAccount("string"),
      creditorName="string")),
      to_agent=Some( TransactionRequestAgentCashWithdrawal(bank_id=bank_idExample.value,
      agent_number="string")),
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      transaction_ids="string",
      status=statusExample.value,
      start_date=toDate(transactionRequestStartDateExample),
      end_date=toDate(transactionRequestEndDateExample),
      challenge= TransactionRequestChallenge(id=challengeIdExample.value,
      allowed_attempts=123,
      challenge_type="string"),
      charge= TransactionRequestCharge(summary=summaryExample.value,
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value)),
      charge_policy="string",
      counterparty_id=CounterpartyId(transactionRequestCounterpartyIdExample.value),
      name=nameExample.value,
      this_bank_id=BankId(bankIdExample.value),
      this_account_id=AccountId(accountIdExample.value),
      this_view_id=ViewId(viewIdExample.value),
      other_account_routing_scheme="string",
      other_account_routing_address="string",
      other_bank_routing_scheme="string",
      other_bank_routing_address="string",
      is_beneficiary=true,
      future_date=Some("string"),
      payment_start_date=Some(toDate(dateExample)),
      payment_end_date=Some(toDate(dateExample)),
      payment_execution_Rule=Some("string"),
      payment_frequency=Some("string"),
      payment_day_of_execution=Some("string")))
    ),
    exampleInboundMessage = (
     InBoundCreateTransactionAfterChallengeV210(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= TransactionRequest(id=TransactionRequestId(transactionRequestIdExample.value),
      `type`=transactionRequestTypeExample.value,
      from= TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value),
      body= TransactionRequestBodyAllTypes(to_sandbox_tan=Some( TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value)),
      to_sepa=Some(TransactionRequestIban(transactionRequestIban.value)),
      to_counterparty=Some(TransactionRequestCounterpartyId(transactionRequestCounterpartyIdExample.value)),
      to_simple=Some( TransactionRequestSimple(otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value)),
      to_transfer_to_phone=Some( TransactionRequestTransferToPhone(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to=ToAccountTransferToPhone(toExample.value))),
      to_transfer_to_atm=Some( TransactionRequestTransferToAtm(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to= ToAccountTransferToAtm(legal_name="string",
      date_of_birth="string",
      mobile_phone_number="string",
      kyc_document= ToAccountTransferToAtmKycDocument(`type`=typeExample.value,
      number=numberExample.value)))),
      to_transfer_to_account=Some( TransactionRequestTransferToAccount(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      transfer_type="string",
      future_date="string",
      to= ToAccountTransferToAccount(name=nameExample.value,
      bank_code="string",
      branch_number="string",
      account= ToAccountTransferToAccountAccount(number=accountNumberExample.value,
      iban=ibanExample.value)))),
      to_sepa_credit_transfers=Some( SepaCreditTransfers(debtorAccount=PaymentAccount("string"),
      instructedAmount= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      creditorAccount=PaymentAccount("string"),
      creditorName="string")),
      to_agent=Some( TransactionRequestAgentCashWithdrawal(bank_id=bank_idExample.value,
      agent_number="string")),
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      transaction_ids="string",
      status=statusExample.value,
      start_date=toDate(transactionRequestStartDateExample),
      end_date=toDate(transactionRequestEndDateExample),
      challenge= TransactionRequestChallenge(id=challengeIdExample.value,
      allowed_attempts=123,
      challenge_type="string"),
      charge= TransactionRequestCharge(summary=summaryExample.value,
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value)),
      charge_policy="string",
      counterparty_id=CounterpartyId(transactionRequestCounterpartyIdExample.value),
      name=nameExample.value,
      this_bank_id=BankId(bankIdExample.value),
      this_account_id=AccountId(accountIdExample.value),
      this_view_id=ViewId(viewIdExample.value),
      other_account_routing_scheme="string",
      other_account_routing_address="string",
      other_bank_routing_scheme="string",
      other_bank_routing_address="string",
      is_beneficiary=true,
      future_date=Some("string"),
      payment_start_date=Some(toDate(dateExample)),
      payment_end_date=Some(toDate(dateExample)),
      payment_execution_Rule=Some("string"),
      payment_frequency=Some("string"),
      payment_day_of_execution=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def updateBankAccountDoc = MessageDoc(
    process = "obp.updateBankAccount",
    messageFormat = messageFormat,
    description = "Update Bank Account",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundUpdateBankAccount(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      accountLabel="string",
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)))
    ),
    exampleInboundMessage = (
     InBoundUpdateBankAccount(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createBankAccountDoc = MessageDoc(
    process = "obp.createBankAccount",
    messageFormat = messageFormat,
    description = "Create Bank Account",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateBankAccount(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      accountLabel="string",
      currency=currencyExample.value,
      initialBalance=BigDecimal("123.321"),
      accountHolderName="string",
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)))
    ),
    exampleInboundMessage = (
     InBoundCreateBankAccount(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def updateAccountLabelDoc = MessageDoc(
    process = "obp.updateAccountLabel",
    messageFormat = messageFormat,
    description = "Update Account Label",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundUpdateAccountLabel(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      label=labelExample.value)
    ),
    exampleInboundMessage = (
     InBoundUpdateAccountLabel(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getProductsDoc = MessageDoc(
    process = "obp.getProducts",
    messageFormat = messageFormat,
    description = "Get Products",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetProducts(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      params=List( GetProductsParam(name=nameExample.value,
      value=valueExample.value.replace("[","").replace("]","").split(",").toList)))
    ),
    exampleInboundMessage = (
     InBoundGetProducts(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( ProductCommons(bankId=BankId(bankIdExample.value),
      code=ProductCode(productCodeExample.value),
      parentProductCode=ProductCode(parentProductCodeExample.value),
      name=productNameExample.value,
      category=categoryExample.value,
      family=familyExample.value,
      superFamily=superFamilyExample.value,
      moreInfoUrl=moreInfoUrlExample.value,
      termsAndConditionsUrl=termsAndConditionsUrlExample.value,
      details=detailsExample.value,
      description=descriptionExample.value,
      meta=Meta( License(id=licenseIdExample.value,
      name=licenseNameExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getProductDoc = MessageDoc(
    process = "obp.getProduct",
    messageFormat = messageFormat,
    description = "Get Product",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetProduct(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      productCode=ProductCode(productCodeExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetProduct(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= ProductCommons(bankId=BankId(bankIdExample.value),
      code=ProductCode(productCodeExample.value),
      parentProductCode=ProductCode(parentProductCodeExample.value),
      name=productNameExample.value,
      category=categoryExample.value,
      family=familyExample.value,
      superFamily=superFamilyExample.value,
      moreInfoUrl=moreInfoUrlExample.value,
      termsAndConditionsUrl=termsAndConditionsUrlExample.value,
      details=detailsExample.value,
      description=descriptionExample.value,
      meta=Meta( License(id=licenseIdExample.value,
      name=licenseNameExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBranchDoc = MessageDoc(
    process = "obp.getBranch",
    messageFormat = messageFormat,
    description = "Get Branch",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBranch(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      branchId=BranchId(branchIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetBranch(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= BranchTCommons(branchId=BranchId(branchIdExample.value),
      bankId=BankId(bankIdExample.value),
      name=nameExample.value,
      address= Address(line1=line1Example.value,
      line2=line2Example.value,
      line3=line3Example.value,
      city=cityExample.value,
      county=Some(countyExample.value),
      state=stateExample.value,
      postCode=postCodeExample.value,
      countryCode=countryCodeExample.value),
      location= Location(latitude=latitudeExample.value.toDouble,
      longitude=longitudeExample.value.toDouble,
      date=Some(toDate(dateExample)),
      user=Some( BasicResourceUser(userId=userIdExample.value,
      provider=providerExample.value,
      username=usernameExample.value))),
      lobbyString=Some(LobbyString("string")),
      driveUpString=Some(DriveUpString("string")),
      meta=Meta( License(id=licenseIdExample.value,
      name=licenseNameExample.value)),
      branchRouting=Some( Routing(scheme=branchRoutingSchemeExample.value,
      address=branchRoutingAddressExample.value)),
      lobby=Some( Lobby(monday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)),
      tuesday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)),
      wednesday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)),
      thursday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)),
      friday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)),
      saturday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)),
      sunday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)))),
      driveUp=Some( DriveUp(monday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value),
      tuesday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value),
      wednesday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value),
      thursday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value),
      friday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value),
      saturday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value),
      sunday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value))),
      isAccessible=Some(isAccessibleExample.value.toBoolean),
      accessibleFeatures=Some("string"),
      branchType=Some(branchTypeExample.value),
      moreInfo=Some(moreInfoExample.value),
      phoneNumber=Some(phoneNumberExample.value),
      isDeleted=Some(true)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBranchesDoc = MessageDoc(
    process = "obp.getBranches",
    messageFormat = messageFormat,
    description = "Get Branches",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBranches(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      limit=limitExample.value.toInt,
      offset=offsetExample.value.toInt,
      fromDate=fromDateExample.value,
      toDate=toDateExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetBranches(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( BranchTCommons(branchId=BranchId(branchIdExample.value),
      bankId=BankId(bankIdExample.value),
      name=nameExample.value,
      address= Address(line1=line1Example.value,
      line2=line2Example.value,
      line3=line3Example.value,
      city=cityExample.value,
      county=Some(countyExample.value),
      state=stateExample.value,
      postCode=postCodeExample.value,
      countryCode=countryCodeExample.value),
      location= Location(latitude=latitudeExample.value.toDouble,
      longitude=longitudeExample.value.toDouble,
      date=Some(toDate(dateExample)),
      user=Some( BasicResourceUser(userId=userIdExample.value,
      provider=providerExample.value,
      username=usernameExample.value))),
      lobbyString=Some(LobbyString("string")),
      driveUpString=Some(DriveUpString("string")),
      meta=Meta( License(id=licenseIdExample.value,
      name=licenseNameExample.value)),
      branchRouting=Some( Routing(scheme=branchRoutingSchemeExample.value,
      address=branchRoutingAddressExample.value)),
      lobby=Some( Lobby(monday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)),
      tuesday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)),
      wednesday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)),
      thursday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)),
      friday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)),
      saturday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)),
      sunday=List( OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value)))),
      driveUp=Some( DriveUp(monday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value),
      tuesday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value),
      wednesday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value),
      thursday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value),
      friday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value),
      saturday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value),
      sunday= OpeningTimes(openingTime=openingTimeExample.value,
      closingTime=closingTimeExample.value))),
      isAccessible=Some(isAccessibleExample.value.toBoolean),
      accessibleFeatures=Some("string"),
      branchType=Some(branchTypeExample.value),
      moreInfo=Some(moreInfoExample.value),
      phoneNumber=Some(phoneNumberExample.value),
      isDeleted=Some(true))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getAtmDoc = MessageDoc(
    process = "obp.getAtm",
    messageFormat = messageFormat,
    description = "Get Atm",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetAtm(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      atmId=AtmId(atmIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetAtm(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= AtmTCommons(atmId=AtmId(atmIdExample.value),
      bankId=BankId(bankIdExample.value),
      name=nameExample.value,
      address= Address(line1=line1Example.value,
      line2=line2Example.value,
      line3=line3Example.value,
      city=cityExample.value,
      county=Some(countyExample.value),
      state=stateExample.value,
      postCode=postCodeExample.value,
      countryCode=countryCodeExample.value),
      location= Location(latitude=latitudeExample.value.toDouble,
      longitude=longitudeExample.value.toDouble,
      date=Some(toDate(dateExample)),
      user=Some( BasicResourceUser(userId=userIdExample.value,
      provider=providerExample.value,
      username=usernameExample.value))),
      meta=Meta( License(id=licenseIdExample.value,
      name=licenseNameExample.value)),
      OpeningTimeOnMonday=Some("string"),
      ClosingTimeOnMonday=Some("string"),
      OpeningTimeOnTuesday=Some("string"),
      ClosingTimeOnTuesday=Some("string"),
      OpeningTimeOnWednesday=Some("string"),
      ClosingTimeOnWednesday=Some("string"),
      OpeningTimeOnThursday=Some("string"),
      ClosingTimeOnThursday=Some("string"),
      OpeningTimeOnFriday=Some("string"),
      ClosingTimeOnFriday=Some("string"),
      OpeningTimeOnSaturday=Some("string"),
      ClosingTimeOnSaturday=Some("string"),
      OpeningTimeOnSunday=Some("string"),
      ClosingTimeOnSunday=Some("string"),
      isAccessible=Some(isAccessibleExample.value.toBoolean),
      locatedAt=Some(locatedAtExample.value),
      moreInfo=Some(moreInfoExample.value),
      hasDepositCapability=Some(hasDepositCapabilityExample.value.toBoolean),
      supportedLanguages=Some(supportedLanguagesExample.value.replace("[","").replace("]","").split(",").toList),
      services=Some(servicesExample.value.replace("[","").replace("]","").split(",").toList),
      accessibilityFeatures=Some(accessibilityFeaturesExample.value.replace("[","").replace("]","").split(",").toList),
      supportedCurrencies=Some(supportedCurrenciesExample.value.replace("[","").replace("]","").split(",").toList),
      notes=Some(listExample.value.replace("[","").replace("]","").split(",").toList),
      locationCategories=Some(listExample.value.replace("[","").replace("]","").split(",").toList),
      minimumWithdrawal=Some("string"),
      branchIdentification=Some("string"),
      siteIdentification=Some(siteIdentification.value),
      siteName=Some("string"),
      cashWithdrawalNationalFee=Some(cashWithdrawalNationalFeeExample.value),
      cashWithdrawalInternationalFee=Some(cashWithdrawalInternationalFeeExample.value),
      balanceInquiryFee=Some(balanceInquiryFeeExample.value),
      atmType=Some(atmTypeExample.value),
      phone=Some(phoneExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getAtmsDoc = MessageDoc(
    process = "obp.getAtms",
    messageFormat = messageFormat,
    description = "Get Atms",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetAtms(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      limit=limitExample.value.toInt,
      offset=offsetExample.value.toInt,
      fromDate=fromDateExample.value,
      toDate=toDateExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetAtms(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( AtmTCommons(atmId=AtmId(atmIdExample.value),
      bankId=BankId(bankIdExample.value),
      name=nameExample.value,
      address= Address(line1=line1Example.value,
      line2=line2Example.value,
      line3=line3Example.value,
      city=cityExample.value,
      county=Some(countyExample.value),
      state=stateExample.value,
      postCode=postCodeExample.value,
      countryCode=countryCodeExample.value),
      location= Location(latitude=latitudeExample.value.toDouble,
      longitude=longitudeExample.value.toDouble,
      date=Some(toDate(dateExample)),
      user=Some( BasicResourceUser(userId=userIdExample.value,
      provider=providerExample.value,
      username=usernameExample.value))),
      meta=Meta( License(id=licenseIdExample.value,
      name=licenseNameExample.value)),
      OpeningTimeOnMonday=Some("string"),
      ClosingTimeOnMonday=Some("string"),
      OpeningTimeOnTuesday=Some("string"),
      ClosingTimeOnTuesday=Some("string"),
      OpeningTimeOnWednesday=Some("string"),
      ClosingTimeOnWednesday=Some("string"),
      OpeningTimeOnThursday=Some("string"),
      ClosingTimeOnThursday=Some("string"),
      OpeningTimeOnFriday=Some("string"),
      ClosingTimeOnFriday=Some("string"),
      OpeningTimeOnSaturday=Some("string"),
      ClosingTimeOnSaturday=Some("string"),
      OpeningTimeOnSunday=Some("string"),
      ClosingTimeOnSunday=Some("string"),
      isAccessible=Some(isAccessibleExample.value.toBoolean),
      locatedAt=Some(locatedAtExample.value),
      moreInfo=Some(moreInfoExample.value),
      hasDepositCapability=Some(hasDepositCapabilityExample.value.toBoolean),
      supportedLanguages=Some(supportedLanguagesExample.value.replace("[","").replace("]","").split(",").toList),
      services=Some(servicesExample.value.replace("[","").replace("]","").split(",").toList),
      accessibilityFeatures=Some(accessibilityFeaturesExample.value.replace("[","").replace("]","").split(",").toList),
      supportedCurrencies=Some(supportedCurrenciesExample.value.replace("[","").replace("]","").split(",").toList),
      notes=Some(listExample.value.replace("[","").replace("]","").split(",").toList),
      locationCategories=Some(listExample.value.replace("[","").replace("]","").split(",").toList),
      minimumWithdrawal=Some("string"),
      branchIdentification=Some("string"),
      siteIdentification=Some(siteIdentification.value),
      siteName=Some("string"),
      cashWithdrawalNationalFee=Some(cashWithdrawalNationalFeeExample.value),
      cashWithdrawalInternationalFee=Some(cashWithdrawalInternationalFeeExample.value),
      balanceInquiryFee=Some(balanceInquiryFeeExample.value),
      atmType=Some(atmTypeExample.value),
      phone=Some(phoneExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCurrentFxRateDoc = MessageDoc(
    process = "obp.getCurrentFxRate",
    messageFormat = messageFormat,
    description = "Get Current Fx Rate",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCurrentFxRate(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      fromCurrencyCode=fromCurrencyCodeExample.value,
      toCurrencyCode=toCurrencyCodeExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetCurrentFxRate(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= FXRateCommons(bankId=BankId(bankIdExample.value),
      fromCurrencyCode=fromCurrencyCodeExample.value,
      toCurrencyCode=toCurrencyCodeExample.value,
      conversionValue=conversionValueExample.value.toDouble,
      inverseConversionValue=inverseConversionValueExample.value.toDouble,
      effectiveDate=toDate(effectiveDateExample)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createTransactionAfterChallengev300Doc = MessageDoc(
    process = "obp.createTransactionAfterChallengev300",
    messageFormat = messageFormat,
    description = "Create Transaction After Challengev300",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateTransactionAfterChallengev300(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      initiator= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))),
      fromAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      transReqId=TransactionRequestId(transactionRequestIdExample.value),
      transactionRequestType=TransactionRequestType(transactionRequestTypeExample.value))
    ),
    exampleInboundMessage = (
     InBoundCreateTransactionAfterChallengev300(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= TransactionRequest(id=TransactionRequestId(transactionRequestIdExample.value),
      `type`=transactionRequestTypeExample.value,
      from= TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value),
      body= TransactionRequestBodyAllTypes(to_sandbox_tan=Some( TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value)),
      to_sepa=Some(TransactionRequestIban(transactionRequestIban.value)),
      to_counterparty=Some(TransactionRequestCounterpartyId(transactionRequestCounterpartyIdExample.value)),
      to_simple=Some( TransactionRequestSimple(otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value)),
      to_transfer_to_phone=Some( TransactionRequestTransferToPhone(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to=ToAccountTransferToPhone(toExample.value))),
      to_transfer_to_atm=Some( TransactionRequestTransferToAtm(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to= ToAccountTransferToAtm(legal_name="string",
      date_of_birth="string",
      mobile_phone_number="string",
      kyc_document= ToAccountTransferToAtmKycDocument(`type`=typeExample.value,
      number=numberExample.value)))),
      to_transfer_to_account=Some( TransactionRequestTransferToAccount(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      transfer_type="string",
      future_date="string",
      to= ToAccountTransferToAccount(name=nameExample.value,
      bank_code="string",
      branch_number="string",
      account= ToAccountTransferToAccountAccount(number=accountNumberExample.value,
      iban=ibanExample.value)))),
      to_sepa_credit_transfers=Some( SepaCreditTransfers(debtorAccount=PaymentAccount("string"),
      instructedAmount= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      creditorAccount=PaymentAccount("string"),
      creditorName="string")),
      to_agent=Some( TransactionRequestAgentCashWithdrawal(bank_id=bank_idExample.value,
      agent_number="string")),
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      transaction_ids="string",
      status=statusExample.value,
      start_date=toDate(transactionRequestStartDateExample),
      end_date=toDate(transactionRequestEndDateExample),
      challenge= TransactionRequestChallenge(id=challengeIdExample.value,
      allowed_attempts=123,
      challenge_type="string"),
      charge= TransactionRequestCharge(summary=summaryExample.value,
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value)),
      charge_policy="string",
      counterparty_id=CounterpartyId(transactionRequestCounterpartyIdExample.value),
      name=nameExample.value,
      this_bank_id=BankId(bankIdExample.value),
      this_account_id=AccountId(accountIdExample.value),
      this_view_id=ViewId(viewIdExample.value),
      other_account_routing_scheme="string",
      other_account_routing_address="string",
      other_bank_routing_scheme="string",
      other_bank_routing_address="string",
      is_beneficiary=true,
      future_date=Some("string"),
      payment_start_date=Some(toDate(dateExample)),
      payment_end_date=Some(toDate(dateExample)),
      payment_execution_Rule=Some("string"),
      payment_frequency=Some("string"),
      payment_day_of_execution=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def makePaymentv300Doc = MessageDoc(
    process = "obp.makePaymentv300",
    messageFormat = messageFormat,
    description = "Make Paymentv300",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundMakePaymentv300(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      initiator= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))),
      fromAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      toAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      toCounterparty= CounterpartyTraitCommons(createdByUserId=createdByUserIdExample.value,
      name=counterpartyNameExample.value,
      description=descriptionExample.value,
      currency=currencyExample.value,
      thisBankId=thisBankIdExample.value,
      thisAccountId=thisAccountIdExample.value,
      thisViewId=thisViewIdExample.value,
      counterpartyId=counterpartyIdExample.value,
      otherAccountRoutingScheme=counterpartyOtherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=counterpartyOtherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=counterpartyOtherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=counterpartyOtherAccountSecondaryRoutingAddressExample.value,
      otherBankRoutingScheme=counterpartyOtherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=counterpartyOtherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=counterpartyOtherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=counterpartyOtherBranchRoutingAddressExample.value,
      isBeneficiary=isBeneficiaryExample.value.toBoolean,
      bespoke=List( CounterpartyBespoke(key=keyExample.value,
      value=valueExample.value))),
      transactionRequestCommonBody= TransactionRequestCommonBodyJSONCommons(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      transactionRequestType=TransactionRequestType(transactionRequestTypeExample.value),
      chargePolicy=chargePolicyExample.value)
    ),
    exampleInboundMessage = (
     InBoundMakePaymentv300(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=TransactionId(transactionIdExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createTransactionRequestv300Doc = MessageDoc(
    process = "obp.createTransactionRequestv300",
    messageFormat = messageFormat,
    description = "Create Transaction Requestv300",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateTransactionRequestv300(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      initiator= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))),
      viewId=ViewId(viewIdExample.value),
      fromAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      toAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      toCounterparty= CounterpartyTraitCommons(createdByUserId=createdByUserIdExample.value,
      name=counterpartyNameExample.value,
      description=descriptionExample.value,
      currency=currencyExample.value,
      thisBankId=thisBankIdExample.value,
      thisAccountId=thisAccountIdExample.value,
      thisViewId=thisViewIdExample.value,
      counterpartyId=counterpartyIdExample.value,
      otherAccountRoutingScheme=counterpartyOtherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=counterpartyOtherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=counterpartyOtherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=counterpartyOtherAccountSecondaryRoutingAddressExample.value,
      otherBankRoutingScheme=counterpartyOtherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=counterpartyOtherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=counterpartyOtherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=counterpartyOtherBranchRoutingAddressExample.value,
      isBeneficiary=isBeneficiaryExample.value.toBoolean,
      bespoke=List( CounterpartyBespoke(key=keyExample.value,
      value=valueExample.value))),
      transactionRequestType=TransactionRequestType(transactionRequestTypeExample.value),
      transactionRequestCommonBody= TransactionRequestCommonBodyJSONCommons(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      detailsPlain="string",
      chargePolicy=chargePolicyExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreateTransactionRequestv300(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= TransactionRequest(id=TransactionRequestId(transactionRequestIdExample.value),
      `type`=transactionRequestTypeExample.value,
      from= TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value),
      body= TransactionRequestBodyAllTypes(to_sandbox_tan=Some( TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value)),
      to_sepa=Some(TransactionRequestIban(transactionRequestIban.value)),
      to_counterparty=Some(TransactionRequestCounterpartyId(transactionRequestCounterpartyIdExample.value)),
      to_simple=Some( TransactionRequestSimple(otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value)),
      to_transfer_to_phone=Some( TransactionRequestTransferToPhone(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to=ToAccountTransferToPhone(toExample.value))),
      to_transfer_to_atm=Some( TransactionRequestTransferToAtm(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to= ToAccountTransferToAtm(legal_name="string",
      date_of_birth="string",
      mobile_phone_number="string",
      kyc_document= ToAccountTransferToAtmKycDocument(`type`=typeExample.value,
      number=numberExample.value)))),
      to_transfer_to_account=Some( TransactionRequestTransferToAccount(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      transfer_type="string",
      future_date="string",
      to= ToAccountTransferToAccount(name=nameExample.value,
      bank_code="string",
      branch_number="string",
      account= ToAccountTransferToAccountAccount(number=accountNumberExample.value,
      iban=ibanExample.value)))),
      to_sepa_credit_transfers=Some( SepaCreditTransfers(debtorAccount=PaymentAccount("string"),
      instructedAmount= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      creditorAccount=PaymentAccount("string"),
      creditorName="string")),
      to_agent=Some( TransactionRequestAgentCashWithdrawal(bank_id=bank_idExample.value,
      agent_number="string")),
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      transaction_ids="string",
      status=statusExample.value,
      start_date=toDate(transactionRequestStartDateExample),
      end_date=toDate(transactionRequestEndDateExample),
      challenge= TransactionRequestChallenge(id=challengeIdExample.value,
      allowed_attempts=123,
      challenge_type="string"),
      charge= TransactionRequestCharge(summary=summaryExample.value,
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value)),
      charge_policy="string",
      counterparty_id=CounterpartyId(transactionRequestCounterpartyIdExample.value),
      name=nameExample.value,
      this_bank_id=BankId(bankIdExample.value),
      this_account_id=AccountId(accountIdExample.value),
      this_view_id=ViewId(viewIdExample.value),
      other_account_routing_scheme="string",
      other_account_routing_address="string",
      other_bank_routing_scheme="string",
      other_bank_routing_address="string",
      is_beneficiary=true,
      future_date=Some("string"),
      payment_start_date=Some(toDate(dateExample)),
      payment_end_date=Some(toDate(dateExample)),
      payment_execution_Rule=Some("string"),
      payment_frequency=Some("string"),
      payment_day_of_execution=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def makePaymentV400Doc = MessageDoc(
    process = "obp.makePaymentV400",
    messageFormat = messageFormat,
    description = "Make Payment V400",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundMakePaymentV400(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionRequest= TransactionRequest(id=TransactionRequestId(transactionRequestIdExample.value),
      `type`=transactionRequestTypeExample.value,
      from= TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value),
      body= TransactionRequestBodyAllTypes(to_sandbox_tan=Some( TransactionRequestAccount(bank_id=bank_idExample.value,
      account_id=account_idExample.value)),
      to_sepa=Some(TransactionRequestIban(transactionRequestIban.value)),
      to_counterparty=Some(TransactionRequestCounterpartyId(transactionRequestCounterpartyIdExample.value)),
      to_simple=Some( TransactionRequestSimple(otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value)),
      to_transfer_to_phone=Some( TransactionRequestTransferToPhone(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to=ToAccountTransferToPhone(toExample.value))),
      to_transfer_to_atm=Some( TransactionRequestTransferToAtm(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      message=messageExample.value,
      from= FromAccountTransfer(mobile_phone_number="string",
      nickname=nicknameExample.value),
      to= ToAccountTransferToAtm(legal_name="string",
      date_of_birth="string",
      mobile_phone_number="string",
      kyc_document= ToAccountTransferToAtmKycDocument(`type`=typeExample.value,
      number=numberExample.value)))),
      to_transfer_to_account=Some( TransactionRequestTransferToAccount(value= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value,
      transfer_type="string",
      future_date="string",
      to= ToAccountTransferToAccount(name=nameExample.value,
      bank_code="string",
      branch_number="string",
      account= ToAccountTransferToAccountAccount(number=accountNumberExample.value,
      iban=ibanExample.value)))),
      to_sepa_credit_transfers=Some( SepaCreditTransfers(debtorAccount=PaymentAccount("string"),
      instructedAmount= AmountOfMoneyJsonV121(currency=currencyExample.value,
      amount=amountExample.value),
      creditorAccount=PaymentAccount("string"),
      creditorName="string")),
      to_agent=Some( TransactionRequestAgentCashWithdrawal(bank_id=bank_idExample.value,
      agent_number="string")),
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value),
      description=descriptionExample.value),
      transaction_ids="string",
      status=statusExample.value,
      start_date=toDate(transactionRequestStartDateExample),
      end_date=toDate(transactionRequestEndDateExample),
      challenge= TransactionRequestChallenge(id=challengeIdExample.value,
      allowed_attempts=123,
      challenge_type="string"),
      charge= TransactionRequestCharge(summary=summaryExample.value,
      value= AmountOfMoney(currency=currencyExample.value,
      amount=amountExample.value)),
      charge_policy="string",
      counterparty_id=CounterpartyId(transactionRequestCounterpartyIdExample.value),
      name=nameExample.value,
      this_bank_id=BankId(bankIdExample.value),
      this_account_id=AccountId(accountIdExample.value),
      this_view_id=ViewId(viewIdExample.value),
      other_account_routing_scheme="string",
      other_account_routing_address="string",
      other_bank_routing_scheme="string",
      other_bank_routing_address="string",
      is_beneficiary=true,
      future_date=Some("string"),
      payment_start_date=Some(toDate(dateExample)),
      payment_end_date=Some(toDate(dateExample)),
      payment_execution_Rule=Some("string"),
      payment_frequency=Some("string"),
      payment_day_of_execution=Some("string")),
      reasons=Some(List( TransactionRequestReason(code=codeExample.value,
      documentNumber=Some(documentNumberExample.value),
      amount=Some(amountExample.value),
      currency=Some(currencyExample.value),
      description=Some(descriptionExample.value)))))
    ),
    exampleInboundMessage = (
     InBoundMakePaymentV400(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=TransactionId(transactionIdExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def cancelPaymentV400Doc = MessageDoc(
    process = "obp.cancelPaymentV400",
    messageFormat = messageFormat,
    // says what each answer, and an answer without startSca, makes OBP do
    description = "Ask whether a payment can be cancelled. " +
      "canBeCancelled false means the payment is left as it was. " +
      "With canBeCancelled true, startSca true means the PSU must authorise the cancellation first, " +
      "and startSca false means the payment is cancelled straight away. " +
      "A missing startSca is read as true, so the cancellation waits for the PSU's authorisation.",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCancelPaymentV400(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionId=TransactionId(transactionIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundCancelPaymentV400(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CancelPayment(canBeCancelled=true,
      startSca=Some(true)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def confirmPaymentCancellationDoc = MessageDoc(
    process = "obp.confirmPaymentCancellation",
    messageFormat = messageFormat,
    description = "Carry out the cancellation of a payment once the PSU has authorised it. " +
      "Sent after cancelPaymentV400 asked for an authorisation (startSca) and that authorisation was finalised. " +
      "data true means the payment is cancelled at the bank. " +
      "data false, or a status with an errorCode below 500, means the bank refused and the payment is left as it was. " +
      "An errorCode from 500 to 599 means it is not known whether the bank cancelled the payment. " +
      "The message can be sent again after an answer was lost, so answer true for a payment that is cancelled already.",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundConfirmPaymentCancellation(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionRequestId=TransactionRequestId(transactionRequestIdExample.value),
      transactionId=TransactionId(transactionIdExample.value),
      challengeId=challengeIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundConfirmPaymentCancellation(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getTransactionRequestTypeChargesDoc = MessageDoc(
    process = "obp.getTransactionRequestTypeCharges",
    messageFormat = messageFormat,
    description = "Get Transaction Request Type Charges",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetTransactionRequestTypeCharges(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      viewId=ViewId(viewIdExample.value),
      transactionRequestTypes=List(TransactionRequestType(transactionRequestTypesExample.value)))
    ),
    exampleInboundMessage = (
     InBoundGetTransactionRequestTypeCharges(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( TransactionRequestTypeChargeCommons(transactionRequestTypeId="string",
      bankId=bankIdExample.value,
      chargeCurrency="string",
      chargeAmount="string",
      chargeSummary="string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createCounterpartyDoc = MessageDoc(
    process = "obp.createCounterparty",
    messageFormat = messageFormat,
    description = "Create Counterparty",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateCounterparty(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      name=nameExample.value,
      description=descriptionExample.value,
      currency=currencyExample.value,
      createdByUserId=createdByUserIdExample.value,
      thisBankId=thisBankIdExample.value,
      thisAccountId=thisAccountIdExample.value,
      thisViewId=thisViewIdExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value,
      otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      isBeneficiary=isBeneficiaryExample.value.toBoolean,
      bespoke=List( CounterpartyBespoke(key=keyExample.value,
      value=valueExample.value)))
    ),
    exampleInboundMessage = (
     InBoundCreateCounterparty(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CounterpartyTraitCommons(createdByUserId=createdByUserIdExample.value,
      name=nameExample.value,
      description=descriptionExample.value,
      currency=currencyExample.value,
      thisBankId=thisBankIdExample.value,
      thisAccountId=thisAccountIdExample.value,
      thisViewId=thisViewIdExample.value,
      counterpartyId=counterpartyIdExample.value,
      otherAccountRoutingScheme=otherAccountRoutingSchemeExample.value,
      otherAccountRoutingAddress=otherAccountRoutingAddressExample.value,
      otherAccountSecondaryRoutingScheme=otherAccountSecondaryRoutingSchemeExample.value,
      otherAccountSecondaryRoutingAddress=otherAccountSecondaryRoutingAddressExample.value,
      otherBankRoutingScheme=otherBankRoutingSchemeExample.value,
      otherBankRoutingAddress=otherBankRoutingAddressExample.value,
      otherBranchRoutingScheme=otherBranchRoutingSchemeExample.value,
      otherBranchRoutingAddress=otherBranchRoutingAddressExample.value,
      isBeneficiary=isBeneficiaryExample.value.toBoolean,
      bespoke=List( CounterpartyBespoke(key=keyExample.value,
      value=valueExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def checkCustomerNumberAvailableDoc = MessageDoc(
    process = "obp.checkCustomerNumberAvailable",
    messageFormat = messageFormat,
    description = "Check Customer Number Available",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCheckCustomerNumberAvailable(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      customerNumber=customerNumberExample.value)
    ),
    exampleInboundMessage = (
     InBoundCheckCustomerNumberAvailable(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createCustomerDoc = MessageDoc(
    process = "obp.createCustomer",
    messageFormat = messageFormat,
    description = "Create Customer",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateCustomer(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      legalName=legalNameExample.value,
      mobileNumber=mobileNumberExample.value,
      email=emailExample.value,
      faceImage= CustomerFaceImage(date=toDate(customerFaceImageDateExample),
      url=urlExample.value),
      dateOfBirth=toDate(dateOfBirthExample),
      relationshipStatus=relationshipStatusExample.value,
      dependents=dependentsExample.value.toInt,
      dobOfDependents=dobOfDependentsExample.value.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toList,
      highestEducationAttained=highestEducationAttainedExample.value,
      employmentStatus=employmentStatusExample.value,
      kycStatus=kycStatusExample.value.toBoolean,
      lastOkDate=toDate(outBoundCreateCustomerLastOkDateExample),
      creditRating=Some( CreditRating(rating=ratingExample.value,
      source=sourceExample.value)),
      creditLimit=Some( AmountOfMoney(currency=currencyExample.value,
      amount=creditLimitAmountExample.value)),
      title=titleExample.value,
      branchId=branchIdExample.value,
      nameSuffix=nameSuffixExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreateCustomer(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CustomerCommons(customerId=customerIdExample.value,
      bankId=bankIdExample.value,
      number=customerNumberExample.value,
      legalName=legalNameExample.value,
      mobileNumber=mobileNumberExample.value,
      email=emailExample.value,
      faceImage= CustomerFaceImage(date=toDate(customerFaceImageDateExample),
      url=urlExample.value),
      dateOfBirth=toDate(dateOfBirthExample),
      relationshipStatus=relationshipStatusExample.value,
      dependents=dependentsExample.value.toInt,
      dobOfDependents=dobOfDependentsExample.value.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toList,
      highestEducationAttained=highestEducationAttainedExample.value,
      employmentStatus=employmentStatusExample.value,
      creditRating= CreditRating(rating=ratingExample.value,
      source=sourceExample.value),
      creditLimit= CreditLimit(currency=currencyExample.value,
      amount=creditLimitAmountExample.value),
      kycStatus=kycStatusExample.value.toBoolean,
      lastOkDate=toDate(customerLastOkDateExample),
      title=customerTitleExample.value,
      branchId=branchIdExample.value,
      nameSuffix=nameSuffixExample.value,
      customerType=Some(customerTypeExample.value),
      parentCustomerId=Some(parentCustomerIdExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def updateCustomerScaDataDoc = MessageDoc(
    process = "obp.updateCustomerScaData",
    messageFormat = messageFormat,
    description = "Update Customer Sca Data",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundUpdateCustomerScaData(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerId=customerIdExample.value,
      mobileNumber=Some(mobileNumberExample.value),
      email=Some(emailExample.value),
      customerNumber=Some(customerNumberExample.value))
    ),
    exampleInboundMessage = (
     InBoundUpdateCustomerScaData(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CustomerCommons(customerId=customerIdExample.value,
      bankId=bankIdExample.value,
      number=customerNumberExample.value,
      legalName=legalNameExample.value,
      mobileNumber=mobileNumberExample.value,
      email=emailExample.value,
      faceImage= CustomerFaceImage(date=toDate(customerFaceImageDateExample),
      url=urlExample.value),
      dateOfBirth=toDate(dateOfBirthExample),
      relationshipStatus=relationshipStatusExample.value,
      dependents=dependentsExample.value.toInt,
      dobOfDependents=dobOfDependentsExample.value.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toList,
      highestEducationAttained=highestEducationAttainedExample.value,
      employmentStatus=employmentStatusExample.value,
      creditRating= CreditRating(rating=ratingExample.value,
      source=sourceExample.value),
      creditLimit= CreditLimit(currency=currencyExample.value,
      amount=creditLimitAmountExample.value),
      kycStatus=kycStatusExample.value.toBoolean,
      lastOkDate=toDate(customerLastOkDateExample),
      title=customerTitleExample.value,
      branchId=branchIdExample.value,
      nameSuffix=nameSuffixExample.value,
      customerType=Some(customerTypeExample.value),
      parentCustomerId=Some(parentCustomerIdExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def updateCustomerCreditDataDoc = MessageDoc(
    process = "obp.updateCustomerCreditData",
    messageFormat = messageFormat,
    description = "Update Customer Credit Data",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundUpdateCustomerCreditData(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerId=customerIdExample.value,
      creditRating=Some(creditRatingExample.value),
      creditSource=Some("string"),
      creditLimit=Some( AmountOfMoney(currency=currencyExample.value,
      amount=creditLimitAmountExample.value)))
    ),
    exampleInboundMessage = (
     InBoundUpdateCustomerCreditData(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CustomerCommons(customerId=customerIdExample.value,
      bankId=bankIdExample.value,
      number=customerNumberExample.value,
      legalName=legalNameExample.value,
      mobileNumber=mobileNumberExample.value,
      email=emailExample.value,
      faceImage= CustomerFaceImage(date=toDate(customerFaceImageDateExample),
      url=urlExample.value),
      dateOfBirth=toDate(dateOfBirthExample),
      relationshipStatus=relationshipStatusExample.value,
      dependents=dependentsExample.value.toInt,
      dobOfDependents=dobOfDependentsExample.value.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toList,
      highestEducationAttained=highestEducationAttainedExample.value,
      employmentStatus=employmentStatusExample.value,
      creditRating= CreditRating(rating=ratingExample.value,
      source=sourceExample.value),
      creditLimit= CreditLimit(currency=currencyExample.value,
      amount=creditLimitAmountExample.value),
      kycStatus=kycStatusExample.value.toBoolean,
      lastOkDate=toDate(customerLastOkDateExample),
      title=customerTitleExample.value,
      branchId=branchIdExample.value,
      nameSuffix=nameSuffixExample.value,
      customerType=Some(customerTypeExample.value),
      parentCustomerId=Some(parentCustomerIdExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def updateCustomerGeneralDataDoc = MessageDoc(
    process = "obp.updateCustomerGeneralData",
    messageFormat = messageFormat,
    description = "Update Customer General Data",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundUpdateCustomerGeneralData(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerId=customerIdExample.value,
      legalName=Some(legalNameExample.value),
      faceImage=Some( CustomerFaceImage(date=toDate(customerFaceImageDateExample),
      url=urlExample.value)),
      dateOfBirth=Some(toDate(dateOfBirthExample)),
      relationshipStatus=Some(relationshipStatusExample.value),
      dependents=Some(dependentsExample.value.toInt),
      highestEducationAttained=Some(highestEducationAttainedExample.value),
      employmentStatus=Some(employmentStatusExample.value),
      title=Some(titleExample.value),
      branchId=Some(branchIdExample.value),
      nameSuffix=Some(nameSuffixExample.value),
      customerType=Some(customerTypeExample.value),
      parentCustomerId=Some(parentCustomerIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundUpdateCustomerGeneralData(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CustomerCommons(customerId=customerIdExample.value,
      bankId=bankIdExample.value,
      number=customerNumberExample.value,
      legalName=legalNameExample.value,
      mobileNumber=mobileNumberExample.value,
      email=emailExample.value,
      faceImage= CustomerFaceImage(date=toDate(customerFaceImageDateExample),
      url=urlExample.value),
      dateOfBirth=toDate(dateOfBirthExample),
      relationshipStatus=relationshipStatusExample.value,
      dependents=dependentsExample.value.toInt,
      dobOfDependents=dobOfDependentsExample.value.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toList,
      highestEducationAttained=highestEducationAttainedExample.value,
      employmentStatus=employmentStatusExample.value,
      creditRating= CreditRating(rating=ratingExample.value,
      source=sourceExample.value),
      creditLimit= CreditLimit(currency=currencyExample.value,
      amount=creditLimitAmountExample.value),
      kycStatus=kycStatusExample.value.toBoolean,
      lastOkDate=toDate(customerLastOkDateExample),
      title=customerTitleExample.value,
      branchId=branchIdExample.value,
      nameSuffix=nameSuffixExample.value,
      customerType=Some(customerTypeExample.value),
      parentCustomerId=Some(parentCustomerIdExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCustomersByUserIdDoc = MessageDoc(
    process = "obp.getCustomersByUserId",
    messageFormat = messageFormat,
    description = "Get Customers By User Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCustomersByUserId(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      userId=userIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetCustomersByUserId(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( CustomerCommons(customerId=customerIdExample.value,
      bankId=bankIdExample.value,
      number=customerNumberExample.value,
      legalName=legalNameExample.value,
      mobileNumber=mobileNumberExample.value,
      email=emailExample.value,
      faceImage= CustomerFaceImage(date=toDate(customerFaceImageDateExample),
      url=urlExample.value),
      dateOfBirth=toDate(dateOfBirthExample),
      relationshipStatus=relationshipStatusExample.value,
      dependents=dependentsExample.value.toInt,
      dobOfDependents=dobOfDependentsExample.value.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toList,
      highestEducationAttained=highestEducationAttainedExample.value,
      employmentStatus=employmentStatusExample.value,
      creditRating= CreditRating(rating=ratingExample.value,
      source=sourceExample.value),
      creditLimit= CreditLimit(currency=currencyExample.value,
      amount=creditLimitAmountExample.value),
      kycStatus=kycStatusExample.value.toBoolean,
      lastOkDate=toDate(customerLastOkDateExample),
      title=customerTitleExample.value,
      branchId=branchIdExample.value,
      nameSuffix=nameSuffixExample.value,
      customerType=Some(customerTypeExample.value),
      parentCustomerId=Some(parentCustomerIdExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCustomerByCustomerIdDoc = MessageDoc(
    process = "obp.getCustomerByCustomerId",
    messageFormat = messageFormat,
    description = "Get Customer By Customer Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCustomerByCustomerId(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerId=customerIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetCustomerByCustomerId(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CustomerCommons(customerId=customerIdExample.value,
      bankId=bankIdExample.value,
      number=customerNumberExample.value,
      legalName=legalNameExample.value,
      mobileNumber=mobileNumberExample.value,
      email=emailExample.value,
      faceImage= CustomerFaceImage(date=toDate(customerFaceImageDateExample),
      url=urlExample.value),
      dateOfBirth=toDate(dateOfBirthExample),
      relationshipStatus=relationshipStatusExample.value,
      dependents=dependentsExample.value.toInt,
      dobOfDependents=dobOfDependentsExample.value.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toList,
      highestEducationAttained=highestEducationAttainedExample.value,
      employmentStatus=employmentStatusExample.value,
      creditRating= CreditRating(rating=ratingExample.value,
      source=sourceExample.value),
      creditLimit= CreditLimit(currency=currencyExample.value,
      amount=creditLimitAmountExample.value),
      kycStatus=kycStatusExample.value.toBoolean,
      lastOkDate=toDate(customerLastOkDateExample),
      title=customerTitleExample.value,
      branchId=branchIdExample.value,
      nameSuffix=nameSuffixExample.value,
      customerType=Some(customerTypeExample.value),
      parentCustomerId=Some(parentCustomerIdExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCustomerByCustomerNumberDoc = MessageDoc(
    process = "obp.getCustomerByCustomerNumber",
    messageFormat = messageFormat,
    description = "Get Customer By Customer Number",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCustomerByCustomerNumber(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerNumber=customerNumberExample.value,
      bankId=BankId(bankIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetCustomerByCustomerNumber(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CustomerCommons(customerId=customerIdExample.value,
      bankId=bankIdExample.value,
      number=customerNumberExample.value,
      legalName=legalNameExample.value,
      mobileNumber=mobileNumberExample.value,
      email=emailExample.value,
      faceImage= CustomerFaceImage(date=toDate(customerFaceImageDateExample),
      url=urlExample.value),
      dateOfBirth=toDate(dateOfBirthExample),
      relationshipStatus=relationshipStatusExample.value,
      dependents=dependentsExample.value.toInt,
      dobOfDependents=dobOfDependentsExample.value.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toList,
      highestEducationAttained=highestEducationAttainedExample.value,
      employmentStatus=employmentStatusExample.value,
      creditRating= CreditRating(rating=ratingExample.value,
      source=sourceExample.value),
      creditLimit= CreditLimit(currency=currencyExample.value,
      amount=creditLimitAmountExample.value),
      kycStatus=kycStatusExample.value.toBoolean,
      lastOkDate=toDate(customerLastOkDateExample),
      title=customerTitleExample.value,
      branchId=branchIdExample.value,
      nameSuffix=nameSuffixExample.value,
      customerType=Some(customerTypeExample.value),
      parentCustomerId=Some(parentCustomerIdExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCustomerAddressDoc = MessageDoc(
    process = "obp.getCustomerAddress",
    messageFormat = messageFormat,
    description = "Get Customer Address",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCustomerAddress(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerId=customerIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetCustomerAddress(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( CustomerAddressCommons(customerId=customerIdExample.value,
      customerAddressId=customerAddressIdExample.value,
      line1=line1Example.value,
      line2=line2Example.value,
      line3=line3Example.value,
      city=cityExample.value,
      county=countyExample.value,
      state=stateExample.value,
      postcode=postcodeExample.value,
      countryCode=countryCodeExample.value,
      status=statusExample.value,
      tags=tagsExample.value,
      insertDate=toDate(insertDateExample))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createCustomerAddressDoc = MessageDoc(
    process = "obp.createCustomerAddress",
    messageFormat = messageFormat,
    description = "Create Customer Address",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateCustomerAddress(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerId=customerIdExample.value,
      line1=line1Example.value,
      line2=line2Example.value,
      line3=line3Example.value,
      city=cityExample.value,
      county=countyExample.value,
      state=stateExample.value,
      postcode=postcodeExample.value,
      countryCode=countryCodeExample.value,
      tags=tagsExample.value,
      status=statusExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreateCustomerAddress(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CustomerAddressCommons(customerId=customerIdExample.value,
      customerAddressId=customerAddressIdExample.value,
      line1=line1Example.value,
      line2=line2Example.value,
      line3=line3Example.value,
      city=cityExample.value,
      county=countyExample.value,
      state=stateExample.value,
      postcode=postcodeExample.value,
      countryCode=countryCodeExample.value,
      status=statusExample.value,
      tags=tagsExample.value,
      insertDate=toDate(insertDateExample)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def updateCustomerAddressDoc = MessageDoc(
    process = "obp.updateCustomerAddress",
    messageFormat = messageFormat,
    description = "Update Customer Address",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundUpdateCustomerAddress(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerAddressId=customerAddressIdExample.value,
      line1=line1Example.value,
      line2=line2Example.value,
      line3=line3Example.value,
      city=cityExample.value,
      county=countyExample.value,
      state=stateExample.value,
      postcode=postcodeExample.value,
      countryCode=countryCodeExample.value,
      tags=tagsExample.value,
      status=statusExample.value)
    ),
    exampleInboundMessage = (
     InBoundUpdateCustomerAddress(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CustomerAddressCommons(customerId=customerIdExample.value,
      customerAddressId=customerAddressIdExample.value,
      line1=line1Example.value,
      line2=line2Example.value,
      line3=line3Example.value,
      city=cityExample.value,
      county=countyExample.value,
      state=stateExample.value,
      postcode=postcodeExample.value,
      countryCode=countryCodeExample.value,
      status=statusExample.value,
      tags=tagsExample.value,
      insertDate=toDate(insertDateExample)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def deleteCustomerAddressDoc = MessageDoc(
    process = "obp.deleteCustomerAddress",
    messageFormat = messageFormat,
    description = "Delete Customer Address",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundDeleteCustomerAddress(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerAddressId=customerAddressIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundDeleteCustomerAddress(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createTaxResidenceDoc = MessageDoc(
    process = "obp.createTaxResidence",
    messageFormat = messageFormat,
    description = "Create Tax Residence",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateTaxResidence(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerId=customerIdExample.value,
      domain=domainExample.value,
      taxNumber=taxNumberExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreateTaxResidence(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= TaxResidenceCommons(customerId=customerIdExample.value,
      taxResidenceId=taxResidenceIdExample.value,
      domain=domainExample.value,
      taxNumber=taxNumberExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getTaxResidenceDoc = MessageDoc(
    process = "obp.getTaxResidence",
    messageFormat = messageFormat,
    description = "Get Tax Residence",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetTaxResidence(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerId=customerIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetTaxResidence(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( TaxResidenceCommons(customerId=customerIdExample.value,
      taxResidenceId=taxResidenceIdExample.value,
      domain=domainExample.value,
      taxNumber=taxNumberExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def deleteTaxResidenceDoc = MessageDoc(
    process = "obp.deleteTaxResidence",
    messageFormat = messageFormat,
    description = "Delete Tax Residence",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundDeleteTaxResidence(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      taxResourceId="string")
    ),
    exampleInboundMessage = (
     InBoundDeleteTaxResidence(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCustomersDoc = MessageDoc(
    process = "obp.getCustomers",
    messageFormat = messageFormat,
    description = "Get Customers",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCustomers(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      limit=limitExample.value.toInt,
      offset=offsetExample.value.toInt,
      fromDate=fromDateExample.value,
      toDate=toDateExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetCustomers(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( CustomerCommons(customerId=customerIdExample.value,
      bankId=bankIdExample.value,
      number=customerNumberExample.value,
      legalName=legalNameExample.value,
      mobileNumber=mobileNumberExample.value,
      email=emailExample.value,
      faceImage= CustomerFaceImage(date=toDate(customerFaceImageDateExample),
      url=urlExample.value),
      dateOfBirth=toDate(dateOfBirthExample),
      relationshipStatus=relationshipStatusExample.value,
      dependents=dependentsExample.value.toInt,
      dobOfDependents=dobOfDependentsExample.value.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toList,
      highestEducationAttained=highestEducationAttainedExample.value,
      employmentStatus=employmentStatusExample.value,
      creditRating= CreditRating(rating=ratingExample.value,
      source=sourceExample.value),
      creditLimit= CreditLimit(currency=currencyExample.value,
      amount=creditLimitAmountExample.value),
      kycStatus=kycStatusExample.value.toBoolean,
      lastOkDate=toDate(customerLastOkDateExample),
      title=customerTitleExample.value,
      branchId=branchIdExample.value,
      nameSuffix=nameSuffixExample.value,
      customerType=Some(customerTypeExample.value),
      parentCustomerId=Some(parentCustomerIdExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCustomersByCustomerPhoneNumberDoc = MessageDoc(
    process = "obp.getCustomersByCustomerPhoneNumber",
    messageFormat = messageFormat,
    description = "Get Customers By Customer Phone Number",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCustomersByCustomerPhoneNumber(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      phoneNumber=phoneNumberExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetCustomersByCustomerPhoneNumber(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( CustomerCommons(customerId=customerIdExample.value,
      bankId=bankIdExample.value,
      number=customerNumberExample.value,
      legalName=legalNameExample.value,
      mobileNumber=mobileNumberExample.value,
      email=emailExample.value,
      faceImage= CustomerFaceImage(date=toDate(customerFaceImageDateExample),
      url=urlExample.value),
      dateOfBirth=toDate(dateOfBirthExample),
      relationshipStatus=relationshipStatusExample.value,
      dependents=dependentsExample.value.toInt,
      dobOfDependents=dobOfDependentsExample.value.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toList,
      highestEducationAttained=highestEducationAttainedExample.value,
      employmentStatus=employmentStatusExample.value,
      creditRating= CreditRating(rating=ratingExample.value,
      source=sourceExample.value),
      creditLimit= CreditLimit(currency=currencyExample.value,
      amount=creditLimitAmountExample.value),
      kycStatus=kycStatusExample.value.toBoolean,
      lastOkDate=toDate(customerLastOkDateExample),
      title=customerTitleExample.value,
      branchId=branchIdExample.value,
      nameSuffix=nameSuffixExample.value,
      customerType=Some(customerTypeExample.value),
      parentCustomerId=Some(parentCustomerIdExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCheckbookOrdersDoc = MessageDoc(
    process = "obp.getCheckbookOrders",
    messageFormat = messageFormat,
    description = "Get Checkbook Orders",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCheckbookOrders(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=bankIdExample.value,
      accountId=accountIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetCheckbookOrders(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CheckbookOrdersJson(account= AccountV310Json(bank_id=bank_idExample.value,
      account_id=account_idExample.value,
      account_type="string",
      account_routings=List( AccountRoutingJsonV121(scheme=schemeExample.value,
      address=addressExample.value)),
      branch_routings=List( BranchRoutingJsonV141(scheme=schemeExample.value,
      address=addressExample.value))),
      orders=List(OrderJson( OrderObjectJson(order_id="string",
      order_date="string",
      number_of_checkbooks="string",
      distribution_channel="string",
      status=statusExample.value,
      first_check_number="string",
      shipping_code="string")))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getStatusOfCreditCardOrderDoc = MessageDoc(
    process = "obp.getStatusOfCreditCardOrder",
    messageFormat = messageFormat,
    description = "Get Status Of Credit Card Order",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetStatusOfCreditCardOrder(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=bankIdExample.value,
      accountId=accountIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetStatusOfCreditCardOrder(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( CardObjectJson(card_type="string",
      card_description="string",
      use_type="string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createUserAuthContextDoc = MessageDoc(
    process = "obp.createUserAuthContext",
    messageFormat = messageFormat,
    description = "Create User Auth Context",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateUserAuthContext(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      userId=userIdExample.value,
      key=keyExample.value,
      value=valueExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreateUserAuthContext(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= UserAuthContextCommons(userAuthContextId=userAuthContextIdExample.value,
      userId=userIdExample.value,
      key=keyExample.value,
      value=valueExample.value,
      timeStamp=toDate(timeStampExample),
      consumerId=consumerIdExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createUserAuthContextUpdateDoc = MessageDoc(
    process = "obp.createUserAuthContextUpdate",
    messageFormat = messageFormat,
    description = "Create User Auth Context Update",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateUserAuthContextUpdate(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      userId=userIdExample.value,
      key=keyExample.value,
      value=valueExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreateUserAuthContextUpdate(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= UserAuthContextUpdateCommons(userAuthContextUpdateId=userAuthContextUpdateIdExample.value,
      userId=userIdExample.value,
      key=keyExample.value,
      value=valueExample.value,
      challenge=challengeExample.value,
      status=statusExample.value,
      consumerId=consumerIdExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def deleteUserAuthContextsDoc = MessageDoc(
    process = "obp.deleteUserAuthContexts",
    messageFormat = messageFormat,
    description = "Delete User Auth Contexts",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundDeleteUserAuthContexts(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      userId=userIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundDeleteUserAuthContexts(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def deleteUserAuthContextByIdDoc = MessageDoc(
    process = "obp.deleteUserAuthContextById",
    messageFormat = messageFormat,
    description = "Delete User Auth Context By Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundDeleteUserAuthContextById(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      userAuthContextId=userAuthContextIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundDeleteUserAuthContextById(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getUserAuthContextsDoc = MessageDoc(
    process = "obp.getUserAuthContexts",
    messageFormat = messageFormat,
    description = "Get User Auth Contexts",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetUserAuthContexts(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      userId=userIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetUserAuthContexts(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( UserAuthContextCommons(userAuthContextId=userAuthContextIdExample.value,
      userId=userIdExample.value,
      key=keyExample.value,
      value=valueExample.value,
      timeStamp=toDate(timeStampExample),
      consumerId=consumerIdExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createOrUpdateProductAttributeDoc = MessageDoc(
    process = "obp.createOrUpdateProductAttribute",
    messageFormat = messageFormat,
    description = "Create Or Update Product Attribute",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateOrUpdateProductAttribute(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      productCode=ProductCode(productCodeExample.value),
      productAttributeId=Some(productAttributeIdExample.value),
      name=nameExample.value,
      productAttributeType=com.openbankproject.commons.model.enums.ProductAttributeType.example,
      value=valueExample.value,
      isActive=Some(isActiveExample.value.toBoolean))
    ),
    exampleInboundMessage = (
     InBoundCreateOrUpdateProductAttribute(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= ProductAttributeCommons(bankId=BankId(bankIdExample.value),
      productCode=ProductCode(productCodeExample.value),
      productAttributeId=productAttributeIdExample.value,
      name=nameExample.value,
      attributeType=com.openbankproject.commons.model.enums.ProductAttributeType.example,
      value=valueExample.value,
      isActive=Some(isActiveExample.value.toBoolean)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBankAttributesByBankDoc = MessageDoc(
    process = "obp.getBankAttributesByBank",
    messageFormat = messageFormat,
    description = "Get Bank Attributes By Bank",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBankAttributesByBank(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetBankAttributesByBank(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( BankAttributeTraitCommons(bankId=BankId(bankIdExample.value),
      bankAttributeId="string",
      attributeType=com.openbankproject.commons.model.enums.BankAttributeType.example,
      name=nameExample.value,
      value=valueExample.value,
      isActive=Some(isActiveExample.value.toBoolean))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getProductAttributeByIdDoc = MessageDoc(
    process = "obp.getProductAttributeById",
    messageFormat = messageFormat,
    description = "Get Product Attribute By Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetProductAttributeById(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      productAttributeId=productAttributeIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetProductAttributeById(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= ProductAttributeCommons(bankId=BankId(bankIdExample.value),
      productCode=ProductCode(productCodeExample.value),
      productAttributeId=productAttributeIdExample.value,
      name=nameExample.value,
      attributeType=com.openbankproject.commons.model.enums.ProductAttributeType.example,
      value=valueExample.value,
      isActive=Some(isActiveExample.value.toBoolean)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getProductAttributesByBankAndCodeDoc = MessageDoc(
    process = "obp.getProductAttributesByBankAndCode",
    messageFormat = messageFormat,
    description = "Get Product Attributes By Bank And Code",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetProductAttributesByBankAndCode(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bank=BankId(bankExample.value),
      productCode=ProductCode(productCodeExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetProductAttributesByBankAndCode(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( ProductAttributeCommons(bankId=BankId(bankIdExample.value),
      productCode=ProductCode(productCodeExample.value),
      productAttributeId=productAttributeIdExample.value,
      name=nameExample.value,
      attributeType=com.openbankproject.commons.model.enums.ProductAttributeType.example,
      value=valueExample.value,
      isActive=Some(isActiveExample.value.toBoolean))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def deleteProductAttributeDoc = MessageDoc(
    process = "obp.deleteProductAttribute",
    messageFormat = messageFormat,
    description = "Delete Product Attribute",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundDeleteProductAttribute(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      productAttributeId=productAttributeIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundDeleteProductAttribute(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getAccountAttributeByIdDoc = MessageDoc(
    process = "obp.getAccountAttributeById",
    messageFormat = messageFormat,
    description = "Get Account Attribute By Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetAccountAttributeById(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      accountAttributeId=accountAttributeIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetAccountAttributeById(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= AccountAttributeCommons(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      productCode=ProductCode(productCodeExample.value),
      accountAttributeId=accountAttributeIdExample.value,
      name=nameExample.value,
      attributeType=com.openbankproject.commons.model.enums.AccountAttributeType.example,
      value=valueExample.value,
      productInstanceCode=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getTransactionAttributeByIdDoc = MessageDoc(
    process = "obp.getTransactionAttributeById",
    messageFormat = messageFormat,
    description = "Get Transaction Attribute By Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetTransactionAttributeById(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      transactionAttributeId=transactionAttributeIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetTransactionAttributeById(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= TransactionAttributeCommons(bankId=BankId(bankIdExample.value),
      transactionId=TransactionId(transactionIdExample.value),
      transactionAttributeId=transactionAttributeIdExample.value,
      attributeType=com.openbankproject.commons.model.enums.TransactionAttributeType.example,
      name=transactionAttributeNameExample.value,
      value=transactionAttributeValueExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createOrUpdateAccountAttributeDoc = MessageDoc(
    process = "obp.createOrUpdateAccountAttribute",
    messageFormat = messageFormat,
    description = "Create Or Update Account Attribute",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateOrUpdateAccountAttribute(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      productCode=ProductCode(productCodeExample.value),
      productAttributeId=Some(productAttributeIdExample.value),
      name=nameExample.value,
      accountAttributeType=com.openbankproject.commons.model.enums.AccountAttributeType.example,
      value=valueExample.value,
      productInstanceCode=Some("string"))
    ),
    exampleInboundMessage = (
     InBoundCreateOrUpdateAccountAttribute(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= AccountAttributeCommons(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      productCode=ProductCode(productCodeExample.value),
      accountAttributeId=accountAttributeIdExample.value,
      name=nameExample.value,
      attributeType=com.openbankproject.commons.model.enums.AccountAttributeType.example,
      value=valueExample.value,
      productInstanceCode=Some("string")))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createOrUpdateCustomerAttributeDoc = MessageDoc(
    process = "obp.createOrUpdateCustomerAttribute",
    messageFormat = messageFormat,
    description = "Create Or Update Customer Attribute",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateOrUpdateCustomerAttribute(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      customerId=CustomerId(customerIdExample.value),
      customerAttributeId=Some(customerAttributeIdExample.value),
      name=nameExample.value,
      attributeType=com.openbankproject.commons.model.enums.CustomerAttributeType.example,
      value=valueExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreateOrUpdateCustomerAttribute(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CustomerAttributeCommons(bankId=BankId(bankIdExample.value),
      customerId=CustomerId(customerIdExample.value),
      customerAttributeId=customerAttributeIdExample.value,
      attributeType=com.openbankproject.commons.model.enums.CustomerAttributeType.example,
      name=customerAttributeNameExample.value,
      value=customerAttributeValueExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createOrUpdateTransactionAttributeDoc = MessageDoc(
    process = "obp.createOrUpdateTransactionAttribute",
    messageFormat = messageFormat,
    description = "Create Or Update Transaction Attribute",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateOrUpdateTransactionAttribute(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      transactionId=TransactionId(transactionIdExample.value),
      transactionAttributeId=Some(transactionAttributeIdExample.value),
      name=nameExample.value,
      attributeType=com.openbankproject.commons.model.enums.TransactionAttributeType.example,
      value=valueExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreateOrUpdateTransactionAttribute(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= TransactionAttributeCommons(bankId=BankId(bankIdExample.value),
      transactionId=TransactionId(transactionIdExample.value),
      transactionAttributeId=transactionAttributeIdExample.value,
      attributeType=com.openbankproject.commons.model.enums.TransactionAttributeType.example,
      name=transactionAttributeNameExample.value,
      value=transactionAttributeValueExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createAccountAttributesDoc = MessageDoc(
    process = "obp.createAccountAttributes",
    messageFormat = messageFormat,
    description = "Create Account Attributes",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateAccountAttributes(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      productCode=ProductCode(productCodeExample.value),
      accountAttributes=List( ProductAttributeCommons(bankId=BankId(bankIdExample.value),
      productCode=ProductCode(productCodeExample.value),
      productAttributeId=productAttributeIdExample.value,
      name=nameExample.value,
      attributeType=com.openbankproject.commons.model.enums.ProductAttributeType.example,
      value=valueExample.value,
      isActive=Some(isActiveExample.value.toBoolean))),
      productInstanceCode=Some("string"))
    ),
    exampleInboundMessage = (
     InBoundCreateAccountAttributes(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( AccountAttributeCommons(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      productCode=ProductCode(productCodeExample.value),
      accountAttributeId=accountAttributeIdExample.value,
      name=nameExample.value,
      attributeType=com.openbankproject.commons.model.enums.AccountAttributeType.example,
      value=valueExample.value,
      productInstanceCode=Some("string"))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getAccountAttributesByAccountDoc = MessageDoc(
    process = "obp.getAccountAttributesByAccount",
    messageFormat = messageFormat,
    description = "Get Account Attributes By Account",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetAccountAttributesByAccount(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetAccountAttributesByAccount(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( AccountAttributeCommons(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      productCode=ProductCode(productCodeExample.value),
      accountAttributeId=accountAttributeIdExample.value,
      name=nameExample.value,
      attributeType=com.openbankproject.commons.model.enums.AccountAttributeType.example,
      value=valueExample.value,
      productInstanceCode=Some("string"))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCustomerAttributesDoc = MessageDoc(
    process = "obp.getCustomerAttributes",
    messageFormat = messageFormat,
    description = "Get Customer Attributes",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCustomerAttributes(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      customerId=CustomerId(customerIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetCustomerAttributes(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( CustomerAttributeCommons(bankId=BankId(bankIdExample.value),
      customerId=CustomerId(customerIdExample.value),
      customerAttributeId=customerAttributeIdExample.value,
      attributeType=com.openbankproject.commons.model.enums.CustomerAttributeType.example,
      name=customerAttributeNameExample.value,
      value=customerAttributeValueExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCustomerIdsByAttributeNameValuesDoc = MessageDoc(
    process = "obp.getCustomerIdsByAttributeNameValues",
    messageFormat = messageFormat,
    description = "Get Customer Ids By Attribute Name Values",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCustomerIdsByAttributeNameValues(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      nameValues=Map("some_name" -> List("name1", "name2")))
    ),
    exampleInboundMessage = (
     InBoundGetCustomerIdsByAttributeNameValues(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=listExample.value.replace("[","").replace("]","").split(",").toList)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCustomerAttributesForCustomersDoc = MessageDoc(
    process = "obp.getCustomerAttributesForCustomers",
    messageFormat = messageFormat,
    description = "Get Customer Attributes For Customers",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCustomerAttributesForCustomers(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customers=List( CustomerCommons(customerId=customerIdExample.value,
      bankId=bankIdExample.value,
      number=customerNumberExample.value,
      legalName=legalNameExample.value,
      mobileNumber=mobileNumberExample.value,
      email=emailExample.value,
      faceImage= CustomerFaceImage(date=toDate(customerFaceImageDateExample),
      url=urlExample.value),
      dateOfBirth=toDate(dateOfBirthExample),
      relationshipStatus=relationshipStatusExample.value,
      dependents=dependentsExample.value.toInt,
      dobOfDependents=dobOfDependentsExample.value.replace("[","").replace("]","").split(",").map(parseDate).flatMap(_.toSeq).toList,
      highestEducationAttained=highestEducationAttainedExample.value,
      employmentStatus=employmentStatusExample.value,
      creditRating= CreditRating(rating=ratingExample.value,
      source=sourceExample.value),
      creditLimit= CreditLimit(currency=currencyExample.value,
      amount=creditLimitAmountExample.value),
      kycStatus=kycStatusExample.value.toBoolean,
      lastOkDate=toDate(customerLastOkDateExample),
      title=customerTitleExample.value,
      branchId=branchIdExample.value,
      nameSuffix=nameSuffixExample.value,
      customerType=Some(customerTypeExample.value),
      parentCustomerId=Some(parentCustomerIdExample.value))))
    ),
    exampleInboundMessage = (
     InBoundGetCustomerAttributesForCustomers(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= List(
         CustomerAndAttribute(
             MessageDocsSwaggerDefinitions.customerCommons,
             List(MessageDocsSwaggerDefinitions.customerAttribute)
          )
         )
      )
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getTransactionIdsByAttributeNameValuesDoc = MessageDoc(
    process = "obp.getTransactionIdsByAttributeNameValues",
    messageFormat = messageFormat,
    description = "Get Transaction Ids By Attribute Name Values",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetTransactionIdsByAttributeNameValues(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      nameValues=Map("some_name" -> List("name1", "name2")))
    ),
    exampleInboundMessage = (
     InBoundGetTransactionIdsByAttributeNameValues(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=listExample.value.replace("[","").replace("]","").split(",").toList)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getTransactionAttributesDoc = MessageDoc(
    process = "obp.getTransactionAttributes",
    messageFormat = messageFormat,
    description = "Get Transaction Attributes",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetTransactionAttributes(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      transactionId=TransactionId(transactionIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetTransactionAttributes(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( TransactionAttributeCommons(bankId=BankId(bankIdExample.value),
      transactionId=TransactionId(transactionIdExample.value),
      transactionAttributeId=transactionAttributeIdExample.value,
      attributeType=com.openbankproject.commons.model.enums.TransactionAttributeType.example,
      name=transactionAttributeNameExample.value,
      value=transactionAttributeValueExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCustomerAttributeByIdDoc = MessageDoc(
    process = "obp.getCustomerAttributeById",
    messageFormat = messageFormat,
    description = "Get Customer Attribute By Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCustomerAttributeById(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerAttributeId=customerAttributeIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetCustomerAttributeById(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CustomerAttributeCommons(bankId=BankId(bankIdExample.value),
      customerId=CustomerId(customerIdExample.value),
      customerAttributeId=customerAttributeIdExample.value,
      attributeType=com.openbankproject.commons.model.enums.CustomerAttributeType.example,
      name=customerAttributeNameExample.value,
      value=customerAttributeValueExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createOrUpdateCardAttributeDoc = MessageDoc(
    process = "obp.createOrUpdateCardAttribute",
    messageFormat = messageFormat,
    description = "Create Or Update Card Attribute",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateOrUpdateCardAttribute(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=Some(BankId(bankIdExample.value)),
      cardId=Some(cardIdExample.value),
      cardAttributeId=Some(cardAttributeIdExample.value),
      name=nameExample.value,
      cardAttributeType=com.openbankproject.commons.model.enums.CardAttributeType.example,
      value=valueExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreateOrUpdateCardAttribute(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CardAttributeCommons(bankId=Some(BankId(bankIdExample.value)),
      cardId=Some(cardIdExample.value),
      cardAttributeId=Some(cardAttributeIdExample.value),
      name=cardAttributeNameExample.value,
      attributeType=com.openbankproject.commons.model.enums.CardAttributeType.example,
      value=cardAttributeValueExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCardAttributeByIdDoc = MessageDoc(
    process = "obp.getCardAttributeById",
    messageFormat = messageFormat,
    description = "Get Card Attribute By Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCardAttributeById(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      cardAttributeId=cardAttributeIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetCardAttributeById(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CardAttributeCommons(bankId=Some(BankId(bankIdExample.value)),
      cardId=Some(cardIdExample.value),
      cardAttributeId=Some(cardAttributeIdExample.value),
      name=cardAttributeNameExample.value,
      attributeType=com.openbankproject.commons.model.enums.CardAttributeType.example,
      value=cardAttributeValueExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getCardAttributesFromProviderDoc = MessageDoc(
    process = "obp.getCardAttributesFromProvider",
    messageFormat = messageFormat,
    description = "Get Card Attributes From Provider",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetCardAttributesFromProvider(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      cardId=cardIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetCardAttributesFromProvider(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( CardAttributeCommons(bankId=Some(BankId(bankIdExample.value)),
      cardId=Some(cardIdExample.value),
      cardAttributeId=Some(cardAttributeIdExample.value),
      name=cardAttributeNameExample.value,
      attributeType=com.openbankproject.commons.model.enums.CardAttributeType.example,
      value=cardAttributeValueExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createAccountApplicationDoc = MessageDoc(
    process = "obp.createAccountApplication",
    messageFormat = messageFormat,
    description = "Create Account Application",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateAccountApplication(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      productCode=ProductCode(productCodeExample.value),
      userId=Some(userIdExample.value),
      customerId=Some(customerIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundCreateAccountApplication(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= AccountApplicationCommons(accountApplicationId=accountApplicationIdExample.value,
      productCode=ProductCode(productCodeExample.value),
      userId=userIdExample.value,
      customerId=customerIdExample.value,
      dateOfApplication=toDate(dateOfApplicationExample),
      status=statusExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getAllAccountApplicationDoc = MessageDoc(
    process = "obp.getAllAccountApplication",
    messageFormat = messageFormat,
    description = "Get All Account Application",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
          OutBoundGetAllAccountApplication(MessageDocsSwaggerDefinitions.outboundAdapterCallContext)
    ),
    exampleInboundMessage = (
     InBoundGetAllAccountApplication(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( AccountApplicationCommons(accountApplicationId=accountApplicationIdExample.value,
      productCode=ProductCode(productCodeExample.value),
      userId=userIdExample.value,
      customerId=customerIdExample.value,
      dateOfApplication=toDate(dateOfApplicationExample),
      status=statusExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getAccountApplicationByIdDoc = MessageDoc(
    process = "obp.getAccountApplicationById",
    messageFormat = messageFormat,
    description = "Get Account Application By Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetAccountApplicationById(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      accountApplicationId=accountApplicationIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetAccountApplicationById(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= AccountApplicationCommons(accountApplicationId=accountApplicationIdExample.value,
      productCode=ProductCode(productCodeExample.value),
      userId=userIdExample.value,
      customerId=customerIdExample.value,
      dateOfApplication=toDate(dateOfApplicationExample),
      status=statusExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def updateAccountApplicationStatusDoc = MessageDoc(
    process = "obp.updateAccountApplicationStatus",
    messageFormat = messageFormat,
    description = "Update Account Application Status",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundUpdateAccountApplicationStatus(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      accountApplicationId=accountApplicationIdExample.value,
      status=statusExample.value)
    ),
    exampleInboundMessage = (
     InBoundUpdateAccountApplicationStatus(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= AccountApplicationCommons(accountApplicationId=accountApplicationIdExample.value,
      productCode=ProductCode(productCodeExample.value),
      userId=userIdExample.value,
      customerId=customerIdExample.value,
      dateOfApplication=toDate(dateOfApplicationExample),
      status=statusExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getOrCreateProductCollectionDoc = MessageDoc(
    process = "obp.getOrCreateProductCollection",
    messageFormat = messageFormat,
    description = "Get Or Create Product Collection",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetOrCreateProductCollection(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      collectionCode=collectionCodeExample.value,
      productCodes=listExample.value.replace("[","").replace("]","").split(",").toList)
    ),
    exampleInboundMessage = (
     InBoundGetOrCreateProductCollection(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( ProductCollectionCommons(collectionCode=collectionCodeExample.value,
      productCode=productCodeExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getProductCollectionDoc = MessageDoc(
    process = "obp.getProductCollection",
    messageFormat = messageFormat,
    description = "Get Product Collection",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetProductCollection(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      collectionCode=collectionCodeExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetProductCollection(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( ProductCollectionCommons(collectionCode=collectionCodeExample.value,
      productCode=productCodeExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getOrCreateProductCollectionItemDoc = MessageDoc(
    process = "obp.getOrCreateProductCollectionItem",
    messageFormat = messageFormat,
    description = "Get Or Create Product Collection Item",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetOrCreateProductCollectionItem(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      collectionCode=collectionCodeExample.value,
      memberProductCodes=listExample.value.replace("[","").replace("]","").split(",").toList)
    ),
    exampleInboundMessage = (
     InBoundGetOrCreateProductCollectionItem(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( ProductCollectionItemCommons(collectionCode=collectionCodeExample.value,
      memberProductCode=memberProductCodeExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getProductCollectionItemDoc = MessageDoc(
    process = "obp.getProductCollectionItem",
    messageFormat = messageFormat,
    description = "Get Product Collection Item",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetProductCollectionItem(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      collectionCode=collectionCodeExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetProductCollectionItem(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( ProductCollectionItemCommons(collectionCode=collectionCodeExample.value,
      memberProductCode=memberProductCodeExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getProductCollectionItemsTreeDoc = MessageDoc(
    process = "obp.getProductCollectionItemsTree",
    messageFormat = messageFormat,
    description = "Get Product Collection Items Tree",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetProductCollectionItemsTree(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      collectionCode=collectionCodeExample.value,
      bankId=bankIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetProductCollectionItemsTree(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( ProductCollectionItemsTree(productCollectionItem= ProductCollectionItemCommons(collectionCode=collectionCodeExample.value,
      memberProductCode=memberProductCodeExample.value),
      product= ProductCommons(bankId=BankId(bankIdExample.value),
      code=ProductCode(productCodeExample.value),
      parentProductCode=ProductCode(parentProductCodeExample.value),
      name=productNameExample.value,
      category=categoryExample.value,
      family=familyExample.value,
      superFamily=superFamilyExample.value,
      moreInfoUrl=moreInfoUrlExample.value,
      termsAndConditionsUrl=termsAndConditionsUrlExample.value,
      details=detailsExample.value,
      description=descriptionExample.value,
      meta=Meta( License(id=licenseIdExample.value,
      name=licenseNameExample.value))),
      attributes=List( ProductAttributeCommons(bankId=BankId(bankIdExample.value),
      productCode=ProductCode(productCodeExample.value),
      productAttributeId=productAttributeIdExample.value,
      name=nameExample.value,
      attributeType=com.openbankproject.commons.model.enums.ProductAttributeType.example,
      value=valueExample.value,
      isActive=Some(isActiveExample.value.toBoolean))))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createMeetingDoc = MessageDoc(
    process = "obp.createMeeting",
    messageFormat = messageFormat,
    description = "Create Meeting",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateMeeting(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      staffUser= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))),
      customerUser= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))),
      providerId=providerIdExample.value,
      purposeId=purposeIdExample.value,
      when=toDate(whenExample),
      sessionId=sessionIdExample.value,
      customerToken=customerTokenExample.value,
      staffToken=staffTokenExample.value,
      creator= ContactDetails(name=nameExample.value,
      phone=phoneExample.value,
      email=emailExample.value),
      invitees=List( Invitee(contactDetails= ContactDetails(name=nameExample.value,
      phone=phoneExample.value,
      email=emailExample.value),
      status=statusExample.value)))
    ),
    exampleInboundMessage = (
     InBoundCreateMeeting(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= MeetingCommons(meetingId=meetingIdExample.value,
      providerId=providerIdExample.value,
      purposeId=purposeIdExample.value,
      bankId=bankIdExample.value,
      present= MeetingPresent(staffUserId=staffUserIdExample.value,
      customerUserId=customerUserIdExample.value),
      keys= MeetingKeys(sessionId=sessionIdExample.value,
      customerToken=customerTokenExample.value,
      staffToken=staffTokenExample.value),
      when=toDate(whenExample),
      creator= ContactDetails(name=nameExample.value,
      phone=phoneExample.value,
      email=emailExample.value),
      invitees=List( Invitee(contactDetails= ContactDetails(name=nameExample.value,
      phone=phoneExample.value,
      email=emailExample.value),
      status=statusExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getMeetingsDoc = MessageDoc(
    process = "obp.getMeetings",
    messageFormat = messageFormat,
    description = "Get Meetings",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetMeetings(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      user= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))))
    ),
    exampleInboundMessage = (
     InBoundGetMeetings(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( MeetingCommons(meetingId=meetingIdExample.value,
      providerId=providerIdExample.value,
      purposeId=purposeIdExample.value,
      bankId=bankIdExample.value,
      present= MeetingPresent(staffUserId=staffUserIdExample.value,
      customerUserId=customerUserIdExample.value),
      keys= MeetingKeys(sessionId=sessionIdExample.value,
      customerToken=customerTokenExample.value,
      staffToken=staffTokenExample.value),
      when=toDate(whenExample),
      creator= ContactDetails(name=nameExample.value,
      phone=phoneExample.value,
      email=emailExample.value),
      invitees=List( Invitee(contactDetails= ContactDetails(name=nameExample.value,
      phone=phoneExample.value,
      email=emailExample.value),
      status=statusExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getMeetingDoc = MessageDoc(
    process = "obp.getMeeting",
    messageFormat = messageFormat,
    description = "Get Meeting",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetMeeting(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      user= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))),
      meetingId=meetingIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetMeeting(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= MeetingCommons(meetingId=meetingIdExample.value,
      providerId=providerIdExample.value,
      purposeId=purposeIdExample.value,
      bankId=bankIdExample.value,
      present= MeetingPresent(staffUserId=staffUserIdExample.value,
      customerUserId=customerUserIdExample.value),
      keys= MeetingKeys(sessionId=sessionIdExample.value,
      customerToken=customerTokenExample.value,
      staffToken=staffTokenExample.value),
      when=toDate(whenExample),
      creator= ContactDetails(name=nameExample.value,
      phone=phoneExample.value,
      email=emailExample.value),
      invitees=List( Invitee(contactDetails= ContactDetails(name=nameExample.value,
      phone=phoneExample.value,
      email=emailExample.value),
      status=statusExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createOrUpdateKycCheckDoc = MessageDoc(
    process = "obp.createOrUpdateKycCheck",
    messageFormat = messageFormat,
    description = "Create Or Update Kyc Check",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateOrUpdateKycCheck(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=bankIdExample.value,
      customerId=customerIdExample.value,
      id=idExample.value,
      customerNumber=customerNumberExample.value,
      date=toDate(dateExample),
      how=howExample.value,
      staffUserId=staffUserIdExample.value,
      mStaffName="string",
      mSatisfied=true,
      comments=commentsExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreateOrUpdateKycCheck(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= KycCheckCommons(bankId=bankIdExample.value,
      customerId=customerIdExample.value,
      idKycCheck="string",
      customerNumber=customerNumberExample.value,
      date=toDate(dateExample),
      how=howExample.value,
      staffUserId=staffUserIdExample.value,
      staffName=staffNameExample.value,
      satisfied=satisfiedExample.value.toBoolean,
      comments=commentsExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createOrUpdateKycDocumentDoc = MessageDoc(
    process = "obp.createOrUpdateKycDocument",
    messageFormat = messageFormat,
    description = "Create Or Update Kyc Document",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateOrUpdateKycDocument(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=bankIdExample.value,
      customerId=customerIdExample.value,
      id=idExample.value,
      customerNumber=customerNumberExample.value,
      `type`=typeExample.value,
      number=numberExample.value,
      issueDate=toDate(issueDateExample),
      issuePlace=issuePlaceExample.value,
      expiryDate=toDate(expiryDateExample))
    ),
    exampleInboundMessage = (
     InBoundCreateOrUpdateKycDocument(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= KycDocumentCommons(bankId=bankIdExample.value,
      customerId=customerIdExample.value,
      idKycDocument="string",
      customerNumber=customerNumberExample.value,
      `type`=typeExample.value,
      number=numberExample.value,
      issueDate=toDate(issueDateExample),
      issuePlace=issuePlaceExample.value,
      expiryDate=toDate(expiryDateExample)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createOrUpdateKycMediaDoc = MessageDoc(
    process = "obp.createOrUpdateKycMedia",
    messageFormat = messageFormat,
    description = "Create Or Update Kyc Media",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateOrUpdateKycMedia(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=bankIdExample.value,
      customerId=customerIdExample.value,
      id=idExample.value,
      customerNumber=customerNumberExample.value,
      `type`=typeExample.value,
      url=urlExample.value,
      date=toDate(dateExample),
      relatesToKycDocumentId=relatesToKycDocumentIdExample.value,
      relatesToKycCheckId=relatesToKycCheckIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreateOrUpdateKycMedia(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= KycMediaCommons(bankId=bankIdExample.value,
      customerId=customerIdExample.value,
      idKycMedia="string",
      customerNumber=customerNumberExample.value,
      `type`=typeExample.value,
      url=urlExample.value,
      date=toDate(dateExample),
      relatesToKycDocumentId=relatesToKycDocumentIdExample.value,
      relatesToKycCheckId=relatesToKycCheckIdExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createOrUpdateKycStatusDoc = MessageDoc(
    process = "obp.createOrUpdateKycStatus",
    messageFormat = messageFormat,
    description = "Create Or Update Kyc Status",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateOrUpdateKycStatus(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=bankIdExample.value,
      customerId=customerIdExample.value,
      customerNumber=customerNumberExample.value,
      ok=okExample.value.toBoolean,
      date=toDate(dateExample))
    ),
    exampleInboundMessage = (
     InBoundCreateOrUpdateKycStatus(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= KycStatusCommons(bankId=bankIdExample.value,
      customerId=customerIdExample.value,
      customerNumber=customerNumberExample.value,
      ok=okExample.value.toBoolean,
      date=toDate(dateExample)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getKycChecksDoc = MessageDoc(
    process = "obp.getKycChecks",
    messageFormat = messageFormat,
    description = "Get Kyc Checks",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetKycChecks(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerId=customerIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetKycChecks(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( KycCheckCommons(bankId=bankIdExample.value,
      customerId=customerIdExample.value,
      idKycCheck="string",
      customerNumber=customerNumberExample.value,
      date=toDate(dateExample),
      how=howExample.value,
      staffUserId=staffUserIdExample.value,
      staffName=staffNameExample.value,
      satisfied=satisfiedExample.value.toBoolean,
      comments=commentsExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getKycDocumentsDoc = MessageDoc(
    process = "obp.getKycDocuments",
    messageFormat = messageFormat,
    description = "Get Kyc Documents",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetKycDocuments(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerId=customerIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetKycDocuments(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( KycDocumentCommons(bankId=bankIdExample.value,
      customerId=customerIdExample.value,
      idKycDocument="string",
      customerNumber=customerNumberExample.value,
      `type`=typeExample.value,
      number=numberExample.value,
      issueDate=toDate(issueDateExample),
      issuePlace=issuePlaceExample.value,
      expiryDate=toDate(expiryDateExample))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getKycMediasDoc = MessageDoc(
    process = "obp.getKycMedias",
    messageFormat = messageFormat,
    description = "Get Kyc Medias",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetKycMedias(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerId=customerIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetKycMedias(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( KycMediaCommons(bankId=bankIdExample.value,
      customerId=customerIdExample.value,
      idKycMedia="string",
      customerNumber=customerNumberExample.value,
      `type`=typeExample.value,
      url=urlExample.value,
      date=toDate(dateExample),
      relatesToKycDocumentId=relatesToKycDocumentIdExample.value,
      relatesToKycCheckId=relatesToKycCheckIdExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getKycStatusesDoc = MessageDoc(
    process = "obp.getKycStatuses",
    messageFormat = messageFormat,
    description = "Get Kyc Statuses",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetKycStatuses(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerId=customerIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundGetKycStatuses(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( KycStatusCommons(bankId=bankIdExample.value,
      customerId=customerIdExample.value,
      customerNumber=customerNumberExample.value,
      ok=okExample.value.toBoolean,
      date=toDate(dateExample))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createMessageDoc = MessageDoc(
    process = "obp.createMessage",
    messageFormat = messageFormat,
    description = "Create Message",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateMessage(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      user= UserCommons(userPrimaryKey=UserPrimaryKey(123),
      userId=userIdExample.value,
      idGivenByProvider="string",
      provider=providerExample.value,
      emailAddress=emailAddressExample.value,
      name=userNameExample.value,
      createdByConsentId=Some("string"),
      createdByUserInvitationId=Some("string"),
      isDeleted=Some(true),
      lastMarketingAgreementSignedDate=Some(toDate(dateExample))),
      bankId=BankId(bankIdExample.value),
      message=messageExample.value,
      fromDepartment=fromDepartmentExample.value,
      fromPerson=fromPersonExample.value)
    ),
    exampleInboundMessage = (
     InBoundCreateMessage(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= CustomerMessageCommons(messageId="string",
      date=toDate(dateExample),
      message=messageExample.value,
      fromDepartment=fromDepartmentExample.value,
      fromPerson=fromPersonExample.value,
      transport=Some(transportExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def makeHistoricalPaymentDoc = MessageDoc(
    process = "obp.makeHistoricalPayment",
    messageFormat = messageFormat,
    description = "Make Historical Payment",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundMakeHistoricalPayment(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      fromAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      toAccount= BankAccountCommons(accountId=AccountId(accountIdExample.value),
      accountType=accountTypeExample.value,
      balance=BigDecimal(balanceExample.value),
      currency=currencyExample.value,
      name=bankAccountNameExample.value,
      label=labelExample.value,
      number=bankAccountNumberExample.value,
      bankId=BankId(bankIdExample.value),
      lastUpdate=toDate(bankAccountLastUpdateExample),
      branchId=branchIdExample.value,
      accountRoutings=List( AccountRouting(scheme=accountRoutingSchemeExample.value,
      address=accountRoutingAddressExample.value)),
      accountRules=List( AccountRule(scheme=accountRuleSchemeExample.value,
      value=accountRuleValueExample.value)),
      accountHolder=bankAccountAccountHolderExample.value,
      attributes=Some(List( Attribute(name=attributeNameExample.value,
      `type`=attributeTypeExample.value,
      value=attributeValueExample.value)))),
      posted=toDate(postedExample),
      completed=toDate(completedExample),
      amount=BigDecimal(amountExample.value),
      currency=currencyExample.value,
      description=descriptionExample.value,
      transactionRequestType=transactionRequestTypeExample.value,
      chargePolicy=chargePolicyExample.value)
    ),
    exampleInboundMessage = (
     InBoundMakeHistoricalPayment(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=TransactionId(transactionIdExample.value))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createDirectDebitDoc = MessageDoc(
    process = "obp.createDirectDebit",
    messageFormat = messageFormat,
    description = "Create Direct Debit",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateDirectDebit(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=bankIdExample.value,
      accountId=accountIdExample.value,
      customerId=customerIdExample.value,
      userId=userIdExample.value,
      counterpartyId=counterpartyIdExample.value,
      dateSigned=toDate(dateSignedExample),
      dateStarts=toDate(dateStartsExample),
      dateExpires=Some(toDate(dateExpiresExample)))
    ),
    exampleInboundMessage = (
     InBoundCreateDirectDebit(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= DirectDebitTraitCommons(directDebitId=directDebitIdExample.value,
      bankId=bankIdExample.value,
      accountId=accountIdExample.value,
      customerId=customerIdExample.value,
      userId=userIdExample.value,
      counterpartyId=counterpartyIdExample.value,
      dateSigned=toDate(dateSignedExample),
      dateCancelled=toDate(dateCancelledExample),
      dateStarts=toDate(dateStartsExample),
      dateExpires=toDate(dateExpiresExample),
      active=activeExample.value.toBoolean))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def deleteCustomerAttributeDoc = MessageDoc(
    process = "obp.deleteCustomerAttribute",
    messageFormat = messageFormat,
    description = "Delete Customer Attribute",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundDeleteCustomerAttribute(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      customerAttributeId=customerAttributeIdExample.value)
    ),
    exampleInboundMessage = (
     InBoundDeleteCustomerAttribute(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getRegulatedEntitiesDoc = MessageDoc(
    process = "obp.getRegulatedEntities",
    messageFormat = messageFormat,
    description = "Get Regulated Entities",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
          OutBoundGetRegulatedEntities(MessageDocsSwaggerDefinitions.outboundAdapterCallContext)
    ),
    exampleInboundMessage = (
     InBoundGetRegulatedEntities(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( RegulatedEntityTraitCommons(entityId=entityIdExample.value,
      certificateAuthorityCaOwnerId=certificateAuthorityCaOwnerIdExample.value,
      entityName=entityNameExample.value,
      entityCode=entityCodeExample.value,
      entityCertificatePublicKey=entityCertificatePublicKeyExample.value,
      entityType=entityTypeExample.value,
      entityAddress=entityAddressExample.value,
      entityTownCity=entityTownCityExample.value,
      entityPostCode=entityPostCodeExample.value,
      entityCountry=entityCountryExample.value,
      entityWebSite=entityWebSiteExample.value,
      services=servicesExample.value,
      attributes=Some(List( RegulatedEntityAttributeSimple(attributeType=attributeTypeExample.value,
      name=nameExample.value,
      value=valueExample.value))))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getRegulatedEntityByEntityIdDoc = MessageDoc(
    process = "obp.getRegulatedEntityByEntityId",
    messageFormat = messageFormat,
    description = "Get Regulated Entity By Entity Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetRegulatedEntityByEntityId(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      regulatedEntityId="string")
    ),
    exampleInboundMessage = (
     InBoundGetRegulatedEntityByEntityId(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= RegulatedEntityTraitCommons(entityId=entityIdExample.value,
      certificateAuthorityCaOwnerId=certificateAuthorityCaOwnerIdExample.value,
      entityName=entityNameExample.value,
      entityCode=entityCodeExample.value,
      entityCertificatePublicKey=entityCertificatePublicKeyExample.value,
      entityType=entityTypeExample.value,
      entityAddress=entityAddressExample.value,
      entityTownCity=entityTownCityExample.value,
      entityPostCode=entityPostCodeExample.value,
      entityCountry=entityCountryExample.value,
      entityWebSite=entityWebSiteExample.value,
      services=servicesExample.value,
      attributes=Some(List( RegulatedEntityAttributeSimple(attributeType=attributeTypeExample.value,
      name=nameExample.value,
      value=valueExample.value)))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBankAccountBalancesByAccountIdDoc = MessageDoc(
    process = "obp.getBankAccountBalancesByAccountId",
    messageFormat = messageFormat,
    description = "Get Bank Account Balances By Account Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBankAccountBalancesByAccountId(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      accountId=AccountId(accountIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetBankAccountBalancesByAccountId(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( BankAccountBalanceTraitCommons(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      balanceId=BalanceId(balanceIdExample.value),
      balanceType=balanceTypeExample.value,
      balanceAmount=BigDecimal(balanceAmountExample.value),
      lastChangeDateTime=Some(toDate(dateExample)),
      referenceDate=Some(referenceDateExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBankAccountsBalancesByAccountIdsDoc = MessageDoc(
    process = "obp.getBankAccountsBalancesByAccountIds",
    messageFormat = messageFormat,
    description = "Get Bank Accounts Balances By Account Ids",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBankAccountsBalancesByAccountIds(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      accountIds=List(AccountId(accountIdExample.value)))
    ),
    exampleInboundMessage = (
     InBoundGetBankAccountsBalancesByAccountIds(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=List( BankAccountBalanceTraitCommons(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      balanceId=BalanceId(balanceIdExample.value),
      balanceType=balanceTypeExample.value,
      balanceAmount=BigDecimal(balanceAmountExample.value),
      lastChangeDateTime=Some(toDate(dateExample)),
      referenceDate=Some(referenceDateExample.value))))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def getBankAccountBalanceByIdDoc = MessageDoc(
    process = "obp.getBankAccountBalanceById",
    messageFormat = messageFormat,
    description = "Get Bank Account Balance By Id",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundGetBankAccountBalanceById(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      balanceId=BalanceId(balanceIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundGetBankAccountBalanceById(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= BankAccountBalanceTraitCommons(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      balanceId=BalanceId(balanceIdExample.value),
      balanceType=balanceTypeExample.value,
      balanceAmount=BigDecimal(balanceAmountExample.value),
      lastChangeDateTime=Some(toDate(dateExample)),
      referenceDate=Some(referenceDateExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def createOrUpdateBankAccountBalanceDoc = MessageDoc(
    process = "obp.createOrUpdateBankAccountBalance",
    messageFormat = messageFormat,
    description = "Create Or Update Bank Account Balance",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundCreateOrUpdateBankAccountBalance(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      balanceId=Some(BalanceId(balanceIdExample.value)),
      balanceType=balanceTypeExample.value,
      balanceAmount=BigDecimal(balanceAmountExample.value))
    ),
    exampleInboundMessage = (
     InBoundCreateOrUpdateBankAccountBalance(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data= BankAccountBalanceTraitCommons(bankId=BankId(bankIdExample.value),
      accountId=AccountId(accountIdExample.value),
      balanceId=BalanceId(balanceIdExample.value),
      balanceType=balanceTypeExample.value,
      balanceAmount=BigDecimal(balanceAmountExample.value),
      lastChangeDateTime=Some(toDate(dateExample)),
      referenceDate=Some(referenceDateExample.value)))
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

  def deleteBankAccountBalanceDoc = MessageDoc(
    process = "obp.deleteBankAccountBalance",
    messageFormat = messageFormat,
    description = "Delete Bank Account Balance",
    outboundTopic = None,
    inboundTopic = None,
    exampleOutboundMessage = (
     OutBoundDeleteBankAccountBalance(outboundAdapterCallContext=MessageDocsSwaggerDefinitions.outboundAdapterCallContext,
      balanceId=BalanceId(balanceIdExample.value))
    ),
    exampleInboundMessage = (
     InBoundDeleteBankAccountBalance(inboundAdapterCallContext=MessageDocsSwaggerDefinitions.inboundAdapterCallContext,
      status=MessageDocsSwaggerDefinitions.inboundStatus,
      data=true)
    ),
    adapterImplementation = Some(AdapterImplementation("- Core", 1))
  )

//---------------- dynamic end ---------------------please don't modify this line
}

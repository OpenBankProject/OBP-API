package code.bankconnectors

import code.bankconnectors.grpc.GrpcConnector_vFeb2026
import code.bankconnectors.rabbitmq.RabbitMQConnector_vOct2024
import code.bankconnectors.rest.RestConnector_vMar2019
import code.bankconnectors.storedprocedure.StoredProcedureConnector_vDec2019
import code.setup.ServerSetupWithTestData
import org.scalatest.Tag

/**
 * Checks that the RabbitMQ, gRPC, REST and stored procedure connectors still list the same
 * message examples, in the same order, now that all take them from CommonConnectorMessageDocs.
 */
class GeneratedConnectorMessageDocsTest extends ServerSetupWithTestData {

  object GeneratedConnectorMessageDocs extends Tag("GeneratedConnectorMessageDocs")

  // The gRPC process names, in order, recorded before the examples were shared
  private val grpcMethods = List(
    "getAdapterInfo", "validateAndCheckIbanNumber", "getChallengeThreshold", "getChargeLevel", "getChargeLevelC2",
    "createChallenge", "createChallenges", "createChallengesC2", "createChallengesC3", "validateChallengeAnswer",
    "validateChallengeAnswerV2", "validateChallengeAnswerC2", "validateChallengeAnswerC3", "validateChallengeAnswerC4",
    "validateChallengeAnswerC5", "getChallengesByTransactionRequestId", "getChallengesByConsentId",
    "getChallengesByBasketId", "getChallenge", "getBank", "getBanks", "getBankAccountsForUser",
    "checkExternalUserCredentials", "checkExternalUserExists", "getBankAccountByIban", "getBankAccountByRouting",
    "getBankAccounts", "getBankAccountsBalances", "getBankAccountBalances", "getCoreBankAccounts",
    "getBankAccountsHeld", "getAccountsHeld", "getAccountsHeldByUser", "checkBankAccountExists",
    "getCounterpartyTrait", "getCounterpartyByCounterpartyId", "getCounterpartyByIban",
    "getCounterpartyByIbanAndBankAccountId", "getCounterparties", "getTransactions", "getTransactionsCore",
    "getTransaction", "getPhysicalCardsForUser", "getPhysicalCardForBank", "deletePhysicalCardForBank",
    "getPhysicalCardsForBank", "createPhysicalCard", "updatePhysicalCard", "makePaymentv210", "getChargeValue",
    "createTransactionRequestv210", "createTransactionRequestv400", "createTransactionRequestSepaCreditTransfersBGV1",
    "createTransactionRequestPeriodicSepaCreditTransfersBGV1", "saveTransactionRequestTransaction",
    "saveTransactionRequestChallenge", "saveTransactionRequestStatusImpl", "getTransactionRequests210",
    "getTransactionRequestImpl", "getTransactionRequestTypes", "createTransactionAfterChallengeV210",
    "updateBankAccount", "createBankAccount", "updateAccountLabel", "getProducts", "getProduct", "getBranch",
    "getBranches", "getAtm", "getAtms", "getCurrentFxRate", "createTransactionAfterChallengev300", "makePaymentv300",
    "createTransactionRequestv300", "makePaymentV400", "cancelPaymentV400", "confirmPaymentCancellation", "getTransactionRequestTypeCharges",
    "createCounterparty", "checkCustomerNumberAvailable", "createCustomer", "updateCustomerScaData",
    "updateCustomerCreditData", "updateCustomerGeneralData", "getCustomersByUserId", "getCustomerByCustomerId",
    "getCustomerByCustomerNumber", "getCustomerAddress", "createCustomerAddress", "updateCustomerAddress",
    "deleteCustomerAddress", "createTaxResidence", "getTaxResidence", "deleteTaxResidence", "getCustomers",
    "getCustomersByCustomerPhoneNumber", "getCheckbookOrders", "getStatusOfCreditCardOrder", "createUserAuthContext",
    "createUserAuthContextUpdate", "deleteUserAuthContexts", "deleteUserAuthContextById", "getUserAuthContexts",
    "createOrUpdateProductAttribute", "getBankAttributesByBank", "getProductAttributeById",
    "getProductAttributesByBankAndCode", "deleteProductAttribute", "getAccountAttributeById",
    "getTransactionAttributeById", "createOrUpdateAccountAttribute", "createOrUpdateCustomerAttribute",
    "createOrUpdateTransactionAttribute", "createAccountAttributes", "getAccountAttributesByAccount",
    "getCustomerAttributes", "getCustomerIdsByAttributeNameValues", "getCustomerAttributesForCustomers",
    "getTransactionIdsByAttributeNameValues", "getTransactionAttributes", "getCustomerAttributeById",
    "createOrUpdateCardAttribute", "getCardAttributeById", "getCardAttributesFromProvider",
    "createAccountApplication", "getAllAccountApplication", "getAccountApplicationById",
    "updateAccountApplicationStatus", "getOrCreateProductCollection", "getProductCollection",
    "getOrCreateProductCollectionItem", "getProductCollectionItem", "getProductCollectionItemsTree", "createMeeting",
    "getMeetings", "getMeeting", "createOrUpdateKycCheck", "createOrUpdateKycDocument", "createOrUpdateKycMedia",
    "createOrUpdateKycStatus", "getKycChecks", "getKycDocuments", "getKycMedias", "getKycStatuses", "createMessage",
    "makeHistoricalPayment", "createDirectDebit", "deleteCustomerAttribute", "getRegulatedEntities",
    "getRegulatedEntityByEntityId", "getBankAccountBalancesByAccountId", "getBankAccountsBalancesByAccountIds",
    "getBankAccountBalanceById", "createOrUpdateBankAccountBalance", "deleteBankAccountBalance",
    "dynamicEntityProcess"
  ).map("obp." + _)

  // RabbitMQ lacks three of them and adds its two Open Corridor messages before the last
  private val rabbitMqMethods = {
    val missing = Set("obp.checkExternalUserCredentials", "obp.checkExternalUserExists", "obp.getCurrentFxRate")
    val shared = grpcMethods.filterNot(missing.contains)
    shared.init ++ List("obp.openCorridorCreditNotification", "obp.openCorridorSettlementInstruction", shared.last)
  }

  // The REST connector, recorded before the change, lacks thirteen of gRPC's messages
  private val restMethods = {
    val missing = Set("checkExternalUserCredentials", "checkExternalUserExists", "getAccountsHeld",
      "getAccountsHeldByUser", "getCurrentFxRate", "getBankAttributesByBank", "getRegulatedEntities",
      "getRegulatedEntityByEntityId", "getBankAccountBalancesByAccountId", "getBankAccountsBalancesByAccountIds",
      "getBankAccountBalanceById", "createOrUpdateBankAccountBalance", "deleteBankAccountBalance").map("obp." + _)
    grpcMethods.filterNot(missing.contains)
  }

  // The stored procedure connector, recorded before the change, lists the same messages as gRPC
  private val storedProcedureMethods = grpcMethods

  private def check(name: String, connector: => Connector, format: String, expected: List[String]) = {
    scenario(s"$name lists the recorded message examples, each once and in its own format",
      GeneratedConnectorMessageDocs) {
      val docs = connector.messageDocs.toList
      val processes = docs.map(_.process)
      docs.filterNot(_.messageFormat == format).map(_.process) should equal(Nil)
      processes.diff(processes.distinct) should equal(Nil)
      processes should equal(expected)
    }
  }

  feature("The generated connectors share their message examples") {
    check("The gRPC connector", GrpcConnector_vFeb2026, "grpc_vFeb2026", grpcMethods)
    check("The RabbitMQ connector", RabbitMQConnector_vOct2024, "rabbitmq_vOct2024", rabbitMqMethods)
    check("The REST connector", RestConnector_vMar2019, "March2019", restMethods)
    check("The stored procedure connector", StoredProcedureConnector_vDec2019, "Dec2019", storedProcedureMethods)
  }
}

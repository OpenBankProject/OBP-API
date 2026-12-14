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

package code.api.berlin.group.v1_3

import org.json4s._
import cats.data.{Kleisli, OptionT}
import cats.effect._
import code.api.berlin.group.ConstantsBG
import code.api.berlin.group.v1_3.JSONFactory_BERLIN_GROUP_1_3._
import code.api.berlin.group.v1_3.model.TransactionStatus.mapTransactionStatus
import code.api.berlin.group.v1_3.model._
import code.api.util.APIUtil.{Http4sHandler, Http4sRoute, EmptyBody, ResourceDoc, getScaMethodAtInstance, getServerUrl, isValidCurrencyISOCode, mockedDataText, passesPsd2Pisp}
import code.api.util.ApiTag._
import code.api.util.ErrorMessages._
import code.api.util.CustomJsonFormats
import code.api.util.APIUtil.OBPReturnType
import code.api.RequestHeader
import code.api.util.{CallContext, Consent, NewStyle, RequestHeadersUtil, RowLocks}
import code.api.util.http4s.Http4sRequestAttributes.{EndpointHelpers, RequestOps}
import code.api.util.http4s.{ErrorResponseConverter, RequestScopeConnection}
import code.bankconnectors.DoobieTransactionRequestQueries
import code.fx.fx
import code.transactionrequests.{PaymentBooking, TransactionRequests}
import code.util.Helper
import code.util.Helper.{MdcLoggable, booleanToFuture}
import com.github.dwickern.macros.NameOf.nameOf
import com.openbankproject.commons.ExecutionContext
import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model._
import com.openbankproject.commons.model.enums.TransactionRequestStatus._
import com.openbankproject.commons.model.enums.TransactionRequestTypes._
import com.openbankproject.commons.model.enums.{ChallengeType, PaymentServiceTypes, StrongCustomerAuthenticationStatus, SuppliedAnswerType, TransactionRequestStatus, TransactionRequestTypes}
import net.liftweb.common.Box.tryo
import net.liftweb.common.{Box, Full}
import com.openbankproject.commons.util.json
import org.json4s.Formats
import com.openbankproject.commons.util.JsonAliases.prettyRender
import org.json4s.{Extraction => LiftExtraction}
import org.http4s._
import org.http4s.dsl.io._

import scala.collection.mutable.ArrayBuffer
import scala.concurrent.Future

/**
 * Native http4s aggregator for Berlin Group v1.3 – Payment Initiation Service (PIS).
 * Ports all 24 PIS endpoints from code.api.builder.PaymentInitiationServicePISApi.
 * Route handlers declared as lazy val (avoids 64KB <init> limit for large objects).
 */
object Http4sBGv13PIS extends MdcLoggable {

  type HttpF[A] = OptionT[IO, A]

  implicit val formats: Formats = CustomJsonFormats.formats

  // ResourceDoc example bodies are written as `json.parse(...)` (JValue). Since the json4s
  // migration, JValue itself extends scala.Product, so an implicit JValue => JvalueCaseClass
  // conversion never fires. Each example body is therefore wrapped explicitly in
  // JvalueCaseClass(...) so resource-docs serialization takes its special-case path (no field
  // reflection; the jvalueToCaseclass wrapper key is stripped) instead of reflecting on a raw JObject.

  val implementedInApiVersion = ConstantsBG.berlinGroupVersion1
  val resourceDocs = ArrayBuffer[ResourceDoc]()

  val bgV13Prefix: Path =
    Root / ConstantsBG.berlinGroupVersion1.urlPrefix / ConstantsBG.berlinGroupVersion1.apiShortVersion

  private val CancellationAuthorisations = "cancellation-authorisations"

  // The URL templates of the authorisation endpoints, as their ResourceDocs show them.
  private val PaymentAuthorisationsPath = "/PAYMENT_SERVICE/PAYMENT_PRODUCT/PAYMENT_ID/authorisations"
  private val PaymentAuthorisationPath = s"$PaymentAuthorisationsPath/AUTHORISATION_ID"
  private val CancellationAuthorisationsPath = s"/PAYMENT_SERVICE/PAYMENT_PRODUCT/PAYMENT_ID/$CancellationAuthorisations"
  private val CancellationAuthorisationPath = s"$CancellationAuthorisationsPath/AUTHORISATION_ID"

  // Example request bodies of the authorisation endpoints: a PSU password, a chosen SCA method and an SCA answer.
  private val PsuPasswordExample = """{"psuData": {"password": "start12"}}"""
  private val AuthenticationMethodExample = """{"authenticationMethodId":""}"""
  private val ScaAnswerExample = """{"scaAuthenticationData":"123"}"""

  // ── private helpers (ported from APIMethods_PaymentInitiationServicePISApi) ─

  private def checkPaymentServerTypeError(paymentService: String) = {
    s"${InvalidTransactionRequestType.replaceAll("TRANSACTION_REQUEST_TYPE", "PAYMENT_SERVICE in the URL.")}: '${paymentService}'.It should be `payments` or `periodic-payments` for now, will support `bulk-payments` soon"
  }

  private val PlainDecimalAmount = """^-?\d{1,14}(\.\d{1,3})?$""".r

  private def checkPaymentProductError(paymentProduct: String) =
    s"${InvalidTransactionRequestType.replaceAll("TRANSACTION_REQUEST_TYPE", "PAYMENT_PRODUCT in the URL.")}: '${paymentProduct}'.It should be `sepa-credit-transfers`for now, will support (instant-sepa-credit-transfers, target-2-payments, cross-border-credit-transfers) soon."

  private def checkPaymentServiceType(paymentService: String) = tryo {
    PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
  }.isDefined

  /** Authorises executing a payment. */
  private val InitiationChallenge = ChallengeType.BERLIN_GROUP_PAYMENT_CHALLENGE

  /** Authorises cancelling a payment. */
  private val CancellationChallenge = ChallengeType.BERLIN_GROUP_PAYMENT_CANCELLATION_CHALLENGE

  private def challengesOfKind(challenges: List[ChallengeTrait], kind: ChallengeType.Value): List[ChallengeTrait] =
    challenges.filter(_.challengeType == kind.toString)

  /**
   * A challenge belongs to the one payment it was raised for, and to the one purpose: executing the
   * payment or cancelling it. The connector's validateChallengeAnswerC4 matches on the challenge id
   * and the addressed user only and ignores the payment it is handed, so the endpoints have to check
   * the binding themselves: otherwise a challenge raised for one payment, or for a consent, answers
   * for another payment of the same user, and a code the PSU was sent to cancel a payment executes it.
   */
  private def challengeBelongsToPayment(challenge: ChallengeTrait, paymentId: String, kind: ChallengeType.Value): Boolean =
    challenge.challengeType == kind.toString && challenge.transactionRequestId == paymentId

  private def requireChallengeOfPayment(challenge: ChallengeTrait, authorisationId: String, paymentId: String,
                                        kind: ChallengeType.Value, failCode: Int,
                                        callContext: Option[CallContext]): Future[Unit] =
    Helper.booleanToFuture(
      failMsg = s"$InvalidChallengeChallengeId Current challengeId($authorisationId) does not belong to payment ($paymentId) ",
      failCode = failCode, cc = callContext)(challengeBelongsToPayment(challenge, paymentId, kind)).map(_ => ())

  /**
   * Fetch a payment the caller is entitled to address.
   *
   * Berlin Group names a payment by its id alone — there is no account in the path — so nothing in
   * the route ties the payment to whoever is calling. Fetching one must therefore also establish
   * that the caller is the party that initiated it; otherwise any authenticated TPP holding a paymentId
   * could read another TPP's payment, list or start authorisations on it, or cancel it. Under
   * NextGenPSD2 a payment initiation resource belongs to the TPP that created it, and only that TPP
   * addresses it afterwards.
   *
   * Two things have to line up, because Berlin Group binds a payment to the TPP and the ASPSP
   * separately knows which PSU it is for.
   *
   *  - The TPP. The consumer that initiated the payment is recorded on it, and a caller presenting a
   *    different one is refused even when it is acting for the same PSU: one TPP's mandate over a
   *    payment is not another's. Payments initiated before the consumer was recorded carry none, and
   *    fall back to the person check alone rather than becoming unaddressable.
   *  - The person. A payment records the principal that initiated it and, when it was initiated under a
   *    consent, the PSU it was created for; a caller presents the same two. Any overlap is enough, so
   *    a payment initiated on a client-credentials token can still be authorised under the PSU's token
   *    and the other way round. A payment carrying neither identity belongs to nobody.
   *
   * A payment that does not exist and one the caller may not address get the same answer, 404
   * RESOURCE_UNKNOWN, so these routes do not tell a caller which payment ids exist.
   */
  def getOwnPaymentImpl(paymentId: String, callContext: Option[CallContext]): OBPReturnType[TransactionRequest] = {
    val unknownPayment = s"$InvalidTransactionRequestId Payment id: $paymentId."
    for {
      (transactionRequest, callContext) <- Future(
        code.bankconnectors.Connector.connector.vend.getTransactionRequestImpl(TransactionRequestId(paymentId), callContext)
      ).map(code.api.util.APIUtil.unboxFullOrFail(_, callContext, unknownPayment, 404))
      initiation = initiationOf(transactionRequest)
      initiators = Set(transactionRequest.user_id, transactionRequest.on_behalf_of_user_id).flatten.filter(_.nonEmpty)
      callers = callContext.toSet[CallContext].flatMap(cc => cc.user.toOption.map(_.userId) ++ Consent.actingPsu(cc).map(_.userId))
      callingConsumer = callContext.flatMap(_.consumer.map(_.consumerId.get))
      callerPsu = callContext.flatMap(Consent.genuinePsu)
      asInitiatingTpp = initiatingTppMayAddress(initiation.consumerId, initiators, callers, callingConsumer, initiation.paymentRecordFound)
      asPsuAtTheAspsp = !asInitiatingTpp && psuAtTheAspspMayAddress(
        initiation.waitingForPsu, initiation.authorisingPsu, callerPsu.map(_.userId), Consent.isScaFrontEnd(callingConsumer))
      // The PSU at the ASPSP is let in only to a payment from an account they can pay from. Without
      // that, anyone signed in at the front end could read, or cancel, a payment initiated for somebody else.
      payerAtTheAspsp <- callerPsu match {
        case Some(psu) if asPsuAtTheAspsp => holdsPaymentInitiationView(psu, transactionRequest, callContext)
        case _ => Future.successful(false)
      }
      _ <- Helper.booleanToFuture(unknownPayment, 404, callContext) {
        asInitiatingTpp || payerAtTheAspsp
      }
    } yield (transactionRequest, callContext)
  }

  /**
   * Who initiated a payment, and whether a PSU still has to authorise it at the ASPSP.
   *
   * `consumerId` is read straight off the stored row rather than through the TransactionRequest
   * model: which TPP initiated a payment is this guard's business, not something every REST connector
   * needs on the wire, and that model's shape is a frozen contract.
   *
   * `waitingForPsu` is true for a payment a TPP initiated as itself, with a client-credentials token: its
   * initiator is that TPP's own user, not a person. `authorisingPsu` is the PSU who has since started its
   * authorisation at the ASPSP, if any; until then the on-behalf-of user is the TPP's own user too.
   *
   * `paymentRecordFound` is false when reading the stored row, or the consumer or user it names, failed.
   * Then nothing is known about who initiated the payment, and no TPP is let in as its initiator. A
   * payment with no stored row at all is not such a case: a connector that keeps its payments outside
   * OBP-API's own table records no initiating consumer, and the person check alone applies, as for older
   * payments.
   */
  case class PaymentInitiation(consumerId: Option[String], waitingForPsu: Boolean, authorisingPsu: Option[String],
                               paymentRecordFound: Boolean)

  /** What claiming a payment for booking found. */
  sealed trait BookingClaim
  object BookingClaim {
    /** This caller moved the payment, which the mapped store holds, out of the status it was waiting in, and books it. */
    case object Claimed extends BookingClaim
    /**
     * The mapped store does not hold the payment: a connector keeps it elsewhere. This caller inserted the
     * payment's row into the booking claims, and books it.
     */
    case object ClaimedOutsideMappedStore extends BookingClaim
    /** Another caller claimed the payment already, or it is finished. */
    case object TakenAlready extends BookingClaim
  }

  /**
   * Claims a payment for booking, so that only one caller books it.
   *
   * A payment in the mapped store is claimed by moving it from `awaitingStatus` to PENDING with one
   * conditional update. When nothing was updated, the mapped store is asked whether it holds the payment
   * at all. If it does not, a connector keeps the payment elsewhere, where OBP cannot claim it, and it is
   * claimed in OBP's own database instead (see DoobieTransactionRequestQueries.claimPaymentHeldElsewhere).
   */
  def claimForBooking(paymentId: String, awaitingStatus: String): Box[BookingClaim] =
    // only a payment still waiting for SCA can be claimed, never one being booked
    if (!code.api.util.newstyle.SigningBasketNewStyle.awaitingScaPaymentStatuses.contains(awaitingStatus)) Full(BookingClaim.TakenAlready)
    else DoobieTransactionRequestQueries.compareAndSetStatus(paymentId, awaitingStatus, PENDING.toString).flatMap {
      case true => Full(BookingClaim.Claimed)
      case false if TransactionRequests.transactionRequestProvider.vend
        .getMappedTransactionRequest(TransactionRequestId(paymentId)).isDefined => Full(BookingClaim.TakenAlready)
      case false => DoobieTransactionRequestQueries.claimPaymentHeldElsewhere(paymentId).map {
        case true => BookingClaim.ClaimedOutsideMappedStore
        case false => BookingClaim.TakenAlready
      }
    }

  /** True when the mapped store links a booked transaction to the payment (its transaction ids are set). */
  private def transactionRecordedFor(paymentId: TransactionRequestId): Boolean =
    TransactionRequests.transactionRequestProvider.vend.getMappedTransactionRequest(paymentId)
      .exists(_.mTransactionIDs.get.trim.nonEmpty)

  /**
   * Books a payment at most once. Only the caller that claims it (see claimForBooking) books it and marks
   * it COMPLETED; a caller that finds it claimed already gets false and books nothing. Either way a failure
   * to book is passed on.
   *
   * When booking a payment in the mapped store fails before a transaction was recorded for it, and the
   * booking ran in OBP's own database (see PaymentBooking.runsInThisDatabase), the payment is put back to
   * `awaitingStatus`, so it can still be authorised. Otherwise it stays PENDING, so it cannot be booked a
   * second time: a transaction was recorded, or a system outside OBP may have moved the money. A failure
   * that arose in OBP before the booking reached that system is treated the same way, because the error
   * does not say where it arose.
   *
   * A payment a connector keeps elsewhere is booked by PaymentBooking.bookClaimedPaymentHeldElsewhere.
   */
  def bookOnce(fromAccount: BankAccount, payment: TransactionRequest, awaitingStatus: String,
               callContext: Option[CallContext]): Future[Boolean] = {
    val paymentId = payment.id.value
    def book(): Future[Boolean] =
      (NewStyle.function.createTransactionAfterChallengeV210(fromAccount, payment, callContext) flatMap { _ =>
        NewStyle.function.saveTransactionRequestStatusImpl(payment.id, COMPLETED.toString, callContext)
      }).map(_ => true)
    Future(claimForBooking(paymentId, awaitingStatus)).flatMap {
      case Full(BookingClaim.Claimed) =>
        // Booking can fail after the money has moved (marking the payment COMPLETED is its last step,
        // and a system outside OBP may post the payment and still answer with an error). Such a payment
        // must not go back to awaitingStatus, where it could be claimed and booked again.
        // The claim locks the payment's row until the request commits, so the status is read and changed on
        // the request's own connection, whichever thread the connector answers on.
        ExecutionContext.keepThreadLocals(book()).recoverWith { case error =>
          Future {
            if (transactionRecordedFor(payment.id))
              logger.error(s"Booking payment $paymentId failed after its transaction was recorded; it is left ${PENDING.toString}.", error)
            else if (!PaymentBooking.runsInThisDatabase(fromAccount.bankId))
              logger.error(s"Booking payment $paymentId failed in a system outside OBP, which may have moved the money; " +
                s"it is left ${PENDING.toString}. Check with that system before setting it back to $awaitingStatus.", error)
            else
              DoobieTransactionRequestQueries.compareAndSetStatus(paymentId, PENDING.toString, awaitingStatus)
          }.transformWith(_ => Future.failed(error)) // the booking failure is what the caller needs to see
        }
      case Full(BookingClaim.ClaimedOutsideMappedStore) =>
        PaymentBooking.bookClaimedPaymentHeldElsewhere(payment.id, callContext)(book())
      case Full(BookingClaim.TakenAlready) => Future.successful(false)
      case other => Future.failed(new RuntimeException(s"$UnknownError Payment $paymentId could not be claimed for booking: $other"))
    }
  }

  def initiationOf(transactionRequest: TransactionRequest): PaymentInitiation = {
    // (the stored row, if there is one; whether the lookup itself worked)
    val (stored, recordReadable) = scala.util.Try(TransactionRequests.transactionRequestProvider.vend
      .getMappedTransactionRequest(transactionRequest.id)) match {
      case scala.util.Success(Full(row)) => (Some(row), true)
      case scala.util.Success(net.liftweb.common.Failure(msg, _, _)) =>
        logger.warn(s"initiationOf: the stored payment ${transactionRequest.id.value} could not be read: $msg")
        (None, false)
      case scala.util.Success(_) =>
        // No row: the connector keeps its payments somewhere else, so no initiating consumer was recorded.
        logger.debug(s"initiationOf: no stored payment ${transactionRequest.id.value} was found")
        (None, true)
      case scala.util.Failure(e) =>
        logger.warn(s"initiationOf: the stored payment ${transactionRequest.id.value} could not be read", e)
        (None, false)
    }
    val consumerId = stored.flatMap(tr => Consent.present(tr.mConsumerId.get))
    val initiator = transactionRequest.user_id.filter(_.nonEmpty)
    val ownUserInitiated = for {
      initiatedBy <- Box(consumerId)
      userId <- Box(initiator)
      consumer <- code.consumer.Consumers.consumers.vend.getConsumerByConsumerId(initiatedBy)
      user <- code.users.Users.users.vend.getUserByUserId(userId)
    } yield Consent.isConsumersOwnUser(user, Some(consumer))
    // Empty means the consumer or the user is not recorded, or no longer exists. A Failure means the lookup
    // itself failed, which says as little about the initiator as a stored row that cannot be read.
    val initiatorReadable = ownUserInitiated match {
      case net.liftweb.common.Failure(msg, _, _) =>
        logger.warn(s"initiationOf: the initiator of payment ${transactionRequest.id.value} could not be read: $msg")
        false
      case _ => true
    }
    val waitingForPsu = ownUserInitiated.openOr(false)
    val authorisingPsu = if (waitingForPsu) transactionRequest.on_behalf_of_user_id.filter(_.nonEmpty).filterNot(initiator.contains) else None
    PaymentInitiation(consumerId, waitingForPsu, authorisingPsu, paymentRecordFound = recordReadable && initiatorReadable)
  }

  /**
   * initiationOf for a request that acts on `waitingForPsu`. When the stored row or its initiator cannot
   * be read, nothing says whether a PSU still has to authorise the payment, so the request is refused.
   * Reading that as "no PSU needed" would skip the checks on the PSU's right to pay and on their payment
   * limit.
   */
  def readInitiationOf(transactionRequest: TransactionRequest, callContext: Option[CallContext]): Future[PaymentInitiation] =
    for {
      initiation <- Future(initiationOf(transactionRequest))
      _ <- Helper.failUnless(initiation.paymentRecordFound,
        s"$InvalidConnectorResponse The payment's stored record could not be read.", 500, callContext)
    } yield initiation

  /**
   * The rule getOwnPaymentImpl applies, kept apart from the lookups so it can be checked on its own.
   *
   * Two parties may address a payment.
   *
   *  - The TPP that initiated it. The consumer that initiated the payment is recorded on it, and a caller
   *    presenting a different one is refused even when it is acting for the same PSU: one TPP's
   *    mandate over a payment is not another's. Payments initiated before the consumer was recorded
   *    carry none, and fall back to the person check alone rather than becoming unaddressable. When
   *    reading the payment's stored row fails, no TPP gets in this way. The
   *    person: a payment records the principal that initiated it and, when it was initiated under a
   *    consent, the PSU it was created for; a caller presents the same two, and any overlap is enough.
   *  - The PSU, signed in at the ASPSP's own SCA front end, for a payment a TPP initiated without a PSU
   *    (Berlin Group's Redirect approach). That front end arrives under its own consumer, never the
   *    TPP's, so the consumer check above would refuse the only caller Redirect has. Once a PSU has
   *    started the authorisation the payment is bound to them, and no other PSU gets in this way.
   *    The front end is declared by the ASPSP (sca_front_end_consumer_ids): nothing in a request tells
   *    it apart from a second TPP holding a PSU session.
   */
  def mayAddressPayment(
    initiatedByConsumer: Option[String],
    initiators: Set[String],
    waitingForPsu: Boolean,
    authorisingPsu: Option[String],
    caller: PaymentCaller,
    paymentRecordFound: Boolean
  ): Boolean =
    initiatingTppMayAddress(initiatedByConsumer, initiators, caller.principals, caller.consumer, paymentRecordFound) ||
      psuAtTheAspspMayAddress(waitingForPsu, authorisingPsu, caller.psu, caller.isScaFrontEnd)

  /**
   * The caller, as mayAddressPayment sees it: the principals it presents, its consumer, the PSU it is
   * signed in as, and whether its consumer is the ASPSP's declared SCA front end.
   */
  final case class PaymentCaller(principals: Set[String], consumer: Option[String], psu: Option[String], isScaFrontEnd: Boolean)

  /** The first party of mayAddressPayment: the TPP that initiated the payment. */
  def initiatingTppMayAddress(
    initiatedByConsumer: Option[String],
    initiators: Set[String],
    callers: Set[String],
    callingConsumer: Option[String],
    paymentRecordFound: Boolean
  ): Boolean =
    paymentRecordFound &&
      initiatedByConsumer.forall(initiatedBy => callingConsumer.contains(initiatedBy)) && initiators.exists(callers)

  /**
   * The second party of mayAddressPayment: the PSU at the ASPSP's SCA front end. getOwnPaymentImpl
   * also requires them to hold the payment initiation view on the payer's account.
   */
  def psuAtTheAspspMayAddress(
    waitingForPsu: Boolean,
    authorisingPsu: Option[String],
    callerPsu: Option[String],
    callerIsScaFrontEnd: Boolean
  ): Boolean =
    callerIsScaFrontEnd && waitingForPsu && callerPsu.isDefined && authorisingPsu.forall(psu => callerPsu.contains(psu))

  /**
   * For a payment initiated without a PSU, the PSU who authorises it must be able to pay from its
   * account: they hold the payment initiation view on it, and that view may add transaction
   * requests. This is the check the initiation could not make.
   */
  private def payerMayInitiate(psu: User, transactionRequest: TransactionRequest, callContext: Option[CallContext]): Future[Boolean] =
    for {
      view <- code.api.util.newstyle.ViewNewStyle.checkAccountAccessAndGetView(
        ViewId(code.api.Constant.SYSTEM_INITIATE_PAYMENTS_BERLIN_GROUP_VIEW_ID),
        BankIdAccountId(BankId(transactionRequest.from.bank_id), AccountId(transactionRequest.from.account_id)),
        Full(psu), callContext)
      _ <- Helper.booleanToFuture(InsufficientAuthorisationToCreateTransactionRequest, 403, callContext) {
        view.allowed_actions.exists(_ == code.api.Constant.CAN_ADD_TRANSACTION_REQUEST_TO_ANY_ACCOUNT)
      }
    } yield true

  /** payerMayInitiate as a yes or no, for a guard that answers with its own error. */
  private def holdsPaymentInitiationView(psu: User, transactionRequest: TransactionRequest, callContext: Option[CallContext]): Future[Boolean] =
    payerMayInitiate(psu, transactionRequest, callContext).recover { case _ => false }

  /**
   * The payment limit and the charge for the PSU authorising a payment initiated without one: refused
   * when the amount is over that PSU's limit, else the charge to record on the payment.
   */
  private def payerChargeWithinLimit(psu: User, transactionRequest: TransactionRequest, callContext: Option[CallContext]): Future[TransactionRequestCharge] =
    for {
      body <- NewStyle.function.tryons(s"${UnknownError} No data for Payment Body ", 400, callContext) {
        transactionRequest.body.to_sepa_credit_transfers.get
      }
      (fromAccount, _) <- NewStyle.function.checkBankAccountExists(
        BankId(transactionRequest.from.bank_id), AccountId(transactionRequest.from.account_id), callContext)
      (toAccount, _) <- NewStyle.function.getToBankAccountByIban(body.creditorAccount.iban, callContext)
      _ <- code.bankconnectors.LocalMappedConnectorInternal.checkBerlinGroupPaymentLimit(
        psu, fromAccount, transactionRequest.`type`, body.instructedAmount, callContext)
      charge <- code.bankconnectors.LocalMappedConnectorInternal.berlinGroupPaymentCharge(
        psu, fromAccount, toAccount, transactionRequest.`type`, body.instructedAmount, callContext)
    } yield charge

  /** The PSU authorising a payment initiated without one: refused unless a person is signed in. */
  private def authorisingPsu(callContext: Option[CallContext]): Future[User] =
    Helper.booleanToFuture(PaymentNeedsPsuAuthorisation, 403, callContext) {
      callContext.flatMap(Consent.genuinePsu).isDefined
    }.map(_ => callContext.flatMap(Consent.genuinePsu).get)

  private val tppRedirectHeaders = List(RequestHeader.`TPP-Redirect-URI`, RequestHeader.`TPP-Nok-Redirect-URI`)

  /**
   * Keeps the addresses the TPP gave for sending the PSU back, on a payment initiated without a PSU, so
   * the ASPSP's SCA front end can send the PSU there once they have authorised it (or refused to).
   * The values already passed the redirect URL rules every Berlin Group request is held to.
   */
  private def recordTppRedirects(paymentId: TransactionRequestId, callContext: Option[CallContext]): Future[Unit] = {
    val headers = callContext.map(_.requestHeaders).getOrElse(Nil)
    val redirects = tppRedirectHeaders.flatMap(name =>
      RequestHeadersUtil.find(headers, name).flatMap(_.values.headOption).map(_.trim).filter(_.nonEmpty).map(name -> _))
    // A failure here fails the request, so a TPP is never told a payment was initiated whose addresses
    // were not kept, or one the request's transaction then rolled back.
    if (redirects.isEmpty) Future.successful(())
    else (for {
      (payment, _) <- NewStyle.function.getTransactionRequestImpl(paymentId, callContext)
      _ <- Future.sequence(redirects.map { case (name, value) =>
        NewStyle.function.createOrUpdateTransactionRequestAttribute(BankId(payment.from.bank_id), paymentId, None, name,
          com.openbankproject.commons.model.enums.TransactionRequestAttributeType.STRING, value, callContext)
      })
    } yield ())
  }

  /** The return addresses recordTppRedirects kept, as `_links` the SCA front end can follow. */
  private def tppRedirectLinks(payment: TransactionRequest, callContext: Option[CallContext]): Future[List[(String, String)]] =
    NewStyle.function.getTransactionRequestAttributes(BankId(payment.from.bank_id), payment.id, callContext).map { case (attributes, _) =>
      List(RequestHeader.`TPP-Redirect-URI` -> "tppRedirect", RequestHeader.`TPP-Nok-Redirect-URI` -> "tppNokRedirect").flatMap {
        case (name, link) => attributes.find(_.name == name).map(attribute => link -> attribute.value)
      }
    }

  /**
   * Binds a payment initiated without a PSU to the PSU who started its authorisation at the ASPSP, and
   * records what that PSU is charged for it. One statement changes the row, and only while it is
   * still unbound (its on-behalf-of user is empty or the TPP's own) or already bound to this PSU: of
   * two PSUs who passed the access check at the same moment, the second finds it bound and is refused.
   */
  private[v1_3] def bindPsu(payment: TransactionRequest, psu: User, charge: TransactionRequestCharge): Boolean = {
    val row = code.transactionrequests.MappedTransactionRequest
    val onBehalfOf = row.mOnBehalfOfUserId._dbColumnNameLC
    tryo {
      net.liftweb.db.DB.runUpdate(
        s"UPDATE ${row.dbTableName} SET $onBehalfOf = ?, ${row.mCharge_Summary._dbColumnNameLC} = ?, " +
          s"${row.mCharge_Amount._dbColumnNameLC} = ?, ${row.mCharge_Currency._dbColumnNameLC} = ? " +
          s"WHERE ${row.mTransactionRequestId._dbColumnNameLC} = ? " +
          s"AND ($onBehalfOf IS NULL OR $onBehalfOf = '' OR $onBehalfOf = ? OR $onBehalfOf = ?)",
        List(psu.userId, charge.summary, charge.value.amount, charge.value.currency,
          payment.id.value, psu.userId, payment.user_id.getOrElse(""))) == 1
    }.openOr(false)
  }

  /**
   * Locks the payment for the rest of the request and then reads it. Every request that changes a payment or its
   * authorisations starts with this: until it ends, no other request can book or cancel the payment. Taking this
   * lock before touching an authorisation also keeps two requests from waiting for each other.
   *
   * A payment that a connector keeps elsewhere has no row here to lock, so its status is read again before it is
   * changed.
   *
   * The lock comes before the check that the caller may address the payment, because the first read can decide what
   * the rest of the transaction sees (MySQL, REPEATABLE READ): a read made before the lock could hide what the request
   * holding it has just committed.
   */
  private def lockOwnPayment(paymentId: String, callContext: Option[CallContext]): OBPReturnType[TransactionRequest] =
    for {
      hasLock <- RowLocks.lockTransactionRequest(paymentId)
      _ <- Helper.booleanToFuture(s"$UnknownError ${RowLocks.LockFailed}", 500, callContext)(hasLock)
      locked <- getOwnPaymentImpl(paymentId, callContext)
    } yield locked

  /**
   * Shared business logic for all three initiate-payment variants (payments / periodic-payments /
   * bulk-payments). Mirrors `initiatePaymentImplementation` from the Lift builder; auth is handled
   * by middleware (the error list names ApplicationNotIdentified), so no inline applicationAccess call.
   */
  /** Where an initiated payment can be read: the Location of its 201. */
  private def createdPaymentLocation(paymentService: String, paymentProduct: String)(created: org.json4s.JValue): Option[String] =
    created \ "paymentId" match {
      case org.json4s.JString(paymentId) => Some((bgV13Prefix / paymentService / paymentProduct / paymentId).renderString)
      case _ => None
    }

  private def initiatePaymentImpl(
    paymentService: String,
    paymentProduct: String,
    callContext: Option[CallContext]
  ): Future[org.json4s.JValue] = {
    val u = callContext.flatMap(_.user.toOption)
    val rawBody = callContext.flatMap(_.httpBody).getOrElse("")
    val bodyJson = scala.util.Try(json.parse(rawBody)).getOrElse(json.JNothing)
    for {
      _ <- passesPsd2Pisp(callContext)
      paymentServiceType <- NewStyle.function.tryons(checkPaymentServerTypeError(paymentService), 404, callContext) {
        PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
      }
      transactionRequestType <- NewStyle.function.tryons(checkPaymentProductError(paymentProduct), 404, callContext) {
        TransactionRequestTypes.withName(paymentProduct.replaceAll("-", "_").toUpperCase)
      }
      sepaCreditTransfersBerlinGroupV13 <- if (paymentServiceType.equals(PaymentServiceTypes.payments)) {
        NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the $SepaCreditTransfersBerlinGroupV13 ", 400, callContext) {
          bodyJson.extract[SepaCreditTransfersBerlinGroupV13]
        }
      } else if (paymentServiceType.equals(PaymentServiceTypes.periodic_payments)) {
        NewStyle.function.tryons(s"$InvalidJsonFormat The Json body should be the $PeriodicSepaCreditTransfersBerlinGroupV13 ", 400, callContext) {
          bodyJson.extract[PeriodicSepaCreditTransfersBerlinGroupV13]
        }
      } else {
        Future { throw new RuntimeException(checkPaymentServerTypeError(paymentServiceType.toString)) }
      }
      // A plain decimal as the standard defines it: at most 14 integer digits and 3 decimals (the sign is left
      // to the positive-amount check below). BigDecimal alone would also take exponent notation ("1e2") and
      // arbitrarily long digit strings.
      isValidAmountNumber <- NewStyle.function.tryons(s"$InvalidNumber Current input is ${sepaCreditTransfersBerlinGroupV13.instructedAmount.amount} ", 400, callContext) {
        val amount = sepaCreditTransfersBerlinGroupV13.instructedAmount.amount
        require(PlainDecimalAmount.pattern.matcher(amount).matches(), s"not a plain decimal: $amount")
        BigDecimal(amount)
      }
      _ <- Helper.booleanToFuture(s"${NotPositiveAmount} Current input is: '${isValidAmountNumber}'", cc = callContext) {
        isValidAmountNumber > BigDecimal("0")
      }
      _ <- Helper.booleanToFuture(s"${InvalidISOCurrencyCode} Current input is: '${sepaCreditTransfersBerlinGroupV13.instructedAmount.currency}'", cc = callContext) {
        isValidCurrencyISOCode(sepaCreditTransfersBerlinGroupV13.instructedAmount.currency)
      }
      // Only the SEPA credit transfer is implemented. A product the enum knows but this endpoint does not
      // is a client error, not an unmatched case.
      _ <- Helper.booleanToFuture(checkPaymentProductError(paymentProduct), 404, callContext) {
        transactionRequestType == TransactionRequestTypes.SEPA_CREDIT_TRANSFERS
      }
      _ <- NewStyle.function.isEnabledTransactionRequests(callContext)
      // The account to pay from is named in the body, so an unknown one is 403 RESOURCE_UNKNOWN, not 404.
      _ <- code.bankconnectors.Connector.connector.vend.getBankAccountByIban(sepaCreditTransfersBerlinGroupV13.debtorAccount.iban, callContext) map { found =>
        code.api.util.BerlinGroupError.foundOrFail(found._1, callContext,
          s"$BankAccountNotFoundByIban Current IBAN is ${sepaCreditTransfersBerlinGroupV13.debtorAccount.iban}", 403)
      }
      (createdTransactionRequest, _) <- transactionRequestType match {
        case TransactionRequestTypes.SEPA_CREDIT_TRANSFERS =>
          NewStyle.function.createTransactionRequestBGV1(
            initiator = u,
            paymentServiceType,
            transactionRequestType,
            transactionRequestBody = sepaCreditTransfersBerlinGroupV13,
            callContext
          )
      }
      _ <- if (u.exists(user => Consent.isConsumersOwnUser(user, callContext.flatMap(_.consumer.toOption))))
        recordTppRedirects(createdTransactionRequest.id, callContext)
      else Future.successful(())
    } yield {
      LiftExtraction.decompose(JSONFactory_BERLIN_GROUP_1_3.createTransactionRequestJson(createdTransactionRequest, paymentService, paymentProduct))
    }
  }

  // ── DELETE /{paymentService}/{paymentProduct}/{paymentId} ──────────────────────────────────────────────────────
  // Variable response: 202 (SCA required) with CancelPaymentResponseJson body, or 204 (direct cancel) with no body.
  // Custom IO handler to produce truly-empty 204 (NoContent) — executeFutureWithStatus would always add a body.
  lazy val cancelPayment: Http4sRoute = Http4sRoute {
    case req @ DELETE -> `bgV13Prefix` / paymentService / paymentProduct / paymentId =>
      implicit val cc: CallContext = req.callContext
      val callContext = Some(cc)
      RequestScopeConnection.fromFuture {
        val u = cc.user.openOrThrowException(AuthenticatedUserIsRequired)
        for {
          _ <- passesPsd2Pisp(callContext)
          _ <- NewStyle.function.tryons(checkPaymentServerTypeError(paymentService), 404, callContext) {
            PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
          }
          transactionRequestTypes <- NewStyle.function.tryons(checkPaymentProductError(paymentProduct), 404, callContext) {
            TransactionRequestTypes.withName(paymentProduct.replaceAll("-", "_").toUpperCase)
          }
          // only SEPA credit transfers can be cancelled here
          _ <- Helper.booleanToFuture(checkPaymentProductError(paymentProduct), 404, callContext) {
            transactionRequestTypes == TransactionRequestTypes.SEPA_CREDIT_TRANSFERS
          }
          // Another request may be booking or cancelling the payment, so its status is read under the lock.
          (transactionRequest, _) <- lockOwnPayment(paymentId, callContext)
          // the payment must be of the product named in the path
          _ <- Helper.booleanToFuture(checkPaymentProductError(paymentProduct), 404, callContext) {
            transactionRequest.`type` == transactionRequestTypes.toString
          }
          transactionRequestBody <- NewStyle.function.tryons(s"${UnknownError} No data for Payment Body ", 400, callContext) {
            transactionRequest.body.to_sepa_credit_transfers.get
          }
          fromAccountIban = transactionRequestBody.debtorAccount.iban
          toAccountIban   = transactionRequestBody.creditorAccount.iban
          (_, _)          <- NewStyle.function.getBankAccountByIban(fromAccountIban, callContext)
          (ibanChecker, _) <- NewStyle.function.validateAndCheckIbanNumber(toAccountIban, callContext)
          _ <- Helper.booleanToFuture(invalidIban, cc = callContext) { ibanChecker.isValid == true }
          (_, _) <- NewStyle.function.getToBankAccountByIban(toAccountIban, callContext)
          currentStatus = transactionRequest.status.toUpperCase()
          mappedStatus  = mapTransactionStatus(currentStatus)
          (canBeCancelled, _, startSca) <- transactionRequestTypes match {
            case TransactionRequestTypes.SEPA_CREDIT_TRANSFERS =>
              currentStatus match {
                case TransactionStatus.RCVD.code | "INITIATED" =>
                  NewStyle.function.saveTransactionRequestStatusImpl(transactionRequest.id, CANCELLED.toString, callContext) map { _ =>
                    (true, callContext, Some(false))
                  }
                case TransactionStatus.ACCP.code | "COMPLETED" | TransactionStatus.PDNG.code | "PENDING" =>
                  NewStyle.function.cancelPaymentV400(TransactionId(transactionRequest.transaction_ids), callContext) flatMap { x =>
                    x._1 match {
                      case CancelPayment(true, Some(startSca)) if startSca =>
                        NewStyle.function.saveTransactionRequestStatusImpl(transactionRequest.id, CANCELLATION_PENDING.toString, callContext) map { _ =>
                          (true, x._2, Some(startSca))
                        }
                      case CancelPayment(true, Some(startSca)) if !startSca =>
                        NewStyle.function.saveTransactionRequestStatusImpl(transactionRequest.id, CANCELLED.toString, callContext) map { _ =>
                          (true, x._2, Some(startSca))
                        }
                      case CancelPayment(false, _) =>
                        Future.successful((false, x._2, Some(false)))
                    }
                  }
                case TransactionStatus.CANC.code | "CANCELLED" =>
                  Future.successful((true, callContext, Some(false)))
                case _ =>
                  Future.successful((false, callContext, Some(false)))
              }
          }
          _ <- Helper.booleanToFuture(
            failMsg = s"$TransactionRequestCannotBeCancelled Payment status: $mappedStatus. Only payments in RCVD, ACCP, PDNG, or CANC status can be cancelled.",
            failCode = 405,
            cc = callContext
          ) { canBeCancelled == true }
          (updatedTransactionRequest, _) <- getOwnPaymentImpl(paymentId, callContext)
        } yield {
          startSca.getOrElse(false) match {
            case true  => Some(createCancellationTransactionRequestJson(updatedTransactionRequest, paymentService, paymentProduct))
            case false => None
          }
        }
      }.attempt.flatMap {
        case Right(Some(cancelJson)) =>
          Accepted(prettyRender(LiftExtraction.decompose(cancelJson)))
        case Right(None) =>
          NoContent()
        case Left(err) =>
          ErrorResponseConverter.toHttp4sResponse(err, cc)
      }
  }

  // ── GET /{paymentService}/{paymentProduct}/{paymentId}/cancellation-authorisations/{cancellationId} ───
  lazy val getPaymentCancellationScaStatus: Http4sRoute = Http4sRoute {
    case req @ GET -> `bgV13Prefix` / paymentService / paymentProduct / paymentId / `CancellationAuthorisations` / cancellationId =>
      EndpointHelpers.executeAndRespond(req) { cc =>
        val callContext = Some(cc)
        for {
          _ <- passesPsd2Pisp(callContext)
          _ <- NewStyle.function.tryons(checkPaymentServerTypeError(paymentService), 404, callContext) {
            PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
          }
          _ <- NewStyle.function.tryons(checkPaymentProductError(paymentProduct), 404, callContext) {
            TransactionRequestTypes.withName(paymentProduct.replaceAll("-", "_").toUpperCase)
          }
          (_, _) <- getOwnPaymentImpl(paymentId, callContext)
          (challenge, _) <- NewStyle.function.getChallenge(cancellationId, callContext)
          _ <- requireChallengeOfPayment(challenge, cancellationId, paymentId, CancellationChallenge, 404, callContext)
        } yield {
          JSONFactory_BERLIN_GROUP_1_3.ScaStatusJsonV13(challenge.scaStatus.map(_.toString).getOrElse("None"))
        }
      }
  }

  // ── GET /{paymentService}/{paymentProduct}/{paymentId} (with checkPaymentServiceType guard in Lift) ──
  lazy val getPaymentInformation: Http4sRoute = Http4sRoute {
    case req @ GET -> `bgV13Prefix` / paymentService / paymentProduct / paymentId if checkPaymentServiceType(paymentService) =>
      EndpointHelpers.executeAndRespond(req) { cc =>
        val callContext = Some(cc)
        for {
          _ <- passesPsd2Pisp(callContext)
          _ <- NewStyle.function.tryons(checkPaymentServerTypeError(paymentService), 404, callContext) {
            PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
          }
          _ <- NewStyle.function.tryons(checkPaymentProductError(paymentProduct), 404, callContext) {
            TransactionRequestTypes.withName(paymentProduct.replaceAll("-", "_").toUpperCase)
          }
          (transactionRequest, _) <- getOwnPaymentImpl(paymentId, callContext)
          transactionRequestBody <- NewStyle.function.tryons(s"${UnknownError} No data for Payment Body ", 400, callContext) {
            transactionRequest.body.to_sepa_credit_transfers.get
          }
          // The ASPSP's SCA front end shows the PSU this payment and then sends them back to the TPP,
          // to the address the TPP gave when it initiated the payment.
          forFrontEnd <- if (Consent.isScaFrontEnd(cc.consumer.map(_.consumerId.get)))
              readInitiationOf(transactionRequest, callContext).map(_.waitingForPsu)
            else Future.successful(false)
          redirects <- if (forFrontEnd) tppRedirectLinks(transactionRequest, callContext) else Future.successful(Nil)
        } yield {
          val body = LiftExtraction.decompose(transactionRequestBody) merge
            JObject(JField("transactionStatus", JString(mapTransactionStatus(transactionRequest.status, transactionRequest.transaction_ids))))
          if (redirects.isEmpty) body
          else body merge JObject(
            JField("_links", JObject(redirects.map { case (link, href) => JField(link, JObject(JField("href", JString(href)))) })))
        }
      }
  }

  // ── GET /{paymentService}/{paymentProduct}/{paymentId}/authorisations ─────────────────────────────
  lazy val getPaymentInitiationAuthorisation: Http4sRoute = Http4sRoute {
    case req @ GET -> `bgV13Prefix` / paymentService / paymentProduct / paymentId / "authorisations" =>
      EndpointHelpers.executeAndRespond(req) { cc =>
        val callContext = Some(cc)
        for {
          _ <- passesPsd2Pisp(callContext)
          _ <- NewStyle.function.tryons(checkPaymentServerTypeError(paymentService), 404, callContext) {
            PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
          }
          _ <- NewStyle.function.tryons(checkPaymentProductError(paymentProduct), 404, callContext) {
            TransactionRequestTypes.withName(paymentProduct.replaceAll("-", "_").toUpperCase)
          }
          (_, _) <- getOwnPaymentImpl(paymentId, callContext)
          (challenges, _) <- NewStyle.function.getChallengesByTransactionRequestId(paymentId, callContext)
        } yield {
          JSONFactory_BERLIN_GROUP_1_3.AuthorisationJsonV13(challengesOfKind(challenges, InitiationChallenge).map(_.challengeId))
        }
      }
  }

  // ── GET /{paymentService}/{paymentProduct}/{paymentId}/cancellation-authorisations ──────────────────
  lazy val getPaymentInitiationCancellationAuthorisationInformation: Http4sRoute = Http4sRoute {
    case req @ GET -> `bgV13Prefix` / paymentService / paymentProduct / paymentId / `CancellationAuthorisations` =>
      EndpointHelpers.executeAndRespond(req) { cc =>
        val callContext = Some(cc)
        for {
          _ <- passesPsd2Pisp(callContext)
          _ <- NewStyle.function.tryons(checkPaymentServerTypeError(paymentService), 404, callContext) {
            PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
          }
          _ <- NewStyle.function.tryons(checkPaymentProductError(paymentProduct), 404, callContext) {
            TransactionRequestTypes.withName(paymentProduct.replaceAll("-", "_").toUpperCase)
          }
          (_, _) <- getOwnPaymentImpl(paymentId, callContext)
          (challenges, _) <- NewStyle.function.getChallengesByTransactionRequestId(paymentId, callContext)
        } yield {
          JSONFactory_BERLIN_GROUP_1_3.CancellationJsonV13(challengesOfKind(challenges, CancellationChallenge).map(_.challengeId))
        }
      }
  }

  // ── GET /{paymentService}/{paymentProduct}/{paymentId}/authorisations/{authorisationId} ────────────
  lazy val getPaymentInitiationScaStatus: Http4sRoute = Http4sRoute {
    case req @ GET -> `bgV13Prefix` / paymentService / paymentProduct / paymentId / "authorisations" / authorisationId =>
      EndpointHelpers.executeAndRespond(req) { cc =>
        val callContext = Some(cc)
        for {
          _ <- passesPsd2Pisp(callContext)
          _ <- NewStyle.function.tryons(checkPaymentServerTypeError(paymentService), 404, callContext) {
            PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
          }
          _ <- NewStyle.function.tryons(checkPaymentProductError(paymentProduct), 404, callContext) {
            TransactionRequestTypes.withName(paymentProduct.replaceAll("-", "_").toUpperCase)
          }
          (_, _) <- getOwnPaymentImpl(paymentId, callContext)
          (challenge, _) <- NewStyle.function.getChallenge(authorisationId, callContext)
          _ <- requireChallengeOfPayment(challenge, authorisationId, paymentId, InitiationChallenge, 404, callContext)
        } yield {
          json.parse(s"""{"scaStatus" : "${challenge.scaStatus.getOrElse("None")}"}""")
        }
      }
  }

  // ── GET /{paymentService}/{paymentProduct}/{paymentId}/status ─────────────────────────────────────
  lazy val getPaymentInitiationStatus: Http4sRoute = Http4sRoute {
    case req @ GET -> `bgV13Prefix` / paymentService / paymentProduct / paymentId / "status" =>
      EndpointHelpers.executeAndRespond(req) { cc =>
        val callContext = Some(cc)
        import org.json4s.JsonDSL._
        for {
          _ <- passesPsd2Pisp(callContext)
          _ <- NewStyle.function.tryons(checkPaymentServerTypeError(paymentService), 404, callContext) {
            PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
          }
          _ <- NewStyle.function.tryons(checkPaymentProductError(paymentProduct), 404, callContext) {
            TransactionRequestTypes.withName(paymentProduct.replaceAll("-", "_").toUpperCase)
          }
          (transactionRequest, _) <- getOwnPaymentImpl(paymentId, callContext)
          transactionRequestStatus = mapTransactionStatus(transactionRequest.status, transactionRequest.transaction_ids)
          transactionRequestAmount <- NewStyle.function.tryons(s"${InvalidNumber} transaction request amount cannot convert to a Decimal", 400, callContext) {
            BigDecimal(transactionRequest.body.to_sepa_credit_transfers.get.instructedAmount.amount)
          }
          transactionRequestCurrency <- NewStyle.function.tryons(s"${InvalidCurrency} can not get currency from this paymentId(${paymentId})", 400, callContext) {
            transactionRequest.body.to_sepa_credit_transfers.get.instructedAmount.currency
          }
          transactionRequestFromAccount = transactionRequest.from
          (fromAccount, _) <- NewStyle.function.checkBankAccountExists(
            BankId(transactionRequestFromAccount.bank_id),
            AccountId(transactionRequestFromAccount.account_id),
            callContext
          )
          fromAccountBalance  = fromAccount.balance
          fromAccountCurrency = fromAccount.currency
          rate = fx.exchangeRate(transactionRequestCurrency, fromAccountCurrency, None, callContext)
          _ <- Helper.booleanToFuture(s"$InvalidCurrency The requested currency conversion (${transactionRequestCurrency} to ${fromAccountCurrency}) is not supported.", cc = callContext) {
            rate.isDefined
          }
          requestChangedCurrencyAmount = fx.convert(transactionRequestAmount, rate, fromAccountCurrency)
          fundsAvailable = (fromAccountBalance >= requestChangedCurrencyAmount)
          // A payment initiated by a TPP alone has no PSU yet, so the TPP is not entitled to know what the
          // payer's account holds: the answer would let it probe any IBAN's balance one payment at a time.
          revealFunds <- readInitiationOf(transactionRequest, callContext).map(!_.waitingForPsu)
          // The funds check only qualifies a payment that has not been executed yet. An executed payment
          // stays executed when the account is later drawn down.
          stillPending = transactionRequestStatus == TransactionStatus.PDNG.code
          transactionRequestStatusCheckedFunds =
            if (revealFunds && stillPending && !fundsAvailable) TransactionStatus.RCVD.code else transactionRequestStatus
        } yield {
          val status = ("transactionStatus" -> transactionRequestStatusCheckedFunds): org.json4s.JObject
          if (revealFunds) status ~ ("fundsAvailable" -> fundsAvailable) else status
        }
      }
  }

  // ── POST /payments/{paymentProduct} ──────────────────────────────────────────────────────────────
  // Auth: applicationAccess in Lift → ApplicationNotIdentified in the ResourceDoc's error list
  lazy val initiatePayments: Http4sRoute = Http4sRoute {
    case req @ POST -> `bgV13Prefix` / "payments" / paymentProduct =>
      EndpointHelpers.executeFutureCreatedAt(req) {
        initiatePaymentImpl("payments", paymentProduct, Some(req.callContext))
      }(createdPaymentLocation("payments", paymentProduct))
  }

  // ── POST /periodic-payments/{paymentProduct} ──────────────────────────────────────────────────────
  lazy val initiatePeriodicPayments: Http4sRoute = Http4sRoute {
    case req @ POST -> `bgV13Prefix` / "periodic-payments" / paymentProduct =>
      EndpointHelpers.executeFutureCreatedAt(req) {
        initiatePaymentImpl("periodic-payments", paymentProduct, Some(req.callContext))
      }(createdPaymentLocation("periodic-payments", paymentProduct))
  }

  // ── POST /bulk-payments/{paymentProduct} ──────────────────────────────────────────────────────────
  lazy val initiateBulkPayments: Http4sRoute = Http4sRoute {
    case req @ POST -> `bgV13Prefix` / "bulk-payments" / paymentProduct =>
      EndpointHelpers.executeFutureCreatedAt(req) {
        initiatePaymentImpl("bulk-payments", paymentProduct, Some(req.callContext))
      }(createdPaymentLocation("bulk-payments", paymentProduct))
  }

  // ── POST /{paymentService}/{paymentProduct}/{paymentId}/authorisations (3 body-guard variants) ───
  //
  // Dispatches on the request body:
  //   scaAuthenticationData → startPaymentAuthorisationTransactionAuthorisation (real SCA logic)
  //   psuData               → startPaymentAuthorisationUpdatePsuAuthentication   (mocked)
  //   authenticationMethodId → startPaymentAuthorisationSelectPsuAuthenticationMethod (mocked)
  lazy val startPaymentAuthorisationAll: Http4sRoute = Http4sRoute {
    case req @ POST -> `bgV13Prefix` / paymentService / paymentProduct / paymentId / "authorisations" =>
      EndpointHelpers.executeFutureCreated(req) {
        val cc          = req.callContext
        val callContext = Some(cc)
        val u           = cc.user.openOrThrowException(AuthenticatedUserIsRequired)
        val parsedJson  = scala.util.Try(json.parse(cc.httpBody.getOrElse(""))).getOrElse(json.JNothing)
        if (startsAuthorisation(parsedJson)) {
          for {
            _ <- passesPsd2Pisp(callContext)
            _ <- NewStyle.function.tryons(checkPaymentServerTypeError(paymentService), 404, callContext) {
              PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
            }
            _ <- NewStyle.function.tryons(checkPaymentProductError(paymentProduct), 404, callContext) {
              TransactionRequestTypes.withName(paymentProduct.replaceAll("-", "_").toUpperCase)
            }
            (payment, _) <- lockOwnPayment(paymentId, callContext)
            (startedChallenges, _) <- NewStyle.function.getChallengesByTransactionRequestId(paymentId, callContext)
            _ <- Helper.booleanToFuture(TooManyOpenAuthorisations, 409, callContext)(
              BgOpenAuthorisations.roomForAnother(challengesOfKind(startedChallenges, InitiationChallenge)))
            // A payment initiated without a PSU is authorised by the PSU it is for, signed in at the
            // ASPSP: they must be able to pay from the account and the amount must be within their
            // payment limit, the challenge goes to them, and the payment is bound to them from here on.
            initiation <- readInitiationOf(payment, callContext)
            _ <- if (initiation.waitingForPsu) for {
              psu <- authorisingPsu(callContext)
              _ <- payerMayInitiate(psu, payment, callContext)
              charge <- payerChargeWithinLimit(psu, payment, callContext)
              bound <- Future(bindPsu(payment, psu, charge))
              // Bound to another PSU between the access check and here: theirs now, not this caller's.
              _ <- Helper.booleanToFuture(s"$PaymentNotInitiatedByCaller Payment id: $paymentId.", 403, callContext)(bound)
            } yield () else Future.successful(())
            (challenges, _) <- NewStyle.function.createChallengesC2(
              List(u.userId),
              InitiationChallenge,
              Some(paymentId),
              getScaMethodAtInstance(SEPA_CREDIT_TRANSFERS.toString).toOption,
              Some(StrongCustomerAuthenticationStatus.received),
              None,
              None,
              callContext
            )
            challenge <- NewStyle.function.tryons(InvalidConnectorResponseForCreateChallenge, 400, callContext) {
              challenges.head
            }
          } yield {
            JSONFactory_BERLIN_GROUP_1_3.createStartPaymentAuthorisationJson(paymentId, challenge, paymentService, paymentProduct)
          }
        } else if (checkUpdatePsuAuthentication(parsedJson) || checkSelectPsuAuthenticationMethod(parsedJson)) {
          // Steps of the Embedded approach, which OBP does not implement. They are refused, not answered
          // with an example of a successful step for an authorisation nothing has happened to.
          Helper.booleanToFuture(EmbeddedScaStepNotSupported, failCode = 400, cc = callContext)(false).map(_ => json.parse("{}"))
        } else {
          // None of the recognised shapes. A malformed request has to be reported as one; handing
          // back an id that was never minted only moves the failure somewhere harder to read.
          Helper.booleanToFuture(
            failMsg = s"$InvalidJsonFormat The Json body should be empty, or one of " +
              s"updatePsuAuthentication, selectPsuAuthenticationMethod or transactionAuthorisation.",
            failCode = 400, cc = callContext)(false).map(_ => json.parse("{}"))
        }
      }
  }

  // ── POST /{paymentService}/{paymentProduct}/{paymentId}/cancellation-authorisations (3 variants) ─
  lazy val startPaymentInitiationCancellationAuthorisationAll: Http4sRoute = Http4sRoute {
    case req @ POST -> `bgV13Prefix` / paymentService / paymentProduct / paymentId / `CancellationAuthorisations` =>
      EndpointHelpers.executeFutureCreated(req) {
        val cc          = req.callContext
        val callContext = Some(cc)
        val u           = cc.user.openOrThrowException(AuthenticatedUserIsRequired)
        val parsedJson  = scala.util.Try(json.parse(cc.httpBody.getOrElse(""))).getOrElse(json.JNothing)
        if (startsAuthorisation(parsedJson)) {
          for {
            _ <- passesPsd2Pisp(callContext)
            _ <- NewStyle.function.tryons(checkPaymentServerTypeError(paymentService), 404, callContext) {
              PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
            }
            _ <- NewStyle.function.tryons(checkPaymentProductError(paymentProduct), 404, callContext) {
              TransactionRequestTypes.withName(paymentProduct.replaceAll("-", "_").toUpperCase)
            }
            (transactionRequest, _) <- lockOwnPayment(paymentId, callContext)
            _ <- Helper.booleanToFuture(failMsg = CannotStartTheAuthorisationProcessForTheCancellation, cc = callContext) {
              transactionRequest.status == TransactionRequestStatus.CANCELLATION_PENDING.toString
            }
            (startedChallenges, _) <- NewStyle.function.getChallengesByTransactionRequestId(paymentId, callContext)
            _ <- Helper.booleanToFuture(TooManyOpenAuthorisations, 409, callContext)(
              BgOpenAuthorisations.roomForAnother(challengesOfKind(startedChallenges, CancellationChallenge)))
            (challenges, _) <- NewStyle.function.createChallengesC2(
              List(u.userId),
              CancellationChallenge,
              Some(paymentId),
              getScaMethodAtInstance(SEPA_CREDIT_TRANSFERS.toString).toOption,
              Some(StrongCustomerAuthenticationStatus.received),
              None,
              None,
              callContext
            )
            challenge <- NewStyle.function.tryons(InvalidConnectorResponseForCreateChallenge, 400, callContext) {
              challenges.head
            }
          } yield {
            JSONFactory_BERLIN_GROUP_1_3.createStartPaymentInitiationCancellationAuthorisation(
              challenge, paymentService, paymentProduct, paymentId
            )
          }
        } else if (checkUpdatePsuAuthentication(parsedJson) || checkSelectPsuAuthenticationMethod(parsedJson)) {
          // Steps of the Embedded approach, which OBP does not implement. They are refused, not answered
          // with an example of a successful step for an authorisation nothing has happened to.
          Helper.booleanToFuture(EmbeddedScaStepNotSupported, failCode = 400, cc = callContext)(false).map(_ => json.parse("{}"))
        } else {
          // None of the recognised shapes. A malformed request has to be reported as one; handing
          // back an id that was never minted only moves the failure somewhere harder to read.
          Helper.booleanToFuture(
            failMsg = s"$InvalidJsonFormat The Json body should be empty, or one of " +
              s"updatePsuAuthentication, selectPsuAuthenticationMethod or transactionAuthorisation.",
            failCode = 400, cc = callContext)(false).map(_ => json.parse("{}"))
        }
      }
  }

  // ── PUT /{paymentService}/{paymentProduct}/{paymentId}/cancellation-authorisations/{authorisationId} (4 variants) ─
  /** The statuses of a payment whose cancellation authorisation may be answered. */
  private val cancellableStatuses = Set(TransactionRequestStatus.INITIATED, TransactionRequestStatus.CANCELLATION_PENDING,
    TransactionRequestStatus.COMPLETED).map(_.toString)

  /** The status a payment had before its cancellation was asked for: booked if it has a transaction, else pending. */
  private def statusBeforeCancellation(transactionRequest: TransactionRequest): TransactionRequestStatus.Value =
    if (Option(transactionRequest.transaction_ids).exists(_.trim.nonEmpty)) TransactionRequestStatus.COMPLETED
    else TransactionRequestStatus.PENDING

  /**
   * Fails with what the bank did to a cancellation, also when the payment's status could not be saved: the caller has
   * to know whether the bank refused or gave no answer. The status that could not be saved is logged.
   */
  private def bankOutcome(paymentId: String, saved: scala.util.Try[Any], outcome: Throwable): Future[Nothing] = {
    saved.failed.foreach(error => logger.error(s"The status of payment $paymentId could not be saved after its cancellation was not confirmed", error))
    Future.failed(outcome)
  }

  lazy val updatePaymentCancellationPsuDataAll: Http4sRoute = Http4sRoute {
    case req @ PUT -> `bgV13Prefix` / paymentService / paymentProduct / paymentId / `CancellationAuthorisations` / authorisationId =>
      EndpointHelpers.executeAndRespond(req) { cc =>
        val callContext = Some(cc)
        val parsedJson  = scala.util.Try(json.parse(cc.httpBody.getOrElse(""))).getOrElse(json.JNothing)
        if (checkTransactionAuthorisation(parsedJson)) {
          for {
            _ <- passesPsd2Pisp(callContext)
            failMsg = s"$InvalidJsonFormat The Json body should be the $UpdatePaymentPsuDataJson "
            transactionAuthorisation <- NewStyle.function.tryons(failMsg, 400, callContext) {
              parsedJson.extract[TransactionAuthorisation]
            }
            _ <- NewStyle.function.tryons(checkPaymentServerTypeError(paymentService), 404, callContext) {
              PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
            }
            _ <- NewStyle.function.tryons(checkPaymentProductError(paymentProduct), 404, callContext) {
              TransactionRequestTypes.withName(paymentProduct.replaceAll("-", "_").toUpperCase)
            }
            transactionRequestId = TransactionRequestId(paymentId)
            (existingTransactionRequest, _) <- lockOwnPayment(transactionRequestId.value, callContext)
            _ <- Helper.booleanToFuture(failMsg = CannotUpdatePSUDataCancellation, cc = callContext) {
              cancellableStatuses.contains(existingTransactionRequest.status)
            }
            (startedChallenge, _) <- NewStyle.function.getChallenge(authorisationId, callContext)
            _ <- requireChallengeOfPayment(startedChallenge, authorisationId, paymentId, CancellationChallenge, 400, callContext)
            (challenge, _) <- NewStyle.function.validateChallengeAnswerC4(
              CancellationChallenge,
              Some(paymentId),
              None,
              authorisationId,
              transactionAuthorisation.scaAuthenticationData,
              SuppliedAnswerType.PLAIN_TEXT_VALUE,
              callContext
            )
            (fromAccount, _) <- NewStyle.function.checkBankAccountExists(
              BankId(existingTransactionRequest.from.bank_id),
              AccountId(existingTransactionRequest.from.account_id),
              callContext
            )
            _ <- challenge.scaStatus match {
              // The PSU has authorised the cancellation, so the bank carries it out. The payment is marked
              // cancelled only once the bank says it is; a refusal is answered with an error and changes nothing.
              // When no answer comes, the bank may have cancelled it, so it keeps waiting for its cancellation.
              // Two cancellation authorisations can be answered correctly at the same moment: the lock taken above
              // lets one reach the bank, and the other then finds the payment already cancelled. If the bank refuses, the
              // payment is put back as it was before its cancellation was asked for.
              case Some(status) if status == StrongCustomerAuthenticationStatus.finalised =>
                for {
                  (current, _) <- getOwnPaymentImpl(paymentId, callContext)
                  _ <- Helper.booleanToFuture(failMsg = CannotUpdatePSUDataCancellation, cc = callContext) {
                    cancellableStatuses.contains(current.status)
                  }
                  _ <- NewStyle.function.confirmPaymentCancellation(current.id,
                    TransactionId(Option(current.transaction_ids).getOrElse("")), challenge.challengeId, callContext
                  ).recoverWith {
                    case unknown if Option(unknown.getMessage).exists(_.contains(PaymentCancellationOutcomeUnknown.takeWhile(_ != ':'))) =>
                      logger.error(s"The bank gave no answer to the cancellation of payment $paymentId and may have cancelled it; " +
                        s"it is left ${CANCELLATION_PENDING.toString}. Check with the bank.", unknown)
                      // An earlier refusal may have put the payment back already.
                      val waiting =
                        if (current.status == CANCELLATION_PENDING.toString) Future.successful(Full(true))
                        else NewStyle.function.saveTransactionRequestStatusImpl(current.id, CANCELLATION_PENDING.toString, callContext)
                      waiting.transformWith(saved => bankOutcome(paymentId, saved, unknown))
                    case refused =>
                      val restored =
                        if (current.status == TransactionRequestStatus.CANCELLATION_PENDING.toString)
                          NewStyle.function.saveTransactionRequestStatusImpl(current.id, statusBeforeCancellation(current).toString, callContext)
                        else Future.successful(Full(true))
                      restored.transformWith(saved => bankOutcome(paymentId, saved, refused))
                  }
                  // The authorisation is used up and the bank has cancelled the payment, so an error here must not
                  // read as if nothing had happened.
                  saved <- Future.unit.flatMap(_ =>
                    NewStyle.function.saveTransactionRequestStatusImpl(current.id, CANCELLED.toString, callContext)
                  ).recoverWith { case notSaved =>
                    logger.error(s"The bank has cancelled payment $paymentId, but the status ${CANCELLED.toString} could not be saved. " +
                      s"The payment is still shown as ${current.status}; set its status by hand.", notSaved)
                    Helper.booleanToFuture(PaymentCancelledStatusNotSaved, 500, callContext)(false)
                  }
                } yield saved
              // A failed cancellation leaves the payment as it was before its cancellation was asked for.
              // It was booked if it has a transaction, and pending otherwise; it can be cancelled again.
              // Only if the payment is still waiting for its cancellation: a cancellation another authorisation has
              // just carried out is not undone.
              case Some(status) if status == StrongCustomerAuthenticationStatus.failed &&
                existingTransactionRequest.status == TransactionRequestStatus.CANCELLATION_PENDING.toString =>
                for {
                  (current, _) <- getOwnPaymentImpl(paymentId, callContext)
                  restored <-
                    if (current.status == TransactionRequestStatus.CANCELLATION_PENDING.toString)
                      NewStyle.function.saveTransactionRequestStatusImpl(current.id,
                        statusBeforeCancellation(current).toString, callContext)
                    else Future.successful(Full(true))
                } yield restored
              case _ =>
                Future(Full(true))
            }
          } yield {
            JSONFactory_BERLIN_GROUP_1_3.createStartPaymentCancellationAuthorisationJson(
              challenge, paymentService, paymentProduct, paymentId
            )
          }
        } else if (checkUpdatePsuAuthentication(parsedJson) || checkSelectPsuAuthenticationMethod(parsedJson) ||
            checkAuthorisationConfirmation(parsedJson)) {
          // Steps of the Embedded approach, which OBP does not implement. They are refused, not answered
          // with an example of a successful step for an authorisation nothing has happened to.
          Helper.booleanToFuture(EmbeddedScaStepNotSupported, failCode = 400, cc = callContext)(false).map(_ => json.parse("{}"))
        } else {
          // None of the four Berlin Group shapes. Malformed, and it has to say so: claiming an SCA
          // outcome for a request the server could not read is worse than any of them.
          Helper.booleanToFuture(
            failMsg = s"$InvalidJsonFormat The Json body should be one of updatePsuAuthentication, " +
              s"selectPsuAuthenticationMethod, transactionAuthorisation or authorisationConfirmation.",
            failCode = 400, cc = callContext)(false).map(_ => json.parse("{}"))
        }
      }
  }

  // ── PUT /{paymentService}/{paymentProduct}/{paymentId}/authorisations/{authorisationId} (4 variants) ─
  lazy val updatePaymentPsuDataAll: Http4sRoute = Http4sRoute {
    case req @ PUT -> `bgV13Prefix` / paymentService / paymentProduct / paymentId / "authorisations" / authorisationId =>
      EndpointHelpers.executeAndRespond(req) { cc =>
        val callContext = Some(cc)
        val parsedJson  = scala.util.Try(json.parse(cc.httpBody.getOrElse(""))).getOrElse(json.JNothing)
        if (checkTransactionAuthorisation(parsedJson)) {
          val u = cc.user.openOrThrowException(AuthenticatedUserIsRequired)
          for {
            _ <- passesPsd2Pisp(callContext)
            failMsg = s"$InvalidJsonFormat The Json body should be the $TransactionAuthorisation "
            transactionAuthorisationJson <- NewStyle.function.tryons(failMsg, 400, callContext) {
              parsedJson.extract[TransactionAuthorisation]
            }
            _ <- NewStyle.function.tryons(checkPaymentServerTypeError(paymentService), 404, callContext) {
              PaymentServiceTypes.withName(paymentService.replaceAll("-", "_"))
            }
            _ <- NewStyle.function.tryons(checkPaymentProductError(paymentProduct), 404, callContext) {
              TransactionRequestTypes.withName(paymentProduct.replaceAll("-", "_").toUpperCase)
            }
            transactionRequestId = TransactionRequestId(paymentId)
            (existingTransactionRequest, _) <- lockOwnPayment(transactionRequestId.value, callContext)
            _ <- Helper.booleanToFuture(failMsg = CannotUpdatePSUData, cc = callContext) {
              existingTransactionRequest.status == TransactionStatus.RCVD.code
            }
            // Checked again here, as the PSU's access or limit may have changed since the authorisation started.
            initiation <- readInitiationOf(existingTransactionRequest, callContext)
            _ <- if (initiation.waitingForPsu) for {
              psu <- authorisingPsu(callContext)
              _ <- payerMayInitiate(psu, existingTransactionRequest, callContext)
              _ <- payerChargeWithinLimit(psu, existingTransactionRequest, callContext)
            } yield () else Future.successful(())
            (startedChallenge, _) <- NewStyle.function.getChallenge(authorisationId, callContext)
            _ <- requireChallengeOfPayment(startedChallenge, authorisationId, paymentId, InitiationChallenge, 400, callContext)
            (challenge, _) <- NewStyle.function.validateChallengeAnswerC4(
              InitiationChallenge,
              Some(paymentId),
              None,
              authorisationId,
              transactionAuthorisationJson.scaAuthenticationData,
              SuppliedAnswerType.PLAIN_TEXT_VALUE,
              callContext
            )
            (fromAccount, _) <- NewStyle.function.checkBankAccountExists(
              BankId(existingTransactionRequest.from.bank_id),
              AccountId(existingTransactionRequest.from.account_id),
              callContext
            )
            _ <- challenge.scaStatus match {
              case Some(status) if status == StrongCustomerAuthenticationStatus.finalised =>
                // A payment may have several open authorisations, and each can be answered correctly at the
                // same moment. Only the answer that moves the payment out of RCVD books it; the others find it
                // already taken.
                bookOnce(fromAccount, existingTransactionRequest, TransactionStatus.RCVD.code, callContext) flatMap { booked =>
                  Helper.booleanToFuture(failMsg = CannotUpdatePSUData, failCode = 409, cc = callContext)(booked)
                }
              case Some(status) if status == StrongCustomerAuthenticationStatus.failed =>
                // Only a payment that still waits for its authorisation is rejected: another authorisation may
                // have booked it, or it may have been cancelled, in the meantime.
                for {
                  (current, _) <- getOwnPaymentImpl(paymentId, callContext)
                  saved <-
                    if (current.status == TransactionStatus.RCVD.code)
                      NewStyle.function.saveTransactionRequestStatusImpl(current.id, REJECTED.toString, callContext)
                    else Future.successful(Full(true))
                } yield saved
              case _ =>
                Future(Full(true))
            }
          } yield {
            JSONFactory_BERLIN_GROUP_1_3.createUpdatePaymentPsuDataTransactionAuthorisationJson(paymentId, challenge, paymentService, paymentProduct)
          }
        } else if (checkUpdatePsuAuthentication(parsedJson) || checkSelectPsuAuthenticationMethod(parsedJson) ||
            checkAuthorisationConfirmation(parsedJson)) {
          // Steps of the Embedded approach, which OBP does not implement. They are refused, not answered
          // with an example of a successful step for an authorisation nothing has happened to.
          Helper.booleanToFuture(EmbeddedScaStepNotSupported, failCode = 400, cc = callContext)(false).map(_ => json.parse("{}"))
        } else {
          // None of the four Berlin Group shapes. Malformed, and it has to say so: claiming an SCA
          // outcome for a request the server could not read is worse than any of them.
          Helper.booleanToFuture(
            failMsg = s"$InvalidJsonFormat The Json body should be one of updatePsuAuthentication, " +
              s"selectPsuAuthenticationMethod, transactionAuthorisation or authorisationConfirmation.",
            failCode = 400, cc = callContext)(false).map(_ => json.parse("{}"))
        }
      }
  }

  // ── ResourceDocs ───────────────────────────────────────────────────────────────────────────────────

  private val generalPaymentSummaryText: String =
    s"""  This method is used to initiate a payment at the ASPSP.

  ## Variants of Payment Initiation Requests

  This method to initiate a payment initiation at the ASPSP can be sent with either a JSON body or an pain.001 body depending on the payment product in the path.

  There are the following **payment products**:

    - Payment products with payment information in *JSON* format:
      - ***sepa-credit-transfers***
      - ***instant-sepa-credit-transfers***
      - ***target-2-payments***
      - ***cross-border-credit-transfers***
    - Payment products with payment information in *pain.001* XML format:
      - ***pain.001-sepa-credit-transfers***
      - ***pain.001-instant-sepa-credit-transfers***
      - ***pain.001-target-2-payments***
      - ***pain.001-cross-border-credit-transfers***

    - Furthermore the request body depends on the **payment-service**
      - ***payments***: A single payment initiation request.
      - ***bulk-payments***: A collection of several payment iniatiation requests.
        In case of a *pain.001* message there are more than one payments contained in the *pain.001 message.
        In case of a *JSON* there are several JSON payment blocks contained in a joining list.
      - ***periodic-payments***:
       Create a standing order initiation resource for recurrent i.e. periodic payments addressable under {paymentId}
       with all data relevant for the corresponding payment product and the execution of the standing order contained in a JSON body.

  This is the first step in the API to initiate the related recurring/periodic payment.

  Additional Instructions:

  for PAYMENT_SERVICE use payments

  for PAYMENT_PRODUCT use sepa-credit-transfers
  """

  private val generalStartPaymentAuthorisationSummary: String =
    s"""${mockedDataText(true)}
Create an authorisation sub-resource and start the authorisation process.
The message might in addition transmit authentication and authorisation related data.

This method is iterated n times for a n times SCA authorisation in a
corporate context, each creating an own authorisation sub-endpoint for
the corresponding PSU authorising the transaction.

The ASPSP might make the usage of this access method unnecessary in case
of only one SCA process needed, since the related authorisation resource
might be automatically created by the ASPSP after the submission of the
payment data with the first POST payments/{payment-product} call.

The start authorisation process is a process which is needed for creating a new authorisation
or cancellation sub-resource.
"""

  private val startPaymentAuthorisationResponse = JvalueCaseClass(json.parse("""{
    "scaStatus": "received",
    "authorisationId": "88695566-6642-46d5-9985-0d824624f507",
    "psuMessage": "Please check your SMS at a mobile device.",
    "_links": {
      "scaStatus": {"href": "/v1.3/payments/sepa-credit-transfers/1234-wertiq-983/authorisations/88695566-6642-46d5-9985-0d824624f507"}
    }
  }"""))

  private val generalStartPaymentInitiationCancellationAuthorisationSummary: String =
    s"""${mockedDataText(true)}
Creates an authorisation sub-resource and start the authorisation process of the cancellation of the addressed payment.
The message might in addition transmit authentication and authorisation related data.
"""

  private val startPaymentInitiationCancellationAuthorisationResponse = JvalueCaseClass(json.parse("""{
    "scaStatus": "received",
    "authorisationId": "123auth456",
    "psuMessage": "Please use your BankApp for transaction Authorisation.",
    "_links": {
      "scaStatus": {
        "href": "/v1.3/payments/qwer3456tzui7890/authorisations/123auth456"
      }
    }
  }"""))

  private val generalUpdatePaymentCancellationPsuDataSummary: String =
    s"""${mockedDataText(true)}
This method updates PSU data on the cancellation authorisation resource if needed.
It may authorise a cancellation of the payment within the Embedded SCA Approach where needed.
"""

  private val generalUpdatePaymentPsuDataSummary: String =
    s"""${mockedDataText(false)}
This methods updates PSU data on the authorisation resource if needed.
It may authorise a payment within the Embedded SCA Approach where needed.

  NOTE: For this endpoint, for sandbox mode, the `scaAuthenticationData` is fixed value: 123. To make the process work.
        Normally the app use will get SMS/EMAIL to get the value for this process.
"""

  private def initCancelAndGetResourceDocs(): Unit = {
    resourceDocs += ResourceDoc(
      implementedInApiVersion, nameOf(cancelPayment),
      "DELETE", "/PAYMENT_SERVICE/PAYMENT_PRODUCT/PAYMENTID",
      "Payment Cancellation Request",
      s"""${mockedDataText(false)}
This method initiates the cancellation of a payment. Depending on the payment-service, the payment-product
and the ASPSP's implementation, this TPP call might be sufficient to cancel a payment. If an authorisation
of the payment cancellation is mandated by the ASPSP, a corresponding hyperlink will be contained in the
response message. Cancels the addressed payment with resource identification paymentId if applicable to the
payment-service, payment-product and received in product related timelines (e.g. before end of business day
for scheduled payments of the last business day before the scheduled execution day). The response to this
DELETE command will tell the TPP whether the * access method was rejected * access method was successful,
or * access method is generally applicable, but further authorisation processes are needed.
""",
      EmptyBody,
      CancelPaymentResponseJson(
        "ACTC",
        _links = CancelPaymentResponseLinks(
          self            = LinkHrefJson(s"/v1.3/payments/sepa-credit-transfers/1234-wertiq-983"),
          status          = LinkHrefJson(s"/v1.3/payments/sepa-credit-transfers/1234-wertiq-983/status"),
          startAuthorisation = LinkHrefJson(s"/v1.3/payments/sepa-credit-transfers/1234-wertiq-983/cancellation-authorisations")
        )
      ),
      List(AuthenticatedUserIsRequired, InvalidTransactionRequestType, TransactionRequestCannotBeCancelled, UnknownError),
      apiTagPSD2PIS :: Nil,
      http4sPartialFunction = Some(cancelPayment)
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion, nameOf(getPaymentCancellationScaStatus),
      "GET", "/PAYMENT_SERVICE/PAYMENT_PRODUCT/PAYMENTID/cancellation-authorisations/CANCELLATIONID",
      "Read the SCA status of the payment cancellation's authorisation.",
      s"""${mockedDataText(false)}
This method returns the SCA status of a payment initiation's authorisation sub-resource.
""",
      EmptyBody,
      JvalueCaseClass(json.parse("""{"scaStatus" : "psuAuthenticated"}""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(getPaymentCancellationScaStatus)
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion, nameOf(getPaymentInformation),
      "GET", "/PAYMENT_SERVICE/PAYMENT_PRODUCT/PAYMENTID",
      "Get Payment Information",
      s"""${mockedDataText(false)}
Returns the content of a payment object""",
      EmptyBody,
      JvalueCaseClass(json.parse("""{
        "debtorAccount":{
          "iban":"GR12 1234 5123 4511 3981 4475 477"
        },
        "instructedAmount":{
          "currency":"EUR",
          "amount":"1234"
        },
        "creditorAccount":{
          "iban":"GR12 1234 5123 4514 4575 3645 077"
        },
        "creditorName":"70charname",
        "transactionStatus":"ACCP"
      }""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(getPaymentInformation)
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion, nameOf(getPaymentInitiationAuthorisation),
      "GET", "/PAYMENT_SERVICE/PAYMENT_PRODUCT/PAYMENTID/authorisations",
      "Get Payment Initiation Authorisation Sub-Resources Request",
      s"""${mockedDataText(false)}
Read a list of all authorisation subresources IDs which have been created.

This function returns an array of hyperlinks to all generated authorisation sub-resources.
""",
      EmptyBody,
      JvalueCaseClass(json.parse("""{"authorisationIds" : ["940948c7-1c86-4d88-977e-e739bf2c1492"]}""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(getPaymentInitiationAuthorisation)
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion, nameOf(getPaymentInitiationCancellationAuthorisationInformation),
      "GET", "/PAYMENT_SERVICE/PAYMENT_PRODUCT/PAYMENTID/cancellation-authorisations",
      "Get Cancellation Authorisation Sub-Resources Request",
      s"""${mockedDataText(false)}
Retrieve a list of all created cancellation authorisation sub-resources.
""",
      EmptyBody,
      JvalueCaseClass(json.parse("""{"cancellationIds" : ["faa3657e-13f0-4feb-a6c3-34bf21a9ae8e"]}""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(getPaymentInitiationCancellationAuthorisationInformation)
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion, nameOf(getPaymentInitiationScaStatus),
      "GET", PaymentAuthorisationPath,
      "Read the SCA Status of the payment authorisation",
      s"""${mockedDataText(false)}
This method returns the SCA status of a payment initiation's authorisation sub-resource.
""",
      EmptyBody,
      JvalueCaseClass(json.parse("""{"scaStatus" : "psuAuthenticated"}""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(getPaymentInitiationScaStatus)
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion, nameOf(getPaymentInitiationStatus),
      "GET", "/PAYMENT_SERVICE/PAYMENT_PRODUCT/PAYMENT_ID/status",
      "Payment initiation status request",
      s"""${mockedDataText(false)}
Check the transaction status of a payment initiation.""",
      EmptyBody,
      JvalueCaseClass(json.parse(s"""{"transactionStatus": "${TransactionStatus.ACCP.code}"}""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(getPaymentInitiationStatus)
    )
  }

  private def initInitiatePaymentResourceDocs(): Unit = {
    val initiatePaymentRequestBody = JvalueCaseClass(json.parse(s"""{
      "debtorAccount": {"iban": "DE123456987480123"},
      "instructedAmount": {"currency": "EUR", "amount": "100"},
      "creditorAccount": {"iban": "UK12 1234 5123 4517 2948 6166 077"},
      "creditorName": "70charname"
    }"""))
    val initiatePaymentResponseBody = JvalueCaseClass(json.parse(s"""{
      "transactionStatus": "${TransactionStatus.RCVD.code}",
      "paymentId": "1234-wertiq-983",
      "_links": {
        "scaRedirect": {"href": "$getServerUrl/otp?flow=payment&paymentService=payments&paymentProduct=sepa_credit_transfers&paymentId=b0472c21-6cea-4ee0-b036-3e253adb3b0b"},
        "self": {"href": "/v1.3/payments/sepa-credit-transfers/1234-wertiq-983"},
        "status": {"href": "/v1.3/payments/sepa-credit-transfers/1234-wertiq-983/status"}
      }
    }"""))

    resourceDocs += ResourceDoc(
      implementedInApiVersion, nameOf(initiatePayments),
      "POST", "/payments/PAYMENT_PRODUCT",
      "Payment initiation request(payments)",
      s"""${mockedDataText(false)}
$generalPaymentSummaryText""",
      initiatePaymentRequestBody,
      initiatePaymentResponseBody,
      List(ApplicationNotIdentified, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(initiatePayments)
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion, nameOf(initiatePeriodicPayments),
      "POST", "/periodic-payments/PAYMENT_PRODUCT",
      "Payment initiation request(periodic-payments)",
      s"""${mockedDataText(false)}
$generalPaymentSummaryText""",
      JvalueCaseClass(json.parse(s"""{
        "instructedAmount": {"currency": "EUR", "amount": "123"},
        "debtorAccount": {"iban": "DE40100100103307118608"},
        "creditorName": "Merchant123",
        "creditorAccount": {"iban": "DE23100120020123456789"},
        "remittanceInformationUnstructured": "Ref Number Abonnement",
        "startDate": "2018-03-01",
        "executionRule": "preceding",
        "frequency": "Monthly",
        "dayOfExecution": "01"
      }""")),
      JvalueCaseClass(json.parse(s"""{
        "transactionStatus": "${TransactionStatus.RCVD.code}",
        "paymentId": "1234-wertiq-983",
        "_links": {
          "scaRedirect": {"href": "$getServerUrl/otp?flow=payment&paymentService=payments&paymentProduct=sepa_credit_transfers&paymentId=b0472c21-6cea-4ee0-b036-3e253adb3b0b"},
          "self": {"href": "/v1.3/periodic-payments/instant-sepa-credit-transfer/1234-wertiq-983"},
          "status": {"href": "/v1.3/periodic-payments/instant-sepa-credit-transfer/1234-wertiq-983/status"}
        }
      }""")),
      List(ApplicationNotIdentified, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(initiatePeriodicPayments)
    )

    resourceDocs += ResourceDoc(
      implementedInApiVersion, nameOf(initiateBulkPayments),
      "POST", "/bulk-payments/PAYMENT_PRODUCT",
      "Payment initiation request(bulk-payments)",
      s"""${mockedDataText(true)}
$generalPaymentSummaryText""",
      JvalueCaseClass(json.parse(s"""{
        "batchBookingPreferred": "true",
        "debtorAccount": {"iban": "DE40100100103307118608"},
        "paymentInformationId": "my-bulk-identification-1234",
        "requestedExecutionDate": "2018-08-01",
        "payments": [
          {"instructedAmount": {"currency": "EUR", "amount": "123.50"}, "creditorName": "Merchant123",
           "creditorAccount": {"iban": "DE02100100109307118603"},
           "remittanceInformationUnstructured": "Ref Number Merchant 1"},
          {"instructedAmount": {"currency": "EUR", "amount": "34.10"}, "creditorName": "Merchant456",
           "creditorAccount": {"iban": "FR7612345987650123456789014"},
           "remittanceInformationUnstructured": "Ref Number Merchant 2"}
        ]
      }""")),
      JvalueCaseClass(json.parse(s"""{
        "transactionStatus": "${TransactionStatus.RCVD.code}",
        "paymentId": "1234-wertiq-983",
        "_links": {
          "scaRedirect": {"href": "$getServerUrl/otp?flow=payment&paymentService=payments&paymentProduct=sepa_credit_transfers&paymentId=b0472c21-6cea-4ee0-b036-3e253adb3b0b"},
          "self": {"href": "/v1.3/bulk-payments/sepa-credit-transfers/1234-wertiq-983"},
          "status": {"href": "/v1.3/bulk-payments/sepa-credit-transfers/1234-wertiq-983/status"}
        }
      }""")),
      List(ApplicationNotIdentified, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(initiateBulkPayments)
    )
  }

  private def initStartAuthorisationResourceDocs(): Unit = {
    // POST /PAYMENT_SERVICE/PAYMENT_PRODUCT/PAYMENT_ID/authorisations — 3 body variants
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "startPaymentAuthorisationUpdatePsuAuthentication",
      "POST", PaymentAuthorisationsPath,
      "Start the authorisation process for a payment initiation (updatePsuAuthentication)",
      generalStartPaymentAuthorisationSummary,
      JvalueCaseClass(json.parse(PsuPasswordExample)),
      startPaymentAuthorisationResponse,
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(startPaymentAuthorisationAll)
    )
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "startPaymentAuthorisationSelectPsuAuthenticationMethod",
      "POST", PaymentAuthorisationsPath,
      "Start the authorisation process for a payment initiation (selectPsuAuthenticationMethod)",
      generalStartPaymentAuthorisationSummary,
      JvalueCaseClass(json.parse(AuthenticationMethodExample)),
      startPaymentAuthorisationResponse,
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(startPaymentAuthorisationAll)
    )
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "startPaymentAuthorisationTransactionAuthorisation",
      "POST", PaymentAuthorisationsPath,
      "Start the authorisation process for a payment initiation (transactionAuthorisation)",
      s"""${mockedDataText(false)}
Create an authorisation sub-resource and start the authorisation process.
The message might in addition transmit authentication and authorisation related data.
""",
      JvalueCaseClass(json.parse(ScaAnswerExample)),
      startPaymentAuthorisationResponse,
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(startPaymentAuthorisationAll)
    )

    // POST /PAYMENT_SERVICE/PAYMENT_PRODUCT/PAYMENT_ID/cancellation-authorisations — 3 body variants
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "startPaymentInitiationCancellationAuthorisationTransactionAuthorisation",
      "POST", CancellationAuthorisationsPath,
      "Start the authorisation process for the cancellation of the addressed payment (transactionAuthorisation)",
      s"""${mockedDataText(false)}
Creates an authorisation sub-resource and start the authorisation process of the cancellation of the addressed payment.
""",
      JvalueCaseClass(json.parse("""{"scaAuthenticationData":""}""")),
      JvalueCaseClass(json.parse("""{
        "scaStatus": "received",
        "authorisationId": "123auth456",
        "psuMessage": "Please use your BankApp for transaction Authorisation.",
        "_links": {"scaStatus": {"href": "/v1.3/payments/qwer3456tzui7890/authorisations/123auth456"}}
      }""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(startPaymentInitiationCancellationAuthorisationAll)
    )
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "startPaymentInitiationCancellationAuthorisationUpdatePsuAuthentication",
      "POST", CancellationAuthorisationsPath,
      "Start the authorisation process for the cancellation of the addressed payment (updatePsuAuthentication)",
      generalStartPaymentInitiationCancellationAuthorisationSummary,
      JvalueCaseClass(json.parse(PsuPasswordExample)),
      startPaymentInitiationCancellationAuthorisationResponse,
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(startPaymentInitiationCancellationAuthorisationAll)
    )
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "startPaymentInitiationCancellationAuthorisationSelectPsuAuthenticationMethod",
      "POST", CancellationAuthorisationsPath,
      "Start the authorisation process for the cancellation of the addressed payment (selectPsuAuthenticationMethod)",
      generalStartPaymentInitiationCancellationAuthorisationSummary,
      JvalueCaseClass(json.parse(AuthenticationMethodExample)),
      startPaymentInitiationCancellationAuthorisationResponse,
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(startPaymentInitiationCancellationAuthorisationAll)
    )
  }

  private def initUpdatePsuDataResourceDocs(): Unit = {
    // PUT /PAYMENT_SERVICE/PAYMENT_PRODUCT/PAYMENT_ID/cancellation-authorisations/AUTHORISATION_ID — 4 variants
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "updatePaymentCancellationPsuDataTransactionAuthorisation",
      "PUT", CancellationAuthorisationPath,
      "Update PSU Data for payment initiation cancellation (transactionAuthorisation)",
      s"""${mockedDataText(false)}
This method updates PSU data on the cancellation authorisation resource if needed.
""",
      JvalueCaseClass(json.parse(ScaAnswerExample)),
      JvalueCaseClass(json.parse("""{
        "scaStatus":"finalised",
        "psuMessage":"Please check your SMS at a mobile device.",
        "_links":{"scaStatus":"/v1.3/payments/sepa-credit-transfers/PAYMENT_ID/4f4a8b7f-9968-4183-92ab-ca512b396bfc"}
      }""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(updatePaymentCancellationPsuDataAll)
    )
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "updatePaymentCancellationPsuDataUpdatePsuAuthentication",
      "PUT", CancellationAuthorisationPath,
      "Update PSU Data for payment initiation cancellation (updatePsuAuthentication)",
      generalUpdatePaymentCancellationPsuDataSummary,
      JvalueCaseClass(json.parse("""{"psuData":{"password":"start12"}}""")),
      JvalueCaseClass(json.parse("""{
        "scaStatus": "psuAuthenticated",
        "_links": {"authoriseTransaction": {"href": "/psd2/v1.3/payments/1234-wertiq-983/authorisations/123auth456"}}
      }""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(updatePaymentCancellationPsuDataAll)
    )
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "updatePaymentCancellationPsuDataSelectPsuAuthenticationMethod",
      "PUT", CancellationAuthorisationPath,
      "Update PSU Data for payment initiation cancellation (selectPsuAuthenticationMethod)",
      generalUpdatePaymentCancellationPsuDataSummary,
      JvalueCaseClass(json.parse(AuthenticationMethodExample)),
      JvalueCaseClass(json.parse("""{
        "scaStatus": "scaMethodSelected",
        "chosenScaMethod": {"authenticationType": "SMS_OTP", "authenticationMethodId": "myAuthenticationID"},
        "challengeData": {"otpMaxLength": 6, "otpFormat": "integer"},
        "_links": {"authoriseTransaction": {"href": "/psd2/v1.3/payments/1234-wertiq-983/authorisations/123auth456"}}
      }""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(updatePaymentCancellationPsuDataAll)
    )
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "updatePaymentCancellationPsuDataAuthorisationConfirmation",
      "PUT", CancellationAuthorisationPath,
      "Update PSU Data for payment initiation cancellation (authorisationConfirmation)",
      generalUpdatePaymentCancellationPsuDataSummary,
      JvalueCaseClass(json.parse("""{"confirmationCode":"confirmationCode"}""")),
      JvalueCaseClass(json.parse("""{
        "scaStatus": "finalised",
        "_links":{"status":  {"href":"/v1.3/payments/sepa-credit-transfers/qwer3456tzui7890/status"}}
      }""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(updatePaymentCancellationPsuDataAll)
    )

    // PUT /PAYMENT_SERVICE/PAYMENT_PRODUCT/PAYMENT_ID/authorisations/AUTHORISATION_ID — 4 variants
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "updatePaymentPsuDataTransactionAuthorisation",
      "PUT", PaymentAuthorisationPath,
      "Update PSU data for payment initiation (transactionAuthorisation)",
      generalUpdatePaymentPsuDataSummary,
      JvalueCaseClass(json.parse(ScaAnswerExample)),
      JvalueCaseClass(json.parse("""{
        "scaStatus": "finalised",
        "psuMessage": "Please check your SMS at a mobile device.",
        "_links": {"scaStatus": {"href":"/v1.3/payments/sepa-credit-transfers/1234-wertiq-983/authorisations/88695566-6642-46d5-9985-0d824624f507"}}
      }""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(updatePaymentPsuDataAll)
    )
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "updatePaymentPsuDataUpdatePsuAuthentication",
      "PUT", PaymentAuthorisationPath,
      "Update PSU data for payment initiation (updatePsuAuthentication)",
      generalUpdatePaymentPsuDataSummary,
      JvalueCaseClass(json.parse(PsuPasswordExample)),
      JvalueCaseClass(json.parse("""{
        "scaStatus": "finalised",
        "_links": {"scaStatus": {"href":"/v1.3/payments/sepa-credit-transfers/1234-wertiq-983/authorisations/88695566-6642-46d5-9985-0d824624f507"}}
      }""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(updatePaymentPsuDataAll)
    )
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "updatePaymentPsuDataSelectPsuAuthenticationMethod",
      "PUT", PaymentAuthorisationPath,
      "Update PSU data for payment initiation (selectPsuAuthenticationMethod)",
      generalUpdatePaymentPsuDataSummary,
      JvalueCaseClass(json.parse(AuthenticationMethodExample)),
      JvalueCaseClass(json.parse("""{
        "scaStatus": "scaMethodSelected",
        "chosenScaMethod": {"authenticationType": "SMS_OTP", "authenticationMethodId": "myAuthenticationID"},
        "challengeData": {"otpMaxLength": 6, "otpFormat": "integer"},
        "_links": {"authoriseTransaction": {"href": "/psd2/v1.3/payments/1234-wertiq-983/authorisations/123auth456"}}
      }""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(updatePaymentPsuDataAll)
    )
    resourceDocs += ResourceDoc(
      implementedInApiVersion,
      "updatePaymentPsuDataAuthorisationConfirmation",
      "PUT", PaymentAuthorisationPath,
      "Update PSU data for payment initiation (authorisationConfirmation)",
      generalUpdatePaymentPsuDataSummary,
      JvalueCaseClass(json.parse("""{"confirmationCode":"confirmationCode"}""")),
      JvalueCaseClass(json.parse("""{
        "scaStatus": "finalised",
        "_links":{"status":  {"href":"/v1.3/payments/sepa-credit-transfers/qwer3456tzui7890/status"}}
      }""")),
      List(AuthenticatedUserIsRequired, UnknownError),
      apiTagPSD2PIS :: apiTagBerlinGroupM :: Nil,
      http4sPartialFunction = Some(updatePaymentPsuDataAll)
    )
  }

  // Initialise all ResourceDocs at object-construction time
  initCancelAndGetResourceDocs()
  initInitiatePaymentResourceDocs()
  initStartAuthorisationResourceDocs()
  initUpdatePsuDataResourceDocs()

  lazy val routesInOrder: List[Http4sHandler] = List(
    cancelPayment,
    getPaymentCancellationScaStatus,
    getPaymentInformation,
    getPaymentInitiationAuthorisation,
    getPaymentInitiationCancellationAuthorisationInformation,
    getPaymentInitiationScaStatus,
    getPaymentInitiationStatus,
    initiatePayments,
    initiatePeriodicPayments,
    initiateBulkPayments,
    startPaymentAuthorisationAll,
    startPaymentInitiationCancellationAuthorisationAll,
    updatePaymentCancellationPsuDataAll,
    updatePaymentPsuDataAll
  )

  lazy val routes: HttpRoutes[IO] = Http4sRoute.chain(routesInOrder)
}

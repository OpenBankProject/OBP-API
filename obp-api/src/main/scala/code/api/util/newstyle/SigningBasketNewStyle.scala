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

package code.api.util.newstyle

import code.api.berlin.group.v1_3.Http4sBGv13PIS
import code.api.util.APIUtil.unboxFullOrFail
import code.api.util.CallContext
import code.api.util.ErrorMessages.{PaymentNeedsPsuAuthorisation, SigningBasketMemberNotFound, SigningBasketMemberStatusInvalid, SigningBasketNotFound}
import code.signingbaskets.SigningBasketX
import code.util.Helper.{booleanToFuture, failIf, failUnless}
import com.openbankproject.commons.model.{SigningBasketContent, TransactionRequest}
import net.liftweb.common.{Box, Empty}

import scala.concurrent.Future
import scala.util.{Failure, Success}

object SigningBasketNewStyle {

  import com.openbankproject.commons.ExecutionContext.Implicits.global

  /**
   * The basket, if the caller may address it: the consumer (TPP) that created it, acting for the PSU who
   * created it. A basket stored before its PSU was recorded is checked on the consumer alone. A basket that
   * does not exist, one another TPP or another PSU created, and one created before ownership was recorded
   * all answer the same way, so the endpoint is not a way to learn which basket ids exist.
   */
  def getOwnBasket(basketId: String, callContext: Option[CallContext]): Future[SigningBasketContent] = {
    val callingConsumer = callContext.flatMap(_.consumer.toOption).map(_.consumerId.get)
    val callingUser = callContext.flatMap(_.user.toOption).map(_.userId)
    Future(SigningBasketX.signingBasketProvider.vend.getSigningBasketByBasketId(basketId).toOption).flatMap { found =>
      booleanToFuture(SigningBasketNotFound, failCode = 403, cc = callContext) {
        found.exists { content =>
          content.basket.consumerId.isDefined && content.basket.consumerId == callingConsumer &&
            content.basket.userId.forall(owner => callingUser.contains(owner))
        }
      }.map(_ => found.get)
    }
  }

  // A payment initiated for SCA is stored RCVD (BG initiation) or INITIATED; anything else has been booked,
  // rejected or cancelled, or is being authorised some other way.
  val awaitingScaPaymentStatuses = Set("RCVD", "INITIATED")

  /**
   * A payment may join a basket if the caller initiated it (the rule the payment routes use) and it is still
   * waiting for SCA. One that does not exist and one that is somebody else's answer alike. A payment a TPP
   * created without a PSU is authorised only through its own authorisation, by the PSU at the ASPSP, where
   * that PSU's right to pay and payment limit are checked; a basket's SCA checks neither.
   */
  def admitPayments(paymentIds: List[String], callContext: Option[CallContext]): Future[Unit] =
    paymentIds.foldLeft(Future.successful(())) { (previous, paymentId) =>
      previous.flatMap(_ => admitPayment(paymentId, callContext))
    }

  /** Refuses payments that a TPP created without a PSU, and payments whose stored record cannot be read. */
  def refusePaymentsWaitingForPsu(payments: List[TransactionRequest], callContext: Option[CallContext]): Future[Unit] =
    payments.foldLeft(Future.successful(())) { (previous, payment) =>
      for {
        _ <- previous
        initiation <- Http4sBGv13PIS.readInitiationOf(payment, callContext)
        _ <- failIf(initiation.waitingForPsu, PaymentNeedsPsuAuthorisation, 403, callContext)
      } yield ()
    }

  private def admitPayment(paymentId: String, callContext: Option[CallContext]): Future[Unit] =
    Http4sBGv13PIS.getOwnPaymentImpl(paymentId, callContext).transformWith {
      case Success((payment, _)) =>
        for {
          _ <- refusePaymentsWaitingForPsu(List(payment), callContext)
          _ <- failUnless(awaitingScaPaymentStatuses.contains(payment.status), SigningBasketMemberStatusInvalid, 409, callContext)
        } yield ()
      case Failure(_) =>
        Future(unboxFullOrFail(Empty: Box[Unit], callContext, SigningBasketMemberNotFound, 400))
    }
}

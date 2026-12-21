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

package code.bankconnectors

import com.openbankproject.commons.ExecutionContext.Implicits.global
import com.openbankproject.commons.model.{AccountHeld, AccountsBalances, BankAccount, BankIdAccountId, CoreAccount}
import code.api.util.CallContext
import net.liftweb.common.{Box, Full}

import scala.concurrent.Future

/**
 * Connector calls that carry a list of accounts, which may be held at several banks.
 *
 * A call goes to one connector and one bank's Adapter, chosen by the first bank in the list. So a list that spans banks is split into one call for each bank, and the answers are put back together. Otherwise the first bank would be sent the account ids of the other banks, and their accounts would be missing from the answer.
 */
private[bankconnectors] object AccountsAtSeveralBanks {

  private val methodNames = Set("getBankAccounts", "getBankAccountsBalances", "getCoreBankAccounts", "getBankAccountsHeld")

  /**
   * The lists to ask for separately, or Nil when the call needs no splitting. Banks that OBP answers from its own database (the mapped connector) stay together in one list, which comes last.
   */
  def split(methodName: String, args: Array[AnyRef], connectorNameOf: List[BankIdAccountId] => String): List[List[BankIdAccountId]] =
    if (!methodNames.contains(methodName)) Nil
    else args.headOption match {
      case Some(accounts: List[_]) =>
        val bankIdAccountIds = accounts.asInstanceOf[List[BankIdAccountId]]
        val bankIds = bankIdAccountIds.map(_.bankId).distinct
        if (bankIds.size < 2) Nil
        else {
          val accountsByBank = bankIds.map(bankId => bankIdAccountIds.filter(_.bankId == bankId))
          val (mapped, remote) = accountsByBank.partition(connectorNameOf(_) == "mapped")
          if (remote.isEmpty) Nil else remote ++ (if (mapped.isEmpty) Nil else List(mapped.flatten))
        }
      case _ => Nil
    }

  /** One answer from the answers of `split`. When any bank fails, the whole call fails with that bank's error: a list that silently left out a bank's accounts would look complete. */
  def merge(methodName: String, answers: List[AnyRef], callContext: Option[CallContext]): Future[Any] = methodName match {
    case "getBankAccounts" =>
      mergePairs[List[BankAccount]](answers, callContext)(_.flatten)
    case "getBankAccountsHeld" =>
      mergePairs[List[AccountHeld]](answers, callContext)(_.flatten)
    case "getBankAccountsBalances" =>
      mergePairs[AccountsBalances](answers, callContext)(balances => LocalMappedConnector.accountsBalancesOf(balances.flatMap(_.accounts), callContext))
    case "getCoreBankAccounts" =>
      Future.sequence(answers.map(_.asInstanceOf[Future[Box[(List[CoreAccount], Option[CallContext])]]]))
        .map(boxes => allOrFirstFailure(boxes).map(pairs => (pairs.flatMap(_._1), callContext)))
  }

  private def mergePairs[T](answers: List[AnyRef], callContext: Option[CallContext])(combine: List[T] => T): Future[(Box[T], Option[CallContext])] =
    Future.sequence(answers.map(_.asInstanceOf[Future[(Box[T], Option[CallContext])]]))
      .map(pairs => (allOrFirstFailure(pairs.map(_._1)).map(combine), callContext))

  private def allOrFirstFailure[T](boxes: List[Box[T]]): Box[List[T]] =
    boxes.find(_.isEmpty) match {
      case Some(failure) => failure.map(List(_))
      case None => Full(boxes.flatMap(_.toList))
    }
}

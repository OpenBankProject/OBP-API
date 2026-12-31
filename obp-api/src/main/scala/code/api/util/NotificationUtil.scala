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

package code.api.util

import code.api.Constant
import code.entitlement.Entitlement
import code.entitlementrequest.EntitlementRequest
import code.messageoutbox.MessageOutbox
import code.model.dataAccess.AuthUser
import code.users.Users
import code.util.Helper.MdcLoggable
import com.openbankproject.commons.model.User
import net.liftweb.common.{Box, Full}
import net.liftweb.util.Helpers.tryo

object NotificationUtil extends MdcLoggable {
  /**
   * Queue the "you have been granted a Role" email in the message outbox; the relay sends it.
   *
   * The row is written in the caller's transaction, so a grant that is rolled back (a request that
   * fails or times out) emails nobody, and the SMTP send never runs on a request thread. Sending on
   * the shared pool instead let a burst of grants (a Group sync granting dozens of Roles to each
   * member) occupy every thread with blocking sends and stall the whole API.
   */
  def sendEmailRegardingAssignedRole(userId : String, entitlement: Entitlement): Unit =
    sendEmailRegardingAssignedRole(Users.users.vend.getUserByUserId(userId), entitlement)

  def sendEmailRegardingAssignedRole(user: Box[User], entitlement: Entitlement): Unit = {
    val queued = for {
      user <- user
      from <- APIUtil.getPropsValue("mail.api.consumer.registered.sender.address") ?~ "Could not send mail: Missing props param for 'from'"
      row <- {
        val bodyOfMessage : String = s"""Dear ${user.name},
                                        |
                                        |You have been granted the entitlement to use ${entitlement.roleName} on ${Constant.HostName}
                                        |
                                        |Cheers
                                        |""".stripMargin
        tryo(MessageOutbox.enqueueEmail(
          subjectId = entitlement.entitlementId,
          subjectIdType = MessageOutbox.SUBJECT_TYPE_ENTITLEMENT_ID,
          operationName = MessageOutbox.OPERATION_ROLE_GRANTED_EMAIL,
          CommonsEmailWrapper.EmailContent(
            from = from,
            to = List(user.emailAddress),
            subject = s"You have been granted the role: ${entitlement.roleName}",
            textContent = Some(bodyOfMessage)
          )
        ))
      }
    } yield row
    if(queued.isEmpty) {
      val info =
        s"""
           |Sending email is omitted.
           |User: $user
           |Props mail.api.consumer.registered.sender.address: ${APIUtil.getPropsValue("mail.api.consumer.registered.sender.address")}
           |Reason: $queued
           |""".stripMargin
      this.logger.warn(info)
    }
  }

  /**
   * Whether the User's email address counts as validated: for a local User, OBP's own validation; a
   * User from another identity provider has an address that provider has already confirmed.
   */
  def emailValidated(user: User): Boolean =
    Option(user.emailAddress).exists(_.trim.nonEmpty) && (
      user.provider != Constant.localIdentityProvider ||
        AuthUser.findByResourceUserPrimaryKey(user.userPrimaryKey.value).exists(_.validated_?)
    )

  /**
   * Queue one email telling the User that their Entitlement Requests were not granted, and why.
   *
   * Only to a validated address. A request for a Role the User now holds is left out: accepting a
   * request grants the Role and then deletes the request, and the User has had the "granted" email.
   */
  def sendEmailRegardingEntitlementRequestsNotGranted(userId: String, entitlementRequests: List[EntitlementRequest],
                                                      reason: String): Unit = {
    val notGranted = entitlementRequests.filter { entitlementRequest =>
      Entitlement.entitlement.vend.getEntitlement(entitlementRequest.bankId, userId, entitlementRequest.roleName).isEmpty
    }
    Users.users.vend.getUserByUserId(userId) match {
      case Full(user) if notGranted.nonEmpty && emailValidated(user) =>
        APIUtil.getPropsValue("mail.api.consumer.registered.sender.address") match {
          case Full(from) =>
            val roleLines = notGranted.map { entitlementRequest =>
              val where = if (entitlementRequest.bankId.isEmpty) "system role" else s"at bank ${entitlementRequest.bankId}"
              s"  - ${entitlementRequest.roleName} ($where)"
            }.mkString("\n")
            val bodyOfMessage = s"""Dear ${user.name},
                                   |
                                   |Your request for these roles on ${Constant.HostName} was not granted:
                                   |
                                   |$roleLines
                                   |
                                   |$reason You can request a role again if you still need it.
                                   |""".stripMargin
            MessageOutbox.enqueueEmail(
              subjectId = userId,
              subjectIdType = MessageOutbox.SUBJECT_TYPE_USER_ID,
              operationName = MessageOutbox.OPERATION_ENTITLEMENT_REQUEST_NOT_GRANTED_EMAIL,
              CommonsEmailWrapper.EmailContent(
                from = from,
                to = List(user.emailAddress),
                subject = s"Your role request on ${Constant.HostName} was not granted",
                textContent = Some(bodyOfMessage)
              )
            )
          case _ =>
            logger.warn(s"Entitlement request email to user $userId not sent: mail.api.consumer.registered.sender.address is not set")
        }
      case Full(_) if notGranted.nonEmpty =>
        logger.info(s"Entitlement request email to user $userId not sent: their email address is not validated")
      case _ => ()
    }
  }
}

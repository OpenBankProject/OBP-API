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

package code.api.v6_0_0

import com.openbankproject.commons.util.ClassTagExtraction.*
import code.api.util.APIUtil.OAuth._
import code.api.util.ApiRole.canArchiveBankChatRoom
import code.api.util.ErrorMessages.ChatRoomNotFound
import code.chat.ChatRoomTrait
import code.entitlement.Entitlement
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag
import org.json4s.jvalue2extractable

/**
 * A bank chat room can only be archived through the bank it belongs to.
 */
class ChatRoomArchiveTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpointArchiveBank extends Tag("archiveBankChatRoom")

  private def createRoom(bankId: String): String =
    ChatRoomTrait.chatRoomProvider.vend.createChatRoom(
      bankId, s"room-${java.util.UUID.randomUUID()}", "test room", resourceUser2.userId).openOrThrowException("room").chatRoomId

  private def isArchived(chatRoomId: String): Boolean =
    ChatRoomTrait.chatRoomProvider.vend.getChatRoom(chatRoomId).map(_.isArchived).openOr(false)

  private def archiveRequest(bankId: String, chatRoomId: String) =
    (v6_0_0_Request / "banks" / bankId / "chat-rooms" / chatRoomId / "archive-status").PUT <@ (user1)

  Feature(s"Archive Bank Chat Room - PUT /obp/v6.0.0/banks/BANK_ID/chat-rooms/CHAT_ROOM_ID/archive-status - $VersionOfApi") {

    Scenario("A room of another bank is refused with 404 and not archived", ApiEndpointArchiveBank, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId2.value, resourceUser1.userId, canArchiveBankChatRoom.toString)
      val roomId = createRoom(testBankId1.value)
      val response = makePutRequest(archiveRequest(testBankId2.value, roomId), "")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatRoomNotFound)
      isArchived(roomId) should equal(false)
    }

    Scenario("A system room is refused with 404 and not archived", ApiEndpointArchiveBank, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, canArchiveBankChatRoom.toString)
      val roomId = createRoom("")
      val response = makePutRequest(archiveRequest(testBankId1.value, roomId), "")
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatRoomNotFound)
      isArchived(roomId) should equal(false)
    }

    Scenario("A room of the bank in the path is archived with 200", ApiEndpointArchiveBank, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, canArchiveBankChatRoom.toString)
      val roomId = createRoom(testBankId1.value)
      val response = makePutRequest(archiveRequest(testBankId1.value, roomId), "")
      response.code should equal(200)
      isArchived(roomId) should equal(true)
    }
  }
}

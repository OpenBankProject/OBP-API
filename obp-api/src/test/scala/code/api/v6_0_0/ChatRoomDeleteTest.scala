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
import code.api.util.ApiRole.canDeleteBankChatRoom
import code.api.util.ErrorMessages.ChatRoomNotFound
import code.chat.ChatRoomTrait
import code.entitlement.Entitlement
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.jvalue2extractable
import org.scalatest.Tag

/**
 * Delete Bank Chat Room deletes only a room of the bank in the path.
 */
class ChatRoomDeleteTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpointDeleteBank extends Tag("deleteBankChatRoom")

  // a room at bankId, created by user2
  private def createRoom(bankId: String) =
    ChatRoomTrait.chatRoomProvider.vend.createChatRoom(
      bankId, s"room-${java.util.UUID.randomUUID()}", "a room", resourceUser2.userId).openOrThrowException("room")

  Feature(s"Delete Bank Chat Room - DELETE /obp/v6.0.0/banks/BANK_ID/chat-rooms/CHAT_ROOM_ID - $VersionOfApi") {

    Scenario("A room of another bank is refused with 404 and kept", ApiEndpointDeleteBank, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, canDeleteBankChatRoom.toString)
      val room = createRoom(testBankId2.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / room.chatRoomId).DELETE <@ (user1)
      val response = makeDeleteRequest(request)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatRoomNotFound)
      ChatRoomTrait.chatRoomProvider.vend.getChatRoom(room.chatRoomId).isDefined should equal(true)
    }

    Scenario("A system room is refused with 404 and kept", ApiEndpointDeleteBank, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, canDeleteBankChatRoom.toString)
      val room = createRoom("")
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / room.chatRoomId).DELETE <@ (user1)
      val response = makeDeleteRequest(request)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatRoomNotFound)
      ChatRoomTrait.chatRoomProvider.vend.getChatRoom(room.chatRoomId).isDefined should equal(true)
    }

    Scenario("A room of the bank in the path is deleted with 204", ApiEndpointDeleteBank, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, canDeleteBankChatRoom.toString)
      val room = createRoom(testBankId1.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / room.chatRoomId).DELETE <@ (user1)
      val response = makeDeleteRequest(request)
      response.code should equal(204)
      ChatRoomTrait.chatRoomProvider.vend.getChatRoom(room.chatRoomId).isDefined should equal(false)
    }
  }
}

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
import code.api.util.ApiRole.{canSetBankChatRoomIsOpenRoom, canSetSystemChatRoomIsOpenRoom}
import code.api.util.ErrorMessages.ChatRoomNotFound
import code.chat.ChatRoomTrait
import code.entitlement.Entitlement
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.jvalue2extractable
import org.scalatest.Tag

/**
 * Set Bank Chat Room Open Room changes only a room of the bank in the path,
 * and Set System Chat Room Open Room changes only a system room.
 */
class ChatRoomOpenRoomTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpointBank extends Tag("setBankChatRoomOpenRoom")
  object ApiEndpointSystem extends Tag("setSystemChatRoomOpenRoom")

  private val openBody = """{"is_open_room": true}"""

  // a room at bankId, created by user2
  private def createRoom(bankId: String) =
    ChatRoomTrait.chatRoomProvider.vend.createChatRoom(
      bankId, s"room-${java.util.UUID.randomUUID()}", "a room", resourceUser2.userId).openOrThrowException("room")

  private def isOpen(chatRoomId: String) =
    ChatRoomTrait.chatRoomProvider.vend.getChatRoom(chatRoomId).map(_.isOpenRoom).openOr(false)

  Feature(s"Set Bank Chat Room Open Room - PUT /obp/v6.0.0/banks/BANK_ID/chat-rooms/CHAT_ROOM_ID/open-room - $VersionOfApi") {

    Scenario("A room of another bank is refused with 404 and stays closed", ApiEndpointBank, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, canSetBankChatRoomIsOpenRoom.toString)
      val room = createRoom(testBankId2.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / room.chatRoomId / "open-room").PUT <@ (user1)
      val response = makePutRequest(request, openBody)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatRoomNotFound)
      isOpen(room.chatRoomId) should equal(false)
    }

    Scenario("A system room is refused with 404 and stays closed", ApiEndpointBank, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, canSetBankChatRoomIsOpenRoom.toString)
      val room = createRoom("")
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / room.chatRoomId / "open-room").PUT <@ (user1)
      val response = makePutRequest(request, openBody)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatRoomNotFound)
      isOpen(room.chatRoomId) should equal(false)
    }

    Scenario("A room of the bank in the path is opened with 200", ApiEndpointBank, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement(testBankId1.value, resourceUser1.userId, canSetBankChatRoomIsOpenRoom.toString)
      val room = createRoom(testBankId1.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / room.chatRoomId / "open-room").PUT <@ (user1)
      val response = makePutRequest(request, openBody)
      response.code should equal(200)
      isOpen(room.chatRoomId) should equal(true)
    }
  }

  Feature(s"Set System Chat Room Open Room - PUT /obp/v6.0.0/chat-rooms/CHAT_ROOM_ID/open-room - $VersionOfApi") {

    Scenario("A bank's room is refused with 404 and stays closed", ApiEndpointSystem, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canSetSystemChatRoomIsOpenRoom.toString)
      val room = createRoom(testBankId1.value)
      val request = (v6_0_0_Request / "chat-rooms" / room.chatRoomId / "open-room").PUT <@ (user1)
      val response = makePutRequest(request, openBody)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatRoomNotFound)
      isOpen(room.chatRoomId) should equal(false)
    }

    Scenario("A system room is opened with 200", ApiEndpointSystem, VersionOfApi) {
      Entitlement.entitlement.vend.addEntitlement("", resourceUser1.userId, canSetSystemChatRoomIsOpenRoom.toString)
      val room = createRoom("")
      val request = (v6_0_0_Request / "chat-rooms" / room.chatRoomId / "open-room").PUT <@ (user1)
      val response = makePutRequest(request, openBody)
      response.code should equal(200)
      isOpen(room.chatRoomId) should equal(true)
    }
  }
}

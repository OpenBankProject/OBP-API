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
import code.api.util.ErrorMessages.{FilterLimitError, FilterOffersetError}
import code.chat.{ChatRoomTrait, ParticipantTrait}
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag
import org.json4s.jvalue2extractable

/**
 * A page of chat messages holds from 1 to 500 messages, and its offset is never negative.
 */
class ChatMessagesPagingTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpointBankMessages extends Tag("getBankChatMessages")
  object ApiEndpointSystemMessages extends Tag("getSystemChatMessages")

  // a room at bankId in which user1 is a participant
  private def createRoomWithUser1(bankId: String): String = {
    val room = ChatRoomTrait.chatRoomProvider.vend.createChatRoom(
      bankId, s"room-${java.util.UUID.randomUUID()}", "test room", resourceUser2.userId).openOrThrowException("room")
    ParticipantTrait.participantProvider.vend.addParticipant(
      room.chatRoomId, resourceUser1.userId, "", Nil, "").openOrThrowException("participant")
    room.chatRoomId
  }

  Feature(s"Get Bank Chat Messages - GET /obp/v6.0.0/banks/BANK_ID/chat-rooms/CHAT_ROOM_ID/messages - $VersionOfApi") {
    Scenario("A limit within the maximum is accepted", ApiEndpointBankMessages, VersionOfApi) {
      val roomId = createRoomWithUser1(testBankId1.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / roomId / "messages").GET <@ (user1) <<? List(("limit", "500"))
      makeGetRequest(request).code should equal(200)
    }
    Scenario("A limit over the maximum is refused with 400", ApiEndpointBankMessages, VersionOfApi) {
      val roomId = createRoomWithUser1(testBankId1.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / roomId / "messages").GET <@ (user1) <<? List(("limit", "501"))
      val response = makeGetRequest(request)
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should startWith(FilterLimitError)
    }
    Scenario("A limit of zero is refused with 400", ApiEndpointBankMessages, VersionOfApi) {
      val roomId = createRoomWithUser1(testBankId1.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / roomId / "messages").GET <@ (user1) <<? List(("limit", "0"))
      val response = makeGetRequest(request)
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should startWith(FilterLimitError)
    }
    Scenario("A negative offset is refused with 400", ApiEndpointBankMessages, VersionOfApi) {
      val roomId = createRoomWithUser1(testBankId1.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / roomId / "messages").GET <@ (user1) <<? List(("offset", "-1"))
      val response = makeGetRequest(request)
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should equal(FilterOffersetError)
    }
  }

  Feature(s"Get System Chat Messages - GET /obp/v6.0.0/chat-rooms/CHAT_ROOM_ID/messages - $VersionOfApi") {
    Scenario("A limit over the maximum is refused with 400", ApiEndpointSystemMessages, VersionOfApi) {
      val roomId = createRoomWithUser1("")
      val request = (v6_0_0_Request / "chat-rooms" / roomId / "messages").GET <@ (user1) <<? List(("limit", "501"))
      val response = makeGetRequest(request)
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should startWith(FilterLimitError)
    }
    Scenario("A negative offset is refused with 400", ApiEndpointSystemMessages, VersionOfApi) {
      val roomId = createRoomWithUser1("")
      val request = (v6_0_0_Request / "chat-rooms" / roomId / "messages").GET <@ (user1) <<? List(("offset", "-1"))
      val response = makeGetRequest(request)
      response.code should equal(400)
      response.body.extractAs[ErrorMessage].message should equal(FilterOffersetError)
    }
  }
}

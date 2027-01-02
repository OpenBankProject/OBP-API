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
import org.json4s.jvalue2extractable
import code.api.util.APIUtil.OAuth._
import code.api.util.ErrorMessages.{ChatMessageNotFound, ChatRoomNotFound}
import code.chat.{ChatMessageTrait, ChatRoomTrait, ParticipantTrait, ReactionTrait}
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.scalatest.Tag
import org.json4s.jvalue2extractable

/**
 * Thread replies and reactions of a message can only be read through the room the message belongs to.
 */
class ChatThreadAndReactionsTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpointBankThread extends Tag("getBankThreadReplies")
  object ApiEndpointSystemThread extends Tag("getSystemThreadReplies")
  object ApiEndpointBankReactions extends Tag("getBankReactions")
  object ApiEndpointSystemReactions extends Tag("getSystemReactions")
  object ApiEndpointAddBankReaction extends Tag("addBankReaction")
  object ApiEndpointAddSystemReaction extends Tag("addSystemReaction")
  object ApiEndpointBulkReactions extends Tag("getBulkReactions")

  // a room at bankId in which user1 is a participant
  private def createRoomWithUser1(bankId: String): String = {
    val room = ChatRoomTrait.chatRoomProvider.vend.createChatRoom(
      bankId, s"room-${java.util.UUID.randomUUID()}", "test room", resourceUser2.userId).openOrThrowException("room")
    ParticipantTrait.participantProvider.vend.addParticipant(
      room.chatRoomId, resourceUser1.userId, "", Nil, "").openOrThrowException("participant")
    room.chatRoomId
  }

  // a message by user2 in a room user1 is not in
  private def createMessageInOtherRoom(bankId: String): String = {
    val otherRoom = ChatRoomTrait.chatRoomProvider.vend.createChatRoom(
      bankId, s"other-${java.util.UUID.randomUUID()}", "other room", resourceUser2.userId).openOrThrowException("room")
    ChatMessageTrait.chatMessageProvider.vend.createMessage(
      otherRoom.chatRoomId, resourceUser2.userId, "", "secret", "text", Nil, "", "").openOrThrowException("message").chatMessageId
  }

  Feature(s"Get Bank Thread Replies - GET /obp/v6.0.0/banks/BANK_ID/chat-rooms/CHAT_ROOM_ID/messages/CHAT_MESSAGE_ID/thread - $VersionOfApi") {
    Scenario("A message of another room is refused with 404", ApiEndpointBankThread, VersionOfApi) {
      val roomId = createRoomWithUser1(testBankId1.value)
      val messageId = createMessageInOtherRoom(testBankId1.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / roomId / "messages" / messageId / "thread").GET <@ (user1)
      val response = makeGetRequest(request)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatMessageNotFound)
    }
  }

  Feature(s"Get System Thread Replies - GET /obp/v6.0.0/chat-rooms/CHAT_ROOM_ID/messages/CHAT_MESSAGE_ID/thread - $VersionOfApi") {
    Scenario("A message of another room is refused with 404", ApiEndpointSystemThread, VersionOfApi) {
      val roomId = createRoomWithUser1("")
      val messageId = createMessageInOtherRoom("")
      val request = (v6_0_0_Request / "chat-rooms" / roomId / "messages" / messageId / "thread").GET <@ (user1)
      val response = makeGetRequest(request)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatMessageNotFound)
    }
  }

  Feature(s"Get Bank Reactions - GET /obp/v6.0.0/banks/BANK_ID/chat-rooms/CHAT_ROOM_ID/messages/CHAT_MESSAGE_ID/reactions - $VersionOfApi") {
    Scenario("A message of another room is refused with 404", ApiEndpointBankReactions, VersionOfApi) {
      val roomId = createRoomWithUser1(testBankId1.value)
      val messageId = createMessageInOtherRoom(testBankId1.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / roomId / "messages" / messageId / "reactions").GET <@ (user1)
      val response = makeGetRequest(request)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatMessageNotFound)
    }
  }

  Feature(s"Get System Reactions - GET /obp/v6.0.0/chat-rooms/CHAT_ROOM_ID/messages/CHAT_MESSAGE_ID/reactions - $VersionOfApi") {
    Scenario("A message of another room is refused with 404", ApiEndpointSystemReactions, VersionOfApi) {
      val roomId = createRoomWithUser1("")
      val messageId = createMessageInOtherRoom("")
      val request = (v6_0_0_Request / "chat-rooms" / roomId / "messages" / messageId / "reactions").GET <@ (user1)
      val response = makeGetRequest(request)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatMessageNotFound)
    }
  }

  private val reactionBody = """{"emoji":"thumbsup"}"""

  feature(s"Add Bank Reaction - POST /obp/v6.0.0/banks/BANK_ID/chat-rooms/CHAT_ROOM_ID/messages/CHAT_MESSAGE_ID/reactions - $VersionOfApi") {
    scenario("A message of another room is refused with 404 and gets no reaction", ApiEndpointAddBankReaction, VersionOfApi) {
      val roomId = createRoomWithUser1(testBankId1.value)
      val messageId = createMessageInOtherRoom(testBankId1.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / roomId / "messages" / messageId / "reactions").POST <@ (user1)
      val response = makePostRequest(request, reactionBody)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatMessageNotFound)
      ReactionTrait.reactionProvider.vend.getReactions(messageId).openOr(Nil) shouldBe empty
    }
    scenario("A room of another bank is refused with 404", ApiEndpointAddBankReaction, VersionOfApi) {
      val roomId = createRoomWithUser1(testBankId1.value)
      val messageId = ChatMessageTrait.chatMessageProvider.vend.createMessage(
        roomId, resourceUser1.userId, "", "hello", "text", Nil, "", "").openOrThrowException("message").chatMessageId
      val request = (v6_0_0_Request / "banks" / testBankId2.value / "chat-rooms" / roomId / "messages" / messageId / "reactions").POST <@ (user1)
      val response = makePostRequest(request, reactionBody)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatRoomNotFound)
    }
  }

  feature(s"Add System Reaction - POST /obp/v6.0.0/chat-rooms/CHAT_ROOM_ID/messages/CHAT_MESSAGE_ID/reactions - $VersionOfApi") {
    scenario("A message of another room is refused with 404 and gets no reaction", ApiEndpointAddSystemReaction, VersionOfApi) {
      val roomId = createRoomWithUser1("")
      val messageId = createMessageInOtherRoom("")
      val request = (v6_0_0_Request / "chat-rooms" / roomId / "messages" / messageId / "reactions").POST <@ (user1)
      val response = makePostRequest(request, reactionBody)
      response.code should equal(404)
      response.body.extractAs[ErrorMessage].message should equal(ChatMessageNotFound)
      ReactionTrait.reactionProvider.vend.getReactions(messageId).openOr(Nil) shouldBe empty
    }
  }

  feature(s"Get Bulk Reactions - GET /obp/v6.0.0/chat-rooms/CHAT_ROOM_ID/messages/reactions - $VersionOfApi") {
    scenario("Reactions to a message of another room are left out", ApiEndpointBulkReactions, VersionOfApi) {
      val roomId = createRoomWithUser1("")
      val ownMessageId = ChatMessageTrait.chatMessageProvider.vend.createMessage(
        roomId, resourceUser1.userId, "", "hello", "text", Nil, "", "").openOrThrowException("message").chatMessageId
      val otherMessageId = createMessageInOtherRoom("")
      ReactionTrait.reactionProvider.vend.addReaction(ownMessageId, resourceUser1.userId, "thumbsup")
      ReactionTrait.reactionProvider.vend.addReaction(otherMessageId, resourceUser2.userId, "heart")
      val request = (v6_0_0_Request / "chat-rooms" / roomId / "messages" / "reactions").GET <@ (user1) <<? List(
        ("message_ids", s"$ownMessageId,$otherMessageId"))
      val response = makeGetRequest(request)
      response.code should equal(200)
      val returned = response.body.extractAs[BulkReactionsJsonV600].message_reactions
      returned.map(_.chat_message_id) should equal(List(ownMessageId))
      returned.flatMap(_.reactions.flatMap(_.user_ids)) should not contain (resourceUser2.userId)
    }
  }
}

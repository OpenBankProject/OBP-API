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
import code.api.util.ErrorMessages.ChatRoomParticipantNotFound
import code.chat.{ChatPermissions, ChatRoomTrait, ParticipantTrait}
import com.openbankproject.commons.model.ErrorMessage
import com.openbankproject.commons.util.ApiVersion
import org.json4s.jvalue2extractable
import org.json4s.native.Serialization.write
import org.json4s.jvalue2extractable
import org.scalatest.Tag

/**
 * In an open room a user can join, be added and be given permissions.
 */
class ChatParticipantTest extends V600ServerSetup {

  object VersionOfApi extends Tag(ApiVersion.v6_0_0.toString)
  object ApiEndpointJoinBank extends Tag("joinBankChatRoom")
  object ApiEndpointAddSystem extends Tag("addSystemChatRoomParticipant")
  object ApiEndpointUpdateBank extends Tag("updateBankParticipantPermissions")
  object ApiEndpointGetBankParticipants extends Tag("getBankChatRoomParticipants")
  object ApiEndpointGetSystemParticipants extends Tag("getSystemChatRoomParticipants")

  // an open room at bankId in which user2 may manage permissions
  private def createOpenRoom(bankId: String) = {
    val room = ChatRoomTrait.chatRoomProvider.vend.createChatRoom(
      bankId, s"open-${java.util.UUID.randomUUID()}", "open room", resourceUser2.userId).openOrThrowException("room")
    ChatRoomTrait.chatRoomProvider.vend.setIsOpenRoom(room.chatRoomId, true).openOrThrowException("open")
    ParticipantTrait.participantProvider.vend.addParticipant(
      room.chatRoomId, resourceUser2.userId, "", List(ChatPermissions.CAN_MANAGE_PERMISSIONS), "").openOrThrowException("participant")
    room
  }

  Feature(s"Join Bank Chat Room and Update Participant Permissions in an open room - $VersionOfApi") {

    Scenario("A user joins an open room and is then given can_delete_message", ApiEndpointJoinBank, ApiEndpointUpdateBank, VersionOfApi) {
      val room = createOpenRoom(testBankId1.value)
      val joinRequest = (v6_0_0_Request / "banks" / testBankId1.value / "chat-room-participants").POST <@ (user1)
      val joinResponse = makePostRequest(joinRequest, s"""{"joining_key":"${room.joiningKey}"}""")
      joinResponse.code should equal(201)

      val putRequest = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / room.chatRoomId / "participants" / resourceUser1.userId).PUT <@ (user2)
      val putResponse = makePutRequest(putRequest, write(PutParticipantPermissionsJsonV600(List(ChatPermissions.CAN_DELETE_MESSAGE))))
      putResponse.code should equal(200)
      putResponse.body.extractAs[ParticipantJsonV600].permissions should equal(List(ChatPermissions.CAN_DELETE_MESSAGE))
    }

    Scenario("A user who never joined an open room is refused with 404", ApiEndpointUpdateBank, VersionOfApi) {
      val room = createOpenRoom(testBankId1.value)
      val putRequest = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / room.chatRoomId / "participants" / resourceUser3.userId).PUT <@ (user2)
      val putResponse = makePutRequest(putRequest, write(PutParticipantPermissionsJsonV600(List(ChatPermissions.CAN_DELETE_MESSAGE))))
      putResponse.code should equal(404)
      putResponse.body.extractAs[ErrorMessage].message should equal(ChatRoomParticipantNotFound)
    }
  }

  Feature(s"Add System Chat Room Participant - POST /obp/v6.0.0/chat-rooms/CHAT_ROOM_ID/participants - $VersionOfApi") {

    Scenario("A user of an open room is added with 201", ApiEndpointAddSystem, VersionOfApi) {
      val room = createOpenRoom("")
      val request = (v6_0_0_Request / "chat-rooms" / room.chatRoomId / "participants").POST <@ (user2)
      val response = makePostRequest(request, write(PostParticipantJsonV600(Some(resourceUser1.userId), None, None, None)))
      response.code should equal(201)
      ParticipantTrait.participantProvider.vend.getParticipant(room.chatRoomId, resourceUser1.userId).isDefined should equal(true)
    }
  }

  private val webhookUrl = "https://hooks.example.com/secret-token"

  // an open room whose manager, user2, has a webhook URL
  private def createOpenRoomWithWebhook(bankId: String) = {
    val room = ChatRoomTrait.chatRoomProvider.vend.createChatRoom(
      bankId, s"hook-${java.util.UUID.randomUUID()}", "open room", resourceUser2.userId).openOrThrowException("room")
    ChatRoomTrait.chatRoomProvider.vend.setIsOpenRoom(room.chatRoomId, true).openOrThrowException("open")
    ParticipantTrait.participantProvider.vend.addParticipant(
      room.chatRoomId, resourceUser2.userId, "", List(ChatPermissions.CAN_MANAGE_PERMISSIONS), webhookUrl).openOrThrowException("participant")
    room
  }

  private def webhookOfUser2(participants: ParticipantsJsonV600) =
    participants.participants.find(_.user_id == resourceUser2.userId).map(_.webhook_url)

  Feature(s"Get Chat Room Participants hides other participants' webhook URLs - $VersionOfApi") {

    Scenario("Another user of an open room does not see the manager's webhook URL (bank)", ApiEndpointGetBankParticipants, VersionOfApi) {
      val room = createOpenRoomWithWebhook(testBankId1.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / room.chatRoomId / "participants").GET <@ (user3)
      val response = makeGetRequest(request)
      response.code should equal(200)
      webhookOfUser2(response.body.extractAs[ParticipantsJsonV600]) should equal(Some(""))
    }

    Scenario("The manager sees their own webhook URL (bank)", ApiEndpointGetBankParticipants, VersionOfApi) {
      val room = createOpenRoomWithWebhook(testBankId1.value)
      val request = (v6_0_0_Request / "banks" / testBankId1.value / "chat-rooms" / room.chatRoomId / "participants").GET <@ (user2)
      val response = makeGetRequest(request)
      response.code should equal(200)
      webhookOfUser2(response.body.extractAs[ParticipantsJsonV600]) should equal(Some(webhookUrl))
    }

    Scenario("Another user of an open room does not see the manager's webhook URL (system)", ApiEndpointGetSystemParticipants, VersionOfApi) {
      val room = createOpenRoomWithWebhook("")
      val request = (v6_0_0_Request / "chat-rooms" / room.chatRoomId / "participants").GET <@ (user3)
      val response = makeGetRequest(request)
      response.code should equal(200)
      webhookOfUser2(response.body.extractAs[ParticipantsJsonV600]) should equal(Some(""))
    }
  }
}

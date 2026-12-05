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

package code.meetings

import java.util.Date

import code.api.util.ErrorMessages
import code.model.dataAccess.ResourceUser
import code.util.{MappedUUID, UUIDString}
import com.openbankproject.commons.model.{BankId, ContactDetails, Invitee, Meeting, MeetingKeys, MeetingPresent, User}
import net.liftweb.common.Box
import net.liftweb.mapper._
import net.liftweb.util.Helpers.tryo

import scala.collection.immutable.List

object MappedMeetingProvider extends MeetingProvider {


  // The user takes part in the meeting as its customer or staff user, else it is none of their business
  private def isParticipant(meeting: MappedMeeting, user: User): Boolean =
    meeting.mCustomerUserId.get == user.userPrimaryKey.value || meeting.mStaffUserId.get == user.userPrimaryKey.value

  override def getMeeting(bankId : BankId, user: User, meetingId : String): Box[Meeting] = {
    // Return a Box so we can handle errors later.
    MappedMeeting.find(
      By(MappedMeeting.mBankId, bankId.toString),
      By(MappedMeeting.mMeetingId, meetingId)
      , OrderBy(MappedMeeting.mWhen, Descending))
      // Only a meeting the user takes part in is found, so nobody reads other people's contact details or meeting keys
      .filter(isParticipant(_, user))
  }


  override def getMeetings(bankId : BankId, user: User): Box[List[Meeting]] = {
    // Return a Box so we can handle errors later.
   tryo{MappedMeeting.findAll(By(
     MappedMeeting.mBankId, bankId.toString),
     OrderBy(MappedMeeting.mWhen, Descending))
     // Only the meetings the user takes part in, so nobody lists other people's contact details or meeting keys
     .filter(isParticipant(_, user))}
  }



  override def createMeeting(
    bankId: BankId,
    staffUser: User,
    customerUser: User,
    providerId: String,
    purposeId: String,
    when: Date,
    sessionId: String,
    customerToken: String,
    staffToken: String,
    creator: ContactDetails,
    invitees: List[Invitee],
  ): Box[Meeting] =
  {
   for{
     createdMeeting <- tryo {MappedMeeting.create
       .mBankId(bankId.value.toString)
      //.mStaffUserId(staffUser.apiId.value)
      .mCustomerUserId(customerUser.userPrimaryKey.value)
      .mProviderId(providerId)
      .mPurposeId(purposeId)
      .mWhen(when)
      .mSessionId(sessionId)
      .mCustomerToken(customerToken)
      .mStaffToken(staffToken)
      .mCreatorName(creator.name) 
      .mCreatorPhone(creator.phone)
      .mCreatorEmail(creator.email)
      .saveMe()} ?~! ErrorMessages.CreateMeetingException
     
     _ <- tryo {for(invitee <- invitees) {
      val meetingInvitee = MappedMeetingInvitee.create
        .mMappedMeeting(createdMeeting)
        .mName(invitee.contactDetails.name)
        .mPhone(invitee.contactDetails.phone) 
        .mEmail(invitee.contactDetails.email) 
        .mStatus(invitee.status)
        .saveMe()
      createdMeeting.mInvitees += meetingInvitee
      createdMeeting.save
    }} ?~! ErrorMessages.CreateMeetingInviteeException
   } yield {
     createdMeeting
   }
  }

}





class MappedMeeting extends Meeting with LongKeyedMapper[MappedMeeting] with IdPK with CreatedUpdated with OneToMany[Long, MappedMeeting]{

  def getSingleton: MappedMeeting.type = MappedMeeting

  // Name the objects m* so that we can give the overriden methods nice names.
  // Assume we'll have to override all fields so name them all m*

  object mMeetingId extends MappedUUID(this)

  // With
  object mBankId extends UUIDString(this)
  object mCustomerUserId extends MappedLongForeignKey(this, ResourceUser)
  object mStaffUserId extends MappedLongForeignKey(this, ResourceUser)

  // What
  object mProviderId extends MappedString(this, 64)
  object mPurposeId extends MappedString(this, 64)

  // Keys to the "meeting room"
  object mSessionId extends MappedString(this, 255)
  object mCustomerToken extends MappedString(this, 255)
  object mStaffToken extends MappedString(this, 255)

  object mWhen extends MappedDateTime(this)
  //Creator
  object mCreatorName extends MappedString(this, 255)
  object mCreatorPhone extends MappedString(this, 32)
  object mCreatorEmail extends MappedEmail(this, 100)

  //Invitees
  object mInvitees extends MappedOneToMany(MappedMeetingInvitee, MappedMeetingInvitee.mMappedMeeting, OrderBy(MappedMeetingInvitee.id, Ascending))
  
  override def meetingId: String = mMeetingId.get.toString

  override def when: Date = mWhen.get

  override def providerId : String = mProviderId.get
  override def purposeId : String = mPurposeId.get
  override def bankId : String = mBankId.get.toString

  override def keys = MeetingKeys(mSessionId.get, mCustomerToken.get, mStaffToken.get)
  override def present = MeetingPresent(staffUserId = mStaffUserId.foreign.map(_.userId).getOrElse(""),
                                        customerUserId = mCustomerUserId.foreign.map(_.userId).getOrElse(""))

  override def creator = ContactDetails(mCreatorName.get,mCreatorPhone.get,mCreatorEmail.get)
  override def invitees = mInvitees.map(invitee => Invitee(ContactDetails(invitee.mName.get, invitee.mPhone.get, invitee.mEmail.get),invitee.mStatus.get)).toList
  
}

object MappedMeeting extends MappedMeeting with LongKeyedMetaMapper[MappedMeeting] {
  //one Meeting info per bank for each api user
  override def dbIndexes = UniqueIndex(mMeetingId) :: super.dbIndexes
}

class MappedMeetingInvitee extends LongKeyedMapper[MappedMeetingInvitee] with IdPK {
  def getSingleton: MappedMeetingInvitee.type = MappedMeetingInvitee

  object mMappedMeeting extends MappedLongForeignKey(this, MappedMeeting)
  object mName extends MappedString(this, 255)
  object mPhone extends MappedString(this, 255)
  object mEmail extends MappedEmail(this, 100)
  object mStatus extends MappedString(this, 255)
}
object MappedMeetingInvitee extends MappedMeetingInvitee with LongKeyedMetaMapper[MappedMeetingInvitee]{}
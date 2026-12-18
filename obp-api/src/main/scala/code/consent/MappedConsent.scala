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

package code.consent

import java.util.Date
import code.api.util.{APIUtil, Consent, ConsentJWT, ErrorMessages, JwtUtil, OBPBankId, OBPConsentId, OBPConsumerId, OBPLimit, OBPOffset, OBPQueryParam, OBPSortBy, OBPStatus, OBPUserId, ProviderProviderId, SecureRandomUtil}
import code.consent.ConsentStatus.ConsentStatus
import code.model.Consumer
import code.model.dataAccess.ResourceUser
import code.util.MappedUUID
import com.openbankproject.commons.model.User
import com.openbankproject.commons.util.ApiStandards
import net.liftweb.common.{Box, Empty, Failure, Full}
import net.liftweb.mapper._
import net.liftweb.util.Helpers.{now, tryo}
import org.mindrot.jbcrypt.BCrypt

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import scala.collection.immutable.List

object MappedConsentProvider extends ConsentProvider with code.util.Helper.MdcLoggable {
  override def getConsentByConsentId(consentId: String): Box[MappedConsent] = {
    MappedConsent.find(
      By(MappedConsent.mConsentId, consentId)
    )
  }
  
  override def getConsentByConsentReferenceId(consentReferenceId: String): Box[MappedConsent] = {
    MappedConsent.find(
      By(MappedConsent.mConsentReferenceId, consentReferenceId)
    )
  }

  override def getConsentByConsentRequestId(consentRequestId: String): Box[MappedConsent] ={
    MappedConsent.find(
      By(MappedConsent.mConsentRequestId, consentRequestId)
      )
  }
  
  override def updateConsentStatus(consentId: String, status: ConsentStatus): Box[MappedConsent] = {
    MappedConsent.find(By(MappedConsent.mConsentId, consentId)) match {
      case Full(consent) =>
        Consent.expireAllPreviousValidBerlinGroupConsents(consent, status)
        val updated = tryo(consent
          .mStatus(status.toString)
          .mLastActionDate(now) //maybe not right, but for the create we use the `now`, we need to update it later.
          .saveMe()
        )
        if (updated.isDefined && Consent.consentChallengeEndingStatuses.contains(status))
          Consent.removeConsentChallenges(consentId)
        updated
      case Empty =>
        Empty ?~! ErrorMessages.ConsentNotFound
      case Failure(msg, _, _) =>
        Failure(msg)
      case _ =>
        Failure(ErrorMessages.UnknownError)
    }
  }
  override def updateConsentUser(consentId: String, user: User): Box[MappedConsent] = {
    MappedConsent.find(By(MappedConsent.mConsentId, consentId)) match {
      case Full(consent) =>
        tryo(consent
          .mUserId(user.userId)
          .mLastActionDate(now) //maybe not right, but for the create we use the `now`, we need to update it later.
          .saveMe()
        )
      case Empty =>
        Empty ?~! ErrorMessages.ConsentNotFound
      case Failure(msg, _, _) =>
        Failure(msg)
      case _ =>
        Failure(ErrorMessages.UnknownError)
    }
  }
  override def getConsentsByUser(userId: String): List[MappedConsent] = {
    MappedConsent.findAll(By(MappedConsent.mUserId, userId))
  }



  private def getPagedConsents(queryParams: List[OBPQueryParam]): (List[MappedConsent], Long) = {
    // Extract pagination params
    val limit = queryParams.collectFirst { case OBPLimit(value) => MaxRows[MappedConsent](value) }
    val offset = queryParams.collectFirst { case OBPOffset(value) => StartAt[MappedConsent](value) }

    // Extract sort params — push sorting to DB
    val orderBy: Option[OrderBy[MappedConsent, _]] = queryParams.collectFirst { case OBPSortBy(value) => value }
      .flatMap { sortSpec =>
        val parts = sortSpec.split(":").map(_.trim.toLowerCase)
        val fieldName = parts(0)
        val direction = if (parts.lift(1).contains("desc")) Descending else Ascending
        fieldName match {
          case "created_date" => Some(OrderBy(MappedConsent.createdAt, direction))
          case "status"       => Some(OrderBy(MappedConsent.mStatus, direction))
          case "consumer_id"  => Some(OrderBy(MappedConsent.mConsumerId, direction))
          case _              => None
        }
      }

    // Extract filters
    val consumerId = queryParams.collectFirst { case OBPConsumerId(value) => By(MappedConsent.mConsumerId, value) }
    val consentId = queryParams.collectFirst { case OBPConsentId(value) => By(MappedConsent.mConsentId, value) }
    val providerProviderId: Option[Cmp[MappedConsent, String]] = queryParams.collectFirst {
      case ProviderProviderId(value) =>
        val (provider, providerId) = value.split("\\|") match {
          case Array(a, b) => (a, b)
          case _ => ("", "")
        }
        ResourceUser.findAll(By(ResourceUser.provider_, provider), By(ResourceUser.providerId, providerId)) match {
          case x :: Nil => Some(By(MappedConsent.mUserId, x.userId))
          case _ => None
        }
    }.flatten
    val userId = queryParams.collectFirst { case OBPUserId(value) => By(MappedConsent.mUserId, value) }

    val status = queryParams.collectFirst {
      case OBPStatus(value) =>
        val statuses = value.split(",").toList.map(_.trim)
        val distinctLowerAndUpperCaseStatuses =
          statuses.distinct.flatMap(s => List(s.toLowerCase, s.toUpperCase)).distinct
        ByList(MappedConsent.mStatus, distinctLowerAndUpperCaseStatuses)
    }

    // Build query params for DB — filters + pagination + sorting
    val filters: Seq[QueryParam[MappedConsent]] = Seq(
      status.toSeq,
      userId.orElse(providerProviderId).toSeq,
      consentId.toSeq,
      consumerId.toSeq,
      limit.toSeq,
      offset.toSeq,
      orderBy.toSeq
    ).flatten

    // Total count for pagination (filters only, no limit/offset/orderBy)
    val countFilters: Seq[QueryParam[MappedConsent]] = Seq(
      status.toSeq,
      userId.orElse(providerProviderId).toSeq,
      consentId.toSeq,
      consumerId.toSeq
    ).flatten
    val totalCount = MappedConsent.count(countFilters: _*)

    val pageData = MappedConsent.findAll(filters: _*)

    (pageData, totalCount)
  }


  private def sortConsents(consents: List[MappedConsent], sortByParam: String): List[MappedConsent] = {
    // Parse sort_by param like "created_date:desc,status:asc,consumer_id:asc"
    val sortFields: List[(String, String)] = sortByParam
      .split(",")
      .toList
      .map(_.trim)
      .filter(_.nonEmpty)
      .map { fieldSpec =>
        val parts = fieldSpec.split(":").map(_.trim.toLowerCase)
        val fieldName = parts(0)
        val sortOrder = parts.lift(1).getOrElse("asc") // default to asc
        (fieldName, sortOrder)
      }

    // Apply sorting in reverse order, so first field becomes the last sort (because sortBy is stable)
    sortFields.reverse.foldLeft(consents) { case (acc, (fieldName, sortOrder)) =>
      val ascending = sortOrder != "desc"

      fieldName match {
        case "created_date" =>
          if (ascending)
            acc.sortBy(_.createdAt.get)
          else
            acc.sortBy(_.createdAt.get)(Ordering[java.util.Date].reverse)

        case "status" =>
          if (ascending)
            acc.sortBy(_.status)(Ordering[String])
          else
            acc.sortBy(_.status)(Ordering[String].reverse)

        case "consumer_id" =>
          if (ascending)
            acc.sortBy(_.consumerId)(Ordering[String])
          else
            acc.sortBy(_.consumerId)(Ordering[String].reverse)

        case _ =>
          // Unknown field → ignore
          acc
      }
    }
  }


  override def getConsents(queryParams: List[OBPQueryParam]): (List[MappedConsent], Long) = {
    val (consents, totalCount) = getPagedConsents(queryParams)
    val bankId: Option[String] = queryParams.collectFirst { case OBPBankId(value) => value }
    if(bankId.isDefined) {
      (Consent.filterStrictlyByBank(consents, bankId.get), totalCount)
    } else {
      (consents, totalCount)
    }
  }




  override def createObpConsent(user: User, challengeAnswer: String, consentRequestId:Option[String], consumer: Option[Consumer]): Box[MappedConsent] = {
    tryo {
      val salt = BCrypt.gensalt()
      val challengeAnswerHashed = BCrypt.hashpw(challengeAnswer, salt).substring(0, 44)
      MappedConsent
        .create
        .mUserId(user.userId)
        .mConsumerId(consumer.map(_.consumerId.get).getOrElse(null))
        .mConsentRequestId(consentRequestId.getOrElse(null))
        .mChallenge(challengeAnswerHashed)
        .mSalt(salt)
        .mStatus(ConsentStatus.INITIATED.toString)
        .mRecurringIndicator(true)
        .mFrequencyPerDay(100)
        .mUsesSoFarTodayCounter(0)
        .mUsesSoFarTodayCounterUpdatedAt(new Date())
        .mLastActionDate(now) //maybe not right, but for the create we use the `now`, we need to update it later.
        .mApiStandard(ApiStandards.obp.toString)
        .saveMe()
    }
  }
  override def createBerlinGroupConsent(
    user: Option[User],
    consumer: Option[Consumer],
    recurringIndicator: Boolean,
    validUntil: Date,
    frequencyPerDay: Int,
    combinedServiceIndicator: Boolean,
    apiStandard: Option[String],
    apiVersion: Option[String]): Box[MappedConsent] ={
    tryo {
      MappedConsent
        .create
        .mUserId(user.map(_.userId).getOrElse(null))
        .mConsumerId(consumer.map(_.consumerId.get).getOrElse(null))
        .mStatus(ConsentStatus.received.toString)
        .mRecurringIndicator(recurringIndicator)
        .mValidUntil(validUntil)
        .mFrequencyPerDay(frequencyPerDay)
        .mUsesSoFarTodayCounter(0)
        .mUsesSoFarTodayCounterUpdatedAt(new Date())
        .mCombinedServiceIndicator(combinedServiceIndicator)
        .mLastActionDate(now) //maybe not right, but for the create we use the `now`, we need to update it later.
        .mApiVersion(apiVersion.getOrElse(null))
        .mApiStandard(apiStandard.getOrElse(null))
        .saveMe()
    }}
  override def updateBerlinGroupConsent(consentId: String,
                                        usesSoFarTodayCounter: Int) ={
    MappedConsent.find(By(MappedConsent.mConsentId, consentId)) match {
      case Full(consent) =>
        tryo(consent
          .mUsesSoFarTodayCounter(usesSoFarTodayCounter)
          .mUsesSoFarTodayCounterUpdatedAt(now)
          .saveMe()
        )
      case Empty =>
        Empty ?~! ErrorMessages.ConsentNotFound
      case Failure(msg, _, _) =>
        Failure(msg)
      case _ =>
        Failure(ErrorMessages.UnknownError)
    }
  }

  override def compareAndSetBerlinGroupUsesSoFarToday(consentId: String, expected: Int, newValue: Int,
                                                      startsNewDay: Boolean = false): Box[Boolean] =
    tryo(DoobieConsentQueries.compareAndSetUsesSoFarToday(consentId, expected, newValue, startsNewDay))

  override def saveUKConsent(
    user: Option[User],
    bankId: Option[String],//for UK Open Banking endpoints, there is no BankId there.
    accountIds: Option[List[String]],//for UK Open Banking endpoints, there is no accountIds there.
    consumerId: Option[String],
    permissions: List[String],
    expirationDateTime: Option[Date],
    transactionFromDateTime: Option[Date],
    transactionToDateTime: Option[Date],
    apiStandard: Option[String],
    apiVersion: Option[String]
  ): net.liftweb.common.Box[code.consent.MappedConsent] ={
    tryo {
      val consent = MappedConsent
        .create
        .mUserId(user.map(_.userId).getOrElse(null))
        .mConsumerId(consumerId.getOrElse(null))
        .mStatus(ConsentStatus.AWAITINGAUTHORISATION.toString)
        .mExpirationDateTime(expirationDateTime.orNull)
        .mTransactionFromDateTime(transactionFromDateTime.orNull)
        .mTransactionToDateTime(transactionToDateTime.orNull)
        .mStatusUpdateDateTime(now)
        .mApiVersion(apiVersion.getOrElse(null))
        .mApiStandard(apiStandard.getOrElse(null))
        .saveMe()
      val jwt = Consent.createUKConsentJWT(
        user: Option[User],
        bankId: Option[String],
        accountIds: Option[List[String]],
        permissions: List[String],
        expirationDateTime: Option[Date],
        transactionFromDateTime: Option[Date],
        transactionToDateTime: Option[Date],
        secret = consent.secret,
        consentId = consent.consentId,
        consumerId: Option[String]
      )
      setJsonWebToken(consent.consentId, jwt).head
    }
  }
  override def setJsonWebToken(consentId: String, jwt: String): Box[MappedConsent] = {
    MappedConsent.find(By(MappedConsent.mConsentId, consentId)) match {
      case Full(consent) =>
        val payload = JwtUtil.getSignedPayloadAsJson(jwt).openOr(null)
        // Parse JWT payload to denormalise exp and consent items
        val consentJWTParsed: Option[ConsentJWT] = if (payload != null) {
          try {
            import org.json4s._
            import com.openbankproject.commons.util.JsonAliases._
            implicit val formats: DefaultFormats.type = DefaultFormats
            Some(parse(payload).extract[ConsentJWT])
          } catch {
            case e: Exception =>
              logger.error(s"setJsonWebToken says: Failed to parse JWT payload for consent with consent reference id ${consent.consentReferenceId}: ${e.getMessage}")
              None
          }
        } else None

        // Set jwt_expires_at from the JWT exp claim
        consentJWTParsed.foreach { jwt =>
          consent.mJwtExpiresAt(new Date(jwt.exp * 1000L))
        }

        val result = tryo(consent
          .mJsonWebToken(jwt)
          .mJsonWebTokenPayload(payload)
          .saveMe())

        // Denormalise bank_id, account_id, view_id and role_name from the JWT into consent_item
        // so that bank-scoped queries can use an indexed SQL join instead of extracting every JWT.
        // A failure here has to reach the caller. It can cost the whole transaction (SQL Server and
        // Postgres give it up), and then the consent saved above is gone as well.
        result.flatMap { savedConsent =>
          try {
            consentJWTParsed.foreach { consentJWT =>
              DoobieConsentQueries.insertConsentItems(savedConsent.mConsentReferenceId.get, consentJWT)
            }
            Full(savedConsent)
          } catch {
            case e: Exception =>
              logger.error(s"setJsonWebToken says: Failed to populate consent_item for consent with consent reference id ${savedConsent.consentReferenceId}: ${e.getMessage}")
              Failure(ErrorMessages.ConsentAccessNotStored)
          }
        }
      case Empty =>
        Empty ?~! ErrorMessages.ConsentNotFound
      case Failure(msg, _, _) =>
        Failure(msg)
      case _ =>
        Failure(ErrorMessages.UnknownError)
    }
  }
  override def setValidUntil(consentId: String, validUntil: Date): Box[MappedConsent] = {
    MappedConsent.find(By(MappedConsent.mConsentId, consentId)) match {
      case Full(consent) =>
        tryo(consent
          .mValidUntil(validUntil)
          .saveMe())
      case Empty =>
        Empty ?~! ErrorMessages.ConsentNotFound
      case Failure(msg, _, _) =>
        Failure(msg)
      case _ =>
        Failure(ErrorMessages.UnknownError)
    }
  }
  override def revoke(consentId: String): Box[MappedConsent] = {
    MappedConsent.find(By(MappedConsent.mConsentId, consentId)) match {
      case Full(consent) if consent.status == ConsentStatus.REVOKED.toString =>
        Failure(ErrorMessages.ConsentAlreadyRevoked)
      case Full(consent) =>
        // Atomic guarded revoke: UPDATE ... WHERE mstatus <> 'REVOKED'. A concurrent request that
        // already revoked makes this a 0-row no-op, so we never resurrect or double-revoke.
        val rows = code.bankconnectors.DoobieConsentStatusQueries
          .conditionalRevoke(consent.id.get, ConsentStatus.REVOKED.toString)
        if (rows == 1) {
          // Every revoke endpoint funnels through here, so this is the one place that has to give
          // the granted access back. The status flip alone leaves the AccountAccess rows live in
          // the table for anything that reads them without asking the consent first.
          //
          // Guarded because conditionalRevoke above has already committed, so a throw here cannot
          // undo the revoke -- it can only hide that it happened. The caller got a 500 and the
          // retry got ConsentAlreadyRevoked, which leaves an AISP unable to complete the DELETE the
          // standards require of it and with no correct next step. It does not take much to get
          // there: revokeConsentAccountAccess extracts the stored JWT through Box.map, which does
          // not catch, so a payload that no longer matches ConsentJWT arrives as a MappingException.
          //
          // Logged at error, not swallowed. The consent IS revoked and the API is right to say so,
          // but rows that should have been dropped are still live, and that is the one thing about
          // a revoked consent nobody comes back for. Same shape as the sibling below.
          tryo(code.api.util.Consent.revokeConsentAccountAccess(consent)) match {
            case Failure(msg, ex, _) =>
              logger.error(
                s"revoke: consent $consentId is revoked, but its account access could not be given " +
                s"back and those rows are still live: $msg" +
                ex.map(e => s" (${e.getClass.getSimpleName}: ${e.getMessage})").getOrElse(""))
            case _ =>
          }
          Consent.removeConsentChallenges(consentId)
          MappedConsent.find(By(MappedConsent.mConsentId, consentId))
        }
        else Failure(ErrorMessages.ConsentAlreadyRevoked)
      case Empty =>
        Empty ?~! ErrorMessages.ConsentNotFound
      case Failure(msg, _, _) =>
        Failure(msg)
      case _ =>
        Failure(ErrorMessages.UnknownError)
    }
  }
  override def revokeBerlinGroupConsent(consentId: String): Box[MappedConsent] = {
    MappedConsent.find(By(MappedConsent.mConsentId, consentId)) match {
      case Full(consent) if consent.status == ConsentStatus.terminatedByTpp.toString =>
        Failure(ErrorMessages.ConsentAlreadyRevoked)
      case Full(consent) =>
        tryo {
          val terminated = consent
            .mStatus(ConsentStatus.terminatedByTpp.toString)
            .mLastActionDate(now)
            .saveMe()
          code.api.util.Consent.revokeConsentAccountAccess(terminated)
          terminated
        }
      case Empty =>
        Empty ?~! ErrorMessages.ConsentNotFound
      case Failure(msg, _, _) =>
        Failure(msg)
      case _ =>
        Failure(ErrorMessages.UnknownError)
    }
  }
  override def checkAnswer(consentId: String, challengeAnswer: String): Box[MappedConsent] = {
    def isAnswerCorrect(expectedAnswerHashed: String, answer: String, salt: String) = {
      val challengeAnswerHashed = BCrypt.hashpw(answer, salt).substring(0, 44)
      val scaEnabled = APIUtil.getPropsAsBoolValue("consents.sca.enabled", true)
      if(scaEnabled) {
        expectedAnswerHashed == challengeAnswerHashed
      } else {
        true
      }
    }
    MappedConsent.find(By(MappedConsent.mConsentId, consentId)) match {
      case Full(consent) =>
        consent.status match {
          case value if value == ConsentStatus.INITIATED.toString =>
            val status =
              if (isAnswerCorrect(consent.challenge, challengeAnswer, consent.mSalt.get)) ConsentStatus.ACCEPTED.toString
              else ConsentStatus.REJECTED.toString
            // Atomic guarded transition: only one concurrent answer may move INITIATED -> status.
            // The loser (0 rows) gets a Failure rather than a second "success" that would let two
            // callers proceed past the SCA gate on one consent.
            val rows = code.bankconnectors.DoobieConsentStatusQueries
              .conditionalStatusTransition(consent.id.get, ConsentStatus.INITIATED.toString, status)
            if (rows == 1) MappedConsent.find(By(MappedConsent.mConsentId, consentId))
            else Failure(ErrorMessages.ConsentUpdateStatusError)
          case _ =>
            // Already left INITIATED (e.g. a concurrent answer committed before our read).
            // A late second answer must fail like the atomic-transition loser above —
            // returning Full here would let two callers pass the SCA gate on one consent.
            Failure(ErrorMessages.ConsentUpdateStatusError)
        }
      case Empty =>
        Empty ?~! ErrorMessages.ConsentNotFound
      case Failure(msg, _, _) =>
        Failure(msg)
      case _ =>
        Failure(ErrorMessages.UnknownError)
    }
    
  }
}

class MappedConsent extends ConsentTrait with LongKeyedMapper[MappedConsent] with IdPK with CreatedUpdated {

  def getSingleton: MappedConsent.type = MappedConsent

  //the following are the obp consent.
  object mConsentId extends MappedUUID(this)
  object mUserId extends MappedString(this, 36)
  object mSecret extends MappedUUID(this)
  object mStatus extends MappedString(this, 40)
  object mChallenge extends MappedString(this, 50)  {
    override def defaultValue = SecureRandomUtil.csprng.nextInt(99999999).toString()
  }
  object mSalt extends MappedString(this, 50)  {
    override def defaultValue = BCrypt.gensalt()
  }
  object mJsonWebToken extends MappedText(this)
  object mConsumerId extends MappedString(this, 250) {
    override def defaultValue: Null = null
  }
  object mConsentRequestId extends MappedUUID(this) {
    override def defaultValue: Null = null
  }
  
  object mApiStandard extends MappedString(this, 50)
  object mApiVersion extends MappedString(this, 50)

  //The following are added for BerlinGroup.
  object mRecurringIndicator extends MappedBoolean(this)
  object mValidUntil extends MappedDate(this)
  object mFrequencyPerDay extends MappedInt(this)
  object mUsesSoFarTodayCounter extends MappedInt(this)
  object mUsesSoFarTodayCounterUpdatedAt extends MappedDateTime(this)
  object mCombinedServiceIndicator extends MappedBoolean(this)
  object mLastActionDate extends MappedDate(this)

  //The following are added for UK OpenBanking.
  object mExpirationDateTime extends MappedDateTime(this)
  object mTransactionFromDateTime extends MappedDateTime(this)
  object mTransactionToDateTime extends MappedDateTime(this)
  object mStatusUpdateDateTime extends MappedDateTime(this)
  object mNote extends MappedText(this)
  object mJsonWebTokenPayload extends MappedText(this)
  // Denormalised from the JWT exp claim so we can query expiry without parsing the JWT.
  object mJwtExpiresAt extends MappedDateTime(this) {
    override def dbColumnName = "jwt_expires_at"
  }
  // Stable external identifier for the consent — referenced by consent_item.consent_reference_id
  // and surfaced in v5.1.0 JSON. Replaces the historical derivation from the row PK.
  object mConsentReferenceId extends MappedUUID(this) {
    override def dbColumnName = "consent_reference_id"
  }

  override def consentId: String = mConsentId.get
  override def userId: String = mUserId.get
  override def secret: String = mSecret.get
  override def status: String = mStatus.get
  // The hashed challenge using the OpenBSD bcrypt scheme
  // The salt to hash with (generated using BCrypt.gensalt)
  override def challenge: String = mChallenge.get
  override def jsonWebToken: String = mJsonWebToken.get
  override def consumerId: String = mConsumerId.get
  override def consentRequestId: String = mConsentRequestId.get
  
  override def apiStandard: String = mApiStandard.get
  override def apiVersion: String = mApiVersion.get

  override def recurringIndicator: Boolean = mRecurringIndicator.get
  override def validUntil = mValidUntil.get
  override def frequencyPerDay = mFrequencyPerDay.get
  override def usesSoFarTodayCounter = mUsesSoFarTodayCounter.get
  override def usesSoFarTodayCounterUpdatedAt = mUsesSoFarTodayCounterUpdatedAt.get
  override def combinedServiceIndicator = mCombinedServiceIndicator.get
  override def lastActionDate = mLastActionDate.get

  override def expirationDateTime = mExpirationDateTime.get
  override def transactionFromDateTime= mTransactionFromDateTime.get    
  override def transactionToDateTime= mTransactionToDateTime.get    
  override def creationDateTime= createdAt.get    
  override def statusUpdateDateTime= mStatusUpdateDateTime.get    
  override def consentReferenceId = mConsentReferenceId.get
  override def note = mNote.get

}

object MappedConsent extends MappedConsent with LongKeyedMetaMapper[MappedConsent] {
  override def dbIndexes = UniqueIndex(mConsentId) :: UniqueIndex(mConsentReferenceId) :: Index(mUserId) :: Index(mUserId, createdAt) :: super.dbIndexes
}

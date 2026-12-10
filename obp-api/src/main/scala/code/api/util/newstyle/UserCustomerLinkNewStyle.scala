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

package code.api.util.newstyle

import code.api.util.APIUtil.{OBPReturnType, fullBoxOrException, unboxFullOrFail}
import code.api.util.ErrorMessages.UserCustomerLinkNotFound
import code.api.util.CallContext
import code.usercustomerlinks.{UserCustomerLink}
import com.openbankproject.commons.ExecutionContext.Implicits.global
import net.liftweb.common.Box

import scala.concurrent.Future

object UserCustomerLinkNewStyle {

  def getUserCustomerLinksByUserId(userId: String,
                             callContext: Option[CallContext]
                            ): OBPReturnType[List[UserCustomerLink]] = {
    Future(UserCustomerLink.userCustomerLink.vend.getUserCustomerLinksByUserId(userId: String), callContext)
  }
  def getUserCustomerLinks(customerId: String,
                           callContext: Option[CallContext]
                            ): OBPReturnType[List[UserCustomerLink]] = {
    Future(UserCustomerLink.userCustomerLink.vend.getUserCustomerLinksByCustomerId(customerId: String), callContext)
  }
  def getUserCustomerLinkByUserCustomerLinkId(userCustomerLinkId: String,
                                              callContext: Option[CallContext]
                                             ): OBPReturnType[UserCustomerLink] = {
    Future(UserCustomerLink.userCustomerLink.vend.getUserCustomerLinkByUserCustomerLinkId(userCustomerLinkId)) map {
      unboxFullOrFail(_, callContext, s"$UserCustomerLinkNotFound Current UserCustomerLinkId($userCustomerLinkId)", 404)
    } map {
      i => (i, callContext)
    }
  }

  def deleteUserCustomerLink(UserCustomerLinkId: String,
                             callContext: Option[CallContext]
                            ): OBPReturnType[Box[Boolean]] = {
    UserCustomerLink.userCustomerLink.vend.deleteUserCustomerLink(UserCustomerLinkId: String) map {
      fullBoxOrException(_)
    } map {
      i => (i, callContext)
    }
  }

}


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
package code.setup

import code.api.Constant.{CUSTOM_PUBLIC_VIEW_ID, SYSTEM_OWNER_VIEW_ID}
import code.model.dataAccess.MappedBankAccount
import code.views.Views
import code.views.system.{AccountAccess, ViewDefinition, ViewPermission}
import com.openbankproject.commons.model.{AccountId, View}

/** The batched test setup must leave the database as the code it stands in for does. */
class TestDatabaseTest extends ServerSetupWithTestData {

  /** Everything a view says about itself, apart from its keys, its account and its timestamps. */
  private def contentOf(view: View): (List[Any], List[(String, Option[String])]) = {
    val stored = ViewDefinition.findCustomView(view.bankId.value, view.accountId.value, view.viewId.value)
      .openOrThrowException("the view must be stored")
    val ownFields = Set[Any](stored.id_, stored.account_id, stored.composite_unique_key, stored.createdAt, stored.updatedAt)
    val fields = stored.allFields.filterNot(field => ownFields.contains(field)).map(field => field.name -> field.get)
    val permissions = ViewPermission.findCustomViewPermissions(view.bankId, view.accountId, view.viewId)
      .map(row => (row.permission.get, Option(row.extraData.get)))
    (fields.toList, permissions.sortBy(_._1))
  }

  Feature("the batched test setup") {

    Scenario("creates the public view that the API creates") {
      val fromTheApi = Views.views.vend
        .getOrCreateCustomPublicView(testBankId1, AccountId("account-without-views"), CUSTOM_PUBLIC_VIEW_ID)
        .openOrThrowException("the API must create the public view")
      val fromTheSetup = createPublicView(testBankId1, testAccountId1)

      contentOf(fromTheApi)._2 should not be empty
      contentOf(fromTheSetup) should equal(contentOf(fromTheApi))
    }

    Scenario("gives a custom view each of its permissions once") {
      val view = createCustomRandomView(testBankId1, testAccountId1)
      ViewPermission.findCustomViewPermissions(view.bankId, view.accountId, view.viewId).map(_.permission.get).sorted should
        equal(SYSTEM_CUSTOM_VIEW_PERMISSION_TEST.distinct.sorted)
    }

    Scenario("grants the access that the API grants, and only once") {
      def grantsOn(accountId: AccountId) = AccountAccess.findAllByBankIdAccountId(testBankId1, accountId)
        .map(row => row.allFields
          .filterNot(field => Set[Any](row.id, row.account_id, row.createdAt, row.updatedAt).contains(field))
          .map(field => field.name -> field.get).toList)
      val ownerView = getOrCreateSystemView(SYSTEM_OWNER_VIEW_ID)
      val fromTheApi = AccountId("granted-by-the-api")
      val fromTheSetup = AccountId("granted-by-the-setup")

      Views.views.vend.grantAccessToSystemView(testBankId1, fromTheApi, ownerView, resourceUser1)
      TestDatabase.grantAccess(resourceUser1, Seq((testBankId1, fromTheSetup, ownerView.viewId)))
      TestDatabase.grantAccess(resourceUser1, Seq((testBankId1, fromTheSetup, ownerView.viewId)))

      grantsOn(fromTheApi) should have size 1
      grantsOn(fromTheSetup) should equal(grantsOn(fromTheApi))
    }

    Scenario("empties the tables it is given and no others") {
      MappedBankAccount.count should be > 0L
      val views = ViewDefinition.count
      views should be > 0L

      TestDatabase.emptyTables(Seq(MappedBankAccount))

      MappedBankAccount.count should equal(0L)
      ViewDefinition.count should equal(views)
    }
  }
}

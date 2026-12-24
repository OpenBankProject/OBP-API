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

import code.api.Constant.ALL_CONSUMERS
import code.views.system.{AccountAccess, ViewDefinition, ViewPermission}
import com.openbankproject.commons.model.{AccountId, BankId, User, ViewId}
import net.liftweb.db.DB
import net.liftweb.mapper.{By, MapperRules, MetaMapper}
import net.liftweb.util.DefaultConnectionIdentifier

import java.sql.Timestamp

/**
 * Database work the test setup does around every scenario, sent as one batch.
 *
 * A real database answers each statement over the network. The setup used to send thousands of statements per
 * scenario, one by one, and that took far longer than the scenarios themselves.
 */
object TestDatabase {

  /** Empties the tables of `models`, as bulkDelete_!! does for one table. */
  def emptyTables(models: Seq[MetaMapper[_]]): Unit =
    DB.use(DefaultConnectionIdentifier) { connection =>
      val statement = connection.createStatement()
      try {
        models.foreach(model => statement.addBatch(s"DELETE FROM ${MapperRules.quoteTableName.vend(model._dbTableNameLC)}"))
        statement.executeBatch()
      } finally statement.close()
      ()
    }

  /** Stores the permissions of a custom view that has none yet, as ViewPermission.resetViewPermissions does. */
  def addPermissionsToNewCustomView(view: ViewDefinition, permissions: List[String]): Unit = {
    val now = new Timestamp(System.currentTimeMillis())
    insertAll(
      ViewPermission.dbTableName,
      List(ViewPermission.bank_id, ViewPermission.account_id, ViewPermission.view_id,
        ViewPermission.permission, ViewPermission.createdAt, ViewPermission.updatedAt).map(_.dbColumnName),
      permissions.distinct.map(List(view.bankId.value, view.accountId.value, view.viewId.value, _, now, now)))
  }

  /** Gives `user` access to the views through every application, as Views.grantAccessToSystemView does for one view. */
  def grantAccess(user: User, views: Seq[(BankId, AccountId, ViewId)]): Unit = {
    val now = new Timestamp(System.currentTimeMillis())
    val granted = AccountAccess
      .findAll(By(AccountAccess.user_fk, user.userPrimaryKey.value), By(AccountAccess.consumer_id, ALL_CONSUMERS))
      .map(row => (BankId(row.bank_id.get), AccountId(row.account_id.get), ViewId(row.view_id.get))).toSet
    insertAll(
      AccountAccess.dbTableName,
      List(AccountAccess.user_fk, AccountAccess.bank_id, AccountAccess.account_id, AccountAccess.view_id,
        AccountAccess.consumer_id, AccountAccess.createdAt, AccountAccess.updatedAt).map(_.dbColumnName),
      views.distinct.filterNot(granted.contains).map { case (bankId, accountId, viewId) =>
        List(user.userPrimaryKey.value, bankId.value, accountId.value, viewId.value, ALL_CONSUMERS, now, now)
      })
  }

  private def insertAll(table: String, columns: List[String], rows: Seq[List[Any]]): Unit =
    if (rows.nonEmpty) DB.use(DefaultConnectionIdentifier) { connection =>
      val statement = connection.prepareStatement(
        s"INSERT INTO $table (${columns.mkString(", ")}) VALUES (${columns.map(_ => "?").mkString(", ")})")
      try {
        rows.foreach { row =>
          row.zipWithIndex.foreach { case (value, index) => statement.setObject(index + 1, value) }
          statement.addBatch()
        }
        statement.executeBatch()
      } finally statement.close()
      ()
    }
}

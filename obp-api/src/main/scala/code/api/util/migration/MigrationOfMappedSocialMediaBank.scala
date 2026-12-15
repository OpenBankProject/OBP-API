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

package code.api.util.migration

import code.api.util.APIUtil
import code.api.util.migration.Migration.{DbFunction, saveLog}
import code.socialmedia.MappedSocialMedia
import code.util.Helper
import net.liftweb.mapper.Schemifier

// Social media handles are kept per bank: this drops the old index on the
// customer number alone and gives each existing handle its customer's bank.
object MigrationOfMappedSocialMediaBank {

  def scopeToBank(name: String): Boolean = {
    DbFunction.tableExists(MappedSocialMedia) match {
      case true =>
        val startDate = System.currentTimeMillis()
        val commitId: String = APIUtil.gitCommit

        val executedSql =
          DbFunction.maybeWrite(true, Schemifier.infoF _) {
            val dbDriver = APIUtil.getPropsValue("db.driver", "org.h2.Driver")
            // only where exactly one customer has the number, so the bank is certain
            () =>
              s"""${Helper.dropIndexIfExists(dbDriver, "mappedsocialmedia", "mappedsocialmedia_mcustomernumber")}
                 |UPDATE mappedsocialmedia SET bank = (
                 |  SELECT c.mbank FROM mappedcustomer c WHERE c.mnumber = mappedsocialmedia.mcustomernumber
                 |)
                 |WHERE (bank IS NULL OR bank = '')
                 |AND (SELECT COUNT(*) FROM mappedcustomer c WHERE c.mnumber = mappedsocialmedia.mcustomernumber) = 1;
                 |""".stripMargin
          }

        val endDate = System.currentTimeMillis()
        val comment: String =
          s"""Executed SQL:
             |$executedSql
             |""".stripMargin
        saveLog(name, commitId, true, startDate, endDate, comment)
        true

      case false =>
        val startDate = System.currentTimeMillis()
        val commitId: String = APIUtil.gitCommit
        val endDate = System.currentTimeMillis()
        val comment: String =
          s"""${MappedSocialMedia._dbTableNameLC} table does not exist""".stripMargin
        saveLog(name, commitId, false, startDate, endDate, comment)
        false
    }
  }
}

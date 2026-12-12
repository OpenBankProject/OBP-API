package code.api.util.liquibase

import code.api.util.migration.MigrationOfUserIdIndexes
import code.util.Helper.MdcLoggable
import liquibase.change.custom.CustomTaskChange
import liquibase.database.Database
import liquibase.database.jvm.JdbcConnection
import liquibase.exception.ValidationErrors
import liquibase.resource.ResourceAccessor

/**
 * Gives a user id of its own to each resource user that has none or shares one, so that the unique index on
 * resourceuser.userid_ can be created.
 *
 * The changeset give-resource-users-their-own-user-id in db.changelog-dedup.yaml runs it. It is code rather
 * than SQL so that the log names every user whose id changed. Other tables hold user ids, so an administrator
 * may have to look at those users.
 */
class GiveResourceUsersTheirOwnUserId extends CustomTaskChange with MdcLoggable {

  private var changed: List[String] = Nil

  override def execute(database: Database): Unit = {
    val connection = database.getConnection.asInstanceOf[JdbcConnection].getUnderlyingConnection
    changed = MigrationOfUserIdIndexes.giveEveryResourceUserItsOwnUserId(connection)
    changed.foreach(line => logger.warn(s"Resource user given a new user id, because it had none or shared one: $line"))
  }

  override def getConfirmationMessage: String = s"Resource users given a new user id: ${changed.size}"

  override def setUp(): Unit = ()

  override def setFileOpener(resourceAccessor: ResourceAccessor): Unit = ()

  override def validate(database: Database): ValidationErrors = new ValidationErrors()
}

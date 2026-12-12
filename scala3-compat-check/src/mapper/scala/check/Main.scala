package check

import net.liftweb.common.{Box, Empty, Full}
import net.liftweb.db.{DB, StandardDBVendor}
import net.liftweb.mapper._
import net.liftweb.util.DefaultConnectionIdentifier

// The way OBP-API defines its entities: an entity class and a meta object of the same name.
class Pet extends LongKeyedMapper[Pet] with IdPK {
  def getSingleton = Pet
  object name extends MappedString(this, 100)
  object age extends MappedInt(this)
}

object Pet extends Pet with LongKeyedMetaMapper[Pet]

object Main {
  def main(args: Array[String]): Unit = {
    val vendor = new StandardDBVendor("org.h2.Driver", "jdbc:h2:mem:check;DB_CLOSE_DELAY=-1", Empty, Empty)
    DB.defineConnectionManager(DefaultConnectionIdentifier, vendor)
    Schemifier.schemify(true, Schemifier.infoF _, Pet)

    Pet.create.name("Rex").age(3).saveMe()
    val found: Box[Pet] = Pet.find(By(Pet.name, "Rex"))
    found match {
      case Full(p) if p.age.get == 3 => println(s"MAPPER OK: saved and read back id=${p.id.get} name=${p.name.get} age=${p.age.get}")
      case other => sys.error(s"MAPPER FAILED: $other")
    }
  }
}

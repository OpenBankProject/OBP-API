package code.setup

import net.liftweb.util.Props

/**
 * Reads and replaces the private list of property providers that lift-persistence's Props
 * searches before the props files, so tests can set props.
 *
 * Props keeps the list in a private lazy val. Scala 3 stores it in a field named `<name>$lzy1`,
 * which holds a placeholder until the val is first read, so the list is read through the val's
 * accessor (which initialises it) and written to that field. A Scala 2 build names the field
 * without the suffix.
 */
object LiftPropsProviders {
  private val name = "net$liftweb$util$Props$$lockedProviders"

  def read(): List[Map[String, String]] =
    Option(Props.getClass.getMethod(name).invoke(Props))
      .map(_.asInstanceOf[List[Map[String, String]]])
      .getOrElse(Nil)

  def write(value: List[Map[String, String]]): Unit = {
    // The accessor computes the lazy val on its first run and would overwrite a value written before that.
    read()
    val fields = Props.getClass.getDeclaredFields
    val field = fields.find(_.getName == name + "$lzy1")
      .orElse(fields.find(_.getName == name))
      .getOrElse(throw new IllegalStateException(s"Props has no field $name"))
    field.setAccessible(true)
    field.set(Props, value)
  }
}

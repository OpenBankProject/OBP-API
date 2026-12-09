package code.api.util

import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

/**
 * The role-name check in `ApiRole.Util` reads the text of ApiRole.scala. These cases hold it to what the check
 * is for: a class in `object ApiRole` whose name has no allowed prefix is reported, and nothing else is.
 */
class ApiRoleNamesTest extends AnyFlatSpec with Matchers {

  private val source =
    """package code.api.util
      |
      |object RoleCombination {
      |  case class CanNotACombinationRole()
      |}
      |
      |object ApiRole extends MdcLoggable {
      |  case class CanGetThing(requiresBankId: Boolean = true) extends ApiRole
      |  case class CanReadMetrics(requiresBankId: Boolean = false) extends ApiRole
      |//  case class CanCommentedOut(requiresBankId: Boolean = false) extends ApiRole
      |  case class CanVerifyThing(requiresBankId: Boolean = false) extends ApiRole
      |  private case class DynamicApiRole(role: String) extends ApiRole {
      |    val x = "a class mentioned in a string: class Inline"
      |  }
      |}
      |
      |object Util {
      |  case class CanLeaveAfterTheObject()
      |}
      |""".stripMargin

  "the role-name check" should "report a class in object ApiRole whose name has no allowed prefix" in {
    Util.wronglyNamedRoles(source) should equal(List("CanVerifyThing", "DynamicApiRole"))
  }

  it should "accept the allowed prefixes and the allowed existing names" in {
    Util.wronglyNamedRoles(source) should not contain "CanGetThing"
    Util.wronglyNamedRoles(source) should not contain "CanReadMetrics"
  }

  it should "ignore commented-out classes and classes outside object ApiRole" in {
    Util.wronglyNamedRoles(source) should not contain "CanCommentedOut"
    Util.wronglyNamedRoles(source) should not contain "CanNotACombinationRole"
    Util.wronglyNamedRoles(source) should not contain "CanLeaveAfterTheObject"
    Util.wronglyNamedRoles(source) should not contain "Inline"
  }
}

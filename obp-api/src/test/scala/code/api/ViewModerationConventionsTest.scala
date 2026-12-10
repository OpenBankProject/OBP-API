package code.api

import java.io.File

import org.scalatest.featurespec.AnyFeatureSpec
import org.scalatest.matchers.should.Matchers

import scala.io.Source

/**
 * This class keeps account data in v5.1.0 and later endpoints passing through the caller's view.
 *
 * A view decides what a caller may see of an account. Several fixes so far replaced a call that read
 * account data directly with one that asks the view first: transaction attributes through
 * getModeratedTransactionAttributes (commit cadfdf817), and balances only of accounts whose view has
 * can_see_bank_account_balance (commit 85d4a944b). This suite reads the main sources of v5.1.0, v6.0.0,
 * v7.0.0 and any later version and fails when one of those direct reads comes back.
 *
 * It is a text scan, so it cannot tell whether a view is in scope. A call to getAccountAttributesByAccount
 * is therefore allowed only in a handler named in `allowed`, each with a sentence saying why. An entry
 * that no longer matches any call fails the suite too, so the list only ever shrinks.
 */
class ViewModerationConventionsTest extends AnyFeatureSpec with Matchers {

  // Maven runs the suite from obp-api/, an IDE often from the repository root.
  private val apiRoot: File =
    List(new File("src/main/scala/code/api"), new File("obp-api/src/main/scala/code/api")).find(_.isDirectory)
      .getOrElse(throw new IllegalStateException("ViewModerationConventionsTest cannot find obp-api/src/main/scala/code/api"))

  sealed abstract class Rule(val name: String, val advice: String)

  case object TransactionAttributes extends Rule("getTransactionAttributes",
    "it returns every attribute of the transaction, so call getModeratedTransactionAttributes with the view's id " +
      "so that the view decides which attributes the caller sees")

  case object PrivateAccountsBalances extends Rule("getPrivateBankAccountsFuture",
    "the same file builds a balances JSON without checking can_see_bank_account_balance, so keep only the " +
      "accounts whose view has that permission (ViewNewStyle.checkAccountPermission or a ViewPermission filter)")

  case object AccountAttributes extends Rule("getAccountAttributesByAccount",
    "it returns every attribute of the account whatever the caller's view, so call " +
      "getModeratedAccountAttributesByAccount with the view's id, or add the handler to the allowed list with a reason")

  case class Violation(file: String, line: Int, handler: String, rule: Rule) {
    def sentence: String = s"$file, line $line, in $handler, calls ${rule.name}, but ${rule.advice}."
  }

  /** A handler allowed to break a rule, with the reason it is allowed. */
  case class Allowed(file: String, handler: String, rule: Rule, why: String)

  private val allowed: List[Allowed] = List(
    Allowed("v7_0_0/Http4s700MyAccounts.scala", "getMyAccountsByAccountRoutingRegex", AccountAttributes,
      "The owner view is already required for each account, so the caller sees its attributes as the account's owner."),
    Allowed("v6_0_0/Http4s600.scala", "getPrivateAccountByIdFull", AccountAttributes,
      "Known gap: it shows all attributes as Lift and v4.0.0 did, and the moderated call would hide attributes " +
        "that have no Attribute Definition, which needs a decision rather than a one-line switch."),
    Allowed("v6_0_0/Http4s600.scala", "getHoldingAccountByReleaser", AccountAttributes,
      "Known gap: it shows all attributes of the holding account for the same reason as getPrivateAccountByIdFull.")
  )

  private val handlerDeclaration = """\b(?:lazy\s+)?val\s+(\w+)\s*:\s*(?:Http4sRoute|OBPEndpoint)\b""".r
  private val transactionAttributesCall = """\bgetTransactionAttributes\(""".r
  private val privateAccountsCall = """\bgetPrivateBankAccountsFuture\(""".r
  private val accountAttributesCall = """\bgetAccountAttributesByAccount\(""".r
  private val balancesJson = """(?i)\bcreate\w*Balances?\w*Json\(""".r
  private val permissionFilter = """\b(checkAccountPermission|withAccountPermission)\(|\bViewPermission\.""".r

  private def isComment(line: String): Boolean = {
    val trimmed = line.trim
    trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
  }

  /** This returns every call in `text` that reads account data without the view, before any is allowed. */
  private def violations(file: String, text: String): List[Violation] = {
    val lines = text.split("\n", -1).toList
    val code = lines.map(line => if (isComment(line)) "" else line)
    // the handler a line belongs to is the last one declared above it
    val handlers = code.scanLeft("the file's top level") { (current, line) =>
      handlerDeclaration.findFirstMatchIn(line).map(_.group(1)).getOrElse(current)
    }.tail
    def calls(pattern: scala.util.matching.Regex, rule: Rule): List[Violation] =
      code.indices.toList.filter(i => pattern.findFirstIn(code(i)).isDefined)
        .map(i => Violation(file, i + 1, handlers(i), rule))
    val codeText = code.mkString("\n")
    val balancesUnfiltered =
      balancesJson.findFirstIn(codeText).isDefined && permissionFilter.findFirstIn(codeText).isEmpty
    calls(transactionAttributesCall, TransactionAttributes) ++
      (if (balancesUnfiltered) calls(privateAccountsCall, PrivateAccountsBalances) else Nil) ++
      calls(accountAttributesCall, AccountAttributes)
  }

  private def isAllowed(violation: Violation): Boolean =
    allowed.exists(a => a.file == violation.file && a.handler == violation.handler && a.rule == violation.rule)

  // v5.1.0 and every later version folder, such as v6_0_0 and v7_0_0
  private def versionFolders: List[File] = {
    val version = """v(\d+)_(\d+)_0""".r
    Option(apiRoot.listFiles).toList.flatten.filter(_.isDirectory).filter { dir =>
      dir.getName match {
        case version(major, minor) => major.toInt > 5 || (major.toInt == 5 && minor.toInt >= 1)
        case _ => false
      }
    }
  }

  private def scalaFiles(dir: File): List[File] =
    Option(dir.listFiles).toList.flatten.flatMap(file => if (file.isDirectory) scalaFiles(file) else List(file))
      .filter(_.getName.endsWith(".scala"))

  private def read(file: File): String = {
    val source = Source.fromFile(file, "UTF-8")
    try source.mkString finally source.close()
  }

  private lazy val found: List[Violation] = versionFolders.flatMap(scalaFiles).flatMap { file =>
    violations(apiRoot.toPath.relativize(file.toPath).toString, read(file))
  }.sortBy(v => (v.file, v.line))

  feature("Account data in v5.1.0 and later passes through the caller's view") {

    scenario("The scan recognises a direct read and passes one through the view") {
      violations("F.scala", "lazy val getT: Http4sRoute = Http4sRoute {\n  NewStyle.function.getTransactionAttributes(b, t, cc)") shouldBe
        List(Violation("F.scala", 2, "getT", TransactionAttributes))
      violations("F.scala", "NewStyle.function.getModeratedTransactionAttributes(b, t, v, cc)") shouldBe Nil
      violations("F.scala", "// NewStyle.function.getTransactionAttributes(b, t, cc)") shouldBe Nil

      val balances = "val getB: Http4sRoute = Http4sRoute {\n  a <- Views.views.vend.getPrivateBankAccountsFuture(u)\n  createBalancesJson(x)"
      violations("F.scala", balances).map(_.rule) shouldBe List(PrivateAccountsBalances)
      violations("F.scala", balances + "\nViewPermission.findPermissionsForViews(views)") shouldBe Nil
      violations("F.scala", "a <- Views.views.vend.getPrivateBankAccountsFuture(u)") shouldBe Nil

      violations("F.scala", "val getA: Http4sRoute = Http4sRoute {\n  NewStyle.function.getAccountAttributesByAccount(b, a, cc)") shouldBe
        List(Violation("F.scala", 2, "getA", AccountAttributes))
      violations("F.scala", "NewStyle.function.getModeratedAccountAttributesByAccount(b, a, v, cc)") shouldBe Nil
    }

    scenario("No v5.1.0 or later endpoint reads account data without the view, beyond the allowed list") {
      withClue("the scan must be reading v5.1.0, v6.0.0 and v7.0.0: ") {
        versionFolders.map(_.getName) should contain allOf ("v5_1_0", "v6_0_0", "v7_0_0")
      }
      val broken = found.filterNot(isAllowed).map(_.sentence)
      withClue("These calls read account data without passing through the caller's view:\n" + broken.mkString("\n") + "\n") {
        broken shouldBe empty
      }
    }

    scenario("Every entry in the allowed list still matches a call, so the list stays short") {
      val stale = allowed.filterNot(a => found.exists(v => v.file == a.file && v.handler == a.handler && v.rule == a.rule))
        .map(a => s"${a.file}, ${a.handler}, no longer calls ${a.rule.name}, so delete its entry from the allowed list.")
      withClue(stale.mkString("\n") + "\n") {
        stale shouldBe empty
      }
    }
  }
}

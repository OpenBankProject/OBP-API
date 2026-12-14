package code.util

import com.openbankproject.commons.util.{EnumValue, MixinForwarders, OBPEnumeration}
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.jar.JarFile
import scala.jdk.CollectionConverters._

/**
 * Each OBPEnumeration lists its values itself. This checks that every list holds
 * exactly the objects the enumeration declares, in the order they are written in,
 * so that a value added to an enumeration but not to its list is caught.
 */
class OBPEnumerationValuesTest extends AnyFlatSpec with Matchers {

  // the classes of the objects that extend OBPEnumeration, in obp-commons and obp-api
  private def enumerationClasses: List[Class[_]] = {
    val locations = List(classOf[OBPEnumeration[_]], classOf[OBPEnumerationValuesTest].getClassLoader.loadClass("code.api.util.AuthenticationType$"))
      .map(it => new File(it.getProtectionDomain.getCodeSource.getLocation.toURI))
      .distinct
    val classNames = locations.flatMap { location =>
      if (location.isDirectory) {
        def walk(dir: File): List[File] = Option(dir.listFiles).toList.flatten.flatMap(it => if (it.isDirectory) walk(it) else List(it))
        walk(location).map(_.getPath.substring(location.getPath.length + 1))
      } else {
        val jar = new JarFile(location)
        try jar.entries().asScala.map(_.getName).toList finally jar.close()
      }
    }.filter(it => it.endsWith("$.class") && (it.startsWith("code/") || it.startsWith("com/openbankproject/commons/")))
      .map(_.stripSuffix(".class").replace('/', '.').replace(File.separatorChar, '.'))
    classNames.flatMap { name =>
      try {
        val clazz = Class.forName(name, false, getClass.getClassLoader)
        if (classOf[OBPEnumeration[_]].isAssignableFrom(clazz)) List(clazz) else Nil
      } catch {
        case _: Throwable => Nil
      }
    }
  }

  // the objects nested in an enumeration that are its values; the class file lists them by name
  private def nestedValues(enumeration: OBPEnumeration[_]): Set[EnumValue] = {
    val companion = Class.forName(enumeration.getClass.getName.stripSuffix("$"), false, getClass.getClassLoader)
    MixinForwarders.nestedClassNames(companion).asScala.toList
      .map(Class.forName(_, true, getClass.getClassLoader))
      .filter(it => classOf[EnumValue].isAssignableFrom(it) && it.getName.endsWith("$"))
      .map(_.getField("MODULE$").get(null).asInstanceOf[EnumValue])
      .toSet
  }

  private val sourceRoots = List(new File("src/main/scala"), new File("../obp-commons/src/main/scala"))

  // the body of `object Name extends OBPEnumeration[...] { ... }` in the sources
  private def sourceBody(name: String): String = {
    def walk(dir: File): List[File] = Option(dir.listFiles).toList.flatten.flatMap(it => if (it.isDirectory) walk(it) else List(it))
    val header = ("""object\s+""" + name + """\s+extends\s+OBPEnumeration\[[^\]]*\]\s*\{""").r
    val bodies = sourceRoots.flatMap(walk).filter(_.getName.endsWith(".scala")).flatMap { file =>
      val text = new String(Files.readAllBytes(file.toPath), StandardCharsets.UTF_8)
      header.findFirstMatchIn(text).map { found =>
        var depth = 1
        var end = found.end
        while (depth > 0) {
          text.charAt(end) match {
            case '{' => depth += 1
            case '}' => depth -= 1
            case _ =>
          }
          end += 1
        }
        text.substring(found.end, end - 1)
      }
    }
    withClue(s"source of $name: ") { bodies should have size 1 }
    bodies.head
  }

  "every OBPEnumeration" should "list the objects it declares, in the order they are written in" in {
    val enumerations = enumerationClasses.map(_.getField("MODULE$").get(null).asInstanceOf[OBPEnumeration[_]])
    enumerations.size should be >= 26
    enumerations.foreach { enumeration =>
      val name = enumeration.getClass.getSimpleName.stripSuffix("$")
      withClue(name) {
        val values: List[EnumValue] = enumeration.values.map(_.asInstanceOf[EnumValue])
        values should not be empty
        values.toSet shouldBe nestedValues(enumeration)
        val body = sourceBody(name)
        val positions = values.map(it => ("""\bobject\s+""" + it.toString + """\b""").r.findFirstMatchIn(body).map(_.start).getOrElse(-1))
        positions should not contain -1
        positions shouldBe positions.sorted
      }
    }
  }
}

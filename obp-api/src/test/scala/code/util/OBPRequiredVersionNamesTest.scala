package code.util

import code.api.berlin.group.ConstantsBG
import com.openbankproject.commons.util.{OBPRequired, RequiredFieldValidation}
import org.scalatest.flatspec.AnyFlatSpec
import org.scalatest.matchers.should.Matchers

import java.io.File
import java.util.jar.JarFile
import scala.jdk.CollectionConverters._
import scala.util.Try

case class OBPRequiredVersionNamesTestBad(@OBPRequired(Array("OBPv9.9.9")) name: String)
case class OBPRequiredVersionNamesTestBerlinGroup(@OBPRequired(Array("BGv2")) name: String)

/**
 * OBPRequired names its versions as strings, which the compiler does not check. A name that is not a
 * version would only fail when a connector call first reads the annotation. This test reads every
 * OBPRequired in the main code of obp-commons and obp-api, so a wrong name fails the build instead.
 */
class OBPRequiredVersionNamesTest extends AnyFlatSpec with Matchers {

  private def hasOBPRequired(clazz: Class[_]): Boolean = Try {
    clazz.getDeclaredFields.exists(_.isAnnotationPresent(classOf[OBPRequired])) ||
      clazz.getDeclaredMethods.exists(_.isAnnotationPresent(classOf[OBPRequired])) ||
      clazz.getDeclaredConstructors.exists(_.getParameters.exists(_.isAnnotationPresent(classOf[OBPRequired])))
  }.getOrElse(false)

  // The versions obp-api declares itself, which the running server has registered before any connector call.
  private lazy val obpApiVersions = List(ConstantsBG.berlinGroupVersion1, ConstantsBG.berlinGroupVersion2)

  // The error reading the OBPRequired of a class gives, if any.
  private def versionError(clazz: Class[_]): Option[String] =
    Try { obpApiVersions; RequiredFieldValidation.getAnnotations(clazz).toList }.failed.toOption.map(e => s"${clazz.getName}: ${e.getMessage}")

  private def classNames(root: File): List[String] =
    if (root.isDirectory) {
      def walk(file: File): List[File] = if (file.isDirectory) file.listFiles.toList.flatMap(walk) else List(file)
      walk(root).map(_.getPath.stripPrefix(root.getPath + File.separator))
        .filter(_.endsWith(".class")).map(_.stripSuffix(".class").replace(File.separatorChar, '.'))
    } else {
      val jar = new JarFile(root)
      try jar.entries.asScala.map(_.getName).filter(_.endsWith(".class")).map(_.stripSuffix(".class").replace('/', '.')).toList
      finally jar.close()
    }

  private def mainClassRoot(clazz: Class[_]): File = new File(clazz.getProtectionDomain.getCodeSource.getLocation.toURI)

  "Every OBPRequired in the main code" should "name only known API versions" in {
    val loader = getClass.getClassLoader
    val annotated = List(mainClassRoot(classOf[OBPRequired]), mainClassRoot(ClassScanUtils.getClass))
      .flatMap(classNames)
      .flatMap(name => Try(Class.forName(name, false, loader)).toOption)
      .filter(hasOBPRequired)
    annotated.map(_.getName) should contain("com.openbankproject.commons.model.Bank")
    annotated.flatMap(versionError) shouldBe empty
  }

  it should "accept a version that only obp-api declares" in {
    versionError(classOf[OBPRequiredVersionNamesTestBerlinGroup]) shouldBe None
  }

  "The check" should "report a name that is not an API version" in {
    hasOBPRequired(classOf[OBPRequiredVersionNamesTestBad]) shouldBe true
    versionError(classOf[OBPRequiredVersionNamesTestBad]).get should include("OBPv9.9.9")
  }
}

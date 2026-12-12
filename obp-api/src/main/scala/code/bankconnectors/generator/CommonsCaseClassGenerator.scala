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

package code.bankconnectors.generator

import code.bankconnectors.generator.ConnectorBuilderUtil._
import com.openbankproject.commons.util.ScalaSource
import com.openbankproject.commons.util.ScalaSource.SourceType

import java.lang.reflect.Modifier

object CommonsCaseClassGenerator extends App {

  //We will copy the output to the `obp-commons/src/main/scala/com/openbankproject/commons/model/CommonModel.scala`
  //We need to check if the classCommons is existing or not.
  val allExistingClasses = getClassesFromPackage("com.openbankproject.commons.model")
    .filter(it =>it.getName.endsWith("Commons"))

  private def runtimeClass(tp: SourceType): Option[Class[_]] =
    scala.util.Try(Class.forName(tp.className, false, getClass.getClassLoader)).toOption

  // The name of the class a type stands for, without its package.
  private def className(tp: SourceType): String = tp.className.split('.').last.split('$').filter(_.nonEmpty).last

  val missingReturnModels: List[SourceType] = connectorDeclsMethodsReturnOBPRequiredType
    .map(it => extractReturnModel(it.resultType)) // OBPReturnType[Box[IbanChecker]] --> IbanChecker
    .filter(it => {
      val isAbstract = runtimeClass(it).exists(clazz => Modifier.isAbstract(clazz.getModifiers))
      isAbstract && //We only need the commons classes for abstract class, eg: ProductAttributeCommons instead of ProductAttribute
        it.className != "scala.Boolean" //Boolean is also abstract class, so we need to remove it.
    })
    .filterNot(it =>
      allExistingClasses.find(thisClass=> thisClass.toString.contains(s"${className(it)}Commons")).isDefined
    ) //filter what we have implemented
    .distinctBy(_.className)

  missingReturnModels.map(_.className.replace('$', '.')).foreach(it => println(s"import $it"))

  def mkClass(tp: SourceType) = {
    val members = runtimeClass(tp).flatMap(ScalaSource.sourceMembers(_)).getOrElse(Nil)
    val varibles = members.map(it => s"${it.name} :${typeText(it.resultType)}").mkString(", \n    ")

      s"""
         |case class ${className(tp)}Commons(
         |    $varibles) extends ${className(tp)}
         |object ${className(tp)}Commons extends Converter[${className(tp)}, ${className(tp)}Commons]    
       """.stripMargin
  }
  private val caseClassStrings: List[String] = missingReturnModels.map(mkClass)
  println("#################################Started########################################################################")
  caseClassStrings.foreach {
    println
  }

  println("#################################Finished########################################################################")
  println("Please copy and compair the result to obp-commons/src/main/scala/com/openbankproject/commons/model/CommonModel.scala")

  System.exit(0)
}

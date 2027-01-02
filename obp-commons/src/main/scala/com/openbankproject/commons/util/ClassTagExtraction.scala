package com.openbankproject.commons.util

import org.json4s.{Formats, JValue, jvalue2extractable}

import scala.reflect.{ClassTag, ManifestFactory}

/**
 * json4s's extract needs a Manifest, and Scala 3 has deprecated making one at each call. These take a ClassTag instead and build the Manifest from the class. Use them for a class with no type parameters. For a type such as List[X] the class alone does not say what the list holds, so keep extract there.
 */
object ClassTagExtraction {

  private def manifestOf[T](classTag: ClassTag[T]): Manifest[T] = ManifestFactory.classType[T](classTag.runtimeClass)

  extension (jValue: JValue) {
    def extractAs[T](implicit formats: Formats, classTag: ClassTag[T]): T = jValue.extract(formats, manifestOf(classTag))

    def extractOptAs[T](implicit formats: Formats, classTag: ClassTag[T]): Option[T] = jValue.extractOpt(formats, manifestOf(classTag))

    def extractOrElseAs[T](default: => T)(implicit formats: Formats, classTag: ClassTag[T]): T = jValue.extractOrElse(default)(formats, manifestOf(classTag))
  }
}

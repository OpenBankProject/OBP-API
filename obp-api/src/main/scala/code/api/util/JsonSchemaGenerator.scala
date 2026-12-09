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

package code.api.util

import org.json4s._
import code.api.util.APIUtil.MessageDoc
import com.openbankproject.commons.util.{JavaReflectUtils, TypeShape}
import com.google.common.cache.{Cache, CacheBuilder, CacheStats}
import org.json4s.JsonDSL._

import java.util.concurrent.Callable
import java.util.concurrent.atomic.AtomicLong

/**
 * Utility for generating JSON Schema from Scala case classes
 * Used by the message-docs JSON Schema endpoint to provide machine-readable schemas
 * for adapter code generation in any language.
 */
object JsonSchemaGenerator {

  /**
   * Convert a list of MessageDoc to a complete JSON Schema document.
   *
   * Memoized in-process, keyed by connectorName: for a given connector the message docs
   * (and therefore the schema) are static for the lifetime of the JVM, but building it
   * walks every message type's full field tree by reflection, which is expensive to repeat
   * on every request under sustained polling. The caller (Http4s600) also has a
   * Redis-backed cache in front of this, but that one silently falls through to a full
   * recompute if Redis is unreachable or slow -- this in-memory layer doesn't depend on
   * Redis at all, so it stays a working safety net even when Redis is the one struggling.
   *
   * The key is the connector name (plus the `message_docs` cache namespace version, see
   * `localKey`). It must not be derived from `messageDocs`: turning the whole list (with every
   * example message) into a key string costs megabytes per call. Callers always pass the named
   * connector's own message docs.
   */
  def messageDocsToJsonSchema(messageDocs: List[MessageDoc], connectorName: String): JObject =
    try schemaCache.get(localKey(connectorName), new Callable[JObject] {
      def call(): JObject = {
        generatorCallsCounter.incrementAndGet()
        messageDocsToJsonSchemaUncached(messageDocs, connectorName)
      }
    })
    catch {
      // Surface the generator's own exception, not Guava's wrapper.
      case e: java.util.concurrent.ExecutionException if e.getCause != null => throw e.getCause
      case e: com.google.common.util.concurrent.UncheckedExecutionException if e.getCause != null => throw e.getCause
    }

  // The key also carries the `message_docs` cache namespace version, so bumping that namespace
  // rebuilds the schema on every instance (the version is re-read at most once a second).
  private def localKey(connectorName: String): String =
    s"${code.api.Constant.recentCacheNamespaceVersion(code.api.Constant.MESSAGE_DOCS_NAMESPACE)}|$connectorName"

  private val schemaCache: Cache[String, JObject] = code.telemetry.Telemetry.monitorCache(
    CacheBuilder.newBuilder().maximumSize(64L).recordStats().build[String, JObject](), "json_schema")

  private val generatorCallsCounter = new AtomicLong(0)

  /** Schemas held in this instance's memory. */
  def cacheSize: Long = schemaCache.size()

  /** Cache hits and misses, for tests and monitoring. */
  def cacheStats: CacheStats = schemaCache.stats()

  /** Times a schema was actually built (cache misses that reached the reflection walk). */
  def generatorCalls: Long = generatorCallsCounter.get()

  private def messageDocsToJsonSchemaUncached(messageDocs: List[MessageDoc], connectorName: String): JObject = {
    val allDefinitions = scala.collection.mutable.Map[String, JObject]()
    
    val messages = messageDocs.map { messageDoc =>
      val outboundType = TypeShape.of(messageDoc.exampleOutboundMessage.getClass)
      val inboundType = TypeShape.of(messageDoc.exampleInboundMessage.getClass)
      
      // Collect all nested type definitions
      collectDefinitions(outboundType, allDefinitions)
      collectDefinitions(inboundType, allDefinitions)
      
      ("process" -> messageDoc.process) ~
      ("description" -> messageDoc.description) ~
      ("message_format" -> messageDoc.messageFormat) ~
      ("outbound_topic" -> messageDoc.outboundTopic) ~
      ("inbound_topic" -> messageDoc.inboundTopic) ~
      ("outbound_schema" -> typeToJsonSchema(outboundType)) ~
      ("inbound_schema" -> typeToJsonSchema(inboundType)) ~
      ("adapter_implementation" -> messageDoc.adapterImplementation.map { impl =>
        ("group" -> impl.group) ~
        ("suggested_order" -> JInt(BigInt(impl.suggestedOrder)))
      })
    }
    
    ("$schema" -> "http://json-schema.org/draft-07/schema#") ~
    ("title" -> s"$connectorName Message Schemas") ~
    ("description" -> s"JSON Schema definitions for $connectorName connector messages") ~
    ("type" -> "object") ~
    ("properties" -> (
      ("messages" -> (
        ("type" -> "array") ~
        ("items" -> messages)
      ))
    )) ~
    ("definitions" -> JObject(allDefinitions.toList.map { case (name, schema) => JField(name, schema) }))
  }
  
  /**
   * Convert a type to JSON Schema
   */
  private def typeToJsonSchema(tpe: TypeShape): JObject = {
    tpe match {
      case t if isExactly(t, classOf[String]) =>
        ("type" -> "string")
        
      case t if isExactly(t, classOf[Int]) =>
        ("type" -> "integer") ~ ("format" -> "int32")
        
      case t if isExactly(t, classOf[Long]) =>
        ("type" -> "integer") ~ ("format" -> "int64")
        
      case t if isExactly(t, classOf[Double]) =>
        ("type" -> "number") ~ ("format" -> "double")
        
      case t if isExactly(t, classOf[Float]) =>
        ("type" -> "number") ~ ("format" -> "float")
        
      case t if isExactly(t, classOf[BigDecimal]) =>
        ("type" -> "number")
        
      case t if isExactly(t, classOf[Boolean]) =>
        ("type" -> "boolean")
        
      case t if isExactly(t, classOf[java.util.Date]) =>
        ("type" -> "string") ~ ("format" -> "date-time")
        
      case t if t.isA(classOf[Option[_]]) =>
        val innerType = t.arg(0)
        typeToJsonSchema(innerType)
        
      case t if t.isA(classOf[List[_]]) || t.isA(classOf[Seq[_]]) =>
        val itemType = t.arg(0)
        ("type" -> "array") ~ ("items" -> typeToJsonSchema(itemType))
        
      case t if t.isA(classOf[Map[_, _]]) =>
        ("type" -> "object") ~ ("additionalProperties" -> typeToJsonSchema(t.args.lastOption.getOrElse(TypeShape.unknown)))
        
      case t if isEnumType(t) =>
        val enumValues = getEnumValues(t)
        ("type" -> "string") ~ ("enum" -> JArray(enumValues.map(JString(_))))
        
      case t if isCaseClass(t) =>
        val typeName = getTypeName(t)
        ("$ref" -> s"#/definitions/$typeName")
        
      case _ =>
        // Fallback for unknown types
        ("type" -> "object")
    }
  }

  // Scala's t =:= C, for a class C without type parameters.
  private def isExactly(t: TypeShape, clazz: Class[_]): Boolean = t.clazz == clazz && t.args.isEmpty
  
  /**
   * Collect all type definitions recursively
   */
  private def collectDefinitions(tpe: TypeShape, definitions: scala.collection.mutable.Map[String, JObject]): Unit = {
    if (!isCaseClass(tpe) || isPrimitiveOrKnown(tpe)) return
    
    val typeName = getTypeName(tpe)
    if (definitions.contains(typeName)) return
    
    val schema = caseClassToJsonSchema(tpe, definitions)
    definitions += (typeName -> schema)
  }
  
  /**
   * Convert a case class to JSON Schema definition
   */
  private def caseClassToJsonSchema(tpe: TypeShape, definitions: scala.collection.mutable.Map[String, JObject]): JObject = {
    try {
      // The parameters of every parameter list of the primary constructor.
      val params = TypeShape.constructorParameters(tpe.clazz, allParameterLists = true)
      
      val properties = params.map { case (paramName, paramType) =>
        
        // Recursively collect nested definitions
        if (isCaseClass(paramType) && !isPrimitiveOrKnown(paramType)) {
          collectDefinitions(paramType, definitions)
        }
        
        // Handle List/Seq inner types
        if (paramType.isA(classOf[List[_]]) || paramType.isA(classOf[Seq[_]])) {
          val innerType = paramType.args.headOption.getOrElse(TypeShape.of(classOf[Object]))
          if (isCaseClass(innerType) && !isPrimitiveOrKnown(innerType)) {
            collectDefinitions(innerType, definitions)
          }
        }
        
        // Handle Option inner types
        if (paramType.isA(classOf[Option[_]])) {
          val innerType = paramType.args.headOption.getOrElse(TypeShape.of(classOf[Object]))
          if (isCaseClass(innerType) && !isPrimitiveOrKnown(innerType)) {
            collectDefinitions(innerType, definitions)
          }
        }
        
        val propertySchema = typeToJsonSchema(paramType)
        
        // Add description from annotations if available
        val description = getFieldDescription(paramName)
        val schemaWithDesc = if (description.nonEmpty) {
          propertySchema ~ ("description" -> description)
        } else {
          propertySchema
        }
        
        JField(paramName, schemaWithDesc)
      }
      
      // Determine required fields (non-Option types)
      val requiredFields = params
        .filterNot(p => p._2.isA(classOf[Option[_]]))
        .map(_._1)
      
      val baseSchema = ("type" -> "object") ~ ("properties" -> JObject(properties))
      
      if (requiredFields.nonEmpty) {
        baseSchema ~ ("required" -> JArray(requiredFields.map(JString(_))))
      } else {
        baseSchema
      }
    } catch {
      case e: Exception =>
        // Fallback for types we can't introspect
        ("type" -> "object") ~ ("description" -> s"Schema generation failed: ${e.getMessage}")
    }
  }
  
  /**
   * Get readable type name for schema definitions
   */
  private def getTypeName(tpe: TypeShape): String = {
    val fullName = TypeShape.fullName(tpe.clazz)
    // Remove package prefix, keep only class name
    val simpleName = fullName.split("\\.").last
    // Handle nested types
    simpleName.replace("$", "")
  }
  
  /**
   * Check if type is a case class
   */
  private def isCaseClass(tpe: TypeShape): Boolean = JavaReflectUtils.isCaseClass(tpe.clazz)
  
  /**
   * Check if type is an enum
   */
  private def isEnumType(tpe: TypeShape): Boolean = {
    // Check for common enum patterns in OBP
    val typeName = TypeShape.fullName(tpe.clazz)
    typeName.contains("enums.") ||
    (isObjectClass(tpe.clazz) && baseClasses(tpe.clazz).exists(TypeShape.fullName(_).contains("Enumeration")))
  }

  // Whether the class is the class of an object: scalac gives it a static MODULE$ field.
  private def isObjectClass(clazz: Class[_]): Boolean =
    clazz.getDeclaredFields.exists(it => it.getName == "MODULE$" && java.lang.reflect.Modifier.isStatic(it.getModifiers))

  // The class, its superclasses and every interface they implement.
  private def baseClasses(clazz: Class[_]): List[Class[_]] = {
    def interfaces(it: Class[_]): List[Class[_]] = it.getInterfaces.toList.flatMap(i => i :: interfaces(i))
    val classes = Iterator.iterate[Class[_]](clazz)(_.getSuperclass).takeWhile(_ != null).toList
    (classes ++ classes.flatMap(interfaces)).distinct
  }
  
  /**
   * Get enum values if type is an enum
   */
  private def getEnumValues(tpe: TypeShape): List[String] = {
    try {
      // Try to get enum values through reflection
      // This is a simplified version - might need enhancement for complex enums
      List.empty[String] // Placeholder - enum extraction can be complex
    } catch {
      case _: Exception => List.empty[String]
    }
  }
  
  /**
   * Check if type is primitive or commonly known type that shouldn't be expanded
   */
  private def isPrimitiveOrKnown(tpe: TypeShape): Boolean = {
    isExactly(tpe, classOf[String]) ||
    isExactly(tpe, classOf[Int]) ||
    isExactly(tpe, classOf[Long]) ||
    isExactly(tpe, classOf[Double]) ||
    isExactly(tpe, classOf[Float]) ||
    isExactly(tpe, classOf[Boolean]) ||
    isExactly(tpe, classOf[BigDecimal]) ||
    isExactly(tpe, classOf[java.util.Date]) ||
    tpe.isA(classOf[Option[_]]) ||
    tpe.isA(classOf[List[_]]) ||
    tpe.isA(classOf[Seq[_]]) ||
    tpe.isA(classOf[Map[_, _]])
  }
  
  /**
   * Extract field description from annotations or scaladoc (simplified)
   */
  private def getFieldDescription(paramName: String): String = {
    // This is a placeholder - extracting scaladoc is complex
    // Could be enhanced to read annotations or scaladoc comments
    ""
  }
}

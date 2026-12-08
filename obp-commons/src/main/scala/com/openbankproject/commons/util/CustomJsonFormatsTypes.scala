package com.openbankproject.commons.util

import com.openbankproject.commons.dto.InBoundTrait
import com.openbankproject.commons.model.TopicTrait

import scala.reflect.runtime.universe._
import com.openbankproject.commons.util.RuntimeTypes._

/**
 * The `Type` constants `code.api.util.OptionalFieldSerializer` (obp-api) dispatches on.
 *
 * Each one is built with `RuntimeTypes` rather than `typeOf[T]`, because `typeOf` needs the
 * Scala 2 compiler to synthesise a `TypeTag`, and Scala 3 does not. `RuntimeTypes` builds the same
 * `Type` from a class or a name, so this file compiles under both compilers.
 */
object CustomJsonFormatsTypes {

  val tTopicTrait: Type = of(classOf[TopicTrait])
  val tInBoundTraitWildcard: Type = wildcard(classOf[InBoundTrait[_]])
  val tOptionalAnnotation: Type = of(classOf[optional])
  val tIterableWildcard: Type = wildcard(classOf[Iterable[_]])
  val tMapWildcardWildcard: Type = wildcardAlias("scala.Predef", "Map")
  val tArrayWildcard: Type = ArrayWildcardTpe
}

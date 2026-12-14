package com.openbankproject.commons.util

import java.lang.reflect.{GenericArrayType, ParameterizedType, Type, TypeVariable, WildcardType}

/**
 * Reads the generic types that Java reflection gives, such as Method.getGenericReturnType.
 * scalac 2 and 3 both write a Java generic signature for each method. So this reads the same
 * types under both. A type argument that is a Scala value type, such as the Int of Box[Int],
 * is Object in the signature.
 */
object JavaTypes {

  /** The class of a type: the raw class of a parameterized type, the upper bound of a wildcard or type variable. */
  def rawClass(tpe: Type): Class[_] = tpe match {
    case clazz: Class[_] => clazz
    case parameterized: ParameterizedType => rawClass(parameterized.getRawType)
    case array: GenericArrayType => java.lang.reflect.Array.newInstance(rawClass(array.getGenericComponentType), 0).getClass
    case wildcard: WildcardType => rawClass(wildcard.getUpperBounds.head)
    case variable: TypeVariable[_] => rawClass(variable.getBounds.head)
    case _ => classOf[Object]
  }

  /** The type arguments of a type; the element type of an array. */
  def typeArgs(tpe: Type): List[Type] = tpe match {
    case parameterized: ParameterizedType => parameterized.getActualTypeArguments.toList
    case array: GenericArrayType => List(array.getGenericComponentType)
    case clazz: Class[_] if clazz.isArray => List(clazz.getComponentType)
    case wildcard: WildcardType => typeArgs(wildcard.getUpperBounds.head)
    case _ => Nil
  }

  /**
   * A type argument nested in a type, by its index at each level. For example, for
   * Box[List[(String, Int)]], typeArg(tpe, 0, 0, 1) is the Int (Object) of the pair.
   * A missing type argument is Object.
   */
  def typeArg(tpe: Type, indexes: Int*): Type =
    indexes.foldLeft(tpe)((current, index) => typeArgs(current).lift(index).getOrElse(classOf[Object]))
}

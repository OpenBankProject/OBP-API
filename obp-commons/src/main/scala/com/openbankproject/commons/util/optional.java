package com.openbankproject.commons.util;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a field, or a constructor parameter, that may be left out of a JSON body although its
 * type is not an Option, for example BankCommons.swiftBic.
 *
 * This is a Java annotation kept at run time, so that it can be read through Java reflection.
 * Scala's own runtime reflection does not see the annotations of a class compiled by Scala 3.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER})
public @interface optional {
}

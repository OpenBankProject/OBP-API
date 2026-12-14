package com.openbankproject.commons.util;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a field, or a constructor parameter, that must have a value in the given API versions.
 *
 * Versions are named by their fully qualified form, such as "OBPv3.0.0" or "UKv2.0", and
 * "allVersion" stands for every version. Only these three forms are allowed:
 *
 *   required in every version:            {@code @OBPRequired}
 *   required in the versions listed:      {@code @OBPRequired(Array("OBPv3.0.0", "OBPv4.0.0"))}
 *   required in every version but these:  {@code @OBPRequired(value = Array("allVersion"), exclude = Array("OBPv3.0.0"))}
 *
 * This is a Java annotation kept at run time, so that it can be read through Java reflection.
 * Scala's own runtime reflection does not see the annotations of a class compiled by Scala 3.
 * RequiredFieldValidation reads it.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER})
public @interface OBPRequired {
    /** The versions in which the value is required. */
    String[] value() default {"allVersion"};

    /** The versions in which it is not, when value is "allVersion". */
    String[] exclude() default {};
}

package com.konfigyr.pattern;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.*;

/**
 * Marks a String field/parameter as a user-supplied regular expression that must be
 * validated before use.
 * <p>
 * The value is valid when it compiles with {@link PatternMatcher#compile(String)}.
 * Invalid syntax, lookarounds, backreferences, patterns that are too long and patterns
 * that are too complex are rejected.
 * <p>
 * A {@code null} or blank value is valid, use {@code @NotNull} or {@code @NotBlank} to reject it.
 *
 * @author Vladimir Spasic
 * @since 1.0
 */
@Inherited
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = PatternMatcherValidator.class)
@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.ANNOTATION_TYPE })
public @interface ValidPatternMatcher {

	String message() default "invalid or unsafe regular expression";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

}

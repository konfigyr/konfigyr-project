package com.konfigyr.pattern;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/**
 * Bean Validation constraint validator for {@link ValidPatternMatcher}.
 * <p>
 * The value is valid when it is {@code null} or blank, or when it can be compiled by {@link PatternMatcher}.
 *
 * @author Vladimir Spasic
 * @since 1.0
 */
@NullMarked
public final class PatternMatcherValidator implements ConstraintValidator<ValidPatternMatcher, String> {

	@Override
	public boolean isValid(@Nullable String value, ConstraintValidatorContext context) {
		if (value == null || value.isBlank()) {
			return true;
		}

		try {
			PatternMatcher.compile(value);
		} catch (IllegalArgumentException | StackOverflowError e) {
			return false;
		}

		return true;
	}
}

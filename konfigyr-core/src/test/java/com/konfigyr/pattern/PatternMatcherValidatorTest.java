package com.konfigyr.pattern;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.assertj.core.api.IterableAssert;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIterable;

class PatternMatcherValidatorTest {

	@Test
	@DisplayName("Blank value passes; blank reporting is left to @NotBlank")
	void blankValuePasses() {
		assertValidationResult(new Request(" "))
				.isEmpty();
	}

	@Test
	@DisplayName("Valid pattern passes validation")
	void validPatternPasses() {
		assertValidationResult(new Request("^(admin|editor)$"))
				.isEmpty();
	}

	@Test
	@DisplayName("Null value passes; null reporting is left to @NotNull/@NotBlank")
	void nullValuePasses() {
		assertValidationResult(new Request(null))
				.isEmpty();
	}

	@Test
	@DisplayName("Pattern longer than the annotation's maxLength is rejected")
	void tooLongPatternRejected() {
		assertValidationResult(new Request("a".repeat(257)))
				.satisfiesExactly(assertConstraintViolation());
	}

	@Test
	@DisplayName("Pattern can be combined with different validation annotations")
	void aggregateValidationsRejected() {
		assertValidationResult(new AggregateRequest(null))
				.extracting(ConstraintViolation::getMessage)
				.containsExactly("must not be blank");

		assertValidationResult(new AggregateRequest("  "))
				.extracting(ConstraintViolation::getMessage)
				.containsExactlyInAnyOrder(
						"must not be blank",
						"size must be between 6 and 12"
				);

		assertValidationResult(new AggregateRequest("abc"))
				.extracting(ConstraintViolation::getMessage)
				.containsExactly("size must be between 6 and 12");

		assertValidationResult(new AggregateRequest("a".repeat(16)))
				.extracting(ConstraintViolation::getMessage)
				.containsExactly("size must be between 6 and 12");
	}

	@Test
	@DisplayName("Pattern should be used with annotation groups")
	void validationGroup() {
		final var pattern = "(?=invalid)";

		assertValidationResult(new GroupedRequest(pattern))
				.isEmpty();

		assertValidationResult(new GroupedRequest(pattern), ValidationGroup.class)
				.satisfiesExactly(assertConstraintViolation());
	}

	@ValueSource(strings = { "(unclosed", "(?=admin)", "(a)\\1" })
	@ParameterizedTest(name = "invalid pattern: {0}")
	@DisplayName("Invalid or unsupported patterns are rejected")
	void unsupportedSyntaxRejected(String pattern) {
		assertValidationResult(new Request(pattern))
				.satisfiesExactlyInAnyOrder(assertConstraintViolation());
	}

	static IterableAssert<ConstraintViolation<?>> assertValidationResult(Object request, Class<?>... groups) {
		try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
			return assertThatIterable(factory.getValidator().validate(request, groups));
		}
	}

	static Consumer<ConstraintViolation<?>> assertConstraintViolation() {
		return violation -> {
			assertThat(violation.getConstraintDescriptor().getAnnotation())
					.isInstanceOf(ValidPatternMatcher.class);

			assertThat(violation.getConstraintDescriptor().getConstraintValidatorClasses())
					.first(InstanceOfAssertFactories.CLASS)
					.isEqualTo(PatternMatcherValidator.class);

			assertThat(violation.getMessage())
					.isEqualTo("invalid or unsafe regular expression");
		};
	}

	interface ValidationGroup {
	}

	record Request(@ValidPatternMatcher String pattern) {
	}

	record AggregateRequest(@ValidPatternMatcher @NotBlank @Size(min = 6, max = 12) String pattern) {
	}

	record GroupedRequest(@ValidPatternMatcher(groups = ValidationGroup.class) String pattern) {
	}

}

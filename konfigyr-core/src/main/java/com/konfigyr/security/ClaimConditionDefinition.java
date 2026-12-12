package com.konfigyr.security;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.konfigyr.pattern.ValidPatternMatcher;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.io.Serializable;
import java.lang.annotation.*;
import java.util.List;
import java.util.Objects;

/**
 * The transport and storage representation of a {@link ClaimCondition}.
 * <p>
 * A definition doesn't enforce any invariant when it is created, it only describes the condition.
 * Its constraints are checked with Bean Validation, so the violations are reported per field.
 * Use {@link #toCondition()} to create the {@link ClaimCondition} from a valid definition.
 * <p>
 * The JSON representation contains the {@code type} property that is either {@code value},
 * {@code pattern} or {@code composite}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see ClaimCondition
 */
@NullMarked
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
		@JsonSubTypes.Type(value = ClaimConditionDefinition.Value.class, name = "value"),
		@JsonSubTypes.Type(value = ClaimConditionDefinition.Pattern.class, name = "pattern"),
		@JsonSubTypes.Type(value = ClaimConditionDefinition.Composite.class, name = "composite")
})
public sealed interface ClaimConditionDefinition extends Serializable {

	/**
	 * Returns the path of the claim that the condition applies to.
	 *
	 * @return the claim path
	 */
	String claim();

	/**
	 * Creates the {@link ClaimCondition} that this definition describes.
	 * <p>
	 * The definition should be validated before it is converted.
	 *
	 * @return the claim condition, never {@literal null}
	 * @throws IllegalArgumentException when the definition is not valid
	 */
	ClaimCondition toCondition();

	/**
	 * Creates the definition of the given claim condition.
	 *
	 * @param condition the claim condition, can't be {@literal null}
	 * @return the claim condition definition, never {@literal null}
	 * @throws IllegalArgumentException when the type of the condition is not supported
	 */
	static ClaimConditionDefinition of(ClaimCondition condition) {
		return switch (condition) {
			case ValueClaimCondition value -> new Value(value.claim(), value.value());
			case PatternClaimCondition pattern -> new Pattern(pattern.claim(), pattern.pattern());
			case CompositeClaimCondition composite -> new Composite(
					composite.operator(),
					composite.claim(),
					composite.conditions().stream().map(ClaimConditionDefinition::simple).toList()
			);
			default -> throw new IllegalArgumentException("Unsupported claim condition: " + condition);
		};
	}

	private static Simple simple(ClaimCondition condition) {
		if (of(condition) instanceof Simple simple) {
			return simple;
		}

		throw new IllegalArgumentException("Claim condition can't be combined by a composite: " + condition);
	}

	/**
	 * A definition of a condition that can be combined by a {@link Composite} definition.
	 */
	sealed interface Simple extends ClaimConditionDefinition permits Value, Pattern {
	}

	/**
	 * The definition of a {@link ValueClaimCondition}.
	 *
	 * @param claim the path of the claim that must be equal to the value
	 * @param value the expected claim value
	 */
	record Value(@ValidClaimPath String claim, @NotBlank String value) implements Simple {

		@Override
		public ClaimCondition toCondition() {
			return new ValueClaimCondition(claim, value);
		}

	}

	/**
	 * The definition of a {@link PatternClaimCondition}.
	 *
	 * @param claim   the path of the claim that must match the pattern
	 * @param pattern the regular expression that the claim value must match
	 */
	record Pattern(@ValidClaimPath String claim, @NotBlank @ValidPatternMatcher String pattern) implements Simple {

		@Override
		public ClaimCondition toCondition() {
			return new PatternClaimCondition(claim, pattern);
		}

	}

	/**
	 * The definition of a {@link CompositeClaimCondition}.
	 *
	 * @param operator   the way that the conditions are combined
	 * @param claim      the path of the claim that all the conditions apply to
	 * @param conditions the combined conditions, at least one and at most
	 *                   {@value CompositeClaimCondition#MAX_CONDITIONS}
	 */
	@UniqueCompositeClaim
	record Composite(
			@NotNull CompositeClaimCondition.Operator operator,
			@ValidClaimPath String claim,
			@NotEmpty @Size(max = CompositeClaimCondition.MAX_CONDITIONS) List<@NotNull @Valid Simple> conditions
	) implements ClaimConditionDefinition {

		@Override
		public ClaimCondition toCondition() {
			return new CompositeClaimCondition(
					operator, claim, conditions.stream().map(Simple::toCondition).toList()
			);
		}

	}

	/**
	 * Marks a String field or parameter as the path of a claim that is used by a {@link ClaimCondition}.
	 * <p>
	 * The claim path must not be blank and must not be one of the
	 * {@link ClaimCondition#RESERVED_CLAIMS reserved claims}. A {@code null} value is valid by this
	 * constraint, the {@link NotBlank} constraint that it is composed of rejects it.
	 *
	 * @see ClaimCondition#assertValidClaimPath(String)
	 */
	@NotBlank
	@Documented
	@Retention(RetentionPolicy.RUNTIME)
	@Constraint(validatedBy = ClaimPathValidator.class)
	@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.ANNOTATION_TYPE })
	@interface ValidClaimPath {

		String message() default "claim is reserved and can't be used in a claim condition";

		Class<?>[] groups() default {};

		Class<? extends Payload>[] payload() default {};

	}

	/**
	 * Constraint validator for {@link ValidClaimPath}.
	 * <p>
	 * The value is valid when it is not one of the {@link ClaimCondition#RESERVED_CLAIMS reserved claims}.
	 */
	final class ClaimPathValidator implements ConstraintValidator<ValidClaimPath, String> {

		@Override
		public boolean isValid(@Nullable String value, ConstraintValidatorContext context) {
			return value == null || !ClaimCondition.RESERVED_CLAIMS.contains(value);
		}

	}

	/**
	 * Marks a {@link Composite} definition whose conditions must all apply to the same claim as the composite.
	 * <p>
	 * The violation is reported on the {@code conditions} property.
	 */
	@Documented
	@Retention(RetentionPolicy.RUNTIME)
	@Constraint(validatedBy = UniqueCompositeClaimValidator.class)
	@Target({ ElementType.TYPE, ElementType.ANNOTATION_TYPE })
	@interface UniqueCompositeClaim {

		String message() default "conditions must apply to the same claim as the composite condition";

		Class<?>[] groups() default {};

		Class<? extends Payload>[] payload() default {};

	}

	/**
	 * Constraint validator for {@link UniqueCompositeClaim}.
	 * <p>
	 * Missing claims, conditions and condition elements are valid, as they are reported by their own constraints.
	 */
	final class UniqueCompositeClaimValidator implements ConstraintValidator<UniqueCompositeClaim, Composite> {

		@Override
		public boolean isValid(@Nullable Composite value, ConstraintValidatorContext context) {
			if (value == null || value.claim() == null || value.conditions() == null) {
				return true;
			}

			final boolean valid = value.conditions().stream()
					.filter(Objects::nonNull)
					.allMatch(condition -> value.claim().equals(condition.claim()));

			if (!valid) {
				context.disableDefaultConstraintViolation();
				context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
						.addPropertyNode("conditions")
						.addConstraintViolation();
			}

			return valid;
		}

	}

}

package com.konfigyr.security;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.jmolecules.ddd.annotation.ValueObject;
import org.jspecify.annotations.NullMarked;
import org.springframework.util.Assert;

import java.util.Collection;
import java.util.List;

/**
 * A {@link ClaimCondition} that combines several conditions on the same claim.
 * <p>
 * With the {@link Operator#ALL} operator every condition must be satisfied by the values of the claim, so an
 * array claim must satisfy each of them through one of its elements. With the {@link Operator#ANY} operator
 * one satisfied condition is enough.
 * <p>
 * The composite is flat: it holds only {@link ValueClaimCondition value} and {@link PatternClaimCondition pattern}
 * conditions, and each of them must apply to the claim of the composite.
 *
 * @param operator   the way the conditions are combined
 * @param claim      the path of the claim that all the conditions apply to
 * @param conditions the combined conditions, at least one and at most {@value #MAX_CONDITIONS}
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
@ValueObject
public record CompositeClaimCondition(
		Operator operator,
		String claim,
		List<ClaimCondition> conditions
) implements ClaimCondition {

	/**
	 * The maximum number of conditions that a composite can combine.
	 */
	public static final int MAX_CONDITIONS = 20;

	/**
	 * Creates a new condition.
	 *
	 * @throws IllegalArgumentException when the claim path is blank or reserved, when there are no conditions or
	 * more than {@value #MAX_CONDITIONS}, or when a condition is not a value or pattern condition on the claim
	 */
	public CompositeClaimCondition {
		Assert.notNull(operator, "Composite claim condition operator must not be null");
		ClaimCondition.assertValidClaimPath(claim);
		Assert.notEmpty(conditions, () -> "Composite claim condition '%s' must have a condition".formatted(claim));
		Assert.isTrue(conditions.size() <= MAX_CONDITIONS, () ->
				"Composite claim condition '%s' can't have more than %d conditions".formatted(claim, MAX_CONDITIONS));

		conditions = List.copyOf(conditions);

		for (final ClaimCondition condition : conditions) {
			Assert.isTrue(condition instanceof ValueClaimCondition || condition instanceof PatternClaimCondition,
					() -> "Composite claim condition '%s' can only combine value and pattern conditions".formatted(claim));
			Assert.isTrue(claim.equals(condition.claim()), () ->
					"Composite claim condition '%s' can't combine a condition on '%s'".formatted(claim, condition.claim()));
		}
	}

	@Override
	public boolean matches(Collection<String> values) {
		return switch (operator) {
			case ALL -> conditions.stream().allMatch(condition -> condition.matches(values));
			case ANY -> conditions.stream().anyMatch(condition -> condition.matches(values));
		};
	}

	/**
	 * The way that a {@link CompositeClaimCondition} combines its conditions.
	 */
	public enum Operator {

		/**
		 * Every condition must be satisfied.
		 */
		@JsonProperty("all")
		ALL,

		/**
		 * At least one condition must be satisfied.
		 */
		@JsonProperty("any")
		ANY

	}

}

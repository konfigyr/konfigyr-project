package com.konfigyr.security;

import org.jmolecules.ddd.annotation.ValueObject;
import org.jspecify.annotations.NullMarked;
import org.springframework.util.Assert;

import java.util.Collection;

/**
 * A {@link ClaimCondition} that requires the claim to be equal to an expected value.
 * <p>
 * The comparison is case-sensitive.
 *
 * @param claim the path of the claim that must be equal to the value
 * @param value the expected claim value
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
@ValueObject
public record ValueClaimCondition(String claim, String value) implements ClaimCondition {

	/**
	 * Creates a new condition.
	 *
	 * @throws IllegalArgumentException when the claim path is blank or reserved, or when the value is blank
	 */
	public ValueClaimCondition {
		ClaimCondition.assertValidClaimPath(claim);
		Assert.hasText(value, () -> "Claim condition '%s' must not have a blank value".formatted(claim));
	}

	@Override
	public boolean matches(Collection<String> values) {
		return values.contains(value);
	}

}

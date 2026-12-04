package com.konfigyr.security;

import org.jmolecules.ddd.annotation.ValueObject;
import org.jspecify.annotations.NullMarked;
import org.springframework.util.Assert;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * A {@link ClaimCondition} that requires the claim to match a regular expression.
 * <p>
 * The pattern must match the whole claim value, a partial match is not enough.
 * The matching is case-sensitive unless the pattern turns it off with the {@code (?i)} flag.
 *
 * @param claim   the path of the claim that must match the pattern
 * @param pattern the regular expression that the claim value must match
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
@ValueObject
public record PatternClaimCondition(String claim, String pattern) implements ClaimCondition {

	/**
	 * Creates a new condition.
	 *
	 * @throws IllegalArgumentException when the claim path is blank or reserved, or when the pattern
	 * is blank or not a valid regular expression
	 */
	public PatternClaimCondition {
		ClaimCondition.assertValidClaimPath(claim);
		Assert.hasText(pattern, () -> "Claim condition '%s' must not have a blank pattern".formatted(claim));

		try {
			Pattern.compile(pattern);
		} catch (PatternSyntaxException ex) {
			throw new IllegalArgumentException(
					"Claim condition '%s' has an invalid pattern: %s".formatted(claim, ex.getDescription()), ex
			);
		}
	}

	@Override
	public boolean matches(Object candidate) {
		final String text = ClaimCondition.scalarToText(candidate);
		return text != null && Pattern.matches(pattern, text);
	}

}

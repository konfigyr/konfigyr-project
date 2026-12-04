package com.konfigyr.security;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jmolecules.ddd.annotation.ValueObject;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.util.Assert;

import java.io.Serial;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * A {@link ClaimCondition} that requires the claim to match a regular expression.
 * <p>
 * The pattern must match the whole claim value, a partial match is not enough.
 * The matching is case-sensitive unless the pattern turns it off with the {@code (?i)} flag.
 * <p>
 * The regular expression is compiled once when the condition is created.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
@ValueObject
public final class PatternClaimCondition implements ClaimCondition {

	@Serial
	private static final long serialVersionUID = 5398150382724106432L;

	private final String claim;
	private final Pattern pattern;

	/**
	 * Creates a new condition.
	 *
	 * @param claim   the path of the claim that must match the pattern
	 * @param pattern the regular expression that the claim value must match
	 * @throws IllegalArgumentException when the claim path is blank or reserved, or when the pattern
	 * is blank or not a valid regular expression
	 */
	@JsonCreator
	public PatternClaimCondition(@JsonProperty("claim") String claim, @JsonProperty("pattern") String pattern) {
		ClaimCondition.assertValidClaimPath(claim);
		Assert.hasText(pattern, () -> "Claim condition '%s' must not have a blank pattern".formatted(claim));

		try {
			this.pattern = Pattern.compile(pattern);
		} catch (PatternSyntaxException ex) {
			throw new IllegalArgumentException(
					"Claim condition '%s' has an invalid pattern: %s".formatted(claim, ex.getDescription()), ex
			);
		}

		this.claim = claim;
	}

	@Override
	@JsonProperty("claim")
	public String claim() {
		return claim;
	}

	/**
	 * Returns the regular expression that the claim value must match.
	 *
	 * @return the regular expression, never {@literal null}
	 */
	@JsonProperty("pattern")
	public String pattern() {
		return pattern.pattern();
	}

	@Override
	public boolean matches(Object candidate) {
		final String text = ClaimCondition.scalarToText(candidate);
		return text != null && pattern.matcher(text).matches();
	}

	@Override
	public boolean equals(@Nullable Object obj) {
		return obj == this || (obj instanceof PatternClaimCondition other
				&& claim.equals(other.claim) && pattern().equals(other.pattern()));
	}

	@Override
	public int hashCode() {
		return Objects.hash(claim, pattern());
	}

	@Override
	public String toString() {
		return "PatternClaimCondition[claim=" + claim + ", pattern=" + pattern() + "]";
	}

}

package com.konfigyr.security;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import org.jmolecules.ddd.annotation.ValueObject;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.util.Assert;

import java.io.Serializable;
import java.net.URI;
import java.net.URL;

/**
 * A condition that a claim of a subject token must satisfy.
 * <p>
 * The condition exposes the {@link #claim() path} of the claim it applies to and tests the
 * resolved claim value. It doesn't read the token itself: resolving the claim path, missing
 * claims and array claims are handled by the code that evaluates the condition.
 * <p>
 * Only the {@link ValueClaimCondition} and {@link PatternClaimCondition} implementations are
 * registered for JSON serialization, so only they can be persisted or submitted by clients.
 * Other implementations are meant for conditions that are defined in code.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see ValueClaimCondition
 * @see PatternClaimCondition
 */
@NullMarked
@ValueObject
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
		@JsonSubTypes.Type(value = ValueClaimCondition.class, name = "value"),
		@JsonSubTypes.Type(value = PatternClaimCondition.class, name = "pattern")
})
public interface ClaimCondition extends Serializable {

	/**
	 * Returns the path of the claim that this condition applies to.
	 * <p>
	 * The path is either the name of a claim or a dot-separated path into a nested claim,
	 * for example {@code principal_tags.team}.
	 *
	 * @return the claim path, never {@literal null}
	 */
	String claim();

	/**
	 * Tests the resolved value of the claim.
	 * <p>
	 * Values that are not text, numbers, booleans or URIs never match.
	 *
	 * @param value the resolved claim value, can't be {@literal null}
	 * @return {@literal true} when the value satisfies this condition
	 */
	boolean matches(Object value);

	/**
	 * Asserts that the claim path is not blank and that it is not a reserved claim.
	 * <p>
	 * The {@link TrustedIssuerClaims#RESERVED_CLAIMS reserved claims} are converted to non-text types
	 * by the JWT decoder, so they could never match.
	 *
	 * @param claim the claim path to be checked
	 * @throws IllegalArgumentException when the claim path is blank or reserved
	 */
	static void assertValidClaimPath(@Nullable String claim) {
		Assert.hasText(claim, "Claim condition path must not be blank");
		Assert.isTrue(!TrustedIssuerClaims.RESERVED_CLAIMS.contains(claim),
				() -> "Claim condition '%s' is reserved and can't be used".formatted(claim));
	}

	/**
	 * Converts a scalar claim value to text.
	 *
	 * @param value the resolved claim value
	 * @return the text of a string, number, boolean, {@link URI} or {@link URL} value, or {@literal null}
	 * for any other value
	 */
	static @Nullable String scalarToText(Object value) {
		if (value instanceof CharSequence || value instanceof Number || value instanceof Boolean
				|| value instanceof URI || value instanceof URL) {
			return value.toString();
		}
		return null;
	}

}

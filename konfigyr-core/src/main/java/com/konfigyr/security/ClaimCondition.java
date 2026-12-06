package com.konfigyr.security;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import org.jmolecules.ddd.annotation.ValueObject;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.util.Assert;

import java.io.Serializable;
import java.util.Collection;
import java.util.Set;

/**
 * A condition that a claim of a subject token must satisfy.
 * <p>
 * The condition exposes the {@link #claim() path} of the claim it applies to and tests the
 * text values that the claim carries. It doesn't read the token itself: resolving the claim path,
 * missing claims, array claims and the conversion of claim values to text are handled by the code
 * that evaluates the condition.
 * <p>
 * Only the {@link ValueClaimCondition}, {@link PatternClaimCondition} and {@link CompositeClaimCondition}
 * implementations are registered for JSON serialization, so only they can be persisted or submitted by clients.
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
		@JsonSubTypes.Type(value = PatternClaimCondition.class, name = "pattern"),
		@JsonSubTypes.Type(value = CompositeClaimCondition.class, name = "composite")
})
public interface ClaimCondition extends Serializable {

	/**
	 * Names of the registered JWT claims that can't be used in a claim condition.
	 * <p>
	 * The JWT decoder converts these claims to non-text types before they are validated, and the
	 * issuer, expiration, not-before and issued-at claims are already verified by the default validators.
	 */
	Set<String> RESERVED_CLAIMS = Set.of("iss", "exp", "nbf", "iat");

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
	 * Tests the values that the resolved claim carries.
	 * <p>
	 * A scalar claim carries one value and an array claim carries its scalar elements. Every value
	 * is the text of the claim value, so conditions compare text only.
	 *
	 * @param values the values of the claim, never empty and can't be {@literal null}
	 * @return {@literal true} when the values satisfy this condition
	 */
	boolean matches(Collection<String> values);

	/**
	 * Asserts that the claim path is not blank and that it is not a reserved claim.
	 * <p>
	 * The {@link #RESERVED_CLAIMS reserved claims} are converted to non-text types
	 * by the JWT decoder, so they could never match.
	 *
	 * @param claim the claim path to be checked
	 * @throws IllegalArgumentException when the claim path is blank or reserved
	 */
	static void assertValidClaimPath(@Nullable String claim) {
		Assert.hasText(claim, "Claim condition path must not be blank");
		Assert.isTrue(!RESERVED_CLAIMS.contains(claim),
				() -> "Claim condition '%s' is reserved and can't be used".formatted(claim));
	}

}

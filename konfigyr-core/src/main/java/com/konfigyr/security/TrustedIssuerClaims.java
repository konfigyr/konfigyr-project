package com.konfigyr.security;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import org.jmolecules.ddd.annotation.ValueObject;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.core.ClaimAccessor;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;

/**
 * Immutable value object that holds the custom claim assertions of a trusted issuer.
 * <p>
 * Each entry maps a claim name to the set of values that the claim of a subject token must carry.
 * <p>
 * The value is serialized as a plain JSON object, for example {@code {"groups":["a","b"]}}.
 * Use {@link #of(Map)} or the {@link Builder} to create an instance.
 * <p>
 * The {@link #RESERVED_CLAIMS reserved claims} can't be asserted as they are converted by the JWT
 * decoder before validation and are already verified by the default validators.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
@ValueObject
public final class TrustedIssuerClaims implements ClaimAccessor, Serializable {

	/**
	 * Names of the registered JWT claims that can't be used as custom claim assertions.
	 * <p>
	 * The JWT decoder converts these claims to non-text types before they are validated, and the
	 * issuer, expiration, not-before and issued-at claims are already verified by the default validators.
	 */
	public static final Set<String> RESERVED_CLAIMS = Set.of("iss", "exp", "nbf", "iat");

	private static final TrustedIssuerClaims EMPTY = new TrustedIssuerClaims(Map.of());

	@Serial
	private static final long serialVersionUID = 4017299386161905823L;

	private final Map<String, Set<String>> claims;

	private TrustedIssuerClaims(Map<String, Set<String>> claims) {
		this.claims = claims;
	}

	/**
	 * Returns the claims without any assertion.
	 *
	 * @return empty claims, never {@literal null}
	 */
	public static TrustedIssuerClaims empty() {
		return EMPTY;
	}

	/**
	 * Creates the claims from the given map.
	 *
	 * @param claims claim name to expected values, can't be {@literal null}
	 * @return the claims, never {@literal null}
	 * @throws IllegalArgumentException when a claim name is blank, a claim has no values or a blank value
	 */
	@JsonCreator(mode = JsonCreator.Mode.DELEGATING)
	public static TrustedIssuerClaims of(Map<String, ? extends Collection<String>> claims) {
		return builder().claims(claims).build();
	}

	/**
	 * Creates a new {@link Builder} instance.
	 *
	 * @return claims builder, never {@literal null}
	 */
	public static Builder builder() {
		return new Builder();
	}

	/**
	 * Returns the claim names mapped to the values that the claim must carry.
	 *
	 * @return immutable claim assertions, never {@literal null}
	 */
	@JsonValue
	public Map<String, Set<String>> asMap() {
		return claims;
	}

	/**
	 * Returns whether there are no claim assertions.
	 *
	 * @return {@literal true} when there is nothing to assert
	 */
	public boolean isEmpty() {
		return claims.isEmpty();
	}

	@Override
	public Map<String, Object> getClaims() {
		return Collections.unmodifiableMap(claims);
	}

	/**
	 * Creates the {@link OAuth2TokenValidator} that asserts these claims on a token.
	 * <p>
	 * The token must carry every expected value of each claim: an array claim must contain all of
	 * them and a scalar claim must be equal to the only expected value. A token that doesn't carry
	 * the claim fails the validation. Without any claim assertion the validator always succeeds.
	 *
	 * @param <T> the type of the validated token
	 * @return the claim validator, never {@literal null}
	 * @see ClaimConditionValidator
	 */
	public <T extends ClaimAccessor & OAuth2Token> OAuth2TokenValidator<T> toValidator() {
		final List<ClaimCondition> conditions = new ArrayList<>();

		new TreeMap<>(claims).forEach((claim, values) ->
				values.forEach(value -> conditions.add(new ValueClaimCondition(claim, value))));

		return new ClaimConditionValidator<>(conditions);
	}

	/**
	 * Performs the given action for each claim assertion.
	 * <p>
	 * The action receives the claim name and the immutable set of values that the claim must carry.
	 * <p>
	 * The iteration order is not specified.
	 *
	 * @param action the action to be performed for each claim, can't be {@literal null}
	 */
	public void forEach(BiConsumer<String, Set<String>> action) {
		claims.forEach(action);
	}

	@Override
	public boolean equals(@Nullable Object obj) {
		return obj == this || (obj instanceof TrustedIssuerClaims other && claims.equals(other.claims));
	}

	@Override
	public int hashCode() {
		return claims.hashCode();
	}

	@Override
	public String toString() {
		return "TrustedIssuerClaims" + claims.keySet();
	}

	/**
	 * Fluent builder used to create {@link TrustedIssuerClaims}.
	 * <p>
	 * Every claim assertion is validated and registered by {@link #claim(String, Collection)}, which is
	 * the method that all other builder methods delegate to.
	 */
	public static final class Builder {

		private final Map<String, Set<String>> claims = new HashMap<>();

		private Builder() {
		}

		/**
		 * Registers the expected values for the given claim.
		 *
		 * @param claim claim name
		 * @param values expected claim values
		 * @return this builder
		 * @throws IllegalArgumentException when the claim name is blank or reserved, or when there are no values
		 * or a value is blank
		 */
		public Builder claim(String claim, String... values) {
			return claim(claim, Arrays.asList(values));
		}

		/**
		 * Registers the expected values for the given claim. Previously registered values
		 * of the same claim are replaced.
		 *
		 * @param claim claim name
		 * @param values expected claim values
		 * @return this builder
		 * @throws IllegalArgumentException when the claim name is blank or reserved, or when there are no values
		 * or a value is blank
		 */
		public Builder claim(String claim, @Nullable Collection<String> values) {
			Assert.hasText(claim, "Trusted issuer claim name must not be blank");
			Assert.isTrue(!RESERVED_CLAIMS.contains(claim),
					() -> "Trusted issuer claim '%s' is reserved and can't be asserted".formatted(claim));
			Assert.notEmpty(values, () -> "Trusted issuer claim '%s' must have at least one value".formatted(claim));
			values.forEach(value -> Assert.isTrue(StringUtils.hasText(value),
					() -> "Trusted issuer claim '%s' must not have blank values".formatted(claim)));

			claims.put(claim, Set.copyOf(values));
			return this;
		}

		/**
		 * Replaces all claim assertions with the given map.
		 *
		 * @param claims claim name to expected values, or {@literal null} to clear
		 * @return this builder
		 * @throws IllegalArgumentException when any of the claims is not valid
		 */
		public Builder claims(@Nullable Map<String, ? extends Collection<String>> claims) {
			this.claims.clear();

			if (claims != null) {
				claims.forEach(this::claim);
			}

			return this;
		}

		/**
		 * Creates the {@link TrustedIssuerClaims}, or returns the {@link #empty() empty} instance
		 * when no claim was registered.
		 *
		 * @return the claims, never {@literal null}
		 */
		public TrustedIssuerClaims build() {
			return claims.isEmpty() ? EMPTY : new TrustedIssuerClaims(Map.copyOf(claims));
		}

	}

}

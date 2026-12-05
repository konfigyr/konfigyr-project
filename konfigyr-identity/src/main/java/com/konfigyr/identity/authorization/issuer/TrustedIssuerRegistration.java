package com.konfigyr.identity.authorization.issuer;

import com.konfigyr.security.ClaimCondition;
import com.konfigyr.security.TrustedIssuerClaims;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import java.io.Serial;
import java.io.Serializable;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Immutable value object describing an external OIDC identity provider that this
 * authorization server trusts as a source of subject tokens during token exchange.
 * <p>
 * Use {@link #withId(String)} to construct a new registration or {@link #from(TrustedIssuerRegistration)}
 * to produce a modified copy of an existing one.
 *
 * @param id unique identifier for this issuer registration
 * @param issuerUri the OIDC issuer URI; must match the {@code iss} claim of subject
 *                  tokens issued by this provider
 * @param name human-readable display name, used in audit logs and the management UI
 * @param jwksUri explicit JWKS endpoint URI; when {@code null} the authorization server
 *                resolves the endpoint via OIDC discovery ({@code /.well-known/openid-configuration})
 * @param allowedAudiences set of accepted {@code aud} claim values; an empty set
 *                          disables audience validation for this issuer, which is only
 *                          allowed for the built-in issuers
 * @param customClaims claim assertions that subject tokens must satisfy; empty claims disable
 *                     the custom claim validation for this issuer
 * @param conditions conditions that the claims of subject tokens must satisfy in addition to the
 *                   conditions of the OAuth2 client; the built-in issuers define a condition that is
 *                   always satisfied so that clients of those issuers may have no conditions of their own
 * @param maxTokenAge maximum age of a subject token, measured from its {@code iat} claim; when {@code null}
 *                    the age of subject tokens is not limited
 * @param allowedAlgorithms JWS algorithms that subject tokens may be signed with; never empty, the
 *                          built-in issuers and issuers without a setting use {@code RS256}
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
public record TrustedIssuerRegistration(
		String id,
		String issuerUri,
		String name,
		@Nullable String jwksUri,
		Set<String> allowedAudiences,
		TrustedIssuerClaims customClaims,
		List<ClaimCondition> conditions,
		@Nullable Duration maxTokenAge,
		Set<SignatureAlgorithm> allowedAlgorithms
) implements Serializable {

	@Serial
	private static final long serialVersionUID = 102723649959045957L;

	public TrustedIssuerRegistration {
		Assert.hasText(id, "Trusted issuer registration identifier must not be blank");
		Assert.hasText(issuerUri, "Trusted issuer URI must not be blank");
		Assert.hasText(name, "Trusted issuer name must not be blank");
		Assert.notNull(customClaims, "Trusted issuer custom claims must not be null");
		allowedAudiences = Set.copyOf(allowedAudiences);
		conditions = List.copyOf(conditions);
		Assert.isTrue(maxTokenAge == null || maxTokenAge.isPositive(),
				"Trusted issuer maximum token age must be positive");
		Assert.notEmpty(allowedAlgorithms, "Trusted issuer allowed algorithms must not be empty");
		allowedAlgorithms = Set.copyOf(allowedAlgorithms);
	}

	/**
	 * Creates a new {@link Builder} initialized with the given registration identifier.
	 *
	 * @param id the unique identifier for the registration, e.g. {@code "github-actions"}
	 * @return a new {@link Builder}
	 */
	public static Builder withId(String id) {
		return new Builder(id);
	}

	/**
	 * Creates a new {@link Builder} pre-populated from an existing registration. Useful
	 * for producing a modified copy without altering the original.
	 *
	 * @param registration the registration to copy from, must not be {@code null}
	 * @return a new {@link Builder} pre-populated with all fields from {@code registration}
	 */
	public static Builder from(TrustedIssuerRegistration registration) {
		Assert.notNull(registration, "TrustedIssuerRegistration must not be null");
		return new Builder(registration.id())
				.issuerUri(registration.issuerUri())
				.name(registration.name())
				.jwksUri(registration.jwksUri())
				.allowedAudiences(registration.allowedAudiences())
				.customClaims(registration.customClaims())
				.conditions(registration.conditions())
				.maxTokenAge(registration.maxTokenAge())
				.allowedAlgorithms(registration.allowedAlgorithms());
	}

	/**
	 * Builder for {@link TrustedIssuerRegistration}.
	 * <p>
	 * Create an instance via {@link TrustedIssuerRegistration#withId(String)} for a new
	 * registration or via {@link TrustedIssuerRegistration#from(TrustedIssuerRegistration)}
	 * to produce a modified copy of an existing one.
	 */
	public static final class Builder {

		private final String id;
		@Nullable private String issuerUri;
		@Nullable private String name;
		@Nullable private String jwksUri;
		@Nullable private TrustedIssuerClaims customClaims;
		private final Set<String> allowedAudiences = new HashSet<>();
		private final List<ClaimCondition> conditions = new ArrayList<>();
		@Nullable private Duration maxTokenAge;
		private final Set<SignatureAlgorithm> allowedAlgorithms = EnumSet.noneOf(SignatureAlgorithm.class);

		private Builder(String id) {
			Assert.hasText(id, "Trusted issuer registration identifier must not be blank");
			this.id = id;
		}

		/**
		 * Sets the OIDC issuer URI. Must match the {@code iss} claim of tokens issued
		 * by this provider.
		 *
		 * @param issuerUri the issuer URI, must not be blank
		 * @return this builder
		 */
		public Builder issuerUri(String issuerUri) {
			this.issuerUri = issuerUri;
			return this;
		}

		/**
		 * Sets the human-readable display name for this registration.
		 *
		 * @param name the display name, must not be blank
		 * @return this builder
		 */
		public Builder name(String name) {
			this.name = name;
			return this;
		}

		/**
		 * Sets the explicit JWKS endpoint URI. When not set or set to {@code null}, the
		 * endpoint is resolved via OIDC discovery at runtime.
		 *
		 * @param jwksUri the JWKS endpoint URI, or {@code null} to rely on discovery
		 * @return this builder
		 */
		public Builder jwksUri(@Nullable String jwksUri) {
			this.jwksUri = jwksUri;
			return this;
		}

		/**
		 * Adds a single accepted {@code aud} claim value. May be called multiple times
		 * to accumulate more than one audience.
		 *
		 * @param audience the audience value to be accepted
		 * @return this builder
		 */
		public Builder allowedAudience(@Nullable String audience) {
			if (StringUtils.hasText(audience)) {
				this.allowedAudiences.add(audience);
			}
			return this;
		}

		/**
		 * Adds all the given {@code aud} claim values to the accepted set.
		 *
		 * @param audiences the audience values to accept
		 * @return this builder
		 */
		public Builder allowedAudiences(String @Nullable... audiences) {
			return audiences == null ? this : allowedAudiences(Arrays.asList(audiences));
		}

		/**
		 * Adds all the given {@code aud} claim values to the accepted set.
		 *
		 * @param audiences the audience values to accept
		 * @return this builder
		 */
		public Builder allowedAudiences(@Nullable Collection<String> audiences) {
			if (audiences != null) {
				audiences.forEach(this::allowedAudience);
			}
			return this;
		}

		/**
		 * Sets the custom claim assertions that subject tokens must satisfy.
		 * <p>
		 * When not set or set to {@code null}, no custom claim assertion is applied.
		 *
		 * @param customClaims the custom claim assertions, or {@code null} to clear
		 * @return this builder
		 */
		public Builder customClaims(@Nullable TrustedIssuerClaims customClaims) {
			this.customClaims = customClaims;
			return this;
		}

		/**
		 * Sets the custom claim assertions from the given claim name to expected values map.
		 * <p>
		 * When {@code null}, no custom claim assertion is applied.
		 *
		 * @param customClaims the claim name to expected values map, or {@code null} to clear
		 * @return this builder
		 * @throws IllegalArgumentException if any of the claim assertions is not valid
		 * @see TrustedIssuerClaims#of(Map)
		 */
		public Builder customClaims(@Nullable Map<String, ? extends Collection<String>> customClaims) {
			return customClaims(customClaims == null ? null : TrustedIssuerClaims.of(customClaims));
		}

		/**
		 * Adds a single condition that the claims of subject tokens must satisfy. May be called
		 * multiple times to accumulate more than one condition.
		 *
		 * @param condition the condition to be added, must not be {@code null}
		 * @return this builder
		 */
		public Builder condition(ClaimCondition condition) {
			Assert.notNull(condition, "Trusted issuer condition must not be null");
			this.conditions.add(condition);
			return this;
		}

		/**
		 * Adds all the given conditions that the claims of subject tokens must satisfy.
		 *
		 * @param conditions the conditions to be added, or {@code null} to add none
		 * @return this builder
		 */
		public Builder conditions(@Nullable Collection<? extends ClaimCondition> conditions) {
			if (conditions != null) {
				conditions.forEach(this::condition);
			}
			return this;
		}

		/**
		 * Sets the maximum age of subject tokens, measured from their {@code iat} claim.
		 * <p>
		 * When not set or set to {@code null}, the age of subject tokens is not limited.
		 *
		 * @param maxTokenAge the maximum token age, must be positive, or {@code null} for no limit
		 * @return this builder
		 */
		public Builder maxTokenAge(@Nullable Duration maxTokenAge) {
			this.maxTokenAge = maxTokenAge;
			return this;
		}

		/**
		 * Replaces the JWS algorithms that subject tokens may be signed with.
		 * <p>
		 * When none is specified, only {@link SignatureAlgorithm#RS256} is allowed.
		 *
		 * @param allowedAlgorithms the allowed algorithms, or {@code null} to clear
		 * @return this builder
		 */
		public Builder allowedAlgorithms(@Nullable Collection<SignatureAlgorithm> allowedAlgorithms) {
			this.allowedAlgorithms.clear();
			if (allowedAlgorithms != null) {
				this.allowedAlgorithms.addAll(allowedAlgorithms);
			}
			return this;
		}

		/**
		 * Builds and returns the {@link TrustedIssuerRegistration}.
		 *
		 * @return the registration
		 * @throws IllegalArgumentException if {@code issuerUri} or {@code name} are not set or blank, or if the
		 *         maximum token age is not positive
		 */
		public TrustedIssuerRegistration build() {
			return new TrustedIssuerRegistration(id, issuerUri, name, jwksUri, allowedAudiences,
					customClaims == null ? TrustedIssuerClaims.empty() : customClaims, conditions, maxTokenAge,
					allowedAlgorithms.isEmpty() ? EnumSet.of(SignatureAlgorithm.RS256) : allowedAlgorithms);
		}

	}

}

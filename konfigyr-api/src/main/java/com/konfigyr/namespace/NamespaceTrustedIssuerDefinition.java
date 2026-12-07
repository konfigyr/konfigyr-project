package com.konfigyr.namespace;

import com.konfigyr.security.ClaimConditionDefinition;
import org.jmolecules.ddd.annotation.ValueObject;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.util.Assert;

import java.io.Serial;
import java.io.Serializable;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Value object used to create or update a {@link NamespaceTrustedIssuer} via {@link NamespaceManager}.
 *
 * @param name human-readable display name
 * @param description optional description
 * @param issuerUri OIDC issuer URI; must match the {@code iss} claim of subject tokens
 * @param jwksUri explicit JWKS endpoint; when {@code null}, resolved via OIDC discovery
 * @param allowedAudiences accepted {@code aud} claim values; must contain at least one value
 * @param claimConditions conditions that the claims of subject tokens must satisfy during JWT validation;
 * all of them must be satisfied, can be empty
 * @param maxTokenAge maximum age of subject tokens measured from their {@code iat} claim; must be positive,
 *                    {@code null} for no limit
 * @param allowedAlgorithms JWS algorithms that subject tokens may be signed with; must not be empty
 * @param active whether the trusted issuer is active; when {@code null}, a created issuer is active and an
 *               updated issuer keeps its current state
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@ValueObject
public record NamespaceTrustedIssuerDefinition(
		@NonNull String name,
		@Nullable String description,
		@NonNull String issuerUri,
		@Nullable String jwksUri,
		@NonNull List<String> allowedAudiences,
		@NonNull List<ClaimConditionDefinition> claimConditions,
		@Nullable Duration maxTokenAge,
		@NonNull Set<SignatureAlgorithm> allowedAlgorithms,
		@Nullable Boolean active
) implements Serializable {

	@Serial
	private static final long serialVersionUID = 6623051866107394523L;

	public NamespaceTrustedIssuerDefinition {
		Assert.hasText(name, "NamespaceTrustedIssuerDefinition name must not be blank");
		Assert.hasText(issuerUri, "NamespaceTrustedIssuerDefinition issuer URI must not be blank");
		Assert.notNull(claimConditions, "NamespaceTrustedIssuerDefinition claim conditions must not be null");
		Assert.notEmpty(allowedAudiences, "NamespaceTrustedIssuerDefinition allowed audiences must not be empty");
		Assert.isTrue(maxTokenAge == null || maxTokenAge.isPositive(),
				"NamespaceTrustedIssuerDefinition maximum token age must be positive");
		Assert.notEmpty(allowedAlgorithms, "NamespaceTrustedIssuerDefinition allowed algorithms must not be empty");
		allowedAudiences = List.copyOf(allowedAudiences);
		claimConditions = List.copyOf(claimConditions);
		claimConditions.forEach(ClaimConditionDefinition::toCondition);
		allowedAlgorithms = Collections.unmodifiableSet(EnumSet.copyOf(allowedAlgorithms));
	}

	/**
	 * Creates a new {@link Builder} instance.
	 *
	 * @return builder, never {@literal null}
	 */
	public static Builder builder() {
		return new Builder();
	}

	/**
	 * Fluent builder for {@link NamespaceTrustedIssuerDefinition}.
	 */
	public static final class Builder {

		private String name;
		private String description;
		private String issuerUri;
		private String jwksUri;
		private final List<String> allowedAudiences = new ArrayList<>();
		private final List<ClaimConditionDefinition> claimConditions = new ArrayList<>();
		private Duration maxTokenAge;
		private final Set<SignatureAlgorithm> allowedAlgorithms = EnumSet.noneOf(SignatureAlgorithm.class);
		private Boolean active;

		private Builder() {
		}

		/**
		 * Specify the human-readable display name.
		 *
		 * @param name display name
		 * @return this builder
		 */
		@NonNull
		public Builder name(String name) {
			this.name = name;
			return this;
		}

		/**
		 * Specify the optional description.
		 *
		 * @param description description
		 * @return this builder
		 */
		@NonNull
		public Builder description(@Nullable String description) {
			this.description = description;
			return this;
		}

		/**
		 * Specify the OIDC issuer URI.
		 *
		 * @param issuerUri issuer URI
		 * @return this builder
		 */
		@NonNull
		public Builder issuerUri(String issuerUri) {
			this.issuerUri = issuerUri;
			return this;
		}

		/**
		 * Specify the explicit JWKS endpoint URI. When {@code null}, it is resolved via OIDC discovery.
		 *
		 * @param jwksUri JWKS endpoint URI, or {@code null}
		 * @return this builder
		 */
		@NonNull
		public Builder jwksUri(@Nullable String jwksUri) {
			this.jwksUri = jwksUri;
			return this;
		}

		/**
		 * Adds an accepted {@code aud} claim value.
		 *
		 * @param audience audience value to accept
		 * @return this builder
		 */
		@NonNull
		public Builder allowedAudience(@Nullable String audience) {
			if (audience != null && !audience.isBlank()) {
				this.allowedAudiences.add(audience);
			}
			return this;
		}

		/**
		 * Replaces all accepted {@code aud} claim values with the given collection.
		 * Blank values are ignored.
		 *
		 * @param allowedAudiences accepted audience values, or {@code null} to clear
		 * @return this builder
		 */
		@NonNull
		public Builder allowedAudiences(@Nullable Collection<String> allowedAudiences) {
			this.allowedAudiences.clear();
			if (allowedAudiences != null) {
				allowedAudiences.forEach(this::allowedAudience);
			}
			return this;
		}

		/**
		 * Adds a condition that the claims of subject tokens must satisfy.
		 *
		 * @param condition claim condition, can't be {@literal null}
		 * @return this builder
		 */
		@NonNull
		public Builder claimCondition(ClaimConditionDefinition condition) {
			Assert.notNull(condition, "NamespaceTrustedIssuerDefinition claim condition must not be null");
			this.claimConditions.add(condition);
			return this;
		}

		/**
		 * Replaces all claim conditions with the given ones.
		 *
		 * @param conditions claim conditions, or {@code null} to clear
		 * @return this builder
		 */
		@NonNull
		public Builder claimConditions(@Nullable Collection<? extends ClaimConditionDefinition> conditions) {
			this.claimConditions.clear();

			if (conditions != null) {
				conditions.forEach(this::claimCondition);
			}

			return this;
		}

		/**
		 * Specify the maximum age of subject tokens, measured from their {@code iat} claim.
		 *
		 * @param maxTokenAge maximum token age, must be positive, or {@code null} for no limit
		 * @return this builder
		 */
		@NonNull
		public Builder maxTokenAge(@Nullable Duration maxTokenAge) {
			this.maxTokenAge = maxTokenAge;
			return this;
		}

		/**
		 * Adds the JWS algorithm that subject tokens may be signed with.
		 * <p>
		 * At least one algorithm is required to build the definition.
		 *
		 * @param allowedAlgorithm allowed algorithm, may be {@code null}
		 * @return this builder
		 */
		@NonNull
		public Builder allowedAlgorithm(@Nullable SignatureAlgorithm allowedAlgorithm) {
			if (allowedAlgorithm != null) {
				this.allowedAlgorithms.add(allowedAlgorithm);
			}
			return this;
		}

		/**
		 * Replaces the JWS algorithms that subject tokens may be signed with.
		 * <p>
		 * At least one algorithm is required to build the definition.
		 *
		 * @param allowedAlgorithms allowed algorithms, or {@code null} to clear
		 * @return this builder
		 */
		@NonNull
		public Builder allowedAlgorithms(@Nullable Collection<SignatureAlgorithm> allowedAlgorithms) {
			this.allowedAlgorithms.clear();
			if (allowedAlgorithms != null) {
				this.allowedAlgorithms.addAll(allowedAlgorithms);
			}
			return this;
		}

		/**
		 * Specify whether the trusted issuer is active.
		 *
		 * @param active active state, or {@code null} to use the default for the operation
		 * @return this builder
		 */
		@NonNull
		public Builder active(@Nullable Boolean active) {
			this.active = active;
			return this;
		}

		/**
		 * Builds a {@link NamespaceTrustedIssuerDefinition}.
		 *
		 * @return definition, never {@literal null}
		 * @throws IllegalArgumentException when required fields are missing or invalid
		 */
		@NonNull
		public NamespaceTrustedIssuerDefinition build() {
			return new NamespaceTrustedIssuerDefinition(name, description, issuerUri, jwksUri,
					allowedAudiences, claimConditions, maxTokenAge, allowedAlgorithms, active);
		}

	}

}

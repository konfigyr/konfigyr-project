package com.konfigyr.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class TrustedIssuerClaimsTest {

	final JsonMapper mapper = JsonMapper.builder().build();

	@Test
	@DisplayName("should create claims with several values")
	void shouldCreateClaims() {
		final var claims = TrustedIssuerClaims.of(Map.of("groups", List.of("a", "b", "a"), "env", Set.of("prod")));

		assertThat(claims.isEmpty()).isFalse();
		assertThat(claims.asMap())
				.containsEntry("groups", Set.of("a", "b"))
				.containsEntry("env", Set.of("prod"))
				.hasSize(2);
	}

	@Test
	@DisplayName("should create empty claims")
	void shouldCreateEmptyClaims() {
		assertThat(TrustedIssuerClaims.empty().isEmpty()).isTrue();
		assertThat(TrustedIssuerClaims.of(Map.of())).isEqualTo(TrustedIssuerClaims.empty());
	}

	@Test
	@DisplayName("should not allow modification of the claims")
	void shouldBeImmutable() {
		final var claims = TrustedIssuerClaims.of(Map.of("groups", Set.of("a")));

		assertThatExceptionOfType(UnsupportedOperationException.class)
				.isThrownBy(() -> claims.asMap().put("other", Set.of("b")));
	}

	@Test
	@DisplayName("should reject blank claim names, missing values and blank values")
	void shouldRejectInvalidClaims() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> TrustedIssuerClaims.of(Map.of(" ", Set.of("a"))));

		assertThatIllegalArgumentException()
				.isThrownBy(() -> TrustedIssuerClaims.of(Map.of("groups", Set.of())));

		assertThatIllegalArgumentException()
				.isThrownBy(() -> TrustedIssuerClaims.of(Map.of("groups", Set.of(" "))));
	}

	@Test
	@DisplayName("should validate claims when they are registered with the builder")
	void shouldValidateBuilderClaims() {
		final var builder = TrustedIssuerClaims.builder();

		assertThatIllegalArgumentException().isThrownBy(() -> builder.claim(" ", "a"));
		assertThatIllegalArgumentException().isThrownBy(() -> builder.claim("groups"));
		assertThatIllegalArgumentException().isThrownBy(() -> builder.claim("groups", " "));
		assertThatIllegalArgumentException().isThrownBy(() -> builder.claim("groups", (Collection<String>) null));
		assertThatIllegalArgumentException().isThrownBy(() -> builder.claims(Map.of("groups", Set.of())));

		assertThat(builder.build()).isEqualTo(TrustedIssuerClaims.empty());
	}

	@Test
	@DisplayName("should reject reserved claim names")
	void shouldRejectReservedClaims() {
		assertThat(TrustedIssuerClaims.RESERVED_CLAIMS).containsExactlyInAnyOrder("iss", "exp", "nbf", "iat");

		TrustedIssuerClaims.RESERVED_CLAIMS.forEach(claim -> {
			assertThatIllegalArgumentException()
					.isThrownBy(() -> TrustedIssuerClaims.builder().claim(claim, "value"))
					.withMessageContaining(claim);

			assertThatIllegalArgumentException()
					.isThrownBy(() -> TrustedIssuerClaims.of(Map.of(claim, Set.of("value"))));
		});
	}

	@Test
	@DisplayName("should replace the values of a claim registered twice and clear with null")
	void shouldReplaceBuilderClaims() {
		final var builder = TrustedIssuerClaims.builder()
				.claim("groups", "a")
				.claim("groups", "b", "c");

		assertThat(builder.build().asMap()).containsOnlyKeys("groups")
				.containsEntry("groups", Set.of("b", "c"));

		assertThat(builder.claims(null).build()).isEqualTo(TrustedIssuerClaims.empty());
	}

	@Test
	@DisplayName("should serialize claims as a plain JSON object")
	void shouldSerialize() {
		assertThat(mapper.writeValueAsString(TrustedIssuerClaims.of(Map.of("groups", Set.of("a")))))
				.isEqualTo("{\"groups\":[\"a\"]}");

		assertThat(mapper.writeValueAsString(TrustedIssuerClaims.empty()))
				.isEqualTo("{}");
	}

	@Test
	@DisplayName("should deserialize claims from a plain JSON object")
	void shouldDeserialize() {
		assertThat(mapper.readValue("{\"groups\":[\"a\",\"b\"]}", TrustedIssuerClaims.class).asMap())
				.containsOnlyKeys("groups")
				.containsEntry("groups", Set.of("a", "b"));

		assertThat(mapper.readValue("{}", TrustedIssuerClaims.class))
				.isEqualTo(TrustedIssuerClaims.empty());
	}

	@Test
	@DisplayName("should create a validator that succeeds when the token carries all the expected values")
	void shouldValidateTokenThatCarriesAllValues() {
		final var validator = TrustedIssuerClaims.of(Map.of("groups", List.of("a", "b"), "env", List.of("prod")))
				.<OidcIdToken>toValidator();

		assertThat(validator.validate(token(Map.of("groups", List.of("a", "b", "c"), "env", "prod"))).hasErrors())
				.isFalse();
	}

	@Test
	@DisplayName("should create a validator that fails when the token misses an expected value")
	void shouldNotValidateTokenThatMissesValue() {
		final var validator = TrustedIssuerClaims.of(Map.of("groups", List.of("a", "b")))
				.<OidcIdToken>toValidator();

		final var result = validator.validate(token(Map.of("groups", List.of("a"))));

		assertThat(result.hasErrors()).isTrue();
		assertThat(result.getErrors()).singleElement().satisfies(error -> {
			assertThat(error.getErrorCode()).isEqualTo(OAuth2ErrorCodes.INVALID_REQUEST);
			assertThat(error.getDescription()).contains("'groups'");
		});
	}

	@Test
	@DisplayName("should create a validator that fails when the token does not carry the claim")
	void shouldNotValidateTokenWithoutClaim() {
		final var validator = TrustedIssuerClaims.of(Map.of("env", List.of("prod")))
				.<OidcIdToken>toValidator();

		assertThat(validator.validate(token(Map.of("sub", "subject"))).hasErrors()).isTrue();
	}

	@Test
	@DisplayName("should create a validator that fails when a scalar claim has several expected values")
	void shouldNotValidateScalarClaimWithSeveralValues() {
		final var validator = TrustedIssuerClaims.of(Map.of("env", List.of("prod", "staging")))
				.<OidcIdToken>toValidator();

		assertThat(validator.validate(token(Map.of("env", "prod"))).hasErrors()).isTrue();
	}

	@Test
	@DisplayName("should create a validator that always succeeds without claim assertions")
	void shouldAlwaysValidateWithoutClaims() {
		assertThat(TrustedIssuerClaims.empty().<OidcIdToken>toValidator()
				.validate(token(Map.of("sub", "subject"))).hasErrors()).isFalse();
	}

	private static OidcIdToken token(Map<String, Object> claims) {
		return new OidcIdToken("token", Instant.now(), Instant.now().plusSeconds(60), claims);
	}

}

package com.konfigyr.identity.authorization.issuer;

import com.konfigyr.entity.EntityId;
import com.konfigyr.identity.AbstractIntegrationTest;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class NamespaceTrustedIssuerRepositoryTest extends AbstractIntegrationTest {

	static final EntityId KONFIGYR_NAMESPACE = EntityId.from(2L);
	static final EntityId PERSONAL_NAMESPACE = EntityId.from(1L);

	@Autowired
	DSLContext context;

	NamespaceTrustedIssuerRepository repository;

	@BeforeEach
	void setup() {
		repository = new NamespaceTrustedIssuerRepository(context, JsonMapper.shared());
	}

	@Test
	@DisplayName("should resolve active namespace issuer by namespace and issuer URI")
	void shouldResolveActiveIssuer() {
		final var registration = repository.lookup(KONFIGYR_NAMESPACE, "https://ci.konfigyr.com");

		assertThat(registration)
				.isNotNull()
				.returns("Konfigyr CI", TrustedIssuerRegistration::name)
				.returns("https://ci.konfigyr.com", TrustedIssuerRegistration::issuerUri)
				.returns("https://ci.konfigyr.com/jwks.json", TrustedIssuerRegistration::jwksUri)
				.satisfies(it -> assertThat(it.allowedAudiences())
						.containsExactly("konfigyr-api")
				)
				.satisfies(it -> assertThat(it.customClaims().asMap())
						.containsOnlyKeys("environment")
						.containsEntry("environment", Set.of("production"))
				);
	}

	@Test
	@DisplayName("should resolve the maximum token age of the issuer")
	void shouldResolveMaxTokenAge() {
		assertThat(repository.lookup(KONFIGYR_NAMESPACE, "https://ci.konfigyr.com"))
				.isNotNull()
				.returns(Duration.ofHours(24), TrustedIssuerRegistration::maxTokenAge);
	}

	@Test
	@DisplayName("should resolve issuer without a maximum token age")
	void shouldResolveIssuerWithoutMaxTokenAge() {
		assertThat(repository.lookup(PERSONAL_NAMESPACE, "https://ci.john-doe.example.com"))
				.isNotNull()
				.returns(null, TrustedIssuerRegistration::maxTokenAge);
	}

	@Test
	@DisplayName("should resolve the allowed algorithms of the issuer")
	void shouldResolveAllowedAlgorithms() {
		assertThat(repository.lookup(KONFIGYR_NAMESPACE, "https://ci.konfigyr.com"))
				.isNotNull()
				.satisfies(it -> assertThat(it.allowedAlgorithms())
						.containsExactlyInAnyOrder(SignatureAlgorithm.RS256, SignatureAlgorithm.ES384));

		assertThat(repository.lookup(PERSONAL_NAMESPACE, "https://ci.john-doe.example.com"))
				.isNotNull()
				.satisfies(it -> assertThat(it.allowedAlgorithms()).containsExactly(SignatureAlgorithm.ES384));
	}

	@Test
	@DisplayName("should resolve active namespace issuer with no jwks_uri")
	void shouldResolveIssuerWithoutJwksUri() {
		final var registration = repository.lookup(PERSONAL_NAMESPACE, "https://ci.john-doe.example.com");

		assertThat(registration)
				.isNotNull()
				.returns("Personal CI", TrustedIssuerRegistration::name)
				.returns("https://ci.john-doe.example.com", TrustedIssuerRegistration::issuerUri)
				.returns(null, TrustedIssuerRegistration::jwksUri)
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("konfigyr-api"))
				.satisfies(it -> assertThat(it.customClaims().isEmpty()).isTrue())
				.satisfies(it -> assertThat(it.conditions()).isEmpty());
	}

	@Test
	@DisplayName("should reject active namespace issuer that has no allowed audiences")
	void shouldRejectIssuerWithoutAudiences() {
		assertThatExceptionOfType(OAuth2AuthenticationException.class)
				.isThrownBy(() -> repository.lookup(KONFIGYR_NAMESPACE, "https://ci-staging.konfigyr.com"))
				.satisfies(ex -> assertThat(ex.getError().getErrorCode()).isEqualTo(OAuth2ErrorCodes.INVALID_CLIENT));
	}

	@Test
	@DisplayName("should return null for inactive issuer")
	void shouldReturnNullForInactiveIssuer() {
		assertThat(repository.lookup(KONFIGYR_NAMESPACE, "https://disabled.konfigyr.com")).isNull();
	}

	@Test
	@DisplayName("should return null when issuer URI does not match any registered issuer")
	void shouldReturnNullForUnknownIssuerUri() {
		assertThat(repository.lookup(KONFIGYR_NAMESPACE, "https://unknown.example.com")).isNull();
	}

	@Test
	@DisplayName("should return null when issuer is registered under a different namespace")
	void shouldReturnNullForWrongNamespace() {
		assertThat(repository.lookup(PERSONAL_NAMESPACE, "https://ci.konfigyr.com")).isNull();
	}

	@Test
	@DisplayName("should resolve issuer registered under a different namespace")
	void shouldResolveIssuerForCorrectNamespace() {
		assertThat(repository.lookup(PERSONAL_NAMESPACE, "https://ci.john-doe.example.com"))
				.isNotNull()
				.returns("Personal CI", TrustedIssuerRegistration::name);
	}

}

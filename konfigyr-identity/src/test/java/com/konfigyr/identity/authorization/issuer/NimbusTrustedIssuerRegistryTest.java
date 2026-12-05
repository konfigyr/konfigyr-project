package com.konfigyr.identity.authorization.issuer;

import com.github.benmanes.caffeine.cache.stats.CacheStats;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.konfigyr.entity.EntityId;
import com.konfigyr.identity.WorkloadIdentityStubs;
import com.konfigyr.identity.authorization.NamespaceClientSettingNames;
import com.konfigyr.security.ClaimCondition;
import com.konfigyr.security.PatternClaimCondition;
import com.konfigyr.security.ValueClaimCondition;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.web.client.RestTemplate;

import java.io.Closeable;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class NimbusTrustedIssuerRegistryTest {

	@RegisterExtension
	static WireMockExtension wiremock = WireMockExtension.newInstance()
			.options(WireMockConfiguration.wireMockConfig().dynamicPort())
			.configureStaticDsl(true)
			.build();

	static final EntityId NAMESPACE = EntityId.from(1L);

	@Mock
	TrustedIssuerRepository repository;

	WorkloadIdentityStubs stubs;
	NimbusTrustedIssuerRegistry registry;

	@BeforeEach
	void setup() {
		stubs = new WorkloadIdentityStubs(wiremock.baseUrl(), "test-oidc-issuer");
		wiremock.addStubMapping(stubs.createMetadataStub());
		wiremock.addStubMapping(stubs.createKeysetStub());

		registry = new NimbusTrustedIssuerRegistry(repository, new RestTemplate(), "expireAfterWrite=1h");
	}

	@Test
	@DisplayName("should return TrustedIssuer containing the resolved registration")
	void returnsIssuerWithMatchingRegistration() {
		final var registration = registration(stubs.keysetUri());
		doReturn(registration).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var issuer = registry.get(client());

		assertThat(issuer)
				.isNotNull()
				.returns(registration, TrustedIssuer::registration);
	}

	@Test
	@DisplayName("should verify a valid JWT when an explicit JWKS URI is configured")
	void verifiesValidTokenWithExplicitJwksUri() {
		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var claims = registry.get(client())
				.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300)));

		assertThat(claims.getSubject()).isEqualTo("repo:acme/api:ref:refs/heads/main");
	}

	@Test
	@DisplayName("should resolve the JWKS URI via OIDC discovery when not explicitly configured")
	void resolvesJwksUriViaOidcDiscovery() {
		doReturn(registration(null)).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var claims = registry.get(client())
				.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300)));

		assertThat(claims.getSubject()).isEqualTo("repo:acme/api:ref:refs/heads/main");
	}

	@Test
	@DisplayName("should reuse the cached JWK source across multiple calls for the same issuer")
	void cachesJwkSourceAcrossCalls() {
		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException().isThrownBy(() -> registry.get(client()));
		assertThatNoException().isThrownBy(() -> registry.get(client()));

		assertThat(registry.sourceCache().stats())
				.returns(1L, CacheStats::loadCount)
				.returns(1L, CacheStats::hitCount);
	}

	@Test
	@DisplayName("should throw invalid_client when no trusted issuer is registered for the namespace and issuer URI")
	void throwsWhenIssuerNotFound() {
		doReturn(null).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatExceptionOfType(OAuth2AuthenticationException.class)
				.isThrownBy(() -> registry.get(client()))
				.extracting(OAuth2AuthenticationException::getError, InstanceOfAssertFactories.type(OAuth2Error.class))
				.returns(OAuth2ErrorCodes.INVALID_CLIENT, OAuth2Error::getErrorCode)
				.returns(
						"Can't find any trusted issuer for this OAuth2 Client that matches this issuer URI: %s".formatted(stubs.issuerUri()),
						OAuth2Error::getDescription
				);
	}

	@Test
	@DisplayName("should throw invalid_client when the client does not specify its namespace")
	void throwsWhenNamespaceMissing() {
		final var client = createClient(ClientSettings.builder()
				.setting(NamespaceClientSettingNames.WORKLOAD_ISSUER_URI, stubs.issuerUri())
				.build());

		assertThatExceptionOfType(OAuth2AuthenticationException.class)
				.isThrownBy(() -> registry.get(client))
				.extracting(OAuth2AuthenticationException::getError, InstanceOfAssertFactories.type(OAuth2Error.class))
				.returns(OAuth2ErrorCodes.INVALID_CLIENT, OAuth2Error::getErrorCode)
				.returns(null, OAuth2Error::getDescription);

		verifyNoInteractions(repository);
	}

	@Test
	@DisplayName("should throw invalid_client when the client does not specify its trusted issuer")
	void throwsWhenIssuerUriMissing() {
		final var client = createClient(ClientSettings.builder()
				.setting(NamespaceClientSettingNames.NAMESPACE, NAMESPACE)
				.build());

		assertThatExceptionOfType(OAuth2AuthenticationException.class)
				.isThrownBy(() -> registry.get(client))
				.extracting(OAuth2AuthenticationException::getError, InstanceOfAssertFactories.type(OAuth2Error.class))
				.returns(OAuth2ErrorCodes.INVALID_CLIENT, OAuth2Error::getErrorCode)
				.returns("Trusted issuer is not specified for this OAuth2 Client", OAuth2Error::getDescription);

		verifyNoInteractions(repository);
	}

	@Test
	@DisplayName("should throw invalid_client when neither the registration nor the client has a condition")
	void throwsWhenThereAreNoConditions() {
		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatExceptionOfType(OAuth2AuthenticationException.class)
				.isThrownBy(() -> registry.get(clientWithConditions()))
				.extracting(OAuth2AuthenticationException::getError, InstanceOfAssertFactories.type(OAuth2Error.class))
				.returns(OAuth2ErrorCodes.INVALID_CLIENT, OAuth2Error::getErrorCode)
				.satisfies(error -> assertThat(error.getDescription())
						.contains("at least one claim condition", stubs.issuerUri()));
	}

	@Test
	@DisplayName("should not require client conditions when the registration has a condition")
	void acceptsRegistrationConditionsWithoutClientConditions() {
		final var registration = TrustedIssuerRegistration.from(registration(stubs.keysetUri()))
				.condition(WellKnownTrustedIssuers.AnySubjectClaimCondition.INSTANCE)
				.build();

		doReturn(registration).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var claims = registry.get(clientWithConditions())
				.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300)));

		assertThat(claims.getSubject()).isEqualTo("repo:acme/api:ref:refs/heads/main");
	}

	@Test
	@DisplayName("should verify a token that satisfies all the conditions of the client")
	void verifiesTokenThatSatisfiesClientConditions() {
		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var claims = registry.get(clientWithConditions(
				new ValueClaimCondition("tid", "72f988bf"),
				new PatternClaimCondition("sub", "repo:acme/.*")
		)).verify(signToken(Map.of("tid", "72f988bf")));

		assertThat(claims.getClaimAsString("tid")).isEqualTo("72f988bf");
	}

	@Test
	@DisplayName("should reject a token that fails a condition of the client with invalid_request")
	void rejectsTokenThatFailsClientCondition() {
		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var issuer = registry.get(clientWithConditions(
				new ValueClaimCondition("tid", "72f988bf"),
				new ValueClaimCondition("oid", "a1b2")
		));
		final var token = signToken(Map.of("tid", "72f988bf", "oid", "other"));

		assertThatExceptionOfType(JwtValidationException.class)
				.isThrownBy(() -> issuer.verify(token))
				.satisfies(ex -> assertThat(ex.getErrors()).singleElement().satisfies(error -> {
					assertThat(error.getErrorCode()).isEqualTo(OAuth2ErrorCodes.INVALID_REQUEST);
					assertThat(error.getDescription()).contains("'oid'").doesNotContain("a1b2");
				}));
	}

	@Test
	@DisplayName("should reject a token that does not match the sub claim condition of the client")
	void rejectsTokenThatFailsSubjectCondition() {
		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var issuer = registry.get(clientWithConditions(new PatternClaimCondition("sub", "repo:acme/.*")));

		assertThatNoException().isThrownBy(() ->
				issuer.verify(signToken("repo:acme/api", Instant.now().plusSeconds(300))));

		final var token = signToken("repo:other/api", Instant.now().plusSeconds(300));

		assertThatExceptionOfType(JwtValidationException.class)
				.isThrownBy(() -> issuer.verify(token))
				.satisfies(ex -> assertThat(ex.getErrors()).singleElement().satisfies(error -> {
					assertThat(error.getErrorCode()).isEqualTo(OAuth2ErrorCodes.INVALID_REQUEST);
					assertThat(error.getDescription()).contains("'sub'");
				}));
	}

	@Test
	@DisplayName("should reject a token that does not carry the claim of a condition of the client")
	void rejectsTokenWithoutConditionClaim() {
		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var issuer = registry.get(clientWithConditions(new ValueClaimCondition("tid", "72f988bf")));
		final var token = signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300));

		assertThatExceptionOfType(JwtValidationException.class)
				.isThrownBy(() -> issuer.verify(token))
				.satisfies(ex -> assertThat(ex.getErrors())
						.extracting(OAuth2Error::getDescription)
						.singleElement(InstanceOfAssertFactories.STRING)
						.contains("'tid'"));
	}

	@Test
	@DisplayName("should throw invalid_client when the OIDC discovery endpoint is unavailable")
	void throwsWhenDiscoveryEndpointUnavailable() {
		wiremock.stubFor(get(urlPathEqualTo(URI.create(stubs.metadataUri()).getPath()))
				.willReturn(serverError()));

		doReturn(registration(null)).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatExceptionOfType(OAuth2AuthenticationException.class)
				.isThrownBy(() -> registry.get(client()))
				.extracting(OAuth2AuthenticationException::getError, InstanceOfAssertFactories.type(OAuth2Error.class))
				.returns(OAuth2ErrorCodes.INVALID_CLIENT, OAuth2Error::getErrorCode);
	}

	@Test
	@DisplayName("should throw when the JWKS endpoint returns an error response during token verification")
	void throwsWhenJwksEndpointFails() {
		wiremock.stubFor(get(urlPathEqualTo(URI.create(stubs.keysetUri()).getPath()))
				.willReturn(serverError()));

		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatExceptionOfType(JwtException.class)
				.isThrownBy(() -> registry.get(client())
						.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300))));
	}

	@Test
	@DisplayName("should reject a JWT whose audience does not match any configured allowed audience")
	void rejectsTokenWithMismatchedAudience() {
		doReturn(registration(stubs.keysetUri(), "konfigyr-api")).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatExceptionOfType(JwtException.class)
				.isThrownBy(() -> registry.get(client())
						.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300), "wrong-audience")));
	}

	@Test
	@DisplayName("should accept a JWT whose audience matches at least one of the configured allowed audiences")
	void acceptsTokenWithMatchingAudience() {
		doReturn(registration(stubs.keysetUri(), "konfigyr-api", "konfigyr-frontend"))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException()
				.isThrownBy(() -> registry.get(client())
						.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300), "konfigyr-api")));
	}

	@Test
	@DisplayName("should reject a JWT whose issuer claim does not match the registered issuer URI")
	void rejectsTokenWithWrongIssuer() {
		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var tokenFromOtherIssuer = new WorkloadIdentityStubs(wiremock.baseUrl(), "other-issuer")
				.issue(new JWTClaimsSet.Builder()
						.subject("repo:acme/api:ref:refs/heads/main")
						.expirationTime(Date.from(Instant.now().plusSeconds(300))));

		assertThatExceptionOfType(JwtException.class)
				.isThrownBy(() -> registry.get(client()).verify(tokenFromOtherIssuer));
	}

	@Test
	@DisplayName("should accept a JWT that carries all configured custom claims")
	void acceptsTokenWithMatchingCustomClaims() {
		doReturn(registrationWithClaims(Map.of("environment", List.of("production"), "org", List.of("konfigyr"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException()
				.isThrownBy(() -> registry.get(client())
						.verify(signToken(Map.of("environment", "production", "org", "konfigyr"))));
	}

	@Test
	@DisplayName("should accept a JWT with an array claim that contains all expected values")
	void acceptsTokenWithArrayClaimContainingAllValues() {
		doReturn(registrationWithClaims(Map.of("groups", List.of("backend", "platform"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException()
				.isThrownBy(() -> registry.get(client())
						.verify(signToken(Map.of("groups", List.of("platform", "ops", "backend")))));
	}

	@Test
	@DisplayName("should accept a JWT when the issuer has no custom claims")
	void acceptsTokenWhenNoCustomClaimsAreConfigured() {
		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException()
				.isThrownBy(() -> registry.get(client())
						.verify(signToken(Map.of("environment", "anything"))));
	}

	@Test
	@DisplayName("should reject a JWT that lacks a configured custom claim")
	void rejectsTokenWithMissingCustomClaim() {
		doReturn(registrationWithClaims(Map.of("environment", List.of("production"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertClaimRejected(signToken(Map.of()), "environment");
	}

	@Test
	@DisplayName("should reject a JWT with a different custom claim value")
	void rejectsTokenWithDifferentCustomClaimValue() {
		doReturn(registrationWithClaims(Map.of("environment", List.of("production"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertClaimRejected(signToken(Map.of("environment", "staging")), "environment");
	}

	@Test
	@DisplayName("should reject a JWT that matches only some of the configured custom claims")
	void rejectsTokenMatchingOnlySomeCustomClaims() {
		doReturn(registrationWithClaims(Map.of("environment", List.of("production"), "org", List.of("konfigyr"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertClaimRejected(signToken(Map.of("environment", "production", "org", "other")), "org");
	}

	@Test
	@DisplayName("should reject a JWT with an array claim that misses one of the expected values")
	void rejectsTokenWithArrayClaimMissingValue() {
		doReturn(registrationWithClaims(Map.of("groups", List.of("backend", "platform"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertClaimRejected(signToken(Map.of("groups", List.of("backend", "ops"))), "groups");
	}

	@Test
	@DisplayName("should reject a JWT with a string claim when several values are expected")
	void rejectsTokenWithStringClaimWhenSeveralValuesAreExpected() {
		doReturn(registrationWithClaims(Map.of("groups", List.of("backend", "platform"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertClaimRejected(signToken(Map.of("groups", "backend")), "groups");
	}

	@Test
	@DisplayName("should reject a JWT with an empty, blank or null custom claim value")
	void rejectsTokenWithEmptyCustomClaimValue() {
		doReturn(registrationWithClaims(Map.of("environment", List.of("production"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var empty = new HashMap<String, Object>();
		empty.put("environment", null);

		assertClaimRejected(signToken(Map.of("environment", "")), "environment");
		assertClaimRejected(signToken(Map.of("environment", " ")), "environment");
		assertClaimRejected(signToken(Map.of("environment", List.of())), "environment");
		assertClaimRejected(signToken(empty), "environment");
	}

	@Test
	@DisplayName("should accept a JWT with a number or boolean claim that matches the expected text value")
	void acceptsTokenWithScalarCustomClaimValue() {
		doReturn(registrationWithClaims(Map.of("level", List.of("1"), "verified", List.of("true"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException()
				.isThrownBy(() -> registry.get(client())
						.verify(signToken(Map.of("level", 1, "verified", true))));
	}

	@Test
	@DisplayName("should accept a JWT with an array claim of scalars that matches the expected text values")
	void acceptsTokenWithScalarArrayCustomClaimValue() {
		doReturn(registrationWithClaims(Map.of("levels", List.of("1", "true", "admin"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException()
				.isThrownBy(() -> registry.get(client())
						.verify(signToken(Map.of("levels", List.of(1, true, "admin", Map.of("a", "b"))))));
	}

	@Test
	@DisplayName("should reject a JWT with a scalar claim that differs from the expected text value")
	void rejectsTokenWithDifferentScalarCustomClaimValue() {
		doReturn(registrationWithClaims(Map.of("level", List.of("1"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertClaimRejected(signToken(Map.of("level", 2)), "level");
		assertClaimRejected(signToken(Map.of("level", true)), "level");
	}

	@Test
	@DisplayName("should reject a JWT with an object claim or an array of objects")
	void rejectsTokenWithUnsupportedCustomClaimType() {
		doReturn(registrationWithClaims(Map.of("environment", List.of("production"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertClaimRejected(signToken(Map.of("environment", Map.of("name", "production"))), "environment");
		assertClaimRejected(signToken(Map.of("environment", List.of(Map.of("name", "production")))), "environment");
	}

	@Test
	@DisplayName("should name the rejected custom claim but not its expected value")
	void doesNotLeakExpectedCustomClaimValue() {
		doReturn(registrationWithClaims(Map.of("environment", List.of("secret-production"))))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatExceptionOfType(JwtValidationException.class)
				.isThrownBy(() -> registry.get(client())
						.verify(signToken(Map.of("environment", "other-value"))))
				.satisfies(ex -> assertThat(ex.getErrors())
						.extracting(OAuth2Error::getDescription)
						.singleElement(InstanceOfAssertFactories.STRING)
						.contains("environment")
						.doesNotContain("secret-production", "other-value"));
	}

	@Test
	@DisplayName("should close the evicted JWK source and rebuild it on the next request")
	void closesJwkSourceOnEvictionAndRebuildsOnNextRequest() {
		final var registration = registration(stubs.keysetUri());
		doReturn(registration).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException().isThrownBy(() -> registry.get(client()));

		final var source = registry.sourceCache().getIfPresent(registration.id());
		assertThat(source).isNotNull().isInstanceOf(Closeable.class);

		// invalidate() schedules the removal; cleanUp() flushes it and fires JWKSourceCloser
		registry.sourceCache().invalidate(registration.id());
		registry.sourceCache().cleanUp();

		assertThat(registry.sourceCache().getIfPresent(registration.id())).isNull();

		registry.get(client());
		assertThat(registry.sourceCache().stats())
				.returns(2L, CacheStats::loadCount);
	}

	@Test
	@DisplayName("should bind JWK source cache metrics to the provided meter registry")
	void bindsCacheMetrics() {
		final var meterRegistry = new SimpleMeterRegistry();

		registry.bindTo(meterRegistry);

		assertThat(meterRegistry.find("cache.gets").meters()).isNotEmpty();
	}

	@Test
	@DisplayName("should reject a JWT that is older than the maximum token age of the issuer")
	void rejectsTokenOlderThanMaxTokenAge() {
		doReturn(registrationWithMaxTokenAge(Duration.ofHours(1))).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertClaimRejected(signTokenIssuedAt(Instant.now().minus(Duration.ofHours(2))), "too old");
	}

	@Test
	@DisplayName("should accept a JWT that is within the maximum token age of the issuer")
	void acceptsTokenWithinMaxTokenAge() {
		doReturn(registrationWithMaxTokenAge(Duration.ofHours(1))).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException().isThrownBy(() -> registry.get(client())
				.verify(signTokenIssuedAt(Instant.now().minus(Duration.ofMinutes(10)))));
	}

	@Test
	@DisplayName("should reject a JWT without the iat claim when the issuer has a maximum token age")
	void rejectsTokenWithoutIssuedAtWhenMaxTokenAgeIsSet() {
		doReturn(registrationWithMaxTokenAge(Duration.ofHours(1))).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertClaimRejected(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300)), "iat");
	}

	@Test
	@DisplayName("should not limit the age of a JWT when the issuer has no maximum token age")
	void doesNotLimitTokenAgeWithoutMaxTokenAge() {
		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException().isThrownBy(() -> registry.get(client())
				.verify(signTokenIssuedAt(Instant.now().minus(Duration.ofDays(30)))));
	}

	@Test
	@DisplayName("should accept an ES384 JWT when the issuer allows ES384")
	void acceptsTokenSignedWithAllowedAlgorithm() {
		useStubsSignedWith(JWSAlgorithm.ES384);
		doReturn(registrationWithAlgorithms(SignatureAlgorithm.ES384)).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException().isThrownBy(() -> registry.get(client())
				.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300))));
	}

	@Test
	@DisplayName("should reject an RS256 JWT when the issuer allows only ES384")
	void rejectsTokenSignedWithAlgorithmThatIsNotAllowed() {
		doReturn(registrationWithAlgorithms(SignatureAlgorithm.ES384)).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatExceptionOfType(JwtException.class)
				.isThrownBy(() -> registry.get(client())
						.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300))));
	}

	@Test
	@DisplayName("should accept an RS256 JWT when the issuer does not specify any algorithm")
	void acceptsRs256TokenByDefault() {
		doReturn(registrationWithAlgorithms()).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException().isThrownBy(() -> registry.get(client())
				.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300))));
	}

	@Test
	@DisplayName("should reject an ES384 JWT when the issuer does not specify any algorithm")
	void rejectsEs384TokenByDefault() {
		useStubsSignedWith(JWSAlgorithm.ES384);
		doReturn(registrationWithAlgorithms()).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatExceptionOfType(JwtException.class)
				.isThrownBy(() -> registry.get(client())
						.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300))));
	}

	@Test
	@DisplayName("should accept an RS256 JWT when the issuer allows several algorithms")
	void acceptsRs256TokenWhenSeveralAlgorithmsAreAllowed() {
		doReturn(registrationWithAlgorithms(SignatureAlgorithm.RS256, SignatureAlgorithm.ES384))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException().isThrownBy(() -> registry.get(client())
				.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300))));
	}

	@Test
	@DisplayName("should accept an ES384 JWT when the issuer allows several algorithms")
	void acceptsEs384TokenWhenSeveralAlgorithmsAreAllowed() {
		useStubsSignedWith(JWSAlgorithm.ES384);
		doReturn(registrationWithAlgorithms(SignatureAlgorithm.RS256, SignatureAlgorithm.ES384))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException().isThrownBy(() -> registry.get(client())
				.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300))));
	}

	@Test
	@DisplayName("should reject an unsigned JWT with the none algorithm")
	void rejectsUnsignedToken() {
		doReturn(registrationWithAlgorithms(SignatureAlgorithm.RS256, SignatureAlgorithm.ES384))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var token = new PlainJWT(claimsBuilder().build()).serialize();

		assertThatExceptionOfType(JwtException.class)
				.isThrownBy(() -> registry.get(client()).verify(token));
	}

	@Test
	@DisplayName("should reject a JWT signed with a symmetric algorithm")
	void rejectsTokenSignedWithSymmetricAlgorithm() throws Exception {
		doReturn(registrationWithAlgorithms(SignatureAlgorithm.RS256, SignatureAlgorithm.ES384))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claimsBuilder().build());
		jwt.sign(new MACSigner(new byte[32]));

		assertThatExceptionOfType(JwtException.class)
				.isThrownBy(() -> registry.get(client()).verify(jwt.serialize()));
	}

	@Test
	@DisplayName("should apply the changed algorithms of the issuer on the next lookup")
	void appliesChangedAlgorithmsOnNextLookup() {
		useStubsSignedWith(JWSAlgorithm.ES384);

		doReturn(registrationWithAlgorithms(SignatureAlgorithm.RS256))
				.doReturn(registrationWithAlgorithms(SignatureAlgorithm.ES384))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		final var token = signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300));

		assertThatExceptionOfType(JwtException.class)
				.isThrownBy(() -> registry.get(client()).verify(token));

		assertThatNoException().isThrownBy(() -> registry.get(client()).verify(token));
	}

	private RegisteredClient client() {
		return clientWithConditions(new PatternClaimCondition("sub", ".*"));
	}

	private RegisteredClient clientWithConditions(ClaimCondition... conditions) {
		final var settings = ClientSettings.builder()
				.setting(NamespaceClientSettingNames.NAMESPACE, NAMESPACE)
				.setting(NamespaceClientSettingNames.WORKLOAD_ISSUER_URI, stubs.issuerUri());

		if (conditions.length > 0) {
			settings.setting(NamespaceClientSettingNames.WORKLOAD_CONDITIONS, List.of(conditions));
		}

		return createClient(settings.build());
	}

	private static RegisteredClient createClient(ClientSettings settings) {
		return RegisteredClient.withId("test-workload-client")
				.clientId("kfg-test-workload-client")
				.clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
				.authorizationGrantType(AuthorizationGrantType.TOKEN_EXCHANGE)
				.clientSettings(settings)
				.build();
	}

	private TrustedIssuerRegistration registration(String jwksUri, String... audiences) {
		return TrustedIssuerRegistration.withId("test-issuer")
				.issuerUri(stubs.issuerUri())
				.name("Test Issuer")
				.jwksUri(jwksUri)
				.allowedAudiences(audiences)
				.build();
	}

	private TrustedIssuerRegistration registrationWithClaims(Map<String, List<String>> customClaims) {
		return TrustedIssuerRegistration.withId("test-issuer")
				.issuerUri(stubs.issuerUri())
				.name("Test Issuer")
				.jwksUri(stubs.keysetUri())
				.customClaims(customClaims)
				.build();
	}

	private void useStubsSignedWith(JWSAlgorithm algorithm) {
		stubs = new WorkloadIdentityStubs(wiremock.baseUrl(), "test-" + algorithm.getName() + "-issuer", algorithm);
		wiremock.addStubMapping(stubs.createMetadataStub());
		wiremock.addStubMapping(stubs.createKeysetStub());
	}

	private TrustedIssuerRegistration registrationWithAlgorithms(SignatureAlgorithm... algorithms) {
		return TrustedIssuerRegistration.withId("test-issuer")
				.issuerUri(stubs.issuerUri())
				.name("Test Issuer")
				.jwksUri(stubs.keysetUri())
				.allowedAlgorithms(Arrays.asList(algorithms))
				.build();
	}

	private JWTClaimsSet.Builder claimsBuilder() {
		return new JWTClaimsSet.Builder()
				.issuer(stubs.issuerUri())
				.subject("repo:acme/api:ref:refs/heads/main")
				.expirationTime(Date.from(Instant.now().plusSeconds(300)));
	}

	private TrustedIssuerRegistration registrationWithMaxTokenAge(Duration maxTokenAge) {
		return TrustedIssuerRegistration.withId("test-issuer")
				.issuerUri(stubs.issuerUri())
				.name("Test Issuer")
				.jwksUri(stubs.keysetUri())
				.maxTokenAge(maxTokenAge)
				.build();
	}

	private String signTokenIssuedAt(Instant issuedAt) {
		return stubs.issue(new JWTClaimsSet.Builder()
				.subject("repo:acme/api:ref:refs/heads/main")
				.issueTime(Date.from(issuedAt))
				.expirationTime(Date.from(Instant.now().plusSeconds(300))));
	}

	private void assertClaimRejected(String token, String claim) {
		assertThatExceptionOfType(JwtValidationException.class)
				.isThrownBy(() -> registry.get(client()).verify(token))
				.satisfies(ex -> assertThat(ex.getErrors())
						.extracting(OAuth2Error::getDescription)
						.singleElement(InstanceOfAssertFactories.STRING)
						.contains(claim));
	}

	private String signToken(Map<String, Object> customClaims) {
		final var claims = new JWTClaimsSet.Builder()
				.subject("repo:acme/api:ref:refs/heads/main")
				.expirationTime(Date.from(Instant.now().plusSeconds(300)));

		customClaims.forEach(claims::claim);

		return stubs.issue(claims);
	}

	private String signToken(String subject, Instant expiry, String... audiences) {
		final var claims = new JWTClaimsSet.Builder()
				.subject(subject)
				.expirationTime(Date.from(expiry));

		if (audiences.length > 0) {
			claims.audience(List.of(audiences));
		}

		return stubs.issue(claims);
	}

}

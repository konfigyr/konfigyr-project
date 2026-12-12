package com.konfigyr.identity.authorization.issuer;

import com.github.benmanes.caffeine.cache.stats.CacheStats;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.konfigyr.entity.EntityId;
import com.konfigyr.http.HttpAutoConfiguration;
import com.konfigyr.identity.WorkloadIdentityStubs;
import com.konfigyr.identity.authorization.NamespaceClientSettingNames;
import com.konfigyr.security.ClaimCondition;
import com.konfigyr.security.CompositeClaimCondition;
import com.konfigyr.security.PatternClaimCondition;
import com.konfigyr.security.ValueClaimCondition;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.hc.client5.http.impl.ChainElement;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.client.autoconfigure.HttpClientAutoConfiguration;
import org.springframework.boot.http.client.autoconfigure.imperative.ImperativeHttpClientAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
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
import org.springframework.web.client.RestClient;

import java.io.Closeable;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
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

		registry = new NimbusTrustedIssuerRegistry(repository, RestClient.create(), "expireAfterWrite=1h");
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
	@DisplayName("should throw invalid_client when the client has no condition")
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
	@DisplayName("should still require a client condition when the issuer has conditions")
	void throwsWhenOnlyTheIssuerHasConditions() {
		doReturn(registrationWithConditions(new PatternClaimCondition("sub", "repo:acme/.*")))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatExceptionOfType(OAuth2AuthenticationException.class)
				.isThrownBy(() -> registry.get(clientWithConditions()))
				.extracting(OAuth2AuthenticationException::getError, InstanceOfAssertFactories.type(OAuth2Error.class))
				.returns(OAuth2ErrorCodes.INVALID_CLIENT, OAuth2Error::getErrorCode)
				.satisfies(error -> assertThat(error.getDescription()).contains("at least one claim condition"));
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
	@DisplayName("should not call the issuer when discovery resolves to an address that is not permitted")
	void refusesDiscoveryOfIssuerWithAddressThatIsNotPermitted() {
		doReturn(registration(null)).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		policedRegistry("konfigyr.http.outbound.schemas=http").run(ctx -> {
			final var policed = registryOf(ctx);

			assertThatExceptionOfType(OAuth2AuthenticationException.class)
					.isThrownBy(() -> policed.get(client()))
					.satisfies(ex -> assertThat(ex.getError().getDescription())
							.contains("Failed to fetch OIDC discovery document"));

			assertThat(wiremock.getAllServeEvents()).isEmpty();
		});
	}

	@Test
	@DisplayName("should not fetch the JWKS from an explicit key URL with an address that is not permitted")
	void refusesKeysetWithAddressThatIsNotPermitted() {
		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		policedRegistry("konfigyr.http.outbound.schemas=http").run(ctx -> {
			final var policed = registryOf(ctx);
			final var token = signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300));

			assertThatExceptionOfType(JwtException.class)
					.isThrownBy(() -> policed.get(client()).verify(token));

			assertThat(wiremock.getAllServeEvents()).isEmpty();
		});
	}

	@Test
	@DisplayName("should not fetch the JWKS from a discovered key URL with a scheme that is not permitted")
	void refusesDiscoveredKeysetWithSchemeThatIsNotPermitted() {
		doReturn(registration(null)).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		policedRegistry("konfigyr.http.outbound.schemas=https").run(ctx -> {
			final var policed = registryOf(ctx);

			assertThatExceptionOfType(OAuth2AuthenticationException.class)
					.isThrownBy(() -> policed.get(client()));

			assertThat(wiremock.getAllServeEvents()).isEmpty();
		});
	}

	@Test
	@DisplayName("should discover the issuer and fetch the JWKS when the policies permit the addresses")
	void discoversIssuerWithAddressThatIsPermitted() {
		doReturn(registration(null)).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		policedRegistry(
				"konfigyr.http.outbound.schemas=http",
				"konfigyr.http.outbound.allowed-addresses=127.0.0.0/8,::1/128"
		).run(ctx -> {
			final var claims = registryOf(ctx).get(client())
					.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300)));

			assertThat(claims.getSubject()).isEqualTo("repo:acme/api:ref:refs/heads/main");
		});
	}

	@Test
	@DisplayName("should not fetch the JWKS when the HTTP client refuses the request")
	void refusesJwksFetchRejectedByHttpClient() {
		final var client = HttpClients.custom()
				.addExecInterceptorBefore(ChainElement.CONNECT.name(), "reject", (request, scope, chain) -> {
					throw new IOException("Request rejected by the outbound policy");
				})
				.build();

		registry = new NimbusTrustedIssuerRegistry(
				repository,
				RestClient.builder().requestFactory(new HttpComponentsClientHttpRequestFactory(client)).build(),
				"expireAfterWrite=1h"
		);

		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatExceptionOfType(JwtException.class)
				.isThrownBy(() -> registry.get(client())
						.verify(signToken("repo:acme/api:ref:refs/heads/main", Instant.now().plusSeconds(300))));

		wiremock.verify(0, getRequestedFor(urlPathEqualTo(URI.create(stubs.keysetUri()).getPath())));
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
	@DisplayName("should accept a JWT that satisfies all the conditions of the issuer")
	void acceptsTokenSatisfyingIssuerConditions() {
		doReturn(registrationWithConditions(
				new ValueClaimCondition("environment", "production"),
				new PatternClaimCondition("principal_tags.team", "back.*")
		)).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException()
				.isThrownBy(() -> registry.get(client()).verify(signToken(Map.of(
						"environment", "production", "principal_tags", Map.of("team", "backend")
				))));
	}

	@Test
	@DisplayName("should accept a JWT when the issuer has no conditions")
	void acceptsTokenWhenNoIssuerConditionsAreConfigured() {
		doReturn(registration(stubs.keysetUri())).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException()
				.isThrownBy(() -> registry.get(client())
						.verify(signToken(Map.of("environment", "anything"))));
	}

	@Test
	@DisplayName("should reject a JWT that fails or lacks a claim of an issuer condition")
	void rejectsTokenFailingIssuerCondition() {
		doReturn(registrationWithConditions(new ValueClaimCondition("environment", "production")))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertClaimRejected(signToken(Map.of("environment", "staging")), "environment");
		assertClaimRejected(signToken(Map.of()), "environment");
	}

	@Test
	@DisplayName("should reject a JWT that fails an issuer condition even when it satisfies the client conditions")
	void rejectsTokenFailingOnlyIssuerCondition() {
		doReturn(registrationWithConditions(new ValueClaimCondition("environment", "production")))
				.when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatExceptionOfType(JwtValidationException.class)
				.isThrownBy(() -> registry.get(clientWithConditions(new PatternClaimCondition("sub", ".*")))
						.verify(signToken(Map.of("environment", "staging"))));
	}

	@Test
	@DisplayName("should require every value of an issuer condition that combines them with ALL")
	void evaluatesCompositeIssuerCondition() {
		doReturn(registrationWithConditions(new CompositeClaimCondition(
				CompositeClaimCondition.Operator.ALL, "groups", List.of(
						new ValueClaimCondition("groups", "backend"),
						new ValueClaimCondition("groups", "platform")
				)
		))).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException()
				.isThrownBy(() -> registry.get(client())
						.verify(signToken(Map.of("groups", List.of("platform", "ops", "backend")))));

		assertClaimRejected(signToken(Map.of("groups", List.of("backend", "ops"))), "groups");
		assertClaimRejected(signToken(Map.of("groups", "backend")), "groups");
	}

	@Test
	@DisplayName("should accept any value of an issuer condition that combines them with ANY")
	void evaluatesAnyCompositeIssuerCondition() {
		doReturn(registrationWithConditions(new CompositeClaimCondition(
				CompositeClaimCondition.Operator.ANY, "namespace_path", List.of(
						new ValueClaimCondition("namespace_path", "acme"),
						new PatternClaimCondition("namespace_path", "platform/.*")
				)
		))).when(repository).lookup(NAMESPACE, stubs.issuerUri());

		assertThatNoException()
				.isThrownBy(() -> registry.get(client()).verify(signToken(Map.of("namespace_path", "acme"))));
		assertThatNoException()
				.isThrownBy(() -> registry.get(client()).verify(signToken(Map.of("namespace_path", "platform/api"))));

		assertClaimRejected(signToken(Map.of("namespace_path", "other")), "namespace_path");
	}

	@Test
	@DisplayName("should name the rejected claim of an issuer condition but not its expected value")
	void doesNotLeakExpectedIssuerConditionValue() {
		doReturn(registrationWithConditions(new ValueClaimCondition("environment", "secret-production")))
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

	private ApplicationContextRunner policedRegistry(String... properties) {
		return new ApplicationContextRunner()
				.withConfiguration(AutoConfigurations.of(
						HttpAutoConfiguration.class,
						HttpClientAutoConfiguration.class,
						ImperativeHttpClientAutoConfiguration.class,
						RestClientAutoConfiguration.class
				))
				.withPropertyValues(properties);
	}

	private NimbusTrustedIssuerRegistry registryOf(ApplicationContext ctx) {
		return new NimbusTrustedIssuerRegistry(repository, ctx.getBean(RestClient.Builder.class).build(), "expireAfterWrite=1h");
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

	private TrustedIssuerRegistration registrationWithConditions(ClaimCondition... conditions) {
		return TrustedIssuerRegistration.withId("test-issuer")
				.issuerUri(stubs.issuerUri())
				.name("Test Issuer")
				.jwksUri(stubs.keysetUri())
				.conditions(List.of(conditions))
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

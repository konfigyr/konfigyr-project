package com.konfigyr.security.ratelimit;

import com.konfigyr.feature.FeatureValue;
import com.konfigyr.namespace.Namespace;
import com.konfigyr.namespace.NamespaceApplication;
import com.konfigyr.namespace.NamespaceApplicationDefinition;
import com.konfigyr.namespace.NamespaceDefinition;
import com.konfigyr.namespace.NamespaceFeatures;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.security.KonfigyrClaimNames;
import com.konfigyr.security.NamespaceClientType;
import com.konfigyr.security.OAuthScope;
import com.konfigyr.security.OAuthScopes;
import com.konfigyr.test.AbstractControllerTest;
import com.konfigyr.test.TestPrincipals;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;

class RateLimitIntegrationTest extends AbstractControllerTest {

	private static final String CLIENT = "kfg-AQEAAAAAAAAAAQAAAABqJTlVR1CkT_FEO73p4fHqlYM";

	@Autowired
	NamespaceManager namespaces;

	@Test
	@Transactional
	@DisplayName("should rate limit the config endpoint of a namespace")
	void shouldRateLimitConfigEndpoint() {
		final Namespace namespace = createNamespace("config-rate-limit", 2);
		final RequestPostProcessor credentials = client(namespace, OAuthScope.READ_PROFILES);

		for (int i = 1; i >= 0; i--) {
			final String remaining = Integer.toString(i);

			mvc.get().uri("/configs/{service}/{profiles}", "unknown-service", "live")
					.with(credentials)
					.exchange()
					.assertThat()
					.satisfies(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(429))
					.headers()
					.hasValue(RateLimitDecision.LIMIT_HEADER, "2")
					.hasValue(RateLimitDecision.REMAINING_HEADER, remaining);
		}

		assertRateLimited(mvc.get().uri("/configs/{service}/{profiles}", "unknown-service", "live")
				.with(credentials)
				.exchange(), "2");
	}

	@Test
	@Transactional
	@DisplayName("should rate limit the REST API endpoints of a namespace")
	void shouldRateLimitApiEndpoints() {
		final Namespace namespace = createNamespace("api-rate-limit", 2);
		final RequestPostProcessor credentials = client(namespace, OAuthScope.READ_NAMESPACES);

		for (int i = 0; i < 2; i++) {
			mvc.get().uri("/namespaces")
					.with(credentials)
					.exchange()
					.assertThat()
					.hasStatusOk()
					.headers()
					.hasValue(RateLimitDecision.LIMIT_HEADER, "2");
		}

		assertRateLimited(mvc.get().uri("/namespaces")
				.with(credentials)
				.exchange(), "2");
	}

	@Test
	@Transactional
	@DisplayName("should rate limit the config endpoint for a Basic authenticated application")
	void shouldRateLimitBasicApplication() {
		final Namespace namespace = createNamespace("basic-rate-limit", 1);
		final NamespaceApplication application = namespaces.createApplication(namespace, NamespaceApplicationDefinition.builder()
				.namespace(namespace)
				.type(NamespaceClientType.SERVICE_ACCOUNT)
				.name("Rate limited application")
				.scopes(OAuthScopes.of(OAuthScope.READ_PROFILES))
				.build());

		final RequestPostProcessor credentials = httpBasic(application.clientId(), application.clientSecret());

		mvc.get().uri("/configs/{service}/{profiles}", "unknown-service", "live")
				.with(credentials)
				.exchange()
				.assertThat()
				.satisfies(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(429))
				.headers()
				.hasValue(RateLimitDecision.LIMIT_HEADER, "1")
				.hasValue(RateLimitDecision.REMAINING_HEADER, "0");

		assertRateLimited(mvc.get().uri("/configs/{service}/{profiles}", "unknown-service", "live")
				.with(credentials)
				.exchange(), "1");
	}

	@Test
	@Transactional
	@DisplayName("should keep the 403 status of a request without the required scope and not count it")
	void shouldNotCountForbiddenRequests() {
		final Namespace namespace = createNamespace("forbidden-rate-limit", 1);

		for (int i = 0; i < 3; i++) {
			mvc.get().uri("/configs/{service}/{profiles}", "unknown-service", "live")
					.with(client(namespace, OAuthScope.READ_NAMESPACES))
					.exchange()
					.assertThat()
					.hasStatus(HttpStatus.FORBIDDEN)
					.headers()
					.doesNotContainHeaders(RateLimitDecision.LIMIT_HEADER, HttpHeaders.RETRY_AFTER);
		}

		mvc.get().uri("/configs/{service}/{profiles}", "unknown-service", "live")
				.with(client(namespace, OAuthScope.READ_PROFILES))
				.exchange()
				.assertThat()
				.satisfies(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(429));
	}

	@Test
	@Transactional
	@DisplayName("should keep the 401 status of an expired token and not count it")
	void shouldNotCountUnauthorizedRequests() {
		final Namespace namespace = createNamespace("unauthorized-rate-limit", 1);

		for (int i = 0; i < 3; i++) {
			mvc.get().uri("/namespaces")
					.with(authentication(claims -> claims
							.subject(CLIENT)
							.expirationTime(Date.from(Instant.now().minusSeconds(3600)))
							.claim(OAuth2ParameterNames.SCOPE, OAuthScope.READ_NAMESPACES.getAuthority())
							.claim(KonfigyrClaimNames.NAMESPACE, namespace.id().serialize())
					))
					.exchange()
					.assertThat()
					.hasStatus(HttpStatus.UNAUTHORIZED)
					.headers()
					.doesNotContainHeaders(RateLimitDecision.LIMIT_HEADER, HttpHeaders.RETRY_AFTER);
		}

		mvc.get().uri("/namespaces")
				.with(client(namespace, OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.hasStatusOk();
	}

	@Test
	@DisplayName("should not rate limit user account requests")
	void shouldNotRateLimitUserAccounts() {
		for (int i = 0; i < 5; i++) {
			mvc.get().uri("/namespaces")
					.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
					.exchange()
					.assertThat()
					.hasStatusOk()
					.headers()
					.doesNotContainHeaders(RateLimitDecision.LIMIT_HEADER, RateLimitDecision.REMAINING_HEADER, HttpHeaders.RETRY_AFTER);
		}
	}

	private Namespace createNamespace(String slug, long rate) {
		final Namespace namespace = namespaces.create(NamespaceDefinition.builder()
				.owner(1L)
				.slug(slug)
				.name(slug)
				.build());

		doReturn(Optional.of(FeatureValue.rateLimit(rate, TimeUnit.HOURS)))
				.when(features).get(slug, NamespaceFeatures.API_RATE_LIMIT);

		return namespace;
	}

	private static RequestPostProcessor client(Namespace namespace, OAuthScope scope) {
		return authentication(claims -> claims
				.subject(CLIENT)
				.claim(OAuth2ParameterNames.SCOPE, scope.getAuthority())
				.claim(KonfigyrClaimNames.NAMESPACE, namespace.id().serialize())
		);
	}

	private static void assertRateLimited(MvcTestResult result, String limit) {
		assertThat(result)
				.hasStatus(HttpStatus.TOO_MANY_REQUESTS)
				.hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
				.headers()
				.containsHeader(HttpHeaders.RETRY_AFTER)
				.hasValue(RateLimitDecision.LIMIT_HEADER, limit)
				.hasValue(RateLimitDecision.REMAINING_HEADER, "0");

		assertThat(result)
				.bodyJson()
				.extractingPath("$.status").isEqualTo(429);
	}

}

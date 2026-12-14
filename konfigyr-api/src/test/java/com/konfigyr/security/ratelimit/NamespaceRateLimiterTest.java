package com.konfigyr.security.ratelimit;

import com.konfigyr.entity.EntityId;
import com.konfigyr.feature.FeatureValue;
import com.konfigyr.feature.Features;
import com.konfigyr.namespace.Namespace;
import com.konfigyr.namespace.NamespaceFeatures;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.security.basic.NamespaceApplicationPrincipal;
import com.konfigyr.security.oauth.AuthenticatedPrincipalAuthenticationToken;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NamespaceRateLimiterTest {

	static final EntityId FIRST = EntityId.from(1);
	static final EntityId SECOND = EntityId.from(2);

	@Mock
	NamespaceManager namespaces;

	@Mock
	Features features;

	AtomicLong ticker;
	NamespaceRateLimiter limiter;

	@BeforeEach
	void setup() {
		ticker = new AtomicLong(1_000_000_000L);
		limiter = new NamespaceRateLimiter(namespaces, features, ticker::get);
	}

	@Test
	@DisplayName("should serve requests that stay within the rate limit")
	void shouldServeRequestsWithinLimit() {
		limitOf(FIRST, "first", 5, TimeUnit.MINUTES);

		for (int i = 0; i < 5; i++) {
			assertThat(limiter.acquire(FIRST).granted()).isTrue();
		}
	}

	@Test
	@DisplayName("should reject a request that exceeds the rate limit")
	void shouldRejectRequestOverLimit() {
		limitOf(FIRST, "first", 5, TimeUnit.MINUTES);

		for (int i = 0; i < 5; i++) {
			limiter.acquire(FIRST);
		}

		assertThat(limiter.acquire(FIRST))
				.returns(false, RateLimitDecision::granted)
				.returns(Duration.ofSeconds(12), RateLimitDecision::retryAfter);
	}

	@Test
	@DisplayName("should serve a request again after the bucket was refilled")
	void shouldServeRequestAfterRefill() {
		limitOf(FIRST, "first", 5, TimeUnit.MINUTES);

		for (int i = 0; i < 6; i++) {
			limiter.acquire(FIRST);
		}

		ticker.addAndGet(Duration.ofSeconds(12).toNanos());

		assertThat(limiter.acquire(FIRST).granted()).isTrue();
	}

	@Test
	@DisplayName("should not limit one namespace when another one exceeds its limit")
	void shouldIsolateNamespaces() {
		limitOf(FIRST, "first", 1, TimeUnit.MINUTES);
		limitOf(SECOND, "second", 1, TimeUnit.MINUTES);

		limiter.acquire(FIRST);

		assertThat(limiter.acquire(FIRST).granted()).isFalse();
		assertThat(limiter.acquire(SECOND).granted()).isTrue();
	}

	@Test
	@DisplayName("should apply the default rate limit to a namespace without a rate limit")
	void shouldApplyDefaultLimitToNamespaceWithoutRateLimit() {
		doReturn(Optional.of(namespace(FIRST, "first"))).when(namespaces).findById(FIRST);
		doReturn(Optional.empty()).when(features).get("first", NamespaceFeatures.API_RATE_LIMIT);

		assertThat(limiter.acquire(FIRST))
				.returns(true, RateLimitDecision::granted)
				.returns(NamespaceRateLimiter.DEFAULT_LIMIT.rate(), RateLimitDecision::limit)
				.returns(NamespaceRateLimiter.DEFAULT_LIMIT.rate() - 1, RateLimitDecision::remaining);
	}

	@Test
	@DisplayName("should reject a namespace without a rate limit once it used up the default rate limit")
	void shouldRejectOverDefaultLimit() {
		doReturn(Optional.of(namespace(FIRST, "first"))).when(namespaces).findById(FIRST);
		doReturn(Optional.empty()).when(features).get("first", NamespaceFeatures.API_RATE_LIMIT);

		for (long i = 0; i < NamespaceRateLimiter.DEFAULT_LIMIT.rate(); i++) {
			assertThat(limiter.acquire(FIRST).granted()).isTrue();
		}

		assertThat(limiter.acquire(FIRST).granted()).isFalse();
	}

	@Test
	@DisplayName("should cache the default rate limit of a namespace without a rate limit")
	void shouldCacheMissingRateLimit() {
		doReturn(Optional.of(namespace(FIRST, "first"))).when(namespaces).findById(FIRST);
		doReturn(Optional.empty()).when(features).get("first", NamespaceFeatures.API_RATE_LIMIT);

		limiter.acquire(FIRST);
		limiter.acquire(FIRST);

		verify(namespaces, times(1)).findById(FIRST);
		verify(features, times(1)).get("first", NamespaceFeatures.API_RATE_LIMIT);
	}

	@Test
	@DisplayName("should apply the default rate limit to an unknown namespace")
	void shouldApplyDefaultLimitToUnknownNamespace() {
		doReturn(Optional.empty()).when(namespaces).findById(FIRST);

		assertThat(limiter.acquire(FIRST))
				.returns(true, RateLimitDecision::granted)
				.returns(NamespaceRateLimiter.DEFAULT_LIMIT.rate(), RateLimitDecision::limit);

		verifyNoInteractions(features);
	}

	@Test
	@DisplayName("should cache the rate limit of a namespace until it expires")
	void shouldCacheRateLimit() {
		limitOf(FIRST, "first", 5, TimeUnit.MINUTES);

		limiter.acquire(FIRST);
		limiter.acquire(FIRST);

		verify(features, times(1)).get("first", NamespaceFeatures.API_RATE_LIMIT);

		ticker.addAndGet(NamespaceRateLimiter.LIMIT_TTL.toNanos() + 1);
		limiter.acquire(FIRST);

		verify(features, times(2)).get("first", NamespaceFeatures.API_RATE_LIMIT);
	}

	@Test
	@DisplayName("should resize the bucket when the rate limit of a namespace changes")
	void shouldResizeBucketWhenRateLimitChanges() {
		doReturn(Optional.of(namespace(FIRST, "first"))).when(namespaces).findById(FIRST);
		doReturn(Optional.of(FeatureValue.rateLimit(1, TimeUnit.HOURS)))
				.doReturn(Optional.of(FeatureValue.rateLimit(10, TimeUnit.HOURS)))
				.when(features).get("first", NamespaceFeatures.API_RATE_LIMIT);

		limiter.acquire(FIRST);
		assertThat(limiter.acquire(FIRST).granted()).isFalse();

		ticker.addAndGet(NamespaceRateLimiter.LIMIT_TTL.toNanos() + 1);

		assertThat(limiter.acquire(FIRST))
				.returns(true, RateLimitDecision::granted)
				.returns(10L, RateLimitDecision::limit)
				.returns(8L, RateLimitDecision::remaining);
	}

	@Test
	@DisplayName("should fall back to the default rate limit when the rate limit of a namespace is removed")
	void shouldFallBackToDefaultLimitWhenRateLimitIsRemoved() {
		doReturn(Optional.of(namespace(FIRST, "first"))).when(namespaces).findById(FIRST);
		doReturn(Optional.of(FeatureValue.rateLimit(1, TimeUnit.HOURS)))
				.doReturn(Optional.empty())
				.when(features).get("first", NamespaceFeatures.API_RATE_LIMIT);

		limiter.acquire(FIRST);
		limiter.acquire(FIRST);

		ticker.addAndGet(NamespaceRateLimiter.LIMIT_TTL.toNanos() + 1);

		assertThat(limiter.acquire(FIRST))
				.returns(true, RateLimitDecision::granted)
				.returns(NamespaceRateLimiter.DEFAULT_LIMIT.rate(), RateLimitDecision::limit);
	}

	@Test
	@DisplayName("should not limit requests without an authentication")
	void shouldNotLimitUnauthenticatedRequests() {
		final var response = new MockHttpServletResponse();

		assertThat(limiter.acquire(new MockHttpServletRequest(), response, () -> null))
				.isSameAs(RateLimitDecision.UNLIMITED);

		assertThat(response.getHeaderNames()).isEmpty();
		verifyNoInteractions(namespaces, features);
	}

	@Test
	@DisplayName("should not limit requests of a principal that is not bound to a namespace")
	void shouldNotLimitPrincipalWithoutNamespace() {
		final var jwt = Jwt.withTokenValue("token")
				.header("alg", "none")
				.subject(EntityId.from(7).serialize())
				.build();
		final var response = new MockHttpServletResponse();

		assertThat(limiter.acquire(new MockHttpServletRequest(), response,
				() -> AuthenticatedPrincipalAuthenticationToken.of(jwt)))
				.isSameAs(RateLimitDecision.UNLIMITED);

		assertThat(response.getHeaderNames()).isEmpty();
		verifyNoInteractions(namespaces, features);
	}

	@Test
	@DisplayName("should not limit requests of a principal with a malformed namespace claim")
	void shouldNotLimitPrincipalWithMalformedNamespace() {
		final var jwt = Jwt.withTokenValue("token")
				.header("alg", "none")
				.subject("kfg-AQEAAAAAAAAAAQAAAABqJTlVR1CkT_FEO73p4fHqlYM")
				.claim("namespace", "invalid")
				.build();
		final var response = new MockHttpServletResponse();

		assertThat(limiter.acquire(new MockHttpServletRequest(), response,
				() -> AuthenticatedPrincipalAuthenticationToken.of(jwt)))
				.isSameAs(RateLimitDecision.UNLIMITED);

		assertThat(response.getHeaderNames()).isEmpty();
		verifyNoInteractions(namespaces, features);
	}

	@Test
	@DisplayName("should limit a namespace principal and add the rate limit headers")
	void shouldLimitNamespacePrincipal() {
		limitOf(FIRST, "first", 2, TimeUnit.HOURS);

		final var principal = NamespaceApplicationPrincipal.builder()
				.namespaceId(FIRST)
				.namespace("first")
				.clientId("kfg-client")
				.password("secret")
				.build();
		final var response = new MockHttpServletResponse();

		assertThat(limiter.acquire(new MockHttpServletRequest(), response,
				() -> UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of())))
				.returns(true, RateLimitDecision::granted)
				.returns(2L, RateLimitDecision::limit)
				.returns(1L, RateLimitDecision::remaining);

		assertThat(response.getHeader(RateLimitDecision.LIMIT_HEADER)).isEqualTo("2");
		assertThat(response.getHeader(RateLimitDecision.REMAINING_HEADER)).isEqualTo("1");
		assertThat(response.getHeader(RateLimitDecision.RESET_HEADER)).isNotNull();
	}

	@Test
	@DisplayName("should monitor both caches when bound to a meter registry")
	void shouldMonitorCaches() {
		final var registry = new SimpleMeterRegistry();

		limitOf(FIRST, "first", 5, TimeUnit.MINUTES);
		limiter.acquire(FIRST);
		limiter.acquire(FIRST);

		assertThatNoException().isThrownBy(() -> limiter.bindTo(registry));

		assertThat(registry.get("cache.size").tags(Tags.of("cache", NamespaceRateLimiter.LIMITS_CACHE_NAME)).gauge())
				.as("should have a metric for the size of the rate limits cache")
				.returns(1.0, Gauge::value);

		assertThat(registry.get("cache.size").tags(Tags.of("cache", NamespaceRateLimiter.BUCKETS_CACHE_NAME)).gauge())
				.as("should have a metric for the size of the buckets cache")
				.returns(1.0, Gauge::value);

		assertThat(registry.get("cache.gets")
				.tags(Tags.of("cache", NamespaceRateLimiter.LIMITS_CACHE_NAME, "result", "hit"))
				.functionCounter())
				.as("should count the rate limit lookups that were served from the cache")
				.returns(1.0, FunctionCounter::count);
	}

	private void limitOf(EntityId id, String slug, long rate, TimeUnit unit) {
		doReturn(Optional.of(namespace(id, slug))).when(namespaces).findById(id);
		doReturn(Optional.of(FeatureValue.rateLimit(rate, unit)))
				.when(features).get(slug, NamespaceFeatures.API_RATE_LIMIT);
	}

	private static Namespace namespace(EntityId id, String slug) {
		return Namespace.builder().id(id).slug(slug).name(slug).build();
	}

}

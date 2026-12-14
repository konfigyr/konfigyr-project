package com.konfigyr.security.ratelimit;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import com.konfigyr.entity.EntityId;
import com.konfigyr.feature.FeatureValue;
import com.konfigyr.feature.Features;
import com.konfigyr.feature.DurationUnit;
import com.konfigyr.feature.RateLimitFeatureValue;
import com.konfigyr.namespace.NamespaceFeatures;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.security.AuthenticatedPrincipal;
import com.konfigyr.security.NamespacedPrincipal;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.core.instrument.binder.cache.CaffeineCacheMetrics;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.security.core.Authentication;
import org.springframework.util.Assert;

import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Limits the API requests of a namespace according to its {@link NamespaceFeatures#API_RATE_LIMIT rate limit}.
 * <p>
 * Only principals that are bound to a namespace are limited, any other request is
 * {@link RateLimitDecision#UNLIMITED unlimited}. The rate limit headers are added to the response of a limited request.
 * <p>
 * Every namespace has its own {@link TokenBucket} that lives in memory of this instance only. When several
 * API instances run, each of them keeps its own buckets, so the effective limit is multiplied by their count.
 * <p>
 * The rate limit of a namespace is resolved through {@link Features}, which needs the namespace slug, and
 * it is cached for {@link #LIMIT_TTL}. A changed plan is applied without a restart, after that time at the latest.
 * A bucket is resized in place when its rate limit changes, see {@link TokenBucket#reconfigure}. Tokens that were
 * already taken stay taken, so a plan change never gives a namespace a fresh full bucket.
 * An unknown namespace, or one without a rate limit, is limited by the {@link #DEFAULT_LIMIT}, so a request
 * that is bound to a namespace is never left unlimited.
 * <p>
 * Both caches hold at most {@link #MAXIMUM_SIZE} namespaces. When a cache is full, Caffeine evicts an entry
 * regardless of its age. An evicted bucket is created again as a full bucket, so a namespace that had used up
 * its rate limit gets a full allowance back. This only happens when more namespaces than that send requests
 * to the same instance.
 * <p>
 * Both caches record statistics and are bound to the meter registry by this {@link MeterBinder}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Slf4j
@NullMarked
public final class NamespaceRateLimiter implements RateLimiter, MeterBinder {

	/**
	 * The rate limit that applies to a namespace that has no {@link NamespaceFeatures#API_RATE_LIMIT} value,
	 * or that can't be resolved.
	 */
	static final RateLimitFeatureValue DEFAULT_LIMIT = FeatureValue.rateLimit(1000, DurationUnit.MINUTES);

	static final String LIMITS_CACHE_NAME = "security.rate-limits";
	static final String BUCKETS_CACHE_NAME = "security.rate-limit-buckets";
	static final Duration LIMIT_TTL = Duration.ofMinutes(1);
	static final Duration BUCKET_TTL = Duration.ofDays(1);
	static final long MAXIMUM_SIZE = 10_000;

	private final NamespaceManager namespaces;
	private final Features features;
	private final Ticker ticker;
	private final CaffeineCache limits;
	private final CaffeineCache buckets;

	/**
	 * Creates a new rate limiter that uses the system clock.
	 *
	 * @param namespaces namespace manager that resolves the namespace slug, can't be {@literal null}
	 * @param features features that provide the rate limit of a namespace, can't be {@literal null}
	 */
	public NamespaceRateLimiter(NamespaceManager namespaces, Features features) {
		this(namespaces, features, Ticker.systemTicker());
	}

	NamespaceRateLimiter(NamespaceManager namespaces, Features features, Ticker ticker) {
		this.namespaces = namespaces;
		this.features = features;
		this.ticker = ticker;
		this.limits = new CaffeineCache(LIMITS_CACHE_NAME, Caffeine.newBuilder()
				.ticker(ticker)
				.expireAfterWrite(LIMIT_TTL)
				.maximumSize(MAXIMUM_SIZE)
				.recordStats()
				.build());
		// a bucket that was idle for longer than the longest time unit is full again, so it is safe to drop it
		this.buckets = new CaffeineCache(BUCKETS_CACHE_NAME, Caffeine.newBuilder()
				.ticker(ticker)
				.expireAfterAccess(BUCKET_TTL)
				.maximumSize(MAXIMUM_SIZE)
				.recordStats()
				.build());
	}

	@Override
	public RateLimitDecision acquire(
			HttpServletRequest request, HttpServletResponse response,
			Supplier<@Nullable Authentication> authentication
	) {
		final Optional<EntityId> namespace = resolveNamespace(authentication.get());

		if (namespace.isEmpty()) {
			return RateLimitDecision.UNLIMITED;
		}

		final RateLimitDecision decision = acquire(namespace.get());
		decision.headers().forEach((name, values) -> response.setHeader(name, values.getFirst()));
		return decision;
	}

	/**
	 * Takes one request from the bucket of the namespace.
	 *
	 * @param namespace identifier of the namespace that sent the request, can't be {@literal null}
	 * @return the decision, never {@literal null}
	 */
	RateLimitDecision acquire(EntityId namespace) {
		final RateLimitFeatureValue limit = limits.get(namespace, () -> resolve(namespace));
		Assert.notNull(limit, "Failed to resolve rate limit for '%s' namespace".formatted(namespace));

		final long now = ticker.read();
		final TokenBucket bucket = buckets.get(namespace, () -> new TokenBucket(limit, now));
		Assert.notNull(bucket, "Failed to resolve Token bucket for '%s' namespace".formatted(namespace));

		bucket.reconfigure(limit, now);

		return bucket.acquire(now);
	}

	@Override
	public void bindTo(MeterRegistry registry) {
		CaffeineCacheMetrics.monitor(registry, limits.getNativeCache(), limits.getName());
		CaffeineCacheMetrics.monitor(registry, buckets.getNativeCache(), buckets.getName());
	}

	private RateLimitFeatureValue resolve(EntityId namespace) {
		return namespaces.findById(namespace)
				.flatMap(it -> features.get(it.slug(), NamespaceFeatures.API_RATE_LIMIT))
				.orElse(DEFAULT_LIMIT);
	}

	private static Optional<EntityId> resolveNamespace(@Nullable Authentication authentication) {
		return Optional.ofNullable(authentication)
				.flatMap(AuthenticatedPrincipal::fromAuthentication)
				.filter(NamespacedPrincipal.class::isInstance)
				.map(NamespacedPrincipal.class::cast)
				.flatMap(NamespaceRateLimiter::namespaceOf);
	}

	private static Optional<EntityId> namespaceOf(NamespacedPrincipal principal) {
		try {
			return principal.getNamespaceId();
		} catch (IllegalArgumentException ex) {
			// a malformed namespace identifier can't be attributed, the endpoint decides how to reject it
			log.debug("Principal has a malformed namespace identifier, the request is not rate limited", ex);
			return Optional.empty();
		}
	}

}

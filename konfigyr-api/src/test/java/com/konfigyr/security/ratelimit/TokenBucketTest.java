package com.konfigyr.security.ratelimit;

import com.konfigyr.feature.FeatureValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class TokenBucketTest {

	private static final long START = 1_000_000_000L;

	@Test
	@DisplayName("should grant as many requests as the rate and then reject")
	void shouldGrantRateAndReject() {
		final var bucket = new TokenBucket(FeatureValue.rateLimit(3, TimeUnit.MINUTES), START);

		assertThat(bucket.acquire(START)).returns(true, RateLimitDecision::granted).returns(2L, RateLimitDecision::remaining);
		assertThat(bucket.acquire(START)).returns(true, RateLimitDecision::granted).returns(1L, RateLimitDecision::remaining);
		assertThat(bucket.acquire(START)).returns(true, RateLimitDecision::granted).returns(0L, RateLimitDecision::remaining);

		assertThat(bucket.acquire(START))
				.returns(false, RateLimitDecision::granted)
				.returns(3L, RateLimitDecision::limit)
				.returns(0L, RateLimitDecision::remaining);
	}

	@Test
	@DisplayName("should report how long to wait for the next token when rejecting")
	void shouldReportRetryAfter() {
		final var bucket = new TokenBucket(FeatureValue.rateLimit(5, TimeUnit.MINUTES), START);

		for (int i = 0; i < 5; i++) {
			bucket.acquire(START);
		}

		assertThat(bucket.acquire(START))
				.returns(false, RateLimitDecision::granted)
				.returns(Duration.ofSeconds(12), RateLimitDecision::retryAfter)
				.returns(Duration.ofMinutes(1), RateLimitDecision::reset);
	}

	@Test
	@DisplayName("should add tokens back continuously")
	void shouldRefillContinuously() {
		final var bucket = new TokenBucket(FeatureValue.rateLimit(5, TimeUnit.MINUTES), START);

		for (int i = 0; i < 5; i++) {
			bucket.acquire(START);
		}

		assertThat(bucket.acquire(START + Duration.ofSeconds(11).toNanos()).granted()).isFalse();
		assertThat(bucket.acquire(START + Duration.ofSeconds(12).toNanos()).granted()).isTrue();
		assertThat(bucket.acquire(START + Duration.ofSeconds(12).toNanos()).granted()).isFalse();
	}

	@Test
	@DisplayName("should never hold more tokens than the rate after a long idle time")
	void shouldNotExceedCapacity() {
		final var bucket = new TokenBucket(FeatureValue.rateLimit(2, TimeUnit.SECONDS), START);

		bucket.acquire(START);

		assertThat(bucket.acquire(START + Duration.ofHours(1).toNanos()))
				.returns(true, RateLimitDecision::granted)
				.returns(1L, RateLimitDecision::remaining)
				.returns(Duration.ofMillis(500), RateLimitDecision::reset);
	}

	@Test
	@DisplayName("should not refill when the time does not move forward")
	void shouldNotRefillWhenTimeMovesBackwards() {
		final var bucket = new TokenBucket(FeatureValue.rateLimit(1, TimeUnit.HOURS), START);

		assertThat(bucket.acquire(START).granted()).isTrue();
		assertThat(bucket.acquire(START - 1).granted()).isFalse();
	}

	@Test
	@DisplayName("should add the extra capacity when the rate limit is raised")
	void shouldGrowWhenRateLimitIsRaised() {
		final var bucket = new TokenBucket(FeatureValue.rateLimit(1, TimeUnit.HOURS), START);

		assertThat(bucket.acquire(START).granted()).isTrue();
		assertThat(bucket.acquire(START).granted()).isFalse();

		bucket.reconfigure(FeatureValue.rateLimit(10, TimeUnit.HOURS), START);

		assertThat(bucket.acquire(START))
				.returns(true, RateLimitDecision::granted)
				.returns(10L, RateLimitDecision::limit)
				.returns(8L, RateLimitDecision::remaining);
	}

	@Test
	@DisplayName("should cut the tokens down when the rate limit is lowered")
	void shouldShrinkWhenRateLimitIsLowered() {
		final var bucket = new TokenBucket(FeatureValue.rateLimit(10, TimeUnit.HOURS), START);

		bucket.reconfigure(FeatureValue.rateLimit(2, TimeUnit.HOURS), START);

		assertThat(bucket.acquire(START)).returns(true, RateLimitDecision::granted).returns(1L, RateLimitDecision::remaining);
		assertThat(bucket.acquire(START)).returns(true, RateLimitDecision::granted).returns(0L, RateLimitDecision::remaining);
		assertThat(bucket.acquire(START)).returns(false, RateLimitDecision::granted);
	}

	@Test
	@DisplayName("should refill at the previous rate before it applies a new rate limit")
	void shouldRefillBeforeReconfiguring() {
		final var bucket = new TokenBucket(FeatureValue.rateLimit(4, TimeUnit.MINUTES), START);

		for (int i = 0; i < 4; i++) {
			bucket.acquire(START);
		}

		bucket.reconfigure(FeatureValue.rateLimit(8, TimeUnit.MINUTES), START + Duration.ofSeconds(15).toNanos());

		// 1 token was refilled at the old rate and 4 were added by the bigger capacity
		assertThat(bucket.acquire(START + Duration.ofSeconds(15).toNanos()))
				.returns(true, RateLimitDecision::granted)
				.returns(4L, RateLimitDecision::remaining);
	}

	@Test
	@DisplayName("should keep its state when the rate limit did not change")
	void shouldNotChangeWhenRateLimitIsTheSame() {
		final var bucket = new TokenBucket(FeatureValue.rateLimit(2, TimeUnit.HOURS), START);

		bucket.acquire(START);
		bucket.reconfigure(FeatureValue.rateLimit(2, TimeUnit.HOURS), START);

		assertThat(bucket.acquire(START)).returns(0L, RateLimitDecision::remaining);
	}

}

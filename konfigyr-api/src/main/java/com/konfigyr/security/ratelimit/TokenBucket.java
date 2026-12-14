package com.konfigyr.security.ratelimit;

import com.konfigyr.feature.RateLimitFeatureValue;
import org.jspecify.annotations.NullMarked;

import java.time.Duration;

/**
 * Token bucket that is sized by a {@link RateLimitFeatureValue}.
 * <p>
 * The bucket holds as many tokens as the rate and starts full. Every request takes one token. Tokens are
 * added back continuously, so the whole rate is replenished over one time unit of the rate limit.
 * <p>
 * This is the only class that converts a rate limit into a refill, so the algorithm can be replaced
 * without changing its callers. The time is passed in as nanoseconds, from any monotonic source.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
final class TokenBucket {

	private RateLimitFeatureValue limit;
	private double capacity;
	private double nanosPerToken;

	private double tokens;
	private long updatedAt;

	/**
	 * Creates a new full bucket.
	 *
	 * @param limit the rate limit that sizes the bucket, can't be {@literal null}
	 * @param now the current time in nanoseconds
	 */
	TokenBucket(RateLimitFeatureValue limit, long now) {
		this.limit = limit;
		this.capacity = limit.rate();
		this.nanosPerToken = nanosPerToken(limit);
		this.tokens = capacity;
		this.updatedAt = now;
	}

	/**
	 * Resizes this bucket when the given rate limit differs from the one that sized it.
	 * <p>
	 * Tokens are first refilled at the previous rate. The tokens that were already taken stay taken: a bigger
	 * capacity adds the difference, and a smaller one cuts the tokens down to the new capacity.
	 *
	 * @param limit the current rate limit, can't be {@literal null}
	 * @param now the current time in nanoseconds
	 */
	synchronized void reconfigure(RateLimitFeatureValue limit, long now) {
		if (this.limit.equals(limit)) {
			return;
		}

		refill(now);

		final double previous = capacity;

		this.limit = limit;
		this.capacity = limit.rate();
		this.nanosPerToken = nanosPerToken(limit);
		this.tokens = Math.max(0, Math.min(capacity, tokens + capacity - previous));
	}

	/**
	 * Tries to take one token from this bucket.
	 *
	 * @param now the current time in nanoseconds
	 * @return the decision, never {@literal null}
	 */
	synchronized RateLimitDecision acquire(long now) {
		refill(now);

		final boolean granted = tokens >= 1;
		if (granted) {
			tokens -= 1;
		}

		return new RateLimitDecision(
				granted,
				limit.rate(),
				(long) tokens,
				granted ? Duration.ZERO : Duration.ofNanos((long) Math.ceil((1 - tokens) * nanosPerToken)),
				Duration.ofNanos((long) Math.ceil((capacity - tokens) * nanosPerToken))
		);
	}

	private static double nanosPerToken(RateLimitFeatureValue limit) {
		return (double) limit.unit().toTimeUnit().toNanos(1) / limit.rate();
	}

	private void refill(long now) {
		final long elapsed = now - updatedAt;

		if (elapsed > 0) {
			tokens = Math.min(capacity, tokens + elapsed / nanosPerToken);
			updatedAt = now;
		}
	}

}

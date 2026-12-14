package com.konfigyr.security.ratelimit;

import org.jspecify.annotations.NullMarked;
import org.springframework.http.HttpHeaders;

import java.io.Serial;
import java.io.Serializable;
import java.time.Duration;

/**
 * Outcome of one attempt to take a token from a {@link TokenBucket}.
 * <p>
 * The decision describes itself as the HTTP headers that let clients back off. The {@code RateLimit-*} headers
 * follow the IETF HTTP rate limit headers draft. All durations are expressed in whole seconds, rounded up.
 *
 * @param granted whether the request may proceed
 * @param limit the capacity of the bucket, which is the number of requests allowed in one time range
 * @param remaining the number of requests that can still be made right now
 * @param retryAfter how long to wait until a token is available, zero when the request was granted
 * @param reset how long it takes until the bucket is full again
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
public record RateLimitDecision(
		boolean granted, long limit, long remaining, Duration retryAfter, Duration reset
) implements Serializable {

	@Serial
	private static final long serialVersionUID = 3162847159604829518L;

	/**
	 * Decision for a request that is not subject to any rate limit.
	 */
	public static final RateLimitDecision UNLIMITED = new RateLimitDecision(
			true, Long.MAX_VALUE, Long.MAX_VALUE, Duration.ZERO, Duration.ZERO
	);

	static final String LIMIT_HEADER = "RateLimit-Limit";
	static final String REMAINING_HEADER = "RateLimit-Remaining";
	static final String RESET_HEADER = "RateLimit-Reset";

	/**
	 * Creates the rate limit headers of this decision. {@code Retry-After} is only added to a rejected request.
	 *
	 * @return the rate limit headers, never {@literal null}
	 */
	HttpHeaders headers() {
		final HttpHeaders headers = new HttpHeaders();
		headers.set(LIMIT_HEADER, Long.toString(limit));
		headers.set(REMAINING_HEADER, Long.toString(remaining));
		headers.set(RESET_HEADER, Long.toString(seconds(reset)));

		if (!granted) {
			headers.set(HttpHeaders.RETRY_AFTER, Long.toString(Math.max(1, seconds(retryAfter))));
		}

		return headers;
	}

	private static long seconds(Duration duration) {
		return duration.getNano() == 0 ? duration.getSeconds() : duration.getSeconds() + 1;
	}

}

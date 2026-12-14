package com.konfigyr.security.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;

import java.util.function.Supplier;

/**
 * Strategy that decides whether an API request may proceed.
 * <p>
 * Implementations resolve who sent the request from the {@link Authentication}, take a token from the
 * matching bucket and may add the rate limit headers to the response.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
@FunctionalInterface
public interface RateLimiter {

	/**
	 * Applies the rate limit to the given request.
	 * <p>
	 * A request that is not subject to any rate limit is granted as {@link RateLimitDecision#UNLIMITED}.
	 *
	 * @param request the current request, can't be {@literal null}
	 * @param response the current response, can't be {@literal null}
	 * @param authentication supplies the authentication of the request, may supply {@literal null}
	 * @return the decision, never {@literal null}
	 */
	RateLimitDecision acquire(
			HttpServletRequest request, HttpServletResponse response,
			Supplier<@Nullable Authentication> authentication
	);

}

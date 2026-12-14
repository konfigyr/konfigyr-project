package com.konfigyr.security.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NullMarked;

import java.io.IOException;

/**
 * Strategy that writes the response of a request that was rejected by the {@link RateLimitFilter}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
@FunctionalInterface
public interface RateLimitExceededHandler {

	/**
	 * Writes the response for the rejected request.
	 *
	 * @param request the rejected request, can't be {@literal null}
	 * @param response the response to write, can't be {@literal null}
	 * @param exception the exception that carries the status and the rate limit headers, can't be {@literal null}
	 * @throws IOException when the response can't be written
	 */
	void handle(HttpServletRequest request, HttpServletResponse response, RateLimitExceededException exception)
			throws IOException;

}

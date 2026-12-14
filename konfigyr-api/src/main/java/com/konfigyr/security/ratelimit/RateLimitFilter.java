package com.konfigyr.security.ratelimit;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Filter that applies the API rate limit of the namespace that sent the request.
 * <p>
 * It runs after the request was authenticated and authorized, so requests that are rejected by the
 * security filter chain are never counted and keep their {@code 401} or {@code 403} status. Which requests
 * are limited is decided by the {@link RateLimiter}.
 * <p>
 * A rejected request does not reach the rest of the filter chain and is answered with a {@code 429}
 * problem detail.
 * <p>
 * The filter fails open. When the {@link RateLimiter} throws, the failure is logged as a warning and the request
 * proceeds, as the rate limit protects the capacity of the API and is not an access control.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Slf4j
@NullMarked
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

	private final RateLimiter limiter;
	private final RateLimitExceededHandler handler;

	@Override
	protected void doFilterInternal(
			HttpServletRequest request, HttpServletResponse response, FilterChain chain
	) throws ServletException, IOException {
		final RateLimitDecision decision = acquire(request, response);

		if (!decision.granted()) {
			handler.handle(request, response, new RateLimitExceededException(decision));
			return;
		}

		chain.doFilter(request, response);
	}

	private RateLimitDecision acquire(HttpServletRequest request, HttpServletResponse response) {
		try {
			return limiter.acquire(request, response, () -> SecurityContextHolder.getContext().getAuthentication());
		} catch (RuntimeException ex) {
			log.warn("Failed to apply the API rate limit, the request is not rate limited", ex);
		}

		return RateLimitDecision.UNLIMITED;
	}

}

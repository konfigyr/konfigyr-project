package com.konfigyr.security.ratelimit;

import com.konfigyr.entity.EntityId;
import com.konfigyr.security.AuthenticatedPrincipal;
import com.konfigyr.security.NamespacedPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;

/**
 * Filter that applies the API rate limit of the namespace that sent the request.
 * <p>
 * It runs after the request was authenticated and authorized, so requests that are rejected by the
 * security filter chain are never counted and keep their {@code 401} or {@code 403} status. Only principals
 * that are bound to a namespace are limited, any other request passes through untouched.
 * <p>
 * A rejected request does not reach the rest of the filter chain and is answered with a {@code 429}
 * problem detail. A request that is allowed gets the rate limit headers.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Slf4j
@NullMarked
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {

	private final NamespaceRateLimiter limiter;
	private final RateLimitExceededHandler handler;

	@Override
	protected void doFilterInternal(
			HttpServletRequest request, HttpServletResponse response, FilterChain chain
	) throws ServletException, IOException {
		final Optional<RateLimitDecision> decision = resolveNamespace().map(limiter::acquire);

		if (decision.isPresent()) {
			if (!decision.get().granted()) {
				handler.handle(request, response, new RateLimitExceededException(decision.get()));
				return;
			}

			decision.get().headers().forEach((name, values) -> response.setHeader(name, values.getFirst()));
		}

		chain.doFilter(request, response);
	}

	private static Optional<EntityId> resolveNamespace() {
		return AuthenticatedPrincipal.fromSecurityContext()
				.filter(NamespacedPrincipal.class::isInstance)
				.map(NamespacedPrincipal.class::cast)
				.flatMap(RateLimitFilter::namespaceOf);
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

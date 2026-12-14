package com.konfigyr.security.ratelimit;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RateLimitFilterTest {

	@Mock
	RateLimiter limiter;

	@Mock
	RateLimitExceededHandler handler;

	@Mock
	FilterChain chain;

	MockHttpServletRequest request;
	MockHttpServletResponse response;
	RateLimitFilter filter;

	@BeforeEach
	void setup() {
		request = new MockHttpServletRequest();
		response = new MockHttpServletResponse();
		filter = new RateLimitFilter(limiter, handler);
	}

	@AfterEach
	void cleanup() {
		SecurityContextHolder.clearContext();
	}

	@Test
	@DisplayName("should continue the filter chain when the request is granted")
	void shouldContinueWhenGranted() throws Exception {
		doReturn(RateLimitDecision.UNLIMITED).when(limiter).acquire(eq(request), eq(response), any());

		filter.doFilter(request, response, chain);

		verify(chain).doFilter(request, response);
		verifyNoInteractions(handler);
	}

	@Test
	@DisplayName("should reject a request that is not granted without reaching the filter chain")
	void shouldRejectWhenNotGranted() throws Exception {
		final var decision = new RateLimitDecision(false, 1, 0, Duration.ofSeconds(30), Duration.ofSeconds(60));
		doReturn(decision).when(limiter).acquire(eq(request), eq(response), any());

		filter.doFilter(request, response, chain);

		verifyNoInteractions(chain);

		final var captor = ArgumentCaptor.forClass(RateLimitExceededException.class);
		verify(handler).handle(eq(request), eq(response), captor.capture());

		assertThat(captor.getValue())
				.returns(HttpStatus.TOO_MANY_REQUESTS, RateLimitExceededException::getStatusCode);
	}

	@Test
	@DisplayName("should fail open and continue the filter chain when the rate limiter fails")
	void shouldFailOpenWhenRateLimiterFails() throws Exception {
		doThrow(new IllegalStateException("Lookup failed")).when(limiter).acquire(eq(request), eq(response), any());

		filter.doFilter(request, response, chain);

		verify(chain).doFilter(request, response);
		verifyNoInteractions(handler);
	}

	@Test
	@DisplayName("should supply the authentication of the security context to the rate limiter")
	@SuppressWarnings("unchecked")
	void shouldSupplyAuthentication() throws Exception {
		final var authentication = UsernamePasswordAuthenticationToken.authenticated("user", null, List.of());
		SecurityContextHolder.getContext().setAuthentication(authentication);

		doReturn(RateLimitDecision.UNLIMITED).when(limiter).acquire(eq(request), eq(response), any());

		filter.doFilter(request, response, chain);

		final var captor = ArgumentCaptor.forClass(Supplier.class);
		verify(limiter).acquire(eq(request), eq(response), captor.capture());

		assertThat(captor.getValue().get()).isSameAs(authentication);
	}

}

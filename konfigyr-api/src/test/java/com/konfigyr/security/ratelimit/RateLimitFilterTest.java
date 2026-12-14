package com.konfigyr.security.ratelimit;

import com.konfigyr.entity.EntityId;
import com.konfigyr.feature.FeatureValue;
import com.konfigyr.feature.Features;
import com.konfigyr.namespace.Namespace;
import com.konfigyr.namespace.NamespaceFeatures;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.security.basic.NamespaceApplicationPrincipal;
import com.konfigyr.security.oauth.AuthenticatedPrincipalAuthenticationToken;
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
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RateLimitFilterTest {

	static final EntityId NAMESPACE = EntityId.from(1);

	@Mock
	NamespaceManager namespaces;

	@Mock
	Features features;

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
		filter = new RateLimitFilter(new NamespaceRateLimiter(namespaces, features), handler);
	}

	@AfterEach
	void cleanup() {
		SecurityContextHolder.clearContext();
	}

	@Test
	@DisplayName("should not limit requests without an authenticated principal")
	void shouldNotLimitUnauthenticatedRequests() throws Exception {
		filter.doFilter(request, response, chain);

		verify(chain).doFilter(request, response);
		verifyNoInteractions(namespaces, features, handler);
		assertThat(response.getHeaderNames()).isEmpty();
	}

	@Test
	@DisplayName("should not limit requests of a principal that is not bound to a namespace")
	void shouldNotLimitPrincipalWithoutNamespace() throws Exception {
		final Jwt jwt = Jwt.withTokenValue("token")
				.header("alg", "none")
				.subject(EntityId.from(7).serialize())
				.build();

		SecurityContextHolder.getContext().setAuthentication(AuthenticatedPrincipalAuthenticationToken.of(jwt));

		filter.doFilter(request, response, chain);

		verify(chain).doFilter(request, response);
		verifyNoInteractions(namespaces, features, handler);
		assertThat(response.getHeaderNames()).isEmpty();
	}

	@Test
	@DisplayName("should not limit requests of a principal with a malformed namespace claim")
	void shouldNotLimitPrincipalWithMalformedNamespace() throws Exception {
		final Jwt jwt = Jwt.withTokenValue("token")
				.header("alg", "none")
				.subject("kfg-AQEAAAAAAAAAAQAAAABqJTlVR1CkT_FEO73p4fHqlYM")
				.claim("namespace", "invalid")
				.build();

		SecurityContextHolder.getContext().setAuthentication(AuthenticatedPrincipalAuthenticationToken.of(jwt));

		filter.doFilter(request, response, chain);

		verify(chain).doFilter(request, response);
		verifyNoInteractions(namespaces, features, handler);
		assertThat(response.getHeaderNames()).isEmpty();
	}

	@Test
	@DisplayName("should serve a request within the limit and add the rate limit headers")
	void shouldServeRequestWithinLimit() throws Exception {
		authenticateNamespace(2);

		filter.doFilter(request, response, chain);

		verify(chain).doFilter(request, response);
		verifyNoInteractions(handler);

		assertThat(response.getHeader(RateLimitDecision.LIMIT_HEADER)).isEqualTo("2");
		assertThat(response.getHeader(RateLimitDecision.REMAINING_HEADER)).isEqualTo("1");
		assertThat(response.getHeader(RateLimitDecision.RESET_HEADER)).isNotNull();
	}

	@Test
	@DisplayName("should reject a request over the limit without reaching the filter chain")
	void shouldRejectRequestOverLimit() throws Exception {
		authenticateNamespace(1);

		filter.doFilter(request, response, chain);
		reset(chain);

		final var rejected = new MockHttpServletResponse();
		filter.doFilter(request, rejected, chain);

		verifyNoInteractions(chain);

		final var captor = ArgumentCaptor.forClass(RateLimitExceededException.class);
		verify(handler).handle(eq(request), eq(rejected), captor.capture());

		assertThat(captor.getValue())
				.returns(HttpStatus.TOO_MANY_REQUESTS, RateLimitExceededException::getStatusCode);
	}

	private void authenticateNamespace(long rate) {
		final var principal = NamespaceApplicationPrincipal.builder()
				.namespaceId(NAMESPACE)
				.namespace("john-doe")
				.clientId("kfg-client")
				.password("secret")
				.build();

		SecurityContextHolder.getContext().setAuthentication(
				UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of())
		);

		doReturn(Optional.of(Namespace.builder().id(NAMESPACE).slug("john-doe").name("John Doe").build()))
				.when(namespaces).findById(NAMESPACE);
		doReturn(Optional.of(FeatureValue.rateLimit(rate, TimeUnit.HOURS)))
				.when(features).get("john-doe", NamespaceFeatures.API_RATE_LIMIT);
	}

}

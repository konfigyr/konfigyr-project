package com.konfigyr.security.ratelimit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitDecisionTest {

	@Test
	@DisplayName("should not add the retry after header to a granted request")
	void shouldCreateHeadersForGrantedRequest() {
		final var headers = new RateLimitDecision(true, 10, 7, Duration.ZERO, Duration.ofSeconds(3)).headers();

		assertThat(headers.getFirst(RateLimitDecision.LIMIT_HEADER)).isEqualTo("10");
		assertThat(headers.getFirst(RateLimitDecision.REMAINING_HEADER)).isEqualTo("7");
		assertThat(headers.getFirst(RateLimitDecision.RESET_HEADER)).isEqualTo("3");
		assertThat(headers.containsHeader(HttpHeaders.RETRY_AFTER)).isFalse();
	}

	@Test
	@DisplayName("should add the retry after header to a rejected request")
	void shouldCreateHeadersForRejectedRequest() {
		final var headers = new RateLimitDecision(false, 10, 0, Duration.ofSeconds(12), Duration.ofMinutes(1)).headers();

		assertThat(headers.getFirst(RateLimitDecision.REMAINING_HEADER)).isEqualTo("0");
		assertThat(headers.getFirst(RateLimitDecision.RESET_HEADER)).isEqualTo("60");
		assertThat(headers.getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("12");
	}

	@Test
	@DisplayName("should round durations up to whole seconds and never retry after zero seconds")
	void shouldRoundUp() {
		final var headers = new RateLimitDecision(false, 10, 0, Duration.ofNanos(1), Duration.ofMillis(1500)).headers();

		assertThat(headers.getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("1");
		assertThat(headers.getFirst(RateLimitDecision.RESET_HEADER)).isEqualTo("2");
	}

}

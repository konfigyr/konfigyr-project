package com.konfigyr.security.ratelimit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitExceededExceptionTest {

	@Test
	@DisplayName("should be a too many requests error response with the rate limit headers")
	void shouldCreateErrorResponse() {
		final var exception = new RateLimitExceededException(
				new RateLimitDecision(false, 100, 0, Duration.ofSeconds(30), Duration.ofSeconds(60))
		);

		assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
		assertThat(exception.getBody().getStatus()).isEqualTo(429);
		assertThat(exception.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("30");
		assertThat(exception.getHeaders().getFirst(RateLimitDecision.LIMIT_HEADER)).isEqualTo("100");
		assertThat(exception.getDetailMessageArguments()).containsExactly("30");
		assertThat(exception).hasMessage("API rate limit of 100 requests was exceeded");
	}

	@Test
	@DisplayName("should keep its status, headers and message arguments after serialization")
	void shouldSurviveSerialization() throws Exception {
		final var exception = new RateLimitExceededException(
				new RateLimitDecision(false, 100, 0, Duration.ofSeconds(30), Duration.ofSeconds(60))
		);

		final var output = new ByteArrayOutputStream();
		try (var stream = new ObjectOutputStream(output)) {
			stream.writeObject(exception);
		}

		try (var stream = new ObjectInputStream(new ByteArrayInputStream(output.toByteArray()))) {
			final var copy = (RateLimitExceededException) stream.readObject();

			assertThat(copy.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
			assertThat(copy.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("30");
			assertThat(copy.getDetailMessageArguments()).containsExactly("30");
		}
	}

}

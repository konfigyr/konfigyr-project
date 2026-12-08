package com.konfigyr.token;

import com.konfigyr.test.AbstractIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

import java.util.Locale;

import static org.assertj.core.api.Assertions.*;

class UnknownTokenExceptionTest extends AbstractIntegrationTest {

	@Autowired
	MessageSource messages;

	@Test
	@DisplayName("should be a token store exception that is rendered as a not found problem detail")
	void shouldDescribeProblemDetail() {
		final var cause = new IllegalStateException("cause");
		final var exception = new UnknownTokenException("Token is not active", cause);

		assertThat(exception)
				.isInstanceOf(TokenStoreException.class)
				.hasCause(cause)
				.returns(HttpStatus.NOT_FOUND, UnknownTokenException::getStatusCode);

		assertThat(exception.getBody())
				.returns(404, ProblemDetail::getStatus)
				.returns("Token is not active", ProblemDetail::getDetail);
	}

	@Test
	@DisplayName("should resolve the problem detail title and message from the message bundle")
	void shouldResolveMessages() {
		final var exception = new UnknownTokenException("Token is not active");

		final ProblemDetail body = exception.updateAndGetBody(messages, Locale.ENGLISH);

		assertThat(body)
				.returns("Token not found", ProblemDetail::getTitle)
				.returns("The token is invalid, has expired or has already been used.", ProblemDetail::getDetail);
	}

}

package com.konfigyr.security.ratelimit;

import org.jspecify.annotations.NullMarked;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponse;

import java.io.Serial;

/**
 * Exception thrown when a namespace has used up its API rate limit.
 * <p>
 * The exception is an {@link ErrorResponse} that is rendered as a {@code 429 Too Many Requests} problem
 * detail with the rate limit headers. The problem detail title and message are resolved from the
 * message bundle using the exception class name.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
public final class RateLimitExceededException extends RuntimeException implements ErrorResponse {

	@Serial
	private static final long serialVersionUID = 6273049081516350447L;

	private final HttpStatusCode statusCode = HttpStatus.TOO_MANY_REQUESTS;
	private final ProblemDetail body;
	private final RateLimitDecision decision;

	/**
	 * Creates a new {@link RateLimitExceededException} for a rejected request.
	 *
	 * @param decision the decision that rejected the request, can't be {@literal null}
	 */
	RateLimitExceededException(RateLimitDecision decision) {
		super("API rate limit of " + decision.limit() + " requests was exceeded");
		this.body = ProblemDetail.forStatus(statusCode);
		this.decision = decision;
	}

	@Override
	public HttpStatusCode getStatusCode() {
		return statusCode;
	}

	@Override
	public ProblemDetail getBody() {
		return body;
	}

	@Override
	public HttpHeaders getHeaders() {
		return decision.headers();
	}

	@Override
	public Object[] getDetailMessageArguments() {
		return new Object[] { getHeaders().getFirst(HttpHeaders.RETRY_AFTER) };
	}

}

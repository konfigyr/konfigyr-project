package com.konfigyr.token;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponse;

import java.io.Serial;

/**
 * Exception thrown when a token key can not be redeemed or revoked.
 * <p>
 * The exception intentionally does not reveal why the token was rejected. It could be malformed,
 * signed with a different key, expired, already redeemed, revoked or never issued at all.
 * <p>
 * The exception is an {@link ErrorResponse} that is rendered as a {@code 404 Not Found} problem detail.
 * The problem detail title and message are resolved from the message bundle using the exception class name.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see TokenStore
 */
@Getter
public class UnknownTokenException extends TokenStoreException implements ErrorResponse {

	@Serial
	private static final long serialVersionUID = 4119603570262417713L;

	private final HttpStatusCode statusCode = HttpStatus.NOT_FOUND;
	private final ProblemDetail body;

	/**
	 * Creates a new {@link UnknownTokenException} with the given message.
	 *
	 * @param message the exception message
	 */
	public UnknownTokenException(String message) {
		super(message);
		this.body = ProblemDetail.forStatusAndDetail(statusCode, message);
	}

	/**
	 * Creates a new {@link UnknownTokenException} with the given message and cause.
	 *
	 * @param message the exception message
	 * @param cause the cause of this exception
	 */
	public UnknownTokenException(String message, Throwable cause) {
		super(message, cause);
		this.body = ProblemDetail.forStatusAndDetail(statusCode, message);
	}

}

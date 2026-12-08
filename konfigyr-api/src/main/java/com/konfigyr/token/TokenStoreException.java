package com.konfigyr.token;

import org.springframework.core.NestedRuntimeException;

import java.io.Serial;

/**
 * Exception thrown when the {@link TokenStore} fails to perform an operation.
 * <p>
 * This exception is thrown for failures that are not caused by the token key itself, such as a failure to
 * create the claims of a token key or to sign or verify it. Failures caused by the token key are reported
 * using the {@link UnknownTokenException}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see TokenStore
 * @see UnknownTokenException
 */
public class TokenStoreException extends NestedRuntimeException {

	@Serial
	private static final long serialVersionUID = 6728341905520386142L;

	/**
	 * Creates a new {@link TokenStoreException} with the given message.
	 *
	 * @param message the exception message
	 */
	public TokenStoreException(String message) {
		super(message);
	}

	/**
	 * Creates a new {@link TokenStoreException} with the given message and cause.
	 *
	 * @param message the exception message
	 * @param cause the cause of this exception
	 */
	public TokenStoreException(String message, Throwable cause) {
		super(message, cause);
	}

}

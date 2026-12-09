package com.konfigyr.hateoas;

import org.jspecify.annotations.NullMarked;
import org.springframework.validation.BindingResult;

import java.io.Serial;

/**
 * Unchecked exception that is thrown when an object violates the validation rules that can't be expressed
 * on the object itself.
 * <p>
 * It holds the {@link BindingResult} with the violations, which are returned as the field errors of the
 * {@code 400 Bad Request} response. The message of each error is resolved from its error code.
 * <p>
 * The exception is the unchecked counterpart of the {@link org.springframework.validation.BindException}.
 * It does not implement the {@link BindingResult}, callers should use {@link #getBindingResult()}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
public class BindingResultException extends RuntimeException {

	@Serial
	private static final long serialVersionUID = 7094423105172619348L;

	private final transient BindingResult bindingResult;

	/**
	 * Creates a new exception for the violations that are collected by the given {@link BindingResult}.
	 *
	 * @param bindingResult the violations, can't be {@literal null}
	 */
	public BindingResultException(BindingResult bindingResult) {
		super(bindingResult.toString());
		this.bindingResult = bindingResult;
	}

	/**
	 * Returns the violations that caused this exception.
	 *
	 * @return the binding result, never {@literal null}
	 */
	public BindingResult getBindingResult() {
		return bindingResult;
	}

}

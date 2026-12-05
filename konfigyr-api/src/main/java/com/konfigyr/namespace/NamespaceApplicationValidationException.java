package com.konfigyr.namespace;

import org.jspecify.annotations.NullMarked;
import org.springframework.validation.BindException;
import org.springframework.validation.BindingResult;

import java.io.Serial;

/**
 * Exception thrown when a {@link NamespaceApplicationDefinition} violates the rules of a
 * {@link NamespaceApplication}.
 * <p>
 * The exception is a {@link BindException}, so the violations are returned as field errors of
 * the {@code 400 Bad Request} response. The message of each error is resolved from its error code.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see NamespaceApplicationValidator
 */
@NullMarked
public class NamespaceApplicationValidationException extends BindException {

	@Serial
	private static final long serialVersionUID = 2287339457405013941L;

	/**
	 * Creates a new exception for the violations of a namespace application definition.
	 *
	 * @param errors the violations of the definition, can't be {@literal null}
	 */
	public NamespaceApplicationValidationException(BindingResult errors) {
		super(errors);
	}

}

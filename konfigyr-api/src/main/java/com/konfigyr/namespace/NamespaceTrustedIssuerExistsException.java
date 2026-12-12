package com.konfigyr.namespace;

import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Exception thrown when there was an attempt to create a {@link NamespaceTrustedIssuer} in a
 * {@link Namespace} that already trusts an issuer with the same issuer URI.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
public class NamespaceTrustedIssuerExistsException extends NamespaceException {

	@Serial
	private static final long serialVersionUID = 4189203571683745012L;

	/**
	 * Creates a new instance for the {@link NamespaceTrustedIssuerDefinition} that triggered the
	 * unique constraint violation.
	 *
	 * @param definition definition that triggered this exception, can't be {@code null}
	 * @param cause the unique constraint violation, can't be {@code null}
	 */
	public NamespaceTrustedIssuerExistsException(@NonNull NamespaceTrustedIssuerDefinition definition, @NonNull Throwable cause) {
		super(HttpStatus.CONFLICT, "Could not create namespace trusted issuer as one already exists with the following issuer URI: "
				+ definition.issuerUri(), cause);
	}

}

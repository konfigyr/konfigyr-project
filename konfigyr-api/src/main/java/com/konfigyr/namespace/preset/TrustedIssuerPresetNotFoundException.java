package com.konfigyr.namespace.preset;

import com.konfigyr.namespace.NamespaceException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Exception thrown when a {@link TrustedIssuerPreset} is not available.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
public class TrustedIssuerPresetNotFoundException extends NamespaceException {

	@Serial
	private static final long serialVersionUID = 6044198350127741089L;

	/**
	 * Creates a new instance when there is no {@link TrustedIssuerPreset} with the given identifier.
	 *
	 * @param id preset identifier, can't be {@code null}
	 */
	public TrustedIssuerPresetNotFoundException(String id) {
		super(HttpStatus.NOT_FOUND, "Could not find a trusted issuer preset with the following identifier: " + id);
	}

}

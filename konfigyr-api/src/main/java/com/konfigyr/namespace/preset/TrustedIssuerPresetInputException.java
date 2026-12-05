package com.konfigyr.namespace.preset;

import com.konfigyr.namespace.NamespaceException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Exception thrown when a value supplied for an input of a {@link TrustedIssuerPreset} is not valid.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
public class TrustedIssuerPresetInputException extends NamespaceException {

	@Serial
	private static final long serialVersionUID = -2310547721906385524L;

	/**
	 * Creates a new instance for the invalid input of the given preset.
	 *
	 * @param preset preset that rejected the value, can't be {@code null}
	 * @param input name of the input, can't be {@code null}
	 * @param reason why the value was rejected, can't be {@code null}
	 */
	public TrustedIssuerPresetInputException(TrustedIssuerPreset preset, String input, String reason) {
		super(HttpStatus.BAD_REQUEST, "Invalid '%s' for the '%s' trusted issuer preset: %s"
				.formatted(input, preset.id(), reason));
	}

}

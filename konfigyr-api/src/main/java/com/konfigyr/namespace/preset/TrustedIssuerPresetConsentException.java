package com.konfigyr.namespace.preset;

import com.konfigyr.namespace.NamespaceException;
import org.springframework.http.HttpStatus;

import java.io.Serial;

/**
 * Exception thrown when the consent flow of a {@link ConsentingTrustedIssuerPreset} can not be completed.
 * <p>
 * It is resolved as a {@code 400 Bad Request} problem detail.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
public class TrustedIssuerPresetConsentException extends NamespaceException {

	@Serial
	private static final long serialVersionUID = 4021973512446861904L;

	/**
	 * Creates a new instance for the failed consent of the given preset.
	 *
	 * @param preset preset of the consent flow, can't be {@code null}
	 * @param reason why the consent failed, can't be {@code null}
	 */
	public TrustedIssuerPresetConsentException(TrustedIssuerPreset preset, String reason) {
		super(HttpStatus.BAD_REQUEST, message(preset, reason));
	}

	/**
	 * Creates a new instance for the failed consent of the given preset with its cause.
	 *
	 * @param preset preset of the consent flow, can't be {@code null}
	 * @param reason why the consent failed, can't be {@code null}
	 * @param cause cause of the failure, can't be {@code null}
	 */
	public TrustedIssuerPresetConsentException(TrustedIssuerPreset preset, String reason, Throwable cause) {
		super(HttpStatus.BAD_REQUEST, message(preset, reason), cause);
	}

	private static String message(TrustedIssuerPreset preset, String reason) {
		return "Consent for the '%s' trusted issuer preset failed: %s".formatted(preset.id(), reason);
	}

}

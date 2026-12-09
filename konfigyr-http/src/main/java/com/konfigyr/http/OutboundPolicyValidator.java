package com.konfigyr.http;

import org.jspecify.annotations.NullMarked;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * Validates that a {@link URI} is permitted as the target of an outbound request.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
public interface OutboundPolicyValidator {

	/**
	 * Validates a URI that is given as a {@link String}.
	 * <p>
	 * A value that is not a syntactically valid {@link URI} is never permitted.
	 *
	 * @param uri the URI to be validated, can't be {@literal null}
	 * @return {@literal true} when the URI is permitted, {@literal false} otherwise
	 */
	default boolean validate(String uri) {
		try {
			return validate(new URI(uri));
		} catch (URISyntaxException ignore) {
			return false;
		}
	}

	/**
	 * Validates the given {@link URI}.
	 *
	 * @param uri the URI to be validated, can't be {@literal null}
	 * @return {@literal true} when the URI is permitted, {@literal false} otherwise
	 */
	boolean validate(URI uri);

}

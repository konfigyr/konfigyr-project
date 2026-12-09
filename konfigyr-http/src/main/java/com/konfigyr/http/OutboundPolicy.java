package com.konfigyr.http;

import org.jspecify.annotations.NullMarked;

import java.net.URI;

/**
 * Policy that decides whether an outbound request to a {@link URI} is permitted.
 * <p>
 * Implementations should fail closed. A {@link URI} that can not be evaluated must not be permitted.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
@FunctionalInterface
public interface OutboundPolicy {

	/**
	 * Checks if an outbound request to the given {@link URI} is permitted.
	 *
	 * @param uri the URI to be checked, can't be {@literal null}
	 * @return {@literal true} when the request is permitted, {@literal false} otherwise
	 */
	boolean permits(URI uri);

}

package com.konfigyr.http;

import lombok.RequiredArgsConstructor;
import org.apache.hc.client5.http.classic.ExecChain;
import org.apache.hc.client5.http.classic.ExecChainHandler;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.HttpException;
import org.apache.hc.core5.http.ProtocolException;
import org.jspecify.annotations.NullMarked;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collection;
import java.util.Locale;

/**
 * {@link OutboundPolicy} that permits a {@link URI} only when its scheme is one of the allowed schemes.
 * <p>
 * The allowed schemes are expected in lower case. The scheme of the {@link URI} is compared
 * in a case-insensitive manner. A {@link URI} without a scheme is not permitted.
 * <p>
 * The policy is also an {@link ExecChainHandler} that is registered in front of the connect step of
 * the Apache request execution chain. It is executed for the initial request and for every redirect.
 * A request that is not permitted fails with a {@link ProtocolException} before a connection is opened.
 * The exception message does not contain the full URI, as it can contain credentials.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see ExecChainHandler
 */
@NullMarked
@RequiredArgsConstructor
final class SchemaOutboundPolicy implements OutboundPolicy, ExecChainHandler {

	private final Collection<String> schemas;

	@Override
	public boolean permits(URI uri) {
		final String scheme = uri.getScheme();

		if (scheme == null) {
			return false;
		}

		return schemas.contains(scheme.toLowerCase(Locale.ROOT));
	}

	@Override
	public ClassicHttpResponse execute(
			ClassicHttpRequest request,
			ExecChain.Scope scope,
			ExecChain chain
	) throws IOException, HttpException {
		final URI uri;

		try {
			uri = request.getUri();
		} catch (URISyntaxException ex) {
			throw new ProtocolException("Outbound policy rejected a request with an invalid URI", ex);
		}

		if (!permits(uri)) {
			throw new ProtocolException("Outbound policy rejected a request to host '%s' using the '%s' scheme, allowed schemes are: %s"
					.formatted(uri.getHost(), uri.getScheme(), String.join(", ", schemas)));
		}

		return chain.proceed(request, scope);
	}

}

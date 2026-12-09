package com.konfigyr.http;

import lombok.RequiredArgsConstructor;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.jspecify.annotations.NullMarked;
import org.springframework.boot.http.client.InetAddressFilter;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;

/**
 * {@link OutboundPolicy} that permits a {@link URI} only when every address that its host
 * resolves to is accepted by the delegate {@link InetAddressFilter}.
 * <p>
 * A {@link URI} without a host, or with a host that can not be resolved, is not permitted.
 * <p>
 * Resolving the host is a point-in-time check. The policy is also an {@link InetAddressFilter}
 * so it can be applied to the addresses that are used when a connection is opened.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see InetAddressFilter
 */
@NullMarked
@RequiredArgsConstructor
final class InetAddressOutboundPolicy implements OutboundPolicy, InetAddressFilter {

	private final DnsResolver resolver = SystemDefaultDnsResolver.INSTANCE;
	private final InetAddressFilter delegate;

	@Override
	public boolean permits(URI uri) {
		if (uri.getHost() == null) {
			return false;
		}

		final InetAddress[] addresses;

		try {
			addresses = resolver.resolve(uri.getHost());
		} catch (UnknownHostException ignore) {
			return false;
		}

		return Arrays.stream(addresses).allMatch(delegate::matches);
	}

	@Override
	public boolean matches(InetAddress address) {
		return delegate.matches(address);
	}
}

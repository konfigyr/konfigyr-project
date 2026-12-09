package com.konfigyr.http;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;
import org.springframework.boot.http.client.InetAddressFilter;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Configuration properties of the HTTP client.
 * <p>
 * The {@link Outbound outbound} properties define which outbound requests are permitted, while
 * the {@link Pool pool} properties configure the connection pool of the HTTP client.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Data
@Validated
@ConfigurationProperties("konfigyr.http")
public class HttpProperties {

	/**
	 * Properties that define which outbound requests are permitted.
	 */
	@Valid
	@NestedConfigurationProperty
	private Outbound outbound = new Outbound();

	/**
	 * Properties that configure the HTTP client connection pool.
	 */
	@Valid
	@NestedConfigurationProperty
	private Pool pool = new Pool();

	/**
	 * Creates the address policy from the configured presets, allowed and blocked addresses.
	 *
	 * @return the address policy, never {@literal null}
	 */
	InetAddressOutboundPolicy toInetAddressPolicy() {
		final InetAddressFilter allowed = Stream.concat(presetsFilters(), allowedAddressesFilters())
				.reduce(InetAddressFilter::or)
				.orElseGet(InetAddressFilter::externalAddresses);

		return new InetAddressOutboundPolicy(blockedAddressesFilters().reduce(allowed, InetAddressFilter::and));
	}

	/**
	 * Creates the scheme policy from the configured schemes.
	 *
	 * @return the scheme policy, never {@literal null}
	 */
	SchemaOutboundPolicy toSchemaPolicy() {
		final Set<String> allowed = outbound.schemas.stream()
				.filter(Objects::nonNull)
				.map(Schema::value)
				.collect(Collectors.toUnmodifiableSet());

		return new SchemaOutboundPolicy(allowed);
	}

	private Stream<InetAddressFilter> presetsFilters() {
		return outbound.presets.stream()
				.filter(Objects::nonNull)
				.map(Preset::create)
				.reduce(InetAddressFilter::or)
				.stream();
	}

	private Stream<InetAddressFilter> allowedAddressesFilters() {
		return outbound.allowedAddresses.stream()
				.filter(StringUtils::hasText)
				.map(InetAddressFilter::of)
				.reduce(InetAddressFilter::or)
				.stream();
	}

	private Stream<InetAddressFilter> blockedAddressesFilters() {
		return outbound.blockedAddresses.stream()
				.filter(StringUtils::hasText)
				.map(InetAddressFilter::of)
				.map(InetAddressFilter::negate)
				.reduce(InetAddressFilter::and)
				.stream();
	}

	/**
	 * Properties that define which outbound requests are permitted.
	 * <p>
	 * Addresses are permitted when they match any of the presets or allowed addresses, and do not
	 * match any of the blocked addresses. When no preset or allowed address is configured, only
	 * external addresses are permitted.
	 */
	@Data
	public static class Outbound {

		/**
		 * Predefined address groups that are permitted. Defaults to external addresses only.
		 */
		private Set<Preset> presets = Set.of(Preset.EXTERNAL_ADDRESSES);

		/**
		 * URI schemes that are permitted. Defaults to {@code https} only.
		 */
		private Set<Schema> schemas = Set.of(Schema.HTTPS);

		/**
		 * Additional addresses that are permitted, regardless of the presets. Address may be
		 * either a full IP address (e.g. 192.168.1.1) or an IP address block specified using
		 * CIDR notations (for example 192.168.1.0/24). Both IPv4 and IPv6 addresses are supported.
		 */
		private Set<String> allowedAddresses = Set.of();

		/**
		 * Addresses that are never permitted. They take precedence over the presets and the
		 * allowed addresses. Address may be either a full IP address (e.g. 192.168.1.1) or an
		 * IP address block specified using CIDR notations (for example 192.168.1.0/24).
		 * Both IPv4 and IPv6 addresses are supported.
		 */
		private Set<String> blockedAddresses = Set.of();

	}

	/**
	 * Properties that configure the HTTP client connection pool.
	 * <p>
	 * The default limits match the defaults of the Apache HTTP client. The values are validated
	 * to be within reasonable bounds, so a misconfiguration fails the application startup.
	 */
	@Data
	public static class Pool {

		/**
		 * Maximum number of connections that the pool keeps open across all routes.
		 * Must be between 1 and 1000.
		 */
		@Min(1)
		@Max(1000)
		private int maxConnections = 25;

		/**
		 * Maximum number of connections that the pool keeps open for a single route.
		 * A route is a combination of the scheme, host and port. Must be between 1 and 1000,
		 * and can't exceed the maximum number of connections.
		 */
		@Min(1)
		@Max(1000)
		private int maxConnectionsPerRoute = 5;

		/**
		 * Maximum lifetime of a pooled connection, regardless of how recently it was used.
		 * Connections are not limited by their age when this is not set. Must be between
		 * 1 second and 24 hours.
		 */
		@DurationMin(seconds = 1)
		@DurationMax(hours = 24)
		private @Nullable Duration timeToLive;

		/**
		 * Period of inactivity after which a pooled connection is checked to be still usable
		 * before it is leased. The Apache HTTP client default is used when this is not set.
		 * Can't be negative and can't exceed 1 hour.
		 */
		@DurationMin(millis = 0)
		@DurationMax(hours = 1)
		private @Nullable Duration validateAfterInactivity;

		/**
		 * Period of inactivity after which a pooled connection is closed in the background.
		 * Idle connections are not evicted when this is not set. Must be between 1 second and 1 hour.
		 */
		@DurationMin(seconds = 1)
		@DurationMax(hours = 1)
		private @Nullable Duration evictIdleAfter;

		/**
		 * Validates that the per route limit does not exceed the total limit.
		 *
		 * @return {@literal true} when the per route limit is within the total limit
		 */
		@AssertTrue(message = "must not exceed the maximum number of connections")
		boolean isMaxConnectionsPerRouteWithinTotal() {
			return maxConnectionsPerRoute <= maxConnections;
		}

	}

	/**
	 * Predefined groups of addresses that can be permitted.
	 */
	@RequiredArgsConstructor
	public enum Preset {
		/**
		 * Matches every address. This disables the address restrictions of the preset.
		 */
		ALL(InetAddressFilter::all),

		/**
		 * Matches no address.
		 */
		NONE(InetAddressFilter::none),

		/**
		 * Matches multicast addresses.
		 */
		MULTICAST(InetAddressFilter::multicast),

		/**
		 * Matches external (non-private) addresses.
		 * <p>
		 * These are all routable addresses that are neither multicast nor special purpose addresses.
		 */
		EXTERNAL_ADDRESSES(InetAddressFilter::externalAddresses),

		/**
		 * Matches internal (private) addresses.
		 * <p>
		 * These are loopback addresses ({@code 127.0.0.0/8}, {@code ::1}), private IPv4 ranges
		 * ({@code 10.0.0.0/8}, {@code 172.16.0.0/12}, {@code 192.168.0.0/16}) and IPv6 unique
		 * local addresses ({@code fc00::/7}).
		 */
		INTERNAL_ADDRESSES(InetAddressFilter::internalAddresses),

		/**
		 * Matches all routable addresses. Only the unspecified (all zeros) address is not routable.
		 */
		ROUTABLE(InetAddressFilter::routable),

		/**
		 * Matches special purpose addresses as defined by
		 * <a href="https://www.rfc-editor.org/info/rfc6890">RFC 6890</a>.
		 */
		SPECIAL_PURPOSE(InetAddressFilter::specialPurpose);

		private final Supplier<InetAddressFilter> factory;

		/**
		 * Creates a new {@link InetAddressFilter} for this preset.
		 *
		 * @return the address filter, never {@literal null}
		 */
		final InetAddressFilter create() {
			return factory.get();
		}
	}

	/**
	 * URI schemes that can be permitted.
	 */
	@RequiredArgsConstructor
	public enum Schema {
		/**
		 * Plain HTTP requests, which are not encrypted. Should only be permitted in
		 * development setups.
		 */
		HTTP("http"),

		/**
		 * HTTP requests that are encrypted using TLS.
		 */
		HTTPS("https");

		private final String value;

		/**
		 * Returns the lower case URI scheme that this value represents.
		 *
		 * @return the URI scheme, never {@literal null}
		 */
		final String value() {
			return value;
		}
	}

}

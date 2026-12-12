package com.konfigyr.http;

import org.assertj.core.api.AbstractObjectAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.http.client.InetAddressFilter;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

class HttpPropertiesTest {

	HttpProperties properties;

	@BeforeEach
	void setup() {
		properties = new HttpProperties();
	}

	@Test
	@DisplayName("the INTERNAL_ADDRESSES preset allows private ranges but not public ones")
	void internalAddressesPreset() {
		properties.getOutbound().setPresets(Set.of(HttpProperties.Preset.INTERNAL_ADDRESSES));

		assertThatFilter()
				.allowed("10.3.0.1")
				.blocked("93.184.216.34");
	}

	@Test
	@DisplayName("the ALL preset allows every address, including metadata")
	void allPresetAllowsEverything() {
		properties.getOutbound().setPresets(Set.of(HttpProperties.Preset.ALL));

		assertThatFilter()
				.allowed("127.0.0.1")
				.allowed("169.254.169.254");
	}

	@ParameterizedTest(name = "{0} is {1}")
	@CsvSource({
			"93.184.216.34, allowed",      // public
			"127.0.0.1, blocked",          // loopback
			"::1, blocked",                // IPv6 loopback
			"10.3.0.1, blocked",           // RFC1918
			"172.16.0.1, blocked",         // RFC1918
			"192.168.1.1, blocked",        // RFC1918
			"169.254.169.254, blocked",    // cloud metadata (link-local)
			"100.64.0.1, blocked",         // CGNAT shared range
			"224.0.0.1, blocked"           // multicast
	})
	@DisplayName("should allow external ip addresses only with default configuration")
	void externalAddressesPresetIsTheDefault(String address, String expectation) throws UnknownHostException {
		boolean expected = expectation.equals("allowed");

		assertThat(properties.toInetAddressPolicy().matches(InetAddress.getByName(address)))
				.as("The %s address should be %s", address, expectation)
				.isEqualTo(expected);
	}

	@Test
	@DisplayName("should allow address using a configured CIDR allowlist")
	void extendsAllowlistWithConfiguredCidr() {
		properties.getOutbound().setAllowedAddresses(Set.of("10.20.0.0/24"));

		assertThatFilter()
				.allowed("10.20.0.5")
				.allowed("93.184.216.34")
				.blocked("10.21.0.1")
				.blocked("169.254.169.254");
	}

	@Test
	@DisplayName("should ignore blank entries when configuring allowed addresses")
	void ignoresBlankEntries() {
		properties.getOutbound().setAllowedAddresses(Set.of("", "   ", "10.20.0.0/24"));

		assertThatFilter()
				.allowed("10.20.0.1");
	}

	@Test
	@DisplayName("blocked address range is subtracted individually")
	void subtractsEachBlockedRangeIndividually() {
		properties.getOutbound().setAllowedAddresses(Set.of("10.0.0.0/8"));
		properties.getOutbound().setBlockedAddresses(Set.of("10.1.0.0/16", "10.2.0.0/16"));

		assertThatFilter()
				.blocked("10.1.2.3")
				.blocked("10.2.2.3")
				.allowed("10.3.0.1")
				.blocked("169.254.169.254");
	}

	@Test
	@DisplayName("blocking internal address ranges does not open the filter")
	void blockingInternalRangesDoesNotOpenFilter() {
		properties.getOutbound().setBlockedAddresses(Set.of("10.0.0.0/8", "192.168.0.0/16"));

		assertThatFilter()
				.blocked("127.0.0.1")
				.blocked("10.1.2.3")
				.blocked("192.168.1.1")
				.blocked("169.254.169.254")
				.allowed("93.184.216.34");
	}

	@Test
	@DisplayName("single blocked host is subtracted from an allowed range")
	void subtractsSingleHostFromAllowedRange() {
		properties.getOutbound().setAllowedAddresses(Set.of("10.20.0.0/24"));
		properties.getOutbound().setBlockedAddresses(Set.of("10.20.0.5/32"));

		assertThatFilter()
				.blocked("10.20.0.5")
				.allowed("10.20.0.6");
	}

	@Test
	@DisplayName("a blocked host inside an allowed subnet wins over the allowlist")
	void blockedHostWinsOverAllowedSubnet() {
		properties.getOutbound().setPresets(Set.of(HttpProperties.Preset.EXTERNAL_ADDRESSES));
		properties.getOutbound().setAllowedAddresses(Set.of("10.20.0.0/24"));
		properties.getOutbound().setBlockedAddresses(Set.of("10.20.0.5/32"));

		assertThatFilter()
				.allowed("93.184.216.34")    // public via preset
				.allowed("10.20.0.6")         // inside allowed subnet
				.blocked("10.20.0.5")         // blocked host wins
				.blocked("10.21.0.1")         // outside allowed subnet
				.blocked("169.254.169.254");  // metadata
	}

	@Test
	@DisplayName("blocked ranges subtract from both preset-derived and explicitly allowed ranges")
	void blockedRangesSubtractFromPresetsAndAllowed() {
		properties.getOutbound().setPresets(Set.of(HttpProperties.Preset.EXTERNAL_ADDRESSES));
		properties.getOutbound().setAllowedAddresses(Set.of("10.0.0.0/8"));
		properties.getOutbound().setBlockedAddresses(Set.of("10.1.0.0/16", "10.2.0.0/16", "93.184.216.0/24"));

		assertThatFilter()
				.allowed("10.3.0.1")
				.allowed("8.8.8.8")
				.blocked("10.1.2.3")
				.blocked("10.2.2.3")
				.blocked("93.184.216.34")     // even a public range can be blocked
				.blocked("169.254.169.254");
	}

	@Test
	@DisplayName("a blocked range covering the whole allowed range disables it")
	void blockedRangeCanDisableAllowedRange() {
		properties.getOutbound().setPresets(Set.of(HttpProperties.Preset.EXTERNAL_ADDRESSES));
		properties.getOutbound().setAllowedAddresses(Set.of("10.0.0.0/8"));
		properties.getOutbound().setBlockedAddresses(Set.of("10.0.0.0/8"));

		assertThatFilter()
				.blocked("10.3.0.1")
				.allowed("93.184.216.34")
				.blocked("169.254.169.254");
	}

	@Test
	@DisplayName("INTERNAL_ADDRESSES preset plus one allowed public host plus a blocked subnet")
	void internalPresetWithAllowedPublicHostAndBlockedSubnet() {
		properties.getOutbound().setPresets(Set.of(HttpProperties.Preset.INTERNAL_ADDRESSES));
		properties.getOutbound().setAllowedAddresses(Set.of("203.0.113.10/32"));
		properties.getOutbound().setBlockedAddresses(Set.of("10.1.0.0/16"));

		assertThatFilter()
				.allowed("10.3.0.1")          // internal via preset
				.allowed("203.0.113.10")      // explicitly allowed public host
				.blocked("10.1.2.3")          // blocked subnet
				.blocked("8.8.8.8");          // any other public host
	}

	@Test
	@DisplayName("multiple presets are unioned before blocked ranges are subtracted")
	void multiplePresetsAreUnioned() {
		properties.getOutbound().setPresets(Set.of(HttpProperties.Preset.EXTERNAL_ADDRESSES, HttpProperties.Preset.INTERNAL_ADDRESSES));
		properties.getOutbound().setAllowedAddresses(Set.of());
		properties.getOutbound().setBlockedAddresses(Set.of("10.1.0.0/16"));

		assertThatFilter()
				.allowed("93.184.216.34")
				.allowed("10.3.0.1")
				.blocked("10.1.2.3")
				.blocked("224.0.0.1");        // multicast matches neither preset
	}

	@Test
	@DisplayName("IPv6 allowed and blocked ranges compose the same way")
	void ipv6RangesCompose() {
		properties.getOutbound().setPresets(Set.of(HttpProperties.Preset.EXTERNAL_ADDRESSES));
		properties.getOutbound().setAllowedAddresses(Set.of("2001:db8::/32"));
		properties.getOutbound().setBlockedAddresses(Set.of("2001:db8::1/128", "64:ff9b::a00:1"));

		assertThatFilter()
				.allowed("2001:db8::2")
				.blocked("2001:db8::1")
				.blocked("64:ff9b::a00:1")   // NAT64-embedded 10.0.0.1
				.allowed("2606:4700:4700::1111")
				.blocked("169.254.169.254");
	}

	@Test
	@DisplayName("overlapping blocked ranges each subtract")
	void overlappingBlockedRangesEachSubtract() {
		properties.getOutbound().setPresets(Set.of(HttpProperties.Preset.EXTERNAL_ADDRESSES));
		properties.getOutbound().setAllowedAddresses(Set.of("10.0.0.0/8"));
		properties.getOutbound().setBlockedAddresses(Set.of("10.1.0.0/16", "10.1.2.0/24"));

		assertThatFilter()
				.blocked("10.1.2.3")
				.blocked("10.1.3.3")
				.allowed("10.2.0.1");
	}

	@Test
	@DisplayName("blank entries in any of the three sets are ignored")
	void blankEntriesIgnoredEverywhere() {
		properties.getOutbound().setPresets(Set.of(HttpProperties.Preset.EXTERNAL_ADDRESSES));
		properties.getOutbound().setAllowedAddresses(Set.of("", "10.20.0.0/24"));
		properties.getOutbound().setBlockedAddresses(Set.of("   ", "10.20.0.5/32"));

		assertThatFilter()
				.allowed("10.20.0.6")
				.blocked("10.20.0.5")
				.allowed("93.184.216.34");
	}

	@Test
	@DisplayName("empty presets with allowed addresses does not add the external default")
	void emptyPresetsDisablesExternalFallback() {
		properties.getOutbound().setPresets(Set.of());
		properties.getOutbound().setAllowedAddresses(Set.of("10.20.0.0/24"));
		properties.getOutbound().setBlockedAddresses(Set.of("10.20.0.5/32"));

		assertThatFilter()
				.allowed("10.20.0.6")
				.blocked("10.20.0.5")
				.blocked("93.184.216.34")    // no EXTERNAL_ADDRESSES fallback
				.blocked("169.254.169.254");
	}

	@ParameterizedTest(name = "{0} is {1}")
	@CsvSource({
			"https://example.com, permitted",
			"HTTPS://example.com, permitted",   // schemes are case-insensitive
			"http://example.com, rejected",
			"ftp://example.com, rejected",
			"file:///etc/passwd, rejected",
			"mailto:admin@example.com, rejected",
			"//example.com/path, rejected",     // no scheme
			"/relative/path, rejected"          // no scheme
	})
	@DisplayName("should only permit HTTPS URIs with default configuration")
	void httpsSchemaIsTheDefault(String uri, String expectation) {
		assertThat(properties.toSchemaPolicy().permits(URI.create(uri)))
				.as("The %s URI should be %s", uri, expectation)
				.isEqualTo(expectation.equals("permitted"));
	}

	@Test
	@DisplayName("should permit every configured schema")
	void permitsConfiguredSchemas() {
		properties.getOutbound().setSchemas(Set.of(HttpProperties.Schema.HTTP, HttpProperties.Schema.HTTPS));

		final SchemaOutboundPolicy policy = properties.toSchemaPolicy();

		assertThat(policy.permits(URI.create("http://example.com"))).isTrue();
		assertThat(policy.permits(URI.create("https://example.com"))).isTrue();
		assertThat(policy.permits(URI.create("ftp://example.com"))).isFalse();
	}

	@Test
	@DisplayName("should not permit the HTTPS schema when it is not configured")
	void rejectsSchemasThatAreNotConfigured() {
		properties.getOutbound().setSchemas(Set.of(HttpProperties.Schema.HTTP));

		final SchemaOutboundPolicy policy = properties.toSchemaPolicy();

		assertThat(policy.permits(URI.create("http://example.com"))).isTrue();
		assertThat(policy.permits(URI.create("https://example.com"))).isFalse();
	}

	@Test
	@DisplayName("should reject every URI when no schemas are configured")
	void rejectsEverythingWithoutSchemas() {
		properties.getOutbound().setSchemas(Set.of());

		final SchemaOutboundPolicy policy = properties.toSchemaPolicy();

		assertThat(policy.permits(URI.create("https://example.com"))).isFalse();
		assertThat(policy.permits(URI.create("http://example.com"))).isFalse();
	}

	@Test
	@DisplayName("should ignore null schemas when creating the schema policy")
	void ignoresNullSchemas() {
		properties.getOutbound().setSchemas(new HashSet<>(Arrays.asList(HttpProperties.Schema.HTTPS, null)));

		final SchemaOutboundPolicy policy = properties.toSchemaPolicy();

		assertThat(policy.permits(URI.create("https://example.com"))).isTrue();
		assertThat(policy.permits(URI.create("http://example.com"))).isFalse();
	}

	@Test
	@DisplayName("should use the Apache default pool limits and no time limits by default")
	void poolDefaults() {
		assertThat(properties.getPool())
				.returns(25, HttpProperties.Pool::getMaxConnections)
				.returns(5, HttpProperties.Pool::getMaxConnectionsPerRoute)
				.returns(null, HttpProperties.Pool::getTimeToLive)
				.returns(null, HttpProperties.Pool::getValidateAfterInactivity)
				.returns(null, HttpProperties.Pool::getEvictIdleAfter);
	}

	InetAddressFilterAssert assertThatFilter() {
		return new InetAddressFilterAssert(properties);
	}

	private static final class InetAddressFilterAssert extends AbstractObjectAssert<InetAddressFilterAssert, InetAddressFilter> {

		InetAddressFilterAssert(HttpProperties properties) {
			this(properties.toInetAddressPolicy());
		}

		InetAddressFilterAssert(InetAddressFilter filter) {
			super(filter, InetAddressFilterAssert.class);
		}

		InetAddressFilterAssert allowed(String address) {
			try {
				return allowed(InetAddress.getByName(address));
			} catch (UnknownHostException ex) {
				return fail(ex);
			}
		}

		InetAddressFilterAssert allowed(InetAddress address) {
			assertThat(actual.matches(address))
					.as("Should allow the following address: %s", address)
					.isTrue();
			return myself;
		}

		InetAddressFilterAssert blocked(String address) {
			try {
				return blocked(InetAddress.getByName(address));
			} catch (UnknownHostException ex) {
				return fail(ex);
			}
		}

		InetAddressFilterAssert blocked(InetAddress address) {
			assertThat(actual.matches(address))
					.as("Should block the following address: %s", address)
					.isFalse();
			return myself;
		}
	}
}

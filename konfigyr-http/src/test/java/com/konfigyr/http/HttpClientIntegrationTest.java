package com.konfigyr.http;

import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.apache.hc.client5.http.classic.HttpClient;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.client.FilteredHostException;
import org.springframework.boot.http.client.autoconfigure.HttpClientAutoConfiguration;
import org.springframework.boot.http.client.autoconfigure.imperative.ImperativeHttpClientAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.net.URI;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * Verifies that the outbound policies are enforced by the auto-configured HTTP client, using
 * real requests to a local server. The loopback address is explicitly allowed, as all of the
 * addresses that are not external are blocked by default.
 */
class HttpClientIntegrationTest {

	@RegisterExtension
	static WireMockExtension wiremock = WireMockExtension.newInstance()
			.options(WireMockConfiguration.wireMockConfig().dynamicPort())
			.configureStaticDsl(true)
			.build();

	final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
			AutoConfigurations.of(
					HttpAutoConfiguration.class,
					HttpClientAutoConfiguration.class,
					ImperativeHttpClientAutoConfiguration.class,
					RestClientAutoConfiguration.class
			)
	).withPropertyValues(
			"konfigyr.http.outbound.allowed-addresses=127.0.0.1/32",
			"spring.http.clients.connect-timeout=2s"
	);

	@BeforeEach
	void setup() {
		wiremock.stubFor(get(urlPathEqualTo("/ok"))
				.willReturn(aResponse().withStatus(200).withBody("ok")));

		wiremock.stubFor(get(urlPathEqualTo("/to-https"))
				.willReturn(aResponse().withStatus(302).withHeader("Location", url("https", "127.0.0.1", "/ok"))));

		wiremock.stubFor(get(urlPathEqualTo("/to-internal"))
				.willReturn(aResponse().withStatus(302).withHeader("Location", url("http", "10.255.255.1", "/ok"))));
	}

	@Test
	@DisplayName("should use the Apache HTTP client by default")
	void shouldUseApacheHttpClientByDefault() {
		runner.run(ctx -> assertThat(ctx)
				.hasNotFailed()
				.getBean(ClientHttpRequestFactory.class)
				.isInstanceOf(HttpComponentsClientHttpRequestFactory.class)
		);
	}

	@Test
	@DisplayName("should fail to start when an HTTP client other than Apache is configured")
	void shouldFailWhenHttpClientIsNotApache() {
		runner.withPropertyValues("spring.http.clients.imperative.factory=jdk").run(ctx -> assertThat(ctx)
				.hasFailed()
				.getFailure()
				.hasRootCauseInstanceOf(IllegalStateException.class)
				.rootCause()
				.hasMessageContaining("Apache HTTP client is required")
				.hasMessageContaining("spring.http.clients.imperative.factory")
		);
	}

	@Test
	@DisplayName("should execute requests that are permitted by the policies")
	void shouldExecutePermittedRequests() {
		runner.withPropertyValues("konfigyr.http.outbound.schemas=http").run(ctx -> {
			assertThat(ctx).hasNotFailed();

			assertThat(request(ctx.getBean(RestClient.Builder.class), "/ok")).isEqualTo("ok");

			wiremock.verify(1, getRequestedFor(urlPathEqualTo("/ok")));
		});
	}

	@Test
	@DisplayName("should reject requests with a scheme that is not permitted before they are sent")
	void shouldRejectRequestsWithSchemeThatIsNotPermitted() {
		runner.run(ctx -> {
			assertThat(ctx).hasNotFailed();

			assertThatExceptionOfType(ResourceAccessException.class)
					.isThrownBy(() -> request(ctx.getBean(RestClient.Builder.class), "/ok"))
					.havingRootCause()
					.withMessageContaining("Outbound policy rejected");

			wiremock.verify(0, getRequestedFor(urlPathEqualTo("/ok")));
		});
	}

	@Test
	@DisplayName("should reject redirects to a scheme that is not permitted")
	void shouldRejectRedirectsToSchemeThatIsNotPermitted() {
		runner.withPropertyValues("konfigyr.http.outbound.schemas=http").run(ctx -> {
			assertThat(ctx).hasNotFailed();

			assertThatExceptionOfType(ResourceAccessException.class)
					.isThrownBy(() -> request(ctx.getBean(RestClient.Builder.class), "/to-https"))
					.havingRootCause()
					.withMessageContaining("Outbound policy rejected");

			wiremock.verify(1, getRequestedFor(urlPathEqualTo("/to-https")));
			wiremock.verify(0, getRequestedFor(urlPathEqualTo("/ok")));
		});
	}

	@Test
	@DisplayName("should reject redirects to an address that is not permitted")
	void shouldRejectRedirectsToAddressThatIsNotPermitted() {
		runner.withPropertyValues("konfigyr.http.outbound.schemas=http").run(ctx -> {
			assertThat(ctx).hasNotFailed();

			assertThatExceptionOfType(FilteredHostException.class)
					.isThrownBy(() -> request(ctx.getBean(RestClient.Builder.class), "/to-internal"))
					.returns("10.255.255.1", FilteredHostException::getHost);

			wiremock.verify(1, getRequestedFor(urlPathEqualTo("/to-internal")));
			wiremock.verify(0, getRequestedFor(urlPathEqualTo("/ok")));
		});
	}

	@Test
	@DisplayName("should not send requests to an address that is not permitted")
	void shouldNotSendRequestsToAddressThatIsNotPermitted() {
		runner.withPropertyValues(
				"konfigyr.http.outbound.schemas=http",
				"konfigyr.http.outbound.allowed-addresses="
		).run(ctx -> {
			assertThat(ctx).hasNotFailed();

			assertThatExceptionOfType(FilteredHostException.class)
					.isThrownBy(() -> request(ctx.getBean(RestClient.Builder.class), "/ok"))
					.returns("127.0.0.1", FilteredHostException::getHost);

			wiremock.verify(0, getRequestedFor(urlPathEqualTo("/ok")));
		});
	}

	@ParameterizedTest(name = "should not connect to: {0}")
	@ValueSource(strings = {
			"localhost",
			"10.0.0.1",
			"169.254.169.254",
			"[::1]",
			"[fd00::1]",
			"[::ffff:127.0.0.1]",
			"[::ffff:169.254.169.254]"
	})
	void shouldNotConnectToInternalHosts(String host) {
		runner.withPropertyValues(
				"konfigyr.http.outbound.schemas=http",
				"konfigyr.http.outbound.allowed-addresses="
		).run(ctx -> {
			assertThat(ctx).hasNotFailed();

			assertThatExceptionOfType(FilteredHostException.class)
					.isThrownBy(() -> ctx.getBean(RestClient.Builder.class).build().get()
							.uri(URI.create(url("http", host, "/ok"))).retrieve().body(String.class));

			wiremock.verify(0, getRequestedFor(urlPathEqualTo("/ok")));
		});
	}

	@Test
	@DisplayName("should use the Apache default pool limits by default")
	void shouldUseDefaultPoolLimits() {
		runner.run(ctx -> {
			assertThat(ctx).hasNotFailed();

			assertThat(connectionManager(ctx.getBean(ClientHttpRequestFactory.class)))
					.returns(25, PoolingHttpClientConnectionManager::getMaxTotal)
					.returns(5, PoolingHttpClientConnectionManager::getDefaultMaxPerRoute);
		});
	}

	@Test
	@DisplayName("should configure the connection pool using the configured properties")
	void shouldConfigureConnectionPool() {
		runner.withPropertyValues(
				"konfigyr.http.pool.max-connections=40",
				"konfigyr.http.pool.max-connections-per-route=10",
				"konfigyr.http.pool.time-to-live=5m",
				"konfigyr.http.pool.validate-after-inactivity=3s",
				"konfigyr.http.pool.evict-idle-after=30s"
		).run(ctx -> {
			assertThat(ctx).hasNotFailed();

			assertThat(connectionManager(ctx.getBean(ClientHttpRequestFactory.class)))
					.returns(40, PoolingHttpClientConnectionManager::getMaxTotal)
					.returns(10, PoolingHttpClientConnectionManager::getDefaultMaxPerRoute);
		});
	}

	static PoolingHttpClientConnectionManager connectionManager(ClientHttpRequestFactory factory) {
		final HttpClient client = ((HttpComponentsClientHttpRequestFactory) factory).getHttpClient();
		return (PoolingHttpClientConnectionManager) ReflectionTestUtils.getField(client, "connManager");
	}

	static String request(RestClient.Builder builder, String path) {
		return builder.build().get().uri(url("http", "127.0.0.1", path)).retrieve().body(String.class);
	}

	static String url(String scheme, String host, String path) {
		return "%s://%s:%d%s".formatted(scheme, host, wiremock.getPort(), path);
	}

}

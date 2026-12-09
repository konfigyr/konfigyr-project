package com.konfigyr.http;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.client.InetAddressFilter;
import org.springframework.boot.http.client.autoconfigure.ClientHttpRequestFactoryBuilderCustomizer;
import org.springframework.boot.http.client.autoconfigure.HttpClientAutoConfiguration;
import org.springframework.boot.http.client.autoconfigure.imperative.ImperativeHttpClientAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class HttpAutoConfigurationTest {

	final ApplicationContextRunner runner = new ApplicationContextRunner().withConfiguration(
			AutoConfigurations.of(HttpAutoConfiguration.class)
	);

	@Test
	@DisplayName("should be registered as an auto-configuration that runs before the HTTP client auto-configurations")
	void shouldBeOrderedBeforeHttpClientAutoConfigurations() {
		assertThat(HttpAutoConfiguration.class.getAnnotation(AutoConfiguration.class).before())
				.containsExactlyInAnyOrder(
						HttpClientAutoConfiguration.class,
						ImperativeHttpClientAutoConfiguration.class,
						RestClientAutoConfiguration.class
				);
	}

	@Test
	@DisplayName("should register outbound policies, validator and the HTTP client builder customizer")
	void shouldRegisterBeans() {
		runner.run(ctx -> assertThat(ctx)
				.hasNotFailed()
				.hasSingleBean(HttpAutoConfiguration.class)
				.hasSingleBean(HttpProperties.class)
				.hasSingleBean(InetAddressFilter.class)
				.hasSingleBean(InetAddressOutboundPolicy.class)
				.hasSingleBean(SchemaOutboundPolicy.class)
				.hasSingleBean(OutboundPolicyValidator.class)
				.hasSingleBean(ClientHttpRequestFactoryBuilderCustomizer.class)
				.getBeans(OutboundPolicy.class)
				.hasSize(2)
		);
	}

	@Test
	@DisplayName("should bind the connection pool properties")
	void shouldBindPoolProperties() {
		runner.withPropertyValues(
				"konfigyr.http.pool.max-connections=40",
				"konfigyr.http.pool.max-connections-per-route=10",
				"konfigyr.http.pool.time-to-live=5m",
				"konfigyr.http.pool.validate-after-inactivity=3s",
				"konfigyr.http.pool.evict-idle-after=30s"
		).run(ctx -> assertThat(ctx.getBean(HttpProperties.class).getPool())
				.returns(40, HttpProperties.Pool::getMaxConnections)
				.returns(10, HttpProperties.Pool::getMaxConnectionsPerRoute)
				.returns(Duration.ofMinutes(5), HttpProperties.Pool::getTimeToLive)
				.returns(Duration.ofSeconds(3), HttpProperties.Pool::getValidateAfterInactivity)
				.returns(Duration.ofSeconds(30), HttpProperties.Pool::getEvictIdleAfter)
		);
	}

	@ParameterizedTest(name = "{0}")
	@ValueSource(strings = {
			"konfigyr.http.pool.max-connections=0",
			"konfigyr.http.pool.max-connections=1001",
			"konfigyr.http.pool.max-connections-per-route=0",
			"konfigyr.http.pool.max-connections-per-route=1001",
			"konfigyr.http.pool.max-connections-per-route=26",
			"konfigyr.http.pool.time-to-live=0s",
			"konfigyr.http.pool.time-to-live=25h",
			"konfigyr.http.pool.validate-after-inactivity=-1s",
			"konfigyr.http.pool.validate-after-inactivity=2h",
			"konfigyr.http.pool.evict-idle-after=0s",
			"konfigyr.http.pool.evict-idle-after=2h"
	})
	@DisplayName("should fail to start when the connection pool properties are out of bounds")
	void shouldRejectPoolPropertiesOutOfBounds(String property) {
		runner.withPropertyValues(property).run(ctx -> assertThat(ctx)
				.hasFailed()
				.getFailure()
				.hasStackTraceContaining("konfigyr.http")
				.hasStackTraceContaining("pool.")
		);
	}

	@Test
	@DisplayName("should accept connection pool properties at the bounds")
	void shouldAcceptPoolPropertiesAtBounds() {
		runner.withPropertyValues(
				"konfigyr.http.pool.max-connections=1000",
				"konfigyr.http.pool.max-connections-per-route=1000",
				"konfigyr.http.pool.time-to-live=24h",
				"konfigyr.http.pool.validate-after-inactivity=0s",
				"konfigyr.http.pool.evict-idle-after=1s"
		).run(ctx -> assertThat(ctx).hasNotFailed());
	}

	@Test
	@DisplayName("should back off when the outbound policy validator is already defined")
	void shouldBackOffWhenValidatorIsDefined() {
		runner.withUserConfiguration(CustomValidatorConfiguration.class).run(ctx -> assertThat(ctx)
				.hasNotFailed()
				.hasSingleBean(OutboundPolicyValidator.class)
				.getBean(OutboundPolicyValidator.class)
				.isSameAs(CustomValidatorConfiguration.VALIDATOR)
		);
	}

	@Test
	@DisplayName("should validate URIs using the default configuration")
	void shouldValidateUsingDefaultConfiguration() {
		runner.run(ctx -> {
			final OutboundPolicyValidator validator = ctx.getBean(OutboundPolicyValidator.class);

			assertThat(validator.validate("https://93.184.216.34")).isTrue();
			assertThat(validator.validate("http://93.184.216.34")).isFalse();
			assertThat(validator.validate("https://127.0.0.1")).isFalse();
			assertThat(validator.validate("https://[::1]")).isFalse();
			assertThat(validator.validate("https://10.0.0.1")).isFalse();
			assertThat(validator.validate("https://169.254.169.254")).isFalse();
			assertThat(validator.validate("https://[::ffff:127.0.0.1]")).isFalse();
			assertThat(validator.validate("https://[::ffff:169.254.169.254]")).isFalse();
			assertThat(validator.validate("https://[fd00::1]")).isFalse();
			assertThat(validator.validate("https://localhost")).isFalse();
			assertThat(validator.validate("/relative")).isFalse();
		});
	}

	@Test
	@DisplayName("should validate URIs using the configured properties")
	void shouldValidateUsingConfiguredProperties() {
		runner.withPropertyValues(
				"konfigyr.http.outbound.schemas=http,https",
				"konfigyr.http.outbound.allowed-addresses=10.20.0.0/24",
				"konfigyr.http.outbound.blocked-addresses=10.20.0.5/32"
		).run(ctx -> {
			final OutboundPolicyValidator validator = ctx.getBean(OutboundPolicyValidator.class);

			assertThat(validator.validate("http://93.184.216.34")).isTrue();
			assertThat(validator.validate("https://10.20.0.6")).isTrue();
			assertThat(validator.validate("https://10.20.0.5")).isFalse();
			assertThat(validator.validate("https://10.21.0.1")).isFalse();
			assertThat(validator.validate("ftp://93.184.216.34")).isFalse();
		});
	}

	@Configuration(proxyBeanMethods = false)
	static class CustomValidatorConfiguration {

		static final OutboundPolicyValidator VALIDATOR = uri -> true;

		@Bean
		OutboundPolicyValidator customOutboundPolicyValidator() {
			return VALIDATOR;
		}

	}

}

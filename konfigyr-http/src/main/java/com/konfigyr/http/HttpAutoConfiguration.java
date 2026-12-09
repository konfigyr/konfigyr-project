package com.konfigyr.http;

import lombok.RequiredArgsConstructor;
import org.apache.hc.client5.http.classic.ExecChainHandler;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.impl.ChainElement;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.TimeValue;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.client.HttpComponentsClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.InetAddressFilter;
import org.springframework.boot.http.client.autoconfigure.ClientHttpRequestFactoryBuilderCustomizer;
import org.springframework.boot.http.client.autoconfigure.HttpClientAutoConfiguration;
import org.springframework.boot.http.client.autoconfigure.imperative.ImperativeHttpClientAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.util.ClassUtils;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Auto-configuration of the HTTP client infrastructure.
 * <p>
 * It registers the {@link OutboundPolicy outbound policies} that are created from
 * {@link HttpProperties} and applies them to the HTTP client.
 * <p>
 * The imperative HTTP client must be the Apache HTTP client, the application fails to start if
 * another client is configured. The {@link InetAddressFilter}
 * is applied by the client when it resolves host names, which covers redirects and DNS rebinding.
 * Other policies are applied to every request that the client executes, including redirects.
 * <p>
 * This auto-configuration is applied before the HTTP client and {@code RestClient}
 * auto-configurations so that the policies are available when they run.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@RequiredArgsConstructor
@AutoConfiguration(before = {
		HttpClientAutoConfiguration.class,
		ImperativeHttpClientAutoConfiguration.class,
		RestClientAutoConfiguration.class
})
@EnableConfigurationProperties(HttpProperties.class)
public class HttpAutoConfiguration {

	private final HttpProperties properties;

	/**
	 * Creates the policy that restricts the addresses a host can resolve to.
	 *
	 * @return the address policy
	 */
	@Bean
	InetAddressOutboundPolicy inetAddressOutboundPolicy() {
		return properties.toInetAddressPolicy();
	}

	/**
	 * Creates the policy that restricts the schemes of outbound requests.
	 *
	 * @return the scheme policy
	 */
	@Bean
	SchemaOutboundPolicy schemaOutboundPolicy() {
		return properties.toSchemaPolicy();
	}

	/**
	 * Creates the validator that applies all registered {@link OutboundPolicy} beans.
	 *
	 * @param policies the registered policies
	 * @return the outbound policy validator
	 */
	@Bean
	@ConditionalOnMissingBean
	OutboundPolicyValidator outboundPolicyValidator(ObjectProvider<OutboundPolicy> policies) {
		return new DefaultOutboundPolicyValidator(policies.stream().toList());
	}

	/**
	 * Creates the customizer that requires the Apache HTTP client and registers the request
	 * policies on it.
	 * <p>
	 * The application fails to start with an {@link IllegalStateException} when the builder is
	 * for any other HTTP client, as the policies can't be enforced by it.
	 *
	 * @param policies the registered policies, only the ones that are exec chain handlers are applied
	 *                 to every request, including redirects
	 * @return the request factory builder customizer
	 */
	@Bean
	ClientHttpRequestFactoryBuilderCustomizer<?> apacheHttpBuilderCustomizer(ObjectProvider<OutboundPolicy> policies) {
		return builder -> {
			if (!(builder instanceof HttpComponentsClientHttpRequestFactoryBuilder apache)) {
				throw new IllegalStateException(("The Apache HTTP client is required to enforce the outbound policies, "
						+ "but the '%s' is configured. Remove the 'spring.http.clients.imperative.factory' "
						+ "property or set it to 'http-components'.").formatted(builder.getClass().getSimpleName()));
			}

			return apache
					.withHttpClientCustomizer(createOutboundPolicyCustomizer(policies))
					.withHttpClientCustomizer(createHttpClientCustomizer(properties.getPool()))
					.withConnectionConfigCustomizer(createConnectionConfigCustomizer(properties.getPool()))
					.withConnectionManagerCustomizer(createConnectionManagerCustomizer(properties.getPool()));
		};
	}

	private static Consumer<HttpClientBuilder> createOutboundPolicyCustomizer(ObjectProvider<OutboundPolicy> policies) {
		final List<ExecChainHandler> handlers = policies.stream()
				.filter(ExecChainHandler.class::isInstance)
				.map(ExecChainHandler.class::cast)
				.toList();

		return client -> handlers.forEach(handler -> {
			final String name = "outbound-policy-" + ClassUtils.getUserClass(handler).getSimpleName();
			client.addExecInterceptorBefore(ChainElement.CONNECT.name(), name, handler);
		});
	}

	private static Consumer<HttpClientBuilder> createHttpClientCustomizer(HttpProperties.Pool pool) {
		return client -> {
			if (pool.getEvictIdleAfter() != null) {
				client.evictIdleConnections(timeValue(pool.getEvictIdleAfter()));
			}
		};
	}

	private static Consumer<PoolingHttpClientConnectionManagerBuilder> createConnectionManagerCustomizer(HttpProperties.Pool pool) {
		return manager -> manager
				.setMaxConnTotal(pool.getMaxConnections())
				.setMaxConnPerRoute(pool.getMaxConnectionsPerRoute());
	}

	private static Consumer<ConnectionConfig.Builder> createConnectionConfigCustomizer(HttpProperties.Pool pool) {
		return config -> {
			if (pool.getTimeToLive() != null) {
				config.setTimeToLive(timeValue(pool.getTimeToLive()));
			}
			if (pool.getValidateAfterInactivity() != null) {
				config.setValidateAfterInactivity(timeValue(pool.getValidateAfterInactivity()));
			}
		};
	}

	private static TimeValue timeValue(Duration duration) {
		return TimeValue.of(duration.toMillis(), TimeUnit.MILLISECONDS);
	}

}

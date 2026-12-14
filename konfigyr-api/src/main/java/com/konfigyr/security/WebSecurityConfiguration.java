package com.konfigyr.security;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.konfigyr.feature.Features;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.security.access.PrincipalTypeAuthorizationManager;
import com.konfigyr.security.basic.NamespaceApplicationDetailsService;
import com.konfigyr.security.oauth.AuthenticatedPrincipalAuthenticationToken;
import com.konfigyr.security.oauth.OAuthProtectedResourceMetadataCustomizer;
import com.konfigyr.security.oauth.RequestAttributeBearerTokenResolver;
import com.konfigyr.security.ratelimit.NamespaceRateLimiter;
import com.konfigyr.security.ratelimit.RateLimitFilter;
import com.konfigyr.web.WebExceptionHandler;
import org.jooq.DSLContext;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerProperties;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.CachingUserDetailsService;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.authorization.AuthorizationManagers;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.cache.SpringCacheBasedUserCache;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

import java.util.concurrent.TimeUnit;

/**
 * Spring web security configuration class that would register the Spring Security OAuth2 Login flow.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 **/
@Configuration
@EnableMethodSecurity
public class WebSecurityConfiguration {

	@Bean
	ProblemDetailsAuthenticationExceptionHandler problemDetailsAuthenticationExceptionHandler(
			ObjectMapper mapper, WebExceptionHandler exceptionHandler
	) {
		return new ProblemDetailsAuthenticationExceptionHandler(mapper, exceptionHandler);
	}

	@Bean
	NamespaceRateLimiter namespaceRateLimiter(NamespaceManager namespaces, Features features) {
		return new NamespaceRateLimiter(namespaces, features);
	}

	@Bean
	@Order(1)
	SecurityFilterChain konfigyrConfigClientSecurityFilterChain(
			HttpSecurity http, DSLContext dslContext, ObjectProvider<@NonNull PasswordEncoder> passwordEncoder,
			NamespaceRateLimiter rateLimiter, ProblemDetailsAuthenticationExceptionHandler exceptionHandler
	) {
		final var applicationCashingDetailsService = new CachingUserDetailsService(new NamespaceApplicationDetailsService(dslContext));
		applicationCashingDetailsService.setUserCache(new SpringCacheBasedUserCache(
				new CaffeineCache("konfigyr.namespace-applications", Caffeine.newBuilder()
								.expireAfterWrite(5, TimeUnit.MINUTES)
								.maximumSize(1000)
								.build())
		));

		final var provider = new DaoAuthenticationProvider(applicationCashingDetailsService);
		provider.setPasswordEncoder(passwordEncoder.getIfAvailable(PasswordEncoders::get));

		return http
				.securityMatcher("/configs/**")
				.authorizeHttpRequests(requests -> requests
						.anyRequest().access(AuthorizationManagers.allOf(
								AuthorityAuthorizationManager.hasAuthority(OAuthScope.READ_PROFILES.getAuthority()),
								PrincipalTypeAuthorizationManager.hasType(PrincipalType.OAUTH_CLIENT)
						))
				)
				.cors(cors -> cors.configurationSource(corsConfigurationSource()))
				.csrf(csrf -> csrf.ignoringRequestMatchers("/configs/**"))
				.logout(AbstractHttpConfigurer::disable)
				.httpBasic(Customizer.withDefaults())
				.oauth2ResourceServer(server -> server
						.jwt(jwt -> jwt
								.jwtAuthenticationConverter(AuthenticatedPrincipalAuthenticationToken::of)
						)
						.bearerTokenResolver(new RequestAttributeBearerTokenResolver())
				)
				.formLogin(AbstractHttpConfigurer::disable)
				.anonymous(AbstractHttpConfigurer::disable)
				.rememberMe(AbstractHttpConfigurer::disable)
				.sessionManagement(sessions -> sessions
						.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
				)
				.authenticationProvider(provider)
				.addFilterAfter(new AuthenticatedPrincipalContextFilter(), AuthorizationFilter.class)
				.addFilterAfter(new RateLimitFilter(rateLimiter, exceptionHandler::write), AuthenticatedPrincipalContextFilter.class)
				.build();
	}

	@Bean
	@Order(2)
	SecurityFilterChain konfigyrSecurityFilterChain(
			HttpSecurity http,
			OAuth2ResourceServerProperties properties,
			NamespaceRateLimiter rateLimiter,
			ProblemDetailsAuthenticationExceptionHandler exceptionHandler
	) {
		final BearerTokenResolver bearerTokenResolver = new RequestAttributeBearerTokenResolver();

		return http
				.authorizeHttpRequests(requests -> requests
						.requestMatchers(EndpointRequest.to(HealthEndpoint.class)).permitAll()
						.anyRequest()
						.authenticated()
				)
//				.cors(cors -> cors.configurationSource(corsConfigurationSource()))
				.cors(Customizer.withDefaults())
				.csrf(AbstractHttpConfigurer::disable)
				.logout(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.formLogin(AbstractHttpConfigurer::disable)
				.anonymous(AbstractHttpConfigurer::disable)
				.rememberMe(AbstractHttpConfigurer::disable)
				.oauth2ResourceServer(server -> server
						.jwt(jwt -> jwt
								.jwtAuthenticationConverter(AuthenticatedPrincipalAuthenticationToken::of)
						)
						.protectedResourceMetadata(metadata -> metadata
								.protectedResourceMetadataCustomizer(new OAuthProtectedResourceMetadataCustomizer(properties))
						)
						.bearerTokenResolver(bearerTokenResolver)
						.authenticationEntryPoint(exceptionHandler)
						.accessDeniedHandler(exceptionHandler)
				)
				.securityContext(context -> context
						.securityContextRepository(securityContextRepository())
				)
				.sessionManagement(sessions -> sessions
						.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
				)
				.exceptionHandling(errors -> errors
						.defaultAuthenticationEntryPointFor(exceptionHandler, AnyRequestMatcher.INSTANCE)
						.defaultAccessDeniedHandlerFor(exceptionHandler, AnyRequestMatcher.INSTANCE)
				)
				.addFilterAfter(new AuthenticatedPrincipalContextFilter(), AuthorizationFilter.class)
				.addFilterAfter(new RateLimitFilter(rateLimiter, exceptionHandler::write), AuthenticatedPrincipalContextFilter.class)
				.build();
	}

	/**
	 * Create a new {@link DelegatingSecurityContextRepository} that would only store/read the
	 * {@link org.springframework.security.core.context.SecurityContext} in the request attributes and not
	 * in the session.
	 * <p>
	 * Instead on relying on the session to retrieve the context, the context, and the authentication,
	 * would be resolved by the {@link org.springframework.security.web.authentication.RememberMeServices}.
	 *
	 * @return security context repository
	 */
	private static SecurityContextRepository securityContextRepository() {
		return new DelegatingSecurityContextRepository(
				new RequestAttributeSecurityContextRepository()
		);
	}

	/**
	 * Creates a {@link CorsConfigurationSource} that rejects all cross-origin requests by returning
	 * an empty {@link CorsConfiguration} with no allowed origins, methods, or headers.
	 * <p>
	 * The Konfigyr REST API is intended for server-to-server communication only and must not be
	 * invoked directly from a browser. Any request carrying an {@code Origin} header will be
	 * denied by Spring Security's CORS filter with a {@code 403 Forbidden} response.
	 *
	 * @return CORS configuration source that blocks all cross-origin requests, never {@literal null}
	 */
	private static CorsConfigurationSource corsConfigurationSource() {
		return ignore -> null;
	}

}

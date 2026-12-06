package com.konfigyr.vault.controller;

import com.konfigyr.entity.EntityId;
import com.konfigyr.namespace.Service;
import com.konfigyr.namespace.Services;
import com.konfigyr.security.AuthenticatedPrincipal;
import com.konfigyr.security.KonfigyrClaimNames;
import com.konfigyr.security.OAuthScope;
import com.konfigyr.test.AbstractControllerTest;
import com.konfigyr.test.TestPrincipals;
import com.konfigyr.vault.*;
import com.konfigyr.vault.environment.ConfigurationEnvironment;
import com.konfigyr.vault.environment.PropertySource;
import com.konfigyr.vault.state.StateRepository;
import com.konfigyr.vault.state.StateRepositoryFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.log;

public class VaultEnvironmentControllerTest extends AbstractControllerTest {

	private static final String CLIENT = "kfg-AQEAAAAAAAAAAQAAAABqJTlVR1CkT_FEO73p4fHqlYM";
	private static final String OTHER_NAMESPACE_CLIENT = "kfg-AQEAAAAAAAAAAgAAAABqJTnoOdowT1b42n8N2q5ZQBo";
	private static final String SECRET = "nryjshWX-PdDHdR8yqyu1u5A2KBFgH-O_ljxbQODo-Y";

	@Autowired
	StateRepositoryFactory stateRepositoryFactory;

	@Autowired
	ProfileManager profiles;

	@Autowired
	Services services;

	@Autowired
	VaultAccessor accessor;

	@Test
	@DisplayName("should not retrieve configs due incorrect application client id")
	void retrieveConfigsWithIncorrectApplicationClientId() {
		mvc.get().uri("/configs/{service}/{profiles}",  "john-doe-blog", "live")
				.with(httpBasic("unknown-app", SECRET))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	@DisplayName("should not retrieve configs due incorrect application secret")
	void retrieveConfigsWithIncorrectApplicationSecret() {
		mvc.get().uri("/configs/{service}/{profiles}",  "john-doe-blog", "live")
				.with(httpBasic(CLIENT, "incorrect"))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	@DisplayName("should not retrieve configs due expired application credentials")
	void retrieveConfigsWithExpiredApplicationCredentials() {
		mvc.get().uri("/configs/{service}/{profiles}",  "konfigyr", "development")
				.with(httpBasic("kfg-AQEAAAAAAAAAAgAAAABqJToWfXkWbVML9iZbEPVai4o", "10S6cd0JgdO6WCLmOLB46d-Enx7K20hKSF1qicfev5g"))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	@DisplayName("should not retrieve configs due insufficient permissions")
	void retrieveConfigsWithoutPermission() {
		mvc.get().uri("/configs/{service}/{profiles}", "john-doe-blog", "live")
				.with(httpBasic("kfg-AQEAAAAAAAAAAQAAAABqJTlV2OXTvVveqnbXJ21wbPw", "n0obEPw2_5DoDNkxyXhW5Ul1TgC-t2r3H8_wj7PDqFc"))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	@DisplayName("should not retrieve configs for an unknown service")
	void retrieveConfigsForUnknownService() {
		mvc.get().uri("/configs/{service}/{profiles}",  "unknown-service", "live")
				.with(httpBasic(CLIENT, SECRET))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus4xxClientError()
				.satisfies(serviceNotFound("unknown-service"));
	}

	@Test
	@DisplayName("should retrieve configs for unknown profile")
	void retrieveConfigsForUnknownProfile() {
		mvc.get().uri("/configs/{service}/{profiles}",  "john-doe-blog", "dev")
				.with(httpBasic(CLIENT, SECRET))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
				.bodyJson()
				.convertTo(ConfigurationEnvironment.class)
				.returns("john-doe-blog", ConfigurationEnvironment::name)
				.returns(List.of("dev"), ConfigurationEnvironment::profiles)
				.returns(List.of(), ConfigurationEnvironment::propertySources);
	}

	@Test
	@DisplayName("should retrieve configs using a bearer token with the read profiles scope")
	void retrieveConfigsWithBearerToken() {
		mvc.get().uri("/configs/{service}/{profiles}", "john-doe-blog", "dev")
				.with(authentication(claims -> claims
						.subject(CLIENT)
						.claim(OAuth2ParameterNames.SCOPE, OAuthScope.READ_PROFILES.getAuthority())
						.claim(KonfigyrClaimNames.NAMESPACE, EntityId.from(1).serialize())
				))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
				.bodyJson()
				.convertTo(ConfigurationEnvironment.class)
				.returns("john-doe-blog", ConfigurationEnvironment::name)
				.returns(List.of("dev"), ConfigurationEnvironment::profiles)
				.returns(List.of(), ConfigurationEnvironment::propertySources);
	}

	@Test
	@DisplayName("should not retrieve configs using a bearer token from another namespace")
	void retrieveConfigsWithBearerTokenFromAnotherNamespace() {
		mvc.get().uri("/configs/{service}/{profiles}", "john-doe-blog", "dev")
				.with(bearer(OTHER_NAMESPACE_CLIENT, EntityId.from(2).serialize(), OAuthScope.READ_PROFILES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus4xxClientError()
				.satisfies(serviceNotFound("john-doe-blog"));
	}

	@Test
	@DisplayName("should not retrieve configs using a bearer token without the read profiles scope")
	void retrieveConfigsWithBearerTokenWithoutScope() {
		mvc.get().uri("/configs/{service}/{profiles}", "john-doe-blog", "dev")
				.with(bearer(CLIENT, EntityId.from(1).serialize(), OAuthScope.NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	@DisplayName("should not retrieve configs using a malformed bearer token")
	void retrieveConfigsWithMalformedBearerToken() {
		mvc.get().uri("/configs/{service}/{profiles}", "john-doe-blog", "dev")
				.header(HttpHeaders.AUTHORIZATION, "Bearer malformed")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	@DisplayName("should not retrieve configs using an expired bearer token")
	void retrieveConfigsWithExpiredBearerToken() {
		mvc.get().uri("/configs/{service}/{profiles}", "john-doe-blog", "dev")
				.with(authentication(claims -> claims
						.subject(CLIENT)
						.expirationTime(Date.from(Instant.now().minusSeconds(3600)))
						.claim(OAuth2ParameterNames.SCOPE, OAuthScope.READ_PROFILES.getAuthority())
						.claim(KonfigyrClaimNames.NAMESPACE, EntityId.from(1).serialize())
				))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	@DisplayName("should not retrieve configs using a bearer token without the namespace claim")
	void retrieveConfigsWithBearerTokenWithoutNamespace() {
		mvc.get().uri("/configs/{service}/{profiles}", "john-doe-blog", "dev")
				.with(authentication(claims -> claims
						.subject(CLIENT)
						.claim(OAuth2ParameterNames.SCOPE, OAuthScope.READ_PROFILES.getAuthority())
				))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	@DisplayName("should not retrieve configs using a bearer token with an invalid namespace claim")
	void retrieveConfigsWithBearerTokenWithInvalidNamespace() {
		mvc.get().uri("/configs/{service}/{profiles}", "john-doe-blog", "dev")
				.with(bearer(CLIENT, "invalid", OAuthScope.READ_PROFILES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	@DisplayName("should not retrieve configs using a user account bearer token")
	void retrieveConfigsWithUserAccountBearerToken() {
		mvc.get().uri("/configs/{service}/{profiles}", "john-doe-blog", "dev")
				.with(bearer(EntityId.from(1).serialize(), EntityId.from(1).serialize(), OAuthScope.READ_PROFILES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	@DisplayName("should not retrieve configs without credentials")
	void retrieveConfigsWithoutCredentials() {
		mvc.get().uri("/configs/{service}/{profiles}", "john-doe-blog", "dev")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.UNAUTHORIZED)
				.headers()
				.containsHeader(HttpHeaders.WWW_AUTHENTICATE);
	}

	@Test
	@DisplayName("should retrieve configs")
	void retrieveConfigs() throws Exception {
		assertRetrievesConfigs(httpBasic(CLIENT, SECRET));
	}

	@Test
	@DisplayName("should retrieve configs using a bearer token")
	void retrieveConfigsUsingBearerToken() throws Exception {
		assertRetrievesConfigs(bearer(CLIENT, EntityId.from(1).serialize(), OAuthScope.READ_PROFILES));
	}

	private void assertRetrievesConfigs(RequestPostProcessor credentials) throws Exception {
		final Service service = services.get(EntityId.from(1)).orElseThrow();
		final Profile profile = updateProfilePolicy(lookupProfile("live", service), ProfilePolicy.UNPROTECTED);
		final StateRepository repository = stateRepositoryFactory.create(service);

		try {
			repository.create(profile);

			try (Vault vault = accessor.open((AuthenticatedPrincipal) TestPrincipals.john().getPrincipal(), service, profile)) {
				vault.apply(PropertyChanges.builder()
						.profile(profile)
						.subject("Test changes")
						.createProperty("server.port", "8080")
						.build()
				);
			}

			mvc.get().uri("/configs/{service}/{profiles}", service.slug(), "live,dev")
					.with(credentials)
					.exchange()
					.assertThat()
					.apply(log())
					.hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
					.bodyJson()
					.convertTo(ConfigurationEnvironment.class)
					.returns(service.slug(), ConfigurationEnvironment::name)
					.returns(List.of(profile.slug(), "dev"), ConfigurationEnvironment::profiles)
					.returns(
							List.of(new PropertySource("john-doe-blog-live", Map.of("server.port", "8080"))),
							ConfigurationEnvironment::propertySources
					);

		} finally {
			updateProfilePolicy(profile, ProfilePolicy.PROTECTED);
			repository.destroy();
			repository.close();
		}
	}

	private static RequestPostProcessor bearer(String subject, String namespace, OAuthScope scope) {
		return authentication(claims -> claims
				.subject(subject)
				.claim(OAuth2ParameterNames.SCOPE, scope.getAuthority())
				.claim(KonfigyrClaimNames.NAMESPACE, namespace)
		);
	}

	private Profile lookupProfile(String name, Service service) {
		return profiles.get(service, name).orElseThrow();
	}

	private Profile updateProfilePolicy(Profile profile, ProfilePolicy policy) {
		return profiles.update(profile.id(), ProfileDefinition.builder()
				.service(profile.service())
				.name(profile.name())
				.slug(profile.slug())
				.description(profile.description())
				.policy(policy)
				.build()
		);
	}
}

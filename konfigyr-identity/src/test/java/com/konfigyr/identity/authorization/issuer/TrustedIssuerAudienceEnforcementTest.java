package com.konfigyr.identity.authorization.issuer;

import com.konfigyr.entity.EntityId;
import com.konfigyr.identity.AbstractIntegrationTest;
import com.konfigyr.identity.authorization.NamespaceClientSettingNames;
import com.konfigyr.security.PatternClaimCondition;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.web.client.RestOperations;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;

/**
 * Verifies the audience requirement through the same chain that the Workload token exchange
 * uses to resolve a trusted issuer: the {@link NimbusTrustedIssuerRegistry} backed by the
 * {@link NamespaceTrustedIssuerRepository}.
 */
class TrustedIssuerAudienceEnforcementTest extends AbstractIntegrationTest {

	static final EntityId NAMESPACE = EntityId.from(2L);

	@Autowired
	DSLContext context;

	NimbusTrustedIssuerRegistry registry;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setup() {
		final RestOperations operations = Mockito.mock(RestOperations.class);

		Mockito.doReturn(ResponseEntity.ok(Map.of("jwks_uri", "https://issuer.example.com/jwks.json")))
				.when(operations).exchange(any(RequestEntity.class), any(ParameterizedTypeReference.class));

		registry = new NimbusTrustedIssuerRegistry(
				new NamespaceTrustedIssuerRepository(context, JsonMapper.shared()),
				operations,
				"maximumSize=10"
		);
	}

	@Test
	@DisplayName("should fail with invalid_client when a stored namespace issuer has no audience")
	void rejectsStoredIssuerWithoutAudience() {
		assertThatExceptionOfType(OAuth2AuthenticationException.class)
				.isThrownBy(() -> registry.get(client("https://ci-staging.konfigyr.com")))
				.satisfies(ex -> assertThat(ex.getError())
						.returns(OAuth2ErrorCodes.INVALID_CLIENT, error -> error.getErrorCode())
						.extracting(error -> error.getDescription())
						.asString()
						.contains("https://ci-staging.konfigyr.com")
				);
	}

	@Test
	@DisplayName("should resolve a stored namespace issuer that has an audience")
	void resolvesStoredIssuerWithAudience() {
		assertThat(registry.get(client("https://ci.konfigyr.com")).registration().allowedAudiences())
				.containsExactly("konfigyr-api");
	}

	@ParameterizedTest
	@DisplayName("should fail with invalid_client for GitHub and GitLab when the namespace has no issuer for them")
	@ValueSource(strings = { "https://token.actions.githubusercontent.com", "https://gitlab.com" })
	void rejectsGitHubAndGitLabWithoutNamespaceIssuer(String issuerUri) {
		assertThatExceptionOfType(OAuth2AuthenticationException.class)
				.isThrownBy(() -> registry.get(client(issuerUri)))
				.satisfies(ex -> assertThat(ex.getError())
						.returns(OAuth2ErrorCodes.INVALID_CLIENT, error -> error.getErrorCode())
						.extracting(error -> error.getDescription())
						.asString()
						.contains(issuerUri)
				);
	}

	private static RegisteredClient client(String issuerUri) {
		return RegisteredClient.withId("test-workload-client")
				.clientId("kfg-test-workload-client")
				.clientAuthenticationMethod(ClientAuthenticationMethod.NONE)
				.authorizationGrantType(AuthorizationGrantType.TOKEN_EXCHANGE)
				.clientSettings(ClientSettings.builder()
						.setting(NamespaceClientSettingNames.NAMESPACE, NAMESPACE)
						.setting(NamespaceClientSettingNames.WORKLOAD_ISSUER_URI, issuerUri)
						.setting(NamespaceClientSettingNames.WORKLOAD_CONDITIONS,
								List.of(new PatternClaimCondition("sub", ".*")))
						.build())
				.build();
	}

}

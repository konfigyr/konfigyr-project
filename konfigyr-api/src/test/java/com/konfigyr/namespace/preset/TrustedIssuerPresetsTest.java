package com.konfigyr.namespace.preset;

import com.konfigyr.entity.EntityId;
import com.konfigyr.namespace.Namespace;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.namespace.NamespaceTrustedIssuer;
import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TrustedIssuerPresetsTest {

	final NamespaceManager manager = mock(NamespaceManager.class);
	final Namespace namespace = Namespace.builder().id(2L).slug("konfigyr").name("Konfigyr").build();

	@Test
	@DisplayName("should offer the Azure preset when the client identifier is configured")
	void shouldOfferAzurePreset() {
		assertThat(presets("konfigyr-azure-app").list())
				.extracting(TrustedIssuerPreset::id)
				.contains("azure");
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", " " })
	@DisplayName("should not offer the Azure preset without a client identifier")
	void shouldNotOfferAzurePreset(String clientId) {
		final var presets = presets(clientId);

		assertThat(presets.list()).extracting(TrustedIssuerPreset::id).doesNotContain("azure");

		assertThatThrownBy(() -> presets.apply(namespace, "azure", "Azure", tenant(AzureTrustedIssuerPresetTest.TENANT)))
				.isInstanceOf(TrustedIssuerPresetNotFoundException.class)
				.hasMessageContaining("azure");

		verifyNoInteractions(manager);
	}

	@Test
	@DisplayName("should create trusted issuer from a preset")
	void shouldApplyPreset() {
		final var created = new NamespaceTrustedIssuer(
				EntityId.from(1), EntityId.from(2), "Azure", null, "https://issuer.example.com", null, true,
				List.of("konfigyr-azure-app"), List.of(), null,
				Set.of(SignatureAlgorithm.RS256), null, null
		);

		when(manager.createTrustedIssuer(any(), any())).thenReturn(created);

		assertThat(presets("konfigyr-azure-app").apply(namespace, "azure", "Azure", tenant(AzureTrustedIssuerPresetTest.TENANT)))
				.isSameAs(created);

		final var definition = ArgumentCaptor.forClass(NamespaceTrustedIssuerDefinition.class);
		verify(manager).createTrustedIssuer(eq(namespace), definition.capture());

		assertThat(definition.getValue().issuerUri())
				.isEqualTo("https://login.microsoftonline.com/" + AzureTrustedIssuerPresetTest.TENANT + "/v2.0");
	}

	@Test
	@DisplayName("should use the client identifier without surrounding whitespace as the audience")
	void shouldTrimClientId() {
		assertThat(presets("  konfigyr-azure-app ").get("azure").apply("Azure", tenant(AzureTrustedIssuerPresetTest.TENANT)))
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("konfigyr-azure-app"));
	}

	@Test
	@DisplayName("should return available preset by identifier")
	void shouldGetPreset() {
		assertThat(presets("konfigyr-azure-app").get("azure"))
				.returns("azure", TrustedIssuerPreset::id);

		assertThatThrownBy(() -> presets("konfigyr-azure-app").get("unknown"))
				.isInstanceOf(TrustedIssuerPresetNotFoundException.class);
	}

	@Test
	@DisplayName("should not create trusted issuer when an input is missing or unknown")
	void shouldRejectMissingAndUnknownInputs() {
		final var presets = presets("konfigyr-azure-app");

		assertThatThrownBy(() -> presets.apply(namespace, "azure", "Azure", Map.of()))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("tenantId")
				.hasMessageContaining("required");

		assertThatThrownBy(() -> presets.apply(namespace, "azure", "Azure",
				Map.of("tenantId", TrustedIssuerPreset.InputValue.of(AzureTrustedIssuerPresetTest.TENANT),
						"region", TrustedIssuerPreset.InputValue.of("eu"))))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("region");

		verifyNoInteractions(manager);
	}

	@Test
	@DisplayName("should not create trusted issuer when an input does not accept the condition type")
	void shouldRejectUnsupportedConditionType() {
		final var presets = presets("konfigyr-azure-app");
		final var pattern = TrustedIssuerPreset.ConditionType.PATTERN;

		assertThatThrownBy(() -> presets.apply(namespace, "azure", "Azure", Map.of(
				"tenantId", new TrustedIssuerPreset.InputValue(AzureTrustedIssuerPresetTest.TENANT, pattern)
		)))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("tenantId")
				.hasMessageContaining("does not accept a pattern condition");

		assertThatThrownBy(() -> presets(null).apply(namespace, "gitlab", "GitLab", Map.of(
				"instance_url", new TrustedIssuerPreset.InputValue("https://gitlab.com", pattern),
				"namespace_path", TrustedIssuerPreset.InputValue.of("acme"),
				"audience", TrustedIssuerPreset.InputValue.of("konfigyr")
		)))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("instance_url")
				.hasMessageContaining("does not accept a pattern condition");

		verifyNoInteractions(manager);
	}

	@Test
	@DisplayName("should not create trusted issuer when the preset rejects the value")
	void shouldRejectInvalidValue() {
		assertThatThrownBy(() -> presets("konfigyr-azure-app").apply(namespace, "azure", "Azure", tenant("common")))
				.isInstanceOf(TrustedIssuerPresetInputException.class);

		verifyNoInteractions(manager);
	}

	@Test
	@DisplayName("should always offer the GitHub and GitLab presets")
	void shouldOfferGitHubAndGitLabPresets() {
		assertThat(presets(null).list())
				.extracting(TrustedIssuerPreset::id)
				.containsExactly("github", "gitlab");

		assertThat(presets("konfigyr-azure-app").list())
				.extracting(TrustedIssuerPreset::id)
				.containsExactly("azure", "github", "gitlab");
	}

	@Test
	@DisplayName("should create trusted issuer from the GitHub preset")
	void shouldApplyGitHubPreset() {
		final var created = new NamespaceTrustedIssuer(
				EntityId.from(1), EntityId.from(2), "GitHub", null, "https://token.actions.githubusercontent.com", null,
				true, List.of("https://github.com/octo-org"), List.of(), null,
				Set.of(SignatureAlgorithm.RS256), null, null
		);

		when(manager.createTrustedIssuer(any(), any())).thenReturn(created);

		assertThat(presets(null).apply(namespace, "github", "GitHub", Map.of("owner", TrustedIssuerPreset.InputValue.of("octo-org"))))
				.isSameAs(created);

		final var definition = ArgumentCaptor.forClass(NamespaceTrustedIssuerDefinition.class);
		verify(manager).createTrustedIssuer(eq(namespace), definition.capture());

		assertThat(definition.getValue().allowedAudiences()).containsExactly("https://github.com/octo-org");
	}

	@Test
	@DisplayName("should not create trusted issuer when the GitHub owner is not valid")
	void shouldRejectInvalidGitHubOwner() {
		assertThatThrownBy(() -> presets(null).apply(namespace, "github", "GitHub", Map.of("owner", TrustedIssuerPreset.InputValue.of("octo/repo"))))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("owner");

		verifyNoInteractions(manager);
	}

	@Test
	@DisplayName("should create trusted issuer from the GitLab preset")
	void shouldApplyGitLabPreset() {
		final var created = new NamespaceTrustedIssuer(
				EntityId.from(1), EntityId.from(2), "GitLab", null, "https://gitlab.com", null,
				true, List.of("konfigyr"), List.of(), null,
				Set.of(SignatureAlgorithm.RS256), null, null
		);

		when(manager.createTrustedIssuer(any(), any())).thenReturn(created);

		final var inputs = Map.of(
				"instance_url", TrustedIssuerPreset.InputValue.of("https://gitlab.com"),
				"namespace_path", TrustedIssuerPreset.InputValue.of("acme"),
				"audience", TrustedIssuerPreset.InputValue.of("konfigyr")
		);

		assertThat(presets(null).apply(namespace, "gitlab", "GitLab", inputs)).isSameAs(created);

		final var definition = ArgumentCaptor.forClass(NamespaceTrustedIssuerDefinition.class);
		verify(manager).createTrustedIssuer(eq(namespace), definition.capture());

		assertThat(definition.getValue().allowedAudiences()).containsExactly("konfigyr");
	}

	@Test
	@DisplayName("should not create trusted issuer from the GitLab preset when an input is missing")
	void shouldRejectMissingGitLabInput() {
		final var inputs = Map.of(
				"instance_url", TrustedIssuerPreset.InputValue.of("https://gitlab.com"),
				"namespace_path", TrustedIssuerPreset.InputValue.of("acme")
		);

		assertThatThrownBy(() -> presets(null).apply(namespace, "gitlab", "GitLab", inputs))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("audience");

		verifyNoInteractions(manager);
	}

	@Test
	@DisplayName("should offer the Azure preset without the consent flow when the redirect URI is not configured")
	void shouldOfferAzurePresetWithoutConsent() {
		assertThat(presets("konfigyr-azure-app").get("azure"))
				.isNotInstanceOf(ConsentingTrustedIssuerPreset.class);
	}

	@Test
	@DisplayName("should offer the Azure preset with the consent flow when the redirect URI is configured")
	void shouldOfferAzurePresetWithConsent() {
		final var properties = new TrustedIssuerPresetProperties();
		properties.getAzure().setClientId("konfigyr-azure-app");
		properties.getAzure().setConsentRedirectUri(URI.create("https://console.konfigyr.com/azure/consent"));

		assertThat(new TrustedIssuerPresets(manager, properties).get("azure"))
				.isInstanceOf(ConsentingAzureTrustedIssuerPreset.class);
	}

	private TrustedIssuerPresets presets(String clientId) {
		final var properties = new TrustedIssuerPresetProperties();
		properties.getAzure().setClientId(clientId);
		return new TrustedIssuerPresets(manager, properties);
	}

	private static Map<String, TrustedIssuerPreset.InputValue> tenant(String value) {
		return Map.of("tenantId", TrustedIssuerPreset.InputValue.of(value));
	}

}

package com.konfigyr.namespace.preset;

import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import com.konfigyr.security.ValueClaimCondition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AzureTrustedIssuerPresetTest {

	static final String TENANT = "5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41";

	final AzureTrustedIssuerPreset preset = new AzureTrustedIssuerPreset(registration("konfigyr-azure-app"));

	@Test
	@DisplayName("should describe the preset and its input")
	void shouldDescribePreset() {
		assertThat(preset.id()).isEqualTo("azure");
		assertThat(preset.label()).isEqualTo("Microsoft Azure");
		assertThat(preset.inputs()).containsExactly(Map.entry("tenantId", TrustedIssuerPreset.InputType.GUID));
	}

	@Test
	@DisplayName("should create trusted issuer definition for an Azure tenant")
	void shouldApplyTenant() {
		assertThat(preset.apply("Azure", Map.of("tenantId", TENANT)))
				.returns("Azure", NamespaceTrustedIssuerDefinition::name)
				.returns("https://login.microsoftonline.com/" + TENANT + "/v2.0", NamespaceTrustedIssuerDefinition::issuerUri)
				.returns("https://login.microsoftonline.com/" + TENANT + "/discovery/v2.0/keys", NamespaceTrustedIssuerDefinition::jwksUri)
				.returns(null, NamespaceTrustedIssuerDefinition::maxTokenAge)
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("konfigyr-azure-app"))
				.satisfies(it -> assertThat(it.allowedAlgorithms()).containsExactly(SignatureAlgorithm.RS256))
				.satisfies(it -> assertThat(it.claimConditions()).containsExactly(new ValueClaimCondition("tid", TENANT)));
	}

	@Test
	@DisplayName("should store the tenant in lowercase and ignore surrounding whitespace")
	void shouldNormalizeTenant() {
		assertThat(preset.apply("Azure", Map.of("tenantId", "  " + TENANT.toUpperCase() + " ")))
				.returns("https://login.microsoftonline.com/" + TENANT + "/v2.0", NamespaceTrustedIssuerDefinition::issuerUri)
				.satisfies(it -> assertThat(it.claimConditions()).containsExactly(new ValueClaimCondition("tid", TENANT)));
	}

	@ParameterizedTest
	@ValueSource(strings = { "common", "organizations", "consumers", "contoso.onmicrosoft.com", "5f1a1d3e7c1b4a399a3e0d2c8b5f6e41", "5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e4g", "" })
	@DisplayName("should reject a tenant that is not a GUID")
	void shouldRejectInvalidTenant(String tenant) {
		assertThatThrownBy(() -> preset.apply("Azure", Map.of("tenantId", tenant)))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("tenantId")
				.hasMessageContaining("azure");
	}

	@Test
	@DisplayName("should reject missing tenant")
	void shouldRejectMissingTenant() {
		assertThatThrownBy(() -> preset.apply("Azure", Map.of()))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("tenantId");
	}

	@ParameterizedTest
	@ValueSource(strings = { "", " " })
	@DisplayName("should not create preset without a client identifier")
	void shouldRejectBlankClientId(String clientId) {
		assertThatIllegalArgumentException().isThrownBy(() -> new AzureTrustedIssuerPreset(registration(clientId)));
	}

	private static TrustedIssuerPresetProperties.AzurePresetRegistration registration(String clientId) {
		final var registration = new TrustedIssuerPresetProperties.AzurePresetRegistration();
		registration.setClientId(clientId);
		return registration;
	}

}

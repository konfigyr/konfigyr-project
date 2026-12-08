package com.konfigyr.namespace.preset;

import com.konfigyr.entity.EntityId;
import com.konfigyr.namespace.Namespace;
import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import com.konfigyr.security.ClaimConditionDefinition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

import static org.assertj.core.api.Assertions.*;

class ConsentingAzureTrustedIssuerPresetTest {

	static final String TENANT = "5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41";

	final ConsentingAzureTrustedIssuerPreset preset = new ConsentingAzureTrustedIssuerPreset(
			registration("konfigyr-azure-app", URI.create("https://console.konfigyr.com/azure/consent"))
	);

	final ConsentingAzureTrustedIssuerPreset.Consent consent = new ConsentingAzureTrustedIssuerPreset.Consent(
			EntityId.from(2), EntityId.from(1), "Azure production"
	);

	@Test
	@DisplayName("should prepare the consent for the namespace, account and name")
	void shouldPrepareConsent() {
		final Namespace namespace = Namespace.builder().id(2L).slug("konfigyr").name("Konfigyr").build();

		assertThat(preset.prepare(namespace, EntityId.from(1), "Azure production"))
				.isEqualTo(consent);
	}

	@Test
	@DisplayName("should create the admin consent URI with the state")
	void shouldStartConsent() {
		final UriComponents uri = UriComponentsBuilder.fromUri(preset.start(consent, "consent-state")).build();

		assertThat(uri.getScheme()).isEqualTo("https");
		assertThat(uri.getHost()).isEqualTo("login.microsoftonline.com");
		assertThat(uri.getPath()).isEqualTo("/organizations/adminconsent");
		assertThat(uri.getQueryParams().getFirst("client_id")).isEqualTo("konfigyr-azure-app");
		assertThat(uri.getQueryParams().getFirst("redirect_uri")).isEqualTo("https://console.konfigyr.com/azure/consent");
		assertThat(uri.getQueryParams().getFirst("state")).isEqualTo("consent-state");
	}

	@Test
	@DisplayName("should create the trusted issuer definition for the consented tenant")
	void shouldCompleteConsent() {
		assertThat(preset.complete(consent, new ConsentingAzureTrustedIssuerPreset.Parameters(TENANT.toUpperCase(), null)))
				.returns("Azure production", NamespaceTrustedIssuerDefinition::name)
				.returns("https://login.microsoftonline.com/" + TENANT + "/v2.0", NamespaceTrustedIssuerDefinition::issuerUri)
				.returns(null, NamespaceTrustedIssuerDefinition::active)
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("konfigyr-azure-app"))
				.satisfies(it -> assertThat(it.claimConditions()).containsExactly(new ClaimConditionDefinition.Value("tid", TENANT)));
	}

	@Test
	@DisplayName("should reject a consent that failed in Microsoft Entra ID")
	void shouldRejectConsentError() {
		assertThatExceptionOfType(TrustedIssuerPresetConsentException.class)
				.isThrownBy(() -> preset.complete(consent, new ConsentingAzureTrustedIssuerPreset.Parameters(TENANT, "access_denied")))
				.withMessage("Consent for the 'azure' trusted issuer preset failed: Microsoft Entra ID returned error access_denied");
	}

	@Test
	@DisplayName("should not repeat an unknown error code that Microsoft Entra ID returned")
	void shouldRejectUnknownConsentError() {
		assertThatExceptionOfType(TrustedIssuerPresetConsentException.class)
				.isThrownBy(() -> preset.complete(consent, new ConsentingAzureTrustedIssuerPreset.Parameters(null, "<script>\nforged")))
				.withMessage("Consent for the 'azure' trusted issuer preset failed: Microsoft Entra ID returned an unknown error");
	}

	@Test
	@DisplayName("should use the configured consent endpoint")
	void shouldUseConfiguredConsentEndpoint() {
		final var registration = registration("konfigyr-azure-app", URI.create("https://console.konfigyr.com/azure/consent"));
		registration.setConsentEndpoint(URI.create("https://login.microsoftonline.us/organizations/adminconsent"));

		final URI uri = new ConsentingAzureTrustedIssuerPreset(registration).start(consent, "consent-state");

		assertThat(uri.getHost()).isEqualTo("login.microsoftonline.us");
		assertThat(uri.getPath()).isEqualTo("/organizations/adminconsent");
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = { "", " " })
	@DisplayName("should reject a consent without a tenant")
	void shouldRejectMissingTenant(String tenant) {
		assertThatExceptionOfType(TrustedIssuerPresetConsentException.class)
				.isThrownBy(() -> preset.complete(consent, new ConsentingAzureTrustedIssuerPreset.Parameters(tenant, null)))
				.withMessageContaining("did not return a tenant");
	}

	@Test
	@DisplayName("should reject a tenant that is not a GUID")
	void shouldRejectInvalidTenant() {
		assertThatExceptionOfType(TrustedIssuerPresetInputException.class)
				.isThrownBy(() -> preset.complete(consent, new ConsentingAzureTrustedIssuerPreset.Parameters("organizations", null)))
				.withMessageContaining("tenantId");
	}

	@Test
	@DisplayName("should not be created without a consent redirect URI")
	void shouldRequireRedirectUri() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new ConsentingAzureTrustedIssuerPreset(registration("konfigyr-azure-app", null)))
				.withMessageContaining("redirect URI");
	}

	private static TrustedIssuerPresetProperties.AzurePresetRegistration registration(String clientId, URI redirectUri) {
		final var registration = new TrustedIssuerPresetProperties.AzurePresetRegistration();
		registration.setClientId(clientId);
		registration.setConsentRedirectUri(redirectUri);
		return registration;
	}

}

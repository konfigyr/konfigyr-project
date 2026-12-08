package com.konfigyr.namespace.preset;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.konfigyr.entity.EntityId;
import com.konfigyr.namespace.Namespace;
import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;

/**
 * {@link AzureTrustedIssuerPreset} that creates the trusted issuer through the Microsoft Entra ID admin consent.
 * <p>
 * Azure accepts tokens for the Konfigyr application only after its service principal exists in the tenant.
 * The admin consent creates it and returns the tenant, so no tenant is entered by the customer.
 * <p>
 * The consent page is the {@code organizations} endpoint, so the admin chooses the tenant there.
 * Microsoft Entra ID sends the {@code tenant} or an {@code error} to the consent redirect URI.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
final class ConsentingAzureTrustedIssuerPreset extends AzureTrustedIssuerPreset
		implements ConsentingTrustedIssuerPreset<ConsentingAzureTrustedIssuerPreset.Consent,
		ConsentingAzureTrustedIssuerPreset.Parameters> {

	private static final String CONSENT_ENDPOINT = "https://login.microsoftonline.com/organizations/adminconsent";

	private final URI redirectUri;

	/**
	 * Creates a new preset from its registration.
	 *
	 * @param registration registration of the preset, its client identifier and consent redirect URI must be set
	 */
	ConsentingAzureTrustedIssuerPreset(TrustedIssuerPresetProperties.AzurePresetRegistration registration) {
		super(registration);

		Assert.notNull(registration.getConsentRedirectUri(), "Azure admin consent redirect URI must not be null");

		this.redirectUri = registration.getConsentRedirectUri();
	}

	@Override
	public Consent prepare(Namespace namespace, EntityId account, String name) {
		return new Consent(namespace.id(), account, name);
	}

	@Override
	public URI start(Consent consent, String state) {
		return UriComponentsBuilder.fromUriString(CONSENT_ENDPOINT)
				.queryParam("client_id", clientId)
				.queryParam("redirect_uri", redirectUri)
				.queryParam("state", state)
				.encode()
				.build()
				.toUri();
	}

	@Override
	public NamespaceTrustedIssuerDefinition complete(Consent consent, Parameters parameters) {
		if (StringUtils.hasText(parameters.error())) {
			throw new TrustedIssuerPresetConsentException(this, "Microsoft Entra ID returned error " + parameters.error());
		}

		if (!StringUtils.hasText(parameters.tenant())) {
			throw new TrustedIssuerPresetConsentException(this, "Microsoft Entra ID did not return a tenant");
		}

		return apply(consent.name(), Map.of(TENANT_ID, InputValue.of(parameters.tenant())));
	}

	/**
	 * Consent of the Azure admin consent flow.
	 *
	 * @param namespace identifier of the namespace
	 * @param account identifier of the account that started the flow
	 * @param name display name of the trusted issuer
	 */
	record Consent(EntityId namespace, EntityId account, String name) implements TrustedIssuerConsent {
	}

	/**
	 * Parameters that Microsoft Entra ID sends to the consent redirect URI.
	 *
	 * @param tenant identifier of the tenant that granted the consent, {@code null} on failure
	 * @param error error code when the consent failed, {@code null} on success
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record Parameters(@Nullable String tenant, @Nullable String error) {
	}

}

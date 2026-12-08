package com.konfigyr.namespace.preset;

import lombok.Data;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;
import org.springframework.validation.annotation.Validated;

import java.net.URI;

/**
 * Configuration properties of the {@link TrustedIssuerPreset trusted issuer presets}.
 * <p>
 * A preset that needs deployment specific values is only available when its own properties are set.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Data
@Validated
@ConfigurationProperties(prefix = "konfigyr.namespace.presets")
public class TrustedIssuerPresetProperties {

	/**
	 * Properties of the Azure preset.
	 */
	@NestedConfigurationProperty
	private AzurePresetRegistration azure = new AzurePresetRegistration();

	/**
	 * Properties of the Azure preset.
	 */
	@Data
	public static class AzurePresetRegistration {

		/**
		 * Client identifier of the Konfigyr application registration in Microsoft Entra ID.
		 * <p>
		 * It is the audience of the issuers that are created by the preset. The preset is not available
		 * until this value is set. On-premise installs use their own registration.
		 */
		@Nullable
		private String clientId;

		/**
		 * Console URL where Microsoft Entra ID redirects after the admin consent.
		 * <p>
		 * It must be registered as a redirect URI of the Konfigyr application. The Azure preset supports the
		 * admin consent flow only when this value and the client identifier are set.
		 */
		@Nullable
		private URI consentRedirectUri;

		/**
		 * Microsoft Entra ID admin consent endpoint where the administrator grants the consent.
		 * <p>
		 * Defaults to the {@code organizations} endpoint of the global Azure cloud, so the administrator picks
		 * the tenant on the consent page.
		 */
		private URI consentEndpoint = URI.create("https://login.microsoftonline.com/organizations/adminconsent");

	}

}

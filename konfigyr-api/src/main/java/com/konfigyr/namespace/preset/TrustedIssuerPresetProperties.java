package com.konfigyr.namespace.preset;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.NestedConfigurationProperty;
import org.springframework.validation.annotation.Validated;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Configuration properties of the {@link TrustedIssuerPreset trusted issuer presets}.
 * <p>
 * Every preset has a {@link PresetRegistration registration} that describes how it is presented.
 * A preset is only available when its own properties are set.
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
	 * Describes how a {@link TrustedIssuerPreset} is presented to the customer.
	 */
	public interface PresetRegistration {

		/**
		 * Returns the human-readable name of the preset.
		 *
		 * @return preset label
		 */
		String getLabel();

		/**
		 * Returns the values that the customer needs to supply, as the name of the input and its type.
		 *
		 * @return preset inputs
		 */
		Map<String, TrustedIssuerPreset.InputType> getInputs();

	}

	/**
	 * Properties of the Azure preset.
	 */
	@Data
	public static class AzurePresetRegistration implements PresetRegistration {

		/**
		 * Client identifier of the Konfigyr application registration in Microsoft Entra ID.
		 * <p>
		 * It is the audience of the issuers that are created by the preset. The preset is not available
		 * until this value is set. On-premise installs use their own registration.
		 */
		@Nullable
		private String clientId;

		/**
		 * Human-readable name of the preset.
		 */
		@NotBlank
		private String label = "Microsoft Azure";

		/**
		 * Values that the customer needs to supply. The preset requires the {@code tenantId} input
		 * of type {@code GUID}.
		 */
		@NotEmpty
		private Map<String, TrustedIssuerPreset.InputType> inputs = new LinkedHashMap<>(
				Map.of(AzureTrustedIssuerPreset.TENANT_ID, TrustedIssuerPreset.InputType.GUID)
		);

	}

}

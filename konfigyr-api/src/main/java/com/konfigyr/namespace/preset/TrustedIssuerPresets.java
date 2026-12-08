package com.konfigyr.namespace.preset;

import com.konfigyr.namespace.Namespace;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.namespace.NamespaceTrustedIssuer;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Registry of the available {@link TrustedIssuerPreset presets} that creates trusted issuers from them.
 * <p>
 * A preset is only available when everything it needs is configured, see
 * {@link TrustedIssuerPresetProperties}. The GitHub and GitLab presets need no configuration and are always available.
 * The Azure preset supports the admin consent flow when its consent redirect URI is set.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Slf4j
@NullMarked
public final class TrustedIssuerPresets {

	private final NamespaceManager namespaces;
	private final List<TrustedIssuerPreset> presets;

	/**
	 * Creates a new registry with the presets that are enabled by the given properties.
	 *
	 * @param namespaces manager used to create the trusted issuers
	 * @param properties properties of the presets
	 */
	public TrustedIssuerPresets(NamespaceManager namespaces, TrustedIssuerPresetProperties properties) {
		this.namespaces = namespaces;

		final List<TrustedIssuerPreset> available = new ArrayList<>();

		if (StringUtils.hasText(properties.getAzure().getClientId())) {
			available.add(properties.getAzure().getConsentRedirectUri() == null
					? new AzureTrustedIssuerPreset(properties.getAzure())
					: new ConsentingAzureTrustedIssuerPreset(properties.getAzure()));
		}

		available.add(new GitHubTrustedIssuerPreset());
		available.add(new GitLabTrustedIssuerPreset());

		this.presets = List.copyOf(available);
	}

	/**
	 * Returns the presets that are available.
	 *
	 * @return available presets, never {@code null}
	 */
	public List<TrustedIssuerPreset> list() {
		return presets;
	}

	/**
	 * Returns the available preset with the given identifier.
	 *
	 * @param id identifier of the preset
	 * @return available preset, never {@code null}
	 * @throws TrustedIssuerPresetNotFoundException when the preset is not available
	 */
	public TrustedIssuerPreset get(String id) {
		return presets.stream()
				.filter(it -> it.id().equals(id))
				.findFirst()
				.orElseThrow(() -> new TrustedIssuerPresetNotFoundException(id));
	}

	/**
	 * Creates a {@link NamespaceTrustedIssuer} in the given {@link Namespace} from a preset.
	 * <p>
	 * Every input of the preset is required and values for unknown inputs are rejected. A claim input accepts
	 * only the condition types that it declares, any other input accepts only the {@code value} type.
	 *
	 * @param namespace namespace that owns the trusted issuer
	 * @param id identifier of the preset
	 * @param name display name of the trusted issuer
	 * @param values values supplied by the customer, by the name of the input
	 * @return created trusted issuer, never {@code null}
	 * @throws TrustedIssuerPresetNotFoundException when the preset is not available
	 * @throws TrustedIssuerPresetInputException when an input is missing, unknown or not valid for the preset
	 */
	public NamespaceTrustedIssuer apply(
			Namespace namespace, String id, String name, Map<String, TrustedIssuerPreset.InputValue> values
	) {
		final TrustedIssuerPreset preset = get(id);

		for (TrustedIssuerPreset.Input input : preset.inputs()) {
			final TrustedIssuerPreset.InputValue value = values.get(input.name());

			if (value == null || !StringUtils.hasText(value.value())) {
				throw new TrustedIssuerPresetInputException(preset, input.name(), "is required");
			}

			final boolean accepted = input.claim() == null
					? value.type() == TrustedIssuerPreset.ConditionType.VALUE
					: input.conditionTypes().contains(value.type());

			if (!accepted) {
				throw new TrustedIssuerPresetInputException(preset, input.name(),
						"does not accept a " + value.type().name().toLowerCase(Locale.ROOT) + " condition");
			}
		}

		final Set<String> names = preset.inputs().stream()
				.map(TrustedIssuerPreset.Input::name)
				.collect(Collectors.toSet());

		for (String input : values.keySet()) {
			if (!names.contains(input)) {
				throw new TrustedIssuerPresetInputException(preset, input, "is not an input of this preset");
			}
		}

		final NamespaceTrustedIssuer issuer = namespaces.createTrustedIssuer(namespace, preset.apply(name, values));

		log.info("Created trusted issuer {} in namespace {} from the {} preset", issuer.id(), namespace.id(), preset.id());

		return issuer;
	}

}

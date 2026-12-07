package com.konfigyr.namespace.preset;

import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import org.jspecify.annotations.NullMarked;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.util.Assert;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@link TrustedIssuerPreset} for Microsoft Entra ID that is created from the identifier of an Azure tenant.
 * <p>
 * The {@code tenantId} must be a GUID. Aliases such as {@code common} or {@code organizations} are not accepted, as
 * they don't identify a single tenant. The GUID is stored in lowercase.
 * <p>
 * The issuer is the v2.0 issuer of the tenant, so tokens in the v1.0 format are not accepted. The audience is the
 * client identifier of the Konfigyr application registration and the {@code tid} claim of the subject token
 * must be the tenant.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
final class AzureTrustedIssuerPreset implements TrustedIssuerPreset {

	static final String ID = "azure";

	static final String TENANT_ID = "tenantId";

	static final String TENANT_CLAIM = "tid";

	private static final String AUTHORITY = "https://login.microsoftonline.com/";

	private static final Pattern GUID = Pattern.compile(
			"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$"
	);

	private static final List<Input> INPUTS = List.of(Input.of(TENANT_ID, InputType.GUID, TENANT_CLAIM, ConditionType.VALUE));

	private final String clientId;

	/**
	 * Creates a new preset from its registration.
	 *
	 * @param registration registration of the preset, its client identifier can't be blank
	 */
	AzureTrustedIssuerPreset(TrustedIssuerPresetProperties.AzurePresetRegistration registration) {
		Assert.hasText(registration.getClientId(), "Konfigyr Azure application client identifier must not be blank");

		this.clientId = registration.getClientId().strip();
	}

	@Override
	public String id() {
		return ID;
	}

	@Override
	public String label() {
		return "Microsoft Azure";
	}

	@Override
	public List<Input> inputs() {
		return INPUTS;
	}

	@Override
	public NamespaceTrustedIssuerDefinition apply(String name, Map<String, InputValue> values) {
		final InputValue tenant = values.get(TENANT_ID).map(it -> it.strip().toLowerCase(Locale.ROOT));

		if (!GUID.matcher(tenant.value()).matches()) {
			throw new TrustedIssuerPresetInputException(this, TENANT_ID, "must be the GUID of an Azure tenant");
		}

		return NamespaceTrustedIssuerDefinition.builder()
				.name(name)
				.description("Microsoft Entra ID tenant " + tenant.value())
				.issuerUri(AUTHORITY + tenant.value() + "/v2.0")
				.jwksUri(AUTHORITY + tenant.value() + "/discovery/v2.0/keys")
				.allowedAudience(clientId)
				.allowedAlgorithm(SignatureAlgorithm.RS256)
				.claimCondition(tenant.toClaimConditionDefinition(TENANT_CLAIM))
				.build();
	}

}

package com.konfigyr.feature;

import org.jspecify.annotations.NonNull;

/**
 * Feature values provider that provides Konfigyr Beta available features.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
final class BetaFeatureValuesProvider implements FeatureValuesProvider {

	private static final FeatureValues BETA_FEATURES = FeatureValues.builder()
			.add("namespace.members_count", FeatureValue.unlimited())
			.add("namespace.services_count", FeatureValue.unlimited())
			.add("namespace.api_rate_limit", FeatureValue.rateLimit(1000, DurationUnit.MINUTES))
			.add("audit.retention", FeatureValue.limited(180))
			.add("kms.keysets_count", FeatureValue.unlimited())
			.add("vault.change_history_retention", FeatureValue.limited(365))
			.add("vault.profiles_count", FeatureValue.unlimited())
			.add("artifactory.private_artifacts_count", FeatureValue.unlimited())
			.build();

	@NonNull
	@Override
	public FeatureValues get(@NonNull String namespace) {
		return BETA_FEATURES;
	}
}

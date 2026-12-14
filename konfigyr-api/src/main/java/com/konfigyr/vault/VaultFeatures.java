package com.konfigyr.vault;

import com.konfigyr.feature.FeatureDefinition;
import com.konfigyr.feature.LimitedFeatureValue;

/**
 * Interface that exposes Vault {@link FeatureDefinition feature definitions}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@SuppressWarnings("InterfaceIsType")
public interface VaultFeatures {

	/**
	 * Feature definition that defines for how many days the {@link ChangeHistory change history} of a
	 * {@link com.konfigyr.namespace.Namespace} is kept, together with its {@link PropertyHistory property history}.
	 * <p>
	 * The value is expressed in days. An unlimited value, or a missing value, keeps the history forever.
	 */
	FeatureDefinition<LimitedFeatureValue> CHANGE_HISTORY_RETENTION = FeatureDefinition.of("vault.change_history_retention", LimitedFeatureValue.class);

}

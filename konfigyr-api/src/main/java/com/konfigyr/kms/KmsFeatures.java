package com.konfigyr.kms;

import com.konfigyr.feature.FeatureDefinition;
import com.konfigyr.feature.LimitedFeatureValue;

/**
 * Interface that exposes KMS {@link FeatureDefinition feature definitions}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@SuppressWarnings("InterfaceIsType")
public interface KmsFeatures {

	/**
	 * Feature definition that is used to define how many {@link KeysetMetadata keysets} can one
	 * {@link com.konfigyr.namespace.Namespace} have.
	 * <p>
	 * Every keyset of the namespace counts, whatever its {@link KeysetMetadataState state} is. A keyset
	 * stops counting only when it is deleted. A namespace without a value can not create keysets.
	 */
	FeatureDefinition<LimitedFeatureValue> KEYSETS_COUNT = FeatureDefinition.of("kms.keysets_count", LimitedFeatureValue.class);

}

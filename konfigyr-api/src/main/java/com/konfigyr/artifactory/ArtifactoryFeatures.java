package com.konfigyr.artifactory;

import com.konfigyr.feature.FeatureDefinition;
import com.konfigyr.feature.LimitedFeatureValue;

/**
 * Interface that exposes Artifactory {@link FeatureDefinition feature definitions}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@SuppressWarnings("InterfaceIsType")
public interface ArtifactoryFeatures {

	/**
	 * Feature definition that is used to define how many {@link ArtifactVisibility#PRIVATE private}
	 * artifacts can one {@link com.konfigyr.namespace.Namespace} own.
	 * <p>
	 * Public artifacts never count. An artifact stops counting when it becomes public or when it is
	 * deregistered. A namespace without a value can not own private artifacts.
	 */
	FeatureDefinition<LimitedFeatureValue> PRIVATE_ARTIFACTS_COUNT = FeatureDefinition.of(
			"artifactory.private_artifacts_count", LimitedFeatureValue.class
	);

}

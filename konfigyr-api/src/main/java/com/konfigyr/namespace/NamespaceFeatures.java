package com.konfigyr.namespace;

import com.konfigyr.feature.FeatureDefinition;
import com.konfigyr.feature.LimitedFeatureValue;
import com.konfigyr.feature.RateLimitFeatureValue;

/**
 * Interface that exposes Namespace {@link FeatureDefinition feature definitions}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@SuppressWarnings("InterfaceIsType")
public interface NamespaceFeatures {

	/**
	 * Feature definition that is used to define how many {@link com.konfigyr.membership.Member members}
	 * can one {@link Namespace} have.
	 */
	FeatureDefinition<LimitedFeatureValue> MEMBERS_COUNT = FeatureDefinition.of("namespace.members_count", LimitedFeatureValue.class);

	/**
	 * Feature definition that is used to define how many {@link Service services} can one {@link Namespace} have.
	 */
	FeatureDefinition<LimitedFeatureValue> SERVICES_COUNT = FeatureDefinition.of("namespace.services_count", LimitedFeatureValue.class);

	/**
	 * Feature definition that is used to define how many API requests can be sent by the machine clients
	 * of one {@link Namespace} during the time range of the rate limit.
	 * <p>
	 * A namespace without a value is limited by the default rate limit of the API.
	 */
	FeatureDefinition<RateLimitFeatureValue> API_RATE_LIMIT = FeatureDefinition.of("namespace.api_rate_limit", RateLimitFeatureValue.class);

}

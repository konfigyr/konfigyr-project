package com.konfigyr.audit;

import com.konfigyr.feature.FeatureDefinition;
import com.konfigyr.feature.LimitedFeatureValue;

/**
 * Interface that exposes audit {@link FeatureDefinition feature definitions}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@SuppressWarnings("InterfaceIsType")
public interface AuditFeatures {

	/**
	 * Feature definition that defines for how many days an {@link AuditRecord} is kept for a namespace.
	 * <p>
	 * The value is expressed in days. An unlimited value, or a missing value, keeps the records forever.
	 */
	FeatureDefinition<LimitedFeatureValue> AUDIT_RETENTION = FeatureDefinition.of("audit.retention", LimitedFeatureValue.class);

}

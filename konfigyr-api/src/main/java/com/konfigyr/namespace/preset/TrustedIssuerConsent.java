package com.konfigyr.namespace.preset;

import com.konfigyr.entity.EntityId;
import org.jspecify.annotations.NullMarked;

/**
 * State of a consent flow of a {@link ConsentingTrustedIssuerPreset} that is kept while the customer is
 * redirected to the provider.
 * <p>
 * It is stored in the token store when the flow starts and read back when it completes. Implementations
 * may carry more provider specific values and must be serializable as JSON.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
public interface TrustedIssuerConsent {

	/**
	 * Returns the identifier of the namespace that would own the trusted issuer.
	 *
	 * @return namespace identifier, never {@code null}
	 */
	EntityId namespace();

	/**
	 * Returns the identifier of the account that started the flow.
	 *
	 * @return account identifier, never {@code null}
	 */
	EntityId account();

	/**
	 * Returns the display name of the trusted issuer.
	 *
	 * @return trusted issuer name, never {@code null}
	 */
	String name();

}

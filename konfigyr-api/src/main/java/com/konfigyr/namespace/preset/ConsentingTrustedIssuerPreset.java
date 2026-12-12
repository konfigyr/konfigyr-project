package com.konfigyr.namespace.preset;

import com.konfigyr.entity.EntityId;
import com.konfigyr.namespace.Namespace;
import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import org.jspecify.annotations.NullMarked;

import java.net.URI;

/**
 * {@link TrustedIssuerPreset} that can create a trusted issuer through a consent flow of its provider.
 * <p>
 * The flow has three steps. The consent is prepared and stored, the customer is redirected to the provider
 * with the key of the stored consent as the state, and the flow is completed with the parameters that the
 * provider sent back.
 *
 * @param <C> type of the consent that is stored during the flow
 * @param <P> type of the parameters that the provider sends back
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
public interface ConsentingTrustedIssuerPreset<C extends TrustedIssuerConsent, P> extends TrustedIssuerPreset {

	/**
	 * Creates the consent of a new flow.
	 *
	 * @param namespace namespace that would own the trusted issuer
	 * @param account account that starts the flow
	 * @param name display name of the trusted issuer
	 * @return consent to be stored, never {@code null}
	 */
	C prepare(Namespace namespace, EntityId account, String name);

	/**
	 * Returns the URI of the consent page of the provider.
	 *
	 * @param consent consent of the flow
	 * @param state key of the stored consent, sent back by the provider
	 * @return consent page URI, never {@code null}
	 */
	URI start(C consent, String state);

	/**
	 * Creates the trusted issuer definition from the parameters that the provider sent back.
	 *
	 * @param consent stored consent of the flow
	 * @param parameters parameters that the provider sent back
	 * @return trusted issuer definition, never {@code null}
	 * @throws TrustedIssuerPresetConsentException when the provider reports that the consent failed
	 * @throws TrustedIssuerPresetInputException when a returned value is not valid for the preset
	 */
	NamespaceTrustedIssuerDefinition complete(C consent, P parameters);

}

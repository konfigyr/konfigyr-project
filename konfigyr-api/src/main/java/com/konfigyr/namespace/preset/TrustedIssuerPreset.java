package com.konfigyr.namespace.preset;

import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import org.jspecify.annotations.NullMarked;

import java.util.Map;

/**
 * A recipe that turns a cloud provider and the values that a customer supplies into the
 * {@link NamespaceTrustedIssuerDefinition} of a regular trusted issuer.
 * <p>
 * The preset fills in the values that the customer would otherwise have to look up, such as the issuer,
 * the key URL or the audience. The resulting issuer goes through the same validation and storage as any
 * other trusted issuer.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
public interface TrustedIssuerPreset {

	/**
	 * Returns the unique identifier of this preset, used in the URL of the API.
	 *
	 * @return preset identifier, never {@code null}
	 */
	String id();

	/**
	 * Returns the human-readable name of this preset.
	 *
	 * @return preset label, never {@code null}
	 */
	String label();

	/**
	 * Returns the values that the customer needs to supply, as the name of the input and its type.
	 * <p>
	 * Every input is required.
	 *
	 * @return preset inputs in the order they should be presented, never {@code null}
	 */
	Map<String, InputType> inputs();

	/**
	 * Creates the {@link NamespaceTrustedIssuerDefinition} for the values supplied by the customer.
	 *
	 * @param name display name of the trusted issuer
	 * @param values supplied values by the name of the {@link #inputs() input}
	 * @return trusted issuer definition, never {@code null}
	 * @throws TrustedIssuerPresetInputException when a value is not valid for this preset
	 */
	NamespaceTrustedIssuerDefinition apply(String name, Map<String, String> values);

	/**
	 * The type of value that a {@link TrustedIssuerPreset} needs from the customer.
	 */
	enum InputType {

		/**
		 * A globally unique identifier, for example the identifier of an Azure tenant.
		 */
		GUID,

		/**
		 * A free text value, for example the name of a GitHub organization, that the preset validates itself.
		 */
		TEXT

	}

}

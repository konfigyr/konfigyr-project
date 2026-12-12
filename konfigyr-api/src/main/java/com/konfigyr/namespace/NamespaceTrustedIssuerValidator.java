package com.konfigyr.namespace;

import com.konfigyr.http.OutboundPolicyValidator;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NullMarked;
import org.springframework.util.StringUtils;
import org.springframework.validation.Errors;

/**
 * Checks that the URIs of a {@link NamespaceTrustedIssuerDefinition} can be used as the target
 * of an outbound request.
 * <p>
 * The issuer URI is used for the OIDC discovery and the JWKS URI is used to retrieve the signing keys.
 * Both are checked using the {@link OutboundPolicyValidator}, the JWKS URI only when it is specified.
 * <p>
 * Errors are rejected using the {@link #ISSUER_URI_NOT_PERMITTED} and {@link #JWKS_URI_NOT_PERMITTED}
 * error codes, so that the messages can be translated. The target of the {@link Errors} should resolve the
 * {@code issuerUri} and {@code jwksUri} fields of the definition, for example by using a
 * {@link org.springframework.validation.DirectFieldBindingResult}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see NamespaceTrustedIssuerDefinition
 */
@NullMarked
@RequiredArgsConstructor
final class NamespaceTrustedIssuerValidator {

	private static final String CODE_PREFIX = NamespaceTrustedIssuerValidator.class.getName() + ".";

	/**
	 * Error code used when the issuer URI is not permitted by the outbound request policies.
	 */
	static final String ISSUER_URI_NOT_PERMITTED = CODE_PREFIX + "ISSUER_URI_NOT_PERMITTED";

	/**
	 * Error code used when the JWKS URI is not permitted by the outbound request policies.
	 */
	static final String JWKS_URI_NOT_PERMITTED = CODE_PREFIX + "JWKS_URI_NOT_PERMITTED";

	private final OutboundPolicyValidator validator;

	/**
	 * Validates the URIs of the given definition.
	 *
	 * @param definition the definition to be validated
	 * @param errors     the errors that should collect the violations
	 */
	void validate(NamespaceTrustedIssuerDefinition definition, Errors errors) {
		if (!validator.validate(definition.issuerUri())) {
			errors.rejectValue("issuerUri", ISSUER_URI_NOT_PERMITTED,
					"Issuer URI is not permitted by the outbound request policies");
		}

		if (StringUtils.hasText(definition.jwksUri()) && !validator.validate(definition.jwksUri())) {
			errors.rejectValue("jwksUri", JWKS_URI_NOT_PERMITTED,
					"JWKS URI is not permitted by the outbound request policies");
		}
	}

}

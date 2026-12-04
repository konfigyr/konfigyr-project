package com.konfigyr.identity.authorization;

import org.jspecify.annotations.NonNull;
import org.springframework.util.Assert;

/**
 * Defines the types of principals that an {@link org.springframework.security.oauth2.server.authorization.OAuth2Authorization}
 * can be granted for.
 * <p>
 * Each type determines how the principal is resolved from its {@link PrincipalReference#id() identifier}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see PrincipalReference
 */
enum PrincipalType {

	/**
	 * A user account. The identifier is the serialized {@link com.konfigyr.entity.EntityId} of the account.
	 */
	ACCOUNT,

	/**
	 * A registered OAuth client acting on its own. The identifier is the registered client identifier.
	 */
	CLIENT;

	/**
	 * Returns the {@link PrincipalType} that is persisted as the given value.
	 *
	 * @param value the persisted value, can't be blank
	 * @return the matching principal type, never {@literal null}
	 * @throws IllegalArgumentException when the value does not match any principal type
	 */
	@NonNull
	static PrincipalType from(String value) {
		Assert.hasText(value, "Principal type value can not be blank");

		for (PrincipalType type : values()) {
			if (type.name().equalsIgnoreCase(value)) {
				return type;
			}
		}

		throw new IllegalArgumentException("Unsupported principal type: " + value);
	}

}

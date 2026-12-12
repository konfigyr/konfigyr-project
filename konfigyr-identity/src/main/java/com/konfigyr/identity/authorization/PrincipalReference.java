package com.konfigyr.identity.authorization;

import com.konfigyr.entity.EntityId;
import org.jspecify.annotations.NonNull;
import org.springframework.util.Assert;

/**
 * Identifies the principal of a stored authorization.
 * <p>
 * The reference holds only the {@link PrincipalType type} and the identifier of the principal.
 * The principal itself is never persisted, it is resolved again from its reference when the
 * authorization is read.
 *
 * @param type the type of the principal, can't be {@literal null}
 * @param id   the identifier of the principal, can't be blank
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see PrincipalType
 */
record PrincipalReference(@NonNull PrincipalType type, @NonNull String id) {

	PrincipalReference {
		Assert.notNull(type, "Principal type can not be null");
		Assert.hasText(id, "Principal identifier can not be blank");
	}

	/**
	 * Creates a reference to a user account.
	 *
	 * @param id the account entity identifier, can't be {@literal null}
	 * @return the account reference, never {@literal null}
	 */
	@NonNull
	static PrincipalReference account(EntityId id) {
		Assert.notNull(id, "Account entity identifier can not be null");
		return new PrincipalReference(PrincipalType.ACCOUNT, id.serialize());
	}

	/**
	 * Creates a reference to a registered OAuth client.
	 *
	 * @param id the registered client identifier, can't be blank
	 * @return the client reference, never {@literal null}
	 */
	@NonNull
	static PrincipalReference client(String id) {
		return new PrincipalReference(PrincipalType.CLIENT, id);
	}

}

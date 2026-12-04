package com.konfigyr.identity.authorization;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * Resolves the principal that a {@link PrincipalReference} points to.
 * <p>
 * The principal is always read from its source of truth, so a stored authorization never
 * outlives the validity of its principal.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see PrincipalReference
 */
interface PrincipalResolver {

	/**
	 * Resolves the principal for the given reference.
	 * <ul>
	 *     <li>{@link PrincipalType#ACCOUNT} resolves to an active
	 *     {@link com.konfigyr.identity.authentication.AccountIdentity}</li>
	 *     <li>{@link PrincipalType#CLIENT} resolves to a
	 *     {@link org.springframework.security.oauth2.server.authorization.client.RegisteredClient}</li>
	 * </ul>
	 *
	 * @param reference the principal reference, can't be {@literal null}
	 * @return the resolved principal, or {@literal null} when the principal does not exist or is no longer valid
	 */
	@Nullable
	Object resolve(@NonNull PrincipalReference reference);

}

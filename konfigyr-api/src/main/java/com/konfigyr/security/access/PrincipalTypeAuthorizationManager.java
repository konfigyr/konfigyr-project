package com.konfigyr.security.access;

import com.konfigyr.security.AuthenticatedPrincipal;
import com.konfigyr.security.PrincipalType;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.Supplier;

/**
 * An {@link AuthorizationManager} that grants access only when the {@link Authentication} holds an
 * {@link AuthenticatedPrincipal} that is one of the allowed {@link PrincipalType principal types}.
 * <p>
 * Access is denied when the authentication is missing or when its principal is not an
 * {@link AuthenticatedPrincipal}.
 *
 * @param <T> the type of the object that is being authorized
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see PrincipalType
 */
@NullMarked
public final class PrincipalTypeAuthorizationManager<T> implements AuthorizationManager<T> {

	private final Set<PrincipalType> types;

	private PrincipalTypeAuthorizationManager(Set<PrincipalType> types) {
		this.types = types;
	}

	/**
	 * Creates a new {@link PrincipalTypeAuthorizationManager} that grants access to the given types.
	 *
	 * @param type the first allowed principal type, can't be {@literal null}
	 * @param others the other allowed principal types, can't be {@literal null}
	 * @param <T> the type of the object that is being authorized
	 * @return the authorization manager, never {@literal null}
	 */
	public static <T> PrincipalTypeAuthorizationManager<T> hasType(PrincipalType type, PrincipalType... others) {
		return new PrincipalTypeAuthorizationManager<>(EnumSet.of(type, others));
	}

	@Override
	public AuthorizationResult authorize(Supplier<? extends @Nullable Authentication> authentication, @Nullable T object) {
		final Authentication current = authentication.get();

		final boolean granted = current != null && AuthenticatedPrincipal.fromAuthentication(current)
				.map(AuthenticatedPrincipal::getType)
				.filter(types::contains)
				.isPresent();

		return new AuthorizationDecision(granted);
	}

}

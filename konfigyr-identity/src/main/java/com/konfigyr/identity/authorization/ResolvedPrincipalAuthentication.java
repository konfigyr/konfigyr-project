package com.konfigyr.identity.authorization;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

import java.io.Serial;
import java.util.Collection;

/**
 * The {@link org.springframework.security.core.Authentication} of a stored authorization that is
 * handed to the Authorization Server when the authorization is read.
 * <p>
 * The principal is the one that was resolved from the stored {@link PrincipalReference}.
 * The only thing that is kept from the original login are the {@link FactorGrantedAuthority factors}.
 * There are no credentials, details or other authorities.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see PrincipalResolver
 */
@NullMarked
final class ResolvedPrincipalAuthentication extends AbstractAuthenticationToken {

	@Serial
	private static final long serialVersionUID = 1L;

	private final Object principal;

	/**
	 * Creates a new authenticated {@link ResolvedPrincipalAuthentication}.
	 *
	 * @param principal the resolved principal, can't be {@literal null}
	 * @param factors   the factors of the original login, can't be {@literal null}
	 */
	ResolvedPrincipalAuthentication(Object principal, Collection<FactorGrantedAuthority> factors) {
		super(factors);
		this.principal = principal;
		setAuthenticated(true);
	}

	@Override
	public Object getPrincipal() {
		return principal;
	}

	@Nullable
	@Override
	public Object getCredentials() {
		return null;
	}

	@Override
	public String getName() {
		if (principal instanceof RegisteredClient client) {
			return client.getClientId();
		}

		return super.getName();
	}

}

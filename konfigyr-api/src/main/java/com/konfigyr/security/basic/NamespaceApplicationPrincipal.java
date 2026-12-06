package com.konfigyr.security.basic;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.konfigyr.entity.EntityId;
import com.konfigyr.namespace.Namespace;
import com.konfigyr.security.AuthenticatedPrincipal;
import com.konfigyr.security.NamespacedPrincipal;
import com.konfigyr.security.PrincipalType;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.Value;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;

import static lombok.Builder.Default;

/**
 * Implementation of the {@link UserDetails}, {@link AuthenticatedPrincipal} interface used for Basic authentication
 * of applications within a namespace.
 * <p>
 * It is used when Config clients access the configuration server
 * using Basic authentication with {@code username} and {@code password}.
 * <p>
 * Config clients that use bearer tokens are represented by the JWT backed principal. Both kinds
 * of principals expose the owning namespace as a {@link NamespacedPrincipal}.
 *
 * @author Mila Zarkovic
 * @since 1.0.0
 */
@Value
@NullMarked
@lombok.Builder
@EqualsAndHashCode(of = { "clientId" })
@ToString(of = { "clientId", "namespaceId", "namespace", "expiresAt", "authorities" })
public class NamespaceApplicationPrincipal implements UserDetails, AuthenticatedPrincipal, NamespacedPrincipal {

	@Serial
	private static final long serialVersionUID = 2390087892807966815L;

	/**
	 * Identifier of the {@link Namespace} that owns this application, can't be {@literal null}.
	 */
	EntityId namespaceId;

	/**
	 * Name of the {@link Namespace} that owns this application, can't be {@literal null}.
	 */
	String namespace;

	/**
	 * Public identifier of the client associated with this application, can't be {@literal null}.
	 */
	String clientId;

	/**
	 * Application's secret, can't be {@literal null}.
	 */
	String password;

	/**
	 * Expiration timestamp for this application’s credentials.
	 */
	@Nullable OffsetDateTime expiresAt;

	/**
	 * Authorities which this application has, can't be {@literal null}.
	 */
	@Default
	Collection<? extends GrantedAuthority> authorities = Set.of();

	@Override
	public String get() {
		return clientId;
	}

	@Override
	public Optional<EntityId> getNamespaceId() {
		return Optional.of(namespaceId);
	}

	@Override
	public PrincipalType getType() {
		return PrincipalType.OAUTH_CLIENT;
	}

	@Override
	public Optional<String> getEmail() {
		return Optional.empty();
	}

	@Override
	public Optional<String> getDisplayName() {
		return Optional.of(namespace + "-" + clientId);
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return authorities;
	}

	@Override
	@JsonIgnore
	public String getPassword() {
		return password;
	}

	@Override
	@JsonIgnore
	public String getUsername() {
		return clientId;
	}

	@Override
	@JsonIgnore
	public boolean isCredentialsNonExpired() {
		return expiresAt == null || expiresAt.isAfter(OffsetDateTime.now());
	}
}

package com.konfigyr.identity.authorization;

import com.konfigyr.identity.AccountIdentities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ResolvedPrincipalAuthenticationTest {

	@Test
	@DisplayName("should create authenticated token with the account principal and factors only")
	void shouldCreateAccountAuthentication() {
		final var identity = AccountIdentities.john().build();
		final var factor = FactorGrantedAuthority.fromAuthority(FactorGrantedAuthority.PASSWORD_AUTHORITY);

		final var authentication = new ResolvedPrincipalAuthentication(identity, List.of(factor));

		assertThat(authentication.isAuthenticated()).isTrue();
		assertThat(authentication.getPrincipal()).isSameAs(identity);
		assertThat(authentication.getCredentials()).isNull();
		assertThat(authentication.getDetails()).isNull();
		assertThat(authentication.getName()).isEqualTo(identity.getName());
		assertThat(authentication.getAuthorities()).containsExactly(factor);
	}

	@Test
	@DisplayName("should use the client identifier as the name of a registered client principal")
	void shouldCreateClientAuthentication() {
		final var client = RegisteredClient.withId("registration-id")
				.clientId("kfg-client")
				.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
				.authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
				.build();

		final var authentication = new ResolvedPrincipalAuthentication(client, List.of());

		assertThat(authentication.getPrincipal()).isSameAs(client);
		assertThat(authentication.getName()).isEqualTo("kfg-client");
		assertThat(authentication.getAuthorities()).isEmpty();
	}

}

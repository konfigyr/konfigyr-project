package com.konfigyr.identity.authorization;

import com.konfigyr.entity.EntityId;
import com.konfigyr.identity.AccountIdentities;
import com.konfigyr.identity.authentication.AccountIdentity;
import com.konfigyr.identity.authentication.AccountIdentityService;
import com.konfigyr.identity.authentication.AccountIdentityStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

@ExtendWith(MockitoExtension.class)
class DefaultPrincipalResolverTest {

	@Mock
	AccountIdentityService accounts;

	@Mock
	RegisteredClientRepository clients;

	@Test
	@DisplayName("should resolve active account principal")
	void shouldResolveAccount() {
		final var identity = AccountIdentities.john().build();
		doReturn(identity).when(accounts).get(identity.getName());

		assertThat(resolver().resolve(PrincipalReference.account(identity.getId())))
				.isSameAs(identity);
	}

	@Test
	@DisplayName("should not resolve account principal that does not exist")
	void shouldNotResolveMissingAccount() {
		final var id = EntityId.from(1);
		doThrow(new UsernameNotFoundException("missing")).when(accounts).get(id.serialize());

		assertThat(resolver().resolve(PrincipalReference.account(id))).isNull();
	}

	@Test
	@DisplayName("should not resolve suspended or deactivated account principals")
	void shouldNotResolveInactiveAccounts() {
		for (AccountIdentityStatus status : new AccountIdentityStatus[] {
				AccountIdentityStatus.SUSPENDED, AccountIdentityStatus.DEACTIVATED
		}) {
			final AccountIdentity identity = AccountIdentities.john().status(status).build();
			doReturn(identity).when(accounts).get(identity.getName());

			assertThat(resolver().resolve(PrincipalReference.account(identity.getId())))
					.describedAs("Account with status %s should not be resolved", status)
					.isNull();
		}
	}

	@Test
	@DisplayName("should resolve registered client principal")
	void shouldResolveClient() {
		final var client = registeredClient("kfg-client");
		doReturn(client).when(clients).findById("kfg-client");

		assertThat(resolver().resolve(PrincipalReference.client("kfg-client")))
				.isSameAs(client);
	}

	@Test
	@DisplayName("should not resolve client principal that is not registered")
	void shouldNotResolveMissingClient() {
		doReturn(null).when(clients).findById("kfg-client");

		assertThat(resolver().resolve(PrincipalReference.client("kfg-client"))).isNull();
	}

	@Test
	@DisplayName("should not resolve null reference")
	void shouldNotResolveNullReference() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> resolver().resolve(null))
				.withMessageContaining("Principal reference can not be null");
	}

	private PrincipalResolver resolver() {
		return new DefaultPrincipalResolver(accounts, clients);
	}

	private static RegisteredClient registeredClient(String clientId) {
		return RegisteredClient.withId("registration-id")
				.clientId(clientId)
				.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
				.authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
				.build();
	}

}

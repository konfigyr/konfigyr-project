package com.konfigyr.identity.authorization;

import com.konfigyr.identity.authentication.AccountIdentity;
import com.konfigyr.identity.authentication.AccountIdentityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.util.Assert;

/**
 * Implementation of the {@link PrincipalResolver} that reads accounts from the
 * {@link AccountIdentityService} and clients from the {@link RegisteredClientRepository}.
 * <p>
 * An account that is not {@link AccountIdentity#isEnabled() enabled} is not a valid principal.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Slf4j
@NullMarked
@RequiredArgsConstructor
class DefaultPrincipalResolver implements PrincipalResolver {

	private final AccountIdentityService accounts;
	private final RegisteredClientRepository clients;

	@Nullable
	@Override
	public Object resolve(PrincipalReference reference) {
		Assert.notNull(reference, "Principal reference can not be null");

		return switch (reference.type()) {
			case ACCOUNT -> resolveAccount(reference.id());
			case CLIENT -> resolveClient(reference.id());
		};
	}

	@Nullable
	private AccountIdentity resolveAccount(String id) {
		final AccountIdentity identity;

		try {
			identity = accounts.get(id);
		} catch (UsernameNotFoundException ex) {
			log.debug("Could not resolve account principal as it does not exist: [id={}]", id);
			return null;
		}

		if (!identity.isEnabled()) {
			log.debug("Could not resolve account principal as it is not active: [id={}, status={}]",
					id, identity.getStatus());
			return null;
		}

		return identity;
	}

	@Nullable
	private RegisteredClient resolveClient(String id) {
		final RegisteredClient client = clients.findById(id);

		if (client == null) {
			log.debug("Could not resolve client principal as it is not registered: [id={}]", id);
		}

		return client;
	}

}

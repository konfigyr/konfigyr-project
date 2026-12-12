package com.konfigyr.security.access;

import com.konfigyr.security.PrincipalType;
import com.konfigyr.test.TestPrincipals;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;

import static org.assertj.core.api.Assertions.assertThat;

class PrincipalTypeAuthorizationManagerTest {

	final AuthorizationManager<Object> manager = PrincipalTypeAuthorizationManager.hasType(PrincipalType.OAUTH_CLIENT);

	@Test
	@DisplayName("should grant access when principal has an allowed type")
	void grantsAllowedType() {
		assertThat(authorize(TestPrincipals.application("kfg-client")))
				.isTrue();
	}

	@Test
	@DisplayName("should grant access when principal matches any of the allowed types")
	void grantsAnyOfAllowedTypes() {
		final AuthorizationManager<Object> multiple = PrincipalTypeAuthorizationManager
				.hasType(PrincipalType.OAUTH_CLIENT, PrincipalType.USER_ACCOUNT);

		assertThat(multiple.authorize(() -> TestPrincipals.john(), null))
				.satisfies(result -> assertThat(result.isGranted()).isTrue());
	}

	@Test
	@DisplayName("should deny access when principal has a different type")
	void deniesOtherType() {
		assertThat(authorize(TestPrincipals.john()))
				.isFalse();
	}

	@Test
	@DisplayName("should deny access when principal is not an authenticated principal")
	void deniesForeignPrincipal() {
		assertThat(authorize(new TestingAuthenticationToken("john", "doe")))
				.isFalse();
	}

	@Test
	@DisplayName("should deny access when authentication is not present")
	void deniesMissingAuthentication() {
		assertThat(authorize(null))
				.isFalse();
	}

	private boolean authorize(Authentication authentication) {
		return manager.authorize(() -> authentication, null).isGranted();
	}

}

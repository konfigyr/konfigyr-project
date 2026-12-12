package com.konfigyr.identity.authorization;

import com.konfigyr.entity.EntityId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class PrincipalReferenceTest {

	@Test
	@DisplayName("should create account reference from entity identifier")
	void shouldCreateAccountReference() {
		final var id = EntityId.from(1);

		assertThat(PrincipalReference.account(id))
				.returns(PrincipalType.ACCOUNT, PrincipalReference::type)
				.returns(id.serialize(), PrincipalReference::id);
	}

	@Test
	@DisplayName("should create client reference from registered client identifier")
	void shouldCreateClientReference() {
		assertThat(PrincipalReference.client("kfg-client"))
				.returns(PrincipalType.CLIENT, PrincipalReference::type)
				.returns("kfg-client", PrincipalReference::id);
	}

	@Test
	@DisplayName("should not create reference with missing values")
	void shouldNotCreateInvalidReference() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new PrincipalReference(null, "id"))
				.withMessageContaining("Principal type can not be null");

		assertThatIllegalArgumentException()
				.isThrownBy(() -> new PrincipalReference(PrincipalType.CLIENT, " "))
				.withMessageContaining("Principal identifier can not be blank");

		assertThatIllegalArgumentException()
				.isThrownBy(() -> PrincipalReference.account(null))
				.withMessageContaining("Account entity identifier can not be null");
	}

	@Test
	@DisplayName("should resolve principal type from persisted value")
	void shouldResolvePrincipalType() {
		assertThat(PrincipalType.from("ACCOUNT")).isEqualTo(PrincipalType.ACCOUNT);
		assertThat(PrincipalType.from("client")).isEqualTo(PrincipalType.CLIENT);
	}

	@Test
	@DisplayName("should not resolve unknown principal type")
	void shouldNotResolveUnknownPrincipalType() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> PrincipalType.from("system"))
				.withMessageContaining("Unsupported principal type: system");

		assertThatIllegalArgumentException()
				.isThrownBy(() -> PrincipalType.from(""))
				.withMessageContaining("can not be blank");
	}

}

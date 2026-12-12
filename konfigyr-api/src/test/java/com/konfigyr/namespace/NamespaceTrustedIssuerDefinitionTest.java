package com.konfigyr.namespace;

import com.konfigyr.security.ClaimConditionDefinition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class NamespaceTrustedIssuerDefinitionTest {

	@Test
	@DisplayName("should create a definition with valid claim conditions")
	void shouldAcceptValidConditions() {
		final var definition = builder()
				.claimCondition(new ClaimConditionDefinition.Value("environment", "production"))
				.claimCondition(new ClaimConditionDefinition.Pattern("sub", "repo:acme/.*"))
				.build();

		assertThat(definition.claimConditions()).hasSize(2);
	}

	@Test
	@DisplayName("should reject a definition with a claim condition that can't be created")
	void shouldRejectInvalidConditions() {
		assertThatIllegalArgumentException().isThrownBy(() -> builder()
				.claimCondition(new ClaimConditionDefinition.Pattern("sub", "[unclosed"))
				.build()
		);

		assertThatIllegalArgumentException().isThrownBy(() -> builder()
				.claimCondition(new ClaimConditionDefinition.Value("iat", "a"))
				.build()
		);

		assertThatIllegalArgumentException().isThrownBy(() -> builder()
				.claimConditions(List.of(new ClaimConditionDefinition.Composite(
						com.konfigyr.security.CompositeClaimCondition.Operator.ALL, "sub",
						List.of(new ClaimConditionDefinition.Value("oid", "a"))
				)))
				.build()
		);
	}

	private static NamespaceTrustedIssuerDefinition.Builder builder() {
		return NamespaceTrustedIssuerDefinition.builder()
				.name("Issuer")
				.issuerUri("https://ci.example.com")
				.allowedAudience("konfigyr-api")
				.allowedAlgorithm(SignatureAlgorithm.RS256);
	}

}

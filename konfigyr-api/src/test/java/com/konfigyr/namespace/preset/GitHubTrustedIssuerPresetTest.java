package com.konfigyr.namespace.preset;

import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import com.konfigyr.security.ClaimConditionDefinition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GitHubTrustedIssuerPresetTest {

	final GitHubTrustedIssuerPreset preset = new GitHubTrustedIssuerPreset();

	@Test
	@DisplayName("should describe the preset and its input")
	void shouldDescribePreset() {
		assertThat(preset.id()).isEqualTo("github");
		assertThat(preset.label()).isEqualTo("GitHub Actions");
		assertThat(preset.inputs()).containsExactly(TrustedIssuerPreset.Input.of(
				"owner", TrustedIssuerPreset.InputType.TEXT, "repository_owner", TrustedIssuerPreset.ConditionType.VALUE
		));
	}

	@Test
	@DisplayName("should create trusted issuer definition for a GitHub owner")
	void shouldApplyOwner() {
		assertThat(preset.apply("GitHub", Map.of("owner", TrustedIssuerPreset.InputValue.of("octo-org"))))
				.returns("GitHub", NamespaceTrustedIssuerDefinition::name)
				.returns("https://token.actions.githubusercontent.com", NamespaceTrustedIssuerDefinition::issuerUri)
				.returns("https://token.actions.githubusercontent.com/.well-known/jwks", NamespaceTrustedIssuerDefinition::jwksUri)
				.returns(null, NamespaceTrustedIssuerDefinition::maxTokenAge)
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("https://github.com/octo-org"))
				.satisfies(it -> assertThat(it.allowedAlgorithms()).containsExactly(SignatureAlgorithm.RS256))
				.satisfies(it -> assertThat(it.claimConditions())
						.containsExactly(new ClaimConditionDefinition.Value("repository_owner", "octo-org")));
	}

	@Test
	@DisplayName("should ignore whitespace around the owner and keep its case")
	void shouldKeepOwnerCase() {
		assertThat(preset.apply("GitHub", Map.of("owner", TrustedIssuerPreset.InputValue.of("  Octo-Org "))))
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("https://github.com/Octo-Org"))
				.satisfies(it -> assertThat(it.claimConditions()).containsExactly(new ClaimConditionDefinition.Value("repository_owner", "Octo-Org")));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"", " ", "octo/repo", "octo org", "-octo", "octo-", "octo--org", "octo_org", "octo.org", "octo@org",
			"a2345678901234567890123456789012345678901"
	})
	@DisplayName("should reject a value that is not a GitHub owner name")
	void shouldRejectInvalidOwner(String owner) {
		assertThatThrownBy(() -> preset.apply("GitHub", Map.of("owner", TrustedIssuerPreset.InputValue.of(owner))))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("owner")
				.hasMessageContaining("github");
	}

	@Test
	@DisplayName("should accept the longest GitHub owner name")
	void shouldAcceptLongestOwner() {
		final var owner = "a".repeat(39);

		assertThat(preset.apply("GitHub", Map.of("owner", TrustedIssuerPreset.InputValue.of(owner))).claimConditions())
				.containsExactly(new ClaimConditionDefinition.Value("repository_owner", owner));
	}

}

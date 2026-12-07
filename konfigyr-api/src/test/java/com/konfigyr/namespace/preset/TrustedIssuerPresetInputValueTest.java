package com.konfigyr.namespace.preset;

import com.konfigyr.security.ClaimConditionDefinition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class TrustedIssuerPresetInputValueTest {

	@Test
	@DisplayName("should create a value condition for a value input")
	void shouldCreateValueCondition() {
		assertThat(TrustedIssuerPreset.InputValue.of("acme").toClaimConditionDefinition("namespace_path"))
				.isEqualTo(new ClaimConditionDefinition.Value("namespace_path", "acme"));
	}

	@Test
	@DisplayName("should create a pattern condition for a pattern input")
	void shouldCreatePatternCondition() {
		final var value = new TrustedIssuerPreset.InputValue("acme(/.*)?", TrustedIssuerPreset.ConditionType.PATTERN);

		assertThat(value.toClaimConditionDefinition("namespace_path"))
				.isEqualTo(new ClaimConditionDefinition.Pattern("namespace_path", "acme(/.*)?"));
	}

	@Test
	@DisplayName("should use the value as it is")
	void shouldNotNormalizeValue() {
		assertThat(TrustedIssuerPreset.InputValue.of(" Acme ").toClaimConditionDefinition("namespace_path"))
				.isEqualTo(new ClaimConditionDefinition.Value("namespace_path", " Acme "));
	}

	@Test
	@DisplayName("should map the value and keep the condition type")
	void shouldMapValue() {
		final var pattern = new TrustedIssuerPreset.InputValue(" acme.* ", TrustedIssuerPreset.ConditionType.PATTERN);

		assertThat(pattern.map(String::strip))
				.isEqualTo(new TrustedIssuerPreset.InputValue("acme.*", TrustedIssuerPreset.ConditionType.PATTERN));
		assertThat(TrustedIssuerPreset.InputValue.of(" Acme ").map(String::toLowerCase))
				.isEqualTo(TrustedIssuerPreset.InputValue.of(" acme "));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> TrustedIssuerPreset.InputValue.of("acme").map(value -> null));
	}

	@Test
	@DisplayName("should reject a reserved claim and an invalid pattern")
	void shouldRejectInvalidCondition() {
		final var invalid = new TrustedIssuerPreset.InputValue("acme/(", TrustedIssuerPreset.ConditionType.PATTERN);

		assertThatIllegalArgumentException()
				.isThrownBy(() -> TrustedIssuerPreset.InputValue.of("acme").toClaimConditionDefinition("iss"));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> invalid.toClaimConditionDefinition("namespace_path"));
	}

}

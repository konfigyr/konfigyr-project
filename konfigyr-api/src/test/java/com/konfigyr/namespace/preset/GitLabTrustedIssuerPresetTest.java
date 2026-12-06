package com.konfigyr.namespace.preset;

import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import com.konfigyr.security.PatternClaimCondition;
import com.konfigyr.security.ValueClaimCondition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GitLabTrustedIssuerPresetTest {

	final GitLabTrustedIssuerPreset preset = new GitLabTrustedIssuerPreset();

	@Test
	@DisplayName("should describe the preset and its inputs in the order of the form")
	void shouldDescribePreset() {
		assertThat(preset.id()).isEqualTo("gitlab");
		assertThat(preset.label()).isEqualTo("GitLab CI/CD");
		assertThat(preset.inputs()).containsExactly(
				TrustedIssuerPreset.Input.of("instance_url", TrustedIssuerPreset.InputType.TEXT),
				TrustedIssuerPreset.Input.of("namespace_path", TrustedIssuerPreset.InputType.TEXT, "namespace_path",
						TrustedIssuerPreset.ConditionType.VALUE, TrustedIssuerPreset.ConditionType.PATTERN),
				TrustedIssuerPreset.Input.of("audience", TrustedIssuerPreset.InputType.TEXT)
		);
	}

	@Test
	@DisplayName("should create trusted issuer definition for a GitLab group")
	void shouldApplyGroup() {
		assertThat(preset.apply("GitLab", values("https://gitlab.com", "acme", "konfigyr")))
				.returns("GitLab", NamespaceTrustedIssuerDefinition::name)
				.returns("https://gitlab.com", NamespaceTrustedIssuerDefinition::issuerUri)
				.returns("https://gitlab.com/oauth/discovery/keys", NamespaceTrustedIssuerDefinition::jwksUri)
				.returns(null, NamespaceTrustedIssuerDefinition::maxTokenAge)
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("konfigyr"))
				.satisfies(it -> assertThat(it.allowedAlgorithms()).containsExactly(SignatureAlgorithm.RS256))
				.satisfies(it -> assertThat(it.claimConditions())
						.containsExactly(new ValueClaimCondition("namespace_path", "acme")));
	}

	@Test
	@DisplayName("should accept a nested group and keep the case of the path")
	void shouldApplyNestedGroup() {
		assertThat(preset.apply("GitLab", values("https://gitlab.com", " Acme/Platform.Team/api_v2 ", " konfigyr ")))
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("konfigyr"))
				.satisfies(it -> assertThat(it.claimConditions())
						.containsExactly(new ValueClaimCondition("namespace_path", "Acme/Platform.Team/api_v2")));
	}

	@Test
	@DisplayName("should create a pattern condition when the path is a pattern")
	void shouldApplyPathPattern() {
		final var path = new TrustedIssuerPreset.InputValue("acme(/.*)?", TrustedIssuerPreset.ConditionType.PATTERN);

		assertThat(preset.apply("GitLab", values("https://gitlab.com", path, "konfigyr")))
				.satisfies(it -> assertThat(it.claimConditions())
						.containsExactly(new PatternClaimCondition("namespace_path", "acme(/.*)?")))
				.satisfies(it -> assertThat(it.description()).contains("matching acme(/.*)?"));
	}

	@Test
	@DisplayName("should not apply the path rules to a pattern but require it to be a valid expression")
	void shouldValidatePathPattern() {
		final var valid = new TrustedIssuerPreset.InputValue("acme/(a|b)/.*", TrustedIssuerPreset.ConditionType.PATTERN);
		final var invalid = new TrustedIssuerPreset.InputValue("acme/(", TrustedIssuerPreset.ConditionType.PATTERN);

		assertThat(preset.apply("GitLab", values("https://gitlab.com", valid, "konfigyr")).claimConditions())
				.hasSize(1);

		assertThatThrownBy(() -> preset.apply("GitLab", values("https://gitlab.com", invalid, "konfigyr")))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("namespace_path")
				.hasMessageContaining("regular expression");
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"https://gitlab.example.com", "https://gitlab.example.com/", "  https://gitlab.example.com// "
	})
	@DisplayName("should use a self-managed instance without its trailing slash")
	void shouldApplySelfManagedInstance(String url) {
		assertThat(preset.apply("GitLab", values(url, "acme", "konfigyr")))
				.returns("https://gitlab.example.com", NamespaceTrustedIssuerDefinition::issuerUri)
				.returns("https://gitlab.example.com/oauth/discovery/keys", NamespaceTrustedIssuerDefinition::jwksUri);
	}

	@Test
	@DisplayName("should lowercase the scheme and host of the instance but keep its port and path")
	void shouldNormalizeInstance() {
		assertThat(preset.apply("GitLab", values("HTTPS://GitLab.Example.COM:8443/Git/", "acme", "konfigyr")))
				.returns("https://gitlab.example.com:8443/Git", it -> it.issuerUri())
				.returns("https://gitlab.example.com:8443/Git/oauth/discovery/keys", it -> it.jwksUri());
	}

	@Test
	@DisplayName("should keep the path of an instance that is served from a relative URL")
	void shouldApplyInstanceWithPath() {
		assertThat(preset.apply("GitLab", values("https://example.com/gitlab/", "acme", "konfigyr")))
				.returns("https://example.com/gitlab", NamespaceTrustedIssuerDefinition::issuerUri)
				.returns("https://example.com/gitlab/oauth/discovery/keys", NamespaceTrustedIssuerDefinition::jwksUri);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"", " ", "gitlab.com", "http://gitlab.com", "ftp://gitlab.com", "https://", "https:///path",
			"https://user@gitlab.com", "https://gitlab.com?a=b", "https://gitlab.com#top", "https://git lab.com"
	})
	@DisplayName("should reject an instance that is not an https URL")
	void shouldRejectInvalidInstance(String url) {
		assertThatThrownBy(() -> preset.apply("GitLab", values(url, "acme", "konfigyr")))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("instance_url")
				.hasMessageContaining("gitlab");
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"", " ", "/acme", "acme/", "acme//api", "acme api", "acme/api/", "acme@api", "acme:api", "acme\\api"
	})
	@DisplayName("should reject a namespace path that is not a GitLab path")
	void shouldRejectInvalidPath(String path) {
		assertThatThrownBy(() -> preset.apply("GitLab", values("https://gitlab.com", path, "konfigyr")))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("namespace_path")
				.hasMessageContaining("gitlab");
	}

	@ParameterizedTest
	@ValueSource(strings = { "", " " })
	@DisplayName("should reject a blank audience")
	void shouldRejectBlankAudience(String audience) {
		assertThatThrownBy(() -> preset.apply("GitLab", values("https://gitlab.com", "acme", audience)))
				.isInstanceOf(TrustedIssuerPresetInputException.class)
				.hasMessageContaining("audience");
	}

	private static Map<String, TrustedIssuerPreset.InputValue> values(String instance, String path, String audience) {
		return values(instance, TrustedIssuerPreset.InputValue.of(path), audience);
	}

	private static Map<String, TrustedIssuerPreset.InputValue> values(
			String instance, TrustedIssuerPreset.InputValue path, String audience
	) {
		return Map.of(
				"instance_url", TrustedIssuerPreset.InputValue.of(instance),
				"namespace_path", path,
				"audience", TrustedIssuerPreset.InputValue.of(audience)
		);
	}

}

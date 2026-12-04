package com.konfigyr.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class NamespaceApplicationSettingsTest {

	final JsonMapper mapper = JsonMapper.shared();

	@Test
	@DisplayName("should serialize and deserialize AgentSettings with redirect URIs")
	void shouldSerializeAndDeserializeAgentSettings() {
		final var settings = new NamespaceApplicationSettings.AgentSettings(
				List.of("http://localhost/callback", "http://127.0.0.1/callback")
		);

		final var json = mapper.writeValueAsString(settings);

		assertThat(json)
				.contains("\"type\":\"agent\"")
				.contains("\"redirectUris\":[\"http://localhost/callback\",\"http://127.0.0.1/callback\"]");

		assertThat(mapper.readValue(json, NamespaceApplicationSettings.class))
				.isInstanceOf(NamespaceApplicationSettings.AgentSettings.class)
				.isEqualTo(settings);
	}

	@Test
	@DisplayName("should serialize and deserialize WorkloadSettings with issuer URI and subject pattern")
	void shouldSerializeAndDeserializeWorkloadSettingsWithSubjectPattern() {
		final var settings = new NamespaceApplicationSettings.WorkloadSettings(
				"https://token.actions.githubusercontent.com",
				"repo:acme/*:ref:refs/heads/main"
		);

		final var json = mapper.writeValueAsString(settings);

		assertThat(json)
				.contains("\"type\":\"workload\"")
				.contains("\"issuerUri\":\"https://token.actions.githubusercontent.com\"")
				.contains("\"subjectPattern\":\"repo:acme/*:ref:refs/heads/main\"");

		assertThat(mapper.readValue(json, NamespaceApplicationSettings.class))
				.isInstanceOf(NamespaceApplicationSettings.WorkloadSettings.class)
				.isEqualTo(settings);
	}

	@Test
	@DisplayName("should serialize and deserialize WorkloadSettings with issuer URI only")
	void shouldSerializeAndDeserializeWorkloadSettingsWithoutSubjectPattern() {
		final var settings = new NamespaceApplicationSettings.WorkloadSettings(
				"https://token.actions.githubusercontent.com",
				null
		);

		final var json = mapper.writeValueAsString(settings);

		assertThat(json)
				.contains("\"type\":\"workload\"")
				.contains("\"issuerUri\":\"https://token.actions.githubusercontent.com\"");

		assertThat(mapper.readValue(json, NamespaceApplicationSettings.class))
				.isInstanceOf(NamespaceApplicationSettings.WorkloadSettings.class)
				.isEqualTo(settings);
	}

	@Test
	@DisplayName("should deserialize legacy WorkloadSettings that were stored without conditions")
	void shouldDeserializeLegacyWorkloadSettings() {
		final var json = """
				{"type":"workload","issuerUri":"https://gitlab.com","subjectPattern":"project_path:acme/.*"}
				""";

		final var settings = mapper.readValue(json, NamespaceApplicationSettings.class);

		assertThat(settings)
				.isInstanceOfSatisfying(NamespaceApplicationSettings.WorkloadSettings.class, workload -> {
					assertThat(workload.conditions()).isEmpty();
					assertThat(workload.effectiveConditions())
							.containsExactly(new PatternClaimCondition("sub", "project_path:acme/.*"));
				});
	}

	@Test
	@DisplayName("should serialize and deserialize WorkloadSettings with claim conditions")
	void shouldSerializeAndDeserializeWorkloadSettingsWithConditions() {
		final var settings = new NamespaceApplicationSettings.WorkloadSettings(
				"https://login.microsoftonline.com/tenant/v2.0",
				null,
				List.of(
						new ValueClaimCondition("tid", "72f988bf"),
						new PatternClaimCondition("oid", "a1b2.*")
				)
		);

		final var json = mapper.writeValueAsString(settings);

		assertThat(json)
				.contains("\"conditions\":[")
				.contains("{\"type\":\"value\",\"claim\":\"tid\",\"value\":\"72f988bf\"}")
				.contains("{\"type\":\"pattern\",\"claim\":\"oid\",\"pattern\":\"a1b2.*\"}")
				.doesNotContain("effectiveConditions");

		assertThat(mapper.readValue(json, NamespaceApplicationSettings.class)).isEqualTo(settings);
	}

	@Test
	@DisplayName("should combine claim conditions with the legacy subject pattern")
	void shouldCombineConditionsWithSubjectPattern() {
		final var condition = new ValueClaimCondition("tid", "72f988bf");
		final var settings = new NamespaceApplicationSettings.WorkloadSettings(
				"https://login.microsoftonline.com/tenant/v2.0", "repo:acme/.*", List.of(condition)
		);

		assertThat(settings.effectiveConditions())
				.containsExactly(condition, new PatternClaimCondition("sub", "repo:acme/.*"));
	}

	@Test
	@DisplayName("should have no effective conditions without conditions and subject pattern")
	void shouldHaveNoEffectiveConditions() {
		assertThat(new NamespaceApplicationSettings.WorkloadSettings("https://gitlab.com", null)
				.effectiveConditions()).isEmpty();

		assertThat(new NamespaceApplicationSettings.WorkloadSettings("https://gitlab.com", " ", null)
				.effectiveConditions()).isEmpty();
	}

	@Test
	@DisplayName("should reject WorkloadSettings with an invalid subject pattern")
	void shouldRejectInvalidSubjectPattern() {
		assertThatIllegalArgumentException().isThrownBy(() ->
				new NamespaceApplicationSettings.WorkloadSettings("https://gitlab.com", "[unclosed")
		);
	}

}

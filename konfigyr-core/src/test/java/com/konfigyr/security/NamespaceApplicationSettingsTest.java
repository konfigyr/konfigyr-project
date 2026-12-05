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
	@DisplayName("should serialize and deserialize WorkloadSettings with issuer URI only")
	void shouldSerializeAndDeserializeWorkloadSettingsWithoutConditions() {
		final var settings = new NamespaceApplicationSettings.WorkloadSettings(
				"https://token.actions.githubusercontent.com",
				List.of()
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
	@DisplayName("should treat missing WorkloadSettings conditions as none")
	void shouldTreatMissingConditionsAsNone() {
		final var json = """
				{"type":"workload","issuerUri":"https://gitlab.com"}
				""";

		assertThat(mapper.readValue(json, NamespaceApplicationSettings.class))
				.isInstanceOfSatisfying(NamespaceApplicationSettings.WorkloadSettings.class,
						workload -> assertThat(workload.conditions()).isEmpty());
	}

	@Test
	@DisplayName("should serialize and deserialize WorkloadSettings with claim conditions")
	void shouldSerializeAndDeserializeWorkloadSettingsWithConditions() {
		final var settings = new NamespaceApplicationSettings.WorkloadSettings(
				"https://login.microsoftonline.com/tenant/v2.0",
				List.of(
						new ValueClaimCondition("tid", "72f988bf"),
						new PatternClaimCondition("oid", "a1b2.*")
				)
		);

		final var json = mapper.writeValueAsString(settings);

		assertThat(json)
				.contains("\"conditions\":[")
				.contains("{\"type\":\"value\",\"claim\":\"tid\",\"value\":\"72f988bf\"}")
				.contains("{\"type\":\"pattern\",\"claim\":\"oid\",\"pattern\":\"a1b2.*\"}");

		assertThat(mapper.readValue(json, NamespaceApplicationSettings.class)).isEqualTo(settings);
	}

	@Test
	@DisplayName("should reject WorkloadSettings with a blank issuer URI")
	void shouldRejectBlankIssuerUri() {
		assertThatIllegalArgumentException().isThrownBy(() ->
				new NamespaceApplicationSettings.WorkloadSettings(" ", List.of())
		);
	}

}

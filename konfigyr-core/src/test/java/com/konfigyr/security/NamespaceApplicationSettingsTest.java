package com.konfigyr.security;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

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
						new ClaimConditionDefinition.Value("tid", "72f988bf"),
						new ClaimConditionDefinition.Pattern("oid", "a1b2.*")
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
	@DisplayName("should report violations of WorkloadSettings and its claim conditions")
	void shouldValidateWorkloadSettings() {
		assertThat(violations(new NamespaceApplicationSettings.WorkloadSettings(" ", List.of())))
				.containsExactly("issuerUri: must be a valid URL", "issuerUri: must not be blank");

		assertThat(violations(new NamespaceApplicationSettings.WorkloadSettings(
				"https://gitlab.com", List.of(new ClaimConditionDefinition.Pattern("sub", "[unclosed"))
		))).containsExactly("conditions[0].pattern: invalid or unsafe regular expression");
	}

	@Test
	@DisplayName("should report violations of AgentSettings redirect URIs")
	void shouldValidateAgentSettings() {
		assertThat(violations(new NamespaceApplicationSettings.AgentSettings(List.of())))
				.containsExactly("redirectUris: must not be empty");
	}

	private static List<String> violations(NamespaceApplicationSettings settings) {
		try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
			return factory.getValidator().validate(settings).stream()
					.map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
					.sorted()
					.toList();
		}
	}

}

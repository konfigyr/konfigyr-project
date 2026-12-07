package com.konfigyr.namespace;

import com.konfigyr.entity.EntityId;
import com.konfigyr.security.ClaimConditionDefinition;
import com.konfigyr.security.NamespaceApplicationSettings;
import com.konfigyr.security.NamespaceClientType;
import com.konfigyr.security.OAuthScope;
import com.konfigyr.security.OAuthScopes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.validation.DirectFieldBindingResult;
import org.springframework.validation.Errors;

import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class NamespaceApplicationValidatorTest {

	static final ClaimConditionDefinition SUBJECT = new ClaimConditionDefinition.Pattern("sub", "repo:acme/.*");

	final NamespaceApplicationValidator validator = new NamespaceApplicationValidator();

	@Test
	@DisplayName("should accept workload application with a condition for the sub claim")
	void acceptsWorkloadWithSubjectCondition() {
		assertThat(validate(NamespaceClientType.WORKLOAD, workload(SUBJECT, new ClaimConditionDefinition.Value("team", "backend"))))
				.satisfies(errors -> assertThat(errors.hasErrors()).isFalse());
	}

	@Test
	@DisplayName("should accept workload application with the maximum number of conditions")
	void acceptsWorkloadWithMaximumConditions() {
		assertThat(validate(NamespaceClientType.WORKLOAD, workload(conditions(NamespaceApplicationValidator.MAX_CONDITIONS))))
				.satisfies(errors -> assertThat(errors.hasErrors()).isFalse());
	}

	@Test
	@DisplayName("should reject workload application without settings")
	void rejectsWorkloadWithoutSettings() {
		assertThat(validate(NamespaceClientType.WORKLOAD, null))
				.satisfies(errors -> assertThat(errors.getFieldErrors())
						.singleElement()
						.returns("settings", error -> error.getField())
						.returns(NamespaceApplicationValidator.SETTINGS_REQUIRED, error -> error.getCode()));
	}

	@Test
	@DisplayName("should reject workload application with settings of another type")
	void rejectsWorkloadWithAgentSettings() {
		assertThat(validate(NamespaceClientType.WORKLOAD, new NamespaceApplicationSettings.AgentSettings(
				List.of("https://127.0.0.1/callback")
		))).satisfies(errors -> assertThat(errors.getFieldErrors())
				.singleElement()
				.returns(NamespaceApplicationValidator.SETTINGS_REQUIRED, error -> error.getCode()));
	}

	@Test
	@DisplayName("should reject workload application without conditions")
	void rejectsWorkloadWithoutConditions() {
		assertThat(validate(NamespaceClientType.WORKLOAD, workload()))
				.satisfies(errors -> assertThat(errors.getFieldErrors())
						.singleElement()
						.returns("settings.conditions", error -> error.getField())
						.returns(NamespaceApplicationValidator.SUBJECT_CONDITION_REQUIRED, error -> error.getCode()));
	}

	@Test
	@DisplayName("should reject workload application without a condition for the sub claim")
	void rejectsWorkloadWithoutSubjectCondition() {
		assertThat(validate(NamespaceClientType.WORKLOAD, workload(new ClaimConditionDefinition.Value("team", "backend"))))
				.satisfies(errors -> assertThat(errors.getFieldErrors())
						.singleElement()
						.returns("settings.conditions", error -> error.getField())
						.returns(NamespaceApplicationValidator.SUBJECT_CONDITION_REQUIRED, error -> error.getCode()));
	}

	@Test
	@DisplayName("should reject workload application with too many conditions")
	void rejectsWorkloadWithTooManyConditions() {
		assertThat(validate(NamespaceClientType.WORKLOAD, workload(conditions(NamespaceApplicationValidator.MAX_CONDITIONS + 1))))
				.satisfies(errors -> assertThat(errors.getFieldErrors())
						.singleElement()
						.returns("settings.conditions", error -> error.getField())
						.returns(NamespaceApplicationValidator.CONDITIONS_LIMIT_EXCEEDED, error -> error.getCode())
						.returns(new Object[] { NamespaceApplicationValidator.MAX_CONDITIONS }, error -> error.getArguments()));
	}

	@Test
	@DisplayName("should reject workload application with two conditions for the same claim")
	void rejectsWorkloadWithDuplicateClaims() {
		assertThat(validate(NamespaceClientType.WORKLOAD, workload(SUBJECT, new ClaimConditionDefinition.Value("sub", "repo:acme/api"))))
				.satisfies(errors -> assertThat(errors.getFieldErrors())
						.singleElement()
						.returns("settings.conditions", error -> error.getField())
						.returns(NamespaceApplicationValidator.CONDITIONS_DUPLICATED, error -> error.getCode()));
	}

	@Test
	@DisplayName("should reject a workload application with a claim condition that can't be created")
	void rejectsInvalidConditions() {
		assertThat(validate(NamespaceClientType.WORKLOAD, workload(SUBJECT, new ClaimConditionDefinition.Pattern("groups", "[unclosed"))))
				.satisfies(errors -> assertThat(errors.getFieldErrors())
						.singleElement()
						.returns("settings.conditions", error -> error.getField())
						.returns(NamespaceApplicationValidator.CONDITIONS_INVALID, error -> error.getCode()));
	}

	@Test
	@DisplayName("should report every violated rule of a workload application")
	void reportsAllViolations() {
		final var conditions = IntStream.rangeClosed(1, NamespaceApplicationValidator.MAX_CONDITIONS + 1)
				.mapToObj(index -> (ClaimConditionDefinition) new ClaimConditionDefinition.Value("team", "backend-" + index))
				.toList();

		assertThat(validate(NamespaceClientType.WORKLOAD, workload(conditions.toArray(ClaimConditionDefinition[]::new))))
				.satisfies(errors -> assertThat(errors.getFieldErrors())
						.extracting(error -> error.getCode())
						.containsExactlyInAnyOrder(
								NamespaceApplicationValidator.SUBJECT_CONDITION_REQUIRED,
								NamespaceApplicationValidator.CONDITIONS_LIMIT_EXCEEDED,
								NamespaceApplicationValidator.CONDITIONS_DUPLICATED
						));
	}

	@Test
	@DisplayName("should reject claim conditions on an application that is not a workload")
	void rejectsConditionsOnOtherTypes() {
		assertThat(validate(NamespaceClientType.AGENT, workload(SUBJECT)))
				.satisfies(errors -> assertThat(errors.getFieldErrors())
						.singleElement()
						.returns("settings.conditions", error -> error.getField())
						.returns(NamespaceApplicationValidator.CONDITIONS_UNSUPPORTED, error -> error.getCode()));

		assertThat(validate(NamespaceClientType.SERVICE_ACCOUNT, workload(SUBJECT)))
				.satisfies(errors -> assertThat(errors.getFieldErrors())
						.singleElement()
						.returns(NamespaceApplicationValidator.CONDITIONS_UNSUPPORTED, error -> error.getCode()));
	}

	@Test
	@DisplayName("should accept an application that is not a workload without claim conditions")
	void acceptsOtherTypesWithoutConditions() {
		assertThat(validate(NamespaceClientType.SERVICE_ACCOUNT, null))
				.satisfies(errors -> assertThat(errors.hasErrors()).isFalse());

		assertThat(validate(NamespaceClientType.AGENT, workload()))
				.satisfies(errors -> assertThat(errors.hasErrors()).isFalse());

		assertThat(validate(NamespaceClientType.AGENT, new NamespaceApplicationSettings.AgentSettings(
				List.of("https://127.0.0.1/callback")
		))).satisfies(errors -> assertThat(errors.hasErrors()).isFalse());
	}

	@Test
	@DisplayName("should validate against the given type instead of the type of the definition")
	void validatesAgainstGivenType() {
		final var definition = definition(NamespaceClientType.AGENT, workload(new ClaimConditionDefinition.Value("team", "backend")));
		final Errors errors = new DirectFieldBindingResult(definition, "definition");

		validator.validate(NamespaceClientType.WORKLOAD, definition, errors);

		assertThat(errors.getFieldErrors())
				.singleElement()
				.returns(NamespaceApplicationValidator.SUBJECT_CONDITION_REQUIRED, error -> error.getCode());
	}

	private Errors validate(NamespaceClientType type, NamespaceApplicationSettings settings) {
		final var definition = definition(type, settings);
		final Errors errors = new DirectFieldBindingResult(definition, "definition");

		validator.validate(type, definition, errors);
		return errors;
	}

	private static NamespaceApplicationDefinition definition(NamespaceClientType type, NamespaceApplicationSettings settings) {
		return new NamespaceApplicationDefinition(
				EntityId.from(1), type, "Application", OAuthScopes.of(OAuthScope.NAMESPACES), null, settings
		);
	}

	private static NamespaceApplicationSettings.WorkloadSettings workload(ClaimConditionDefinition... conditions) {
		return new NamespaceApplicationSettings.WorkloadSettings("https://issuer.com", List.of(conditions));
	}

	private static ClaimConditionDefinition[] conditions(int count) {
		return IntStream.rangeClosed(1, count)
				.mapToObj(index -> index == 1 ? SUBJECT : new ClaimConditionDefinition.Value("claim-" + index, "value"))
				.toArray(ClaimConditionDefinition[]::new);
	}

}

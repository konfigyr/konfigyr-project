package com.konfigyr.namespace;

import com.konfigyr.security.ClaimConditionDefinition;
import com.konfigyr.security.NamespaceApplicationSettings;
import com.konfigyr.security.NamespaceClientType;
import org.jspecify.annotations.NullMarked;
import org.springframework.security.oauth2.core.oidc.StandardClaimNames;
import org.springframework.validation.Errors;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Checks the invariants of a {@link NamespaceApplicationDefinition} that
 * can't be expressed on the definition itself.
 * <p>
 * The following rules apply to a {@link NamespaceClientType#WORKLOAD} application:
 * <ul>
 *     <li>it must have {@link NamespaceApplicationSettings.WorkloadSettings workload settings};</li>
 *     <li>its claim conditions must be valid;</li>
 *     <li>it must have a claim condition for the {@code sub} claim;</li>
 *     <li>it cannot have more than {@link #MAX_CONDITIONS} claim conditions;</li>
 *     <li>it can't have two claim conditions for the same claim.</li>
 * </ul>
 * Applications of any other type can't have claim conditions.
 * <p>
 * Errors are rejected using the {@link #SETTINGS_REQUIRED}, {@link #CONDITIONS_UNSUPPORTED}, {@link #CONDITIONS_INVALID},
 * {@link #SUBJECT_CONDITION_REQUIRED}, {@link #CONDITIONS_LIMIT_EXCEEDED} and {@link #CONDITIONS_DUPLICATED} error codes,
 * so that the messages can be translated. The target of the {@link Errors} should resolve the
 * {@code settings} and {@code settings.conditions} fields of the definition, for example
 * by using a {@link org.springframework.validation.DirectFieldBindingResult}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 * @see NamespaceApplicationDefinition
 */
@NullMarked
final class NamespaceApplicationValidator {

	/**
	 * The maximum number of claim conditions that a workload application can have.
	 */
	static final int MAX_CONDITIONS = 20;

	private static final String CODE_PREFIX = NamespaceApplicationValidationException.class.getName() + ".";

	/**
	 * Error code used when a workload application has no workload settings.
	 */
	static final String SETTINGS_REQUIRED = CODE_PREFIX + "SETTINGS_REQUIRED";

	/**
	 * Error code used when an application that is not a workload has claim conditions.
	 */
	static final String CONDITIONS_UNSUPPORTED = CODE_PREFIX + "CONDITIONS_UNSUPPORTED";

	/**
	 * Error code used when a workload application has a claim condition that can't be created from its definition.
	 */
	static final String CONDITIONS_INVALID = CODE_PREFIX + "CONDITIONS_INVALID";

	/**
	 * Error code used when a workload application has no claim condition for the {@code sub} claim.
	 */
	static final String SUBJECT_CONDITION_REQUIRED = CODE_PREFIX + "SUBJECT_CONDITION_REQUIRED";

	/**
	 * Error code used when a workload application has more than {@link #MAX_CONDITIONS} claim conditions.
	 */
	static final String CONDITIONS_LIMIT_EXCEEDED = CODE_PREFIX + "CONDITIONS_LIMIT_EXCEEDED";

	/**
	 * Error code used when a workload application has several claim conditions for the same claim.
	 */
	static final String CONDITIONS_DUPLICATED = CODE_PREFIX + "CONDITIONS_DUPLICATED";

	private static final String SETTINGS = "settings";
	private static final String CONDITIONS = "settings.conditions";

	/**
	 * Validates the definition against the given application type.
	 * <p>
	 * The type is not taken from the definition so that an update can be validated against
	 * the type of the stored application.
	 *
	 * @param type       the type of the application that the definition is applied to
	 * @param definition the definition to be validated
	 * @param errors     the errors that should collect the violations
	 */
	void validate(NamespaceClientType type, NamespaceApplicationDefinition definition, Errors errors) {
		final NamespaceApplicationSettings settings = definition.settings();

		if (type != NamespaceClientType.WORKLOAD) {
			if (settings instanceof NamespaceApplicationSettings.WorkloadSettings workload
					&& !workload.conditions().isEmpty()) {
				errors.rejectValue(CONDITIONS, CONDITIONS_UNSUPPORTED,
						"Claim conditions are only supported by workload applications");
			}
			return;
		}

		if (!(settings instanceof NamespaceApplicationSettings.WorkloadSettings workload)) {
			errors.rejectValue(SETTINGS, SETTINGS_REQUIRED, "Workload applications require workload settings");
			return;
		}

		validateConditions(workload.conditions(), errors);
	}

	private static void validateConditions(List<ClaimConditionDefinition> conditions, Errors errors) {
		for (final ClaimConditionDefinition condition : conditions) {
			try {
				condition.toCondition();
			} catch (IllegalArgumentException ex) {
				errors.rejectValue(CONDITIONS, CONDITIONS_INVALID, new Object[] { ex.getMessage() }, ex.getMessage());
			}
		}

		if (conditions.stream().noneMatch(condition -> StandardClaimNames.SUB.equals(condition.claim()))) {
			errors.rejectValue(CONDITIONS, SUBJECT_CONDITION_REQUIRED,
					"Workload applications must have a claim condition for the sub claim");
		}

		if (conditions.size() > MAX_CONDITIONS) {
			errors.rejectValue(CONDITIONS, CONDITIONS_LIMIT_EXCEEDED, new Object[] { MAX_CONDITIONS },
					"Workload applications cannot have more than " + MAX_CONDITIONS + " claim conditions");
		}

		final Set<String> claims = new HashSet<>();

		if (!conditions.stream().map(ClaimConditionDefinition::claim).allMatch(claims::add)) {
			errors.rejectValue(CONDITIONS, CONDITIONS_DUPLICATED,
					"Workload applications cannot have more than one claim condition for the same claim");
		}
	}

}

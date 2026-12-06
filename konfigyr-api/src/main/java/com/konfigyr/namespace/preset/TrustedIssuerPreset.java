package com.konfigyr.namespace.preset;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.konfigyr.namespace.NamespaceTrustedIssuerDefinition;
import com.konfigyr.security.ClaimCondition;
import com.konfigyr.security.PatternClaimCondition;
import com.konfigyr.security.ValueClaimCondition;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.util.Assert;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * A recipe that turns a cloud provider and the values that a customer supplies into the
 * {@link NamespaceTrustedIssuerDefinition} of a regular trusted issuer.
 * <p>
 * The preset fills in the values that the customer would otherwise have to look up, such as the issuer,
 * the key URL or the audience. The resulting issuer goes through the same validation and storage as any
 * other trusted issuer.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
public interface TrustedIssuerPreset {

	/**
	 * Returns the unique identifier of this preset, used in the URL of the API.
	 *
	 * @return preset identifier, never {@code null}
	 */
	String id();

	/**
	 * Returns the human-readable name of this preset.
	 *
	 * @return preset label, never {@code null}
	 */
	String label();

	/**
	 * Returns the values that the customer needs to supply.
	 * <p>
	 * Every input is required.
	 *
	 * @return preset inputs in the order they should be presented, never {@code null}
	 */
	List<Input> inputs();

	/**
	 * Creates the {@link NamespaceTrustedIssuerDefinition} for the values supplied by the customer.
	 *
	 * @param name display name of the trusted issuer
	 * @param values supplied values by the name of the {@link #inputs() input}, one for every input
	 * @return trusted issuer definition, never {@code null}
	 * @throws TrustedIssuerPresetInputException when a value is not valid for this preset
	 */
	NamespaceTrustedIssuerDefinition apply(String name, Map<String, InputValue> values);

	/**
	 * A value that a {@link TrustedIssuerPreset} needs from the customer.
	 * <p>
	 * An input that feeds a claim declares the {@code claim} and the types of the condition that
	 * the supplied value can become. The console uses them to render the claim condition builder for it.
	 * An input without a claim is used by the preset for something else, such as the audience.
	 *
	 * @param name name of the input
	 * @param type type of the value
	 * @param claim claim that the value is a condition for, {@code null} when it is not a claim input
	 * @param conditionTypes types of the condition that the value can become, empty when it is not a claim input,
	 *                       ordered as the {@link ConditionType} constants
	 */
	record Input(String name, InputType type, @Nullable String claim, Set<ConditionType> conditionTypes) {

		/**
		 * Creates an input.
		 *
		 * @param name name of the input
		 * @param type type of the value
		 * @param claim claim that the value is a condition for, {@code null} when it is not a claim input
		 * @param conditionTypes types of the condition that the value can become
		 * @throws IllegalArgumentException when only one of the claim and the condition types is set
		 */
		public Input {
			Assert.hasText(name, "Preset input name must not be blank");
			Assert.notNull(type, "Preset input type must not be null");
			Assert.isTrue(claim == null || !conditionTypes.isEmpty(),
					() -> "Preset input '%s' for a claim must allow a condition type".formatted(name));
			Assert.isTrue(claim != null || conditionTypes.isEmpty(),
					() -> "Preset input '%s' without a claim can't allow a condition type".formatted(name));
			conditionTypes = conditionTypes.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(conditionTypes));
		}

		/**
		 * Creates an input that is not a condition on a claim.
		 *
		 * @param name name of the input
		 * @param type type of the value
		 * @return the input, never {@code null}
		 */
		public static Input of(String name, InputType type) {
			return new Input(name, type, null, Set.of());
		}

		/**
		 * Creates an input that is a condition on a claim.
		 *
		 * @param name name of the input
		 * @param type type of the value
		 * @param claim claim that the value is a condition for
		 * @param conditionTypes types of the condition that the value can become, at least one
		 * @return the input, never {@code null}
		 */
		public static Input of(String name, InputType type, String claim, ConditionType... conditionTypes) {
			return new Input(name, type, claim, Set.of(conditionTypes));
		}

	}

	/**
	 * A value supplied for an {@link Input} of a {@link TrustedIssuerPreset}.
	 *
	 * @param value the supplied value
	 * @param type type of the condition that the value becomes, used by claim inputs only
	 */
	record InputValue(String value, ConditionType type) {

		/**
		 * Creates a value of the given type.
		 *
		 * @param value the supplied value
		 * @param type type of the condition that the value becomes
		 */
		public InputValue {
			Assert.notNull(value, "Preset input value must not be null");
			Assert.notNull(type, "Preset input condition type must not be null");
		}

		/**
		 * Creates a value that is compared as it is.
		 *
		 * @param value the supplied value
		 * @return the input value, never {@code null}
		 */
		public static InputValue of(String value) {
			return new InputValue(value, ConditionType.VALUE);
		}

		/**
		 * Creates a value of the same type with the value that the mapper returns for this one.
		 * <p>
		 * A preset uses it to normalize a supplied value before it validates it.
		 *
		 * @param mapper function that converts the value, can't return {@code null}
		 * @return the mapped input value, never {@code null}
		 */
		public InputValue map(UnaryOperator<String> mapper) {
			return new InputValue(mapper.apply(value), type);
		}

		/**
		 * Creates the {@link ClaimCondition} that this value stands for.
		 * <p>
		 * The value is used as it is, so a preset normalizes it before it calls this method.
		 *
		 * @param claim the claim that the condition applies to
		 * @return a {@link ValueClaimCondition} or a {@link PatternClaimCondition}, never {@code null}
		 * @throws IllegalArgumentException when the claim is blank or reserved, or when the value is not a
		 * valid condition for it, such as an invalid regular expression
		 */
		public ClaimCondition toClaimCondition(String claim) {
			return switch (type) {
				case VALUE -> new ValueClaimCondition(claim, value);
				case PATTERN -> new PatternClaimCondition(claim, value);
			};
		}

	}

	/**
	 * The type of {@link ClaimCondition} that the value of a claim input becomes.
	 */
	enum ConditionType {

		/**
		 * The claim must be equal to the value.
		 */
		@JsonProperty("value")
		VALUE,

		/**
		 * The claim must match the value as a regular expression.
		 */
		@JsonProperty("pattern")
		PATTERN

	}

	/**
	 * The type of value that a {@link TrustedIssuerPreset} needs from the customer.
	 */
	enum InputType {

		/**
		 * A globally unique identifier, for example the identifier of an Azure tenant.
		 */
		GUID,

		/**
		 * A free text value, for example the name of a GitHub organization, that the preset validates itself.
		 */
		TEXT

	}

}

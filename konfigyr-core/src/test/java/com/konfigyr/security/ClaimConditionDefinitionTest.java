package com.konfigyr.security;

import com.konfigyr.security.ClaimConditionDefinition.Composite;
import com.konfigyr.security.ClaimConditionDefinition.Pattern;
import com.konfigyr.security.ClaimConditionDefinition.Value;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.exc.InvalidTypeIdException;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static com.konfigyr.security.CompositeClaimCondition.Operator.ALL;
import static com.konfigyr.security.CompositeClaimCondition.Operator.ANY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClaimConditionDefinitionTest {

	final JsonMapper mapper = JsonMapper.shared();

	@Test
	@DisplayName("should not report violations for valid definitions")
	void shouldValidateValidDefinitions() {
		assertThat(violations(new Value("sub", "repo:acme/api"))).isEmpty();
		assertThat(violations(new Pattern("sub", "repo:acme/.*"))).isEmpty();
		assertThat(violations(new Composite(ANY, "sub", List.of(new Value("sub", "a"), new Pattern("sub", "b.*")))))
				.isEmpty();
	}

	@Test
	@DisplayName("should report blank and reserved claim paths on the claim property")
	void shouldValidateClaimPath() {
		assertThat(messages(new Value(" ", "a"))).containsExactly("claim: must not be blank");
		assertThat(messages(new Value("iat", "a")))
				.containsExactly("claim: claim is reserved and can't be used in a claim condition");
		assertThat(messages(new Pattern("exp", ".*")))
				.containsExactly("claim: claim is reserved and can't be used in a claim condition");
	}

	@Test
	@DisplayName("should report blank values and invalid patterns")
	void shouldValidateValuesAndPatterns() {
		assertThat(messages(new Value("sub", " "))).containsExactly("value: must not be blank");
		assertThat(messages(new Pattern("sub", " "))).containsExactly("pattern: must not be blank");
		assertThat(messages(new Pattern("sub", "[unclosed"))).containsExactly("pattern: invalid or unsafe regular expression");
		assertThat(messages(new Pattern("sub", "(?=lookahead)"))).containsExactly("pattern: invalid or unsafe regular expression");
	}

	@Test
	@DisplayName("should report invalid composite definitions")
	void shouldValidateComposites() {
		assertThat(messages(new Composite(null, "sub", List.of(new Value("sub", "a")))))
				.containsExactly("operator: must not be null");

		assertThat(messages(new Composite(ALL, "sub", List.of())))
				.containsExactly("conditions: must not be empty");

		assertThat(messages(new Composite(ALL, "sub", IntStream.rangeClosed(0, CompositeClaimCondition.MAX_CONDITIONS)
				.<ClaimConditionDefinition.Simple>mapToObj(it -> new Value("sub", "v" + it)).toList())))
				.containsExactly("conditions: size must be between 0 and " + CompositeClaimCondition.MAX_CONDITIONS);

		assertThat(messages(new Composite(ALL, "sub", List.of(new Value("sub", "a"), new Value("oid", "b")))))
				.containsExactly("conditions: conditions must apply to the same claim as the composite condition");
	}

	@Test
	@DisplayName("should report violations of the combined conditions with their index")
	void shouldValidateCombinedConditions() {
		assertThat(messages(new Composite(ALL, "sub", List.of(new Value("sub", "a"), new Pattern("sub", "[x")))))
				.containsExactly("conditions[1].pattern: invalid or unsafe regular expression");
	}

	@Test
	@DisplayName("should create claim conditions from valid definitions")
	void shouldCreateConditions() {
		assertThat(new Value("sub", "a").toCondition())
				.isEqualTo(new ValueClaimCondition("sub", "a"));

		assertThat(new Pattern("sub", "a.*").toCondition())
				.isEqualTo(new PatternClaimCondition("sub", "a.*"));

		assertThat(new Composite(ANY, "sub", List.of(new Value("sub", "a"), new Pattern("sub", "b.*"))).toCondition())
				.isEqualTo(new CompositeClaimCondition(ANY, "sub", List.of(
						new ValueClaimCondition("sub", "a"), new PatternClaimCondition("sub", "b.*")
				)));
	}

	@Test
	@DisplayName("should create definitions from claim conditions")
	void shouldCreateDefinitions() {
		assertThat(ClaimConditionDefinition.of(new ValueClaimCondition("sub", "a")))
				.isEqualTo(new Value("sub", "a"));

		assertThat(ClaimConditionDefinition.of(new PatternClaimCondition("sub", "a.*")))
				.isEqualTo(new Pattern("sub", "a.*"));

		assertThat(ClaimConditionDefinition.of(new CompositeClaimCondition(ALL, "sub", List.of(
				new ValueClaimCondition("sub", "a"), new PatternClaimCondition("sub", "b.*")
		)))).isEqualTo(new Composite(ALL, "sub", List.of(new Value("sub", "a"), new Pattern("sub", "b.*"))));
	}

	@Test
	@NullMarked
	@DisplayName("should reject conditions that are not supported by the definition")
	void shouldRejectUnsupportedConditions() {
		final ClaimCondition unsupported = new ClaimCondition() {
			@Override
			public String claim() {
				return "sub";
			}

			@Override
			public boolean matches(java.util.Collection<String> values) {
				return true;
			}
		};

		assertThatIllegalArgumentException()
				.isThrownBy(() -> ClaimConditionDefinition.of(unsupported))
				.withMessageContaining("Unsupported claim condition");
	}

	@MethodSource("invalidDefinitions")
	@ParameterizedTest(name = "{0}")
	@DisplayName("should have a violation for every definition that the claim condition rejects")
	void shouldBeAsStrictAsClaimConditions(ClaimConditionDefinition definition) {
		assertThat(violations(definition)).isNotEmpty();
		assertThatIllegalArgumentException().isThrownBy(definition::toCondition);
	}

	static Stream<ClaimConditionDefinition> invalidDefinitions() {
		return Stream.of(
				new Value(" ", "a"),
				new Value("iss", "a"),
				new Value("sub", " "),
				new Pattern(" ", ".*"),
				new Pattern("nbf", ".*"),
				new Pattern("sub", " "),
				new Pattern("sub", "[unclosed"),
				new Composite(ALL, " ", List.of(new Value(" ", "a"))),
				new Composite(ALL, "sub", List.of()),
				new Composite(ALL, "sub", List.of(new Value("oid", "a"))),
				new Composite(ALL, "sub", IntStream.rangeClosed(0, CompositeClaimCondition.MAX_CONDITIONS)
						.<ClaimConditionDefinition.Simple>mapToObj(it -> new Value("sub", "v" + it)).toList())
		);
	}

	@Test
	@DisplayName("should serialize and deserialize definitions")
	void shouldSerializeAndDeserialize() {
		final var value = new Value("sub", "a");
		final var pattern = new Pattern("sub", "a.*");
		final var composite = new Composite(ANY, "sub", List.of(value, pattern));

		assertThat(mapper.writeValueAsString(value))
				.isEqualTo("{\"type\":\"value\",\"claim\":\"sub\",\"value\":\"a\"}");
		assertThat(mapper.writeValueAsString(pattern))
				.isEqualTo("{\"type\":\"pattern\",\"claim\":\"sub\",\"pattern\":\"a.*\"}");
		assertThat(mapper.writeValueAsString(composite)).isEqualTo("{\"type\":\"composite\",\"operator\":\"any\","
				+ "\"claim\":\"sub\",\"conditions\":[{\"type\":\"value\",\"claim\":\"sub\",\"value\":\"a\"},"
				+ "{\"type\":\"pattern\",\"claim\":\"sub\",\"pattern\":\"a.*\"}]}");

		assertThat(mapper.readValue(mapper.writeValueAsString(value), ClaimConditionDefinition.class))
				.isEqualTo(value);
		assertThat(mapper.readValue(mapper.writeValueAsString(pattern), ClaimConditionDefinition.class))
				.isEqualTo(pattern);
		assertThat(mapper.readValue(mapper.writeValueAsString(composite), ClaimConditionDefinition.class))
				.isEqualTo(composite);
	}

	@Test
	@DisplayName("should deserialize invalid definitions without failing")
	void shouldDeserializeInvalidDefinitions() {
		assertThat(mapper.readValue("{\"type\":\"pattern\",\"claim\":\"iat\",\"pattern\":\"[x\"}",
				ClaimConditionDefinition.class)).isEqualTo(new Pattern("iat", "[x"));
	}

	@Test
	@DisplayName("should not deserialize unregistered types or composites inside a composite")
	void shouldRejectUnknownTypes() {
		assertThatThrownBy(() -> mapper.readValue("{\"type\":\"any\",\"claim\":\"sub\"}", ClaimConditionDefinition.class))
				.isInstanceOf(InvalidTypeIdException.class);

		assertThatThrownBy(() -> mapper.readValue("{\"type\":\"composite\",\"operator\":\"all\",\"claim\":\"sub\","
				+ "\"conditions\":[{\"type\":\"composite\",\"operator\":\"all\",\"claim\":\"sub\",\"conditions\":[]}]}",
				ClaimConditionDefinition.class))
				.isInstanceOf(InvalidTypeIdException.class);
	}

	private static Set<ConstraintViolation<ClaimConditionDefinition>> violations(ClaimConditionDefinition definition) {
		try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
			return factory.getValidator().validate(definition);
		}
	}

	private static List<String> messages(ClaimConditionDefinition definition) {
		return violations(definition).stream()
				.map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
				.sorted()
				.toList();
	}

}

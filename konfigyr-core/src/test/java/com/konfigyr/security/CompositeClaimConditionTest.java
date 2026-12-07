package com.konfigyr.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

import static com.konfigyr.security.CompositeClaimCondition.Operator.ALL;
import static com.konfigyr.security.CompositeClaimCondition.Operator.ANY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class CompositeClaimConditionTest {

	final JsonMapper mapper = JsonMapper.shared();

	@Test
	@DisplayName("should require every condition to be satisfied by an array claim with ALL")
	void shouldRequireEveryValueOfArrayClaim() {
		final var condition = new CompositeClaimCondition(ALL, "groups", List.of(
				new ValueClaimCondition("groups", "backend"),
				new ValueClaimCondition("groups", "platform")
		));

		assertThat(condition.matches(List.of("platform", "qa", "backend"))).isTrue();
		assertThat(condition.matches(List.of("backend", "qa"))).isFalse();
		assertThat(condition.matches(List.of())).isFalse();
	}

	@Test
	@DisplayName("should not satisfy two different values with ALL when the claim is a scalar")
	void shouldNotSatisfyTwoValuesOfScalarClaim() {
		final var condition = new CompositeClaimCondition(ALL, "groups", List.of(
				new ValueClaimCondition("groups", "backend"),
				new ValueClaimCondition("groups", "platform")
		));

		assertThat(condition.matches(List.of("backend"))).isFalse();
	}

	@Test
	@DisplayName("should satisfy a value or a pattern with ANY")
	void shouldSatisfyAnyCondition() {
		final var condition = new CompositeClaimCondition(ANY, "namespace_path", List.of(
				new ValueClaimCondition("namespace_path", "acme"),
				new PatternClaimCondition("namespace_path", "platform/.*")
		));

		assertThat(condition.matches(List.of("acme"))).isTrue();
		assertThat(condition.matches(List.of("platform/api"))).isTrue();
		assertThat(condition.matches(List.of("other"))).isFalse();
		assertThat(condition.matches(List.of("other", "platform/web"))).isTrue();
	}

	@Test
	@DisplayName("should expose the claim and a copy of the conditions")
	void shouldExposeClaimAndConditions() {
		final var conditions = new ArrayList<ClaimCondition>(
				List.of(new ValueClaimCondition("groups", "backend"))
		);
		final var condition = new CompositeClaimCondition(ALL, "groups", conditions);

		conditions.add(new ValueClaimCondition("groups", "platform"));

		assertThat(condition.claim()).isEqualTo("groups");
		assertThat(condition.conditions()).containsExactly(new ValueClaimCondition("groups", "backend"));
	}

	@Test
	@DisplayName("should reject blank and reserved claims, a missing operator and no conditions")
	void shouldRejectInvalidComposite() {
		final var value = new ValueClaimCondition("groups", "backend");

		assertThatIllegalArgumentException()
				.isThrownBy(() -> new CompositeClaimCondition(ALL, " ", List.of(value)));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new CompositeClaimCondition(ALL, "iat", List.of(new ValueClaimCondition("sub", "a"))));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new CompositeClaimCondition(null, "groups", List.of(value)));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new CompositeClaimCondition(ALL, "groups", Collections.emptyList()))
				.withMessageContaining("must have a condition");
	}

	@Test
	@DisplayName("should reject more than the maximum number of conditions")
	void shouldRejectTooManyConditions() {
		final List<ClaimCondition> conditions = IntStream.rangeClosed(0, CompositeClaimCondition.MAX_CONDITIONS)
				.<ClaimCondition>mapToObj(index -> new ValueClaimCondition("groups", "group-" + index))
				.toList();

		assertThatIllegalArgumentException()
				.isThrownBy(() -> new CompositeClaimCondition(ANY, "groups", conditions))
				.withMessageContaining("more than 20");
		assertThat(new CompositeClaimCondition(ANY, "groups", conditions.subList(0, 20)).conditions()).hasSize(20);
	}

	@Test
	@DisplayName("should reject conditions on another claim and nested composites")
	void shouldRejectUnsupportedConditions() {
		final var other = new ValueClaimCondition("sub", "backend");
		final var nested = new CompositeClaimCondition(ANY, "groups", List.of(new ValueClaimCondition("groups", "a")));

		assertThatIllegalArgumentException()
				.isThrownBy(() -> new CompositeClaimCondition(ALL, "groups", List.of(other)))
				.withMessageContaining("can't combine a condition on 'sub'");
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new CompositeClaimCondition(ALL, "groups", List.of(nested)))
				.withMessageContaining("only combine value and pattern");
	}

	@Test
	@DisplayName("should serialize and deserialize as a claim condition")
	void shouldSerializeAndDeserialize() {
		final var condition = new CompositeClaimCondition(ANY, "groups", List.of(
				new ValueClaimCondition("groups", "backend"),
				new PatternClaimCondition("groups", "platform-.*")
		));

		final var json = mapper.writeValueAsString(condition);

		assertThat(json)
				.contains("\"type\":\"composite\"")
				.contains("\"operator\":\"any\"")
				.contains("\"claim\":\"groups\"")
				.contains("\"type\":\"value\"")
				.contains("\"type\":\"pattern\"");

		assertThat(mapper.readValue(json, ClaimCondition.class))
				.isInstanceOf(CompositeClaimCondition.class)
				.isEqualTo(condition);
	}

}

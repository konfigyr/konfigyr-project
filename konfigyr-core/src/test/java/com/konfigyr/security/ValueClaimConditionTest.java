package com.konfigyr.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ValueClaimConditionTest {

	final JsonMapper mapper = JsonMapper.shared();

	@Test
	@DisplayName("should match an equal claim value")
	void shouldMatchEqualValue() {
		final var condition = new ValueClaimCondition("tid", "72f988bf-86f1");

		assertThat(condition.claim()).isEqualTo("tid");
		assertThat(condition.matches(List.of("72f988bf-86f1"))).isTrue();
	}

	@Test
	@DisplayName("should not match a different or partially equal claim value")
	void shouldNotMatchDifferentValue() {
		final var condition = new ValueClaimCondition("tid", "72f988bf");

		assertThat(condition.matches(List.of("72f988bf-86f1"))).isFalse();
		assertThat(condition.matches(List.of("86f1"))).isFalse();
		assertThat(condition.matches(List.of(""))).isFalse();
	}

	@Test
	@DisplayName("should compare claim values case-sensitively")
	void shouldBeCaseSensitive() {
		final var condition = new ValueClaimCondition("tid", "abc");

		assertThat(condition.matches(List.of("ABC"))).isFalse();
	}

	@Test
	@DisplayName("should match when any of the claim values is equal")
	void shouldMatchAnyOfTheValues() {
		final var condition = new ValueClaimCondition("groups", "payments");

		assertThat(condition.matches(List.of("developers", "payments"))).isTrue();
		assertThat(condition.matches(List.of("developers", "payments-admins"))).isFalse();
		assertThat(condition.matches(List.of())).isFalse();
	}

	@Test
	@DisplayName("should reject blank claim paths, reserved claims and blank values")
	void shouldRejectInvalidConditions() {
		assertThatIllegalArgumentException().isThrownBy(() -> new ValueClaimCondition(" ", "value"));
		assertThatIllegalArgumentException().isThrownBy(() -> new ValueClaimCondition("exp", "value"));
		assertThatIllegalArgumentException().isThrownBy(() -> new ValueClaimCondition("tid", " "));
	}

	@Test
	@DisplayName("should serialize and deserialize as a claim condition")
	void shouldSerializeAndDeserialize() {
		final var condition = new ValueClaimCondition("tid", "72f988bf");

		final var json = mapper.writeValueAsString(condition);

		assertThat(json)
				.contains("\"type\":\"value\"")
				.contains("\"claim\":\"tid\"")
				.contains("\"value\":\"72f988bf\"");

		assertThat(mapper.readValue(json, ClaimCondition.class))
				.isInstanceOf(ValueClaimCondition.class)
				.isEqualTo(condition);
	}

}

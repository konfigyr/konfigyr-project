package com.konfigyr.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ValueClaimConditionTest {

	final JsonMapper mapper = JsonMapper.shared();

	@Test
	@DisplayName("should match an equal claim value")
	void shouldMatchEqualValue() {
		final var condition = new ValueClaimCondition("tid", "72f988bf-86f1");

		assertThat(condition.claim()).isEqualTo("tid");
		assertThat(condition.matches("72f988bf-86f1")).isTrue();
	}

	@Test
	@DisplayName("should not match a different or partially equal claim value")
	void shouldNotMatchDifferentValue() {
		final var condition = new ValueClaimCondition("tid", "72f988bf");

		assertThat(condition.matches("72f988bf-86f1")).isFalse();
		assertThat(condition.matches("86f1")).isFalse();
		assertThat(condition.matches("")).isFalse();
	}

	@Test
	@DisplayName("should compare claim values case-sensitively")
	void shouldBeCaseSensitive() {
		final var condition = new ValueClaimCondition("tid", "abc");

		assertThat(condition.matches("ABC")).isFalse();
	}

	@Test
	@DisplayName("should match numbers and booleans by their text")
	void shouldMatchScalarValuesByText() {
		assertThat(new ValueClaimCondition("count", "5").matches(5)).isTrue();
		assertThat(new ValueClaimCondition("verified", "true").matches(true)).isTrue();
	}

	@Test
	@DisplayName("should match URIs and URLs by their text")
	void shouldMatchUriValuesByText() throws Exception {
		final var condition = new ValueClaimCondition("issuer_url", "https://issuer.example.com/");

		assertThat(condition.matches(URI.create("https://issuer.example.com/"))).isTrue();
		assertThat(condition.matches(URI.create("https://issuer.example.com/").toURL())).isTrue();
		assertThat(condition.matches(URI.create("https://other.example.com/"))).isFalse();
	}

	@Test
	@DisplayName("should not match values that are not scalars")
	void shouldNotMatchNonScalarValues() {
		final var condition = new ValueClaimCondition("groups", "a");

		assertThat(condition.matches(List.of("a"))).isFalse();
		assertThat(condition.matches(Map.of("a", "a"))).isFalse();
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

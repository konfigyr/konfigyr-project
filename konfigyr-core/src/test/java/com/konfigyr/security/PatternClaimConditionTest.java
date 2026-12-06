package com.konfigyr.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.exc.InvalidTypeIdException;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PatternClaimConditionTest {

	final JsonMapper mapper = JsonMapper.shared();

	@Test
	@DisplayName("should match a value that matches the whole pattern")
	void shouldMatchWholeValue() {
		final var condition = new PatternClaimCondition("sub", "repo:acme/.*:ref:refs/heads/main");

		assertThat(condition.claim()).isEqualTo("sub");
		assertThat(condition.matches(List.of("repo:acme/api:ref:refs/heads/main"))).isTrue();
	}

	@Test
	@DisplayName("should not match a value that matches only part of the pattern")
	void shouldNotMatchPartially() {
		final var condition = new PatternClaimCondition("sub", "repo:acme/api");

		assertThat(condition.matches(List.of("repo:acme/api:ref:refs/heads/main"))).isFalse();
		assertThat(condition.matches(List.of("prefix-repo:acme/api"))).isFalse();
	}

	@Test
	@DisplayName("should match case-sensitively unless the pattern turns it off")
	void shouldBeCaseSensitive() {
		assertThat(new PatternClaimCondition("sub", "acme").matches(List.of("ACME"))).isFalse();
		assertThat(new PatternClaimCondition("sub", "(?i)acme").matches(List.of("ACME"))).isTrue();
	}

	@Test
	@DisplayName("should match when any of the claim values matches the pattern")
	void shouldMatchAnyOfTheValues() {
		final var condition = new PatternClaimCondition("groups", "payments-.*");

		assertThat(condition.matches(List.of("developers", "payments-admins"))).isTrue();
		assertThat(condition.matches(List.of("developers", "finance"))).isFalse();
		assertThat(condition.matches(List.of())).isFalse();
	}

	@Test
	@DisplayName("should reject blank claim paths, reserved claims and blank or invalid patterns")
	void shouldRejectInvalidConditions() {
		assertThatIllegalArgumentException().isThrownBy(() -> new PatternClaimCondition(" ", ".*"));
		assertThatIllegalArgumentException().isThrownBy(() -> new PatternClaimCondition("iat", ".*"));
		assertThatIllegalArgumentException().isThrownBy(() -> new PatternClaimCondition("sub", " "));
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new PatternClaimCondition("sub", "[unclosed"))
				.withMessageContaining("invalid pattern");
	}

	@Test
	@DisplayName("should serialize and deserialize as a claim condition")
	void shouldSerializeAndDeserialize() {
		final var condition = new PatternClaimCondition("sub", "repo:acme/.*");

		final var json = mapper.writeValueAsString(condition);

		assertThat(json)
				.contains("\"type\":\"pattern\"")
				.contains("\"claim\":\"sub\"")
				.contains("\"pattern\":\"repo:acme/.*\"");

		assertThat(mapper.readValue(json, ClaimCondition.class))
				.isInstanceOf(PatternClaimCondition.class)
				.isEqualTo(condition);
	}

	@Test
	@DisplayName("should be equal to a condition with the same claim and pattern")
	void shouldBeComparedByValue() {
		final var condition = new PatternClaimCondition("sub", "repo:acme/.*");

		assertThat(condition)
				.isEqualTo(new PatternClaimCondition("sub", "repo:acme/.*"))
				.hasSameHashCodeAs(new PatternClaimCondition("sub", "repo:acme/.*"))
				.isNotEqualTo(new PatternClaimCondition("sub", "repo:other/.*"))
				.isNotEqualTo(new PatternClaimCondition("oid", "repo:acme/.*"))
				.hasToString("PatternClaimCondition[claim=sub, pattern=repo:acme/.*]");
		assertThat(condition.pattern()).isEqualTo("repo:acme/.*");
	}

	@Test
	@DisplayName("should not deserialize claim conditions of an unregistered type")
	void shouldRejectUnknownType() {
		assertThatThrownBy(() -> mapper.readValue("{\"type\":\"any\",\"claim\":\"sub\"}", ClaimCondition.class))
				.isInstanceOf(InvalidTypeIdException.class);
	}

}

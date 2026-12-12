package com.konfigyr.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ClaimConditionValidatorTest {

	@Test
	@DisplayName("should satisfy a condition on a top-level claim")
	void shouldMatchTopLevelClaim() {
		final var claims = claims(Map.of("tid", "72f988bf", "oid", "a1b2"));

		assertThat(matches(claims, new ValueClaimCondition("tid", "72f988bf"))).isTrue();
		assertThat(matches(claims, new PatternClaimCondition("oid", "a1.*"))).isTrue();
	}

	@Test
	@DisplayName("should not satisfy a condition when the value does not match")
	void shouldNotMatchDifferentValue() {
		final var claims = claims(Map.of("tid", "72f988bf"));

		assertThat(matches(claims, new ValueClaimCondition("tid", "other"))).isFalse();
		assertThat(matches(claims, new PatternClaimCondition("tid", "72f9"))).isFalse();
	}

	@Test
	@DisplayName("should not satisfy a condition on a claim that the token does not carry")
	void shouldNotMatchMissingClaim() {
		final var claims = claims(Map.of("tid", "72f988bf"));

		assertThat(matches(claims, new ValueClaimCondition("oid", "a1b2"))).isFalse();
		assertThat(matches(claims, new PatternClaimCondition("oid", ".*"))).isFalse();
	}

	@Test
	@DisplayName("should not satisfy a condition on a claim with a null value")
	void shouldNotMatchNullClaim() {
		final Map<String, Object> values = new HashMap<>();
		values.put("oid", null);

		assertThat(matches(claims(values), new PatternClaimCondition("oid", ".*"))).isFalse();
	}

	@Test
	@DisplayName("should resolve a nested claim path")
	void shouldResolveNestedClaim() {
		final var claims = claims(Map.of("azure", Map.of("identity", Map.of("tenant", "72f988bf"))));

		assertThat(matches(claims, new ValueClaimCondition("azure.identity.tenant", "72f988bf"))).isTrue();
		assertThat(matches(claims, new ValueClaimCondition("azure.identity.tenant", "other"))).isFalse();
		assertThat(matches(claims, new ValueClaimCondition("azure.identity.missing", "x"))).isFalse();
		assertThat(matches(claims, new ValueClaimCondition("azure.identity.tenant.deeper", "x"))).isFalse();
	}

	@Test
	@DisplayName("should resolve a top-level claim name that contains dots")
	void shouldResolveClaimNameWithDots() {
		final var claims = claims(Map.of("https://example.com/team", "payments"));

		assertThat(matches(claims, new ValueClaimCondition("https://example.com/team", "payments"))).isTrue();
	}

	@Test
	@DisplayName("should resolve a nested path that goes through a claim name with dots")
	void shouldResolveNestedPathThroughClaimNameWithDots() {
		final var claims = claims(Map.of(
				"https://sts.amazonaws.com/", Map.of("principal_tags", Map.of("team", "payments"))
		));

		assertThat(matches(claims,
				new ValueClaimCondition("https://sts.amazonaws.com/.principal_tags.team", "payments"))).isTrue();
	}

	@Test
	@DisplayName("should satisfy a condition on an array claim when any element matches")
	void shouldMatchAnyArrayElement() {
		final var claims = claims(Map.of("groups", List.of("developers", "payments-admins")));

		assertThat(matches(claims, new ValueClaimCondition("groups", "payments-admins"))).isTrue();
		assertThat(matches(claims, new PatternClaimCondition("groups", "payments-.*"))).isTrue();
		assertThat(matches(claims, new ValueClaimCondition("groups", "finance"))).isFalse();
		assertThat(matches(claims, new ValueClaimCondition("groups", "payments"))).isFalse();
	}

	@Test
	@DisplayName("should let a composite condition decide on the whole array claim")
	void shouldMatchCompositeOnWholeClaim() {
		final var all = new CompositeClaimCondition(CompositeClaimCondition.Operator.ALL, "groups", List.of(
				new ValueClaimCondition("groups", "developers"),
				new ValueClaimCondition("groups", "payments-admins")
		));
		final var any = new CompositeClaimCondition(CompositeClaimCondition.Operator.ANY, "groups", List.of(
				new ValueClaimCondition("groups", "finance"),
				new PatternClaimCondition("groups", "payments-.*")
		));

		assertThat(matches(claims(Map.of("groups", List.of("developers", "payments-admins"))), all)).isTrue();
		assertThat(matches(claims(Map.of("groups", List.of("developers"))), all)).isFalse();
		assertThat(matches(claims(Map.of("groups", List.of("developers", "payments-admins"))), any)).isTrue();
		assertThat(matches(claims(Map.of("groups", List.of("developers"))), any)).isFalse();
		assertThat(matches(claims(Map.of("other", "value")), any)).isFalse();
	}

	@Test
	@DisplayName("should compare numbers, booleans, URIs and URLs by their text")
	void shouldMatchScalarValuesByText() throws Exception {
		final var uri = URI.create("https://issuer.example.com/");
		final var claims = claims(Map.of("count", 5, "verified", true, "issuer", uri, "issuer_url", uri.toURL()));

		assertThat(matches(claims, new ValueClaimCondition("count", "5"))).isTrue();
		assertThat(matches(claims, new ValueClaimCondition("verified", "true"))).isTrue();
		assertThat(matches(claims, new ValueClaimCondition("issuer", "https://issuer.example.com/"))).isTrue();
		assertThat(matches(claims, new PatternClaimCondition("issuer_url", "https://issuer\\.example\\.com/"))).isTrue();
	}

	@Test
	@DisplayName("should ignore array elements that are not scalars")
	void shouldIgnoreNonScalarArrayElements() {
		final var claims = claims(Map.of("groups", List.of(Map.of("name", "a"), List.of("a"), "b")));

		assertThat(matches(claims, new ValueClaimCondition("groups", "b"))).isTrue();
		assertThat(matches(claims, new ValueClaimCondition("groups", "a"))).isFalse();
		assertThat(matches(claims(Map.of("groups", List.of(Map.of("name", "a")))),
				new PatternClaimCondition("groups", ".*"))).isFalse();
	}

	@Test
	@DisplayName("should not satisfy a condition on an empty array claim")
	void shouldNotMatchEmptyArray() {
		assertThat(matches(claims(Map.of("groups", List.of())),
				new PatternClaimCondition("groups", ".*"))).isFalse();
	}

	@Test
	@DisplayName("should not satisfy a condition on a claim that is an object")
	void shouldNotMatchObjectClaim() {
		final var claims = claims(Map.of("identity", Map.of("tenant", "72f988bf")));

		assertThat(matches(claims, new PatternClaimCondition("identity", ".*"))).isFalse();
	}

	@Test
	@DisplayName("should require all the conditions to be satisfied")
	void shouldRequireAllConditions() {
		final var claims = claims(Map.of("tid", "72f988bf", "oid", "a1b2"));

		assertThat(matches(claims, List.of(
				new ValueClaimCondition("tid", "72f988bf"),
				new ValueClaimCondition("oid", "a1b2")
		))).isTrue();

		assertThat(matches(claims, List.of(
				new ValueClaimCondition("tid", "72f988bf"),
				new ValueClaimCondition("oid", "other")
		))).isFalse();
	}

	@Test
	@DisplayName("should be satisfied when there are no conditions")
	void shouldMatchWithoutConditions() {
		assertThat(matches(claims(Map.of("sub", "subject")), List.of())).isTrue();
	}

	@Test
	@DisplayName("should fail with an invalid_request error that names the claim but not the expected value")
	void shouldDescribeFailedCondition() {
		final var result = new ClaimConditionValidator<OidcIdToken>(List.of(
				new ValueClaimCondition("tid", "72f988bf"),
				new ValueClaimCondition("oid", "secret-object-id")
		)).validate(claims(Map.of("tid", "72f988bf", "oid", "other")));

		assertThat(result.hasErrors()).isTrue();
		assertThat(result.getErrors()).singleElement().satisfies(error -> {
			assertThat(error.getErrorCode()).isEqualTo(OAuth2ErrorCodes.INVALID_REQUEST);
			assertThat(error.getDescription())
					.contains("'oid'")
					.doesNotContain("secret-object-id")
					.doesNotContain("other");
		});
	}

	@Test
	@DisplayName("should succeed without errors when all the conditions are satisfied")
	void shouldSucceedWithoutErrors() {
		final var result = new ClaimConditionValidator<OidcIdToken>(List.of(new ValueClaimCondition("tid", "72f988bf")))
				.validate(claims(Map.of("tid", "72f988bf")));

		assertThat(result.hasErrors()).isFalse();
		assertThat(result.getErrors()).isEmpty();
	}

	@Test
	@DisplayName("should reject null conditions")
	void shouldRejectNullConditions() {
		assertThatIllegalArgumentException().isThrownBy(() -> new ClaimConditionValidator<OidcIdToken>(null));
	}

	@Test
	@DisplayName("should not be affected by changes of the conditions after it was created")
	void shouldCopyConditions() {
		final var conditions = new ArrayList<ClaimCondition>();
		final var validator = new ClaimConditionValidator<OidcIdToken>(conditions);

		conditions.add(new ValueClaimCondition("tid", "72f988bf"));

		assertThat(validator.validate(claims(Map.of("sub", "subject"))).hasErrors()).isFalse();
	}

	private static boolean matches(OidcIdToken token, ClaimCondition condition) {
		return matches(token, List.of(condition));
	}

	private static boolean matches(OidcIdToken token, List<ClaimCondition> conditions) {
		return !new ClaimConditionValidator<OidcIdToken>(conditions).validate(token).hasErrors();
	}

	private static OidcIdToken claims(Map<String, Object> claims) {
		return new OidcIdToken("token", Instant.now(), Instant.now().plusSeconds(60), claims);
	}

}

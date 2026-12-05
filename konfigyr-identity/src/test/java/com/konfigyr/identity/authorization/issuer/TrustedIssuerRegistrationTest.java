package com.konfigyr.identity.authorization.issuer;

import com.konfigyr.security.PatternClaimCondition;
import com.konfigyr.security.ValueClaimCondition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class TrustedIssuerRegistrationTest {

	@Test
	@DisplayName("should create a registration without conditions by default")
	void shouldHaveNoConditionsByDefault() {
		assertThat(builder().build().conditions()).isEmpty();
	}

	@Test
	@DisplayName("should collect the conditions that are added to the builder")
	void shouldCollectConditions() {
		final var value = new ValueClaimCondition("tid", "72f988bf");
		final var pattern = new PatternClaimCondition("oid", "a1b2.*");

		final var registration = builder()
				.condition(value)
				.conditions(List.of(pattern))
				.conditions(null)
				.build();

		assertThat(registration.conditions()).containsExactly(value, pattern);
	}

	@Test
	@DisplayName("should keep the conditions when a registration is copied")
	void shouldKeepConditionsWhenCopied() {
		final var condition = new ValueClaimCondition("tid", "72f988bf");
		final var original = builder().condition(condition).build();

		assertThat(TrustedIssuerRegistration.from(original).build().conditions())
				.containsExactly(condition);
	}

	@Test
	@DisplayName("should reject a null condition")
	void shouldRejectNullCondition() {
		assertThatIllegalArgumentException().isThrownBy(() -> builder().condition(null));
	}

	@Test
	@DisplayName("should have no maximum token age by default and keep it when copied")
	void shouldKeepMaxTokenAgeWhenCopied() {
		assertThat(builder().build().maxTokenAge()).isNull();

		final var original = builder().maxTokenAge(Duration.ofHours(24)).build();

		assertThat(TrustedIssuerRegistration.from(original).build().maxTokenAge())
				.isEqualTo(Duration.ofHours(24));
	}

	@Test
	@DisplayName("should reject a non-positive maximum token age")
	void shouldRejectNonPositiveMaxTokenAge() {
		assertThatIllegalArgumentException().isThrownBy(() -> builder().maxTokenAge(Duration.ZERO).build());
		assertThatIllegalArgumentException().isThrownBy(() -> builder().maxTokenAge(Duration.ofSeconds(-1)).build());
	}

	private static TrustedIssuerRegistration.Builder builder() {
		return TrustedIssuerRegistration.withId("test")
				.name("Test")
				.issuerUri("https://issuer.example.com")
				.allowedAudience("konfigyr-api");
	}

}

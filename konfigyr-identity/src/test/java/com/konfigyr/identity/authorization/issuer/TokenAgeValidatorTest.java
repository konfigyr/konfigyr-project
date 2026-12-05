package com.konfigyr.identity.authorization.issuer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class TokenAgeValidatorTest {

	static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
	static final Duration MAX_AGE = Duration.ofHours(1);

	final TokenAgeValidator validator = new TokenAgeValidator(MAX_AGE, Clock.fixed(NOW, ZoneOffset.UTC));

	@Test
	@DisplayName("should accept a token issued within the maximum age")
	void acceptsTokenWithinMaxAge() {
		assertThat(validator.validate(token(NOW.minus(Duration.ofMinutes(30)))).hasErrors()).isFalse();
	}

	@Test
	@DisplayName("should accept a token that is exactly as old as the maximum age")
	void acceptsTokenAtMaxAge() {
		assertThat(validator.validate(token(NOW.minus(MAX_AGE))).hasErrors()).isFalse();
	}

	@Test
	@DisplayName("should reject a token that is older than the maximum age")
	void rejectsTokenOlderThanMaxAge() {
		assertRejected(token(NOW.minus(MAX_AGE).minusSeconds(1)), "Subject token is too old");
	}

	@Test
	@DisplayName("should reject a token without the iat claim")
	void rejectsTokenWithoutIssuedAt() {
		assertRejected(token(null), "Subject token does not have an 'iat' claim");
	}

	@Test
	@DisplayName("should accept a token issued up to 60 seconds in the future")
	void acceptsTokenWithinClockSkew() {
		assertThat(validator.validate(token(NOW.plusSeconds(60))).hasErrors()).isFalse();
	}

	@Test
	@DisplayName("should reject a token issued more than 60 seconds in the future")
	void rejectsTokenBeyondClockSkew() {
		assertRejected(token(NOW.plusSeconds(61)), "Subject token 'iat' claim is in the future");
	}

	@Test
	@DisplayName("should not leak the maximum age or the token timestamps in the error")
	void doesNotLeakConfiguration() {
		final Instant issuedAt = NOW.minus(Duration.ofHours(5));
		final OAuth2TokenValidatorResult result = validator.validate(token(issuedAt));

		assertThat(result.getErrors())
				.extracting(OAuth2Error::getDescription)
				.singleElement()
				.asString()
				.doesNotContain(MAX_AGE.toString(), issuedAt.toString());
	}

	@Test
	@DisplayName("should require a positive maximum age")
	void rejectsNonPositiveMaxAge() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new TokenAgeValidator(Duration.ZERO, Clock.systemUTC()));
	}

	private static void assertRejected(Jwt token, String description) {
		assertThat(new TokenAgeValidator(MAX_AGE, Clock.fixed(NOW, ZoneOffset.UTC)).validate(token).getErrors())
				.singleElement()
				.returns(OAuth2ErrorCodes.INVALID_REQUEST, OAuth2Error::getErrorCode)
				.returns(description, OAuth2Error::getDescription);
	}

	private static Jwt token(Instant issuedAt) {
		final Jwt.Builder builder = Jwt.withTokenValue("token")
				.header("alg", "none")
				.subject("subject");

		if (issuedAt != null) {
			builder.issuedAt(issuedAt).expiresAt(issuedAt.plus(Duration.ofDays(2)));
		} else {
			builder.expiresAt(NOW.plus(Duration.ofDays(2)));
		}

		return builder.build();
	}

}

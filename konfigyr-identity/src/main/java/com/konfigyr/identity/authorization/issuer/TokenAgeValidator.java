package com.konfigyr.identity.authorization.issuer;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.util.Assert;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * {@link OAuth2TokenValidator} that limits the age of a JWT subject token, measured from its
 * {@code iat} claim.
 * <p>
 * The token is rejected when it has no {@code iat} claim, when it was issued further in the future
 * than {@link #CLOCK_SKEW} or when it is older than the maximum age. A failure is reported as an
 * {@code invalid_request} error that never includes the maximum age or the timestamps of the token.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Slf4j
@NullMarked
final class TokenAgeValidator implements OAuth2TokenValidator<Jwt> {

	/**
	 * The tolerated difference between the clock of the issuer and the clock of this server when the
	 * {@code iat} claim lies in the future.
	 */
	static final Duration CLOCK_SKEW = Duration.ofSeconds(60);

	private final Duration maxAge;
	private final Clock clock;

	TokenAgeValidator(Duration maxAge, Clock clock) {
		Assert.isTrue(maxAge.isPositive(), "Maximum token age must be positive");
		this.maxAge = maxAge;
		this.clock = clock;
	}

	@Override
	public OAuth2TokenValidatorResult validate(Jwt token) {
		final Instant issuedAt = token.getIssuedAt();

		if (issuedAt == null) {
			return failure("Subject token does not have an 'iat' claim");
		}

		final Instant now = clock.instant();

		if (issuedAt.isAfter(now.plus(CLOCK_SKEW))) {
			return failure("Subject token 'iat' claim is in the future");
		}

		if (issuedAt.plus(maxAge).isBefore(now)) {
			return failure("Subject token is too old");
		}

		return OAuth2TokenValidatorResult.success();
	}

	private static OAuth2TokenValidatorResult failure(String description) {
		log.debug("Subject token rejected by the maximum token age: {}", description);

		return OAuth2TokenValidatorResult.failure(new OAuth2Error(
				OAuth2ErrorCodes.INVALID_REQUEST,
				description,
				NimbusTrustedIssuerRegistry.OAUTH2_ERROR_URI
		));
	}

}

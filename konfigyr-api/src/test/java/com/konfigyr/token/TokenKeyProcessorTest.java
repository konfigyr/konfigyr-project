package com.konfigyr.token;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.gen.OctetSequenceKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.security.oauth2.jwt.JwtException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

class TokenKeyProcessorTest {

	final TokenKeyProcessor processor = new TokenKeyProcessor(keys());

	@Test
	@DisplayName("should sign a token key and verify it to the token identifier")
	void shouldSignAndVerify() {
		final String key = sign("identifier", "type", Instant.now().plus(5, ChronoUnit.MINUTES));

		assertThat(processor.verify("type", key)).isEqualTo("identifier");
	}

	@Test
	@DisplayName("should reject a token key signed by a different key")
	void shouldRejectForeignSignature() {
		final String key = new TokenKeyProcessor(keys()).sign(claims -> claims
				.id("identifier")
				.subject("type")
				.expiresAt(Instant.now().plus(5, ChronoUnit.MINUTES))
		);

		assertThatExceptionOfType(UnknownTokenException.class).isThrownBy(() -> processor.verify("type", key));
	}

	@Test
	@DisplayName("should reject an expired token key")
	void shouldRejectExpiredToken() {
		final String key = sign("identifier", "type", Instant.now().minus(5, ChronoUnit.MINUTES));

		assertThatExceptionOfType(UnknownTokenException.class).isThrownBy(() -> processor.verify("type", key));
	}

	@Test
	@DisplayName("should reject a token key without an identifier or a type subject")
	void shouldRejectMissingClaims() {
		final Instant expiry = Instant.now().plus(5, ChronoUnit.MINUTES);

		assertThatExceptionOfType(UnknownTokenException.class)
				.isThrownBy(() -> processor.verify("type", sign("identifier", " ", expiry)));

		assertThatExceptionOfType(UnknownTokenException.class)
				.isThrownBy(() -> processor.verify("type", sign(" ", "type", expiry)));
	}

	@Test
	@DisplayName("should reject a token key that was issued for a different type")
	void shouldRejectDifferentType() {
		final String key = sign("identifier", "type", Instant.now().plus(5, ChronoUnit.MINUTES));

		assertThatExceptionOfType(UnknownTokenException.class).isThrownBy(() -> processor.verify("other", key));
		assertThatIllegalArgumentException().isThrownBy(() -> processor.verify(" ", key));
	}

	@Test
	@DisplayName("should fail to sign a token key when the claims can not be created")
	void shouldFailToCreateClaims() {
		assertThatExceptionOfType(TokenStoreException.class)
				.isThrownBy(() -> processor.sign(claims -> claims.claims(Map::clear)))
				.isNotInstanceOf(UnknownTokenException.class)
				.withCauseInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("should fail to sign a token key when the signing keys are not available")
	void shouldFailToSignWithoutKeys() {
		final var broken = new TokenKeyProcessor(failingKeys());

		assertThatExceptionOfType(TokenStoreException.class)
				.isThrownBy(() -> broken.sign(claims -> claims.id("identifier").subject("type")
						.expiresAt(Instant.now().plus(5, ChronoUnit.MINUTES))))
				.isNotInstanceOf(UnknownTokenException.class)
				.withCauseInstanceOf(JwtException.class);
	}

	@Test
	@DisplayName("should not report a token as unknown when the signing keys are not available")
	void shouldFailToVerifyWithoutKeys() {
		final String key = sign("identifier", "type", Instant.now().plus(5, ChronoUnit.MINUTES));
		final var broken = new TokenKeyProcessor(failingKeys());

		assertThatExceptionOfType(TokenStoreException.class)
				.isThrownBy(() -> broken.verify("type", key))
				.isNotInstanceOf(UnknownTokenException.class);
	}

	@Test
	@DisplayName("should reject malformed and blank token keys")
	void shouldRejectMalformedKeys() {
		assertThatExceptionOfType(UnknownTokenException.class).isThrownBy(() -> processor.verify("type", "not-a-jwt"));
		assertThatIllegalArgumentException().isThrownBy(() -> processor.verify("type", " "));
	}

	private String sign(String id, String type, Instant expiresAt) {
		return processor.sign(claims -> claims.id(id).subject(type).expiresAt(expiresAt));
	}

	private static JWKSource<SecurityContext> failingKeys() {
		return (selector, context) -> {
			throw new KeySourceException("Keyset is not available");
		};
	}

	private static JWKSource<SecurityContext> keys() {
		try {
			return new ImmutableJWKSet<>(new JWKSet(
					new OctetSequenceKeyGenerator(256)
							.algorithm(JWSAlgorithm.HS256)
							.keyUse(KeyUse.SIGNATURE)
							.generate()
			));
		} catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

}

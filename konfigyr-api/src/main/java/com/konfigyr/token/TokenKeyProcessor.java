package com.konfigyr.token;

import com.konfigyr.crypto.KeysetDefinition;
import com.konfigyr.crypto.KeysetPurpose;
import com.konfigyr.crypto.jose.JoseAlgorithm;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import org.jspecify.annotations.NullMarked;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.function.UnaryOperator;

/**
 * Signs and verifies the token keys that are returned by the {@link TokenStore}.
 * <p>
 * Token keys are compact JWTs signed with {@code HS256}. The {@code jti} claim holds the token identifier
 * and the {@code sub} claim holds the token type.
 * <p>
 * Signing and verification use the keys of the given {@link JWKSource}, so key rotation is handled by
 * the keyset that backs it.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
final class TokenKeyProcessor {

	/**
	 * Definition of the keyset that holds the signing keys.
	 */
	static final KeysetDefinition KEYSET_DEFINITION = KeysetDefinition.builder()
			.name("token-store-signing-key")
			.algorithm(JoseAlgorithm.HS256)
			.purpose(KeysetPurpose.SIGNING)
			.rotationInterval(Duration.ofDays(90))
			.destructionGracePeriod(Duration.ofDays(7))
			.build();

	private final JwtEncoder encoder;
	private final JwtDecoder decoder;

	/**
	 * Creates a new {@link TokenKeyProcessor} that signs and verifies keys using the given JWK source.
	 *
	 * @param keys the source of the signing keys, can't be {@literal null}
	 */
	TokenKeyProcessor(JWKSource<SecurityContext> keys) {
		this.encoder = new NimbusJwtEncoder(keys);
		this.decoder = createDecoder(keys);
	}

	/**
	 * Signs a token key with the claims that are defined by the given customizer.
	 *
	 * @param customizer customizer of the JWT claims, can't be {@literal null}
	 * @return the signed token key, never {@literal null}
	 * @throws TokenStoreException if the claims could not be created or the token key could not be signed
	 */
	String sign(UnaryOperator<JwtClaimsSet.Builder> customizer) {
		final JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		final JwtClaimsSet claims;

		try {
			claims = customizer.apply(JwtClaimsSet.builder()).build();
		} catch (Exception ex) {
			throw new TokenStoreException("Failed to create the claims of the token key", ex);
		}

		try {
			return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
		} catch (JwtException ex) {
			throw new TokenStoreException("Failed to sign the token key", ex);
		}
	}

	/**
	 * Verifies the token key without accessing the database.
	 * <p>
	 * The signature, the expiration, the presence of the identifier and the token type are verified.
	 *
	 * @param type the expected token type, can't be blank
	 * @param key the token key, can't be blank
	 * @return the token identifier, never {@literal null}
	 * @throws UnknownTokenException if the key is malformed, has an invalid signature, is expired
	 * or was issued for a different type
	 * @throws TokenStoreException if the key could not be verified due to a failure of the signing keys
	 */
	String verify(String type, String key) {
		Assert.hasText(type, "Token type must not be blank");
		Assert.hasText(key, "Token key must not be blank");

		final Jwt jwt;

		try {
			jwt = decoder.decode(key);
		} catch (BadJwtException ex) {
			throw new UnknownTokenException("Token signature is invalid or the token has expired", ex);
		} catch (JwtException ex) {
			throw new TokenStoreException("Failed to verify the token key", ex);
		}

		if (!type.equals(jwt.getSubject())) {
			throw new UnknownTokenException("Token was not issued for the expected type");
		}

		// the `jti` claim should be present and validated by the JwtClaimValidator when decoding the token
		Assert.state(StringUtils.hasText(jwt.getId()), () -> "Token identifier can not be blank");
		return jwt.getId();
	}

	private static JwtDecoder createDecoder(JWKSource<SecurityContext> keys) {
		final DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
		processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.HS256, keys));

		final NimbusJwtDecoder decoder = new NimbusJwtDecoder(processor);
		decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
				new JwtClaimValidator<String>(JwtClaimNames.JTI, StringUtils::hasText),
				new JwtClaimValidator<String>(JwtClaimNames.SUB, StringUtils::hasText),
				new JwtTimestampValidator(Duration.ofSeconds(60))
		));

		return decoder;
	}
}

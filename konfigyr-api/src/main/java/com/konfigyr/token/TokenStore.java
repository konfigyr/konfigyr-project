package com.konfigyr.token;

import org.jspecify.annotations.NullMarked;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * Store of short-lived, single-use tokens that carry an arbitrary payload.
 * <p>
 * Issuing a token returns an opaque, signed key. The key can later be inspected using {@link #peek(String, String)},
 * consumed exactly once using {@link #redeem(String, String)} or invalidated using {@link #revoke(String, String)}.
 * <p>
 * Callers must pass the token type that they expect. Keys that were issued for a different type are
 * rejected, so a token can only be used for the purpose it was issued for.
 * <p>
 * The payload type is not part of the method signatures. The returned value is cast to the type
 * that the caller expects, which would cause a {@link ClassCastException} if the types do not match.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
public interface TokenStore {

	/**
	 * Issues a new token for the given {@link TokenBlueprint}.
	 *
	 * @param blueprint the token blueprint, can't be {@literal null}
	 * @return the signed token key, never {@literal null}
	 */
	String issue(TokenBlueprint blueprint);

	/**
	 * Issues a new token using the {@link TokenBlueprint.Builder} that is customized by the given consumer.
	 *
	 * @param blueprint the token blueprint customizer, can't be {@literal null}
	 * @return the signed token key, never {@literal null}
	 */
	default String issue(Consumer<TokenBlueprint.Builder> blueprint) {
		final TokenBlueprint.Builder builder = TokenBlueprint.builder();
		blueprint.accept(builder);
		return issue(builder.build());
	}

	/**
	 * Returns the token payload without consuming the token.
	 *
	 * @param type the expected token type, can't be {@literal null}
	 * @param key the token key, can't be {@literal null}
	 * @param <T> the expected payload type
	 * @return the token payload or an empty optional if the key is invalid, issued for a different type, expired, redeemed or revoked
	 */
	<T> Optional<T> peek(String type, String key);

	/**
	 * Consumes the token and returns its payload. A token can only be redeemed once.
	 *
	 * @param type the expected token type, can't be {@literal null}
	 * @param key the token key, can't be {@literal null}
	 * @param <T> the expected payload type
	 * @return the token payload, never {@literal null}
	 * @throws UnknownTokenException if the key is invalid, issued for a different type, expired, redeemed or revoked
	 */
	<T> T redeem(String type, String key);

	/**
	 * Invalidates the token and returns its payload.
	 *
	 * @param type the expected token type, can't be {@literal null}
	 * @param key the token key, can't be {@literal null}
	 * @param <T> the expected payload type
	 * @return the token payload, never {@literal null}
	 * @throws UnknownTokenException if the key is invalid, issued for a different type, expired, redeemed or revoked
	 */
	<T> T revoke(String type, String key);

}

package com.konfigyr.token;

import com.konfigyr.data.converter.JsonbConverter;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import lombok.extern.slf4j.Slf4j;
import org.jooq.*;
import org.jooq.impl.DSL;
import org.jspecify.annotations.NullMarked;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.keygen.Base64StringKeyGenerator;
import org.springframework.security.crypto.keygen.StringKeyGenerator;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.function.Consumer;

import static com.konfigyr.data.tables.TokenStore.TOKEN_STORE;

/**
 * {@link TokenStore} implementation that persists tokens in the {@code token_store} table.
 * <p>
 * The key returned to the caller is a compact JWT signed with an HMAC. Its {@code jti} claim is the random
 * identifier stored in the {@code key} column. Because of that, a database leak does not reveal usable keys.
 * <p>
 * Keys are verified in the following order when they are peeked, redeemed or revoked:
 * <ol>
 *     <li>the JWT signature, expiration and the expected token type are verified without touching the
 *     database,</li>
 *     <li>the row is atomically claimed using a conditional {@code UPDATE ... RETURNING}, which
 *     guarantees that concurrent callers can not redeem the same token twice,</li>
 *     <li>the payload is deserialized only after the row was successfully claimed.</li>
 * </ol>
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Slf4j
@NullMarked
class PersistentTokenStore implements TokenStore {

	private final DSLContext context;
	private final TokenKeyProcessor processor;
	private final Converter<JSONB, Object> payloadConverter;
	private final StringKeyGenerator generator = new Base64StringKeyGenerator(Base64.getUrlEncoder().withoutPadding());

	PersistentTokenStore(DSLContext context, JsonMapper mapper, JWKSource<SecurityContext> keys) {
		this(context, mapper, new TokenKeyProcessor(keys));
	}

	PersistentTokenStore(DSLContext context, JsonMapper mapper, TokenKeyProcessor processor) {
		this.context = context;
		this.processor = processor;
		this.payloadConverter = JsonbConverter.create(mapper, mapper.constructType(Object.class));
	}

	@Override
	@Transactional(label = "token-store.issue")
	public String issue(TokenBlueprint blueprint) {
		final String id = generator.generateKey();
		final Instant issuedAt = Instant.now();
		final Instant expiresAt = issuedAt.plus(blueprint.expiry());

		final String token = processor.sign(claims -> claims
				.id(id)
				.subject(blueprint.type())
				.expiresAt(expiresAt)
		);

		context.insertInto(TOKEN_STORE)
				.set(TOKEN_STORE.KEY, id)
				.set(TOKEN_STORE.PAYLOAD, payloadConverter.to(blueprint.value()))
				.set(TOKEN_STORE.ISSUED_AT, OffsetDateTime.ofInstant(issuedAt, ZoneOffset.UTC))
				.set(TOKEN_STORE.EXPIRES_AT, OffsetDateTime.ofInstant(expiresAt, ZoneOffset.UTC))
				.execute();

		log.debug("Issued token of type '{}' that expires at {}", blueprint.type(), expiresAt);

		return token;
	}

	@Override
	@Transactional(label = "token-store.issue")
	public String issue(Consumer<TokenBlueprint.Builder> blueprint) {
		return TokenStore.super.issue(blueprint);
	}

	@Override
	@SuppressWarnings("unchecked")
	@Transactional(label = "token-store.peek", readOnly = true)
	public <T> Optional<T> peek(String type, String key) {
		final String id;

		try {
			id = processor.verify(type, key);
		} catch (UnknownTokenException ex) {
			log.debug("Rejected token key during peek: {}", ex.getMessage());
			return Optional.empty();
		}

		return context.select(TOKEN_STORE.PAYLOAD)
				.from(TOKEN_STORE)
				.where(TOKEN_STORE.KEY.eq(id), isActive())
				.fetchOptional(TOKEN_STORE.PAYLOAD)
				.map(payload -> (T) deserialize(payload));
	}

	@Override
	@Transactional(label = "token-store.redeem")
	public <T> T redeem(String type, String key) {
		return claim(type, key, TOKEN_STORE.REDEEMED_AT);
	}

	@Override
	@Transactional(label = "token-store.revoke")
	public <T> T revoke(String type, String key) {
		return claim(type, key, TOKEN_STORE.REVOKED_AT);
	}

	/**
	 * Cleans up the tokens that can no longer be used: expired, redeemed or revoked ones.
	 * <p>
	 * The conditions mirror the predicates of the partial indexes defined on the {@code token_store}
	 * table so that each branch can be served by its index. The execution schedule is configurable using the
	 * {@code konfigyr.token-store.cleanup.cron} property and it can be disabled by setting it to {@code -}.
	 *
	 * @see org.springframework.scheduling.config.ScheduledTaskRegistrar#CRON_DISABLED
	 */
	@Transactional(label = "token-store.cleanup")
	@Scheduled(cron = "${konfigyr.token-store.cleanup.cron:0 */15 * * * *}")
	public void cleanup() {
		final long count = context.deleteFrom(TOKEN_STORE)
				.where(DSL.or(
						TOKEN_STORE.EXPIRES_AT.lessThan(OffsetDateTime.now())
								.and(TOKEN_STORE.REDEEMED_AT.isNull())
								.and(TOKEN_STORE.REVOKED_AT.isNull()),
						TOKEN_STORE.REDEEMED_AT.isNotNull(),
						TOKEN_STORE.REVOKED_AT.isNotNull()
				))
				.execute();

		if (count > 0) {
			log.info("Successfully cleaned up {} expired, redeemed or revoked tokens", count);
		}
	}

	@SuppressWarnings("unchecked")
	private <T> T claim(String type, String key, TableField<?, OffsetDateTime> field) {
		final String id = processor.verify(type, key);

		final JSONB payload = context.update(TOKEN_STORE)
				.set(field, OffsetDateTime.now())
				.where(TOKEN_STORE.KEY.eq(id), isActive())
				.returning(TOKEN_STORE.PAYLOAD)
				.fetchOptional()
				.map(record -> record.get(TOKEN_STORE.PAYLOAD))
				.orElseThrow(() -> new UnknownTokenException("Token is not active or does not exist"));

		return (T) deserialize(payload);
	}

	private Object deserialize(JSONB payload) {
		try {
			return payloadConverter.from(payload);
		} catch (RuntimeException ex) {
			throw new TokenStoreException("Failed to deserialize the token payload", ex);
		}
	}

	private static Condition isActive() {
		return TOKEN_STORE.REDEEMED_AT.isNull()
				.and(TOKEN_STORE.REVOKED_AT.isNull())
				.and(TOKEN_STORE.EXPIRES_AT.greaterThan(OffsetDateTime.now()));
	}

}

package com.konfigyr.token;

import com.konfigyr.entity.EntityId;
import com.konfigyr.test.AbstractIntegrationTest;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static com.konfigyr.data.tables.TokenStore.TOKEN_STORE;
import static org.assertj.core.api.Assertions.*;

@Transactional
class TokenStoreTest extends AbstractIntegrationTest {

	static final String TYPE = "test";

	@Autowired
	TokenStore store;

	@Autowired
	PersistentTokenStore persistent;

	@Autowired
	DSLContext context;

	@Test
	@DisplayName("should issue a token and peek the payload without consuming it")
	void shouldPeekToken() {
		final Invite invite = new Invite(1, "john@konfigyr.com", "admin");
		final String key = issue(invite);

		assertThat(store.peek(TYPE, key)).contains(invite);
		assertThat(store.peek(TYPE, key)).contains(invite);
	}

	@Test
	@DisplayName("should redeem a token only once")
	void shouldRedeemTokenOnce() {
		final String key = issue(Map.of("hello", "world"));

		assertThat(store.<Map<String, String>>redeem(TYPE, key)).containsEntry("hello", "world");

		assertThat(store.peek(TYPE, key)).isEmpty();
		assertThatExceptionOfType(UnknownTokenException.class).isThrownBy(() -> store.redeem(TYPE, key));
		assertThatExceptionOfType(UnknownTokenException.class).isThrownBy(() -> store.revoke(TYPE, key));
	}

	@Test
	@DisplayName("should revoke a token")
	void shouldRevokeToken() {
		final String key = issue("payload");

		assertThat(store.<String>revoke(TYPE, key)).isEqualTo("payload");

		assertThat(store.peek(TYPE, key)).isEmpty();
		assertThatExceptionOfType(UnknownTokenException.class).isThrownBy(() -> store.redeem(TYPE, key));
	}

	@Test
	@DisplayName("should reject a token that is used for a different type and keep it redeemable")
	void shouldRejectDifferentType() {
		final String key = issue("payload");

		assertThat(store.peek("other", key)).isEmpty();
		assertThatExceptionOfType(UnknownTokenException.class).isThrownBy(() -> store.redeem("other", key));
		assertThatExceptionOfType(UnknownTokenException.class).isThrownBy(() -> store.revoke("other", key));

		assertThat(context.fetchCount(TOKEN_STORE, TOKEN_STORE.REDEEMED_AT.isNull().and(TOKEN_STORE.REVOKED_AT.isNull())))
				.isEqualTo(1);
		assertThat(store.<String>redeem(TYPE, key)).isEqualTo("payload");
	}

	@Test
	@DisplayName("should reject tokens with a tampered signature or payload")
	void shouldRejectTamperedTokens() {
		final String key = issue("payload");
		final String[] parts = key.split("\\.");

		final String badSignature = parts[0] + "." + parts[1] + "." + "A".repeat(parts[2].length());
		final String badClaims = parts[0] + "." + parts[1].substring(1) + "A." + parts[2];

		for (String tampered : List.of(badSignature, badClaims, "not-a-jwt", parts[0] + "." + parts[1] + ".")) {
			assertThat(store.peek(TYPE, tampered)).isEmpty();
			assertThatExceptionOfType(UnknownTokenException.class).isThrownBy(() -> store.redeem(TYPE, tampered));
		}

		assertThat(store.<String>peek(TYPE, key)).contains("payload");
	}

	@Test
	@DisplayName("should reject a validly signed token that is not in the store")
	void shouldRejectUnknownToken() {
		final String key = issue("payload");

		context.deleteFrom(TOKEN_STORE).execute();

		assertThat(store.peek(TYPE, key)).isEmpty();
		assertThatExceptionOfType(UnknownTokenException.class).isThrownBy(() -> store.redeem(TYPE, key));
	}

	@Test
	@DisplayName("should reject a token that was expired in the database")
	void shouldRejectExpiredToken() {
		final String key = issue("payload");

		context.update(TOKEN_STORE)
				.set(TOKEN_STORE.EXPIRES_AT, OffsetDateTime.now().minusSeconds(1))
				.execute();

		assertThat(store.peek(TYPE, key)).isEmpty();
		assertThatExceptionOfType(UnknownTokenException.class).isThrownBy(() -> store.redeem(TYPE, key));
	}

	@Test
	@DisplayName("should refuse to deserialize types that are not allowed by the type validator")
	void shouldRejectDisallowedPayloadTypes() {
		final String key = issue("payload");

		context.update(TOKEN_STORE)
				.set(TOKEN_STORE.PAYLOAD, JSONB.valueOf("{\"@class\":\"java.net.URL\",\"x\":1}"))
				.execute();

		assertThatException().isThrownBy(() -> store.redeem(TYPE, key));
	}

	@Test
	@DisplayName("should purge expired, redeemed and revoked tokens and keep the active ones")
	void shouldCleanup() {
		final String active = issue("active");
		final String redeemed = issue("redeemed");
		final String revoked = issue("revoked");
		issue("expired");

		store.redeem(TYPE, redeemed);
		store.revoke(TYPE, revoked);

		context.update(TOKEN_STORE)
				.set(TOKEN_STORE.EXPIRES_AT, OffsetDateTime.now().minusMinutes(1))
				.where(TOKEN_STORE.PAYLOAD.cast(String.class).contains("expired"))
				.execute();

		assertThat(context.fetchCount(TOKEN_STORE)).isEqualTo(4);

		persistent.cleanup();

		assertThat(context.fetchCount(TOKEN_STORE)).isEqualTo(1);
		assertThat(store.<String>peek(TYPE, active)).contains("active");
	}

	private String issue(Object value) {
		return store.issue(builder -> builder.type(TYPE).value(value).expiry(5, ChronoUnit.MINUTES));
	}

	record Invite(EntityId namespace, String email, List<String> roles) {

		private Invite(long namespace, String email, String... roles) {
			this(EntityId.from(namespace), email, List.of(roles));
		}

	}

}

package com.konfigyr.vault.history;

import com.konfigyr.entity.EntityId;
import com.konfigyr.feature.FeatureValue;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.test.AbstractIntegrationTest;
import com.konfigyr.vault.VaultFeatures;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Optional;

import static com.konfigyr.data.tables.VaultChangeHistory.VAULT_CHANGE_HISTORY;
import static com.konfigyr.data.tables.VaultPropertyHistory.VAULT_PROPERTY_HISTORY;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.doReturn;

@Transactional
class ChangeHistoryRetentionPurgerTest extends AbstractIntegrationTest {

	// ids of the history from data/vault.sql, other tests can leave their own history behind
	static final String SEEDED_ID_PREFIX = "019690a1-";

	ChangeHistoryRetentionPurger purger;

	@Autowired
	DSLContext context;

	@Autowired
	NamespaceManager namespaces;

	@Autowired
	ChangeHistoryService service;

	@BeforeEach
	void setup() {
		purger = new ChangeHistoryRetentionPurger(namespaces, service, features, 1000, Duration.ofMinutes(10));
	}

	@Test
	@DisplayName("should purge expired change history and its property history of the namespace only")
	void shouldPurgeExpiredHistory() {
		// konfigyr has 4 changes older than 10 days with 5 property changes, see data/vault.sql
		retention("konfigyr", FeatureValue.limited(10));
		retention("john-doe", FeatureValue.limited(1));

		purger.purge(EntityId.from(2));

		assertThat(changes(2)).isEqualTo(4);
		assertThat(changes(1)).isEqualTo(1);
		assertThat(properties()).isEqualTo(4);
	}

	@Test
	@DisplayName("should purge all expired change history when it spans multiple batches")
	void shouldPurgeExpiredHistoryInBatches() {
		retention("konfigyr", FeatureValue.limited(10));

		new ChangeHistoryRetentionPurger(namespaces, service, features, 3, Duration.ofMinutes(1))
				.purge(EntityId.from(2));

		assertThat(changes(2)).isEqualTo(4);
	}

	@Test
	@DisplayName("should purge all expired change history when the batch size matches its count")
	void shouldPurgeExpiredHistoryWhenBatchSizeMatches() {
		retention("konfigyr", FeatureValue.limited(10));

		new ChangeHistoryRetentionPurger(namespaces, service, features, 4, Duration.ofMinutes(1))
				.purge(EntityId.from(2));

		assertThat(changes(2)).isEqualTo(4);
	}

	@Test
	@DisplayName("should stop purging after the timeout has elapsed")
	void shouldStopPurgingAfterTimeout() {
		retention("konfigyr", FeatureValue.limited(10));

		new ChangeHistoryRetentionPurger(namespaces, service, features, 3, Duration.ZERO)
				.purge(EntityId.from(2));

		// only the first batch of 3 of the 4 expired changes is deleted
		assertThat(changes(2)).isEqualTo(5);
	}

	@Test
	@DisplayName("should not create a purger with a batch size that is not positive")
	void shouldRejectInvalidBatchSize() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new ChangeHistoryRetentionPurger(namespaces, service, features, 0, Duration.ofMinutes(1)));

		assertThatIllegalArgumentException()
				.isThrownBy(() -> new ChangeHistoryRetentionPurger(namespaces, service, features, -1, Duration.ofMinutes(1)));
	}

	@Test
	@DisplayName("should not create a purger with a negative timeout")
	void shouldRejectNegativeTimeout() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new ChangeHistoryRetentionPurger(namespaces, service, features, 10, Duration.ofSeconds(-1)));
	}

	@Test
	@DisplayName("should not purge change history when the retention is unlimited")
	void shouldNotPurgeUnlimitedRetention() {
		retention("konfigyr", FeatureValue.unlimited());

		purger.purge(EntityId.from(2));

		assertThat(changes(2)).isEqualTo(8);
	}

	@Test
	@DisplayName("should not purge change history when the plan does not define the retention")
	void shouldNotPurgeMissingRetention() {
		doReturn(Optional.empty()).when(features).get("konfigyr", VaultFeatures.CHANGE_HISTORY_RETENTION);

		purger.purge(EntityId.from(2));

		assertThat(changes(2)).isEqualTo(8);
	}

	@Test
	@DisplayName("should ignore a namespace that does not exist")
	void shouldIgnoreUnknownNamespace() {
		assertThatNoException().isThrownBy(() -> purger.purge(EntityId.from(9999)));

		assertThat(changes(2)).isEqualTo(8);
	}

	private void retention(String namespace, FeatureValue value) {
		doReturn(Optional.of(value)).when(features).get(namespace, VaultFeatures.CHANGE_HISTORY_RETENTION);
	}

	private int changes(long namespace) {
		return context.fetchCount(VAULT_CHANGE_HISTORY, DSL.and(
				VAULT_CHANGE_HISTORY.NAMESPACE_ID.eq(namespace),
				VAULT_CHANGE_HISTORY.ID.cast(String.class).startsWith(SEEDED_ID_PREFIX)
		));
	}

	private int properties() {
		return context.fetchCount(VAULT_PROPERTY_HISTORY,
				VAULT_PROPERTY_HISTORY.CHANGE_ID.cast(String.class).startsWith(SEEDED_ID_PREFIX)
		);
	}

}

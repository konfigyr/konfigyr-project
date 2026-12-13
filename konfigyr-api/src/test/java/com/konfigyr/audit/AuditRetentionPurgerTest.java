package com.konfigyr.audit;

import com.konfigyr.data.CursorPageable;
import com.konfigyr.entity.EntityId;
import com.konfigyr.feature.FeatureValue;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.support.SearchQuery;
import com.konfigyr.test.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.Mockito.doReturn;

@Transactional
class AuditRetentionPurgerTest extends AbstractIntegrationTest {

	AuditRetentionPurger purger;

	@Autowired
	NamespaceManager namespaces;

	@Autowired
	AuditEventRepository repository;

	@BeforeEach
	void setup() {
		purger = new AuditRetentionPurger(namespaces, repository, features, 1000, Duration.ofMinutes(10));
	}

	@Test
	@DisplayName("should purge expired audit records of the namespace only")
	void shouldPurgeExpiredRecords() {
		// konfigyr has 4 records older than 12 days, see data/audit.sql
		retention("konfigyr", FeatureValue.limited(12));
		retention("john-doe", FeatureValue.limited(1));

		purger.purge(EntityId.from(2));

		assertThat(count(2)).isEqualTo(7);
		assertThat(count(1)).isEqualTo(1);
	}

	@Test
	@DisplayName("should purge all expired audit records when they span multiple batches")
	void shouldPurgeExpiredRecordsInBatches() {
		retention("konfigyr", FeatureValue.limited(12));

		new AuditRetentionPurger(namespaces, repository, features, 3, Duration.ofMinutes(1)).purge(EntityId.from(2));

		assertThat(count(2)).isEqualTo(7);
	}

	@Test
	@DisplayName("should purge all expired audit records when the batch size matches their count")
	void shouldPurgeExpiredRecordsWhenBatchSizeMatches() {
		retention("konfigyr", FeatureValue.limited(12));

		new AuditRetentionPurger(namespaces, repository, features, 4, Duration.ofMinutes(1)).purge(EntityId.from(2));

		assertThat(count(2)).isEqualTo(7);
	}

	@Test
	@DisplayName("should stop purging after the timeout has elapsed")
	void shouldStopPurgingAfterTimeout() {
		retention("konfigyr", FeatureValue.limited(12));

		new AuditRetentionPurger(namespaces, repository, features, 3, Duration.ZERO).purge(EntityId.from(2));

		// only the first batch of 3 of the 4 expired records is deleted
		assertThat(count(2)).isEqualTo(8);
	}

	@Test
	@DisplayName("should not create a purger with a batch size that is not positive")
	void shouldRejectInvalidBatchSize() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new AuditRetentionPurger(namespaces, repository, features, 0, Duration.ofMinutes(1)));

		assertThatIllegalArgumentException()
				.isThrownBy(() -> new AuditRetentionPurger(namespaces, repository, features, -1, Duration.ofMinutes(1)));
	}

	@Test
	@DisplayName("should not create a purger with a negative timeout")
	void shouldRejectNegativeTimeout() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new AuditRetentionPurger(namespaces, repository, features, 10, Duration.ofSeconds(-1)));
	}

	@Test
	@DisplayName("should not purge audit records when the retention is unlimited")
	void shouldNotPurgeUnlimitedRetention() {
		retention("konfigyr", FeatureValue.unlimited());

		purger.purge(EntityId.from(2));

		assertThat(count(2)).isEqualTo(11);
	}

	@Test
	@DisplayName("should not purge audit records when the plan does not define the retention")
	void shouldNotPurgeMissingRetention() {
		doReturn(Optional.empty()).when(features).get("konfigyr", AuditFeatures.AUDIT_RETENTION);

		purger.purge(EntityId.from(2));

		assertThat(count(2)).isEqualTo(11);
	}

	@Test
	@DisplayName("should ignore a namespace that does not exist")
	void shouldIgnoreUnknownNamespace() {
		assertThatNoException().isThrownBy(() -> purger.purge(EntityId.from(9999)));

		assertThat(count(2)).isEqualTo(11);
	}

	private void retention(String namespace, FeatureValue value) {
		doReturn(Optional.of(value)).when(features).get(namespace, AuditFeatures.AUDIT_RETENTION);
	}

	private int count(long namespace) {
		return repository.find(
				SearchQuery.builder()
						.criteria(AuditRecord.NAMESPACE_ID_CRITERIA, EntityId.from(namespace))
						.build(),
				CursorPageable.unpaged()
		).content().size();
	}

}

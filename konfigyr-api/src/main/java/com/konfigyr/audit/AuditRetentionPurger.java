package com.konfigyr.audit;

import com.konfigyr.entity.EntityId;
import com.konfigyr.feature.Features;
import com.konfigyr.feature.LimitedFeatureValue;
import com.konfigyr.namespace.Namespace;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.queue.QueueProcessorRegistration;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.util.Assert;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;

/**
 * Deletes the {@link AuditRecord audit records} of one namespace that are older than its
 * {@link AuditFeatures#AUDIT_RETENTION retention}.
 * <p>
 * Records are deleted in batches that are committed one by one. The purge stops when the timeout has
 * elapsed, the remaining records are deleted by the next purge.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Slf4j
@NullMarked
class AuditRetentionPurger {

	static final String QUEUE_NAME = "audit.retention-purge";

	private final NamespaceManager namespaces;
	private final AuditEventRepository repository;
	private final Features features;
	private final int batchSize;
	private final Duration timeout;

	AuditRetentionPurger(
			NamespaceManager namespaces,
			AuditEventRepository repository,
			Features features,
			int batchSize,
			Duration timeout
	) {
		Assert.isTrue(batchSize > 0, "Audit retention purge batch size must be greater than 0, got: " + batchSize);
		Assert.isTrue(!timeout.isNegative(), "Audit retention purge timeout can't be negative, got: " + timeout);

		this.namespaces = namespaces;
		this.repository = repository;
		this.features = features;
		this.batchSize = batchSize;
		this.timeout = timeout;
	}

	/**
	 * Creates the registration of this purger as the processor of the {@link #QUEUE_NAME} queue.
	 * <p>
	 * The queue timeout is the same as the timeout that stops the purge.
	 *
	 * @return the queue processor registration, never {@literal null}
	 */
	QueueProcessorRegistration toQueueProcessorRegistration() {
		return QueueProcessorRegistration.of(QUEUE_NAME, this::purge).timeout(timeout);
	}

	/**
	 * Deletes the expired audit records of the namespace with the given identifier.
	 * <p>
	 * Nothing is deleted when the namespace no longer exists or when its retention is unlimited. At least one
	 * batch is deleted, further batches only while the timeout has not elapsed.
	 *
	 * @param id the namespace identifier, can't be {@literal null}
	 */
	void purge(EntityId id) {
		final Namespace namespace = namespaces.findById(id).orElse(null);

		if (namespace == null) {
			return;
		}

		final OffsetDateTime cutoff = cutoff(namespace.slug());

		if (cutoff == null) {
			return;
		}

		final Instant deadline = Instant.now().plus(timeout);

		long total = 0;
		int deleted;

		do {
			deleted = repository.purge(id, cutoff, batchSize);
			total += deleted;
		} while (deleted == batchSize && Instant.now().isBefore(deadline));

		if (total > 0) {
			log.info("Purged {} audit records older than {} for namespace: {}", total, cutoff, namespace.slug());
		}
	}

	@Nullable
	private OffsetDateTime cutoff(String namespace) {
		return features.get(namespace, AuditFeatures.AUDIT_RETENTION)
				.filter(LimitedFeatureValue::isLimited)
				.map(value -> OffsetDateTime.now().minusDays(value.get()))
				.orElse(null);
	}

}

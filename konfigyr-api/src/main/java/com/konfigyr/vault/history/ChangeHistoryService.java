package com.konfigyr.vault.history;

import com.konfigyr.data.CursorPage;
import com.konfigyr.data.CursorPageable;
import com.konfigyr.data.Routines;
import com.konfigyr.data.SettableRecord;
import com.konfigyr.entity.EntityId;
import com.konfigyr.io.ByteArray;
import com.konfigyr.markdown.MarkdownContents;
import com.konfigyr.queue.QueuedTaskState;
import com.konfigyr.security.AuthenticatedPrincipal;
import com.konfigyr.vault.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jooq.*;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.jspecify.annotations.Nullable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

import static com.konfigyr.data.Keys.VAULT_PROPERTIES_PKEY;
import static com.konfigyr.data.tables.Namespaces.NAMESPACES;
import static com.konfigyr.data.tables.Services.SERVICES;
import static com.konfigyr.data.tables.VaultChangeHistory.VAULT_CHANGE_HISTORY;
import static com.konfigyr.data.tables.VaultProfiles.VAULT_PROFILES;
import static com.konfigyr.data.tables.VaultProperties.VAULT_PROPERTIES;
import static com.konfigyr.data.tables.VaultPropertyHistory.VAULT_PROPERTY_HISTORY;
import static com.konfigyr.data.tables.WorkerQueue.WORKER_QUEUE;

@Slf4j
@RequiredArgsConstructor
public class ChangeHistoryService implements VaultChronicle {

	static final List<Field<?>> CHANGE_HISTORY_FIELDS = List.of(
			VAULT_CHANGE_HISTORY.ID,
			VAULT_CHANGE_HISTORY.REVISION,
			VAULT_CHANGE_HISTORY.SUBJECT,
			VAULT_CHANGE_HISTORY.DESCRIPTION,
			VAULT_CHANGE_HISTORY.DESCRIPTION_CHECKSUM,
			VAULT_CHANGE_HISTORY.CHANGE_COUNT,
			VAULT_CHANGE_HISTORY.AUTHOR_NAME,
			VAULT_CHANGE_HISTORY.CREATED_AT
	);

	static final List<Field<?>> PROPERTY_HISTORY_FIELDS = List.of(
			VAULT_PROPERTY_HISTORY.CHANGE_ID,
			VAULT_CHANGE_HISTORY.REVISION,
			VAULT_PROPERTY_HISTORY.PROPERTY_NAME,
			VAULT_PROPERTY_HISTORY.CHANGE_OPERATION,
			VAULT_PROPERTY_HISTORY.OLD_VALUE_CHECKSUM,
			VAULT_PROPERTY_HISTORY.OLD_VALUE_CIPHER,
			VAULT_PROPERTY_HISTORY.NEW_VALUE_CHECKSUM,
			VAULT_PROPERTY_HISTORY.NEW_VALUE_CIPHER,
			VAULT_CHANGE_HISTORY.AUTHOR_NAME,
			VAULT_PROPERTY_HISTORY.CREATED_AT
	);

	private final DSLContext context;

	/**
	 * Records a new revision in the chronicle for the given {@link Profile}.
	 * <p>
	 * The supplied {@link ApplyResult} represent the complete set of changes applied in a
	 * single logical operation. All values must be provided in a sealed (encrypted) form.
	 * <p>
	 * Implementations must guarantee:
	 * <ul>
	 *     <li>Atomic persistence of the revision and all transitions</li>
	 *     <li>Generation of a unique revision identifier</li>
	 *     <li>Consistent timestamping across all transitions</li>
	 * </ul>
	 *
	 * @param profile the entity identifier of the profile to which the changes are applied, must not be {@code null}
	 * @param result the changes applied to the configuration state, must not be {@code null}
	 */
	@Transactional(label = "vault.commit-change-history")
	void commit(EntityId profile, ApplyResult result) {
		final VaultOwnership ownership = lookupOwnership(profile);
		final AuthenticatedPrincipal author = result.author();
		final MarkdownContents description = MarkdownContents.ofNullable(result.description());

		final UUID id = context.insertInto(VAULT_CHANGE_HISTORY)
				.set(
						SettableRecord.of(context, VAULT_CHANGE_HISTORY)
								.set(VAULT_CHANGE_HISTORY.NAMESPACE_ID, ownership.namespace())
								.set(VAULT_CHANGE_HISTORY.SERVICE_ID, ownership.service())
								.set(VAULT_CHANGE_HISTORY.PROFILE_ID, ownership.profile())
								.set(VAULT_CHANGE_HISTORY.SUBJECT, result.subject())
								.set(VAULT_CHANGE_HISTORY.DESCRIPTION, description, MarkdownContents::value)
								.set(VAULT_CHANGE_HISTORY.DESCRIPTION_CHECKSUM, description, MarkdownContents::checksum)
								.set(VAULT_CHANGE_HISTORY.CHANGE_COUNT, result.changes().size())
								.set(VAULT_CHANGE_HISTORY.AUTHOR_ID, author.get())
								.set(VAULT_CHANGE_HISTORY.AUTHOR_TYPE, author.getType().name())
								.set(VAULT_CHANGE_HISTORY.AUTHOR_NAME, author.getDisplayName())
								.set(VAULT_CHANGE_HISTORY.REVISION, result.revision())
								.set(VAULT_CHANGE_HISTORY.PREVIOUS_REVISION, result.previousRevision())
								.set(VAULT_CHANGE_HISTORY.CREATED_AT, result.timestamp())
								.get()
				)
				.returning(VAULT_CHANGE_HISTORY.ID)
				.fetchOne(VAULT_CHANGE_HISTORY.ID);

		InsertValuesStepN<Record> insert = context.insertInto(VAULT_PROPERTY_HISTORY)
				.columns(List.of(
						VAULT_PROPERTY_HISTORY.CHANGE_ID,
						VAULT_PROPERTY_HISTORY.PROFILE_ID,
						VAULT_PROPERTY_HISTORY.PROPERTY_NAME,
						VAULT_PROPERTY_HISTORY.CHANGE_OPERATION,
						VAULT_PROPERTY_HISTORY.NEW_VALUE_CHECKSUM,
						VAULT_PROPERTY_HISTORY.NEW_VALUE_CIPHER,
						VAULT_PROPERTY_HISTORY.OLD_VALUE_CHECKSUM,
						VAULT_PROPERTY_HISTORY.OLD_VALUE_CIPHER,
						VAULT_PROPERTY_HISTORY.CREATED_AT
				));

		for (PropertyTransition transition : result) {
			final PropertyValue from = transition.from();
			final PropertyValue to = transition.to();

			insert = insert.values(
					id,
					ownership.profile(),
					transition.name(),
					transition.type().name(),
					to != null ? to.checksum() : null,
					to != null ? to.get() : null,
					from != null ? from.checksum() : null,
					from != null ? from.get() : null,
					result.timestamp()
			);
		}

		insert.execute();

		log.info("Successfully committed change history for: [namespace={}, service={}, profile={}, revision={}]",
				ownership.namespace(), ownership.service(), ownership.profile(), result.revision());
	}

	/**
	 * Synchronizes the currently active property state for a {@link Profile} to reflect the
	 * {@link PropertyTransition transitions} contained within the given {@link ApplyResult}.
	 * <p>
	 * Added or updated properties are upserted with a fresh checksum, timestamp and author. Removed
	 * properties are deleted outright. Unlike {@link #commit(EntityId, ApplyResult)}, the underlying
	 * table never retains historical rows, it always reflects the current state only.
	 *
	 * @param profile the entity identifier of the profile whose properties should be synchronized, must not be {@code null}
	 * @param result the changes applied to the profile's configuration state, must not be {@code null}
	 */
	@Transactional(label = "vault.sync-properties")
	void synchronize(EntityId profile, ApplyResult result) {
		final VaultOwnership ownership = lookupOwnership(profile);

		final List<String> removed = new ArrayList<>();
		final List<PropertyTransition> upserts = new ArrayList<>();

		for (PropertyTransition transition : result) {
			if (transition.type() == PropertyTransitionType.REMOVED) {
				removed.add(transition.name());
			} else {
				upserts.add(transition);
			}
		}

		final long removedCount = removePropertiesFromIndex(ownership, removed);
		final long upsertedCount = updatePropertiesIndex(ownership, result, upserts);

		log.info("Successfully updated Vault property state for [namespace={}, service={}, profile={}, revision={}, removed={}, upserted={}]",
				ownership.namespace(), ownership.service(), ownership.profile(), result.revision(), removedCount, upsertedCount);
	}

	@Override
	@Transactional(label = "vault.retrieve-change-history", readOnly = true)
	public CursorPage<ChangeHistory> fetchHistory(Profile profile, CursorPageable pageable) {
		// it is an unpaged request, return all changes for profile...
		if (pageable.isUnpaged()) {
			return CursorPage.of(
					createChangeHistoryQuery(VAULT_CHANGE_HISTORY.PROFILE_ID.eq(profile.id().get()))
							.orderBy(VAULT_CHANGE_HISTORY.CREATED_AT.desc())
							.fetch(ChangeHistoryService::toChangeHistory)
			);
		}

		final HistoryCursorToken token = HistoryCursorToken.decode(pageable);
		final boolean isReversed = token != null && token.reversed();
		final SortOrder sortOrder = isReversed ? SortOrder.ASC : SortOrder.DESC;

		final List<Condition> conditions = new ArrayList<>();
		conditions.add(VAULT_CHANGE_HISTORY.PROFILE_ID.eq(profile.id().get()));

		if (token != null) {
			if (sortOrder == SortOrder.DESC) {
				conditions.add(VAULT_CHANGE_HISTORY.ID.lessThan(token.identifier()));
				conditions.add(VAULT_CHANGE_HISTORY.CREATED_AT.lessThan(token.timestamp()));
			} else {
				conditions.add(VAULT_CHANGE_HISTORY.ID.greaterThan(token.identifier()));
				conditions.add(VAULT_CHANGE_HISTORY.CREATED_AT.greaterThan(token.timestamp()));
			}
		}

		final List<Record> results = createChangeHistoryQuery(DSL.and(conditions))
				.orderBy(VAULT_CHANGE_HISTORY.ID.sort(sortOrder), VAULT_CHANGE_HISTORY.CREATED_AT.sort(sortOrder))
				.limit(pageable.size() + 1)
				.fetch();

		final boolean hasMore = results.size() > pageable.size();
		final List<Record> content = hasMore ? results.subList(0, pageable.size()) : results;

		if (isReversed) {
			Collections.reverse(content);
		}

		CursorPageable nextPageable = null;
		CursorPageable previousPageable = null;

		// If we were moving forward and found 'more', we have a next page...
		// If we were moving backward, we definitely have a next page...
		if (hasMore || isReversed) {
			// Use the last element in the 'content' list to create the next token
			final Record lastItem = content.getLast();
			nextPageable = encodeNextCursor(
					lastItem.get(VAULT_CHANGE_HISTORY.ID),
					lastItem.get(VAULT_CHANGE_HISTORY.CREATED_AT),
					pageable.size()
			);
		}

		// the previous page should be specified when there was a token present...
		if (pageable.token() != null && (!isReversed || hasMore)) {
			final Record firstItem = content.getFirst();
			previousPageable = encodePreviousCursor(
					firstItem.get(VAULT_CHANGE_HISTORY.ID),
					firstItem.get(VAULT_CHANGE_HISTORY.CREATED_AT),
					pageable.size()
			);
		}

		// we have reached the end, there is no next pageable...
		return CursorPage.of(content, nextPageable, previousPageable)
				.map(ChangeHistoryService::toChangeHistory);
	}

	@Override
	@Transactional(label = "vault.examine-change-history", readOnly = true)
	public Optional<ChangeHistory> examine(Profile profile, String revision) {
		return createChangeHistoryQuery(DSL.and(
				VAULT_CHANGE_HISTORY.PROFILE_ID.eq(profile.id().get()),
				VAULT_CHANGE_HISTORY.REVISION.eq(revision)
		)).fetchOptional(ChangeHistoryService::toChangeHistory);
	}

	@Override
	@Transactional(label = "vault.trace-property-history", readOnly = true)
	public CursorPage<PropertyHistory> traceProperty(Profile profile, String propertyName, CursorPageable pageable) {
		final List<Condition> conditions = new ArrayList<>();
		conditions.add(VAULT_PROPERTY_HISTORY.PROFILE_ID.eq(profile.id().get()));
		conditions.add(VAULT_PROPERTY_HISTORY.PROPERTY_NAME.eq(propertyName));

		// it is an unpaged request, return all changes for property within a profile...
		if (pageable.isUnpaged()) {
			return CursorPage.of(
					createPropertyHistoryQuery(DSL.and(conditions))
							.orderBy(VAULT_PROPERTY_HISTORY.CREATED_AT.desc())
							.fetch(ChangeHistoryService::toPropertyHistory)
			);
		}

		final HistoryCursorToken token = HistoryCursorToken.decode(pageable);
		final boolean isReversed = token != null && token.reversed();
		final SortOrder sortOrder = isReversed ? SortOrder.ASC : SortOrder.DESC;

		if (token != null) {
			if (sortOrder == SortOrder.DESC) {
				conditions.add(VAULT_PROPERTY_HISTORY.CHANGE_ID.lessThan(token.identifier()));
				conditions.add(VAULT_PROPERTY_HISTORY.CREATED_AT.lessThan(token.timestamp()));
			} else {
				conditions.add(VAULT_PROPERTY_HISTORY.CHANGE_ID.greaterThan(token.identifier()));
				conditions.add(VAULT_PROPERTY_HISTORY.CREATED_AT.greaterThan(token.timestamp()));
			}
		}

		final List<Record> results = createPropertyHistoryQuery(DSL.and(conditions))
				.orderBy(VAULT_PROPERTY_HISTORY.CHANGE_ID.sort(sortOrder), VAULT_PROPERTY_HISTORY.CREATED_AT.sort(sortOrder))
				.limit(pageable.size() + 1)
				.fetch();

		final boolean hasMore = results.size() > pageable.size();
		final List<Record> content = hasMore ? results.subList(0, pageable.size()) : results;

		if (isReversed) {
			Collections.reverse(content);
		}

		CursorPageable nextPageable = null;
		CursorPageable previousPageable = null;

		// If we were moving forward and found 'more', we have a next page...
		// If we were moving backward, we definitely have a next page...
		if (hasMore || isReversed) {
			// Use the last element in the 'content' list to create the next token
			final Record lastItem = content.getLast();
			nextPageable = encodeNextCursor(
					lastItem.get(VAULT_PROPERTY_HISTORY.CHANGE_ID),
					lastItem.get(VAULT_PROPERTY_HISTORY.CREATED_AT),
					pageable.size()
			);
		}

		// the previous page should be specified when there was a token present...
		if (pageable.token() != null && (!isReversed || hasMore)) {
			final Record firstItem = content.getFirst();
			previousPageable = encodePreviousCursor(
					firstItem.get(VAULT_PROPERTY_HISTORY.CHANGE_ID),
					firstItem.get(VAULT_PROPERTY_HISTORY.CREATED_AT),
					pageable.size()
			);
		}

		// we have reached the end, there is no next pageable...
		return CursorPage.of(content, nextPageable, previousPageable)
				.map(ChangeHistoryService::toPropertyHistory);
	}

	@Override
	@Transactional(label = "vault.trace-revision-changes", readOnly = true)
	public List<PropertyHistory> traceRevision(ChangeHistory revision) {
		final UUID id = UUID.fromString(revision.id());

		return createPropertyHistoryQuery(VAULT_PROPERTY_HISTORY.CHANGE_ID.eq(id))
				.fetch(ChangeHistoryService::toPropertyHistory);
	}

	/**
	 * Deletes the change history of a namespace that is older than the given timestamp.
	 * <p>
	 * The {@link PropertyHistory property history} of a deleted change is removed by the foreign key cascade, so
	 * the limit counts the deleted changes.
	 *
	 * @param namespace the namespace identifier, can't be {@literal null}
	 * @param before the timestamp before which the history is deleted, can't be {@literal null}
	 * @param limit the maximum number of changes to delete
	 * @return the number of deleted changes
	 */
	@Transactional(label = "vault.purge-change-history")
	int purge(EntityId namespace, OffsetDateTime before, int limit) {
		return context.deleteFrom(VAULT_CHANGE_HISTORY)
				.where(DSL.row(VAULT_CHANGE_HISTORY.ID, VAULT_CHANGE_HISTORY.CREATED_AT).in(
						context.select(VAULT_CHANGE_HISTORY.ID, VAULT_CHANGE_HISTORY.CREATED_AT)
								.from(VAULT_CHANGE_HISTORY)
								.where(DSL.and(
										VAULT_CHANGE_HISTORY.NAMESPACE_ID.eq(namespace.get()),
										VAULT_CHANGE_HISTORY.CREATED_AT.lessThan(before)
								))
								.limit(limit)
				))
				.execute();
	}

	/**
	 * Schedules the purge of the expired change history for every namespace.
	 * <p>
	 * A namespace that already has a pending purge is not scheduled again. A namespace that is being purged
	 * is purged once more when that purge completes.
	 * <p>
	 * To change the execution interval, set the {@code konfigyr.vault.history-retention.purge-cron}
	 * configuration property to a valid cron expression. To disable this task, set it to {@code '-'}.
	 *
	 * @see org.springframework.scheduling.support.CronExpression
	 * @see org.springframework.scheduling.config.ScheduledTaskRegistrar#CRON_DISABLED
	 */
	@Transactional(label = "vault.schedule-history-retention-purge")
	@Scheduled(cron = "${konfigyr.vault.history-retention.purge-cron:0 30 3 * * *}")
	void schedulePurge() {
		final OffsetDateTime timestamp = OffsetDateTime.now();

		final long rows = context.insertInto(WORKER_QUEUE,
						WORKER_QUEUE.QUEUE_NAME,
						WORKER_QUEUE.ENTITY_ID,
						WORKER_QUEUE.STATUS,
						WORKER_QUEUE.SCHEDULED_AT,
						WORKER_QUEUE.CREATED_AT
				)
				.select(
						DSL.select(
								DSL.val(ChangeHistoryRetentionPurger.QUEUE_NAME),
								NAMESPACES.ID,
								DSL.val(QueuedTaskState.PENDING.name()),
								DSL.val(timestamp),
								DSL.val(timestamp)
						).from(NAMESPACES)
				)
				.onDuplicateKeyUpdate()
				.set(WORKER_QUEUE.STATUS, DSL.when(WORKER_QUEUE.STATUS.eq(QueuedTaskState.RUNNING.name()), QueuedTaskState.RUNNING.name())
						.otherwise(QueuedTaskState.PENDING.name()))
				.set(WORKER_QUEUE.SCHEDULED_AT, timestamp)
				.set(WORKER_QUEUE.NEEDS_RESCHEDULE, true)
				.execute();

		log.info("Scheduled {} vault history retention purge task(s)", rows);
	}

	@Transactional(label = "vault.create-revision-change-partitions")
	@Scheduled(cron = "${konfigyr.vault.change-history.partitioning-cron:0 0 0 * * *}")
	void createPartitions() {
		final OffsetDateTime tomorrow = OffsetDateTime.now().plusDays(1);
		Routines.createChangeHistoryPartition(context.configuration(), tomorrow);
		Routines.createPropertyHistoryPartition(context.configuration(), tomorrow);
	}

	private long removePropertiesFromIndex(VaultOwnership ownership, Collection<String> propertyNames) {
		if (propertyNames.isEmpty()) {
			return 0;
		}

		return context.deleteFrom(VAULT_PROPERTIES)
				.where(
						VAULT_PROPERTIES.PROFILE_ID.eq(ownership.profile()),
						VAULT_PROPERTIES.NAME.in(propertyNames)
				)
				.executeLarge();
	}

	private long updatePropertiesIndex(VaultOwnership ownership, ApplyResult result, Collection<PropertyTransition> transitions) {
		if (transitions.isEmpty()) {
			return 0;
		}

		final AuthenticatedPrincipal author = result.author();

		InsertValuesStepN<Record> insert = context.insertInto(VAULT_PROPERTIES)
				.columns(List.of(
						VAULT_PROPERTIES.NAMESPACE_ID,
						VAULT_PROPERTIES.SERVICE_ID,
						VAULT_PROPERTIES.PROFILE_ID,
						VAULT_PROPERTIES.NAME,
						VAULT_PROPERTIES.REVISION,
						VAULT_PROPERTIES.CHECKSUM,
						VAULT_PROPERTIES.CREATED_AT,
						VAULT_PROPERTIES.UPDATED_AT,
						VAULT_PROPERTIES.AUTHOR_ID,
						VAULT_PROPERTIES.AUTHOR_TYPE,
						VAULT_PROPERTIES.AUTHOR_NAME
				));

		for (PropertyTransition transition : transitions) {
			insert = insert.values(
					ownership.namespace(),
					ownership.service(),
					ownership.profile(),
					transition.name(),
					result.revision(),
					transition.to().checksum().encodeHex(),
					result.timestamp(),
					result.timestamp(),
					author.get(),
					author.getType().name(),
					author.getDisplayName().orElse(null)
			);
		}

		return insert.onConflictOnConstraint(VAULT_PROPERTIES_PKEY)
				.doUpdate()
				.set(VAULT_PROPERTIES.REVISION, DSL.excluded(VAULT_PROPERTIES.REVISION))
				.set(VAULT_PROPERTIES.CHECKSUM, DSL.excluded(VAULT_PROPERTIES.CHECKSUM))
				.set(VAULT_PROPERTIES.UPDATED_AT, DSL.excluded(VAULT_PROPERTIES.UPDATED_AT))
				.set(VAULT_PROPERTIES.AUTHOR_ID, DSL.excluded(VAULT_PROPERTIES.AUTHOR_ID))
				.set(VAULT_PROPERTIES.AUTHOR_TYPE, DSL.excluded(VAULT_PROPERTIES.AUTHOR_TYPE))
				.set(VAULT_PROPERTIES.AUTHOR_NAME, DSL.excluded(VAULT_PROPERTIES.AUTHOR_NAME))
				.executeLarge();
	}

	private SelectConditionStep<Record> createChangeHistoryQuery(Condition condition) {
		return context.select(CHANGE_HISTORY_FIELDS)
				.from(VAULT_CHANGE_HISTORY)
				.where(condition);
	}

	private SelectConditionStep<Record> createPropertyHistoryQuery(Condition condition) {
		return context.select(PROPERTY_HISTORY_FIELDS)
				.from(VAULT_PROPERTY_HISTORY)
				.innerJoin(VAULT_CHANGE_HISTORY)
				.on(VAULT_CHANGE_HISTORY.ID.eq(VAULT_PROPERTY_HISTORY.CHANGE_ID))
				.where(condition);
	}

	private VaultOwnership lookupOwnership(EntityId profile) {
		return context.select(SERVICES.NAMESPACE_ID, SERVICES.ID, VAULT_PROFILES.ID)
				.from(VAULT_PROFILES)
				.innerJoin(SERVICES)
				.on(SERVICES.ID.eq(VAULT_PROFILES.SERVICE_ID))
				.where(VAULT_PROFILES.ID.eq(profile.get()))
				.fetchOptional(VaultOwnership::new)
				.orElseThrow(() -> new ProfileNotFoundException(profile));
	}

	private static CursorPageable encodeNextCursor(UUID identifier, OffsetDateTime timestamp, int size) {
		return CursorPageable.of(
				HistoryCursorToken.of(identifier, timestamp).value(),
				size
		);
	}

	private static CursorPageable encodePreviousCursor(UUID identifier, OffsetDateTime timestamp, int size) {
		return CursorPageable.of(
				HistoryCursorToken.of(identifier, timestamp, true).value(),
				size
		);
	}

	private static ChangeHistory toChangeHistory(Record record) {
		MarkdownContents description = null;

		if (record.get(VAULT_CHANGE_HISTORY.DESCRIPTION) != null
				&& record.get(VAULT_CHANGE_HISTORY.DESCRIPTION_CHECKSUM) != null) {
			description = new MarkdownContents(
					record.get(VAULT_CHANGE_HISTORY.DESCRIPTION),
					record.get(VAULT_CHANGE_HISTORY.DESCRIPTION_CHECKSUM)
			);
		}

		return new ChangeHistory(
				record.get(VAULT_CHANGE_HISTORY.ID, String.class),
				record.get(VAULT_CHANGE_HISTORY.REVISION),
				record.get(VAULT_CHANGE_HISTORY.SUBJECT),
				description,
				record.get(VAULT_CHANGE_HISTORY.CHANGE_COUNT),
				record.get(VAULT_CHANGE_HISTORY.AUTHOR_NAME),
				record.get(VAULT_CHANGE_HISTORY.CREATED_AT)
		);
	}

	private static PropertyHistory toPropertyHistory(Record record) {
		return new PropertyHistory(
				record.get(VAULT_CHANGE_HISTORY.REVISION),
				record.get(VAULT_PROPERTY_HISTORY.PROPERTY_NAME),
				record.get(VAULT_PROPERTY_HISTORY.CHANGE_OPERATION, PropertyTransitionType.class),
				toPropertyValue(
						record.get(VAULT_PROPERTY_HISTORY.OLD_VALUE_CHECKSUM),
						record.get(VAULT_PROPERTY_HISTORY.OLD_VALUE_CIPHER)
				),
				toPropertyValue(
						record.get(VAULT_PROPERTY_HISTORY.NEW_VALUE_CHECKSUM),
						record.get(VAULT_PROPERTY_HISTORY.NEW_VALUE_CIPHER)
				),
				record.get(VAULT_CHANGE_HISTORY.AUTHOR_NAME),
				record.get(VAULT_PROPERTY_HISTORY.CREATED_AT)
		);
	}

	private static PropertyValue toPropertyValue(@Nullable ByteArray checksum, @Nullable ByteArray cipher) {
		if (checksum == null || cipher == null) {
			return null;
		}
		return PropertyValue.sealed(cipher, checksum);
	}

	private record VaultOwnership(long namespace, long service, long profile) {
		private VaultOwnership(Record record) {
			this(
					record.get(SERVICES.NAMESPACE_ID),
					record.get(SERVICES.ID),
					record.get(VAULT_PROFILES.ID)
			);
		}
	}

}

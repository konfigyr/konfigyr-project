package com.konfigyr.namespace;

import com.konfigyr.artifactory.*;
import com.konfigyr.data.PageableExecutor;
import com.konfigyr.data.SettableRecord;
import com.konfigyr.entity.EntityId;
import com.konfigyr.feature.Features;
import com.konfigyr.feature.LimitedFeatureValue;
import com.konfigyr.namespace.catalog.ServiceCatalogSource;
import com.konfigyr.support.SearchQuery;
import com.konfigyr.support.Slug;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jooq.*;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.slf4j.Marker;
import org.slf4j.MarkerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;
import org.jspecify.annotations.NonNull;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.konfigyr.data.tables.Services.SERVICES;

@Slf4j
@RequiredArgsConstructor
class DefaultServices implements Services {

	private final Marker CREATED = MarkerFactory.getMarker("SERVICE_CREATED");

	static final PageableExecutor servicesExecutor = PageableExecutor.builder()
			.defaultSortField(SERVICES.NAME.desc())
			.sortField("name", SERVICES.NAME)
			.sortField("date", SERVICES.UPDATED_AT)
			.build();

	private final DSLContext context;
	private final NamespaceManager namespaces;
	private final Features features;
	private final ServiceCatalogSource catalogSource;
	private final ApplicationEventPublisher publisher;

	@NonNull
	@Override
	@Transactional(readOnly = true, label = "service-search")
	public Page<@NonNull Service> find(@NonNull Namespace namespace, @NonNull SearchQuery query) {
		final List<Condition> conditions = new ArrayList<>();
		conditions.add(SERVICES.NAMESPACE_ID.eq(namespace.id().get()));

		query.term().map(term -> "%" + term + "%").ifPresent(term -> conditions.add(DSL.or(
				SERVICES.NAME.likeIgnoreCase(term),
				SERVICES.DESCRIPTION.likeIgnoreCase(term)
		)));

		if (log.isDebugEnabled()) {
			log.debug("Fetching services for conditions: {}", conditions);
		}

		return servicesExecutor.execute(
				this::createServicesQuery,
				() -> DSL.and(conditions),
				DefaultServices::toService,
				query.pageable()
		);
	}

	@NonNull
	@Override
	@Transactional(readOnly = true, label = "service-id-lookup")
	public Optional<Service> get(@NonNull EntityId id) {
		return fetch(SERVICES.ID.eq(id.get()));
	}

	@NonNull
	@Override
	@Transactional(readOnly = true, label = "service-slug-lookup")
	public Optional<Service> get(@NonNull Namespace namespace, @NonNull String slug) {
		return fetch(DSL.and(
				SERVICES.NAMESPACE_ID.eq(namespace.id().get()),
				SERVICES.SLUG.eq(slug)
		));
	}

	@Override
	@Transactional(readOnly = true, label = "service-exists")
	public boolean exists(@NonNull Namespace namespace, @NonNull String slug) {
		return context.fetchExists(SERVICES, DSL.and(
				SERVICES.NAMESPACE_ID.eq(namespace.id().get()),
				SERVICES.SLUG.eq(slug)
		));
	}

	@NonNull
	@Override
	@Transactional(label = "service-create")
	public Service create(@NonNull ServiceDefinition definition) {
		if (log.isDebugEnabled()) {
			log.debug("Attempting to create service from: {}", definition);
		}

		final Namespace namespace = namespaces.findById(definition.namespace())
				.orElseThrow(() -> new NamespaceNotFoundException(definition.namespace()));

		assertServiceCount(namespace);

		final Service service;

		try {
			service = context.insertInto(SERVICES)
					.set(
							SettableRecord.of(context, SERVICES)
									.set(SERVICES.ID, EntityId.generate().map(EntityId::get))
									.set(SERVICES.NAMESPACE_ID, definition.namespace().get())
									.set(SERVICES.SLUG, definition.slug().get())
									.set(SERVICES.NAME, definition.name())
									.set(SERVICES.DESCRIPTION, definition.description())
									.set(SERVICES.CREATED_AT, OffsetDateTime.now())
									.set(SERVICES.UPDATED_AT, OffsetDateTime.now())
									.get()
					)
					.returning(SERVICES.fields())
					.fetchOne(DefaultServices::toService);
		} catch (DuplicateKeyException e) {
			throw new ServiceExistsException(definition, e);
		} catch (Exception e) {
			throw new NamespaceException("Unexpected exception occurred while creating a service", e);
		}

		Assert.state(service != null, () -> "Could not create service from: " + definition);

		log.info(CREATED, "Successfully created new service {} in namespace {} from {}",
				service.id(), service.namespace(), definition);

		publisher.publishEvent(new ServiceEvent.Created(service));

		return service;
	}

	@NonNull
	@Override
	@Transactional(label = "service-update")
	public Service update(@NonNull EntityId id, @NonNull ServiceDefinition definition) {
		final Record record = context.select(SERVICES.SLUG, SERVICES.NAME, SERVICES.DESCRIPTION)
				.from(SERVICES)
				.where(SERVICES.ID.eq(id.get()))
				.fetchOptional()
				.orElseThrow(() -> new ServiceNotFoundException(id))
				.with(SERVICES.NAME, definition.name())
				.with(SERVICES.DESCRIPTION, definition.description());

		final Slug slug = Slug.slugify(record.get(SERVICES.SLUG));

		try {
			context.update(SERVICES)
					.set(record)
					.set(SERVICES.SLUG, definition.slug().get())
					.set(SERVICES.UPDATED_AT, OffsetDateTime.now())
					.where(SERVICES.ID.eq(id.get()))
					.execute();
		} catch (DuplicateKeyException e) {
			throw new ServiceExistsException(definition, e);
		} catch (Exception e) {
			throw new NamespaceException("Unexpected exception occurred while updating service", e);
		}

		final Service service = fetch(SERVICES.ID.eq(id.get()))
				.orElseThrow(() -> new ServiceNotFoundException(id));

		if (!slug.equals(definition.slug())) {
			publisher.publishEvent(new ServiceEvent.Renamed(service, slug, definition.slug()));
		}

		return service;
	}

	@NonNull
	@Override
	@Transactional(readOnly = true, label = "retrieve-service-catalog")
	public ServiceCatalog catalog(@NonNull EntityId id) {
		final Service service = get(id).orElseThrow(() -> new ServiceNotFoundException(id));
		return catalogSource.get(service);
	}

	@NonNull
	@Override
	@Transactional(readOnly = true, label = "retrieve-service-catalog")
	public ServiceCatalog catalog(@NonNull Namespace namespace, @NonNull String slug) {
		final Service service = get(namespace, slug).orElseThrow(
				() -> new ServiceNotFoundException(namespace.slug(), slug)
		);
		return catalogSource.get(service);
	}

	@NonNull
	@Override
	public Page<PropertyDescriptor> search(@NonNull Service service, @NonNull SearchQuery query) {
		return catalogSource.query(service, query);
	}

	@Override
	@Transactional(label = "service-delete")
	public void delete(@NonNull EntityId id) {
		final Service service = get(id).orElseThrow(() -> new ServiceNotFoundException(id));

		final long count = context.delete(SERVICES)
				.where(SERVICES.ID.eq(id.get()))
				.execute();

		Assert.state(count != 0, "Failed to delete Service with identifier: " + id);

		publisher.publishEvent(new ServiceEvent.Deleted(service));
	}

	@Override
	@Transactional(label = "service-delete")
	public void delete(@NonNull Namespace namespace, @NonNull String slug) {
		context.select(SERVICES.ID)
				.from(SERVICES)
				.where(DSL.and(
						SERVICES.NAMESPACE_ID.eq(namespace.id().get()),
						SERVICES.SLUG.eq(slug)
				))
				.fetchOptional(record -> EntityId.from(record.get(SERVICES.ID)))
				.ifPresentOrElse(this::delete, () -> {
					throw new ServiceNotFoundException(namespace.slug(), slug);
				});
	}

	private void assertServiceCount(Namespace namespace) {
		log.debug("Checking if Namespace({}) can create additional services", namespace.slug());

		final LimitedFeatureValue feature = features.get(namespace.slug(), NamespaceFeatures.SERVICES_COUNT)
				.orElseThrow(() -> new ServiceLimitReachedException(
						ServiceLimitReachedException.ErrorCode.NOT_ALLOWED, namespace.slug()
				));

		if (feature.isUnlimited()) {
			return;
		}

		final int count = context.fetchCount(SERVICES, SERVICES.NAMESPACE_ID.eq(namespace.id().get()));

		if (count >= feature.get()) {
			throw new ServiceLimitReachedException(
					ServiceLimitReachedException.ErrorCode.LIMIT_REACHED, namespace.slug()
			);
		}
	}

	@NonNull
	private SelectWhereStep<Record> createServicesQuery() {
		return context
				.select(SERVICES.fields())
				.from(SERVICES);
	}

	@NonNull
	private Optional<Service> fetch(@NonNull Condition condition) {
		return createServicesQuery()
				.where(condition)
				.fetchOptional(DefaultServices::toService);
	}

	@NonNull
	private static Service toService(@NonNull Record record) {
		return Service.builder()
				.id(record.get(SERVICES.ID))
				.namespace(record.get(SERVICES.NAMESPACE_ID))
				.slug(record.get(SERVICES.SLUG))
				.name(record.get(SERVICES.NAME))
				.description(record.get(SERVICES.DESCRIPTION))
				.createdAt(record.get(SERVICES.CREATED_AT))
				.updatedAt(record.get(SERVICES.UPDATED_AT))
				.build();
	}

}

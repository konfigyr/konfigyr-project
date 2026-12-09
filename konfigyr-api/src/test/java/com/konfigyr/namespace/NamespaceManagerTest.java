
package com.konfigyr.namespace;

import com.konfigyr.entity.EntityEvent;
import com.konfigyr.entity.EntityId;
import com.konfigyr.hateoas.BindingResultException;
import com.konfigyr.membership.Member;
import com.konfigyr.security.NamespaceApplicationSettings;
import com.konfigyr.security.NamespaceClientType;
import com.konfigyr.security.OAuthScope;
import com.konfigyr.security.OAuthScopes;
import com.konfigyr.security.ClaimConditionDefinition;
import com.konfigyr.support.Avatar;
import com.konfigyr.support.SearchQuery;
import com.konfigyr.security.CompositeClaimCondition;
import com.konfigyr.support.Slug;
import com.konfigyr.test.AbstractIntegrationTest;
import org.apache.commons.lang3.RandomStringUtils;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.modulith.test.AssertablePublishedEvents;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.FieldError;

import java.net.URI;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doReturn;

class NamespaceManagerTest extends AbstractIntegrationTest {

	@Autowired
	NamespaceManager manager;

	@Autowired
	com.konfigyr.membership.Memberships members;

	@Test
	@DisplayName("should search namespaces by search term")
	void shouldSearchNamespacesBySearchTerm() {
		final var query = SearchQuery.builder()
				.term("John")
				.build();

		assertThat(manager.search(query))
				.isNotNull()
				.hasSize(1)
				.extracting(Namespace::id)
				.containsExactlyInAnyOrder(EntityId.from(1));
	}

	@Test
	@DisplayName("should search namespaces by account access")
	void shouldSearchNamespacesByAccountAccess() {
		final var query = SearchQuery.builder()
				.criteria(SearchQuery.ACCOUNT, EntityId.from(1L))
				.build();

		assertThat(manager.search(query))
				.isNotNull()
				.hasSize(2)
				.extracting(Namespace::id)
				.containsExactlyInAnyOrder(
						EntityId.from(1),
						EntityId.from(2)
				);
	}

	@Test
	@DisplayName("should search namespaces by namespace slug")
	void shouldSearchNamespacesByNamespace() {
		final var query = SearchQuery.builder()
				.criteria(SearchQuery.NAMESPACE, "konfigyr")
				.build();

		assertThat(manager.search(query))
				.isNotNull()
				.hasSize(1)
				.extracting(Namespace::id)
				.containsExactlyInAnyOrder(
						EntityId.from(2)
				);
	}

	@Test
	@DisplayName("should search namespaces by account access and search term")
	void shouldSearchNamespacesByAccountAccessAndTerm() {
		final var query = SearchQuery.builder()
				.criteria(SearchQuery.ACCOUNT, EntityId.from(1L))
				.term("konf")
				.build();

		assertThat(manager.search(query))
				.isNotNull()
				.hasSize(1)
				.extracting(Namespace::id)
				.containsExactlyInAnyOrder(
						EntityId.from(2)
				);
	}

	@Test
	@DisplayName("should lookup namespace by entity identifier")
	void shouldLookupNamespaceById() {
		final var id = EntityId.from(1);

		assertThat(manager.findById(id))
				.isPresent()
				.get()
				.returns(id, Namespace::id)
				.returns("john-doe", Namespace::slug)
				.returns("John Doe", Namespace::name)
				.returns("Personal namespace for John Doe", Namespace::description)
				.satisfies(it -> assertThat(it.createdAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now().minusDays(5), within(1, ChronoUnit.HOURS))
				)
				.satisfies(it -> assertThat(it.updatedAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now().minusDays(1), within(1, ChronoUnit.HOURS))
				);
	}

	@Test
	@DisplayName("should lookup namespace by slug path")
	void shouldLookupNamespaceBySlug() {
		final var slug = "konfigyr";

		assertThat(manager.findBySlug(slug))
				.isPresent()
				.get()
				.returns(EntityId.from(2), Namespace::id)
				.returns(slug, Namespace::slug)
				.returns("Konfigyr", Namespace::name)
				.returns("Konfigyr namespace", Namespace::description)
				.satisfies(it -> assertThat(it.createdAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now().minusDays(3), within(1, ChronoUnit.HOURS))
				)
				.satisfies(it -> assertThat(it.updatedAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now().minusDays(1), within(1, ChronoUnit.HOURS))
				);
	}

	@Test
	@DisplayName("should check if namespaces exists by slug path")
	void shouldCheckIfNamespaceExists() {
		assertThat(manager.exists("john-doe")).isTrue();
		assertThat(manager.exists("konfigyr")).isTrue();
		assertThat(manager.exists("unknown")).isFalse();
	}

	@Test
	@DisplayName("should return empty optional when namespace is not found by entity identifier")
	void shouldFailToLookupNamespaceById() {
		assertThat(manager.findById(EntityId.from(991827464))).isEmpty();
	}

	@Test
	@Transactional
	@DisplayName("should create namespace for definition")
	void shouldCreateNamespace(AssertablePublishedEvents events) {
		final var definition = NamespaceDefinition.builder()
				.owner(1L)
				.slug("arakis")
				.name("Arakis")
				.description("Harsh desert planet located in the Canopus star system")
				.build();

		final Namespace namespace = manager.create(definition);

		assertThat(namespace)
				.returns("arakis", Namespace::slug)
				.returns("Arakis", Namespace::name)
				.returns("Harsh desert planet located in the Canopus star system", Namespace::description)
				.satisfies(it -> assertThat(it.id()).isNotNull())
				.satisfies(it -> assertThat(it.createdAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now(), within(400, ChronoUnit.MILLIS))
				)
				.satisfies(it -> assertThat(it.updatedAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now(), within(400, ChronoUnit.MILLIS))
				);

		events.assertThat()
				.contains(NamespaceEvent.Created.class)
				.matchingValue(NamespaceEvent::id, namespace.id());

		assertThat(members.find(namespace))
				.isNotNull()
				.hasSize(1)
				.first()
				.returns(namespace.id(), Member::namespace)
				.returns(definition.owner(), Member::account)
				.returns(NamespaceRole.ADMIN, Member::role)
				.returns("john.doe@konfigyr.com", Member::email)
				.returns("John Doe", Member::displayName)
				.returns(Avatar.generate(definition.owner(), "JD"), Member::avatar)
				.satisfies(it -> assertThat(it.since())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now(), within(1, ChronoUnit.SECONDS))
				);
	}

	@Test
	@DisplayName("should fail to create namespace with unknown owner")
	void shouldNotCreateNamespaceWithUnknownOwner(AssertablePublishedEvents events) {
		final var definition = NamespaceDefinition.builder()
				.owner(EntityId.from(999999).serialize())
				.slug("arakis")
				.name("Arakis")
				.build();

		assertThatThrownBy(() -> manager.create(definition))
				.isInstanceOf(NamespaceOwnerException.class)
				.hasNoCause()
				.asInstanceOf(InstanceOfAssertFactories.type(NamespaceOwnerException.class))
				.returns(definition, NamespaceOwnerException::getDefinition)
				.returns(definition.owner(), NamespaceOwnerException::getOwner);

		assertThat(events.ofType(NamespaceEvent.class))
				.isEmpty();
	}

	@Test
	@DisplayName("should fail to create namespace with existing slug")
	void shouldNotCreateNamespaceWithExistingSlug(AssertablePublishedEvents events) {
		final var definition = NamespaceDefinition.builder()
				.owner(1L)
				.slug("konfigyr")
				.name("Konfigyr")
				.build();

		assertThatThrownBy(() -> manager.create(definition))
				.isInstanceOf(NamespaceExistsException.class)
				.hasCauseInstanceOf(DuplicateKeyException.class)
				.asInstanceOf(InstanceOfAssertFactories.type(NamespaceExistsException.class))
				.extracting(NamespaceExistsException::getDefinition)
				.isEqualTo(definition);

		assertThat(events.ofType(NamespaceEvent.class))
				.isEmpty();
	}

	@Test
	@DisplayName("should fail to create namespace when name is too long")
	void shouldNotCreateNamespaceWithLongNames(AssertablePublishedEvents events) {
		final var definition = NamespaceDefinition.builder()
				.owner(1L)
				.slug("name-too-long")
				.name(RandomStringUtils.secure().nextAlphabetic(512))
				.build();

		assertThatThrownBy(() -> manager.create(definition))
				.isInstanceOf(NamespaceException.class)
				.hasCauseInstanceOf(DataAccessException.class);

		assertThat(events.ofType(NamespaceEvent.class))
				.isEmpty();
	}

	@Test
	@Transactional
	@DisplayName("should update namespace")
	void shouldUpdateNamespace(AssertablePublishedEvents events) {
		final var definition = NamespaceDefinition.builder()
				.owner(1L)
				.slug("konfigyr")
				.name("Konfigyr Namespace")
				.description("Updated description")
				.build();

		final Namespace namespace = manager.update("konfigyr", definition);

		assertThat(namespace)
				.returns(EntityId.from(2), Namespace::id)
				.returns("konfigyr", Namespace::slug)
				.returns("Konfigyr Namespace", Namespace::name)
				.returns("Updated description", Namespace::description)
				.satisfies(it -> assertThat(it.id()).isNotNull())
				.satisfies(it -> assertThat(it.createdAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now().minusDays(3), within(1, ChronoUnit.HOURS))
				)
				.satisfies(it -> assertThat(it.updatedAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now(), within(400, ChronoUnit.MILLIS))
				);

		assertThat(events.ofType(NamespaceEvent.class))
				.isEmpty();
	}

	@Test
	@Transactional
	@DisplayName("should rename namespace")
	void shouldRenameNamespace(AssertablePublishedEvents events) {
		final var definition = NamespaceDefinition.builder()
				.owner(1L)
				.slug("konfigyr-renamed")
				.name("Konfigyr Namespace")
				.build();

		final Namespace namespace = manager.update("konfigyr", definition);

		assertThat(namespace)
				.returns(EntityId.from(2), Namespace::id)
				.returns("konfigyr-renamed", Namespace::slug)
				.returns("Konfigyr Namespace", Namespace::name)
				.returns(null, Namespace::description)
				.satisfies(it -> assertThat(it.id()).isNotNull())
				.satisfies(it -> assertThat(it.createdAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now().minusDays(3), within(1, ChronoUnit.HOURS))
				)
				.satisfies(it -> assertThat(it.updatedAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now(), within(400, ChronoUnit.MILLIS))
				);

		events.assertThat()
				.contains(NamespaceEvent.Renamed.class)
				.matchingValue(NamespaceEvent::id, EntityId.from(2))
				.matchingValue(NamespaceEvent.Renamed::from, Slug.slugify("konfigyr"))
				.matchingValue(NamespaceEvent.Renamed::to, Slug.slugify("konfigyr-renamed"));
	}

	@Test
	@DisplayName("should fail to update unknown namespace")
	void shouldNotUpdateUnknownNamespace(AssertablePublishedEvents events) {
		final var definition = NamespaceDefinition.builder()
				.owner(1L)
				.slug("konfigyr")
				.name("Konfigyr Namespace")
				.build();

		assertThatThrownBy(() -> manager.update("unknown", definition))
				.isInstanceOf(NamespaceNotFoundException.class)
				.hasNoCause();

		assertThat(events.ofType(NamespaceEvent.class))
				.isEmpty();
	}

	@Test
	@DisplayName("should fail to update namespace with an already used slug")
	void shouldNotUpdateNamespaceWithExistingSlug(AssertablePublishedEvents events) {
		final var definition = NamespaceDefinition.builder()
				.owner(1L)
				.slug("konfigyr")
				.name("Konfigyr Namespace")
				.build();

		assertThatThrownBy(() -> manager.update("john-doe", definition))
				.isInstanceOf(NamespaceExistsException.class)
				.hasCauseInstanceOf(DuplicateKeyException.class)
				.asInstanceOf(InstanceOfAssertFactories.type(NamespaceExistsException.class))
				.extracting(NamespaceExistsException::getDefinition)
				.isEqualTo(definition);

		assertThat(events.ofType(NamespaceEvent.class))
				.isEmpty();
	}

	@Test
	@Transactional
	@DisplayName("should delete namespace")
	void shouldDeleteNamespace(AssertablePublishedEvents events) {
		assertThatNoException().isThrownBy(() -> manager.delete("konfigyr"));

		assertThat(manager.findBySlug("konfigyr"))
				.isEmpty();

		events.assertThat()
				.contains(NamespaceEvent.Deleted.class)
				.matchingValue(EntityEvent::id, EntityId.from(2));
	}

	@Test
	@DisplayName("should fail to delete unknown namespace")
	void shouldFailToDeleteUnknownNamespace(AssertablePublishedEvents events) {
		assertThatThrownBy(() -> manager.delete("unknown"))
				.isInstanceOf(NamespaceNotFoundException.class)
				.hasNoCause();

		assertThat(events.ofType(NamespaceEvent.class))
				.isEmpty();
	}

	@Test
	@DisplayName("should retrieve all namespace applications")
	void shouldSearchApplications() {
		final var query = SearchQuery.builder()
				.pageable(PageRequest.of(0, 10, Sort.by("name").ascending()))
				.build();

		assertThat(manager.findApplications(query))
				.isNotNull()
				.hasSize(7)
				.extracting(NamespaceApplication::id, NamespaceApplication::name)
				.containsExactly(
						tuple(EntityId.from(7), "Agent application"),
						tuple(EntityId.from(2), "Konfigyr active app"),
						tuple(EntityId.from(5), "Konfigyr agent app"),
						tuple(EntityId.from(1), "Konfigyr expired app"),
						tuple(EntityId.from(6), "Konfigyr workload app"),
						tuple(EntityId.from(3), "Personal app"),
						tuple(EntityId.from(4), "Shop app")
				);
	}

	@Test
	@DisplayName("should search namespace applications by term")
	void shouldSearchApplicationsByTerm() {
		final var query = SearchQuery.builder()
				.term("active")
				.build();

		assertThat(manager.findApplications(query))
				.isNotNull()
				.hasSize(1)
				.extracting(NamespaceApplication::id)
				.containsExactlyInAnyOrder(EntityId.from(2));
	}

	@Test
	@DisplayName("should search namespace applications by namespace and identifier")
	void shouldSearchApplicationsByNamespaceAndIdentifier() {
		final var query = SearchQuery.builder()
				.criteria(SearchQuery.NAMESPACE, "konfigyr")
				.criteria(NamespaceApplication.ID_CRITERIA, EntityId.from(2))
				.build();

		assertThat(manager.findApplications(query))
				.isNotNull()
				.hasSize(1)
				.extracting(NamespaceApplication::id)
				.containsExactlyInAnyOrder(EntityId.from(2));
	}

	@Test
	@DisplayName("should search namespace applications that are no longer active")
	void shouldSearchExpiredApplications() {
		final var query = SearchQuery.builder()
				.criteria(NamespaceApplication.ACTIVE_CRITERIA, false)
				.build();

		assertThat(manager.findApplications(query))
				.isNotNull()
				.hasSize(1)
				.extracting(NamespaceApplication::id)
				.containsExactlyInAnyOrder(EntityId.from(1));
	}

	@Test
	@DisplayName("should search namespace applications that are currently active")
	void shouldSearchActiveApplications() {
		final var query = SearchQuery.builder()
				.criteria(NamespaceApplication.ACTIVE_CRITERIA, true)
				.build();

		assertThat(manager.findApplications(query))
				.isNotNull()
				.hasSize(6)
				.extracting(NamespaceApplication::id)
				.containsExactlyInAnyOrder(
						EntityId.from(2),
						EntityId.from(3),
						EntityId.from(4),
						EntityId.from(5),
						EntityId.from(6),
						EntityId.from(7)
				);
	}

	@Test
	@DisplayName("should search service account namespace applications that are currently active")
	void shouldSearchActiveApplicationsByType() {
		final var query = SearchQuery.builder()
				.criteria(NamespaceApplication.ACTIVE_CRITERIA, true)
				.criteria(NamespaceApplication.TYPE_CRITERIA, NamespaceClientType.SERVICE_ACCOUNT)
				.build();

		assertThat(manager.findApplications(query))
				.isNotNull()
				.hasSize(3)
				.extracting(NamespaceApplication::id)
				.containsExactlyInAnyOrder(EntityId.from(2), EntityId.from(3), EntityId.from(4));
	}

	@Test
	@DisplayName("should retrieve namespace application")
	void shouldRetrieveApplication() {
		assertThat(manager.getApplication(EntityId.from(1)))
				.isPresent()
				.get(InstanceOfAssertFactories.type(NamespaceApplication.class))
				.returns(EntityId.from(1), NamespaceApplication::id)
				.returns(EntityId.from(2), NamespaceApplication::namespace)
				.returns(NamespaceClientType.SERVICE_ACCOUNT, NamespaceApplication::type)
				.returns("kfg-AQEAAAAAAAAAAgAAAABqJToWfXkWbVML9iZbEPVai4o", NamespaceApplication::clientId)
				.returns(null, NamespaceApplication::clientSecret)
				.returns(OAuthScopes.of(OAuthScope.NAMESPACES), NamespaceApplication::scopes)
				.satisfies(it -> assertThat(it.expiresAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now().minusDays(3), within(1, ChronoUnit.HOURS))
				)
				.satisfies(it -> assertThat(it.createdAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now().minusDays(30), within(1, ChronoUnit.HOURS))
				)
				.satisfies(it -> assertThat(it.updatedAt())
						.isNotNull()
						.isCloseTo(OffsetDateTime.now().minusDays(14), within(1, ChronoUnit.HOURS))
				);
	}

	@Test
	@DisplayName("should fail to retrieve unknown namespace application")
	void shouldRetrieveUnknownNamespaceApplication() {
		assertThat(manager.getApplication(EntityId.from(9999)))
				.isNotNull()
				.isEmpty();
	}

	@Test
	@DisplayName("should retrieve agent application settings from the database")
	void shouldRetrieveAgentApplicationSettings() {
		assertThat(manager.getApplication(EntityId.from(5)))
				.isPresent()
				.get(InstanceOfAssertFactories.type(NamespaceApplication.class))
				.returns(NamespaceClientType.AGENT, NamespaceApplication::type)
				.extracting(NamespaceApplication::settings, InstanceOfAssertFactories.type(NamespaceApplicationSettings.AgentSettings.class))
				.returns(List.of("http://localhost/callback", "http://localhost:56789/callback"), NamespaceApplicationSettings.AgentSettings::redirectUris);
	}

	@Test
	@DisplayName("should retrieve workload application settings from the database")
	void shouldRetrieveWorkloadApplicationSettings() {
		assertThat(manager.getApplication(EntityId.from(6)))
				.isPresent()
				.get(InstanceOfAssertFactories.type(NamespaceApplication.class))
				.returns(NamespaceClientType.WORKLOAD, NamespaceApplication::type)
				.extracting(NamespaceApplication::settings, InstanceOfAssertFactories.type(NamespaceApplicationSettings.WorkloadSettings.class))
				.returns("https://token.actions.githubusercontent.com", NamespaceApplicationSettings.WorkloadSettings::issuerUri)
				.returns(List.of(new ClaimConditionDefinition.Pattern("sub", "repo:konfigyr/*:ref:refs/heads/main")), NamespaceApplicationSettings.WorkloadSettings::conditions);
	}

	@Test
	@Transactional
	@DisplayName("should create namespace application without expiration")
	void shouldCreateApplicationWithoutExpiration(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceApplicationDefinition.builder()
				.namespace(namespace)
				.type(NamespaceClientType.SERVICE_ACCOUNT)
				.name("Test expiring service account application")
				.scopes(OAuthScopes.of(OAuthScope.NAMESPACES))
				.build();

		final var application = manager.createApplication(namespace, definition);

		assertThat(application.id())
				.isNotNull();

		assertThat(application.clientId())
				.isNotBlank()
				.hasSize(47);

		assertThat(application.clientSecret())
				.isNotBlank()
				.hasSize(43);

		assertThat(application)
				.returns(definition.namespace(), NamespaceApplication::namespace)
				.returns(definition.type(), NamespaceApplication::type)
				.returns(definition.name(), NamespaceApplication::name)
				.returns(definition.scopes(), NamespaceApplication::scopes)
				.returns(null, NamespaceApplication::expiresAt);

		assertThat(application.createdAt())
				.isCloseTo(OffsetDateTime.now(), within(1, ChronoUnit.MINUTES));

		assertThat(application.updatedAt())
				.isCloseTo(OffsetDateTime.now(), within(1, ChronoUnit.MINUTES));

		events.assertThat()
				.contains(NamespaceEvent.ApplicationCreated.class)
				.matchingValue(NamespaceEvent::get, namespace)
				.matchingValue(NamespaceEvent.ApplicationCreated::application, application);
	}

	@Test
	@Transactional
	@DisplayName("should create namespace application without client_secret")
	void shouldCreateApplicationWithoutSecret(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceApplicationDefinition.builder()
				.namespace(namespace)
				.type(NamespaceClientType.AGENT)
				.name("Test expiring AI Agent application")
				.scopes(OAuthScopes.of(OAuthScope.NAMESPACES))
				.build();

		final var application = manager.createApplication(namespace, definition);

		assertThat(application.id())
				.isNotNull();

		assertThat(application.clientId())
				.isNotBlank()
				.hasSize(47);

		assertThat(application.clientSecret())
				.isNull();

		assertThat(application)
				.returns(definition.namespace(), NamespaceApplication::namespace)
				.returns(definition.type(), NamespaceApplication::type)
				.returns(definition.name(), NamespaceApplication::name)
				.returns(definition.scopes(), NamespaceApplication::scopes)
				.returns(null, NamespaceApplication::expiresAt);

		assertThat(application.createdAt())
				.isCloseTo(OffsetDateTime.now(), within(1, ChronoUnit.MINUTES));

		assertThat(application.updatedAt())
				.isCloseTo(OffsetDateTime.now(), within(1, ChronoUnit.MINUTES));

		events.assertThat()
				.contains(NamespaceEvent.ApplicationCreated.class)
				.matchingValue(NamespaceEvent::get, namespace)
				.matchingValue(NamespaceEvent.ApplicationCreated::application, application);
	}

	@Test
	@Transactional
	@DisplayName("should create namespace application with expiration")
	void shouldCreateApplicationWithExpiration(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceApplicationDefinition.builder()
				.type(NamespaceClientType.SERVICE_ACCOUNT)
				.namespace(namespace)
				.name("Test OAuth application")
				.scopes(OAuthScopes.of(OAuthScope.NAMESPACES))
				.expiration(OffsetDateTime.now().plusDays(1))
				.build();

		final var application = manager.createApplication(namespace, definition);

		assertThat(application.id())
				.isNotNull();

		assertThat(application.clientId())
				.isNotBlank()
				.hasSize(47);

		assertThat(application.clientSecret())
				.isNotBlank()
				.hasSize(43);

		assertThat(application)
				.returns(definition.namespace(), NamespaceApplication::namespace)
				.returns(definition.type(), NamespaceApplication::type)
				.returns(definition.name(), NamespaceApplication::name)
				.returns(definition.scopes(), NamespaceApplication::scopes);

		assertThat(application.expiresAt())
				.isCloseTo(definition.expiration(), within(10, ChronoUnit.SECONDS));

		assertThat(application.createdAt())
				.isCloseTo(OffsetDateTime.now(), within(1, ChronoUnit.MINUTES));

		assertThat(application.updatedAt())
				.isCloseTo(OffsetDateTime.now(), within(1, ChronoUnit.MINUTES));

		events.assertThat()
				.contains(NamespaceEvent.ApplicationCreated.class)
				.matchingValue(NamespaceEvent::get, namespace)
				.matchingValue(NamespaceEvent.ApplicationCreated::application, application);
	}

	@Test
	@Transactional
	@DisplayName("should create agent application and persist its settings")
	void shouldCreateAgentApplicationWithSettings(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("konfigyr");
		final var settings = new NamespaceApplicationSettings.AgentSettings(
				List.of("http://localhost:8080/callback", "http://127.0.0.1:8080/callback")
		);
		final var definition = NamespaceApplicationDefinition.builder()
				.namespace(namespace)
				.type(NamespaceClientType.AGENT)
				.name("Test AI Agent application with settings")
				.scopes(OAuthScopes.of(OAuthScope.NAMESPACES))
				.settings(settings)
				.build();

		final var application = manager.createApplication(namespace, definition);

		assertThat(application)
				.returns(null, NamespaceApplication::clientSecret)
				.returns(settings, NamespaceApplication::settings);

		assertThat(manager.getApplication(application.id()))
				.isPresent()
				.get(InstanceOfAssertFactories.type(NamespaceApplication.class))
				.returns(settings, NamespaceApplication::settings);

		events.assertThat()
				.contains(NamespaceEvent.ApplicationCreated.class)
				.matchingValue(NamespaceEvent::get, namespace)
				.matchingValue(NamespaceEvent.ApplicationCreated::application, application);
	}

	@Test
	@Transactional
	@DisplayName("should create workload application and persist its settings")
	void shouldCreateWorkloadApplicationWithSettings(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("konfigyr");
		final var settings = new NamespaceApplicationSettings.WorkloadSettings(
				"https://gitlab.example.com",
				List.of(new ClaimConditionDefinition.Pattern("sub", "project_path:konfigyr/api:ref_type:branch:ref:main"))
		);
		final var definition = NamespaceApplicationDefinition.builder()
				.namespace(namespace)
				.type(NamespaceClientType.WORKLOAD)
				.name("Test GitLab CI workload application")
				.scopes(OAuthScopes.of(OAuthScope.NAMESPACES))
				.settings(settings)
				.build();

		final var application = manager.createApplication(namespace, definition);

		assertThat(application)
				.returns(null, NamespaceApplication::clientSecret)
				.returns(settings, NamespaceApplication::settings);

		assertThat(manager.getApplication(application.id()))
				.isPresent()
				.get(InstanceOfAssertFactories.type(NamespaceApplication.class))
				.returns(settings, NamespaceApplication::settings);

		events.assertThat()
				.contains(NamespaceEvent.ApplicationCreated.class)
				.matchingValue(NamespaceEvent::get, namespace)
				.matchingValue(NamespaceEvent.ApplicationCreated::application, application);
	}

	@Test
	@Transactional
	@DisplayName("should update namespace application")
	void shouldUpdateApplication(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceApplicationDefinition.builder()
				.type(NamespaceClientType.SERVICE_ACCOUNT)
				.namespace(namespace)
				.name("Updated OAuth application")
				.scopes(OAuthScopes.of(OAuthScope.PROFILES, OAuthScope.INVITE_MEMBERS))
				.expiration(OffsetDateTime.now().plusDays(2))
				.build();

		final var application = manager.updateApplication(namespace, EntityId.from(3), definition);

		assertThat(application)
				.returns(EntityId.from(3), NamespaceApplication::id)
				.returns(EntityId.from(1), NamespaceApplication::namespace)
				.returns(NamespaceClientType.SERVICE_ACCOUNT, NamespaceApplication::type)
				.returns("Updated OAuth application", NamespaceApplication::name)
				.returns("kfg-AQEAAAAAAAAAAQAAAABqJTlV2OXTvVveqnbXJ21wbPw", NamespaceApplication::clientId)
				.returns(null, NamespaceApplication::clientSecret)
				.returns(OAuthScopes.of(OAuthScope.PROFILES, OAuthScope.INVITE_MEMBERS), NamespaceApplication::scopes);

		assertThat(application.createdAt())
				.isCloseTo(OffsetDateTime.now().minusDays(2), within(1, ChronoUnit.MINUTES));

		assertThat(application.updatedAt())
				.isCloseTo(OffsetDateTime.now(), within(1, ChronoUnit.MINUTES));

		assertThat(application.expiresAt())
				.isCloseTo(definition.expiration(), within(1, ChronoUnit.MINUTES));

		events.assertThat()
				.contains(NamespaceEvent.ApplicationUpdated.class)
				.matchingValue(NamespaceEvent::get, namespace)
				.matchingValue(NamespaceEvent.ApplicationUpdated::application, application);
	}

	@Test
	@Transactional
	@DisplayName("should not create workload application without a condition for the sub claim")
	void shouldNotCreateInvalidWorkloadApplication(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceApplicationDefinition.builder()
				.namespace(namespace)
				.type(NamespaceClientType.WORKLOAD)
				.name("Invalid workload application")
				.scopes(OAuthScopes.of(OAuthScope.NAMESPACES))
				.build();

		assertThatExceptionOfType(BindingResultException.class)
				.isThrownBy(() -> manager.createApplication(namespace, definition))
				.satisfies(ex -> assertThat(ex.getBindingResult().getFieldErrors())
						.singleElement()
						.returns("settings", FieldError::getField)
						.returns(NamespaceApplicationValidator.SETTINGS_REQUIRED, FieldError::getCode));

		assertThat(manager.findApplications(SearchQuery.builder()
				.criteria(SearchQuery.NAMESPACE, namespace.slug())
				.criteria(NamespaceApplication.TYPE_CRITERIA, NamespaceClientType.WORKLOAD)
				.build()).getContent())
				.extracting(NamespaceApplication::name)
				.doesNotContain("Invalid workload application");

		assertThat(events.ofType(NamespaceEvent.class)).isEmpty();
	}

	@Test
	@Transactional
	@DisplayName("should validate application update against the type of the stored application")
	void shouldNotUpdateApplicationAgainstOtherType(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("konfigyr");
		final var settings = new NamespaceApplicationSettings.WorkloadSettings(
				"https://gitlab.example.com",
				List.of(new ClaimConditionDefinition.Pattern("sub", "project_path:konfigyr/.*"))
		);

		// application 5 is an agent, application 6 is a workload that needs a sub condition
		final var agent = NamespaceApplicationDefinition.builder()
				.namespace(namespace)
				.type(NamespaceClientType.WORKLOAD)
				.name("Agent that claims to be a workload")
				.scopes(OAuthScopes.of(OAuthScope.NAMESPACES))
				.settings(settings)
				.build();

		final var workload = NamespaceApplicationDefinition.builder()
				.namespace(namespace)
				.type(NamespaceClientType.AGENT)
				.name("Workload that claims to be an agent")
				.scopes(OAuthScopes.of(OAuthScope.NAMESPACES))
				.settings(new NamespaceApplicationSettings.WorkloadSettings("https://gitlab.example.com", List.of()))
				.build();

		assertThatExceptionOfType(BindingResultException.class)
				.isThrownBy(() -> manager.updateApplication(namespace, EntityId.from(5), agent))
				.satisfies(ex -> assertThat(ex.getBindingResult().getFieldErrors())
						.singleElement()
						.returns(NamespaceApplicationValidator.CONDITIONS_UNSUPPORTED, FieldError::getCode));

		assertThatExceptionOfType(BindingResultException.class)
				.isThrownBy(() -> manager.updateApplication(namespace, EntityId.from(6), workload))
				.satisfies(ex -> assertThat(ex.getBindingResult().getFieldErrors())
						.singleElement()
						.returns(NamespaceApplicationValidator.SUBJECT_CONDITION_REQUIRED, FieldError::getCode));

		assertThat(events.ofType(NamespaceEvent.class)).isEmpty();
	}

	@Test
	@Transactional
	@DisplayName("should not update unknown namespace application")
	void shouldNotUpdateUnknownApplication() {
		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceApplicationDefinition.builder()
				.namespace(namespace)
				.type(NamespaceClientType.SERVICE_ACCOUNT)
				.name("Unknown application")
				.scopes(OAuthScopes.of(OAuthScope.NAMESPACES))
				.build();

		assertThatExceptionOfType(NamespaceApplicationNotFoundException.class)
				.isThrownBy(() -> manager.updateApplication(namespace, EntityId.from(999), definition));
	}

	@Test
	@Transactional
	@DisplayName("should reset namespace application")
	void shouldResetApplication(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("john-doe");
		final var application = manager.resetApplication(namespace, EntityId.from(3));

		assertThat(application)
				.returns(EntityId.from(3), NamespaceApplication::id)
				.returns(EntityId.from(1), NamespaceApplication::namespace)
				.returns(NamespaceClientType.SERVICE_ACCOUNT, NamespaceApplication::type)
				.returns("Personal app", NamespaceApplication::name)
				.returns("kfg-AQEAAAAAAAAAAQAAAABqJTlV2OXTvVveqnbXJ21wbPw", NamespaceApplication::clientId)
				.returns(OAuthScopes.of(OAuthScope.NAMESPACES), NamespaceApplication::scopes)
				.returns(null, NamespaceApplication::expiresAt);

		assertThat(application.clientSecret())
				.isNotBlank()
				.hasSize(43);

		assertThat(application.createdAt())
				.isCloseTo(OffsetDateTime.now().minusDays(2), within(1, ChronoUnit.MINUTES));

		assertThat(application.updatedAt())
				.isCloseTo(OffsetDateTime.now(), within(1, ChronoUnit.MINUTES));

		events.assertThat()
				.contains(NamespaceEvent.ApplicationReset.class)
				.matchingValue(NamespaceEvent::get, namespace)
				.matchingValue(NamespaceEvent.ApplicationReset::application, application);
	}

	@Test
	@DisplayName("should fail to reset unknown namespace application")
	void shouldResetUnknownApplication(AssertablePublishedEvents events) {
		assertThatExceptionOfType(NamespaceApplicationNotFoundException.class)
				.isThrownBy(() -> manager.resetApplication(lookupNamespace("john-doe"), EntityId.from(999)));

		assertThat(events.eventOfTypeWasPublished(NamespaceEvent.class))
				.isFalse();
	}

	@Test
	@DisplayName("should fail to reset application that belongs to different namespace")
	void shouldResetApplicationForDifferentNamespace(AssertablePublishedEvents events) {
		assertThatExceptionOfType(NamespaceApplicationNotFoundException.class)
				.isThrownBy(() -> manager.resetApplication(lookupNamespace("konfigyr"), EntityId.from(3)));

		assertThat(events.eventOfTypeWasPublished(NamespaceEvent.class))
				.isFalse();
	}

	@Test
	@Transactional
	@DisplayName("should delete namespace application")
	void shouldRemoveApplication(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("konfigyr");
		assertThatNoException().isThrownBy(() -> manager.removeApplication(namespace, EntityId.from(1)));

		assertThat(manager.getApplication(EntityId.from(1)))
				.isEmpty();

		events.assertThat()
				.contains(NamespaceEvent.ApplicationRemoved.class)
				.matchingValue(NamespaceEvent::get, namespace)
				.matchingValue(event -> event.application().id(), EntityId.from(1));
	}

	@Test
	@DisplayName("should delete an unknown namespace application")
	void shouldRemoveUnknownApplication(AssertablePublishedEvents events) {
		assertThatExceptionOfType(NamespaceApplicationNotFoundException.class)
				.isThrownBy(() -> manager.removeApplication(lookupNamespace("john-doe"), EntityId.from(999)));

		assertThat(events.eventOfTypeWasPublished(NamespaceEvent.class))
				.isFalse();
	}

	@Test
	@DisplayName("should retrieve all trusted issuers for namespace")
	void shouldFindTrustedIssuers() {
		final var namespace = lookupNamespace("konfigyr");
		final var query = SearchQuery.builder()
				.pageable(PageRequest.of(0, 10, Sort.by("name").ascending()))
				.build();

		assertThat(manager.findTrustedIssuers(namespace, query))
				.isNotNull()
				.hasSize(3)
				.extracting(NamespaceTrustedIssuer::id, NamespaceTrustedIssuer::name)
				.containsExactly(
						tuple(EntityId.from(3), "Disabled issuer"),
						tuple(EntityId.from(1), "Konfigyr CI"),
						tuple(EntityId.from(2), "Konfigyr staging CI")
				);
	}

	@Test
	@DisplayName("should retrieve only active trusted issuers for namespace")
	void shouldFindActiveTrustedIssuers() {
		final var namespace = lookupNamespace("konfigyr");
		final var query = SearchQuery.builder()
				.criteria(NamespaceTrustedIssuer.ACTIVE_CRITERIA, true)
				.build();

		assertThat(manager.findTrustedIssuers(namespace, query))
				.isNotNull()
				.hasSize(2)
				.extracting(NamespaceTrustedIssuer::id)
				.containsExactlyInAnyOrder(EntityId.from(1), EntityId.from(2));
	}

	@Test
	@DisplayName("should retrieve trusted issuers for namespace matching the search term")
	void shouldRetrieveMatchingTrustedIssuers() {
		final var namespace = lookupNamespace("john-doe");
		final var query = SearchQuery.builder()
				.term("john-doe.example")
				.build();

		assertThat(manager.findTrustedIssuers(namespace, query))
				.isNotNull()
				.hasSize(1)
				.extracting(NamespaceTrustedIssuer::id)
				.containsExactlyInAnyOrder(EntityId.from(4));
	}

	@Test
	@DisplayName("should retrieve trusted issuers belonging to the requested namespace only")
	void shouldFindTrustedIssuersForNamespaceOnly() {
		final var namespace = lookupNamespace("john-doe");
		final var query = SearchQuery.builder().build();

		assertThat(manager.findTrustedIssuers(namespace, query))
				.isNotNull()
				.hasSize(1)
				.extracting(NamespaceTrustedIssuer::id)
				.containsExactly(EntityId.from(4));
	}

	@Test
	@DisplayName("should retrieve trusted issuer by entity identifier")
	void shouldGetTrustedIssuer() {
		final var namespace = lookupNamespace("konfigyr");

		assertThat(manager.getTrustedIssuer(namespace, EntityId.from(1)))
				.isPresent()
				.get()
				.returns(EntityId.from(1), NamespaceTrustedIssuer::id)
				.returns(EntityId.from(2), NamespaceTrustedIssuer::namespace)
				.returns("Konfigyr CI", NamespaceTrustedIssuer::name)
				.returns("GitHub Actions for Konfigyr org", NamespaceTrustedIssuer::description)
				.returns("https://ci.konfigyr.com", NamespaceTrustedIssuer::issuerUri)
				.returns("https://ci.konfigyr.com/jwks.json", NamespaceTrustedIssuer::jwksUri)
				.returns(true, NamespaceTrustedIssuer::active)
				.returns(Duration.ofHours(24), NamespaceTrustedIssuer::maxTokenAge)
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("konfigyr-api"))
				.satisfies(it -> assertThat(it.claimConditions())
						.containsExactly(new ClaimConditionDefinition.Value("environment", "production")));
	}

	@Test
	@DisplayName("should return empty when trusted issuer belongs to a different namespace")
	void shouldNotGetTrustedIssuerFromDifferentNamespace() {
		final var namespace = lookupNamespace("konfigyr");

		assertThat(manager.getTrustedIssuer(namespace, EntityId.from(4)))
				.isEmpty();
	}

	@Test
	@DisplayName("should return empty when trusted issuer does not exist")
	void shouldNotGetUnknownTrustedIssuer() {
		final var namespace = lookupNamespace("konfigyr");

		assertThat(manager.getTrustedIssuer(namespace, EntityId.from(9999)))
				.isEmpty();
	}

	@Test
	@Transactional
	@DisplayName("should create trusted issuer for namespace")
	void shouldCreateTrustedIssuer(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceTrustedIssuerDefinition.builder()
				.name("New Jenkins CI")
				.description("Self-hosted Jenkins instance")
				.issuerUri("https://jenkins.konfigyr.com")
				.allowedAudience("konfigyr-api")
				.claimCondition(new ClaimConditionDefinition.Value("environment", "production"))
				.claimCondition(new ClaimConditionDefinition.Composite(CompositeClaimCondition.Operator.ALL, "groups", List.of(
						new ClaimConditionDefinition.Value("groups", "backend"),
						new ClaimConditionDefinition.Value("groups", "platform")
				)))
				.claimCondition(new ClaimConditionDefinition.Pattern("sub", "repo:acme/.*"))
				.maxTokenAge(Duration.ofMinutes(30))
				.allowedAlgorithms(List.of(SignatureAlgorithm.ES384, SignatureAlgorithm.RS256))
				.build();

		final var issuer = manager.createTrustedIssuer(namespace, definition);

		assertThat(issuer.id()).isNotNull();
		assertThat(issuer)
				.returns(namespace.id(), NamespaceTrustedIssuer::namespace)
				.returns("New Jenkins CI", NamespaceTrustedIssuer::name)
				.returns("Self-hosted Jenkins instance", NamespaceTrustedIssuer::description)
				.returns("https://jenkins.konfigyr.com", NamespaceTrustedIssuer::issuerUri)
				.returns(null, NamespaceTrustedIssuer::jwksUri)
				.returns(true, NamespaceTrustedIssuer::active)
				.returns(Duration.ofMinutes(30), NamespaceTrustedIssuer::maxTokenAge)
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("konfigyr-api"))
				.satisfies(it -> assertThat(it.allowedAlgorithms())
						.containsExactlyInAnyOrder(SignatureAlgorithm.RS256, SignatureAlgorithm.ES384))
				.satisfies(it -> assertThat(it.claimConditions()).containsExactly(
						new ClaimConditionDefinition.Value("environment", "production"),
						new ClaimConditionDefinition.Composite(CompositeClaimCondition.Operator.ALL, "groups", List.of(
								new ClaimConditionDefinition.Value("groups", "backend"),
								new ClaimConditionDefinition.Value("groups", "platform")
						)),
						new ClaimConditionDefinition.Pattern("sub", "repo:acme/.*")
				));

		assertThat(issuer.createdAt()).isCloseTo(OffsetDateTime.now(), within(1, ChronoUnit.MINUTES));
		assertThat(issuer.updatedAt()).isCloseTo(OffsetDateTime.now(), within(1, ChronoUnit.MINUTES));

		assertThat(manager.getTrustedIssuer(namespace, issuer.id())).isPresent();

		events.assertThat()
				.contains(NamespaceEvent.TrustedIssuerCreated.class)
				.matchingValue(NamespaceEvent::get, namespace)
				.matchingValue(NamespaceEvent.TrustedIssuerCreated::issuer, issuer);
	}

	@Transactional
	@ParameterizedTest(name = "should not create trusted issuer with issuer URI: {0}")
	@ValueSource(strings = {
			"https://127.0.0.1",
			"https://10.0.0.1",
			"https://169.254.169.254",
			"https://[::1]",
			"https://[fd00::1]",
			"https://[::ffff:127.0.0.1]",
			"https://[::ffff:169.254.169.254]",
			"http://8.8.8.8"
	})
	void shouldNotCreateTrustedIssuerWithNotPermittedIssuerUri(String issuerUri) {
		doCallRealMethod().when(outboundPolicyValidator).validate(any(URI.class));

		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceTrustedIssuerDefinition.builder()
				.name("Internal CI")
				.issuerUri(issuerUri)
				.allowedAudience("konfigyr-api")
				.allowedAlgorithms(List.of(SignatureAlgorithm.RS256))
				.build();

		assertThatExceptionOfType(BindingResultException.class)
				.isThrownBy(() -> manager.createTrustedIssuer(namespace, definition))
				.satisfies(ex -> assertThat(ex.getBindingResult().getFieldErrors())
						.extracting(FieldError::getField, FieldError::getCode)
						.containsExactly(tuple("issuerUri", NamespaceTrustedIssuerValidator.ISSUER_URI_NOT_PERMITTED)));
	}

	@Test
	@Transactional
	@DisplayName("should not create trusted issuer when the issuer URI resolves to an internal address")
	void shouldNotCreateTrustedIssuerWithIssuerUriResolvingToInternalAddress() {
		doCallRealMethod().when(outboundPolicyValidator).validate(any(URI.class));

		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceTrustedIssuerDefinition.builder()
				.name("Localhost CI")
				.issuerUri("https://localhost")
				.allowedAudience("konfigyr-api")
				.allowedAlgorithms(List.of(SignatureAlgorithm.RS256))
				.build();

		assertThatExceptionOfType(BindingResultException.class)
				.isThrownBy(() -> manager.createTrustedIssuer(namespace, definition))
				.satisfies(ex -> assertThat(ex.getBindingResult().getFieldErrors())
						.extracting(FieldError::getField)
						.containsExactly("issuerUri"));
	}

	@Test
	@Transactional
	@DisplayName("should not create trusted issuer with a JWKS URI that is not permitted")
	void shouldNotCreateTrustedIssuerWithNotPermittedJwksUri() {
		doCallRealMethod().when(outboundPolicyValidator).validate(any(URI.class));
		doReturn(true).when(outboundPolicyValidator).validate(URI.create("https://ci.example.com"));

		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceTrustedIssuerDefinition.builder()
				.name("Metadata CI")
				.issuerUri("https://ci.example.com")
				.jwksUri("https://169.254.169.254/latest/meta-data")
				.allowedAudience("konfigyr-api")
				.allowedAlgorithms(List.of(SignatureAlgorithm.RS256))
				.build();

		assertThatExceptionOfType(BindingResultException.class)
				.isThrownBy(() -> manager.createTrustedIssuer(namespace, definition))
				.satisfies(ex -> assertThat(ex.getBindingResult().getFieldErrors())
						.extracting(FieldError::getField, FieldError::getCode)
						.containsExactly(tuple("jwksUri", NamespaceTrustedIssuerValidator.JWKS_URI_NOT_PERMITTED)));
	}

	@Test
	@Transactional
	@DisplayName("should not update trusted issuer with a URI that is not permitted")
	void shouldNotUpdateTrustedIssuerWithNotPermittedUri() {
		doCallRealMethod().when(outboundPolicyValidator).validate(any(URI.class));

		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceTrustedIssuerDefinition.builder()
				.name("Konfigyr CI")
				.issuerUri("https://10.0.0.1")
				.jwksUri("https://[fd00::1]/jwks.json")
				.allowedAudience("konfigyr-api")
				.allowedAlgorithms(List.of(SignatureAlgorithm.RS256))
				.build();

		assertThatExceptionOfType(BindingResultException.class)
				.isThrownBy(() -> manager.updateTrustedIssuer(namespace, EntityId.from(1), definition))
				.satisfies(ex -> assertThat(ex.getBindingResult().getFieldErrors())
						.extracting(FieldError::getField)
						.containsExactlyInAnyOrder("issuerUri", "jwksUri"));

		assertThat(manager.getTrustedIssuer(namespace, EntityId.from(1)))
				.get()
				.returns("https://ci.konfigyr.com", NamespaceTrustedIssuer::issuerUri);
	}

	@Test
	@Transactional
	@DisplayName("should not create trusted issuer when the namespace already trusts the issuer URI")
	void shouldNotCreateDuplicateTrustedIssuer() {
		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceTrustedIssuerDefinition.builder()
				.name("Duplicate CI")
				.issuerUri("https://ci.konfigyr.com")
				.allowedAudience("konfigyr-api")
				.allowedAlgorithms(List.of(SignatureAlgorithm.RS256))
				.build();

		assertThatExceptionOfType(NamespaceTrustedIssuerExistsException.class)
				.isThrownBy(() -> manager.createTrustedIssuer(namespace, definition))
				.withMessageContaining("https://ci.konfigyr.com")
				.withCauseInstanceOf(DuplicateKeyException.class)
				.satisfies(ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
	}

	@Test
	@Transactional
	@DisplayName("should not update trusted issuer to an issuer URI that the namespace already trusts")
	void shouldNotUpdateTrustedIssuerToDuplicateIssuerUri() {
		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceTrustedIssuerDefinition.builder()
				.name("Konfigyr CI updated")
				.issuerUri("https://ci-staging.konfigyr.com")
				.allowedAudience("konfigyr-api")
				.allowedAlgorithms(List.of(SignatureAlgorithm.RS256))
				.build();

		assertThatExceptionOfType(NamespaceTrustedIssuerExistsException.class)
				.isThrownBy(() -> manager.updateTrustedIssuer(namespace, EntityId.from(1), definition))
				.withMessageContaining("https://ci-staging.konfigyr.com")
				.withCauseInstanceOf(DuplicateKeyException.class);
	}

	@Test
	@Transactional
	@DisplayName("should update trusted issuer")
	void shouldUpdateTrustedIssuer(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("konfigyr");
		final var definition = NamespaceTrustedIssuerDefinition.builder()
				.name("Konfigyr CI updated")
				.issuerUri("https://ci.konfigyr.com")
				.jwksUri("https://ci.konfigyr.com/updated-jwks.json")
				.allowedAudience("konfigyr-api")
				.allowedAudience("konfigyr-cli")
				.allowedAlgorithms(List.of(SignatureAlgorithm.ES384))
				.build();

		final var issuer = manager.updateTrustedIssuer(namespace, EntityId.from(1), definition);

		assertThat(issuer)
				.returns(EntityId.from(1), NamespaceTrustedIssuer::id)
				.returns(namespace.id(), NamespaceTrustedIssuer::namespace)
				.returns("Konfigyr CI updated", NamespaceTrustedIssuer::name)
				.returns(null, NamespaceTrustedIssuer::description)
				.returns("https://ci.konfigyr.com", NamespaceTrustedIssuer::issuerUri)
				.returns("https://ci.konfigyr.com/updated-jwks.json", NamespaceTrustedIssuer::jwksUri)
				.returns(null, NamespaceTrustedIssuer::maxTokenAge)
				.satisfies(it -> assertThat(it.allowedAudiences())
						.containsExactlyInAnyOrder("konfigyr-api", "konfigyr-cli"))
				.satisfies(it -> assertThat(it.allowedAlgorithms()).containsExactly(SignatureAlgorithm.ES384))
				.satisfies(it -> assertThat(it.claimConditions()).isEmpty());

		assertThat(issuer.updatedAt()).isCloseTo(OffsetDateTime.now(), within(1, ChronoUnit.MINUTES));

		events.assertThat()
				.contains(NamespaceEvent.TrustedIssuerUpdated.class)
				.matchingValue(NamespaceEvent::get, namespace)
				.matchingValue(NamespaceEvent.TrustedIssuerUpdated::issuer, issuer);
	}

	@Test
	@Transactional
	@DisplayName("should deactivate and reactivate trusted issuer when updating it")
	void shouldUpdateTrustedIssuerActiveState() {
		final var namespace = lookupNamespace("konfigyr");
		final var builder = NamespaceTrustedIssuerDefinition.builder()
				.name("Konfigyr CI")
				.issuerUri("https://ci.konfigyr.com")
				.allowedAudience("konfigyr-api")
				.allowedAlgorithms(List.of(SignatureAlgorithm.RS256));

		assertThat(manager.updateTrustedIssuer(namespace, EntityId.from(1), builder.active(false).build()))
				.returns(false, NamespaceTrustedIssuer::active);

		assertThat(manager.updateTrustedIssuer(namespace, EntityId.from(1), builder.active(true).build()))
				.returns(true, NamespaceTrustedIssuer::active);
	}

	@Test
	@Transactional
	@DisplayName("should keep the active state of the trusted issuer when it is not specified in the update")
	void shouldKeepTrustedIssuerActiveStateWhenNotSpecified() {
		final var namespace = lookupNamespace("konfigyr");
		final var builder = NamespaceTrustedIssuerDefinition.builder()
				.name("Konfigyr CI")
				.issuerUri("https://ci.konfigyr.com")
				.allowedAudience("konfigyr-api")
				.allowedAlgorithms(List.of(SignatureAlgorithm.RS256));

		manager.updateTrustedIssuer(namespace, EntityId.from(1), builder.active(false).build());

		assertThat(manager.updateTrustedIssuer(namespace, EntityId.from(1), builder.active(null).build()))
				.returns(false, NamespaceTrustedIssuer::active);
	}

	@Test
	@DisplayName("should fail to update trusted issuer from a different namespace")
	void shouldNotUpdateTrustedIssuerFromDifferentNamespace(AssertablePublishedEvents events) {
		final var definition = NamespaceTrustedIssuerDefinition.builder()
				.name("Attempt")
				.issuerUri("https://ci.konfigyr.com")
				.allowedAudience("konfigyr-api")
				.allowedAlgorithms(List.of(SignatureAlgorithm.RS256))
				.build();

		assertThatExceptionOfType(NamespaceTrustedIssuerNotFoundException.class)
				.isThrownBy(() -> manager.updateTrustedIssuer(lookupNamespace("john-doe"), EntityId.from(1), definition));

		assertThat(events.eventOfTypeWasPublished(NamespaceEvent.TrustedIssuerUpdated.class)).isFalse();
	}

	@Test
	@DisplayName("should fail to update unknown trusted issuer")
	void shouldNotUpdateUnknownTrustedIssuer(AssertablePublishedEvents events) {
		final var definition = NamespaceTrustedIssuerDefinition.builder()
				.name("Attempt")
				.issuerUri("https://unknown.example.com")
				.allowedAudience("konfigyr-api")
				.allowedAlgorithms(List.of(SignatureAlgorithm.RS256))
				.build();

		assertThatExceptionOfType(NamespaceTrustedIssuerNotFoundException.class)
				.isThrownBy(() -> manager.updateTrustedIssuer(lookupNamespace("konfigyr"), EntityId.from(9999), definition));

		assertThat(events.eventOfTypeWasPublished(NamespaceEvent.TrustedIssuerUpdated.class)).isFalse();
	}

	@Test
	@DisplayName("should fail to build trusted issuer definition without allowed audiences")
	void shouldNotBuildTrustedIssuerDefinitionWithoutAudiences() {
		final var builder = NamespaceTrustedIssuerDefinition.builder()
				.name("Attempt")
				.issuerUri("https://ci.konfigyr.com")
				.allowedAlgorithms(List.of(SignatureAlgorithm.RS256))
				.allowedAudience("  ");

		assertThatIllegalArgumentException()
				.isThrownBy(builder::build)
				.withMessageContaining("allowed audiences must not be empty");
	}

	@Test
	@DisplayName("should fail to build trusted issuer definition without allowed algorithms")
	void shouldNotBuildTrustedIssuerDefinitionWithoutAlgorithms() {
		final var builder = NamespaceTrustedIssuerDefinition.builder()
				.name("Attempt")
				.issuerUri("https://ci.konfigyr.com")
				.allowedAudience("konfigyr-api");

		assertThatIllegalArgumentException()
				.isThrownBy(builder::build)
				.withMessageContaining("allowed algorithms must not be empty");
	}

	@Test
	@DisplayName("should fail to build trusted issuer definition when the allowed algorithms are cleared")
	void shouldNotBuildTrustedIssuerDefinitionWithClearedAlgorithms() {
		final var builder = NamespaceTrustedIssuerDefinition.builder()
				.name("Attempt")
				.issuerUri("https://ci.konfigyr.com")
				.allowedAudience("konfigyr-api")
				.allowedAlgorithms(List.of(SignatureAlgorithm.ES384))
				.allowedAlgorithms(null);

		assertThatIllegalArgumentException()
				.isThrownBy(builder::build)
				.withMessageContaining("allowed algorithms must not be empty");
	}

	@Test
	@DisplayName("should fail to create trusted issuer definition with empty algorithms")
	void shouldNotCreateDefinitionWithoutAlgorithms() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new NamespaceTrustedIssuerDefinition(
						"Attempt", null, "https://ci.konfigyr.com", null, List.of("konfigyr-api"),
						List.of(), null, Set.of(), null
				))
				.withMessageContaining("allowed algorithms must not be empty");
	}

	@Test
	@DisplayName("should fail to build trusted issuer without allowed algorithms")
	void shouldNotBuildTrustedIssuerWithoutAlgorithms() {
		final var builder = NamespaceTrustedIssuer.builder()
				.id(1L)
				.namespace(2L)
				.name("Attempt")
				.issuerUri("https://ci.konfigyr.com")
				.allowedAudience("konfigyr-api")
				.allowedAlgorithms(List.of(SignatureAlgorithm.ES384))
				.allowedAlgorithms(null);

		assertThatIllegalArgumentException()
				.isThrownBy(builder::build)
				.withMessageContaining("allowed algorithms must not be empty");
	}

	@Test
	@DisplayName("should fail to create trusted issuer with empty algorithms")
	void shouldNotCreateTrustedIssuerWithoutAlgorithms() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> new NamespaceTrustedIssuer(
						EntityId.from(1), EntityId.from(2), "Attempt", null, "https://ci.konfigyr.com", null, true,
						List.of("konfigyr-api"), List.of(), null, Set.of(), null, null
				))
				.withMessageContaining("allowed algorithms must not be empty");
	}

	@Test
	@Transactional
	@DisplayName("should delete trusted issuer")
	void shouldRemoveTrustedIssuer(AssertablePublishedEvents events) {
		final var namespace = lookupNamespace("konfigyr");
		assertThatNoException().isThrownBy(() -> manager.removeTrustedIssuer(namespace, EntityId.from(1)));

		assertThat(manager.getTrustedIssuer(namespace, EntityId.from(1))).isEmpty();

		events.assertThat()
				.contains(NamespaceEvent.TrustedIssuerRemoved.class)
				.matchingValue(NamespaceEvent::get, namespace)
				.matchingValue(event -> event.issuer().id(), EntityId.from(1));
	}

	@Test
	@DisplayName("should fail to delete trusted issuer from a different namespace")
	void shouldNotRemoveTrustedIssuerFromDifferentNamespace(AssertablePublishedEvents events) {
		assertThatExceptionOfType(NamespaceTrustedIssuerNotFoundException.class)
				.isThrownBy(() -> manager.removeTrustedIssuer(lookupNamespace("john-doe"), EntityId.from(1)));

		assertThat(events.eventOfTypeWasPublished(NamespaceEvent.TrustedIssuerRemoved.class)).isFalse();
	}

	@Test
	@DisplayName("should fail to delete unknown trusted issuer")
	void shouldNotRemoveUnknownTrustedIssuer(AssertablePublishedEvents events) {
		assertThatExceptionOfType(NamespaceTrustedIssuerNotFoundException.class)
				.isThrownBy(() -> manager.removeTrustedIssuer(lookupNamespace("konfigyr"), EntityId.from(9999)));

		assertThat(events.eventOfTypeWasPublished(NamespaceEvent.TrustedIssuerRemoved.class)).isFalse();
	}

	private Namespace lookupNamespace(String slug) {
		return assertThat(manager.findBySlug(slug))
				.as("Namespace with slug '%s' not found", slug)
				.isPresent()
				.get()
				.actual();
	}

}

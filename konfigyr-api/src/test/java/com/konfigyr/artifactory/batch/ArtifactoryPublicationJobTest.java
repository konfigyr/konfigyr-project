package com.konfigyr.artifactory.batch;

import com.konfigyr.artifactory.*;
import com.konfigyr.artifactory.store.MetadataStore;
import com.konfigyr.io.ByteArray;
import com.konfigyr.test.AbstractIntegrationTest;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.assertj.core.api.ListAssert;
import org.assertj.core.groups.Tuple;
import org.jooq.DSLContext;
import org.junit.jupiter.api.*;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.parameters.InvalidJobParametersException;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.modulith.test.AssertablePublishedEvents;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static com.konfigyr.data.tables.PropertyDefinitions.PROPERTY_DEFINITIONS;
import static com.konfigyr.data.tables.ArtifactVersions.ARTIFACT_VERSIONS;
import static com.konfigyr.data.tables.AuditEvents.AUDIT_EVENTS;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.doReturn;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ArtifactoryPublicationJobTest extends AbstractIntegrationTest {

	@Autowired
	Artifactory artifactory;

	@Autowired
	DSLContext context;

	@Autowired
	JobOperator operator;

	@Autowired
	@Qualifier(ArtifactoryJobNames.PUBLISH_JOB)
	Job job;

	@AfterAll
	static void cleanup(ApplicationContext context) {
		final List<Long> versions = context.getBean(DSLContext.class).deleteFrom(ARTIFACT_VERSIONS)
				.where(ARTIFACT_VERSIONS.ARTIFACT_ID.eq(4L))
				.returning(ARTIFACT_VERSIONS.ID)
				.fetch(ARTIFACT_VERSIONS.ID);

		context.getBean(DSLContext.class).deleteFrom(PROPERTY_DEFINITIONS)
				.where(PROPERTY_DEFINITIONS.ARTIFACT_ID.eq(4L))
				.execute();

		context.getBean(DSLContext.class).deleteFrom(AUDIT_EVENTS)
				.where(AUDIT_EVENTS.ENTITY_ID.in(versions))
				.execute();
	}

	@Test
	@Order(0)
	@DisplayName("should validate if `artifact` job parameter is defined")
	void validateMissingArtifact() {
		assertThatExceptionOfType(InvalidJobParametersException.class)
				.isThrownBy(() -> operator.start(job, jobParametersBuilder().toJobParameters()))
				.withMessageContaining("do not contain required keys: [artifact]");
	}

	@Test
	@Order(1)
	@DisplayName("should fail to execute when versioned artifact does not exist")
	void unknownArtifact(AssertablePublishedEvents events) throws Exception {
		final var coordinates = ArtifactCoordinates.parse("com.konfigyr:konfigyr-unknown:1.0.0");

		mockArtifactMetadata(metadataStore, coordinates);

		final var execution = operator.start(job, jobParametersBuilder()
				.addString("artifact", coordinates.format(), true)
				.toJobParameters()
		);

		assertThat(execution.getExitStatus())
				.returns("FAILED", ExitStatus::getExitCode)
				.extracting(ExitStatus::getExitDescription, InstanceOfAssertFactories.STRING)
				.contains("Can not find artifact version with following coordinates: " + coordinates);

		assertThat(events.eventOfTypeWasPublished(ArtifactoryEvent.class))
				.isFalse();
	}

	@Test
	@Order(2)
	@DisplayName("should fail to execute when metadata resource does not exist")
	void unknownResource(AssertablePublishedEvents events) throws Exception {
		final var coordinates = ArtifactCoordinates.parse("com.konfigyr:konfigyr-licences:1.0.0-RC1");

		createVersionedArtifact(context, coordinates.version().get());

		final var execution = operator.start(job, jobParametersBuilder()
				.addString("artifact", coordinates.format(), true)
				.toJobParameters()
		);

		assertThat(execution.getExitStatus())
				.returns("FAILED", ExitStatus::getExitCode)
				.extracting(ExitStatus::getExitDescription, InstanceOfAssertFactories.STRING)
				.contains("Could not find uploaded artifact property metadata for coordinates: " + coordinates);

		assertThat(artifactory.get(coordinates))
				.isPresent()
				.get()
				.returns(PublicationState.FAILED, VersionedArtifact::state);

		events.assertThat()
				.contains(ArtifactoryEvent.PublicationFailed.class)
				.matchingValue(ArtifactoryEvent.PublicationFailed::coordinates, coordinates);
	}

	@Test
	@Order(3)
	@DisplayName("should process the publication job for 'com.konfigyr:konfigyr-licences:1.0.0'")
	void first(AssertablePublishedEvents events) throws Exception {
		final var coordinates = ArtifactCoordinates.parse("com.konfigyr:konfigyr-licences:1.0.0");

		mockArtifactMetadata(metadataStore, coordinates);
		createVersionedArtifact(context, coordinates.version().get());

		final var execution = operator.start(job, jobParametersBuilder()
				.addString("artifact", coordinates.format(), true)
				.toJobParameters()
		);

		assertThat(execution.getExitStatus())
				.returns("COMPLETED", ExitStatus::getExitCode);

		assertThat(artifactory.get(coordinates))
				.isPresent()
				.get()
				.returns(PublicationState.PUBLISHED, VersionedArtifact::state);

		assertThatProperties(coordinates)
				.hasSize(5)
				.satisfies(containsProperties(
						tuple("konfigyr.licencing.enabled", 1, "1.0.0", "1.0.0"),
						tuple("konfigyr.licencing.types", 1, "1.0.0", "1.0.0"),
						tuple("konfigyr.licencing.licence-duration", 1, "1.0.0", "1.0.0"),
						tuple("konfigyr.licencing.cleanup.enabled", 1, "1.0.0", "1.0.0"),
						tuple("konfigyr.licencing.cleanup.cron", 1, "1.0.0", "1.0.0")
				));

		events.assertThat()
				.contains(ArtifactoryEvent.PublicationCompleted.class)
				.matchingValue(ArtifactoryEvent.PublicationCompleted::coordinates, coordinates);
	}

	@Test
	@Order(4)
	@DisplayName("should process the publication job for 'com.konfigyr:konfigyr-licences:1.0.1'")
	void second(AssertablePublishedEvents events) throws Exception {
		final var coordinates = ArtifactCoordinates.parse("com.konfigyr:konfigyr-licences:1.0.1");

		mockArtifactMetadata(metadataStore, coordinates);
		createVersionedArtifact(context, coordinates.version().get());

		final var execution = operator.start(job, jobParametersBuilder()
				.addString("artifact", coordinates.format(), true)
				.toJobParameters()
		);

		assertThat(execution.getExitStatus())
				.returns("COMPLETED", ExitStatus::getExitCode);

		assertThat(artifactory.get(coordinates))
				.isPresent()
				.get()
				.returns(PublicationState.PUBLISHED, VersionedArtifact::state);

		assertThatProperties(coordinates)
				.hasSize(5)
				.satisfies(containsProperties(
						tuple("konfigyr.licencing.enabled", 2, "1.0.0", "1.0.1"),
						tuple("konfigyr.licencing.types", 1, "1.0.1", "1.0.1"),
						tuple("konfigyr.licencing.licence-duration", 2, "1.0.0", "1.0.1"),
						tuple("konfigyr.licencing.cleanup.enabled", 2, "1.0.0", "1.0.1"),
						tuple("konfigyr.licencing.cleanup.cron", 2, "1.0.0", "1.0.1")
				));

		events.assertThat()
				.contains(ArtifactoryEvent.PublicationCompleted.class)
				.matchingValue(ArtifactoryEvent.PublicationCompleted::coordinates, coordinates);
	}

	@Test
	@Order(4)
	@DisplayName("should process the publication job for 'com.konfigyr:konfigyr-licences:1.0.2'")
	void third(AssertablePublishedEvents events) throws Exception {
		final var coordinates = ArtifactCoordinates.parse("com.konfigyr:konfigyr-licences:1.0.2");

		mockArtifactMetadata(metadataStore, coordinates);
		createVersionedArtifact(context, coordinates.version().get());

		final var execution = operator.start(job, jobParametersBuilder()
				.addString("artifact", coordinates.format(), true)
				.toJobParameters()
		);

		assertThat(execution.getExitStatus())
				.returns("COMPLETED", ExitStatus::getExitCode);

		assertThat(artifactory.get(coordinates))
				.isPresent()
				.get()
				.returns(PublicationState.PUBLISHED, VersionedArtifact::state);

		assertThatProperties(coordinates)
				.hasSize(5)
				.satisfies(containsProperties(
						tuple("konfigyr.licencing.types", 2, "1.0.1", "1.0.2"),
						tuple("konfigyr.licencing.licence-duration", 1, "1.0.2", "1.0.2"),
						tuple("konfigyr.licencing.licence-expiry", 1, "1.0.2", "1.0.2"),
						tuple("konfigyr.licencing.cleanup.enabled", 3, "1.0.0", "1.0.2"),
						tuple("konfigyr.licencing.cleanup.cron", 3, "1.0.0", "1.0.2")
				));

		events.assertThat()
				.contains(ArtifactoryEvent.PublicationCompleted.class)
				.matchingValue(ArtifactoryEvent.PublicationCompleted::coordinates, coordinates);
	}

	ListAssert<PropertyDefinition> assertThatProperties(ArtifactCoordinates coordinates) {
		return assertThat(artifactory.properties(coordinates));
	}

	static Consumer<? super List<? extends PropertyDefinition>> containsProperties(Tuple... tuples) {
		return properties -> assertThat(properties)
				.extracting(
						PropertyDefinition::name,
						PropertyDefinition::occurrences,
						it -> it.firstSeen().get(),
						it -> it.lastSeen().get()
				)
				.containsExactlyInAnyOrder(tuples);
	}

	static void mockArtifactMetadata(MetadataStore store, ArtifactCoordinates coordinates) {
		final var resource = new ClassPathResource("artifact-metadata/%s.json".formatted(coordinates.format()));
		doReturn(Optional.of(resource)).when(store).get(coordinates);
	}

	static void createVersionedArtifact(DSLContext context, String version) {
		context.insertInto(ARTIFACT_VERSIONS)
				.set(ARTIFACT_VERSIONS.ARTIFACT_ID, 4L)
				.set(ARTIFACT_VERSIONS.VERSION, version)
				.set(ARTIFACT_VERSIONS.STATE, PublicationState.PENDING.name())
				.set(ARTIFACT_VERSIONS.CHECKSUM, ByteArray.fromString(version))
				.execute();
	}

	static JobParametersBuilder	jobParametersBuilder() {
		return new JobParametersBuilder();
	}

}

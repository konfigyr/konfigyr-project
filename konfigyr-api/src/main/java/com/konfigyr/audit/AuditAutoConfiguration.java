package com.konfigyr.audit;

import com.konfigyr.entity.EntityId;
import com.konfigyr.feature.FeatureDefinition;
import com.konfigyr.feature.FeatureDefinitionConfigurer;
import com.konfigyr.feature.Features;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.queue.QueueProcessorRegistration;
import com.konfigyr.queue.WorkerQueueAutoConfiguration;
import io.micrometer.observation.ObservationRegistry;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.AutoConfigureBefore;
import org.springframework.boot.jooq.autoconfigure.JooqAutoConfiguration;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ResourceLoader;
import org.springframework.security.jackson.SecurityJacksonModules;
import org.springframework.util.Assert;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;

import java.time.Duration;
import java.util.Collection;

/**
 * Spring autoconfiguration for the Konfigyr audit module.
 * <p>
 * Registers the {@link AuditEventRepository} responsible for storing and retrieving audit events,
 * and the centralized {@link AuditEventListener} that captures domain events from all bounded contexts
 * and persists them as audit entries.
 * <p>
 * It also registers the {@link AuditFeatures audit feature definitions} and the processor that purges the
 * records that are older than the audit retention of a namespace.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@AutoConfiguration
@RequiredArgsConstructor
@AutoConfigureAfter(JooqAutoConfiguration.class)
@AutoConfigureBefore(WorkerQueueAutoConfiguration.class)
public class AuditAutoConfiguration implements FeatureDefinitionConfigurer {

	private final DSLContext context;

	@Override
	public void configure(Collection<FeatureDefinition<?>> definitions) {
		definitions.add(AuditFeatures.AUDIT_RETENTION);
	}

	@Bean
	AuditEventRepository auditEventRepository(ResourceLoader resourceLoader, JsonMapper jsonMapper, MessageSource messageSource) {
		final ClassLoader classLoader = resourceLoader.getClassLoader();
		Assert.notNull(classLoader, "Class loader can not be resolved");

		final BasicPolymorphicTypeValidator.Builder validator = BasicPolymorphicTypeValidator.builder()
				.allowIfSubType(EntityId.class);

		final JsonMapper auditJsonMapper = jsonMapper.rebuild()
				.addModules(SecurityJacksonModules.getModules(classLoader, validator))
				.build();

		return new AuditEventRepository(context, auditJsonMapper, messageSource);
	}

	@Bean
	AuditEventListener.NamespaceResolver auditEventListenerNamespaceResolver() {
		return new AuditEventListener.NamespaceResolver(context);
	}

	@Bean
	AuditEventListener auditEventListener(
			AuditEventListener.NamespaceResolver resolver,
			AuditEventRepository repository,
			ObservationRegistry registry
	) {
		return new AuditEventListener(repository, resolver, registry);
	}

	@Bean
	QueueProcessorRegistration auditRetentionPurgeProcessorRegistration(
			NamespaceManager namespaces,
			AuditEventRepository repository,
			Features features,
			@Value("${konfigyr.audit.retention.purge-batch-size:1000}") int batchSize,
			@Value("${konfigyr.audit.retention.purge-timeout:PT10M}") Duration timeout
	) {
		return new AuditRetentionPurger(namespaces, repository, features, batchSize, timeout)
				.toQueueProcessorRegistration();
	}

}

package com.konfigyr.vault.history;

import com.konfigyr.feature.Features;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.queue.QueueProcessorRegistration;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Spring configuration that registers the {@link ChangeHistoryService}, the {@link ChangeHistoryListener}
 * that records the history and the processor that purges the history that is older than the retention
 * of a namespace.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@RequiredArgsConstructor
@Configuration(proxyBeanMethods = false)
public class ChangeHistoryConfiguration {

	private final DSLContext context;

	@Bean
	ChangeHistoryService changeHistoryService() {
		return new ChangeHistoryService(context);
	}

	@Bean
	ChangeHistoryListener changeHistoryListener(ChangeHistoryService service) {
		return new ChangeHistoryListener(service);
	}

	@Bean
	QueueProcessorRegistration changeHistoryRetentionPurgeProcessorRegistration(
			NamespaceManager namespaces,
			ChangeHistoryService service,
			Features features,
			@Value("${konfigyr.vault.history-retention.purge-batch-size:1000}") int batchSize,
			@Value("${konfigyr.vault.history-retention.purge-timeout:PT10M}") Duration timeout
	) {
		return new ChangeHistoryRetentionPurger(namespaces, service, features, batchSize, timeout)
				.toQueueProcessorRegistration();
	}

}

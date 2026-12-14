package com.konfigyr.kms;

import com.konfigyr.crypto.KeysetStore;
import com.konfigyr.feature.FeatureDefinition;
import com.konfigyr.feature.FeatureDefinitionConfigurer;
import com.konfigyr.feature.Features;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;

import java.util.Collection;

@AutoConfiguration
@RequiredArgsConstructor
public class KeysetManagerAutoConfiguration implements FeatureDefinitionConfigurer {

	private final DSLContext context;

	@Override
	public void configure(Collection<FeatureDefinition<?>> definitions) {
		definitions.add(KmsFeatures.KEYSETS_COUNT);
	}

	@Bean
	@ConditionalOnMissingBean(KeysetManager.class)
	KeysetManager defaultKeysetManager(ApplicationEventPublisher eventPublisher, Features features, KeysetStore keysetStore) {
		return new DefaultKeysetManager(context, features, keysetStore, eventPublisher);
	}

}

package com.konfigyr.vault;

import com.konfigyr.crypto.KeysetOperationsFactory;
import com.konfigyr.feature.FeatureDefinition;
import com.konfigyr.feature.FeatureDefinitionConfigurer;
import com.konfigyr.feature.Features;
import com.konfigyr.namespace.NamespaceManager;
import com.konfigyr.namespace.Services;
import com.konfigyr.vault.changes.ChangeRequestManager;
import com.konfigyr.vault.state.StateRepositoryFactory;
import com.konfigyr.vault.state.VaultStateManager;
import com.konfigyr.vault.state.StateRepositoryEventListener;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.health.autoconfigure.contributor.ConditionalOnEnabledHealthIndicator;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;

import java.util.Collection;

@AutoConfiguration
@RequiredArgsConstructor
@EnableConfigurationProperties(VaultProperties.class)
public class VaultAutoConfiguration implements FeatureDefinitionConfigurer {

	private final DSLContext context;
	private final VaultProperties properties;
	private final ApplicationEventPublisher applicationEventPublisher;

	@Override
	public void configure(Collection<FeatureDefinition<?>> definitions) {
		definitions.add(VaultFeatures.CHANGE_HISTORY_RETENTION);
		definitions.add(VaultFeatures.PROFILES_COUNT);
	}

	@Bean
	@ConditionalOnMissingBean
	ProfileManager defaultProfileManager(Features features, NamespaceManager namespaces) {
		return new DefaultProfileManager(context, applicationEventPublisher, features, namespaces);
	}

	@Bean
	VaultStateManager vaultStateManager(
			ObjectProvider<VaultExtension> extensions,
			ChangeRequestManager changeRequestManager,
			KeysetOperationsFactory keysetOperationsFactory
	) {
		return new VaultStateManager(VaultExtension.compose(extensions), properties.getRepositoryDirectory(),
				changeRequestManager, keysetOperationsFactory);
	}

	@Bean
	StateRepositoryEventListener stateRepositoryEventListener(Services services, StateRepositoryFactory factory) {
		return new StateRepositoryEventListener(services, factory);
	}

	@Bean
	@ConditionalOnEnabledHealthIndicator("git")
	HealthIndicator gitRepositoryHealthIndicator() {
		return new GitRepositoryHealthIndicator(properties.getRepositoryDirectory());
	}

}

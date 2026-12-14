package com.konfigyr.dashboard;

import com.konfigyr.feature.Features;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.jooq.autoconfigure.JooqAutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Spring autoconfiguration for the Konfigyr dashboard module.
 * <p>
 * Registers the {@link Dashboards} that compute the {@link DashboardSummary} of a namespace.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@AutoConfiguration
@RequiredArgsConstructor
@AutoConfigureAfter(JooqAutoConfiguration.class)
public class DashboardAutoConfiguration {

	private final DSLContext context;

	@Bean
	Dashboards dashboards(Features features) {
		return new Dashboards(context, features);
	}

}

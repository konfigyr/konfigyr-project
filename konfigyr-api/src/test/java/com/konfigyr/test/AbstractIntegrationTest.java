package com.konfigyr.test;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.konfigyr.artifactory.store.MetadataStore;
import com.konfigyr.feature.Features;
import com.konfigyr.http.OutboundPolicyValidator;
import com.konfigyr.mail.Mailer;
import com.konfigyr.test.observation.TestObservations;
import com.konfigyr.test.smtp.TestSmtpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.modulith.test.PublishedEventsExtension;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.wiremock.spring.EnableWireMock;
import org.wiremock.spring.InjectWireMock;

import java.net.URI;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;

/**
 * Abstract test class for integration tests that would start the application with the {@link TestProfile test}
 * Spring active profile and register the needed {@link TestContainers service test containers}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@TestProfile
@SpringBootTest
@EnableWireMock
@TestSmtpServer
@TestObservations
@ImportTestcontainers(TestContainers.class)
@ExtendWith(PublishedEventsExtension.class)
@ContextConfiguration(initializers = TemporaryDirectoryContextInitializer.class)
public abstract class AbstractIntegrationTest {

	/**
	 * The {@link WireMockServer} instance that is created by the {@link EnableWireMock} annotation.
	 */
	@InjectWireMock
	protected static WireMockServer wiremock;

	/**
	 * The {@link Features} Bean that is being {@link org.mockito.Spy spied} upon by Mockito
	 * to mock various feature testing scenarios.
	 */
	@MockitoSpyBean
	protected Features features;

	/**
	 * The {@link MetadataStore} Bean that is being {@link org.mockito.Spy spied} upon by Mockito
	 * to mock various feature testing scenarios. The default Store Bean is using the temporary
	 * directory created by the {@link TemporaryDirectoryContextInitializer}
	 */
	@MockitoSpyBean
	protected MetadataStore metadataStore;

	/**
	 * The {@link Mailer} Bean that is being {@link org.mockito.Spy spied} upon by Mockito
	 * to intercept and inspect {@link com.konfigyr.mail.Mail Mail messages}.
	 */
	@MockitoSpyBean
	protected Mailer mailer;

	/**
	 * The {@link OutboundPolicyValidator} Bean that is being {@link org.mockito.Spy spied} upon by Mockito.
	 * <p>
	 * The validator resolves the host names of the URIs that it validates, which would make the tests depend
	 * on the network. By default, every URI is permitted, tests that need the actual policies should use
	 * {@link org.mockito.Mockito#doCallRealMethod()} with URIs that don't need to be resolved, like IP addresses.
	 */
	@MockitoSpyBean
	protected OutboundPolicyValidator outboundPolicyValidator;

	@BeforeEach
	void permitOutboundUris() {
		doReturn(true).when(outboundPolicyValidator).validate(any(URI.class));
	}

}

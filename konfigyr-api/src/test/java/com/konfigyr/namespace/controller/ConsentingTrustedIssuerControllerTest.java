package com.konfigyr.namespace.controller;

import com.konfigyr.entity.EntityId;
import com.konfigyr.namespace.Namespace;
import com.konfigyr.namespace.NamespaceEvent;
import com.konfigyr.namespace.NamespaceTrustedIssuer;
import com.konfigyr.namespace.preset.ConsentingTrustedIssuerPreset;
import com.konfigyr.namespace.preset.TrustedIssuerConsent;
import com.konfigyr.namespace.preset.TrustedIssuerPresets;
import com.konfigyr.security.OAuthScope;
import com.konfigyr.test.AbstractControllerTest;
import com.konfigyr.test.TestPrincipals;
import com.konfigyr.token.TokenStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.modulith.test.AssertablePublishedEvents;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.log;

@Transactional
class ConsentingTrustedIssuerControllerTest extends AbstractControllerTest {

	static final String TENANT = "5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41";

	@Autowired
	TokenStore tokens;

	@Autowired
	TrustedIssuerPresets presets;

	@Test
	@DisplayName("should start the consent flow of a consenting preset")
	void startConsent() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}/consent", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Azure production\"}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.bodyJson()
				.extractingPath("$.consentUri")
				.asString()
				.startsWith("https://login.microsoftonline.com/organizations/adminconsent?client_id=b7f2c1d4-3a5e-4c68-9d10-27e8a4f0b913")
				.contains("redirect_uri=http://localhost/azure/consent")
				.contains("&state=");
	}

	@Test
	@DisplayName("should not start the consent flow of a preset without consent")
	void startConsentForPresetWithoutConsent() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}/consent", "konfigyr", "github")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"GitHub\"}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	@DisplayName("should not start the consent flow without a valid name")
	void startConsentWithoutName() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}/consent", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Az\"}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	@DisplayName("should not start the consent flow when user is not a namespace admin")
	void startConsentWithoutAdminRole() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}/consent", "konfigyr", "azure")
				.with(authentication(TestPrincipals.jane(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Azure production\"}")
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden());
	}

	@Test
	@DisplayName("should not start the consent flow without the write scope")
	void startConsentWithoutScope() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}/consent", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Azure production\"}")
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden(OAuthScope.WRITE_NAMESPACES));
	}

	@Test
	@DisplayName("should create an active trusted issuer when the consent is completed")
	void completeConsent(AssertablePublishedEvents events) throws Exception {
		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback(start(), "\"tenant\":\"" + TENANT + "\",\"admin_consent\":\"True\""))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.CREATED)
				.bodyJson()
				.convertTo(ConsentingTrustedIssuerController.ConsentCompleted.class)
				.returns("konfigyr", ConsentingTrustedIssuerController.ConsentCompleted::namespace)
				.satisfies(it -> assertThat(it.issuer())
						.returns(EntityId.from(2), NamespaceTrustedIssuer::namespace)
						.returns("Azure production", NamespaceTrustedIssuer::name)
						.returns("https://login.microsoftonline.com/" + TENANT + "/v2.0", NamespaceTrustedIssuer::issuerUri)
						.returns(true, NamespaceTrustedIssuer::active)
				);

		assertThat(events)
				.contains(NamespaceEvent.TrustedIssuerCreated.class)
				.matching(event -> "Azure production".equals(event.issuer().name()));
	}

	@Test
	@DisplayName("should reject a consent state that was already used")
	void completeConsentWithReusedState() throws Exception {
		final String state = start();

		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback(state, "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.hasStatus(HttpStatus.CREATED);

		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback(state, "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST)
				.satisfies(problemDetailFor(HttpStatus.BAD_REQUEST, problem -> problem
						.hasDetailContaining("state is invalid, expired or already used")
				));
	}

	@Test
	@DisplayName("should reject an unknown consent state")
	void completeConsentWithInvalidState() {
		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback("invalid-state", "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST)
				.satisfies(problemDetailFor(HttpStatus.BAD_REQUEST, problem -> problem
						.hasDetailContaining("state is invalid, expired or already used")
				));
	}

	@Test
	@DisplayName("should reject a consent that failed at the provider")
	void completeConsentWithError() throws Exception {
		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback(start(), "\"error\":\"access_denied\""))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST)
				.satisfies(problemDetailFor(HttpStatus.BAD_REQUEST, problem -> problem
						.hasDetailContaining("Microsoft Entra ID returned error access_denied")
				));
	}

	@Test
	@DisplayName("should reject a consent that is completed by a different account")
	void completeConsentWithDifferentAccount() throws Exception {
		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.jane(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback(start(), "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST)
				.satisfies(problemDetailFor(HttpStatus.BAD_REQUEST, problem -> problem
						.hasDetailContaining("started by a different account")
				));
	}

	@Test
	@DisplayName("should keep the consent state usable when another account attempts to complete it")
	void completeConsentAfterDifferentAccountAttempt() throws Exception {
		final String state = start();

		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.jane(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback(state, "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.hasStatus(HttpStatus.BAD_REQUEST);

		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback(state, "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.CREATED);
	}

	@Test
	@DisplayName("should reject a consent state with a payload that does not belong to the preset")
	void completeConsentWithForeignPayload() {
		final String state = issue(new TestConsent(EntityId.from(2), EntityId.from(1), "Azure"));

		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback(state, "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST)
				.satisfies(problemDetailFor(HttpStatus.BAD_REQUEST, problem -> problem
						.hasDetailContaining("state is invalid, expired or already used")
				));
	}

	@Test
	@DisplayName("should reject a consent of an account that is not a namespace admin")
	void completeConsentWithoutAdminRole() {
		final String state = issue(consent(2L, "konfigyr", EntityId.from(2)));

		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.jane(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback(state, "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden());
	}

	@Test
	@DisplayName("should reject a consent for a namespace that no longer exists")
	void completeConsentForUnknownNamespace() {
		final String state = issue(consent(9999L, "unknown", EntityId.from(1)));

		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback(state, "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	@DisplayName("should reject a consent for a tenant that already has a trusted issuer in the namespace")
	void completeConsentForDuplicateTenant() throws Exception {
		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback(start(), "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.hasStatus(HttpStatus.CREATED);

		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback(start(), "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	@DisplayName("should reject a consent without parameters")
	void completeConsentWithoutParameters() {
		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"state\":\"state\"}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	@DisplayName("should not complete the consent of a preset without consent")
	void completeConsentForPresetWithoutConsent() {
		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "github")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback("state", "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	@DisplayName("should not complete the consent for an OAuth client")
	void completeConsentWithOAuthClient() {
		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.application("kfg-client"), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback("state", "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden());
	}

	@Test
	@DisplayName("should not complete the consent without the write scope")
	void completeConsentWithoutScope() {
		mvc.post().uri("/trusted-issuers/presets/{preset}/consent", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(callback("state", "\"tenant\":\"" + TENANT + "\""))
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden(OAuthScope.WRITE_NAMESPACES));
	}

	TrustedIssuerConsent consent(long namespace, String slug, EntityId account) {
		final ConsentingTrustedIssuerPreset<?, ?> preset = (ConsentingTrustedIssuerPreset<?, ?>) presets.get("azure");
		return preset.prepare(Namespace.builder().id(namespace).slug(slug).name(slug).build(), account, "Azure");
	}

	String issue(TrustedIssuerConsent consent) {
		return tokens.issue(builder -> builder
				.type("trusted-issuer-consent:azure")
				.value(consent)
				.expiry(ConsentingTrustedIssuerController.EXPIRY)
		);
	}

	static String start() throws Exception {
		final String body = mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}/consent", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Azure production\"}")
				.exchange()
				.getResponse()
				.getContentAsString();

		return UriComponentsBuilder.fromUriString(JsonMapper.shared().readTree(body).get("consentUri").asString())
				.build()
				.getQueryParams()
				.getFirst("state");
	}

	static String callback(String state, String parameters) {
		return "{\"state\":\"" + state + "\",\"parameters\":{" + parameters + "}}";
	}

	record TestConsent(EntityId namespace, EntityId account, String name) implements TrustedIssuerConsent {
	}

}

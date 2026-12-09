package com.konfigyr.namespace.controller;

import com.konfigyr.entity.EntityId;
import com.konfigyr.hateoas.Link;
import com.konfigyr.hateoas.LinkRelation;
import com.konfigyr.hateoas.PagedModel;
import com.konfigyr.namespace.NamespaceTrustedIssuer;
import com.konfigyr.namespace.NamespaceTrustedIssuerExistsException;
import com.konfigyr.namespace.NamespaceTrustedIssuerNotFoundException;
import com.konfigyr.namespace.preset.TrustedIssuerPreset;
import com.konfigyr.namespace.preset.TrustedIssuerPresetInputException;
import com.konfigyr.namespace.preset.TrustedIssuerPresetNotFoundException;
import com.konfigyr.security.OAuthScope;
import com.konfigyr.security.CompositeClaimCondition;
import com.konfigyr.security.ClaimConditionDefinition;
import com.konfigyr.test.AbstractControllerTest;
import com.konfigyr.test.TestPrincipals;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.log;

public class TrustedIssuersControllerTest extends AbstractControllerTest {

	@Test
	@DisplayName("should retrieve trusted issuers for namespace")
	void listTrustedIssuers() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
				.bodyJson()
				.convertTo(pagedModel(NamespaceTrustedIssuer.class))
				.satisfies(it -> assertThat(it.getContent())
						.hasSize(3)
						.satisfiesExactly(
								issuer -> assertThat(issuer)
										.returns(EntityId.from(1L), NamespaceTrustedIssuer::id)
										.returns(EntityId.from(2L), NamespaceTrustedIssuer::namespace)
										.returns("Konfigyr CI", NamespaceTrustedIssuer::name)
										.returns("GitHub Actions for Konfigyr org", NamespaceTrustedIssuer::description)
										.returns("https://ci.konfigyr.com", NamespaceTrustedIssuer::issuerUri)
										.returns("https://ci.konfigyr.com/jwks.json", NamespaceTrustedIssuer::jwksUri)
										.returns(true, NamespaceTrustedIssuer::active)
										.satisfies(i -> assertThat(i.allowedAudiences()).containsExactly("konfigyr-api"))
										.satisfies(i -> assertThat(i.claimConditions()).containsExactly(new ClaimConditionDefinition.Value("environment", "production"))),
								issuer -> assertThat(issuer)
										.returns(EntityId.from(2L), NamespaceTrustedIssuer::id)
										.returns(EntityId.from(2L), NamespaceTrustedIssuer::namespace)
										.returns("Konfigyr staging CI", NamespaceTrustedIssuer::name)
										.returns(null, NamespaceTrustedIssuer::description)
										.returns("https://ci-staging.konfigyr.com", NamespaceTrustedIssuer::issuerUri)
										.returns(null, NamespaceTrustedIssuer::jwksUri)
										.returns(true, NamespaceTrustedIssuer::active)
										.satisfies(i -> assertThat(i.allowedAudiences()).isEmpty())
										.satisfies(i -> assertThat(i.claimConditions()).isEmpty()),
								issuer -> assertThat(issuer)
										.returns(EntityId.from(3L), NamespaceTrustedIssuer::id)
										.returns(EntityId.from(2L), NamespaceTrustedIssuer::namespace)
										.returns("Disabled issuer", NamespaceTrustedIssuer::name)
										.returns(false, NamespaceTrustedIssuer::active)
						)
				)
				.satisfies(it -> assertThat(it.getMetadata())
						.returns(20L, PagedModel.PageMetadata::size)
						.returns(1L, PagedModel.PageMetadata::number)
						.returns(3L, PagedModel.PageMetadata::totalElements)
						.returns(1L, PagedModel.PageMetadata::totalPages)
				)
				.satisfies(it -> assertThat(it.getLinks())
						.hasSize(2)
						.containsExactly(
								Link.of("http://localhost?page=1", LinkRelation.FIRST),
								Link.of("http://localhost?page=1", LinkRelation.LAST)
						)
				);
	}

	@Test
	@DisplayName("should retrieve only active trusted issuers for namespace")
	void listActiveTrustedIssuers() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.queryParam("active", "true")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.bodyJson()
				.convertTo(pagedModel(NamespaceTrustedIssuer.class))
				.satisfies(it -> assertThat(it.getContent())
						.hasSize(2)
						.allSatisfy(issuer -> assertThat(issuer.active()).isTrue())
				);
	}

	@Test
	@DisplayName("should retrieve trusted issuer by ID")
	void getTrustedIssuer() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(1).serialize())
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
				.bodyJson()
				.convertTo(NamespaceTrustedIssuer.class)
				.returns(EntityId.from(1L), NamespaceTrustedIssuer::id)
				.returns(EntityId.from(2L), NamespaceTrustedIssuer::namespace)
				.returns("Konfigyr CI", NamespaceTrustedIssuer::name)
				.returns("https://ci.konfigyr.com", NamespaceTrustedIssuer::issuerUri)
				.returns("https://ci.konfigyr.com/jwks.json", NamespaceTrustedIssuer::jwksUri)
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("konfigyr-api"))
				.satisfies(it -> assertThat(it.allowedAlgorithms())
						.containsExactlyInAnyOrder(SignatureAlgorithm.RS256, SignatureAlgorithm.ES384))
				.satisfies(it -> assertThat(it.claimConditions()).containsExactly(new ClaimConditionDefinition.Value("environment", "production")));
	}

	@Test
	@DisplayName("should not retrieve unknown trusted issuer")
	void getUnknownTrustedIssuer() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(9999).serialize())
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(trustedIssuerNotFound(9999));
	}

	@Test
	@DisplayName("should not retrieve trusted issuer belonging to a different namespace")
	void getTrustedIssuerFromDifferentNamespace() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(4).serialize())
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(trustedIssuerNotFound(4));
	}

	@Test
	@DisplayName("should not retrieve trusted issuers without namespaces:read scope")
	void listTrustedIssuersWithoutScope() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.john()))
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden(OAuthScope.READ_NAMESPACES));
	}

	@Test
	@DisplayName("should not retrieve trusted issuers when user is not a namespace admin")
	void listTrustedIssuersWithoutAdminRole() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.jane(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden());
	}

	@Test
	@Transactional
	@DisplayName("should create trusted issuer for namespace")
	void createTrustedIssuer() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"New CI\",\"issuerUri\":\"https://new-ci.example.com\",\"allowedAudiences\":[\"konfigyr-api\"],\"maxTokenAge\":\"PT12H\"}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.CREATED)
				.hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
				.bodyJson()
				.convertTo(NamespaceTrustedIssuer.class)
				.returns(EntityId.from(2L), NamespaceTrustedIssuer::namespace)
				.returns("New CI", NamespaceTrustedIssuer::name)
				.returns("https://new-ci.example.com", NamespaceTrustedIssuer::issuerUri)
				.returns(null, NamespaceTrustedIssuer::jwksUri)
				.returns(true, NamespaceTrustedIssuer::active)
				.returns(Duration.ofHours(12), NamespaceTrustedIssuer::maxTokenAge)
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("konfigyr-api"))
				.satisfies(it -> assertThat(it.allowedAlgorithms()).containsExactly(SignatureAlgorithm.RS256))
				.satisfies(it -> assertThat(it.claimConditions()).isEmpty())
				.satisfies(it -> assertThat(it.createdAt())
						.isCloseTo(OffsetDateTime.now(), within(5, ChronoUnit.MINUTES))
				);
	}

	@Test
	@Transactional
	@DisplayName("should fail to create trusted issuer with URIs that are not permitted")
	void createTrustedIssuerWithNotPermittedUris() {
		doCallRealMethod().when(outboundPolicyValidator).validate(any(URI.class));

		mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"Internal CI\",\"issuerUri\":\"https://169.254.169.254\",\"jwksUri\":\"http://8.8.8.8/jwks.json\",\"allowedAudiences\":[\"konfigyr-api\"]}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST)
				.satisfies(problemDetailFor(HttpStatus.BAD_REQUEST, problem -> problem
						.hasTitleContaining("Invalid")
						.hasPropertySatisfying("errors", errors -> assertThat(errors)
								.isNotNull()
								.isInstanceOf(Collection.class)
								.asInstanceOf(InstanceOfAssertFactories.collection(Map.class))
								.extracting("pointer")
								.containsExactlyInAnyOrder("issuerUri", "jwksUri")
						)
				));
	}

	@Test
	@Transactional
	@DisplayName("should fail to create trusted issuer for namespace with invalid payload")
	void createTrustedIssuerWithInvalidData() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"allowedAlgorithms\":[\"RS256\"],\"issuerUri\":\"issuer\",\"jwksUri\":\"jwks\",\"allowedAudiences\":[\" \"]}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST)
				.satisfies(problemDetailFor(HttpStatus.BAD_REQUEST, problem -> problem
						.hasTitleContaining("Invalid")
						.hasDetailContaining("invalid request data")
						.hasPropertySatisfying("errors", errors -> assertThat(errors)
								.isNotNull()
								.isInstanceOf(Collection.class)
								.asInstanceOf(InstanceOfAssertFactories.collection(Map.class))
								.extracting("pointer")
								.containsExactlyInAnyOrder("name", "issuerUri", "jwksUri", "allowedAudiences[0]")
						)
				));
	}

	@Test
	@Transactional
	@DisplayName("should fail to create trusted issuer with a non-positive maximum token age")
	void createTrustedIssuerWithInvalidMaxTokenAge() {
		assertAudiencesRejected(mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr"),
				"{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"New CI\",\"issuerUri\":\"https://new-ci.example.com\",\"allowedAudiences\":[\"konfigyr-api\"],\"maxTokenAge\":\"PT0S\"}",
				"maxTokenAge");
	}

	@Test
	@Transactional
	@DisplayName("should fail to create trusted issuer with a maximum token age above 24 hours")
	void createTrustedIssuerWithTooLongMaxTokenAge() {
		assertAudiencesRejected(mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr"),
				"{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"New CI\",\"issuerUri\":\"https://new-ci.example.com\",\"allowedAudiences\":[\"konfigyr-api\"],\"maxTokenAge\":\"PT25H\"}",
				"maxTokenAge");
	}

	@Test
	@Transactional
	@DisplayName("should create trusted issuer that allows several signature algorithms")
	void createTrustedIssuerWithAlgorithms() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"AWS CI\",\"issuerUri\":\"https://aws-ci.example.com\",\"allowedAudiences\":[\"konfigyr-api\"],\"allowedAlgorithms\":[\"ES384\",\"RS256\"]}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.CREATED)
				.bodyJson()
				.convertTo(NamespaceTrustedIssuer.class)
				.satisfies(it -> assertThat(it.allowedAlgorithms())
						.containsExactlyInAnyOrder(SignatureAlgorithm.ES384, SignatureAlgorithm.RS256));
	}

	@Test
	@Transactional
	@DisplayName("should fail to create trusted issuer with empty signature algorithms")
	void createTrustedIssuerWithEmptyAlgorithms() {
		assertAudiencesRejected(mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr"),
				"{\"name\":\"New CI\",\"issuerUri\":\"https://new-ci.example.com\",\"allowedAudiences\":[\"konfigyr-api\"],\"allowedAlgorithms\":[]}",
				"allowedAlgorithms");
	}

	@ParameterizedTest
	@ValueSource(strings = { "none", "HS256", "HS512", "EdDSA", "ES999", "rs256", "" })
	@Transactional
	@DisplayName("should fail to create trusted issuer with unsupported signature algorithms")
	void createTrustedIssuerWithUnsupportedAlgorithm(String algorithm) {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"New CI\",\"issuerUri\":\"https://new-ci.example.com\",\"allowedAudiences\":[\"konfigyr-api\"],\"allowedAlgorithms\":[\"" + algorithm + "\"]}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	@Transactional
	@DisplayName("should fail to update trusted issuer with an unsupported signature algorithm")
	void updateTrustedIssuerWithUnsupportedAlgorithm() {
		mvc.put().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(1).serialize())
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Konfigyr CI\",\"issuerUri\":\"https://ci.konfigyr.com\",\"allowedAudiences\":[\"konfigyr-api\"],\"allowedAlgorithms\":[\"HS256\"]}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	@Transactional
	@DisplayName("should fail to create trusted issuer without signature algorithms")
	void createTrustedIssuerWithoutAlgorithms() {
		assertAudiencesRejected(mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr"),
				"{\"name\":\"New CI\",\"issuerUri\":\"https://new-ci.example.com\",\"allowedAudiences\":[\"konfigyr-api\"]}",
				"allowedAlgorithms");
	}

	@Test
	@Transactional
	@DisplayName("should fail to update trusted issuer without signature algorithms")
	void updateTrustedIssuerWithoutAlgorithms() {
		assertAudiencesRejected(mvc.put().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(1).serialize()),
				"{\"name\":\"Konfigyr CI\",\"issuerUri\":\"https://ci.konfigyr.com\",\"allowedAudiences\":[\"konfigyr-api\"]}",
				"allowedAlgorithms");
	}

	@Test
	@Transactional
	@DisplayName("should fail to create trusted issuer with a null signature algorithm")
	void createTrustedIssuerWithNullAlgorithm() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"New CI\",\"issuerUri\":\"https://new-ci.example.com\",\"allowedAudiences\":[\"konfigyr-api\"],\"allowedAlgorithms\":[null]}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	@Transactional
	@DisplayName("should fail to create trusted issuer without allowed audiences")
	void createTrustedIssuerWithoutAudiences() {
		assertAudiencesRejected(mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr"),
				"{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"No audience\",\"issuerUri\":\"https://x.example.com\"}", "allowedAudiences");
	}

	@Test
	@Transactional
	@DisplayName("should fail to create trusted issuer with empty allowed audiences")
	void createTrustedIssuerWithEmptyAudiences() {
		assertAudiencesRejected(mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr"),
				"{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"No audience\",\"issuerUri\":\"https://x.example.com\",\"allowedAudiences\":[]}",
				"allowedAudiences");
	}

	@Test
	@Transactional
	@DisplayName("should fail to create trusted issuer with blank allowed audiences")
	void createTrustedIssuerWithBlankAudiences() {
		assertAudiencesRejected(mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr"),
				"{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"Blank audience\",\"issuerUri\":\"https://x.example.com\",\"allowedAudiences\":[\"\", \"  \"]}",
				"allowedAudiences[0]", "allowedAudiences[1]");
	}

	@Test
	@Transactional
	@DisplayName("should fail to update trusted issuer with blank allowed audiences")
	void updateTrustedIssuerWithBlankAudiences() {
		assertAudiencesRejected(
				mvc.put().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(1).serialize()),
				"{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"Konfigyr CI\",\"issuerUri\":\"https://ci.konfigyr.com\",\"allowedAudiences\":[\" \"]}",
				"allowedAudiences[0]");
	}

	@Test
	@Transactional
	@DisplayName("should fail to update trusted issuer when all allowed audiences are removed")
	void updateTrustedIssuerWithoutAudiences() {
		assertAudiencesRejected(
				mvc.put().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(1).serialize()),
				"{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"Konfigyr CI\",\"issuerUri\":\"https://ci.konfigyr.com\",\"allowedAudiences\":[]}",
				"allowedAudiences");
	}

	@Test
	@DisplayName("should not create trusted issuer when user is not a namespace admin")
	void createTrustedIssuerWithoutAdminRole() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.jane(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"Not an admin\",\"issuerUri\":\"https://x.example.com\",\"allowedAudiences\":[\"konfigyr-api\"]}")
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden());
	}

	@ParameterizedTest
	@Transactional
	@MethodSource("invalidClaimConditions")
	@DisplayName("should fail to create trusted issuer with an invalid claim condition and point to it")
	void createTrustedIssuerWithInvalidClaimCondition(String condition, String pointer) {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"Invalid condition\",\"issuerUri\":\"https://ci.example.com\"," +
						"\"allowedAudiences\":[\"konfigyr-api\"],\"claimConditions\":[" +
						"{\"type\":\"value\",\"claim\":\"environment\",\"value\":\"production\"}," + condition + "]}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST)
				.satisfies(problemDetailFor(HttpStatus.BAD_REQUEST, problem -> problem
						.hasPropertySatisfying("errors", errors -> assertThat(errors)
								.asInstanceOf(InstanceOfAssertFactories.collection(Map.class))
								.extracting("pointer")
								.containsExactly(pointer)
						)
				));
	}

	static Stream<Arguments> invalidClaimConditions() {
		return Stream.of(
				Arguments.of("{\"type\":\"value\",\"claim\":\"iss\",\"value\":\"a\"}", "claimConditions[1].claim"),
				Arguments.of("{\"type\":\"pattern\",\"claim\":\"iat\",\"pattern\":\".*\"}", "claimConditions[1].claim"),
				Arguments.of("{\"type\":\"value\",\"claim\":\" \",\"value\":\"a\"}", "claimConditions[1].claim"),
				Arguments.of("{\"type\":\"value\",\"claim\":\"groups\",\"value\":\" \"}", "claimConditions[1].value"),
				Arguments.of("{\"type\":\"pattern\",\"claim\":\"sub\",\"pattern\":\"repo:(\"}", "claimConditions[1].pattern"),
				Arguments.of("{\"type\":\"composite\",\"operator\":\"all\",\"claim\":\"groups\",\"conditions\":[]}", "claimConditions[1].conditions"),
				Arguments.of("{\"type\":\"composite\",\"operator\":\"any\",\"claim\":\"groups\",\"conditions\":[{\"type\":\"value\",\"claim\":\"sub\",\"value\":\"a\"}]}", "claimConditions[1].conditions")
		);
	}

	@Test
	@Transactional
	@DisplayName("should fail to create trusted issuer with too many claim conditions")
	void createTrustedIssuerWithTooManyClaimConditions() {
		final var conditions = IntStream.rangeClosed(0, 20)
				.mapToObj(index -> "{\"type\":\"value\",\"claim\":\"claim-" + index + "\",\"value\":\"a\"}")
				.collect(Collectors.joining(",", "[", "]"));

		mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"Too many\",\"issuerUri\":\"https://ci.example.com\"," +
						"\"allowedAudiences\":[\"konfigyr-api\"],\"claimConditions\":" + conditions + "}")
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(problemDetailFor(HttpStatus.BAD_REQUEST, problem -> problem
						.hasPropertySatisfying("errors", errors -> assertThat(errors)
								.asInstanceOf(InstanceOfAssertFactories.collection(Map.class))
								.extracting("pointer")
								.containsExactly("claimConditions")
						)
				));
	}

	@Test
	@DisplayName("should not create trusted issuer without namespaces:write scope")
	void createTrustedIssuerWithoutScope() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers", "konfigyr")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"Missing scope\",\"issuerUri\":\"https://x.example.com\",\"allowedAudiences\":[\"konfigyr-api\"]}")
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden(OAuthScope.WRITE_NAMESPACES));
	}

	@Test
	@DisplayName("should not create trusted issuer for unknown namespace")
	void createTrustedIssuerForUnknownNamespace() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers", "unknown")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"Unknown\",\"issuerUri\":\"https://x.example.com\",\"allowedAudiences\":[\"konfigyr-api\"]}")
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(namespaceNotFound("unknown"));
	}

	@Test
	@Transactional
	@DisplayName("should update trusted issuer")
	void updateTrustedIssuer() {
		mvc.put().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(1).serialize())
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Konfigyr CI updated\",\"description\":\"Updated description\"," +
						"\"issuerUri\":\"https://ci.konfigyr.com\",\"allowedAudiences\":[\"konfigyr-api\", \"konfigyr-cli\"]," +
						"\"claimConditions\":[{\"type\":\"value\",\"claim\":\"environment\",\"value\":\"production\"}," +
						"{\"type\":\"composite\",\"operator\":\"any\",\"claim\":\"org\",\"conditions\":[" +
						"{\"type\":\"value\",\"claim\":\"org\",\"value\":\"konfigyr\"},{\"type\":\"pattern\",\"claim\":\"org\",\"pattern\":\"eb.*\"}]}]," +
						"\"allowedAlgorithms\":[\"ES384\",\"PS256\"]}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON)
				.bodyJson()
				.convertTo(NamespaceTrustedIssuer.class)
				.returns(EntityId.from(1L), NamespaceTrustedIssuer::id)
				.returns("Konfigyr CI updated", NamespaceTrustedIssuer::name)
				.returns("Updated description", NamespaceTrustedIssuer::description)
				.satisfies(it -> assertThat(it.allowedAudiences())
						.containsExactlyInAnyOrder("konfigyr-api", "konfigyr-cli"))
				.satisfies(it -> assertThat(it.allowedAlgorithms())
						.containsExactlyInAnyOrder(SignatureAlgorithm.ES384, SignatureAlgorithm.PS256))
				.satisfies(it -> assertThat(it.claimConditions()).containsExactly(
						new ClaimConditionDefinition.Value("environment", "production"),
						new ClaimConditionDefinition.Composite(CompositeClaimCondition.Operator.ANY, "org", List.of(
								new ClaimConditionDefinition.Value("org", "konfigyr"),
								new ClaimConditionDefinition.Pattern("org", "eb.*")
						))
				))
				.satisfies(it -> assertThat(it.updatedAt())
						.isCloseTo(OffsetDateTime.now(), within(5, ChronoUnit.MINUTES))
				);
	}

	@Test
	@Transactional
	@DisplayName("should deactivate trusted issuer when updating it")
	void deactivateTrustedIssuer() {
		mvc.put().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(1).serialize())
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Konfigyr CI\",\"issuerUri\":\"https://ci.konfigyr.com\"," +
						"\"allowedAudiences\":[\"konfigyr-api\"],\"allowedAlgorithms\":[\"RS256\"],\"active\":false}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.bodyJson()
				.convertTo(NamespaceTrustedIssuer.class)
				.returns(EntityId.from(1L), NamespaceTrustedIssuer::id)
				.returns(false, NamespaceTrustedIssuer::active);
	}

	@Test
	@DisplayName("should not update unknown trusted issuer")
	void updateUnknownTrustedIssuer() {
		mvc.put().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(9999).serialize())
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"allowedAlgorithms\":[\"RS256\"],\"name\":\"Unknown\",\"issuerUri\":\"https://x.example.com\",\"allowedAudiences\":[\"konfigyr-api\"]}")
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(trustedIssuerNotFound(9999));
	}

	@Test
	@Transactional
	@DisplayName("should delete trusted issuer")
	void deleteTrustedIssuer() {
		mvc.delete().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(1).serialize())
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	@DisplayName("should not delete unknown trusted issuer")
	void deleteUnknownTrustedIssuer() {
		mvc.delete().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(9999).serialize())
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(trustedIssuerNotFound(9999));
	}

	@Test
	@DisplayName("should not delete trusted issuer without namespaces:write scope")
	void deleteTrustedIssuerWithoutScope() {
		mvc.delete().uri("/namespaces/{slug}/trusted-issuers/{id}", "konfigyr", EntityId.from(1).serialize())
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden(OAuthScope.WRITE_NAMESPACES));
	}

	@Test
	@DisplayName("should list available trusted issuer presets")
	void listPresets() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers/presets", "konfigyr")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.bodyJson()
				.extractingPath("$.data")
				.asInstanceOf(InstanceOfAssertFactories.list(Map.class))
				.extracting("id", "label")
				.containsExactly(
						tuple("azure", "Microsoft Azure"),
						tuple("github", "GitHub Actions"),
						tuple("gitlab", "GitLab CI/CD")
				);
	}

	@Test
	@DisplayName("should retrieve the GitHub trusted issuer preset")
	void getGitHubPreset() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "github")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.bodyJson()
				.convertTo(TrustedIssuersController.PresetDescriptor.class)
				.returns("github", TrustedIssuersController.PresetDescriptor::id)
				.returns("GitHub Actions", TrustedIssuersController.PresetDescriptor::label)
				.returns(List.of(TrustedIssuerPreset.Input.of("owner", TrustedIssuerPreset.InputType.TEXT, "repository_owner",
						TrustedIssuerPreset.ConditionType.VALUE)), TrustedIssuersController.PresetDescriptor::inputs);
	}

	@Test
	@DisplayName("should retrieve the GitLab trusted issuer preset")
	void getGitLabPreset() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "gitlab")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.bodyJson()
				.convertTo(TrustedIssuersController.PresetDescriptor.class)
				.returns("gitlab", TrustedIssuersController.PresetDescriptor::id)
				.returns("GitLab CI/CD", TrustedIssuersController.PresetDescriptor::label)
				.returns(List.of(
						TrustedIssuerPreset.Input.of("instance_url", TrustedIssuerPreset.InputType.TEXT),
						TrustedIssuerPreset.Input.of("namespace_path", TrustedIssuerPreset.InputType.TEXT, "namespace_path",
								TrustedIssuerPreset.ConditionType.VALUE, TrustedIssuerPreset.ConditionType.PATTERN),
						TrustedIssuerPreset.Input.of("audience", TrustedIssuerPreset.InputType.TEXT)
				), TrustedIssuersController.PresetDescriptor::inputs);
	}

	@Test
	@DisplayName("should retrieve trusted issuer preset")
	void getPreset() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.bodyJson()
				.convertTo(TrustedIssuersController.PresetDescriptor.class)
				.returns("azure", TrustedIssuersController.PresetDescriptor::id)
				.returns("Microsoft Azure", TrustedIssuersController.PresetDescriptor::label)
				.returns(List.of(TrustedIssuerPreset.Input.of("tenantId", TrustedIssuerPreset.InputType.GUID, "tid",
						TrustedIssuerPreset.ConditionType.VALUE)), TrustedIssuersController.PresetDescriptor::inputs);
	}

	@Test
	@DisplayName("should link the Azure preset to the admin consent flow")
	void getAzurePresetConsentLink() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.bodyJson()
				.extractingPath("$.links")
				.asInstanceOf(InstanceOfAssertFactories.list(Map.class))
				.singleElement()
				.satisfies(link -> assertThat(link)
						.containsEntry("rel", "consent")
						.containsEntry("method", "POST")
						.hasEntrySatisfying("href", href -> assertThat(href.toString())
								.endsWith("/namespaces/konfigyr/trusted-issuers/presets/azure/consent"))
				);
	}

	@Test
	@DisplayName("should not link presets other than Azure to the admin consent flow")
	void listPresetsConsentLinks() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers/presets", "konfigyr")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatusOk()
				.bodyJson()
				.extractingPath("$.data[?(@.links)].id")
				.asInstanceOf(InstanceOfAssertFactories.list(String.class))
				.containsExactly("azure");
	}

	@Test
	@DisplayName("should not retrieve unknown trusted issuer preset")
	void getUnknownPreset() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "unknown")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(presetNotFound("unknown"));
	}

	@Test
	@DisplayName("should not retrieve trusted issuer preset when user is not a namespace admin")
	void getPresetWithoutAdminRole() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "azure")
				.with(authentication(TestPrincipals.jane(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden());
	}

	@Test
	@DisplayName("should not list trusted issuer presets when user is not a namespace admin")
	void listPresetsWithoutAdminRole() {
		mvc.get().uri("/namespaces/{slug}/trusted-issuers/presets", "konfigyr")
				.with(authentication(TestPrincipals.jane(), OAuthScope.READ_NAMESPACES))
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden());
	}

	@Test
	@Transactional
	@DisplayName("should create trusted issuer from the Azure preset")
	void applyAzurePreset() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Azure\",\"inputs\":{\"tenantId\":{\"value\":\"5F1A1D3E-7C1B-4A39-9A3E-0D2C8B5F6E41\"}}}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.CREATED)
				.bodyJson()
				.convertTo(NamespaceTrustedIssuer.class)
				.returns(EntityId.from(2L), NamespaceTrustedIssuer::namespace)
				.returns("Azure", NamespaceTrustedIssuer::name)
				.returns("https://login.microsoftonline.com/5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41/v2.0", NamespaceTrustedIssuer::issuerUri)
				.returns("https://login.microsoftonline.com/5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41/discovery/v2.0/keys", NamespaceTrustedIssuer::jwksUri)
				.returns(true, NamespaceTrustedIssuer::active)
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("b7f2c1d4-3a5e-4c68-9d10-27e8a4f0b913"))
				.satisfies(it -> assertThat(it.allowedAlgorithms()).containsExactly(SignatureAlgorithm.RS256))
				.satisfies(it -> assertThat(it.claimConditions())
						.containsExactly(new ClaimConditionDefinition.Value("tid", "5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41")));
	}

	@ParameterizedTest
	@ValueSource(strings = { "common", "organizations", "consumers", "contoso.onmicrosoft.com", "5f1a1d3e7c1b4a399a3e0d2c8b5f6e41", " " })
	@Transactional
	@DisplayName("should not create trusted issuer from the Azure preset for a tenant that is not a GUID")
	void applyAzurePresetWithInvalidTenant(String tenant) {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Azure\",\"inputs\":{\"tenantId\":{\"value\":\"" + tenant + "\"}}}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	@Transactional
	@DisplayName("should not create trusted issuer from the Azure preset with a missing or unknown input")
	void applyAzurePresetWithInvalidInputs() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Azure\",\"inputs\":{\"region\":{\"value\":\"eu\"}}}")
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(problemDetailFor(HttpStatus.BAD_REQUEST, problem -> problem
						.hasTitle("Invalid trusted issuer preset input")
				).andThen(hasFailedWithException(TrustedIssuerPresetInputException.class, ex -> ex
						.hasMessageContaining("tenantId")
				)));
	}

	@Test
	@Transactional
	@DisplayName("should not create trusted issuer from the Azure preset when the tenant is already registered")
	void applyAzurePresetTwice() {
		final var request = mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Azure\",\"inputs\":{\"tenantId\":{\"value\":\"5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41\"}}}");

		assertThat(request.exchange()).hasStatus(HttpStatus.CREATED);

		assertThat(request.exchange())
				.apply(log())
				.satisfies(problemDetailFor(HttpStatus.CONFLICT, problem -> problem
						.hasTitle("Trusted issuer already exists")
				).andThen(hasFailedWithException(NamespaceTrustedIssuerExistsException.class, ex -> ex
						.hasMessageContaining("https://login.microsoftonline.com/5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41/v2.0")
				)));
	}

	@Test
	@Transactional
	@DisplayName("should create trusted issuer from the GitHub preset")
	void applyGitHubPreset() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "github")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"GitHub\",\"inputs\":{\"owner\":{\"value\":\"octo-org\"}}}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.CREATED)
				.bodyJson()
				.convertTo(NamespaceTrustedIssuer.class)
				.returns(EntityId.from(2L), NamespaceTrustedIssuer::namespace)
				.returns("GitHub", NamespaceTrustedIssuer::name)
				.returns("https://token.actions.githubusercontent.com", NamespaceTrustedIssuer::issuerUri)
				.returns(true, NamespaceTrustedIssuer::active)
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("https://github.com/octo-org"))
				.satisfies(it -> assertThat(it.allowedAlgorithms()).containsExactly(SignatureAlgorithm.RS256))
				.satisfies(it -> assertThat(it.claimConditions())
						.containsExactly(new ClaimConditionDefinition.Value("repository_owner", "octo-org")));
	}

	@ParameterizedTest
	@ValueSource(strings = { "octo/repo", "octo org", "-octo", "octo_org" })
	@Transactional
	@DisplayName("should not create trusted issuer from the GitHub preset for an owner that is not valid")
	void applyGitHubPresetWithInvalidOwner(String owner) {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "github")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"GitHub\",\"inputs\":{\"owner\":{\"value\":\"" + owner + "\"}}}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	@Transactional
	@DisplayName("should not apply the GitHub preset when the namespace already has the GitHub issuer")
	void applyGitHubPresetTwice() {
		final var request = mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "github")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"GitHub\",\"inputs\":{\"owner\":{\"value\":\"octo-org\"}}}");

		assertThat(request.exchange()).hasStatus(HttpStatus.CREATED);

		assertThat(request.exchange())
				.apply(log())
				.satisfies(problemDetailFor(HttpStatus.CONFLICT, problem -> problem
						.hasTitle("Trusted issuer already exists")
				).andThen(hasFailedWithException(NamespaceTrustedIssuerExistsException.class)));
	}

	@Test
	@Transactional
	@DisplayName("should create trusted issuer from the GitLab preset")
	void applyGitLabPreset() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "gitlab")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(gitLabRequest("https://gitlab.com", "acme/platform"))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.CREATED)
				.bodyJson()
				.convertTo(NamespaceTrustedIssuer.class)
				.returns(EntityId.from(2L), NamespaceTrustedIssuer::namespace)
				.returns("GitLab", NamespaceTrustedIssuer::name)
				.returns("https://gitlab.com", NamespaceTrustedIssuer::issuerUri)
				.returns(true, NamespaceTrustedIssuer::active)
				.satisfies(it -> assertThat(it.allowedAudiences()).containsExactly("konfigyr"))
				.satisfies(it -> assertThat(it.allowedAlgorithms()).containsExactly(SignatureAlgorithm.RS256))
				.satisfies(it -> assertThat(it.claimConditions())
						.containsExactly(new ClaimConditionDefinition.Value("namespace_path", "acme/platform")));
	}

	@Test
	@Transactional
	@DisplayName("should create trusted issuer from the GitLab preset with a pattern for the namespace path")
	void applyGitLabPresetWithPattern() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "gitlab")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(gitLabRequest("https://gitlab.com", "acme(/.*)?", "pattern"))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.CREATED)
				.bodyJson()
				.convertTo(NamespaceTrustedIssuer.class)
				.satisfies(it -> assertThat(it.claimConditions())
						.containsExactly(new ClaimConditionDefinition.Pattern("namespace_path", "acme(/.*)?")));
	}

	@Test
	@Transactional
	@DisplayName("should point to the value of a preset input that is blank")
	void applyPresetWithBlankInput() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Azure\",\"inputs\":{\"tenantId\":{\"value\":\" \"}}}")
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(problemDetailFor(HttpStatus.BAD_REQUEST, problem -> problem
						.hasPropertySatisfying("errors", errors -> assertThat(errors)
								.asInstanceOf(InstanceOfAssertFactories.collection(Map.class))
								.extracting("pointer")
								.containsExactly("inputs[tenantId].value")
						)
				));
	}

	@Test
	@Transactional
	@DisplayName("should not create trusted issuer from the Azure preset with a pattern for the tenant")
	void applyAzurePresetWithPattern() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Azure\",\"inputs\":{\"tenantId\":{\"value\":\".*\",\"type\":\"pattern\"}}}")
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@ParameterizedTest
	@ValueSource(strings = { "http://gitlab.com", "gitlab.com", "https://gitlab.com?a=b" })
	@Transactional
	@DisplayName("should not create trusted issuer from the GitLab preset for an instance that is not valid")
	void applyGitLabPresetWithInvalidInstance(String instance) {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "gitlab")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(gitLabRequest(instance, "acme"))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@ParameterizedTest
	@ValueSource(strings = { "acme//api", "/acme", "acme api" })
	@Transactional
	@DisplayName("should not create trusted issuer from the GitLab preset for a namespace path that is not valid")
	void applyGitLabPresetWithInvalidPath(String path) {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "gitlab")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(gitLabRequest("https://gitlab.com", path))
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	@Transactional
	@DisplayName("should not apply the GitLab preset when the namespace already has an issuer for the instance")
	void applyGitLabPresetTwice() {
		final var request = mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "gitlab")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(gitLabRequest("https://gitlab.com", "acme"));

		assertThat(request.exchange()).hasStatus(HttpStatus.CREATED);

		assertThat(request.exchange())
				.apply(log())
				.satisfies(problemDetailFor(HttpStatus.CONFLICT, problem -> problem
						.hasTitle("Trusted issuer already exists")
				).andThen(hasFailedWithException(NamespaceTrustedIssuerExistsException.class)));
	}

	private static String gitLabRequest(String instance, String path) {
		return gitLabRequest(instance, path, "value");
	}

	private static String gitLabRequest(String instance, String path, String type) {
		return "{\"name\":\"GitLab\",\"inputs\":{\"instance_url\":{\"value\":\"" + instance
				+ "\"},\"namespace_path\":{\"value\":\"" + path + "\",\"type\":\"" + type
				+ "\"},\"audience\":{\"value\":\"konfigyr\"}}}";
	}

	@Test
	@DisplayName("should not create trusted issuer from an unknown preset")
	void applyUnknownPreset() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "unknown")
				.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Unknown\",\"inputs\":{\"tenantId\":{\"value\":\"value\"}}}")
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(presetNotFound("unknown"));
	}

	@Test
	@DisplayName("should not create trusted issuer from a preset when user is not a namespace admin")
	void applyPresetWithoutAdminRole() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "azure")
				.with(authentication(TestPrincipals.jane(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Azure\",\"inputs\":{\"tenantId\":{\"value\":\"5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41\"}}}")
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden());
	}

	@Test
	@DisplayName("should not create trusted issuer from a preset without namespaces:write scope")
	void applyPresetWithoutScope() {
		mvc.post().uri("/namespaces/{slug}/trusted-issuers/presets/{preset}", "konfigyr", "azure")
				.with(authentication(TestPrincipals.john(), OAuthScope.READ_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Azure\",\"inputs\":{\"tenantId\":{\"value\":\"5f1a1d3e-7c1b-4a39-9a3e-0d2c8b5f6e41\"}}}")
				.exchange()
				.assertThat()
				.apply(log())
				.satisfies(forbidden(OAuthScope.WRITE_NAMESPACES));
	}

	static Consumer<MvcTestResult> presetNotFound(String id) {
		return problemDetailFor(HttpStatus.NOT_FOUND, problem -> problem
				.hasTitle("Trusted issuer preset not found")
		).andThen(hasFailedWithException(TrustedIssuerPresetNotFoundException.class, ex -> ex
				.hasMessageContaining(id)
		));
	}

	static Consumer<MvcTestResult> trustedIssuerNotFound(long id) {
		return problemDetailFor(HttpStatus.NOT_FOUND, problem -> problem
				.hasTitle("Trusted issuer not found")
				.hasDetailContaining("We couldn't find a trusted issuer matching your request.")
		).andThen(hasFailedWithException(NamespaceTrustedIssuerNotFoundException.class, ex -> ex
				.hasMessageContaining("Could not find a namespace trusted issuer with the following identifier: %s",
						EntityId.from(id).serialize())
		));
	}

	private void assertAudiencesRejected(MockMvcTester.MockMvcRequestBuilder request, String body, String... pointers) {
		request.with(authentication(TestPrincipals.john(), OAuthScope.WRITE_NAMESPACES))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body)
				.exchange()
				.assertThat()
				.apply(log())
				.hasStatus(HttpStatus.BAD_REQUEST)
				.satisfies(problemDetailFor(HttpStatus.BAD_REQUEST, problem -> problem
						.hasPropertySatisfying("errors", errors -> assertThat(errors)
								.isNotNull()
								.isInstanceOf(Collection.class)
								.asInstanceOf(InstanceOfAssertFactories.collection(Map.class))
								.extracting("pointer")
								.containsExactlyInAnyOrder((Object[]) pointers)
						)
				));
	}

}

package com.konfigyr.identity;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.factories.DefaultJWSSignerFactory;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationServerMetadataClaimNames;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;

/**
 * Class that provides Wiremock stubs for the Workload Identity that is used to test
 * the Workload OAuth2 client type integration.
 */
final public class WorkloadIdentityStubs {

	private static final String METADATA_PATH = ".well-known/openid-configuration";
	private static final String KEYSET_PATH = "jwks.json";

	/**
	 * The Workload Identity issuer URI identifier.
	 */
	private final UriComponents issuer;

	/**
	 * The algorithm that is used to sign the Workload Identity JWT.
	 */
	private final JWSAlgorithm algorithm;

	/**
	 * The key used to sign the Workload Identity JWT.
	 */
	private final JWK key;

	public WorkloadIdentityStubs(String hostname, String id) {
		this(hostname, id, JWSAlgorithm.RS256);
	}

	/**
	 * Creates stubs that sign the Workload Identity JWT with the given algorithm.
	 *
	 * @param hostname the base URL of the stubbed server
	 * @param id the issuer identifier
	 * @param algorithm the signature algorithm, either {@code RS256} or {@code ES384}
	 */
	public WorkloadIdentityStubs(String hostname, String id, JWSAlgorithm algorithm) {
		this.issuer = UriComponentsBuilder.fromUriString(hostname).path(id).build();
		this.algorithm = algorithm;

		try {
			if (JWSAlgorithm.RS256.equals(algorithm)) {
				this.key = new RSAKeyGenerator(2048)
						.keyID(UUID.randomUUID().toString())
						.keyUse(KeyUse.SIGNATURE)
						.algorithm(algorithm)
						.generate();
			} else if (JWSAlgorithm.ES384.equals(algorithm)) {
				this.key = new ECKeyGenerator(Curve.P_384)
						.keyID(UUID.randomUUID().toString())
						.keyUse(KeyUse.SIGNATURE)
						.algorithm(algorithm)
						.generate();
			} else {
				throw new IllegalArgumentException("Unsupported signature algorithm: " + algorithm);
			}
		} catch (JOSEException e) {
			throw new IllegalStateException("Failed to generate key for mocking workload identity", e);
		}
	}

	public String issuerUri() {
		return issuer.toUriString();
	}

	public String metadataUri() {
		return createPath(METADATA_PATH).toUriString();
	}

	public String keysetUri() {
		return createPath(KEYSET_PATH).toUriString();
	}

	public StubMapping createMetadataStub() {
		final var json = JsonMapper.shared().writeValueAsString(
				Map.of(
						OAuth2AuthorizationServerMetadataClaimNames.ISSUER, issuerUri(),
						OAuth2AuthorizationServerMetadataClaimNames.JWKS_URI, keysetUri()
				)
		);

		return createStubMappingFor(METADATA_PATH, json);
	}

	public StubMapping createKeysetStub() {
		final var json = new JWKSet(key.toPublicJWK()).toString(true);
		return createStubMappingFor(KEYSET_PATH, json);
	}

	public String issue(JWTClaimsSet.Builder claims) {
		final var jwt = new SignedJWT(
				new JWSHeader.Builder(algorithm)
						.keyID(key.getKeyID())
						.x509CertChain(key.getX509CertChain())
						.build(),
				claims.issuer(issuerUri()).build()
		);

		try {
			jwt.sign(new DefaultJWSSignerFactory().createJWSSigner(key, algorithm));
		} catch (JOSEException e) {
			throw new IllegalStateException("Failed to sign JWT", e);
		}

		return jwt.serialize();
	}

	private UriComponentsBuilder createPath(String... segments) {
		return UriComponentsBuilder.newInstance()
				.uriComponents(issuer)
				.pathSegment(segments);
	}

	private StubMapping createStubMappingFor(String path, String response) {
		return WireMock.get(WireMock.urlPathEqualTo("/" + issuer.getPath() + "/" + path))
				.willReturn(WireMock.aResponse()
						.withStatus(200)
						.withHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
						.withBody(response)
				)
				.build();
	}

}

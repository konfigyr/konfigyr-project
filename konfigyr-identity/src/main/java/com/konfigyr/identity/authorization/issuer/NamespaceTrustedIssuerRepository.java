package com.konfigyr.identity.authorization.issuer;

import com.konfigyr.data.converter.JsonbConverter;
import com.konfigyr.entity.EntityId;
import com.konfigyr.security.ClaimCondition;
import com.konfigyr.security.ClaimConditionDefinition;
import lombok.extern.slf4j.Slf4j;
import org.jooq.Converter;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import static com.konfigyr.data.tables.NamespaceTrustedIssuers.NAMESPACE_TRUSTED_ISSUERS;

/**
 * A {@link TrustedIssuerRepository} backed by the {@code namespace_trusted_issuers} database
 * table. Returns a {@link TrustedIssuerRegistration} only when an active entry exists for the
 * given namespace and issuer URI combination; returns {@code null} otherwise.
 * <p>
 * An active entry without any allowed audience is rejected with an {@code invalid_client} error,
 * as audience validation can't be turned off for namespace issuers.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@Slf4j
@NullMarked
class NamespaceTrustedIssuerRepository implements TrustedIssuerRepository {

	private final DSLContext context;
	private final Converter<JSONB, List<String>> audiencesConverter;
	private final Converter<JSONB, @Nullable List<ClaimConditionDefinition>> conditionsConverter;
	private final Converter<JSONB, Set<SignatureAlgorithm>> algorithmsConverter;

	NamespaceTrustedIssuerRepository(DSLContext context, JsonMapper jsonMapper) {
		this.context = context;
		this.audiencesConverter = JsonbConverter.create(jsonMapper, jsonMapper.getTypeFactory()
				.constructCollectionType(List.class, String.class));
		this.conditionsConverter = JsonbConverter.create(jsonMapper, jsonMapper.getTypeFactory()
				.constructCollectionType(List.class, ClaimConditionDefinition.class));
		this.algorithmsConverter = JsonbConverter.create(jsonMapper, jsonMapper.getTypeFactory()
				.constructCollectionType(Set.class, SignatureAlgorithm.class));
	}

	@Nullable
	@Override
	@Transactional(readOnly = true, label = "namespace-trusted-issuer-repository.lookup")
	public TrustedIssuerRegistration lookup(EntityId namespace, String issuerUri) {
		return context.select(
						NAMESPACE_TRUSTED_ISSUERS.ID,
						NAMESPACE_TRUSTED_ISSUERS.NAME,
						NAMESPACE_TRUSTED_ISSUERS.ISSUER_URI,
						NAMESPACE_TRUSTED_ISSUERS.JWKS_URI,
						NAMESPACE_TRUSTED_ISSUERS.ALLOWED_AUDIENCES,
						NAMESPACE_TRUSTED_ISSUERS.CLAIM_CONDITIONS,
						NAMESPACE_TRUSTED_ISSUERS.MAX_TOKEN_AGE,
						NAMESPACE_TRUSTED_ISSUERS.ALLOWED_ALGORITHMS
				)
				.from(NAMESPACE_TRUSTED_ISSUERS)
				.where(DSL.and(
						NAMESPACE_TRUSTED_ISSUERS.NAMESPACE_ID.eq(namespace.get()),
						NAMESPACE_TRUSTED_ISSUERS.ISSUER_URI.eq(issuerUri),
						NAMESPACE_TRUSTED_ISSUERS.IS_ACTIVE.isTrue()
				))
				.fetchOne(this::toRegistration);
	}

	private static @Nullable List<ClaimCondition> toConditions(@Nullable List<ClaimConditionDefinition> definitions) {
		return definitions == null ? null : definitions.stream().map(ClaimConditionDefinition::toCondition).toList();
	}

	private TrustedIssuerRegistration toRegistration(Record record) {
		final String id = EntityId.from(record.get(NAMESPACE_TRUSTED_ISSUERS.ID)).serialize();
		final List<String> audiences = record.get(NAMESPACE_TRUSTED_ISSUERS.ALLOWED_AUDIENCES, audiencesConverter);

		if (audiences.isEmpty()) {
			throw new OAuth2AuthenticationException(new OAuth2Error(
					OAuth2ErrorCodes.INVALID_CLIENT,
					"Trusted issuer does not specify an audience: %s".formatted(
							record.get(NAMESPACE_TRUSTED_ISSUERS.ISSUER_URI)),
					NimbusTrustedIssuerRegistry.OAUTH2_ERROR_URI
			));
		}

		final Long maxTokenAge = record.get(NAMESPACE_TRUSTED_ISSUERS.MAX_TOKEN_AGE);

		final TrustedIssuerRegistration registration = TrustedIssuerRegistration.withId(id)
				.name(record.get(NAMESPACE_TRUSTED_ISSUERS.NAME))
				.issuerUri(record.get(NAMESPACE_TRUSTED_ISSUERS.ISSUER_URI))
				.jwksUri(record.get(NAMESPACE_TRUSTED_ISSUERS.JWKS_URI))
				.conditions(toConditions(record.get(NAMESPACE_TRUSTED_ISSUERS.CLAIM_CONDITIONS, conditionsConverter)))
				.allowedAudiences(audiences)
				.maxTokenAge(maxTokenAge == null ? null : Duration.ofSeconds(maxTokenAge))
				.allowedAlgorithms(record.get(NAMESPACE_TRUSTED_ISSUERS.ALLOWED_ALGORITHMS, algorithmsConverter))
				.build();

		if (log.isDebugEnabled()) {
			log.debug("Resolved namespace trusted issuer: [id={}, issuer={}]", id, registration.issuerUri());
		}

		return registration;
	}

}

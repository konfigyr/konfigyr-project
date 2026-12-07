package com.konfigyr.namespace;

import com.konfigyr.data.converter.DurationConverter;
import com.konfigyr.data.converter.JsonbConverter;
import com.konfigyr.security.NamespaceApplicationSettings;
import com.konfigyr.security.NamespaceClientId;
import com.konfigyr.security.NamespaceClientType;
import com.konfigyr.security.ClaimConditionDefinition;
import org.jooq.Converter;
import org.jooq.JSONB;
import org.jspecify.annotations.NullMarked;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.Set;

@NullMarked
final class NamespaceConverters {

	private final Converter<JSONB, NamespaceApplicationSettings> settingsConverter;
	private final Converter<String, NamespaceClientType> clientTypeConverter;
	private final Converter<String, NamespaceClientId> clientIdConverter;
	private final Converter<JSONB, List<String>> stringListConverter;
	private final Converter<JSONB, List<ClaimConditionDefinition>> claimConditionsConverter;
	private final Converter<JSONB, Set<SignatureAlgorithm>> algorithmsConverter;
	private final Converter<Long, Duration> durationConverter;

	NamespaceConverters(JsonMapper mapper) {
		this.settingsConverter = JsonbConverter.create(mapper, NamespaceApplicationSettings.class);
		this.clientTypeConverter = Converter.of(
				String.class, NamespaceClientType.class, NamespaceClientType::valueOf, NamespaceClientType::name
		);
		this.clientIdConverter = Converter.of(
				String.class, NamespaceClientId.class, NamespaceClientId::parse, NamespaceClientId::get
		);
		this.stringListConverter = JsonbConverter.create(mapper,
				mapper.getTypeFactory().constructCollectionType(List.class, String.class));
		this.claimConditionsConverter = JsonbConverter.create(mapper,
				mapper.getTypeFactory().constructCollectionType(List.class, ClaimConditionDefinition.class));
		this.algorithmsConverter = JsonbConverter.create(mapper,
				mapper.getTypeFactory().constructCollectionType(Set.class, SignatureAlgorithm.class));
		this.durationConverter = DurationConverter.seconds();
	}

	Converter<String, NamespaceClientId> clientId() {
		return clientIdConverter;
	}

	Converter<String, NamespaceClientType> clientType() {
		return clientTypeConverter;
	}

	Converter<JSONB, NamespaceApplicationSettings> settings() {
		return settingsConverter;
	}

	Converter<JSONB, List<String>> stringList() {
		return stringListConverter;
	}

	Converter<JSONB, List<ClaimConditionDefinition>> claimConditions() {
		return claimConditionsConverter;
	}

	Converter<JSONB, Set<SignatureAlgorithm>> algorithms() {
		return algorithmsConverter;
	}

	Converter<Long, Duration> seconds() {
		return durationConverter;
	}

}

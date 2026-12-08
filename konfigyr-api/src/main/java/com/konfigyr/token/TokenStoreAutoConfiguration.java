package com.konfigyr.token;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.konfigyr.crypto.KeysetSource;
import com.konfigyr.crypto.KeysetStore;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.jooq.autoconfigure.JooqAutoConfiguration;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.DefaultTyping;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import tools.jackson.databind.jsontype.PolymorphicTypeValidator;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Spring autoconfiguration for the Konfigyr token store module.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@AutoConfiguration
@RequiredArgsConstructor
@AutoConfigureAfter(JooqAutoConfiguration.class)
public class TokenStoreAutoConfiguration {

	private final DSLContext context;

	@Bean
	KeysetSource tokenStoreKeysetSource(KeysetStore store) {
		return new KeysetSource(store, TokenKeyProcessor.KEYSET_DEFINITION);
	}

	@Bean
	PersistentTokenStore persistentTokenStore(JsonMapper jsonMapper, KeysetSource tokenStoreKeysetSource) {
		return new PersistentTokenStore(context, createPayloadMapper(jsonMapper), tokenStoreKeysetSource);
	}

	/**
	 * Creates a {@link JsonMapper} that stores the Java type of each payload alongside its value, so that the
	 * payload can be read back without the caller specifying its type.
	 * <p>
	 * Type identifiers are read back from the database, so the mapper only instantiates types that are
	 * explicitly allowed by the {@link PolymorphicTypeValidator}. Anything else is rejected, which prevents
	 * deserialization gadget attacks if the table contents were ever tampered with.
	 *
	 * @param jsonMapper mapper instance to be customized
	 * @return the customized Token store mapper used to read and write payload
	 */
	static JsonMapper createPayloadMapper(JsonMapper jsonMapper) {
		final PolymorphicTypeValidator validator = BasicPolymorphicTypeValidator.builder()
				.allowIfSubType("java.time.")
				.allowIfSubType("com.konfigyr.")
				.allowIfSubType(Collection.class)
				.allowIfSubType(Map.class)
				.allowIfSubType(UUID.class)
				.build();

		return jsonMapper.rebuild()
				.activateDefaultTyping(validator, DefaultTyping.NON_FINAL, JsonTypeInfo.As.PROPERTY)
				.build();
	}

}

package com.konfigyr.data.converter;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.konfigyr.entity.EntityId;
import com.konfigyr.support.Slug;
import org.jooq.Converter;
import org.jooq.JSONB;
import org.jooq.exception.DataTypeException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.StringNode;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JsonbConverterTest {

	@Test
	@DisplayName("should convert using default object mapper")
	void shouldConvertWithDefaultObjectMapper() {
		final var id = EntityId.from(4L);

		assertThat(JsonbConverter.create(EntityId.class))
				.returns(EntityId.class, Converter::toType)
				.returns(JSONB.class, Converter::fromType)
				.returns(null, converter -> converter.from(null))
				.returns(null, converter -> converter.to(null))
				.returns(id, converter -> converter.from(createJsonb(id.serialize())))
				.returns(createJsonb(id.serialize()), converter -> converter.to(id));
	}

	@Test
	@DisplayName("should convert using custom object mapper")
	void shouldConvertWithCustomObjectMapper() {
		final var value = Map.of("name", "John Doe");

		assertThat(JsonbConverter.create(new ObjectMapper(), Map.class))
				.returns(Map.class, Converter::toType)
				.returns(JSONB.class, Converter::fromType)
				.returns(null, converter -> converter.from(null))
				.returns(null, converter -> converter.to(null))
				.returns(value, converter -> converter.from(JSONB.valueOf("{\"name\":\"John Doe\"}")))
				.returns(JSONB.valueOf("{\"name\":\"John Doe\"}"), converter -> converter.to(value));
	}

	@Test
	@DisplayName("should keep the type ids of the elements of a polymorphic collection")
	void shouldKeepTypeIdsOfCollectionElements() {
		final var mapper = new ObjectMapper();
		final var converter = JsonbConverter.<List<Shape>>create(mapper, mapper.getTypeFactory()
				.constructCollectionType(List.class, Shape.class));
		final var shapes = List.<Shape>of(new Circle(2), new Circle(3));

		final var json = converter.to(shapes);

		assertThat(json).isEqualTo(JSONB.valueOf("[{\"type\":\"circle\",\"radius\":2},{\"type\":\"circle\",\"radius\":3}]"));
		assertThat(converter.from(json)).isEqualTo(shapes);
	}

	@Test
	@DisplayName("should catch JSON processing errors")
	void shouldCatchJsonProcessingErrors() {
		assertThatThrownBy(() -> JsonbConverter.create(Slug.class).from(JSONB.valueOf("some slug")))
				.isInstanceOf(DataTypeException.class)
				.hasMessageContaining("Error when converting JSON to class")
				.hasCauseInstanceOf(JacksonException.class);
	}

	static JSONB createJsonb(String value) {
		return JSONB.valueOf(StringNode.valueOf(value).toString());
	}

	@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
	@JsonSubTypes(@JsonSubTypes.Type(value = Circle.class, name = "circle"))
	interface Shape {
	}

	record Circle(int radius) implements Shape {
	}

}

package com.konfigyr.data.converter;

import org.jooq.Converter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class DurationConverterTest {

	@Test
	@DisplayName("should convert seconds to duration and back")
	void shouldConvertSeconds() {
		final Converter<Long, Duration> converter = DurationConverter.seconds();

		assertThat(converter.from(90L)).isEqualTo(Duration.ofSeconds(90));
		assertThat(converter.to(Duration.ofMinutes(2))).isEqualTo(120L);
	}

	@Test
	@DisplayName("should convert durations using other exact units")
	void shouldConvertOtherUnits() {
		final Converter<Long, Duration> minutes = DurationConverter.create(ChronoUnit.MINUTES);
		final Converter<Long, Duration> millis = DurationConverter.create(ChronoUnit.MILLIS);
		final Converter<Long, Duration> days = DurationConverter.create(ChronoUnit.DAYS);

		assertThat(minutes.from(5L)).isEqualTo(Duration.ofMinutes(5));
		assertThat(minutes.to(Duration.ofHours(1))).isEqualTo(60L);

		assertThat(millis.from(1500L)).isEqualTo(Duration.ofMillis(1500));
		assertThat(millis.to(Duration.ofSeconds(2))).isEqualTo(2000L);

		assertThat(days.from(2L)).isEqualTo(Duration.ofDays(2));
		assertThat(days.to(Duration.ofHours(48))).isEqualTo(2L);
	}

	@Test
	@DisplayName("should truncate durations that are not a whole multiple of the unit")
	void shouldTruncateFractions() {
		assertThat(DurationConverter.seconds().to(Duration.ofMillis(1900))).isEqualTo(1L);
		assertThat(DurationConverter.create(ChronoUnit.HOURS).to(Duration.ofMinutes(119))).isEqualTo(1L);
	}

	@Test
	@DisplayName("should convert null values")
	void shouldConvertNulls() {
		final Converter<Long, Duration> converter = DurationConverter.seconds();

		assertThat(converter.from(null)).isNull();
		assertThat(converter.to(null)).isNull();
	}

	@Test
	@DisplayName("should expose the database and user types")
	void shouldExposeTypes() {
		final Converter<Long, Duration> converter = DurationConverter.seconds();

		assertThat(converter.fromType()).isEqualTo(Long.class);
		assertThat(converter.toType()).isEqualTo(Duration.class);
	}

	@Test
	@DisplayName("should not create converters for invalid units")
	void shouldRejectInvalidUnits() {
		assertThatIllegalArgumentException()
				.isThrownBy(() -> DurationConverter.create(null))
				.withMessageContaining("Temporal unit must not be null");

		assertThatIllegalArgumentException()
				.isThrownBy(() -> DurationConverter.create(ChronoUnit.MONTHS))
				.withMessageContaining("Temporal unit must have an exact duration");
	}

}

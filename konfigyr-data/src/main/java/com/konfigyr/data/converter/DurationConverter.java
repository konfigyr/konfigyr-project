package com.konfigyr.data.converter;

import org.jooq.Converter;
import org.jooq.impl.AbstractConverter;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.util.Assert;

import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalUnit;

/**
 * Implementation of the {@link Converter jOOQ Converter} that converts a numeric database column into
 * a {@link Duration}.
 * <p>
 * The database value is the number of whole {@link TemporalUnit units} in the duration. Durations
 * that are not a whole multiple of the unit are truncated when they are written to the database.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
public final class DurationConverter extends AbstractConverter<Long, Duration> {

	private final TemporalUnit unit;

	/**
	 * Creates a new {@link DurationConverter} that stores durations as a number of seconds.
	 *
	 * @return duration converter, never {@literal null}
	 */
	@NonNull
	public static Converter<Long, Duration> seconds() {
		return create(ChronoUnit.SECONDS);
	}

	/**
	 * Creates a new {@link DurationConverter} that stores durations as a number of the given unit.
	 *
	 * @param unit the unit of the database value, can't be {@literal null}
	 * @return duration converter, never {@literal null}
	 * @throws IllegalArgumentException when the unit has an estimated duration, such as months or years, days are allowed
	 */
	@NonNull
	public static Converter<Long, Duration> create(TemporalUnit unit) {
		Assert.notNull(unit, "Temporal unit must not be null");
		Assert.isTrue(!unit.isDurationEstimated() || unit == ChronoUnit.DAYS, "Temporal unit must have an exact duration");
		return new DurationConverter(unit);
	}

	DurationConverter(@NonNull TemporalUnit unit) {
		super(Long.class, Duration.class);
		this.unit = unit;
	}

	@Override
	public @Nullable Duration from(@Nullable Long databaseObject) {
		if (databaseObject == null) {
			return null;
		}

		return Duration.of(databaseObject, unit);
	}

	@Override
	public @Nullable Long to(@Nullable Duration userObject) {
		if (userObject == null) {
			return null;
		}

		return userObject.dividedBy(unit.getDuration());
	}

}

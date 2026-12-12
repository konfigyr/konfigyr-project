package com.konfigyr.token;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.RequiredArgsConstructor;
import lombok.ToString;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.springframework.util.Assert;

import java.time.Duration;
import java.time.temporal.TemporalUnit;

/**
 * Immutable description of a token that should be issued.
 * <p>
 * The blueprint holds the token type, the payload value and the validity period.
 * Instances are created using the {@link Builder}.
 *
 * @author Vladimir Spasic
 * @since 1.0.0
 */
@NullMarked
@EqualsAndHashCode
@ToString(exclude = "value")
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class TokenBlueprint {

	private final String type;
	private final Object value;
	private final Duration expiry;

	/**
	 * Returns the type of the token.
	 *
	 * @return the token type, never {@literal null}
	 */
	public String type() {
		return type;
	}

	/**
	 * Returns the payload that is stored with the token.
	 *
	 * @return the token payload, never {@literal null}
	 */
	public Object value() {
		return value;
	}

	/**
	 * Returns the duration after which the token expires.
	 *
	 * @return the token validity period, never {@literal null}
	 */
	public Duration expiry() {
		return expiry;
	}

	/**
	 * Creates a new {@link Builder} used to define the {@link TokenBlueprint}.
	 *
	 * @return the blueprint builder, never {@literal null}
	 */
	public static Builder builder() {
		return new Builder();
	}

	/**
	 * Builder used to create the {@link TokenBlueprint}.
	 */
	public static final class Builder {
		private @Nullable String type;
		private @Nullable Object value;
		private @Nullable Duration expiry;

		private Builder() {
		}

		/**
		 * Specifies the type of the token. It must not be blank.
		 *
		 * @param type the token type, can't be {@literal null}
		 * @return the blueprint builder, never {@literal null}
		 */
		public Builder type(String type) {
			this.type = type;
			return this;
		}

		/**
		 * Specifies the payload that is stored with the token. It must not be {@literal null}.
		 *
		 * @param value the token payload, can't be {@literal null}
		 * @return the blueprint builder, never {@literal null}
		 */
		public Builder value(Object value) {
			this.value = value;
			return this;
		}

		/**
		 * Specifies the duration after which the token expires. It must be positive.
		 *
		 * @param expiry the token validity period, can't be {@literal null}
		 * @return the blueprint builder, never {@literal null}
		 */
		public Builder expiry(Duration expiry) {
			this.expiry = expiry;
			return this;
		}

		/**
		 * Specifies the duration after which the token expires using the amount of the given time unit.
		 *
		 * @param amount the amount of time units, must be positive
		 * @param unit the time unit, can't be {@literal null}
		 * @return the blueprint builder, never {@literal null}
		 */
		public Builder expiry(long amount, TemporalUnit unit) {
			return expiry(Duration.of(amount, unit));
		}

		/**
		 * Creates the {@link TokenBlueprint} from the values defined in this builder.
		 *
		 * @return the token blueprint, never {@literal null}
		 * @throws IllegalArgumentException if the type is blank, the value or expiry is missing,
		 * or the expiry is not positive
		 */
		public TokenBlueprint build() {
			Assert.hasText(type, "Token type can not be blank");
			Assert.notNull(value, "Token value can not be null");
			Assert.notNull(expiry, "Token expiration duration can not be null");
			Assert.isTrue(expiry.isPositive(), "Token expiration duration can not be negative or zero");
			return new TokenBlueprint(type, value, expiry);
		}
	}

}
